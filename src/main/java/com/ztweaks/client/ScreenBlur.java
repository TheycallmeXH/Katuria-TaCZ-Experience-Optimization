package com.ztweaks.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.TextureUtil;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexSorting;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL30;
import org.slf4j.Logger;

import java.lang.reflect.Method;
import java.nio.ByteBuffer;

/**
 * 纯 GPU 两遍可分离 9-tap 真实高斯模糊（零 {@code glReadPixels} 回读、零自定义 GLSL 冲突）：
 *
 * <p>利用 OpenGL 硬件双线性采样特性，以 5 次带精确高斯权重与亚像素偏移的 {@code CONSTANT_ALPHA}
 * 混合绘制在水平 / 垂直方向各完成一次等价 9-tap 高斯卷积，全部基于 MC 原生 {@code POSITION_TEX} 着色器，
 * 100% 免疫光影/渲染模组的自定义 GLSL 编译冲突：</p>
 * <ul>
 *   <li><b>3D 枪械背后世界景深虚化（{@link #blurWorldInPlace}）</b>：在主手第一人称枪械绘制前，
 *       将刚绘完的世界降采样至 1/4 分辨率并做两轮水平+垂直 9-tap 真实高斯卷积后回写主缓冲，
 *       呈现类似《逃离塔科夫》改装界面的柔滑景深虚化，随后 3D 枪械锐利地渲染在其上；
 *       自动检测当前绑定 FBO 是否为 {@code mainRenderTarget}，开启 Oculus 光影包时自动安全跳过。</li>
 *   <li><b>半透明 UI 面板毛玻璃（{@link #update}）</b>：在 3D 枪械渲染完成后捕获最终画面（含 Y 翻转）
 *       并做一轮水平+垂直 9-tap 高斯卷积，供 {@link ZtUi#blurBackdrop} 直接以单次浮点 UV 贴图绘制。</li>
 * </ul>
 */
public final class ScreenBlur {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final ResourceLocation TEXTURE_ID =
            new ResourceLocation("z_tweaks", "dynamic/glass_blur");

    // 9-tap 真实高斯核（σ ≈ 2.2）对应的 5 组硬件双线性采样偏移（texels）与递进 CONSTANT_ALPHA 权重：
    // 真实权重依次为：0.227027 (0), 0.316216 (+1.3846), 0.316216 (-1.3846), 0.070270 (+3.2308), 0.070270 (-3.2308)
    private static final float[] GAUSS_OFFSETS = {0f, 1.3846154f, -1.3846154f, 3.2307692f, -3.2307692f};
    private static final float[] GAUSS_ALPHAS = {1.0f, 0.5820896f, 0.3679245f, 0.0755814f, 0.0702703f};
    private static final Matrix4f ORTHO_01 = new Matrix4f().setOrtho(0f, 1f, 0f, 1f, -1f, 1f);
    private static final Matrix4f IDENTITY = new Matrix4f();

    /**
     * Oculus/Iris {@code HandRenderer} 将第一人称手部/枪械的 NDC Z 乘以 {@code 0.125f}，
     * 对应窗口深度区间 {@code [0.4375, 0.5625]}；世界几何体（距镜头 > 0.12m）窗口深度严格大于 {@code 0.58}。
     * 在光影最终合成后以 {@code 0.565f} 作为深度遮罩阈值，可精确仅模糊世界背景而保持 3D 枪械 100% 锐利。
     */
    static final float SHADER_HAND_DEPTH_CUTOFF = 0.565f;

    // Oculus / Iris 可选反射桥（零硬依赖，精确检测当前是否启用了光影包）
    private static boolean irisProbeInit;
    private static Object irisApiInstance;
    private static Method irisIsShaderPackInUse;

    private int pingFramebuffer = -1;
    private int pingTexture = -1;
    private int pongFramebuffer = -1;
    private int pongTexture = -1;

    // 光影模式专用深度快照 FBO：在 AFTER_LEVEL 硬件拷贝深度（零着色器干扰），
    // 供 finalizeLevelRendering() 之后做深度遮罩世界模糊
    private int depthFramebuffer = -1;
    private int depthTexture = -1;
    private int depthWidth;
    private int depthHeight;
    private int depthSourceTexId = -1;
    private int depthInternalFormat;
    private boolean depthSnapshotValid;
    private boolean depthMaskUnsupported;

    private int frameWidth;
    private int frameHeight;
    private int blurWidth;
    private int blurHeight;
    private int screenWidth;
    private int screenHeight;

    private FboTextureWrapper textureWrapper;
    private boolean disabled;
    private boolean loggedInit;

    /**
     * 纯 Java、帧率无关的背景模糊淡入淡出状态机（支持 cubic ease-out、滞顿时间上限保护、
     * 动画中途反向平滑衔接与零残余归零）。
     */
    public static final class FadeController {
        public static final float DEFAULT_FADE_IN_MS = 200.0f;
        public static final float DEFAULT_FADE_OUT_MS = 180.0f;
        public static final float MAX_DT_MS = 50.0f;
        public static final float ACTIVE_EPSILON = 0.002f;

        private float value = 0.0f;
        private boolean targetOpen = false;
        private float segStartValue = 0.0f;
        private float segTargetValue = 0.0f;
        private float segElapsedMs = 0.0f;
        private float segDurationMs = 0.0f;
        private long lastUpdateNs = 0L;
        private boolean hasTimestamp = false;

        /** 按动效档位缩放淡入/淡出时长（FULL=1.0, REDUCED=0.45, OFF=0.0）。 */
        public static float scaleDuration(float baseMs, float motionScale) {
            float clampedBase = Math.max(0.0f, baseMs);
            float clampedScale = Math.max(0.0f, motionScale);
            return clampedBase * clampedScale;
        }

