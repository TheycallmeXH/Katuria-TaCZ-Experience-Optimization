package com.ztweaks.preset;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;

import javax.annotation.Nullable;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.GZIPInputStream;
import java.util.zip.Inflater;

/**
 * Compact, versioned, CRC16-protected Gun Build-Code codec ({@code KTEO1-<base64url(deflate(json))>-<4-hex-CRC16>}).
 *
 * <p>Pure Java (zero Minecraft/Forge/TaCZ client imports) for fast headless unit testing and server-safe reuse.
 * Encodes:
 * <ul>
 *   <li>Target gun ID ({@code tacz:m4a1}) and optional build name</li>
 *   <li>All 6 TaCZ attachment slots ({@code SCOPE, MUZZLE, STOCK, GRIP, LASER, EXTENDED_MAG})</li>
 *   <li>TaCZ 1.2.0 slot adapters &amp; attachment variants (when present)</li>
 *   <li>Custom laser attachment color &amp; gun built-in laser color (when present)</li>
 *   <li>KTEO experimental rail / AR-stock calibration offsets ({@code grip, stock, scope})</li>
 * </ul>
 *
 * <p>Also provides 100% backwards-compatible decoding for legacy {@code ZT-PRESET-1:} strings,
 * raw {@link PresetStore.Preset} JSON, and plain Base64 / Base64URL preset strings.</p>
 */
public final class GunBuildCode {

    public static final String PREFIX = "KTEO";
    public static final int CURRENT_VERSION = 1;
    public static final String CURRENT_PREFIX = PREFIX + CURRENT_VERSION + "-";
    public static final String LEGACY_ZT_PREFIX = "ZT-PRESET-1:";

    private static final int MAX_DECOMPRESSED_BYTES = 32 * 1024;
    private static final int MAX_NAME_LENGTH = 64;
    private static final float CAL_ZERO_EPS = 1.0E-4F;

    /** Canonical attachment slot ordering matching TaCZ AttachmentType enum names. */
    public static final List<String> CANONICAL_SLOTS = List.of(
            "SCOPE", "MUZZLE", "STOCK", "GRIP", "LASER", "EXTENDED_MAG"
    );

    /** Canonical calibration slot keys matching CalibrationSlot#nbtKey(). */
    public static final List<String> CANONICAL_CAL_SLOTS = List.of("grip", "stock", "scope");

    private static final Pattern KTEO_PATTERN =
            Pattern.compile("^KTEO(\\d+)-([A-Za-z0-9_-]+)-([0-9A-Fa-f]{4})$");
    private static final Pattern KTEO_HEADER_PATTERN =
            Pattern.compile("^KTEO(\\d+)-(.*)$");
    private static final Pattern RESOURCE_LOCATION_PATTERN =
            Pattern.compile("^[a-z0-9_.-]+:[a-z0-9_./-]+$");

    private static final Gson COMPACT_GSON = new GsonBuilder().disableHtmlEscaping().create();

    private GunBuildCode() {
    }

    // ------------------------------------------------------------------ Public Types

    public enum ErrorCode {
        OK,
        INVALID_FORMAT,
        CHECKSUM_MISMATCH,
        UNSUPPORTED_VERSION,
        WRONG_GUN
    }

    public enum SourceFormat {
        KTEO_V1,
        LEGACY_ZT_PRESET,
        LEGACY_JSON,
        LEGACY_BASE64_JSON
    }

    /**
     * Per-slot experimental rail / AR-stock calibration payload.
     */
    public record CalibrationData(
            float offsetPx,
            float normalized,
            float travelScale,
            @Nullable String attachmentId
    ) {
        public boolean isNonZero() {
            return Math.abs(offsetPx) > CAL_ZERO_EPS || Math.abs(normalized) > CAL_ZERO_EPS;
        }
    }

