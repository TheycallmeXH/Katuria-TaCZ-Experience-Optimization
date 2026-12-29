package com.katuria.taczopt.animation.brake;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.katuria.taczopt.animation.legs.LegPose;
import org.junit.jupiter.api.Test;

class RunBrakeKinematicsTest {

    @Test
    void slowRenderingKeepsUpWithTicksAndNewBrakesStartWithAFreshClock() {
        var tuning = RunBrakeKinematics.Tuning.defaults();
        var state = stopAfterSprint(tuning, true, true);
        var ctx = new RunBrakeKinematics.ContextFlags();
        state.computeRenderDeltaSeconds(1_000_000_000L, false);
        for (int tick = 1; tick <= 12; tick++) {
            state.recordTickKinematics(0, 1.6, 0);
            RunBrakeKinematics.updateTick(state, ctx, tuning, null);
            if (tick % 2 == 0) {
                double dt = state.computeRenderDeltaSeconds(1_000_000_000L + tick * 50_000_000L, false);
                RunBrakeKinematics.updateRenderFrame(state, ctx, tuning, 0, 0, dt);
            }
        }
        assertEquals(0.60 / tuning.brakeDurationSeconds, state.brakeProgress(), 1e-6);
        assertTrue(state.legOverrideWeight() < 0.05);
        ctx.localPlayer = false;
        RunBrakeKinematics.applyRemoteBrakeSync(state, RunBrakeKinematics.MODE_START_RIGHT, ctx, tuning, null);
        assertEquals(0, state.computeRenderDeltaSeconds(4_000_000_000L, false));
    }

    @Test
    void renderSuppressionBeforeTickStillSendsCancel() {
        var tuning = RunBrakeKinematics.Tuning.defaults();
        var state = stopAfterSprint(tuning, false, true);
        var ctx = new RunBrakeKinematics.ContextFlags();
        ctx.crouching = true;
        RunBrakeKinematics.updateRenderFrame(state, ctx, tuning, 0, 0, 0.02);
        assertEquals(0, state.legOverrideWeight());
        assertEquals(RunBrakeKinematics.NetworkEvent.CANCEL, RunBrakeKinematics.updateTick(state, ctx, tuning, null));
    }

    private static RunBrakeKinematics.PlayerBrakeState stopAfterSprint(
            RunBrakeKinematics.Tuning tuning, boolean parcool, boolean holdingGun) {
        var state = new RunBrakeKinematics.PlayerBrakeState(1, 2, 0, 0, 0);
        var ctx = new RunBrakeKinematics.ContextFlags();
        ctx.holdingGun = holdingGun;
        ctx.sprinting = ctx.hasMovementIntent = true;
        ctx.parcoolFastRunning = parcool;
        for (int tick = 1; tick <= 6; tick++) {
            state.recordTickKinematics(0, tick * 0.25, 0);
            RunBrakeKinematics.updateTick(state, ctx, tuning, null);
        }
        ctx.hasMovementIntent = ctx.parcoolFastRunning = false;
        // Vanilla sprint bit can outlive FastRun on key release.
        state.recordTickKinematics(0, 1.6, 0);
        var event = RunBrakeKinematics.updateTick(state, ctx, tuning, null);
        assertEquals(state.phase() == RunBrakeKinematics.Phase.BRAKING,
                event == RunBrakeKinematics.NetworkEvent.START_LEFT || event == RunBrakeKinematics.NetworkEvent.START_RIGHT);
        return state;
    }

    @Test
    void sprintSourcesAndGunRestrictionAreIndependent() {
        var tuning = RunBrakeKinematics.Tuning.defaults();
        for (int mask = 0; mask < 32; mask++) {
            tuning.enableVanillaSprint = (mask & 1) != 0;
            tuning.enableParCoolFastRun = (mask & 2) != 0;
            tuning.onlyWhenHoldingGun = (mask & 4) != 0;
            boolean gun = (mask & 8) != 0;
            boolean parcool = (mask & 16) != 0;
            var state = stopAfterSprint(tuning, parcool, gun);
            boolean expected = (parcool ? tuning.enableParCoolFastRun : tuning.enableVanillaSprint)
                    && (gun || !tuning.onlyWhenHoldingGun);
            assertEquals(expected, state.phase() == RunBrakeKinematics.Phase.BRAKING, "mask=" + mask);
            if (expected) {
                assertEquals(parcool, state.parcoolSprint());
            }
        }
    }

