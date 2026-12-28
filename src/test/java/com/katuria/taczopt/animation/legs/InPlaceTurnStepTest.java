package com.katuria.taczopt.animation.legs;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.joml.Matrix3f;
import org.junit.jupiter.api.Test;

class InPlaceTurnStepTest {

    private static final double DT_60 = 1.0 / 60.0;

    @Test
    void sustainedSpinCarriesSubframeTimeAcrossFootfalls() {
        var tuning = LegMovementKinematics.Tuning.defaults();
        var ctx = new LegMovementKinematics.ContextFlags();
        for (int fps : new int[]{30, 60, 144, 240}) {
            var state = settledStationaryState(ctx, tuning, 0.0);
            for (int frame = 1; frame <= fps * 10; frame++) {
                double yaw = LegMotion.wrapDegrees(frame * 360.0 / fps);
                LegMovementKinematics.updateRenderFrame(state, ctx, tuning, yaw, 1.0 / fps);
            }
            double steps = state.turnStepCount() - 1 + state.turnStepProgress();
            assertEquals(58.25, steps, 0.15, "Ten seconds at 360°/s, " + fps + " FPS");
        }
    }

    @Test
    void tickHeadingIgnoresTemporaryModelYawAndInterpolatesAcrossWrap() {
        var tuning = LegMovementKinematics.Tuning.defaults();
        var ctx = new LegMovementKinematics.ContextFlags();
        var state = settledStationaryState(ctx, tuning, 175.0);
        state.recordTickBodyYaw(175.0);
        for (int i = 0; i < 20; i++) {
            double yaw = state.turnBodyYaw(i / 20.0);
            LegMovementKinematics.updateRenderFrame(state, ctx, tuning, 90.0, yaw, DT_60);
            LegMovementKinematics.updateRenderFrame(state, ctx, tuning, -90.0, yaw, 0.0001);
        }
        assertEquals(0, state.turnStepCount());
        assertEquals(0.0, state.turnYawAccumulatorDeg());

        state.recordTickBodyYaw(-155.0);
        for (int i = 1; i <= 3; i++) {
            LegMovementKinematics.updateRenderFrame(state, ctx, tuning, 90.0, state.turnBodyYaw(i / 3.0), DT_60);
        }
        assertEquals(1, state.turnStepCount());
        assertEquals(1, state.turnStepDirection());
        // Walking still tracks the rendered model's torso, not the turn-only tick heading.
        state.recordTickPosition(0.0, 0.12);
        LegMovementKinematics.updateRenderFrame(state, ctx, tuning, 0.0, state.turnBodyYaw(1.0), DT_60);
        assertEquals(LegMotion.WALK_FORWARD, state.dominantMotion());
    }

    @Test
    void invalidYawTeleportAndRenderGapRebaseWithoutPhantomStep() {
        var tuning = LegMovementKinematics.Tuning.defaults();
        var ctx = new LegMovementKinematics.ContextFlags();
        for (int mode = 0; mode < 3; mode++) {
            var state = settledStationaryState(ctx, tuning, 0.0);
            LegMovementKinematics.updateRenderFrame(state, ctx, tuning, 40.0, DT_60);
            assertTrue(state.isTurnStepActive());
            switch (mode) {
                case 0 -> LegMovementKinematics.updateRenderFrame(state, ctx, tuning, Double.NaN, DT_60);
                case 1 -> {
                    state.recordTickBodyYaw(40.0);
                    state.recordTickPosition(50, 50);
                    state.recordTickBodyYaw(-95.0);
                    assertEquals(-95.0, state.turnBodyYaw(0));
                }
                case 2 -> {
                    state.computeRenderDeltaSeconds(1_000_000_000L, false);
                    state.computeRenderDeltaSeconds(2_000_000_000L, false);
                }
            }
            LegMovementKinematics.updateRenderFrame(state, ctx, tuning, -95.0, DT_60);
            assertFalse(state.isTurnStepActive());
            assertEquals(0, state.turnYawAccumulatorDeg());
            assertEquals(1, state.turnStepCount());
        }
    }

