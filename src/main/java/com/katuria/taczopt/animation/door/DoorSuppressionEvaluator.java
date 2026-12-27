package com.katuria.taczopt.animation.door;

/**
 * Pure, deterministic evaluator deciding whether the door-interaction hand animation should be
 * suppressed for a given player/weapon/UI state.
 * <p>
 * Keeps all Minecraft/TaCZ types decoupled so suppression rules are exhaustively verified by pure
 * JUnit 5 unit tests.
 */
public final class DoorSuppressionEvaluator {
    private DoorSuppressionEvaluator() {
    }

    public enum SuppressionReason {
        NONE,
        DISABLED_BY_CONFIG,
        DISABLED_BY_SERVER,
        YIELDED_TO_TACZ_ANIMATION_ADDITIONS,
        NOT_HOLDING_TACZ_GUN,
        SCREEN_OPEN,
        SPECTATOR_OR_INVALID_STATE,
        BLOCKING_MOVEMENT_OR_PARKOUR,
        SNEAK_SECONDARY_USE,
        ADS_ACTIVE,
        RELOADING_OR_BOLTING,
        MELEE_ACTIVE,
        DRAWING_WEAPON
    }

    public record Rules(
            boolean enabled,
            boolean requireTaczGun,
            boolean yieldToTaczAnimationAdditions,
            boolean suppressDuringAds,
            float adsSuppressionThreshold,
            boolean suppressDuringReload,
            boolean suppressDuringMelee,
            boolean suppressDuringDraw
    ) {
        public static final Rules DEFAULT = new Rules(true, true, true, true, 0.15f, true, true, true);

        public Rules(
                boolean enabled,
                boolean yieldToTaczAnimationAdditions,
                boolean suppressDuringAds,
                float adsSuppressionThreshold,
                boolean suppressDuringReload,
                boolean suppressDuringMelee,
                boolean suppressDuringDraw
        ) {
            this(
                    enabled,
                    true,
                    yieldToTaczAnimationAdditions,
                    suppressDuringAds,
                    adsSuppressionThreshold,
                    suppressDuringReload,
                    suppressDuringMelee,
                    suppressDuringDraw
            );
        }
    }

    public record Context(
            boolean serverAllowed,
            boolean taczAnimationAdditionsLoaded,
            boolean screenOpen,
            boolean alive,
            boolean spectator,
            boolean sleeping,
            boolean invisible,
            boolean swimmingOrFallFlying,
            boolean parCoolBlockingAction,
            boolean sneakSecondaryUseBypass,
            boolean holdingTaczGun,
            boolean aiming,
            float aimingProgress,
            boolean reloading,
            boolean bolting,
            boolean meleeActive,
            boolean drawing
    ) {
        public static Builder builder() {
            return new Builder();
        }

        public static final class Builder {
            private boolean serverAllowed = true;
            private boolean taczAnimationAdditionsLoaded = false;
            private boolean screenOpen = false;
            private boolean alive = true;
            private boolean spectator = false;
            private boolean sleeping = false;
            private boolean invisible = false;
            private boolean swimmingOrFallFlying = false;
            private boolean parCoolBlockingAction = false;
            private boolean sneakSecondaryUseBypass = false;
            private boolean holdingTaczGun = true;
            private boolean aiming = false;
            private float aimingProgress = 0.0f;
            private boolean reloading = false;
            private boolean bolting = false;
            private boolean meleeActive = false;
            private boolean drawing = false;

            public Builder serverAllowed(boolean v) { this.serverAllowed = v; return this; }
            public Builder taczAnimationAdditionsLoaded(boolean v) { this.taczAnimationAdditionsLoaded = v; return this; }
            public Builder screenOpen(boolean v) { this.screenOpen = v; return this; }
            public Builder alive(boolean v) { this.alive = v; return this; }
            public Builder spectator(boolean v) { this.spectator = v; return this; }
            public Builder sleeping(boolean v) { this.sleeping = v; return this; }
            public Builder invisible(boolean v) { this.invisible = v; return this; }
            public Builder swimmingOrFallFlying(boolean v) { this.swimmingOrFallFlying = v; return this; }
            public Builder parCoolBlockingAction(boolean v) { this.parCoolBlockingAction = v; return this; }
            public Builder sneakSecondaryUseBypass(boolean v) { this.sneakSecondaryUseBypass = v; return this; }
            public Builder holdingTaczGun(boolean v) { this.holdingTaczGun = v; return this; }
            public Builder aiming(boolean v) { this.aiming = v; return this; }
            public Builder aimingProgress(float v) { this.aimingProgress = v; return this; }
            public Builder reloading(boolean v) { this.reloading = v; return this; }
            public Builder bolting(boolean v) { this.bolting = v; return this; }
            public Builder meleeActive(boolean v) { this.meleeActive = v; return this; }
            public Builder drawing(boolean v) { this.drawing = v; return this; }

            public Context build() {
                return new Context(
                        serverAllowed,
                        taczAnimationAdditionsLoaded,
                        screenOpen,
                        alive,
                        spectator,
                        sleeping,
                        invisible,
                        swimmingOrFallFlying,
                        parCoolBlockingAction,
                        sneakSecondaryUseBypass,
                        holdingTaczGun,
                        aiming,
                        aimingProgress,
                        reloading,
                        bolting,
                        meleeActive,
                        drawing
                );
            }
        }
    }