    /**
     * Canonical, immutable representation of a decoded or to-be-encoded gun build.
     */
    public record BuildSpec(
            String gunId,
            @Nullable String name,
            Map<String, String> attachments,
            Map<String, String> slotAdapters,
            Map<String, String> variants,
            @Nullable Integer laserColor,
            @Nullable Integer gunLaserColor,
            Map<String, CalibrationData> calibration
    ) {
        public BuildSpec {
            if (!isValidResourceLocation(gunId)) {
                throw new IllegalArgumentException("Invalid gunId: " + gunId);
            }
            name = sanitizeName(name);
            attachments = Collections.unmodifiableMap(sanitizeSlotMap(attachments));
            slotAdapters = Collections.unmodifiableMap(sanitizeSlotMap(slotAdapters));
            variants = Collections.unmodifiableMap(sanitizeSlotMap(variants));
            laserColor = laserColor == null ? null : (laserColor & 0xFFFFFF);
            gunLaserColor = gunLaserColor == null ? null : (gunLaserColor & 0xFFFFFF);
            calibration = Collections.unmodifiableMap(sanitizeCalibrationMap(calibration, attachments));
        }

        public boolean hasCalibration() {
            return !calibration.isEmpty();
        }

        public boolean hasAdapters() {
            return !slotAdapters.isEmpty();
        }

        public boolean hasVariants() {
            return !variants.isEmpty();
        }

        public boolean hasLaserColor() {
            return laserColor != null || gunLaserColor != null;
        }

        /** Converts this build spec into a {@link PresetStore.Preset} for disk persistence &amp; UI planning. */
        public PresetStore.Preset toPreset() {
            PresetStore.Preset preset = new PresetStore.Preset();
            preset.v = CURRENT_VERSION;
            preset.gun = gunId;
            preset.name = name != null ? name : "";
            preset.attachments = new LinkedHashMap<>(attachments);
            preset.adapters = slotAdapters.isEmpty() ? null : new LinkedHashMap<>(slotAdapters);
            preset.variants = variants.isEmpty() ? null : new LinkedHashMap<>(variants);
            preset.laserColor = laserColor;
            preset.gunLaserColor = gunLaserColor;
            if (!calibration.isEmpty()) {
                Map<String, PresetStore.PresetCalibration> cal = new LinkedHashMap<>();
                for (Map.Entry<String, CalibrationData> e : calibration.entrySet()) {
                    CalibrationData d = e.getValue();
                    cal.put(e.getKey(), new PresetStore.PresetCalibration(
                            d.offsetPx(), d.normalized(), d.travelScale(), d.attachmentId()));
                }
                preset.calibration = cal;
            }
            return preset;
        }

        /** Converts a {@link PresetStore.Preset} into a normalized {@link BuildSpec}. */
        public static BuildSpec fromPreset(PresetStore.Preset preset) {
            if (preset == null) {
                throw new IllegalArgumentException("Preset cannot be null");
            }
            Map<String, CalibrationData> cal = new LinkedHashMap<>();
            if (preset.calibration != null) {
                for (Map.Entry<String, PresetStore.PresetCalibration> e : preset.calibration.entrySet()) {
                    PresetStore.PresetCalibration pc = e.getValue();
                    if (pc != null) {
                        cal.put(e.getKey(), new CalibrationData(pc.px, pc.norm, pc.travel, pc.att));
                    }
                }
            }
            return new BuildSpec(
                    preset.gun,
                    preset.name,
                    preset.attachments != null ? preset.attachments : Map.of(),
                    preset.adapters != null ? preset.adapters : Map.of(),
                    preset.variants != null ? preset.variants : Map.of(),
                    preset.laserColor,
                    preset.gunLaserColor,
                    cal
            );
        }
    }

    /**
     * Structured result of decoding a build code, with friendly error diagnostics.
     * Note: on {@link ErrorCode#WRONG_GUN}, {@link #build()} is still populated so the UI can show
     * the target gun and attachment preview alongside the mismatch warning.
     */
    public record DecodeResult(
            ErrorCode error,
            @Nullable BuildSpec build,
            @Nullable SourceFormat sourceFormat,
            @Nullable String expectedGun,
            @Nullable String actualGun,
            @Nullable Integer detectedVersion,
            @Nullable String detail
    ) {
        public boolean isSuccess() {
            return error == ErrorCode.OK && build != null;
        }

        public String errorLangKey() {
            return switch (error) {
                case OK -> "";
                case INVALID_FORMAT -> "gui.z_tweaks.refit.buildcode.err.invalid_format";
                case CHECKSUM_MISMATCH -> "gui.z_tweaks.refit.buildcode.err.checksum_mismatch";
                case UNSUPPORTED_VERSION -> "gui.z_tweaks.refit.buildcode.err.unsupported_version";
                case WRONG_GUN -> "gui.z_tweaks.refit.buildcode.err.wrong_gun";
            };
        }

        static DecodeResult ok(BuildSpec build, SourceFormat format) {
            return new DecodeResult(ErrorCode.OK, build, format, build.gunId(), build.gunId(), CURRENT_VERSION, null);
        }

        static DecodeResult wrongGun(BuildSpec build, SourceFormat format, String expectedGun) {
            return new DecodeResult(ErrorCode.WRONG_GUN, build, format, expectedGun, build.gunId(), CURRENT_VERSION,
                    "Expected gun " + expectedGun + " but code is for " + build.gunId());
        }

        static DecodeResult invalid(String detail) {
            return new DecodeResult(ErrorCode.INVALID_FORMAT, null, null, null, null, null, detail);
        }

        static DecodeResult checksumMismatch(String expectedHex, String actualHex) {
            return new DecodeResult(ErrorCode.CHECKSUM_MISMATCH, null, SourceFormat.KTEO_V1, null, null,
                    CURRENT_VERSION, "CRC16 mismatch: expected " + expectedHex + ", got " + actualHex);
        }

        static DecodeResult unsupportedVersion(int version) {
            return new DecodeResult(ErrorCode.UNSUPPORTED_VERSION, null, null, null, null, version,
                    "Unsupported build code version: v" + version);
        }
    }

