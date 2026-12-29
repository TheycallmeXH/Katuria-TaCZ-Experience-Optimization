package com.katuria.taczopt.magcheck;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import javax.annotation.Nullable;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Loads and resolves {@link MagCheckProfile} entries from
 * {@code assets/katuria_tacz_opt/magcheck/mag_check_profiles.json}.
 * <p>
 * Pure Java with Gson only, so resolution and pack coverage are directly unit-testable.
 */
public final class MagCheckProfileRegistry {
    public static final String RESOURCE_PATH = "/assets/katuria_tacz_opt/magcheck/mag_check_profiles.json";

    private final Map<String, MagCheckProfile> families;
    private final Map<String, String> exactGunFamilies;
    private final Set<String> skipExactGuns;
    private final List<String> skipKeywords;
    private final List<KeywordRule> familyKeywordRules;
    private final Map<String, String> gunTypeDefaults;

    private record KeywordRule(String keyword, String familyId) {
    }

    private MagCheckProfileRegistry(
            Map<String, MagCheckProfile> families,
            Map<String, String> exactGunFamilies,
            Set<String> skipExactGuns,
            List<String> skipKeywords,
            List<KeywordRule> familyKeywordRules,
            Map<String, String> gunTypeDefaults
    ) {
        this.families = Collections.unmodifiableMap(families);
        this.exactGunFamilies = Collections.unmodifiableMap(exactGunFamilies);
        this.skipExactGuns = Collections.unmodifiableSet(skipExactGuns);
        this.skipKeywords = Collections.unmodifiableList(skipKeywords);
        this.familyKeywordRules = Collections.unmodifiableList(familyKeywordRules);
        this.gunTypeDefaults = Collections.unmodifiableMap(gunTypeDefaults);
    }

    public static MagCheckProfileRegistry loadBundled() {
        try (InputStream stream = MagCheckProfileRegistry.class.getResourceAsStream(RESOURCE_PATH)) {
            if (stream != null) {
                return loadFromReader(new InputStreamReader(stream, StandardCharsets.UTF_8));
            }
        } catch (Exception ignored) {
        }
        return createFallback();
    }

    public static MagCheckProfileRegistry loadFromReader(Reader reader) {
        JsonObject root = JsonParser.parseReader(reader).getAsJsonObject();

        Map<String, MagCheckProfile> families = new HashMap<>();
        families.put("default", MagCheckProfile.DEFAULT_PROFILE);
        families.put("skip", MagCheckProfile.SKIP_PROFILE);

        if (root.has("families") && root.get("families").isJsonObject()) {
            JsonObject famObj = root.getAsJsonObject("families");
            for (Map.Entry<String, JsonElement> entry : famObj.entrySet()) {
                if (!entry.getValue().isJsonObject()) {
                    continue;
                }
                String id = entry.getKey().toLowerCase(Locale.ROOT);
                families.put(id, parseProfile(id, entry.getValue().getAsJsonObject()));
            }
        }

        Map<String, String> exactGunFamilies = new HashMap<>();
        if (root.has("exact_guns") && root.get("exact_guns").isJsonObject()) {
            for (Map.Entry<String, JsonElement> entry : root.getAsJsonObject("exact_guns").entrySet()) {
                if (entry.getValue().isJsonPrimitive()) {
                    exactGunFamilies.put(
                            entry.getKey().toLowerCase(Locale.ROOT),
                            entry.getValue().getAsString().toLowerCase(Locale.ROOT)
                    );
                }
            }
        }

        Set<String> skipExact = new HashSet<>();
        if (root.has("skip_exact_guns") && root.get("skip_exact_guns").isJsonArray()) {
            for (JsonElement el : root.getAsJsonArray("skip_exact_guns")) {
                if (el.isJsonPrimitive()) {
                    skipExact.add(el.getAsString().toLowerCase(Locale.ROOT));
                }
            }
        }

        List<String> skipKw = new ArrayList<>();
        if (root.has("skip_keywords") && root.get("skip_keywords").isJsonArray()) {
            for (JsonElement el : root.getAsJsonArray("skip_keywords")) {
                if (el.isJsonPrimitive()) {
                    String kw = el.getAsString().toLowerCase(Locale.ROOT).trim();
                    if (!kw.isEmpty()) {
                        skipKw.add(kw);
                    }
                }
            }
        }

        List<KeywordRule> kwRules = new ArrayList<>();
        if (root.has("keyword_rules") && root.get("keyword_rules").isJsonArray()) {
            for (JsonElement el : root.getAsJsonArray("keyword_rules")) {
                if (!el.isJsonObject()) {
                    continue;
                }
                JsonObject rule = el.getAsJsonObject();
                String fam = getString(rule, "family", "ar_straight").toLowerCase(Locale.ROOT);
                if (rule.has("keywords") && rule.get("keywords").isJsonArray()) {
                    for (JsonElement k : rule.getAsJsonArray("keywords")) {
                        if (k.isJsonPrimitive()) {
                            String kw = k.getAsString().toLowerCase(Locale.ROOT).trim();
                            if (!kw.isEmpty()) {
                                kwRules.add(new KeywordRule(kw, fam));
                            }
                        }
                    }
                }
            }
        }

        Map<String, String> typeDefaults = new HashMap<>();
        if (root.has("gun_type_defaults") && root.get("gun_type_defaults").isJsonObject()) {
            for (Map.Entry<String, JsonElement> entry : root.getAsJsonObject("gun_type_defaults").entrySet()) {
                if (entry.getValue().isJsonPrimitive()) {
                    typeDefaults.put(
                            entry.getKey().toLowerCase(Locale.ROOT),
                            entry.getValue().getAsString().toLowerCase(Locale.ROOT)
                    );
                }
            }
        }

        return new MagCheckProfileRegistry(
                families,
                exactGunFamilies,
                skipExact,
                skipKw,
                kwRules,
                typeDefaults
        );
    }

