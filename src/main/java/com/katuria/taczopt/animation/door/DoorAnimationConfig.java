package com.katuria.taczopt.animation.door;

import net.minecraftforge.common.ForgeConfigSpec;

/**
 * Configuration specs and baked volatile snapshots for KTEO Door-Interaction Hand Animation.
 * <p>
 * Client spec registers cleanly under {@code config/katuria_tacz_opt/door_anim_client.toml} and
 * common/server spec under {@code config/katuria_tacz_opt/door_anim_server.toml}.
 */
public final class DoorAnimationConfig {
    // =========================================================================
    // Client Spec
    // =========================================================================
    public static final ForgeConfigSpec CLIENT_SPEC;

    public static final ForgeConfigSpec.BooleanValue ENABLED;
    public static final ForgeConfigSpec.BooleanValue REQUIRE_TACZ_GUN;
    public static final ForgeConfigSpec.BooleanValue ENABLE_FIRST_PERSON_TACZ_HAND;
    public static final ForgeConfigSpec.BooleanValue ENABLE_FIRST_PERSON_VANILLA_HAND;
    public static final ForgeConfigSpec.BooleanValue ENABLE_FIRST_PERSON_GUN_TILT;
    public static final ForgeConfigSpec.DoubleValue GUN_TILT_STRENGTH;
    public static final ForgeConfigSpec.BooleanValue ENABLE_THIRD_PERSON_ARM_REACH;

    public static final ForgeConfigSpec.IntValue DURATION_MS;
    public static final ForgeConfigSpec.IntValue COOLDOWN_MS;
    public static final ForgeConfigSpec.DoubleValue REACH_INTENSITY;

    public static final ForgeConfigSpec.BooleanValue ANIMATE_DOORS;
    public static final ForgeConfigSpec.BooleanValue ANIMATE_TRAPDOORS;
    public static final ForgeConfigSpec.BooleanValue ANIMATE_FENCE_GATES;
    public static final ForgeConfigSpec.BooleanValue ANIMATE_CONTAINERS;
    public static final ForgeConfigSpec.BooleanValue ANIMATE_SWITCHES;
    public static final ForgeConfigSpec.BooleanValue ALLOW_DOOMSDAY_DECORATION_DOORS;

    public static final ForgeConfigSpec.BooleanValue SUPPRESS_DURING_ADS;
    public static final ForgeConfigSpec.DoubleValue ADS_SUPPRESSION_THRESHOLD;
    public static final ForgeConfigSpec.BooleanValue SUPPRESS_DURING_RELOAD;
    public static final ForgeConfigSpec.BooleanValue SUPPRESS_DURING_MELEE;
    public static final ForgeConfigSpec.BooleanValue SUPPRESS_DURING_DRAW;
    public static final ForgeConfigSpec.BooleanValue YIELD_TO_TACZ_ANIMATION_ADDITIONS;

    // Baked client values (safe for render-thread hot paths without ForgeConfigSpec lock overhead)
    public static volatile boolean enabled = true;
    public static volatile boolean requireTaczGun = true;
    public static volatile boolean enableFirstPersonTaczHand = true;
    /**
     * Deprecated legacy field kept for config-UI source compatibility; vanilla/non-TaCZ items
     * never render a floating left hand when interacting with doors.
     */
    public static volatile boolean enableFirstPersonVanillaHand = false;
    public static volatile boolean enableFirstPersonGunTilt = true;
    public static volatile float gunTiltStrength = 0.35f;
    public static volatile boolean enableThirdPersonArmReach = true;

    public static volatile int durationMs = 280;
    public static volatile int cooldownMs = 140;
    public static volatile float reachIntensity = 1.0f;

    public static volatile boolean animateDoors = true;
    public static volatile boolean animateTrapdoors = true;
    public static volatile boolean animateFenceGates = true;
    public static volatile boolean animateContainers = true;
    public static volatile boolean animateSwitches = true;
    public static volatile boolean allowDoomsdayDecorationDoors = true;

