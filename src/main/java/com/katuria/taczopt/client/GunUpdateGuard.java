package com.katuria.taczopt.client;

/** Client ticks, not rendered frames. Never advance a channel that the owner already advanced. */
final class GunUpdateGuard {
    private int missedHandTicks;
    private long lastAimStamp = Long.MIN_VALUE;
    private int missedAimTicks;

    boolean needsTuckUpdate(boolean rendered, float progress) {
        if (rendered || !(progress > 0.0001F)) {
            missedHandTicks = 0;
            return false;
        }
        missedHandTicks = Math.min(2, missedHandTicks + 1);
        return missedHandTicks == 2;
    }

    boolean needsAimUpdate(long stamp, long now, boolean aiming, float progress, boolean locked) {
        boolean pending = aiming ? progress < 1 : progress > 0;
        if (stamp != lastAimStamp || stamp <= 0 || now <= stamp || (!pending && !locked)) {
            lastAimStamp = stamp;
            missedAimTicks = 0;
            return false;
        }
        missedAimTicks = Math.min(4, missedAimTicks + 1);
        return missedAimTicks == 4 && now - stamp >= 200;
    }

    void reset() {
        missedHandTicks = missedAimTicks = 0;
        lastAimStamp = Long.MIN_VALUE;
    }
}
