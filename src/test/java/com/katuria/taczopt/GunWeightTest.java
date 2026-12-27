package com.katuria.taczopt;

import org.junit.jupiter.api.Test;
import org.mods.gd656peek.PeekDynamics;

import static org.junit.jupiter.api.Assertions.*;

class GunWeightTest {
    @Test
    void missingDataReferenceAndDisabledEffectsAreNeutral() {
        for (float kg : new float[]{3.5F, 0, -1, Float.NaN, Float.POSITIVE_INFINITY}) {
            assertEquals(1F, GunWeight.peekDuration(kg, 1));
            assertEquals(1, GunWeight.effort(kg, 1));
        }
        assertEquals(1F, GunWeight.peekDuration(15.5F, 0));
        assertEquals(1, GunWeight.effort(1, 0));
        assertEquals(1, GunWeight.effort(10, Double.NaN));
    }

    @Test
    void smoothMonotonicAndBoundedEvenWithExtremePackValues() {
        for (double strength : new double[]{0.5, 1, 2, 10}) {
            float duration = 0.8F;
            double effort = 0.65;
            for (int i = 1; i <= 10000; i++) {
                float weight = i / 100F;
                assertTrue(GunWeight.peekDuration(weight, strength) >= duration);
                assertTrue(GunWeight.effort(weight, strength) >= effort);
                duration = GunWeight.peekDuration(weight, strength);
                effort = GunWeight.effort(weight, strength);
                assertTrue(duration <= 1.4F && effort <= 1.65);
            }
        }
        assertEquals(1.4F, GunWeight.peekDuration(Float.MAX_VALUE, 2));
        assertEquals(1.65, GunWeight.effort(Float.MAX_VALUE, 2));
    }

    private static float response(float kg, float initial, float target, float floor) {
        var channel = new PeekDynamics.Channel();
        channel.snapTo(initial);
        var params = new PeekDynamics.Params(0.5F, 0.3F, 0.7F, floor, 0.6F, 1.35F,
                GunWeight.peekDuration(kg, 1));
        for (int i = 0; i < 24; i++) channel.step(target, 1F / 120, params);
        return channel.value();
    }

    @Test
    void weightAffectsEntryAndSwitchNotReleaseOrMinimumDuration() {
        for (float start : new float[]{0, -1}) {
            assertTrue(response(1, start, 1, 0.25F) > response(3.5F, start, 1, 0.25F));
            assertTrue(response(3.5F, start, 1, 0.25F) > response(8, start, 1, 0.25F));
        }
        assertEquals(response(1, 1, 0, 0.25F), response(8, 1, 0, 0.25F));
        assertEquals(response(1, 0, 1, 0.6F), response(3.5F, 0, 1, 0.6F));
    }
}
