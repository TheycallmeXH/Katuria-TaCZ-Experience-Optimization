package com.katuria.taczopt.muzzle;

import com.tacz.guns.client.model.BedrockAttachmentModel;
import com.tacz.guns.client.model.BedrockGunModel;
import com.tacz.guns.client.model.FunctionalBedrockPart;
import com.tacz.guns.client.model.bedrock.BedrockPart;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * Resolves renderable muzzle geometry parts on TaCZ {@link BedrockGunModel} and
 * {@link BedrockAttachmentModel} instances, with bounded LRU caching for both positive and
 * negative hits.
 * <p>
 * Rules enforced:
 * <ul>
 *   <li>Equipped {@code AttachmentType.MUZZLE} models are preferred; their renderable geometry
 *       parts (excluding utility/functional bones) are cached separately.</li>
 *   <li>When NO muzzle attachment is equipped, built-in muzzle/barrel parts are located by
 *       strict priority ({@code muzzle_default} &gt; dedicated muzzle parts &gt; barrel parts),
 *       explicitly excluding positioning/helper bones ({@code muzzle_flash}, {@code muzzle_pos},
 *       {@code refit_muzzle_view}, {@code bullet_in_barrel}, etc.).</li>
 *   <li>Every resolved part MUST contain actual renderable {@code BedrockCube} geometry; empty
 *       bones or models without a reliable muzzle part cache a negative hit and skip cleanly.</li>
 * </ul>
 */
public final class MuzzlePartLocator {
    public static final int DEFAULT_CACHE_CAPACITY = 128;
    private static final int MAX_DEPTH = 64;
    private static final int MAX_BONES = 4096;

    private static final BoundedPartCache<ModelIdentityKey, List<ResolvedTarget>> GUN_BUILT_IN_CACHE =
            new BoundedPartCache<>(DEFAULT_CACHE_CAPACITY);
    private static final BoundedPartCache<ModelIdentityKey, List<BedrockPart>> ATTACHMENT_CACHE =
            new BoundedPartCache<>(DEFAULT_CACHE_CAPACITY);
    private static final BoundedPartCache<AdapterNodeKey, ResolvedTarget> ADAPTER_CACHE =
            new BoundedPartCache<>(DEFAULT_CACHE_CAPACITY);
    private static final BoundedPartCache<ModelIdentityKey, List<BedrockPart>> MOUNT_CACHE =
            new BoundedPartCache<>(DEFAULT_CACHE_CAPACITY);

    private MuzzlePartLocator() {
    }

    /**
     * A resolved built-in muzzle/barrel part along with its ancestor transform path from root
     * down to {@code part.getParent()} (excluding {@code part} itself).
     */
    public record ResolvedTarget(List<BedrockPart> ancestorPath, BedrockPart targetPart) {
    }

    /**
     * Resolves built-in muzzle/barrel parts for a gun model (used ONLY when no muzzle attachment
     * is equipped). Returns an empty list on negative hit.
     */
    public static List<ResolvedTarget> resolveBuiltInMuzzleParts(BedrockGunModel gunModel) {
        if (gunModel == null) {
            return Collections.emptyList();
        }
        ModelIdentityKey key = new ModelIdentityKey(gunModel);
        if (GUN_BUILT_IN_CACHE.containsKey(key)) {
            List<ResolvedTarget> cached = GUN_BUILT_IN_CACHE.get(key);
            return cached != null ? cached : Collections.emptyList();
        }

        List<ResolvedTarget> resolved = scanGunModelForBuiltInMuzzle(gunModel.getShouldRender());
        if (resolved.isEmpty()) {
            GUN_BUILT_IN_CACHE.putNegative(key);
            return Collections.emptyList();
        }
        List<ResolvedTarget> immutable = Collections.unmodifiableList(resolved);
        GUN_BUILT_IN_CACHE.putPositive(key, immutable);
        return immutable;
    }

