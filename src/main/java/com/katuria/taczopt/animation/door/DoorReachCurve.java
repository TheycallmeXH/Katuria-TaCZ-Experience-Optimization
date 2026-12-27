package com.katuria.taczopt.animation.door;

/**
 * Pure animation math for door-interaction hand reach in both first-person and third-person views.
 * <p>
 * Unlike Tacz-Animation-Additions' original {@code ActionAnimationSampler.DOOR_OPEN} (whose t=0 and
 * t=0.26 keyframes had non-zero offsets and scale 0.76, causing a visual snap on entry and exit),
 * this curve uses a continuous 3-phase envelope:
 * <ol>
 *   <li><b>REACH</b> ({@code [0.00, 0.42]}): snappy {@code easeOutCubic} extension from neutral foregrip
 *       toward the door handle/panel;</li>
 *   <li><b>HOLD</b> ({@code (0.42, 0.54]}): brief contact plateau with a subtle push/turn follow-through
 *       impulse;</li>
 *   <li><b>RETURN</b> ({@code (0.54, 1.00]}): smooth {@code easeInOutCubic} return to exact neutral
 *       {@code (0, 0, 0)} with zero pop at {@code t = 0} and {@code t = 1}.</li>
 * </ol>
 */
public final class DoorReachCurve {
    public static final float DEFAULT_REACH_FRACTION = 0.42f;
    public static final float DEFAULT_HOLD_FRACTION = 0.12f;

    // Calibrated peak first-person TaCZ left-hand reach pose (derived from TAA DOOR_OPEN peak at 0.12s,
    // normalized as a delta from neutral foregrip so t=0 and t=1 are seamless)
    private static final float FP_HAND_PEAK_X = 0.085f;
    private static final float FP_HAND_PEAK_Y = -0.115f;
    private static final float FP_HAND_PEAK_Z = -0.290f;
    private static final float FP_HAND_PRESS_Y = 0.045f;
    private static final float FP_HAND_PEAK_ROT_X_DEG = -38.0f;
    private static final float FP_HAND_PEAK_ROT_Y_DEG = -20.0f;
    private static final float FP_HAND_PEAK_ROT_Z_DEG = -26.0f;
    private static final float FP_HAND_SCALE_DELTA = -0.10f;

    // Subtle first-person gun weight shift when the support hand leaves the handguard
    private static final float FP_GUN_PEAK_X = 0.018f;
    private static final float FP_GUN_PEAK_Y = -0.024f;
    private static final float FP_GUN_PEAK_Z = 0.012f;
    private static final float FP_GUN_PEAK_ROT_X_DEG = -3.2f;
    private static final float FP_GUN_PEAK_ROT_Y_DEG = 1.8f;
    private static final float FP_GUN_PEAK_ROT_Z_DEG = 5.5f;

    // Third-person forward arm reach target (ModelPart radians + pixel offset)
    private static final float TP_BASE_PITCH_RAD = -1.36f;
    private static final float TP_INWARD_YAW_RAD = 0.18f;
    private static final float TP_ROLL_RAD = -0.08f;
    private static final float TP_FORWARD_Z_OFFSET = -1.35f;
    private static final float TP_INWARD_X_OFFSET = 0.45f;
    private static final float TP_VERTICAL_Y_OFFSET = -0.25f;

    private DoorReachCurve() {
    }

    public enum Phase {
        IDLE,
        REACH,
        HOLD,
        RETURN
    }

    public record EnvelopeSample(Phase phase, float reachWeight, float pressImpulse) {
        public static final EnvelopeSample IDLE_SAMPLE = new EnvelopeSample(Phase.IDLE, 0.0f, 0.0f);
    }

    public record FirstPersonHandPose(
            float tx,
            float ty,
            float tz,
            float rotXDeg,
            float rotYDeg,
            float rotZDeg,
            float scale,
            float alpha,
            Phase phase,
            float weight
    ) {
        public static final FirstPersonHandPose NEUTRAL =
                new FirstPersonHandPose(0f, 0f, 0f, 0f, 0f, 0f, 1.0f, 0.0f, Phase.IDLE, 0.0f);
    }

