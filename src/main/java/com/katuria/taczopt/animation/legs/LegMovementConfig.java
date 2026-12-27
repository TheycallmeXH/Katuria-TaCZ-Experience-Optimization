package com.katuria.taczopt.animation.legs;

import com.katuria.taczopt.KaturiaTaczOptMod;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.config.ModConfigEvent;

/**
 * Client configuration spec &amp; baked runtime fields for 8-Way Tactical Leg Movement.
 * <p>
 * Registered in {@code KteoClientInit} as {@code ModConfig.Type.CLIENT}
 * ({@code katuria_tacz_opt/leg_movement.toml}) and edited in {@code UnifiedConfigScreenFactory}.
 */
@Mod.EventBusSubscriber(modid = KaturiaTaczOptMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class LegMovementConfig {
    private static final ForgeConfigSpec.Builder BUILDER = new ForgeConfigSpec.Builder();

    public static final ForgeConfigSpec.BooleanValue ENABLED_CONFIG;
    public static final ForgeConfigSpec.BooleanValue ONLY_WHEN_HOLDING_GUN_CONFIG;
    public static final ForgeConfigSpec.BooleanValue ENABLE_GUN_IDLE_STANCE_CONFIG;
    public static final ForgeConfigSpec.BooleanValue ENABLE_WHILE_CROUCHING_CONFIG;
    public static final ForgeConfigSpec.BooleanValue ENABLE_WHILE_SPRINTING_CONFIG;
    public static final ForgeConfigSpec.BooleanValue YIELD_TO_PARCOOL_FAST_RUN_CONFIG;
    public static final ForgeConfigSpec.BooleanValue ENABLE_IN_FIRST_PERSON_BODY_CONFIG;
    public static final ForgeConfigSpec.BooleanValue CONTINUOUS_DIAGONAL_BLENDING_CONFIG;
    public static final ForgeConfigSpec.BooleanValue ENABLE_IN_PLACE_TURN_STEP_CONFIG;

    public static final ForgeConfigSpec.DoubleValue TRANSITION_BLEND_SECONDS_CONFIG;
    public static final ForgeConfigSpec.DoubleValue STRIDE_AMPLITUDE_CONFIG;
    public static final ForgeConfigSpec.DoubleValue CYCLE_SPEED_MULTIPLIER_CONFIG;
    public static final ForgeConfigSpec.DoubleValue CROUCH_STRIDE_SCALE_CONFIG;
    public static final ForgeConfigSpec.DoubleValue SPRINT_STRIDE_SCALE_CONFIG;
    public static final ForgeConfigSpec.DoubleValue TURN_STEP_THRESHOLD_DEG_CONFIG;

    public static final ForgeConfigSpec SPEC;

    static {
        BUILDER.push("leg_movement");

        ENABLED_CONFIG = BUILDER
                .comment("Enable 8-way directional leg movement animation (forward/back/strafe/diagonals).")
                .define("enabled", true);
        ONLY_WHEN_HOLDING_GUN_CONFIG = BUILDER
                .comment("Only activate 8-way leg movement while holding a TaCZ firearm.")
                .define("onlyWhenHoldingGun", true);
        ENABLE_GUN_IDLE_STANCE_CONFIG = BUILDER
                .comment("Apply tactical combat foot stance while standing still with a firearm.")
                .define("enableGunIdleStance", true);
        ENABLE_WHILE_CROUCHING_CONFIG = BUILDER
                .comment("Apply crouch-adapted 8-way leg movement while sneaking (keeps hip pivot aligned).")
                .define("enableWhileCrouching", true);
        ENABLE_WHILE_SPRINTING_CONFIG = BUILDER
                .comment("Apply optimized tactical 8-way sprint leg animation while sprinting.")
                .define("enableWhileSprinting", true);
        YIELD_TO_PARCOOL_FAST_RUN_CONFIG = BUILDER
                .comment("When true, yields sprint legs to ParCool FastRun/SuperSprint instead of playing KTEO's tactical sprint legs.")
                .define("yieldToParCoolFastRun", false);
        ENABLE_IN_FIRST_PERSON_BODY_CONFIG = BUILDER
                .comment("Apply 8-way leg movement when rendering first-person body mods (FirstBody / FirstPersonModel).")
                .define("enableInFirstPersonBody", true);
        CONTINUOUS_DIAGONAL_BLENDING_CONFIG = BUILDER
                .comment("Smoothly blend adjacent 45-degree leg sectors for arbitrary movement angles.")
                .define("continuousDiagonalBlending", true);
        ENABLE_IN_PLACE_TURN_STEP_CONFIG = BUILDER
                .comment("Play compact alternating pivot footsteps when turning in place while standing or crouching.")
                .define("enableInPlaceTurnStep", true);

        TRANSITION_BLEND_SECONDS_CONFIG = BUILDER
                .comment("Frame-rate-independent exponential smoothing time constant in seconds for direction & stance transitions.")
                .defineInRange("transitionBlendSeconds", 0.12, 0.02, 0.50);
        STRIDE_AMPLITUDE_CONFIG = BUILDER
                .comment("Overall leg stride offset and rotation intensity multiplier.")
                .defineInRange("strideAmplitude", 1.00, 0.25, 1.50);
        CYCLE_SPEED_MULTIPLIER_CONFIG = BUILDER
                .comment("Overall leg walk/sprint cycle cadence speed multiplier.")
                .defineInRange("cycleSpeedMultiplier", 1.00, 0.50, 2.00);
        CROUCH_STRIDE_SCALE_CONFIG = BUILDER
                .comment("Stride amplitude multiplier when crouching (tactical crouched gait).")
                .defineInRange("crouchStrideScale", 0.88, 0.40, 1.20);
        SPRINT_STRIDE_SCALE_CONFIG = BUILDER
                .comment("Stride amplitude multiplier for the dedicated tactical sprint gait.")
                .defineInRange("sprintStrideScale", 1.00, 0.70, 1.35);
        TURN_STEP_THRESHOLD_DEG_CONFIG = BUILDER
                .comment("Body yaw angle in degrees required to trigger an in-place turn footstep.")
                .defineInRange("turnStepThresholdDeg", 30.0, 15.0, 60.0);

        BUILDER.pop();
        SPEC = BUILDER.build();
    }

    // Baked primitive fields for zero-overhead per-frame access
    public static boolean enabled = true;
    public static boolean onlyWhenHoldingGun = true;
    public static boolean enableGunIdleStance = true;
    public static boolean enableWhileCrouching = true;
    public static boolean enableWhileSprinting = true;
    public static boolean yieldToParCoolFastRun = false;
    public static boolean enableInFirstPersonBody = true;
    public static boolean continuousDiagonalBlending = true;
    public static boolean enableInPlaceTurnStep = true;

    public static double transitionBlendSeconds = 0.12;
    public static double strideAmplitude = 1.00;
    public static double cycleSpeedMultiplier = 1.00;
    public static double crouchStrideScale = 0.88;
    public static double sprintStrideScale = 1.00;
    public static double turnStepThresholdDeg = 30.0;

    private LegMovementConfig() {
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
        enableGunIdleStance = ENABLE_GUN_IDLE_STANCE_CONFIG.get();
        enableWhileCrouching = ENABLE_WHILE_CROUCHING_CONFIG.get();
        enableWhileSprinting = ENABLE_WHILE_SPRINTING_CONFIG.get();
        yieldToParCoolFastRun = YIELD_TO_PARCOOL_FAST_RUN_CONFIG.get();
        enableInFirstPersonBody = ENABLE_IN_FIRST_PERSON_BODY_CONFIG.get();
        continuousDiagonalBlending = CONTINUOUS_DIAGONAL_BLENDING_CONFIG.get();
        enableInPlaceTurnStep = ENABLE_IN_PLACE_TURN_STEP_CONFIG.get();

        transitionBlendSeconds = clamp(TRANSITION_BLEND_SECONDS_CONFIG.get(), 0.02, 0.50);
        strideAmplitude = clamp(STRIDE_AMPLITUDE_CONFIG.get(), 0.25, 1.50);
        cycleSpeedMultiplier = clamp(CYCLE_SPEED_MULTIPLIER_CONFIG.get(), 0.50, 2.00);
        crouchStrideScale = clamp(CROUCH_STRIDE_SCALE_CONFIG.get(), 0.40, 1.20);
        sprintStrideScale = clamp(SPRINT_STRIDE_SCALE_CONFIG.get(), 0.70, 1.35);
        turnStepThresholdDeg = clamp(TURN_STEP_THRESHOLD_DEG_CONFIG.get(), 15.0, 60.0);
    }

    public static void saveToSpecAndBake() {
        if (!SPEC.isLoaded()) {
            return;
        }
        ENABLED_CONFIG.set(enabled);
        ONLY_WHEN_HOLDING_GUN_CONFIG.set(onlyWhenHoldingGun);
        ENABLE_GUN_IDLE_STANCE_CONFIG.set(enableGunIdleStance);
        ENABLE_WHILE_CROUCHING_CONFIG.set(enableWhileCrouching);
        ENABLE_WHILE_SPRINTING_CONFIG.set(enableWhileSprinting);
        YIELD_TO_PARCOOL_FAST_RUN_CONFIG.set(yieldToParCoolFastRun);
        ENABLE_IN_FIRST_PERSON_BODY_CONFIG.set(enableInFirstPersonBody);
        CONTINUOUS_DIAGONAL_BLENDING_CONFIG.set(continuousDiagonalBlending);
        ENABLE_IN_PLACE_TURN_STEP_CONFIG.set(enableInPlaceTurnStep);

        TRANSITION_BLEND_SECONDS_CONFIG.set(clamp(transitionBlendSeconds, 0.02, 0.50));
        STRIDE_AMPLITUDE_CONFIG.set(clamp(strideAmplitude, 0.25, 1.50));
        CYCLE_SPEED_MULTIPLIER_CONFIG.set(clamp(cycleSpeedMultiplier, 0.50, 2.00));
        CROUCH_STRIDE_SCALE_CONFIG.set(clamp(crouchStrideScale, 0.40, 1.20));
        SPRINT_STRIDE_SCALE_CONFIG.set(clamp(sprintStrideScale, 0.70, 1.35));
        TURN_STEP_THRESHOLD_DEG_CONFIG.set(clamp(turnStepThresholdDeg, 15.0, 60.0));

        try {
            SPEC.save();
        } catch (IllegalStateException ignored) {
        }
        bake();
    }

    public static void syncInto(LegMovementKinematics.Tuning target) {
        target.enabled = enabled;
        target.onlyWhenHoldingGun = onlyWhenHoldingGun;
        target.enableGunIdleStance = enableGunIdleStance;
        target.enableWhileCrouching = enableWhileCrouching;
        target.enableWhileSprinting = enableWhileSprinting;
        target.yieldToParCoolFastRun = yieldToParCoolFastRun;
        target.continuousDiagonalBlending = continuousDiagonalBlending;
        target.transitionBlendSeconds = transitionBlendSeconds;
        target.strideAmplitude = strideAmplitude;
        target.cycleSpeedMultiplier = cycleSpeedMultiplier;
        target.crouchStrideScale = crouchStrideScale;
        target.sprintStrideScale = sprintStrideScale;
        target.enableInPlaceTurnStep = enableInPlaceTurnStep;
        target.turnStepThresholdDeg = turnStepThresholdDeg;
    }

    public static LegMovementKinematics.Tuning createTuningSnapshot() {
        return new LegMovementKinematics.Tuning(
                enabled,
                onlyWhenHoldingGun,
                enableGunIdleStance,
                enableWhileCrouching,
                enableWhileSprinting,
                yieldToParCoolFastRun,
                continuousDiagonalBlending,
                transitionBlendSeconds,
                strideAmplitude,
                cycleSpeedMultiplier,
                crouchStrideScale,
                sprintStrideScale,
                enableInPlaceTurnStep,
                turnStepThresholdDeg
        );
    }

    private static double clamp(double v, double min, double max) {
        if (!Double.isFinite(v)) {
            return min;
        }
        return Math.max(min, Math.min(max, v));
    }
}
