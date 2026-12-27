package org.mods.gd656peek.mixin.client;

import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.Vec3;
import org.mods.gd656peek.client.PeekHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Camera.class)
public abstract class CameraMixin {
    @Shadow
    private boolean detached;

    @Shadow
    public abstract Vec3 getPosition();

    @Shadow
    public abstract float getXRot();

    @Shadow
    public abstract float getYRot();

    @Shadow
    protected abstract void setPosition(double x, double y, double z);

    @Inject(method = "setup", at = @At("TAIL"))
    private void gd656peek$applyFirstPersonPeekCameraOffset(
        BlockGetter level,
        Entity entity,
        boolean detached,
        boolean thirdPersonReverse,
        float partialTick,
        CallbackInfo ci
    ) {
        if (this.detached || detached) {
            PeekHandler.recordThirdPersonCameraPose(this.getPosition(), this.getXRot(), this.getYRot());
            return;
        }
        Vec3 pos = this.getPosition();
        Vec3 shift = PeekHandler.computeFirstPersonCameraShift(level, entity, pos, partialTick);
        if (shift.lengthSqr() > 1.0E-8) {
            this.setPosition(pos.x + shift.x, pos.y + shift.y, pos.z + shift.z);
        }
        PeekHandler.recordFirstPersonCameraPose(this.getPosition(), this.getXRot(), this.getYRot());
    }
}
