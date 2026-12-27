package com.katuria.taczopt.animation.legs;

/**
 * Pure, Minecraft-independent 8-way leg movement kinematics and frame-rate-independent smoothing engine.
 * <p>
 * Key features:
 * <ul>
 *   <li>Dedicated 6-keyframe tactical sprint manifold blended smoothly with the 8-way walking manifold
 *       via continuous {@code sprintBlend} (zero walk-&gt;sprint snapping or exaggerated kick angles).</li>
 *   <li>Tactical crouched 8-way leg adaptation with continuous {@code crouchBlend} pivot interpolation
 *       and crisp stride amplitude (no muted leg swing or hip snapping).</li>
 *   <li>Frame-rate-independent exponential damping ({@code 1 - exp(-dt / tau)}) so 30/60/144/240 Hz
 *       produce identical trajectories with zero popping on rapid A-D strafing.</li>
 *   <li>Render-time body-yaw projection aligned with both {@code tacz_first_to_third} {@code BodyTurn}
 *       and {@code FirstBody} first-person rendering.</li>
 *   <li>Zero per-frame heap allocations via reusable per-player {@link PlayerLegState} buffers.</li>
 * </ul>
 */
public final class LegMovementKinematics {
    public static final double POSITION_IDLE_EPSILON = 0.001;
    public static final double MOVE_SPEED_EPSILON = 0.0025;
    public static final double MAX_VALID_TICK_DISPLACEMENT = 1.25;
    public static final int STATIONARY_CONFIRM_TICKS = 2;
    public static final double SECTOR_HYSTERESIS_HALF_WIDTH_DEG = 30.5;

    public static final double BASE_WALK_SPEED = 0.10;
    public static final double BASE_SPRINT_SPEED = 0.145;
    public static final double BASE_CROUCH_SPEED = 0.055;
    public static final double MIN_WALK_CADENCE = 0.65;
    public static final double MAX_WALK_CADENCE = 1.35;
    public static final double MIN_SPRINT_CADENCE = 0.78;
    public static final double MAX_SPRINT_CADENCE = 1.38;
    public static final double MIN_CROUCH_CADENCE = 0.65;
    public static final double MAX_CROUCH_CADENCE = 1.25;

    public static final double SPRINT_BLEND_TAU_SECONDS = 0.095;
    public static final double CROUCH_BLEND_TAU_SECONDS = 0.090;
    public static final double MAX_RENDER_DT_SECONDS = 0.05;

    private LegMovementKinematics() {
    }

    /**
     * Tuning parameters (used directly in unit tests; live runtime writes primitives into
     * a reusable {@link Tuning} without allocating).
     */
    public static final class Tuning {
        public boolean enabled;
        public boolean onlyWhenHoldingGun;
        public boolean enableGunIdleStance;
        public boolean enableWhileCrouching;
        public boolean enableWhileSprinting;
        public boolean yieldToParCoolFastRun;
        public boolean continuousDiagonalBlending;
        public double transitionBlendSeconds;
        public double strideAmplitude;
        public double cycleSpeedMultiplier;
        public double crouchStrideScale;
        public double sprintStrideScale;

        public Tuning(
                boolean enabled,
                boolean onlyWhenHoldingGun,
                boolean enableGunIdleStance,
                boolean enableWhileCrouching,
                boolean enableWhileSprinting,
                boolean continuousDiagonalBlending,
                double transitionBlendSeconds,
                double strideAmplitude,
                double cycleSpeedMultiplier,
                double crouchStrideScale,
                double sprintStrideScale
        ) {
            this(
                    enabled,
                    onlyWhenHoldingGun,
                    enableGunIdleStance,
                    enableWhileCrouching,
                    enableWhileSprinting,
                    false,
                    continuousDiagonalBlending,
                    transitionBlendSeconds,
                    strideAmplitude,
                    cycleSpeedMultiplier,
                    crouchStrideScale,
                    sprintStrideScale
            );
        }

        public Tuning(
                boolean enabled,
                boolean onlyWhenHoldingGun,
                boolean enableGunIdleStance,
                boolean enableWhileCrouching,
                boolean enableWhileSprinting,
                boolean yieldToParCoolFastRun,
                boolean continuousDiagonalBlending,
                double transitionBlendSeconds,
                double strideAmplitude,
                double cycleSpeedMultiplier,
                double crouchStrideScale,
                double sprintStrideScale
        ) {
            this.enabled = enabled;
            this.onlyWhenHoldingGun = onlyWhenHoldingGun;
            this.enableGunIdleStance = enableGunIdleStance;
            this.enableWhileCrouching = enableWhileCrouching;
            this.enableWhileSprinting = enableWhileSprinting;
            this.yieldToParCoolFastRun = yieldToParCoolFastRun;
            this.continuousDiagonalBlending = continuousDiagonalBlending;
            this.transitionBlendSeconds = transitionBlendSeconds;
            this.strideAmplitude = strideAmplitude;
            this.cycleSpeedMultiplier = cycleSpeedMultiplier;
            this.crouchStrideScale = crouchStrideScale;
            this.sprintStrideScale = sprintStrideScale;
        }