    public record FirstPersonGunPose(
            float tx,
            float ty,
            float tz,
            float rotXDeg,
            float rotYDeg,
            float rotZDeg,
            float weight
    ) {
        public static final FirstPersonGunPose NEUTRAL =
                new FirstPersonGunPose(0f, 0f, 0f, 0f, 0f, 0f, 0.0f);
    }

    public record ThirdPersonArmPose(
            float targetXRotRad,
            float targetYRotRad,
            float targetZRotRad,
            float offsetX,
            float offsetY,
            float offsetZ,
            float blendWeight,
            Phase phase
    ) {
        public static final ThirdPersonArmPose IDLE =
                new ThirdPersonArmPose(0f, 0f, 0f, 0f, 0f, 0f, 0f, Phase.IDLE);
    }

    /**
     * Evaluates the normalized 3-phase animation envelope for progress {@code p in [0, 1]}.
     */
    public static EnvelopeSample evaluateEnvelope(float progress) {
        return evaluateEnvelope(progress, DEFAULT_REACH_FRACTION, DEFAULT_HOLD_FRACTION);
    }

    public static EnvelopeSample evaluateEnvelope(float progress, float reachFraction, float holdFraction) {
        if (!Float.isFinite(progress) || progress <= 0.0f || progress >= 1.0f) {
            return EnvelopeSample.IDLE_SAMPLE;
        }
        float reachEnd = clamp(reachFraction, 0.10f, 0.80f);
        float holdEnd = clamp(reachEnd + Math.max(0.0f, holdFraction), reachEnd, 0.90f);

        if (progress <= reachEnd) {
            float localT = progress / reachEnd;
            float weight = easeOutCubic(localT);
            return new EnvelopeSample(Phase.REACH, weight, 0.0f);
        }
        if (progress <= holdEnd) {
            float span = holdEnd - reachEnd;
            float localT = span > 1e-5f ? (progress - reachEnd) / span : 1.0f;
            float press = (float) Math.sin(localT * Math.PI);
            return new EnvelopeSample(Phase.HOLD, 1.0f, press);
        }
        float returnSpan = 1.0f - holdEnd;
        float localT = returnSpan > 1e-5f ? (progress - holdEnd) / returnSpan : 1.0f;
        float weight = 1.0f - easeInOutCubic(localT);
        return new EnvelopeSample(Phase.RETURN, clamp01(weight), 0.0f);
    }

    /**
     * Samples the first-person TaCZ left-hand reach transform.
     */
    public static FirstPersonHandPose sampleFirstPersonTaczHand(
            float progress,
            float intensity,
            DoorBlockClassifier.DoorKind kind
    ) {
        EnvelopeSample env = evaluateEnvelope(progress);
        float amp = clamp(intensity, 0.0f, 2.5f);
        if (env.phase() == Phase.IDLE || env.reachWeight() <= 1e-4f || amp <= 1e-4f) {
            return FirstPersonHandPose.NEUTRAL;
        }

        float w = env.reachWeight();
        float press = env.pressImpulse();

        float kindYAdjust = 0.0f;
        float kindPitchAdjust = 0.0f;
        if (kind == DoorBlockClassifier.DoorKind.TRAPDOOR) {
            kindYAdjust = -0.055f;
            kindPitchAdjust = -10.0f;
        } else if (kind == DoorBlockClassifier.DoorKind.FENCE_GATE) {
            kindYAdjust = -0.035f;
            kindPitchAdjust = -6.0f;
        }

        float tx = FP_HAND_PEAK_X * w * amp;
        float ty = ((FP_HAND_PEAK_Y + kindYAdjust) * w + FP_HAND_PRESS_Y * press) * amp;
        float tz = (FP_HAND_PEAK_Z * w - 0.030f * press) * amp;
        float rotX = ((FP_HAND_PEAK_ROT_X_DEG + kindPitchAdjust) * w - 5.0f * press) * amp;
        float rotY = FP_HAND_PEAK_ROT_Y_DEG * w * amp;
        float rotZ = (FP_HAND_PEAK_ROT_Z_DEG * w - 4.0f * press) * amp;
        float scale = clamp(1.0f + FP_HAND_SCALE_DELTA * w * Math.min(amp, 1.25f), 0.65f, 1.25f);
        float alpha = clamp01((float) Math.sin(clamp01(progress) * Math.PI));

        return new FirstPersonHandPose(tx, ty, tz, rotX, rotY, rotZ, scale, alpha, env.phase(), w);
    }

