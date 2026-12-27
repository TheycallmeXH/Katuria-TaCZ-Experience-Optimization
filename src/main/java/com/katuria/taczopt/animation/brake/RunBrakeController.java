package com.katuria.taczopt.animation.brake;

import com.katuria.taczopt.KaturiaTaczOptMod;
import com.katuria.taczopt.animation.legs.LegMotion;
import com.katuria.taczopt.animation.legs.LegMovementCompat;
import com.katuria.taczopt.animation.legs.LegMovementController;
import com.katuria.taczopt.animation.legs.LegMovementKinematics;
import com.katuria.taczopt.animation.legs.LegPose;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectIterator;
import java.util.List;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Pose;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderPlayerEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.mods.gd656peek.client.PeekHandler;
import org.mods.gd656peek.compat.other.ExternalModCompat;
import org.mods.gd656peek.compat.parcool.ParCoolCompat;
import org.mods.gd656peek.compat.tacz.TaczCompat;

/**
 * Client-side runtime controller for Tactical Running Brake (跑步急停) &amp; subtle sprint root lean.
 * <p>
 * Architecture &amp; compatibility guarantees:
 * <ul>
 *   <li>Lower-body brake legs integrate directly inside {@link LegMovementController#applyAfterSetupAnim}
 *       (PlayerModel.setupAnim TAIL, prio 2100) so sprint, brake, and 8-way walking share one seamless
 *       pipeline with zero fighting and zero leg/pants knee-bend leaks.</li>
 *   <li>Subtle 3rd-person root lean/deceleration pitch is applied in {@link RenderPlayerEvent.Pre}
 *       and popped in {@link RenderPlayerEvent.Post} (never mutating {@code model.body}), so
 *       {@code tacz_first_to_third} tilts body, arms, and firearm together as one rigid rig with
 *       zero gun flying.</li>
 *   <li>Automatically yields root lean when ParCool 4.x cancels {@code setupRotations}
 *       ({@link ParCoolCompat#isCancellingSetupRotations}) or when peeking, and aborts brake cleanly
 *       on ParCool Slide/Roll/Dodge/Vault/Dive/Crawl/Jump/Crouch/ADS.</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = KaturiaTaczOptMod.MOD_ID, value = Dist.CLIENT)
public final class RunBrakeController {
    private static final double MAX_ROOT_TRANS_PX = 3.0;
    private static final double MAX_ROOT_PITCH_DEG = 14.0;
    private static final double MAX_ROOT_YAW_DEG = 6.0;
    private static final double MAX_ROOT_ROLL_DEG = 10.0;

    private static final Int2ObjectOpenHashMap<RunBrakeKinematics.PlayerBrakeState> STATES =
            new Int2ObjectOpenHashMap<>();
    private static final Int2IntOpenHashMap PUSHED_ROOT_DEPTH = new Int2IntOpenHashMap();

    private static final RunBrakeKinematics.ContextFlags SCRATCH_CONTEXT = new RunBrakeKinematics.ContextFlags();
    private static final RunBrakeKinematics.Tuning SCRATCH_TUNING = RunBrakeKinematics.Tuning.defaults();

    private RunBrakeController() {
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        PUSHED_ROOT_DEPTH.clear();
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) {
            clear();
            return;
        }
        if (mc.isPaused()) {
            return;
        }
        if (!RunBrakeConfig.enabled || LegMovementCompat.isLegacyTaaLoaded()) {
            if (!STATES.isEmpty()) {
                STATES.clear();
            }
            return;
        }

        RunBrakeConfig.syncInto(SCRATCH_TUNING);
        List<AbstractClientPlayer> players = level.players();
        for (int i = 0, size = players.size(); i < size; i++) {
            AbstractClientPlayer player = players.get(i);
            RunBrakeKinematics.PlayerBrakeState state = getOrCreateState(player);
            state.recordTickKinematics(player.getX(), player.getZ(), player.getYRot());
            captureContext(player, SCRATCH_CONTEXT);
            LegPose latestLegs = LegMovementController.getLatestSmoothedPose(player.getId());

            RunBrakeKinematics.NetworkEvent netEvent = RunBrakeKinematics.updateTick(
                    state,
                    SCRATCH_CONTEXT,
                    SCRATCH_TUNING,
                    latestLegs
            );
            if (netEvent != RunBrakeKinematics.NetworkEvent.NONE && mc.getConnection() != null) {
                int mode = switch (netEvent) {
                    case START_LEFT -> RunBrakeKinematics.MODE_START_LEFT;
                    case START_RIGHT -> RunBrakeKinematics.MODE_START_RIGHT;
                    case CANCEL -> RunBrakeKinematics.MODE_CANCEL;
                    default -> -1;
                };
                if (mode >= 0) {
                    RunBrakeNetwork.sendBrakeRequestToServer(mode);
                }
            }
        }

        if (!STATES.isEmpty()) {
            ObjectIterator<Int2ObjectMap.Entry<RunBrakeKinematics.PlayerBrakeState>> it =
                    STATES.int2ObjectEntrySet().fastIterator();
            while (it.hasNext()) {
                Int2ObjectMap.Entry<RunBrakeKinematics.PlayerBrakeState> entry = it.next();
                if (level.getEntity(entry.getIntKey()) == null) {
                    it.remove();
                }
            }
        }
    }

    @SubscribeEvent
    public static void onClientLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        clear();
    }

    public static void clear() {
        STATES.clear();
        PUSHED_ROOT_DEPTH.clear();
    }

    /**
     * Invoked via reflection by {@link RunBrakeNetwork} on the client main thread when another
     * nearby player starts or cancels a running brake.
     */
    public static void onRemoteBrakeSync(int entityId, int mode) {
        if (!RunBrakeConfig.enabled || LegMovementCompat.isLegacyTaaLoaded()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || (mc.player != null && mc.player.getId() == entityId)) {
            return;
        }
        Entity entity = level.getEntity(entityId);
        if (!(entity instanceof AbstractClientPlayer remotePlayer)) {
            return;
        }
        RunBrakeKinematics.PlayerBrakeState state = getOrCreateState(remotePlayer);
        RunBrakeConfig.syncInto(SCRATCH_TUNING);
        captureContext(remotePlayer, SCRATCH_CONTEXT);
        LegPose latestLegs = LegMovementController.getLatestSmoothedPose(entityId);
        RunBrakeKinematics.applyRemoteBrakeSync(state, mode, SCRATCH_CONTEXT, SCRATCH_TUNING, latestLegs);
    }

    /**
     * Called from {@link LegMovementController#applyAfterSetupAnim} so running brake and 8-way leg
     * movement blend cleanly in one single {@code PlayerModel.setupAnim} TAIL pass.
     *
     * @return the effective leg override weight {@code [0, 1]} (0 if no brake is active)
     */
    public static float evaluateBrakeLegs(
            AbstractClientPlayer player,
            LegMovementKinematics.PlayerLegState legState,
            LegPose outBrakeLegs,
            boolean isFirstPersonBodyPass
    ) {
        if (player == null || !RunBrakeConfig.enabled || LegMovementCompat.isLegacyTaaLoaded()) {
            return 0.0F;
        }
        if (isFirstPersonBodyPass && !RunBrakeConfig.enableInFirstPersonBody) {
            return 0.0F;
        }
        RunBrakeKinematics.PlayerBrakeState state = STATES.get(player.getId());
        if (state == null) {
            return 0.0F;
        }
        Minecraft mc = Minecraft.getInstance();
        RunBrakeConfig.syncInto(SCRATCH_TUNING);
        captureContext(player, SCRATCH_CONTEXT);
        double dt = state.computeRenderDeltaSeconds(System.nanoTime(), mc.isPaused());
        double sprintPhase = legState != null ? legState.phase() : 0.0;
        double relAngle = legState != null ? legState.relativeAngleDeg() : 0.0;

        RunBrakeKinematics.updateRenderFrame(state, SCRATCH_CONTEXT, SCRATCH_TUNING, sprintPhase, relAngle, dt);
        float weight = (float) state.legOverrideWeight();
        if (weight <= 1.0E-4F) {
            return 0.0F;
        }
        outBrakeLegs.copyFrom(state.currentPose().legs);
        return weight;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onRenderPlayerPre(RenderPlayerEvent.Pre event) {
        if (!RunBrakeConfig.enabled || !RunBrakeConfig.enableRootLean || LegMovementCompat.isLegacyTaaLoaded()) {
            return;
        }
        if (!(event.getEntity() instanceof AbstractClientPlayer player) || player.isSpectator() || !player.isAlive()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (player == mc.player
                && mc.options.getCameraType().isFirstPerson()
                && !ExternalModCompat.isShoulderSurfingThirdPerson()) {
            return;
        }
        if (LegMovementCompat.isFirstPersonModelBodyPass(player)) {
            return;
        }
        // Never stack a second root lean on top of ParCool's setupRotations BODY quaternion
        if (ParCoolCompat.isCancellingSetupRotations(player) || ParCoolCompat.isPlayingBlockingAnimation(player)) {
            return;
        }

        RunBrakeKinematics.PlayerBrakeState state = STATES.get(player.getId());
        if (state == null) {
            return;
        }
        // Keep root pose up-to-date on the very first frame before setupAnim executes, using real leg phase & heading
        RunBrakeConfig.syncInto(SCRATCH_TUNING);
        captureContext(player, SCRATCH_CONTEXT);
        double dt = state.computeRenderDeltaSeconds(System.nanoTime(), mc.isPaused());
        double sprintPhase = LegMovementController.getLatestPhase(player.getId());
        double relAngle = LegMovementController.getLatestRelativeAngleDeg(player.getId());
        RunBrakeKinematics.updateRenderFrame(state, SCRATCH_CONTEXT, SCRATCH_TUNING, sprintPhase, relAngle, dt);

        double rootWeight = state.rootWeight();
        RunBrakePose pose = state.currentPose();
        if (rootWeight <= 1.0E-3 || pose.isRootApproximatelyZero(1.0E-3)) {
            return;
        }

        // Smoothly attenuate root lean if player begins leaning/peeking so Peek and RunBrake never fight
        float peekAngle = Math.abs(PeekHandler.getRenderAngleForPlayer(player, event.getPartialTick()));
        double peekAtten = peekAngle >= 6.0F ? 0.0 : Math.max(0.0, 1.0 - (peekAngle / 6.0));
        double scale = rootWeight * peekAtten;
        if (scale <= 1.0E-3) {
            return;
        }

        PoseStack poseStack = event.getPoseStack();
        poseStack.pushPose();
        PUSHED_ROOT_DEPTH.addTo(player.getId(), 1);

        float partial = event.getPartialTick();
        float bodyYaw = player.yBodyRotO + (float) LegMotion.wrapDegrees(player.yBodyRot - player.yBodyRotO) * partial;
        float alignYaw = 180.0F - bodyYaw;

        poseStack.mulPose(Axis.YP.rotationDegrees(alignYaw));
        poseStack.translate(
                Mth.clamp(pose.rootX * scale, -MAX_ROOT_TRANS_PX, MAX_ROOT_TRANS_PX) / 16.0,
                Mth.clamp(pose.rootY * scale, -MAX_ROOT_TRANS_PX, MAX_ROOT_TRANS_PX) / 16.0,
                Mth.clamp(pose.rootZ * scale, -MAX_ROOT_TRANS_PX, MAX_ROOT_TRANS_PX) / 16.0
        );
        poseStack.mulPose(Axis.XP.rotationDegrees((float) Mth.clamp(pose.rootRotX * scale, -MAX_ROOT_PITCH_DEG, MAX_ROOT_PITCH_DEG)));
        poseStack.mulPose(Axis.YP.rotationDegrees((float) Mth.clamp(pose.rootRotY * scale, -MAX_ROOT_YAW_DEG, MAX_ROOT_YAW_DEG)));
        poseStack.mulPose(Axis.ZP.rotationDegrees((float) Mth.clamp(pose.rootRotZ * scale, -MAX_ROOT_ROLL_DEG, MAX_ROOT_ROLL_DEG)));
        poseStack.mulPose(Axis.YP.rotationDegrees(-alignYaw));
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onRenderPlayerPost(RenderPlayerEvent.Post event) {
        if (!(event.getEntity() instanceof AbstractClientPlayer player)) {
            return;
        }
        int id = player.getId();
        int depth = PUSHED_ROOT_DEPTH.get(id);
        if (depth <= 0) {
            return;
        }
        event.getPoseStack().popPose();
        if (depth == 1) {
            PUSHED_ROOT_DEPTH.remove(id);
        } else {
            PUSHED_ROOT_DEPTH.put(id, depth - 1);
        }
    }

    private static void captureContext(AbstractClientPlayer player, RunBrakeKinematics.ContextFlags out) {
        out.resetDefaults();
        if (player == null) {
            out.alive = false;
            return;
        }
        out.alive = player.isAlive();
        out.spectator = player.isSpectator();
        out.riding = player.isPassenger() || player.getVehicle() != null;
        out.swimming = player.isSwimming() || (player.isInWater() && player.getPose() == Pose.SWIMMING);
        out.sleeping = player.isSleeping() || player.getPose() == Pose.SLEEPING;
        out.fallFlyingOrGliding = player.isFallFlying()
                || player.getPose() == Pose.FALL_FLYING
                || ExternalModCompat.isGlidingWithGlider(player);
        out.onClimbable = player.onClimbable();
        out.onGround = player.onGround();
        out.crouching = player.isCrouching() || player.getPose() == Pose.CROUCHING;

        ParCoolCompat.Snapshot parcool = ParCoolCompat.inspect(player);
        out.sprinting = player.isSprinting() || parcool.fastRunning;
        out.parcoolBlocking = parcool.blockingAction || ParCoolCompat.hasBlockingParkourAnimation(player);
        out.parcoolCancellingSetupRotations = ParCoolCompat.isCancellingSetupRotations(player);
        out.proneOrCrawling = player.isVisuallyCrawling()
                || player.getPose() == Pose.SWIMMING
                || TaczCompat.isCrawling(player)
                || parcool.crawling;
        out.taczTweaksSliding = TaczCompat.isTaczTweaksSliding(player);
        out.holdingGun = LegMovementCompat.isHoldingTaczGun(player);

        if (player instanceof LocalPlayer local) {
            out.localPlayer = true;
            out.hasMovementIntent = local.input != null
                    && (Math.abs(local.input.forwardImpulse) > 0.05F || Math.abs(local.input.leftImpulse) > 0.05F);
            out.aiming = TaczCompat.isClientAiming(local) || TaczCompat.getClientAimingProgress(local, 1.0F) > 0.25F;
        } else {
            out.localPlayer = false;
            out.hasMovementIntent = false;
            out.aiming = false;
        }
    }

    private static RunBrakeKinematics.PlayerBrakeState getOrCreateState(AbstractClientPlayer player) {
        int entityId = player.getId();
        UUID uuid = player.getUUID();
        long most = uuid.getMostSignificantBits();
        long least = uuid.getLeastSignificantBits();

        RunBrakeKinematics.PlayerBrakeState state = STATES.get(entityId);
        if (state == null || !state.matchesUuid(most, least)) {
            state = new RunBrakeKinematics.PlayerBrakeState(most, least, player.getX(), player.getZ(), player.getYRot());
            STATES.put(entityId, state);
        }
        return state;
    }
}