        public static Tuning defaults() {
            return new Tuning(
                    true, true, true, true, true, false, true,
                    0.12, 1.0, 1.0, 0.88, 1.00
            );
        }
    }

    /**
     * Reusable mutable eligibility snapshot so runtime evaluation performs zero allocations per frame.
     */
    public static final class ContextFlags {
        public boolean alive = true;
        public boolean spectator;
        public boolean riding;
        public boolean swimming;
        public boolean proneOrCrawling;
        public boolean sleeping;
        public boolean fallFlyingOrGliding;
        public boolean onClimbable;
        public boolean onGround = true;
        public boolean crouching;
        public boolean sprinting;
        public boolean holdingGun = true;
        public boolean parcoolBlocking;
        public boolean parcoolFastRunning;
        public boolean taczTweaksSliding;

        public void resetDefaults() {
            this.alive = true;
            this.spectator = false;
            this.riding = false;
            this.swimming = false;
            this.proneOrCrawling = false;
            this.sleeping = false;
            this.fallFlyingOrGliding = false;
            this.onClimbable = false;
            this.onGround = true;
            this.crouching = false;
            this.sprinting = false;
            this.holdingGun = true;
            this.parcoolBlocking = false;
            this.parcoolFastRunning = false;
            this.taczTweaksSliding = false;
        }
    }

    /**
     * Pre-allocated per-player state container (zero heap allocations on tick or render).
     */
    public static final class PlayerLegState {
        public final long entityUuidMost;
        public final long entityUuidLeast;

        // Tick-captured horizontal displacement (reliable for both local & multiplayer remote players)
        private boolean positionInitialized;
        private double lastX;
        private double lastZ;
        private double tickDx;
        private double tickDz;
        private double tickSpeed;
        private double smoothedSpeed;
        private int stationaryTicks;

        // Render-time continuous kinematics state
        private LegMotion dominantMotion = LegMotion.NONE;
        private double relativeAngleDeg;
        private double phase;
        private double activeWeight;
        private double sprintBlend;
        private double crouchBlend;
        private long lastRenderNanos;

        // Reusable zero-allocation pose buffers
        private final LegPose targetPose = new LegPose();
        private final LegPose sprintPose = new LegPose();
        private final LegPose smoothedPose = new LegPose();
        private final LegPose scratchA = new LegPose();
        private final LegPose scratchB = new LegPose();

        public PlayerLegState(long uuidMost, long uuidLeast, int entityIdSeed, double initialX, double initialZ) {
            this.entityUuidMost = uuidMost;
            this.entityUuidLeast = uuidLeast;
            this.phase = wrap01(entityIdSeed * 0.173);
            this.lastX = initialX;
            this.lastZ = initialZ;
            this.positionInitialized = true;
        }

        public boolean matchesUuid(long most, long least) {
            return this.entityUuidMost == most && this.entityUuidLeast == least;
        }

        /**
         * Captures horizontal displacement once per client tick (20 Hz).
         * Guards against NaN/Infinity and teleports ({@code dist > 1.25} blocks/tick).
         */
        public void recordTickPosition(double x, double z) {
            if (!Double.isFinite(x) || !Double.isFinite(z)) {
                return;
            }
            if (!this.positionInitialized) {
                this.lastX = x;
                this.lastZ = z;
                this.positionInitialized = true;
                this.tickDx = 0.0;
                this.tickDz = 0.0;
                this.tickSpeed = 0.0;
                this.stationaryTicks = 0;
                return;
            }
            double dx = x - this.lastX;
            double dz = z - this.lastZ;
            this.lastX = x;
            this.lastZ = z;

            double speed = Math.sqrt(dx * dx + dz * dz);
            if (!Double.isFinite(speed) || speed > MAX_VALID_TICK_DISPLACEMENT) {
                this.tickDx = 0.0;
                this.tickDz = 0.0;
                this.tickSpeed = 0.0;
                this.smoothedSpeed = 0.0;
                this.stationaryTicks = STATIONARY_CONFIRM_TICKS;
                return;
            }

            if (speed < POSITION_IDLE_EPSILON) {
                this.stationaryTicks = Math.min(STATIONARY_CONFIRM_TICKS + 1, this.stationaryTicks + 1);
                this.tickSpeed = speed;
                if (this.stationaryTicks >= STATIONARY_CONFIRM_TICKS) {
                    this.tickDx = 0.0;
                    this.tickDz = 0.0;
                    this.smoothedSpeed = 0.0;
                } else {
                    this.smoothedSpeed *= 0.35;
                }
            } else {
                this.stationaryTicks = 0;
                this.tickDx = dx;
                this.tickDz = dz;
                this.tickSpeed = speed;
                this.smoothedSpeed = this.smoothedSpeed * 0.55 + speed * 0.45;
            }
        }

