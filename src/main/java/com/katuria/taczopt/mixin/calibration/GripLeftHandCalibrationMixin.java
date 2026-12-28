package com.katuria.taczopt.mixin.calibration;

import com.katuria.taczopt.calibration.client.AttachmentCalibrationClient;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.tacz.guns.client.model.BedrockAnimatedModel;
import com.tacz.guns.client.model.BedrockGunModel;
import com.tacz.guns.client.model.functional.LeftHandRender;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Smoothly shifts the first-person left hand strictly along the weapon's true rail Z axis to
 * follow a slid foregrip during idle/aim/fire, paired with wrist-pivoted forearm length
 * compensation so pushing a grip forward never pulls the shoulder cut-off into the camera.
 */
@Mixin(value = LeftHandRender.class, remap = false)
public abstract class GripLeftHandCalibrationMixin {
    @Shadow
    @Final
    private BedrockAnimatedModel bedrockGunModel;

    @Inject(
            method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;Lnet/minecraft/world/item/ItemDisplayContext;IILnet/minecraft/client/renderer/MultiBufferSource;)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/mojang/blaze3d/vertex/PoseStack;mulPose(Lorg/joml/Quaternionf;)V",
                    shift = At.Shift.AFTER,
                    remap = true
            )
    )
    private void kteo$applyGripLeftHandFollow(
            PoseStack poseStack,
            VertexConsumer vertexBuffer,
            ItemDisplayContext transformType,
            int light,
            int overlay,
            MultiBufferSource bufferSource,
            CallbackInfo ci
    ) {
        if (transformType == null || !transformType.firstPerson()) {
            return;
        }
        if (!(this.bedrockGunModel instanceof BedrockGunModel gunModel)) {
            return;
        }
        ItemStack gunStack = gunModel.getCurrentGunItem();
        float offsetPx = AttachmentCalibrationClient.getSmoothedLeftHandOffsetPx(gunStack);
        if (Math.abs(offsetPx) > 1.0E-4F) {
            AttachmentCalibrationClient.applyFirstPersonLeftHandCalibration(poseStack, offsetPx);
        }
    }
}
