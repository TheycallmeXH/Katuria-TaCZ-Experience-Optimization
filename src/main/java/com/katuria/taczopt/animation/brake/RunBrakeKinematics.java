package com.katuria.taczopt.animation.brake;

import com.katuria.taczopt.animation.legs.LegMotion;
import com.katuria.taczopt.animation.legs.LegMovementKinematics;
import com.katuria.taczopt.animation.legs.LegPose;

/**
 * Pure, Minecraft-independent state machine and frame-rate-independent blending engine for
 * Tactical Running Brake (跑步急停).
 * <p>
 * Guarantees:
 * <ul>
 *   <li>Only triggers a brake when stopping cleanly on the ground from a sustained sprint
 *       (never triggers on Sprint -&gt; ParCool Slide/Roll/Dodge/Vault/Dive/Crawl, Jump, Crouch, or ADS).</li>
 *   <li>Instantly interrupts brake on renewed movement intent, sprint resume, ADS, or blocking
 *       parkour/environmental actions, emitting {@link NetworkEvent#CANCEL} for multiplayer sync.</li>
 *   <li>Blends continuously from the exact active leg pose into the brake curve and smoothly decays
 *       root lean back to neutral with zero per-frame allocations.</li>
 * </ul>
 */
public final class RunBrakeKinematics {
    public static final double POSITION_IDLE_EPSILON = 0.001;
    public static final double RUN_MIN_SPEED = 0.035;
    public static final double MAX_VALID_TICK_DISPLACEMENT = 1.25;
    public static final int STATIONARY_CONFIRM_TICKS = 2;
    public static final double MAX_RENDER_DT_SECONDS = 0.05;
    public static final double TICK_DT_SECONDS = 0.05;

    public static final int MODE_START_LEFT = 0;
    public static final int MODE_START_RIGHT = 1;
    public static final int MODE_CANCEL = 2;

    public static boolean isValidMode(int mode) {
        return mode >= MODE_START_LEFT && mode <= MODE_CANCEL;
    }

    private RunBrakeKinematics() {
    }

    public enum Phase {
        IDLE,
        SPRINTING,
        BRAKING
    }

    public enum BrakeFoot {
        NONE,
        LEFT,
        RIGHT
    }

    public enum NetworkEvent {
        NONE,
        START_LEFT,
        START_RIGHT,
        CANCEL
    }

    public static final class Tuning {
        public boolean enabled;
        public boolean onlyWhenHoldingGun;
        public boolean enableVanillaSprint = true;
        public boolean enableParCoolFastRun = true;
        public boolean enableRootLean;
        public double brakeDurationSeconds;
        public double minSprintSecondsForBrake;
        public double brakeIntensity;
        public double entryBlendSeconds;
        public double exitBlendSeconds;

        public Tuning(
                boolean enabled,
                boolean onlyWhenHoldingGun,
                boolean enableRootLean,
                double brakeDurationSeconds,
                double minSprintSecondsForBrake,
                double brakeIntensity,
                double entryBlendSeconds,
                double exitBlendSeconds
        ) {
            this.enabled = enabled;
            this.onlyWhenHoldingGun = onlyWhenHoldingGun;
            this.enableRootLean = enableRootLean;
            this.brakeDurationSeconds = brakeDurationSeconds;
            this.minSprintSecondsForBrake = minSprintSecondsForBrake;
            this.brakeIntensity = brakeIntensity;
            this.entryBlendSeconds = entryBlendSeconds;
            this.exitBlendSeconds = exitBlendSeconds;
        }

        public static Tuning defaults() {
            return new Tuning(true, false, true, 0.62, 0.18, 1.00, 0.08, 0.14);
        }

        public boolean allowsSprint(boolean parcool) {
            return parcool ? enableParCoolFastRun : enableVanillaSprint;
        }
    }

    public static final class ContextFlags extends LegMovementKinematics.ContextFlags {
        public boolean localPlayer = true;
        public boolean hasMovementIntent;
        public boolean aiming;
        public boolean parcoolCancellingSetupRotations;

        @Override
        public void resetDefaults() {
            super.resetDefaults();
            this.localPlayer = true;
            this.hasMovementIntent = false;
            this.aiming = false;
            this.parcoolCancellingSetupRotations = false;
        }
    }

    public static final class PlayerBrakeState {
        public final long entityUuidMost;
        public final long entityUuidLeast;

        private boolean positionInitialized;
        private double lastX;
        private double lastZ;
        private float lastYaw;
        private double tickSpeed;
        private int stationaryTicks;
        private double smoothedYawRate;

