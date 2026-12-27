package com.txttext.taczlabs.hud.crosshair;

import com.tacz.guns.api.client.gameplay.IClientPlayerGunOperator;
import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.client.resource.index.ClientGunIndex;
import com.tacz.guns.resource.modifier.AttachmentCacheProperty;
import com.tacz.guns.resource.modifier.custom.InaccuracyModifier;
import com.tacz.guns.resource.pojo.data.gun.GunData;
import com.tacz.guns.resource.pojo.data.gun.InaccuracyType;
import com.txttext.taczlabs.compat.xbob.CrosshairTransformResolver;
import com.txttext.taczlabs.config.fileconfig.CompatConfig;
import com.txttext.taczlabs.hud.crosshair.crosshairs.AbstractCrosshair;
import com.txttext.taczlabs.hud.crosshair.crosshairs.ArcCrosshair;
import com.txttext.taczlabs.hud.crosshair.crosshairs.Crosshair;
import com.txttext.taczlabs.hud.crosshair.crosshairs.PointCrosshair;
import com.txttext.taczlabs.hud.crosshair.crosshairs.RectCrosshair;
import com.txttext.taczlabs.hud.crosshair.crosshairs.RightAngleCrosshair;
import com.txttext.taczlabs.hud.crosshair.crosshairs.RulerCrosshair;
import com.txttext.taczlabs.hud.render.CrosshairBatch;
import com.txttext.taczlabs.util.CrosshairShootManager;
import com.txttext.taczlabs.util.DeltaTime;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;

import java.util.EnumMap;
import java.util.Map;

import static com.txttext.taczlabs.config.fileconfig.HudConfig.*;

/**
 * Dynamic crosshair spread solver and batched renderer.
 * Drives real-time spread from TaCZ 1.2.0's live attachment-modified inaccuracy map,
 * smooth client ADS progress, movement kinematics, and asymmetric shooting bloom.
 */
public class CrosshairRender {
    private static final float LIE_GUN_SPREAD = 0.5f;
    private static final float SNEAK_GUN_SPREAD = 0.7f;

    private static final DeltaTime DELTA_TIME = new DeltaTime();
    private static final CrosshairSpreadSolver.SpreadAnimator SPREAD_ANIMATOR = new CrosshairSpreadSolver.SpreadAnimator();
    private static final EnumMap<CrosshairType, AbstractCrosshair> CROSSHAIR_CACHE = new EnumMap<>(CrosshairType.class);

    private static float currentVisualSpread = 5f;
    private static ResourceLocation lastHeldGunId = null;

    static {
        CROSSHAIR_CACHE.put(CrosshairType.CROSSHAIR, new Crosshair());
        CROSSHAIR_CACHE.put(CrosshairType.RECT, new RectCrosshair());
        CROSSHAIR_CACHE.put(CrosshairType.RIGHT_ANGLE, new RightAngleCrosshair());
        CROSSHAIR_CACHE.put(CrosshairType.ARC, new ArcCrosshair());
        CROSSHAIR_CACHE.put(CrosshairType.RULER, new RulerCrosshair());
        CROSSHAIR_CACHE.put(CrosshairType.POINT, new PointCrosshair());
    }

    public enum SpreadType {
        REAL,
        VIRTUAL,
        SPEED
    }

    public static void renderCrosshair(
            GuiGraphics graphics,
            CrosshairType type,
            float x,
            float y,
            ClientGunIndex gunIndex,
            LocalPlayer player,
            float alphaMultiplier
    ) {
        if (alphaMultiplier <= 0.005f) {
            return;
        }

        // Reset stale recoil/spread when switching firearms
        ItemStack mainHand = player.getMainHandItem();
        IGun iGun = IGun.getIGunOrNull(mainHand);
        ResourceLocation gunId = iGun != null ? iGun.getGunId(mainHand) : null;
        if (gunId != null && !gunId.equals(lastHeldGunId)) {
            lastHeldGunId = gunId;
            CrosshairShootManager.reset();
            SPREAD_ANIMATOR.reset(getRadius(type));
        }

        AbstractCrosshair crosshair = CROSSHAIR_CACHE.getOrDefault(type, CROSSHAIR_CACHE.get(CrosshairType.CROSSHAIR));
        float spread = type == CrosshairType.POINT
                ? 0f
                : Math.max(getSpread(type, gunIndex, player), crosshair.getMinRadius());
        currentVisualSpread = spread;

        Matrix4f renderMatrix = CrosshairTransformResolver.resolve(
                graphics.pose().last().pose(),
                x,
                y,
                CompatConfig.bobbingFollowMode.get(),
                CompatConfig.bobbingFollowIntensity.get().floatValue()
        );

        try (CrosshairBatch batch = CrosshairBatch.begin(renderMatrix)) {
            crosshair.render(batch, x, y, spread, alphaMultiplier);
        }
    }

    public static void resetState() {
        currentVisualSpread = 5f;
        lastHeldGunId = null;
        DELTA_TIME.reset();
        SPREAD_ANIMATOR.clear();
        CrosshairShootManager.reset();
    }

    public static float getCurrentVisualSpread() {
        return currentVisualSpread;
    }

    private static float getSpread(CrosshairType type, ClientGunIndex gunIndex, LocalPlayer player) {
        return switch (spreadTypes.get()) {
            case REAL -> getRealSpread(type, gunIndex, player);
            case VIRTUAL -> getVirtualSpread(type, player);
            case SPEED -> getSpeedSpread(type, player);
        };
    }

