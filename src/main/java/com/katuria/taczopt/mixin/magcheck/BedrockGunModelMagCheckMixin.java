package com.katuria.taczopt.mixin.magcheck;

import com.katuria.taczopt.magcheck.client.MagCheckClientRuntime;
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
 * Projects the live animated 3D magazine bone position into normalized 2D viewport coordinates
 * during first-person {@link BedrockGunModel#render} while a Tactical Magazine Check is active,
 * allowing the floating holographic HUD to track the extracted magazine organically.
 */
@Mixin(value = BedrockGunModel.class, remap = false)
public abstract class BedrockGunModelMagCheckMixin {
    @Inject(
            method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;Lnet/minecraft/client/renderer/RenderType;IIFFFFLnet/minecraft/client/renderer/MultiBufferSource;)V",
            at = @At("HEAD"),
            remap = false,
            require = 0
    )
    private void kteo$projectMagazineAnchorForMagCheck(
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
        BedrockGunModel self = (BedrockGunModel) (Object) this;
        // Single-magazine guarantee across BOTH 1P and 3P (tacz_first_to_third)
        MagCheckClientRuntime.enforceSingleMagazineVisibility(self);
        if (transformType != null && transformType.firstPerson() && matrixStack != null) {
            MagCheckClientRuntime.captureFirstPersonMagazineAnchor(
                    self,
                    gunItem,
                    matrixStack
            );
        }
    }
}
