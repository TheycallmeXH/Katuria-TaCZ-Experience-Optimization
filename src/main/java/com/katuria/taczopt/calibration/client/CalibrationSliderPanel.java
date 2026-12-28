package com.katuria.taczopt.calibration.client;

import com.katuria.taczopt.calibration.AttachmentCalibrationData;
import com.katuria.taczopt.calibration.CalibrationConfig;
import com.katuria.taczopt.calibration.CalibrationNetwork;
import com.katuria.taczopt.calibration.CalibrationSlot;
import com.mojang.blaze3d.vertex.PoseStack;
import com.tacz.guns.api.DefaultAssets;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.api.item.attachment.AttachmentType;
import com.ztweaks.client.VirtualAssembly;
import com.ztweaks.client.ZtUi;
import java.util.Locale;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;

/**
 * Compact military-style rail &amp; AR buffer-tube calibration slider widget embedded inside
 * Z-Tweaks's right-hand attachment drawer sub-panel.
 * <p>
 * Clearly tagged as {@code [Experimental] / [实验性]}, supports smooth stepless dragging plus
 * Picatinny / 6-stop AR snapping (toggleable via config or holding {@code Shift}), real-time 3D
 * gun &amp; stat preview via {@link VirtualAssembly}, and single-click reset to stock zero.
 */
public final class CalibrationSliderPanel {
    private static final int FULL_HEIGHT = 40;
    private static final int INFO_HEIGHT = 15;

    @Nullable
    private CalibrationSlot slot = null;
    @Nullable
    private ResourceLocation attachmentId = null;
    private RailGeometryAnalyzer.RailBounds bounds =
            RailGeometryAnalyzer.RailBounds.nonAdjustable(RailGeometryAnalyzer.Reason.NO_ATTACHMENT);

    private boolean visible = false;
    private boolean dragging = false;
    private float currentOffsetPx = 0.0F;
    private int panelTop = 0;
    private int panelHeight = 0;

    // Layout rects (in base drawer coordinates before drawerOffsetX animation)
    private int trackX, trackY, trackW, trackH;
    private int resetX, resetY, resetW, resetH;

    public void refresh(@Nullable ItemStack gunStack, @Nullable AttachmentType activeSlot, int left, int width, int topY) {
        this.panelTop = topY;
        this.slot = CalibrationSlot.fromAttachmentType(activeSlot);
        if (!CalibrationConfig.isClientFeatureActive() || this.slot == null || gunStack == null || gunStack.isEmpty()) {
            resetHidden();
            return;
        }
        IGun iGun = IGun.getIGunOrNull(gunStack);
        if (iGun == null) {
            resetHidden();
            return;
        }
        ResourceLocation attId = iGun.getAttachmentId(gunStack, this.slot.attachmentType());
        if (attId == null || DefaultAssets.isEmptyAttachmentId(attId)) {
            resetHidden();
            return;
        }
        this.attachmentId = attId;
        this.bounds = RailGeometryAnalyzer.analyze(gunStack, this.slot);
        this.visible = true;

        if (!this.bounds.adjustable()) {
            this.dragging = false;
            this.currentOffsetPx = 0.0F;
            this.panelHeight = INFO_HEIGHT;
            return;
        }

        if (!this.dragging) {
            AttachmentCalibrationData.SlotCalibration saved =
                    AttachmentCalibrationData.readValidated(gunStack, this.slot);
            this.currentOffsetPx = this.bounds.clampOffsetPx(saved.offsetPx());
        } else {
            this.currentOffsetPx = this.bounds.clampOffsetPx(this.currentOffsetPx);
        }

        this.panelHeight = FULL_HEIGHT;
        this.resetW = 28;
        this.resetH = 9;
        this.resetX = left + width - this.resetW;
        this.resetY = topY + 2;

        this.trackX = left + 16;
        this.trackY = topY + 16;
        this.trackW = Math.max(36, width - 32);
        this.trackH = 8;
    }

    private void resetHidden() {
        this.visible = false;
        this.dragging = false;
        this.panelHeight = 0;
        this.attachmentId = null;
        this.currentOffsetPx = 0.0F;
        this.bounds = RailGeometryAnalyzer.RailBounds.nonAdjustable(RailGeometryAnalyzer.Reason.NO_ATTACHMENT);
    }

    public int height() {
        return visible ? panelHeight : 0;
    }

