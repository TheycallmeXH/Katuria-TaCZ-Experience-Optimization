package com.katuria.taczopt.mixin.recoil;

import com.katuria.taczopt.recoil.RecoilCurveRuntime;
import com.katuria.taczopt.recoil.SubFrameRecoilEvaluator;
import com.tacz.guns.api.event.common.GunFireEvent;
import com.tacz.guns.client.event.CameraSetupEvent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraftforge.client.event.ViewportEvent;
import org.apache.commons.math3.analysis.polynomials.PolynomialSplineFunction;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Integrates &amp; optimizes {@code TaCZ FPS Recoil Curves} into TaCZ's {@link CameraSetupEvent}.
 * <ul>
 *   <li>Runs at priority 800 on {@code initialCameraRecoil} AFTER {@code PUTSTATIC yRotO},
 *       composing cleanly on top of TaCZ attachments, KTEO corner-brace stabilization
 *       ({@code @ModifyArg}), and TaCZ Additions ({@code @ModifyVariable}).</li>
 *   <li>Provides sub-millisecond high-refresh-rate spline evaluation in {@code applyCameraRecoil}
 *       at the {@code GunTime.nowMillis()} call site so TaCZ Additions' {@code NoRecoilRecoveryMixin}
 *       ({@code @Inject(HEAD, priority=1500)}) takes precedence whenever recoil recovery is disabled.</li>
 * </ul>
 */
@Mixin(value = CameraSetupEvent.class, remap = false, priority = 800)
public abstract class CameraRecoilCurveMixin {
    @Shadow
    private static PolynomialSplineFunction pitchSplineFunction;

    @Shadow
    private static PolynomialSplineFunction yawSplineFunction;

    @Shadow
    private static long shootTimeStamp;

    @Shadow
    private static double xRotO;

    @Shadow
    private static double yRotO;

    @Inject(
            method = "initialCameraRecoil(Lcom/tacz/guns/api/event/common/GunFireEvent;)V",
            at = @At(
                    value = "FIELD",
                    target = "Lcom/tacz/guns/client/event/CameraSetupEvent;yRotO:D",
                    opcode = Opcodes.PUTSTATIC,
                    shift = At.Shift.AFTER
            ),
            remap = false,
            require = 0,
            allow = 1
    )
    private static void kteo$shapeCameraRecoilSplines(GunFireEvent event, CallbackInfo ci) {
        RecoilCurveRuntime.ShapedPair shaped = RecoilCurveRuntime.onInitialCameraRecoil(
                event,
                shootTimeStamp,
                pitchSplineFunction,
                yawSplineFunction
        );
        if (shaped != null) {
            pitchSplineFunction = shaped.pitch();
            yawSplineFunction = shaped.yaw();
        }
    }

    @Inject(
            method = "applyCameraRecoil(Lnet/minecraftforge/client/event/ViewportEvent$ComputeCameraAngles;)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/tacz/guns/util/time/GunTime;nowMillis()J",
                    ordinal = 0
            ),
            cancellable = true,
            remap = false,
            require = 0
    )
    private static void kteo$applySubFrameRecoil(ViewportEvent.ComputeCameraAngles event, CallbackInfo ci) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) {
            return;
        }
        SubFrameRecoilEvaluator.FrameDelta handled = RecoilCurveRuntime.applySubFrameRecoilIfHandled(
                player,
                shootTimeStamp,
                pitchSplineFunction,
                yawSplineFunction
        );
        if (handled != null) {
            xRotO = handled.pitchValue();
            yRotO = handled.yawValue();
            ci.cancel();
        }
    }

    @Inject(
            method = "resetTimestamp()V",
            at = @At("TAIL"),
            remap = false,
            require = 0
    )
    private static void kteo$onResetTimestamp(CallbackInfo ci) {
        RecoilCurveRuntime.resetSubFrameOnly();
    }
}
