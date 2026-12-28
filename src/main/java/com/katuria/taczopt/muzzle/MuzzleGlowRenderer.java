package com.katuria.taczopt.muzzle;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.tacz.guns.api.DefaultAssets;
import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.client.gameplay.IClientPlayerGunOperator;
import com.tacz.guns.api.item.IAttachment;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.api.item.attachment.AttachmentType;
import com.tacz.guns.api.item.nbt.AttachmentItemDataAccessor;
import com.tacz.guns.client.animation.screen.RefitTransform;
import com.tacz.guns.client.model.BedrockAttachmentModel;
import com.tacz.guns.client.model.BedrockGunModel;
import com.tacz.guns.client.model.bedrock.BedrockPart;
import com.tacz.guns.client.model.bedrock.UnshadedVertexConsumer;
import com.tacz.guns.client.particle.ThirdPersonMuzzleParticleManager;
import com.tacz.guns.client.renderer.external.ExternalGunAppearance;
import com.tacz.guns.client.renderer.item.GunItemTransforms;
import com.tacz.guns.client.renderer.item.ItemPreviewRenderContext;
import com.tacz.guns.client.resource.GunDisplayInstance;
import com.tacz.guns.client.resource.index.ClientAttachmentIndex;
import com.tacz.guns.client.resource.index.ClientAttachmentVariantIndex;
import com.tacz.guns.client.resource.index.ClientSlotAdapterIndex;
import com.tacz.guns.compat.ar.ARCompat;
import com.tacz.guns.compat.oculus.OculusCompat;
import com.tacz.guns.util.RenderHelper;
import com.tacz.guns.util.SlotAdapterHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.EnumMap;
import java.util.List;

/**
 * Pure client-side emissive glow overlay renderer for heated gun muzzles.
 * <p>
 * Uses the vanilla white texture and eyes shader,
 * {@link LightTexture#FULL_BRIGHT}, and TaCZ's {@link UnshadedVertexConsumer} so the additive
 * incandescent overlay preserves underlying metal detail, depth testing (no wall-hack), and
 * translucent sorting under both vanilla rendering and Oculus shaders without mutating global GL state.
 */
public final class MuzzleGlowRenderer {
    /**
     * Accelerated Rendering layer index strictly AFTER TaCZ's gun/attachment layer (-940) so the
     * additive glow always draws on top of the opaque gun &amp; attachment mesh rather than being
     * overwritten by it in SORTED layer storage.
     */
    private static final int GLOW_AR_LAYER = -935;

    private static final int MAX_CAPTURED_ATTACHMENTS = 2;

    private static final Deque<AttachmentType> ACTIVE_ATTACHMENT_TYPES = new ArrayDeque<>(4);
    private static final CapturedAttachment[] CAPTURED_MUZZLE_ATTACHMENTS = {
            new CapturedAttachment(),
            new CapturedAttachment()
    };
    private static int capturedMuzzleAttachmentCount = 0;
    private static final PoseStack REPLAY_POSE_STACK = new PoseStack();

    private static final class CapturedAttachment {
        BedrockAttachmentModel model;
        final Matrix4f pose = new Matrix4f();
        final Matrix3f normal = new Matrix3f();

        void capture(BedrockAttachmentModel attachmentModel, PoseStack.Pose src) {
            this.model = attachmentModel;
            this.pose.set(src.pose());
            this.normal.set(src.normal());
        }

        void clear() {
            this.model = null;
        }
    }

    private MuzzleGlowRenderer() {
    }

    public static void beginGunModelRender() {
        clearCapturedAttachments();
    }

    private static void clearCapturedAttachments() {
        for (int i = 0; i < capturedMuzzleAttachmentCount; i++) {
            CAPTURED_MUZZLE_ATTACHMENTS[i].clear();
        }
        capturedMuzzleAttachmentCount = 0;
    }

    public static void pushAttachmentType(AttachmentType type) {
        ACTIVE_ATTACHMENT_TYPES.push(type != null ? type : AttachmentType.NONE);
    }

