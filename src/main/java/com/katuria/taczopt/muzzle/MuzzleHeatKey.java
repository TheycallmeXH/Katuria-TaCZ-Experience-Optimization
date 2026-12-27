package com.katuria.taczopt.muzzle;

import java.util.Objects;

/**
 * Isolation key identifying one player's specific gun instance so two guns of the same model
 * (or two different players holding the same weapon) never share muzzle heat.
 */
public final class MuzzleHeatKey {
    private final int entityId;
    private final String gunInstanceKey;
    private final int hash;

    public MuzzleHeatKey(int entityId, String gunInstanceKey) {
        this.entityId = entityId;
        this.gunInstanceKey = Objects.requireNonNull(gunInstanceKey, "gunInstanceKey");
        this.hash = 31 * entityId + gunInstanceKey.hashCode();
    }

    public int entityId() {
        return entityId;
    }

    public String gunInstanceKey() {
        return gunInstanceKey;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof MuzzleHeatKey other)) {
            return false;
        }
        return entityId == other.entityId && gunInstanceKey.equals(other.gunInstanceKey);
    }

    @Override
    public int hashCode() {
        return hash;
    }

    @Override
    public String toString() {
        return "MuzzleHeatKey{entityId=" + entityId + ", gun=" + gunInstanceKey + '}';
    }
}
