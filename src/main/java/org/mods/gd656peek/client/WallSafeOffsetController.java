package org.mods.gd656peek.client;

import net.minecraft.world.phys.Vec3;
import org.mods.gd656peek.Config;
import org.mods.gd656peek.PeekMath;

/**
 * Tracks the ACTUAL horizontal displacement applied by player.move() to eliminate:
 * 1) Wall push-back bug (peeking into a wall, then releasing and getting shoved away from cover).
 * 2) Yaw-turn return drift (peeking out, turning 90/180 degrees, then returning to the wrong spot).
 */
public final class WallSafeOffsetController {
    private static final double EPSILON = 1.0E-4;
    private static final double MAX_CORNER_SLIDE_STEP = 0.25;

    private double appliedWorldX;
    private double appliedWorldZ;
    private double anchorRightX = 1.0;
    private double anchorRightZ = 0.0;
    private boolean hasAnchor;
    private float lastDesiredOffset;

    @FunctionalInterface
    public interface HorizontalMover {
        /**
         * Attempts to move horizontally by (dx, dz) and returns the ACTUAL horizontal delta achieved.
         */
        Vec3 move(double dx, double dz);
    }

    public void reset() {
        this.appliedWorldX = 0.0;
        this.appliedWorldZ = 0.0;
        this.anchorRightX = 1.0;
        this.anchorRightZ = 0.0;
        this.hasAnchor = false;
        this.lastDesiredOffset = 0.0F;
    }

    public double appliedWorldX() {
        return this.appliedWorldX;
    }

    public double appliedWorldZ() {
        return this.appliedWorldZ;
    }

    public Vec3 appliedVector() {
        return new Vec3(this.appliedWorldX, 0.0, this.appliedWorldZ);
    }

    public float effectiveSignedOffset(float yaw) {
        Vec3 right = PeekMath.getOffsetBasisVector(yaw);
        return (float) (this.appliedWorldX * right.x + this.appliedWorldZ * right.z);
    }

    public void applyTick(
        float desiredOffset,
        float currentYaw,
        Config.WallSafeDisplacementMode mode,
        HorizontalMover mover
    ) {
        Config.WallSafeDisplacementMode effectiveMode = mode == null
            ? Config.WallSafeDisplacementMode.ANCHORED_RETURN
            : mode;

        if (effectiveMode == Config.WallSafeDisplacementMode.LEGACY) {
            float delta = desiredOffset - this.lastDesiredOffset;
            this.lastDesiredOffset = desiredOffset;
            if (Math.abs(delta) > 5.0E-4F) {
                Vec3 right = PeekMath.getOffsetBasisVector(currentYaw);
                Vec3 moved = mover.move(right.x * delta, right.z * delta);
                this.appliedWorldX += moved.x;
                this.appliedWorldZ += moved.z;
            }
            return;
        }

        Vec3 currentRight = PeekMath.getOffsetBasisVector(currentYaw);
        double appliedLenSq = this.appliedWorldX * this.appliedWorldX + this.appliedWorldZ * this.appliedWorldZ;

        if (effectiveMode == Config.WallSafeDisplacementMode.ANCHORED_RETURN) {
            boolean startingFresh = appliedLenSq < EPSILON * EPSILON && Math.abs(desiredOffset) > EPSILON;
            boolean crossedZero = Math.abs(this.lastDesiredOffset) > EPSILON
                && Math.abs(desiredOffset) > EPSILON
                && Math.signum(this.lastDesiredOffset) != Math.signum(desiredOffset);

            if (!this.hasAnchor || startingFresh || (crossedZero && appliedLenSq < 0.0025)) {
                this.anchorRightX = currentRight.x;
                this.anchorRightZ = currentRight.z;
                this.hasAnchor = true;
            }
        } else {
            // CAMERA_RELATIVE: continuously follow current yaw while remaining wall-safe
            this.anchorRightX = currentRight.x;
            this.anchorRightZ = currentRight.z;
            this.hasAnchor = true;
        }

        double targetX = Math.abs(desiredOffset) <= EPSILON ? 0.0 : this.anchorRightX * desiredOffset;
        double targetZ = Math.abs(desiredOffset) <= EPSILON ? 0.0 : this.anchorRightZ * desiredOffset;

        double reqDx = targetX - this.appliedWorldX;
        double reqDz = targetZ - this.appliedWorldZ;
        double reqLen = Math.hypot(reqDx, reqDz);

        if (reqLen > 5.0E-4) {
            if (reqLen > MAX_CORNER_SLIDE_STEP) {
                double scale = MAX_CORNER_SLIDE_STEP / reqLen;
                reqDx *= scale;
                reqDz *= scale;
            }
            Vec3 actual = mover.move(reqDx, reqDz);
            this.appliedWorldX += actual.x;
            this.appliedWorldZ += actual.z;
        }

        if (Math.abs(desiredOffset) <= EPSILON) {
            double remainingSq = this.appliedWorldX * this.appliedWorldX + this.appliedWorldZ * this.appliedWorldZ;
            if (remainingSq < 1.0E-6) {
                this.appliedWorldX = 0.0;
                this.appliedWorldZ = 0.0;
                this.hasAnchor = false;
            }
        }

        this.lastDesiredOffset = desiredOffset;
    }
}