    public static void popAttachmentType() {
        if (!ACTIVE_ATTACHMENT_TYPES.isEmpty()) {
            ACTIVE_ATTACHMENT_TYPES.pop();
        }
    }

    public static boolean isRenderingMuzzleAttachment() {
        return !ACTIVE_ATTACHMENT_TYPES.isEmpty()
                && ACTIVE_ATTACHMENT_TYPES.peek() == AttachmentType.MUZZLE;
    }

    /**
     * Discard captured model references. The texture manager owns the vanilla white texture.
     */
    public static void onResourceReload() {
        ACTIVE_ATTACHMENT_TYPES.clear();
        clearCapturedAttachments();
    }

    /**
     * Called at the end of {@link BedrockAttachmentModel#render} when an equipped
     * {@code AttachmentType.MUZZLE} attachment finishes rendering inside {@link BedrockGunModel#render}.
     * <p>
     * IMPORTANT: Does NOT emit glow vertices inline here! Inside {@code BedrockGunModel.renderAccelerated},
     * TaCZ keeps its scope stencil {@code beforeFunction} ({@code GL_GREATER, 127, 255}) active while
     * layer {@code -940}'s {@code afterFunction} clears the stencil buffer to {@code 0} — so emitting
     * into layer {@code -935} here causes 100% of attachment glow pixels to fail the stencil test!
     * Instead, we capture the exact attachment model and live {@code PoseStack.Pose} matrix here and
     * replay the glow inside {@link #onGunModelRendered} right after {@code renderAccelerated} resets
     * all AR layers and stencil functions (the exact proven render context used for built-in muzzles).
     */
    public static void onAttachmentModelRendered(
            BedrockAttachmentModel attachmentModel,
            ItemStack attachmentItem,
            ItemStack gunItem,
            PoseStack poseStack,
            ItemDisplayContext displayContext,
            int overlay,
            MultiBufferSource bufferSource
    ) {
        if (!MuzzleHeatConfig.enabled || MuzzleHeatConfig.brightness <= 1.0e-4) {
            return;
        }
        if (!isRenderingMuzzleAttachment()) {
            return;
        }
        if (attachmentModel == null || poseStack == null) {
            return;
        }
        // Skip dummy/slot-adapter passes where attachmentItem is EMPTY.
        if (attachmentItem == null || attachmentItem.isEmpty() || gunItem == null || gunItem.isEmpty()) {
            return;
        }
        if (!isSupportedDisplayContext(displayContext) || isRefitOrPreview(displayContext)) {
            return;
        }
        // Never illuminate bayonets or attachments that leave the built-in muzzle exposed.
        if (isBayonetOrNonHeatingMuzzle(attachmentItem)) {
            return;
        }
        if (capturedMuzzleAttachmentCount >= MAX_CAPTURED_ATTACHMENTS) {
            return;
        }

        CAPTURED_MUZZLE_ATTACHMENTS[capturedMuzzleAttachmentCount++].capture(
                attachmentModel,
                poseStack.last()
        );
    }

