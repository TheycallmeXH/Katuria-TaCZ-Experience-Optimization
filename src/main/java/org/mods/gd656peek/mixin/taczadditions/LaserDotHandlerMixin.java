package org.mods.gd656peek.mixin.taczadditions;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.mods.gd656peek.PeekLeanEyePosition;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Client-side compatibility mixin for TaCZ Additions laser dot raycasting (LaserDotHandler).
 * Shifts both local-player and remote-player laser raycast origins from the stationary feet's eye
 * position to the wall-safe leaned eye position when keepFeetStationary is active, so the projected
 * laser dot stays aligned with the leaned weapon and beam.
 */
@Pseudo
@Mixin(targets = "com.raiiiden.taczadditions.client.LaserDotHandler", remap = false)
public abstract class LaserDotHandlerMixin {
    @Redirect(
        method = "onRenderLevel",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/player/LocalPlayer;getEyePosition(F)Lnet/minecraft/world/phys/Vec3;",
            remap = true
        ),
        remap = false
    )
    private static Vec3 gd656peek$useLeanedEyePositionForLocalLaserDot(LocalPlayer player, float partialTick) {
        return PeekLeanEyePosition.getLeanedEyePosition(player, partialTick);
    }

    @Redirect(
        method = "renderEntityLaserDots",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/world/entity/LivingEntity;getEyePosition(F)Lnet/minecraft/world/phys/Vec3;",
            remap = true
        ),
        remap = false
    )
    private static Vec3 gd656peek$useLeanedEyePositionForRemoteLaserDot(LivingEntity entity, float partialTick) {
        return PeekLeanEyePosition.getLeanedEyePosition(entity, partialTick);
    }
}