    @Test
    void externalLegsFadeInAndOffscreenBrakesExpireWithoutRenderCalls() {
        var tuning = RunBrakeKinematics.Tuning.defaults();
        tuning.onlyWhenHoldingGun = false;
        var ctx = new RunBrakeKinematics.ContextFlags();
        ctx.holdingGun = false;
        var state = stopAfterSprint(tuning, true, false);
        assertEquals(0, state.legOverrideWeight());
        RunBrakeKinematics.updateRenderFrame(state, ctx, tuning, 0, 0, 0.02);
        assertTrue(state.legOverrideWeight() > 0 && state.legOverrideWeight() < 0.25);
        for (int i = 0; i < 10; i++) {
            RunBrakeKinematics.updateRenderFrame(state, ctx, tuning, 0, 0, 0.05);
        }
        assertTrue(state.legOverrideWeight() < 0.5);
        state = stopAfterSprint(tuning, false, false);
        for (int tick = 0; tick < 15; tick++) {
            state.recordTickKinematics(0, 1.6, 0);
            RunBrakeKinematics.updateTick(state, ctx, tuning, null);
        }
        assertEquals(RunBrakeKinematics.Phase.IDLE, state.phase());
        assertEquals(0, state.legOverrideWeight());
    }

    @Test
    void remoteBrakeRespectsSelectedSource() {
        var tuning = RunBrakeKinematics.Tuning.defaults();
        tuning.enableVanillaSprint = false;
        var ctx = new RunBrakeKinematics.ContextFlags();
        ctx.localPlayer = false;
        var state = new RunBrakeKinematics.PlayerBrakeState(1, 2, 0, 0, 0);
        RunBrakeKinematics.applyRemoteBrakeSync(state, RunBrakeKinematics.MODE_START_LEFT, ctx, tuning, null);
        assertEquals(RunBrakeKinematics.Phase.IDLE, state.phase());
        ctx.parcoolFastRunning = true;
        RunBrakeKinematics.applyRemoteBrakeSync(state, RunBrakeKinematics.MODE_START_LEFT, ctx, tuning, null);
        assertEquals(RunBrakeKinematics.Phase.BRAKING, state.phase());
        ctx.parcoolFastRunning = false;
        RunBrakeKinematics.updateTick(state, ctx, tuning, null);
        assertEquals(RunBrakeKinematics.Phase.BRAKING, state.phase());
    }

    @Test
    void sprintRootAlternatesWeightAndDoesNotFlipAcrossBackwardHeading() {
        var a = new RunBrakePose();
        var b = new RunBrakePose();
        RunBrakeMotionLibrary.sampleSprintRootInto(0.25, 0, 0, a);
        RunBrakeMotionLibrary.sampleSprintRootInto(0.75, 0, 0, b);
        assertTrue(Math.abs(a.rootRotZ) > 0.3);
        assertEquals(-a.rootRotZ, b.rootRotZ, 1e-5);
        assertEquals(a.rootY, b.rootY, 1e-5);
        RunBrakeMotionLibrary.sampleSprintRootInto(0.25, 0, 179.99, a);
        RunBrakeMotionLibrary.sampleSprintRootInto(0.25, 0, -179.99, b);
        assertEquals(a.rootRotZ, b.rootRotZ, 0.01);
    }

