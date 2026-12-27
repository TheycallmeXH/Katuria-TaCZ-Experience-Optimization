package com.katuria.taczopt.animation.legs;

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
        if (alpha <= 0.0) {
            return;
        }
        if (alpha >= 1.0) {
            copyFrom(target);
            return;
        }
        this.lx += (target.lx - this.lx) * alpha;
        this.ly += (target.ly - this.ly) * alpha;
        this.lz += (target.lz - this.lz) * alpha;
        this.lRotX += (target.lRotX - this.lRotX) * alpha;
        this.lRotY += (target.lRotY - this.lRotY) * alpha;
        this.lRotZ += (target.lRotZ - this.lRotZ) * alpha;

        this.rx += (target.rx - this.rx) * alpha;
        this.ry += (target.ry - this.ry) * alpha;
        this.rz += (target.rz - this.rz) * alpha;
        this.rRotX += (target.rRotX - this.rRotX) * alpha;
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
