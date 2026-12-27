package org.mods.gd656peek.compat.tacz;

import com.tacz.guns.entity.EntityKineticBullet.EntityResult;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.mods.gd656peek.PeekHitboxGeometry;
import org.mods.gd656peek.ServerConfig;
import org.mods.gd656peek.server.PeekServerRuntime;

public final class TaczPeekHitboxHelper {
    private static final double EPSILON = 1.0E-7;

    private TaczPeekHitboxHelper() {
    }

    public static boolean shouldUseCustomHitbox(Entity entity) {
        return entity instanceof ServerPlayer player && PeekServerRuntime.hasActiveBetterPeek(player);
    }

    @Nullable
    public static EntityResult getHitResult(Projectile bullet, Entity entity, Vec3 startVec, Vec3 endVec) {
        if (!(entity instanceof ServerPlayer player)) {
            return null;
        }
        float angleDeg = PeekServerRuntime.getCurrentAngle(player);
        float lateralOffset = PeekServerRuntime.getCurrentOffset(player);
        PeekHitboxGeometry.HitboxSet hitboxSet = PeekHitboxGeometry.build(player, angleDeg, lateralOffset);
        HitCandidate best = clipHitboxSet(hitboxSet, startVec, endVec, ServerConfig.preciseHeadHitboxEnabled);
        return best == null ? null : new EntityResult(entity, best.hitPos, best.headshot);
    }

    @Nullable
    public static HitCandidate clipHitboxSet(
        PeekHitboxGeometry.HitboxSet hitboxSet,
        Vec3 startVec,
        Vec3 endVec,
        boolean preciseHeadHitbox
    ) {
        boolean torsoHeadshot = !preciseHeadHitbox;
        return pickNearest(
            clipAabb(hitboxSet.lowerBody(), startVec, endVec, false),
            clipObb(hitboxSet.torso(), startVec, endVec, torsoHeadshot),
            clipObb(hitboxSet.head(), startVec, endVec, true)
        );
    }

    @Nullable
    private static HitCandidate clipAabb(AABB box, Vec3 startVec, Vec3 endVec, boolean headshot) {
        Vec3 hit = box.clip(startVec, endVec).orElse(null);
        return hit == null ? null : new HitCandidate(hit, headshot, startVec.distanceToSqr(hit));
    }

    @Nullable
    private static HitCandidate clipObb(
        PeekHitboxGeometry.OrientedBox box, Vec3 startVec, Vec3 endVec, boolean headshot
    ) {
        Vec3 direction = endVec.subtract(startVec);
        Vec3 localOrigin = startVec.subtract(box.center());
        double tMin = 0.0;
        double tMax = 1.0;
        double[] extents = new double[]{box.halfRight(), box.halfUp(), box.halfForward()};
        Vec3[] axes = new Vec3[]{box.axisRight(), box.axisUp(), box.axisForward()};

        for (int i = 0; i < axes.length; i++) {
            Vec3 axis = axes[i];
            double e = axis.dot(localOrigin);
            double f = axis.dot(direction);
            double extent = extents[i];
            if (Math.abs(f) > EPSILON) {
                double t1 = (-extent - e) / f;
                double t2 = (extent - e) / f;
                if (t1 > t2) {
                    double swap = t1;
                    t1 = t2;
                    t2 = swap;
                }

                tMin = Math.max(tMin, t1);
                tMax = Math.min(tMax, t2);
                if (tMin > tMax) {
                    return null;
                }
            } else if (Math.abs(e) > extent) {
                return null;
            }
        }

        double t = tMin >= 0.0 ? tMin : tMax;
        if (t < 0.0 || t > 1.0) {
            return null;
        }
        Vec3 hit = startVec.add(direction.scale(t));
        return new HitCandidate(hit, headshot, startVec.distanceToSqr(hit));
    }

    @Nullable
    private static HitCandidate pickNearest(@Nullable HitCandidate... candidates) {
        HitCandidate best = null;
        for (HitCandidate candidate : candidates) {
            if (candidate != null && (best == null || candidate.distanceSq < best.distanceSq)) {
                best = candidate;
            }
        }
        return best;
    }

    public static final class HitCandidate {
        public final Vec3 hitPos;
        public final boolean headshot;
        public final double distanceSq;

        private HitCandidate(Vec3 hitPos, boolean headshot, double distanceSq) {
            this.hitPos = hitPos;
            this.headshot = headshot;
            this.distanceSq = distanceSq;
        }
    }
}
