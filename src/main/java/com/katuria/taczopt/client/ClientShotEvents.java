package com.katuria.taczopt.client;

import com.katuria.taczopt.muzzle.MuzzleHeatRuntime;
import com.katuria.taczopt.recoil.RecoilCurveRuntime;
import com.tacz.guns.api.event.common.GunFireEvent;
import com.tacz.guns.api.event.common.GunFirePostEvent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.EventPriority;

/** One client callback per round, shared by fatigue and muzzle glow. */
final class ClientShotEvents {
    private ClientShotEvents() {}

    static void register() {
        try {
            Class.forName("com.tacz.guns.api.event.common.GunFirePostEvent", false, ClientShotEvents.class.getClassLoader());
            PostFire.register();
        } catch (ClassNotFoundException | NoClassDefFoundError olderTacz) {
            MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, ClientShotEvents::legacy);
        }
    }

    // Isolate this listener's descriptor so TaCZ releases without the post event can still load.
    private static final class PostFire {
        static void register() {
            MinecraftForge.EVENT_BUS.addListener(PostFire::onShot);
        }

        private static void onShot(GunFirePostEvent event) {
            if (event.getLogicalSide().isClient()) {
                dispatch(event.getShooter(), event.getGunItemStack(), event);
            }
        }
    }

    private static void legacy(GunFireEvent event) {
        if (event.getLogicalSide().isClient()) {
            dispatch(event.getShooter(), event.getGunItemStack(), null);
        }
    }

    private static void dispatch(LivingEntity shooter, ItemStack stack, Object confirmation) {
        Minecraft mc = Minecraft.getInstance();
        long now = System.nanoTime();
        // Older TaCZ builds can post from the burst scheduler. Never inspect the world/stack there.
        mc.execute(() -> {
            if (mc.level == null || shooter == null || shooter.level() != mc.level || !shooter.isAlive()
                    || shooter.isRemoved() || stack == null || stack.isEmpty()) return;
            if (shooter instanceof LocalPlayer player && player == mc.player
                    && player.getMainHandItem() == stack) {
                RecoilCurveRuntime.onLocalShot(mc, player);
            }
            MuzzleHeatRuntime.onClientShot(mc, shooter, stack, now, confirmation);
        });
    }
}
