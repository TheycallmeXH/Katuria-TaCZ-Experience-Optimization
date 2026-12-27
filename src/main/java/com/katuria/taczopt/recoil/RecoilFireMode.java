package com.katuria.taczopt.recoil;

import java.util.Locale;

/**
 * Pure-Java fire mode descriptor decoupled from TaCZ enums for 100% headless unit testability.
 */
public record RecoilFireMode(ModeType type, int burstLength, long burstSpacingMs) {
    public enum ModeType {
        SEMI,
        BURST,
        AUTO;

        public String configKey() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    public static final RecoilFireMode AUTO = new RecoilFireMode(ModeType.AUTO, 1, 0L);
    public static final RecoilFireMode SEMI = new RecoilFireMode(ModeType.SEMI, 1, 0L);

    public static RecoilFireMode burst(int count, int bpm, long shootIntervalMs) {
        if (count < 1) {
            return null;
        }
        if (count > 1 && (bpm <= 0 || shootIntervalMs <= 0L)) {
            return null;
        }
        return new RecoilFireMode(ModeType.BURST, count, Math.max(0L, shootIntervalMs));
    }

    /**
     * True for semi-auto or degenerate 1-round bursts, which use single-shot recovery shaping.
     */
    public boolean isSingle() {
        return type == ModeType.SEMI || (type == ModeType.BURST && burstLength <= 1);
    }

    public boolean isMultiBurst() {
        return type == ModeType.BURST && burstLength > 1;
    }
}
