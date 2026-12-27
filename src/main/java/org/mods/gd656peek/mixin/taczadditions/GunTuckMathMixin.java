package org.mods.gd656peek.mixin.taczadditions;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.mods.gd656peek.PeekLeanEyePosition;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Compatibility mixin for TaCZ Additions gun wall-tucking (GunTuckMath.calculateTarget).
 * When keepFeetStationary is active and the player leans around a corner, shifts the raycast origin
 * from the stationary feet's eye position to the wall-safe leaned eye position so peeking around
 * cover does not trigger false "invisible wall" gun tucking or block ADS.
 */
@Pseudo
@Mixin(targets = "com.raiiiden.taczadditions.util.GunTuckMath", remap = false)
public abstract class GunTuckMathMixin {
    @Redirect(
        method = "calculateTarget",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/world/entity/LivingEntity;getEyePosition(F)Lnet/minecraft/world/phys/Vec3;",
            remap = true
        ),
        remap = false
    )
    private static Vec3 gd656peek$useLeanedEyePositionForGunTuck(LivingEntity entity, float partialTick) {
        return PeekLeanEyePosition.getLeanedEyePosition(entity, partialTick);
    }
}
