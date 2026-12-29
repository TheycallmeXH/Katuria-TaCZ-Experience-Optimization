package com.katuria.taczopt.magcheck;

/**
 * Pure-Java state machine splitting the Reload key ({@code R}) into:
 * <ul>
 *   <li>Short tap &amp; release (&lt; {@code holdThresholdMs}) &rarr; normal TaCZ reload</li>
 *   <li>Hold (&ge; {@code holdThresholdMs}) &rarr; Tactical Magazine Check</li>
 * </ul>
 * When the feature is disabled or the current weapon/context cannot perform a magazine check,
 * pressing {@code R} immediately triggers stock TaCZ reload with zero input latency.
 */
public final class MagCheckInputStateMachine {
    public enum Action {
        NONE,
        DEFER,
        TRIGGER_RELOAD,
        START_MAG_CHECK
    }

    private boolean pressed = false;
    private long pressStartMs = -1L;
    private boolean holdTriggered = false;

    public Action onKeyPress(long nowMs, boolean featureEnabled, boolean canDeferForMagCheck) {
        if (!featureEnabled || !canDeferForMagCheck) {
            reset();
            return Action.TRIGGER_RELOAD;
        }
        if (pressed) {
            // Ignore OS key auto-repeat while held
            return Action.DEFER;
        }
        pressed = true;
        pressStartMs = nowMs;
        holdTriggered = false;
        return Action.DEFER;
    }

    public Action onTick(long nowMs, boolean keyStillDown, int holdThresholdMs, boolean canStartMagCheck) {
        if (!pressed) {
            return Action.NONE;
        }
        int threshold = Math.max(80, holdThresholdMs);
        long heldMs = Math.max(0L, nowMs - pressStartMs);
        if (!keyStillDown) {
            boolean alreadyTriggered = holdTriggered;
            reset();
            if (alreadyTriggered) {
                return Action.NONE;
            }
            if (heldMs >= threshold && canStartMagCheck) {
                return Action.START_MAG_CHECK;
            }
            return Action.TRIGGER_RELOAD;
        }
        if (!holdTriggered && heldMs >= threshold) {
            holdTriggered = true;
            return canStartMagCheck ? Action.START_MAG_CHECK : Action.NONE;
        }
        return Action.NONE;
    }

    public Action onKeyRelease(long nowMs, int holdThresholdMs, boolean canStartMagCheck) {
        if (!pressed) {
            return Action.NONE;
        }
        int threshold = Math.max(80, holdThresholdMs);
        long heldMs = Math.max(0L, nowMs - pressStartMs);
        boolean alreadyTriggered = holdTriggered;
        reset();
        if (alreadyTriggered) {
            return Action.NONE;
        }
        if (heldMs >= threshold && canStartMagCheck) {
            return Action.START_MAG_CHECK;
        }
        return Action.TRIGGER_RELOAD;
    }

    public boolean isHoldingPending() {
        return pressed && !holdTriggered;
    }

    public boolean isPressed() {
        return pressed;
    }

    public boolean isHoldTriggered() {
        return holdTriggered;
    }

    public void reset() {
        pressed = false;
        pressStartMs = -1L;
        holdTriggered = false;
    }
}