    /**
     * Called at the end of {@link BedrockGunModel#render} in 1P or non-VBO 3P, strictly AFTER
     * {@code renderAccelerated} resets AR layer/stencil functions and non-AR clears stencil state.
     * <p>
     * Priority:
     * <ol>
     *   <li>If one or more non-bayonet {@code AttachmentType.MUZZLE} attachment models were captured
     *       during this gun render pass, draw the glow on those exact attachment meshes.</li>
     *   <li>Otherwise, if NO heating muzzle attachment is equipped (bare muzzle OR bayonet equipped),
     *       draw the glow on the gun's visible built-in muzzle/barrel parts.</li>
     * </ol>
     */
    public static void onGunModelRendered(
            BedrockGunModel gunModel,
            PoseStack poseStack,
            ItemStack gunItem,
            ItemDisplayContext displayContext,
            int overlay,
            MultiBufferSource bufferSource
    ) {
        int capturedCount = capturedMuzzleAttachmentCount;
        try {
            if (!MuzzleHeatConfig.enabled || MuzzleHeatConfig.brightness <= 1.0e-4) {
                return;
            }
            if (gunModel == null || poseStack == null || bufferSource == null || gunItem == null || gunItem.isEmpty()) {
                return;
            }
            if (!isSupportedDisplayContext(displayContext) || isRefitOrPreview(displayContext)) {
                return;
            }

            LivingEntity holder = resolveHolder(displayContext);
            if (holder == null) {
                return;
            }
            if (displayContext.firstPerson() && isViewingThroughMagnifiedScope(holder, gunItem)) {
                return;
            }
            MuzzleHeatModel.GlowColor glow = MuzzleHeatRuntime.queryGlow(holder, gunItem);
            if (!glow.isVisible()) {
                return;
            }

            RenderType glowType = GlowRenderTypes.MUZZLE;

            int safeOverlay = overlay == 0 ? OverlayTexture.NO_OVERLAY : overlay;

            if (capturedCount > 0) {
                renderCapturedAttachmentGlow(capturedCount, bufferSource, glowType, safeOverlay, glow);
                return;
            }

            // CRITICAL: Never illuminate built-in muzzle/barrel underneath a non-bayonet muzzle attachment.
            // Bayonets (show_muzzle = true / melee data) DO leave the built-in muzzle exposed and allowed.
            ItemStack muzzle = resolveCurrentMuzzleStack(gunModel, gunItem);
            if (!muzzle.isEmpty() && !isBayonetOrNonHeatingMuzzle(muzzle)) {
                // Adapter-based muzzle attachments (display JSON "adapter": "<nodeName>", no standalone model)
                // render inside the gun model's attachment_adapter bone rather than BedrockAttachmentModel.
                String adapterNodeName = resolveEquippedAdapterMuzzleNodeName(muzzle);
                if (adapterNodeName != null) {
                    MuzzlePartLocator.ResolvedTarget adapterTarget =
                            MuzzlePartLocator.resolveAdapterMuzzleTarget(gunModel, adapterNodeName);
                    if (adapterTarget != null) {
                        boolean accelerated = ARCompat.shouldAccelerate();
                        if (accelerated) {
                            ARCompat.setRenderLayer(GLOW_AR_LAYER);
                        }
                        try {
                            VertexConsumer vc = acquireGlowConsumer(bufferSource, glowType);
                            renderResolvedTarget(adapterTarget, poseStack, vc, safeOverlay, glow, true, true);
                        } finally {
                            if (accelerated) {
                                ARCompat.resetRenderLayer();
                            }
                        }
                        flushGlowBatch(bufferSource, glowType, accelerated);
                    }
                }
                return;
            }

            List<MuzzlePartLocator.ResolvedTarget> targets = MuzzlePartLocator.resolveBuiltInMuzzleParts(gunModel);
            if (targets.isEmpty()) {
                return;
            }

            boolean accelerated = ARCompat.shouldAccelerate();
            if (accelerated) {
                ARCompat.setRenderLayer(GLOW_AR_LAYER);
            }
            try {
                VertexConsumer vc = acquireGlowConsumer(bufferSource, glowType);
                for (MuzzlePartLocator.ResolvedTarget target : targets) {
                    renderBuiltInTarget(target, poseStack, vc, safeOverlay, glow);
                }
            } finally {
                if (accelerated) {
                    ARCompat.resetRenderLayer();
                }
            }
            flushGlowBatch(bufferSource, glowType, accelerated);
        } finally {
            clearCapturedAttachments();
        }
    }

