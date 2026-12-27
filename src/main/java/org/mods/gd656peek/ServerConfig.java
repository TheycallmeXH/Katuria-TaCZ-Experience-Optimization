package org.mods.gd656peek;

import com.electronwill.nightconfig.core.file.CommentedFileConfig;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.common.ForgeConfigSpec.BooleanValue;
import net.minecraftforge.common.ForgeConfigSpec.Builder;
import net.minecraftforge.common.ForgeConfigSpec.ConfigValue;
import net.minecraftforge.common.ForgeConfigSpec.DoubleValue;
import net.minecraftforge.event.server.ServerAboutToStartEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber.Bus;
import net.minecraftforge.fml.event.config.ModConfigEvent;
import net.minecraftforge.fml.event.config.ModConfigEvent.Reloading;
import net.minecraftforge.fml.loading.FMLPaths;
import org.mods.gd656peek.compat.parcool.ParCoolCompat;

public final class ServerConfig {
    private static final Builder BUILDER = new Builder();

    public static final DoubleValue PLAYER_LATERAL_OFFSET_CONFIG = BUILDER
        .comment("玩家站立侧头偏移格数")
        .defineInRange("playerLateralOffset", 0.35, 0.0, 3.0);
    public static final BooleanValue KEEP_FEET_STATIONARY_CONFIG = BUILDER
        .comment("歪头时是否保持双脚不动（默认开启：脚部位置不动，仅上半身模型、第一人称视角与枪口同步侧倾探出）")
        .define("keepFeetStationary", true);
    public static final DoubleValue CROUCH_OFFSET_MULTIPLIER_CONFIG = BUILDER
        .comment("潜行状态侧移倍率")
        .defineInRange("crouchOffsetMultiplier", 0.85, 0.0, 1.5);
    public static final DoubleValue PRONE_OFFSET_MULTIPLIER_CONFIG = BUILDER
        .comment("趴下状态侧移倍率（设为 0 则趴下仅视角歪头不外移）")
        .defineInRange("proneOffsetMultiplier", 0.40, 0.0, 1.5);
    public static final DoubleValue PEEK_DURATION_SECONDS_CONFIG = BUILDER
        .comment("服务端侧头最小时长下限（秒），防止多人服零延迟瞬移")
        .defineInRange("peekDurationSeconds", 0.05, 0.0, 5.0);
    private static final DoubleValue PEEK_WEIGHT_STRENGTH = BUILDER
        .comment("Equipped gun weight effect on lean-in and side switches. 0 = off, 1 = normal.")
        .defineInRange("peekWeightStrength", 1.0, 0.0, 2.0);
    public static final DoubleValue PEEK_INTERVAL_SECONDS_CONFIG = BUILDER
        .comment("侧头按键冷却时间（秒），0 为无冷却")
        .defineInRange("peekIntervalSeconds", 0.0, 0.0, 5.0);
    public static final BooleanValue BYPASS_COOLDOWN_ON_DIRECTION_SWITCH_CONFIG = BUILDER
        .comment("连续 Q<->E 反向切换是否免除冷却（仅限同侧连点冷却）")
        .define("bypassCooldownOnDirectionSwitch", true);
    public static final BooleanValue KEY_PEEK_ENABLED_CONFIG = BUILDER
        .comment("是否启用按键探头")
        .define("keyPeekEnabled", true);
    public static final BooleanValue BETTER_PEEK_MODEL_ENABLED_CONFIG = BUILDER
        .comment("是否启用更好的侧头骨骼模型与自定义受击盒")
        .define("betterPeekModelEnabled", true);
    public static final BooleanValue PRECISE_HEAD_HITBOX_ENABLED_CONFIG = BUILDER
        .comment("是否启用 TaCZ 三段式精准受击盒（区分躯干非爆头与头部爆头）")
        .define("preciseHeadHitboxEnabled", true);
    public static final BooleanValue ALLOW_PEEK_WHEN_PRONE_CONFIG = BUILDER
        .comment("是否允许陆地趴下/爬行时歪头（TaCZ 趴下 / ParCool 爬行 / 1 格通道）")
        .define("allowPeekWhenProne", true);
    public static final BooleanValue ALLOW_PEEK_WHEN_SWIMMING_CONFIG = BUILDER
        .comment("是否允许水中游泳时歪头")
        .define("allowPeekWhenSwimming", false);
    public static final ConfigValue<String> SPRINT_PEEK_BEHAVIOR_CONFIG = BUILDER
        .comment("疾跑（含 ParCool FastRun）时歪头策略：allow / cancel_sprint / block_peek")
        .define(
            "sprintPeekBehavior",
            PeekRestrictions.SprintPeekBehavior.CANCEL_SPRINT.id,
            v -> v instanceof String s && PeekRestrictions.SprintPeekBehavior.isValid(s)
        );
    public static final ConfigValue<String> PARCOOL_ACTION_BEHAVIOR_CONFIG = BUILDER
        .comment("ParCool 高机动跑酷动作（滑铲/翻滚/蹬墙跑/抓墙/闪避等）兼容策略：auto_pause / visual_only / ignore")
        .define(
            "parcoolActionBehavior",
            ParCoolCompat.ParCoolActionBehavior.AUTO_PAUSE.id,
            v -> v instanceof String s && ParCoolCompat.ParCoolActionBehavior.isValid(s)
        );
    public static final BooleanValue ALLOW_PEEK_WHEN_AIRBORNE_CONFIG = BUILDER
        .comment("是否允许滞空/跳跃时歪头")
        .define("allowPeekWhenAirborne", true);
    public static final BooleanValue ALLOW_PEEK_WHEN_MOUNTED_CONFIG = BUILDER
        .comment("是否允许骑乘载具/坐骑时歪头")
        .define("allowPeekWhenMounted", false);
    public static final BooleanValue ALLOW_PEEK_WHEN_FLYING_CONFIG = BUILDER
        .comment("是否允许鞘翅或滑翔伞飞行时歪头")
        .define("allowPeekWhenFlying", false);
    public static final BooleanValue DISABLE_PEEK_IN_SPECTATOR_MODE_CONFIG = BUILDER
        .comment("是否在旁观者模式禁用 Peek")
        .define("disablePeekInSpectatorMode", true);
    public static final BooleanValue CORNER_BRACE_RECOIL_ENABLED_CONFIG = BUILDER
        .comment("是否启用墙角架枪射击减后坐力增益（TaCZ）")
        .define("cornerBraceRecoilEnabled", true);
    public static final BooleanValue CORNER_BRACE_REQUIRE_COVER_CONFIG = BUILDER
        .comment("墙角架枪增益是否要求贴近墙角/掩体（默认开启：仅倚靠墙角探头时生效，空地歪头不生效）")
        .define("cornerBraceRequireCover", true);
    public static final DoubleValue CORNER_BRACE_PITCH_RECOIL_MULT_CONFIG = BUILDER
        .comment("墙角架枪垂直后坐力倍率（0.30~1.00；默认 0.82，即降低 18% 垂直后坐力）")
        .defineInRange("cornerBracePitchRecoilMultiplier", 0.82, 0.30, 1.00);
    public static final DoubleValue CORNER_BRACE_YAW_RECOIL_MULT_CONFIG = BUILDER
        .comment("墙角架枪水平后坐力倍率（0.30~1.00；默认 0.80，即降低 20% 水平后坐力）")
        .defineInRange("cornerBraceYawRecoilMultiplier", 0.80, 0.30, 1.00);

