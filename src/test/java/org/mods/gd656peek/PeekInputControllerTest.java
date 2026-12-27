package org.mods.gd656peek;

import org.junit.jupiter.api.Test;
import org.mods.gd656peek.client.PeekInputController;

import static org.junit.jupiter.api.Assertions.*;

class PeekInputControllerTest {

    @Test
    void holdLatestKeyPreventsDroppedInputDuringOverlap() {
        PeekInputController ctrl = new PeekInputController();

        // Hold Left (Q)
        int d1 = ctrl.update(true, false, 100L, true, Config.PeekInputMode.HOLD, Config.HoldOverlapPriority.LATEST_KEY, false, 80, 0, true);
        assertEquals(-1, d1);

        // Press Right (E) while Q is still briefly held -> Latest key (+1) immediately wins!
        int d2 = ctrl.update(true, true, 120L, true, Config.PeekInputMode.HOLD, Config.HoldOverlapPriority.LATEST_KEY, false, 80, 0, true);
        assertEquals(1, d2);

        // Release Q while keeping E held -> stays +1 smoothly
        int d3 = ctrl.update(false, true, 140L, true, Config.PeekInputMode.HOLD, Config.HoldOverlapPriority.LATEST_KEY, false, 80, 0, true);
        assertEquals(1, d3);

        // Release E -> returns to 0
        int d4 = ctrl.update(false, false, 160L, true, Config.PeekInputMode.HOLD, Config.HoldOverlapPriority.LATEST_KEY, false, 80, 0, true);
        assertEquals(0, d4);
    }

    @Test
    void holdResetCenterResetsOnOverlap() {
        PeekInputController ctrl = new PeekInputController();
        assertEquals(-1, ctrl.update(true, false, 100L, true, Config.PeekInputMode.HOLD, Config.HoldOverlapPriority.RESET_CENTER, false, 80, 0, true));
        assertEquals(0, ctrl.update(true, true, 120L, true, Config.PeekInputMode.HOLD, Config.HoldOverlapPriority.RESET_CENTER, false, 80, 0, true));
    }

    @Test
    void toggleInputBufferExecutesWhenCooldownExpires() {
        PeekInputController ctrl = new PeekInputController();

        // Tap Q -> toggles to -1 and starts 2-tick cooldown
        assertEquals(-1, ctrl.update(true, false, 1000L, true, Config.PeekInputMode.TOGGLE, Config.HoldOverlapPriority.LATEST_KEY, false, 120, 2, false));
        assertEquals(2, ctrl.cooldownTicks());

        // Release Q, tick cooldown -> 1 tick left
        ctrl.tickCooldown();
        assertEquals(-1, ctrl.update(false, false, 1050L, true, Config.PeekInputMode.TOGGLE, Config.HoldOverlapPriority.LATEST_KEY, false, 120, 2, false));

        // Tap E while 1 tick of cooldown remains (bypassSwitch = false) -> buffered, stays -1
        assertEquals(-1, ctrl.update(false, true, 1080L, true, Config.PeekInputMode.TOGGLE, Config.HoldOverlapPriority.LATEST_KEY, false, 120, 2, false));

        // Cooldown expires next tick even after E is already released -> buffered E fires!
        ctrl.tickCooldown();
        assertEquals(1, ctrl.update(false, false, 1130L, true, Config.PeekInputMode.TOGGLE, Config.HoldOverlapPriority.LATEST_KEY, false, 120, 2, false));
    }

    @Test
    void bypassCooldownOnDirectionSwitchAllowsInstantLeftToRight() {
        PeekInputController ctrl = new PeekInputController();

        // Tap Q -> -1, starts 5-tick cooldown
        assertEquals(-1, ctrl.update(true, false, 1000L, true, Config.PeekInputMode.TOGGLE, Config.HoldOverlapPriority.LATEST_KEY, false, 80, 5, true));
        assertEquals(5, ctrl.cooldownTicks());

        // Immediately tap E during cooldown with bypassSwitch = true -> switches straight to +1!
        assertEquals(1, ctrl.update(false, true, 1020L, true, Config.PeekInputMode.TOGGLE, Config.HoldOverlapPriority.LATEST_KEY, false, 80, 5, true));
    }
}
