package com.katuria.taczopt.magcheck;

/**
 * Pure-Java kinematic &amp; timeline math for the 3-phase reload-spliced Tactical Magazine Check
 * animation engine.
 * <p>
 * Phases (normalized progress {@code p in [0, 1]}):
 * <ol>
 *   <li><b>Extract</b> ({@code 0.0 .. extractEnd}, typically {@code ~0.27..0.30}): splices authentic
 *       reload keyframes forward from {@code t = 0} to {@code t = peakTime} with smooth ease-out.</li>
 *   <li><b>Inspect Hold</b> ({@code extractEnd .. inspectEnd}, typically {@code ~0.30..0.68}): holds
 *       the extracted magazine near {@code peakTime} while blending in curated wrist tilt, rifle
 *       counter-cant, and subtle living breathing motion.</li>
 *   <li><b>Re-seat &amp; Slap-Home</b> ({@code inspectEnd .. 1.0}): smoothly drives the magazine back
 *       from {@code peakTime} to {@code 0} followed by a crisp tactile palm-slap / latch-lock impulse
 *       and damped rifle counter-kick settling cleanly to zero at {@code p = 1.0}.</li>
 * </ol>
 */
public final class MagCheckTimelineMath {
    public static final long DEFAULT_ABORT_FADE_MS = 90L;

    private MagCheckTimelineMath() {
    }

    /**
     * Sampled timeline evaluation at normalized progress {@code p in [0, 1]}.
     *
     * @param phase             Active phase ({@link MagCheckPhase}).
     * @param reloadSampleTime  Time in seconds to sample from the source reload animation track.
     * @param inspectBlend      Smooth bell weight {@code [0, 1]} for inspect tilt / rifle counter-cant.
     * @param breatheWave       Subtle organic breathing oscillation {@code [-1, 1]} during inspect.
     * @param slapImpulseWeight Crisp positive impulse {@code [0, 1]} peaking right at mag latch.
     * @param gunKickWeight     Damped counter-kick wave {@code [-0.35, 1.0]} on rifle during slap-home.
     * @param activeEnvelope    Overall animation blend envelope {@code [0, 1]} (zero at exact boundaries).
     */
    public record TimelineSample(
            MagCheckPhase phase,
            float reloadSampleTime,
            float inspectBlend,
            float glanceRoll,
            float breatheWave,
            float slapImpulseWeight,
            float gunKickWeight,
            float activeEnvelope
    ) {
    }

    public static float clamp01(float v) {
        if (!Float.isFinite(v)) {
            return 0.0F;
        }
        return Math.max(0.0F, Math.min(1.0F, v));
    }

    /**
     * C2-continuous quintic smootherstep ({@code 6t^5 - 15t^4 + 10t^3}).
     */
    public static float smootherstep(float t) {
        float x = clamp01(t);
        return x * x * x * (x * (x * 6.0F - 15.0F) + 10.0F);
    }

    /**
     * Smooth ease-out curve with zero velocity at {@code t = 1}.
     */
    public static float easeOutCubic(float t) {
        float inv = 1.0F - clamp01(t);
        return 1.0F - inv * inv * inv;
    }

    /**
     * Smooth ease-in-out cubic curve.
     */
    public static float easeInOutCubic(float t) {
        float x = clamp01(t);
        return x < 0.5F ? 4.0F * x * x * x : 1.0F - (float) Math.pow(-2.0F * x + 2.0F, 3.0) * 0.5F;
    }

    /**
     * Evaluates the smooth abort fade-out multiplier over {@code fadeDurationMs} (~90ms).
     */
    public static float evaluateAbortFade(long abortElapsedMs, long fadeDurationMs) {
        if (abortElapsedMs <= 0L) {
            return 1.0F;
        }
        long dur = Math.max(1L, fadeDurationMs);
        if (abortElapsedMs >= dur) {
            return 0.0F;
        }
        float t = (float) abortElapsedMs / (float) dur;
        return 1.0F - smootherstep(t);
    }

