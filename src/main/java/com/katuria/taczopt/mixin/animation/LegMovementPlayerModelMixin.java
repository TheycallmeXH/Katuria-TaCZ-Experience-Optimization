package com.katuria.taczopt.mixin.animation;

import com.katuria.taczopt.animation.legs.LegMovementController;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Applies KTEO's 8-way tactical leg movement animation after vanilla, TaCZ, ParCool, and
 * player-animation-lib (priority 2000) have completed {@code PlayerModel.setupAnim}.
 * <p>
 * Priority 2100 guarantees:
 * <ul>
 *   <li>Runs AFTER {@code ParCool} (HEAD cancellable / TAIL prio 1000) — if ParCool cancels setupAnim, this never runs.</li>
 *   <li>Runs AFTER {@code TaCZ} / {@code lrtactical} (prio 1000) and {@code player-animation-lib} (prio 2000).</li>
 *   <li>Runs BEFORE {@code tacz_first_to_third} {@code LivingEntityRendererMixin} (prio 1100 AFTER setupAnim)
 *       and never touches arms/torso/head.</li>
 *   <li>Automatically animates {@code FirstBody} first-person legs (which invoke {@code setupAnim} directly).</li>
 * </ul>
 */
@Mixin(value = PlayerModel.class, priority = 2100)
public abstract class LegMovementPlayerModelMixin<T extends LivingEntity> {
    @Inject(
            method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V",
            at = @At("TAIL")
    )
    private void kteo$applyDirectionalLegMovement(
            T entity,
            float limbSwing,
            float limbSwingAmount,
            float ageInTicks,
            float netHeadYaw,
            float headPitch,
            CallbackInfo ci
    ) {
        if (entity instanceof AbstractClientPlayer clientPlayer) {
            LegMovementController.applyAfterSetupAnim(clientPlayer, (PlayerModel<?>) (Object) this);
        }
    }
}