    @Test
    void sustainedSprintFollowedByCleanStopTriggersLeftOrRightBrakeAndSettlesToGunIdle() {
        RunBrakeKinematics.Tuning tuning = RunBrakeKinematics.Tuning.defaults();
        RunBrakeKinematics.ContextFlags ctx = new RunBrakeKinematics.ContextFlags();
        RunBrakeKinematics.PlayerBrakeState state =
                new RunBrakeKinematics.PlayerBrakeState(1L, 2L, 0.0, 0.0, 0.0F);

        LegPose leftTrailingLegs = new LegPose();
        leftTrailingLegs.set(0.0, 0.0, 2.0, 30.0, 0.0, 0.0, 0.0, 0.0, -2.0, -25.0, 0.0, 0.0);

        // Sustain sprint for 5 ticks (0.25s >= minSprintSecondsForBrake 0.18s)
        ctx.sprinting = true;
        ctx.hasMovementIntent = true;
        double z = 0.0;
        for (int t = 0; t < 5; t++) {
            z += 0.16;
            state.recordTickKinematics(0.0, z, 0.0F);
            assertEquals(
                    RunBrakeKinematics.NetworkEvent.NONE,
                    RunBrakeKinematics.updateTick(state, ctx, tuning, leftTrailingLegs)
            );
        }
        assertEquals(RunBrakeKinematics.Phase.SPRINTING, state.phase());

        // Release movement & sprint -> triggers LEFT brake and emits START_LEFT
        ctx.sprinting = false;
        ctx.hasMovementIntent = false;
        state.recordTickKinematics(0.0, z, 0.0F);
        RunBrakeKinematics.NetworkEvent startEvent =
                RunBrakeKinematics.updateTick(state, ctx, tuning, leftTrailingLegs);
        assertEquals(RunBrakeKinematics.NetworkEvent.START_LEFT, startEvent);
        assertEquals(RunBrakeKinematics.Phase.BRAKING, state.phase());
        assertEquals(RunBrakeKinematics.BrakeFoot.LEFT, state.brakeFoot());

        // Advance render frames through the full brake duration
        double maxRootPitch = 0.0;
        for (int f = 0; f < 50; f++) {
            RunBrakeKinematics.updateRenderFrame(state, ctx, tuning, 0.0, 0.0, 1.0 / 60.0);
            maxRootPitch = Math.max(maxRootPitch, Math.abs(state.currentPose().rootRotX));
        }
        assertTrue(maxRootPitch >= 5.0 && maxRootPitch <= 12.5,
                "Expected grounded deceleration pitch in [5, 12.5] deg, got " + maxRootPitch);
        assertEquals(RunBrakeKinematics.Phase.IDLE, state.phase());
        assertEquals(0.0, state.legOverrideWeight(), 1.0E-4);

        // Verify brake endpoint settles cleanly into GUN_IDLE stance
        RunBrakePose endPose = new RunBrakePose();
        RunBrakeMotionLibrary.sampleBrakeInto(RunBrakeKinematics.BrakeFoot.LEFT, 1.0, endPose);
        assertEquals(-5.0, endPose.legs.lRotX, 1.0E-4);
        assertEquals(10.0, endPose.legs.rRotX, 1.0E-4);
        assertTrue(endPose.isRootApproximatelyZero(1.0E-6));

        RunBrakeMotionLibrary.sampleBrakeInto(RunBrakeKinematics.BrakeFoot.RIGHT, 1.0, endPose);
        assertEquals(-5.0, endPose.legs.lRotX, 1.0E-4);
        assertEquals(10.0, endPose.legs.rRotX, 1.0E-4);
        assertTrue(endPose.isRootApproximatelyZero(1.0E-6));
    }

    @Test
    void briefSprintTapBelowThresholdDoesNotTriggerBrake() {
        RunBrakeKinematics.Tuning tuning = RunBrakeKinematics.Tuning.defaults();
        RunBrakeKinematics.ContextFlags ctx = new RunBrakeKinematics.ContextFlags();
        RunBrakeKinematics.PlayerBrakeState state =
                new RunBrakeKinematics.PlayerBrakeState(1L, 2L, 0.0, 0.0, 0.0F);

        ctx.sprinting = true;
        ctx.hasMovementIntent = true;
        state.recordTickKinematics(0.0, 0.16, 0.0F);
        RunBrakeKinematics.updateTick(state, ctx, tuning, null); // 0.05s < 0.18s

        ctx.sprinting = false;
        ctx.hasMovementIntent = false;
        state.recordTickKinematics(0.0, 0.16, 0.0F);
        RunBrakeKinematics.NetworkEvent ev = RunBrakeKinematics.updateTick(state, ctx, tuning, null);
        assertEquals(RunBrakeKinematics.NetworkEvent.NONE, ev);
        assertEquals(RunBrakeKinematics.Phase.IDLE, state.phase());
    }

