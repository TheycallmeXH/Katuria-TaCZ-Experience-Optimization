package com.katuria.taczopt.animation.door;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * Persisted server-side global enable/disable switch for door-interaction animations, plus the
 * client-side synced mirror.
 * <p>
 * Defaults to {@code true} on the client so joining a server without KTEO (or without the optional
 * {@code door_anim} channel) works out of the box.
 */
public final class DoorInteractionGlobalState {
    private static final String DATA_NAME = "katuria_tacz_opt_door_anim_state";
    private static final String ENABLED_KEY = "doorAnimEnabled";

    private static volatile boolean clientServerAllowed = true;

    private DoorInteractionGlobalState() {
    }

    public static boolean isClientServerAllowed() {
        return clientServerAllowed;
    }

    public static void setClientServerAllowed(boolean allowed) {
        clientServerAllowed = allowed;
    }

    public static void resetClientState() {
        clientServerAllowed = true;
    }

    public static boolean isServerEnabled(MinecraftServer server) {
        if (!DoorAnimationConfig.serverAllowDoorAnimation) {
            return false;
        }
        if (server == null) {
            return true;
        }
        return data(server).enabled;
    }

    public static void setServerEnabled(MinecraftServer server, boolean enabled) {
        if (server == null) {
            return;
        }
        GlobalData state = data(server);
        if (state.enabled != enabled) {
            state.enabled = enabled;
            state.setDirty();
        }
        DoorInteractionNetwork.broadcastGlobalState(server, isServerEnabled(server));
    }

    public static boolean toggle(MinecraftServer server) {
        boolean next = !isServerEnabled(server);
        setServerEnabled(server, next);
        return next;
    }

    public static void syncTo(ServerPlayer player) {
        if (player == null || player.getServer() == null) {
            return;
        }
        DoorInteractionNetwork.sendGlobalState(player, isServerEnabled(player.getServer()));
    }

    private static GlobalData data(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
                GlobalData::load,
                GlobalData::new,
                DATA_NAME
        );
    }

    private static final class GlobalData extends SavedData {
        private boolean enabled = true;

        private GlobalData() {
        }

        private static GlobalData load(CompoundTag tag) {
            GlobalData data = new GlobalData();
            if (tag.contains(ENABLED_KEY)) {
                data.enabled = tag.getBoolean(ENABLED_KEY);
            }
            return data;
        }

        @Override
        public CompoundTag save(CompoundTag tag) {
            tag.putBoolean(ENABLED_KEY, this.enabled);
            return tag;
        }
    }
}