    public static volatile boolean suppressDuringAds = true;
    public static volatile float adsSuppressionThreshold = 0.15f;
    public static volatile boolean suppressDuringReload = true;
    public static volatile boolean suppressDuringMelee = true;
    public static volatile boolean suppressDuringDraw = true;
    public static volatile boolean yieldToTaczAnimationAdditions = true;

    // =========================================================================
    // Common / Server Spec
    // =========================================================================
    public static final ForgeConfigSpec COMMON_SPEC;

    public static final ForgeConfigSpec.BooleanValue SERVER_ALLOW_DOOR_ANIMATION;
    public static final ForgeConfigSpec.BooleanValue BROADCAST_THIRD_PERSON_REACH;
    public static final ForgeConfigSpec.IntValue SERVER_MIN_COOLDOWN_MS;

    // Baked server/common values
    public static volatile boolean serverAllowDoorAnimation = true;
    public static volatile boolean broadcastThirdPersonReach = true;
    public static volatile int serverMinCooldownMs = 120;

    static {
        ForgeConfigSpec.Builder cb = new ForgeConfigSpec.Builder();

        cb.push("door_interaction_animation");
        ENABLED = cb.comment("Master toggle for first-person and third-person door-interaction hand reach animations.")
                .define("enabled", true);
        REQUIRE_TACZ_GUN = cb.comment("Only play door-interaction hand animations while holding a TaCZ firearm. Vanilla and non-TaCZ items keep standard door interaction without popping out an extra left hand.")
                .define("requireTaczGun", true);
        ENABLE_FIRST_PERSON_TACZ_HAND = cb.comment("Animate the support (left) hand reaching off the TaCZ gun foregrip when opening doors.")
                .define("enableFirstPersonTaczHand", true);
        ENABLE_FIRST_PERSON_VANILLA_HAND = cb.comment("Deprecated (kept for config compatibility): vanilla/non-TaCZ items no longer pop out an extra first-person left hand.")
                .define("enableFirstPersonVanillaHand", false);
        ENABLE_FIRST_PERSON_GUN_TILT = cb.comment("Apply a subtle one-handed weight tilt to the first-person TaCZ gun while the support hand reaches.")
                .define("enableFirstPersonGunTilt", true);
        GUN_TILT_STRENGTH = cb.comment("Multiplier for the subtle first-person weapon tilt during door interaction (0.0 disables).")
                .defineInRange("gunTiltStrength", 0.35D, 0.0D, 1.5D);
        ENABLE_THIRD_PERSON_ARM_REACH = cb.comment("Animate the reaching arm in third-person (compatible with tacz_first_to_third).")
                .define("enableThirdPersonArmReach", true);
        cb.pop();

        cb.push("timing_and_feel");
        DURATION_MS = cb.comment("Total duration of the door reach-and-return animation in milliseconds.")
                .defineInRange("durationMs", 280, 140, 600);
        COOLDOWN_MS = cb.comment("Minimum cooldown between door reach triggers in milliseconds to prevent rapid spam.")
                .defineInRange("cooldownMs", 140, 50, 500);
        REACH_INTENSITY = cb.comment("Amplitude multiplier for the hand reach offset and rotation.")
                .defineInRange("reachIntensity", 1.0D, 0.25D, 1.75D);
        cb.pop();

        cb.push("eligible_blocks");
        ANIMATE_DOORS = cb.comment("Trigger hand reach animation when interacting with hand-openable doors.")
                .define("animateDoors", true);
        ANIMATE_TRAPDOORS = cb.comment("Trigger hand reach animation when interacting with hand-openable trapdoors.")
                .define("animateTrapdoors", true);
        ANIMATE_FENCE_GATES = cb.comment("Trigger hand reach animation when interacting with fence gates.")
                .define("animateFenceGates", true);
        ANIMATE_CONTAINERS = cb.comment("Trigger hand reach-and-lift animation when opening chests, barrels, shulker boxes, and loot containers.")
                .define("animateContainers", true);
        ANIMATE_SWITCHES = cb.comment("Trigger crisp hand poke/flick animation when pressing buttons or pulling levers.")
                .define("animateSwitches", true);
        ALLOW_DOOMSDAY_DECORATION_DOORS = cb.comment("Include Doomsday Decoration mod doors (matching TaCZ Animation Additions behavior).")
                .define("allowDoomsdayDecorationDoors", true);
        cb.pop();

        cb.push("suppression_and_compat");
        SUPPRESS_DURING_ADS = cb.comment("Suppress door reach animation while aiming down sights to preserve sight picture and AdsSightTracker.")
                .define("suppressDuringAds", true);
        ADS_SUPPRESSION_THRESHOLD = cb.comment("ADS progress threshold (0.01-0.95) above which door hand animation is suppressed.")
                .defineInRange("adsSuppressionThreshold", 0.15D, 0.01D, 0.95D);
        SUPPRESS_DURING_RELOAD = cb.comment("Suppress door reach animation while reloading or bolting a TaCZ firearm.")
                .define("suppressDuringReload", true);
        SUPPRESS_DURING_MELEE = cb.comment("Suppress door reach animation while executing a TaCZ melee strike.")
                .define("suppressDuringMelee", true);
        SUPPRESS_DURING_DRAW = cb.comment("Suppress door reach animation while drawing or holstering a TaCZ firearm.")
                .define("suppressDuringDraw", true);
        YIELD_TO_TACZ_ANIMATION_ADDITIONS = cb.comment("Automatically disable KTEO door hand animation if locknar_doorkick (Tacz-Animation-Additions) is also loaded.")
                .define("yieldToTaczAnimationAdditions", true);
        cb.pop();

        CLIENT_SPEC = cb.build();

        ForgeConfigSpec.Builder sb = new ForgeConfigSpec.Builder();
        sb.push("door_interaction_server");
        SERVER_ALLOW_DOOR_ANIMATION = sb.comment("Default server permission allowing door-interaction hand animations for connected players.")
                .define("serverAllowDoorAnimation", true);
        BROADCAST_THIRD_PERSON_REACH = sb.comment("Broadcast validated door interactions to nearby tracking players so they see the third-person arm reach.")
                .define("broadcastThirdPersonReach", true);
        SERVER_MIN_COOLDOWN_MS = sb.comment("Server-side per-player minimum interval (ms) between third-person reach broadcasts.")
                .defineInRange("serverMinCooldownMs", 120, 50, 1000);
        sb.pop();

        COMMON_SPEC = sb.build();
    }