    // ------------------------------------------------------------------ Wire JSON POJOs

    private static final class WirePayload {
        String g;
        String n;
        Map<String, String> a;
        Map<String, String> ad;
        Map<String, String> vr;
        Integer lc;
        Integer glc;
        Map<String, JsonElement> c;
    }

    // ------------------------------------------------------------------ Encode

    /**
     * Encodes a {@link BuildSpec} into {@code KTEO1-<base64url(deflate(compact-json))>-<4-hex-CRC16>}.
     */
    public static String encode(BuildSpec spec) {
        if (spec == null) {
            throw new IllegalArgumentException("BuildSpec cannot be null");
        }
        WirePayload wire = toWire(spec);
        String json = COMPACT_GSON.toJson(wire);
        byte[] compressed = deflate(json.getBytes(StandardCharsets.UTF_8));
        String payload = Base64.getUrlEncoder().withoutPadding().encodeToString(compressed);
        String body = CURRENT_PREFIX + payload;
        String crcHex = formatCrc16(crc16(body.getBytes(StandardCharsets.US_ASCII)));
        return body + "-" + crcHex;
    }

    /** Convenience encoder for {@link PresetStore.Preset}. */
    public static String encodePreset(PresetStore.Preset preset) {
        return encode(BuildSpec.fromPreset(preset));
    }

    // ------------------------------------------------------------------ Decode

    /** Decodes any supported build code (KTEO1 or legacy formats) without gun filtering. */
    public static DecodeResult decode(@Nullable String input) {
        return decode(input, null);
    }

    /**
     * Decodes any supported build code and optionally validates that its gun ID matches {@code expectedGunId}.
     * Supports:
     * <ol>
     *   <li>{@code KTEO1-<base64url(deflate(compact-json))>-<4-hex-CRC16>}</li>
     *   <li>Legacy {@code ZT-PRESET-1:<base64url(gzip(json))>}</li>
     *   <li>Legacy raw {@link PresetStore.Preset} JSON</li>
     *   <li>Legacy plain Base64 / Base64URL JSON (or GZIP-JSON)</li>
     * </ol>
     */
    public static DecodeResult decode(@Nullable String input, @Nullable String expectedGunId) {
        if (input == null) {
            return DecodeResult.invalid("input is null");
        }
        String trimmed = stripWrappingQuotes(input.trim());
        if (trimmed.isEmpty()) {
            return DecodeResult.invalid("input is empty");
        }

        String normalizedExpected = expectedGunId == null || expectedGunId.isBlank() ? null : expectedGunId.trim();

        // 1. KTEO versioned share code
        if (trimmed.regionMatches(true, 0, PREFIX, 0, PREFIX.length())) {
            return decodeKteo(trimmed, normalizedExpected);
        }

        // 2. Legacy ZT-PRESET-1: format
        if (trimmed.startsWith(LEGACY_ZT_PREFIX)) {
            return decodeLegacyZtPreset(trimmed, normalizedExpected);
        }

        // 3. Legacy raw JSON
        if (trimmed.startsWith("{") && trimmed.endsWith("}")) {
            return decodeLegacyJson(trimmed, SourceFormat.LEGACY_JSON, normalizedExpected);
        }

        // 4. Legacy raw Base64 / Base64URL (JSON or GZIP-JSON)
        DecodeResult b64Result = tryDecodeLegacyBase64(trimmed, normalizedExpected);
        if (b64Result != null) {
            return b64Result;
        }

        return DecodeResult.invalid("unrecognized build code format");
    }

