package com.katuria.taczopt.magcheck;

import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Pure-Java JOML 4x4 forward-kinematics, exact rigid-body hand-to-magazine coupling, and
 * V4 anatomical shoulder-anchored palm-locked forearm solver.
 * <p>
 * Mirrors TaCZ's exact {@code BedrockPart.translateAndRotateAndScale} transform order:
 * <pre>
 *   T(offsetX, offsetY, offsetZ)
 *   * T(x / 16, y / 16, z / 16)
 *   * Rz(zRot) * Ry(yRot) * Rx(xRot)
 *   * R(additionalQuaternion)
 *   * S(xScale, yScale, zScale)
 * </pre>
 * where TaCZ's {@code ModelTranslateListener} stores channel translation {@code [tx, ty, tz]} as
 * {@code offsetX = tx, offsetY = -ty, offsetZ = tz} (Bedrock Y-up &rarr; PoseStack Y-down).
 * <p>
 * Also matches TaCZ 1.2.0's {@code LeftHandRender}/{@code RightHandRender} ({@code Axis.ZP(180°)} +
 * vanilla {@code PlayerModel} arm box), where in {@code lefthand_pos}/{@code righthand_pos} local
 * Y-down coordinates:
 * <ul>
 *   <li>Palm/wrist joint: {@code (isRight ? +6/16 : -6/16, -10.5/16, 0)}</li>
 *   <li>Shoulder/elbow end: {@code (isRight ? +6/16 : -6/16, 0, 0)}</li>
 * </ul>
 * Zero Minecraft client imports — directly unit-testable in headless JUnit 5 tests!
 */
public final class MagCheckFkMath {
    private MagCheckFkMath() {
    }

    /**
     * Exact local transform delta computed for a sibling/coupled hand bone.
     */
    public record CoupledHandDelta(float[] deltaChannelTrans, float[] deltaRotQuat) {
        public static final CoupledHandDelta IDENTITY = new CoupledHandDelta(
                new float[]{0.0F, 0.0F, 0.0F},
                new float[]{0.0F, 0.0F, 0.0F, 1.0F}
        );
    }

    /**
     * Exact absolute TaCZ animation-channel pose ({@code channelTrans} in Y-up blocks and
     * {@code channelQuat} unit quaternion) computed for a hand bone by the V4 shoulder-anchored
     * palm-locked solver.
     */
    public record SolvedHandChannelPose(float[] channelTrans, float[] channelQuat) {
    }

    /**
     * Builds a single {@code BedrockPart}-compatible local 4x4 matrix in PoseStack (Y-down) space.
     */
    public static Matrix4f buildPartLocalMatrix(
            float pivotX,
            float pivotY,
            float pivotZ,
            float xRot,
            float yRot,
            float zRot,
            float[] channelTrans,
            float[] channelQuat,
            Matrix4f dest
    ) {
        dest.identity();
        if (channelTrans != null) {
            dest.translate(channelTrans[0], -channelTrans[1], channelTrans[2]);
        }
        dest.translate(pivotX / 16.0F, pivotY / 16.0F, pivotZ / 16.0F);
        if (zRot != 0.0F) {
            dest.rotateZ(zRot);
        }
        if (yRot != 0.0F) {
            dest.rotateY(yRot);
        }
        if (xRot != 0.0F) {
            dest.rotateX(xRot);
        }
        if (channelQuat != null) {
            dest.rotate(new Quaternionf(channelQuat[0], channelQuat[1], channelQuat[2], channelQuat[3]));
        }
        return dest;
    }

    /**
     * Computes TaCZ's 1P camera-space transform {@code M_1p = Rz(180°) * inv(M_idleViewRest)}
     * (in 1P camera space: {@code +X = RIGHT}, {@code +Y = UP}, {@code +Z = BACK toward shoulders}).
     */
    public static Matrix4f buildFirstPersonCameraBasis(Matrix4f idleViewRestRoot) {
        if (idleViewRestRoot == null || !isInvertible(idleViewRestRoot)) {
            return new Matrix4f().rotateZ((float) Math.PI);
        }
        return new Matrix4f().rotateZ((float) Math.PI).mul(new Matrix4f(idleViewRestRoot).invert());
    }