        private Phase phase = Phase.IDLE;
        private BrakeFoot brakeFoot = BrakeFoot.NONE;
        private double sustainedSprintSeconds;
        private boolean parcoolSprint;
        private boolean hasEntryLegs;
        private int brakeTicks;
        private double brakeProgress;
        private double entryBlendProgress = 1.0;
        private double legOverrideWeight;
        private double rootWeight;
        private boolean brakeSawStationary;
        private int brakeResumeMovingTicks;
        private boolean syncedCancelRequested;

        // Cached foot-forward sign from active sprint leg kinematics (leftLeg.z >= rightLeg.z -> LEFT)
        private boolean lastSprintLeftTrailing;
        private long lastRenderNanos;

        // Reusable zero-allocation pose buffers
        private final RunBrakePose entryPose = new RunBrakePose();
        private final RunBrakePose targetPose = new RunBrakePose();
        private final RunBrakePose currentPose = new RunBrakePose();

        public PlayerBrakeState(long uuidMost, long uuidLeast, double initialX, double initialZ, float initialYaw) {
            this.entityUuidMost = uuidMost;
            this.entityUuidLeast = uuidLeast;
            this.lastX = initialX;
            this.lastZ = initialZ;
            this.lastYaw = initialYaw;
            this.positionInitialized = true;
        }

        public boolean matchesUuid(long most, long least) {
            return this.entityUuidMost == most && this.entityUuidLeast == least;
        }

        public void recordTickKinematics(double x, double z, float yawDeg) {
            if (!Double.isFinite(x) || !Double.isFinite(z)) {
                return;
            }
            if (!this.positionInitialized) {
                this.lastX = x;
                this.lastZ = z;
                this.lastYaw = yawDeg;
                this.positionInitialized = true;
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
                this.tickSpeed = 0.0;
                this.stationaryTicks = STATIONARY_CONFIRM_TICKS;
            } else if (speed < POSITION_IDLE_EPSILON) {
                this.tickSpeed = speed;
                this.stationaryTicks = Math.min(STATIONARY_CONFIRM_TICKS + 1, this.stationaryTicks + 1);
            } else {
                this.tickSpeed = speed;
                this.stationaryTicks = 0;
            }

            if (Float.isFinite(yawDeg)) {
                double yawDelta = LegMotion.wrapDegrees(yawDeg - this.lastYaw);
                this.lastYaw = yawDeg;
                this.smoothedYawRate = this.smoothedYawRate * 0.65 + yawDelta * 0.35;
            }
        }

        public void captureActiveLegPose(LegPose activeLegs) {
            if (activeLegs != null) {
                this.currentPose.legs.copyFrom(activeLegs);
                this.lastSprintLeftTrailing = activeLegs.lz >= activeLegs.rz;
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
            long delta = nowNanos - this.lastRenderNanos;
            this.lastRenderNanos = nowNanos;
            if (delta <= 0L) {
                return 0.0;
            }
            return Math.min(MAX_RENDER_DT_SECONDS, delta * 1.0E-9);
        }

        public void resetAll() {
            this.phase = Phase.IDLE;
            this.brakeFoot = BrakeFoot.NONE;
            this.sustainedSprintSeconds = 0.0;
            this.parcoolSprint = false;
            this.hasEntryLegs = false;
            this.brakeTicks = 0;
            this.brakeProgress = 0.0;
            this.entryBlendProgress = 1.0;
            this.legOverrideWeight = 0.0;
            this.rootWeight = 0.0;
            this.brakeSawStationary = false;
            this.brakeResumeMovingTicks = 0;
            this.syncedCancelRequested = false;
            this.smoothedYawRate *= 0.5;
            this.currentPose.setZero();
            this.targetPose.setZero();
            this.entryPose.setZero();
        }

        public Phase phase() {
            return this.phase;
        }

        public boolean parcoolSprint() {
            return this.parcoolSprint;
        }

        public BrakeFoot brakeFoot() {
            return this.brakeFoot;
        }

        public double brakeProgress() {
            return this.brakeProgress;
        }

        public double legOverrideWeight() {
            return this.legOverrideWeight;
        }

        public double rootWeight() {
            return this.rootWeight;
        }

        public double sustainedSprintSeconds() {
            return this.sustainedSprintSeconds;
        }

        public double smoothedYawRate() {
            return this.smoothedYawRate;
        }

        public RunBrakePose currentPose() {
            return this.currentPose;
        }
    }

