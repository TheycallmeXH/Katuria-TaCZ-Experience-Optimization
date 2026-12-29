package com.katuria.taczopt.magcheck;

/**
 * Pure-Java layout, animation, color, and spring-tracking state model for the floating holographic
 * Tactical Magazine Check HUD.
 * <p>
 * Contains zero Minecraft client imports so every curve, dead-zone, clamp, and tier transition is
 * deterministic and directly unit-testable headlessly.
 */
public final class MagCheckHudModel {
    public static final int COLOR_FULL_CYAN = 0x55EFFF;
    public static final int COLOR_HALF_AMBER = 0xF5B942;
    public static final int COLOR_LOW_RED = 0xFF4747;

    public static final float FADE_IN_START = 0.24F;
    public static final float FADE_IN_END = 0.38F;
    public static final float FADE_OUT_START = 0.72F;
    public static final float FADE_OUT_END = 0.88F;

    public static final float CROSSHAIR_DEADZONE_HALF_W = 36.0F;
    public static final float CROSSHAIR_DEADZONE_HALF_H = 28.0F;
    public static final float VIEWPORT_MARGIN = 10.0F;
    public static final float MAG_SIDE_GAP = 24.0F;

    private static final float SLIDE_IN_PX = 6.5F;
    private static final float SLIDE_OUT_PX = 4.0F;
    private static final float SPRING_OMEGA = 16.0F;
    private static final float MAG_POINT_SMOOTH_RATE = 22.0F;
    private static final float FILL_SMOOTH_RATE = 18.0F;
    private static final float ALPHA_SMOOTH_RATE = 20.0F;
    private static final float SCANLINE_SPEED = 0.85F;
    private static final float MAX_DT_SECONDS = 0.10F;
    private static final float ALPHA_EPSILON = 0.004F;

    /**
     * Tarkov-style qualitative magazine fullness tiers.
     */
    public enum AmmoTier {
        EMPTY("hud.katuria_tacz_opt.magcheck.tier.empty"),
        NEARLY_EMPTY("hud.katuria_tacz_opt.magcheck.tier.nearly_empty"),
        UNDER_HALF("hud.katuria_tacz_opt.magcheck.tier.under_half"),
        ABOUT_HALF("hud.katuria_tacz_opt.magcheck.tier.about_half"),
        OVER_HALF("hud.katuria_tacz_opt.magcheck.tier.over_half"),
        FULL("hud.katuria_tacz_opt.magcheck.tier.full");

        private final String translationKey;

        AmmoTier(String translationKey) {
            this.translationKey = translationKey;
        }

        public String translationKey() {
            return translationKey;
        }
    }

    /**
     * Viewport and user layout inputs for one rendered frame.
     */
    public record LayoutInput(
            int screenWidth,
            int screenHeight,
            float panelWidth,
            float panelHeight,
            boolean followMag,
            int offsetX,
            int offsetY,
            float maxOpacity
    ) {
    }

    /**
     * Evaluated visual state for one frame of the holographic HUD.
     */
    public record FrameState(
            boolean visible,
            float alpha,
            float slideOffsetY,
            float panelX,
            float panelY,
            boolean showLeaderLine,
            float leaderStartX,
            float leaderStartY,
            float leaderEndX,
            float leaderEndY,
            float displayFill,
            int accentRgb,
            AmmoTier tier,
            float scanlinePhase,
            int ammoInMag,
            int maxMagCapacity,
            boolean bulletInBarrel,
            int extendedMagLevel
    ) {
        public static final FrameState HIDDEN = new FrameState(
                false,
                0.0F,
                0.0F,
                0.0F,
                0.0F,
                false,
                0.0F,
                0.0F,
                0.0F,
                0.0F,
                0.0F,
                COLOR_LOW_RED,
                AmmoTier.EMPTY,
                0.0F,
                0,
                0,
                false,
                0
        );
    }

    private boolean anchorInitialized = false;
    private float posX = 0.0F;
    private float posY = 0.0F;
    private float velX = 0.0F;
    private float velY = 0.0F;

    private boolean magPointInitialized = false;
    private float magX = 0.0F;
    private float magY = 0.0F;

    private float displayAlpha = 0.0F;
    private float displayFill = 0.0F;
    private float scanlinePhase = 0.0F;
    private float lastSlideOffsetY = 0.0F;

    private int cachedAmmo = 0;
    private int cachedMaxCapacity = 0;
    private boolean cachedChambered = false;
    private int cachedExtLevel = 0;
    private float cachedTargetFill = 0.0F;

