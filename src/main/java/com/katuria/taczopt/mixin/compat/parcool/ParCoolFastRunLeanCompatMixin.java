package com.katuria.taczopt.mixin.compat.parcool;

import com.katuria.taczopt.compat.sprint.SprintBodyTurnController;
import com.tacz.guns.api.item.IGun;
import net.minecraft.world.entity.player.Player;
import org.mods.gd656peek.compat.parcool.ParCoolCompat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Fixes ParCool 3.x {@code FastRunningAnimator.rotatePost} diagonal roll inversion and {@code ±180°}
 * wrap-seam spikes strictly while holding a <b>TaCZ firearm</b>.
 * <p>
 * When the player is unarmed or holding a non-TaCZ item, this mixin is a complete no-op so ParCool
 * and other third-person animation mods retain full native control.
 */
@Pseudo
@Mixin(targets = "com.alrex.parcool.client.animation.impl.FastRunningAnimator", remap = false)
public abstract class ParCoolFastRunLeanCompatMixin {
    @Unique
    private static Player kteo$fastRunPlayer;
    @Unique
    private static boolean kteo$unwrappedBodyRotO;
    @Unique
    private static float kteo$savedBodyRotO;

    @Inject(method = "rotatePost", at = @At("HEAD"), remap = false, require = 0)
    private void kteo$captureFastRunPlayer(
            Player player,
            @Coerce Object parkourability,
            @Coerce Object rotator,
            CallbackInfo ci
    ) {
        kteo$fastRunPlayer = null;
        kteo$unwrappedBodyRotO = false;
        if (player == null || IGun.getIGunOrNull(player.getMainHandItem()) == null) {
            return;
        }
        kteo$fastRunPlayer = player;
        if (Math.abs(player.yBodyRot - player.yBodyRotO) > 180.0F) {
            kteo$savedBodyRotO = player.yBodyRotO;
            player.yBodyRotO = SprintBodyTurnController.unwrapPreviousAngle(player.yBodyRot, player.yBodyRotO);
            kteo$unwrappedBodyRotO = true;
        }
    }

    @ModifyArg(
            method = "rotatePost",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/alrex/parcool/client/animation/PlayerModelRotator;rotateRollRightward(F)Lcom/alrex/parcool/client/animation/PlayerModelRotator;",
                    remap = false
            ),
            index = 0,
            remap = false,
            require = 0
    )
    private float kteo$fixDiagonalFastRunLeanRoll(float rawRollDeg) {
        Player player = kteo$fastRunPlayer;
        if (player == null) {
            return rawRollDeg;
        }
        float targetRoll = ParCoolCompat.adjustFastRunLeanRollDegrees(
                rawRollDeg,
                player.xxa,
                player.getX() - player.xo,
                player.getZ() - player.zo,
                player.yHeadRot
        );
        return SprintBodyTurnController.smoothFastRunLeanRoll(player, targetRoll);
    }

    @Inject(method = "rotatePost", at = @At("RETURN"), remap = false, require = 0)
    private void kteo$clearFastRunPlayer(
            Player player,
            @Coerce Object parkourability,
            @Coerce Object rotator,
            CallbackInfo ci
    ) {
        if (kteo$unwrappedBodyRotO && player != null && player == kteo$fastRunPlayer) {
            player.yBodyRotO = kteo$savedBodyRotO;
        }
        kteo$unwrappedBodyRotO = false;
        kteo$fastRunPlayer = null;
    }
}
