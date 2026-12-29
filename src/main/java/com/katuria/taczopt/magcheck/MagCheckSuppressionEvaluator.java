package com.katuria.taczopt.magcheck;

/**
 * Pure, deterministic evaluator deciding whether a Tactical Magazine Check can start or continue
 * running without conflicting with combat actions, UI screens, or movement states.
 */
public final class MagCheckSuppressionEvaluator {
    public static final float ADS_SUPPRESSION_THRESHOLD = 0.12F;

    private MagCheckSuppressionEvaluator() {
    }

    public enum Reason {
        NONE,
        DISABLED,
        NOT_HOLDING_GUN,
        UNSUPPORTED_WEAPON,
        SCREEN_OPEN,
        INVALID_PLAYER_STATE,
        BLOCKING_MOVEMENT_OR_PARKOUR,
        SHOOTING,
        ADS_ACTIVE,
        RELOADING_OR_BOLTING,
        MELEE_ACTIVE,
        DRAWING_WEAPON
    }

    public record Context(
            boolean featureEnabled,
            boolean holdingTaczGun,
            boolean weaponSupported,
            boolean screenOpen,
            boolean alive,
            boolean spectator,
            boolean sleeping,
            boolean swimmingOrFallFlying,
            boolean parCoolBlockingAction,
            boolean shooting,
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
            private boolean featureEnabled = true;
            private boolean holdingTaczGun = true;
            private boolean weaponSupported = true;
            private boolean screenOpen = false;
            private boolean alive = true;
            private boolean spectator = false;
            private boolean sleeping = false;
            private boolean swimmingOrFallFlying = false;
            private boolean parCoolBlockingAction = false;
            private boolean shooting = false;
            private boolean aiming = false;
            private float aimingProgress = 0.0F;
            private boolean reloading = false;
            private boolean bolting = false;
            private boolean meleeActive = false;
            private boolean drawing = false;

            public Builder featureEnabled(boolean v) { this.featureEnabled = v; return this; }
            public Builder holdingTaczGun(boolean v) { this.holdingTaczGun = v; return this; }
            public Builder weaponSupported(boolean v) { this.weaponSupported = v; return this; }
            public Builder screenOpen(boolean v) { this.screenOpen = v; return this; }
            public Builder alive(boolean v) { this.alive = v; return this; }
            public Builder spectator(boolean v) { this.spectator = v; return this; }
            public Builder sleeping(boolean v) { this.sleeping = v; return this; }
            public Builder swimmingOrFallFlying(boolean v) { this.swimmingOrFallFlying = v; return this; }
            public Builder parCoolBlockingAction(boolean v) { this.parCoolBlockingAction = v; return this; }
            public Builder shooting(boolean v) { this.shooting = v; return this; }
            public Builder aiming(boolean v) { this.aiming = v; return this; }
            public Builder aimingProgress(float v) { this.aimingProgress = v; return this; }
            public Builder reloading(boolean v) { this.reloading = v; return this; }
            public Builder bolting(boolean v) { this.bolting = v; return this; }
            public Builder meleeActive(boolean v) { this.meleeActive = v; return this; }
            public Builder drawing(boolean v) { this.drawing = v; return this; }

            public Context build() {
                return new Context(
                        featureEnabled,
                        holdingTaczGun,
                        weaponSupported,
                        screenOpen,
                        alive,
                        spectator,
                        sleeping,
                        swimmingOrFallFlying,
                        parCoolBlockingAction,
                        shooting,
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

    public static Reason evaluate(Context ctx) {
        if (ctx == null || !ctx.featureEnabled()) {
            return Reason.DISABLED;
        }
        if (!ctx.holdingTaczGun()) {
            return Reason.NOT_HOLDING_GUN;
        }
        if (!ctx.weaponSupported()) {
            return Reason.UNSUPPORTED_WEAPON;
        }
        if (ctx.screenOpen()) {
            return Reason.SCREEN_OPEN;
        }
        if (!ctx.alive() || ctx.spectator() || ctx.sleeping()) {
            return Reason.INVALID_PLAYER_STATE;
        }
        if (ctx.swimmingOrFallFlying() || ctx.parCoolBlockingAction()) {
            return Reason.BLOCKING_MOVEMENT_OR_PARKOUR;
        }
        if (ctx.shooting()) {
            return Reason.SHOOTING;
        }
        if (ctx.aiming() || ctx.aimingProgress() >= ADS_SUPPRESSION_THRESHOLD) {
            return Reason.ADS_ACTIVE;
        }
        if (ctx.reloading() || ctx.bolting()) {
            return Reason.RELOADING_OR_BOLTING;
        }
        if (ctx.meleeActive()) {
            return Reason.MELEE_ACTIVE;
        }
        if (ctx.drawing()) {
            return Reason.DRAWING_WEAPON;
        }
        return Reason.NONE;
    }

    public static boolean isAllowed(Context ctx) {
        return evaluate(ctx) == Reason.NONE;
    }
}
