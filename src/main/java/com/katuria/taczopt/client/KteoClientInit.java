package com.katuria.taczopt.client;

import com.katuria.taczopt.KaturiaTaczOptMod;
import com.katuria.taczopt.animation.brake.RunBrakeConfig;
import com.katuria.taczopt.animation.door.DoorAnimationConfig;
import com.katuria.taczopt.animation.door.DoorInteractionClientRuntime;
import com.katuria.taczopt.animation.legs.LegMovementConfig;
import com.katuria.taczopt.animation.legs.LegMovementCompat;
import com.katuria.taczopt.breath.HoldBreathConfig;
import com.katuria.taczopt.breath.HoldBreathRuntime;
import com.katuria.taczopt.calibration.CalibrationConfig;
import com.katuria.taczopt.calibration.client.AttachmentCalibrationClient;
import com.katuria.taczopt.compat.tuck.ThirdPersonGunTuckConfig;
import com.katuria.taczopt.compat.tuck.ThirdPersonGunTuckRuntime;
import com.katuria.taczopt.magcheck.MagCheckConfig;
import com.katuria.taczopt.magcheck.client.MagCheckClientRuntime;
import com.katuria.taczopt.magcheck.client.MagCheckHudOverlay;
import com.katuria.taczopt.muzzle.MuzzleHeatConfig;
import com.katuria.taczopt.muzzle.MuzzleHeatRuntime;
import com.katuria.taczopt.recoil.RecoilCurveConfig;
import com.katuria.taczopt.recoil.RecoilCurveRuntime;
import com.txttext.taczlabs.config.ClientConfig;
import com.ztweaks.client.ZtConfigScreen;
import com.ztweaks.config.ZtConfig;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.ConfigScreenHandler;
import net.minecraftforge.client.event.RegisterClientReloadListenersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import org.mods.gd656peek.Config;
import org.mods.gd656peek.client.PlayerAnimatorBridge;
import org.mods.gd656peek.client.config.ClothConfigBridge;

/**
 * Strictly client-only initialization so dedicated servers never touch Screen or client GUI classes.
 */
public final class KteoClientInit {
    private KteoClientInit() {
    }

    @SuppressWarnings("removal")
    public static void initClient() {
        ModLoadingContext.get().registerConfig(
                ModConfig.Type.CLIENT,
                ClientConfig.init(),
                KaturiaTaczOptMod.MOD_ID + "/hud_indicator.toml"
        );
        ModLoadingContext.get().registerConfig(
                ModConfig.Type.CLIENT,
                ZtConfig.SPEC,
                KaturiaTaczOptMod.MOD_ID + "/refit_ui.toml"
        );
        ModLoadingContext.get().registerConfig(
                ModConfig.Type.CLIENT,
                Config.SPEC,
                KaturiaTaczOptMod.MOD_ID + "/peek_client.toml"
        );
        ModLoadingContext.get().registerConfig(
                ModConfig.Type.CLIENT,
                LegMovementConfig.SPEC,
                KaturiaTaczOptMod.MOD_ID + "/leg_movement.toml"
        );
        ModLoadingContext.get().registerConfig(
                ModConfig.Type.CLIENT,
                RunBrakeConfig.SPEC,
                KaturiaTaczOptMod.MOD_ID + "/run_brake.toml"
        );
        ModLoadingContext.get().registerConfig(
                ModConfig.Type.CLIENT,
                DoorAnimationConfig.CLIENT_SPEC,
                KaturiaTaczOptMod.MOD_ID + "/door_anim_client.toml"
        );
        ModLoadingContext.get().registerConfig(
                ModConfig.Type.CLIENT,
                RecoilCurveConfig.SPEC,
                KaturiaTaczOptMod.MOD_ID + "/recoil_curves.toml"
        );
        ModLoadingContext.get().registerConfig(
                ModConfig.Type.CLIENT,
                MuzzleHeatConfig.SPEC,
                KaturiaTaczOptMod.MOD_ID + "/muzzle_heat.toml"
        );
        ModLoadingContext.get().registerConfig(
                ModConfig.Type.CLIENT,
                HoldBreathConfig.SPEC,
                KaturiaTaczOptMod.MOD_ID + "/hold_breath.toml"
        );
        ModLoadingContext.get().registerConfig(
                ModConfig.Type.CLIENT,
                ThirdPersonGunTuckConfig.SPEC,
                KaturiaTaczOptMod.MOD_ID + "/third_person_tuck.toml"
        );
        ModLoadingContext.get().registerConfig(
                ModConfig.Type.CLIENT,
                CalibrationConfig.CLIENT_SPEC,
                KaturiaTaczOptMod.MOD_ID + "/calibration_client.toml"
        );
        ModLoadingContext.get().registerConfig(
                ModConfig.Type.CLIENT,
                MagCheckConfig.SPEC,
                KaturiaTaczOptMod.MOD_ID + "/mag_check.toml"
        );
        FMLJavaModLoadingContext.get().getModEventBus().addListener(MagCheckConfig::onConfigLoadOrReload);
        DoorInteractionClientRuntime.registerClientEvents();
        RecoilCurveRuntime.registerClientEvents();
        MuzzleHeatRuntime.registerClientEvents();
        HoldBreathRuntime.registerClientEvents();
        ThirdPersonGunTuckRuntime.registerClientEvents();
        AttachmentCalibrationClient.registerClientEvents();
        MagCheckClientRuntime.registerClientEvents();
        MagCheckHudOverlay.register();
        ClientShotEvents.register();
        ModLoadingContext.get().registerExtensionPoint(
                ConfigScreenHandler.ConfigScreenFactory.class,
                () -> new ConfigScreenHandler.ConfigScreenFactory((mc, parent) -> {
                    if (ModList.get().isLoaded("cloth_config")) {
                        return ClothConfigBridge.createScreen(parent);
                    }
                    return new ZtConfigScreen(parent);
                })
        );
    }

    @Mod.EventBusSubscriber(modid = KaturiaTaczOptMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class ClientModEvents {
        private ClientModEvents() {
        }

        @SubscribeEvent
        static void onClientSetup(FMLClientSetupEvent event) {
            event.enqueueWork(PlayerAnimatorBridge::initializeIfPresent);
            event.enqueueWork(LegMovementCompat::registerLegacyPoseCompat);
        }

        @SubscribeEvent
        static void onRegisterClientReloadListeners(RegisterClientReloadListenersEvent event) {
            MuzzleHeatRuntime.onRegisterReloadListeners(event);
            AttachmentCalibrationClient.onRegisterReloadListeners(event);
            MagCheckClientRuntime.onRegisterReloadListeners(event);
        }
    }
}
