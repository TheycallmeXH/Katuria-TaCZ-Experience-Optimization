package com.katuria.taczopt.compat.tuck;

/**
 * Pure-Java math for mapping TaCZ Additions' first-person gun tuck parameters into
 * third-person gun/arm poses inside {@code tacz_first_to_third}'s {@code GunReplay.solve}.
 */
public final class ThirdPersonGunTuckMath {
    private static final float EPSILON = 1.0E-4F;
    private static final float ADVANCE_RATE_PER_60HZ = 0.12F;

    public record TuckPose(float pitchDegrees, float translateZ, float pivotZ) {
        public static final TuckPose NONE = new TuckPose(0.0F, 0.0F, 0.0F);

        public boolean isActive() {
            return Math.abs(pitchDegrees) > EPSILON || Math.abs(translateZ) > EPSILON;
        }
    }

    private ThirdPersonGunTuckMath() {
    }

    /**
     * Smoothly advances a gun tuck progress value toward {@code target} matching TaCZ Additions'
     * {@code GunTuckMath.advance} curve with strict NaN/Infinity clamping.
     */
    public static float advance(float current, float target, float dtSeconds) {
        float safeCurrent = Float.isFinite(current) ? clamp01(current) : 0.0F;
        float safeTarget = Float.isFinite(target) ? clamp01(target) : 0.0F;
        if (!Float.isFinite(dtSeconds) || dtSeconds <= 0.0F) {
            return safeCurrent;
        }
        float dt = Math.min(dtSeconds, 0.10F);
        float alpha = Math.min(1.0F, ADVANCE_RATE_PER_60HZ * dt * 60.0F);
        return clamp01(safeCurrent + (safeTarget - safeCurrent) * alpha);
    }

    /**
     * Computes the third-person tuck pitch, Z pullback, and pivot offset in BedrockGunModel space
     * (after {@code GunReplay.toHead} and {@code SightAnchor.apply}).
     */
    public static TuckPose computePose(
            float progress,
            float maxAngleDeg,
            float maxTranslate,
            float sprintBlend,
            double angleScale,
            double translateScale,
            double pivotZ
    ) {
        if (!Float.isFinite(progress) || !Float.isFinite(maxAngleDeg) || !Float.isFinite(maxTranslate)) {
            return TuckPose.NONE;
        }
        float p = clamp01(progress);
        float sprint = Float.isFinite(sprintBlend) ? clamp01(sprintBlend) : 0.0F;
        float effective = p * (1.0F - sprint);
        if (effective <= EPSILON) {
            return TuckPose.NONE;
        }

        float clampedAngle = clamp(maxAngleDeg, -90.0F, 90.0F);
        float clampedTrans = clamp(maxTranslate, -5.0F, 5.0F);
        float safeAngleScale = Double.isFinite(angleScale) ? (float) Math.max(0.0, Math.min(2.0, angleScale)) : 0.0F;
        float safeTransScale = Double.isFinite(translateScale) ? (float) Math.max(0.0, Math.min(1.5, translateScale)) : 0.0F;
        float safePivot = Double.isFinite(pivotZ) ? (float) Math.max(0.0, Math.min(1.0, pivotZ)) : 0.0F;

        float pitch = clampedAngle * safeAngleScale * effective;
        float transZ = clampedTrans * safeTransScale * effective;
        if (Math.abs(pitch) <= EPSILON && Math.abs(transZ) <= EPSILON) {
            return TuckPose.NONE;
        }
        return new TuckPose(pitch, transZ, safePivot);
    }

    private static float clamp01(float value) {
        return Math.max(0.0F, Math.min(1.0F, value));
    }

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }
}
