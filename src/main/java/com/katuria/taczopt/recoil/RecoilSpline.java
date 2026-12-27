package com.katuria.taczopt.recoil;

import java.util.Arrays;

/**
 * Pure-Java piecewise polynomial spline representation ({@code knots[0..n]} and
 * {@code polynomials[0..n-1]} where segment {@code i} is evaluated in local coordinate
 * {@code x = t - knots[i]}).
 * <p>
 * Keeps the entire curve shaping and sub-frame evaluation math completely independent of
 * Minecraft/TaCZ/Commons-Math so unit tests run cleanly in pure JUnit 5.
 */
public final class RecoilSpline {
    private final double[] knots;
    private final double[][] polynomials;

    public RecoilSpline(double[] knots, double[][] polynomials) {
        if (knots == null || polynomials == null || knots.length < 2 || polynomials.length != knots.length - 1) {
            throw new IllegalArgumentException("Invalid spline knots/polynomials dimensions");
        }
        this.knots = knots.clone();
        this.polynomials = new double[polynomials.length][];
        for (int i = 0; i < polynomials.length; i++) {
            if (polynomials[i] == null || polynomials[i].length == 0) {
                throw new IllegalArgumentException("Empty polynomial segment at index " + i);
            }
            this.polynomials[i] = polynomials[i].clone();
        }
    }

    public int knotCount() {
        return knots.length;
    }

    public int segmentCount() {
        return polynomials.length;
    }

    public double[] knotsCopy() {
        return knots.clone();
    }

    public double knot(int index) {
        return knots[index];
    }

    public double minKnot() {
        return knots[0];
    }

    public double maxKnot() {
        return knots[knots.length - 1];
    }

    public double[] segmentCoeffsCopy(int segmentIndex) {
        return polynomials[segmentIndex].clone();
    }

    public boolean isValidPoint(double t) {
        return Double.isFinite(t) && t >= knots[0] && t <= knots[knots.length - 1];
    }

    /**
     * Evaluates the spline at {@code t} using Horner's method. Clamps {@code t} into
     * {@code [minKnot, maxKnot]} when called via {@link #valueClamped(double)}.
     */
    public double value(double t) {
        if (!isValidPoint(t)) {
            throw new IllegalArgumentException("Point " + t + " outside spline domain [" + knots[0] + ", " + maxKnot() + "]");
        }
        return evaluateClampedInternal(t);
    }

    public double valueClamped(double t) {
        if (!Double.isFinite(t)) {
            return 0.0;
        }
        double clamped = Math.max(knots[0], Math.min(knots[knots.length - 1], t));
        return evaluateClampedInternal(clamped);
    }

    private double evaluateClampedInternal(double t) {
        int idx = Arrays.binarySearch(knots, t);
        int seg;
        if (idx >= 0) {
            seg = Math.min(idx, polynomials.length - 1);
        } else {
            seg = Math.max(0, Math.min((-idx - 2), polynomials.length - 1));
        }
        double localX = t - knots[seg];
        double[] c = polynomials[seg];
        double acc = 0.0;
        for (int k = c.length - 1; k >= 0; k--) {
            acc = acc * localX + c[k];
        }
        return Double.isFinite(acc) ? acc : 0.0;
    }
}
