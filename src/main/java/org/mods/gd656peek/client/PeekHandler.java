package org.mods.gd656peek.client;

import com.katuria.taczopt.GunWeight;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource.BufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.ClipContext.Block;
import net.minecraft.world.level.ClipContext.Fluid;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.HitResult.Type;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent.Stage;
import net.minecraftforge.client.event.RenderPlayerEvent.Pre;
import net.minecraftforge.client.event.ViewportEvent.ComputeCameraAngles;
import net.minecraftforge.client.settings.KeyModifier;
import net.minecraftforge.event.TickEvent.ClientTickEvent;
import net.minecraftforge.event.TickEvent.Phase;
import net.minecraftforge.event.TickEvent.RenderTickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.mods.gd656peek.Config;
import org.mods.gd656peek.CornerBraceRecoilHelper;
import org.mods.gd656peek.PeekDynamics;
import org.mods.gd656peek.PeekHitboxGeometry;
import org.mods.gd656peek.PeekLeanEyePosition;
import org.mods.gd656peek.PeekMath;
import org.mods.gd656peek.PeekRestrictions;
import org.mods.gd656peek.ServerConfig;
import org.mods.gd656peek.client.config.ClothConfigBridge;
import org.mods.gd656peek.client.keybinding.KeyBindings;
import org.mods.gd656peek.compat.other.ExternalModCompat;
import org.mods.gd656peek.compat.parcool.ParCoolCompat;
import org.mods.gd656peek.compat.tacz.TaczCompat;
import org.mods.gd656peek.network.PeekNetworking;

@EventBusSubscriber(
    modid = "katuria_tacz_opt",
    value = {Dist.CLIENT}
)
public final class PeekHandler {
    private static final float TICK_DURATION_SECONDS = 0.05F;
    private static final double AUTO_PEEK_SHOULDER_OFFSET = 0.42;
    private static final double AUTO_PEEK_MIN_FACE_ALIGNMENT = 0.45;
    private static final double CAMERA_WALL_NEAR_MARGIN = 0.18;
    private static final int[][] OBB_EDGE_INDICES = new int[][]{
        {0, 1}, {1, 2}, {2, 3}, {3, 0}, {4, 5}, {5, 6}, {6, 7}, {7, 4}, {0, 4}, {1, 5}, {2, 6}, {3, 7}
    };

    private static final PeekInputController INPUT_CONTROLLER = new PeekInputController();
    private static final WallSafeOffsetController OFFSET_CONTROLLER = new WallSafeOffsetController();

    // Tick-layer dynamics (physical offset + network sync)
    private static final PeekDynamics.Channel TICK_FACTOR_CHANNEL = new PeekDynamics.Channel();
    private static final PeekDynamics.Channel TICK_OFFSET_CHANNEL = new PeekDynamics.Channel();
    private static float prevTickFactor = 0.0F;
    private static float prevTickOffset = 0.0F;

    // Frame-rate-independent visual dynamics (camera roll + horizontal offset + arc drop)
    private static final PeekDynamics.Channel VISUAL_FACTOR_CHANNEL = new PeekDynamics.Channel();
    private static final PeekDynamics.Channel VISUAL_POSTURE_ROLL_CHANNEL = new PeekDynamics.Channel();
    private static final PeekDynamics.Channel VISUAL_POSTURE_OFFSET_CHANNEL = new PeekDynamics.Channel();
    private static final PeekDynamics.Params POSTURE_SMOOTH_PARAMS = new PeekDynamics.Params(
        0.14F,
        0.14F,
        1.0F,
        0.0F,
        0.0F,
        1.0F
    );
    private static long lastFrameNanos = 0L;

    // Target state
    private static int targetDirection = 0;
    private static float targetLeanScale = 0.0F;
    private static float weightScale = 1.0F;
    private static float targetLeanFactor = 0.0F;
    private static float targetAngleDeg = 0.0F;
    private static float targetLateralOffset = 0.0F;
    private static boolean targetAutomatic = false;
    private static PeekRestrictions.PeekPosture lastPosture = PeekRestrictions.PeekPosture.STANDING;
    private static PeekRestrictions.PeekPosture prevPosture = PeekRestrictions.PeekPosture.STANDING;
    private static int postureTransitionGraceTicks = 0;

    // Corner-braced recoil reduction state (updated per tick to avoid raycasts on shot frames)
    private static boolean cornerBraceGrounded = false;
    private static boolean cornerBraceHasCover = false;
    private static int cornerBraceGraceTicks = 0;

    // Last rendered camera poses (for pixel-accurate First-Person <-> ShoulderSurfing aim-point sync)
    private static Vec3 lastFirstPersonCameraPos = null;
    private static float lastFirstPersonXRot = 0.0F;
    private static float lastFirstPersonYRot = 0.0F;
    private static long lastFirstPersonPoseMs = 0L;

    private static Vec3 lastThirdPersonCameraPos = null;
    private static float lastThirdPersonXRot = 0.0F;
    private static float lastThirdPersonYRot = 0.0F;
    private static long lastThirdPersonPoseMs = 0L;

    static {
        VISUAL_POSTURE_ROLL_CHANNEL.snapTo(1.0F);
        VISUAL_POSTURE_OFFSET_CHANNEL.snapTo(1.0F);
        PeekLeanEyePosition.registerClientProvider(PeekHandler::getLeanedEyePositionForEntity);
    }

    // Auto-peek state
    private static int autoPeekDirection = 0;
    private static int autoPeekCandidateDirection = 0;
    private static int autoPeekCandidateTicks = 0;
    private static int autoPeekReleaseTicks = 0;

    // Network dedup state
    private static final InputSync INPUT_SYNC = new InputSync();
    private static int clientTicks = 0;

    // Synced server rules snapshot
    private static ServerConfig.Snapshot serverSnapshot = ServerConfig.Snapshot.defaults();
    private static Object lastClientLevel = null;

    // Smooth remote players
    private static final PeekDynamics.Params REMOTE_PARAMS =
        new PeekDynamics.Params(0.14F, 0.14F, 0.90F, 0.0F, 0.90F, 0.85F);
    private static final Map<UUID, RemotePeekState> REMOTE_STATES = new ConcurrentHashMap<>();

    private PeekHandler() {
    }