        /**
         * Immediately clears active leg animation state (used for airborne/swim/prone/riding/ParCool/spectator).
         */
        public void resetImmediately() {
            this.dominantMotion = LegMotion.NONE;
            this.activeWeight = 0.0;
            this.sprintBlend = 0.0;
            this.crouchBlend = 0.0;
            this.smoothedPose.setZero();
            this.targetPose.setZero();
            this.sprintPose.setZero();
            this.smoothedSpeed = 0.0;
        }

        /**
         * Seeds {@link #smoothedPose} from an external override (such as tactical running brake) so
         * resuming walk/idle/sprint continues from the exact current leg angles with zero popping.
         */
        public void adoptExternalPose(LegPose externalPose) {
            if (externalPose != null) {
                this.smoothedPose.copyFrom(externalPose);
                this.activeWeight = 1.0;
            }
        }

        public double computeRenderDeltaSeconds(long nowNanos, boolean paused) {
            if (paused) {
                this.lastRenderNanos = nowNanos;
                return 0.0;
            }
            if (this.lastRenderNanos == 0L) {
                this.lastRenderNanos = nowNanos;
                return 0.0;
            }
            long deltaNanos = nowNanos - this.lastRenderNanos;
            this.lastRenderNanos = nowNanos;
            if (deltaNanos <= 0L) {
                return 0.0;
            }
            double dt = deltaNanos * 1.0E-9;
            return Math.min(MAX_RENDER_DT_SECONDS, dt);
        }

        public LegMotion dominantMotion() {
            return this.dominantMotion;
        }

        public double relativeAngleDeg() {
            return this.relativeAngleDeg;
        }

        public double phase() {
            return this.phase;
        }

        public double activeWeight() {
            return this.activeWeight;
        }

        public double sprintBlend() {
            return this.sprintBlend;
        }

        public double crouchBlend() {
            return this.crouchBlend;
        }

        public double smoothedSpeed() {
            return this.smoothedSpeed;
        }

        public LegPose smoothedPose() {
            return this.smoothedPose;
        }
    }

    /**
     * Evaluates whether 8-way leg movement is permitted in the current player state.
     */
    public static boolean isContextAllowed(ContextFlags ctx, Tuning tuning) {
        if (ctx == null || tuning == null || !tuning.enabled) {
            return false;
        }
        if (!ctx.alive || ctx.spectator) {
            return false;
        }
        if (ctx.riding || ctx.swimming || ctx.proneOrCrawling || ctx.sleeping
                || ctx.fallFlyingOrGliding || ctx.onClimbable) {
            return false;
        }
        if (!ctx.onGround) {
            return false;
        }
        if (ctx.parcoolBlocking || ctx.taczTweaksSliding) {
            return false;
        }
        if (tuning.onlyWhenHoldingGun && !ctx.holdingGun) {
            return false;
        }
        if (ctx.crouching && !tuning.enableWhileCrouching) {
            return false;
        }
        if (ctx.sprinting && !tuning.enableWhileSprinting) {
            return false;
        }
        if (ctx.parcoolFastRunning && tuning.yieldToParCoolFastRun) {
            return false;
        }
        return true;
    }

    /**
     * Projects world horizontal velocity {@code (dx, dz)} into Minecraft's body-relative heading in degrees.
     * <p>
     * In Minecraft, {@code yaw = 0°} faces South ({@code +Z}), forward unit vector is
     * {@code (-sin(yaw), +cos(yaw))}, and right unit vector is {@code (-cos(yaw), -sin(yaw))}.
     */
    public static double computeRelativeAngleDegrees(double dx, double dz, double bodyYawDeg) {
        double yawRad = Math.toRadians(bodyYawDeg);
        double sinY = Math.sin(yawRad);
        double cosY = Math.cos(yawRad);
        double forward = -sinY * dx + cosY * dz;
        double right = -cosY * dx - sinY * dz;
        return Math.toDegrees(Math.atan2(right, forward));
    }

