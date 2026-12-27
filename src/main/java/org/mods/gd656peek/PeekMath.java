package org.mods.gd656peek;

import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

public final class PeekMath {
    private PeekMath() {
    }

    public static Vec3 getForwardVector(float yaw) {
        double yawRad = Math.toRadians((double) yaw);
        return new Vec3(-Math.sin(yawRad), 0.0, Math.cos(yawRad));
    }

    public static Vec3 getOffsetBasisVector(float yaw) {
        double yawRad = Math.toRadians((double) yaw);
        return new Vec3(Math.cos(yawRad), 0.0, Math.sin(yawRad));
    }

    public static float normalizedOffset(float offset, double maxOffset) {
        return maxOffset <= 1.0E-4 ? 0.0F : Mth.clamp((float) ((double) offset / maxOffset), -1.0F, 1.0F);
    }

    /**
     * Computes a wall-safe horizontal lean shift vector from {@code origin} using a COLLIDER raycast
     * so leaned bullet spawns and gun wall-tuck checks never penetrate solid blocks.
     */
    public static Vec3 computeWallSafeLeanShift(
        BlockGetter level,
        Entity entity,
        Vec3 origin,
        float yaw,
        float signedLateralOffset,
        double wallMargin
    ) {
        if (Math.abs(signedLateralOffset) <= 1.0E-4F) {
            return Vec3.ZERO;
        }
        Vec3 fullShift = getOffsetBasisVector(yaw).scale(signedLateralOffset);
        double fullLen = fullShift.length();
        if (level == null || entity == null || origin == null || fullLen <= 1.0E-5) {
            return fullShift;
        }
        double margin = Math.max(0.0, wallMargin);
        Vec3 dir = fullShift.scale(1.0 / fullLen);
        Vec3 probeEnd = origin.add(dir.scale(fullLen + margin));
        HitResult hit = level.clip(new ClipContext(origin, probeEnd, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, entity));
        if (hit.getType() == HitResult.Type.MISS) {
            return fullShift;
        }
        double hitDist = origin.distanceTo(hit.getLocation());
        double allowed = Math.max(0.0, hitDist - margin);
        if (allowed >= fullLen) {
            return fullShift;
        }
        return dir.scale(allowed);
    }
}
