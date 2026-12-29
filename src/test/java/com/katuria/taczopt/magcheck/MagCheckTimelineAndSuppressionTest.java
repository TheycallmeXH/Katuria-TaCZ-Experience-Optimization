package com.katuria.taczopt.magcheck;

import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MagCheckTimelineAndSuppressionTest {
    @Test
    void threePhaseTimelineStartsAndEndsCleanlyAtIdentity() {
        float peak = 0.65F;
        float eEnd = 0.30F;
        float iEnd = 0.66F;

        MagCheckTimelineMath.TimelineSample start = MagCheckTimelineMath.evaluate(0.0F, peak, eEnd, iEnd);
        assertEquals(MagCheckPhase.EXTRACT, start.phase());
        assertEquals(0.0F, start.reloadSampleTime(), 1e-4F);
        assertEquals(0.0F, start.inspectBlend(), 1e-4F);
        assertEquals(0.0F, start.slapImpulseWeight(), 1e-4F);

        MagCheckTimelineMath.TimelineSample midInspect = MagCheckTimelineMath.evaluate(0.48F, peak, eEnd, iEnd);
        assertEquals(MagCheckPhase.INSPECT, midInspect.phase());
        assertEquals(peak, midInspect.reloadSampleTime(), 1e-4F);
        assertTrue(midInspect.inspectBlend() > 0.95F);
        assertEquals(0.0F, midInspect.slapImpulseWeight(), 1e-4F);

        // Beat 2 secondary wrist glance peaks in the second half of INSPECT and returns cleanly to zero
        MagCheckTimelineMath.TimelineSample beat1 = MagCheckTimelineMath.evaluate(0.38F, peak, eEnd, iEnd);
        MagCheckTimelineMath.TimelineSample beat2 = MagCheckTimelineMath.evaluate(0.55F, peak, eEnd, iEnd);
        assertTrue(beat2.glanceRoll() > 0.65F, "Beat 2 glanceRoll should peak in second half of INSPECT");
        assertTrue(beat1.glanceRoll() < 0.05F, "Beat 1 should hold clean feed-lips angle before glanceRoll");

        // Late Phase 3 delivers a positive palm-slap impulse & gun counter-kick
        MagCheckTimelineMath.TimelineSample slapMoment = MagCheckTimelineMath.evaluate(0.90F, peak, eEnd, iEnd);
        assertEquals(MagCheckPhase.RESEAT, slapMoment.phase());
        assertEquals(0.0F, slapMoment.reloadSampleTime(), 1e-4F);
        assertTrue(slapMoment.slapImpulseWeight() > 0.1F);
        assertTrue(Math.abs(slapMoment.gunKickWeight()) > 0.05F);

        // Exact end settles strictly to zero
        MagCheckTimelineMath.TimelineSample end = MagCheckTimelineMath.evaluate(1.0F, peak, eEnd, iEnd);
        assertEquals(MagCheckPhase.RESEAT, end.phase());
        assertEquals(0.0F, end.reloadSampleTime(), 1e-4F);
        assertEquals(0.0F, end.inspectBlend(), 1e-4F);
        assertEquals(0.0F, end.slapImpulseWeight(), 1e-4F);
        assertEquals(0.0F, end.gunKickWeight(), 1e-4F);
    }

    @Test
    void abortFadeSmoothlyDecaysOver90ms() {
        assertEquals(1.0F, MagCheckTimelineMath.evaluateAbortFade(0L, 90L), 1e-5F);
        float mid = MagCheckTimelineMath.evaluateAbortFade(45L, 90L);
        assertEquals(0.5F, mid, 1e-3F);
        assertEquals(0.0F, MagCheckTimelineMath.evaluateAbortFade(90L, 90L), 1e-5F);
        assertEquals(0.0F, MagCheckTimelineMath.evaluateAbortFade(200L, 90L), 1e-5F);
    }

    @Test
    void peakDetectorFindsClearExtractionBeforeOffscreenDiscardSpike() {
        float[] times = {0.0F, 0.15F, 0.30F, 0.45F, 0.60F, 0.70F, 0.80F, 1.20F, 2.00F};
        // Smooth extraction up to 0.34 blocks at t=0.60s, then sudden off-screen drop spike to 2.50 at t=0.70s
        float[] disps = {0.0F, 0.05F, 0.15F, 0.26F, 0.34F, 2.50F, 2.80F, 0.30F, 0.00F};

        float peak = MagCheckTimelineMath.detectExtractionPeakTime(times, disps, 2.0F, 0.12F, 0.58F);
        assertEquals(0.60F, peak, 1e-4F);
    }

    @Test
    void quaternionOperationsPreserveUnitNormAndShortestArc() {
        float[] a = MagCheckTimelineMath.eulerDegToQuat(10.0F, -20.0F, 15.0F);
        float[] b = MagCheckTimelineMath.eulerDegToQuat(-15.0F, 25.0F, -10.0F);
        float[] prod = MagCheckTimelineMath.multiplyQuat(a, b);
        float[] mid = MagCheckTimelineMath.slerpQuat(a, b, 0.5F);

        float prodNorm = prod[0] * prod[0] + prod[1] * prod[1] + prod[2] * prod[2] + prod[3] * prod[3];
        float midNorm = mid[0] * mid[0] + mid[1] * mid[1] + mid[2] * mid[2] + mid[3] * mid[3];
        assertEquals(1.0F, prodNorm, 1e-4F);
        assertEquals(1.0F, midNorm, 1e-4F);
    }

    @Test
    void suppressionEvaluatorEnforcesAllCombatAndMovementGates() {
        MagCheckSuppressionEvaluator.Context ok = MagCheckSuppressionEvaluator.Context.builder().build();
        assertTrue(MagCheckSuppressionEvaluator.isAllowed(ok));

        assertEquals(MagCheckSuppressionEvaluator.Reason.DISABLED,
                MagCheckSuppressionEvaluator.evaluate(MagCheckSuppressionEvaluator.Context.builder().featureEnabled(false).build()));
        assertEquals(MagCheckSuppressionEvaluator.Reason.NOT_HOLDING_GUN,
                MagCheckSuppressionEvaluator.evaluate(MagCheckSuppressionEvaluator.Context.builder().holdingTaczGun(false).build()));
        assertEquals(MagCheckSuppressionEvaluator.Reason.UNSUPPORTED_WEAPON,
                MagCheckSuppressionEvaluator.evaluate(MagCheckSuppressionEvaluator.Context.builder().weaponSupported(false).build()));
        assertEquals(MagCheckSuppressionEvaluator.Reason.SCREEN_OPEN,
                MagCheckSuppressionEvaluator.evaluate(MagCheckSuppressionEvaluator.Context.builder().screenOpen(true).build()));
        assertEquals(MagCheckSuppressionEvaluator.Reason.BLOCKING_MOVEMENT_OR_PARKOUR,
                MagCheckSuppressionEvaluator.evaluate(MagCheckSuppressionEvaluator.Context.builder().parCoolBlockingAction(true).build()));
        assertEquals(MagCheckSuppressionEvaluator.Reason.SHOOTING,
                MagCheckSuppressionEvaluator.evaluate(MagCheckSuppressionEvaluator.Context.builder().shooting(true).build()));
        assertEquals(MagCheckSuppressionEvaluator.Reason.ADS_ACTIVE,
                MagCheckSuppressionEvaluator.evaluate(MagCheckSuppressionEvaluator.Context.builder().aiming(true).build()));
        assertEquals(MagCheckSuppressionEvaluator.Reason.ADS_ACTIVE,
                MagCheckSuppressionEvaluator.evaluate(MagCheckSuppressionEvaluator.Context.builder().aimingProgress(0.20F).build()));
        assertEquals(MagCheckSuppressionEvaluator.Reason.RELOADING_OR_BOLTING,
                MagCheckSuppressionEvaluator.evaluate(MagCheckSuppressionEvaluator.Context.builder().reloading(true).build()));
        assertEquals(MagCheckSuppressionEvaluator.Reason.MELEE_ACTIVE,
                MagCheckSuppressionEvaluator.evaluate(MagCheckSuppressionEvaluator.Context.builder().meleeActive(true).build()));
        assertEquals(MagCheckSuppressionEvaluator.Reason.DRAWING_WEAPON,
                MagCheckSuppressionEvaluator.evaluate(MagCheckSuppressionEvaluator.Context.builder().drawing(true).build()));
    }

    @Test
    void networkPacketsRoundTripAndProtocolIsV1() {
        assertEquals("1", MagCheckNetwork.getProtocolVersion());

        FriendlyByteBuf buf1 = new FriendlyByteBuf(Unpooled.buffer());
        MagCheckNetwork.MagCheckActionPacket action = new MagCheckNetwork.MagCheckActionPacket(true, 1650, 2);
        MagCheckNetwork.MagCheckActionPacket.encode(action, buf1);
        MagCheckNetwork.MagCheckActionPacket decodedAction = MagCheckNetwork.MagCheckActionPacket.decode(buf1);
        assertEquals(action, decodedAction);

        FriendlyByteBuf buf2 = new FriendlyByteBuf(Unpooled.buffer());
        MagCheckNetwork.MagCheckBroadcastPacket bc = new MagCheckNetwork.MagCheckBroadcastPacket(42, false, 1500, 1);
        MagCheckNetwork.MagCheckBroadcastPacket.encode(bc, buf2);
        MagCheckNetwork.MagCheckBroadcastPacket decodedBc = MagCheckNetwork.MagCheckBroadcastPacket.decode(buf2);
        assertEquals(bc, decodedBc);

        MagCheckHudSnapshot snap = new MagCheckHudSnapshot(
                true, MagCheckPhase.INSPECT, 0.5F, 1.0F, 15, 30, true, 1,
                "tacz:m4a1", "ar_straight", true, 0.55F, 0.62F
        );
        assertEquals(0.5F, snap.fillFraction(), 1e-5F);
        assertFalse(MagCheckHudSnapshot.INACTIVE.active());
    }
}
