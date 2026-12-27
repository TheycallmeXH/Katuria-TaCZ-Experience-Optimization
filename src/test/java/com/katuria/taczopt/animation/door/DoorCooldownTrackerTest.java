package com.katuria.taczopt.animation.door;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class DoorCooldownTrackerTest {

    @Test
    void deduplicatesSameBlockAcrossBothHandsAndEnforcesCooldown() {
        DoorCooldownTracker tracker = new DoorCooldownTracker();
        UUID player = UUID.randomUUID();
        long doorPos = DoorCooldownTracker.packBlockPos(12, 64, -30);
        long otherDoorPos = DoorCooldownTracker.packBlockPos(13, 64, -30);

        // First trigger succeeds (MAIN_HAND)
        assertTrue(tracker.tryAcquire(player, doorPos, 1_000L, 140L));
        // Immediate duplicate (OFF_HAND same tick) is rejected
        assertFalse(tracker.tryAcquire(player, doorPos, 1_000L, 140L));
        // Within cooldown even on another door is rejected
        assertFalse(tracker.tryAcquire(player, otherDoorPos, 1_100L, 140L));
        // Once cooldown elapses, trigger succeeds again
        assertTrue(tracker.tryAcquire(player, doorPos, 1_140L, 140L));
    }

    @Test
    void sameBlockDedupStillAppliesEvenWhenConfiguredCooldownIsZero() {
        DoorCooldownTracker tracker = new DoorCooldownTracker();
        UUID player = UUID.randomUUID();
        long doorPos = DoorCooldownTracker.packBlockPos(5, 70, 8);

        assertTrue(tracker.tryAcquire(player, doorPos, 2_000L, 0L));
        assertFalse(tracker.tryAcquire(player, doorPos, 2_050L, 0L));
        assertTrue(tracker.tryAcquire(player, doorPos, 2_080L, 0L));
    }

    @Test
    void isolatesPlayersAndPrunesStaleEntries() {
        DoorCooldownTracker tracker = new DoorCooldownTracker();
        UUID p1 = UUID.randomUUID();
        UUID p2 = UUID.randomUUID();
        long pos = DoorCooldownTracker.packBlockPos(0, 64, 0);

        assertTrue(tracker.tryAcquire(p1, pos, 1_000L, 200L));
        assertTrue(tracker.tryAcquire(p2, pos, 1_000L, 200L));
        assertEquals(2, tracker.size());

        tracker.pruneStale(35_000L);
        assertEquals(0, tracker.size());
    }

    @Test
    void handlesClockSteppingBackwardsGracefully() {
        DoorCooldownTracker tracker = new DoorCooldownTracker();
        UUID player = UUID.randomUUID();
        long pos = DoorCooldownTracker.packBlockPos(-100, 12, 400);

        assertTrue(tracker.tryAcquire(player, pos, 10_000L, 200L));
        // Backwards clock jump should not permanently lock the player out
        assertTrue(tracker.tryAcquire(player, pos, 9_500L, 200L));
    }
}
