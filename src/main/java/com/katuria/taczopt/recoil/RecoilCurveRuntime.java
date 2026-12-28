package com.katuria.taczopt.recoil;

import com.github.exopandora.shouldersurfing.api.client.IShoulderSurfingCamera;
import com.github.exopandora.shouldersurfing.api.client.ShoulderSurfing;
import com.mojang.logging.LogUtils;
import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.client.gameplay.IClientPlayerGunOperator;
import com.tacz.guns.api.event.common.GunFireEvent;
import com.tacz.guns.api.event.common.GunShootEvent;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.client.resource.index.ClientGunIndex;
import com.tacz.guns.compat.shouldersurfing.ShoulderSurfingCompat;
import com.tacz.guns.util.time.GunTime;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.fml.ModList;
import org.apache.commons.math3.analysis.polynomials.PolynomialSplineFunction;
import org.slf4j.Logger;

import java.util.concurrent.atomic.AtomicLong;

/**
 * Client-only runtime coordinator for KTEO FPS Recoil Curves.
 * <p>
 * Manages trigger-group tracking ({@link GunShootEvent}), sustained-fire sequence state,
 * sub-millisecond spline evaluation, and automatic yielding when standalone {@code fpscurve}
 * is installed.
 */
public final class RecoilCurveRuntime {
    private static final Logger LOGGER = LogUtils.getLogger();
    public static final String STANDALONE_FPSCURVE_MOD_ID = "fpscurve";

    private static final AtomicLong TRIGGER_COUNTER = new AtomicLong();
    private static final RecoilShotSequence SHOT_SEQUENCE = new RecoilShotSequence();
    private static final SubFrameRecoilEvaluator SUB_FRAME_EVALUATOR = new SubFrameRecoilEvaluator();

    private static volatile boolean standaloneChecked = false;
    private static volatile boolean standalonePresent = false;
    private static volatile boolean errorReported = false;

    private record TrackedSplines(
            PolynomialSplineFunction pitchPsf,
            PolynomialSplineFunction yawPsf,
            RecoilSpline pitchSpline,
            RecoilSpline yawSpline
    ) {
    }

    // Cached active shaped splines paired with TaCZ's static PolynomialSplineFunction references
    private static volatile TrackedSplines trackedSplines;

    private RecoilCurveRuntime() {
    }