    public boolean isVisible() {
        return visible;
    }

    public boolean isAdjustable() {
        return visible && bounds.adjustable() && slot != null;
    }

    public boolean isDragging() {
        return dragging && isAdjustable();
    }

    public float currentOffsetPx() {
        return currentOffsetPx;
    }

    @Nullable
    public CalibrationSlot slot() {
        return slot;
    }

    public void cancelDrag() {
        this.dragging = false;
    }

    public void render(GuiGraphics graphics, Font font, int drawerLeft, int drawerWidth, int dx, int mouseX, int mouseY) {
        if (!visible || slot == null) {
            return;
        }
        int left = drawerLeft + 5;
        int w = drawerWidth - 10;

        if (!bounds.adjustable()) {
            String msgKey = switch (bounds.reason()) {
                case NON_AR_STOCK -> "gui.katuria_tacz_opt.calibration.unavailable.non_ar_stock";
                case PISTOL_SLIDE_OPTIC -> "gui.katuria_tacz_opt.calibration.unavailable.pistol_slide";
                default -> "gui.katuria_tacz_opt.calibration.unavailable.short_rail";
            };
            String msg = I18n.get(msgKey);
            PoseStack pose = graphics.pose();
            pose.pushPose();
            pose.translate(left, panelTop + 3.0F, 0.0F);
            pose.scale(0.68F, 0.68F, 1.0F);
            graphics.drawString(font, msg, 0, 0, ZtUi.TEXT_MUTED, false);
            pose.popPose();
            return;
        }

        // 1. Header row: [实验性] 导轨/托芯精校 + offset value + [复位]
        String titleKey = slot == CalibrationSlot.STOCK
                ? "gui.katuria_tacz_opt.calibration.title.stock"
                : "gui.katuria_tacz_opt.calibration.title.rail";
        String title = I18n.get(titleKey);
        String valText = String.format(Locale.ROOT, "%+.2fu", currentOffsetPx);
        int valColor = Math.abs(currentOffsetPx) <= 0.01F ? ZtUi.TEXT_DIM : ZtUi.ACCENT_LIGHT;

        PoseStack pose = graphics.pose();
        pose.pushPose();
        pose.translate(left, panelTop + 3.0F, 0.0F);
        pose.scale(0.72F, 0.72F, 1.0F);
        graphics.drawString(font, title, 0, 0, ZtUi.ACCENT_LIGHT, false);
        pose.popPose();

        int rx = resetX + dx;
        int ry = resetY;
        int valW = Math.round(font.width(valText) * 0.72F);
        pose.pushPose();
        pose.translate(rx - valW - 5.0F, panelTop + 3.0F, 0.0F);
        pose.scale(0.72F, 0.72F, 1.0F);
        graphics.drawString(font, valText, 0, 0, valColor, false);
        pose.popPose();

        boolean resetHover = mouseX >= rx && mouseX < rx + resetW && mouseY >= ry && mouseY < ry + resetH;
        boolean hasOffset = Math.abs(currentOffsetPx) > 0.01F;
        int resetBg = hasOffset
                ? (resetHover ? withAlpha(ZtUi.ACCENT, 0x55) : ZtUi.BADGE_BG)
                : withAlpha(ZtUi.PANEL_BOTTOM, 0x60);
        int resetBorder = hasOffset ? (resetHover ? ZtUi.ACCENT : ZtUi.HAIRLINE) : withAlpha(ZtUi.HAIRLINE, 0x44);
        int resetFg = hasOffset ? (resetHover ? ZtUi.TEXT : ZtUi.TEXT_DIM) : ZtUi.TEXT_MUTED;
        ZtUi.roundedFill(graphics, rx, ry, resetW, resetH, resetBg);
        ZtUi.roundedBorder(graphics, rx, ry, resetW, resetH, resetBorder);
        pose.pushPose();
        pose.translate(rx + resetW / 2.0F, ry + 1.8F, 0.0F);
        pose.scale(0.68F, 0.68F, 1.0F);
        graphics.drawCenteredString(font, I18n.get("gui.katuria_tacz_opt.calibration.reset"), 0, 0, resetFg);
        pose.popPose();

        // 2. Track bar + end labels + zero tick + notch marks + draggable thumb
        int tx = trackX + dx;
        int ty = trackY;
        String leftLabel = I18n.get(slot == CalibrationSlot.STOCK
                ? "gui.katuria_tacz_opt.calibration.dir.collapse"
                : "gui.katuria_tacz_opt.calibration.dir.forward");
        String rightLabel = I18n.get(slot == CalibrationSlot.STOCK
                ? "gui.katuria_tacz_opt.calibration.dir.extend"
                : "gui.katuria_tacz_opt.calibration.dir.rearward");

        pose.pushPose();
        pose.translate(left, ty + 1.5F, 0.0F);
        pose.scale(0.68F, 0.68F, 1.0F);
        graphics.drawString(font, leftLabel, 0, 0, ZtUi.TEXT_DIM, false);
        pose.popPose();

        int rightLabelW = Math.round(font.width(rightLabel) * 0.68F);
        pose.pushPose();
        pose.translate(left + w - rightLabelW, ty + 1.5F, 0.0F);
        pose.scale(0.68F, 0.68F, 1.0F);
        graphics.drawString(font, rightLabel, 0, 0, ZtUi.TEXT_DIM, false);
        pose.popPose();

        // Track background
        int grooveY = ty + 2;
        int grooveH = 4;
        ZtUi.roundedFill(graphics, tx, grooveY, trackW, grooveH, 0xCC11161C);
        ZtUi.roundedBorder(graphics, tx, grooveY, trackW, grooveH, ZtUi.HAIRLINE);

        // Notch ticks along track
        float travel = bounds.totalTravelPx();
        if (travel > 1.0E-4F && bounds.notchStepPx() > 0.05F) {
            int maxTicks = 28;
            float step = bounds.notchStepPx();
            int tickCount = (int) Math.floor(travel / step);
            if (tickCount <= maxTicks) {
                for (float v = bounds.minOffsetPx(); v <= bounds.maxOffsetPx() + 1.0E-3F; v += step) {
                    int px = offsetToScreenX(v, tx);
                    graphics.fill(px, grooveY + 1, px + 1, grooveY + grooveH - 1, 0x44FFFFFF);
                }
            }
        }

        // Zero-point tick
        int zeroX = offsetToScreenX(0.0F, tx);
        graphics.fill(zeroX, ty, zeroX + 1, ty + trackH, 0xAAFFFFFF);

        // Filled bar between 0 and thumb
        int thumbX = offsetToScreenX(currentOffsetPx, tx);
        int fillMin = Math.min(zeroX, thumbX);
        int fillMax = Math.max(zeroX, thumbX);
        if (fillMax > fillMin) {
            graphics.fill(fillMin, grooveY + 1, fillMax, grooveY + grooveH - 1, withAlpha(ZtUi.ACCENT, 0xCC));
        }

        // Thumb knob
        boolean trackHover = mouseX >= tx - 3 && mouseX <= tx + trackW + 3 && mouseY >= ty - 2 && mouseY <= ty + trackH + 2;
        int thumbColor = (dragging || trackHover) ? 0xFFFFFFFF : ZtUi.ACCENT_LIGHT;
        graphics.fill(thumbX - 2, ty, thumbX + 3, ty + trackH, 0xFF0C1014);
        graphics.fill(thumbX - 1, ty + 1, thumbX + 2, ty + trackH - 1, thumbColor);

        // 3. Directional trade-off hint line
        String hint = buildTradeoffHint();
        pose.pushPose();
        pose.translate(left, panelTop + 29.0F, 0.0F);
        pose.scale(0.64F, 0.64F, 1.0F);
        graphics.drawString(font, hint, 0, 0, ZtUi.TEXT_MUTED, false);
        pose.popPose();
    }

