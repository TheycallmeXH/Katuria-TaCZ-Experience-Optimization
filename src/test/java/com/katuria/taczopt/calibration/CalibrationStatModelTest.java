package com.katuria.taczopt.calibration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.EnumMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

final class CalibrationStatModelTest {

    @Test
    void zeroOffsetOrZeroScaleIsStrictlyIdentity() {
        Map<CalibrationSlot, AttachmentCalibrationData.SlotCalibration> map = new EnumMap<>(CalibrationSlot.class);
        map.put(CalibrationSlot.GRIP, AttachmentCalibrationData.SlotCalibration.ZERO);
        map.put(CalibrationSlot.STOCK, new AttachmentCalibrationData.SlotCalibration(0.0F, 0.0F, 1.0F, "tacz:stock_m4ss"));

        assertTrue(CalibrationStatModel.evaluate(map, 1.0).isIdentity());

        map.put(CalibrationSlot.GRIP, new AttachmentCalibrationData.SlotCalibration(-2.0F, -1.0F, 1.0F, "tacz:grip_rk1"));
        assertTrue(CalibrationStatModel.evaluate(map, 0.0).isIdentity());
        assertTrue(CalibrationStatModel.evaluate(Map.of(), 1.0).isIdentity());
    }

    @Test
    void gripForwardAndRearwardProduceZeroSumTradeoffs() {
        Map<CalibrationSlot, AttachmentCalibrationData.SlotCalibration> forward = Map.of(
                CalibrationSlot.GRIP,
                new AttachmentCalibrationData.SlotCalibration(-3.0F, -1.0F, 1.0F, "tacz:grip_rk1")
        );
        CalibrationStatModel.StatMultipliers fwd = CalibrationStatModel.evaluate(forward, 1.0);
        assertTrue(fwd.pitchRecoilMultiplier() < 1.0F, "Forward grip reduces pitch recoil");
        assertTrue(fwd.yawRecoilMultiplier() < 1.0F, "Forward grip reduces yaw recoil");
        assertTrue(fwd.aimInaccuracyMultiplier() < 1.0F, "Forward grip improves aim stability");
        assertTrue(fwd.adsTimeMultiplier() > 1.0F, "Forward grip trades slightly slower ADS");
        assertTrue(fwd.armFatigueMultiplier() < 1.0F, "Forward grip reduces arm fatigue");

        Map<CalibrationSlot, AttachmentCalibrationData.SlotCalibration> rearward = Map.of(
                CalibrationSlot.GRIP,
                new AttachmentCalibrationData.SlotCalibration(3.0F, 1.0F, 1.0F, "tacz:grip_rk1")
        );
        CalibrationStatModel.StatMultipliers aft = CalibrationStatModel.evaluate(rearward, 1.0);
        assertTrue(aft.adsTimeMultiplier() < 1.0F, "Rearward grip speeds up ADS");
        assertTrue(aft.hipInaccuracyMultiplier() < 1.0F, "Rearward grip tightens hipfire");
        assertTrue(aft.aimMoveSpeedAddend() > 0.0F, "Rearward grip increases aim move speed");
        assertTrue(aft.pitchRecoilMultiplier() > 1.0F, "Rearward grip trades slightly higher recoil");
    }

    @Test
    void arStockExtensionTradesMobilityForControlAndBreath() {
        Map<CalibrationSlot, AttachmentCalibrationData.SlotCalibration> extended = Map.of(
                CalibrationSlot.STOCK,
                new AttachmentCalibrationData.SlotCalibration(2.6F, 1.0F, 1.0F, "tacz:stock_m4ss")
        );
        CalibrationStatModel.StatMultipliers ext = CalibrationStatModel.evaluate(extended, 1.0);
        assertTrue(ext.pitchRecoilMultiplier() < 1.0F);
        assertTrue(ext.holdBreathDurationMultiplier() > 1.0F);
        assertTrue(ext.armFatigueMultiplier() < 1.0F);
        assertTrue(ext.adsTimeMultiplier() > 1.0F);
        assertTrue(ext.aimMoveSpeedAddend() < 0.0F);

        Map<CalibrationSlot, AttachmentCalibrationData.SlotCalibration> collapsed = Map.of(
                CalibrationSlot.STOCK,
                new AttachmentCalibrationData.SlotCalibration(-1.5F, -1.0F, 1.0F, "tacz:stock_m4ss")
        );
        CalibrationStatModel.StatMultipliers col = CalibrationStatModel.evaluate(collapsed, 1.0);
        assertTrue(col.adsTimeMultiplier() < 1.0F);
        assertTrue(col.aimMoveSpeedAddend() > 0.0F);
        assertTrue(col.pitchRecoilMultiplier() > 1.0F);
    }

    @Test
    void scopeForwardVsRearwardTradeoffAndTravelScaling() {
        CalibrationStatModel.StatMultipliers fullTravel = CalibrationStatModel.evaluate(Map.of(
                CalibrationSlot.SCOPE,
                new AttachmentCalibrationData.SlotCalibration(4.0F, 1.0F, 1.0F, "tacz:scope_acog_ta31")
        ), 1.0);
        CalibrationStatModel.StatMultipliers shortTravel = CalibrationStatModel.evaluate(Map.of(
                CalibrationSlot.SCOPE,
                new AttachmentCalibrationData.SlotCalibration(1.2F, 1.0F, 0.35F, "tacz:scope_acog_ta31")
        ), 1.0);

        assertTrue(fullTravel.aimInaccuracyMultiplier() < shortTravel.aimInaccuracyMultiplier());
        assertTrue(fullTravel.holdBreathDurationMultiplier() > shortTravel.holdBreathDurationMultiplier());
        assertTrue(fullTravel.adsTimeMultiplier() > shortTravel.adsTimeMultiplier());

        assertEquals(0.30F, CalibrationStatModel.computeTravelScale(0.5F, 5.0F), 1e-4F);
        assertEquals(1.0F, CalibrationStatModel.computeTravelScale(8.0F, 5.0F), 1e-4F);
    }

    @Test
    void handlesExtremeAndNonFiniteInputsSafely() {
        Map<CalibrationSlot, AttachmentCalibrationData.SlotCalibration> extreme = Map.of(
                CalibrationSlot.GRIP,
                new AttachmentCalibrationData.SlotCalibration(Float.NaN, Float.POSITIVE_INFINITY, Float.NaN, "x"),
                CalibrationSlot.STOCK,
                new AttachmentCalibrationData.SlotCalibration(999.0F, 50.0F, 5.0F, "y"),
                CalibrationSlot.SCOPE,
                new AttachmentCalibrationData.SlotCalibration(-999.0F, -50.0F, 5.0F, "z")
        );
        CalibrationStatModel.StatMultipliers stats = CalibrationStatModel.evaluate(extreme, 2.0);
        assertTrue(Float.isFinite(stats.adsTimeMultiplier()) && stats.adsTimeMultiplier() >= 0.72F && stats.adsTimeMultiplier() <= 1.35F);
        assertTrue(Float.isFinite(stats.pitchRecoilMultiplier()) && stats.pitchRecoilMultiplier() >= 0.72F && stats.pitchRecoilMultiplier() <= 1.35F);
        assertTrue(Float.isFinite(stats.holdBreathDurationMultiplier()) && stats.holdBreathDurationMultiplier() >= 0.75F && stats.holdBreathDurationMultiplier() <= 1.30F);
    }
}
