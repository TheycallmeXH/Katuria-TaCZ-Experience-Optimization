package com.katuria.taczopt.mixin.magcheck;

import com.katuria.taczopt.magcheck.client.MagCheckClientRuntime;
import com.tacz.guns.client.input.ReloadKey;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Intercepts TaCZ's {@link ReloadKey#onReloadPress()} to cleanly split short-tap Reload from
 * hold-R Tactical Magazine Check. When {@code MagCheckConfig.enabled} is false or the held weapon
 * is ineligible, falls straight through to stock TaCZ instant-press reload with zero latency.
 */
@Mixin(value = ReloadKey.class, remap = false)
public abstract class ReloadKeyMagCheckMixin {
    @Inject(method = "onReloadPress", at = @At("HEAD"), cancellable = true, remap = false)
    private static void kteo$splitTapReloadAndHoldMagCheck(CallbackInfoReturnable<Boolean> cir) {
        if (MagCheckClientRuntime.onInterceptReloadKeyPress()) {
            cir.setReturnValue(false);
        }
    }
}
