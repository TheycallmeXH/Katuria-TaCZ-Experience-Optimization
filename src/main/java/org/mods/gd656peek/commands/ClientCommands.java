package org.mods.gd656peek.commands;

import com.katuria.taczopt.animation.door.DoorAnimationConfig;
import com.katuria.taczopt.animation.legs.LegMovementConfig;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.ztweaks.client.ThemeRegistry;
import com.ztweaks.client.ZtUi;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber.Bus;
import org.mods.gd656peek.Config;

@EventBusSubscriber(
    modid = "katuria_tacz_opt",
    bus = Bus.FORGE,
    value = {Dist.CLIENT}
)
public final class ClientCommands {
    private ClientCommands() {
    }

    @SubscribeEvent
    public static void registerCommands(RegisterClientCommandsEvent event) {
        CommandDispatcher<CommandSourceStack> dispatcher = event.getDispatcher();
        dispatcher.register(buildReloadCommand("kteo", "reload"));
        dispatcher.register(buildReloadCommand("gdp", "clientreload"));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> buildReloadCommand(String root, String sub) {
        return Commands.literal(root)
            .then(
                Commands.literal(sub)
                    .executes(context -> {
                        boolean reloaded = Config.reloadFromDisk();
                        LegMovementConfig.bake();
                        DoorAnimationConfig.bakeClient();
                        ThemeRegistry.invalidate();
                        ZtUi.refresh();
                        if (reloaded) {
                            context.getSource().sendSystemMessage(
                                Component.literal("[Katuria's TacZ Optimization] 客户端配置与主题已重载")
                            );
                            return 1;
                        } else {
                            context.getSource().sendSystemMessage(
                                Component.literal("[Katuria's TacZ Optimization] 客户端配置重载失败")
                            );
                            return 0;
                        }
                    })
            );
    }
}
