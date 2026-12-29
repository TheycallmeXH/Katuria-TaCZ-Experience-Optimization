package com.katuria.taczopt.magcheck;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MagCheckSoundMatcherTest {
    @Test
    void rejectsPhantomMinecraftNamespaces() {
        assertTrue(MagCheckSoundMatcher.isPhantomNamespace("minecraft"));
        assertTrue(MagCheckSoundMatcher.isPhantomNamespace(""));
        assertTrue(MagCheckSoundMatcher.isPhantomNamespace(null));
        assertFalse(MagCheckSoundMatcher.isPhantomNamespace("tacz"));
        assertFalse(MagCheckSoundMatcher.isPhantomNamespace("ccrp"));
        assertFalse(MagCheckSoundMatcher.isPhantomNamespace("classicr"));
    }

    @Test
    void tieredMagInScoringPreventsMaghitHijack() {
        assertEquals(3, MagCheckSoundMatcher.magInTier(MagCheckSoundMatcher.fileName("m4a1/m4a1_reload_magin")));
        assertEquals(3, MagCheckSoundMatcher.magInTier(MagCheckSoundMatcher.fileName("fn_fal/fal_magin")));
        assertEquals(2, MagCheckSoundMatcher.magInTier(MagCheckSoundMatcher.fileName("ak/ak_magtap")));
        assertEquals(1, MagCheckSoundMatcher.magInTier(MagCheckSoundMatcher.fileName("g36k/g36k_maghit")));
        assertEquals(1, MagCheckSoundMatcher.magInTier(MagCheckSoundMatcher.fileName("p90/p90_reload_maghitwell")));
        assertTrue(
                MagCheckSoundMatcher.magInTier("g36k_magin") > MagCheckSoundMatcher.magInTier("g36k_maghit"),
                "Crisp magin must strictly beat pre-insert maghit"
        );
    }

    @Test
    void tieredMagOutIncludesMagoffAndRejectsBoltSlideDrop() {
        assertEquals(3, MagCheckSoundMatcher.magOutTier(MagCheckSoundMatcher.fileName("fn_fal/fal_magoff")));
        assertEquals(3, MagCheckSoundMatcher.magOutTier(MagCheckSoundMatcher.fileName("m4a1/m4a1_inspect_magout")));
        assertEquals(2, MagCheckSoundMatcher.magOutTier(MagCheckSoundMatcher.fileName("gun/gun_magpull")));
        assertEquals(1, MagCheckSoundMatcher.magOutTier(MagCheckSoundMatcher.fileName("gun/gun_magrelease")));

        // Negative token guards
        assertEquals(0, MagCheckSoundMatcher.magOutTier("m4a1_boltrelease_out"));
        assertEquals(0, MagCheckSoundMatcher.magOutTier("ak_mag_drop"));
        assertEquals(0, MagCheckSoundMatcher.magOutTier("gun_magdrop"));
        assertEquals(0, MagCheckSoundMatcher.magInTier("m249_cover_in"));
        assertEquals(0, MagCheckSoundMatcher.magInTier("pkm_belt_in"));
        assertEquals(0, MagCheckSoundMatcher.magInTier("glock_slide_magin"));
    }

    @Test
    void matchesLmgCoverOpenCloseAndClothAndP90WorkspaceTap() {
        assertTrue(MagCheckSoundMatcher.isCoverOpen("m249_reload_cover_open"));
        assertTrue(MagCheckSoundMatcher.isCoverOpen("pkm_reload_coveropen"));
        assertTrue(MagCheckSoundMatcher.isCoverOpen("evolys_reload_open"));
        assertFalse(MagCheckSoundMatcher.isCoverOpen("m4a1_mag_open"));

        assertTrue(MagCheckSoundMatcher.isCoverClose("m249_reload_fast_cover_close"));
        assertTrue(MagCheckSoundMatcher.isCoverClose("pkm_reload_coverclose"));
        assertTrue(MagCheckSoundMatcher.isCoverClose("evolys_reload_close"));
        assertFalse(MagCheckSoundMatcher.isCoverClose("m4a1_bolt_close"));

        assertTrue(MagCheckSoundMatcher.isClothCue("m249_reload_raise"));
        assertTrue(MagCheckSoundMatcher.isClothCue("cloth_move_4"));
        assertTrue(MagCheckSoundMatcher.isClothCue("pkm_reload_start"));
        assertFalse(MagCheckSoundMatcher.isClothCue("m4a1_reload_magout"));

        assertEquals(3, MagCheckSoundMatcher.workspaceTapTier("p90_reload_maghitwell"));
    }
}
