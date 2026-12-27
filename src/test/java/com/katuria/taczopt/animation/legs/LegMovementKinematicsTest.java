package com.katuria.taczopt.animation.legs;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class LegMovementKinematicsTest {

    @Test
    void taczSlideRequestDuringCrouchDoesNotSuppressLegsButActualParkourDoes() {
        var tuning = LegMovementKinematics.Tuning.defaults();
        var ctx = new LegMovementKinematics.ContextFlags();
        ctx.crouching = ctx.taczTweaksSliding = true;
        for (int sector = 0; sector < 8; sector++) {
            var state = new LegMovementKinematics.PlayerLegState(1, 2, 0, 0, 0);
            double angle = Math.toRadians(sector * 45.0);
            state.recordTickPosition(-Math.sin(angle) * 0.06, Math.cos(angle) * 0.06);
            LegMovementKinematics.updateRenderFrame(state, ctx, tuning, 0, 0.05);
            assertEquals(LegMotion.bySectorIndex(sector), state.dominantMotion());
            assertTrue(state.activeWeight() > 0);
            ctx.parcoolBlocking = true;
            LegMovementKinematics.updateRenderFrame(state, ctx, tuning, 0, 0.05);
            assertEquals(0, state.activeWeight());
            ctx.parcoolBlocking = false;
        }
    }

    @Test
    void slowCrouchTracksAllEightDirectionsAndReturnsToIdle() {
        var tuning = LegMovementKinematics.Tuning.defaults();
        tuning.crouchStrideScale = 0.7;
        var ctx = new LegMovementKinematics.ContextFlags();
        ctx.crouching = true;
        for (double speed : new double[]{0.06, 0.012, 0.002}) {
            for (int sector = 0; sector < 8; sector++) {
                var state = new LegMovementKinematics.PlayerLegState(1, 2, 0, 0, 0);
                double angle = Math.toRadians(sector * 45.0);
                double dx = -Math.sin(angle) * speed;
                double dz = Math.cos(angle) * speed;
                double min = Double.MAX_VALUE;
                double max = -Double.MAX_VALUE;
                for (int tick = 1; tick <= 60; tick++) {
                    state.recordTickPosition(dx * tick, dz * tick);
                    for (int frame = 0; frame < 3; frame++) {
                        LegMovementKinematics.updateRenderFrame(state, ctx, tuning, 0, 1.0 / 60);
                        if (tick > 15) {
                            var p = state.smoothedPose();
                            double split = p.lRotX - p.rRotX;
                            min = Math.min(min, split);
                            max = Math.max(max, split);
                        }
                    }
                }
                String label = "sector=" + sector + " speed=" + speed;
                assertEquals(LegMotion.bySectorIndex(sector), state.dominantMotion(), label);
                assertTrue(max - min > 15, label + " alternating legs=" + (max - min));
                state.recordTickPosition(dx * 60, dz * 60);
                state.recordTickPosition(dx * 60, dz * 60);
                LegMovementKinematics.updateRenderFrame(state, ctx, tuning, 0, 1.0 / 60);
                assertEquals(LegMotion.GUN_IDLE, state.dominantMotion());
            }
        }
    }

    @Test
    void crouchKeepsPriorityOverLingeringSprintFlags() {
        var tuning = LegMovementKinematics.Tuning.defaults();
        var ctx = new LegMovementKinematics.ContextFlags();
        ctx.crouching = ctx.sprinting = ctx.parcoolFastRunning = true;
        tuning.enableWhileSprinting = false;
        tuning.yieldToParCoolFastRun = true;
        var state = new LegMovementKinematics.PlayerLegState(1, 2, 0, 0, 0);
        state.recordTickPosition(0.05, 0);
        LegMovementKinematics.updateRenderFrame(state, ctx, tuning, 0, 0.05);
        assertEquals(LegMotion.WALK_LEFT, state.dominantMotion());
        assertEquals(0, state.sprintBlend());
    }

    @Test
    void renderedSprintRetainsPushOffAtDifferentFrameRates() {
        var tuning = LegMovementKinematics.Tuning.defaults();
        var ctx = new LegMovementKinematics.ContextFlags();
        ctx.sprinting = true;
        for (int fps : new int[]{30, 60, 144, 240}) {
            var state = new LegMovementKinematics.PlayerLegState(1, 2, 0, 0, 0);
            double peak = 0;
            for (int f = 0; f < fps * 3; f++) {
                if (f == 0 || f * 20 / fps != (f - 1) * 20 / fps) {
                    state.recordTickPosition(0, (1 + f * 20 / fps) * 0.28);
                }
                LegMovementKinematics.updateRenderFrame(state, ctx, tuning, 0, 1.0 / fps);
                if (f > fps) {
                    peak = Math.max(peak, state.smoothedPose().lRotX);
                }
            }
            assertTrue(peak >= 32 && peak <= 50, "fps=" + fps + " peak=" + peak);
        }
    }

    @Test
    void classifiesAllEightMovementDirectionsRelativeToBodyYaw() {
        double[] yaws = {0.0, 90.0, -90.0, 180.0, 37.5, -142.25};
        LegMotion[] expected = {
                LegMotion.WALK_FORWARD,
                LegMotion.WALK_FORWARD_RIGHT,
                LegMotion.WALK_RIGHT,
                LegMotion.WALK_BACKWARD_RIGHT,
                LegMotion.WALK_BACKWARD,
                LegMotion.WALK_BACKWARD_LEFT,
                LegMotion.WALK_LEFT,
                LegMotion.WALK_FORWARD_LEFT
        };
        double[] relativeAngles = {0.0, 45.0, 90.0, 135.0, 180.0, -135.0, -90.0, -45.0};

        for (double bodyYaw : yaws) {
            double yawRad = Math.toRadians(bodyYaw);
            double fwdX = -Math.sin(yawRad);
            double fwdZ = Math.cos(yawRad);
            double rightX = -Math.cos(yawRad);
            double rightZ = -Math.sin(yawRad);

            for (int i = 0; i < expected.length; i++) {
                double relRad = Math.toRadians(relativeAngles[i]);
                double dx = (fwdX * Math.cos(relRad) + rightX * Math.sin(relRad)) * 0.12;
                double dz = (fwdZ * Math.cos(relRad) + rightZ * Math.sin(relRad)) * 0.12;

                double computedAngle = LegMovementKinematics.computeRelativeAngleDegrees(dx, dz, bodyYaw);
                assertEquals(
                        expected[i],
                        LegMotion.nearest(computedAngle),
                        "Failed for bodyYaw=" + bodyYaw + ", rel=" + relativeAngles[i]
                );

                LegMovementKinematics.PlayerLegState state =
                        new LegMovementKinematics.PlayerLegState(1L, 2L, 0, 0.0, 0.0);
                LegMovementKinematics.ContextFlags ctx = new LegMovementKinematics.ContextFlags();
                LegMovementKinematics.Tuning tuning = LegMovementKinematics.Tuning.defaults();

                double x = 0.0;
                double z = 0.0;
                for (int t = 0; t < 4; t++) {
                    x += dx;
                    z += dz;
                    state.recordTickPosition(x, z);
                }
                for (int f = 0; f < 10; f++) {
                    LegMovementKinematics.updateRenderFrame(state, ctx, tuning, bodyYaw, 1.0 / 60.0);
                }

                assertEquals(expected[i], state.dominantMotion());
                assertTrue(state.activeWeight() > 0.7, "Expected strong activeWeight for " + expected[i]);
                assertFalse(state.smoothedPose().isApproximatelyZero(1.0E-3),
                        "Expected non-zero leg pose for " + expected[i]);
            }
        }
    }

    @Test
    void dedicatedSprintKinematicsAreGroundedSymmetricAndContinuous() {
        LegPose p = new LegPose();
        LegPose pHalf = new LegPose();
        LegPose scratchA = new LegPose();
        LegPose scratchB = new LegPose();

        double maxAbsPitch = 0.0;
        double minHipLiftY = 0.0;

        for (int i = 0; i < 60; i++) {
            double phase = i / 60.0;
            LegMotionLibrary.sampleSprintDirectionInto(0.0, phase, true, p, scratchA, scratchB);
            LegMotionLibrary.sampleSprintDirectionInto(0.0, LegMovementKinematics.wrap01(phase + 0.5), true, pHalf, scratchA, scratchB);

            // Half-cycle mirror symmetry between left and right legs
            assertEquals(p.lRotX, pHalf.rRotX, 0.25, "Sprint L/R rotX symmetry failed at phase=" + phase);
            assertEquals(p.lz, pHalf.rz, 0.1, "Sprint L/R z symmetry failed at phase=" + phase);

            maxAbsPitch = Math.max(maxAbsPitch, Math.max(Math.abs(p.lRotX), Math.abs(p.rRotX)));
            minHipLiftY = Math.min(minHipLiftY, Math.min(p.ly, p.ry));
        }

        // Athletic stride (clearly stronger than walk's ~27°, but never TAA's exaggerated 81-91° kick)
        assertTrue(maxAbsPitch >= 38.0 && maxAbsPitch <= 55.0,
                "Expected grounded athletic sprint pitch in [38, 55] deg, got " + maxAbsPitch);
        // Hip lift stays grounded (never retracts -4.0 px into the torso)
        assertTrue(minHipLiftY >= -1.8,
                "Expected grounded sprint hip lift >= -1.8 px, got " + minHipLiftY);

        // Diagonal sprint turns hips into travel vector without discontinuity across 0°/±45°
        LegPose fwdLeft = new LegPose();
        LegPose fwdRight = new LegPose();
        LegMotionLibrary.sampleSprintDirectionInto(-45.0, 0.2, true, fwdLeft, scratchA, scratchB);
        LegMotionLibrary.sampleSprintDirectionInto(45.0, 0.2, true, fwdRight, scratchA, scratchB);
        assertTrue(fwdLeft.lRotY < -20.0 && fwdRight.lRotY > 20.0,
                "Expected diagonal sprint hip yaw turn, got L=" + fwdLeft.lRotY + ", R=" + fwdRight.lRotY);

        // Continuous across ±180° wrap
        LegPose pos180 = new LegPose();
        LegPose neg180 = new LegPose();
        LegMotionLibrary.sampleSprintDirectionInto(179.99, 0.25, true, pos180, scratchA, scratchB);
        LegMotionLibrary.sampleSprintDirectionInto(-179.99, 0.25, true, neg180, scratchA, scratchB);
        assertEquals(pos180.lRotX, neg180.lRotX, 1.0E-2);
        assertEquals(pos180.rRotX, neg180.rRotX, 1.0E-2);
    }

    @Test
    void sprintAndCrouchTakeEffectAndBlendSmoothlyWithoutPop() {
        LegMovementKinematics.Tuning tuning = LegMovementKinematics.Tuning.defaults();
        LegMovementKinematics.ContextFlags ctx = new LegMovementKinematics.ContextFlags();
        LegMovementKinematics.PlayerLegState state = new LegMovementKinematics.PlayerLegState(1L, 2L, 0, 0.0, 0.0);

        // 1. Walk forward
        double z = 0.0;
        for (int t = 0; t < 4; t++) {
            z += 0.10;
            state.recordTickPosition(0.0, z);
        }
        for (int f = 0; f < 25; f++) {
            LegMovementKinematics.updateRenderFrame(state, ctx, tuning, 0.0, 1.0 / 60.0);
        }
        assertEquals(0.0, state.sprintBlend(), 1.0E-4);
        assertEquals(0.0, state.crouchBlend(), 1.0E-4);

        // 2. Start sprinting (even with ParCool FastRun active -> stays active by default!)
        ctx.sprinting = true;
        ctx.parcoolFastRunning = true;
        z += 0.16;
        state.recordTickPosition(0.0, z);
        LegMovementKinematics.updateRenderFrame(state, ctx, tuning, 0.0, 1.0 / 60.0);
        double sprintAfterOneFrame = state.sprintBlend();
        assertTrue(sprintAfterOneFrame > 0.05 && sprintAfterOneFrame < 0.35,
                "Expected smooth sprintBlend ramp after 1 frame, got " + sprintAfterOneFrame);

        for (int f = 0; f < 30; f++) {
            LegMovementKinematics.updateRenderFrame(state, ctx, tuning, 0.0, 1.0 / 60.0);
        }
        assertTrue(state.sprintBlend() > 0.95, "Expected sprintBlend to converge near 1.0, got " + state.sprintBlend());
        assertTrue(state.activeWeight() > 0.95);

        // 3. Transition to crouching strafe -> crouchBlend ramps smoothly and stride remains distinct
        ctx.sprinting = false;
        ctx.parcoolFastRunning = false;
        ctx.crouching = true;
        double x = 0.0;
        for (int t = 0; t < 4; t++) {
            x += 0.06; // +X with yaw=0 is LEFT (-90°)
            state.recordTickPosition(x, z);
        }
        LegMovementKinematics.updateRenderFrame(state, ctx, tuning, 0.0, 1.0 / 60.0);
        assertTrue(state.crouchBlend() > 0.05 && state.crouchBlend() < 0.35,
                "Expected smooth crouchBlend ramp after 1 frame, got " + state.crouchBlend());

        for (int f = 0; f < 35; f++) {
            LegMovementKinematics.updateRenderFrame(state, ctx, tuning, 0.0, 1.0 / 60.0);
        }
        assertEquals(LegMotion.WALK_LEFT, state.dominantMotion());
        assertTrue(state.crouchBlend() > 0.95);
        assertTrue(state.sprintBlend() < 0.05);
        assertTrue(state.activeWeight() > 0.95);
        assertTrue(state.smoothedPose().lRotY < -35.0,
                "Expected strong 8-way left-strafe yaw while crouching, got " + state.smoothedPose().lRotY);
    }

    @Test
    void continuousDiagonalBlendingInterpolatesSmoothlyWithoutBoundaryDiscontinuity() {
        LegPose forward = new LegPose();
        LegPose forwardRight = new LegPose();
        LegPose blended = new LegPose();
        LegPose scratchA = new LegPose();
        LegPose scratchB = new LegPose();

        double phase = 0.25;
        LegMotionLibrary.sampleInto(LegMotion.WALK_FORWARD, phase, forward);
        LegMotionLibrary.sampleInto(LegMotion.WALK_FORWARD_RIGHT, phase, forwardRight);

        LegMotionLibrary.sampleDirectionInto(0.0, phase, true, blended, scratchA, scratchB);
        assertEquals(forward.lRotX, blended.lRotX, 1.0E-6);
        assertEquals(forward.lRotY, blended.lRotY, 1.0E-6);

        LegMotionLibrary.sampleDirectionInto(45.0, phase, true, blended, scratchA, scratchB);
        assertEquals(forwardRight.lRotX, blended.lRotX, 1.0E-6);
        assertEquals(forwardRight.lRotY, blended.lRotY, 1.0E-6);

        LegMotionLibrary.sampleDirectionInto(22.5, phase, true, blended, scratchA, scratchB);
        assertEquals((forward.lRotX + forwardRight.lRotX) * 0.5, blended.lRotX, 1.0E-6);
        assertEquals((forward.lRotY + forwardRight.lRotY) * 0.5, blended.lRotY, 1.0E-6);
        assertEquals((forward.rRotX + forwardRight.rRotX) * 0.5, blended.rRotX, 1.0E-6);

        LegPose pos180 = new LegPose();
        LegPose neg180 = new LegPose();
        LegMotionLibrary.sampleDirectionInto(179.99, phase, true, pos180, scratchA, scratchB);
        LegMotionLibrary.sampleDirectionInto(-179.99, phase, true, neg180, scratchA, scratchB);
        assertEquals(pos180.lRotX, neg180.lRotX, 1.0E-3);
        assertEquals(pos180.lRotY, neg180.lRotY, 1.0E-3);
        assertEquals(pos180.rRotX, neg180.rRotX, 1.0E-3);
        assertEquals(pos180.rRotY, neg180.rRotY, 1.0E-3);
    }

    @Test
    void cyclicCatmullRomSamplingIsContinuousAcrossPhaseWrapForAllMotions() {
        LegPose atStart = new LegPose();
        LegPose nearEnd = new LegPose();
        for (LegMotion motion : LegMotion.values()) {
            if (motion == LegMotion.NONE) {
                continue;
            }
            LegMotionLibrary.sampleInto(motion, 0.0, atStart);
            LegMotionLibrary.sampleInto(motion, 0.99999, nearEnd);
            assertEquals(atStart.lx, nearEnd.lx, 1.0E-2, "Phase wrap lx mismatch for " + motion);
            assertEquals(atStart.lRotX, nearEnd.lRotX, 5.0E-2, "Phase wrap lRotX mismatch for " + motion);
            assertEquals(atStart.rRotY, nearEnd.rRotY, 5.0E-2, "Phase wrap rRotY mismatch for " + motion);
        }
    }

    @Test
    void resetsImmediatelyOnAirborneSwimProneRidingParcoolAndOptInFastRunYield() {
        LegMovementKinematics.Tuning tuning = LegMovementKinematics.Tuning.defaults();

        java.util.function.Supplier<LegMovementKinematics.PlayerLegState> activeWalkState = () -> {
            LegMovementKinematics.PlayerLegState s = new LegMovementKinematics.PlayerLegState(1L, 2L, 0, 0.0, 0.0);
            LegMovementKinematics.ContextFlags c = new LegMovementKinematics.ContextFlags();
            for (int t = 1; t <= 4; t++) {
                s.recordTickPosition(0.0, t * 0.12);
            }
            for (int f = 0; f < 10; f++) {
                LegMovementKinematics.updateRenderFrame(s, c, tuning, 0.0, 1.0 / 60.0);
            }
            assertTrue(s.activeWeight() > 0.7);
            assertEquals(LegMotion.WALK_FORWARD, s.dominantMotion());
            return s;
        };

        // 1. Airborne
        LegMovementKinematics.PlayerLegState airborne = activeWalkState.get();
        LegMovementKinematics.ContextFlags ctx = new LegMovementKinematics.ContextFlags();
        ctx.onGround = false;
        LegMovementKinematics.updateRenderFrame(airborne, ctx, tuning, 0.0, 1.0 / 60.0);
        assertEquals(0.0, airborne.activeWeight(), 1.0E-6);
        assertEquals(LegMotion.NONE, airborne.dominantMotion());
        assertTrue(airborne.smoothedPose().isApproximatelyZero(1.0E-6));

        // 2. Swimming
        LegMovementKinematics.PlayerLegState swim = activeWalkState.get();
        ctx.resetDefaults();
        ctx.swimming = true;
        LegMovementKinematics.updateRenderFrame(swim, ctx, tuning, 0.0, 1.0 / 60.0);
        assertEquals(0.0, swim.activeWeight(), 1.0E-6);

        // 3. Prone / Crawling
        LegMovementKinematics.PlayerLegState prone = activeWalkState.get();
        ctx.resetDefaults();
        ctx.proneOrCrawling = true;
        LegMovementKinematics.updateRenderFrame(prone, ctx, tuning, 0.0, 1.0 / 60.0);
        assertEquals(0.0, prone.activeWeight(), 1.0E-6);

        // 4. Riding
        LegMovementKinematics.PlayerLegState riding = activeWalkState.get();
        ctx.resetDefaults();
        ctx.riding = true;
        LegMovementKinematics.updateRenderFrame(riding, ctx, tuning, 0.0, 1.0 / 60.0);
        assertEquals(0.0, riding.activeWeight(), 1.0E-6);

        // 5. ParCool blocking animation
        LegMovementKinematics.PlayerLegState parcool = activeWalkState.get();
        ctx.resetDefaults();
        ctx.parcoolBlocking = true;
        LegMovementKinematics.updateRenderFrame(parcool, ctx, tuning, 0.0, 1.0 / 60.0);
        assertEquals(0.0, parcool.activeWeight(), 1.0E-6);

        // 6. ParCool FastRun: stays active by default, yields cleanly when yieldToParCoolFastRun=true
        LegMovementKinematics.PlayerLegState fastRunDefault = activeWalkState.get();
        ctx.resetDefaults();
        ctx.sprinting = true;
        ctx.parcoolFastRunning = true;
        LegMovementKinematics.updateRenderFrame(fastRunDefault, ctx, tuning, 0.0, 1.0 / 60.0);
        assertTrue(fastRunDefault.activeWeight() > 0.7,
                "Default yieldToParCoolFastRun=false should keep KTEO sprint legs active");

        LegMovementKinematics.Tuning yieldTuning = LegMovementKinematics.Tuning.defaults();
        yieldTuning.yieldToParCoolFastRun = true;
        LegMovementKinematics.updateRenderFrame(fastRunDefault, ctx, yieldTuning, 0.0, 1.0 / 60.0);
        assertEquals(0.0, fastRunDefault.activeWeight(), 1.0E-6);

        // 7. Sleeping, Fall-flying/gliding, climbing, TaCZ-Tweaks sliding, not holding gun
        for (int mode = 0; mode < 5; mode++) {
            LegMovementKinematics.PlayerLegState s = activeWalkState.get();
            ctx.resetDefaults();
            switch (mode) {
                case 0 -> ctx.sleeping = true;
                case 1 -> ctx.fallFlyingOrGliding = true;
                case 2 -> ctx.onClimbable = true;
                case 3 -> ctx.taczTweaksSliding = true;
                case 4 -> ctx.holdingGun = false;
            }
            LegMovementKinematics.updateRenderFrame(s, ctx, tuning, 0.0, 1.0 / 60.0);
            assertEquals(0.0, s.activeWeight(), 1.0E-6, "Expected reset for excluded mode " + mode);
        }
    }

    @Test
    void idleStanceAndDisabledIdleFadeOutBehaveCleanly() {
        LegMovementKinematics.PlayerLegState state = new LegMovementKinematics.PlayerLegState(1L, 2L, 0, 0.0, 0.0);
        LegMovementKinematics.ContextFlags ctx = new LegMovementKinematics.ContextFlags();
        LegMovementKinematics.Tuning tuning = LegMovementKinematics.Tuning.defaults();

        state.recordTickPosition(0.0, 0.0);
        state.recordTickPosition(0.0, 0.0);
        for (int f = 0; f < 30; f++) {
            LegMovementKinematics.updateRenderFrame(state, ctx, tuning, 0.0, 1.0 / 60.0);
        }
        assertEquals(LegMotion.GUN_IDLE, state.dominantMotion());
        assertTrue(state.activeWeight() > 0.95);
        assertEquals(-5.0, state.smoothedPose().lRotX, 0.25);
        assertEquals(10.0, state.smoothedPose().rRotX, 0.25);

        tuning.enableGunIdleStance = false;
        LegMovementKinematics.updateRenderFrame(state, ctx, tuning, 0.0, 1.0 / 60.0);
        double afterOneFrame = state.activeWeight();
        assertTrue(afterOneFrame > 0.5 && afterOneFrame < 0.98, "Expected smooth decay, got " + afterOneFrame);

        for (int f = 0; f < 120; f++) {
            LegMovementKinematics.updateRenderFrame(state, ctx, tuning, 0.0, 1.0 / 60.0);
        }
        assertEquals(0.0, state.activeWeight(), 1.0E-4);
        assertEquals(LegMotion.NONE, state.dominantMotion());
    }

    @Test
    void exponentialDampingIsFrameRateIndependentAndSmoothOnRapidStrafeReversal() {
        double tau = 0.12;
        double totalTime = 0.10;
        double v60 = 0.0;
        double a60 = LegMovementKinematics.computeDampingAlpha(totalTime / 6.0, tau);
        for (int i = 0; i < 6; i++) {
            v60 += (1.0 - v60) * a60;
        }
        double v240 = 0.0;
        double a240 = LegMovementKinematics.computeDampingAlpha(totalTime / 24.0, tau);
        for (int i = 0; i < 24; i++) {
            v240 += (1.0 - v240) * a240;
        }
        assertEquals(v60, v240, 1.0E-9, "Exponential damping must be frame-rate independent");

        LegMovementKinematics.PlayerLegState state = new LegMovementKinematics.PlayerLegState(1L, 2L, 0, 0.0, 0.0);
        LegMovementKinematics.ContextFlags ctx = new LegMovementKinematics.ContextFlags();
        LegMovementKinematics.Tuning tuning = LegMovementKinematics.Tuning.defaults();

        double x = 0.0;
        for (int t = 0; t < 5; t++) {
            x += 0.12;
            state.recordTickPosition(x, 0.0);
        }
        for (int f = 0; f < 30; f++) {
            LegMovementKinematics.updateRenderFrame(state, ctx, tuning, 0.0, 1.0 / 60.0);
        }
        assertEquals(LegMotion.WALK_LEFT, state.dominantMotion());
        double leftRotYBeforeSwitch = state.smoothedPose().lRotY;
        assertTrue(leftRotYBeforeSwitch < -40.0, "Expected left strafe yaw near -60°, got " + leftRotYBeforeSwitch);

        x -= 0.12;
        state.recordTickPosition(x, 0.0);
        LegMovementKinematics.updateRenderFrame(state, ctx, tuning, 0.0, 1.0 / 60.0);
        double leftRotYAfterOneFrame = state.smoothedPose().lRotY;

        assertEquals(LegMotion.WALK_RIGHT, state.dominantMotion());
        assertTrue(leftRotYAfterOneFrame > leftRotYBeforeSwitch);
        assertTrue(leftRotYAfterOneFrame < -30.0,
                "Expected smooth damped transition after 1 frame, got " + leftRotYAfterOneFrame);

        for (int f = 0; f < 30; f++) {
            LegMovementKinematics.updateRenderFrame(state, ctx, tuning, 0.0, 1.0 / 60.0);
        }
        assertTrue(state.smoothedPose().lRotY > 5.0,
                "Expected convergence toward right strafe yaw (+10°), got " + state.smoothedPose().lRotY);
    }

    @Test
    void crouchAndSprintToggleAndTeleportGuardWorkCorrectly() {
        LegMovementKinematics.Tuning tuning = LegMovementKinematics.Tuning.defaults();
        LegMovementKinematics.ContextFlags ctx = new LegMovementKinematics.ContextFlags();

        LegMovementKinematics.PlayerLegState tpState = new LegMovementKinematics.PlayerLegState(1L, 2L, 0, 0.0, 0.0);
        tpState.recordTickPosition(50.0, 0.0);
        assertEquals(0.0, tpState.smoothedSpeed(), 1.0E-6);

        LegMovementKinematics.PlayerLegState standState = new LegMovementKinematics.PlayerLegState(1L, 2L, 0, 0.0, 0.0);
        LegMovementKinematics.PlayerLegState crouchState = new LegMovementKinematics.PlayerLegState(1L, 2L, 0, 0.0, 0.0);
        for (int t = 1; t <= 4; t++) {
            standState.recordTickPosition(0.0, t * 0.10);
            crouchState.recordTickPosition(0.0, t * 0.06);
        }
        ctx.resetDefaults();
        for (int f = 0; f < 25; f++) {
            LegMovementKinematics.updateRenderFrame(standState, ctx, tuning, 0.0, 1.0 / 60.0);
        }
        ctx.crouching = true;
        for (int f = 0; f < 25; f++) {
            LegMovementKinematics.updateRenderFrame(crouchState, ctx, tuning, 0.0, 1.0 / 60.0);
        }
        assertTrue(crouchState.activeWeight() > 0.9);
        assertNotEquals(0.0, crouchState.smoothedPose().lRotX);

        tuning.enableWhileCrouching = false;
        LegMovementKinematics.updateRenderFrame(crouchState, ctx, tuning, 0.0, 1.0 / 60.0);
        assertEquals(0.0, crouchState.activeWeight(), 1.0E-6);

        tuning.enableWhileCrouching = true;
        tuning.enableWhileSprinting = false;
        ctx.resetDefaults();
        ctx.sprinting = true;
        LegMovementKinematics.updateRenderFrame(standState, ctx, tuning, 0.0, 1.0 / 60.0);
        assertEquals(0.0, standState.activeWeight(), 1.0E-6);
    }

    @Test
    void discreteSectorModeRespectsHysteresisAroundBoundaries() {
        LegMovementKinematics.PlayerLegState state = new LegMovementKinematics.PlayerLegState(1L, 2L, 0, 0.0, 0.0);
        LegMovementKinematics.ContextFlags ctx = new LegMovementKinematics.ContextFlags();
        LegMovementKinematics.Tuning tuning = LegMovementKinematics.Tuning.defaults();
        tuning.continuousDiagonalBlending = false;

        double z = 0.0;
        for (int t = 0; t < 4; t++) {
            z += 0.12;
            state.recordTickPosition(0.0, z);
        }
        LegMovementKinematics.updateRenderFrame(state, ctx, tuning, 0.0, 1.0 / 60.0);
        assertEquals(LegMotion.WALK_FORWARD, state.dominantMotion());

        double rad26 = Math.toRadians(26.0);
        double dx26 = -Math.sin(rad26) * 0.12;
        double dz26 = Math.cos(rad26) * 0.12;
        state.recordTickPosition(dx26, z + dz26);
        LegMovementKinematics.updateRenderFrame(state, ctx, tuning, 0.0, 1.0 / 60.0);
        assertEquals(LegMotion.WALK_FORWARD, state.dominantMotion());

        double rad35 = Math.toRadians(35.0);
        double dx35 = -Math.sin(rad35) * 0.12;
        double dz35 = Math.cos(rad35) * 0.12;
        state.recordTickPosition(dx26 + dx35, z + dz26 + dz35);
        LegMovementKinematics.updateRenderFrame(state, ctx, tuning, 0.0, 1.0 / 60.0);
        assertEquals(LegMotion.WALK_FORWARD_RIGHT, state.dominantMotion());
    }

    @Test
    void crouchIdleStanceIsTacticalGroundedAliveAndSmoothEvenAtLegacyScale() {
        LegMovementKinematics.Tuning tuning = LegMovementKinematics.Tuning.defaults();
        tuning.crouchStrideScale = 0.7; // Matches stale user TOML value
        LegMovementKinematics.ContextFlags ctx = new LegMovementKinematics.ContextFlags();
        LegMovementKinematics.PlayerLegState state = new LegMovementKinematics.PlayerLegState(1L, 2L, 0, 0.0, 0.0);

        // Start standing idle
        state.recordTickPosition(0.0, 0.0);
        state.recordTickPosition(0.0, 0.0);
        for (int f = 0; f < 30; f++) {
            LegMovementKinematics.updateRenderFrame(state, ctx, tuning, 0.0, 1.0 / 60.0);
        }
        assertEquals(-5.0, state.smoothedPose().lRotX, 0.25);
        assertEquals(10.0, state.smoothedPose().rRotX, 0.25);
        assertEquals(LegMovementKinematics.STANDING_LEG_BASE_Y, LegMovementKinematics.resolveBaseY(false), 1.0E-6);
        assertEquals(LegMovementKinematics.STANDING_LEG_BASE_Z, LegMovementKinematics.resolveBaseZ(false), 1.0E-6);

        // Enter crouch -> hip pivot locks directly to torso crouch socket & pose blends smoothly
        ctx.crouching = true;
        assertEquals(LegMovementKinematics.CROUCH_LEG_BASE_Y, LegMovementKinematics.resolveBaseY(true), 1.0E-6);
        assertEquals(LegMovementKinematics.CROUCH_LEG_BASE_Z, LegMovementKinematics.resolveBaseZ(true), 1.0E-6);

        LegMovementKinematics.updateRenderFrame(state, ctx, tuning, 0.0, 1.0 / 60.0);
        double midLeftPitch = state.smoothedPose().lRotX;
        assertTrue(midLeftPitch < -5.2 && midLeftPitch > -16.0,
                "Expected smooth blend from standing idle into crouched stance, got " + midLeftPitch);

        // Settle into crouched combat stance
        for (int f = 0; f < 40; f++) {
            LegMovementKinematics.updateRenderFrame(state, ctx, tuning, 0.0, 1.0 / 60.0);
        }
        assertTrue(state.crouchBlend() > 0.95);
        LegPose p = state.smoothedPose();
        // Clearly staggered tactical crouch (old stiff pose was only -5.3° / +8.1° = 13.4° split)
        assertTrue(p.lRotX <= -15.0, "Expected strong lead crouch pitch <= -15°, got " + p.lRotX);
        assertTrue(p.rRotX >= 20.0, "Expected strong rear brace crouch pitch >= 20°, got " + p.rRotX);
        assertTrue(p.rRotX - p.lRotX >= 38.0, "Expected wide tactical crouch split >= 38°, got " + (p.rRotX - p.lRotX));
        // Outward tactical toe turn & stance width
        assertTrue(p.lRotY < -6.0 && p.rRotY > 10.0, "Expected outward foot yaw, got L=" + p.lRotY + " R=" + p.rRotY);
        assertTrue(p.lx > 0.35 && p.rx < -0.45, "Expected widened crouched base, got lx=" + p.lx + " rx=" + p.rx);

        // Grounded foot contact check across full crouch-idle breathing cycle
        LegPose sample = new LegPose();
        double minLeftPitch = 999.0;
        double maxLeftPitch = -999.0;
        for (int i = 0; i < 60; i++) {
            LegMotionLibrary.sampleCrouchIdleInto(i / 60.0, sample);
            double leftFootY = LegMovementKinematics.CROUCH_LEG_BASE_Y + sample.ly
                    + 12.0 * Math.cos(Math.toRadians(sample.lRotX));
            double rightFootY = LegMovementKinematics.CROUCH_LEG_BASE_Y + sample.ry
                    + 12.0 * Math.cos(Math.toRadians(sample.rRotX));
            assertTrue(leftFootY >= 23.6 && leftFootY <= 24.2,
                    "Left crouch foot detached from floor: y=" + leftFootY);
            assertTrue(rightFootY >= 23.6 && rightFootY <= 24.2,
                    "Right crouch foot detached from floor: y=" + rightFootY);
            minLeftPitch = Math.min(minLeftPitch, sample.lRotX);
            maxLeftPitch = Math.max(maxLeftPitch, sample.lRotX);
        }
        // Subtle alive breathing variation
        assertTrue((maxLeftPitch - minLeftPitch) >= 2.0,
                "Expected subtle crouch-idle breathing sway, got range=" + (maxLeftPitch - minLeftPitch));

        // Phase wrap continuity for crouch idle
        LegPose start = new LegPose();
        LegPose end = new LegPose();
        LegMotionLibrary.sampleCrouchIdleInto(0.0, start);
        LegMotionLibrary.sampleCrouchIdleInto(0.99999, end);
        assertEquals(start.lRotX, end.lRotX, 5.0E-2);
        assertEquals(start.rRotX, end.rRotX, 5.0E-2);
    }

    @Test
    void crouchWalkForwardAndEightWayRemainExpressiveEvenAtLegacyScale() {
        LegMovementKinematics.Tuning tuning = LegMovementKinematics.Tuning.defaults();
        tuning.crouchStrideScale = 0.7; // Matches stale user TOML value
        LegMovementKinematics.ContextFlags ctx = new LegMovementKinematics.ContextFlags();
        ctx.crouching = true;

        LegMovementKinematics.PlayerLegState state = new LegMovementKinematics.PlayerLegState(1L, 2L, 0, 0.0, 0.0);
        double z = 0.0;
        for (int t = 0; t < 4; t++) {
            z += 0.06;
            state.recordTickPosition(0.0, z);
        }
        for (int f = 0; f < 40; f++) {
            LegMovementKinematics.updateRenderFrame(state, ctx, tuning, 0.0, 1.0 / 60.0);
        }
        double minL = 999.0;
        double maxL = -999.0;
        double minR = 999.0;
        double maxR = -999.0;
        for (int f = 0; f < 120; f++) {
            LegMovementKinematics.updateRenderFrame(state, ctx, tuning, 0.0, 1.0 / 60.0);
            LegPose p = state.smoothedPose();
            minL = Math.min(minL, p.lRotX);
            maxL = Math.max(maxL, p.lRotX);
            minR = Math.min(minR, p.rRotX);
            maxR = Math.max(maxR, p.rRotX);
        }
        double leftSpan = maxL - minL;
        double rightSpan = maxR - minR;
        // Old stiff crouch walk at 0.7 had only 24.9° / 27.6° span; new crouch gait is >= 34°
        assertTrue(leftSpan >= 34.0, "Expected expressive crouch-walk left swing span >= 34°, got " + leftSpan);
        assertTrue(rightSpan >= 34.0, "Expected expressive crouch-walk right swing span >= 34°, got " + rightSpan);
    }
}
