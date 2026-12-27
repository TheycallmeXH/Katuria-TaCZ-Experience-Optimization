package org.mods.gd656peek.mixin.taczadditions;

import com.katuria.taczopt.client.GunStateRecovery;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "com.raiiiden.taczadditions.client.GunTuckHandler", remap = false)
public abstract class GunTuckUpdateMixin {
    @Inject(method = "update(FF)V", at = @At("HEAD"), require = 0)
    private static void kteo$trackHandUpdate(float target, float dt, CallbackInfo ci) {
        GunStateRecovery.onTuckUpdate();
    }
}
