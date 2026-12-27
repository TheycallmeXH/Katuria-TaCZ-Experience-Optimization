package com.katuria.taczopt.mixin.compat.ftt;

import net.minecraft.world.entity.player.Player;
import org.joml.Matrix4f;
import org.mods.gd656peek.compat.parcool.ParCoolCompat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Prevents {@code tacz_first_to_third}'s {@code ProneCorrection.correction} from injecting a
 * +90° counter-pitch and {@code proneLift} when ParCool 4.x has cancelled vanilla
 * {@code PlayerRenderer.setupRotations} (where vanilla's -90° prone rotation never ran).
 */
@Pseudo
@Mixin(targets = "com.raiiiden.taczfirsttothird.client.anim.ProneCorrection", remap = false)
public abstract class FttProneCorrectionCompatMixin {
    @Inject(method = "correction", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private static void kteo$suppressPhantomProneCorrection(
            Player player,
            float partialTick,
            Matrix4f root,
            CallbackInfoReturnable<Matrix4f> cir
    ) {
        if (ParCoolCompat.isCancellingSetupRotations(player)) {
            cir.setReturnValue(null);
        }
    }
}
