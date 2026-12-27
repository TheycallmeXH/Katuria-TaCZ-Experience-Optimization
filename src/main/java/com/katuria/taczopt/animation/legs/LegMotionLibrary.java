package com.katuria.taczopt.animation.legs;

/**
 * Calibrated Catmull-Rom motion library for 8-way tactical leg locomotion:
 * <ul>
 *   <li>4-keyframe cyclic walking clips across all 8 directions plus {@link LegMotion#GUN_IDLE} stance.</li>
 *   <li>6-keyframe biomechanically refined tactical sprint clips ({@code Forward}, {@code Forward-Left},
 *       {@code Forward-Right}) with symmetric push-off/knee-drive arcs, grounded hip height (never clipping
 *       thighs into the torso), and continuous blending into all 8 directions.</li>
 * </ul>
 * Designed for zero per-frame heap allocations.
 */
public final class LegMotionLibrary {
    public static final int UNIQUE_FRAME_COUNT = 4;
    public static final int SPRINT_FRAME_COUNT = 6;

    private static final double MIN_DURATION = 0.2;

    public static final double CROUCH_IDLE_CYCLE_SECONDS = 3.6;

    private static final MotionClip GUN_IDLE = clip(1.0,
            kf(0.3, 0.0, -3.0, -5.0, 0.0, -2.0, -0.4, 0.0, 1.6, 10.0, 0.0, 2.0),
            kf(0.3, 0.0, -3.0, -5.0, 0.0, -2.0, -0.4, 0.0, 1.6, 10.0, 0.0, 2.0),
            kf(0.3, 0.0, -3.0, -5.0, 0.0, -2.0, -0.4, 0.0, 1.6, 10.0, 0.0, 2.0),
            kf(0.3, 0.0, -3.0, -5.0, 0.0, -2.0, -0.4, 0.0, 1.6, 10.0, 0.0, 2.0)
    );

    /**
     * Tactical crouched combat stance with subtle breathing weight shift.
     * Both feet stay grounded at y ≈ 23.95 px relative to vanilla's crouch hip pivot (y = 12.2, z = 4.0):
     * lead left foot planted forward under the weapon, rear right brace foot angled back with outward toe splay.
     */
    private static final MotionClip CROUCH_IDLE = clip(CROUCH_IDLE_CYCLE_SECONDS,
            kf(0.48, 0.40, -2.65, -19.0, -9.0, -4.2, -0.56, 0.85, 0.55, 25.0, 14.0, 4.2),
            kf(0.52, 0.55, -2.75, -21.0, -9.5, -4.6, -0.60, 1.00, 0.60, 27.0, 14.5, 4.6),
            kf(0.48, 0.40, -2.65, -19.0, -9.0, -4.2, -0.56, 0.85, 0.55, 25.0, 14.0, 4.2),
            kf(0.44, 0.30, -2.55, -17.5, -8.5, -3.9, -0.52, 0.72, 0.50, 23.2, 13.5, 3.9)
    );

    private static final MotionClip WALK_FORWARD = clip(1.0,
            kf(0.2, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0),
            kf(0.55, -1.15, -3.0, -24.0, -5.0, 0.0, -0.25, 0.1, 3.0, 27.0, 0.0, 0.0),
            kf(0.3, 0.0, 0.0, 0.0, 0.0, 0.0, -0.2, 0.0, 0.0, 0.0, 0.0, 0.0),
            kf(0.25, 0.1, 3.0, 22.0, 0.0, 0.0, -0.25, -1.75, -3.0, -24.0, 0.0, 1.0)
    );

    private static final MotionClip WALK_FORWARD_RIGHT = clip(1.03,
            kf(0.0, 0.0, 0.0, 0.0, 35.0, 0.0, 0.0, 0.0, 0.0, 0.0, 35.0, 0.0),
            kf(-1.45, -0.25, -3.0, -12.0, 36.0, 2.5, 0.35, -0.1, 3.0, 19.5, 37.5, 6.0),
            kf(-0.125, 0.0, 0.0, 0.0, 35.0, 1.5, -0.175, 0.0, 0.0, 0.0, 35.0, 2.0),
            kf(1.715, -0.06, 3.0, 24.5, 33.0, -4.0, -3.0, -0.35, 0.215, -22.0, 34.0, -2.0)
    );

