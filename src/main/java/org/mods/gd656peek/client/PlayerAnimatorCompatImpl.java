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
            if (!shouldAnimate(this.player, tickDelta) || FirstPersonMode.isFirstPersonPass()) {
                return value0;
            }

            float renderOffset = PeekHandler.getRenderOffsetForPlayer(this.player, tickDelta);
            float normalizedOffset = PeekMath.normalizedOffset(
                renderOffset, PeekHandler.getServerPlayerLateralOffset()
            );
            float renderAngleDeg = PeekHandler.getRenderAngleForPlayer(this.player, tickDelta);
            float signedAngleRad = (float) (-Math.toRadians(renderAngleDeg));
            float direction = normalizedOffset != 0.0F
                ? (float) (-Mth.sign(normalizedOffset))
                : (float) (-Mth.sign(renderAngleDeg));
            double refAngle = Math.max(Config.thirdPersonLeanAngle, Config.leanAngle);
            float angleIntensity = refAngle <= 0.001
                ? 0.0F
                : Mth.clamp(Math.abs(renderAngleDeg) / (float) refAngle, 0.0F, 1.0F);
            float intensity = Math.max(Math.abs(normalizedOffset), angleIntensity);

            PeekRestrictions.PeekPosture posture = PeekRestrictions.resolvePosture(this.player);
            if (posture == PeekRestrictions.PeekPosture.PRONE) {
                if (type == TransformType.ROTATION) {
                    return applyProneRotation(modelName, value0, direction, intensity, signedAngleRad);
                }
                if (type == TransformType.POSITION) {
                    return applyPronePosition(modelName, value0, signedAngleRad, intensity);
                }
                return value0;
            }

            if (type == TransformType.ROTATION) {
                return applyRotation(modelName, value0, direction, intensity, signedAngleRad);
            }
            if (type == TransformType.POSITION) {
                return applyPosition(modelName, value0, signedAngleRad, intensity);
            }
            return value0;
        }

        @Override
        public void setupAnim(float tickDelta) {
        }

        @Override
        @NotNull
        public FirstPersonMode getFirstPersonMode(float tickDelta) {
            return FirstPersonMode.NONE;
        }

        private static boolean shouldAnimate(AbstractClientPlayer player, float partialTick) {
            if (player == null || !player.isAlive() || player.isSpectator()) {
                return false;
            }
            if (!PeekHandler.isBetterPeekModelEnabled()) {
                return false;
            }
            // Yield gracefully to ParCool full-body animations (Roll, Slide, WallRun, Vault, etc.)
            if (ParCoolCompat.isPlayingBlockingAnimation(player)) {
                return false;
            }
            return Math.abs(PeekHandler.getRenderAngleForPlayer(player, partialTick)) > 0.05F
                || Math.abs(PeekHandler.getRenderOffsetForPlayer(player, partialTick)) > 0.005F;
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
            Vec3f torsoOffset = clampOffsetMagnitude(
                pivotAroundWaist(angleRad, 6.4F, 1.08F).add(peekPush(angleRad, 3.2F, 0.65F)),
                MAX_TORSO_OFFSET_PX
            );
            Vec3f shoulderOffset = clampOffsetMagnitude(
                pivotAroundWaist(angleRad, 9.1F, 1.06F).add(peekPush(angleRad, 1.4F, -0.02F)),
                MAX_TORSO_OFFSET_PX + 1.0F
            );
            Vec3f headOffset = clampOffsetMagnitude(
                pivotAroundWaist(angleRad, 11.8F, 1.06F).add(peekPush(angleRad, 0.6F, 0.55F)),
                MAX_TORSO_OFFSET_PX + 2.5F
            );

            return switch (modelName) {
                case "torso" -> value0.add(scale(torsoOffset, intensity));
                case "head" -> value0.add(scale(headOffset.add(new Vec3f(0.0F, -0.06F, 0.0F)), intensity));
                case "rightArm" -> value0.add(scale(shoulderOffset.add(new Vec3f(-0.18F, -0.04F, 0.0F)), intensity));
                case "leftArm" -> value0.add(scale(shoulderOffset.add(new Vec3f(0.12F, 0.02F, 0.0F)), intensity));
                default -> value0;
            };
        }

        private static Vec3f clampOffsetMagnitude(Vec3f offset, float maxMagnitudePx) {
            float x = offset.getX();
            float y = offset.getY();
            float z = offset.getZ();
            float lenSq = x * x + y * y + z * z;
            if (lenSq <= maxMagnitudePx * maxMagnitudePx || lenSq <= 1.0E-6F) {
                return offset;
            }
            float factor = maxMagnitudePx / Mth.sqrt(lenSq);
            return new Vec3f(x * factor, y * factor, z * factor);
        }

        /**
         * Grounded prone lean: mild roll around the body forward axis without standing waist-height lift.
         */
        private static Vec3f applyProneRotation(
            String modelName, Vec3f value0, float direction, float intensity, float angleRad
        ) {
            return switch (modelName) {
                case "torso" -> value0.add(new Vec3f(0.0F, 0.04F * direction * intensity, angleRad * 0.55F));
                case "head" -> value0.add(new Vec3f(0.0F, 0.08F * direction * intensity, angleRad * 0.85F));
                case "rightArm" -> value0.add(new Vec3f(0.0F, 0.03F * direction * intensity, angleRad * 0.50F));
                case "leftArm" -> value0.add(new Vec3f(0.0F, 0.03F * direction * intensity, angleRad * 0.50F));
                default -> value0;
            };
        }

        private static Vec3f applyPronePosition(String modelName, Vec3f value0, float angleRad, float intensity) {
            float sin = Mth.sin(angleRad) * intensity;
            return switch (modelName) {
                case "torso" -> value0.add(new Vec3f(sin * 1.4F, 0.0F, 0.0F));
                case "head" -> value0.add(new Vec3f(sin * 2.2F, 0.0F, 0.0F));
                case "rightArm", "leftArm" -> value0.add(new Vec3f(sin * 1.2F, 0.0F, 0.0F));
                default -> value0;
            };
        }

        private static Vec3f pivotAroundWaist(float angleRad, float heightAboveWaist, float scale) {
            float sin = Mth.sin(angleRad);
            float cos = Mth.cos(angleRad);
            float x = sin * heightAboveWaist * scale;
            float y = -(1.0F - cos) * heightAboveWaist * scale;
            return new Vec3f(x, y, 0.0F);
        }

        private static Vec3f peekPush(float angleRad, float lateralAmount, float verticalAmount) {
            return new Vec3f(Mth.sin(angleRad) * lateralAmount, verticalAmount, 0.0F);
        }

        private static Vec3f scale(Vec3f value, float factor) {
            return new Vec3f(value.getX() * factor, value.getY() * factor, value.getZ() * factor);
        }
    }
}
