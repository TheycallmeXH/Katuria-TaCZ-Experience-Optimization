package com.txttext.taczlabs.hud.indicator;

import com.txttext.taczlabs.config.fileconfig.IndicatorConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.mods.gd656peek.client.PeekHandler;

import java.util.Optional;

/**
 * Tracks actual 3D world impact points for hits and kills and projects them into
 * 2D GUI coordinates in third-person perspectives (vanilla F5, ShoulderSurfing
 * STATIC/DYNAMIC/ADAPTIVE, BetterThirdPerson, etc.).
 * <p>
 * Camera matrices are captured during {@code RenderLevelStageEvent.Stage.AFTER_SKY}
 * so the projection naturally accounts for shoulder offsets, camera sway/drag,
 * CameraOverhaul, and FOV changes without double-applying GUI PoseStack offsets.
 */
public final class ThirdPersonHitTracker {
    private static final long CAMERA_STALE_MS = 120L;
    private static final long KILL_REUSE_HIT_WINDOW_MS = 120L;
    private static final float OFFSCREEN_NDC_LIMIT = 1.08f;
    private static final double MAX_BULLET_ENTITY_DIST_SQ = 100.0;

    public enum ProjectionStatus {
        PROJECTED,
        OFFSCREEN,
        UNAVAILABLE
    }

    public record ProjectionResult(ProjectionStatus status, float guiX, float guiY) {
        public static final ProjectionResult OFFSCREEN = new ProjectionResult(ProjectionStatus.OFFSCREEN, 0f, 0f);
        public static final ProjectionResult UNAVAILABLE = new ProjectionResult(ProjectionStatus.UNAVAILABLE, 0f, 0f);

        public static ProjectionResult projected(float x, float y) {
            return new ProjectionResult(ProjectionStatus.PROJECTED, x, y);
        }
    }

    private static final class WorldAnchor {
        final int entityId;
        final Vec3 localOffset;
        final boolean followEntity;
        final long recordedMs;
        volatile Vec3 fixedWorldPos;

        WorldAnchor(int entityId, Vec3 worldPos, Vec3 localOffset, boolean followEntity, long recordedMs) {
            this.entityId = entityId;
            this.fixedWorldPos = worldPos;
            this.localOffset = localOffset;
            this.followEntity = followEntity;
            this.recordedMs = recordedMs;
        }

        Vec3 resolveWorldPos(ClientLevel level, float partialTick, boolean allowFollow) {
            if (followEntity && allowFollow && level != null && entityId >= 0) {
                Entity entity = level.getEntity(entityId);
                if (entity != null && entity.isAlive() && !entity.isRemoved()) {
                    Vec3 livePos = entity.getPosition(partialTick).add(localOffset);
                    fixedWorldPos = livePos;
                    return livePos;
                }
            }
            return fixedWorldPos;
        }
    }

    private static final Object CAMERA_LOCK = new Object();
    private static final Matrix4f WORLD_MODEL_VIEW = new Matrix4f();
    private static final Matrix4f WORLD_PROJECTION = new Matrix4f();
    private static double cameraX = 0.0;
    private static double cameraY = 0.0;
    private static double cameraZ = 0.0;
    private static volatile long lastCameraCaptureMs = -1L;

    private static volatile WorldAnchor lastHitAnchor = null;
    private static volatile WorldAnchor lastKillAnchor = null;

    private ThirdPersonHitTracker() {
    }

    public static void reset() {
        lastCameraCaptureMs = -1L;
        lastHitAnchor = null;
        lastKillAnchor = null;
    }

    public static void clearCameraSnapshot() {
        lastCameraCaptureMs = -1L;
    }

    /**
     * Captures the active third-person world camera matrices during {@code RenderLevelStageEvent.Stage.AFTER_SKY}.
     */
    public static void captureCamera(Vec3 cameraPos, Matrix4f modelView, Matrix4f projection) {
        if (cameraPos == null || modelView == null || projection == null) {
            return;
        }
        synchronized (CAMERA_LOCK) {
            cameraX = cameraPos.x;
            cameraY = cameraPos.y;
            cameraZ = cameraPos.z;
            WORLD_MODEL_VIEW.set(modelView);
            WORLD_PROJECTION.set(projection);
            lastCameraCaptureMs = System.currentTimeMillis();
        }
    }

    public static boolean hasFreshCamera(long nowMs) {
        long captured = lastCameraCaptureMs;
        return captured > 0 && nowMs >= captured && (nowMs - captured) <= CAMERA_STALE_MS;
    }

    /**
     * Records the exact 3D impact point for a non-lethal hit on {@code target}.
     */
    public static void recordHitImpact(LocalPlayer player, Entity target, Entity bullet, boolean headshot, long nowMs) {
        if (target == null) {
            return;
        }
        float partialTick = Minecraft.getInstance().getFrameTime();
        Vec3 impact = resolveImpactWorldPos(player, target, bullet, headshot, partialTick);
        // target.getBoundingBox() is anchored at target.position(), so compute localOffset relative to it
        Vec3 localOffset = impact.subtract(target.position());
        lastHitAnchor = new WorldAnchor(target.getId(), impact, localOffset, true, nowMs);
    }

