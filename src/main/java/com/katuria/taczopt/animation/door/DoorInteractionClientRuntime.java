package com.katuria.taczopt.animation.door;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.tacz.guns.api.client.gameplay.IClientPlayerGunOperator;
import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.entity.ReloadState;
import com.tacz.guns.api.item.IGun;
import com.ztweaks.client.ZtRefitScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.fml.ModList;
import org.mods.gd656peek.compat.other.ExternalModCompat;
import org.mods.gd656peek.compat.parcool.ParCoolCompat;
import org.mods.gd656peek.compat.tacz.TaczCompat;

import javax.annotation.Nullable;
import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Strictly client-only runtime driving first-person and third-person door-interaction hand reach
 * animations.
 * <p>
 * Compatibility guarantees:
 * <ul>
 *   <li><b>TaCZ 1.2.0-hotfix / hotfix2</b>: Drives {@code LeftHandRender.render} (6-arg buffered
 *       overload + 5-arg fallback) and subtle one-handed tilt in {@code BedrockGunModel.render}
 *       (11-arg canonical overload) with balanced push/pop PoseStack guards.</li>
 *   <li><b>tacz_first_to_third</b>: Third-person arm blending runs right around
 *       {@code EntityModel.renderToBuffer} at Mixin priority 1200 (after {@code tacz_first_to_third}'s
 *       priority 1100 {@code GunReplay.layArms}) and restores the saved arm pose immediately after
 *       {@code renderToBuffer} so {@code ItemInHandLayer} / EMF see zero dirty state.</li>
 *   <li><b>Z-Tweaks / TaCZ-Labs / GD656Peek / ParCool / FirstBody</b>: Automatically suppresses
 *       when any screen is open (including {@code ZtRefitScreen} / {@code GunRefitScreen}), during
 *       ADS ({@code AdsSightTracker} remains untouched), during reload/bolt/melee/draw, during
 *       blocking ParCool actions, and skips local-player 3P arm edits in first-person camera so
 *       {@code firstbody} never double-renders an arm.</li>
 * </ul>
 */
public final class DoorInteractionClientRuntime {
    private static final String TAA_MOD_ID = "locknar_doorkick";
    private static final double MAX_CLIENT_REACH_BLOCKS = 5.0D;
    private static final long SMOOTH_ABORT_FADE_MS = 85L;

    private static final DoorCooldownTracker LOCAL_COOLDOWN = new DoorCooldownTracker();
    private static final Map<Integer, ActiveReach> REMOTE_REACHES = new ConcurrentHashMap<>();

    private static volatile ActiveReach localReach = null;
    private static boolean clientEventsRegistered = false;
    private static Boolean taaLoadedCache = null;

    private DoorInteractionClientRuntime() {
    }

    private static final class ActiveReach {
        final long startMs;
        final int durationMs;
        final DoorBlockClassifier.DoorKind kind;
        final boolean reachWithLeftArm;
        final int hotbarSlot;
        final boolean holdingTaczGun;
        volatile long abortStartMs = -1L;

        ActiveReach(
                long startMs,
                int durationMs,
                DoorBlockClassifier.DoorKind kind,
                boolean reachWithLeftArm,
                int hotbarSlot,
                boolean holdingTaczGun
        ) {
            this.startMs = startMs;
            this.durationMs = durationMs;
            this.kind = kind;
            this.reachWithLeftArm = reachWithLeftArm;
            this.hotbarSlot = hotbarSlot;
            this.holdingTaczGun = holdingTaczGun;
        }

        void beginSmoothAbort(long nowMs) {
            if (abortStartMs < 0L) {
                abortStartMs = nowMs;
            }
        }

        float progressAt(long nowMs) {
            if (durationMs <= 0) {
                return -1.0f;
            }
            long elapsed = nowMs - startMs;
            if (elapsed < 0L || elapsed > durationMs) {
                return -1.0f;
            }
            if (abortStartMs >= 0L && (nowMs - abortStartMs) >= SMOOTH_ABORT_FADE_MS) {
                return -1.0f;
            }
            return (float) elapsed / (float) durationMs;
        }

        float abortFadeMultiplier(long nowMs) {
            long abortStart = this.abortStartMs;
            if (abortStart < 0L) {
                return 1.0f;
            }
            return DoorReachCurve.evaluateAbortFadeMultiplier(nowMs - abortStart, SMOOTH_ABORT_FADE_MS);
        }
    }

