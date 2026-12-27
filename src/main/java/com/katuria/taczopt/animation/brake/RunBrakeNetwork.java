package com.katuria.taczopt.animation.brake;

import java.lang.reflect.Method;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

/**
 * Dedicated-server-safe, optional Forge {@link SimpleChannel} for synchronizing tactical running
 * brake triggers/cancellations to nearby tracking players.
 * <p>
 * Uses {@link NetworkRegistry#acceptMissingOr} on both client and server so players can always
 * connect cleanly to vanilla/mixed servers without failing handshake checks.
 */
public final class RunBrakeNetwork {
    private static final String PROTOCOL = "1";
    private static final long MIN_SYNC_INTERVAL_MS = 60L;

    private static final SimpleChannel CHANNEL = NetworkRegistry.ChannelBuilder
            .named(new ResourceLocation("katuria_tacz_opt", "run_brake"))
            .networkProtocolVersion(() -> PROTOCOL)
            .clientAcceptedVersions(NetworkRegistry.acceptMissingOr(PROTOCOL::equals))
            .serverAcceptedVersions(NetworkRegistry.acceptMissingOr(PROTOCOL::equals))
            .simpleChannel();

    private static final Map<UUID, Long> LAST_SERVER_BROADCAST_MS = new ConcurrentHashMap<>();

    private static boolean registered = false;
    private static int nextId = 0;
    private static Method clientBrakeSyncMethod;

    private RunBrakeNetwork() {
    }

    public static String getProtocolVersion() {
        return PROTOCOL;
    }

    public static synchronized void register() {
        if (registered) {
            return;
        }
        registered = true;
        CHANNEL.messageBuilder(RunBrakeRequestPacket.class, nextId++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(RunBrakeRequestPacket::encode)
                .decoder(RunBrakeRequestPacket::decode)
                .consumerMainThread(RunBrakeNetwork::handleServerRequest)
                .add();
        CHANNEL.messageBuilder(RunBrakeSyncPacket.class, nextId++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(RunBrakeSyncPacket::encode)
                .decoder(RunBrakeSyncPacket::decode)
                .consumerMainThread(RunBrakeNetwork::handleClientSync)
                .add();
    }

    /**
     * Client-side request helper (no-op if channel is unregistered or disconnected).
     */
    public static void sendBrakeRequestToServer(int mode, boolean parcoolSprint) {
        if (!registered || !isValidMode(mode)) {
            return;
        }
        try {
            CHANNEL.sendToServer(new RunBrakeRequestPacket(mode, parcoolSprint));
        } catch (Throwable ignored) {
        }
    }

    public static boolean isValidMode(int mode) {
        return RunBrakeKinematics.isValidMode(mode);
    }

    private static void handleServerRequest(
            RunBrakeRequestPacket packet,
            Supplier<NetworkEvent.Context> contextSupplier
    ) {
        NetworkEvent.Context ctx = contextSupplier.get();
        ServerPlayer sender = ctx.getSender();
        int mode = packet.mode();
        if (sender != null && sender.isAlive() && !sender.isSpectator() && isValidMode(mode)) {
            long now = System.currentTimeMillis();
            Long prev = LAST_SERVER_BROADCAST_MS.get(sender.getUUID());
            if (mode == RunBrakeKinematics.MODE_CANCEL || prev == null || (now - prev) >= MIN_SYNC_INTERVAL_MS) {
                LAST_SERVER_BROADCAST_MS.put(sender.getUUID(), now);
                CHANNEL.send(
                        PacketDistributor.TRACKING_ENTITY.with(() -> sender),
                        new RunBrakeSyncPacket(sender.getId(), mode, packet.parcoolSprint())
                );
            }
            if (LAST_SERVER_BROADCAST_MS.size() > 256) {
                LAST_SERVER_BROADCAST_MS.entrySet().removeIf(e -> now - e.getValue() > 30_000L);
            }
        }
        ctx.setPacketHandled(true);
    }

    private static void handleClientSync(
            RunBrakeSyncPacket packet,
            Supplier<NetworkEvent.Context> contextSupplier
    ) {
        NetworkEvent.Context ctx = contextSupplier.get();
        if (FMLEnvironment.dist.isClient() && isValidMode(packet.mode())) {
            invokeClientBrakeSync(packet.entityId(), packet.mode(), packet.parcoolSprint());
        }
        ctx.setPacketHandled(true);
    }

    private static void invokeClientBrakeSync(int entityId, int mode, boolean parcoolSprint) {
        try {
            if (clientBrakeSyncMethod == null) {
                Class<?> clazz = Class.forName("com.katuria.taczopt.animation.brake.RunBrakeController");
                clientBrakeSyncMethod = clazz.getMethod("onRemoteBrakeSync", int.class, int.class, boolean.class);
            }
            clientBrakeSyncMethod.invoke(null, entityId, mode, parcoolSprint);
        } catch (Throwable ignored) {
        }
    }

    // Protocol 1 extension: older packets end after mode; only FastRun needs an extra byte.
    public record RunBrakeRequestPacket(int mode, boolean parcoolSprint) {
        public static void encode(RunBrakeRequestPacket packet, FriendlyByteBuf buf) {
            buf.writeByte(packet.mode);
            if (packet.parcoolSprint) {
                buf.writeBoolean(true);
            }
        }

        public static RunBrakeRequestPacket decode(FriendlyByteBuf buf) {
            return new RunBrakeRequestPacket(buf.readUnsignedByte(), buf.isReadable() && buf.readBoolean());
        }
    }

    public record RunBrakeSyncPacket(int entityId, int mode, boolean parcoolSprint) {
        public static void encode(RunBrakeSyncPacket packet, FriendlyByteBuf buf) {
            buf.writeVarInt(packet.entityId);
            buf.writeByte(packet.mode);
            if (packet.parcoolSprint) {
                buf.writeBoolean(true);
            }
        }

        public static RunBrakeSyncPacket decode(FriendlyByteBuf buf) {
            return new RunBrakeSyncPacket(buf.readVarInt(), buf.readUnsignedByte(), buf.isReadable() && buf.readBoolean());
        }
    }
}
