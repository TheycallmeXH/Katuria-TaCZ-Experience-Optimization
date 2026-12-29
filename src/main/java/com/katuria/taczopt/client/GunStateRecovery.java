package com.katuria.taczopt.client;

import com.katuria.taczopt.KaturiaTaczOptMod;
import com.mojang.logging.LogUtils;
import com.tacz.guns.api.client.gameplay.IClientPlayerGunOperator;
import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.entity.ReloadState;
import com.tacz.guns.api.entity.ShootResult;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.client.gameplay.LocalPlayerAim;
import com.tacz.guns.client.gameplay.LocalPlayerDataHolder;
import com.tacz.guns.client.input.AimKey;
import com.tacz.guns.client.input.ShootKey;
import com.tacz.guns.util.time.GunTime;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Pose;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.mods.gd656peek.compat.parcool.ParCoolCompat;
import org.mods.gd656peek.compat.tacz.TaczCompat;
import org.slf4j.Logger;

@Mod.EventBusSubscriber(modid = KaturiaTaczOptMod.MOD_ID, value = Dist.CLIENT)
public final class GunStateRecovery {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final GunUpdateGuard GUARD = new GunUpdateGuard();
    private static boolean handUpdated, unsupported, firedThisPress;
    private static int owner = Integer.MIN_VALUE;
    private static int incompleteAimTicks, rejectedTicks;
    private static long lastReport;
    private static ShootResult lastShot;

    private GunStateRecovery() {}

    public static void onTuckUpdate() {
        handUpdated = true;
    }

