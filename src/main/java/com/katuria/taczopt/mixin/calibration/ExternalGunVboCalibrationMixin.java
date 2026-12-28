package com.katuria.taczopt.mixin.calibration;

import com.katuria.taczopt.calibration.AttachmentCalibrationData;
import com.katuria.taczopt.calibration.CalibrationConfig;
import com.mojang.blaze3d.vertex.PoseStack;
import com.tacz.guns.client.renderer.item.ExternalGunItemVboRenderer;
import com.tacz.guns.client.renderer.item.StaticGunRenderResult;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Falls back cleanly from TaCZ 1.2.0's static external VBO cache when a gun has active non-zero
 * attachment rail/stock calibration so third-person, ground, and item-frame renders reflect the
 * exact slid positions without polluting or bloating the VBO cache.
 */
@Mixin(value = ExternalGunItemVboRenderer.class, remap = false)
public abstract class ExternalGunVboCalibrationMixin {
    @Inject(method = "tryRender", at = @At("HEAD"), cancellable = true)
    private static void kteo$bypassStaticVboWhenCalibrated(
            ItemStack gunStack,
            ItemDisplayContext displayContext,
            boolean isLod,
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight,
            int packedOverlay,
            CallbackInfoReturnable<StaticGunRenderResult> cir
    ) {
        if (CalibrationConfig.isClientFeatureActive() && AttachmentCalibrationData.hasAnyNonZero(gunStack)) {
            cir.setReturnValue(StaticGunRenderResult.UNSUPPORTED);
        }
    }
}
