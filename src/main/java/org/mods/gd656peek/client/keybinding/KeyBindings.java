package org.mods.gd656peek.client.keybinding;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber.Bus;

@EventBusSubscriber(
    modid = "katuria_tacz_opt",
    bus = Bus.MOD,
    value = {Dist.CLIENT}
)
public class KeyBindings {
    public static final KeyMapping PEEK_LEFT = new KeyMapping(
        "key.gd656peek.peek_left", InputConstants.KEY_Q, "category.katuria_tacz_opt.main"
    );
    public static final KeyMapping PEEK_RIGHT = new KeyMapping(
        "key.gd656peek.peek_right", InputConstants.KEY_E, "category.katuria_tacz_opt.main"
    );
    public static final KeyMapping OPEN_CONFIG = new KeyMapping(
        "key.katuria_tacz_opt.open_config", InputConstants.UNKNOWN.getValue(), "category.katuria_tacz_opt.main"
    );
    public static final KeyMapping HOLD_BREATH = new KeyMapping(
        "key.katuria_tacz_opt.hold_breath", InputConstants.KEY_LALT, "category.katuria_tacz_opt.main"
    );

    @SubscribeEvent
    public static void registerKeyMappings(RegisterKeyMappingsEvent event) {
        event.register(PEEK_LEFT);
        event.register(PEEK_RIGHT);
        event.register(OPEN_CONFIG);
        event.register(HOLD_BREATH);
    }
}