    private static void renderCapturedAttachmentGlow(
            int capturedCount,
            MultiBufferSource bufferSource,
            RenderType glowType,
            int safeOverlay,
            MuzzleHeatModel.GlowColor glow
    ) {
        boolean anyRenderable = false;
        for (int i = 0; i < capturedCount; i++) {
            BedrockAttachmentModel model = CAPTURED_MUZZLE_ATTACHMENTS[i].model;
            if (model != null && !MuzzlePartLocator.resolveMuzzleAttachmentParts(model).isEmpty()) {
                anyRenderable = true;
                break;
            }
        }
        if (!anyRenderable) {
            return;
        }

        boolean accelerated = ARCompat.shouldAccelerate();
        if (accelerated) {
            ARCompat.setRenderLayer(GLOW_AR_LAYER);
        }
        try {
            VertexConsumer vc = acquireGlowConsumer(bufferSource, glowType);
            for (int i = 0; i < capturedCount; i++) {
                CapturedAttachment captured = CAPTURED_MUZZLE_ATTACHMENTS[i];
                if (captured.model == null) {
                    continue;
                }
                List<BedrockPart> parts = MuzzlePartLocator.resolveMuzzleAttachmentParts(captured.model);
                if (parts.isEmpty()) {
                    continue;
                }
                REPLAY_POSE_STACK.pushPose();
                try {
                    PoseStack.Pose last = REPLAY_POSE_STACK.last();
                    last.pose().set(captured.pose);
                    last.normal().set(captured.normal);
                    for (BedrockPart part : parts) {
                        renderGlowSubtree(part, REPLAY_POSE_STACK, vc, safeOverlay, glow, true, true);
                    }
                } finally {
                    REPLAY_POSE_STACK.popPose();
                }
            }
        } finally {
            if (accelerated) {
                ARCompat.resetRenderLayer();
            }
        }
        flushGlowBatch(bufferSource, glowType, accelerated);
    }

    /**
     * Called at the end of {@code ExternalGunEffects.renderThirdPerson} when TaCZ renders a 3P
     * gun via its static VBO fast-path ({@code ExternalGunItemVboRenderer}).
     */
    public static void onExternalThirdPersonRendered(
            ExternalGunAppearance.Snapshot snapshot,
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int overlay
    ) {
        if (!MuzzleHeatConfig.enabled || MuzzleHeatConfig.brightness <= 1.0e-4) {
            return;
        }
        if (snapshot == null || poseStack == null || bufferSource == null) {
            return;
        }
        if (ItemPreviewRenderContext.isPreview() || OculusCompat.isRenderShadow()) {
            return;
        }
        LivingEntity holder = ThirdPersonMuzzleParticleManager.currentEntity;
        if (holder == null) {
            return;
        }
        ItemStack gunItem = snapshot.stack();
        if (gunItem == null || gunItem.isEmpty()) {
            return;
        }
        MuzzleHeatModel.GlowColor glow = MuzzleHeatRuntime.queryGlow(holder, gunItem);
        if (!glow.isVisible()) {
            return;
        }
        GunDisplayInstance display = snapshot.display();
        if (display == null) {
            return;
        }
        var lod = snapshot.useLod() ? display.getLodModel() : null;
        BedrockGunModel gunModel = lod != null ? lod.getLeft() : display.getGunModel();
        if (gunModel == null) {
            return;
        }
        IGun iGun = IGun.getIGunOrNull(gunItem);
        if (iGun == null) {
            return;
        }

        ItemStack muzzleStack = resolveEffectiveMuzzleStack(iGun, gunItem);
        RenderType glowType = GlowRenderTypes.MUZZLE;
        int safeOverlay = overlay == 0 ? OverlayTexture.NO_OVERLAY : overlay;
        boolean accelerated = ARCompat.shouldAccelerate();
        if (accelerated) {
            ARCompat.setRenderLayer(GLOW_AR_LAYER);
        }

        poseStack.pushPose();
        try {
            VertexConsumer vc = acquireGlowConsumer(bufferSource, glowType);
            GunItemTransforms.apply(
                    ItemDisplayContext.THIRD_PERSON_RIGHT_HAND,
                    display.getTransform() != null ? display.getTransform().getScale() : null,
                    gunModel,
                    poseStack
            );

            if (!muzzleStack.isEmpty() && !isBayonetOrNonHeatingMuzzle(muzzleStack)) {
                renderExternalThirdPersonMuzzleAttachment(
                        gunModel,
                        gunItem,
                        muzzleStack,
                        snapshot.useLod(),
                        poseStack,
                        vc,
                        safeOverlay,
                        glow
                );
            } else {
                List<MuzzlePartLocator.ResolvedTarget> targets =
                        MuzzlePartLocator.resolveBuiltInMuzzleParts(gunModel);
                for (MuzzlePartLocator.ResolvedTarget target : targets) {
                    renderBuiltInTarget(target, poseStack, vc, safeOverlay, glow);
                }
            }
        } finally {
            poseStack.popPose();
            if (accelerated) {
                ARCompat.resetRenderLayer();
            }
        }
        flushGlowBatch(bufferSource, glowType, accelerated);
    }

