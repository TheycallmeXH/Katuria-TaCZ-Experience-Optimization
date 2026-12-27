package com.katuria.taczopt.recoil;

import org.junit.jupiter.api.Test;

import java.util.EnumMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class RecoilShotSequenceAndTuningTest {

    @Test
    void autoSequenceAccumulatesHeatAndDecaysAcrossPause() {
        RecoilShotSequence seq = new RecoilShotSequence();
        RecoilShotSequence.Shot s0 = seq.next("p/0/ak47", 1000L, RecoilWeaponKind.RIFLE, RecoilFireMode.AUTO, 1L, 1.0);
        assertEquals(0.0, s0.count(), 1e-9);

        RecoilShotSequence.Shot s1 = seq.next("p/0/ak47", 1090L, RecoilWeaponKind.RIFLE, RecoilFireMode.AUTO, 1L, 1.0);
        assertEquals(1.0, s1.count(), 1e-9);

        RecoilShotSequence.Shot s2 = seq.next("p/0/ak47", 1180L, RecoilWeaponKind.RIFLE, RecoilFireMode.AUTO, 1L, 1.0);
        assertEquals(2.0, s2.count(), 1e-9);

        // Long pause > resetMs (370ms) fully resets sustained count to 0
        RecoilShotSequence.Shot afterPause = seq.next("p/0/ak47", 2000L, RecoilWeaponKind.RIFLE, RecoilFireMode.AUTO, 2L, 1.0);
        assertEquals(0.0, afterPause.count(), 1e-9);

        // Switching weapon resets immediately even with tiny dt
        RecoilShotSequence.Shot switched = seq.next("p/0/m4a1", 2050L, RecoilWeaponKind.RIFLE, RecoilFireMode.AUTO, 2L, 1.0);
        assertEquals(0.0, switched.count(), 1e-9);
    }

    @Test
    void burstSequenceTracksTriggerGroupAndResetsOnNewTrigger() {
        RecoilShotSequence seq = new RecoilShotSequence();
        RecoilFireMode burst3 = RecoilFireMode.burst(3, 900, 66L);
        assertNotNull(burst3);
        assertTrue(burst3.isMultiBurst());
        assertFalse(burst3.isSingle());

        assertEquals(0.0, seq.next("p/0/m16", 1000L, RecoilWeaponKind.RIFLE, burst3, 10L, 1.0).count(), 1e-9);
        assertEquals(1.0, seq.next("p/0/m16", 1066L, RecoilWeaponKind.RIFLE, burst3, 10L, 1.0).count(), 1e-9);
        assertEquals(2.0, seq.next("p/0/m16", 1132L, RecoilWeaponKind.RIFLE, burst3, 10L, 1.0).count(), 1e-9);
        // 4th shot wraps back to 0 because burst length is 3
        assertEquals(0.0, seq.next("p/0/m16", 1198L, RecoilWeaponKind.RIFLE, burst3, 10L, 1.0).count(), 1e-9);
        // New trigger group resets even if within spacing window
        seq.next("p/0/m16", 1264L, RecoilWeaponKind.RIFLE, burst3, 10L, 1.0);
        assertEquals(0.0, seq.next("p/0/m16", 1300L, RecoilWeaponKind.RIFLE, burst3, 11L, 1.0).count(), 1e-9);
    }

    @Test
    void rhythmResetScaleAcceleratesOrSlowsResetWindow() {
        RecoilShotSequence fastSeq = new RecoilShotSequence();
        RecoilShotSequence slowSeq = new RecoilShotSequence();
        fastSeq.next("g", 1000L, RecoilWeaponKind.RIFLE, RecoilFireMode.AUTO, 1L, 0.5);
        slowSeq.next("g", 1000L, RecoilWeaponKind.RIFLE, RecoilFireMode.AUTO, 1L, 1.5);

        // After 250ms pause, fast reset (0.5x of 370ms = 185ms) has fully reset to 0,
        // while slow reset (1.5x of 370ms = 555ms) retains high heat
        RecoilShotSequence.Shot fastShot = fastSeq.next("g", 1250L, RecoilWeaponKind.RIFLE, RecoilFireMode.AUTO, 2L, 0.5);
        RecoilShotSequence.Shot slowShot = slowSeq.next("g", 1250L, RecoilWeaponKind.RIFLE, RecoilFireMode.AUTO, 2L, 1.5);
        assertEquals(0.0, fastShot.count(), 1e-9);
        assertTrue(slowShot.count() > 0.8);
    }

    @Test
    void presetsAndAdsHipfireScalingComposeCleanly() {
        RecoilCurveTuning classic = RecoilCurveTuning.defaults();
        assertEquals(1.0, classic.effectivePitchGain(RecoilWeaponKind.RIFLE, RecoilFireMode.ModeType.AUTO, 0.0), 1e-9);
        assertEquals(1.0, classic.effectivePitchGain(RecoilWeaponKind.RIFLE, RecoilFireMode.ModeType.AUTO, 1.0), 1e-9);
        assertEquals(1.0, classic.effectiveYawGain(RecoilWeaponKind.RIFLE, RecoilFireMode.ModeType.AUTO, 1.0), 1e-9);

        RecoilCurveTuning competitive = new RecoilCurveTuning(
                true, true, RecoilCurvePreset.COMPETITIVE_TIGHT,
                1.0, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0, null, null
        );
        RecoilCurveTuning milsim = new RecoilCurveTuning(
                true, true, RecoilCurvePreset.MILSIM_HEAVY,
                1.0, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0, null, null
        );
        assertTrue(competitive.effectivePitchGain(RecoilWeaponKind.RIFLE, RecoilFireMode.ModeType.AUTO, 1.0)
                < classic.effectivePitchGain(RecoilWeaponKind.RIFLE, RecoilFireMode.ModeType.AUTO, 1.0));
        assertTrue(milsim.effectivePitchGain(RecoilWeaponKind.RIFLE, RecoilFireMode.ModeType.AUTO, 0.0)
                > classic.effectivePitchGain(RecoilWeaponKind.RIFLE, RecoilFireMode.ModeType.AUTO, 0.0));

        // ADS vs Hipfire smoothstep transition
        RecoilCurveTuning stanceTuned = new RecoilCurveTuning(
                true, true, RecoilCurvePreset.CUSTOM,
                1.0, 1.0, 1.0, 0.60, 1.20, 1.0, 1.0, 1.0, null, null
        );
        assertEquals(1.20, stanceTuned.effectiveStanceScale(0.0), 1e-9);
        assertEquals(0.90, stanceTuned.effectiveStanceScale(0.5), 1e-9);
        assertEquals(0.60, stanceTuned.effectiveStanceScale(1.0), 1e-9);
        // Out-of-bounds aiming progress clamps cleanly
        assertEquals(1.20, stanceTuned.effectiveStanceScale(-1.0), 1e-9);
        assertEquals(0.60, stanceTuned.effectiveStanceScale(2.5), 1e-9);
        assertEquals(1.20, stanceTuned.effectiveStanceScale(Double.NaN), 1e-9);
    }

    @Test
    void configBoundsClampInvalidAndZeroDisablesClassOrMode() {
        Map<RecoilWeaponKind, Double> classes = new EnumMap<>(RecoilWeaponKind.class);
        classes.put(RecoilWeaponKind.RIFLE, 0.0);
        classes.put(RecoilWeaponKind.SMG, 99.0);
        classes.put(RecoilWeaponKind.PISTOL, Double.NaN);

        Map<RecoilFireMode.ModeType, Double> modes = new EnumMap<>(RecoilFireMode.ModeType.class);
        modes.put(RecoilFireMode.ModeType.SEMI, 0.0);

        RecoilCurveTuning tuning = new RecoilCurveTuning(
                true, true, null,
                Double.NaN, -5.0, 99.0, 0.01, 10.0, Double.POSITIVE_INFINITY, -1.0, 50.0,
                classes, modes
        );

        assertEquals(RecoilCurvePreset.CLASSIC_FPS, tuning.preset);
        assertEquals(1.0, tuning.blend, 1e-9);
        assertEquals(0.10, tuning.vertical, 1e-9);
        assertEquals(2.00, tuning.horizontal, 1e-9);
        assertEquals(0.25, tuning.adsMultiplier, 1e-9);
        assertEquals(1.75, tuning.hipfireMultiplier, 1e-9);
        assertEquals(1.00, tuning.onsetSharpness, 1e-9);
        assertEquals(0.50, tuning.recoverySmoothness, 1e-9);
        assertEquals(1.60, tuning.rhythmResetScale, 1e-9);

        assertEquals(0.0, tuning.effectivePitchGain(RecoilWeaponKind.RIFLE, RecoilFireMode.ModeType.AUTO, 0.5), 1e-9);
        assertEquals(0.0, tuning.effectivePitchGain(RecoilWeaponKind.SMG, RecoilFireMode.ModeType.SEMI, 0.5), 1e-9);
        assertEquals(2.0, tuning.classGain(RecoilWeaponKind.SMG), 1e-9);
        assertEquals(1.0, tuning.classGain(RecoilWeaponKind.PISTOL), 1e-9);
    }
}