    /**
     * Frame-rate-independent exponential smoothing factor {@code 1 - exp(-dt / tau)}.
     */
    public static double computeDampingAlpha(double dtSeconds, double tauSeconds) {
        if (dtSeconds <= 0.0) {
            return 0.0;
        }
        double safeTau = Math.max(0.005, tauSeconds);
        return 1.0 - Math.exp(-dtSeconds / safeTau);
    }

    /**
     * Advances render-frame kinematics for a player using the exact rendered body yaw.
     * Performs zero heap allocations.
     */
    public static void updateRenderFrame(
            PlayerLegState state,
            ContextFlags ctx,
            Tuning tuning,
            double renderBodyYawDeg,
            double dtSeconds
    ) {
        if (!isContextAllowed(ctx, tuning)) {
            state.resetImmediately();
            return;
        }

        double clampedDt = Math.max(0.0, Math.min(MAX_RENDER_DT_SECONDS, dtSeconds));
        boolean moving = state.stationaryTicks < STATIONARY_CONFIRM_TICKS
                && state.smoothedSpeed >= MOVE_SPEED_EPSILON
                && (state.tickDx != 0.0 || state.tickDz != 0.0);

        double alpha = computeDampingAlpha(clampedDt, tuning.transitionBlendSeconds);

        // Continuously damp crouchBlend and sprintBlend for seamless walk <-> sprint <-> crouch transitions
        double targetCrouch = ctx.crouching ? 1.0 : 0.0;
        double targetSprint = (moving && ctx.sprinting && !ctx.crouching) ? 1.0 : 0.0;
        if (clampedDt > 0.0) {
            double crouchAlpha = computeDampingAlpha(clampedDt, CROUCH_BLEND_TAU_SECONDS);
            double sprintAlpha = computeDampingAlpha(clampedDt, SPRINT_BLEND_TAU_SECONDS);
            state.crouchBlend += (targetCrouch - state.crouchBlend) * crouchAlpha;
            state.sprintBlend += (targetSprint - state.sprintBlend) * sprintAlpha;
            if (Math.abs(state.crouchBlend - targetCrouch) < 1.0E-4) {
                state.crouchBlend = targetCrouch;
            }
            if (Math.abs(state.sprintBlend - targetSprint) < 1.0E-4) {
                state.sprintBlend = targetSprint;
            }
        } else if (state.activeWeight <= 1.0E-4) {
            state.crouchBlend = targetCrouch;
            state.sprintBlend = targetSprint;
        }

        if (!moving) {
            if (!tuning.enableGunIdleStance) {
                state.dominantMotion = LegMotion.NONE;
                if (clampedDt > 0.0) {
                    state.activeWeight += (0.0 - state.activeWeight) * alpha;
                    if (state.activeWeight < 1.0E-4) {
                        state.activeWeight = 0.0;
                        state.smoothedPose.setZero();
                    }
                }
                return;
            }

            state.dominantMotion = LegMotion.GUN_IDLE;
            LegMotionLibrary.sampleInto(LegMotion.GUN_IDLE, 0.0, state.targetPose);
            applyPostureAdaptation(state.targetPose, state.crouchBlend, 0.0, tuning, true);
            blendIntoActivePose(state, alpha);
            return;
        }

        double relAngle = computeRelativeAngleDegrees(state.tickDx, state.tickDz, renderBodyYawDeg);
        state.relativeAngleDeg = relAngle;

        // Dominant sector with hysteresis for crisp classification & non-blended mode
        LegMotion current = state.dominantMotion;
        LegMotion nextSector;
        if (current.isDirectionalWalk()
                && LegMotion.angularDistanceDegrees(relAngle, current.directionAngleDeg()) <= SECTOR_HYSTERESIS_HALF_WIDTH_DEG) {
            nextSector = current;
        } else {
            nextSector = LegMotion.nearest(relAngle);
        }
        state.dominantMotion = nextSector;

        double walkDuration = tuning.continuousDiagonalBlending
                ? LegMotionLibrary.durationForAngle(relAngle, true)
                : LegMotionLibrary.durationFor(nextSector);
        double sprintDuration = LegMotionLibrary.sprintDurationForAngle(relAngle, tuning.continuousDiagonalBlending);
        double cycleDuration = walkDuration + (sprintDuration - walkDuration) * state.sprintBlend;

        double cadence = computeCadenceMultiplier(state.smoothedSpeed, state.crouchBlend, state.sprintBlend, tuning);
        if (clampedDt > 0.0) {
            state.phase = wrap01(state.phase + (clampedDt * cadence) / Math.max(0.20, cycleDuration));
        }

        // Sample walk manifold
        if (state.sprintBlend < 0.999) {
            if (tuning.continuousDiagonalBlending) {
                LegMotionLibrary.sampleDirectionInto(
                        relAngle,
                        state.phase,
                        true,
                        state.targetPose,
                        state.scratchA,
                        state.scratchB
                );
            } else {
                LegMotionLibrary.sampleInto(nextSector, state.phase, state.targetPose);
            }
        }

        // Blend seamlessly with dedicated 6-frame tactical sprint manifold when sprinting
        if (state.sprintBlend > 1.0E-4) {
            LegMotionLibrary.sampleSprintDirectionInto(
                    relAngle,
                    state.phase,
                    tuning.continuousDiagonalBlending,
                    state.sprintPose,
                    state.scratchA,
                    state.scratchB
            );
            double sprintScale = Math.max(0.5, tuning.sprintStrideScale);
            if (Math.abs(sprintScale - 1.0) > 1.0E-4) {
                state.sprintPose.scale(sprintScale, sprintScale);
            }
            if (state.sprintBlend >= 0.999) {
                state.targetPose.copyFrom(state.sprintPose);
            } else {
                state.targetPose.setLerp(state.targetPose, state.sprintPose, state.sprintBlend);
            }
        }

        applyPostureAdaptation(state.targetPose, state.crouchBlend, state.sprintBlend, tuning, false);
        blendIntoActivePose(state, alpha);
    }

