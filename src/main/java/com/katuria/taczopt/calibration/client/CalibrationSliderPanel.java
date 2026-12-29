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
    private float lastDetentOffsetPx = Float.NaN;
    private int panelLeft = 0;
    private int panelWidth = 0;
    private int panelTop = 0;
    private int panelHeight = 0;

    // Layout rects (in base drawer coordinates before drawerOffsetX animation)
    private int trackX, trackY, trackW, trackH;
    private int snapX, snapY, snapW, snapH;
    private int resetX, resetY, resetW, resetH;

    public void refresh(@Nullable ItemStack gunStack, @Nullable AttachmentType activeSlot, int left, int width, int topY) {
        this.panelLeft = left;
        this.panelWidth = width;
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
            this.lastDetentOffsetPx = Float.NaN;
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
        this.resetW = 24;
        this.resetH = 9;
        this.resetX = left + width - this.resetW;
        this.resetY = topY + 2;

        this.snapW = 24;
        this.snapH = 9;
        this.snapX = this.resetX - this.snapW - 2;
        this.snapY = topY + 2;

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
        this.lastDetentOffsetPx = Float.NaN;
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

        // 1. Header row: [实验性] 导轨/托芯精校 + offset value + [吸附/自由] + [复位]
        String titleKey = slot == CalibrationSlot.STOCK
                ? "gui.katuria_tacz_opt.calibration.title.stock"
                : "gui.katuria_tacz_opt.calibration.title.rail";
        String title = I18n.get(titleKey);
        String valText = String.format(Locale.ROOT, "%+.2fu", currentOffsetPx);
        int valColor = Math.abs(currentOffsetPx) <= 0.01F ? ZtUi.TEXT_DIM : ZtUi.ACCENT_LIGHT;
        boolean effectiveSnap = isEffectiveSnapEnabled();

        PoseStack pose = graphics.pose();
        pose.pushPose();
        pose.translate(left, panelTop + 3.0F, 0.0F);
        pose.scale(0.70F, 0.70F, 1.0F);
        graphics.drawString(font, title, 0, 0, ZtUi.ACCENT_LIGHT, false);
        pose.popPose();

        int sx = snapX + dx;
        int sy = snapY;
        int rx = resetX + dx;
        int ry = resetY;
        int valW = Math.round(font.width(valText) * 0.68F);
        pose.pushPose();
        pose.translate(sx - valW - 4.0F, panelTop + 3.0F, 0.0F);
        pose.scale(0.68F, 0.68F, 1.0F);
        graphics.drawString(font, valText, 0, 0, valColor, false);
        pose.popPose();

        // Clickable [吸附/自由] pill (Shift temporarily flips state)
        boolean snapHover = mouseX >= sx && mouseX < sx + snapW && mouseY >= sy && mouseY < sy + snapH;
        int snapBg = effectiveSnap
                ? (snapHover ? withAlpha(ZtUi.ACCENT, 0x66) : withAlpha(ZtUi.ACCENT, 0x3A))
                : (snapHover ? withAlpha(ZtUi.ACCENT, 0x35) : ZtUi.BADGE_BG);
        int snapBorder = effectiveSnap ? ZtUi.ACCENT : (snapHover ? ZtUi.ACCENT : ZtUi.HAIRLINE);
        int snapFg = effectiveSnap ? ZtUi.TEXT : (snapHover ? ZtUi.TEXT : ZtUi.TEXT_DIM);
        ZtUi.roundedFill(graphics, sx, sy, snapW, snapH, snapBg);
        ZtUi.roundedBorder(graphics, sx, sy, snapW, snapH, snapBorder);
        String snapLabel = I18n.get(effectiveSnap
                ? "gui.katuria_tacz_opt.calibration.mode.snap"
                : "gui.katuria_tacz_opt.calibration.mode.free");
        pose.pushPose();
        pose.translate(sx + snapW / 2.0F, sy + 1.8F, 0.0F);
        pose.scale(0.64F, 0.64F, 1.0F);
        graphics.drawCenteredString(font, snapLabel, 0, 0, snapFg);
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
        pose.scale(0.64F, 0.64F, 1.0F);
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

        // Discrete detent ticks from bounds.buildNotchStops()
        float[] stops = bounds.buildNotchStops();
        if (stops.length <= 32) {
            int tickColor = effectiveSnap ? 0x88FFFFFF : 0x40FFFFFF;
            for (float stop : stops) {
                if (Math.abs(stop) < 1.0E-3F) {
                    continue;
                }
                int px = offsetToScreenX(stop, tx);
                boolean activeStop = effectiveSnap && Math.abs(stop - currentOffsetPx) <= 0.03F;
                if (activeStop) {
                    graphics.fill(px, ty + 1, px + 1, ty + trackH - 1, ZtUi.ACCENT_LIGHT);
                } else {
                    graphics.fill(px, grooveY + 1, px + 1, grooveY + grooveH - 1, tickColor);
                }
            }
        }

        // Zero-point tick
        int zeroX = offsetToScreenX(0.0F, tx);
        graphics.fill(zeroX, ty, zeroX + 1, ty + trackH, 0xCCFFFFFF);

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
        int sx = snapX + dx;
        if (mouseX >= sx && mouseX < sx + snapW && mouseY >= snapY && mouseY < snapY + snapH) {
            CalibrationConfig.snapToNotches = !CalibrationConfig.snapToNotches;
            CalibrationConfig.saveClientToSpecAndBake();
            if (isEffectiveSnapEnabled()) {
                float snapped = bounds.snapOffsetPx(currentOffsetPx);
                if (Math.abs(snapped - currentOffsetPx) > 1.0E-3F) {
                    currentOffsetPx = snapped;
                    commitToServer(player);
                }
            }
            playClickSound();
            return true;
        }
        int rx = resetX + dx;
        if (mouseX >= rx && mouseX < rx + resetW && mouseY >= resetY && mouseY < resetY + resetH) {
            currentOffsetPx = 0.0F;
            lastDetentOffsetPx = 0.0F;
            dragging = false;
            commitToServer(player);
            playClickSound();
            return true;
        }
        int tx = trackX + dx;
        if (mouseX >= tx - 4 && mouseX <= tx + trackW + 4 && mouseY >= trackY - 3 && mouseY <= trackY + trackH + 3) {
            dragging = true;
            lastDetentOffsetPx = currentOffsetPx;
            updateFromMouseX(mouseX, tx);
            pushLivePreview();
            return true;
        }
        return false;
    }

    public boolean mouseScrolled(double mouseX, double mouseY, double delta, int dx, LocalPlayer player) {
        if (!isAdjustable() || player == null || Math.abs(delta) < 1.0E-4) {
            return false;
        }
        int px = panelLeft + dx;
        if (mouseX < px || mouseX > px + panelWidth || mouseY < panelTop || mouseY > panelTop + panelHeight) {
            return false;
        }
        // Scroll up (+delta) moves forward/collapse (-1) or rearward/extend? Standard UI: scroll up increases right (+1)
        int dir = delta > 0.0 ? 1 : -1;
        float nextPx = bounds.stepOffsetPx(currentOffsetPx, dir, isEffectiveSnapEnabled());
        if (Math.abs(nextPx - currentOffsetPx) > 1.0E-4F) {
            currentOffsetPx = nextPx;
            lastDetentOffsetPx = nextPx;
            commitToServer(player);
            pushLivePreview();
            playDetentSound();
        }
        return true;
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

    private boolean isEffectiveSnapEnabled() {
        return CalibrationConfig.snapToNotches ^ Screen.hasShiftDown();
    }

    private void updateFromMouseX(double mouseX, int tx) {
        float t = (float) ((mouseX - tx) / Math.max(1.0, (double) trackW));
        t = Math.max(0.0F, Math.min(1.0F, t));
        float rawPx = bounds.minOffsetPx() + t * bounds.totalTravelPx();

        boolean shouldSnap = isEffectiveSnapEnabled();
        float nextPx = shouldSnap ? bounds.snapOffsetPx(rawPx) : bounds.clampOffsetPx(rawPx);
        // Subtle magnetic center detent around 0 when dragging freehand
        if (!shouldSnap && Math.abs(nextPx) < 0.10F) {
            nextPx = 0.0F;
        }
        if (shouldSnap && Float.isFinite(lastDetentOffsetPx) && Math.abs(nextPx - lastDetentOffsetPx) > 0.02F) {
            playDetentSound();
            lastDetentOffsetPx = nextPx;
        } else if (!Float.isFinite(lastDetentOffsetPx)) {
            lastDetentOffsetPx = nextPx;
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

    private static void playDetentSound() {
        Minecraft.getInstance().getSoundManager()
                .play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), 1.72F, 0.14F));
    }

    private static int withAlpha(int argb, int alpha) {
        return (argb & 0x00FFFFFF) | ((alpha & 0xFF) << 24);
    }
}
