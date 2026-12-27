package org.mods.gd656peek;

import java.util.Locale;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import org.mods.gd656peek.compat.other.ExternalModCompat;
import org.mods.gd656peek.compat.parcool.ParCoolCompat;
import org.mods.gd656peek.compat.tacz.TaczCompat;

/**
 * Posture classification and multi-mod aware peek restriction evaluator.
 */
public final class PeekRestrictions {
    private PeekRestrictions() {
    }

    public enum PeekPosture {
        STANDING,
        CROUCHING,
        PRONE
    }

    public enum SprintPeekBehavior {
        ALLOW("allow"),
        CANCEL_SPRINT("cancel_sprint"),
        BLOCK_PEEK("block_peek");

        public final String id;

        SprintPeekBehavior(String id) {
            this.id = id;
        }

        public static SprintPeekBehavior fromId(String raw) {
            String normalized = raw == null ? CANCEL_SPRINT.id : raw.toLowerCase(Locale.ROOT);
            for (SprintPeekBehavior value : values()) {
                if (value.id.equals(normalized)) {
                    return value;
                }
            }
            return CANCEL_SPRINT;
        }

        public static boolean isValid(String raw) {
            if (raw == null) {
                return false;
            }
            String normalized = raw.toLowerCase(Locale.ROOT);
            for (SprintPeekBehavior value : values()) {
                if (value.id.equals(normalized)) {
                    return true;
                }
            }
            return false;
        }
    }

    public enum AccessDecision {
        ALLOWED,
        VISUAL_ONLY,
        BLOCKED
    }

    public static final class Rules {
        public final boolean disableInSpectatorMode;
        public final boolean allowWhenProne;
        public final boolean allowWhenSwimming;
        public final SprintPeekBehavior sprintBehavior;
        public final ParCoolCompat.ParCoolActionBehavior parcoolBehavior;
        public final boolean allowWhenAirborne;
        public final boolean allowWhenMounted;
        public final boolean allowWhenFlying;

        public Rules(
            boolean disableInSpectatorMode,
            boolean allowWhenProne,
            boolean allowWhenSwimming,
            SprintPeekBehavior sprintBehavior,
            ParCoolCompat.ParCoolActionBehavior parcoolBehavior,
            boolean allowWhenAirborne,
            boolean allowWhenMounted,
            boolean allowWhenFlying
        ) {
            this.disableInSpectatorMode = disableInSpectatorMode;
            this.allowWhenProne = allowWhenProne;
            this.allowWhenSwimming = allowWhenSwimming;
            this.sprintBehavior = sprintBehavior == null ? SprintPeekBehavior.CANCEL_SPRINT : sprintBehavior;
            this.parcoolBehavior = parcoolBehavior == null
                ? ParCoolCompat.ParCoolActionBehavior.AUTO_PAUSE
                : parcoolBehavior;
            this.allowWhenAirborne = allowWhenAirborne;
            this.allowWhenMounted = allowWhenMounted;
            this.allowWhenFlying = allowWhenFlying;
        }

        public static Rules fromServerConfig() {
            return new Rules(
                ServerConfig.disablePeekInSpectatorMode,
                ServerConfig.allowPeekWhenProne,
                ServerConfig.allowPeekWhenSwimming,
                ServerConfig.sprintPeekBehavior,
                ServerConfig.parcoolActionBehavior,
                ServerConfig.allowPeekWhenAirborne,
                ServerConfig.allowPeekWhenMounted,
                ServerConfig.allowPeekWhenFlying
            );
        }
    }

    public static final class PlayerStateSnapshot {
        public final boolean spectator;
        public final boolean inWater;
        public final boolean vanillaSwimming;
        public final boolean swimPose;
        public final boolean crouching;
        public final boolean sprinting;
        public final boolean onGround;
        public final boolean passenger;
        public final boolean flying;
        public final boolean onClimbable;
        public final boolean taczCrawling;
        public final boolean taczTweaksSliding;
        public final ParCoolCompat.Snapshot parcool;