    public static final ForgeConfigSpec SPEC = BUILDER.build();

    // Baked runtime values with safe defaults
    public static double playerLateralOffset = 0.35;
    public static boolean keepFeetStationary = true;
    public static double crouchOffsetMultiplier = 0.85;
    public static double proneOffsetMultiplier = 0.40;
    public static double peekDurationSeconds = 0.05;
    public static double peekWeightStrength = 1.0;
    public static double peekIntervalSeconds = 0.0;
    public static boolean bypassCooldownOnDirectionSwitch = true;
    public static boolean keyPeekEnabled = true;
    public static boolean betterPeekModelEnabled = true;
    public static boolean preciseHeadHitboxEnabled = true;
    public static boolean allowPeekWhenProne = true;
    public static boolean allowPeekWhenSwimming = false;
    public static PeekRestrictions.SprintPeekBehavior sprintPeekBehavior = PeekRestrictions.SprintPeekBehavior.CANCEL_SPRINT;
    public static ParCoolCompat.ParCoolActionBehavior parcoolActionBehavior = ParCoolCompat.ParCoolActionBehavior.AUTO_PAUSE;
    public static boolean allowPeekWhenAirborne = true;
    public static boolean allowPeekWhenMounted = false;
    public static boolean allowPeekWhenFlying = false;
    public static boolean disablePeekInSpectatorMode = true;
    public static boolean cornerBraceRecoilEnabled = true;
    public static boolean cornerBraceRequireCover = true;
    public static double cornerBracePitchRecoilMultiplier = 0.82;
    public static double cornerBraceYawRecoilMultiplier = 0.80;

