package com.katuria.taczopt.animation.door;

import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Per-player cooldown and multi-hand interaction deduplication tracker.
 * <p>
 * Forge's {@code PlayerInteractEvent.RightClickBlock} can fire sequentially for both
 * {@code MAIN_HAND} and {@code OFF_HAND} within the same tick, and rapid clicks on doors would
 * otherwise restart the reach curve jarringly. This tracker enforces a clean cooldown per player,
 * deduplicates identical block-position interactions across hands, and prunes stale entries.
 */
public final class DoorCooldownTracker {
    private static final long SAME_BLOCK_DEDUP_WINDOW_MS = 75L;
    private static final long STALE_ENTRY_TTL_MS = 30_000L;
    private static final int PRUNE_THRESHOLD = 128;

    private record Entry(long lastTriggerMs, long lastPosKey) {
    }

    private final Map<UUID, Entry> entries = new ConcurrentHashMap<>();

    /**
     * Attempts to claim a trigger slot for {@code playerId} at {@code posKey} at timestamp {@code nowMs}.
     *
     * @return {@code true} if the interaction is fresh and outside the cooldown/dedup window;
     *         {@code false} if it should be deduplicated or throttled.
     */
    public boolean tryAcquire(UUID playerId, long posKey, long nowMs, long cooldownMs) {
        if (playerId == null) {
            return false;
        }
        long effectiveCooldown = Math.max(0L, cooldownMs);
        Entry prev = entries.get(playerId);
        if (prev != null) {
            long elapsed = nowMs - prev.lastTriggerMs();
            if (elapsed < 0L) {
                // Clock stepped backwards; allow and refresh timestamp
            } else if (prev.lastPosKey() == posKey && elapsed < Math.max(SAME_BLOCK_DEDUP_WINDOW_MS, effectiveCooldown)) {
                return false;
            } else if (elapsed < effectiveCooldown) {
                return false;
            }
        }
        entries.put(playerId, new Entry(nowMs, posKey));
        if (entries.size() > PRUNE_THRESHOLD) {
            pruneStale(nowMs);
        }
        return true;
    }

    /**
     * Packs a 3D block coordinate into a 64-bit key (collision-free across normal Minecraft world bounds).
     */
    public static long packBlockPos(int x, int y, int z) {
        long lx = ((long) x & 0x3FFFFFFL) << 38;
        long lz = ((long) z & 0x3FFFFFFL) << 12;
        long ly = (long) y & 0xFFFL;
        return lx | lz | ly;
    }

    public void remove(UUID playerId) {
        if (playerId != null) {
            entries.remove(playerId);
        }
    }

    public void pruneStale(long nowMs) {
        Iterator<Map.Entry<UUID, Entry>> it = entries.entrySet().iterator();
        while (it.hasNext()) {
            Entry e = it.next().getValue();
            long elapsed = nowMs - e.lastTriggerMs();
            if (elapsed > STALE_ENTRY_TTL_MS || elapsed < -STALE_ENTRY_TTL_MS) {
                it.remove();
            }
        }
    }

    public void clear() {
        entries.clear();
    }

    public int size() {
        return entries.size();
    }
}
