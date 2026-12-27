package org.mods.gd656peek.commands;

import com.katuria.taczopt.animation.door.DoorAnimationConfig;
import com.katuria.taczopt.animation.door.DoorInteractionGlobalState;
import com.katuria.taczopt.animation.door.DoorInteractionNetwork;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber.Bus;
import org.mods.gd656peek.ServerConfig;
import org.mods.gd656peek.server.PeekServerRuntime;

@EventBusSubscriber(
    modid = "katuria_tacz_opt",
    bus = Bus.FORGE
)
public final class ModCommands {
    private ModCommands() {
    }

    @SubscribeEvent
    public static void registerCommands(RegisterCommandsEvent event) {
        CommandDispatcher<CommandSourceStack> dispatcher = event.getDispatcher();
        dispatcher.register(buildServerReloadCommand("kteo"));
        dispatcher.register(buildServerReloadCommand("gdp"));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> buildServerReloadCommand(String root) {
        return Commands.literal(root)
            .then(
                Commands.literal("serverreload")
                    .requires(source -> source.hasPermission(2))
                    .executes(context -> {
                        boolean reloaded = ServerConfig.reloadFromDisk(context.getSource().getServer());
                        DoorAnimationConfig.bakeCommon();
                        DoorInteractionNetwork.broadcastGlobalState(
                            context.getSource().getServer(),
                            DoorInteractionGlobalState.isServerEnabled(context.getSource().getServer())
                        );
                        if (reloaded) {
                            PeekServerRuntime.handleServerConfigReload(context.getSource().getServer());
                            context.getSource().sendSystemMessage(
                                Component.literal("[Katuria's TacZ Optimization] 服务端探头规则已重载并同步")
                            );
                            return 1;
                        } else {
                            context.getSource().sendSystemMessage(
                                Component.literal("[Katuria's TacZ Optimization] 服务端配置重载失败")
                            );
                            return 0;
                        }
                    })
            );
    }
}