    private static final MotionClip WALK_RIGHT = clip(1.06,
            kf(0.0, 0.0, -0.3, 0.0, 10.0, 0.0, 0.0, 0.0, 0.3, 0.0, 60.0, 0.0),
            kf(2.55, 0.05, -0.82, 10.0, 10.0, -21.0, -2.95, -0.3, 0.25, -8.0, 60.0, 12.0),
            kf(-0.25, 0.0, -0.3, 5.0, 10.0, -2.0, -0.35, 0.0, 0.3, 0.0, 60.0, 4.0),
            kf(-3.0, -0.62, -1.92, -18.0, 10.0, 12.0, 3.0, 0.05, 0.78, 15.0, 60.0, -4.0)
    );

    private static final MotionClip WALK_BACKWARD_RIGHT = clip(0.93,
            kf(0.0, 0.0, 0.0, 0.0, -35.0, 0.0, 0.0, 0.0, 0.0, 0.0, -35.0, 0.0),
            kf(-0.2, -0.065, 2.515, 26.0, -33.0, 2.5, -0.365, -0.12, -3.0, -12.5, -33.0, 6.0),
            kf(-0.125, 0.0, 0.0, 0.0, -35.0, 1.5, -0.175, 0.0, 0.0, 0.0, -35.0, 2.0),
            kf(0.98, -0.38, -2.8, -17.5, -36.5, -4.0, -0.275, -0.065, 2.915, 31.0, -37.0, -2.0)
    );

    private static final MotionClip WALK_BACKWARD = clip(0.95,
            kf(0.2, 0.0, 0.0, 0.0, 0.0, 0.0, -0.2, 0.0, 0.0, 0.0, 0.0, 0.0),
            kf(0.05, -1.28, 3.0, 32.0, 2.0, 0.0, -0.08, 0.06, -3.0, -22.0, -1.0, 0.0),
            kf(0.2, 0.0, 0.0, 0.0, 0.0, 0.0, -0.2, 0.0, 0.0, 0.0, 0.0, 0.0),
            kf(-0.02, 0.06, -3.0, -27.0, 1.0, 0.0, -0.15, -1.18, 3.0, 22.0, -2.0, 0.0)
    );

    private static final MotionClip WALK_BACKWARD_LEFT = clip(1.03,
            kf(0.0, 0.0, 0.0, 0.0, 35.0, 0.0, 0.0, 0.0, 0.0, 0.0, 40.0, 0.0),
            kf(1.15, -0.24, 2.8, 17.0, 38.5, -6.0, -1.715, 0.055, -2.45, -8.5, 38.5, -2.5),
            kf(0.175, 0.0, 0.0, 0.0, 40.0, -2.0, 0.125, 0.0, 0.0, 0.0, 35.0, -1.5),
            kf(0.09, -0.145, -3.0, -13.5, 36.5, 2.0, 0.335, -0.2, 2.965, 32.0, 36.0, 4.0)
    );

    private static final MotionClip WALK_LEFT = clip(1.06,
            kf(0.0, 0.0, 0.2, 0.0, -60.0, 0.0, 0.0, 0.0, -0.2, 0.0, -14.0, 0.0),
            kf(1.95, -0.4, 0.15, -8.0, -60.0, -12.0, -1.65, 0.05, -0.22, 15.0, -14.0, 15.0),
            kf(0.35, 0.0, 0.3, 0.0, -60.0, -4.0, 0.25, 0.0, -0.3, 0.0, -10.0, -3.0),
            kf(-3.0, 0.05, 1.38, 15.0, -60.0, 4.0, 3.0, -0.22, -0.72, -8.0, -14.0, -11.0)
    );

