package org.mods.gd656peek;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CornerBraceRecoilTest {

    @Test
    void detectsCornerWallBraceWhenLeaningAroundEdge() {
        // Player facing South (+Z, yaw=0), wall right in front of stationary body at Z = 0.8,
        // but X <= -0.2 (right side when facing +Z) is open air!
        Vec3 anchorEye = new Vec3(0.0, 65.62, 0.0);
        Vec3 leanedRightEye = new Vec3(-0.60, 65.62, 0.0);

        CornerBraceRecoilHelper.RayProbe cornerWall = (start, dir, maxDist) -> {
            // Solid wall occupies x >= -0.1, z in [0.7, 1.7]
            if (dir.z > 0.5 && start.x >= -0.1) {
                return Math.min(maxDist, 0.7);
            }
            return maxDist;
        };

        assertTrue(
            CornerBraceRecoilHelper.detectCoverBrace(
                anchorEye, leanedRightEye, 0.0F, 1,
                CornerBraceRecoilHelper.DEFAULT_COVER_RANGE,
                CornerBraceRecoilHelper.DEFAULT_CLEAR_SIGHT_RANGE,
                cornerWall
            ),
            "Peeking right around solid corner wall should detect cover brace"
        );
    }

    @Test
    void detectsDoorframeShoulderBraceOnNonLeaningSide() {
        // Player facing South (+Z, yaw=0), open space in front, solid pillar on left side (+X = 0.55)
        // Leaning right (direction = +1), left shoulder braces against the pillar
        Vec3 anchorEye = new Vec3(0.0, 65.62, 0.0);
        Vec3 leanedRightEye = new Vec3(-0.45, 65.62, 0.0);

        CornerBraceRecoilHelper.RayProbe sidePillar = (start, dir, maxDist) -> {
            if (dir.x > 0.5) { // Left direction (+X for yaw=0) hits doorframe pillar at 0.55 blocks
                return Math.min(maxDist, 0.55);
            }
            return maxDist;
        };

        assertTrue(
            CornerBraceRecoilHelper.detectCoverBrace(
                anchorEye, leanedRightEye, 0.0F, 1,
                CornerBraceRecoilHelper.DEFAULT_COVER_RANGE,
                CornerBraceRecoilHelper.DEFAULT_CLEAR_SIGHT_RANGE,
                sidePillar
            ),
            "Bracing opposite shoulder against doorway/pillar should detect cover brace"
        );
    }

    @Test
    void rejectsOpenFieldAndBlockedForwardSightline() {
        Vec3 anchorEye = new Vec3(0.0, 65.62, 0.0);
        Vec3 leanedRightEye = new Vec3(-0.50, 65.62, 0.0);

        // Open field: nothing nearby
        assertFalse(
            CornerBraceRecoilHelper.detectCoverBrace(
                anchorEye, leanedRightEye, 0.0F, 1,
                CornerBraceRecoilHelper.DEFAULT_COVER_RANGE,
                CornerBraceRecoilHelper.DEFAULT_CLEAR_SIGHT_RANGE,
                (start, dir, maxDist) -> maxDist
            ),
            "Open field must not trigger corner brace"
        );

        // Solid infinite wall right in front of BOTH anchor and leaned eye (shooting into a wall!)
        assertFalse(
            CornerBraceRecoilHelper.detectCoverBrace(
                anchorEye, leanedRightEye, 0.0F, 1,
                CornerBraceRecoilHelper.DEFAULT_COVER_RANGE,
                CornerBraceRecoilHelper.DEFAULT_CLEAR_SIGHT_RANGE,
                (start, dir, maxDist) -> dir.z > 0.5 ? Math.min(maxDist, 0.6) : maxDist
            ),
            "Blocked forward sightline from leaned eye must not trigger corner brace"
        );
    }

    @Test
    void computesProportionalMultiplierWithGuards() {
        // Disabled -> 1.0
        assertEquals(1.0F, CornerBraceRecoilHelper.computeEffectiveRecoilMultiplier(false, true, true, true, 1.0F, 0.80F), 1.0E-5F);
        // Mid-air -> 1.0
        assertEquals(1.0F, CornerBraceRecoilHelper.computeEffectiveRecoilMultiplier(true, false, false, true, 1.0F, 0.80F), 1.0E-5F);
        // Require cover but no cover -> 1.0
        assertEquals(1.0F, CornerBraceRecoilHelper.computeEffectiveRecoilMultiplier(true, true, true, false, 1.0F, 0.80F), 1.0E-5F);
        // Require cover disabled -> active anywhere grounded!
        assertEquals(0.80F, CornerBraceRecoilHelper.computeEffectiveRecoilMultiplier(true, false, true, false, 1.0F, 0.80F), 1.0E-5F);
        // Tiny micro-tap (0.20 <= 0.35) -> 1.0
        assertEquals(1.0F, CornerBraceRecoilHelper.computeEffectiveRecoilMultiplier(true, true, true, true, 0.20F, 0.80F), 1.0E-5F);
        // Halfway in ramp (0.575 = midpoint of [0.35, 0.80]) -> 0.90 (halfway between 1.0 and 0.80)
        assertEquals(0.90F, CornerBraceRecoilHelper.computeEffectiveRecoilMultiplier(true, true, true, true, 0.575F, 0.80F), 1.0E-4F);
        // Full lean (0.85 >= 0.80) -> full 0.82 bonus
        assertEquals(0.82F, CornerBraceRecoilHelper.computeEffectiveRecoilMultiplier(true, true, true, true, 0.85F, 0.82F), 1.0E-5F);
    }
}
