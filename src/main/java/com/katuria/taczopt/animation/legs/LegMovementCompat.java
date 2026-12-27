package com.katuria.taczopt.animation.legs;

import com.mojang.logging.LogUtils;
import com.tacz.guns.config.sync.SyncConfig;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Method;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.fml.ModList;
import org.mods.gd656peek.compat.other.ExternalModCompat;
import org.mods.gd656peek.compat.parcool.ParCoolCompat;
import org.mods.gd656peek.compat.tacz.TaczCompat;
import org.slf4j.Logger;

/**
 * Zero-hard-dependency, zero-per-frame-allocation compatibility bridge for 8-way leg movement
 * and tactical running brake.
 * <p>
 * Handles safe interop with:
 * <ul>
 *   <li>TaCZ ({@code IGun.getIGunOrNull}, {@code AnimationRenderContext.isFirstPersonHand}, crawl/ADS state)</li>
 *   <li>TaCZ-Tweaks (sliding suppression)</li>
 *   <li>ParCool 4.x &amp; 3.x (via {@link ParCoolCompat} — allows {@code ChargeJump} crouch-charging and
 *       optional {@code FastRun}/{@code SuperSprint} gun-sprinting while yielding to all blocking parkour
 *       and instant-action animations)</li>
 *   <li>player-animation-lib ({@code IBendHelper.bend(part, null)} on {@code leftLeg}, {@code rightLeg},
 *       {@code leftPants}, AND {@code rightPants} — preserves torso/head/arms)</li>
 *   <li>FirstPersonModel ({@code FirstPersonAPI.isRenderingPlayer}) &amp; FirstBody</li>
 *   <li>VentureCraft Gliders (gliding suppression)</li>
 *   <li>Legacy Tacz-Animation-Additions ({@code locknar_doorkick}) co-install double-transform guard</li>
 * </ul>
 */
public final class LegMovementCompat {
    private static final Logger LOGGER = LogUtils.getLogger();

    private static volatile boolean initialized;
    private static boolean legacyTaaLoaded;
    private static KeyMapping taczCrawl, advancedCrawl, parcoolCrawl;
    private static KeyMapping[] knownKeys;
    private static volatile UUID advancedCrawlOwner;

    private static MethodHandle taczGetIGunOrNull;
    private static MethodHandle taczIsFirstPersonHand;
    private static MethodHandle playerAnimUnbend;
    private static MethodHandle firstPersonIsRenderingBody;

    private LegMovementCompat() {
    }

