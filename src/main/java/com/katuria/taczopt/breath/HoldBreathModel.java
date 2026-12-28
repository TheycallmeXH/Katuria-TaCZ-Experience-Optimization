package com.katuria.taczopt.breath;

/**
 * Pure-Java, frame-rate-independent state machine for the tactical FPS Hold Breath system.
 * <p>
 * Computes weapon-weight and posture scaled hold-breath duration, smooth steadiness envelope
 * (re-centering HandyCam &amp; ArmFatigue sway), configurable post-hold rest cooldown, lung recovery,
 * and optional bounded exhale-gasp wobble on full depletion.
 */
public final class HoldBreathModel {
    public static final float REFERENCE_WEAPON_WEIGHT = 3.5F;
    private static final double MIN_WEIGHT_MULT = 0.55;
    private static final double MAX_WEIGHT_MULT = 1.45;
    private static final double EXHALE_GASP_DURATION_SECONDS = 1.45;
    private static final double COOLDOWN_RECOVERY_RATE_SCALE = 0.55;
    private static final double MIN_HOLD_SECONDS_FOR_COOLDOWN = 0.05;

    public enum Posture {
        STANDING,
        CROUCHING,
        PRONE
    }

    public enum Phase {
        READY,
        HOLDING,
        COOLDOWN,
        RECOVERING
    }

    public record Settings(
            boolean enabled,
            boolean toggleMode,
            double baseDurationSeconds,
            double crouchDurationMultiplier,
            double proneDurationMultiplier,
            double weightImpact,
            double engageSeconds,
            double releaseSeconds,
            double restCooldownSeconds,
            double minRestCooldownSeconds,
            double recoverySeconds,
            double minResumeFraction,
            boolean cancelOnDamage,
            double exhaleGaspStrength
    ) {
        public static Settings defaults() {
            return new Settings(
                    true,
                    false,
                    5.0,
                    1.35,
                    1.75,
                    1.0,
                    0.20,
                    0.30,
                    3.0,
                    1.2,
                    5.0,
                    0.25,
                    true,
                    0.55
            );
        }
    }

    public record Input(
            boolean keyDown,
            boolean keyJustPressed,
            boolean canHold,
            boolean tookDamage,
            Posture posture,
            float weaponWeight
    ) {
    }

    public record ExhaleAngles(float pitch, float yaw, float roll) {
        public static final ExhaleAngles ZERO = new ExhaleAngles(0.0F, 0.0F, 0.0F);
    }

    private double breath = 1.0;
    private double steadinessLinear = 0.0;
    private double cooldownRemaining = 0.0;
    private double cooldownTotal = 0.0;
    private double holdElapsed = 0.0;
    private double holdStartBreath = 1.0;
    private double gaspElapsed = EXHALE_GASP_DURATION_SECONDS;
    private double hudAlpha = 0.0;
    private boolean holding = false;
    private boolean requireKeyRelease = false;
    private boolean damageBreakRelease = false;

    public void reset() {
        breath = 1.0;
        steadinessLinear = 0.0;
        cooldownRemaining = 0.0;
        cooldownTotal = 0.0;
        holdElapsed = 0.0;
        holdStartBreath = 1.0;
        gaspElapsed = EXHALE_GASP_DURATION_SECONDS;
        hudAlpha = 0.0;
        holding = false;
        requireKeyRelease = false;
        damageBreakRelease = false;
    }

