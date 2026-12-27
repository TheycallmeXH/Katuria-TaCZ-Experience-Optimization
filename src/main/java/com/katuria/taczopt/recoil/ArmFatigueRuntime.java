package com.katuria.taczopt.recoil;

import com.katuria.taczopt.GunWeight;
import com.tacz.guns.api.event.common.GunFireEvent;
import com.tacz.guns.api.item.IGun;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Pose;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import org.mods.gd656peek.compat.tacz.TaczCompat;

final class ArmFatigueRuntime {
    private static final ArmFatigue ARMS = new ArmFatigue();

    private ArmFatigueRuntime() {}

    static void register() {
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, ArmFatigueRuntime::onFire);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, ArmFatigueRuntime::onCamera);
        MinecraftForge.EVENT_BUS.addListener(ArmFatigueRuntime::onUnload);
    }

    static void reset() {
        ARMS.reset();
    }

    private static void onUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) reset();
    }

    private static boolean aiming(Minecraft mc, LocalPlayer player, float partial) {
        return mc.screen == null && !mc.isPaused() && mc.getCameraEntity() == player
                && player.isAlive() && !player.isSpectator() && player.onGround() && !player.isPassenger()
                && (player.getPose() == Pose.STANDING || player.getPose() == Pose.CROUCHING)
                && !player.isSwimming() && !player.isInWater() && !player.isFallFlying()
                && player.getMainHandItem().getItem() instanceof IGun
                && TaczCompat.getClientAimingProgress(player, partial) >= 0.85F
                && !TaczCompat.isClientCrawling(player);
    }

    private static void onFire(GunFireEvent event) {
        if (!event.getLogicalSide().isClient() || !(event.getShooter() instanceof LocalPlayer player)) return;
        Minecraft mc = Minecraft.getInstance();
        // TaCZ can dispatch burst shots from its scheduler. Keep all player reads on the game thread.
        mc.execute(() -> {
            if (!RecoilCurveConfig.fatigueEnabled || RecoilCurveConfig.fatigueStrength <= 0
                    || player != mc.player || player.level() != mc.level) {
                return;
            }
            float partial = mc.getFrameTime();
            if (aiming(mc, player, partial)) {
                float gunWeight = RecoilCurveConfig.fatigueWeightStrength > 0 ? GunWeight.equipped(player) : 3.5F;
                double effort = ArmFatigue.effectiveEffort(
                        player.isCrouching(),
                        RecoilCurveConfig.crouchEffort,
                        gunWeight,
                        RecoilCurveConfig.fatigueWeightStrength);
                ARMS.fire((player.tickCount + (double) partial) / 20.0, RecoilCurveConfig.fatigueBuildSeconds,
                        RecoilCurveConfig.fatigueRecoverySeconds, effort);
            }
        });
    }

    private static void onCamera(ViewportEvent.ComputeCameraAngles event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || !player.isAlive()
                || !RecoilCurveConfig.fatigueEnabled || RecoilCurveConfig.fatigueStrength <= 0) {
            reset();
            return;
        }
        double t = (player.tickCount + event.getPartialTick()) / 20.0;
        double shake = ARMS.shake(t, RecoilCurveConfig.fatigueRecoverySeconds);
        if (shake < 1e-5 || event.getCamera().getEntity() != player
                || !aiming(mc, player, (float) event.getPartialTick())) return;
        double gain = ArmFatigue.effectiveGain(
                RecoilCurveConfig.fatigueEnabled,
                shake,
                RecoilCurveConfig.fatigueStrength,
                HandyCamCompat.scale(mc.options.getCameraType()));
        if (gain <= 0) return;
        // Bounded, zero-centred motion. Never write back to the shooter or the recoil spline.
        ArmFatigue.SwayAngles sway = ArmFatigue.sampleAngles(t, gain, RecoilCurveConfig.fatigueFrequencyScale);
        event.setPitch(event.getPitch() + (float) sway.pitch());
        event.setYaw(event.getYaw() + (float) sway.yaw());
        event.setRoll(event.getRoll() + (float) sway.roll());
    }
}
