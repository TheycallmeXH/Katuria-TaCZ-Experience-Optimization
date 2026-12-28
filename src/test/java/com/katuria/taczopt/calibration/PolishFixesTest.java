package com.katuria.taczopt.calibration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.katuria.taczopt.compat.sprint.SprintBodyTurnController;
import com.katuria.taczopt.muzzle.MuzzleGlowRenderer;
import com.txttext.taczlabs.hud.indicator.AdsSightTracker;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;

final class PolishFixesTest {

    @Test
    void adsSightTrackerIdentifiesReciprocatingPistolSlideAndBoundsAngularFlip() {
        assertTrue(AdsSightTracker.isReciprocatingSlideOrBolt("slide"));
        assertTrue(AdsSightTracker.isReciprocatingSlideOrBolt("Slide_Upper"));
        assertTrue(AdsSightTracker.isReciprocatingSlideOrBolt("bolt_carrier"));
        assertFalse(AdsSightTracker.isReciprocatingSlideOrBolt("gun_and_righthand"));
        assertFalse(AdsSightTracker.isReciprocatingSlideOrBolt("scope_pos"));

        // Simulate a sharp 25-degree pistol upward muzzle flip at ADS (oz = -0.25)
        Matrix4f flippedSight = new Matrix4f()
                .translate(0.0F, 0.0F, -0.25F)
                .rotateX((float) Math.toRadians(25.0));
        Matrix4f proj = new Matrix4f().perspective((float) Math.toRadians(60.0), 16.0F / 9.0F, 0.05F, 100.0F);
        float[] ndc = AdsSightTracker.projectSightToNdc(flippedSight, proj, 0.85F);
        assertNotNull(ndc);
        // Must stay strictly within the tightened MAX_NDC_CLAMP (0.28) and never fling across screen
        assertTrue(Math.abs(ndc[0]) <= 0.281F && Math.abs(ndc[1]) <= 0.281F,
                "Flipped pistol sight NDC must remain tightly bounded: " + ndc[1]);
    }

    @Test
    void muzzleGlowHidesOnlyInsideMagnifiedScopesDuringAds() {
        // 8x scope while fully ADS -> must hide 1P muzzle glow
        assertTrue(MuzzleGlowRenderer.shouldHideInMagnifiedScope(0.95F, true, new float[]{8.0F}, 0));
        // LPVO 1x-6x switched to 6x -> hide; switched to 1x -> keep visible
        assertTrue(MuzzleGlowRenderer.shouldHideInMagnifiedScope(0.90F, true, new float[]{1.0F, 6.0F}, 1));
        assertFalse(MuzzleGlowRenderer.shouldHideInMagnifiedScope(0.90F, true, new float[]{1.0F, 6.0F}, 0));
        // Pure 1x red-dot sight (isScope = false) -> keep visible
        assertFalse(MuzzleGlowRenderer.shouldHideInMagnifiedScope(1.0F, false, new float[]{1.25F}, 0));
        // Hipfire / early ADS transition -> keep visible
        assertFalse(MuzzleGlowRenderer.shouldHideInMagnifiedScope(0.40F, true, new float[]{8.0F}, 0));
    }

    @Test
    void sprintBodyTurnBlendRampsSmoothlyAndAttenuatesNeckTwist() {
        float b = 0.0F;
        for (int i = 0; i < 30; i++) {
            b = SprintBodyTurnController.stepBlend(b, 1.0F, 1.0 / 60.0);
        }
        assertTrue(b > 0.90F && b <= 1.0F, "Should smoothly approach 1.0 over 0.5s: " + b);

        float down = SprintBodyTurnController.stepBlend(1.0F, 0.0F, 1.0 / 60.0);
        assertTrue(down > 0.80F && down < 0.98F, "Must smoothly ramp down without 1-frame snap: " + down);

        assertEquals(1.0F, SprintBodyTurnController.computeHeadYawScale(0.0F), 1e-5F);
        float sprintScale = SprintBodyTurnController.computeHeadYawScale(1.0F);
        assertTrue(sprintScale > 0.35F && sprintScale < 0.50F,
                "Head yaw scale softens -45 deg sideways twist to ~19 deg glance: " + sprintScale);
    }
}