    private static void renderExternalThirdPersonMuzzleAttachment(
            BedrockGunModel gunModel,
            ItemStack gunItem,
            ItemStack muzzleStack,
            boolean useLod,
            PoseStack poseStack,
            VertexConsumer vc,
            int overlay,
            MuzzleHeatModel.GlowColor glow
    ) {
        IAttachment iAttachment = IAttachment.getIAttachmentOrNull(muzzleStack);
        if (iAttachment == null) {
            return;
        }
        ResourceLocation attachmentId = iAttachment.getAttachmentId(muzzleStack);
        ClientAttachmentIndex index = TimelessAPI.getClientAttachmentIndex(attachmentId).orElse(null);
        if (index == null) {
            return;
        }
        BedrockAttachmentModel attachmentModel = index.getAttachmentModel();
        ClientAttachmentVariantIndex variant =
                TimelessAPI.getClientAttachmentVariantIndex(muzzleStack).orElse(null);
        if (variant != null && variant.isReplaceMode() && variant.getAttachmentModel() != null
                && variant.getModelTexture() != null) {
            attachmentModel = variant.getAttachmentModel();
        }
        // Match TaCZ DisplayGunGeometry: the far model overrides the replacement variant.
        var lod = useLod ? index.getLodModel() : null;
        if (lod != null) attachmentModel = lod.getLeft();
        if (attachmentModel == null) {
            String adapterNodeName = index.getAdapterNodeName();
            if (adapterNodeName != null && !adapterNodeName.isEmpty()) {
                MuzzlePartLocator.ResolvedTarget adapterTarget =
                        MuzzlePartLocator.resolveAdapterMuzzleTarget(gunModel, adapterNodeName);
                if (adapterTarget != null) {
                    renderResolvedTarget(adapterTarget, poseStack, vc, overlay, glow, true, false);
                }
            }
            return;
        }
        List<BedrockPart> parts = MuzzlePartLocator.resolveMuzzleAttachmentParts(attachmentModel);
        if (parts.isEmpty()) {
            return;
        }

        List<BedrockPart> chain = MuzzlePartLocator.muzzleMountPath(gunModel);
        if (chain.isEmpty()) return;

        poseStack.pushPose();
        try {
            for (int i = 0; i < chain.size(); ++i) {
                chain.get(i).translateAndRotateAndScale(poseStack);
            }
            // Matches AttachmentRender.renderAttachment translation
            poseStack.translate(0.0, -1.5, 0.0);

            ResourceLocation adapterId = SlotAdapterHelper.getEffectiveSlotAdapter(
                    gunItem, AttachmentType.MUZZLE, attachmentId);
            if (adapterId != null) {
                ClientSlotAdapterIndex adapter =
                        TimelessAPI.getClientSlotAdapterIndex(adapterId).orElse(null);
                if (adapter != null && adapter.getMountOffset() != null) {
                    applyMountOffset(poseStack, adapter.getMountOffset());
                }
            }
            if (variant != null && variant.isOverlayMode() && variant.getMountOffset() != null) {
                applyMountOffset(poseStack, variant.getMountOffset());
            }

            for (BedrockPart part : parts) {
                renderGlowSubtree(part, poseStack, vc, overlay, glow, true, true);
            }
        } finally {
            poseStack.popPose();
        }
    }

    private static void applyMountOffset(PoseStack poseStack, Vector3f offset) {
        poseStack.translate(offset.x() / 16.0f, -offset.y() / 16.0f, offset.z() / 16.0f);
    }

