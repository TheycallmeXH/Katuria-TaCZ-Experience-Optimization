package com.katuria.taczopt.recoil;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

class RecoilCurveShaperTest {

    private static RecoilSpline sampleTaCZPitchSpline() {
        // Representative 4-knot TaCZ pitch recoil spline:
        // t = [0, 30, 110, 240] ms, y = [0.0, 2.4, 1.0, 0.0] degrees
        double[] knots = {0.0, 30.0, 110.0, 240.0};
        double[][] polys = {
                cubicSmooth(0.0, 2.4, 30.0),
                cubicSmooth(2.4, 1.0, 80.0),
                cubicSmooth(1.0, 0.0, 130.0)
        };
        return new RecoilSpline(knots, polys);
    }

    private static double[] cubicSmooth(double y0, double y1, double dx) {
        double dy = y1 - y0;
        return new double[]{y0, 0.0, 3.0 * dy / (dx * dx), -2.0 * dy / (dx * dx * dx)};
    }

    @Test
    void classifiesAllWeaponClassesAndDmrOverridesSafely() {
        assertEquals(RecoilWeaponKind.RIFLE, RecoilWeaponKind.classify("rifle", "ak47"));
        assertEquals(RecoilWeaponKind.RIFLE, RecoilWeaponKind.classify("AR", "m4a1"));
        assertEquals(RecoilWeaponKind.RIFLE, RecoilWeaponKind.classify("assault_rifle", null));
        assertEquals(RecoilWeaponKind.SMG, RecoilWeaponKind.classify("pdw", "p90"));
        assertEquals(RecoilWeaponKind.MG, RecoilWeaponKind.classify("LMG", "m249"));
        assertEquals(RecoilWeaponKind.PISTOL, RecoilWeaponKind.classify("revolver", "deagle"));
        assertEquals(RecoilWeaponKind.SHOTGUN, RecoilWeaponKind.classify("sg", "m870"));
        assertEquals(RecoilWeaponKind.DMR, RecoilWeaponKind.classify("sniper", "sr25"));
        assertEquals(RecoilWeaponKind.DMR, RecoilWeaponKind.classify("rifle", "sr25pc"));
        assertEquals(RecoilWeaponKind.DMR, RecoilWeaponKind.classify("sniper", "svd"));
        assertEquals(RecoilWeaponKind.DMR, RecoilWeaponKind.classify("marksman", "mk14"));
        assertEquals(RecoilWeaponKind.SNIPER, RecoilWeaponKind.classify("sniper_rifle", "awp"));
        assertEquals(RecoilWeaponKind.RPG, RecoilWeaponKind.classify("launcher", "rpg7"));
        assertNull(RecoilWeaponKind.classify(null, "ak47"));
        assertNull(RecoilWeaponKind.classify("melee_sword", "katana"));
    }

    @Test
    void weaponKindLiftRampsToPeakAndSettlesToPlateau() {
        RecoilWeaponKind rifle = RecoilWeaponKind.RIFLE;
        assertEquals(rifle.opening, rifle.lift(0.0), 1e-9);
        assertEquals(rifle.opening, rifle.lift(-5.0), 1e-9);
        assertEquals(rifle.opening, rifle.lift(Double.NaN), 1e-9);
        assertEquals(rifle.peak, rifle.lift(rifle.apex), 1e-9);
        assertTrue(rifle.lift(rifle.apex * 0.5) > rifle.opening);
        assertTrue(rifle.lift(rifle.apex * 0.5) < rifle.peak);
        assertTrue(rifle.lift(rifle.apex * 2.0) < rifle.peak);
        assertTrue(rifle.lift(rifle.apex * 2.0) > rifle.plateau);
        assertEquals(rifle.plateau, rifle.lift(100.0), 1e-6);
    }

