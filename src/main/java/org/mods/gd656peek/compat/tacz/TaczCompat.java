package org.mods.gd656peek.compat.tacz;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.loading.FMLEnvironment;

/**
 * Dedicated-server-safe, zero-hard-dependency compatibility layer for TaCZ and its addons
 * (TaCZ Tweaks, TaCZ Additions). Contains zero compile-time references to net.minecraft.client.*.
 */
public final class TaczCompat {
    private static volatile boolean taczClientInit;
    private static boolean taczClientAvailable;
    private static Class<?> localPlayerClass;
    private static Method clientFromLocalPlayerMethod;
    private static Method clientIsAimMethod;
    private static Method clientGetAimingProgressMethod;
    private static Method clientIsCrawlMethod;

    private static volatile boolean taczCommonInit;
    private static boolean taczCommonAvailable;
    private static Method commonFromLivingMethod;
    private static Method commonGetDataHolderMethod;
    private static Field commonIsCrawlingField;

    private static volatile boolean taczTweaksInit;
    private static Method syncedSlideGetShouldSlideMethod;
    private static Method tiltGunIsActiveMethod;

    private static volatile boolean taczAdditionsInit;
    private static Field gunTuckProgressField;
    private static Method tuckTarget, tuckUpdate, syncedGet;
    private static Object tuckEnabled, tuckDistance;

    private TaczCompat() {
    }

    public static boolean isClientAiming(Player player) {
        if (player == null || !ensureClientTacz() || !localPlayerClass.isInstance(player)) {
            return false;
        }
        try {
            Object operator = clientFromLocalPlayerMethod.invoke(null, player);
            return operator != null && Boolean.TRUE.equals(clientIsAimMethod.invoke(operator));
        } catch (ReflectiveOperationException ignored) {
            return false;
        }
    }

    public static float getClientAimingProgress(Player player, float partialTick) {
        if (player == null || !ensureClientTacz() || !localPlayerClass.isInstance(player)) {
            return 0.0F;
        }
        try {
            Object operator = clientFromLocalPlayerMethod.invoke(null, player);
            if (operator == null) {
                return 0.0F;
            }
            if (clientGetAimingProgressMethod != null) {
                Object raw = clientGetAimingProgressMethod.invoke(operator, partialTick);
                if (raw instanceof Float progress && Float.isFinite(progress)) {
                    return Math.max(0.0F, Math.min(1.0F, progress));
                }
            }
            return Boolean.TRUE.equals(clientIsAimMethod.invoke(operator)) ? 1.0F : 0.0F;
        } catch (ReflectiveOperationException ignored) {
            return 0.0F;
        }
    }

    public static boolean isClientCrawling(Player player) {
        if (player == null || !ensureClientTacz() || clientIsCrawlMethod == null || !localPlayerClass.isInstance(player)) {
            return false;
        }
        try {
            Object operator = clientFromLocalPlayerMethod.invoke(null, player);
            return operator != null && Boolean.TRUE.equals(clientIsCrawlMethod.invoke(operator));
        } catch (ReflectiveOperationException ignored) {
            return false;
        }
    }

    public static boolean isCrawling(Player player) {
        if (player == null) {
            return false;
        }
        if (isClientDist() && isClientCrawling(player)) {
            return true;
        }
        if (!ensureCommonTacz()) {
            return false;
        }
        try {
            Object operator = commonFromLivingMethod.invoke(null, player);
            if (operator == null) {
                return false;
            }
            Object holder = commonGetDataHolderMethod.invoke(operator);
            return holder != null && commonIsCrawlingField.getBoolean(holder);
        } catch (ReflectiveOperationException ignored) {
            return false;
        }
    }

