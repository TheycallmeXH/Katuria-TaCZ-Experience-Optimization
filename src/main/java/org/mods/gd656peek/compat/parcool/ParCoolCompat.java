package org.mods.gd656peek.compat.parcool;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.loading.FMLEnvironment;

/**
 * Dedicated-server-safe, zero-hard-dependency compatibility bridge for ParCool.
 * <p>
 * Supports both <b>ParCool 4.x</b> ({@code 4.0.2.0+}: {@code common.Parkourability},
 * {@code api.action.ContinuableAction}, {@code client.animation.system.PlayerAnimator})
 * and legacy <b>ParCool 3.x</b> ({@code common.capability.Parkourability},
 * {@code common.action.Action}, {@code common.capability.Animation}) with automatic
 * version detection and zero compile-time client class references.
 */
public final class ParCoolCompat {
    /**
     * Action simple names (covering both ParCool 4.x and 3.x rosters) that take over full-body
     * movement/posture and must suppress peek/leg/brake/3P-gun-replay overrides.
     * <p>
     * Intentionally EXCLUDES {@code FastRun}, {@code SuperSprint}, {@code Crawl}, and
     * {@code ChargeJump} (handled separately so crouching charge-up and gun sprinting do not
     * falsely kill tactical legs or peek).
     */
    private static final Set<String> BLOCKING_ACTION_NAMES = Set.of(
        // Shared / 3.x names
        "Slide",
        "Dive",
        "Roll",
        "Tap",
        "Dodge",
        "HorizontalWallRun",
        "VerticalWallRun",
        "WallSlide",
        "ClingToCliff",
        "ClimbUp",
        "ClimbPoles",
        "HangDown",
        "Vault",
        "CatLeap",
        "Flipping",
        "SkyDive",
        "FastSwim",
        "BreakfallReady",
        "JumpFromBar",
        "QuickTurn",
        // ParCool 4.x renamed / new actions (continuable + instant)
        "HangOn",
        "SlideDown",
        "PoleClimb",
        "Skydive",
        "Castaway",
        "HideInBlock",
        "RideZipline",
        "Grapple",
        "Breakfall",
        "LongJump",
        "TrickJump",
        "WallJump",
        "WallRun"
    );

    private static volatile boolean initialized;
    private static boolean available;
    private static boolean isV4Api;

    // Common Parkourability / Action reflection handles
    private static Method parkourabilityGetMethod;
    private static Method parkourabilityActionsMethod;
    private static Class<?> continuableActionClass; // v4 only
    private static Method actionIsDoingMethod;

    // Client animation reflection handles (resolved strictly on Dist.CLIENT)
    private static volatile boolean clientAnimInitialized;
    private static boolean clientAnimV4Available;
    private static Class<?> abstractClientPlayerClass;
    private static Method v4PlayerAnimatorGetMethod;
    private static Method v4PlayerAnimatorIsIdleMethod;
    private static Method v4PlayerAnimatorCancelRotMethod;
    private static Method v4PlayerAnimatorGetTransformMethod;
    private static Field v4AnimationProcessorField;
    private static Field v4ProcessorAnimatorsField;
    private static Method v4EntryRegistrationMethod;
    private static Method v4RegLocationMethod;
    private static Method v4BlendingTransformationMethod;
    private static Method v4ModelTransformMapMethod;
    private static Object v4BodyPartEnum;

    // Legacy v3 client animation fallback
    private static Method v3AnimationGetMethod;
    private static Method v3AnimationHasAnimatorMethod;
    private static Field v3AnimatorField;
    private static Field v3PassiveAnimationField;
    private static Field v3FallingAnimTickField;
    private static Object v3EnableFallingAnimOption;
    private static Method v3ConfigBooleanGetMethod;

    private ParCoolCompat() {
    }

    public enum ParCoolActionBehavior {
        AUTO_PAUSE("auto_pause"),
        VISUAL_ONLY("visual_only"),
        IGNORE("ignore");

