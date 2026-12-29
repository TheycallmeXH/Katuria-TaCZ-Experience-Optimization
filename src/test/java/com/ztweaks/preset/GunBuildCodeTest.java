package com.ztweaks.preset;

import com.google.gson.Gson;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.zip.GZIPOutputStream;

import static org.junit.jupiter.api.Assertions.*;

final class GunBuildCodeTest {

    private static final Pattern KTEO1_FORMAT =
            Pattern.compile("^KTEO1-[A-Za-z0-9_-]+-[0-9A-F]{4}$");

    @Test
    void fullBuildRoundTripsCompactlyWithAllFields() {
        Map<String, String> attachments = new LinkedHashMap<>();
        attachments.put("SCOPE", "tacz:sight_coyote");
        attachments.put("MUZZLE", "tacz:muzzle_silencer_mirage");
        attachments.put("STOCK", "tacz:stock_m4ss");
        attachments.put("GRIP", "tacz:grip_rk1");
        attachments.put("LASER", "tacz:laser_peq15");
        attachments.put("EXTENDED_MAG", "tacz:extended_mag_3");

        Map<String, String> adapters = Map.of("SCOPE", "tacz:scope_riser_high");
        Map<String, String> variants = Map.of("SCOPE", "tacz:deltapoint_rifle");

        Map<String, GunBuildCode.CalibrationData> cal = new LinkedHashMap<>();
        cal.put("grip", new GunBuildCode.CalibrationData(-2.25F, -0.75F, 1.0F, "tacz:grip_rk1"));
        cal.put("stock", new GunBuildCode.CalibrationData(2.40F, 0.80F, 0.95F, "tacz:stock_m4ss"));
        cal.put("scope", new GunBuildCode.CalibrationData(1.50F, 0.30F, 0.85F, "tacz:sight_coyote"));

        GunBuildCode.BuildSpec spec = new GunBuildCode.BuildSpec(
                "tacz:m4a1",
                "CQB Night Raid",
                attachments,
                adapters,
                variants,
                0xFF22EE,
                0x00FF88,
                cal
        );

        String code = GunBuildCode.encode(spec);
        assertNotNull(code);
        assertTrue(KTEO1_FORMAT.matcher(code).matches(), "Code format mismatch: " + code);
        // Must stay compact enough to paste cleanly in Discord / QQ / chat
        assertTrue(code.length() <= 320, "Full 6-slot+metadata code unexpectedly long: " + code.length() + " (" + code + ")");

        GunBuildCode.DecodeResult res = GunBuildCode.decode(code, "tacz:m4a1");
        assertTrue(res.isSuccess(), () -> "Expected OK but got " + res.error() + ": " + res.detail());
        assertEquals(GunBuildCode.SourceFormat.KTEO_V1, res.sourceFormat());
        assertNotNull(res.build());

        GunBuildCode.BuildSpec decoded = res.build();
        assertEquals("tacz:m4a1", decoded.gunId());
        assertEquals("CQB Night Raid", decoded.name());
        assertEquals(attachments, decoded.attachments());
        assertEquals(adapters, decoded.slotAdapters());
        assertEquals(variants, decoded.variants());
        assertEquals(0xFF22EE, decoded.laserColor());
        assertEquals(0x00FF88, decoded.gunLaserColor());
        assertEquals(3, decoded.calibration().size());
        assertEquals(-2.25F, decoded.calibration().get("grip").offsetPx(), 1e-4F);
        assertEquals(-0.75F, decoded.calibration().get("grip").normalized(), 1e-4F);
        assertEquals(1.0F, decoded.calibration().get("grip").travelScale(), 1e-4F);
        assertEquals("tacz:grip_rk1", decoded.calibration().get("grip").attachmentId());
        assertEquals(2.40F, decoded.calibration().get("stock").offsetPx(), 1e-4F);
        assertEquals(0.80F, decoded.calibration().get("stock").normalized(), 1e-4F);
        assertEquals(0.95F, decoded.calibration().get("stock").travelScale(), 1e-4F);
        assertEquals("tacz:stock_m4ss", decoded.calibration().get("stock").attachmentId());
        assertEquals(1.50F, decoded.calibration().get("scope").offsetPx(), 1e-4F);
    }