        /** 切换目标状态（true=淡入至 1，false=淡出至 0）；中途反向时从当前进度无跳变衔接。 */
        public void setTarget(boolean open, long nowNs, float fadeInMs, float fadeOutMs) {
            float targetVal = open ? 1.0f : 0.0f;
            float baseDuration = open ? Math.max(0.0f, fadeInMs) : Math.max(0.0f, fadeOutMs);
            if (targetOpen == open) {
                if (baseDuration <= 1e-4f && Math.abs(value - targetVal) > 1e-5f) {
                    snapTo(targetVal, nowNs);
                }
                return;
            }
            if (hasTimestamp) {
                advanceByDt(computeClampedDtMs(nowNs));
            }
            targetOpen = open;
            segStartValue = value;
            segTargetValue = targetVal;
            segElapsedMs = 0.0f;
            float distance = Math.abs(segTargetValue - segStartValue);
            segDurationMs = baseDuration * distance;
            if (segDurationMs <= 1e-4f || distance <= 1e-5f) {
                snapTo(segTargetValue, nowNs);
                return;
            }
            lastUpdateNs = nowNs;
            hasTimestamp = true;
        }

        /** 按当前单调时间戳推进状态并返回当前缓动后的模糊强度 [0, 1]。 */
        public float update(boolean open, long nowNs, float fadeInMs, float fadeOutMs) {
            setTarget(open, nowNs, fadeInMs, fadeOutMs);
            float dtMs = computeClampedDtMs(nowNs);
            advanceByDt(dtMs);
            return value;
        }

        /** 是否仍需保持激活（正在打开、或正在淡出尚未完全归零）。 */
        public boolean isActive() {
            return targetOpen || value > ACTIVE_EPSILON;
        }

        /** 当前进度是否足以渲染模糊（低于阈值时跳过绘制，保证零伪影、零稳态开销）。 */
        public boolean isBlurVisible() {
            return value > ACTIVE_EPSILON;
        }

        public float progress() {
            return value;
        }

        public boolean isTargetOpen() {
            return targetOpen;
        }

        /** 立即彻底复位（切屏 / 卸载世界 / 断开连接 / 关闭模糊开关时调用，杜绝卡模糊）。 */
        public void reset() {
            value = 0.0f;
            targetOpen = false;
            segStartValue = 0.0f;
            segTargetValue = 0.0f;
            segElapsedMs = 0.0f;
            segDurationMs = 0.0f;
            lastUpdateNs = 0L;
            hasTimestamp = false;
        }

        private void snapTo(float targetVal, long nowNs) {
            value = targetVal;
            segStartValue = targetVal;
            segTargetValue = targetVal;
            segElapsedMs = 0.0f;
            segDurationMs = 0.0f;
            lastUpdateNs = nowNs;
            hasTimestamp = true;
        }

        private float computeClampedDtMs(long nowNs) {
            if (!hasTimestamp) {
                lastUpdateNs = nowNs;
                hasTimestamp = true;
                return 0.0f;
            }
            long rawDeltaNs = Math.max(0L, nowNs - lastUpdateNs);
            lastUpdateNs = nowNs;
            return Math.min(MAX_DT_MS, rawDeltaNs / 1_000_000.0f);
        }

        private void advanceByDt(float dtMs) {
            if (Math.abs(value - segTargetValue) <= 1e-5f) {
                value = segTargetValue;
                return;
            }
            if (segDurationMs <= 1e-4f) {
                value = segTargetValue;
                return;
            }
            segElapsedMs += Math.max(0.0f, dtMs);
            float u = clamp01(segElapsedMs / segDurationMs);
            float inv = 1.0f - u;
            float eased = 1.0f - inv * inv * inv;
            value = segStartValue + (segTargetValue - segStartValue) * eased;
            if (u >= 1.0f) {
                value = segTargetValue;
            }
            if (!targetOpen && value <= ACTIVE_EPSILON) {
                value = 0.0f;
            }
        }
    }

    /** 计算世界景深高斯模糊在第 1 轮卷积时的有效半径缩放（随淡入/淡出进度平滑趋近 0）。 */
    public static float computeWorldRadiusScale(float strength, float fadeProgress) {
        float p = clamp01(fadeProgress);
        if (p <= FadeController.ACTIVE_EPSILON) {
            return 0.0f;
        }
        float s = clamp01(strength);
        return (0.75f + s * 0.65f) * p;
    }

    /**
     * 计算将 1/4 分辨率模糊缓冲叠回主帧缓冲的混合权重：
     * 在 [0, 0.35] 区间快速而丝滑地从 0 过渡到 1，完全消除 1/4 降采样边界的清晰度跳变，
     * 随后在 [0.35, 1.0] 保持 1.0 权重并由高斯半径连续扩张至满散景。
     */
    public static float computeWorldCompositeAlpha(float fadeProgress) {
        float p = clamp01(fadeProgress);
        if (p <= FadeController.ACTIVE_EPSILON) {
            return 0.0f;
        }
        float ramp = Math.min(1.0f, p / 0.35f);
        return 1.0f - (1.0f - ramp) * (1.0f - ramp);
    }

    /** 计算面板毛玻璃高斯卷积的有效半径缩放。 */
    public static float computePanelRadiusScale(float strength, float fadeProgress) {
        float p = clamp01(fadeProgress);
        if (p <= FadeController.ACTIVE_EPSILON) {
            return 0.0f;
        }
        float s = clamp01(strength);
        return (0.85f + s * 0.75f) * p;
    }