    private ServerConfig() {
    }

    public static void bake() {
        playerLateralOffset = PLAYER_LATERAL_OFFSET_CONFIG.get();
        keepFeetStationary = KEEP_FEET_STATIONARY_CONFIG.get();
        crouchOffsetMultiplier = CROUCH_OFFSET_MULTIPLIER_CONFIG.get();
        proneOffsetMultiplier = PRONE_OFFSET_MULTIPLIER_CONFIG.get();
        peekDurationSeconds = PEEK_DURATION_SECONDS_CONFIG.get();
        peekWeightStrength = PEEK_WEIGHT_STRENGTH.get();
        peekIntervalSeconds = PEEK_INTERVAL_SECONDS_CONFIG.get();
        bypassCooldownOnDirectionSwitch = BYPASS_COOLDOWN_ON_DIRECTION_SWITCH_CONFIG.get();
        keyPeekEnabled = KEY_PEEK_ENABLED_CONFIG.get();
        betterPeekModelEnabled = BETTER_PEEK_MODEL_ENABLED_CONFIG.get();
        preciseHeadHitboxEnabled = PRECISE_HEAD_HITBOX_ENABLED_CONFIG.get();
        allowPeekWhenProne = ALLOW_PEEK_WHEN_PRONE_CONFIG.get();
        allowPeekWhenSwimming = ALLOW_PEEK_WHEN_SWIMMING_CONFIG.get();
        sprintPeekBehavior = PeekRestrictions.SprintPeekBehavior.fromId(SPRINT_PEEK_BEHAVIOR_CONFIG.get());
        parcoolActionBehavior = ParCoolCompat.ParCoolActionBehavior.fromId(PARCOOL_ACTION_BEHAVIOR_CONFIG.get());
        allowPeekWhenAirborne = ALLOW_PEEK_WHEN_AIRBORNE_CONFIG.get();
        allowPeekWhenMounted = ALLOW_PEEK_WHEN_MOUNTED_CONFIG.get();
        allowPeekWhenFlying = ALLOW_PEEK_WHEN_FLYING_CONFIG.get();
        disablePeekInSpectatorMode = DISABLE_PEEK_IN_SPECTATOR_MODE_CONFIG.get();
        cornerBraceRecoilEnabled = CORNER_BRACE_RECOIL_ENABLED_CONFIG.get();
        cornerBraceRequireCover = CORNER_BRACE_REQUIRE_COVER_CONFIG.get();
        cornerBracePitchRecoilMultiplier = CORNER_BRACE_PITCH_RECOIL_MULT_CONFIG.get();
        cornerBraceYawRecoilMultiplier = CORNER_BRACE_YAW_RECOIL_MULT_CONFIG.get();
    }

