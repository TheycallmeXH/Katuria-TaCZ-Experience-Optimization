package com.katuria.taczopt.recoil;

import com.katuria.taczopt.KaturiaTaczOptMod;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.config.ModConfigEvent;

import java.util.EnumMap;

/**
 * Client configuration spec &amp; baked primitive fields for KTEO FPS Recoil Curves.
 * <p>
 * Preserves top-level keys ({@code enabled}, {@code blend}, {@code vertical}, {@code horizontal},
 * {@code [classes]}, {@code [modes]}) matching legacy {@code fpscurve-client.toml} so
 * {@link com.katuria.taczopt.LegacyConfigMigrator} can migrate existing player settings losslessly.
 * <p>
 * Registered strictly in {@code KteoClientInit} as {@code ModConfig.Type.CLIENT}
 * ({@code katuria_tacz_opt/recoil_curves.toml}).
 */
@Mod.EventBusSubscriber(modid = KaturiaTaczOptMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class RecoilCurveConfig {
    private static final ForgeConfigSpec.Builder BUILDER = new ForgeConfigSpec.Builder();

    // Legacy fpscurve-compatible top-level keys
    public static final ForgeConfigSpec.BooleanValue ENABLED_CONFIG;
    public static final ForgeConfigSpec.DoubleValue BLEND_CONFIG;
    public static final ForgeConfigSpec.DoubleValue VERTICAL_CONFIG;
    public static final ForgeConfigSpec.DoubleValue HORIZONTAL_CONFIG;
    public static final EnumMap<RecoilWeaponKind, ForgeConfigSpec.DoubleValue> CLASS_GAINS_CONFIG =
            new EnumMap<>(RecoilWeaponKind.class);
    public static final EnumMap<RecoilFireMode.ModeType, ForgeConfigSpec.DoubleValue> MODE_GAINS_CONFIG =
            new EnumMap<>(RecoilFireMode.ModeType.class);

    // KTEO optimization & curve-shaping keys
    public static final ForgeConfigSpec.EnumValue<RecoilCurvePreset> PRESET_CONFIG;
    public static final ForgeConfigSpec.BooleanValue HIGH_PRECISION_SUB_FRAME_EVAL_CONFIG;
    public static final ForgeConfigSpec.DoubleValue ADS_MULTIPLIER_CONFIG;
    public static final ForgeConfigSpec.DoubleValue HIPFIRE_MULTIPLIER_CONFIG;
    public static final ForgeConfigSpec.DoubleValue ONSET_SHARPNESS_CONFIG;
    public static final ForgeConfigSpec.DoubleValue RECOVERY_SMOOTHNESS_CONFIG;
    public static final ForgeConfigSpec.DoubleValue RHYTHM_RESET_SCALE_CONFIG;
    private static final ForgeConfigSpec.BooleanValue FATIGUE_ENABLED;
    private static final ForgeConfigSpec.DoubleValue FATIGUE_WEIGHT;
    private static final ForgeConfigSpec.DoubleValue FATIGUE_STRENGTH, FATIGUE_FREQUENCY_SCALE, FATIGUE_BUILD, FATIGUE_RECOVERY, CROUCH_EFFORT;

    public static final ForgeConfigSpec SPEC;

    static {
        ENABLED_CONFIG = BUILDER
                .comment("Enable KTEO FPS Recoil Curves. When false, retains vanilla TaCZ camera recoil splines.")
                .define("enabled", true);
        BLEND_CONFIG = BUILDER
                .comment("Curve blend ratio: 0.0 = vanilla TaCZ spline, 1.0 = full FPS Recoil Curve shaping.")
                .defineInRange("blend", 1.0, 0.0, 1.0);
        VERTICAL_CONFIG = BUILDER
                .comment("Global vertical (pitch) recoil curve intensity multiplier.")
                .defineInRange("vertical", 1.0, 0.1, 2.0);
        HORIZONTAL_CONFIG = BUILDER
                .comment("Global horizontal (yaw) recoil curve intensity multiplier.")
                .defineInRange("horizontal", 1.0, 0.1, 2.0);

        BUILDER.comment("Per-weapon-class recoil curve intensity. Set to 0.0 to keep vanilla TaCZ spline for that class.")
                .push("classes");
        for (RecoilWeaponKind kind : RecoilWeaponKind.values()) {
            CLASS_GAINS_CONFIG.put(
                    kind,
                    BUILDER.defineInRange(kind.configKey(), 1.0, 0.0, 2.0)
            );
        }
        BUILDER.pop();

        BUILDER.comment("Per-fire-mode recoil curve intensity (multiplied with weapon class). Set to 0.0 for vanilla TaCZ spline.")
                .push("modes");
        for (RecoilFireMode.ModeType mode : RecoilFireMode.ModeType.values()) {
            MODE_GAINS_CONFIG.put(
                    mode,
                    BUILDER.defineInRange(mode.configKey(), 1.0, 0.0, 2.0)
            );
        }
        BUILDER.pop();

        BUILDER.comment("KTEO curve shaping presets, ADS/hipfire scaling, and high-refresh-rate sub-frame evaluation.")
                .push("kteo_optimizations");
        PRESET_CONFIG = BUILDER
                .comment("Recoil curve feel preset: CLASSIC_FPS (faithful to fpscurve 1.1.0), TACTICAL_CRISP, COMPETITIVE_TIGHT, MILSIM_HEAVY, CUSTOM.")
                .defineEnum("preset", RecoilCurvePreset.CLASSIC_FPS);
        HIGH_PRECISION_SUB_FRAME_EVAL_CONFIG = BUILDER
                .comment("Use nanosecond sub-millisecond spline evaluation with lag-spike tail completion for jitter-free 120Hz-360Hz+ camera recoil.")
                .define("highPrecisionSubFrameEval", true);
        ADS_MULTIPLIER_CONFIG = BUILDER
                .comment("Recoil curve intensity multiplier while aiming down sights (smoothly blended by ADS progress).")
                .defineInRange("adsMultiplier", 1.0, 0.25, 1.75);
        HIPFIRE_MULTIPLIER_CONFIG = BUILDER
                .comment("Recoil curve intensity multiplier while firing from the hip.")
                .defineInRange("hipfireMultiplier", 1.0, 0.25, 1.75);
        ONSET_SHARPNESS_CONFIG = BUILDER
                .comment("Initial kick onset slope sharpness (1.0 = classic fpscurve, higher = snappier first-30ms punch).")
                .defineInRange("onsetSharpness", 1.0, 0.50, 1.60);
        RECOVERY_SMOOTHNESS_CONFIG = BUILDER
                .comment("Tail recovery settle speed (1.0 = classic fpscurve, higher = faster return settle).")
                .defineInRange("recoverySmoothness", 1.0, 0.50, 1.50);
        RHYTHM_RESET_SCALE_CONFIG = BUILDER
                .comment("Sustained-fire rhythm reset window multiplier (lower = resets burst/spray heat faster between pauses).")
                .defineInRange("rhythmResetScale", 1.0, 0.50, 1.60);
        BUILDER.pop();

        BUILDER.comment("Camera-only ADS fatigue, independent of recoil curve shaping.").push("arm_fatigue");
        FATIGUE_ENABLED = BUILDER.define("enabled", true);
        FATIGUE_WEIGHT = BUILDER.comment("Gun weight influence on ADS effort. 0 = off, 1 = normal.")
                .defineInRange("weightStrength", 1.0, 0.0, 2.0);
        FATIGUE_STRENGTH = BUILDER.comment("ADS fatigue camera sway amplitude multiplier. 0 = off, 1 = default.")
                .defineInRange("strength", 1.0, 0.0, 2.0);
        FATIGUE_FREQUENCY_SCALE = BUILDER.comment("ADS fatigue sway frequency multiplier. Lower = slower, heavier sway; 1.0 = default.")
                .defineInRange("frequencyScale", 1.0, 0.2, 1.5);
        FATIGUE_BUILD = BUILDER.defineInRange("buildSeconds", 3.0, 0.5, 12.0);
        FATIGUE_RECOVERY = BUILDER.defineInRange("recoverySeconds", 4.0, 0.5, 20.0);
        CROUCH_EFFORT = BUILDER.comment("Fatigue build effort multiplier while crouched. 0 = no buildup while crouched, 1 = same as standing.")
                .defineInRange("crouchEffort", 0.75, 0.0, 1.0);
        BUILDER.pop();
        SPEC = BUILDER.build();
    }

    // Baked primitive fields for zero-overhead per-shot / per-frame reads
    public static boolean enabled = true;
    public static boolean highPrecisionSubFrameEval = true;
    public static RecoilCurvePreset preset = RecoilCurvePreset.CLASSIC_FPS;
    public static double blend = 1.0;
    public static double vertical = 1.0;
    public static double horizontal = 1.0;
    public static double adsMultiplier = 1.0;
    public static double hipfireMultiplier = 1.0;
    public static double onsetSharpness = 1.0;
    public static double recoverySmoothness = 1.0;
    public static double rhythmResetScale = 1.0;
    public static boolean fatigueEnabled = true;
    public static double fatigueWeightStrength = 1.0;
    public static double fatigueStrength = 1.0;
    public static double fatigueFrequencyScale = 1.0;
    public static double fatigueBuildSeconds = 3.0;
    public static double fatigueRecoverySeconds = 4.0;
    public static double crouchEffort = 0.75;

    private static final EnumMap<RecoilWeaponKind, Double> bakedClassGains = new EnumMap<>(RecoilWeaponKind.class);
    private static final EnumMap<RecoilFireMode.ModeType, Double> bakedModeGains = new EnumMap<>(RecoilFireMode.ModeType.class);
    private static volatile RecoilCurveTuning cachedSnapshot = RecoilCurveTuning.defaults();

    static {
        for (RecoilWeaponKind kind : RecoilWeaponKind.values()) {
            bakedClassGains.put(kind, 1.0);
        }
        for (RecoilFireMode.ModeType mode : RecoilFireMode.ModeType.values()) {
            bakedModeGains.put(mode, 1.0);
        }
        rebuildSnapshot();
    }

    private RecoilCurveConfig() {
    }

    public static double getClassGain(RecoilWeaponKind kind) {
        return bakedClassGains.getOrDefault(kind, 1.0);
    }

    public static void setClassGain(RecoilWeaponKind kind, double value) {
        if (kind != null) {
            bakedClassGains.put(kind, RecoilCurveTuning.clamp(value, 0.0, 2.0, 1.0));
        }
    }

    public static double getModeGain(RecoilFireMode.ModeType mode) {
        return bakedModeGains.getOrDefault(mode, 1.0);
    }

    public static void setModeGain(RecoilFireMode.ModeType mode, double value) {
        if (mode != null) {
            bakedModeGains.put(mode, RecoilCurveTuning.clamp(value, 0.0, 2.0, 1.0));
        }
    }

    public static RecoilCurveTuning snapshot() {
        return cachedSnapshot;
    }

    @SubscribeEvent
    static void onConfigLoad(ModConfigEvent.Loading event) {
        if (event.getConfig().getSpec() == SPEC) {
            bake();
        }
    }

    @SubscribeEvent
    static void onConfigReload(ModConfigEvent.Reloading event) {
        if (event.getConfig().getSpec() == SPEC) {
            bake();
        }
    }

    public static void bake() {
        if (!SPEC.isLoaded()) {
            rebuildSnapshot();
            return;
        }
        enabled = ENABLED_CONFIG.get();
        fatigueEnabled = FATIGUE_ENABLED.get();
        fatigueWeightStrength = RecoilCurveTuning.clamp(FATIGUE_WEIGHT.get(), 0, 2, 1);
        fatigueStrength = RecoilCurveTuning.clamp(FATIGUE_STRENGTH.get(), 0, 2, 1);
        fatigueFrequencyScale = RecoilCurveTuning.clamp(FATIGUE_FREQUENCY_SCALE.get(), 0.2, 1.5, 1.0);
        fatigueBuildSeconds = RecoilCurveTuning.clamp(FATIGUE_BUILD.get(), 0.5, 12, 3);
        fatigueRecoverySeconds = RecoilCurveTuning.clamp(FATIGUE_RECOVERY.get(), 0.5, 20, 4);
        crouchEffort = RecoilCurveTuning.clamp(CROUCH_EFFORT.get(), 0, 1, 0.75);
        blend = RecoilCurveTuning.clamp(BLEND_CONFIG.get(), 0.0, 1.0, 1.0);
        vertical = RecoilCurveTuning.clamp(VERTICAL_CONFIG.get(), 0.1, 2.0, 1.0);
        horizontal = RecoilCurveTuning.clamp(HORIZONTAL_CONFIG.get(), 0.1, 2.0, 1.0);

        for (RecoilWeaponKind kind : RecoilWeaponKind.values()) {
            ForgeConfigSpec.DoubleValue entry = CLASS_GAINS_CONFIG.get(kind);
            if (entry != null) {
                bakedClassGains.put(kind, RecoilCurveTuning.clamp(entry.get(), 0.0, 2.0, 1.0));
            }
        }
        for (RecoilFireMode.ModeType mode : RecoilFireMode.ModeType.values()) {
            ForgeConfigSpec.DoubleValue entry = MODE_GAINS_CONFIG.get(mode);
            if (entry != null) {
                bakedModeGains.put(mode, RecoilCurveTuning.clamp(entry.get(), 0.0, 2.0, 1.0));
            }
        }

        preset = PRESET_CONFIG.get() != null ? PRESET_CONFIG.get() : RecoilCurvePreset.CLASSIC_FPS;
        highPrecisionSubFrameEval = HIGH_PRECISION_SUB_FRAME_EVAL_CONFIG.get();
        adsMultiplier = RecoilCurveTuning.clamp(ADS_MULTIPLIER_CONFIG.get(), 0.25, 1.75, 1.0);
        hipfireMultiplier = RecoilCurveTuning.clamp(HIPFIRE_MULTIPLIER_CONFIG.get(), 0.25, 1.75, 1.0);
        onsetSharpness = RecoilCurveTuning.clamp(ONSET_SHARPNESS_CONFIG.get(), 0.50, 1.60, 1.0);
        recoverySmoothness = RecoilCurveTuning.clamp(RECOVERY_SMOOTHNESS_CONFIG.get(), 0.50, 1.50, 1.0);
        rhythmResetScale = RecoilCurveTuning.clamp(RHYTHM_RESET_SCALE_CONFIG.get(), 0.50, 1.60, 1.0);

        rebuildSnapshot();
    }

    public static void saveToSpecAndBake() {
        if (!SPEC.isLoaded()) {
            rebuildSnapshot();
            return;
        }
        ENABLED_CONFIG.set(enabled);
        FATIGUE_ENABLED.set(fatigueEnabled);
        FATIGUE_WEIGHT.set(RecoilCurveTuning.clamp(fatigueWeightStrength, 0, 2, 1));
        FATIGUE_STRENGTH.set(RecoilCurveTuning.clamp(fatigueStrength, 0, 2, 1));
        FATIGUE_FREQUENCY_SCALE.set(RecoilCurveTuning.clamp(fatigueFrequencyScale, 0.2, 1.5, 1.0));
        FATIGUE_BUILD.set(RecoilCurveTuning.clamp(fatigueBuildSeconds, 0.5, 12, 3));
        FATIGUE_RECOVERY.set(RecoilCurveTuning.clamp(fatigueRecoverySeconds, 0.5, 20, 4));
        CROUCH_EFFORT.set(RecoilCurveTuning.clamp(crouchEffort, 0, 1, 0.75));
        BLEND_CONFIG.set(RecoilCurveTuning.clamp(blend, 0.0, 1.0, 1.0));
        VERTICAL_CONFIG.set(RecoilCurveTuning.clamp(vertical, 0.1, 2.0, 1.0));
        HORIZONTAL_CONFIG.set(RecoilCurveTuning.clamp(horizontal, 0.1, 2.0, 1.0));

        for (RecoilWeaponKind kind : RecoilWeaponKind.values()) {
            ForgeConfigSpec.DoubleValue entry = CLASS_GAINS_CONFIG.get(kind);
            if (entry != null) {
                entry.set(getClassGain(kind));
            }
        }
        for (RecoilFireMode.ModeType mode : RecoilFireMode.ModeType.values()) {
            ForgeConfigSpec.DoubleValue entry = MODE_GAINS_CONFIG.get(mode);
            if (entry != null) {
                entry.set(getModeGain(mode));
            }
        }

        PRESET_CONFIG.set(preset != null ? preset : RecoilCurvePreset.CLASSIC_FPS);
        HIGH_PRECISION_SUB_FRAME_EVAL_CONFIG.set(highPrecisionSubFrameEval);
        ADS_MULTIPLIER_CONFIG.set(RecoilCurveTuning.clamp(adsMultiplier, 0.25, 1.75, 1.0));
        HIPFIRE_MULTIPLIER_CONFIG.set(RecoilCurveTuning.clamp(hipfireMultiplier, 0.25, 1.75, 1.0));
        ONSET_SHARPNESS_CONFIG.set(RecoilCurveTuning.clamp(onsetSharpness, 0.50, 1.60, 1.0));
        RECOVERY_SMOOTHNESS_CONFIG.set(RecoilCurveTuning.clamp(recoverySmoothness, 0.50, 1.50, 1.0));
        RHYTHM_RESET_SCALE_CONFIG.set(RecoilCurveTuning.clamp(rhythmResetScale, 0.50, 1.60, 1.0));

        try {
            SPEC.save();
        } catch (IllegalStateException ignored) {
        }
        bake();
    }

    private static void rebuildSnapshot() {
        cachedSnapshot = new RecoilCurveTuning(
                enabled,
                highPrecisionSubFrameEval,
                preset,
                blend,
                vertical,
                horizontal,
                adsMultiplier,
                hipfireMultiplier,
                onsetSharpness,
                recoverySmoothness,
                rhythmResetScale,
                bakedClassGains,
                bakedModeGains
        );
    }
}