    /**
     * Evaluates the complete 3-phase timeline at normalized progress {@code progress in [0, 1]}.
     */
    public static TimelineSample evaluate(
            float progress,
            float extractPeakTimeSec,
            float extractEnd,
            float inspectEnd
    ) {
        float p = clamp01(progress);
        float eEnd = Math.max(0.12F, Math.min(0.45F, extractEnd));
        float iEnd = Math.max(eEnd + 0.15F, Math.min(0.82F, inspectEnd));
        float peak = Math.max(0.05F, extractPeakTimeSec);

        // Smooth overall envelope so start/end never pop
        float envIn = smootherstep(p / Math.min(0.08F, eEnd * 0.35F));
        float envOut = 1.0F - smootherstep((p - 0.94F) / 0.06F);
        float envelope = clamp01(Math.min(envIn, envOut));

        if (p < eEnd) {
            float u = p / eEnd;
            // Smooth C2 unlatch breakaway: crisp acceleration out of magwell catch, silky arrival
            float eased = 0.25F * smootherstep(u) + 0.75F * easeOutCubic(u);
            float sampleTime = peak * eased;
            // Pre-tilt smoothly during the last 32% of extraction for fluid wrist turn
            float preInspect = u > 0.68F ? smootherstep((u - 0.68F) / 0.32F) * 0.38F : 0.0F;
            return new TimelineSample(
                    MagCheckPhase.EXTRACT,
                    sampleTime,
                    preInspect,
                    0.0F,
                    0.0F,
                    0.0F,
                    0.0F,
                    envelope
            );
        }

        if (p < iEnd) {
            float u = (p - eEnd) / (iEnd - eEnd);
            // Smooth ramp 0.38 -> 1.0 -> 0.38 across the inspect hold window
            float rampIn = smootherstep(Math.min(1.0F, u / 0.22F));
            float rampOut = 1.0F - smootherstep(Math.max(0.0F, (u - 0.78F) / 0.22F));
            float holdEnv = Math.min(rampIn, rampOut);
            float inspectBlend = 0.38F + 0.62F * holdEnv;
            // Beat 2 glance roll: smooth secondary wrist turn (u ~ 0.38..0.94) to inspect side witness slots
            float glanceRoll = smootherstep((u - 0.38F) / 0.24F) * (1.0F - smootherstep((u - 0.72F) / 0.22F));
            // Organic weighty breathing micro-motion during inspect hold
            float breathe = (float) Math.sin(u * Math.PI * 2.0) * holdEnv;
            return new TimelineSample(
                    MagCheckPhase.INSPECT,
                    peak,
                    inspectBlend,
                    glanceRoll,
                    breathe,
                    0.0F,
                    0.0F,
                    envelope
            );
        }

        // Phase 3: Re-seat & Slap-Home (iEnd .. 1.0)
        float u = (p - iEnd) / Math.max(1.0E-4F, 1.0F - iEnd);
        // First 68% of Phase 3 drives the mag/cover back with deliberate weighted momentum;
        // remaining 32% delivers a crisp palm-slap / cover-slam impact + critically-damped settle.
        float seatFrac = 0.68F;
        float sampleTime;
        float postInspect;
        if (u < seatFrac) {
            float su = u / seatFrac;
            // Smooth ease-in-out with slight forceful drive into the latch
            float drive = 0.55F * easeInOutCubic(su) + 0.45F * smootherstep(su);
            sampleTime = peak * (1.0F - drive);
            postInspect = su < 0.36F ? 0.38F * (1.0F - smootherstep(su / 0.36F)) : 0.0F;
        } else {
            sampleTime = 0.0F;
            postInspect = 0.0F;
        }

        // Palm-slap / cover-slam impulse peaking cleanly right at seatFrac (u ~ 0.66..0.72)
        // with 1-cycle critically-damped gun recoil settle and strictly zero boundary value at u = 1.0.
        float slapImpulse = 0.0F;
        float gunKick = 0.0F;
        if (u >= 0.58F) {
            float su = (u - 0.58F) / 0.42F; // 0..1 across slap impact + settle
            float attack = smootherstep(Math.min(1.0F, su / 0.20F));
            float tail = 1.0F - smootherstep(Math.max(0.0F, (su - 0.58F) / 0.42F));
            float decay = (float) Math.exp(-3.8 * Math.max(0.0, su - 0.16));
            slapImpulse = clamp01(attack * decay * tail);

            // Critically-damped 1-cycle recoil pulse: crisp impact + subtle weighty recovery, no jank bounce
            float critDamp = (float) (su * 5.2 * Math.exp(-4.2 * Math.max(0.0, su - 0.08)));
            float settleDip = (float) (-0.12 * Math.sin(Math.min(1.0, su) * Math.PI * 2.0) * Math.exp(-3.6 * su));
            gunKick = (attack * Math.min(1.0F, critDamp) + settleDip) * tail;
        }

        return new TimelineSample(
                MagCheckPhase.RESEAT,
                sampleTime,
                postInspect,
                0.0F,
                0.0F,
                slapImpulse,
                gunKick,
                envelope
        );
    }

