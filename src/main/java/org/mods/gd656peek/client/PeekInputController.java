package org.mods.gd656peek.client;

import org.mods.gd656peek.Config;

/**
 * Manual Q/E input state machine featuring:
 * - Hold mode overlap priorities (LATEST_KEY default prevents swallowed keys during rapid Q<->E switches)
 * - Toggle mode with optional dual-key reset
 * - Configurable millisecond input buffer so presses near cooldown expiry aren't lost
 * - Optional cooldown bypass when switching directly from Left <-> Right
 */
public final class PeekInputController {
    private boolean leftPressed;
    private boolean rightPressed;
    private int lastHeldDirection;
    private int toggledDirection;
    private int acceptedDirection;
    private int cooldownTicks;

    private int bufferedDirection;
    private long bufferedTimestampMs;

    public void reset() {
        this.leftPressed = false;
        this.rightPressed = false;
        this.lastHeldDirection = 0;
        this.toggledDirection = 0;
        this.acceptedDirection = 0;
        this.cooldownTicks = 0;
        clearBuffer();
    }

    public void clearDirectionalState() {
        this.lastHeldDirection = 0;
        this.toggledDirection = 0;
        this.acceptedDirection = 0;
        clearBuffer();
    }

    public void clearCooldown() {
        this.cooldownTicks = 0;
    }

    public void tickCooldown() {
        if (this.cooldownTicks > 0) {
            this.cooldownTicks--;
        }
    }

    public int cooldownTicks() {
        return this.cooldownTicks;
    }

    public int update(
        boolean leftDown,
        boolean rightDown,
        long nowMs,
        boolean keyPeekEnabled,
        Config.PeekInputMode inputMode,
        Config.HoldOverlapPriority overlapPriority,
        boolean dualPeekResetsToggle,
        int inputBufferMs,
        int cooldownDurationTicks,
        boolean bypassCooldownOnSwitch
    ) {
        boolean leftJustPressed = leftDown && !this.leftPressed;
        boolean rightJustPressed = rightDown && !this.rightPressed;
        this.leftPressed = leftDown;
        this.rightPressed = rightDown;

        if (!keyPeekEnabled) {
            clearDirectionalState();
            return 0;
        }

        // Capture fresh edge presses into input buffer
        if (leftJustPressed && !rightJustPressed) {
            recordBuffer(-1, nowMs, inputBufferMs);
        } else if (rightJustPressed && !leftJustPressed) {
            recordBuffer(1, nowMs, inputBufferMs);
        }

        if (inputMode == Config.PeekInputMode.TOGGLE) {
            return updateToggle(
                leftDown,
                rightDown,
                leftJustPressed,
                rightJustPressed,
                nowMs,
                dualPeekResetsToggle,
                inputBufferMs,
                cooldownDurationTicks,
                bypassCooldownOnSwitch
            );
        }
        return updateHold(
            leftDown,
            rightDown,
            leftJustPressed,
            rightJustPressed,
            nowMs,
            overlapPriority,
            inputBufferMs,
            cooldownDurationTicks,
            bypassCooldownOnSwitch
        );
    }

    private int updateHold(
        boolean leftDown,
        boolean rightDown,
        boolean leftJustPressed,
        boolean rightJustPressed,
        long nowMs,
        Config.HoldOverlapPriority overlapPriority,
        int inputBufferMs,
        int cooldownDurationTicks,
        boolean bypassCooldownOnSwitch
    ) {
        if (rightJustPressed && !leftJustPressed) {
            this.lastHeldDirection = 1;
        } else if (leftJustPressed && !rightJustPressed) {
            this.lastHeldDirection = -1;
        }

        int desired;
        if (leftDown && rightDown) {
            Config.HoldOverlapPriority mode = overlapPriority == null
                ? Config.HoldOverlapPriority.LATEST_KEY
                : overlapPriority;
            desired = switch (mode) {
                case RESET_CENTER -> 0;
                case KEEP_CURRENT -> this.acceptedDirection != 0 ? this.acceptedDirection : this.lastHeldDirection;
                case LATEST_KEY -> this.lastHeldDirection;
            };
        } else if (leftDown) {
            desired = -1;
            this.lastHeldDirection = -1;
        } else if (rightDown) {
            desired = 1;
            this.lastHeldDirection = 1;
        } else {
            desired = 0;
            this.lastHeldDirection = 0;
        }

        if (desired == 0) {
            this.acceptedDirection = 0;
            return 0;
        }

        boolean isSwitch = this.acceptedDirection != 0 && desired != this.acceptedDirection;
        boolean canBypass = isSwitch && bypassCooldownOnSwitch;
        if (this.cooldownTicks > 0 && desired != this.acceptedDirection && !canBypass) {
            // Keep currently accepted direction (or 0) while waiting; buffer remembers intent
            if (isBufferValid(nowMs, inputBufferMs) && this.bufferedDirection == desired) {
                return this.acceptedDirection;
            }
            return this.acceptedDirection;
        }

        if (desired != this.acceptedDirection) {
            this.acceptedDirection = desired;
            if (!canBypass && cooldownDurationTicks > 0) {
                this.cooldownTicks = cooldownDurationTicks;
            }
            clearBuffer();
        }
        return this.acceptedDirection;
    }

    private int updateToggle(
        boolean leftDown,
        boolean rightDown,
        boolean leftJustPressed,
        boolean rightJustPressed,
        long nowMs,
        boolean dualPeekResetsToggle,
        int inputBufferMs,
        int cooldownDurationTicks,
        boolean bypassCooldownOnSwitch
    ) {
        if (dualPeekResetsToggle && leftDown && rightDown) {
            this.toggledDirection = 0;
            this.acceptedDirection = 0;
            clearBuffer();
            return 0;
        }

        int requestedActionDir = 0;
        if (leftJustPressed && !rightJustPressed) {
            requestedActionDir = -1;
        } else if (rightJustPressed && !leftJustPressed) {
            requestedActionDir = 1;
        } else if (isBufferValid(nowMs, inputBufferMs)) {
            requestedActionDir = this.bufferedDirection;
        }

        if (requestedActionDir != 0) {
            int nextToggle = this.toggledDirection == requestedActionDir ? 0 : requestedActionDir;
            boolean isTurningOff = nextToggle == 0;
            boolean isSwitch = this.toggledDirection != 0 && nextToggle != 0 && nextToggle != this.toggledDirection;
            boolean canExecute = isTurningOff
                || this.cooldownTicks <= 0
                || (isSwitch && bypassCooldownOnSwitch);

            if (canExecute) {
                this.toggledDirection = nextToggle;
                this.acceptedDirection = nextToggle;
                if (nextToggle != 0 && !(isSwitch && bypassCooldownOnSwitch) && cooldownDurationTicks > 0) {
                    this.cooldownTicks = cooldownDurationTicks;
                }
                clearBuffer();
            }
        }

        return this.toggledDirection;
    }

    private void recordBuffer(int dir, long nowMs, int inputBufferMs) {
        if (inputBufferMs > 0) {
            this.bufferedDirection = dir;
            this.bufferedTimestampMs = nowMs;
        }
    }

    private boolean isBufferValid(long nowMs, int inputBufferMs) {
        if (this.bufferedDirection == 0 || inputBufferMs <= 0) {
            return false;
        }
        if (nowMs - this.bufferedTimestampMs <= inputBufferMs) {
            return true;
        }
        clearBuffer();
        return false;
    }

    private void clearBuffer() {
        this.bufferedDirection = 0;
        this.bufferedTimestampMs = 0L;
    }
}