    private static void renderBuiltInTarget(
            MuzzlePartLocator.ResolvedTarget target,
            PoseStack poseStack,
            VertexConsumer vc,
            int overlay,
            MuzzleHeatModel.GlowColor glow
    ) {
        renderResolvedTarget(target, poseStack, vc, overlay, glow, false, true);
    }

    private static void renderResolvedTarget(
            MuzzlePartLocator.ResolvedTarget target,
            PoseStack poseStack,
            VertexConsumer vc,
            int overlay,
            MuzzleHeatModel.GlowColor glow,
            boolean isAttachmentModel,
            boolean requireTargetVisible
    ) {
        BedrockPart targetPart = target.targetPart();
        if (targetPart == null || (requireTargetVisible && !targetPart.visible)) {
            return;
        }
        // Verify every ancestor is currently visible (never illuminate hidden parts).
        List<BedrockPart> ancestors = target.ancestorPath();
        for (int i = 0; i < ancestors.size(); i++) {
            if (!ancestors.get(i).visible) {
                return;
            }
        }

        poseStack.pushPose();
        try {
            for (int i = 0; i < ancestors.size(); i++) {
                ancestors.get(i).translateAndRotateAndScale(poseStack);
            }
            renderGlowSubtree(targetPart, poseStack, vc, overlay, glow, isAttachmentModel, requireTargetVisible);
        } finally {
            poseStack.popPose();
        }
    }

    private static void renderGlowSubtree(
            BedrockPart part,
            PoseStack poseStack,
            VertexConsumer vc,
            int overlay,
            MuzzleHeatModel.GlowColor glow,
            boolean isAttachmentModel,
            boolean requireVisible
    ) {
        if (part == null || (requireVisible && !part.visible)) {
            return;
        }
        if (isAttachmentModel
                ? MuzzlePartLocator.isExcludedAttachmentPartName(part.name)
                : MuzzlePartLocator.isExcludedPartName(part.name)) {
            return;
        }
        if (MuzzlePartLocator.isBlockedFunctionalPart(part)) {
            return;
        }

        boolean hasCubes = part.cubes != null && !part.cubes.isEmpty();
        boolean hasChildren = part.children != null && !part.children.isEmpty();
        if (!hasCubes && !hasChildren) {
            return;
        }

        poseStack.pushPose();
        try {
            part.translateAndRotateAndScale(poseStack);
            if (hasCubes) {
                part.compile(
                        poseStack.last(),
                        vc,
                        LightTexture.FULL_BRIGHT,
                        overlay,
                        glow.red(),
                        glow.green(),
                        glow.blue(),
                        1.0f
                );
            }
            if (hasChildren) {
                for (BedrockPart child : part.children) {
                    renderGlowSubtree(child, poseStack, vc, overlay, glow, isAttachmentModel, true);
                }
            }
        } finally {
            poseStack.popPose();
        }
    }

    private static ItemStack resolveCurrentMuzzleStack(BedrockGunModel gunModel, ItemStack gunItem) {
        EnumMap<AttachmentType, ItemStack> current = gunModel.getCurrentAttachmentItem();
        if (current != null) {
            ItemStack muzzle = current.get(AttachmentType.MUZZLE);
            if (muzzle != null) {
                return muzzle;
            }
        }
        IGun iGun = IGun.getIGunOrNull(gunItem);
        if (iGun == null) {
            return ItemStack.EMPTY;
        }
        return resolveEffectiveMuzzleStack(iGun, gunItem);
    }

    private static String resolveEquippedAdapterMuzzleNodeName(ItemStack muzzle) {
        IAttachment iAttachment = IAttachment.getIAttachmentOrNull(muzzle);
        if (iAttachment == null) {
            return null;
        }
        ResourceLocation attachmentId = iAttachment.getAttachmentId(muzzle);
        if (attachmentId == null) {
            return null;
        }
        ClientAttachmentIndex index = TimelessAPI.getClientAttachmentIndex(attachmentId).orElse(null);
        if (index == null || index.getAttachmentModel() != null) {
            return null;
        }
        String adapterNodeName = index.getAdapterNodeName();
        return (adapterNodeName != null && !adapterNodeName.isEmpty()) ? adapterNodeName : null;
    }

