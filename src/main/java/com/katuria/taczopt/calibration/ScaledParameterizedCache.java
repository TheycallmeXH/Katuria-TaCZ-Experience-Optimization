package com.katuria.taczopt.calibration;

import com.tacz.guns.api.modifier.ParameterizedCache;
import java.util.List;

/**
 * Delegating {@link ParameterizedCache} wrapper that scales recoil evaluation cleanly without
 * discarding any existing TaCZ attachment modifiers or compiled Lua scripts.
 * <p>
 * Dedicated-server-safe: zero client class references.
 */
public final class ScaledParameterizedCache<T> extends ParameterizedCache<T> {
    private final ParameterizedCache<T> delegate;
    private final double scale;

    public ScaledParameterizedCache(ParameterizedCache<T> delegate, double scale) {
        super(List.of(), delegate.getDefaultValue());
        this.delegate = delegate;
        this.scale = Double.isFinite(scale) ? Math.max(0.0, scale) : 1.0;
    }

    @Override
    public T getDefaultValue() {
        return delegate.getDefaultValue();
    }

    @Override
    public double eval(double input) {
        return delegate.eval(input) * scale;
    }

    @Override
    public double eval(double input, double extraAddend, double extraPercent, double extraMultiplier) {
        return delegate.eval(input, extraAddend, extraPercent, extraMultiplier) * scale;
    }
}
