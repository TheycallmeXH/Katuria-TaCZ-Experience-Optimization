package com.katuria.taczopt.mixin.muzzle;

import com.katuria.taczopt.muzzle.MuzzleGlowRenderer;
import com.mojang.blaze3d.vertex.PoseStack;
import com.tacz.guns.client.model.BedrockGunModel;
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
 * Renders the heated emissive glow overlay onto a gun's built-in muzzle/barrel {@code BedrockPart}
 * in 1P and non-VBO 3P strictly when no {@code AttachmentType.MUZZLE} attachment is equipped.
 * <p>
 * Runs at {@code RETURN} of TaCZ 1.2.0's canonical 11-argument {@code BedrockGunModel.render}
 * overload (which covers both standard and Accelerated Rendering paths while animation transforms
 * and part visibility flags are still live).
 */
@Pseudo
@Mixin(targets = "com.tacz.guns.client.model.BedrockGunModel", remap = false, priority = 1050)
public abstract class BedrockGunModelMuzzleMixin {
    @Inject(
            method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;Lnet/minecraft/client/renderer/RenderType;IIFFFFLnet/minecraft/client/renderer/MultiBufferSource;)V",
            at = @At("HEAD"),
            remap = false,
            require = 0
    )
    private void kteo$beforeGunModelRender(
            PoseStack poseStack,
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
        MuzzleGlowRenderer.beginGunModelRender();
    }

    @Inject(
            method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;Lnet/minecraft/client/renderer/RenderType;IIFFFFLnet/minecraft/client/renderer/MultiBufferSource;)V",
            at = @At("RETURN"),
            remap = false,
            require = 0
    )
    private void kteo$afterGunModelRender(
            PoseStack poseStack,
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
        MuzzleGlowRenderer.onGunModelRendered(
                (BedrockGunModel) (Object) this,
                poseStack,
                gunItem,
                transformType,
                overlay,
                bufferSource
        );
    }
}
