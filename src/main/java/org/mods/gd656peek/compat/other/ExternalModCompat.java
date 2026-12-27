package org.mods.gd656peek.compat.other;

import java.lang.reflect.Method;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.fml.ModList;
import org.mods.gd656peek.Config;

/**
 * Zero-hard-dependency compatibility bridge for ShoulderSurfing Reloaded and VentureCraft Gliders.
 * ShoulderSurfing offset_x convention: negative = Right Shoulder (default -0.75), positive = Left Shoulder (+0.75).
 */
public final class ExternalModCompat {
    private static boolean shoulderInit;
    private static Method shoulderGetInstanceMethod;
    private static Method shoulderIsSurfingMethod;
    private static Method shoulderIsTempFirstPersonMethod;
    private static Method shoulderSwapMethod;
    private static Method shoulderGetClientConfigMethod;
    private static Method shoulderGetCameraConfigMethod;
    private static Method shoulderGetOffsetXMethod;

    private static boolean glidersInit;
    private static Method glidersIsGlidingMethod;

    private ExternalModCompat() {
    }

    public static boolean isShoulderSurfingThirdPerson() {
        ensureShoulderSurfing();
        if (shoulderGetInstanceMethod == null || shoulderIsSurfingMethod == null) {
            return false;
        }
        try {
            Object instance = shoulderGetInstanceMethod.invoke(null);
            if (instance == null) {
                return false;
            }
            boolean surfing = Boolean.TRUE.equals(shoulderIsSurfingMethod.invoke(instance));
            if (!surfing) {
                return false;
            }
            if (shoulderIsTempFirstPersonMethod != null
                && Boolean.TRUE.equals(shoulderIsTempFirstPersonMethod.invoke(instance))) {
                return false;
            }
            return true;
        } catch (ReflectiveOperationException ignored) {
            return false;
        }
    }

    public static double getShoulderSurfingOffsetX() {
        ensureShoulderSurfing();
        if (shoulderGetInstanceMethod == null
            || shoulderGetClientConfigMethod == null
            || shoulderGetCameraConfigMethod == null
            || shoulderGetOffsetXMethod == null) {
            return 0.0;
        }
        try {
            Object instance = shoulderGetInstanceMethod.invoke(null);
            if (instance == null) {
                return 0.0;
            }
            Object clientCfg = shoulderGetClientConfigMethod.invoke(instance);
            if (clientCfg == null) {
                return 0.0;
            }
            Object camCfg = shoulderGetCameraConfigMethod.invoke(clientCfg);
            if (camCfg == null) {
                return 0.0;
            }
            Object raw = shoulderGetOffsetXMethod.invoke(camCfg);
            return raw instanceof Double d && Double.isFinite(d) ? d : 0.0;
        } catch (ReflectiveOperationException ignored) {
            return 0.0;
        }
    }

    public static void swapShoulderSurfingShoulder() {
        ensureShoulderSurfing();
        if (shoulderGetInstanceMethod == null || shoulderSwapMethod == null) {
            return;
        }
        try {
            Object instance = shoulderGetInstanceMethod.invoke(null);
            if (instance != null) {
                shoulderSwapMethod.invoke(instance);
            }
        } catch (ReflectiveOperationException ignored) {
        }
    }

    /**
     * Determines whether ShoulderSurfing should swap shoulders to match the peek direction.
     * ShoulderSurfing convention: offsetX < 0 is Right Shoulder, offsetX > 0 is Left Shoulder.
     * Peek direction convention: -1 is Left Peek (Q), +1 is Right Peek (E).
     */
    public static boolean shouldSwapShoulder(double currentOffsetX, int peekDirection) {
        if (peekDirection == 0 || Math.abs(currentOffsetX) < 1.0E-3) {
            return false;
        }
        // Right peek (+1) wants right shoulder (offsetX < 0); Left peek (-1) wants left shoulder (offsetX > 0)
        return (peekDirection > 0 && currentOffsetX > 0.0) || (peekDirection < 0 && currentOffsetX < 0.0);
    }

