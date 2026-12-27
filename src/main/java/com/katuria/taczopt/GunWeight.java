package com.katuria.taczopt;

import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.item.IGun;
import net.minecraft.world.entity.player.Player;

/** Shared by local camera dynamics, server hitboxes and ADS fatigue. */
public final class GunWeight {
    private static final float REFERENCE = 3.5F;

    private GunWeight() {}

    public static float equipped(Player player) {
        var stack = player.getMainHandItem();
        if (!(stack.getItem() instanceof IGun gun)) return REFERENCE;
        try {
            var id = gun.getGunId(stack);
            var index = TimelessAPI.getCommonGunIndex(id).orElse(null);
            if (index == null || index.getGunData() == null) return REFERENCE;
            float base = index.getGunData().getWeight();
            // A missing base defaults to zero. A scope alone must not count as an ultralight gun.
            if (!(base > 0) || !Float.isFinite(base)) return REFERENCE;
            var operator = IGunOperator.fromLivingEntity(player);
            var cache = operator.getCacheProperty();
            if (cache == null) return base;
            var holder = operator.getDataHolder();
            if (holder != null && holder.currentGunId != null && !id.equals(holder.currentGunId)) return base;
            try {
                // TaCZ already applies attachments, including negative modifiers, to this total.
                Object total = cache.getCache("weight_modifier");
                if (total instanceof Number number) {
                    float value = number.floatValue();
                    if (Float.isFinite(value) && value > 0) return value;
                }
            } catch (RuntimeException ignored) {
                // getCache dereferences missing entries during draw/reload.
            }
            return base;
        } catch (RuntimeException | LinkageError ignored) {
            return REFERENCE;
        }
    }

    // The installed packs have a median of 3.5. Diminishing returns bound extreme weights.
    private static double load(float weight, double strength) {
        if (!(weight > 0) || !Float.isFinite(weight) || !Double.isFinite(strength)) return 0;
        double delta = (double) weight - REFERENCE;
        return Math.max(0, Math.min(2, strength)) * delta / (3 + Math.abs(delta));
    }

    public static float peekDuration(float weight, double strength) {
        return (float) Math.max(0.80, Math.min(1.40, 1 + 0.32 * load(weight, strength)));
    }

    public static double effort(float weight, double strength) {
        return Math.max(0.65, Math.min(1.65, 1 + 0.55 * load(weight, strength)));
    }
}
