package com.katuria.taczopt.magcheck.client;

import com.katuria.taczopt.magcheck.MagCheckConfig;
import com.katuria.taczopt.magcheck.MagCheckHudModel;
import com.katuria.taczopt.magcheck.MagCheckHudSnapshot;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.ztweaks.client.ZtUi;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.EventPriority;

/**
 * Floating dynamic holographic HUD overlay for the Experimental Tactical Magazine Check.
 * <p>
 * Renders a dark translucent frosted pill with corner accent brackets, holographic scanline
 * shimmer, a crisp slanted curved magazine silhouette (inspired by Z-Tweaks' magazine icon) with
 * live color-interpolated fill bar, Tarkov-style qualitative / exact / combined readouts, a
 * chambered {@code +1} badge, and a thin leader line anchoring to the projected 2D magazine bone.
 * <p>
 * Listens to {@link RenderGuiEvent.Post} so TaCZ / TaCZ-Labs crosshair suppression never hides the
 * overlay.
 */
public final class MagCheckHudOverlay {
    private static final int PAD_X = 8;
    private static final int PAD_Y = 5;
    private static final int MAG_ICON_W = 14;
    private static final int MAG_ICON_H = 20;
    private static final int ICON_TEXT_GAP = 8;
    private static final int PANEL_MIN_H = 30;
    private static final int CHAMBER_GOLD_RGB = 0xF5C86A;
    private static final int TEXT_PRIMARY_RGB = 0xEEF6FF;
    private static final int TEXT_SECONDARY_RGB = 0x9FB2C4;
    private static final int PANEL_BG_TOP_RGB = 0x0E151E;
    private static final int PANEL_BG_BOT_RGB = 0x080D13;

    private static final MagCheckHudModel MODEL = new MagCheckHudModel();
    private static long lastFrameNanos = 0L;
    private static int cachedLogicalWidth = 0;

    private MagCheckHudOverlay() {
    }

