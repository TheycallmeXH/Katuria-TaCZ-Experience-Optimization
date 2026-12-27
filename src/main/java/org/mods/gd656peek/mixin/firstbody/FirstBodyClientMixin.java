package org.mods.gd656peek.mixin.firstbody;

import org.mods.gd656peek.client.PeekHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/**
 * Compatibility mixin for First Body (modId: firstbody, class firstbody.Client).
 * First Body hides the rendered first-person body whenever horizontal distance squared between the
 * player entity's feet and the camera exceeds 0.36 (0.60 blocks) as a detached/freecam guard.
 * When keepFeetStationary is active and the player leans further than 0.60 blocks (e.g. 0.85 blocks),
 * expand that horizontal threshold strictly by the active lean shift so the first-person body stays
 * visible while leaning without disabling freecam protection.
 */
@Pseudo
@Mixin(targets = "firstbody.Client", remap = false)
public abstract class FirstBodyClientMixin {
    @ModifyConstant(
        method = "render",
        constant = @Constant(doubleValue = 0.36D),
        remap = false
    )
    private static double gd656peek$expandFirstBodyHorizontalGuardDuringLean(double originalThresholdSq) {
        return PeekHandler.getFirstBodyHorizontalThresholdSq(originalThresholdSq);
    }
}
