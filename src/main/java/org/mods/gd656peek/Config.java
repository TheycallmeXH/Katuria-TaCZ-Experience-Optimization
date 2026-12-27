package org.mods.gd656peek;

import com.electronwill.nightconfig.core.file.CommentedFileConfig;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.common.ForgeConfigSpec.BooleanValue;
import net.minecraftforge.common.ForgeConfigSpec.Builder;
import net.minecraftforge.common.ForgeConfigSpec.ConfigValue;
import net.minecraftforge.common.ForgeConfigSpec.DoubleValue;
import net.minecraftforge.common.ForgeConfigSpec.IntValue;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber.Bus;
import net.minecraftforge.fml.event.config.ModConfigEvent;
import net.minecraftforge.fml.event.config.ModConfigEvent.Reloading;
import net.minecraftforge.fml.loading.FMLPaths;

@EventBusSubscriber(
    modid = "katuria_tacz_opt",
    bus = Bus.MOD
)
public final class Config {
    private static final Builder BUILDER = new Builder();

    // --- Smoothness & Feel (Pure C2 Double-Damped "Cinema Silky") ---
    public static final DoubleValue PEEK_IN_DURATION_CONFIG = BUILDER
        .comment("探出动画耗时（秒，默认 0.28 秒超丝滑）")
        .defineInRange("peekInDurationSeconds", 0.28, 0.02, 1.50);
    public static final DoubleValue PEEK_OUT_DURATION_CONFIG = BUILDER
        .comment("回正动画耗时（秒，默认 0.24 秒）")
        .defineInRange("peekOutDurationSeconds", 0.24, 0.02, 1.50);
    public static final DoubleValue PEEK_SWITCH_DURATION_MULT_CONFIG = BUILDER
        .comment("连续 Q<->E 跨侧直切耗时倍率")
        .defineInRange("peekSwitchDurationMultiplier", 0.95, 0.40, 2.00);
    public static final DoubleValue CURVE_EXPONENT_CONFIG = BUILDER
        .comment("双级阻尼丝滑张力（0.50~2.00；默认 0.80 电影级奶油顺滑，>1 更迅捷）")
        .defineInRange("curveExponent", 0.80, 0.50, 2.00);
    public static final DoubleValue VELOCITY_CARRY_OVER_CONFIG = BUILDER
        .comment("连续 Q<->E 惯性速度保留系数（0.0~1.0）")
        .defineInRange("velocityCarryOver", 0.95, 0.0, 1.0);
    public static final BooleanValue FRAME_RATE_INDEPENDENT_VISUAL_CONFIG = BUILDER
        .comment("是否启用渲染帧级高刷视觉平滑（144Hz/240Hz 丝滑）")
        .define("frameRateIndependentVisual", true);