    @Test
    void positiveAndNegativeHalfTurnsRetainTheirDirection() {
        var tuning = LegMovementKinematics.Tuning.defaults();
        var ctx = new LegMovementKinematics.ContextFlags();
        for (int sign : new int[]{-1, 1}) {
            var state = settledStationaryState(ctx, tuning, 0.0);
            LegMovementKinematics.updateRenderFrame(state, ctx, tuning, sign * 180, DT_60);
            assertEquals(sign, state.turnStepDirection());
        }
    }

    @Test
    void zeroTimePassCannotSeedTheNextStepAndDriftingIsNotStationary() {
        var tuning = LegMovementKinematics.Tuning.defaults();
        var ctx = new LegMovementKinematics.ContextFlags();
        var state = settledStationaryState(ctx, tuning, 0.0);
        LegMovementKinematics.updateRenderFrame(state, ctx, tuning, 100, 0.0);
        LegMovementKinematics.updateRenderFrame(state, ctx, tuning, 0, DT_60);
        assertEquals(0, state.turnStepCount());
        for (int tick = 1; tick <= 20; tick++) {
            state.recordTickPosition(0, 0.0015 * tick);
            LegMovementKinematics.updateRenderFrame(state, ctx, tuning, tick * 10, 0.05);
        }
        assertEquals(0, state.turnStepCount());
    }

    private static LegMovementKinematics.PlayerLegState settledStationaryState(
            LegMovementKinematics.ContextFlags ctx,
            LegMovementKinematics.Tuning tuning,
            double initialYawDeg
    ) {
        LegMovementKinematics.PlayerLegState state =
                new LegMovementKinematics.PlayerLegState(1L, 2L, 0, 0.0, 0.0);
        state.recordTickPosition(0.0, 0.0);
        state.recordTickPosition(0.0, 0.0);
        for (int f = 0; f < 40; f++) {
            LegMovementKinematics.updateRenderFrame(state, ctx, tuning, initialYawDeg, DT_60);
        }
        assertEquals(0, state.turnStepCount(), "Settling at constant yaw must not trigger a turn step");
        assertFalse(state.isTurnStepActive());
        return state;
    }

    @Test
    void wrapAroundAcrossPlusMinus180UsesShortestArc() {
        LegMovementKinematics.Tuning tuning = LegMovementKinematics.Tuning.defaults();
        LegMovementKinematics.ContextFlags ctx = new LegMovementKinematics.ContextFlags();

        // Crossing +175 -> -175 is +10 deg (right turn), NOT -350 deg
        LegMovementKinematics.PlayerLegState rightWrap = settledStationaryState(ctx, tuning, 175.0);
        LegMovementKinematics.updateRenderFrame(rightWrap, ctx, tuning, -175.0, DT_60);
        assertEquals(10.0, rightWrap.turnYawAccumulatorDeg(), 1.0E-4);
        assertFalse(rightWrap.isTurnStepActive(), "+10 deg across ±180 must not trigger a 30 deg step");
        assertEquals(0, rightWrap.turnStepCount());

        // Continue turning right to -155 (+30 deg total from 175) -> triggers right turn step (+1)
        LegMovementKinematics.updateRenderFrame(rightWrap, ctx, tuning, -165.0, DT_60);
        LegMovementKinematics.updateRenderFrame(rightWrap, ctx, tuning, -155.0, DT_60);
        assertTrue(rightWrap.isTurnStepActive());
        assertEquals(1, rightWrap.turnStepDirection());
        assertEquals(1, rightWrap.turnStepCount());

        // Crossing -175 -> +175 is -10 deg (left turn), NOT +350 deg
        LegMovementKinematics.PlayerLegState leftWrap = settledStationaryState(ctx, tuning, -175.0);
        LegMovementKinematics.updateRenderFrame(leftWrap, ctx, tuning, 175.0, DT_60);
        assertEquals(-10.0, leftWrap.turnYawAccumulatorDeg(), 1.0E-4);
        assertFalse(leftWrap.isTurnStepActive());
        assertEquals(0, leftWrap.turnStepCount());
    }