    /**
     * Records the exact 3D impact point for a fatal hit on {@code killedEntity}.
     * Always freezes at the exact 3D fatal impact coordinate so the R6S kill X stays upright
     * instead of tumbling sideways with Minecraft's death tilt animation.
     */
    public static void recordKillImpact(LocalPlayer player, Entity killedEntity, Entity bullet, boolean headshot, long nowMs) {
        if (killedEntity == null) {
            return;
        }
        float partialTick = Minecraft.getInstance().getFrameTime();
        WorldAnchor recentHit = lastHitAnchor;
        Vec3 impact;
        if (recentHit != null
                && recentHit.entityId == killedEntity.getId()
                && nowMs >= recentHit.recordedMs
                && (nowMs - recentHit.recordedMs) <= KILL_REUSE_HIT_WINDOW_MS) {
            ClientLevel level = Minecraft.getInstance().level;
            impact = recentHit.resolveWorldPos(level, partialTick, true);
        } else {
            impact = resolveImpactWorldPos(player, killedEntity, bullet, headshot, partialTick);
        }
        lastKillAnchor = new WorldAnchor(killedEntity.getId(), impact, Vec3.ZERO, false, nowMs);
    }

    /**
     * Resolves the most accurate 3D impact position on {@code target}:
     * <ol>
     *   <li>Live client bullet trajectory clipped against exact (then padded) target hitbox (handles spread, shotgun, FreeAim, gravity)</li>
     *   <li>TaCZ bullet spawn ray ({@code eyeY - 0.1}) along player look vector vs exact (then padded) target hitbox</li>
     *   <li>Closest point on exact hitbox to live bullet position</li>
     *   <li>Anatomical head / upper-torso center fallback</li>
     * </ol>
     */
    static Vec3 resolveImpactWorldPos(
            LocalPlayer player,
            Entity target,
            Entity bullet,
            boolean headshot,
            float partialTick
    ) {
        AABB bb = target.getBoundingBox();
        AABB exactBox = buildPreferredHitbox(bb, target.getEyeY(), headshot, 0.0);
        AABB paddedBox = buildPreferredHitbox(bb, target.getEyeY(), headshot, 0.12);

        // Tier 1: Live bullet trajectory vs exact hitbox first (no artificial 14cm front-face parallax shift)
        if (bullet != null) {
            Vec3 bPos = bullet.position();
            if (bPos.distanceToSqr(bb.getCenter()) <= MAX_BULLET_ENTITY_DIST_SQ) {
                Vec3 vel = bullet.getDeltaMovement();
                if (vel.lengthSqr() > 1e-6) {
                    Vec3 segStart = bPos.subtract(vel.scale(2.5));
                    Vec3 segEnd = bPos.add(vel.scale(2.5));
                    Optional<Vec3> exactClip = exactBox.clip(segStart, segEnd);
                    if (exactClip.isPresent()) {
                        return exactClip.get();
                    }
                    Optional<Vec3> paddedClip = paddedBox.clip(segStart, segEnd);
                    if (paddedClip.isPresent()) {
                        return paddedClip.get();
                    }
                }
            }
        }

        // Tier 2: TaCZ bullet origin (lean-aware eyeY - 0.1) along player look vector vs exact hitbox first
        if (player != null) {
            Vec3 eye = PeekHandler.getLeanedEyePositionForEntity(player, partialTick);
            Vec3 origin = eye.subtract(0.0, 0.1, 0.0);
            Vec3 look = player.getViewVector(partialTick);
            double maxDist = origin.distanceTo(bb.getCenter()) + 6.0;
            Vec3 rayEnd = origin.add(look.scale(maxDist));

            Optional<Vec3> exactRayHit = exactBox.clip(origin, rayEnd);
            if (exactRayHit.isPresent()) {
                return exactRayHit.get();
            }
            Optional<Vec3> paddedRayHit = paddedBox.clip(origin, rayEnd);
            if (paddedRayHit.isPresent()) {
                return paddedRayHit.get();
            }
        }

        // Tier 3: Closest point on exact hitbox to live bullet (if still nearby)
        if (bullet != null) {
            Vec3 bPos = bullet.position();
            if (bPos.distanceToSqr(bb.getCenter()) <= MAX_BULLET_ENTITY_DIST_SQ) {
                return closestPointOnAABB(bPos, exactBox);
            }
        }

        // Tier 4: Anatomical target center fallback
        if (headshot) {
            return new Vec3(target.getX(), target.getEyeY(), target.getZ());
        }
        double chestY = bb.minY + (bb.maxY - bb.minY) * 0.60;
        return new Vec3(target.getX(), chestY, target.getZ());
    }

