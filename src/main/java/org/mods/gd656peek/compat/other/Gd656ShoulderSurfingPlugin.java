package org.mods.gd656peek.compat.other;

import com.github.exopandora.shouldersurfing.api.client.CrosshairType;
import com.github.exopandora.shouldersurfing.api.client.IShoulderSurfing;
import com.github.exopandora.shouldersurfing.api.client.IShoulderSurfingCamera;
import com.github.exopandora.shouldersurfing.api.client.Perspective;
import com.github.exopandora.shouldersurfing.api.client.ShoulderSurfing;
import com.github.exopandora.shouldersurfing.api.client.event.ComputeTargetCameraOffsetEvent;
import com.github.exopandora.shouldersurfing.api.client.event.ComputeTemporaryFirstPersonStateEvent;
import com.github.exopandora.shouldersurfing.api.client.event.PerspectiveChangedEvent;
import com.github.exopandora.shouldersurfing.api.client.event.TickEvent;
import com.ztweaks.client.ZtRefitTakeover;
import com.github.exopandora.shouldersurfing.api.config.ICameraConfig;
import com.github.exopandora.shouldersurfing.api.config.IClientConfig;
import com.github.exopandora.shouldersurfing.api.event.IEventBus;
import com.github.exopandora.shouldersurfing.api.plugin.IShoulderSurfingPlugin;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.mods.gd656peek.Config;
import org.mods.gd656peek.client.PeekHandler;

/**
 * Optional ShoulderSurfing Reloaded 5.x plugin entrypoint (discovered via shouldersurfing_plugin.json).
 * Never loaded by the JVM unless ShoulderSurfing is installed.
 *
 * Capabilities:
 * 1. PUBG-style smooth outward camera offset compensation (and optional temporary shoulder swap)
 *    directly inside ShoulderSurfing's wall-safe target offset pipeline.
 * 2. Exact 3D aim-point parallax sync when switching between First-Person aiming and ShoulderSurfing
 *    third-person so the crosshair remains locked onto the same 3D world target point.
 */
public final class Gd656ShoulderSurfingPlugin implements IShoulderSurfingPlugin {
    private static final double AIM_RAYCAST_MAX_DIST = 128.0;
    private static final double AIM_RAYCAST_SKY_FALLBACK_DIST = 64.0;

    private Perspective lastPerspective = null;
    private boolean hasPendingDecoupledCameraSync = false;
    private float pendingCameraXRot = 0.0F;
    private float pendingCameraYRot = 0.0F;

    @Override
    public void register(IEventBus bus) {
        bus.register(this::onComputeTargetCameraOffset);
        bus.register(this::onComputeTemporaryFirstPerson);
        bus.register(this::onPerspectiveChanged);
        bus.register(this::onShoulderTick);
    }

    private void onComputeTargetCameraOffset(ComputeTargetCameraOffsetEvent event) {
        if (!Config.shoulderSurfingSyncEnabled) {
            return;
        }
        IShoulderSurfing instance = ShoulderSurfing.getInstance();
        if (instance == null || !instance.isShoulderSurfing() || instance.isTemporaryFirstPerson()) {
            return;
        }
        float visualFactor = PeekHandler.getVisualLeanFactor();
        if (Math.abs(visualFactor) <= 1.0E-4F) {
            return;
        }
        Vec3 current = event.getResult();
        double adjustedX = ExternalModCompat.computeShoulderSurfingTargetOffsetX(
            current.x,
            visualFactor,
            Config.shoulderSurfingExtraOffset,
            Config.shoulderSurfingReturnMode
        );
        if (Math.abs(adjustedX - current.x) > 1.0E-5) {
            event.setResult(new Vec3(adjustedX, current.y, current.z));
        }
    }

    private void onComputeTemporaryFirstPerson(ComputeTemporaryFirstPersonStateEvent event) {
        if (ZtRefitTakeover.isPerspectiveOverrideActive()) {
            event.setResult(true);
        }
    }

