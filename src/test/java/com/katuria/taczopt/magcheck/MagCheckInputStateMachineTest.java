package com.katuria.taczopt.magcheck;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MagCheckInputStateMachineTest {
    @Test
    void disabledFeatureTriggersImmediateStockReload() {
        MagCheckInputStateMachine sm = new MagCheckInputStateMachine();
        assertEquals(
                MagCheckInputStateMachine.Action.TRIGGER_RELOAD,
                sm.onKeyPress(1000L, false, true)
        );
        assertFalse(sm.isPressed());
    }

    @Test
    void unsupportedWeaponTriggersImmediateStockReload() {
        MagCheckInputStateMachine sm = new MagCheckInputStateMachine();
        assertEquals(
                MagCheckInputStateMachine.Action.TRIGGER_RELOAD,
                sm.onKeyPress(1000L, true, false)
        );
        assertFalse(sm.isPressed());
    }

    @Test
    void shortTapAndReleaseTriggersNormalReload() {
        MagCheckInputStateMachine sm = new MagCheckInputStateMachine();
        assertEquals(MagCheckInputStateMachine.Action.DEFER, sm.onKeyPress(1000L, true, true));
        assertTrue(sm.isHoldingPending());

        // OS key repeat while held must not reset pressStartMs or fire early
        assertEquals(MagCheckInputStateMachine.Action.DEFER, sm.onKeyPress(1120L, true, true));
        assertEquals(MagCheckInputStateMachine.Action.NONE, sm.onTick(1150L, true, 260, true));

        // Release at 190ms (< 260ms) -> normal TaCZ reload
        assertEquals(MagCheckInputStateMachine.Action.TRIGGER_RELOAD, sm.onKeyRelease(1190L, 260, true));
        assertFalse(sm.isPressed());
        assertFalse(sm.isHoldingPending());
    }

    @Test
    void holdPastThresholdTriggersMagCheckAndNeverReloadsOnRelease() {
        MagCheckInputStateMachine sm = new MagCheckInputStateMachine();
        assertEquals(MagCheckInputStateMachine.Action.DEFER, sm.onKeyPress(2000L, true, true));

        assertEquals(MagCheckInputStateMachine.Action.NONE, sm.onTick(2200L, true, 260, true));
        assertEquals(MagCheckInputStateMachine.Action.START_MAG_CHECK, sm.onTick(2265L, true, 260, true));
        assertTrue(sm.isHoldTriggered());
        assertFalse(sm.isHoldingPending());

        // Continuing to hold or finally releasing never double-triggers or reloads
        assertEquals(MagCheckInputStateMachine.Action.NONE, sm.onTick(2400L, true, 260, true));
        assertEquals(MagCheckInputStateMachine.Action.NONE, sm.onKeyRelease(2550L, 260, true));
        assertFalse(sm.isPressed());
    }

    @Test
    void missedReleaseEventIsRecoveredOnTick() {
        MagCheckInputStateMachine sm = new MagCheckInputStateMachine();
        assertEquals(MagCheckInputStateMachine.Action.DEFER, sm.onKeyPress(3000L, true, true));
        assertEquals(MagCheckInputStateMachine.Action.TRIGGER_RELOAD, sm.onTick(3120L, false, 260, true));
        assertFalse(sm.isPressed());
    }

    @Test
    void releaseRightAtThresholdStartsMagCheck() {
        MagCheckInputStateMachine sm = new MagCheckInputStateMachine();
        assertEquals(MagCheckInputStateMachine.Action.DEFER, sm.onKeyPress(4000L, true, true));
        assertEquals(MagCheckInputStateMachine.Action.START_MAG_CHECK, sm.onKeyRelease(4260L, 260, true));
        assertFalse(sm.isPressed());
    }

    @Test
    void resetClearsPendingStateCleanly() {
        MagCheckInputStateMachine sm = new MagCheckInputStateMachine();
        sm.onKeyPress(5000L, true, true);
        sm.reset();
        assertFalse(sm.isPressed());
        assertEquals(MagCheckInputStateMachine.Action.NONE, sm.onKeyRelease(5100L, 260, true));
    }
}