    /**
     * Computes target ShoulderSurfing camera offset_x with PUBG-style shoulder alignment + outward compensation.
     */
    public static double computeShoulderSurfingTargetOffsetX(
        double currentOffsetX,
        float visualLeanFactor,
        double extraOutwardOffset,
        Config.ShoulderSurfingReturnMode returnMode
    ) {
        if (Math.abs(visualLeanFactor) <= 1.0E-4F) {
            return currentOffsetX;
        }
        double clampedExtra = Math.max(0.0, extraOutwardOffset);
        Config.ShoulderSurfingReturnMode mode = returnMode == null
            ? Config.ShoulderSurfingReturnMode.KEEP_SWAPPED_SHOULDER
            : returnMode;

        if (mode == Config.ShoulderSurfingReturnMode.KEEP_SWAPPED_SHOULDER) {
            // Shoulder has already been swapped to match peek side; add smooth outward compensation
            // visualLeanFactor > 0 (Right peek) -> more negative X; visualLeanFactor < 0 (Left peek) -> more positive X
            return currentOffsetX - (double) visualLeanFactor * clampedExtra;
        }

        // RETURN_TO_ORIGINAL_SHOULDER: smoothly glide from original shoulder to desired shoulder + extra outward offset
        double absShoulder = Math.abs(currentOffsetX);
        double desiredSideSign = visualLeanFactor > 0.0F ? -1.0 : 1.0;
        double targetShoulderX = desiredSideSign * (absShoulder + clampedExtra);
        double blend = Mth.clamp(Math.abs(visualLeanFactor), 0.0F, 1.0F);
        return Mth.lerp(blend, currentOffsetX, targetShoulderX);
    }

    /**
     * Standard Minecraft unit look direction vector for (xRotDeg, yRotDeg).
     */
    public static Vec3 computeLookDirection(float xRotDeg, float yRotDeg) {
        double yawRad = Math.toRadians(yRotDeg);
        double pitchRad = Math.toRadians(xRotDeg);
        double cosPitch = Math.cos(pitchRad);
        return new Vec3(
            -Math.sin(yawRad) * cosPitch,
            -Math.sin(pitchRad),
            Math.cos(yawRad) * cosPitch
        );
    }

    /**
     * Exact ShoulderSurfing camera world position corresponding to Camera.move(-offset.z, offset.y, offset.x)
     * using Minecraft Camera's rotationYXZ(-yRot, xRot, 0) orthonormal basis.
     */
    public static Vec3 computeShoulderCameraPosition(
        Vec3 anchorEyePos, float xRotDeg, float yRotDeg, Vec3 shoulderOffset
    ) {
        if (anchorEyePos == null || shoulderOffset == null) {
            return anchorEyePos == null ? Vec3.ZERO : anchorEyePos;
        }
        double yawRad = Math.toRadians(yRotDeg);
        double pitchRad = Math.toRadians(xRotDeg);
        double sinY = Math.sin(yawRad);
        double cosY = Math.cos(yawRad);
        double sinP = Math.sin(pitchRad);
        double cosP = Math.cos(pitchRad);

        // forward = (-sinY*cosP, -sinP, cosY*cosP)
        // up      = (-sinY*sinP,  cosP, cosY*sinP)
        // left    = ( cosY,       0,    sinY     )
        double dx = -shoulderOffset.z * (-sinY * cosP)
            + shoulderOffset.y * (-sinY * sinP)
            + shoulderOffset.x * cosY;
        double dy = -shoulderOffset.z * (-sinP)
            + shoulderOffset.y * cosP;
        double dz = -shoulderOffset.z * (cosY * cosP)
            + shoulderOffset.y * (cosY * sinP)
            + shoulderOffset.x * sinY;
        return new Vec3(anchorEyePos.x + dx, anchorEyePos.y + dy, anchorEyePos.z + dz);
    }

    /**
     * Solves for ShoulderSurfing camera (xRot, yRot) so that its offset third-person crosshair ray
     * passes directly through {@code targetPoint} (eliminating First-Person -> ShoulderSurfing parallax jump).
     */
    public static float[] solveShoulderSurfingAimRotation(
        Vec3 anchorEyePos,
        Vec3 targetPoint,
        Vec3 shoulderOffset,
        float initialXRot,
        float initialYRot
    ) {
        if (anchorEyePos == null || targetPoint == null || shoulderOffset == null) {
            return new float[]{initialXRot, initialYRot};
        }
        double minSafeDist = Math.max(1.5, Math.abs(shoulderOffset.x) + 0.65);
        if (targetPoint.distanceTo(anchorEyePos) < minSafeDist) {
            return new float[]{initialXRot, initialYRot};
        }

        float xRot = initialXRot;
        float yRot = initialYRot;
        for (int i = 0; i < 6; i++) {
            Vec3 camPos = computeShoulderCameraPosition(anchorEyePos, xRot, yRot, shoulderOffset);
            Vec3 toTarget = targetPoint.subtract(camPos);
            double len = toTarget.length();
            if (len < 1.0E-4) {
                break;
            }
            Vec3 dir = toTarget.scale(1.0 / len);
            float rawYRot = (float) Math.toDegrees(Math.atan2(-dir.x, dir.z));
            float nextYRot = unwrapAngleNear(yRot, rawYRot);
            float nextXRot = (float) Mth.clamp(Math.toDegrees(-Math.asin(Mth.clamp(dir.y, -1.0, 1.0))), -89.9, 89.9);
            if (Math.abs(nextYRot - yRot) < 1.0E-4F && Math.abs(nextXRot - xRot) < 1.0E-4F) {
                xRot = nextXRot;
                yRot = nextYRot;
                break;
            }
            xRot = nextXRot;
            yRot = nextYRot;
        }

        // Guard against extreme close-wall angular whips
        if (Math.abs(yRot - initialYRot) > 35.0F || Math.abs(xRot - initialXRot) > 35.0F) {
            return new float[]{initialXRot, initialYRot};
        }
        return new float[]{xRot, yRot};
    }

