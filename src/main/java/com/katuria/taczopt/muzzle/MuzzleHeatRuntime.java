package com.katuria.taczopt.muzzle;

import com.katuria.taczopt.recoil.RecoilWeaponKind;
import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.api.item.attachment.AttachmentType;
import com.tacz.guns.client.resource.index.ClientGunIndex;
import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterClientReloadListenersEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.level.LevelEvent;

import java.util.Objects;

/**
 * Strictly client-side runtime for muzzle heat tracking, shot event ingestion, gun instance
 * identity resolution, and lifecycle cleanup.
 * <p>
 * Must NEVER be referenced or loaded on a dedicated server.
 */
public final class MuzzleHeatRuntime {
    private static final AttachmentType[] IDENTITY_ATTACHMENTS = {
            AttachmentType.MUZZLE,
            AttachmentType.SCOPE,
            AttachmentType.STOCK,
            AttachmentType.GRIP,
            AttachmentType.LASER,
            AttachmentType.EXTENDED_MAG
    };

    private static final MuzzleHeatTracker TRACKER = new MuzzleHeatTracker();
    // A slot can be reused for a different copy of the same model. Retain only fired slots.
    private static final Long2ObjectLinkedOpenHashMap<Binding> SLOTS = new Long2ObjectLinkedOpenHashMap<>();
    private static boolean eventsRegistered = false;

    private MuzzleHeatRuntime() {
    }

    /**
     * Registers client-only Forge event bus listeners. Call once from {@code KteoClientInit.initClient()}.
     */
    public static void registerClientEvents() {
        if (eventsRegistered) {
            return;
        }
        eventsRegistered = true;
        MinecraftForge.EVENT_BUS.addListener(MuzzleHeatRuntime::onLevelUnload);
        MinecraftForge.EVENT_BUS.addListener(MuzzleHeatRuntime::onClientLogout);
        MinecraftForge.EVENT_BUS.addListener(MuzzleHeatRuntime::onEntityLeaveLevel);
    }

    /**
     * Registers client resource reload cleanup (F3+T). Wire from {@code KteoClientInit.ClientModEvents}
     * on {@link RegisterClientReloadListenersEvent}.
     */
    public static void onRegisterReloadListeners(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener((ResourceManagerReloadListener) resourceManager -> clearAll());
    }

    public static void clearHeatState() {
        TRACKER.clear();
        SLOTS.clear();
    }

    public static void clearAll() {
        clearHeatState();
        MuzzleGlowRenderer.onResourceReload();
        MuzzlePartLocator.clearCaches();
    }

