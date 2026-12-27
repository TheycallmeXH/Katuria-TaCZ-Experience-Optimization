package com.katuria.taczopt.animation.door;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.lang.reflect.Method;
import java.util.function.Supplier;

/**
 * Optional-safe Forge {@link SimpleChannel} for synchronizing global door-interaction permission
 * and broadcasting third-person arm reach animations to nearby tracking players.
 * <p>
 * Uses {@link NetworkRegistry#acceptMissingOr} on both client and server so clients never fail
 * login handshakes against servers that lack this optional channel, while still providing full
 * multiplayer sync whenever both sides have KTEO installed.
 */
public final class DoorInteractionNetwork {
    private static final String PROTOCOL = "1";
    private static final SimpleChannel CHANNEL = NetworkRegistry.ChannelBuilder
            .named(new ResourceLocation("katuria_tacz_opt", "door_anim"))
            .networkProtocolVersion(() -> PROTOCOL)
            .clientAcceptedVersions(NetworkRegistry.acceptMissingOr(PROTOCOL::equals))
            .serverAcceptedVersions(NetworkRegistry.acceptMissingOr(PROTOCOL::equals))
            .simpleChannel();

    private static boolean registered = false;
    private static int nextId = 0;

    private static Method clientGlobalStateMethod;
    private static Method clientRemoteReachMethod;

    private DoorInteractionNetwork() {
    }

    public static String getProtocolVersion() {
        return PROTOCOL;
    }

    public static synchronized void register() {
        if (registered) {
            return;
        }
        registered = true;
        CHANNEL.messageBuilder(DoorGlobalStateSyncPacket.class, nextId++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(DoorGlobalStateSyncPacket::encode)
                .decoder(DoorGlobalStateSyncPacket::decode)
                .consumerMainThread(DoorInteractionNetwork::handleGlobalState)
                .add();
        CHANNEL.messageBuilder(DoorReachBroadcastPacket.class, nextId++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(DoorReachBroadcastPacket::encode)
                .decoder(DoorReachBroadcastPacket::decode)
                .consumerMainThread(DoorInteractionNetwork::handleReachBroadcast)
                .add();
    }

    public static void sendGlobalState(ServerPlayer player, boolean enabled) {
        if (player == null || !registered) {
            return;
        }
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new DoorGlobalStateSyncPacket(enabled));
    }

    public static void broadcastGlobalState(MinecraftServer server, boolean enabled) {
        if (server == null || !registered) {
            return;
        }
        DoorGlobalStateSyncPacket packet = new DoorGlobalStateSyncPacket(enabled);
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), packet);
        }
    }

    /**
     * Broadcasts a validated door-reach animation to all players tracking {@code source} (excluding
     * {@code source} itself, which already triggered locally for zero-latency first-person feedback).
     */
    public static void broadcastReachToTrackers(
            ServerPlayer source,
            int durationMs,
            DoorBlockClassifier.DoorKind kind,
            boolean reachWithLeftArm
    ) {
        if (source == null || !registered) {
            return;
        }
        int clampedDuration = Math.max(140, Math.min(600, durationMs));
        byte kindOrd = (byte) (kind == null ? DoorBlockClassifier.DoorKind.DOOR.ordinal() : kind.ordinal());
        DoorReachBroadcastPacket packet = new DoorReachBroadcastPacket(
                source.getId(),
                clampedDuration,
                kindOrd,
                reachWithLeftArm
        );
        CHANNEL.send(PacketDistributor.TRACKING_ENTITY.with(() -> source), packet);
    }

    private static void handleGlobalState(
            DoorGlobalStateSyncPacket packet,
            Supplier<NetworkEvent.Context> contextSupplier
    ) {
        NetworkEvent.Context ctx = contextSupplier.get();
        if (FMLEnvironment.dist.isClient()) {
            invokeClientGlobalState(packet.enabled());
        }
        ctx.setPacketHandled(true);
    }

    private static void handleReachBroadcast(
            DoorReachBroadcastPacket packet,
            Supplier<NetworkEvent.Context> contextSupplier
    ) {
        NetworkEvent.Context ctx = contextSupplier.get();
        if (FMLEnvironment.dist.isClient()) {
            invokeClientRemoteReach(
                    packet.entityId(),
                    packet.durationMs(),
                    packet.blockKindOrdinal(),
                    packet.reachWithLeftArm()
            );
        }
        ctx.setPacketHandled(true);
    }

    private static void invokeClientGlobalState(boolean enabled) {
        try {
            if (clientGlobalStateMethod == null) {
                Class<?> clazz = Class.forName("com.katuria.taczopt.animation.door.DoorInteractionClientRuntime");
                clientGlobalStateMethod = clazz.getMethod("onServerGlobalStateSync", boolean.class);
            }
            clientGlobalStateMethod.invoke(null, enabled);
        } catch (Exception ignored) {
        }
    }

    private static void invokeClientRemoteReach(
            int entityId,
            int durationMs,
            byte blockKindOrdinal,
            boolean reachWithLeftArm
    ) {
        try {
            if (clientRemoteReachMethod == null) {
                Class<?> clazz = Class.forName("com.katuria.taczopt.animation.door.DoorInteractionClientRuntime");
                clientRemoteReachMethod = clazz.getMethod(
                        "onRemoteDoorReach", int.class, int.class, int.class, boolean.class
                );
            }
            clientRemoteReachMethod.invoke(null, entityId, durationMs, (int) blockKindOrdinal, reachWithLeftArm);
        } catch (Exception ignored) {
        }
    }

    public record DoorGlobalStateSyncPacket(boolean enabled) {
        public static void encode(DoorGlobalStateSyncPacket packet, FriendlyByteBuf buf) {
            buf.writeBoolean(packet.enabled);
        }

        public static DoorGlobalStateSyncPacket decode(FriendlyByteBuf buf) {
            return new DoorGlobalStateSyncPacket(buf.readBoolean());
        }
    }

    public record DoorReachBroadcastPacket(
            int entityId,
            int durationMs,
            byte blockKindOrdinal,
            boolean reachWithLeftArm
    ) {
        public static void encode(DoorReachBroadcastPacket packet, FriendlyByteBuf buf) {
            buf.writeVarInt(packet.entityId);
            buf.writeVarInt(packet.durationMs);
            buf.writeByte(packet.blockKindOrdinal);
            buf.writeBoolean(packet.reachWithLeftArm);
        }

        public static DoorReachBroadcastPacket decode(FriendlyByteBuf buf) {
            return new DoorReachBroadcastPacket(
                    buf.readVarInt(),
                    buf.readVarInt(),
                    buf.readByte(),
                    buf.readBoolean()
            );
        }
    }
}
