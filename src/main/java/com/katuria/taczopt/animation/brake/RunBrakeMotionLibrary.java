package com.katuria.taczopt.animation.brake;

import com.katuria.taczopt.animation.legs.LegMotion;
import com.katuria.taczopt.animation.legs.LegMotionLibrary;

/**
 * Calibrated 7-keyframe Catmull-Rom one-shot deceleration brake curves ({@code LEFT} and {@code RIGHT}
 * lead-foot plant) plus subtle athletic sprint-lean root curves.
 * <p>
 * Biomechanically refined from Tacz-Animation-Additions' {@code gun_run_animations.json}:
 * <ul>
 *   <li>Lead foot plants decisively forward to absorb momentum while trailing foot widens &amp; settles
 *       smoothly into KTEO's exact {@link LegMotion#GUN_IDLE} combat stance at {@code progress = 1.0}.</li>
 *   <li>Root deceleration pitch and hip dip stay strictly bounded ({@code <= 12°}, {@code <= 0.65 px})
 *       so 3rd-person silhouettes look grounded, crisp, and never jitter or detach firearms.</li>
 *   <li>Zero per-frame heap allocations.</li>
 * </ul>
 */
public final class RunBrakeMotionLibrary {
    public static final int FRAME_COUNT = 7;

    /**
     * Left-foot-forward deceleration brake (planted left foot braces forward, right foot steps into gun-idle).
     */
    private static final BrakeFrame[] BRAKE_LEFT_FRAMES = {
            bf(0.15, -0.15, -1.80, -18.0, -2.0, -2.0, -0.10, -0.35, 2.20, 26.0, 1.0, 2.0, 0.0, -0.12, 0.0, -7.5, 0.0, -1.0),
            bf(0.40, -0.45, -3.20, -30.0, -5.0, -5.0, -0.35, -0.55, 0.80, -6.0, 3.0, 4.0, 0.0, -0.38, 0.0, -10.5, 0.0, -2.2),
            bf(0.52, -0.65, -3.60, -26.0, -4.0, -6.0, -0.48, -0.70, -0.60, -18.0, 3.0, 5.0, 0.0, -0.52, 0.0, -9.0, 0.0, -2.5),
            bf(0.45, -0.40, -3.50, -19.0, -2.0, -4.0, -0.45, -0.40, 0.40, -2.0, 1.0, 4.0, 0.0, -0.30, 0.0, -5.5, 0.0, -1.4),
            bf(0.36, -0.16, -3.30, -12.0, -1.0, -3.0, -0.42, -0.12, 1.10, 6.0, 0.0, 3.0, 0.0, -0.10, 0.0, -2.5, 0.0, -0.4),
            bf(0.31, -0.04, -3.05, -6.0, 0.0, -2.0, -0.40, -0.03, 1.50, 9.5, 0.0, 2.0, 0.0, -0.02, 0.0, -0.5, 0.0, 0.0),
            bf(0.30, 0.00, -3.00, -5.0, 0.0, -2.0, -0.40, 0.00, 1.60, 10.0, 0.0, 2.0, 0.0, 0.00, 0.0, 0.0, 0.0, 0.0)
    };

