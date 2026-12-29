package com.katuria.taczopt.magcheck;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MagCheckProfileRegistryTest {
    @Test
    void loadsBundledProfilesAndCoversMajorFamilies() {
        MagCheckProfileRegistry reg = MagCheckProfileRegistry.loadBundled();
        assertTrue(reg.getFamilyIds().contains("ar_straight"));
        assertTrue(reg.getFamilyIds().contains("ak_rock"));
        assertTrue(reg.getFamilyIds().contains("pistol_grip"));
        assertTrue(reg.getFamilyIds().contains("smg_stick"));
        assertTrue(reg.getFamilyIds().contains("p90_top"));
        assertTrue(reg.getFamilyIds().contains("bullpup"));
        assertTrue(reg.getFamilyIds().contains("battle_rifle"));
        assertTrue(reg.getFamilyIds().contains("sniper_bolt"));
        assertTrue(reg.getFamilyIds().contains("lmg_mag"));
        assertTrue(reg.getFamilyIds().contains("lmg_box"));
        assertTrue(reg.getFamilyIds().contains("shotgun_mag"));
        assertTrue(reg.getFamilyIds().contains("drum"));
    }

    @Test
    void resolvesExpectedGunFamiliesAcrossPacks() {
        MagCheckProfileRegistry reg = MagCheckProfileRegistry.loadBundled();

        assertEquals("ar_straight", reg.resolve("tacz:m4a1", "rifle", true, 0, false).familyId());
        assertEquals("ak_rock", reg.resolve("tacz:ak47", "rifle", true, 0, false).familyId());
        assertEquals("p90_top", reg.resolve("tacz:p90", "smg", true, 0, false).familyId());
        assertEquals("pistol_grip", reg.resolve("tacz:glock_17", "pistol", true, 0, false).familyId());
        assertEquals("smg_stick", reg.resolve("tacz:hk_mp5a5", "smg", true, 0, false).familyId());
        assertEquals("bullpup", reg.resolve("tacz:aug", "rifle", true, 0, false).familyId());
        assertEquals("lmg_box", reg.resolve("tacz:m249", "mg", true, 0, false).familyId());
        assertEquals("lmg_mag", reg.resolve("tacz:rpk", "mg", true, 0, false).familyId());
        assertEquals("shotgun_mag", reg.resolve("tacz:aa12", "shotgun", true, 0, false).familyId());
        assertEquals("sniper_bolt", reg.resolve("tacz:ai_awp", "sniper", true, 0, false).familyId());

        // Pack-scout edge cases across Arcana ClassicR / CCRP / 82Laffey
        MagCheckProfile ngsw = reg.resolve("classicr:ngsw_r_renewed", "rifle", true, 0, false);
        assertFalse(ngsw.skip(), "classicr:ngsw_r_renewed must NOT be skipped");
        assertEquals("ar_straight", ngsw.familyId());
        assertEquals("sniper_bolt", reg.resolve("classicr:msr", "sniper", true, 0, false).familyId());
        assertEquals("ak_rock", reg.resolve("ccrp:ak74m_zenitco", "rifle", true, 0, false).familyId());
        assertEquals("pistol_grip", reg.resolve("laffey:glock19_custom", "pistol", true, 0, false).familyId());
    }

    @Test
    void skipsLaunchersTubeShotgunsRevolversAndNonMagazineFedWeapons() {
        MagCheckProfileRegistry reg = MagCheckProfileRegistry.loadBundled();

        // Non-magazine feed type always skipped regardless of gun ID
        assertTrue(reg.resolve("tacz:m4a1", "rifle", false, 0, false).skip());

        // Launchers, tube shotguns, lever actions, internal clip rifles, revolvers, miniguns
        String[] skipped = {
                "tacz:rpg7",
                "tacz:m320",
                "tacz:m870",
                "tacz:m1014",
                "tacz:spas_12",
                "tacz:db_short",
                "tacz:db_long",
                "tacz:m1866",
                "tacz:springfield1873",
                "tacz:minigun",
                "tacz:taurus500",
                "tacz:rhino357",
                "classicr:colt_python",
                "classicr:mgl_40mm",
                "ccrp:lmt_m203",
                "ccrp:requiem",
                "ccrp:springfield1873_tube_mag"
        };
        for (String gunId : skipped) {
            assertTrue(reg.resolve(gunId, "rifle", true, 0, false).skip(), "Expected skip for " + gunId);
        }
        assertTrue(reg.resolve("custom:any_launcher", "rpg", true, 0, false).skip());
    }

    @Test
    void extendedAndDrumMagTuningAdjustsDurationAndFamily() {
        MagCheckProfileRegistry reg = MagCheckProfileRegistry.loadBundled();
        MagCheckProfile std = reg.resolve("tacz:m4a1", "rifle", true, 0, false);
        MagCheckProfile ext2 = reg.resolve("tacz:m4a1", "rifle", true, 2, false);
        MagCheckProfile drum = reg.resolve("tacz:m4a1", "rifle", true, 3, true);

        assertTrue(ext2.totalDurationSec() > std.totalDurationSec());
        assertEquals("drum", drum.familyId());
        assertTrue(drum.totalDurationSec() > ext2.totalDurationSec());
    }

    @Test
    void verifiesCalibratedAxisSignsAndSpecialArchetypeCheckModes() {
        MagCheckProfileRegistry reg = MagCheckProfileRegistry.loadBundled();

        MagCheckProfile ar = reg.resolve("tacz:m4a1", "rifle", true, 0, false);
        assertEquals(MagCheckProfile.CheckMode.DETACH_WRIST_TURN, ar.checkMode());
        assertTrue(ar.gunCounterCantDeg()[0] < 0.0F, "Bottom-mag gun pitch must be negative (-X pitches muzzle UP)");
        assertTrue(ar.gunCounterCantDeg()[2] < 0.0F, "Bottom-mag gun roll must be negative (-Z exposes magwell)");
        assertTrue(ar.slapGunKickDeg()[0] < 0.0F, "Bottom palm-slap kick must pitch muzzle UP (-X)");
        assertTrue(ar.magInspectRotDeg()[0] >= 24.0F, "V2 wrist-turn must visibly present feed lips toward eyes");
        assertTrue(ar.gunInspectOffset()[0] < 0.0F, "Gun should shift right while mag shifts left for clearance");

        // P90 & all 4 variants -> WORKSPACE_TILT (zero detachment!)
        for (String p90Id : new String[]{"tacz:p90", "ccrp:p90_effen_90", "ccrp:p90_paw", "ccrp:p90_shround_s"}) {
            MagCheckProfile p90 = reg.resolve(p90Id, "smg", true, 0, false);
            assertEquals(MagCheckProfile.CheckMode.WORKSPACE_TILT, p90.checkMode(), "Expected WORKSPACE_TILT for " + p90Id);
            assertTrue(p90.gunCounterCantDeg()[0] < 0.0F);
            assertTrue(p90.gunCounterCantDeg()[2] >= 35.0F, "P90 top-mag roll must cant translucent mag clearly toward eyes");
            assertEquals(0.0F, p90.magInspectOffset()[1], 1e-5F, "P90 mag stays seated");
        }

        // True belt-fed top-cover LMGs -> TOP_COVER_PEEK; STANAG M249 SAW -> DETACH_WRIST_TURN (lmg_mag)
        for (String lmgId : new String[]{"tacz:m249", "classicr:m60", "tacz:pkm", "tacz:fn_evolys"}) {
            MagCheckProfile lmg = reg.resolve(lmgId, "mg", true, 0, false);
            assertEquals(MagCheckProfile.CheckMode.TOP_COVER_PEEK, lmg.checkMode(), "Expected TOP_COVER_PEEK for " + lmgId);
            assertTrue(lmg.gunCounterCantDeg()[0] > 0.0F, "Top-cover peek tilts muzzle slightly down (+X) to view feed tray");
            assertTrue(lmg.slapGunKickDeg()[0] > 0.0F, "Top-cover slam kicks downward (+X)");
        }
        MagCheckProfile stanagSaw = reg.resolve("ccrp:m249_saw", "mg", true, 0, false);
        assertEquals("lmg_mag", stanagSaw.familyId());
        assertEquals(MagCheckProfile.CheckMode.DETACH_WRIST_TURN, stanagSaw.checkMode());
    }
}
