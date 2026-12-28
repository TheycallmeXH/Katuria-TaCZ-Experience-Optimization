package com.katuria.taczopt.calibration;

import com.tacz.guns.api.DefaultAssets;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.resource.modifier.AttachmentPropertyManager;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.fml.event.config.ModConfigEvent;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;
import net.minecraftforge.server.ServerLifecycleHooks;

/**
 * Optional-safe Forge {@link SimpleChannel} for synchronizing experimental attachment calibration
 * offsets (C2S) and server policy overrides (S2C).
 * <p>
 * Uses {@link NetworkRegistry#acceptMissingOr} on both sides so clients never fail handshake
 * against servers that lack this channel, and keeps Peek's protocol version untouched.
 * <p>
 * Dedicated-server-safe: zero client class imports.
 */
public final class CalibrationNetwork {
    private static final String PROTOCOL = "1";
    private static final SimpleChannel CHANNEL = NetworkRegistry.ChannelBuilder
            .named(new ResourceLocation("katuria_tacz_opt", "calibration"))
            .networkProtocolVersion(() -> PROTOCOL)
            .clientAcceptedVersions(NetworkRegistry.acceptMissingOr(PROTOCOL::equals))
            .serverAcceptedVersions(NetworkRegistry.acceptMissingOr(PROTOCOL::equals))
            .simpleChannel();

    private static boolean registered = false;
    private static boolean eventsRegistered = false;
    private static int nextId = 0;

    private CalibrationNetwork() {
    }

    public static synchronized void register() {
        if (registered) {
            return;
        }
        registered = true;
        CHANNEL.messageBuilder(SetCalibrationPacket.class, nextId++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(SetCalibrationPacket::encode)
                .decoder(SetCalibrationPacket::decode)
                .consumerMainThread(CalibrationNetwork::handleSetCalibration)
                .add();
        CHANNEL.messageBuilder(CalibrationPolicySyncPacket.class, nextId++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(CalibrationPolicySyncPacket::encode)
                .decoder(CalibrationPolicySyncPacket::decode)
                .consumerMainThread(CalibrationNetwork::handlePolicySync)
                .add();
    }

    public static synchronized void registerCommonEvents() {
        if (eventsRegistered) {
            return;
        }
        eventsRegistered = true;
        MinecraftForge.EVENT_BUS.addListener(CalibrationNetwork::onPlayerLoggedIn);
    }

    public static void onConfigLoadOrReload(ModConfigEvent event) {
        CalibrationConfig.onConfigLoadOrReload(event);
        if (event.getConfig().getSpec() == CalibrationConfig.COMMON_SPEC) {
            MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
            if (server != null) {
                broadcastPolicy(server);
            }
        }
    }

    private static void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer serverPlayer) {
            sendPolicy(serverPlayer);
        }
    }

    public static void sendPolicy(ServerPlayer player) {
        if (player == null || !registered) {
            return;
        }
        CHANNEL.send(
                PacketDistributor.PLAYER.with(() -> player),
                new CalibrationPolicySyncPacket(
                        CalibrationConfig.serverAllowCalibration,
                        CalibrationConfig.serverStatScale
                )
        );
    }

