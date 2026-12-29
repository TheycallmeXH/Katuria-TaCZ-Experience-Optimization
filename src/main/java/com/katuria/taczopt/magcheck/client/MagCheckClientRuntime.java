package com.katuria.taczopt.magcheck.client;

import com.katuria.taczopt.magcheck.MagCheckConfig;
import com.katuria.taczopt.magcheck.MagCheckHudSnapshot;
import com.katuria.taczopt.magcheck.MagCheckInputStateMachine;
import com.katuria.taczopt.magcheck.MagCheckNetwork;
import com.katuria.taczopt.magcheck.MagCheckPhase;
import com.katuria.taczopt.magcheck.MagCheckProfile;
import com.katuria.taczopt.magcheck.MagCheckProfile.CheckMode;
import com.katuria.taczopt.magcheck.MagCheckProfileRegistry;
import com.katuria.taczopt.magcheck.MagCheckSuppressionEvaluator;
import com.katuria.taczopt.magcheck.MagCheckTimelineMath;
import com.katuria.taczopt.magcheck.ShootInterruptPolicy;
import com.katuria.taczopt.mixin.magcheck.BedrockPartAccessor;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.client.animation.AnimationController;
import com.tacz.guns.api.client.animation.ObjectAnimation;
import com.tacz.guns.api.client.animation.statemachine.LuaAnimationStateMachine;
import com.tacz.guns.api.client.gameplay.IClientPlayerGunOperator;
import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.entity.ReloadState;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.api.item.attachment.AttachmentType;
import com.tacz.guns.client.animation.statemachine.GunAnimationStateContext;
import com.tacz.guns.client.gameplay.LocalPlayerDataHolder;
import com.tacz.guns.client.input.ReloadKey;
import com.tacz.guns.client.input.ShootKey;
import com.tacz.guns.client.model.BedrockGunModel;
import com.tacz.guns.client.model.bedrock.BedrockPart;
import com.tacz.guns.client.resource.GunDisplayInstance;
import com.tacz.guns.client.sound.SoundPlayManager;
import com.tacz.guns.network.NetworkHandler;
import com.tacz.guns.network.message.ClientMessagePlayerCancelReload;
import com.tacz.guns.resource.index.CommonGunIndex;
import com.tacz.guns.resource.pojo.data.gun.Bolt;
import com.tacz.guns.resource.pojo.data.gun.FeedType;
import com.tacz.guns.resource.pojo.data.gun.GunData;
import com.tacz.guns.util.AttachmentDataUtils;
import com.tacz.guns.util.InputExtraCheck;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RegisterClientReloadListenersEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.mods.gd656peek.compat.parcool.ParCoolCompat;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Strictly client-only runtime for the Experimental Tactical Magazine Check system.
 * <p>
 * Iteration 2 upgrades:
 * <ul>
 *   <li>Frame-locked render-tick audio scheduling ({@link TickEvent.RenderTickEvent}) so cloth,
 *       unlatch/cover-open, and palm-slap/cover-slam audio fire flush on the exact visual frame.</li>
 *   <li>Verified null-checked {@link SoundPlayManager#playAnimationSound} playback with 14
 *       guaranteed TaCZ family fallback OGGs (eliminates silent playback on monolithic-reload packs).</li>
 *   <li>Single-magazine visibility guard enforced across BOTH 1P and 3P ({@code tacz_first_to_third})
 *       via {@link #enforceSingleMagazineVisibility(BedrockGunModel)}.</li>
 * </ul>
 */
public final class MagCheckClientRuntime {
    private static final int STATIC_TRACK_LINE = 0;
    private static final int MAIN_TRACK_INDEX = 9;
    private static final float ENTRY_TRANSITION_S = 0.085F;
    private static final float ABORT_TRANSITION_S = 0.090F;
    private static final long ABORT_FADE_MS = MagCheckTimelineMath.DEFAULT_ABORT_FADE_MS;
    private static final long ANCHOR_STALE_MS = 180L;

    // 14 verified fallback OGGs present in tacz_default_gun/assets/tacz/tacz_sounds/ (#80 & #83)
    private static final ResourceLocation FALLBACK_M4_OUT = new ResourceLocation("tacz", "m4a1/m4a1_inspect_magout");
    private static final ResourceLocation FALLBACK_M4_IN = new ResourceLocation("tacz", "m4a1/m4a1_inspect_magin");
    private static final ResourceLocation FALLBACK_AK_OUT = new ResourceLocation("tacz", "ak47/ak47_inspect_magout");
    private static final ResourceLocation FALLBACK_AK_IN = new ResourceLocation("tacz", "ak47/ak47_inspect_magin");
    private static final ResourceLocation FALLBACK_SMG_OUT = new ResourceLocation("tacz", "hk_mp5a5/hk_mp5a5_reload_magout");
    private static final ResourceLocation FALLBACK_SMG_IN = new ResourceLocation("tacz", "hk_mp5a5/hk_mp5a5_reload_magin");
    private static final ResourceLocation FALLBACK_PISTOL_OUT = new ResourceLocation("tacz", "glock_17/glock17_inspect_magout");
    private static final ResourceLocation FALLBACK_PISTOL_IN = new ResourceLocation("tacz", "glock_17/glock17_inspect_magin");
    private static final ResourceLocation FALLBACK_BR_OUT = new ResourceLocation("tacz", "fn_fal/fal_magoff");
    private static final ResourceLocation FALLBACK_BR_IN = new ResourceLocation("tacz", "fn_fal/fal_magin");
    private static final ResourceLocation FALLBACK_SNIPER_OUT = new ResourceLocation("tacz", "ai_awp/awp_reload_magout");
    private static final ResourceLocation FALLBACK_SNIPER_IN = new ResourceLocation("tacz", "ai_awp/awp_reload_magin");
    private static final ResourceLocation FALLBACK_LMG_OUT = new ResourceLocation("tacz", "m249/m249_reload_magout");
    private static final ResourceLocation FALLBACK_LMG_IN = new ResourceLocation("tacz", "m249/m249_reload_fast_magin");
    private static final ResourceLocation FALLBACK_COVER_OPEN = new ResourceLocation("tacz", "m249/m249_reload_cover_open");
    private static final ResourceLocation FALLBACK_COVER_CLOSE = new ResourceLocation("tacz", "m249/m249_reload_fast_cover_close");
    private static final ResourceLocation FALLBACK_P90_RAISE = new ResourceLocation("tacz", "p90/p90_reload_raise");
    private static final ResourceLocation FALLBACK_P90_TAP = new ResourceLocation("tacz", "p90/p90_reload_maghitwell");

    private static final MagCheckInputStateMachine INPUT_SM = new MagCheckInputStateMachine();
    private static final Map<Integer, RemoteMagCheck> REMOTE_CHECKS = new ConcurrentHashMap<>();

    private static volatile MagCheckProfileRegistry profileRegistry = MagCheckProfileRegistry.loadBundled();
    private static volatile ActiveMagCheck activeLocal = null;
    private static volatile boolean bypassReloadIntercept = false;
    private static volatile long reloadCancelSentUntilMs = 0L;
    private static boolean clientEventsRegistered = false;

    // Reusable render-thread projection scratch objects
    private static final Matrix4f PROJ_MV = new Matrix4f();
    private static final Vector4f PROJ_CLIP = new Vector4f();

    private MagCheckClientRuntime() {
    }

    private record RemoteMagCheck(long startMs, int durationMs, int extendedMagLevel) {
        boolean isExpired(long nowMs) {
            return nowMs - startMs > durationMs;
        }
    }

    private static final class ActiveMagCheck {
        final long startMs;
        final int durationMs;
        final int hotbarSlot;
        final String gunId;
        final MagCheckProfile profile;
        final MagCheckAnimationSynthesizer.SynthesizedMagCheck synthesized;
        final AnimationController controller;
        final int trackIndex;
        final int extendedMagLevel;
        final boolean openBolt;
        final int maxMagCapacity;

        volatile boolean clothSoundPlayed = false;
        volatile boolean primaryOutSoundPlayed = false;
        volatile boolean primaryInSoundPlayed = false;
        volatile long abortStartMs = -1L;

        // Live 2D projected magazine anchor
        volatile boolean anchorValid = false;
        volatile float anchorNormX = 0.5F;
        volatile float anchorNormY = 0.5F;
        volatile long anchorUpdatedMs = 0L;

        ActiveMagCheck(
                long startMs,
                int durationMs,
                int hotbarSlot,
                String gunId,
                MagCheckProfile profile,
                MagCheckAnimationSynthesizer.SynthesizedMagCheck synthesized,
                AnimationController controller,
                int trackIndex,
                int extendedMagLevel,
                boolean openBolt,
                int maxMagCapacity
        ) {
            this.startMs = startMs;
            this.durationMs = Math.max(400, durationMs);
            this.hotbarSlot = hotbarSlot;
            this.gunId = gunId;
            this.profile = profile;
            this.synthesized = synthesized;
            this.controller = controller;
            this.trackIndex = trackIndex;
            this.extendedMagLevel = extendedMagLevel;
            this.openBolt = openBolt;
            this.maxMagCapacity = maxMagCapacity;
        }

        float rawProgress(long nowMs) {
            return (float) (nowMs - startMs) / (float) durationMs;
        }

        boolean isFinished(long nowMs) {
            if (abortStartMs >= 0L) {
                return (nowMs - abortStartMs) >= ABORT_FADE_MS;
            }
            return (nowMs - startMs) >= durationMs;
        }

        float abortFade(long nowMs) {
            if (abortStartMs < 0L) {
                return 1.0F;
            }
            return MagCheckTimelineMath.evaluateAbortFade(nowMs - abortStartMs, ABORT_FADE_MS);
        }

        void beginAbort(long nowMs, boolean blendToRest) {
            if (abortStartMs >= 0L) {
                return;
            }
            abortStartMs = nowMs;
            if (blendToRest && controller != null && trackIndex >= 0) {
                try {
                    controller.runAnimation(
                            trackIndex,
                            synthesized.blendOutAnimationName(),
                            ObjectAnimation.PlayType.PLAY_ONCE_STOP,
                            ABORT_TRANSITION_S
                    );
                } catch (RuntimeException ignored) {
                }
            }
            if (MagCheckConfig.enableThirdPersonSync) {
                MagCheckNetwork.sendToServer(false, durationMs, extendedMagLevel);
            }
        }
    }

    // =========================================================================
    // Registration & Lifecycle
    // =========================================================================

    public static synchronized void registerClientEvents() {
        if (clientEventsRegistered) {
            return;
        }
        clientEventsRegistered = true;
        MinecraftForge.EVENT_BUS.addListener(MagCheckClientRuntime::onClientTick);
        MinecraftForge.EVENT_BUS.addListener(MagCheckClientRuntime::onRenderTick);
        MinecraftForge.EVENT_BUS.addListener(MagCheckClientRuntime::onKeyInput);
        MinecraftForge.EVENT_BUS.addListener(MagCheckClientRuntime::onMouseInput);
        MinecraftForge.EVENT_BUS.addListener(MagCheckClientRuntime::onLoggingOut);
        MinecraftForge.EVENT_BUS.addListener(MagCheckClientRuntime::onLevelUnload);
    }

    public static void onRegisterReloadListeners(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener((ResourceManagerReloadListener) rm -> {
            MagCheckAnimationSynthesizer.clearCache();
            profileRegistry = MagCheckProfileRegistry.loadBundled();
        });
    }

    public static void resetAll() {
        INPUT_SM.reset();
        activeLocal = null;
        reloadCancelSentUntilMs = 0L;
        REMOTE_CHECKS.clear();
    }

    public static void onRemoteMagCheckBroadcast(int entityId, boolean start, int durationMs, int extendedMagLevel) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && mc.player.getId() == entityId) {
            return;
        }
        if (!start) {
            REMOTE_CHECKS.remove(entityId);
            return;
        }
        REMOTE_CHECKS.put(entityId, new RemoteMagCheck(System.currentTimeMillis(), durationMs, extendedMagLevel));
    }

    public static boolean isRemoteMagCheckActive(int entityId) {
        RemoteMagCheck r = REMOTE_CHECKS.get(entityId);
        if (r == null) {
            return false;
        }
        if (r.isExpired(System.currentTimeMillis())) {
            REMOTE_CHECKS.remove(entityId);
            return false;
        }
        return true;
    }

    // =========================================================================
    // Public Runtime Queries (for MagCheckHudOverlay & AttachmentCalibrationClient)
    // =========================================================================

    public static boolean isLocalMagCheckActive() {
        ActiveMagCheck cur = activeLocal;
        if (cur == null) {
            return false;
        }
        long nowMs = System.currentTimeMillis();
        if (cur.isFinished(nowMs)) {
            activeLocal = null;
            return false;
        }
        return true;
    }

    /**
     * Called from {@link com.katuria.taczopt.mixin.magcheck.LocalPlayerShootInterruptMixin} when
     * the player presses Shoot.
     *
     * @return {@code true} to block firing (when {@code interruptCheckOnShoot == false} and a
     * non-aborting Magazine Check is active), or {@code false} to allow firing (smoothly aborting
     * the Magazine Check immediately when {@code interruptCheckOnShoot == true}).
     */
    public static boolean handleShootAttemptDuringMagCheck() {
        ActiveMagCheck cur = activeLocal;
        if (cur == null) {
            return false;
        }
        long nowMs = System.currentTimeMillis();
        if (cur.isFinished(nowMs)) {
            activeLocal = null;
            return false;
        }
        boolean aborting = cur.abortStartMs >= 0L;
        if (ShootInterruptPolicy.shouldBlockShootDuringMagCheck(true, aborting, MagCheckConfig.interruptCheckOnShoot)) {
            return true;
        }
        if (!aborting && MagCheckConfig.interruptCheckOnShoot) {
            cur.beginAbort(nowMs, true);
        }
        return false;
    }

    /**
     * Returns {@code true} during the brief client grace window right after sending
     * {@link ClientMessagePlayerCancelReload} so the very first shot in the same tick passes
     * {@code LocalPlayerShoot.preCheck}'s synced {@code isReloading()} check.
     */
    public static boolean isReloadCancelJustSent() {
        return System.currentTimeMillis() <= reloadCancelSentUntilMs;
    }

    /**
     * Called at HEAD of {@code LocalPlayerShoot.shoot()} when {@code interruptReloadOnShoot} is
     * enabled. Cancels an active reload on both client and server ONLY when the gun currently holds
     * at least one fireable round (zero ammo loss or duplication).
     */
    public static void tryInterruptReloadForShoot(
            @Nullable LocalPlayer player,
            @Nullable LocalPlayerDataHolder data
    ) {
        if (!MagCheckConfig.interruptReloadOnShoot || player == null || data == null) {
            return;
        }
        // Prevent full-auto shots #2..N during the 180ms pre-sync grace window from re-sending
        // cancel packets or cutting off shot #1's gunshot audio via stopPlayGunSound().
        if (isReloadCancelJustSent()) {
            return;
        }
        IGunOperator gunOp = IGunOperator.fromLivingEntity(player);
        if (gunOp == null) {
            return;
        }
        ReloadState rs = gunOp.getSynReloadState();
        boolean synReloading = rs != null && rs.getStateType() != null && rs.getStateType().isReloading();
        if (!synReloading && !data.clientReloadStarting) {
            return;
        }
        ItemStack stack = player.getMainHandItem();
        if (!ShootInterruptPolicy.hasFireableRound(stack)) {
            return;
        }

        // 1. Send vanilla TaCZ ClientMessagePlayerCancelReload (strict TCP FIFO before shoot packet!)
        try {
            NetworkHandler.CHANNEL.sendToServer(new ClientMessagePlayerCancelReload());
        } catch (RuntimeException ignored) {
        }

        // 2. Clear client reload lock & grant short grace window for first shot before server sync arrives
        data.clientReloadStarting = false;
        data.clientStateLock = false;
        data.lockedCondition = null;
        reloadCancelSentUntilMs = System.currentTimeMillis() + 180L;

        // 3. Stop reload sound & smoothly transition client gun animation back out of reload
        try {
            SoundPlayManager.stopPlayGunSound();
        } catch (RuntimeException | LinkageError ignored) {
        }
        try {
            TimelessAPI.getGunDisplay(stack).ifPresent(display -> {
                LuaAnimationStateMachine<GunAnimationStateContext> sm = display.getAnimationStateMachine();
                if (sm == null) {
                    return;
                }
                sm.trigger("cancel_reload");
                AnimationController ctrl = sm.getAnimationController();
                GunAnimationStateContext ctx = sm.getContext();
                if (ctrl != null && ctx != null) {
                    int mainTrack = resolveMainTrackIndex(ctx);
                    if (mainTrack >= 0) {
                        if (ctrl.containPrototype("static_idle")) {
                            ctrl.runAnimation(mainTrack, "static_idle", ObjectAnimation.PlayType.PLAY_ONCE_STOP, 0.09F);
                        } else {
                            ctrl.removeAnimation(mainTrack);
                        }
                    }
                }
            });
        } catch (RuntimeException | LinkageError ignored) {
        }
    }

    /**
     * Smooth {@code [0, 1]} blend weight so foregrip rail left-hand follow attenuates cleanly
     * during active mag-check (zero attenuation needed for {@link CheckMode#WORKSPACE_TILT} where
     * the left hand stays on the forend).
     */
    public static float getLocalBlendWeight() {
        ActiveMagCheck cur = activeLocal;
        if (cur == null) {
            return 0.0F;
        }
        if (cur.synthesized.resolvedCheckMode() == CheckMode.WORKSPACE_TILT) {
            return 0.0F;
        }
        long nowMs = System.currentTimeMillis();
        if (cur.isFinished(nowMs)) {
            activeLocal = null;
            return 0.0F;
        }
        float p = MagCheckTimelineMath.clamp01(cur.rawProgress(nowMs));
        float envIn = MagCheckTimelineMath.smootherstep(p / 0.08F);
        float envOut = 1.0F - MagCheckTimelineMath.smootherstep((p - 0.90F) / 0.10F);
        return MagCheckTimelineMath.clamp01(Math.min(envIn, envOut) * cur.abortFade(nowMs));
    }

    public static MagCheckHudSnapshot getHudSnapshot() {
        ActiveMagCheck cur = activeLocal;
        if (cur == null) {
            return MagCheckHudSnapshot.INACTIVE;
        }
        long nowMs = System.currentTimeMillis();
        if (cur.isFinished(nowMs)) {
            activeLocal = null;
            return MagCheckHudSnapshot.INACTIVE;
        }
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null) {
            return MagCheckHudSnapshot.INACTIVE;
        }
        ItemStack stack = player.getMainHandItem();
        IGun iGun = IGun.getIGunOrNull(stack);
        if (iGun == null) {
            return MagCheckHudSnapshot.INACTIVE;
        }

        int ammoInMag = Math.max(0, iGun.getCurrentAmmoCount(stack));
        boolean bulletInBarrel = !cur.openBolt && iGun.hasBulletInBarrel(stack);
        float progress = MagCheckTimelineMath.clamp01(cur.rawProgress(nowMs));
        float abortFade = cur.abortFade(nowMs);

        MagCheckPhase phase;
        if (cur.abortStartMs >= 0L) {
            phase = MagCheckPhase.ABORTING;
        } else if (progress < cur.synthesized.extractEndNorm()) {
            phase = MagCheckPhase.EXTRACT;
        } else if (progress < cur.synthesized.inspectEndNorm()) {
            phase = MagCheckPhase.INSPECT;
        } else {
            phase = MagCheckPhase.RESEAT;
        }

        boolean anchorFresh = cur.anchorValid && (nowMs - cur.anchorUpdatedMs) <= ANCHOR_STALE_MS;
        return new MagCheckHudSnapshot(
                true,
                phase,
                progress,
                abortFade,
                ammoInMag,
                cur.maxMagCapacity,
                bulletInBarrel,
                cur.extendedMagLevel,
                cur.gunId,
                cur.profile.familyId(),
                anchorFresh,
                anchorFresh ? cur.anchorNormX : 0.5F,
                anchorFresh ? cur.anchorNormY : 0.5F
        );
    }

    // =========================================================================
    // Tap-R Reload vs Hold-R Mag-Check Interception
    // =========================================================================

    public static boolean onInterceptReloadKeyPress() {
        if (bypassReloadIntercept || !MagCheckConfig.enabled) {
            return false;
        }
        if (!InputExtraCheck.isInGame()) {
            return false;
        }
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || player.isSpectator()) {
            return false;
        }
        ActiveMagCheck existing = activeLocal;
        if (existing != null && existing.abortStartMs < 0L) {
            existing.beginAbort(System.currentTimeMillis(), false);
            INPUT_SM.reset();
            return false;
        }

        boolean canDefer = canStartMagCheckNow(mc, player);
        MagCheckInputStateMachine.Action action = INPUT_SM.onKeyPress(
                System.currentTimeMillis(),
                MagCheckConfig.enabled,
                canDefer
        );
        return action == MagCheckInputStateMachine.Action.DEFER;
    }

    private static void onKeyInput(InputEvent.Key event) {
        if (!INPUT_SM.isPressed()) {
            return;
        }
        if (event.getAction() == InputConstants.RELEASE) {
            InputConstants.Key key = InputConstants.getKey(event.getKey(), event.getScanCode());
            if (ReloadKey.RELOAD_KEY.isActiveAndMatches(key) || ReloadKey.RELOAD_KEY.getKey().equals(key)) {
                handleReloadKeyRelease();
            }
        }
    }

    private static void onMouseInput(InputEvent.MouseButton.Post event) {
        if (!INPUT_SM.isPressed()) {
            return;
        }
        if (event.getAction() == InputConstants.RELEASE) {
            InputConstants.Key key = InputConstants.Type.MOUSE.getOrCreate(event.getButton());
            if (ReloadKey.RELOAD_KEY.isActiveAndMatches(key) || ReloadKey.RELOAD_KEY.getKey().equals(key)) {
                handleReloadKeyRelease();
            }
        }
    }

    private static void handleReloadKeyRelease() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        boolean canStart = player != null && canStartMagCheckNow(mc, player);
        MagCheckInputStateMachine.Action action = INPUT_SM.onKeyRelease(
                System.currentTimeMillis(),
                MagCheckConfig.holdThresholdMs,
                canStart
        );
        executeInputAction(mc, player, action);
    }

    private static void executeInputAction(
            Minecraft mc,
            @Nullable LocalPlayer player,
            MagCheckInputStateMachine.Action action
    ) {
        if (player == null || action == MagCheckInputStateMachine.Action.NONE || action == MagCheckInputStateMachine.Action.DEFER) {
            return;
        }
        if (action == MagCheckInputStateMachine.Action.TRIGGER_RELOAD) {
            triggerStockReload();
        } else if (action == MagCheckInputStateMachine.Action.START_MAG_CHECK) {
            tryStartLocalMagCheck(mc, player);
        }
    }

    private static void triggerStockReload() {
        bypassReloadIntercept = true;
        try {
            ReloadKey.onReloadPress();
        } finally {
            bypassReloadIntercept = false;
        }
    }

    // =========================================================================
    // Tick Loop, Frame-Locked Audio Cues & Interruption
    // =========================================================================

    private static void onRenderTick(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.START) {
            return;
        }
        ActiveMagCheck cur = activeLocal;
        if (cur == null || cur.abortStartMs >= 0L) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) {
            return;
        }
        long nowMs = System.currentTimeMillis();
        if (!cur.isFinished(nowMs)) {
            tickAudioCues(player, cur, nowMs);
        }
    }

    private static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        long nowMs = System.currentTimeMillis();

        if (!MagCheckConfig.enabled || player == null || mc.level == null) {
            INPUT_SM.reset();
            if (activeLocal != null) {
                activeLocal.beginAbort(nowMs, true);
                activeLocal = null;
            }
            return;
        }

        // 1. Advance Tap-vs-Hold input state machine
        if (INPUT_SM.isPressed()) {
            if (mc.screen != null) {
                INPUT_SM.reset();
            } else {
                boolean keyDown = ReloadKey.RELOAD_KEY.isDown();
                boolean canStart = canStartMagCheckNow(mc, player);
                MagCheckInputStateMachine.Action action = INPUT_SM.onTick(
                        nowMs,
                        keyDown,
                        MagCheckConfig.holdThresholdMs,
                        canStart
                );
                executeInputAction(mc, player, action);
            }
        }

        // 2. Update active local magazine check (interrupts, completion)
        ActiveMagCheck cur = activeLocal;
        if (cur != null) {
            if (cur.isFinished(nowMs)) {
                activeLocal = null;
            } else if (cur.abortStartMs < 0L) {
                ItemStack mainHand = player.getMainHandItem();
                if (player.getInventory().selected != cur.hotbarSlot || IGun.getIGunOrNull(mainHand) == null) {
                    cur.beginAbort(nowMs, false);
                } else {
                    MagCheckSuppressionEvaluator.Context ctx = buildSuppressionContext(mc, player, true);
                    MagCheckSuppressionEvaluator.Reason reason = MagCheckSuppressionEvaluator.evaluate(ctx);
                    if (reason != MagCheckSuppressionEvaluator.Reason.NONE) {
                        boolean needsRestBlend = reason != MagCheckSuppressionEvaluator.Reason.RELOADING_OR_BOLTING
                                && reason != MagCheckSuppressionEvaluator.Reason.DRAWING_WEAPON
                                && reason != MagCheckSuppressionEvaluator.Reason.MELEE_ACTIVE;
                        cur.beginAbort(nowMs, needsRestBlend);
                    } else {
                        tickAudioCues(player, cur, nowMs);
                    }
                }
            }
        }

        if (!REMOTE_CHECKS.isEmpty()) {
            REMOTE_CHECKS.entrySet().removeIf(e -> e.getValue().isExpired(nowMs));
        }
    }

    private static void tickAudioCues(LocalPlayer player, ActiveMagCheck cur, long nowMs) {
        if (!MagCheckConfig.enableAudioCues) {
            return;
        }
        float progress = MagCheckTimelineMath.clamp01(cur.rawProgress(nowMs));
        MagCheckAnimationSynthesizer.SynthesizedMagCheck syn = cur.synthesized;
        CheckMode mode = syn.resolvedCheckMode();

        // 1. Subtle cloth / weapon raise handling cue (~4-5%)
        if (!cur.clothSoundPlayed && syn.clothSoundNorm() >= 0.0F && progress >= syn.clothSoundNorm()) {
            cur.clothSoundPlayed = true;
            float vol = (mode == CheckMode.WORKSPACE_TILT) ? 0.55F : 0.40F;
            if (syn.clothSound() != null) {
                tryPlayTaczSound(player, syn.clothSound(), vol, 1.0F);
            } else if (mode == CheckMode.WORKSPACE_TILT) {
                tryPlayTaczSound(player, FALLBACK_P90_RAISE, vol, 1.0F);
            }
        }

        // 2. Primary out cue (mag unlatch or LMG top-cover open; skipped on P90 workspace tilt)
        if (!cur.primaryOutSoundPlayed && syn.primaryOutSoundNorm() >= 0.0F && progress >= syn.primaryOutSoundNorm()) {
            cur.primaryOutSoundPlayed = true;
            playPrimaryCue(player, cur.profile.familyId(), mode, syn.primaryOutSound(), true);
        }

        // 3. Primary in cue (mag palm-slap, LMG cover slam, or P90 subtle polymer pat)
        if (!cur.primaryInSoundPlayed && syn.primaryInSoundNorm() >= 0.0F && progress >= syn.primaryInSoundNorm()) {
            cur.primaryInSoundPlayed = true;
            playPrimaryCue(player, cur.profile.familyId(), mode, syn.primaryInSound(), false);
        }
    }

    private static void playPrimaryCue(
            LocalPlayer player,
            String familyId,
            CheckMode mode,
            @Nullable ResourceLocation gunOwnCue,
            boolean isOut
    ) {
        float vol;
        if (mode == CheckMode.WORKSPACE_TILT) {
            vol = 0.45F;
        } else {
            vol = isOut ? 0.88F : 0.92F;
        }

        // 1. Gun's own verified OGG cue (checked for non-null return from SoundPlayManager!)
        if (tryPlayTaczSound(player, gunOwnCue, vol, 1.0F)) {
            return;
        }

        // 2. Family-matched verified TaCZ default-pack OGG fallback (#80 & #83)
        ResourceLocation familyFallback = resolveFamilyFallbackSound(familyId, mode, isOut);
        if (tryPlayTaczSound(player, familyFallback, vol, 1.0F)) {
            return;
        }

        // 3. Universal TaCZ inspect fallback (M4A1)
        ResourceLocation universalFallback = isOut ? FALLBACK_M4_OUT : FALLBACK_M4_IN;
        if (tryPlayTaczSound(player, universalFallback, vol, 1.0F)) {
            return;
        }

        // 4. Last-resort subtle vanilla mechanical click only if all TaCZ sound assets are missing
        if (mode != CheckMode.WORKSPACE_TILT) {
            try {
                player.level().playLocalSound(
                        player.getX(),
                        player.getEyeY(),
                        player.getZ(),
                        isOut ? SoundEvents.IRON_TRAPDOOR_OPEN : SoundEvents.IRON_TRAPDOOR_CLOSE,
                        SoundSource.PLAYERS,
                        0.22F,
                        isOut ? 1.55F : 1.75F,
                        false
                );
            } catch (RuntimeException ignored) {
            }
        }
    }

    private static boolean tryPlayTaczSound(
            LocalPlayer player,
            @Nullable ResourceLocation soundId,
            float volume,
            float pitch
    ) {
        if (soundId == null) {
            return false;
        }
        try {
            // CRITICAL FIX (#80): SoundPlayManager.playAnimationSound returns null (does NOT throw!) when missing!
            return SoundPlayManager.playAnimationSound(player, soundId, volume, pitch, 16) != null;
        } catch (RuntimeException | LinkageError ignored) {
            return false;
        }
    }

    private static ResourceLocation resolveFamilyFallbackSound(String familyId, CheckMode mode, boolean isOut) {
        if (mode == CheckMode.TOP_COVER_PEEK) {
            return isOut ? FALLBACK_COVER_OPEN : FALLBACK_COVER_CLOSE;
        }
        if (mode == CheckMode.WORKSPACE_TILT) {
            return isOut ? FALLBACK_P90_RAISE : FALLBACK_P90_TAP;
        }
        String fam = familyId == null ? "" : familyId.toLowerCase(Locale.ROOT);
        return switch (fam) {
            case "ak_rock", "lmg_mag", "shotgun_mag" -> isOut ? FALLBACK_AK_OUT : FALLBACK_AK_IN;
            case "smg_stick", "p90_top" -> isOut ? FALLBACK_SMG_OUT : FALLBACK_SMG_IN;
            case "pistol_grip" -> isOut ? FALLBACK_PISTOL_OUT : FALLBACK_PISTOL_IN;
            case "battle_rifle" -> isOut ? FALLBACK_BR_OUT : FALLBACK_BR_IN;
            case "sniper_bolt" -> isOut ? FALLBACK_SNIPER_OUT : FALLBACK_SNIPER_IN;
            case "lmg_box" -> isOut ? FALLBACK_LMG_OUT : FALLBACK_LMG_IN;
            default -> isOut ? FALLBACK_M4_OUT : FALLBACK_M4_IN;
        };
    }

    // =========================================================================
    // Starting Local Magazine Check
    // =========================================================================

    private static void tryStartLocalMagCheck(Minecraft mc, LocalPlayer player) {
        ItemStack stack = player.getMainHandItem();
        IGun iGun = IGun.getIGunOrNull(stack);
        if (iGun == null || iGun.useInventoryAmmo(stack)) {
            return;
        }
        ResourceLocation gunId = iGun.getGunId(stack);
        if (gunId == null) {
            return;
        }
        Optional<CommonGunIndex> commonOpt = TimelessAPI.getCommonGunIndex(gunId);
        Optional<GunDisplayInstance> displayOpt = TimelessAPI.getGunDisplay(stack);
        if (commonOpt.isEmpty() || displayOpt.isEmpty()) {
            return;
        }

        CommonGunIndex commonIndex = commonOpt.get();
        GunData gunData = commonIndex.getGunData();
        GunDisplayInstance display = displayOpt.get();
        BedrockGunModel model = display.getGunModel();
        LuaAnimationStateMachine<GunAnimationStateContext> sm = display.getAnimationStateMachine();
        if (gunData == null || model == null || sm == null) {
            return;
        }
        AnimationController controller = sm.getAnimationController();
        GunAnimationStateContext stateCtx = sm.getContext();
        if (controller == null || stateCtx == null) {
            return;
        }

        FeedType feedType = gunData.getReloadData() != null ? gunData.getReloadData().getType() : FeedType.MANUAL;
        boolean magazineFed = feedType == FeedType.MAGAZINE && !iGun.useInventoryAmmo(stack);
        int maxCap = AttachmentDataUtils.getAmmoCountWithAttachment(stack, gunData);
        if (!magazineFed || maxCap <= 1) {
            return;
        }
        if (!MagCheckAnimationSynthesizer.isModelAndControllerEligible(model, controller)) {
            return;
        }

        int extLevel = Math.max(0, Math.min(3, AttachmentDataUtils.getMagExtendLevel(stack, gunData)));
        boolean drumLike = isDrumMagazineEquipped(iGun, stack, extLevel);
        String gunType = commonIndex.getType();
        MagCheckProfile profile = profileRegistry.resolve(
                gunId.toString(),
                gunType,
                true,
                extLevel,
                drumLike
        );
        if (profile.skip()) {
            return;
        }

        MagCheckSuppressionEvaluator.Context supCtx = buildSuppressionContext(mc, player, true);
        if (!MagCheckSuppressionEvaluator.isAllowed(supCtx)) {
            return;
        }

        ResourceLocation displayId = display.getDisplayId() != null ? display.getDisplayId() : gunId;
        MagCheckAnimationSynthesizer.SynthesizedMagCheck synthesized = MagCheckAnimationSynthesizer.getOrSynthesize(
                displayId,
                model,
                controller,
                profile,
                profileRegistry.getFamily("lmg_mag"),
                extLevel,
                MagCheckConfig.animationSpeed
        );
        if (synthesized == null) {
            return;
        }

        int trackIndex = resolveMainTrackIndex(stateCtx);
        if (trackIndex < 0) {
            return;
        }

        try {
            controller.setBlending(trackIndex, false);
            controller.runAnimation(
                    trackIndex,
                    synthesized.animationName(),
                    ObjectAnimation.PlayType.PLAY_ONCE_STOP,
                    ENTRY_TRANSITION_S
            );
        } catch (RuntimeException e) {
            return;
        }

        int durationMs = Math.max(450, Math.round(synthesized.totalDurationSec() * 1000.0F));
        boolean openBolt = gunData.getBolt() == Bolt.OPEN_BOLT;
        MagCheckProfile resolvedProfile = synthesized.resolvedProfile() != null ? synthesized.resolvedProfile() : profile;
        activeLocal = new ActiveMagCheck(
                System.currentTimeMillis(),
                durationMs,
                player.getInventory().selected,
                gunId.toString(),
                resolvedProfile,
                synthesized,
                controller,
                trackIndex,
                extLevel,
                openBolt,
                maxCap
        );

        if (MagCheckConfig.enableThirdPersonSync) {
            MagCheckNetwork.sendToServer(true, durationMs, extLevel);
        }
    }

    private static int resolveMainTrackIndex(GunAnimationStateContext ctx) {
        try {
            int track = ctx.getTrack(STATIC_TRACK_LINE, MAIN_TRACK_INDEX);
            if (track >= 0) {
                return track;
            }
        } catch (RuntimeException ignored) {
        }
        try {
            return ctx.getTrack(STATIC_TRACK_LINE, 0);
        } catch (RuntimeException ignored) {
            return -1;
        }
    }

    private static boolean canStartMagCheckNow(Minecraft mc, LocalPlayer player) {
        if (!MagCheckConfig.enabled) {
            return false;
        }
        ItemStack stack = player.getMainHandItem();
        IGun iGun = IGun.getIGunOrNull(stack);
        if (iGun == null || iGun.useInventoryAmmo(stack)) {
            return false;
        }
        ResourceLocation gunId = iGun.getGunId(stack);
        if (gunId == null) {
            return false;
        }
        CommonGunIndex common = TimelessAPI.getCommonGunIndex(gunId).orElse(null);
        GunDisplayInstance display = TimelessAPI.getGunDisplay(stack).orElse(null);
        if (common == null || common.getGunData() == null || display == null) {
            return false;
        }
        GunData gunData = common.getGunData();
        FeedType feedType = gunData.getReloadData() != null ? gunData.getReloadData().getType() : FeedType.MANUAL;
        if (feedType != FeedType.MAGAZINE) {
            return false;
        }
        int maxCap = AttachmentDataUtils.getAmmoCountWithAttachment(stack, gunData);
        if (maxCap <= 1) {
            return false;
        }
        int extLevel = Math.max(0, Math.min(3, AttachmentDataUtils.getMagExtendLevel(stack, gunData)));
        MagCheckProfile profile = profileRegistry.resolve(
                gunId.toString(),
                common.getType(),
                true,
                extLevel,
                isDrumMagazineEquipped(iGun, stack, extLevel)
        );
        if (profile.skip()) {
            return false;
        }
        BedrockGunModel model = display.getGunModel();
        LuaAnimationStateMachine<GunAnimationStateContext> sm = display.getAnimationStateMachine();
        if (model == null || sm == null || !MagCheckAnimationSynthesizer.isModelAndControllerEligible(model, sm.getAnimationController())) {
            return false;
        }
        return MagCheckSuppressionEvaluator.isAllowed(buildSuppressionContext(mc, player, true));
    }

    private static boolean isDrumMagazineEquipped(IGun iGun, ItemStack stack, int extLevel) {
        try {
            ResourceLocation magId = iGun.getAttachmentId(stack, AttachmentType.EXTENDED_MAG);
            if (magId != null) {
                String path = magId.getPath().toLowerCase(Locale.ROOT);
                if (path.contains("drum") || path.contains("100") || path.contains("beta") || path.contains("c_mag")) {
                    return true;
                }
            }
        } catch (RuntimeException | LinkageError ignored) {
        }
        return false;
    }

    // =========================================================================
    // Single-Magazine Visibility Guard (1P + 3P) & 3D -> 2D Anchor Projection
    // =========================================================================

    /**
     * Enforces single-magazine visibility across BOTH first-person and third-person
     * ({@code tacz_first_to_third}) renders whenever a local mag-check is active (#81 BUG #3).
     */
    public static void enforceSingleMagazineVisibility(@Nullable BedrockGunModel model) {
        if (model == null || !isLocalMagCheckActive()) {
            return;
        }
        try {
            BedrockPart additionalMag = model.getAdditionalMagazineNode();
            if (additionalMag != null) {
                additionalMag.visible = false;
            }
        } catch (RuntimeException | LinkageError ignored) {
        }
    }

    public static void captureFirstPersonMagazineAnchor(
            BedrockGunModel model,
            @Nullable ItemStack gunItem,
            PoseStack gunPoseStack
    ) {
        ActiveMagCheck cur = activeLocal;
        if (cur == null || model == null || gunPoseStack == null) {
            return;
        }
        long nowMs = System.currentTimeMillis();
        if (cur.isFinished(nowMs)) {
            return;
        }

        BedrockPart target = null;
        if (cur.synthesized.anchorMagPartName() != null) {
            target = model.getNode(cur.synthesized.anchorMagPartName());
        }
        if (target == null && cur.synthesized.primaryMagBoneName() != null) {
            target = model.getNode(cur.synthesized.primaryMagBoneName());
        }
        if (target == null) {
            target = model.getNode("magazine");
        }
        if (target == null) {
            return;
        }

        List<BedrockPart> chain = new ArrayList<>(8);
        BedrockPart node = target;
        int guard = 0;
        while (node != null && guard++ < 16) {
            chain.add(node);
            node = (node instanceof BedrockPartAccessor accessor) ? accessor.kteo$getParent() : null;
        }
        Collections.reverse(chain);

        PoseStack temp = new PoseStack();
        temp.last().pose().set(gunPoseStack.last().pose());
        for (BedrockPart part : chain) {
            part.translateAndRotateAndScale(temp);
        }

        float[] anchorOff = cur.profile.hudAnchorOffset();
        PROJ_MV.set(RenderSystem.getModelViewMatrix()).mul(temp.last().pose());
        PROJ_CLIP.set(anchorOff[0], anchorOff[1], anchorOff[2], 1.0F)
                .mul(PROJ_MV)
                .mul(RenderSystem.getProjectionMatrix());

        if (Float.isFinite(PROJ_CLIP.w) && PROJ_CLIP.w > 1.0E-4F) {
            float ndcX = PROJ_CLIP.x / PROJ_CLIP.w;
            float ndcY = PROJ_CLIP.y / PROJ_CLIP.w;
            float normX = (ndcX + 1.0F) * 0.5F;
            float normY = (1.0F - ndcY) * 0.5F;
            if (Float.isFinite(normX) && Float.isFinite(normY)
                    && normX >= -0.20F && normX <= 1.20F
                    && normY >= -0.20F && normY <= 1.20F) {
                cur.anchorNormX = Math.max(0.02F, Math.min(0.98F, normX));
                cur.anchorNormY = Math.max(0.02F, Math.min(0.98F, normY));
                cur.anchorValid = true;
                cur.anchorUpdatedMs = nowMs;
            }
        }
    }

    // =========================================================================
    // Suppression Context & Logout Cleanup
    // =========================================================================

    private static MagCheckSuppressionEvaluator.Context buildSuppressionContext(
            Minecraft mc,
            LocalPlayer player,
            boolean weaponSupported
    ) {
        ItemStack mainHand = player.getMainHandItem();
        boolean holdingGun = IGun.getIGunOrNull(mainHand) != null;

        boolean aiming = false;
        float aimProgress = 0.0F;
        boolean shooting = false;
        boolean reloading = false;
        boolean bolting = false;
        boolean meleeActive = false;
        boolean drawing = false;

        if (holdingGun) {
            try {
                IClientPlayerGunOperator clientOp = IClientPlayerGunOperator.fromLocalPlayer(player);
                if (clientOp != null) {
                    aiming = clientOp.isAim();
                    aimProgress = clientOp.getClientAimingProgress(mc.getFrameTime());
                    shooting = (MagCheckConfig.interruptCheckOnShoot && ShootKey.SHOOT_KEY.isDown())
                            || clientOp.getClientShootCoolDown() > 0L
                            || clientOp.isCharging();
                    LocalPlayerDataHolder holder = clientOp.getDataHolder();
                    if (holder != null) {
                        if (MagCheckConfig.interruptCheckOnShoot && holder.hasPendingShoot()) {
                            shooting = true;
                        }
                        if (holder.clientReloadStarting) {
                            reloading = true;
                        }
                        if (holder.isBolting) {
                            bolting = true;
                        }
                    }
                }
                IGunOperator gunOp = IGunOperator.fromLivingEntity(player);
                if (gunOp != null) {
                    ReloadState rs = gunOp.getSynReloadState();
                    if (rs != null && rs.getStateType() != null && rs.getStateType().isReloading()) {
                        reloading = true;
                    }
                    if (gunOp.getSynIsBolting()) {
                        bolting = true;
                    }
                    if (gunOp.getSynMeleeCoolDown() > 0L) {
                        meleeActive = true;
                    }
                    if (gunOp.getSynDrawCoolDown() > 0L) {
                        drawing = true;
                    }
                }
            } catch (RuntimeException | LinkageError ignored) {
            }
        }

        boolean parCoolBlocking = false;
        try {
            ParCoolCompat.Snapshot snap = ParCoolCompat.inspect(player);
            parCoolBlocking = snap.blockingAction || snap.crawling
                    || ParCoolCompat.hasBlockingParkourAnimation(player, snap);
        } catch (RuntimeException | LinkageError ignored) {
        }

        return MagCheckSuppressionEvaluator.Context.builder()
                .featureEnabled(MagCheckConfig.enabled)
                .holdingTaczGun(holdingGun)
                .weaponSupported(weaponSupported)
                .screenOpen(mc.screen != null)
                .alive(player.isAlive())
                .spectator(player.isSpectator())
                .sleeping(player.isSleeping())
                .swimmingOrFallFlying(
                        player.isSwimming()
                                || player.isFallFlying()
                                || player.isVisuallyCrawling()
                                || player.getPose() == Pose.SWIMMING
                )
                .parCoolBlockingAction(parCoolBlocking)
                .shooting(shooting)
                .aiming(aiming)
                .aimingProgress(aimProgress)
                .reloading(reloading)
                .bolting(bolting)
                .meleeActive(meleeActive)
                .drawing(drawing)
                .build();
    }

    private static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        resetAll();
    }

    private static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) {
            resetAll();
        }
    }
}
