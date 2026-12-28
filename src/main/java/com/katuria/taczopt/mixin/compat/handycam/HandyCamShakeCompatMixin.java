package com.katuria.taczopt.mixin.compat.handycam;

import com.katuria.taczopt.breath.HoldBreathRuntime;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Soft-compatibility mixin for HandyCam ({@code modId = "handycam"}), gated by
 * {@code KteoCompatMixinPlugin}.
 * <p>
 * Redirects {@code ZoomCompensation.shakeScale()} inside {@code CameraShakeSystem.computeFrame}
 * to smoothly attenuate all HandyCam camera offsets (pitch, yaw, roll, breathing Y) and mouse-lead
 * crosshair sway down to zero (clean camera re-centering) while Hold Breath is engaged.
 */
@Pseudo
@Mixin(targets = "dev.vercim.handycam.camera.CameraShakeSystem", remap = false)
public abstract class HandyCamShakeCompatMixin {
    @Redirect(
            method = "computeFrame",
            at = @At(
                    value = "INVOKE",
                    target = "Ldev/vercim/handycam/camera/ZoomCompensation;shakeScale()F",
                    remap = false
            ),
            remap = false,
            require = 0
    )
    private static float kteo$suppressHandyCamDuringHoldBreath() {
        return HoldBreathRuntime.applyHandyCamZoomScale();
    }
}
