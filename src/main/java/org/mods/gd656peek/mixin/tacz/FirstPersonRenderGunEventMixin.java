package org.mods.gd656peek.mixin.tacz;

import com.katuria.taczopt.client.GunUpdateGuard;
import com.tacz.guns.client.event.FirstPersonRenderGunEvent;
import com.tacz.guns.client.model.BedrockGunModel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Guards TaCZ's {@code FirstPersonRenderGunEvent.applyJumpingSway} against permanent
 * {@code NaN} poisoning when a landing or jump-off frame renders with {@code partialTick == 0}.
 */
@Mixin(value = FirstPersonRenderGunEvent.class, remap = false)
public abstract class FirstPersonRenderGunEventMixin {
    @Shadow
    private static float jumpingSwayProgress;

    @ModifyVariable(
        method = "applyJumpingSway",
        at = @At("HEAD"),
        argsOnly = true,
        ordinal = 0,
        require = 0
    )
    private static float kteo$sanitizeJumpingSwayPartialTick(float partialTicks) {
        return GunUpdateGuard.sanitizeSwayPartialTick(partialTicks);
    }

    @Inject(method = "applyJumpingSway", at = @At("HEAD"), require = 0)
    private static void kteo$sanitizeJumpingSwayProgress(BedrockGunModel gunModel, float partialTicks, CallbackInfo ci) {
        jumpingSwayProgress = GunUpdateGuard.sanitizeSwayProgress(jumpingSwayProgress);
    }

    @ModifyArg(
        method = "applyJumpingSway",
        at = @At(
            value = "INVOKE",
            target = "Lcom/tacz/guns/util/math/SecondOrderDynamics;update(F)F"
        ),
        index = 0,
        require = 0
    )
    private static float kteo$sanitizeJumpingSwayTarget(float target) {
        if (!Float.isFinite(target)) {
            jumpingSwayProgress = 0.0F;
        }
        return GunUpdateGuard.sanitizeSwayTarget(target);
    }
}