    /**
     * Advances the state machine by {@code dtSeconds}. Safe for arbitrary refresh rates and invalid dt values.
     */
    public void step(double dtSeconds, Input input, Settings settings) {
        if (!Double.isFinite(dtSeconds) || dtSeconds <= 0.0) {
            return;
        }
        double dt = Math.min(dtSeconds, 0.10);
        if (input == null || settings == null || !settings.enabled()) {
            reset();
            return;
        }

        Posture posture = input.posture() != null ? input.posture() : Posture.STANDING;

        if (!input.keyDown()) {
            requireKeyRelease = false;
        }

        boolean interruptedByDamage = settings.cancelOnDamage() && input.tookDamage();

        if (holding) {
            if (!input.canHold() || interruptedByDamage) {
                endHold(false, interruptedByDamage, settings);
                if (!settings.toggleMode() && input.keyDown()) {
                    requireKeyRelease = true;
                }
            } else if (settings.toggleMode()) {
                if (input.keyJustPressed()) {
                    endHold(false, false, settings);
                }
            } else if (!input.keyDown()) {
                endHold(false, false, settings);
            }
        } else {
            boolean wantsStart = settings.toggleMode()
                    ? input.keyJustPressed()
                    : (input.keyDown() && !requireKeyRelease);
            if (wantsStart && input.canHold() && !interruptedByDamage && canStartHold(settings)) {
                holding = true;
                holdElapsed = 0.0;
                holdStartBreath = breath;
                damageBreakRelease = false;
                gaspElapsed = EXHALE_GASP_DURATION_SECONDS;
            }
        }

        if (holding) {
            double maxDuration = computeMaxHoldDuration(posture, input.weaponWeight(), settings);
            holdElapsed += dt;
            breath -= dt / maxDuration;
            if (breath <= 0.0) {
                breath = 0.0;
                endHold(true, false, settings);
                if (!settings.toggleMode() && input.keyDown()) {
                    requireKeyRelease = true;
                }
            }
        } else {
            if (cooldownRemaining > 0.0) {
                cooldownRemaining = Math.max(0.0, cooldownRemaining - dt);
                if (cooldownRemaining <= 0.0) {
                    cooldownTotal = 0.0;
                }
            }
            double recoverySec = clamp(settings.recoverySeconds(), 0.5, 60.0);
            double postureRecoveryScale = postureRecoveryMultiplier(posture);
            double rateScale = cooldownRemaining > 0.0 ? COOLDOWN_RECOVERY_RATE_SCALE : 1.0;
            breath = clamp(breath + (dt / recoverySec) * postureRecoveryScale * rateScale, 0.0, 1.0);
        }

        if (gaspElapsed < EXHALE_GASP_DURATION_SECONDS) {
            gaspElapsed = Math.min(EXHALE_GASP_DURATION_SECONDS, gaspElapsed + dt);
        }

        double engageSec = clamp(settings.engageSeconds(), 0.02, 2.0);
        double releaseSec = clamp(settings.releaseSeconds(), 0.02, 2.0);
        if (holding) {
            steadinessLinear = Math.min(1.0, steadinessLinear + dt / engageSec);
            damageBreakRelease = false;
        } else {
            double releaseMultiplier = damageBreakRelease ? 2.5 : 1.0;
            steadinessLinear = Math.max(0.0, steadinessLinear - (dt / releaseSec) * releaseMultiplier);
            if (steadinessLinear <= 0.0) {
                damageBreakRelease = false;
            }
        }

        boolean hudVisible = holding || cooldownRemaining > 0.0 || breath < 0.995;
        double targetAlpha = hudVisible ? 1.0 : 0.0;
        double fadeRate = hudVisible ? 7.5 : 3.2;
        hudAlpha += (targetAlpha - hudAlpha) * Math.min(1.0, dt * fadeRate);
        if (hudAlpha < 0.002 && !hudVisible) {
            hudAlpha = 0.0;
        }
    }

    private void endHold(boolean exhausted, boolean fromDamage, Settings settings) {
        holding = false;
        damageBreakRelease = fromDamage;
        double fullRest = clamp(settings.restCooldownSeconds(), 0.0, 30.0);
        double minRest = clamp(settings.minRestCooldownSeconds(), 0.0, fullRest);

        if (exhausted) {
            cooldownTotal = fullRest;
            cooldownRemaining = fullRest;
            gaspElapsed = 0.0;
        } else if (holdElapsed >= MIN_HOLD_SECONDS_FOR_COOLDOWN && fullRest > 0.0) {
            double spent = clamp(holdStartBreath - breath, 0.0, 1.0);
            double depletionFactor = Math.max(spent, 1.0 - breath);
            double rest = minRest + (fullRest - minRest) * clamp(depletionFactor, 0.0, 1.0);
            cooldownTotal = rest;
            cooldownRemaining = rest;
        }
        holdElapsed = 0.0;
    }

    public boolean canStartHold(Settings settings) {
        double minResume = clamp(settings.minResumeFraction(), 0.05, 1.0);
        return cooldownRemaining <= 0.0 && breath >= minResume - 1e-6;
    }