    private static boolean isBayonetOrNonHeatingMuzzle(ItemStack attachmentStack) {
        if (attachmentStack == null || attachmentStack.isEmpty()) {
            return false;
        }
        IAttachment iAttachment = IAttachment.getIAttachmentOrNull(attachmentStack);
        if (iAttachment == null) {
            return false;
        }
        ResourceLocation attachmentId = iAttachment.getAttachmentId(attachmentStack);
        String idPath = attachmentId != null ? attachmentId.getPath() : null;
        boolean showMuzzle = false;
        boolean hasMeleeData = false;
        if (attachmentId != null) {
            ClientAttachmentIndex index = TimelessAPI.getClientAttachmentIndex(attachmentId).orElse(null);
            if (index != null) {
                showMuzzle = index.isShowMuzzle();
                hasMeleeData = index.getData() != null && index.getData().getMeleeData() != null;
            }
        }
        return MuzzlePartLocator.isBayonetOrNonHeatingAttachment(idPath, showMuzzle, hasMeleeData);
    }

    private static ItemStack resolveEffectiveMuzzleStack(IGun iGun, ItemStack gunItem) {
        ItemStack muzzle = iGun.getAttachment(gunItem, AttachmentType.MUZZLE);
        if (muzzle == null || muzzle.isEmpty()) {
            muzzle = iGun.getBuiltinAttachment(gunItem, AttachmentType.MUZZLE);
        }
        return muzzle != null ? muzzle : ItemStack.EMPTY;
    }

    private static boolean isSupportedDisplayContext(ItemDisplayContext ctx) {
        return ctx == ItemDisplayContext.FIRST_PERSON_RIGHT_HAND
                || ctx == ItemDisplayContext.FIRST_PERSON_LEFT_HAND
                || ctx == ItemDisplayContext.THIRD_PERSON_RIGHT_HAND
                || ctx == ItemDisplayContext.THIRD_PERSON_LEFT_HAND;
    }

    private static boolean isRefitOrPreview(ItemDisplayContext ctx) {
        if (ItemPreviewRenderContext.isPreview() || OculusCompat.isRenderShadow()) {
            return true;
        }
        if ((ctx == ItemDisplayContext.FIRST_PERSON_RIGHT_HAND || ctx == ItemDisplayContext.FIRST_PERSON_LEFT_HAND)
                && RefitTransform.getOpeningProgress() > 0.0f) {
            return true;
        }
        return false;
    }

    /**
     * Suppresses first-person muzzle glow while looking through a magnified optical scope (where
     * TaCZ stencil-clips the barrel out of the scope lens before {@code BedrockGunModel.render}
     * returns and clears the stencil buffer). Pure 1x sights/iron sights and LPVO 1x backup views
     * remain visible as expected.
     */
    private static boolean isViewingThroughMagnifiedScope(LivingEntity holder, ItemStack gunItem) {
        if (!(holder instanceof LocalPlayer player) || gunItem == null || gunItem.isEmpty()) {
            return false;
        }
        float aimProgress = IClientPlayerGunOperator.fromLocalPlayer(player)
                .getClientAimingProgress(Minecraft.getInstance().getFrameTime());
        if (aimProgress < 0.72F) {
            return false;
        }
        IGun iGun = IGun.getIGunOrNull(gunItem);
        if (iGun == null) {
            return false;
        }
        ResourceLocation scopeId = iGun.getAttachmentId(gunItem, AttachmentType.SCOPE);
        if (DefaultAssets.isEmptyAttachmentId(scopeId)) {
            scopeId = iGun.getBuiltInAttachmentId(gunItem, AttachmentType.SCOPE);
        }
        if (scopeId == null || DefaultAssets.isEmptyAttachmentId(scopeId)) {
            return false;
        }
        ItemStack scopeStack = iGun.getAttachment(gunItem, AttachmentType.SCOPE);
        ClientAttachmentVariantIndex variant =
                TimelessAPI.getClientAttachmentVariantIndex(scopeStack).orElse(null);
        ClientAttachmentIndex index = TimelessAPI.getClientAttachmentIndex(scopeId).orElse(null);
        boolean isScope = variant != null ? variant.isScope() : (index != null && index.isScope());
        float[] zooms = variant != null ? variant.getZoom() : (index != null ? index.getZoom() : null);
        CompoundTag scopeTag = iGun.getAttachmentTag(gunItem, AttachmentType.SCOPE);
        int zoomNumber = AttachmentItemDataAccessor.getZoomNumberFromTag(scopeTag);
        return shouldHideInMagnifiedScope(aimProgress, isScope, zooms, zoomNumber);
    }