    @Test
    void triggersAtConfigurableThresholdAndAlternatesLeftRightFeet() {
        LegMovementKinematics.Tuning tuning = LegMovementKinematics.Tuning.defaults();
        tuning.turnStepThresholdDeg = 30.0;
        LegMovementKinematics.ContextFlags ctx = new LegMovementKinematics.ContextFlags();
        LegMovementKinematics.PlayerLegState state = settledStationaryState(ctx, tuning, 0.0);

        // Turn 28 deg right (below 30 deg threshold) -> no trigger
        double yaw = 0.0;
        for (int f = 0; f < 28; f++) {
            yaw += 1.0; // 60 deg/s
            LegMovementKinematics.updateRenderFrame(state, ctx, tuning, yaw, DT_60);
        }
        assertEquals(0, state.turnStepCount(), "28 deg must remain below 30 deg threshold");
        assertFalse(state.isTurnStepActive());

        // Push past 30 deg -> triggers Step 1 (right foot for right turn)
        yaw += 3.0;
        LegMovementKinematics.updateRenderFrame(state, ctx, tuning, yaw, DT_60);
        assertEquals(1, state.turnStepCount());
        assertTrue(state.isTurnStepActive());
        assertEquals(1, state.turnStepDirection());
        boolean firstFoot = state.isTurnStepLeftFoot();

        // Keep turning steadily to collect several steps and verify strict alternation
        List<Boolean> footSequence = new ArrayList<>();
        footSequence.add(firstFoot);
        int lastCount = state.turnStepCount();
        for (int f = 0; f < 180; f++) {
            yaw = LegMotion.wrapDegrees(yaw + 2.0); // 120 deg/s
            LegMovementKinematics.updateRenderFrame(state, ctx, tuning, yaw, DT_60);
            if (state.turnStepCount() != lastCount) {
                lastCount = state.turnStepCount();
                footSequence.add(state.isTurnStepLeftFoot());
            }
        }

        assertTrue(footSequence.size() >= 5, "Expected at least 5 steps, got " + footSequence.size());
        for (int i = 1; i < footSequence.size(); i++) {
            assertEquals(!footSequence.get(i - 1), footSequence.get(i),
                    "Feet must alternate strictly on step " + i + ": " + footSequence);
        }
    }