    /**
     * Right-foot-forward deceleration brake (planted right foot braces forward, transitions cleanly to gun-idle).
     */
    private static final BrakeFrame[] BRAKE_RIGHT_FRAMES = {
            bf(0.10, -0.35, 2.10, 24.0, -1.0, -2.0, -0.15, -0.15, -1.90, -20.0, 2.0, 2.0, 0.0, -0.12, 0.0, -7.5, 0.0, 1.0),
            bf(0.20, -0.45, -0.80, -10.0, -2.0, -3.5, -0.40, -0.45, -3.20, -30.0, 4.0, 4.5, 0.0, -0.36, 0.0, -10.0, 0.0, 2.0),
            bf(0.32, -0.55, -2.40, -22.0, -2.0, -4.0, -0.50, -0.60, -2.70, -25.0, 3.0, 5.0, 0.0, -0.48, 0.0, -8.5, 0.0, 2.2),
            bf(0.34, -0.35, -2.90, -16.0, -1.0, -3.0, -0.45, -0.35, -0.60, -10.0, 1.5, 3.5, 0.0, -0.26, 0.0, -5.0, 0.0, 1.2),
            bf(0.32, -0.14, -2.95, -10.0, 0.0, -2.5, -0.42, -0.12, 0.80, 3.0, 0.5, 2.5, 0.0, -0.09, 0.0, -2.2, 0.0, 0.4),
            bf(0.30, -0.04, -2.98, -6.0, 0.0, -2.0, -0.40, -0.03, 1.45, 9.0, 0.0, 2.0, 0.0, -0.02, 0.0, -0.5, 0.0, 0.0),
            bf(0.30, 0.00, -3.00, -5.0, 0.0, -2.0, -0.40, 0.00, 1.60, 10.0, 0.0, 2.0, 0.0, 0.00, 0.0, 0.0, 0.0, 0.0)
    };

    private RunBrakeMotionLibrary() {
    }

    /**
     * Samples the one-shot brake animation at normalized {@code progress} in {@code [0, 1]} using
     * clamped-endpoint Catmull-Rom interpolation into {@code out} with zero heap allocations.
     */
    public static void sampleBrakeInto(RunBrakeKinematics.BrakeFoot foot, double progress, RunBrakePose out) {
        if (foot == null || foot == RunBrakeKinematics.BrakeFoot.NONE) {
            LegMotionLibrary.sampleInto(LegMotion.GUN_IDLE, 0.0, out.legs);
            out.setRootZero();
            return;
        }
        BrakeFrame[] frames = foot == RunBrakeKinematics.BrakeFoot.LEFT ? BRAKE_LEFT_FRAMES : BRAKE_RIGHT_FRAMES;
        double clamped = Math.max(0.0, Math.min(1.0, progress));
        double scaled = clamped * (FRAME_COUNT - 1);
        int index = Math.min(FRAME_COUNT - 2, (int) Math.floor(scaled));
        double t = scaled - index;

        BrakeFrame f0 = frames[Math.max(0, index - 1)];
        BrakeFrame f1 = frames[index];
        BrakeFrame f2 = frames[Math.min(FRAME_COUNT - 1, index + 1)];
        BrakeFrame f3 = frames[Math.min(FRAME_COUNT - 1, index + 2)];

        out.legs.set(
                catmullRom(f0.lx, f1.lx, f2.lx, f3.lx, t),
                catmullRom(f0.ly, f1.ly, f2.ly, f3.ly, t),
                catmullRom(f0.lz, f1.lz, f2.lz, f3.lz, t),
                catmullRom(f0.lRotX, f1.lRotX, f2.lRotX, f3.lRotX, t),
                catmullRom(f0.lRotY, f1.lRotY, f2.lRotY, f3.lRotY, t),
                catmullRom(f0.lRotZ, f1.lRotZ, f2.lRotZ, f3.lRotZ, t),
                catmullRom(f0.rx, f1.rx, f2.rx, f3.rx, t),
                catmullRom(f0.ry, f1.ry, f2.ry, f3.ry, t),
                catmullRom(f0.rz, f1.rz, f2.rz, f3.rz, t),
                catmullRom(f0.rRotX, f1.rRotX, f2.rRotX, f3.rRotX, t),
                catmullRom(f0.rRotY, f1.rRotY, f2.rRotY, f3.rRotY, t),
                catmullRom(f0.rRotZ, f1.rRotZ, f2.rRotZ, f3.rRotZ, t)
        );
        out.setRoot(
                catmullRom(f0.rootX, f1.rootX, f2.rootX, f3.rootX, t),
                catmullRom(f0.rootY, f1.rootY, f2.rootY, f3.rootY, t),
                catmullRom(f0.rootZ, f1.rootZ, f2.rootZ, f3.rootZ, t),
                catmullRom(f0.rootRotX, f1.rootRotX, f2.rootRotX, f3.rootRotX, t),
                catmullRom(f0.rootRotY, f1.rootRotY, f2.rootRotY, f3.rootRotY, t),
                catmullRom(f0.rootRotZ, f1.rootRotZ, f2.rootRotZ, f3.rootRotZ, t)
        );
    }

