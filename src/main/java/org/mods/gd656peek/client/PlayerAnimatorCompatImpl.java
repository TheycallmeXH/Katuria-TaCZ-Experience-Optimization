package org.mods.gd656peek.client;

import dev.kosmx.playerAnim.api.TransformType;
import dev.kosmx.playerAnim.api.firstPerson.FirstPersonMode;
import dev.kosmx.playerAnim.api.layered.IAnimation;
import dev.kosmx.playerAnim.core.util.Vec3f;
import dev.kosmx.playerAnim.minecraftApi.PlayerAnimationFactory;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.NotNull;
import org.mods.gd656peek.Config;
import org.mods.gd656peek.PeekMath;
import org.mods.gd656peek.PeekRestrictions;
import org.mods.gd656peek.compat.parcool.ParCoolCompat;

public final class PlayerAnimatorCompatImpl {
    private static final ResourceLocation LAYER_ID = new ResourceLocation("gd656peek", "better_peek_pose");
    private static boolean registered;

    private PlayerAnimatorCompatImpl() {
    }

    public static void initialize() {
        if (!registered) {
            registered = true;
            PlayerAnimationFactory.ANIMATION_DATA_FACTORY
                .registerFactory(LAYER_ID, 1800, BetterPeekPoseAnimation::new);
        }
    }

    public static boolean shouldSuppressLegacyTransform(Player player) {
        return player instanceof AbstractClientPlayer clientPlayer
            && BetterPeekPoseAnimation.shouldAnimate(clientPlayer, Minecraft.getInstance().getFrameTime());
    }

    private static final class BetterPeekPoseAnimation implements IAnimation {
        private final AbstractClientPlayer player;

        private BetterPeekPoseAnimation(AbstractClientPlayer player) {
            this.player = player;
        }

        @Override
        public boolean isActive() {
            return shouldAnimate(this.player, Minecraft.getInstance().getFrameTime());
        }

        @Override
        @NotNull
        public Vec3f get3DTransform(
            @NotNull String modelName, @NotNull TransformType type, float tickDelta, @NotNull Vec3f value0
        ) {
            if ((type != TransformType.ROTATION && type != TransformType.POSITION)
                || !("head".equals(modelName) || "torso".equals(modelName)
                    || "leftArm".equals(modelName) || "rightArm".equals(modelName))
                || FirstPersonMode.isFirstPersonPass() || !canAnimate(this.player)) {
                return value0;
            }

            float renderOffset = PeekHandler.getRenderOffsetForPlayer(this.player, tickDelta);
            float renderAngleDeg = PeekHandler.getRenderAngleForPlayer(this.player, tickDelta);
            if (!hasLean(renderAngleDeg, renderOffset)) {
                return value0;
            }
            PeekRestrictions.PlayerStateSnapshot snapshot = PeekRestrictions.PlayerStateSnapshot.capture(this.player);
            if (snapshot.parcool.blockingAction || ParCoolCompat.hasBlockingParkourAnimation(this.player, snapshot.parcool)) {
                return value0;
            }
            float normalizedOffset = PeekMath.normalizedOffset(
                renderOffset, PeekHandler.getServerPlayerLateralOffset()
            );
            float signedAngleRad = (float) (-Math.toRadians(renderAngleDeg));
            float direction = normalizedOffset != 0.0F
                ? (float) (-Mth.sign(normalizedOffset))
                : (float) (-Mth.sign(renderAngleDeg));
            double refAngle = Math.max(Config.thirdPersonLeanAngle, Config.leanAngle);
            float angleIntensity = refAngle <= 0.001
                ? 0.0F
                : Mth.clamp(Math.abs(renderAngleDeg) / (float) refAngle, 0.0F, 1.0F);
            float intensity = Math.max(Math.abs(normalizedOffset), angleIntensity);

            PeekRestrictions.PeekPosture posture = PeekRestrictions.resolvePosture(snapshot);
            if (posture == PeekRestrictions.PeekPosture.PRONE) {
                // Root roll is already applied by PeekHandler. Only articulate the neck here.
                if (!"head".equals(modelName)) return value0;
                return type == TransformType.ROTATION
                    ? value0.add(new Vec3f(0, signedAngleRad * 0.35F, signedAngleRad * 0.45F))
                    : value0.add(new Vec3f(Mth.clamp(renderOffset * 6.4F, -2.5F, 2.5F), 0, 0));
            }

            if (type == TransformType.ROTATION) {
                return applyRotation(modelName, value0, direction, intensity, signedAngleRad);
            }
            return applyPosition(modelName, value0, signedAngleRad, intensity);
        }

