package org.mods.gd656peek;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import org.mods.gd656peek.client.WallClearanceLimiter;

import static org.junit.jupiter.api.Assertions.*;

class WallClearanceLimiterTest {

    @Test
    void openSpaceAllowsFullLean() {
        float factor = WallClearanceLimiter.computeClearanceFactor(
            new Vec3(0.0, 1.62, 0.0),
            0.0F,
            1,
            PeekRestrictions.PeekPosture.STANDING,
            0.30F,
            0.31,
            0.18,
            0.08,
            (start, dir, maxDist) -> maxDist
        );
        assertEquals(1.0F, factor, 1.0E-5F);
    }

    @Test
    void flushAgainstWallBlocksLeanCompletely() {
        // Player center is 0.30 blocks from a solid wall on the right (-X at yaw=0)
        float rightFactor = WallClearanceLimiter.computeClearanceFactor(
            new Vec3(0.0, 1.62, 0.0),
            0.0F,
            1,
            PeekRestrictions.PeekPosture.STANDING,
            0.30F,
            0.31,
            0.18,
            0.08,
            (start, dir, maxDist) -> dir.x < 0 ? 0.30 : maxDist
        );
        assertEquals(0.0F, rightFactor, 1.0E-5F, "Flush against right wall must completely prevent leaning right");

        // Leaning AWAY from the right wall (left, direction = -1, dir.x > 0) stays 100% open!
        float leftFactor = WallClearanceLimiter.computeClearanceFactor(
            new Vec3(0.0, 1.62, 0.0),
            0.0F,
            -1,
            PeekRestrictions.PeekPosture.STANDING,
            0.30F,
            0.31,
            0.18,
            0.08,
            (start, dir, maxDist) -> dir.x < 0 ? 0.30 : maxDist
        );
        assertEquals(1.0F, leftFactor, 1.0E-5F, "Leaning away from wall should remain unrestricted");
    }

    @Test
    void partialWallGapLeansProportionallyUpToMaxSpace() {
        // Wall is 0.55 blocks away from center -> free space = 0.55 - 0.31 = 0.24 out of required (0.30 + 0.18 = 0.48) => 0.50
        float factor = WallClearanceLimiter.computeClearanceFactor(
            new Vec3(0.0, 1.62, 0.0),
            0.0F,
            1,
            PeekRestrictions.PeekPosture.STANDING,
            0.30F,
            0.31,
            0.18,
            0.08,
            (start, dir, maxDist) -> 0.55
        );
        assertEquals(0.50F, factor, 1.0E-4F);
    }

    @Test
    void tinyGapBelowMinThresholdSnapsToZero() {
        // Free space = 0.33 - 0.31 = 0.02 -> 0.02 / 0.48 = 0.0417 < 0.08 threshold -> snaps to 0.0
        float factor = WallClearanceLimiter.computeClearanceFactor(
            new Vec3(0.0, 1.62, 0.0),
            0.0F,
            1,
            PeekRestrictions.PeekPosture.STANDING,
            0.30F,
            0.31,
            0.18,
            0.08,
            (start, dir, maxDist) -> 0.33
        );
        assertEquals(0.0F, factor, 1.0E-5F);
    }

    @Test
    void lowWaistCoverDoesNotBlockHeadLean() {
        // Wall only exists at Y <= 1.0 (low cover); standing eye is at Y = 1.62 (lowest probe Y = 1.42)
        float factor = WallClearanceLimiter.computeClearanceFactor(
            new Vec3(0.0, 1.62, 0.0),
            0.0F,
            1,
            PeekRestrictions.PeekPosture.STANDING,
            0.30F,
            0.31,
            0.18,
            0.08,
            (start, dir, maxDist) -> start.y <= 1.0 ? 0.30 : maxDist
        );
        assertEquals(1.0F, factor, 1.0E-5F, "Low waist-high cover should not block upper-body/head lean");
    }

    @Test
    void cheekProbeCatchesWallCornerAndProneStaysAboveFloor() {
        // Corner wall only exists at z > 0.08 -> front cheek probe (z = +0.14) catches it at 0.30!
        float cornerFactor = WallClearanceLimiter.computeClearanceFactor(
            new Vec3(0.0, 1.62, 0.0),
            0.0F,
            1,
            PeekRestrictions.PeekPosture.STANDING,
            0.30F,
            0.31,
            0.18,
            0.08,
            (start, dir, maxDist) -> start.z > 0.08 ? 0.30 : maxDist
        );
        assertEquals(0.0F, cornerFactor, 1.0E-5F, "Front cheek probe must prevent clipping into wall corner");

        // Prone eye at Y = 0.40, floor carpet at Y <= 0.25 -> prone probes stay >= 0.32, unaffected by floor!
        float proneFactor = WallClearanceLimiter.computeClearanceFactor(
            new Vec3(0.0, 0.40, 0.0),
            0.0F,
            1,
            PeekRestrictions.PeekPosture.PRONE,
            0.12F,
            0.31,
            0.18,
            0.08,
            (start, dir, maxDist) -> start.y <= 0.25 ? 0.10 : maxDist
        );
        assertEquals(1.0F, proneFactor, 1.0E-5F, "Prone probes must stay clear of floor");
    }
}
