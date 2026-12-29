package com.katuria.taczopt.animation.brake;

import com.katuria.taczopt.KaturiaTaczOptMod;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.config.ModConfigEvent;

/**
 * Client configuration spec &amp; baked runtime fields for Tactical Running Brake (跑步急停).
 * <p>
 * Registered in {@code KteoClientInit} as {@code ModConfig.Type.CLIENT}
 * ({@code katuria_tacz_opt/run_brake.toml}).
 */
@Mod.EventBusSubscriber(modid = KaturiaTaczOptMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class RunBrakeConfig {
    private static final ForgeConfigSpec.Builder BUILDER = new ForgeConfigSpec.Builder();

    public static final ForgeConfigSpec.BooleanValue ENABLED_CONFIG;
    public static final ForgeConfigSpec.BooleanValue ONLY_WHEN_HOLDING_GUN_CONFIG;
    public static final ForgeConfigSpec.BooleanValue VANILLA_SPRINT_CONFIG;
    public static final ForgeConfigSpec.BooleanValue PARCOOL_FAST_RUN_CONFIG;
    public static final ForgeConfigSpec.BooleanValue ENABLE_ROOT_LEAN_CONFIG;
    public static final ForgeConfigSpec.BooleanValue ENABLE_IN_FIRST_PERSON_BODY_CONFIG;

    public static final ForgeConfigSpec.DoubleValue BRAKE_DURATION_SECONDS_CONFIG;
    public static final ForgeConfigSpec.DoubleValue MIN_SPRINT_SECONDS_FOR_BRAKE_CONFIG;
    public static final ForgeConfigSpec.DoubleValue BRAKE_INTENSITY_CONFIG;
    public static final ForgeConfigSpec.DoubleValue ENTRY_BLEND_SECONDS_CONFIG;
    public static final ForgeConfigSpec.DoubleValue EXIT_BLEND_SECONDS_CONFIG;

    public static final ForgeConfigSpec SPEC;

    static {
        BUILDER.push("run_brake");

        ENABLED_CONFIG = BUILDER
                .comment("Enable tactical running brake (急停) leg & weight-transfer deceleration animation when stopping from a sprint.")
                .define("enabled", true);
        ONLY_WHEN_HOLDING_GUN_CONFIG = BUILDER
                .comment("Only trigger running brake animation while holding a TaCZ firearm (default false: global brake for armed & unarmed without overriding unarmed sprinting).")
                .define("onlyWhenHoldingGun", false);
        VANILLA_SPRINT_CONFIG = BUILDER
                .comment("Enable brake after vanilla sprinting. Disable onlyWhenHoldingGun for empty hands and other items.")
                .define("enableVanillaSprint", true);
        PARCOOL_FAST_RUN_CONFIG = BUILDER
                .comment("Enable brake after ParCool FastRun/SuperSprint, independent of the sprint leg animation.")
                .define("enableParCoolFastRun", true);
        ENABLE_ROOT_LEAN_CONFIG = BUILDER
                .comment("Apply subtle 3rd-person forward lean, cornering bank, and deceleration pitch during sprint/brake (automatically yields to ParCool & never detaches 3P guns).")
                .define("enableRootLean", true);
        ENABLE_IN_FIRST_PERSON_BODY_CONFIG = BUILDER
                .comment("Apply running brake leg animation in first-person body mods (FirstBody / FirstPersonModel).")
                .define("enableInFirstPersonBody", true);

        BRAKE_DURATION_SECONDS_CONFIG = BUILDER
                .comment("Total duration in seconds of the one-shot sprint brake settle animation.")
                .defineInRange("brakeDurationSeconds", 0.62, 0.35, 1.10);
        MIN_SPRINT_SECONDS_FOR_BRAKE_CONFIG = BUILDER
                .comment("Minimum sustained sprint time in seconds before stopping triggers a brake animation.")
                .defineInRange("minSprintSecondsForBrake", 0.18, 0.05, 0.80);
        BRAKE_INTENSITY_CONFIG = BUILDER
                .comment("Overall intensity multiplier for brake leg brace and deceleration root lean.")
                .defineInRange("brakeIntensity", 1.00, 0.40, 1.40);
        ENTRY_BLEND_SECONDS_CONFIG = BUILDER
                .comment("Smooth entry blend duration in seconds from sprint stride into brake brace.")
                .defineInRange("entryBlendSeconds", 0.08, 0.03, 0.25);
        EXIT_BLEND_SECONDS_CONFIG = BUILDER
                .comment("Smooth exit blend duration in seconds when returning root lean to neutral.")
                .defineInRange("exitBlendSeconds", 0.14, 0.05, 0.35);

        BUILDER.pop();
        SPEC = BUILDER.build();
    }

    // Baked primitive fields for zero-overhead per-frame access
    public static boolean enabled = true;
    public static boolean onlyWhenHoldingGun = false;
    public static boolean enableVanillaSprint = true;
    public static boolean enableParCoolFastRun = true;
    public static boolean enableRootLean = true;
    public static boolean enableInFirstPersonBody = true;

    public static double brakeDurationSeconds = 0.62;
    public static double minSprintSecondsForBrake = 0.18;
    public static double brakeIntensity = 1.00;
    public static double entryBlendSeconds = 0.08;
    public static double exitBlendSeconds = 0.14;

    private RunBrakeConfig() {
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
        onlyWhenHoldingGun = ONLY_WHEN_HOLDING_GUN_CONFIG.get();
        enableVanillaSprint = VANILLA_SPRINT_CONFIG.get();
        enableParCoolFastRun = PARCOOL_FAST_RUN_CONFIG.get();
        enableRootLean = ENABLE_ROOT_LEAN_CONFIG.get();
        enableInFirstPersonBody = ENABLE_IN_FIRST_PERSON_BODY_CONFIG.get();

        brakeDurationSeconds = clamp(BRAKE_DURATION_SECONDS_CONFIG.get(), 0.35, 1.10);
        minSprintSecondsForBrake = clamp(MIN_SPRINT_SECONDS_FOR_BRAKE_CONFIG.get(), 0.05, 0.80);
        brakeIntensity = clamp(BRAKE_INTENSITY_CONFIG.get(), 0.40, 1.40);
        entryBlendSeconds = clamp(ENTRY_BLEND_SECONDS_CONFIG.get(), 0.03, 0.25);
        exitBlendSeconds = clamp(EXIT_BLEND_SECONDS_CONFIG.get(), 0.05, 0.35);
    }

    public static void saveToSpecAndBake() {
        if (!SPEC.isLoaded()) {
            return;
        }
        ENABLED_CONFIG.set(enabled);
        ONLY_WHEN_HOLDING_GUN_CONFIG.set(onlyWhenHoldingGun);
        VANILLA_SPRINT_CONFIG.set(enableVanillaSprint);
        PARCOOL_FAST_RUN_CONFIG.set(enableParCoolFastRun);
        ENABLE_ROOT_LEAN_CONFIG.set(enableRootLean);
        ENABLE_IN_FIRST_PERSON_BODY_CONFIG.set(enableInFirstPersonBody);

        BRAKE_DURATION_SECONDS_CONFIG.set(clamp(brakeDurationSeconds, 0.35, 1.10));
        MIN_SPRINT_SECONDS_FOR_BRAKE_CONFIG.set(clamp(minSprintSecondsForBrake, 0.05, 0.80));
        BRAKE_INTENSITY_CONFIG.set(clamp(brakeIntensity, 0.40, 1.40));
        ENTRY_BLEND_SECONDS_CONFIG.set(clamp(entryBlendSeconds, 0.03, 0.25));
        EXIT_BLEND_SECONDS_CONFIG.set(clamp(exitBlendSeconds, 0.05, 0.35));

        try {
            SPEC.save();
        } catch (IllegalStateException ignored) {
        }
        bake();
    }

    public static void syncInto(RunBrakeKinematics.Tuning target) {
        target.enabled = enabled;
        target.onlyWhenHoldingGun = onlyWhenHoldingGun;
        target.enableVanillaSprint = enableVanillaSprint;
        target.enableParCoolFastRun = enableParCoolFastRun;
        target.enableRootLean = enableRootLean;
        target.brakeDurationSeconds = brakeDurationSeconds;
        target.minSprintSecondsForBrake = minSprintSecondsForBrake;
        target.brakeIntensity = brakeIntensity;
        target.entryBlendSeconds = entryBlendSeconds;
        target.exitBlendSeconds = exitBlendSeconds;
    }

    public static RunBrakeKinematics.Tuning createTuningSnapshot() {
        var tuning = RunBrakeKinematics.Tuning.defaults();
        syncInto(tuning);
        return tuning;
    }

    private static double clamp(double v, double min, double max) {
        if (!Double.isFinite(v)) {
            return min;
        }
        return Math.max(min, Math.min(max, v));
    }
}
