package com.katuria.taczopt.mixin.compat.ftt;

import com.katuria.taczopt.compat.sprint.SprintBodyTurnController;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.player.Player;
import org.mods.gd656peek.compat.parcool.ParCoolCompat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Prevents 3rd-person firearm detachment ("gun flying") when {@code tacz_first_to_third}
 * replays first-person arm/gun poses while ParCool drives full-body parkour or crawling animations.
 * <p>
 * During normal sprinting and ParCool {@code FastRun}/{@code SuperSprint}, smoothly blends
 * {@code GunReplay.toHead}'s {@code headYaw - bodyYaw} compensation in lockstep with
 * {@link SprintBodyTurnController} so the sprint-carried rifle and both IK arms stay aligned with
 * the turned torso.
 */
@Pseudo
@Mixin(targets = "com.raiiiden.taczfirsttothird.client.render.GunReplay", remap = false)
public abstract class FttGunReplayCompatMixin {
    @Unique
    private static Player kteo$toHeadPlayer;
    @Unique
    private static float kteo$toHeadScale = 1.0F;

    @Inject(method = "layArms", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private static void kteo$yieldLayArmsDuringParCool(
            Player player,
            PlayerModel<?> model,
            PoseStack poseStack,
            float partialTick,
            CallbackInfo ci
    ) {
        if (ParCoolCompat.shouldSuppressFirstToThirdGunReplay(player)) {
            ci.cancel();
        }
    }

    @Inject(method = "submit", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private static void kteo$yieldSubmitDuringParCool(
            Player player,
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight,
            float partialTick,
            CallbackInfoReturnable<Boolean> cir
    ) {
        if (ParCoolCompat.shouldSuppressFirstToThirdGunReplay(player)) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "toHead", at = @At("HEAD"), remap = false, require = 0)
    private static void kteo$beginToHead(
            PoseStack poseStack,
            Player player,
            float partialTick,
            float pitchScale,
            CallbackInfo ci
    ) {
        kteo$toHeadPlayer = player;
        kteo$toHeadScale = pitchScale;
    }

    @ModifyArg(
            method = "toHead",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/mojang/math/Axis;rotationDegrees(F)Lorg/joml/Quaternionf;",
                    ordinal = 0,
                    remap = true
            ),
            index = 0,
            remap = false,
            require = 0
    )
    private static float kteo$alignSprintGunYawWithBody(float headMinusBodyYaw) {
        Player player = kteo$toHeadPlayer;
        if (player == null) {
            return headMinusBodyYaw;
        }
        float sprintBlend = SprintBodyTurnController.getCachedBlend(player);
        if (sprintBlend > 1.0E-4F || ParCoolCompat.shouldYieldFirstToThirdBodyTurn(player)) {
            float pitchScale = Math.max(0.0F, Math.min(1.0F, kteo$toHeadScale));
            float keepHeadAlign = Math.min(pitchScale, 1.0F - sprintBlend);
            return headMinusBodyYaw * keepHeadAlign;
        }
        return headMinusBodyYaw;
    }

    @Inject(method = "toHead", at = @At("RETURN"), remap = false, require = 0)
    private static void kteo$endToHead(
            PoseStack poseStack,
            Player player,
            float partialTick,
            float pitchScale,
            CallbackInfo ci
    ) {
        kteo$toHeadPlayer = null;
        kteo$toHeadScale = 1.0F;
    }
}
