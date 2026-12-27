package com.katuria.taczopt.animation.legs;

import org.joml.Matrix3f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CrouchHipTest {
    @Test
    void rifleCrouchWalkKeepsBothThighsInsideTheRotatedWaist() {
        // Two extremes of the TaCZ rifle crouch_walk_upper torso track.
        verifyCycle(-0.2f, -1.75f, 14.275, 44.5119, 4.93656);
        verifyCycle(0.3f, -2.3f, 16.525, 44.17646, 7.85327);
    }

    @Test
    void vanillaCrouchAndNeutralTorsoKeepHipContact() {
        verifyCycle(3.2f, 0, Math.toDegrees(0.5), 0, 0);
        verifyCycle(0, 0, 0, 0, 0);
        verifyCycle(-0.3f, 2.3f, 16.525, -44.17646, -7.85327);
    }

    @Test
    void proneStrideStaysConnectedToRifleTorsoDuringLean() {
        var ctx = new LegMovementKinematics.ContextFlags();
        ctx.proneOrCrawling = true;
        var tuning = LegMovementKinematics.Tuning.defaults();
        var pose = new LegPose();
        for (int side : new int[]{-1, 1}) {
            var state = new LegMovementKinematics.PlayerLegState(1, 2, 0, 0, 0);
            var torso = new Matrix3f().rotationZYX(side * 0.24f, 0.277f, -0.206f);
            for (int tick = 1; tick <= 40; tick++) {
                state.recordTickPosition(side * tick * 0.03, tick * 0.03);
                LegMovementKinematics.updateRenderFrame(state, ctx, tuning, 0, 0.05);
                pose.copyFrom(state.smoothedPose());
                pose.placeAtHips(true, side, 0, 0, torso);
                assertContact(torso, pose.lx - side, pose.ly, pose.lz, 1);
                assertContact(torso, pose.rx - side, pose.ry, pose.rz, -1);
            }
        }
    }

    @Test
    void standingAndSprintingKeepTheirOriginalPivots() {
        var pose = new LegPose();
        pose.set(0.1, -0.5, 1.2, 26, 1, 0, -0.1, 0.1, -1.2, -20, -1, 0);
        pose.placeAtHips(false, 4, 2, 3, new Matrix3f().rotationX(0.5f));
        assertEquals(2, pose.lx, 1e-5);
        assertEquals(-2, pose.rx, 1e-5);
        assertEquals(11.5, pose.ly, 1e-5);
        assertEquals(12.1, pose.ry, 1e-5);
        assertEquals(1.2, pose.lz, 1e-5);
        assertEquals(-1.2, pose.rz, 1e-5);
    }

    private static void verifyCycle(float y, float z, double pitch, double yaw, double roll) {
        var torso = new Matrix3f().rotationZYX((float) Math.toRadians(roll),
                (float) Math.toRadians(yaw), (float) Math.toRadians(pitch));
        var ctx = new LegMovementKinematics.ContextFlags();
        ctx.crouching = true;
        var tuning = LegMovementKinematics.Tuning.defaults();
        tuning.crouchStrideScale = 0.7;
        var pose = new LegPose();
        for (int sector = 0; sector < 8; sector++) {
            var state = new LegMovementKinematics.PlayerLegState(1, 2, 0, 0, 0);
            double angle = Math.toRadians(45 * sector);
            for (int tick = 1; tick <= 50; tick++) {
                double dist = Math.min(tick, 36) * 0.06;
                state.recordTickPosition(-Math.sin(angle) * dist, Math.cos(angle) * dist);
                for (int frame = 0; frame < 3; frame++) {
                    LegMovementKinematics.updateRenderFrame(state, ctx, tuning, 0, 1.0 / 60);
                    pose.copyFrom(state.smoothedPose());
                    pose.placeAtHips(true, 0, y, z, torso);
                    assertContact(torso, pose.lx, pose.ly - y, pose.lz - z, 1);
                    assertContact(torso, pose.rx, pose.ry - y, pose.rz - z, -1);
                }
            }
        }
    }

    private static void assertContact(Matrix3f torso, double x, double y, double z, int side) {
        var root = new Vector3f((float) x, (float) y, (float) z).mulTranspose(torso);
        // The torso spans x=[-4,4], y=[0,12], z=[-2,2]. Keep a margin for leg rotation.
        assertTrue(root.x * side >= 1.2 && root.x * side <= 2.8
                && root.y >= 9.5 && root.y <= 11.65 && Math.abs(root.z) <= 1.5,
                () -> "thigh pivot outside waist: " + root);
    }
}
