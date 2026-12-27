package org.mods.gd656peek;

/**
 * Frame-rate-independent C2-continuous double-damped dynamics engine ("Cinema Silky" feel).
 * Uses a two-stage cascaded critically-damped filter for zero-overshoot, butter-smooth lean-in,
 * instant zero-hesitation return-to-center, and kink-free Q<->E transitions.
 */
public final class PeekDynamics {
    private static final float MAX_DT_SECONDS = 0.1F;
    private static final float SNAP_EPSILON = 1.0E-4F;
    private static final float VELOCITY_SNAP_EPSILON = 1.0E-3F;
    private static final float MIN_EFFECTIVE_DURATION = 0.005F;
    private static final float SEGMENT_RESTART_DELTA = 0.08F;

    private PeekDynamics() {
    }

    public static final class Params {
        public final float inDurationSeconds;
        public final float outDurationSeconds;
        public final float switchDurationMultiplier;
        public final float minDurationSeconds;
        public final float velocityCarryOver;
        public final float curveExponent;
        private final float weightScale;

        public Params(
            float inDurationSeconds,
            float outDurationSeconds,
            float switchDurationMultiplier,
            float minDurationSeconds,
            float velocityCarryOver,
            float curveExponent
        ) {
            this(inDurationSeconds, outDurationSeconds, switchDurationMultiplier, minDurationSeconds,
                velocityCarryOver, curveExponent, 1.0F);
        }

        public Params(float inDurationSeconds, float outDurationSeconds, float switchDurationMultiplier,
                      float minDurationSeconds, float velocityCarryOver, float curveExponent, float weightScale) {
            this.weightScale = weightScale;
            this.inDurationSeconds = Math.max(0.0F, inDurationSeconds);
            this.outDurationSeconds = Math.max(0.0F, outDurationSeconds);
            this.switchDurationMultiplier = clamp(switchDurationMultiplier, 0.2F, 3.0F);
            this.minDurationSeconds = Math.max(0.0F, minDurationSeconds);
            this.velocityCarryOver = clamp(velocityCarryOver, 0.0F, 1.0F);
            this.curveExponent = clamp(curveExponent, 0.50F, 2.00F);
        }

        public static Params defaults() {
            return new Params(0.28F, 0.24F, 0.95F, 0.0F, 0.95F, 0.80F);
        }
    }

    public static final class Channel {
        private float value;
        private float velocity;
        // Inner cascaded stage for C2-continuous double-damped smoothing
        private float innerValue;
        private float innerVelocity;

        private float lastTarget;
        private float segmentDuration;
        private boolean initialized;

        public float value() {
            return this.value;
        }

        public float velocity() {
            return this.velocity;
        }

        public boolean isSettledAt(float target) {
            return this.value == target && this.innerValue == target
                && this.velocity == 0.0F && this.innerVelocity == 0.0F;
        }

        public void reset() {
            this.value = 0.0F;
            this.velocity = 0.0F;
            this.innerValue = 0.0F;
            this.innerVelocity = 0.0F;
            this.lastTarget = 0.0F;
            this.segmentDuration = 0.0F;
            this.initialized = false;
        }

        public void snapTo(float target) {
            float clean = sanitize(target);
            this.value = clean;
            this.velocity = 0.0F;
            this.innerValue = clean;
            this.innerVelocity = 0.0F;
            this.lastTarget = clean;
            this.segmentDuration = 0.0F;
            this.initialized = true;
        }

