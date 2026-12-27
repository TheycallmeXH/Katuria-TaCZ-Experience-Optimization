package org.mods.gd656peek;

import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * 3-part posture-aware hitbox geometry (lowerBody AABB, torso OBB, head OBB).
 * Properly separates torso (non-headshot) from head (headshot) and supports prone posture.
 */
public final class PeekHitboxGeometry {
    private static final Vec3 WORLD_UP = new Vec3(0.0, 1.0, 0.0);

    private PeekHitboxGeometry() {
    }

    public static HitboxSet build(Player player, float angleDeg, float lateralOffset) {
        PeekRestrictions.PeekPosture posture = PeekRestrictions.resolvePosture(player);
        return buildFromPose(player.position(), player.getYRot(), posture, angleDeg, lateralOffset);
    }

    public static HitboxSet buildFromPose(
        Vec3 pos,
        float yRot,
        PeekRestrictions.PeekPosture posture,
        float angleDeg,
        float lateralOffset
    ) {
        Vec3 right = PeekMath.getOffsetBasisVector(yRot).normalize();
        Vec3 forward = PeekMath.getForwardVector(yRot).normalize();
        float angleRad = -((float) Math.toRadians(angleDeg));
        float normalizedOffset = Mth.clamp(Math.abs(lateralOffset) / 0.3F, 0.0F, 2.0F);

        if (posture == PeekRestrictions.PeekPosture.PRONE) {
            return buildProneHitboxes(pos, right, forward, angleRad, lateralOffset);
        }

        boolean crouching = posture == PeekRestrictions.PeekPosture.CROUCHING;
        double crouchDrop = crouching ? 0.14 : 0.0;
        AABB lowerBody = buildLowerBodyAabb(pos, crouchDrop);

        Vec3 waist = new Vec3(pos.x, pos.y + 0.72 - crouchDrop, pos.z);
        Vec3 axisRight = rotateRightAroundForward(right, angleRad).normalize();
        Vec3 axisUp = rotateUpAroundForward(right, angleRad).normalize();

        double torsoHalfUp = crouching ? 0.26 : 0.33;
        double torsoCenterUp = crouching ? 0.34 : 0.42;
        double torsoOffsetScale = ServerConfig.keepFeetStationary ? 0.55 : 0.18;
        double headOffsetScale = ServerConfig.keepFeetStationary ? 0.95 : 0.24;
        Vec3 torsoCenter = waist
            .add(right.scale(lateralOffset * torsoOffsetScale))
            .add(axisUp.scale(torsoCenterUp))
            .add(forward.scale(normalizedOffset * 0.03));
        OrientedBox torso = new OrientedBox(
            torsoCenter, axisRight, axisUp, forward, 0.28, torsoHalfUp, 0.18
        );

        double headCenterUp = crouching ? 0.78 : 0.94;
        Vec3 headCenter = waist
            .add(right.scale(lateralOffset * headOffsetScale))
            .add(axisUp.scale(headCenterUp))
            .add(forward.scale(normalizedOffset * 0.04));
        OrientedBox head = new OrientedBox(
            headCenter, axisRight, axisUp, forward, 0.22, 0.22, 0.22
        );

        return new HitboxSet(lowerBody, torso, head, posture);
    }

