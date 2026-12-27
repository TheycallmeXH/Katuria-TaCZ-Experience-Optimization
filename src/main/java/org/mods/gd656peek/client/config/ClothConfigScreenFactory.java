package org.mods.gd656peek.client.config;

import me.shedaniel.clothconfig2.api.ConfigBuilder;
import me.shedaniel.clothconfig2.api.ConfigCategory;
import me.shedaniel.clothconfig2.api.ConfigEntryBuilder;
import me.shedaniel.clothconfig2.impl.builders.SubCategoryBuilder;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import org.mods.gd656peek.Config;
import org.mods.gd656peek.PeekRestrictions;
import org.mods.gd656peek.ServerConfig;
import org.mods.gd656peek.client.PeekHandler;
import org.mods.gd656peek.compat.parcool.ParCoolCompat;
import org.mods.gd656peek.server.PeekServerRuntime;

/**
 * Streamlined 4-tab Cloth Config screen:
 * Essential choices (1-click Feel Preset, core toggles) stay clean at top level;
 * fine-grained tuning knobs are neatly organized into collapsible SubCategories.
 */
public final class ClothConfigScreenFactory {
    private ClothConfigScreenFactory() {
    }

    public static Screen create(Screen parent) {
        Minecraft mc = Minecraft.getInstance();
        boolean remoteMultiplayer = mc.level != null && mc.getSingleplayerServer() == null;
        ServerConfig.Snapshot displayServer = remoteMultiplayer
            ? PeekHandler.getServerSnapshot()
            : ServerConfig.createSnapshot();

        ConfigBuilder builder = ConfigBuilder.create()
            .setParentScreen(parent)
            .setTitle(Component.translatable("gd656peek.config.title"));

        ConfigEntryBuilder entry = builder.entryBuilder();

        // ============================================================
        // Tab 1: Smooth Feel & Core Controls (Pure C2 Double-Damped)
        // ============================================================
        ConfigCategory feelCat = builder.getOrCreateCategory(Component.translatable("gd656peek.config.tab.feel"));

        feelCat.addEntry(
            entry.startEnumSelector(
                    Component.translatable("gd656peek.config.peekInputMode"),
                    Config.PeekInputMode.class,
                    Config.peekInputMode
                )
                .setDefaultValue(Config.PeekInputMode.HOLD)
                .setEnumNameProvider(v -> Component.translatable("gd656peek.enum.input_mode." + ((Config.PeekInputMode) v).id))
                .setTooltip(Component.translatable("gd656peek.config.peekInputMode.tooltip"))
                .setSaveConsumer(v -> Config.peekInputMode = v)
                .build()
        );

        feelCat.addEntry(
            entry.startDoubleField(Component.translatable("gd656peek.config.leanAngle"), Config.leanAngle)
                .setDefaultValue(13.5)
                .setMin(0.0)
                .setMax(30.0)
                .setTooltip(Component.translatable("gd656peek.config.leanAngle.tooltip"))
                .setSaveConsumer(v -> Config.leanAngle = v)
                .build()
        );

        feelCat.addEntry(
            entry.startDoubleField(Component.translatable("gd656peek.config.peekInDurationSeconds"), Config.peekInDurationSeconds)
                .setDefaultValue(0.28)
                .setMin(0.02)
                .setMax(1.50)
                .setTooltip(Component.translatable("gd656peek.config.peekInDurationSeconds.tooltip"))
                .setSaveConsumer(v -> Config.peekInDurationSeconds = v)
                .build()
        );

        feelCat.addEntry(
            entry.startDoubleField(Component.translatable("gd656peek.config.peekOutDurationSeconds"), Config.peekOutDurationSeconds)
                .setDefaultValue(0.24)
                .setMin(0.02)
                .setMax(1.50)
                .setTooltip(Component.translatable("gd656peek.config.peekOutDurationSeconds.tooltip"))
                .setSaveConsumer(v -> Config.peekOutDurationSeconds = v)
                .build()
        );

        feelCat.addEntry(
            entry.startBooleanToggle(Component.translatable("gd656peek.config.frameRateIndependentVisual"), Config.frameRateIndependentVisual)
                .setDefaultValue(true)
                .setTooltip(Component.translatable("gd656peek.config.frameRateIndependentVisual.tooltip"))
                .setSaveConsumer(v -> Config.frameRateIndependentVisual = v)
                .build()
        );

        SubCategoryBuilder advancedFeel = entry.startSubCategory(
            Component.translatable("gd656peek.config.sub.advanced_curve")
        ).setExpanded(false);

        advancedFeel.add(
            entry.startDoubleField(Component.translatable("gd656peek.config.peekSwitchDurationMultiplier"), Config.peekSwitchDurationMultiplier)
                .setDefaultValue(0.95)
                .setMin(0.40)
                .setMax(2.00)
                .setTooltip(Component.translatable("gd656peek.config.peekSwitchDurationMultiplier.tooltip"))
                .setSaveConsumer(v -> Config.peekSwitchDurationMultiplier = v)
                .build()
        );
        advancedFeel.add(
            entry.startDoubleField(Component.translatable("gd656peek.config.curveExponent"), Config.curveExponent)
                .setDefaultValue(0.80)
                .setMin(0.50)
                .setMax(2.00)
                .setTooltip(Component.translatable("gd656peek.config.curveExponent.tooltip"))
                .setSaveConsumer(v -> Config.curveExponent = v)
                .build()
        );
        advancedFeel.add(
            entry.startDoubleField(Component.translatable("gd656peek.config.velocityCarryOver"), Config.velocityCarryOver)
                .setDefaultValue(0.95)
                .setMin(0.0)
                .setMax(1.0)
                .setTooltip(Component.translatable("gd656peek.config.velocityCarryOver.tooltip"))
                .setSaveConsumer(v -> Config.velocityCarryOver = v)
                .build()
        );
        advancedFeel.add(
            entry.startDoubleField(Component.translatable("gd656peek.config.adsRollMultiplier"), Config.adsRollMultiplier)
                .setDefaultValue(0.80)
                .setMin(0.2)
                .setMax(1.5)
                .setTooltip(Component.translatable("gd656peek.config.adsRollMultiplier.tooltip"))
                .setSaveConsumer(v -> Config.adsRollMultiplier = v)
                .build()
        );
        advancedFeel.add(
            entry.startDoubleField(Component.translatable("gd656peek.config.cameraArcDropAmount"), Config.cameraArcDropAmount)
                .setDefaultValue(0.035)
                .setMin(0.0)
                .setMax(0.15)
                .setTooltip(Component.translatable("gd656peek.config.cameraArcDropAmount.tooltip"))
                .setSaveConsumer(v -> Config.cameraArcDropAmount = v)
                .build()
        );
        feelCat.addEntry(advancedFeel.build());

        // ============================================================
        // Tab 2: Camera, ShoulderSurfing & Wall Clearance
        // ============================================================
        ConfigCategory camCat = builder.getOrCreateCategory(Component.translatable("gd656peek.config.tab.camera"));

        camCat.addEntry(
            entry.startBooleanToggle(Component.translatable("gd656peek.config.wallClearanceLimitEnabled"), Config.wallClearanceLimitEnabled)
                .setDefaultValue(true)
                .setTooltip(Component.translatable("gd656peek.config.wallClearanceLimitEnabled.tooltip"))
                .setSaveConsumer(v -> Config.wallClearanceLimitEnabled = v)
                .build()
        );

        camCat.addEntry(
            entry.startBooleanToggle(Component.translatable("gd656peek.config.thirdPersonCameraRollEnabled"), Config.thirdPersonCameraRollEnabled)
                .setDefaultValue(false)
                .setTooltip(Component.translatable("gd656peek.config.thirdPersonCameraRollEnabled.tooltip"))
                .setSaveConsumer(v -> Config.thirdPersonCameraRollEnabled = v)
                .build()
        );

        camCat.addEntry(
            entry.startBooleanToggle(Component.translatable("gd656peek.config.shoulderSurfingSyncEnabled"), Config.shoulderSurfingSyncEnabled)
                .setDefaultValue(true)
                .setTooltip(Component.translatable("gd656peek.config.shoulderSurfingSyncEnabled.tooltip"))
                .setSaveConsumer(v -> Config.shoulderSurfingSyncEnabled = v)
                .build()
        );

        camCat.addEntry(
            entry.startBooleanToggle(Component.translatable("gd656peek.config.shoulderSurfingAimPointSync"), Config.shoulderSurfingAimPointSync)
                .setDefaultValue(true)
                .setTooltip(Component.translatable("gd656peek.config.shoulderSurfingAimPointSync.tooltip"))
                .setSaveConsumer(v -> Config.shoulderSurfingAimPointSync = v)
                .build()
        );

        camCat.addEntry(
            entry.startDoubleField(Component.translatable("gd656peek.config.shoulderSurfingExtraOffset"), Config.shoulderSurfingExtraOffset)
                .setDefaultValue(0.45)
                .setMin(0.0)
                .setMax(1.5)
                .setTooltip(Component.translatable("gd656peek.config.shoulderSurfingExtraOffset.tooltip"))
                .setSaveConsumer(v -> Config.shoulderSurfingExtraOffset = v)
                .build()
        );

        camCat.addEntry(
            entry.startEnumSelector(
                    Component.translatable("gd656peek.config.shoulderSurfingReturnMode"),
                    Config.ShoulderSurfingReturnMode.class,
                    Config.shoulderSurfingReturnMode
                )
                .setDefaultValue(Config.ShoulderSurfingReturnMode.KEEP_SWAPPED_SHOULDER)
                .setEnumNameProvider(v -> Component.translatable("gd656peek.enum.shoulder_return." + ((Config.ShoulderSurfingReturnMode) v).id))
                .setTooltip(Component.translatable("gd656peek.config.shoulderSurfingReturnMode.tooltip"))
                .setSaveConsumer(v -> Config.shoulderSurfingReturnMode = v)
                .build()
        );

        SubCategoryBuilder advancedCam = entry.startSubCategory(
            Component.translatable("gd656peek.config.sub.advanced_camera")
        ).setExpanded(false);

        advancedCam.add(
            entry.startDoubleField(Component.translatable("gd656peek.config.thirdPersonLeanAngle"), Config.thirdPersonLeanAngle)
                .setDefaultValue(15.0)
                .setMin(0.0)
                .setMax(30.0)
                .setTooltip(Component.translatable("gd656peek.config.thirdPersonLeanAngle.tooltip"))
                .setSaveConsumer(v -> Config.thirdPersonLeanAngle = v)
                .build()
        );
        advancedCam.add(
            entry.startDoubleField(Component.translatable("gd656peek.config.crouchRollMultiplier"), Config.crouchRollMultiplier)
                .setDefaultValue(0.90)
                .setMin(0.2)
                .setMax(1.5)
                .setTooltip(Component.translatable("gd656peek.config.crouchRollMultiplier.tooltip"))
                .setSaveConsumer(v -> Config.crouchRollMultiplier = v)
                .build()
        );
        advancedCam.add(
            entry.startDoubleField(Component.translatable("gd656peek.config.proneRollMultiplier"), Config.proneRollMultiplier)
                .setDefaultValue(0.70)
                .setMin(0.2)
                .setMax(1.5)
                .setTooltip(Component.translatable("gd656peek.config.proneRollMultiplier.tooltip"))
                .setSaveConsumer(v -> Config.proneRollMultiplier = v)
                .build()
        );
        advancedCam.add(
            entry.startDoubleField(Component.translatable("gd656peek.config.taczTweaksTiltGunRollMultiplier"), Config.taczTweaksTiltGunRollMultiplier)
                .setDefaultValue(0.75)
                .setMin(0.0)
                .setMax(1.5)
                .setTooltip(Component.translatable("gd656peek.config.taczTweaksTiltGunRollMultiplier.tooltip"))
                .setSaveConsumer(v -> Config.taczTweaksTiltGunRollMultiplier = v)
                .build()
        );
        advancedCam.add(
            entry.startEnumSelector(
                    Component.translatable("gd656peek.config.holdOverlapPriority"),
                    Config.HoldOverlapPriority.class,
                    Config.holdOverlapPriority
                )
                .setDefaultValue(Config.HoldOverlapPriority.LATEST_KEY)
                .setEnumNameProvider(v -> Component.translatable("gd656peek.enum.overlap." + ((Config.HoldOverlapPriority) v).id))
                .setTooltip(Component.translatable("gd656peek.config.holdOverlapPriority.tooltip"))
                .setSaveConsumer(v -> Config.holdOverlapPriority = v)
                .build()
        );
        advancedCam.add(
            entry.startBooleanToggle(Component.translatable("gd656peek.config.dualPeekResets"), Config.dualPeekResets)
                .setDefaultValue(false)
                .setTooltip(Component.translatable("gd656peek.config.dualPeekResets.tooltip"))
                .setSaveConsumer(v -> Config.dualPeekResets = v)
                .build()
        );
        advancedCam.add(
            entry.startIntSlider(Component.translatable("gd656peek.config.inputBufferMs"), Config.inputBufferMs, 0, 250)
                .setDefaultValue(80)
                .setTooltip(Component.translatable("gd656peek.config.inputBufferMs.tooltip"))
                .setSaveConsumer(v -> Config.inputBufferMs = v)
                .build()
        );
        advancedCam.add(
            entry.startDoubleField(Component.translatable("gd656peek.config.wallClearanceMargin"), Config.wallClearanceMargin)
                .setDefaultValue(0.31)
                .setMin(0.20)
                .setMax(0.45)
                .setTooltip(Component.translatable("gd656peek.config.wallClearanceMargin.tooltip"))
                .setSaveConsumer(v -> Config.wallClearanceMargin = v)
                .build()
        );
        advancedCam.add(
            entry.startDoubleField(Component.translatable("gd656peek.config.wallClearanceHeadSwingReach"), Config.wallClearanceHeadSwingReach)
                .setDefaultValue(0.18)
                .setMin(0.05)
                .setMax(0.50)
                .setTooltip(Component.translatable("gd656peek.config.wallClearanceHeadSwingReach.tooltip"))
                .setSaveConsumer(v -> Config.wallClearanceHeadSwingReach = v)
                .build()
        );
        advancedCam.add(
            entry.startDoubleField(Component.translatable("gd656peek.config.wallClearanceMinThreshold"), Config.wallClearanceMinThreshold)
                .setDefaultValue(0.08)
                .setMin(0.0)
                .setMax(0.30)
                .setTooltip(Component.translatable("gd656peek.config.wallClearanceMinThreshold.tooltip"))
                .setSaveConsumer(v -> Config.wallClearanceMinThreshold = v)
                .build()
        );
        advancedCam.add(
            entry.startEnumSelector(
                    Component.translatable("gd656peek.config.wallSafeDisplacementMode"),
                    Config.WallSafeDisplacementMode.class,
                    Config.wallSafeDisplacementMode
                )
                .setDefaultValue(Config.WallSafeDisplacementMode.ANCHORED_RETURN)
                .setEnumNameProvider(v -> Component.translatable("gd656peek.enum.wall_safe." + ((Config.WallSafeDisplacementMode) v).id))
                .setTooltip(Component.translatable("gd656peek.config.wallSafeDisplacementMode.tooltip"))
                .setSaveConsumer(v -> Config.wallSafeDisplacementMode = v)
                .build()
        );
        advancedCam.add(
            entry.startBooleanToggle(Component.translatable("gd656peek.config.resetPeekOnGuiOpen"), Config.resetPeekOnGuiOpen)
                .setDefaultValue(true)
                .setTooltip(Component.translatable("gd656peek.config.resetPeekOnGuiOpen.tooltip"))
                .setSaveConsumer(v -> Config.resetPeekOnGuiOpen = v)
                .build()
        );
        camCat.addEntry(advancedCam.build());

        // ============================================================
        // Tab 3: Auto-Peek & Addon Synergy
        // ============================================================
        ConfigCategory autoCat = builder.getOrCreateCategory(Component.translatable("gd656peek.config.tab.autopeek"));

        autoCat.addEntry(
            entry.startBooleanToggle(Component.translatable("gd656peek.config.autoPeekEnabled"), Config.autoPeekEnabled)
                .setDefaultValue(true)
                .setTooltip(Component.translatable("gd656peek.config.autoPeekEnabled.tooltip"))
                .setSaveConsumer(v -> Config.autoPeekEnabled = v)
                .build()
        );
        autoCat.addEntry(
            entry.startBooleanToggle(Component.translatable("gd656peek.config.autoPeekRequireAim"), Config.autoPeekRequireAim)
                .setDefaultValue(true)
                .setTooltip(Component.translatable("gd656peek.config.autoPeekRequireAim.tooltip"))
                .setSaveConsumer(v -> Config.autoPeekRequireAim = v)
                .build()
        );
        autoCat.addEntry(
            entry.startBooleanToggle(Component.translatable("gd656peek.config.autoPeekAllowCrouch"), Config.autoPeekAllowCrouch)
                .setDefaultValue(true)
                .setTooltip(Component.translatable("gd656peek.config.autoPeekAllowCrouch.tooltip"))
                .setSaveConsumer(v -> Config.autoPeekAllowCrouch = v)
                .build()
        );
        autoCat.addEntry(
            entry.startBooleanToggle(Component.translatable("gd656peek.config.autoPeekAllowStanding"), Config.autoPeekAllowStanding)
                .setDefaultValue(false)
                .setTooltip(Component.translatable("gd656peek.config.autoPeekAllowStanding.tooltip"))
                .setSaveConsumer(v -> Config.autoPeekAllowStanding = v)
                .build()
        );
        autoCat.addEntry(
            entry.startBooleanToggle(Component.translatable("gd656peek.config.autoPeekAllowProne"), Config.autoPeekAllowProne)
                .setDefaultValue(false)
                .setTooltip(Component.translatable("gd656peek.config.autoPeekAllowProne.tooltip"))
                .setSaveConsumer(v -> Config.autoPeekAllowProne = v)
                .build()
        );

        SubCategoryBuilder advancedAuto = entry.startSubCategory(
            Component.translatable("gd656peek.config.sub.advanced_autopeek")
        ).setExpanded(false);

        advancedAuto.add(
            entry.startDoubleField(Component.translatable("gd656peek.config.autoPeekDetectDistance"), Config.autoPeekDetectDistance)
                .setDefaultValue(1.15)
                .setMin(0.40)
                .setMax(2.50)
                .setTooltip(Component.translatable("gd656peek.config.autoPeekDetectDistance.tooltip"))
                .setSaveConsumer(v -> Config.autoPeekDetectDistance = v)
                .build()
        );
        advancedAuto.add(
            entry.startDoubleField(Component.translatable("gd656peek.config.autoPeekAimThreshold"), Config.autoPeekAimThreshold)
                .setDefaultValue(0.35)
                .setMin(0.10)
                .setMax(1.00)
                .setTooltip(Component.translatable("gd656peek.config.autoPeekAimThreshold.tooltip"))
                .setSaveConsumer(v -> Config.autoPeekAimThreshold = v)
                .build()
        );
        advancedAuto.add(
            entry.startIntSlider(Component.translatable("gd656peek.config.autoPeekConfirmMs"), Config.autoPeekConfirmMs, 0, 400)
                .setDefaultValue(80)
                .setTooltip(Component.translatable("gd656peek.config.autoPeekConfirmMs.tooltip"))
                .setSaveConsumer(v -> Config.autoPeekConfirmMs = v)
                .build()
        );
        advancedAuto.add(
            entry.startIntSlider(Component.translatable("gd656peek.config.autoPeekReleaseMs"), Config.autoPeekReleaseMs, 0, 600)
                .setDefaultValue(200)
                .setTooltip(Component.translatable("gd656peek.config.autoPeekReleaseMs.tooltip"))
                .setSaveConsumer(v -> Config.autoPeekReleaseMs = v)
                .build()
        );
        advancedAuto.add(
            entry.startBooleanToggle(Component.translatable("gd656peek.config.suppressAutoPeekWhenGunTucked"), Config.suppressAutoPeekWhenGunTucked)
                .setDefaultValue(false)
                .setTooltip(Component.translatable("gd656peek.config.suppressAutoPeekWhenGunTucked.tooltip"))
                .setSaveConsumer(v -> Config.suppressAutoPeekWhenGunTucked = v)
                .build()
        );
        autoCat.addEntry(advancedAuto.build());

        // ============================================================
        // Tab 4: Posture Permissions, ParCool & Server Rules
        // ============================================================
        ConfigCategory serverCat = builder.getOrCreateCategory(Component.translatable("gd656peek.config.tab.server"));

        if (remoteMultiplayer) {
            serverCat.addEntry(
                entry.startTextDescription(Component.translatable("gd656peek.config.server.remote_notice")).build()
            );
        }

        serverCat.addEntry(
            entry.startBooleanToggle(Component.translatable("gd656peek.config.keepFeetStationary"), displayServer.keepFeetStationary)
                .setDefaultValue(true)
                .setTooltip(Component.translatable("gd656peek.config.keepFeetStationary.tooltip"))
                .setSaveConsumer(v -> ServerConfig.keepFeetStationary = v)
                .build()
        );
        serverCat.addEntry(
            entry.startDoubleField(Component.translatable("gd656peek.config.playerLateralOffset"), displayServer.playerLateralOffset)
                .setDefaultValue(0.35)
                .setMin(0.0)
                .setMax(3.0)
                .setTooltip(Component.translatable("gd656peek.config.playerLateralOffset.tooltip"))
                .setSaveConsumer(v -> ServerConfig.playerLateralOffset = v)
                .build()
        );
        serverCat.addEntry(
            entry.startBooleanToggle(Component.translatable("gd656peek.config.cornerBraceRecoilEnabled"), displayServer.cornerBraceRecoilEnabled)
                .setDefaultValue(true)
                .setTooltip(Component.translatable("gd656peek.config.cornerBraceRecoilEnabled.tooltip"))
                .setSaveConsumer(v -> ServerConfig.cornerBraceRecoilEnabled = v)
                .build()
        );
        serverCat.addEntry(
            entry.startBooleanToggle(Component.translatable("gd656peek.config.cornerBraceRequireCover"), displayServer.cornerBraceRequireCover)
                .setDefaultValue(true)
                .setTooltip(Component.translatable("gd656peek.config.cornerBraceRequireCover.tooltip"))
                .setSaveConsumer(v -> ServerConfig.cornerBraceRequireCover = v)
                .build()
        );
        serverCat.addEntry(
            entry.startDoubleField(Component.translatable("gd656peek.config.cornerBracePitchRecoilMultiplier"), displayServer.cornerBracePitchRecoilMultiplier)
                .setDefaultValue(0.82)
                .setMin(0.30)
                .setMax(1.00)
                .setTooltip(Component.translatable("gd656peek.config.cornerBracePitchRecoilMultiplier.tooltip"))
                .setSaveConsumer(v -> ServerConfig.cornerBracePitchRecoilMultiplier = v)
                .build()
        );
        serverCat.addEntry(
            entry.startDoubleField(Component.translatable("gd656peek.config.cornerBraceYawRecoilMultiplier"), displayServer.cornerBraceYawRecoilMultiplier)
                .setDefaultValue(0.80)
                .setMin(0.30)
                .setMax(1.00)
                .setTooltip(Component.translatable("gd656peek.config.cornerBraceYawRecoilMultiplier.tooltip"))
                .setSaveConsumer(v -> ServerConfig.cornerBraceYawRecoilMultiplier = v)
                .build()
        );
        serverCat.addEntry(
            entry.startBooleanToggle(Component.translatable("gd656peek.config.allowPeekWhenProne"), displayServer.allowPeekWhenProne)
                .setDefaultValue(true)
                .setTooltip(Component.translatable("gd656peek.config.allowPeekWhenProne.tooltip"))
                .setSaveConsumer(v -> ServerConfig.allowPeekWhenProne = v)
                .build()
        );
        serverCat.addEntry(
            entry.startBooleanToggle(Component.translatable("gd656peek.config.allowPeekWhenSwimming"), displayServer.allowPeekWhenSwimming)
                .setDefaultValue(false)
                .setTooltip(Component.translatable("gd656peek.config.allowPeekWhenSwimming.tooltip"))
                .setSaveConsumer(v -> ServerConfig.allowPeekWhenSwimming = v)
                .build()
        );
        serverCat.addEntry(
            entry.startEnumSelector(
                    Component.translatable("gd656peek.config.sprintPeekBehavior"),
                    PeekRestrictions.SprintPeekBehavior.class,
                    displayServer.sprintPeekBehavior
                )
                .setDefaultValue(PeekRestrictions.SprintPeekBehavior.CANCEL_SPRINT)
                .setEnumNameProvider(v -> Component.translatable("gd656peek.enum.sprint." + ((PeekRestrictions.SprintPeekBehavior) v).id))
                .setTooltip(Component.translatable("gd656peek.config.sprintPeekBehavior.tooltip"))
                .setSaveConsumer(v -> ServerConfig.sprintPeekBehavior = v)
                .build()
        );
        serverCat.addEntry(
            entry.startEnumSelector(
                    Component.translatable("gd656peek.config.parcoolActionBehavior"),
                    ParCoolCompat.ParCoolActionBehavior.class,
                    displayServer.parcoolActionBehavior
                )
                .setDefaultValue(ParCoolCompat.ParCoolActionBehavior.AUTO_PAUSE)
                .setEnumNameProvider(v -> Component.translatable("gd656peek.enum.parcool." + ((ParCoolCompat.ParCoolActionBehavior) v).id))
                .setTooltip(Component.translatable("gd656peek.config.parcoolActionBehavior.tooltip"))
                .setSaveConsumer(v -> ServerConfig.parcoolActionBehavior = v)
                .build()
        );

        SubCategoryBuilder advancedServer = entry.startSubCategory(
            Component.translatable("gd656peek.config.sub.advanced_server")
        ).setExpanded(false);

        advancedServer.add(
            entry.startBooleanToggle(Component.translatable("gd656peek.config.allowPeekWhenAirborne"), displayServer.allowPeekWhenAirborne)
                .setDefaultValue(true)
                .setTooltip(Component.translatable("gd656peek.config.allowPeekWhenAirborne.tooltip"))
                .setSaveConsumer(v -> ServerConfig.allowPeekWhenAirborne = v)
                .build()
        );
        advancedServer.add(
            entry.startBooleanToggle(Component.translatable("gd656peek.config.allowPeekWhenMounted"), displayServer.allowPeekWhenMounted)
                .setDefaultValue(false)
                .setTooltip(Component.translatable("gd656peek.config.allowPeekWhenMounted.tooltip"))
                .setSaveConsumer(v -> ServerConfig.allowPeekWhenMounted = v)
                .build()
        );
        advancedServer.add(
            entry.startBooleanToggle(Component.translatable("gd656peek.config.allowPeekWhenFlying"), displayServer.allowPeekWhenFlying)
                .setDefaultValue(false)
                .setTooltip(Component.translatable("gd656peek.config.allowPeekWhenFlying.tooltip"))
                .setSaveConsumer(v -> ServerConfig.allowPeekWhenFlying = v)
                .build()
        );
        advancedServer.add(
            entry.startBooleanToggle(Component.translatable("gd656peek.config.disablePeekInSpectatorMode"), displayServer.disablePeekInSpectatorMode)
                .setDefaultValue(true)
                .setTooltip(Component.translatable("gd656peek.config.disablePeekInSpectatorMode.tooltip"))
                .setSaveConsumer(v -> ServerConfig.disablePeekInSpectatorMode = v)
                .build()
        );
        advancedServer.add(
            entry.startDoubleField(Component.translatable("gd656peek.config.crouchOffsetMultiplier"), displayServer.crouchOffsetMultiplier)
                .setDefaultValue(0.85)
                .setMin(0.0)
                .setMax(1.5)
                .setTooltip(Component.translatable("gd656peek.config.crouchOffsetMultiplier.tooltip"))
                .setSaveConsumer(v -> ServerConfig.crouchOffsetMultiplier = v)
                .build()
        );
        advancedServer.add(
            entry.startDoubleField(Component.translatable("gd656peek.config.proneOffsetMultiplier"), displayServer.proneOffsetMultiplier)
                .setDefaultValue(0.40)
                .setMin(0.0)
                .setMax(1.5)
                .setTooltip(Component.translatable("gd656peek.config.proneOffsetMultiplier.tooltip"))
                .setSaveConsumer(v -> ServerConfig.proneOffsetMultiplier = v)
                .build()
        );
        advancedServer.add(
            entry.startDoubleField(Component.translatable("gd656peek.config.peekDurationSeconds"), displayServer.peekDurationSeconds)
                .setDefaultValue(0.05)
                .setMin(0.0)
                .setMax(5.0)
                .setTooltip(Component.translatable("gd656peek.config.peekDurationSeconds.tooltip"))
                .setSaveConsumer(v -> ServerConfig.peekDurationSeconds = v)
                .build()
        );
        advancedServer.add(
            entry.startDoubleField(Component.translatable("gd656peek.config.peekIntervalSeconds"), displayServer.peekIntervalSeconds)
                .setDefaultValue(0.0)
                .setMin(0.0)
                .setMax(5.0)
                .setTooltip(Component.translatable("gd656peek.config.peekIntervalSeconds.tooltip"))
                .setSaveConsumer(v -> ServerConfig.peekIntervalSeconds = v)
                .build()
        );
        advancedServer.add(
            entry.startBooleanToggle(Component.translatable("gd656peek.config.bypassCooldownOnDirectionSwitch"), displayServer.bypassCooldownOnDirectionSwitch)
                .setDefaultValue(true)
                .setTooltip(Component.translatable("gd656peek.config.bypassCooldownOnDirectionSwitch.tooltip"))
                .setSaveConsumer(v -> ServerConfig.bypassCooldownOnDirectionSwitch = v)
                .build()
        );
        advancedServer.add(
            entry.startBooleanToggle(Component.translatable("gd656peek.config.keyPeekEnabled"), displayServer.keyPeekEnabled)
                .setDefaultValue(true)
                .setTooltip(Component.translatable("gd656peek.config.keyPeekEnabled.tooltip"))
                .setSaveConsumer(v -> ServerConfig.keyPeekEnabled = v)
                .build()
        );
        advancedServer.add(
            entry.startBooleanToggle(Component.translatable("gd656peek.config.betterPeekModelEnabled"), displayServer.betterPeekModelEnabled)
                .setDefaultValue(true)
                .setTooltip(Component.translatable("gd656peek.config.betterPeekModelEnabled.tooltip"))
                .setSaveConsumer(v -> ServerConfig.betterPeekModelEnabled = v)
                .build()
        );
        advancedServer.add(
            entry.startBooleanToggle(Component.translatable("gd656peek.config.preciseHeadHitboxEnabled"), displayServer.preciseHeadHitboxEnabled)
                .setDefaultValue(true)
                .setTooltip(Component.translatable("gd656peek.config.preciseHeadHitboxEnabled.tooltip"))
                .setSaveConsumer(v -> ServerConfig.preciseHeadHitboxEnabled = v)
                .build()
        );
        serverCat.addEntry(advancedServer.build());

        builder.setSavingRunnable(() -> {
            // If a built-in feel preset is selected, it cleanly overwrites the detailed curve fields before saving
            Config.saveToSpecAndBake();
            if (!remoteMultiplayer) {
                ServerConfig.saveToSpecAndBake();
                MinecraftServer integrated = mc.getSingleplayerServer();
                if (integrated != null) {
                    integrated.execute(() -> PeekServerRuntime.handleServerConfigReload(integrated));
                } else {
                    PeekHandler.updateServerConfigSnapshot(ServerConfig.createSnapshot());
                }
            }
        });

        return builder.build();
    }
}
