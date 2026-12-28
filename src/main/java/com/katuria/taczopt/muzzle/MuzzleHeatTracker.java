package com.katuria.taczopt.muzzle;

import java.lang.ref.WeakReference;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Bounded, per-(entity, gun-instance) muzzle heat state tracker with shot deduplication and
 * lazy cold-entry pruning. Pure Java so all invariants can be verified in unit tests.
 */
public final class MuzzleHeatTracker {
    public static final int DEFAULT_MAX_ENTRIES = 128;
    /**
     * Minimum monotonic interval between two accepted shots on the same (entity, gun-instance).
     * 12 ms blocks same-frame duplicate callbacks / multi-pellet bursts while still allowing up
     * to 5,000 RPM weapons without dropping shots.
     */
    public static final long DEFAULT_DEDUP_WINDOW_NANOS = 12_000_000L;

    private final int maxEntries;
    private final long dedupWindowNanos;
    private final LinkedHashMap<MuzzleHeatKey, HeatEntry> entries;

    public MuzzleHeatTracker() {
        this(DEFAULT_MAX_ENTRIES, DEFAULT_DEDUP_WINDOW_NANOS);
    }

    public MuzzleHeatTracker(int maxEntries, long dedupWindowNanos) {
        if (maxEntries <= 0) {
            throw new IllegalArgumentException("maxEntries must be > 0");
        }
        this.maxEntries = maxEntries;
        this.dedupWindowNanos = Math.max(0L, dedupWindowNanos);
        this.entries = new LinkedHashMap<>(32, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<MuzzleHeatKey, HeatEntry> eldest) {
                return size() > MuzzleHeatTracker.this.maxEntries;
            }
        };
    }

    /**
     * Records a single fired shot for the given key.
     *
     * @return {@code true} if the shot incremented heat, {@code false} if skipped or deduplicated
     */
    public boolean recordShot(
            MuzzleHeatKey key,
            MuzzleHeatProfile profile,
            double effectiveGraceSec,
            double nowSec,
            long nowNanos
    ) {
        return recordShot(key, profile, effectiveGraceSec, nowSec, nowNanos, null);
    }

    /** A confirmed post event identifies a round even when multiple shots run in one frame. */
    boolean recordShot(MuzzleHeatKey key, MuzzleHeatProfile profile, double effectiveGraceSec,
                       double nowSec, long nowNanos, Object confirmation) {
        if (key == null || profile == null || !Double.isFinite(nowSec)) {
            return false;
        }
        HeatEntry existing = entries.get(key);
        if (existing != null && confirmation != null) {
            if (existing.lastEvent != null && existing.lastEvent.get() == confirmation) return false;
        } else if (existing != null && dedupWindowNanos > 0L) {
            long elapsedNanos = nowNanos - existing.lastShotNanos;
            if (elapsedNanos >= 0L && elapsedNanos < dedupWindowNanos) {
                return false;
            }
        }

        double currentHeat = 0.0;
        if (existing != null) {
            currentHeat = MuzzleHeatModel.computeHeat(
                    existing.heat,
                    existing.lastShotTimeSec,
                    nowSec,
                    existing.profile,
                    existing.effectiveGraceSec
            );
        }
        double updatedHeat = MuzzleHeatModel.applyShot(currentHeat, profile);
        double safeGrace = (Double.isFinite(effectiveGraceSec) && effectiveGraceSec > 0.0)
                ? effectiveGraceSec
                : 0.0;

        if (existing == null) {
            existing = new HeatEntry(updatedHeat, nowSec, nowNanos, profile, safeGrace);
            entries.put(key, existing);
        } else {
            existing.heat = updatedHeat;
            existing.lastShotTimeSec = nowSec;
            existing.lastShotNanos = nowNanos;
            existing.profile = profile;
            existing.effectiveGraceSec = safeGrace;
        }
        // A Forge event can reference an entire world. Do not retain it after dispatch.
        existing.lastEvent = confirmation == null ? null : new WeakReference<>(confirmation);
        return true;
    }

    /**
     * Returns current cooled heat in {@code [0, 1]} and lazily removes fully cooled entries.
     */
    public double getHeat(MuzzleHeatKey key, double nowSec) {
        if (key == null || !Double.isFinite(nowSec)) {
            return 0.0;
        }
        HeatEntry entry = entries.get(key);
        if (entry == null) {
            return 0.0;
        }
        double heat = MuzzleHeatModel.computeHeat(
                entry.heat,
                entry.lastShotTimeSec,
                nowSec,
                entry.profile,
                entry.effectiveGraceSec
        );
        if (heat <= 0.0) {
            entries.remove(key);
            return 0.0;
        }
        return heat;
    }

    /**
     * Evaluates the current emissive glow color for {@code key} at {@code nowSec}.
     */
    public MuzzleHeatModel.GlowColor getGlow(MuzzleHeatKey key, double nowSec, double brightness) {
        if (key == null || !Double.isFinite(nowSec)) {
            return MuzzleHeatModel.GlowColor.NONE;
        }
        HeatEntry entry = entries.get(key);
        if (entry == null) {
            return MuzzleHeatModel.GlowColor.NONE;
        }
        double heat = MuzzleHeatModel.computeHeat(
                entry.heat,
                entry.lastShotTimeSec,
                nowSec,
                entry.profile,
                entry.effectiveGraceSec
        );
        if (heat <= 0.0) {
            entries.remove(key);
            return MuzzleHeatModel.GlowColor.NONE;
        }
        return MuzzleHeatModel.evaluateColor(heat, entry.profile, brightness);
    }

    /**
     * Removes all tracked heat entries belonging to the given entity ID.
     */
    public void removeEntity(int entityId) {
        if (entries.isEmpty()) {
            return;
        }
        Iterator<Map.Entry<MuzzleHeatKey, HeatEntry>> it = entries.entrySet().iterator();
        while (it.hasNext()) {
            if (it.next().getKey().entityId() == entityId) {
                it.remove();
            }
        }
    }

    /**
     * Clears all tracked heat entries (logout, level unload, resource reload).
     */
    public void clear() {
        entries.clear();
    }

    boolean contains(MuzzleHeatKey key) {
        return entries.containsKey(key);
    }

    void remove(MuzzleHeatKey key) {
        entries.remove(key);
    }

    public int size() {
        return entries.size();
    }

    public int maxEntries() {
        return maxEntries;
    }

    private static final class HeatEntry {
        WeakReference<Object> lastEvent;
        double heat;
        double lastShotTimeSec;
        long lastShotNanos;
        MuzzleHeatProfile profile;
        double effectiveGraceSec;

        HeatEntry(
                double heat,
                double lastShotTimeSec,
                long lastShotNanos,
                MuzzleHeatProfile profile,
                double effectiveGraceSec
        ) {
            this.heat = heat;
            this.lastShotTimeSec = lastShotTimeSec;
            this.lastShotNanos = lastShotNanos;
            this.profile = profile;
            this.effectiveGraceSec = effectiveGraceSec;
        }
    }
}