    public static void saveToSpecAndBake() {
        writeAllToDisk();
        if (SPEC.isLoaded()) {
            try {
                PLAYER_LATERAL_OFFSET_CONFIG.set(playerLateralOffset);
                KEEP_FEET_STATIONARY_CONFIG.set(keepFeetStationary);
                CROUCH_OFFSET_MULTIPLIER_CONFIG.set(crouchOffsetMultiplier);
                PRONE_OFFSET_MULTIPLIER_CONFIG.set(proneOffsetMultiplier);
                PEEK_DURATION_SECONDS_CONFIG.set(peekDurationSeconds);
                PEEK_WEIGHT_STRENGTH.set(peekWeightStrength);
                PEEK_INTERVAL_SECONDS_CONFIG.set(peekIntervalSeconds);
                BYPASS_COOLDOWN_ON_DIRECTION_SWITCH_CONFIG.set(bypassCooldownOnDirectionSwitch);
                KEY_PEEK_ENABLED_CONFIG.set(keyPeekEnabled);
                BETTER_PEEK_MODEL_ENABLED_CONFIG.set(betterPeekModelEnabled);
                PRECISE_HEAD_HITBOX_ENABLED_CONFIG.set(preciseHeadHitboxEnabled);
                ALLOW_PEEK_WHEN_PRONE_CONFIG.set(allowPeekWhenProne);
                ALLOW_PEEK_WHEN_SWIMMING_CONFIG.set(allowPeekWhenSwimming);
                SPRINT_PEEK_BEHAVIOR_CONFIG.set(sprintPeekBehavior.id);
                PARCOOL_ACTION_BEHAVIOR_CONFIG.set(parcoolActionBehavior.id);
                ALLOW_PEEK_WHEN_AIRBORNE_CONFIG.set(allowPeekWhenAirborne);
                ALLOW_PEEK_WHEN_MOUNTED_CONFIG.set(allowPeekWhenMounted);
                ALLOW_PEEK_WHEN_FLYING_CONFIG.set(allowPeekWhenFlying);
                DISABLE_PEEK_IN_SPECTATOR_MODE_CONFIG.set(disablePeekInSpectatorMode);
                CORNER_BRACE_RECOIL_ENABLED_CONFIG.set(cornerBraceRecoilEnabled);
                CORNER_BRACE_REQUIRE_COVER_CONFIG.set(cornerBraceRequireCover);
                CORNER_BRACE_PITCH_RECOIL_MULT_CONFIG.set(cornerBracePitchRecoilMultiplier);
                CORNER_BRACE_YAW_RECOIL_MULT_CONFIG.set(cornerBraceYawRecoilMultiplier);
                SPEC.save();
            } catch (IllegalStateException ignored) {
                // Backing Forge FileConfig was closed or detached; disk TOML is already persisted cleanly.
            }
        }
    }

    private static void writeAllToDisk() {
        Path configPath = getPersistentConfigPath();
        if (configPath == null) {
            return;
        }
        try {
            Files.createDirectories(configPath.getParent());
            try (CommentedFileConfig file = CommentedFileConfig.builder(configPath).sync().build()) {
                if (Files.exists(configPath)) {
                    file.load();
                }
                file.set("playerLateralOffset", playerLateralOffset);
                file.set("keepFeetStationary", keepFeetStationary);
                file.set("crouchOffsetMultiplier", crouchOffsetMultiplier);
                file.set("proneOffsetMultiplier", proneOffsetMultiplier);
                file.set("peekDurationSeconds", peekDurationSeconds);
                file.set("peekWeightStrength", peekWeightStrength);
                file.set("peekIntervalSeconds", peekIntervalSeconds);
                file.set("bypassCooldownOnDirectionSwitch", bypassCooldownOnDirectionSwitch);
                file.set("keyPeekEnabled", keyPeekEnabled);
                file.set("betterPeekModelEnabled", betterPeekModelEnabled);
                file.set("preciseHeadHitboxEnabled", preciseHeadHitboxEnabled);
                file.set("allowPeekWhenProne", allowPeekWhenProne);
                file.set("allowPeekWhenSwimming", allowPeekWhenSwimming);
                file.set("sprintPeekBehavior", sprintPeekBehavior.id);
                file.set("parcoolActionBehavior", parcoolActionBehavior.id);
                file.set("allowPeekWhenAirborne", allowPeekWhenAirborne);
                file.set("allowPeekWhenMounted", allowPeekWhenMounted);
                file.set("allowPeekWhenFlying", allowPeekWhenFlying);
                file.set("disablePeekInSpectatorMode", disablePeekInSpectatorMode);
                file.set("cornerBraceRecoilEnabled", cornerBraceRecoilEnabled);
                file.set("cornerBraceRequireCover", cornerBraceRequireCover);
                file.set("cornerBracePitchRecoilMultiplier", cornerBracePitchRecoilMultiplier);
                file.set("cornerBraceYawRecoilMultiplier", cornerBraceYawRecoilMultiplier);
                file.save();
            }
        } catch (Exception ignored) {
        }
    }