    // --- Camera & Controls ---
    public static final DoubleValue LEAN_ANGLE_CONFIG = BUILDER
        .comment("第一人称最大侧头角度（度）")
        .defineInRange("leanAngle", 13.5, 0.0, 30.0);
    public static final DoubleValue THIRD_PERSON_LEAN_ANGLE_CONFIG = BUILDER
        .comment("第三人称角色模型侧倾角度（度；默认仅模型侧倾不歪镜头）")
        .defineInRange("thirdPersonLeanAngle", 15.0, 0.0, 30.0);
    public static final BooleanValue THIRD_PERSON_CAMERA_ROLL_ENABLED_CONFIG = BUILDER
        .comment("第三人称模式下是否倾斜摄像机视角（默认关闭，仅模型歪头、视角保持水平）")
        .define("thirdPersonCameraRollEnabled", false);
    public static final BooleanValue SHOULDER_SURFING_SYNC_ENABLED_CONFIG = BUILDER
        .comment("是否与 Shoulder Surfing 越肩视角联动（左探头切左肩、右探头切右肩，PUBG 越肩风格）")
        .define("shoulderSurfingSyncEnabled", true);
    public static final BooleanValue SHOULDER_SURFING_AIM_POINT_SYNC_CONFIG = BUILDER
        .comment("第一人称与 Shoulder Surfing 越肩第三人称互切时，按真实三维瞄准点自动对齐视角，消除视差导致的准星偏移")
        .define("shoulderSurfingAimPointSync", true);
    public static final DoubleValue SHOULDER_SURFING_EXTRA_OFFSET_CONFIG = BUILDER
        .comment("Shoulder Surfing 越肩探头额外视角外移补偿（格，探头时向外多探出一点视野）")
        .defineInRange("shoulderSurfingExtraOffset", 0.45, 0.0, 1.5);
    public static final ConfigValue<String> SHOULDER_SURFING_RETURN_MODE_CONFIG = BUILDER
        .comment("Shoulder Surfing 松开探头后的肩位策略：keep_swapped（PUBG 风格保持新肩位仅收回外移）/ return_original（松开自动切回原肩位）")
        .define(
            "shoulderSurfingReturnMode",
            ShoulderSurfingReturnMode.KEEP_SWAPPED_SHOULDER.id,
            v -> v instanceof String s && ShoulderSurfingReturnMode.isValid(s)
        );
    public static final DoubleValue ADS_ROLL_MULTIPLIER_CONFIG = BUILDER
        .comment("TaCZ 开镜状态镜头滚转倍率（按开镜进度连续插值）")
        .defineInRange("adsRollMultiplier", 0.80, 0.2, 1.5);
    public static final DoubleValue CROUCH_ROLL_MULTIPLIER_CONFIG = BUILDER
        .comment("潜行状态镜头滚转倍率")
        .defineInRange("crouchRollMultiplier", 0.90, 0.2, 1.5);
    public static final DoubleValue PRONE_ROLL_MULTIPLIER_CONFIG = BUILDER
        .comment("趴下状态镜头滚转倍率")
        .defineInRange("proneRollMultiplier", 0.70, 0.2, 1.5);
    public static final DoubleValue TACZ_TWEAKS_TILT_GUN_ROLL_MULT_CONFIG = BUILDER
        .comment("TaCZ Tweaks 手动斜握枪/侧瞄时的滚转倍率")
        .defineInRange("taczTweaksTiltGunRollMultiplier", 0.75, 0.0, 1.5);
    public static final DoubleValue CAMERA_ARC_DROP_AMOUNT_CONFIG = BUILDER
        .comment("侧头时镜头自然弧线下沉量（格）")
        .defineInRange("cameraArcDropAmount", 0.035, 0.0, 0.15);
    public static final ConfigValue<String> PEEK_INPUT_MODE_CONFIG = BUILDER
        .comment("探头切换模式，可选值：hold（长按）、toggle（切换）")
        .define("peekInputMode", PeekInputMode.HOLD.id, v -> v instanceof String s && PeekInputMode.isValid(s));
    public static final ConfigValue<String> HOLD_OVERLAP_PRIORITY_CONFIG = BUILDER
        .comment("长按模式双键重叠策略：latest_key（后按优先）/ reset_center（回正）/ keep_current（保持先按）")
        .define(
            "holdOverlapPriority",
            HoldOverlapPriority.LATEST_KEY.id,
            v -> v instanceof String s && HoldOverlapPriority.isValid(s)
        );
    public static final BooleanValue DUAL_PEEK_RESETS_CONFIG = BUILDER
        .comment("切换模式下同时按下双 Peek 键是否回正")
        .define("dualPeekResets", false);
    public static final IntValue INPUT_BUFFER_MS_CONFIG = BUILDER
        .comment("连续 Q/E 输入缓冲时间（毫秒，防止冷却/受限边缘吞键）")
        .defineInRange("inputBufferMs", 80, 0, 250);
    public static final ConfigValue<String> WALL_SAFE_DISPLACEMENT_MODE_CONFIG = BUILDER
        .comment("贴墙防反推与转身回正策略：anchored_return（锚定原位）/ camera_relative（跟随朝向）/ legacy（原版）")
        .define(
            "wallSafeDisplacementMode",
            WallSafeDisplacementMode.ANCHORED_RETURN.id,
            v -> v instanceof String s && WallSafeDisplacementMode.isValid(s)
        );
    public static final BooleanValue WALL_CLEARANCE_LIMIT_ENABLED_CONFIG = BUILDER
        .comment("是否启用顶墙自适应限幅探头（类似暗区突围：按剩余墙距歪最大限度的头，完全顶死时无法歪头）")
        .define("wallClearanceLimitEnabled", true);
    public static final DoubleValue WALL_CLEARANCE_MARGIN_CONFIG = BUILDER
        .comment("顶墙探测头部防穿墙边距（格；玩家碰撞箱半宽 0.30，默认 0.31 紧贴墙面即完全无法向墙侧歪头）")
        .defineInRange("wallClearanceMargin", 0.31, 0.20, 0.45);
    public static final DoubleValue WALL_CLEARANCE_HEAD_SWING_REACH_CONFIG = BUILDER
        .comment("满幅歪头时头部倾摆额外所需横向净空（格）")
        .defineInRange("wallClearanceHeadSwingReach", 0.18, 0.05, 0.50);
    public static final DoubleValue WALL_CLEARANCE_MIN_THRESHOLD_CONFIG = BUILDER
        .comment("顶墙最小可歪头比例阈值（剩余净空低于此比例视为完全顶死，直接归零防抖动）")
        .defineInRange("wallClearanceMinThreshold", 0.08, 0.0, 0.30);
    public static final BooleanValue RESET_PEEK_ON_GUI_OPEN_CONFIG = BUILDER
        .comment("打开背包/改装台等 GUI 界面时自动平滑回正")
        .define("resetPeekOnGuiOpen", true);

