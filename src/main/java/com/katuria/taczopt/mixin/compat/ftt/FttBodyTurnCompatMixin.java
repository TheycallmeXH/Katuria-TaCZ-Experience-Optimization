package com.katuria.taczopt.mixin.compat.ftt;

import net.minecraft.world.entity.player.Player;
import org.mods.gd656peek.compat.parcool.ParCoolCompat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Prevents {@code tacz_first_to_third}'s {@code BodyTurn.begin} from snapping
 * {@code yBodyRot = yHeadRot} while ParCool is driving a full-body parkour or crawl animation.
 * {@code BodyTurn.end} checks its {@code SAVED} stack before popping, so cancelling {@code begin}
 * is completely stack-safe.
 */
@Pseudo
@Mixin(targets = "com.raiiiden.taczfirsttothird.client.anim.BodyTurn", remap = false)
public abstract class FttBodyTurnCompatMixin {
    @Inject(method = "begin", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private static void kteo$yieldBodyTurnDuringParCool(Player player, CallbackInfo ci) {
        if (ParCoolCompat.shouldSuppressFirstToThirdGunReplay(player)) {
            ci.cancel();
        }
    }
}
