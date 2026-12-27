package com.katuria.taczopt;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class LegacyConfigMigratorTest {

    @Test
    void migratesLegacyFileWhenTargetMissing(@TempDir Path tmp) throws Exception {
        Path legacy = tmp.resolve("taczlabs-client.toml");
        Path target = tmp.resolve("katuria_tacz_opt").resolve("hud_indicator.toml");
        Files.writeString(legacy, "enable = true\n");

        assertTrue(LegacyConfigMigrator.migrateOne(legacy, target));
        assertTrue(Files.exists(target));
        assertEquals("enable = true\n", Files.readString(target));
        assertTrue(Files.exists(legacy), "Legacy file must remain untouched");
    }

    @Test
    void neverOverwritesExistingUnifiedConfig(@TempDir Path tmp) throws Exception {
        Path legacy = tmp.resolve("z_tweaks-client.toml");
        Path target = tmp.resolve("katuria_tacz_opt").resolve("refit_ui.toml");
        Files.createDirectories(target.getParent());
        Files.writeString(legacy, "theme = \"default\"\n");
        Files.writeString(target, "theme = \"tarkov\"\n");

        assertFalse(LegacyConfigMigrator.migrateOne(legacy, target));
        assertEquals("theme = \"tarkov\"\n", Files.readString(target));
    }

    @Test
    void skipsWhenLegacyMissing(@TempDir Path tmp) {
        Path legacy = tmp.resolve("missing.toml");
        Path target = tmp.resolve("katuria_tacz_opt").resolve("peek_client.toml");

        assertFalse(LegacyConfigMigrator.migrateOne(legacy, target));
        assertFalse(Files.exists(target));
    }

    @Test
    void migratesLegacyFpsCurveConfigPreservingContents(@TempDir Path tmp) throws Exception {
        Path legacy = tmp.resolve("fpscurve-client.toml");
        Path target = tmp.resolve("katuria_tacz_opt").resolve("recoil_curves.toml");
        String legacyToml = "enabled = true\nblend = 0.85\nvertical = 1.1\nhorizontal = 0.9\n";
        Files.writeString(legacy, legacyToml);

        assertTrue(LegacyConfigMigrator.migrateOne(legacy, target));
        assertEquals(legacyToml, Files.readString(target));
        assertTrue(Files.exists(legacy));
    }
}
