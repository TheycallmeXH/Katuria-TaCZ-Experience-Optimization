package com.katuria.taczopt.mixin.animation;

import com.katuria.taczopt.animation.door.DoorAnimationConfig;
import com.katuria.taczopt.animation.door.DoorInteractionClientRuntime;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Optional;

/**
 * Applies smooth third-person arm reach blending right around {@code EntityModel.renderToBuffer}.
 * <p>
 * Runs at {@code priority = 1200} — strictly AFTER {@code tacz_first_to_third}'s
 * {@code LivingEntityRendererMixin} ({@code priority = 1100}, which lays both arms onto the gun
 * via {@code GunReplay.layArms}) and AFTER {@code PlayerModel.setupAnim} ({@code player-animation-lib}
 * prio 2000, leg mixins prio 2100). Blends ONLY the reaching arm and its sleeve, then immediately
 * restores the saved pose after {@code renderToBuffer} so {@code ItemInHandLayer},
 * {@code tacz_first_to_third}'s {@code GunReplay.submit}, and EMF see zero dirty model state.
 */
@Mixin(value = LivingEntityRenderer.class, priority = 1200)
public abstract class DoorInteractThirdPersonArmMixin {
    @Unique
    private static final ThreadLocal<Deque<Optional<DoorInteractionClientRuntime.ArmPoseSnapshot>>> kteo$savedArmStack =
            ThreadLocal.withInitial(ArrayDeque::new);

    @Inject(
            method = "render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/model/EntityModel;renderToBuffer(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;IIFFFF)V",
                    shift = At.Shift.BEFORE
            ),
            require = 0
    )
    private void kteo$beforeThirdPersonRenderToBuffer(
            LivingEntity entity,
            float entityYaw,
            float partialTicks,
            PoseStack poseStack,
            MultiBufferSource buffer,
            int packedLight,
            CallbackInfo ci
    ) {
        if (!(entity instanceof Player) || !DoorAnimationConfig.enabled) {
            return;
        }
        EntityModel<?> model = ((LivingEntityRenderer<?, ?>) (Object) this).getModel();
        DoorInteractionClientRuntime.ArmPoseSnapshot saved = null;
        if (model instanceof PlayerModel<?> playerModel) {
            saved = DoorInteractionClientRuntime.beforeThirdPersonModelRender(entity, playerModel, partialTicks);
        }
        kteo$savedArmStack.get().push(Optional.ofNullable(saved));
    }

    @Inject(
            method = "render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/model/EntityModel;renderToBuffer(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;IIFFFF)V",
                    shift = At.Shift.AFTER
            ),
            require = 0
    )
    private void kteo$afterThirdPersonRenderToBuffer(
            LivingEntity entity,
            float entityYaw,
            float partialTicks,
            PoseStack poseStack,
            MultiBufferSource buffer,
            int packedLight,
            CallbackInfo ci
    ) {
        if (!(entity instanceof Player) || !DoorAnimationConfig.enabled) {
            return;
        }
        Deque<Optional<DoorInteractionClientRuntime.ArmPoseSnapshot>> stack = kteo$savedArmStack.get();
        if (stack.isEmpty()) {
            return;
        }
        Optional<DoorInteractionClientRuntime.ArmPoseSnapshot> popped = stack.pop();
        if (popped.isPresent()) {
            EntityModel<?> model = ((LivingEntityRenderer<?, ?>) (Object) this).getModel();
            if (model instanceof PlayerModel<?> playerModel) {
                DoorInteractionClientRuntime.afterThirdPersonModelRender(playerModel, popped.get());
            }
        }
    }
}