    @Test
    void rejectsMicroJitterSubDeadzoneDriftAndConstantBodyYaw() {
        LegMovementKinematics.Tuning tuning = LegMovementKinematics.Tuning.defaults();
        LegMovementKinematics.ContextFlags ctx = new LegMovementKinematics.ContextFlags();

        // 1. Oscillating mouse wiggle (+/- 3 deg every frame)
        LegMovementKinematics.PlayerLegState wiggle = settledStationaryState(ctx, tuning, 0.0);
        for (int f = 0; f < 180; f++) {
            double yaw = (f % 2 == 0) ? 3.0 : -3.0;
            LegMovementKinematics.updateRenderFrame(wiggle, ctx, tuning, yaw, DT_60);
        }
        assertEquals(0, wiggle.turnStepCount(), "Oscillating micro-jitter must never trigger turn steps");
        assertFalse(wiggle.isTurnStepActive());

        // 2. Sub-deadzone slow drift (3 deg/s < 8 deg/s deadzone) for 15 seconds (45 deg total)
        LegMovementKinematics.PlayerLegState drift = settledStationaryState(ctx, tuning, 0.0);
        double driftYaw = 0.0;
        for (int f = 0; f < 900; f++) {
            driftYaw += 3.0 * DT_60;
            LegMovementKinematics.updateRenderFrame(drift, ctx, tuning, driftYaw, DT_60);
        }
        assertEquals(0, drift.turnStepCount(), "Sub-deadzone drift must not accumulate into a step");

        // 3. Intermittent small nudges (+12 deg) separated by 1s pauses decay cleanly
        LegMovementKinematics.PlayerLegState nudges = settledStationaryState(ctx, tuning, 0.0);
        double nudgeYaw = 0.0;
        for (int burst = 0; burst < 4; burst++) {
            for (int f = 0; f < 12; f++) {
                nudgeYaw += 1.0;
                LegMovementKinematics.updateRenderFrame(nudges, ctx, tuning, nudgeYaw, DT_60);
            }
            for (int f = 0; f < 60; f++) {
                LegMovementKinematics.updateRenderFrame(nudges, ctx, tuning, nudgeYaw, DT_60);
            }
        }
        assertEquals(0, nudges.turnStepCount(), "Decayed intermittent small nudges must not trigger a step");

        // 4. Constant body yaw (e.g. independent head/camera rotation or Q/E peek where yBodyRot stays fixed)
        LegMovementKinematics.PlayerLegState headOnly = settledStationaryState(ctx, tuning, 42.0);
        for (int f = 0; f < 120; f++) {
            LegMovementKinematics.updateRenderFrame(headOnly, ctx, tuning, 42.0, DT_60);
        }
        assertEquals(0, headOnly.turnStepCount());
        assertFalse(headOnly.isTurnStepActive());
    }

    @Test
    void supportsSlowTurnFast180SnapAndContinuous360Spin() {
        LegMovementKinematics.Tuning tuning = LegMovementKinematics.Tuning.defaults();
        LegMovementKinematics.ContextFlags ctx = new LegMovementKinematics.ContextFlags();

        // 1. Slow left turn: 30 deg/s for 4 seconds = -120 deg -> alternates feet cleanly
        LegMovementKinematics.PlayerLegState slow = settledStationaryState(ctx, tuning, 0.0);
        double slowYaw = 0.0;
        List<Boolean> slowFeet = new ArrayList<>();
        int lastSlowCount = 0;
        for (int f = 0; f < 240; f++) {
            slowYaw = LegMotion.wrapDegrees(slowYaw - 30.0 * DT_60);
            LegMovementKinematics.updateRenderFrame(slow, ctx, tuning, slowYaw, DT_60);
            if (slow.turnStepCount() != lastSlowCount) {
                lastSlowCount = slow.turnStepCount();
                slowFeet.add(slow.isTurnStepLeftFoot());
                assertEquals(-1, slow.turnStepDirection());
            }
        }
        assertTrue(slowFeet.size() >= 3, "Expected >= 3 steps on slow 120 deg turn, got " + slowFeet.size());
        for (int i = 1; i < slowFeet.size(); i++) {
            assertEquals(!slowFeet.get(i - 1), slowFeet.get(i), "Slow turn must alternate feet");
        }

        // 2. Fast 180 deg snap over 9 frames (0.15s), then settle
        LegMovementKinematics.PlayerLegState snap = settledStationaryState(ctx, tuning, 0.0);
        double snapYaw = 0.0;
        List<Boolean> snapFeet = new ArrayList<>();
        int lastSnapCount = 0;
        for (int f = 0; f < 9; f++) {
            snapYaw = LegMotion.wrapDegrees(snapYaw + 20.0);
            LegMovementKinematics.updateRenderFrame(snap, ctx, tuning, snapYaw, DT_60);
            if (snap.turnStepCount() != lastSnapCount) {
                lastSnapCount = snap.turnStepCount();
                snapFeet.add(snap.isTurnStepLeftFoot());
            }
        }
        for (int f = 0; f < 90; f++) {
            LegMovementKinematics.updateRenderFrame(snap, ctx, tuning, snapYaw, DT_60);
            if (snap.turnStepCount() != lastSnapCount) {
                lastSnapCount = snap.turnStepCount();
                snapFeet.add(snap.isTurnStepLeftFoot());
            }
        }
        assertTrue(snapFeet.size() >= 2 && snapFeet.size() <= 4,
                "Fast 180 snap should produce 2-4 compact steps, got " + snapFeet.size());
        for (int i = 1; i < snapFeet.size(); i++) {
            assertEquals(!snapFeet.get(i - 1), snapFeet.get(i), "Fast 180 snap must alternate feet");
        }
        assertFalse(snap.isTurnStepActive(), "Fast 180 snap must settle cleanly back to idle");

        // 3. Continuous 360+ deg spin (240 deg/s for 2.5s = 600 deg)
        LegMovementKinematics.PlayerLegState spin = settledStationaryState(ctx, tuning, 0.0);
        double spinYaw = 0.0;
        List<Boolean> spinFeet = new ArrayList<>();
        int lastSpinCount = 0;
        for (int f = 0; f < 150; f++) {
            spinYaw = LegMotion.wrapDegrees(spinYaw + 240.0 * DT_60);
            LegMovementKinematics.updateRenderFrame(spin, ctx, tuning, spinYaw, DT_60);
            if (spin.turnStepCount() != lastSpinCount) {
                lastSpinCount = spin.turnStepCount();
                spinFeet.add(spin.isTurnStepLeftFoot());
            }
        }
        assertTrue(spinFeet.size() >= 8, "Continuous spin should chain >= 8 steps, got " + spinFeet.size());
        for (int i = 1; i < spinFeet.size(); i++) {
            assertEquals(!spinFeet.get(i - 1), spinFeet.get(i), "Continuous spin must alternate feet");
        }
    }

