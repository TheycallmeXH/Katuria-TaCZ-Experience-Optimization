package com.katuria.taczopt.calibration;

import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.fml.event.config.ModConfigEvent;

/**
 * Common (server) and client configuration specs for the experimental Attachment Rail &amp;
 * AR Buffer-Tube Calibration system.
 * <p>
 * Dedicated-server-safe: zero client class references.
 */
public final class CalibrationConfig {
    // ---- Common / Server spec (config/katuria_tacz_opt/calibration_server.toml)
    private static final ForgeConfigSpec.Builder COMMON_BUILDER = new ForgeConfigSpec.Builder();
    public static final ForgeConfigSpec.BooleanValue SERVER_ALLOW_CALIBRATION_CONFIG;
    public static final ForgeConfigSpec.DoubleValue SERVER_STAT_SCALE_CONFIG;
    public static final ForgeConfigSpec COMMON_SPEC;

    // ---- Client spec (config/katuria_tacz_opt/calibration_client.toml)
    private static final ForgeConfigSpec.Builder CLIENT_BUILDER = new ForgeConfigSpec.Builder();
    public static final ForgeConfigSpec.BooleanValue CLIENT_ENABLED_CONFIG;
    public static final ForgeConfigSpec.BooleanValue SNAP_TO_NOTCHES_CONFIG;
    public static final ForgeConfigSpec.BooleanValue GRIP_LEFT_HAND_FOLLOW_CONFIG;
    public static final ForgeConfigSpec.DoubleValue GRIP_LEFT_HAND_FOLLOW_STRENGTH_CONFIG;
    public static final ForgeConfigSpec CLIENT_SPEC;

    static {
        COMMON_BUILDER.push("attachment_calibration_server");
        SERVER_ALLOW_CALIBRATION_CONFIG = COMMON_BUILDER
                .comment("[Experimental] Allow players on this server to slide grips, AR buffer-tube stocks, and scopes along rails.")
                .define("allowAttachmentCalibration", true);
        SERVER_STAT_SCALE_CONFIG = COMMON_BUILDER
                .comment("[Experimental] Global multiplier on COD/Delta Force style stat trade-offs from rail calibration (0.0 = cosmetic only, 1.0 = default).")
                .defineInRange("calibrationStatScale", 1.0, 0.0, 2.0);
        COMMON_BUILDER.pop();
        COMMON_SPEC = COMMON_BUILDER.build();

        CLIENT_BUILDER.push("attachment_calibration_client");
        CLIENT_ENABLED_CONFIG = CLIENT_BUILDER
                .comment("[Experimental] Enable rail & AR buffer-tube attachment calibration UI, visual sliding, and stat tuning. Disabling safely falls back to stock TaCZ behavior.")
                .define("enabled", true);
        SNAP_TO_NOTCHES_CONFIG = CLIENT_BUILDER
                .comment("Snap slider to Picatinny rail notches (0.5u) or 6 AR buffer-tube stops by default (holding Shift always toggles snapping).")
                .define("snapToNotches", false);
        GRIP_LEFT_HAND_FOLLOW_CONFIG = CLIENT_BUILDER
                .comment("Smoothly shift the left hand in 1st/3rd person to follow a slid foregrip during idle/aim/fire (auto-zeros during reload/bolt/draw).")
                .define("gripLeftHandFollow", true);
        GRIP_LEFT_HAND_FOLLOW_STRENGTH_CONFIG = CLIENT_BUILDER
                .comment("Strength of left-hand Z follow when a foregrip is slid along the handguard rail.")
                .defineInRange("gripLeftHandFollowStrength", 0.85, 0.0, 1.0);
        CLIENT_BUILDER.pop();
        CLIENT_SPEC = CLIENT_BUILDER.build();
    }

    // Baked server/common fields
    public static volatile boolean serverAllowCalibration = true;
    public static volatile double serverStatScale = 1.0;

    // Baked client fields
    public static volatile boolean clientEnabled = true;
    public static volatile boolean snapToNotches = false;
    public static volatile boolean gripLeftHandFollow = true;
    public static volatile double gripLeftHandFollowStrength = 0.85;

