package com.katuria.taczopt.muzzle;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Bounded LRU cache supporting both positive and negative (absent/unresolvable) lookups.
 * Pure Java so capacity eviction and invalidation can be verified in unit tests.
 */
public final class BoundedPartCache<K, V> {
    private static final Object NEGATIVE_SENTINEL = new Object();

    private final int maxEntries;
    private final LinkedHashMap<K, Object> map;

    public BoundedPartCache(int maxEntries) {
        if (maxEntries <= 0) {
            throw new IllegalArgumentException("maxEntries must be > 0");
        }
        this.maxEntries = maxEntries;
        this.map = new LinkedHashMap<>(32, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<K, Object> eldest) {
                return size() > BoundedPartCache.this.maxEntries;
            }
        };
    }

    public boolean containsKey(K key) {
        return key != null && map.containsKey(key);
    }

    @SuppressWarnings("unchecked")
    public V get(K key) {
        if (key == null) {
            return null;
        }
        Object raw = map.get(key);
        if (raw == null || raw == NEGATIVE_SENTINEL) {
            return null;
        }
        return (V) raw;
    }

    public boolean isNegativeHit(K key) {
        return key != null && map.get(key) == NEGATIVE_SENTINEL;
    }

    public void putPositive(K key, V value) {
        if (key == null) {
            return;
        }
        if (value == null) {
            putNegative(key);
        } else {
            map.put(key, value);
        }
    }

    public void putNegative(K key) {
        if (key == null) {
            return;
        }
        map.put(key, NEGATIVE_SENTINEL);
    }

    public void remove(K key) {
        if (key != null) {
            map.remove(key);
        }
    }

    public void clear() {
        map.clear();
    }

    public int size() {
        return map.size();
    }

    public int maxEntries() {
        return maxEntries;
    }
}