    public static void broadcastPolicy(MinecraftServer server) {
        if (server == null || !registered) {
            return;
        }
        CalibrationPolicySyncPacket packet = new CalibrationPolicySyncPacket(
                CalibrationConfig.serverAllowCalibration,
                CalibrationConfig.serverStatScale
        );
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), packet);
        }
    }

    public static void sendSetCalibration(
            int gunSlotIndex,
            CalibrationSlot slot,
            float offsetPx,
            float normalized,
            float travelScale
    ) {
        if (!registered || slot == null || gunSlotIndex < 0) {
            return;
        }
        CHANNEL.sendToServer(new SetCalibrationPacket(
                gunSlotIndex,
                (byte) slot.ordinal(),
                slot.clampHardPx(offsetPx),
                AttachmentCalibrationData.clampNorm(normalized),
                AttachmentCalibrationData.clamp01(travelScale)
        ));
    }

    private static void handleSetCalibration(
            SetCalibrationPacket packet,
            Supplier<NetworkEvent.Context> contextSupplier
    ) {
        NetworkEvent.Context ctx = contextSupplier.get();
        ServerPlayer player = ctx.getSender();
        if (player == null || !CalibrationConfig.serverAllowCalibration) {
            ctx.setPacketHandled(true);
            return;
        }
        CalibrationSlot slot = CalibrationSlot.fromOrdinal(packet.slotOrdinal());
        if (slot == null) {
            ctx.setPacketHandled(true);
            return;
        }
        int invSlot = packet.gunSlotIndex();
        if (invSlot < 0 || invSlot >= player.getInventory().getContainerSize()) {
            ctx.setPacketHandled(true);
            return;
        }
        ItemStack gunStack = player.getInventory().getItem(invSlot);
        IGun iGun = IGun.getIGunOrNull(gunStack);
        if (iGun == null) {
            ctx.setPacketHandled(true);
            return;
        }

        float safePx = slot.clampHardPx(packet.offsetPx());
        float safeNorm = AttachmentCalibrationData.clampNorm(packet.normalized());
        float safeTravel = AttachmentCalibrationData.clamp01(packet.travelScale());

        if (Math.abs(safePx) <= 1.0E-4F && Math.abs(safeNorm) <= 1.0E-4F) {
            AttachmentCalibrationData.clearSlot(gunStack, slot);
        } else {
            ResourceLocation installedId = iGun.getAttachmentId(gunStack, slot.attachmentType());
            if (installedId == null || DefaultAssets.isEmptyAttachmentId(installedId)) {
                AttachmentCalibrationData.clearSlot(gunStack, slot);
            } else {
                AttachmentCalibrationData.write(gunStack, slot, safePx, safeNorm, safeTravel, installedId);
            }
        }

        if (invSlot == player.getInventory().selected) {
            AttachmentPropertyManager.postChangeEvent(player, gunStack);
        }
        player.getInventory().setChanged();
        player.inventoryMenu.broadcastChanges();
        ctx.setPacketHandled(true);
    }

    private static void handlePolicySync(
            CalibrationPolicySyncPacket packet,
            Supplier<NetworkEvent.Context> contextSupplier
    ) {
        NetworkEvent.Context ctx = contextSupplier.get();
        if (FMLEnvironment.dist.isClient()) {
            CalibrationConfig.applySyncedServerPolicy(packet.allowed(), packet.statScale());
        }
        ctx.setPacketHandled(true);
    }

    public record SetCalibrationPacket(
            int gunSlotIndex,
            byte slotOrdinal,
            float offsetPx,
            float normalized,
            float travelScale
    ) {
        public static void encode(SetCalibrationPacket packet, FriendlyByteBuf buf) {
            buf.writeVarInt(packet.gunSlotIndex);
            buf.writeByte(packet.slotOrdinal);
            buf.writeFloat(packet.offsetPx);
            buf.writeFloat(packet.normalized);
            buf.writeFloat(packet.travelScale);
        }

        public static SetCalibrationPacket decode(FriendlyByteBuf buf) {
            return new SetCalibrationPacket(
                    buf.readVarInt(),
                    buf.readByte(),
                    buf.readFloat(),
                    buf.readFloat(),
                    buf.readFloat()
            );
        }
    }

    public record CalibrationPolicySyncPacket(boolean allowed, double statScale) {
        public static void encode(CalibrationPolicySyncPacket packet, FriendlyByteBuf buf) {
            buf.writeBoolean(packet.allowed);
            buf.writeDouble(packet.statScale);
        }

        public static CalibrationPolicySyncPacket decode(FriendlyByteBuf buf) {
            return new CalibrationPolicySyncPacket(buf.readBoolean(), buf.readDouble());
        }
    }
}
