package com.katuria.taczopt.calibration.client;

import com.katuria.taczopt.animation.door.DoorInteractionClientRuntime;
import com.katuria.taczopt.calibration.AttachmentCalibrationData;
import com.katuria.taczopt.calibration.CalibrationConfig;
import com.katuria.taczopt.calibration.CalibrationSlot;
import com.katuria.taczopt.calibration.CalibrationStatModel;
import com.katuria.taczopt.magcheck.client.MagCheckClientRuntime;
import com.mojang.blaze3d.vertex.PoseStack;
import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.entity.ReloadState;
import com.tacz.guns.api.item.attachment.AttachmentType;
import com.ztweaks.client.ZtRefitScreen;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterClientReloadListenersEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.level.LevelEvent;
import org.joml.Matrix4f;

/**
 * Client-side runtime helper for experimental attachment rail &amp; AR buffer-tube calibration.
 */
public final class AttachmentCalibrationClient {
    private static final float MAX_FORWARD_HAND_SHIFT_PX = 3.2F;
    private static final float MAX_REARWARD_HAND_SHIFT_PX = 2.6F;
    private static final float MAX_ARM_STRETCH_FACTOR = 1.28F;
    private static final float ARM_LENGTH_PX = 12.0F;
    private static final float WRIST_PIVOT_Y_BLOCKS = 10.0F / 16.0F;

    private static float smoothedLeftHandOffsetPx = 0.0F;
    private static long lastHandUpdateNanos = -1L;

    // Reusable render-thread matrices for exact gun-local Z shifting of the 1P left arm
    private static final Matrix4f FP_GUN_ROOT_POSE = new Matrix4f();
    private static final Matrix4f FP_GUN_ROOT_INV = new Matrix4f();
    private static final Matrix4f SCRATCH_IN_GUN = new Matrix4f();
    private static final Matrix4f SCRATCH_SHIFTED = new Matrix4f();
    private static boolean fpGunPoseValid = false;

    private AttachmentCalibrationClient() {
    }

    public static void registerClientEvents() {
        MinecraftForge.EVENT_BUS.addListener(AttachmentCalibrationClient::onLoggingOut);
        MinecraftForge.EVENT_BUS.addListener(AttachmentCalibrationClient::onLevelUnload);
    }

    public static void onRegisterReloadListeners(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener((ResourceManagerReloadListener) rm -> RailGeometryAnalyzer.clearCache());
    }