    // --- Auto-Peek & Addon Synergy ---
    public static final BooleanValue AUTO_PEEK_ENABLED_CONFIG = BUILDER
        .comment("是否启用自动掩体探头总开关")
        .define("autoPeekEnabled", true);
    public static final BooleanValue AUTO_PEEK_REQUIRE_AIM_CONFIG = BUILDER
        .comment("是否在开镜时允许自动侧头（检测 TaCZ 开镜进度）")
        .define("autoPeekRequireAim", true);
    public static final DoubleValue AUTO_PEEK_AIM_THRESHOLD_CONFIG = BUILDER
        .comment("TaCZ 开镜进度触发自动侧头的阈值")
        .defineInRange("autoPeekAimThreshold", 0.35, 0.1, 1.0);
    public static final BooleanValue AUTO_PEEK_ALLOW_CROUCH_CONFIG = BUILDER
        .comment("是否启用下蹲时触发自动侧头")
        .define("autoPeekAllowCrouch", true);
    public static final BooleanValue AUTO_PEEK_ALLOW_STANDING_CONFIG = BUILDER
        .comment("是否启用站立时触发自动侧头")
        .define("autoPeekAllowStanding", false);
    public static final BooleanValue AUTO_PEEK_ALLOW_PRONE_CONFIG = BUILDER
        .comment("是否启用趴下时触发自动侧头")
        .define("autoPeekAllowProne", false);
    public static final DoubleValue AUTO_PEEK_DETECT_DISTANCE_CONFIG = BUILDER
        .comment("自动侧头前方掩体探测距离（格）")
        .defineInRange("autoPeekDetectDistance", 1.15, 0.4, 2.5);
    public static final IntValue AUTO_PEEK_CONFIRM_MS_CONFIG = BUILDER
        .comment("自动侧头掩体确认延迟（毫秒）")
        .defineInRange("autoPeekConfirmMs", 80, 0, 400);
    public static final IntValue AUTO_PEEK_RELEASE_MS_CONFIG = BUILDER
        .comment("自动侧头离开掩体回正延迟（毫秒）")
        .defineInRange("autoPeekReleaseMs", 200, 0, 600);
    public static final BooleanValue SUPPRESS_AUTO_PEEK_WHEN_GUN_TUCKED_CONFIG = BUILDER
        .comment("TaCZ Additions 贴墙收枪时是否暂停自动侧头")
        .define("suppressAutoPeekWhenGunTucked", false);

    public static final ForgeConfigSpec SPEC = BUILDER.build();

    // Baked fields with safe defaults for unit tests / pre-load access
    public static double peekInDurationSeconds = 0.28;
    public static double peekOutDurationSeconds = 0.24;
    public static double peekSwitchDurationMultiplier = 0.95;
    public static double curveExponent = 0.80;
    public static double velocityCarryOver = 0.95;
    public static boolean frameRateIndependentVisual = true;

    public static double leanAngle = 13.5;
    public static double thirdPersonLeanAngle = 15.0;
    public static boolean thirdPersonCameraRollEnabled = false;
    public static boolean shoulderSurfingSyncEnabled = true;
    public static boolean shoulderSurfingAimPointSync = true;
    public static double shoulderSurfingExtraOffset = 0.45;
    public static ShoulderSurfingReturnMode shoulderSurfingReturnMode = ShoulderSurfingReturnMode.KEEP_SWAPPED_SHOULDER;
    public static double adsRollMultiplier = 0.80;
    public static double crouchRollMultiplier = 0.90;
    public static double proneRollMultiplier = 0.70;
    public static double taczTweaksTiltGunRollMultiplier = 0.75;
    public static double cameraArcDropAmount = 0.035;
    public static PeekInputMode peekInputMode = PeekInputMode.HOLD;
    public static HoldOverlapPriority holdOverlapPriority = HoldOverlapPriority.LATEST_KEY;
    public static boolean dualPeekResets = false;
    public static int inputBufferMs = 80;
    public static WallSafeDisplacementMode wallSafeDisplacementMode = WallSafeDisplacementMode.ANCHORED_RETURN;
    public static boolean wallClearanceLimitEnabled = true;
    public static double wallClearanceMargin = 0.31;
    public static double wallClearanceHeadSwingReach = 0.18;
    public static double wallClearanceMinThreshold = 0.08;
    public static boolean resetPeekOnGuiOpen = true;

