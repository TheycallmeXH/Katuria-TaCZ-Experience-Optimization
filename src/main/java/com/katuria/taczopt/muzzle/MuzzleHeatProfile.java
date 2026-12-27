package com.katuria.taczopt.muzzle;

import java.util.Objects;

/**
 * Validated per-weapon heating and cooling curve parameters.
 * <p>
 * Guarantees {@code 0 < redStartShots < peakShots} and a finite positive {@code coolDownSeconds}.
 */
public final class MuzzleHeatProfile {
    private final int redStartShots;
    private final int peakShots;
    private final double coolDownSeconds;

    private MuzzleHeatProfile(int redStartShots, int peakShots, double coolDownSeconds) {
        this.redStartShots = redStartShots;
        this.peakShots = peakShots;
        this.coolDownSeconds = coolDownSeconds;
    }

    /**
     * Creates a validated profile, or returns {@code null} if any invariant is violated:
     * {@code 0 < redStartShots < peakShots}, {@code coolDownSeconds > 0}, and finite.
     */
    public static MuzzleHeatProfile ofValidated(int redStartShots, int peakShots, double coolDownSeconds) {
        if (!isValid(redStartShots, peakShots, coolDownSeconds)) {
            return null;
        }
        return new MuzzleHeatProfile(redStartShots, peakShots, coolDownSeconds);
    }

    /**
     * Creates a validated profile, throwing {@link IllegalArgumentException} if invalid.
     */
    public static MuzzleHeatProfile of(int redStartShots, int peakShots, double coolDownSeconds) {
        MuzzleHeatProfile profile = ofValidated(redStartShots, peakShots, coolDownSeconds);
        if (profile == null) {
            throw new IllegalArgumentException(
                    "Invalid MuzzleHeatProfile: redStartShots=" + redStartShots
                            + ", peakShots=" + peakShots
                            + ", coolDownSeconds=" + coolDownSeconds);
        }
        return profile;
    }

    public static boolean isValid(int redStartShots, int peakShots, double coolDownSeconds) {
        return redStartShots > 0
                && peakShots > redStartShots
                && Double.isFinite(coolDownSeconds)
                && coolDownSeconds > 0.0;
    }

    /**
     * Sanitizes possibly out-of-range user config values against a guaranteed-valid fallback.
     */
    public static MuzzleHeatProfile sanitize(
            int redStartShots,
            int peakShots,
            double coolDownSeconds,
            MuzzleHeatProfile fallback
    ) {
        Objects.requireNonNull(fallback, "fallback");
        MuzzleHeatProfile validated = ofValidated(redStartShots, peakShots, coolDownSeconds);
        return validated != null ? validated : fallback;
    }

    public int redStartShots() {
        return redStartShots;
    }

    public int peakShots() {
        return peakShots;
    }

    public double coolDownSeconds() {
        return coolDownSeconds;
    }

    /**
     * Normalized heat threshold in {@code (0, 1)} above which visible red glow starts.
     */
    public double redStartRatio() {
        return (double) redStartShots / (double) peakShots;
    }

    /**
     * Normalized heat added per valid fired round.
     */
    public double heatPerShot() {
        return 1.0 / (double) peakShots;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof MuzzleHeatProfile other)) {
            return false;
        }
        return redStartShots == other.redStartShots
                && peakShots == other.peakShots
                && Double.compare(coolDownSeconds, other.coolDownSeconds) == 0;
    }

    @Override
    public int hashCode() {
        return Objects.hash(redStartShots, peakShots, coolDownSeconds);
    }

    @Override
    public String toString() {
        return "MuzzleHeatProfile{redStart=" + redStartShots
                + ", peak=" + peakShots
                + ", coolDown=" + coolDownSeconds + "s}";
    }
}
