package com.katuria.taczopt.mixin.muzzle;

import com.katuria.taczopt.muzzle.MuzzleGlowRenderer;
import com.mojang.blaze3d.vertex.PoseStack;
import com.tacz.guns.api.item.attachment.AttachmentType;
import com.tacz.guns.client.model.IFunctionalRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.function.Consumer;

/**
 * Tracks the currently rendering {@link AttachmentType} inside TaCZ's {@code AttachmentRender}
 * so {@link BedrockAttachmentModelMuzzleMixin} applies muzzle heat glow strictly to
 * {@link AttachmentType#MUZZLE} attachments.
 */
@Pseudo
@Mixin(targets = "com.tacz.guns.client.model.functional.AttachmentRender", remap = false, priority = 1050)
public abstract class AttachmentRenderMuzzleMixin {
    @Inject(
            method = "renderAttachment(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemStack;Lcom/tacz/guns/api/item/attachment/AttachmentType;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/world/item/ItemDisplayContext;IILnet/minecraft/client/renderer/MultiBufferSource;Ljava/util/function/Consumer;)V",
            at = @At("HEAD"),
            remap = false,
            require = 0
    )
    private static void kteo$beforeAttachmentRender(
            ItemStack attachmentItem,
            ItemStack gunItem,
            AttachmentType type,
            PoseStack poseStack,
            ItemDisplayContext transformType,
            int light,
            int overlay,
            MultiBufferSource bufferSource,
            Consumer<IFunctionalRenderer> delegateConsumer,
            CallbackInfo ci
    ) {
        MuzzleGlowRenderer.pushAttachmentType(type);
    }

    @Inject(
            method = "renderAttachment(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemStack;Lcom/tacz/guns/api/item/attachment/AttachmentType;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/world/item/ItemDisplayContext;IILnet/minecraft/client/renderer/MultiBufferSource;Ljava/util/function/Consumer;)V",
            at = @At("RETURN"),
            remap = false,
            require = 0
    )
    private static void kteo$afterAttachmentRender(
            ItemStack attachmentItem,
            ItemStack gunItem,
            AttachmentType type,
            PoseStack poseStack,
            ItemDisplayContext transformType,
            int light,
            int overlay,
            MultiBufferSource bufferSource,
            Consumer<IFunctionalRenderer> delegateConsumer,
            CallbackInfo ci
    ) {
        MuzzleGlowRenderer.popAttachmentType();
    }
}
