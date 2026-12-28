package com.katuria.taczopt.breath;

import com.katuria.taczopt.GunWeight;
import com.katuria.taczopt.calibration.client.AttachmentCalibrationClient;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.logging.LogUtils;
import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.entity.ReloadState;
import com.tacz.guns.api.item.IGun;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Pose;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.fml.ModList;
import org.mods.gd656peek.client.keybinding.KeyBindings;
import org.mods.gd656peek.compat.parcool.ParCoolCompat;
import org.mods.gd656peek.compat.tacz.TaczCompat;

/**
 * Client-only runtime driving {@link HoldBreathModel} at full monitor frame rate and bridging
 * smooth sway suppression into HandyCam and KTEO's ArmFatigue system.
 */
public final class HoldBreathRuntime {
    private static final float ADS_THRESHOLD = 0.70F;
    private static final HoldBreathModel MODEL = new HoldBreathModel();

    private static long lastFrameNanos = -1L;
    private static boolean prevKeyDown = false;
    private static int prevHurtTime = 0;
    private static boolean pendingKeyPress = false;
    private static boolean pendingDamage = false;

    // Cached zero-dependency handles into HandyCam (resolved lazily only if HandyCam is installed)
    private static boolean handyCamResolved = false;
    private static MethodHandle handyCamZoomScale;
    private static Field crosshairOffsetX;
    private static Field crosshairOffsetY;

    private HoldBreathRuntime() {
    }

