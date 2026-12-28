package com.ztweaks.client;

import com.mojang.logging.LogUtils;
import com.tacz.guns.client.gui.GunRefitScreen;
import com.ztweaks.ZTweaksMod;
import com.ztweaks.config.ZtConfig;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.world.InteractionHand;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterClientReloadListenersEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;

import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.util.function.Consumer;

/**
 * 接管原生改装界面，并统一驱动：
 * <ul>
 *   <li>3D 世界景深模糊的淡入/淡出生命周期（第一人称在 {@code RenderHandEvent} 驱动，
 *       第三人称关闭淡出与兜底在 {@code RenderLevelStageEvent.AFTER_LEVEL} 驱动）；</li>
 *   <li>第三人称 / 越肩视角下打开改装界面时临时切至第一人称渲染 3D 枪械，
 *       并在关闭、切换界面、断线或卸载世界时精确恢复原视角。</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = ZTweaksMod.MOD_ID, value = Dist.CLIENT)
public final class ZtRefitTakeover {

    private static final Logger LOGGER = LogUtils.getLogger();

    private static final ScreenBlur SHARED_SCREEN_BLUR = new ScreenBlur();
    private static final ScreenBlur.FadeController BLUR_FADE = new ScreenBlur.FadeController();
    private static final PerspectiveGuard PERSPECTIVE_GUARD = new PerspectiveGuard();
    private static WeakReference<Screen> activeRefit = new WeakReference<>(null);
    private static float lastBlurStrength = 0.0f;
    private static boolean shaderWorldBlurAppliedThisFrame = false;

    // 临时从 ShoulderSurfing 切入第一人称时保存的朝向，退出时精确恢复，避免视角漂移
    private static LocalPlayer savedPlayer;
    private static float savedPlayerXRot;
    private static float savedPlayerYRot;
    private static float savedPlayerXRotO;
    private static float savedPlayerYRotO;
    private static boolean hasSavedShoulderRot;
    private static float savedShoulderXRot;
    private static float savedShoulderYRot;

    // ShoulderSurfing 可选反射桥（零硬依赖）
    private static boolean shoulderInit;
    private static boolean warnedPerspectiveFailure;
    private static boolean enterSwitchFailed;
    private static Method shoulderGetInstance;
    private static Method shoulderIsSurfing;
    private static Method shoulderIsTempFirstPerson;
    private static ShoulderSwitch shoulderSwitch;
    private static Method shoulderGetCamera;
    private static Method shoulderCamGetXRot;
    private static Method shoulderCamGetYRot;
    private static Method shoulderCamSetXRot;
    private static Method shoulderCamSetYRot;
    private static Object ssFirstPerson;
    private static Object ssThirdPersonBack;
    private static Object ssThirdPersonFront;
    private static Object ssShoulderSurfing;

    /** 纯 Java 视角枚举，不依赖 MC/Forge 类，便于单元测试。 */
    public enum RefitPerspective {
        FIRST_PERSON,
        THIRD_PERSON_BACK,
        THIRD_PERSON_FRONT,
        SHOULDER_SURFING
    }

    /**
     * 纯 Java 改装视角保存/恢复状态机：
     * <ul>
     *   <li>从第一人称打开时不介入、不写入保存态；</li>
     *   <li>从任意第三人称/越肩打开时保存原视角并切到第一人称；</li>
     *   <li>重复打开保持幂等，不覆盖已保存的原视角；</li>
     *   <li>退出/切屏/断线/卸载时恢复原视角并清空状态；</li>
     *   <li>切换回调期间 {@link #isSwitching()} 为 true，供 ShoulderSurfing 插件跳过视差同步。</li>
     * </ul>
     */
    public static final class PerspectiveGuard {
        private boolean active;
        private RefitPerspective saved;
        private boolean switching;

        public void onEnterRefit(RefitPerspective current, Consumer<RefitPerspective> apply) {
            if (switching || current == null || current == RefitPerspective.FIRST_PERSON || apply == null) {
                return;
            }
            boolean firstEntry = !active;
            if (firstEntry) {
                saved = current;
                active = true;
            }
            try {
                runSwitching(RefitPerspective.FIRST_PERSON, apply);
            } catch (RuntimeException | Error failure) {
                if (firstEntry) {
                    reset();
                }
                throw failure;
            }
        }

        public boolean onExitRefit(Consumer<RefitPerspective> apply) {
            if (switching || !active) {
                return false;
            }
            RefitPerspective restore = saved;
            saved = null;
            active = false;
            if (restore != null && restore != RefitPerspective.FIRST_PERSON) {
                if (apply != null) {
                    runSwitching(restore, apply);
                }
                return true;
            }
            return false;
        }

        public void reset() {
            saved = null;
            active = false;
            switching = false;
        }

        public boolean hasSaved() {
            return active && saved != null;
        }

        public RefitPerspective savedPerspective() {
            return saved;
        }

        public boolean isSwitching() {
            return switching;
        }

        private void runSwitching(RefitPerspective target, Consumer<RefitPerspective> apply) {
            switching = true;
            try {
                apply.accept(target);
            } finally {
                switching = false;
            }
        }
    }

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

    /** 供 ShoulderSurfing 插件查询：当前是否正在由改装界面接管视角切换（跳过视差朝向同步）。 */
    public static boolean isSwitchingPerspective() {
        return PERSPECTIVE_GUARD.isSwitching();
    }

    /** 供 ShoulderSurfing 插件查询：当前改装界面是否正覆盖非第一人称视角（保持临时第一人称不跳回）。 */
    public static boolean isPerspectiveOverrideActive() {
        return PERSPECTIVE_GUARD.hasSaved();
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
        shaderWorldBlurAppliedThisFrame = false;
        if (SHARED_SCREEN_BLUR.isInitialized()) {
            SHARED_SCREEN_BLUR.close();
        } else {
            ZtUi.clearBlur();
        }
    }

    /**
     * 光影模式下由 {@code RenderGuiEvent.Pre} 或 {@link ZtRefitScreen#render}（F1 隐藏 HUD 兜底）调用：
     * 在 Oculus {@code finalizeLevelRendering()} 之后、面板毛玻璃捕获之前，每帧至多执行一次深度遮罩世界模糊。
     */
    static void ensurePostFinalShaderBlur(Minecraft mc, ZtRefitScreen refit) {
        if (!ScreenBlur.isShaderPackActive() || shaderWorldBlurAppliedThisFrame) {
            return;
        }
        shaderWorldBlurAppliedThisFrame = true;
        applyPostFinalShaderBlurForRefit(mc, refit);
    }

    private static void applyPostFinalShaderBlurForRefit(Minecraft mc, ZtRefitScreen refit) {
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
            SHARED_SCREEN_BLUR.blurWorldPostFinalWithDepthMask(mc, lastBlurStrength, progress);
        } else if (!wanted && SHARED_SCREEN_BLUR.isInitialized()) {
            SHARED_SCREEN_BLUR.close();
        }
    }

    private static void stepPostFinalShaderFadeOut(Minecraft mc) {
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
            SHARED_SCREEN_BLUR.blurWorldPostFinalWithDepthMask(mc, lastBlurStrength, progress);
        } else {
            resetBlurState();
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

    private static void stepFadeOutBlur(Minecraft mc) {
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

    private static void enterRefitPerspective(Minecraft mc) {
        if (mc == null || mc.options == null || mc.player == null || mc.level == null
                || PERSPECTIVE_GUARD.isSwitching() || enterSwitchFailed) {
            return;
        }
        RefitPerspective current = captureCurrentPerspective(mc);
        if (!PERSPECTIVE_GUARD.hasSaved() && current != RefitPerspective.FIRST_PERSON) {
            captureRotationsBeforeSwitch(mc, current);
        }
        try {
            PERSPECTIVE_GUARD.onEnterRefit(current, target -> applyPerspective(mc, target));
        } catch (RuntimeException | LinkageError failure) {
            // 其他模组也会拦截原版 setCameraType；两条路径都失败时不要逐帧重试。
            enterSwitchFailed = true;
            if (!PERSPECTIVE_GUARD.hasSaved()) {
                clearSavedRotations();
            }
            warnPerspectiveFailure("enter", failure);
        }
    }

    private static void restorePerspective(Minecraft mc) {
        if (PERSPECTIVE_GUARD.isSwitching()) {
            return;
        }
        enterSwitchFailed = false;
        if (!PERSPECTIVE_GUARD.hasSaved()) {
            clearSavedRotations();
            return;
        }
        RefitPerspective restoring = PERSPECTIVE_GUARD.savedPerspective();
        if (mc == null || mc.options == null) {
            PERSPECTIVE_GUARD.reset();
            clearSavedRotations();
            return;
        }
        try {
            PERSPECTIVE_GUARD.onExitRefit(target -> applyPerspective(mc, target));
            if (restoring == RefitPerspective.SHOULDER_SURFING && mc.player != null && mc.player == savedPlayer) {
                restoreSavedRotations(mc);
            }
        } catch (RuntimeException | LinkageError failure) {
            warnPerspectiveFailure("restore", failure);
        } finally {
            clearSavedRotations();
        }
    }

    private static void warnPerspectiveFailure(String operation, Throwable failure) {
        if (!warnedPerspectiveFailure) {
            warnedPerspectiveFailure = true;
            LOGGER.warn("[Z-Tweaks] Refit camera operation failed: {}", operation, failure);
        }
    }

    private static void clearSavedRotations() {
        savedPlayer = null;
        hasSavedShoulderRot = false;
    }

    private static void captureRotationsBeforeSwitch(Minecraft mc, RefitPerspective current) {
        clearSavedRotations();
        if (current != RefitPerspective.SHOULDER_SURFING) {
            return;
        }
        LocalPlayer player = mc.player;
        if (player != null) {
            savedPlayer = player;
            savedPlayerXRot = player.getXRot();
            savedPlayerYRot = player.getYRot();
            savedPlayerXRotO = player.xRotO;
            savedPlayerYRotO = player.yRotO;
        }
        ensureShoulderSurfing();
        if (shoulderGetInstance != null && shoulderGetCamera != null
                && shoulderCamGetXRot != null && shoulderCamGetYRot != null) {
            try {
                Object instance = shoulderGetInstance.invoke(null);
                Object cam = instance == null ? null : shoulderGetCamera.invoke(instance);
                if (cam != null) {
                    Object xr = shoulderCamGetXRot.invoke(cam);
                    Object yr = shoulderCamGetYRot.invoke(cam);
                    if (xr instanceof Float fx && yr instanceof Float fy && Float.isFinite(fx) && Float.isFinite(fy)) {
                        hasSavedShoulderRot = true;
                        savedShoulderXRot = fx;
                        savedShoulderYRot = fy;
                    }
                }
            } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
                hasSavedShoulderRot = false;
                warnPerspectiveFailure("read rotation", failure);
            }
        }
    }

    private static void restoreSavedRotations(Minecraft mc) {
        LocalPlayer player = mc.player;
        player.setXRot(savedPlayerXRot);
        player.setYRot(savedPlayerYRot);
        player.xRotO = savedPlayerXRotO;
        player.yRotO = savedPlayerYRotO;
        if (hasSavedShoulderRot && shoulderGetInstance != null && shoulderGetCamera != null
                && shoulderCamSetXRot != null && shoulderCamSetYRot != null) {
            try {
                Object instance = shoulderGetInstance.invoke(null);
                Object cam = instance == null ? null : shoulderGetCamera.invoke(instance);
                if (cam != null) {
                    shoulderCamSetXRot.invoke(cam, savedShoulderXRot);
                    shoulderCamSetYRot.invoke(cam, savedShoulderYRot);
                }
            } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
                warnPerspectiveFailure("restore rotation", failure);
            }
        }
    }

    private static RefitPerspective captureCurrentPerspective(Minecraft mc) {
        CameraType cameraType = mc.options.getCameraType();
        ensureShoulderSurfing();
        if (shoulderGetInstance != null && shoulderIsSurfing != null) {
            try {
                Object instance = shoulderGetInstance.invoke(null);
                if (instance != null) {
                    boolean surfing = Boolean.TRUE.equals(shoulderIsSurfing.invoke(instance));
                    boolean tempFirst = shoulderIsTempFirstPerson != null
                            && Boolean.TRUE.equals(shoulderIsTempFirstPerson.invoke(instance));
                    if (surfing || (cameraType == CameraType.FIRST_PERSON && tempFirst)) {
                        return RefitPerspective.SHOULDER_SURFING;
                    }
                }
            } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
                warnPerspectiveFailure("read perspective", failure);
            }
        }
        return switch (cameraType) {
            case THIRD_PERSON_BACK -> RefitPerspective.THIRD_PERSON_BACK;
            case THIRD_PERSON_FRONT -> RefitPerspective.THIRD_PERSON_FRONT;
            default -> RefitPerspective.FIRST_PERSON;
        };
    }

    record ShoulderSwitch(Method change, Method changeWithoutSnap) {
        static ShoulderSwitch resolve(Class<?> api, Class<?> impl, Class<?> perspective) throws NoSuchMethodException {
            Method change = api.getMethod("changePerspective", perspective);
            try {
                return new ShoulderSwitch(change, impl.getMethod("changePerspective", perspective, boolean.class));
            } catch (NoSuchMethodException ignored) {
                return new ShoulderSwitch(change, null);
            }
        }

        boolean apply(Object instance, Object target) throws ReflectiveOperationException {
            if (!change.getDeclaringClass().isInstance(instance) || !change.getParameterTypes()[0].isInstance(target)) {
                return false;
            }
            // 5.4.0 的旧入口返回适配器，它只支持接口的单参方法。
            if (changeWithoutSnap != null && changeWithoutSnap.getDeclaringClass().isInstance(instance)) {
                changeWithoutSnap.invoke(instance, target, false);
            } else {
                change.invoke(instance, target);
            }
            return true;
        }
    }

    private static void applyPerspective(Minecraft mc, RefitPerspective target) {
        // 临时开镜时已经是第一人称，只需记住退出后恢复越肩。
        if (target == RefitPerspective.FIRST_PERSON && mc.options.getCameraType().isFirstPerson()) {
            return;
        }
        ensureShoulderSurfing();
        if (shoulderGetInstance != null && shoulderSwitch != null) {
            Object enumTarget = switch (target) {
                case FIRST_PERSON -> ssFirstPerson;
                case THIRD_PERSON_BACK -> ssThirdPersonBack;
                case THIRD_PERSON_FRONT -> ssThirdPersonFront;
                case SHOULDER_SURFING -> ssShoulderSurfing;
            };
            if (enumTarget != null) {
                try {
                    Object instance = shoulderGetInstance.invoke(null);
                    if (shoulderSwitch.apply(instance, enumTarget)) {
                        return;
                    }
                } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
                    warnPerspectiveFailure("change perspective; trying vanilla", failure);
                }
            }
        }
        CameraType fallback = switch (target) {
            case THIRD_PERSON_BACK, SHOULDER_SURFING -> CameraType.THIRD_PERSON_BACK;
            case THIRD_PERSON_FRONT -> CameraType.THIRD_PERSON_FRONT;
            case FIRST_PERSON -> CameraType.FIRST_PERSON;
        };
        mc.options.setCameraType(fallback);
    }

    private static void ensureShoulderSurfing() {
        if (shoulderInit) {
            return;
        }
        shoulderInit = true;
        Class<?> ifaceClass;
        try {
            ModList modList = ModList.get();
            if (modList == null || !modList.isLoaded("shouldersurfing")) {
                return;
            }
            ifaceClass = Class.forName("com.github.exopandora.shouldersurfing.api.client.IShoulderSurfing");
            Class<?> perspClass = Class.forName("com.github.exopandora.shouldersurfing.api.client.Perspective");

            try {
                shoulderGetInstance = ifaceClass.getMethod("getInstance");
            } catch (NoSuchMethodException legacy) {
                shoulderGetInstance = Class.forName("com.github.exopandora.shouldersurfing.api.client.ShoulderSurfing")
                        .getMethod("getInstance");
            }
            shoulderIsSurfing = ifaceClass.getMethod("isShoulderSurfing");

            ssFirstPerson = perspClass.getField("FIRST_PERSON").get(null);
            ssThirdPersonBack = perspClass.getField("THIRD_PERSON_BACK").get(null);
            ssThirdPersonFront = perspClass.getField("THIRD_PERSON_FRONT").get(null);
            ssShoulderSurfing = perspClass.getField("SHOULDER_SURFING").get(null);

            try {
                shoulderIsTempFirstPerson = ifaceClass.getMethod("isTemporaryFirstPerson");
            } catch (NoSuchMethodException ignored) {
                shoulderIsTempFirstPerson = null;
            }

            Object instance = shoulderGetInstance.invoke(null);
            shoulderSwitch = ShoulderSwitch.resolve(ifaceClass, instance == null ? ifaceClass : instance.getClass(), perspClass);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError | java.util.ServiceConfigurationError failure) {
            shoulderGetInstance = null;
            shoulderIsSurfing = null;
            shoulderSwitch = null;
            warnPerspectiveFailure("initialize Shoulder Surfing; using vanilla", failure);
            return;
        }

        // 旋转 API 缺失不能影响视角切换。
        try {
            shoulderGetCamera = ifaceClass.getMethod("getCamera");
            Class<?> camClass = shoulderGetCamera.getReturnType();
            shoulderCamGetXRot = camClass.getMethod("getXRot");
            shoulderCamGetYRot = camClass.getMethod("getYRot");
            shoulderCamSetXRot = camClass.getMethod("setXRot", float.class);
            shoulderCamSetYRot = camClass.getMethod("setYRot", float.class);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            shoulderGetCamera = null;
            warnPerspectiveFailure("initialize camera rotation", failure);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onRenderHand(RenderHandEvent event) {
        if (event.getHand() != InteractionHand.MAIN_HAND) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            if (PERSPECTIVE_GUARD.hasSaved()) {
                restorePerspective(mc);
            }
            if (BLUR_FADE.isActive() || SHARED_SCREEN_BLUR.isInitialized()) {
                resetBlurState();
            }
            return;
        }
        // 开启 Oculus/Iris 光影包时，RenderHandEvent 由 HandRenderer.renderSolid/renderTranslucent
        // 在 gbuffer 阶段触发两次；世界模糊统一延迟至 finalizeLevelRendering() 后的 RenderGuiEvent.Pre 执行。
        if (ScreenBlur.isShaderPackActive()) {
            if (mc.screen != null && !(mc.screen instanceof ZtRefitScreen)
                    && (BLUR_FADE.isActive() || SHARED_SCREEN_BLUR.isInitialized())) {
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
        stepFadeOutBlur(mc);
    }

    /**
     * 第三人称下 Minecraft 跳过 {@code RenderHandEvent}：
     * 这里在 {@code AFTER_LEVEL} 阶段接管返回第三人称后的模糊淡出（并在异常切回 3P 时兜底拉回 1P），
     * 同时保证 FBO 在淡出归零后及时释放。第一人称无光影下直接 O(1) 返回，绝不双倍模糊；
     * 开启 Oculus/Iris 光影包时，在此阶段做一次纯硬件深度快照，供最终合成后做深度遮罩世界模糊。
     */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL) {
            return;
        }
        shaderWorldBlurAppliedThisFrame = false;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            if (PERSPECTIVE_GUARD.hasSaved()) {
                restorePerspective(mc);
            }
            if (BLUR_FADE.isActive() || SHARED_SCREEN_BLUR.isInitialized()) {
                resetBlurState();
            }
            return;
        }
        boolean shaderActive = ScreenBlur.isShaderPackActive();
        if (mc.screen instanceof ZtRefitScreen refit) {
            if (!mc.options.getCameraType().isFirstPerson()) {
                enterRefitPerspective(mc);
                if (!shaderActive) {
                    applyWorldBackdropBlur(mc, refit);
                }
            }
            if (shaderActive && refit.isWorldBlurWanted()) {
                SHARED_SCREEN_BLUR.captureDepthSnapshot(mc);
            }
            return;
        }
        if (PERSPECTIVE_GUARD.hasSaved() || enterSwitchFailed) {
            restorePerspective(mc);
        }
        if (mc.screen != null) {
            if (BLUR_FADE.isActive() || SHARED_SCREEN_BLUR.isInitialized()) {
                resetBlurState();
            }
            return;
        }
        if (shaderActive) {
            if (BLUR_FADE.isActive() && ZtConfig.BLUR.get()) {
                SHARED_SCREEN_BLUR.captureDepthSnapshot(mc);
            }
            return;
        }
        if (mc.options.getCameraType().isFirstPerson()) {
            return;
        }
        stepFadeOutBlur(mc);
    }

    /**
     * 光影模式专用：在 Oculus {@code finalizeLevelRendering()} 完成并把最终画面写入 {@code mainRenderTarget}
     * 之后、HUD 与改装界面绘制之前，基于深度快照执行世界背景高斯模糊与关闭淡出。
     */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onRenderGuiPre(RenderGuiEvent.Pre event) {
        if (!ScreenBlur.isShaderPackActive() || shaderWorldBlurAppliedThisFrame) {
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
            shaderWorldBlurAppliedThisFrame = true;
            applyPostFinalShaderBlurForRefit(mc, refit);
            return;
        }
        if (mc.screen != null) {
            if (BLUR_FADE.isActive() || SHARED_SCREEN_BLUR.isInitialized()) {
                resetBlurState();
            }
            return;
        }
        shaderWorldBlurAppliedThisFrame = true;
        stepPostFinalShaderFadeOut(mc);
    }

    @SubscribeEvent
    public static void onScreenOpening(ScreenEvent.Opening event) {
        Screen newScreen = event.getNewScreen();
        // 只接管"原生"及其它模组的改装界面；自己的子类不再二次接管，避免递归。
        if (newScreen instanceof GunRefitScreen && !(newScreen instanceof ZtRefitScreen)) {
            if (!ZtConfig.TAKEOVER.get()) {
                // 必须留痕：静默不接管和"mixin 没注入"表现一模一样，排查时会白白浪费一轮
                LOGGER.info("[Z-Tweaks] takeover disabled by config (refit.takeover=false): using native {}",
                        newScreen.getClass().getName());
                return;
            }
            LOGGER.info("[Z-Tweaks] takeover: {} -> ZtRefitScreen", newScreen.getClass().getName());
            event.setNewScreen(new ZtRefitScreen());
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onScreenOpeningState(ScreenEvent.Opening event) {
        Minecraft mc = Minecraft.getInstance();
        Screen newScreen = event.getNewScreen();

        if (newScreen instanceof ZtRefitScreen) {
            activeRefit = new WeakReference<>(newScreen);
            enterRefitPerspective(mc);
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

        // Forge posts Closing, but no Opening, when setScreen(null) returns to play.
        if (newScreen == null) return;
        activeRefit.clear();

        // 切换到其他任意界面（暂停菜单、配置屏、背包、断线界面等）：立即恢复视角并清理模糊
        restorePerspective(mc);
        if (BLUR_FADE.isActive() || SHARED_SCREEN_BLUR.isInitialized()) {
            resetBlurState();
        }
    }

    @SubscribeEvent
    public static void onScreenClosing(ScreenEvent.Closing event) {
        // Opening runs before Closing on replacement. Ignore an older instance being replaced.
        if (event.getScreen() != activeRefit.get()) return;
        activeRefit.clear();
        restorePerspective(Minecraft.getInstance());
        if (!ZtConfig.BLUR.get() || effectiveFadeOutMs() <= 1e-4f) {
            resetBlurState();
        } else {
            BLUR_FADE.setTarget(false, System.nanoTime(), effectiveFadeInMs(), effectiveFadeOutMs());
        }
    }

    @SubscribeEvent
    public static void onClientLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        restorePerspective(Minecraft.getInstance());
        resetBlurState();
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel() != null && event.getLevel().isClientSide()) {
            restorePerspective(Minecraft.getInstance());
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
