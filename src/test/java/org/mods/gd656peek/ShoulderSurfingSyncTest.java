package org.mods.gd656peek;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import org.mods.gd656peek.compat.other.ExternalModCompat;

import static org.junit.jupiter.api.Assertions.*;

class ShoulderSurfingSyncTest {

    @Test
    void detectsWhenShoulderNeedsSwapForPeekDirection() {
        // ShoulderSurfing convention: offsetX < 0 is Right Shoulder, offsetX > 0 is Left Shoulder
        // Peek convention: +1 = Right Peek (E), -1 = Left Peek (Q)
        assertFalse(ExternalModCompat.shouldSwapShoulder(-0.75, 1), "Already on right shoulder for right peek");
        assertTrue(ExternalModCompat.shouldSwapShoulder(-0.75, -1), "Right shoulder must swap for left peek");
        assertFalse(ExternalModCompat.shouldSwapShoulder(0.75, -1), "Already on left shoulder for left peek");
        assertTrue(ExternalModCompat.shouldSwapShoulder(0.75, 1), "Left shoulder must swap for right peek");
        assertFalse(ExternalModCompat.shouldSwapShoulder(0.0, 1), "Centered camera should not spam swap");
        assertFalse(ExternalModCompat.shouldSwapShoulder(-0.75, 0), "No peek -> no swap");
    }

    @Test
    void keepSwappedModeAppliesExtraOutwardCompensationInCorrectDirection() {
        // Right shoulder (-0.75) + right peek (+1.0) + extra 0.45 -> -1.20 (further right)
        double rightPeek = ExternalModCompat.computeShoulderSurfingTargetOffsetX(
            -0.75, 1.0F, 0.45, Config.ShoulderSurfingReturnMode.KEEP_SWAPPED_SHOULDER
        );
        assertEquals(-1.20, rightPeek, 1.0E-5);

        // Left shoulder (+0.75) + left peek (-1.0) + extra 0.45 -> +1.20 (further left)
        double leftPeek = ExternalModCompat.computeShoulderSurfingTargetOffsetX(
            0.75, -1.0F, 0.45, Config.ShoulderSurfingReturnMode.KEEP_SWAPPED_SHOULDER
        );
        assertEquals(1.20, leftPeek, 1.0E-5);

        // Partial wall-limited lean (+0.5) -> proportional outward shift (-0.75 - 0.225 = -0.975)
        double partial = ExternalModCompat.computeShoulderSurfingTargetOffsetX(
            -0.75, 0.5F, 0.45, Config.ShoulderSurfingReturnMode.KEEP_SWAPPED_SHOULDER
        );
        assertEquals(-0.975, partial, 1.0E-5);

        // Released (0.0) -> cleanly returns to base shoulder (-0.75)
        double released = ExternalModCompat.computeShoulderSurfingTargetOffsetX(
            -0.75, 0.0F, 0.45, Config.ShoulderSurfingReturnMode.KEEP_SWAPPED_SHOULDER
        );
        assertEquals(-0.75, released, 1.0E-5);
    }

    @Test
    void returnToOriginalModeSmoothlyGlidesAcrossShouldersAndBack() {
        // Starting on right shoulder (-0.75), peeking full left (-1.0) -> +1.20 (left shoulder + 0.45 outward)
        double fullLeft = ExternalModCompat.computeShoulderSurfingTargetOffsetX(
            -0.75, -1.0F, 0.45, Config.ShoulderSurfingReturnMode.RETURN_TO_ORIGINAL_SHOULDER
        );
        assertEquals(1.20, fullLeft, 1.0E-5);

        // Halfway through returning (-0.5) -> smoothly halfway between -0.75 and +1.20 = +0.225
        double halfway = ExternalModCompat.computeShoulderSurfingTargetOffsetX(
            -0.75, -0.5F, 0.45, Config.ShoulderSurfingReturnMode.RETURN_TO_ORIGINAL_SHOULDER
        );
        assertEquals(0.225, halfway, 1.0E-5);

        // Fully released (0.0) -> back to exact original right shoulder (-0.75)
        double back = ExternalModCompat.computeShoulderSurfingTargetOffsetX(
            -0.75, 0.0F, 0.45, Config.ShoulderSurfingReturnMode.RETURN_TO_ORIGINAL_SHOULDER
        );
        assertEquals(-0.75, back, 1.0E-5);
    }

    @Test
    void solvesExactShoulderSurfingAimRotationToEliminateFirstPersonParallax() {
        Vec3 playerEye = new Vec3(10.0, 65.62, -4.0);
        Vec3 shoulderOffset = new Vec3(-0.975, 0.0, 2.825);

        // Test several angles including wrap-around near +/-180 deg and vertical pitch
        float[][] angles = new float[][]{
            {0.0F, 0.0F},
            {-12.5F, 37.0F},
            {18.0F, -175.0F},
            {-25.0F, 178.0F}
        };
        for (float[] pair : angles) {
            float fpXRot = pair[0];
            float fpYRot = pair[1];
            // Target 14 blocks straight ahead of the first-person leaned eye
            Vec3 fpLook = ExternalModCompat.computeLookDirection(fpXRot, fpYRot);
            Vec3 targetPoint = playerEye.add(fpLook.scale(14.0));

            float[] solved = ExternalModCompat.solveShoulderSurfingAimRotation(
                playerEye, targetPoint, shoulderOffset, fpXRot, fpYRot
            );

            // Verify the solved 3rd-person camera ray passes directly through targetPoint!
            Vec3 camPos = ExternalModCompat.computeShoulderCameraPosition(
                playerEye, solved[0], solved[1], shoulderOffset
            );
            Vec3 camDir = ExternalModCompat.computeLookDirection(solved[0], solved[1]);
            Vec3 toTarget = targetPoint.subtract(camPos);
            double proj = toTarget.dot(camDir);
            assertTrue(proj > 0.0, "Target must remain in front of camera");
            Vec3 closestPoint = camPos.add(camDir.scale(proj));
            double missError = closestPoint.distanceTo(targetPoint);
            assertTrue(missError < 0.002, "Solved ShoulderSurfing crosshair ray missed target by " + missError);

            // Verify yaw didn't jump by 360 degrees across +/-180 boundary
            assertTrue(Math.abs(solved[1] - fpYRot) < 10.0F, "Expected small yaw parallax correction, got " + (solved[1] - fpYRot));
        }
    }

    @Test
    void solvesDirectLookRotationAndGuardsUltraCloseTargets() {
        Vec3 eye = new Vec3(0.0, 70.0, 0.0);
        Vec3 target = new Vec3(-3.0, 69.0, 12.0);
        float[] solved = ExternalModCompat.solveDirectLookRotation(eye, target, 0.0F, 0.0F);
        Vec3 dir = ExternalModCompat.computeLookDirection(solved[0], solved[1]);
        Vec3 expected = target.subtract(eye).normalize();
        assertEquals(expected.x, dir.x, 1.0E-4);
        assertEquals(expected.y, dir.y, 1.0E-4);
        assertEquals(expected.z, dir.z, 1.0E-4);

        // Ultra-close wall (< 1.0m) should safely preserve original rotation instead of spinning wildly
        Vec3 tooClose = eye.add(0.0, 0.0, 0.5);
        float[] safe = ExternalModCompat.solveShoulderSurfingAimRotation(
            eye, tooClose, new Vec3(-0.975, 0.0, 2.825), 5.0F, 12.0F
        );
        assertEquals(5.0F, safe[0], 1.0E-5F);
        assertEquals(12.0F, safe[1], 1.0E-5F);
    }
}
