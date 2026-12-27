package com.txttext.taczlabs.config.clothconfig;

import com.katuria.taczopt.client.config.UnifiedConfigScreenFactory;
import net.minecraft.client.gui.screens.Screen;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

@OnlyIn(Dist.CLIENT)
public class ClothConfig {
    public static Screen createConfigScreen(Screen parent) {
        return UnifiedConfigScreenFactory.create(parent);
    }

    public static void register() {
        // Unified ConfigScreenFactory is registered once by KaturiaTaczOptMod.
    }
}