        public final String id;

        ParCoolActionBehavior(String id) {
            this.id = id;
        }

        public static ParCoolActionBehavior fromId(String raw) {
            String normalized = raw == null ? AUTO_PAUSE.id : raw.toLowerCase(Locale.ROOT);
            for (ParCoolActionBehavior value : values()) {
                if (value.id.equals(normalized)) {
                    return value;
                }
            }
            return AUTO_PAUSE;
        }

        public static boolean isValid(String raw) {
            if (raw == null) {
                return false;
            }
            String normalized = raw.toLowerCase(Locale.ROOT);
            for (ParCoolActionBehavior value : values()) {
                if (value.id.equals(normalized)) {
                    return true;
                }
            }
            return false;
        }
    }

    public enum ActionCategory {
        NONE,
        CRAWL,
        FAST_RUN,
        BLOCKING_PARKOUR
    }

    /**
     * Classification for ParCool 4.x client {@code AnimationSets} resource locations
     * (e.g. {@code parcool:fast_run}, {@code parcool:breakfall_forward}, {@code parcool:crawl}).
     */
    public enum AnimationKind {
        NONE,
        FAST_RUN,
        JUMP_CHARGING,
        CRAWL,
        BLOCKING_PARKOUR
    }

    public static final class Snapshot {
        public static final Snapshot EMPTY = new Snapshot(false, false, false, false);

        public final boolean crawling;
        public final boolean fastRunning;
        public final boolean blockingAction;
        public final boolean chargeJumping;

        public Snapshot(boolean crawling, boolean fastRunning, boolean blockingAction) {
            this(crawling, fastRunning, blockingAction, false);
        }

        public Snapshot(boolean crawling, boolean fastRunning, boolean blockingAction, boolean chargeJumping) {
            this.crawling = crawling;
            this.fastRunning = fastRunning;
            this.blockingAction = blockingAction;
            this.chargeJumping = chargeJumping;
        }
    }

    public static ActionCategory classifyActionSimpleName(String simpleName) {
        if (simpleName == null || simpleName.isEmpty()) {
            return ActionCategory.NONE;
        }
        if ("Crawl".equals(simpleName)) {
            return ActionCategory.CRAWL;
        }
        if ("FastRun".equals(simpleName) || "SuperSprint".equals(simpleName)) {
            return ActionCategory.FAST_RUN;
        }
        if (BLOCKING_ACTION_NAMES.contains(simpleName)) {
            return ActionCategory.BLOCKING_PARKOUR;
        }
        return ActionCategory.NONE;
    }

    public static boolean isChargeJumpActionName(String simpleName) {
        return "ChargeJump".equals(simpleName);
    }

    public static AnimationKind classifyLegacyAnimator(String name) {
        if (name == null || name.isEmpty()) {
            return AnimationKind.NONE;
        }
        return switch (name) {
            case "FastRunningAnimator" -> AnimationKind.FAST_RUN;
            case "JumpChargingAnimator" -> AnimationKind.JUMP_CHARGING;
            case "CrawlAnimator" -> AnimationKind.CRAWL;
            // ChargeJumpAnimator is the actual jump, not its crouching wind-up.
            default -> AnimationKind.BLOCKING_PARKOUR;
        };
    }

    public static boolean isLegacyPassiveFallingActive(
            int fallingAnimationTick,
            boolean fallingAnimationEnabled,
            boolean onGround,
            boolean flying,
            boolean fallFlying) {
        return !onGround && !flying && !fallFlying && fallingAnimationEnabled && fallingAnimationTick >= 14;
    }