        @Override
        public void setupAnim(float tickDelta) {
        }

        @Override
        @NotNull
        public FirstPersonMode getFirstPersonMode(float tickDelta) {
            return FirstPersonMode.NONE;
        }

        private static boolean canAnimate(AbstractClientPlayer player) {
            return player != null && player.isAlive() && !player.isSpectator() && PeekHandler.isBetterPeekModelEnabled();
        }

        private static boolean hasLean(float angle, float offset) {
            return Math.abs(angle) > 0.05F || Math.abs(offset) > 0.005F;
        }

        private static boolean shouldAnimate(AbstractClientPlayer player, float partialTick) {
            return canAnimate(player)
                && hasLean(PeekHandler.getRenderAngleForPlayer(player, partialTick),
                    PeekHandler.getRenderOffsetForPlayer(player, partialTick))
                && !ParCoolCompat.isPlayingBlockingAnimation(player);
        }

        private static Vec3f applyRotation(
            String modelName, Vec3f value0, float direction, float intensity, float angleRad
        ) {
            float absAngle = Math.abs(angleRad);
            return switch (modelName) {
                case "torso" -> value0.add(
                    new Vec3f(-0.06F * intensity, 0.05F * direction * intensity, angleRad * 1.08F)
                );
                case "head" -> value0.add(
                    new Vec3f(-0.02F * intensity, 0.09F * direction * intensity, angleRad * 1.10F)
                );
                case "rightArm" -> value0.add(
                    new Vec3f(-0.10F * intensity, 0.06F * direction * intensity, angleRad * 0.96F - absAngle * 0.08F)
                );
                case "leftArm" -> value0.add(
                    new Vec3f(0.04F * intensity, 0.02F * direction * intensity, angleRad * 0.96F + absAngle * 0.03F)
                );
                default -> value0;
            };
        }

        /**
         * Maximum torso offset magnitude in model pixels (strictly below {@code tacz_first_to_third}'s
         * {@code BodyFollow.torsoDrop} 16 px cutoff so the 3rd-person gun never snaps back to center).
         */
        private static final float MAX_TORSO_OFFSET_PX = 11.5F;

        private static Vec3f applyPosition(String modelName, Vec3f value0, float angleRad, float intensity) {
            return switch (modelName) {
                case "torso" -> pivot(value0, angleRad, intensity, 6.4F, 1.08F, 3.2F, 0.65F,
                    MAX_TORSO_OFFSET_PX, 0.0F, 0.0F);
                case "head" -> pivot(value0, angleRad, intensity, 11.8F, 1.06F, 0.6F, 0.55F,
                    MAX_TORSO_OFFSET_PX + 2.5F, 0.0F, -0.06F);
                case "rightArm", "leftArm" -> pivot(value0, angleRad, intensity, 9.1F, 1.06F, 1.4F, -0.02F,
                    MAX_TORSO_OFFSET_PX + 1.0F, modelName.equals("rightArm") ? -0.18F : 0.12F,
                    modelName.equals("rightArm") ? -0.04F : 0.02F);
                default -> value0;
            };
        }

        // Clamp the waist pivot before adding each bone's correction. Vec3f boxes every component.
        private static Vec3f pivot(Vec3f base, float angle, float intensity, float height, float scale,
                                   float lateral, float vertical, float limit, float dx, float dy) {
            float sin = Mth.sin(angle);
            float x = sin * height * scale + sin * lateral;
            float y = -(1.0F - Mth.cos(angle)) * height * scale + vertical;
            float lenSq = x * x + y * y;
            if (lenSq > limit * limit) {
                float factor = limit / Mth.sqrt(lenSq);
                x *= factor;
                y *= factor;
            }
            return new Vec3f(base.getX() + (x + dx) * intensity, base.getY() + (y + dy) * intensity, base.getZ());
        }

    }
}
