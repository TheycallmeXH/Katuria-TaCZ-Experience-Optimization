package com.katuria.taczopt;

import com.mojang.logging.LogUtils;
import net.minecraftforge.fml.loading.FMLPaths;
import org.slf4j.Logger;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Performs a safe, one-time copy migration from legacy standalone config files
 * ({@code taczlabs-client.toml}, {@code z_tweaks-client.toml}, {@code gd656peek-client.toml},
 * {@code gd656peek-server.toml}, {@code fpscurve-client.toml}) into {@code config/katuria_tacz_opt/}
 * when the target file does not exist yet. Never deletes or modifies legacy files.
 */
public final class LegacyConfigMigrator {
    private static final Logger LOGGER = LogUtils.getLogger();

    private LegacyConfigMigrator() {
    }

    public static void migrateIfNeeded() {
        try {
            Path configDir = FMLPaths.CONFIGDIR.get();
            Path targetDir = configDir.resolve(KaturiaTaczOptMod.MOD_ID);
            migrateOne(configDir.resolve("taczlabs-client.toml"), targetDir.resolve("hud_indicator.toml"));
            migrateOne(configDir.resolve("z_tweaks-client.toml"), targetDir.resolve("refit_ui.toml"));
            migrateOne(configDir.resolve("gd656peek-client.toml"), targetDir.resolve("peek_client.toml"));
            migrateOne(configDir.resolve("gd656peek-server.toml"), targetDir.resolve("peek_server.toml"));
            migrateOne(configDir.resolve("fpscurve-client.toml"), targetDir.resolve("recoil_curves.toml"));
        } catch (Throwable t) {
            LOGGER.warn("[KTEO] Legacy config migration skipped due to error", t);
        }
    }

    static boolean migrateOne(Path legacySource, Path newTarget) {
        try {
            if (Files.exists(newTarget) || !Files.exists(legacySource)) {
                return false;
            }
            Path parent = newTarget.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Files.copy(legacySource, newTarget);
            LOGGER.info("[KTEO] Migrated legacy config {} -> {}", legacySource.getFileName(), newTarget);
            return true;
        } catch (Throwable t) {
            LOGGER.warn("[KTEO] Failed to migrate {} -> {}", legacySource, newTarget, t);
            return false;
        }
    }
}