    public static MagCheckProfileRegistry createFallback() {
        Map<String, MagCheckProfile> families = new HashMap<>();
        families.put("default", MagCheckProfile.DEFAULT_PROFILE);
        families.put("ar_straight", MagCheckProfile.DEFAULT_PROFILE);
        families.put("skip", MagCheckProfile.SKIP_PROFILE);
        return new MagCheckProfileRegistry(
                families,
                Map.of(),
                Set.of("tacz:rpg7", "tacz:m320", "tacz:m870", "tacz:db_short", "tacz:db_long", "tacz:springfield1873"),
                List.of("rpg", "m320", "m79", "revolver", "m870", "db_short", "db_long", "m1866", "springfield"),
                List.of(),
                Map.of()
        );
    }

    /**
     * Resolves the best {@link MagCheckProfile} for a firearm.
     *
     * @param gunId           Full TaCZ gun ID (e.g. {@code "tacz:ak47"}).
     * @param gunType         TaCZ gun type string (e.g. {@code "rifle"}, {@code "pistol"}, {@code "shotgun"}).
     * @param magazineFed     True if TaCZ gun reload feed type is detachable magazine (false for fuel/inventory/internal tube).
     * @param extendedMagLvl  Installed extended mag level ({@code 0..3}).
     * @param drumLike        True if the active magazine bone/attachment is a drum magazine.
     */
    public MagCheckProfile resolve(
            @Nullable String gunId,
            @Nullable String gunType,
            boolean magazineFed,
            int extendedMagLvl,
            boolean drumLike
    ) {
        if (!magazineFed) {
            return MagCheckProfile.SKIP_PROFILE;
        }
        String normId = gunId == null ? "" : gunId.trim().toLowerCase(Locale.ROOT);
        String normPath = extractPath(normId);
        String normType = gunType == null ? "" : gunType.trim().toLowerCase(Locale.ROOT);

        // 1. Exact gun skip
        if (!normId.isEmpty() && skipExactGuns.contains(normId)) {
            return MagCheckProfile.SKIP_PROFILE;
        }

        // 2. Exact gun override (takes priority over broad skip keywords so magazine-fed shotguns like Saiga-12 / AA-12 work!)
        if (!normId.isEmpty()) {
            String exactFam = exactGunFamilies.get(normId);
            if (exactFam != null) {
                if ("skip".equals(exactFam)) {
                    return MagCheckProfile.SKIP_PROFILE;
                }
                MagCheckProfile p = families.getOrDefault(exactFam, MagCheckProfile.DEFAULT_PROFILE);
                return p.withExtendedMagTuning(extendedMagLvl, drumLike);
            }
        }

        // 3. Skip keyword check on gun path
        if (!normPath.isEmpty()) {
            for (String kw : skipKeywords) {
                if (matchesTokenOrSubstring(normPath, kw)) {
                    return MagCheckProfile.SKIP_PROFILE;
                }
            }
        }

        // 4. Family keyword rules on gun path
        if (!normPath.isEmpty()) {
            for (KeywordRule rule : familyKeywordRules) {
                if (matchesTokenOrSubstring(normPath, rule.keyword())) {
                    MagCheckProfile p = families.get(rule.familyId());
                    if (p != null) {
                        return p.withExtendedMagTuning(extendedMagLvl, drumLike);
                    }
                }
            }
        }

        // 5. Fallback by gun type
        if (!normType.isEmpty()) {
            String typeFam = gunTypeDefaults.get(normType);
            if (typeFam != null) {
                if ("skip".equals(typeFam)) {
                    return MagCheckProfile.SKIP_PROFILE;
                }
                MagCheckProfile p = families.get(typeFam);
                if (p != null) {
                    return p.withExtendedMagTuning(extendedMagLvl, drumLike);
                }
            }
        }

        return families.getOrDefault("ar_straight", MagCheckProfile.DEFAULT_PROFILE)
                .withExtendedMagTuning(extendedMagLvl, drumLike);
    }

    public Set<String> getFamilyIds() {
        return families.keySet();
    }