    // Client-side synced server policy (defaults to local common config in singleplayer)
    private static volatile boolean syncedServerAllowed = true;
    private static volatile double syncedServerStatScale = 1.0;
    private static volatile boolean remotePolicyReceived = false;

    private CalibrationConfig() {
    }

    public static void onConfigLoadOrReload(ModConfigEvent event) {
        if (event.getConfig().getSpec() == COMMON_SPEC) {
            bakeCommon();
        } else if (event.getConfig().getSpec() == CLIENT_SPEC) {
            bakeClient();
        }
    }

    public static void bakeCommon() {
        if (!COMMON_SPEC.isLoaded()) {
            return;
        }
        serverAllowCalibration = SERVER_ALLOW_CALIBRATION_CONFIG.get();
        serverStatScale = clamp(SERVER_STAT_SCALE_CONFIG.get(), 0.0, 2.0);
        if (!remotePolicyReceived) {
            syncedServerAllowed = serverAllowCalibration;
            syncedServerStatScale = serverStatScale;
        }
    }

    public static void bakeClient() {
        if (!CLIENT_SPEC.isLoaded()) {
            return;
        }
        clientEnabled = CLIENT_ENABLED_CONFIG.get();
        snapToNotches = SNAP_TO_NOTCHES_CONFIG.get();
        gripLeftHandFollow = GRIP_LEFT_HAND_FOLLOW_CONFIG.get();
        gripLeftHandFollowStrength = clamp(GRIP_LEFT_HAND_FOLLOW_STRENGTH_CONFIG.get(), 0.0, 1.0);
    }

    public static void saveCommonToSpecAndBake() {
        if (!COMMON_SPEC.isLoaded()) {
            return;
        }
        SERVER_ALLOW_CALIBRATION_CONFIG.set(serverAllowCalibration);
        SERVER_STAT_SCALE_CONFIG.set(clamp(serverStatScale, 0.0, 2.0));
        try {
            COMMON_SPEC.save();
        } catch (IllegalStateException ignored) {
        }
        bakeCommon();
    }

    public static void saveClientToSpecAndBake() {
        if (!CLIENT_SPEC.isLoaded()) {
            return;
        }
        CLIENT_ENABLED_CONFIG.set(clientEnabled);
        SNAP_TO_NOTCHES_CONFIG.set(snapToNotches);
        GRIP_LEFT_HAND_FOLLOW_CONFIG.set(gripLeftHandFollow);
        GRIP_LEFT_HAND_FOLLOW_STRENGTH_CONFIG.set(clamp(gripLeftHandFollowStrength, 0.0, 1.0));
        try {
            CLIENT_SPEC.save();
        } catch (IllegalStateException ignored) {
        }
        bakeClient();
    }

    public static void applySyncedServerPolicy(boolean allowed, double statScale) {
        syncedServerAllowed = allowed;
        syncedServerStatScale = clamp(statScale, 0.0, 2.0);
        remotePolicyReceived = true;
    }

    public static void resetSyncedServerPolicy() {
        remotePolicyReceived = false;
        syncedServerAllowed = serverAllowCalibration;
        syncedServerStatScale = serverStatScale;
    }

    public static boolean isClientServerAllowed() {
        return remotePolicyReceived ? syncedServerAllowed : serverAllowCalibration;
    }

    public static double getEffectiveStatScale(boolean isClientSide) {
        if (isClientSide) {
            if (!clientEnabled || !isClientServerAllowed()) {
                return 0.0;
            }
            return remotePolicyReceived ? syncedServerStatScale : serverStatScale;
        }
        return serverAllowCalibration ? serverStatScale : 0.0;
    }

    public static boolean isClientFeatureActive() {
        return clientEnabled && isClientServerAllowed();
    }

    private static double clamp(double value, double min, double max) {
        if (!Double.isFinite(value)) {
            return min;
        }
        return Math.max(min, Math.min(max, value));
    }
}