    @Test
    void standardSixAttachmentCodeFitsInsideMinecraftChatLimit() {
        Map<String, String> attachments = new LinkedHashMap<>();
        attachments.put("SCOPE", "tacz:sight_sro_dot");
        attachments.put("MUZZLE", "tacz:muzzle_brake_pioneer");
        attachments.put("STOCK", "tacz:stock_m4ss");
        attachments.put("GRIP", "tacz:grip_rk1");
        attachments.put("LASER", "tacz:laser_peq15");
        attachments.put("EXTENDED_MAG", "tacz:extended_mag_2");

        Map<String, GunBuildCode.CalibrationData> cal = Map.of(
                "grip", new GunBuildCode.CalibrationData(-1.5F, -0.5F, 1.0F, "tacz:grip_rk1")
        );

        GunBuildCode.BuildSpec spec = new GunBuildCode.BuildSpec(
                "tacz:m4a1", null, attachments, Map.of(), Map.of(), null, null, cal);

        String code = GunBuildCode.encode(spec);
        assertTrue(code.length() <= 256, "Expected <=256 chars for MC chat, got " + code.length() + ": " + code);
    }

    @Test
    void optionalNameAndEmptyAttachmentsRoundTripCleanly() {
        GunBuildCode.BuildSpec stockGun = new GunBuildCode.BuildSpec(
                "tacz:ak47", "   ", Map.of(), Map.of(), Map.of(), null, null, Map.of());
        String code = GunBuildCode.encode(stockGun);
        assertTrue(KTEO1_FORMAT.matcher(code).matches());

        GunBuildCode.DecodeResult res = GunBuildCode.decode(code, "tacz:ak47");
        assertTrue(res.isSuccess());
        assertNull(res.build().name());
        assertTrue(res.build().attachments().isEmpty());
        assertFalse(res.build().hasCalibration());
    }

    @Test
    void detectsChecksumMismatchOnSingleCharMutation() {
        GunBuildCode.BuildSpec spec = new GunBuildCode.BuildSpec(
                "tacz:m4a1", "Test", Map.of("GRIP", "tacz:grip_rk1"),
                Map.of(), Map.of(), null, null, Map.of());
        String code = GunBuildCode.encode(spec);

        // Flip 1 char inside base64 payload
        int mid = code.length() / 2;
        char flipped = code.charAt(mid) == 'A' ? 'B' : 'A';
        String mutatedPayload = code.substring(0, mid) + flipped + code.substring(mid + 1);
        GunBuildCode.DecodeResult r1 = GunBuildCode.decode(mutatedPayload);
        assertEquals(GunBuildCode.ErrorCode.CHECKSUM_MISMATCH, r1.error());
        assertNull(r1.build());

        // Flip 1 hex char in CRC16 suffix
        char last = code.charAt(code.length() - 1);
        char badHex = last == '0' ? '1' : '0';
        String mutatedCrc = code.substring(0, code.length() - 1) + badHex;
        GunBuildCode.DecodeResult r2 = GunBuildCode.decode(mutatedCrc);
        assertEquals(GunBuildCode.ErrorCode.CHECKSUM_MISMATCH, r2.error());
    }

    @Test
    void detectsUnsupportedVersion() {
        GunBuildCode.DecodeResult r2 = GunBuildCode.decode("KTEO2-abcDEF1234-ABCD");
        assertEquals(GunBuildCode.ErrorCode.UNSUPPORTED_VERSION, r2.error());
        assertEquals(2, r2.detectedVersion());

        GunBuildCode.DecodeResult r99 = GunBuildCode.decode("KTEO99-xyz-0000");
        assertEquals(GunBuildCode.ErrorCode.UNSUPPORTED_VERSION, r99.error());
        assertEquals(99, r99.detectedVersion());
    }

    @Test
    void detectsWrongGunWhileKeepingDecodedPreviewBuild() {
        GunBuildCode.BuildSpec spec = new GunBuildCode.BuildSpec(
                "tacz:m4a1", "M4 Build", Map.of("SCOPE", "tacz:sight_coyote"),
                Map.of(), Map.of(), null, null, Map.of());
        String code = GunBuildCode.encode(spec);

        GunBuildCode.DecodeResult mismatch = GunBuildCode.decode(code, "tacz:ak47");
        assertEquals(GunBuildCode.ErrorCode.WRONG_GUN, mismatch.error());
        assertFalse(mismatch.isSuccess());
        assertEquals("tacz:ak47", mismatch.expectedGun());
        assertEquals("tacz:m4a1", mismatch.actualGun());
        // Build is still returned so the UI can preview the mismatched loadout
        assertNotNull(mismatch.build());
        assertEquals("tacz:sight_coyote", mismatch.build().attachments().get("SCOPE"));
    }

    @Test
    void detectsInvalidFormatsGracefully() {
        String[] badInputs = {
                null,
                "",
                "   ",
                "hello world",
                "KTEO1-",
                "KTEO1-not_enough_segments",
                "KTEO1-abc-ZZZZ",
                "ZT-PRESET-1:not-valid-base64***",
                "{\"gun\":\"invalid gun id\",\"attachments\":{}}",
                "{\"not_a_preset\":true}"
        };
        for (String input : badInputs) {
            GunBuildCode.DecodeResult res = GunBuildCode.decode(input);
            assertEquals(GunBuildCode.ErrorCode.INVALID_FORMAT, res.error(),
                    "Expected INVALID_FORMAT for: " + input);
            assertNull(res.build());
        }
    }

