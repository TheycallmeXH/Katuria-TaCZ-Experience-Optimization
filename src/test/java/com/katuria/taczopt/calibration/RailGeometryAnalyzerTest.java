package com.katuria.taczopt.calibration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.katuria.taczopt.calibration.client.RailGeometryAnalyzer;
import com.katuria.taczopt.calibration.client.RailGeometryAnalyzer.Box3;
import com.katuria.taczopt.calibration.client.RailGeometryAnalyzer.RailBounds;
import com.katuria.taczopt.calibration.client.RailGeometryAnalyzer.Vec3f;
import java.util.List;
import org.junit.jupiter.api.Test;

final class RailGeometryAnalyzerTest {

    @Test
    void scopeTopRailRespectsFrontSightObstructionAndFootprint() {
        Vec3f scopeAnchor = new Vec3f(0.0F, 11.5F, -2.0F);
        // Flat top Picatinny rail from Z=-10 to Z=+3 at Y=10.8..11.45
        Box3 topRail = new Box3(-0.7F, 10.8F, -10.0F, 0.7F, 11.45F, 3.0F);
        // Tall front sight post obstructing at Z=-7.0..-6.0 rising to Y=13.5
        Box3 frontSight = new Box3(-0.4F, 11.0F, -7.0F, 0.4F, 13.5F, -6.0F);
        // Lower barrel extending to Z=-18 (maxY = 10.2, NOT flush with rail top!)
        Box3 barrel = new Box3(-0.4F, 9.4F, -18.0F, 0.4F, 10.2F, -9.5F);

        RailBounds bounds = RailGeometryAnalyzer.analyzeRailBounds(
                CalibrationSlot.SCOPE,
                scopeAnchor,
                List.of(topRail, barrel),
                List.of(topRail, frontSight, barrel),
                -1.2F,
                1.2F
        );

        assertTrue(bounds.adjustable(), "Top rail should be adjustable");
        assertTrue(bounds.minOffsetPx() < -2.0F, "Should allow forward slide before front sight");
        // Must NOT cross front sight at Z=-6.0 (accounting for mountMinZ=-1.2 and anchor=-2.0 => min >= -6.0 + 0.15 + 1.2 + 2.0 = -2.65)
        assertTrue(bounds.minOffsetPx() >= -3.0F, "Must stop cleanly before front sight post: " + bounds.minOffsetPx());
        assertTrue(bounds.maxOffsetPx() > 3.0F && bounds.maxOffsetPx() <= 4.0F, "Should stop before rear rail end");
    }

    @Test
    void gripBottomRailStopsBeforeMagwellObstruction() {
        Vec3f gripAnchor = new Vec3f(0.0F, 7.6F, -14.0F);
        // Handguard bottom rail from Z=-19.0 to Z=-9.0 at minY=7.7..9.0
        Box3 handguard = new Box3(-0.8F, 7.7F, -19.0F, 0.8F, 9.0F, -9.0F);
        // Magazine dropping down below rail at Z=-11.5..-8.5
        Box3 magwell = new Box3(-0.6F, 3.0F, -11.5F, 0.6F, 8.2F, -8.5F);

        RailBounds bounds = RailGeometryAnalyzer.analyzeRailBounds(
                CalibrationSlot.GRIP,
                gripAnchor,
                List.of(handguard),
                List.of(handguard, magwell),
                -1.0F,
                1.0F
        );

        assertTrue(bounds.adjustable());
        assertTrue(bounds.minOffsetPx() < -3.0F, "Can slide forward along handguard");
        assertTrue(bounds.maxOffsetPx() <= 1.6F, "Must stop before magazine obstruction: " + bounds.maxOffsetPx());
    }

    @Test
    void tightRailIsRejectedAsNonAdjustable() {
        Vec3f anchor = new Vec3f(0.0F, 10.0F, 0.0F);
        Box3 tinyMount = new Box3(-0.5F, 9.5F, -1.0F, 0.5F, 10.0F, 1.0F);

        RailBounds bounds = RailGeometryAnalyzer.analyzeRailBounds(
                CalibrationSlot.SCOPE,
                anchor,
                List.of(tinyMount),
                List.of(tinyMount),
                -0.9F,
                0.9F
        );

        assertFalse(bounds.adjustable());
        assertEquals(RailGeometryAnalyzer.Reason.INSUFFICIENT_TRAVEL, bounds.reason());
    }

