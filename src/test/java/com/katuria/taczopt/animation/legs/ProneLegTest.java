package com.katuria.taczopt.animation.legs;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ProneLegTest {
    private static LegPose crawl(double dx, double dz, double yaw) {
        var state = new LegMovementKinematics.PlayerLegState(1, 2, 0, 0, 0);
        var ctx = new LegMovementKinematics.ContextFlags();
        ctx.proneOrCrawling = true;
        var tuning = LegMovementKinematics.Tuning.defaults();
        for (int i = 1; i <= 40; i++) {
            state.recordTickPosition(i * dx, i * dz);
            LegMovementKinematics.updateRenderFrame(state, ctx, tuning, yaw, 0.05);
        }
        return state.smoothedPose();
    }

    @Test
    void reverseCrawlBracesWiderThanForward() {
        var forward = crawl(0, 0.045, 0);
        var back = crawl(0, -0.045, 0);
        assertTrue(back.rRotZ - back.lRotZ > forward.rRotZ - forward.lRotZ + 6);
    }

    @Test
    void sideCrawlsMirrorAndRotateWithView() {
        var left = crawl(0.045, 0, 0);
        var right = crawl(-0.045, 0, 0);
        var rotatedRight = crawl(0, -0.045, 90);
        assertTrue(Math.abs(right.rRotZ + right.lRotZ) > 10);
        assertEquals(-left.lRotZ, right.rRotZ, 1e-5);
        assertEquals(-left.rRotZ, right.lRotZ, 1e-5);
        assertEquals(right.lRotZ, rotatedRight.lRotZ, 1e-5);
        assertEquals(right.rRotZ, rotatedRight.rRotZ, 1e-5);
    }

    @Test
    void diagonalsBlendSideReachAndReverseBraceAtLowSpeed() {
        for (int sign : new int[]{-1, 1}) {
            var forward = crawl(sign * 0.018, 0.018, 0);
            var back = crawl(sign * 0.018, -0.018, 0);
            assertTrue(back.rRotZ - back.lRotZ > forward.rRotZ - forward.lRotZ + 4);
            assertTrue(Math.abs(forward.lRotX) < 9 && Math.abs(back.rRotX) < 9);
            assertTrue(forward.lRotY * sign + forward.rRotY * sign < 0);
        }
    }

    @Test
    void crawlYieldsToWaterParkourAndDisabledLegs() {
        var ctx = new LegMovementKinematics.ContextFlags();
        var tuning = LegMovementKinematics.Tuning.defaults();
        ctx.proneOrCrawling = true;
        assertTrue(LegMovementKinematics.allowCrawl(ctx, tuning));
        ctx.swimming = true;
        assertFalse(LegMovementKinematics.allowCrawl(ctx, tuning));
        ctx.swimming = false;
        ctx.parcoolBlocking = true;
        assertFalse(LegMovementKinematics.allowCrawl(ctx, tuning));
        ctx.parcoolBlocking = false;
        ctx.holdingGun = false;
        assertFalse(LegMovementKinematics.allowCrawl(ctx, tuning));
        tuning.onlyWhenHoldingGun = false;
        assertTrue(LegMovementKinematics.allowCrawl(ctx, tuning));
        tuning.enabled = false;
        assertFalse(LegMovementKinematics.allowCrawl(ctx, tuning));
    }

    @Test
    void landCrawlAlternatesLowLegsWithoutStandingStride() {
        var state = new LegMovementKinematics.PlayerLegState(1, 2, 0, 0, 0);
        var ctx = new LegMovementKinematics.ContextFlags();
        var tuning = LegMovementKinematics.Tuning.defaults();
        ctx.proneOrCrawling = true;
        double min = 0, max = 0;
        for (int tick = 1; tick <= 60; tick++) {
            state.recordTickPosition(0, tick * 0.045);
            LegMovementKinematics.updateRenderFrame(state, ctx, tuning, 0, 0.05);
            assertEquals(0, state.activeWeight());
            var p = state.smoothedPose();
            assertTrue(Math.abs(p.lRotX) < 9 && Math.abs(p.rRotX) < 9);
            min = Math.min(min, p.lRotZ + p.rRotZ);
            max = Math.max(max, p.lRotZ + p.rRotZ);
        }
        assertTrue(min < -3 && max > 3, "No alternating crawl stroke: " + min + " / " + max);
        assertTrue(state.proneWeight() > 0.99);
        for (int i = 0; i < 20; i++) {
            state.recordTickPosition(0, 60 * 0.045);
            LegMovementKinematics.updateRenderFrame(state, ctx, tuning, 0, 0.05);
        }
        assertEquals(0, state.smoothedPose().lRotZ + state.smoothedPose().rRotZ, 1e-4);
        ctx.swimming = true;
        LegMovementKinematics.updateRenderFrame(state, ctx, tuning, 0, 0.05);
        assertTrue(state.smoothedPose().isApproximatelyZero(1e-6));
    }
}