    /**
     * Automatically detects the magazine extraction peak timestamp (in seconds) from sampled
     * displacement magnitudes of the active magazine bone across a reload animation.
     * <p>
     * Rejects sudden drop/hide teleports (huge single-step velocity jumps or disappearance spikes)
     * and chooses the natural point where the magazine has clearly exited the magwell before
     * being discarded or swapped.
     *
     * @param sampleTimesSec Monotonically increasing sample timestamps in seconds.
     * @param displacements  Euclidean displacement from {@code t = 0} at each sample timestamp.
     * @param totalDurSec    Total duration of the reload animation in seconds.
     * @param minClearDisp   Minimum displacement indicating the magazine has cleared the magwell.
     * @param maxNaturalDisp Maximum displacement considered natural before off-screen discard/teleport.
     * @return Best extraction peak timestamp in seconds.
     */
    public static float detectExtractionPeakTime(
            float[] sampleTimesSec,
            float[] displacements,
            float totalDurSec,
            float minClearDisp,
            float maxNaturalDisp
    ) {
        float safeDur = Math.max(0.4F, totalDurSec);
        float fallbackPeak = Math.max(0.22F, Math.min(safeDur * 0.28F, 0.85F));
        if (sampleTimesSec == null || displacements == null
                || sampleTimesSec.length < 3
                || sampleTimesSec.length != displacements.length) {
            return fallbackPeak;
        }

        float minSearchTime = Math.min(safeDur * 0.10F, 0.18F);
        float maxSearchTime = Math.min(safeDur * 0.46F, 1.35F);
        if (maxSearchTime <= minSearchTime) {
            return fallbackPeak;
        }

        int bestIdx = -1;
        float bestDisp = 0.0F;
        float prevDisp = displacements[0];
        float prevTime = sampleTimesSec[0];

        for (int i = 1; i < sampleTimesSec.length; i++) {
            float t = sampleTimesSec[i];
            float d = displacements[i];
            float dt = Math.max(1.0E-4F, t - prevTime);
            float stepJump = Math.abs(d - prevDisp);
            float speed = stepJump / dt;

            if (t > maxSearchTime) {
                break;
            }

            // Detect sudden discard/hide teleport (e.g. mag snapped -50 units below view or huge instant jump)
            boolean teleportSpike = d > maxNaturalDisp || stepJump > maxNaturalDisp * 0.65F || speed > maxNaturalDisp * 14.0F;
            if (teleportSpike) {
                if (bestIdx >= 0) {
                    // Stop right before the discard teleport!
                    break;
                }
                prevDisp = d;
                prevTime = t;
                continue;
            }

            if (t >= minSearchTime) {
                if (d > bestDisp) {
                    bestDisp = d;
                    bestIdx = i;
                } else if (bestIdx >= 0 && bestDisp >= minClearDisp && d < bestDisp * 0.82F) {
                    // Already passed a clear local extraction peak and started reversing/moving back
                    break;
                }
            }

            prevDisp = d;
            prevTime = t;
        }

        if (bestIdx >= 0 && bestDisp >= minClearDisp * 0.45F) {
            return Math.max(minSearchTime, Math.min(maxSearchTime, sampleTimesSec[bestIdx]));
        }
        return fallbackPeak;
    }