    private static boolean isLegacyPassiveFalling(Player player, Object animation) {
        if (v3PassiveAnimationField == null || v3FallingAnimTickField == null) {
            return false;
        }
        try {
            Object passive = v3PassiveAnimationField.get(animation);
            if (passive == null) {
                return false;
            }
            int tick = v3FallingAnimTickField.getInt(passive);
            boolean enabled = true;
            if (v3EnableFallingAnimOption != null && v3ConfigBooleanGetMethod != null) {
                enabled = Boolean.TRUE.equals(v3ConfigBooleanGetMethod.invoke(v3EnableFallingAnimOption));
            }
            return isLegacyPassiveFallingActive(
                tick,
                enabled,
                player.onGround(),
                player.getAbilities().flying,
                player.isFallFlying()
            );
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            return false;
        }
    }

    private static AnimationKind legacyAnimation(Player player, Snapshot snapshot) {
        try {
            Object animation = v3AnimationGetMethod.invoke(null, player);
            if (animation == null) {
                return AnimationKind.NONE;
            }
            if (v3AnimatorField != null) {
                Object animator = v3AnimatorField.get(animation);
                if (animator != null) {
                    return classifyLegacyAnimator(animator.getClass().getSimpleName());
                }
                return isLegacyPassiveFalling(player, animation)
                    ? AnimationKind.BLOCKING_PARKOUR
                    : AnimationKind.NONE;
            }
            if (Boolean.TRUE.equals(v3AnimationHasAnimatorMethod.invoke(animation))) {
                if (snapshot.fastRunning) return AnimationKind.FAST_RUN;
                if (snapshot.crawling) return AnimationKind.CRAWL;
                if (player.isCrouching()) return AnimationKind.JUMP_CHARGING;
                return AnimationKind.BLOCKING_PARKOUR;
            }
            if (isLegacyPassiveFalling(player, animation)) {
                return AnimationKind.BLOCKING_PARKOUR;
            }
        } catch (ReflectiveOperationException ignored) {
        }
        return AnimationKind.NONE;
    }

    public static boolean hasLegacySprintLean(Player player, Snapshot snapshot) {
        return snapshot.fastRunning && isClientDist() && ensureClientAnimInitialized()
                && !clientAnimV4Available && legacyAnimation(player, snapshot) == AnimationKind.FAST_RUN;
    }

    /**
     * Classifies a ParCool 4.x animation {@code ResourceLocation} string (e.g. {@code "parcool:slide"})
     * into its behavioral category. Unknown non-empty ParCool animations default to
     * {@link AnimationKind#BLOCKING_PARKOUR} so future parkour additions degrade safely.
     */
    public static AnimationKind classifyAnimationId(String animationId) {
        if (animationId == null || animationId.isEmpty()) {
            return AnimationKind.NONE;
        }
        String normalized = animationId.toLowerCase(Locale.ROOT);
        int colon = normalized.indexOf(':');
        String path = colon >= 0 ? normalized.substring(colon + 1) : normalized;
        if (path.isEmpty()) {
            return AnimationKind.NONE;
        }
        if ("fast_run".equals(path) || "stride".equals(path) || "velocity_forward".equals(path)) {
            return AnimationKind.FAST_RUN;
        }
        if ("jump_charging".equals(path)) {
            return AnimationKind.JUMP_CHARGING;
        }
        if ("crawl".equals(path) || "hide_in_block_crawl".equals(path)) {
            return AnimationKind.CRAWL;
        }
        return AnimationKind.BLOCKING_PARKOUR;
    }

    /**
     * Evaluates whether a set of active ParCool animation kinds contains a blocking parkour animation
     * (excluding {@code fast_run}, {@code jump_charging}, and {@code crawl}).
     */
    public static boolean isBlockingKindForParkour(AnimationKind kind) {
        return kind == AnimationKind.BLOCKING_PARKOUR;
    }

    /**
     * Evaluates whether an animation kind takes over the full 3rd-person body rig (including {@code crawl})
     * such that {@code tacz_first_to_third} {@code GunReplay} / {@code BodyTurn} should yield to
     * vanilla hand-attached rendering so the firearm never detaches or flies away.
     */
    public static boolean isFullBodyOverrideKind(AnimationKind kind) {
        return kind == AnimationKind.BLOCKING_PARKOUR || kind == AnimationKind.CRAWL;
    }

