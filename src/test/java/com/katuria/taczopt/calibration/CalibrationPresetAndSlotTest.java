package com.katuria.taczopt.calibration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.google.gson.Gson;
import com.tacz.guns.api.item.attachment.AttachmentType;
import com.ztweaks.preset.PresetStore;
import java.util.LinkedHashMap;
import org.junit.jupiter.api.Test;

final class CalibrationPresetAndSlotTest {

    @Test
    void slotMappingAndHardClampingWorkCorrectly() {
        assertEquals(CalibrationSlot.GRIP, CalibrationSlot.fromAttachmentType(AttachmentType.GRIP));
        assertEquals(CalibrationSlot.STOCK, CalibrationSlot.fromAttachmentType(AttachmentType.STOCK));
        assertEquals(CalibrationSlot.SCOPE, CalibrationSlot.fromAttachmentType(AttachmentType.SCOPE));
        assertNull(CalibrationSlot.fromAttachmentType(AttachmentType.MUZZLE));
        assertNull(CalibrationSlot.fromAttachmentType(AttachmentType.EXTENDED_MAG));

        assertEquals(CalibrationSlot.GRIP.hardMaxPx(), CalibrationSlot.GRIP.clampHardPx(99.0F), 1e-5F);
        assertEquals(CalibrationSlot.GRIP.hardMinPx(), CalibrationSlot.GRIP.clampHardPx(-99.0F), 1e-5F);
        assertEquals(0.0F, CalibrationSlot.STOCK.clampHardPx(Float.NaN), 1e-5F);
    }

    @Test
    void presetShareCodeIsBackwardCompatibleAndPreservesCalibration() {
        // 1. Legacy JSON without calibration field must decode cleanly
        String legacyJson = "{\"v\":1,\"gun\":\"tacz:m4a1\",\"name\":\"Legacy\",\"attachments\":{\"GRIP\":\"tacz:grip_rk1\"}}";
        PresetStore.Preset legacy = new Gson().fromJson(legacyJson, PresetStore.Preset.class);
        assertNotNull(legacy);
        assertEquals("tacz:m4a1", legacy.gun);
        assertNull(legacy.calibration);

        // 2. New preset with calibration round-trips through share code encode/decode
        PresetStore.Preset calibrated = new PresetStore.Preset();
        calibrated.gun = "tacz:m4a1";
        calibrated.name = "CQB Tuned";
        calibrated.attachments.put("GRIP", "tacz:grip_rk1");
        calibrated.attachments.put("STOCK", "tacz:stock_m4ss");
        calibrated.calibration = new LinkedHashMap<>();
        calibrated.calibration.put("grip", new PresetStore.PresetCalibration(-2.25F, -0.75F, 1.0F, "tacz:grip_rk1"));
        calibrated.calibration.put("stock", new PresetStore.PresetCalibration(2.40F, 0.80F, 0.95F, "tacz:stock_m4ss"));

        String code = PresetStore.encode(calibrated);
        assertNotNull(code);
        PresetStore.Preset decoded = PresetStore.decode(code);
        assertNotNull(decoded.calibration);
        assertEquals(2, decoded.calibration.size());
        assertEquals(-2.25F, decoded.calibration.get("grip").px, 1e-4F);
        assertEquals(0.80F, decoded.calibration.get("stock").norm, 1e-4F);
        assertEquals("tacz:stock_m4ss", decoded.calibration.get("stock").att);
    }
}