    /**
     * Converts XYZ intrinsic Euler angles in degrees into a unit quaternion {@code [x, y, z, w]}.
     */
    public static float[] eulerDegToQuat(float pitchDeg, float yawDeg, float rollDeg) {
        double rx = Math.toRadians(pitchDeg) * 0.5;
        double ry = Math.toRadians(yawDeg) * 0.5;
        double rz = Math.toRadians(rollDeg) * 0.5;
        double cx = Math.cos(rx);
        double sx = Math.sin(rx);
        double cy = Math.cos(ry);
        double sy = Math.sin(ry);
        double cz = Math.cos(rz);
        double sz = Math.sin(rz);

        float w = (float) (cx * cy * cz + sx * sy * sz);
        float x = (float) (sx * cy * cz - cx * sy * sz);
        float y = (float) (cx * sy * cz + sx * cy * sz);
        float z = (float) (cx * cy * sz - sx * sy * cz);
        return normalizeQuat(x, y, z, w);
    }

    /**
     * Multiplies two unit quaternions {@code a * b} ({@code [x, y, z, w]}).
     */
    public static float[] multiplyQuat(float[] a, float[] b) {
        float ax = a[0], ay = a[1], az = a[2], aw = a[3];
        float bx = b[0], by = b[1], bz = b[2], bw = b[3];
        return normalizeQuat(
                aw * bx + ax * bw + ay * bz - az * by,
                aw * by - ax * bz + ay * bw + az * bx,
                aw * bz + ax * by - ay * bx + az * bw,
                aw * bw - ax * bx - ay * by - az * bz
        );
    }

    /**
     * Shortest-arc spherical linear interpolation between two quaternions {@code [x, y, z, w]}.
     */
    public static float[] slerpQuat(float[] a, float[] b, float t) {
        float u = clamp01(t);
        float ax = a[0], ay = a[1], az = a[2], aw = a[3];
        float bx = b[0], by = b[1], bz = b[2], bw = b[3];
        float dot = ax * bx + ay * by + az * bz + aw * bw;
        if (dot < 0.0F) {
            dot = -dot;
            bx = -bx;
            by = -by;
            bz = -bz;
            bw = -bw;
        }
        if (dot > 0.9995F) {
            return normalizeQuat(
                    ax + (bx - ax) * u,
                    ay + (by - ay) * u,
                    az + (bz - az) * u,
                    aw + (bw - aw) * u
            );
        }
        double theta0 = Math.acos(Math.max(-1.0, Math.min(1.0, dot)));
        double theta = theta0 * u;
        double sinTheta = Math.sin(theta);
        double sinTheta0 = Math.sin(theta0);
        float s0 = (float) (Math.cos(theta) - dot * sinTheta / sinTheta0);
        float s1 = (float) (sinTheta / sinTheta0);
        return normalizeQuat(
                s0 * ax + s1 * bx,
                s0 * ay + s1 * by,
                s0 * az + s1 * bz,
                s0 * aw + s1 * bw
        );
    }

    public static float[] normalizeQuat(float x, float y, float z, float w) {
        float lenSq = x * x + y * y + z * z + w * w;
        if (!Float.isFinite(lenSq) || lenSq < 1.0E-10F) {
            return new float[]{0.0F, 0.0F, 0.0F, 1.0F};
        }
        float inv = 1.0F / (float) Math.sqrt(lenSq);
        return new float[]{x * inv, y * inv, z * inv, w * inv};
    }

    public static float[] lerpVec3(float[] a, float[] b, float t) {
        float u = clamp01(t);
        return new float[]{
                a[0] + (b[0] - a[0]) * u,
                a[1] + (b[1] - a[1]) * u,
                a[2] + (b[2] - a[2]) * u
        };
    }
}