    /** Quick heuristic for UI clipboard auto-detection (avoids flagging random chat text). */
    public static boolean looksLikeBuildCode(@Nullable String text) {
        if (text == null) {
            return false;
        }
        String trimmed = stripWrappingQuotes(text.trim());
        if (trimmed.isEmpty()) {
            return false;
        }
        if (KTEO_HEADER_PATTERN.matcher(trimmed).matches()) {
            return true;
        }
        if (trimmed.startsWith(LEGACY_ZT_PREFIX)) {
            return true;
        }
        if (trimmed.startsWith("{") && trimmed.endsWith("}") && trimmed.contains("\"gun\"")) {
            return true;
        }
        return false;
    }

    // ------------------------------------------------------------------ Internal Decoders

    private static DecodeResult decodeKteo(String raw, @Nullable String expectedGunId) {
        // Normalize prefix case ("kteo1-" -> "KTEO1-") while preserving payload case
        String normalized = PREFIX + raw.substring(PREFIX.length());

        Matcher headerMatcher = KTEO_HEADER_PATTERN.matcher(normalized);
        if (!headerMatcher.matches()) {
            return DecodeResult.invalid("malformed KTEO header");
        }
        int version;
        try {
            version = Integer.parseInt(headerMatcher.group(1));
        } catch (NumberFormatException e) {
            return DecodeResult.invalid("invalid KTEO version number");
        }
        if (version != CURRENT_VERSION) {
            return DecodeResult.unsupportedVersion(version);
        }

        Matcher fullMatcher = KTEO_PATTERN.matcher(normalized);
        if (!fullMatcher.matches()) {
            return DecodeResult.invalid("malformed KTEO1 payload or checksum segment");
        }

        String payload = fullMatcher.group(2);
        String suppliedCrc = fullMatcher.group(3).toUpperCase(Locale.ROOT);
        String body = CURRENT_PREFIX + payload;
        String computedCrc = formatCrc16(crc16(body.getBytes(StandardCharsets.US_ASCII)));
        if (!computedCrc.equals(suppliedCrc)) {
            return DecodeResult.checksumMismatch(computedCrc, suppliedCrc);
        }

        byte[] compressed;
        try {
            compressed = Base64.getUrlDecoder().decode(payload);
        } catch (IllegalArgumentException e) {
            return DecodeResult.invalid("invalid base64url payload");
        }

        byte[] jsonBytes;
        try {
            jsonBytes = inflate(compressed);
        } catch (IOException | DataFormatException e) {
            return DecodeResult.invalid("corrupt deflate stream: " + e.getMessage());
        }

        String json = new String(jsonBytes, StandardCharsets.UTF_8);
        return parseWireJson(json, SourceFormat.KTEO_V1, expectedGunId);
    }

    private static DecodeResult decodeLegacyZtPreset(String raw, @Nullable String expectedGunId) {
        String encoded = raw.substring(LEGACY_ZT_PREFIX.length()).trim();
        if (encoded.isEmpty()) {
            return DecodeResult.invalid("empty legacy ZT-PRESET-1 payload");
        }
        byte[] gzipped;
        try {
            gzipped = Base64.getUrlDecoder().decode(encoded);
        } catch (IllegalArgumentException e) {
            return DecodeResult.invalid("invalid base64url in legacy ZT-PRESET-1");
        }
        String json;
        try {
            json = new String(gunzip(gzipped), StandardCharsets.UTF_8);
        } catch (IOException e) {
            return DecodeResult.invalid("corrupt gzip stream in legacy ZT-PRESET-1");
        }
        return decodeLegacyJson(json, SourceFormat.LEGACY_ZT_PRESET, expectedGunId);
    }

    @Nullable
    private static DecodeResult tryDecodeLegacyBase64(String raw, @Nullable String expectedGunId) {
        if (raw.length() < 16 || raw.contains(" ") || raw.contains("\n") || raw.contains("\r")) {
            return null;
        }
        byte[] decoded = null;
        try {
            decoded = Base64.getUrlDecoder().decode(raw);
        } catch (IllegalArgumentException ignored) {
            try {
                decoded = Base64.getDecoder().decode(raw);
            } catch (IllegalArgumentException ignored2) {
                return null;
            }
        }
        if (decoded == null || decoded.length < 2) {
            return null;
        }
        String json;
        try {
            if ((decoded[0] & 0xFF) == 0x1F && (decoded[1] & 0xFF) == 0x8B) {
                json = new String(gunzip(decoded), StandardCharsets.UTF_8);
            } else {
                json = new String(decoded, StandardCharsets.UTF_8).trim();
                if (!json.startsWith("{") || !json.endsWith("}")) {
                    return null;
                }
            }
        } catch (IOException e) {
            return null;
        }
        DecodeResult result = decodeLegacyJson(json, SourceFormat.LEGACY_BASE64_JSON, expectedGunId);
        return result.error() == ErrorCode.INVALID_FORMAT ? null : result;
    }

