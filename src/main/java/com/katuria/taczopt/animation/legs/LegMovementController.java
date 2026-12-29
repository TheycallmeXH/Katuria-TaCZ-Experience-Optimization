package com.katuria.taczopt.animation.legs;

import com.katuria.taczopt.KaturiaTaczOptMod;
import com.katuria.taczopt.animation.brake.RunBrakeController;
import com.katuria.taczopt.animation.brake.RunBrakeConfig;
import com.katuria.taczopt.compat.sprint.SprintBodyTurnController;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectIterator;
import java.util.List;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix3f;

/**
 * Client-side runtime controller for 8-Way Tactical Leg Movement Animation (unified with
 * {@link RunBrakeController} so walk, sprint, crouch, and running brake blend seamlessly in one pass).
 * <p>
 * Architecture &amp; compatibility guarantees:
 * <ul>
 *   <li>Tracks per-player horizontal displacement on {@link TickEvent.ClientTickEvent} ({@code Phase.END})
 *       using primitive-keyed {@link Int2ObjectOpenHashMap} (zero boxing, works for local and remote players).</li>
 *   <li>Applies kinematics at {@code PlayerModel.setupAnim} TAIL (priority 2100) using render-time
 *       {@code Mth.rotLerp(partialTick, player.yBodyRotO, player.yBodyRot)}, keeping legs locked to the
 *       rendered torso in both {@code tacz_first_to_third} {@code BodyTurn} and {@code FirstBody} 1P passes.</li>
 *   <li>Clears player-animation-lib knee bends on ALL FOUR lower-body parts ({@code leftLeg}, {@code rightLeg},
 *       {@code leftPants}, {@code rightPants}) so TaCZ outer pants never bend out of sync with KTEO legs.</li>
 *   <li>Modifies ONLY {@code leftLeg}, {@code rightLeg}, {@code leftPants}, and {@code rightPants}.
 *       Never touches {@code body}, {@code head}, {@code leftArm}, or {@code rightArm} so
 *       {@code tacz_first_to_third} ({@code BodyFollow}/{@code ArmFit}) and {@code GD656Peek} remain intact.</li>
 *   <li>Zero per-frame heap allocations on the render hot path.</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = KaturiaTaczOptMod.MOD_ID, value = Dist.CLIENT)
public final class LegMovementController {
    private static final float DEG_TO_RAD = (float) (Math.PI / 180.0);
    private static final Matrix3f TORSO_ROTATION = new Matrix3f();

    private static final Int2ObjectOpenHashMap<LegMovementKinematics.PlayerLegState> STATES =
            new Int2ObjectOpenHashMap<>();

    // Reusable render-thread scratch objects (Minecraft render always runs on the client main thread)
    private static final LegMovementKinematics.ContextFlags SCRATCH_CONTEXT =
            new LegMovementKinematics.ContextFlags();
    private static final LegMovementKinematics.Tuning SCRATCH_TUNING =
            LegMovementKinematics.Tuning.defaults();
    private static final LegPose SCRATCH_BRAKE_LEGS = new LegPose();
    private static final LegPose SCRATCH_COMBINED_LEGS = new LegPose();

    private LegMovementController() {
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) {
            if (!STATES.isEmpty()) {
                STATES.clear();
            }
            return;
        }
        if (mc.isPaused()) {
            return;
        }
        if (!LegMovementConfig.enabled || LegMovementCompat.isLegacyTaaLoaded()) {
            if (!STATES.isEmpty()) {
                STATES.clear();
            }
            return;
        }

        List<AbstractClientPlayer> players = level.players();
        for (int i = 0, size = players.size(); i < size; i++) {
            AbstractClientPlayer player = players.get(i);
            LegMovementKinematics.PlayerLegState state = getOrCreateState(player);
            state.recordTickPosition(player.getX(), player.getZ());
            // Capture the player's real heading before inventory previews and BodyTurn.begin
            // can temporarily rotate the model towards a camera or independent head yaw.
            state.recordTickBodyYaw(player.yBodyRot);
        }

        if (!STATES.isEmpty()) {
            ObjectIterator<Int2ObjectMap.Entry<LegMovementKinematics.PlayerLegState>> it =
                    STATES.int2ObjectEntrySet().fastIterator();
            while (it.hasNext()) {
                Int2ObjectMap.Entry<LegMovementKinematics.PlayerLegState> entry = it.next();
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

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) clear();
    }

    public static void clear() {
        STATES.clear();
        SprintBodyTurnController.clear();
    }

    /**
     * Returns the latest smoothed {@link LegPose} for {@code entityId}, or {@code null} if inactive.
     * Used by {@link RunBrakeController} to pick the exact leading/trailing foot when triggering a brake.
     */
    public static LegPose getLatestSmoothedPose(int entityId) {
        LegMovementKinematics.PlayerLegState state = STATES.get(entityId);
        if (state == null || state.activeWeight() <= 1.0E-4) {
            return null;
        }
        return state.smoothedPose();
    }

    public static double getLatestPhase(int entityId) {
        LegMovementKinematics.PlayerLegState state = STATES.get(entityId);
        return state == null ? 0.0 : state.phase();
    }

    public static double getLatestRelativeAngleDeg(int entityId) {
        LegMovementKinematics.PlayerLegState state = STATES.get(entityId);
        return state == null ? 0.0 : state.relativeAngleDeg();
    }

    /**
     * Called from {@code LegMovementPlayerModelMixin} at {@code PlayerModel.setupAnim} TAIL (priority 2100).
     */
    public static void applyAfterSetupAnim(AbstractClientPlayer player, PlayerModel<?> model) {
        if (player == null || model == null) {
            return;
        }
        if (player.isSpectator() || !player.isAlive()) {
            return;
        }
        if (LegMovementCompat.isTaczFirstPersonHandPass(player)) {
            return;
        }

        Minecraft mc = Minecraft.getInstance();
        boolean isFirstPersonBodyPass = player == mc.player
                && mc.options.getCameraType().isFirstPerson()
                && mc.screen == null;

        // Smoothly soften sideways neck twist ONLY during armed TaCZ gun sprinting (never touch unarmed head/body)
        if (!isFirstPersonBodyPass && LegMovementCompat.isHoldingTaczGun(player)) {
            float sprintBodyBlend = SprintBodyTurnController.getCachedBlend(player);
            if (sprintBodyBlend > 1.0E-4F) {
                float headScale = SprintBodyTurnController.computeHeadYawScale(sprintBodyBlend);
                model.head.yRot *= headScale;
                model.hat.copyFrom(model.head);
            }
        }

        if (LegMovementCompat.isLegacyTaaLoaded()) {
            return;
        }
        if (!LegMovementConfig.enabled && !RunBrakeConfig.enabled) {
            return;
        }

        LegMovementKinematics.PlayerLegState state = null;
        float legWeight = 0.0F;
        if (LegMovementConfig.enabled && (!isFirstPersonBodyPass || LegMovementConfig.enableInFirstPersonBody)) {
            state = getOrCreateState(player);
            LegMovementConfig.syncInto(SCRATCH_TUNING);
            LegMovementCompat.captureContext(player, SCRATCH_CONTEXT);

            float partialTick = mc.getFrameTime();
            // A crawling torso can turn into the movement vector even when the player strafes.
            float renderBodyYaw = SCRATCH_CONTEXT.proneOrCrawling
                    ? Mth.rotLerp(partialTick, player.yHeadRotO, player.yHeadRot)
                    : Mth.rotLerp(partialTick, player.yBodyRotO, player.yBodyRot);
            double dtSeconds = state.computeRenderDeltaSeconds(System.nanoTime(), mc.isPaused());

            LegMovementKinematics.updateRenderFrame(
                    state,
                    SCRATCH_CONTEXT,
                    SCRATCH_TUNING,
                    renderBodyYaw,
                    state.turnBodyYaw(partialTick),
                    dtSeconds
            );
            legWeight = (float) state.activeWeight();
            if (SCRATCH_CONTEXT.proneOrCrawling) {
                if (state.proneWeight() > 0) {
                    applyPose(model, state.smoothedPose(), (float) state.proneWeight(), true);
                }
                return;
            }
        }

        // Evaluate tactical running brake override in the exact same setupAnim pass
        float brakeWeight = RunBrakeController.evaluateBrakeLegs(
                player,
                state,
                SCRATCH_BRAKE_LEGS,
                isFirstPersonBodyPass
        );

        float finalWeight = Math.max(legWeight, brakeWeight);
        if (finalWeight <= 1.0E-4F) {
            return;
        }

        // Blend 8-way leg pose with running brake pose seamlessly and keep legState synced for exit handoff
        if (legWeight <= 1.0E-4F) {
            SCRATCH_COMBINED_LEGS.copyFrom(SCRATCH_BRAKE_LEGS);
            if (state != null) {
                state.clearTurnStepState(true);
            }
        } else if (brakeWeight >= 0.999F) {
            SCRATCH_COMBINED_LEGS.copyFrom(SCRATCH_BRAKE_LEGS);
            state.adoptExternalPose(SCRATCH_BRAKE_LEGS);
        } else if (brakeWeight > 1.0E-4F) {
            SCRATCH_COMBINED_LEGS.setLerp(state.smoothedPose(), SCRATCH_BRAKE_LEGS, brakeWeight);
            state.adoptExternalPose(SCRATCH_COMBINED_LEGS);
        } else {
            SCRATCH_COMBINED_LEGS.copyFrom(state.smoothedPose());
        }

        boolean torsoCrouching = legWeight > 1.0E-4F && (model.crouching || SCRATCH_CONTEXT.crouching);
        applyPose(model, SCRATCH_COMBINED_LEGS, finalWeight, torsoCrouching);
    }

    private static void applyPose(PlayerModel<?> model, LegPose pose, float finalWeight, boolean anchorToTorso) {
        LegMovementCompat.clearAllLegBends(model);
        if (pose != SCRATCH_COMBINED_LEGS) {
            SCRATCH_COMBINED_LEGS.copyFrom(pose);
        }
        ModelPart body = model.body;
        if (anchorToTorso) {
            TORSO_ROTATION.rotationZYX(body.zRot, body.yRot, body.xRot);
        }
        SCRATCH_COMBINED_LEGS.placeAtHips(anchorToTorso, body.x, body.y, body.z, TORSO_ROTATION);

        blendLegPart(
                model.leftLeg,
                finalWeight,
                (float) SCRATCH_COMBINED_LEGS.lx,
                (float) SCRATCH_COMBINED_LEGS.ly,
                (float) SCRATCH_COMBINED_LEGS.lz,
                (float) SCRATCH_COMBINED_LEGS.lRotX * DEG_TO_RAD,
                (float) SCRATCH_COMBINED_LEGS.lRotY * DEG_TO_RAD,
                (float) SCRATCH_COMBINED_LEGS.lRotZ * DEG_TO_RAD
        );

        blendLegPart(
                model.rightLeg,
                finalWeight,
                (float) SCRATCH_COMBINED_LEGS.rx,
                (float) SCRATCH_COMBINED_LEGS.ry,
                (float) SCRATCH_COMBINED_LEGS.rz,
                (float) SCRATCH_COMBINED_LEGS.rRotX * DEG_TO_RAD,
                (float) SCRATCH_COMBINED_LEGS.rRotY * DEG_TO_RAD,
                (float) SCRATCH_COMBINED_LEGS.rRotZ * DEG_TO_RAD
        );

        // Keep outer pants layers synchronized with animated legs (required by FirstBody & SkinLayers3D)
        model.leftPants.copyFrom(model.leftLeg);
        model.rightPants.copyFrom(model.rightLeg);
    }

    private static void blendLegPart(
            ModelPart part,
            float weight,
            float targetX,
            float targetY,
            float targetZ,
            float targetXRot,
            float targetYRot,
            float targetZRot
    ) {
        if (weight >= 0.999F) {
            part.x = targetX;
            part.y = targetY;
            part.z = targetZ;
            part.xRot = targetXRot;
            part.yRot = targetYRot;
            part.zRot = targetZRot;
        } else {
            part.x = Mth.lerp(weight, part.x, targetX);
            part.y = Mth.lerp(weight, part.y, targetY);
            part.z = Mth.lerp(weight, part.z, targetZ);
            part.xRot = Mth.lerp(weight, part.xRot, targetXRot);
            part.yRot = Mth.lerp(weight, part.yRot, targetYRot);
            part.zRot = Mth.lerp(weight, part.zRot, targetZRot);
        }
    }

    private static LegMovementKinematics.PlayerLegState getOrCreateState(AbstractClientPlayer player) {
        int entityId = player.getId();
        UUID uuid = player.getUUID();
        long most = uuid.getMostSignificantBits();
        long least = uuid.getLeastSignificantBits();

        LegMovementKinematics.PlayerLegState state = STATES.get(entityId);
        if (state == null || !state.matchesUuid(most, least)) {
            state = new LegMovementKinematics.PlayerLegState(most, least, entityId, player.getX(), player.getZ());
            STATES.put(entityId, state);
        }
        return state;
    }
}