    public static void register() {
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOW, false, MagCheckHudOverlay::onRenderGuiPost);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, MagCheckHudOverlay::onLoggingOut);
    }

    private static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        MODEL.reset();
        lastFrameNanos = 0L;
        cachedLogicalWidth = 0;
    }

    private static void onRenderGuiPost(RenderGuiEvent.Post event) {
        if (!MagCheckConfig.enabled || !MagCheckConfig.showHud) {
            MODEL.reset();
            lastFrameNanos = 0L;
            cachedLogicalWidth = 0;
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.options.hideGui || mc.screen != null) {
            MODEL.reset();
            lastFrameNanos = 0L;
            cachedLogicalWidth = 0;
            return;
        }

        Font font = mc.font;
        if (font == null) {
            return;
        }

        MagCheckHudSnapshot snapshot = MagCheckClientRuntime.getHudSnapshot();
        if (snapshot == null) {
            snapshot = MagCheckHudSnapshot.INACTIVE;
        }

        long now = System.nanoTime();
        float dt = lastFrameNanos == 0L ? (1.0F / 60.0F) : (float) ((now - lastFrameNanos) * 1.0e-9);
        lastFrameNanos = now;

        MagCheckConfig.ReadoutMode mode = MagCheckConfig.readoutMode != null
                ? MagCheckConfig.readoutMode
                : MagCheckConfig.ReadoutMode.BOTH;

        // Pre-measure logical pill size so spring clamping & dead-zone avoidance use exact bounds.
        String chamberLabel = "+1";
        int logicalW;
        if (snapshot.active()) {
            MagCheckHudModel.AmmoTier previewTier = MagCheckHudModel.classifyTier(
                    Math.max(0, snapshot.ammoInMag()),
                    Math.max(0, snapshot.maxMagCapacity())
            );
            String tierLabel = Component.translatable(previewTier.translationKey()).getString();
            String exactCur = Integer.toString(Math.max(0, snapshot.ammoInMag()));
            String exactMax = formatMaxAmmo(mode, Math.max(0, snapshot.maxMagCapacity()));
            int chamberPillW = snapshot.bulletInBarrel() ? (font.width(chamberLabel) + 12) : 0;
            int textBlockW = computeTextBlockWidth(font, mode, tierLabel, exactCur, exactMax, chamberPillW);
            logicalW = PAD_X + MAG_ICON_W + ICON_TEXT_GAP + textBlockW + PAD_X;
            cachedLogicalWidth = logicalW;
        } else {
            logicalW = cachedLogicalWidth > 0 ? cachedLogicalWidth : 104;
        }
        int logicalH = Math.max(PANEL_MIN_H, PAD_Y * 2 + MAG_ICON_H);

        float scale = clampScale((float) MagCheckConfig.hudScale);
        int screenW = mc.getWindow().getGuiScaledWidth();
        int screenH = mc.getWindow().getGuiScaledHeight();

        MagCheckHudModel.LayoutInput layout = new MagCheckHudModel.LayoutInput(
                screenW,
                screenH,
                logicalW * scale,
                logicalH * scale,
                MagCheckConfig.hudFollowMag,
                MagCheckConfig.hudOffsetX,
                MagCheckConfig.hudOffsetY,
                (float) MagCheckConfig.hudOpacity
        );

        MagCheckHudModel.FrameState frame = MODEL.update(snapshot, layout, dt);
        if (!frame.visible()) {
            cachedLogicalWidth = 0;
            return;
        }

        // Re-resolve tier text from frame (so fade-out after snapshot ends still displays cached state).
        String displayTier = Component.translatable(frame.tier().translationKey()).getString();
        String displayCur = Integer.toString(frame.ammoInMag());
        String displayMax = formatMaxAmmo(mode, frame.maxMagCapacity());
        int displayChamberW = frame.bulletInBarrel() ? (font.width(chamberLabel) + 12) : 0;
        int finalTextW = computeTextBlockWidth(font, mode, displayTier, displayCur, displayMax, displayChamberW);
        int finalLogicalW = Math.max(logicalW, PAD_X + MAG_ICON_W + ICON_TEXT_GAP + finalTextW + PAD_X);

        GuiGraphics graphics = event.getGuiGraphics();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableDepthTest();

        try {
            // 1. Holographic leader line + target dot (drawn in screen coordinates)
            if (frame.showLeaderLine()) {
                drawHolographicLeader(graphics, frame);
            }

            // 2. Floating frosted holographic pill
            PoseStack pose = graphics.pose();
            pose.pushPose();
            try {
                pose.translate(frame.panelX(), frame.panelY(), 0.0F);
                pose.scale(scale, scale, 1.0F);
                drawPillFrame(graphics, finalLogicalW, logicalH, frame);
                drawSlantedMagazineIcon(graphics, PAD_X, (logicalH - MAG_ICON_H) / 2, frame);
                drawVerticalDivider(graphics, PAD_X + MAG_ICON_W + 3, 5, logicalH - 5, frame);
                drawReadoutContent(
                        graphics,
                        font,
                        PAD_X + MAG_ICON_W + ICON_TEXT_GAP,
                        logicalH,
                        finalTextW,
                        mode,
                        displayTier,
                        displayCur,
                        displayMax,
                        frame
                );
            } finally {
                pose.popPose();
            }
        } finally {
            RenderSystem.enableDepthTest();
            RenderSystem.disableBlend();
        }
    }

    private static String formatMaxAmmo(MagCheckConfig.ReadoutMode mode, int maxCapacity) {
        return mode == MagCheckConfig.ReadoutMode.EXACT
                ? (" / " + maxCapacity)
                : ("/" + maxCapacity);
    }

    private static int computeTextBlockWidth(
            Font font,
            MagCheckConfig.ReadoutMode mode,
            String tierLabel,
            String exactCur,
            String exactMax,
            int chamberPillW
    ) {
        int tierW = font.width(tierLabel);
        int exactW = font.width(exactCur) + font.width(exactMax) + (chamberPillW > 0 ? (4 + chamberPillW) : 0);
        return switch (mode) {
            case QUALITATIVE -> Math.max(54, tierW + (chamberPillW > 0 ? (5 + chamberPillW) : 0));
            case EXACT -> Math.max(50, exactW);
            case BOTH -> Math.max(60, Math.max(tierW, exactW));
        };
    }

    private static void drawHolographicLeader(GuiGraphics g, MagCheckHudModel.FrameState frame) {
        float x0 = frame.leaderStartX();
        float y0 = frame.leaderStartY();
        float x2 = frame.leaderEndX();
        float y2 = frame.leaderEndY();

        // Crisp 45-degree tactical elbow between mag anchor and pill side edge
        float dx = x2 - x0;
        float dy = y2 - y0;
        float elbowOffset = Math.min(Math.abs(dx) * 0.45F, Math.max(8.0F, Math.abs(dy)));
        float x1 = x0 + Math.copySign(elbowOffset, dx);
        float y1 = y2;

        int lineColor = MagCheckHudModel.withAlpha(frame.accentRgb(), frame.alpha() * 0.62F);
        int dotColor = MagCheckHudModel.withAlpha(frame.accentRgb(), frame.alpha() * 0.90F);
        ZtUi.drawLeaderPolyline(g, x0, y0, x1, y1, x2, y2, 1.0F, lineColor);
        ZtUi.drawAnchorDot(g, Math.round(x0), Math.round(y0), dotColor, true);
    }

    private static void drawPillFrame(GuiGraphics g, int w, int h, MagCheckHudModel.FrameState frame) {
        float a = frame.alpha();
        int accent = frame.accentRgb();

        // Subtle outer drop shadow for clean readability against bright sky or dark interiors
        int shadowColor = MagCheckHudModel.withAlpha(0x000000, a * 0.34F);
        g.fill(-1, 0, w + 1, h + 1, shadowColor);
        g.fill(0, -1, w, h + 2, MagCheckHudModel.withAlpha(0x000000, a * 0.22F));

        // Frosted dark translucent gradient fill (1px clipped corners for sleek tactical pill)
        int topBg = MagCheckHudModel.withAlpha(PANEL_BG_TOP_RGB, a * 0.78F);
        int botBg = MagCheckHudModel.withAlpha(PANEL_BG_BOT_RGB, a * 0.84F);
        g.fillGradient(1, 0, w - 1, h, topBg, botBg);
        g.fillGradient(0, 1, 1, h - 1, topBg, botBg);
        g.fillGradient(w - 1, 1, w, h - 1, topBg, botBg);

        // Subtle left holographic aura wash tinted by ammo status color
        int glowW = Math.min(28, w - 2);
        for (int i = 0; i < glowW; i++) {
            float falloff = 1.0F - (float) i / (float) glowW;
            float stripAlpha = a * 0.14F * falloff * falloff;
            if (stripAlpha > 0.004F) {
                g.fill(1 + i, 1, 2 + i, h - 1, MagCheckHudModel.withAlpha(accent, stripAlpha));
            }
        }

        // Subtle top glass specular highlight hairline
        g.fill(2, 1, w - 2, 2, MagCheckHudModel.withAlpha(0xFFFFFF, a * 0.13F));

        // Subtle holographic scanline shimmer sweeping smoothly top-to-bottom
        int scanY = 2 + Math.round(frame.scanlinePhase() * Math.max(1, h - 5));
        int scanCore = MagCheckHudModel.withAlpha(accent, a * 0.13F);
        int scanSoft = MagCheckHudModel.withAlpha(accent, a * 0.05F);
        if (scanY > 1 && scanY < h - 1) {
            g.fill(2, scanY, w - 2, scanY + 1, scanCore);
        }
        if (scanY - 1 > 1 && scanY - 1 < h - 1) {
            g.fill(2, scanY - 1, w - 2, scanY, scanSoft);
        }
        if (scanY + 1 > 1 && scanY + 1 < h - 1) {
            g.fill(2, scanY + 1, w - 2, scanY + 2, scanSoft);
        }

        // Thin translucent hairline perimeter border
        int border = MagCheckHudModel.withAlpha(accent, a * 0.28F);
        g.fill(1, 0, w - 1, 1, border);
        g.fill(1, h - 1, w - 1, h, border);
        g.fill(0, 1, 1, h - 1, border);
        g.fill(w - 1, 1, w, h - 1, border);

        // Crisp left edge accent bar (2px)
        g.fill(0, 4, 2, h - 4, MagCheckHudModel.withAlpha(accent, a * 0.90F));

        // Tactical corner accent brackets (4px L-brackets)
        int bracket = MagCheckHudModel.withAlpha(accent, a * 0.88F);
        int bLen = 4;
        // Top-left
        g.fill(0, 0, bLen, 1, bracket);
        g.fill(0, 0, 1, bLen, bracket);
        // Top-right
        g.fill(w - bLen, 0, w, 1, bracket);
        g.fill(w - 1, 0, w, bLen, bracket);
        // Bottom-left
        g.fill(0, h - 1, bLen, h, bracket);
        g.fill(0, h - bLen, 1, h, bracket);
        // Bottom-right
        g.fill(w - bLen, h - 1, w, h, bracket);
        g.fill(w - 1, h - bLen, w, h, bracket);
    }

    /**
     * Draws a crisp 14x20 slanted curved tactical magazine silhouette directly adapted from
     * Z-Tweaks' {@code EXTENDED_MAG} slot glyph, featuring a live bottom-to-top dynamic ammo fill,
     * witness-window tick marks, top feed round, and tactical floorplate.
     */
    private static void drawSlantedMagazineIcon(GuiGraphics g, int x, int y, MagCheckHudModel.FrameState frame) {
        float a = frame.alpha();
        int accent = frame.accentRgb();
        float fill = frame.displayFill();

        int rimColor = MagCheckHudModel.withAlpha(accent, a * 0.82F);
        int troughColor = MagCheckHudModel.withAlpha(0x091017, a * 0.88F);
        int emptyGridColor = MagCheckHudModel.withAlpha(0xFFFFFF, a * 0.08F);
        int fillBodyColor = MagCheckHudModel.withAlpha(accent, a * 0.86F);
        int fillBrightColor = MagCheckHudModel.withAlpha(MagCheckHudModel.lerpRgb(accent, 0xFFFFFF, 0.45F), a * 0.96F);
        int floorplateColor = MagCheckHudModel.withAlpha(MagCheckHudModel.lerpRgb(accent, 0x9FB2C4, 0.45F), a * 0.90F);

        // Row 0..1: Feed lips + subtle top cartridge nose when magazine is non-empty
        int topShift = 3;
        g.fill(x + topShift + 1, y, x + topShift + 8, y + 1, rimColor);
        g.fill(x + topShift, y + 1, x + topShift + 9, y + 2, rimColor);
        if (frame.ammoInMag() > 0) {
            int topRound = MagCheckHudModel.withAlpha(CHAMBER_GOLD_RGB, a * 0.92F);
            g.fill(x + topShift + 2, y, x + topShift + 7, y + 1, topRound);
        }

        // Row 2..17: Curved tactical magazine body (16 rows tall, smoothly curving left like Z-Tweaks EXTENDED_MAG)
        int bodyRows = 16;
        int filledRows = Math.round(fill * bodyRows);
        if (frame.ammoInMag() > 0 && filledRows == 0) {
            filledRows = 1;
        }
        int shimmerRow = Math.round(frame.scanlinePhase() * (bodyRows - 1));

        for (int row = 0; row < bodyRows; row++) {
            float rowT = (float) row / (float) (bodyRows - 1);
            int shift = Math.round(3.0F * (1.0F - rowT * rowT));
            int rx = x + shift;
            int ry = y + 2 + row;

            // Outer silhouette rim (left + right walls)
            g.fill(rx, ry, rx + 1, ry + 1, rimColor);
            g.fill(rx + 8, ry, rx + 9, ry + 1, rimColor);

            // Inner dark trough
            g.fill(rx + 1, ry, rx + 8, ry + 1, troughColor);

            int fromBottom = (bodyRows - 1) - row;
            if (fromBottom < filledRows) {
                boolean isMeniscus = (fromBottom == filledRows - 1);
                boolean isShimmer = (row == shimmerRow);
                int rowFill = isMeniscus ? fillBrightColor : fillBodyColor;
                g.fill(rx + 2, ry, rx + 7, ry + 1, rowFill);
                if (isShimmer && !isMeniscus) {
                    g.fill(rx + 2, ry, rx + 7, ry + 1, MagCheckHudModel.withAlpha(0xFFFFFF, a * 0.25F));
                }
            } else if ((row % 3) == 1) {
                // Subtle empty witness-window hatch marks
                g.fill(rx + 3, ry, rx + 6, ry + 1, emptyGridColor);
            }

            // Witness-window level notches on right inner edge every 4 rows
            if (row == 3 || row == 7 || row == 11) {
                g.fill(rx + 7, ry, rx + 8, ry + 1, MagCheckHudModel.withAlpha(0xFFFFFF, a * 0.30F));
            }
        }

        // Row 18..19: Wider tactical basepad / floorplate
        g.fill(x, y + 18, x + 10, y + 20, floorplateColor);
        g.fill(x + 1, y + 18, x + 9, y + 19, MagCheckHudModel.withAlpha(0xFFFFFF, a * 0.22F));

        // Extended magazine subtle chevron indicator beneath basepad
        if (frame.extendedMagLevel() > 0) {
            int pips = Math.min(3, frame.extendedMagLevel());
            for (int i = 0; i < pips; i++) {
                int px = x + 1 + i * 3;
                g.fill(px, y + 20, px + 2, y + 21, MagCheckHudModel.withAlpha(accent, a * 0.78F));
            }
        }
    }

    private static void drawVerticalDivider(GuiGraphics g, int x, int yTop, int yBot, MagCheckHudModel.FrameState frame) {
        int col = MagCheckHudModel.withAlpha(frame.accentRgb(), frame.alpha() * 0.24F);
        g.fill(x, yTop, x + 1, yBot, col);
    }

    private static void drawReadoutContent(
            GuiGraphics g,
            Font font,
            int x,
            int panelH,
            int blockW,
            MagCheckConfig.ReadoutMode mode,
            String tierLabel,
            String exactCur,
            String exactMax,
            MagCheckHudModel.FrameState frame
    ) {
        float a = frame.alpha();
        int accent = frame.accentRgb();
        int primaryColor = MagCheckHudModel.withAlpha(
                MagCheckHudModel.lerpRgb(TEXT_PRIMARY_RGB, accent, 0.22F),
                a
        );
        int secondaryColor = MagCheckHudModel.withAlpha(TEXT_SECONDARY_RGB, a * 0.92F);
        int highlightNumColor = MagCheckHudModel.withAlpha(
                frame.ammoInMag() == 0 ? MagCheckHudModel.COLOR_LOW_RED : TEXT_PRIMARY_RGB,
                a
        );

        switch (mode) {
            case QUALITATIVE -> {
                int row1Y = 6;
                g.drawString(font, tierLabel, x, row1Y, primaryColor, true);
                if (frame.bulletInBarrel()) {
                    drawChamberBadge(g, font, x + font.width(tierLabel) + 5, row1Y - 1, a);
                }
                // Sleek segmented micro fill gauge beneath qualitative label
                drawMicroFillBar(g, x, panelH - 9, Math.max(46, blockW), 3, frame);
            }
            case EXACT -> {
                int row1Y = 6;
                g.drawString(font, exactCur, x, row1Y, highlightNumColor, true);
                int maxX = x + font.width(exactCur);
                g.drawString(font, exactMax, maxX, row1Y, secondaryColor, false);
                if (frame.bulletInBarrel()) {
                    drawChamberBadge(g, font, maxX + font.width(exactMax) + 4, row1Y - 1, a);
                }
                // Sleek micro fill gauge beneath numeric readout
                drawMicroFillBar(g, x, panelH - 9, Math.max(44, blockW), 3, frame);
            }
            case BOTH -> {
                int row1Y = 5;
                int row2Y = 16;
                g.drawString(font, tierLabel, x, row1Y, primaryColor, true);

                g.drawString(font, exactCur, x, row2Y, highlightNumColor, true);
                int maxX = x + font.width(exactCur);
                g.drawString(font, exactMax, maxX, row2Y, secondaryColor, false);
                if (frame.bulletInBarrel()) {
                    drawChamberBadge(g, font, maxX + font.width(exactMax) + 4, row2Y - 1, a);
                }
            }
        }
    }

    /**
     * Compact tactile {@code +1} chambered-round badge with Z-Tweaks micro bullet glyph.
     */
    private static void drawChamberBadge(GuiGraphics g, Font font, int x, int y, float alpha) {
        String text = "+1";
        int w = font.width(text) + 11;
        int h = 10;
        int bg = MagCheckHudModel.withAlpha(CHAMBER_GOLD_RGB, alpha * 0.16F);
        int border = MagCheckHudModel.withAlpha(CHAMBER_GOLD_RGB, alpha * 0.65F);
        int fg = MagCheckHudModel.withAlpha(CHAMBER_GOLD_RGB, alpha * 0.98F);

        g.fill(x, y, x + w, y + h, bg);
        g.fill(x, y, x + w, y + 1, border);
        g.fill(x, y + h - 1, x + w, y + h, border);
        g.fill(x, y, x + 1, y + h, border);
        g.fill(x + w - 1, y, x + w, y + h, border);

        ZtUi.drawIconBullet(g, x + 2, y + 2, fg);
        g.drawString(font, text, x + 9, y + 1, fg, false);
    }

    private static void drawMicroFillBar(GuiGraphics g, int x, int y, int w, int h, MagCheckHudModel.FrameState frame) {
        float a = frame.alpha();
        int accent = frame.accentRgb();
        int trough = MagCheckHudModel.withAlpha(0xFFFFFF, a * 0.12F);
        int fillCol = MagCheckHudModel.withAlpha(accent, a * 0.88F);
        g.fill(x, y, x + w, y + h, trough);
        int fillW = Math.round(w * frame.displayFill());
        if (frame.ammoInMag() > 0 && fillW == 0) {
            fillW = 1;
        }
        if (fillW > 0) {
            g.fill(x, y, x + fillW, y + h, fillCol);
        }
    }

    private static float clampScale(float scale) {
        if (!Float.isFinite(scale)) {
            return 1.0F;
        }
        return Math.max(0.6F, Math.min(1.6F, scale));
    }
}
