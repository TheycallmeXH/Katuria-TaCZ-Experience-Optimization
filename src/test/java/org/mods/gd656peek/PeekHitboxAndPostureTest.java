package org.mods.gd656peek;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import org.mods.gd656peek.compat.tacz.TaczPeekHitboxHelper;

import static org.junit.jupiter.api.Assertions.*;

class PeekHitboxAndPostureTest {

    @Test
    void standingHitboxSeparatesTorsoFromHeadshot() {
        PeekHitboxGeometry.HitboxSet set = PeekHitboxGeometry.buildFromPose(
            Vec3.ZERO, 0.0F, PeekRestrictions.PeekPosture.STANDING, 15.0F, -0.30F
        );

        // Ray straight through torso center -> hit, NOT headshot when preciseHeadHitbox=true
        Vec3 torsoCenter = set.torso().center();
        TaczPeekHitboxHelper.HitCandidate torsoHit = TaczPeekHitboxHelper.clipHitboxSet(
            set, torsoCenter.add(0.0, 0.0, -3.0), torsoCenter.add(0.0, 0.0, 3.0), true
        );
        assertNotNull(torsoHit, "Ray through torso center should hit");
        assertFalse(torsoHit.headshot, "Torso hit must NOT be counted as headshot");

        // Ray straight through head center -> hit, headshot == true
        Vec3 headCenter = set.head().center();
        TaczPeekHitboxHelper.HitCandidate headHit = TaczPeekHitboxHelper.clipHitboxSet(
            set, headCenter.add(0.0, 0.0, -3.0), headCenter.add(0.0, 0.0, 3.0), true
        );
        assertNotNull(headHit, "Ray through head center should hit");
        assertTrue(headHit.headshot, "Head hit MUST be counted as headshot");
    }

    @Test
    void proneHitboxStaysGroundedAndSeparatesHeadshot() {
        PeekHitboxGeometry.HitboxSet proneSet = PeekHitboxGeometry.buildFromPose(
            Vec3.ZERO, 0.0F, PeekRestrictions.PeekPosture.PRONE, 10.0F, -0.12F
        );

        assertEquals(PeekRestrictions.PeekPosture.PRONE, proneSet.posture());
        assertTrue(proneSet.lowerBody().maxY <= 0.65, "Prone legs maxY must stay grounded");
        assertTrue(proneSet.torso().maxY() <= 0.65, "Prone torso maxY must stay grounded");
        assertTrue(proneSet.head().maxY() <= 0.65, "Prone head maxY must stay grounded");

        // Shot at standing chest height (Y = 1.3) must completely MISS a prone player
        TaczPeekHitboxHelper.HitCandidate highMiss = TaczPeekHitboxHelper.clipHitboxSet(
            proneSet, new Vec3(0.0, 1.3, -3.0), new Vec3(0.0, 1.3, 3.0), true
        );
        assertNull(highMiss, "Standing-height shot must miss a prone player");

        // Shot at prone head center hits as headshot
        Vec3 headCenter = proneSet.head().center();
        TaczPeekHitboxHelper.HitCandidate proneHeadHit = TaczPeekHitboxHelper.clipHitboxSet(
            proneSet, headCenter.add(-2.0, 0.0, 0.0), headCenter.add(2.0, 0.0, 0.0), true
        );
        assertNotNull(proneHeadHit);
        assertTrue(proneHeadHit.headshot);
    }
}
