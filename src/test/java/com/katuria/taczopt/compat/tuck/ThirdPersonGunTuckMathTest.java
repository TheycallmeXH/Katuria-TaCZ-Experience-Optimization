package com.katuria.taczopt.compat.tuck;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class ThirdPersonGunTuckMathTest {

    @Test
    void computesScaledPitchPullbackAndPreservesSignForInvertedTuck() {
        ThirdPersonGunTuckMath.TuckPose upTuck = ThirdPersonGunTuckMath.computePose(
                1.0F, 60.0F, 1.0F, 0.0F, 0.90, 0.26, 0.38);
        assertTrue(upTuck.isActive());
        assertEquals(54.0F, upTuck.pitchDegrees(), 1e-4F);
        assertEquals(0.26F, upTuck.translateZ(), 1e-4F);
        assertEquals(0.38F, upTuck.pivotZ(), 1e-4F);

        ThirdPersonGunTuckMath.TuckPose downTuck = ThirdPersonGunTuckMath.computePose(
                0.5F, -60.0F, 1.0F, 0.0F, 0.90, 0.26, 0.38);
        assertTrue(downTuck.isActive());
        assertEquals(-27.0F, downTuck.pitchDegrees(), 1e-4F);
        assertEquals(0.13F, downTuck.translateZ(), 1e-4F);
    }

    @Test
    void attenuatesSmoothlyDuringSprintAndGuardsNonFiniteValues() {
        ThirdPersonGunTuckMath.TuckPose halfSprint = ThirdPersonGunTuckMath.computePose(
                1.0F, 60.0F, 1.0F, 0.5F, 0.90, 0.26, 0.38);
        assertEquals(27.0F, halfSprint.pitchDegrees(), 1e-4F);
        assertEquals(0.13F, halfSprint.translateZ(), 1e-4F);

        ThirdPersonGunTuckMath.TuckPose fullSprint = ThirdPersonGunTuckMath.computePose(
                1.0F, 60.0F, 1.0F, 1.0F, 0.90, 0.26, 0.38);
        assertEquals(ThirdPersonGunTuckMath.TuckPose.NONE, fullSprint);

        assertEquals(ThirdPersonGunTuckMath.TuckPose.NONE,
                ThirdPersonGunTuckMath.computePose(Float.NaN, 60.0F, 1.0F, 0.0F, 0.9, 0.26, 0.38));
        assertEquals(ThirdPersonGunTuckMath.TuckPose.NONE,
                ThirdPersonGunTuckMath.computePose(1.0F, Float.POSITIVE_INFINITY, 1.0F, 0.0F, 0.9, 0.26, 0.38));
    }

    @Test
    void advanceSmoothlyConvergesAndRecoversFromNaN() {
        float p = 0.0F;
        for (int i = 0; i < 60; i++) {
            p = ThirdPersonGunTuckMath.advance(p, 1.0F, 1.0F / 60.0F);
        }
        assertTrue(p > 0.99F && p <= 1.0F);

        assertEquals(0.0F, ThirdPersonGunTuckMath.advance(Float.NaN, 0.0F, 0.016F), 1e-6F);
        float recovered = ThirdPersonGunTuckMath.advance(Float.NaN, 1.0F, 0.016F);
        assertTrue(Float.isFinite(recovered) && recovered > 0.0F && recovered < 1.0F);
    }
}
