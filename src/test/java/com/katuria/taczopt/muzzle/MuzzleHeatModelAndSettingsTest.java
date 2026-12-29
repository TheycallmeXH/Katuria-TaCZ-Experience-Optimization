package com.katuria.taczopt.muzzle;

import com.katuria.taczopt.recoil.RecoilWeaponKind;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

final class MuzzleHeatModelAndSettingsTest {

    @Test
    void defaultClassProfilesMatchExpectedTableAndSkipRpgAndUnknown() {
        MuzzleHeatSettings defaults = MuzzleHeatSettings.defaults();

        assertEquals(MuzzleHeatProfile.of(13, 30, 6.0), defaults.resolveProfile("tacz:glock_17", RecoilWeaponKind.PISTOL));
        assertEquals(MuzzleHeatProfile.of(28, 64, 8.0), defaults.resolveProfile("tacz:hk_mp5a5", RecoilWeaponKind.SMG));
        assertEquals(MuzzleHeatProfile.of(24, 58, 10.0), defaults.resolveProfile("tacz:ak47", RecoilWeaponKind.RIFLE));
        assertEquals(MuzzleHeatProfile.of(75, 165, 15.0), defaults.resolveProfile("tacz:m249", RecoilWeaponKind.MG));
        assertEquals(MuzzleHeatProfile.of(8, 18, 8.0), defaults.resolveProfile("tacz:aa12", RecoilWeaponKind.SHOTGUN));
        assertEquals(MuzzleHeatProfile.of(13, 30, 10.0), defaults.resolveProfile("tacz:sr25", RecoilWeaponKind.DMR));
        assertEquals(MuzzleHeatProfile.of(6, 14, 12.0), defaults.resolveProfile("tacz:ai_awp", RecoilWeaponKind.SNIPER));

        assertNull(defaults.resolveProfile("tacz:rpg7", RecoilWeaponKind.RPG));
        assertNull(defaults.resolveProfile("custom:unknown_gun", null));
    }

    @Test
    void slowRofWeaponsReachGlowWithRealisticCadence() {
        MuzzleHeatSettings settings = MuzzleHeatSettings.defaults();

        // Bolt-action sniper: ~1.4s between shots; default 0.45s * 3.5 = 1.575s grace
        MuzzleHeatProfile sniper = settings.resolveProfile("tacz:ai_awp", RecoilWeaponKind.SNIPER);
        assertNotNull(sniper);
        double sniperGrace = settings.effectiveGraceSeconds(RecoilWeaponKind.SNIPER);
        assertTrue(sniperGrace > 1.4, "Sniper grace should cover bolt-action cycle time");

        MuzzleHeatTracker tracker = new MuzzleHeatTracker();
        MuzzleHeatKey sniperKey = new MuzzleHeatKey(1, "tacz:ai_awp|s=0");
        double t = 10.0;
        for (int i = 0; i < 7; i++) {
            t += 1.4;
            assertTrue(tracker.recordShot(sniperKey, sniper, sniperGrace, t, (long) (t * 1e9)));
        }
        assertEquals(7.0 / 14.0, tracker.getHeat(sniperKey, t), 1e-6);
        assertTrue(tracker.getGlow(sniperKey, t, 1.0).isVisible(), "7 sniper shots at 1.4s cadence must glow");

        // Pump shotgun: ~0.9s between shots; default 0.45s * 2.4 = 1.08s grace
        MuzzleHeatProfile shotgun = settings.resolveProfile("tacz:m870", RecoilWeaponKind.SHOTGUN);
        assertNotNull(shotgun);
        double shotgunGrace = settings.effectiveGraceSeconds(RecoilWeaponKind.SHOTGUN);
        assertTrue(shotgunGrace > 0.9, "Shotgun grace should cover pump-action cycle time");

        MuzzleHeatKey shotgunKey = new MuzzleHeatKey(1, "tacz:m870|s=1");
        t = 10.0;
        for (int i = 0; i < 9; i++) {
            t += 0.9;
            assertTrue(tracker.recordShot(shotgunKey, shotgun, shotgunGrace, t, (long) (t * 1e9)));
        }
        assertEquals(9.0 / 18.0, tracker.getHeat(shotgunKey, t), 1e-6);
        assertTrue(tracker.getGlow(shotgunKey, t, 1.0).isVisible(), "9 pump shotgun shots must glow");

        // DMR: ~0.55s between aimed shots; default 0.45s * 1.5 = 0.675s grace
        MuzzleHeatProfile dmr = settings.resolveProfile("tacz:sr25", RecoilWeaponKind.DMR);
        assertNotNull(dmr);
        double dmrGrace = settings.effectiveGraceSeconds(RecoilWeaponKind.DMR);
        assertTrue(dmrGrace > 0.55, "DMR grace should cover aimed follow-up cadence");
    }

