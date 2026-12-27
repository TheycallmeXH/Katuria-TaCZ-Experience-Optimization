package com.txttext.taczlabs.hud.indicator;

import com.txttext.taczlabs.config.fileconfig.IndicatorConfig;

/**
 * Pure animation curve math for the enhanced Hit Marker and Rainbow Six Siege style Kill Indicator.
 * Supports configurable inward convergence speed ({@code convergeDurationMs}), outward burst mode,
 * and a configurable smooth cubic fade-out tail ({@code fadeOutDurationMs}).
 */
public final class IndicatorAnimation {
    public static final long DEFAULT_KILL_FADE_OUT_MS = 210L;

    private IndicatorAnimation() {
    }

    public record HitFrame(
            boolean active,
            float alpha,
            float innerGap,
            float armLength,
            float thickness
    ) {
        public static final HitFrame INACTIVE = new HitFrame(false, 0f, 0f, 0f, 0f);
    }

    public record KillFrame(
            boolean active,
            float alpha,
            float innerGap,
            float armLength,
            float thickness,
            float echoAlpha,
            float echoInnerGap,
            float echoArmLength,
            float echoThickness,
            boolean headshotHotCore,
            float hotCoreAlpha
    ) {
        public static final KillFrame INACTIVE = new KillFrame(
                false, 0f, 0f, 0f, 0f,
                0f, 0f, 0f, 0f,
                false, 0f
        );
    }

    /**
     * Evaluates the enhanced hit indicator frame at {@code elapsedMs}.
     */
    public static HitFrame evaluateHit(
            long elapsedMs,
            long durationMs,
            boolean headshot,
            int hitStreak,
            float baseGap,
            float armLength,
            float thickness,
            float punchAmount,
            boolean adaptToCrosshair,
            float crosshairSpread,
            float adaptRatio,
            float aimProgress,
            float adsScale
    ) {
        if (elapsedMs < 0 || durationMs <= 0 || elapsedMs >= durationMs) {
            return HitFrame.INACTIVE;
        }

        float t = (float) elapsedMs / (float) durationMs;

        float adsLerp = lerp(1.0f, adsScale, clamp01(aimProgress));
        float headshotLengthBoost = headshot ? 1.15f : 1.0f;
        float headshotThickBoost = headshot ? 1.14f : 1.0f;

        float adaptedGap = baseGap;
        if (adaptToCrosshair) {
            float hipWeight = 1.0f - clamp01(aimProgress);
            float spreadContribution = Math.max(0.0f, crosshairSpread - 3.0f) * adaptRatio * hipWeight;
            adaptedGap = clamp(baseGap + spreadContribution, baseGap, baseGap + 10.0f);
        }

        float streakBonus = 1.0f + Math.min(hitStreak - 1, 5) * 0.08f;
        float kick;
        float scalePunch;
        if (t < 0.16f) {
            float p = t / 0.16f;
            float ease = easeOutCubic(p);
            kick = punchAmount * streakBonus * (1.0f - 0.55f * ease);
            scalePunch = lerp(1.22f, 1.0f, ease);
        } else {
            float p = (t - 0.16f) / 0.84f;
            float settle = easeOutQuad(p);
            kick = punchAmount * streakBonus * 0.45f * (1.0f - settle) + 0.9f * settle;
            scalePunch = 1.0f;
        }

        float alpha;
        if (t < 0.08f) {
            alpha = lerp(0.85f, 1.0f, t / 0.08f);
        } else if (t < 0.42f) {
            alpha = 1.0f;
        } else {
            float fadeT = (t - 0.42f) / 0.58f;
            alpha = 1.0f - easeOutQuad(fadeT);
        }

        float finalGap = (adaptedGap + kick) * adsLerp;
        float finalLen = armLength * headshotLengthBoost * scalePunch * adsLerp;
        float finalThick = thickness * headshotThickBoost * adsLerp;

        return new HitFrame(true, clamp01(alpha), finalGap, finalLen, finalThick);
    }