    @Test
    void preservesEndpointsAndC1ContinuityForSingleAndAutoShots() {
        RecoilSpline base = sampleTaCZPitchSpline();
        RecoilShotSequence.Shot singleShot = new RecoilShotSequence.Shot(RecoilWeaponKind.RIFLE, RecoilFireMode.SEMI, 0.0);
        RecoilShotSequence.Shot autoShot = new RecoilShotSequence.Shot(RecoilWeaponKind.RIFLE, RecoilFireMode.AUTO, 3.0);

        for (RecoilShotSequence.Shot shot : new RecoilShotSequence.Shot[]{singleShot, autoShot}) {
            RecoilSpline shaped = RecoilCurveShaper.shape(base, shot, false, 1.0, 1.0);
            assertNotSame(base, shaped);
            // Endpoints must match original spline exactly (0 -> 0)
            assertEquals(base.value(0.0), shaped.value(0.0), 1e-9);
            assertEquals(base.value(240.0), shaped.value(240.0), 1e-9);

            // Check continuity across every interior knot
            for (int k = 1; k < shaped.knotCount() - 1; k++) {
                double t = shaped.knot(k);
                double left = shaped.value(t - 1e-6);
                double mid = shaped.value(t);
                double right = shaped.value(t + 1e-6);
                assertEquals(mid, left, 1e-4, "Left continuity at knot " + t);
                assertEquals(mid, right, 1e-4, "Right continuity at knot " + t);
            }
        }
    }

    @Test
    void singleRecoveryPolynomialHasZeroEndpointDerivativesAndMonotonicSettle() {
        double y0 = 2.4;
        double y1 = 0.0;
        double dx = 120.0;
        double[] coeffs = RecoilCurveShaper.buildSingleRecoveryPolynomial(y0, y1 - y0, dx);
        RecoilSpline spline = new RecoilSpline(new double[]{0.0, dx}, new double[][]{coeffs});

        assertEquals(y0, spline.value(0.0), 1e-9);
        assertEquals(y1, spline.value(dx), 1e-9);

        // Numerical derivatives at both ends should be ~0
        double eps = 1e-4;
        double dStart = (spline.value(eps) - spline.value(0.0)) / eps;
        double dEnd = (spline.value(dx) - spline.value(dx - eps)) / eps;
        assertEquals(0.0, dStart, 1e-3);
        assertEquals(0.0, dEnd, 1e-3);

        // Strictly decreasing across interior (zero overshoot)
        double prev = spline.value(0.0);
        for (int i = 1; i <= 120; i++) {
            double cur = spline.value(i);
            assertTrue(cur <= prev + 1e-9, "Recovery must not overshoot at t=" + i);
            prev = cur;
        }
    }

    @Test
    void blendZeroReturnsOriginalAndBlendHalfInterpolates() {
        RecoilSpline base = sampleTaCZPitchSpline();
        RecoilShotSequence.Shot shot = new RecoilShotSequence.Shot(RecoilWeaponKind.SMG, RecoilFireMode.AUTO, 2.0);

        assertSame(base, RecoilCurveShaper.shape(base, shot, false, 0.0, 1.0));
        assertSame(base, RecoilCurveShaper.shape(base, shot, false, 1.0, 0.0));

        RecoilSpline full = RecoilCurveShaper.shape(base, shot, false, 1.0, 1.0);
        RecoilSpline half = RecoilCurveShaper.shape(base, shot, false, 0.5, 1.0);
        for (double t = 0.0; t <= 240.0; t += 15.0) {
            double expected = 0.5 * base.value(t) + 0.5 * full.value(t);
            assertEquals(expected, half.value(t), 1e-9, "Linear blend at t=" + t);
        }
    }

