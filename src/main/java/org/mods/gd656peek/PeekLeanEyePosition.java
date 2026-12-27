package org.mods.gd656peek;

import java.util.function.BiFunction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.mods.gd656peek.server.PeekServerRuntime;

/**
 * Dedicated-server-safe bridge that computes the player's wall-safe leaned eye position
 * when keepFeetStationary is active. Used by external gun-tuck compatibility mixins (e.g. TaCZ Additions)
 * so leaning around cover clears the wall instead of tucking the weapon against the wall behind the feet.
 */
public final class PeekLeanEyePosition {
    private static final double WALL_SAFETY_MARGIN = 0.14;
    private static volatile BiFunction<LivingEntity, Float, Vec3> clientProvider;

    private PeekLeanEyePosition() {
    }

    public static void registerClientProvider(BiFunction<LivingEntity, Float, Vec3> provider) {
        clientProvider = provider;
    }

    public static Vec3 getLeanedEyePosition(LivingEntity entity, float partialTick) {
        if (entity == null) {
            return Vec3.ZERO;
        }
        Vec3 baseEye = entity.getEyePosition(partialTick);
        if (entity.level() == null) {
            return baseEye;
        }
        if (entity.level().isClientSide()) {
            BiFunction<LivingEntity, Float, Vec3> provider = clientProvider;
            if (provider != null) {
                Vec3 resolved = provider.apply(entity, partialTick);
                return resolved != null ? resolved : baseEye;
            }
            return baseEye;
        }

        if (!ServerConfig.keepFeetStationary || !(entity instanceof ServerPlayer serverPlayer)) {
            return baseEye;
        }
        float lateralOffset = PeekServerRuntime.getCurrentOffset(serverPlayer);
        if (Math.abs(lateralOffset) <= 0.005F) {
            return baseEye;
        }
        Vec3 safeShift = PeekMath.computeWallSafeLeanShift(
            serverPlayer.level(),
            serverPlayer,
            baseEye,
            serverPlayer.getYRot(),
            lateralOffset,
            WALL_SAFETY_MARGIN
        );
        return safeShift.lengthSqr() > 1.0E-6 ? baseEye.add(safeShift.x, 0.0, safeShift.z) : baseEye;
    }
}