    public static Snapshot inspect(Player player) {
        if (player == null || !ensureInitialized()) {
            return Snapshot.EMPTY;
        }
        try {
            Object parkourability = parkourabilityGetMethod.invoke(null, player);
            if (parkourability == null) {
                return Snapshot.EMPTY;
            }
            Object rawActions = parkourabilityActionsMethod.invoke(parkourability);
            if (!(rawActions instanceof Iterable<?> actions)) {
                return Snapshot.EMPTY;
            }
            boolean crawling = false;
            boolean fastRunning = false;
            boolean blocking = false;
            boolean chargeJumping = false;
            for (Object action : actions) {
                if (action == null) {
                    continue;
                }
                if (isV4Api && !continuableActionClass.isInstance(action)) {
                    // ParCool 4.x instant actions (Breakfall, LongJump, TrickJump, WallJump, WallRun)
                    // do not implement ContinuableAction.isDoing(); their active state lives in PlayerAnimator.
                    continue;
                }
                if (Boolean.TRUE.equals(actionIsDoingMethod.invoke(action))) {
                    String simpleName = action.getClass().getSimpleName();
                    if (isChargeJumpActionName(simpleName)) {
                        chargeJumping = true;
                        continue;
                    }
                    ActionCategory category = classifyActionSimpleName(simpleName);
                    if (category == ActionCategory.CRAWL) {
                        crawling = true;
                    } else if (category == ActionCategory.FAST_RUN) {
                        fastRunning = true;
                    } else if (category == ActionCategory.BLOCKING_PARKOUR) {
                        blocking = true;
                    }
                }
            }
            if (!crawling && !fastRunning && !blocking && !chargeJumping) {
                return Snapshot.EMPTY;
            }
            return new Snapshot(crawling, fastRunning, blocking, chargeJumping);
        } catch (Throwable ignored) {
            return Snapshot.EMPTY;
        }
    }

    public static boolean isFastRunning(Player player) {
        return inspect(player).fastRunning;
    }

    public static boolean isChargeJumping(Player player) {
        return inspect(player).chargeJumping;
    }

    /**
     * Returns {@code true} when ParCool is executing a genuinely blocking high-mobility parkour
     * action or animation (including ParCool 4.x instant actions such as {@code Breakfall}/Roll,
     * {@code LongJump}, {@code TrickJump}, {@code WallJump}, and {@code WallRun}).
     * <p>
     * Intentionally returns {@code false} for {@code ChargeJump} crouch-charging ({@code jump_charging}),
     * {@code FastRun}/{@code SuperSprint} ({@code fast_run}), and {@code Crawl} (handled as prone).
     */
    public static boolean isPlayingBlockingAnimation(Player player) {
        if (player == null) {
            return false;
        }
        Snapshot snapshot = inspect(player);
        if (snapshot.blockingAction) {
            return true;
        }
        return hasBlockingParkourAnimation(player, snapshot);
    }

    /**
     * Alias for {@link #hasBlockingParkourAnimation(Player, Snapshot)} for animation modules.
     */
    public static boolean hasBlockingParkourAnimation(Player player) {
        if (player == null) {
            return false;
        }
        return hasBlockingParkourAnimation(player, inspect(player));
    }

    /**
     * Alias matching external compat lookups (e.g. door interaction runtime).
     */
    public static boolean hasBlockingParCoolAnimation(Player player) {
        return hasBlockingParkourAnimation(player);
    }

    public static boolean hasBlockingParkourAnimation(Player player, Snapshot snapshot) {
        if (player == null || !isClientDist() || !ensureClientAnimInitialized()) {
            return false;
        }
        Snapshot resolved = snapshot == null ? inspect(player) : snapshot;
        if (clientAnimV4Available) {
            return inspectV4AnimatorState(player, resolved, false);
        }
        return isBlockingKindForParkour(legacyAnimation(player, resolved));
    }

