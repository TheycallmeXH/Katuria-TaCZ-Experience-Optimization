package com.katuria.taczopt.compat.tuck;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.logging.LogUtils;
import com.mojang.math.Axis;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.client.model.BedrockAnimatedModel;
import com.ztweaks.client.ZtRefitScreen;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.fml.ModList;

/**
 * Bridges {@code TaCZ Additions} wall-proximity gun tuck into {@code tacz_first_to_third}'s
 * {@code GunReplay.solve} pipeline so both the 3rd-person firearm and both arms (via {@code HandRig}
 * IK and {@code GunClear} chest clearance) tuck smoothly near walls.
 * <p>
 * Zero compile-time dependency on either optional mod.
 */
public final class ThirdPersonGunTuckRuntime {
    private static final int MAX_TRACKED_PLAYERS = 128;
    private static final long STALE_ENTRY_NANOS = 3_000_000_000L;

    private static final Map<UUID, PlayerTuckState> STATES = new HashMap<>();

    // Current GunReplay.solve render-thread context
    private static Player activeSolvePlayer;
    private static float activeSolvePartialTick;

    // Lazy cached handles for tacz_first_to_third SightAnchor.apply
    private static boolean sightAnchorResolved;
    private static MethodHandle sightAnchorApply;

    // Lazy cached handles for taczadditions config & math
    private static boolean taczAdditionsResolved;
    private static boolean taczAdditionsAvailable;
    private static Field tuckProgressField;
    private static Object syncedEnableGunTuck;
    private static Object syncedTuckDistance;
    private static Object syncedTuckMaxAngle;
    private static Object syncedTuckMaxTranslate;
    private static Method syncedValueGet;
    private static Method calculateTargetMethod;

    private static final class PlayerTuckState {
        float progress;
        float sprintBlend;
        long lastNanos = -1L;
    }

    private ThirdPersonGunTuckRuntime() {
    }

    public static void registerClientEvents() {
        MinecraftForge.EVENT_BUS.addListener(ThirdPersonGunTuckRuntime::onLevelUnload);
        MinecraftForge.EVENT_BUS.addListener(ThirdPersonGunTuckRuntime::onClientTick);
    }

    public static void clear() {
        STATES.clear();
        activeSolvePlayer = null;
        activeSolvePartialTick = 0.0F;
    }

