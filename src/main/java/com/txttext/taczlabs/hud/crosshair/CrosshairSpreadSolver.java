package com.txttext.taczlabs.hud.crosshair;

/**
 * Pure-Java dynamic crosshair spread math and frame-rate-independent bloom animator.
 * Kept free of Minecraft runtime classes so all stance, movement, ADS, and recoil curves
 * can be verified directly with JUnit 5 tests.
 */
public final class CrosshairSpreadSolver {
    /**
     * Horizontal speed deadzone in blocks/tick below which the player is treated as stationary.
     * Minecraft crouch-walk is ~0.06 blocks/tick, normal walk ~0.12-0.15, sprint ~0.22-0.28.
     */
    public static final float MOVE_SPEED_DEADZONE = 0.008f;
    public static final float WALK_REFERENCE_SPEED = 0.12f;

    private static final float BASE_RADIUS_WEIGHT = 0.45f;
    private static final float ADS_RADIUS_WEIGHT = 0.25f;
    private static final float PIXELS_PER_DEGREE = 1.65f;
    private static final float ADS_PIXELS_PER_DEGREE = 1.35f;

    private static final float SPRINT_INACCURACY_MULT = 1.25f;
    private static final float AIRBORNE_INACCURACY_MULT = 1.45f;
    private static final float CROUCH_CLARITY_MULT = 0.88f;
    private static final float CRAWL_CLARITY_MULT = 0.80f;

    private static final float WALK_TACTILE_BONUS_PX = 3.8f;
    private static final float CROUCH_WALK_TACTILE_BONUS_PX = 2.0f;
    private static final float SPRINT_TACTILE_BONUS_PX = 3.2f;
    private static final float AIRBORNE_TACTILE_BONUS_PX = 4.5f;

    private static final float MIN_SHOOT_KICK_PX = 3.0f;
    private static final float MAX_SHOOT_KICK_PX = 18.0f;

    private CrosshairSpreadSolver() {
    }

    /**
     * Computes target base spread (in GUI pixels) for {@code SpreadType.REAL} from TaCZ's live
     * attachment-modified inaccuracy values (in degrees) and real-time player kinematics.
     */
    public static float computeRealBaseSpread(
            float defaultRadius,
            float liveStandDeg,
            float liveMoveDeg,
            float liveSneakDeg,
            float liveLieDeg,
            float liveAimDeg,
            float horizontalSpeed,
            boolean onGround,
            boolean sprinting,
            boolean crouching,
            boolean crawling,
            float aimProgress,
            float maxSpread
    ) {
        float safeRadius = Math.max(0f, defaultRadius);
        if (maxSpread <= 0f) {
            return safeRadius;
        }

        float stand = Math.max(0f, liveStandDeg);
        float move = Math.max(0f, liveMoveDeg);
        float sneak = Math.max(0f, liveSneakDeg);
        float lie = Math.max(0f, liveLieDeg);
        float aim = Math.max(0f, liveAimDeg);

        float postureDeg;
        if (crawling) {
            postureDeg = lie;
        } else if (crouching) {
            postureDeg = sneak;
        } else {
            postureDeg = stand;
        }

        float speed = Math.max(0f, horizontalSpeed);
        float walkBlend = clamp((speed - MOVE_SPEED_DEADZONE) / WALK_REFERENCE_SPEED, 0f, 1f);
        float moveTargetDeg = Math.max(move, postureDeg);
        float effectiveDeg = lerp(postureDeg, moveTargetDeg, walkBlend);

        boolean activeSprint = sprinting && speed > 0.05f;
        if (activeSprint) {
            effectiveDeg *= SPRINT_INACCURACY_MULT;
        }
        if (!onGround) {
            effectiveDeg = Math.max(effectiveDeg, stand) * AIRBORNE_INACCURACY_MULT;
        }

        float hipfirePx = safeRadius * BASE_RADIUS_WEIGHT + effectiveDeg * PIXELS_PER_DEGREE;
        if (onGround) {
            if (crawling) {
                hipfirePx *= CRAWL_CLARITY_MULT;
            } else if (crouching) {
                hipfirePx *= CROUCH_CLARITY_MULT;
            }
            hipfirePx += walkBlend * (crouching ? CROUCH_WALK_TACTILE_BONUS_PX : WALK_TACTILE_BONUS_PX);
            if (activeSprint) {
                hipfirePx += SPRINT_TACTILE_BONUS_PX;
            }
        } else {
            hipfirePx += AIRBORNE_TACTILE_BONUS_PX;
        }

        float adsPx = safeRadius * ADS_RADIUS_WEIGHT + aim * ADS_PIXELS_PER_DEGREE;
        float clampedAim = clamp(aimProgress, 0f, 1f);
        float target = lerp(hipfirePx, adsPx, clampedAim);

        return clamp(target, 0f, safeRadius + maxSpread);
    }

