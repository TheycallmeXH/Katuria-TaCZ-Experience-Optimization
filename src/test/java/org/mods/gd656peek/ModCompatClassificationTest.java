package org.mods.gd656peek;

import org.junit.jupiter.api.Test;
import org.mods.gd656peek.compat.parcool.ParCoolCompat;

import static org.junit.jupiter.api.Assertions.*;

class ModCompatClassificationTest {

    @Test
    void legacyAnimatorDistinguishesChargingFromJumpAndSprintFromSlide() {
        assertEquals(ParCoolCompat.AnimationKind.NONE, ParCoolCompat.classifyLegacyAnimator(null));
        assertEquals(ParCoolCompat.AnimationKind.JUMP_CHARGING,
                ParCoolCompat.classifyLegacyAnimator("JumpChargingAnimator"));
        assertEquals(ParCoolCompat.AnimationKind.FAST_RUN,
                ParCoolCompat.classifyLegacyAnimator("FastRunningAnimator"));
        assertEquals(ParCoolCompat.AnimationKind.CRAWL,
                ParCoolCompat.classifyLegacyAnimator("CrawlAnimator"));
        for (String name : new String[]{"ChargeJumpAnimator", "SlidingAnimator", "RollAnimator", "TapAnimator",
                "DodgeAnimator", "SpeedVaultAnimator", "KongVaultAnimator", "HorizontalWallRunAnimator"}) {
            var kind = ParCoolCompat.classifyLegacyAnimator(name);
            assertTrue(ParCoolCompat.isBlockingKindForParkour(kind), name);
            assertTrue(ParCoolCompat.isFullBodyOverrideKind(kind), name);
        }
    }

    @Test
    void legacyPassiveFallingMatchesParCoolV3ThresholdAndGuards() {
        assertFalse(ParCoolCompat.isLegacyPassiveFallingActive(0, true, false, false, false));
        assertFalse(ParCoolCompat.isLegacyPassiveFallingActive(13, true, false, false, false));
        assertTrue(ParCoolCompat.isLegacyPassiveFallingActive(14, true, false, false, false));
        assertTrue(ParCoolCompat.isLegacyPassiveFallingActive(30, true, false, false, false));

        assertFalse(ParCoolCompat.isLegacyPassiveFallingActive(20, false, false, false, false));
        assertFalse(ParCoolCompat.isLegacyPassiveFallingActive(20, true, true, false, false));
        assertFalse(ParCoolCompat.isLegacyPassiveFallingActive(20, true, false, true, false));
        assertFalse(ParCoolCompat.isLegacyPassiveFallingActive(20, true, false, false, true));
    }

    @Test
    void parcoolV3AndV4ActionNamesClassifyAccurately() {
        assertEquals(ParCoolCompat.ActionCategory.CRAWL, ParCoolCompat.classifyActionSimpleName("Crawl"));
        assertEquals(ParCoolCompat.ActionCategory.FAST_RUN, ParCoolCompat.classifyActionSimpleName("FastRun"));
        assertEquals(ParCoolCompat.ActionCategory.FAST_RUN, ParCoolCompat.classifyActionSimpleName("SuperSprint"));

        String[] blockingActions = {
            // Shared & 3.x
            "Slide", "Dive", "Roll", "Tap", "Dodge", "HorizontalWallRun", "VerticalWallRun",
            "WallSlide", "ClingToCliff", "ClimbUp", "ClimbPoles", "HangDown",
            "Vault", "CatLeap", "Flipping", "SkyDive", "FastSwim", "BreakfallReady",
            "JumpFromBar", "QuickTurn",
            // 4.0.2.0 renamed / new continuable & instant actions
            "HangOn", "SlideDown", "PoleClimb", "Skydive", "Castaway", "HideInBlock",
            "RideZipline", "Grapple", "Breakfall", "LongJump", "TrickJump", "WallJump", "WallRun"
        };
        for (String name : blockingActions) {
            assertEquals(
                ParCoolCompat.ActionCategory.BLOCKING_PARKOUR,
                ParCoolCompat.classifyActionSimpleName(name),
                "Expected BLOCKING_PARKOUR for " + name
            );
        }

        // ChargeJump must NOT be treated as a blocking parkour action (holding Shift triggers it)
        assertEquals(ParCoolCompat.ActionCategory.NONE, ParCoolCompat.classifyActionSimpleName("ChargeJump"));
        assertTrue(ParCoolCompat.isChargeJumpActionName("ChargeJump"));
        assertFalse(ParCoolCompat.isChargeJumpActionName("Vault"));
    }

