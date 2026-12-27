package com.katuria.taczopt.recoil;

import java.util.Locale;

/**
 * Curated recoil curve presets that compose multiplicatively with user fine-tuning sliders.
 * <p>
 * {@link #CLASSIC_FPS} uses exact 1.0 neutral multipliers so default behavior matches
 * {@code TaCZ FPS Recoil Curves 1.1.0} faithfully.
 */
public enum RecoilCurvePreset {
    /** Faithful to TaCZ FPS Recoil Curves 1.1.0 defaults. */
    CLASSIC_FPS(1.00, 1.00, 1.00, 1.00, 1.00, 1.00, 1.00),
    /** Snappier initial kick onset with tighter horizontal sway and steady ADS tracking. */
    TACTICAL_CRISP(0.95, 0.85, 1.18, 1.12, 0.92, 0.92, 1.00),
    /** Tighter vertical & horizontal spread with faster burst rhythm reset for competitive gunplay. */
    COMPETITIVE_TIGHT(0.85, 0.78, 1.08, 1.15, 0.85, 0.88, 0.96),
    /** Heavier muzzle climb and slower recovery cadence for visceral milsim immersion. */
    MILSIM_HEAVY(1.15, 1.12, 1.10, 0.88, 1.18, 1.00, 1.08),
    /** Neutral base profile intended for full manual customization via sliders. */
    CUSTOM(1.00, 1.00, 1.00, 1.00, 1.00, 1.00, 1.00);

    public final double pitchScale;
    public final double yawScale;
    public final double onsetScale;
    public final double recoverySmoothnessScale;
    public final double rhythmResetScale;
    public final double adsScale;
    public final double hipfireScale;

    RecoilCurvePreset(
            double pitchScale,
            double yawScale,
            double onsetScale,
            double recoverySmoothnessScale,
            double rhythmResetScale,
            double adsScale,
            double hipfireScale
    ) {
        this.pitchScale = pitchScale;
        this.yawScale = yawScale;
        this.onsetScale = onsetScale;
        this.recoverySmoothnessScale = recoverySmoothnessScale;
        this.rhythmResetScale = rhythmResetScale;
        this.adsScale = adsScale;
        this.hipfireScale = hipfireScale;
    }

    public String langKey() {
        return "config.katuria_tacz_opt.recoil.preset." + name().toLowerCase(Locale.ROOT);
    }
}
