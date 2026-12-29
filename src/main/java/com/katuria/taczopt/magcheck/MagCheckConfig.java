package com.katuria.taczopt.magcheck;

import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.fml.event.config.ModConfigEvent;

/**
 * Client configuration spec and baked runtime fields for the Experimental Tactical Magazine Check
 * system.
 * <p>
 * Registered in {@code KteoClientInit} as {@code ModConfig.Type.CLIENT}
 * ({@code katuria_tacz_opt/mag_check.toml}). Contains zero Minecraft client imports so it stays
 * safe to load in tests and common contexts.
 */
public final class MagCheckConfig {
    public enum ReadoutMode {
        QUALITATIVE,
        EXACT,
        BOTH
    }

    private static final ForgeConfigSpec.Builder BUILDER = new ForgeConfigSpec.Builder();

    public static final ForgeConfigSpec.BooleanValue ENABLED_CONFIG;
    public static final ForgeConfigSpec.IntValue HOLD_THRESHOLD_MS_CONFIG;
    public static final ForgeConfigSpec.DoubleValue ANIMATION_SPEED_CONFIG;
    public static final ForgeConfigSpec.BooleanValue ENABLE_AUDIO_CUES_CONFIG;
    public static final ForgeConfigSpec.BooleanValue ENABLE_THIRD_PERSON_SYNC_CONFIG;
    public static final ForgeConfigSpec.BooleanValue INTERRUPT_CHECK_ON_SHOOT_CONFIG;
    public static final ForgeConfigSpec.BooleanValue INTERRUPT_RELOAD_ON_SHOOT_CONFIG;
    public static final ForgeConfigSpec.BooleanValue SHOW_HUD_CONFIG;
    public static final ForgeConfigSpec.EnumValue<ReadoutMode> READOUT_MODE_CONFIG;
    public static final ForgeConfigSpec.BooleanValue HUD_FOLLOW_MAG_CONFIG;
    public static final ForgeConfigSpec.DoubleValue HUD_OPACITY_CONFIG;
    public static final ForgeConfigSpec.DoubleValue HUD_SCALE_CONFIG;
    public static final ForgeConfigSpec.IntValue HUD_OFFSET_X_CONFIG;
    public static final ForgeConfigSpec.IntValue HUD_OFFSET_Y_CONFIG;

    public static final ForgeConfigSpec SPEC;

    static {
        BUILDER.push("tactical_mag_check");

        ENABLED_CONFIG = BUILDER
                .comment("[Experimental] Enable Tap-R reload / Hold-R Tactical Magazine Check with reload-spliced inspect animation. When disabled, stock TaCZ instant-press reload is used.")
                .define("enabled", true);
        HOLD_THRESHOLD_MS_CONFIG = BUILDER
                .comment("Hold duration in milliseconds on the Reload key (R) to trigger a Magazine Check instead of a normal reload.")
                .defineInRange("holdThresholdMs", 260, 140, 600);
        ANIMATION_SPEED_CONFIG = BUILDER
                .comment("Playback speed multiplier for the Magazine Check animation (1.0 = default tactile pacing).")
                .defineInRange("animationSpeed", 1.0, 0.6, 1.6);
        ENABLE_AUDIO_CUES_CONFIG = BUILDER
                .comment("Play authentic magazine-out and magazine-in audio cues during the Magazine Check.")
                .define("enableAudioCues", true);
        ENABLE_THIRD_PERSON_SYNC_CONFIG = BUILDER
                .comment("Broadcast Magazine Check animations to nearby players for third-person (tacz_first_to_third) replay.")
                .define("enableThirdPersonSync", true);
        INTERRUPT_CHECK_ON_SHOOT_CONFIG = BUILDER
                .comment("When true, pressing Shoot during a Magazine Check smoothly aborts the check and fires immediately. When false, firing is blocked until the Magazine Check finishes or is otherwise interrupted.")
                .define("interruptCheckOnShoot", true);
        INTERRUPT_RELOAD_ON_SHOOT_CONFIG = BUILDER
                .comment("When true, pressing Shoot during an active reload cancels the reload and fires immediately whenever at least one round is still in the magazine or chamber (zero ammo loss or duplication). When false, stock TaCZ reload behavior is used.")
                .define("interruptReloadOnShoot", false);

        SHOW_HUD_CONFIG = BUILDER
                .comment("Show the floating holographic magazine-status HUD during a Magazine Check.")
                .define("showHud", true);
        READOUT_MODE_CONFIG = BUILDER
                .comment("Magazine ammo readout style: QUALITATIVE (Tarkov-style tiers), EXACT (numeric + chamber), or BOTH.")
                .defineEnum("readoutMode", ReadoutMode.BOTH);
        HUD_FOLLOW_MAG_CONFIG = BUILDER
                .comment("Track the live projected 2D position of the extracted magazine bone with spring damping.")
                .define("hudFollowMag", true);
        HUD_OPACITY_CONFIG = BUILDER
                .comment("Maximum opacity of the floating Magazine Check HUD.")
                .defineInRange("hudOpacity", 0.92, 0.20, 1.0);
        HUD_SCALE_CONFIG = BUILDER
                .comment("Scale multiplier of the floating Magazine Check HUD.")
                .defineInRange("hudScale", 1.0, 0.6, 1.6);
        HUD_OFFSET_X_CONFIG = BUILDER
                .comment("Fine horizontal pixel offset added to the floating Magazine Check HUD anchor.")
                .defineInRange("hudOffsetX", 0, -300, 300);
        HUD_OFFSET_Y_CONFIG = BUILDER
                .comment("Fine vertical pixel offset added to the floating Magazine Check HUD anchor.")
                .defineInRange("hudOffsetY", 0, -200, 200);

        BUILDER.pop();
        SPEC = BUILDER.build();
    }

