package com.katuria.taczopt.magcheck;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.lang.reflect.Method;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * Optional-safe Forge {@link SimpleChannel} for broadcasting cosmetic Tactical Magazine Check
 * animations to nearby tracking players (for 3rd-person {@code tacz_first_to_third} replay).
 * <p>
 * Dedicated-server-safe: zero client imports, protocol {@code "1"} with
 * {@link NetworkRegistry#acceptMissingOr} so vanilla / non-KTEO clients &amp; servers connect
 * cleanly without handshake errors. Zero gameplay/ammo mutation occurs on the server.
 */
public final class MagCheckNetwork {
    private static final String PROTOCOL = "1";
    private static final long SERVER_BROADCAST_COOLDOWN_MS = 250L;

    private static final Map<UUID, Long> LAST_START_MS = new ConcurrentHashMap<>();

    private static SimpleChannel channel = null;
    private static boolean registered = false;
    private static int nextId = 0;
    private static Method clientRemoteHandlerMethod;

    private MagCheckNetwork() {
    }

    public static String getProtocolVersion() {
        return PROTOCOL;
    }

    public static synchronized void register() {
        if (registered) {
            return;
        }
        registered = true;
        channel = NetworkRegistry.ChannelBuilder
                .named(new ResourceLocation("katuria_tacz_opt", "mag_check"))
                .networkProtocolVersion(() -> PROTOCOL)
                .clientAcceptedVersions(NetworkRegistry.acceptMissingOr(PROTOCOL::equals))
                .serverAcceptedVersions(NetworkRegistry.acceptMissingOr(PROTOCOL::equals))
                .simpleChannel();
        channel.messageBuilder(MagCheckActionPacket.class, nextId++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(MagCheckActionPacket::encode)
                .decoder(MagCheckActionPacket::decode)
                .consumerMainThread(MagCheckNetwork::handleClientAction)
                .add();
        channel.messageBuilder(MagCheckBroadcastPacket.class, nextId++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(MagCheckBroadcastPacket::encode)
                .decoder(MagCheckBroadcastPacket::decode)
                .consumerMainThread(MagCheckNetwork::handleRemoteBroadcast)
                .add();
    }

    /**
     * Sends a cosmetic start/abort signal from the local client to the server (if present) for
     * 3rd-person broadcast to nearby trackers. Safe to call even on servers without KTEO.
     */
    public static void sendToServer(boolean start, int durationMs, int extendedMagLevel) {
        if (!registered || channel == null || !FMLEnvironment.dist.isClient()) {
            return;
        }
        try {
            int clampedDuration = Math.max(400, Math.min(4000, durationMs));
            int clampedExt = Math.max(0, Math.min(3, extendedMagLevel));
            channel.sendToServer(new MagCheckActionPacket(start, clampedDuration, clampedExt));
        } catch (Exception ignored) {
        }
    }

    private static void handleClientAction(
            MagCheckActionPacket packet,
            Supplier<NetworkEvent.Context> contextSupplier
    ) {
        NetworkEvent.Context ctx = contextSupplier.get();
        ServerPlayer sender = ctx.getSender();
        if (sender != null && sender.isAlive() && !sender.isSpectator()) {
            boolean allowBroadcast = true;
            if (packet.start()) {
                long now = System.currentTimeMillis();
                Long prev = LAST_START_MS.get(sender.getUUID());
                if (prev != null && (now - prev) < SERVER_BROADCAST_COOLDOWN_MS) {
                    allowBroadcast = false;
                } else {
                    LAST_START_MS.put(sender.getUUID(), now);
                    if (LAST_START_MS.size() > 512) {
                        LAST_START_MS.clear();
                    }
                }
            }
            if (allowBroadcast && channel != null) {
                int clampedDuration = Math.max(400, Math.min(4000, packet.durationMs()));
                int clampedExt = Math.max(0, Math.min(3, packet.extendedMagLevel()));
                MagCheckBroadcastPacket broadcast = new MagCheckBroadcastPacket(
                        sender.getId(),
                        packet.start(),
                        clampedDuration,
                        clampedExt
                );
                channel.send(PacketDistributor.TRACKING_ENTITY.with(() -> sender), broadcast);
            }
        }
        ctx.setPacketHandled(true);
    }

    private static void handleRemoteBroadcast(
            MagCheckBroadcastPacket packet,
            Supplier<NetworkEvent.Context> contextSupplier
    ) {
        NetworkEvent.Context ctx = contextSupplier.get();
        if (FMLEnvironment.dist.isClient()) {
            invokeClientRemoteHandler(
                    packet.entityId(),
                    packet.start(),
                    packet.durationMs(),
                    packet.extendedMagLevel()
            );
        }
        ctx.setPacketHandled(true);
    }

    private static void invokeClientRemoteHandler(
            int entityId,
            boolean start,
            int durationMs,
            int extendedMagLevel
    ) {
        try {
            if (clientRemoteHandlerMethod == null) {
                Class<?> clazz = Class.forName("com.katuria.taczopt.magcheck.client.MagCheckClientRuntime");
                clientRemoteHandlerMethod = clazz.getMethod(
                        "onRemoteMagCheckBroadcast", int.class, boolean.class, int.class, int.class
                );
            }
            clientRemoteHandlerMethod.invoke(null, entityId, start, durationMs, extendedMagLevel);
        } catch (Exception ignored) {
        }
    }

    public record MagCheckActionPacket(boolean start, int durationMs, int extendedMagLevel) {
        public static void encode(MagCheckActionPacket packet, FriendlyByteBuf buf) {
            buf.writeBoolean(packet.start);
            buf.writeVarInt(packet.durationMs);
            buf.writeByte(packet.extendedMagLevel);
        }

        public static MagCheckActionPacket decode(FriendlyByteBuf buf) {
            return new MagCheckActionPacket(
                    buf.readBoolean(),
                    buf.readVarInt(),
                    buf.readByte()
            );
        }
    }

    public record MagCheckBroadcastPacket(
            int entityId,
            boolean start,
            int durationMs,
            int extendedMagLevel
    ) {
        public static void encode(MagCheckBroadcastPacket packet, FriendlyByteBuf buf) {
            buf.writeVarInt(packet.entityId);
            buf.writeBoolean(packet.start);
            buf.writeVarInt(packet.durationMs);
            buf.writeByte(packet.extendedMagLevel);
        }

        public static MagCheckBroadcastPacket decode(FriendlyByteBuf buf) {
            return new MagCheckBroadcastPacket(
                    buf.readVarInt(),
                    buf.readBoolean(),
                    buf.readVarInt(),
                    buf.readByte()
            );
        }
    }
}
