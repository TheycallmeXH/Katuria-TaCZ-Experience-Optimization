package com.katuria.taczopt.recoil;

/**
 * High-refresh-rate, frame-rate-independent sub-millisecond recoil spline evaluator.
 * <p>
 * Solves two subtle issues in TaCZ's default {@code CameraSetupEvent.applyCameraRecoil}:
 * <ol>
 *   <li><b>1ms quantization jitter at 120Hz-360Hz+:</b> TaCZ evaluates splines using integer
 *       milliseconds ({@code GunTime.nowMillis() - shootTimeStamp}), producing frame-to-frame
 *       velocity jitter during the fast 30ms recoil onset. This evaluator uses sub-millisecond
 *       nanosecond timestamps ({@code elapsedMs = (nowNanos - startNanos) / 1e6}).</li>
 *   <li><b>Lag-spike &amp; tail residual drop:</b> When a frame step jumps past {@code maxKnot},
 *       TaCZ skips {@code isValidPoint(t)} and never applies the final segment to the endpoint.
 *       This evaluator cleanly completes the endpoint delta exactly once and marks the spline done.</li>
 * </ol>
 */
public final class SubFrameRecoilEvaluator {
    private static final double NANOS_PER_MS = 1_000_000.0;
    /** Maximum single-frame recoil rotation clamp (degrees) to guard against extreme spline anomalies. */
    private static final double MAX_SINGLE_STEP_DEGREES = 60.0;

    private long startNanos = -1L;
    private double lastElapsedMs = 0.0;
    private double lastPitchValue = 0.0;
    private double lastYawValue = 0.0;
    private boolean pitchCompleted = true;
    private boolean yawCompleted = true;

    public record FrameDelta(double pitchDelta, double yawDelta, double pitchValue, double yawValue, boolean active) {
        public static final FrameDelta ZERO = new FrameDelta(0.0, 0.0, 0.0, 0.0, false);
    }

    /**
     * Starts tracking a new shot at {@code nowNanos}.
     */
    public synchronized void beginShot(long nowNanos, boolean hasPitch, boolean hasYaw) {
        this.startNanos = nowNanos;
        this.lastElapsedMs = 0.0;
        this.lastPitchValue = 0.0;
        this.lastYawValue = 0.0;
        this.pitchCompleted = !hasPitch;
        this.yawCompleted = !hasYaw;
    }

    /**
     * Resets state completely (e.g. on TaCZ {@code resetTimestamp()}, player logout, or respawn).
     */
    public synchronized void reset() {
        this.startNanos = -1L;
        this.lastElapsedMs = 0.0;
        this.lastPitchValue = 0.0;
        this.lastYawValue = 0.0;
        this.pitchCompleted = true;
        this.yawCompleted = true;
    }

    public synchronized boolean isActive() {
        return startNanos >= 0L && (!pitchCompleted || !yawCompleted);
    }

    /**
     * Evaluates the exact incremental pitch &amp; yaw deltas to subtract from player camera angles
     * at monotonic nanosecond timestamp {@code nowNanos}.
     */
    public synchronized FrameDelta step(long nowNanos, RecoilSpline pitchSpline, RecoilSpline yawSpline) {
        if (startNanos < 0L || (pitchCompleted && yawCompleted)) {
            return FrameDelta.ZERO;
        }

        long rawDeltaNanos = nowNanos - startNanos;
        if (rawDeltaNanos < 0L) {
            // Clock jumped backwards (e.g. GunTime epoch reset); ignore this frame safely
            return FrameDelta.ZERO;
        }

        double elapsedMs = rawDeltaNanos / NANOS_PER_MS;
        if (!Double.isFinite(elapsedMs)) {
            return FrameDelta.ZERO;
        }
        // Enforce monotonic non-decreasing evaluation time
        if (elapsedMs < lastElapsedMs) {
            elapsedMs = lastElapsedMs;
        }
        lastElapsedMs = elapsedMs;

        double pitchDelta = 0.0;
        double yawDelta = 0.0;

        if (!pitchCompleted) {
            if (pitchSpline == null) {
                pitchCompleted = true;
            } else {
                double maxT = pitchSpline.maxKnot();
                double sampleT = Math.min(elapsedMs, maxT);
                if (sampleT >= pitchSpline.minKnot()) {
                    double target = pitchSpline.valueClamped(sampleT);
                    if (Double.isFinite(target)) {
                        pitchDelta = clampDelta(target - lastPitchValue);
                        lastPitchValue = target;
                    }
                }
                if (elapsedMs >= maxT) {
                    pitchCompleted = true;
                }
            }
        }

        if (!yawCompleted) {
            if (yawSpline == null) {
                yawCompleted = true;
            } else {
                double maxT = yawSpline.maxKnot();
                double sampleT = Math.min(elapsedMs, maxT);
                if (sampleT >= yawSpline.minKnot()) {
                    double target = yawSpline.valueClamped(sampleT);
                    if (Double.isFinite(target)) {
                        yawDelta = clampDelta(target - lastYawValue);
                        lastYawValue = target;
                    }
                }
                if (elapsedMs >= maxT) {
                    yawCompleted = true;
                }
            }
        }

        boolean stillActive = !pitchCompleted || !yawCompleted;
        return new FrameDelta(pitchDelta, yawDelta, lastPitchValue, lastYawValue, stillActive);
    }

    private static double clampDelta(double delta) {
        if (!Double.isFinite(delta)) {
            return 0.0;
        }
        return Math.max(-MAX_SINGLE_STEP_DEGREES, Math.min(MAX_SINGLE_STEP_DEGREES, delta));
    }
}