    @Test
    void heatAccumulationGraceAndLinearCoolingWorkAccurately() {
        MuzzleHeatProfile rifle = MuzzleHeatProfile.of(18, 45, 10.0);
        double heat = 0.0;
        for (int i = 0; i < 45; i++) {
            heat = MuzzleHeatModel.applyShot(heat, rifle);
        }
        assertEquals(1.0, heat, 1e-9);
        // Clamped at 1.0 on further shots
        assertEquals(1.0, MuzzleHeatModel.applyShot(heat, rifle), 1e-9);

        // Within grace window: zero cooling
        assertEquals(1.0, MuzzleHeatModel.computeHeat(1.0, 100.0, 100.45, rifle, 0.45), 1e-9);
        // Halfway through 10s cooldown after 0.45s grace (t = 105.45)
        assertEquals(0.5, MuzzleHeatModel.computeHeat(1.0, 100.0, 105.45, rifle, 0.45), 1e-6);
        // Fully cooled after 10s + grace
        assertEquals(0.0, MuzzleHeatModel.computeHeat(1.0, 100.0, 110.45, rifle, 0.45), 1e-9);
        // Negative elapsed time does not increase heat
        assertEquals(0.6, MuzzleHeatModel.computeHeat(0.6, 100.0, 99.0, rifle, 0.45), 1e-9);
    }

    @Test
    void colorRampStaysBoundedAndTransitionsFromDarkRedToOrangeRed() {
        MuzzleHeatProfile rifle = MuzzleHeatProfile.of(18, 45, 10.0);
        double start = rifle.redStartRatio();

        // At or below redStartRatio -> invisible
        assertFalse(MuzzleHeatModel.evaluateColor(0.0, rifle, 1.0).isVisible());
        assertFalse(MuzzleHeatModel.evaluateColor(start, rifle, 1.0).isVisible());

        // Just above threshold -> clearly readable dark ember red (not crushed to near-zero)
        MuzzleHeatModel.GlowColor early = MuzzleHeatModel.evaluateColor(start + 0.08, rifle, 1.0);
        assertTrue(early.isVisible());
        assertTrue(early.red() >= 0.25f, "Early glow above redStartShots must be clearly visible, got " + early.red());
        assertTrue(early.red() > early.green() && early.green() >= early.blue());

        // Typical 25-round rifle burst (out of 30-round mag) must already show unmistakable red glow
        MuzzleHeatModel.GlowColor magDump25 = MuzzleHeatModel.evaluateColor(25.0 / 45.0, rifle, 1.0);
        assertTrue(magDump25.isVisible());
        assertTrue(magDump25.red() >= 0.45f, "25-round rifle burst should produce clear red glow, got " + magDump25.red());

        // Mid heat -> cherry red (brighter red than early)
        MuzzleHeatModel.GlowColor mid = MuzzleHeatModel.evaluateColor(0.70, rifle, 1.0);
        assertTrue(mid.red() > early.red());
        assertTrue(mid.intensity() > early.intensity());

        // Peak heat -> bright orange-red (higher green component relative to mid)
        MuzzleHeatModel.GlowColor peak = MuzzleHeatModel.evaluateColor(1.0, rifle, 1.0);
        assertTrue(peak.red() >= mid.red());
        assertTrue(peak.green() > mid.green());
        assertTrue(peak.intensity() >= mid.intensity());

        // Max brightness still strictly within [0, 1] and finite
        MuzzleHeatModel.GlowColor maxBright = MuzzleHeatModel.evaluateColor(1.0, rifle, 2.0);
        assertTrue(Float.isFinite(maxBright.red()) && maxBright.red() >= 0.0f && maxBright.red() <= 1.0f);
        assertTrue(Float.isFinite(maxBright.green()) && maxBright.green() >= 0.0f && maxBright.green() <= 1.0f);
        assertTrue(Float.isFinite(maxBright.blue()) && maxBright.blue() >= 0.0f && maxBright.blue() <= 1.0f);
        assertTrue(Float.isFinite(maxBright.intensity()) && maxBright.intensity() >= 0.0f && maxBright.intensity() <= 1.0f);

        // Zero / non-finite brightness -> invisible
        assertFalse(MuzzleHeatModel.evaluateColor(1.0, rifle, 0.0).isVisible());
        assertFalse(MuzzleHeatModel.evaluateColor(1.0, rifle, Double.NaN).isVisible());
        assertFalse(MuzzleHeatModel.evaluateColor(1.0, rifle, Double.POSITIVE_INFINITY).isVisible());
    }