    public boolean mouseClicked(double mouseX, double mouseY, int button, int dx, LocalPlayer player) {
        if (!isAdjustable() || button != 0 || player == null) {
            return false;
        }
        int rx = resetX + dx;
        if (mouseX >= rx && mouseX < rx + resetW && mouseY >= resetY && mouseY < resetY + resetH) {
            currentOffsetPx = 0.0F;
            dragging = false;
            commitToServer(player);
            playClickSound();
            return true;
        }
        int tx = trackX + dx;
        if (mouseX >= tx - 4 && mouseX <= tx + trackW + 4 && mouseY >= trackY - 3 && mouseY <= trackY + trackH + 3) {
            dragging = true;
            updateFromMouseX(mouseX, tx);
            pushLivePreview();
            return true;
        }
        return false;
    }

    public boolean mouseDragged(double mouseX, int dx) {
        if (!dragging || !isAdjustable()) {
            return false;
        }
        updateFromMouseX(mouseX, trackX + dx);
        pushLivePreview();
        return true;
    }

    public boolean mouseReleased(LocalPlayer player) {
        if (!dragging) {
            return false;
        }
        dragging = false;
        if (player != null && isAdjustable()) {
            commitToServer(player);
            playClickSound();
        }
        if (VirtualAssembly.isCalibrationPreviewActive()) {
            VirtualAssembly.clear();
        }
        return true;
    }

