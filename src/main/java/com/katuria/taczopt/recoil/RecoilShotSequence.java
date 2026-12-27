package com.katuria.taczopt.recoil;

/**
 * Tracks sustained firing rhythm per equipped firearm &amp; fire mode so recoil curves smoothly evolve
 * across opening shots, burst volleys, full-auto sustained spray, and tap-fire recovery pauses.
 */
public final class RecoilShotSequence {
    private long lastShotMs;
    private String gunKey;
    private RecoilFireMode previousMode;
    private long lastTriggerGroup;
    private double count;

    public synchronized void reset() {
        this.gunKey = null;
        this.previousMode = null;
        this.count = 0.0;
    }

    public synchronized Shot next(
            String gunKey,
            long nowMs,
            RecoilWeaponKind kind,
            RecoilFireMode mode,
            long triggerGroup,
            double rhythmResetScale
    ) {
        long dtMs = nowMs - this.lastShotMs;
        double resetScale = RecoilCurveTuning.clamp(rhythmResetScale, 0.40, 2.20, 1.0);

        if (gunKey == null || !gunKey.equals(this.gunKey) || !mode.equals(this.previousMode) || dtMs < 0L) {
            this.count = 0.0;
        } else if (mode.isMultiBurst()) {
            long windowMs = mode.burstSpacingMs() + Math.max(70L, mode.burstSpacingMs());
            if (triggerGroup == this.lastTriggerGroup
                    && this.count + 1.0 < mode.burstLength()
                    && dtMs <= windowMs) {
                this.count += 1.0;
            } else {
                this.count = 0.0;
            }
        } else {
            double resetWindowMs = kind.resetMs * (mode.isSingle() ? 0.73 : 1.0) * resetScale;
            double safeWindow = Math.max(1.0, resetWindowMs);
            double t = Math.min(1.0, Math.max(0.0, (dtMs / safeWindow - 0.4) / 0.6));
            double smoothDecay = t * t * (3.0 - 2.0 * t);
            double maxCount = mode.isSingle() ? 3.0 : 80.0;
            this.count = Math.min(maxCount, (this.count + 1.0) * (1.0 - smoothDecay));
        }

        this.lastShotMs = nowMs;
        this.gunKey = gunKey;
        this.previousMode = mode;
        this.lastTriggerGroup = triggerGroup;
        return new Shot(kind, mode, this.count);
    }

    /**
     * Immutable shot snapshot evaluated by {@link RecoilCurveShaper}.
     */
    public record Shot(RecoilWeaponKind kind, RecoilFireMode mode, double count) {
        public double scale(boolean yaw) {
            double safeCount = Double.isFinite(count) ? Math.max(0.0, count) : 0.0;
            if (mode.isSingle()) {
                double heat = 1.0 - Math.exp(-safeCount * 0.85);
                if (yaw) {
                    return 0.78 + kind.spread * 0.55 * heat;
                }
                return 0.50 + 0.49 * kind.opening + 0.065 * heat;
            }
            if (mode.isMultiBurst()) {
                double denom = Math.max(1.0, mode.burstLength() - 1);
                double u = Math.min(1.0, safeCount / denom);
                double arc = u * (2.0 - u);
                double spacing = Math.max(1.0, mode.burstSpacingMs());
                double cadence = Math.min(1.0, 85.0 / spacing);
                if (yaw) {
                    return 0.81 + kind.spread * arc * cadence;
                }
                return kind.opening * 0.96 + (0.08 + kind.peak - kind.opening) * 0.84 * arc * cadence;
            }
            double heat = 1.0 - Math.exp(-safeCount / (kind.apex * 1.6));
            if (yaw) {
                return 0.87 + heat * kind.spread * (1.0 + 0.42 * Math.sin(safeCount * 0.79));
            }
            return kind.lift(safeCount);
        }

        public double onset() {
            double modeMul = mode.isSingle()
                    ? 1.18
                    : (mode.type() == RecoilFireMode.ModeType.BURST ? 1.07 : 1.00);
            return kind.onset * modeMul;
        }
    }
}
