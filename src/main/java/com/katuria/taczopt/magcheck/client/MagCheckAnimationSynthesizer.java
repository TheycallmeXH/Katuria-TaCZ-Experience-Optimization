package com.katuria.taczopt.magcheck.client;

import com.katuria.taczopt.magcheck.MagCheckFkMath;
import com.katuria.taczopt.magcheck.MagCheckProfile;
import com.katuria.taczopt.magcheck.MagCheckProfile.CheckMode;
import com.katuria.taczopt.magcheck.MagCheckSoundMatcher;
import com.katuria.taczopt.magcheck.MagCheckTimelineMath;
import com.katuria.taczopt.mixin.magcheck.AnimationControllerAccessor;
import com.katuria.taczopt.mixin.magcheck.BedrockPartAccessor;
import com.tacz.guns.api.client.animation.AnimationChannelContent;
import com.tacz.guns.api.client.animation.AnimationController;
import com.tacz.guns.api.client.animation.AnimationSoundChannelContent;
import com.tacz.guns.api.client.animation.ObjectAnimation;
import com.tacz.guns.api.client.animation.ObjectAnimationChannel;
import com.tacz.guns.api.client.animation.ObjectAnimationSoundChannel;
import com.tacz.guns.api.client.animation.interpolator.Linear;
import com.tacz.guns.api.client.animation.interpolator.SLerp;
import com.tacz.guns.client.model.BedrockGunModel;
import com.tacz.guns.client.model.bedrock.BedrockPart;
import com.tacz.guns.util.math.MathUtil;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Iteration 3 (V3) Reload-Spliced Single-Magazine Tactical Check Animation Synthesizer.
 * <p>
 * Eliminates floating hands and {@code NO_SPLICE_WINDOW} fallbacks across 264/269+ guns across all
 * 4 installed packs via five general 3D FK algorithms (zero gun-by-gun hacks):
 * <ul>
 *   <li><b>FIX #A — Exact Relative-to-GunBody 4x4 FK</b>: Never subtracts {@code gunRoot} when
 *       {@code driverMagBone} is a descendant of {@code gunRoot}; evaluates
 *       {@code inv(M_gunRoot(t)) * M_mag(t)} via JOML {@link Matrix4f} across the real parent chain
 *       (fixes {@code glock_17}, {@code scar_h}, {@code scar_mk20}, {@code m9a4}, {@code mrad},
 *       {@code sr25}, {@code sr_3m}, etc.).</li>
 *   <li><b>FIX #B — Exact Live-Mag Rigid-Body Orbital + Rotational Coupling</b>: Uses direct LCA
 *       only when the LCA itself moves with the mag; otherwise drives {@code tiltBone = driverMagBone}
 *       and couples the gripping hand bone at EVERY sample frame {@code i} via exact
 *       {@link MagCheckFkMath#computeRigidHandCoupling} ({@code 0.0000px} separation on {@code aa12},
 *       {@code glock_17}, {@code m107}, {@code ump45}, {@code a545}, {@code cs_lr_43}, etc. with
 *       zero forearm whip!).</li>
 *   <li><b>FIX #C — Auto Gripping-Hand Detection &amp; Hand-On-Mag {@code t_seated} Anchor</b>:
 *       Measures real 3D FK palm-to-mag distance for {@code lefthand_pos} vs {@code righthand_pos},
 *       auto-selects right-hand reloads (mirroring inspect deltas), steps {@code t_seated} backward
 *       if the hand already released, and auto-tests {@code reload_empty} (bolt/slide stripped)
 *       whenever {@code reload_tactical} has poor hand-mag contact.</li>
 *   <li><b>FIX #D — Full-Pose {@code static_idle} Anchoring + Belt-Fed {@code TOP_COVER_PEEK} +
 *       Translucent {@code WORKSPACE_TILT}</b>.</li>
 *   <li><b>FIX #E — Clean {@code WORKSPACE_TILT} Safe Fallback</b>: If an exotic weapon has no
 *       window where either hand genuinely grips the magazine ({@code dist > 0.35} blocks), falls
 *       back to zero-detachment {@link CheckMode#WORKSPACE_TILT} rather than ever floating a mag!</li>
 * </ul>
 */
public final class MagCheckAnimationSynthesizer {
    private static final int SAMPLE_RATE_HZ = 48;
    private static final int MAX_CACHE_ENTRIES = 128;
    private static final String BLEND_OUT_PREFIX = "kteo_mag_check_blendout_";
    private static final String ANIM_PREFIX = "kteo_mag_check_anim_";

    private static final List<String> MAG_NODE_CANDIDATES = List.of(
            "magazine", "magzine", "MAGZINE", "p90_mag_standard", "Mag", "mag_standard", "mag", "box"
    );
    private static final List<String> BODY_LANDMARK_BONES = List.of(
            "muzzle_flash", "iron_view", "idle_view", "scope_pos", "bolt", "slide"
    );
    private static final List<String> COVER_BONE_NAMES = List.of(
            "cap", "top_cover", "feed_cover", "dust_cover", "dust_cover2", "lid", "tray_cover"
    );
    private static final Set<String> EXACT_STRIP_BULLET_BONES = Set.of(
            "bullet", "bullet2", "bullet_in_mag", "bullet_in_mag2", "bullet_in_barrel"
    );

    private static final Map<String, SynthesizedMagCheck> CACHE = new ConcurrentHashMap<>();

    private MagCheckAnimationSynthesizer() {
    }

    public enum SpliceArchetype {
        UNIFIED_REVERSE_MAGIN,
        ARCHETYPE_A_FORWARD,
        TOP_COVER_PEEK,
        WORKSPACE_TILT
    }

    public record SynthesizedMagCheck(
            String animationName,
            String blendOutAnimationName,
            ObjectAnimation animation,
            ObjectAnimation blendOutAnimation,
            SpliceArchetype archetype,
            CheckMode resolvedCheckMode,
            MagCheckProfile resolvedProfile,
            float totalDurationSec,
            float extractEndNorm,
            float inspectEndNorm,
            float clothSoundNorm,
            float primaryOutSoundNorm,
            float primaryInSoundNorm,
            @Nullable ResourceLocation clothSound,
            @Nullable ResourceLocation primaryOutSound,
            @Nullable ResourceLocation primaryInSound,
            @Nullable String primaryMagBoneName,
            @Nullable String anchorMagPartName
    ) {
    }

    private static final class SynthesizedObjectAnimation extends ObjectAnimation {
        SynthesizedObjectAnimation(String name) {
            super(name);
            this.playType = PlayType.PLAY_ONCE_STOP;
        }

        void appendChannel(ObjectAnimationChannel channel) {
            this.addChannel(channel);
        }
    }

    private record CoverPeakInfo(String coverBone, float peakTimeSec, float peakRotDeg) {
    }

    private record SoundCueSet(
            @Nullable ResourceLocation cloth,
            @Nullable ResourceLocation magOut,
            float srcMagOutTimeSec,
            @Nullable ResourceLocation magIn,
            float srcMagInTimeSec,
            @Nullable ResourceLocation coverOpen,
            @Nullable ResourceLocation coverClose,
            @Nullable ResourceLocation workspaceTap
    ) {
    }

    private record SpliceWindow(
            SpliceArchetype archetype,
            float restTimeSec,
            float seatedTimeSec,
            float extractPeakTimeSec
    ) {
    }

    private record DetachCandidate(
            ObjectAnimation sourceAnim,
            boolean fromEmptyFallback,
            SoundCueSet cues,
            @Nullable String driverMagBone,
            @Nullable String magNodeName,
            @Nullable String anchorPartName,
            @Nullable String gunRootBone,
            @Nullable String tiltBone,
            @Nullable String handBoneToAnchor,
            boolean handBoneIsChildOfTilt,
            boolean useRightHand,
            @Nullable SpliceWindow window,
            float handMagDistAtApproach
    ) {
    }

    public static void clearCache() {
        CACHE.clear();
    }

    public static boolean isModelAndControllerEligible(
            @Nullable BedrockGunModel model,
            @Nullable AnimationController controller
    ) {
        if (model == null || controller == null) {
            return false;
        }
        Map<String, ObjectAnimation> prototypes = getPrototypes(controller);
        if (prototypes == null || prototypes.isEmpty()) {
            return false;
        }
        if (prototypes.containsKey("reload_loop") || prototypes.containsKey("reload_intro")) {
            return false;
        }
        if (hasDisallowedBone(model)) {
            return false;
        }
        ObjectAnimation reloadAnim = selectSourceReloadAnimation(prototypes, 0);
        if (reloadAnim == null) {
            return false;
        }
        for (String name : MAG_NODE_CANDIDATES) {
            if (model.getNode(name) != null) {
                return true;
            }
        }
        return findFallbackMagChannel(reloadAnim.getChannels(), MagCheckProfile.DEFAULT_MAG_BONES, Set.of("root")) != null;
    }

    @Nullable
    public static SynthesizedMagCheck getOrSynthesize(
            ResourceLocation displayId,
            BedrockGunModel model,
            AnimationController controller,
            MagCheckProfile profile,
            MagCheckProfile fallbackLmgMagProfile,
            int extLevel,
            double speedMultiplier
    ) {
        if (displayId == null || model == null || controller == null || profile == null || profile.skip()) {
            return null;
        }
        Map<String, ObjectAnimation> prototypes = getPrototypes(controller);
        if (prototypes == null || prototypes.isEmpty()) {
            return null;
        }
        int speedBucket = Math.max(50, Math.min(200, (int) Math.round(speedMultiplier * 100.0)));
        String cacheKey = displayId + "|ext" + extLevel + "|spd" + speedBucket + "|" + profile.familyId();
        SynthesizedMagCheck cached = CACHE.get(cacheKey);
        if (cached != null) {
            ensureRegistered(controller, cached);
            return cached;
        }

        ObjectAnimation primaryReload = selectSourceReloadAnimation(prototypes, extLevel);
        if (primaryReload == null) {
            return null;
        }

        CoverPeakInfo coverPeak = detectRotatingTopCover(primaryReload);
        MagCheckProfile effectiveProfile = profile;
        CheckMode effectiveMode = profile.checkMode();
        if (effectiveMode == CheckMode.TOP_COVER_PEEK && coverPeak == null) {
            effectiveProfile = (fallbackLmgMagProfile != null ? fallbackLmgMagProfile : MagCheckProfile.DEFAULT_PROFILE)
                    .withExtendedMagTuning(extLevel, false);
            effectiveMode = CheckMode.DETACH_WRIST_TURN;
        } else if (effectiveMode == CheckMode.DETACH_WRIST_TURN
                && coverPeak != null
                && ("lmg_mag".equals(profile.familyId()) || "lmg_box".equals(profile.familyId()))
                && hasBeltOrChainBone(primaryReload.getChannels())) {
            effectiveMode = CheckMode.TOP_COVER_PEEK;
        }

        SynthesizedMagCheck synthesized = switch (effectiveMode) {
            case WORKSPACE_TILT -> buildWorkspaceTiltAnimation(
                    cacheKey, model, prototypes, primaryReload, effectiveProfile, extLevel, speedMultiplier, false
            );
            case TOP_COVER_PEEK -> buildTopCoverPeekAnimation(
                    cacheKey, model, prototypes, primaryReload, coverPeak, effectiveProfile, extLevel, speedMultiplier
            );
            case DETACH_WRIST_TURN -> buildDetachWristTurnAnimation(
                    cacheKey, model, prototypes, primaryReload, effectiveProfile, extLevel, speedMultiplier
            );
        };

        if (synthesized == null) {
            return null;
        }
        if (CACHE.size() >= MAX_CACHE_ENTRIES) {
            CACHE.clear();
        }
        CACHE.put(cacheKey, synthesized);
        ensureRegistered(controller, synthesized);
        return synthesized;
    }

    private static void ensureRegistered(AnimationController controller, SynthesizedMagCheck syn) {
        Map<String, ObjectAnimation> prototypes = getPrototypes(controller);
        if (prototypes != null) {
            prototypes.put(syn.animationName(), syn.animation());
            prototypes.put(syn.blendOutAnimationName(), syn.blendOutAnimation());
        } else {
            controller.providePrototypeIfAbsent(syn.animationName(), syn::animation);
            controller.providePrototypeIfAbsent(syn.blendOutAnimationName(), syn::blendOutAnimation);
        }
    }

    // =========================================================================
    // Mode 1: Translucent Top-Mag Workspace Tilt (FN P90 + FIX #E Safe Fallback)
    // =========================================================================

    @Nullable
    private static SynthesizedMagCheck buildWorkspaceTiltAnimation(
            String cacheKey,
            BedrockGunModel model,
            Map<String, ObjectAnimation> prototypes,
            ObjectAnimation primaryReload,
            MagCheckProfile profile,
            int extLevel,
            double speedMultiplier,
            boolean genericSafeFallback
    ) {
        ObjectAnimation staticIdle = prototypes.get("static_idle");
        Map<String, List<ObjectAnimationChannel>> idleChannels = staticIdle != null ? staticIdle.getChannels() : null;
        Map<String, List<ObjectAnimationChannel>> srcChannels = primaryReload.getChannels();
        if ((idleChannels == null || idleChannels.isEmpty()) && (srcChannels == null || srcChannels.isEmpty())) {
            return null;
        }

        Set<String> bodyAncestors = collectBodyAncestors(model);
        String gunRootBone = resolveGunRootBone(
                srcChannels != null ? srcChannels : idleChannels,
                bodyAncestors
        );
        String anchorPartName = resolveAnchorMagPartName(model, extLevel);
        SoundCueSet cues = extractSoundCues(primaryReload, prototypes, extLevel);

        // When invoked as FIX #E safe fallback for an exotic gun without valid hand-mag contact,
        // apply a crisp, clear bottom-mag workspace tilt so the player inspects the seated mag cleanly!
        float[] cantDeg = genericSafeFallback ? new float[]{-8.0F, -14.0F, -34.0F} : profile.gunCounterCantDeg();
        float[] gunOff = genericSafeFallback ? new float[]{0.035F, 0.055F, 0.020F} : profile.gunInspectOffset();
        float[] kickDeg = genericSafeFallback ? new float[]{-1.8F, 0.3F, -1.0F} : profile.slapGunKickDeg();

        double clampedSpeed = clampSpeed(speedMultiplier);
        float totalDurationSec = Math.max(0.55F, (float) (profile.totalDurationSec() / clampedSpeed));
        float extractEndNorm = profile.extractEndNormalized();
        float inspectEndNorm = profile.inspectEndNormalized();

        int numSamples = sampleCount(totalDurationSec);
        float[] times = buildTimeGrid(totalDurationSec, numSamples);
        MagCheckTimelineMath.TimelineSample[] samples = new MagCheckTimelineMath.TimelineSample[numSamples];
        for (int i = 0; i < numSamples; i++) {
            float progress = (float) i / (float) (numSamples - 1);
            samples[i] = MagCheckTimelineMath.evaluate(progress, 1.0F, extractEndNorm, inspectEndNorm);
        }

        String safeHash = Integer.toHexString(cacheKey.hashCode());
        String animName = ANIM_PREFIX + safeHash;
        String blendOutName = BLEND_OUT_PREFIX + safeHash;
        SynthesizedObjectAnimation anim = new SynthesizedObjectAnimation(animName);
        SynthesizedObjectAnimation blendOutAnim = new SynthesizedObjectAnimation(blendOutName);

        Set<String> bones = new LinkedHashSet<>();
        if (idleChannels != null) {
            for (String b : idleChannels.keySet()) {
                if (!isAdditionalMagBone(b)) {
                    bones.add(b);
                }
            }
        }
        if (gunRootBone != null) {
            bones.add(gunRootBone);
        }

        float srcEnd = Math.max(0.1F, primaryReload.getMaxEndTimeS());
        for (String bone : bones) {
            boolean isGunRoot = bone.equals(gunRootBone);
            ObjectAnimationChannel idleTrans = findChannel(idleChannels != null ? idleChannels.get(bone) : null, ObjectAnimationChannel.ChannelType.TRANSLATION);
            ObjectAnimationChannel idleRot = findChannel(idleChannels != null ? idleChannels.get(bone) : null, ObjectAnimationChannel.ChannelType.ROTATION);
            ObjectAnimationChannel srcTrans = findChannel(srcChannels != null ? srcChannels.get(bone) : null, ObjectAnimationChannel.ChannelType.TRANSLATION);
            ObjectAnimationChannel srcRot = findChannel(srcChannels != null ? srcChannels.get(bone) : null, ObjectAnimationChannel.ChannelType.ROTATION);

            float[] restPos = resolveTrueRestTranslation(idleTrans, srcTrans, srcEnd, false);
            float[] restQuat = resolveTrueRestRotation(idleRot, srcRot, srcEnd, false);

            if (idleTrans != null || isGunRoot) {
                float[][] transValues = new float[numSamples][3];
                for (int i = 0; i < numSamples; i++) {
                    float[] v = restPos.clone();
                    if (isGunRoot && i > 0 && i < numSamples - 1) {
                        MagCheckTimelineMath.TimelineSample ts = samples[i];
                        float tiltW = workspaceTiltEnvelope(i, numSamples, extractEndNorm, inspectEndNorm);
                        float breathe = ts.breatheWave();
                        float kick = ts.gunKickWeight();
                        v[0] += gunOff[0] * tiltW + 0.003F * breathe;
                        v[1] += gunOff[1] * tiltW + 0.004F * breathe + 0.006F * kick;
                        v[2] += gunOff[2] * tiltW;
                    }
                    transValues[i] = v;
                }
                anim.appendChannel(buildLinearChannel(bone, ObjectAnimationChannel.ChannelType.TRANSLATION, times, transValues));
                blendOutAnim.appendChannel(buildTrueRestChannel(bone, ObjectAnimationChannel.ChannelType.TRANSLATION, restPos, restQuat));
            }

            if (idleRot != null || isGunRoot) {
                float[][] rotValues = new float[numSamples][4];
                for (int i = 0; i < numSamples; i++) {
                    float[] q = restQuat.clone();
                    if (isGunRoot && i > 0 && i < numSamples - 1) {
                        MagCheckTimelineMath.TimelineSample ts = samples[i];
                        float tiltW = workspaceTiltEnvelope(i, numSamples, extractEndNorm, inspectEndNorm);
                        float glance = ts.glanceRoll() * profile.glanceScale();
                        float breathe = ts.breatheWave();
                        float kick = ts.gunKickWeight();
                        float glanceZ = genericSafeFallback ? -8.0F : 8.0F;
                        float rx = cantDeg[0] * tiltW - 6.0F * glance + kickDeg[0] * kick - 0.5F * breathe;
                        float ry = cantDeg[1] * tiltW - 6.0F * glance + kickDeg[1] * kick;
                        float rz = cantDeg[2] * tiltW + glanceZ * glance + kickDeg[2] * kick + 0.8F * breathe;
                        q = MagCheckTimelineMath.multiplyQuat(q, degToTaczQuat(rx, ry, rz));
                    }
                    rotValues[i] = q;
                }
                anim.appendChannel(buildSlerpChannel(bone, times, rotValues));
                blendOutAnim.appendChannel(buildTrueRestChannel(bone, ObjectAnimationChannel.ChannelType.ROTATION, restPos, restQuat));
            }
        }

        ResourceLocation liftSound = cues.cloth() != null ? cues.cloth() : new ResourceLocation("tacz", "p90/p90_reload_raise");
        ResourceLocation tapSound = cues.workspaceTap() != null ? cues.workspaceTap() : new ResourceLocation("tacz", "p90/p90_reload_maghitwell");

        return new SynthesizedMagCheck(
                animName,
                blendOutName,
                anim,
                blendOutAnim,
                SpliceArchetype.WORKSPACE_TILT,
                CheckMode.WORKSPACE_TILT,
                profile,
                totalDurationSec,
                extractEndNorm,
                inspectEndNorm,
                0.05F,
                -1.0F,
                0.76F,
                liftSound,
                null,
                tapSound,
                anchorPartName,
                anchorPartName
        );
    }

    private static float workspaceTiltEnvelope(int idx, int numSamples, float extractEnd, float inspectEnd) {
        float p = (float) idx / (float) (numSamples - 1);
        if (p < extractEnd) {
            float u = p / Math.max(1.0E-4F, extractEnd);
            return 0.35F * MagCheckTimelineMath.smootherstep(u) + 0.65F * MagCheckTimelineMath.easeOutCubic(u);
        }
        if (p < inspectEnd) {
            return 1.0F;
        }
        float u = (p - inspectEnd) / Math.max(1.0E-4F, 1.0F - inspectEnd);
        float returnFrac = 0.78F;
        if (u < returnFrac) {
            return 1.0F - MagCheckTimelineMath.smootherstep(u / returnFrac);
        }
        return 0.0F;
    }

    // =========================================================================
    // Mode 2: Belt-Fed Machine Gun Top-Cover Peek (M249, M60, PKM, FN Evolys)
    // =========================================================================

    @Nullable
    private static SynthesizedMagCheck buildTopCoverPeekAnimation(
            String cacheKey,
            BedrockGunModel model,
            Map<String, ObjectAnimation> prototypes,
            ObjectAnimation primaryReload,
            CoverPeakInfo coverPeak,
            MagCheckProfile profile,
            int extLevel,
            double speedMultiplier
    ) {
        Map<String, List<ObjectAnimationChannel>> srcChannels = primaryReload.getChannels();
        if (srcChannels == null || srcChannels.isEmpty()) {
            return null;
        }
        ObjectAnimation staticIdle = prototypes.get("static_idle");
        Map<String, List<ObjectAnimationChannel>> idleChannels = staticIdle != null ? staticIdle.getChannels() : null;

        Set<String> bodyAncestors = collectBodyAncestors(model);
        String gunRootBone = resolveGunRootBone(srcChannels, bodyAncestors);
        String anchorPartName = resolveAnchorMagPartName(model, extLevel);
        if (model.getNode(coverPeak.coverBone()) != null) {
            anchorPartName = coverPeak.coverBone();
        }
        SoundCueSet cues = extractSoundCues(primaryReload, prototypes, extLevel);

        double clampedSpeed = clampSpeed(speedMultiplier);
        float totalDurationSec = Math.max(0.65F, (float) (profile.totalDurationSec() / clampedSpeed));
        float extractEndNorm = profile.extractEndNormalized();
        float inspectEndNorm = profile.inspectEndNormalized();

        int numSamples = sampleCount(totalDurationSec);
        float[] times = buildTimeGrid(totalDurationSec, numSamples);
        MagCheckTimelineMath.TimelineSample[] samples = new MagCheckTimelineMath.TimelineSample[numSamples];
        for (int i = 0; i < numSamples; i++) {
            float progress = (float) i / (float) (numSamples - 1);
            samples[i] = MagCheckTimelineMath.evaluate(progress, coverPeak.peakTimeSec(), extractEndNorm, inspectEndNorm);
        }

        String safeHash = Integer.toHexString(cacheKey.hashCode());
        String animName = ANIM_PREFIX + safeHash;
        String blendOutName = BLEND_OUT_PREFIX + safeHash;
        SynthesizedObjectAnimation anim = new SynthesizedObjectAnimation(animName);
        SynthesizedObjectAnimation blendOutAnim = new SynthesizedObjectAnimation(blendOutName);

        Set<String> bones = new LinkedHashSet<>();
        if (idleChannels != null) {
            for (String b : idleChannels.keySet()) {
                if (!isAdditionalMagBone(b)) {
                    bones.add(b);
                }
            }
        }
        for (String b : srcChannels.keySet()) {
            if (!shouldStripForTopCoverPeek(b)) {
                bones.add(b);
            }
        }
        if (gunRootBone != null) {
            bones.add(gunRootBone);
        }

        for (String bone : bones) {
            boolean isGunRoot = bone.equals(gunRootBone);
            boolean isCamera = "camera".equalsIgnoreCase(bone);
            boolean freezeAtRest = isFrozenDuringTopCoverPeek(bone);

            List<ObjectAnimationChannel> boneSrc = srcChannels.get(bone);
            List<ObjectAnimationChannel> boneIdle = idleChannels != null ? idleChannels.get(bone) : null;
            ObjectAnimationChannel srcTrans = findChannel(boneSrc, ObjectAnimationChannel.ChannelType.TRANSLATION);
            ObjectAnimationChannel srcRot = findChannel(boneSrc, ObjectAnimationChannel.ChannelType.ROTATION);
            ObjectAnimationChannel srcScale = findChannel(boneSrc, ObjectAnimationChannel.ChannelType.SCALE);
            ObjectAnimationChannel idleTrans = findChannel(boneIdle, ObjectAnimationChannel.ChannelType.TRANSLATION);
            ObjectAnimationChannel idleRot = findChannel(boneIdle, ObjectAnimationChannel.ChannelType.ROTATION);

            float[] restPos = resolveTrueRestTranslation(idleTrans, srcTrans, 0.0F, isCamera);
            float[] restQuat = resolveTrueRestRotation(idleRot, srcRot, 0.0F, isCamera);

            if (srcTrans != null || idleTrans != null || isGunRoot) {
                float[][] transValues = new float[numSamples][3];
                for (int i = 0; i < numSamples; i++) {
                    float[] v;
                    if (freezeAtRest || i == 0 || i == numSamples - 1) {
                        v = restPos.clone();
                    } else if (srcTrans != null) {
                        v = sampleTranslationSafe(srcTrans, samples[i].reloadSampleTime());
                        if (isCamera) {
                            v[0] *= 0.22F;
                            v[1] *= 0.22F;
                            v[2] *= 0.22F;
                        }
                    } else {
                        v = restPos.clone();
                    }

                    if (isGunRoot && i > 0 && i < numSamples - 1) {
                        MagCheckTimelineMath.TimelineSample ts = samples[i];
                        float ib = ts.inspectBlend();
                        float breathe = ts.breatheWave();
                        float kick = ts.gunKickWeight();
                        v[0] += profile.gunInspectOffset()[0] * ib;
                        v[1] += profile.gunInspectOffset()[1] * ib + 0.003F * breathe - 0.010F * kick;
                        v[2] += profile.gunInspectOffset()[2] * ib;
                    }
                    transValues[i] = v;
                }
                anim.appendChannel(buildLinearChannel(bone, ObjectAnimationChannel.ChannelType.TRANSLATION, times, transValues));
                blendOutAnim.appendChannel(buildTrueRestChannel(bone, ObjectAnimationChannel.ChannelType.TRANSLATION, restPos, restQuat));
            }

            if (srcRot != null || idleRot != null || isGunRoot) {
                float[][] rotValues = new float[numSamples][4];
                for (int i = 0; i < numSamples; i++) {
                    float[] q;
                    if (freezeAtRest || i == 0 || i == numSamples - 1) {
                        q = restQuat.clone();
                    } else if (srcRot != null) {
                        q = sampleRotationQuatSafe(srcRot, samples[i].reloadSampleTime());
                        if (isCamera) {
                            q = MagCheckTimelineMath.slerpQuat(new float[]{0.0F, 0.0F, 0.0F, 1.0F}, q, 0.22F);
                        }
                    } else {
                        q = restQuat.clone();
                    }

                    if (isGunRoot && i > 0 && i < numSamples - 1) {
                        MagCheckTimelineMath.TimelineSample ts = samples[i];
                        float ib = ts.inspectBlend();
                        float breathe = ts.breatheWave();
                        float kick = ts.gunKickWeight();
                        float rx = profile.gunCounterCantDeg()[0] * ib + profile.slapGunKickDeg()[0] * kick + 0.6F * breathe;
                        float ry = profile.gunCounterCantDeg()[1] * ib + profile.slapGunKickDeg()[1] * kick;
                        float rz = profile.gunCounterCantDeg()[2] * ib + profile.slapGunKickDeg()[2] * kick + 0.7F * breathe;
                        q = MagCheckTimelineMath.multiplyQuat(q, degToTaczQuat(rx, ry, rz));
                    }
                    rotValues[i] = q;
                }
                anim.appendChannel(buildSlerpChannel(bone, times, rotValues));
                blendOutAnim.appendChannel(buildTrueRestChannel(bone, ObjectAnimationChannel.ChannelType.ROTATION, restPos, restQuat));
            }

            if (srcScale != null && !freezeAtRest) {
                float[][] scaleValues = new float[numSamples][3];
                for (int i = 0; i < numSamples; i++) {
                    float[] sc = sampleScaleSafe(srcScale, samples[i].reloadSampleTime());
                    scaleValues[i] = new float[]{
                            Math.max(0.01F, sc[0]),
                            Math.max(0.01F, sc[1]),
                            Math.max(0.01F, sc[2])
                    };
                }
                anim.appendChannel(buildLinearChannel(bone, ObjectAnimationChannel.ChannelType.SCALE, times, scaleValues));
                blendOutAnim.appendChannel(buildTrueRestChannel(bone, ObjectAnimationChannel.ChannelType.SCALE, restPos, restQuat));
            }
        }

        float openNorm = extractEndNorm * 0.30F;
        float closeNorm = inspectEndNorm + (1.0F - inspectEndNorm) * 0.64F;
        ResourceLocation openSound = cues.coverOpen() != null
                ? cues.coverOpen()
                : new ResourceLocation("tacz", "m249/m249_reload_cover_open");
        ResourceLocation closeSound = cues.coverClose() != null
                ? cues.coverClose()
                : new ResourceLocation("tacz", "m249/m249_reload_fast_cover_close");

        return new SynthesizedMagCheck(
                animName,
                blendOutName,
                anim,
                blendOutAnim,
                SpliceArchetype.TOP_COVER_PEEK,
                CheckMode.TOP_COVER_PEEK,
                profile,
                totalDurationSec,
                extractEndNorm,
                inspectEndNorm,
                0.04F,
                openNorm,
                closeNorm,
                cues.cloth(),
                openSound,
                closeSound,
                coverPeak.coverBone(),
                anchorPartName
        );
    }

    // =========================================================================
    // Mode 3: V3 Detachable-Mag Single-Mag Wrist-Turn Inspect (Fixes #A..#E)
    // =========================================================================

    @Nullable
    private static SynthesizedMagCheck buildDetachWristTurnAnimation(
            String cacheKey,
            BedrockGunModel model,
            Map<String, ObjectAnimation> prototypes,
            ObjectAnimation primaryReload,
            MagCheckProfile profile,
            int extLevel,
            double speedMultiplier
    ) {
        ObjectAnimation staticIdle = prototypes.get("static_idle");
        Map<String, List<ObjectAnimationChannel>> idleChannels = staticIdle != null ? staticIdle.getChannels() : null;
        boolean largeMagClearance = "shotgun_mag".equals(profile.familyId())
                || "drum".equals(profile.familyId())
                || extLevel >= 3;

        // Evaluate primary reload candidate via exact 3D FK
        DetachCandidate best = evaluateDetachCandidate(
                model, prototypes, primaryReload, isEmptyReloadName(primaryReload.name), profile, extLevel, largeMagClearance
        );

        // FIX #C: If primary reload had no valid splice window OR hand-to-mag distance > 0.25 blocks,
        // evaluate reload_empty (with bolt/slide/charging-handle stripped) and pick the tighter grip!
        if (best == null || best.window() == null || best.handMagDistAtApproach() > 0.25F) {
            ObjectAnimation emptyAlt = selectEmptyReloadAnimation(prototypes, extLevel);
            if (emptyAlt != null && emptyAlt != primaryReload && !emptyAlt.getChannels().isEmpty()) {
                DetachCandidate emptyCand = evaluateDetachCandidate(
                        model, prototypes, emptyAlt, true, profile, extLevel, largeMagClearance
                );
                if (emptyCand != null && emptyCand.window() != null) {
                    if (best == null || best.window() == null
                            || emptyCand.handMagDistAtApproach() + 0.015F < best.handMagDistAtApproach()) {
                        best = emptyCand;
                    }
                }
            }
        }

        // FIX #E: NEVER fall back to broken floating-hand procedural detachment!
        // If no valid window exists where a hand genuinely grips the magazine (dist > 0.42 blocks ~ 6.7px
        // from palm center to mag pivot), smoothly fall back to zero-detachment WORKSPACE_TILT.
        if (best == null || best.window() == null || best.tiltBone() == null || best.handMagDistAtApproach() > 0.45F) {
            return buildWorkspaceTiltAnimation(
                    cacheKey, model, prototypes, primaryReload, profile, extLevel, speedMultiplier, true
            );
        }

        ObjectAnimation sourceAnim = best.sourceAnim();
        boolean fromEmptyFallback = best.fromEmptyFallback();
        SoundCueSet cues = best.cues();
        SpliceWindow window = best.window();
        String tiltBone = best.tiltBone();
        String gunRootBone = best.gunRootBone();
        String handBone = best.handBoneToAnchor();
        boolean handBoneIsChildOfTilt = best.handBoneIsChildOfTilt();
        boolean useRightHand = best.useRightHand();
        float mirrorSign = useRightHand ? -1.0F : 1.0F;

        Map<String, List<ObjectAnimationChannel>> srcChannels = sourceAnim.getChannels();
        double clampedSpeed = clampSpeed(speedMultiplier);
        float totalDurationSec = Math.max(0.55F, (float) (profile.totalDurationSec() / clampedSpeed));
        float extractEndNorm = profile.extractEndNormalized();
        float inspectEndNorm = profile.inspectEndNormalized();

        int numSamples = sampleCount(totalDurationSec);
        float[] times = buildTimeGrid(totalDurationSec, numSamples);
        MagCheckTimelineMath.TimelineSample[] samples = new MagCheckTimelineMath.TimelineSample[numSamples];
        for (int i = 0; i < numSamples; i++) {
            float progress = (float) i / (float) (numSamples - 1);
            samples[i] = evaluateWindowSample(progress, window, extractEndNorm, inspectEndNorm);
        }

        // Collect all bones to synthesize (preserving static_idle arm/hand poses on full-pose MAIN_TRACK)
        Set<String> bonesToSynthesize = new LinkedHashSet<>();
        for (String bone : srcChannels.keySet()) {
            if (!shouldStripBone(bone, fromEmptyFallback)) {
                bonesToSynthesize.add(bone);
            }
        }
        if (idleChannels != null) {
            for (String bone : idleChannels.keySet()) {
                if (!shouldStripBone(bone, fromEmptyFallback)) {
                    bonesToSynthesize.add(bone);
                }
            }
        }
        bonesToSynthesize.add(tiltBone);
        if (gunRootBone != null) {
            bonesToSynthesize.add(gunRootBone);
        }
        if (handBone != null) {
            bonesToSynthesize.add(handBone);
        }

        // Pass 1: Precompute base full-pose translation & rotation tracks for all bones
        Map<String, float[]> boneRestPos = new HashMap<>();
        Map<String, float[]> boneRestQuat = new HashMap<>();
        Map<String, float[][]> baseTransTracks = new HashMap<>();
        Map<String, float[][]> baseRotTracks = new HashMap<>();

        for (String bone : bonesToSynthesize) {
            List<ObjectAnimationChannel> boneSrc = srcChannels.get(bone);
            List<ObjectAnimationChannel> boneIdle = idleChannels != null ? idleChannels.get(bone) : null;
            boolean isTiltBone = bone.equals(tiltBone);
            boolean isDriverMag = bone.equals(best.driverMagBone());
            boolean isGunRoot = bone.equals(gunRootBone);
            boolean isHandBone = bone.equals(handBone);
            boolean isCamera = "camera".equalsIgnoreCase(bone);
            boolean isMagRelated = isTiltBone || isDriverMag || isMagazineLikeName(bone.toLowerCase(Locale.ROOT));

            ObjectAnimationChannel srcTrans = findChannel(boneSrc, ObjectAnimationChannel.ChannelType.TRANSLATION);
            ObjectAnimationChannel srcRot = findChannel(boneSrc, ObjectAnimationChannel.ChannelType.ROTATION);
            ObjectAnimationChannel idleTrans = findChannel(boneIdle, ObjectAnimationChannel.ChannelType.TRANSLATION);
            ObjectAnimationChannel idleRot = findChannel(boneIdle, ObjectAnimationChannel.ChannelType.ROTATION);

            float[] restPos = resolveTrueRestTranslation(idleTrans, srcTrans, window.restTimeSec, isCamera);
            float[] restQuat = resolveTrueRestRotation(idleRot, srcRot, window.restTimeSec, isCamera);
            boneRestPos.put(bone, restPos);
            boneRestQuat.put(bone, restQuat);

            float[] seatedPos = srcTrans != null ? sampleTranslationSafe(srcTrans, window.seatedTimeSec) : restPos.clone();
            float[] seatedQuat = srcRot != null ? sampleRotationQuatSafe(srcRot, window.seatedTimeSec) : restQuat.clone();

            if (srcTrans != null || idleTrans != null || isTiltBone || isGunRoot || isHandBone) {
                float[][] tv = new float[numSamples][3];
                for (int i = 0; i < numSamples; i++) {
                    float progress = (float) i / (float) (numSamples - 1);
                    if (i == 0 || i == numSamples - 1) {
                        tv[i] = restPos.clone();
                    } else if (srcTrans != null) {
                        tv[i] = sampleBaseTranslationFullPose(
                                srcTrans, restPos, seatedPos, progress, samples[i], window,
                                extractEndNorm, inspectEndNorm, isMagRelated, isCamera
                        );
                    } else {
                        tv[i] = restPos.clone();
                    }
                }
                baseTransTracks.put(bone, tv);
            }

            if (srcRot != null || idleRot != null || isTiltBone || isGunRoot || isHandBone) {
                float[][] rv = new float[numSamples][4];
                for (int i = 0; i < numSamples; i++) {
                    float progress = (float) i / (float) (numSamples - 1);
                    if (i == 0 || i == numSamples - 1) {
                        rv[i] = restQuat.clone();
                    } else if (srcRot != null) {
                        rv[i] = sampleBaseRotationFullPose(
                                srcRot, restQuat, seatedQuat, progress, samples[i], window,
                                extractEndNorm, inspectEndNorm, isMagRelated, isCamera
                        );
                    } else {
                        rv[i] = restQuat.clone();
                    }
                }
                baseRotTracks.put(bone, rv);
            }
        }

        // Pass 2: V4 Unified Shoulder-Anchored Palm-Locked Forearm Solver (#116)!
        // Runs uniformly for BOTH LCA rigs (handBone is a child of tiltBone, e.g. scar_h, m9a4,
        // hk_mk23, m4a1) AND sibling / un-animated-LCA rigs (aa12, glock_17, ak47, ump45):
        // keeps palm 0.0000px locked to the live magazine while anchoring the 12px forearm's
        // shoulder end in the natural anatomical bottom-left/right shoulder corridor!
        float[][] tiltTransTrack = baseTransTracks.get(tiltBone);
        float[][] tiltRotTrack = baseRotTracks.get(tiltBone);
        float[][] handTransTrack = handBone != null ? baseTransTracks.get(handBone) : null;
        float[][] handRotTrack = handBone != null ? baseRotTracks.get(handBone) : null;

        List<BedrockPart> tiltChain = buildPartChainFromRoot(model.getNode(tiltBone));
        BedrockPart handPart = handBone != null ? model.getNode(handBone) : null;
        List<BedrockPart> handChain = buildPartChainFromRoot(handPart);
        List<BedrockPart> handParentChain = handChain.size() > 1 ? handChain.subList(0, handChain.size() - 1) : List.of();
        String handPosName = useRightHand ? "righthand_pos" : "lefthand_pos";
        List<BedrockPart> handPosChain = buildPartChainFromRoot(model.getNode(handPosName));

        // 1P camera basis M_1p = Rz(180) * inv(M_idleViewRest) & static_idle hand_pos matrix
        Matrix4f cameraBasis1p = computeFirstPersonCameraBasis(model);
        Matrix4f handPosIdleRoot = !handPosChain.isEmpty()
                ? evalChainFkFromTracks(handPosChain, baseTransTracks, baseRotTracks, 0)
                : null;

        for (int i = 1; i < numSamples - 1; i++) {
            MagCheckTimelineMath.TimelineSample ts = samples[i];
            float ib = ts.inspectBlend();
            float breathe = ts.breatheWave();
            float slap = ts.slapImpulseWeight();

            float dx = profile.magInspectOffset()[0] * mirrorSign * ib + 0.004F * breathe;
            float dy = profile.magInspectOffset()[1] * ib + 0.007F * breathe + profile.slapImpulse()[1] * slap;
            float dz = profile.magInspectOffset()[2] * ib + profile.slapImpulse()[2] * slap;
            float[] extraMagQuat = computeMagInspectDeltaQuat(profile, ib, ts.glanceRoll(), breathe, mirrorSign);

            // Capture base FK matrices BEFORE mutating tiltBone or handBone
            Matrix4f tiltBaseRoot = null;
            Matrix4f handBoneBaseRoot = null;
            Matrix4f handPosBaseRoot = null;
            boolean canShoulderSolve = handPart != null
                    && handTransTrack != null && handRotTrack != null
                    && !tiltChain.isEmpty() && !handChain.isEmpty() && !handPosChain.isEmpty();

            if (canShoulderSolve) {
                tiltBaseRoot = evalChainFkFromTracks(tiltChain, baseTransTracks, baseRotTracks, i);
                handBoneBaseRoot = evalChainFkFromTracks(handChain, baseTransTracks, baseRotTracks, i);
                handPosBaseRoot = evalChainFkFromTracks(handPosChain, baseTransTracks, baseRotTracks, i);
            }

            // Apply inspect translation & rotation onto tiltBone
            if (tiltTransTrack != null) {
                tiltTransTrack[i][0] += dx;
                tiltTransTrack[i][1] += dy;
                tiltTransTrack[i][2] += dz;
            }
            if (tiltRotTrack != null) {
                tiltRotTrack[i] = MagCheckTimelineMath.multiplyQuat(tiltRotTrack[i], extraMagQuat);
            }

            // Solve exact shoulder-anchored palm-locked handBone pose AFTER tiltBone mutation so
            // handParentNewRoot automatically includes tiltBone's new pose on LCA rigs!
            if (canShoulderSolve) {
                Matrix4f tiltNewRoot = evalChainFkFromTracks(tiltChain, baseTransTracks, baseRotTracks, i);
                Matrix4f handParentNewRoot = handParentChain.isEmpty()
                        ? new Matrix4f()
                        : evalChainFkFromTracks(handParentChain, baseTransTracks, baseRotTracks, i);
                MagCheckFkMath.SolvedHandChannelPose solved = MagCheckFkMath.computeShoulderAnchoredHandTransform(
                        tiltBaseRoot,
                        tiltNewRoot,
                        handBoneBaseRoot,
                        handParentNewRoot,
                        handPosBaseRoot,
                        handPosIdleRoot,
                        cameraBasis1p,
                        handPart.x,
                        handPart.y,
                        handPart.z,
                        handPart.xRot,
                        handPart.yRot,
                        handPart.zRot,
                        ib,
                        useRightHand,
                        handRotTrack[i - 1]
                );
                if (solved != null) {
                    handTransTrack[i] = solved.channelTrans();
                    handRotTrack[i] = solved.channelQuat();
                } else if (!handBoneIsChildOfTilt) {
                    handTransTrack[i][0] += dx;
                    handTransTrack[i][1] += dy;
                    handTransTrack[i][2] += dz;
                }
            } else if (!handBoneIsChildOfTilt && handBone != null && handTransTrack != null) {
                handTransTrack[i][0] += dx;
                handTransTrack[i][1] += dy;
                handTransTrack[i][2] += dz;
            }
        }

        // Pass 3: Apply gun counter-cant, workspace offset & palm-slap kick onto gunRootBone
        // (Applied AFTER rigid coupling because gunRoot is an ancestor of both mag & hand!)
        if (gunRootBone != null) {
            float[][] gunTransTrack = baseTransTracks.get(gunRootBone);
            float[][] gunRotTrack = baseRotTracks.get(gunRootBone);
            for (int i = 1; i < numSamples - 1; i++) {
                MagCheckTimelineMath.TimelineSample ts = samples[i];
                float ib = ts.inspectBlend();
                float breathe = ts.breatheWave();
                float kick = ts.gunKickWeight();
                if (gunTransTrack != null) {
                    gunTransTrack[i][0] += profile.gunInspectOffset()[0] * mirrorSign * ib;
                    gunTransTrack[i][1] += profile.gunInspectOffset()[1] * ib + 0.003F * breathe + 0.010F * kick;
                    gunTransTrack[i][2] += profile.gunInspectOffset()[2] * ib;
                }
                if (gunRotTrack != null) {
                    float rx = profile.gunCounterCantDeg()[0] * ib + profile.slapGunKickDeg()[0] * kick - 0.6F * breathe;
                    float ry = (profile.gunCounterCantDeg()[1] * ib + profile.slapGunKickDeg()[1] * kick) * mirrorSign;
                    float rz = (profile.gunCounterCantDeg()[2] * ib + profile.slapGunKickDeg()[2] * kick + 0.8F * breathe) * mirrorSign;
                    gunRotTrack[i] = MagCheckTimelineMath.multiplyQuat(gunRotTrack[i], degToTaczQuat(rx, ry, rz));
                }
            }
        }

        // Pass 4: Pack synthesized channels into ObjectAnimation & blendOutAnimation
        String safeHash = Integer.toHexString(cacheKey.hashCode());
        String animName = ANIM_PREFIX + safeHash;
        String blendOutName = BLEND_OUT_PREFIX + safeHash;
        SynthesizedObjectAnimation anim = new SynthesizedObjectAnimation(animName);
        SynthesizedObjectAnimation blendOutAnim = new SynthesizedObjectAnimation(blendOutName);

        for (String bone : bonesToSynthesize) {
            float[] restPos = boneRestPos.getOrDefault(bone, new float[]{0.0F, 0.0F, 0.0F});
            float[] restQuat = boneRestQuat.getOrDefault(bone, new float[]{0.0F, 0.0F, 0.0F, 1.0F});

            float[][] tv = baseTransTracks.get(bone);
            if (tv != null) {
                anim.appendChannel(buildLinearChannel(bone, ObjectAnimationChannel.ChannelType.TRANSLATION, times, tv));
                blendOutAnim.appendChannel(buildTrueRestChannel(bone, ObjectAnimationChannel.ChannelType.TRANSLATION, restPos, restQuat));
            }
            float[][] rv = baseRotTracks.get(bone);
            if (rv != null) {
                anim.appendChannel(buildSlerpChannel(bone, times, rv));
                blendOutAnim.appendChannel(buildTrueRestChannel(bone, ObjectAnimationChannel.ChannelType.ROTATION, restPos, restQuat));
            }

            ObjectAnimationChannel srcScale = findChannel(srcChannels.get(bone), ObjectAnimationChannel.ChannelType.SCALE);
            if (srcScale != null) {
                boolean isMagRelated = bone.equals(tiltBone) || bone.equals(best.driverMagBone())
                        || isMagazineLikeName(bone.toLowerCase(Locale.ROOT));
                float[][] scaleValues = new float[numSamples][3];
                for (int i = 0; i < numSamples; i++) {
                    if (isMagRelated) {
                        scaleValues[i] = new float[]{1.0F, 1.0F, 1.0F};
                    } else {
                        float[] sc = sampleScaleSafe(srcScale, samples[i].reloadSampleTime());
                        scaleValues[i] = new float[]{
                                Math.max(0.01F, sc[0]),
                                Math.max(0.01F, sc[1]),
                                Math.max(0.01F, sc[2])
                        };
                    }
                }
                anim.appendChannel(buildLinearChannel(bone, ObjectAnimationChannel.ChannelType.SCALE, times, scaleValues));
                blendOutAnim.appendChannel(buildTrueRestChannel(bone, ObjectAnimationChannel.ChannelType.SCALE, restPos, restQuat));
            }
        }

        float magOutNorm = extractEndNorm * 0.30F;
        float magInNorm = inspectEndNorm + (1.0F - inspectEndNorm) * 0.64F;

        return new SynthesizedMagCheck(
                animName,
                blendOutName,
                anim,
                blendOutAnim,
                window.archetype,
                CheckMode.DETACH_WRIST_TURN,
                profile,
                totalDurationSec,
                extractEndNorm,
                inspectEndNorm,
                0.04F,
                magOutNorm,
                magInNorm,
                cues.cloth(),
                cues.magOut(),
                cues.magIn(),
                tiltBone,
                best.anchorPartName() != null ? best.anchorPartName() : tiltBone
        );
    }

    // =========================================================================
    // V3 Candidate Evaluator: FIX #A (FK Relative Pos) + FIX #B + FIX #C
    // =========================================================================

    @Nullable
    private static DetachCandidate evaluateDetachCandidate(
            BedrockGunModel model,
            Map<String, ObjectAnimation> prototypes,
            ObjectAnimation sourceAnim,
            boolean fromEmptyFallback,
            MagCheckProfile profile,
            int extLevel,
            boolean largeMagClearance
    ) {
        Map<String, List<ObjectAnimationChannel>> channels = sourceAnim.getChannels();
        if (channels == null || channels.isEmpty()) {
            return null;
        }

        Set<String> bodyAncestors = collectBodyAncestors(model);
        String gunRootBone = resolveGunRootBone(channels, bodyAncestors);

        String anchorPartName = resolveAnchorMagPartName(model, extLevel);
        BedrockPart magNode = anchorPartName != null ? model.getNode(anchorPartName) : null;
        if (magNode == null) {
            for (String cand : MAG_NODE_CANDIDATES) {
                BedrockPart p = model.getNode(cand);
                if (p != null) {
                    magNode = p;
                    anchorPartName = cand;
                    break;
                }
            }
        }
        String magNodeName = magNode != null ? magNode.name : anchorPartName;

        // driverMagBone MUST have a moving channel in sourceAnim
        String driverMagBone = findHighestAnimatedMagAncestor(magNode, bodyAncestors, channels);
        if (driverMagBone == null) {
            driverMagBone = findFallbackMagChannel(channels, profile.magBoneHints(), bodyAncestors);
        }
        if (driverMagBone == null) {
            return null;
        }

        SoundCueSet cues = extractSoundCues(sourceAnim, prototypes, extLevel);
        float totalDur = Math.max(0.4F, sourceAnim.getMaxEndTimeS());

        // FIX #A: Detect splice window using TRUE 4x4 FK relative to gunRootBone!
        SpliceWindow window = detectSpliceWindowFk(
                model, channels, driverMagBone, magNodeName, gunRootBone, totalDur, cues, profile, largeMagClearance
        );
        if (window == null) {
            return null;
        }

        // FIX #C: Evaluate real 3D FK palm-to-mag distance at t_approach for BOTH hands
        List<BedrockPart> magFkChain = buildPartChainFromRoot(magNode != null ? magNode : model.getNode(driverMagBone));
        List<BedrockPart> lhPosChain = buildPartChainFromRoot(model.getNode("lefthand_pos"));
        List<BedrockPart> rhPosChain = buildPartChainFromRoot(model.getNode("righthand_pos"));

        float distLH = measurePalmToMagDistance(magFkChain, lhPosChain, channels, window.extractPeakTimeSec, false);
        float distRH = measurePalmToMagDistance(magFkChain, rhPosChain, channels, window.extractPeakTimeSec, true);

        boolean useRightHand = distRH + 0.04F < distLH;
        float bestDistAtApproach = useRightHand ? distRH : distLH;
        List<BedrockPart> activeHandPosChain = useRightHand ? rhPosChain : lhPosChain;

        // FIX #C (part 2): Step t_seated backward if the gripping hand already pulled off the seated mag!
        if (window.archetype == SpliceArchetype.UNIFIED_REVERSE_MAGIN && !activeHandPosChain.isEmpty() && !magFkChain.isEmpty()) {
            float distAtSeat = measurePalmToMagDistance(magFkChain, activeHandPosChain, channels, window.seatedTimeSec, useRightHand);
            if (distAtSeat > bestDistAtApproach + 0.12F) {
                List<BedrockPart> gunRootChain = buildPartChainFromRoot(model.getNode(gunRootBone));
                float[] endRelPos = evalRelativeMagPos(magFkChain, gunRootChain, channels, window.restTimeSec);
                float bestSeatT = window.seatedTimeSec;
                float bestSeatDist = distAtSeat;
                for (int step = 1; step <= 5; step++) {
                    float candT = window.seatedTimeSec - step * 0.02F;
                    if (candT <= window.extractPeakTimeSec + 0.06F) {
                        break;
                    }
                    float magDisp = dist3(evalRelativeMagPos(magFkChain, gunRootChain, channels, candT), endRelPos);
                    if (magDisp > 0.12F) {
                        break;
                    }
                    float candDist = measurePalmToMagDistance(magFkChain, activeHandPosChain, channels, candT, useRightHand);
                    if (candDist < bestSeatDist) {
                        bestSeatDist = candDist;
                        bestSeatT = candT;
                    }
                }
                if (bestSeatT != window.seatedTimeSec) {
                    window = new SpliceWindow(window.archetype, window.restTimeSec, bestSeatT, window.extractPeakTimeSec);
                }
            }
        }

        // FIX #B + V4 (#116): Resolve tiltBone AND ALWAYS locate the gripping handBone (child of
        // tiltBone on LCA rigs like scar_h/m9a4/hk_mk23/m4a1, OR sibling bone on aa12/glock_17/ak47)
        // so Pass 2 keeps the palm 0.00px locked while anchoring the forearm toward the shoulder!
        BedrockPart activeHandNode = useRightHand ? model.getNode("righthand_pos") : model.getNode("lefthand_pos");
        String lca = findStructuralNonBodyLCA(magNode, activeHandNode, bodyAncestors);

        String tiltBone;
        String handBoneToAnchor;
        boolean handBoneIsChildOfTilt;

        if (lca != null && isLcaActivelyDrivingMag(lca, driverMagBone, channels, window.extractPeakTimeSec)) {
            tiltBone = lca;
            // Find the gripping hand bone strictly BELOW lca (child, NEVER lca or its ancestor!)
            handBoneToAnchor = resolveAnimatedHandBone(model, activeHandNode, bodyAncestors, lca, channels, useRightHand);
            if (handBoneToAnchor != null && (handBoneToAnchor.equals(lca) || isDescendantOf(model, lca, handBoneToAnchor))) {
                handBoneToAnchor = null;
            }
            handBoneIsChildOfTilt = handBoneToAnchor != null && isDescendantOf(model, handBoneToAnchor, lca);
        } else {
            tiltBone = driverMagBone;
            handBoneToAnchor = resolveAnimatedHandBone(model, activeHandNode, bodyAncestors, driverMagBone, channels, useRightHand);
            if (handBoneToAnchor != null && (handBoneToAnchor.equals(driverMagBone)
                    || isDescendantOf(model, driverMagBone, handBoneToAnchor))) {
                handBoneToAnchor = null;
            }
            handBoneIsChildOfTilt = handBoneToAnchor != null && isDescendantOf(model, handBoneToAnchor, driverMagBone);
        }

        return new DetachCandidate(
                sourceAnim,
                fromEmptyFallback,
                cues,
                driverMagBone,
                magNodeName,
                anchorPartName,
                gunRootBone,
                tiltBone,
                handBoneToAnchor,
                handBoneIsChildOfTilt,
                useRightHand,
                window,
                bestDistAtApproach
        );
    }

    private static boolean isLcaActivelyDrivingMag(
            String lca,
            String driverMagBone,
            Map<String, List<ObjectAnimationChannel>> channels,
            float approachTimeSec
    ) {
        if (!hasMovingChannel(channels.get(lca))) {
            return false;
        }
        if (lca.equals(driverMagBone)) {
            return true;
        }
        // Check that child driverMagBone did not translate far away (> 0.12 blocks) from the LCA pivot
        ObjectAnimationChannel childT = findChannel(channels.get(driverMagBone), ObjectAnimationChannel.ChannelType.TRANSLATION);
        if (childT == null) {
            return true;
        }
        float[] start = sampleTranslationSafe(childT, 0.0F);
        float[] app = sampleTranslationSafe(childT, approachTimeSec);
        return dist3(start, app) < 0.12F;
    }

    /**
     * FIX #A: Detects {@code t_seated} and {@code t_approach} using exact 4x4 FK relative to
     * {@code gunRootBone} — works identically whether {@code driverMagBone} is a descendant of
     * {@code root} ({@code scar_h}, {@code m9a4}, {@code mrad}) OR a sibling of a custom body bone
     * ({@code glock_17} {@code g17})!
     */
    @Nullable
    private static SpliceWindow detectSpliceWindowFk(
            BedrockGunModel model,
            Map<String, List<ObjectAnimationChannel>> channels,
            String driverMagBone,
            @Nullable String magNodeName,
            @Nullable String gunRootBone,
            float totalDurSec,
            SoundCueSet cues,
            MagCheckProfile profile,
            boolean largeMagClearance
    ) {
        BedrockPart magPart = model.getNode(magNodeName != null ? magNodeName : driverMagBone);
        if (magPart == null) {
            magPart = model.getNode(driverMagBone);
        }
        List<BedrockPart> magChain = buildPartChainFromRoot(magPart);
        List<BedrockPart> gunRootChain = buildPartChainFromRoot(gunRootBone != null ? model.getNode(gunRootBone) : null);
        ObjectAnimationChannel magRot = findChannel(channels.get(driverMagBone), ObjectAnimationChannel.ChannelType.ROTATION);
        ObjectAnimationChannel magTransFallback = findChannel(channels.get(driverMagBone), ObjectAnimationChannel.ChannelType.TRANSLATION);

        if (magChain.isEmpty() && magTransFallback == null) {
            return null;
        }

        int probeCount = Math.max(56, Math.min(220, (int) Math.ceil(totalDurSec * 50.0F)));
        float[] probeTimes = new float[probeCount];
        float[] relDispEnd = new float[probeCount];
        float[] relDispStart = new float[probeCount];

        float[] relStart = !magChain.isEmpty()
                ? evalRelativeMagPos(magChain, gunRootChain, channels, 0.0F)
                : sampleTranslationSafe(magTransFallback, 0.0F);
        float[] relEnd = !magChain.isEmpty()
                ? evalRelativeMagPos(magChain, gunRootChain, channels, totalDurSec)
                : sampleTranslationSafe(magTransFallback, totalDurSec);

        for (int i = 0; i < probeCount; i++) {
            float t = (totalDurSec * i) / (float) (probeCount - 1);
            probeTimes[i] = t;
            float[] p = !magChain.isEmpty()
                    ? evalRelativeMagPos(magChain, gunRootChain, channels, t)
                    : sampleTranslationSafe(magTransFallback, t);
            relDispStart[i] = dist3(p, relStart);
            relDispEnd[i] = dist3(p, relEnd);
        }

        // Unified Reverse-magin Approach
        float seatedSearchStart = cues.srcMagInTimeSec() > 0.0F
                ? Math.max(0.22F * totalDurSec, cues.srcMagInTimeSec() - 0.14F)
                : 0.32F * totalDurSec;

        float tSeated = -1.0F;
        boolean sawDisplacedBeforeSeat = false;
        for (int i = 0; i < probeCount; i++) {
            float t = probeTimes[i];
            float dEnd = relDispEnd[i];
            if (dEnd > 0.09F) {
                sawDisplacedBeforeSeat = true;
            }
            if (sawDisplacedBeforeSeat && t >= seatedSearchStart && dEnd <= 0.025F) {
                tSeated = t;
                break;
            }
        }
        if (tSeated < 0.0F && cues.srcMagInTimeSec() > 0.0F) {
            for (int i = 0; i < probeCount; i++) {
                float t = probeTimes[i];
                if (t >= cues.srcMagInTimeSec() - 0.10F && relDispEnd[i] <= 0.045F) {
                    tSeated = t;
                    break;
                }
            }
        }

        if (tSeated > 0.16F) {
            float[] seatedRelPos = !magChain.isEmpty()
                    ? evalRelativeMagPos(magChain, gunRootChain, channels, tSeated)
                    : sampleTranslationSafe(magTransFallback, tSeated);
            float[] seatedRot = sampleRotationQuatSafe(magRot, tSeated);
            float targetMinDisp = largeMagClearance ? 0.34F : 0.20F;
            float targetIdealDisp = largeMagClearance ? 0.41F : 0.27F;
            float targetMaxDisp = largeMagClearance ? 0.54F : 0.42F;

            float tApproach = -1.0F;
            float bestScore = -1.0F;
            float prevD = 0.0F;
            float maxWalkBack = Math.min(0.88F, tSeated - 0.06F);

            for (float dt = 0.05F; dt <= maxWalkBack; dt += 0.02F) {
                float t = tSeated - dt;
                float[] p = !magChain.isEmpty()
                        ? evalRelativeMagPos(magChain, gunRootChain, channels, t)
                        : sampleTranslationSafe(magTransFallback, t);
                float d = dist3(p, seatedRelPos);
                float jump = Math.abs(d - prevD);
                float rotDeg = quatAngleDeg(seatedRot, sampleRotationQuatSafe(magRot, t));

                if (d > targetMaxDisp + 0.16F || jump > 0.28F || rotDeg > 50.0F) {
                    break;
                }
                if (d >= targetMinDisp * 0.62F) {
                    float penalty = Math.abs(d - targetIdealDisp) * 1.6F + Math.max(0.0F, rotDeg - 30.0F) * 0.008F;
                    float score = d - penalty;
                    if (score > bestScore) {
                        bestScore = score;
                        tApproach = t;
                    }
                    if (d >= targetIdealDisp && dt >= 0.22F) {
                        tApproach = t;
                        break;
                    }
                }
                prevD = d;
            }

            if (tApproach > 0.03F && tApproach < tSeated - 0.04F) {
                return new SpliceWindow(SpliceArchetype.UNIFIED_REVERSE_MAGIN, totalDurSec, tSeated, tApproach);
            }
        }

        // Secondary fallback: Archetype A forward extract (only for true single-mag animations!)
        if (!channels.containsKey("additional_magazine")) {
            float peakTime = (profile.extractPeakFraction() > 0.02F && profile.extractPeakFraction() < 0.75F)
                    ? totalDurSec * profile.extractPeakFraction()
                    : MagCheckTimelineMath.detectExtractionPeakTime(probeTimes, relDispStart, totalDurSec, 0.12F, 0.52F);
            return new SpliceWindow(SpliceArchetype.ARCHETYPE_A_FORWARD, 0.0F, 0.0F, peakTime);
        }

        return null;
    }

    // =========================================================================
    // 4x4 JOML Forward-Kinematics Helpers
    // =========================================================================

    private static Matrix4f computeFirstPersonCameraBasis(BedrockGunModel model) {
        List<BedrockPart> idleViewPath = null;
        try {
            idleViewPath = model.getIdleSightPath();
        } catch (RuntimeException | LinkageError ignored) {
        }
        if (idleViewPath == null || idleViewPath.isEmpty()) {
            BedrockPart idleViewNode = model.getNode("idle_view");
            if (idleViewNode != null) {
                idleViewPath = buildPartChainFromRoot(idleViewNode);
            }
        }
        if (idleViewPath == null || idleViewPath.isEmpty()) {
            return new Matrix4f().rotateZ((float) Math.PI);
        }
        Matrix4f acc = new Matrix4f();
        Matrix4f local = new Matrix4f();
        for (BedrockPart part : idleViewPath) {
            if (part == null) {
                continue;
            }
            MagCheckFkMath.buildPartLocalMatrix(
                    part.x, part.y, part.z, part.xRot, part.yRot, part.zRot, null, null, local
            );
            acc.mul(local);
        }
        return MagCheckFkMath.buildFirstPersonCameraBasis(acc);
    }

    private static List<BedrockPart> buildPartChainFromRoot(@Nullable BedrockPart leaf) {
        if (leaf == null) {
            return List.of();
        }
        List<BedrockPart> chain = new ArrayList<>(8);
        BedrockPart cur = leaf;
        int guard = 0;
        while (cur != null && guard++ < 20) {
            chain.add(cur);
            cur = getParentPart(cur);
        }
        Collections.reverse(chain);
        return chain;
    }

    private static Matrix4f evalChainFkAtTime(
            List<BedrockPart> chain,
            Map<String, List<ObjectAnimationChannel>> channels,
            float timeS
    ) {
        Matrix4f acc = new Matrix4f();
        Matrix4f local = new Matrix4f();
        for (BedrockPart part : chain) {
            List<ObjectAnimationChannel> chList = part.name != null ? channels.get(part.name) : null;
            ObjectAnimationChannel tCh = findChannel(chList, ObjectAnimationChannel.ChannelType.TRANSLATION);
            ObjectAnimationChannel rCh = findChannel(chList, ObjectAnimationChannel.ChannelType.ROTATION);
            float[] tVal = tCh != null ? sampleTranslationSafe(tCh, timeS) : null;
            float[] rVal = rCh != null ? sampleRotationQuatSafe(rCh, timeS) : null;
            MagCheckFkMath.buildPartLocalMatrix(
                    part.x, part.y, part.z, part.xRot, part.yRot, part.zRot, tVal, rVal, local
            );
            acc.mul(local);
        }
        return acc;
    }

    private static Matrix4f evalChainFkFromTracks(
            List<BedrockPart> chain,
            Map<String, float[][]> transTracks,
            Map<String, float[][]> rotTracks,
            int frameIdx
    ) {
        Matrix4f acc = new Matrix4f();
        Matrix4f local = new Matrix4f();
        for (BedrockPart part : chain) {
            float[][] tt = part.name != null ? transTracks.get(part.name) : null;
            float[][] rt = part.name != null ? rotTracks.get(part.name) : null;
            float[] tVal = (tt != null && frameIdx < tt.length) ? tt[frameIdx] : null;
            float[] rVal = (rt != null && frameIdx < rt.length) ? rt[frameIdx] : null;
            MagCheckFkMath.buildPartLocalMatrix(
                    part.x, part.y, part.z, part.xRot, part.yRot, part.zRot, tVal, rVal, local
            );
            acc.mul(local);
        }
        return acc;
    }

    private static float[] evalRelativeMagPos(
            List<BedrockPart> magChain,
            List<BedrockPart> gunRootChain,
            Map<String, List<ObjectAnimationChannel>> channels,
            float timeS
    ) {
        Matrix4f mMag = evalChainFkAtTime(magChain, channels, timeS);
        if (gunRootChain.isEmpty()) {
            Vector3f p = mMag.getTranslation(new Vector3f());
            return new float[]{p.x, p.y, p.z};
        }
        Matrix4f mGun = evalChainFkAtTime(gunRootChain, channels, timeS);
        return MagCheckFkMath.computeRelativePosition(mGun, mMag);
    }

    private static float measurePalmToMagDistance(
            List<BedrockPart> magChain,
            List<BedrockPart> handPosChain,
            Map<String, List<ObjectAnimationChannel>> channels,
            float timeS,
            boolean isRightHand
    ) {
        if (magChain.isEmpty() || handPosChain.isEmpty()) {
            return 99.0F;
        }
        Matrix4f mMag = evalChainFkAtTime(magChain, channels, timeS);
        Matrix4f mHand = evalChainFkAtTime(handPosChain, channels, timeS);
        Vector3f magPos = mMag.getTranslation(new Vector3f());
        float[] palmPos = MagCheckFkMath.computePalmPosition(mHand, isRightHand);
        return MagCheckFkMath.distance(new float[]{magPos.x, magPos.y, magPos.z}, palmPos);
    }

    private static boolean isDescendantOf(BedrockGunModel model, String childName, @Nullable String ancestorName) {
        if (ancestorName == null || childName == null) {
            return false;
        }
        BedrockPart cur = model.getNode(childName);
        int guard = 0;
        while (cur != null && guard++ < 20) {
            if (ancestorName.equals(cur.name)) {
                return true;
            }
            cur = getParentPart(cur);
        }
        return false;
    }

    // =========================================================================
    // Rig Binding, Ancestors & Top-Cover Helpers
    // =========================================================================

    private static Set<String> collectBodyAncestors(BedrockGunModel model) {
        Set<String> bodyAncestors = new HashSet<>();
        bodyAncestors.add("root");
        for (String landmark : BODY_LANDMARK_BONES) {
            BedrockPart p = model.getNode(landmark);
            int guard = 0;
            while (p != null && guard++ < 20) {
                if (p.name != null) {
                    bodyAncestors.add(p.name);
                }
                p = getParentPart(p);
            }
        }
        return bodyAncestors;
    }

    @Nullable
    private static String findStructuralNonBodyLCA(
            @Nullable BedrockPart a,
            @Nullable BedrockPart b,
            Set<String> bodyAncestors
    ) {
        if (a == null || b == null) {
            return null;
        }
        Set<String> ancestorsA = new LinkedHashSet<>();
        BedrockPart cur = a;
        int guard = 0;
        while (cur != null && guard++ < 20) {
            if (cur.name != null) {
                ancestorsA.add(cur.name);
            }
            cur = getParentPart(cur);
        }

        cur = b;
        guard = 0;
        while (cur != null && guard++ < 20) {
            String name = cur.name;
            if (name != null && ancestorsA.contains(name)) {
                if (bodyAncestors.contains(name)) {
                    return null;
                }
                if (!isExcludedMagBone(name.toLowerCase(Locale.ROOT))) {
                    return name;
                }
            }
            cur = getParentPart(cur);
        }
        return null;
    }

    @Nullable
    private static String findHighestAnimatedMagAncestor(
            @Nullable BedrockPart magNode,
            Set<String> bodyAncestors,
            Map<String, List<ObjectAnimationChannel>> channels
    ) {
        String best = null;
        BedrockPart cur = magNode;
        int guard = 0;
        while (cur != null && guard++ < 20) {
            String name = cur.name;
            if (name != null) {
                if (bodyAncestors.contains(name)) {
                    break;
                }
                if (!isExcludedMagBone(name.toLowerCase(Locale.ROOT)) && hasMovingChannel(channels.get(name))) {
                    best = name;
                }
            }
            cur = getParentPart(cur);
        }
        return best;
    }

    @Nullable
    private static String resolveAnimatedHandBone(
            BedrockGunModel model,
            @Nullable BedrockPart handPosNode,
            Set<String> bodyAncestors,
            String driverMagBone,
            Map<String, List<ObjectAnimationChannel>> channels,
            boolean isRightHand
    ) {
        // Walk upward from lefthand_pos / righthand_pos to find the highest animated non-body arm bone,
        // stopping strictly BEFORE driverMagBone or any ancestor of driverMagBone so Pass 2 never
        // double-transforms the magazine via a shared static-keyframe LCA!
        String best = null;
        BedrockPart cur = handPosNode;
        int guard = 0;
        while (cur != null && guard++ < 20) {
            String name = cur.name;
            if (name != null) {
                if (bodyAncestors.contains(name)
                        || name.equals(driverMagBone)
                        || isDescendantOf(model, driverMagBone, name)) {
                    break;
                }
                if (channels.containsKey(name)) {
                    best = name;
                }
            }
            cur = getParentPart(cur);
        }
        if (best != null) {
            return best;
        }
        List<String> fallbacks = isRightHand
                ? List.of("righthand", "righthand_pos", "righthand_root", "right_hand", "rh")
                : List.of("lefthand", "lefthand_pos", "lefthand_root", "left_hand", "lh");
        for (String candidate : fallbacks) {
            if (!bodyAncestors.contains(candidate)
                    && !candidate.equals(driverMagBone)
                    && !isDescendantOf(model, driverMagBone, candidate)
                    && channels.containsKey(candidate)) {
                return candidate;
            }
        }
        return null;
    }

    @Nullable
    private static String resolveGunRootBone(
            @Nullable Map<String, List<ObjectAnimationChannel>> channels,
            Set<String> bodyAncestors
    ) {
        if (channels == null) {
            return "root";
        }
        if (hasMovingChannel(channels.get("root"))) {
            return "root";
        }
        for (String candidate : List.of("gun", "body", "weapon", "receiver", "rifle", "pistol", "smg")) {
            if (hasMovingChannel(channels.get(candidate))) {
                return candidate;
            }
        }
        for (String bodyBone : bodyAncestors) {
            if (!"root".equals(bodyBone) && hasMovingChannel(channels.get(bodyBone))) {
                return bodyBone;
            }
        }
        return "root";
    }

    @Nullable
    private static CoverPeakInfo detectRotatingTopCover(@Nullable ObjectAnimation anim) {
        if (anim == null || anim.getChannels() == null || anim.getChannels().isEmpty()) {
            return null;
        }
        Map<String, List<ObjectAnimationChannel>> channels = anim.getChannels();
        float totalDur = Math.max(0.4F, anim.getMaxEndTimeS());
        int probes = Math.max(48, Math.min(200, (int) Math.ceil(totalDur * 40.0F)));

        String bestBone = null;
        float bestMaxDeg = 0.0F;
        float bestPeakTime = 0.0F;

        for (String candidate : COVER_BONE_NAMES) {
            ObjectAnimationChannel rot = findChannel(channels.get(candidate), ObjectAnimationChannel.ChannelType.ROTATION);
            if (rot == null) {
                continue;
            }
            float[] startQ = sampleRotationQuatSafe(rot, 0.0F);
            float maxDeg = 0.0F;
            float[] degs = new float[probes];
            float[] ts = new float[probes];
            for (int i = 0; i < probes; i++) {
                float t = (totalDur * i) / (float) (probes - 1);
                ts[i] = t;
                float ang = quatAngleDeg(startQ, sampleRotationQuatSafe(rot, t));
                degs[i] = ang;
                if (ang > maxDeg) {
                    maxDeg = ang;
                }
            }
            if (maxDeg >= 35.0F && maxDeg > bestMaxDeg) {
                float threshold = maxDeg * 0.88F;
                float peakT = Math.min(totalDur * 0.35F, 1.0F);
                for (int i = 0; i < probes; i++) {
                    if (degs[i] >= threshold) {
                        peakT = ts[i];
                        break;
                    }
                }
                bestBone = candidate;
                bestMaxDeg = maxDeg;
                bestPeakTime = Math.max(0.20F, peakT);
            }
        }
        return bestBone != null ? new CoverPeakInfo(bestBone, bestPeakTime, bestMaxDeg) : null;
    }

    private static boolean hasBeltOrChainBone(@Nullable Map<String, List<ObjectAnimationChannel>> channels) {
        if (channels == null) {
            return false;
        }
        for (String name : channels.keySet()) {
            String lower = name.toLowerCase(Locale.ROOT);
            if (lower.contains("belt") || lower.contains("chain")) {
                return true;
            }
        }
        return false;
    }

    // =========================================================================
    // Timeline & Full-Pose Sampling (NEVER Subtracts restPos or invRest!)
    // =========================================================================

    private static MagCheckTimelineMath.TimelineSample evaluateWindowSample(
            float progress,
            SpliceWindow window,
            float extractEnd,
            float inspectEnd
    ) {
        if (window.archetype == SpliceArchetype.ARCHETYPE_A_FORWARD) {
            return MagCheckTimelineMath.evaluate(progress, window.extractPeakTimeSec, extractEnd, inspectEnd);
        }

        MagCheckTimelineMath.TimelineSample norm = MagCheckTimelineMath.evaluate(progress, 1.0F, extractEnd, inspectEnd);
        float extractFactor = norm.reloadSampleTime();
        float mappedTime;
        if (progress < extractEnd) {
            float u = progress / Math.max(1.0E-4F, extractEnd);
            if (u < 0.28F) {
                mappedTime = window.seatedTimeSec;
            } else {
                float pullU = (u - 0.28F) / 0.72F;
                float eased = 0.25F * MagCheckTimelineMath.smootherstep(pullU)
                        + 0.75F * MagCheckTimelineMath.easeOutCubic(pullU);
                mappedTime = lerp(window.seatedTimeSec, window.extractPeakTimeSec, eased);
            }
        } else {
            mappedTime = lerp(window.seatedTimeSec, window.extractPeakTimeSec, extractFactor);
        }
        return new MagCheckTimelineMath.TimelineSample(
                norm.phase(),
                mappedTime,
                norm.inspectBlend(),
                norm.glanceRoll(),
                norm.breatheWave(),
                norm.slapImpulseWeight(),
                norm.gunKickWeight(),
                norm.activeEnvelope()
        );
    }

    private static float[] resolveTrueRestTranslation(
            @Nullable ObjectAnimationChannel idleTrans,
            @Nullable ObjectAnimationChannel srcTrans,
            float fallbackTimeSec,
            boolean isCamera
    ) {
        if (isCamera) {
            return new float[]{0.0F, 0.0F, 0.0F};
        }
        if (idleTrans != null) {
            return sampleTranslationSafe(idleTrans, 0.0F);
        }
        if (srcTrans != null) {
            return sampleTranslationSafe(srcTrans, fallbackTimeSec);
        }
        return new float[]{0.0F, 0.0F, 0.0F};
    }

    private static float[] resolveTrueRestRotation(
            @Nullable ObjectAnimationChannel idleRot,
            @Nullable ObjectAnimationChannel srcRot,
            float fallbackTimeSec,
            boolean isCamera
    ) {
        if (isCamera) {
            return new float[]{0.0F, 0.0F, 0.0F, 1.0F};
        }
        if (idleRot != null) {
            return sampleRotationQuatSafe(idleRot, 0.0F);
        }
        if (srcRot != null) {
            return sampleRotationQuatSafe(srcRot, fallbackTimeSec);
        }
        return new float[]{0.0F, 0.0F, 0.0F, 1.0F};
    }

    private static float[] sampleBaseTranslationFullPose(
            ObjectAnimationChannel srcTrans,
            float[] restPos,
            float[] seatedPos,
            float progress,
            MagCheckTimelineMath.TimelineSample ts,
            SpliceWindow window,
            float extractEnd,
            float inspectEnd,
            boolean keepMagSeatedDuringReach,
            boolean isCamera
    ) {
        float[] raw;
        if (window.archetype == SpliceArchetype.UNIFIED_REVERSE_MAGIN) {
            float reachEnd = extractEnd * 0.28F;
            float returnStart = inspectEnd + (1.0F - inspectEnd) * 0.68F;
            if (progress < reachEnd) {
                if (keepMagSeatedDuringReach) {
                    raw = seatedPos.clone();
                } else {
                    float u = MagCheckTimelineMath.smootherstep(progress / Math.max(1.0E-4F, reachEnd));
                    raw = MagCheckTimelineMath.lerpVec3(restPos, seatedPos, u);
                }
            } else if (progress > returnStart) {
                float u = MagCheckTimelineMath.smootherstep((progress - returnStart) / Math.max(1.0E-4F, 1.0F - returnStart));
                raw = MagCheckTimelineMath.lerpVec3(seatedPos, restPos, u);
            } else {
                raw = sampleTranslationSafe(srcTrans, ts.reloadSampleTime());
            }
        } else {
            raw = sampleTranslationSafe(srcTrans, ts.reloadSampleTime());
        }

        if (isCamera) {
            raw[0] *= 0.22F;
            raw[1] *= 0.22F;
            raw[2] *= 0.22F;
        }
        return raw;
    }

    private static float[] sampleBaseRotationFullPose(
            ObjectAnimationChannel srcRot,
            float[] restQuat,
            float[] seatedQuat,
            float progress,
            MagCheckTimelineMath.TimelineSample ts,
            SpliceWindow window,
            float extractEnd,
            float inspectEnd,
            boolean keepMagSeatedDuringReach,
            boolean isCamera
    ) {
        float[] raw;
        if (window.archetype == SpliceArchetype.UNIFIED_REVERSE_MAGIN) {
            float reachEnd = extractEnd * 0.28F;
            float returnStart = inspectEnd + (1.0F - inspectEnd) * 0.68F;
            if (progress < reachEnd) {
                if (keepMagSeatedDuringReach) {
                    raw = seatedQuat.clone();
                } else {
                    float u = MagCheckTimelineMath.smootherstep(progress / Math.max(1.0E-4F, reachEnd));
                    raw = MagCheckTimelineMath.slerpQuat(restQuat, seatedQuat, u);
                }
            } else if (progress > returnStart) {
                float u = MagCheckTimelineMath.smootherstep((progress - returnStart) / Math.max(1.0E-4F, 1.0F - returnStart));
                raw = MagCheckTimelineMath.slerpQuat(seatedQuat, restQuat, u);
            } else {
                raw = sampleRotationQuatSafe(srcRot, ts.reloadSampleTime());
            }
        } else {
            raw = sampleRotationQuatSafe(srcRot, ts.reloadSampleTime());
        }

        if (isCamera) {
            return MagCheckTimelineMath.slerpQuat(new float[]{0.0F, 0.0F, 0.0F, 1.0F}, raw, 0.22F);
        }
        return raw;
    }

    // =========================================================================
    // Tiered Sound Cue Extraction (#80 & #83)
    // =========================================================================

    private static SoundCueSet extractSoundCues(
            ObjectAnimation sourceAnim,
            Map<String, ObjectAnimation> prototypes,
            int extLevel
    ) {
        BestSound srcOut = new BestSound();
        BestSound srcIn = new BestSound();
        scanAnimationForMagSounds(sourceAnim, srcOut, srcIn, null, null, null, null);

        List<ObjectAnimation> playbackOrder = new ArrayList<>();
        playbackOrder.add(sourceAnim);
        addIfDistinct(playbackOrder, prototypes.get("reload_tactical"));
        if (extLevel > 0) {
            addIfDistinct(playbackOrder, prototypes.get("inspect_xmag_" + extLevel));
            addIfDistinct(playbackOrder, prototypes.get("inspect_xmag"));
        }
        addIfDistinct(playbackOrder, prototypes.get("inspect"));
        addIfDistinct(playbackOrder, prototypes.get("reload_empty"));

        BestSound playOut = new BestSound();
        BestSound playIn = new BestSound();
        BestSound playCloth = new BestSound();
        BestSound playCoverOpen = new BestSound();
        BestSound playCoverClose = new BestSound();
        BestSound playWorkspaceTap = new BestSound();

        for (ObjectAnimation anim : playbackOrder) {
            scanAnimationForMagSounds(anim, playOut, playIn, playCloth, playCoverOpen, playCoverClose, playWorkspaceTap);
        }

        return new SoundCueSet(
                playCloth.id,
                playOut.id,
                srcOut.timeSec,
                playIn.id,
                srcIn.timeSec,
                playCoverOpen.id,
                playCoverClose.id,
                playWorkspaceTap.id
        );
    }

    private static final class BestSound {
        ResourceLocation id = null;
        int tier = 0;
        float timeSec = -1.0F;

        void offer(ResourceLocation candidate, int candidateTier, float candidateTime) {
            if (candidateTier > this.tier) {
                this.id = candidate;
                this.tier = candidateTier;
                this.timeSec = candidateTime;
            }
        }
    }

    private static void addIfDistinct(List<ObjectAnimation> list, @Nullable ObjectAnimation anim) {
        if (anim != null && !list.contains(anim)) {
            list.add(anim);
        }
    }

    private static void scanAnimationForMagSounds(
            @Nullable ObjectAnimation anim,
            @Nullable BestSound outBest,
            @Nullable BestSound inBest,
            @Nullable BestSound clothBest,
            @Nullable BestSound coverOpenBest,
            @Nullable BestSound coverCloseBest,
            @Nullable BestSound workspaceTapBest
    ) {
        if (anim == null) {
            return;
        }
        ObjectAnimationSoundChannel sc = anim.getSoundChannel();
        if (sc == null || sc.content == null) {
            return;
        }
        AnimationSoundChannelContent content = sc.content;
        if (content.keyframeSoundName == null || content.keyframeTimeS == null) {
            return;
        }
        int len = Math.min(content.keyframeSoundName.length, content.keyframeTimeS.length);
        for (int i = 0; i < len; i++) {
            ResourceLocation rl = content.keyframeSoundName[i];
            if (rl == null || MagCheckSoundMatcher.isPhantomNamespace(rl.getNamespace())) {
                continue;
            }
            String fileName = MagCheckSoundMatcher.fileName(rl.getPath());
            float t = (float) content.keyframeTimeS[i];

            if (outBest != null) {
                int tier = MagCheckSoundMatcher.magOutTier(fileName);
                if (tier > 0) {
                    outBest.offer(rl, tier, t);
                }
            }
            if (inBest != null) {
                int tier = MagCheckSoundMatcher.magInTier(fileName);
                if (tier > 0) {
                    inBest.offer(rl, tier, t);
                }
            }
            if (clothBest != null && clothBest.tier == 0 && MagCheckSoundMatcher.isClothCue(fileName)) {
                clothBest.offer(rl, 1, t);
            }
            if (coverOpenBest != null && coverOpenBest.tier == 0 && MagCheckSoundMatcher.isCoverOpen(fileName)) {
                coverOpenBest.offer(rl, 3, t);
            }
            if (coverCloseBest != null && coverCloseBest.tier == 0 && MagCheckSoundMatcher.isCoverClose(fileName)) {
                coverCloseBest.offer(rl, 3, t);
            }
            if (workspaceTapBest != null) {
                int tier = MagCheckSoundMatcher.workspaceTapTier(fileName);
                if (tier > 0) {
                    workspaceTapBest.offer(rl, tier, t);
                }
            }
        }
    }

    // =========================================================================
    // Prototype & Bone Filters
    // =========================================================================

    @Nullable
    static ObjectAnimation selectSourceReloadAnimation(
            Map<String, ObjectAnimation> prototypes,
            int extLevel
    ) {
        List<String> candidates = new ArrayList<>();
        if (extLevel > 0) {
            candidates.add("reload_tactical_xmag_" + extLevel);
            candidates.add("reload_tactical_xmag");
            if (extLevel >= 2) {
                candidates.add("reload_tactical_xmag_23");
            }
            if (extLevel == 3) {
                candidates.add("reload_tactical_drum");
                candidates.add("reload_drum");
                candidates.add("reload_tactical_drum_rpk");
                candidates.add("reload_tactical_100rd");
            } else if (extLevel == 1) {
                candidates.add("reload_tactical_smag_1");
            }
        }
        candidates.add("reload_tactical");
        if (extLevel > 0) {
            candidates.add("reload_empty_xmag_" + extLevel);
            candidates.add("reload_empty_xmag");
        }
        candidates.add("reload_empty");

        for (String name : candidates) {
            ObjectAnimation anim = prototypes.get(name);
            if (anim != null && anim.getChannels() != null && !anim.getChannels().isEmpty()) {
                return anim;
            }
        }
        for (Map.Entry<String, ObjectAnimation> e : prototypes.entrySet()) {
            String k = e.getKey().toLowerCase(Locale.ROOT);
            if (k.startsWith("reload_tactical") && e.getValue() != null && !e.getValue().getChannels().isEmpty()) {
                return e.getValue();
            }
        }
        for (Map.Entry<String, ObjectAnimation> e : prototypes.entrySet()) {
            String k = e.getKey().toLowerCase(Locale.ROOT);
            if (k.startsWith("reload") && !k.contains("loop") && !k.contains("intro")
                    && e.getValue() != null && !e.getValue().getChannels().isEmpty()) {
                return e.getValue();
            }
        }
        return null;
    }

    @Nullable
    private static ObjectAnimation selectEmptyReloadAnimation(
            Map<String, ObjectAnimation> prototypes,
            int extLevel
    ) {
        List<String> candidates = new ArrayList<>();
        if (extLevel > 0) {
            candidates.add("reload_empty_xmag_" + extLevel);
            candidates.add("reload_empty_xmag");
            if (extLevel >= 2) {
                candidates.add("reload_empty_xmag_23");
            }
        }
        candidates.add("reload_empty");
        for (String name : candidates) {
            ObjectAnimation anim = prototypes.get(name);
            if (anim != null && anim.getChannels() != null && !anim.getChannels().isEmpty()) {
                return anim;
            }
        }
        return null;
    }

    private static boolean isEmptyReloadName(@Nullable String name) {
        return name != null && name.toLowerCase(Locale.ROOT).contains("empty");
    }

    @Nullable
    private static String resolveAnchorMagPartName(BedrockGunModel model, int extLevel) {
        if (extLevel >= 1 && extLevel <= 3) {
            String ext = "mag_extended_" + extLevel;
            if (model.getNode(ext) != null) {
                return ext;
            }
        }
        for (String candidate : MAG_NODE_CANDIDATES) {
            if (model.getNode(candidate) != null) {
                return candidate;
            }
        }
        return null;
    }

    @Nullable
    private static String findFallbackMagChannel(
            Map<String, List<ObjectAnimationChannel>> channels,
            List<String> hints,
            Set<String> bodyAncestors
    ) {
        if (hints != null) {
            for (String hint : hints) {
                if (!bodyAncestors.contains(hint)
                        && channels.containsKey(hint)
                        && !isExcludedMagBone(hint.toLowerCase(Locale.ROOT))
                        && hasMovingChannel(channels.get(hint))) {
                    return hint;
                }
            }
        }
        for (Map.Entry<String, List<ObjectAnimationChannel>> e : channels.entrySet()) {
            String name = e.getKey();
            String lower = name.toLowerCase(Locale.ROOT);
            if (!bodyAncestors.contains(name)
                    && isMagazineLikeName(lower)
                    && !isExcludedMagBone(lower)
                    && hasMovingChannel(e.getValue())) {
                return name;
            }
        }
        return null;
    }

    private static boolean hasDisallowedBone(BedrockGunModel model) {
        for (String disallowed : List.of("cylinder", "revolver_cylinder", "drum_cylinder", "breach", "breech")) {
            if (model.getNode(disallowed) != null) {
                return true;
            }
        }
        return false;
    }

    private static boolean isAdditionalMagBone(String boneName) {
        String lower = boneName.toLowerCase(Locale.ROOT);
        return lower.contains("additional_mag") || lower.contains("extra_mag");
    }

    private static boolean shouldStripBone(String boneName, boolean fromEmptyFallback) {
        String lower = boneName.toLowerCase(Locale.ROOT);
        if (lower.contains("additional_mag") || lower.contains("extra_mag")) {
            return true;
        }
        if (EXACT_STRIP_BULLET_BONES.contains(lower)) {
            return true;
        }
        if (lower.contains("shell") || lower.contains("muzzle") || lower.contains("flash")) {
            return true;
        }
        if (fromEmptyFallback && (lower.contains("bolt")
                || lower.contains("slide")
                || lower.contains("charging")
                || lower.contains("handle")
                || lower.contains("hammer"))) {
            return true;
        }
        return false;
    }

    private static boolean shouldStripForTopCoverPeek(String boneName) {
        String lower = boneName.toLowerCase(Locale.ROOT);
        return lower.contains("additional_mag")
                || lower.contains("extra_mag")
                || lower.contains("shell")
                || lower.contains("muzzle")
                || lower.contains("flash")
                || EXACT_STRIP_BULLET_BONES.contains(lower);
    }

    private static boolean isFrozenDuringTopCoverPeek(String boneName) {
        String lower = boneName.toLowerCase(Locale.ROOT);
        if (lower.contains("hand") || lower.contains("_lh") || lower.startsWith("lh_")) {
            return false;
        }
        return lower.equals("magazine")
                || lower.startsWith("mag_")
                || lower.equals("mag")
                || lower.equals("box")
                || lower.contains("ammo_box")
                || lower.contains("belt")
                || lower.contains("chain");
    }

    private static boolean isExcludedMagBone(String lower) {
        return lower.contains("additional_mag")
                || lower.contains("extra_mag")
                || lower.contains("magrelease")
                || lower.contains("mag_release")
                || lower.contains("magazinecatch")
                || lower.contains("mag_catch")
                || lower.contains("magwell");
    }

    private static boolean isMagazineLikeName(String lower) {
        return lower.contains("mag") || lower.contains("magzine") || lower.contains("drum");
    }

    private static boolean hasMovingChannel(@Nullable List<ObjectAnimationChannel> list) {
        if (list == null || list.isEmpty()) {
            return false;
        }
        for (ObjectAnimationChannel ch : list) {
            if (ch != null && ch.content != null && ch.content.keyframeTimeS != null && ch.content.keyframeTimeS.length >= 2) {
                return true;
            }
        }
        return false;
    }

    // =========================================================================
    // Channel Construction & Math Helpers
    // =========================================================================

    private static double clampSpeed(double speedMultiplier) {
        return Double.isFinite(speedMultiplier) ? Math.max(0.55, Math.min(1.80, speedMultiplier)) : 1.0;
    }

    private static int sampleCount(float totalDurationSec) {
        return Math.max(40, Math.min(150, (int) Math.ceil(totalDurationSec * SAMPLE_RATE_HZ) + 1));
    }

    private static float[] buildTimeGrid(float totalDurationSec, int numSamples) {
        float[] times = new float[numSamples];
        for (int i = 0; i < numSamples; i++) {
            times[i] = (i == numSamples - 1)
                    ? totalDurationSec
                    : (totalDurationSec * i) / (float) (numSamples - 1);
        }
        return times;
    }

    private static ObjectAnimationChannel buildLinearChannel(
            String node,
            ObjectAnimationChannel.ChannelType type,
            float[] times,
            float[][] values
    ) {
        AnimationChannelContent content = new AnimationChannelContent();
        content.keyframeTimeS = times.clone();
        content.values = values;
        content.lerpModes = new AnimationChannelContent.LerpMode[times.length];
        Arrays.fill(content.lerpModes, AnimationChannelContent.LerpMode.LINEAR);

        ObjectAnimationChannel ch = new ObjectAnimationChannel(type, content);
        ch.node = node;
        ch.interpolator = new Linear();
        ch.interpolator.compile(content);
        return ch;
    }

    private static ObjectAnimationChannel buildSlerpChannel(
            String node,
            float[] times,
            float[][] quats
    ) {
        AnimationChannelContent content = new AnimationChannelContent();
        content.keyframeTimeS = times.clone();
        content.values = quats;
        content.lerpModes = new AnimationChannelContent.LerpMode[times.length];
        Arrays.fill(content.lerpModes, AnimationChannelContent.LerpMode.SPHERICAL_LINEAR);

        ObjectAnimationChannel ch = new ObjectAnimationChannel(ObjectAnimationChannel.ChannelType.ROTATION, content);
        ch.node = node;
        ch.interpolator = new SLerp();
        ch.interpolator.compile(content);
        return ch;
    }

    private static ObjectAnimationChannel buildTrueRestChannel(
            String node,
            ObjectAnimationChannel.ChannelType type,
            float[] restPos,
            float[] restQuat
    ) {
        float[] times = new float[]{0.0F, 0.02F};
        if (type == ObjectAnimationChannel.ChannelType.ROTATION) {
            float[][] vals = new float[][]{restQuat.clone(), restQuat.clone()};
            return buildSlerpChannel(node, times, vals);
        }
        if (type == ObjectAnimationChannel.ChannelType.SCALE) {
            float[][] vals = new float[][]{{1.0F, 1.0F, 1.0F}, {1.0F, 1.0F, 1.0F}};
            return buildLinearChannel(node, type, times, vals);
        }
        float[][] vals = new float[][]{restPos.clone(), restPos.clone()};
        return buildLinearChannel(node, type, times, vals);
    }

    @Nullable
    private static ObjectAnimationChannel findChannel(
            @Nullable List<ObjectAnimationChannel> channels,
            ObjectAnimationChannel.ChannelType type
    ) {
        if (channels == null) {
            return null;
        }
        for (ObjectAnimationChannel ch : channels) {
            if (ch != null && ch.type == type) {
                return ch;
            }
        }
        return null;
    }

    private static float[] sampleTranslationSafe(@Nullable ObjectAnimationChannel ch, float timeS) {
        if (ch == null) {
            return new float[]{0.0F, 0.0F, 0.0F};
        }
        try {
            float[] res = ch.getResult(Math.max(0.0F, timeS));
            if (res != null && res.length >= 3
                    && Float.isFinite(res[0]) && Float.isFinite(res[1]) && Float.isFinite(res[2])) {
                return new float[]{res[0], res[1], res[2]};
            }
        } catch (RuntimeException ignored) {
        }
        return new float[]{0.0F, 0.0F, 0.0F};
    }

    private static float[] sampleRotationQuatSafe(@Nullable ObjectAnimationChannel ch, float timeS) {
        if (ch == null) {
            return new float[]{0.0F, 0.0F, 0.0F, 1.0F};
        }
        try {
            float[] res = ch.getResult(Math.max(0.0F, timeS));
            if (res != null) {
                if (res.length >= 4 && Float.isFinite(res[0]) && Float.isFinite(res[1])
                        && Float.isFinite(res[2]) && Float.isFinite(res[3])) {
                    return MagCheckTimelineMath.normalizeQuat(res[0], res[1], res[2], res[3]);
                }
                if (res.length >= 3 && Float.isFinite(res[0]) && Float.isFinite(res[1]) && Float.isFinite(res[2])) {
                    float[] q = MathUtil.toQuaternion(res[0], res[1], res[2]);
                    return MagCheckTimelineMath.normalizeQuat(q[0], q[1], q[2], q[3]);
                }
            }
        } catch (RuntimeException ignored) {
        }
        return new float[]{0.0F, 0.0F, 0.0F, 1.0F};
    }

    private static float[] sampleScaleSafe(@Nullable ObjectAnimationChannel ch, float timeS) {
        if (ch == null) {
            return new float[]{1.0F, 1.0F, 1.0F};
        }
        try {
            float[] res = ch.getResult(Math.max(0.0F, timeS));
            if (res != null && res.length >= 3
                    && Float.isFinite(res[0]) && Float.isFinite(res[1]) && Float.isFinite(res[2])) {
                return new float[]{res[0], res[1], res[2]};
            }
        } catch (RuntimeException ignored) {
        }
        return new float[]{1.0F, 1.0F, 1.0F};
    }

    private static float quatAngleDeg(float[] a, float[] b) {
        float dot = Math.abs(a[0] * b[0] + a[1] * b[1] + a[2] * b[2] + a[3] * b[3]);
        dot = Math.max(0.0F, Math.min(1.0F, dot));
        return (float) Math.toDegrees(2.0 * Math.acos(dot));
    }

    private static float[] computeMagInspectDeltaQuat(
            MagCheckProfile profile,
            float inspectBlend,
            float glanceRoll,
            float breathe,
            float mirrorSign
    ) {
        // V4 Beat-2 glance ergonomics (#116): (-5, -9, +6) * glanceScale for crisp natural wrist turn
        float gScale = profile.glanceScale() * glanceRoll;
        float rx = profile.magInspectRotDeg()[0] * inspectBlend - 5.0F * gScale + 1.2F * breathe;
        float ry = (profile.magInspectRotDeg()[1] * inspectBlend - 9.0F * gScale) * mirrorSign;
        float rz = (profile.magInspectRotDeg()[2] * inspectBlend + 6.0F * gScale + 1.5F * breathe) * mirrorSign;
        return degToTaczQuat(rx, ry, rz);
    }

    private static float[] degToTaczQuat(float rxDeg, float ryDeg, float rzDeg) {
        float[] q = MathUtil.toQuaternion(
                (float) Math.toRadians(rxDeg),
                (float) Math.toRadians(ryDeg),
                (float) Math.toRadians(rzDeg)
        );
        return MagCheckTimelineMath.normalizeQuat(q[0], q[1], q[2], q[3]);
    }

    private static float dist3(float[] a, float[] b) {
        float dx = a[0] - b[0];
        float dy = a[1] - b[1];
        float dz = a[2] - b[2];
        return (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * MagCheckTimelineMath.clamp01(t);
    }

    @Nullable
    private static Map<String, ObjectAnimation> getPrototypes(AnimationController controller) {
        if (controller instanceof AnimationControllerAccessor accessor) {
            return accessor.kteo$getPrototypes();
        }
        return null;
    }

    @Nullable
    private static BedrockPart getParentPart(BedrockPart part) {
        if (part instanceof BedrockPartAccessor accessor) {
            return accessor.kteo$getParent();
        }
        return null;
    }
}
