package com.katuria.taczopt.mixin.compat.ftt;

import com.katuria.taczopt.compat.tuck.ThirdPersonGunTuckRuntime;
import com.mojang.blaze3d.vertex.PoseStack;
import com.tacz.guns.client.model.BedrockAnimatedModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.world.entity.player.Player;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Dual-gated compatibility mixin (loaded only when both {@code tacz_first_to_third} and
 * {@code taczadditions} are installed) that injects TaCZ Additions' wall-proximity gun tuck
 * right after {@code SightAnchor.apply} inside {@code GunReplay.solve}.
 * <p>
 * Because this runs before {@code GunClear.push}, {@code HandRig.arm}, and {@code HandRig.clampToHand},
 * both 3rd-person arms naturally follow the tucked firearm while chest-clearance prevents clipping.
 */
@Pseudo
@Mixin(targets = "com.raiiiden.taczfirsttothird.client.render.GunReplay", remap = false)
public abstract class FttGunTuckCompatMixin {
    @Inject(method = "solve", at = @At("HEAD"), remap = false, require = 0)
    private static void kteo$beginThirdPersonGunTuckSolve(
            Player player,
            PlayerModel<?> model,
            Matrix4f root,
            float partialTick,
            CallbackInfoReturnable<?> cir
    ) {
        ThirdPersonGunTuckRuntime.beginSolve(player, partialTick);
    }

    @Redirect(
            method = "solve",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/raiiiden/taczfirsttothird/client/anim/SightAnchor;apply(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/tacz/guns/client/model/BedrockAnimatedModel;F)V",
                    remap = false
            ),
            remap = false,
            require = 0
    )
    private static void kteo$applySightAnchorWithGunTuck(
            PoseStack poseStack,
            BedrockAnimatedModel model,
            float aim
    ) {
        ThirdPersonGunTuckRuntime.applySightAnchorAndTuck(poseStack, model, aim);
    }

    @Inject(method = "solve", at = @At("RETURN"), remap = false, require = 0)
    private static void kteo$endThirdPersonGunTuckSolve(
            Player player,
            PlayerModel<?> model,
            Matrix4f root,
            float partialTick,
            CallbackInfoReturnable<?> cir
    ) {
        ThirdPersonGunTuckRuntime.endSolve();
    }
}
