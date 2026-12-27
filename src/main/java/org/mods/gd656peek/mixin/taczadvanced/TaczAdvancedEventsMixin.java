package org.mods.gd656peek.mixin.taczadvanced;

import com.katuria.taczopt.animation.legs.LegMovementCompat;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import org.mods.gd656peek.PeekLeanEyePosition;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Compatibility mixin for Tactical Movement Renewed (modId: taczadvanced, com.corrinedev.taczadvanced.Events).
 * Redirects its 1-block forward wall-tuck raycast origin in tick() and renderHand() from the stationary
 * player feet's eye position to the wall-safe leaned eye position when keepFeetStationary is active.
 */
@Pseudo
@Mixin(targets = "com.corrinedev.taczadvanced.Events", remap = false)
public abstract class TaczAdvancedEventsMixin {
    // 1.0.0 applies the local key state to every ticking player, even remote players.
    @Inject(method = "tickplayer", at = @At("HEAD"), cancellable = true, require = 0)
    private static void kteo$guardCrawl(TickEvent.PlayerTickEvent event, CallbackInfo ci) {
        if (!LegMovementCompat.allowAdvancedCrawl(event.player)) {
            ci.cancel();
        }
    }

    @Redirect(
        method = {"tick", "renderHand"},
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/world/entity/player/Player;getEyePosition(F)Lnet/minecraft/world/phys/Vec3;",
            remap = true
        ),
        remap = false
    )
    private static Vec3 gd656peek$useLeanedEyePositionForTaczAdvancedWallTuck(Player player, float partialTick) {
        return PeekLeanEyePosition.getLeanedEyePosition(player, partialTick);
    }
}
