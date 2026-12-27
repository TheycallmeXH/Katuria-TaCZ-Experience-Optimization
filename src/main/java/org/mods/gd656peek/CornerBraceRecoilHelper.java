package org.mods.gd656peek;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * Pure, deterministic tactical cover-brace recoil stabilization calculator.
 * Rewards leaning around solid corners or bracing against doorframes with a subtle,
 * configurable TaCZ camera recoil reduction while preventing open-field or mid-air abuse.
 */
public final class CornerBraceRecoilHelper {
    public static final double DEFAULT_COVER_RANGE = 1.25;
    public static final double DEFAULT_SHOULDER_BRACE_RANGE = 0.90;
    public static final double DEFAULT_CLEAR_SIGHT_RANGE = 1.40;
    private static final float LEAN_ACTIVATION_START = 0.35F;
    private static final float LEAN_ACTIVATION_FULL = 0.80F;

    private CornerBraceRecoilHelper() {
    }

    @FunctionalInterface
    public interface RayProbe {
        double cast(Vec3 start, Vec3 direction, double maxDistance);
    }

    /**
     * Checks whether the player is leaning around a corner wall or bracing their opposite shoulder
     * against solid cover while maintaining a clear forward sightline from the leaned eye position.
     */
    public static boolean detectCoverBrace(
        Vec3 anchorEye,
        Vec3 leanedEye,
        float yawDeg,
        int leanDirection,
        double coverRange,
        double clearSightRange,
        RayProbe probe
    ) {
        if (anchorEye == null || leanedEye == null || probe == null || leanDirection == 0) {
            return false;
        }
        Vec3 forward = PeekMath.getForwardVector(yawDeg);
        Vec3 left = PeekMath.getOffsetBasisVector(yawDeg);
        // Side opposite the lean direction is the wall/doorframe the player braces against
        Vec3 coverSide = leanDirection > 0 ? left : left.scale(-1.0);

        // Must actually be peeking out into a clear sightline (not firing straight into a wall)
        double clearCheck = Math.max(0.5, clearSightRange);
        if (probe.cast(leanedEye, forward, clearCheck) < clearCheck - 1.0E-3) {
            return false;
        }

        double frontCheck = Math.max(0.5, coverRange);
        // 1. Classic corner cover directly in front of the planted chest/eye
        if (probe.cast(anchorEye, forward, frontCheck) < frontCheck - 1.0E-3
            || probe.cast(anchorEye.add(0.0, -0.35, 0.0), forward, frontCheck) < frontCheck - 1.0E-3) {
            return true;
        }

        // 2. Shoulder braced directly alongside a pillar / doorway wall on the non-leaning side
        double sideCheck = Math.min(frontCheck, DEFAULT_SHOULDER_BRACE_RANGE);
        return probe.cast(anchorEye, coverSide, sideCheck) < sideCheck - 1.0E-3
            || probe.cast(anchorEye.add(0.0, -0.35, 0.0), coverSide, sideCheck) < sideCheck - 1.0E-3;
    }

    /**
     * Computes the effective TaCZ recoil multiplier (1.0 = full recoil, < 1.0 = stabilized).
     * Smoothly ramps in across lean factor [0.35, 0.80] so partial wall-limited leans get proportional control.
     */
    public static float computeEffectiveRecoilMultiplier(
        boolean enabled,
        boolean requireCover,
        boolean groundedOrProne,
        boolean hasCoverBrace,
        float absLeanFactor,
        float configuredMultiplier
    ) {
        if (!enabled || !groundedOrProne) {
            return 1.0F;
        }
        if (requireCover && !hasCoverBrace) {
            return 1.0F;
        }
        float absLean = Float.isFinite(absLeanFactor) ? Math.abs(absLeanFactor) : 0.0F;
        if (absLean <= LEAN_ACTIVATION_START) {
            return 1.0F;
        }
        float clampedMult = Float.isFinite(configuredMultiplier)
            ? Mth.clamp(configuredMultiplier, 0.30F, 1.00F)
            : 1.0F;
        float ramp = Mth.clamp(
            (absLean - LEAN_ACTIVATION_START) / (LEAN_ACTIVATION_FULL - LEAN_ACTIVATION_START),
            0.0F,
            1.0F
        );
        return Mth.lerp(ramp, 1.0F, clampedMult);
    }
}