    /**
     * Converts attachment-modified pitch and yaw recoil magnitudes into a per-shot crosshair
     * bloom kick in GUI pixels using a sublinear response curve so light weapons remain crisp
     * while heavy weapons kick hard without flying off-screen.
     */
    public static float computeShootKick(float effectivePitch, float effectiveYaw, float crawlMultiplier, boolean crawling) {
        float pitch = Math.max(0f, effectivePitch);
        float yaw = Math.max(0f, effectiveYaw);
        float combined = pitch + yaw * 0.45f;
        if (crawling && crawlMultiplier > 0f) {
            combined *= clamp(crawlMultiplier, 0.1f, 1.5f);
        }
        float kick = 2.8f + (float) Math.sqrt(combined) * 4.5f;
        return clamp(kick, MIN_SHOOT_KICK_PX, MAX_SHOOT_KICK_PX);
    }

    /**
     * Computes maximum accumulated shooting bloom penalty for sustained fire.
     */
    public static float computeMaxShootPenalty(float maxSpread, float singleShotKick) {
        return Math.max(Math.max(18.0f, maxSpread * 0.9f), singleShotKick * 2.5f);
    }

    /**
     * Stateful, zero-allocation, frame-rate-independent spread + shooting bloom animator.
     * Separates base stance/movement smoothing from shooting bloom with asymmetric attack/recovery
     * so single shots snap outward visibly instead of being attenuated by a double low-pass filter.
     */
    public static final class SpreadAnimator {
        private float smoothedBase;
        private float smoothedBloom;
        private boolean initialized;

        public void reset(float initialSpread) {
            this.smoothedBase = Math.max(0f, initialSpread);
            this.smoothedBloom = 0f;
            this.initialized = true;
        }

        public void clear() {
            this.smoothedBase = 0f;
            this.smoothedBloom = 0f;
            this.initialized = false;
        }

        /**
         * Advances base spread and shooting bloom by {@code deltaSec} and returns the combined
         * visual spread in GUI pixels.
         *
         * @param targetBaseSpread target base spread before shooting bloom
         * @param currentPenalty   current raw shoot penalty (pre-decay)
         * @param defaultRadius    configured default crosshair radius
         * @param maxSpread        configured max spread radius above defaultRadius
         * @param animSpeed        configured animation speed (typically 10..30, default 20)
         * @param deltaSec         clamped frame delta time in seconds
         * @return visual spread in GUI pixels
         */
        public float step(
                float targetBaseSpread,
                float currentPenalty,
                float defaultRadius,
                float maxSpread,
                float animSpeed,
                float deltaSec
        ) {
            float clampedBase = maxSpread <= 0f
                    ? Math.max(0f, defaultRadius)
                    : Math.min(Math.max(0f, targetBaseSpread), Math.max(0f, defaultRadius) + maxSpread);

            if (!initialized) {
                smoothedBase = clampedBase;
                initialized = true;
            }

            float speed = Math.max(1.0f, animSpeed);
            // Asymmetric base tracking: expand crisply on movement/jump, settle smoothly on crouch/stop
            float baseRate = clampedBase > smoothedBase ? speed * 1.35f : speed * 0.75f;
            smoothedBase = CrosshairRuleResolver.expApproach(smoothedBase, clampedBase, baseRate, deltaSec);

            // Asymmetric shooting bloom: fast outward snap on fire, smooth controlled recovery
            float targetBloom = Math.max(0f, currentPenalty);
            float bloomRate = targetBloom > smoothedBloom ? speed * 3.0f : speed * 0.85f;
            smoothedBloom = CrosshairRuleResolver.expApproach(smoothedBloom, targetBloom, bloomRate, deltaSec);

            float combined = smoothedBase + smoothedBloom;
            if (maxSpread > 0f) {
                // Allow a small bloom headroom so firing near max base spread still feels responsive
                float hardCap = Math.max(0f, defaultRadius) + maxSpread * 1.35f;
                combined = Math.min(combined, hardCap);
            }
            return combined;
        }

        /**
         * Decays the raw shooting penalty at a realistic bloom recovery rate (~35% of animSpeed)
         * so single shots remain visible and full-auto fire accumulates naturally.
         */
        public static float decayShootPenalty(float currentPenalty, float animSpeed, float deltaSec) {
            float decayRate = Math.max(1.0f, animSpeed) * 0.35f;
            return CrosshairRuleResolver.expDecayToZero(Math.max(0f, currentPenalty), decayRate, deltaSec);
        }

        public float getSmoothedBase() {
            return smoothedBase;
        }

        public float getSmoothedBloom() {
            return smoothedBloom;
        }
    }

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }
}
