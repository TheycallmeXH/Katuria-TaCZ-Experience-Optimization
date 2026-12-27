package com.katuria.taczopt.mixin.muzzle;

import com.katuria.taczopt.muzzle.MuzzleGlowRenderer;
import com.mojang.blaze3d.vertex.PoseStack;
import com.tacz.guns.client.renderer.external.ExternalGunAppearance;
import net.minecraft.client.renderer.MultiBufferSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Renders the heated emissive glow overlay on third-person guns when TaCZ's static VBO fast-path
 * ({@code ExternalGunItemVboRenderer}) bypasses {@code BedrockGunModel.render}.
 */
@Pseudo
@Mixin(targets = "com.tacz.guns.client.renderer.external.ExternalGunEffects", remap = false, priority = 1050)
public abstract class ExternalGunEffectsMuzzleMixin {
    @Inject(
            method = "renderThirdPerson(Lcom/tacz/guns/client/renderer/external/ExternalGunAppearance$Snapshot;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;II)V",
            at = @At("RETURN"),
            remap = false,
            require = 0
    )
    private static void kteo$afterExternalThirdPerson(
            ExternalGunAppearance.Snapshot snapshot,
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int light,
            int overlay,
            CallbackInfo ci
    ) {
        MuzzleGlowRenderer.onExternalThirdPersonRendered(snapshot, poseStack, bufferSource, overlay);
    }
}