    private static float clamp01(float value) {
        return Math.max(0.0f, Math.min(1.0f, value));
    }

    /**
     * 将目标窗口深度 {@code windowDepth ∈ (0, 1)} 映射为 {@link #ORTHO_01} 投影下的顶点 Z 坐标。
     * ({@code ORTHO_01} 的 {@code near=-1, far=1}，故 {@code z_ndc = -z}、{@code z_win = 0.5 - 0.5*z}。)
     */
    static float depthMaskQuadZ(float windowDepth) {
        float clamped = Math.max(0.0f, Math.min(1.0f, windowDepth));
        return 1.0f - 2.0f * clamped;
    }

    /** 根据主帧缓冲深度纹理的 GL internalFormat 选择兼容的 glTexImage2D pixel format。 */
    static int depthFormatForInternal(int internalFormat) {
        if (internalFormat == GL30.GL_DEPTH24_STENCIL8 || internalFormat == GL30.GL_DEPTH32F_STENCIL8) {
            return GL30.GL_DEPTH_STENCIL;
        }
        return GL11.GL_DEPTH_COMPONENT;
    }

    /** 根据主帧缓冲深度纹理的 GL internalFormat 选择兼容的 glTexImage2D pixel type。 */
    static int depthTypeForInternal(int internalFormat) {
        if (internalFormat == GL30.GL_DEPTH24_STENCIL8) {
            return GL30.GL_UNSIGNED_INT_24_8;
        }
        if (internalFormat == GL30.GL_DEPTH32F_STENCIL8) {
            return GL30.GL_FLOAT_32_UNSIGNED_INT_24_8_REV;
        }
        if (internalFormat == GL30.GL_DEPTH_COMPONENT32F) {
            return GL11.GL_FLOAT;
        }
        if (internalFormat == GL14.GL_DEPTH_COMPONENT16) {
            return GL11.GL_UNSIGNED_SHORT;
        }
        return GL11.GL_UNSIGNED_INT;
    }

    /** 根据主帧缓冲深度纹理的 GL internalFormat 选择 FBO 挂载点（纯深度或深度+模板）。 */
    static int depthAttachmentForInternal(int internalFormat) {
        if (internalFormat == GL30.GL_DEPTH24_STENCIL8 || internalFormat == GL30.GL_DEPTH32F_STENCIL8) {
            return GL30.GL_DEPTH_STENCIL_ATTACHMENT;
        }
        return GL30.GL_DEPTH_ATTACHMENT;
    }

    /**
     * 检测 Oculus / Iris 光影包当前是否处于启用状态（零硬依赖反射，支持 1.7+/1.8+ 与旧版包名）。
     */
    public static boolean isShaderPackActive() {
        if (!irisProbeInit) {
            irisProbeInit = true;
            String[] candidates = {
                    "net.irisshaders.iris.api.v0.IrisApi",
                    "net.coderbot.iris.api.v0.IrisApi"
            };
            for (String className : candidates) {
                try {
                    Class<?> apiClass = Class.forName(className);
                    Method getInstance = apiClass.getMethod("getInstance");
                    Object instance = getInstance.invoke(null);
                    if (instance != null) {
                        Method inUse = apiClass.getMethod("isShaderPackInUse");
                        irisApiInstance = instance;
                        irisIsShaderPackInUse = inUse;
                        break;
                    }
                } catch (ReflectiveOperationException | LinkageError ignored) {
                    // 未安装或包名不匹配，尝试下一个
                }
            }
        }
        if (irisApiInstance == null || irisIsShaderPackInUse == null) {
            return false;
        }
        try {
            return Boolean.TRUE.equals(irisIsShaderPackInUse.invoke(irisApiInstance));
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
            return false;
        }
    }

    public boolean isInitialized() {
        return pingFramebuffer != -1 || pongFramebuffer != -1 || depthFramebuffer != -1 || textureWrapper != null;
    }

    /**
     * 在主手 3D 枪械绘制前对当前世界主帧缓冲执行两轮可分离 9-tap GPU 真实高斯模糊（满强度）。
     */
    public void blurWorldInPlace(Minecraft minecraft, float strength) {
        blurWorldInPlace(minecraft, strength, 1.0f);
    }