    public static boolean autoPeekEnabled = true;
    public static boolean autoPeekRequireAim = true;
    public static double autoPeekAimThreshold = 0.35;
    public static boolean autoPeekAllowCrouch = true;
    public static boolean autoPeekAllowStanding = false;
    public static boolean autoPeekAllowProne = false;
    public static double autoPeekDetectDistance = 1.15;
    public static int autoPeekConfirmMs = 80;
    public static int autoPeekReleaseMs = 200;
    public static boolean suppressAutoPeekWhenGunTucked = false;

    private Config() {
    }

    @SubscribeEvent
    static void onLoad(ModConfigEvent.Loading event) {
        if (event.getConfig().getSpec() == SPEC) {
            bake();
        }
    }

    @SubscribeEvent
    static void onReload(Reloading event) {
        if (event.getConfig().getSpec() == SPEC) {
            bake();
        }
    }

    public static void bake() {
        peekInDurationSeconds = PEEK_IN_DURATION_CONFIG.get();
        peekOutDurationSeconds = PEEK_OUT_DURATION_CONFIG.get();
        peekSwitchDurationMultiplier = PEEK_SWITCH_DURATION_MULT_CONFIG.get();
        curveExponent = CURVE_EXPONENT_CONFIG.get();
        velocityCarryOver = VELOCITY_CARRY_OVER_CONFIG.get();
        frameRateIndependentVisual = FRAME_RATE_INDEPENDENT_VISUAL_CONFIG.get();

        leanAngle = LEAN_ANGLE_CONFIG.get();
        thirdPersonLeanAngle = THIRD_PERSON_LEAN_ANGLE_CONFIG.get();
        thirdPersonCameraRollEnabled = THIRD_PERSON_CAMERA_ROLL_ENABLED_CONFIG.get();
        shoulderSurfingSyncEnabled = SHOULDER_SURFING_SYNC_ENABLED_CONFIG.get();
        shoulderSurfingAimPointSync = SHOULDER_SURFING_AIM_POINT_SYNC_CONFIG.get();
        shoulderSurfingExtraOffset = SHOULDER_SURFING_EXTRA_OFFSET_CONFIG.get();
        shoulderSurfingReturnMode = ShoulderSurfingReturnMode.fromId(SHOULDER_SURFING_RETURN_MODE_CONFIG.get());
        adsRollMultiplier = ADS_ROLL_MULTIPLIER_CONFIG.get();
        crouchRollMultiplier = CROUCH_ROLL_MULTIPLIER_CONFIG.get();
        proneRollMultiplier = PRONE_ROLL_MULTIPLIER_CONFIG.get();
        taczTweaksTiltGunRollMultiplier = TACZ_TWEAKS_TILT_GUN_ROLL_MULT_CONFIG.get();
        cameraArcDropAmount = CAMERA_ARC_DROP_AMOUNT_CONFIG.get();
        peekInputMode = PeekInputMode.fromId(PEEK_INPUT_MODE_CONFIG.get());
        holdOverlapPriority = HoldOverlapPriority.fromId(HOLD_OVERLAP_PRIORITY_CONFIG.get());
        dualPeekResets = DUAL_PEEK_RESETS_CONFIG.get();
        inputBufferMs = INPUT_BUFFER_MS_CONFIG.get();
        wallSafeDisplacementMode = WallSafeDisplacementMode.fromId(WALL_SAFE_DISPLACEMENT_MODE_CONFIG.get());
        wallClearanceLimitEnabled = WALL_CLEARANCE_LIMIT_ENABLED_CONFIG.get();
        wallClearanceMargin = WALL_CLEARANCE_MARGIN_CONFIG.get();
        wallClearanceHeadSwingReach = WALL_CLEARANCE_HEAD_SWING_REACH_CONFIG.get();
        wallClearanceMinThreshold = WALL_CLEARANCE_MIN_THRESHOLD_CONFIG.get();
        resetPeekOnGuiOpen = RESET_PEEK_ON_GUI_OPEN_CONFIG.get();

        autoPeekEnabled = AUTO_PEEK_ENABLED_CONFIG.get();
        autoPeekRequireAim = AUTO_PEEK_REQUIRE_AIM_CONFIG.get();
        autoPeekAimThreshold = AUTO_PEEK_AIM_THRESHOLD_CONFIG.get();
        autoPeekAllowCrouch = AUTO_PEEK_ALLOW_CROUCH_CONFIG.get();
        autoPeekAllowStanding = AUTO_PEEK_ALLOW_STANDING_CONFIG.get();
        autoPeekAllowProne = AUTO_PEEK_ALLOW_PRONE_CONFIG.get();
        autoPeekDetectDistance = AUTO_PEEK_DETECT_DISTANCE_CONFIG.get();
        autoPeekConfirmMs = AUTO_PEEK_CONFIRM_MS_CONFIG.get();
        autoPeekReleaseMs = AUTO_PEEK_RELEASE_MS_CONFIG.get();
        suppressAutoPeekWhenGunTucked = SUPPRESS_AUTO_PEEK_WHEN_GUN_TUCKED_CONFIG.get();
    }

