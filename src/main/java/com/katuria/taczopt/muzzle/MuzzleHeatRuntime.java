package com.katuria.taczopt.muzzle;

import com.katuria.taczopt.recoil.RecoilWeaponKind;
import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.event.common.GunFireEvent;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.api.item.attachment.AttachmentType;
import com.tacz.guns.client.resource.index.ClientGunIndex;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterClientReloadListenersEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.EventPriority;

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
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, MuzzleHeatRuntime::onGunFire);
        MinecraftForge.EVENT_BUS.addListener(MuzzleHeatRuntime::onLevelUnload);
        MinecraftForge.EVENT_BUS.addListener(MuzzleHeatRuntime::onClientLogout);
        MinecraftForge.EVENT_BUS.addListener(MuzzleHeatRuntime::onEntityLeaveLevel);
    }

    /**
     * Registers client resource reload cleanup (F3+T). Wire from {@code KteoClientInit.ClientModEvents}
     * on {@link RegisterClientReloadListenersEvent}.
     */
    public static void onRegisterReloadListeners(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener((ResourceManagerReloadListener) resourceManager -> {
            clearAll();
            MuzzleGlowRenderer.onResourceReload();
        });
    }

    public static void clearHeatState() {
        TRACKER.clear();
    }

    public static void clearAll() {
        TRACKER.clear();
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
            TRACKER.removeEntity(event.getEntity().getId());
        }
    }

    private static void onGunFire(GunFireEvent event) {
        if (!MuzzleHeatConfig.enabled) {
            return;
        }
        if (!event.getLogicalSide().isClient()) {
            return;
        }
        LivingEntity shooter = event.getShooter();
        ItemStack eventStack = event.getGunItemStack();
        if (shooter == null || eventStack == null || eventStack.isEmpty()) {
            return;
        }
        long nowNanos = System.nanoTime();
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) {
            return;
        }
        // TaCZ LocalPlayerShoot dispatches shots from SCHEDULED_EXECUTOR_SERVICE (off-thread).
        // Always hop onto the client game thread before reading entity/inventory/ItemStack state.
        mc.execute(() -> handleClientFireOnMainThread(mc, shooter, eventStack, nowNanos));
    }

    private static void handleClientFireOnMainThread(
            Minecraft mc,
            LivingEntity shooter,
            ItemStack eventStack,
            long nowNanos
    ) {
        if (!MuzzleHeatConfig.enabled || mc.level == null) {
            return;
        }
        if (!shooter.isAlive() || shooter.level() != mc.level) {
            return;
        }
        // Prefer the shooter's live main-hand ItemStack when it matches the fired gun so slot/NBT
        // identity stays aligned with what renders in 1P and 3P.
        ItemStack effectiveStack = resolveLiveGunStack(shooter, eventStack);
        IGun iGun = IGun.getIGunOrNull(effectiveStack);
        if (iGun == null) {
            return;
        }
        ResourceLocation gunId = iGun.getGunId(effectiveStack);
        if (gunId == null) {
            return;
        }

        RecoilWeaponKind kind = classifyWeapon(gunId);
        MuzzleHeatSettings settings = MuzzleHeatConfig.settings();
        MuzzleHeatProfile profile = settings.resolveProfile(gunId.toString(), kind);
        if (profile == null) {
            return;
        }

        MuzzleHeatKey key = buildHeatKey(shooter, effectiveStack, iGun, gunId);
        double nowSec = currentClockSeconds(nowNanos);
        double effectiveGrace = settings.effectiveGraceSeconds(kind);
        TRACKER.recordShot(key, profile, effectiveGrace, nowSec, nowNanos);
    }

    /**
     * Queries the current visible glow color for {@code holder}'s rendered {@code gunStack}.
     * Called strictly on the client render thread.
     */
    static MuzzleHeatModel.GlowColor queryGlow(LivingEntity holder, ItemStack gunStack) {
        if (!MuzzleHeatConfig.enabled || holder == null || gunStack == null || gunStack.isEmpty()) {
            return MuzzleHeatModel.GlowColor.NONE;
        }
        IGun iGun = IGun.getIGunOrNull(gunStack);
        if (iGun == null) {
            return MuzzleHeatModel.GlowColor.NONE;
        }
        ResourceLocation gunId = iGun.getGunId(gunStack);
        if (gunId == null) {
            return MuzzleHeatModel.GlowColor.NONE;
        }
        MuzzleHeatKey key = buildHeatKey(holder, gunStack, iGun, gunId);
        double nowSec = currentClockSeconds(System.nanoTime());
        return TRACKER.getGlow(key, nowSec, MuzzleHeatConfig.brightness);
    }

    private static ItemStack resolveLiveGunStack(LivingEntity shooter, ItemStack eventStack) {
        ItemStack mainHand = shooter.getMainHandItem();
        IGun mainGun = IGun.getIGunOrNull(mainHand);
        IGun eventGun = IGun.getIGunOrNull(eventStack);
        if (mainGun != null && eventGun != null) {
            ResourceLocation mainId = mainGun.getGunId(mainHand);
            ResourceLocation eventId = eventGun.getGunId(eventStack);
            if (mainId != null && mainId.equals(eventId)) {
                return mainHand;
            }
        }
        return eventStack;
    }

    private static RecoilWeaponKind classifyWeapon(ResourceLocation gunId) {
        ClientGunIndex index = TimelessAPI.getClientGunIndex(gunId).orElse(null);
        String rawType = index != null ? index.getType() : null;
        return RecoilWeaponKind.classify(rawType, gunId.getPath());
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
            ResourceLocation gunId
    ) {
        StringBuilder sb = new StringBuilder(96);
        sb.append(gunId);

        int slot = resolveStableSlot(holder, stack);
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

    private static int resolveStableSlot(LivingEntity holder, ItemStack stack) {
        if (!(holder instanceof Player player)) {
            return -1;
        }
        Inventory inv = player.getInventory();
        if (inv == null) {
            return -1;
        }
        int selected = inv.selected;
        if (selected >= 0 && selected < inv.items.size()) {
            ItemStack selectedStack = inv.items.get(selected);
            if (selectedStack == stack) {
                return selected;
            }
        }
        // Scan inventory by reference identity for non-selected renders
        for (int i = 0; i < inv.items.size(); i++) {
            if (inv.items.get(i) == stack) {
                return i;
            }
        }
        // Fallback for local player when event stack was cloned or synced
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && player == mc.player && selected >= 0 && selected < inv.items.size()) {
            ItemStack main = player.getMainHandItem();
            if (!main.isEmpty() && main.getItem() == stack.getItem()) {
                return selected;
            }
        }
        return -1;
    }

    private static double currentClockSeconds(long nowNanos) {
        return nowNanos * 1.0e-9;
    }
}
