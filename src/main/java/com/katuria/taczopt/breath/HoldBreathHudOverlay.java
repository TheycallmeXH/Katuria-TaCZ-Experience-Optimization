package com.katuria.taczopt.breath;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.EventPriority;

/**
 * Minimal tactical HUD gauge displaying breath reserve and post-hold rest cooldown.
 * <p>
 * Listens to {@link RenderGuiEvent.Post} (instead of {@code VanillaGuiOverlay.CROSSHAIR}, which TaCZ
 * and TaCZ-Labs cancel while holding/aiming firearms) so it renders reliably across hipfire, ADS,
 * scopes, and third-person views.
 */
final class HoldBreathHudOverlay {
    private static final int VERTICAL_WIDTH = 4;
    private static final int VERTICAL_HEIGHT = 64;
    private static final int HORIZONTAL_WIDTH = 64;
    private static final int HORIZONTAL_HEIGHT = 3;
    private static final int EDGE_MARGIN = 12;

    private HoldBreathHudOverlay() {
    }

    static void register() {
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOW, false, HoldBreathHudOverlay::onRenderGuiPost);
    }

    private static void onRenderGuiPost(RenderGuiEvent.Post event) {
        if (!HoldBreathConfig.enabled || !HoldBreathConfig.showHudBar) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui || mc.screen != null) {
            return;
        }
        float alpha = HoldBreathRuntime.getHudAlpha() * (float) HoldBreathConfig.hudBarOpacity;
        if (alpha <= 0.015F) {
            return;
        }

        GuiGraphics graphics = event.getGuiGraphics();
        int screenWidth = mc.getWindow().getGuiScaledWidth();
        int screenHeight = mc.getWindow().getGuiScaledHeight();

        HoldBreathConfig.HudPosition pos = HoldBreathConfig.hudPosition != null
                ? HoldBreathConfig.hudPosition
                : HoldBreathConfig.HudPosition.RIGHT_EDGE;
        int offsetX = HoldBreathConfig.hudBarOffsetX;
        int offsetY = HoldBreathConfig.hudBarOffsetY;

        float breath = HoldBreathRuntime.getBreathFraction();
        float cooldown = HoldBreathRuntime.getCooldownFraction();
        HoldBreathModel.Phase phase = HoldBreathRuntime.getPhase();

        int bgAlpha = Math.max(0, Math.min(255, Math.round(alpha * 140.0F)));
        int borderAlpha = Math.max(0, Math.min(255, Math.round(alpha * 180.0F)));
        int fillAlpha = Math.max(0, Math.min(255, Math.round(alpha * 245.0F)));
        int tickAlpha = Math.max(0, Math.min(255, Math.round(alpha * 165.0F)));

        int bgColor = (bgAlpha << 24) | 0x0B1017;
        int borderColor = (borderAlpha << 24) | 0x24303D;
        int tickColor = (tickAlpha << 24) | 0x9BB0C4;
        int fillRgb = switch (phase) {
            case HOLDING -> (breath < 0.25F ? 0xF2B86B : 0xE8F7FF);
            case COOLDOWN -> 0xE87A52;
            case RECOVERING, READY -> 0xB8C9D8;
        };
        int fillColor = (fillAlpha << 24) | fillRgb;

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableDepthTest();

        if (pos == HoldBreathConfig.HudPosition.RIGHT_EDGE || pos == HoldBreathConfig.HudPosition.LEFT_EDGE) {
            boolean right = pos == HoldBreathConfig.HudPosition.RIGHT_EDGE;
            int x = right
                    ? (screenWidth - EDGE_MARGIN - VERTICAL_WIDTH + offsetX)
                    : (EDGE_MARGIN + offsetX);
            int y = (screenHeight - VERTICAL_HEIGHT) / 2 + offsetY;
            x = Math.max(2, Math.min(screenWidth - VERTICAL_WIDTH - 2, x));
            y = Math.max(2, Math.min(screenHeight - VERTICAL_HEIGHT - 2, y));

            // Crisp tactical frame + dark trough
            graphics.fill(x - 1, y - 1, x + VERTICAL_WIDTH + 1, y + VERTICAL_HEIGHT + 1, borderColor);
            graphics.fill(x, y, x + VERTICAL_WIDTH, y + VERTICAL_HEIGHT, bgColor);

            // Breath fill (bottom-to-top)
            int fillH = Math.round(VERTICAL_HEIGHT * breath);
            if (fillH > 0) {
                graphics.fill(x, y + VERTICAL_HEIGHT - fillH, x + VERTICAL_WIDTH, y + VERTICAL_HEIGHT, fillColor);
            }

            // Subtle top/bottom tactical end-cap ticks + min-resume threshold tick
            int resumeY = y + VERTICAL_HEIGHT - Math.round(VERTICAL_HEIGHT * (float) HoldBreathConfig.minResumeFraction);
            graphics.fill(x - 2, resumeY, x - 1, resumeY + 1, tickColor);
            graphics.fill(x + VERTICAL_WIDTH + 1, resumeY, x + VERTICAL_WIDTH + 2, resumeY + 1, tickColor);

            // Cooldown lock strip on the inner side (facing screen center)
            if (cooldown > 0.005F) {
                int cdH = Math.max(1, Math.round(VERTICAL_HEIGHT * cooldown));
                int cdAlpha = Math.max(0, Math.min(255, Math.round(alpha * 220.0F)));
                int cdColor = (cdAlpha << 24) | 0xF59F67;
                int cdX = right ? (x - 3) : (x + VERTICAL_WIDTH + 2);
                graphics.fill(cdX, y + VERTICAL_HEIGHT - cdH, cdX + 1, y + VERTICAL_HEIGHT, cdColor);
            }
        } else {
            int width = pos == HoldBreathConfig.HudPosition.BOTTOM_CENTER ? 72 : HORIZONTAL_WIDTH;
            int x = (screenWidth - width) / 2 + offsetX;
            int y = pos == HoldBreathConfig.HudPosition.BOTTOM_CENTER
                    ? (screenHeight - 54 + offsetY)
                    : (screenHeight / 2 + 24 + offsetY);
            x = Math.max(2, Math.min(screenWidth - width - 2, x));
            y = Math.max(2, Math.min(screenHeight - HORIZONTAL_HEIGHT - 4, y));

            graphics.fill(x - 1, y - 1, x + width + 1, y + HORIZONTAL_HEIGHT + 1, borderColor);
            graphics.fill(x, y, x + width, y + HORIZONTAL_HEIGHT, bgColor);

            int fillW = Math.round(width * breath);
            if (fillW > 0) {
                graphics.fill(x, y, x + fillW, y + HORIZONTAL_HEIGHT, fillColor);
            }

            // Min-resume threshold notch
            int resumeX = x + Math.round(width * (float) HoldBreathConfig.minResumeFraction);
            graphics.fill(resumeX, y - 1, resumeX + 1, y, tickColor);

            if (cooldown > 0.005F) {
                int cdW = Math.max(1, Math.round(width * cooldown));
                int cdAlpha = Math.max(0, Math.min(255, Math.round(alpha * 220.0F)));
                int cdColor = (cdAlpha << 24) | 0xF59F67;
                graphics.fill(x, y + HORIZONTAL_HEIGHT + 2, x + cdW, y + HORIZONTAL_HEIGHT + 3, cdColor);
            }
        }

        RenderSystem.enableDepthTest();
        RenderSystem.disableBlend();
    }
}
