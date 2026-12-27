package org.mods.gd656peek.server;

import org.junit.jupiter.api.Test;
import org.mods.gd656peek.PeekDynamics;
import org.mods.gd656peek.server.PeekServerRuntime.ServerPeekState;

import static org.junit.jupiter.api.Assertions.*;

class PeekServerStateTest {
    private static final PeekDynamics.Params PARAMS = PeekDynamics.Params.defaults();

    @Test
    void releasesAlwaysBroadcastExactCenterBeforeRemoval() {
        for (float angle : new float[] {0, 15}) {
            var state = new ServerPeekState();
            state.requestedDirection = 1;
            state.requestedAngleDeg = angle;
            state.advanceAndShouldBroadcast(0.35F, PARAMS);
            state.release();
            assertFalse(state.shouldRemove());
            boolean sent = false;
            for (int tick = 0; tick < 100 && !state.shouldRemove(); tick++) {
                sent = state.advanceAndShouldBroadcast(0, PARAMS);
            }
            assertTrue(state.shouldRemove());
            assertTrue(sent);
        }
    }

    @Test
    void repeatedIdlePacketsDoNotCancelCooldown() {
        var state = new ServerPeekState();
        state.peekCooldownTicks = 100;
        for (int i = 0; i < 10; i++) {
            state.release();
            assertTrue(state.atRest());
            assertFalse(state.shouldRemove());
        }
        state.peekCooldownTicks = 0;
        assertTrue(state.shouldRemove());
    }

    @Test
    void activeZeroOffsetStillSyncsForNewTrackingPlayers() {
        var state = new ServerPeekState();
        state.requestedDirection = -1;
        for (int tick = 1; tick <= 30; tick++) {
            assertEquals(tick % 10 == 0, state.advanceAndShouldBroadcast(0, PARAMS));
            assertFalse(state.shouldRemove());
        }
    }
}