    @Test
    void sprintToParcoolSlideCrawlAirborneCrouchOrAdsNeverTriggersBrake() {
        RunBrakeKinematics.Tuning tuning = RunBrakeKinematics.Tuning.defaults();

        for (int transition = 0; transition < 6; transition++) {
            RunBrakeKinematics.ContextFlags ctx = new RunBrakeKinematics.ContextFlags();
            RunBrakeKinematics.PlayerBrakeState state =
                    new RunBrakeKinematics.PlayerBrakeState(1L, 2L, 0.0, 0.0, 0.0F);

            ctx.sprinting = true;
            ctx.hasMovementIntent = true;
            double z = 0.0;
            for (int t = 0; t < 6; t++) {
                z += 0.16;
                state.recordTickKinematics(0.0, z, 0.0F);
                RunBrakeKinematics.updateTick(state, ctx, tuning, null);
            }
            assertEquals(RunBrakeKinematics.Phase.SPRINTING, state.phase());

            ctx.sprinting = false;
            ctx.hasMovementIntent = false;
            switch (transition) {
                case 0 -> ctx.parcoolBlocking = true;      // Slide / Roll / Dodge / Vault / WallRun
                case 1 -> ctx.proneOrCrawling = true;      // ParCool Crawl / TaCZ Prone
                case 2 -> ctx.onGround = false;            // Jump / Dive
                case 3 -> ctx.crouching = true;            // Sprint -> Crouch
                case 4 -> ctx.aiming = true;               // Sprint -> ADS
                case 5 -> ctx.taczTweaksSliding = true;    // TaCZ-Tweaks Slide
            }
            state.recordTickKinematics(0.0, z, 0.0F);
            RunBrakeKinematics.NetworkEvent ev = RunBrakeKinematics.updateTick(state, ctx, tuning, null);
            assertEquals(RunBrakeKinematics.NetworkEvent.NONE, ev, "Unexpected brake on transition " + transition);
            assertEquals(RunBrakeKinematics.Phase.IDLE, state.phase(), "Must not brake on transition " + transition);
        }
    }

    @Test
    void midBrakeInterruptsEmitCancelAndHandleRemoteSyncCleanly() {
        RunBrakeKinematics.Tuning tuning = RunBrakeKinematics.Tuning.defaults();
        RunBrakeKinematics.ContextFlags ctx = new RunBrakeKinematics.ContextFlags();
        RunBrakeKinematics.PlayerBrakeState local =
                new RunBrakeKinematics.PlayerBrakeState(1L, 2L, 0.0, 0.0, 0.0F);

        LegPose rightTrailingLegs = new LegPose();
        rightTrailingLegs.set(0.0, 0.0, -2.0, -25.0, 0.0, 0.0, 0.0, 0.0, 2.0, 30.0, 0.0, 0.0);

        ctx.sprinting = true;
        ctx.hasMovementIntent = true;
        double z = 0.0;
        for (int t = 0; t < 5; t++) {
            z += 0.16;
            local.recordTickKinematics(0.0, z, 0.0F);
            RunBrakeKinematics.updateTick(local, ctx, tuning, rightTrailingLegs);
        }

        // Stop -> RIGHT brake
        ctx.sprinting = false;
        ctx.hasMovementIntent = false;
        local.recordTickKinematics(0.0, z, 0.0F);
        assertEquals(
                RunBrakeKinematics.NetworkEvent.START_RIGHT,
                RunBrakeKinematics.updateTick(local, ctx, tuning, rightTrailingLegs)
        );
        assertEquals(RunBrakeKinematics.BrakeFoot.RIGHT, local.brakeFoot());

        // Interrupt by ADS -> emits CANCEL and exits braking cleanly
        ctx.aiming = true;
        assertEquals(
                RunBrakeKinematics.NetworkEvent.CANCEL,
                RunBrakeKinematics.updateTick(local, ctx, tuning, rightTrailingLegs)
        );
        assertEquals(RunBrakeKinematics.Phase.IDLE, local.phase());

        // Remote player sync lifecycle: START_LEFT -> active -> CANCEL -> IDLE
        RunBrakeKinematics.PlayerBrakeState remote =
                new RunBrakeKinematics.PlayerBrakeState(3L, 4L, 0.0, 0.0, 0.0F);
        ctx.resetDefaults();
        ctx.localPlayer = false;
        RunBrakeKinematics.applyRemoteBrakeSync(remote, RunBrakeKinematics.MODE_START_LEFT, ctx, tuning, rightTrailingLegs);
        assertEquals(RunBrakeKinematics.Phase.BRAKING, remote.phase());
        assertEquals(RunBrakeKinematics.BrakeFoot.LEFT, remote.brakeFoot());

        RunBrakeKinematics.applyRemoteBrakeSync(remote, RunBrakeKinematics.MODE_CANCEL, ctx, tuning, rightTrailingLegs);
        assertEquals(RunBrakeKinematics.NetworkEvent.NONE, RunBrakeKinematics.updateTick(remote, ctx, tuning, rightTrailingLegs));
        assertEquals(RunBrakeKinematics.Phase.IDLE, remote.phase());
    }

