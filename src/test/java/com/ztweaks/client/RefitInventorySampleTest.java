package com.ztweaks.client;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RefitInventorySampleTest {
    @Test
    void stableInventoryIsCheckedOncePerTickEvenAtHighFrameRates() {
        for (int fps : new int[]{60, 120, 240}) {
            var sample = new ZtRefitScreen.InventorySample();
            int scans = 0;
            int rebuilds = 0;
            for (int frame = 0; frame < fps; frame++) {
                int tick = frame * 20 / fps;
                if (!sample.current(tick, 0)) {
                    scans++;
                    if (sample.update(tick, 0, 0)) rebuilds++;
                }
            }
            assertEquals(20, scans);
            assertEquals(1, rebuilds);
        }
    }

    @Test
    void revisionChangesRefreshNowAndSilentSlotUpdatesRefreshNextTick() {
        var sample = new ZtRefitScreen.InventorySample();
        assertTrue(sample.update(10, 1, 123));
        assertFalse(sample.current(10, 2));
        assertTrue(sample.update(10, 2, 456));
        assertTrue(sample.current(10, 2));
        assertFalse(sample.current(11, 2));
        assertTrue(sample.update(11, 2, 123));
        assertFalse(sample.update(11, 3, 123));
    }
}
