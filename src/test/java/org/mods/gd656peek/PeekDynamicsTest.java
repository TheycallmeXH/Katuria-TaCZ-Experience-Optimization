package org.mods.gd656peek;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PeekDynamicsTest {

    @Test
    void doubleDampedConvergesToTargetAndReturnsCleanlyWithoutOvershoot() {
        PeekDynamics.Channel ch = new PeekDynamics.Channel();
        PeekDynamics.Params params = PeekDynamics.Params.defaults();

        float peak = 0.0F;
        for (int i = 0; i < 180; i++) {
            float val = ch.step(1.0F, 1.0F / 120.0F, params);
            peak = Math.max(peak, val);
        }
        assertEquals(1.0F, ch.value(), 0.02F, "Double-damped channel should converge cleanly to +1");
        assertTrue(peak <= 1.005F, "Double-damped C2 curve must not overshoot, peak=" + peak);

        for (int i = 0; i < 180; i++) {
            ch.step(0.0F, 1.0F / 120.0F, params);
        }
        assertEquals(0.0F, ch.value(), 0.02F, "Double-damped channel should return cleanly to 0");
    }

    @Test
    void doubleDampedIsFrameRateIndependent() {
        PeekDynamics.Params params = PeekDynamics.Params.defaults();
        PeekDynamics.Channel ch60 = new PeekDynamics.Channel();
        PeekDynamics.Channel ch240 = new PeekDynamics.Channel();

        for (int i = 0; i < 15; i++) {
            ch60.step(1.0F, 0.01F, params);
        }
        for (int i = 0; i < 60; i++) {
            ch240.step(1.0F, 0.0025F, params);
        }

        assertEquals(ch60.value(), ch240.value(), 0.02F, "60Hz and 240Hz curves should match closely");
    }

    @Test
    void rapidLeftToRightSwitchHasC2SmoothZeroCrossing() {
        PeekDynamics.Channel ch = new PeekDynamics.Channel();
        PeekDynamics.Params params = PeekDynamics.Params.defaults();
        ch.snapTo(-1.0F);

        float dt = 1.0F / 120.0F;
        float prevDelta = 0.0F;
        float maxDeltaChange = 0.0F;
        float prevVal = ch.value();
        boolean crossedZero = false;
        float zeroCrossRatio = 1.0F;

        for (int i = 0; i < 160; i++) {
            float next = ch.step(1.0F, dt, params);
            float delta = next - prevVal;
            if (prevVal <= 0.0F && next >= 0.0F) {
                crossedZero = true;
                zeroCrossRatio = prevDelta > 1.0E-5F ? delta / prevDelta : 1.0F;
            }
            if (i > 2) {
                maxDeltaChange = Math.max(maxDeltaChange, Math.abs(delta - prevDelta));
            }
            prevDelta = delta;
            prevVal = next;
        }

        assertTrue(crossedZero, "Should cross zero smoothly");
        assertTrue(
            zeroCrossRatio >= 0.80F && zeroCrossRatio <= 1.20F,
            "Expected C2-smooth velocity across zero, got ratio " + zeroCrossRatio
        );
        assertTrue(maxDeltaChange < 0.03F, "Expected silky bounded acceleration, got " + maxDeltaChange);
        assertEquals(1.0F, ch.value(), 0.03F);
    }

    @Test
    void tensionExponentShapesResponseSpeed() {
        PeekDynamics.Channel fast = new PeekDynamics.Channel();
        PeekDynamics.Channel silky = new PeekDynamics.Channel();
        PeekDynamics.Params fastP = new PeekDynamics.Params(0.24F, 0.20F, 0.95F, 0.0F, 0.95F, 1.50F);
        PeekDynamics.Params silkyP = new PeekDynamics.Params(0.24F, 0.20F, 0.95F, 0.0F, 0.95F, 0.70F);
        for (int i = 0; i < 12; i++) {
            fast.step(1.0F, 0.01F, fastP);
            silky.step(1.0F, 0.01F, silkyP);
        }
        assertTrue(fast.value() > silky.value() + 0.08F, "Higher tension should accelerate faster");
    }

    @Test
    void continuousWallClearanceNudgesTrackSmoothly() {
        PeekDynamics.Channel ch = new PeekDynamics.Channel();
        PeekDynamics.Params params = PeekDynamics.Params.defaults();
        ch.snapTo(1.0F);
        float target = 1.0F;
        for (int i = 0; i < 60; i++) {
            target = Math.max(0.50F, target - 0.02F);
            ch.step(target, 0.01F, params);
        }
        assertEquals(0.50F, ch.value(), 0.04F, "Channel must smoothly track continuous wall clearance nudges");
    }

    @Test
    void midFlightReleaseReboundsImmediatelyWithoutOutwardHesitation() {
        PeekDynamics.Channel ch = new PeekDynamics.Channel();
        PeekDynamics.Params params = PeekDynamics.Params.defaults();
        float dt = 1.0F / 120.0F;
        for (int i = 0; i < 16; i++) {
            ch.step(1.0F, dt, params);
        }
        float atRelease = ch.value();
        assertTrue(atRelease > 0.15F, "Expected meaningful outward lean before release");

        float firstReturnStep = ch.step(0.0F, dt, params);
        assertTrue(
            firstReturnStep <= atRelease + 1.0E-4F,
            "Must not bulge outward after release: " + atRelease + " -> " + firstReturnStep
        );
        float secondReturnStep = ch.step(0.0F, dt, params);
        assertTrue(
            secondReturnStep < atRelease,
            "Must start returning immediately without hesitation: " + atRelease + " -> " + secondReturnStep
        );
    }

    @Test
    void returnDurationIsNotArtificiallyDelayedByServerMinDuration() {
        PeekDynamics.Params params = new PeekDynamics.Params(0.12F, 0.10F, 0.90F, 0.25F, 0.95F, 1.0F);
        assertEquals(0.25F, PeekDynamics.resolveEffectiveDuration(0.0F, 1.0F, params), 1.0E-4F);
        assertEquals(0.10F, PeekDynamics.resolveEffectiveDuration(1.0F, 0.0F, params), 1.0E-4F);
    }

    @Test
    void handlesLagSpikesAndNonFiniteInputsSafely() {
        PeekDynamics.Channel ch = new PeekDynamics.Channel();
        PeekDynamics.Params params = PeekDynamics.Params.defaults();
        float val = ch.step(1.0F, 2.5F, params);
        assertTrue(Float.isFinite(val));
        assertTrue(Math.abs(val) <= 1.05F);

        float afterNan = ch.step(Float.NaN, Float.NaN, params);
        assertTrue(Float.isFinite(afterNan));
    }
}