    private DoorAnimationConfig() {
    }

    public static void bakeClient() {
        if (!CLIENT_SPEC.isLoaded()) {
            return;
        }
        enabled = ENABLED.get();
        requireTaczGun = REQUIRE_TACZ_GUN.get();
        enableFirstPersonTaczHand = ENABLE_FIRST_PERSON_TACZ_HAND.get();
        enableFirstPersonVanillaHand = false;
        enableFirstPersonGunTilt = ENABLE_FIRST_PERSON_GUN_TILT.get();
        gunTiltStrength = GUN_TILT_STRENGTH.get().floatValue();
        enableThirdPersonArmReach = ENABLE_THIRD_PERSON_ARM_REACH.get();

        durationMs = DURATION_MS.get();
        cooldownMs = COOLDOWN_MS.get();
        reachIntensity = REACH_INTENSITY.get().floatValue();

        animateDoors = ANIMATE_DOORS.get();
        animateTrapdoors = ANIMATE_TRAPDOORS.get();
        animateFenceGates = ANIMATE_FENCE_GATES.get();
        animateContainers = ANIMATE_CONTAINERS.get();
        animateSwitches = ANIMATE_SWITCHES.get();
        allowDoomsdayDecorationDoors = ALLOW_DOOMSDAY_DECORATION_DOORS.get();

        suppressDuringAds = SUPPRESS_DURING_ADS.get();
        adsSuppressionThreshold = ADS_SUPPRESSION_THRESHOLD.get().floatValue();
        suppressDuringReload = SUPPRESS_DURING_RELOAD.get();
        suppressDuringMelee = SUPPRESS_DURING_MELEE.get();
        suppressDuringDraw = SUPPRESS_DURING_DRAW.get();
        yieldToTaczAnimationAdditions = YIELD_TO_TACZ_ANIMATION_ADDITIONS.get();
    }