    /**
     * Checks whether the base environment/posture allows sprint/brake tracking.
     * Any blocking ParCool action, airborne jump, crouch, prone/crawl, swim, climb, ride, or
     * weapon-unequip immediately disqualifies the brake state so invalid transitions never fire a brake.
     */
    public static boolean isBaseContextAllowed(ContextFlags ctx, Tuning tuning) {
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
        if (!ctx.onGround || ctx.crouching) {
            return false;
        }
        if (ctx.parcoolBlocking || ctx.taczTweaksSliding) {
            return false;
        }
        if (tuning.onlyWhenHoldingGun && !ctx.holdingGun) {
            return false;
        }
        return true;
    }

    /**
     * Advances the discrete 20 Hz state machine on each client tick.
     * Returns any optional multiplayer sync event to emit (for the local player only).
     */
    public static NetworkEvent updateTick(
            PlayerBrakeState state,
            ContextFlags ctx,
            Tuning tuning,
            LegPose latestLegPose
    ) {
        if (latestLegPose != null && state.phase != Phase.BRAKING) {
            state.captureActiveLegPose(latestLegPose);
        }

        if (!isBaseContextAllowed(ctx, tuning)) {
            NetworkEvent cancelEvent = (ctx != null && ctx.localPlayer && state.phase == Phase.BRAKING)
                    ? NetworkEvent.CANCEL
                    : NetworkEvent.NONE;
            state.resetAll();
            return cancelEvent;
        }

        boolean movingFast = state.tickSpeed >= RUN_MIN_SPEED;
        boolean recentlySprinting = state.phase == Phase.SPRINTING && state.stationaryTicks < STATIONARY_CONFIRM_TICKS;
        boolean running = (ctx.sprinting || ctx.parcoolFastRunning) && (movingFast || recentlySprinting)
                && !ctx.aiming && (!ctx.localPlayer || ctx.hasMovementIntent);
        boolean activeSprint = running && tuning.allowsSprint(ctx.parcoolFastRunning);

        // Handle active BRAKING state
        if (state.phase == Phase.BRAKING) {
            boolean syncedCancel = state.syncedCancelRequested;
            if (syncedCancel || !tuning.allowsSprint(state.parcoolSprint) || shouldInterruptBrake(state, ctx, movingFast)) {
                state.syncedCancelRequested = false;
                NetworkEvent event = (ctx.localPlayer && !syncedCancel)
                        ? NetworkEvent.CANCEL
                        : NetworkEvent.NONE;
                if (activeSprint) {
                    enterSprinting(state, ctx.parcoolFastRunning);
                } else {
                    exitBrakeSmoothly(state);
                }
                return event;
            }
            // First-person and culled players may never receive setupAnim.
            if (++state.brakeTicks * TICK_DT_SECONDS >= tuning.brakeDurationSeconds + TICK_DT_SECONDS) {
                state.resetAll();
            }
            return NetworkEvent.NONE;
        }

        // Handle SPRINTING state
        if (activeSprint) {
            if (state.phase != Phase.SPRINTING) {
                enterSprinting(state, ctx.parcoolFastRunning);
            }
            state.parcoolSprint = ctx.parcoolFastRunning;
            state.sustainedSprintSeconds = Math.min(10.0, state.sustainedSprintSeconds + TICK_DT_SECONDS);
            return NetworkEvent.NONE;
        }

        // Exiting SPRINTING -> check whether to trigger BRAKING
        if (state.phase == Phase.SPRINTING) {
            boolean qualifiedSprint = state.sustainedSprintSeconds >= Math.max(0.0, tuning.minSprintSecondsForBrake);
            if (qualifiedSprint && !running && tuning.allowsSprint(state.parcoolSprint)
                    && !ctx.aiming && shouldBeginBrake(state, ctx)) {
                BrakeFoot foot = state.lastSprintLeftTrailing ? BrakeFoot.LEFT : BrakeFoot.RIGHT;
                beginBrakeInternal(state, foot, latestLegPose != null);
                if (ctx.localPlayer) {
                    return foot == BrakeFoot.LEFT ? NetworkEvent.START_LEFT : NetworkEvent.START_RIGHT;
                }
                return NetworkEvent.NONE;
            }
            state.phase = Phase.IDLE;
            state.sustainedSprintSeconds = 0.0;
            return NetworkEvent.NONE;
        }

        state.sustainedSprintSeconds = 0.0;
        return NetworkEvent.NONE;
    }

