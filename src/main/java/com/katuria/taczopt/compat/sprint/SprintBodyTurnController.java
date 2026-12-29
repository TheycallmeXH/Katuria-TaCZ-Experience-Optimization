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
 * Smooth per-player third-person sprint body, head, and ParCool FastRun roll controller strictly
 * for <b>armed TaCZ firearm</b> sprinting under {@code tacz_first_to_third} and {@code ParCool}.
 * <p>
 * Intentionally does <b>nothing</b> when the player is not holding a TaCZ firearm so vanilla,
 * ParCool, and other third-person animation mods retain full control of unarmed movement.
 */
public final class SprintBodyTurnController {
    private static final double RAMP_UP_TAU_SECONDS = 0.14;
    private static final double RAMP_DOWN_TAU_SECONDS = 0.16;
    private static final double ROLL_TAU_SECONDS = 0.085;
    private static final double ROLL_STALE_SECONDS = 0.25;
    private static final float MAX_ROLL_SLEW_DEG_PER_SEC = 160.0F;
    private static final float AIM_CANCEL_THRESHOLD = 0.35F;
    private static final float ARMED_HEAD_YAW_ATTENUATION = 0.62F;
    private static final int MAX_TRACKED_PLAYERS = 256;

    private static final Int2FloatOpenHashMap BLENDS = new Int2FloatOpenHashMap();
    private static final Int2LongOpenHashMap LAST_NANOS = new Int2LongOpenHashMap();
    private static final Int2FloatOpenHashMap SMOOTHED_ROLLS = new Int2FloatOpenHashMap();
    private static final Int2LongOpenHashMap ROLL_LAST_NANOS = new Int2LongOpenHashMap();

    static {
        BLENDS.defaultReturnValue(0.0F);
        LAST_NANOS.defaultReturnValue(-1L);
        SMOOTHED_ROLLS.defaultReturnValue(0.0F);
        ROLL_LAST_NANOS.defaultReturnValue(-1L);
    }

    private SprintBodyTurnController() {
    }

    public static void clear() {
        BLENDS.clear();
        LAST_NANOS.clear();
        SMOOTHED_ROLLS.clear();
        ROLL_LAST_NANOS.clear();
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
     * Pure frame-rate-independent damped step for FastRun roll lean degrees with a hard slew-rate
     * ceiling so sudden input or velocity jitter can never produce single-frame flashes or twitches.
     */
    public static float stepRollDegrees(float currentDeg, float targetDeg, double dtSeconds) {
        if (!Float.isFinite(currentDeg)) {
            currentDeg = 0.0F;
        }
        if (!Float.isFinite(targetDeg)) {
            targetDeg = 0.0F;
        }
        float clampedTarget = Math.max(-18.0F, Math.min(18.0F, targetDeg));
        if (dtSeconds <= 0.0) {
            return Math.max(-18.0F, Math.min(18.0F, currentDeg));
        }
        double clampedDt = Math.min(0.08, dtSeconds);
        float alpha = (float) (1.0 - Math.exp(-clampedDt / ROLL_TAU_SECONDS));
        float desiredDelta = (clampedTarget - currentDeg) * alpha;
        float maxStep = (float) (MAX_ROLL_SLEW_DEG_PER_SEC * clampedDt);
        float step = Math.max(-maxStep, Math.min(maxStep, desiredDelta));
        float next = currentDeg + step;
        if (Math.abs(next - clampedTarget) < 0.02F) {
            next = clampedTarget;
        }
        return Math.max(-18.0F, Math.min(18.0F, next));
    }

    /**
     * Unwraps {@code previousDeg} so {@code currentDeg - result} is strictly in {@code [-180, +180]}.
     * Prevents linear lerps (such as ParCool 3.x {@code MathUtil.lerp(yBodyRotO, yBodyRot, pt)})
     * from sweeping 360° across the {@code ±180°} wrap seam in a single tick.
     */
    public static float unwrapPreviousAngle(float currentDeg, float previousDeg) {
        if (!Float.isFinite(currentDeg)) {
            return 0.0F;
        }
        if (!Float.isFinite(previousDeg)) {
            return currentDeg;
        }
        float delta = ((currentDeg - previousDeg) % 360.0F + 540.0F) % 360.0F - 180.0F;
        return currentDeg - delta;
    }

    /**
     * Pure head yaw scale factor applied to {@code model.head.yRot} during armed diagonal sprinting
     * so the head glances naturally toward the camera without twisting excessively sideways.
     */
    public static float computeHeadYawScale(float sprintBodyBlend) {
        if (!Float.isFinite(sprintBodyBlend) || sprintBodyBlend <= 0.0F) {
            return 1.0F;
        }
        float b = Math.max(0.0F, Math.min(1.0F, sprintBodyBlend));
        return 1.0F - ARMED_HEAD_YAW_ATTENUATION * b;
    }

    private static boolean isBaseSprintEligible(Player player) {
        if (player == null || !player.isAlive() || player.isSpectator()) {
            return false;
        }
        if (player.isCrouching() || player.isSwimming() || player.isPassenger() || player.isFallFlying()) {
            return false;
        }
        if (ParCoolCompat.isPlayingBlockingAnimation(player)) {
            return false;
        }
        return player.isSprinting() || ParCoolCompat.isFastRunning(player);
    }

    private static boolean isPlayerAiming(Player player) {
        if (player instanceof AbstractClientPlayer clientPlayer) {
            Minecraft mc = Minecraft.getInstance();
            if (clientPlayer == mc.player) {
                return TaczCompat.getClientAimingProgress(clientPlayer, mc.getFrameTime()) >= AIM_CANCEL_THRESHOLD;
            }
            IGunOperator op = IGunOperator.fromLivingEntity(clientPlayer);
            return op != null && op.getSynAimingProgress() >= AIM_CANCEL_THRESHOLD;
        }
        return false;
    }

    public static boolean shouldSprintBodyTurn(Player player) {
        if (!isBaseSprintEligible(player)) {
            return false;
        }
        if (IGun.getIGunOrNull(player.getMainHandItem()) == null) {
            return false;
        }
        return !isPlayerAiming(player);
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

    public static float smoothFastRunLeanRoll(Player player, float targetRollDeg) {
        if (player == null) {
            return Float.isFinite(targetRollDeg) ? Math.max(-18.0F, Math.min(18.0F, targetRollDeg)) : 0.0F;
        }
        if (SMOOTHED_ROLLS.size() > MAX_TRACKED_PLAYERS) {
            SMOOTHED_ROLLS.clear();
            ROLL_LAST_NANOS.clear();
        }
        int id = player.getId();
        long now = System.nanoTime();
        long prev = ROLL_LAST_NANOS.get(id);
        double elapsed = prev < 0L ? -1.0 : Math.max(0.0, (now - prev) * 1.0E-9);
        ROLL_LAST_NANOS.put(id, now);

        float current = (elapsed < 0.0 || elapsed > ROLL_STALE_SECONDS) ? 0.0F : SMOOTHED_ROLLS.get(id);
        double dt = (elapsed < 0.0 || elapsed > ROLL_STALE_SECONDS) ? (1.0 / 60.0) : elapsed;
        float next = stepRollDegrees(current, targetRollDeg, dt);
        SMOOTHED_ROLLS.put(id, next);
        return next;
    }

    public static float getCachedBlend(Player player) {
        if (player == null) {
            return 0.0F;
        }
        return BLENDS.get(player.getId());
    }
}