    /**
     * Resolves renderable root parts for an equipped {@code AttachmentType.MUZZLE} attachment model.
     * Returns an empty list on negative hit.
     */
    public static List<BedrockPart> resolveMuzzleAttachmentParts(BedrockAttachmentModel attachmentModel) {
        if (attachmentModel == null) {
            return Collections.emptyList();
        }
        ModelIdentityKey key = new ModelIdentityKey(attachmentModel);
        if (ATTACHMENT_CACHE.containsKey(key)) {
            List<BedrockPart> cached = ATTACHMENT_CACHE.get(key);
            return cached != null ? cached : Collections.emptyList();
        }

        List<BedrockPart> roots = attachmentModel.getShouldRender();
        if (!safeHierarchy(roots)) {
            ATTACHMENT_CACHE.putNegative(key);
            return Collections.emptyList();
        }

        List<BedrockPart> renderable = new ArrayList<>();
        for (BedrockPart root : roots) {
            if (root != null && hasRenderableGeometry(root, true)) {
                renderable.add(root);
            }
        }
        if (renderable.isEmpty()) {
            ATTACHMENT_CACHE.putNegative(key);
            return Collections.emptyList();
        }
        List<BedrockPart> immutable = Collections.unmodifiableList(renderable);
        ATTACHMENT_CACHE.putPositive(key, immutable);
        return immutable;
    }

    /**
     * Resolves an adapter-based muzzle attachment node (e.g. display JSON {@code "adapter": "jail_break"}
     * with no standalone {@code BedrockAttachmentModel}) inside the gun model's bone hierarchy.
     * Returns {@code null} on negative hit.
     */
    public static ResolvedTarget resolveAdapterMuzzleTarget(BedrockGunModel gunModel, String adapterNodeName) {
        if (gunModel == null || adapterNodeName == null || adapterNodeName.isEmpty()) {
            return null;
        }
        AdapterNodeKey key = new AdapterNodeKey(gunModel, adapterNodeName);
        if (ADAPTER_CACHE.containsKey(key)) {
            return ADAPTER_CACHE.get(key);
        }

        ResolvedTarget resolved = scanAdapter(gunModel.getNode("attachment_adapter"), adapterNodeName);
        ADAPTER_CACHE.putPositive(key, resolved);
        return resolved;
    }

    static ResolvedTarget scanAdapter(BedrockPart container, String name) {
        // TaCZ's attachmentAdapterNodeRender only toggles direct children. A global lookup
        // could accidentally select "gun" or any other unrelated bone from a malformed pack.
        if (container == null || name == null) return null;
        for (BedrockPart child : container.children) {
            if (child == null || !name.equals(child.name)) continue;
            if (!safeHierarchy(List.of(child)) || !hasRenderableGeometry(child, true)) return null;
            List<BedrockPart> path = transformPath(container);
            return path.isEmpty() ? null : new ResolvedTarget(path, child);
        }
        return null;
    }

    /** Cache live bone references, not their current matrices. Animation still updates every frame. */
    static List<BedrockPart> muzzleMountPath(BedrockGunModel model) {
        ModelIdentityKey key = new ModelIdentityKey(model);
        List<BedrockPart> path = MOUNT_CACHE.get(key);
        if (path == null) {
            path = transformPath(model.getNode("muzzle_pos"));
            MOUNT_CACHE.putPositive(key, path);
        }
        return path;
    }

    private static List<BedrockPart> transformPath(BedrockPart node) {
        List<BedrockPart> path = new ArrayList<>();
        while (node != null) {
            if (path.size() >= MAX_DEPTH) return List.of();
            path.add(node);
            node = node.getParent();
        }
        Collections.reverse(path);
        return List.copyOf(path);
    }

    /**
     * Clears positive and negative part-resolution caches (resource reload, logout, unload).
     */
    public static void clearCaches() {
        GUN_BUILT_IN_CACHE.clear();
        ATTACHMENT_CACHE.clear();
        ADAPTER_CACHE.clear();
        MOUNT_CACHE.clear();
    }

    // Validate only on cache misses. The draw path replays these same subtrees recursively.
    private static boolean safeHierarchy(List<BedrockPart> roots) {
        if (roots == null || roots.isEmpty()) return false;
        var seen = new IdentityHashMap<BedrockPart, Boolean>();
        for (BedrockPart root : roots) {
            if (!checkBone(root, seen, 0)) return false;
        }
        return true;
    }

    private static boolean checkBone(BedrockPart bone, IdentityHashMap<BedrockPart, Boolean> seen, int depth) {
        if (bone == null || depth >= MAX_DEPTH || seen.size() >= MAX_BONES
                || seen.put(bone, Boolean.TRUE) != null) return false;
        for (BedrockPart child : bone.children) {
            if (!checkBone(child, seen, depth + 1)) return false;
        }
        return true;
    }