    private static DecodeResult decodeLegacyJson(String json, SourceFormat format, @Nullable String expectedGunId) {
        JsonObject obj;
        try {
            JsonElement parsed = JsonParser.parseString(json);
            if (!parsed.isJsonObject()) {
                return DecodeResult.invalid("legacy JSON root is not an object");
            }
            obj = parsed.getAsJsonObject();
        } catch (JsonParseException e) {
            return DecodeResult.invalid("malformed legacy JSON");
        }

        // Also accept compact wire JSON if pasted raw
        if (!obj.has("gun") && obj.has("g")) {
            return parseWireJson(json, format, expectedGunId);
        }

        PresetStore.Preset preset;
        try {
            preset = COMPACT_GSON.fromJson(obj, PresetStore.Preset.class);
        } catch (JsonParseException e) {
            return DecodeResult.invalid("failed to parse legacy preset JSON");
        }
        if (preset == null || !isValidResourceLocation(preset.gun)) {
            return DecodeResult.invalid("missing or invalid gun ID in legacy preset");
        }
        if (preset.attachments == null) {
            return DecodeResult.invalid("missing attachments map in legacy preset");
        }

        try {
            BuildSpec spec = BuildSpec.fromPreset(preset);
            return checkGunMatch(spec, format, expectedGunId);
        } catch (IllegalArgumentException e) {
            return DecodeResult.invalid(e.getMessage());
        }
    }

    private static DecodeResult parseWireJson(String json, SourceFormat format, @Nullable String expectedGunId) {
        WirePayload wire;
        try {
            JsonElement root = JsonParser.parseString(json);
            if (!root.isJsonObject()) {
                return DecodeResult.invalid("wire JSON root is not an object");
            }
            wire = COMPACT_GSON.fromJson(root, WirePayload.class);
        } catch (JsonParseException e) {
            return DecodeResult.invalid("malformed wire JSON");
        }
        if (wire == null) {
            return DecodeResult.invalid("missing wire payload");
        }
        String gunId = fromWireId(wire.g);
        if (!isValidResourceLocation(gunId)) {
            return DecodeResult.invalid("missing or invalid gun ID");
        }

        Map<String, String> attachments = expandSlotMap(wire.a);
        if (attachments == null) {
            return DecodeResult.invalid("invalid attachment entry");
        }
        Map<String, String> adapters = expandSlotMap(wire.ad);
        if (adapters == null) {
            return DecodeResult.invalid("invalid slot adapter entry");
        }
        Map<String, String> variants = expandSlotMap(wire.vr);
        if (variants == null) {
            return DecodeResult.invalid("invalid variant entry");
        }

        Map<String, CalibrationData> calibration = new LinkedHashMap<>();
        if (wire.c != null) {
            for (Map.Entry<String, JsonElement> entry : wire.c.entrySet()) {
                String canonicalCal = canonicalCalSlot(entry.getKey());
                JsonElement el = entry.getValue();
                if (canonicalCal == null || el == null || el.isJsonNull()) {
                    return DecodeResult.invalid("invalid calibration slot: " + entry.getKey());
                }
                float px;
                float norm;
                float travel;
                String attId = null;
                try {
                    if (el.isJsonArray()) {
                        JsonArray arr = el.getAsJsonArray();
                        if (arr.size() < 3) {
                            return DecodeResult.invalid("calibration array too short");
                        }
                        px = arr.get(0).getAsFloat();
                        norm = arr.get(1).getAsFloat();
                        travel = arr.get(2).getAsFloat();
                        if (arr.size() >= 4 && !arr.get(3).isJsonNull()) {
                            attId = fromWireId(arr.get(3).getAsString());
                        }
                    } else if (el.isJsonObject()) {
                        JsonObject co = el.getAsJsonObject();
                        px = co.has("p") ? co.get("p").getAsFloat() : 0.0F;
                        norm = co.has("n") ? co.get("n").getAsFloat() : 0.0F;
                        travel = co.has("t") ? co.get("t").getAsFloat() : 0.0F;
                        if (co.has("a") && !co.get("a").isJsonNull()) {
                            attId = fromWireId(co.get("a").getAsString());
                        }
                    } else {
                        return DecodeResult.invalid("unsupported calibration element");
                    }
                } catch (RuntimeException e) {
                    return DecodeResult.invalid("malformed calibration value");
                }
                if (attId == null || attId.isBlank()) {
                    attId = attachments.get(calSlotToAttachmentSlot(canonicalCal));
                }
                if (attId != null && !attId.isBlank() && !isValidResourceLocation(attId)) {
                    return DecodeResult.invalid("invalid calibration attachment ID: " + attId);
                }
                calibration.put(canonicalCal, clampCalibration(canonicalCal, px, norm, travel, attId));
            }
        }

        try {
            BuildSpec spec = new BuildSpec(
                    gunId,
                    wire.n,
                    attachments,
                    adapters,
                    variants,
                    wire.lc,
                    wire.glc,
                    calibration
            );
            return checkGunMatch(spec, format, expectedGunId);
        } catch (IllegalArgumentException e) {
            return DecodeResult.invalid(e.getMessage());
        }
    }

