package com.katuria.taczopt.animation.door;

/**
 * Pure tactical animation kinematics for block-interaction hand reach (doors, trapdoors, fence
 * gates, containers/chests, and buttons/levers) in both first-person and third-person views.
 * <p>
 * Uses a C1-smooth ballistic 3-phase envelope with zero pop at {@code t = 0} and {@code t = 1}:
 * <ol>
 *   <li><b>REACH</b> ({@code [0.00, 0.42]}): smooth zero-slope launch that accelerates decisively
 *       off the foregrip toward the target handle/lid/button;</li>
 *   <li><b>HOLD</b> ({@code (0.42, 0.54]}): forceful tactile contact pulse (shove for doors, lift
 *       for containers/trapdoors, flick for fence gates, sharp poke for buttons/levers) paired
 *       with subtle Newton's-3rd-law rifle counter-impulse;</li>
 *   <li><b>RETURN</b> ({@code (0.54, 1.00]}): weighted S-curve return onto the foregrip with a
 *       subtle re-grip settle cue in the rifle pose.</li>
 * </ol>
 */
public final class DoorReachCurve {
    public static final float DEFAULT_REACH_FRACTION = 0.42f;
    public static final float DEFAULT_HOLD_FRACTION = 0.12f;

    // Calibrated peak first-person TaCZ left-hand reach pose (normalized delta from neutral foregrip)
    private static final float FP_HAND_PEAK_X = 0.088f;
    private static final float FP_HAND_PEAK_Y = -0.112f;
    private static final float FP_HAND_PEAK_Z = -0.305f;
    private static final float FP_HAND_PRESS_Y = 0.048f;
    private static final float FP_HAND_PEAK_ROT_X_DEG = -40.0f;
    private static final float FP_HAND_PEAK_ROT_Y_DEG = -21.0f;
    private static final float FP_HAND_PEAK_ROT_Z_DEG = -28.0f;
    private static final float FP_HAND_SCALE_DELTA = -0.09f;

    // Weighted first-person gun stabilization & counter-balance when the support hand leaves the foregrip
    private static final float FP_GUN_PEAK_X = 0.020f;
    private static final float FP_GUN_PEAK_Y = -0.028f;
    private static final float FP_GUN_PEAK_Z = 0.015f;
    private static final float FP_GUN_PEAK_ROT_X_DEG = -3.8f;
    private static final float FP_GUN_PEAK_ROT_Y_DEG = 2.1f;
    private static final float FP_GUN_PEAK_ROT_Z_DEG = 6.2f;

    // Third-person forward arm reach target (ModelPart radians + pixel offset)
    private static final float TP_BASE_PITCH_RAD = -1.38f;
    private static final float TP_INWARD_YAW_RAD = 0.19f;
    private static final float TP_ROLL_RAD = -0.09f;
    private static final float TP_FORWARD_Z_OFFSET = -1.42f;
    private static final float TP_INWARD_X_OFFSET = 0.46f;
    private static final float TP_VERTICAL_Y_OFFSET = -0.24f;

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
     * Computes a tailored total animation duration in milliseconds per interaction kind so heavy
     * doors/containers feel grounded while buttons/levers feel crisp and snappy.
     */
    public static int recommendedDurationMs(int baseDurationMs, DoorBlockClassifier.DoorKind kind) {
        int clampedBase = Math.max(140, Math.min(600, baseDurationMs));
        if (kind == null) {
            return clampedBase;
        }
        float scale = switch (kind) {
            case DOOR -> 1.12f;
            case CONTAINER -> 1.10f;
            case TRAPDOOR -> 1.04f;
            case FENCE_GATE -> 0.96f;
            case SWITCH -> 0.78f;
            default -> 1.0f;
        };
        return Math.max(140, Math.min(600, Math.round(clampedBase * scale)));
    }

    /**
     * Evaluates the smooth fade-out multiplier {@code [0, 1]} when a reach animation is interrupted
     * by ADS, reload, melee, or parkour so the hand returns gracefully instead of snapping in 1 frame.
     */
    public static float evaluateAbortFadeMultiplier(long elapsedFadeMs, long fadeDurationMs) {
        if (fadeDurationMs <= 0L || elapsedFadeMs >= fadeDurationMs) {
            return 0.0f;
        }
        if (elapsedFadeMs <= 0L) {
            return 1.0f;
        }
        float t = clamp01((float) elapsedFadeMs / (float) fadeDurationMs);
        return clamp01(1.0f - easeInOutQuintic(t));
    }