    @Test
    void parcoolV4AnimationIdsClassifyForParkourAndFirstToThirdSuppression() {
        // FastRun & crouch JumpCharging must NOT block legs/peek/gun-replay
        assertEquals(ParCoolCompat.AnimationKind.FAST_RUN, ParCoolCompat.classifyAnimationId("parcool:fast_run"));
        assertEquals(ParCoolCompat.AnimationKind.FAST_RUN, ParCoolCompat.classifyAnimationId("parcool:stride"));
        assertEquals(ParCoolCompat.AnimationKind.FAST_RUN, ParCoolCompat.classifyAnimationId("parcool:velocity_forward"));
        assertFalse(ParCoolCompat.isBlockingKindForParkour(ParCoolCompat.AnimationKind.FAST_RUN));
        assertFalse(ParCoolCompat.isFullBodyOverrideKind(ParCoolCompat.AnimationKind.FAST_RUN));

        assertEquals(ParCoolCompat.AnimationKind.JUMP_CHARGING, ParCoolCompat.classifyAnimationId("parcool:jump_charging"));
        assertFalse(ParCoolCompat.isBlockingKindForParkour(ParCoolCompat.AnimationKind.JUMP_CHARGING));
        assertFalse(ParCoolCompat.isFullBodyOverrideKind(ParCoolCompat.AnimationKind.JUMP_CHARGING));

        // Crawl: allowed for prone peek, but MUST suppress tacz_first_to_third GunReplay to prevent gun flying
        assertEquals(ParCoolCompat.AnimationKind.CRAWL, ParCoolCompat.classifyAnimationId("parcool:crawl"));
        assertEquals(ParCoolCompat.AnimationKind.CRAWL, ParCoolCompat.classifyAnimationId("parcool:hide_in_block_crawl"));
        assertFalse(ParCoolCompat.isBlockingKindForParkour(ParCoolCompat.AnimationKind.CRAWL));
        assertTrue(ParCoolCompat.isFullBodyOverrideKind(ParCoolCompat.AnimationKind.CRAWL));

        // Full-body blocking parkour animations (including 4.0.2.0 instant actions!)
        String[] blockingAnimIds = {
            "parcool:slide",
            "parcool:dodge_right",
            "parcool:breakfall_forward",
            "parcool:breakfall_no_move",
            "parcool:vault_forward",
            "parcool:dive",
            "parcool:skydive",
            "parcool:long_jump",
            "parcool:trick_jump_back",
            "parcool:wall_jump",
            "parcool:wall_run",
            "parcool:horizontal_wall_run",
            "parcool:hang_on",
            "parcool:climb_up",
            "parcool:slide_down",
            "parcool:pole_climb",
            "parcool:castaway",
            "parcool:ride_zipline",
            "parcool:grapple",
            "parcool:charge_jump",
            "parcool:future_unknown_action"
        };
        for (String id : blockingAnimIds) {
            ParCoolCompat.AnimationKind kind = ParCoolCompat.classifyAnimationId(id);
            assertEquals(ParCoolCompat.AnimationKind.BLOCKING_PARKOUR, kind, "Expected BLOCKING_PARKOUR for " + id);
            assertTrue(ParCoolCompat.isBlockingKindForParkour(kind));
            assertTrue(ParCoolCompat.isFullBodyOverrideKind(kind));
        }

        assertEquals(ParCoolCompat.AnimationKind.NONE, ParCoolCompat.classifyAnimationId(null));
        assertEquals(ParCoolCompat.AnimationKind.NONE, ParCoolCompat.classifyAnimationId(""));
    }