    private static final MotionClip WALK_FORWARD_LEFT = clip(0.83,
            kf(0.0, 0.0, 0.0, 0.0, -30.0, 0.0, 0.0, 0.0, 0.0, 0.0, -30.0, 0.0),
            kf(3.0, -0.625, -2.6, -21.0, -27.5, -1.0, 0.2, 0.075, 3.0, 28.5, -26.0, -2.5),
            kf(0.175, 0.0, 0.0, 0.0, -30.0, -2.0, 0.125, 0.0, 0.0, 0.0, -30.0, -1.5),
            kf(-0.375, 0.075, 2.94, 23.5, -24.0, -3.0, 0.385, -0.285, -3.0, -21.0, -23.0, -1.0)
    );

    /**
     * Biomechanically refined 6-frame cyclic tactical sprint clips:
     * <ul>
     *   <li>Symmetrical left/right stride arc (push-off +46°, knee drive -38°) avoids both stiff walk-scaling
     *       and exaggerated 80-90° helicopter kicks.</li>
     *   <li>Grounded hip lift ({@code y >= -1.35 px}) prevents thighs from retracting into the torso.</li>
     *   <li>Phase-aligned with {@link #WALK_FORWARD} (passing at phase 0.0 &amp; 0.5, peak drive at ~0.25 &amp; ~0.75)
     *       so walk &lt;-&gt; sprint cross-fading never creates counter-phase leg scissors.</li>
     * </ul>
     */
    private static final MotionClip SPRINT_FORWARD = clip6(0.68,
            // 0/6: Passing (left swinging forward, right grounding)
            kf(0.10, -0.35, -0.20, -4.0, 0.0, -0.8, -0.10, 0.00, 0.20, 4.0, 0.0, 0.8),
            // 1/6: Peak drive — left leg drives forward with knee lift, right leg pushes back
            kf(0.15, -1.35, -2.60, -38.0, -1.5, -1.2, -0.15, -0.20, 2.40, 46.0, 0.5, 1.2),
            // 2/6: Mid-flight recovery — left extending to strike, right recovering
            kf(0.12, -0.45, -2.10, -20.0, -0.5, -0.8, -0.12, -0.55, 1.35, 22.0, 0.0, 0.8),
            // 3/6: Passing (exact mirror)
            kf(0.10, 0.00, 0.20, 4.0, 0.0, -0.8, -0.10, -0.35, -0.20, -4.0, 0.0, 0.8),
            // 4/6: Peak drive — right leg drives forward, left leg pushes back
            kf(0.15, -0.20, 2.40, 46.0, -0.5, -1.2, -0.15, -1.35, -2.60, -38.0, 1.5, 1.2),
            // 5/6: Mid-flight recovery — right extending to strike, left recovering
            kf(0.12, -0.55, 1.35, 22.0, 0.0, -0.8, -0.12, -0.45, -2.10, -20.0, 0.5, 0.8)
    );

    private static final MotionClip SPRINT_FORWARD_RIGHT = clip6(0.70,
            kf(0.22, -0.35, -0.20, -4.0, 24.0, 2.2, -0.22, 0.00, 0.20, 4.0, 24.0, 2.2),
            kf(0.28, -1.30, -2.45, -36.0, 25.5, 2.8, -0.28, -0.20, 2.35, 45.0, 23.0, 2.5),
            kf(0.24, -0.45, -1.95, -19.0, 24.5, 2.4, -0.24, -0.50, 1.30, 21.0, 24.0, 2.2),
            kf(0.22, 0.00, 0.20, 4.0, 24.0, 2.2, -0.22, -0.35, -0.20, -4.0, 24.0, 2.2),
            kf(0.28, -0.20, 2.35, 45.0, 23.0, 2.5, -0.28, -1.30, -2.45, -36.0, 25.5, 2.8),
            kf(0.24, -0.50, 1.30, 21.0, 24.0, 2.2, -0.24, -0.45, -1.95, -19.0, 24.5, 2.4)
    );