    /**
     * Solves direct (xRot, yRot) from a first-person eye position toward {@code targetPoint}
     * (used when entering temporary first-person ADS from ShoulderSurfing so aim point stays locked).
     */
    public static float[] solveDirectLookRotation(
        Vec3 eyePos,
        Vec3 targetPoint,
        float initialXRot,
        float initialYRot
    ) {
        if (eyePos == null || targetPoint == null) {
            return new float[]{initialXRot, initialYRot};
        }
        Vec3 toTarget = targetPoint.subtract(eyePos);
        double len = toTarget.length();
        if (len < 1.25) {
            return new float[]{initialXRot, initialYRot};
        }
        Vec3 dir = toTarget.scale(1.0 / len);
        float rawYRot = (float) Math.toDegrees(Math.atan2(-dir.x, dir.z));
        float nextYRot = unwrapAngleNear(initialYRot, rawYRot);
        float nextXRot = (float) Mth.clamp(Math.toDegrees(-Math.asin(Mth.clamp(dir.y, -1.0, 1.0))), -89.9, 89.9);
        if (Math.abs(nextYRot - initialYRot) > 35.0F || Math.abs(nextXRot - initialXRot) > 35.0F) {
            return new float[]{initialXRot, initialYRot};
        }
        return new float[]{nextXRot, nextYRot};
    }

    private static float unwrapAngleNear(float referenceDeg, float targetDeg) {
        float delta = Mth.wrapDegrees(targetDeg - referenceDeg);
        return referenceDeg + delta;
    }

    public static boolean isGlidingWithGlider(LivingEntity entity) {
        if (entity == null) {
            return false;
        }
        ensureGliders();
        if (glidersIsGlidingMethod == null) {
            return false;
        }
        try {
            return Boolean.TRUE.equals(glidersIsGlidingMethod.invoke(null, entity));
        } catch (ReflectiveOperationException ignored) {
            return false;
        }
    }

    private static void ensureShoulderSurfing() {
        if (shoulderInit) {
            return;
        }
        shoulderInit = true;
        if (!isModLoaded("shouldersurfing")) {
            return;
        }
        try {
            Class<?> apiClass = Class.forName("com.github.exopandora.shouldersurfing.api.client.ShoulderSurfing");
            Class<?> ifaceClass = Class.forName("com.github.exopandora.shouldersurfing.api.client.IShoulderSurfing");
            Class<?> clientCfgClass = Class.forName("com.github.exopandora.shouldersurfing.api.config.IClientConfig");
            Class<?> camCfgClass = Class.forName("com.github.exopandora.shouldersurfing.api.config.ICameraConfig");
            shoulderGetInstanceMethod = apiClass.getMethod("getInstance");
            shoulderIsSurfingMethod = ifaceClass.getMethod("isShoulderSurfing");
            shoulderSwapMethod = ifaceClass.getMethod("swapShoulder");
            shoulderGetClientConfigMethod = ifaceClass.getMethod("getClientConfig");
            shoulderGetCameraConfigMethod = clientCfgClass.getMethod("getCameraConfig");
            shoulderGetOffsetXMethod = camCfgClass.getMethod("getOffsetX");
            try {
                shoulderIsTempFirstPersonMethod = ifaceClass.getMethod("isTemporaryFirstPerson");
            } catch (NoSuchMethodException ignored) {
                shoulderIsTempFirstPersonMethod = null;
            }
        } catch (ReflectiveOperationException ignored) {
            shoulderGetInstanceMethod = null;
            shoulderIsSurfingMethod = null;
        }
    }

    private static void ensureGliders() {
        if (glidersInit) {
            return;
        }
        glidersInit = true;
        if (!isModLoaded("vc_gliders") && !isModLoaded("gliders")) {
            return;
        }
        try {
            Class<?> utilClass = Class.forName("net.venturecraft.gliders.util.GliderUtil");
            glidersIsGlidingMethod = utilClass.getMethod("isGlidingWithActiveGlider", LivingEntity.class);
        } catch (ReflectiveOperationException ignored) {
            glidersIsGlidingMethod = null;
        }
    }

    private static boolean isModLoaded(String modId) {
        try {
            ModList modList = ModList.get();
            return modList != null && modList.isLoaded(modId);
        } catch (Throwable ignored) {
            return false;
        }
    }
}