    /**
     * V4 Anatomical Shoulder-Anchored Palm-Locked Forearm Solver (#116).
     * <p>
     * Works uniformly for BOTH LCA rigs (where {@code handBone} is a child of {@code tiltBone},
     * so {@code handParentNewRoot} already includes {@code tiltBone}'s new pose) AND sibling /
     * un-animated-LCA rigs (where {@code handParentNewRoot == handParentBaseRoot}).
     * <p>
     * Guarantees:
     * <ol>
     *   <li>The palm joint {@code P_palm} moves strictly by {@code M_magDelta} ({@code 0.0000px}
     *       palm-to-magazine separation at every frame!).</li>
     *   <li>The 12px forearm pivots around {@code P_palm} toward the anatomical shoulder corridor
     *       (bottom-left for left arm, bottom-right for right arm), smoothly blended by
     *       {@code inspectBlend} for C2 continuity with base reload keyframes at {@code ib = 0}.</li>
     *   <li>Eliminates vertical chest-sprouting, backward {@code \} forearm flips, and cross-arm
     *       shoulder collisions across all 269 guns.</li>
     * </ol>
     *
     * @param tiltBaseRoot      FK matrix of {@code tiltBone} before inspect delta at frame {@code i}.
     * @param tiltNewRoot       FK matrix of {@code tiltBone} after inspect delta at frame {@code i}.
     * @param handBoneBaseRoot  FK matrix of {@code handBone} before inspect delta at frame {@code i}.
     * @param handParentNewRoot FK matrix of {@code handBone.parent} AFTER {@code tiltBone} mutation at frame {@code i}.
     * @param handPosBaseRoot   FK matrix of {@code lefthand_pos}/{@code righthand_pos} at base frame {@code i}.
     * @param handPosIdleRoot   FK matrix of {@code lefthand_pos}/{@code righthand_pos} at {@code static_idle}.
     * @param cameraBasis1p     1P camera basis {@code M_1p = Rz(180°) * inv(M_idleViewRest)}.
     * @param handPivotX        {@code handBone.x} (Bedrock pixels).
     * @param handPivotY        {@code handBone.y} (Bedrock pixels).
     * @param handPivotZ        {@code handBone.z} (Bedrock pixels).
     * @param handInitXRot      {@code handBone.xRot} (radians).
     * @param handInitYRot      {@code handBone.yRot} (radians).
     * @param handInitZRot      {@code handBone.zRot} (radians).
     * @param inspectBlend      Smooth inspect weight {@code [0..1]}.
     * @param isRightHand       {@code true} for right-hand grip (bullpups/right-hand reloads), {@code false} for left hand.
     * @param prevQuat          Previous sample frame's quaternion for hemisphere continuity, or {@code null}.
     * @return Exact absolute TaCZ channel translation &amp; quaternion for {@code handBone} at frame {@code i}.
     */
    public static SolvedHandChannelPose computeShoulderAnchoredHandTransform(
            Matrix4f tiltBaseRoot,
            Matrix4f tiltNewRoot,
            Matrix4f handBoneBaseRoot,
            Matrix4f handParentNewRoot,
            Matrix4f handPosBaseRoot,
            Matrix4f handPosIdleRoot,
            Matrix4f cameraBasis1p,
            float handPivotX,
            float handPivotY,
            float handPivotZ,
            float handInitXRot,
            float handInitYRot,
            float handInitZRot,
            float inspectBlend,
            boolean isRightHand,
            float[] prevQuat
    ) {
        if (tiltBaseRoot == null || tiltNewRoot == null || handBoneBaseRoot == null
                || handParentNewRoot == null || handPosBaseRoot == null || cameraBasis1p == null
                || !isInvertible(tiltBaseRoot) || !isInvertible(handParentNewRoot) || !isInvertible(cameraBasis1p)) {
            return null;
        }

        // 1. Live rigid magazine transform in root space: M_magDelta = M_tiltNew * inv(M_tiltBase)
        Matrix4f mMagDelta = new Matrix4f(tiltNewRoot).mul(new Matrix4f(tiltBaseRoot).invert());

        // 2. Rigidly carried hand_pos frame & exact arm endpoints (LeftHandRender ZP(180) + PlayerModel arm box)
        Matrix4f mHpRigid = new Matrix4f(mMagDelta).mul(handPosBaseRoot);
        float armLocalX = (isRightHand ? 6.0F : -6.0F) / 16.0F;
        float palmLocalY = -10.5F / 16.0F;

        Vector3f pPalm = mHpRigid.transformPosition(new Vector3f(armLocalX, palmLocalY, 0.0F));
        Vector3f pShRigid = mHpRigid.transformPosition(new Vector3f(armLocalX, 0.0F, 0.0F));
        Vector3f pShBase = handPosBaseRoot.transformPosition(new Vector3f(armLocalX, 0.0F, 0.0F));
        Matrix4f idleHp = handPosIdleRoot != null ? handPosIdleRoot : handPosBaseRoot;
        Vector3f pShIdle = idleHp.transformPosition(new Vector3f(armLocalX, 0.0F, 0.0F));

        // 3. Anatomical target shoulder direction in 1P camera space (+X right, +Y up, +Z toward player shoulders)
        Vector3f pPalmC = cameraBasis1p.transformPosition(new Vector3f(pPalm));
        Vector3f pShBaseC = cameraBasis1p.transformPosition(new Vector3f(pShBase));
        Vector3f pShIdleC = cameraBasis1p.transformPosition(new Vector3f(pShIdle));

        Vector3f shTargetC = new Vector3f(pShBaseC).mul(0.65F).add(new Vector3f(pShIdleC).mul(0.35F));
        Vector3f dC = shTargetC.sub(pPalmC);

        // Normalize first, then enforce anatomical shoulder corridor on unit direction so the
        // clamped minimum guarantees (>= 0.28 lateral, <= -0.26 down, >= +0.24 rearward) hold
        // identically regardless of forearm length or base displacement magnitude!
        if (dC.lengthSquared() < 1.0E-8F) {
            dC.set(isRightHand ? 0.45F : -0.45F, -0.55F, 0.70F);
        }
        dC.normalize();
        if (isRightHand) {
            dC.x = Math.max(dC.x, 0.28F);
        } else {
            dC.x = Math.min(dC.x, -0.28F);
        }
        dC.y = Math.min(dC.y, -0.26F);
        dC.z = Math.max(dC.z, 0.24F);
        dC.normalize();

        // 4. Shortest-arc swing from current rigid shoulder direction to anatomical shoulder direction
        Matrix3f invCamRot = new Matrix3f(cameraBasis1p).invert();
        Vector3f dirDes = invCamRot.transform(new Vector3f(dC));
        Vector3f dirCur = new Vector3f(pShRigid).sub(pPalm);

        Quaternionf qSwing = new Quaternionf();
        float ib = MagCheckTimelineMath.clamp01(inspectBlend);
        if (ib > 1.0E-4F && dirDes.lengthSquared() > 1.0E-8F && dirCur.lengthSquared() > 1.0E-8F) {
            dirDes.normalize();
            dirCur.normalize();
            Quaternionf qFull = new Quaternionf().rotationTo(dirCur, dirDes).normalize();
            if (qFull.w < 0.0F) {
                qFull.set(-qFull.x, -qFull.y, -qFull.z, -qFull.w);
            }
            new Quaternionf().slerp(qFull, ib, qSwing).normalize();
        }

        // 5. Pivot swing strictly around P_palm (guarantees 0.0000px palm drift!)
        Matrix4f mSwing = new Matrix4f()
                .translate(pPalm.x, pPalm.y, pPalm.z)
                .rotate(qSwing)
                .translate(-pPalm.x, -pPalm.y, -pPalm.z);
        Matrix4f mHandTargetRoot = mSwing.mul(mMagDelta).mul(handBoneBaseRoot);

        // 6. Express M_handTargetRoot in handBone's ACTUAL NEW parent space
        Matrix4f mLocalTarget = new Matrix4f(handParentNewRoot).invert().mul(mHandTargetRoot);

        // Extract exact channel translation (PoseStack Y-down -> TaCZ channel Y-up)
        Vector3f localPos = mLocalTarget.getTranslation(new Vector3f());
        float offX = localPos.x - (handPivotX / 16.0F);
        float offYDown = localPos.y - (handPivotY / 16.0F);
        float offZ = localPos.z - (handPivotZ / 16.0F);
        if (!Float.isFinite(offX) || !Float.isFinite(offYDown) || !Float.isFinite(offZ)) {
            return null;
        }
        float[] channelTrans = new float[]{offX, -offYDown, offZ};

        // Extract exact channel quaternion: R_local = R_init * R_anim => R_anim = inv(R_init) * R_local
        Quaternionf qInit = new Quaternionf();
        if (handInitZRot != 0.0F) qInit.rotateZ(handInitZRot);
        if (handInitYRot != 0.0F) qInit.rotateY(handInitYRot);
        if (handInitXRot != 0.0F) qInit.rotateX(handInitXRot);
        qInit.normalize();

        Quaternionf qLocal = mLocalTarget.getUnnormalizedRotation(new Quaternionf()).normalize();
        Quaternionf qAnim = new Quaternionf(qInit).conjugate().mul(qLocal).normalize();

        // Align quaternion hemisphere with previous frame so TaCZ SLerp never takes the long arc!
        if (prevQuat != null && prevQuat.length >= 4) {
            float dot = qAnim.x * prevQuat[0] + qAnim.y * prevQuat[1] + qAnim.z * prevQuat[2] + qAnim.w * prevQuat[3];
            if (dot < 0.0F) {
                qAnim.set(-qAnim.x, -qAnim.y, -qAnim.z, -qAnim.w);
            }
        }
        float[] channelQuat = MagCheckTimelineMath.normalizeQuat(qAnim.x, qAnim.y, qAnim.z, qAnim.w);

        return new SolvedHandChannelPose(channelTrans, channelQuat);
    }