    public static boolean shouldHideInMagnifiedScope(
            float aimProgress,
            boolean isScope,
            float[] zooms,
            int zoomNumber
    ) {
        if (!isScope || !Float.isFinite(aimProgress) || aimProgress < 0.72F) {
            return false;
        }
        if (zooms == null || zooms.length == 0) {
            return true;
        }
        float activeZoom = zooms[Math.floorMod(zoomNumber, zooms.length)];
        return !Float.isFinite(activeZoom) || activeZoom > 1.35F;
    }

    private static LivingEntity resolveHolder(ItemDisplayContext ctx) {
        if (ctx == ItemDisplayContext.FIRST_PERSON_RIGHT_HAND || ctx == ItemDisplayContext.FIRST_PERSON_LEFT_HAND) {
            return Minecraft.getInstance().player;
        }
        if (ctx == ItemDisplayContext.THIRD_PERSON_RIGHT_HAND || ctx == ItemDisplayContext.THIRD_PERSON_LEFT_HAND) {
            return ThirdPersonMuzzleParticleManager.currentEntity;
        }
        return null;
    }

    private static VertexConsumer acquireGlowConsumer(MultiBufferSource bufferSource, RenderType glowType) {
        VertexConsumer raw = bufferSource.getBuffer(glowType);
        return UnshadedVertexConsumer.wrap(raw);
    }

    private static void flushGlowBatch(MultiBufferSource bufferSource, RenderType glowType, boolean accelerated) {
        if (accelerated) {
            return;
        }
        if (!OculusCompat.endBatch(bufferSource)) {
            RenderHelper.endBatch(bufferSource, glowType);
        }
    }

    /**
     * Custom additive emissive {@link RenderType} using Minecraft's built-in
     * {@link RenderStateShard#POLYGON_OFFSET_LAYERING} so screen-space depth bias keeps the glow
     * strictly in front of the base muzzle mesh regardless of off-center bone pivots, while
     * automatically restoring polygon offset state on clear and staying compatible with
     * Accelerated Rendering ({@code sortOnUpload = false}) and Oculus shaders.
     */
    private static final class GlowRenderTypes extends RenderType {
        private static final RenderType MUZZLE = createMuzzleGlow(
                new ResourceLocation("minecraft", "textures/misc/white.png"));

        private GlowRenderTypes(
                String name,
                VertexFormat format,
                VertexFormat.Mode mode,
                int bufferSize,
                boolean affectsCrumbling,
                boolean sortOnUpload,
                Runnable setupState,
                Runnable clearState
        ) {
            super(name, format, mode, bufferSize, affectsCrumbling, sortOnUpload, setupState, clearState);
        }

        static RenderType createMuzzleGlow(ResourceLocation texture) {
            RenderType.CompositeState state = RenderType.CompositeState.builder()
                    .setShaderState(RENDERTYPE_EYES_SHADER)
                    .setTextureState(new RenderStateShard.TextureStateShard(texture, false, false))
                    .setTransparencyState(ADDITIVE_TRANSPARENCY)
                    .setWriteMaskState(COLOR_WRITE)
                    .setLayeringState(POLYGON_OFFSET_LAYERING)
                    .setCullState(CULL)
                    .createCompositeState(false);
            return RenderType.create(
                    "kteo_muzzle_heat_glow",
                    DefaultVertexFormat.NEW_ENTITY,
                    VertexFormat.Mode.QUADS,
                    256,
                    false,
                    false,
                    state
            );
        }
    }
}