    private void onPerspectiveChanged(PerspectiveChangedEvent event) {
        Perspective next = event.getPerspective();
        Perspective previous = this.lastPerspective;
        this.lastPerspective = next;
        this.hasPendingDecoupledCameraSync = false;

        if (ZtRefitTakeover.isSwitchingPerspective()) {
            return;
        }

        if (!Config.shoulderSurfingAimPointSync) {
            return;
        }
        if (previous == null) {
            // Handle the very first perspective switch after joining a world (before any prior event fired)
            if (next == Perspective.SHOULDER_SURFING && PeekHandler.hasRecentFirstPersonPose()) {
                previous = Perspective.FIRST_PERSON;
            } else if (next == Perspective.FIRST_PERSON && PeekHandler.hasRecentThirdPersonPose()) {
                previous = Perspective.SHOULDER_SURFING;
            } else {
                return;
            }
        }
        if (previous == next) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) {
            return;
        }
        IShoulderSurfing instance = ShoulderSurfing.getInstance();
        if (instance == null) {
            return;
        }

        if (previous == Perspective.FIRST_PERSON && next == Perspective.SHOULDER_SURFING) {
            syncFirstPersonToShoulderSurfing(instance, player, mc.level);
        } else if (previous == Perspective.SHOULDER_SURFING
            && next == Perspective.FIRST_PERSON
            && instance.isTemporaryFirstPerson()) {
            syncShoulderSurfingToTempFirstPerson(player, mc.level);
        }
    }

    private void onShoulderTick(TickEvent event) {
        if (!this.hasPendingDecoupledCameraSync) {
            return;
        }
        this.hasPendingDecoupledCameraSync = false;
        IShoulderSurfing instance = ShoulderSurfing.getInstance();
        if (instance == null || !instance.isShoulderSurfing()) {
            return;
        }
        IShoulderSurfingCamera camera = instance.getCamera();
        if (camera != null) {
            camera.setXRot(this.pendingCameraXRot);
            camera.setYRot(this.pendingCameraYRot);
        }
    }

    private void syncFirstPersonToShoulderSurfing(IShoulderSurfing instance, LocalPlayer player, Level level) {
        IClientConfig clientCfg = instance.getClientConfig();
        if (clientCfg == null) {
            return;
        }
        // In pure DYNAMIC crosshair mode, ShoulderSurfing moves the crosshair onto the player's own ray.
        // In STATIC / ADAPTIVE mode, the crosshair sits along the offset 3rd-person camera ray, causing parallax jump.
        if (clientCfg.getCrosshairConfig() != null
            && clientCfg.getCrosshairConfig().getCrosshairType() == CrosshairType.DYNAMIC) {
            return;
        }

        Vec3 fpOrigin = PeekHandler.hasRecentFirstPersonPose()
            ? PeekHandler.getLastFirstPersonCameraPos()
            : PeekHandler.getLeanedEyePositionForEntity(player, 1.0F);
        float fpXRot = PeekHandler.hasRecentFirstPersonPose()
            ? PeekHandler.getLastFirstPersonXRot()
            : player.getXRot();
        float fpYRot = PeekHandler.hasRecentFirstPersonPose()
            ? PeekHandler.getLastFirstPersonYRot()
            : player.getYRot();

        Vec3 fpDir = ExternalModCompat.computeLookDirection(fpXRot, fpYRot);
        Vec3 targetPoint = raycastAimPoint(level, player, fpOrigin, fpDir);

        ICameraConfig camCfg = clientCfg.getCameraConfig();
        if (camCfg == null) {
            return;
        }
        double offsetX = camCfg.getOffsetX();
        double offsetY = camCfg.getOffsetY();
        double offsetZ = camCfg.getOffsetZ();

        // Include active peek outward offset so peeking across perspective switch stays aligned too
        if (Config.shoulderSurfingSyncEnabled) {
            float visualFactor = PeekHandler.getVisualLeanFactor();
            if (Math.abs(visualFactor) > 1.0E-4F) {
                offsetX = ExternalModCompat.computeShoulderSurfingTargetOffsetX(
                    offsetX,
                    visualFactor,
                    Config.shoulderSurfingExtraOffset,
                    Config.shoulderSurfingReturnMode
                );
            }
        }

        Vec3 baseEye = player.getEyePosition(1.0F);
        Vec3 effectiveOffset = clipShoulderOffsetAgainstWalls(
            level, player, baseEye, fpXRot, fpYRot, new Vec3(offsetX, offsetY, offsetZ)
        );
        float[] solved = ExternalModCompat.solveShoulderSurfingAimRotation(
            baseEye, targetPoint, effectiveOffset, fpXRot, fpYRot
        );

        float solvedXRot = solved[0];
        float solvedYRot = solved[1];

        IShoulderSurfingCamera camera = instance.getCamera();
        if (camera != null) {
            camera.setXRot(solvedXRot);
            camera.setYRot(solvedYRot);
        }
        if (!instance.isCameraDecoupled()) {
            // When coupled, ShoulderSurfingCamera.init() copies player rotation on the next tick
            player.setXRot(solvedXRot);
            player.setYRot(solvedYRot);
            player.xRotO = solvedXRot;
            player.yRotO = solvedYRot;
        } else {
            // Re-apply right after ShoulderSurfingCamera.init() runs on its first tick
            this.pendingCameraXRot = solvedXRot;
            this.pendingCameraYRot = solvedYRot;
            this.hasPendingDecoupledCameraSync = true;
        }
    }

    private void syncShoulderSurfingToTempFirstPerson(LocalPlayer player, Level level) {
        if (!PeekHandler.hasRecentThirdPersonPose()) {
            return;
        }
        Vec3 tpOrigin = PeekHandler.getLastThirdPersonCameraPos();
        Vec3 tpDir = ExternalModCompat.computeLookDirection(
            PeekHandler.getLastThirdPersonXRot(),
            PeekHandler.getLastThirdPersonYRot()
        );
        Vec3 targetPoint = raycastAimPoint(level, player, tpOrigin, tpDir);
        Vec3 fpEye = PeekHandler.getLeanedEyePositionForEntity(player, 1.0F);
        float[] solved = ExternalModCompat.solveDirectLookRotation(
            fpEye, targetPoint, player.getXRot(), player.getYRot()
        );
        player.setXRot(solved[0]);
        player.setYRot(solved[1]);
        player.xRotO = solved[0];
        player.yRotO = solved[1];
    }

    private static Vec3 raycastAimPoint(Level level, Entity viewer, Vec3 origin, Vec3 dir) {
        Vec3 end = origin.add(dir.scale(AIM_RAYCAST_MAX_DIST));
        HitResult blockHit = level.clip(
            new ClipContext(origin, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, viewer)
        );
        double bestDist = AIM_RAYCAST_MAX_DIST;
        Vec3 bestPoint = origin.add(dir.scale(AIM_RAYCAST_SKY_FALLBACK_DIST));
        if (blockHit.getType() != HitResult.Type.MISS) {
            bestPoint = blockHit.getLocation();
            bestDist = origin.distanceTo(bestPoint);
        }

        Vec3 entitySearchEnd = origin.add(dir.scale(bestDist));
        AABB searchBox = new AABB(origin, entitySearchEnd).inflate(1.0);
        EntityHitResult entityHit = ProjectileUtil.getEntityHitResult(
            level,
            viewer,
            origin,
            entitySearchEnd,
            searchBox,
            candidate -> !candidate.isSpectator() && candidate.isPickable() && candidate != viewer.getVehicle(),
            0.0F
        );
        if (entityHit != null) {
            double entityDist = origin.distanceTo(entityHit.getLocation());
            if (entityDist < bestDist) {
                bestPoint = entityHit.getLocation();
            }
        }
        return bestPoint;
    }

    private static Vec3 clipShoulderOffsetAgainstWalls(
        Level level, Entity viewer, Vec3 baseEye, float xRot, float yRot, Vec3 rawOffset
    ) {
        double rawLen = rawOffset.length();
        if (rawLen <= 1.0E-4) {
            return rawOffset;
        }
        Vec3 desiredCam = ExternalModCompat.computeShoulderCameraPosition(baseEye, xRot, yRot, rawOffset);
        HitResult wallHit = level.clip(
            new ClipContext(baseEye, desiredCam, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, viewer)
        );
        if (wallHit.getType() == HitResult.Type.MISS) {
            return rawOffset;
        }
        double allowed = Math.max(0.0, baseEye.distanceTo(wallHit.getLocation()) - 0.15);
        double ratio = Math.min(1.0, allowed / rawLen);
        return rawOffset.scale(ratio);
    }
}