    static List<ResolvedTarget> scanGunModelForBuiltInMuzzle(List<BedrockPart> roots) {
        if (!safeHierarchy(roots)) {
            return Collections.emptyList();
        }

        int bestTier = Integer.MAX_VALUE;
        List<ResolvedTarget> bestMatches = new ArrayList<>();
        List<BedrockPart> pathStack = new ArrayList<>();

        for (BedrockPart root : roots) {
            bestTier = collectBuiltInCandidates(root, pathStack, bestTier, Integer.MAX_VALUE, bestMatches);
        }
        // A misnamed wrapper containing the entire gun is never a reliable muzzle.
        if (bestMatches.isEmpty()) return List.of();
        for (BedrockPart root : roots) {
            if (hasOtherGeometry(root, bestMatches)) return bestMatches;
        }
        return List.of();
    }

    private static boolean hasOtherGeometry(BedrockPart part, List<ResolvedTarget> targets) {
        if (isExcludedSubtreeName(part.name)) return false;
        for (ResolvedTarget target : targets) {
            if (target.targetPart() == part) return false;
        }
        if (!part.cubes.isEmpty() && !isExcludedPartName(part.name)) return true;
        for (BedrockPart child : part.children) {
            if (hasOtherGeometry(child, targets)) return true;
        }
        return false;
    }

    private static int collectBuiltInCandidates(
            BedrockPart part,
            List<BedrockPart> ancestorStack,
            int bestTier,
            int ancestorTier,
            List<ResolvedTarget> bestMatches
    ) {
        if (part == null) {
            return bestTier;
        }
        if (isExcludedSubtreeName(part.name)) {
            return bestTier;
        }

        int tier = classifyBuiltInPartTier(part.name);
        if (tier > 0 && tier <= bestTier && tier < ancestorTier && hasRenderableGeometry(part, false)) {
            if (tier < bestTier) {
                bestTier = tier;
                bestMatches.clear();
            }
            bestMatches.add(new ResolvedTarget(List.copyOf(ancestorStack), part));
            // The renderer draws an entire subtree. Nested barrels must not be emitted
            // again, but a more precise child such as muzzle_default still takes priority.
            if (tier == 1) return bestTier;
            ancestorTier = tier;
        }

        if (part.children != null && !part.children.isEmpty()) {
            ancestorStack.add(part);
            for (BedrockPart child : part.children) {
                bestTier = collectBuiltInCandidates(child, ancestorStack, bestTier, ancestorTier, bestMatches);
            }
            ancestorStack.remove(ancestorStack.size() - 1);
        }
        return bestTier;
    }

