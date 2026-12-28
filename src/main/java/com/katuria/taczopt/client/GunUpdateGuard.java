package com.katuria.taczopt.client;

/** Client ticks, not rendered frames. Never advance a channel that the owner already advanced. */
public final class GunUpdateGuard {
    private int missedHandTicks;
    private long lastAimStamp = Long.MIN_VALUE;
    private int missedAimTicks;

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

    void reset() {
        missedHandTicks = missedAimTicks = 0;
        lastAimStamp = Long.MIN_VALUE;
    }
}