    private static final MotionClip SPRINT_FORWARD_LEFT = clip6(0.70,
            kf(-0.22, -0.35, -0.20, -4.0, -24.0, -2.2, 0.22, 0.00, 0.20, 4.0, -24.0, -2.2),
            kf(-0.28, -1.30, -2.45, -36.0, -25.5, -2.8, 0.28, -0.20, 2.35, 45.0, -23.0, -2.5),
            kf(-0.24, -0.45, -1.95, -19.0, -24.5, -2.4, 0.24, -0.50, 1.30, 21.0, -24.0, -2.2),
            kf(-0.22, 0.00, 0.20, 4.0, -24.0, -2.2, 0.22, -0.35, -0.20, -4.0, -24.0, -2.2),
            kf(-0.28, -0.20, 2.35, 45.0, -23.0, -2.5, 0.28, -1.30, -2.45, -36.0, -25.5, -2.8),
            kf(-0.24, -0.50, 1.30, 21.0, -24.0, -2.2, 0.24, -0.45, -1.95, -19.0, -24.5, -2.4)
    );

    /**
     * Indexed by {@link LegMotion#sectorIndex()} (0..7 clockwise from Forward).
     */
    private static final MotionClip[] DIRECTIONAL_CLIPS = {
            WALK_FORWARD,
            WALK_FORWARD_RIGHT,
            WALK_RIGHT,
            WALK_BACKWARD_RIGHT,
            WALK_BACKWARD,
            WALK_BACKWARD_LEFT,
            WALK_LEFT,
            WALK_FORWARD_LEFT
    };

    private LegMotionLibrary() {
    }

    public static double durationFor(LegMotion motion) {
        MotionClip clip = clipFor(motion);
        return clip == null ? 0.8 : Math.max(MIN_DURATION, clip.duration);
    }

    /**
     * Computes the blended walking cycle duration for an arbitrary body-relative movement heading.
     */
    public static double durationForAngle(double relativeAngleDeg, boolean continuousDiagonalBlending) {
        if (!Double.isFinite(relativeAngleDeg)) {
            return WALK_FORWARD.duration;
        }
        if (!continuousDiagonalBlending) {
            return durationFor(LegMotion.nearest(relativeAngleDeg));
        }
        double sectorPos = LegMotion.positiveMod360(relativeAngleDeg) / 45.0;
        int idx0 = ((int) Math.floor(sectorPos)) & 7;
        int idx1 = (idx0 + 1) & 7;
        double frac = sectorPos - Math.floor(sectorPos);
        double weight = smoothstep(frac);
        double d0 = DIRECTIONAL_CLIPS[idx0].duration;
        double d1 = DIRECTIONAL_CLIPS[idx1].duration;
        return Math.max(MIN_DURATION, d0 + (d1 - d0) * weight);
    }

    /**
     * Computes the blended tactical sprint cycle duration for an arbitrary heading.
     */
    public static double sprintDurationForAngle(double relativeAngleDeg, boolean continuousDiagonalBlending) {
        if (!Double.isFinite(relativeAngleDeg)) {
            return SPRINT_FORWARD.duration;
        }
        double wrapped = LegMotion.wrapDegrees(relativeAngleDeg);
        double absAngle = Math.abs(wrapped);
        if (absAngle <= 45.0) {
            double diagWeight = continuousDiagonalBlending
                    ? smoothstep(absAngle / 45.0)
                    : (absAngle >= 22.5 ? 1.0 : 0.0);
            return SPRINT_FORWARD.duration + (SPRINT_FORWARD_RIGHT.duration - SPRINT_FORWARD.duration) * diagWeight;
        }
        double sideBlend = smoothstep(Math.min(1.0, (absAngle - 45.0) / 45.0));
        double walkDur = durationForAngle(relativeAngleDeg, continuousDiagonalBlending) * 0.78;
        return Math.max(MIN_DURATION, SPRINT_FORWARD_RIGHT.duration + (walkDur - SPRINT_FORWARD_RIGHT.duration) * sideBlend);
    }

