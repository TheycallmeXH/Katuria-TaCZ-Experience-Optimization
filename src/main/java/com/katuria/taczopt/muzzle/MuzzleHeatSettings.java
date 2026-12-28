package com.katuria.taczopt.muzzle;

import com.katuria.taczopt.recoil.RecoilWeaponKind;

import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Pure-Java immutable snapshot of muzzle-heat configuration, including default per-class profiles,
 * slow-ROF cooling grace scaling, and strict per-gun-ID override parsing/validation.
 */
public final class MuzzleHeatSettings {
    public static final boolean DEFAULT_ENABLED = true;
    public static final double DEFAULT_BRIGHTNESS = 1.0;
    public static final double MIN_BRIGHTNESS = 0.0;
    public static final double MAX_BRIGHTNESS = 2.0;

    public static final double DEFAULT_COOLING_GRACE_SECONDS = 0.45;
    public static final double MIN_COOLING_GRACE_SECONDS = 0.05;
    public static final double MAX_COOLING_GRACE_SECONDS = 5.0;

    private static final Pattern RESOURCE_ID_PATTERN =
            Pattern.compile("^[a-z0-9_.-]+:[a-z0-9_./-]+$");

    private static final Map<RecoilWeaponKind, MuzzleHeatProfile> DEFAULT_CLASS_PROFILES;

    static {
        EnumMap<RecoilWeaponKind, MuzzleHeatProfile> map = new EnumMap<>(RecoilWeaponKind.class);
        map.put(RecoilWeaponKind.PISTOL, MuzzleHeatProfile.of(10, 24, 6.0));
        map.put(RecoilWeaponKind.SMG, MuzzleHeatProfile.of(22, 50, 8.0));
        map.put(RecoilWeaponKind.RIFLE, MuzzleHeatProfile.of(18, 45, 10.0));
        map.put(RecoilWeaponKind.MG, MuzzleHeatProfile.of(45, 100, 14.0));
        map.put(RecoilWeaponKind.SHOTGUN, MuzzleHeatProfile.of(6, 14, 8.0));
        map.put(RecoilWeaponKind.DMR, MuzzleHeatProfile.of(10, 24, 10.0));
        map.put(RecoilWeaponKind.SNIPER, MuzzleHeatProfile.of(4, 10, 12.0));
        // RPG and unknown weapon classes are intentionally omitted (skipped by default).
        DEFAULT_CLASS_PROFILES = Collections.unmodifiableMap(map);
    }

    private final boolean enabled;
    private final double brightness;
    private final double coolingGraceSeconds;
    private final Map<RecoilWeaponKind, MuzzleHeatProfile> classProfiles;
    private final Map<String, MuzzleHeatProfile> gunOverrides;

    public MuzzleHeatSettings(
            boolean enabled,
            double brightness,
            double coolingGraceSeconds,
            Map<RecoilWeaponKind, MuzzleHeatProfile> classProfiles,
            Map<String, MuzzleHeatProfile> gunOverrides
    ) {
        this.enabled = enabled;
        this.brightness = clampFinite(brightness, MIN_BRIGHTNESS, MAX_BRIGHTNESS, DEFAULT_BRIGHTNESS);
        this.coolingGraceSeconds = clampFinite(
                coolingGraceSeconds,
                MIN_COOLING_GRACE_SECONDS,
                MAX_COOLING_GRACE_SECONDS,
                DEFAULT_COOLING_GRACE_SECONDS
        );

        EnumMap<RecoilWeaponKind, MuzzleHeatProfile> safeClasses = new EnumMap<>(RecoilWeaponKind.class);
        if (classProfiles != null) {
            for (Map.Entry<RecoilWeaponKind, MuzzleHeatProfile> entry : classProfiles.entrySet()) {
                if (entry.getKey() != null
                        && entry.getKey() != RecoilWeaponKind.RPG
                        && entry.getValue() != null) {
                    safeClasses.put(entry.getKey(), entry.getValue());
                }
            }
        }
        this.classProfiles = Collections.unmodifiableMap(safeClasses);

        Map<String, MuzzleHeatProfile> safeOverrides = new HashMap<>();
        if (gunOverrides != null) {
            for (Map.Entry<String, MuzzleHeatProfile> entry : gunOverrides.entrySet()) {
                String normalizedId = normalizeGunId(entry.getKey());
                if (normalizedId != null && entry.getValue() != null) {
                    safeOverrides.put(normalizedId, entry.getValue());
                }
            }
        }
        this.gunOverrides = Collections.unmodifiableMap(safeOverrides);
    }

    public static MuzzleHeatSettings defaults() {
        return new MuzzleHeatSettings(
                DEFAULT_ENABLED,
                DEFAULT_BRIGHTNESS,
                DEFAULT_COOLING_GRACE_SECONDS,
                DEFAULT_CLASS_PROFILES,
                Collections.emptyMap()
        );
    }

    public static MuzzleHeatProfile defaultProfileFor(RecoilWeaponKind kind) {
        return kind == null ? null : DEFAULT_CLASS_PROFILES.get(kind);
    }