    @Test
    void rootLeanYieldsWhenParcoolCancelsSetupRotationsAndNetworkModesValidate() {
        RunBrakeKinematics.Tuning tuning = RunBrakeKinematics.Tuning.defaults();
        RunBrakeKinematics.ContextFlags ctx = new RunBrakeKinematics.ContextFlags();
        RunBrakeKinematics.PlayerBrakeState state =
                new RunBrakeKinematics.PlayerBrakeState(1L, 2L, 0.0, 0.0, 0.0F);

        ctx.sprinting = true;
        ctx.hasMovementIntent = true;
        ctx.parcoolCancellingSetupRotations = true;
        double z = 0.0;
        for (int t = 0; t < 4; t++) {
            z += 0.16;
            state.recordTickKinematics(0.0, z, 0.0F);
            RunBrakeKinematics.updateTick(state, ctx, tuning, null);
        }
        for (int f = 0; f < 10; f++) {
            RunBrakeKinematics.updateRenderFrame(state, ctx, tuning, 0.25, 0.0, 1.0 / 60.0);
        }
        // Must NOT stack root lean when ParCool already cancels setupRotations
        assertEquals(0.0, state.rootWeight(), 1.0E-6);

        assertTrue(RunBrakeKinematics.isValidMode(RunBrakeKinematics.MODE_START_LEFT));
        assertTrue(RunBrakeKinematics.isValidMode(RunBrakeKinematics.MODE_START_RIGHT));
        assertTrue(RunBrakeKinematics.isValidMode(RunBrakeKinematics.MODE_CANCEL));
        assertFalse(RunBrakeKinematics.isValidMode(-1));
        assertFalse(RunBrakeKinematics.isValidMode(3));
    }

    @Test
    void unarmedSprintNeverOverridesRootLeanWhileUnarmedBrakeTriggersGloballyByDefault() {
        RunBrakeKinematics.Tuning tuning = RunBrakeKinematics.Tuning.defaults();
        assertFalse(tuning.onlyWhenHoldingGun, "Running brake should be global by default");

        RunBrakeKinematics.ContextFlags ctx = new RunBrakeKinematics.ContextFlags();
        ctx.holdingGun = false;
        ctx.sprinting = true;
        ctx.hasMovementIntent = true;
        RunBrakeKinematics.PlayerBrakeState state =
                new RunBrakeKinematics.PlayerBrakeState(9L, 10L, 0.0, 0.0, 0.0F);

        double z = 0.0;
        for (int t = 0; t < 6; t++) {
            z += 0.22;
            state.recordTickKinematics(0.0, z, 0.0F);
            RunBrakeKinematics.updateTick(state, ctx, tuning, null);
            RunBrakeKinematics.updateRenderFrame(state, ctx, tuning, 0.25, 0.0, 1.0 / 60.0);
        }
        assertEquals(RunBrakeKinematics.Phase.SPRINTING, state.phase());
        assertEquals(0.0, state.rootWeight(), 1.0E-6, "Must not override unarmed sprint root lean");
        assertEquals(0.0, state.legOverrideWeight(), 1.0E-6, "Must not override unarmed sprint legs");

        // Stop sprinting unarmed -> global brake triggers cleanly
        ctx.sprinting = false;
        ctx.hasMovementIntent = false;
        state.recordTickKinematics(0.0, z, 0.0F);
        RunBrakeKinematics.NetworkEvent ev = RunBrakeKinematics.updateTick(state, ctx, tuning, null);
        assertTrue(ev == RunBrakeKinematics.NetworkEvent.START_LEFT || ev == RunBrakeKinematics.NetworkEvent.START_RIGHT);
        assertEquals(RunBrakeKinematics.Phase.BRAKING, state.phase());

        RunBrakeKinematics.updateRenderFrame(state, ctx, tuning, 0.0, 0.0, 0.05);
        assertTrue(state.legOverrideWeight() > 0.0, "Unarmed brake legs should blend in smoothly");
        assertTrue(state.rootWeight() > 0.5, "Unarmed brake deceleration pitch should apply");
    }
}