        public PlayerStateSnapshot(
            boolean spectator,
            boolean inWater,
            boolean vanillaSwimming,
            boolean swimPose,
            boolean crouching,
            boolean sprinting,
            boolean onGround,
            boolean passenger,
            boolean flying,
            boolean onClimbable,
            boolean taczCrawling,
            boolean taczTweaksSliding,
            ParCoolCompat.Snapshot parcool
        ) {
            this.spectator = spectator;
            this.inWater = inWater;
            this.vanillaSwimming = vanillaSwimming;
            this.swimPose = swimPose;
            this.crouching = crouching;
            this.sprinting = sprinting;
            this.onGround = onGround;
            this.passenger = passenger;
            this.flying = flying;
            this.onClimbable = onClimbable;
            this.taczCrawling = taczCrawling;
            this.taczTweaksSliding = taczTweaksSliding;
            this.parcool = parcool == null ? ParCoolCompat.Snapshot.EMPTY : parcool;
        }

        public static PlayerStateSnapshot capture(Player player) {
            ParCoolCompat.Snapshot parcool = ParCoolCompat.inspect(player);
            boolean flying = player.isFallFlying() || ExternalModCompat.isGlidingWithGlider(player);
            return new PlayerStateSnapshot(
                player.isSpectator(),
                player.isInWater(),
                player.isSwimming(),
                player.getPose() == Pose.SWIMMING,
                player.isCrouching(),
                player.isSprinting(),
                player.onGround(),
                player.isPassenger(),
                flying,
                player.onClimbable(),
                TaczCompat.isCrawling(player),
                false,
                parcool
            );
        }

        public boolean isSwimmingInWater() {
            return this.inWater && (this.vanillaSwimming || this.swimPose);
        }

        public boolean isBlockingParkourAction() {
            return this.parcool.blockingAction || this.taczTweaksSliding;
        }

        public boolean isLandProne() {
            if (this.inWater || isBlockingParkourAction()) {
                return false;
            }
            return this.taczCrawling || this.parcool.crawling || this.swimPose;
        }

        public boolean isSprintingEffective() {
            return this.sprinting || this.parcool.fastRunning;
        }
    }

    public static PeekPosture resolvePosture(PlayerStateSnapshot state) {
        if (state == null) {
            return PeekPosture.STANDING;
        }
        if (state.isLandProne()) {
            return PeekPosture.PRONE;
        }
        if (state.crouching) {
            return PeekPosture.CROUCHING;
        }
        return PeekPosture.STANDING;
    }

    public static PeekPosture resolvePosture(Player player) {
        if (player == null) {
            return PeekPosture.STANDING;
        }
        return resolvePosture(PlayerStateSnapshot.capture(player));
    }

    public static AccessDecision evaluate(PlayerStateSnapshot state, Rules rules) {
        if (state == null || rules == null) {
            return AccessDecision.BLOCKED;
        }
        if (rules.disableInSpectatorMode && state.spectator) {
            return AccessDecision.BLOCKED;
        }
        if (state.flying && !rules.allowWhenFlying) {
            return AccessDecision.BLOCKED;
        }
        if (state.passenger && !rules.allowWhenMounted) {
            return AccessDecision.BLOCKED;
        }
        if (state.isBlockingParkourAction()) {
            if (rules.parcoolBehavior == ParCoolCompat.ParCoolActionBehavior.AUTO_PAUSE) {
                return AccessDecision.BLOCKED;
            }
            if (rules.parcoolBehavior == ParCoolCompat.ParCoolActionBehavior.VISUAL_ONLY) {
                return AccessDecision.VISUAL_ONLY;
            }
        }
        if (state.isSwimmingInWater() && !rules.allowWhenSwimming) {
            return AccessDecision.BLOCKED;
        }
        if (state.isLandProne() && !rules.allowWhenProne) {
            return AccessDecision.BLOCKED;
        }
        if (!state.onGround && !state.inWater && !state.onClimbable && !rules.allowWhenAirborne) {
            return AccessDecision.BLOCKED;
        }
        if (state.isSprintingEffective() && rules.sprintBehavior == SprintPeekBehavior.BLOCK_PEEK) {
            return AccessDecision.BLOCKED;
        }
        return AccessDecision.ALLOWED;
    }

    public static AccessDecision evaluate(Player player, Rules rules) {
        if (player == null) {
            return AccessDecision.BLOCKED;
        }
        return evaluate(PlayerStateSnapshot.capture(player), rules);
    }

    public static boolean isServerPeekBlocked(Player player) {
        return evaluate(player, Rules.fromServerConfig()) == AccessDecision.BLOCKED;
    }
}
