package com.katuria.taczopt.compat.sprint;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.mods.gd656peek.compat.parcool.ParCoolCompat;

final class SprintBodyTurnControllerTest {

    @Test
    void unwrapPreviousAngleEliminates360WrapSeamSpikes() {
        // Crossing +180 -> -179: previous +179 must unwrap to -181 so linear lerp spans only +2 deg
        float unwrappedA = SprintBodyTurnController.unwrapPreviousAngle(-179.0F, 179.0F);
        assertEquals(-181.0F, unwrappedA, 1e-4F);
        assertTrue(Math.abs(-179.0F - unwrappedA) <= 180.0F);

        // Crossing -180 -> +179: previous -179 must unwrap to +181
        float unwrappedB = SprintBodyTurnController.unwrapPreviousAngle(179.0F, -179.0F);
        assertEquals(181.0F, unwrappedB, 1e-4F);
        assertTrue(Math.abs(179.0F - unwrappedB) <= 180.0F);

        // Normal non-wrapping step stays identical
        assertEquals(42.0F, SprintBodyTurnController.unwrapPreviousAngle(45.0F, 42.0F), 1e-4F);
    }

    @Test
    void fastRunLeanRollIsContinuousAcrossStrafeTransitionsWithZeroJump() {
        // Straight forward mouse-steered turn right: preserved smoothly
        float mouseTurnRight = ParCoolCompat.adjustFastRunLeanRollDegrees(12.0F, 0.0F, 0.0, 0.25, 0.0F);
        assertEquals(12.0F, mouseTurnRight, 1e-3F);

        // Diagonal right (W+D: xxa < 0, moving +right): must bank right (> 0) even if raw ParCool roll is inverted (-22)
        float diagRight = ParCoolCompat.adjustFastRunLeanRollDegrees(-22.0F, -0.98F, -0.18, 0.18, 0.0F);
        assertTrue(diagRight > 8.0F && diagRight <= 18.0F, "Diagonal right must bank right, got " + diagRight);

        // Diagonal left (W+A: xxa > 0, moving -right): must bank left (< 0) even if raw ParCool roll is inverted (+22)
        float diagLeft = ParCoolCompat.adjustFastRunLeanRollDegrees(22.0F, 0.98F, 0.18, 0.18, 0.0F);
        assertTrue(diagLeft < -8.0F && diagLeft >= -18.0F, "Diagonal left must bank left, got " + diagLeft);

        // Sweep strafe input smoothly across old 0.10/0.25 thresholds: consecutive steps must have no violent cliff
        float prev = ParCoolCompat.adjustFastRunLeanRollDegrees(-18.0F, 0.0F, 0.0, 0.25, 0.0F);
        for (int i = 1; i <= 40; i++) {
            float xxa = -i * 0.025F;
            float cur = ParCoolCompat.adjustFastRunLeanRollDegrees(-18.0F, xxa, -0.05 * (i / 40.0), 0.25, 0.0F);
            assertTrue(Math.abs(cur - prev) < 3.0F, "Expected smooth ramp without binary flip, jump=" + Math.abs(cur - prev));
            prev = cur;
        }
    }

    @Test
    void rollSlewRateLimiterPreventsSingleFrameFlashes() {
        float next = SprintBodyTurnController.stepRollDegrees(-15.0F, 15.0F, 1.0 / 60.0);
        // Max slew is 160 deg/s => at 60Hz, <= 2.67 deg per frame
        assertTrue(next > -15.0F && next <= -12.0F, "Single-frame step must be slew-limited, got " + next);

        // Converges smoothly over 0.6s
        float v = -15.0F;
        for (int i = 0; i < 45; i++) {
            v = SprintBodyTurnController.stepRollDegrees(v, 13.5F, 1.0 / 60.0);
        }
        assertEquals(13.5F, v, 0.6F);
    }

    @Test
    void headYawAttenuationAppliesOnlyForArmedSprintBlend() {
        assertEquals(1.0F, SprintBodyTurnController.computeHeadYawScale(0.0F), 1e-5F);
        float armedScale = SprintBodyTurnController.computeHeadYawScale(1.0F);
        assertTrue(armedScale > 0.30F && armedScale < 0.45F);
    }
}