    /**
     * Samples the subtle first-person weapon stabilization tilt when the support hand leaves the foregrip.
     */
    public static FirstPersonGunPose sampleFirstPersonGunTilt(float progress, float tiltStrength) {
        EnvelopeSample env = evaluateEnvelope(progress);
        float strength = clamp(tiltStrength, 0.0f, 2.0f);
        if (env.phase() == Phase.IDLE || env.reachWeight() <= 1e-4f || strength <= 1e-4f) {
            return FirstPersonGunPose.NEUTRAL;
        }
        float w = env.reachWeight() * strength;
        return new FirstPersonGunPose(
                FP_GUN_PEAK_X * w,
                FP_GUN_PEAK_Y * w,
                FP_GUN_PEAK_Z * w,
                FP_GUN_PEAK_ROT_X_DEG * w,
                FP_GUN_PEAK_ROT_Y_DEG * w,
                FP_GUN_PEAK_ROT_Z_DEG * w,
                env.reachWeight()
        );
    }

    /**
     * Samples the third-person arm reach pose for either the left or right arm, adapted to player head pitch
     * and door block kind. Designed to blend cleanly from whatever pose {@code tacz_first_to_third} or
     * vanilla {@code PlayerModel.setupAnim} set on the arm.
     */
    public static ThirdPersonArmPose sampleThirdPersonArm(
            float progress,
            float intensity,
            float headPitchDeg,
            DoorBlockClassifier.DoorKind kind,
            boolean reachWithLeftArm
    ) {
        EnvelopeSample env = evaluateEnvelope(progress);
        float amp = clamp(intensity, 0.0f, 2.0f);
        if (env.phase() == Phase.IDLE || env.reachWeight() <= 1e-4f || amp <= 1e-4f) {
            return ThirdPersonArmPose.IDLE;
        }

        float clampedHeadPitchRad = (float) Math.toRadians(clamp(headPitchDeg, -45.0f, 45.0f));
        float kindPitchOffset = 0.0f;
        if (kind == DoorBlockClassifier.DoorKind.TRAPDOOR) {
            kindPitchOffset = 0.16f;
        } else if (kind == DoorBlockClassifier.DoorKind.FENCE_GATE) {
            kindPitchOffset = 0.10f;
        }

        // Left arm sits at +X in ModelPart space (inward is -X, yaw inward is -Y or +Y depending on handedness)
        float sideSign = reachWithLeftArm ? 1.0f : -1.0f;
        float press = env.pressImpulse();

        float targetXRot = TP_BASE_PITCH_RAD + clampedHeadPitchRad * 0.65f + kindPitchOffset - 0.12f * press;
        float targetYRot = -TP_INWARD_YAW_RAD * sideSign;
        float targetZRot = TP_ROLL_RAD * sideSign;

        float blendWeight = clamp01(env.reachWeight() * Math.min(amp, 1.35f));
        float offsetX = -TP_INWARD_X_OFFSET * sideSign * blendWeight;
        float offsetY = (TP_VERTICAL_Y_OFFSET + 0.15f * press) * blendWeight;
        float offsetZ = (TP_FORWARD_Z_OFFSET - 0.35f * press) * blendWeight;

        return new ThirdPersonArmPose(
                targetXRot,
                targetYRot,
                targetZRot,
                offsetX,
                offsetY,
                offsetZ,
                blendWeight,
                env.phase()
        );
    }

    public static float easeOutCubic(float t) {
        float x = clamp01(t);
        float inv = 1.0f - x;
        return 1.0f - inv * inv * inv;
    }

    public static float easeInOutCubic(float t) {
        float x = clamp01(t);
        if (x < 0.5f) {
            return 4.0f * x * x * x;
        }
        float f = -2.0f * x + 2.0f;
        return 1.0f - (f * f * f) * 0.5f;
    }

    public static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    public static float clamp01(float value) {
        return clamp(value, 0.0f, 1.0f);
    }

    public static float clamp(float value, float min, float max) {
        if (!Float.isFinite(value)) {
            return min;
        }
        return Math.max(min, Math.min(max, value));
    }
}