    public static void onShotResult(ShootResult result) {
        lastShot = result;
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || unsupported) return;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.screen != null || mc.isPaused() || !mc.isWindowActive()
                || !player.isAlive() || player.isSpectator() || !(player.getMainHandItem().getItem() instanceof IGun)) {
            if (owner != Integer.MIN_VALUE) reset();
            return;
        }
        if (owner != player.getId()) {
            reset();
            owner = player.getId();
        }
        try {
            update(player);
        } catch (LinkageError | RuntimeException e) {
            unsupported = true;
            LOGGER.warn("[KTEO] Disabled gun recovery for incompatible client API", e);
        } finally {
            // Do not count a fallback update as a hand render on the next tick.
            handUpdated = false;
            lastShot = null;
        }
    }

    private static void update(LocalPlayer player) {
        Minecraft mc = Minecraft.getInstance();
        float rawTuck = TaczCompat.getRawTaczAdditionsGunTuckProgress();
        if (GUARD.needsTuckUpdate(handUpdated, rawTuck)) {
            TaczCompat.refreshGunTuck(player);
        }
        boolean aim = AimKey.AIM_KEY.isDown();
        boolean shoot = ShootKey.SHOOT_KEY.isDown();
        boolean sprintKey = mc.options.keySprint.isDown();
        Pose pose = player.getPose();
        boolean stationary = GunUpdateGuard.isStationaryPose(pose == Pose.STANDING, pose == Pose.CROUCHING)
                && player.onGround() && !player.isPassenger() && !player.isInWater()
                && player.input.forwardImpulse == 0 && player.input.leftImpulse == 0
                && player.getDeltaMovement().horizontalDistanceSqr() < 1.0E-4;

        var parcool = ParCoolCompat.inspect(player);
        if (GUARD.shouldClearStuckSprint(
                player.isSprinting(),
                stationary,
                player.isCrouching() || pose == Pose.CROUCHING,
                aim,
                shoot,
                sprintKey,
                parcool.fastRunning
        )) {
            player.setSprinting(false);
        }

        var client = IClientPlayerGunOperator.fromLocalPlayer(player);
        var data = client.getDataHolder();
        var op = IGunOperator.fromLivingEntity(player);
        long nowGunMs = GunTime.nowMillis();

        // Sanitize any non-finite float fields that could poison 1P ADS / charge rendering
        if (!Float.isFinite(data.clientAimingProgress)) {
            data.clientAimingProgress = 0.0F;
        }
        if (!Float.isFinite(LocalPlayerDataHolder.oldAimingProgress)) {
            LocalPlayerDataHolder.oldAimingProgress = 0.0F;
        }
        if (!Float.isFinite(data.chargeProgress)) {
            data.chargeProgress = 0.0F;
        }
        float progress = data.clientAimingProgress;

        ReloadState reloadState = op.getSynReloadState();
        boolean synReloading = reloadState != null
                && reloadState.getStateType() != null
                && reloadState.getStateType().isReloading();
        boolean synBolting = op.getSynIsBolting();
        boolean allSyncedIdle = !synReloading
                && !synBolting
                && op.getSynDrawCoolDown() <= 0L
                && op.getSynMeleeCoolDown() <= 0L
                && op.getSynShootCoolDown() <= 0L;

        // Recover orphaned client-only lock flags that can silently block ADS or shooting forever
        boolean recoveredOrphan = false;
        if (GUARD.needsOrphanedReloadStartingClear(data.clientReloadStarting, synReloading, data.clientStateLock)) {
            data.clientReloadStarting = false;
            recoveredOrphan = true;
        }
        if (GUARD.needsOrphanedBoltClear(data.isBolting, synBolting, data.clientStateLock)) {
            data.isBolting = false;
            recoveredOrphan = true;
        }
        if (GUARD.needsStuckShootRecordedClear(
                data.isShootRecorded,
                data.hasPendingShoot(),
                data.clientShootTimestamp,
                nowGunMs
        )) {
            data.isShootRecorded = true;
            recoveredOrphan = true;
        }
        if (GUARD.needsStaleStateLockClear(data.clientStateLock, allSyncedIdle, data.lockTimestamp, nowGunMs)) {
            data.tickStateLock();
            if (data.clientStateLock && (data.lockTimestamp <= 0L || nowGunMs - data.lockTimestamp >= 600L)) {
                data.clientStateLock = false;
                data.lockedCondition = null;
                data.clientReloadStarting = false;
            }
            recoveredOrphan = true;
        }

        boolean stalled = GUARD.needsAimUpdate(data.clientAimingTimestamp, nowGunMs,
                client.isAim(), progress, data.clientStateLock);
        if (stalled && GunTime.shouldTick()) {
            // Never write ADS, reset a lock or replay input. Let TaCZ run its own checks.
            if (data.clientStateLock) data.tickStateLock();
            new LocalPlayerAim(data, player).tickAimingProgress();
        }
        incompleteAimTicks = stationary && aim && (!client.isAim() || progress < 0.99F) ? incompleteAimTicks + 1 : 0;
        firedThisPress = shoot && (firedThisPress || lastShot == ShootResult.SUCCESS);
        rejectedTicks = stationary && shoot && !firedThisPress ? rejectedTicks + 1 : 0;
        boolean timedLock = data.isTimedStateLocked();
        boolean notableShotReject = stationary && lastShot != null
                && lastShot != ShootResult.SUCCESS && lastShot != ShootResult.NO_AMMO
                && (lastShot != ShootResult.COOL_DOWN || timedLock || !data.isShootRecorded);
        if (stalled || recoveredOrphan || incompleteAimTicks == 16 || rejectedTicks == 8
                || notableShotReject
                || (stationary && (aim || shoot) && timedLock)) {
            long now = System.nanoTime();
            if (lastReport != 0 && now - lastReport < 2_000_000_000L) return;
            lastReport = now;
            LOGGER.debug("[KTEO gun] shot={} aimKey={} aim={} ads={} syncedAds={} missedTick={} orphanFix={} lock={} timedLock={} reloadStart={} clientBolt={} shootRec={} sprint={} sprintTime={} crawl={} pose={} ground={} tuck={} draw={} reload={} bolt={} parcool={}/{}/{}",
                    lastShot, aim, client.isAim(), progress, op.getSynAimingProgress(), stalled, recoveredOrphan,
                    data.clientStateLock, timedLock, data.clientReloadStarting, data.isBolting, data.isShootRecorded,
                    player.isSprinting(), op.getSynSprintTime(), client.isCrawl(), pose, player.onGround(),
                    TaczCompat.getRawTaczAdditionsGunTuckProgress(), op.getSynDrawCoolDown(),
                    reloadState != null ? reloadState.getStateType() : null, synBolting,
                    parcool.blockingAction, parcool.fastRunning, parcool.crawling);
        }
    }

    private static void reset() {
        GUARD.reset();
        owner = Integer.MIN_VALUE;
        incompleteAimTicks = rejectedTicks = 0;
        firedThisPress = false;
        lastShot = null;
        handUpdated = false;
    }
}
