package com.katuria.taczopt.magcheck;

import java.util.Locale;

/**
 * Pure-Java tiered sound-name matcher for Tactical Magazine Check audio cues.
 * <p>
 * Operates on the lower-cased <b>file name segment</b> of a TaCZ sound {@code ResourceLocation}
 * path (e.g. {@code "m4a1_reload_magout"} from {@code "tacz:m4a1/m4a1_reload_magout"}) so gun
 * folder names never cause false positives.
 * <ul>
 *   <li>Rejects bolt / slide / charging-handle / cover / belt / chamber / mag-drop / shell / eject
 *       sounds for magazine cues.</li>
 *   <li>Tier 3 = crisp authentic cue, Tier 2 = acceptable, Tier 1 = soft fallback only
 *       (e.g. {@code maghit} pre-insert bump that previously hijacked {@code magin} on 103 guns).</li>
 * </ul>
 */
public final class MagCheckSoundMatcher {
    private MagCheckSoundMatcher() {
    }

    /**
     * Returns {@code true} when a sound namespace is a phantom Blockbench marker (un-namespaced
     * marker parsed as {@code minecraft:*}) or empty, which never resolves to a real gun-pack OGG.
     */
    public static boolean isPhantomNamespace(String namespace) {
        return namespace == null || namespace.isEmpty() || "minecraft".equals(namespace);
    }

    /**
     * Extracts the lower-cased file-name segment of a sound path.
     */
    public static String fileName(String path) {
        if (path == null) {
            return "";
        }
        int slash = path.lastIndexOf('/');
        String name = slash >= 0 ? path.substring(slash + 1) : path;
        return name.toLowerCase(Locale.ROOT);
    }

    static boolean hasMagNegativeToken(String name) {
        if (name.contains("bolt")
                || name.contains("slide")
                || name.contains("charge")
                || name.contains("cover")
                || name.contains("belt")
                || name.contains("chamber")
                || name.contains("mag_drop")
                || name.contains("magdrop")
                || name.contains("drop_mag")
                || name.contains("shell")) {
            return true;
        }
        return name.contains("eject") && !name.contains("mag_eject");
    }

    public static int magOutTier(String fileName) {
        String n = fileName == null ? "" : fileName;
        if (n.isEmpty() || hasMagNegativeToken(n)) {
            return 0;
        }
        if (n.contains("magout") || n.contains("mag_out") || n.contains("magoff") || n.contains("mag_off")
                || n.contains("ammoboxout") || n.contains("mag_eject")) {
            return 3;
        }
        if (n.contains("magdown") || n.contains("mag_down") || n.contains("magpull") || n.contains("mag_pull")) {
            return 2;
        }
        if (n.contains("magrelease") || n.contains("mag_release")) {
            return 1;
        }
        return 0;
    }

    public static int magInTier(String fileName) {
        String n = fileName == null ? "" : fileName;
        if (n.isEmpty() || hasMagNegativeToken(n)) {
            return 0;
        }
        if (n.contains("magin") || n.contains("mag_in") || n.contains("ammoboxin") || n.contains("mag_insert")
                || n.contains("maglock") || n.contains("mag_lock") || n.contains("magback") || n.contains("mag_back")) {
            // "maghitwell" contains neither; "magin" safely excludes "maghit"
            return 3;
        }
        if (n.contains("magtap") || n.contains("mag_tap") || n.contains("magslap") || n.contains("mag_slap")) {
            return 2;
        }
        if (n.contains("maghit") || n.contains("mag_hit") || n.contains("magbump") || n.contains("mag_bump")) {
            return 1;
        }
        return 0;
    }

    public static boolean isClothCue(String fileName) {
        String n = fileName == null ? "" : fileName;
        if (n.isEmpty() || n.contains("mag") || hasMagNegativeToken(n)) {
            return false;
        }
        return n.contains("cloth") || n.contains("raise") || n.contains("mvt") || n.contains("rattle")
                || n.contains("grab") || n.contains("shoulder") || n.contains("start") || n.contains("_arm");
    }

    private static boolean hasCoverNegativeToken(String n) {
        return n.contains("bolt") || n.contains("slide") || n.contains("mag");
    }

    public static boolean isCoverOpen(String fileName) {
        String n = fileName == null ? "" : fileName;
        if (n.isEmpty() || hasCoverNegativeToken(n)) {
            return false;
        }
        return n.contains("cover_open") || n.contains("coveropen") || n.contains("reload_open")
                || n.contains("cap_open") || n.contains("lid_open") || n.contains("tray_open");
    }

    public static boolean isCoverClose(String fileName) {
        String n = fileName == null ? "" : fileName;
        if (n.isEmpty() || hasCoverNegativeToken(n)) {
            return false;
        }
        return n.contains("cover_close") || n.contains("coverclose") || n.contains("reload_close")
                || n.contains("cap_close") || n.contains("lid_close") || n.contains("tray_close")
                || n.contains("coverhit");
    }

    /**
     * Workspace-tilt (translucent top magazine) tap cue tier: prefers a soft polymer
     * {@code maghit}/{@code maghitwell}, then {@code magtap}, then any other magazine-in cue.
     */
    public static int workspaceTapTier(String fileName) {
        String n = fileName == null ? "" : fileName;
        if (n.isEmpty() || hasMagNegativeToken(n)) {
            return 0;
        }
        if (n.contains("maghit") || n.contains("mag_hit")) {
            return 3;
        }
        if (n.contains("magtap") || n.contains("mag_tap")) {
            return 2;
        }
        return magInTier(n) > 0 ? 1 : 0;
    }
}
