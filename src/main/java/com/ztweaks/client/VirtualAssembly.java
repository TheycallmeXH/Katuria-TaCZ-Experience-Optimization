package com.ztweaks.client;

import com.katuria.taczopt.calibration.AttachmentCalibrationData;
import com.katuria.taczopt.calibration.CalibrationConfig;
import com.katuria.taczopt.calibration.CalibrationSlot;
import com.tacz.guns.api.item.IAttachment;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.api.item.attachment.AttachmentType;
import com.tacz.guns.api.item.builder.AttachmentItemBuilder;
import com.ztweaks.config.ZtConfig;
import com.ztweaks.preset.PresetStore;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * 悬停虚拟装配状态：支持单配件、TACZ 1.2.0 增高架/变体，以及「整套预设」的实时 3D 预览。
 */
public final class VirtualAssembly {

    private enum Mode {
        NONE,
        ATTACHMENT,
        ADAPTER,
        VARIANT,
        PRESET,
        CALIBRATION
    }

    private static Mode mode = Mode.NONE;
    private static AttachmentType type = AttachmentType.NONE;
    @Nullable
    private static ResourceLocation targetId = null;
    @Nullable
    private static ItemStack candidate = null;
    @Nullable
    private static Map<String, String> presetAttachments = null;
    @Nullable
    private static Map<String, PresetStore.PresetCalibration> presetCalibration = null;
    @Nullable
    private static String presetLabel = null;
    @Nullable
    private static CalibrationSlot calSlot = null;
    private static float calOffsetPx = 0.0F;
    private static float calNorm = 0.0F;
    private static float calTravel = 0.0F;
    @Nullable
    private static ResourceLocation calAttachmentId = null;

    // 渲染管线每帧都会来问一次，按"基准枪 NBT + 预览目标"缓存克隆栈
    @Nullable
    private static ItemStack cachedClone = null;
    @Nullable
    private static ResourceLocation cachedGunId = null;
    @Nullable
    private static CompoundTag cachedBaseTag = null;

    private static int hits = 0;
    private static int builds = 0;

    private VirtualAssembly() {
    }

    /** 悬停候选配件时预览安装效果。 */
    public static void setPreview(AttachmentType slotType, @Nullable ItemStack candidateStack) {
        ResourceLocation id = attachmentIdOf(candidateStack);
        if (id == null || slotType == AttachmentType.NONE) {
            clear();
            return;
        }
        if (mode == Mode.ATTACHMENT && slotType == type && Objects.equals(id, targetId)) {
            return;
        }
        mode = Mode.ATTACHMENT;
        type = slotType;
        targetId = id;
        candidate = candidateStack.copy();
        presetAttachments = null;
        presetLabel = null;
        invalidate();
    }

    /** 悬停 TACZ 1.2.0 槽位适配器（瞄准镜增高架）时实时预览 3D 效果。 */
    public static void setAdapterPreview(AttachmentType slotType, @Nullable ResourceLocation adapterId) {
        if (slotType == AttachmentType.NONE) {
            clear();
            return;
        }
        if (mode == Mode.ADAPTER && slotType == type && Objects.equals(adapterId, targetId)) {
            return;
        }
        mode = Mode.ADAPTER;
        type = slotType;
        targetId = adapterId;
        candidate = null;
        presetAttachments = null;
        presetLabel = null;
        invalidate();
    }

    /** 悬停 TACZ 1.2.0 配件变体时实时预览 3D 效果。 */
    public static void setVariantPreview(AttachmentType slotType, @Nullable ResourceLocation variantId) {
        if (slotType == AttachmentType.NONE) {
            clear();
            return;
        }
        if (mode == Mode.VARIANT && slotType == type && Objects.equals(variantId, targetId)) {
            return;
        }
        mode = Mode.VARIANT;
        type = slotType;
        targetId = variantId;
        candidate = null;
        presetAttachments = null;
        presetLabel = null;
        invalidate();
    }

    /** 悬停预设管理器中的某份预设时，在 3D 武器上整套实时预览所有配件。 */
    public static void setPresetPreview(@Nullable String name, @Nullable Map<String, String> attachments) {
        setPresetPreview(name, attachments, null);
    }

