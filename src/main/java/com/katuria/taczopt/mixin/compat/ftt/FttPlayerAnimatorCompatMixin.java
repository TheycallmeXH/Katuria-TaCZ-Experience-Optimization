package com.katuria.taczopt.mixin.compat.ftt;

import net.minecraft.world.entity.player.Player;
import org.joml.Vector3f;
import org.mods.gd656peek.compat.parcool.ParCoolCompat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Prevents {@code tacz_first_to_third}'s {@code PlayerAnimatorCompat.bodyRotation} from applying
 * phantom {@code player-animation-lib} body rotations to the 3rd-person gun when ParCool 4.x
 * cancelled {@code PlayerRenderer.setupRotations} at {@code HEAD} (preventing
 * {@code player-animation-lib}'s {@code applyBodyTransforms} at {@code RETURN} from running).
 */
@Pseudo
@Mixin(targets = "com.raiiiden.taczfirsttothird.compat.PlayerAnimatorCompat", remap = false)
public abstract class FttPlayerAnimatorCompatMixin {
    @Inject(method = "bodyRotation", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private static void kteo$suppressPhantomBodyRotation(
            Player player,
            CallbackInfoReturnable<Vector3f> cir
    ) {
        if (ParCoolCompat.isCancellingSetupRotations(player)) {
            cir.setReturnValue(null);
        }
    }
}
