package com.katuria.taczopt.muzzle;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class MuzzleHeatTrackerAndCacheTest {

    @Test
    void shotDeduplicationCountsMultiPelletOrDuplicateCallbacksExactlyOnce() {
        MuzzleHeatTracker tracker = new MuzzleHeatTracker(32, 12_000_000L);
        MuzzleHeatProfile shotgun = MuzzleHeatProfile.of(6, 14, 8.0);
        MuzzleHeatKey key = new MuzzleHeatKey(42, "tacz:m870|s=0");

        long baseNanos = 1_000_000_000L;
        double nowSec = 10.0;

        // Simulate 8 pellets / duplicate callbacks arriving within 2ms of one trigger pull
        assertTrue(tracker.recordShot(key, shotgun, 1.08, nowSec, baseNanos));
        for (int pellet = 1; pellet < 8; pellet++) {
            assertFalse(tracker.recordShot(key, shotgun, 1.08, nowSec, baseNanos + pellet * 250_000L),
                    "Duplicate callback within dedup window must be rejected");
        }
        assertEquals(1.0 / 14.0, tracker.getHeat(key, nowSec), 1e-9,
                "One trigger pull must increment heat exactly once");

        // Next real shot after 15ms (> 12ms dedup window) is accepted
        assertTrue(tracker.recordShot(key, shotgun, 1.08, nowSec + 0.015, baseNanos + 15_000_000L));
        assertEquals(2.0 / 14.0, tracker.getHeat(key, nowSec + 0.015), 1e-9);
    }

    @Test
    void heatIsIsolatedPerPlayerAndPerGunInstance() {
        MuzzleHeatTracker tracker = new MuzzleHeatTracker();
        MuzzleHeatProfile rifle = MuzzleHeatProfile.of(18, 45, 10.0);

        MuzzleHeatKey player1Slot0 = new MuzzleHeatKey(101, "tacz:ak47|s=0");
        MuzzleHeatKey player1Slot1 = new MuzzleHeatKey(101, "tacz:ak47|s=1");
        MuzzleHeatKey player1Slot0Suppressor = new MuzzleHeatKey(101, "tacz:ak47|s=0|0=tacz:muzzle_silencer_ursus");
        MuzzleHeatKey player2Slot0 = new MuzzleHeatKey(202, "tacz:ak47|s=0");

        long nanos = 5_000_000_000L;
        double t = 5.0;
        for (int i = 0; i < 25; i++) {
            nanos += 100_000_000L;
            t += 0.1;
            assertTrue(tracker.recordShot(player1Slot0, rifle, 0.45, t, nanos));
        }

        assertEquals(25.0 / 45.0, tracker.getHeat(player1Slot0, t), 1e-6);
        assertEquals(0.0, tracker.getHeat(player1Slot1, t), 1e-9,
                "Second identical gun in another slot must stay cold");
        assertEquals(0.0, tracker.getHeat(player1Slot0Suppressor, t), 1e-9,
                "Swapping muzzle attachment must not inherit old barrel heat");
        assertEquals(0.0, tracker.getHeat(player2Slot0, t), 1e-9,
                "Different player holding same gun model must stay cold");
    }

    @Test
    void trackerEnforcesBoundedCapacityAndLifecycleCleanup() {
        MuzzleHeatTracker tracker = new MuzzleHeatTracker(3, 0L);
        MuzzleHeatProfile pistol = MuzzleHeatProfile.of(10, 24, 6.0);

        MuzzleHeatKey k1 = new MuzzleHeatKey(1, "tacz:glock_17|s=0");
        MuzzleHeatKey k2 = new MuzzleHeatKey(1, "tacz:glock_17|s=1");
        MuzzleHeatKey k3 = new MuzzleHeatKey(2, "tacz:glock_17|s=0");
        MuzzleHeatKey k4 = new MuzzleHeatKey(3, "tacz:glock_17|s=0");

        tracker.recordShot(k1, pistol, 0.45, 1.0, 1000L);
        tracker.recordShot(k2, pistol, 0.45, 1.1, 2000L);
        tracker.recordShot(k3, pistol, 0.45, 1.2, 3000L);
        assertEquals(3, tracker.size());

        // Touch k1 so k2 becomes least-recently-used
        assertTrue(tracker.getHeat(k1, 1.3) > 0.0);

        // Inserting k4 evicts k2 (LRU)
        tracker.recordShot(k4, pistol, 0.45, 1.4, 4000L);
        assertEquals(3, tracker.size());
        assertEquals(0.0, tracker.getHeat(k2, 1.4), 1e-9);
        assertTrue(tracker.getHeat(k1, 1.4) > 0.0);

        // Removing entity 1 removes k1 but leaves entities 2 & 3
        tracker.removeEntity(1);
        assertEquals(2, tracker.size());
        assertEquals(0.0, tracker.getHeat(k1, 1.4), 1e-9);
        assertTrue(tracker.getHeat(k3, 1.4) > 0.0);

        // Lazy pruning when cooled to zero
        assertEquals(0.0, tracker.getHeat(k3, 20.0), 1e-9);
        assertEquals(1, tracker.size());

        // Full clear
        tracker.clear();
        assertEquals(0, tracker.size());
    }

    @Test
    void boundedPartCacheHandlesPositiveNegativeEvictionAndInvalidation() {
        BoundedPartCache<String, String> cache = new BoundedPartCache<>(2);

        cache.putPositive("gun_a", "muzzle_default");
        cache.putNegative("gun_kar98");

        assertTrue(cache.containsKey("gun_a"));
        assertEquals("muzzle_default", cache.get("gun_a"));
        assertFalse(cache.isNegativeHit("gun_a"));

        assertTrue(cache.containsKey("gun_kar98"));
        assertNull(cache.get("gun_kar98"));
        assertTrue(cache.isNegativeHit("gun_kar98"));

        // Touch gun_a so gun_kar98 is LRU, then insert gun_b
        assertEquals("muzzle_default", cache.get("gun_a"));
        cache.putPositive("gun_b", "barrel");
        assertEquals(2, cache.size());
        assertFalse(cache.containsKey("gun_kar98"));
        assertTrue(cache.containsKey("gun_a"));
        assertTrue(cache.containsKey("gun_b"));

        cache.clear();
        assertEquals(0, cache.size());
        assertFalse(cache.containsKey("gun_a"));
    }

    @Test
    void muzzlePartNameClassificationPrioritizesBuiltInMuzzleAndExcludesHelpers() {
        // Tier 1: standard TaCZ built-in muzzle (including gunpack compact naming)
        assertEquals(1, MuzzlePartLocator.classifyBuiltInPartTier("muzzle_default"));
        assertEquals(1, MuzzlePartLocator.classifyBuiltInPartTier("MUZZLE_DEFAULT"));
        assertEquals(1, MuzzlePartLocator.classifyBuiltInPartTier("defaultmuzzle"));
        assertTrue(MuzzlePartLocator.isAllowedFunctionalBuiltIn("defaultmuzzle"));

        // Tier 2: dedicated muzzle / brake / suppressor (including named gunpack variants)
        assertEquals(2, MuzzlePartLocator.classifyBuiltInPartTier("muzzle"));
        assertEquals(2, MuzzlePartLocator.classifyBuiltInPartTier("muzzle_brake"));
        assertEquals(2, MuzzlePartLocator.classifyBuiltInPartTier("flash_hider"));
        assertEquals(2, MuzzlePartLocator.classifyBuiltInPartTier("suppressor"));
        assertEquals(2, MuzzlePartLocator.classifyBuiltInPartTier("elysium_silencer"));
        assertEquals(2, MuzzlePartLocator.classifyBuiltInPartTier("mp5_suppressor"));
        assertEquals(2, MuzzlePartLocator.classifyBuiltInPartTier("ak_brake"));
        assertEquals(2, MuzzlePartLocator.classifyBuiltInPartTier("glock_compensator"));
        assertEquals(2, MuzzlePartLocator.classifyBuiltInPartTier("m4_flash_hider"));

        // Tier 3: barrel fallback
        assertEquals(3, MuzzlePartLocator.classifyBuiltInPartTier("barrel"));
        assertEquals(3, MuzzlePartLocator.classifyBuiltInPartTier("barrel_default"));
        assertEquals(3, MuzzlePartLocator.classifyBuiltInPartTier("barrel2"));
        assertEquals(3, MuzzlePartLocator.classifyBuiltInPartTier("barrel3"));
        assertEquals(3, MuzzlePartLocator.classifyBuiltInPartTier("barrels"));
        assertEquals(3, MuzzlePartLocator.classifyBuiltInPartTier("gun_barrel"));
        assertEquals(3, MuzzlePartLocator.classifyBuiltInPartTier("Gunbarrel"));

        // Excluded helper/positioning/non-muzzle nodes MUST return 0
        assertEquals(0, MuzzlePartLocator.classifyBuiltInPartTier("muzzle_flash"));
        assertEquals(0, MuzzlePartLocator.classifyBuiltInPartTier("muzzle_pos"));
        assertEquals(0, MuzzlePartLocator.classifyBuiltInPartTier("refit_muzzle_view"));
        assertEquals(0, MuzzlePartLocator.classifyBuiltInPartTier("bullet_in_barrel"));
        assertEquals(0, MuzzlePartLocator.classifyBuiltInPartTier("root"));
        assertEquals(0, MuzzlePartLocator.classifyBuiltInPartTier("gun"));
        assertEquals(0, MuzzlePartLocator.classifyBuiltInPartTier("handguard_default"));
        assertEquals(0, MuzzlePartLocator.classifyBuiltInPartTier("lefthand_pos"));
        assertEquals(0, MuzzlePartLocator.classifyBuiltInPartTier(null));
    }

    @Test
    void compoundGunAndHandWrappersAreNeverPrunedDuringSubtreeScan() {
        // M4A1 / M16 / AWP / MP7 / P90 / SCAR wrap the entire gun + muzzle_default inside these containers
        assertFalse(MuzzlePartLocator.isExcludedSubtreeName("gun_and_righthand"));
        assertFalse(MuzzlePartLocator.isExcludedSubtreeName("gun_rh"));
        assertFalse(MuzzlePartLocator.isExcludedSubtreeName("gun_and_hand"));
        assertFalse(MuzzlePartLocator.isExcludedSubtreeName("lh_and_gun"));
        assertFalse(MuzzlePartLocator.isExcludedSubtreeName("left_and_gun"));
        assertFalse(MuzzlePartLocator.isExcludedSubtreeName("gunandR"));

        // Dedicated non-gun subtrees MUST still be pruned
        assertTrue(MuzzlePartLocator.isExcludedSubtreeName("lefthand"));
        assertTrue(MuzzlePartLocator.isExcludedSubtreeName("righthand"));
        assertTrue(MuzzlePartLocator.isExcludedSubtreeName("lefthand_pos"));
        assertTrue(MuzzlePartLocator.isExcludedSubtreeName("righthand_pos"));
        assertTrue(MuzzlePartLocator.isExcludedSubtreeName("muzzle_flash"));
        assertTrue(MuzzlePartLocator.isExcludedSubtreeName("muzzle_pos"));
        assertTrue(MuzzlePartLocator.isExcludedSubtreeName("refit_muzzle_view"));
        assertTrue(MuzzlePartLocator.isExcludedSubtreeName("magazine"));
        assertTrue(MuzzlePartLocator.isExcludedSubtreeName("camera"));
        assertTrue(MuzzlePartLocator.isExcludedSubtreeName("attachment_adapter"));
    }

    @Test
    void functionalBedrockPartsWithoutRendererAreAllowedWhileCustomFunctionalNodesAreBlocked() {
        // BedrockAnimatedModel instantiates EVERY bone in BedrockGunModel and BedrockAttachmentModel
        // as FunctionalBedrockPart(null, name). Plain geometry bones have functionalRenderer == null
        // and MUST NOT be blocked (critical for all equipped muzzle attachments and Tier 2/3 barrels).
        assertFalse(MuzzlePartLocator.isBlockedFunctionalPart(true, false, "xrk"));
        assertFalse(MuzzlePartLocator.isBlockedFunctionalPart(true, false, "group"));
        assertFalse(MuzzlePartLocator.isBlockedFunctionalPart(true, false, "root"));
        assertFalse(MuzzlePartLocator.isBlockedFunctionalPart(true, false, "bone34"));
        assertFalse(MuzzlePartLocator.isBlockedFunctionalPart(true, false, "muzzle_s_osprey"));
        assertFalse(MuzzlePartLocator.isBlockedFunctionalPart(true, false, "silencer"));
        assertFalse(MuzzlePartLocator.isBlockedFunctionalPart(true, false, "barrel"));
        assertFalse(MuzzlePartLocator.isBlockedFunctionalPart(true, false, "octagon"));
        assertFalse(MuzzlePartLocator.isBlockedFunctionalPart(true, false, "jail_break"));

        // Plain non-functional BedrockPart is never blocked
        assertFalse(MuzzlePartLocator.isBlockedFunctionalPart(false, false, "xrk"));

        // Built-in muzzle_default has a visibility-toggle functionalRenderer and MUST remain allowed
        assertFalse(MuzzlePartLocator.isBlockedFunctionalPart(true, true, "muzzle_default"));
        assertFalse(MuzzlePartLocator.isBlockedFunctionalPart(true, true, "default_muzzle"));
        assertFalse(MuzzlePartLocator.isBlockedFunctionalPart(true, true, "defaultmuzzle"));
        assertFalse(MuzzlePartLocator.isBlockedFunctionalPart(true, true, "muzzle_standard"));

        // True custom functional nodes with non-null functionalRenderer MUST stay blocked
        assertTrue(MuzzlePartLocator.isBlockedFunctionalPart(true, true, "muzzle_pos"));
        assertTrue(MuzzlePartLocator.isBlockedFunctionalPart(true, true, "muzzle_flash"));
        assertTrue(MuzzlePartLocator.isBlockedFunctionalPart(true, true, "lefthand_pos"));
        assertTrue(MuzzlePartLocator.isBlockedFunctionalPart(true, true, "righthand_pos"));
        assertTrue(MuzzlePartLocator.isBlockedFunctionalPart(true, true, "shell"));
        assertTrue(MuzzlePartLocator.isBlockedFunctionalPart(true, true, "rangefinder_impact_prediction_pos"));
        assertTrue(MuzzlePartLocator.isBlockedFunctionalPart(true, true, "ammo_counter"));
        assertTrue(MuzzlePartLocator.isBlockedFunctionalPart(true, true, "attachment_adapter"));
    }

    @Test
    void bayonetAndShowMuzzleAttachmentsAreExcludedFromHeating() {
        // TaCZ bayonets declare show_muzzle=true and/or melee data
        assertTrue(MuzzlePartLocator.isBayonetOrNonHeatingAttachment("bayonet_6h3", true, true));
        assertTrue(MuzzlePartLocator.isBayonetOrNonHeatingAttachment("bayonet_m9", true, true));
        assertTrue(MuzzlePartLocator.isBayonetOrNonHeatingAttachment("oem_m1897_bayonet", false, true));
        // Third-party pack bayonet that only sets show_muzzle=true or melee data or keyword
        assertTrue(MuzzlePartLocator.isBayonetOrNonHeatingAttachment("custom_underbarrel_mount", true, false));
        assertTrue(MuzzlePartLocator.isBayonetOrNonHeatingAttachment("custom_stabber", false, true));
        assertTrue(MuzzlePartLocator.isBayonetOrNonHeatingAttachment("tactical_knife_muzzle", false, false));
        assertTrue(MuzzlePartLocator.isBayonetOrNonHeatingAttachment("m9_blade", false, false));

        // Real heating muzzle attachments (brakes, compensators, flash hiders, suppressors) MUST NOT be excluded
        assertFalse(MuzzlePartLocator.isBayonetOrNonHeatingAttachment("muzzle_brake_cthulhu", false, false));
        assertFalse(MuzzlePartLocator.isBayonetOrNonHeatingAttachment("muzzle_silencer_knight_qd", false, false));
        assertFalse(MuzzlePartLocator.isBayonetOrNonHeatingAttachment("muzzle_compensator_trident", false, false));
        assertFalse(MuzzlePartLocator.isBayonetOrNonHeatingAttachment("muzzle_191em", false, false));
    }
}
