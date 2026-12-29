package com.katuria.taczopt.magcheck;

import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MagCheckFkMathTest {
    @Test
    void rigidHandCouplingMaintainsExactZeroDriftAcrossArbitraryMagTranslationAndRotation() {
        // Simulated AA-12 / Glock-17 sibling-hand setup with non-trivial root, parent, mag, and hand transforms!
        Matrix4f root = MagCheckFkMath.buildPartLocalMatrix(
                0.0F, 12.0F, 4.0F, 0.08F, -0.12F, -0.15F,
                new float[]{0.05F, -0.08F, 0.03F},
                MagCheckTimelineMath.eulerDegToQuat(-8.0F, -10.0F, -12.0F),
                new Matrix4f()
        );

        // Magazine bone under root at live extracted pose
        float[] magBaseT = new float[]{0.02F, -0.24F, 0.04F};
        float[] magBaseQ = MagCheckTimelineMath.eulerDegToQuat(6.0F, -5.0F, 3.0F);
        Matrix4f magLocalBase = MagCheckFkMath.buildPartLocalMatrix(
                0.0F, 7.0F, 2.0F, 0.0F, 0.0F, 0.0F, magBaseT, magBaseQ, new Matrix4f()
        );
        Matrix4f magBaseRoot = new Matrix4f(root).mul(magLocalBase);

        // Sibling hand bone under a separate intermediate parent with non-zero static_idle pose!
        Matrix4f handParentLocal = MagCheckFkMath.buildPartLocalMatrix(
                -2.0F, 6.0F, 1.0F, 0.05F, 0.10F, -0.04F,
                new float[]{0.01F, 0.02F, -0.01F},
                MagCheckTimelineMath.eulerDegToQuat(4.0F, -3.0F, 2.0F),
                new Matrix4f()
        );
        Matrix4f handParentBaseRoot = new Matrix4f(root).mul(handParentLocal);

        float[] handBaseT = new float[]{0.52F, -0.78F, -0.45F};
        float[] handBaseQ = MagCheckTimelineMath.eulerDegToQuat(-78.0F, 14.0F, -18.0F);
        Matrix4f handLocalBase = MagCheckFkMath.buildPartLocalMatrix(
                6.0F, 10.0F, 5.0F, 0.0F, 0.0F, 0.0F, handBaseT, handBaseQ, new Matrix4f()
        );
        Matrix4f handBaseRoot = new Matrix4f(handParentBaseRoot).mul(handLocalBase);

        // Measure initial palm-to-mag relative offset in mag's own local frame!
        float[] initialPalmRoot = MagCheckFkMath.computePalmPosition(handBaseRoot, false);
        Vector3f initialPalmInMag = new Matrix4f(magBaseRoot).invert()
                .transformPosition(new Vector3f(initialPalmRoot[0], initialPalmRoot[1], initialPalmRoot[2]));

        // Apply full 2-beat wrist-turn inspect delta to mag bone!
        float[] magNewT = new float[]{magBaseT[0] + 0.055F, magBaseT[1] + 0.105F, magBaseT[2] + 0.068F};
        float[] magNewQ = MagCheckTimelineMath.multiplyQuat(
                magBaseQ, MagCheckTimelineMath.eulerDegToQuat(28.0F, -30.0F, 22.0F)
        );
        Matrix4f magLocalNew = MagCheckFkMath.buildPartLocalMatrix(
                0.0F, 7.0F, 2.0F, 0.0F, 0.0F, 0.0F, magNewT, magNewQ, new Matrix4f()
        );
        Matrix4f magNewRoot = new Matrix4f(root).mul(magLocalNew);

        // Compute exact rigid-body coupling delta for handBone
        MagCheckFkMath.CoupledHandDelta delta = MagCheckFkMath.computeRigidHandCoupling(
                magBaseRoot, magNewRoot, handParentBaseRoot, handBaseRoot
        );

        // Apply delta back into handBone's TaCZ animation channels (identical to ModelTranslateListener + ModelRotateListener)
        float[] handNewT = new float[]{
                handBaseT[0] + delta.deltaChannelTrans()[0],
                handBaseT[1] + delta.deltaChannelTrans()[1],
                handBaseT[2] + delta.deltaChannelTrans()[2]
        };
        float[] handNewQ = MagCheckTimelineMath.multiplyQuat(handBaseQ, delta.deltaRotQuat());
        Matrix4f handLocalNew = MagCheckFkMath.buildPartLocalMatrix(
                6.0F, 10.0F, 5.0F, 0.0F, 0.0F, 0.0F, handNewT, handNewQ, new Matrix4f()
        );
        Matrix4f handNewRoot = new Matrix4f(handParentBaseRoot).mul(handLocalNew);

        // Verify palm position in mag's NEW local frame is IDENTICAL to initial (< 0.0001 blocks = < 0.002 px!)
        float[] newPalmRoot = MagCheckFkMath.computePalmPosition(handNewRoot, false);
        Vector3f newPalmInMag = new Matrix4f(magNewRoot).invert()
                .transformPosition(new Vector3f(newPalmRoot[0], newPalmRoot[1], newPalmRoot[2]));

        float driftBlocks = initialPalmInMag.distance(newPalmInMag);
        assertTrue(driftBlocks < 1.0E-4F, "Expected 0.00px rigid coupling drift, got " + (driftBlocks * 16.0F) + " px");
    }

    @Test
    void relativePositionMatchesTrueLocalOffsetWhenGunBodyRotatesAndTranslates() {
        Matrix4f gunBody = MagCheckFkMath.buildPartLocalMatrix(
                0.0F, 10.0F, 0.0F, 0.0F, 0.0F, 0.0F,
                new float[]{0.30F, 0.45F, -0.20F},
                MagCheckTimelineMath.eulerDegToQuat(-15.0F, 20.0F, -25.0F),
                new Matrix4f()
        );
        // Magazine seated at fixed offset [0, 0.25, 0.125] in gunBody's frame
        Matrix4f magWorld = new Matrix4f(gunBody).translate(0.0F, 0.25F, 0.125F);
        float[] rel = MagCheckFkMath.computeRelativePosition(gunBody, magWorld);

        assertEquals(0.0F, rel[0], 1e-4F);
        assertEquals(0.25F, rel[1], 1e-4F);
        assertEquals(0.125F, rel[2], 1e-4F);
    }

    @Test
    void v4ShoulderAnchoredSolverKeepsZeroPalmDriftAndNaturalBottomLeftArmOnLcaRig() {
        // Simulates SCAR-H / M9A4 / M4A1 LCA rig: root -> mag_and_lh (tiltBone) -> lefthand -> lefthand_pos
        Matrix4f idleViewRest = MagCheckFkMath.buildPartLocalMatrix(
                0.0F, 14.0F, 16.0F, 0.0F, 0.0F, 0.0F, null, null, new Matrix4f()
        );
        Matrix4f cam1p = MagCheckFkMath.buildFirstPersonCameraBasis(idleViewRest);

        Matrix4f root = MagCheckFkMath.buildPartLocalMatrix(
                0.0F, 12.0F, 0.0F, 0.0F, 0.0F, 0.0F,
                new float[]{0.02F, -0.04F, 0.01F},
                MagCheckTimelineMath.eulerDegToQuat(-6.0F, -5.0F, -12.0F),
                new Matrix4f()
        );

        // LCA tiltBone (mag_and_lh) before & after full 30 deg wrist-turn inspect delta
        float[] tiltBaseT = new float[]{0.02F, -0.22F, 0.05F};
        float[] tiltBaseQ = MagCheckTimelineMath.eulerDegToQuat(5.0F, -4.0F, 2.0F);
        Matrix4f tiltBaseRoot = new Matrix4f(root).mul(
                MagCheckFkMath.buildPartLocalMatrix(0.0F, 7.0F, 2.0F, 0.0F, 0.0F, 0.0F, tiltBaseT, tiltBaseQ, new Matrix4f())
        );

        float[] tiltNewT = new float[]{tiltBaseT[0] + 0.055F, tiltBaseT[1] + 0.105F, tiltBaseT[2] + 0.068F};
        float[] tiltNewQ = MagCheckTimelineMath.multiplyQuat(tiltBaseQ, MagCheckTimelineMath.eulerDegToQuat(30.0F, -30.0F, 22.0F));
        Matrix4f tiltNewRoot = new Matrix4f(root).mul(
                MagCheckFkMath.buildPartLocalMatrix(0.0F, 7.0F, 2.0F, 0.0F, 0.0F, 0.0F, tiltNewT, tiltNewQ, new Matrix4f())
        );

        // Child lefthand (pivot [-6, 19, 0]) -> lefthand_pos (relative pivot [+6, +11, 0] in Y-down)
        float[] lhBaseT = new float[]{0.45F, -0.72F, -0.50F};
        float[] lhBaseQ = MagCheckTimelineMath.eulerDegToQuat(100.0F, -28.0F, -150.0F);
        Matrix4f lhLocalBase = MagCheckFkMath.buildPartLocalMatrix(-6.0F, 19.0F, 0.0F, 0.0F, 0.0F, 0.0F, lhBaseT, lhBaseQ, new Matrix4f());
        Matrix4f lhBaseRoot = new Matrix4f(tiltBaseRoot).mul(lhLocalBase);

        Matrix4f hpLocal = MagCheckFkMath.buildPartLocalMatrix(6.0F, 11.0F, 0.0F, 0.0F, 0.0F, 0.0F, null, null, new Matrix4f());
        Matrix4f hpBaseRoot = new Matrix4f(lhBaseRoot).mul(hpLocal);

        // Initial palm position in tiltBaseRoot frame
        float[] pPalmBase = MagCheckFkMath.computePalmPosition(hpBaseRoot, false);
        Vector3f palmInMagBase = new Matrix4f(tiltBaseRoot).invert()
                .transformPosition(new Vector3f(pPalmBase[0], pPalmBase[1], pPalmBase[2]));

        // Solve V4 shoulder-anchored hand pose on LCA rig (handParentNewRoot == tiltNewRoot!)
        MagCheckFkMath.SolvedHandChannelPose solved = MagCheckFkMath.computeShoulderAnchoredHandTransform(
                tiltBaseRoot, tiltNewRoot, lhBaseRoot, tiltNewRoot, hpBaseRoot, hpBaseRoot,
                cam1p, -6.0F, 19.0F, 0.0F, 0.0F, 0.0F, 0.0F, 1.0F, false, lhBaseQ
        );
        assertTrue(solved != null);

        Matrix4f lhLocalNew = MagCheckFkMath.buildPartLocalMatrix(
                -6.0F, 19.0F, 0.0F, 0.0F, 0.0F, 0.0F, solved.channelTrans(), solved.channelQuat(), new Matrix4f()
        );
        Matrix4f hpNewRoot = new Matrix4f(tiltNewRoot).mul(lhLocalNew).mul(hpLocal);

        // 1. Palm stays strictly locked to magazine (< 0.002px drift!)
        float[] pPalmNew = MagCheckFkMath.computePalmPosition(hpNewRoot, false);
        Vector3f palmInMagNew = new Matrix4f(tiltNewRoot).invert()
                .transformPosition(new Vector3f(pPalmNew[0], pPalmNew[1], pPalmNew[2]));
        assertTrue(palmInMagBase.distance(palmInMagNew) < 1.0E-4F, "Expected 0.00px palm drift on LCA rig");

        // 2. Forearm direction in 1P camera space points cleanly bottom-left (-X, -Y, +Z toward left shoulder!)
        float[] pShNew = MagCheckFkMath.computeShoulderEndPosition(hpNewRoot, false);
        Vector3f palmC = cam1p.transformPosition(new Vector3f(pPalmNew[0], pPalmNew[1], pPalmNew[2]));
        Vector3f shC = cam1p.transformPosition(new Vector3f(pShNew[0], pShNew[1], pShNew[2]));
        Vector3f dirC = shC.sub(palmC).normalize();
        assertTrue(dirC.x < -0.25F, "Left arm shoulder must stay on screen-left (-X), got " + dirC.x);
        assertTrue(dirC.y < -0.24F, "Left arm shoulder must angle downward (-Y), got " + dirC.y);
        assertTrue(dirC.z > 0.22F, "Left arm shoulder must recede toward player (+Z), got " + dirC.z);
    }

    @Test
    void v4ShoulderAnchoredSolverKeepsZeroPalmDriftAndNaturalBottomLeftArmOnSiblingRig() {
        // Simulates AA-12 / Glock-17 sibling-hand rig: root -> mag_bone AND root -> lefthand -> lefthand_pos
        Matrix4f idleViewRest = MagCheckFkMath.buildPartLocalMatrix(
                0.0F, 14.0F, 16.0F, 0.0F, 0.0F, 0.0F, null, null, new Matrix4f()
        );
        Matrix4f cam1p = MagCheckFkMath.buildFirstPersonCameraBasis(idleViewRest);

        Matrix4f root = MagCheckFkMath.buildPartLocalMatrix(
                0.0F, 12.0F, 0.0F, 0.0F, 0.0F, 0.0F,
                new float[]{0.01F, -0.02F, 0.01F},
                MagCheckTimelineMath.eulerDegToQuat(-5.0F, -4.0F, -8.0F),
                new Matrix4f()
        );

        float[] magBaseT = new float[]{0.02F, -0.26F, 0.04F};
        float[] magBaseQ = MagCheckTimelineMath.eulerDegToQuat(4.0F, -6.0F, 2.0F);
        Matrix4f magBaseRoot = new Matrix4f(root).mul(
                MagCheckFkMath.buildPartLocalMatrix(0.0F, 7.0F, 2.0F, 0.0F, 0.0F, 0.0F, magBaseT, magBaseQ, new Matrix4f())
        );

        float[] magNewT = new float[]{magBaseT[0] + 0.042F, magBaseT[1] + 0.090F, magBaseT[2] + 0.048F};
        float[] magNewQ = MagCheckTimelineMath.multiplyQuat(magBaseQ, MagCheckTimelineMath.eulerDegToQuat(22.0F, -24.0F, 16.0F));
        Matrix4f magNewRoot = new Matrix4f(root).mul(
                MagCheckFkMath.buildPartLocalMatrix(0.0F, 7.0F, 2.0F, 0.0F, 0.0F, 0.0F, magNewT, magNewQ, new Matrix4f())
        );

        float[] lhBaseT = new float[]{0.42F, -0.80F, -0.42F};
        float[] lhBaseQ = MagCheckTimelineMath.eulerDegToQuat(96.0F, -26.0F, -148.0F);
        Matrix4f lhBaseRoot = new Matrix4f(root).mul(
                MagCheckFkMath.buildPartLocalMatrix(-6.0F, 19.0F, 0.0F, 0.0F, 0.0F, 0.0F, lhBaseT, lhBaseQ, new Matrix4f())
        );
        Matrix4f hpLocal = MagCheckFkMath.buildPartLocalMatrix(6.0F, 11.0F, 0.0F, 0.0F, 0.0F, 0.0F, null, null, new Matrix4f());
        Matrix4f hpBaseRoot = new Matrix4f(lhBaseRoot).mul(hpLocal);

        float[] pPalmBase = MagCheckFkMath.computePalmPosition(hpBaseRoot, false);
        Vector3f palmInMagBase = new Matrix4f(magBaseRoot).invert()
                .transformPosition(new Vector3f(pPalmBase[0], pPalmBase[1], pPalmBase[2]));

        // Sibling rig: handParentNewRoot == root!
        MagCheckFkMath.SolvedHandChannelPose solved = MagCheckFkMath.computeShoulderAnchoredHandTransform(
                magBaseRoot, magNewRoot, lhBaseRoot, root, hpBaseRoot, hpBaseRoot,
                cam1p, -6.0F, 19.0F, 0.0F, 0.0F, 0.0F, 0.0F, 1.0F, false, lhBaseQ
        );
        assertTrue(solved != null);

        Matrix4f lhLocalNew = MagCheckFkMath.buildPartLocalMatrix(
                -6.0F, 19.0F, 0.0F, 0.0F, 0.0F, 0.0F, solved.channelTrans(), solved.channelQuat(), new Matrix4f()
        );
        Matrix4f hpNewRoot = new Matrix4f(root).mul(lhLocalNew).mul(hpLocal);

        // 1. Exact 0.00px palm-to-mag lock!
        float[] pPalmNew = MagCheckFkMath.computePalmPosition(hpNewRoot, false);
        Vector3f palmInMagNew = new Matrix4f(magNewRoot).invert()
                .transformPosition(new Vector3f(pPalmNew[0], pPalmNew[1], pPalmNew[2]));
        assertTrue(palmInMagBase.distance(palmInMagNew) < 1.0E-4F, "Expected 0.00px palm drift on sibling rig");

        // 2. Forearm points naturally bottom-left (-X, -Y, +Z)!
        float[] pShNew = MagCheckFkMath.computeShoulderEndPosition(hpNewRoot, false);
        Vector3f palmC = cam1p.transformPosition(new Vector3f(pPalmNew[0], pPalmNew[1], pPalmNew[2]));
        Vector3f shC = cam1p.transformPosition(new Vector3f(pShNew[0], pShNew[1], pShNew[2]));
        Vector3f dirC = shC.sub(palmC).normalize();
        assertTrue(dirC.x < -0.25F && dirC.y < -0.24F && dirC.z > 0.22F,
                "Expected natural bottom-left shoulder vector, got " + dirC);
    }
}