    public void reset() {
        anchorInitialized = false;
        posX = 0.0F;
        posY = 0.0F;
        velX = 0.0F;
        velY = 0.0F;
        magPointInitialized = false;
        magX = 0.0F;
        magY = 0.0F;
        displayAlpha = 0.0F;
        displayFill = 0.0F;
        scanlinePhase = 0.0F;
        lastSlideOffsetY = 0.0F;
        cachedAmmo = 0;
        cachedMaxCapacity = 0;
        cachedChambered = false;
        cachedExtLevel = 0;
        cachedTargetFill = 0.0F;
    }

    /**
     * Advances the HUD model by {@code dtSeconds} and computes the renderable {@link FrameState}.
     */
    public FrameState update(MagCheckHudSnapshot snapshot, LayoutInput layout, float dtSeconds) {
        if (layout == null || layout.screenWidth() <= 0 || layout.screenHeight() <= 0) {
            return FrameState.HIDDEN;
        }
        float dt = sanitizeDt(dtSeconds);
        MagCheckHudSnapshot snap = snapshot != null ? snapshot : MagCheckHudSnapshot.INACTIVE;

        float targetAlpha = computeTargetVisibility(snap);
        boolean active = snap.active() && snap.phase() != MagCheckPhase.IDLE;

        if (active) {
            cachedAmmo = Math.max(0, snap.ammoInMag());
            cachedMaxCapacity = Math.max(0, snap.maxMagCapacity());
            cachedChambered = snap.bulletInBarrel();
            cachedExtLevel = Math.max(0, snap.extendedMagLevel());
            cachedTargetFill = snap.fillFraction();
            lastSlideOffsetY = computeSlideOffsetY(snap);
        }

        if (targetAlpha <= ALPHA_EPSILON && displayAlpha <= ALPHA_EPSILON && !active) {
            reset();
            return FrameState.HIDDEN;
        }

        // Smooth alpha so abort transitions or discrete progress ticks never pop visually.
        if (dt <= 0.0F) {
            if (!anchorInitialized && targetAlpha > ALPHA_EPSILON) {
                displayAlpha = targetAlpha;
            }
        } else {
            float alphaBlend = 1.0F - (float) Math.exp(-ALPHA_SMOOTH_RATE * dt);
            displayAlpha += (targetAlpha - displayAlpha) * alphaBlend;
            if (Math.abs(targetAlpha - displayAlpha) < 0.002F) {
                displayAlpha = targetAlpha;
            }
        }
        displayAlpha = clamp01(displayAlpha);

        if (displayAlpha <= ALPHA_EPSILON && targetAlpha <= ALPHA_EPSILON) {
            reset();
            return FrameState.HIDDEN;
        }

        // Smooth dynamic fill bar inside the magazine icon.
        if (!anchorInitialized) {
            displayFill = cachedTargetFill * 0.25F;
        }
        if (dt > 0.0F) {
            float fillBlend = 1.0F - (float) Math.exp(-FILL_SMOOTH_RATE * dt);
            displayFill += (cachedTargetFill - displayFill) * fillBlend;
        } else {
            displayFill = cachedTargetFill;
        }
        displayFill = clamp01(displayFill);

        // Holographic scanline shimmer phase.
        scanlinePhase = (scanlinePhase + dt * SCANLINE_SPEED) % 1.0F;

        float screenW = layout.screenWidth();
        float screenH = layout.screenHeight();
        float panelW = Math.max(16.0F, sanitizeFinite(layout.panelWidth(), 96.0F));
        float panelH = Math.max(16.0F, sanitizeFinite(layout.panelHeight(), 28.0F));

        boolean useProjected = active
                && layout.followMag()
                && snap.projectedAnchorValid()
                && isReasonableNormalizedCoord(snap.anchorNormX())
                && isReasonableNormalizedCoord(snap.anchorNormY());

        float rawMagX = 0.0F;
        float rawMagY = 0.0F;
        float targetX;
        float targetY;

        if (useProjected) {
            rawMagX = clamp(snap.anchorNormX(), 0.04F, 0.96F) * screenW;
            rawMagY = clamp(snap.anchorNormY(), 0.04F, 0.96F) * screenH;
            if (!magPointInitialized) {
                magX = rawMagX;
                magY = rawMagY;
                magPointInitialized = true;
            } else if (dt > 0.0F) {
                float magBlend = 1.0F - (float) Math.exp(-MAG_POINT_SMOOTH_RATE * dt);
                magX += (rawMagX - magX) * magBlend;
                magY += (rawMagY - magY) * magBlend;
            }

            // Place pill beside the extracted magazine so it frames rather than occludes the mag.
            boolean placeRight = magX <= screenW * 0.58F;
            targetX = placeRight ? (magX + MAG_SIDE_GAP) : (magX - MAG_SIDE_GAP - panelW);
            targetY = magY - panelH * 0.5F - 6.0F;
        } else {
            magPointInitialized = false;
            targetX = screenW * 0.5F + Math.max(46.0F, screenW * 0.11F);
            targetY = screenH * 0.5F + Math.max(24.0F, screenH * 0.09F);
        }

        targetX += layout.offsetX();
        targetY += layout.offsetY();

        float[] adjusted = avoidCrosshairDeadZone(targetX, targetY, panelW, panelH, screenW, screenH);
        float clampedX = clampToViewportX(adjusted[0], panelW, screenW);
        float clampedY = clampToViewportY(adjusted[1], panelH, screenH);

        if (!anchorInitialized) {
            posX = clampedX;
            posY = clampedY;
            velX = 0.0F;
            velY = 0.0F;
            anchorInitialized = true;
        } else if (dt > 0.0F) {
            stepCriticallyDampedSpring(clampedX, clampedY, dt);
        }

        // Re-clamp spring output so transient velocity can never push the pill offscreen.
        float finalX = clampToViewportX(posX, panelW, screenW);
        float finalY = clampToViewportY(posY + lastSlideOffsetY, panelH, screenH);

        // Leader line connects the projected magazine anchor to the nearest horizontal edge of the pill.
        boolean showLeader = useProjected && magPointInitialized;
        float leaderEndX = finalX;
        float leaderEndY = finalY + panelH * 0.5F;
        if (showLeader) {
            if (magX >= finalX + panelW) {
                leaderEndX = finalX + panelW;
            } else if (magX <= finalX) {
                leaderEndX = finalX;
            } else {
                leaderEndX = clamp(magX, finalX + 4.0F, finalX + panelW - 4.0F);
                leaderEndY = magY < finalY ? finalY : (finalY + panelH);
            }
            float dist = (float) Math.hypot(leaderEndX - magX, leaderEndY - magY);
            if (dist < 6.0F || dist > Math.max(screenW, screenH) * 0.65F) {
                showLeader = false;
            }
        }

        float effectiveOpacity = clamp01(displayAlpha * clamp01(sanitizeFinite(layout.maxOpacity(), 0.92F)));
        AmmoTier tier = classifyTier(cachedAmmo, cachedMaxCapacity);
        int accentRgb = interpolateFillRgb(cachedTargetFill, COLOR_FULL_CYAN);

        return new FrameState(
                effectiveOpacity > ALPHA_EPSILON,
                effectiveOpacity,
                lastSlideOffsetY,
                finalX,
                finalY,
                showLeader,
                magX,
                magY,
                leaderEndX,
                leaderEndY,
                displayFill,
                accentRgb,
                tier,
                scanlinePhase,
                cachedAmmo,
                cachedMaxCapacity,
                cachedChambered,
                cachedExtLevel
        );
    }

