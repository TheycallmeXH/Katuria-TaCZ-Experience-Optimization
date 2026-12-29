package com.katuria.taczopt.mixin.compat.ftt;

import com.katuria.taczopt.compat.sprint.SprintBodyTurnController;
import com.tacz.guns.api.item.IGun;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import org.mods.gd656peek.compat.parcool.ParCoolCompat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Coordinates {@code tacz_first_to_third}'s {@code BodyTurn.begin} with BOTH normal sprinting and
 * ParCool animations:
 * <ul>
 *   <li>Cancels {@code BodyTurn.begin} outright during blocking ParCool parkour / crawl animations.</li>
 *   <li>During normal sprinting and ParCool {@code FastRun}/{@code SuperSprint}, smoothly interpolates
 *       {@code yBodyRot} between {@code yHeadRot} and the player's true movement {@code yBodyRot}
 *       while keeping {@code BodyTurn.SAVED} intact so {@code BodyTurn.end} always restores the
 *       exact original values without 1-frame snaps.</li>
 * </ul>
 */
@Pseudo
@Mixin(targets = "com.raiiiden.taczfirsttothird.client.anim.BodyTurn", remap = false)
public abstract class FttBodyTurnCompatMixin {
    @Unique
    private static Player kteo$capturedPlayer;
    @Unique
    private static float kteo$origBodyRot;
    @Unique
    private static float kteo$origBodyRotO;

    @Inject(method = "begin", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private static void kteo$yieldOrCaptureBodyTurn(Player player, CallbackInfo ci) {
        kteo$capturedPlayer = null;
        if (player == null) {
            return;
        }
        if (ParCoolCompat.shouldSuppressFirstToThirdGunReplay(player)) {
            ci.cancel();
            return;
        }
        if (IGun.getIGunOrNull(player.getMainHandItem()) != null) {
            kteo$capturedPlayer = player;
            kteo$origBodyRot = player.yBodyRot;
            kteo$origBodyRotO = player.yBodyRotO;
        }
    }

    @Inject(method = "begin", at = @At("RETURN"), remap = false, require = 0)
    private static void kteo$blendSprintBodyTurn(Player player, CallbackInfo ci) {
        if (player == null || kteo$capturedPlayer != player) {
            kteo$capturedPlayer = null;
            return;
        }
        kteo$capturedPlayer = null;
        float blend = SprintBodyTurnController.updateAndGetBlend(player);
        if (blend > 1.0E-4F) {
            float newBodyRot = Mth.rotLerp(blend, player.yHeadRot, kteo$origBodyRot);
            float rawBodyRotO = Mth.rotLerp(blend, player.yHeadRotO, kteo$origBodyRotO);
            player.yBodyRot = newBodyRot;
            player.yBodyRotO = SprintBodyTurnController.unwrapPreviousAngle(newBodyRot, rawBodyRotO);
        }
    }
}
