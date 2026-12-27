package org.mods.gd656peek.client;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PeekInputSyncTest {
    @Test
    void onlyHeldInputNeedsHeartbeats() {
        var sync = new PeekHandler.InputSync();
        int[] sent = new int[3];
        for (int tick = 1; tick <= 3600; tick++) {
            int phase = (tick - 1) / 1200;
            int direction = phase == 1 ? 1 : 0;
            if (sync.update(tick, direction, false, 15 * direction, direction)) {
                sent[phase]++;
            }
        }
        assertArrayEquals(new int[] {1, 121, 1}, sent);
        sync.reset();
        assertTrue(sync.update(3601, 0, false, 0, 0));
    }

    @Test
    void switchesReleasesAndAccumulatedChangesAreImmediate() {
        var sync = new PeekHandler.InputSync();
        assertTrue(sync.update(1, -1, false, -15, 1));
        assertTrue(sync.update(2, 1, false, 15, 1));
        assertTrue(sync.update(3, 1, true, 15, 1));
        assertFalse(sync.update(4, 1, true, 15.04F, 0.98F));
        assertTrue(sync.update(5, 1, true, 15.06F, 0.98F));
        assertTrue(sync.update(6, 1, true, 15.06F, 0.94F));
        assertTrue(sync.update(7, 0, false, 0, 0));
        assertFalse(sync.update(10, 0, false, 0, 0));
    }
}