    @Test
    void crouchTurnStepLiftsLowerThanStandingAndKeepsPivotFootGrounded() {
        LegMovementKinematics.Tuning tuning = LegMovementKinematics.Tuning.defaults();

        // Standing right turn (right foot steps, left foot pivots)
        LegMovementKinematics.ContextFlags standCtx = new LegMovementKinematics.ContextFlags();
        LegMovementKinematics.PlayerLegState standState = settledStationaryState(standCtx, tuning, 0.0);
        double standIdleRightY = standState.smoothedPose().ry;
        double standIdleLeftY = standState.smoothedPose().ly;

        double standMinRightDeltaY = 0.0;
        double standMinLeftDeltaY = 0.0;
        double yaw = 0.0;
        for (int f = 0; f < 30; f++) {
            if (f < 10) {
                yaw += 3.5; // 35 deg right -> triggers Step 1 (right foot)
            }
            LegMovementKinematics.updateRenderFrame(standState, standCtx, tuning, yaw, DT_60);
            if (standState.isTurnStepActive()) {
                standMinRightDeltaY = Math.min(standMinRightDeltaY, standState.smoothedPose().ry - standIdleRightY);
                standMinLeftDeltaY = Math.min(standMinLeftDeltaY, standState.smoothedPose().ly - standIdleLeftY);
            }
        }

        // Crouching right turn (right foot steps, left foot pivots)
        LegMovementKinematics.ContextFlags crouchCtx = new LegMovementKinematics.ContextFlags();
        crouchCtx.crouching = true;
        LegMovementKinematics.PlayerLegState crouchState = settledStationaryState(crouchCtx, tuning, 0.0);
        double crouchIdleRightY = crouchState.smoothedPose().ry;
        double crouchIdleLeftY = crouchState.smoothedPose().ly;

        double crouchMinRightDeltaY = 0.0;
        double crouchMinLeftDeltaY = 0.0;
        Matrix3f identityTorso = new Matrix3f();
        LegPose placed = new LegPose();
        yaw = 0.0;
        for (int f = 0; f < 30; f++) {
            if (f < 10) {
                yaw += 3.5;
            }
            LegMovementKinematics.updateRenderFrame(crouchState, crouchCtx, tuning, yaw, DT_60);
            if (crouchState.isTurnStepActive()) {
                crouchMinRightDeltaY = Math.min(crouchMinRightDeltaY, crouchState.smoothedPose().ry - crouchIdleRightY);
                crouchMinLeftDeltaY = Math.min(crouchMinLeftDeltaY, crouchState.smoothedPose().ly - crouchIdleLeftY);

                // Verify placeAtHips hip alignment stays intact during crouched turn step
                placed.copyFrom(crouchState.smoothedPose());
                placed.placeAtHips(true, 0.0F, 3.2F, 0.0F, identityTorso);
                assertTrue(Double.isFinite(placed.lx) && Double.isFinite(placed.ly) && Double.isFinite(placed.lz));
                assertTrue(placed.ly >= 12.0 && placed.ly <= 15.0,
                        "Crouch pivot hip Y drifted out of socket: " + placed.ly);
                assertTrue(placed.ry >= 12.0 && placed.ry <= 15.0,
                        "Crouch stepping hip Y drifted out of socket: " + placed.ry);
            }
        }

        // Both standing and crouch lift the stepping foot (-Y is up)
        assertTrue(standMinRightDeltaY < -0.7,
                "Expected visible standing step lift < -0.7 px, got " + standMinRightDeltaY);
        assertTrue(crouchMinRightDeltaY < -0.2,
                "Expected visible crouch step lift < -0.2 px, got " + crouchMinRightDeltaY);
        // Crouched step lifts strictly lower than standing step
        assertTrue(Math.abs(crouchMinRightDeltaY) < Math.abs(standMinRightDeltaY) * 0.65,
                "Expected crouch lift (" + crouchMinRightDeltaY + ") strictly lower than standing ("
                        + standMinRightDeltaY + ")");
        // Supporting (pivot) foot never lifts off the ground
        assertTrue(standMinLeftDeltaY >= -0.05,
                "Standing pivot foot must stay planted, got deltaY=" + standMinLeftDeltaY);
        assertTrue(crouchMinLeftDeltaY >= -0.15,
                "Crouch pivot foot must stay grounded, got deltaY=" + crouchMinLeftDeltaY);
    }

