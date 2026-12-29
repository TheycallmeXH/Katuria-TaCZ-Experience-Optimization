package com.katuria.taczopt.magcheck;

import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.entity.ReloadState;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.entity.shooter.ShooterDataHolder;
import com.tacz.guns.resource.index.CommonGunIndex;
import com.tacz.guns.resource.pojo.data.gun.Bolt;
import com.tacz.guns.resource.pojo.data.gun.GunData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.lang.reflect.Method;

/**
 * Pure common/server-safe eligibility rules for shoot-interrupting a Magazine Check or active
 * reload without ammo duplication or loss.
 * <p>
 * Dedicated-server-safe: zero Minecraft client imports.
 */
public final class ShootInterruptPolicy {
    private ShootInterruptPolicy() {
    }

    /**
     * Pure predicate: returns {@code true} if the firearm currently holds at least one fireable
     * round (either chambered on a non-open-bolt firearm or inside the magazine).
     */
    public static boolean hasFireableRound(boolean openBolt, boolean bulletInBarrel, int ammoInMag) {
        return (!openBolt && bulletInBarrel) || ammoInMag > 0;
    }

    /**
     * Pure predicate: returns {@code true} when an active reload should be cancelled by a shoot
     * input (both config enabled, reload currently in progress, and a fireable round is present).
     */
    public static boolean canInterruptReloadOnShoot(
            boolean interruptReloadOnShootEnabled,
            boolean isReloading,
            boolean openBolt,
            boolean bulletInBarrel,
            int ammoInMag
    ) {
        return interruptReloadOnShootEnabled
                && isReloading
                && hasFireableRound(openBolt, bulletInBarrel, ammoInMag);
    }

    /**
     * Pure predicate: returns {@code true} when firing should be blocked during an active,
     * non-aborting Magazine Check (i.e. {@code interruptCheckOnShoot == false}).
     */
    public static boolean shouldBlockShootDuringMagCheck(
            boolean magCheckActive,
            boolean magCheckAborting,
            boolean interruptCheckOnShootEnabled
    ) {
        return magCheckActive && !magCheckAborting && !interruptCheckOnShootEnabled;
    }

    /**
     * Inspects a live TaCZ firearm {@link ItemStack} to determine whether it currently has a
     * fireable round (safe to call on both client and dedicated server).
     */
    public static boolean hasFireableRound(@Nullable ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        IGun iGun = IGun.getIGunOrNull(stack);
        if (iGun == null) {
            return false;
        }
        ResourceLocation gunId = iGun.getGunId(stack);
        if (gunId == null) {
            return false;
        }
        CommonGunIndex common = TimelessAPI.getCommonGunIndex(gunId).orElse(null);
        if (common == null || common.getGunData() == null) {
            return false;
        }
        GunData gunData = common.getGunData();
        boolean openBolt = gunData.getBolt() == Bolt.OPEN_BOLT;
        return hasFireableRound(openBolt, iGun.hasBulletInBarrel(stack), iGun.getCurrentAmmoCount(stack));
    }

    /**
     * Common/server helper invoked at TAIL of {@code LivingEntityReload.cancelReload()}.
     * <p>
     * For shell-by-shell scripted guns (M870/Kar98/etc.) TaCZ's Lua {@code interrupt_reload}
     * handles cancellation natively. For standard magazine guns (including {@code xmag_reload_logic.lua}
     * guns that define no {@code interrupt_reload} function), cleanly clears the reload state and
     * cached script data ONLY when a fireable round is already present — guaranteeing zero ammo
     * duplication or loss during both {@code FEEDING} and {@code FINISHING}.
     */
    public static void finishServerMagazineReloadCancel(@Nullable ShooterDataHolder data) {
        if (data == null || data.currentGunItem == null) {
            return;
        }
        if (data.reloadStateType == null || !data.reloadStateType.isReloading()) {
            return;
        }
        ItemStack stack = data.currentGunItem.get();
        if (stack == null || stack.isEmpty()) {
            return;
        }
        IGun iGun = IGun.getIGunOrNull(stack);
        if (iGun == null) {
            return;
        }
        ResourceLocation gunId = iGun.getGunId(stack);
        if (gunId == null) {
            return;
        }
        CommonGunIndex common = TimelessAPI.getCommonGunIndex(gunId).orElse(null);
        if (common == null || common.getGunData() == null) {
            return;
        }
        // If the gun's Lua script implements interrupt_reload (shell-by-shell shotguns/levers),
        // let TaCZ's own interrupt_reload state handle it untouched.
        if (hasLuaInterruptReload(common)) {
            return;
        }
        GunData gunData = common.getGunData();
        boolean openBolt = gunData.getBolt() == Bolt.OPEN_BOLT;
        if (!hasFireableRound(openBolt, iGun.hasBulletInBarrel(stack), iGun.getCurrentAmmoCount(stack))) {
            return;
        }
        data.reloadStateType = ReloadState.StateType.NOT_RELOADING;
        data.reloadTimestamp = -1L;
        clearScriptDataReflective(data);
    }

    private static boolean hasLuaInterruptReload(CommonGunIndex common) {
        try {
            Method getScript = common.getClass().getMethod("getScript");
            Object script = getScript.invoke(common);
            if (script == null) {
                return false;
            }
            Method getMethod = script.getClass().getMethod("get", String.class);
            Object fn = getMethod.invoke(script, "interrupt_reload");
            if (fn == null) {
                return false;
            }
            Method isFunc = fn.getClass().getMethod("isfunction");
            return Boolean.TRUE.equals(isFunc.invoke(fn));
        } catch (Exception ignored) {
            return false;
        }
    }

    private static void clearScriptDataReflective(ShooterDataHolder data) {
        try {
            data.getClass().getField("scriptData").set(data, null);
        } catch (Exception ignored) {
        }
    }
}