    /**
     * Returns {@code true} when ParCool is driving a full-body animation (blocking parkour OR
     * {@code Crawl}) where {@code tacz_first_to_third}'s {@code GunReplay} and {@code BodyTurn}
     * must yield to vanilla hand-attached rendering so the 3rd-person firearm never detaches or flies.
     */
    public static boolean shouldSuppressFirstToThirdGunReplay(Player player) {
        if (player == null) {
            return false;
        }
        Snapshot snapshot = inspect(player);
        if (snapshot.blockingAction || snapshot.crawling) {
            return true;
        }
        if (!isClientDist() || !ensureClientAnimInitialized()) {
            return false;
        }
        if (clientAnimV4Available) {
            return inspectV4AnimatorState(player, snapshot, true);
        }
        return isFullBodyOverrideKind(legacyAnimation(player, snapshot));
    }

    /**
     * Returns {@code true} when ParCool should retain natural body yaw rotation ({@code yBodyRot})
     * instead of {@code tacz_first_to_third}'s {@code BodyTurn.begin} forcing {@code yBodyRot = yHeadRot}.
     * <p>
     * Includes blocking parkour/crawl animations AND ParCool {@code FastRun}/{@code SuperSprint} so
     * diagonal sprinting turns and banks the torso naturally (matching vanilla held items).
     */
    public static boolean shouldYieldFirstToThirdBodyTurn(Player player) {
        if (player == null) {
            return false;
        }
        Snapshot snapshot = inspect(player);
        if (snapshot.fastRunning || snapshot.blockingAction || snapshot.crawling) {
            return true;
        }
        if (!isClientDist() || !ensureClientAnimInitialized()) {
            return false;
        }
        if (clientAnimV4Available) {
            return inspectV4AnimatorState(player, snapshot, true);
        }
        AnimationKind kind = legacyAnimation(player, snapshot);
        return kind == AnimationKind.FAST_RUN || isFullBodyOverrideKind(kind);
    }

    /**
     * Computes a continuous, discontinuity-free torso bank/roll target in degrees for ParCool 3.x
     * {@code FastRunningAnimator.rotatePost} during straight and diagonal sprinting.
     * <p>
     * ParCool computes bank roll from {@code sin(headYaw - bodyYaw)}, which banks correctly when
     * steering straight sprints with the mouse ({@code headYaw} leads {@code bodyYaw}) but inverts
     * during diagonal strafing ({@code bodyYaw} turns right to {@code +45°} while {@code headYaw}
     * stays at {@code 0°}, producing a negative roll that leans the torso hard LEFT while running
     * RIGHT). Instead of a hard binary sign-flip across a threshold (which causes single-frame
     * twitching when tapping/releasing {@code A}/{@code D}), this method blends smoothly between
     * clamped mouse-steered roll and continuous lateral strafe banking via a C1 smoothstep ramp.
     */
    public static float adjustFastRunLeanRollDegrees(
            float rawRollDeg,
            float strafeInputXxa,
            double velDx,
            double velDz,
            float headYawDeg
    ) {
        float clampedRaw = Float.isFinite(rawRollDeg)
                ? Math.max(-18.0F, Math.min(18.0F, rawRollDeg))
                : 0.0F;

        double speed = Math.hypot(velDx, velDz);
        float velRightRatio = 0.0F;
        if (speed > 0.025) {
            double yawRad = Math.toRadians(headYawDeg);
            double right = -Math.cos(yawRad) * velDx - Math.sin(yawRad) * velDz;
            velRightRatio = (float) Math.max(-1.0, Math.min(1.0, right / speed));
        }

        // In Minecraft, player.xxa > 0 is LEFT (A key) and player.xxa < 0 is RIGHT (D key).
        float inputRightRatio = Float.isFinite(strafeInputXxa)
                ? Math.max(-1.0F, Math.min(1.0F, -strafeInputXxa))
                : 0.0F;

        float lateralRatio;
        if (Math.abs(inputRightRatio) > 0.01F) {
            lateralRatio = speed > 0.025
                    ? (inputRightRatio * 0.70F + velRightRatio * 0.30F)
                    : inputRightRatio;
        } else {
            lateralRatio = velRightRatio;
        }
        lateralRatio = Math.max(-1.0F, Math.min(1.0F, lateralRatio));

        // C1 smoothstep from 0.12 to 0.50 lateral ratio -> zero threshold jump or sign chatter
        float absLat = Math.abs(lateralRatio);
        float t = Math.max(0.0F, Math.min(1.0F, (absLat - 0.12F) / (0.50F - 0.12F)));
        float strafeWeight = t * t * (3.0F - 2.0F * t);

        float strafeBankDeg = Math.max(-15.5F, Math.min(15.5F, lateralRatio * 15.5F));
        float blended = clampedRaw + (strafeBankDeg - clampedRaw) * strafeWeight;
        return Math.max(-18.0F, Math.min(18.0F, blended));
    }

