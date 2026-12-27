package org.mods.gd656peek.server;

import java.util.Map;
import java.util.Map.Entry;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraftforge.event.TickEvent.Phase;
import net.minecraftforge.event.TickEvent.ServerTickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent.PlayerLoggedInEvent;
import net.minecraftforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber.Bus;
import org.mods.gd656peek.PeekDynamics;
import org.mods.gd656peek.PeekRestrictions;
import org.mods.gd656peek.ServerConfig;
import org.mods.gd656peek.network.PeekNetworking;

@EventBusSubscriber(
    modid = "katuria_tacz_opt",
    bus = Bus.FORGE
)
public final class PeekServerRuntime {
    private static final float MAX_ANGLE_DEG = 30.0F;
    private static final float TICK_DURATION_SECONDS = 0.05F;
    private static final Map<UUID, ServerPeekState> STATES = new ConcurrentHashMap<>();

    private PeekServerRuntime() {
    }

    public static void handleClientInput(
        ServerPlayer player, float targetAngleDeg, int targetDirection, boolean automatic, float leanScale
    ) {
        if (player == null || !player.isAlive()) {
            return;
        }
        PeekRestrictions.Rules rules = PeekRestrictions.Rules.fromServerConfig();
        PeekRestrictions.AccessDecision decision = PeekRestrictions.evaluate(player, rules);
        if (decision == PeekRestrictions.AccessDecision.BLOCKED) {
            return;
        }

        int direction = Mth.clamp(targetDirection, -1, 1);
        boolean resolvedAutomatic = automatic && direction != 0;
        if (!resolvedAutomatic && !ServerConfig.keyPeekEnabled) {
            direction = 0;
            targetAngleDeg = 0.0F;
        }
        if (direction == 0) {
            targetAngleDeg = 0.0F;
        }

        ServerPeekState state = STATES.computeIfAbsent(player.getUUID(), ignored -> new ServerPeekState());
        if (!resolvedAutomatic) {
            boolean isDirectionSwitch = direction != 0
                && state.acceptedManualDirection != 0
                && direction != state.acceptedManualDirection;
            boolean bypassCooldown = isDirectionSwitch && ServerConfig.bypassCooldownOnDirectionSwitch;

            if (direction != 0 && state.peekCooldownTicks > 0 && direction != state.acceptedManualDirection && !bypassCooldown) {
                direction = 0;
                targetAngleDeg = 0.0F;
            }

            if (direction == 0) {
                state.acceptedManualDirection = 0;
            } else if (direction != state.acceptedManualDirection && (state.peekCooldownTicks <= 0 || bypassCooldown)) {
                state.acceptedManualDirection = direction;
                if (!bypassCooldown) {
                    startPeekCooldown(state);
                }
            }
        }

        float clampedScale = Float.isFinite(leanScale) ? Mth.clamp(leanScale, 0.0F, 1.0F) : 1.0F;
        if (direction == 0 || clampedScale <= 1.0E-4F) {
            direction = 0;
            targetAngleDeg = 0.0F;
            clampedScale = 0.0F;
        }

        state.requestedDirection = direction;
        state.requestedAngleDeg = direction == 0 ? 0.0F : Mth.clamp(targetAngleDeg, -MAX_ANGLE_DEG, MAX_ANGLE_DEG);
        state.requestedScale = clampedScale;
        state.automaticInput = resolvedAutomatic;
        state.idleTicks = 0;
    }

    public static void handleServerConfigReload(MinecraftServer server) {
        for (ServerPeekState state : STATES.values()) {
            if (!ServerConfig.keyPeekEnabled && !state.automaticInput) {
                state.requestedDirection = 0;
                state.requestedAngleDeg = 0.0F;
            }
        }
        PeekNetworking.broadcastServerConfig(server);
    }

    public static float getCurrentAngle(ServerPlayer player) {
        if (player == null) {
            return 0.0F;
        }
        ServerPeekState state = STATES.get(player.getUUID());
        return state == null ? 0.0F : state.angleChannel.value();
    }

    public static float getCurrentOffset(ServerPlayer player) {
        if (player == null) {
            return 0.0F;
        }
        ServerPeekState state = STATES.get(player.getUUID());
        return state == null ? 0.0F : state.offsetChannel.value();
    }

    public static boolean hasActiveBetterPeek(ServerPlayer player) {
        if (player == null || !ServerConfig.betterPeekModelEnabled) {
            return false;
        }
        if (PeekRestrictions.isServerPeekBlocked(player)) {
            return false;
        }
        ServerPeekState state = STATES.get(player.getUUID());
        return state != null
            && (Math.abs(state.angleChannel.value()) > 0.05F || Math.abs(state.offsetChannel.value()) > 0.005F);
    }

