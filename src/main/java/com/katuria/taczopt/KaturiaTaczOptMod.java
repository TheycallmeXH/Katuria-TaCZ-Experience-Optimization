package com.katuria.taczopt;

import com.katuria.taczopt.animation.brake.RunBrakeNetwork;
import com.katuria.taczopt.animation.door.DoorAnimationConfig;
import com.katuria.taczopt.animation.door.DoorInteractionController;
import com.katuria.taczopt.animation.door.DoorInteractionNetwork;
import com.katuria.taczopt.calibration.CalibrationConfig;
import com.katuria.taczopt.calibration.CalibrationNetwork;
import com.katuria.taczopt.client.KteoClientInit;
import com.katuria.taczopt.magcheck.MagCheckNetwork;
import com.mojang.logging.LogUtils;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.fml.IExtensionPoint;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import org.mods.gd656peek.ServerConfig;
import org.mods.gd656peek.network.PeekNetworking;
import org.slf4j.Logger;

/**
 * Unified entry point for <b>Katuria's TacZ Experience Optimization</b>.
 * <p>
 * Integrates:
 * <ul>
 *   <li>GD656Peek (Enhanced Fork — original author: Minecraft_GD656, MIT)</li>
 *   <li>TaCZ: Labs (Unofficial Enhanced Fork — original author: Txt_Text, GPL-3.0)</li>
 *   <li>TaCZ: Z-Tweaks (Tarkov-style Refit UI — original author: MR1ZK, GPL-3.0)</li>
 * </ul>
 */
@Mod(KaturiaTaczOptMod.MOD_ID)
public final class KaturiaTaczOptMod {
    public static final String MOD_ID = "katuria_tacz_opt";
    private static final Logger LOGGER = LogUtils.getLogger();

    @SuppressWarnings("removal")
    public KaturiaTaczOptMod() {
        // One-time seamless migration of existing standalone configs before Forge loads the new files
        LegacyConfigMigrator.migrateIfNeeded();

        // Multiplayer network protocol compatibility handshake for Peek networking
        ModLoadingContext.get().registerExtensionPoint(
                IExtensionPoint.DisplayTest.class,
                () -> new IExtensionPoint.DisplayTest(
                        KaturiaTaczOptMod::getNetworkCompatibilityVersion,
                        (remoteVersionString, isServer) -> getNetworkCompatibilityVersion().equals(remoteVersionString)
                )
        );

        // Register common/server configs cleanly under config/katuria_tacz_opt/
        ModLoadingContext.get().registerConfig(
                ModConfig.Type.COMMON,
                ServerConfig.SPEC,
                MOD_ID + "/peek_server.toml"
        );
        ModLoadingContext.get().registerConfig(
                ModConfig.Type.COMMON,
                DoorAnimationConfig.COMMON_SPEC,
                MOD_ID + "/door_anim_server.toml"
        );
        ModLoadingContext.get().registerConfig(
                ModConfig.Type.COMMON,
                CalibrationConfig.COMMON_SPEC,
                MOD_ID + "/calibration_server.toml"
        );
        FMLJavaModLoadingContext.get().getModEventBus().addListener(DoorInteractionController::onConfigLoadOrReload);
        FMLJavaModLoadingContext.get().getModEventBus().addListener(CalibrationNetwork::onConfigLoadOrReload);

        // Forge validates safeRunWhenOn method references even on a dev server. Check the
        // physical side first so verification never resolves KteoClientInit's Screen types.
        if (FMLEnvironment.dist.isClient()) {
            KteoClientInit.initClient();
        }

        PeekNetworking.register();
        DoorInteractionNetwork.register();
        RunBrakeNetwork.register();
        CalibrationNetwork.register();
        MagCheckNetwork.register();
        DoorInteractionController.registerCommonEvents();
        CalibrationNetwork.registerCommonEvents();
        LOGGER.info("Katuria's TacZ Experience Optimization initialized (modid={})", MOD_ID);
    }

    private static String getNetworkCompatibilityVersion() {
        return MOD_ID + "+net." + PeekNetworking.getProtocolVersion();
    }
}
