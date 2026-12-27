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
}