    /**
     * Computes subtle, grounded tactical forward lean and cornering bank during sprinting.
     * Kept gentle so the player feels agile and athletic without ever tilting excessively.
     */
    public static void sampleSprintRootInto(
            double sprintPhase,
            double smoothedYawRateDegPerTick,
            double relativeAngleDeg,
            RunBrakePose out
    ) {
        double twoPi = Math.PI * 2.0;
        double stride = Math.sin(sprintPhase * twoPi);
        double stridePulse = stride * stride;
        double rootY = -0.22 + 0.28 * stridePulse;
        double rootRotX = -5.0 - 0.9 * stridePulse;

        // Subtle diagonal bank + yaw-rate cornering lean
        double diagSin = Math.sin(Math.toRadians(relativeAngleDeg));
        double diagBank = -diagSin * 3.0;
        double yawBank = -clamp(smoothedYawRateDegPerTick * 0.45, -5.5, 5.5);
        double rootRotZ = clamp(diagBank + yawBank + 0.65 * stride, -7.0, 7.0);
        double rootRotY = clamp(smoothedYawRateDegPerTick * 0.10 - 0.85 * stride, -2.0, 2.0);

        out.setRoot(0.0, rootY, 0.0, rootRotX, rootRotY, rootRotZ);
    }

    private static double catmullRom(double p0, double p1, double p2, double p3, double t) {
        double t2 = t * t;
        double t3 = t2 * t;
        return 0.5 * (
                (2.0 * p1)
                        + (-p0 + p2) * t
                        + (2.0 * p0 - 5.0 * p1 + 4.0 * p2 - p3) * t2
                        + (-p0 + 3.0 * p1 - 3.0 * p2 + p3) * t3
        );
    }

    private static double clamp(double value, double min, double max) {
        if (!Double.isFinite(value)) {
            return 0.0;
        }
        return Math.max(min, Math.min(max, value));
    }

    private static BrakeFrame bf(
            double lx, double ly, double lz, double lRotX, double lRotY, double lRotZ,
            double rx, double ry, double rz, double rRotX, double rRotY, double rRotZ,
            double rootX, double rootY, double rootZ, double rootRotX, double rootRotY, double rootRotZ
    ) {
        return new BrakeFrame(
                lx, ly, lz, lRotX, lRotY, lRotZ,
                rx, ry, rz, rRotX, rRotY, rRotZ,
                rootX, rootY, rootZ, rootRotX, rootRotY, rootRotZ
        );
    }

    private static final class BrakeFrame {
        final double lx, ly, lz, lRotX, lRotY, lRotZ;
        final double rx, ry, rz, rRotX, rRotY, rRotZ;
        final double rootX, rootY, rootZ, rootRotX, rootRotY, rootRotZ;

        BrakeFrame(
                double lx, double ly, double lz, double lRotX, double lRotY, double lRotZ,
                double rx, double ry, double rz, double rRotX, double rRotY, double rRotZ,
                double rootX, double rootY, double rootZ, double rootRotX, double rootRotY, double rootRotZ
        ) {
            this.lx = lx;
            this.ly = ly;
            this.lz = lz;
            this.lRotX = lRotX;
            this.lRotY = lRotY;
            this.lRotZ = lRotZ;
            this.rx = rx;
            this.ry = ry;
            this.rz = rz;
            this.rRotX = rRotX;
            this.rRotY = rRotY;
            this.rRotZ = rRotZ;
            this.rootX = rootX;
            this.rootY = rootY;
            this.rootZ = rootZ;
            this.rootRotX = rootRotX;
            this.rootRotY = rootRotY;
            this.rootRotZ = rootRotZ;
        }
    }
}
