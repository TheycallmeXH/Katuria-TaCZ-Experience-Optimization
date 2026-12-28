package com.katuria.taczopt.muzzle;

import com.katuria.taczopt.KaturiaTaczOptMod;
import com.katuria.taczopt.recoil.RecoilWeaponKind;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.config.ModConfigEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Client configuration spec and baked primitive fields for heated glowing muzzles on sustained fire.
 * <p>
 * Registered strictly in {@code KteoClientInit} as {@code ModConfig.Type.CLIENT}
 * ({@code katuria_tacz_opt/muzzle_heat.toml}).
 */
@Mod.EventBusSubscriber(modid = KaturiaTaczOptMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class MuzzleHeatConfig {
    private static final Logger LOGGER = LoggerFactory.getLogger(MuzzleHeatConfig.class);

    public static final int MIN_RED_START_SHOTS = 1;
    public static final int MAX_RED_START_SHOTS = 500;
    public static final int MIN_PEAK_SHOTS = 2;
    public static final int MAX_PEAK_SHOTS = 1000;
    public static final double MIN_COOLDOWN_SECONDS = 0.5;
    public static final double MAX_COOLDOWN_SECONDS = 120.0;

    private static final ForgeConfigSpec.Builder BUILDER = new ForgeConfigSpec.Builder();

    public static final ForgeConfigSpec.BooleanValue ENABLED_CONFIG;
    public static final ForgeConfigSpec.DoubleValue BRIGHTNESS_CONFIG;
    public static final ForgeConfigSpec.DoubleValue COOLING_GRACE_SECONDS_CONFIG;
    public static final ForgeConfigSpec.ConfigValue<List<? extends String>> GUN_OVERRIDES_CONFIG;

    public static final EnumMap<RecoilWeaponKind, ClassProfileConfig> CLASS_PROFILES_CONFIG =
            new EnumMap<>(RecoilWeaponKind.class);

    public static final ForgeConfigSpec SPEC;

    public static final class ClassProfileConfig {
        public final ForgeConfigSpec.IntValue redStartShots;
        public final ForgeConfigSpec.IntValue peakShots;
        public final ForgeConfigSpec.DoubleValue coolDownSeconds;

        ClassProfileConfig(
                ForgeConfigSpec.IntValue redStartShots,
                ForgeConfigSpec.IntValue peakShots,
                ForgeConfigSpec.DoubleValue coolDownSeconds
        ) {
            this.redStartShots = redStartShots;
            this.peakShots = peakShots;
            this.coolDownSeconds = coolDownSeconds;
        }
    }

    static {
        ENABLED_CONFIG = BUILDER
                .comment("Enable pure client-side heated muzzle glow on sustained fire.")
                .define("enabled", MuzzleHeatSettings.DEFAULT_ENABLED);
        BRIGHTNESS_CONFIG = BUILDER
                .comment("Glow intensity multiplier (0.0 = off, 1.0 = default, up to 2.0 = extra bright).")
                .defineInRange(
                        "brightness",
                        MuzzleHeatSettings.DEFAULT_BRIGHTNESS,
                        MuzzleHeatSettings.MIN_BRIGHTNESS,
                        MuzzleHeatSettings.MAX_BRIGHTNESS
                );
        COOLING_GRACE_SECONDS_CONFIG = BUILDER
                .comment("Base delay in seconds after the last shot before muzzle heat begins cooling down. "
                        + "Accounts for weapon class, nominal RPM, bolt time and mandatory one- or two-round reloads.")
                .defineInRange(
                        "coolingGraceSeconds",
                        MuzzleHeatSettings.DEFAULT_COOLING_GRACE_SECONDS,
                        MuzzleHeatSettings.MIN_COOLING_GRACE_SECONDS,
                        MuzzleHeatSettings.MAX_COOLING_GRACE_SECONDS
                );
        GUN_OVERRIDES_CONFIG = BUILDER
                .comment("Optional per-gun-ID overrides of the form \"namespace:path=redStartShots,peakShots,coolDownSeconds\", "
                        + "for example \"tacz:ak47=16,40,10.0\". Requires 0 < redStartShots < peakShots and coolDownSeconds > 0.")
                .defineListAllowEmpty(
                        List.of("gunOverrides"),
                        Collections::emptyList,
                        entry -> entry instanceof String
                );

        BUILDER.comment("Per-weapon-class sustained-fire heat curves (RPG and unknown weapon classes are skipped by default).")
                .push("classes");
        for (Map.Entry<RecoilWeaponKind, MuzzleHeatProfile> entry : MuzzleHeatSettings.defaultClassProfiles().entrySet()) {
            RecoilWeaponKind kind = entry.getKey();
            MuzzleHeatProfile def = entry.getValue();
            BUILDER.push(kind.configKey());
            ForgeConfigSpec.IntValue redStart = BUILDER
                    .comment("Shots required before red glow starts appearing (must be < peakShots).")
                    .defineInRange("redStartShots", def.redStartShots(), MIN_RED_START_SHOTS, MAX_RED_START_SHOTS);
            ForgeConfigSpec.IntValue peak = BUILDER
                    .comment("Shots required to reach peak bright orange-red heat (must be > redStartShots).")
                    .defineInRange("peakShots", def.peakShots(), MIN_PEAK_SHOTS, MAX_PEAK_SHOTS);
            ForgeConfigSpec.DoubleValue coolDown = BUILDER
                    .comment("Seconds to cool from full heat (1.0) back to zero after cooling grace expires.")
                    .defineInRange("coolDownSeconds", def.coolDownSeconds(), MIN_COOLDOWN_SECONDS, MAX_COOLDOWN_SECONDS);
            CLASS_PROFILES_CONFIG.put(kind, new ClassProfileConfig(redStart, peak, coolDown));
            BUILDER.pop();
        }
        BUILDER.pop();

        SPEC = BUILDER.build();
    }

    // Baked primitive fields for zero-overhead per-shot / per-frame reads
    public static boolean enabled = MuzzleHeatSettings.DEFAULT_ENABLED;
    public static double brightness = MuzzleHeatSettings.DEFAULT_BRIGHTNESS;
    public static double coolingGraceSeconds = MuzzleHeatSettings.DEFAULT_COOLING_GRACE_SECONDS;

    private static volatile MuzzleHeatSettings cachedSettings = MuzzleHeatSettings.defaults();

    private MuzzleHeatConfig() {
    }

    public static MuzzleHeatSettings settings() {
        return cachedSettings;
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
            return;
        }
        boolean bakedEnabled = ENABLED_CONFIG.get();
        double bakedBrightness = MuzzleHeatSettings.clampFinite(
                BRIGHTNESS_CONFIG.get(),
                MuzzleHeatSettings.MIN_BRIGHTNESS,
                MuzzleHeatSettings.MAX_BRIGHTNESS,
                MuzzleHeatSettings.DEFAULT_BRIGHTNESS
        );
        double bakedGrace = MuzzleHeatSettings.clampFinite(
                COOLING_GRACE_SECONDS_CONFIG.get(),
                MuzzleHeatSettings.MIN_COOLING_GRACE_SECONDS,
                MuzzleHeatSettings.MAX_COOLING_GRACE_SECONDS,
                MuzzleHeatSettings.DEFAULT_COOLING_GRACE_SECONDS
        );

        EnumMap<RecoilWeaponKind, MuzzleHeatProfile> bakedClasses = new EnumMap<>(RecoilWeaponKind.class);
        for (Map.Entry<RecoilWeaponKind, ClassProfileConfig> entry : CLASS_PROFILES_CONFIG.entrySet()) {
            RecoilWeaponKind kind = entry.getKey();
            ClassProfileConfig cfg = entry.getValue();
            MuzzleHeatProfile fallback = MuzzleHeatSettings.defaultProfileFor(kind);
            int redStart = cfg.redStartShots.get();
            int peak = cfg.peakShots.get();
            double coolDown = cfg.coolDownSeconds.get();
            MuzzleHeatProfile validated = MuzzleHeatProfile.ofValidated(redStart, peak, coolDown);
            if (validated == null) {
                LOGGER.warn(
                        "[KTEO muzzle_heat] Invalid class profile for {} (redStart={}, peak={}, coolDown={}); falling back to {}",
                        kind.configKey(), redStart, peak, coolDown, fallback
                );
                validated = fallback;
            }
            if (validated != null) {
                bakedClasses.put(kind, validated);
            }
        }

        List<String> invalidOverrides = new ArrayList<>();
        Map<String, MuzzleHeatProfile> parsedOverrides =
                MuzzleHeatSettings.parseGunOverrides(GUN_OVERRIDES_CONFIG.get(), invalidOverrides);
        if (!invalidOverrides.isEmpty()) {
            LOGGER.warn("[KTEO muzzle_heat] Ignored {} invalid gunOverrides entries: {}",
                    invalidOverrides.size(), invalidOverrides);
        }

        enabled = bakedEnabled;
        brightness = bakedBrightness;
        coolingGraceSeconds = bakedGrace;
        cachedSettings = new MuzzleHeatSettings(
                bakedEnabled,
                bakedBrightness,
                bakedGrace,
                bakedClasses,
                parsedOverrides
        );
        if (!bakedEnabled || bakedBrightness <= 0) {
            Minecraft.getInstance().execute(MuzzleHeatRuntime::clearHeatState);
        }
    }

    /**
     * Pushes in-memory changes (e.g. from Cloth Config screen) back to the ForgeConfigSpec
     * and rebuilds the immutable snapshot.
     */
    public static void saveToSpec(
            boolean newEnabled,
            double newBrightness,
            double newCoolingGraceSeconds,
            Map<RecoilWeaponKind, MuzzleHeatProfile> newClassProfiles,
            List<String> newGunOverrides
    ) {
        if (!SPEC.isLoaded()) {
            return;
        }
        ENABLED_CONFIG.set(newEnabled);
        BRIGHTNESS_CONFIG.set(MuzzleHeatSettings.clampFinite(
                newBrightness,
                MuzzleHeatSettings.MIN_BRIGHTNESS,
                MuzzleHeatSettings.MAX_BRIGHTNESS,
                MuzzleHeatSettings.DEFAULT_BRIGHTNESS
        ));
        COOLING_GRACE_SECONDS_CONFIG.set(MuzzleHeatSettings.clampFinite(
                newCoolingGraceSeconds,
                MuzzleHeatSettings.MIN_COOLING_GRACE_SECONDS,
                MuzzleHeatSettings.MAX_COOLING_GRACE_SECONDS,
                MuzzleHeatSettings.DEFAULT_COOLING_GRACE_SECONDS
        ));
        if (newClassProfiles != null) {
            for (Map.Entry<RecoilWeaponKind, ClassProfileConfig> entry : CLASS_PROFILES_CONFIG.entrySet()) {
                MuzzleHeatProfile profile = newClassProfiles.get(entry.getKey());
                if (profile != null) {
                    entry.getValue().redStartShots.set(profile.redStartShots());
                    entry.getValue().peakShots.set(profile.peakShots());
                    entry.getValue().coolDownSeconds.set(profile.coolDownSeconds());
                }
            }
        }
        if (newGunOverrides != null) {
            GUN_OVERRIDES_CONFIG.set(new ArrayList<>(newGunOverrides));
        }
        SPEC.save();
        bake();
    }
}