    private static DecodeResult checkGunMatch(BuildSpec spec, SourceFormat format, @Nullable String expectedGunId) {
        if (expectedGunId != null && !expectedGunId.equals(spec.gunId())) {
            return DecodeResult.wrongGun(spec, format, expectedGunId);
        }
        return DecodeResult.ok(spec, format);
    }

    // ------------------------------------------------------------------ Wire Mapping Helpers

    private static WirePayload toWire(BuildSpec spec) {
        WirePayload wire = new WirePayload();
        wire.g = toWireId(spec.gunId());
        if (spec.name() != null && !spec.name().isEmpty()) {
            wire.n = spec.name();
        }
        if (!spec.attachments().isEmpty()) {
            wire.a = compactSlotMap(spec.attachments());
        }
        if (!spec.slotAdapters().isEmpty()) {
            wire.ad = compactSlotMap(spec.slotAdapters());
        }
        if (!spec.variants().isEmpty()) {
            wire.vr = compactSlotMap(spec.variants());
        }
        wire.lc = spec.laserColor();
        wire.glc = spec.gunLaserColor();
        if (!spec.calibration().isEmpty()) {
            Map<String, JsonElement> calMap = new LinkedHashMap<>();
            for (String calKey : CANONICAL_CAL_SLOTS) {
                CalibrationData cd = spec.calibration().get(calKey);
                if (cd == null || !cd.isNonZero()) {
                    continue;
                }
                JsonArray arr = new JsonArray();
                arr.add(compactFloat(cd.offsetPx()));
                arr.add(compactFloat(cd.normalized()));
                arr.add(compactFloat(cd.travelScale()));
                String slotAtt = spec.attachments().get(calSlotToAttachmentSlot(calKey));
                if (cd.attachmentId() != null && !cd.attachmentId().equals(slotAtt)) {
                    arr.add(toWireId(cd.attachmentId()));
                }
                calMap.put(compactCalSlot(calKey), arr);
            }
            if (!calMap.isEmpty()) {
                wire.c = calMap;
            }
        }
        return wire;
    }

    private static JsonPrimitive compactFloat(float value) {
        float rounded = round4(value);
        int asInt = Math.round(rounded);
        if (Math.abs(rounded - asInt) < 1.0E-5F) {
            return new JsonPrimitive(asInt);
        }
        return new JsonPrimitive(rounded);
    }

    private static String toWireId(String id) {
        if (id != null && id.startsWith("tacz:")) {
            return id.substring(5);
        }
        return id;
    }

    @Nullable
    private static String fromWireId(@Nullable String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        return trimmed.indexOf(':') >= 0 ? trimmed : "tacz:" + trimmed;
    }

    private static Map<String, String> compactSlotMap(Map<String, String> canonicalMap) {
        Map<String, String> out = new LinkedHashMap<>();
        for (String slot : CANONICAL_SLOTS) {
            String value = canonicalMap.get(slot);
            if (value != null) {
                out.put(compactSlot(slot), toWireId(value));
            }
        }
        return out;
    }

    @Nullable
    private static Map<String, String> expandSlotMap(@Nullable Map<String, String> raw) {
        Map<String, String> out = new LinkedHashMap<>();
        if (raw == null || raw.isEmpty()) {
            return out;
        }
        for (Map.Entry<String, String> entry : raw.entrySet()) {
            String slot = canonicalSlot(entry.getKey());
            String id = fromWireId(entry.getValue());
            if (slot == null || !isValidResourceLocation(id)) {
                return null;
            }
            out.put(slot, id);
        }
        return out;
    }