    public static Snapshot createSnapshot() {
        return new Snapshot(
            (float) playerLateralOffset,
            keepFeetStationary,
            (float) crouchOffsetMultiplier,
            (float) proneOffsetMultiplier,
            (float) peekDurationSeconds,
            (float) peekWeightStrength,
            (float) peekIntervalSeconds,
            bypassCooldownOnDirectionSwitch,
            keyPeekEnabled,
            betterPeekModelEnabled,
            preciseHeadHitboxEnabled,
            allowPeekWhenProne,
            allowPeekWhenSwimming,
            sprintPeekBehavior,
            parcoolActionBehavior,
            allowPeekWhenAirborne,
            allowPeekWhenMounted,
            allowPeekWhenFlying,
            disablePeekInSpectatorMode,
            cornerBraceRecoilEnabled,
            cornerBraceRequireCover,
            (float) cornerBracePitchRecoilMultiplier,
            (float) cornerBraceYawRecoilMultiplier
        );
    }

    public static float offsetForDirection(int direction, PeekRestrictions.PeekPosture posture) {
        return offsetForDirection(
            direction,
            posture,
            (float) playerLateralOffset,
            (float) crouchOffsetMultiplier,
            (float) proneOffsetMultiplier
        );
    }

    public static float offsetForDirection(
        int direction,
        PeekRestrictions.PeekPosture posture,
        float baseOffset,
        float crouchMult,
        float proneMult
    ) {
        if (direction == 0) {
            return 0.0F;
        }
        float mult = switch (posture) {
            case CROUCHING -> crouchMult;
            case PRONE -> proneMult;
            case STANDING -> 1.0F;
        };
        float magnitude = Math.max(0.0F, baseOffset * Math.max(0.0F, mult));
        return direction < 0 ? magnitude : -magnitude;
    }

    public static boolean reloadFromDisk(MinecraftServer server) {
        return reloadFromDisk();
    }

    public static boolean reloadFromDisk() {
        Path configPath = getPersistentConfigPath();
        if (configPath == null) {
            return false;
        }
        try {
            Files.createDirectories(configPath.getParent());
            try (CommentedFileConfig file = CommentedFileConfig.builder(configPath).sync().build()) {
                if (Files.exists(configPath)) {
                    file.load();
                }
                playerLateralOffset = readDouble(file, "playerLateralOffset", playerLateralOffset, 0.0, 3.0);
                keepFeetStationary = readBool(file, "keepFeetStationary", keepFeetStationary);
                crouchOffsetMultiplier = readDouble(file, "crouchOffsetMultiplier", crouchOffsetMultiplier, 0.0, 1.5);
                proneOffsetMultiplier = readDouble(file, "proneOffsetMultiplier", proneOffsetMultiplier, 0.0, 1.5);
                peekDurationSeconds = readDouble(file, "peekDurationSeconds", peekDurationSeconds, 0.0, 5.0);
                peekWeightStrength = readDouble(file, "peekWeightStrength", peekWeightStrength, 0, 2);
                peekIntervalSeconds = readDouble(file, "peekIntervalSeconds", peekIntervalSeconds, 0.0, 5.0);
                bypassCooldownOnDirectionSwitch = readBool(file, "bypassCooldownOnDirectionSwitch", bypassCooldownOnDirectionSwitch);
                keyPeekEnabled = readBool(file, "keyPeekEnabled", keyPeekEnabled);
                betterPeekModelEnabled = readBool(file, "betterPeekModelEnabled", betterPeekModelEnabled);
                preciseHeadHitboxEnabled = readBool(file, "preciseHeadHitboxEnabled", preciseHeadHitboxEnabled);
                allowPeekWhenProne = readBool(file, "allowPeekWhenProne", allowPeekWhenProne);
                allowPeekWhenSwimming = readBool(file, "allowPeekWhenSwimming", allowPeekWhenSwimming);
                sprintPeekBehavior = PeekRestrictions.SprintPeekBehavior.fromId(
                    readString(file, "sprintPeekBehavior", sprintPeekBehavior.id)
                );
                parcoolActionBehavior = ParCoolCompat.ParCoolActionBehavior.fromId(
                    readString(file, "parcoolActionBehavior", parcoolActionBehavior.id)
                );
                allowPeekWhenAirborne = readBool(file, "allowPeekWhenAirborne", allowPeekWhenAirborne);
                allowPeekWhenMounted = readBool(file, "allowPeekWhenMounted", allowPeekWhenMounted);
                allowPeekWhenFlying = readBool(file, "allowPeekWhenFlying", allowPeekWhenFlying);
                disablePeekInSpectatorMode = readBool(file, "disablePeekInSpectatorMode", disablePeekInSpectatorMode);
                cornerBraceRecoilEnabled = readBool(file, "cornerBraceRecoilEnabled", cornerBraceRecoilEnabled);
                cornerBraceRequireCover = readBool(file, "cornerBraceRequireCover", cornerBraceRequireCover);
                cornerBracePitchRecoilMultiplier = readDouble(file, "cornerBracePitchRecoilMultiplier", cornerBracePitchRecoilMultiplier, 0.30, 1.00);
                cornerBraceYawRecoilMultiplier = readDouble(file, "cornerBraceYawRecoilMultiplier", cornerBraceYawRecoilMultiplier, 0.30, 1.00);
            }
            return true;
        } catch (Exception ignored) {
            return false;
        }
    }