    /** 悬停预设管理器中的某份预设时，在 3D 武器上整套实时预览所有配件与精校偏移。 */
    public static void setPresetPreview(
            @Nullable String name,
            @Nullable Map<String, String> attachments,
            @Nullable Map<String, PresetStore.PresetCalibration> calibration
    ) {
        if (attachments == null) {
            clear();
            return;
        }
        if (mode == Mode.PRESET && Objects.equals(presetLabel, name)
                && Objects.equals(presetAttachments, attachments)
                && Objects.equals(presetCalibration, calibration)) {
            return;
        }
        mode = Mode.PRESET;
        type = AttachmentType.NONE;
        targetId = null;
        candidate = null;
        presetAttachments = new LinkedHashMap<>(attachments);
        presetCalibration = calibration == null ? null : new LinkedHashMap<>(calibration);
        presetLabel = name;
        calSlot = null;
        invalidate();
    }

    /** 拖拽实验性导轨/托芯精校滑块时实时预览 3D 偏移与属性对比。 */
    public static void setCalibrationPreview(
            @Nullable CalibrationSlot slot,
            float offsetPx,
            float norm,
            float travelScale,
            @Nullable ResourceLocation attachmentId
    ) {
        if (slot == null) {
            clear();
            return;
        }
        if (mode == Mode.CALIBRATION && calSlot == slot
                && Math.abs(calOffsetPx - offsetPx) < 1.0E-4F
                && Math.abs(calNorm - norm) < 1.0E-4F
                && Objects.equals(calAttachmentId, attachmentId)) {
            return;
        }
        mode = Mode.CALIBRATION;
        type = slot.attachmentType();
        targetId = attachmentId;
        candidate = null;
        presetAttachments = null;
        presetCalibration = null;
        presetLabel = null;
        calSlot = slot;
        calOffsetPx = offsetPx;
        calNorm = norm;
        calTravel = travelScale;
        calAttachmentId = attachmentId;
        invalidate();
    }

    public static boolean isCalibrationPreviewActive() {
        return mode == Mode.CALIBRATION && calSlot != null;
    }

    /** 取消预览，立刻还原为真枪。 */
    public static void clear() {
        if (mode == Mode.NONE && type == AttachmentType.NONE && targetId == null
                && presetAttachments == null && presetCalibration == null
                && calSlot == null && cachedClone == null) {
            return;
        }
        mode = Mode.NONE;
        type = AttachmentType.NONE;
        targetId = null;
        candidate = null;
        presetAttachments = null;
        presetCalibration = null;
        presetLabel = null;
        calSlot = null;
        calOffsetPx = 0.0F;
        calNorm = 0.0F;
        calTravel = 0.0F;
        calAttachmentId = null;
        invalidate();
    }

