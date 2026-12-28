package com.katuria.taczopt.breath;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class HoldBreathModelTest {

    @Test
    void postureAndWeightScaleMaxHoldDurationMonotonically() {
        HoldBreathModel.Settings s = HoldBreathModel.Settings.defaults();

        double lightStanding = HoldBreathModel.computeMaxHoldDuration(HoldBreathModel.Posture.STANDING, 1.8F, s);
        double medStanding = HoldBreathModel.computeMaxHoldDuration(HoldBreathModel.Posture.STANDING, 3.5F, s);
        double heavyStanding = HoldBreathModel.computeMaxHoldDuration(HoldBreathModel.Posture.STANDING, 8.5F, s);

        assertTrue(lightStanding > medStanding, "Lighter weapons should allow longer hold breath");
        assertTrue(medStanding > heavyStanding, "Heavier weapons should shorten hold breath");
        assertEquals(5.0, medStanding, 1e-4);

        double medCrouch = HoldBreathModel.computeMaxHoldDuration(HoldBreathModel.Posture.CROUCHING, 3.5F, s);
        double medProne = HoldBreathModel.computeMaxHoldDuration(HoldBreathModel.Posture.PRONE, 3.5F, s);

        assertTrue(medProne > medCrouch && medCrouch > medStanding,
                "Prone > Crouching > Standing hold-breath duration");
        assertEquals(5.0 * 1.35, medCrouch, 1e-4);
        assertEquals(5.0 * 1.75, medProne, 1e-4);
    }

    @Test
    void holdModeSmoothlyCentersSteadinessAndRespectsRestCooldown() {
        HoldBreathModel model = new HoldBreathModel();
        HoldBreathModel.Settings s = HoldBreathModel.Settings.defaults();
        HoldBreathModel.Input holding = new HoldBreathModel.Input(
                true, true, true, false, HoldBreathModel.Posture.STANDING, 3.5F);
        HoldBreathModel.Input heldDown = new HoldBreathModel.Input(
                true, false, true, false, HoldBreathModel.Posture.STANDING, 3.5F);
        HoldBreathModel.Input released = new HoldBreathModel.Input(
                false, false, true, false, HoldBreathModel.Posture.STANDING, 3.5F);

        // Engage for 0.25s (> 0.20s engageSeconds) -> steadiness reaches 1.0 (full re-centering)
        model.step(0.05, holding, s);
        assertTrue(model.isHolding());
        assertTrue(model.getSteadiness() > 0.0F && model.getSteadiness() < 1.0F);
        for (int i = 0; i < 10; i++) {
            model.step(0.025, heldDown, s);
        }
        assertEquals(1.0F, model.getSteadiness(), 1e-4F);
        assertTrue(model.getBreathFraction() < 1.0F);

        // Release -> enters mandatory rest cooldown
        model.step(0.05, released, s);
        assertFalse(model.isHolding());
        assertEquals(HoldBreathModel.Phase.COOLDOWN, model.getPhase());
        assertTrue(model.getCooldownRemainingSeconds() >= (float) s.minRestCooldownSeconds() - 0.1F);

        // Trying to immediately re-engage during cooldown must be blocked
        model.step(0.05, holding, s);
        assertFalse(model.isHolding(), "Cannot re-engage hold breath while rest cooldown is active");

        // Wait out cooldown + recovery, then re-engage succeeds
        for (int i = 0; i < 80; i++) {
            model.step(0.05, released, s);
        }
        assertEquals(0.0F, model.getCooldownRemainingSeconds(), 1e-4F);
        assertEquals(0.0F, model.getSteadiness(), 1e-4F);

        model.step(0.02, holding, s);
        assertTrue(model.isHolding(), "Should re-engage cleanly once cooldown has elapsed");
    }

    @Test
    void toggleModeStartsStopsAndAutoCancelsOnUnAds() {
        HoldBreathModel model = new HoldBreathModel();
        HoldBreathModel.Settings base = HoldBreathModel.Settings.defaults();
        HoldBreathModel.Settings toggleSettings = new HoldBreathModel.Settings(
                true, true, base.baseDurationSeconds(), base.crouchDurationMultiplier(),
                base.proneDurationMultiplier(), base.weightImpact(), base.engageSeconds(),
                base.releaseSeconds(), 1.0, 0.5, base.recoverySeconds(),
                base.minResumeFraction(), true, base.exhaleGaspStrength()
        );

        // Single press starts holding even after key is released
        model.step(0.02, new HoldBreathModel.Input(true, true, true, false, HoldBreathModel.Posture.CROUCHING, 3.5F), toggleSettings);
        assertTrue(model.isHolding());
        model.step(0.10, new HoldBreathModel.Input(false, false, true, false, HoldBreathModel.Posture.CROUCHING, 3.5F), toggleSettings);
        assertTrue(model.isHolding(), "Toggle mode should keep holding after key release");

        // Second press turns it off
        model.step(0.02, new HoldBreathModel.Input(true, true, true, false, HoldBreathModel.Posture.CROUCHING, 3.5F), toggleSettings);
        assertFalse(model.isHolding());

        // Wait out short cooldown
        for (int i = 0; i < 30; i++) {
            model.step(0.05, new HoldBreathModel.Input(false, false, true, false, HoldBreathModel.Posture.CROUCHING, 3.5F), toggleSettings);
        }

        // Start again and drop ADS (canHold = false) -> auto cancels cleanly
        model.step(0.02, new HoldBreathModel.Input(true, true, true, false, HoldBreathModel.Posture.CROUCHING, 3.5F), toggleSettings);
        assertTrue(model.isHolding());
        model.step(0.05, new HoldBreathModel.Input(false, false, false, false, HoldBreathModel.Posture.CROUCHING, 3.5F), toggleSettings);
        assertFalse(model.isHolding());
    }

    @Test
    void fullExhaustionTriggersFullCooldownAndBoundedExhaleGasp() {
        HoldBreathModel model = new HoldBreathModel();
        HoldBreathModel.Settings s = HoldBreathModel.Settings.defaults();
        HoldBreathModel.Input press = new HoldBreathModel.Input(
                true, true, true, false, HoldBreathModel.Posture.STANDING, 3.5F);
        HoldBreathModel.Input hold = new HoldBreathModel.Input(
                true, false, true, false, HoldBreathModel.Posture.STANDING, 3.5F);

        model.step(0.02, press, s);
        for (int i = 0; i < 120; i++) {
            model.step(0.05, hold, s);
            if (!model.isHolding()) {
                break;
            }
        }

        assertFalse(model.isHolding(), "Should stop automatically when breath reaches 0");
        assertEquals(0.0F, model.getBreathFraction(), 1e-4F);
        assertEquals(HoldBreathModel.Phase.COOLDOWN, model.getPhase());
        assertEquals((float) s.restCooldownSeconds(), model.getCooldownRemainingSeconds(), 0.06F);

        // Exhale gasp is non-zero mid-window and strictly bounded
        model.step(0.25, hold, s);
        HoldBreathModel.ExhaleAngles gasp = model.sampleExhaleGasp(s.exhaleGaspStrength());
        assertTrue(Math.abs(gasp.pitch()) > 0.01F && Math.abs(gasp.pitch()) < 1.5F);
        assertFalse(model.isHolding(), "Keeping key held after exhaustion must require key release");

        // After gasp duration expires, exhale sway returns to exact zero
        for (int i = 0; i < 40; i++) {
            model.step(0.05, hold, s);
        }
        assertEquals(HoldBreathModel.ExhaleAngles.ZERO, model.sampleExhaleGasp(s.exhaleGaspStrength()));
    }

    @Test
    void damageInterruptsHoldBreathAndInvalidInputsRemainFinite() {
        HoldBreathModel model = new HoldBreathModel();
        HoldBreathModel.Settings s = HoldBreathModel.Settings.defaults();

        model.step(0.05, new HoldBreathModel.Input(true, true, true, false, HoldBreathModel.Posture.STANDING, 3.5F), s);
        assertTrue(model.isHolding());

        // Taking damage breaks hold breath immediately
        model.step(0.05, new HoldBreathModel.Input(true, false, true, true, HoldBreathModel.Posture.STANDING, 3.5F), s);
        assertFalse(model.isHolding());

        // Non-finite dt or weapon weight must never poison model state
        model.step(Double.NaN, new HoldBreathModel.Input(false, false, true, false, HoldBreathModel.Posture.STANDING, Float.NaN), s);
        model.step(Double.POSITIVE_INFINITY, new HoldBreathModel.Input(false, false, true, false, HoldBreathModel.Posture.STANDING, -5.0F), s);
        assertTrue(Float.isFinite(model.getSteadiness()));
        assertTrue(Float.isFinite(model.getBreathFraction()));
        assertTrue(Float.isFinite(model.getHudAlpha()));
        assertEquals(1.0, HoldBreathModel.weightDurationMultiplier(Float.NaN, 1.0), 1e-6);
    }
}
