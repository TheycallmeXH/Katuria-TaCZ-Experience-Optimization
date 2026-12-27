package com.ztweaks.client;

import com.mojang.logging.LogUtils;
import com.tacz.guns.client.gui.GunRefitScreen;
import com.ztweaks.ZTweaksMod;
import com.ztweaks.config.ZtConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.world.InteractionHand;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterClientReloadListenersEvent;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;

/**
 * 接管原生改装界面，并统一驱动 3D 世界景深模糊的淡入/淡出生命周期。
 *
 * <p>用 {@code ScreenEvent.Opening} 拦截所有 {@code setScreen} 调用点
 * （按键、其它模组、服务端刷新一并接管），无需 mixin；并在 {@link ZtRefitScreen}
 * 关闭返回世界后持续在 {@code RenderHandEvent} 中平滑淡出背景模糊，归零后立即释放
 * GPU 缓冲，稳态零开销。</p>
 */
@Mod.EventBusSubscriber(modid = ZTweaksMod.MOD_ID, value = Dist.CLIENT)
public final class ZtRefitTakeover {

    private static final Logger LOGGER = LogUtils.getLogger();

    private static final ScreenBlur SHARED_SCREEN_BLUR = new ScreenBlur();
    private static final ScreenBlur.FadeController BLUR_FADE = new ScreenBlur.FadeController();
    private static float lastBlurStrength = 0.0f;

    private ZtRefitTakeover() {
    }

    /** 供 {@link ZtRefitScreen} 共享同一套 GPU 模糊缓冲，避免开/关切换重建 FBO。 */
    static ScreenBlur screenBlur() {
        return SHARED_SCREEN_BLUR;
    }

    /** 当前背景模糊淡入/淡出进度 [0, 1]。 */
    static float currentBlurProgress() {
        return BLUR_FADE.progress();
    }

    /** 按动效档位计算淡入/淡出时长倍率：FULL=1.0, REDUCED=0.45, OFF=0.0。 */
    static float motionDurationScale(ZtConfig.Motion motion) {
        if (motion == null) {
            return 1.0f;
        }
        return switch (motion) {
            case FULL -> 1.0f;
            case REDUCED -> 0.45f;
            case OFF -> 0.0f;
        };
    }

    private static float effectiveFadeInMs() {
        return ScreenBlur.FadeController.scaleDuration(
                ZtConfig.BLUR_FADE_IN_MS.get(),
                motionDurationScale(ZtConfig.MOTION.get()));
    }

    private static float effectiveFadeOutMs() {
        return ScreenBlur.FadeController.scaleDuration(
                ZtConfig.BLUR_FADE_OUT_MS.get(),
                motionDurationScale(ZtConfig.MOTION.get()));
    }

    /** 立即彻底清空模糊状态并释放 GPU 资源（切至其他界面 / 断线 / 卸载世界 / 关闭模糊开关）。 */
    static void resetBlurState() {
        BLUR_FADE.reset();
        lastBlurStrength = 0.0f;
        if (SHARED_SCREEN_BLUR.isInitialized()) {
            SHARED_SCREEN_BLUR.close();
        } else {
            ZtUi.clearBlur();
        }
    }

