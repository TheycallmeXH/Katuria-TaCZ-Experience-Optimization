package com.katuria.taczopt.recoil;

import java.util.EnumMap;
import java.util.Map;

/**
 * Immutable snapshot of validated recoil curve tuning parameters for deterministic curve evaluation.
 */
public final class RecoilCurveTuning {
    public final boolean enabled;
    public final boolean highPrecisionSubFrameEval;
    public final RecoilCurvePreset preset;
    public final double blend;
    public final double vertical;
    public final double horizontal;
    public final double adsMultiplier;
    public final double hipfireMultiplier;
    public final double onsetSharpness;
    public final double recoverySmoothness;
    public final double rhythmResetScale;
    private final EnumMap<RecoilWeaponKind, Double> classGains;
    private final EnumMap<RecoilFireMode.ModeType, Double> modeGains;

    public RecoilCurveTuning(
            boolean enabled,
            boolean highPrecisionSubFrameEval,
            RecoilCurvePreset preset,
            double blend,
            double vertical,
            double horizontal,
            double adsMultiplier,
            double hipfireMultiplier,
            double onsetSharpness,
            double recoverySmoothness,
            double rhythmResetScale,
            Map<RecoilWeaponKind, Double> classGains,
            Map<RecoilFireMode.ModeType, Double> modeGains
    ) {
        this.enabled = enabled;
        this.highPrecisionSubFrameEval = highPrecisionSubFrameEval;
        this.preset = preset != null ? preset : RecoilCurvePreset.CLASSIC_FPS;
        this.blend = clamp(blend, 0.0, 1.0, 1.0);
        this.vertical = clamp(vertical, 0.10, 2.00, 1.0);
        this.horizontal = clamp(horizontal, 0.10, 2.00, 1.0);
        this.adsMultiplier = clamp(adsMultiplier, 0.25, 1.75, 1.0);
        this.hipfireMultiplier = clamp(hipfireMultiplier, 0.25, 1.75, 1.0);
        this.onsetSharpness = clamp(onsetSharpness, 0.50, 1.60, 1.0);
        this.recoverySmoothness = clamp(recoverySmoothness, 0.50, 1.50, 1.0);
        this.rhythmResetScale = clamp(rhythmResetScale, 0.50, 1.60, 1.0);

        this.classGains = new EnumMap<>(RecoilWeaponKind.class);
        for (RecoilWeaponKind kind : RecoilWeaponKind.values()) {
            double v = (classGains != null && classGains.containsKey(kind)) ? classGains.get(kind) : 1.0;
            this.classGains.put(kind, clamp(v, 0.0, 2.0, 1.0));
        }

        this.modeGains = new EnumMap<>(RecoilFireMode.ModeType.class);
        for (RecoilFireMode.ModeType type : RecoilFireMode.ModeType.values()) {
            double v = (modeGains != null && modeGains.containsKey(type)) ? modeGains.get(type) : 1.0;
            this.modeGains.put(type, clamp(v, 0.0, 2.0, 1.0));
        }
    }

    public static RecoilCurveTuning defaults() {
        return new RecoilCurveTuning(
                true, true, RecoilCurvePreset.CLASSIC_FPS,
                1.0, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0,
                null, null
        );
    }

    public double classGain(RecoilWeaponKind kind) {
        return kind == null ? 0.0 : classGains.getOrDefault(kind, 1.0);
    }

    public double modeGain(RecoilFireMode.ModeType modeType) {
        return modeType == null ? 0.0 : modeGains.getOrDefault(modeType, 1.0);
    }

    /**
     * Smoothly blends between hipfire and ADS recoil scales using a C1 smoothstep curve over
     * {@code aimingProgress in [0, 1]}.
     */
    public double effectiveStanceScale(double aimingProgress) {
        double p = clamp(aimingProgress, 0.0, 1.0, 0.0);
        double smooth = p * p * (3.0 - 2.0 * p);
        double hip = hipfireMultiplier * preset.hipfireScale;
        double ads = adsMultiplier * preset.adsScale;
        return hip + (ads - hip) * smooth;
    }

    public double effectivePitchGain(RecoilWeaponKind kind, RecoilFireMode.ModeType modeType, double aimingProgress) {
        double base = classGain(kind) * modeGain(modeType);
        if (base <= 0.0) {
            return 0.0;
        }
        return base * vertical * preset.pitchScale * effectiveStanceScale(aimingProgress);
    }

    public double effectiveYawGain(RecoilWeaponKind kind, RecoilFireMode.ModeType modeType, double aimingProgress) {
        double base = classGain(kind) * modeGain(modeType);
        if (base <= 0.0) {
            return 0.0;
        }
        return base * horizontal * preset.yawScale * effectiveStanceScale(aimingProgress);
    }

    public double effectiveOnsetMultiplier() {
        return clamp(onsetSharpness * preset.onsetScale, 0.40, 2.00, 1.0);
    }

    public double effectiveRecoverySmoothness() {
        return clamp(recoverySmoothness * preset.recoverySmoothnessScale, 0.45, 1.85, 1.0);
    }

    public double effectiveRhythmResetScale() {
        return clamp(rhythmResetScale * preset.rhythmResetScale, 0.40, 2.20, 1.0);
    }

    public static double clamp(double value, double min, double max, double fallback) {
        if (!Double.isFinite(value)) {
            return fallback;
        }
        return Math.max(min, Math.min(max, value));
    }
}
