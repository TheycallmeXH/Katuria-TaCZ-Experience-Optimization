package com.katuria.taczopt.magcheck;

/**
 * Immutable frame snapshot exposed by {@code MagCheckClientRuntime.getHudSnapshot()} for the
 * floating holographic magazine-check HUD.
 * <p>
 * Pure Java record with zero Minecraft client dependencies so HUD layout models can be unit-tested
 * headlessly.
 *
 * @param active               Whether a local magazine check (or its smooth abort fade) is active.
 * @param phase                Current animation phase ({@link MagCheckPhase}).
 * @param progress             Normalized animation progress in {@code [0.0, 1.0]}.
 * @param abortFade            Smooth abort fade multiplier in {@code [0.0, 1.0]} ({@code 1.0} when not aborting).
 * @param ammoInMag            Current rounds inside the detachable magazine (excluding chambered round).
 * @param maxMagCapacity       Maximum capacity of the currently fitted magazine (including extended mag).
 * @param bulletInBarrel       Whether a round is currently chambered (+1).
 * @param extendedMagLevel     Installed extended magazine level ({@code 0} = standard, {@code 1..3} = extended).
 * @param gunId                TaCZ gun resource id (e.g. {@code "tacz:m4a1"}), or empty string.
 * @param magFamily            Resolved magazine profile family (e.g. {@code "ar_straight"}, {@code "ak_rock"}).
 * @param projectedAnchorValid Whether {@code anchorNormX/Y} contains a valid live 2D projection of the mag bone.
 * @param anchorNormX          Normalized viewport X in {@code [0.0, 1.0]} (left to right) when valid.
 * @param anchorNormY          Normalized viewport Y in {@code [0.0, 1.0]} (top to bottom) when valid.
 */
public record MagCheckHudSnapshot(
        boolean active,
        MagCheckPhase phase,
        float progress,
        float abortFade,
        int ammoInMag,
        int maxMagCapacity,
        boolean bulletInBarrel,
        int extendedMagLevel,
        String gunId,
        String magFamily,
        boolean projectedAnchorValid,
        float anchorNormX,
        float anchorNormY
) {
    public static final MagCheckHudSnapshot INACTIVE = new MagCheckHudSnapshot(
            false,
            MagCheckPhase.IDLE,
            0.0F,
            0.0F,
            0,
            0,
            false,
            0,
            "",
            "default",
            false,
            0.5F,
            0.5F
    );

    public float fillFraction() {
        if (maxMagCapacity <= 0) {
            return 0.0F;
        }
        return Math.max(0.0F, Math.min(1.0F, (float) ammoInMag / (float) maxMagCapacity));
    }
}