    // Baked runtime fields for zero-overhead per-frame reads
    public static volatile boolean enabled = true;
    public static volatile int holdThresholdMs = 260;
    public static volatile double animationSpeed = 1.0;
    public static volatile boolean enableAudioCues = true;
    public static volatile boolean enableThirdPersonSync = true;
    public static volatile boolean interruptCheckOnShoot = true;
    public static volatile boolean interruptReloadOnShoot = false;
    public static volatile boolean showHud = true;
    public static volatile ReadoutMode readoutMode = ReadoutMode.BOTH;
    public static volatile boolean hudFollowMag = true;
    public static volatile double hudOpacity = 0.92;
    public static volatile double hudScale = 1.0;
    public static volatile int hudOffsetX = 0;
    public static volatile int hudOffsetY = 0;

    private MagCheckConfig() {
    }

    public static void onConfigLoadOrReload(ModConfigEvent event) {
        if (event != null && event.getConfig().getSpec() == SPEC) {
            bake();
        }
    }

    public static void bake() {
        if (!SPEC.isLoaded()) {
            return;
        }
        enabled = ENABLED_CONFIG.get();
        holdThresholdMs = clampInt(HOLD_THRESHOLD_MS_CONFIG.get(), 140, 600);
        animationSpeed = clampDouble(ANIMATION_SPEED_CONFIG.get(), 0.6, 1.6);
        enableAudioCues = ENABLE_AUDIO_CUES_CONFIG.get();
        enableThirdPersonSync = ENABLE_THIRD_PERSON_SYNC_CONFIG.get();
        interruptCheckOnShoot = INTERRUPT_CHECK_ON_SHOOT_CONFIG.get();
        interruptReloadOnShoot = INTERRUPT_RELOAD_ON_SHOOT_CONFIG.get();
        showHud = SHOW_HUD_CONFIG.get();
        ReadoutMode mode = READOUT_MODE_CONFIG.get();
        readoutMode = mode != null ? mode : ReadoutMode.BOTH;
        hudFollowMag = HUD_FOLLOW_MAG_CONFIG.get();
        hudOpacity = clampDouble(HUD_OPACITY_CONFIG.get(), 0.20, 1.0);
        hudScale = clampDouble(HUD_SCALE_CONFIG.get(), 0.6, 1.6);
        hudOffsetX = clampInt(HUD_OFFSET_X_CONFIG.get(), -300, 300);
        hudOffsetY = clampInt(HUD_OFFSET_Y_CONFIG.get(), -200, 200);
    }

    public static void saveToSpecAndBake() {
        if (!SPEC.isLoaded()) {
            return;
        }
        ENABLED_CONFIG.set(enabled);
        HOLD_THRESHOLD_MS_CONFIG.set(clampInt(holdThresholdMs, 140, 600));
        ANIMATION_SPEED_CONFIG.set(clampDouble(animationSpeed, 0.6, 1.6));
        ENABLE_AUDIO_CUES_CONFIG.set(enableAudioCues);
        ENABLE_THIRD_PERSON_SYNC_CONFIG.set(enableThirdPersonSync);
        INTERRUPT_CHECK_ON_SHOOT_CONFIG.set(interruptCheckOnShoot);
        INTERRUPT_RELOAD_ON_SHOOT_CONFIG.set(interruptReloadOnShoot);
        SHOW_HUD_CONFIG.set(showHud);
        READOUT_MODE_CONFIG.set(readoutMode != null ? readoutMode : ReadoutMode.BOTH);
        HUD_FOLLOW_MAG_CONFIG.set(hudFollowMag);
        HUD_OPACITY_CONFIG.set(clampDouble(hudOpacity, 0.20, 1.0));
        HUD_SCALE_CONFIG.set(clampDouble(hudScale, 0.6, 1.6));
        HUD_OFFSET_X_CONFIG.set(clampInt(hudOffsetX, -300, 300));
        HUD_OFFSET_Y_CONFIG.set(clampInt(hudOffsetY, -200, 200));
        try {
            SPEC.save();
        } catch (IllegalStateException ignored) {
        }
        bake();
    }

    private static int clampInt(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private static double clampDouble(double value, double min, double max) {
        if (!Double.isFinite(value)) {
            return min;
        }
        return Math.max(min, Math.min(max, value));
    }
}