    public static void registerClientEvents() {
        MinecraftForge.EVENT_BUS.addListener(HoldBreathRuntime::onClientTick);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, HoldBreathRuntime::onComputeCameraAngles);
        MinecraftForge.EVENT_BUS.addListener(HoldBreathRuntime::onLevelUnload);
        HoldBreathHudOverlay.register();
    }

    public static void reset() {
        MODEL.reset();
        lastFrameNanos = -1L;
        prevKeyDown = false;
        prevHurtTime = 0;
        pendingKeyPress = false;
        pendingDamage = false;
    }

    private static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) {
            reset();
        }
    }

    private static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || !player.isAlive() || !HoldBreathConfig.enabled) {
            reset();
            return;
        }
        if (mc.isPaused()) {
            lastFrameNanos = -1L;
            return;
        }
        boolean keyDown = isHoldBreathKeyDown(mc);
        if (keyDown && !prevKeyDown) {
            pendingKeyPress = true;
        }
        prevKeyDown = keyDown;

        int hurtTime = player.hurtTime;
        if (hurtTime > prevHurtTime) {
            pendingDamage = true;
        }
        prevHurtTime = hurtTime;

        // Also drain any key click buffer so Minecraft's click counter never accumulates stale presses.
        while (KeyBindings.HOLD_BREATH.consumeClick()) {
            if (mc.screen == null) {
                pendingKeyPress = true;
            }
        }
    }

    private static void onComputeCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || event.getCamera().getEntity() != player || !HoldBreathConfig.enabled) {
            return;
        }
        updateFrame(mc, player, (float) event.getPartialTick());

        if (HoldBreathConfig.exhaleGaspStrength > 0.0 && mc.screen == null && !mc.isPaused()) {
            HoldBreathModel.ExhaleAngles gasp = MODEL.sampleExhaleGasp(HoldBreathConfig.exhaleGaspStrength);
            if (gasp != HoldBreathModel.ExhaleAngles.ZERO) {
                event.setPitch(event.getPitch() + gasp.pitch());
                event.setYaw(event.getYaw() + gasp.yaw());
                event.setRoll(event.getRoll() + gasp.roll());
            }
        }
    }

    /**
     * Advances the model at full render frame rate (120Hz-360Hz+) so HandyCam re-centering is silky smooth.
     */
    public static void updateFrame(Minecraft mc, LocalPlayer player, float partialTick) {
        if (mc == null || player == null || !player.isAlive() || !HoldBreathConfig.enabled) {
            reset();
            return;
        }
        if (mc.isPaused()) {
            lastFrameNanos = -1L;
            return;
        }
        long now = System.nanoTime();
        double dt;
        if (lastFrameNanos < 0L) {
            dt = 1.0 / 60.0;
        } else {
            dt = (now - lastFrameNanos) / 1_000_000_000.0;
            if (dt < 0.0002) {
                return;
            }
            if (dt > 0.10) {
                dt = 0.10;
            }
        }
        lastFrameNanos = now;

        boolean keyDown = isHoldBreathKeyDown(mc);
        if (keyDown && !prevKeyDown) {
            pendingKeyPress = true;
        }
        prevKeyDown = keyDown;

        boolean keyJustPressed = pendingKeyPress;
        boolean tookDamage = pendingDamage;
        pendingKeyPress = false;
        pendingDamage = false;

        boolean canHold = evaluateCanHold(mc, player, partialTick);
        HoldBreathModel.Posture posture = detectPosture(player);
        float weight = (player.getMainHandItem().getItem() instanceof IGun)
                ? GunWeight.equipped(player)
                : HoldBreathModel.REFERENCE_WEAPON_WEIGHT;

        HoldBreathModel.Settings settings = HoldBreathConfig.snapshotSettings();
        float calBreathMult = AttachmentCalibrationClient.evaluateClientStats(player.getMainHandItem())
                .holdBreathDurationMultiplier();
        if (Math.abs(calBreathMult - 1.0F) > 1.0E-4F) {
            settings = new HoldBreathModel.Settings(
                    settings.enabled(),
                    settings.toggleMode(),
                    settings.baseDurationSeconds() * calBreathMult,
                    settings.crouchDurationMultiplier(),
                    settings.proneDurationMultiplier(),
                    settings.weightImpact(),
                    settings.engageSeconds(),
                    settings.releaseSeconds(),
                    settings.restCooldownSeconds(),
                    settings.minRestCooldownSeconds(),
                    settings.recoverySeconds(),
                    settings.minResumeFraction(),
                    settings.cancelOnDamage(),
                    settings.exhaleGaspStrength()
            );
        }

        MODEL.step(
                dt,
                new HoldBreathModel.Input(keyDown, keyJustPressed, canHold, tookDamage, posture, weight),
                settings
        );
    }

    private static boolean evaluateCanHold(Minecraft mc, LocalPlayer player, float partialTick) {
        if (mc.screen != null || mc.isPaused() || mc.getCameraEntity() != player) {
            return false;
        }
        if (!player.isAlive() || player.isSpectator() || !player.onGround() || player.isPassenger()
                || player.isSwimming() || player.isInWater() || player.isFallFlying() || player.isSprinting()) {
            return false;
        }
        if (!(player.getMainHandItem().getItem() instanceof IGun)) {
            return false;
        }
        if (ParCoolCompat.shouldSuppressFirstToThirdGunReplay(player)) {
            return false;
        }
        if (HoldBreathConfig.requireAds) {
            float aimProgress = TaczCompat.getClientAimingProgress(player, partialTick);
            if (aimProgress < ADS_THRESHOLD) {
                return false;
            }
        }
        try {
            IGunOperator operator = IGunOperator.fromLivingEntity(player);
            if (operator != null) {
                ReloadState reloadState = operator.getSynReloadState();
                if (reloadState != null && reloadState.getStateType().isReloading()) {
                    return false;
                }
                if (operator.getSynMeleeCoolDown() > 0L) {
                    return false;
                }
            }
        } catch (RuntimeException | LinkageError ignored) {
        }
        return true;
    }

    private static boolean isHoldBreathKeyDown(Minecraft mc) {
        if (mc == null || mc.screen != null) {
            return false;
        }
        if (KeyBindings.HOLD_BREATH.isDown()) {
            return true;
        }
        if (KeyBindings.HOLD_BREATH.isUnbound()) {
            return false;
        }
        InputConstants.Key key = KeyBindings.HOLD_BREATH.getKey();
        if (key.getType() == InputConstants.Type.KEYSYM && key.getValue() != InputConstants.UNKNOWN.getValue()) {
            return InputConstants.isKeyDown(mc.getWindow().getWindow(), key.getValue());
        }
        return false;
    }

    private static HoldBreathModel.Posture detectPosture(LocalPlayer player) {
        if (TaczCompat.isClientCrawling(player)
                || (player.getPose() == Pose.SWIMMING && !player.isInWater())) {
            return HoldBreathModel.Posture.PRONE;
        }
        if (player.isCrouching() || player.getPose() == Pose.CROUCHING) {
            return HoldBreathModel.Posture.CROUCHING;
        }
        return HoldBreathModel.Posture.STANDING;
    }

    public static float getSteadiness() {
        return HoldBreathConfig.enabled ? MODEL.getSteadiness() : 0.0F;
    }

    public static float getHandyCamSuppression() {
        return getSteadiness();
    }

    public static boolean isHolding() {
        return HoldBreathConfig.enabled && MODEL.isHolding();
    }

    public static HoldBreathModel.Phase getPhase() {
        return MODEL.getPhase();
    }

    public static float getBreathFraction() {
        return MODEL.getBreathFraction();
    }

    public static float getCooldownFraction() {
        return MODEL.getCooldownFraction();
    }

    public static float getCooldownRemainingSeconds() {
        return MODEL.getCooldownRemainingSeconds();
    }

    public static float getHudAlpha() {
        return HoldBreathConfig.enabled ? MODEL.getHudAlpha() : 0.0F;
    }

    /**
     * Called by {@code HandyCamShakeCompatMixin} redirecting {@code ZoomCompensation.shakeScale()} inside
     * {@code CameraShakeSystem.computeFrame}. Returns the original HandyCam zoom scale multiplied by
     * {@code (1 - steadiness)} so all HandyCam camera offsets smoothly converge to zero (re-centered),
     * and optionally scales HandyCam's mouse-lead crosshair offset by the same factor.
     */
    public static float applyHandyCamZoomScale() {
        resolveHandyCamHandles();
        float originalZoom = 1.0F;
        if (handyCamZoomScale != null) {
            try {
                originalZoom = (float) handyCamZoomScale.invokeExact();
                if (!Float.isFinite(originalZoom)) {
                    originalZoom = 1.0F;
                }
            } catch (Throwable t) {
                if (t instanceof VirtualMachineError err) throw err;
                if (t instanceof ThreadDeath td) throw td;
                handyCamZoomScale = null;
            }
        }
        if (!HoldBreathConfig.enabled) {
            return originalZoom;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            updateFrame(mc, mc.player, mc.getFrameTime());
        }
        float suppression = getHandyCamSuppression();
        if (suppression <= 1e-5F) {
            return originalZoom;
        }
        float remaining = Math.max(0.0F, 1.0F - suppression);
        if (HoldBreathConfig.suppressHandyCamCrosshairSway
                && crosshairOffsetX != null && crosshairOffsetY != null) {
            try {
                float ox = crosshairOffsetX.getFloat(null);
                float oy = crosshairOffsetY.getFloat(null);
                if (Float.isFinite(ox)) {
                    crosshairOffsetX.setFloat(null, ox * remaining);
                }
                if (Float.isFinite(oy)) {
                    crosshairOffsetY.setFloat(null, oy * remaining);
                }
            } catch (IllegalAccessException | RuntimeException ignored) {
                crosshairOffsetX = null;
                crosshairOffsetY = null;
            }
        }
        return originalZoom * remaining;
    }

    private static void resolveHandyCamHandles() {
        if (handyCamResolved) {
            return;
        }
        handyCamResolved = true;
        if (!ModList.get().isLoaded("handycam")) {
            return;
        }
        try {
            var lookup = MethodHandles.publicLookup();
            Class<?> zoomClass = Class.forName("dev.vercim.handycam.camera.ZoomCompensation");
            handyCamZoomScale = lookup.findStatic(zoomClass, "shakeScale", MethodType.methodType(float.class));
            Class<?> crosshairClass = Class.forName("dev.vercim.handycam.camera.CrosshairSwaySystem");
            crosshairOffsetX = crosshairClass.getField("offsetX");
            crosshairOffsetY = crosshairClass.getField("offsetY");
        } catch (Throwable t) {
            if (t instanceof VirtualMachineError err) throw err;
            if (t instanceof ThreadDeath td) throw td;
            LogUtils.getLogger().warn("[KTEO] Failed to resolve HandyCam reflection handles for Hold Breath", t);
        }
    }
}