    /**
     * Returns {@code true} when ParCool 4.x's {@code PlayerRendererMixin.onSetupRotationsHead}
     * cancels vanilla {@code setupRotations} and applies its own {@code BODY} quaternion rotation.
     * <p>
     * When true:
     * <ul>
     *   <li>Vanilla prone -90° pitch did NOT run, so {@code tacz_first_to_third} {@code ProneCorrection}
     *       must NOT add +90° counter-pitch.</li>
     *   <li>{@code player-animation-lib}'s {@code setupRotations} {@code RETURN} body transform did NOT run,
     *       so {@code tacz_first_to_third} {@code PlayerAnimatorCompat.bodyRotation} must return {@code null}.</li>
     *   <li>KTEO's run/brake root lean should NOT stack a second pitch on top of ParCool's body transform.</li>
     * </ul>
     */
    public static boolean isCancellingSetupRotations(Player player) {
        if (player == null || player.isFallFlying() || !isClientDist() || !ensureClientAnimInitialized()) {
            return false;
        }
        if (!clientAnimV4Available || !abstractClientPlayerClass.isInstance(player)) {
            return false;
        }
        try {
            Object animator = v4PlayerAnimatorGetMethod.invoke(null, player);
            if (animator == null) {
                return false;
            }
            if (Boolean.TRUE.equals(v4PlayerAnimatorCancelRotMethod.invoke(animator))) {
                return false;
            }
            Object blending = v4PlayerAnimatorGetTransformMethod.invoke(animator);
            if (blending == null) {
                return false;
            }
            Object modelTransform = v4BlendingTransformationMethod.invoke(blending);
            if (modelTransform == null) {
                return false;
            }
            Object mapObj = v4ModelTransformMapMethod.invoke(modelTransform);
            return mapObj instanceof Map<?, ?> map && map.get(v4BodyPartEnum) != null;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean inspectV4AnimatorState(Player player, Snapshot snapshot, boolean includeCrawl) {
        if (!abstractClientPlayerClass.isInstance(player)) {
            return false;
        }
        try {
            Object animator = v4PlayerAnimatorGetMethod.invoke(null, player);
            if (animator == null) {
                return false;
            }
            if (Boolean.TRUE.equals(v4PlayerAnimatorIsIdleMethod.invoke(animator))) {
                return false;
            }
            if (v4AnimationProcessorField != null
                    && v4ProcessorAnimatorsField != null
                    && v4EntryRegistrationMethod != null
                    && v4RegLocationMethod != null) {
                Object processor = v4AnimationProcessorField.get(animator);
                if (processor != null) {
                    Object rawList = v4ProcessorAnimatorsField.get(processor);
                    if (rawList instanceof List<?> entries) {
                        for (int i = 0, n = entries.size(); i < n; i++) {
                            Object entry = entries.get(i);
                            if (entry == null) {
                                continue;
                            }
                            Object reg = v4EntryRegistrationMethod.invoke(entry);
                            if (reg == null) {
                                continue;
                            }
                            Object loc = v4RegLocationMethod.invoke(reg);
                            AnimationKind kind = classifyAnimationId(loc == null ? null : loc.toString());
                            if (includeCrawl ? isFullBodyOverrideKind(kind) : isBlockingKindForParkour(kind)) {
                                return true;
                            }
                        }
                        return false;
                    }
                }
            }
            // Safe fallback if ParCool internal field layout ever changes in a future patch
            if (includeCrawl && snapshot.crawling) {
                return true;
            }
            return !snapshot.fastRunning && !snapshot.chargeJumping && !player.isCrouching();
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean ensureInitialized() {
        if (initialized) {
            return available;
        }
        synchronized (ParCoolCompat.class) {
            if (initialized) {
                return available;
            }
            if (!isModLoaded("parcool")) {
                available = false;
                initialized = true;
                return false;
            }
            // Try ParCool 4.x API first (4.0.2.0+)
            try {
                Class<?> parkourabilityClass = Class.forName("com.alrex.parcool.common.Parkourability");
                Class<?> contClass = Class.forName("com.alrex.parcool.api.action.ContinuableAction");
                parkourabilityGetMethod = parkourabilityClass.getMethod("get", Player.class);
                parkourabilityActionsMethod = parkourabilityClass.getMethod("getActions");
                continuableActionClass = contClass;
                actionIsDoingMethod = contClass.getMethod("isDoing");
                isV4Api = true;
                available = true;
                initialized = true;
                return true;
            } catch (Throwable ignored) {
            }

            // Fallback to ParCool 3.x API
            try {
                Class<?> parkourabilityClass = Class.forName("com.alrex.parcool.common.capability.Parkourability");
                Class<?> actionClass = Class.forName("com.alrex.parcool.common.action.Action");
                parkourabilityGetMethod = parkourabilityClass.getMethod("get", Player.class);
                parkourabilityActionsMethod = parkourabilityClass.getMethod("getList");
                continuableActionClass = null;
                actionIsDoingMethod = actionClass.getMethod("isDoing");
                isV4Api = false;
                available = true;
            } catch (Throwable ignored) {
                available = false;
            }
            initialized = true;
            return available;
        }
    }

    private static boolean ensureClientAnimInitialized() {
        if (clientAnimInitialized) {
            return clientAnimV4Available || (v3AnimationGetMethod != null && v3AnimationHasAnimatorMethod != null);
        }
        synchronized (ParCoolCompat.class) {
            if (clientAnimInitialized) {
                return clientAnimV4Available || (v3AnimationGetMethod != null && v3AnimationHasAnimatorMethod != null);
            }
            if (!isClientDist() || !isModLoaded("parcool")) {
                clientAnimInitialized = true;
                return false;
            }
            // Try ParCool 4.x PlayerAnimator
            try {
                Class<?> acpClass = Class.forName("net.minecraft.client.player.AbstractClientPlayer");
                Class<?> animatorClass = Class.forName("com.alrex.parcool.client.animation.system.PlayerAnimator");
                Class<?> blendingClass = Class.forName("com.alrex.parcool.client.animation.system.BlendingModelTransform");
                Class<?> modelTransformClass = Class.forName("com.alrex.parcool.client.animation.system.ModelTransform");
                Class<?> partEnumClass = Class.forName("com.alrex.parcool.client.animation.system.AnimatableModelPart");

                abstractClientPlayerClass = acpClass;
                v4PlayerAnimatorGetMethod = animatorClass.getMethod("get", acpClass);
                v4PlayerAnimatorIsIdleMethod = animatorClass.getMethod("isIdle");
                v4PlayerAnimatorCancelRotMethod = animatorClass.getMethod("cancelPlayerModelRotation");
                v4PlayerAnimatorGetTransformMethod = animatorClass.getMethod("getCurrentTransformation");
                v4BlendingTransformationMethod = blendingClass.getMethod("transformation");
                v4ModelTransformMapMethod = modelTransformClass.getMethod("transforms");
                v4BodyPartEnum = partEnumClass.getField("BODY").get(null);

                // Optional granular active-animation-ID inspection for distinguishing fast_run / jump_charging / instant actions
                try {
                    Field procField = animatorClass.getDeclaredField("animationProcessor");
                    procField.setAccessible(true);
                    Class<?> procClass = Class.forName("com.alrex.parcool.client.animation.system.AnimationProcessor");
                    Field animsField = procClass.getDeclaredField("animators");
                    animsField.setAccessible(true);
                    Class<?> entryClass = Class.forName("com.alrex.parcool.client.animation.system.AnimationProcessor$WorkingAnimationEntry");
                    Method regMethod = entryClass.getMethod("registration");
                    regMethod.setAccessible(true);
                    Class<?> regEntryClass = Class.forName("com.alrex.parcool.client.animation.system.registration.AnimationSets$Entry");
                    Method locMethod = regEntryClass.getMethod("location");

                    v4AnimationProcessorField = procField;
                    v4ProcessorAnimatorsField = animsField;
                    v4EntryRegistrationMethod = regMethod;
                    v4RegLocationMethod = locMethod;
                } catch (Throwable ignored) {
                    v4AnimationProcessorField = null;
                    v4ProcessorAnimatorsField = null;
                    v4EntryRegistrationMethod = null;
                    v4RegLocationMethod = null;
                }

                clientAnimV4Available = true;
                clientAnimInitialized = true;
                return true;
            } catch (Throwable ignored) {
                clientAnimV4Available = false;
            }

            // Fallback to ParCool 3.x Animation capability
            try {
                Class<?> animClass = Class.forName("com.alrex.parcool.common.capability.Animation");
                v3AnimationGetMethod = animClass.getMethod("get", Player.class);
                v3AnimationHasAnimatorMethod = animClass.getMethod("hasAnimator");
                try {
                    Field animator = animClass.getDeclaredField("animator");
                    if (animator.trySetAccessible()) {
                        v3AnimatorField = animator;
                    }
                } catch (NoSuchFieldException | SecurityException ignored) {
                    // Older releases without this field use the action snapshot.
                }
                try {
                    Field passiveField = animClass.getDeclaredField("passiveAnimation");
                    Class<?> passiveClass = Class.forName("com.alrex.parcool.client.animation.PassiveCustomAnimation");
                    Field fallingTickField = passiveClass.getDeclaredField("fallingAnimationTick");
                    if (passiveField.trySetAccessible() && fallingTickField.trySetAccessible()) {
                        v3PassiveAnimationField = passiveField;
                        v3FallingAnimTickField = fallingTickField;
                    }
                    try {
                        Class<?> boolConfigClass = Class.forName("com.alrex.parcool.config.ParCoolConfig$Client$Booleans");
                        v3EnableFallingAnimOption = boolConfigClass.getField("EnableFallingAnimation").get(null);
                        v3ConfigBooleanGetMethod = boolConfigClass.getMethod("get");
                    } catch (Throwable ignored) {
                        v3EnableFallingAnimOption = null;
                        v3ConfigBooleanGetMethod = null;
                    }
                } catch (Throwable ignored) {
                    v3PassiveAnimationField = null;
                    v3FallingAnimTickField = null;
                }
            } catch (Throwable ignored) {
                v3AnimationGetMethod = null;
                v3AnimationHasAnimatorMethod = null;
            }
            clientAnimInitialized = true;
            return v3AnimationGetMethod != null && v3AnimationHasAnimatorMethod != null;
        }
    }

    private static boolean isClientDist() {
        try {
            return FMLEnvironment.dist != null && FMLEnvironment.dist.isClient();
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean isModLoaded(String modId) {
        try {
            ModList modList = ModList.get();
            return modList != null && modList.isLoaded(modId);
        } catch (Throwable ignored) {
            return false;
        }
    }
}
