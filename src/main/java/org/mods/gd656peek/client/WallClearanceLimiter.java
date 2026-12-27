package org.mods.gd656peek.client;

import net.minecraft.world.phys.Vec3;
import org.mods.gd656peek.PeekMath;
import org.mods.gd656peek.PeekRestrictions;

/**
 * Arena Breakout-style dynamic wall clearance limiter.
 * Probes lateral head/upper-shoulder clearance from the player's un-peeked anchor eye position:
 * - Fully flush against a wall -> returns 0.0 (cannot lean into the wall at all)
 * - Partially near a wall -> returns proportional [0..1] scale (leans up to maximum safe angle & offset)
 * - Open space or low waist-high cover -> returns 1.0 (full lean)
 */
public final class WallClearanceLimiter {
    private static final double CHEEK_FORWARD_OFFSET = 0.14;
    private static final double[] STANDING_DY = new double[]{0.08, 0.0, -0.20};
    private static final double[] PRONE_DY = new double[]{0.06, 0.0, -0.08};

    private WallClearanceLimiter() {
    }

    @FunctionalInterface
    public interface RayProbe {
        /**
         * Casts a ray from {@code start} along unit vector {@code direction} up to {@code maxDistance}.
         * Returns the hit distance in [0, maxDistance], or {@code maxDistance} if unobstructed.
         */
        double castDistance(Vec3 start, Vec3 direction, double maxDistance);
    }

    public static float computeClearanceFactor(
        Vec3 anchorEyePos,
        float yaw,
        int direction,
        PeekRestrictions.PeekPosture posture,
        float maxLateralOffset,
        double headMargin,
        double headSwingReach,
        double minTriggerThreshold,
        RayProbe probe
    ) {
        if (direction == 0 || anchorEyePos == null || probe == null) {
            return 1.0F;
        }

        double safeMargin = Math.max(0.05, headMargin);
        double requiredSwing = Math.max(0.08, Math.abs(maxLateralOffset) + Math.max(0.0, headSwingReach));
        double totalProbeDistance = safeMargin + requiredSwing;

        Vec3 forward = PeekMath.getForwardVector(yaw).normalize();
        // direction < 0 is Left (+basis), direction > 0 is Right (-basis)
        Vec3 sideDir = PeekMath.getOffsetBasisVector(yaw).scale(direction < 0 ? 1.0 : -1.0).normalize();
        double[] verticalOffsets = posture == PeekRestrictions.PeekPosture.PRONE ? PRONE_DY : STANDING_DY;

        double minHitDist = totalProbeDistance;

        // Vertical spine sweep at head/shoulder center
        for (double dy : verticalOffsets) {
            Vec3 origin = anchorEyePos.add(0.0, dy, 0.0);
            double dist = clampDistance(probe.castDistance(origin, sideDir, totalProbeDistance), totalProbeDistance);
            if (dist < minHitDist) {
                minHitDist = dist;
            }
        }

        // Front & back cheek probes at eye level to catch thin walls, doorframes, and corners
        Vec3 frontCheek = anchorEyePos.add(forward.scale(CHEEK_FORWARD_OFFSET));
        Vec3 backCheek = anchorEyePos.add(forward.scale(-CHEEK_FORWARD_OFFSET));
        minHitDist = Math.min(minHitDist, clampDistance(probe.castDistance(frontCheek, sideDir, totalProbeDistance), totalProbeDistance));
        minHitDist = Math.min(minHitDist, clampDistance(probe.castDistance(backCheek, sideDir, totalProbeDistance), totalProbeDistance));

        double freeClearance = minHitDist - safeMargin;
        if (freeClearance <= 0.0) {
            return 0.0F;
        }

        float ratio = (float) Math.max(0.0, Math.min(1.0, freeClearance / requiredSwing));
        if (ratio < (float) Math.max(0.0, minTriggerThreshold)) {
            return 0.0F;
        }
        return ratio;
    }

    private static double clampDistance(double dist, double maxDistance) {
        if (!Double.isFinite(dist) || dist < 0.0) {
            return 0.0;
        }
        return Math.min(dist, maxDistance);
    }
}
