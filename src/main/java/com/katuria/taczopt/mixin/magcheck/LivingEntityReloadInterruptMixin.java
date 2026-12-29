package com.katuria.taczopt.mixin.magcheck;

import com.katuria.taczopt.magcheck.ShootInterruptPolicy;
import com.tacz.guns.entity.shooter.LivingEntityReload;
import com.tacz.guns.entity.shooter.ShooterDataHolder;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Common/server-safe mixin extending TaCZ's {@link LivingEntityReload#cancelReload()} so magazine
 * guns without a Lua {@code interrupt_reload} function cleanly abort their reload on the server
 * whenever a fireable round is present (zero ammo dupe or loss).
 */
@Mixin(value = LivingEntityReload.class, remap = false)
public abstract class LivingEntityReloadInterruptMixin {
    @Shadow
    @Final
    private ShooterDataHolder data;

    @Inject(method = "cancelReload", at = @At("TAIL"), remap = false)
    private void kteo$finishMagazineReloadCancel(CallbackInfo ci) {
        ShootInterruptPolicy.finishServerMagazineReloadCancel(this.data);
    }
}
