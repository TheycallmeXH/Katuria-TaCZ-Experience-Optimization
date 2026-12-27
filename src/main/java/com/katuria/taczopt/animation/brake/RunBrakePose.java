package com.katuria.taczopt.animation.brake;

import com.katuria.taczopt.animation.legs.LegPose;

/**
 * Reusable zero-allocation pose container combining lower-body {@link LegPose} with subtle
 * whole-rig root translation (model pixels) and Euler lean angles (degrees) applied via
 * {@code RenderPlayerEvent.Pre} {@code PoseStack} so body, arms, and 3rd-person firearms tilt
 * together as one rigid rig with zero gun detachment.
 */
public final class RunBrakePose {
    public final LegPose legs = new LegPose();

    public double rootX;
    public double rootY;
    public double rootZ;
    public double rootRotX;
    public double rootRotY;
    public double rootRotZ;

    public void setZero() {
        this.legs.setZero();
        setRootZero();
    }

    public void setRootZero() {
        this.rootX = 0.0;
        this.rootY = 0.0;
        this.rootZ = 0.0;
        this.rootRotX = 0.0;
        this.rootRotY = 0.0;
        this.rootRotZ = 0.0;
    }

    public void setRoot(double rx, double ry, double rz, double rotX, double rotY, double rotZ) {
        this.rootX = rx;
        this.rootY = ry;
        this.rootZ = rz;
        this.rootRotX = rotX;
        this.rootRotY = rotY;
        this.rootRotZ = rotZ;
    }

    public void copyFrom(RunBrakePose other) {
        this.legs.copyFrom(other.legs);
        this.rootX = other.rootX;
        this.rootY = other.rootY;
        this.rootZ = other.rootZ;
        this.rootRotX = other.rootRotX;
        this.rootRotY = other.rootRotY;
        this.rootRotZ = other.rootRotZ;
    }

    public void setLerp(RunBrakePose a, RunBrakePose b, double t) {
        this.legs.setLerp(a.legs, b.legs, t);
        this.rootX = a.rootX + (b.rootX - a.rootX) * t;
        this.rootY = a.rootY + (b.rootY - a.rootY) * t;
        this.rootZ = a.rootZ + (b.rootZ - a.rootZ) * t;
        this.rootRotX = a.rootRotX + (b.rootRotX - a.rootRotX) * t;
        this.rootRotY = a.rootRotY + (b.rootRotY - a.rootRotY) * t;
        this.rootRotZ = a.rootRotZ + (b.rootRotZ - a.rootRotZ) * t;
    }

    public void dampRootTowards(double tx, double ty, double tz, double tRotX, double tRotY, double tRotZ, double alpha) {
        if (alpha <= 0.0) {
            return;
        }
        if (alpha >= 1.0) {
            setRoot(tx, ty, tz, tRotX, tRotY, tRotZ);
            return;
        }
        this.rootX += (tx - this.rootX) * alpha;
        this.rootY += (ty - this.rootY) * alpha;
        this.rootZ += (tz - this.rootZ) * alpha;
        this.rootRotX += (tRotX - this.rootRotX) * alpha;
        this.rootRotY += (tRotY - this.rootRotY) * alpha;
        this.rootRotZ += (tRotZ - this.rootRotZ) * alpha;
    }

    public void scaleIntensity(double legScale, double rootScale) {
        this.legs.scale(legScale, legScale);
        this.rootX *= rootScale;
        this.rootY *= rootScale;
        this.rootZ *= rootScale;
        this.rootRotX *= rootScale;
        this.rootRotY *= rootScale;
        this.rootRotZ *= rootScale;
    }

    public boolean isRootApproximatelyZero(double eps) {
        return Math.abs(this.rootX) <= eps
                && Math.abs(this.rootY) <= eps
                && Math.abs(this.rootZ) <= eps
                && Math.abs(this.rootRotX) <= eps
                && Math.abs(this.rootRotY) <= eps
                && Math.abs(this.rootRotZ) <= eps;
    }
}
