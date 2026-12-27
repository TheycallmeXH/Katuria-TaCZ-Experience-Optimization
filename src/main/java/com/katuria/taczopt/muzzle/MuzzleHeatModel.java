package com.katuria.taczopt.muzzle;

/**
 * Pure-Java mathematical model for muzzle heat accumulation, cooling grace, linear cooldown,
 * and blackbody-inspired red-to-orange emissive glow color ramp.
 */
public final class MuzzleHeatModel {
    private static final double EPSILON = 1.0e-5;

    private MuzzleHeatModel() {
    }

    /**
     * Evaluates the cooled heat in {@code [0, 1]} at {@code nowSec}, given a stored heat value
     * last updated at {@code lastShotTimeSec}.
     */
    public static double computeHeat(
            double storedHeat,
            double lastShotTimeSec,
            double nowSec,
            MuzzleHeatProfile profile,
            double effectiveGraceSec
    ) {
        if (profile == null || !Double.isFinite(storedHeat) || storedHeat <= 0.0) {
            return 0.0;
        }
        double clampedStored = Math.min(1.0, storedHeat);
        if (!Double.isFinite(lastShotTimeSec) || !Double.isFinite(nowSec)) {
            return clampedStored;
        }
        double dt = nowSec - lastShotTimeSec;
        if (dt <= 0.0) {
            return clampedStored;
        }
        double grace = (Double.isFinite(effectiveGraceSec) && effectiveGraceSec > 0.0)
                ? effectiveGraceSec
                : 0.0;
        if (dt <= grace) {
            return clampedStored;
        }
        double coolingElapsed = dt - grace;
        double cooled = clampedStored - (coolingElapsed / profile.coolDownSeconds());
        return cooled <= EPSILON ? 0.0 : Math.min(1.0, cooled);
    }

    /**
     * Adds one valid shot's heat increment ({@code 1.0 / peakShots}), clamped to {@code [0, 1]}.
     */
    public static double applyShot(double currentHeat, MuzzleHeatProfile profile) {
        if (profile == null) {
            return 0.0;
        }
        double base = Double.isFinite(currentHeat) ? Math.max(0.0, Math.min(1.0, currentHeat)) : 0.0;
        return Math.min(1.0, base + profile.heatPerShot());
    }

    /**
     * Computes normalized visible glow progress in {@code [0, 1]} above {@code redStartRatio}.
     * Returns {@code 0.0} when heat is at or below {@code redStartRatio}.
     */
    public static double glowProgress(double heat, MuzzleHeatProfile profile) {
        if (profile == null || !Double.isFinite(heat)) {
            return 0.0;
        }
        double clampedHeat = Math.max(0.0, Math.min(1.0, heat));
        double start = profile.redStartRatio();
        if (clampedHeat <= start + EPSILON) {
            return 0.0;
        }
        double span = 1.0 - start;
        if (span <= EPSILON) {
            return 1.0;
        }
        double t = Math.max(0.0, Math.min(1.0, (clampedHeat - start) / span));
        // Responsive quadratic ease-out so glow becomes clearly readable shortly after redStartShots
        // instead of being crushed near zero by a flat smoothstep toe.
        return t * (1.25 - 0.25 * t);
    }

    /**
     * Evaluates the emissive RGB color and intensity for additive rendering.
     * Color transitions smoothly from dark ember red -> cherry red -> bright orange-red.
     */
    public static GlowColor evaluateColor(double heat, MuzzleHeatProfile profile, double brightness) {
        if (!Double.isFinite(brightness) || brightness <= EPSILON) {
            return GlowColor.NONE;
        }
        double progress = glowProgress(heat, profile);
        if (progress <= EPSILON) {
            return GlowColor.NONE;
        }

        double clampedBrightness = Math.max(0.0, Math.min(MuzzleHeatSettings.MAX_BRIGHTNESS, brightness));

        // Piece-wise smooth blackbody-inspired ramp:
        // u=0.00 -> dark ember red    (0.76, 0.04, 0.008)
        // u=0.45 -> cherry red        (1.00, 0.16, 0.020)
        // u=1.00 -> bright orange-red (1.00, 0.50, 0.080)
        double r;
        double g;
        double b;
        if (progress < 0.45) {
            double k = progress / 0.45;
            r = lerp(0.76, 1.00, k);
            g = lerp(0.04, 0.16, k);
            b = lerp(0.008, 0.020, k);
        } else {
            double k = (progress - 0.45) / 0.55;
            r = 1.00;
            g = lerp(0.16, 0.50, k);
            b = lerp(0.020, 0.080, k);
        }

        // Intensity rises from 0.28 at initial glow onset to 0.96 at peak (scaled by brightness)
        double baseIntensity = lerp(0.28, 0.96, Math.pow(progress, 0.78));
        double intensity = Math.max(0.0, Math.min(1.0, baseIntensity * clampedBrightness));

        float outR = clamp01((float) (r * intensity));
        float outG = clamp01((float) (g * intensity));
        float outB = clamp01((float) (b * intensity));
        float outIntensity = clamp01((float) intensity);
        if (outIntensity <= 1.0e-4f) {
            return GlowColor.NONE;
        }
        return new GlowColor(outR, outG, outB, outIntensity);
    }

    private static double lerp(double a, double b, double t) {
        return a + (b - a) * t;
    }

    private static float clamp01(float v) {
        if (!Float.isFinite(v) || v <= 0.0f) {
            return 0.0f;
        }
        return Math.min(1.0f, v);
    }

    public record GlowColor(float red, float green, float blue, float intensity) {
        public static final GlowColor NONE = new GlowColor(0.0f, 0.0f, 0.0f, 0.0f);

        public boolean isVisible() {
            return intensity > 1.0e-4f;
        }
    }
}
