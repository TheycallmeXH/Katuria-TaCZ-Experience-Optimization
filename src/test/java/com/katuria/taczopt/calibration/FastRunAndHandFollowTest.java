package com.katuria.taczopt.calibration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.katuria.taczopt.calibration.client.AttachmentCalibrationClient;
import org.junit.jupiter.api.Test;
import org.mods.gd656peek.compat.parcool.ParCoolCompat;

final class FastRunAndHandFollowTest {

    @Test
    void diagonalFastRunLeanFlipsInvertedParCoolRollToMatchTravelDirection() {
        // W+D (strafe right: xxa = -0.98) produces inverted rawRollDeg = -23.5 from ParCool -> must lean RIGHT (+)
        float rightRoll = ParCoolCompat.adjustFastRunLeanRollDegrees(-23.5F, -0.98F, -0.2, 0.2, 0.0F);
        assertTrue(rightRoll > 10.0F && rightRoll <= 18.0F, "W+D must lean right (+): " + rightRoll);

        // W+A (strafe left: xxa = +0.98) produces inverted rawRollDeg = +23.5 from ParCool -> must lean LEFT (-)
        float leftRoll = ParCoolCompat.adjustFastRunLeanRollDegrees(23.5F, 0.98F, 0.2, 0.2, 0.0F);
        assertTrue(leftRoll < -10.0F && leftRoll >= -18.0F, "W+A must lean left (-): " + leftRoll);

        // Remote player diagonal right (xxa = 0, moving West-South (-0.2, +0.2) while looking South 0°)
        float remoteRightRoll = ParCoolCompat.adjustFastRunLeanRollDegrees(-20.0F, 0.0F, -0.2, 0.2, 0.0F);
        assertTrue(remoteRightRoll > 10.0F, "Remote diagonal right must lean right (+): " + remoteRightRoll);

        // Straight W + mouse turning right (xxa = 0, velocity straight South (0, +0.3)) preserves ParCool's native roll
        float mouseTurnRoll = ParCoolCompat.adjustFastRunLeanRollDegrees(15.0F, 0.0F, 0.0, 0.3, 0.0F);
        assertEquals(15.0F, mouseTurnRoll, 1e-4F);
    }

    @Test
    void comfortableHandShiftAndWristPivotedStretchStayNaturalAndBounded() {
        assertEquals(0.0F, AttachmentCalibrationClient.computeComfortableHandShiftPx(0.0F, 0.85), 1e-5F);

        float mildFwd = AttachmentCalibrationClient.computeComfortableHandShiftPx(-1.5F, 0.85);
        float extremeFwd = AttachmentCalibrationClient.computeComfortableHandShiftPx(-6.5F, 1.0);
        assertTrue(mildFwd < -1.0F && mildFwd > -1.4F);
        assertTrue(extremeFwd < mildFwd && extremeFwd > -3.2F, "Extreme forward shift asymptotically capped: " + extremeFwd);

        // Arm length stretches smoothly only when reaching forward, stays 1.0 when pulling rearward
        float fwdStretch = AttachmentCalibrationClient.computeArmLengthStretchFactor(-2.4F);
        assertEquals(1.20F, fwdStretch, 1e-4F);
        assertTrue(AttachmentCalibrationClient.computeArmLengthStretchFactor(-5.0F) <= 1.28F);
        assertEquals(1.0F, AttachmentCalibrationClient.computeArmLengthStretchFactor(2.0F), 1e-5F);
    }
}