    /**
     * Returns {@code true} if {@code part} or any non-excluded descendant contains at least one
     * renderable {@code BedrockCube}.
     */
    static boolean hasRenderableGeometry(BedrockPart part, boolean isAttachmentModel) {
        if (part == null) {
            return false;
        }
        if (isAttachmentModel ? isExcludedAttachmentPartName(part.name) : isExcludedPartName(part.name)) {
            return false;
        }
        if (isBlockedFunctionalPart(part)) {
            return false;
        }
        if (part.cubes != null && !part.cubes.isEmpty()) {
            return true;
        }
        if (part.children != null) {
            for (BedrockPart child : part.children) {
                if (hasRenderableGeometry(child, isAttachmentModel)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Returns {@code true} when {@code part} is a {@link FunctionalBedrockPart} with an active
     * custom {@code functionalRenderer} callback (e.g. {@code muzzle_pos}, {@code muzzle_flash},
     * {@code lefthand_pos}, {@code shell}, {@code TextShowRender}) that must NOT be rendered as
     * heated muzzle geometry.
     * <p>
     * CRITICAL: In TaCZ, {@code BedrockAnimatedModel.loadNewModel} / {@code loadLegacyModel}
     * instantiates EVERY bone in both {@code BedrockGunModel} and {@code BedrockAttachmentModel}
     * as {@code new FunctionalBedrockPart(null, name)}. Plain geometry bones have
     * {@code functionalRenderer == null} and MUST be allowed!
     */
    static boolean isBlockedFunctionalPart(BedrockPart part) {
        if (!(part instanceof FunctionalBedrockPart functional)) {
            return false;
        }
        return isBlockedFunctionalPart(true, functional.functionalRenderer != null, part.name);
    }

    /**
     * Pure-Java predicate backing {@link #isBlockedFunctionalPart(BedrockPart)} for unit testing.
     */
    public static boolean isBlockedFunctionalPart(
            boolean isFunctionalPart,
            boolean hasFunctionalRenderer,
            String name
    ) {
        if (!isFunctionalPart || !hasFunctionalRenderer) {
            return false;
        }
        return !isAllowedFunctionalBuiltIn(name);
    }

    /**
     * In TaCZ {@code BedrockGunModel}, {@code muzzle_default} is wrapped in a
     * {@code FunctionalBedrockPart} whose functional renderer toggles {@code visible} via
     * {@code checkShowMuzzle} and returns {@code null} (meaning its own cubes render normally).
     */
    public static boolean isAllowedFunctionalBuiltIn(String name) {
        if (name == null) {
            return false;
        }
        String lower = name.toLowerCase(Locale.ROOT).trim();
        return lower.equals("muzzle_default")
                || lower.equals("default_muzzle")
                || lower.equals("defaultmuzzle")
                || lower.equals("muzzle_standard");
    }

    /**
     * Pure-Java classifier for built-in gun model part names.
     *
     * @return priority tier ({@code 1} = standard {@code muzzle_default}, {@code 2} = dedicated
     *         built-in muzzle/brake/suppressor part, {@code 3} = barrel part), or {@code 0} if
     *         not a reliable muzzle/barrel geometry node.
     */
    public static int classifyBuiltInPartTier(String rawName) {
        if (rawName == null || rawName.isEmpty()) {
            return 0;
        }
        String name = rawName.toLowerCase(Locale.ROOT).trim();
        if (name.isEmpty() || isExcludedPartName(name)) {
            return 0;
        }

        // Tier 1: TaCZ canonical built-in muzzle node
        if (name.equals("muzzle_default")
                || name.equals("default_muzzle")
                || name.equals("defaultmuzzle")
                || name.equals("muzzle_standard")) {
            return 1;
        }

        // Tier 2: Dedicated built-in muzzle / flash hider / compensator / brake / integrated suppressor
        if (name.equals("muzzle")
                || name.equals("muzzle_tip")
                || name.equals("muzzle_end")
                || name.equals("muzzle_brake")
                || name.equals("flash_hider")
                || name.equals("flashhider")
                || name.equals("compensator")
                || name.equals("suppressor")
                || name.equals("silencer")
                || name.equals("integrated_suppressor")
                || name.equals("integrated_silencer")
                || name.startsWith("muzzle_brake_")
                || name.startsWith("muzzle_default_")
                || name.endsWith("_muzzle")
                || name.endsWith("_silencer")
                || name.endsWith("_suppressor")
                || name.endsWith("_brake")
                || name.endsWith("_compensator")
                || name.endsWith("_flash_hider")) {
            return 2;
        }

        // Tier 3: Built-in barrel parts (e.g. barrel, barrels, barrel_default, gun_barrel, barrel2..4)
        if (name.equals("barrel")
                || name.equals("barrels")
                || name.equals("barrel_default")
                || name.equals("barrel_tip")
                || name.equals("barrel_end")
                || name.equals("barrel_front")
                || name.equals("barrel_outer")
                || name.equals("outer_barrel")
                || name.equals("front_barrel")
                || name.equals("gun_barrel")
                || name.equals("gunbarrel")
                || isNumberedBarrel(name)) {
            return 3;
        }

        return 0;
    }

    private static boolean isNumberedBarrel(String name) {
        if (!name.startsWith("barrel")) {
            return false;
        }
        String suffix = name.substring("barrel".length());
        if (suffix.startsWith("_")) {
            suffix = suffix.substring(1);
        }
        if (suffix.isEmpty()) {
            return false;
        }
        for (int i = 0; i < suffix.length(); i++) {
            if (!Character.isDigit(suffix.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    /**
     * Pure-Java exclusion predicate for subtrees that should never be descended when scanning a
     * gun model for built-in muzzle parts.
     * <p>
     * IMPORTANT: Must NOT exclude compound gun-wrapper bones such as {@code gun_and_righthand},
     * {@code gun_rh}, {@code lh_and_gun}, or {@code left_and_gun} which wrap the entire gun body
     * and {@code muzzle_default} in ~75% of TaCZ gun models (including M4A1, M16, AWP, MP7, P90).
     */
    public static boolean isExcludedSubtreeName(String rawName) {
        if (rawName == null) {
            return false;
        }
        String name = rawName.toLowerCase(Locale.ROOT).trim();
        if (name.isEmpty()) {
            return false;
        }
        return name.equals("lefthand")
                || name.equals("righthand")
                || name.equals("lefthand_pos")
                || name.equals("righthand_pos")
                || name.equals("hand_pos")
                || name.equals("camera")
                || name.equals("view")
                || name.equals("views")
                || name.equals("positioning")
                || name.equals("positioning2")
                || name.equals("attachment_adapter")
                || name.equals("magazine")
                || name.equals("mag_standard")
                || name.equals("additional_magazine")
                || name.equals("extend_magazine")
                || name.startsWith("mag_extended")
                || name.contains("muzzle_flash")
                || name.contains("muzzle_pos")
                || name.contains("muzzle_view")
                || name.contains("muzzle_smoke")
                || name.contains("muzzle_particle")
                || name.contains("bullet_in_barrel")
                || name.contains("bullet_in_mag")
                || name.contains("bullet_chain")
                || name.contains("refit_")
                || name.contains("laser_beam")
                || name.contains("rangefinder")
                || name.contains("scope_pos")
                || name.equals("shell")
                || name.startsWith("shell")
                || name.endsWith("_pos")
                || name.endsWith("_view")
                || name.endsWith("_locator")
                || name.endsWith("_anchor");
    }

    /**
     * Pure-Java exclusion predicate for non-geometry positioning, functional, ammo, sight, or
     * refit camera bones on gun models (prevents matching these nodes as muzzle geometry).
     */
    public static boolean isExcludedPartName(String rawName) {
        if (rawName == null) {
            return false;
        }
        String name = rawName.toLowerCase(Locale.ROOT).trim();
        if (name.isEmpty()) {
            return false;
        }
        return isExcludedSubtreeName(name)
                || name.contains("muzzle_point")
                || name.contains("muzzle_locator")
                || name.contains("muzzle_anchor")
                || name.contains("sight")
                || name.contains("hand_pos");
    }

    /**
     * Pure-Java classifier identifying bayonets and other non-heating attachments mounted in
     * {@code AttachmentType.MUZZLE}.
     * <p>
     * In TaCZ, bayonets (e.g. {@code bayonet_6h3}, {@code bayonet_m9}, {@code oem_m1897_bayonet})
     * occupy the {@code MUZZLE} slot, declare {@code show_muzzle: true} (leaving the gun's built-in
     * muzzle visible), and/or define {@code melee} data. They must NEVER glow red; instead, the
     * gun's visible built-in muzzle/barrel should glow normally.
     */
    public static boolean isBayonetOrNonHeatingAttachment(
            String attachmentIdPath,
            boolean showMuzzle,
            boolean hasMeleeData
    ) {
        if (showMuzzle || hasMeleeData) {
            return true;
        }
        if (attachmentIdPath == null || attachmentIdPath.isEmpty()) {
            return false;
        }
        String lower = attachmentIdPath.toLowerCase(Locale.ROOT);
        return lower.contains("bayonet")
                || lower.contains("knife")
                || lower.contains("blade")
                || lower.contains("dagger")
                || lower.contains("spike")
                || lower.contains("sword")
                || lower.contains("katana")
                || lower.contains("machete")
                || lower.contains("melee");
    }

    /**
     * Pure-Java exclusion predicate for utility/non-metal bones inside muzzle attachment models.
     */
    public static boolean isExcludedAttachmentPartName(String rawName) {
        if (rawName == null) {
            return false;
        }
        String name = rawName.toLowerCase(Locale.ROOT).trim();
        if (name.isEmpty()) {
            return false;
        }
        return name.contains("muzzle_flash")
                || name.contains("laser_beam")
                || name.contains("scope_view")
                || name.contains("ocular")
                || name.contains("division")
                || name.contains("rangefinder")
                || name.contains("refit_")
                || name.endsWith("_pos")
                || name.endsWith("_view");
    }

    /**
     * Identity-equality key so distinct model instances never collide even across resource reloads.
     */
    private static final class ModelIdentityKey {
        private final Object modelRef;
        private final int identityHash;

        ModelIdentityKey(Object modelRef) {
            this.modelRef = modelRef;
            this.identityHash = System.identityHashCode(modelRef);
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) {
                return true;
            }
            return (o instanceof ModelIdentityKey other) && this.modelRef == other.modelRef;
        }

        @Override
        public int hashCode() {
            return identityHash;
        }
    }

    private static final class AdapterNodeKey {
        private final Object modelRef;
        private final String adapterNodeName;
        private final int hash;

        AdapterNodeKey(Object modelRef, String adapterNodeName) {
            this.modelRef = modelRef;
            this.adapterNodeName = adapterNodeName;
            this.hash = 31 * System.identityHashCode(modelRef) + Objects.hashCode(adapterNodeName);
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) {
                return true;
            }
            return (o instanceof AdapterNodeKey other)
                    && this.modelRef == other.modelRef
                    && Objects.equals(this.adapterNodeName, other.adapterNodeName);
        }

        @Override
        public int hashCode() {
            return hash;
        }
    }
}
