package org.mods.gd656peek.server;

import com.katuria.taczopt.GunWeight;
import com.tacz.guns.entity.EntityKineticBullet;
import java.util.Map;
import java.util.Map.Entry;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.event.TickEvent.Phase;
import net.minecraftforge.event.TickEvent.ServerTickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent.PlayerLoggedInEvent;
import net.minecraftforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber.Bus;
import org.mods.gd656peek.PeekDynamics;
import org.mods.gd656peek.PeekMath;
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

    public interface LaunchState {
        boolean kteo$hasSampledLean();
    }

    // Fallback for crossbows and modded weapons that set velocity directly.
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onProjectileSpawn(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide || event.loadedFromDisk()
                || !(event.getEntity() instanceof Projectile shot)
                || (shot instanceof LaunchState state && state.kteo$hasSampledLean())) {
            return;
        }
        if (shot.getOwner() instanceof ServerPlayer player) {
            offsetLaunch(shot, player);
        }
    }

    public static void offsetLaunch(Projectile shot, ServerPlayer player) {
        if (!ServerConfig.keepFeetStationary || shot instanceof EntityKineticBullet
                || shot.tickCount != 0 || shot.isAddedToWorld() || shot.getDeltaMovement().lengthSqr() < 1.0E-6
                || player.level() != shot.level() || !player.isAlive() || player.isSpectator()) return;
        float offset = getCurrentOffset(player);
        if (!Float.isFinite(offset) || Math.abs(offset) <= 0.005F) {
            return;
        }
        Vec3 eye = player.getEyePosition();
        Vec3 origin = shot.position();
        if (origin.distanceToSqr(eye) > 1.1) {
            return;
        }
        float yaw = player.getYRot();
        Vec3 eyeShift = PeekMath.computeWallSafeLeanShift(shot.level(), player, eye, yaw, offset, 0.18);
        Vec3 muzzleShift = PeekMath.computeWallSafeLeanShift(shot.level(), player, origin, yaw, offset, 0.18);
        Vec3 next = PeekMath.projectileOrigin(origin, eye, eyeShift, muzzleShift);
        if (next != origin) {
            shot.setPos(next.x, next.y, next.z);
        }
    }

    public static void handleClientInput(
        ServerPlayer player, float targetAngleDeg, int targetDirection, boolean automatic, float leanScale
    ) {
        if (player == null || !player.isAlive()) {
            return;
        }
        // Releases must also work while parkour blocks new input. Older clients send idle heartbeats.
        if (targetDirection == 0 || (!automatic && !ServerConfig.keyPeekEnabled)) {
            ServerPeekState state = STATES.get(player.getUUID());
            if (state != null) {
                state.release();
            }
            return;
        }
        PeekRestrictions.Rules rules = PeekRestrictions.Rules.fromServerConfig();
        PeekRestrictions.AccessDecision decision = PeekRestrictions.evaluate(player, rules);
        if (decision == PeekRestrictions.AccessDecision.BLOCKED) {
            return;
        }

        int direction = Mth.clamp(targetDirection, -1, 1);
        ServerPeekState state = STATES.computeIfAbsent(player.getUUID(), ignored -> new ServerPeekState());
        if (!automatic) {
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
        state.automaticInput = automatic;
    }

    public static void handleServerConfigReload(MinecraftServer server) {
        for (ServerPeekState state : STATES.values()) {
            if (!ServerConfig.keyPeekEnabled && !state.automaticInput) {
                state.release();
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
        ServerPeekState state = STATES.get(player.getUUID());
        return state != null
            && (Math.abs(state.angleChannel.value()) > 0.05F || Math.abs(state.offsetChannel.value()) > 0.005F)
            && !PeekRestrictions.isServerPeekBlocked(player);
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
        if (state.peekCooldownTicks > 0) {
            state.peekCooldownTicks--;
        }
        if (state.atRest()) {
            return;
        }
        float targetOffset = 0.0F;
        if (state.requestedDirection != 0) {
            PeekRestrictions.PlayerStateSnapshot snapshot = PeekRestrictions.PlayerStateSnapshot.capture(player);
            PeekRestrictions.AccessDecision decision = PeekRestrictions.evaluate(snapshot, PeekRestrictions.Rules.fromServerConfig());
            if (decision == PeekRestrictions.AccessDecision.BLOCKED || (!ServerConfig.keyPeekEnabled && !state.automaticInput)) {
                state.release();
            } else if (decision == PeekRestrictions.AccessDecision.ALLOWED) {
                targetOffset = ServerConfig.offsetForDirection(state.requestedDirection, PeekRestrictions.resolvePosture(snapshot))
                    * state.requestedScale;
            }
        }

        float duration = Math.max(0.0F, (float) ServerConfig.peekDurationSeconds);
        float weightScale = state.requestedDirection != 0 && ServerConfig.peekWeightStrength > 0
            ? GunWeight.peekDuration(GunWeight.equipped(player), ServerConfig.peekWeightStrength) : 1.0F;
        PeekDynamics.Params params = new PeekDynamics.Params(
            Math.max(0.18F, duration),
            Math.max(0.15F, duration * 0.85F),
            0.90F,
            duration,
            0.90F,
            0.85F,
            weightScale
        );

        if (state.advanceAndShouldBroadcast(targetOffset, params)) {
            PeekNetworking.broadcastPeekState(player, state.angleChannel.value(), state.offsetChannel.value());
        }
    }

    private static void startPeekCooldown(ServerPeekState state) {
        state.peekCooldownTicks = secondsToTicks((float) ServerConfig.peekIntervalSeconds);
    }

    private static int secondsToTicks(float seconds) {
        return seconds <= 0.0F ? 0 : Math.max(1, Mth.ceil(seconds / TICK_DURATION_SECONDS));
    }

    static final class ServerPeekState {
        int requestedDirection;
        float requestedAngleDeg;
        private float requestedScale = 1.0F;
        private final PeekDynamics.Channel angleChannel = new PeekDynamics.Channel();
        private final PeekDynamics.Channel offsetChannel = new PeekDynamics.Channel();
        private int acceptedManualDirection;
        private boolean automaticInput;
        private int broadcastTicks;
        int peekCooldownTicks;

        void release() {
            requestedDirection = 0;
            requestedAngleDeg = 0.0F;
            requestedScale = 0.0F;
            acceptedManualDirection = 0;
            automaticInput = false;
        }

        boolean advanceAndShouldBroadcast(float targetOffset, PeekDynamics.Params params) {
            float prevAngle = angleChannel.value();
            float prevOffset = offsetChannel.value();
            float nextAngle = angleChannel.step(requestedAngleDeg, TICK_DURATION_SECONDS, params);
            float nextOffset = offsetChannel.step(targetOffset, TICK_DURATION_SECONDS, params);
            // The final snap can be smaller than the delta threshold. Always publish exact center.
            broadcastTicks++;
            if (Math.abs(nextAngle - prevAngle) > 5.0E-4F || Math.abs(nextOffset - prevOffset) > 5.0E-4F
                || broadcastTicks >= 10 || atRest()) {
                broadcastTicks = 0;
                return true;
            }
            return false;
        }

        boolean atRest() {
            return requestedDirection == 0 && angleChannel.isSettledAt(0.0F) && offsetChannel.isSettledAt(0.0F);
        }

        boolean shouldRemove() {
            return peekCooldownTicks == 0 && atRest();
        }
    }
}