    private static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) {
            clearAll();
        }
    }

    private static void onClientLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        clearAll();
    }

    private static void onEntityLeaveLevel(EntityLeaveLevelEvent event) {
        if (event.getLevel().isClientSide() && event.getEntity() != null) {
            if (!(event.getEntity() instanceof LivingEntity) || SLOTS.isEmpty()) return;
            int id = event.getEntity().getId();
            TRACKER.removeEntity(id);
            SLOTS.values().removeIf(binding -> binding.key.entityId() == id);
        }
    }

    /** Called on the client thread only, after TaCZ has accepted the shot. */
    public static void onClientShot(Minecraft mc, LivingEntity shooter, ItemStack eventStack,
                                    long nowNanos, Object confirmation) {
        if (!MuzzleHeatConfig.enabled || MuzzleHeatConfig.brightness <= 0) return;
        ItemStack hand = shooter.getMainHandItem();
        if (hand.getItem() != eventStack.getItem() || !(hand.getItem() instanceof IGun gun)) return;
        int slot = slot(shooter);
        long address = address(shooter.getId(), slot);
        Binding binding = current(address, hand, mc);
        if (eventStack != hand) {
            if (shooter == mc.player) {
                // A scheduled burst retains its starting stack across server ammo updates.
                // A packet copy or a delayed shot for another selected gun must not heat this one.
                if (binding == null || binding.firedStack != eventStack) return;
            } else if (!sameModel(eventStack.getTag(), hand.getTag())) return;
        }
        ResourceLocation id = gun.getGunId(hand);
        if (id == null) return;
        ClientGunIndex index = TimelessAPI.getClientGunIndex(id).orElse(null);
        RecoilWeaponKind kind = RecoilWeaponKind.classify(index == null ? null : index.getType(), id.getPath());
        MuzzleHeatSettings settings = MuzzleHeatConfig.settings();
        MuzzleHeatProfile profile = settings.resolveProfile(id.toString(), kind);
        if (profile == null) return;

        MuzzleHeatKey key = buildHeatKey(shooter, hand, gun, id, slot);
        if (binding == null || !binding.key.equals(key)) {
            if (binding != null) TRACKER.remove(binding.key);
            if (binding == null && SLOTS.size() >= TRACKER.maxEntries()) TRACKER.remove(SLOTS.removeFirst().key);
            binding = new Binding(key, hand);
            SLOTS.put(address, binding);
        }
        binding.firedStack = eventStack;
        double grace = settings.effectiveGraceSeconds(kind);
        var data = index == null ? null : index.getGunData();
        if (data != null) {
            var reload = data.getReloadData();
            double empty = reload == null || reload.getCooldown() == null ? 0 : reload.getCooldown().getEmptyTime();
            grace = MuzzleHeatSettings.cycleGrace(grace, data.getRoundsPerMinute(gun.getFireMode(hand)),
                    data.getBoltActionTime(), data.getAmmoAmount(), empty);
        }
        TRACKER.recordShot(binding.key, profile, grace, nowNanos * 1e-9, nowNanos, confirmation);
    }

    /** Cold hands do not build keys, resolve six attachments or walk the inventory per render pass. */
    static MuzzleHeatModel.GlowColor queryGlow(LivingEntity holder, ItemStack gunStack) {
        if (!MuzzleHeatConfig.enabled || SLOTS.isEmpty() || holder == null || gunStack == null
                || gunStack.isEmpty() || MuzzleHeatConfig.brightness <= 0) return MuzzleHeatModel.GlowColor.NONE;
        long address = address(holder.getId(), slot(holder));
        ItemStack hand = holder.getMainHandItem();
        Binding binding = current(address, hand, Minecraft.getInstance());
        if (binding == null || hand.getItem() != gunStack.getItem()
                || (hand != gunStack && !sameModel(hand.getTag(), gunStack.getTag()))) {
            return MuzzleHeatModel.GlowColor.NONE;
        }
        double t = System.nanoTime() * 1e-9;
        var glow = TRACKER.getGlow(binding.key, t, MuzzleHeatConfig.brightness);
        if (!glow.isVisible() && !TRACKER.contains(binding.key)) SLOTS.remove(address);
        return glow;
    }

    private static int slot(LivingEntity holder) {
        return holder instanceof Player player ? player.getInventory().selected : -1;
    }

    static long address(int entityId, int slot) {
        return ((long) entityId << 32) | (slot & 0xffffffffL);
    }

    private static final class Binding {
        final MuzzleHeatKey key;
        final Tag muzzle;
        final Tag gunId;
        ItemStack stack;
        ItemStack firedStack;

        Binding(MuzzleHeatKey key, ItemStack stack) {
            this.key = key;
            this.stack = stack;
            var tag = stack.getTag();
            gunId = tag == null ? null : tag.get("GunId");
            muzzle = tag == null || !tag.contains("AttachmentMUZZLE") ? null : tag.get("AttachmentMUZZLE").copy();
        }
    }

    private static Binding current(long address, ItemStack hand, Minecraft mc) {
        Binding b = SLOTS.getAndMoveToLast(address);
        if (b == null) return null;
        CompoundTag tag = hand.getTag();
        if (!Objects.equals(b.gunId, tag == null ? null : tag.get("GunId"))
                || !Objects.equals(b.muzzle, tag == null ? null : tag.get("AttachmentMUZZLE"))
                || (hand != b.stack && (hand.getItem() != b.stack.getItem()
                    || mc.screen instanceof AbstractContainerScreen<?> || !ammoUpdate(b.stack.getTag(), tag)))) {
            TRACKER.remove(b.key);
            SLOTS.remove(address);
            return null;
        }
        b.stack = hand;
        return b;
    }

    // TaCZ's third-person VBO snapshots and remote event packets may contain copies.
    static boolean sameModel(CompoundTag a, CompoundTag b) {
        return a != null && b != null && a.contains("GunId") && Objects.equals(a.get("GunId"), b.get("GunId"))
                && Objects.equals(a.get("GunDisplayId"), b.get("GunDisplayId"))
                && Objects.equals(a.get("AttachmentMUZZLE"), b.get("AttachmentMUZZLE"));
    }

    /** A vanilla slot sync can replace the stack on every shot. Accept only volatile tag changes. */
    static boolean ammoUpdate(CompoundTag a, CompoundTag b) {
        return sameModel(a, b) && !a.equals(b) && stableTagsMatch(a, b) && stableTagsMatch(b, a);
    }

    private static boolean stableTagsMatch(CompoundTag a, CompoundTag b) {
        for (String name : a.getAllKeys()) {
            switch (name) {
                case "GunCurrentAmmoCount", "HasBulletInBarrel", "GunLevelExp", "DummyAmmo",
                        "HeatAmount", "OverHeated" -> { }
                default -> {
                    if (!Objects.equals(a.get(name), b.get(name))) return false;
                }
            }
        }
        return true;
    }

    /**
     * Builds a stable per-(entity, gun-instance) isolation key.
     * <p>
     * Uses entity ID + gun ID + player hotbar/inventory slot (for local player so two identical
     * guns in different slots never share heat, while surviving server {@code ItemStack}
     * replacements on ammo sync) + skin display ID + equipped attachment IDs + custom name.
     * Deliberately excludes transient per-shot fields (ammo count, bullet-in-barrel, TaCZ heat).
     */
    private static MuzzleHeatKey buildHeatKey(
            LivingEntity holder,
            ItemStack stack,
            IGun iGun,
            ResourceLocation gunId,
            int slot
    ) {
        StringBuilder sb = new StringBuilder(96);
        sb.append(gunId);

        sb.append("|s=").append(slot);

        ResourceLocation displayId = iGun.getGunDisplayId(stack);
        if (displayId != null) {
            sb.append("|d=").append(displayId);
        }

        for (AttachmentType type : IDENTITY_ATTACHMENTS) {
            ResourceLocation attId = iGun.getAttachmentId(stack, type);
            if (attId != null) {
                sb.append('|').append(type.ordinal()).append('=').append(attId);
            }
        }

        if (stack.hasCustomHoverName()) {
            sb.append("|n=").append(stack.getHoverName().getString());
        }

        return new MuzzleHeatKey(holder.getId(), sb.toString());
    }
}
