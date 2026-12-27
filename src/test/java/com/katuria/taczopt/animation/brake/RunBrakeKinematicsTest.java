package com.katuria.taczopt.animation.brake;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.katuria.taczopt.animation.legs.LegPose;
import org.junit.jupiter.api.Test;

class RunBrakeKinematicsTest {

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
}
