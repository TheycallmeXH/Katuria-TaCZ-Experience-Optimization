package com.katuria.taczopt.animation.door;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class DoorReachCurveTest {

    @Test
    void envelopeStartsAndEndsAtExactZeroWithThreeDistinctPhases() {
        DoorReachCurve.EnvelopeSample before = DoorReachCurve.evaluateEnvelope(-0.1f);
        DoorReachCurve.EnvelopeSample start = DoorReachCurve.evaluateEnvelope(0.0f);
        DoorReachCurve.EnvelopeSample end = DoorReachCurve.evaluateEnvelope(1.0f);
        DoorReachCurve.EnvelopeSample after = DoorReachCurve.evaluateEnvelope(1.2f);
        DoorReachCurve.EnvelopeSample nan = DoorReachCurve.evaluateEnvelope(Float.NaN);

        for (DoorReachCurve.EnvelopeSample s : new DoorReachCurve.EnvelopeSample[]{before, start, end, after, nan}) {
            assertEquals(DoorReachCurve.Phase.IDLE, s.phase());
            assertEquals(0.0f, s.reachWeight(), 1e-6f);
            assertEquals(0.0f, s.pressImpulse(), 1e-6f);
        }

        // Reach phase (monotonically increasing up to 1.0)
        float prev = 0.0f;
        for (int i = 1; i <= 10; i++) {
            float p = (DoorReachCurve.DEFAULT_REACH_FRACTION * i) / 10.0f;
            DoorReachCurve.EnvelopeSample sample = DoorReachCurve.evaluateEnvelope(p);
            assertEquals(DoorReachCurve.Phase.REACH, sample.phase());
            assertTrue(sample.reachWeight() >= prev, "Reach phase must increase monotonically");
            prev = sample.reachWeight();
        }
        assertEquals(1.0f, prev, 1e-5f);

        // Hold phase (sustained peak weight = 1.0 with positive press impulse at midpoint)
        float holdMid = DoorReachCurve.DEFAULT_REACH_FRACTION + DoorReachCurve.DEFAULT_HOLD_FRACTION * 0.5f;
        DoorReachCurve.EnvelopeSample hold = DoorReachCurve.evaluateEnvelope(holdMid);
        assertEquals(DoorReachCurve.Phase.HOLD, hold.phase());
        assertEquals(1.0f, hold.reachWeight(), 1e-5f);
        assertEquals(1.0f, hold.pressImpulse(), 1e-4f);

        // Return phase (monotonically decreasing back toward 0.0)
        float returnStart = DoorReachCurve.DEFAULT_REACH_FRACTION + DoorReachCurve.DEFAULT_HOLD_FRACTION;
        float prevReturn = 1.0f;
        for (int i = 1; i < 10; i++) {
            float p = returnStart + (1.0f - returnStart) * (i / 10.0f);
            DoorReachCurve.EnvelopeSample sample = DoorReachCurve.evaluateEnvelope(p);
            assertEquals(DoorReachCurve.Phase.RETURN, sample.phase());
            assertTrue(sample.reachWeight() <= prevReturn, "Return phase must decrease monotonically");
            prevReturn = sample.reachWeight();
        }
        assertTrue(prevReturn < 0.05f, "Return phase should smoothly approach zero before t=1.0");
    }

    @Test
    void firstPersonHandPoseHasNoPopAtBoundariesAndScalesWithIntensity() {
        DoorReachCurve.FirstPersonHandPose atStart =
                DoorReachCurve.sampleFirstPersonTaczHand(0.0f, 1.0f, DoorBlockClassifier.DoorKind.DOOR);
        DoorReachCurve.FirstPersonHandPose atEnd =
                DoorReachCurve.sampleFirstPersonTaczHand(1.0f, 1.0f, DoorBlockClassifier.DoorKind.DOOR);

        assertEquals(DoorReachCurve.FirstPersonHandPose.NEUTRAL, atStart);
        assertEquals(DoorReachCurve.FirstPersonHandPose.NEUTRAL, atEnd);

        DoorReachCurve.FirstPersonHandPose normal =
                DoorReachCurve.sampleFirstPersonTaczHand(0.45f, 1.0f, DoorBlockClassifier.DoorKind.DOOR);
        DoorReachCurve.FirstPersonHandPose half =
                DoorReachCurve.sampleFirstPersonTaczHand(0.45f, 0.5f, DoorBlockClassifier.DoorKind.DOOR);

        assertEquals(DoorReachCurve.Phase.HOLD, normal.phase());
        assertTrue(normal.tz() < -0.2f, "Hand should extend forward (-Z)");
        assertEquals(normal.tx() * 0.5f, half.tx(), 1e-5f);
        assertEquals(normal.rotXDeg() * 0.5f, half.rotXDeg(), 1e-5f);

        DoorReachCurve.FirstPersonHandPose trapdoor =
                DoorReachCurve.sampleFirstPersonTaczHand(0.45f, 1.0f, DoorBlockClassifier.DoorKind.TRAPDOOR);
        assertTrue(trapdoor.ty() < normal.ty(), "Trapdoor reach should angle slightly lower than standard door");
    }

    @Test
    void firstPersonGunTiltIsSubtleAndRespectsZeroStrength() {
        DoorReachCurve.FirstPersonGunPose disabled = DoorReachCurve.sampleFirstPersonGunTilt(0.45f, 0.0f);
        assertEquals(DoorReachCurve.FirstPersonGunPose.NEUTRAL, disabled);

        DoorReachCurve.FirstPersonGunPose active = DoorReachCurve.sampleFirstPersonGunTilt(0.45f, 0.35f);
        assertTrue(active.weight() > 0.9f);
        assertTrue(active.ty() < 0.0f, "Gun should dip slightly when support hand leaves foregrip");
        assertTrue(Math.abs(active.rotZDeg()) > 0.5f && Math.abs(active.rotZDeg()) < 5.0f,
                "Gun roll should stay subtle at default 0.35 strength");
    }

    @Test
    void thirdPersonArmPoseMirrorsLeftVsRightAndAdaptsToHeadPitch() {
        DoorReachCurve.ThirdPersonArmPose leftNeutral =
                DoorReachCurve.sampleThirdPersonArm(0.45f, 1.0f, 0.0f, DoorBlockClassifier.DoorKind.DOOR, true);
        DoorReachCurve.ThirdPersonArmPose rightNeutral =
                DoorReachCurve.sampleThirdPersonArm(0.45f, 1.0f, 0.0f, DoorBlockClassifier.DoorKind.DOOR, false);

        assertEquals(DoorReachCurve.Phase.HOLD, leftNeutral.phase());
        assertEquals(1.0f, leftNeutral.blendWeight(), 1e-5f);
        assertEquals(leftNeutral.targetXRotRad(), rightNeutral.targetXRotRad(), 1e-5f);
        assertEquals(-leftNeutral.targetYRotRad(), rightNeutral.targetYRotRad(), 1e-5f);
        assertEquals(-leftNeutral.targetZRotRad(), rightNeutral.targetZRotRad(), 1e-5f);
        assertEquals(-leftNeutral.offsetX(), rightNeutral.offsetX(), 1e-5f);
        assertTrue(leftNeutral.offsetZ() < 0.0f, "Third-person arm should extend forward (-Z)");

        DoorReachCurve.ThirdPersonArmPose lookingDown =
                DoorReachCurve.sampleThirdPersonArm(0.45f, 1.0f, 40.0f, DoorBlockClassifier.DoorKind.DOOR, true);
        DoorReachCurve.ThirdPersonArmPose lookingUp =
                DoorReachCurve.sampleThirdPersonArm(0.45f, 1.0f, -40.0f, DoorBlockClassifier.DoorKind.DOOR, true);
        assertTrue(lookingDown.targetXRotRad() > leftNeutral.targetXRotRad());
        assertTrue(lookingUp.targetXRotRad() < leftNeutral.targetXRotRad());
    }

    @Test
    void containerAndSwitchProfilesHaveDistinctTimingKinematicsAndSmoothAbortFade() {
        int doorMs = DoorReachCurve.recommendedDurationMs(280, DoorBlockClassifier.DoorKind.DOOR);
        int containerMs = DoorReachCurve.recommendedDurationMs(280, DoorBlockClassifier.DoorKind.CONTAINER);
        int switchMs = DoorReachCurve.recommendedDurationMs(280, DoorBlockClassifier.DoorKind.SWITCH);
        assertTrue(switchMs < doorMs && switchMs < containerMs,
                "Switch press should be crisper/faster than door/container reach");

        // Switch press is more compact than heavy door shove
        DoorReachCurve.FirstPersonHandPose doorHold =
                DoorReachCurve.sampleFirstPersonTaczHand(0.48f, 1.0f, DoorBlockClassifier.DoorKind.DOOR);
        DoorReachCurve.FirstPersonHandPose switchHold =
                DoorReachCurve.sampleFirstPersonTaczHand(0.48f, 1.0f, DoorBlockClassifier.DoorKind.SWITCH);
        DoorReachCurve.FirstPersonHandPose containerHold =
                DoorReachCurve.sampleFirstPersonTaczHand(0.48f, 1.0f, DoorBlockClassifier.DoorKind.CONTAINER);
        assertTrue(Math.abs(switchHold.tx()) < Math.abs(doorHold.tx()));
        assertTrue(containerHold.rotXDeg() > doorHold.rotXDeg(), "Container lift angles wrist upward at contact");

        // Smooth abort fade eases smoothly from 1.0 down to 0.0
        assertEquals(1.0f, DoorReachCurve.evaluateAbortFadeMultiplier(0L, 85L), 1e-5f);
        float midFade = DoorReachCurve.evaluateAbortFadeMultiplier(42L, 85L);
        assertTrue(midFade > 0.35f && midFade < 0.65f);
        assertEquals(0.0f, DoorReachCurve.evaluateAbortFadeMultiplier(85L, 85L), 1e-5f);
    }
}
