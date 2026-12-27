package com.txttext.taczlabs.hud.crosshair;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SpreadAndCustomCrosshairTest {

    @Test
    void resolvesPerGunCustomCrosshairsCaseInsensitively() {
        List<String> rules = List.of(
                "tacz:ak47 = crosshair",
                "TACZ:M870=RECT",
                "tacz:deagle=point",
                "invalid_entry_without_equals",
                "tacz:bad=NON_EXISTENT"
        );

        assertEquals(CrosshairType.CROSSHAIR, CrosshairRuleResolver.resolveCustomOverride("tacz:ak47", rules));
        assertEquals(CrosshairType.RECT, CrosshairRuleResolver.resolveCustomOverride("tacz:m870", rules));
        assertEquals(CrosshairType.POINT, CrosshairRuleResolver.resolveCustomOverride("tacz:deagle", rules));
        assertNull(CrosshairRuleResolver.resolveCustomOverride("tacz:bad", rules));
        assertNull(CrosshairRuleResolver.resolveCustomOverride("tacz:glock_17", rules));
    }

    @Test
    void exponentialSmoothingIsFrameRateIndependent() {
        float speed = 15.0f;

        // Simulate 0.25s at 30 FPS vs 240 FPS
        float v30 = 20.0f;
        for (int i = 0; i < 8; i++) {
            v30 = CrosshairRuleResolver.expDecayToZero(v30, speed, 0.25f / 8.0f);
        }

        float v240 = 20.0f;
        for (int i = 0; i < 60; i++) {
            v240 = CrosshairRuleResolver.expDecayToZero(v240, speed, 0.25f / 60.0f);
        }

        assertEquals(v30, v240, 1e-3f, "Decay over identical wall-clock duration must match across framerates");
    }

    @Test
    void realSpreadRespondsVisiblyAcrossStancesMovementAirborneAndAds() {
        // Representative TaCZ rifle/sniper stats: stand=5.0, move=5.5, sneak=3.0, lie=2.5, aim=0.05
        float radius = 5.0f;
        float maxSpread = 30.0f;

        float prone = CrosshairSpreadSolver.computeRealBaseSpread(
                radius, 5.0f, 5.5f, 3.0f, 2.5f, 0.05f, 0.0f, true, false, false, true, 0.0f, maxSpread);
        float crouch = CrosshairSpreadSolver.computeRealBaseSpread(
                radius, 5.0f, 5.5f, 3.0f, 2.5f, 0.05f, 0.0f, true, false, true, false, 0.0f, maxSpread);
        float stand = CrosshairSpreadSolver.computeRealBaseSpread(
                radius, 5.0f, 5.5f, 3.0f, 2.5f, 0.05f, 0.0f, true, false, false, false, 0.0f, maxSpread);
        float walk = CrosshairSpreadSolver.computeRealBaseSpread(
                radius, 5.0f, 5.5f, 3.0f, 2.5f, 0.05f, 0.13f, true, false, false, false, 0.0f, maxSpread);
        float sprint = CrosshairSpreadSolver.computeRealBaseSpread(
                radius, 5.0f, 5.5f, 3.0f, 2.5f, 0.05f, 0.24f, true, true, false, false, 0.0f, maxSpread);
        float airborne = CrosshairSpreadSolver.computeRealBaseSpread(
                radius, 5.0f, 5.5f, 3.0f, 2.5f, 0.05f, 0.13f, false, false, false, false, 0.0f, maxSpread);
        float fullAds = CrosshairSpreadSolver.computeRealBaseSpread(
                radius, 5.0f, 5.5f, 3.0f, 2.5f, 0.05f, 0.0f, true, false, false, false, 1.0f, maxSpread);

        assertTrue(fullAds < prone, "Full ADS must tighten below prone");
        assertTrue(prone < crouch, "Prone must tighten below crouch");
        assertTrue(crouch < stand - 2.0f, "Crouching must noticeably tighten crosshair (>2px)");
        assertTrue(walk > stand + 3.0f, "Walking must noticeably widen crosshair (>3px)");
        assertTrue(sprint > walk + 3.0f, "Sprinting must noticeably widen beyond walking (>3px)");
        assertTrue(airborne > stand + 6.0f, "Jumping/airborne must clearly widen crosshair (>6px)");
    }

    @Test
    void realSpreadReflectsWeaponInaccuracyAndLaserAttachmentsWhileStanding() {
        float radius = 5.0f;
        float maxSpread = 30.0f;

        // Glock 17 (stand=2.0) vs AWP (stand=5.0)
        float glockStand = CrosshairSpreadSolver.computeRealBaseSpread(
                radius, 2.0f, 2.5f, 1.5f, 0.75f, 0.2f, 0.0f, true, false, false, false, 0.0f, maxSpread);
        float awpStand = CrosshairSpreadSolver.computeRealBaseSpread(
                radius, 5.0f, 5.5f, 3.0f, 2.5f, 0.05f, 0.0f, true, false, false, false, 0.0f, maxSpread);
        // Same AWP with -40% hipfire laser attachment (stand=3.0)
        float awpWithLaser = CrosshairSpreadSolver.computeRealBaseSpread(
                radius, 3.0f, 3.3f, 1.8f, 1.5f, 0.05f, 0.0f, true, false, false, false, 0.0f, maxSpread);

        assertTrue(awpStand > glockStand + 3.0f, "Higher hipfire inaccuracy weapons must render wider while standing");
        assertTrue(awpWithLaser < awpStand - 2.0f, "Hipfire-reducing laser attachment must visibly tighten standing spread");
    }

    @Test
    void shotgunAdsTightensInsteadOfExpanding() {
        // M870 has aim=3.5, stand=3.65; old unit-mismatched lerp expanded crosshair to 35px on ADS
        float stand = CrosshairSpreadSolver.computeRealBaseSpread(
                10.0f, 3.65f, 3.7f, 3.65f, 3.5f, 3.5f, 0.0f, true, false, false, false, 0.0f, 30.0f);
        float ads = CrosshairSpreadSolver.computeRealBaseSpread(
                10.0f, 3.65f, 3.7f, 3.65f, 3.5f, 3.5f, 0.0f, true, false, false, false, 1.0f, 30.0f);

        assertTrue(ads < stand, "Shotgun ADS spread must tighten rather than expand");
    }

    @Test
    void shootKickScalesWithRecoilAndAttachmentsAndBloomPeaksVisibly() {
        float lightSmgKick = CrosshairSpreadSolver.computeShootKick(0.35f, 0.20f, 0.5f, false);
        float akStockKick = CrosshairSpreadSolver.computeShootKick(1.60f, 0.60f, 0.5f, false);
        float akCompensatorKick = CrosshairSpreadSolver.computeShootKick(0.96f, 0.36f, 0.5f, false);
        float akCrawlKick = CrosshairSpreadSolver.computeShootKick(1.60f, 0.60f, 0.5f, true);
        float shotgunKick = CrosshairSpreadSolver.computeShootKick(5.50f, 1.75f, 0.5f, false);

        assertTrue(akStockKick > lightSmgKick, "Rifle recoil kick must exceed light SMG");
        assertTrue(shotgunKick > akStockKick, "Heavy shotgun recoil kick must exceed rifle");
        assertTrue(akCompensatorKick < akStockKick, "Recoil-reducing attachment must reduce crosshair kick");
        assertTrue(akCrawlKick < akStockKick, "Crawling recoil multiplier must reduce crosshair kick");

        // Verify single-shot bloom reaches >60% of kick amplitude (fixing old 36.8% double-filter collapse)
        CrosshairSpreadSolver.SpreadAnimator animator = new CrosshairSpreadSolver.SpreadAnimator();
        animator.reset(6.0f);
        float penalty = akStockKick;
        float peakVisualDelta = 0f;
        float dt = 1.0f / 60.0f;
        for (int frame = 0; frame < 30; frame++) {
            float visual = animator.step(6.0f, penalty, 5.0f, 30.0f, 20.0f, dt);
            peakVisualDelta = Math.max(peakVisualDelta, visual - 6.0f);
            penalty = CrosshairSpreadSolver.SpreadAnimator.decayShootPenalty(penalty, 20.0f, dt);
        }
        assertTrue(peakVisualDelta > akStockKick * 0.65f,
                "Single-shot bloom must peak visibly above 65% of kick, got " + peakVisualDelta + " vs kick " + akStockKick);
        assertTrue(penalty < akStockKick * 0.1f, "Bloom penalty should recover smoothly within 0.5s");
    }

    @Test
    void animatorIsFrameRateIndependentAcross60And240Fps() {
        float visual60 = simulateBurst(60);
        float visual240 = simulateBurst(240);
        assertEquals(visual60, visual240, 0.35f, "Burst bloom after 0.25s should match across 60 FPS and 240 FPS");
    }

    private static float simulateBurst(int fps) {
        CrosshairSpreadSolver.SpreadAnimator animator = new CrosshairSpreadSolver.SpreadAnimator();
        animator.reset(6.0f);
        float penalty = 9.0f;
        float dt = 1.0f / fps;
        int frames = fps / 4; // 0.25s
        float last = 6.0f;
        for (int i = 0; i < frames; i++) {
            last = animator.step(12.0f, penalty, 5.0f, 30.0f, 20.0f, dt);
            penalty = CrosshairSpreadSolver.SpreadAnimator.decayShootPenalty(penalty, 20.0f, dt);
        }
        return last;
    }
}