    public static double computeMaxHoldDuration(Posture posture, float weaponWeight, Settings settings) {
        double base = clamp(settings.baseDurationSeconds(), 0.5, 30.0);
        double postureMult = switch (posture != null ? posture : Posture.STANDING) {
            case CROUCHING -> clamp(settings.crouchDurationMultiplier(), 1.0, 3.0);
            case PRONE -> clamp(settings.proneDurationMultiplier(), 1.0, 4.0);
            case STANDING -> 1.0;
        };
        double weightMult = weightDurationMultiplier(weaponWeight, settings.weightImpact());
        return Math.max(0.5, base * postureMult * weightMult);
    }

    public static double weightDurationMultiplier(float weaponWeight, double weightImpact) {
        if (!(weaponWeight > 0.0F) || !Float.isFinite(weaponWeight) || !Double.isFinite(weightImpact)) {
            return 1.0;
        }
        double impact = clamp(weightImpact, 0.0, 2.0);
        if (impact <= 0.0) {
            return 1.0;
        }
        double ratio = REFERENCE_WEAPON_WEIGHT / (double) weaponWeight;
        double raw = Math.pow(ratio, 0.50 * impact);
        return clamp(raw, MIN_WEIGHT_MULT, MAX_WEIGHT_MULT);
    }

    private static double postureRecoveryMultiplier(Posture posture) {
        return switch (posture) {
            case CROUCHING -> 1.15;
            case PRONE -> 1.30;
            case STANDING -> 1.0;
        };
    }

    /** C1-smooth steadiness factor in [0, 1]: 0 = normal sway, 1 = fully centered & locked steady. */
    public float getSteadiness() {
        double s = clamp(steadinessLinear, 0.0, 1.0);
        return (float) (s * s * (3.0 - 2.0 * s));
    }

    public boolean isHolding() {
        return holding;
    }

    public Phase getPhase() {
        if (holding) {
            return Phase.HOLDING;
        }
        if (cooldownRemaining > 0.0) {
            return Phase.COOLDOWN;
        }
        if (breath < 0.999) {
            return Phase.RECOVERING;
        }
        return Phase.READY;
    }

    public float getBreathFraction() {
        return (float) clamp(breath, 0.0, 1.0);
    }

    public float getCooldownRemainingSeconds() {
        return (float) Math.max(0.0, cooldownRemaining);
    }

    /** Returns remaining cooldown ratio in [0, 1] (1 = cooldown just began, 0 = ready). */
    public float getCooldownFraction() {
        if (cooldownRemaining <= 0.0 || cooldownTotal <= 1e-6) {
            return 0.0F;
        }
        return (float) clamp(cooldownRemaining / cooldownTotal, 0.0, 1.0);
    }

    public float getHudAlpha() {
        return (float) clamp(hudAlpha, 0.0, 1.0);
    }

    /**
     * Bounded, zero-centered exhale gasp camera sway triggered briefly after complete lung exhaustion.
     */
    public ExhaleAngles sampleExhaleGasp(double strength) {
        if (gaspElapsed >= EXHALE_GASP_DURATION_SECONDS || !Double.isFinite(strength) || strength <= 0.0) {
            return ExhaleAngles.ZERO;
        }
        double clampedStrength = clamp(strength, 0.0, 2.0);
        double u = clamp(gaspElapsed / EXHALE_GASP_DURATION_SECONDS, 0.0, 1.0);
        double sinEnv = Math.sin(Math.PI * u);
        if (sinEnv <= 1e-6) {
            return ExhaleAngles.ZERO;
        }
        double envelope = Math.pow(sinEnv, 1.5) * (1.0 - 0.35 * u);
        double pitch = 0.75 * clampedStrength * envelope * Math.sin(2.0 * Math.PI * u * 1.35);
        double yaw = 0.28 * clampedStrength * envelope * Math.sin(2.0 * Math.PI * u * 0.95 + 0.7);
        double roll = 0.35 * clampedStrength * envelope * Math.sin(2.0 * Math.PI * u * 1.10 + 1.2);
        return new ExhaleAngles((float) pitch, (float) yaw, (float) roll);
    }

    private static double clamp(double value, double min, double max) {
        if (!Double.isFinite(value)) {
            return min;
        }
        return Math.max(min, Math.min(max, value));
    }
}