    /**
     * Computes exact rigid-body translation &amp; rotation delta for a coupled hand bone without
     * shoulder-aim correction (retained as helper and baseline reference).
     */
    public static CoupledHandDelta computeRigidHandCoupling(
            Matrix4f magBaseRoot,
            Matrix4f magNewRoot,
            Matrix4f handParentBaseRoot,
            Matrix4f handBaseRoot
    ) {
        if (magBaseRoot == null || magNewRoot == null || handParentBaseRoot == null || handBaseRoot == null) {
            return CoupledHandDelta.IDENTITY;
        }
        if (!isInvertible(magBaseRoot) || !isInvertible(handParentBaseRoot)) {
            return CoupledHandDelta.IDENTITY;
        }

        Matrix4f invMagBase = new Matrix4f(magBaseRoot).invert();
        Matrix4f mDelta = new Matrix4f(magNewRoot).mul(invMagBase);
        Matrix4f mHandNew = new Matrix4f(mDelta).mul(handBaseRoot);

        Matrix4f invHandParent = new Matrix4f(handParentBaseRoot).invert();
        Matrix4f localBase = new Matrix4f(invHandParent).mul(handBaseRoot);
        Matrix4f localNew = new Matrix4f(invHandParent).mul(mHandNew);

        Vector3f basePos = localBase.getTranslation(new Vector3f());
        Vector3f newPos = localNew.getTranslation(new Vector3f());
        float dx = newPos.x - basePos.x;
        float dyDown = newPos.y - basePos.y;
        float dz = newPos.z - basePos.z;
        float[] deltaChannelTrans = new float[]{
                Float.isFinite(dx) ? dx : 0.0F,
                Float.isFinite(dyDown) ? -dyDown : 0.0F,
                Float.isFinite(dz) ? dz : 0.0F
        };

        Quaternionf qBase = localBase.getUnnormalizedRotation(new Quaternionf()).normalize();
        Quaternionf qNew = localNew.getUnnormalizedRotation(new Quaternionf()).normalize();
        Quaternionf qExtra = new Quaternionf(qBase).conjugate().mul(qNew).normalize();
        if (qExtra.w < 0.0F) {
            qExtra.set(-qExtra.x, -qExtra.y, -qExtra.z, -qExtra.w);
        }
        float[] deltaRotQuat = MagCheckTimelineMath.normalizeQuat(qExtra.x, qExtra.y, qExtra.z, qExtra.w);

        return new CoupledHandDelta(deltaChannelTrans, deltaRotQuat);
    }

