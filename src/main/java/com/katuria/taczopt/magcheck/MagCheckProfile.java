package com.katuria.taczopt.magcheck;

import java.util.List;

/**
 * Curated per-family or per-weapon tuning profile for Tactical Magazine Check synthesis.
 * <p>
 * Supports three authentic real-world weapon check mechanics via {@link CheckMode}:
 * <ul>
 *   <li>{@link CheckMode#DETACH_WRIST_TURN}: Single-magazine extract, 2-beat wrist-turn visual
 *       inspect (feed lips + side witness holes), and firm palm-slap re-seat.</li>
 *   <li>{@link CheckMode#TOP_COVER_PEEK}: Belt-fed machine guns ({@code lmg_box}: M249, PKM,
 *       FN Evolys) lift the feed-tray top cover to inspect the brass belt while the ammo box stays
 *       attached, then slam the cover shut.</li>
 *   <li>{@link CheckMode#WORKSPACE_TILT}: Translucent top-mounted magazines ({@code p90_top}: FN P90)
 *       keep the magazine seated and cant/lift the weapon into the eye workspace to read the clear
 *       magazine directly.</li>
 * </ul>
 * Pure Java record with zero Minecraft client dependencies.
 */
public record MagCheckProfile(
        String familyId,
        CheckMode checkMode,
        boolean skip,
        float extractPeakFraction,
        float extractDurationSec,
        float inspectDurationSec,
        float reseatDurationSec,
        float[] magInspectOffset,
        float[] magInspectRotDeg,
        float[] gunCounterCantDeg,
        float[] gunInspectOffset,
        float[] slapImpulse,
        float[] slapGunKickDeg,
        float[] hudAnchorOffset,
        float glanceScale,
        List<String> magBoneHints
) {
    public enum CheckMode {
        DETACH_WRIST_TURN,
        TOP_COVER_PEEK,
        WORKSPACE_TILT;

        public static CheckMode parseOrDefault(String raw, CheckMode fallback) {
            if (raw == null || raw.isBlank()) {
                return fallback;
            }
            for (CheckMode mode : values()) {
                if (mode.name().equalsIgnoreCase(raw.trim())) {
                    return mode;
                }
            }
            return fallback;
        }
    }

    public static final float AUTO_DETECT_PEAK = -1.0F;

    public static final List<String> DEFAULT_MAG_BONES = List.of(
            "mag_and_lefthand",
            "mag_and_bullet",
            "magazine_and_hand",
            "magazine_and_bullet",
            "mag_and_hand",
            "mag_and_lh",
            "lefthand_and_mag",
            "lh_and_mag",
            "mag_extended_3",
            "mag_extended_2",
            "mag_extended_1",
            "mag_extended",
            "mag_standard",
            "mag_normal",
            "magazine",
            "magzine",
            "MAGZINE",
            "Mag",
            "mag",
            "drum",
            "mag_drum"
    );

    public static final MagCheckProfile SKIP_PROFILE = new MagCheckProfile(
            "skip",
            CheckMode.DETACH_WRIST_TURN,
            true,
            AUTO_DETECT_PEAK,
            0.0F,
            0.0F,
            0.0F,
            new float[]{0.0F, 0.0F, 0.0F},
            new float[]{0.0F, 0.0F, 0.0F},
            new float[]{0.0F, 0.0F, 0.0F},
            new float[]{0.0F, 0.0F, 0.0F},
            new float[]{0.0F, 0.0F, 0.0F},
            new float[]{0.0F, 0.0F, 0.0F},
            new float[]{0.0F, 0.0F, 0.0F},
            0.0F,
            List.of()
    );

    public static final MagCheckProfile DEFAULT_PROFILE = new MagCheckProfile(
            "ar_straight",
            CheckMode.DETACH_WRIST_TURN,
            false,
            AUTO_DETECT_PEAK,
            0.44F,
            0.80F,
            0.50F,
            new float[]{0.055F, 0.105F, 0.068F},
            new float[]{30.0F, -30.0F, 22.0F},
            new float[]{-6.0F, -5.0F, -8.0F},
            new float[]{-0.025F, 0.022F, 0.016F},
            new float[]{0.0F, 0.028F, 0.0F},
            new float[]{-2.8F, 0.5F, -1.9F},
            new float[]{0.0F, -0.06F, 0.0F},
            1.0F,
            DEFAULT_MAG_BONES
    );

    public float totalDurationSec() {
        float total = extractDurationSec + inspectDurationSec + reseatDurationSec;
        return total > 0.1F ? total : 1.74F;
    }

    public int totalDurationMs(double speedMultiplier) {
        double speed = Double.isFinite(speedMultiplier) ? Math.max(0.5, Math.min(2.0, speedMultiplier)) : 1.0;
        return Math.max(500, (int) Math.round((totalDurationSec() / speed) * 1000.0));
    }

    public float extractEndNormalized() {
        return extractDurationSec / totalDurationSec();
    }

    public float inspectEndNormalized() {
        return (extractDurationSec + inspectDurationSec) / totalDurationSec();
    }

    public MagCheckProfile withExtendedMagTuning(int extendedMagLevel, boolean drumLike) {
        if (skip || checkMode != CheckMode.DETACH_WRIST_TURN || (extendedMagLevel <= 0 && !drumLike)) {
            return this;
        }
        boolean heavy = drumLike || extendedMagLevel >= 3;
        float durationScale = heavy ? 1.18F : (1.0F + 0.05F * Math.min(2, extendedMagLevel));
        float rotScale = heavy ? 0.72F : 0.85F;
        float kickScale = heavy ? 1.30F : 1.10F;
        float adjustedGlance = heavy ? Math.min(glanceScale, 0.65F) : glanceScale;
        float[] adjustedRot = new float[]{
                magInspectRotDeg[0] * rotScale,
                magInspectRotDeg[1] * rotScale,
                magInspectRotDeg[2] * rotScale
        };
        float[] adjustedKick = new float[]{
                slapGunKickDeg[0] * kickScale,
                slapGunKickDeg[1],
                slapGunKickDeg[2] * (heavy ? 1.22F : 1.08F)
        };
        return new MagCheckProfile(
                drumLike ? "drum" : familyId,
                checkMode,
                false,
                extractPeakFraction,
                extractDurationSec * durationScale,
                inspectDurationSec * (heavy ? 1.10F : 1.04F),
                reseatDurationSec * durationScale,
                magInspectOffset,
                adjustedRot,
                gunCounterCantDeg,
                gunInspectOffset,
                slapImpulse,
                adjustedKick,
                hudAnchorOffset,
                adjustedGlance,
                magBoneHints
        );
    }
}
