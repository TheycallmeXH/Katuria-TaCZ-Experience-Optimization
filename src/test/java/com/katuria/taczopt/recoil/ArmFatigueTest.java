package com.katuria.taczopt.recoil;

import com.katuria.taczopt.GunWeight;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ArmFatigueTest {
    @Test
    void weightChangesWorkNotRecoveryOrSingleShotStability() {
        for (float kg : new float[]{1, 3.5F, 8, 15.5F}) {
            for (double stance : new double[]{1, 0.75}) {
                double effort = stance * GunWeight.effort(kg, 1);
                var arms = new ArmFatigue();
                arms.fire(0, 3, 4, effort);
                assertEquals(0, arms.fatigue(0, 4));
                for (int i = 1; i <= 20; i++) arms.fire(i / 10.0, 3, 4, effort);
                assertEquals(2 * effort / 3, arms.fatigue(2, 4), 1e-8);
                assertEquals(2 * effort / 3 - 0.25, arms.fatigue(3.4, 4), 1e-8);
            }
        }
    }

    @Test
    void sustainedFireDependsOnDurationNotShotOrFrameCount() {
        for (int shotsPerSecond : new int[]{4, 10, 20}) {
            var arms = new ArmFatigue();
            double last = 0;
            for (int shot = 0; shot <= shotsPerSecond * 3; shot++) {
                double t = (double) shot / shotsPerSecond;
                arms.fire(t, 3, 4, 1);
                assertEquals(t / 3, arms.fatigue(t, 4), 1e-8);
                double shake = arms.shake(t + 0.04, 4);
                assertTrue(shake >= last && shake <= 1);
                for (int pass = 0; pass < 10; pass++) {
                    assertEquals(shake, arms.shake(t + 0.04, 4));
                }
                last = shake;
            }
            assertTrue(last > 0.9);
        }
    }

    @Test
    void crouchingCostsLessAndRestDoesNotInstantlyRefill() {
        var arms = new ArmFatigue();
        for (int i = 0; i <= 30; i++) arms.fire(i / 10.0, 3, 4, 0.75);
        assertEquals(0.75, arms.fatigue(3.4, 4), 1e-8);
        assertEquals(0.5, arms.fatigue(4.4, 4), 1e-8);
        assertTrue(arms.shake(4.4, 4) < arms.shake(3.1, 4));
        arms.fire(4.4, 3, 4, 1);
        assertEquals(0.5, arms.fatigue(4.4, 4), 1e-8);
        assertEquals(0, arms.shake(6.9, 4));
    }

    @Test
    void isolatedShotsAreStableAndSaturationResetsCleanly() {
        var arms = new ArmFatigue();
        for (int i = 0; i < 6; i++) arms.fire(i, 3, 4, 1);
        assertEquals(0, arms.shake(5.1, 4));
        for (int i = 0; i < 100; i++) arms.fire(6 + i / 10.0, 3, 4, 1);
        assertEquals(1, arms.fatigue(16, 4));
        arms.reset();
        assertEquals(0, arms.shake(16, 4));
    }

    @Test
    void handycamIntensityAndZoomCanOnlyScaleWithinLimits() {
        assertEquals(0.648, HandyCamCompat.combinedScale(1.296f, 0.5f), 1e-6);
        assertEquals(0, HandyCamCompat.combinedScale(0, 1));
        assertEquals(0, HandyCamCompat.combinedScale(Float.NaN, 1));
        assertEquals(2, HandyCamCompat.combinedScale(8, 2));
    }

    @Test
    void defaultSwayHas1Point7xAmplitudeAndHalfFrequency() {
        // Verify exact ~1.7x base amplitude scaling relative to legacy coefficients
        assertEquals(0.125 * 1.7, ArmFatigue.PITCH_PRIMARY_AMP, 1e-9);
        assertEquals(0.052 * 1.7, ArmFatigue.PITCH_SECONDARY_AMP, 1e-9);
        assertEquals(0.093 * 1.7, ArmFatigue.YAW_PRIMARY_AMP, 1e-9);
        assertEquals(0.045 * 1.7, ArmFatigue.YAW_SECONDARY_AMP, 1e-9);
        assertEquals(0.120 * 1.7, ArmFatigue.ROLL_AMP, 1e-9);

        // Verify exact ~0.5x base frequency scaling relative to legacy frequencies
        assertEquals(3.55, ArmFatigue.effectiveFrequency(ArmFatigue.PITCH_PRIMARY_HZ, 1.0), 1e-9);
        assertEquals(6.15, ArmFatigue.effectiveFrequency(ArmFatigue.PITCH_SECONDARY_HZ, 1.0), 1e-9);
        assertEquals(2.65, ArmFatigue.effectiveFrequency(ArmFatigue.YAW_PRIMARY_HZ, 1.0), 1e-9);
        assertEquals(4.85, ArmFatigue.effectiveFrequency(ArmFatigue.YAW_SECONDARY_HZ, 1.0), 1e-9);
        assertEquals(2.05, ArmFatigue.effectiveFrequency(ArmFatigue.ROLL_HZ, 1.0), 1e-9);

        // Sample over 20 seconds at 1000 Hz: check peak bounds and near-zero mean
        double maxPitch = 0, maxYaw = 0, maxRoll = 0;
        double sumPitch = 0, sumYaw = 0, sumRoll = 0;
        int samples = 20_000;
        for (int i = 0; i < samples; i++) {
            double t = i / 1000.0;
            ArmFatigue.SwayAngles a = ArmFatigue.sampleAngles(t, 1.0, 1.0);
            maxPitch = Math.max(maxPitch, Math.abs(a.pitch()));
            maxYaw = Math.max(maxYaw, Math.abs(a.yaw()));
            maxRoll = Math.max(maxRoll, Math.abs(a.roll()));
            sumPitch += a.pitch();
            sumYaw += a.yaw();
            sumRoll += a.roll();
        }
        // Peaks should be ~1.7x legacy (legacy max pitch ~0.177, yaw ~0.138, roll ~0.120)
        assertTrue(maxPitch > 0.28 && maxPitch <= ArmFatigue.PITCH_PRIMARY_AMP + ArmFatigue.PITCH_SECONDARY_AMP + 1e-9);
        assertTrue(maxYaw > 0.21 && maxYaw <= ArmFatigue.YAW_PRIMARY_AMP + ArmFatigue.YAW_SECONDARY_AMP + 1e-9);
        assertTrue(maxRoll > 0.20 && maxRoll <= ArmFatigue.ROLL_AMP + 1e-9);
        // Zero-centred sway
        assertEquals(0.0, sumPitch / samples, 1e-2);
        assertEquals(0.0, sumYaw / samples, 1e-2);
        assertEquals(0.0, sumRoll / samples, 1e-2);
    }

    @Test
    void frequencyScaleClampsToRangeAndDilatesTimeCleanly() {
        assertEquals(0.2, ArmFatigue.clampFrequencyScale(0.05), 1e-9);
        assertEquals(0.2, ArmFatigue.clampFrequencyScale(-1.0), 1e-9);
        assertEquals(1.5, ArmFatigue.clampFrequencyScale(3.0), 1e-9);
        assertEquals(1.0, ArmFatigue.clampFrequencyScale(Double.NaN), 1e-9);
        assertEquals(1.0, ArmFatigue.clampFrequencyScale(Double.POSITIVE_INFINITY), 1e-9);
        assertEquals(0.75, ArmFatigue.clampFrequencyScale(0.75), 1e-9);

        // Scaling frequency by s is mathematically identical to evaluating base frequency at t * s
        for (double scale : new double[]{0.2, 0.5, 1.0, 1.5}) {
            for (double t : new double[]{0.13, 0.87, 2.41, 7.65}) {
                ArmFatigue.SwayAngles scaled = ArmFatigue.sampleAngles(t, 1.25, scale);
                ArmFatigue.SwayAngles dilated = ArmFatigue.sampleAngles(t * scale, 1.25, 1.0);
                assertEquals(dilated.pitch(), scaled.pitch(), 1e-12);
                assertEquals(dilated.yaw(), scaled.yaw(), 1e-12);
                assertEquals(dilated.roll(), scaled.roll(), 1e-12);
            }
        }
    }

    @Test
    void gainIsLinearUpToKneeAndSmoothlyBoundedAboveWithoutFlatTopClipping() {
        // Linear 1:1 up to GAIN_KNEE (2.0)
        assertEquals(0.5, ArmFatigue.effectiveGain(true, 0.5, 1.0, 1.0), 1e-9);
        assertEquals(1.0, ArmFatigue.effectiveGain(true, 1.0, 1.0, 1.0), 1e-9);
        assertEquals(2.0, ArmFatigue.effectiveGain(true, 1.0, 2.0, 1.0), 1e-9);
        assertEquals(2.0, ArmFatigue.effectiveGain(true, 1.0, 1.0, 2.0), 1e-9);

        // Above knee: strictly monotonic (no harsh flat-top at 2.0) and strictly bounded < GAIN_MAX (3.0)
        double g225 = ArmFatigue.effectiveGain(true, 1.0, 1.5, 1.5); // raw = 2.25
        double g300 = ArmFatigue.effectiveGain(true, 1.0, 2.0, 1.5); // raw = 3.00
        double g400 = ArmFatigue.effectiveGain(true, 1.0, 2.0, 2.0); // raw = 4.00
        assertTrue(g225 > 2.0 && g225 < g300);
        assertTrue(g300 < g400);
        assertTrue(g400 < ArmFatigue.GAIN_MAX);
        assertEquals(2.20, g225, 1e-9);
        assertEquals(2.50, g300, 1e-9);
        assertEquals(2.0 + 2.0 / 3.0, g400, 1e-9);
    }

    @Test
    void crouchAttenuatesEffortOnlyWithoutDoubleAttenuation() {
        double standEffort = ArmFatigue.effectiveEffort(false, 0.75, 3.5F, 1.0);
        double crouchEffort = ArmFatigue.effectiveEffort(true, 0.75, 3.5F, 1.0);
        assertEquals(1.0, standEffort, 1e-9);
        assertEquals(0.75, crouchEffort, 1e-9);

        // After 2.0s of 10 RPS fire with buildSeconds=3.0:
        var standing = new ArmFatigue();
        var crouching = new ArmFatigue();
        for (int i = 0; i <= 20; i++) {
            double t = i / 10.0;
            standing.fire(t, 3.0, 4.0, standEffort);
            crouching.fire(t, 3.0, 4.0, crouchEffort);
        }
        double standGain = ArmFatigue.effectiveGain(true, standing.shake(2.05, 4.0), 1.0, 1.0);
        double crouchGain = ArmFatigue.effectiveGain(true, crouching.shake(2.05, 4.0), 1.0, 1.0);

        // Crouching meaningfully reduces shake via lower fatigue buildup (~35% reduction),
        // without double-multiplying gain by crouchEffort again (which would crush it below 50%).
        double ratio = crouchGain / standGain;
        assertTrue(ratio > 0.58 && ratio < 0.72, "Expected clean single-stage crouch ratio, got " + ratio);

        // crouchEffort = 0.0 prevents fatigue buildup while crouching
        assertEquals(0.0, ArmFatigue.effectiveEffort(true, 0.0, 8.0F, 1.0), 1e-9);
    }

    @Test
    void gunWeightAndHandyCamZoomScaleFatigueAndSwayPredictably() {
        double lightEffort = ArmFatigue.effectiveEffort(false, 0.75, 1.0F, 1.0);
        double refEffort = ArmFatigue.effectiveEffort(false, 0.75, 3.5F, 1.0);
        double heavyEffort = ArmFatigue.effectiveEffort(false, 0.75, 8.0F, 1.0);
        double disabledWeight = ArmFatigue.effectiveEffort(false, 0.75, 8.0F, 0.0);

        assertTrue(lightEffort < refEffort && refEffort < heavyEffort);
        assertEquals(1.0, disabledWeight, 1e-9);

        // High-magnification scope zoom compensation shrinks sway proportionally
        double ironScale = HandyCamCompat.combinedScale(1.0f, 1.0f);
        double scope8xScale = HandyCamCompat.combinedScale(1.0f, 0.25f);
        double ironGain = ArmFatigue.effectiveGain(true, 0.8, 1.0, ironScale);
        double scopeGain = ArmFatigue.effectiveGain(true, 0.8, 1.0, scope8xScale);
        assertEquals(ironGain * 0.25, scopeGain, 1e-9);

        ArmFatigue.SwayAngles ironAngles = ArmFatigue.sampleAngles(1.23, ironGain, 1.0);
        ArmFatigue.SwayAngles scopeAngles = ArmFatigue.sampleAngles(1.23, scopeGain, 1.0);
        assertEquals(ironAngles.pitch() * 0.25, scopeAngles.pitch(), 1e-12);
        assertEquals(ironAngles.yaw() * 0.25, scopeAngles.yaw(), 1e-12);
        assertEquals(ironAngles.roll() * 0.25, scopeAngles.roll(), 1e-12);
    }

    @Test
    void zeroCrouchEffortAllowsRecoveryDuringContinuedFire() {
        var arms = new ArmFatigue();
        for (int i = 0; i <= 30; i++) arms.fire(i / 10.0, 3, 4, 1);
        assertEquals(1, arms.fatigue(3, 4), 1e-8);
        for (int i = 31; i <= 75; i++) arms.fire(i / 10.0, 3, 4, 0);
        assertEquals(0, arms.shake(7.5, 4), 1e-9);
    }

    @Test
    void smoothRecoveryDecaysMonotonicallyToZeroAfterStoppingFire() {
        var arms = new ArmFatigue();
        for (int i = 0; i <= 30; i++) {
            arms.fire(i / 10.0, 3.0, 4.0, 1.0);
        }
        assertEquals(1.0, arms.fatigue(3.0, 4.0), 1e-8);

        double prevShake = arms.shake(3.4, 4.0);
        assertTrue(prevShake > 0.8);
        // Step through recovery window (3.4s to 7.4s) in 50ms increments
        for (int step = 1; step <= 80; step++) {
            double t = 3.4 + step * 0.05;
            double current = arms.shake(t, 4.0);
            assertTrue(current <= prevShake + 1e-12, "Shake should decay monotonically at t=" + t);
            prevShake = current;
        }
        assertEquals(0.0, arms.shake(7.45, 4.0), 1e-12);
        assertEquals(ArmFatigue.SwayAngles.ZERO, ArmFatigue.sampleAngles(7.45,
                ArmFatigue.effectiveGain(true, arms.shake(7.45, 4.0), 1.0, 1.0), 1.0));
    }

    @Test
    void disabledOrZeroStrengthProducesZeroShake() {
        assertEquals(0.0, ArmFatigue.effectiveGain(false, 1.0, 1.0, 1.0));
        assertEquals(0.0, ArmFatigue.effectiveGain(true, 1.0, 0.0, 1.0));
        assertEquals(0.0, ArmFatigue.effectiveGain(true, 1.0, -0.5, 1.0));
        assertEquals(0.0, ArmFatigue.effectiveGain(true, 1.0, 1.0, 0.0));
        assertEquals(0.0, ArmFatigue.effectiveGain(true, 0.0, 1.0, 1.0));
        assertEquals(0.0, ArmFatigue.effectiveGain(true, Double.NaN, 1.0, 1.0));

        assertEquals(ArmFatigue.SwayAngles.ZERO, ArmFatigue.sampleAngles(1.5, 0.0, 1.0));
        assertEquals(ArmFatigue.SwayAngles.ZERO, ArmFatigue.sampleAngles(1.5, -1.0, 1.0));
        assertEquals(ArmFatigue.SwayAngles.ZERO, ArmFatigue.sampleAngles(Double.NaN, 1.0, 1.0));
    }

    @Test
    void frameRateInvarianceAcross30_60_144Fps() {
        int[] fpsList = {30, 60, 144};
        double[] checkpoints = {0.5, 1.0, 1.5, 2.0, 2.5, 3.0, 3.5, 4.0, 5.0, 6.0};
        ArmFatigue.SwayAngles[] baseline = new ArmFatigue.SwayAngles[checkpoints.length];

        for (int fIdx = 0; fIdx < fpsList.length; fIdx++) {
            int fps = fpsList[fIdx];
            var arms = new ArmFatigue();
            // Simulate 3s of 10 RPS fire + 3.5s recovery, sampling camera every frame at `fps`
            int nextShot = 0;
            int totalFrames = fps * 7;
            for (int frame = 0; frame <= totalFrames; frame++) {
                double t = (double) frame / fps;
                while (nextShot <= 30 && nextShot / 10.0 <= t + 1e-12) {
                    arms.fire(nextShot / 10.0, 3.0, 4.0, 1.0);
                    nextShot++;
                }
                double shake = arms.shake(t, 4.0);
                double gain = ArmFatigue.effectiveGain(true, shake, 1.0, 1.0);
                ArmFatigue.sampleAngles(t, gain, 1.0);
            }

            // Re-run cleanly and evaluate exact checkpoints; sampling at any FPS must yield identical results
            var checkArms = new ArmFatigue();
            for (int s = 0; s <= 30; s++) {
                checkArms.fire(s / 10.0, 3.0, 4.0, 1.0);
                // Interleave fps-dependent number of camera queries between shots
                for (int q = 0; q < fps / 10; q++) {
                    double qt = s / 10.0 + (q + 0.5) / fps;
                    double qGain = ArmFatigue.effectiveGain(true, checkArms.shake(qt, 4.0), 1.0, 1.0);
                    ArmFatigue.sampleAngles(qt, qGain, 1.0);
                }
            }
            for (int c = 0; c < checkpoints.length; c++) {
                double t = checkpoints[c];
                double gain = ArmFatigue.effectiveGain(true, checkArms.shake(t, 4.0), 1.0, 1.0);
                ArmFatigue.SwayAngles actual = ArmFatigue.sampleAngles(t, gain, 1.0);
                if (fIdx == 0) {
                    baseline[c] = actual;
                } else {
                    assertEquals(baseline[c].pitch(), actual.pitch(), 1e-12, "Pitch mismatch at fps=" + fps + " t=" + t);
                    assertEquals(baseline[c].yaw(), actual.yaw(), 1e-12, "Yaw mismatch at fps=" + fps + " t=" + t);
                    assertEquals(baseline[c].roll(), actual.roll(), 1e-12, "Roll mismatch at fps=" + fps + " t=" + t);
                }
            }
        }
    }
}
