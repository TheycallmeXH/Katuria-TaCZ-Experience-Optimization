package com.katuria.taczopt.mixin.calibration;

import com.katuria.taczopt.calibration.AttachmentCalibrationData;
import com.katuria.taczopt.calibration.CalibrationConfig;
import com.katuria.taczopt.calibration.CalibrationStatModel;
import com.katuria.taczopt.calibration.ScaledParameterizedCache;
import com.tacz.guns.api.GunProperties;
import com.tacz.guns.api.GunProperty;
import com.tacz.guns.api.modifier.ParameterizedCachePair;
import com.tacz.guns.resource.modifier.AttachmentCacheProperty;
import com.tacz.guns.resource.pojo.data.gun.GunData;
import com.tacz.guns.resource.pojo.data.gun.InaccuracyType;
import com.tacz.guns.resource.pojo.data.gun.MoveSpeed;
import it.unimi.dsi.fastutil.Pair;
import java.util.EnumMap;
import java.util.Map;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fml.util.thread.EffectiveSide;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Applies zero-sum experimental rail/buffer-tube calibration stat modifiers to TaCZ's unified
 * {@link AttachmentCacheProperty} cache on both server and client (including live Z-Tweaks stat
 * comparison bars).
 * <p>
 * Dedicated-server-safe: zero client class references.
 */
@Mixin(value = AttachmentCacheProperty.class, remap = false)
public abstract class AttachmentCachePropertyMixin {
    @Shadow
    public abstract <T> T getCache(GunProperty<T> property);

    @Shadow
    public abstract <T> void setCache(GunProperty<T> property, T value);

    @Inject(method = "eval", at = @At("TAIL"))
    private void kteo$applyAttachmentCalibration(ItemStack gunItem, GunData gunData, CallbackInfo ci) {
        if (gunItem == null || gunItem.isEmpty() || !AttachmentCalibrationData.hasAnyNonZero(gunItem)) {
            return;
        }
        boolean isClientSide = EffectiveSide.get().isClient();
        double scale = CalibrationConfig.getEffectiveStatScale(isClientSide);
        if (scale <= 1.0E-5) {
            return;
        }
        CalibrationStatModel.StatMultipliers stats = CalibrationStatModel.evaluate(
                AttachmentCalibrationData.readAllValidated(gunItem),
                scale
        );
        if (stats.isIdentity()) {
            return;
        }

        // 1. ADS time
        if (Math.abs(stats.adsTimeMultiplier() - 1.0F) > 1.0E-5F) {
            Float ads = this.getCache(GunProperties.ADS_TIME);
            if (ads != null && Float.isFinite(ads)) {
                this.setCache(GunProperties.ADS_TIME, Math.max(0.02F, ads * stats.adsTimeMultiplier()));
            }
        }

        // 2. Pitch & Yaw recoil (preserving existing attachment modifiers & scripts)
        if (Math.abs(stats.pitchRecoilMultiplier() - 1.0F) > 1.0E-5F
                || Math.abs(stats.yawRecoilMultiplier() - 1.0F) > 1.0E-5F) {
            ParameterizedCachePair<Float, Float> recoil = this.getCache(GunProperties.RECOIL);
            if (recoil != null && recoil.left() != null && recoil.right() != null) {
                ParameterizedCachePair<Float, Float> scaled = ParameterizedCachePairAccessor.kteo$create(Pair.of(
                        new ScaledParameterizedCache<>(recoil.left(), stats.pitchRecoilMultiplier()),
                        new ScaledParameterizedCache<>(recoil.right(), stats.yawRecoilMultiplier())
                ));
                this.setCache(GunProperties.RECOIL, scaled);
            }
        }

        // 3. Aim & Hipfire inaccuracy
        if (Math.abs(stats.aimInaccuracyMultiplier() - 1.0F) > 1.0E-5F
                || Math.abs(stats.hipInaccuracyMultiplier() - 1.0F) > 1.0E-5F) {
            Map<InaccuracyType, Float> inacc = this.getCache(GunProperties.INACCURACY);
            if (inacc != null && !inacc.isEmpty()) {
                EnumMap<InaccuracyType, Float> updated = new EnumMap<>(InaccuracyType.class);
                for (Map.Entry<InaccuracyType, Float> entry : inacc.entrySet()) {
                    InaccuracyType type = entry.getKey();
                    Float val = entry.getValue();
                    if (type == null || val == null || !Float.isFinite(val)) {
                        continue;
                    }
                    float mult = (type == InaccuracyType.AIM)
                            ? stats.aimInaccuracyMultiplier()
                            : stats.hipInaccuracyMultiplier();
                    updated.put(type, Math.max(0.0F, val * mult));
                }
                this.setCache(GunProperties.INACCURACY, updated);
            }
        }

        // 4. Aim & Base movement speed
        if (Math.abs(stats.aimMoveSpeedAddend()) > 1.0E-5F
                || Math.abs(stats.baseMoveSpeedAddend()) > 1.0E-5F) {
            MoveSpeed ms = this.getCache(GunProperties.MOVE_SPEED);
            if (ms != null) {
                float base = clampMove(ms.getBaseMultiplier() + stats.baseMoveSpeedAddend(), 0.25F, 1.50F);
                float aim = clampMove(ms.getAimMultiplier() + stats.aimMoveSpeedAddend(), 0.10F, 1.50F);
                this.setCache(GunProperties.MOVE_SPEED, new MoveSpeed(base, aim, ms.getReloadMultiplier()));
            }
        }
    }

    private static float clampMove(float value, float min, float max) {
        if (!Float.isFinite(value)) {
            return min;
        }
        return Math.max(min, Math.min(max, value));
    }
}
