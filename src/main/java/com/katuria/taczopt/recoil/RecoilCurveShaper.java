package com.katuria.taczopt.recoil;

import java.util.Arrays;

/**
 * Pure-Java cubic-Hermite &amp; asymmetric-recovery polynomial spline shaper.
 * <p>
 * Faithfully implements the mathematical foundation of {@code TaCZ FPS Recoil Curves} while adding
 * tunable onset sharpness, recovery smoothness, and strict NaN/Inf/degenerate-knot guards.
 */
public final class RecoilCurveShaper {
    private static final int MIN_KNOTS = 3;
    private static final int MAX_KNOTS = 256;
    private static final double MAX_DURATION_MS = 30_000.0;
    private static final double MIN_KNOT_STEP_MS = 0.01;

    private RecoilCurveShaper() {
    }

    /**
     * Shapes a TaCZ camera recoil spline with default onset/recovery multipliers (1.0 / 1.0),
     * matching original {@code fpscurve-1.1.0} exactly.
     */
    public static RecoilSpline shape(
            RecoilSpline original,
            RecoilShotSequence.Shot shot,
            boolean yaw,
            double blend,
            double gain
    ) {
        return shape(original, shot, yaw, blend, gain, 1.0, 1.0);
    }

    /**
     * Shapes a recoil spline using weapon-class/mode rhythm and user shaping controls.
     * Returns {@code original} untouched whenever inputs are invalid, degenerate, or disabled.
     */
    public static RecoilSpline shape(
            RecoilSpline original,
            RecoilShotSequence.Shot shot,
            boolean yaw,
            double blend,
            double gain,
            double onsetMultiplier,
            double recoverySmoothness
    ) {
        if (original == null || shot == null) {
            return original;
        }
        if (!Double.isFinite(blend) || !Double.isFinite(gain)
                || !Double.isFinite(shot.count())
                || !Double.isFinite(onsetMultiplier)
                || !Double.isFinite(recoverySmoothness)) {
            return original;
        }
        if (blend <= 0.0 || gain <= 0.0) {
            return original;
        }

        double clampedBlend = Math.min(1.0, blend);
        double safeOnsetMul = RecoilCurveTuning.clamp(onsetMultiplier, 0.40, 2.00, 1.0);
        double safeRecoverySmooth = RecoilCurveTuning.clamp(recoverySmoothness, 0.45, 1.85, 1.0);

        double[] knots = original.knotsCopy();
        int n = knots.length;
        if (n < MIN_KNOTS || n > MAX_KNOTS || knots[0] != 0.0 || knots[n - 1] > MAX_DURATION_MS) {
            return original;
        }

        double[] shapedValues = new double[n];
        double totalScale = gain * shot.scale(yaw);
        if (!Double.isFinite(totalScale)) {
            return original;
        }
        boolean single = shot.mode().isSingle();

        // Recovery decay time constant: higher recoverySmoothness accelerates tail settle smoothly
        // while keeping recoverySmoothness == 1.0 mathematically identical to original fpscurve (105ms / 120ms).
        double singleDecayTau = 105.0 / safeRecoverySmooth;
        double autoDecayTau = 120.0 / safeRecoverySmooth;

        for (int i = 0; i < n; i++) {
            double origVal = original.value(knots[i]);
            if (!Double.isFinite(origVal) || (i > 0 && (knots[i] - knots[i - 1]) < MIN_KNOT_STEP_MS)) {
                return original;
            }
            if (i == 0 || i == n - 1) {
                shapedValues[i] = origVal;
            } else if (i == 1) {
                shapedValues[i] = origVal * totalScale;
            } else {
                double tailFactor = single
                        ? (0.55 + 0.45 * Math.exp(-knots[i] / singleDecayTau))
                        : (0.91 + 0.09 * Math.exp(-knots[i] / autoDecayTau));
                shapedValues[i] = origVal * totalScale * tailFactor;
            }
            if (!Double.isFinite(shapedValues[i])) {
                return original;
            }
        }

        double[][] outPolys = new double[n - 1][];
        for (int i = 0; i < n - 1; i++) {
            double dx = knots[i + 1] - knots[i];
            double dy = shapedValues[i + 1] - shapedValues[i];
            double dx2 = dx * dx;
            double dx3 = dx2 * dx;

            double onsetSlope = (i == 0)
                    ? shot.onset() * safeOnsetMul * (yaw ? 0.78 : 1.0) * dy
                    : 0.0;

            double[] coeffs = new double[]{
                    shapedValues[i],
                    onsetSlope / dx,
                    (3.0 * dy - 2.0 * onsetSlope) / dx2,
                    (onsetSlope - 2.0 * dy) / dx3
            };

            // Single-shot asymmetric C1-smooth recovery ease (exact quintic/sextic match to fpscurve)
            if (single && i > 0 && Math.abs(shapedValues[i + 1]) < Math.abs(shapedValues[i])) {
                coeffs = buildSingleRecoveryPolynomial(shapedValues[i], dy, dx);
            }

            if (clampedBlend < 1.0) {
                double[] origCoeffs = original.segmentCoeffsCopy(i);
                if (origCoeffs.length > 4) {
                    return original;
                }
                if (coeffs.length < origCoeffs.length) {
                    coeffs = Arrays.copyOf(coeffs, origCoeffs.length);
                }
                double invBlend = 1.0 - clampedBlend;
                for (int k = 0; k < coeffs.length; k++) {
                    double origK = k < origCoeffs.length ? origCoeffs[k] : 0.0;
                    coeffs[k] = clampedBlend * coeffs[k] + invBlend * origK;
                }
            }

            for (double c : coeffs) {
                if (!Double.isFinite(c)) {
                    return original;
                }
            }
            outPolys[i] = coeffs;
        }

        return new RecoilSpline(knots, outPolys);
    }

    /**
     * Computes {@code y0 + p(x)^2 * q(x)} where:
     * <ul>
     *   <li>{@code p(x) = (1.5 / dx) * x - (0.5 / dx^2) * x^2}</li>
     *   <li>{@code q(x) = 3*dy - (3*dy / dx) * x + (dy / dx^2) * x^2}</li>
     * </ul>
     * Guarantees {@code f(0)=y0}, {@code f(dx)=y0+dy}, {@code f'(0)=0}, {@code f'(dx)=0}.
     */
    static double[] buildSingleRecoveryPolynomial(double y0, double dy, double dx) {
        double dx2 = dx * dx;
        double[] p = new double[]{0.0, 1.5 / dx, -0.5 / dx2};
        double[] p2 = multiplyPoly(p, p);
        double[] q = new double[]{3.0 * dy, -3.0 * dy / dx, dy / dx2};
        double[] result = multiplyPoly(p2, q);
        result[0] += y0;
        return result;
    }

    static double[] multiplyPoly(double[] a, double[] b) {
        double[] out = new double[a.length + b.length - 1];
        for (int i = 0; i < a.length; i++) {
            for (int j = 0; j < b.length; j++) {
                out[i + j] += a[i] * b[j];
            }
        }
        return out;
    }
}
