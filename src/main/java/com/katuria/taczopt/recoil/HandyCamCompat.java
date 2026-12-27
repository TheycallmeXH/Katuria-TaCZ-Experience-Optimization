package com.katuria.taczopt.recoil;

import com.mojang.logging.LogUtils;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import net.minecraft.client.CameraType;
import net.minecraftforge.fml.ModList;

/** Reads HandyCam's live public settings without registering a second shake layer or editing its config. */
final class HandyCamCompat {
    private static HandyCamCompat bridge;
    private static boolean checked;
    private final MethodHandle config;
    private final MethodHandle zoom;
    private final Field enabled, intensity, thirdPerson, frontView;

    private HandyCamCompat() throws ReflectiveOperationException {
        var lookup = MethodHandles.publicLookup();
        Class<?> type = Class.forName("dev.vercim.handycam.config.HandycamConfig");
        config = lookup.findStatic(type, "get", MethodType.methodType(type))
                .asType(MethodType.methodType(Object.class));
        zoom = lookup.findStatic(Class.forName("dev.vercim.handycam.camera.ZoomCompensation"),
                "shakeScale", MethodType.methodType(float.class));
        enabled = type.getField("effectsEnabled");
        intensity = type.getField("masterIntensity");
        thirdPerson = type.getField("enableEffectsThirdPerson");
        frontView = type.getField("enableEffectsSecondPerson");
    }

    static double scale(CameraType view) {
        try {
            if (!checked) {
                checked = true;
                if (ModList.get().isLoaded("handycam")) {
                    bridge = new HandyCamCompat();
                }
            }
            if (bridge != null) {
                Object settings = bridge.config.invokeExact();
                if (settings == null || !bridge.enabled.getBoolean(settings)
                        || (view == CameraType.THIRD_PERSON_BACK && !bridge.thirdPerson.getBoolean(settings))
                        || (view == CameraType.THIRD_PERSON_FRONT && !bridge.frontView.getBoolean(settings))) {
                    return 0;
                }
                return combinedScale(bridge.intensity.getFloat(settings), (float) bridge.zoom.invokeExact());
            }
        } catch (Throwable ex) {
            if (ex instanceof VirtualMachineError error) throw error;
            if (ex instanceof ThreadDeath death) throw death;
            bridge = null;
            LogUtils.getLogger().warn("[KTEO] HandyCam settings unavailable; using standalone ADS shake", ex);
        }
        return view == CameraType.THIRD_PERSON_FRONT ? 0 : 1;
    }

    static double combinedScale(float intensity, float zoom) {
        if (!Float.isFinite(intensity) || !Float.isFinite(zoom)) return 0;
        return Math.max(0, Math.min(2, intensity)) * Math.max(0, Math.min(1, zoom));
    }
}