    /**
     * Samples the tactical crouched combat idle stance with subtle breathing cycle into {@code out}.
     */
    public static void sampleCrouchIdleInto(double phase, LegPose out) {
        sampleClipInto(CROUCH_IDLE, phase, out);
    }

    /**
     * Samples a discrete {@link LegMotion} clip at cyclic phase {@code [0, 1)} using Catmull-Rom spline
     * interpolation into {@code out} with zero heap allocations.
     */
    public static void sampleInto(LegMotion motion, double phase, LegPose out) {
        MotionClip clip = clipFor(motion);
        if (clip == null) {
            out.setZero();
            return;
        }
        sampleClipInto(clip, phase, out);
    }

    /**
     * Samples the 8-way directional walking manifold at {@code relativeAngleDeg} and {@code phase}.
     */
    public static void sampleDirectionInto(
            double relativeAngleDeg,
            double phase,
            boolean continuousDiagonalBlending,
            LegPose out,
            LegPose scratchA,
            LegPose scratchB
    ) {
        if (!Double.isFinite(relativeAngleDeg)) {
            sampleClipInto(WALK_FORWARD, phase, out);
            return;
        }
        if (!continuousDiagonalBlending) {
            sampleInto(LegMotion.nearest(relativeAngleDeg), phase, out);
            return;
        }
        double sectorPos = LegMotion.positiveMod360(relativeAngleDeg) / 45.0;
        int idx0 = ((int) Math.floor(sectorPos)) & 7;
        double frac = sectorPos - Math.floor(sectorPos);
        if (frac <= 1.0E-5) {
            sampleClipInto(DIRECTIONAL_CLIPS[idx0], phase, out);
            return;
        }
        int idx1 = (idx0 + 1) & 7;
        if (frac >= 1.0 - 1.0E-5) {
            sampleClipInto(DIRECTIONAL_CLIPS[idx1], phase, out);
            return;
        }
        double weight = smoothstep(frac);
        sampleClipInto(DIRECTIONAL_CLIPS[idx0], phase, scratchA);
        sampleClipInto(DIRECTIONAL_CLIPS[idx1], phase, scratchB);
        out.setLerp(scratchA, scratchB, weight);
    }

    /**
     * Samples the tactical sprint manifold at {@code relativeAngleDeg} and {@code phase} with zero
     * allocations: uses dedicated 6-frame forward / diagonal sprint clips across {@code [-45°, +45°]}
     * and smoothly blends into amplified directional clips if the player moves at steeper lateral angles.
     */
    public static void sampleSprintDirectionInto(
            double relativeAngleDeg,
            double phase,
            boolean continuousDiagonalBlending,
            LegPose out,
            LegPose scratchA,
            LegPose scratchB
    ) {
        if (!Double.isFinite(relativeAngleDeg)) {
            sampleClipInto(SPRINT_FORWARD, phase, out);
            return;
        }
        double wrapped = LegMotion.wrapDegrees(relativeAngleDeg);
        double absAngle = Math.abs(wrapped);
        MotionClip diagClip = wrapped >= 0.0 ? SPRINT_FORWARD_RIGHT : SPRINT_FORWARD_LEFT;

        if (absAngle <= 45.0) {
            if (!continuousDiagonalBlending) {
                sampleClipInto(absAngle >= 22.5 ? diagClip : SPRINT_FORWARD, phase, out);
                return;
            }
            if (absAngle <= 1.0E-4) {
                sampleClipInto(SPRINT_FORWARD, phase, out);
                return;
            }
            if (absAngle >= 45.0 - 1.0E-4) {
                sampleClipInto(diagClip, phase, out);
                return;
            }
            double w = smoothstep(absAngle / 45.0);
            sampleClipInto(SPRINT_FORWARD, phase, scratchA);
            sampleClipInto(diagClip, phase, scratchB);
            out.setLerp(scratchA, scratchB, w);
            return;
        }

        // Beyond ±45° (e.g. knockback or omni-sprint mod): smoothly blend from diagonal sprint to directional walk*1.12
        double sideBlend = continuousDiagonalBlending
                ? smoothstep(Math.min(1.0, (absAngle - 45.0) / 45.0))
                : (absAngle >= 67.5 ? 1.0 : 0.0);
        if (sideBlend <= 1.0E-4) {
            sampleClipInto(diagClip, phase, out);
            return;
        }
        if (sideBlend >= 1.0 - 1.0E-4) {
            sampleDirectionInto(relativeAngleDeg, phase, continuousDiagonalBlending, out, scratchA, scratchB);
            out.scale(1.05, 1.12);
            return;
        }
        // Sample directional into out first (uses scratchA & scratchB), then blend with diagClip in scratchA
        sampleDirectionInto(relativeAngleDeg, phase, continuousDiagonalBlending, out, scratchA, scratchB);
        out.scale(1.05, 1.12);
        sampleClipInto(diagClip, phase, scratchA);
        out.setLerp(scratchA, out, sideBlend);
    }

