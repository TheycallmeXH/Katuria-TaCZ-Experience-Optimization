package com.katuria.taczopt.animation.door;

import com.mojang.brigadier.context.CommandContext;
import com.tacz.guns.api.item.IGun;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.fml.event.config.ModConfigEvent;
import net.minecraftforge.fml.loading.FMLEnvironment;

import java.lang.reflect.Method;

/**
 * Common/server controller for KTEO Door-Interaction Hand Animation.
 * <p>
 * Responsibilities:
 * <ul>
 *   <li>Registers OP command {@code /kteo_door_anim [on|off|toggle|status]} to control global
 *       server permission and sync it to all connected players;</li>
 *   <li>Syncs server global permission on {@link PlayerEvent.PlayerLoggedInEvent};</li>
 *   <li>Validates server-side {@link PlayerInteractEvent.RightClickBlock} interactions on eligible
 *       doors, trapdoors, and fence gates and broadcasts third-person reach packets to nearby
 *       tracking players with authoritative reach and cooldown checks;</li>
 *   <li>Forwards client-side {@link PlayerInteractEvent.RightClickBlock} events safely to
 *       {@code DoorInteractionClientRuntime} without referencing client classes on dedicated servers.</li>
 * </ul>
 */
public final class DoorInteractionController {
    private static final String COMMAND_NAME = "kteo_door_anim";
    private static final double MAX_SERVER_REACH_BLOCKS = 5.5D;
    private static final int DEFAULT_BROADCAST_DURATION_MS = 280;

    private static final DoorCooldownTracker SERVER_COOLDOWNS = new DoorCooldownTracker();
    private static boolean commonEventsRegistered = false;
    private static Method clientRightClickMethod;

    private DoorInteractionController() {
    }

    /**
     * Registers all common/server Forge event listeners. Safe to call once from {@code KaturiaTaczOptMod}.
     */
    public static synchronized void registerCommonEvents() {
        if (commonEventsRegistered) {
            return;
        }
        commonEventsRegistered = true;
        MinecraftForge.EVENT_BUS.addListener(DoorInteractionController::onRegisterCommands);
        MinecraftForge.EVENT_BUS.addListener(DoorInteractionController::onPlayerLoggedIn);
        MinecraftForge.EVENT_BUS.addListener(DoorInteractionController::onPlayerLoggedOut);
        MinecraftForge.EVENT_BUS.addListener(
                EventPriority.LOWEST,
                false,
                DoorInteractionController::onRightClickBlock
        );
    }

