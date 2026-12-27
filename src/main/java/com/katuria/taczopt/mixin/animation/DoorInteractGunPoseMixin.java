package com.katuria.taczopt.mixin.animation;

import com.katuria.taczopt.animation.door.DoorInteractionClientRuntime;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Applies a subtle one-handed weapon weight tilt in first-person while the support hand reaches
 * off the foregrip to interact with a door.
 * <p>
 * Targets TaCZ 1.2.0's canonical 11-argument {@code BedrockGunModel.render} overload rather than
 * {@code GunItemRendererWrapper.renderFirstPerson} or {@code FirstPersonRenderGunEvent}, avoiding
 * all conflicts with {@code taczlabs} ({@code AdsSightTracker}), {@code ztweaks}
 * ({@code VirtualAssembly} &amp; {@code OrbitCamera}), {@code tacz-tweaks} (cancellable disarm),
 * {@code taczadditions}, and {@code gunsmithlib}. Always pops its PoseStack frame before
 * {@code GunItemRendererWrapper.cacheMuzzlePosition} runs.
 */
@Pseudo
@Mixin(targets = "com.tacz.guns.client.model.BedrockGunModel", remap = false, priority = 1050)
public abstract class DoorInteractGunPoseMixin {
    @Unique
    private static final ThreadLocal<Deque<Boolean>> kteo$doorGunTiltPushed =
            ThreadLocal.withInitial(ArrayDeque::new);

    @Inject(
            method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;Lnet/minecraft/client/renderer/RenderType;IIFFFFLnet/minecraft/client/renderer/MultiBufferSource;)V",
            at = @At("HEAD"),
            remap = false,
            require = 0
    )
    private void kteo$beforeGunRender120(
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
        boolean pushed = false;
        if (poseStack != null
                && DoorInteractionClientRuntime.shouldApplyFirstPersonGunTilt(gunItem, transformType)) {
            poseStack.pushPose();
            pushed = true;
            try {
                DoorInteractionClientRuntime.applyFirstPersonGunTilt(poseStack);
            } catch (Throwable ignored) {
                poseStack.popPose();
                pushed = false;
            }
        }
        kteo$doorGunTiltPushed.get().push(pushed);
    }

    @Inject(
            method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;Lnet/minecraft/client/renderer/RenderType;IIFFFFLnet/minecraft/client/renderer/MultiBufferSource;)V",
            at = @At("RETURN"),
            remap = false,
            require = 0
    )
    private void kteo$afterGunRender120(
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
        Deque<Boolean> stack = kteo$doorGunTiltPushed.get();
        if (stack.isEmpty()) {
            return;
        }
        if (Boolean.TRUE.equals(stack.pop()) && poseStack != null) {
            poseStack.popPose();
        }
    }
}
