package com.katuria.taczopt.calibration.client;

import com.katuria.taczopt.calibration.CalibrationSlot;
import com.katuria.taczopt.calibration.CalibrationStatModel;
import com.tacz.guns.api.DefaultAssets;
import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.client.model.BedrockAttachmentModel;
import com.tacz.guns.client.model.BedrockGunModel;
import com.tacz.guns.client.resource.GunDisplayInstance;
import com.tacz.guns.client.resource.index.ClientAttachmentIndex;
import com.tacz.guns.client.resource.index.ClientGunIndex;
import com.tacz.guns.client.resource.pojo.model.BonesItem;
import com.tacz.guns.client.resource.pojo.model.CubesItem;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import javax.annotation.Nullable;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Automatic 3D Bedrock model geometry analyzer that computes safe, collision-free sliding bounds
 * (in Bedrock model pixels, where 16 px = 1 block, {@code -Z} = forward toward muzzle,
 * {@code +Z} = rearward toward shoulder) for:
 * <ul>
 *   <li>{@link CalibrationSlot#SCOPE} — top Picatinny/dovetail rail flush-surface + obstruction walk</li>
 *   <li>{@link CalibrationSlot#GRIP} — bottom handguard rail flush-surface + magwell/barrel obstruction walk</li>
 *   <li>{@link CalibrationSlot#STOCK} — AR buffer-tube telescopic sleeve bounds</li>
 * </ul>
 * <p>
 * Pure geometry helpers ({@link #analyzeRailBounds} and {@link #analyzeBufferTubeBounds}) have zero
 * Minecraft dependencies so they can be exhaustively verified in headless JUnit tests.
 */
public final class RailGeometryAnalyzer {
    private static final float STEP_PX = 0.25F;
    private static final float MAX_RAIL_GAP_PX = 0.85F;
    private static final float MAX_TUBE_GAP_PX = 0.60F;
    private static final float RAIL_END_MARGIN_PX = 0.15F;
    private static final float MIN_USABLE_TRAVEL_PX = 0.60F;
    private static final float MIN_BUFFER_TUBE_LEN_PX = 3.0F;
    private static final int MAX_CACHE_ENTRIES = 1024;

    private static final Pattern AR_BUFFER_ADAPTER_PATTERN =
            Pattern.compile("(?i).*(ar_stock|buffer_tube|stock_tube).*");
    private static final Pattern SCOPE_EXCLUDE_BONE_PATTERN =
            Pattern.compile("(?i).*(division|ocular|scope_view|reticle|laser_beam|lens_mask|rangefinder).*");
    private static final Pattern SLIDE_OR_BOLT_PATTERN =
            Pattern.compile("(?i).*(slide|bolt).*");
    private static final Pattern MAG_BONE_PATTERN =
            Pattern.compile("(?i)^(mag|magazine|mag_standard|mag_default).*");
    private static final Pattern MOUNT_BONE_PATTERN =
            Pattern.compile("(?i)^(mount|mounts|rail_mount|side_mount|scope_mount|optic_mount).*");
    private static final Pattern TOP_RAIL_BONE_PATTERN =
            Pattern.compile("(?i).*(top_?rail|body_?rail|scope_?rail|upper_?rail|picatinny|gun_?rails?|^rails?\\d*$|front_?rail|rail_?top|handguard_?rail|receiver_?rail).*");

    private static final Map<CacheKey, RailBounds> CACHE = new ConcurrentHashMap<>();

    public enum Reason {
        ADJUSTABLE,
        NO_ATTACHMENT,
        NON_AR_STOCK,
        PISTOL_SLIDE_OPTIC,
        MODEL_UNAVAILABLE,
        INSUFFICIENT_TRAVEL
    }

    public record Box3(float minX, float minY, float minZ, float maxX, float maxY, float maxZ) {
        public boolean overlapsX(float xMin, float xMax) {
            return maxX >= xMin && minX <= xMax;
        }

        public boolean overlapsY(float yMin, float yMax) {
            return maxY >= yMin && minY <= yMax;
        }

        public boolean containsZ(float z) {
            return z >= minZ && z <= maxZ;
        }
    }

    public record Vec3f(float x, float y, float z) {
    }

    public record RailBounds(
            boolean adjustable,
            float minOffsetPx,
            float maxOffsetPx,
            float travelScale,
            float notchStepPx,
            Reason reason
    ) {
        public static RailBounds nonAdjustable(Reason reason) {
            return new RailBounds(false, 0.0F, 0.0F, 0.0F, 0.5F, reason);
        }

        public float totalTravelPx() {
            return Math.max(0.0F, maxOffsetPx - minOffsetPx);
        }

        /**
         * Maps a physical pixel offset inside {@code [minOffsetPx, maxOffsetPx]} to signed
         * normalized {@code [-1, +1]} with {@code 0 -> 0} preserved even on asymmetric rails.
         */
        public float offsetPxToNormalized(float offsetPx) {
            if (!adjustable || !Float.isFinite(offsetPx)) {
                return 0.0F;
            }
            float clamped = clampOffsetPx(offsetPx);
            if (clamped < -1.0E-4F) {
                return minOffsetPx < -1.0E-4F ? -(clamped / minOffsetPx) : 0.0F;
            }
            if (clamped > 1.0E-4F) {
                return maxOffsetPx > 1.0E-4F ? (clamped / maxOffsetPx) : 0.0F;
            }
            return 0.0F;
        }

        /**
         * Inverse of {@link #offsetPxToNormalized(float)}.
         */
        public float normalizedToOffsetPx(float norm) {
            if (!adjustable || !Float.isFinite(norm)) {
                return 0.0F;
            }
            float n = Math.max(-1.0F, Math.min(1.0F, norm));
            if (n < 0.0F) {
                return (-n) * minOffsetPx;
            }
            if (n > 0.0F) {
                return n * maxOffsetPx;
            }
            return 0.0F;
        }

        public float clampOffsetPx(float offsetPx) {
            if (!adjustable || !Float.isFinite(offsetPx)) {
                return 0.0F;
            }
            return Math.max(minOffsetPx, Math.min(maxOffsetPx, offsetPx));
        }

        public float snapOffsetPx(float offsetPx) {
            float clamped = clampOffsetPx(offsetPx);
            if (!adjustable || notchStepPx <= 1.0E-4F) {
                return clamped;
            }
            float[] stops = buildNotchStops();
            if (stops.length == 0) {
                return clamped;
            }
            float best = stops[0];
            float bestDist = Math.abs(clamped - best);
            for (int i = 1; i < stops.length; i++) {
                float stop = stops[i];
                float dist = Math.abs(clamped - stop);
                if (dist < bestDist - 1.0E-4F
                        || (Math.abs(dist - bestDist) <= 1.0E-4F && Math.abs(stop) < Math.abs(best))) {
                    best = stop;
                    bestDist = dist;
                }
            }
            return clampOffsetPx(best);
        }

        /**
         * Builds the sorted, deduplicated list of discrete detent stops inside
         * {@code [minOffsetPx, maxOffsetPx]}, always guaranteeing {@code 0.0F} as an exact stop.
         * <ul>
         *   <li>For Picatinny rails ({@code notchStepPx <= 0.55}), steps outward from {@code 0.0}
         *       in {@code notchStepPx} increments and includes rail ends when at least {@code 0.20}
         *       beyond the last grid notch.</li>
         *   <li>For AR buffer-tube stocks ({@code notchStepPx > 0.55}), builds a 6-position
         *       Mil-Spec detent array spanning collapse ({@code min..0}) and extend ({@code 0..max})
         *       with {@code 0.0} preserved exactly.</li>
         * </ul>
         */
        public float[] buildNotchStops() {
            if (!adjustable || totalTravelPx() <= 1.0E-4F) {
                return new float[]{0.0F};
            }
            List<Float> stops = new ArrayList<>();
            boolean isArMultiStop = notchStepPx > 0.55F;
            if (isArMultiStop) {
                float total = totalTravelPx();
                int negIntervals = 0;
                int posIntervals = 0;
                if (minOffsetPx < -0.20F && maxOffsetPx > 0.20F) {
                    negIntervals = Math.max(1, Math.min(4, Math.round(5.0F * (-minOffsetPx / total))));
                    posIntervals = 5 - negIntervals;
                } else if (minOffsetPx < -0.20F) {
                    negIntervals = 5;
                } else if (maxOffsetPx > 0.20F) {
                    posIntervals = 5;
                }
                for (int i = negIntervals; i >= 1; i--) {
                    stops.add(minOffsetPx * ((float) i / (float) negIntervals));
                }
                stops.add(0.0F);
                for (int i = 1; i <= posIntervals; i++) {
                    stops.add(maxOffsetPx * ((float) i / (float) posIntervals));
                }
            } else {
                float step = Math.max(0.25F, notchStepPx);
                List<Float> negs = new ArrayList<>();
                for (int i = 1; ; i++) {
                    float v = -i * step;
                    if (v < minOffsetPx - 1.0E-4F) {
                        break;
                    }
                    negs.add(Math.max(minOffsetPx, v));
                }
                if (minOffsetPx < -0.20F) {
                    float furthestNeg = negs.isEmpty() ? 0.0F : negs.get(negs.size() - 1);
                    if (furthestNeg - minOffsetPx >= 0.20F) {
                        negs.add(minOffsetPx);
                    }
                }
                for (int i = negs.size() - 1; i >= 0; i--) {
                    stops.add(negs.get(i));
                }
                stops.add(0.0F);
                float furthestPos = 0.0F;
                for (int i = 1; ; i++) {
                    float v = i * step;
                    if (v > maxOffsetPx + 1.0E-4F) {
                        break;
                    }
                    float clampedV = Math.min(maxOffsetPx, v);
                    stops.add(clampedV);
                    furthestPos = clampedV;
                }
                if (maxOffsetPx > 0.20F && (maxOffsetPx - furthestPos) >= 0.20F) {
                    stops.add(maxOffsetPx);
                }
            }
            float[] result = new float[stops.size()];
            for (int i = 0; i < stops.size(); i++) {
                float v = stops.get(i);
                result[i] = Math.abs(v) < 1.0E-4F ? 0.0F : clampOffsetPx(v);
            }
            return result;
        }

        /**
         * Steps the offset by one discrete notch (when {@code snapping} is true) or by a crisp
         * {@code 0.25u} fine increment (when freehand, with a clean detent on {@code 0.0}).
         * {@code direction < 0} moves forward/collapse; {@code direction > 0} moves rearward/extend.
         */
        public float stepOffsetPx(float currentOffsetPx, int direction, boolean snapping) {
            float cur = clampOffsetPx(currentOffsetPx);
            if (!adjustable || direction == 0) {
                return cur;
            }
            if (snapping) {
                float[] stops = buildNotchStops();
                if (direction > 0) {
                    for (float stop : stops) {
                        if (stop > cur + 0.02F) {
                            return stop;
                        }
                    }
                    return stops[stops.length - 1];
                } else {
                    for (int i = stops.length - 1; i >= 0; i--) {
                        if (stops[i] < cur - 0.02F) {
                            return stops[i];
                        }
                    }
                    return stops[0];
                }
            }
            float fineStep = 0.25F;
            float next = clampOffsetPx(cur + (direction > 0 ? fineStep : -fineStep));
            // Crossing zero in free mode lands cleanly on stock 0.0
            if ((cur < -0.01F && next > 0.01F) || (cur > 0.01F && next < -0.01F) || Math.abs(next) < 0.04F) {
                return 0.0F;
            }
            return Math.round(next * 100.0F) / 100.0F;
        }
    }

    private record CacheKey(ResourceLocation gunId, ResourceLocation displayId, ResourceLocation attachmentId, CalibrationSlot slot) {
    }

    private RailGeometryAnalyzer() {
    }

    public static void clearCache() {
        CACHE.clear();
    }

    public static boolean isArBufferTubeAdapter(@Nullable String adapterNodeName) {
        return adapterNodeName != null && !adapterNodeName.isBlank()
                && AR_BUFFER_ADAPTER_PATTERN.matcher(adapterNodeName).matches();
    }

    /**
     * Analyzes the exact usable rail or buffer-tube travel for the currently installed attachment
     * in {@code slot} on {@code gunStack}. Results are cached per (gun, display, attachment, slot).
     */
    public static RailBounds analyze(@Nullable ItemStack gunStack, @Nullable CalibrationSlot slot) {
        if (gunStack == null || gunStack.isEmpty() || slot == null) {
            return RailBounds.nonAdjustable(Reason.NO_ATTACHMENT);
        }
        IGun iGun = IGun.getIGunOrNull(gunStack);
        if (iGun == null) {
            return RailBounds.nonAdjustable(Reason.MODEL_UNAVAILABLE);
        }
        ResourceLocation gunId = iGun.getGunId(gunStack);
        ResourceLocation attId = iGun.getAttachmentId(gunStack, slot.attachmentType());
        if (gunId == null || attId == null || DefaultAssets.isEmptyAttachmentId(attId)) {
            return RailBounds.nonAdjustable(Reason.NO_ATTACHMENT);
        }

        Optional<GunDisplayInstance> displayOpt = TimelessAPI.getGunDisplay(gunStack);
        Optional<ClientGunIndex> gunIndexOpt = TimelessAPI.getClientGunIndex(gunId);
        Optional<ClientAttachmentIndex> attIndexOpt = TimelessAPI.getClientAttachmentIndex(attId);
        if (displayOpt.isEmpty() || gunIndexOpt.isEmpty() || attIndexOpt.isEmpty()) {
            return RailBounds.nonAdjustable(Reason.MODEL_UNAVAILABLE);
        }

        GunDisplayInstance display = displayOpt.get();
        ResourceLocation displayId = display.getDisplayId();
        CacheKey key = new CacheKey(gunId, displayId != null ? displayId : gunId, attId, slot);
        RailBounds cached = CACHE.get(key);
        if (cached != null) {
            return cached;
        }

        RailBounds computed = computeBounds(display, gunIndexOpt.get(), attIndexOpt.get(), slot);
        if (CACHE.size() >= MAX_CACHE_ENTRIES) {
            CACHE.clear();
        }
        CACHE.put(key, computed);
        return computed;
    }

    private static RailBounds computeBounds(
            GunDisplayInstance display,
            ClientGunIndex gunIndex,
            ClientAttachmentIndex attIndex,
            CalibrationSlot slot
    ) {
        BedrockGunModel gunModel = display.getGunModel();
        if (gunModel == null) {
            return RailBounds.nonAdjustable(Reason.MODEL_UNAVAILABLE);
        }
        Map<String, BonesItem> gunBones = gunModel.getIndexBones();
        if (gunBones == null || gunBones.isEmpty()) {
            return RailBounds.nonAdjustable(Reason.MODEL_UNAVAILABLE);
        }

        BedrockAttachmentModel attModel = attIndex.getAttachmentModel();
        Map<String, BonesItem> attBones = attModel != null ? attModel.getIndexBones() : Collections.emptyMap();

        return switch (slot) {
            case SCOPE -> computeScopeBounds(gunBones, attBones, gunIndex, attIndex);
            case GRIP -> computeGripBounds(gunBones, attBones);
            case STOCK -> computeStockBounds(gunBones, attBones, attIndex);
        };
    }

    private static RailBounds computeScopeBounds(
            Map<String, BonesItem> gunBones,
            Map<String, BonesItem> attBones,
            ClientGunIndex gunIndex,
            ClientAttachmentIndex attIndex
    ) {
        BonesItem scopePos = findBoneIgnoreCase(gunBones, "scope_pos");
        if (scopePos == null) {
            return RailBounds.nonAdjustable(Reason.MODEL_UNAVAILABLE);
        }
        boolean showMount = attIndex.isShowMount();
        String gunType = gunIndex.getType();
        if ("pistol".equalsIgnoreCase(gunType) && !showMount) {
            return RailBounds.nonAdjustable(Reason.PISTOL_SLIDE_OPTIC);
        }
        if (hasAncestorMatching(gunBones, scopePos, SLIDE_OR_BOLT_PATTERN)) {
            return RailBounds.nonAdjustable(Reason.PISTOL_SLIDE_OPTIC);
        }

        Vec3f anchor = worldPivotOf(gunBones, scopePos);
        List<Box3> mountCubes = new ArrayList<>();
        List<Box3> preferredRailCubes = new ArrayList<>();
        List<Box3> allSupportCubes = new ArrayList<>();
        List<Box3> obstructionCubes = new ArrayList<>();
        boolean hasTacticalHandguard = findBoneIgnoreCase(gunBones, "handguard_tactical") != null;

        for (BonesItem bone : gunBones.values()) {
            String name = bone.getName();
            if (name == null || isExcludedGunBone(gunBones, bone, CalibrationSlot.SCOPE, hasTacticalHandguard, showMount)) {
                continue;
            }
            List<Box3> boxes = collectBoneWorldBoxes(gunBones, bone);
            if (boxes.isEmpty()) {
                continue;
            }
            if (isMagBone(gunBones, bone)) {
                obstructionCubes.addAll(boxes);
                continue;
            }
            obstructionCubes.addAll(boxes);
            allSupportCubes.addAll(boxes);
            if (showMount && hasAncestorOrSelfMatching(gunBones, bone, MOUNT_BONE_PATTERN)) {
                mountCubes.addAll(boxes);
            } else if (hasAncestorOrSelfMatching(gunBones, bone, TOP_RAIL_BONE_PATTERN)) {
                preferredRailCubes.addAll(boxes);
            }
        }

        List<Box3> supportCubes = selectScopeSupportCubes(anchor, showMount, mountCubes, preferredRailCubes, allSupportCubes);
        float[] footprintZ = computeAttachmentFootprintZ(attBones, CalibrationSlot.SCOPE);
        return analyzeRailBounds(
                CalibrationSlot.SCOPE,
                anchor,
                supportCubes,
                obstructionCubes,
                footprintZ[0],
                footprintZ[1]
        );
    }

    private static RailBounds computeGripBounds(
            Map<String, BonesItem> gunBones,
            Map<String, BonesItem> attBones
    ) {
        BonesItem gripPos = findBoneIgnoreCase(gunBones, "grip_pos");
        if (gripPos == null) {
            return RailBounds.nonAdjustable(Reason.MODEL_UNAVAILABLE);
        }

        Vec3f anchor = worldPivotOf(gunBones, gripPos);
        List<Box3> supportCubes = new ArrayList<>();
        List<Box3> obstructionCubes = new ArrayList<>();
        boolean hasTacticalHandguard = findBoneIgnoreCase(gunBones, "handguard_tactical") != null;

        for (BonesItem bone : gunBones.values()) {
            String name = bone.getName();
            if (name == null || isExcludedGunBone(gunBones, bone, CalibrationSlot.GRIP, hasTacticalHandguard, false)) {
                continue;
            }
            List<Box3> boxes = collectBoneWorldBoxes(gunBones, bone);
            if (boxes.isEmpty()) {
                continue;
            }
            if (isMagBone(gunBones, bone)) {
                // Magazine / magwell can never support a grip, but MUST block rearward sliding
                obstructionCubes.addAll(boxes);
            } else {
                supportCubes.addAll(boxes);
                obstructionCubes.addAll(boxes);
            }
        }

        float[] footprintZ = computeAttachmentFootprintZ(attBones, CalibrationSlot.GRIP);
        return analyzeRailBounds(
                CalibrationSlot.GRIP,
                anchor,
                supportCubes,
                obstructionCubes,
                footprintZ[0],
                footprintZ[1]
        );
    }

    private static RailBounds computeStockBounds(
            Map<String, BonesItem> gunBones,
            Map<String, BonesItem> attBones,
            ClientAttachmentIndex attIndex
    ) {
        String adapterName = attIndex.getAdapterNodeName();
        if (!isArBufferTubeAdapter(adapterName)) {
            return RailBounds.nonAdjustable(Reason.NON_AR_STOCK);
        }
        BonesItem stockPos = findBoneIgnoreCase(gunBones, "stock_pos");
        if (stockPos == null) {
            return RailBounds.nonAdjustable(Reason.MODEL_UNAVAILABLE);
        }
        Vec3f anchor = worldPivotOf(gunBones, stockPos);

        // 1. Check dedicated adapter bone (e.g., AK-47 / SCAR-L / MK14 ar_stock_adapter)
        List<Box3> adapterBoxes = new ArrayList<>();
        BonesItem adapterBone = findBoneIgnoreCase(gunBones, adapterName);
        if (adapterBone == null) {
            adapterBone = findBoneIgnoreCase(gunBones, "ar_stock_adapter");
        }
        if (adapterBone != null) {
            collectSubtreeWorldBoxes(gunBones, adapterBone.getName(), adapterBoxes);
        }

        // 2. Collect structural gun cubes (for native AR buffer tubes like M4A1/HK416D/M16A4/SKS Tactical)
        List<Box3> structuralCubes = new ArrayList<>();
        for (BonesItem bone : gunBones.values()) {
            if (bone.getName() == null || isExcludedGunBone(gunBones, bone, CalibrationSlot.STOCK, false, false)) {
                continue;
            }
            structuralCubes.addAll(collectBoneWorldBoxes(gunBones, bone));
        }

        float stockMinZ = computeStockSleeveMinZ(attBones);
        return analyzeBufferTubeBounds(anchor, adapterBoxes, structuralCubes, stockMinZ);
    }

    /**
     * Pure-Java flush-surface + obstruction-clearance rail walk for {@link CalibrationSlot#SCOPE}
     * and {@link CalibrationSlot#GRIP}.
     */
    public static RailBounds analyzeRailBounds(
            CalibrationSlot slot,
            Vec3f anchor,
            List<Box3> supportCubes,
            List<Box3> obstructionCubes,
            float mountMinZ,
            float mountMaxZ
    ) {
        if (slot != CalibrationSlot.SCOPE && slot != CalibrationSlot.GRIP) {
            return RailBounds.nonAdjustable(Reason.INSUFFICIENT_TRAVEL);
        }
        if (anchor == null || supportCubes == null || supportCubes.isEmpty()) {
            return RailBounds.nonAdjustable(Reason.INSUFFICIENT_TRAVEL);
        }
        List<Box3> blockers = obstructionCubes != null ? obstructionCubes : Collections.emptyList();

        float px = anchor.x();
        float py = anchor.y();
        float pz = anchor.z();

        // For SCOPE rails, anchor onto the actual rail top surface Y right under scope_pos
        // so stepped/sloped receivers don't lose valid rails and wide non-rail receivers/barrels
        // don't falsely extend the rail. Also rejects floating empty-air scope_pos (e.g. m1866).
        float scopeRefTopY = py;
        boolean preferNarrowRail = false;
        if (slot == CalibrationSlot.SCOPE) {
            float[] anchorProfile = probeScopeAnchorRailSurface(px, py, pz, supportCubes);
            if (anchorProfile == null) {
                return RailBounds.nonAdjustable(Reason.INSUFFICIENT_TRAVEL);
            }
            scopeRefTopY = anchorProfile[0];
            preferNarrowRail = anchorProfile[1] > 0.5F;
        }

        // Walk forward (-Z) and rearward (+Z) from anchor Z
        float railMinZ = walkRailEnd(slot, px, py, pz, -1, supportCubes, blockers, scopeRefTopY, preferNarrowRail);
        float railMaxZ = walkRailEnd(slot, px, py, pz, +1, supportCubes, blockers, scopeRefTopY, preferNarrowRail);

        if (railMaxZ - railMinZ < MIN_USABLE_TRAVEL_PX) {
            return RailBounds.nonAdjustable(Reason.INSUFFICIENT_TRAVEL);
        }

        float safeMountMin = Float.isFinite(mountMinZ) ? Math.max(-4.5F, Math.min(0.0F, mountMinZ)) : -1.0F;
        float safeMountMax = Float.isFinite(mountMaxZ) ? Math.max(0.0F, Math.min(4.5F, mountMaxZ)) : 1.0F;

        float rawMin = (railMinZ + RAIL_END_MARGIN_PX - safeMountMin) - pz;
        float rawMax = (railMaxZ - RAIL_END_MARGIN_PX - safeMountMax) - pz;

        // Guarantee 0 (stock default install point) always remains inside [min, max]
        float minOff = Math.min(0.0F, slot.clampHardPx(rawMin));
        float maxOff = Math.max(0.0F, slot.clampHardPx(rawMax));

        float totalTravel = maxOff - minOff;
        if (totalTravel < MIN_USABLE_TRAVEL_PX) {
            return RailBounds.nonAdjustable(Reason.INSUFFICIENT_TRAVEL);
        }

        float travelScale = CalibrationStatModel.computeTravelScale(totalTravel, slot.referenceTravelPx());
        return new RailBounds(true, minOff, maxOff, travelScale, 0.5F, Reason.ADJUSTABLE);
    }

    /**
     * Pure-Java AR buffer-tube telescopic range solver for {@link CalibrationSlot#STOCK}.
     * <p>
     * Supports BOTH forward collapse toward the castle nut / receiver endplate ({@code offsetPx < 0})
     * and rearward extension along the buffer tube ({@code offsetPx > 0}) while keeping the stock
     * sleeve safely engaged on the tube and clear of the lower receiver.
     */
    public static RailBounds analyzeBufferTubeBounds(
            Vec3f anchor,
            List<Box3> adapterBoxes,
            List<Box3> structuralCubes,
            float stockMinZ
    ) {
        if (anchor == null) {
            return RailBounds.nonAdjustable(Reason.MODEL_UNAVAILABLE);
        }
        float px = anchor.x();
        float py = anchor.y();
        float pz = anchor.z();

        float tubeMinZ = pz;
        float tubeMaxZ = pz;
        boolean hasAdapterTube = false;

        if (adapterBoxes != null && !adapterBoxes.isEmpty()) {
            float minZ = Float.POSITIVE_INFINITY;
            float maxZ = Float.NEGATIVE_INFINITY;
            for (Box3 box : adapterBoxes) {
                if (box.overlapsX(px - 1.2F, px + 1.2F) && box.overlapsY(py - 1.5F, py + 1.5F)) {
                    minZ = Math.min(minZ, box.minZ());
                    maxZ = Math.max(maxZ, box.maxZ());
                }
            }
            if (Float.isFinite(minZ) && Float.isFinite(maxZ) && maxZ > minZ) {
                tubeMinZ = Math.min(pz, minZ);
                tubeMaxZ = Math.max(pz, maxZ);
                hasAdapterTube = true;
            }
        }

        if ((!hasAdapterTube || (tubeMaxZ - tubeMinZ) < MIN_BUFFER_TUBE_LEN_PX)
                && structuralCubes != null && !structuralCubes.isEmpty()) {
            // 1. Walk rearward (+Z) along the native buffer-tube cylinder corridor
            float lastGoodRearZ = pz;
            float rearGap = 0.0F;
            for (float z = pz; z <= pz + 10.0F; z += STEP_PX) {
                boolean hasTube = false;
                for (Box3 box : structuralCubes) {
                    if (box.containsZ(z)
                            && box.overlapsX(px - 1.0F, px + 1.0F)
                            && box.overlapsY(py - 1.2F, py + 1.2F)) {
                        hasTube = true;
                        break;
                    }
                }
                if (hasTube) {
                    lastGoodRearZ = z;
                    rearGap = 0.0F;
                } else {
                    rearGap += STEP_PX;
                    if (rearGap > MAX_TUBE_GAP_PX) {
                        break;
                    }
                }
            }
            tubeMaxZ = Math.max(tubeMaxZ, lastGoodRearZ);

            // 2. Walk forward (-Z) along the exposed front buffer tube until hitting the wider/taller receiver endplate
            float lastGoodFrontZ = pz;
            float frontGap = 0.0F;
            for (float z = pz - STEP_PX; z >= pz - 6.0F; z -= STEP_PX) {
                boolean hitReceiver = false;
                boolean hasTube = false;
                for (Box3 box : structuralCubes) {
                    if (!box.containsZ(z)) {
                        continue;
                    }
                    if (box.overlapsX(px - 1.2F, px + 1.2F) && box.overlapsY(py - 2.0F, py + 2.0F)) {
                        float widthX = box.maxX() - box.minX();
                        float heightY = box.maxY() - box.minY();
                        if (heightY > 2.30F || widthX > 1.95F || box.maxY() > py + 1.35F || box.minY() < py - 1.55F) {
                            hitReceiver = true;
                            break;
                        }
                    }
                    if (box.overlapsX(px - 1.0F, px + 1.0F) && box.overlapsY(py - 1.2F, py + 1.2F)) {
                        hasTube = true;
                    }
                }
                if (hitReceiver) {
                    break;
                }
                if (hasTube) {
                    lastGoodFrontZ = z;
                    frontGap = 0.0F;
                } else {
                    frontGap += STEP_PX;
                    if (frontGap > MAX_TUBE_GAP_PX) {
                        break;
                    }
                }
            }
            tubeMinZ = Math.min(tubeMinZ, lastGoodFrontZ);
        }

        float totalTubeLen = tubeMaxZ - tubeMinZ;
        if (totalTubeLen < MIN_BUFFER_TUBE_LEN_PX) {
            return RailBounds.nonAdjustable(Reason.INSUFFICIENT_TRAVEL);
        }

        float safeStockMinZ = Float.isFinite(stockMinZ) ? stockMinZ : 0.0F;

        // Forward collapse stop: front of stock sleeve stops 0.30 px behind the receiver endplate / castle nut
        float castleNutStopZ = tubeMinZ + 0.30F;
        float rawMinOff = (castleNutStopZ - safeStockMinZ) - pz;

        // Rearward extension stop: keep stock sleeve solidly engaged on the rear of the buffer tube
        float minEngagement = Math.max(1.8F, Math.min(2.5F, totalTubeLen * 0.25F));
        float sleeveFrontRef = Math.max(-1.0F, safeStockMinZ);
        float rawMaxOff = (tubeMaxZ - minEngagement - sleeveFrontRef) - pz;

        float minOff = Math.min(0.0F, CalibrationSlot.STOCK.clampHardPx(rawMinOff));
        float maxOff = Math.max(0.0F, CalibrationSlot.STOCK.clampHardPx(rawMaxOff));

        float totalTravel = maxOff - minOff;
        if (totalTravel < MIN_USABLE_TRAVEL_PX) {
            return RailBounds.nonAdjustable(Reason.INSUFFICIENT_TRAVEL);
        }

        float travelScale = CalibrationStatModel.computeTravelScale(totalTravel, CalibrationSlot.STOCK.referenceTravelPx());
        // 6-stop AR buffer tube notch spacing (5 intervals across total travel)
        float notchStep = Math.max(0.25F, totalTravel / 5.0F);
        return new RailBounds(true, minOff, maxOff, travelScale, notchStep, Reason.ADJUSTABLE);
    }

    /**
     * Pure-Java scope support-cube selector:
     * <ol>
     *   <li>When {@code showMount} is active and dedicated side-mount cubes support {@code anchor},
     *       constrain support strictly to {@code mountCubes} so AK/SVD/RPK/MP5 side-mount optics
     *       never slide off the mount onto the dust cover or gas tube.</li>
     *   <li>When dedicated top-rail bones support {@code anchor}, use {@code preferredRailCubes}
     *       plus any narrow flush continuation cubes from {@code allSupportCubes} (preserving
     *       monolithic receiver+handguard rails while rejecting wide receiver roofs &amp; barrels).</li>
     *   <li>Otherwise fall back cleanly to {@code allSupportCubes}.</li>
     * </ol>
     */
    public static List<Box3> selectScopeSupportCubes(
            Vec3f anchor,
            boolean showMount,
            List<Box3> mountCubes,
            List<Box3> preferredRailCubes,
            List<Box3> allSupportCubes
    ) {
        if (anchor == null) {
            return allSupportCubes != null ? allSupportCubes : Collections.emptyList();
        }
        if (showMount && mountCubes != null && !mountCubes.isEmpty()
                && probeScopeAnchorRailSurface(anchor.x(), anchor.y(), anchor.z(), mountCubes) != null) {
            return mountCubes;
        }
        if (preferredRailCubes != null && !preferredRailCubes.isEmpty()) {
            float[] railSurface = probeScopeAnchorRailSurface(anchor.x(), anchor.y(), anchor.z(), preferredRailCubes);
            if (railSurface != null) {
                float refTopY = railSurface[0];
                List<Box3> merged = new ArrayList<>(preferredRailCubes);
                if (allSupportCubes != null) {
                    for (Box3 c : allSupportCubes) {
                        float widthX = c.maxX() - c.minX();
                        if (c.overlapsX(anchor.x() - 0.60F, anchor.x() + 0.60F)
                                && widthX <= 1.85F
                                && Math.abs(c.maxY() - refTopY) <= 0.22F
                                && !merged.contains(c)) {
                            merged.add(c);
                        }
                    }
                }
                return merged;
            }
        }
        return allSupportCubes != null ? allSupportCubes : Collections.emptyList();
    }

    /**
     * Probes the actual rail top surface right beneath {@code scope_pos} (within {@code ±1.25 px} Z).
     * Returns {@code [refTopY, narrowFlag]} where {@code narrowFlag == 1.0} if the anchored rail cube
     * is narrow Picatinny width ({@code <= 1.85 px}), or {@code null} if {@code scope_pos} floats in
     * empty air with no rail support underneath.
     */
    @Nullable
    private static float[] probeScopeAnchorRailSurface(float px, float py, float pz, List<Box3> cubes) {
        float bestNarrowTopY = Float.NEGATIVE_INFINITY;
        float bestAnyTopY = Float.NEGATIVE_INFINITY;
        for (Box3 c : cubes) {
            if (c.maxZ() < pz - 1.25F || c.minZ() > pz + 1.25F) {
                continue;
            }
            if (!c.overlapsX(px - 0.60F, px + 0.60F)) {
                continue;
            }
            if (c.maxY() >= py - 1.15F && c.maxY() <= py + 0.40F) {
                float widthX = c.maxX() - c.minX();
                if (widthX <= 1.85F && c.maxY() > bestNarrowTopY) {
                    bestNarrowTopY = c.maxY();
                }
                if (c.maxY() > bestAnyTopY) {
                    bestAnyTopY = c.maxY();
                }
            }
        }
        if (Float.isFinite(bestNarrowTopY)) {
            return new float[]{bestNarrowTopY, 1.0F};
        }
        if (Float.isFinite(bestAnyTopY)) {
            return new float[]{bestAnyTopY, 0.0F};
        }
        return null;
    }

    private static float walkRailEnd(
            CalibrationSlot slot,
            float px,
            float py,
            float pz,
            int dir,
            List<Box3> supportCubes,
            List<Box3> obstructionCubes,
            float scopeRefTopY,
            boolean preferNarrowRail
    ) {
        float maxReach = Math.max(Math.abs(slot.hardMinPx()), Math.abs(slot.hardMaxPx())) + 4.0F;
        float lastValidZ = pz;
        float gap = 0.0F;

        for (float dist = STEP_PX; dist <= maxReach; dist += STEP_PX) {
            float z = pz + dir * dist;
            if (isObstructed(slot, px, py, z, obstructionCubes, scopeRefTopY)) {
                break;
            }
            if (hasRailSupport(slot, px, py, z, supportCubes, scopeRefTopY, preferNarrowRail)) {
                lastValidZ = z;
                gap = 0.0F;
            } else {
                gap += STEP_PX;
                if (gap > MAX_RAIL_GAP_PX) {
                    break;
                }
            }
        }
        return lastValidZ;
    }

    private static boolean hasRailSupport(
            CalibrationSlot slot,
            float px,
            float py,
            float z,
            List<Box3> cubes,
            float scopeRefTopY,
            boolean preferNarrowRail
    ) {
        if (slot == CalibrationSlot.SCOPE) {
            float minTopY = scopeRefTopY - 0.34F;
            float maxTopY = scopeRefTopY + 0.30F;
            for (Box3 c : cubes) {
                if (!c.containsZ(z) || !c.overlapsX(px - 0.55F, px + 0.55F)) {
                    continue;
                }
                if (c.maxY() < minTopY || c.maxY() > maxTopY) {
                    continue;
                }
                float widthX = c.maxX() - c.minX();
                float heightY = c.maxY() - c.minY();
                // Reject wide non-rail receiver/stock slabs when anchored on a narrow Picatinny rail
                if (preferNarrowRail && widthX > 2.65F) {
                    continue;
                }
                // Reject narrow tall fins/blades that are not horizontal rail decks
                if (widthX < 0.45F && heightY > 1.25F) {
                    continue;
                }
                return true;
            }
            return false;
        }
        // GRIP (bottom rail surface)
        for (Box3 c : cubes) {
            if (c.containsZ(z)
                    && c.overlapsX(px - 0.65F, px + 0.65F)
                    && c.minY() >= py - 0.35F && c.minY() <= py + 0.55F) {
                return true;
            }
        }
        return false;
    }

    private static boolean isObstructed(
            CalibrationSlot slot,
            float px,
            float py,
            float z,
            List<Box3> cubes,
            float scopeRefTopY
    ) {
        if (slot == CalibrationSlot.SCOPE) {
            float clearanceY = Math.max(py, scopeRefTopY) + 0.45F;
            for (Box3 c : cubes) {
                if (c.containsZ(z)
                        && c.overlapsX(px - 0.65F, px + 0.65F)
                        && c.maxY() > clearanceY && c.minY() < clearanceY + 2.6F) {
                    return true;
                }
            }
            return false;
        }
        // GRIP (protrusion below rail, e.g., magwell, grenade lug, bayonet)
        for (Box3 c : cubes) {
            if (c.containsZ(z)
                    && c.overlapsX(px - 0.75F, px + 0.75F)
                    && c.minY() < py - 0.45F && c.maxY() > py - 3.5F) {
                return true;
            }
        }
        return false;
    }

    private static float[] computeAttachmentFootprintZ(Map<String, BonesItem> attBones, CalibrationSlot slot) {
        if (attBones == null || attBones.isEmpty()) {
            return new float[]{-1.0F, 1.0F};
        }
        float bandMinY = slot == CalibrationSlot.SCOPE ? -0.40F : -0.85F;
        float bandMaxY = slot == CalibrationSlot.SCOPE ? 0.85F : 0.45F;

        float minZ = Float.POSITIVE_INFINITY;
        float maxZ = Float.NEGATIVE_INFINITY;
        for (BonesItem bone : attBones.values()) {
            String name = bone.getName();
            if (name == null) {
                continue;
            }
            if (slot == CalibrationSlot.SCOPE && hasAncestorOrSelfMatching(attBones, bone, SCOPE_EXCLUDE_BONE_PATTERN)) {
                continue;
            }
            for (Box3 box : collectBoneWorldBoxes(attBones, bone)) {
                if (box.overlapsY(bandMinY, bandMaxY) && box.overlapsX(-1.8F, 1.8F)) {
                    minZ = Math.min(minZ, box.minZ());
                    maxZ = Math.max(maxZ, box.maxZ());
                }
            }
        }
        if (!Float.isFinite(minZ) || !Float.isFinite(maxZ) || maxZ < minZ) {
            return new float[]{-1.0F, 1.0F};
        }
        return new float[]{minZ, maxZ};
    }

    private static float computeStockSleeveMinZ(Map<String, BonesItem> attBones) {
        if (attBones == null || attBones.isEmpty()) {
            return 0.0F;
        }
        float minZ = Float.POSITIVE_INFINITY;
        for (BonesItem bone : attBones.values()) {
            for (Box3 box : collectBoneWorldBoxes(attBones, bone)) {
                if (box.overlapsX(-1.5F, 1.5F) && box.overlapsY(-2.2F, 2.2F)) {
                    minZ = Math.min(minZ, box.minZ());
                }
            }
        }
        return Float.isFinite(minZ) ? minZ : 0.0F;
    }

    private static boolean isExcludedGunBone(
            Map<String, BonesItem> allBones,
            BonesItem bone,
            CalibrationSlot slot,
            boolean hasTacticalHandguard,
            boolean showMount
    ) {
        Set<String> visited = new HashSet<>();
        BonesItem cur = bone;
        while (cur != null && cur.getName() != null && visited.add(cur.getName())) {
            String n = cur.getName().toLowerCase(Locale.ROOT);
            if (n.endsWith("_pos") || n.endsWith("_view") || n.endsWith("_sight")
                    || n.startsWith("muzzle") || n.startsWith("shell") || n.startsWith("bullet")
                    || n.startsWith("laser") || n.startsWith("flashlight")
                    || n.startsWith("lefthand") || n.startsWith("righthand")
                    || n.startsWith("thirdperson") || n.equals("fixed") || n.equals("ground")
                    || n.startsWith("mag_extended") || n.startsWith("additional_magazine")
                    || n.startsWith("bolt") || n.startsWith("charging") || n.startsWith("hammer")
                    || n.startsWith("trigger") || n.startsWith("fire_select") || n.startsWith("selector")
                    || n.startsWith("eject") || n.startsWith("sight_folded")
                    || n.startsWith("iron_sight") || n.startsWith("carry_handle")
                    || n.startsWith("scope_default") || n.startsWith("grip_default")
                    || n.startsWith("stock_default")) {
                return true;
            }
            if (slot == CalibrationSlot.GRIP && hasTacticalHandguard && n.equals("handguard_default")) {
                return true;
            }
            if (slot == CalibrationSlot.SCOPE && MOUNT_BONE_PATTERN.matcher(n).matches() && !showMount) {
                return true;
            }
            if (slot == CalibrationSlot.STOCK && (n.contains("stock_default") || n.equals("stock"))) {
                return true;
            }
            String parentName = cur.getParent();
            cur = parentName != null ? allBones.get(parentName) : null;
        }
        return false;
    }

    private static boolean isMagBone(Map<String, BonesItem> allBones, BonesItem bone) {
        return hasAncestorOrSelfMatching(allBones, bone, MAG_BONE_PATTERN);
    }

    private static boolean hasAncestorMatching(Map<String, BonesItem> allBones, BonesItem bone, Pattern pattern) {
        String parentName = bone.getParent();
        Set<String> visited = new HashSet<>();
        while (parentName != null && visited.add(parentName)) {
            if (pattern.matcher(parentName).matches()) {
                return true;
            }
            BonesItem parent = allBones.get(parentName);
            parentName = parent != null ? parent.getParent() : null;
        }
        return false;
    }

    private static boolean hasAncestorOrSelfMatching(Map<String, BonesItem> allBones, BonesItem bone, Pattern pattern) {
        Set<String> visited = new HashSet<>();
        BonesItem cur = bone;
        while (cur != null && cur.getName() != null && visited.add(cur.getName())) {
            if (pattern.matcher(cur.getName()).matches()) {
                return true;
            }
            String parentName = cur.getParent();
            cur = parentName != null ? allBones.get(parentName) : null;
        }
        return false;
    }

    @Nullable
    private static BonesItem findBoneIgnoreCase(Map<String, BonesItem> bones, @Nullable String name) {
        if (bones == null || name == null || name.isBlank()) {
            return null;
        }
        BonesItem exact = bones.get(name);
        if (exact != null) {
            return exact;
        }
        for (Map.Entry<String, BonesItem> entry : bones.entrySet()) {
            if (entry.getKey() != null && entry.getKey().equalsIgnoreCase(name)) {
                return entry.getValue();
            }
        }
        return null;
    }

    private static void collectSubtreeWorldBoxes(Map<String, BonesItem> bones, String rootName, List<Box3> out) {
        for (BonesItem bone : bones.values()) {
            if (isInSubtree(bones, bone, rootName)) {
                out.addAll(collectBoneWorldBoxes(bones, bone));
            }
        }
    }

    private static boolean isInSubtree(Map<String, BonesItem> bones, BonesItem bone, String rootName) {
        Set<String> visited = new HashSet<>();
        BonesItem cur = bone;
        while (cur != null && cur.getName() != null && visited.add(cur.getName())) {
            if (cur.getName().equalsIgnoreCase(rootName)) {
                return true;
            }
            String parentName = cur.getParent();
            cur = parentName != null ? bones.get(parentName) : null;
        }
        return false;
    }

    private static Vec3f worldPivotOf(Map<String, BonesItem> bones, BonesItem bone) {
        float[] pivot = vec3OrZero(bone.getPivot());
        Matrix4f parentMat = buildBoneWorldMatrix(bones, bone.getParent());
        Vector3f p = new Vector3f(pivot[0], pivot[1], pivot[2]);
        parentMat.transformPosition(p);
        return new Vec3f(p.x, p.y, p.z);
    }

    private static List<Box3> collectBoneWorldBoxes(Map<String, BonesItem> bones, BonesItem bone) {
        List<CubesItem> cubes = bone.getCubes();
        if (cubes == null || cubes.isEmpty()) {
            return Collections.emptyList();
        }
        Matrix4f boneMat = buildBoneWorldMatrix(bones, bone.getName());
        List<Box3> result = new ArrayList<>(cubes.size());
        Vector3f v = new Vector3f();
        for (CubesItem cube : cubes) {
            List<Float> origin = cube.getOrigin();
            List<Float> size = cube.getSize();
            if (origin == null || origin.size() < 3 || size == null || size.size() < 3) {
                continue;
            }
            float inf = cube.getInflate();
            float x0 = origin.get(0) - inf;
            float y0 = origin.get(1) - inf;
            float z0 = origin.get(2) - inf;
            float x1 = origin.get(0) + size.get(0) + inf;
            float y1 = origin.get(1) + size.get(1) + inf;
            float z1 = origin.get(2) + size.get(2) + inf;

            Matrix4f cubeMat = boneMat;
            List<Float> cRot = cube.getRotation();
            if (cRot != null && cRot.size() >= 3 && hasNonZeroRotation(cRot)) {
                float[] cPivot = vec3OrZero(cube.getPivot());
                cubeMat = new Matrix4f(boneMat);
                applyBedrockRotation(cubeMat, cPivot[0], cPivot[1], cPivot[2], cRot.get(0), cRot.get(1), cRot.get(2));
            }

            float minX = Float.POSITIVE_INFINITY, minY = Float.POSITIVE_INFINITY, minZ = Float.POSITIVE_INFINITY;
            float maxX = Float.NEGATIVE_INFINITY, maxY = Float.NEGATIVE_INFINITY, maxZ = Float.NEGATIVE_INFINITY;
            float[] xs = {x0, x1};
            float[] ys = {y0, y1};
            float[] zs = {z0, z1};
            for (float x : xs) {
                for (float y : ys) {
                    for (float z : zs) {
                        v.set(x, y, z);
                        cubeMat.transformPosition(v);
                        if (v.x < minX) minX = v.x;
                        if (v.y < minY) minY = v.y;
                        if (v.z < minZ) minZ = v.z;
                        if (v.x > maxX) maxX = v.x;
                        if (v.y > maxY) maxY = v.y;
                        if (v.z > maxZ) maxZ = v.z;
                    }
                }
            }
            result.add(new Box3(minX, minY, minZ, maxX, maxY, maxZ));
        }
        return result;
    }

    private static Matrix4f buildBoneWorldMatrix(Map<String, BonesItem> bones, @Nullable String boneName) {
        if (boneName == null) {
            return new Matrix4f();
        }
        List<BonesItem> chain = new ArrayList<>();
        Set<String> visited = new HashSet<>();
        String curName = boneName;
        while (curName != null && visited.add(curName)) {
            BonesItem b = bones.get(curName);
            if (b == null) {
                break;
            }
            chain.add(b);
            curName = b.getParent();
        }
        Matrix4f mat = new Matrix4f();
        for (int i = chain.size() - 1; i >= 0; i--) {
            BonesItem b = chain.get(i);
            List<Float> rot = b.getRotation();
            if (rot != null && rot.size() >= 3 && hasNonZeroRotation(rot)) {
                float[] pivot = vec3OrZero(b.getPivot());
                applyBedrockRotation(mat, pivot[0], pivot[1], pivot[2], rot.get(0), rot.get(1), rot.get(2));
            }
        }
        return mat;
    }

    private static void applyBedrockRotation(Matrix4f mat, float px, float py, float pz, float rxDeg, float ryDeg, float rzDeg) {
        mat.translate(px, py, pz);
        if (Math.abs(rzDeg) > 1.0E-4F) {
            mat.rotateZ((float) Math.toRadians(rzDeg));
        }
        if (Math.abs(ryDeg) > 1.0E-4F) {
            mat.rotateY((float) Math.toRadians(ryDeg));
        }
        if (Math.abs(rxDeg) > 1.0E-4F) {
            mat.rotateX((float) Math.toRadians(rxDeg));
        }
        mat.translate(-px, -py, -pz);
    }

    private static boolean hasNonZeroRotation(List<Float> rot) {
        return Math.abs(rot.get(0)) > 1.0E-4F
                || Math.abs(rot.get(1)) > 1.0E-4F
                || Math.abs(rot.get(2)) > 1.0E-4F;
    }

    private static float[] vec3OrZero(@Nullable List<Float> list) {
        if (list == null || list.size() < 3) {
            return new float[]{0.0F, 0.0F, 0.0F};
        }
        return new float[]{list.get(0), list.get(1), list.get(2)};
    }
}
