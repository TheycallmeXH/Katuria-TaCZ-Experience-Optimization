package com.katuria.taczopt.calibration;

import com.tacz.guns.api.item.attachment.AttachmentType;
import javax.annotation.Nullable;

/**
 * Supported firearm attachment slots for rail / AR buffer-tube calibration.
 */
public enum CalibrationSlot {
    GRIP(AttachmentType.GRIP, "grip", -6.5F, 6.5F, 4.5F),
    STOCK(AttachmentType.STOCK, "stock", -4.0F, 7.0F, 3.2F),
    SCOPE(AttachmentType.SCOPE, "scope", -9.0F, 9.0F, 5.0F);

    private final AttachmentType attachmentType;
    private final String nbtKey;
    private final float hardMinPx;
    private final float hardMaxPx;
    private final float referenceTravelPx;

    CalibrationSlot(
            AttachmentType attachmentType,
            String nbtKey,
            float hardMinPx,
            float hardMaxPx,
            float referenceTravelPx
    ) {
        this.attachmentType = attachmentType;
        this.nbtKey = nbtKey;
        this.hardMinPx = hardMinPx;
        this.hardMaxPx = hardMaxPx;
        this.referenceTravelPx = referenceTravelPx;
    }

    public AttachmentType attachmentType() {
        return attachmentType;
    }

    public String nbtKey() {
        return nbtKey;
    }

    public float hardMinPx() {
        return hardMinPx;
    }

    public float hardMaxPx() {
        return hardMaxPx;
    }

    public float referenceTravelPx() {
        return referenceTravelPx;
    }

    public float clampHardPx(float px) {
        if (!Float.isFinite(px)) {
            return 0.0F;
        }
        return Math.max(hardMinPx, Math.min(hardMaxPx, px));
    }

    @Nullable
    public static CalibrationSlot fromAttachmentType(@Nullable AttachmentType type) {
        if (type == null) {
            return null;
        }
        return switch (type) {
            case GRIP -> GRIP;
            case STOCK -> STOCK;
            case SCOPE -> SCOPE;
            default -> null;
        };
    }

    @Nullable
    public static CalibrationSlot fromNbtKey(@Nullable String key) {
        if (key == null || key.isEmpty()) {
            return null;
        }
        for (CalibrationSlot slot : values()) {
            if (slot.nbtKey.equalsIgnoreCase(key) || slot.name().equalsIgnoreCase(key)) {
                return slot;
            }
        }
        return null;
    }

    @Nullable
    public static CalibrationSlot fromOrdinal(int ordinal) {
        CalibrationSlot[] all = values();
        return (ordinal >= 0 && ordinal < all.length) ? all[ordinal] : null;
    }
}