    /** ParCool 3 cancels setupAnim during charge and rewrites all four limbs during crawl. */
    public static void registerLegacyPoseCompat() {
        if (isLegacyTaaLoaded()) {
            return;
        }
        if (!isModLoaded("parcool")) return;
        registerCrawlGuard();
        try {
            Class<? extends Event> info = Class.forName(
                    "com.alrex.parcool.api.unstable.animation.ParCoolAnimationInfoEvent").asSubclass(Event.class);
            Method getAnimator = info.getMethod("getAnimator");
            Method getPlayer = info.getMethod("getPlayer");
            Method getOption = info.getMethod("getOption");
            Method cancel = getOption.getReturnType().getMethod("cancelAnimation");
            var ctx = new LegMovementKinematics.ContextFlags();
            var tuning = LegMovementKinematics.Tuning.defaults();
            MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, info, event -> {
                if (!LegMovementConfig.enabled) {
                    return;
                }
                try {
                    Object animator = getAnimator.invoke(event);
                    if (animator == null) {
                        return;
                    }
                    var kind = ParCoolCompat.classifyLegacyAnimator(animator.getClass().getSimpleName());
                    if (kind != ParCoolCompat.AnimationKind.JUMP_CHARGING && kind != ParCoolCompat.AnimationKind.CRAWL) {
                        return;
                    }
                    if (getPlayer.invoke(event) instanceof AbstractClientPlayer player) {
                        captureContext(player, ctx);
                        LegMovementConfig.syncInto(tuning);
                        boolean defer = kind == ParCoolCompat.AnimationKind.CRAWL
                                ? ctx.holdingGun && LegMovementKinematics.allowCrawl(ctx, tuning)
                                : ctx.crouching && LegMovementKinematics.isContextAllowed(ctx, tuning);
                        if (defer) {
                            cancel.invoke(getOption.invoke(event));
                        }
                    }
                } catch (ReflectiveOperationException ex) {
                    LOGGER.debug("Could not defer ParCool pose", ex);
                }
            });
        } catch (ClassNotFoundException ignored) {
            // ParCool 4 uses a different animation system.
        } catch (ReflectiveOperationException | ClassCastException ex) {
            LOGGER.warn("Unsupported ParCool animation event API", ex);
        }
    }

    // Forge can append mod key bindings after client setup. Read them only from the client thread.
    private static void resolveCrawlKeys() {
        KeyMapping[] keys = Minecraft.getInstance().options.keyMappings;
        if (keys == knownKeys) return;
        knownKeys = keys;
        taczCrawl = advancedCrawl = parcoolCrawl = null;
        for (KeyMapping key : keys) {
            switch (key.getName()) {
                case "key.tacz.crawl.desc" -> taczCrawl = key;
                case "key.vpbadvanced.crawl" -> advancedCrawl = key;
                case "key.parcool.Crawl" -> parcoolCrawl = key;
            }
        }
    }

    public static boolean allowAdvancedCrawl(net.minecraft.world.entity.player.Player player) {
        if (!player.level().isClientSide) {
            // Integrated server: never apply the host's keyboard state to a LAN guest.
            return player.getUUID().equals(advancedCrawlOwner);
        }
        if (player != Minecraft.getInstance().player) return false;
        resolveCrawlKeys();
        boolean allowed = !sharesGunCrawl(advancedCrawl);
        advancedCrawlOwner = allowed ? player.getUUID() : null;
        return allowed;
    }

    private static boolean sharesGunCrawl(KeyMapping other) {
        if (!LegMovementConfig.enabled || isLegacyTaaLoaded() || taczCrawl == null || other == null
                || taczCrawl.isUnbound() || !taczCrawl.getKey().equals(other.getKey())) return false;
        var player = Minecraft.getInstance().player;
        if (player == null || !isHoldingTaczGun(player)) return false;
        try {
            return SyncConfig.ENABLE_CRAWL != null && SyncConfig.ENABLE_CRAWL.get();
        } catch (IllegalStateException | LinkageError unavailable) {
            return false;
        }
    }

    private static void registerCrawlGuard() {
        try {
            Class<? extends Event> start = Class.forName(
                    "com.alrex.parcool.api.unstable.action.ParCoolActionEvent$TryToStartEvent").asSubclass(Event.class);
            Method getAction = start.getMethod("getAction");
            Method getPlayer = start.getMethod("getPlayer");
            MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, start, event -> {
                try {
                    Object action = getAction.invoke(event);
                    if (action != null && "Crawl".equals(action.getClass().getSimpleName())
                            && getPlayer.invoke(event) == Minecraft.getInstance().player && event.isCancelable()) {
                        resolveCrawlKeys();
                        if (sharesGunCrawl(parcoolCrawl)) event.setCanceled(true);
                    }
                } catch (ReflectiveOperationException ex) {
                    LOGGER.debug("Could not inspect ParCool crawl input", ex);
                }
            });
        } catch (ClassNotFoundException ignored) {
            // The legacy action API is not present on ParCool 4.
        } catch (ReflectiveOperationException | ClassCastException ex) {
            LOGGER.warn("Unsupported ParCool action event API", ex);
        }
    }

    private static void ensureInitialized() {
        if (initialized) {
            return;
        }
        synchronized (LegMovementCompat.class) {
            if (initialized) {
                return;
            }
            initHandles();
            initialized = true;
        }
    }

    private static void initHandles() {
        MethodHandles.Lookup lookup = MethodHandles.publicLookup();
        ClassLoader cl = LegMovementCompat.class.getClassLoader();

        legacyTaaLoaded = isModLoaded("locknar_doorkick");
        if (legacyTaaLoaded) {
            LOGGER.warn(
                    "Detected Tacz-Animation-Additions (locknar_doorkick) alongside KTEO. "
                            + "Yielding KTEO 8-way leg movement & run-brake to prevent double transforms; "
                            + "remove Tacz-Animation-Additions to use KTEO's optimized tactical animations."
            );
        }

        if (isModLoaded("tacz")) {
            try {
                Class<?> igunClass = Class.forName("com.tacz.guns.api.item.IGun", false, cl);
                MethodHandle raw = lookup.findStatic(
                        igunClass,
                        "getIGunOrNull",
                        MethodType.methodType(igunClass, ItemStack.class)
                );
                taczGetIGunOrNull = raw.asType(MethodType.methodType(Object.class, ItemStack.class));
            } catch (Throwable t) {
                taczGetIGunOrNull = null;
            }

            try {
                Class<?> ctxClass = Class.forName("com.tacz.guns.client.animation.third.AnimationRenderContext", false, cl);
                taczIsFirstPersonHand = lookup.findStatic(
                        ctxClass,
                        "isFirstPersonHand",
                        MethodType.methodType(boolean.class, Object.class)
                );
            } catch (Throwable t) {
                taczIsFirstPersonHand = null;
            }
        }

        if (isModLoaded("playeranimator")) {
            try {
                Class<?> bendHelperClass = Class.forName("dev.kosmx.playerAnim.impl.animation.IBendHelper", false, cl);
                Class<?> pairClass = Class.forName("dev.kosmx.playerAnim.core.util.Pair", false, cl);
                Object instance = bendHelperClass.getField("INSTANCE").get(null);
                if (instance != null) {
                    MethodHandle rawBend = lookup.findVirtual(
                            bendHelperClass,
                            "bend",
                            MethodType.methodType(void.class, ModelPart.class, pairClass)
                    );
                    MethodHandle boundInstance = rawBend.bindTo(instance);
                    playerAnimUnbend = MethodHandles.insertArguments(boundInstance, 1, new Object[]{null})
                            .asType(MethodType.methodType(void.class, ModelPart.class));
                }
            } catch (Throwable t) {
                playerAnimUnbend = null;
            }
        }

        if (isModLoaded("firstperson")) {
            try {
                Class<?> fpApi = Class.forName("dev.tr7zw.firstperson.api.FirstPersonAPI", false, cl);
                firstPersonIsRenderingBody = lookup.findStatic(
                        fpApi,
                        "isRenderingPlayer",
                        MethodType.methodType(boolean.class)
                );
            } catch (Throwable t) {
                firstPersonIsRenderingBody = null;
            }
        }
    }

    public static boolean isLegacyTaaLoaded() {
        ensureInitialized();
        return legacyTaaLoaded;
    }

    public static boolean isHoldingTaczGun(AbstractClientPlayer player) {
        if (player == null) {
            return false;
        }
        ensureInitialized();
        MethodHandle handle = taczGetIGunOrNull;
        if (handle == null) {
            return false;
        }
        ItemStack mainHand = player.getMainHandItem();
        if (mainHand.isEmpty()) {
            return false;
        }
        try {
            return handle.invokeExact(mainHand) != null;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static boolean isTaczFirstPersonHandPass(AbstractClientPlayer player) {
        if (player == null) {
            return false;
        }
        ensureInitialized();
        MethodHandle handle = taczIsFirstPersonHand;
        if (handle == null) {
            return false;
        }
        try {
            return (boolean) handle.invokeExact((Object) player);
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * Clears any residual player-animation-lib knee bend on a leg or pants ModelPart when KTEO
     * drives the leg pose. Does NOT touch torso, head, or arms (preserving GD656Peek and
     * {@code tacz_first_to_third}).
     */
    public static void clearLegBend(ModelPart legPart) {
        if (legPart == null) {
            return;
        }
        ensureInitialized();
        MethodHandle handle = playerAnimUnbend;
        if (handle == null) {
            return;
        }
        try {
            handle.invokeExact(legPart);
        } catch (Throwable ignored) {
        }
    }

    /**
     * Clears residual player-animation-lib knee bends on BOTH inner legs AND outer pants layers
     * ({@code leftLeg}, {@code rightLeg}, {@code leftPants}, {@code rightPants}) so TaCZ's
     * {@code run_lower}/{@code crouch_walk_lower} pants bends never misalign from KTEO legs.
     */
    public static void clearAllLegBends(PlayerModel<?> model) {
        if (model == null) {
            return;
        }
        clearLegBend(model.leftLeg);
        clearLegBend(model.rightLeg);
        clearLegBend(model.leftPants);
        clearLegBend(model.rightPants);
    }

    public static boolean isFirstPersonModelBodyPass(AbstractClientPlayer player) {
        ensureInitialized();
        MethodHandle handle = firstPersonIsRenderingBody;
        if (handle == null || player != Minecraft.getInstance().getCameraEntity()) {
            return false;
        }
        try {
            return (boolean) handle.invokeExact();
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * Populates a reusable {@link LegMovementKinematics.ContextFlags} instance cleanly for ParCool 4.x/3.x.
     */
    public static ParCoolCompat.Snapshot captureContext(AbstractClientPlayer player, LegMovementKinematics.ContextFlags out) {
        out.resetDefaults();
        if (player == null) {
            out.alive = false;
            return ParCoolCompat.Snapshot.EMPTY;
        }

        out.alive = player.isAlive();
        out.spectator = player.isSpectator();
        out.riding = player.isPassenger() || player.getVehicle() != null;
        out.sleeping = player.isSleeping() || player.getPose() == Pose.SLEEPING;
        out.fallFlyingOrGliding = player.isFallFlying()
                || player.getPose() == Pose.FALL_FLYING
                || ExternalModCompat.isGlidingWithGlider(player);
        out.onClimbable = player.onClimbable();
        out.onGround = player.onGround();
        out.crouching = player.isCrouching() || player.getPose() == Pose.CROUCHING;

        ParCoolCompat.Snapshot parcool = ParCoolCompat.inspect(player);
        out.parcoolFastRunning = parcool.fastRunning;
        // Treat ParCool FastRun/SuperSprint as sprinting so KTEO's sprint gait activates smoothly
        out.sprinting = player.isSprinting() || parcool.fastRunning;

        // Only yield to genuinely blocking ParCool actions/animations (excludes FastRun, SuperSprint, ChargeJump!)
        out.parcoolBlocking = parcool.blockingAction || ParCoolCompat.hasBlockingParkourAnimation(player, parcool);

        out.proneOrCrawling = player.isVisuallyCrawling()
                || player.getPose() == Pose.SWIMMING
                || TaczCompat.isCrawling(player)
                || parcool.crawling;
        out.swimming = player.isInWater() && (player.isSwimming() || out.proneOrCrawling);

        // TaCZ 1.2's shouldSlide is just crouch + gun capability, not a physical slide.
        // Real ParCool slides still take precedence via parcoolBlocking.
        out.taczTweaksSliding = !out.proneOrCrawling && TaczCompat.isTaczTweaksSliding(player);
        out.holdingGun = isHoldingTaczGun(player);
        if (out.proneOrCrawling && ParCoolCompat.isCancellingSetupRotations(player)) {
            out.parcoolBlocking = true;
        }
        return parcool;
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