    @SubscribeEvent
    public static void onClientLogout(ClientPlayerNetworkEvent.LoggingOut evt) {
        reset();
        REMOTE_STATES.clear();
        serverSnapshot = ServerConfig.Snapshot.defaults();
        INPUT_SYNC.reset();
        lastClientLevel = null;
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent evt) {
        if (evt.phase != Phase.END) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        clientTicks++;

        while (KeyBindings.OPEN_CONFIG.consumeClick()) {
            ClothConfigBridge.openConfigScreen(mc.screen);
        }

        LocalPlayer player = mc.player;
        if (player == null || !player.isAlive()) {
            targetDirection = 0;
            targetLeanScale = 0.0F;
            targetLeanFactor = 0.0F;
            targetAngleDeg = 0.0F;
            targetLateralOffset = 0.0F;
            targetAutomatic = false;
            sendPeekStateIfNeeded();
            reset();
            lastClientLevel = null;
            return;
        }

        if (mc.level != lastClientLevel) {
            reset();
            REMOTE_STATES.clear();
            lastClientLevel = mc.level;
        }

        prevTickFactor = TICK_FACTOR_CHANNEL.value();
        prevTickOffset = TICK_OFFSET_CHANNEL.value();
        INPUT_CONTROLLER.tickCooldown();

        updateDesiredPeekState(mc, player);

        weightScale = targetDirection != 0 && serverSnapshot.peekWeightStrength > 0
            ? GunWeight.peekDuration(GunWeight.equipped(player), serverSnapshot.peekWeightStrength) : 1.0F;
        PeekDynamics.Params params = Config.buildDynamicsParams(serverSnapshot.peekDurationSeconds, weightScale);
        TICK_FACTOR_CHANNEL.step(targetLeanFactor, TICK_DURATION_SECONDS, params);
        float desiredOffset = TICK_OFFSET_CHANNEL.step(targetLateralOffset, TICK_DURATION_SECONDS, params);

        if (serverSnapshot.keepFeetStationary) {
            // Feet remain 100% planted; smoothly undo any legacy offset if player just toggled this setting
            if (OFFSET_CONTROLLER.appliedVector().lengthSqr() > 1.0E-6) {
                applyLocalLateralOffset(player, 0.0F);
            }
        } else {
            applyLocalLateralOffset(player, desiredOffset);
        }
        sendPeekStateIfNeeded();
        tickRemoteStates();
        pruneRemoteStates();
    }

    private static void updateDesiredPeekState(Minecraft mc, LocalPlayer player) {
        PeekRestrictions.PlayerStateSnapshot state = PeekRestrictions.PlayerStateSnapshot.capture(player);
        lastPosture = PeekRestrictions.resolvePosture(state);
        if (lastPosture != prevPosture) {
            postureTransitionGraceTicks = 8;
            prevPosture = lastPosture;
        } else if (postureTransitionGraceTicks > 0) {
            postureTransitionGraceTicks--;
        }
        PeekRestrictions.Rules rules = serverSnapshot.toRules();
        PeekRestrictions.AccessDecision decision = PeekRestrictions.evaluate(state, rules);

        // GUI screen guard: never accept new keys or auto-peek while a menu/refit screen is open
        if (mc.screen != null) {
            if (Config.resetPeekOnGuiOpen) {
                INPUT_CONTROLLER.clearDirectionalState();
                clearAutoPeekState();
                applyEffectiveTargetState(player, 0, false, PeekRestrictions.AccessDecision.BLOCKED, lastPosture);
            }
            return;
        }

        if (decision == PeekRestrictions.AccessDecision.BLOCKED) {
            INPUT_CONTROLLER.clearDirectionalState();
            clearAutoPeekState();
            applyEffectiveTargetState(player, 0, false, decision, lastPosture);
            return;
        }

        long nowMs = System.currentTimeMillis();
        int cooldownTicks = secondsToTicks(serverSnapshot.peekIntervalSeconds);
        int manualDirection = INPUT_CONTROLLER.update(
            isPeekKeyDown(mc, KeyBindings.PEEK_LEFT),
            isPeekKeyDown(mc, KeyBindings.PEEK_RIGHT),
            nowMs,
            serverSnapshot.keyPeekEnabled,
            Config.peekInputMode,
            Config.holdOverlapPriority,
            Config.dualPeekResets,
            Config.inputBufferMs,
            cooldownTicks,
            serverSnapshot.bypassCooldownOnDirectionSwitch
        );

        int automaticDirection = resolveAutoPeekDirection(player, state, manualDirection == 0);
        int desiredDirection = manualDirection != 0 ? manualDirection : automaticDirection;
        boolean automatic = manualDirection == 0 && automaticDirection != 0;

        // Tactical sprint cancel when entering a peek
        if (desiredDirection != 0
            && state.isSprintingEffective()
            && serverSnapshot.sprintPeekBehavior == PeekRestrictions.SprintPeekBehavior.CANCEL_SPRINT) {
            player.setSprinting(false);
        }

        applyEffectiveTargetState(player, desiredDirection, automatic, decision, lastPosture);
        updateCornerBraceState(player, state);

        // PUBG-style ShoulderSurfing shoulder auto-swap when peeking left/right in 3rd-person
        if (Config.shoulderSurfingSyncEnabled
            && Config.shoulderSurfingReturnMode == Config.ShoulderSurfingReturnMode.KEEP_SWAPPED_SHOULDER
            && targetDirection != 0
            && ExternalModCompat.isShoulderSurfingThirdPerson()) {
            double currentOffsetX = ExternalModCompat.getShoulderSurfingOffsetX();
            if (ExternalModCompat.shouldSwapShoulder(currentOffsetX, targetDirection)) {
                ExternalModCompat.swapShoulderSurfingShoulder();
            }
        }
    }