    @SubscribeEvent
    public static void onPlayerLogin(PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            PeekNetworking.sendServerConfig(player);
        }
    }

    @SubscribeEvent
    public static void onPlayerLogout(PlayerLoggedOutEvent event) {
        if (event.getEntity() != null) {
            STATES.remove(event.getEntity().getUUID());
        }
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent event) {
        if (event.phase != Phase.END || STATES.isEmpty()) {
            return;
        }
        MinecraftServer server = event.getServer();
        if (server == null) {
            return;
        }
        for (Entry<UUID, ServerPeekState> entry : STATES.entrySet()) {
            UUID uuid = entry.getKey();
            ServerPeekState state = entry.getValue();
            ServerPlayer player = server.getPlayerList().getPlayer(uuid);
            if (player != null && !player.isRemoved() && player.isAlive()) {
                updatePlayerState(player, state);
                if (state.shouldRemove()) {
                    STATES.remove(uuid);
                }
            } else {
                STATES.remove(uuid);
            }
        }
    }

    private static void updatePlayerState(ServerPlayer player, ServerPeekState state) {
        PeekRestrictions.PlayerStateSnapshot snapshot = PeekRestrictions.PlayerStateSnapshot.capture(player);
        PeekRestrictions.Rules rules = PeekRestrictions.Rules.fromServerConfig();
        PeekRestrictions.AccessDecision decision = PeekRestrictions.evaluate(snapshot, rules);

        if (decision == PeekRestrictions.AccessDecision.BLOCKED) {
            state.requestedDirection = 0;
            state.requestedAngleDeg = 0.0F;
            state.automaticInput = false;
        } else if (!ServerConfig.keyPeekEnabled && !state.automaticInput) {
            state.requestedDirection = 0;
            state.requestedAngleDeg = 0.0F;
        }

        int effectiveDirection = state.requestedDirection;
        float effectiveAngle = effectiveDirection == 0 ? 0.0F : state.requestedAngleDeg;
        PeekRestrictions.PeekPosture posture = PeekRestrictions.resolvePosture(snapshot);
        float targetOffset = decision == PeekRestrictions.AccessDecision.VISUAL_ONLY
            ? 0.0F
            : ServerConfig.offsetForDirection(effectiveDirection, posture) * state.requestedScale;

        float duration = Math.max(0.0F, (float) ServerConfig.peekDurationSeconds);
        PeekDynamics.Params params = new PeekDynamics.Params(
            Math.max(0.18F, duration),
            Math.max(0.15F, duration * 0.85F),
            0.90F,
            duration,
            0.90F,
            0.85F
        );

        float prevAngle = state.angleChannel.value();
        float prevOffset = state.offsetChannel.value();
        float nextAngle = state.angleChannel.step(effectiveAngle, TICK_DURATION_SECONDS, params);
        float nextOffset = state.offsetChannel.step(targetOffset, TICK_DURATION_SECONDS, params);

        if (Math.abs(nextAngle - prevAngle) > 5.0E-4F || Math.abs(nextOffset - prevOffset) > 5.0E-4F) {
            state.changed = true;
        }

        if (state.peekCooldownTicks > 0) {
            state.peekCooldownTicks--;
        }

        if (Math.abs(effectiveAngle) < 0.001F
            && Math.abs(nextAngle) < 0.001F
            && Math.abs(targetOffset) < 0.001F
            && Math.abs(nextOffset) < 0.001F
            && state.requestedDirection == 0) {
            state.idleTicks++;
        } else {
            state.idleTicks = 0;
        }

        state.broadcastTicks++;
        if (state.changed || state.broadcastTicks >= 10) {
            PeekNetworking.broadcastPeekState(player, nextAngle, nextOffset);
            state.broadcastTicks = 0;
            state.changed = false;
        }
    }

    private static void startPeekCooldown(ServerPeekState state) {
        state.peekCooldownTicks = secondsToTicks((float) ServerConfig.peekIntervalSeconds);
    }

    private static int secondsToTicks(float seconds) {
        return seconds <= 0.0F ? 0 : Math.max(1, Mth.ceil(seconds / TICK_DURATION_SECONDS));
    }

    private static final class ServerPeekState {
        private int requestedDirection;
        private float requestedAngleDeg;
        private float requestedScale = 1.0F;
        private final PeekDynamics.Channel angleChannel = new PeekDynamics.Channel();
        private final PeekDynamics.Channel offsetChannel = new PeekDynamics.Channel();
        private int acceptedManualDirection;
        private boolean automaticInput;
        private boolean changed;
        private int broadcastTicks;
        private int idleTicks;
        private int peekCooldownTicks;

        private boolean shouldRemove() {
            return this.idleTicks >= 80;
        }
    }
}
