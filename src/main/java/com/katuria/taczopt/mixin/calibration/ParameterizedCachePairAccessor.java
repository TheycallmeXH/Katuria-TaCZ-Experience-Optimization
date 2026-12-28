package com.katuria.taczopt.mixin.calibration;

import com.tacz.guns.api.modifier.ParameterizedCache;
import com.tacz.guns.api.modifier.ParameterizedCachePair;
import it.unimi.dsi.fastutil.Pair;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(value = ParameterizedCachePair.class, remap = false)
public interface ParameterizedCachePairAccessor {
    @Invoker("<init>")
    static <L, R> ParameterizedCachePair<L, R> kteo$create(Pair<ParameterizedCache<L>, ParameterizedCache<R>> pair) {
        throw new AssertionError();
    }
}