    public void pushLivePreview() {
        if (!isAdjustable() || slot == null) {
            return;
        }
        float norm = bounds.offsetPxToNormalized(currentOffsetPx);
        VirtualAssembly.setCalibrationPreview(slot, currentOffsetPx, norm, bounds.travelScale(), attachmentId);
    }

    private void commitToServer(LocalPlayer player) {
        if (slot == null) {
            return;
        }
        int gunSlot = player.getInventory().selected;
        float norm = bounds.offsetPxToNormalized(currentOffsetPx);
        float travel = bounds.travelScale();
        CalibrationNetwork.sendSetCalibration(gunSlot, slot, currentOffsetPx, norm, travel);

        // Optimistically mirror on local client stack for zero-flicker continuity until server NBT arrives
        ItemStack gun = player.getMainHandItem();
        if (Math.abs(currentOffsetPx) <= 1.0E-4F) {
            AttachmentCalibrationData.clearSlot(gun, slot);
        } else {
            AttachmentCalibrationData.write(gun, slot, currentOffsetPx, norm, travel, attachmentId);
        }
    }

    private void updateFromMouseX(double mouseX, int tx) {
        float t = (float) ((mouseX - tx) / Math.max(1.0, (double) trackW));
        t = Math.max(0.0F, Math.min(1.0F, t));
        float rawPx = bounds.minOffsetPx() + t * bounds.totalTravelPx();

        boolean shouldSnap = CalibrationConfig.snapToNotches ^ Screen.hasShiftDown();
        float nextPx = shouldSnap ? bounds.snapOffsetPx(rawPx) : bounds.clampOffsetPx(rawPx);
        // Subtle magnetic center detent around 0 when dragging freehand
        if (!shouldSnap && Math.abs(nextPx) < 0.08F) {
            nextPx = 0.0F;
        }
        this.currentOffsetPx = nextPx;
    }

    private int offsetToScreenX(float offsetPx, int tx) {
        float travel = bounds.totalTravelPx();
        if (travel <= 1.0E-4F) {
            return tx + trackW / 2;
        }
        float t = Math.max(0.0F, Math.min(1.0F, (offsetPx - bounds.minOffsetPx()) / travel));
        return tx + Math.round(t * trackW);
    }

    private String buildTradeoffHint() {
        if (slot == null) {
            return "";
        }
        if (CalibrationConfig.getEffectiveStatScale(true) <= 1.0E-4) {
            return I18n.get("gui.katuria_tacz_opt.calibration.hint.cosmetic_only");
        }
        if (Math.abs(currentOffsetPx) <= 0.01F) {
            return I18n.get("gui.katuria_tacz_opt.calibration.hint.shift_snap");
        }
        return switch (slot) {
            case GRIP -> I18n.get(currentOffsetPx < 0.0F
                    ? "gui.katuria_tacz_opt.calibration.hint.grip_forward"
                    : "gui.katuria_tacz_opt.calibration.hint.grip_rearward");
            case STOCK -> I18n.get(currentOffsetPx > 0.0F
                    ? "gui.katuria_tacz_opt.calibration.hint.stock_extend"
                    : "gui.katuria_tacz_opt.calibration.hint.stock_collapse");
            case SCOPE -> I18n.get(currentOffsetPx < 0.0F
                    ? "gui.katuria_tacz_opt.calibration.hint.scope_forward"
                    : "gui.katuria_tacz_opt.calibration.hint.scope_rearward");
        };
    }

    private static void playClickSound() {
        Minecraft.getInstance().getSoundManager()
                .play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), 1.35F, 0.25F));
    }

    private static int withAlpha(int argb, int alpha) {
        return (argb & 0x00FFFFFF) | ((alpha & 0xFF) << 24);
    }
}