    public static float getRealSpread(CrosshairType type, ClientGunIndex gunIndex, LocalPlayer player) {
        IGunOperator operator = IGunOperator.fromLivingEntity(player);
        AttachmentCacheProperty cacheProperty = operator.getCacheProperty();
        GunData gunData = gunIndex.getGunData();

        float liveStand = safeGunInaccuracy(gunData, InaccuracyType.STAND, 5.0f);
        float liveMove = safeGunInaccuracy(gunData, InaccuracyType.MOVE, 5.75f);
        float liveSneak = safeGunInaccuracy(gunData, InaccuracyType.SNEAK, 3.5f);
        float liveLie = safeGunInaccuracy(gunData, InaccuracyType.LIE, 2.5f);
        float liveAim = safeGunInaccuracy(gunData, InaccuracyType.AIM, 0.15f);

        if (cacheProperty != null) {
            Map<InaccuracyType, Float> liveInaccuracyMap = cacheProperty.getCache(InaccuracyModifier.ID);
            if (liveInaccuracyMap != null) {
                liveStand = liveInaccuracyMap.getOrDefault(InaccuracyType.STAND, liveStand);
                liveMove = liveInaccuracyMap.getOrDefault(InaccuracyType.MOVE, liveMove);
                liveSneak = liveInaccuracyMap.getOrDefault(InaccuracyType.SNEAK, liveSneak);
                liveLie = liveInaccuracyMap.getOrDefault(InaccuracyType.LIE, liveLie);
                liveAim = liveInaccuracyMap.getOrDefault(InaccuracyType.AIM, liveAim);
            }
        }

        float horizontalSpeed = (float) player.getDeltaMovement().horizontalDistance();
        boolean onGround = player.onGround();
        boolean sprinting = player.isSprinting() || operator.getSynSprintTime() > 0.05f;
        boolean crawling = player.getPose() == Pose.SWIMMING
                || (operator.getDataHolder() != null && operator.getDataHolder().isCrawling);
        boolean crouching = player.isCrouching();

        float aimProgress = IClientPlayerGunOperator.fromLocalPlayer(player)
                .getClientAimingProgress(Minecraft.getInstance().getFrameTime());

        float defaultRadius = getRadius(type);
        float baseSpread = CrosshairSpreadSolver.computeRealBaseSpread(
                defaultRadius,
                liveStand,
                liveMove,
                liveSneak,
                liveLie,
                liveAim,
                horizontalSpeed,
                onGround,
                sprinting,
                crouching,
                crawling,
                aimProgress,
                maxSpread.get()
        );

        return updateAndAnimateSpread(baseSpread, defaultRadius);
    }

    private static float getVirtualSpread(CrosshairType type, LocalPlayer player) {
        InaccuracyType playerStatus = InaccuracyType.getInaccuracyType(player);
        float status = switch (playerStatus) {
            case SNEAK -> SNEAK_GUN_SPREAD;
            case LIE -> LIE_GUN_SPREAD;
            default -> 1f;
        };
        float speedFactor = !player.onGround() ? 2.4f : (isMoving(player) ? 2.0f : 1.0f);
        float radius = getRadius(type);
        float baseSpread = radius * status * speedFactor;
        return updateAndAnimateSpread(baseSpread, radius);
    }

    private static float getSpeedSpread(CrosshairType type, LocalPlayer player) {
        InaccuracyType playerStatus = InaccuracyType.getInaccuracyType(player);
        float status = switch (playerStatus) {
            case SNEAK -> SNEAK_GUN_SPREAD;
            case LIE -> LIE_GUN_SPREAD;
            default -> 1f;
        };
        float speed = (float) player.getDeltaMovement().horizontalDistance();
        float speedFactor = Mth.clamp(speed, 0f, 1f) * 80f;
        float radius = getRadius(type);
        float baseSpread = radius * status + speedFactor;
        return updateAndAnimateSpread(baseSpread, radius);
    }

    private static boolean isMoving(LocalPlayer player) {
        return player.getDeltaMovement().horizontalDistance() > CrosshairSpreadSolver.MOVE_SPEED_DEADZONE;
    }

    private static float updateAndAnimateSpread(float baseSpread, float radius) {
        float dt = DELTA_TIME.updateTimeAndGetDeltaSec();
        float smoothing = animSpeed.get();
        int maxAllowed = maxSpread.get();

        float fireSpread = CrosshairShootManager.currentShootPenalty;
        float visualSpread = SPREAD_ANIMATOR.step(baseSpread, fireSpread, radius, maxAllowed, smoothing, dt);

        // Frame-rate-independent bloom decay (slower than visual snap so single shots & sprays stay clear)
        CrosshairShootManager.currentShootPenalty =
                CrosshairSpreadSolver.SpreadAnimator.decayShootPenalty(fireSpread, smoothing, dt);
        return visualSpread;
    }

    private static float safeGunInaccuracy(GunData gunData, InaccuracyType type, float fallback) {
        if (gunData == null) {
            return fallback;
        }
        try {
            float value = gunData.getInaccuracy(type);
            return Float.isFinite(value) ? value : fallback;
        } catch (Exception ignored) {
            return fallback;
        }
    }

    private static float getRadius(CrosshairType type) {
        return switch (type) {
            case CROSSHAIR -> (float) crosshairRadius.get();
            case RECT -> (float) rectCrosshairRadius.get();
            case RIGHT_ANGLE -> (float) rightAngleCrosshairRadius.get();
            case ARC -> (float) arcCrosshairRadius.get();
            case RULER -> 2.0f;
            default -> (float) crosshairRadius.get();
        };
    }
}