    @Test
    void onsetSharpnessAndRecoverySmoothnessAdjustCurveShapeCleanly() {
        RecoilSpline base = sampleTaCZPitchSpline();
        RecoilShotSequence.Shot shot = new RecoilShotSequence.Shot(RecoilWeaponKind.RIFLE, RecoilFireMode.SEMI, 0.0);

        RecoilSpline softOnset = RecoilCurveShaper.shape(base, shot, false, 1.0, 1.0, 0.65, 1.0);
        RecoilSpline crispOnset = RecoilCurveShaper.shape(base, shot, false, 1.0, 1.0, 1.45, 1.0);
        // At early onset (t=5ms), crisper onset climbs faster than softer onset
        assertTrue(crispOnset.value(5.0) > softOnset.value(5.0));
        // Both still hit exact same peak at knot 1 (t=30ms)
        assertEquals(softOnset.value(30.0), crispOnset.value(30.0), 1e-9);

        RecoilSpline slowRecovery = RecoilCurveShaper.shape(base, shot, false, 1.0, 1.0, 1.0, 0.60);
        RecoilSpline fastRecovery = RecoilCurveShaper.shape(base, shot, false, 1.0, 1.0, 1.0, 1.45);
        // Faster recovery settles knot 2 (t=110ms) closer to zero
        assertTrue(fastRecovery.value(110.0) < slowRecovery.value(110.0));
    }

    @Test
    void rejectsDegenerateAndNonFiniteInputsWithoutThrowing() {
        RecoilSpline base = sampleTaCZPitchSpline();
        RecoilShotSequence.Shot shot = new RecoilShotSequence.Shot(RecoilWeaponKind.RIFLE, RecoilFireMode.AUTO, 0.0);

        assertNull(RecoilCurveShaper.shape(null, shot, false, 1.0, 1.0));
        assertSame(base, RecoilCurveShaper.shape(base, null, false, 1.0, 1.0));
        assertSame(base, RecoilCurveShaper.shape(base, shot, false, Double.NaN, 1.0));
        assertSame(base, RecoilCurveShaper.shape(base, shot, false, 1.0, Double.POSITIVE_INFINITY));
        assertSame(base, RecoilCurveShaper.shape(base, new RecoilShotSequence.Shot(RecoilWeaponKind.RIFLE, RecoilFireMode.AUTO, Double.NaN), false, 1.0, 1.0));

        // Non-zero start knot
        RecoilSpline badStart = new RecoilSpline(new double[]{5.0, 30.0, 100.0}, new double[][]{{0.0}, {0.0}});
        assertSame(badStart, RecoilCurveShaper.shape(badStart, shot, false, 1.0, 1.0));

        // Too-close knots (< 0.01ms)
        RecoilSpline tightKnots = new RecoilSpline(new double[]{0.0, 0.005, 100.0}, new double[][]{{0.0}, {0.0}});
        assertSame(tightKnots, RecoilCurveShaper.shape(tightKnots, shot, false, 1.0, 1.0));

        // Excessively long spline (> 30s)
        RecoilSpline tooLong = new RecoilSpline(new double[]{0.0, 100.0, 40_000.0}, new double[][]{{0.0}, {0.0}});
        assertSame(tooLong, RecoilCurveShaper.shape(tooLong, shot, false, 1.0, 1.0));
    }

    @Test
    void langFilesHaveExactKeyParity() throws Exception {
        Path langDir = Path.of("src", "main", "resources", "assets", "katuria_tacz_opt", "lang");
        String en = Files.readString(langDir.resolve("en_us.json"));
        String zh = Files.readString(langDir.resolve("zh_cn.json"));
        Set<String> enKeys = extractJsonKeys(en);
        Set<String> zhKeys = extractJsonKeys(zh);
        assertEquals(enKeys, zhKeys, "en_us.json and zh_cn.json must maintain 100% key parity");
        assertTrue(enKeys.contains("config.katuria_tacz_opt.tab.recoil"));
    }

    private static Set<String> extractJsonKeys(String json) {
        Set<String> keys = new HashSet<>();
        Matcher matcher = Pattern.compile("\"([^\"]+)\"\\s*:").matcher(json);
        while (matcher.find()) {
            keys.add(matcher.group(1));
        }
        return keys;
    }
}
