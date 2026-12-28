package com.katuria.taczopt.calibration;

import com.tacz.guns.api.DefaultAssets;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.api.item.attachment.AttachmentType;
import java.util.EnumMap;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/**
 * Safe, backward-compatible NBT storage for per-slot rail / AR buffer-tube calibration offsets.
 * <p>
 * Stored exclusively under a standalone custom sub-tag ({@code "KteoCalibration"}) on the TaCZ gun
 * {@link ItemStack}. Never mutates TaCZ's native attachment tags, so uninstalling KTEO or disabling
 * the feature cleanly falls back to 100% stock TaCZ guns without crashes or item corruption.
 */
public final class AttachmentCalibrationData {
    public static final String ROOT_TAG = "KteoCalibration";
    private static final String KEY_PX = "px";
    private static final String KEY_NORM = "norm";
    private static final String KEY_TRAVEL = "travel";
    private static final String KEY_ATTACHMENT = "att";
    private static final float ZERO_EPS = 1.0E-4F;

    public record SlotCalibration(float offsetPx, float normalized, float travelScale, @Nullable String attachmentId) {
        public static final SlotCalibration ZERO = new SlotCalibration(0.0F, 0.0F, 0.0F, null);

        public boolean isNonZero() {
            return Math.abs(offsetPx) > ZERO_EPS || Math.abs(normalized) > ZERO_EPS;
        }
    }

    private AttachmentCalibrationData() {
    }

    public static SlotCalibration readRaw(@Nullable ItemStack gunStack, @Nullable CalibrationSlot slot) {
        if (gunStack == null || gunStack.isEmpty() || slot == null || !gunStack.hasTag()) {
            return SlotCalibration.ZERO;
        }
        CompoundTag root = gunStack.getTag();
        if (root == null || !root.contains(ROOT_TAG, Tag.TAG_COMPOUND)) {
            return SlotCalibration.ZERO;
        }
        CompoundTag calRoot = root.getCompound(ROOT_TAG);
        if (!calRoot.contains(slot.nbtKey(), Tag.TAG_COMPOUND)) {
            return SlotCalibration.ZERO;
        }
        CompoundTag entry = calRoot.getCompound(slot.nbtKey());
        float px = slot.clampHardPx(entry.getFloat(KEY_PX));
        float norm = clampNorm(entry.getFloat(KEY_NORM));
        float travel = clamp01(entry.getFloat(KEY_TRAVEL));
        String att = entry.contains(KEY_ATTACHMENT, Tag.TAG_STRING) ? entry.getString(KEY_ATTACHMENT) : null;
        if (Math.abs(px) <= ZERO_EPS && Math.abs(norm) <= ZERO_EPS) {
            return SlotCalibration.ZERO;
        }
        return new SlotCalibration(px, norm, travel, att);
    }

    /**
     * Reads the validated calibration for {@code slot}, returning {@link SlotCalibration#ZERO} if:
     * <ul>
     *   <li>No matching TaCZ attachment is currently installed in that slot, OR</li>
     *   <li>The installed attachment ID differs from the calibrated attachment ID (auto-invalidation on swap).</li>
     * </ul>
     */
    public static SlotCalibration readValidated(@Nullable ItemStack gunStack, @Nullable CalibrationSlot slot) {
        if (gunStack == null || gunStack.isEmpty() || slot == null) {
            return SlotCalibration.ZERO;
        }
        SlotCalibration raw = readRaw(gunStack, slot);
        if (!raw.isNonZero()) {
            return SlotCalibration.ZERO;
        }
        IGun iGun = IGun.getIGunOrNull(gunStack);
        if (iGun == null) {
            return SlotCalibration.ZERO;
        }
        ResourceLocation installedId = iGun.getAttachmentId(gunStack, slot.attachmentType());
        if (installedId == null || DefaultAssets.isEmptyAttachmentId(installedId)) {
            return SlotCalibration.ZERO;
        }
        if (raw.attachmentId() != null && !raw.attachmentId().isEmpty()
                && !raw.attachmentId().equals(installedId.toString())) {
            return SlotCalibration.ZERO;
        }
        return raw;
    }