    /**
     * Applies a remote player's synced brake event ({@code 0=START_LEFT}, {@code 1=START_RIGHT}, {@code 2=CANCEL}).
     */
    public static void applyRemoteBrakeSync(
            PlayerBrakeState state,
            int mode,
            ContextFlags ctx,
            Tuning tuning,
            LegPose latestLegPose
    ) {
        if (state == null) {
            return;
        }
        if (mode == MODE_CANCEL) {
            if (state.phase == Phase.BRAKING) {
                state.syncedCancelRequested = true;
            }
            return;
        }
        if (!isBaseContextAllowed(ctx, tuning) || ctx.aiming || !tuning.allowsSprint(ctx.parcoolFastRunning)) {
            return;
        }
        if (latestLegPose != null) {
            state.captureActiveLegPose(latestLegPose);
        }
        BrakeFoot foot = mode == MODE_START_LEFT ? BrakeFoot.LEFT
                : (mode == MODE_START_RIGHT ? BrakeFoot.RIGHT : BrakeFoot.NONE);
        if (foot == BrakeFoot.NONE) {
            return;
        }
        state.parcoolSprint = ctx.parcoolFastRunning;
        beginBrakeInternal(state, foot, latestLegPose != null);
    }

    /**
     * Advances frame-rate-independent brake progression, entry/exit pose blending, and sprint/brake root lean.
     */
    public static void updateRenderFrame(
            PlayerBrakeState state,
            ContextFlags ctx,
            Tuning tuning,
            double sprintPhase,
            double relativeAngleDeg,
            double dtSeconds
    ) {
        if (!isBaseContextAllowed(ctx, tuning)) {
            // Leave the transition to updateTick so a local interruption still sends CANCEL.
            state.legOverrideWeight = 0.0;
            state.rootWeight = 0.0;
            return;
        }

        double clampedDt = Math.max(0.0, Math.min(MAX_RENDER_DT_SECONDS, dtSeconds));
        double intensity = Math.max(0.1, tuning.brakeIntensity);
        double exitAlpha = LegMovementKinematics.computeDampingAlpha(clampedDt, tuning.exitBlendSeconds);

        if (state.phase == Phase.BRAKING) {
            double duration = Math.max(0.20, tuning.brakeDurationSeconds);
            // Tick time catches up culled entities and frames slower than the render delta cap.
            double elapsed = Math.max(state.brakeProgress * duration + clampedDt, state.brakeTicks * TICK_DT_SECONDS);
            state.brakeProgress = Math.min(1.0, elapsed / duration);
            state.entryBlendProgress = Math.min(1.0, elapsed / Math.max(0.02, tuning.entryBlendSeconds));

            RunBrakeMotionLibrary.sampleBrakeInto(state.brakeFoot, state.brakeProgress, state.targetPose);
            scaleBrakePose(state.targetPose, intensity);

            double blendT = smoothstep(state.entryBlendProgress);
            if (blendT < 0.999) {
                state.currentPose.setLerp(state.entryPose, state.targetPose, blendT);
            } else {
                state.currentPose.copyFrom(state.targetPose);
            }

            // Smoothly taper override weight down over the final 12% so handoff to GUN_IDLE is seamless
            double tailFade = (1.0 - state.brakeProgress) / (state.hasEntryLegs ? 0.12 : 0.35);
            // When vanilla/ParCool owns the legs, fade in from the live model, not a zero pose.
            if (!state.hasEntryLegs) {
                state.currentPose.legs.copyFrom(state.targetPose.legs);
            }
            state.legOverrideWeight = smoothstep(tailFade) * (state.hasEntryLegs ? 1.0 : blendT);
            state.rootWeight = tuning.enableRootLean && !ctx.parcoolCancellingSetupRotations ? 1.0 : 0.0;

            if (state.brakeProgress >= 1.0) {
                state.phase = Phase.IDLE;
                state.brakeFoot = BrakeFoot.NONE;
                state.legOverrideWeight = 0.0;
            }
            return;
        }

        state.legOverrideWeight = 0.0;

        // Only apply sprint-phase root lean while holding a TaCZ firearm so unarmed sprinting/FastRun
        // stays 100% native to vanilla/ParCool/other animation mods, while Phase.BRAKING still works globally.
        if (state.phase == Phase.SPRINTING && ctx.holdingGun && tuning.enableRootLean && !ctx.parcoolCancellingSetupRotations) {
            RunBrakeMotionLibrary.sampleSprintRootInto(
                    sprintPhase,
                    state.smoothedYawRate,
                    relativeAngleDeg,
                    state.targetPose
            );
            double sprintAlpha = LegMovementKinematics.computeDampingAlpha(clampedDt, 0.10);
            state.currentPose.dampRootTowards(
                    state.targetPose.rootX * intensity,
                    state.targetPose.rootY * intensity,
                    state.targetPose.rootZ * intensity,
                    state.targetPose.rootRotX * intensity,
                    state.targetPose.rootRotY * intensity,
                    state.targetPose.rootRotZ * intensity,
                    sprintAlpha
            );
            state.rootWeight += (1.0 - state.rootWeight) * sprintAlpha;
            if (state.rootWeight > 0.999) {
                state.rootWeight = 1.0;
            }
            return;
        }

        // Smooth root lean exit back to 0
        if (state.rootWeight > 1.0E-4 || !state.currentPose.isRootApproximatelyZero(1.0E-4)) {
            if (clampedDt > 0.0) {
                state.currentPose.dampRootTowards(0.0, 0.0, 0.0, 0.0, 0.0, 0.0, exitAlpha);
                state.rootWeight += (0.0 - state.rootWeight) * exitAlpha;
                if (state.rootWeight < 1.0E-3 && state.currentPose.isRootApproximatelyZero(1.0E-3)) {
                    state.rootWeight = 0.0;
                    state.currentPose.setRootZero();
                }
            }
        }
    }

