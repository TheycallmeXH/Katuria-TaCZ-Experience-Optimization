package com.katuria.taczopt.mixin.muzzle;

import com.katuria.taczopt.muzzle.MuzzleGlowRenderer;
import com.mojang.blaze3d.vertex.PoseStack;
import com.tacz.guns.client.model.BedrockAttachmentModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Renders the heated emissive glow overlay onto equipped {@code AttachmentType.MUZZLE}
 * attachment models (muzzle brakes, compensators, flash hiders, suppressors) in 1P and 3P.
 */
@Pseudo
@Mixin(targets = "com.tacz.guns.client.model.BedrockAttachmentModel", remap = false, priority = 1050)
public abstract class BedrockAttachmentModelMuzzleMixin {
    @Inject(
            method = "render(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemStack;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/world/item/ItemDisplayContext;Lnet/minecraft/client/renderer/RenderType;IIFLnet/minecraft/client/renderer/MultiBufferSource;)V",
            at = @At("RETURN"),
            remap = false,
            require = 0
    )
    private void kteo$afterAttachmentModelRender(
            ItemStack attachmentItem,
            ItemStack gunItem,
            PoseStack poseStack,
            ItemDisplayContext transformType,
            RenderType renderType,
            int light,
            int overlay,
            float alpha,
            MultiBufferSource bufferSource,
            CallbackInfo ci
    ) {
        MuzzleGlowRenderer.onAttachmentModelRendered(
                (BedrockAttachmentModel) (Object) this,
                attachmentItem,
                gunItem,
                poseStack,
                transformType,
                overlay,
                bufferSource
        );
    }
}
