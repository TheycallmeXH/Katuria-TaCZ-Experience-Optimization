package com.txttext.taczlabs.util;

import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.event.common.GunFireEvent;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.api.modifier.ParameterizedCache;
import com.tacz.guns.api.modifier.ParameterizedCachePair;
import com.tacz.guns.resource.modifier.AttachmentCacheProperty;
import com.tacz.guns.resource.modifier.custom.RecoilModifier;
import com.tacz.guns.resource.pojo.data.gun.GunData;
import com.tacz.guns.resource.pojo.data.gun.GunRecoil;
import com.tacz.guns.resource.pojo.data.gun.GunRecoilKeyFrame;
import com.txttext.taczlabs.TaCZLabs;
import com.txttext.taczlabs.config.fileconfig.HudConfig;
import com.txttext.taczlabs.hud.crosshair.CrosshairSpreadSolver;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = TaCZLabs.MODID, value = Dist.CLIENT)
public class CrosshairShootManager {
    public static volatile float currentShootPenalty = 0f;

    public static void reset() {
        currentShootPenalty = 0f;
    }

    /**
     * Subscribes to {@link GunFireEvent} rather than {@code GunShootEvent} so every actually fired
     * shot (including burst rounds and delayed shots) triggers crosshair bloom on the client.
     */
    @SubscribeEvent
    public static void onGunFire(GunFireEvent event) {
        if (!event.getLogicalSide().isClient()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || event.getShooter() != mc.player) {
            return;
        }
        if (!HudConfig.shootingSpread.get()) {
            currentShootPenalty = 0f;
            return;
        }

        ItemStack gunItem = event.getGunItemStack();
        IGun iGun = IGun.getIGunOrNull(gunItem);
        if (iGun == null) {
            return;
        }

        ResourceLocation gunId = iGun.getGunId(gunItem);
        TimelessAPI.getClientGunIndex(gunId).ifPresent(index -> {
            GunData gunData = index.getGunData();
            float rawPitch = 0.8f;
            float rawYaw = 0.25f;

            GunRecoil recoil = gunData.getRecoil();
            if (recoil != null) {
                float extractedPitch = maxKeyFrameMagnitude(recoil.getPitch());
                float extractedYaw = maxKeyFrameMagnitude(recoil.getYaw());
                if (extractedPitch > 0f || extractedYaw > 0f) {
                    rawPitch = extractedPitch;
                    rawYaw = extractedYaw;
                }
            } else if (gunData.getBulletData() != null) {
                rawPitch = Math.max(0.4f, gunData.getBulletData().getDamageAmount() * 0.1f);
            }

            float effectivePitch = rawPitch;
            float effectiveYaw = rawYaw;

            IGunOperator operator = IGunOperator.fromLivingEntity(event.getShooter());
            AttachmentCacheProperty cache = operator.getCacheProperty();
            if (cache != null) {
                try {
                    Object modifierData = cache.getCache(RecoilModifier.ID);
                    if (modifierData instanceof ParameterizedCachePair<?, ?> pair) {
                        // TaCZ 1.2.0: RecoilModifier stores ParameterizedCachePair<Float, Float> (left=pitch, right=yaw)
                        effectivePitch = evalRecoilCache(pair.left(), rawPitch);
                        effectiveYaw = evalRecoilCache(pair.right(), rawYaw);
                    } else if (modifierData instanceof Number n) {
                        float mult = Math.max(0.1f, n.floatValue());
                        effectivePitch = rawPitch * mult;
                        effectiveYaw = rawYaw * mult;
                    }
                } catch (Exception ignored) {
                }
            }

            boolean crawling = event.getShooter().getPose() == Pose.SWIMMING
                    || (operator.getDataHolder() != null && operator.getDataHolder().isCrawling);
            float crawlMult = gunData.getCrawlRecoilMultiplier();

            float kick = CrosshairSpreadSolver.computeShootKick(effectivePitch, effectiveYaw, crawlMult, crawling);
            float nextPenalty = currentShootPenalty + kick;
            float maxPenalty = CrosshairSpreadSolver.computeMaxShootPenalty(HudConfig.maxSpread.get(), kick);
            currentShootPenalty = Math.min(nextPenalty, maxPenalty);
        });
    }

    private static float evalRecoilCache(ParameterizedCache<?> cache, float rawValue) {
        if (cache == null) {
            return rawValue;
        }
        double evaluated = cache.eval(rawValue);
        if (!Double.isFinite(evaluated)) {
            return rawValue;
        }
        return (float) Math.max(0.0, evaluated);
    }

    private static float maxKeyFrameMagnitude(GunRecoilKeyFrame[] frames) {
        if (frames == null || frames.length == 0 || frames[0] == null) {
            return 0f;
        }
        float[] values = frames[0].getValue();
        if (values == null || values.length == 0) {
            return 0f;
        }
        float max = Math.abs(values[0]);
        if (values.length > 1) {
            max = Math.max(max, Math.abs(values[1]));
        }
        return max;
    }
}
