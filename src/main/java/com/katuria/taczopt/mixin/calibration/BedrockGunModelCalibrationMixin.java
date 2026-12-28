package com.katuria.taczopt.mixin.calibration;

import com.katuria.taczopt.calibration.client.AttachmentCalibrationClient;
import com.mojang.blaze3d.vertex.PoseStack;
import com.tacz.guns.client.model.BedrockGunModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Captures the first-person gun root pose matrix during {@link BedrockGunModel#render} so
 * {@link GripLeftHandCalibrationMixin} can shift the rotated left arm strictly along the weapon's
 * true rail/barrel Z axis without vertical or lateral drift.
 */
@Mixin(value = BedrockGunModel.class, remap = false)
public abstract class BedrockGunModelCalibrationMixin {
    @Inject(
            method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;Lnet/minecraft/client/renderer/RenderType;IIFFFFLnet/minecraft/client/renderer/MultiBufferSource;)V",
            at = @At("HEAD")
    )
    private void kteo$captureFirstPersonGunPose(
            PoseStack matrixStack,
            ItemStack gunItem,
            ItemDisplayContext transformType,
            RenderType renderType,
            int light,
            int overlay,
            float red,
            float green,
            float blue,
            float alpha,
            MultiBufferSource bufferSource,
            CallbackInfo ci
    ) {
        if (transformType != null && transformType.firstPerson()) {
            AttachmentCalibrationClient.beginFirstPersonGunRender(matrixStack);
        } else {
            AttachmentCalibrationClient.endFirstPersonGunRender();
        }
    }

    @Inject(
            method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;Lnet/minecraft/client/renderer/RenderType;IIFFFFLnet/minecraft/client/renderer/MultiBufferSource;)V",
            at = @At("RETURN")
    )
    private void kteo$clearFirstPersonGunPose(
            PoseStack matrixStack,
            ItemStack gunItem,
            ItemDisplayContext transformType,
            RenderType renderType,
            int light,
            int overlay,
            float red,
            float green,
            float blue,
            float alpha,
            MultiBufferSource bufferSource,
            CallbackInfo ci
    ) {
        AttachmentCalibrationClient.endFirstPersonGunRender();
    }
}