    public static void saveToSpecAndBake() {
        writeAllToDisk();
        if (SPEC.isLoaded()) {
            try {
                PEEK_IN_DURATION_CONFIG.set(peekInDurationSeconds);
                PEEK_OUT_DURATION_CONFIG.set(peekOutDurationSeconds);
                PEEK_SWITCH_DURATION_MULT_CONFIG.set(peekSwitchDurationMultiplier);
                CURVE_EXPONENT_CONFIG.set(curveExponent);
                VELOCITY_CARRY_OVER_CONFIG.set(velocityCarryOver);
                FRAME_RATE_INDEPENDENT_VISUAL_CONFIG.set(frameRateIndependentVisual);

                LEAN_ANGLE_CONFIG.set(leanAngle);
                THIRD_PERSON_LEAN_ANGLE_CONFIG.set(thirdPersonLeanAngle);
                THIRD_PERSON_CAMERA_ROLL_ENABLED_CONFIG.set(thirdPersonCameraRollEnabled);
                SHOULDER_SURFING_SYNC_ENABLED_CONFIG.set(shoulderSurfingSyncEnabled);
                SHOULDER_SURFING_AIM_POINT_SYNC_CONFIG.set(shoulderSurfingAimPointSync);
                SHOULDER_SURFING_EXTRA_OFFSET_CONFIG.set(shoulderSurfingExtraOffset);
                SHOULDER_SURFING_RETURN_MODE_CONFIG.set(shoulderSurfingReturnMode.id);
                ADS_ROLL_MULTIPLIER_CONFIG.set(adsRollMultiplier);
                CROUCH_ROLL_MULTIPLIER_CONFIG.set(crouchRollMultiplier);
                PRONE_ROLL_MULTIPLIER_CONFIG.set(proneRollMultiplier);
                TACZ_TWEAKS_TILT_GUN_ROLL_MULT_CONFIG.set(taczTweaksTiltGunRollMultiplier);
                CAMERA_ARC_DROP_AMOUNT_CONFIG.set(cameraArcDropAmount);
                PEEK_INPUT_MODE_CONFIG.set(peekInputMode.id);
                HOLD_OVERLAP_PRIORITY_CONFIG.set(holdOverlapPriority.id);
                DUAL_PEEK_RESETS_CONFIG.set(dualPeekResets);
                INPUT_BUFFER_MS_CONFIG.set(inputBufferMs);
                WALL_SAFE_DISPLACEMENT_MODE_CONFIG.set(wallSafeDisplacementMode.id);
                WALL_CLEARANCE_LIMIT_ENABLED_CONFIG.set(wallClearanceLimitEnabled);
                WALL_CLEARANCE_MARGIN_CONFIG.set(wallClearanceMargin);
                WALL_CLEARANCE_HEAD_SWING_REACH_CONFIG.set(wallClearanceHeadSwingReach);
                WALL_CLEARANCE_MIN_THRESHOLD_CONFIG.set(wallClearanceMinThreshold);
                RESET_PEEK_ON_GUI_OPEN_CONFIG.set(resetPeekOnGuiOpen);

                AUTO_PEEK_ENABLED_CONFIG.set(autoPeekEnabled);
                AUTO_PEEK_REQUIRE_AIM_CONFIG.set(autoPeekRequireAim);
                AUTO_PEEK_AIM_THRESHOLD_CONFIG.set(autoPeekAimThreshold);
                AUTO_PEEK_ALLOW_CROUCH_CONFIG.set(autoPeekAllowCrouch);
                AUTO_PEEK_ALLOW_STANDING_CONFIG.set(autoPeekAllowStanding);
                AUTO_PEEK_ALLOW_PRONE_CONFIG.set(autoPeekAllowProne);
                AUTO_PEEK_DETECT_DISTANCE_CONFIG.set(autoPeekDetectDistance);
                AUTO_PEEK_CONFIRM_MS_CONFIG.set(autoPeekConfirmMs);
                AUTO_PEEK_RELEASE_MS_CONFIG.set(autoPeekReleaseMs);
                SUPPRESS_AUTO_PEEK_WHEN_GUN_TUCKED_CONFIG.set(suppressAutoPeekWhenGunTucked);

                SPEC.save();
            } catch (IllegalStateException ignored) {
                // Backing Forge FileConfig was closed or detached; disk TOML is already persisted cleanly.
            }
        }
    }

