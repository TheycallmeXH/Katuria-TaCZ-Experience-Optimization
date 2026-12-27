package com.katuria.taczopt.mixin.animation;

import com.katuria.taczopt.animation.door.DoorInteractionClientRuntime;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.item.ItemDisplayContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Animates the first-person TaCZ left (support) hand reaching off the foregrip during a door
 * interaction.
 * <p>
 * Fixes Tacz-Animation-Additions 1.2.14's TaCZ 1.2.0 compatibility bug: TaCZ 1.2.0-hotfix /
 * 1.2.0-hotfix2 {@code FunctionalBedrockPart} invokes the 6-argument buffered overload
 * {@code LeftHandRender.render(..., MultiBufferSource)} directly, bypassing the 5-argument
 * overload. Hooking both overloads with a re-entrancy depth guard handles TaCZ 1.2.0 and legacy
 * 1.1.x cleanly with zero double-transformation and zero conflict with {@code taczadditions}'
 * {@code LeftHandReachMixin} (priority 1000).
 */
@Pseudo
@Mixin(targets = "com.tacz.guns.client.model.functional.LeftHandRender", remap = false, priority = 1050)
public abstract class DoorInteractLeftHandRenderMixin {
    @Unique
    private static final ThreadLocal<Deque<Boolean>> kteo$doorLeftHandPushed =
            ThreadLocal.withInitial(ArrayDeque::new);

    @Unique
    private static final ThreadLocal<Integer> kteo$doorLeftHandDepth =
            ThreadLocal.withInitial(() -> 0);

    @Inject(
            method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;Lnet/minecraft/world/item/ItemDisplayContext;IILnet/minecraft/client/renderer/MultiBufferSource;)V",
            at = @At("HEAD"),
            remap = false,
            require = 0
    )
    private void kteo$beforeLeftHandRender6(
            PoseStack poseStack,
            VertexConsumer vertexBuffer,
            ItemDisplayContext transformType,
            int light,
            int overlay,
            MultiBufferSource bufferSource,
            CallbackInfo ci
    ) {
        kteo$enterLeftHand(poseStack, transformType);
    }

    @Inject(
            method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;Lnet/minecraft/world/item/ItemDisplayContext;IILnet/minecraft/client/renderer/MultiBufferSource;)V",
            at = @At("RETURN"),
            remap = false,
            require = 0
    )
    private void kteo$afterLeftHandRender6(
            PoseStack poseStack,
            VertexConsumer vertexBuffer,
            ItemDisplayContext transformType,
            int light,
            int overlay,
            MultiBufferSource bufferSource,
            CallbackInfo ci
    ) {
        kteo$exitLeftHand(poseStack);
    }

    @Inject(
            method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;Lnet/minecraft/world/item/ItemDisplayContext;II)V",
            at = @At("HEAD"),
            remap = false,
            require = 0
    )
    private void kteo$beforeLeftHandRender5(
            PoseStack poseStack,
            VertexConsumer vertexBuffer,
            ItemDisplayContext transformType,
            int light,
            int overlay,
            CallbackInfo ci
    ) {
        kteo$enterLeftHand(poseStack, transformType);
    }

    @Inject(
            method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;Lnet/minecraft/world/item/ItemDisplayContext;II)V",
            at = @At("RETURN"),
            remap = false,
            require = 0
    )
    private void kteo$afterLeftHandRender5(
            PoseStack poseStack,
            VertexConsumer vertexBuffer,
            ItemDisplayContext transformType,
            int light,
            int overlay,
            CallbackInfo ci
    ) {
        kteo$exitLeftHand(poseStack);
    }

    @Unique
    private static void kteo$enterLeftHand(PoseStack poseStack, ItemDisplayContext transformType) {
        int depth = kteo$doorLeftHandDepth.get();
        kteo$doorLeftHandDepth.set(depth + 1);
        boolean pushed = false;
        if (depth == 0
                && poseStack != null
                && transformType != null
                && transformType.firstPerson()
                && DoorInteractionClientRuntime.shouldTransformTaczLeftHand(transformType)) {
            poseStack.pushPose();
            pushed = true;
            try {
                DoorInteractionClientRuntime.applyTaczLeftHandTransform(poseStack);
            } catch (Throwable ignored) {
                poseStack.popPose();
                pushed = false;
            }
        }
        kteo$doorLeftHandPushed.get().push(pushed);
    }

    @Unique
    private static void kteo$exitLeftHand(PoseStack poseStack) {
        int depth = kteo$doorLeftHandDepth.get();
        kteo$doorLeftHandDepth.set(Math.max(0, depth - 1));
        Deque<Boolean> stack = kteo$doorLeftHandPushed.get();
        if (stack.isEmpty()) {
            return;
        }
        if (Boolean.TRUE.equals(stack.pop()) && poseStack != null) {
            poseStack.popPose();
        }
    }
}