    @Test
    void arBufferTubeAdapterAndNativeCorridorComputeForwardCollapseAndRearExtension() {
        assertTrue(RailGeometryAnalyzer.isArBufferTubeAdapter("ar_stock_adapter"));
        assertTrue(RailGeometryAnalyzer.isArBufferTubeAdapter("custom_buffer_tube"));
        assertFalse(RailGeometryAnalyzer.isArBufferTubeAdapter("spas12_stock_adapter"));
        assertFalse(RailGeometryAnalyzer.isArBufferTubeAdapter(null));

        // 1. Adapted gun (real AK-47 geometry): stock_pos.z = 13.425, adapterZ = [8.38..19.19]
        Vec3f akStockPos = new Vec3f(0.0F, 8.65F, 13.425F);
        Box3 akAdapterTube = new Box3(-0.6F, 7.9F, 8.38F, 0.6F, 9.4F, 19.19F);
        RailBounds akMoeBounds = RailGeometryAnalyzer.analyzeBufferTubeBounds(
                akStockPos,
                List.of(akAdapterTube),
                List.of(),
                0.0F // stock_moe front at Z=0
        );
        assertTrue(akMoeBounds.adjustable());
        assertTrue(akMoeBounds.minOffsetPx() <= -3.5F,
                "AK-47 + MOE must collapse forward along exposed front tube: " + akMoeBounds.minOffsetPx());
        assertTrue(akMoeBounds.maxOffsetPx() >= 3.0F && akMoeBounds.maxOffsetPx() <= 4.0F,
                "AK-47 + MOE must extend rearward safely: " + akMoeBounds.maxOffsetPx());

        // 2. Native AR gun (real M4A1 geometry): receiver ends at Z=0.90, buffer tube Z=[0.90..9.44], stock_pos.z=3.94
        Vec3f m4StockPos = new Vec3f(0.0F, 9.525F, 3.9375F);
        Box3 m4Receiver = new Box3(-1.2F, 6.8F, -8.45F, 1.2F, 11.2F, 0.90F);
        Box3 m4BufferTube = new Box3(-0.65F, 8.8F, 0.90F, 0.65F, 10.2F, 9.44F);
        RailBounds m4MoeBounds = RailGeometryAnalyzer.analyzeBufferTubeBounds(
                m4StockPos,
                List.of(),
                List.of(m4Receiver, m4BufferTube),
                0.0F // stock_moe front at Z=0
        );
        assertTrue(m4MoeBounds.adjustable());
        assertTrue(m4MoeBounds.minOffsetPx() <= -2.0F && m4MoeBounds.minOffsetPx() >= -3.0F,
                "M4A1 + MOE collapses cleanly to receiver endplate without clipping: " + m4MoeBounds.minOffsetPx());
        assertTrue(m4MoeBounds.maxOffsetPx() >= 2.8F,
                "M4A1 + MOE extends rearward cleanly: " + m4MoeBounds.maxOffsetPx());

        // 3. Longer-front stock (stock_m4ss minZ=-2.33) stops short of receiver endplate
        RailBounds m4M4ssBounds = RailGeometryAnalyzer.analyzeBufferTubeBounds(
                m4StockPos,
                List.of(),
                List.of(m4Receiver, m4BufferTube),
                -2.33F
        );
        assertTrue(m4M4ssBounds.adjustable());
        assertTrue(m4M4ssBounds.minOffsetPx() >= -0.8F,
                "M4SS front edge already near castle nut; must not clip receiver: " + m4M4ssBounds.minOffsetPx());
    }

    @Test
    void asymmetricNormalizationPreservesZeroRoundTrip() {
        RailBounds bounds = new RailBounds(true, -1.5F, 4.5F, 1.0F, 0.5F, RailGeometryAnalyzer.Reason.ADJUSTABLE);
        assertEquals(0.0F, bounds.offsetPxToNormalized(0.0F), 1e-5F);
        assertEquals(-1.0F, bounds.offsetPxToNormalized(-1.5F), 1e-5F);
        assertEquals(1.0F, bounds.offsetPxToNormalized(4.5F), 1e-5F);
        assertEquals(-0.75F, bounds.normalizedToOffsetPx(-0.5F), 1e-5F);
        assertEquals(2.25F, bounds.normalizedToOffsetPx(0.5F), 1e-5F);
        assertEquals(0.0F, bounds.normalizedToOffsetPx(0.0F), 1e-5F);
    }

