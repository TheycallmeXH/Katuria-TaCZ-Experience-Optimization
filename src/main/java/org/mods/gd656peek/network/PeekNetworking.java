package org.mods.gd656peek.network;

import java.lang.reflect.Method;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent.Context;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;
import org.mods.gd656peek.PeekRestrictions;
import org.mods.gd656peek.ServerConfig;
import org.mods.gd656peek.compat.parcool.ParCoolCompat;
import org.mods.gd656peek.server.PeekServerRuntime;

public final class PeekNetworking {
    private static final String PROTOCOL = "9";
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
        new ResourceLocation("katuria_tacz_opt", "peek"), () -> PROTOCOL, PROTOCOL::equals, PROTOCOL::equals
    );
    private static int nextId = 0;
    private static Method clientUpdatePeekStateMethod;
    private static Method clientUpdateServerConfigMethod;

    private PeekNetworking() {
    }

    public static String getProtocolVersion() {
        return PROTOCOL;
    }

    public static void register() {
        CHANNEL.messageBuilder(PeekInputPacket.class, nextId++, NetworkDirection.PLAY_TO_SERVER)
            .encoder(PeekInputPacket::encode)
            .decoder(PeekInputPacket::decode)
            .consumerMainThread(PeekNetworking::handleInput)
            .add();
        CHANNEL.messageBuilder(PeekStatePacket.class, nextId++, NetworkDirection.PLAY_TO_CLIENT)
            .encoder(PeekStatePacket::encode)
            .decoder(PeekStatePacket::decode)
            .consumerMainThread(PeekNetworking::handleState)
            .add();
        CHANNEL.messageBuilder(ServerConfigPacket.class, nextId++, NetworkDirection.PLAY_TO_CLIENT)
            .encoder(ServerConfigPacket::encode)
            .decoder(ServerConfigPacket::decode)
            .consumerMainThread(PeekNetworking::handleServerConfig)
            .add();
    }

    public static void sendPeekInput(float targetAngleDeg, int targetDirection, boolean automatic, float leanScale) {
        CHANNEL.sendToServer(new PeekInputPacket(targetAngleDeg, targetDirection, automatic, leanScale));
    }

    public static void broadcastPeekState(ServerPlayer source, float currentAngleDeg, float currentOffset) {
        PeekStatePacket packet = new PeekStatePacket(source.getUUID(), currentAngleDeg, currentOffset);
        CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> source), packet);
    }

    public static void sendServerConfig(ServerPlayer player) {
        if (player != null) {
            CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new ServerConfigPacket(ServerConfig.createSnapshot()));
        }
    }

    public static void broadcastServerConfig(MinecraftServer server) {
        if (server != null) {
            ServerConfigPacket packet = new ServerConfigPacket(ServerConfig.createSnapshot());
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), packet);
            }
        }
    }

    private static void handleInput(PeekInputPacket packet, Supplier<Context> contextSupplier) {
        Context context = contextSupplier.get();
        ServerPlayer sender = context.getSender();
        if (sender != null) {
            PeekServerRuntime.handleClientInput(
                sender, packet.targetAngleDeg, packet.targetDirection, packet.automatic, packet.leanScale
            );
        }
        context.setPacketHandled(true);
    }

    private static void handleState(PeekStatePacket packet, Supplier<Context> contextSupplier) {
        Context context = contextSupplier.get();
        if (FMLEnvironment.dist.isClient()) {
            invokeClientPeekStateUpdate(packet.playerId, packet.currentAngleDeg, packet.currentOffset);
        }
        context.setPacketHandled(true);
    }

    private static void handleServerConfig(ServerConfigPacket packet, Supplier<Context> contextSupplier) {
        Context context = contextSupplier.get();
        if (FMLEnvironment.dist.isClient()) {
            invokeClientServerConfigUpdate(packet.snapshot);
        }
        context.setPacketHandled(true);
    }

    private static void invokeClientPeekStateUpdate(UUID playerId, float angleDeg, float offset) {
        try {
            if (clientUpdatePeekStateMethod == null) {
                Class<?> clazz = Class.forName("org.mods.gd656peek.client.PeekHandler");
                clientUpdatePeekStateMethod = clazz.getMethod(
                    "updateRemotePeekState", UUID.class, float.class, float.class
                );
            }
            clientUpdatePeekStateMethod.invoke(null, playerId, angleDeg, offset);
        } catch (Exception ignored) {
        }
    }

    private static void invokeClientServerConfigUpdate(ServerConfig.Snapshot snapshot) {
        try {
            if (clientUpdateServerConfigMethod == null) {
                Class<?> clazz = Class.forName("org.mods.gd656peek.client.PeekHandler");
                clientUpdateServerConfigMethod = clazz.getMethod(
                    "updateServerConfigSnapshot", ServerConfig.Snapshot.class
                );
            }
            clientUpdateServerConfigMethod.invoke(null, snapshot);
        } catch (Exception ignored) {
        }
    }

    private static final class PeekInputPacket {
        private final float targetAngleDeg;
        private final int targetDirection;
        private final boolean automatic;
        private final float leanScale;

        private PeekInputPacket(float targetAngleDeg, int targetDirection, boolean automatic, float leanScale) {
            this.targetAngleDeg = targetAngleDeg;
            this.targetDirection = targetDirection;
            this.automatic = automatic;
            this.leanScale = leanScale;
        }

        private static PeekInputPacket decode(FriendlyByteBuf buffer) {
            return new PeekInputPacket(
                buffer.readFloat(), buffer.readByte(), buffer.readBoolean(), buffer.readFloat()
            );
        }

        private void encode(FriendlyByteBuf buffer) {
            buffer.writeFloat(this.targetAngleDeg);
            buffer.writeByte(this.targetDirection);
            buffer.writeBoolean(this.automatic);
            buffer.writeFloat(this.leanScale);
        }
    }

    private static final class PeekStatePacket {
        private final UUID playerId;
        private final float currentAngleDeg;
        private final float currentOffset;

        private PeekStatePacket(UUID playerId, float currentAngleDeg, float currentOffset) {
            this.playerId = playerId;
            this.currentAngleDeg = currentAngleDeg;
            this.currentOffset = currentOffset;
        }

        private static PeekStatePacket decode(FriendlyByteBuf buffer) {
            return new PeekStatePacket(buffer.readUUID(), buffer.readFloat(), buffer.readFloat());
        }

        private void encode(FriendlyByteBuf buffer) {
            buffer.writeUUID(this.playerId);
            buffer.writeFloat(this.currentAngleDeg);
            buffer.writeFloat(this.currentOffset);
        }
    }

    record ServerConfigPacket(ServerConfig.Snapshot snapshot) {
        static ServerConfigPacket decode(FriendlyByteBuf buffer) {
            float lateralOffset = buffer.readFloat();
            boolean keepFeetStationary = buffer.readBoolean();
            float crouchMult = buffer.readFloat();
            float proneMult = buffer.readFloat();
            float duration = buffer.readFloat();
            float interval = buffer.readFloat();
            boolean bypassSwitchCooldown = buffer.readBoolean();
            boolean keyPeekEnabled = buffer.readBoolean();
            boolean betterModel = buffer.readBoolean();
            boolean preciseHead = buffer.readBoolean();
            boolean allowProne = buffer.readBoolean();
            boolean allowSwim = buffer.readBoolean();
            PeekRestrictions.SprintPeekBehavior sprintBehavior = PeekRestrictions.SprintPeekBehavior.fromId(
                buffer.readUtf(32)
            );
            ParCoolCompat.ParCoolActionBehavior parcoolBehavior = ParCoolCompat.ParCoolActionBehavior.fromId(
                buffer.readUtf(32)
            );
            boolean allowAirborne = buffer.readBoolean();
            boolean allowMounted = buffer.readBoolean();
            boolean allowFlying = buffer.readBoolean();
            boolean disableSpectator = buffer.readBoolean();
            boolean cornerBraceEnabled = buffer.readBoolean();
            boolean cornerBraceRequireCover = buffer.readBoolean();
            float cornerBracePitchMult = buffer.readFloat();
            float cornerBraceYawMult = buffer.readFloat();
            // Original protocol 9 servers do not apply a weapon multiplier.
            float weightStrength = buffer.isReadable() ? buffer.readFloat() : 0.0F;

            return new ServerConfigPacket(
                new ServerConfig.Snapshot(
                    lateralOffset,
                    keepFeetStationary,
                    crouchMult,
                    proneMult,
                    duration,
                    weightStrength,
                    interval,
                    bypassSwitchCooldown,
                    keyPeekEnabled,
                    betterModel,
                    preciseHead,
                    allowProne,
                    allowSwim,
                    sprintBehavior,
                    parcoolBehavior,
                    allowAirborne,
                    allowMounted,
                    allowFlying,
                    disableSpectator,
                    cornerBraceEnabled,
                    cornerBraceRequireCover,
                    cornerBracePitchMult,
                    cornerBraceYawMult
                )
            );
        }

        void encode(FriendlyByteBuf buffer) {
            buffer.writeFloat(this.snapshot.playerLateralOffset);
            buffer.writeBoolean(this.snapshot.keepFeetStationary);
            buffer.writeFloat(this.snapshot.crouchOffsetMultiplier);
            buffer.writeFloat(this.snapshot.proneOffsetMultiplier);
            buffer.writeFloat(this.snapshot.peekDurationSeconds);
            buffer.writeFloat(this.snapshot.peekIntervalSeconds);
            buffer.writeBoolean(this.snapshot.bypassCooldownOnDirectionSwitch);
            buffer.writeBoolean(this.snapshot.keyPeekEnabled);
            buffer.writeBoolean(this.snapshot.betterPeekModelEnabled);
            buffer.writeBoolean(this.snapshot.preciseHeadHitboxEnabled);
            buffer.writeBoolean(this.snapshot.allowPeekWhenProne);
            buffer.writeBoolean(this.snapshot.allowPeekWhenSwimming);
            buffer.writeUtf(this.snapshot.sprintPeekBehavior.id, 32);
            buffer.writeUtf(this.snapshot.parcoolActionBehavior.id, 32);
            buffer.writeBoolean(this.snapshot.allowPeekWhenAirborne);
            buffer.writeBoolean(this.snapshot.allowPeekWhenMounted);
            buffer.writeBoolean(this.snapshot.allowPeekWhenFlying);
            buffer.writeBoolean(this.snapshot.disablePeekInSpectatorMode);
            buffer.writeBoolean(this.snapshot.cornerBraceRecoilEnabled);
            buffer.writeBoolean(this.snapshot.cornerBraceRequireCover);
            buffer.writeFloat(this.snapshot.cornerBracePitchRecoilMultiplier);
            buffer.writeFloat(this.snapshot.cornerBraceYawRecoilMultiplier);
            buffer.writeFloat(this.snapshot.peekWeightStrength);
        }
    }
}
