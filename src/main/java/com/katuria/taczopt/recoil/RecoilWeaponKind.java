package com.katuria.taczopt.recoil;

import java.util.Locale;

/**
 * Per-weapon-class recoil curve profiles faithfully preserving {@code TaCZ FPS Recoil Curves}
 * ({@code fpscurve-1.1.0}, MIT) tuning parameters with extended gunpack alias classification.
 */
public enum RecoilWeaponKind {
    RIFLE(0.89, 1.14, 0.81, 4.0, 0.21, 1.55, 370.0),
    SMG(0.79, 1.01, 0.72, 5.5, 0.29, 1.78, 275.0),
    MG(0.98, 1.09, 0.66, 3.2, 0.14, 1.22, 480.0),
    PISTOL(1.01, 1.13, 0.94, 2.2, 0.12, 1.93, 300.0),
    SHOTGUN(1.04, 1.12, 0.97, 1.7, 0.08, 1.14, 505.0),
    DMR(0.96, 1.12, 0.91, 2.7, 0.11, 1.52, 390.0),
    SNIPER(1.02, 1.08, 0.98, 1.5, 0.06, 0.90, 585.0),
    RPG(1.00, 1.03, 1.00, 1.0, 0.03, 0.62, 650.0);

    public final double opening;
    public final double peak;
    public final double plateau;
    public final double apex;
    public final double spread;
    public final double onset;
    public final double resetMs;

    RecoilWeaponKind(
            double opening,
            double peak,
            double plateau,
            double apex,
            double spread,
            double onset,
            double resetMs
    ) {
        this.opening = opening;
        this.peak = peak;
        this.plateau = plateau;
        this.apex = apex;
        this.spread = spread;
        this.onset = onset;
        this.resetMs = resetMs;
    }

    /**
     * Classifies a TaCZ weapon by its {@code ClientGunIndex#getType()} and gun resource path.
     *
     * @param gunType raw type string from TaCZ gun index (may be null)
     * @param gunPath resource path of the gun ID (e.g. {@code "sr25"}, may be null)
     * @return matching weapon class, or {@code null} if unrecognized
     */
    public static RecoilWeaponKind classify(String gunType, String gunPath) {
        if (gunType == null) {
            return null;
        }
        if (gunPath != null) {
            String normalizedPath = gunPath.toLowerCase(Locale.ROOT);
            if (normalizedPath.equals("sr25")
                    || normalizedPath.equals("sr25pc")
                    || normalizedPath.equals("svd")) {
                return DMR;
            }
        }
        return switch (gunType.toLowerCase(Locale.ROOT).trim()) {
            case "rifle", "ar", "assault_rifle", "carbine" -> RIFLE;
            case "smg", "pdw" -> SMG;
            case "mg", "lmg", "machine_gun", "hmg" -> MG;
            case "pistol", "handgun", "revolver", "sidearm" -> PISTOL;
            case "shotgun", "sg" -> SHOTGUN;
            case "dmr", "marksman", "battle_rifle" -> DMR;
            case "sniper", "sniper_rifle" -> SNIPER;
            case "rpg", "launcher" -> RPG;
            default -> null;
        };
    }

    /**
     * Evaluates the sustained-fire vertical lift multiplier for a given continuous shot count.
     * Ramps via quadratic ease-out from {@link #opening} to {@link #peak} over {@code [0, apex]},
     * then settles smoothly via a Gaussian tail toward {@link #plateau}.
     */
    public double lift(double shotCount) {
        if (!Double.isFinite(shotCount) || shotCount <= 0.0) {
            return opening;
        }
        double u = shotCount / apex;
        if (u < 1.0) {
            return opening + (peak - opening) * u * (2.0 - u);
        }
        double delta = u - 1.0;
        return plateau + (peak - plateau) * Math.exp(-0.66 * delta * delta);
    }

    public String configKey() {
        return name().toLowerCase(Locale.ROOT);
    }
}
