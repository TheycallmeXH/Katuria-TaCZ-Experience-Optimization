package com.txttext.taczlabs.event;

import com.tacz.guns.api.event.common.EntityHurtByGunEvent;
import com.tacz.guns.api.event.common.EntityKillByGunEvent;
import com.txttext.taczlabs.TaCZLabs;
import com.txttext.taczlabs.compat.xbob.CrosshairTransformResolver;
import com.txttext.taczlabs.hud.crosshair.CrosshairRender;
import com.txttext.taczlabs.hud.indicator.AdsSightTracker;
import com.txttext.taczlabs.hud.indicator.IndicatorStateManager;
import com.txttext.taczlabs.hud.indicator.ThirdPersonHitTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.LogicalSide;
import net.minecraftforge.fml.common.Mod;

/**
 * Listens to TaCZ client hit/kill events, world camera matrices, and session lifecycle
 * to drive the hit/kill indicator state and third-person 3D impact projection cleanly.
 */
@Mod.EventBusSubscriber(modid = TaCZLabs.MODID, value = Dist.CLIENT)
public final class TaCZIndicatorEventHandler {
    private TaCZIndicatorEventHandler() {
    }

    @SubscribeEvent
    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_SKY) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.options == null || mc.options.getCameraType().isFirstPerson()) {
            ThirdPersonHitTracker.clearCameraSnapshot();
            return;
        }
        ThirdPersonHitTracker.captureCamera(
                event.getCamera().getPosition(),
                event.getPoseStack().last().pose(),
                event.getProjectionMatrix()
        );
    }

    @SubscribeEvent
    public static void onEntityHurtByGun(EntityHurtByGunEvent.Post event) {
        if (event.getLogicalSide() != LogicalSide.CLIENT) {
            return;
        }
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || !player.equals(event.getAttacker())) {
            return;
        }
        Entity hurt = event.getHurtEntity();
        if (hurt == null) {
            return;
        }
        long nowMs = System.currentTimeMillis();
        ThirdPersonHitTracker.recordHitImpact(player, hurt, event.getBullet(), event.isHeadShot(), nowMs);
        IndicatorStateManager.getInstance().recordTaCZHit(
                hurt.getId(),
                event.isHeadShot(),
                nowMs
        );
    }

    @SubscribeEvent
    public static void onEntityKillByGun(EntityKillByGunEvent event) {
        if (event.getLogicalSide() != LogicalSide.CLIENT) {
            return;
        }
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || !player.equals(event.getAttacker())) {
            return;
        }
        Entity killed = event.getKilledEntity();
        int entityId = killed != null ? killed.getId() : -1;
        long nowMs = System.currentTimeMillis();
        if (killed != null) {
            ThirdPersonHitTracker.recordKillImpact(player, killed, event.getBullet(), event.isHeadShot(), nowMs);
        }
        IndicatorStateManager.getInstance().recordTaCZKill(
                entityId,
                event.isHeadShot(),
                nowMs
        );
    }

    @SubscribeEvent
    public static void onClientLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        IndicatorStateManager.getInstance().reset();
        AdsSightTracker.reset();
        ThirdPersonHitTracker.reset();
        CrosshairRender.resetState();
        CrosshairTransformResolver.clearExternalSnapshot();
    }
}
