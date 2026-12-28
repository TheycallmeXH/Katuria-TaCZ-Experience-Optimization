package com.katuria.taczopt.calibration;

import java.util.Map;

/**
 * Pure-Java zero-sum tactical trade-off stat model (inspired by COD MW2/MW3 &amp; Delta Force
 * weapon calibration).
 * <p>
 * Guarantees:
 * <ul>
 *   <li>Strict identity at {@code norm == 0} (zero stat drift on uncalibrated guns).</li>
 *   <li>Travel-scaled fairness: short rails/tubes scale down max bonuses proportionally.</li>
 *   <li>Bounded multipliers immune to NaN/Infinity or out-of-range inputs.</li>
 * </ul>
 */
public final class CalibrationStatModel {
    private static final float MIN_TRAVEL_SCALE = 0.30F;

    public record StatMultipliers(
            float adsTimeMultiplier,
            float pitchRecoilMultiplier,
            float yawRecoilMultiplier,
            float aimInaccuracyMultiplier,
            float hipInaccuracyMultiplier,
            float aimMoveSpeedAddend,
            float baseMoveSpeedAddend,
            float holdBreathDurationMultiplier,
            float armFatigueMultiplier
    ) {
        public static final StatMultipliers IDENTITY = new StatMultipliers(
                1.0F, 1.0F, 1.0F, 1.0F, 1.0F, 0.0F, 0.0F, 1.0F, 1.0F
        );

        public boolean isIdentity() {
            return Math.abs(adsTimeMultiplier - 1.0F) < 1e-5F
                    && Math.abs(pitchRecoilMultiplier - 1.0F) < 1e-5F
                    && Math.abs(yawRecoilMultiplier - 1.0F) < 1e-5F
                    && Math.abs(aimInaccuracyMultiplier - 1.0F) < 1e-5F
                    && Math.abs(hipInaccuracyMultiplier - 1.0F) < 1e-5F
                    && Math.abs(aimMoveSpeedAddend) < 1e-5F
                    && Math.abs(baseMoveSpeedAddend) < 1e-5F
                    && Math.abs(holdBreathDurationMultiplier - 1.0F) < 1e-5F
                    && Math.abs(armFatigueMultiplier - 1.0F) < 1e-5F;
        }
    }

    private CalibrationStatModel() {
    }

    public static float computeTravelScale(float usableTravelPx, float referenceTravelPx) {
        if (!Float.isFinite(usableTravelPx) || !Float.isFinite(referenceTravelPx)
                || usableTravelPx <= 0.0F || referenceTravelPx <= 0.0F) {
            return 0.0F;
        }
        return Math.max(MIN_TRAVEL_SCALE, Math.min(1.0F, usableTravelPx / referenceTravelPx));
    }

