package com.katuria.taczopt.mixin.magcheck;

import com.tacz.guns.client.model.bedrock.BedrockPart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Exposes {@link BedrockPart}'s parent reference so the Tactical Magazine Check engine can walk
 * upward from {@code magazine} to locate the live animated magazine bone and build its exact
 * root-to-magazine transform chain for 2D HUD projection.
 */
@Mixin(value = BedrockPart.class, remap = false)
public interface BedrockPartAccessor {
    @Accessor("parent")
    BedrockPart kteo$getParent();
}