    public static boolean isTaczTweaksSliding(Player player) {
        if (player == null || !isClientDist()) {
            return false;
        }
        ensureTaczTweaks();
        if (syncedSlideGetShouldSlideMethod == null || localPlayerClass == null || !localPlayerClass.isInstance(player)) {
            return false;
        }
        try {
            return Boolean.TRUE.equals(syncedSlideGetShouldSlideMethod.invoke(null, player));
        } catch (ReflectiveOperationException ignored) {
            return false;
        }
    }

    public static boolean isTaczTweaksTiltGunActive(Player player) {
        if (player == null || !isClientDist()) {
            return false;
        }
        ensureTaczTweaks();
        if (tiltGunIsActiveMethod == null || localPlayerClass == null || !localPlayerClass.isInstance(player)) {
            return false;
        }
        try {
            return Boolean.TRUE.equals(tiltGunIsActiveMethod.invoke(null, player));
        } catch (ReflectiveOperationException ignored) {
            return false;
        }
    }

    public static float getRawTaczAdditionsGunTuckProgress() {
        if (!isClientDist()) {
            return 0.0F;
        }
        ensureTaczAdditions();
        if (gunTuckProgressField == null) {
            return 0.0F;
        }
        try {
            return gunTuckProgressField.getFloat(null);
        } catch (ReflectiveOperationException ignored) {
            return 0.0F;
        }
    }

    public static float getTaczAdditionsGunTuckProgress() {
        float progress = getRawTaczAdditionsGunTuckProgress();
        return Float.isFinite(progress) ? Math.max(0.0F, Math.min(1.0F, progress)) : 0.0F;
    }

    public static boolean isTaczAdditionsGunTucked() {
        return getTaczAdditionsGunTuckProgress() > 0.25F;
    }

    /** Refresh a stale hand pass with the addon's own collision test and synced settings. */
    public static void refreshGunTuck(Player player) {
        if (!isClientDist()) return;
        ensureTaczAdditions();
        if (gunTuckProgressField != null) {
            try {
                if (!Float.isFinite(gunTuckProgressField.getFloat(null))) {
                    gunTuckProgressField.setFloat(null, 0.0F);
                }
            } catch (ReflectiveOperationException | RuntimeException ignored) {
            }
        }
        if (tuckUpdate == null) return;
        try {
            float target = 0;
            if (Boolean.TRUE.equals(syncedGet.invoke(tuckEnabled))) {
                float distance = ((Number) syncedGet.invoke(tuckDistance)).floatValue();
                if (!(distance > 0) || !Float.isFinite(distance)) return;
                target = (float) tuckTarget.invoke(null, player, 1F, distance);
            }
            if (Float.isFinite(target)) tuckUpdate.invoke(null, target, 0.05F);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            tuckUpdate = null;
            com.mojang.logging.LogUtils.getLogger().warn("[KTEO] Gun tuck refresh unavailable", e);
        }
    }

    private static boolean ensureClientTacz() {
        if (taczClientInit) {
            return taczClientAvailable;
        }
        synchronized (TaczCompat.class) {
            if (taczClientInit) {
                return taczClientAvailable;
            }
            if (isClientDist() && isModLoaded("tacz")) {
                try {
                    localPlayerClass = Class.forName("net.minecraft.client.player.LocalPlayer");
                    Class<?> opClass = Class.forName("com.tacz.guns.api.client.gameplay.IClientPlayerGunOperator");
                    clientFromLocalPlayerMethod = opClass.getMethod("fromLocalPlayer", localPlayerClass);
                    clientIsAimMethod = opClass.getMethod("isAim");
                    try {
                        clientGetAimingProgressMethod = opClass.getMethod("getClientAimingProgress", float.class);
                    } catch (NoSuchMethodException ignored) {
                        clientGetAimingProgressMethod = null;
                    }
                    try {
                        clientIsCrawlMethod = opClass.getMethod("isCrawl");
                    } catch (NoSuchMethodException ignored) {
                        clientIsCrawlMethod = null;
                    }
                    taczClientAvailable = true;
                } catch (ReflectiveOperationException ignored) {
                    taczClientAvailable = false;
                }
            }
            taczClientInit = true;
            return taczClientAvailable;
        }
    }