    /**
     * Exact analytical critically-damped spring update (zero overshoot, unconditionally stable at any FPS).
     */
    private void stepCriticallyDampedSpring(float targetX, float targetY, float dt) {
        float exp = (float) Math.exp(-SPRING_OMEGA * dt);

        float dx = posX - targetX;
        float tempX = (velX + SPRING_OMEGA * dx) * dt;
        velX = (velX - SPRING_OMEGA * tempX) * exp;
        posX = targetX + (dx + tempX) * exp;

        float dy = posY - targetY;
        float tempY = (velY + SPRING_OMEGA * dy) * dt;
        velY = (velY - SPRING_OMEGA * tempY) * exp;
        posY = targetY + (dy + tempY) * exp;
    }

    /**
     * Classifies magazine fullness into Tarkov-style qualitative tiers.
     */
    public static AmmoTier classifyTier(int ammoInMag, int maxMagCapacity) {
        if (ammoInMag <= 0 || maxMagCapacity <= 0) {
            return AmmoTier.EMPTY;
        }
        if (ammoInMag >= maxMagCapacity) {
            return AmmoTier.FULL;
        }
        float ratio = (float) ammoInMag / (float) maxMagCapacity;
        if (ratio >= 0.95F) {
            return AmmoTier.FULL;
        }
        if (ratio >= 0.65F) {
            return AmmoTier.OVER_HALF;
        }
        if (ratio >= 0.45F) {
            return AmmoTier.ABOUT_HALF;
        }
        if (ratio >= 0.20F) {
            return AmmoTier.UNDER_HALF;
        }
        return AmmoTier.NEARLY_EMPTY;
    }