    /**
     * Returns the raw family profile by id (e.g. {@code "lmg_mag"}), or {@link MagCheckProfile#DEFAULT_PROFILE}.
     */
    public MagCheckProfile getFamily(@Nullable String familyId) {
        if (familyId == null) {
            return MagCheckProfile.DEFAULT_PROFILE;
        }
        return families.getOrDefault(familyId.toLowerCase(Locale.ROOT), MagCheckProfile.DEFAULT_PROFILE);
    }

    private static String extractPath(String gunId) {
        int colon = gunId.indexOf(':');
        return colon >= 0 && colon + 1 < gunId.length() ? gunId.substring(colon + 1) : gunId;
    }

    private static boolean matchesTokenOrSubstring(String path, String keyword) {
        if (keyword.startsWith("=")) {
            return path.equals(keyword.substring(1));
        }
        return path.contains(keyword);
    }

    private static MagCheckProfile parseProfile(String id, JsonObject obj) {
        boolean skip = getBoolean(obj, "skip", false);
        MagCheckProfile.CheckMode defaultMode = switch (id) {
            case "lmg_box" -> MagCheckProfile.CheckMode.TOP_COVER_PEEK;
            case "p90_top" -> MagCheckProfile.CheckMode.WORKSPACE_TILT;
            default -> MagCheckProfile.CheckMode.DETACH_WRIST_TURN;
        };
        MagCheckProfile.CheckMode checkMode = MagCheckProfile.CheckMode.parseOrDefault(
                getString(obj, "check_mode", defaultMode.name()),
                defaultMode
        );
        float peakFrac = getFloat(obj, "extract_peak_fraction", MagCheckProfile.AUTO_DETECT_PEAK);
        float extractSec = getFloat(obj, "extract_duration_sec", 0.44F);
        float inspectSec = getFloat(obj, "inspect_duration_sec", 0.80F);
        float reseatSec = getFloat(obj, "reseat_duration_sec", 0.50F);
        float[] magOffset = getVec3(obj, "mag_inspect_offset", new float[]{0.055F, 0.105F, 0.068F});
        float[] magRot = getVec3(obj, "mag_inspect_rot_deg", new float[]{30.0F, -30.0F, 22.0F});
        float[] gunCant = getVec3(obj, "gun_counter_cant_deg", new float[]{-6.0F, -5.0F, -8.0F});
        float[] gunOffset = getVec3(obj, "gun_inspect_offset", new float[]{-0.025F, 0.022F, 0.016F});
        float[] slapImp = getVec3(obj, "slap_impulse", new float[]{0.0F, 0.028F, 0.0F});
        float[] slapKick = getVec3(obj, "slap_gun_kick_deg", new float[]{-2.8F, 0.5F, -1.9F});
        float[] hudOffset = getVec3(obj, "hud_anchor_offset", new float[]{0.0F, -0.06F, 0.0F});
        float glanceScale = getFloat(obj, "glance_scale", 1.0F);
        List<String> magBones = getStringList(obj, "mag_bone_hints", MagCheckProfile.DEFAULT_MAG_BONES);
        return new MagCheckProfile(
                id,
                checkMode,
                skip,
                peakFrac,
                Math.max(0.15F, extractSec),
                Math.max(0.20F, inspectSec),
                Math.max(0.18F, reseatSec),
                magOffset,
                magRot,
                gunCant,
                gunOffset,
                slapImp,
                slapKick,
                hudOffset,
                Math.max(0.0F, Math.min(1.5F, glanceScale)),
                magBones
        );
    }

    private static boolean getBoolean(JsonObject obj, String key, boolean def) {
        return obj.has(key) && obj.get(key).isJsonPrimitive() ? obj.get(key).getAsBoolean() : def;
    }

    private static float getFloat(JsonObject obj, String key, float def) {
        return obj.has(key) && obj.get(key).isJsonPrimitive() ? obj.get(key).getAsFloat() : def;
    }

    private static String getString(JsonObject obj, String key, String def) {
        return obj.has(key) && obj.get(key).isJsonPrimitive() ? obj.get(key).getAsString() : def;
    }

    private static float[] getVec3(JsonObject obj, String key, float[] def) {
        if (!obj.has(key) || !obj.get(key).isJsonArray()) {
            return def.clone();
        }
        JsonArray arr = obj.getAsJsonArray(key);
        if (arr.size() < 3) {
            return def.clone();
        }
        return new float[]{
                arr.get(0).getAsFloat(),
                arr.get(1).getAsFloat(),
                arr.get(2).getAsFloat()
        };
    }

    private static List<String> getStringList(JsonObject obj, String key, List<String> def) {
        if (!obj.has(key) || !obj.get(key).isJsonArray()) {
            return def;
        }
        List<String> out = new ArrayList<>();
        for (JsonElement el : obj.getAsJsonArray(key)) {
            if (el.isJsonPrimitive()) {
                String s = el.getAsString().trim();
                if (!s.isEmpty()) {
                    out.add(s);
                }
            }
        }
        return out.isEmpty() ? def : Collections.unmodifiableList(out);
    }
}