    private static MotionClip clipFor(LegMotion motion) {
        if (motion == null || motion == LegMotion.NONE) {
            return null;
        }
        if (motion == LegMotion.GUN_IDLE) {
            return GUN_IDLE;
        }
        return DIRECTIONAL_CLIPS[motion.sectorIndex()];
    }

    private static void sampleClipInto(MotionClip clip, double phase, LegPose out) {
        int count = clip.frames.length;
        double wrapped = phase - Math.floor(phase);
        double scaled = wrapped * count;
        int index = ((int) Math.floor(scaled)) % count;
        if (index < 0) {
            index += count;
        }
        double t = scaled - Math.floor(scaled);

        Keyframe f0 = clip.frames[(index + count - 1) % count];
        Keyframe f1 = clip.frames[index];
        Keyframe f2 = clip.frames[(index + 1) % count];
        Keyframe f3 = clip.frames[(index + 2) % count];

        out.set(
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
    }

    static double catmullRom(double p0, double p1, double p2, double p3, double t) {
        double t2 = t * t;
        double t3 = t2 * t;
        return 0.5 * (
                (2.0 * p1)
                        + (-p0 + p2) * t
                        + (2.0 * p0 - 5.0 * p1 + 4.0 * p2 - p3) * t2
                        + (-p0 + 3.0 * p1 - 3.0 * p2 + p3) * t3
        );
    }

    static double smoothstep(double t) {
        double clamped = Math.max(0.0, Math.min(1.0, t));
        return clamped * clamped * (3.0 - 2.0 * clamped);
    }

    private static MotionClip clip(double duration, Keyframe f0, Keyframe f1, Keyframe f2, Keyframe f3) {
        return new MotionClip(duration, new Keyframe[]{f0, f1, f2, f3});
    }

    private static MotionClip clip6(
            double duration,
            Keyframe f0, Keyframe f1, Keyframe f2,
            Keyframe f3, Keyframe f4, Keyframe f5
    ) {
        return new MotionClip(duration, new Keyframe[]{f0, f1, f2, f3, f4, f5});
    }

    private static Keyframe kf(
            double lx, double ly, double lz, double lRotX, double lRotY, double lRotZ,
            double rx, double ry, double rz, double rRotX, double rRotY, double rRotZ
    ) {
        return new Keyframe(lx, ly, lz, lRotX, lRotY, lRotZ, rx, ry, rz, rRotX, rRotY, rRotZ);
    }

    private static final class MotionClip {
        final double duration;
        final Keyframe[] frames;

        MotionClip(double duration, Keyframe[] frames) {
            this.duration = duration;
            this.frames = frames;
        }
    }

    private static final class Keyframe {
        final double lx, ly, lz, lRotX, lRotY, lRotZ;
        final double rx, ry, rz, rRotX, rRotY, rRotZ;

        Keyframe(
                double lx, double ly, double lz, double lRotX, double lRotY, double lRotZ,
                double rx, double ry, double rz, double rRotX, double rRotY, double rRotZ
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
        }
    }
}