    /**
     * Evaluates the normalized 3-phase ballistic animation envelope for progress {@code p in [0, 1]}.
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
            float weight = ballisticReachOut(localT);
            return new EnvelopeSample(Phase.REACH, weight, 0.0f);
        }
        if (progress <= holdEnd) {
            float span = holdEnd - reachEnd;
            float localT = span > 1e-5f ? (progress - reachEnd) / span : 1.0f;
            // Smooth, forceful bell curve peaking cleanly at 1.0 at localT = 0.5
            float sinWave = (float) Math.sin(localT * Math.PI);
            float press = sinWave * sinWave;
            return new EnvelopeSample(Phase.HOLD, 1.0f, press);
        }
        float returnSpan = 1.0f - holdEnd;
        float localT = returnSpan > 1e-5f ? (progress - holdEnd) / returnSpan : 1.0f;
        float weight = 1.0f - easeInOutQuintic(localT);
        return new EnvelopeSample(Phase.RETURN, clamp01(weight), 0.0f);
    }

    /**
     * Samples the first-person TaCZ left-hand reach transform with per-kind weight, trajectory,
     * and tactile contact impulse.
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

        // Subtle arc lift during mid-reach/return so hand clears the foregrip naturally instead of sliding linearly
        float travelArc = (float) Math.sin(w * Math.PI) * 0.018f;

        float kindXScale = 1.0f;
        float kindYAdjust = 0.0f;
        float kindZScale = 1.0f;
        float kindPitchAdjust = 0.0f;
        float kindYawAdjust = 0.0f;
        float kindRollAdjust = 0.0f;
        float pressX = 0.0f;
        float pressY = FP_HAND_PRESS_Y;
        float pressZ = -0.055f;
        float pressRotX = -9.5f;
        float pressRotZ = -7.0f;

        if (kind == DoorBlockClassifier.DoorKind.TRAPDOOR) {
            kindYAdjust = -0.060f;
            kindPitchAdjust = -11.0f;
            pressY = 0.072f;   // Upward hatch flip
            pressZ = -0.035f;
            pressRotX = 8.0f;
        } else if (kind == DoorBlockClassifier.DoorKind.FENCE_GATE) {
            kindYAdjust = -0.035f;
            kindPitchAdjust = -6.0f;
            kindYawAdjust = -8.0f;
            pressX = 0.032f;   // Quick lateral gate flick
            pressZ = -0.048f;
            pressRotZ = -10.0f;
        } else if (kind == DoorBlockClassifier.DoorKind.CONTAINER) {
            kindXScale = 0.92f;
            kindYAdjust = -0.048f;
            kindZScale = 0.96f;
            kindPitchAdjust = -8.0f;
            kindRollAdjust = 8.0f;
            pressY = 0.082f;   // Distinct lid-lift impulse
            pressZ = -0.025f;
            pressRotX = 10.5f;
            pressRotZ = 6.0f;
        } else if (kind == DoorBlockClassifier.DoorKind.SWITCH) {
            kindXScale = 0.72f;
            kindYAdjust = 0.018f;
            kindZScale = 0.84f;
            kindPitchAdjust = 6.0f;
            kindYawAdjust = 8.0f;
            kindRollAdjust = 10.0f;
            pressY = 0.012f;   // Crisp compact forward finger/knuckle press
            pressZ = -0.068f;
            pressRotX = -5.5f;
            pressRotZ = -3.0f;
        }

        float tx = (FP_HAND_PEAK_X * kindXScale * w + pressX * press) * amp;
        float ty = ((FP_HAND_PEAK_Y + kindYAdjust) * w + travelArc + pressY * press) * amp;
        float tz = (FP_HAND_PEAK_Z * kindZScale * w + pressZ * press) * amp;
        float rotX = ((FP_HAND_PEAK_ROT_X_DEG + kindPitchAdjust) * w + pressRotX * press) * amp;
        float rotY = ((FP_HAND_PEAK_ROT_Y_DEG + kindYawAdjust) * w) * amp;
        float rotZ = ((FP_HAND_PEAK_ROT_Z_DEG + kindRollAdjust) * w + pressRotZ * press) * amp;
        float scale = clamp(1.0f + FP_HAND_SCALE_DELTA * w * Math.min(amp, 1.25f), 0.65f, 1.25f);
        float alpha = clamp01((float) Math.sin(clamp01(progress) * Math.PI));

        return new FirstPersonHandPose(tx, ty, tz, rotX, rotY, rotZ, scale, alpha, env.phase(), w);
    }

    /**
     * Samples the subtle first-person weapon stabilization tilt when the support hand leaves the foregrip.
     */
    public static FirstPersonGunPose sampleFirstPersonGunTilt(float progress, float tiltStrength) {
        return sampleFirstPersonGunTilt(progress, tiltStrength, DoorBlockClassifier.DoorKind.DOOR);
    }