    /**
     * Evaluates combined stat multipliers across all calibrated slots on a firearm.
     *
     * @param slots       validated per-slot calibration entries
     * @param globalScale server/client effective stat multiplier ({@code 0.0} = cosmetic only)
     */
    public static StatMultipliers evaluate(
            Map<CalibrationSlot, AttachmentCalibrationData.SlotCalibration> slots,
            double globalScale
    ) {
        if (slots == null || slots.isEmpty() || !Double.isFinite(globalScale) || globalScale <= 1e-5) {
            return StatMultipliers.IDENTITY;
        }
        double scale = Math.max(0.0, Math.min(2.0, globalScale));

        double adsDelta = 0.0;
        double pitchDelta = 0.0;
        double yawDelta = 0.0;
        double aimInaccDelta = 0.0;
        double hipInaccDelta = 0.0;
        double aimMoveDelta = 0.0;
        double baseMoveDelta = 0.0;
        double breathDelta = 0.0;
        double fatigueDelta = 0.0;

        // 1. GRIP: norm < 0 = forward (C-clamp stability), norm > 0 = rearward (fast ADS/CQB)
        AttachmentCalibrationData.SlotCalibration grip = slots.get(CalibrationSlot.GRIP);
        if (grip != null && grip.isNonZero()) {
            double u = effectiveSignal(grip, scale);
            if (u < 0.0) {
                double f = -u; // pushed forward toward muzzle
                pitchDelta -= 0.055 * f;
                yawDelta -= 0.055 * f;
                aimInaccDelta -= 0.040 * f;
                adsDelta += 0.045 * f;
                aimMoveDelta -= 0.020 * f;
                fatigueDelta -= 0.040 * f;
            } else if (u > 0.0) {
                double r = u; // pulled rearward toward magwell
                adsDelta -= 0.050 * r;
                hipInaccDelta -= 0.045 * r;
                aimMoveDelta += 0.025 * r;
                pitchDelta += 0.045 * r;
                yawDelta += 0.045 * r;
            }
        }

        // 2. AR BUFFER-TUBE STOCK: norm > 0 = extended rearward (recoil & breath control),
        //    norm < 0 = collapsed forward (CQB handling & fast ADS)
        AttachmentCalibrationData.SlotCalibration stock = slots.get(CalibrationSlot.STOCK);
        if (stock != null && stock.isNonZero()) {
            double u = effectiveSignal(stock, scale);
            if (u > 0.0) {
                double e = u; // extended rearward along buffer tube
                pitchDelta -= 0.060 * e;
                yawDelta -= 0.060 * e;
                aimInaccDelta -= 0.050 * e;
                breathDelta += 0.080 * e;
                fatigueDelta -= 0.080 * e;
                adsDelta += 0.055 * e;
                aimMoveDelta -= 0.025 * e;
                baseMoveDelta -= 0.015 * e;
            } else if (u < 0.0) {
                double c = -u; // collapsed forward
                adsDelta -= 0.055 * c;
                hipInaccDelta -= 0.040 * c;
                aimMoveDelta += 0.030 * c;
                baseMoveDelta += 0.015 * c;
                pitchDelta += 0.050 * c;
                yawDelta += 0.050 * c;
                breathDelta -= 0.050 * c;
            }
        }

        // 3. SCOPE: norm < 0 = forward (fast acquisition / wide peripheral),
        //    norm > 0 = rearward (tight precision & steadiness)
        AttachmentCalibrationData.SlotCalibration scope = slots.get(CalibrationSlot.SCOPE);
        if (scope != null && scope.isNonZero()) {
            double u = effectiveSignal(scope, scale);
            if (u < 0.0) {
                double f = -u; // pushed forward on top rail
                adsDelta -= 0.035 * f;
                aimInaccDelta += 0.035 * f;
            } else if (u > 0.0) {
                double r = u; // pulled rearward toward eye
                aimInaccDelta -= 0.040 * r;
                pitchDelta -= 0.025 * r;
                breathDelta += 0.050 * r;
                adsDelta += 0.035 * r;
            }
        }

        return new StatMultipliers(
                clamp((float) (1.0 + adsDelta), 0.72F, 1.35F),
                clamp((float) (1.0 + pitchDelta), 0.72F, 1.35F),
                clamp((float) (1.0 + yawDelta), 0.72F, 1.35F),
                clamp((float) (1.0 + aimInaccDelta), 0.72F, 1.35F),
                clamp((float) (1.0 + hipInaccDelta), 0.72F, 1.35F),
                clamp((float) aimMoveDelta, -0.12F, 0.12F),
                clamp((float) baseMoveDelta, -0.08F, 0.08F),
                clamp((float) (1.0 + breathDelta), 0.75F, 1.30F),
                clamp((float) (1.0 + fatigueDelta), 0.75F, 1.25F)
        );
    }

    private static double effectiveSignal(AttachmentCalibrationData.SlotCalibration cal, double globalScale) {
        double norm = AttachmentCalibrationData.clampNorm(cal.normalized());
        double travel = cal.travelScale() > 0.0F
                ? Math.max(MIN_TRAVEL_SCALE, Math.min(1.0, cal.travelScale()))
                : 1.0;
        return norm * travel * globalScale;
    }

    private static float clamp(float value, float min, float max) {
        if (!Float.isFinite(value)) {
            return (min + max) * 0.5F;
        }
        return Math.max(min, Math.min(max, value));
    }
}
