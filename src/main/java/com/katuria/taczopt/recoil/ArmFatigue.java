package com.katuria.taczopt.recoil;

import com.katuria.taczopt.GunWeight;

/** Game-time seconds. Sampling never mutates the state, including extra scope render passes. */
final class ArmFatigue {
    private static final double BURST_GAP = 0.40;

    static final double FREQUENCY_SCALE_MIN = 0.2;
    static final double FREQUENCY_SCALE_MAX = 1.5;
    static final double FREQUENCY_SCALE_DEFAULT = 1.0;

    // Base low-frequency sway amplitudes (deg at gain = 1.0): ~1.7x legacy defaults.
    static final double PITCH_PRIMARY_AMP = 0.2125;   // 0.125 * 1.7
    static final double PITCH_SECONDARY_AMP = 0.0884; // 0.052 * 1.7
    static final double YAW_PRIMARY_AMP = 0.1581;     // 0.093 * 1.7
    static final double YAW_SECONDARY_AMP = 0.0765;   // 0.045 * 1.7
    static final double ROLL_AMP = 0.204;             // 0.120 * 1.7

    // Base sway frequencies (Hz at frequencyScale = 1.0): ~0.5x legacy defaults.
    static final double PITCH_PRIMARY_HZ = 3.55;      // 7.1 * 0.5
    static final double PITCH_SECONDARY_HZ = 6.15;    // 12.3 * 0.5
    static final double YAW_PRIMARY_HZ = 2.65;        // 5.3 * 0.5
    static final double YAW_SECONDARY_HZ = 4.85;      // 9.7 * 0.5
    static final double ROLL_HZ = 2.05;               // 4.1 * 0.5
    static final double YAW_PHASE_OFFSET = 0.7;

    // Soft-knee gain ceiling: linear 1:1 up to GAIN_KNEE, C1-smooth saturation strictly below GAIN_MAX.
    static final double GAIN_KNEE = 2.0;
    static final double GAIN_MAX = 3.0;

    record SwayAngles(double pitch, double yaw, double roll) {
        static final SwayAngles ZERO = new SwayAngles(0, 0, 0);
    }

    private double lastShot = Double.NEGATIVE_INFINITY;
    private double load;
    private double previousShake;

    void reset() {
        lastShot = Double.NEGATIVE_INFINITY;
        load = previousShake = 0;
    }

    void fire(double now, double buildSeconds, double recoverySeconds, double effort) {
        // No effort must allow recovery, even when the trigger is still held.
        if (!Double.isFinite(now) || !Double.isFinite(effort) || effort <= 0) {
            return;
        }
        if (now < lastShot) {
            reset();
        }
        double gap = now - lastShot;
        previousShake = shake(now, recoverySeconds);
        double work = (gap <= BURST_GAP + 1e-6 && Double.isFinite(buildSeconds) && buildSeconds > 0)
                ? gap * effort / buildSeconds
                : 0;
        load = Math.min(1, fatigue(now, recoverySeconds) + work);
        lastShot = now;
    }

    double fatigue(double now, double recoverySeconds) {
        if (!Double.isFinite(now)) {
            return 0;
        }
        if (!Double.isFinite(recoverySeconds) || recoverySeconds <= 0) {
            return 0;
        }
        double resting = Math.max(0, now - lastShot - BURST_GAP);
        return Math.max(0, load - resting / recoverySeconds);
    }

    double shake(double now, double recoverySeconds) {
        if (!Double.isFinite(now)) {
            return 0;
        }
        double age = Math.max(0, now - lastShot);
        double current = fatigue(now, recoverySeconds);
        if (current <= 0) {
            return 0;
        }
        // Rapid firing drives the tremor. Residual sway lingers while the arms recover.
        double envelope = 0.22 + 0.78 * Math.exp(-Math.max(0, age - BURST_GAP) / 0.19);
        double target = current * (0.35 + 0.65 * current) * envelope;
        return target + (previousShake - target) * Math.exp(-age / 0.055);
    }

    static double clampFrequencyScale(double frequencyScale) {
        if (!Double.isFinite(frequencyScale)) {
            return FREQUENCY_SCALE_DEFAULT;
        }
        return Math.max(FREQUENCY_SCALE_MIN, Math.min(FREQUENCY_SCALE_MAX, frequencyScale));
    }

    static double effectiveFrequency(double baseHz, double frequencyScale) {
        if (!Double.isFinite(baseHz) || baseHz <= 0) {
            return 0;
        }
        return baseHz * clampFrequencyScale(frequencyScale);
    }

    /**
     * Computes ADS fatigue build effort from stance and gun weight.
     * Crouching attenuates buildup rate only (never applied a second time to camera gain).
     */
    static double effectiveEffort(boolean crouching, double crouchEffort, float gunWeight, double weightStrength) {
        double stance = 1.0;
        if (crouching) {
            stance = Double.isFinite(crouchEffort) ? Math.max(0, Math.min(1, crouchEffort)) : 0.75;
        }
        double weight = (Double.isFinite(weightStrength) && weightStrength > 0)
                ? GunWeight.effort(gunWeight, weightStrength)
                : 1.0;
        return stance * weight;
    }

    /**
     * Computes bounded camera sway gain from current shake, user strength, and HandyCam synergy scale.
     * Linear 1:1 up to {@link #GAIN_KNEE}, then C1-smoothly compressed below {@link #GAIN_MAX}
     * to avoid harsh flat-top clipping when high strength combines with HandyCam intensity.
     */
    static double effectiveGain(boolean enabled, double shake, double strength, double handyCamScale) {
        if (!enabled || !Double.isFinite(shake) || !Double.isFinite(strength) || !Double.isFinite(handyCamScale)) {
            return 0;
        }
        if (shake <= 0 || strength <= 0 || handyCamScale <= 0) {
            return 0;
        }
        double raw = Math.min(1.0, shake) * Math.min(2.0, strength) * Math.min(2.0, handyCamScale);
        if (raw <= GAIN_KNEE) {
            return raw;
        }
        double headroom = GAIN_MAX - GAIN_KNEE;
        double excess = raw - GAIN_KNEE;
        return GAIN_KNEE + headroom * (excess / (headroom + excess));
    }

    /**
     * Evaluates bounded, zero-centred camera sway offsets (degrees) at continuous game time {@code timeSeconds}.
     * Pure function of time so 30/60/144+ FPS sampling produces identical curves without drift.
     */
    static SwayAngles sampleAngles(double timeSeconds, double gain, double frequencyScale) {
        if (!Double.isFinite(timeSeconds) || !Double.isFinite(gain) || gain <= 0) {
            return SwayAngles.ZERO;
        }
        double freqScale = clampFrequencyScale(frequencyScale);
        double phase = 2.0 * Math.PI * timeSeconds;
        double pitch = PITCH_PRIMARY_AMP * Math.sin(phase * effectiveFrequency(PITCH_PRIMARY_HZ, freqScale))
                + PITCH_SECONDARY_AMP * Math.sin(phase * effectiveFrequency(PITCH_SECONDARY_HZ, freqScale));
        double yaw = YAW_PRIMARY_AMP * Math.sin(phase * effectiveFrequency(YAW_PRIMARY_HZ, freqScale) + YAW_PHASE_OFFSET)
                + YAW_SECONDARY_AMP * Math.sin(phase * effectiveFrequency(YAW_SECONDARY_HZ, freqScale));
        double roll = ROLL_AMP * Math.sin(phase * effectiveFrequency(ROLL_HZ, freqScale));
        return new SwayAngles(gain * pitch, gain * yaw, gain * roll);
    }
}