    private static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) {
            clear();
        }
    }

    private static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            if (!STATES.isEmpty()) {
                STATES.clear();
            }
            return;
        }
        long now = System.nanoTime();
        if (!STATES.isEmpty()) {
            STATES.entrySet().removeIf(e -> now - e.getValue().lastNanos > STALE_ENTRY_NANOS);
        }

        // Keep local player's GunTuckHandler.tuckProgress fresh while in third person
        // (in 3P, GunItemRendererWrapper.renderFirstPerson does not run).
        LocalPlayer player = mc.player;
        if (player != null && !mc.isPaused() && !mc.options.getCameraType().isFirstPerson()
                && ThirdPersonGunTuckConfig.enabled && ensureTaczAdditions()) {
            if (player.getMainHandItem().getItem() instanceof IGun) {
                float progress = samplePlayerTuckProgress(mc, player, 1.0F, now);
                writeLocalTuckProgress(progress);
            } else {
                writeLocalTuckProgress(0.0F);
                STATES.remove(player.getUUID());
            }
        }
    }

    public static void beginSolve(Player player, float partialTick) {
        activeSolvePlayer = player;
        activeSolvePartialTick = partialTick;
    }

    public static void endSolve() {
        activeSolvePlayer = null;
        activeSolvePartialTick = 0.0F;
    }

    /**
     * Redirect target for {@code SightAnchor.apply(PoseStack, BedrockAnimatedModel, float)} inside
     * {@code GunReplay.solve}. Invokes the original {@code SightAnchor.apply} and then injects the
     * scaled third-person gun tuck transform before {@code ProneCorrection}, {@code HandRig.carry},
     * {@code GunClear.push}, and {@code HandRig.arm}.
     */
    public static void applySightAnchorAndTuck(PoseStack poseStack, BedrockAnimatedModel model, float aim) {
        invokeOriginalSightAnchor(poseStack, model, aim);

        Player player = activeSolvePlayer;
        if (player == null || poseStack == null || !ThirdPersonGunTuckConfig.enabled) {
            return;
        }
        if (!(player.getMainHandItem().getItem() instanceof IGun)) {
            return;
        }
        if (!ensureTaczAdditions() || !readEnableGunTuck()) {
            return;
        }

        Minecraft mc = Minecraft.getInstance();
        boolean isLocal = player == mc.player;
        if (isLocal && mc.screen instanceof ZtRefitScreen) {
            return;
        }
        if (!isLocal && !ThirdPersonGunTuckConfig.includeRemotePlayers) {
            return;
        }

        long now = System.nanoTime();
        float progress = samplePlayerTuckProgress(mc, player, activeSolvePartialTick, now);
        if (progress <= 1.0E-4F) {
            return;
        }

        PlayerTuckState state = STATES.get(player.getUUID());
        float sprintBlend = state != null ? state.sprintBlend : (player.isSprinting() ? 1.0F : 0.0F);
        float maxAngle = readSyncedFloat(syncedTuckMaxAngle, 60.0F);
        float maxTranslate = readSyncedFloat(syncedTuckMaxTranslate, 1.0F);

        ThirdPersonGunTuckMath.TuckPose pose = ThirdPersonGunTuckMath.computePose(
                progress,
                maxAngle,
                maxTranslate,
                sprintBlend,
                ThirdPersonGunTuckConfig.angleScale,
                ThirdPersonGunTuckConfig.translateScale,
                ThirdPersonGunTuckConfig.pivotZ
        );
        if (!pose.isActive()) {
            return;
        }

        if (pose.pivotZ() > 1.0E-4F) {
            poseStack.translate(0.0F, 0.0F, -pose.pivotZ());
            poseStack.mulPose(Axis.XP.rotationDegrees(-pose.pitchDegrees()));
            poseStack.translate(0.0F, 0.0F, pose.pivotZ());
        } else {
            poseStack.mulPose(Axis.XP.rotationDegrees(-pose.pitchDegrees()));
        }
        if (Math.abs(pose.translateZ()) > 1.0E-4F) {
            poseStack.translate(0.0F, 0.0F, pose.translateZ());
        }
    }

    private static float samplePlayerTuckProgress(Minecraft mc, Player player, float partialTick, long now) {
        boolean isLocal = player == mc.player;
        PlayerTuckState state = getOrCreateState(player.getUUID());
        float dt;
        if (state.lastNanos < 0L) {
            dt = 1.0F / 60.0F;
        } else {
            dt = Math.min(0.10F, Math.max(0.0F, (now - state.lastNanos) / 1_000_000_000.0F));
        }
        state.lastNanos = now;

        float targetSprint = player.isSprinting() ? 1.0F : 0.0F;
        state.sprintBlend = ThirdPersonGunTuckMath.advance(state.sprintBlend, targetSprint, dt);

        if (isLocal && mc.options.getCameraType().isFirstPerson()) {
            float raw = readLocalTuckProgress();
            state.progress = Float.isFinite(raw) ? Math.max(0.0F, Math.min(1.0F, raw)) : 0.0F;
            return state.progress;
        }

        if (!readEnableGunTuck()) {
            state.progress = ThirdPersonGunTuckMath.advance(state.progress, 0.0F, dt);
            return state.progress;
        }

        float distance = readSyncedFloat(syncedTuckDistance, 1.0F);
        float target = 0.0F;
        if (distance > 0.0F && Float.isFinite(distance)) {
            target = computeTarget(player, partialTick, distance);
        }
        state.progress = ThirdPersonGunTuckMath.advance(state.progress, target, dt);
        if (isLocal) {
            writeLocalTuckProgress(state.progress);
        }
        return state.progress;
    }

    private static PlayerTuckState getOrCreateState(UUID id) {
        PlayerTuckState state = STATES.get(id);
        if (state != null) {
            return state;
        }
        if (STATES.size() >= MAX_TRACKED_PLAYERS) {
            STATES.clear();
        }
        state = new PlayerTuckState();
        STATES.put(id, state);
        return state;
    }

    private static void invokeOriginalSightAnchor(PoseStack poseStack, BedrockAnimatedModel model, float aim) {
        resolveSightAnchor();
        if (sightAnchorApply == null) {
            return;
        }
        try {
            sightAnchorApply.invokeExact(poseStack, model, aim);
        } catch (Throwable t) {
            if (t instanceof VirtualMachineError err) throw err;
            if (t instanceof ThreadDeath td) throw td;
            LogUtils.getLogger().warn("[KTEO] Failed to invoke tacz_first_to_third SightAnchor.apply", t);
        }
    }

    private static void resolveSightAnchor() {
        if (sightAnchorResolved) {
            return;
        }
        sightAnchorResolved = true;
        try {
            Class<?> anchorClass = Class.forName("com.raiiiden.taczfirsttothird.client.anim.SightAnchor");
            sightAnchorApply = MethodHandles.publicLookup().findStatic(
                    anchorClass,
                    "apply",
                    MethodType.methodType(void.class, PoseStack.class, BedrockAnimatedModel.class, float.class)
            );
        } catch (Throwable t) {
            if (t instanceof VirtualMachineError err) throw err;
            if (t instanceof ThreadDeath td) throw td;
            LogUtils.getLogger().warn("[KTEO] SightAnchor.apply unavailable for 3P gun tuck compat", t);
        }
    }

    private static boolean ensureTaczAdditions() {
        if (taczAdditionsResolved) {
            return taczAdditionsAvailable;
        }
        taczAdditionsResolved = true;
        if (!ModList.get().isLoaded("taczadditions")) {
            return false;
        }
        try {
            Class<?> handlerClass = Class.forName("com.raiiiden.taczadditions.client.GunTuckHandler");
            tuckProgressField = handlerClass.getField("tuckProgress");

            Class<?> mathClass = Class.forName("com.raiiiden.taczadditions.util.GunTuckMath");
            calculateTargetMethod = mathClass.getMethod("calculateTarget", LivingEntity.class, float.class, float.class);

            Object common = Class.forName("com.raiiiden.taczadditions.config.TacZAdditionsConfig")
                    .getField("COMMON").get(null);
            Class<?> commonClass = common.getClass();
            syncedEnableGunTuck = commonClass.getField("enableGunTuck").get(common);
            syncedTuckDistance = commonClass.getField("tuckDistance").get(common);
            syncedTuckMaxAngle = commonClass.getField("tuckMaxAngle").get(common);
            syncedTuckMaxTranslate = commonClass.getField("tuckMaxTranslate").get(common);
            syncedValueGet = syncedEnableGunTuck.getClass().getMethod("get");

            taczAdditionsAvailable = true;
        } catch (Throwable t) {
            if (t instanceof VirtualMachineError err) throw err;
            if (t instanceof ThreadDeath td) throw td;
            taczAdditionsAvailable = false;
            LogUtils.getLogger().warn("[KTEO] TaCZ Additions Gun Tuck handles unavailable for 3P mapping", t);
        }
        return taczAdditionsAvailable;
    }

    private static boolean readEnableGunTuck() {
        if (syncedEnableGunTuck == null || syncedValueGet == null) {
            return false;
        }
        try {
            return Boolean.TRUE.equals(syncedValueGet.invoke(syncedEnableGunTuck));
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            return false;
        }
    }

    private static float readSyncedFloat(Object syncedValue, float fallback) {
        if (syncedValue == null || syncedValueGet == null) {
            return fallback;
        }
        try {
            Object raw = syncedValueGet.invoke(syncedValue);
            if (raw instanceof Number n) {
                float val = n.floatValue();
                if (Float.isFinite(val)) {
                    return val;
                }
            }
        } catch (ReflectiveOperationException | RuntimeException ignored) {
        }
        return fallback;
    }

    private static float computeTarget(LivingEntity entity, float partialTick, float distance) {
        if (calculateTargetMethod == null) {
            return 0.0F;
        }
        try {
            Object raw = calculateTargetMethod.invoke(null, entity, partialTick, distance);
            if (raw instanceof Float f && Float.isFinite(f)) {
                return Math.max(0.0F, Math.min(1.0F, f));
            }
        } catch (ReflectiveOperationException | RuntimeException ignored) {
        }
        return 0.0F;
    }

    private static float readLocalTuckProgress() {
        if (tuckProgressField == null) {
            return 0.0F;
        }
        try {
            return tuckProgressField.getFloat(null);
        } catch (IllegalAccessException | RuntimeException ignored) {
            return 0.0F;
        }
    }

    private static void writeLocalTuckProgress(float progress) {
        if (tuckProgressField == null || !Float.isFinite(progress)) {
            return;
        }
        try {
            tuckProgressField.setFloat(null, Math.max(0.0F, Math.min(1.0F, progress)));
        } catch (IllegalAccessException | RuntimeException ignored) {
        }
    }
}