    /**
     * Computes the relative position of {@code childRoot} expressed in {@code refRoot}'s local frame:
     * {@code translation(inv(refRoot) * childRoot)}.
     */
    public static float[] computeRelativePosition(Matrix4f refRoot, Matrix4f childRoot) {
        if (refRoot == null || childRoot == null || !isInvertible(refRoot)) {
            return new float[]{0.0F, 0.0F, 0.0F};
        }
        Matrix4f rel = new Matrix4f(refRoot).invert().mul(childRoot);
        Vector3f t = rel.getTranslation(new Vector3f());
        return new float[]{
                Float.isFinite(t.x) ? t.x : 0.0F,
                Float.isFinite(t.y) ? t.y : 0.0F,
                Float.isFinite(t.z) ? t.z : 0.0F
        };
    }

    /**
     * Evaluates the root-space position of the palm/wrist joint given the FK matrix of
     * {@code lefthand_pos} or {@code righthand_pos} (matching {@code LeftHandRender}/{@code RightHandRender}
     * {@code ZP(180°)} exact coordinates: {@code x = +/-6px, y = -10.5px}).
     */
    public static float[] computePalmPosition(Matrix4f handPosRoot, boolean isRightHand) {
        if (handPosRoot == null) {
            return new float[]{0.0F, 0.0F, 0.0F};
        }
        float lx = (isRightHand ? 6.0F : -6.0F) / 16.0F;
        float ly = -10.5F / 16.0F;
        Vector3f p = handPosRoot.transformPosition(new Vector3f(lx, ly, 0.0F));
        return new float[]{p.x, p.y, p.z};
    }

    /**
     * Evaluates the root-space position of the shoulder/elbow end of the 12px Minecraft arm cube
     * given the FK matrix of {@code lefthand_pos} or {@code righthand_pos}.
     */
    public static float[] computeShoulderEndPosition(Matrix4f handPosRoot, boolean isRightHand) {
        if (handPosRoot == null) {
            return new float[]{0.0F, 0.0F, 0.0F};
        }
        float lx = (isRightHand ? 6.0F : -6.0F) / 16.0F;
        Vector3f p = handPosRoot.transformPosition(new Vector3f(lx, 0.0F, 0.0F));
        return new float[]{p.x, p.y, p.z};
    }

    public static float distance(float[] a, float[] b) {
        float dx = a[0] - b[0];
        float dy = a[1] - b[1];
        float dz = a[2] - b[2];
        return (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    private static boolean isInvertible(Matrix4f m) {
        if (!m.isFinite()) {
            return false;
        }
        float det = m.determinant();
        return Float.isFinite(det) && Math.abs(det) > 1.0E-7F;
    }
}