    /**
     * 在主手 3D 枪械绘制前对当前世界主帧缓冲执行两轮可分离 9-tap GPU 真实高斯模糊
     * （仅处理颜色缓冲，不触碰深度缓冲，3D 枪械随后锐利地绘制在虚化世界之上）。
     *
     * @param strength     主题声明的模糊强度 [0, 1]
     * @param fadeProgress 当前淡入/淡出进度 [0, 1]；低于阈值时直接跳过，零额外开销
     */
    public void blurWorldInPlace(Minecraft minecraft, float strength, float fadeProgress) {
        float clampedProgress = clamp01(fadeProgress);
        if (disabled || clampedProgress <= FadeController.ACTIVE_EPSILON) {
            return;
        }
        RenderTarget main = minecraft.getMainRenderTarget();
        if (main == null || main.width <= 0 || main.height <= 0) {
            return;
        }
        // 开启 Oculus/Iris 光影包时，RenderHandEvent / AFTER_LEVEL 期间光影管线仍将
        // GameRenderer.getPositionTexShader() 重定向至 ExtendedShader 并在 apply() 时强行切回 gbuffer FBO；
        // 绝不可在此阶段运行高斯着色器，否则会以 1/4 视口把倒置纹理直接覆写进光影 gbuffer 左下角。
        // 光影模式改由 captureDepthSnapshot + blurWorldPostFinalWithDepthMask 在最终合成后安全执行。
        if (isShaderPackActive()) {
            return;
        }
        int currentDraw = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        if (currentDraw != main.frameBufferId) {
            return;
        }
        if (pingFramebuffer == -1
                || pongFramebuffer == -1
                || main.width != frameWidth
                || main.height != frameHeight) {
            int guiW = Math.max(1, minecraft.getWindow().getGuiScaledWidth());
            int guiH = Math.max(1, minecraft.getWindow().getGuiScaledHeight());
            rebuild(minecraft, main, guiW, guiH);
        }
        if (pingFramebuffer == -1 || pongFramebuffer == -1) {
            return;
        }

        float radiusScale = computeWorldRadiusScale(strength, clampedProgress);
        float compositeAlpha = computeWorldCompositeAlpha(clampedProgress);
        if (radiusScale <= 0.0f || compositeAlpha <= 0.0f) {
            return;
        }

        GlStateSnapshot state = captureGlState();
        while (GL11.glGetError() != GL11.GL_NO_ERROR) {
            // drain
        }

        // 1) 主缓冲 → ping（1/4 分辨率，保持原方向不翻转）
        blitColor(main.frameBufferId, pingFramebuffer, main.width, main.height, blurWidth, blurHeight, false);

        // 2) 两轮可分离 9-tap 高斯卷积（半径随 fadeProgress 平滑缩放，无低半径着色器伪影）
        runSeparableGaussianPass(radiusScale);
        runSeparableGaussianPass(radiusScale * 1.65f);

        // 3) 高斯模糊结果回写主缓冲：满权重时走硬件 blit，过渡期按 CONSTANT_ALPHA 仅混合 RGB 消除降采样跳变
        if (compositeAlpha >= 0.999f) {
            blitColor(pingFramebuffer, main.frameBufferId, blurWidth, blurHeight, main.width, main.height, false);
        } else {
            compositeBlurredToMain(main, compositeAlpha);
        }

        int err = GL11.glGetError();
        restoreGlState(state);

        if (err != GL11.GL_NO_ERROR) {
            LOGGER.warn("[Z-Tweaks] World Gaussian blur failed with GL error 0x{}, disabling blur",
                    Integer.toHexString(err));
            disabled = true;
            close();
        }
    }

