package com.katuria.taczopt.compat.sprint;

import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.item.IGun;
import it.unimi.dsi.fastutil.ints.Int2FloatOpenHashMap;
import it.unimi.dsi.fastutil.ints.Int2LongOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.player.Player;
import org.mods.gd656peek.compat.parcool.ParCoolCompat;
import org.mods.gd656peek.compat.tacz.TaczCompat;

/**
 * Smooth per-player third-person sprint body &amp; head alignment controller for TaCZ firearms
 * under {@code tacz_first_to_third} and {@code ParCool}.
 * <p>
 * Covers BOTH normal sprinting ({@code player.isSprinting()}) and ParCool {@code FastRun} /
 * {@code SuperSprint} so diagonal sprinting ({@code W+D} / {@code W+A}) smoothly rotates the torso,
 * sprint-carried rifle, and head without jarring 1-frame snaps or excessive sideways neck twist.
 */
public final class SprintBodyTurnController {
    private static final double RAMP_UP_TAU_SECONDS = 0.14;
    private static final double RAMP_DOWN_TAU_SECONDS = 0.16;
    private static final float AIM_CANCEL_THRESHOLD = 0.35F;
    private static final float HEAD_YAW_ATTENUATION = 0.58F;
    private static final int MAX_TRACKED_PLAYERS = 256;

    private static final Int2FloatOpenHashMap BLENDS = new Int2FloatOpenHashMap();
    private static final Int2LongOpenHashMap LAST_NANOS = new Int2LongOpenHashMap();

    static {
        BLENDS.defaultReturnValue(0.0F);
        LAST_NANOS.defaultReturnValue(-1L);
    }

    private SprintBodyTurnController() {
    }

    public static void clear() {
        BLENDS.clear();
        LAST_NANOS.clear();
    }

    /**
     * Pure frame-rate-independent exponential smoothing step for unit tests and runtime use.
     */
    public static float stepBlend(float current, float target, double dtSeconds) {
        if (!Float.isFinite(current)) {
            current = 0.0F;
        }
        if (!Float.isFinite(target)) {
            target = 0.0F;
        }
        if (dtSeconds <= 0.0) {
            return Math.max(0.0F, Math.min(1.0F, current));
        }
        double clampedDt = Math.min(0.08, dtSeconds);
        double tau = target > current ? RAMP_UP_TAU_SECONDS : RAMP_DOWN_TAU_SECONDS;
        float alpha = (float) (1.0 - Math.exp(-clampedDt / tau));
        float next = current + (target - current) * alpha;
        if (Math.abs(next - target) < 0.002F) {
            next = target;
        }
        return Math.max(0.0F, Math.min(1.0F, next));
    }

    /**
     * Pure head yaw scale factor applied to {@code model.head.yRot} during diagonal gun sprinting
     * so the head glances naturally toward the camera without twisting -45°/-55° sideways.
     */
    public static float computeHeadYawScale(float sprintBodyBlend) {
        if (!Float.isFinite(sprintBodyBlend) || sprintBodyBlend <= 0.0F) {
            return 1.0F;
        }
        float b = Math.max(0.0F, Math.min(1.0F, sprintBodyBlend));
        return 1.0F - HEAD_YAW_ATTENUATION * b;
    }

    public static boolean shouldSprintBodyTurn(Player player) {
        if (player == null || !player.isAlive() || player.isSpectator()) {
            return false;
        }
        if (player.isCrouching() || player.isSwimming() || player.isPassenger() || player.isFallFlying()) {
            return false;
        }
        if (IGun.getIGunOrNull(player.getMainHandItem()) == null) {
            return false;
        }
        boolean sprinting = player.isSprinting() || ParCoolCompat.isFastRunning(player);
        if (!sprinting) {
            return false;
        }
        if (player instanceof AbstractClientPlayer clientPlayer) {
            Minecraft mc = Minecraft.getInstance();
            if (clientPlayer == mc.player) {
                float aim = TaczCompat.getClientAimingProgress(clientPlayer, mc.getFrameTime());
                if (aim >= AIM_CANCEL_THRESHOLD) {
                    return false;
                }
            } else {
                IGunOperator op = IGunOperator.fromLivingEntity(clientPlayer);
                if (op != null && op.getSynAimingProgress() >= AIM_CANCEL_THRESHOLD) {
                    return false;
                }
            }
        }
        return true;
    }

    public static float updateAndGetBlend(Player player) {
        if (player == null) {
            return 0.0F;
        }
        if (BLENDS.size() > MAX_TRACKED_PLAYERS) {
            clear();
        }
        int id = player.getId();
        float target = shouldSprintBodyTurn(player) ? 1.0F : 0.0F;
        float current = BLENDS.get(id);
        long now = System.nanoTime();
        long prev = LAST_NANOS.get(id);
        double dt = prev < 0L ? (1.0 / 60.0) : Math.max(0.0, (now - prev) * 1.0E-9);
        LAST_NANOS.put(id, now);

        float next = stepBlend(current, target, dt);
        if (next <= 1.0E-4F && target <= 1.0E-4F) {
            BLENDS.remove(id);
            LAST_NANOS.remove(id);
            return 0.0F;
        }
        BLENDS.put(id, next);
        return next;
    }

    public static float getCachedBlend(Player player) {
        if (player == null) {
            return 0.0F;
        }
        return BLENDS.get(player.getId());
    }
}