    /**
     * Smoothly interpolates fill status RGB from warning red (0.0) -> warm amber (0.5) -> tactical cyan (1.0).
     */
    public static int interpolateFillRgb(float fillFraction, int fullRgb) {
        float t = clamp01(sanitizeFinite(fillFraction, 0.0F));
        int cleanFull = fullRgb & 0x00FFFFFF;
        if (t >= 0.5F) {
            return lerpRgb(COLOR_HALF_AMBER, cleanFull, (t - 0.5F) * 2.0F);
        }
        return lerpRgb(COLOR_LOW_RED, COLOR_HALF_AMBER, t * 2.0F);
    }

    /**
     * Evaluates target visibility alpha in {@code [0.0, 1.0]} for a given snapshot.
     */
    public static float computeTargetVisibility(MagCheckHudSnapshot snapshot) {
        if (snapshot == null || !snapshot.active() || snapshot.phase() == MagCheckPhase.IDLE) {
            return 0.0F;
        }
        float progressAlpha = computeProgressEnvelope(snapshot.progress());
        if (snapshot.phase() == MagCheckPhase.ABORTING) {
            return clamp01(progressAlpha * clamp01(sanitizeFinite(snapshot.abortFade(), 0.0F)));
        }
        return progressAlpha;
    }

    /**
     * Smooth fade-in during magazine extraction peak, full hold during inspect, silky fade-out during reseat.
     */
    public static float computeProgressEnvelope(float progress) {
        float p = clamp01(sanitizeFinite(progress, 0.0F));
        if (p <= FADE_IN_START || p >= FADE_OUT_END) {
            return 0.0F;
        }
        if (p < FADE_IN_END) {
            float t = (p - FADE_IN_START) / (FADE_IN_END - FADE_IN_START);
            return easeOutCubic(t);
        }
        if (p <= FADE_OUT_START) {
            return 1.0F;
        }
        float t = (p - FADE_OUT_START) / (FADE_OUT_END - FADE_OUT_START);
        return 1.0F - easeInOutCubic(t);
    }

    /**
     * Computes micro vertical slide offset in pixels (slides up into place on entry, gently settles on exit).
     */
    public static float computeSlideOffsetY(MagCheckHudSnapshot snapshot) {
        if (snapshot == null || !snapshot.active() || snapshot.phase() == MagCheckPhase.IDLE) {
            return 0.0F;
        }
        float p = clamp01(sanitizeFinite(snapshot.progress(), 0.0F));
        if (p <= FADE_IN_START) {
            return SLIDE_IN_PX;
        }
        if (p < FADE_IN_END) {
            float t = (p - FADE_IN_START) / (FADE_IN_END - FADE_IN_START);
            return (1.0F - easeOutCubic(t)) * SLIDE_IN_PX;
        }
        if (p <= FADE_OUT_START) {
            return 0.0F;
        }
        if (p < FADE_OUT_END) {
            float t = (p - FADE_OUT_START) / (FADE_OUT_END - FADE_OUT_START);
            return easeInOutCubic(t) * SLIDE_OUT_PX;
        }
        return SLIDE_OUT_PX;
    }

