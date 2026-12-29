package com.katuria.taczopt.client;

/** Client ticks, not rendered frames. Never advance a channel that the owner already advanced. */
public final class GunUpdateGuard {
    private int missedHandTicks;
    private long lastAimStamp = Long.MIN_VALUE;
    private int missedAimTicks;
    private int orphanedReloadStartTicks;
    private int orphanedBoltTicks;
    private int stuckShootRecordTicks;
    private int staleStateLockTicks;
    private int stuckSprintTicks;

    boolean needsTuckUpdate(boolean rendered, float progress) {
        if (!Float.isFinite(progress)) {
            missedHandTicks = 0;
            return true;
        }
        if (rendered || !(progress > 0.0001F)) {
            missedHandTicks = 0;
            return false;
        }
        missedHandTicks = Math.min(2, missedHandTicks + 1);
        return missedHandTicks == 2;
    }

    boolean needsAimUpdate(long stamp, long now, boolean aiming, float progress, boolean locked) {
        boolean pending = !Float.isFinite(progress) || (aiming ? progress < 1 : progress > 0);
        boolean uninitialized = stamp <= 0;
        if (stamp != lastAimStamp || now <= 0 || (!uninitialized && now <= stamp) || (!pending && !locked)) {
            lastAimStamp = stamp;
            missedAimTicks = 0;
            return false;
        }
        missedAimTicks = Math.min(4, missedAimTicks + 1);
        return missedAimTicks == 4 && (uninitialized || now - stamp >= 200);
    }

    /**
     * Detects an orphaned {@code LocalPlayerDataHolder.clientReloadStarting == true} flag after
     * {@code clientStateLock} has already cleared and synced reload state is idle, which otherwise
     * permanently blocks ADS in TaCZ's {@code LocalPlayerAim.shouldBlockAim}.
     */
    boolean needsOrphanedReloadStartingClear(boolean clientReloadStarting, boolean synReloading, boolean clientStateLock) {
        if (!clientReloadStarting || synReloading || clientStateLock) {
            orphanedReloadStartTicks = 0;
            return false;
        }
        orphanedReloadStartTicks = Math.min(2, orphanedReloadStartTicks + 1);
        return orphanedReloadStartTicks == 2;
    }

    /**
     * Detects an orphaned {@code LocalPlayerDataHolder.isBolting == true} flag after
     * {@code clientStateLock} has cleared and synced bolting is false, which otherwise blocks ADS.
     */
    boolean needsOrphanedBoltClear(boolean clientBolting, boolean synBolting, boolean clientStateLock) {
        if (!clientBolting || synBolting || clientStateLock) {
            orphanedBoltTicks = 0;
            return false;
        }
        orphanedBoltTicks = Math.min(2, orphanedBoltTicks + 1);
        return orphanedBoltTicks == 2;
    }

    /**
     * Detects a permanently stuck {@code isShootRecorded == false} flag when no shoot future is
     * pending anymore, which otherwise forces every shot to return {@code ShootResult.COOL_DOWN}.
     */
    boolean needsStuckShootRecordedClear(boolean shootRecorded, boolean hasPendingShoot, long shootStamp, long now) {
        if (shootRecorded || hasPendingShoot || now <= 0) {
            stuckShootRecordTicks = 0;
            return false;
        }
        if (shootStamp > 0 && now - shootStamp < 250L) {
            stuckShootRecordTicks = 0;
            return false;
        }
        stuckShootRecordTicks = Math.min(3, stuckShootRecordTicks + 1);
        return stuckShootRecordTicks == 3;
    }

    /**
     * Detects a stale {@code clientStateLock == true} that outlived TaCZ's 250ms timeout while all
     * synced weapon states (reload, draw, bolt, melee, shoot cooldown) are idle.
     */
    boolean needsStaleStateLockClear(boolean clientStateLock, boolean allSyncedIdle, long lockStamp, long now) {
        if (!clientStateLock || !allSyncedIdle || now <= 0) {
            staleStateLockTicks = 0;
            return false;
        }
        if (lockStamp > 0 && now - lockStamp < 350L) {
            staleStateLockTicks = 0;
            return false;
        }
        staleStateLockTicks = Math.min(2, staleStateLockTicks + 1);
        return staleStateLockTicks == 2;
    }

    /**
     * Determines whether a stale {@code player.isSprinting()} flag is blocking aiming or firing
     * (including while moving after ParCool FastRun/landing, while crouching, or while holding aim).
     */
    boolean shouldClearStuckSprint(
            boolean sprinting,
            boolean stationary,
            boolean crouching,
            boolean aimKeyDown,
            boolean shootKeyDown,
            boolean sprintKeyDown,
            boolean fastRunning
    ) {
        if (!sprinting) {
            stuckSprintTicks = 0;
            return false;
        }
        if (aimKeyDown || crouching) {
            stuckSprintTicks = 0;
            return true;
        }
        boolean blockedShot = shootKeyDown && (stationary || (!sprintKeyDown && !fastRunning));
        if (!blockedShot) {
            stuckSprintTicks = 0;
            return false;
        }
        stuckSprintTicks = Math.min(2, stuckSprintTicks + 1);
        return stuckSprintTicks == 2;
    }

    static boolean isStationaryPose(boolean standing, boolean crouching) {
        return standing || crouching;
    }

    /**
     * Prevents {@code 0.0f / 0.0f = NaN} in TaCZ {@code FirstPersonRenderGunEvent.applyJumpingSway}
     * when a landing or jump-off frame renders with {@code partialTick == 0}.
     * Since TaCZ computes {@code (lerp(p, yOld, y) - yOld) / p}, the analytical limit as
     * {@code p -> 0+} is {@code y - yOld}, identical to {@code p = 1.0f}.
     */
    public static float sanitizeSwayPartialTick(float partialTick) {
        return Float.isFinite(partialTick) && partialTick > 1.0E-4F ? partialTick : 1.0F;
    }

    public static float sanitizeSwayProgress(float progress) {
        return Float.isFinite(progress) ? progress : 0.0F;
    }

    public static float sanitizeSwayTarget(float target) {
        return Float.isFinite(target) ? target : 0.0F;
    }

    public static float sanitizeFinite(float value, float fallback) {
        return Float.isFinite(value) ? value : fallback;
    }

    void reset() {
        missedHandTicks = missedAimTicks = 0;
        orphanedReloadStartTicks = orphanedBoltTicks = 0;
        stuckShootRecordTicks = staleStateLockTicks = stuckSprintTicks = 0;
        lastAimStamp = Long.MIN_VALUE;
    }
}
