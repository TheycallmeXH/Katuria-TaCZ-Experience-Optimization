package com.katuria.taczopt.recoil;

import com.tacz.guns.api.item.gun.FireMode;
import com.tacz.guns.resource.pojo.data.gun.BurstData;
import com.tacz.guns.resource.pojo.data.gun.GunData;
import org.apache.commons.math3.analysis.polynomials.PolynomialFunction;
import org.apache.commons.math3.analysis.polynomials.PolynomialSplineFunction;

/**
 * Thin adapter bridging TaCZ / Apache Commons Math3 types to KTEO's pure-Java recoil math engine.
 */
public final class TaCZSplineAdapter {
    private TaCZSplineAdapter() {
    }

    public static RecoilFireMode fromTaCZFireMode(FireMode fireMode, GunData gunData) {
        if (fireMode == FireMode.AUTO) {
            return RecoilFireMode.AUTO;
        }
        if (fireMode == FireMode.SEMI) {
            return RecoilFireMode.SEMI;
        }
        if (fireMode != FireMode.BURST || gunData == null) {
            return null;
        }
        BurstData burstData = gunData.getBurstData();
        if (burstData == null) {
            return null;
        }
        return RecoilFireMode.burst(
                burstData.getCount(),
                burstData.getBpm(),
                gunData.getBurstShootInterval()
        );
    }

    public static RecoilSpline fromCommons(PolynomialSplineFunction spline) {
        if (spline == null) {
            return null;
        }
        double[] knots = spline.getKnots();
        PolynomialFunction[] polys = spline.getPolynomials();
        if (knots == null || polys == null || knots.length < 2 || polys.length != knots.length - 1) {
            return null;
        }
        double[][] coeffs = new double[polys.length][];
        for (int i = 0; i < polys.length; i++) {
            coeffs[i] = polys[i].getCoefficients();
        }
        return new RecoilSpline(knots, coeffs);
    }

    public static PolynomialSplineFunction toCommons(RecoilSpline spline) {
        if (spline == null) {
            return null;
        }
        double[] knots = spline.knotsCopy();
        PolynomialFunction[] polys = new PolynomialFunction[spline.segmentCount()];
        for (int i = 0; i < polys.length; i++) {
            polys[i] = new PolynomialFunction(spline.segmentCoeffsCopy(i));
        }
        return new PolynomialSplineFunction(knots, polys);
    }
}
