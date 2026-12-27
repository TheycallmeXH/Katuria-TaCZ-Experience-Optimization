package org.mods.gd656peek.mixin.tacz;

import com.tacz.guns.entity.EntityKineticBullet.EntityResult;
import com.tacz.guns.util.EntityUtil;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;
import org.mods.gd656peek.compat.tacz.TaczPeekHitboxHelper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(
    value = {EntityUtil.class},
    remap = false
)
public abstract class EntityUtilMixin {
    @Inject(
        method = {"getHitResult"},
        at = {@At("HEAD")},
        cancellable = true
    )
    private static void gd656peek$usePeekRotatedHitbox(
        Projectile bulletEntity, Entity entity, Vec3 startVec, Vec3 endVec, CallbackInfoReturnable<EntityResult> cir
    ) {
        if (TaczPeekHitboxHelper.shouldUseCustomHitbox(entity)) {
            cir.setReturnValue(TaczPeekHitboxHelper.getHitResult(bulletEntity, entity, startVec, endVec));
        }
    }
}
