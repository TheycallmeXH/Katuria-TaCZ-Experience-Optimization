package org.mods.gd656peek.client;

import java.lang.reflect.Method;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.fml.ModList;

public final class PlayerAnimatorBridge {
    private static final String IMPL_CLASS = "org.mods.gd656peek.client.PlayerAnimatorCompatImpl";
    private static boolean initialized;
    private static boolean available;
    private static Method shouldSuppressLegacyTransformMethod;

    private PlayerAnimatorBridge() {
    }

    public static void initializeIfPresent() {
        if (!initialized) {
            initialized = true;
            if (ModList.get().isLoaded("playeranimator")) {
                try {
                    Class<?> clazz = Class.forName("org.mods.gd656peek.client.PlayerAnimatorCompatImpl");
                    clazz.getMethod("initialize").invoke(null);
                    shouldSuppressLegacyTransformMethod = clazz.getMethod("shouldSuppressLegacyTransform", Player.class);
                    available = true;
                } catch (ReflectiveOperationException var1) {
                    available = false;
                    shouldSuppressLegacyTransformMethod = null;
                }
            }
        }
    }

    public static boolean shouldSuppressLegacyTransform(Player player) {
        if (available && player != null) {
            try {
                return Boolean.TRUE.equals(shouldSuppressLegacyTransformMethod.invoke(null, player));
            } catch (ReflectiveOperationException var2) {
                return false;
            }
        } else {
            return false;
        }
    }
}