    @Test
    void sideMountIsolationAndWideReceiverRejectionKeepScopeOnTrueRail() {
        // AK-style side mount: mount spans Z=[-2.5..+2.5], while gun dust cover/gas tube spans Z=[-14..+4]
        Vec3f akScopeAnchor = new Vec3f(0.0F, 12.2F, 0.0F);
        Box3 sideMountRail = new Box3(-0.6F, 11.7F, -2.5F, 0.6F, 12.15F, 2.5F);
        Box3 gasTube = new Box3(-0.5F, 11.4F, -14.0F, 0.5F, 12.10F, -2.6F);
        List<Box3> selected = RailGeometryAnalyzer.selectScopeSupportCubes(
                akScopeAnchor,
                true,
                List.of(sideMountRail),
                List.of(),
                List.of(sideMountRail, gasTube)
        );
        assertEquals(1, selected.size(), "Side-mounted optic must isolate to mount cubes only");
        RailBounds akBounds = RailGeometryAnalyzer.analyzeRailBounds(
                CalibrationSlot.SCOPE,
                akScopeAnchor,
                selected,
                List.of(sideMountRail, gasTube),
                -0.8F,
                0.8F
        );
        assertTrue(akBounds.adjustable());
        assertTrue(akBounds.minOffsetPx() >= -1.8F, "Must never slide off side mount onto gas tube: " + akBounds.minOffsetPx());

        // Narrow Picatinny rail must not overflow onto wide receiver roof (widthX=3.2)
        Vec3f rifleAnchor = new Vec3f(0.0F, 11.5F, -2.0F);
        Box3 narrowRail = new Box3(-0.6F, 10.9F, -6.0F, 0.6F, 11.45F, 1.5F);
        Box3 wideReceiverSlab = new Box3(-1.6F, 10.8F, 1.5F, 1.6F, 11.45F, 8.0F);
        RailBounds rifleBounds = RailGeometryAnalyzer.analyzeRailBounds(
                CalibrationSlot.SCOPE,
                rifleAnchor,
                List.of(narrowRail, wideReceiverSlab),
                List.of(narrowRail, wideReceiverSlab),
                -0.9F,
                0.9F
        );
        assertTrue(rifleBounds.adjustable());
        assertTrue(rifleBounds.maxOffsetPx() <= 2.6F, "Must stop before wide non-rail slab: " + rifleBounds.maxOffsetPx());

        // Floating empty-air scope_pos (e.g. m1866) rejected cleanly
        RailBounds emptyAir = RailGeometryAnalyzer.analyzeRailBounds(
                CalibrationSlot.SCOPE,
                new Vec3f(0.0F, 0.0F, 0.0F),
                List.of(narrowRail),
                List.of(narrowRail),
                -0.9F,
                0.9F
        );
        assertFalse(emptyAir.adjustable());
    }

    @Test
    void discreteNotchStopsAlwaysIncludeZeroAndStepCleanlyForRailAndArStock() {
        // Picatinny rail with asymmetric endpoints
        RailBounds rail = new RailBounds(true, -1.8F, 2.3F, 1.0F, 0.5F, RailGeometryAnalyzer.Reason.ADJUSTABLE);
        float[] railStops = rail.buildNotchStops();
        assertTrue(railStops.length >= 9);
        assertEquals(-1.8F, railStops[0], 1e-4F);
        assertEquals(2.3F, railStops[railStops.length - 1], 1e-4F);
        boolean hasZero = false;
        for (float s : railStops) {
            if (Math.abs(s) < 1e-4F) hasZero = true;
        }
        assertTrue(hasZero, "Picatinny stops must include exact 0.0");
        assertEquals(0.0F, rail.snapOffsetPx(0.18F), 1e-4F);
        assertEquals(0.5F, rail.stepOffsetPx(0.0F, +1, true), 1e-4F);
        assertEquals(-0.5F, rail.stepOffsetPx(0.0F, -1, true), 1e-4F);
        assertEquals(0.25F, rail.stepOffsetPx(0.0F, +1, false), 1e-4F);
        assertEquals(0.0F, rail.stepOffsetPx(0.15F, -1, false), 1e-4F);

        // AR 6-position stock spanning collapse [-2.4] and extend [+3.6]
        RailBounds arStock = new RailBounds(true, -2.4F, 3.6F, 1.0F, 1.2F, RailGeometryAnalyzer.Reason.ADJUSTABLE);
        float[] arStops = arStock.buildNotchStops();
        assertEquals(6, arStops.length, "AR buffer tube should expose 6 crisp Mil-Spec positions");
        assertEquals(-2.4F, arStops[0], 1e-4F);
        assertEquals(3.6F, arStops[5], 1e-4F);
        boolean arHasZero = false;
        for (float s : arStops) {
            if (Math.abs(s) < 1e-4F) arHasZero = true;
        }
        assertTrue(arHasZero, "AR 6-position stops must include exact 0.0");
    }
}