    static AABB buildPreferredHitbox(AABB bb, double eyeY, boolean headshot) {
        return buildPreferredHitbox(bb, eyeY, headshot, 0.0);
    }

    static AABB buildPreferredHitbox(AABB bb, double eyeY, boolean headshot, double inflate) {
        AABB base;
        if (headshot) {
            double halfHead = Math.max(0.24, Math.min(0.45, (bb.maxY - eyeY) * 1.25));
            double minY = Math.max(bb.minY, eyeY - halfHead);
            double maxY = Math.max(bb.maxY, eyeY + 0.06);
            base = new AABB(bb.minX, minY, bb.minZ, bb.maxX, maxY, bb.maxZ);
        } else {
            base = bb;
        }
        return inflate > 0.0 ? base.inflate(inflate) : base;
    }

    static Vec3 closestPointOnAABB(Vec3 point, AABB box) {
        double x = Math.max(box.minX, Math.min(box.maxX, point.x));
        double y = Math.max(box.minY, Math.min(box.maxY, point.y));
        double z = Math.max(box.minZ, Math.min(box.maxZ, point.z));
        return new Vec3(x, y, z);
    }

    public static ProjectionResult projectHitToGui(
            ClientLevel level,
            float partialTick,
            float guiWidth,
            float guiHeight,
            long nowMs,
            long maxAgeMs
    ) {
        WorldAnchor anchor = lastHitAnchor;
        if (anchor == null || nowMs < anchor.recordedMs || (nowMs - anchor.recordedMs) > maxAgeMs) {
            return ProjectionResult.UNAVAILABLE;
        }
        boolean allowFollow = IndicatorConfig.thirdPersonFollowMovingTarget.get();
        return projectAnchorToGui(anchor.resolveWorldPos(level, partialTick, allowFollow), guiWidth, guiHeight, nowMs);
    }

    public static ProjectionResult projectKillToGui(
            ClientLevel level,
            float partialTick,
            float guiWidth,
            float guiHeight,
            long nowMs,
            long maxAgeMs
    ) {
        WorldAnchor anchor = lastKillAnchor;
        if (anchor == null || nowMs < anchor.recordedMs || (nowMs - anchor.recordedMs) > maxAgeMs) {
            return ProjectionResult.UNAVAILABLE;
        }
        return projectAnchorToGui(anchor.resolveWorldPos(level, partialTick, false), guiWidth, guiHeight, nowMs);
    }

    private static ProjectionResult projectAnchorToGui(Vec3 worldPos, float guiWidth, float guiHeight, long nowMs) {
        if (worldPos == null || !hasFreshCamera(nowMs)) {
            return ProjectionResult.UNAVAILABLE;
        }
        double cx;
        double cy;
        double cz;
        Matrix4f mv;
        Matrix4f proj;
        synchronized (CAMERA_LOCK) {
            cx = cameraX;
            cy = cameraY;
            cz = cameraZ;
            mv = new Matrix4f(WORLD_MODEL_VIEW);
            proj = new Matrix4f(WORLD_PROJECTION);
        }
        return projectWorldToGui(worldPos.x, worldPos.y, worldPos.z, cx, cy, cz, mv, proj, guiWidth, guiHeight);
    }

    /**
     * Pure JOML math: projects a 3D world point relative to camera position through the world
     * model-view and projection matrices into top-left GUI screen coordinates.
     */
    public static ProjectionResult projectWorldToGui(
            double worldX,
            double worldY,
            double worldZ,
            double camX,
            double camY,
            double camZ,
            Matrix4f modelView,
            Matrix4f projection,
            float guiWidth,
            float guiHeight
    ) {
        if (modelView == null || projection == null || guiWidth <= 0f || guiHeight <= 0f) {
            return ProjectionResult.UNAVAILABLE;
        }

        float rx = (float) (worldX - camX);
        float ry = (float) (worldY - camY);
        float rz = (float) (worldZ - camZ);

        Vector4f clip = new Vector4f(rx, ry, rz, 1.0f)
                .mul(modelView)
                .mul(projection);

        if (!Float.isFinite(clip.w) || clip.w <= 0.05f) {
            return ProjectionResult.OFFSCREEN;
        }

        float ndcX = clip.x / clip.w;
        float ndcY = clip.y / clip.w;
        if (!Float.isFinite(ndcX) || !Float.isFinite(ndcY)) {
            return ProjectionResult.OFFSCREEN;
        }

        if (Math.abs(ndcX) > OFFSCREEN_NDC_LIMIT || Math.abs(ndcY) > OFFSCREEN_NDC_LIMIT) {
            return ProjectionResult.OFFSCREEN;
        }

        float guiX = (ndcX * 0.5f + 0.5f) * guiWidth;
        float guiY = (0.5f - ndcY * 0.5f) * guiHeight;
        return ProjectionResult.projected(guiX, guiY);
    }
}