    public static void registerClientEvents() {
        ArmFatigueRuntime.register();
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, RecoilCurveRuntime::onGunShoot);
        MinecraftForge.EVENT_BUS.addListener(RecoilCurveRuntime::onClientLogout);
        MinecraftForge.EVENT_BUS.addListener(RecoilCurveRuntime::onClientClone);
    }

    public static boolean isStandaloneFpsCurveLoaded() {
        if (!standaloneChecked) {
            boolean present = false;
            try {
                present = ModList.get().isLoaded(STANDALONE_FPSCURVE_MOD_ID);
            } catch (Throwable ignored) {
            }
            standalonePresent = present;
            standaloneChecked = true;
            if (present) {
                LOGGER.info("[KTEO] Detected standalone '{}' mod; KTEO Recoil Curves will yield cleanly.", STANDALONE_FPSCURVE_MOD_ID);
            }
        }
        return standalonePresent;
    }

    public static void onLocalShot(Minecraft mc, LocalPlayer player) {
        ArmFatigueRuntime.onFire(mc, player);
    }

    private static void onGunShoot(GunShootEvent event) {
        if (!event.getLogicalSide().isClient()) {
            return;
        }
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null && event.getShooter() == player) {
            TRIGGER_COUNTER.incrementAndGet();
        }
    }

    private static void onClientLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        resetAll();
    }

    private static void onClientClone(ClientPlayerNetworkEvent.Clone event) {
        resetAll();
    }

    public static void resetAll() {
        ArmFatigueRuntime.reset();
        SHOT_SEQUENCE.reset();
        resetSubFrameOnly();
    }

    public static void resetSubFrameOnly() {
        SUB_FRAME_EVALUATOR.reset();
        trackedSplines = null;
    }

    public record ShapedPair(PolynomialSplineFunction pitch, PolynomialSplineFunction yaw) {
    }

    /**
     * Shapes TaCZ's freshly created recoil splines right after {@code CameraSetupEvent.initialCameraRecoil}.
     * Also arms {@link SubFrameRecoilEvaluator} with sub-millisecond timing when enabled.
     */
    public static ShapedPair onInitialCameraRecoil(
            GunFireEvent event,
            long shootTimeStampMs,
            PolynomialSplineFunction originalPitch,
            PolynomialSplineFunction originalYaw
    ) {
        if (isStandaloneFpsCurveLoaded() || !event.getLogicalSide().isClient()) {
            return null;
        }
        RecoilCurveTuning tuning = RecoilCurveConfig.snapshot();
        if (!tuning.enabled) {
            resetSubFrameOnly();
            return null;
        }

        try {
            Minecraft mc = Minecraft.getInstance();
            LocalPlayer player = mc.player;
            if (player == null || player != event.getShooter()) {
                return null;
            }

            ItemStack stack = player.getMainHandItem();
            if (!(stack.getItem() instanceof IGun iGun)) {
                return null;
            }

            ResourceLocation gunId = iGun.getGunId(stack);
            ClientGunIndex gunIndex = TimelessAPI.getClientGunIndex(gunId).orElse(null);
            if (gunIndex == null) {
                SHOT_SEQUENCE.reset();
                armSubFrame(originalPitch, originalYaw, null, null, tuning);
                return null;
            }

            RecoilWeaponKind kind = RecoilWeaponKind.classify(gunIndex.getType(), gunId.getPath());
            RecoilFireMode mode = TaCZSplineAdapter.fromTaCZFireMode(iGun.getFireMode(stack), gunIndex.getGunData());
            if (kind == null || mode == null) {
                SHOT_SEQUENCE.reset();
                armSubFrame(originalPitch, originalYaw, null, null, tuning);
                return null;
            }

            float aimProgress = 0.0f;
            try {
                aimProgress = IClientPlayerGunOperator.fromLocalPlayer(player)
                        .getClientAimingProgress(mc.getFrameTime());
            } catch (Throwable ignored) {
            }

            double pitchGain = tuning.effectivePitchGain(kind, mode.type(), aimProgress);
            double yawGain = tuning.effectiveYawGain(kind, mode.type(), aimProgress);
            if ((pitchGain <= 0.0 && yawGain <= 0.0) || tuning.blend <= 0.0) {
                SHOT_SEQUENCE.reset();
                armSubFrame(originalPitch, originalYaw, null, null, tuning);
                return null;
            }

            String gunKey = player.getUUID() + "/" + player.getInventory().selected + "/" + gunId;
            RecoilShotSequence.Shot shot = SHOT_SEQUENCE.next(
                    gunKey,
                    shootTimeStampMs,
                    kind,
                    mode,
                    TRIGGER_COUNTER.get(),
                    tuning.effectiveRhythmResetScale()
            );

            double onsetMul = tuning.effectiveOnsetMultiplier();
            double recoverySmooth = tuning.effectiveRecoverySmoothness();

            RecoilSpline pitchBase = TaCZSplineAdapter.fromCommons(originalPitch);
            RecoilSpline yawBase = TaCZSplineAdapter.fromCommons(originalYaw);

            RecoilSpline shapedPitch = (pitchBase != null && pitchGain > 0.0)
                    ? RecoilCurveShaper.shape(pitchBase, shot, false, tuning.blend, pitchGain, onsetMul, recoverySmooth)
                    : pitchBase;
            RecoilSpline shapedYaw = (yawBase != null && yawGain > 0.0)
                    ? RecoilCurveShaper.shape(yawBase, shot, true, tuning.blend, yawGain, onsetMul, recoverySmooth)
                    : yawBase;

            PolynomialSplineFunction outPitch = (shapedPitch != null && shapedPitch != pitchBase)
                    ? TaCZSplineAdapter.toCommons(shapedPitch)
                    : originalPitch;
            PolynomialSplineFunction outYaw = (shapedYaw != null && shapedYaw != yawBase)
                    ? TaCZSplineAdapter.toCommons(shapedYaw)
                    : originalYaw;

            armSubFrame(outPitch, outYaw, shapedPitch, shapedYaw, tuning);
            return new ShapedPair(outPitch, outYaw);
        } catch (RuntimeException | LinkageError ex) {
            if (!errorReported) {
                errorReported = true;
                LOGGER.warn("[KTEO] Recoil curve shaping encountered an error; retaining original TaCZ camera splines", ex);
            }
            resetSubFrameOnly();
            return null;
        }
    }

    private static void armSubFrame(
            PolynomialSplineFunction pitchPsf,
            PolynomialSplineFunction yawPsf,
            RecoilSpline pitchSpline,
            RecoilSpline yawSpline,
            RecoilCurveTuning tuning
    ) {
        if (!tuning.highPrecisionSubFrameEval) {
            resetSubFrameOnly();
            return;
        }
        RecoilSpline resolvedPitch = pitchSpline != null ? pitchSpline : TaCZSplineAdapter.fromCommons(pitchPsf);
        RecoilSpline resolvedYaw = yawSpline != null ? yawSpline : TaCZSplineAdapter.fromCommons(yawPsf);
        trackedSplines = new TrackedSplines(pitchPsf, yawPsf, resolvedPitch, resolvedYaw);
        SUB_FRAME_EVALUATOR.beginShot(nowNanosSafe(), resolvedPitch != null, resolvedYaw != null);
    }

    /**
     * Evaluates and applies one frame of high-precision sub-millisecond camera recoil.
     *
     * @return non-null {@link SubFrameRecoilEvaluator.FrameDelta} if KTEO handled this frame and
     *         TaCZ's integer-ms evaluation should be skipped; {@code null} to fall back to vanilla TaCZ.
     */
    public static SubFrameRecoilEvaluator.FrameDelta applySubFrameRecoilIfHandled(
            LocalPlayer player,
            long shootTimeStampMs,
            PolynomialSplineFunction currentPitchPsf,
            PolynomialSplineFunction currentYawPsf
    ) {
        if (isStandaloneFpsCurveLoaded()) {
            return null;
        }
        RecoilCurveTuning tuning = RecoilCurveConfig.snapshot();
        if (!tuning.enabled || !tuning.highPrecisionSubFrameEval) {
            return null;
        }
        if (shootTimeStampMs < 0L) {
            return null;
        }
        if (currentPitchPsf == null && currentYawPsf == null) {
            return null;
        }

        // If another mod swapped spline instances externally after initialCameraRecoil, fall back cleanly
        TrackedSplines tracked = trackedSplines;
        if (tracked == null || currentPitchPsf != tracked.pitchPsf() || currentYawPsf != tracked.yawPsf()) {
            return null;
        }
        if (!SUB_FRAME_EVALUATOR.isActive()) {
            return SubFrameRecoilEvaluator.FrameDelta.ZERO;
        }

        SubFrameRecoilEvaluator.FrameDelta delta = SUB_FRAME_EVALUATOR.step(
                nowNanosSafe(),
                tracked.pitchSpline(),
                tracked.yawSpline()
        );
        if (delta.pitchDelta() != 0.0 || delta.yawDelta() != 0.0) {
            applyCameraRotationDelta(player, (float) delta.pitchDelta(), (float) delta.yawDelta());
        }
        return delta;
    }

    private static void applyCameraRotationDelta(LocalPlayer player, float pitchDelta, float yawDelta) {
        if (ShoulderSurfingCompat.isInstalled() && ShoulderSurfingCameraBridge.tryApply(pitchDelta, yawDelta)) {
            return;
        }
        if (pitchDelta != 0.0f) {
            player.setXRot(player.getXRot() - pitchDelta);
        }
        if (yawDelta != 0.0f) {
            player.setYRot(player.getYRot() - yawDelta);
        }
    }

    private static long nowNanosSafe() {
        try {
            return GunTime.nowNanos();
        } catch (LinkageError ignored) {
            return System.nanoTime();
        }
    }

    /**
     * Isolated helper so ShoulderSurfing API classes are only loaded when ShoulderSurfing is installed.
     */
    private static final class ShoulderSurfingCameraBridge {
        private ShoulderSurfingCameraBridge() {
        }

        static boolean tryApply(float pitchDelta, float yawDelta) {
            if (!ShoulderSurfing.getInstance().isShoulderSurfing()) {
                return false;
            }
            IShoulderSurfingCamera camera = ShoulderSurfing.getInstance().getCamera();
            if (pitchDelta != 0.0f) {
                camera.setXRot(camera.getXRot() - pitchDelta);
            }
            if (yawDelta != 0.0f) {
                camera.setYRot(camera.getYRot() - yawDelta);
            }
            return true;
        }
    }
}
