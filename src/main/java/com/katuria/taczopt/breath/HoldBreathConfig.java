package com.katuria.taczopt.breath;

import com.katuria.taczopt.KaturiaTaczOptMod;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.config.ModConfigEvent;

/**
 * Client configuration spec and baked runtime fields for the FPS Hold Breath system.
 * <p>
 * Registered in {@code KteoClientInit} as {@code ModConfig.Type.CLIENT}
 * ({@code katuria_tacz_opt/hold_breath.toml}).
 */
@Mod.EventBusSubscriber(modid = KaturiaTaczOptMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class HoldBreathConfig {
    public enum InputMode {
        HOLD,
        TOGGLE
    }

    public enum HudPosition {
        RIGHT_EDGE,
        LEFT_EDGE,
        BELOW_CROSSHAIR,
        BOTTOM_CENTER
    }

    private static final ForgeConfigSpec.Builder BUILDER = new ForgeConfigSpec.Builder();

    public static final ForgeConfigSpec.BooleanValue ENABLED_CONFIG;
    public static final ForgeConfigSpec.EnumValue<InputMode> INPUT_MODE_CONFIG;
    public static final ForgeConfigSpec.BooleanValue REQUIRE_ADS_CONFIG;
    public static final ForgeConfigSpec.DoubleValue BASE_DURATION_SECONDS_CONFIG;
    public static final ForgeConfigSpec.DoubleValue CROUCH_DURATION_MULTIPLIER_CONFIG;
    public static final ForgeConfigSpec.DoubleValue PRONE_DURATION_MULTIPLIER_CONFIG;
    public static final ForgeConfigSpec.DoubleValue WEIGHT_IMPACT_CONFIG;
    public static final ForgeConfigSpec.DoubleValue ENGAGE_SECONDS_CONFIG;
    public static final ForgeConfigSpec.DoubleValue RELEASE_SECONDS_CONFIG;
    public static final ForgeConfigSpec.DoubleValue REST_COOLDOWN_SECONDS_CONFIG;
    public static final ForgeConfigSpec.DoubleValue MIN_REST_COOLDOWN_SECONDS_CONFIG;
    public static final ForgeConfigSpec.DoubleValue RECOVERY_SECONDS_CONFIG;
    public static final ForgeConfigSpec.DoubleValue MIN_RESUME_FRACTION_CONFIG;
    public static final ForgeConfigSpec.BooleanValue CANCEL_ON_DAMAGE_CONFIG;
    public static final ForgeConfigSpec.DoubleValue EXHALE_GASP_STRENGTH_CONFIG;
    public static final ForgeConfigSpec.BooleanValue SUPPRESS_HANDYCAM_CROSSHAIR_SWAY_CONFIG;
    public static final ForgeConfigSpec.BooleanValue SHOW_HUD_BAR_CONFIG;
    public static final ForgeConfigSpec.EnumValue<HudPosition> HUD_POSITION_CONFIG;
    public static final ForgeConfigSpec.IntValue HUD_BAR_OFFSET_X_CONFIG;
    public static final ForgeConfigSpec.IntValue HUD_BAR_OFFSET_Y_CONFIG;
    public static final ForgeConfigSpec.DoubleValue HUD_BAR_OPACITY_CONFIG;

    public static final ForgeConfigSpec SPEC;

    static {
        BUILDER.push("hold_breath");

        ENABLED_CONFIG = BUILDER
                .comment("Enable the tactical FPS Hold Breath system (default key: Left Alt).")
                .define("enabled", true);
        INPUT_MODE_CONFIG = BUILDER
                .comment("Key activation mode: HOLD (hold key to steady) or TOGGLE (press once to start/stop).")
                .defineEnum("inputMode", InputMode.HOLD);
        REQUIRE_ADS_CONFIG = BUILDER
                .comment("When true, Hold Breath can only be engaged while aiming down sights (ADS) with a TaCZ firearm.")
                .define("requireAds", true);

        BASE_DURATION_SECONDS_CONFIG = BUILDER
                .comment("Base maximum hold-breath duration in seconds while standing with a medium-weight (3.5 kg) rifle.")
                .defineInRange("baseDurationSeconds", 5.0, 1.0, 20.0);
        CROUCH_DURATION_MULTIPLIER_CONFIG = BUILDER
                .comment("Maximum hold-breath duration multiplier while crouching.")
                .defineInRange("crouchDurationMultiplier", 1.35, 1.0, 2.5);
        PRONE_DURATION_MULTIPLIER_CONFIG = BUILDER
                .comment("Maximum hold-breath duration multiplier while prone / crawling.")
                .defineInRange("proneDurationMultiplier", 1.75, 1.0, 3.0);
        WEIGHT_IMPACT_CONFIG = BUILDER
                .comment("How strongly equipped weapon + attachment weight affects max hold-breath duration (0.0 = ignore weight, 1.0 = default).")
                .defineInRange("weightImpact", 1.0, 0.0, 2.0);

        ENGAGE_SECONDS_CONFIG = BUILDER
                .comment("Time in seconds to smoothly suppress HandyCam sway and center the camera when holding breath.")
                .defineInRange("engageSeconds", 0.20, 0.05, 0.60);
        RELEASE_SECONDS_CONFIG = BUILDER
                .comment("Time in seconds to smoothly hand camera sway back after ending Hold Breath.")
                .defineInRange("releaseSeconds", 0.30, 0.05, 0.80);

        REST_COOLDOWN_SECONDS_CONFIG = BUILDER
                .comment("Full rest cooldown in seconds before Hold Breath can be used again after draining breath.")
                .defineInRange("restCooldownSeconds", 3.0, 0.5, 15.0);
        MIN_REST_COOLDOWN_SECONDS_CONFIG = BUILDER
                .comment("Minimum rest cooldown in seconds after voluntarily ending a brief Hold Breath.")
                .defineInRange("minRestCooldownSeconds", 1.2, 0.0, 10.0);
        RECOVERY_SECONDS_CONFIG = BUILDER
                .comment("Seconds required to fully recharge breath reserve from 0% back to 100% while standing.")
                .defineInRange("recoverySeconds", 5.0, 1.0, 20.0);
        MIN_RESUME_FRACTION_CONFIG = BUILDER
                .comment("Minimum breath reserve fraction (0.05 - 1.0) required to re-engage Hold Breath after cooldown finishes.")
                .defineInRange("minResumeFraction", 0.25, 0.05, 1.0);

        CANCEL_ON_DAMAGE_CONFIG = BUILDER
                .comment("Automatically interrupt Hold Breath when taking damage so combat impact feedback plays immediately.")
                .define("cancelOnDamage", true);
        EXHALE_GASP_STRENGTH_CONFIG = BUILDER
                .comment("Bounded vertical breath-recovery sway intensity when holding breath until complete exhaustion (0.0 = off).")
                .defineInRange("exhaleGaspStrength", 0.55, 0.0, 2.0);
        SUPPRESS_HANDYCAM_CROSSHAIR_SWAY_CONFIG = BUILDER
                .comment("Also smoothly center HandyCam's mouse-lead crosshair sway while holding breath.")
                .define("suppressHandyCamCrosshairSway", true);

        SHOW_HUD_BAR_CONFIG = BUILDER
                .comment("Show a minimal breath reserve & rest-cooldown bar while holding breath or recovering.")
                .define("showHudBar", true);
        HUD_POSITION_CONFIG = BUILDER
                .comment("Screen anchor position for the Hold Breath HUD bar: RIGHT_EDGE, LEFT_EDGE, BELOW_CROSSHAIR, or BOTTOM_CENTER.")
                .defineEnum("hudPosition", HudPosition.RIGHT_EDGE);
        HUD_BAR_OFFSET_X_CONFIG = BUILDER
                .comment("Fine horizontal pixel offset added to the selected Hold Breath HUD anchor position.")
                .defineInRange("hudBarOffsetX", 0, -400, 400);
        HUD_BAR_OFFSET_Y_CONFIG = BUILDER
                .comment("Fine vertical pixel offset added to the selected Hold Breath HUD anchor position.")
                .defineInRange("hudBarOffsetY", 0, -300, 300);
        HUD_BAR_OPACITY_CONFIG = BUILDER
                .comment("Maximum opacity of the Hold Breath HUD bar.")
                .defineInRange("hudBarOpacity", 0.85, 0.10, 1.0);

        BUILDER.pop();
        SPEC = BUILDER.build();
    }

    // Baked primitive fields for zero-overhead per-frame access
    public static boolean enabled = true;
    public static InputMode inputMode = InputMode.HOLD;
    public static boolean requireAds = true;
    public static double baseDurationSeconds = 5.0;
    public static double crouchDurationMultiplier = 1.35;
    public static double proneDurationMultiplier = 1.75;
    public static double weightImpact = 1.0;
    public static double engageSeconds = 0.20;
    public static double releaseSeconds = 0.30;
    public static double restCooldownSeconds = 3.0;
    public static double minRestCooldownSeconds = 1.2;
    public static double recoverySeconds = 5.0;
    public static double minResumeFraction = 0.25;
    public static boolean cancelOnDamage = true;
    public static double exhaleGaspStrength = 0.55;
    public static boolean suppressHandyCamCrosshairSway = true;
    public static boolean showHudBar = true;
    public static HudPosition hudPosition = HudPosition.RIGHT_EDGE;
    public static int hudBarOffsetX = 0;
    public static int hudBarOffsetY = 0;
    public static double hudBarOpacity = 0.85;

    private HoldBreathConfig() {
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
        enabled = ENABLED_CONFIG.get();
        inputMode = INPUT_MODE_CONFIG.get();
        requireAds = REQUIRE_ADS_CONFIG.get();
        baseDurationSeconds = BASE_DURATION_SECONDS_CONFIG.get();
        crouchDurationMultiplier = CROUCH_DURATION_MULTIPLIER_CONFIG.get();
        proneDurationMultiplier = PRONE_DURATION_MULTIPLIER_CONFIG.get();
        weightImpact = WEIGHT_IMPACT_CONFIG.get();
        engageSeconds = ENGAGE_SECONDS_CONFIG.get();
        releaseSeconds = RELEASE_SECONDS_CONFIG.get();
        restCooldownSeconds = REST_COOLDOWN_SECONDS_CONFIG.get();
        minRestCooldownSeconds = Math.min(MIN_REST_COOLDOWN_SECONDS_CONFIG.get(), restCooldownSeconds);
        recoverySeconds = RECOVERY_SECONDS_CONFIG.get();
        minResumeFraction = MIN_RESUME_FRACTION_CONFIG.get();
        cancelOnDamage = CANCEL_ON_DAMAGE_CONFIG.get();
        exhaleGaspStrength = EXHALE_GASP_STRENGTH_CONFIG.get();
        suppressHandyCamCrosshairSway = SUPPRESS_HANDYCAM_CROSSHAIR_SWAY_CONFIG.get();
        showHudBar = SHOW_HUD_BAR_CONFIG.get();
        hudPosition = HUD_POSITION_CONFIG.get();
        hudBarOffsetX = HUD_BAR_OFFSET_X_CONFIG.get();
        hudBarOffsetY = HUD_BAR_OFFSET_Y_CONFIG.get();
        hudBarOpacity = HUD_BAR_OPACITY_CONFIG.get();
    }

    public static void saveToSpecAndBake() {
        if (!SPEC.isLoaded()) {
            return;
        }
        minRestCooldownSeconds = Math.min(minRestCooldownSeconds, restCooldownSeconds);
        ENABLED_CONFIG.set(enabled);
        INPUT_MODE_CONFIG.set(inputMode != null ? inputMode : InputMode.HOLD);
        REQUIRE_ADS_CONFIG.set(requireAds);
        BASE_DURATION_SECONDS_CONFIG.set(clamp(baseDurationSeconds, 1.0, 20.0));
        CROUCH_DURATION_MULTIPLIER_CONFIG.set(clamp(crouchDurationMultiplier, 1.0, 2.5));
        PRONE_DURATION_MULTIPLIER_CONFIG.set(clamp(proneDurationMultiplier, 1.0, 3.0));
        WEIGHT_IMPACT_CONFIG.set(clamp(weightImpact, 0.0, 2.0));
        ENGAGE_SECONDS_CONFIG.set(clamp(engageSeconds, 0.05, 0.60));
        RELEASE_SECONDS_CONFIG.set(clamp(releaseSeconds, 0.05, 0.80));
        REST_COOLDOWN_SECONDS_CONFIG.set(clamp(restCooldownSeconds, 0.5, 15.0));
        MIN_REST_COOLDOWN_SECONDS_CONFIG.set(clamp(minRestCooldownSeconds, 0.0, 10.0));
        RECOVERY_SECONDS_CONFIG.set(clamp(recoverySeconds, 1.0, 20.0));
        MIN_RESUME_FRACTION_CONFIG.set(clamp(minResumeFraction, 0.05, 1.0));
        CANCEL_ON_DAMAGE_CONFIG.set(cancelOnDamage);
        EXHALE_GASP_STRENGTH_CONFIG.set(clamp(exhaleGaspStrength, 0.0, 2.0));
        SUPPRESS_HANDYCAM_CROSSHAIR_SWAY_CONFIG.set(suppressHandyCamCrosshairSway);
        SHOW_HUD_BAR_CONFIG.set(showHudBar);
        HUD_POSITION_CONFIG.set(hudPosition != null ? hudPosition : HudPosition.RIGHT_EDGE);
        HUD_BAR_OFFSET_X_CONFIG.set(Math.max(-400, Math.min(400, hudBarOffsetX)));
        HUD_BAR_OFFSET_Y_CONFIG.set(Math.max(-300, Math.min(300, hudBarOffsetY)));
        HUD_BAR_OPACITY_CONFIG.set(clamp(hudBarOpacity, 0.10, 1.0));
        try {
            SPEC.save();
        } catch (IllegalStateException ignored) {
        }
        bake();
    }

    public static HoldBreathModel.Settings snapshotSettings() {
        return new HoldBreathModel.Settings(
                enabled,
                inputMode == InputMode.TOGGLE,
                baseDurationSeconds,
                crouchDurationMultiplier,
                proneDurationMultiplier,
                weightImpact,
                engageSeconds,
                releaseSeconds,
                restCooldownSeconds,
                minRestCooldownSeconds,
                recoverySeconds,
                minResumeFraction,
                cancelOnDamage,
                exhaleGaspStrength
        );
    }

    private static double clamp(double value, double min, double max) {
        if (!Double.isFinite(value)) {
            return min;
        }
        return Math.max(min, Math.min(max, value));
    }
}
