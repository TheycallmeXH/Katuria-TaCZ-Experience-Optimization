package com.katuria.taczopt.recoil;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SubFrameRecoilEvaluatorTest {

    private static RecoilSpline createSampleSpline(double peak, double endVal) {
        double[] knots = {0.0, 30.0, 120.0, 240.0};
        double[][] polys = {
                cubic(0.0, peak, 30.0),
                cubic(peak, peak * 0.45, 90.0),
                cubic(peak * 0.45, endVal, 120.0)
        };
        return new RecoilSpline(knots, polys);
    }

    private static double[] cubic(double y0, double y1, double dx) {
        double dy = y1 - y0;
        return new double[]{y0, 0.0, 3.0 * dy / (dx * dx), -2.0 * dy / (dx * dx * dx)};
    }

    @Test
    void highRefreshRateInvarianceAcross60To360Fps() {
        RecoilSpline pitch = createSampleSpline(2.8, 0.35);
        RecoilSpline yaw = createSampleSpline(-0.65, -0.10);

        double[] finalPitchTotals = new double[4];
        double[] finalYawTotals = new double[4];
        int[] refreshRates = {60, 144, 240, 360};

        for (int r = 0; r < refreshRates.length; r++) {
            int fps = refreshRates[r];
            long frameNanos = Math.round(1_000_000_000.0 / fps);
            SubFrameRecoilEvaluator eval = new SubFrameRecoilEvaluator();
            long start = 10_000_000_000L;
            eval.beginShot(start, true, true);

            double sumPitch = 0.0;
            double sumYaw = 0.0;
            int steps = (int) Math.ceil(fps * 0.35);
            for (int f = 1; f <= steps; f++) {
                SubFrameRecoilEvaluator.FrameDelta d = eval.step(start + f * frameNanos, pitch, yaw);
                assertTrue(Double.isFinite(d.pitchDelta()));
                assertTrue(Double.isFinite(d.yawDelta()));
                sumPitch += d.pitchDelta();
                sumYaw += d.yawDelta();
            }

            assertFalse(eval.isActive(), "Evaluator must finish cleanly after maxKnot at " + fps + " FPS");
            finalPitchTotals[r] = sumPitch;
            finalYawTotals[r] = sumYaw;

            assertEquals(pitch.value(pitch.maxKnot()), sumPitch, 1e-9, "Exact pitch integral at " + fps + " FPS");
            assertEquals(yaw.value(yaw.maxKnot()), sumYaw, 1e-9, "Exact yaw integral at " + fps + " FPS");
        }

        // All refresh rates converge to the exact same final camera angle
        for (int r = 1; r < refreshRates.length; r++) {
            assertEquals(finalPitchTotals[0], finalPitchTotals[r], 1e-9);
            assertEquals(finalYawTotals[0], finalYawTotals[r], 1e-9);
        }
    }

    @Test
    void lagSpikeCompletesTailExactlyOnceWithoutResidualDrop() {
        RecoilSpline pitch = createSampleSpline(3.0, 0.0);
        SubFrameRecoilEvaluator eval = new SubFrameRecoilEvaluator();
        long start = 5_000_000_000L;
        eval.beginShot(start, true, false);

        // Frame 1 at 15ms (mid-onset)
        SubFrameRecoilEvaluator.FrameDelta mid = eval.step(start + 15_000_000L, pitch, null);
        assertTrue(mid.pitchDelta() > 0.0);
        assertTrue(mid.active());

        // Severe lag spike jumps directly to 900ms (way past maxKnot=240ms)
        SubFrameRecoilEvaluator.FrameDelta spike = eval.step(start + 900_000_000L, pitch, null);
        assertEquals(0.0, mid.pitchDelta() + spike.pitchDelta(), 1e-9, "Tail residual must be fully recovered on lag spike");
        assertFalse(spike.active());

        // Subsequent frames must emit exact zero
        SubFrameRecoilEvaluator.FrameDelta after = eval.step(start + 916_000_000L, pitch, null);
        assertEquals(0.0, after.pitchDelta(), 1e-12);
        assertFalse(after.active());
    }

    @Test
    void backwardClockJumpAndResetAreSafe() {
        RecoilSpline pitch = createSampleSpline(2.0, 0.0);
        SubFrameRecoilEvaluator eval = new SubFrameRecoilEvaluator();
        long start = 1_000_000_000L;
        eval.beginShot(start, true, false);

        // Timestamp before startNanos -> safe zero
        SubFrameRecoilEvaluator.FrameDelta before = eval.step(start - 5_000_000L, pitch, null);
        assertEquals(0.0, before.pitchDelta(), 1e-12);

        // Advance to 20ms then regress to 10ms -> monotonic hold (zero backward jump)
        SubFrameRecoilEvaluator.FrameDelta at20 = eval.step(start + 20_000_000L, pitch, null);
        assertTrue(at20.pitchDelta() > 0.0);
        SubFrameRecoilEvaluator.FrameDelta regressed = eval.step(start + 10_000_000L, pitch, null);
        assertEquals(0.0, regressed.pitchDelta(), 1e-12);

        eval.reset();
        assertFalse(eval.isActive());
        assertEquals(0.0, eval.step(start + 30_000_000L, pitch, null).pitchDelta(), 1e-12);
    }
}