    public static Map<RecoilWeaponKind, MuzzleHeatProfile> defaultClassProfiles() {
        return DEFAULT_CLASS_PROFILES;
    }

    /**
     * Grace-window multiplier per weapon class so realistic cadence on slow-ROF weapons
     * (bolt-action snipers, pump shotguns, semi-auto DMRs) still builds heat across shots
     * instead of cooling back to zero between cycles.
     */
    public static double graceMultiplierFor(RecoilWeaponKind kind) {
        if (kind == null) {
            return 1.0;
        }
        return switch (kind) {
            case SNIPER -> 3.5;   // 0.45s * 3.5 = 1.575s (covers ~40-50 RPM bolt cycle)
            case SHOTGUN -> 2.4;  // 0.45s * 2.4 = 1.08s  (covers ~60-80 RPM pump cycle)
            case DMR -> 1.5;      // 0.45s * 1.5 = 0.675s (covers ~120-200 RPM aimed cadence)
            default -> 1.0;
        };
    }

    public double effectiveGraceSeconds(RecoilWeaponKind kind) {
        return coolingGraceSeconds * graceMultiplierFor(kind);
    }

    /** Allow time for slow bolts and the mandatory reload of single- or double-shot weapons. */
    static double cycleGrace(double base, int rpm, double boltSeconds, int capacity, double emptyReload) {
        double cycle = rpm > 0 ? 60.0 / rpm : 0;
        if (Double.isFinite(boltSeconds)) cycle = Math.max(cycle, boltSeconds);
        if (capacity > 0 && capacity <= 2 && Double.isFinite(emptyReload)) cycle = Math.max(cycle, emptyReload);
        return Math.max(base, Math.min(MAX_COOLING_GRACE_SECONDS, cycle * 1.25));
    }

    /**
     * Resolves the active profile for a weapon: explicit per-gun-ID override takes precedence,
     * followed by weapon class profile. Returns {@code null} for RPG/unknown unless overridden.
     */
    public MuzzleHeatProfile resolveProfile(String gunId, RecoilWeaponKind kind) {
        String normalizedId = normalizeGunId(gunId);
        if (normalizedId != null) {
            MuzzleHeatProfile override = gunOverrides.get(normalizedId);
            if (override != null) {
                return override;
            }
        }
        if (kind == null || kind == RecoilWeaponKind.RPG) {
            return null;
        }
        return classProfiles.get(kind);
    }

    /**
     * Parses a list of override entries of the form {@code "namespace:path=redStart,peak,coolDownSeconds"}.
     * Invalid entries are skipped cleanly; {@code invalidOut} (if non-null) receives rejected raw entries.
     */
    public static Map<String, MuzzleHeatProfile> parseGunOverrides(
            List<? extends String> rawEntries,
            List<String> invalidOut
    ) {
        if (rawEntries == null || rawEntries.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<String, MuzzleHeatProfile> parsed = new HashMap<>();
        for (String raw : rawEntries) {
            if (raw == null) {
                continue;
            }
            String trimmed = raw.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            int eq = trimmed.indexOf('=');
            if (eq <= 0 || eq == trimmed.length() - 1) {
                if (invalidOut != null) {
                    invalidOut.add(raw);
                }
                continue;
            }
            String gunId = normalizeGunId(trimmed.substring(0, eq));
            if (gunId == null) {
                if (invalidOut != null) {
                    invalidOut.add(raw);
                }
                continue;
            }
            String[] parts = trimmed.substring(eq + 1).split(",");
            if (parts.length != 3) {
                if (invalidOut != null) {
                    invalidOut.add(raw);
                }
                continue;
            }
            try {
                int redStart = Integer.parseInt(parts[0].trim());
                int peak = Integer.parseInt(parts[1].trim());
                double coolDown = Double.parseDouble(parts[2].trim());
                MuzzleHeatProfile profile = MuzzleHeatProfile.ofValidated(redStart, peak, coolDown);
                if (profile == null) {
                    if (invalidOut != null) {
                        invalidOut.add(raw);
                    }
                    continue;
                }
                parsed.put(gunId, profile);
            } catch (NumberFormatException ignored) {
                if (invalidOut != null) {
                    invalidOut.add(raw);
                }
            }
        }
        return parsed;
    }

    public static String normalizeGunId(String rawGunId) {
        if (rawGunId == null) {
            return null;
        }
        String normalized = rawGunId.trim().toLowerCase(Locale.ROOT);
        if (normalized.isEmpty() || !RESOURCE_ID_PATTERN.matcher(normalized).matches()) {
            return null;
        }
        return normalized;
    }

    public static double clampFinite(double value, double min, double max, double fallback) {
        if (!Double.isFinite(value)) {
            return fallback;
        }
        return Math.max(min, Math.min(max, value));
    }

    public boolean enabled() {
        return enabled;
    }

    public double brightness() {
        return brightness;
    }

    public double coolingGraceSeconds() {
        return coolingGraceSeconds;
    }

    public Map<RecoilWeaponKind, MuzzleHeatProfile> classProfiles() {
        return classProfiles;
    }

    public Map<String, MuzzleHeatProfile> gunOverrides() {
        return gunOverrides;
    }
}
