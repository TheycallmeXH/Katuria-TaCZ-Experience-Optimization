package org.mods.gd656peek.mixin.tacz;

import com.tacz.guns.client.event.CameraSetupEvent;
import org.mods.gd656peek.client.PeekHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * Applies subtle configurable TaCZ camera recoil stabilization when the player is peeking/braced
 * around a corner wall. Uses @ModifyArg so it composes multiplicatively with TaCZ Additions and
 * TaCZ Tweaks recoil modifiers without conflict.
 */
@Mixin(value = CameraSetupEvent.class, remap = false)
public abstract class CameraSetupEventMixin {
    @ModifyArg(
        method = "initialCameraRecoil",
        at = @At(
            value = "INVOKE",
            target = "Lcom/tacz/guns/resource/pojo/data/gun/GunRecoil;genPitchSplineFunction(F)Lorg/apache/commons/math3/analysis/polynomials/PolynomialSplineFunction;"
        ),
        index = 0
    )
    private static float gd656peek$applyCornerBracePitchRecoil(float modifier) {
        return modifier * PeekHandler.getCornerBracePitchRecoilMultiplier();
    }

    @ModifyArg(
        method = "initialCameraRecoil",
        at = @At(
            value = "INVOKE",
            target = "Lcom/tacz/guns/resource/pojo/data/gun/GunRecoil;genYawSplineFunction(F)Lorg/apache/commons/math3/analysis/polynomials/PolynomialSplineFunction;"
        ),
        index = 0
    )
    private static float gd656peek$applyCornerBraceYawRecoil(float modifier) {
        return modifier * PeekHandler.getCornerBraceYawRecoilMultiplier();
    }
}