    private static void writeAllToDisk() {
        Path configPath = getClientConfigPath();
        if (configPath == null) {
            return;
        }
        try {
            Files.createDirectories(configPath.getParent());
            try (CommentedFileConfig file = CommentedFileConfig.builder(configPath).sync().build()) {
                if (Files.exists(configPath)) {
                    file.load();
                }
                file.set("peekInDurationSeconds", peekInDurationSeconds);
                file.set("peekOutDurationSeconds", peekOutDurationSeconds);
                file.set("peekSwitchDurationMultiplier", peekSwitchDurationMultiplier);
                file.set("curveExponent", curveExponent);
                file.set("velocityCarryOver", velocityCarryOver);
                file.set("frameRateIndependentVisual", frameRateIndependentVisual);

                file.set("leanAngle", leanAngle);
                file.set("thirdPersonLeanAngle", thirdPersonLeanAngle);
                file.set("thirdPersonCameraRollEnabled", thirdPersonCameraRollEnabled);
                file.set("shoulderSurfingSyncEnabled", shoulderSurfingSyncEnabled);
                file.set("shoulderSurfingAimPointSync", shoulderSurfingAimPointSync);
                file.set("shoulderSurfingExtraOffset", shoulderSurfingExtraOffset);
                file.set("shoulderSurfingReturnMode", shoulderSurfingReturnMode.id);
                file.set("adsRollMultiplier", adsRollMultiplier);
                file.set("crouchRollMultiplier", crouchRollMultiplier);
                file.set("proneRollMultiplier", proneRollMultiplier);
                file.set("taczTweaksTiltGunRollMultiplier", taczTweaksTiltGunRollMultiplier);
                file.set("cameraArcDropAmount", cameraArcDropAmount);
                file.set("peekInputMode", peekInputMode.id);
                file.set("holdOverlapPriority", holdOverlapPriority.id);
                file.set("dualPeekResets", dualPeekResets);
                file.set("inputBufferMs", inputBufferMs);
                file.set("wallSafeDisplacementMode", wallSafeDisplacementMode.id);
                file.set("wallClearanceLimitEnabled", wallClearanceLimitEnabled);
                file.set("wallClearanceMargin", wallClearanceMargin);
                file.set("wallClearanceHeadSwingReach", wallClearanceHeadSwingReach);
                file.set("wallClearanceMinThreshold", wallClearanceMinThreshold);
                file.set("resetPeekOnGuiOpen", resetPeekOnGuiOpen);

                file.set("autoPeekEnabled", autoPeekEnabled);
                file.set("autoPeekRequireAim", autoPeekRequireAim);
                file.set("autoPeekAimThreshold", autoPeekAimThreshold);
                file.set("autoPeekAllowCrouch", autoPeekAllowCrouch);
                file.set("autoPeekAllowStanding", autoPeekAllowStanding);
                file.set("autoPeekAllowProne", autoPeekAllowProne);
                file.set("autoPeekDetectDistance", autoPeekDetectDistance);
                file.set("autoPeekConfirmMs", autoPeekConfirmMs);
                file.set("autoPeekReleaseMs", autoPeekReleaseMs);
                file.set("suppressAutoPeekWhenGunTucked", suppressAutoPeekWhenGunTucked);
                file.save();
            }
        } catch (Exception ignored) {
        }
    }