    /** 供渲染入口 mixin 调用：返回该帧应当渲染的枪栈。 */
    public static ItemStack previewStack(ItemStack incoming) {
        if (mode != Mode.CALIBRATION && !ZtConfig.VIRTUAL_ASSEMBLY.get()) {
            return incoming;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (!(minecraft.screen instanceof ZtRefitScreen)) {
            return incoming;
        }
        if (mode == Mode.NONE) {
            return incoming;
        }
        if (mode != Mode.PRESET && type == AttachmentType.NONE) {
            return incoming;
        }
        if (mode == Mode.ATTACHMENT && candidate == null) {
            return incoming;
        }
        if (mode == Mode.PRESET && presetAttachments == null) {
            return incoming;
        }
        if (mode == Mode.CALIBRATION && (calSlot == null || !CalibrationConfig.isClientFeatureActive())) {
            return incoming;
        }
        hits++;
        IGun iGun = IGun.getIGunOrNull(incoming);
        LocalPlayer player = minecraft.player;
        if (iGun == null || player == null) {
            return incoming;
        }
        ItemStack mainHand = player.getMainHandItem();
        IGun mainGun = IGun.getIGunOrNull(mainHand);
        if (mainGun == null) {
            return incoming;
        }
        ResourceLocation gunId = iGun.getGunId(incoming);
        if (!gunId.equals(mainGun.getGunId(mainHand))) {
            return incoming;
        }
        if (mode != Mode.PRESET && !iGun.allowAttachmentType(incoming, type)) {
            return incoming;
        }

        CompoundTag baseTag = incoming.getTag();
        if (cachedClone != null && gunId.equals(cachedGunId) && Objects.equals(cachedBaseTag, baseTag)) {
            return cachedClone;
        }
        try {
            ItemStack clone = incoming.copy();
            switch (mode) {
                case ATTACHMENT -> iGun.installAttachment(clone, candidate);
                case ADAPTER -> Tacz120Compat.applySlotAdapterToClone(clone, type, targetId);
                case VARIANT -> Tacz120Compat.applyVariantToClone(clone, iGun, type, targetId);
                case PRESET -> {
                    AttachmentCalibrationData.clearAll(clone);
                    for (AttachmentType slotType : AttachmentType.values()) {
                        if (slotType == AttachmentType.NONE || !iGun.allowAttachmentType(clone, slotType)) {
                            continue;
                        }
                        String want = presetAttachments.get(slotType.name());
                        if (want == null) {
                            iGun.unloadAttachment(clone, slotType);
                        } else {
                            ResourceLocation id = Tacz120Compat.presetAttachment(want, slotType);
                            if (id != null) {
                                ItemStack att = AttachmentItemBuilder.create().setId(id).build();
                                if (iGun.allowAttachment(clone, att)) {
                                    iGun.installAttachment(clone, att);
                                }
                            }
                        }
                    }
                    if (presetCalibration != null && CalibrationConfig.isClientFeatureActive()) {
                        for (CalibrationSlot cSlot : CalibrationSlot.values()) {
                            PresetStore.PresetCalibration pc = presetCalibration.get(cSlot.nbtKey());
                            if (pc != null && (Math.abs(pc.px) > 1.0E-4F || Math.abs(pc.norm) > 1.0E-4F)) {
                                ResourceLocation installedId = iGun.getAttachmentId(clone, cSlot.attachmentType());
                                if (installedId != null) {
                                    AttachmentCalibrationData.write(
                                            clone, cSlot, pc.px, pc.norm, pc.travel, installedId);
                                }
                            }
                        }
                    }
                }
                case CALIBRATION -> {
                    if (calSlot != null) {
                        if (Math.abs(calOffsetPx) <= 1.0E-4F && Math.abs(calNorm) <= 1.0E-4F) {
                            AttachmentCalibrationData.clearSlot(clone, calSlot);
                        } else {
                            ResourceLocation attId = calAttachmentId != null
                                    ? calAttachmentId
                                    : iGun.getAttachmentId(clone, calSlot.attachmentType());
                            AttachmentCalibrationData.write(clone, calSlot, calOffsetPx, calNorm, calTravel, attId);
                        }
                    }
                }
                default -> {
                    return incoming;
                }
            }
            cachedClone = clone;
            cachedGunId = gunId;
            cachedBaseTag = baseTag == null ? null : baseTag.copy();
            builds++;
            return clone;
        } catch (RuntimeException e) {
            clear();
            return incoming;
        }
    }

    public static int hits() {
        return hits;
    }

    public static int builds() {
        return builds;
    }

    public static String previewName() {
        if (mode == Mode.NONE) {
            return "-";
        }
        if (mode == Mode.PRESET) {
            return "preset:" + (presetLabel == null ? "?" : presetLabel);
        }
        if (targetId == null) {
            return mode == Mode.ADAPTER ? "adapter:none" : "variant:default";
        }
        return targetId.getPath();
    }

    private static void invalidate() {
        cachedClone = null;
        cachedGunId = null;
        cachedBaseTag = null;
    }

    @Nullable
    private static ResourceLocation attachmentIdOf(@Nullable ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return null;
        }
        IAttachment attachment = IAttachment.getIAttachmentOrNull(stack);
        return attachment == null ? null : attachment.getAttachmentId(stack);
    }
}