    /**
     * Pushes a candidate panel rectangle out of the central crosshair dead-zone using the minimal
     * displacement, preferring tactical rightward/downward placement on ties.
     */
    public static float[] avoidCrosshairDeadZone(
            float x,
            float y,
            float panelW,
            float panelH,
            float screenW,
            float screenH
    ) {
        float cx = screenW * 0.5F;
        float cy = screenH * 0.5F;
        float dzLeft = cx - CROSSHAIR_DEADZONE_HALF_W;
        float dzRight = cx + CROSSHAIR_DEADZONE_HALF_W;
        float dzTop = cy - CROSSHAIR_DEADZONE_HALF_H;
        float dzBottom = cy + CROSSHAIR_DEADZONE_HALF_H;

        boolean overlapsX = (x + panelW) > dzLeft && x < dzRight;
        boolean overlapsY = (y + panelH) > dzTop && y < dzBottom;
        if (!overlapsX || !overlapsY) {
            return new float[]{x, y};
        }

        float pushRight = dzRight - x;
        float pushLeft = (x + panelW) - dzLeft;
        float pushDown = dzBottom - y;
        float pushUp = (y + panelH) - dzTop;

        // Prefer rightward / downward escape if it stays comfortably inside viewport.
        boolean canGoRight = (dzRight + panelW + VIEWPORT_MARGIN) <= screenW;
        boolean canGoLeft = (dzLeft - panelW - VIEWPORT_MARGIN) >= 0.0F;
        boolean canGoDown = (dzBottom + panelH + VIEWPORT_MARGIN) <= screenH;
        boolean canGoUp = (dzTop - panelH - VIEWPORT_MARGIN) >= 0.0F;

        float bestCost = Float.POSITIVE_INFINITY;
        float bestX = x;
        float bestY = y;

        if (canGoRight && pushRight <= bestCost) {
            bestCost = pushRight;
            bestX = dzRight;
            bestY = y;
        }
        if (canGoDown && pushDown < bestCost) {
            bestCost = pushDown;
            bestX = x;
            bestY = dzBottom;
        }
        if (canGoLeft && pushLeft < bestCost) {
            bestCost = pushLeft;
            bestX = dzLeft - panelW;
            bestY = y;
        }
        if (canGoUp && pushUp < bestCost) {
            bestCost = pushUp;
            bestX = x;
            bestY = dzTop - panelH;
        }

        if (!Float.isFinite(bestCost)) {
            bestX = dzRight;
            bestY = dzBottom;
        }
        return new float[]{bestX, bestY};
    }

    public static int lerpRgb(int rgbA, int rgbB, float t) {
        float k = clamp01(sanitizeFinite(t, 0.0F));
        int rA = (rgbA >>> 16) & 0xFF;
        int gA = (rgbA >>> 8) & 0xFF;
        int bA = rgbA & 0xFF;
        int rB = (rgbB >>> 16) & 0xFF;
        int gB = (rgbB >>> 8) & 0xFF;
        int bB = rgbB & 0xFF;
        int r = Math.round(rA + (rB - rA) * k);
        int g = Math.round(gA + (gB - gA) * k);
        int b = Math.round(bA + (bB - bA) * k);
        return (clampByte(r) << 16) | (clampByte(g) << 8) | clampByte(b);
    }

    public static int withAlpha(int rgb, float alpha) {
        int a = clampByte(Math.round(clamp01(sanitizeFinite(alpha, 0.0F)) * 255.0F));
        return (a << 24) | (rgb & 0x00FFFFFF);
    }

    public static float easeOutCubic(float t) {
        float k = clamp01(t);
        float inv = 1.0F - k;
        return 1.0F - inv * inv * inv;
    }

    public static float easeInOutCubic(float t) {
        float k = clamp01(t);
        return k < 0.5F
                ? 4.0F * k * k * k
                : 1.0F - (float) Math.pow(-2.0F * k + 2.0F, 3.0) * 0.5F;
    }

    private static float clampToViewportX(float x, float panelW, float screenW) {
        float margin = Math.min(VIEWPORT_MARGIN, Math.max(2.0F, (screenW - panelW) * 0.5F));
        float maxX = Math.max(margin, screenW - panelW - margin);
        return clamp(sanitizeFinite(x, margin), margin, maxX);
    }

    private static float clampToViewportY(float y, float panelH, float screenH) {
        float margin = Math.min(VIEWPORT_MARGIN, Math.max(2.0F, (screenH - panelH) * 0.5F));
        float maxY = Math.max(margin, screenH - panelH - margin);
        return clamp(sanitizeFinite(y, margin), margin, maxY);
    }

    private static boolean isReasonableNormalizedCoord(float v) {
        return Float.isFinite(v) && v >= -0.25F && v <= 1.25F;
    }

    private static float sanitizeDt(float dtSeconds) {
        if (!Float.isFinite(dtSeconds) || dtSeconds <= 0.0F) {
            return 0.0F;
        }
        return Math.min(MAX_DT_SECONDS, dtSeconds);
    }

    private static float sanitizeFinite(float value, float fallback) {
        return Float.isFinite(value) ? value : fallback;
    }

    private static float clamp01(float value) {
        return Math.max(0.0F, Math.min(1.0F, value));
    }

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }

    private static int clampByte(int value) {
        return Math.max(0, Math.min(255, value));
    }
}
