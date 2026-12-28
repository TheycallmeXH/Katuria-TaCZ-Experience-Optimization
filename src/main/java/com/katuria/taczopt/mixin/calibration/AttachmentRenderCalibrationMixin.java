package com.katuria.taczopt.mixin.calibration;

import com.katuria.taczopt.calibration.client.AttachmentCalibrationClient;
import com.mojang.blaze3d.vertex.PoseStack;
import com.tacz.guns.api.item.attachment.AttachmentType;
import com.tacz.guns.client.model.IFunctionalRenderer;
import com.tacz.guns.client.model.functional.AttachmentRender;
import java.util.function.Consumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Slides calibrated {@code SCOPE}, {@code GRIP}, and AR buffer-tube {@code STOCK} meshes along the
 * weapon's local Z axis ({@code -Z} = forward, {@code +Z} = rearward).
 * <p>
 * Intentionally moves ONLY the attachment mesh (and its slot riser/adapter) without touching the
 * player camera or ADS eye relief transform.
 */
@Mixin(value = AttachmentRender.class, remap = false)
public abstract class AttachmentRenderCalibrationMixin {
    @Inject(
            method = "renderAttachment(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemStack;Lcom/tacz/guns/api/item/attachment/AttachmentType;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/world/item/ItemDisplayContext;IILnet/minecraft/client/renderer/MultiBufferSource;Ljava/util/function/Consumer;)V",
            at = @At("HEAD")
    )
    private static void kteo$applyCalibrationSlide(
            ItemStack attachmentItem,
            ItemStack gunItem,
            AttachmentType type,
            PoseStack poseStack,
            ItemDisplayContext transformType,
            int light,
            int overlay,
            MultiBufferSource bufferSource,
            Consumer<IFunctionalRenderer> delegate,
            CallbackInfo ci
    ) {
        if (attachmentItem == null || attachmentItem.isEmpty() || gunItem == null || gunItem.isEmpty()) {
            return;
        }
        float offsetPx = AttachmentCalibrationClient.getEffectiveOffsetPx(gunItem, type);
        if (Math.abs(offsetPx) > 1.0E-4F) {
            poseStack.translate(0.0F, 0.0F, offsetPx / 16.0F);
        }
    }
}
