package org.mods.gd656peek.mixin;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import org.mods.gd656peek.server.PeekServerRuntime;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Projectile.class)
public abstract class ProjectileLaunchMixin implements PeekServerRuntime.LaunchState {
    @Unique private boolean kteo$sampledLean;

    @Override
    public boolean kteo$hasSampledLean() {
        return kteo$sampledLean;
    }

    // MoreBows may queue fully aimed arrows for later spawning. Freeze even a neutral lean at release.
    @Inject(method = "shootFromRotation", at = @At("TAIL"))
    private void kteo$sampleAtRelease(Entity shooter, float pitch, float yaw, float roll,
                                     float speed, float spread, CallbackInfo ci) {
        if (!kteo$sampledLean && shooter instanceof ServerPlayer player) {
            kteo$sampledLean = true;
            PeekServerRuntime.offsetLaunch((Projectile) (Object) this, player);
        }
    }
}