    @Test
    void toleratesSurroundingWhitespaceQuotesAndLowercaseChecksum() {
        GunBuildCode.BuildSpec spec = new GunBuildCode.BuildSpec(
                "tacz:m4a1", "Quoted", Map.of("MUZZLE", "tacz:muzzle_silencer_mirage"),
                Map.of(), Map.of(), null, null, Map.of());
        String code = GunBuildCode.encode(spec);
        int dash = code.lastIndexOf('-');
        String lowerCrc = code.substring(0, dash + 1) + code.substring(dash + 1).toLowerCase();

        GunBuildCode.DecodeResult res = GunBuildCode.decode("  \"" + lowerCrc + "\"  ", "tacz:m4a1");
        assertTrue(res.isSuccess());
        assertEquals("Quoted", res.build().name());
    }

    @Test
    void backwardsCompatibleWithLegacyZtPreset1Format() throws Exception {
        PresetStore.Preset legacy = new PresetStore.Preset();
        legacy.v = 1;
        legacy.gun = "tacz:m4a1";
        legacy.name = "Old ZT Share";
        legacy.attachments.put("GRIP", "tacz:grip_rk1");
        legacy.attachments.put("SCOPE", "tacz:sight_coyote");
        legacy.calibration = new LinkedHashMap<>();
        legacy.calibration.put("grip", new PresetStore.PresetCalibration(-1.8F, -0.6F, 0.9F, "tacz:grip_rk1"));

        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (GZIPOutputStream gz = new GZIPOutputStream(bytes)) {
            gz.write(new Gson().toJson(legacy).getBytes(StandardCharsets.UTF_8));
        }
        String legacyCode = "ZT-PRESET-1:" + Base64.getUrlEncoder().withoutPadding()
                .encodeToString(bytes.toByteArray());

        GunBuildCode.DecodeResult res = GunBuildCode.decode(legacyCode, "tacz:m4a1");
        assertTrue(res.isSuccess());
        assertEquals(GunBuildCode.SourceFormat.LEGACY_ZT_PRESET, res.sourceFormat());
        assertEquals("Old ZT Share", res.build().name());
        assertEquals("tacz:grip_rk1", res.build().attachments().get("GRIP"));
        assertEquals(-1.8F, res.build().calibration().get("grip").offsetPx(), 1e-4F);

        // PresetStore.decode must also accept legacy ZT-PRESET-1
        PresetStore.Preset viaStore = PresetStore.decode(legacyCode);
        assertEquals("tacz:m4a1", viaStore.gun);
        assertEquals("Old ZT Share", viaStore.name);
        assertEquals("tacz:sight_coyote", viaStore.attachments.get("SCOPE"));
    }

    @Test
    void backwardsCompatibleWithLegacyRawJsonAndBase64PresetStrings() {
        String rawJson = "{\"v\":1,\"gun\":\"tacz:ak47\",\"name\":\"Raw JSON\",\"attachments\":{\"STOCK\":\"tacz:stock_militech_b5\"}}";

        GunBuildCode.DecodeResult fromJson = GunBuildCode.decode(rawJson, "tacz:ak47");
        assertTrue(fromJson.isSuccess());
        assertEquals(GunBuildCode.SourceFormat.LEGACY_JSON, fromJson.sourceFormat());
        assertEquals("tacz:stock_militech_b5", fromJson.build().attachments().get("STOCK"));

        String plainB64 = Base64.getEncoder().encodeToString(rawJson.getBytes(StandardCharsets.UTF_8));
        GunBuildCode.DecodeResult fromB64 = GunBuildCode.decode(plainB64, "tacz:ak47");
        assertTrue(fromB64.isSuccess());
        assertEquals(GunBuildCode.SourceFormat.LEGACY_BASE64_JSON, fromB64.sourceFormat());
        assertEquals("Raw JSON", fromB64.build().name());
    }