    private static void enterSprinting(PlayerBrakeState state, boolean parcool) {
        state.phase = Phase.SPRINTING;
        state.parcoolSprint = parcool;
        state.brakeFoot = BrakeFoot.NONE;
        state.brakeProgress = 0.0;
        state.legOverrideWeight = 0.0;
        state.brakeSawStationary = false;
        state.brakeResumeMovingTicks = 0;
        state.syncedCancelRequested = false;
    }

    private static void beginBrakeInternal(PlayerBrakeState state, BrakeFoot foot, boolean hasEntryLegs) {
        state.entryPose.copyFrom(state.currentPose);
        state.hasEntryLegs = hasEntryLegs;
        state.brakeTicks = 0;
        state.lastRenderNanos = 0L;
        state.phase = Phase.BRAKING;
        state.brakeFoot = foot;
        state.brakeProgress = 0.0;
        state.entryBlendProgress = 0.0;
        state.legOverrideWeight = hasEntryLegs ? 1.0 : 0.0;
        state.sustainedSprintSeconds = 0.0;
        state.syncedCancelRequested = false;
        state.brakeSawStationary = state.stationaryTicks > 0 || state.tickSpeed <= POSITION_IDLE_EPSILON;
        state.brakeResumeMovingTicks = 0;
    }

    private static void exitBrakeSmoothly(PlayerBrakeState state) {
        state.phase = Phase.IDLE;
        state.brakeFoot = BrakeFoot.NONE;
        state.brakeProgress = 0.0;
        state.legOverrideWeight = 0.0;
        state.sustainedSprintSeconds = 0.0;
        state.brakeSawStationary = false;
        state.brakeResumeMovingTicks = 0;
    }

    private static boolean shouldBeginBrake(PlayerBrakeState state, ContextFlags ctx) {
        if (ctx.localPlayer) {
            return !ctx.hasMovementIntent;
        }
        return state.stationaryTicks > 0 || state.tickSpeed <= POSITION_IDLE_EPSILON;
    }

    private static boolean shouldInterruptBrake(PlayerBrakeState state, ContextFlags ctx, boolean movingFast) {
        if (ctx.aiming) {
            return true;
        }
        if (ctx.localPlayer) {
            return ctx.hasMovementIntent;
        }
        if (!movingFast) {
            state.brakeSawStationary = true;
            state.brakeResumeMovingTicks = 0;
            return false;
        }
        if (ctx.sprinting) {
            return true;
        }
        if (!state.brakeSawStationary) {
            return false;
        }
        state.brakeResumeMovingTicks++;
        return state.brakeResumeMovingTicks >= 2;
    }

    private static void scaleBrakePose(RunBrakePose pose, double intensity) {
        if (Math.abs(intensity - 1.0) <= 1.0E-4) {
            return;
        }
        // Keep leg stance grounded near GUN_IDLE while scaling dynamic displacement & root pitch
        pose.rootX *= intensity;
        pose.rootY *= intensity;
        pose.rootZ *= intensity;
        pose.rootRotX *= intensity;
        pose.rootRotY *= intensity;
        pose.rootRotZ *= intensity;
        double legScale = 0.65 + 0.35 * intensity;
        pose.legs.scale(legScale, legScale);
    }

    private static double smoothstep(double t) {
        double c = Math.max(0.0, Math.min(1.0, t));
        return c * c * (3.0 - 2.0 * c);
    }
}
