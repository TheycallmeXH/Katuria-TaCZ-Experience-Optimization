package org.mods.gd656peek.mixin.tacz;

import com.katuria.taczopt.client.GunStateRecovery;
import com.tacz.guns.api.entity.ShootResult;
import com.tacz.guns.client.gameplay.LocalPlayerShoot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = LocalPlayerShoot.class, remap = false, priority = 1500)
public abstract class ShootResultMixin {
    @Inject(method = "shoot()Lcom/tacz/guns/api/entity/ShootResult;", at = @At("RETURN"), require = 0)
    private void kteo$observeShot(CallbackInfoReturnable<ShootResult> cir) {
        GunStateRecovery.onShotResult(cir.getReturnValue());
    }
}