    /**
     * Evaluates the Rainbow Six Siege style kill indicator frame at {@code elapsedMs}
     * using {@link #DEFAULT_KILL_FADE_OUT_MS} for the fade-out tail.
     */
    public static KillFrame evaluateKill(
            long elapsedMs,
            long durationMs,
            long convergeDurationMs,
            boolean headshot,
            IndicatorConfig.KillIndicatorStyle style,
            IndicatorConfig.KillAnimDirection direction,
            float convergeDistance,
            float innerGap,
            float armLength,
            float thickness,
            float aimProgress,
            float adsScale,
            boolean impactEchoEnabled
    ) {
        return evaluateKill(
                elapsedMs,
                durationMs,
                convergeDurationMs,
                DEFAULT_KILL_FADE_OUT_MS,
                headshot,
                style,
                direction,
                convergeDistance,
                innerGap,
                armLength,
                thickness,
                aimProgress,
                adsScale,
                impactEchoEnabled
        );
    }

    /**
     * Evaluates the Rainbow Six Siege style kill indicator frame at {@code elapsedMs}
     * with an explicit configurable fade-out duration ({@code fadeOutDurationMs}, {@code 0} = no fade).
     */
    public static KillFrame evaluateKill(
            long elapsedMs,
            long durationMs,
            long convergeDurationMs,
            long fadeOutDurationMs,
            boolean headshot,
            IndicatorConfig.KillIndicatorStyle style,
            IndicatorConfig.KillAnimDirection direction,
            float convergeDistance,
            float innerGap,
            float armLength,
            float thickness,
            float aimProgress,
            float adsScale,
            boolean impactEchoEnabled
    ) {
        if (elapsedMs < 0 || durationMs <= 0 || elapsedMs >= durationMs) {
            return KillFrame.INACTIVE;
        }

        float t = (float) elapsedMs / (float) durationMs;
        // Clamp travel phase cleanly within [5%, 60%] of total duration
        float travelEndT = clamp((float) Math.max(20L, convergeDurationMs) / (float) durationMs, 0.05f, 0.60f);
        // Reserve the requested fade-out tail at the end of the lifetime (clamped so travel always finishes first)
        float fadeOutT = fadeOutDurationMs <= 0L
                ? 0.0f
                : clamp((float) fadeOutDurationMs / (float) durationMs, 0.0f, 1.0f - travelEndT);
        float holdEndT = 1.0f - fadeOutT;

        float adsLerp = lerp(1.0f, adsScale, clamp01(aimProgress));
        float styleScale = (style == IndicatorConfig.KillIndicatorStyle.MINIMAL_TACTICAL) ? 0.82f : 1.0f;
        boolean enhancedHeadshot = headshot && style == IndicatorConfig.KillIndicatorStyle.R6S_ENHANCED_HEADSHOT;
        float hsLengthBoost = enhancedHeadshot ? 1.14f : 1.0f;
        float hsThickBoost = enhancedHeadshot ? 1.10f : 1.0f;
        boolean inward = direction != IndicatorConfig.KillAnimDirection.EXPAND_OUTWARD;

        float scale;
        float gapOffset;
        float alpha;

        if (inward) {
            // Authentic Rainbow Six Siege inward convergence with readable deceleration:
            // 0 .. travelEndT: Four sharp crimson blades rush cleanly from outer distance -> lock at innerGap
            // travelEndT .. holdEndT: Full-clarity lock hold
            // holdEndT .. 1.0: Smooth cubic ease-out fade to 0 alpha
            if (t < travelEndT) {
                float p = t / travelEndT;
                float ease = easeOutCubic(p);
                gapOffset = lerp(convergeDistance, 0.0f, ease);
                scale = lerp(1.14f, 1.0f, ease);
                alpha = lerp(0.72f, 1.0f, easeOutQuad(p));
            } else if (t < holdEndT) {
                gapOffset = 0.0f;
                scale = 1.0f;
                alpha = 1.0f;
            } else {
                float fadeT = (t - holdEndT) / (1.0f - holdEndT);
                float fadeMotion = easeOutQuad(fadeT);
                gapOffset = -0.30f * fadeMotion;
                scale = lerp(1.0f, 0.96f, fadeMotion);
                alpha = easeOutFadeAlpha(fadeT);
            }
        } else {
            // Outward burst mode
            float burstDist = Math.max(1.5f, convergeDistance * 0.45f);
            if (t < travelEndT) {
                float p = t / travelEndT;
                float ease = easeOutCubic(p);
                gapOffset = lerp(-Math.min(innerGap, 1.4f), burstDist * 0.40f, ease);
                scale = lerp(0.80f, 1.06f, ease);
                alpha = lerp(0.82f, 1.0f, ease);
            } else if (t < holdEndT) {
                float p = (t - travelEndT) / (holdEndT - travelEndT);
                gapOffset = lerp(burstDist * 0.40f, burstDist * 0.52f, easeOutQuad(p));
                scale = lerp(1.06f, 1.0f, easeOutQuad(p));
                alpha = 1.0f;
            } else {
                float fadeT = (t - holdEndT) / (1.0f - holdEndT);
                float fadeMotion = easeOutQuad(fadeT);
                gapOffset = burstDist * 0.52f + 1.4f * fadeMotion;
                scale = lerp(1.0f, 1.06f, fadeMotion);
                alpha = easeOutFadeAlpha(fadeT);
            }
        }

        float finalGap = Math.max(0.0f, (innerGap + gapOffset) * styleScale * adsLerp);
        float finalLen = armLength * styleScale * hsLengthBoost * scale * adsLerp;
        float finalThick = thickness * styleScale * hsThickBoost * adsLerp;

        // Soft trailing echo synchronized with convergence duration and bounded by the fade-out tail
        float echoEndT = Math.min(0.75f, travelEndT * 1.25f);
        float echoAlpha = 0f;
        float echoGap = 0f;
        float echoLen = 0f;
        float echoThick = 0f;
        if (impactEchoEnabled && t < echoEndT) {
            float ep = t / echoEndT;
            float ease = easeOutCubic(ep);
            float echoFadeMultiplier = t >= holdEndT ? alpha : 1.0f;
            echoAlpha = (1.0f - ease) * (enhancedHeadshot ? 0.50f : 0.38f) * echoFadeMultiplier;
            if (inward) {
                echoGap = Math.max(0.0f, (innerGap + lerp(convergeDistance * 1.32f, 0.8f, ease)) * styleScale * adsLerp);
                echoLen = finalLen * lerp(1.14f, 1.02f, ease);
                echoThick = finalThick * lerp(0.72f, 0.48f, ease);
            } else {
                echoGap = finalGap + lerp(0.5f, 4.2f * styleScale * adsLerp, ease);
                echoLen = finalLen * lerp(1.04f, 1.18f, ease);
                echoThick = finalThick * lerp(0.88f, 0.48f, ease);
            }
        }

        // Sleek unified hot-core inner spine glow for headshot kills that dissolves smoothly with the fade tail
        float hotCoreAlpha = 0.0f;
        if (enhancedHeadshot) {
            float coreFade = t >= holdEndT ? (0.35f + 0.65f * alpha) : 1.0f;
            hotCoreAlpha = clamp01(0.82f * alpha * coreFade);
        }

        return new KillFrame(
                true,
                clamp01(alpha),
                finalGap,
                finalLen,
                finalThick,
                clamp01(echoAlpha),
                echoGap,
                echoLen,
                echoThick,
                enhancedHeadshot,
                hotCoreAlpha
        );
    }

    /**
     * Smooth cubic fade-out alpha curve: starts at 1.0 when {@code t = 0}, decreases strictly
     * monotonically without lingering at full opacity, and settles smoothly to 0.0 with zero slope at {@code t = 1}.
     */
    public static float easeOutFadeAlpha(float t) {
        float c = clamp01(t);
        float inv = 1.0f - c;
        return inv * inv * (1.0f + c);
    }

    public static float easeOutQuad(float t) {
        float c = clamp01(t);
        return 1.0f - (1.0f - c) * (1.0f - c);
    }

    public static float easeOutCubic(float t) {
        float c = clamp01(t);
        float inv = 1.0f - c;
        return 1.0f - inv * inv * inv;
    }

    public static float easeInOutCubic(float t) {
        float c = clamp01(t);
        return c < 0.5f
                ? 4.0f * c * c * c
                : 1.0f - (float) Math.pow(-2.0f * c + 2.0f, 3) * 0.5f;
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    private static float clamp(float val, float min, float max) {
        return Math.max(min, Math.min(max, val));
    }

    private static float clamp01(float val) {
        return Math.max(0.0f, Math.min(1.0f, val));
    }
}