    @Test
    void transitionsSmoothlyWhenStartingToWalkOrTogglingCrouchMidTurn() {
        LegMovementKinematics.Tuning tuning = LegMovementKinematics.Tuning.defaults();

        // 1. Start walking mid-turn -> clears turn state and blends smoothly into walk pose
        LegMovementKinematics.ContextFlags ctx = new LegMovementKinematics.ContextFlags();
        LegMovementKinematics.PlayerLegState walkState = settledStationaryState(ctx, tuning, 0.0);
        double yaw = 0.0;
        for (int f = 0; f < 12; f++) {
            yaw += 3.5;
            LegMovementKinematics.updateRenderFrame(walkState, ctx, tuning, yaw, DT_60);
        }
        assertTrue(walkState.isTurnStepActive(), "Expected active turn step before walking");
        double preWalkRightPitch = walkState.smoothedPose().rRotX;

        walkState.recordTickPosition(0.0, 0.12);
        LegMovementKinematics.updateRenderFrame(walkState, ctx, tuning, yaw, DT_60);
        assertFalse(walkState.isTurnStepActive(), "Starting to walk must immediately exit turn step");
        assertEquals(LegMotion.WALK_FORWARD_LEFT, walkState.dominantMotion());
        double oneFrameWalkDelta = Math.abs(walkState.smoothedPose().rRotX - preWalkRightPitch);
        assertTrue(oneFrameWalkDelta < 12.0,
                "Expected smooth blend from turn step into walk, got 1-frame jump " + oneFrameWalkDelta);

        // 2. Toggle crouch mid-turn -> turn step continues smoothly while crouchBlend ramps
        ctx.resetDefaults();
        LegMovementKinematics.PlayerLegState crouchToggle = settledStationaryState(ctx, tuning, 0.0);
        yaw = 0.0;
        for (int f = 0; f < 12; f++) {
            yaw += 3.5;
            LegMovementKinematics.updateRenderFrame(crouchToggle, ctx, tuning, yaw, DT_60);
        }
        assertTrue(crouchToggle.isTurnStepActive());
        double preCrouchLeftPitch = crouchToggle.smoothedPose().lRotX;

        ctx.crouching = true;
        LegMovementKinematics.updateRenderFrame(crouchToggle, ctx, tuning, yaw, DT_60);
        assertTrue(crouchToggle.crouchBlend() > 0.05 && crouchToggle.crouchBlend() < 0.35,
                "Expected smooth crouchBlend ramp mid-turn, got " + crouchToggle.crouchBlend());
        double oneFrameCrouchDelta = Math.abs(crouchToggle.smoothedPose().lRotX - preCrouchLeftPitch);
        assertTrue(oneFrameCrouchDelta < 8.0,
                "Expected smooth pose blend when toggling crouch mid-turn, got jump " + oneFrameCrouchDelta);
    }