    private static boolean ensureCommonTacz() {
        if (taczCommonInit) {
            return taczCommonAvailable;
        }
        synchronized (TaczCompat.class) {
            if (taczCommonInit) {
                return taczCommonAvailable;
            }
            if (isModLoaded("tacz")) {
                try {
                    Class<?> opClass = Class.forName("com.tacz.guns.api.entity.IGunOperator");
                    Class<?> holderClass = Class.forName("com.tacz.guns.entity.shooter.ShooterDataHolder");
                    commonFromLivingMethod = opClass.getMethod("fromLivingEntity", LivingEntity.class);
                    commonGetDataHolderMethod = opClass.getMethod("getDataHolder");
                    commonIsCrawlingField = holderClass.getField("isCrawling");
                    taczCommonAvailable = true;
                } catch (ReflectiveOperationException ignored) {
                    taczCommonAvailable = false;
                }
            }
            taczCommonInit = true;
            return taczCommonAvailable;
        }
    }

    private static void ensureTaczTweaks() {
        if (taczTweaksInit) {
            return;
        }
        synchronized (TaczCompat.class) {
            if (taczTweaksInit) {
                return;
            }
            if (isClientDist() && isModLoaded("tacztweaks")) {
                try {
                    if (localPlayerClass == null) {
                        localPlayerClass = Class.forName("net.minecraft.client.player.LocalPlayer");
                    }
                    Class<?> slideClass = Class.forName("me.muksc.tacztweaks.feature.synced_slide.SyncedSlide");
                    syncedSlideGetShouldSlideMethod = slideClass.getMethod("getShouldSlide", localPlayerClass);
                } catch (ReflectiveOperationException ignored) {
                    syncedSlideGetShouldSlideMethod = null;
                }
                try {
                    if (localPlayerClass == null) {
                        localPlayerClass = Class.forName("net.minecraft.client.player.LocalPlayer");
                    }
                    Class<?> tiltClass = Class.forName("me.muksc.tacztweaks.client.input.TiltGunKey");
                    tiltGunIsActiveMethod = tiltClass.getMethod("isActive", localPlayerClass);
                } catch (ReflectiveOperationException ignored) {
                    tiltGunIsActiveMethod = null;
                }
            }
            taczTweaksInit = true;
        }
    }

    private static void ensureTaczAdditions() {
        if (taczAdditionsInit) {
            return;
        }
        synchronized (TaczCompat.class) {
            if (taczAdditionsInit) {
                return;
            }
            if (isClientDist() && isModLoaded("taczadditions")) {
                try {
                    Class<?> tuckClass = Class.forName("com.raiiiden.taczadditions.client.GunTuckHandler");
                    gunTuckProgressField = tuckClass.getField("tuckProgress");
                    Object common = Class.forName("com.raiiiden.taczadditions.config.TacZAdditionsConfig")
                            .getField("COMMON").get(null);
                    tuckEnabled = common.getClass().getField("enableGunTuck").get(common);
                    tuckDistance = common.getClass().getField("tuckDistance").get(common);
                    syncedGet = tuckEnabled.getClass().getMethod("get");
                    tuckTarget = tuckClass.getMethod("calculateTarget", LivingEntity.class, float.class, float.class);
                    tuckUpdate = tuckClass.getMethod("update", float.class, float.class);
                } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
                    // Older versions may only expose the progress field.
                    tuckUpdate = null;
                }
            }
            taczAdditionsInit = true;
        }
    }

    private static boolean isClientDist() {
        try {
            return FMLEnvironment.dist != null && FMLEnvironment.dist.isClient();
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean isModLoaded(String modId) {
        try {
            ModList modList = ModList.get();
            return modList != null && modList.isLoaded(modId);
        } catch (Throwable ignored) {
            return false;
        }
    }
}