    @Test
    void landProneIsSeparatedFromWaterSwimmingAndParcoolSlide() {
        PeekRestrictions.Rules defaultRules = ServerConfig.Snapshot.defaults().toRules();

        // 1. TaCZ / 1-block land prone -> PRONE & ALLOWED
        PeekRestrictions.PlayerStateSnapshot landProne = new PeekRestrictions.PlayerStateSnapshot(
            false, false, false, true, false, false, true, false, false, false,
            true, false, ParCoolCompat.Snapshot.EMPTY
        );
        assertEquals(PeekRestrictions.PeekPosture.PRONE, PeekRestrictions.resolvePosture(landProne));
        assertEquals(PeekRestrictions.AccessDecision.ALLOWED, PeekRestrictions.evaluate(landProne, defaultRules));

        // 2. ParCool Crawl -> PRONE & ALLOWED
        PeekRestrictions.PlayerStateSnapshot parcoolCrawl = new PeekRestrictions.PlayerStateSnapshot(
            false, false, false, true, false, false, true, false, false, false,
            false, false, new ParCoolCompat.Snapshot(true, false, false)
        );
        assertEquals(PeekRestrictions.PeekPosture.PRONE, PeekRestrictions.resolvePosture(parcoolCrawl));
        assertEquals(PeekRestrictions.AccessDecision.ALLOWED, PeekRestrictions.evaluate(parcoolCrawl, defaultRules));

        // 3. Water swimming -> BLOCKED by default
        PeekRestrictions.PlayerStateSnapshot waterSwim = new PeekRestrictions.PlayerStateSnapshot(
            false, true, true, true, false, false, false, false, false, false,
            false, false, ParCoolCompat.Snapshot.EMPTY
        );
        assertEquals(PeekRestrictions.AccessDecision.BLOCKED, PeekRestrictions.evaluate(waterSwim, defaultRules));

        // 4. ParCool Slide (also sets swimPose=true on land!) -> BLOCKED under AUTO_PAUSE, NOT mistaken for prone!
        PeekRestrictions.PlayerStateSnapshot parcoolSlide = new PeekRestrictions.PlayerStateSnapshot(
            false, false, false, true, false, false, true, false, false, false,
            false, false, new ParCoolCompat.Snapshot(false, false, true)
        );
        assertFalse(parcoolSlide.isLandProne(), "Slide must NOT be treated as land prone");
        assertEquals(PeekRestrictions.AccessDecision.BLOCKED, PeekRestrictions.evaluate(parcoolSlide, defaultRules));

        // 5. Same ParCool Slide under VISUAL_ONLY -> returns VISUAL_ONLY
        PeekRestrictions.Rules visualOnlyRules = new PeekRestrictions.Rules(
            true, true, false,
            PeekRestrictions.SprintPeekBehavior.CANCEL_SPRINT,
            ParCoolCompat.ParCoolActionBehavior.VISUAL_ONLY,
            true, false, false
        );
        assertEquals(PeekRestrictions.AccessDecision.VISUAL_ONLY, PeekRestrictions.evaluate(parcoolSlide, visualOnlyRules));
    }

    @Test
    void sprintAndFlyingRulesBehaveProperly() {
        PeekRestrictions.Rules blockSprintRules = new PeekRestrictions.Rules(
            true, true, false,
            PeekRestrictions.SprintPeekBehavior.BLOCK_PEEK,
            ParCoolCompat.ParCoolActionBehavior.AUTO_PAUSE,
            true, false, false
        );

        // ParCool FastRun counts as effective sprint
        PeekRestrictions.PlayerStateSnapshot fastRun = new PeekRestrictions.PlayerStateSnapshot(
            false, false, false, false, false, false, true, false, false, false,
            false, false, new ParCoolCompat.Snapshot(false, true, false)
        );
        assertTrue(fastRun.isSprintingEffective());
        assertEquals(PeekRestrictions.AccessDecision.BLOCKED, PeekRestrictions.evaluate(fastRun, blockSprintRules));

        // Flying (Elytra or Gliders) blocked by default
        PeekRestrictions.PlayerStateSnapshot gliding = new PeekRestrictions.PlayerStateSnapshot(
            false, false, false, false, false, false, false, false, true, false,
            false, false, ParCoolCompat.Snapshot.EMPTY
        );
        assertEquals(PeekRestrictions.AccessDecision.BLOCKED, PeekRestrictions.evaluate(gliding, blockSprintRules));
    }
}
