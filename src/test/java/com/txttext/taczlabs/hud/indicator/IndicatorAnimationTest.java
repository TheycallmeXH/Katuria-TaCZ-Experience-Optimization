package com.txttext.taczlabs.hud.indicator;

import com.txttext.taczlabs.config.fileconfig.IndicatorConfig;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class IndicatorAnimationTest {

    @Test
    void hitIndicatorAnimatesImpactHoldAndFadeOut() {
        long duration = 260L;

        IndicatorAnimation.HitFrame start = IndicatorAnimation.evaluateHit(
                0, duration, false, 1, 3.0f, 5.0f, 1.25f, 2.6f, true, 12.0f, 0.35f, 0.0f, 0.85f
        );
        IndicatorAnimation.HitFrame hold = IndicatorAnimation.evaluateHit(
                80, duration, false, 1, 3.0f, 5.0f, 1.25f, 2.6f, true, 12.0f, 0.35f, 0.0f, 0.85f
        );
        IndicatorAnimation.HitFrame fading = IndicatorAnimation.evaluateHit(
                220, duration, false, 1, 3.0f, 5.0f, 1.25f, 2.6f, true, 12.0f, 0.35f, 0.0f, 0.85f
        );
        IndicatorAnimation.HitFrame done = IndicatorAnimation.evaluateHit(
                260, duration, false, 1, 3.0f, 5.0f, 1.25f, 2.6f, true, 12.0f, 0.35f, 0.0f, 0.85f
        );

        assertTrue(start.active());
        assertTrue(hold.active());
        assertTrue(fading.active());
        assertFalse(done.active());

        assertTrue(start.armLength() > hold.armLength());
        assertEquals(1.0f, hold.alpha(), 1e-4f);
        assertTrue(fading.alpha() > 0.0f && fading.alpha() < 0.5f);
    }

    @Test
    void hitIndicatorAdaptsToCrosshairSpreadAndTightensInAds() {
        IndicatorAnimation.HitFrame hipWide = IndicatorAnimation.evaluateHit(
                80, 260, false, 1, 3.0f, 5.0f, 1.25f, 2.6f, true, 20.0f, 0.35f, 0.0f, 0.85f
        );
        IndicatorAnimation.HitFrame hipTight = IndicatorAnimation.evaluateHit(
                80, 260, false, 1, 3.0f, 5.0f, 1.25f, 2.6f, true, 4.0f, 0.35f, 0.0f, 0.85f
        );
        IndicatorAnimation.HitFrame ads = IndicatorAnimation.evaluateHit(
                80, 260, false, 1, 3.0f, 5.0f, 1.25f, 2.6f, true, 20.0f, 0.35f, 1.0f, 0.85f
        );

        assertTrue(hipWide.innerGap() > hipTight.innerGap());
        assertTrue(ads.innerGap() < hipWide.innerGap());
        assertTrue(ads.armLength() < hipWide.armLength());
    }

    @Test
    void r6sKillConvergesInwardAtConfigurableDuration() {
        long duration = 460L;

        // Slower convergence (200ms) vs faster convergence (60ms) at t = 65ms
        IndicatorAnimation.KillFrame slowAt65 = IndicatorAnimation.evaluateKill(
                65, duration, 200, false,
                IndicatorConfig.KillIndicatorStyle.R6S_CLASSIC_UNIFIED,
                IndicatorConfig.KillAnimDirection.CONVERGE_INWARD,
                9.0f, 1.8f, 8.5f, 2.0f, 0.0f, 0.92f, true
        );
        IndicatorAnimation.KillFrame fastAt65 = IndicatorAnimation.evaluateKill(
                65, duration, 60, false,
                IndicatorConfig.KillIndicatorStyle.R6S_CLASSIC_UNIFIED,
                IndicatorConfig.KillAnimDirection.CONVERGE_INWARD,
                9.0f, 1.8f, 8.5f, 2.0f, 0.0f, 0.92f, true
        );
        IndicatorAnimation.KillFrame slowLocked = IndicatorAnimation.evaluateKill(
                220, duration, 200, false,
                IndicatorConfig.KillIndicatorStyle.R6S_CLASSIC_UNIFIED,
                IndicatorConfig.KillAnimDirection.CONVERGE_INWARD,
                9.0f, 1.8f, 8.5f, 2.0f, 0.0f, 0.92f, true
        );

        assertTrue(slowAt65.active());
        assertTrue(slowAt65.innerGap() > fastAt65.innerGap() + 2.0f,
                "Longer convergeDurationMs must keep blades visibly further out mid-sweep");
        assertEquals(1.8f, fastAt65.innerGap(), 1e-3f);
        assertEquals(1.8f, slowLocked.innerGap(), 1e-3f);
        assertEquals(1.0f, slowLocked.alpha(), 1e-4f);
    }

    @Test
    void r6sKillSupportsOutwardBurstAndUnifiedHeadshotHotCore() {
        long duration = 460L;

        IndicatorAnimation.KillFrame outwardStart = IndicatorAnimation.evaluateKill(
                0, duration, 135, true,
                IndicatorConfig.KillIndicatorStyle.R6S_ENHANCED_HEADSHOT,
                IndicatorConfig.KillAnimDirection.EXPAND_OUTWARD,
                9.0f, 1.8f, 8.5f, 2.0f, 0.0f, 0.92f, true
        );
        IndicatorAnimation.KillFrame outwardHold = IndicatorAnimation.evaluateKill(
                180, duration, 135, true,
                IndicatorConfig.KillIndicatorStyle.R6S_ENHANCED_HEADSHOT,
                IndicatorConfig.KillAnimDirection.EXPAND_OUTWARD,
                9.0f, 1.8f, 8.5f, 2.0f, 0.0f, 0.92f, true
        );
        IndicatorAnimation.KillFrame unified = IndicatorAnimation.evaluateKill(
                180, duration, 135, true,
                IndicatorConfig.KillIndicatorStyle.R6S_CLASSIC_UNIFIED,
                IndicatorConfig.KillAnimDirection.CONVERGE_INWARD,
                9.0f, 1.8f, 8.5f, 2.0f, 0.0f, 0.92f, true
        );
        IndicatorAnimation.KillFrame fadeEnd = IndicatorAnimation.evaluateKill(
                460, duration, 135, true,
                IndicatorConfig.KillIndicatorStyle.R6S_ENHANCED_HEADSHOT,
                IndicatorConfig.KillAnimDirection.CONVERGE_INWARD,
                9.0f, 1.8f, 8.5f, 2.0f, 0.0f, 0.92f, true
        );

        assertTrue(outwardHold.innerGap() > outwardStart.innerGap());
        assertTrue(outwardHold.headshotHotCore());
        assertTrue(outwardHold.hotCoreAlpha() > 0.5f);
        assertFalse(unified.headshotHotCore());
        assertTrue(outwardHold.armLength() > unified.armLength());
        assertFalse(fadeEnd.active());
    }

    @Test
    void killIndicatorFadeOutCurvePeaksHoldsDecaysMonotonicallyAndEndsCleanly() {
        long duration = 460L;
        long converge = 135L;
        long fadeOut = 210L;
        long fadeStart = duration - fadeOut; // 250ms

        for (IndicatorConfig.KillAnimDirection dir : IndicatorConfig.KillAnimDirection.values()) {
            for (IndicatorConfig.KillIndicatorStyle style : IndicatorConfig.KillIndicatorStyle.values()) {
                // During lock-hold phase, alpha must stay at peak 1.0
                IndicatorAnimation.KillFrame holdMid = IndicatorAnimation.evaluateKill(
                        190L, duration, converge, fadeOut, true, style, dir,
                        9.0f, 1.8f, 8.5f, 2.0f, 0.0f, 0.92f, true
                );
                assertTrue(holdMid.active());
                assertEquals(1.0f, holdMid.alpha(), 1e-4f);

                // Exact boundary at fadeStart begins at 1.0
                IndicatorAnimation.KillFrame atFadeStart = IndicatorAnimation.evaluateKill(
                        fadeStart, duration, converge, fadeOut, true, style, dir,
                        9.0f, 1.8f, 8.5f, 2.0f, 0.0f, 0.92f, true
                );
                assertEquals(1.0f, atFadeStart.alpha(), 1e-4f);

                // Strictly monotonic decay across the fade-out tail for main alpha and headshot hot-core
                float prevAlpha = atFadeStart.alpha();
                float prevHotCore = atFadeStart.hotCoreAlpha();
                for (long ms = fadeStart + 15L; ms < duration; ms += 15L) {
                    IndicatorAnimation.KillFrame f = IndicatorAnimation.evaluateKill(
                            ms, duration, converge, fadeOut, true, style, dir,
                            9.0f, 1.8f, 8.5f, 2.0f, 0.0f, 0.92f, true
                    );
                    assertTrue(f.active());
                    assertTrue(f.alpha() < prevAlpha,
                            "Kill alpha must strictly decrease during fade-out at " + ms + "ms (" + style + "/" + dir + ")");
                    assertTrue(f.alpha() > 0.0f);
                    if (f.headshotHotCore()) {
                        assertTrue(f.hotCoreAlpha() < prevHotCore,
                                "Headshot hot-core alpha must strictly decrease during fade-out at " + ms + "ms");
                        prevHotCore = f.hotCoreAlpha();
                    }
                    prevAlpha = f.alpha();
                }

                // Near end of fade tail, alpha approaches 0 smoothly
                IndicatorAnimation.KillFrame nearEnd = IndicatorAnimation.evaluateKill(
                        duration - 5L, duration, converge, fadeOut, true, style, dir,
                        9.0f, 1.8f, 8.5f, 2.0f, 0.0f, 0.92f, true
                );
                assertTrue(nearEnd.active());
                assertTrue(nearEnd.alpha() > 0.0f && nearEnd.alpha() < 0.02f);

                // At and after duration, frame is inactive with 0 alpha
                IndicatorAnimation.KillFrame atEnd = IndicatorAnimation.evaluateKill(
                        duration, duration, converge, fadeOut, true, style, dir,
                        9.0f, 1.8f, 8.5f, 2.0f, 0.0f, 0.92f, true
                );
                IndicatorAnimation.KillFrame afterEnd = IndicatorAnimation.evaluateKill(
                        duration + 120L, duration, converge, fadeOut, true, style, dir,
                        9.0f, 1.8f, 8.5f, 2.0f, 0.0f, 0.92f, true
                );
                assertFalse(atEnd.active());
                assertEquals(0.0f, atEnd.alpha(), 1e-6f);
                assertEquals(0.0f, atEnd.hotCoreAlpha(), 1e-6f);
                assertFalse(afterEnd.active());
                assertEquals(0.0f, afterEnd.alpha(), 1e-6f);
            }
        }
    }

    @Test
    void killIndicatorZeroFadeOutHoldsFullAlphaUntilEnd() {
        long duration = 460L;
        IndicatorAnimation.KillFrame late = IndicatorAnimation.evaluateKill(
                duration - 1L, duration, 135L, 0L, true,
                IndicatorConfig.KillIndicatorStyle.R6S_ENHANCED_HEADSHOT,
                IndicatorConfig.KillAnimDirection.CONVERGE_INWARD,
                9.0f, 1.8f, 8.5f, 2.0f, 0.0f, 0.92f, true
        );
        IndicatorAnimation.KillFrame done = IndicatorAnimation.evaluateKill(
                duration, duration, 135L, 0L, true,
                IndicatorConfig.KillIndicatorStyle.R6S_ENHANCED_HEADSHOT,
                IndicatorConfig.KillAnimDirection.CONVERGE_INWARD,
                9.0f, 1.8f, 8.5f, 2.0f, 0.0f, 0.92f, true
        );

        assertTrue(late.active());
        assertEquals(1.0f, late.alpha(), 1e-5f);
        assertEquals(0.82f, late.hotCoreAlpha(), 1e-4f);
        assertFalse(done.active());
        assertEquals(0.0f, done.alpha(), 1e-6f);
    }

    @Test
    void killIndicatorLargeFadeOutClampsAfterConvergenceAndFadesEcho() {
        long duration = 300L;
        long converge = 120L;
        // Request a fade-out longer than remaining time after convergence (180ms)
        long oversizedFadeOut = 400L;

        IndicatorAnimation.KillFrame rightAfterConverge = IndicatorAnimation.evaluateKill(
                converge, duration, converge, oversizedFadeOut, false,
                IndicatorConfig.KillIndicatorStyle.R6S_CLASSIC_UNIFIED,
                IndicatorConfig.KillAnimDirection.EXPAND_OUTWARD,
                9.0f, 1.8f, 8.5f, 2.0f, 0.0f, 0.92f, true
        );
        IndicatorAnimation.KillFrame midFade = IndicatorAnimation.evaluateKill(
                210L, duration, converge, oversizedFadeOut, false,
                IndicatorConfig.KillIndicatorStyle.R6S_CLASSIC_UNIFIED,
                IndicatorConfig.KillAnimDirection.EXPAND_OUTWARD,
                9.0f, 1.8f, 8.5f, 2.0f, 0.0f, 0.92f, true
        );

        assertTrue(rightAfterConverge.active());
        assertEquals(1.0f, rightAfterConverge.alpha(), 1e-4f);
        assertTrue(midFade.active());
        assertEquals(0.375f, midFade.alpha(), 1e-3f); // easeOutFadeAlpha(0.5) = 0.5^2 * 1.5 = 0.375
        assertEquals(0.0f, midFade.echoAlpha(), 1e-6f);
    }

    @Test
    void easeOutFadeAlphaCurveIsSmoothAndBounded() {
        assertEquals(1.0f, IndicatorAnimation.easeOutFadeAlpha(-0.5f), 1e-6f);
        assertEquals(1.0f, IndicatorAnimation.easeOutFadeAlpha(0.0f), 1e-6f);
        assertEquals(0.375f, IndicatorAnimation.easeOutFadeAlpha(0.5f), 1e-6f);
        assertEquals(0.0f, IndicatorAnimation.easeOutFadeAlpha(1.0f), 1e-6f);
        assertEquals(0.0f, IndicatorAnimation.easeOutFadeAlpha(1.5f), 1e-6f);

        float prev = 1.0f;
        for (int i = 1; i <= 20; i++) {
            float curr = IndicatorAnimation.easeOutFadeAlpha(i / 20.0f);
            assertTrue(curr < prev, "easeOutFadeAlpha must strictly decrease");
            prev = curr;
        }
    }
}
