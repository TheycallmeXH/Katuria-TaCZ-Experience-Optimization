package com.katuria.taczopt.mixin.compat.parcool;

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
 * Fixes inverted torso bank/roll direction in ParCool 3.x {@code FastRunningAnimator.rotatePost}
 * when sprinting diagonally ({@code W+D} / {@code W+A}) with a locked look heading (such as holding
 * a TaCZ firearm).
 */
@Pseudo
@Mixin(targets = "com.alrex.parcool.client.animation.impl.FastRunningAnimator", remap = false)
public abstract class ParCoolFastRunLeanCompatMixin {
    @Unique
    private static Player kteo$fastRunPlayer;

    @Inject(method = "rotatePost", at = @At("HEAD"), remap = false, require = 0)
    private void kteo$captureFastRunPlayer(
            Player player,
            @Coerce Object parkourability,
            @Coerce Object rotator,
            CallbackInfo ci
    ) {
        kteo$fastRunPlayer = player;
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
        return ParCoolCompat.adjustFastRunLeanRollDegrees(
                rawRollDeg,
                player.xxa,
                player.getX() - player.xo,
                player.getZ() - player.zo,
                player.yHeadRot
        );
    }

    @Inject(method = "rotatePost", at = @At("RETURN"), remap = false, require = 0)
    private void kteo$clearFastRunPlayer(
            Player player,
            @Coerce Object parkourability,
            @Coerce Object rotator,
            CallbackInfo ci
    ) {
        kteo$fastRunPlayer = null;
    }
}
