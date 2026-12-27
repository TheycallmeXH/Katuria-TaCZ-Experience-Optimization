package com.txttext.taczlabs.hud.indicator;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ThirdPersonHitTrackerTest {

    private static Matrix4f perspective() {
        return new Matrix4f().setPerspective((float) Math.toRadians(70.0), 16.0f / 9.0f, 0.05f, 200.0f);
    }

    @Test
    void pointDirectlyAheadProjectsToExactScreenCenter() {
        Matrix4f mv = new Matrix4f(); // camera at origin looking along -Z
        Matrix4f proj = perspective();

        ThirdPersonHitTracker.ProjectionResult res = ThirdPersonHitTracker.projectWorldToGui(
                0.0, 0.0, -10.0,
                0.0, 0.0, 0.0,
                mv, proj,
                640f, 360f
        );

        assertEquals(ThirdPersonHitTracker.ProjectionStatus.PROJECTED, res.status());
        assertEquals(320f, res.guiX(), 1e-3f);
        assertEquals(180f, res.guiY(), 1e-3f);
    }

    @Test
    void overTheShoulderParallaxProjectsRightOfCenterLikeScreenshot() {
        // Camera shifted left (-0.975 on X) and behind (+2.825 on Z) relative to player at origin,
        // looking parallel down -Z; target directly in front of player at (0, 0, -4.0).
        // Relative to camera, target is at (+0.975, 0, -6.825) -> should project clearly right of center.
        Matrix4f mv = new Matrix4f();
        Matrix4f proj = perspective();

        ThirdPersonHitTracker.ProjectionResult res = ThirdPersonHitTracker.projectWorldToGui(
                0.0, 0.0, -4.0,
                -0.975, 0.0, 2.825,
                mv, proj,
                640f, 360f
        );

        assertEquals(ThirdPersonHitTracker.ProjectionStatus.PROJECTED, res.status());
        assertTrue(res.guiX() > 320f + 25f, "Expected right-of-center parallax shift, got guiX=" + res.guiX());
        assertEquals(180f, res.guiY(), 1e-3f);
    }

    @Test
    void worldUpMapsToSmallerGuiY() {
        Matrix4f mv = new Matrix4f();
        Matrix4f proj = perspective();

        ThirdPersonHitTracker.ProjectionResult above = ThirdPersonHitTracker.projectWorldToGui(
                0.0, 1.5, -8.0,
                0.0, 0.0, 0.0,
                mv, proj,
                640f, 360f
        );

        assertEquals(ThirdPersonHitTracker.ProjectionStatus.PROJECTED, above.status());
        assertTrue(above.guiY() < 180f, "Higher world Y should map to smaller top-left GUI Y");
    }

    @Test
    void pointBehindCameraReturnsOffscreenInsteadOfInvertedProjection() {
        Matrix4f mv = new Matrix4f();
        Matrix4f proj = perspective();

        ThirdPersonHitTracker.ProjectionResult behind = ThirdPersonHitTracker.projectWorldToGui(
                0.0, 0.0, 5.0,
                0.0, 0.0, 0.0,
                mv, proj,
                640f, 360f
        );

        assertEquals(ThirdPersonHitTracker.ProjectionStatus.OFFSCREEN, behind.status());
    }

    @Test
    void pointFarOutsideViewportReturnsOffscreen() {
        Matrix4f mv = new Matrix4f();
        Matrix4f proj = perspective();

        ThirdPersonHitTracker.ProjectionResult farSide = ThirdPersonHitTracker.projectWorldToGui(
                50.0, 0.0, -5.0,
                0.0, 0.0, 0.0,
                mv, proj,
                640f, 360f
        );

        assertEquals(ThirdPersonHitTracker.ProjectionStatus.OFFSCREEN, farSide.status());
    }

    @Test
    void headshotPreferredHitboxFocusesOnUpperHeadRegion() {
        AABB pillagerBox = new AABB(-0.3, 0.0, -0.3, 0.3, 1.95, 0.3);
        double eyeY = 1.66;

        AABB exactHeadBox = ThirdPersonHitTracker.buildPreferredHitbox(pillagerBox, eyeY, true, 0.0);
        AABB paddedBodyBox = ThirdPersonHitTracker.buildPreferredHitbox(pillagerBox, eyeY, false, 0.12);

        assertTrue(exactHeadBox.minY > 1.0, "Headbox minY should stay in upper head region, got " + exactHeadBox.minY);
        assertTrue(exactHeadBox.contains(0.0, eyeY, 0.0));
        assertEquals(-0.3, exactHeadBox.minX, 1e-6);
        assertEquals(0.3, exactHeadBox.maxX, 1e-6);
        assertTrue(paddedBodyBox.minY < 0.0);
    }

    @Test
    void closestPointOnAabbClampsOutsideBulletPosition() {
        AABB box = new AABB(1.0, 2.0, 3.0, 2.0, 4.0, 4.0);
        Vec3 clamped = ThirdPersonHitTracker.closestPointOnAABB(new Vec3(5.0, 3.0, -1.0), box);

        assertEquals(2.0, clamped.x, 1e-6);
        assertEquals(3.0, clamped.y, 1e-6);
        assertEquals(3.0, clamped.z, 1e-6);
    }
}