        public float step(float rawTarget, float rawDtSeconds, Params params) {
            float target = sanitize(rawTarget);
            float dt = clamp(sanitize(rawDtSeconds), 0.0F, MAX_DT_SECONDS);
            if (!this.initialized) {
                this.lastTarget = target;
                this.innerValue = this.value;
                this.innerVelocity = 0.0F;
                this.initialized = true;
            }
            if (dt <= 1.0E-6F) {
                return this.value;
            }

            float targetDelta = Math.abs(target - this.lastTarget);
            boolean targetChanged = targetDelta > SNAP_EPSILON;
            boolean oppositeTargetFlip = targetChanged
                && Math.abs(this.lastTarget) > SNAP_EPSILON
                && Math.abs(target) > SNAP_EPSILON
                && Math.signum(this.lastTarget) != Math.signum(target);
            boolean returnedToZero = targetChanged
                && Math.abs(target) <= SNAP_EPSILON
                && Math.abs(this.lastTarget) > SNAP_EPSILON;
            boolean majorTargetChange = oppositeTargetFlip
                || returnedToZero
                || targetDelta > SEGMENT_RESTART_DELTA;

            if (majorTargetChange || this.segmentDuration <= 0.0F) {
                float computedDuration = resolveEffectiveDuration(this.value, target, params);
                if (computedDuration <= MIN_EFFECTIVE_DURATION) {
                    snapTo(target);
                    return this.value;
                }
                boolean opposingVelocity = Math.abs(target - this.value) > SNAP_EPSILON
                    && Math.abs(this.velocity) > VELOCITY_SNAP_EPSILON
                    && Math.signum(this.velocity) != Math.signum(target - this.value);

                if (returnedToZero) {
                    // Instant zero-hesitation rebound: never let outward momentum push away from center after key release
                    if (opposingVelocity) {
                        this.velocity = 0.0F;
                        this.innerVelocity = 0.0F;
                        this.innerValue = this.value;
                    } else if (Math.signum(this.innerValue) == Math.signum(this.value)
                        && Math.abs(this.innerValue) > Math.abs(this.value)) {
                        this.innerValue = this.value;
                        this.innerVelocity = this.velocity;
                    }
                } else if (oppositeTargetFlip) {
                    // Rapid Q<->E reversal: retain configured carry-over and align lagged inner stage
                    this.velocity *= params.velocityCarryOver;
                    this.innerVelocity *= params.velocityCarryOver;
                    if (Math.signum(this.innerValue - this.value) != Math.signum(target - this.value)) {
                        this.innerValue = this.value;
                    }
                } else if (opposingVelocity) {
                    this.velocity = 0.0F;
                    this.innerVelocity = 0.0F;
                    this.innerValue = this.value;
                }

                this.segmentDuration = computedDuration;
                this.lastTarget = target;
            } else if (targetChanged) {
                this.lastTarget = target;
            }

            boolean returningSegment = isReturningToCenter(this.value, target);
            // Scale the live segment so switching weapons never restarts the spring or shortens the server floor.
            float effectiveDuration = returningSegment
                ? this.segmentDuration
                : Math.max(this.segmentDuration, params.minDurationSeconds);
            if (!returningSegment && target != 0.0F) {
                effectiveDuration = Math.max(effectiveDuration * params.weightScale, params.minDurationSeconds);
            }
            if (effectiveDuration <= MIN_EFFECTIVE_DURATION) {
                snapTo(target);
                return this.value;
            }

            if (isSettledAt(target)) {
                return this.value;
            }
            stepDoubleDamped(target, dt, effectiveDuration, params.curveExponent);

            this.value = sanitize(this.value);
            this.velocity = sanitize(this.velocity);
            return this.value;
        }

        /**
         * Two-stage cascaded critically-damped spring: mathematically C2-continuous
         * (both velocity and acceleration are continuous with zero overshoot).
         */
        private void stepDoubleDamped(float target, float dt, float duration, float exponent) {
            float shapedDuration = duration / (float) Math.pow(exponent, 0.35);
            float stageSmoothTime = Math.max(0.01F, shapedDuration * 0.28F);
            float omega = 2.0F / stageSmoothTime;
            float x = omega * dt;
            float exp = 1.0F / (1.0F + x + 0.48F * x * x + 0.235F * x * x * x);

            // Stage 1: inner filter tracks target
            float change1 = this.innerValue - target;
            float temp1 = (this.innerVelocity + omega * change1) * dt;
            this.innerVelocity = (this.innerVelocity - omega * temp1) * exp;
            this.innerValue = target + (change1 + temp1) * exp;

            // Stage 2: outer output tracks inner filter
            float change2 = this.value - this.innerValue;
            float temp2 = (this.velocity + omega * change2) * dt;
            this.velocity = (this.velocity - omega * temp2) * exp;
            float next = this.innerValue + (change2 + temp2) * exp;

            if (Math.abs(next - target) < SNAP_EPSILON
                && Math.abs(this.innerValue - target) < SNAP_EPSILON
                && Math.abs(this.velocity) < VELOCITY_SNAP_EPSILON) {
                this.value = target;
                this.velocity = 0.0F;
                this.innerValue = target;
                this.innerVelocity = 0.0F;
            } else {
                this.value = next;
            }
        }
    }

    public static float resolveEffectiveDuration(float current, float target, Params params) {
        boolean crossSwitch = isCrossSwitch(current, target);
        boolean isReturning = isReturningToCenter(current, target);

        if (isReturning) {
            // Returning to cover/center must never be artificially delayed by server anti-instant-peek minDurationSeconds
            return params.outDurationSeconds;
        }
        float base = crossSwitch
            ? params.inDurationSeconds * params.switchDurationMultiplier
            : params.inDurationSeconds;
        return Math.max(base, params.minDurationSeconds);
    }

    private static boolean isReturningToCenter(float current, float target) {
        return !isCrossSwitch(current, target)
            && Math.abs(target) < Math.abs(current) - SNAP_EPSILON
            && (Math.abs(target) <= SNAP_EPSILON || Math.signum(current) == Math.signum(target));
    }

    private static boolean isCrossSwitch(float current, float target) {
        return Math.abs(current) > 1.0E-3F
            && Math.abs(target) > 1.0E-3F
            && Math.signum(current) != Math.signum(target);
    }

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }

    private static float sanitize(float value) {
        return Float.isFinite(value) ? value : 0.0F;
    }
}