    /**
     * Optional ModEventBus config listener so baking stays synchronized on load & reload.
     */
    public static void onConfigLoadOrReload(ModConfigEvent event) {
        if (event == null || event.getConfig() == null) {
            return;
        }
        if (event.getConfig().getSpec() == DoorAnimationConfig.COMMON_SPEC) {
            DoorAnimationConfig.bakeCommon();
        } else if (event.getConfig().getSpec() == DoorAnimationConfig.CLIENT_SPEC) {
            DoorAnimationConfig.bakeClient();
        }
    }

    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(
                Commands.literal(COMMAND_NAME)
                        .requires(src -> src.hasPermission(2))
                        .executes(DoorInteractionController::handleToggle)
                        .then(Commands.literal("on").executes(ctx -> handleSet(ctx, true)))
                        .then(Commands.literal("off").executes(ctx -> handleSet(ctx, false)))
                        .then(Commands.literal("toggle").executes(DoorInteractionController::handleToggle))
                        .then(Commands.literal("status").executes(DoorInteractionController::handleStatus))
        );
    }

    public static void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer serverPlayer) {
            DoorInteractionGlobalState.syncTo(serverPlayer);
        }
    }

    public static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() != null) {
            SERVER_COOLDOWNS.remove(event.getEntity().getUUID());
        }
    }

    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (event == null || event.isCanceled() || event.getUseBlock() == Event.Result.DENY) {
            return;
        }
        Player player = event.getEntity();
        Level level = event.getLevel();
        BlockPos pos = event.getPos();
        if (player == null || level == null || pos == null) {
            return;
        }

        if (level.isClientSide()) {
            if (FMLEnvironment.dist.isClient()) {
                invokeClientRightClick(event);
            }
            return;
        }

        if (!(player instanceof ServerPlayer serverPlayer)) {
            return;
        }
        MinecraftServer server = serverPlayer.getServer();
        if (!DoorAnimationConfig.broadcastThirdPersonReach || !DoorInteractionGlobalState.isServerEnabled(server)) {
            return;
        }
        if (!serverPlayer.isAlive()
                || serverPlayer.isSpectator()
                || serverPlayer.isSleeping()
                || serverPlayer.isInvisible()) {
            return;
        }
        // Only broadcast door-reach animation when holding a TaCZ gun (vanilla/non-TaCZ items keep standard interaction)
        if (IGun.getIGunOrNull(serverPlayer.getMainHandItem()) == null) {
            return;
        }
        boolean sneakSecondaryUse = serverPlayer.isSecondaryUseActive()
                && (!serverPlayer.getMainHandItem().isEmpty() || !serverPlayer.getOffhandItem().isEmpty());
        if (sneakSecondaryUse) {
            return;
        }

        BlockState state = level.getBlockState(pos);
        DoorBlockClassifier.DoorKind kind = DoorBlockClassifier.classify(state, DoorBlockClassifier.Options.DEFAULT);
        if (kind == DoorBlockClassifier.DoorKind.NONE) {
            return;
        }
        if (!DoorBlockClassifier.isWithinReach(
                serverPlayer.getX(),
                serverPlayer.getEyeY(),
                serverPlayer.getZ(),
                pos.getX(),
                pos.getY(),
                pos.getZ(),
                MAX_SERVER_REACH_BLOCKS
        )) {
            return;
        }

        long nowMs = System.currentTimeMillis();
        long posKey = DoorCooldownTracker.packBlockPos(pos.getX(), pos.getY(), pos.getZ());
        if (!SERVER_COOLDOWNS.tryAcquire(serverPlayer.getUUID(), posKey, nowMs, DoorAnimationConfig.serverMinCooldownMs)) {
            return;
        }

        boolean reachWithLeftArm = resolveReachArmIsLeft(serverPlayer);
        int durationMs = DoorReachCurve.recommendedDurationMs(DEFAULT_BROADCAST_DURATION_MS, kind);
        DoorInteractionNetwork.broadcastReachToTrackers(
                serverPlayer,
                durationMs,
                kind,
                reachWithLeftArm
        );
    }

    /**
     * Resolves which arm should perform the door reach:
     * <ul>
     *   <li>When holding a TaCZ gun: always the support (left) arm, since TaCZ guns are held
     *       right-handed across first-person models and {@code tacz_first_to_third}.</li>
     *   <li>Otherwise: the player's off-hand arm (left arm for right-handed players, right arm for
     *       left-handed players).</li>
     * </ul>
     */
    public static boolean resolveReachArmIsLeft(Player player) {
        if (player == null) {
            return true;
        }
        if (IGun.getIGunOrNull(player.getMainHandItem()) != null) {
            return true;
        }
        return player.getMainArm() == HumanoidArm.RIGHT;
    }

    private static int handleToggle(CommandContext<CommandSourceStack> ctx) {
        MinecraftServer server = ctx.getSource().getServer();
        boolean next = DoorInteractionGlobalState.toggle(server);
        ctx.getSource().sendSuccess(
                () -> Component.literal("KTEO door hand animation is now " + (next ? "ENABLED" : "DISABLED")),
                true
        );
        return 1;
    }

    private static int handleSet(CommandContext<CommandSourceStack> ctx, boolean enabled) {
        MinecraftServer server = ctx.getSource().getServer();
        DoorInteractionGlobalState.setServerEnabled(server, enabled);
        ctx.getSource().sendSuccess(
                () -> Component.literal("KTEO door hand animation set to " + (enabled ? "ENABLED" : "DISABLED")),
                true
        );
        return 1;
    }

    private static int handleStatus(CommandContext<CommandSourceStack> ctx) {
        boolean enabled = DoorInteractionGlobalState.isServerEnabled(ctx.getSource().getServer());
        ctx.getSource().sendSuccess(
                () -> Component.literal("KTEO door hand animation status: " + (enabled ? "ENABLED" : "DISABLED")),
                false
        );
        return 1;
    }

    private static void invokeClientRightClick(PlayerInteractEvent.RightClickBlock event) {
        try {
            if (clientRightClickMethod == null) {
                Class<?> clazz = Class.forName("com.katuria.taczopt.animation.door.DoorInteractionClientRuntime");
                clientRightClickMethod = clazz.getMethod(
                        "onClientRightClickBlock", PlayerInteractEvent.RightClickBlock.class
                );
            }
            clientRightClickMethod.invoke(null, event);
        } catch (Exception ignored) {
        }
    }
}