    private static double readDouble(CommentedFileConfig file, String key, double fallback, double min, double max) {
        Object raw = file.get(key);
        double value = raw instanceof Number num ? num.doubleValue() : fallback;
        return Math.max(min, Math.min(max, value));
    }

    private static boolean readBool(CommentedFileConfig file, String key, boolean fallback) {
        Object raw = file.get(key);
        return raw instanceof Boolean b ? b : fallback;
    }

    private static String readString(CommentedFileConfig file, String key, String fallback) {
        Object raw = file.get(key);
        return raw instanceof String s ? s : fallback;
    }

    private static Path getPersistentConfigPath() {
        try {
            return FMLPaths.CONFIGDIR.get().resolve("katuria_tacz_opt").resolve("peek_server.toml");
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static void migrateLegacyServerConfig(MinecraftServer server) {
        if (server == null) {
            return;
        }
        Path persistentPath = getPersistentConfigPath();
        if (!Files.exists(persistentPath)) {
            Path legacyPath = server.getWorldPath(LevelResource.ROOT)
                .resolve("serverconfig")
                .resolve("gd656peek-server.toml");
            if (Files.exists(legacyPath)) {
                try {
                    Files.createDirectories(persistentPath.getParent());
                    Files.copy(legacyPath, persistentPath, StandardCopyOption.REPLACE_EXISTING);
                } catch (Exception ignored) {
                }
            }
        }
    }

    public static final class Snapshot {
        public final float playerLateralOffset;
        public final boolean keepFeetStationary;
        public final float crouchOffsetMultiplier;
        public final float proneOffsetMultiplier;
        public final float peekDurationSeconds;
        public final float peekWeightStrength;
        public final float peekIntervalSeconds;
        public final boolean bypassCooldownOnDirectionSwitch;
        public final boolean keyPeekEnabled;
        public final boolean betterPeekModelEnabled;
        public final boolean preciseHeadHitboxEnabled;
        public final boolean allowPeekWhenProne;
        public final boolean allowPeekWhenSwimming;
        public final PeekRestrictions.SprintPeekBehavior sprintPeekBehavior;
        public final ParCoolCompat.ParCoolActionBehavior parcoolActionBehavior;
        public final boolean allowPeekWhenAirborne;
        public final boolean allowPeekWhenMounted;
        public final boolean allowPeekWhenFlying;
        public final boolean disablePeekInSpectatorMode;
        public final boolean cornerBraceRecoilEnabled;
        public final boolean cornerBraceRequireCover;
        public final float cornerBracePitchRecoilMultiplier;
        public final float cornerBraceYawRecoilMultiplier;

        public Snapshot(
            float playerLateralOffset,
            boolean keepFeetStationary,
            float crouchOffsetMultiplier,
            float proneOffsetMultiplier,
            float peekDurationSeconds,
            float peekWeightStrength,
            float peekIntervalSeconds,
            boolean bypassCooldownOnDirectionSwitch,
            boolean keyPeekEnabled,
            boolean betterPeekModelEnabled,
            boolean preciseHeadHitboxEnabled,
            boolean allowPeekWhenProne,
            boolean allowPeekWhenSwimming,
            PeekRestrictions.SprintPeekBehavior sprintPeekBehavior,
            ParCoolCompat.ParCoolActionBehavior parcoolActionBehavior,
            boolean allowPeekWhenAirborne,
            boolean allowPeekWhenMounted,
            boolean allowPeekWhenFlying,
            boolean disablePeekInSpectatorMode,
            boolean cornerBraceRecoilEnabled,
            boolean cornerBraceRequireCover,
            float cornerBracePitchRecoilMultiplier,
            float cornerBraceYawRecoilMultiplier
        ) {
            this.playerLateralOffset = Math.max(0.0F, playerLateralOffset);
            this.keepFeetStationary = keepFeetStationary;
            this.crouchOffsetMultiplier = Math.max(0.0F, crouchOffsetMultiplier);
            this.proneOffsetMultiplier = Math.max(0.0F, proneOffsetMultiplier);
            this.peekDurationSeconds = Math.max(0.0F, peekDurationSeconds);
            this.peekWeightStrength = Float.isFinite(peekWeightStrength)
                ? Math.max(0, Math.min(2, peekWeightStrength)) : 0;
            this.peekIntervalSeconds = Math.max(0.0F, peekIntervalSeconds);
            this.bypassCooldownOnDirectionSwitch = bypassCooldownOnDirectionSwitch;
            this.keyPeekEnabled = keyPeekEnabled;
            this.betterPeekModelEnabled = betterPeekModelEnabled;
            this.preciseHeadHitboxEnabled = preciseHeadHitboxEnabled;
            this.allowPeekWhenProne = allowPeekWhenProne;
            this.allowPeekWhenSwimming = allowPeekWhenSwimming;
            this.sprintPeekBehavior = sprintPeekBehavior == null
                ? PeekRestrictions.SprintPeekBehavior.CANCEL_SPRINT
                : sprintPeekBehavior;
            this.parcoolActionBehavior = parcoolActionBehavior == null
                ? ParCoolCompat.ParCoolActionBehavior.AUTO_PAUSE
                : parcoolActionBehavior;
            this.allowPeekWhenAirborne = allowPeekWhenAirborne;
            this.allowPeekWhenMounted = allowPeekWhenMounted;
            this.allowPeekWhenFlying = allowPeekWhenFlying;
            this.disablePeekInSpectatorMode = disablePeekInSpectatorMode;
            this.cornerBraceRecoilEnabled = cornerBraceRecoilEnabled;
            this.cornerBraceRequireCover = cornerBraceRequireCover;
            this.cornerBracePitchRecoilMultiplier = Math.max(0.30F, Math.min(1.00F, cornerBracePitchRecoilMultiplier));
            this.cornerBraceYawRecoilMultiplier = Math.max(0.30F, Math.min(1.00F, cornerBraceYawRecoilMultiplier));
        }

        public static Snapshot defaults() {
            return new Snapshot(
                0.35F,
                true,
                0.85F,
                0.40F,
                0.05F,
                1.0F,
                0.0F,
                true,
                true,
                true,
                true,
                true,
                false,
                PeekRestrictions.SprintPeekBehavior.CANCEL_SPRINT,
                ParCoolCompat.ParCoolActionBehavior.AUTO_PAUSE,
                true,
                false,
                false,
                true,
                true,
                true,
                0.82F,
                0.80F
            );
        }

        public PeekRestrictions.Rules toRules() {
            return new PeekRestrictions.Rules(
                this.disablePeekInSpectatorMode,
                this.allowPeekWhenProne,
                this.allowPeekWhenSwimming,
                this.sprintPeekBehavior,
                this.parcoolActionBehavior,
                this.allowPeekWhenAirborne,
                this.allowPeekWhenMounted,
                this.allowPeekWhenFlying
            );
        }
    }

    @EventBusSubscriber(
        modid = "katuria_tacz_opt",
        bus = Bus.MOD
    )
    public static final class Events {
        private Events() {
        }

        @SubscribeEvent
        static void onLoad(ModConfigEvent.Loading event) {
            if (event.getConfig().getSpec() == ServerConfig.SPEC) {
                ServerConfig.bake();
            }
        }

        @SubscribeEvent
        static void onReload(Reloading event) {
            if (event.getConfig().getSpec() == ServerConfig.SPEC) {
                ServerConfig.bake();
            }
        }
    }

    @EventBusSubscriber(
        modid = "katuria_tacz_opt",
        bus = Bus.FORGE
    )
    public static final class ForgeEvents {
        private ForgeEvents() {
        }

        @SubscribeEvent
        static void onServerAboutToStart(ServerAboutToStartEvent event) {
            MinecraftServer server = event.getServer();
            ServerConfig.migrateLegacyServerConfig(server);
            ServerConfig.reloadFromDisk();
        }
    }
}