    private static Path getClientConfigPath() {
        try {
            return FMLPaths.CONFIGDIR.get().resolve("katuria_tacz_opt").resolve("peek_client.toml");
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static boolean isToggleMode() {
        return peekInputMode == PeekInputMode.TOGGLE;
    }

    public static PeekDynamics.Params buildDynamicsParams(float serverMinDurationSeconds, float weightScale) {
        return new PeekDynamics.Params(
            (float) peekInDurationSeconds,
            (float) peekOutDurationSeconds,
            (float) peekSwitchDurationMultiplier,
            Math.max(0.0F, serverMinDurationSeconds),
            (float) velocityCarryOver,
            (float) curveExponent,
            weightScale
        );
    }

    public static boolean reloadFromDisk() {
        Path configPath = getClientConfigPath();
        if (configPath == null) {
            return false;
        }
        try {
            Files.createDirectories(configPath.getParent());
            try (CommentedFileConfig file = CommentedFileConfig.builder(configPath).sync().build()) {
                if (Files.exists(configPath)) {
                    file.load();
                }
                peekInDurationSeconds = readDouble(file, "peekInDurationSeconds", peekInDurationSeconds, 0.02, 1.50);
                peekOutDurationSeconds = readDouble(file, "peekOutDurationSeconds", peekOutDurationSeconds, 0.02, 1.50);
                peekSwitchDurationMultiplier = readDouble(file, "peekSwitchDurationMultiplier", peekSwitchDurationMultiplier, 0.40, 2.00);
                curveExponent = readDouble(file, "curveExponent", curveExponent, 0.50, 2.00);
                velocityCarryOver = readDouble(file, "velocityCarryOver", velocityCarryOver, 0.0, 1.0);
                frameRateIndependentVisual = readBool(file, "frameRateIndependentVisual", frameRateIndependentVisual);

                leanAngle = readDouble(file, "leanAngle", leanAngle, 0.0, 30.0);
                thirdPersonLeanAngle = readDouble(file, "thirdPersonLeanAngle", thirdPersonLeanAngle, 0.0, 30.0);
                thirdPersonCameraRollEnabled = readBool(file, "thirdPersonCameraRollEnabled", thirdPersonCameraRollEnabled);
                shoulderSurfingSyncEnabled = readBool(file, "shoulderSurfingSyncEnabled", shoulderSurfingSyncEnabled);
                shoulderSurfingAimPointSync = readBool(file, "shoulderSurfingAimPointSync", shoulderSurfingAimPointSync);
                shoulderSurfingExtraOffset = readDouble(file, "shoulderSurfingExtraOffset", shoulderSurfingExtraOffset, 0.0, 1.5);
                shoulderSurfingReturnMode = ShoulderSurfingReturnMode.fromId(
                    readString(file, "shoulderSurfingReturnMode", shoulderSurfingReturnMode.id)
                );
                adsRollMultiplier = readDouble(file, "adsRollMultiplier", adsRollMultiplier, 0.2, 1.5);
                crouchRollMultiplier = readDouble(file, "crouchRollMultiplier", crouchRollMultiplier, 0.2, 1.5);
                proneRollMultiplier = readDouble(file, "proneRollMultiplier", proneRollMultiplier, 0.2, 1.5);
                taczTweaksTiltGunRollMultiplier = readDouble(file, "taczTweaksTiltGunRollMultiplier", taczTweaksTiltGunRollMultiplier, 0.0, 1.5);
                cameraArcDropAmount = readDouble(file, "cameraArcDropAmount", cameraArcDropAmount, 0.0, 0.15);
                peekInputMode = PeekInputMode.fromId(readString(file, "peekInputMode", peekInputMode.id));
                holdOverlapPriority = HoldOverlapPriority.fromId(readString(file, "holdOverlapPriority", holdOverlapPriority.id));
                dualPeekResets = readBool(file, "dualPeekResets", dualPeekResets);
                inputBufferMs = readInt(file, "inputBufferMs", inputBufferMs, 0, 250);
                wallSafeDisplacementMode = WallSafeDisplacementMode.fromId(readString(file, "wallSafeDisplacementMode", wallSafeDisplacementMode.id));
                wallClearanceLimitEnabled = readBool(file, "wallClearanceLimitEnabled", wallClearanceLimitEnabled);
                wallClearanceMargin = readDouble(file, "wallClearanceMargin", wallClearanceMargin, 0.20, 0.45);
                wallClearanceHeadSwingReach = readDouble(file, "wallClearanceHeadSwingReach", wallClearanceHeadSwingReach, 0.05, 0.50);
                wallClearanceMinThreshold = readDouble(file, "wallClearanceMinThreshold", wallClearanceMinThreshold, 0.0, 0.30);
                resetPeekOnGuiOpen = readBool(file, "resetPeekOnGuiOpen", resetPeekOnGuiOpen);

                autoPeekEnabled = readBool(file, "autoPeekEnabled", autoPeekEnabled);
                autoPeekRequireAim = readBool(file, "autoPeekRequireAim", autoPeekRequireAim);
                autoPeekAimThreshold = readDouble(file, "autoPeekAimThreshold", autoPeekAimThreshold, 0.1, 1.0);
                autoPeekAllowCrouch = readBool(file, "autoPeekAllowCrouch", autoPeekAllowCrouch);
                autoPeekAllowStanding = readBool(file, "autoPeekAllowStanding", autoPeekAllowStanding);
                autoPeekAllowProne = readBool(file, "autoPeekAllowProne", autoPeekAllowProne);
                autoPeekDetectDistance = readDouble(file, "autoPeekDetectDistance", autoPeekDetectDistance, 0.4, 2.5);
                autoPeekConfirmMs = readInt(file, "autoPeekConfirmMs", autoPeekConfirmMs, 0, 400);
                autoPeekReleaseMs = readInt(file, "autoPeekReleaseMs", autoPeekReleaseMs, 0, 600);
                suppressAutoPeekWhenGunTucked = readBool(file, "suppressAutoPeekWhenGunTucked", suppressAutoPeekWhenGunTucked);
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

    private static int readInt(CommentedFileConfig file, String key, int fallback, int min, int max) {
        Object raw = file.get(key);
        int value = raw instanceof Number num ? num.intValue() : fallback;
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

    public enum PeekInputMode {
        HOLD("hold"),
        TOGGLE("toggle");

        public final String id;

        PeekInputMode(String id) {
            this.id = id;
        }

        public static PeekInputMode fromId(String id) {
            String normalized = id == null ? HOLD.id : id.toLowerCase(Locale.ROOT);
            for (PeekInputMode value : values()) {
                if (value.id.equals(normalized)) {
                    return value;
                }
            }
            return HOLD;
        }

        public static boolean isValid(String id) {
            if (id == null) {
                return false;
            }
            String normalized = id.toLowerCase(Locale.ROOT);
            for (PeekInputMode value : values()) {
                if (value.id.equals(normalized)) {
                    return true;
                }
            }
            return false;
        }
    }

    public enum HoldOverlapPriority {
        LATEST_KEY("latest_key"),
        RESET_CENTER("reset_center"),
        KEEP_CURRENT("keep_current");

        public final String id;

        HoldOverlapPriority(String id) {
            this.id = id;
        }

        public static HoldOverlapPriority fromId(String id) {
            String normalized = id == null ? LATEST_KEY.id : id.toLowerCase(Locale.ROOT);
            for (HoldOverlapPriority value : values()) {
                if (value.id.equals(normalized)) {
                    return value;
                }
            }
            return LATEST_KEY;
        }

        public static boolean isValid(String id) {
            if (id == null) {
                return false;
            }
            String normalized = id.toLowerCase(Locale.ROOT);
            for (HoldOverlapPriority value : values()) {
                if (value.id.equals(normalized)) {
                    return true;
                }
            }
            return false;
        }
    }

    public enum ShoulderSurfingReturnMode {
        KEEP_SWAPPED_SHOULDER("keep_swapped"),
        RETURN_TO_ORIGINAL_SHOULDER("return_original");

        public final String id;

        ShoulderSurfingReturnMode(String id) {
            this.id = id;
        }

        public static ShoulderSurfingReturnMode fromId(String id) {
            String normalized = id == null ? KEEP_SWAPPED_SHOULDER.id : id.toLowerCase(Locale.ROOT);
            for (ShoulderSurfingReturnMode value : values()) {
                if (value.id.equals(normalized)) {
                    return value;
                }
            }
            return KEEP_SWAPPED_SHOULDER;
        }

        public static boolean isValid(String id) {
            if (id == null) {
                return false;
            }
            String normalized = id.toLowerCase(Locale.ROOT);
            for (ShoulderSurfingReturnMode value : values()) {
                if (value.id.equals(normalized)) {
                    return true;
                }
            }
            return false;
        }
    }

    public enum WallSafeDisplacementMode {
        ANCHORED_RETURN("anchored_return"),
        CAMERA_RELATIVE("camera_relative"),
        LEGACY("legacy");

        public final String id;

        WallSafeDisplacementMode(String id) {
            this.id = id;
        }

        public static WallSafeDisplacementMode fromId(String id) {
            String normalized = id == null ? ANCHORED_RETURN.id : id.toLowerCase(Locale.ROOT);
            for (WallSafeDisplacementMode value : values()) {
                if (value.id.equals(normalized)) {
                    return value;
                }
            }
            return ANCHORED_RETURN;
        }

        public static boolean isValid(String id) {
            if (id == null) {
                return false;
            }
            String normalized = id.toLowerCase(Locale.ROOT);
            for (WallSafeDisplacementMode value : values()) {
                if (value.id.equals(normalized)) {
                    return true;
                }
            }
            return false;
        }
    }
}
