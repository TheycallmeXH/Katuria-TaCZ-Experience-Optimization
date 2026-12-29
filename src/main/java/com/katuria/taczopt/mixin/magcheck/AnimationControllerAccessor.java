package com.katuria.taczopt.mixin.magcheck;

import com.tacz.guns.api.client.animation.AnimationController;
import com.tacz.guns.api.client.animation.ObjectAnimation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.Map;

/**
 * Exposes {@link AnimationController}'s loaded animation prototype map so the Tactical Magazine
 * Check synthesizer can inspect reload keyframes and audio channels directly without reflection.
 */
@Mixin(value = AnimationController.class, remap = false)
public interface AnimationControllerAccessor {
    @Accessor("prototypes")
    Map<String, ObjectAnimation> kteo$getPrototypes();
}
