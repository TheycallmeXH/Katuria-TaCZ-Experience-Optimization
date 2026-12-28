package com.ztweaks.client;

import com.ztweaks.config.ZtConfig;
import org.junit.jupiter.api.Test;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL30;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScreenBlurFadeTest {

    private static final long MS = 1_000_000L;

    @Test
    void colorBuffersKeepNormalQuarterScaleAndReuseEffectiveSizes() {
        assertEquals(new ScreenBlur.BlurSize(480, 270), ScreenBlur.BlurSize.forFrame(1920, 1080));
        assertEquals(new ScreenBlur.BlurSize(640, 352), ScreenBlur.BlurSize.forFrame(2560, 1406));
        assertEquals(new ScreenBlur.BlurSize(640, 360), ScreenBlur.BlurSize.forFrame(3840, 2160));
        assertEquals(ScreenBlur.BlurSize.forFrame(1920, 1080), ScreenBlur.BlurSize.forFrame(1921, 1081));
        assertEquals(ScreenBlur.BlurSize.forFrame(3840, 2160), ScreenBlur.BlurSize.forFrame(7680, 4320));
    }

    @Test
    void extremeResizeNeverUpscalesTheOtherAxisOrAllocatesZeroDimensions() {
        assertEquals(new ScreenBlur.BlurSize(1, 540), ScreenBlur.BlurSize.forFrame(1, 2160));
        assertEquals(new ScreenBlur.BlurSize(540, 1), ScreenBlur.BlurSize.forFrame(2160, 1));
        assertEquals(new ScreenBlur.BlurSize(360, 640), ScreenBlur.BlurSize.forFrame(2160, 3840));
        for (int w : new int[]{0, 1, 3, 512, 2560, 8192, Integer.MAX_VALUE}) {
            for (int h : new int[]{0, 1, 3, 512, 2560, 8192, Integer.MAX_VALUE}) {
                var size = ScreenBlur.BlurSize.forFrame(w, h);
                assertTrue(size.width() >= 1 && size.width() <= Math.min(640, Math.max(w, 1)));
                assertTrue(size.height() >= 1 && size.height() <= Math.min(640, Math.max(h, 1)));
            }
        }
    }

    @Test
    void fadeInRampsSmoothlyWithCubicEaseOutAndReachesOne() {
        ScreenBlur.FadeController controller = new ScreenBlur.FadeController();
        assertFalse(controller.isActive());
        assertFalse(controller.isBlurVisible());
        assertEquals(0.0f, controller.progress(), 1e-6f);

        long now = 1_000L * MS;
        float atStart = controller.update(true, now, 200.0f, 180.0f);
        assertEquals(0.0f, atStart, 1e-6f);
        assertTrue(controller.isActive());

        float prev = atStart;
        // Advance in 20ms steps across 200ms fade-in
        for (int step = 1; step <= 10; step++) {
            now += 20L * MS;
            float curr = controller.update(true, now, 200.0f, 180.0f);
            assertTrue(curr >= prev, "Fade-in must be monotonically non-decreasing at step " + step);
            if (step == 5) {
                // At u = 0.5, cubic ease-out = 1 - 0.5^3 = 0.875
                assertEquals(0.875f, curr, 1e-3f);
            }
            prev = curr;
        }
        assertEquals(1.0f, controller.progress(), 1e-5f);
        assertTrue(controller.isActive());
        assertTrue(controller.isBlurVisible());
    }

    @Test
    void fadeOutDecaysSmoothlyToZeroAndStopsActive() {
        ScreenBlur.FadeController controller = new ScreenBlur.FadeController();
        long now = 5_000L * MS;
        // Snap open quickly with 0ms fade-in
        assertEquals(1.0f, controller.update(true, now, 0.0f, 180.0f), 1e-6f);

        // Start fade-out over 180ms
        controller.setTarget(false, now, 200.0f, 180.0f);
        assertTrue(controller.isActive());
        assertEquals(1.0f, controller.progress(), 1e-6f);

        float prev = 1.0f;
        for (int step = 1; step <= 9; step++) {
            now += 20L * MS;
            float curr = controller.update(false, now, 200.0f, 180.0f);
            assertTrue(curr <= prev, "Fade-out must be monotonically non-increasing at step " + step);
            if (step <= 7) {
                assertTrue(curr > 0.0f && curr < 1.0f, "Mid fade-out must be strictly between 0 and 1");
            }
            prev = curr;
        }
        assertEquals(0.0f, controller.progress(), 1e-6f);
        assertFalse(controller.isActive(), "Controller must become inactive once fade-out reaches 0");
        assertFalse(controller.isBlurVisible());
    }

    @Test
    void rapidOpenCloseReopenResumesSmoothlyWithoutPop() {
        ScreenBlur.FadeController controller = new ScreenBlur.FadeController();
        long now = 10_000L * MS;

        controller.setTarget(true, now, 200.0f, 180.0f);
        now += 40L * MS;
        float midOpen = controller.update(true, now, 200.0f, 180.0f);
        assertTrue(midOpen > 0.3f && midOpen < 0.7f);

        // Immediately close mid-fade-in: must start decaying from exact current progress without jumping
        controller.setTarget(false, now, 200.0f, 180.0f);
        assertEquals(midOpen, controller.progress(), 1e-5f, "Reversing to fade-out must not pop");

        now += 30L * MS;
        float midClose = controller.update(false, now, 200.0f, 180.0f);
        assertTrue(midClose < midOpen && midClose > 0.05f, "Must decay smoothly below midOpen");

        // Reopen mid-fade-out: must resume ramping from exact current progress without flashing to 0 or 1
        controller.setTarget(true, now, 200.0f, 180.0f);
        assertEquals(midClose, controller.progress(), 1e-5f, "Reopening mid-fade must not pop");

        now += 40L * MS;
        float resumed = controller.update(true, now, 200.0f, 180.0f);
        assertTrue(resumed > midClose && resumed < 1.0f);

        // Finish remaining fade-in
        for (int i = 0; i < 6; i++) {
            now += 40L * MS;
            controller.update(true, now, 200.0f, 180.0f);
        }
        assertEquals(1.0f, controller.progress(), 1e-5f);
    }

    @Test
    void lagSpikeDeltaTimeIsCapped() {
        ScreenBlur.FadeController controller = new ScreenBlur.FadeController();
        long now = 20_000L * MS;
        controller.setTarget(true, now, 200.0f, 180.0f);

        // Simulate a 500ms lag spike — should only advance by MAX_DT_MS (50ms), not jump to 1.0
        now += 500L * MS;
        float afterSpike = controller.update(true, now, 200.0f, 180.0f);
        // u = 50 / 200 = 0.25 -> cubic ease-out = 1 - 0.75^3 = 0.578125
        assertEquals(0.578125f, afterSpike, 1e-3f);
        assertTrue(afterSpike < 1.0f);
    }

    @Test
    void reducedAndOffMotionScaleDurationsCorrectly() {
        assertEquals(200.0f,
                ScreenBlur.FadeController.scaleDuration(200.0f, ZtRefitTakeover.motionDurationScale(ZtConfig.Motion.FULL)),
                1e-4f);
        assertEquals(90.0f,
                ScreenBlur.FadeController.scaleDuration(200.0f, ZtRefitTakeover.motionDurationScale(ZtConfig.Motion.REDUCED)),
                1e-4f);
        assertEquals(0.0f,
                ScreenBlur.FadeController.scaleDuration(200.0f, ZtRefitTakeover.motionDurationScale(ZtConfig.Motion.OFF)),
                1e-4f);

        // Motion.OFF (0ms) snaps cleanly on both open and close
        ScreenBlur.FadeController controller = new ScreenBlur.FadeController();
        long now = 30_000L * MS;
        assertEquals(1.0f, controller.update(true, now, 0.0f, 0.0f), 1e-6f);
        assertEquals(0.0f, controller.update(false, now + 16L * MS, 0.0f, 0.0f), 1e-6f);
        assertFalse(controller.isActive());
    }

    @Test
    void resetImmediatelyClearsState() {
        ScreenBlur.FadeController controller = new ScreenBlur.FadeController();
        long now = 40_000L * MS;
        controller.update(true, now, 0.0f, 180.0f);
        assertTrue(controller.isActive());
        assertEquals(1.0f, controller.progress(), 1e-6f);

        controller.reset();
        assertFalse(controller.isActive());
        assertFalse(controller.isBlurVisible());
        assertFalse(controller.isTargetOpen());
        assertEquals(0.0f, controller.progress(), 1e-6f);
    }

    @Test
    void radiusAndCompositeAlphaSkipBelowEpsilonAndRampSmoothly() {
        assertEquals(0.0f, ScreenBlur.computeWorldRadiusScale(0.8f, 0.0f), 1e-6f);
        assertEquals(0.0f, ScreenBlur.computeWorldRadiusScale(0.8f, ScreenBlur.FadeController.ACTIVE_EPSILON), 1e-6f);
        assertEquals(0.0f, ScreenBlur.computeWorldCompositeAlpha(0.0f), 1e-6f);
        assertEquals(0.0f, ScreenBlur.computeWorldCompositeAlpha(ScreenBlur.FadeController.ACTIVE_EPSILON), 1e-6f);
        assertEquals(0.0f, ScreenBlur.computePanelRadiusScale(0.8f, 0.0f), 1e-6f);

        float prevRadius = 0.0f;
        float prevAlpha = 0.0f;
        for (int i = 1; i <= 20; i++) {
            float p = i / 20.0f;
            float r = ScreenBlur.computeWorldRadiusScale(0.8f, p);
            float a = ScreenBlur.computeWorldCompositeAlpha(p);
            float pr = ScreenBlur.computePanelRadiusScale(0.8f, p);
            assertTrue(r > prevRadius, "World blur radius must strictly grow with progress");
            assertTrue(a >= prevAlpha && a <= 1.0f, "Composite alpha must grow monotonically within [0, 1]");
            assertTrue(pr > 0.0f, "Panel blur radius must stay positive above epsilon");
            prevRadius = r;
            prevAlpha = a;
        }
        assertEquals(0.75f + 0.8f * 0.65f, ScreenBlur.computeWorldRadiusScale(0.8f, 1.0f), 1e-5f);
        assertEquals(1.0f, ScreenBlur.computeWorldCompositeAlpha(1.0f), 1e-5f);
        assertEquals(0.85f + 0.8f * 0.75f, ScreenBlur.computePanelRadiusScale(0.8f, 1.0f), 1e-5f);
    }

    @Test
    void shaderDepthMaskCutoffSeparatesHandFromWorldInOrtho01() {
        // Oculus/Iris HandRenderer scales hand NDC Z by 0.125 -> window depth in [0.4375, 0.5625]
        float maxHandWindowDepth = 0.5f + 0.5f * 0.125f;
        assertTrue(ScreenBlur.SHADER_HAND_DEPTH_CUTOFF > maxHandWindowDepth,
                "Depth cutoff must exceed Oculus hand max window depth 0.5625");
        assertTrue(ScreenBlur.SHADER_HAND_DEPTH_CUTOFF < 0.58f,
                "Depth cutoff must stay below nearby world geometry depth");

        // ORTHO_01 maps z_ndc = -z, z_win = 0.5 - 0.5 * z
        float quadZ = ScreenBlur.depthMaskQuadZ(ScreenBlur.SHADER_HAND_DEPTH_CUTOFF);
        float projectedWinZ = 0.5f - 0.5f * quadZ;
        assertEquals(ScreenBlur.SHADER_HAND_DEPTH_CUTOFF, projectedWinZ, 1e-6f);
        assertEquals(1.0f, ScreenBlur.depthMaskQuadZ(0.0f), 1e-6f);
        assertEquals(0.0f, ScreenBlur.depthMaskQuadZ(0.5f), 1e-6f);
        assertEquals(-1.0f, ScreenBlur.depthMaskQuadZ(1.0f), 1e-6f);
    }

    @Test
    void depthFormatHelpersMatchOpenGlBlitRequirements() {
        // Combined depth-stencil formats
        assertEquals(GL30.GL_DEPTH_STENCIL, ScreenBlur.depthFormatForInternal(GL30.GL_DEPTH24_STENCIL8));
        assertEquals(GL30.GL_UNSIGNED_INT_24_8, ScreenBlur.depthTypeForInternal(GL30.GL_DEPTH24_STENCIL8));
        assertEquals(GL30.GL_DEPTH_STENCIL_ATTACHMENT, ScreenBlur.depthAttachmentForInternal(GL30.GL_DEPTH24_STENCIL8));

        assertEquals(GL30.GL_DEPTH_STENCIL, ScreenBlur.depthFormatForInternal(GL30.GL_DEPTH32F_STENCIL8));
        assertEquals(GL30.GL_FLOAT_32_UNSIGNED_INT_24_8_REV, ScreenBlur.depthTypeForInternal(GL30.GL_DEPTH32F_STENCIL8));
        assertEquals(GL30.GL_DEPTH_STENCIL_ATTACHMENT, ScreenBlur.depthAttachmentForInternal(GL30.GL_DEPTH32F_STENCIL8));

        // Pure depth formats
        assertEquals(GL11.GL_DEPTH_COMPONENT, ScreenBlur.depthFormatForInternal(GL14.GL_DEPTH_COMPONENT24));
        assertEquals(GL11.GL_UNSIGNED_INT, ScreenBlur.depthTypeForInternal(GL14.GL_DEPTH_COMPONENT24));
        assertEquals(GL30.GL_DEPTH_ATTACHMENT, ScreenBlur.depthAttachmentForInternal(GL14.GL_DEPTH_COMPONENT24));

        assertEquals(GL11.GL_DEPTH_COMPONENT, ScreenBlur.depthFormatForInternal(GL30.GL_DEPTH_COMPONENT32F));
        assertEquals(GL11.GL_FLOAT, ScreenBlur.depthTypeForInternal(GL30.GL_DEPTH_COMPONENT32F));
        assertEquals(GL30.GL_DEPTH_ATTACHMENT, ScreenBlur.depthAttachmentForInternal(GL30.GL_DEPTH_COMPONENT32F));

        assertEquals(GL11.GL_UNSIGNED_SHORT, ScreenBlur.depthTypeForInternal(GL14.GL_DEPTH_COMPONENT16));
    }

    @Test
    void shaderPackProbeReturnsFalseSafelyWithoutIrisOnClasspath() {
        assertFalse(ScreenBlur.isShaderPackActive());
    }
}
