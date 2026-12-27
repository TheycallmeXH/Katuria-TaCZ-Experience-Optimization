package org.mods.gd656peek.client.config;

import com.ztweaks.client.ZtConfigScreen;
import java.lang.reflect.Method;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraftforge.fml.ModList;

/**
 * Zero-hard-dependency reflection bridge for the unified Cloth Config screen,
 * with graceful fallback to {@link ZtConfigScreen} when Cloth Config is absent.
 */
public final class ClothConfigBridge {
    private static final String FACTORY_CLASS = "com.katuria.taczopt.client.config.UnifiedConfigScreenFactory";

    private ClothConfigBridge() {
    }

    public static boolean isClothConfigLoaded() {
        try {
            ModList modList = ModList.get();
            return modList != null && modList.isLoaded("cloth_config");
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static void openConfigScreen(Screen parent) {
        Minecraft mc = Minecraft.getInstance();
        Screen screen = createScreen(parent);
        if (screen != null) {
            mc.setScreen(screen);
        }
    }

    public static Screen createScreen(Screen parent) {
        if (!isClothConfigLoaded()) {
            return new ZtConfigScreen(parent);
        }
        try {
            Class<?> factory = Class.forName(FACTORY_CLASS);
            Method method = factory.getMethod("create", Screen.class);
            Object result = method.invoke(null, parent);
            return result instanceof Screen screen ? screen : new ZtConfigScreen(parent);
        } catch (Throwable ignored) {
            return new ZtConfigScreen(parent);
        }
    }
}