    private static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        CalibrationConfig.resetSyncedServerPolicy();
        resetLeftHandSmoothing();
    }

    private static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) {
            resetLeftHandSmoothing();
        }
    }

    public static void resetLeftHandSmoothing() {
        smoothedLeftHandOffsetPx = 0.0F;
        lastHandUpdateNanos = -1L;
        fpGunPoseValid = false;
    }

    public static void beginFirstPersonGunRender(@Nullable PoseStack poseStack) {
        if (poseStack == null) {
            fpGunPoseValid = false;
            return;
        }
        FP_GUN_ROOT_POSE.set(poseStack.last().pose());
        float det = FP_GUN_ROOT_POSE.determinant();
        if (Float.isFinite(det) && Math.abs(det) > 1.0E-7F && FP_GUN_ROOT_POSE.isFinite()) {
            FP_GUN_ROOT_INV.set(FP_GUN_ROOT_POSE).invert();
            fpGunPoseValid = FP_GUN_ROOT_INV.isFinite();
        } else {
            fpGunPoseValid = false;
        }
    }

    public static void endFirstPersonGunRender() {
        fpGunPoseValid = false;
    }

    /**
     * Returns the visual Z offset (in Bedrock model pixels, 16 px = 1 block) to apply to an
     * attachment during rendering, or {@code 0} if calibration is disabled or uncalibrated.
     */
    public static float getEffectiveOffsetPx(@Nullable ItemStack gunStack, @Nullable AttachmentType type) {
        if (!CalibrationConfig.isClientFeatureActive() || gunStack == null || gunStack.isEmpty() || type == null) {
            return 0.0F;
        }
        CalibrationSlot slot = CalibrationSlot.fromAttachmentType(type);
        if (slot == null) {
            return 0.0F;
        }
        AttachmentCalibrationData.SlotCalibration cal = AttachmentCalibrationData.readValidated(gunStack, slot);
        return cal.isNonZero() ? cal.offsetPx() : 0.0F;
    }

    /**
     * Evaluates client-side calibration stat multipliers for KTEO subsystems (HoldBreath, ArmFatigue).
     */
    public static CalibrationStatModel.StatMultipliers evaluateClientStats(@Nullable ItemStack gunStack) {
        double scale = CalibrationConfig.getEffectiveStatScale(true);
        if (scale <= 1.0E-5 || gunStack == null || gunStack.isEmpty()) {
            return CalibrationStatModel.StatMultipliers.IDENTITY;
        }
        return CalibrationStatModel.evaluate(AttachmentCalibrationData.readAllValidated(gunStack), scale);
    }

    /**
     * Softly compresses large foregrip rail offsets into a natural human-reach envelope so pushing
     * a grip far forward never over-extends or detaches the first-person arm.
     */
    public static float computeComfortableHandShiftPx(float gripOffsetPx, double strength) {
        if (!Float.isFinite(gripOffsetPx) || !Double.isFinite(strength) || strength <= 1.0E-4) {
            return 0.0F;
        }
        double s = Math.max(0.0, Math.min(1.0, strength));
        double raw = gripOffsetPx * s;
        if (raw < 0.0) {
            return (float) (-MAX_FORWARD_HAND_SHIFT_PX * Math.tanh((-raw) / MAX_FORWARD_HAND_SHIFT_PX));
        }
        return (float) (MAX_REARWARD_HAND_SHIFT_PX * Math.tanh(raw / MAX_REARWARD_HAND_SHIFT_PX));
    }

    /**
     * Computes a wrist-pivoted length compensation factor along the Minecraft forearm bone
     * (12 px) when reaching forward ({@code handShiftPx < 0}) so the rear shoulder cut-off stays
     * anchored off-screen instead of pulling forward into the camera view.
     */
    public static float computeArmLengthStretchFactor(float handShiftPx) {
        if (!Float.isFinite(handShiftPx) || handShiftPx >= -1.0E-4F) {
            return 1.0F;
        }
        float forwardPx = -handShiftPx;
        return Math.min(MAX_ARM_STRETCH_FACTOR, 1.0F + forwardPx / ARM_LENGTH_PX);
    }

    /**
     * Computes a frame-rate-independent smoothed left-hand Z follow offset (in gun model pixels) for
     * first-person rendering so the support hand naturally tracks a slid foregrip during
     * idle/aim/fire and smoothly returns to zero during reload, melee, or refit inspection.
     */
    public static float getSmoothedLeftHandOffsetPx(@Nullable ItemStack gunStack) {
        if (!CalibrationConfig.isClientFeatureActive() || !CalibrationConfig.gripLeftHandFollow) {
            smoothedLeftHandOffsetPx = 0.0F;
            return 0.0F;
        }
        float targetPx = 0.0F;
        if (gunStack != null && !gunStack.isEmpty() && shouldApplyLeftHandFollow()) {
            AttachmentCalibrationData.SlotCalibration grip =
                    AttachmentCalibrationData.readValidated(gunStack, CalibrationSlot.GRIP);
            if (grip.isNonZero()) {
                float doorReachWeight = DoorInteractionClientRuntime.getLocalActiveBlendWeight();
                float magCheckWeight = MagCheckClientRuntime.getLocalBlendWeight();
                float handOffWeight = Math.max(doorReachWeight, magCheckWeight);
                targetPx = computeComfortableHandShiftPx(
                        grip.offsetPx(),
                        CalibrationConfig.gripLeftHandFollowStrength
                ) * (1.0F - handOffWeight);
            }
        }

        long now = System.nanoTime();
        double dt;
        if (lastHandUpdateNanos < 0L) {
            dt = 1.0 / 60.0;
        } else {
            dt = Math.max(0.0, Math.min(0.1, (now - lastHandUpdateNanos) / 1_000_000_000.0));
        }
        lastHandUpdateNanos = now;

        if (!Float.isFinite(smoothedLeftHandOffsetPx)) {
            smoothedLeftHandOffsetPx = 0.0F;
        }
        float alpha = (float) (1.0 - Math.exp(-16.0 * dt));
        smoothedLeftHandOffsetPx += (targetPx - smoothedLeftHandOffsetPx) * alpha;
        if (!Float.isFinite(smoothedLeftHandOffsetPx)
                || (Math.abs(smoothedLeftHandOffsetPx) < 1.0E-3F && Math.abs(targetPx) < 1.0E-3F)) {
            smoothedLeftHandOffsetPx = 0.0F;
        }
        return smoothedLeftHandOffsetPx;
    }

    /**
     * Applies exact gun-space Z rail tracking plus wrist-pivoted shoulder-end length compensation
     * to {@code LeftHandRender}'s {@link PoseStack} right after its {@code ZP(180°)} flip.
     */
    public static void applyFirstPersonLeftHandCalibration(PoseStack poseStack, float handShiftPx) {
        if (poseStack == null || Math.abs(handShiftPx) <= 1.0E-4F) {
            return;
        }
        if (fpGunPoseValid) {
            Matrix4f cur = poseStack.last().pose();
            SCRATCH_IN_GUN.set(FP_GUN_ROOT_INV).mul(cur);
            SCRATCH_SHIFTED.set(FP_GUN_ROOT_POSE)
                    .translate(0.0F, 0.0F, handShiftPx / 16.0F)
                    .mul(SCRATCH_IN_GUN);
            cur.set(SCRATCH_SHIFTED);
        }

        float stretchY = computeArmLengthStretchFactor(handShiftPx);
        if (stretchY > 1.001F) {
            poseStack.translate(0.0F, WRIST_PIVOT_Y_BLOCKS, 0.0F);
            poseStack.scale(1.0F, stretchY, 1.0F);
            poseStack.translate(0.0F, -WRIST_PIVOT_Y_BLOCKS, 0.0F);
        }
    }

    private static boolean shouldApplyLeftHandFollow() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.screen instanceof ZtRefitScreen) {
            return false;
        }
        try {
            IGunOperator operator = IGunOperator.fromLivingEntity(player);
            if (operator != null) {
                ReloadState reloadState = operator.getSynReloadState();
                if (reloadState != null && reloadState.getStateType().isReloading()) {
                    return false;
                }
                if (operator.getSynMeleeCoolDown() > 0L || operator.getSynDrawCoolDown() > 0L) {
                    return false;
                }
                if (operator.getSynIsBolting()) {
                    return false;
                }
            }
        } catch (RuntimeException | LinkageError ignored) {
        }
        return true;
    }
}