    @Test
    void exitsImmediatelyOnExcludedStatesAndBrakingAndConfigDisable() {
        LegMovementKinematics.Tuning tuning = LegMovementKinematics.Tuning.defaults();

        java.util.function.Supplier<LegMovementKinematics.PlayerLegState> midTurnState = () -> {
            LegMovementKinematics.ContextFlags c = new LegMovementKinematics.ContextFlags();
            LegMovementKinematics.PlayerLegState s = settledStationaryState(c, tuning, 0.0);
            double yaw = 0.0;
            for (int f = 0; f < 12; f++) {
                yaw += 3.5;
                LegMovementKinematics.updateRenderFrame(s, c, tuning, yaw, DT_60);
            }
            assertTrue(s.isTurnStepActive());
            return s;
        };

        // Prone, swim, riding, parkour, airborne, braking
        for (int mode = 0; mode < 6; mode++) {
            LegMovementKinematics.PlayerLegState s = midTurnState.get();
            LegMovementKinematics.ContextFlags ctx = new LegMovementKinematics.ContextFlags();
            switch (mode) {
                case 0 -> ctx.proneOrCrawling = true;
                case 1 -> ctx.swimming = true;
                case 2 -> ctx.riding = true;
                case 3 -> ctx.parcoolBlocking = true;
                case 4 -> ctx.onGround = false;
                case 5 -> ctx.braking = true;
            }
            LegMovementKinematics.updateRenderFrame(s, ctx, tuning, 42.0, DT_60);
            assertFalse(s.isTurnStepActive(), "Turn step must exit immediately for mode " + mode);
            assertEquals(0.0, s.turnYawAccumulatorDeg(), 1.0E-6, "Accumulator must clear for mode " + mode);
            if (mode >= 1 && mode <= 4) {
                assertEquals(0.0, s.activeWeight(), 1.0E-6);
            }
        }

        // Disabled via config toggle
        LegMovementKinematics.PlayerLegState disabledState = midTurnState.get();
        LegMovementKinematics.Tuning disabledTuning = LegMovementKinematics.Tuning.defaults();
        disabledTuning.enableInPlaceTurnStep = false;
        LegMovementKinematics.ContextFlags ctx = new LegMovementKinematics.ContextFlags();
        LegMovementKinematics.updateRenderFrame(disabledState, ctx, disabledTuning, 42.0, DT_60);
        assertFalse(disabledState.isTurnStepActive());
        assertEquals(0.0, disabledState.turnYawAccumulatorDeg(), 1.0E-6);
    }
}