    private static void applyEffectiveTargetState(
        LocalPlayer player,
        int desiredDirection,
        boolean automatic,
        PeekRestrictions.AccessDecision decision,
        PeekRestrictions.PeekPosture posture
    ) {
        if (desiredDirection == 0) {
            targetDirection = 0;
            targetLeanScale = 0.0F;
            targetLeanFactor = 0.0F;
            targetAngleDeg = 0.0F;
            targetLateralOffset = 0.0F;
            targetAutomatic = false;
            return;
        }

        float fullOffset = decision == PeekRestrictions.AccessDecision.VISUAL_ONLY
            ? 0.0F
            : ServerConfig.offsetForDirection(
                desiredDirection,
                posture,
                serverSnapshot.playerLateralOffset,
                serverSnapshot.crouchOffsetMultiplier,
                serverSnapshot.proneOffsetMultiplier
            );

        float wallScale = 1.0F;
        if (Config.wallClearanceLimitEnabled && player != null) {
            Vec3 anchorEye = player.getEyePosition().subtract(OFFSET_CONTROLLER.appliedVector());
            wallScale = WallClearanceLimiter.computeClearanceFactor(
                anchorEye,
                player.getYRot(),
                desiredDirection,
                posture,
                Math.abs(fullOffset),
                Config.wallClearanceMargin,
                Config.wallClearanceHeadSwingReach,
                Config.wallClearanceMinThreshold,
                (start, dir, maxDist) -> {
                    HitResult hit = clip(player, start, dir, maxDist);
                    return hit.getType() == Type.MISS ? maxDist : start.distanceTo(hit.getLocation());
                }
            );
        }

        if (wallScale <= 1.0E-4F) {
            // Completely flush against wall: cannot lean into the wall
            targetDirection = 0;
            targetLeanScale = 0.0F;
            targetLeanFactor = 0.0F;
            targetAngleDeg = 0.0F;
            targetLateralOffset = 0.0F;
            targetAutomatic = false;
            return;
        }

        targetDirection = desiredDirection;
        targetLeanScale = wallScale;
        targetLeanFactor = desiredDirection * wallScale;
        targetAutomatic = automatic;

        float postureRollMult = postureRollMultiplier(posture);
        float baseAngle = (float) Config.leanAngle * postureRollMult * wallScale;
        targetAngleDeg = desiredDirection < 0 ? -baseAngle : baseAngle;
        targetLateralOffset = fullOffset * wallScale;
    }

    private static int resolveAutoPeekDirection(
        LocalPlayer player,
        PeekRestrictions.PlayerStateSnapshot state,
        boolean allowAutoPeek
    ) {
        if (!Config.autoPeekEnabled
            || !allowAutoPeek
            || state.passenger
            || state.flying
            || state.isSwimmingInWater()
            || state.isBlockingParkourAction()) {
            clearAutoPeekState();
            return 0;
        }

        if (Config.suppressAutoPeekWhenGunTucked && TaczCompat.isTaczAdditionsGunTucked()) {
            clearAutoPeekState();
            return 0;
        }

        if (!isAutoPeekInputAllowed(player, state)) {
            clearAutoPeekState();
            return 0;
        }

        double detectDistance = Config.autoPeekDetectDistance;
        double clearSightDistance = detectDistance + 0.90;
        Vec3 forward = PeekMath.getForwardVector(player.getYRot());
        Vec3 left = PeekMath.getOffsetBasisVector(player.getYRot());
        Vec3 right = left.scale(-1.0);
        Vec3 sampleEye = player.getEyePosition().subtract(OFFSET_CONTROLLER.appliedVector());

        // Check if cover is directly in front of center eye/chest (include upper probe when crouching near cover)
        BlockHitResult centerHit = clipBlock(player, sampleEye.add(0.0, -0.35, 0.0), forward, detectDistance);
        if (centerHit == null) {
            centerHit = clipBlock(player, sampleEye.add(0.0, -0.10, 0.0), forward, detectDistance);
        }
        if (centerHit == null && (state.crouching || postureTransitionGraceTicks > 0)) {
            centerHit = clipBlock(player, sampleEye.add(0.0, 0.25, 0.0), forward, detectDistance);
        }

        // Check lateral sightlines (wide shoulder probes looking past the cover edge)
        boolean leftBlockedNear = isBlocked(player, sampleEye.add(left.scale(AUTO_PEEK_SHOULDER_OFFSET)), forward, detectDistance)
            || isBlocked(player, sampleEye.add(left.scale(AUTO_PEEK_SHOULDER_OFFSET)).add(0.0, -0.35, 0.0), forward, detectDistance);
        boolean rightBlockedNear = isBlocked(player, sampleEye.add(right.scale(AUTO_PEEK_SHOULDER_OFFSET)), forward, detectDistance)
            || isBlocked(player, sampleEye.add(right.scale(AUTO_PEEK_SHOULDER_OFFSET)).add(0.0, -0.35, 0.0), forward, detectDistance);

        boolean leftClearFar = !isBlocked(player, sampleEye.add(left.scale(AUTO_PEEK_SHOULDER_OFFSET + 0.12)), forward, clearSightDistance);
        boolean rightClearFar = !isBlocked(player, sampleEye.add(right.scale(AUTO_PEEK_SHOULDER_OFFSET + 0.12)), forward, clearSightDistance);

        if (centerHit == null) {
            if (autoPeekDirection == 1 && rightClearFar && (leftBlockedNear || postureTransitionGraceTicks > 0)) {
                return confirmAutoPeekCandidate(1);
            }
            if (autoPeekDirection == -1 && leftClearFar && (rightBlockedNear || postureTransitionGraceTicks > 0)) {
                return confirmAutoPeekCandidate(-1);
            }
            return confirmAutoPeekCandidate(0);
        }

        if (getFaceAlignment(forward, centerHit.getDirection()) < AUTO_PEEK_MIN_FACE_ALIGNMENT) {
            if (postureTransitionGraceTicks > 0 && autoPeekDirection != 0) {
                boolean activeSideClear = autoPeekDirection == 1 ? rightClearFar : leftClearFar;
                if (activeSideClear) {
                    return confirmAutoPeekCandidate(autoPeekDirection);
                }
            }
            return confirmAutoPeekCandidate(0);
        }

        int candidate = 0;
        if (!rightBlockedNear && rightClearFar && leftBlockedNear) {
            candidate = 1;
        } else if (!leftBlockedNear && leftClearFar && rightBlockedNear) {
            candidate = -1;
        } else if (rightClearFar && !leftClearFar) {
            candidate = 1;
        } else if (leftClearFar && !rightClearFar) {
            candidate = -1;
        }

        return confirmAutoPeekCandidate(candidate);
    }

    private static boolean isPeekKeyDown(Minecraft mc, KeyMapping mapping) {
        if (mapping == null || mapping.isUnbound()) {
            return false;
        }
        if (mapping.isDown()) {
            return true;
        }
        // Fallback direct GLFW check when no modifier is configured so holding Shift/C/Ctrl
        // (or amecsapi / modifier conflicts) never swallows Q/E while crouching!
        if (mc.screen == null
            && mapping.getKeyModifier() == KeyModifier.NONE
            && mapping.getKey().getType() == InputConstants.Type.KEYSYM) {
            return InputConstants.isKeyDown(mc.getWindow().getWindow(), mapping.getKey().getValue());
        }
        return false;
    }