    public static Map<CalibrationSlot, SlotCalibration> readAllValidated(@Nullable ItemStack gunStack) {
        EnumMap<CalibrationSlot, SlotCalibration> map = new EnumMap<>(CalibrationSlot.class);
        if (gunStack == null || gunStack.isEmpty() || !gunStack.hasTag()) {
            return map;
        }
        CompoundTag root = gunStack.getTag();
        if (root == null || !root.contains(ROOT_TAG, Tag.TAG_COMPOUND)) {
            return map;
        }
        for (CalibrationSlot slot : CalibrationSlot.values()) {
            SlotCalibration cal = readValidated(gunStack, slot);
            if (cal.isNonZero()) {
                map.put(slot, cal);
            }
        }
        return map;
    }

    public static boolean hasAnyNonZero(@Nullable ItemStack gunStack) {
        if (gunStack == null || gunStack.isEmpty() || !gunStack.hasTag()) {
            return false;
        }
        CompoundTag root = gunStack.getTag();
        if (root == null || !root.contains(ROOT_TAG, Tag.TAG_COMPOUND)) {
            return false;
        }
        for (CalibrationSlot slot : CalibrationSlot.values()) {
            if (readValidated(gunStack, slot).isNonZero()) {
                return true;
            }
        }
        return false;
    }

    public static void write(
            @Nullable ItemStack gunStack,
            @Nullable CalibrationSlot slot,
            float offsetPx,
            float normalized,
            float travelScale,
            @Nullable ResourceLocation installedAttachmentId
    ) {
        if (gunStack == null || gunStack.isEmpty() || slot == null) {
            return;
        }
        float safePx = slot.clampHardPx(offsetPx);
        float safeNorm = clampNorm(normalized);
        float safeTravel = clamp01(travelScale);
        if (Math.abs(safePx) <= ZERO_EPS && Math.abs(safeNorm) <= ZERO_EPS) {
            clearSlot(gunStack, slot);
            return;
        }
        CompoundTag root = gunStack.getOrCreateTag();
        CompoundTag calRoot = root.contains(ROOT_TAG, Tag.TAG_COMPOUND)
                ? root.getCompound(ROOT_TAG)
                : new CompoundTag();
        CompoundTag entry = new CompoundTag();
        entry.putFloat(KEY_PX, safePx);
        entry.putFloat(KEY_NORM, safeNorm);
        entry.putFloat(KEY_TRAVEL, safeTravel);
        if (installedAttachmentId != null && !DefaultAssets.isEmptyAttachmentId(installedAttachmentId)) {
            entry.putString(KEY_ATTACHMENT, installedAttachmentId.toString());
        }
        calRoot.put(slot.nbtKey(), entry);
        root.put(ROOT_TAG, calRoot);
    }

    public static void clearSlot(@Nullable ItemStack gunStack, @Nullable AttachmentType type) {
        clearSlot(gunStack, CalibrationSlot.fromAttachmentType(type));
    }

    public static void clearSlot(@Nullable ItemStack gunStack, @Nullable CalibrationSlot slot) {
        if (gunStack == null || gunStack.isEmpty() || slot == null || !gunStack.hasTag()) {
            return;
        }
        CompoundTag root = gunStack.getTag();
        if (root == null || !root.contains(ROOT_TAG, Tag.TAG_COMPOUND)) {
            return;
        }
        CompoundTag calRoot = root.getCompound(ROOT_TAG);
        calRoot.remove(slot.nbtKey());
        if (calRoot.isEmpty()) {
            root.remove(ROOT_TAG);
        }
    }

    public static void clearAll(@Nullable ItemStack gunStack) {
        if (gunStack == null || gunStack.isEmpty() || !gunStack.hasTag()) {
            return;
        }
        CompoundTag root = gunStack.getTag();
        if (root != null) {
            root.remove(ROOT_TAG);
        }
    }

    public static float clampNorm(float norm) {
        if (!Float.isFinite(norm)) {
            return 0.0F;
        }
        return Math.max(-1.0F, Math.min(1.0F, norm));
    }

    public static float clamp01(float value) {
        if (!Float.isFinite(value)) {
            return 0.0F;
        }
        return Math.max(0.0F, Math.min(1.0F, value));
    }
}