    @Test
    void presetStoreEncodeNowProducesKteo1AndPreservesExtendedMetadata() {
        PresetStore.Preset preset = new PresetStore.Preset();
        preset.gun = "tacz:m4a1";
        preset.name = "Full Preset";
        preset.attachments.put("SCOPE", "tacz:sight_coyote");
        preset.attachments.put("LASER", "tacz:laser_peq15");
        preset.adapters = Map.of("SCOPE", "tacz:scope_riser");
        preset.variants = Map.of("SCOPE", "tacz:coyote_tan");
        preset.laserColor = 0x11EE33;
        preset.gunLaserColor = 0xAA00FF;
        preset.calibration = Map.of("scope", new PresetStore.PresetCalibration(3.2F, 0.64F, 0.9F, "tacz:sight_coyote"));

        String encoded = PresetStore.encode(preset);
        assertNotNull(encoded);
        assertTrue(encoded.startsWith("KTEO1-"), "PresetStore.encode should emit KTEO1 format: " + encoded);

        PresetStore.Preset decoded = PresetStore.decode(encoded);
        assertEquals("tacz:m4a1", decoded.gun);
        assertEquals("Full Preset", decoded.name);
        assertEquals("tacz:scope_riser", decoded.adapters.get("SCOPE"));
        assertEquals("tacz:coyote_tan", decoded.variants.get("SCOPE"));
        assertEquals(0x11EE33, decoded.laserColor);
        assertEquals(0xAA00FF, decoded.gunLaserColor);
        assertEquals(3.2F, decoded.calibration.get("scope").px, 1e-4F);
    }

    @Test
    void clampsOutOfBoundsCalibrationAndMasksLaserColor() {
        GunBuildCode.BuildSpec spec = new GunBuildCode.BuildSpec(
                "tacz:m4a1",
                "Clamped",
                Map.of("GRIP", "tacz:grip_rk1", "STOCK", "tacz:stock_m4ss", "SCOPE", "tacz:sight_coyote"),
                Map.of(),
                Map.of(),
                0xFF123456,
                null,
                Map.of(
                        "grip", new GunBuildCode.CalibrationData(99.0F, -5.0F, 2.0F, null),
                        "stock", new GunBuildCode.CalibrationData(-99.0F, 5.0F, -1.0F, null),
                        "scope", new GunBuildCode.CalibrationData(Float.NaN, 0.0F, 0.5F, null)
                )
        );

        assertEquals(0x123456, spec.laserColor());
        assertEquals(6.5F, spec.calibration().get("grip").offsetPx(), 1e-4F);
        assertEquals(-1.0F, spec.calibration().get("grip").normalized(), 1e-4F);
        assertEquals(1.0F, spec.calibration().get("grip").travelScale(), 1e-4F);
        assertEquals("tacz:grip_rk1", spec.calibration().get("grip").attachmentId());

        assertEquals(-4.0F, spec.calibration().get("stock").offsetPx(), 1e-4F);
        assertEquals(1.0F, spec.calibration().get("stock").normalized(), 1e-4F);
        assertEquals(0.0F, spec.calibration().get("stock").travelScale(), 1e-4F);

        // Zeroed NaN entry must be stripped
        assertFalse(spec.calibration().containsKey("scope"));
    }

    @Test
    void preservesThirdPartyGunPackNamespaces() {
        GunBuildCode.BuildSpec spec = new GunBuildCode.BuildSpec(
                "ccrp:hk416_d10rs",
                "CCRP Spec",
                Map.of("SCOPE", "classicr:sight_eotech_exps3", "GRIP", "tacz:grip_rk1"),
                Map.of("SCOPE", "ccrp:riser_unity"),
                Map.of("SCOPE", "classicr:exps3_tan"),
                0x33FF55,
                null,
                Map.of("grip", new GunBuildCode.CalibrationData(-1.25F, -0.4F, 0.9F, "tacz:grip_rk1"))
        );

        String code = GunBuildCode.encode(spec);
        GunBuildCode.DecodeResult res = GunBuildCode.decode(code, "ccrp:hk416_d10rs");
        assertTrue(res.isSuccess());
        assertEquals("ccrp:hk416_d10rs", res.build().gunId());
        assertEquals("classicr:sight_eotech_exps3", res.build().attachments().get("SCOPE"));
        assertEquals("tacz:grip_rk1", res.build().attachments().get("GRIP"));
        assertEquals("ccrp:riser_unity", res.build().slotAdapters().get("SCOPE"));
        assertEquals("classicr:exps3_tan", res.build().variants().get("SCOPE"));
    }

    @Test
    void looksLikeBuildCodeHeuristicWorks() {
        assertTrue(GunBuildCode.looksLikeBuildCode("KTEO1-abc-1234"));
        assertTrue(GunBuildCode.looksLikeBuildCode("ZT-PRESET-1:H4sIAAAA"));
        assertTrue(GunBuildCode.looksLikeBuildCode("{\"gun\":\"tacz:m4a1\",\"attachments\":{}}"));
        assertFalse(GunBuildCode.looksLikeBuildCode("https://example.com"));
        assertFalse(GunBuildCode.looksLikeBuildCode("hello chat"));
        assertFalse(GunBuildCode.looksLikeBuildCode(""));
        assertFalse(GunBuildCode.looksLikeBuildCode(null));
    }
}