    /** 供 {@link ZtRefitScreen#applyWorldBackdropBlur()} 兼容委托的入口。 */
    static void applyWorldBackdropBlur(Minecraft mc, ZtRefitScreen refit) {
        if (!ZtConfig.BLUR.get()) {
            resetBlurState();
            return;
        }
        boolean wanted = refit.isWorldBlurWanted();
        if (wanted) {
            lastBlurStrength = ZtUi.blur().strength();
        }
        float progress = BLUR_FADE.update(wanted, System.nanoTime(), effectiveFadeInMs(), effectiveFadeOutMs());
        if (progress > ScreenBlur.FadeController.ACTIVE_EPSILON) {
            SHARED_SCREEN_BLUR.blurWorldInPlace(mc, lastBlurStrength, progress);
        } else if (!wanted && SHARED_SCREEN_BLUR.isInitialized()) {
            SHARED_SCREEN_BLUR.close();
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onRenderHand(RenderHandEvent event) {
        if (event.getHand() != InteractionHand.MAIN_HAND) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            if (BLUR_FADE.isActive() || SHARED_SCREEN_BLUR.isInitialized()) {
                resetBlurState();
            }
            return;
        }
        if (mc.screen instanceof ZtRefitScreen refit) {
            applyWorldBackdropBlur(mc, refit);
            return;
        }
        if (mc.screen != null) {
            // 任何非改枪界面绝不残留模糊
            if (BLUR_FADE.isActive() || SHARED_SCREEN_BLUR.isInitialized()) {
                resetBlurState();
            }
            return;
        }
        // mc.screen == null：完全静止时直接 O(1) 返回，零开销
        if (!BLUR_FADE.isActive()) {
            if (SHARED_SCREEN_BLUR.isInitialized()) {
                SHARED_SCREEN_BLUR.close();
            }
            return;
        }
        if (!ZtConfig.BLUR.get()) {
            resetBlurState();
            return;
        }
        float progress = BLUR_FADE.update(false, System.nanoTime(), effectiveFadeInMs(), effectiveFadeOutMs());
        if (progress > ScreenBlur.FadeController.ACTIVE_EPSILON) {
            SHARED_SCREEN_BLUR.blurWorldInPlace(mc, lastBlurStrength, progress);
        } else {
            resetBlurState();
        }
    }

    @SubscribeEvent
    public static void onScreenOpening(ScreenEvent.Opening event) {
        Screen newScreen = event.getNewScreen();
        Screen currentScreen = event.getScreen();

        // 只接管"原生"及其它模组的改装界面；自己的子类不再二次接管，避免递归。
        if (newScreen instanceof GunRefitScreen && !(newScreen instanceof ZtRefitScreen)) {
            if (!ZtConfig.TAKEOVER.get()) {
                // 必须留痕：静默不接管和"mixin 没注入"表现一模一样，排查时会白白浪费一轮
                LOGGER.info("[Z-Tweaks] takeover disabled by config (refit.takeover=false): using native {}",
                        newScreen.getClass().getName());
                if (BLUR_FADE.isActive() || SHARED_SCREEN_BLUR.isInitialized()) {
                    resetBlurState();
                }
                return;
            }
            LOGGER.info("[Z-Tweaks] takeover: {} -> ZtRefitScreen", newScreen.getClass().getName());
            ZtRefitScreen replacement = new ZtRefitScreen();
            event.setNewScreen(replacement);
            newScreen = replacement;
        }

        if (newScreen instanceof ZtRefitScreen) {
            ThemeSpec spec = ThemeRegistry.resolve(ZtConfig.THEME.get());
            boolean themeAllowsBlur = spec.blur().enabled() && spec.theme().surface() != ZtTheme.Surface.SOLID;
            if (!ZtConfig.BLUR.get() || !themeAllowsBlur) {
                resetBlurState();
            } else {
                // 从当前进度平滑淡入（支持快速开→关→再开无缝衔接）
                lastBlurStrength = spec.blur().strength();
                BLUR_FADE.setTarget(true, System.nanoTime(), effectiveFadeInMs(), effectiveFadeOutMs());
            }
            return;
        }

        if (newScreen == null) {
            if (currentScreen instanceof ZtRefitScreen) {
                if (!ZtConfig.BLUR.get() || effectiveFadeOutMs() <= 1e-4f) {
                    resetBlurState();
                } else {
                    // 返回游戏世界时启动平滑淡出，在 onRenderHand 中持续衰减至 0
                    BLUR_FADE.setTarget(false, System.nanoTime(), effectiveFadeInMs(), effectiveFadeOutMs());
                }
            }
            return;
        }

        // 切换到其他任意界面（暂停菜单、配置屏、背包、断线界面等）：立即清理模糊，避免残留
        if (BLUR_FADE.isActive() || SHARED_SCREEN_BLUR.isInitialized()) {
            resetBlurState();
        }
    }

    @SubscribeEvent
    public static void onClientLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        resetBlurState();
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel() != null && event.getLevel().isClientSide()) {
            resetBlurState();
        }
    }

    /**
     * 资源包重载时才失效主题缓存，避免每次切槽位 / 安装配件触发 {@code init()} 都重扫全部资源包。
     */
    @Mod.EventBusSubscriber(modid = ZTweaksMod.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static final class ClientModEvents {
        private ClientModEvents() {
        }

        @SubscribeEvent
        public static void onRegisterReloadListeners(RegisterClientReloadListenersEvent event) {
            event.registerReloadListener((ResourceManagerReloadListener) resourceManager ->
                    ThemeRegistry.invalidate());
        }
    }
}
