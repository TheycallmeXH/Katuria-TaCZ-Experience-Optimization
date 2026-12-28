package com.katuria.taczopt.client;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class GunUpdateGuardTest {
    private final GunUpdateGuard guard = new GunUpdateGuard();

    @Test
    void missingHandPassReleasesStaleTuckOnlyInOpenSpace() {
        float open = 0.9884708F, wall = open;
        assertFalse(guard.needsTuckUpdate(true, open));
        for (int i = 0; i < 7; i++) {
            if (guard.needsTuckUpdate(false, open)) {
                // TaCZ Additions 1.3.7 advance(current, target, 0.05).
                open += (0 - open) * 0.36F;
                wall += (1 - wall) * 0.36F;
            }
        }
        assertTrue(open < 0.5F);
        assertTrue(wall > 0.98F);
        assertFalse(guard.needsTuckUpdate(true, wall));
        assertFalse(guard.needsTuckUpdate(false, wall));
        assertFalse(guard.needsTuckUpdate(false, 0));
    }

    @Test
    void halfAimNeedsFourMissedTicksWithAdvancingGunClock() {
        for (int i = 0; i < 4; i++) {
            assertFalse(guard.needsAimUpdate(100, 100 + i * 50, true, 0.5F, false));
        }
        assertTrue(guard.needsAimUpdate(100, 300, true, 0.5F, false));
        assertFalse(guard.needsAimUpdate(301, 350, true, 0.6F, false));
        guard.reset();
        for (int i = 0; i < 20; i++) {
            assertFalse(guard.needsAimUpdate(300, 300, false, 0.5F, true));
            assertFalse(guard.needsAimUpdate(300, 900, false, 0, false));
        }
    }

    @Test
    void normalLongAdsAndDrawNeverReceiveAnExtraTick() {
        for (int i = 1; i <= 100; i++) {
            assertFalse(guard.needsAimUpdate(i * 50, i * 50 + 250, true, i / 100F, true));
        }
    }

    @Test
    void nonFiniteTuckProgressForcesImmediateRefreshEvenWhenRendered() {
        assertTrue(guard.needsTuckUpdate(true, Float.NaN));
        assertTrue(guard.needsTuckUpdate(false, Float.POSITIVE_INFINITY));
        assertTrue(guard.needsTuckUpdate(true, Float.NEGATIVE_INFINITY));
    }

    @Test
    void uninitializedAimStampRecoversAfterFourMissedTicksWhenPendingOrLocked() {
        for (int i = 0; i < 4; i++) {
            assertFalse(guard.needsAimUpdate(-1L, 1000L + i * 50L, true, 0.0F, false));
        }
        assertTrue(guard.needsAimUpdate(-1L, 1200L, true, 0.0F, false));

        guard.reset();
        for (int i = 0; i < 10; i++) {
            assertFalse(guard.needsAimUpdate(-1L, 0L, true, 0.0F, true));
        }

        guard.reset();
        for (int i = 0; i < 4; i++) {
            assertFalse(guard.needsAimUpdate(500L, 500L + i * 50L, false, Float.NaN, false));
        }
        assertTrue(guard.needsAimUpdate(500L, 700L, false, Float.NaN, false));
    }

    @Test
    void stationaryPoseIncludesStandingAndCrouchingOnly() {
        assertTrue(GunUpdateGuard.isStationaryPose(true, false));
        assertTrue(GunUpdateGuard.isStationaryPose(false, true));
        assertFalse(GunUpdateGuard.isStationaryPose(false, false));
    }

    @Test
    void jumpingSwaySanitizersEliminateZeroPartialTickAndNonFinitePoisoning() {
        assertEquals(1.0F, GunUpdateGuard.sanitizeSwayPartialTick(0.0F));
        assertEquals(1.0F, GunUpdateGuard.sanitizeSwayPartialTick(-0.25F));
        assertEquals(1.0F, GunUpdateGuard.sanitizeSwayPartialTick(1.0E-6F));
        assertEquals(1.0F, GunUpdateGuard.sanitizeSwayPartialTick(Float.NaN));
        assertEquals(1.0F, GunUpdateGuard.sanitizeSwayPartialTick(Float.POSITIVE_INFINITY));
        assertEquals(0.5F, GunUpdateGuard.sanitizeSwayPartialTick(0.5F));
        assertEquals(1.0F, GunUpdateGuard.sanitizeSwayPartialTick(1.0F));

        assertEquals(0.0F, GunUpdateGuard.sanitizeSwayProgress(Float.NaN));
        assertEquals(0.0F, GunUpdateGuard.sanitizeSwayProgress(Float.NEGATIVE_INFINITY));
        assertEquals(0.75F, GunUpdateGuard.sanitizeSwayProgress(0.75F));

        assertEquals(0.0F, GunUpdateGuard.sanitizeSwayTarget(Float.NaN));
        assertEquals(0.0F, GunUpdateGuard.sanitizeSwayTarget(Float.POSITIVE_INFINITY));
        assertEquals(-1.5F, GunUpdateGuard.sanitizeSwayTarget(-1.5F));
    }
}