    private static boolean isAutoPeekInputAllowed(LocalPlayer player, PeekRestrictions.PlayerStateSnapshot state) {
        if (state.isLandProne()) {
            return Config.autoPeekAllowProne
                || (Config.autoPeekRequireAim && isAimReadyForAutoPeek(player));
        }
        boolean crouchingAllowed = Config.autoPeekAllowCrouch && state.crouching;
        boolean aimingAllowed = Config.autoPeekRequireAim && isAimReadyForAutoPeek(player);
        boolean standingAllowed = Config.autoPeekAllowStanding && !state.crouching;
        return standingAllowed || crouchingAllowed || aimingAllowed;
    }

    private static boolean isAimReadyForAutoPeek(LocalPlayer player) {
        if (TaczCompat.isClientAiming(player) || player.isUsingItem()) {
            return true;
        }
        return TaczCompat.getClientAimingProgress(player, 1.0F) >= (float) Config.autoPeekAimThreshold;
    }

    private static boolean isBlocked(LocalPlayer player, Vec3 start, Vec3 direction, double distance) {
        return clip(player, start, direction, distance).getType() != Type.MISS;
    }

    private static HitResult clip(LocalPlayer player, Vec3 start, Vec3 direction, double distance) {
        return player.level()
            .clip(new ClipContext(start, start.add(direction.scale(distance)), Block.COLLIDER, Fluid.NONE, player));
    }

    private static BlockHitResult clipBlock(LocalPlayer player, Vec3 start, Vec3 direction, double distance) {
        if (clip(player, start, direction, distance) instanceof BlockHitResult blockHit
            && blockHit.getType() != Type.MISS) {
            return blockHit;
        }
        return null;
    }

    private static double getFaceAlignment(Vec3 forward, Direction hitFace) {
        Vec3 faceNormal = Vec3.atLowerCornerOf(hitFace.getNormal());
        return faceNormal.dot(forward.scale(-1.0));
    }

    private static int confirmAutoPeekCandidate(int candidate) {
        int confirmTicks = Math.max(1, Mth.ceil(Config.autoPeekConfirmMs / 50.0F));
        int releaseTicks = Math.max(1, Mth.ceil(Config.autoPeekReleaseMs / 50.0F));

        if (candidate == 0) {
            autoPeekCandidateDirection = 0;
            autoPeekCandidateTicks = 0;
            if (autoPeekDirection != 0) {
                autoPeekReleaseTicks++;
                if (autoPeekReleaseTicks >= releaseTicks) {
                    autoPeekDirection = 0;
                }
            }
            return autoPeekDirection;
        }

        autoPeekReleaseTicks = 0;
        if (candidate != autoPeekCandidateDirection) {
            autoPeekCandidateDirection = candidate;
            autoPeekCandidateTicks = 1;
            return autoPeekDirection == candidate ? autoPeekDirection : 0;
        }
        autoPeekCandidateTicks++;
        if (autoPeekCandidateTicks >= confirmTicks) {
            autoPeekDirection = candidate;
        }
        return autoPeekDirection;
    }

    private static void clearAutoPeekState() {
        autoPeekDirection = 0;
        autoPeekCandidateDirection = 0;
        autoPeekCandidateTicks = 0;
        autoPeekReleaseTicks = 0;
    }

    private static void applyLocalLateralOffset(LocalPlayer player, float desiredOffset) {
        OFFSET_CONTROLLER.applyTick(
            desiredOffset,
            player.getYRot(),
            Config.wallSafeDisplacementMode,
            (dx, dz) -> {
                double beforeX = player.getX();
                double beforeZ = player.getZ();
                boolean wasOnGround = player.onGround();
                player.move(MoverType.SELF, new Vec3(dx, 0.0, dz));
                player.setOnGround(wasOnGround);
                return new Vec3(player.getX() - beforeX, 0.0, player.getZ() - beforeZ);
            }
        );
    }

    private static void reset() {
        weightScale = 1.0F;
        INPUT_CONTROLLER.reset();
        OFFSET_CONTROLLER.reset();
        TICK_FACTOR_CHANNEL.reset();
        TICK_OFFSET_CHANNEL.reset();
        VISUAL_FACTOR_CHANNEL.reset();
        VISUAL_POSTURE_ROLL_CHANNEL.snapTo(1.0F);
        VISUAL_POSTURE_OFFSET_CHANNEL.snapTo(1.0F);
        prevTickFactor = 0.0F;
        prevTickOffset = 0.0F;
        lastFrameNanos = 0L;
        targetDirection = 0;
        targetLeanScale = 0.0F;
        targetLeanFactor = 0.0F;
        targetAngleDeg = 0.0F;
        targetLateralOffset = 0.0F;
        targetAutomatic = false;
        lastPosture = PeekRestrictions.PeekPosture.STANDING;
        prevPosture = PeekRestrictions.PeekPosture.STANDING;
        postureTransitionGraceTicks = 0;
        cornerBraceGrounded = false;
        cornerBraceHasCover = false;
        cornerBraceGraceTicks = 0;
        lastFirstPersonCameraPos = null;
        lastThirdPersonCameraPos = null;
        lastFirstPersonPoseMs = 0L;
        lastThirdPersonPoseMs = 0L;
        clearAutoPeekState();
    }