    private static double computeCadenceMultiplier(
            double smoothedSpeed,
            double crouchBlend,
            double sprintBlend,
            Tuning tuning
    ) {
        double walkCadence = clamp(smoothedSpeed / BASE_WALK_SPEED, MIN_WALK_CADENCE, MAX_WALK_CADENCE);
        double sprintCadence = clamp(smoothedSpeed / BASE_SPRINT_SPEED, MIN_SPRINT_CADENCE, MAX_SPRINT_CADENCE);
        double crouchCadence = clamp(smoothedSpeed / BASE_CROUCH_SPEED, MIN_CROUCH_CADENCE, MAX_CROUCH_CADENCE);

        double standingCadence = walkCadence + (sprintCadence - walkCadence) * sprintBlend;
        double blended = standingCadence + (crouchCadence - standingCadence) * crouchBlend;
        return blended * Math.max(0.25, tuning.cycleSpeedMultiplier);
    }

    private static void applyPostureAdaptation(
            LegPose pose,
            double crouchBlend,
            double sprintBlend,
            Tuning tuning,
            boolean isIdle
    ) {
        double amp = Math.max(0.0, tuning.strideAmplitude);
        if (crouchBlend > 1.0E-4) {
            double crouchScale = Math.max(0.35, tuning.crouchStrideScale);
            double transFactor = 1.0 + ((crouchScale * (isIdle ? 0.65 : 0.82)) - 1.0) * crouchBlend;
            double rotFactor = 1.0 + ((crouchScale * (isIdle ? 0.80 : 1.00)) - 1.0) * crouchBlend;
            pose.scale(amp * transFactor, amp * rotFactor);

            // Tactical crouched stance: slightly wider grounded base & subtle forward knee flex
            // so crouch locomotion looks deliberate and planted beneath the lowered torso.
            double widen = 0.25 * crouchBlend;
            double kneeFlex = (isIdle ? 5.0 : 4.0) * crouchBlend;
            pose.lx += widen;
            pose.rx -= widen;
            pose.lRotX -= kneeFlex * 0.5;
            pose.rRotX += kneeFlex * 0.5;
            pose.lRotZ -= 1.8 * crouchBlend;
            pose.rRotZ += 1.8 * crouchBlend;
        } else {
            pose.scale(amp, amp);
        }
    }

    private static void blendIntoActivePose(PlayerLegState state, double alpha) {
        if (state.activeWeight <= 1.0E-4) {
            state.smoothedPose.copyFrom(state.targetPose);
            if (alpha > 0.0) {
                state.activeWeight = Math.min(1.0, alpha);
            } else {
                state.activeWeight = 0.0;
            }
        } else if (alpha > 0.0) {
            state.smoothedPose.dampTowards(state.targetPose, alpha);
            state.activeWeight += (1.0 - state.activeWeight) * alpha;
            if (state.activeWeight > 0.9995) {
                state.activeWeight = 1.0;
            }
        }
    }

    private static double clamp(double v, double min, double max) {
        if (!Double.isFinite(v)) {
            return min;
        }
        return Math.max(min, Math.min(max, v));
    }

    public static double wrap01(double value) {
        double wrapped = value % 1.0;
        return wrapped < 0.0 ? wrapped + 1.0 : wrapped;
    }
}
