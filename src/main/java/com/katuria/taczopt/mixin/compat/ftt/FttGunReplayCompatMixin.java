package com.katuria.taczopt.mixin.compat.ftt;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.player.Player;
import org.mods.gd656peek.compat.parcool.ParCoolCompat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Prevents 3rd-person firearm detachment ("gun flying") when {@code tacz_first_to_third}
 * replays first-person arm/gun poses while ParCool 4.x/3.x drives full-body parkour or crawling
 * animations ({@code Slide}, {@code Roll}/{@code Breakfall}, {@code Dodge}, {@code Vault},
 * {@code Dive}, {@code Crawl}, {@code WallRun}, {@code Climb}, etc.).
 * <p>
 * Cancelling {@code layArms} and returning {@code false} from {@code submit} lets vanilla
 * {@code PlayerItemInHandLayer} render the firearm directly via {@code model.translateToHand}
 * inside ParCool's active {@code PoseStack}, keeping the gun locked to the player's hand.
 */
@Pseudo
@Mixin(targets = "com.raiiiden.taczfirsttothird.client.render.GunReplay", remap = false)
public abstract class FttGunReplayCompatMixin {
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
}