    private static void sendPeekStateIfNeeded() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.getConnection() == null) {
            return;
        }
        if (INPUT_SYNC.update(clientTicks, targetDirection, targetAutomatic, targetAngleDeg, targetLeanScale)) {
            PeekNetworking.sendPeekInput(targetAngleDeg, targetDirection, targetAutomatic, targetLeanScale);
        }
    }

    static final class InputSync {
        private int direction = Integer.MIN_VALUE;
        private boolean automatic;
        private float angle;
        private float scale;

        void reset() {
            direction = Integer.MIN_VALUE;
        }

        boolean update(int tick, int nextDirection, boolean nextAutomatic, float nextAngle, float nextScale) {
            if (direction == nextDirection && automatic == nextAutomatic
                && Math.abs(angle - nextAngle) <= 0.05F && Math.abs(scale - nextScale) <= 0.03F
                && (nextDirection == 0 || tick % 10 != 0)) {
                return false;
            }
            direction = nextDirection;
            automatic = nextAutomatic;
            angle = nextAngle;
            scale = nextScale;
            return true;
        }
    }

    private static void tickRemoteStates() {
        if (REMOTE_STATES.isEmpty()) {
            return;
        }
        var states = REMOTE_STATES.values().iterator();
        while (states.hasNext()) {
            RemotePeekState state = states.next();
            state.prevAngleDeg = state.angleChannel.value();
            state.prevLateralOffset = state.offsetChannel.value();
            // Keep the last interpolation frame before dropping a released player.
            if (state.targetAngleDeg == 0.0F && state.targetLateralOffset == 0.0F
                && state.angleChannel.isSettledAt(0.0F) && state.offsetChannel.isSettledAt(0.0F)) {
                states.remove();
                continue;
            }
            state.angleChannel.step(state.targetAngleDeg, TICK_DURATION_SECONDS, REMOTE_PARAMS);
            state.offsetChannel.step(state.targetLateralOffset, TICK_DURATION_SECONDS, REMOTE_PARAMS);
        }
    }

    private static void pruneRemoteStates() {
        if (!REMOTE_STATES.isEmpty() && clientTicks % 40 == 0) {
            long now = System.currentTimeMillis();
            REMOTE_STATES.entrySet().removeIf(entry -> now - entry.getValue().lastUpdateMs > 4000L);
        }
    }

    @SubscribeEvent
    public static void onRenderTick(RenderTickEvent evt) {
        if (evt.phase != Phase.START) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        long now = System.nanoTime();
        if (mc.isPaused() || mc.player == null) {
            lastFrameNanos = now;
            return;
        }
        float dt = lastFrameNanos == 0L ? 0.0F : (float) ((now - lastFrameNanos) * 1.0E-9);
        lastFrameNanos = now;
        if (dt <= 1.0E-6F) {
            return;
        }

        // Step high-refresh visual channels strictly ONCE per rendered frame
        if (Config.frameRateIndependentVisual) {
            PeekDynamics.Params params = Config.buildDynamicsParams(serverSnapshot.peekDurationSeconds, weightScale);
            VISUAL_FACTOR_CHANNEL.step(targetLeanFactor, dt, params);
        }
        VISUAL_POSTURE_ROLL_CHANNEL.step(postureRollMultiplier(lastPosture), dt, POSTURE_SMOOTH_PARAMS);
        VISUAL_POSTURE_OFFSET_CHANNEL.step(postureOffsetMultiplier(lastPosture), dt, POSTURE_SMOOTH_PARAMS);
    }

    private static float getCurrentVisualLeanFactor(float partialTick) {
        return Config.frameRateIndependentVisual
            ? VISUAL_FACTOR_CHANNEL.value()
            : Mth.lerp(partialTick, prevTickFactor, TICK_FACTOR_CHANNEL.value());
    }

    public static float getVisualLeanFactor() {
        return Config.frameRateIndependentVisual
            ? VISUAL_FACTOR_CHANNEL.value()
            : TICK_FACTOR_CHANNEL.value();
    }

    private static float getSmoothedMaxLateralOffset() {
        return Math.max(0.0F, serverSnapshot.playerLateralOffset * Math.max(0.0F, VISUAL_POSTURE_OFFSET_CHANNEL.value()));
    }

    /**
     * Expands First Body's horizontal camera-to-feet guard threshold squared strictly by the active
     * first-person lean camera shift when keepFeetStationary is enabled, so the body remains visible
     * even at large lateral lean offsets (> 0.60 blocks) while preserving freecam protection.
     */
    public static double getFirstBodyHorizontalThresholdSq(double originalThresholdSq) {
        if (!serverSnapshot.keepFeetStationary) {
            return originalThresholdSq;
        }
        float visualFactor = Math.abs(getVisualLeanFactor());
        if (visualFactor <= 1.0E-4F) {
            return originalThresholdSq;
        }
        double baseRadius = Math.sqrt(Math.max(0.0, originalThresholdSq));
        double leanRadius = (double) visualFactor * getSmoothedMaxLateralOffset();
        double expanded = baseRadius + leanRadius + 0.12;
        return expanded * expanded;
    }

    private static void updateCornerBraceState(LocalPlayer player, PeekRestrictions.PlayerStateSnapshot state) {
        cornerBraceGrounded = player.onGround() || state.isLandProne();
        if (!serverSnapshot.cornerBraceRecoilEnabled || targetDirection == 0 || !cornerBraceGrounded) {
            cornerBraceHasCover = false;
            cornerBraceGraceTicks = 0;
            return;
        }
        if (!serverSnapshot.cornerBraceRequireCover) {
            cornerBraceHasCover = true;
            cornerBraceGraceTicks = 0;
            return;
        }
        Vec3 anchorEye = player.getEyePosition().subtract(OFFSET_CONTROLLER.appliedVector());
        Vec3 leanedEye = getLeanedEyePositionForEntity(player, 1.0F);
        boolean detected = CornerBraceRecoilHelper.detectCoverBrace(
            anchorEye,
            leanedEye,
            player.getYRot(),
            targetDirection,
            CornerBraceRecoilHelper.DEFAULT_COVER_RANGE,
            CornerBraceRecoilHelper.DEFAULT_CLEAR_SIGHT_RANGE,
            (start, dir, maxDist) -> {
                HitResult hit = clip(player, start, dir, maxDist);
                return hit.getType() == Type.MISS ? maxDist : start.distanceTo(hit.getLocation());
            }
        );
        if (detected) {
            cornerBraceHasCover = true;
            cornerBraceGraceTicks = 4;
        } else if (cornerBraceGraceTicks > 0) {
            cornerBraceGraceTicks--;
            cornerBraceHasCover = cornerBraceGraceTicks > 0;
        } else {
            cornerBraceHasCover = false;
        }
    }

    public static float getCornerBracePitchRecoilMultiplier() {
        return CornerBraceRecoilHelper.computeEffectiveRecoilMultiplier(
            serverSnapshot.cornerBraceRecoilEnabled,
            serverSnapshot.cornerBraceRequireCover,
            cornerBraceGrounded,
            cornerBraceHasCover,
            getVisualLeanFactor(),
            serverSnapshot.cornerBracePitchRecoilMultiplier
        );
    }

    public static float getCornerBraceYawRecoilMultiplier() {
        return CornerBraceRecoilHelper.computeEffectiveRecoilMultiplier(
            serverSnapshot.cornerBraceRecoilEnabled,
            serverSnapshot.cornerBraceRequireCover,
            cornerBraceGrounded,
            cornerBraceHasCover,
            getVisualLeanFactor(),
            serverSnapshot.cornerBraceYawRecoilMultiplier
        );
    }

    /**
     * Client-side provider for {@link PeekLeanEyePosition}: returns the wall-safe leaned eye position
     * matching the first-person camera shift so TaCZ Additions gun tucking and ShoulderSurfing aim sync
     * raycast from the player's actual leaned head position.
     */
    public static Vec3 getLeanedEyePositionForEntity(LivingEntity entity, float partialTick) {
        if (entity == null) {
            return Vec3.ZERO;
        }
        Vec3 baseEye = entity.getEyePosition(partialTick);
        if (!serverSnapshot.keepFeetStationary || entity.level() == null) {
            return baseEye;
        }
        Minecraft mc = Minecraft.getInstance();
        if (entity == mc.player) {
            float visualFactor = getCurrentVisualLeanFactor(partialTick);
            if (Math.abs(visualFactor) <= 1.0E-4F) {
                return baseEye;
            }
            float maxOffset = getSmoothedMaxLateralOffset();
            if (maxOffset <= 1.0E-4F) {
                return baseEye;
            }
            float yaw = Mth.lerp(partialTick, entity.yRotO, entity.getYRot());
            // PeekMath basis points LEFT; visualFactor > 0 is Right -> negate
            float signedLateral = -visualFactor * maxOffset;
            Vec3 safeShift = PeekMath.computeWallSafeLeanShift(entity.level(), entity, baseEye, yaw, signedLateral, 0.14);
            double arcDrop = Config.cameraArcDropAmount > 1.0E-4
                ? Config.cameraArcDropAmount * visualFactor * visualFactor
                : 0.0;
            return new Vec3(baseEye.x + safeShift.x, baseEye.y - arcDrop, baseEye.z + safeShift.z);
        }
        if (entity instanceof Player remotePlayer) {
            float remoteOffset = getRenderOffsetForPlayer(remotePlayer, partialTick);
            if (Math.abs(remoteOffset) <= 0.005F) {
                return baseEye;
            }
            float yaw = Mth.lerp(partialTick, remotePlayer.yRotO, remotePlayer.getYRot());
            Vec3 safeShift = PeekMath.computeWallSafeLeanShift(remotePlayer.level(), remotePlayer, baseEye, yaw, remoteOffset, 0.14);
            return safeShift.lengthSqr() > 1.0E-6 ? baseEye.add(safeShift.x, 0.0, safeShift.z) : baseEye;
        }
        return baseEye;
    }

    public static void recordFirstPersonCameraPose(Vec3 pos, float xRot, float yRot) {
        lastFirstPersonCameraPos = pos;
        lastFirstPersonXRot = xRot;
        lastFirstPersonYRot = yRot;
        lastFirstPersonPoseMs = System.currentTimeMillis();
    }

    public static void recordThirdPersonCameraPose(Vec3 pos, float xRot, float yRot) {
        lastThirdPersonCameraPos = pos;
        lastThirdPersonXRot = xRot;
        lastThirdPersonYRot = yRot;
        lastThirdPersonPoseMs = System.currentTimeMillis();
    }

    public static boolean hasRecentFirstPersonPose() {
        return lastFirstPersonCameraPos != null && (System.currentTimeMillis() - lastFirstPersonPoseMs) <= 500L;
    }

    public static Vec3 getLastFirstPersonCameraPos() {
        return lastFirstPersonCameraPos;
    }

    public static float getLastFirstPersonXRot() {
        return lastFirstPersonXRot;
    }

    public static float getLastFirstPersonYRot() {
        return lastFirstPersonYRot;
    }

    public static boolean hasRecentThirdPersonPose() {
        return lastThirdPersonCameraPos != null && (System.currentTimeMillis() - lastThirdPersonPoseMs) <= 500L;
    }

    public static Vec3 getLastThirdPersonCameraPos() {
        return lastThirdPersonCameraPos;
    }

    public static float getLastThirdPersonXRot() {
        return lastThirdPersonXRot;
    }

    public static float getLastThirdPersonYRot() {
        return lastThirdPersonYRot;
    }

    /**
     * Computes the high-refresh first-person camera offset (horizontal lateral lean + subtle arc drop)
     * in CameraMixin.setup. When keepFeetStationary is true, both horizontal camera motion AND roll
     * are driven by VISUAL_FACTOR_CHANNEL at full monitor refresh rate with visual wall-clip protection.
     */
    public static Vec3 computeFirstPersonCameraShift(
        BlockGetter level, Entity entity, Vec3 cameraPos, float partialTick
    ) {
        float visualFactor = getCurrentVisualLeanFactor(partialTick);
        if (Math.abs(visualFactor) <= 1.0E-4F) {
            return Vec3.ZERO;
        }

        double arcDrop = Config.cameraArcDropAmount > 1.0E-4
            ? Config.cameraArcDropAmount * visualFactor * visualFactor
            : 0.0;

        if (!serverSnapshot.keepFeetStationary || !(entity instanceof Player player)) {
            return arcDrop > 1.0E-5 ? new Vec3(0.0, -arcDrop, 0.0) : Vec3.ZERO;
        }

        float maxPostureOffset = getSmoothedMaxLateralOffset();
        if (maxPostureOffset <= 1.0E-4F) {
            return arcDrop > 1.0E-5 ? new Vec3(0.0, -arcDrop, 0.0) : Vec3.ZERO;
        }

        float yaw = Mth.lerp(partialTick, player.yRotO, player.getYRot());
        // PeekMath basis points LEFT; visualFactor > 0 is Right -> negate visualFactor
        Vec3 lateralBasis = PeekMath.getOffsetBasisVector(yaw).normalize();
        double signedDistance = -(double) visualFactor * maxPostureOffset;
        Vec3 desiredShift = lateralBasis.scale(signedDistance);

        // Built-in camera wall-clip protection so camera never clips inside a wall block
        double desiredLen = Math.abs(signedDistance);
        Vec3 safeShift = desiredShift;
        if (level != null && desiredLen > 1.0E-4) {
            Vec3 probeDir = desiredShift.scale(1.0 / desiredLen);
            Vec3 probeEnd = cameraPos.add(probeDir.scale(desiredLen + CAMERA_WALL_NEAR_MARGIN));
            HitResult hit = level.clip(new ClipContext(cameraPos, probeEnd, Block.VISUAL, Fluid.NONE, entity));
            if (hit.getType() != Type.MISS) {
                double hitDist = cameraPos.distanceTo(hit.getLocation());
                double allowed = Math.max(0.0, hitDist - CAMERA_WALL_NEAR_MARGIN);
                if (allowed < desiredLen) {
                    safeShift = probeDir.scale(allowed);
                }
            }
        }

        return new Vec3(safeShift.x, -arcDrop, safeShift.z);
    }

    @SubscribeEvent
    public static void onComputeCameraAngles(ComputeCameraAngles evt) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null) {
            return;
        }

        float partial = (float) evt.getPartialTick();
        float visualFactor = getCurrentVisualLeanFactor(partial);
        if (Math.abs(visualFactor) <= 1.0E-4F) {
            return;
        }

        boolean firstPerson = mc.options.getCameraType().isFirstPerson()
            && !ExternalModCompat.isShoulderSurfingThirdPerson();
        float postureMult = VISUAL_POSTURE_ROLL_CHANNEL.value();

        float rollDeg;
        if (firstPerson) {
            float adsProgress = TaczCompat.getClientAimingProgress(player, partial);
            float adsMult = Mth.lerp(adsProgress, 1.0F, (float) Config.adsRollMultiplier);
            float tiltGunMult = TaczCompat.isTaczTweaksTiltGunActive(player)
                ? (float) Config.taczTweaksTiltGunRollMultiplier
                : 1.0F;
            rollDeg = visualFactor * (float) Config.leanAngle * postureMult * adsMult * tiltGunMult;
        } else {
            if (!Config.thirdPersonCameraRollEnabled) {
                return;
            }
            rollDeg = visualFactor * (float) Config.thirdPersonLeanAngle * postureMult;
        }

        evt.setRoll(evt.getRoll() + rollDeg);
    }

    @SubscribeEvent
    public static void onRenderPlayerPre(Pre evt) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return;
        }
        Player target = evt.getEntity();
        float partial = evt.getPartialTick();
        float interpolatedAngle = getRenderAngleForPlayer(target, partial);
        if (Math.abs(interpolatedAngle) <= 0.05F) {
            return;
        }
        if (target == mc.player && mc.options.getCameraType().isFirstPerson()
            && !ExternalModCompat.isShoulderSurfingThirdPerson()) {
            return;
        }
        var state = PeekRestrictions.PlayerStateSnapshot.capture(target);
        if (state.isBlockingParkourAction() || ParCoolCompat.hasBlockingParkourAnimation(target, state.parcool)) {
            return;
        }
        float bodyYaw = Mth.rotLerp(partial, target.yBodyRotO, target.yBodyRot);
        PoseStack pose = evt.getPoseStack();
        if (state.isLandProne()) {
            // Roll in world space about the prone chest before vanilla pitches the model.
            // This also moves the third-person weapon when a gun animation owns both arms.
            float offset = getRenderOffsetForPlayer(target, partial);
            float shift = Mth.clamp(offset * (serverSnapshot.keepFeetStationary ? 0.55F : 0.22F), -0.23F, 0.23F);
            pose.mulPose(Axis.YP.rotationDegrees(-bodyYaw));
            pose.translate(shift, 0.26F, 0.0F);
            pose.mulPose(Axis.ZP.rotationDegrees(Mth.clamp(interpolatedAngle * 0.65F, -12F, 12F)));
            pose.translate(0.0F, -0.26F, 0.0F);
            pose.mulPose(Axis.YP.rotationDegrees(bodyYaw));
            return;
        }
        if (serverSnapshot.betterPeekModelEnabled && PlayerAnimatorBridge.shouldSuppressLegacyTransform(target)) {
            return;
        }

        pose.mulPose(Axis.YP.rotationDegrees(-bodyYaw));
        pose.mulPose(Axis.ZP.rotationDegrees(interpolatedAngle));
        float maxAbs = (float) Math.max(1.0, Config.thirdPersonLeanAngle);
        float ratio = Mth.clamp(interpolatedAngle / maxAbs, -1.5F, 1.5F);
        float shift = 0.15F * ratio;
        pose.translate(shift, 0.0F, 0.0F);
        pose.mulPose(Axis.YP.rotationDegrees(bodyYaw));
    }

    @SubscribeEvent
    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != Stage.AFTER_PARTICLES) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null
            || !serverSnapshot.betterPeekModelEnabled
            || !mc.getEntityRenderDispatcher().shouldRenderHitBoxes()) {
            return;
        }

        float partialTick = event.getPartialTick();
        PoseStack poseStack = event.getPoseStack();
        Vec3 cameraPos = event.getCamera().getPosition();
        BufferSource bufferSource = mc.renderBuffers().bufferSource();
        VertexConsumer lineBuffer = bufferSource.getBuffer(RenderType.lines());
        poseStack.pushPose();
        poseStack.translate(-cameraPos.x, -cameraPos.y, -cameraPos.z);

        for (Player player : mc.level.players()) {
            renderPeekDebugHitboxes(poseStack, lineBuffer, player, partialTick);
        }

        poseStack.popPose();
        bufferSource.endBatch(RenderType.lines());
    }

    private static void renderPeekDebugHitboxes(
        PoseStack poseStack, VertexConsumer buffer, Player player, float partialTick
    ) {
        if (player == null || !player.isAlive()) {
            return;
        }
        float renderAngle = getRenderAngleForPlayer(player, partialTick);
        float renderOffset = getRenderOffsetForPlayer(player, partialTick);
        if (!PeekHitboxGeometry.hasActiveHitboxes(renderAngle, renderOffset)) {
            return;
        }
        PeekHitboxGeometry.HitboxSet hitboxSet = PeekHitboxGeometry.build(player, renderAngle, renderOffset);
        // Green: lower body (non-headshot)
        LevelRenderer.renderLineBox(poseStack, buffer, hitboxSet.lowerBody(), 0.35F, 1.0F, 0.35F, 1.0F);
        // Cyan: torso OBB (non-headshot when preciseHeadHitboxEnabled)
        renderOrientedBox(poseStack, buffer, hitboxSet.torso(), 0.35F, 0.75F, 1.0F, 1.0F);
        // Crimson: head OBB (headshot)
        renderOrientedBox(poseStack, buffer, hitboxSet.head(), 1.0F, 0.30F, 0.30F, 1.0F);
    }

    private static void renderOrientedBox(
        PoseStack poseStack,
        VertexConsumer buffer,
        PeekHitboxGeometry.OrientedBox box,
        float red,
        float green,
        float blue,
        float alpha
    ) {
        Vec3[] corners = getCorners(box);
        for (int[] edge : OBB_EDGE_INDICES) {
            renderLineSegment(poseStack, buffer, corners[edge[0]], corners[edge[1]], red, green, blue, alpha);
        }
    }

    private static Vec3[] getCorners(PeekHitboxGeometry.OrientedBox box) {
        Vec3 right = box.axisRight().scale(box.halfRight());
        Vec3 up = box.axisUp().scale(box.halfUp());
        Vec3 forward = box.axisForward().scale(box.halfForward());
        Vec3 center = box.center();
        return new Vec3[]{
            center.subtract(right).subtract(up).subtract(forward),
            center.add(right).subtract(up).subtract(forward),
            center.add(right).add(up).subtract(forward),
            center.subtract(right).add(up).subtract(forward),
            center.subtract(right).subtract(up).add(forward),
            center.add(right).subtract(up).add(forward),
            center.add(right).add(up).add(forward),
            center.subtract(right).add(up).add(forward)
        };
    }

    private static void renderLineSegment(
        PoseStack poseStack,
        VertexConsumer buffer,
        Vec3 start,
        Vec3 end,
        float red,
        float green,
        float blue,
        float alpha
    ) {
        Vec3 normal = end.subtract(start).normalize();
        Matrix4f poseMatrix = poseStack.last().pose();
        Matrix3f normalMatrix = poseStack.last().normal();
        int redInt = Math.round(red * 255.0F);
        int greenInt = Math.round(green * 255.0F);
        int blueInt = Math.round(blue * 255.0F);
        int alphaInt = Math.round(alpha * 255.0F);
        buffer.vertex(poseMatrix, (float) start.x, (float) start.y, (float) start.z)
            .color(redInt, greenInt, blueInt, alphaInt)
            .normal(normalMatrix, (float) normal.x, (float) normal.y, (float) normal.z)
            .endVertex();
        buffer.vertex(poseMatrix, (float) end.x, (float) end.y, (float) end.z)
            .color(redInt, greenInt, blueInt, alphaInt)
            .normal(normalMatrix, (float) normal.x, (float) normal.y, (float) normal.z)
            .endVertex();
    }

    public static void updateRemotePeekState(UUID playerId, float angleDeg, float lateralOffset) {
        RemotePeekState state = angleDeg == 0.0F && lateralOffset == 0.0F
            ? REMOTE_STATES.get(playerId)
            : REMOTE_STATES.computeIfAbsent(playerId, ignored -> new RemotePeekState());
        if (state == null) {
            return;
        }
        state.targetAngleDeg = angleDeg;
        state.targetLateralOffset = lateralOffset;
        state.lastUpdateMs = System.currentTimeMillis();
    }

    public static void updateServerConfigSnapshot(ServerConfig.Snapshot snapshot) {
        serverSnapshot = snapshot == null ? ServerConfig.Snapshot.defaults() : snapshot;
        if (serverSnapshot.peekIntervalSeconds <= 0.0F) {
            INPUT_CONTROLLER.clearCooldown();
        }
        if (!serverSnapshot.keyPeekEnabled) {
            INPUT_CONTROLLER.clearDirectionalState();
        }
    }

    public static ServerConfig.Snapshot getServerSnapshot() {
        return serverSnapshot;
    }

    public static boolean isBetterPeekModelEnabled() {
        return serverSnapshot.betterPeekModelEnabled;
    }

    public static float getServerPlayerLateralOffset() {
        return serverSnapshot.playerLateralOffset;
    }

    public static float getRenderAngleForPlayer(Player player, float partialTick) {
        if (player == null) {
            return 0.0F;
        }
        Minecraft mc = Minecraft.getInstance();
        if (player == mc.player) {
            float factor = getCurrentVisualLeanFactor(partialTick);
            return factor * (float) Config.thirdPersonLeanAngle * VISUAL_POSTURE_ROLL_CHANNEL.value();
        }
        RemotePeekState state = REMOTE_STATES.get(player.getUUID());
        return state == null ? 0.0F : Mth.lerp(partialTick, state.prevAngleDeg, state.angleChannel.value());
    }

    public static float getRenderOffsetForPlayer(Player player, float partialTick) {
        if (player == null) {
            return 0.0F;
        }
        Minecraft mc = Minecraft.getInstance();
        if (player == mc.player) {
            return Mth.lerp(partialTick, prevTickOffset, TICK_OFFSET_CHANNEL.value());
        }
        RemotePeekState state = REMOTE_STATES.get(player.getUUID());
        return state == null ? 0.0F : Mth.lerp(partialTick, state.prevLateralOffset, state.offsetChannel.value());
    }

    private static float postureRollMultiplier(PeekRestrictions.PeekPosture posture) {
        return switch (posture) {
            case CROUCHING -> (float) Config.crouchRollMultiplier;
            case PRONE -> (float) Config.proneRollMultiplier;
            case STANDING -> 1.0F;
        };
    }

    private static float postureOffsetMultiplier(PeekRestrictions.PeekPosture posture) {
        return switch (posture) {
            case CROUCHING -> serverSnapshot.crouchOffsetMultiplier;
            case PRONE -> serverSnapshot.proneOffsetMultiplier;
            case STANDING -> 1.0F;
        };
    }

    private static int secondsToTicks(float seconds) {
        return seconds <= 0.0F ? 0 : Math.max(1, Mth.ceil(seconds / TICK_DURATION_SECONDS));
    }

    private static final class RemotePeekState {
        private float targetAngleDeg;
        private float targetLateralOffset;
        private float prevAngleDeg;
        private float prevLateralOffset;
        private final PeekDynamics.Channel angleChannel = new PeekDynamics.Channel();
        private final PeekDynamics.Channel offsetChannel = new PeekDynamics.Channel();
        private long lastUpdateMs;
    }
}
