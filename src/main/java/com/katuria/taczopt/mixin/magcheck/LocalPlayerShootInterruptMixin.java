package com.katuria.taczopt.mixin.magcheck;

import com.katuria.taczopt.magcheck.client.MagCheckClientRuntime;
import com.tacz.guns.api.entity.ReloadState;
import com.tacz.guns.api.entity.ShootResult;
import com.tacz.guns.client.gameplay.LocalPlayerDataHolder;
import com.tacz.guns.client.gameplay.LocalPlayerShoot;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Implements both shoot-interruption toggles cleanly in TaCZ's {@link LocalPlayerShoot}:
 * <ol>
 *   <li>{@code interruptCheckOnShoot}: blocks firing while a Magazine Check is active when false,
 *       or smoothly aborts the Magazine Check and fires immediately when true.</li>
 *   <li>{@code interruptReloadOnShoot}: cancels an active reload (on both client and server via
 *       TaCZ's {@code ClientMessagePlayerCancelReload}) and lets the shot fire immediately whenever
 *       at least one fireable round is present in the magazine or chamber.</li>
 * </ol>
 */
@Mixin(value = LocalPlayerShoot.class, remap = false)
public abstract class LocalPlayerShootInterruptMixin {
    @Shadow
    @Final
    private LocalPlayerDataHolder data;

    @Shadow
    @Final
    private LocalPlayer player;

    @Inject(method = "chargeShoot", at = @At("HEAD"), cancellable = true, remap = false)
    private void kteo$guardChargeShoot(boolean isPressed, CallbackInfoReturnable<Boolean> cir) {
        if (!isPressed) {
            return;
        }
        if (MagCheckClientRuntime.handleShootAttemptDuringMagCheck()) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "shoot", at = @At("HEAD"), cancellable = true, remap = false)
    private void kteo$handleShootInterrupts(CallbackInfoReturnable<ShootResult> cir) {
        if (MagCheckClientRuntime.handleShootAttemptDuringMagCheck()) {
            cir.setReturnValue(ShootResult.IS_RELOADING);
            return;
        }
        MagCheckClientRuntime.tryInterruptReloadForShoot(this.player, this.data);
    }

    @Redirect(
            method = "preCheck",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/tacz/guns/api/entity/ReloadState$StateType;isReloading()Z"
            ),
            remap = false
    )
    private boolean kteo$allowFirstShotAfterReloadCancel(ReloadState.StateType stateType) {
        if (MagCheckClientRuntime.isReloadCancelJustSent()) {
            return false;
        }
        return stateType.isReloading();
    }
}
