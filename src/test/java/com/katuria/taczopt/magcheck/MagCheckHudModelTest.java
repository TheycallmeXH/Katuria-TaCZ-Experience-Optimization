package com.katuria.taczopt.magcheck;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class MagCheckHudModelTest {

    private static MagCheckHudSnapshot snapshot(
            boolean active,
            MagCheckPhase phase,
            float progress,
            float abortFade,
            int ammo,
            int max,
            boolean chambered,
            boolean anchorValid,
            float anchorX,
            float anchorY
    ) {
        return new MagCheckHudSnapshot(
                active,
                phase,
                progress,
                abortFade,
                ammo,
                max,
                chambered,
                0,
                "tacz:m4a1",
                "ar_straight",
                anchorValid,
                anchorX,
                anchorY
        );
    }

    private static MagCheckHudModel.LayoutInput defaultLayout(boolean followMag) {
        return new MagCheckHudModel.LayoutInput(960, 540, 118.0F, 30.0F, followMag, 0, 0, 0.92F);
    }

    @Test
    void classifyTierCoversAllSixTarkovTiersAndEdgeCases() {
        assertEquals(MagCheckHudModel.AmmoTier.EMPTY, MagCheckHudModel.classifyTier(0, 30));
        assertEquals(MagCheckHudModel.AmmoTier.EMPTY, MagCheckHudModel.classifyTier(-2, 30));
        assertEquals(MagCheckHudModel.AmmoTier.EMPTY, MagCheckHudModel.classifyTier(5, 0));

        assertEquals(MagCheckHudModel.AmmoTier.NEARLY_EMPTY, MagCheckHudModel.classifyTier(1, 30));
        assertEquals(MagCheckHudModel.AmmoTier.NEARLY_EMPTY, MagCheckHudModel.classifyTier(5, 30));

        assertEquals(MagCheckHudModel.AmmoTier.UNDER_HALF, MagCheckHudModel.classifyTier(6, 30));
        assertEquals(MagCheckHudModel.AmmoTier.UNDER_HALF, MagCheckHudModel.classifyTier(13, 30));

        assertEquals(MagCheckHudModel.AmmoTier.ABOUT_HALF, MagCheckHudModel.classifyTier(15, 30));
        assertEquals(MagCheckHudModel.AmmoTier.ABOUT_HALF, MagCheckHudModel.classifyTier(19, 30));

        assertEquals(MagCheckHudModel.AmmoTier.OVER_HALF, MagCheckHudModel.classifyTier(20, 30));
        assertEquals(MagCheckHudModel.AmmoTier.OVER_HALF, MagCheckHudModel.classifyTier(28, 30));

        assertEquals(MagCheckHudModel.AmmoTier.FULL, MagCheckHudModel.classifyTier(29, 30));
        assertEquals(MagCheckHudModel.AmmoTier.FULL, MagCheckHudModel.classifyTier(30, 30));
        assertEquals(MagCheckHudModel.AmmoTier.FULL, MagCheckHudModel.classifyTier(35, 30));
        assertEquals(MagCheckHudModel.AmmoTier.FULL, MagCheckHudModel.classifyTier(1, 1));
    }

    @Test
    void interpolateFillRgbTransitionsSmoothlyFromRedToAmberToCyan() {
        assertEquals(MagCheckHudModel.COLOR_LOW_RED, MagCheckHudModel.interpolateFillRgb(0.0F, MagCheckHudModel.COLOR_FULL_CYAN));
        assertEquals(MagCheckHudModel.COLOR_HALF_AMBER, MagCheckHudModel.interpolateFillRgb(0.5F, MagCheckHudModel.COLOR_FULL_CYAN));
        assertEquals(MagCheckHudModel.COLOR_FULL_CYAN, MagCheckHudModel.interpolateFillRgb(1.0F, MagCheckHudModel.COLOR_FULL_CYAN));

        // Clamps out-of-range and NaN safely
        assertEquals(MagCheckHudModel.COLOR_LOW_RED, MagCheckHudModel.interpolateFillRgb(-1.0F, MagCheckHudModel.COLOR_FULL_CYAN));
        assertEquals(MagCheckHudModel.COLOR_LOW_RED, MagCheckHudModel.interpolateFillRgb(Float.NaN, MagCheckHudModel.COLOR_FULL_CYAN));
        assertEquals(MagCheckHudModel.COLOR_FULL_CYAN, MagCheckHudModel.interpolateFillRgb(2.5F, MagCheckHudModel.COLOR_FULL_CYAN));

        // Intermediate points move blue channel up between half and full
        int q3 = MagCheckHudModel.interpolateFillRgb(0.75F, MagCheckHudModel.COLOR_FULL_CYAN);
        int bHalf = MagCheckHudModel.COLOR_HALF_AMBER & 0xFF;
        int bQ3 = q3 & 0xFF;
        int bFull = MagCheckHudModel.COLOR_FULL_CYAN & 0xFF;
        assertTrue(bQ3 > bHalf && bQ3 < bFull, "Expected smooth blue channel transition at 75% fill");
    }

    @Test
    void progressEnvelopeAndSlideUpAreSmoothAndMonotonic() {
        assertEquals(0.0F, MagCheckHudModel.computeProgressEnvelope(0.0F), 1e-5F);
        assertEquals(0.0F, MagCheckHudModel.computeProgressEnvelope(0.24F), 1e-5F);

        float prevAlpha = 0.0F;
        float prevSlide = Float.POSITIVE_INFINITY;
        for (float p = 0.25F; p <= 0.38F; p += 0.02F) {
            float alpha = MagCheckHudModel.computeProgressEnvelope(p);
            float slide = MagCheckHudModel.computeSlideOffsetY(snapshot(true, MagCheckPhase.INSPECT, p, 1.0F, 24, 30, true, false, 0.5F, 0.5F));
            assertTrue(alpha >= prevAlpha, "Fade-in should be monotonically non-decreasing");
            assertTrue(slide <= prevSlide, "Micro slide-up offset should decrease toward 0 on entry");
            prevAlpha = alpha;
            prevSlide = slide;
        }
        assertEquals(1.0F, MagCheckHudModel.computeProgressEnvelope(0.50F), 1e-5F);
        assertEquals(0.0F, MagCheckHudModel.computeSlideOffsetY(snapshot(true, MagCheckPhase.INSPECT, 0.50F, 1.0F, 24, 30, true, false, 0.5F, 0.5F)), 1e-5F);

        // Fade-out during reseat
        float prevOut = 1.0F;
        for (float p = 0.74F; p <= 0.88F; p += 0.02F) {
            float alpha = MagCheckHudModel.computeProgressEnvelope(p);
            assertTrue(alpha <= prevOut, "Fade-out should be monotonically non-increasing");
            prevOut = alpha;
        }
        assertEquals(0.0F, MagCheckHudModel.computeProgressEnvelope(0.89F), 1e-5F);

        // Abort fade multiplies envelope smoothly
        float abortHalf = MagCheckHudModel.computeTargetVisibility(
                snapshot(true, MagCheckPhase.ABORTING, 0.50F, 0.40F, 24, 30, true, false, 0.5F, 0.5F));
        assertEquals(0.40F, abortHalf, 1e-4F);
    }

    @Test
    void springAnchorSnapsOnFirstFrameAndTracksSmoothlyWithoutOvershoot() {
        MagCheckHudModel model = new MagCheckHudModel();
        MagCheckHudModel.LayoutInput layout = defaultLayout(true);

        // First visible frame should snap directly beside the magazine anchor (no fly-in from 0,0)
        MagCheckHudSnapshot s1 = snapshot(true, MagCheckPhase.INSPECT, 0.45F, 1.0F, 24, 30, true, true, 0.30F, 0.65F);
        MagCheckHudModel.FrameState f1 = model.update(s1, layout, 0.016F);
        assertTrue(f1.visible());
        assertTrue(f1.showLeaderLine());
        float expectedInitialX = 0.30F * 960.0F + MagCheckHudModel.MAG_SIDE_GAP;
        assertEquals(expectedInitialX, f1.panelX(), 1.0F);

        // Now move the projected magazine anchor smoothly rightward and advance 0.5s
        MagCheckHudSnapshot s2 = snapshot(true, MagCheckPhase.INSPECT, 0.55F, 1.0F, 24, 30, true, true, 0.42F, 0.65F);
        float expectedTargetX = 0.42F * 960.0F + MagCheckHudModel.MAG_SIDE_GAP;
        float maxSeenX = f1.panelX();
        MagCheckHudModel.FrameState last = f1;
        for (int i = 0; i < 40; i++) {
            last = model.update(s2, layout, 1.0F / 60.0F);
            maxSeenX = Math.max(maxSeenX, last.panelX());
        }
        assertEquals(expectedTargetX, last.panelX(), 1.5F, "Spring should converge to updated target");
        assertTrue(maxSeenX <= expectedTargetX + 0.5F, "Critically-damped spring must not overshoot");
    }

    @Test
    void crosshairDeadZonePushesPanelClearOfCenter() {
        float screenW = 960.0F;
        float screenH = 540.0F;
        float panelW = 110.0F;
        float panelH = 30.0F;

        // Put panel dead-center over crosshair
        float[] adjusted = MagCheckHudModel.avoidCrosshairDeadZone(
                screenW * 0.5F - panelW * 0.5F,
                screenH * 0.5F - panelH * 0.5F,
                panelW,
                panelH,
                screenW,
                screenH
        );

        float dzLeft = screenW * 0.5F - MagCheckHudModel.CROSSHAIR_DEADZONE_HALF_W;
        float dzRight = screenW * 0.5F + MagCheckHudModel.CROSSHAIR_DEADZONE_HALF_W;
        float dzTop = screenH * 0.5F - MagCheckHudModel.CROSSHAIR_DEADZONE_HALF_H;
        float dzBottom = screenH * 0.5F + MagCheckHudModel.CROSSHAIR_DEADZONE_HALF_H;

        boolean overlapsX = (adjusted[0] + panelW) > dzLeft + 1e-3F && adjusted[0] < dzRight - 1e-3F;
        boolean overlapsY = (adjusted[1] + panelH) > dzTop + 1e-3F && adjusted[1] < dzBottom - 1e-3F;
        assertFalse(overlapsX && overlapsY, "Adjusted panel must not overlap crosshair dead-zone");
    }

    @Test
    void extremeAndFallbackAnchorsClampSafelyWithinViewportAndResistNaN() {
        MagCheckHudModel model = new MagCheckHudModel();
        MagCheckHudModel.LayoutInput layout = defaultLayout(true);

        // NaN projected coordinates fall back cleanly without producing NaN
        MagCheckHudSnapshot nanSnap = snapshot(true, MagCheckPhase.INSPECT, 0.50F, 1.0F, 12, 30, false, true, Float.NaN, Float.POSITIVE_INFINITY);
        MagCheckHudModel.FrameState nanFrame = model.update(nanSnap, layout, Float.NaN);
        assertTrue(nanFrame.visible());
        assertFalse(nanFrame.showLeaderLine());
        assertTrue(Float.isFinite(nanFrame.panelX()) && Float.isFinite(nanFrame.panelY()));
        assertTrue(nanFrame.panelX() >= MagCheckHudModel.VIEWPORT_MARGIN - 0.1F);
        assertTrue(nanFrame.panelX() + layout.panelWidth() <= layout.screenWidth() - MagCheckHudModel.VIEWPORT_MARGIN + 0.1F);

        // Extreme corner projected coordinates stay strictly inside margins
        model.reset();
        MagCheckHudSnapshot cornerSnap = snapshot(true, MagCheckPhase.INSPECT, 0.50F, 1.0F, 12, 30, false, true, 0.99F, 0.99F);
        MagCheckHudModel.FrameState cornerFrame = model.update(cornerSnap, layout, 0.016F);
        assertTrue(cornerFrame.visible());
        assertTrue(cornerFrame.panelX() >= MagCheckHudModel.VIEWPORT_MARGIN - 0.1F);
        assertTrue(cornerFrame.panelY() >= MagCheckHudModel.VIEWPORT_MARGIN - 0.1F);
        assertTrue(cornerFrame.panelX() + layout.panelWidth() <= layout.screenWidth() - MagCheckHudModel.VIEWPORT_MARGIN + 0.1F);
        assertTrue(cornerFrame.panelY() + layout.panelHeight() <= layout.screenHeight() - MagCheckHudModel.VIEWPORT_MARGIN + 0.1F);
    }

    @Test
    void modelResetsCleanlyAfterSequenceCompletes() {
        MagCheckHudModel model = new MagCheckHudModel();
        MagCheckHudModel.LayoutInput layout = defaultLayout(false);

        MagCheckHudModel.FrameState active = model.update(
                snapshot(true, MagCheckPhase.INSPECT, 0.50F, 1.0F, 20, 30, true, false, 0.5F, 0.5F),
                layout,
                0.016F
        );
        assertTrue(active.visible());

        MagCheckHudModel.FrameState ended = active;
        for (int i = 0; i < 60; i++) {
            ended = model.update(MagCheckHudSnapshot.INACTIVE, layout, 0.025F);
        }
        assertFalse(ended.visible());
        assertEquals(0.0F, ended.alpha(), 1e-4F);
    }

    @Test
    void springTrackingIsFrameRateIndependentAndAdaptsLeaderSide() {
        MagCheckHudModel model60 = new MagCheckHudModel();
        MagCheckHudModel model240 = new MagCheckHudModel();
        MagCheckHudModel.LayoutInput layout = defaultLayout(true);

        // Start on right side of screen -> pill should place to the LEFT of the magazine anchor
        MagCheckHudSnapshot start = snapshot(true, MagCheckPhase.INSPECT, 0.45F, 1.0F, 18, 30, true, true, 0.72F, 0.60F);
        MagCheckHudModel.FrameState init60 = model60.update(start, layout, 1.0F / 60.0F);
        model240.update(start, layout, 1.0F / 240.0F);
        assertTrue(init60.showLeaderLine());
        assertTrue(init60.panelX() + layout.panelWidth() <= init60.leaderStartX(),
                "When mag is on right side of viewport, pill should sit to its left");

        // Move target smoothly and simulate 0.25s at 60Hz vs 240Hz
        MagCheckHudSnapshot moved = snapshot(true, MagCheckPhase.INSPECT, 0.55F, 1.0F, 18, 30, true, true, 0.78F, 0.68F);
        MagCheckHudModel.FrameState res60 = init60;
        for (int i = 0; i < 15; i++) {
            res60 = model60.update(moved, layout, 1.0F / 60.0F);
        }
        MagCheckHudModel.FrameState res240 = init60;
        for (int i = 0; i < 60; i++) {
            res240 = model240.update(moved, layout, 1.0F / 240.0F);
        }
        assertEquals(res60.panelX(), res240.panelX(), 1.0F, "60Hz and 240Hz spring X should match");
        assertEquals(res60.panelY(), res240.panelY(), 1.0F, "60Hz and 240Hz spring Y should match");
    }
}
