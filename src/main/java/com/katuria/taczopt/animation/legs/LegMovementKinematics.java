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
    public static final double BASE_SPRINT_SPEED = 0.22;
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

    // In-place turn footstep tuning constants
    public static final double DEFAULT_TURN_STEP_THRESHOLD_DEG = 30.0;
    public static final double MIN_TURN_STEP_THRESHOLD_DEG = 15.0;
    public static final double MAX_TURN_STEP_THRESHOLD_DEG = 60.0;
    public static final double TURN_YAW_RATE_DEADZONE_DEG_PER_SEC = 8.0;
    public static final double TURN_ACCUM_DECAY_TAU_SECONDS = 0.25;
    public static final double TURN_YAW_RATE_SMOOTH_TAU_SECONDS = 0.06;
    public static final double TURN_CONTINUE_HYSTERESIS_RATIO = 0.70;
    public static final double TURN_STEP_DURATION_MAX_SECONDS = 0.28;
    public static final double TURN_STEP_DURATION_MIN_SECONDS = 0.17;
    public static final double TURN_STEP_BLEND_TAU_SECONDS = 0.045;
    public static final double TURN_ALTERNATION_MEMORY_SECONDS = 1.20;

    public static final float STANDING_LEG_BASE_Y = 12.0F;
    public static final float STANDING_LEG_BASE_Z = 0.0F;
    public static final float CROUCH_LEG_BASE_Y = 12.2F;
    public static final float CROUCH_LEG_BASE_Z = 4.0F;

    /**
     * Locks the leg hip pivot directly to vanilla {@code HumanoidModel}'s torso hip socket so legs
     * never detach forward/backward from the crouched torso during Shift enter/exit transitions.
     */
    public static float resolveBaseY(boolean torsoCrouching) {
        return torsoCrouching ? CROUCH_LEG_BASE_Y : STANDING_LEG_BASE_Y;
    }

    public static float resolveBaseZ(boolean torsoCrouching) {
        return torsoCrouching ? CROUCH_LEG_BASE_Z : STANDING_LEG_BASE_Z;
    }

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
        public boolean enableInPlaceTurnStep;
        public double turnStepThresholdDeg;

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
                    sprintStrideScale,
                    true,
                    DEFAULT_TURN_STEP_THRESHOLD_DEG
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
            this(
                    enabled,
                    onlyWhenHoldingGun,
                    enableGunIdleStance,
                    enableWhileCrouching,
                    enableWhileSprinting,
                    yieldToParCoolFastRun,
                    continuousDiagonalBlending,
                    transitionBlendSeconds,
                    strideAmplitude,
                    cycleSpeedMultiplier,
                    crouchStrideScale,
                    sprintStrideScale,
                    true,
                    DEFAULT_TURN_STEP_THRESHOLD_DEG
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
                double sprintStrideScale,
                boolean enableInPlaceTurnStep,
                double turnStepThresholdDeg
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
            this.enableInPlaceTurnStep = enableInPlaceTurnStep;
            this.turnStepThresholdDeg = turnStepThresholdDeg;
        }

        public static Tuning defaults() {
            return new Tuning(
                    true, true, true, true, true, false, true,
                    0.12, 1.0, 1.0, 0.88, 1.00,
                    true, DEFAULT_TURN_STEP_THRESHOLD_DEG
            );
        }
    }

    /**
     * Reusable mutable eligibility snapshot so runtime evaluation performs zero allocations per frame.
     */
    public static class ContextFlags {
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
        public boolean braking;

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
            this.braking = false;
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
        private double crouchIdlePhase;
        private double activeWeight;
        private double proneWeight;
        private double sprintBlend;
        private double crouchBlend;
        private long lastRenderNanos;

        // In-place turn footstep state (driven strictly by body yaw, zero allocations)
        private double tickBodyYaw = Double.NaN;
        private double tickBodyYawDelta;
        private boolean bodyYawInitialized;
        private double lastBodyYawDeg;
        private double turnYawAccumulatorDeg;
        private double smoothedYawRateDegPerSec;
        private boolean turnStepActive;
        private double turnStepProgress;
        private int turnStepDirection;
        private boolean turnStepLeftFoot;
        private int lastTurnStepDir;
        private boolean lastTurnStepLeftFoot;
        private double timeSinceLastTurnStepSec = TURN_ALTERNATION_MEMORY_SECONDS;
        private int turnStepCount;

        // Reusable zero-allocation pose buffers
        private final LegPose targetPose = new LegPose();
        private final LegPose crouchIdlePose = new LegPose();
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

        void recordTickBodyYaw(double yaw) {
            tickBodyYawDelta = Double.isFinite(tickBodyYaw) && Double.isFinite(yaw)
                    ? turnDelta(yaw - tickBodyYaw) : 0.0;
            tickBodyYaw = yaw;
        }

        double turnBodyYaw(double partialTick) {
            return tickBodyYaw - (1.0 - partialTick) * tickBodyYawDelta;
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
                clearTurnStepState(true);
                this.tickBodyYaw = Double.NaN;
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
            this.proneWeight = 0.0;
            this.sprintBlend = 0.0;
            this.crouchBlend = 0.0;
            this.smoothedPose.setZero();
            this.targetPose.setZero();
            this.crouchIdlePose.setZero();
            this.sprintPose.setZero();
            this.smoothedSpeed = 0.0;
            clearTurnStepState(true);
        }

        /**
         * Clears in-place turn footstep state without disturbing {@link #smoothedPose} so
         * locomotion transitions (e.g. starting to walk or braking) blend smoothly.
         */
        public void clearTurnStepState(boolean resetYawBaseline) {
            this.turnYawAccumulatorDeg = 0.0;
            this.smoothedYawRateDegPerSec = 0.0;
            this.turnStepActive = false;
            this.turnStepProgress = 0.0;
            this.turnStepDirection = 0;
            this.timeSinceLastTurnStepSec = TURN_ALTERNATION_MEMORY_SECONDS;
            if (resetYawBaseline) {
                this.bodyYawInitialized = false;
            }
        }

        /**
         * Seeds {@link #smoothedPose} from an external override (such as tactical running brake) so
         * resuming walk/idle/sprint continues from the exact current leg angles with zero popping.
         */
        public void adoptExternalPose(LegPose externalPose) {
            if (externalPose != null) {
                this.smoothedPose.copyFrom(externalPose);
                this.activeWeight = 1.0;
                clearTurnStepState(true);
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
            // Do not play back a turn that occurred while the model was off screen.
            if (dt > TURN_STEP_DURATION_MAX_SECONDS) clearTurnStepState(true);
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

        public double proneWeight() {
            return this.proneWeight;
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

        public boolean isTurnStepActive() {
            return this.turnStepActive;
        }

        public double turnStepProgress() {
            return this.turnStepProgress;
        }

        public int turnStepDirection() {
            return this.turnStepDirection;
        }

        public boolean isTurnStepLeftFoot() {
            return this.turnStepLeftFoot;
        }

        public int turnStepCount() {
            return this.turnStepCount;
        }

        public double turnYawAccumulatorDeg() {
            return this.turnYawAccumulatorDeg;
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
        // TaCZ 1.2 shouldSlide() = isCrouching() && gun.canSlide(), not a physical slide.
        // ParCool's actual slide and all prone poses still take precedence.
        if (ctx.parcoolBlocking || (ctx.taczTweaksSliding && !ctx.crouching)) {
            return false;
        }
        if (tuning.onlyWhenHoldingGun && !ctx.holdingGun) {
            return false;
        }
        if (ctx.crouching) {
            return tuning.enableWhileCrouching;
        }
        if (ctx.sprinting && !tuning.enableWhileSprinting) {
            return false;
        }
        if (ctx.parcoolFastRunning && tuning.yieldToParCoolFastRun) {
            return false;
        }
        return true;
    }

    static boolean allowCrawl(ContextFlags ctx, Tuning tuning) {
        return ctx != null && tuning != null && tuning.enabled && ctx.proneOrCrawling
                && ctx.alive && !ctx.spectator && ctx.onGround && !ctx.swimming && !ctx.riding
                && !ctx.sleeping && !ctx.fallFlyingOrGliding && !ctx.onClimbable
                && !ctx.parcoolBlocking && !ctx.taczTweaksSliding
                && (!tuning.onlyWhenHoldingGun || ctx.holdingGun);
    }

    private static void updateCrawl(PlayerLegState state, Tuning tuning, double yaw, double dt) {
        // No standing stride or brake handoff while the renderer rotates the player onto the ground.
        state.activeWeight = state.sprintBlend = state.crouchBlend = 0;
        state.dominantMotion = LegMotion.NONE;
        state.clearTurnStepState(true);
        double speed = Math.min(1.0, state.smoothedSpeed / 0.035);
        double stride = speed * Math.min(1.2, tuning.strideAmplitude);
        state.relativeAngleDeg = computeRelativeAngleDegrees(state.tickDx, state.tickDz, yaw);
        double direction = Math.toRadians(state.relativeAngleDeg);
        double forward = Math.cos(direction);
        double side = Math.sin(direction);
        double back = Math.max(0, -forward);
        // A single continuous clock keeps the feet moving through strafes and direction changes.
        state.phase = wrap01(state.phase + dt * speed * tuning.cycleSpeedMultiplier * (1.25 - 0.2 * back));
        double stroke = Math.sin(state.phase * 2 * Math.PI) * stride;
        double reach = Math.cos(state.phase * 2 * Math.PI) * stride;
        double pull = forward * stroke + side * reach;
        double extension = forward * reach - side * stroke;
        double spread = 9 + (6 * back + 4 * Math.abs(side)) * stride;
        double sweep = side * (10 * stride + 4 * stroke) - 9 * forward * stroke;
        double toe = side * 7 * stride - 5 * pull;
        state.targetPose.set(
                0, -1.2 * extension, 0, -4 - 3.5 * pull, -6 + toe, -spread + sweep,
                0,  1.2 * extension, 0, -4 + 3.5 * pull,  6 + toe,  spread + sweep);
        if (state.proneWeight == 0) {
            state.smoothedPose.copyFrom(state.targetPose);
        } else {
            state.smoothedPose.dampTowards(state.targetPose, computeDampingAlpha(dt, 0.065));
        }
        state.proneWeight += (1 - state.proneWeight) * computeDampingAlpha(dt, 0.075);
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
        updateRenderFrame(state, ctx, tuning, renderBodyYawDeg, renderBodyYawDeg, dtSeconds);
    }

    // Movement still projects onto the rendered torso. Only stationary steps use tick-captured yaw.
    static void updateRenderFrame(
            PlayerLegState state, ContextFlags ctx, Tuning tuning,
            double renderBodyYawDeg, double turnBodyYawDeg, double dtSeconds
    ) {
        double clampedDt = Math.max(0.0, Math.min(MAX_RENDER_DT_SECONDS, dtSeconds));
        if (allowCrawl(ctx, tuning)) {
            updateCrawl(state, tuning, renderBodyYawDeg, clampedDt);
            return;
        }
        if (state.proneWeight > 0) {
            state.resetImmediately();
        }
        if (!isContextAllowed(ctx, tuning)) {
            state.resetImmediately();
            return;
        }

        boolean moving = state.stationaryTicks < STATIONARY_CONFIRM_TICKS
                && (ctx.crouching || state.smoothedSpeed >= MOVE_SPEED_EPSILON)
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
            boolean turnStepAllowed = tuning.enableInPlaceTurnStep && !ctx.braking
                    && state.stationaryTicks >= STATIONARY_CONFIRM_TICKS;
            if (turnStepAllowed) {
                updateInPlaceTurnState(state, tuning, turnBodyYawDeg, clampedDt);
            } else {
                state.clearTurnStepState(true);
            }

            boolean turnActive = state.turnStepActive;
            if (!tuning.enableGunIdleStance && !turnActive) {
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
            if (tuning.enableGunIdleStance) {
                LegMotionLibrary.sampleInto(LegMotion.GUN_IDLE, 0.0, state.targetPose);
                if (state.crouchBlend > 1.0E-4) {
                    if (clampedDt > 0.0) {
                        state.crouchIdlePhase = wrap01(
                                state.crouchIdlePhase + clampedDt / LegMotionLibrary.CROUCH_IDLE_CYCLE_SECONDS
                        );
                    }
                    LegMotionLibrary.sampleCrouchIdleInto(state.crouchIdlePhase, state.crouchIdlePose);
                    if (state.crouchBlend >= 0.999) {
                        state.targetPose.copyFrom(state.crouchIdlePose);
                    } else {
                        state.targetPose.setLerp(state.targetPose, state.crouchIdlePose, state.crouchBlend);
                    }
                }
                applyPostureAdaptation(state.targetPose, state.crouchBlend, 0.0, tuning, true);
            } else {
                state.targetPose.setZero();
            }

            if (turnActive) {
                applyInPlaceTurnStepOffset(
                        state.targetPose,
                        state.turnStepProgress,
                        state.turnStepDirection,
                        state.turnStepLeftFoot,
                        state.crouchBlend,
                        tuning
                );
                double turnTau = Math.min(tuning.transitionBlendSeconds, TURN_STEP_BLEND_TAU_SECONDS);
                double turnAlpha = computeDampingAlpha(clampedDt, turnTau);
                double poseAlpha = Math.max(alpha, turnAlpha);
                blendIntoActivePose(state, poseAlpha, poseAlpha);
            } else {
                blendIntoActivePose(state, alpha, alpha);
            }
            return;
        }

        // Moving: clear in-place turn accumulator while keeping smoothedPose intact for smooth transition
        if (state.turnStepActive || state.turnYawAccumulatorDeg != 0.0 || state.smoothedYawRateDegPerSec != 0.0) {
            state.clearTurnStepState(false);
        }
        if (Double.isFinite(turnBodyYawDeg)) {
            state.lastBodyYawDeg = turnBodyYawDeg;
            state.bodyYawInitialized = true;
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
        // A 120 ms transition filter erases the push-off at running cadence. Keep it
        // for turns and activation, but track the stride within a fraction of a cycle.
        double strideBlend = Math.max(state.sprintBlend, 0.65 * state.crouchBlend);
        double strideTau = Math.min(tuning.transitionBlendSeconds, 0.075 * cycleDuration / cadence);
        double strideAlpha = alpha + (computeDampingAlpha(clampedDt, strideTau) - alpha) * strideBlend;
        blendIntoActivePose(state, alpha, strideAlpha);
    }

    private static double turnDelta(double raw) {
        double wrapped = LegMotion.wrapDegrees(raw);
        return wrapped == -180.0 && raw > 0.0 ? 180.0 : wrapped;
    }

    private static void updateInPlaceTurnState(
            PlayerLegState state,
            Tuning tuning,
            double renderBodyYawDeg,
            double dtSeconds
    ) {
        if (!Double.isFinite(renderBodyYawDeg)) {
            state.clearTurnStepState(true);
            return;
        }
        if (!state.bodyYawInitialized) {
            state.lastBodyYawDeg = renderBodyYawDeg;
            state.bodyYawInitialized = true;
            return;
        }

        if (dtSeconds <= 0.0) {
            return;
        }
        double deltaYaw = turnDelta(renderBodyYawDeg - state.lastBodyYawDeg);
        state.lastBodyYawDeg = renderBodyYawDeg;

        double threshold = clamp(
                tuning.turnStepThresholdDeg,
                MIN_TURN_STEP_THRESHOLD_DEG,
                MAX_TURN_STEP_THRESHOLD_DEG
        );
        double instantRate = deltaYaw / dtSeconds;
        double rateAlpha = computeDampingAlpha(dtSeconds, TURN_YAW_RATE_SMOOTH_TAU_SECONDS);
        state.smoothedYawRateDegPerSec += (instantRate - state.smoothedYawRateDegPerSec) * rateAlpha;

        if (Math.abs(instantRate) >= TURN_YAW_RATE_DEADZONE_DEG_PER_SEC) {
            double maxAccum = threshold * 2.5;
            state.turnYawAccumulatorDeg = clamp(state.turnYawAccumulatorDeg + deltaYaw, -maxAccum, maxAccum);
        } else if (Math.abs(state.turnYawAccumulatorDeg) > 1.0E-4) {
            double decayAlpha = computeDampingAlpha(dtSeconds, TURN_ACCUM_DECAY_TAU_SECONDS);
            state.turnYawAccumulatorDeg += (0.0 - state.turnYawAccumulatorDeg) * decayAlpha;
            if (Math.abs(state.turnYawAccumulatorDeg) < 0.05) {
                state.turnYawAccumulatorDeg = 0.0;
            }
        }

        if (state.turnStepActive) {
            double turnUrgency = clamp((Math.abs(state.smoothedYawRateDegPerSec) - 30.0) / 330.0, 0.0, 1.0);
            double baseDuration = TURN_STEP_DURATION_MAX_SECONDS
                    - (TURN_STEP_DURATION_MAX_SECONDS - TURN_STEP_DURATION_MIN_SECONDS) * turnUrgency;
            double duration = clamp(baseDuration / Math.max(0.5, tuning.cycleSpeedMultiplier), 0.13, 0.40);
            state.turnStepProgress += dtSeconds / duration;

            if (state.turnStepProgress >= 1.0) {
                double continueThreshold = threshold * TURN_CONTINUE_HYSTERESIS_RATIO;
                if (Math.abs(state.turnYawAccumulatorDeg) >= continueThreshold) {
                    int nextDir = state.turnYawAccumulatorDeg >= 0.0 ? 1 : -1;
                    boolean nextLeftFoot = (nextDir == state.lastTurnStepDir)
                            ? !state.lastTurnStepLeftFoot
                            : (nextDir < 0);
                    double consume = Math.min(Math.abs(state.turnYawAccumulatorDeg), threshold);
                    state.turnYawAccumulatorDeg -= nextDir * consume;
                    // Keep the part of this frame already spent on the next step. Dropping
                    // it at every footfall makes a sustained spin slower on low-FPS clients.
                    startTurnStep(state, nextDir, nextLeftFoot, state.turnStepProgress - 1.0);
                } else {
                    state.turnStepActive = false;
                    state.turnStepProgress = 0.0;
                    state.turnStepDirection = 0;
                    state.timeSinceLastTurnStepSec = 0.0;
                }
            }
        } else {
            state.timeSinceLastTurnStepSec = Math.min(
                    TURN_ALTERNATION_MEMORY_SECONDS,
                    state.timeSinceLastTurnStepSec + dtSeconds
            );
            if (Math.abs(state.turnYawAccumulatorDeg) >= threshold) {
                int dir = state.turnYawAccumulatorDeg >= 0.0 ? 1 : -1;
                boolean leftFoot;
                if (dir == state.lastTurnStepDir
                        && state.timeSinceLastTurnStepSec < TURN_ALTERNATION_MEMORY_SECONDS) {
                    leftFoot = !state.lastTurnStepLeftFoot;
                } else {
                    leftFoot = (dir < 0);
                }
                state.turnYawAccumulatorDeg -= dir * threshold;
                startTurnStep(state, dir, leftFoot, 0.0);
            }
        }
    }

    private static void startTurnStep(PlayerLegState state, int direction, boolean leftFoot, double progress) {
        state.turnStepActive = true;
        state.turnStepProgress = progress;
        state.turnStepDirection = direction;
        state.turnStepLeftFoot = leftFoot;
        state.lastTurnStepDir = direction;
        state.lastTurnStepLeftFoot = leftFoot;
        state.timeSinceLastTurnStepSec = 0.0;
        state.turnStepCount++;
    }

    /**
     * Composes a compact, grounded in-place pivot footstep onto {@code pose}.
     * <p>
     * Standing lifts the stepping foot cleanly while planting the pivot foot; crouching keeps the
     * stepping foot lift strictly lower and anchors the pivot foot on the ground so {@code placeAtHips}
     * hip alignment remains intact.
     */
    private static void applyInPlaceTurnStepOffset(
            LegPose pose,
            double progress,
            int direction,
            boolean leftFootStepping,
            double crouchBlend,
            Tuning tuning
    ) {
        double u = clamp(progress, 0.0, 1.0);
        double lift = Math.sin(Math.PI * u);
        if (lift <= 1.0E-5) {
            return;
        }
        double amp = Math.max(0.0, tuning.strideAmplitude);
        double c = clamp(crouchBlend, 0.0, 1.0);
        double dir = direction >= 0 ? 1.0 : -1.0;

        // Stepping foot: compact arc; crouched lift is strictly lower than standing
        double stepX = -dir * (0.45 - 0.15 * c) * lift * amp;
        double stepY = (-1.35 + 0.80 * c) * lift * amp;
        double stepZ = (-1.35 + 0.55 * c) * lift * amp;
        double stepRotX = (-17.0 + 6.5 * c) * lift * amp;
        double stepRotY = dir * (16.0 - 4.0 * c) * lift * amp;
        double stepRotZ = dir * (3.5 - 1.0 * c) * lift * amp;

        // Supporting (pivot) foot: firmly planted on the ground (y >= 0), subtle counter-twist
        double pivotX = dir * (0.12 - 0.04 * c) * lift * amp;
        double pivotY = (0.08 - 0.03 * c) * lift * amp;
        double pivotZ = (0.35 - 0.15 * c) * lift * amp;
        double pivotRotX = (4.0 - 1.5 * c) * lift * amp;
        double pivotRotY = -dir * (6.0 - 2.0 * c) * lift * amp;
        double pivotRotZ = -dir * (1.2 - 0.4 * c) * lift * amp;

        if (leftFootStepping) {
            pose.lx += stepX;
            pose.ly += stepY;
            pose.lz += stepZ;
            pose.lRotX += stepRotX;
            pose.lRotY += stepRotY;
            pose.lRotZ += stepRotZ;

            pose.rx += pivotX;
            pose.ry += pivotY;
            pose.rz += pivotZ;
            pose.rRotX += pivotRotX;
            pose.rRotY += pivotRotY;
            pose.rRotZ += pivotRotZ;
        } else {
            pose.rx += stepX;
            pose.ry += stepY;
            pose.rz += stepZ;
            pose.rRotX += stepRotX;
            pose.rRotY += stepRotY;
            pose.rRotZ += stepRotZ;

            pose.lx += pivotX;
            pose.ly += pivotY;
            pose.lz += pivotZ;
            pose.lRotX += pivotRotX;
            pose.lRotY += pivotRotY;
            pose.lRotZ += pivotRotZ;
        }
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
        if (isIdle) {
            if (crouchBlend > 1.0E-4) {
                // CROUCH_IDLE is already calibrated for a full tactical crouched combat stance
                // (lead/brace stagger + grounded foot height). Apply a mild crouchScale floor so
                // legacy lower crouchStrideScale values (e.g. 0.7) never collapse it into stiff pegs.
                double crouchScale = Math.max(0.35, tuning.crouchStrideScale);
                double idleCrouchFactor = 0.85 + 0.25 * crouchScale;
                double blendScale = 1.0 + (idleCrouchFactor - 1.0) * crouchBlend;
                pose.scale(amp * blendScale, amp * blendScale);
            } else {
                pose.scale(amp, amp);
            }
            return;
        }
        if (crouchBlend > 1.0E-4) {
            double crouchScale = Math.max(0.35, tuning.crouchStrideScale);
            // Keep crouched 8-way stride crisp and expressive even after exponential damping
            // and even when user config carries an older crouchStrideScale such as 0.7.
            double crouchTransScale = 0.70 + 0.30 * crouchScale;
            double crouchRotScale = 0.85 + 0.30 * crouchScale;
            double transFactor = 1.0 + (crouchTransScale - 1.0) * crouchBlend;
            double rotFactor = 1.0 + (crouchRotScale - 1.0) * crouchBlend;
            pose.scale(amp * transFactor, amp * rotFactor);

            // Tactical crouched locomotion bias: wider planted base, subtle forward hip tuck,
            // ground-contact hip drop, and athletic staggered pitch without hurting 8-way yaw.
            double widen = 0.38 * crouchBlend;
            pose.lx += widen;
            pose.rx -= widen;
            pose.ly += 0.35 * crouchBlend;
            pose.ry += 0.55 * crouchBlend;
            pose.lz -= 0.55 * crouchBlend;
            pose.rz += 0.30 * crouchBlend;
            pose.lRotX -= 3.5 * crouchBlend;
            pose.rRotX += 6.5 * crouchBlend;
            pose.lRotZ -= 2.8 * crouchBlend;
            pose.rRotZ += 2.8 * crouchBlend;
        } else {
            pose.scale(amp, amp);
        }
    }

    private static void blendIntoActivePose(PlayerLegState state, double alpha, double strideAlpha) {
        if (state.activeWeight <= 1.0E-4) {
            state.smoothedPose.copyFrom(state.targetPose);
            if (alpha > 0.0) {
                state.activeWeight = Math.min(1.0, alpha);
            } else {
                state.activeWeight = 0.0;
            }
        } else if (alpha > 0.0) {
            state.smoothedPose.dampTowards(state.targetPose, alpha, strideAlpha);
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
