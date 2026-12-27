package com.katuria.taczopt.animation.door;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class DoorSuppressionEvaluatorTest {

    @Test
    void allowsNormalHipfireDoorInteraction() {
        DoorSuppressionEvaluator.Context ctx = DoorSuppressionEvaluator.Context.builder()
                .holdingTaczGun(true)
                .aiming(false)
                .aimingProgress(0.05f)
                .build();
        assertEquals(
                DoorSuppressionEvaluator.SuppressionReason.NONE,
                DoorSuppressionEvaluator.evaluate(ctx, DoorSuppressionEvaluator.Rules.DEFAULT)
        );
        assertTrue(DoorSuppressionEvaluator.isAllowed(ctx, DoorSuppressionEvaluator.Rules.DEFAULT));
    }

    @Test
    void suppressesDuringAdsReloadBoltMeleeDrawAndOpenScreen() {
        DoorSuppressionEvaluator.Rules rules = DoorSuppressionEvaluator.Rules.DEFAULT;

        assertEquals(
                DoorSuppressionEvaluator.SuppressionReason.SCREEN_OPEN,
                DoorSuppressionEvaluator.evaluate(
                        DoorSuppressionEvaluator.Context.builder().screenOpen(true).build(), rules)
        );
        assertEquals(
                DoorSuppressionEvaluator.SuppressionReason.ADS_ACTIVE,
                DoorSuppressionEvaluator.evaluate(
                        DoorSuppressionEvaluator.Context.builder().aiming(true).build(), rules)
        );
        assertEquals(
                DoorSuppressionEvaluator.SuppressionReason.ADS_ACTIVE,
                DoorSuppressionEvaluator.evaluate(
                        DoorSuppressionEvaluator.Context.builder().aimingProgress(0.20f).build(), rules)
        );
        assertEquals(
                DoorSuppressionEvaluator.SuppressionReason.RELOADING_OR_BOLTING,
                DoorSuppressionEvaluator.evaluate(
                        DoorSuppressionEvaluator.Context.builder().reloading(true).build(), rules)
        );
        assertEquals(
                DoorSuppressionEvaluator.SuppressionReason.RELOADING_OR_BOLTING,
                DoorSuppressionEvaluator.evaluate(
                        DoorSuppressionEvaluator.Context.builder().bolting(true).build(), rules)
        );
        assertEquals(
                DoorSuppressionEvaluator.SuppressionReason.MELEE_ACTIVE,
                DoorSuppressionEvaluator.evaluate(
                        DoorSuppressionEvaluator.Context.builder().meleeActive(true).build(), rules)
        );
        assertEquals(
                DoorSuppressionEvaluator.SuppressionReason.DRAWING_WEAPON,
                DoorSuppressionEvaluator.evaluate(
                        DoorSuppressionEvaluator.Context.builder().drawing(true).build(), rules)
        );
    }

    @Test
    void suppressesOnServerDisableConfigDisableTaaConflictParkourAndSneakUse() {
        DoorSuppressionEvaluator.Rules rules = DoorSuppressionEvaluator.Rules.DEFAULT;

        assertEquals(
                DoorSuppressionEvaluator.SuppressionReason.DISABLED_BY_CONFIG,
                DoorSuppressionEvaluator.evaluate(
                        DoorSuppressionEvaluator.Context.builder().build(),
                        new DoorSuppressionEvaluator.Rules(false, true, true, 0.15f, true, true, true))
        );
        assertEquals(
                DoorSuppressionEvaluator.SuppressionReason.DISABLED_BY_SERVER,
                DoorSuppressionEvaluator.evaluate(
                        DoorSuppressionEvaluator.Context.builder().serverAllowed(false).build(), rules)
        );
        assertEquals(
                DoorSuppressionEvaluator.SuppressionReason.YIELDED_TO_TACZ_ANIMATION_ADDITIONS,
                DoorSuppressionEvaluator.evaluate(
                        DoorSuppressionEvaluator.Context.builder().taczAnimationAdditionsLoaded(true).build(), rules)
        );
        assertEquals(
                DoorSuppressionEvaluator.SuppressionReason.SPECTATOR_OR_INVALID_STATE,
                DoorSuppressionEvaluator.evaluate(
                        DoorSuppressionEvaluator.Context.builder().spectator(true).build(), rules)
        );
        assertEquals(
                DoorSuppressionEvaluator.SuppressionReason.BLOCKING_MOVEMENT_OR_PARKOUR,
                DoorSuppressionEvaluator.evaluate(
                        DoorSuppressionEvaluator.Context.builder().parCoolBlockingAction(true).build(), rules)
        );
        assertEquals(
                DoorSuppressionEvaluator.SuppressionReason.SNEAK_SECONDARY_USE,
                DoorSuppressionEvaluator.evaluate(
                        DoorSuppressionEvaluator.Context.builder().sneakSecondaryUseBypass(true).build(), rules)
        );
    }

    @Test
    void suppressesVanillaAndNonTaczItemsByDefaultSoLeftHandNeverPopsOut() {
        DoorSuppressionEvaluator.Context vanillaItemCtx = DoorSuppressionEvaluator.Context.builder()
                .holdingTaczGun(false)
                .build();
        assertEquals(
                DoorSuppressionEvaluator.SuppressionReason.NOT_HOLDING_TACZ_GUN,
                DoorSuppressionEvaluator.evaluate(vanillaItemCtx, DoorSuppressionEvaluator.Rules.DEFAULT)
        );
        assertFalse(DoorSuppressionEvaluator.isAllowed(vanillaItemCtx, DoorSuppressionEvaluator.Rules.DEFAULT));
    }

    @Test
    void suppressesInvisiblePlayers() {
        DoorSuppressionEvaluator.Context invisibleCtx = DoorSuppressionEvaluator.Context.builder()
                .holdingTaczGun(true)
                .invisible(true)
                .build();
        assertEquals(
                DoorSuppressionEvaluator.SuppressionReason.SPECTATOR_OR_INVALID_STATE,
                DoorSuppressionEvaluator.evaluate(invisibleCtx, DoorSuppressionEvaluator.Rules.DEFAULT)
        );
        assertFalse(DoorSuppressionEvaluator.isAllowed(invisibleCtx, DoorSuppressionEvaluator.Rules.DEFAULT));
    }

    @Test
    void thirdPersonArmReachGateBlocksVanillaItemsInvisibilityCrawlingAndParCool() {
        // Allowed when holding a TaCZ gun in normal state
        assertTrue(DoorSuppressionEvaluator.isThirdPersonArmReachAllowed(
                true, true, true, false,
                true, true,
                true, false, false, false,
                false, false, false
        ));

        // Blocked when holding a vanilla/non-TaCZ item or empty hand
        assertFalse(DoorSuppressionEvaluator.isThirdPersonArmReachAllowed(
                true, true, true, false,
                false, true,
                true, false, false, false,
                false, false, false
        ));

        // Blocked when invisible
        assertFalse(DoorSuppressionEvaluator.isThirdPersonArmReachAllowed(
                true, true, true, false,
                true, true,
                true, false, false, true,
                false, false, false
        ));

        // Blocked when crawling or executing a blocking ParCool action
        assertFalse(DoorSuppressionEvaluator.isThirdPersonArmReachAllowed(
                true, true, true, false,
                true, true,
                true, false, false, false,
                false, true, false
        ));
        assertFalse(DoorSuppressionEvaluator.isThirdPersonArmReachAllowed(
                true, true, true, false,
                true, true,
                true, false, false, false,
                false, false, true
        ));
    }

    @Test
    void ignoresGunSpecificSuppressionOnlyWhenGunRequirementIsExplicitlyDisabled() {
        DoorSuppressionEvaluator.Rules allowNonGun =
                new DoorSuppressionEvaluator.Rules(true, false, true, true, 0.15f, true, true, true);
        DoorSuppressionEvaluator.Context ctx = DoorSuppressionEvaluator.Context.builder()
                .holdingTaczGun(false)
                .aiming(true)
                .reloading(true)
                .meleeActive(true)
                .drawing(true)
                .build();
        assertTrue(DoorSuppressionEvaluator.isAllowed(ctx, allowNonGun));
    }
}