    public static void saveClientToSpecAndBake() {
        if (!CLIENT_SPEC.isLoaded()) {
            return;
        }
        ENABLED.set(enabled);
        REQUIRE_TACZ_GUN.set(requireTaczGun);
        ENABLE_FIRST_PERSON_TACZ_HAND.set(enableFirstPersonTaczHand);
        ENABLE_FIRST_PERSON_VANILLA_HAND.set(false);
        ENABLE_FIRST_PERSON_GUN_TILT.set(enableFirstPersonGunTilt);
        GUN_TILT_STRENGTH.set((double) gunTiltStrength);
        ENABLE_THIRD_PERSON_ARM_REACH.set(enableThirdPersonArmReach);

        DURATION_MS.set(durationMs);
        COOLDOWN_MS.set(cooldownMs);
        REACH_INTENSITY.set((double) reachIntensity);

        ANIMATE_DOORS.set(animateDoors);
        ANIMATE_TRAPDOORS.set(animateTrapdoors);
        ANIMATE_FENCE_GATES.set(animateFenceGates);
        ANIMATE_CONTAINERS.set(animateContainers);
        ANIMATE_SWITCHES.set(animateSwitches);
        ALLOW_DOOMSDAY_DECORATION_DOORS.set(allowDoomsdayDecorationDoors);

        SUPPRESS_DURING_ADS.set(suppressDuringAds);
        ADS_SUPPRESSION_THRESHOLD.set((double) adsSuppressionThreshold);
        SUPPRESS_DURING_RELOAD.set(suppressDuringReload);
        SUPPRESS_DURING_MELEE.set(suppressDuringMelee);
        SUPPRESS_DURING_DRAW.set(suppressDuringDraw);
        YIELD_TO_TACZ_ANIMATION_ADDITIONS.set(yieldToTaczAnimationAdditions);

        try {
            CLIENT_SPEC.save();
        } catch (IllegalStateException ignored) {
        }
        bakeClient();
    }

    public static void bakeCommon() {
        if (!COMMON_SPEC.isLoaded()) {
            return;
        }
        serverAllowDoorAnimation = SERVER_ALLOW_DOOR_ANIMATION.get();
        broadcastThirdPersonReach = BROADCAST_THIRD_PERSON_REACH.get();
        serverMinCooldownMs = SERVER_MIN_COOLDOWN_MS.get();
    }

    public static void saveCommonToSpecAndBake() {
        if (!COMMON_SPEC.isLoaded()) {
            return;
        }
        SERVER_ALLOW_DOOR_ANIMATION.set(serverAllowDoorAnimation);
        BROADCAST_THIRD_PERSON_REACH.set(broadcastThirdPersonReach);
        SERVER_MIN_COOLDOWN_MS.set(serverMinCooldownMs);
        try {
            COMMON_SPEC.save();
        } catch (IllegalStateException ignored) {
        }
        bakeCommon();
    }

    public static DoorBlockClassifier.Options createClassifierOptions() {
        return new DoorBlockClassifier.Options(
                animateDoors,
                animateTrapdoors,
                animateFenceGates,
                allowDoomsdayDecorationDoors,
                animateContainers,
                animateSwitches
        );
    }

    public static DoorSuppressionEvaluator.Rules createSuppressionRules() {
        return new DoorSuppressionEvaluator.Rules(
                enabled,
                requireTaczGun,
                yieldToTaczAnimationAdditions,
                suppressDuringAds,
                adsSuppressionThreshold,
                suppressDuringReload,
                suppressDuringMelee,
                suppressDuringDraw
        );
    }
}