    public record ArmPoseSnapshot(
            boolean leftArm,
            float armX, float armY, float armZ,
            float armXRot, float armYRot, float armZRot,
            boolean armVisible,
            float sleeveX, float sleeveY, float sleeveZ,
            float sleeveXRot, float sleeveYRot, float sleeveZRot,
            boolean sleeveVisible
    ) {
        static ArmPoseSnapshot capture(PlayerModel<?> model, boolean leftArm) {
            ModelPart arm = leftArm ? model.leftArm : model.rightArm;
            ModelPart sleeve = leftArm ? model.leftSleeve : model.rightSleeve;
            return new ArmPoseSnapshot(
                    leftArm,
                    arm.x, arm.y, arm.z, arm.xRot, arm.yRot, arm.zRot, arm.visible,
                    sleeve.x, sleeve.y, sleeve.z, sleeve.xRot, sleeve.yRot, sleeve.zRot, sleeve.visible
            );
        }

        void restore(PlayerModel<?> model) {
            ModelPart arm = leftArm ? model.leftArm : model.rightArm;
            ModelPart sleeve = leftArm ? model.leftSleeve : model.rightSleeve;
            arm.x = armX;
            arm.y = armY;
            arm.z = armZ;
            arm.xRot = armXRot;
            arm.yRot = armYRot;
            arm.zRot = armZRot;
            arm.visible = armVisible;

            sleeve.x = sleeveX;
            sleeve.y = sleeveY;
            sleeve.z = sleeveZ;
            sleeve.xRot = sleeveXRot;
            sleeve.yRot = sleeveYRot;
            sleeve.zRot = sleeveZRot;
            sleeve.visible = sleeveVisible;
        }
    }

    /**
     * Registers client Forge event listeners. Call once from {@code KteoClientInit.initClient()}.
     */
    public static synchronized void registerClientEvents() {
        if (clientEventsRegistered) {
            return;
        }
        clientEventsRegistered = true;
        MinecraftForge.EVENT_BUS.addListener(DoorInteractionClientRuntime::onClientTick);
        MinecraftForge.EVENT_BUS.addListener(DoorInteractionClientRuntime::onClientLoggingOut);
        MinecraftForge.EVENT_BUS.addListener(DoorInteractionClientRuntime::onClientLoggingIn);
    }

    public static void clearLocal() {
        localReach = null;
    }

    public static void clearAll() {
        localReach = null;
        REMOTE_REACHES.clear();
        LOCAL_COOLDOWN.clear();
    }

    public static boolean isLocalActive() {
        return getLocalProgress() >= 0.0f;
    }

    /**
     * Returns the current local reach envelope weight {@code [0, 1]} (including smooth abort
     * fade-out) so other first-person left-hand modifiers (such as foregrip rail calibration) can
     * smoothly hand off to the interaction animation and blend back onto the foregrip with zero jump.
     */
    public static float getLocalActiveBlendWeight() {
        ActiveReach reach = localReach;
        if (reach == null) {
            return 0.0f;
        }
        long nowMs = System.currentTimeMillis();
        float progress = reach.progressAt(nowMs);
        if (progress < 0.0f) {
            localReach = null;
            return 0.0f;
        }
        DoorReachCurve.EnvelopeSample env = DoorReachCurve.evaluateEnvelope(progress);
        return DoorReachCurve.clamp01(env.reachWeight() * reach.abortFadeMultiplier(nowMs));
    }

    public static void onServerGlobalStateSync(boolean enabled) {
        DoorInteractionGlobalState.setClientServerAllowed(enabled);
        if (!enabled) {
            clearAll();
        }
    }

    public static void onRemoteDoorReach(int entityId, int durationMs, int blockKindOrdinal, boolean reachWithLeftArm) {
        if (!DoorAnimationConfig.enabled || !DoorAnimationConfig.enableThirdPersonArmReach) {
            return;
        }
        if (!DoorInteractionGlobalState.isClientServerAllowed() || shouldYieldToTaa()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && mc.player.getId() == entityId) {
            // Local player already triggered with zero latency
            return;
        }
        DoorBlockClassifier.DoorKind kind = DoorBlockClassifier.DoorKind.fromOrdinal(blockKindOrdinal);
        if (kind == DoorBlockClassifier.DoorKind.NONE) {
            kind = DoorBlockClassifier.DoorKind.DOOR;
        }
        int clampedDuration = Mth.clamp(durationMs, 140, 600);
        REMOTE_REACHES.put(entityId, new ActiveReach(
                System.currentTimeMillis(),
                clampedDuration,
                kind,
                reachWithLeftArm,
                -1,
                false
        ));
    }