    private static Map<String, String> sanitizeSlotMap(@Nullable Map<String, String> input) {
        Map<String, String> tmp = new LinkedHashMap<>();
        if (input != null) {
            for (Map.Entry<String, String> entry : input.entrySet()) {
                String slot = canonicalSlot(entry.getKey());
                String val = entry.getValue();
                if (slot != null && isValidResourceLocation(val)) {
                    tmp.put(slot, val.trim());
                }
            }
        }
        Map<String, String> ordered = new LinkedHashMap<>();
        for (String slot : CANONICAL_SLOTS) {
            if (tmp.containsKey(slot)) {
                ordered.put(slot, tmp.get(slot));
            }
        }
        return ordered;
    }

    private static Map<String, CalibrationData> sanitizeCalibrationMap(
            @Nullable Map<String, CalibrationData> input,
            Map<String, String> attachments
    ) {
        Map<String, CalibrationData> tmp = new LinkedHashMap<>();
        if (input != null) {
            for (Map.Entry<String, CalibrationData> entry : input.entrySet()) {
                String calKey = canonicalCalSlot(entry.getKey());
                CalibrationData cd = entry.getValue();
                if (calKey == null || cd == null) {
                    continue;
                }
                String attId = cd.attachmentId();
                if (attId == null || attId.isBlank()) {
                    attId = attachments.get(calSlotToAttachmentSlot(calKey));
                }
                if (attId != null && !isValidResourceLocation(attId)) {
                    attId = null;
                }
                CalibrationData clamped = clampCalibration(calKey, cd.offsetPx(), cd.normalized(), cd.travelScale(), attId);
                if (clamped.isNonZero()) {
                    tmp.put(calKey, clamped);
                }
            }
        }
        Map<String, CalibrationData> ordered = new LinkedHashMap<>();
        for (String calKey : CANONICAL_CAL_SLOTS) {
            if (tmp.containsKey(calKey)) {
                ordered.put(calKey, tmp.get(calKey));
            }
        }
        return ordered;
    }

    private static CalibrationData clampCalibration(
            String calKey,
            float px,
            float norm,
            float travel,
            @Nullable String attId
    ) {
        float minPx;
        float maxPx;
        switch (calKey) {
            case "grip" -> {
                minPx = -6.5F;
                maxPx = 6.5F;
            }
            case "stock" -> {
                minPx = -4.0F;
                maxPx = 7.0F;
            }
            case "scope" -> {
                minPx = -9.0F;
                maxPx = 9.0F;
            }
            default -> {
                minPx = -6.5F;
                maxPx = 6.5F;
            }
        }
        float safePx = Float.isFinite(px) ? Math.max(minPx, Math.min(maxPx, px)) : 0.0F;
        float safeNorm = Float.isFinite(norm) ? Math.max(-1.0F, Math.min(1.0F, norm)) : 0.0F;
        float safeTravel = Float.isFinite(travel) ? Math.max(0.0F, Math.min(1.0F, travel)) : 0.0F;
        return new CalibrationData(safePx, safeNorm, safeTravel, attId == null || attId.isBlank() ? null : attId.trim());
    }

    @Nullable
    private static String canonicalSlot(@Nullable String key) {
        if (key == null || key.isBlank()) {
            return null;
        }
        return switch (key.trim().toUpperCase(Locale.ROOT)) {
            case "S", "SCOPE" -> "SCOPE";
            case "M", "MUZZLE" -> "MUZZLE";
            case "K", "STOCK" -> "STOCK";
            case "G", "GRIP" -> "GRIP";
            case "L", "LASER" -> "LASER";
            case "E", "EXTENDED_MAG" -> "EXTENDED_MAG";
            default -> null;
        };
    }

    private static String compactSlot(String canonicalSlot) {
        return switch (canonicalSlot) {
            case "SCOPE" -> "s";
            case "MUZZLE" -> "m";
            case "STOCK" -> "k";
            case "GRIP" -> "g";
            case "LASER" -> "l";
            case "EXTENDED_MAG" -> "e";
            default -> canonicalSlot.toLowerCase(Locale.ROOT);
        };
    }

    @Nullable
    private static String canonicalCalSlot(@Nullable String key) {
        if (key == null || key.isBlank()) {
            return null;
        }
        return switch (key.trim().toLowerCase(Locale.ROOT)) {
            case "g", "grip" -> "grip";
            case "k", "stock" -> "stock";
            case "s", "scope" -> "scope";
            default -> null;
        };
    }

