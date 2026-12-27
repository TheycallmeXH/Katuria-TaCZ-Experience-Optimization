package com.katuria.taczopt.animation.legs;

import org.joml.Matrix3f;

/**
 * Reusable mutable 12-DOF lower-body pose (6 DOF per leg: translation in model pixels and
 * Euler rotation offsets in degrees). Designed for zero per-frame heap allocation.
 */
public final class LegPose {
    public double lx;
    public double ly;
    public double lz;
    public double lRotX;
    public double lRotY;
    public double lRotZ;

    public double rx;
    public double ry;
    public double rz;
    public double rRotX;
    public double rRotY;
    public double rRotZ;

    public LegPose() {
    }

    void placeAtHips(boolean crouching, float x, float y, float z, Matrix3f rotation) {
        if (crouching) {
            // Anchor inside the lower torso in its own frame. Stride belongs mostly
            // in the leg angles; translating the entire thigh 3 px opens a hip gap.
            double left = 1.9 + clamp(lx * 0.18, -0.35, 0.35);
            double right = -1.9 + clamp(rx * 0.18, -0.35, 0.35);
            double leftZ = clamp(lz * 0.24 + rotation.m20() * 0.85, -1.15, 1.15);
            double rightZ = clamp(rz * 0.24 - rotation.m20() * 0.85, -1.15, 1.15);
            // Keep the vanilla crouch height if it lies within the animated pelvis.
            double localY = clamp((LegMovementKinematics.CROUCH_LEG_BASE_Y - y)
                    / Math.max(0.5, rotation.m11()), 10.0, 11.3);
            double leftY = localY + clamp(ly * 0.28, -0.45, 0.25);
            double rightY = localY + clamp(ry * 0.28, -0.45, 0.25);
            lx = x + rotation.m00() * left + rotation.m10() * leftY + rotation.m20() * leftZ;
            ly = y + rotation.m01() * left + rotation.m11() * leftY + rotation.m21() * leftZ;
            lz = z + rotation.m02() * left + rotation.m12() * leftY + rotation.m22() * leftZ;
            rx = x + rotation.m00() * right + rotation.m10() * rightY + rotation.m20() * rightZ;
            ry = y + rotation.m01() * right + rotation.m11() * rightY + rotation.m21() * rightZ;
            rz = z + rotation.m02() * right + rotation.m12() * rightY + rotation.m22() * rightZ;
            return;
        }
        lx += 1.9;
        rx -= 1.9;
        ly += LegMovementKinematics.STANDING_LEG_BASE_Y;
        ry += LegMovementKinematics.STANDING_LEG_BASE_Y;
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }

    public void setZero() {
        this.lx = 0.0;
        this.ly = 0.0;
        this.lz = 0.0;
        this.lRotX = 0.0;
        this.lRotY = 0.0;
        this.lRotZ = 0.0;

        this.rx = 0.0;
        this.ry = 0.0;
        this.rz = 0.0;
        this.rRotX = 0.0;
        this.rRotY = 0.0;
        this.rRotZ = 0.0;
    }

    public void set(
            double lx, double ly, double lz, double lRotX, double lRotY, double lRotZ,
            double rx, double ry, double rz, double rRotX, double rRotY, double rRotZ
    ) {
        this.lx = lx;
        this.ly = ly;
        this.lz = lz;
        this.lRotX = lRotX;
        this.lRotY = lRotY;
        this.lRotZ = lRotZ;

        this.rx = rx;
        this.ry = ry;
        this.rz = rz;
        this.rRotX = rRotX;
        this.rRotY = rRotY;
        this.rRotZ = rRotZ;
    }

    public void copyFrom(LegPose other) {
        this.lx = other.lx;
        this.ly = other.ly;
        this.lz = other.lz;
        this.lRotX = other.lRotX;
        this.lRotY = other.lRotY;
        this.lRotZ = other.lRotZ;

        this.rx = other.rx;
        this.ry = other.ry;
        this.rz = other.rz;
        this.rRotX = other.rRotX;
        this.rRotY = other.rRotY;
        this.rRotZ = other.rRotZ;
    }

    public void setLerp(LegPose a, LegPose b, double t) {
        this.lx = a.lx + (b.lx - a.lx) * t;
        this.ly = a.ly + (b.ly - a.ly) * t;
        this.lz = a.lz + (b.lz - a.lz) * t;
        this.lRotX = a.lRotX + (b.lRotX - a.lRotX) * t;
        this.lRotY = a.lRotY + (b.lRotY - a.lRotY) * t;
        this.lRotZ = a.lRotZ + (b.lRotZ - a.lRotZ) * t;

        this.rx = a.rx + (b.rx - a.rx) * t;
        this.ry = a.ry + (b.ry - a.ry) * t;
        this.rz = a.rz + (b.rz - a.rz) * t;
        this.rRotX = a.rRotX + (b.rRotX - a.rRotX) * t;
        this.rRotY = a.rRotY + (b.rRotY - a.rRotY) * t;
        this.rRotZ = a.rRotZ + (b.rRotZ - a.rRotZ) * t;
    }

    public void dampTowards(LegPose target, double alpha) {
        dampTowards(target, alpha, alpha);
    }

    void dampTowards(LegPose target, double alpha, double strideAlpha) {
        if (alpha <= 0.0) {
            return;
        }
        if (alpha >= 1.0) {
            copyFrom(target);
            return;
        }
        this.lx += (target.lx - this.lx) * alpha;
        this.ly += (target.ly - this.ly) * strideAlpha;
        this.lz += (target.lz - this.lz) * strideAlpha;
        this.lRotX += (target.lRotX - this.lRotX) * strideAlpha;
        this.lRotY += (target.lRotY - this.lRotY) * alpha;
        this.lRotZ += (target.lRotZ - this.lRotZ) * alpha;

        this.rx += (target.rx - this.rx) * alpha;
        this.ry += (target.ry - this.ry) * strideAlpha;
        this.rz += (target.rz - this.rz) * strideAlpha;
        this.rRotX += (target.rRotX - this.rRotX) * strideAlpha;
        this.rRotY += (target.rRotY - this.rRotY) * alpha;
        this.rRotZ += (target.rRotZ - this.rRotZ) * alpha;
    }

    public void scale(double translationScale, double rotationScale) {
        this.lx *= translationScale;
        this.ly *= translationScale;
        this.lz *= translationScale;
        this.lRotX *= rotationScale;
        this.lRotY *= rotationScale;
        this.lRotZ *= rotationScale;

        this.rx *= translationScale;
        this.ry *= translationScale;
        this.rz *= translationScale;
        this.rRotX *= rotationScale;
        this.rRotY *= rotationScale;
        this.rRotZ *= rotationScale;
    }

    public boolean isApproximatelyZero(double eps) {
        return Math.abs(this.lx) <= eps
                && Math.abs(this.ly) <= eps
                && Math.abs(this.lz) <= eps
                && Math.abs(this.lRotX) <= eps
                && Math.abs(this.lRotY) <= eps
                && Math.abs(this.lRotZ) <= eps
                && Math.abs(this.rx) <= eps
                && Math.abs(this.ry) <= eps
                && Math.abs(this.rz) <= eps
                && Math.abs(this.rRotX) <= eps
                && Math.abs(this.rRotY) <= eps
                && Math.abs(this.rRotZ) <= eps;
    }
}