    public static SuppressionReason evaluate(Context ctx, Rules rules) {
        if (ctx == null || rules == null) {
            return SuppressionReason.DISABLED_BY_CONFIG;
        }
        if (!rules.enabled()) {
            return SuppressionReason.DISABLED_BY_CONFIG;
        }
        if (!ctx.serverAllowed()) {
            return SuppressionReason.DISABLED_BY_SERVER;
        }
        if (rules.yieldToTaczAnimationAdditions() && ctx.taczAnimationAdditionsLoaded()) {
            return SuppressionReason.YIELDED_TO_TACZ_ANIMATION_ADDITIONS;
        }
        if (rules.requireTaczGun() && !ctx.holdingTaczGun()) {
            return SuppressionReason.NOT_HOLDING_TACZ_GUN;
        }
        if (ctx.screenOpen()) {
            return SuppressionReason.SCREEN_OPEN;
        }
        if (!ctx.alive() || ctx.spectator() || ctx.sleeping() || ctx.invisible()) {
            return SuppressionReason.SPECTATOR_OR_INVALID_STATE;
        }
        if (ctx.swimmingOrFallFlying() || ctx.parCoolBlockingAction()) {
            return SuppressionReason.BLOCKING_MOVEMENT_OR_PARKOUR;
        }
        if (ctx.sneakSecondaryUseBypass()) {
            return SuppressionReason.SNEAK_SECONDARY_USE;
        }
        if (ctx.holdingTaczGun()) {
            if (rules.suppressDuringAds() && (ctx.aiming() || ctx.aimingProgress() >= rules.adsSuppressionThreshold())) {
                return SuppressionReason.ADS_ACTIVE;
            }
            if (rules.suppressDuringReload() && (ctx.reloading() || ctx.bolting())) {
                return SuppressionReason.RELOADING_OR_BOLTING;
            }
            if (rules.suppressDuringMelee() && ctx.meleeActive()) {
                return SuppressionReason.MELEE_ACTIVE;
            }
            if (rules.suppressDuringDraw() && ctx.drawing()) {
                return SuppressionReason.DRAWING_WEAPON;
            }
        }
        return SuppressionReason.NONE;
    }

    public static boolean isAllowed(Context ctx, Rules rules) {
        return evaluate(ctx, rules) == SuppressionReason.NONE;
    }

    /**
     * Pure gate for third-person arm reach blending during {@code LivingEntityRenderer.render}.
     * Ensures non-TaCZ / vanilla items never trigger unwanted arm reach and yields cleanly to
     * invisibility, swimming, crawling, fall-flying, and blocking ParCool parkour actions.
     */
    public static boolean isThirdPersonArmReachAllowed(
            boolean enabled,
            boolean enableThirdPersonArmReach,
            boolean serverAllowed,
            boolean yieldedToTaa,
            boolean holdingTaczGun,
            boolean requireTaczGun,
            boolean alive,
            boolean spectator,
            boolean sleeping,
            boolean invisible,
            boolean swimmingOrFallFlying,
            boolean visuallyCrawling,
            boolean parCoolBlockingAction
    ) {
        if (!enabled || !enableThirdPersonArmReach || !serverAllowed || yieldedToTaa) {
            return false;
        }
        if (requireTaczGun && !holdingTaczGun) {
            return false;
        }
        if (!alive || spectator || sleeping || invisible) {
            return false;
        }
        return !swimmingOrFallFlying && !visuallyCrawling && !parCoolBlockingAction;
    }
}