    /**
     * 光影模式第 1 阶段（在 {@code RenderLevelStageEvent.AFTER_LEVEL} 调用，位于 Oculus
     * {@code HandRenderer.renderSolid} 之后、{@code finalizeLevelRendering()} 之前）：
     * 仅执行一次纯硬件深度 {@code glBlitFramebuffer}，把主缓冲的当前世界+枪械深度快照保存下来，
     * 全程零着色器调用、零视口修改，100% 不干扰光影 gbuffer 管线。
     */
    public void captureDepthSnapshot(Minecraft minecraft) {
        depthSnapshotValid = false;
        if (disabled || depthMaskUnsupported) {
            return;
        }
        RenderTarget main = minecraft.getMainRenderTarget();
        if (main == null || main.width <= 0 || main.height <= 0) {
            return;
        }
        int mainDepthTex = main.getDepthTextureId();
        if (mainDepthTex <= 0) {
            return;
        }
        if (depthFramebuffer == -1
                || main.width != depthWidth
                || main.height != depthHeight
                || mainDepthTex != depthSourceTexId) {
            if (!rebuildDepthSnapshot(main, mainDepthTex)) {
                return;
            }
        }
        if (depthFramebuffer == -1) {
            return;
        }

        int prevRead = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        int prevDraw = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        boolean scissor = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
        if (scissor) {
            GL11.glDisable(GL11.GL_SCISSOR_TEST);
        }
        while (GL11.glGetError() != GL11.GL_NO_ERROR) {
            // drain
        }

        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, main.frameBufferId);
        GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, depthFramebuffer);
        GlStateManager._glBlitFrameBuffer(0, 0, main.width, main.height,
                0, 0, depthWidth, depthHeight, GL11.GL_DEPTH_BUFFER_BIT, GL11.GL_NEAREST);

        int err = GL11.glGetError();
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, prevRead);
        GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, prevDraw);
        if (scissor) {
            GL11.glEnable(GL11.GL_SCISSOR_TEST);
        }

        if (err != GL11.GL_NO_ERROR) {
            LOGGER.warn("[Z-Tweaks] Shader depth snapshot blit failed with GL error 0x{}, falling back without shader world blur",
                    Integer.toHexString(err));
            depthMaskUnsupported = true;
            releaseDepthSnapshot();
            return;
        }
        depthSnapshotValid = true;
    }

    /**
     * 光影模式第 2 阶段（在 Oculus {@code finalizeLevelRendering()} 完成后的 GUI 前阶段调用）：
     * 此时 {@code isRenderingWorld == false}，{@code GameRenderer.getPositionTexShader()} 已恢复原版着色器，
     * 且 {@code main.frameBufferId} 已包含最终色调映射后的世界与 3D 枪械画面。
     * 利用第 1 阶段保存的深度快照与硬件深度测试（{@code GL_LESS}，阈值 {@link #SHADER_HAND_DEPTH_CUTOFF}），
     * 仅对世界背景像素回写两轮 9-tap 高斯虚化，保持 3D 枪械像素 100% 锐利且完整保留光影材质。
     */
    public void blurWorldPostFinalWithDepthMask(Minecraft minecraft, float strength, float fadeProgress) {
        float clampedProgress = clamp01(fadeProgress);
        if (disabled || depthMaskUnsupported || !depthSnapshotValid
                || clampedProgress <= FadeController.ACTIVE_EPSILON) {
            return;
        }
        RenderTarget main = minecraft.getMainRenderTarget();
        if (main == null || main.width <= 0 || main.height <= 0) {
            return;
        }
        if (depthFramebuffer == -1 || main.width != depthWidth || main.height != depthHeight) {
            return;
        }
        int currentDraw = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        if (currentDraw != main.frameBufferId) {
            return;
        }
        if (pingFramebuffer == -1
                || pongFramebuffer == -1
                || main.width != frameWidth
                || main.height != frameHeight) {
            int guiW = Math.max(1, minecraft.getWindow().getGuiScaledWidth());
            int guiH = Math.max(1, minecraft.getWindow().getGuiScaledHeight());
            rebuild(minecraft, main, guiW, guiH);
        }
        if (pingFramebuffer == -1 || pongFramebuffer == -1) {
            return;
        }

        float radiusScale = computeWorldRadiusScale(strength, clampedProgress);
        float compositeAlpha = computeWorldCompositeAlpha(clampedProgress);
        if (radiusScale <= 0.0f || compositeAlpha <= 0.0f) {
            return;
        }

        GlStateSnapshot state = captureGlState();
        while (GL11.glGetError() != GL11.GL_NO_ERROR) {
            // drain
        }

        // 1) 主缓冲 → ping（1/4 分辨率，保持原方向不翻转）
        blitColor(main.frameBufferId, pingFramebuffer, main.width, main.height, blurWidth, blurHeight, false);

        // 2) 两轮可分离 9-tap 高斯卷积（此时 isRenderingWorld=false，使用原版 POSITION_TEX）
        runSeparableGaussianPass(radiusScale);
        runSeparableGaussianPass(radiusScale * 1.65f);

        // 3) 将本帧世界+枪械深度快照回拷至主缓冲深度附件，再用硬件深度测试仅覆写世界背景像素
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, depthFramebuffer);
        GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, main.frameBufferId);
        GlStateManager._glBlitFrameBuffer(0, 0, depthWidth, depthHeight,
                0, 0, main.width, main.height, GL11.GL_DEPTH_BUFFER_BIT, GL11.GL_NEAREST);

        compositeBlurredToMainDepthMasked(main, compositeAlpha, depthMaskQuadZ(SHADER_HAND_DEPTH_CUTOFF));

        // 4) 清空主缓冲深度回 1.0，保证后续 GUI 渲染看到干净的深度缓冲
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, main.frameBufferId);
        RenderSystem.depthMask(true);
        GL11.glClear(GL11.GL_DEPTH_BUFFER_BIT);

        int err = GL11.glGetError();
        restoreGlState(state);

        if (err != GL11.GL_NO_ERROR) {
            LOGGER.warn("[Z-Tweaks] Post-final depth-masked world blur failed with GL error 0x{}, disabling shader world blur",
                    Integer.toHexString(err));
            depthMaskUnsupported = true;
            releaseDepthSnapshot();
        }
    }

    /** 按硬件深度测试（仅通过 z_frag < stored_depth 的世界背景像素）将 pingTexture 叠回主缓冲。 */
    private void compositeBlurredToMainDepthMasked(RenderTarget main, float alpha, float quadZ) {
        RenderSystem.setProjectionMatrix(ORTHO_01, VertexSorting.ORTHOGRAPHIC_Z);
        PoseStack mv = RenderSystem.getModelViewStack();
        mv.pushPose();
        mv.setIdentity();
        RenderSystem.applyModelViewMatrix();

        RenderSystem.enableDepthTest();
        RenderSystem.depthFunc(GL11.GL_LESS);
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.setShader(GameRenderer::getPositionTexShader);
        RenderSystem.setShaderTexture(0, pingTexture);
        RenderSystem.setShaderColor(1f, 1f, 1f, 1f);

        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, main.frameBufferId);
        GlStateManager._viewport(0, 0, main.width, main.height);

        RenderSystem.enableBlend();
        GL14.glBlendColor(1f, 1f, 1f, alpha);
        RenderSystem.blendFuncSeparate(
                GlStateManager.SourceFactor.CONSTANT_ALPHA,
                GlStateManager.DestFactor.ONE_MINUS_CONSTANT_ALPHA,
                GlStateManager.SourceFactor.ZERO,
                GlStateManager.DestFactor.ONE);
        drawFullscreenQuad(0f, 0f, quadZ);

        GL14.glBlendColor(1f, 1f, 1f, 1f);
        RenderSystem.defaultBlendFunc();
        RenderSystem.enableBlend();
        RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
        mv.popPose();
        RenderSystem.applyModelViewMatrix();
    }

    /** 将 pingTexture 按指定 RGB 透明度平滑叠加回主帧缓冲（保持目标 alpha 与深度缓冲不变）。 */
    private void compositeBlurredToMain(RenderTarget main, float alpha) {
        RenderSystem.setProjectionMatrix(ORTHO_01, VertexSorting.ORTHOGRAPHIC_Z);
        PoseStack mv = RenderSystem.getModelViewStack();
        mv.pushPose();
        mv.setIdentity();
        RenderSystem.applyModelViewMatrix();

        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.setShader(GameRenderer::getPositionTexShader);
        RenderSystem.setShaderTexture(0, pingTexture);
        RenderSystem.setShaderColor(1f, 1f, 1f, 1f);

        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, main.frameBufferId);
        GlStateManager._viewport(0, 0, main.width, main.height);

        RenderSystem.enableBlend();
        GL14.glBlendColor(1f, 1f, 1f, alpha);
        RenderSystem.blendFuncSeparate(
                GlStateManager.SourceFactor.CONSTANT_ALPHA,
                GlStateManager.DestFactor.ONE_MINUS_CONSTANT_ALPHA,
                GlStateManager.SourceFactor.ZERO,
                GlStateManager.DestFactor.ONE);
        drawFullscreenQuad(0f, 0f);

        GL14.glBlendColor(1f, 1f, 1f, 1f);
        RenderSystem.defaultBlendFunc();
        RenderSystem.enableBlend();
        RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
        mv.popPose();
        RenderSystem.applyModelViewMatrix();
    }

    /**
     * 每帧 GUI 绘制前调用；捕获含 3D 枪械的最终画面并做一轮 9-tap 高斯卷积，供所有半透明面板采样。
     */
    public void update(Minecraft minecraft, int guiWidth, int guiHeight, float strength, boolean enabled) {
        update(minecraft, guiWidth, guiHeight, strength, enabled, 1.0f);
    }

    /**
     * 每帧 GUI 绘制前调用；按当前淡入/淡出进度捕获并卷积半透明面板毛玻璃纹理。
     */
    public void update(Minecraft minecraft, int guiWidth, int guiHeight, float strength,
                       boolean enabled, float fadeProgress) {
        float clampedProgress = clamp01(fadeProgress);
        if (!enabled || disabled || clampedProgress <= FadeController.ACTIVE_EPSILON) {
            ZtUi.clearBlur();
            return;
        }
        RenderTarget main = minecraft.getMainRenderTarget();
        if (main == null || main.width <= 0 || main.height <= 0) {
            ZtUi.clearBlur();
            return;
        }
        screenWidth = Math.max(1, guiWidth);
        screenHeight = Math.max(1, guiHeight);
        if (pingFramebuffer == -1
                || pongFramebuffer == -1
                || main.width != frameWidth
                || main.height != frameHeight) {
            rebuild(minecraft, main, guiWidth, guiHeight);
        }
        if (textureWrapper == null || pingFramebuffer == -1 || pongFramebuffer == -1) {
            ZtUi.clearBlur();
            return;
        }
        if (!capturePanelBlur(main, strength, clampedProgress)) {
            ZtUi.clearBlur();
            return;
        }
        ZtUi.setBlur(TEXTURE_ID, blurWidth, blurHeight, screenWidth, screenHeight);
    }

    private boolean capturePanelBlur(RenderTarget main, float strength, float fadeProgress) {
        // 确保当前绘制目标确为主帧缓冲（避免其他模组离线 UI FBO 导致采样错位）
        int currentDraw = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        if (currentDraw != main.frameBufferId) {
            return false;
        }
        GlStateSnapshot state = captureGlState();
        while (GL11.glGetError() != GL11.GL_NO_ERROR) {
            // drain
        }

        // 1) 主缓冲 → ping（顺带完成 Y 轴翻转以匹配 GUI 坐标系 v=0 在屏幕顶端）
        blitColor(main.frameBufferId, pingFramebuffer, main.width, main.height, blurWidth, blurHeight, true);

        // 2) 一轮可分离 9-tap 高斯卷积（ping → pong → ping）
        float radiusScale = computePanelRadiusScale(strength, fadeProgress);
        if (radiusScale > 0.0f) {
            runSeparableGaussianPass(radiusScale);
        }

        int err = GL11.glGetError();
        restoreGlState(state);

        if (err != GL11.GL_NO_ERROR) {
            LOGGER.warn("[Z-Tweaks] Panel Gaussian blur failed with GL error 0x{}, disabling blur",
                    Integer.toHexString(err));
            disabled = true;
            close();
            return false;
        }
        return true;
    }

    /** 在 ping ↔ pong 之间执行一次水平 + 垂直 9-tap 高斯卷积（输入 pingTexture，输出回到 pingFramebuffer）。 */
    private void runSeparableGaussianPass(float stride) {
        RenderSystem.setProjectionMatrix(ORTHO_01, VertexSorting.ORTHOGRAPHIC_Z);
        PoseStack mv = RenderSystem.getModelViewStack();
        mv.pushPose();
        mv.setIdentity();
        RenderSystem.applyModelViewMatrix();

        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.setShader(GameRenderer::getPositionTexShader);
        RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
        GlStateManager._viewport(0, 0, blurWidth, blurHeight);

        // Pass A：水平 9-tap（pingTexture → pongFramebuffer）
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, pongFramebuffer);
        RenderSystem.setShaderTexture(0, pingTexture);
        drawGaussianTaps(stride / blurWidth, 0f);

        // Pass B：垂直 9-tap（pongTexture → pingFramebuffer）
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, pingFramebuffer);
        RenderSystem.setShaderTexture(0, pongTexture);
        drawGaussianTaps(0f, stride / blurHeight);

        GL14.glBlendColor(1f, 1f, 1f, 1f);
        RenderSystem.defaultBlendFunc();
        RenderSystem.enableBlend();
        RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
        mv.popPose();
        RenderSystem.applyModelViewMatrix();
    }

    private static void drawGaussianTaps(float stepU, float stepV) {
        // Tap 0：中心采样，关闭混合直接覆写目标 FBO（完全免疫 alpha < 1 的天空/水体像素）
        RenderSystem.disableBlend();
        drawFullscreenQuad(0f, 0f);

        // Tap 1..4：4 组对称双线性偏移，通过 CONSTANT_ALPHA 精确累加 9-tap 高斯权重
        RenderSystem.enableBlend();
        RenderSystem.blendFunc(GlStateManager.SourceFactor.CONSTANT_ALPHA,
                GlStateManager.DestFactor.ONE_MINUS_CONSTANT_ALPHA);
        for (int i = 1; i < GAUSS_OFFSETS.length; i++) {
            float off = GAUSS_OFFSETS[i];
            GL14.glBlendColor(1f, 1f, 1f, GAUSS_ALPHAS[i]);
            drawFullscreenQuad(off * stepU, off * stepV);
        }
    }

    private static void drawFullscreenQuad(float du, float dv) {
        drawFullscreenQuad(du, dv, 0f);
    }

    private static void drawFullscreenQuad(float du, float dv, float z) {
        BufferBuilder buf = Tesselator.getInstance().getBuilder();
        buf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        buf.vertex(IDENTITY, 0f, 0f, z).uv(du, dv).endVertex();
        buf.vertex(IDENTITY, 1f, 0f, z).uv(1f + du, dv).endVertex();
        buf.vertex(IDENTITY, 1f, 1f, z).uv(1f + du, 1f + dv).endVertex();
        buf.vertex(IDENTITY, 0f, 1f, z).uv(du, 1f + dv).endVertex();
        BufferUploader.drawWithShader(buf.end());
    }

    private void rebuild(Minecraft minecraft, RenderTarget main, int guiWidth, int guiHeight) {
        close();
        frameWidth = main.width;
        frameHeight = main.height;
        screenWidth = Math.max(1, guiWidth);
        screenHeight = Math.max(1, guiHeight);

        // 1/4 分辨率作为高斯卷积工作缓冲（2560×1406 → 640×352），兼具丝滑细腻与极低开销
        blurWidth = Math.max(160, Math.min(640, frameWidth / 4));
        blurHeight = Math.max(90, Math.round(blurWidth * (frameHeight / (float) frameWidth)));

        int previousDraw = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        int previousRead = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);

        pingTexture = createLinearTexture(blurWidth, blurHeight);
        pingFramebuffer = createFramebuffer(pingTexture);
        pongTexture = createLinearTexture(blurWidth, blurHeight);
        pongFramebuffer = createFramebuffer(pongTexture);

        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, previousRead);
        GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, previousDraw);

        if (pingFramebuffer == -1 || pongFramebuffer == -1) {
            LOGGER.warn("[Z-Tweaks] Gaussian blur framebuffer setup failed, disabling blur");
            disabled = true;
            close();
            return;
        }

        TextureManager textureManager = minecraft.getTextureManager();
        textureManager.release(TEXTURE_ID);
        textureWrapper = new FboTextureWrapper(pingTexture);
        textureManager.register(TEXTURE_ID, textureWrapper);

        if (!loggedInit) {
            loggedInit = true;
            LOGGER.info("[Z-Tweaks] GPU separable 9-tap Gaussian blur ready ({}x{} -> {}x{})",
                    frameWidth, frameHeight, blurWidth, blurHeight);
        }
        ZtUi.clearBlur();
    }

    private static int createLinearTexture(int width, int height) {
        int tex = TextureUtil.generateTextureId();
        TextureUtil.prepareImage(tex, width, height);
        GlStateManager._bindTexture(tex);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
        GlStateManager._bindTexture(0);
        return tex;
    }

    private static int createFramebuffer(int colorTex) {
        int fbo = GlStateManager.glGenFramebuffers();
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, fbo);
        GlStateManager._glFramebufferTexture2D(GL30.GL_FRAMEBUFFER,
                GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, colorTex, 0);
        int status = GlStateManager.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER);
        if (status != GL30.GL_FRAMEBUFFER_COMPLETE) {
            LOGGER.warn("[Z-Tweaks] Gaussian blur framebuffer incomplete (status 0x{})", Integer.toHexString(status));
            GlStateManager._glDeleteFramebuffers(fbo);
            return -1;
        }
        return fbo;
    }

    private static void blitColor(int srcFbo, int dstFbo, int srcW, int srcH,
                                  int dstW, int dstH, boolean flipY) {
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, srcFbo);
        GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, dstFbo);
        GL11.glReadBuffer(GL30.GL_COLOR_ATTACHMENT0);
        int srcY0 = flipY ? srcH : 0;
        int srcY1 = flipY ? 0 : srcH;
        GlStateManager._glBlitFrameBuffer(0, srcY0, srcW, srcY1,
                0, 0, dstW, dstH, GL11.GL_COLOR_BUFFER_BIT, GL11.GL_LINEAR);
    }

    private boolean rebuildDepthSnapshot(RenderTarget main, int mainDepthTex) {
        releaseDepthSnapshot();

        int prevTex = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        GlStateManager._bindTexture(mainDepthTex);
        int queriedFormat = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_INTERNAL_FORMAT);
        GlStateManager._bindTexture(prevTex);
        int internalFormat = queriedFormat > 0 ? queriedFormat : GL14.GL_DEPTH_COMPONENT24;

        int previousDraw = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        int previousRead = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        while (GL11.glGetError() != GL11.GL_NO_ERROR) {
            // drain
        }

        int tex = TextureUtil.generateTextureId();
        GlStateManager._bindTexture(tex);
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, internalFormat, main.width, main.height, 0,
                depthFormatForInternal(internalFormat), depthTypeForInternal(internalFormat), (ByteBuffer) null);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
        GlStateManager._bindTexture(prevTex);

        int fbo = GlStateManager.glGenFramebuffers();
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, fbo);
        GlStateManager._glFramebufferTexture2D(GL30.GL_FRAMEBUFFER,
                depthAttachmentForInternal(internalFormat), GL11.GL_TEXTURE_2D, tex, 0);
        GL11.glDrawBuffer(GL11.GL_NONE);
        GL11.glReadBuffer(GL11.GL_NONE);
        int status = GlStateManager.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER);
        int err = GL11.glGetError();

        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, previousRead);
        GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, previousDraw);

        if (status != GL30.GL_FRAMEBUFFER_COMPLETE || err != GL11.GL_NO_ERROR) {
            LOGGER.warn("[Z-Tweaks] Shader depth snapshot FBO incomplete (status 0x{}, err 0x{}, fmt 0x{})",
                    Integer.toHexString(status), Integer.toHexString(err), Integer.toHexString(internalFormat));
            GlStateManager._glDeleteFramebuffers(fbo);
            TextureUtil.releaseTextureId(tex);
            depthMaskUnsupported = true;
            return false;
        }

        depthTexture = tex;
        depthFramebuffer = fbo;
        depthWidth = main.width;
        depthHeight = main.height;
        depthSourceTexId = mainDepthTex;
        depthInternalFormat = internalFormat;
        return true;
    }

    private void releaseDepthSnapshot() {
        depthSnapshotValid = false;
        if (depthFramebuffer != -1) {
            GlStateManager._glDeleteFramebuffers(depthFramebuffer);
            depthFramebuffer = -1;
        }
        if (depthTexture != -1) {
            TextureUtil.releaseTextureId(depthTexture);
            depthTexture = -1;
        }
        depthWidth = 0;
        depthHeight = 0;
        depthSourceTexId = -1;
        depthInternalFormat = 0;
    }

    private record GlStateSnapshot(int readFbo, int drawFbo, int readBuf,
                                   int vpX, int vpY, int vpW, int vpH,
                                   boolean scissor, boolean depthTest, boolean depthMask,
                                   int depthFunc, boolean cull, boolean blend,
                                   Matrix4f proj, VertexSorting sort) {
    }

    private static GlStateSnapshot captureGlState() {
        int readFbo = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        int drawFbo = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        int readBuf = GL11.glGetInteger(GL11.GL_READ_BUFFER);
        int[] vp = new int[4];
        GL11.glGetIntegerv(GL11.GL_VIEWPORT, vp);
        boolean scissor = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
        boolean depthTest = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        boolean depthMask = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        int depthFunc = GL11.glGetInteger(GL11.GL_DEPTH_FUNC);
        boolean cull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
        boolean blend = GL11.glIsEnabled(GL11.GL_BLEND);
        if (scissor) {
            GL11.glDisable(GL11.GL_SCISSOR_TEST);
        }
        return new GlStateSnapshot(readFbo, drawFbo, readBuf,
                vp[0], vp[1], vp[2], vp[3],
                scissor, depthTest, depthMask, depthFunc, cull, blend,
                new Matrix4f(RenderSystem.getProjectionMatrix()),
                RenderSystem.getVertexSorting());
    }

    private static void restoreGlState(GlStateSnapshot s) {
        RenderSystem.setProjectionMatrix(s.proj(), s.sort());
        GlStateManager._viewport(s.vpX(), s.vpY(), s.vpW(), s.vpH());
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, s.readFbo());
        GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, s.drawFbo());
        GL11.glReadBuffer(s.readBuf());
        if (s.scissor()) {
            GL11.glEnable(GL11.GL_SCISSOR_TEST);
        }
        if (s.depthTest()) {
            RenderSystem.enableDepthTest();
        } else {
            RenderSystem.disableDepthTest();
        }
        RenderSystem.depthMask(s.depthMask());
        RenderSystem.depthFunc(s.depthFunc());
        if (s.cull()) {
            RenderSystem.enableCull();
        } else {
            RenderSystem.disableCull();
        }
        if (s.blend()) {
            RenderSystem.enableBlend();
        } else {
            RenderSystem.disableBlend();
        }
        RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
    }

    /** 屏幕关闭 / 重建前释放纹理与 FBO；保持 GlStateManager 状态一致。 */
    public void close() {
        ZtUi.clearBlur();
        releaseDepthSnapshot();
        if (textureWrapper != null) {
            Minecraft.getInstance().getTextureManager().release(TEXTURE_ID);
            textureWrapper = null;
        }
        if (pingFramebuffer != -1) {
            GlStateManager._glDeleteFramebuffers(pingFramebuffer);
            pingFramebuffer = -1;
        }
        if (pingTexture != -1) {
            TextureUtil.releaseTextureId(pingTexture);
            pingTexture = -1;
        }
        if (pongFramebuffer != -1) {
            GlStateManager._glDeleteFramebuffers(pongFramebuffer);
            pongFramebuffer = -1;
        }
        if (pongTexture != -1) {
            TextureUtil.releaseTextureId(pongTexture);
            pongTexture = -1;
        }
        frameWidth = 0;
        frameHeight = 0;
    }

    /** 把 FBO 颜色附件直接暴露给 {@link TextureManager}，避免 CPU 回读与二次上传。 */
    private static final class FboTextureWrapper extends AbstractTexture {
        private final int glId;

        private FboTextureWrapper(int glId) {
            this.glId = glId;
            this.id = glId;
        }

        @Override
        public int getId() {
            return glId;
        }

        @Override
        public void load(ResourceManager manager) {
            // 纹理内容由 GPU FBO 高斯卷积维护，不从资源包加载
        }

        @Override
        public void releaseId() {
            // 生命周期由 ScreenBlur.close() 统一释放，防止 TextureManager 重复 delete
        }
    }
}