    /**
     * Samples weighted first-person weapon stabilization tilt, Newton's-3rd-law contact pushback,
     * and a subtle foregrip re-grip settle bump as the support hand returns.
     */
    public static FirstPersonGunPose sampleFirstPersonGunTilt(
            float progress,
            float tiltStrength,
            DoorBlockClassifier.DoorKind kind
    ) {
        EnvelopeSample env = evaluateEnvelope(progress);
        float strength = clamp(tiltStrength, 0.0f, 2.0f);
        if (env.phase() == Phase.IDLE || env.reachWeight() <= 1e-4f || strength <= 1e-4f) {
            return FirstPersonGunPose.NEUTRAL;
        }

        float kindScale = switch (kind == null ? DoorBlockClassifier.DoorKind.DOOR : kind) {
            case DOOR -> 1.10f;
            case CONTAINER -> 0.95f;
            case TRAPDOOR -> 1.00f;
            case FENCE_GATE -> 0.88f;
            case SWITCH -> 0.62f;
            default -> 1.0f;
        };

        float w = env.reachWeight() * strength * kindScale;
        float press = env.pressImpulse() * strength * kindScale;

        // Subtle tactile "slap-back" micro-settle as left hand re-grips the handguard around p in [0.76, 0.96]
        float regrip = 0.0f;
        if (progress > 0.76f && progress < 0.96f) {
            float u = (progress - 0.76f) / 0.20f;
            float s = (float) Math.sin(u * Math.PI);
            regrip = s * s * strength * kindScale;
        }

        return new FirstPersonGunPose(
                FP_GUN_PEAK_X * w - 0.004f * regrip,
                FP_GUN_PEAK_Y * w - 0.006f * press - 0.005f * regrip,
                FP_GUN_PEAK_Z * w + 0.011f * press + 0.004f * regrip,
                FP_GUN_PEAK_ROT_X_DEG * w + 1.35f * press - 0.65f * regrip,
                FP_GUN_PEAK_ROT_Y_DEG * w + 0.55f * press,
                FP_GUN_PEAK_ROT_Z_DEG * w + 1.40f * press - 0.85f * regrip,
                env.reachWeight()
        );
    }

    /**
     * Samples the third-person arm reach pose for either the left or right arm, adapted to player
     * head pitch and interaction kind. Blends cleanly over {@code tacz_first_to_third} or vanilla poses.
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
        float kindForwardScale = 1.0f;
        float pressPitch = -0.18f;
        float pressY = 0.16f;
        float pressZ = -0.52f;

        if (kind == DoorBlockClassifier.DoorKind.TRAPDOOR) {
            kindPitchOffset = 0.16f;
            pressPitch = -0.22f;
            pressY = 0.28f;
        } else if (kind == DoorBlockClassifier.DoorKind.FENCE_GATE) {
            kindPitchOffset = 0.10f;
        } else if (kind == DoorBlockClassifier.DoorKind.CONTAINER) {
            kindPitchOffset = 0.14f;
            kindForwardScale = 0.95f;
            pressPitch = -0.24f; // Lifting lid motion
            pressY = 0.30f;
            pressZ = -0.35f;
        } else if (kind == DoorBlockClassifier.DoorKind.SWITCH) {
            kindPitchOffset = -0.04f;
            kindForwardScale = 0.88f;
            pressPitch = -0.08f; // Crisp straight poke
            pressY = 0.04f;
            pressZ = -0.60f;
        }

        float sideSign = reachWithLeftArm ? 1.0f : -1.0f;
        float press = env.pressImpulse();

        float targetXRot = TP_BASE_PITCH_RAD + clampedHeadPitchRad * 0.65f + kindPitchOffset + pressPitch * press;
        float targetYRot = -TP_INWARD_YAW_RAD * sideSign;
        float targetZRot = TP_ROLL_RAD * sideSign;

        float blendWeight = clamp01(env.reachWeight() * Math.min(amp, 1.35f));
        float offsetX = -TP_INWARD_X_OFFSET * sideSign * blendWeight;
        float offsetY = (TP_VERTICAL_Y_OFFSET + pressY * press) * blendWeight;
        float offsetZ = (TP_FORWARD_Z_OFFSET * kindForwardScale + pressZ * press) * blendWeight;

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

    /**
     * C1-smooth ballistic launch curve: zero initial velocity (no abrupt jerk off the foregrip),
     * rapid mid-stroke acceleration, and cushioned arrival at 1.0.
     */
    public static float ballisticReachOut(float t) {
        float x = clamp01(t);
        if (x <= 0.0f) {
            return 0.0f;
        }
        if (x >= 1.0f) {
            return 1.0f;
        }
        float warped = (float) Math.pow(x, 0.78);
        return easeInOutQuintic(warped);
    }

    public static float easeInOutQuintic(float t) {
        float x = clamp01(t);
        return x * x * x * (x * (x * 6.0f - 15.0f) + 10.0f);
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