    public static void onClientRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || event.getEntity() != player) {
            return;
        }
        if (mc.level == null) {
            return;
        }

        BlockPos pos = event.getPos();
        BlockState state = mc.level.getBlockState(pos);
        DoorBlockClassifier.DoorKind kind = DoorBlockClassifier.classify(state);
        if (kind == DoorBlockClassifier.DoorKind.NONE) {
            return;
        }
        if (!DoorBlockClassifier.isWithinReach(
                player.getX(),
                player.getEyeY(),
                player.getZ(),
                pos.getX(),
                pos.getY(),
                pos.getZ(),
                MAX_CLIENT_REACH_BLOCKS
        )) {
            return;
        }

        boolean holdingGun = IGun.getIGunOrNull(player.getMainHandItem()) != null;
        if (!holdingGun) {
            // Never trigger door-open hand animation for vanilla / non-TaCZ items or empty hands
            return;
        }

        boolean sneakSecondaryUse = player.isSecondaryUseActive()
                && (!player.getMainHandItem().isEmpty() || !player.getOffhandItem().isEmpty());
        DoorSuppressionEvaluator.Context ctx = buildLocalContext(mc, player, sneakSecondaryUse, kind.isContainer());
        if (!DoorSuppressionEvaluator.isAllowed(ctx, DoorAnimationConfig.createSuppressionRules())) {
            return;
        }

        long nowMs = System.currentTimeMillis();
        long posKey = DoorCooldownTracker.packBlockPos(pos.getX(), pos.getY(), pos.getZ());
        if (!LOCAL_COOLDOWN.tryAcquire(player.getUUID(), posKey, nowMs, DoorAnimationConfig.cooldownMs)) {
            return;
        }

        boolean reachWithLeftArm = DoorInteractionController.resolveReachArmIsLeft(player);
        int tunedDurationMs = DoorReachCurve.recommendedDurationMs(DoorAnimationConfig.durationMs, kind);
        localReach = new ActiveReach(
                nowMs,
                tunedDurationMs,
                kind,
                reachWithLeftArm,
                player.getInventory().selected,
                true
        );
    }

    private static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        long nowMs = System.currentTimeMillis();

        ActiveReach current = localReach;
        if (current != null) {
            if (player == null
                    || current.progressAt(nowMs) < 0.0f
                    || player.getInventory().selected != current.hotbarSlot
                    || IGun.getIGunOrNull(player.getMainHandItem()) == null) {
                localReach = null;
            } else if (!DoorSuppressionEvaluator.isAllowed(
                    buildLocalContext(mc, player, false, current.kind.isContainer()),
                    DoorAnimationConfig.createSuppressionRules()
            )) {
                // Smoothly fade out over 85ms on ADS/reload/melee/ParCool instead of snapping in 1 frame
                current.beginSmoothAbort(nowMs);
            }
        }

        if (!REMOTE_REACHES.isEmpty()) {
            Iterator<Map.Entry<Integer, ActiveReach>> it = REMOTE_REACHES.entrySet().iterator();
            while (it.hasNext()) {
                Map.Entry<Integer, ActiveReach> entry = it.next();
                if (entry.getValue().progressAt(nowMs) < 0.0f || mc.level == null) {
                    it.remove();
                }
            }
        }
    }

    private static void onClientLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        clearAll();
        DoorInteractionGlobalState.resetClientState();
    }

    private static void onClientLoggingIn(ClientPlayerNetworkEvent.LoggingIn event) {
        clearAll();
        DoorInteractionGlobalState.resetClientState();
    }

    // =========================================================================
    // First-Person Mixin Hooks (TaCZ LeftHandRender + BedrockGunModel)
    // =========================================================================

    public static boolean shouldTransformTaczLeftHand(@Nullable ItemDisplayContext context) {
        if (context == null || !context.firstPerson()) {
            return false;
        }
        if (!DoorAnimationConfig.enabled || !DoorAnimationConfig.enableFirstPersonTaczHand) {
            return false;
        }
        ActiveReach reach = localReach;
        if (reach == null || !reach.holdingTaczGun) {
            return false;
        }
        long nowMs = System.currentTimeMillis();
        if (reach.progressAt(nowMs) < 0.0f) {
            localReach = null;
            return false;
        }
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null
                || !mc.options.getCameraType().isFirstPerson()
                || ExternalModCompat.isShoulderSurfingThirdPerson()) {
            return false;
        }
        if (mc.screen != null && !isAllowedContainerScreen(mc, reach.kind.isContainer())) {
            reach.beginSmoothAbort(nowMs);
        }
        if (IGun.getIGunOrNull(player.getMainHandItem()) == null) {
            return false;
        }
        if (!DoorSuppressionEvaluator.isAllowed(
                buildLocalContext(mc, player, false, reach.kind.isContainer()),
                DoorAnimationConfig.createSuppressionRules()
        )) {
            reach.beginSmoothAbort(nowMs);
        }
        return reach.abortFadeMultiplier(nowMs) > 1e-4f;
    }

    public static void applyTaczLeftHandTransform(@Nullable PoseStack poseStack) {
        if (poseStack == null) {
            return;
        }
        ActiveReach reach = localReach;
        if (reach == null) {
            return;
        }
        long nowMs = System.currentTimeMillis();
        float progress = reach.progressAt(nowMs);
        if (progress < 0.0f) {
            localReach = null;
            return;
        }
        float fade = reach.abortFadeMultiplier(nowMs);
        if (fade <= 1e-4f) {
            return;
        }
        DoorReachCurve.FirstPersonHandPose pose = DoorReachCurve.sampleFirstPersonTaczHand(
                progress,
                DoorAnimationConfig.reachIntensity * fade,
                reach.kind
        );
        if (pose.phase() == DoorReachCurve.Phase.IDLE || pose.weight() <= 1e-4f) {
            return;
        }

        poseStack.translate(pose.tx(), pose.ty(), pose.tz());
        poseStack.mulPose(Axis.XP.rotationDegrees(pose.rotXDeg()));
        poseStack.mulPose(Axis.YP.rotationDegrees(pose.rotYDeg()));
        poseStack.mulPose(Axis.ZP.rotationDegrees(pose.rotZDeg()));
        float s = pose.scale();
        if (Math.abs(s - 1.0f) > 1e-4f) {
            poseStack.scale(s, s, s);
        }
    }

    public static boolean shouldApplyFirstPersonGunTilt(
            @Nullable ItemStack gunStack,
            @Nullable ItemDisplayContext context
    ) {
        if (gunStack == null || context == null || !context.firstPerson()) {
            return false;
        }
        if (!DoorAnimationConfig.enabled
                || !DoorAnimationConfig.enableFirstPersonGunTilt
                || DoorAnimationConfig.gunTiltStrength <= 1e-4f) {
            return false;
        }
        if (IGun.getIGunOrNull(gunStack) == null) {
            return false;
        }
        return shouldTransformTaczLeftHand(context);
    }

    public static void applyFirstPersonGunTilt(@Nullable PoseStack poseStack) {
        if (poseStack == null) {
            return;
        }
        ActiveReach reach = localReach;
        if (reach == null) {
            return;
        }
        long nowMs = System.currentTimeMillis();
        float progress = reach.progressAt(nowMs);
        if (progress < 0.0f) {
            return;
        }
        float fade = reach.abortFadeMultiplier(nowMs);
        if (fade <= 1e-4f) {
            return;
        }
        // Smoothly attenuate gun tilt when TaCZ Additions wall-tuck is active so the weapon never clips walls
        float tuckAtten = 1.0f - Mth.clamp(TaczCompat.getTaczAdditionsGunTuckProgress(), 0.0f, 1.0f);
        float effectiveStrength = DoorAnimationConfig.gunTiltStrength * fade * tuckAtten;
        if (effectiveStrength <= 1e-4f) {
            return;
        }
        DoorReachCurve.FirstPersonGunPose tilt = DoorReachCurve.sampleFirstPersonGunTilt(
                progress,
                effectiveStrength,
                reach.kind
        );
        if (tilt.weight() <= 1e-4f) {
            return;
        }
        poseStack.translate(tilt.tx(), tilt.ty(), tilt.tz());
        poseStack.mulPose(Axis.XP.rotationDegrees(tilt.rotXDeg()));
        poseStack.mulPose(Axis.YP.rotationDegrees(tilt.rotYDeg()));
        poseStack.mulPose(Axis.ZP.rotationDegrees(tilt.rotZDeg()));
    }

    // =========================================================================
    // Third-Person Arm Reach Mixin Hooks (LivingEntityRenderer.render @ prio 1200)
    // =========================================================================

    @Nullable
    public static ArmPoseSnapshot beforeThirdPersonModelRender(
            @Nullable LivingEntity entity,
            @Nullable PlayerModel<?> model,
            float partialTick
    ) {
        if (!(entity instanceof Player player) || model == null) {
            return null;
        }
        if (!DoorAnimationConfig.enabled || !DoorAnimationConfig.enableThirdPersonArmReach) {
            return null;
        }
        if (!DoorInteractionGlobalState.isClientServerAllowed() || shouldYieldToTaa()) {
            return null;
        }

        Minecraft mc = Minecraft.getInstance();
        boolean isLocal = mc.player != null && mc.player == player;
        if (isLocal
                && mc.options.getCameraType().isFirstPerson()
                && !ExternalModCompat.isShoulderSurfingThirdPerson()) {
            // Never distort local first-person body renderers (e.g. firstbody) while 1P hand animation runs
            return null;
        }

        ActiveReach reach = isLocal ? localReach : REMOTE_REACHES.get(player.getId());
        if (reach == null) {
            return null;
        }
        long nowMs = System.currentTimeMillis();
        float progress = reach.progressAt(nowMs);
        if (progress < 0.0f) {
            if (isLocal) {
                localReach = null;
            } else {
                REMOTE_REACHES.remove(player.getId());
            }
            return null;
        }
        float fade = reach.abortFadeMultiplier(nowMs);
        if (fade <= 1e-4f) {
            return null;
        }

        boolean holdingGun = IGun.getIGunOrNull(player.getMainHandItem()) != null;
        if (!holdingGun) {
            if (isLocal) {
                localReach = null;
            } else {
                REMOTE_REACHES.remove(player.getId());
            }
            return null;
        }

        if (!DoorSuppressionEvaluator.isThirdPersonArmReachAllowed(
                DoorAnimationConfig.enabled,
                DoorAnimationConfig.enableThirdPersonArmReach,
                DoorInteractionGlobalState.isClientServerAllowed(),
                shouldYieldToTaa(),
                holdingGun,
                DoorAnimationConfig.requireTaczGun,
                player.isAlive(),
                player.isSpectator(),
                player.isSleeping(),
                player.isInvisible(),
                player.isSwimming() || player.isFallFlying() || player.getPose() == Pose.SWIMMING,
                player.isVisuallyCrawling(),
                isParCoolBlockingForDoor(player)
        )) {
            return null;
        }

        float headPitchDeg = Mth.lerp(partialTick, player.xRotO, player.getXRot());
        DoorReachCurve.ThirdPersonArmPose armPose = DoorReachCurve.sampleThirdPersonArm(
                progress,
                DoorAnimationConfig.reachIntensity * fade,
                headPitchDeg,
                reach.kind,
                reach.reachWithLeftArm
        );
        if (armPose.phase() == DoorReachCurve.Phase.IDLE || armPose.blendWeight() <= 1e-4f) {
            return null;
        }

        boolean useLeftArm = reach.reachWithLeftArm;
        ArmPoseSnapshot saved = ArmPoseSnapshot.capture(model, useLeftArm);
        ModelPart arm = useLeftArm ? model.leftArm : model.rightArm;
        ModelPart sleeve = useLeftArm ? model.leftSleeve : model.rightSleeve;

        float w = armPose.blendWeight();
        arm.xRot = DoorReachCurve.lerp(arm.xRot, armPose.targetXRotRad(), w);
        arm.yRot = DoorReachCurve.lerp(arm.yRot, armPose.targetYRotRad(), w);
        arm.zRot = DoorReachCurve.lerp(arm.zRot, armPose.targetZRotRad(), w);
        arm.x += armPose.offsetX();
        arm.y += armPose.offsetY();
        arm.z += armPose.offsetZ();
        sleeve.copyFrom(arm);
        return saved;
    }

    public static void afterThirdPersonModelRender(
            @Nullable PlayerModel<?> model,
            @Nullable ArmPoseSnapshot saved
    ) {
        if (model != null && saved != null) {
            saved.restore(model);
        }
    }

    // =========================================================================
    // Helpers
    // =========================================================================

    private static boolean isAllowedContainerScreen(Minecraft mc, boolean isContainerInteraction) {
        if (!isContainerInteraction || mc.screen == null) {
            return false;
        }
        return mc.screen instanceof AbstractContainerScreen<?> && !(mc.screen instanceof ZtRefitScreen);
    }

    private static DoorSuppressionEvaluator.Context buildLocalContext(
            Minecraft mc,
            LocalPlayer player,
            boolean sneakSecondaryUse,
            boolean allowContainerScreen
    ) {
        ItemStack mainHand = player.getMainHandItem();
        boolean holdingGun = IGun.getIGunOrNull(mainHand) != null;

        boolean aiming = false;
        float aimProgress = 0.0f;
        boolean reloading = false;
        boolean bolting = false;
        boolean meleeActive = false;
        boolean drawing = false;

        if (holdingGun) {
            IClientPlayerGunOperator clientOp = IClientPlayerGunOperator.fromLocalPlayer(player);
            if (clientOp != null) {
                aiming = clientOp.isAim();
                aimProgress = clientOp.getClientAimingProgress(mc.getFrameTime());
            }
            IGunOperator gunOp = IGunOperator.fromLivingEntity(player);
            if (gunOp != null) {
                ReloadState reloadState = gunOp.getSynReloadState();
                reloading = reloadState != null
                        && reloadState.getStateType() != null
                        && reloadState.getStateType().isReloading();
                bolting = gunOp.getSynIsBolting();
                meleeActive = gunOp.getSynMeleeCoolDown() > 0L;
                drawing = gunOp.getSynDrawCoolDown() > 0L;
            }
        }

        boolean blockingScreenOpen = mc.screen != null && !isAllowedContainerScreen(mc, allowContainerScreen);

        return DoorSuppressionEvaluator.Context.builder()
                .serverAllowed(DoorInteractionGlobalState.isClientServerAllowed())
                .taczAnimationAdditionsLoaded(isTaaModLoaded())
                .screenOpen(blockingScreenOpen)
                .alive(player.isAlive())
                .spectator(player.isSpectator())
                .sleeping(player.isSleeping())
                .invisible(player.isInvisible())
                .swimmingOrFallFlying(
                        player.isSwimming()
                                || player.isFallFlying()
                                || player.isVisuallyCrawling()
                                || player.getPose() == Pose.SWIMMING
                )
                .parCoolBlockingAction(isParCoolBlockingForDoor(player))
                .sneakSecondaryUseBypass(sneakSecondaryUse)
                .holdingTaczGun(holdingGun)
                .aiming(aiming)
                .aimingProgress(aimProgress)
                .reloading(reloading)
                .bolting(bolting)
                .meleeActive(meleeActive)
                .drawing(drawing)
                .build();
    }

    private static boolean isParCoolBlockingForDoor(Player player) {
        if (player == null) {
            return false;
        }
        ParCoolCompat.Snapshot snap = ParCoolCompat.inspect(player);
        return snap.blockingAction || snap.crawling || ParCoolCompat.hasBlockingParkourAnimation(player, snap);
    }

    private static boolean shouldYieldToTaa() {
        return DoorAnimationConfig.yieldToTaczAnimationAdditions && isTaaModLoaded();
    }

    private static boolean isTaaModLoaded() {
        if (taaLoadedCache == null) {
            ModList modList = ModList.get();
            taaLoadedCache = modList != null && modList.isLoaded(TAA_MOD_ID);
        }
        return taaLoadedCache;
    }

    private static float getLocalProgress() {
        ActiveReach reach = localReach;
        if (reach == null) {
            return -1.0f;
        }
        float p = reach.progressAt(System.currentTimeMillis());
        if (p < 0.0f) {
            localReach = null;
        }
        return p;
    }
}
