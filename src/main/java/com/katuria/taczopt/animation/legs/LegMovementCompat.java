package com.katuria.taczopt.animation.legs;

import com.mojang.logging.LogUtils;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.ItemStack;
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

    private static MethodHandle taczGetIGunOrNull;
    private static MethodHandle taczIsFirstPersonHand;
    private static MethodHandle playerAnimUnbend;
    private static MethodHandle firstPersonIsRenderingBody;

    private LegMovementCompat() {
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
    public static void captureContext(AbstractClientPlayer player, LegMovementKinematics.ContextFlags out) {
        out.resetDefaults();
        if (player == null) {
            out.alive = false;
            return;
        }

        out.alive = player.isAlive();
        out.spectator = player.isSpectator();
        out.riding = player.isPassenger() || player.getVehicle() != null;
        out.swimming = player.isSwimming() || (player.isInWater() && player.getPose() == Pose.SWIMMING);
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
        out.parcoolBlocking = parcool.blockingAction || ParCoolCompat.hasBlockingParkourAnimation(player);

        out.proneOrCrawling = player.isVisuallyCrawling()
                || player.getPose() == Pose.SWIMMING
                || TaczCompat.isCrawling(player)
                || parcool.crawling;

        out.taczTweaksSliding = TaczCompat.isTaczTweaksSliding(player);
        out.holdingGun = isHoldingTaczGun(player);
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