    private static HitboxSet buildProneHitboxes(
        Vec3 pos,
        Vec3 right,
        Vec3 forward,
        float angleRad,
        float lateralOffset
    ) {
        // Horizontal prone player (~0.60m tall): legs behind, torso center, head forward
        Vec3 legsCenter = pos.add(forward.scale(-0.42));
        AABB lowerBody = new AABB(
            legsCenter.x - 0.28,
            pos.y,
            legsCenter.z - 0.28,
            legsCenter.x + 0.28,
            pos.y + 0.42,
            legsCenter.z + 0.28
        );

        float torsoRoll = angleRad * 0.65F;
        Vec3 torsoAxisRight = rotateRightAroundForward(right, torsoRoll).normalize();
        Vec3 torsoAxisUp = rotateUpAroundForward(right, torsoRoll).normalize();
        double proneTorsoScale = ServerConfig.keepFeetStationary ? 0.55 : 0.22;
        double proneHeadScale = ServerConfig.keepFeetStationary ? 0.95 : 0.35;
        Vec3 torsoCenter = new Vec3(pos.x, pos.y + 0.26, pos.z)
            .add(right.scale(lateralOffset * proneTorsoScale))
            .add(forward.scale(0.05));
        OrientedBox torso = new OrientedBox(
            torsoCenter, torsoAxisRight, torsoAxisUp, forward, 0.28, 0.20, 0.32
        );

        Vec3 headAxisRight = rotateRightAroundForward(right, angleRad).normalize();
        Vec3 headAxisUp = rotateUpAroundForward(right, angleRad).normalize();
        Vec3 headCenter = new Vec3(pos.x, pos.y + 0.32, pos.z)
            .add(forward.scale(0.48))
            .add(right.scale(lateralOffset * proneHeadScale + Mth.sin(angleRad) * 0.12));
        OrientedBox head = new OrientedBox(
            headCenter, headAxisRight, headAxisUp, forward, 0.22, 0.22, 0.22
        );

        return new HitboxSet(lowerBody, torso, head, PeekRestrictions.PeekPosture.PRONE);
    }

    public static boolean hasActiveHitboxes(float angleDeg, float lateralOffset) {
        return Math.abs(angleDeg) > 0.05F || Math.abs(lateralOffset) > 0.005F;
    }

    private static AABB buildLowerBodyAabb(Vec3 pos, double crouchDrop) {
        double halfWidth = 0.3;
        double topY = pos.y + 0.92 - crouchDrop;
        return new AABB(
            pos.x - halfWidth,
            pos.y,
            pos.z - halfWidth,
            pos.x + halfWidth,
            topY,
            pos.z + halfWidth
        );
    }

    private static Vec3 rotateRightAroundForward(Vec3 right, float angleRad) {
        float sin = Mth.sin(angleRad);
        float cos = Mth.cos(angleRad);
        return right.scale(cos).add(WORLD_UP.scale(-sin));
    }

    private static Vec3 rotateUpAroundForward(Vec3 right, float angleRad) {
        float sin = Mth.sin(angleRad);
        float cos = Mth.cos(angleRad);
        return right.scale(sin).add(WORLD_UP.scale(cos));
    }

    public static final class HitboxSet {
        private final AABB lowerBody;
        private final OrientedBox torso;
        private final OrientedBox head;
        private final PeekRestrictions.PeekPosture posture;

        private HitboxSet(
            AABB lowerBody,
            OrientedBox torso,
            OrientedBox head,
            PeekRestrictions.PeekPosture posture
        ) {
            this.lowerBody = lowerBody;
            this.torso = torso;
            this.head = head;
            this.posture = posture;
        }

        public AABB lowerBody() {
            return this.lowerBody;
        }

        public OrientedBox torso() {
            return this.torso;
        }

        public OrientedBox head() {
            return this.head;
        }

        public PeekRestrictions.PeekPosture posture() {
            return this.posture;
        }
    }

    public static final class OrientedBox {
        private final Vec3 center;
        private final Vec3 axisRight;
        private final Vec3 axisUp;
        private final Vec3 axisForward;
        private final double halfRight;
        private final double halfUp;
        private final double halfForward;

        public OrientedBox(
            Vec3 center,
            Vec3 axisRight,
            Vec3 axisUp,
            Vec3 axisForward,
            double halfRight,
            double halfUp,
            double halfForward
        ) {
            this.center = center;
            this.axisRight = axisRight;
            this.axisUp = axisUp;
            this.axisForward = axisForward;
            this.halfRight = halfRight;
            this.halfUp = halfUp;
            this.halfForward = halfForward;
        }

        public Vec3 center() {
            return this.center;
        }

        public Vec3 axisRight() {
            return this.axisRight;
        }

        public Vec3 axisUp() {
            return this.axisUp;
        }

        public Vec3 axisForward() {
            return this.axisForward;
        }

        public double halfRight() {
            return this.halfRight;
        }

        public double halfUp() {
            return this.halfUp;
        }

        public double halfForward() {
            return this.halfForward;
        }

        public double maxY() {
            return this.center.y
                + Math.abs(this.axisRight.y) * this.halfRight
                + Math.abs(this.axisUp.y) * this.halfUp
                + Math.abs(this.axisForward.y) * this.halfForward;
        }
    }
}