    private static String compactCalSlot(String canonicalCalKey) {
        return switch (canonicalCalKey) {
            case "grip" -> "g";
            case "stock" -> "k";
            case "scope" -> "s";
            default -> canonicalCalKey;
        };
    }

    private static String calSlotToAttachmentSlot(String canonicalCalKey) {
        return switch (canonicalCalKey) {
            case "grip" -> "GRIP";
            case "stock" -> "STOCK";
            case "scope" -> "SCOPE";
            default -> "";
        };
    }

    @Nullable
    private static String sanitizeName(@Nullable String name) {
        if (name == null) {
            return null;
        }
        String cleaned = name.replaceAll("[\\x00-\\x1F\\x7F]", "").trim();
        if (cleaned.isEmpty()) {
            return null;
        }
        return cleaned.length() > MAX_NAME_LENGTH ? cleaned.substring(0, MAX_NAME_LENGTH) : cleaned;
    }

    private static String stripWrappingQuotes(String s) {
        if (s.length() >= 2) {
            char first = s.charAt(0);
            char last = s.charAt(s.length() - 1);
            if ((first == '"' && last == '"') || (first == '\'' && last == '\'') || (first == '`' && last == '`')) {
                return s.substring(1, s.length() - 1).trim();
            }
        }
        return s;
    }

    public static boolean isValidResourceLocation(@Nullable String value) {
        return value != null && RESOURCE_LOCATION_PATTERN.matcher(value.trim()).matches();
    }

    private static float round4(float value) {
        if (!Float.isFinite(value)) {
            return 0.0F;
        }
        return Math.round(value * 10000.0F) / 10000.0F;
    }

    // ------------------------------------------------------------------ Compression & Checksum

    /**
     * CRC-16/CCITT-FALSE (polynomial {@code 0x1021}, initial value {@code 0xFFFF}).
     */
    public static int crc16(byte[] data) {
        int crc = 0xFFFF;
        for (byte b : data) {
            crc ^= (b & 0xFF) << 8;
            for (int bit = 0; bit < 8; bit++) {
                if ((crc & 0x8000) != 0) {
                    crc = ((crc << 1) ^ 0x1021) & 0xFFFF;
                } else {
                    crc = (crc << 1) & 0xFFFF;
                }
            }
        }
        return crc & 0xFFFF;
    }

    private static String formatCrc16(int crc) {
        return String.format(Locale.ROOT, "%04X", crc & 0xFFFF);
    }

    private static byte[] deflate(byte[] input) {
        Deflater deflater = new Deflater(Deflater.BEST_COMPRESSION, true);
        try {
            deflater.setInput(input);
            deflater.finish();
            ByteArrayOutputStream out = new ByteArrayOutputStream(Math.max(32, input.length));
            byte[] buffer = new byte[512];
            while (!deflater.finished()) {
                int count = deflater.deflate(buffer);
                if (count == 0 && deflater.needsInput()) {
                    break;
                }
                out.write(buffer, 0, count);
            }
            return out.toByteArray();
        } finally {
            deflater.end();
        }
    }

    private static byte[] inflate(byte[] input) throws IOException, DataFormatException {
        Inflater inflater = new Inflater(true);
        try {
            inflater.setInput(input);
            ByteArrayOutputStream out = new ByteArrayOutputStream(Math.max(64, input.length * 2));
            byte[] buffer = new byte[512];
            int total = 0;
            while (!inflater.finished()) {
                int count = inflater.inflate(buffer);
                if (count == 0) {
                    if (inflater.needsInput() || inflater.needsDictionary()) {
                        throw new DataFormatException("truncated deflate stream");
                    }
                    break;
                }
                total += count;
                if (total > MAX_DECOMPRESSED_BYTES) {
                    throw new IOException("decompressed payload exceeds limit");
                }
                out.write(buffer, 0, count);
            }
            if (!inflater.finished()) {
                throw new DataFormatException("incomplete deflate stream");
            }
            return out.toByteArray();
        } finally {
            inflater.end();
        }
    }

    private static byte[] gunzip(byte[] input) throws IOException {
        try (GZIPInputStream gzip = new GZIPInputStream(new ByteArrayInputStream(input))) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[512];
            int total = 0;
            int read;
            while ((read = gzip.read(buffer)) != -1) {
                total += read;
                if (total > MAX_DECOMPRESSED_BYTES) {
                    throw new IOException("decompressed legacy payload exceeds limit");
                }
                out.write(buffer, 0, read);
            }
            return out.toByteArray();
        }
    }
}