    @Test
    void profileAndGunOverrideValidationRejectsInvalidValues() {
        // Invalid profile invariants
        assertNull(MuzzleHeatProfile.ofValidated(0, 10, 5.0));
        assertNull(MuzzleHeatProfile.ofValidated(-2, 10, 5.0));
        assertNull(MuzzleHeatProfile.ofValidated(10, 10, 5.0));
        assertNull(MuzzleHeatProfile.ofValidated(12, 10, 5.0));
        assertNull(MuzzleHeatProfile.ofValidated(5, 10, 0.0));
        assertNull(MuzzleHeatProfile.ofValidated(5, 10, -3.0));
        assertNull(MuzzleHeatProfile.ofValidated(5, 10, Double.NaN));
        assertNull(MuzzleHeatProfile.ofValidated(5, 10, Double.POSITIVE_INFINITY));
        assertNull(MuzzleHeatProfile.ofValidated(5, 10, Double.NEGATIVE_INFINITY));

        List<String> rawOverrides = List.of(
                "tacz:ak47=16,40,10.0",             // valid
                "TACZ:M249 = 40, 90, 15.5",         // valid (trimmed & lowercased)
                "tacz:rpg7=3,8,6.0",                // valid explicit override even for RPG
                "invalid_no_colon=10,20,5.0",       // invalid gun ID
                "tacz:bad_order=25,20,5.0",         // redStart > peak
                "tacz:equal=20,20,5.0",             // redStart == peak
                "tacz:zero_start=0,20,5.0",         // redStart == 0
                "tacz:neg_cool=5,20,-1.0",          // negative cooldown
                "tacz:nan_cool=5,20,NaN",           // NaN cooldown
                "tacz:inf_cool=5,20,Infinity",      // Inf cooldown
                "tacz:missing_field=5,20",          // malformed
                "just_garbage"                      // malformed
        );

        List<String> rejected = new ArrayList<>();
        Map<String, MuzzleHeatProfile> parsed = MuzzleHeatSettings.parseGunOverrides(rawOverrides, rejected);

        assertEquals(3, parsed.size());
        assertEquals(MuzzleHeatProfile.of(16, 40, 10.0), parsed.get("tacz:ak47"));
        assertEquals(MuzzleHeatProfile.of(40, 90, 15.5), parsed.get("tacz:m249"));
        assertEquals(MuzzleHeatProfile.of(3, 8, 6.0), parsed.get("tacz:rpg7"));
        assertEquals(9, rejected.size());

        MuzzleHeatSettings settings = new MuzzleHeatSettings(
                true,
                Double.NaN,         // sanitized to default 1.0
                Double.POSITIVE_INFINITY, // sanitized to default 0.45
                MuzzleHeatSettings.defaultClassProfiles(),
                parsed
        );
        assertEquals(MuzzleHeatSettings.DEFAULT_BRIGHTNESS, settings.brightness(), 1e-9);
        assertEquals(MuzzleHeatSettings.DEFAULT_COOLING_GRACE_SECONDS, settings.coolingGraceSeconds(), 1e-9);
        assertEquals(MuzzleHeatProfile.of(16, 40, 10.0), settings.resolveProfile("tacz:ak47", RecoilWeaponKind.RIFLE));
        assertEquals(MuzzleHeatProfile.of(3, 8, 6.0), settings.resolveProfile("tacz:rpg7", RecoilWeaponKind.RPG));
    }
}
