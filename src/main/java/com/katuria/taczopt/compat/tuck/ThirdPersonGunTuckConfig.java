package com.katuria.taczopt.compat.tuck;

import com.katuria.taczopt.KaturiaTaczOptMod;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.config.ModConfigEvent;

/**
 * Client configuration spec and baked fields for mapping TaCZ Additions' wall-proximity
 * Gun Tuck into third person via {@code tacz_first_to_third}.
 */
@Mod.EventBusSubscriber(modid = KaturiaTaczOptMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class ThirdPersonGunTuckConfig {
    private static final ForgeConfigSpec.Builder BUILDER = new ForgeConfigSpec.Builder();

    public static final ForgeConfigSpec.BooleanValue ENABLED_CONFIG;
    public static final ForgeConfigSpec.BooleanValue INCLUDE_REMOTE_PLAYERS_CONFIG;
    public static final ForgeConfigSpec.DoubleValue ANGLE_SCALE_CONFIG;
    public static final ForgeConfigSpec.DoubleValue TRANSLATE_SCALE_CONFIG;
    public static final ForgeConfigSpec.DoubleValue PIVOT_Z_CONFIG;

    public static final ForgeConfigSpec SPEC;

    static {
        BUILDER.push("third_person_gun_tuck");

        ENABLED_CONFIG = BUILDER
                .comment("Map TaCZ Additions wall-proximity gun tuck into third person when tacz_first_to_third is installed.")
                .define("enabled", true);
        INCLUDE_REMOTE_PLAYERS_CONFIG = BUILDER
                .comment("Also compute and display third-person wall gun tuck for nearby remote players in multiplayer.")
                .define("includeRemotePlayers", true);
        ANGLE_SCALE_CONFIG = BUILDER
                .comment("Multiplier applied to TaCZ Additions' tuckMaxAngle in third-person view.")
                .defineInRange("angleScale", 0.90, 0.10, 1.50);
        TRANSLATE_SCALE_CONFIG = BUILDER
                .comment("Multiplier applied to TaCZ Additions' tuckMaxTranslate Z-pullback in third-person view (GunClear still prevents chest clipping).")
                .defineInRange("translateScale", 0.26, 0.00, 1.00);
        PIVOT_Z_CONFIG = BUILDER
                .comment("Local barrel-axis pivot offset used when pitching the firearm upward/downward during third-person tuck.")
                .defineInRange("pivotZ", 0.38, 0.00, 0.80);

        BUILDER.pop();
        SPEC = BUILDER.build();
    }

    public static boolean enabled = true;
    public static boolean includeRemotePlayers = true;
    public static double angleScale = 0.90;
    public static double translateScale = 0.26;
    public static double pivotZ = 0.38;

    private ThirdPersonGunTuckConfig() {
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
        includeRemotePlayers = INCLUDE_REMOTE_PLAYERS_CONFIG.get();
        angleScale = ANGLE_SCALE_CONFIG.get();
        translateScale = TRANSLATE_SCALE_CONFIG.get();
        pivotZ = PIVOT_Z_CONFIG.get();
    }

    public static void saveToSpecAndBake() {
        if (!SPEC.isLoaded()) {
            return;
        }
        ENABLED_CONFIG.set(enabled);
        INCLUDE_REMOTE_PLAYERS_CONFIG.set(includeRemotePlayers);
        ANGLE_SCALE_CONFIG.set(clamp(angleScale, 0.10, 1.50));
        TRANSLATE_SCALE_CONFIG.set(clamp(translateScale, 0.00, 1.00));
        PIVOT_Z_CONFIG.set(clamp(pivotZ, 0.00, 0.80));
        try {
            SPEC.save();
        } catch (IllegalStateException ignored) {
        }
        bake();
    }

    private static double clamp(double value, double min, double max) {
        if (!Double.isFinite(value)) {
            return min;
        }
        return Math.max(min, Math.min(max, value));
    }
}
