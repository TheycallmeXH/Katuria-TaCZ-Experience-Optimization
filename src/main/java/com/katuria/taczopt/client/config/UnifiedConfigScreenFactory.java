package com.katuria.taczopt.client.config;

import com.katuria.taczopt.animation.brake.RunBrakeConfig;
import com.katuria.taczopt.animation.door.DoorAnimationConfig;
import com.katuria.taczopt.animation.door.DoorInteractionGlobalState;
import com.katuria.taczopt.animation.door.DoorInteractionNetwork;
import com.katuria.taczopt.animation.legs.LegMovementConfig;
import com.katuria.taczopt.breath.HoldBreathConfig;
import com.katuria.taczopt.calibration.CalibrationConfig;
import com.katuria.taczopt.calibration.CalibrationNetwork;
import com.katuria.taczopt.compat.tuck.ThirdPersonGunTuckConfig;
import com.katuria.taczopt.magcheck.MagCheckConfig;
import com.katuria.taczopt.muzzle.MuzzleHeatConfig;
import com.katuria.taczopt.muzzle.MuzzleHeatProfile;
import com.katuria.taczopt.muzzle.MuzzleHeatSettings;
import com.katuria.taczopt.recoil.RecoilCurveConfig;
import com.katuria.taczopt.recoil.RecoilCurvePreset;
import com.katuria.taczopt.recoil.RecoilCurveRuntime;
import com.katuria.taczopt.recoil.RecoilFireMode;
import com.katuria.taczopt.recoil.RecoilWeaponKind;
import com.txttext.taczlabs.config.ClientConfig;
import com.txttext.taczlabs.config.fileconfig.CompatConfig;
import com.txttext.taczlabs.config.fileconfig.HudConfig;
import com.txttext.taczlabs.config.fileconfig.IndicatorConfig;
import com.txttext.taczlabs.hud.crosshair.CrosshairRender;
import com.txttext.taczlabs.hud.crosshair.CrosshairType;
import com.txttext.taczlabs.hud.crosshair.DotStyle;
import com.ztweaks.client.ThemeRegistry;
import com.ztweaks.client.ZtUi;
import com.ztweaks.config.ZtConfig;
import me.shedaniel.clothconfig2.api.AbstractConfigListEntry;
import me.shedaniel.clothconfig2.api.ConfigBuilder;
import me.shedaniel.clothconfig2.api.ConfigCategory;
import me.shedaniel.clothconfig2.api.ConfigEntryBuilder;
import me.shedaniel.clothconfig2.impl.builders.SubCategoryBuilder;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraftforge.common.ForgeConfigSpec;
import org.mods.gd656peek.Config;
import org.mods.gd656peek.PeekRestrictions;
import org.mods.gd656peek.ServerConfig;
import org.mods.gd656peek.client.PeekHandler;
import org.mods.gd656peek.compat.parcool.ParCoolCompat;
import org.mods.gd656peek.server.PeekServerRuntime;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Unified, human-centered 7-tab Cloth Config screen for
 * <b>Katuria's TacZ Experience Optimization</b>.
 * <p>
 * Layout philosophy:
 * <ul>
 *   <li>Tab 1: Crosshair &amp; Indicators (R6S kill X, hitmarker, ADS/3P tracking, dynamic crosshairs)</li>
 *   <li>Tab 2: Weapon Refit UI (Tarkov-style workbench, themes, orbit camera, virtual assembly)</li>
 *   <li>Tab 3: Tactical Peek Feel (core leaning controls, auto-peek, fine curve tuning)</li>
 *   <li>Tab 4: Recoil Curves (FPS Recoil Curves presets, sub-frame high-FPS eval, ADS/hipfire, per-class &amp; mode tuning)</li>
 *   <li>Tab 5: Tactical Animations (8-way tactical leg movement, running brake &amp; door-interaction hand reach)</li>
 *   <li>Tab 6: Camera &amp; Mod Synergy (ShoulderSurfing, CrosshairBobbingMod, TaCZ Tweaks, gd656killicon)</li>
 *   <li>Tab 7: Multiplayer &amp; Server Rules (peek permissions, corner brace, ParCool, 3-part hitboxes, door anim sync)</li>
 * </ul>
 */
public final class UnifiedConfigScreenFactory {
    private UnifiedConfigScreenFactory() {
    }

    public static Screen create(Screen parent) {
        Minecraft mc = Minecraft.getInstance();
        boolean remoteMultiplayer = mc.level != null && mc.getSingleplayerServer() == null;
        ServerConfig.Snapshot displayServer = remoteMultiplayer
                ? PeekHandler.getServerSnapshot()
                : ServerConfig.createSnapshot();

        ConfigBuilder builder = ConfigBuilder.create()
                .setParentScreen(parent)
                .setTitle(Component.translatable("config.katuria_tacz_opt.title"));
        ConfigEntryBuilder entry = builder.entryBuilder();

        MuzzleHeatDraft muzzleHeatDraft = MuzzleHeatDraft.captureCurrent();

        buildCrosshairAndIndicatorTab(builder, entry);
        buildRefitUiTab(builder, entry);
        buildPeekFeelTab(builder, entry);
        buildRecoilCurvesTab(builder, entry, muzzleHeatDraft);
        buildTacticalAnimationsTab(builder, entry);
        buildCameraAndSynergyTab(builder, entry);
        buildServerRulesTab(builder, entry, remoteMultiplayer, displayServer);

        builder.setSavingRunnable(() -> {
            ClientConfig.save();
            if (ZtConfig.SPEC.isLoaded()) {
                try {
                    ZtConfig.SPEC.save();
                } catch (IllegalStateException ignored) {
                }
            }
            ZtUi.refresh();

            Config.saveToSpecAndBake();
            RecoilCurveConfig.saveToSpecAndBake();
            HoldBreathConfig.saveToSpecAndBake();
            ThirdPersonGunTuckConfig.saveToSpecAndBake();
            muzzleHeatDraft.saveToConfig();
            LegMovementConfig.saveToSpecAndBake();
            RunBrakeConfig.saveToSpecAndBake();
            DoorAnimationConfig.saveClientToSpecAndBake();
            CalibrationConfig.saveClientToSpecAndBake();
            MagCheckConfig.saveToSpecAndBake();
            if (!remoteMultiplayer) {
                ServerConfig.saveToSpecAndBake();
                DoorAnimationConfig.saveCommonToSpecAndBake();
                CalibrationConfig.saveCommonToSpecAndBake();
                MinecraftServer integrated = mc.getSingleplayerServer();
                if (integrated != null) {
                    integrated.execute(() -> {
                        PeekServerRuntime.handleServerConfigReload(integrated);
                        DoorInteractionNetwork.broadcastGlobalState(
                                integrated,
                                DoorInteractionGlobalState.isServerEnabled(integrated)
                        );
                        CalibrationNetwork.broadcastPolicy(integrated);
                    });
                } else {
                    PeekHandler.updateServerConfigSnapshot(ServerConfig.createSnapshot());
                    DoorInteractionGlobalState.setClientServerAllowed(DoorAnimationConfig.serverAllowDoorAnimation);
                    CalibrationConfig.resetSyncedServerPolicy();
                }
            }
        });

        return builder.build();
    }

    // =========================================================================
    // Tab 1: Crosshair & Indicators
    // =========================================================================
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void buildCrosshairAndIndicatorTab(ConfigBuilder builder, ConfigEntryBuilder entry) {
        ConfigCategory tab = builder.getOrCreateCategory(Component.translatable("config.katuria_tacz_opt.tab.hud_indicator"));

        // Quick top-level switches
        tab.addEntry(entry.startBooleanToggle(
                        Component.translatable("config.taczlabs.indicator.enable"),
                        IndicatorConfig.enableCustomIndicator.get())
                .setDefaultValue(true)
                .setTooltip(Component.translatable("config.taczlabs.indicator.enable.desc"))
                .setSaveConsumer(IndicatorConfig.enableCustomIndicator::set)
                .build());
        tab.addEntry(entry.startBooleanToggle(
                        Component.translatable("config.taczlabs.hud.indicator_only_mode"),
                        HudConfig.indicatorOnlyMode.get())
                .setDefaultValue(false)
                .setTooltip(Component.translatable("config.taczlabs.hud.indicator_only_mode.desc"))
                .setSaveConsumer(HudConfig.indicatorOnlyMode::set)
                .build());
        tab.addEntry(entry.startBooleanToggle(
                        Component.translatable("config.taczlabs.hud.enable_tl_crosshair"),
                        HudConfig.ENABLE_TL_CROSSHAIR.get())
                .setDefaultValue(true)
                .setTooltip(Component.translatable("config.taczlabs.hud.enable_tl_crosshair.desc"))
                .setSaveConsumer(HudConfig.ENABLE_TL_CROSSHAIR::set)
                .build());
        tab.addEntry(entry.startBooleanToggle(
                        Component.translatable("config.taczlabs.hud.hide_when_screen_open"),
                        HudConfig.hideWhenScreenOpen.get())
                .setDefaultValue(true)
                .setTooltip(Component.translatable("config.taczlabs.hud.hide_when_screen_open.desc"))
                .setSaveConsumer(HudConfig.hideWhenScreenOpen::set)
                .build());

        // Sub: ADS Sight & Third-Person Hit Tracking
        SubCategoryBuilder tracking = entry.startSubCategory(
                Component.translatable("config.taczlabs.indicator.ads_group")
        ).setExpanded(true);
        tracking.add(entry.startBooleanToggle(
                        Component.translatable("config.taczlabs.indicator.ads_track_sight"),
                        IndicatorConfig.adsTrackTrueSight.get())
                .setDefaultValue(true)
                .setTooltip(Component.translatable("config.taczlabs.indicator.ads_track_sight.desc"))
                .setSaveConsumer(IndicatorConfig.adsTrackTrueSight::set)
                .build());
        tracking.add(entry.startDoubleField(
                        Component.translatable("config.taczlabs.indicator.ads_follow_strength"),
                        IndicatorConfig.adsSightFollowStrength.get())
                .setDefaultValue(1.0).setMin(0.0).setMax(1.5)
                .setTooltip(Component.translatable("config.taczlabs.indicator.ads_follow_strength.desc"))
                .setSaveConsumer(IndicatorConfig.adsSightFollowStrength::set)
                .build());
        tracking.add(entry.startDoubleField(
                        Component.translatable("config.taczlabs.indicator.ads_projection_dist"),
                        IndicatorConfig.adsSightProjectionDistance.get())
                .setDefaultValue(0.85).setMin(0.25).setMax(5.0)
                .setTooltip(Component.translatable("config.taczlabs.indicator.ads_projection_dist.desc"))
                .setSaveConsumer(IndicatorConfig.adsSightProjectionDistance::set)
                .build());
        tracking.add(entry.startBooleanToggle(
                        Component.translatable("config.taczlabs.indicator.tp_track_hit_pos"),
                        IndicatorConfig.thirdPersonTrackHitPosition.get())
                .setDefaultValue(true)
                .setTooltip(Component.translatable("config.taczlabs.indicator.tp_track_hit_pos.desc"))
                .setSaveConsumer(IndicatorConfig.thirdPersonTrackHitPosition::set)
                .build());
        tracking.add(entry.startBooleanToggle(
                        Component.translatable("config.taczlabs.indicator.tp_follow_moving"),
                        IndicatorConfig.thirdPersonFollowMovingTarget.get())
                .setDefaultValue(true)
                .setTooltip(Component.translatable("config.taczlabs.indicator.tp_follow_moving.desc"))
                .setSaveConsumer(IndicatorConfig.thirdPersonFollowMovingTarget::set)
                .build());
        tab.addEntry(tracking.build());

        // Sub: R6S Kill Indicator
        SubCategoryBuilder killSub = entry.startSubCategory(
                Component.translatable("config.taczlabs.indicator.kill_group")
        ).setExpanded(true);
        killSub.add(entry.startEnumSelector(
                        Component.translatable("config.taczlabs.indicator.kill_style"),
                        IndicatorConfig.KillIndicatorStyle.class,
                        IndicatorConfig.killStyle.get())
                .setDefaultValue(IndicatorConfig.KillIndicatorStyle.R6S_ENHANCED_HEADSHOT)
                .setTooltip(Component.translatable("config.taczlabs.indicator.kill_style.desc"))
                .setEnumNameProvider(v -> Component.translatable("config.taczlabs.indicator.kill_style." + v.name().toLowerCase(Locale.ROOT)))
                .setSaveConsumer(IndicatorConfig.killStyle::set)
                .build());
        killSub.add(entry.startEnumSelector(
                        Component.translatable("config.taczlabs.indicator.kill_anim_direction"),
                        IndicatorConfig.KillAnimDirection.class,
                        IndicatorConfig.killAnimDirection.get())
                .setDefaultValue(IndicatorConfig.KillAnimDirection.CONVERGE_INWARD)
                .setTooltip(Component.translatable("config.taczlabs.indicator.kill_anim_direction.desc"))
                .setEnumNameProvider(v -> Component.translatable("config.taczlabs.indicator.kill_anim_direction." + v.name().toLowerCase(Locale.ROOT)))
                .setSaveConsumer(IndicatorConfig.killAnimDirection::set)
                .build());
        killSub.add(entry.startIntSlider(
                        Component.translatable("config.taczlabs.indicator.kill_converge_duration_ms"),
                        IndicatorConfig.killConvergeDurationMs.get(), 40, 350)
                .setDefaultValue(135)
                .setTooltip(Component.translatable("config.taczlabs.indicator.kill_converge_duration_ms.desc"))
                .setSaveConsumer(IndicatorConfig.killConvergeDurationMs::set)
                .build());
        killSub.add(entry.startDoubleField(
                        Component.translatable("config.taczlabs.indicator.kill_converge_dist"),
                        IndicatorConfig.killConvergeDistance.get())
                .setDefaultValue(9.0).setMin(1.0).setMax(24.0)
                .setTooltip(Component.translatable("config.taczlabs.indicator.kill_converge_dist.desc"))
                .setSaveConsumer(IndicatorConfig.killConvergeDistance::set)
                .build());
        killSub.add(entry.startDoubleField(
                        Component.translatable("config.taczlabs.indicator.kill_edge_softness"),
                        IndicatorConfig.killEdgeSoftness.get())
                .setDefaultValue(1.15).setMin(0.0).setMax(3.5)
                .setTooltip(Component.translatable("config.taczlabs.indicator.kill_edge_softness.desc"))
                .setSaveConsumer(IndicatorConfig.killEdgeSoftness::set)
                .build());
        killSub.add(entry.startBooleanToggle(
                        Component.translatable("config.taczlabs.indicator.kill_sharp_tips"),
                        IndicatorConfig.killSharpTips.get())
                .setDefaultValue(true)
                .setTooltip(Component.translatable("config.taczlabs.indicator.kill_sharp_tips.desc"))
                .setSaveConsumer(IndicatorConfig.killSharpTips::set)
                .build());
        killSub.add(entry.startAlphaColorField(
                        Component.translatable("config.taczlabs.indicator.kill_color"),
                        IndicatorConfig.killColor.get())
                .setDefaultValue(0xFFEA2020)
                .setSaveConsumer(IndicatorConfig.killColor::set)
                .build());
        killSub.add(entry.startAlphaColorField(
                        Component.translatable("config.taczlabs.indicator.headshot_kill_color"),
                        IndicatorConfig.headshotKillColor.get())
                .setDefaultValue(0xFFFF2438)
                .setSaveConsumer(IndicatorConfig.headshotKillColor::set)
                .build());
        killSub.add(entry.startIntSlider(
                        Component.translatable("config.taczlabs.indicator.kill_duration_ms"),
                        IndicatorConfig.killDurationMs.get(), 150, 1000)
                .setDefaultValue(460)
                .setSaveConsumer(IndicatorConfig.killDurationMs::set)
                .build());
        killSub.add(entry.startIntSlider(
                        Component.translatable("config.taczlabs.indicator.kill_fade_out_duration_ms"),
                        IndicatorConfig.killFadeOutDurationMs.get(), 0, 600)
                .setDefaultValue(210)
                .setTooltip(Component.translatable("config.taczlabs.indicator.kill_fade_out_duration_ms.desc"))
                .setSaveConsumer(IndicatorConfig.killFadeOutDurationMs::set)
                .build());
        killSub.add(entry.startDoubleField(
                        Component.translatable("config.taczlabs.indicator.kill_arm_length"),
                        IndicatorConfig.killArmLength.get())
                .setDefaultValue(8.5).setMin(3.0).setMax(18.0)
                .setSaveConsumer(IndicatorConfig.killArmLength::set)
                .build());
        killSub.add(entry.startDoubleField(
                        Component.translatable("config.taczlabs.indicator.kill_thickness"),
                        IndicatorConfig.killThickness.get())
                .setDefaultValue(2.0).setMin(0.8).setMax(5.0)
                .setSaveConsumer(IndicatorConfig.killThickness::set)
                .build());
        killSub.add(entry.startDoubleField(
                        Component.translatable("config.taczlabs.indicator.kill_inner_gap"),
                        IndicatorConfig.killInnerGap.get())
                .setDefaultValue(1.8).setMin(0.0).setMax(10.0)
                .setSaveConsumer(IndicatorConfig.killInnerGap::set)
                .build());
        killSub.add(entry.startDoubleField(
                        Component.translatable("config.taczlabs.indicator.kill_ads_scale"),
                        IndicatorConfig.killAdsScale.get())
                .setDefaultValue(0.92).setMin(0.5).setMax(1.5)
                .setSaveConsumer(IndicatorConfig.killAdsScale::set)
                .build());
        killSub.add(entry.startBooleanToggle(
                        Component.translatable("config.taczlabs.indicator.kill_impact_echo"),
                        IndicatorConfig.killImpactEcho.get())
                .setDefaultValue(true)
                .setTooltip(Component.translatable("config.taczlabs.indicator.kill_impact_echo.desc"))
                .setSaveConsumer(IndicatorConfig.killImpactEcho::set)
                .build());
        killSub.add(entry.startBooleanToggle(
                        Component.translatable("config.taczlabs.indicator.kill_outline"),
                        IndicatorConfig.killOutlineEnabled.get())
                .setDefaultValue(true)
                .setSaveConsumer(IndicatorConfig.killOutlineEnabled::set)
                .build());
        killSub.add(entry.startIntSlider(
                        Component.translatable("config.taczlabs.indicator.kill_outline_alpha"),
                        IndicatorConfig.killOutlineAlpha.get(), 0, 255)
                .setDefaultValue(175)
                .setSaveConsumer(IndicatorConfig.killOutlineAlpha::set)
                .build());
        killSub.add(entry.startBooleanToggle(
                        Component.translatable("config.taczlabs.indicator.kill_overrides_hit"),
                        IndicatorConfig.killOverridesHit.get())
                .setDefaultValue(true)
                .setTooltip(Component.translatable("config.taczlabs.indicator.kill_overrides_hit.desc"))
                .setSaveConsumer(IndicatorConfig.killOverridesHit::set)
                .build());
        tab.addEntry(killSub.build());

        // Sub: Enhanced Hit Indicator (collapsed by default for cleanliness)
        SubCategoryBuilder hitSub = entry.startSubCategory(
                Component.translatable("config.taczlabs.indicator.hit_group")
        ).setExpanded(false);
        hitSub.add(entry.startAlphaColorField(
                        Component.translatable("config.taczlabs.indicator.hit_color"),
                        IndicatorConfig.hitColor.get())
                .setDefaultValue(0xF2FFFFFF)
                .setSaveConsumer(IndicatorConfig.hitColor::set)
                .build());
        hitSub.add(entry.startAlphaColorField(
                        Component.translatable("config.taczlabs.indicator.headshot_hit_color"),
                        IndicatorConfig.headshotHitColor.get())
                .setDefaultValue(0xFFFFA826)
                .setSaveConsumer(IndicatorConfig.headshotHitColor::set)
                .build());
        hitSub.add(entry.startIntSlider(
                        Component.translatable("config.taczlabs.indicator.hit_duration_ms"),
                        IndicatorConfig.hitDurationMs.get(), 100, 800)
                .setDefaultValue(260)
                .setSaveConsumer(IndicatorConfig.hitDurationMs::set)
                .build());
        hitSub.add(entry.startDoubleField(
                        Component.translatable("config.taczlabs.indicator.hit_arm_length"),
                        IndicatorConfig.hitArmLength.get())
                .setDefaultValue(5.0).setMin(2.0).setMax(14.0)
                .setSaveConsumer(IndicatorConfig.hitArmLength::set)
                .build());
        hitSub.add(entry.startDoubleField(
                        Component.translatable("config.taczlabs.indicator.hit_thickness"),
                        IndicatorConfig.hitThickness.get())
                .setDefaultValue(1.25).setMin(0.5).setMax(4.0)
                .setSaveConsumer(IndicatorConfig.hitThickness::set)
                .build());
        hitSub.add(entry.startDoubleField(
                        Component.translatable("config.taczlabs.indicator.hit_base_gap"),
                        IndicatorConfig.hitBaseGap.get())
                .setDefaultValue(3.0).setMin(0.5).setMax(16.0)
                .setSaveConsumer(IndicatorConfig.hitBaseGap::set)
                .build());
        hitSub.add(entry.startBooleanToggle(
                        Component.translatable("config.taczlabs.indicator.hit_adapt_crosshair"),
                        IndicatorConfig.hitAdaptToCrosshair.get())
                .setDefaultValue(true)
                .setTooltip(Component.translatable("config.taczlabs.indicator.hit_adapt_crosshair.desc"))
                .setSaveConsumer(IndicatorConfig.hitAdaptToCrosshair::set)
                .build());
        hitSub.add(entry.startDoubleField(
                        Component.translatable("config.taczlabs.indicator.hit_adapt_ratio"),
                        IndicatorConfig.hitCrosshairAdaptRatio.get())
                .setDefaultValue(0.35).setMin(0.0).setMax(1.0)
                .setSaveConsumer(IndicatorConfig.hitCrosshairAdaptRatio::set)
                .build());
        hitSub.add(entry.startDoubleField(
                        Component.translatable("config.taczlabs.indicator.hit_ads_scale"),
                        IndicatorConfig.hitAdsScale.get())
                .setDefaultValue(0.85).setMin(0.4).setMax(1.5)
                .setSaveConsumer(IndicatorConfig.hitAdsScale::set)
                .build());
        hitSub.add(entry.startDoubleField(
                        Component.translatable("config.taczlabs.indicator.hit_punch"),
                        IndicatorConfig.hitPunchAmount.get())
                .setDefaultValue(2.6).setMin(0.0).setMax(8.0)
                .setSaveConsumer(IndicatorConfig.hitPunchAmount::set)
                .build());
        hitSub.add(entry.startBooleanToggle(
                        Component.translatable("config.taczlabs.indicator.hit_outline"),
                        IndicatorConfig.hitOutlineEnabled.get())
                .setDefaultValue(true)
                .setSaveConsumer(IndicatorConfig.hitOutlineEnabled::set)
                .build());
        hitSub.add(entry.startIntSlider(
                        Component.translatable("config.taczlabs.indicator.hit_outline_alpha"),
                        IndicatorConfig.hitOutlineAlpha.get(), 0, 255)
                .setDefaultValue(155)
                .setSaveConsumer(IndicatorConfig.hitOutlineAlpha::set)
                .build());
        tab.addEntry(hitSub.build());

        // Sub: Dynamic Crosshair Style & Spread (collapsed by default)
        SubCategoryBuilder crosshairSub = entry.startSubCategory(
                Component.translatable("config.katuria_tacz_opt.sub.crosshair_appearance")
        ).setExpanded(false);
        crosshairSub.add(entry.startAlphaColorField(
                        Component.translatable("config.taczlabs.hud.crosshair_argb"),
                        HudConfig.color.get())
                .setDefaultValue(0xE6FFFFCC)
                .setTooltip(Component.translatable("config.taczlabs.hud.crosshair_argb.desc"))
                .setSaveConsumer(argb -> {
                    HudConfig.color.set(argb);
                    HudConfig.A.set((argb >>> 24) & 0xFF);
                    HudConfig.R.set((argb >>> 16) & 0xFF);
                    HudConfig.G.set((argb >>> 8) & 0xFF);
                    HudConfig.B.set(argb & 0xFF);
                })
                .build());
        crosshairSub.add(entry.startIntSlider(
                        Component.translatable("config.taczlabs.hud.shadow_alpha"),
                        HudConfig.shadowAlpha.get(), 0, 255)
                .setDefaultValue(128)
                .setTooltip(Component.translatable("config.taczlabs.hud.shadow_alpha.desc"))
                .setSaveConsumer(HudConfig.shadowAlpha::set)
                .build());
        crosshairSub.add(entry.startIntSlider(
                        Component.translatable("config.taczlabs.hud.shadow_offset"),
                        HudConfig.shadowOffset.get(), 0, 3)
                .setDefaultValue(1)
                .setTooltip(Component.translatable("config.taczlabs.hud.shadow_offset.desc"))
                .setSaveConsumer(HudConfig.shadowOffset::set)
                .build());
        crosshairSub.add(entry.startBooleanToggle(
                        Component.translatable("config.taczlabs.hud.smooth_ads_fade"),
                        HudConfig.smoothAdsFade.get())
                .setDefaultValue(true)
                .setTooltip(Component.translatable("config.taczlabs.hud.smooth_ads_fade.desc"))
                .setSaveConsumer(HudConfig.smoothAdsFade::set)
                .build());
        crosshairSub.add(entry.startEnumSelector(
                        Component.translatable("config.taczlabs.hud.spread_type"),
                        CrosshairRender.SpreadType.class,
                        HudConfig.spreadTypes.get())
                .setDefaultValue(HudConfig.spreadTypes.getDefault())
                .setTooltip(Component.translatable("config.taczlabs.hud.spread_type.desc"))
                .setEnumNameProvider(v -> Component.translatable("config.taczlabs.hud.spread_type." + v.name().toLowerCase(Locale.ROOT)))
                .setSaveConsumer(HudConfig.spreadTypes::set)
                .build());
        crosshairSub.add(entry.startIntSlider(
                        Component.translatable("config.taczlabs.hud.max_spread"),
                        HudConfig.maxSpread.get(), 0, 50)
                .setDefaultValue(30)
                .setTooltip(Component.translatable("config.taczlabs.hud.max_spread.desc"))
                .setSaveConsumer(HudConfig.maxSpread::set)
                .build());
        crosshairSub.add(entry.startIntSlider(
                        Component.translatable("config.taczlabs.hud.anim_speed"),
                        HudConfig.animSpeed.get(), 10, 30)
                .setDefaultValue(20)
                .setTooltip(Component.translatable("config.taczlabs.hud.anim_speed.desc"))
                .setSaveConsumer(HudConfig.animSpeed::set)
                .build());
        crosshairSub.add(entry.startBooleanToggle(
                        Component.translatable("config.taczlabs.hud.shooting_spread"),
                        HudConfig.shootingSpread.get())
                .setDefaultValue(true)
                .setTooltip(Component.translatable("config.taczlabs.hud.shooting_spread.desc"))
                .setSaveConsumer(HudConfig.shootingSpread::set)
                .build());
        crosshairSub.add(entry.startEnumSelector(
                        Component.translatable("config.taczlabs.hud.gun.crosshair.dotstyle"),
                        DotStyle.class,
                        HudConfig.dotStyle.get())
                .setDefaultValue(HudConfig.dotStyle.getDefault())
                .setTooltip(Component.translatable("config.taczlabs.hud.gun.crosshair.dotstyle.desc"))
                .setEnumNameProvider(v -> Component.translatable("config.taczlabs.hud.gun.crosshair.dotstyle." + v.name().toLowerCase(Locale.ROOT)))
                .setSaveConsumer(HudConfig.dotStyle::set)
                .build());

        // Per-weapon crosshair mapping
        crosshairSub.add(buildWeaponSelector(entry, "config.taczlabs.hud.gun.crosshair.pistol", HudConfig.pistolCrosshair));
        crosshairSub.add(buildWeaponSelector(entry, "config.taczlabs.hud.gun.crosshair.smg", HudConfig.smgCrosshair));
        crosshairSub.add(buildWeaponSelector(entry, "config.taczlabs.hud.gun.crosshair.rifle", HudConfig.rifleCrosshair));
        crosshairSub.add(buildWeaponSelector(entry, "config.taczlabs.hud.gun.crosshair.mg", HudConfig.mgCrosshair));
        crosshairSub.add(buildWeaponSelector(entry, "config.taczlabs.hud.gun.crosshair.sniper", HudConfig.sniperCrosshair));
        crosshairSub.add(buildWeaponSelector(entry, "config.taczlabs.hud.gun.crosshair.shotgun", HudConfig.shotgunCrosshair));
        crosshairSub.add(buildWeaponSelector(entry, "config.taczlabs.hud.gun.crosshair.rpg", HudConfig.rpgCrosshair));

        List<String> currentCustomRules = new ArrayList<>();
        for (String rule : HudConfig.customCrosshairs.get()) {
            currentCustomRules.add(rule);
        }
        crosshairSub.add(entry.startStrList(
                        Component.translatable("config.taczlabs.hud.custom_crosshairs"),
                        currentCustomRules)
                .setDefaultValue(List.of())
                .setTooltip(Component.translatable("config.taczlabs.hud.custom_crosshairs.desc"))
                .setSaveConsumer(HudConfig.customCrosshairs::set)
                .build());

        // Per-shape geometry sub-entries
        List<AbstractConfigListEntry<?>> geomEntries = new ArrayList<>();
        geomEntries.add(entry.startIntSlider(Component.translatable("config.katuria_tacz_opt.crosshair.cross_radius"), HudConfig.crosshairRadius.get(), 0, 10)
                .setDefaultValue(5).setSaveConsumer(HudConfig.crosshairRadius::set).build());
        geomEntries.add(entry.startIntSlider(Component.translatable("config.katuria_tacz_opt.crosshair.cross_length"), HudConfig.crosshairLength.get(), 1, 20)
                .setDefaultValue(6).setSaveConsumer(HudConfig.crosshairLength::set).build());
        geomEntries.add(entry.startIntSlider(Component.translatable("config.katuria_tacz_opt.crosshair.cross_width"), HudConfig.crosshairWidth.get(), 1, 10)
                .setDefaultValue(1).setSaveConsumer(HudConfig.crosshairWidth::set).build());
        geomEntries.add(entry.startIntSlider(Component.translatable("config.katuria_tacz_opt.crosshair.rect_radius"), HudConfig.rectCrosshairRadius.get(), 0, 20)
                .setDefaultValue(10).setSaveConsumer(HudConfig.rectCrosshairRadius::set).build());
        geomEntries.add(entry.startIntSlider(Component.translatable("config.katuria_tacz_opt.crosshair.rect_length"), HudConfig.rectCrosshairLength.get(), 1, 20)
                .setDefaultValue(6).setSaveConsumer(HudConfig.rectCrosshairLength::set).build());
        geomEntries.add(entry.startIntSlider(Component.translatable("config.katuria_tacz_opt.crosshair.rect_width"), HudConfig.rectCrosshairWidth.get(), 1, 10)
                .setDefaultValue(1).setSaveConsumer(HudConfig.rectCrosshairWidth::set).build());
        geomEntries.add(entry.startIntSlider(Component.translatable("config.katuria_tacz_opt.crosshair.ra_radius"), HudConfig.rightAngleCrosshairRadius.get(), 0, 10)
                .setDefaultValue(4).setSaveConsumer(HudConfig.rightAngleCrosshairRadius::set).build());
        geomEntries.add(entry.startIntSlider(Component.translatable("config.katuria_tacz_opt.crosshair.ra_width"), HudConfig.rightAngleCrosshairWidth.get(), 1, 5)
                .setDefaultValue(1).setSaveConsumer(HudConfig.rightAngleCrosshairWidth::set).build());
        geomEntries.add(entry.startIntSlider(Component.translatable("config.katuria_tacz_opt.crosshair.arc_radius"), HudConfig.arcCrosshairRadius.get(), 0, 20)
                .setDefaultValue(8).setSaveConsumer(HudConfig.arcCrosshairRadius::set).build());
        geomEntries.add(entry.startIntSlider(Component.translatable("config.katuria_tacz_opt.crosshair.arc_length"), HudConfig.arcCrosshairLength.get(), 1, 20)
                .setDefaultValue(6).setSaveConsumer(HudConfig.arcCrosshairLength::set).build());
        geomEntries.add(entry.startIntSlider(Component.translatable("config.katuria_tacz_opt.crosshair.arc_width"), HudConfig.arcCrosshairWidth.get(), 1, 10)
                .setDefaultValue(2).setSaveConsumer(HudConfig.arcCrosshairWidth::set).build());

        crosshairSub.add(entry.startSubCategory(
                        Component.translatable("config.taczlabs.hud.crosshair.each_crosshair_prop"),
                        (List<AbstractConfigListEntry>) (List<?>) geomEntries)
                .setTooltip(Component.translatable("config.taczlabs.hud.crosshair.each_crosshair_prop.desc"))
                .setExpanded(false)
                .build());

        tab.addEntry(crosshairSub.build());
    }

    // =========================================================================
    // Tab 2: Weapon Refit UI (Z-Tweaks Tarkov Workbench)
    // =========================================================================
    private static void buildRefitUiTab(ConfigBuilder builder, ConfigEntryBuilder entry) {
        ConfigCategory tab = builder.getOrCreateCategory(Component.translatable("config.katuria_tacz_opt.tab.refit_ui"));

        tab.addEntry(entry.startBooleanToggle(
                        Component.translatable("config.katuria_tacz_opt.refit.takeover"),
                        ZtConfig.TAKEOVER.get())
                .setDefaultValue(true)
                .setTooltip(Component.translatable("config.katuria_tacz_opt.refit.takeover.desc"))
                .setSaveConsumer(ZtConfig.TAKEOVER::set)
                .build());

        List<String> themeIds = ThemeRegistry.ids();
        if (!themeIds.isEmpty()) {
            String currentTheme = ThemeRegistry.resolve(ZtConfig.THEME.get()).theme().id();
            String defaultTheme = themeIds.contains("tarkov") ? "tarkov" : themeIds.get(0);
            tab.addEntry(entry.startSelector(
                            Component.translatable("config.katuria_tacz_opt.refit.theme"),
                            themeIds.toArray(new String[0]),
                            currentTheme)
                    .setDefaultValue(defaultTheme)
                    .setNameProvider(ThemeRegistry::displayName)
                    .setTooltip(Component.translatable("config.katuria_tacz_opt.refit.theme.desc"))
                    .setSaveConsumer(ZtConfig.THEME::set)
                    .build());
        }

        tab.addEntry(entry.startBooleanToggle(
                        Component.translatable("config.katuria_tacz_opt.refit.survival_owned_only"),
                        ZtConfig.SURVIVAL_OWNED_ONLY.get())
                .setDefaultValue(true)
                .setTooltip(Component.translatable("config.katuria_tacz_opt.refit.survival_owned_only.desc"))
                .setSaveConsumer(ZtConfig.SURVIVAL_OWNED_ONLY::set)
                .build());
        tab.addEntry(entry.startBooleanToggle(
                        Component.translatable("config.katuria_tacz_opt.refit.orbit_camera"),
                        ZtConfig.ORBIT_CAMERA.get())
                .setDefaultValue(true)
                .setTooltip(Component.translatable("config.katuria_tacz_opt.refit.orbit_camera.desc"))
                .setSaveConsumer(ZtConfig.ORBIT_CAMERA::set)
                .build());
        tab.addEntry(entry.startBooleanToggle(
                        Component.translatable("config.katuria_tacz_opt.refit.virtual_assembly"),
                        ZtConfig.VIRTUAL_ASSEMBLY.get())
                .setDefaultValue(true)
                .setTooltip(Component.translatable("config.katuria_tacz_opt.refit.virtual_assembly.desc"))
                .setSaveConsumer(ZtConfig.VIRTUAL_ASSEMBLY::set)
                .build());

        // Sub: Visuals & Effects
        SubCategoryBuilder lookSub = entry.startSubCategory(
                Component.translatable("config.katuria_tacz_opt.sub.refit_look")
        ).setExpanded(true);
        lookSub.add(entry.startColorField(
                        Component.translatable("config.katuria_tacz_opt.refit.accent_color"),
                        ZtConfig.THEME_ACCENT.get() & 0xFFFFFF)
                .setDefaultValue(0x55FFFF)
                .setTooltip(Component.translatable("config.katuria_tacz_opt.refit.accent_color.desc"))
                .setSaveConsumer(rgb -> ZtConfig.THEME_ACCENT.set(rgb & 0xFFFFFF))
                .build());
        lookSub.add(entry.startEnumSelector(
                        Component.translatable("config.katuria_tacz_opt.refit.motion"),
                        ZtConfig.Motion.class,
                        ZtConfig.MOTION.get())
                .setDefaultValue(ZtConfig.Motion.FULL)
                .setTooltip(Component.translatable("config.katuria_tacz_opt.refit.motion.desc"))
                .setEnumNameProvider(v -> Component.translatable("config.katuria_tacz_opt.enum.motion." + v.name().toLowerCase(Locale.ROOT)))
                .setSaveConsumer(ZtConfig.MOTION::set)
                .build());
        lookSub.add(entry.startBooleanToggle(
                        Component.translatable("config.katuria_tacz_opt.refit.blur"),
                        ZtConfig.BLUR.get())
                .setDefaultValue(true)
                .setTooltip(Component.translatable("config.katuria_tacz_opt.refit.blur.desc"))
                .setSaveConsumer(ZtConfig.BLUR::set)
                .build());
        lookSub.add(entry.startIntSlider(
                        Component.translatable("config.katuria_tacz_opt.refit.blur_fade_in_ms"),
                        ZtConfig.BLUR_FADE_IN_MS.get(), 0, 600)
                .setDefaultValue(200)
                .setTooltip(Component.translatable("config.katuria_tacz_opt.refit.blur_fade_in_ms.desc"))
                .setSaveConsumer(ZtConfig.BLUR_FADE_IN_MS::set)
                .build());
        lookSub.add(entry.startIntSlider(
                        Component.translatable("config.katuria_tacz_opt.refit.blur_fade_out_ms"),
                        ZtConfig.BLUR_FADE_OUT_MS.get(), 0, 600)
                .setDefaultValue(180)
                .setTooltip(Component.translatable("config.katuria_tacz_opt.refit.blur_fade_out_ms.desc"))
                .setSaveConsumer(ZtConfig.BLUR_FADE_OUT_MS::set)
                .build());
        lookSub.add(entry.startEnumSelector(
                        Component.translatable("config.katuria_tacz_opt.refit.pros_cons_mode"),
                        ZtConfig.ProsConsMode.class,
                        ZtConfig.PROS_CONS_MODE.get())
                .setDefaultValue(ZtConfig.ProsConsMode.DELTA)
                .setTooltip(Component.translatable("config.katuria_tacz_opt.refit.pros_cons_mode.desc"))
                .setEnumNameProvider(v -> Component.translatable("config.katuria_tacz_opt.enum.pros_cons." + v.name().toLowerCase(Locale.ROOT)))
                .setSaveConsumer(ZtConfig.PROS_CONS_MODE::set)
                .build());
        tab.addEntry(lookSub.build());

        // Sub: [Experimental] Attachment Rail & AR Buffer-Tube Calibration
        SubCategoryBuilder calibrationSub = entry.startSubCategory(
                Component.translatable("config.katuria_tacz_opt.sub.calibration")
        ).setExpanded(true);
        calibrationSub.add(entry.startTextDescription(
                Component.translatable("config.katuria_tacz_opt.calibration.experimental_notice")
        ).build());
        calibrationSub.add(entry.startBooleanToggle(
                        Component.translatable("config.katuria_tacz_opt.calibration.enabled"),
                        CalibrationConfig.clientEnabled)
                .setDefaultValue(true)
                .setTooltip(Component.translatable("config.katuria_tacz_opt.calibration.enabled.desc"))
                .setSaveConsumer(v -> CalibrationConfig.clientEnabled = v)
                .build());
        calibrationSub.add(entry.startBooleanToggle(
                        Component.translatable("config.katuria_tacz_opt.calibration.snap_notches"),
                        CalibrationConfig.snapToNotches)
                .setDefaultValue(false)
                .setTooltip(Component.translatable("config.katuria_tacz_opt.calibration.snap_notches.desc"))
                .setSaveConsumer(v -> CalibrationConfig.snapToNotches = v)
                .build());
        calibrationSub.add(entry.startBooleanToggle(
                        Component.translatable("config.katuria_tacz_opt.calibration.grip_hand_follow"),
                        CalibrationConfig.gripLeftHandFollow)
                .setDefaultValue(true)
                .setTooltip(Component.translatable("config.katuria_tacz_opt.calibration.grip_hand_follow.desc"))
                .setSaveConsumer(v -> CalibrationConfig.gripLeftHandFollow = v)
                .build());
        calibrationSub.add(entry.startDoubleField(
                        Component.translatable("config.katuria_tacz_opt.calibration.grip_hand_strength"),
                        CalibrationConfig.gripLeftHandFollowStrength)
                .setDefaultValue(0.85).setMin(0.0).setMax(1.0)
                .setTooltip(Component.translatable("config.katuria_tacz_opt.calibration.grip_hand_strength.desc"))
                .setSaveConsumer(v -> CalibrationConfig.gripLeftHandFollowStrength = v)
                .build());
        tab.addEntry(calibrationSub.build());

        // Sub: Orbit Camera Tuning & Diagnostics (collapsed by default)
        SubCategoryBuilder orbitDebugSub = entry.startSubCategory(
                Component.translatable("config.katuria_tacz_opt.sub.refit_camera_debug")
        ).setExpanded(false);
        orbitDebugSub.add(entry.startEnumSelector(
                        Component.translatable("config.katuria_tacz_opt.refit.pivot_source"),
                        ZtConfig.PivotSource.class,
                        ZtConfig.PIVOT_SOURCE.get())
                .setDefaultValue(ZtConfig.PivotSource.ROOT_PIVOT)
                .setTooltip(Component.translatable("config.katuria_tacz_opt.refit.pivot_source.desc"))
                .setEnumNameProvider(v -> Component.translatable("config.katuria_tacz_opt.enum.pivot." + v.name().toLowerCase(Locale.ROOT)))
                .setSaveConsumer(ZtConfig.PIVOT_SOURCE::set)
                .build());
        orbitDebugSub.add(entry.startDoubleField(
                        Component.translatable("config.katuria_tacz_opt.refit.pivot_offset_y"),
                        ZtConfig.PIVOT_OFFSET_Y.get())
                .setDefaultValue(0.0).setMin(-1.0).setMax(1.0)
                .setSaveConsumer(ZtConfig.PIVOT_OFFSET_Y::set)
                .build());
        orbitDebugSub.add(entry.startDoubleField(
                        Component.translatable("config.katuria_tacz_opt.refit.yaw_speed"),
                        ZtConfig.YAW_SPEED.get())
                .setDefaultValue(360.0).setMin(1.0).setMax(1440.0)
                .setSaveConsumer(ZtConfig.YAW_SPEED::set)
                .build());
        orbitDebugSub.add(entry.startDoubleField(
                        Component.translatable("config.katuria_tacz_opt.refit.roll_speed"),
                        ZtConfig.ROLL_SPEED.get())
                .setDefaultValue(360.0).setMin(1.0).setMax(1440.0)
                .setSaveConsumer(ZtConfig.ROLL_SPEED::set)
                .build());
        orbitDebugSub.add(entry.startDoubleField(
                        Component.translatable("config.katuria_tacz_opt.refit.pan_speed"),
                        ZtConfig.PAN_SPEED.get())
                .setDefaultValue(1.0).setMin(0.1).setMax(8.0)
                .setSaveConsumer(ZtConfig.PAN_SPEED::set)
                .build());
        orbitDebugSub.add(entry.startDoubleField(
                        Component.translatable("config.katuria_tacz_opt.refit.zoom_step"),
                        ZtConfig.ZOOM_STEP.get())
                .setDefaultValue(0.15).setMin(0.01).setMax(1.0)
                .setSaveConsumer(ZtConfig.ZOOM_STEP::set)
                .build());
        orbitDebugSub.add(entry.startBooleanToggle(
                        Component.translatable("config.katuria_tacz_opt.refit.debug_hud"),
                        ZtConfig.DEBUG_HUD.get())
                .setDefaultValue(false)
                .setSaveConsumer(ZtConfig.DEBUG_HUD::set)
                .build());
        orbitDebugSub.add(entry.startBooleanToggle(
                        Component.translatable("config.katuria_tacz_opt.refit.debug_samples"),
                        ZtConfig.DEBUG_SAMPLES.get())
                .setDefaultValue(false)
                .setSaveConsumer(ZtConfig.DEBUG_SAMPLES::set)
                .build());
        orbitDebugSub.add(entry.startBooleanToggle(
                        Component.translatable("config.katuria_tacz_opt.refit.debug_native_bars"),
                        ZtConfig.DEBUG_NATIVE_BARS.get())
                .setDefaultValue(false)
                .setSaveConsumer(ZtConfig.DEBUG_NATIVE_BARS::set)
                .build());
        orbitDebugSub.add(entry.startBooleanToggle(
                        Component.translatable("config.katuria_tacz_opt.refit.debug_camera_hotkey"),
                        ZtConfig.DEBUG_CAMERA_HOTKEY.get())
                .setDefaultValue(false)
                .setSaveConsumer(ZtConfig.DEBUG_CAMERA_HOTKEY::set)
                .build());
        tab.addEntry(orbitDebugSub.build());
    }

    // =========================================================================
    // Tab 3: Tactical Peek Feel (GD656Peek Core Controls + Auto-Peek)
    // =========================================================================
    private static void buildPeekFeelTab(ConfigBuilder builder, ConfigEntryBuilder entry) {
        ConfigCategory tab = builder.getOrCreateCategory(Component.translatable("config.katuria_tacz_opt.tab.peek_feel"));

        tab.addEntry(entry.startEnumSelector(
                        Component.translatable("gd656peek.config.peekInputMode"),
                        Config.PeekInputMode.class,
                        Config.peekInputMode)
                .setDefaultValue(Config.PeekInputMode.HOLD)
                .setEnumNameProvider(v -> Component.translatable("gd656peek.enum.input_mode." + ((Config.PeekInputMode) v).id))
                .setTooltip(Component.translatable("gd656peek.config.peekInputMode.tooltip"))
                .setSaveConsumer(v -> Config.peekInputMode = v)
                .build());
        tab.addEntry(entry.startDoubleField(Component.translatable("gd656peek.config.leanAngle"), Config.leanAngle)
                .setDefaultValue(13.5).setMin(0.0).setMax(30.0)
                .setTooltip(Component.translatable("gd656peek.config.leanAngle.tooltip"))
                .setSaveConsumer(v -> Config.leanAngle = v)
                .build());
        tab.addEntry(entry.startDoubleField(Component.translatable("gd656peek.config.peekInDurationSeconds"), Config.peekInDurationSeconds)
                .setDefaultValue(0.28).setMin(0.02).setMax(1.50)
                .setTooltip(Component.translatable("gd656peek.config.peekInDurationSeconds.tooltip"))
                .setSaveConsumer(v -> Config.peekInDurationSeconds = v)
                .build());
        tab.addEntry(entry.startDoubleField(Component.translatable("gd656peek.config.peekOutDurationSeconds"), Config.peekOutDurationSeconds)
                .setDefaultValue(0.24).setMin(0.02).setMax(1.50)
                .setTooltip(Component.translatable("gd656peek.config.peekOutDurationSeconds.tooltip"))
                .setSaveConsumer(v -> Config.peekOutDurationSeconds = v)
                .build());
        tab.addEntry(entry.startBooleanToggle(Component.translatable("gd656peek.config.frameRateIndependentVisual"), Config.frameRateIndependentVisual)
                .setDefaultValue(true)
                .setTooltip(Component.translatable("gd656peek.config.frameRateIndependentVisual.tooltip"))
                .setSaveConsumer(v -> Config.frameRateIndependentVisual = v)
                .build());
        tab.addEntry(entry.startBooleanToggle(Component.translatable("gd656peek.config.wallClearanceLimitEnabled"), Config.wallClearanceLimitEnabled)
                .setDefaultValue(true)
                .setTooltip(Component.translatable("gd656peek.config.wallClearanceLimitEnabled.tooltip"))
                .setSaveConsumer(v -> Config.wallClearanceLimitEnabled = v)
                .build());

        // Sub: Smart Cover Auto-Peek
        SubCategoryBuilder autoSub = entry.startSubCategory(
                Component.translatable("gd656peek.config.tab.autopeek")
        ).setExpanded(true);
        autoSub.add(entry.startBooleanToggle(Component.translatable("gd656peek.config.autoPeekEnabled"), Config.autoPeekEnabled)
                .setDefaultValue(true)
                .setTooltip(Component.translatable("gd656peek.config.autoPeekEnabled.tooltip"))
                .setSaveConsumer(v -> Config.autoPeekEnabled = v)
                .build());
        autoSub.add(entry.startBooleanToggle(Component.translatable("gd656peek.config.autoPeekRequireAim"), Config.autoPeekRequireAim)
                .setDefaultValue(true)
                .setTooltip(Component.translatable("gd656peek.config.autoPeekRequireAim.tooltip"))
                .setSaveConsumer(v -> Config.autoPeekRequireAim = v)
                .build());
        autoSub.add(entry.startBooleanToggle(Component.translatable("gd656peek.config.autoPeekAllowCrouch"), Config.autoPeekAllowCrouch)
                .setDefaultValue(true)
                .setTooltip(Component.translatable("gd656peek.config.autoPeekAllowCrouch.tooltip"))
                .setSaveConsumer(v -> Config.autoPeekAllowCrouch = v)
                .build());
        autoSub.add(entry.startBooleanToggle(Component.translatable("gd656peek.config.autoPeekAllowStanding"), Config.autoPeekAllowStanding)
                .setDefaultValue(false)
                .setTooltip(Component.translatable("gd656peek.config.autoPeekAllowStanding.tooltip"))
                .setSaveConsumer(v -> Config.autoPeekAllowStanding = v)
                .build());
        autoSub.add(entry.startBooleanToggle(Component.translatable("gd656peek.config.autoPeekAllowProne"), Config.autoPeekAllowProne)
                .setDefaultValue(false)
                .setTooltip(Component.translatable("gd656peek.config.autoPeekAllowProne.tooltip"))
                .setSaveConsumer(v -> Config.autoPeekAllowProne = v)
                .build());
        autoSub.add(entry.startDoubleField(Component.translatable("gd656peek.config.autoPeekDetectDistance"), Config.autoPeekDetectDistance)
                .setDefaultValue(1.15).setMin(0.40).setMax(2.50)
                .setTooltip(Component.translatable("gd656peek.config.autoPeekDetectDistance.tooltip"))
                .setSaveConsumer(v -> Config.autoPeekDetectDistance = v)
                .build());
        autoSub.add(entry.startDoubleField(Component.translatable("gd656peek.config.autoPeekAimThreshold"), Config.autoPeekAimThreshold)
                .setDefaultValue(0.35).setMin(0.10).setMax(1.00)
                .setTooltip(Component.translatable("gd656peek.config.autoPeekAimThreshold.tooltip"))
                .setSaveConsumer(v -> Config.autoPeekAimThreshold = v)
                .build());
        autoSub.add(entry.startIntSlider(Component.translatable("gd656peek.config.autoPeekConfirmMs"), Config.autoPeekConfirmMs, 0, 400)
                .setDefaultValue(80)
                .setTooltip(Component.translatable("gd656peek.config.autoPeekConfirmMs.tooltip"))
                .setSaveConsumer(v -> Config.autoPeekConfirmMs = v)
                .build());
        autoSub.add(entry.startIntSlider(Component.translatable("gd656peek.config.autoPeekReleaseMs"), Config.autoPeekReleaseMs, 0, 600)
                .setDefaultValue(200)
                .setTooltip(Component.translatable("gd656peek.config.autoPeekReleaseMs.tooltip"))
                .setSaveConsumer(v -> Config.autoPeekReleaseMs = v)
                .build());
        autoSub.add(entry.startBooleanToggle(Component.translatable("gd656peek.config.suppressAutoPeekWhenGunTucked"), Config.suppressAutoPeekWhenGunTucked)
                .setDefaultValue(false)
                .setTooltip(Component.translatable("gd656peek.config.suppressAutoPeekWhenGunTucked.tooltip"))
                .setSaveConsumer(v -> Config.suppressAutoPeekWhenGunTucked = v)
                .build());
        tab.addEntry(autoSub.build());

        // Sub: Advanced Smoothing Curve, Input & Wall Safety (collapsed)
        SubCategoryBuilder advancedPeek = entry.startSubCategory(
                Component.translatable("config.katuria_tacz_opt.sub.peek_advanced")
        ).setExpanded(false);
        advancedPeek.add(entry.startDoubleField(Component.translatable("gd656peek.config.peekSwitchDurationMultiplier"), Config.peekSwitchDurationMultiplier)
                .setDefaultValue(0.95).setMin(0.40).setMax(2.00)
                .setTooltip(Component.translatable("gd656peek.config.peekSwitchDurationMultiplier.tooltip"))
                .setSaveConsumer(v -> Config.peekSwitchDurationMultiplier = v)
                .build());
        advancedPeek.add(entry.startDoubleField(Component.translatable("gd656peek.config.curveExponent"), Config.curveExponent)
                .setDefaultValue(0.80).setMin(0.50).setMax(2.00)
                .setTooltip(Component.translatable("gd656peek.config.curveExponent.tooltip"))
                .setSaveConsumer(v -> Config.curveExponent = v)
                .build());
        advancedPeek.add(entry.startDoubleField(Component.translatable("gd656peek.config.velocityCarryOver"), Config.velocityCarryOver)
                .setDefaultValue(0.95).setMin(0.0).setMax(1.0)
                .setTooltip(Component.translatable("gd656peek.config.velocityCarryOver.tooltip"))
                .setSaveConsumer(v -> Config.velocityCarryOver = v)
                .build());
        advancedPeek.add(entry.startDoubleField(Component.translatable("gd656peek.config.adsRollMultiplier"), Config.adsRollMultiplier)
                .setDefaultValue(0.80).setMin(0.2).setMax(1.5)
                .setTooltip(Component.translatable("gd656peek.config.adsRollMultiplier.tooltip"))
                .setSaveConsumer(v -> Config.adsRollMultiplier = v)
                .build());
        advancedPeek.add(entry.startDoubleField(Component.translatable("gd656peek.config.crouchRollMultiplier"), Config.crouchRollMultiplier)
                .setDefaultValue(0.90).setMin(0.2).setMax(1.5)
                .setTooltip(Component.translatable("gd656peek.config.crouchRollMultiplier.tooltip"))
                .setSaveConsumer(v -> Config.crouchRollMultiplier = v)
                .build());
        advancedPeek.add(entry.startDoubleField(Component.translatable("gd656peek.config.proneRollMultiplier"), Config.proneRollMultiplier)
                .setDefaultValue(0.70).setMin(0.2).setMax(1.5)
                .setTooltip(Component.translatable("gd656peek.config.proneRollMultiplier.tooltip"))
                .setSaveConsumer(v -> Config.proneRollMultiplier = v)
                .build());
        advancedPeek.add(entry.startDoubleField(Component.translatable("gd656peek.config.cameraArcDropAmount"), Config.cameraArcDropAmount)
                .setDefaultValue(0.035).setMin(0.0).setMax(0.15)
                .setTooltip(Component.translatable("gd656peek.config.cameraArcDropAmount.tooltip"))
                .setSaveConsumer(v -> Config.cameraArcDropAmount = v)
                .build());
        advancedPeek.add(entry.startEnumSelector(
                        Component.translatable("gd656peek.config.holdOverlapPriority"),
                        Config.HoldOverlapPriority.class,
                        Config.holdOverlapPriority)
                .setDefaultValue(Config.HoldOverlapPriority.LATEST_KEY)
                .setEnumNameProvider(v -> Component.translatable("gd656peek.enum.overlap." + ((Config.HoldOverlapPriority) v).id))
                .setTooltip(Component.translatable("gd656peek.config.holdOverlapPriority.tooltip"))
                .setSaveConsumer(v -> Config.holdOverlapPriority = v)
                .build());
        advancedPeek.add(entry.startBooleanToggle(Component.translatable("gd656peek.config.dualPeekResets"), Config.dualPeekResets)
                .setDefaultValue(false)
                .setTooltip(Component.translatable("gd656peek.config.dualPeekResets.tooltip"))
                .setSaveConsumer(v -> Config.dualPeekResets = v)
                .build());
        advancedPeek.add(entry.startIntSlider(Component.translatable("gd656peek.config.inputBufferMs"), Config.inputBufferMs, 0, 250)
                .setDefaultValue(80)
                .setTooltip(Component.translatable("gd656peek.config.inputBufferMs.tooltip"))
                .setSaveConsumer(v -> Config.inputBufferMs = v)
                .build());
        advancedPeek.add(entry.startDoubleField(Component.translatable("gd656peek.config.wallClearanceMargin"), Config.wallClearanceMargin)
                .setDefaultValue(0.31).setMin(0.20).setMax(0.45)
                .setTooltip(Component.translatable("gd656peek.config.wallClearanceMargin.tooltip"))
                .setSaveConsumer(v -> Config.wallClearanceMargin = v)
                .build());
        advancedPeek.add(entry.startDoubleField(Component.translatable("gd656peek.config.wallClearanceHeadSwingReach"), Config.wallClearanceHeadSwingReach)
                .setDefaultValue(0.18).setMin(0.05).setMax(0.50)
                .setTooltip(Component.translatable("gd656peek.config.wallClearanceHeadSwingReach.tooltip"))
                .setSaveConsumer(v -> Config.wallClearanceHeadSwingReach = v)
                .build());
        advancedPeek.add(entry.startDoubleField(Component.translatable("gd656peek.config.wallClearanceMinThreshold"), Config.wallClearanceMinThreshold)
                .setDefaultValue(0.08).setMin(0.0).setMax(0.30)
                .setTooltip(Component.translatable("gd656peek.config.wallClearanceMinThreshold.tooltip"))
                .setSaveConsumer(v -> Config.wallClearanceMinThreshold = v)
                .build());
        advancedPeek.add(entry.startEnumSelector(
                        Component.translatable("gd656peek.config.wallSafeDisplacementMode"),
                        Config.WallSafeDisplacementMode.class,
                        Config.wallSafeDisplacementMode)
                .setDefaultValue(Config.WallSafeDisplacementMode.ANCHORED_RETURN)
                .setEnumNameProvider(v -> Component.translatable("gd656peek.enum.wall_safe." + ((Config.WallSafeDisplacementMode) v).id))
                .setTooltip(Component.translatable("gd656peek.config.wallSafeDisplacementMode.tooltip"))
                .setSaveConsumer(v -> Config.wallSafeDisplacementMode = v)
                .build());
        advancedPeek.add(entry.startBooleanToggle(Component.translatable("gd656peek.config.resetPeekOnGuiOpen"), Config.resetPeekOnGuiOpen)
                .setDefaultValue(true)
                .setTooltip(Component.translatable("gd656peek.config.resetPeekOnGuiOpen.tooltip"))
                .setSaveConsumer(v -> Config.resetPeekOnGuiOpen = v)
                .build());
        tab.addEntry(advancedPeek.build());
    }

    // =========================================================================
    // Tab 4: Recoil Curves (Integrated & Optimized TaCZ FPS Recoil Curves)
    // =========================================================================
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void buildRecoilCurvesTab(ConfigBuilder builder, ConfigEntryBuilder entry, MuzzleHeatDraft muzzleHeatDraft) {
        ConfigCategory tab = builder.getOrCreateCategory(Component.translatable("config.katuria_tacz_opt.tab.recoil"));

        if (RecoilCurveRuntime.isStandaloneFpsCurveLoaded()) {
            tab.addEntry(entry.startTextDescription(
                    Component.translatable("config.katuria_tacz_opt.recoil.standalone_notice")
            ).build());
        }

        tab.addEntry(entry.startBooleanToggle(
                        Component.translatable("config.katuria_tacz_opt.recoil.enabled"),
                        RecoilCurveConfig.enabled)
                .setDefaultValue(true)
                .setTooltip(Component.translatable("config.katuria_tacz_opt.recoil.enabled.desc"))
                .setSaveConsumer(v -> RecoilCurveConfig.enabled = v)
                .build());
        tab.addEntry(entry.startEnumSelector(
                        Component.translatable("config.katuria_tacz_opt.recoil.preset"),
                        RecoilCurvePreset.class,
                        RecoilCurveConfig.preset)
                .setDefaultValue(RecoilCurvePreset.CLASSIC_FPS)
                .setEnumNameProvider(v -> Component.translatable(((RecoilCurvePreset) v).langKey()))
                .setTooltip(Component.translatable("config.katuria_tacz_opt.recoil.preset.desc"))
                .setSaveConsumer(v -> RecoilCurveConfig.preset = v)
                .build());
        tab.addEntry(entry.startBooleanToggle(
                        Component.translatable("config.katuria_tacz_opt.recoil.subframe_eval"),
                        RecoilCurveConfig.highPrecisionSubFrameEval)
                .setDefaultValue(true)
                .setTooltip(Component.translatable("config.katuria_tacz_opt.recoil.subframe_eval.desc"))
                .setSaveConsumer(v -> RecoilCurveConfig.highPrecisionSubFrameEval = v)
                .build());
        tab.addEntry(entry.startDoubleField(
                        Component.translatable("config.katuria_tacz_opt.recoil.blend"),
                        RecoilCurveConfig.blend)
                .setDefaultValue(1.00).setMin(0.00).setMax(1.00)
                .setTooltip(Component.translatable("config.katuria_tacz_opt.recoil.blend.desc"))
                .setSaveConsumer(v -> RecoilCurveConfig.blend = v)
                .build());
        tab.addEntry(entry.startDoubleField(
                        Component.translatable("config.katuria_tacz_opt.recoil.vertical"),
                        RecoilCurveConfig.vertical)
                .setDefaultValue(1.00).setMin(0.10).setMax(2.00)
                .setTooltip(Component.translatable("config.katuria_tacz_opt.recoil.vertical.desc"))
                .setSaveConsumer(v -> RecoilCurveConfig.vertical = v)
                .build());
        tab.addEntry(entry.startDoubleField(
                        Component.translatable("config.katuria_tacz_opt.recoil.horizontal"),
                        RecoilCurveConfig.horizontal)
                .setDefaultValue(1.00).setMin(0.10).setMax(2.00)
                .setTooltip(Component.translatable("config.katuria_tacz_opt.recoil.horizontal.desc"))
                .setSaveConsumer(v -> RecoilCurveConfig.horizontal = v)
                .build());

        // Sub: ADS / Hipfire & Curve Shaping
        SubCategoryBuilder shapingSub = entry.startSubCategory(
                Component.translatable("config.katuria_tacz_opt.sub.recoil_shaping")
        ).setExpanded(true);
        shapingSub.add(entry.startDoubleField(
                        Component.translatable("config.katuria_tacz_opt.recoil.ads_multiplier"),
                        RecoilCurveConfig.adsMultiplier)
                .setDefaultValue(1.00).setMin(0.25).setMax(1.75)
                .setTooltip(Component.translatable("config.katuria_tacz_opt.recoil.ads_multiplier.desc"))
                .setSaveConsumer(v -> RecoilCurveConfig.adsMultiplier = v)
                .build());
        shapingSub.add(entry.startDoubleField(
                        Component.translatable("config.katuria_tacz_opt.recoil.hipfire_multiplier"),
                        RecoilCurveConfig.hipfireMultiplier)
                .setDefaultValue(1.00).setMin(0.25).setMax(1.75)
                .setTooltip(Component.translatable("config.katuria_tacz_opt.recoil.hipfire_multiplier.desc"))
                .setSaveConsumer(v -> RecoilCurveConfig.hipfireMultiplier = v)
                .build());
        shapingSub.add(entry.startDoubleField(
                        Component.translatable("config.katuria_tacz_opt.recoil.onset_sharpness"),
                        RecoilCurveConfig.onsetSharpness)
                .setDefaultValue(1.00).setMin(0.50).setMax(1.60)
                .setTooltip(Component.translatable("config.katuria_tacz_opt.recoil.onset_sharpness.desc"))
                .setSaveConsumer(v -> RecoilCurveConfig.onsetSharpness = v)
                .build());
        shapingSub.add(entry.startDoubleField(
                        Component.translatable("config.katuria_tacz_opt.recoil.recovery_smoothness"),
                        RecoilCurveConfig.recoverySmoothness)
                .setDefaultValue(1.00).setMin(0.50).setMax(1.50)
                .setTooltip(Component.translatable("config.katuria_tacz_opt.recoil.recovery_smoothness.desc"))
                .setSaveConsumer(v -> RecoilCurveConfig.recoverySmoothness = v)
                .build());
        shapingSub.add(entry.startDoubleField(
                        Component.translatable("config.katuria_tacz_opt.recoil.rhythm_reset_scale"),
                        RecoilCurveConfig.rhythmResetScale)
                .setDefaultValue(1.00).setMin(0.50).setMax(1.60)
                .setTooltip(Component.translatable("config.katuria_tacz_opt.recoil.rhythm_reset_scale.desc"))
                .setSaveConsumer(v -> RecoilCurveConfig.rhythmResetScale = v)
                .build());
        tab.addEntry(shapingSub.build());

        // Sub: Per-Weapon-Class Strength (collapsed by default)
        SubCategoryBuilder classSub = entry.startSubCategory(
                Component.translatable("config.katuria_tacz_opt.sub.recoil_classes")
        ).setExpanded(false);
        for (RecoilWeaponKind kind : RecoilWeaponKind.values()) {
            classSub.add(entry.startDoubleField(
                            Component.translatable("config.katuria_tacz_opt.recoil.class." + kind.configKey()),
                            RecoilCurveConfig.getClassGain(kind))
                    .setDefaultValue(1.00).setMin(0.00).setMax(2.00)
                    .setTooltip(Component.translatable("config.katuria_tacz_opt.recoil.class.desc"))
                    .setSaveConsumer(v -> RecoilCurveConfig.setClassGain(kind, v))
                    .build());
        }
        tab.addEntry(classSub.build());

        // Sub: Per-Fire-Mode Strength (collapsed by default)
        SubCategoryBuilder modeSub = entry.startSubCategory(
                Component.translatable("config.katuria_tacz_opt.sub.recoil_modes")
        ).setExpanded(false);
        for (RecoilFireMode.ModeType mode : RecoilFireMode.ModeType.values()) {
            modeSub.add(entry.startDoubleField(
                            Component.translatable("config.katuria_tacz_opt.recoil.mode." + mode.configKey()),
                            RecoilCurveConfig.getModeGain(mode))
                    .setDefaultValue(1.00).setMin(0.00).setMax(2.00)
                    .setTooltip(Component.translatable("config.katuria_tacz_opt.recoil.mode.desc"))
                    .setSaveConsumer(v -> RecoilCurveConfig.setModeGain(mode, v))
                    .build());
        }
        tab.addEntry(modeSub.build());

        // Sub: Heated Muzzle Glow
        SubCategoryBuilder muzzleSub = entry.startSubCategory(
                Component.translatable("config.katuria_tacz_opt.sub.muzzle_heat")
        ).setExpanded(true);
        muzzleSub.add(entry.startBooleanToggle(
                        Component.translatable("config.katuria_tacz_opt.muzzle.enabled"),
                        muzzleHeatDraft.enabled)
                .setDefaultValue(MuzzleHeatSettings.DEFAULT_ENABLED)
                .setTooltip(Component.translatable("config.katuria_tacz_opt.muzzle.enabled.desc"))
                .setSaveConsumer(v -> muzzleHeatDraft.enabled = v)
                .build());
        muzzleSub.add(entry.startDoubleField(
                        Component.translatable("config.katuria_tacz_opt.muzzle.brightness"),
                        muzzleHeatDraft.brightness)
                .setDefaultValue(MuzzleHeatSettings.DEFAULT_BRIGHTNESS)
                .setMin(MuzzleHeatSettings.MIN_BRIGHTNESS)
                .setMax(MuzzleHeatSettings.MAX_BRIGHTNESS)
                .setTooltip(Component.translatable("config.katuria_tacz_opt.muzzle.brightness.desc"))
                .setSaveConsumer(v -> muzzleHeatDraft.brightness = v)
                .build());
        muzzleSub.add(entry.startDoubleField(
                        Component.translatable("config.katuria_tacz_opt.muzzle.cooling_grace"),
                        muzzleHeatDraft.coolingGraceSeconds)
                .setDefaultValue(MuzzleHeatSettings.DEFAULT_COOLING_GRACE_SECONDS)
                .setMin(MuzzleHeatSettings.MIN_COOLING_GRACE_SECONDS)
                .setMax(MuzzleHeatSettings.MAX_COOLING_GRACE_SECONDS)
                .setTooltip(Component.translatable("config.katuria_tacz_opt.muzzle.cooling_grace.desc"))
                .setSaveConsumer(v -> muzzleHeatDraft.coolingGraceSeconds = v)
                .build());
        muzzleSub.add(entry.startStrList(
                        Component.translatable("config.katuria_tacz_opt.muzzle.gun_overrides"),
                        new ArrayList<>(muzzleHeatDraft.gunOverrides))
                .setDefaultValue(List.of())
                .setTooltip(Component.translatable("config.katuria_tacz_opt.muzzle.gun_overrides.desc"))
                .setSaveConsumer(list -> muzzleHeatDraft.gunOverrides = list != null ? new ArrayList<>(list) : new ArrayList<>())
                .build());

        List<AbstractConfigListEntry<?>> muzzleClassEntries = new ArrayList<>();
        for (Map.Entry<RecoilWeaponKind, MuzzleHeatProfile> classEntry : MuzzleHeatSettings.defaultClassProfiles().entrySet()) {
            RecoilWeaponKind kind = classEntry.getKey();
            MuzzleHeatProfile def = classEntry.getValue();
            MuzzleHeatDraft.ClassDraft draft = muzzleHeatDraft.classProfiles.get(kind);
            if (draft == null) {
                continue;
            }
            List<AbstractConfigListEntry<?>> perClass = new ArrayList<>();
            perClass.add(entry.startIntField(
                            Component.translatable("config.katuria_tacz_opt.muzzle.red_start_shots"),
                            draft.redStartShots)
                    .setDefaultValue(def.redStartShots())
                    .setMin(MuzzleHeatConfig.MIN_RED_START_SHOTS)
                    .setMax(MuzzleHeatConfig.MAX_RED_START_SHOTS)
                    .setTooltip(Component.translatable("config.katuria_tacz_opt.muzzle.red_start_shots.desc"))
                    .setSaveConsumer(v -> draft.redStartShots = v)
                    .build());
            perClass.add(entry.startIntField(
                            Component.translatable("config.katuria_tacz_opt.muzzle.peak_shots"),
                            draft.peakShots)
                    .setDefaultValue(def.peakShots())
                    .setMin(MuzzleHeatConfig.MIN_PEAK_SHOTS)
                    .setMax(MuzzleHeatConfig.MAX_PEAK_SHOTS)
                    .setTooltip(Component.translatable("config.katuria_tacz_opt.muzzle.peak_shots.desc"))
                    .setSaveConsumer(v -> draft.peakShots = v)
                    .build());
            perClass.add(entry.startDoubleField(
                            Component.translatable("config.katuria_tacz_opt.muzzle.cooldown_seconds"),
                            draft.coolDownSeconds)
                    .setDefaultValue(def.coolDownSeconds())
                    .setMin(MuzzleHeatConfig.MIN_COOLDOWN_SECONDS)
                    .setMax(MuzzleHeatConfig.MAX_COOLDOWN_SECONDS)
                    .setTooltip(Component.translatable("config.katuria_tacz_opt.muzzle.cooldown_seconds.desc"))
                    .setSaveConsumer(v -> draft.coolDownSeconds = v)
                    .build());
            muzzleClassEntries.add(entry.startSubCategory(
                            Component.translatable("config.katuria_tacz_opt.recoil.class." + kind.configKey()),
                            (List<AbstractConfigListEntry>) (List<?>) perClass)
                    .setExpanded(false)
                    .build());
        }
        muzzleSub.add(entry.startSubCategory(
                        Component.translatable("config.katuria_tacz_opt.sub.muzzle_heat_classes"),
                        (List<AbstractConfigListEntry>) (List<?>) muzzleClassEntries)
                .setExpanded(false)
                .build());
        tab.addEntry(muzzleSub.build());
    }

    // =========================================================================
    // Tab 5: Tactical Animations (8-Way Leg Movement, Running Brake & Door Hand)
    // =========================================================================
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void buildTacticalAnimationsTab(ConfigBuilder builder, ConfigEntryBuilder entry) {
        ConfigCategory tab = builder.getOrCreateCategory(Component.translatable("config.katuria_tacz_opt.tab.animations"));

        // Sub 1: 8-Way Tactical Leg Movement
        SubCategoryBuilder legSub = entry.startSubCategory(
                Component.translatable("config.katuria_tacz_opt.sub.leg_movement")
        ).setExpanded(true);
        legSub.add(entry.startBooleanToggle(
                        Component.translatable("config.katuria_tacz_opt.leg.enabled"),
                        LegMovementConfig.enabled)
                .setDefaultValue(true)
                .setTooltip(Component.translatable("config.katuria_tacz_opt.leg.enabled.desc"))
                .setSaveConsumer(v -> LegMovementConfig.enabled = v)
                .build());
        legSub.add(entry.startBooleanToggle(
                        Component.translatable("config.katuria_tacz_opt.leg.only_when_holding_gun"),
                        LegMovementConfig.onlyWhenHoldingGun)
                .setDefaultValue(true)
                .setTooltip(Component.translatable("config.katuria_tacz_opt.leg.only_when_holding_gun.desc"))
                .setSaveConsumer(v -> LegMovementConfig.onlyWhenHoldingGun = v)
                .build());
        legSub.add(entry.startBooleanToggle(
                        Component.translatable("config.katuria_tacz_opt.leg.gun_idle_stance"),
                        LegMovementConfig.enableGunIdleStance)
                .setDefaultValue(true)
                .setTooltip(Component.translatable("config.katuria_tacz_opt.leg.gun_idle_stance.desc"))
                .setSaveConsumer(v -> LegMovementConfig.enableGunIdleStance = v)
                .build());
        legSub.add(entry.startBooleanToggle(
                        Component.translatable("config.katuria_tacz_opt.leg.while_crouching"),
                        LegMovementConfig.enableWhileCrouching)
                .setDefaultValue(true)
                .setTooltip(Component.translatable("config.katuria_tacz_opt.leg.while_crouching.desc"))
                .setSaveConsumer(v -> LegMovementConfig.enableWhileCrouching = v)
                .build());
        legSub.add(entry.startBooleanToggle(
                        Component.translatable("config.katuria_tacz_opt.leg.while_sprinting"),
                        LegMovementConfig.enableWhileSprinting)
                .setDefaultValue(true)
                .setTooltip(Component.translatable("config.katuria_tacz_opt.leg.while_sprinting.desc"))
                .setSaveConsumer(v -> LegMovementConfig.enableWhileSprinting = v)
                .build());
        legSub.add(entry.startBooleanToggle(
                        Component.translatable("config.katuria_tacz_opt.leg.yield_parcool_fastrun"),
                        LegMovementConfig.yieldToParCoolFastRun)
                .setDefaultValue(false)
                .setTooltip(Component.translatable("config.katuria_tacz_opt.leg.yield_parcool_fastrun.desc"))
                .setSaveConsumer(v -> LegMovementConfig.yieldToParCoolFastRun = v)
                .build());
        legSub.add(entry.startBooleanToggle(
                        Component.translatable("config.katuria_tacz_opt.leg.first_person_body"),
                        LegMovementConfig.enableInFirstPersonBody)
                .setDefaultValue(true)
                .setTooltip(Component.translatable("config.katuria_tacz_opt.leg.first_person_body.desc"))
                .setSaveConsumer(v -> LegMovementConfig.enableInFirstPersonBody = v)
                .build());
        legSub.add(entry.startBooleanToggle(
                        Component.translatable("config.katuria_tacz_opt.leg.diagonal_blending"),
                        LegMovementConfig.continuousDiagonalBlending)
                .setDefaultValue(true)
                .setTooltip(Component.translatable("config.katuria_tacz_opt.leg.diagonal_blending.desc"))
                .setSaveConsumer(v -> LegMovementConfig.continuousDiagonalBlending = v)
                .build());
        legSub.add(entry.startBooleanToggle(
                        Component.translatable("config.katuria_tacz_opt.leg.enable_in_place_turn_step"),
                        LegMovementConfig.enableInPlaceTurnStep)
                .setDefaultValue(true)
                .setTooltip(Component.translatable("config.katuria_tacz_opt.leg.enable_in_place_turn_step.desc"))
                .setSaveConsumer(v -> LegMovementConfig.enableInPlaceTurnStep = v)
                .build());

        List<AbstractConfigListEntry<?>> legTuning = new ArrayList<>();
        legTuning.add(entry.startDoubleField(
                        Component.translatable("config.katuria_tacz_opt.leg.transition_blend_seconds"),
                        LegMovementConfig.transitionBlendSeconds)
                .setDefaultValue(0.12).setMin(0.02).setMax(0.50)
                .setTooltip(Component.translatable("config.katuria_tacz_opt.leg.transition_blend_seconds.desc"))
                .setSaveConsumer(v -> LegMovementConfig.transitionBlendSeconds = v)
                .build());
        legTuning.add(entry.startDoubleField(
                        Component.translatable("config.katuria_tacz_opt.leg.stride_amplitude"),
                        LegMovementConfig.strideAmplitude)
                .setDefaultValue(1.00).setMin(0.25).setMax(1.50)
                .setTooltip(Component.translatable("config.katuria_tacz_opt.leg.stride_amplitude.desc"))
                .setSaveConsumer(v -> LegMovementConfig.strideAmplitude = v)
                .build());
        legTuning.add(entry.startDoubleField(
                        Component.translatable("config.katuria_tacz_opt.leg.cycle_speed_multiplier"),
                        LegMovementConfig.cycleSpeedMultiplier)
                .setDefaultValue(1.00).setMin(0.50).setMax(2.00)
                .setTooltip(Component.translatable("config.katuria_tacz_opt.leg.cycle_speed_multiplier.desc"))
                .setSaveConsumer(v -> LegMovementConfig.cycleSpeedMultiplier = v)
                .build());
        legTuning.add(entry.startDoubleField(
                        Component.translatable("config.katuria_tacz_opt.leg.crouch_stride_scale"),
                        LegMovementConfig.crouchStrideScale)
                .setDefaultValue(0.88).setMin(0.40).setMax(1.20)
                .setTooltip(Component.translatable("config.katuria_tacz_opt.leg.crouch_stride_scale.desc"))
                .setSaveConsumer(v -> LegMovementConfig.crouchStrideScale = v)
                .build());
        legTuning.add(entry.startDoubleField(
                        Component.translatable("config.katuria_tacz_opt.leg.sprint_stride_scale"),
                        LegMovementConfig.sprintStrideScale)
                .setDefaultValue(1.00).setMin(0.70).setMax(1.35)
                .setTooltip(Component.translatable("config.katuria_tacz_opt.leg.sprint_stride_scale.desc"))
                .setSaveConsumer(v -> LegMovementConfig.sprintStrideScale = v)
                .build());
        legTuning.add(entry.startDoubleField(
                        Component.translatable("config.katuria_tacz_opt.leg.turn_step_threshold_deg"),
                        LegMovementConfig.turnStepThresholdDeg)
                .setDefaultValue(30.0).setMin(15.0).setMax(60.0)
                .setTooltip(Component.translatable("config.katuria_tacz_opt.leg.turn_step_threshold_deg.desc"))
                .setSaveConsumer(v -> LegMovementConfig.turnStepThresholdDeg = v)
                .build());
        legSub.add(entry.startSubCategory(
                        Component.translatable("config.katuria_tacz_opt.sub.leg_tuning"),
                        (List<AbstractConfigListEntry>) (List<?>) legTuning)
                .setExpanded(false)
                .build());
        tab.addEntry(legSub.build());

        // Sub 2: Tactical Running Brake (急停)
        SubCategoryBuilder brakeSub = entry.startSubCategory(
                Component.translatable("config.katuria_tacz_opt.sub.run_brake")
        ).setExpanded(true);
        brakeSub.add(entry.startBooleanToggle(
                        Component.translatable("config.katuria_tacz_opt.brake.enabled"),
                        RunBrakeConfig.enabled)
                .setDefaultValue(true)
                .setTooltip(Component.translatable("config.katuria_tacz_opt.brake.enabled.desc"))
                .setSaveConsumer(v -> RunBrakeConfig.enabled = v)
                .build());
        brakeSub.add(entry.startBooleanToggle(
                        Component.translatable("config.katuria_tacz_opt.brake.only_gun"),
                        RunBrakeConfig.onlyWhenHoldingGun)
                .setDefaultValue(false)
                .setTooltip(Component.translatable("config.katuria_tacz_opt.brake.only_gun.desc"))
                .setSaveConsumer(v -> RunBrakeConfig.onlyWhenHoldingGun = v)
                .build());
        brakeSub.add(entry.startBooleanToggle(
                        Component.translatable("config.katuria_tacz_opt.brake.vanilla_sprint"),
                        RunBrakeConfig.enableVanillaSprint)
                .setDefaultValue(true)
                .setTooltip(Component.translatable("config.katuria_tacz_opt.brake.vanilla_sprint.desc"))
                .setSaveConsumer(v -> RunBrakeConfig.enableVanillaSprint = v)
                .build());
        brakeSub.add(entry.startBooleanToggle(
                        Component.translatable("config.katuria_tacz_opt.brake.parcool_fast_run"),
                        RunBrakeConfig.enableParCoolFastRun)
                .setDefaultValue(true)
                .setTooltip(Component.translatable("config.katuria_tacz_opt.brake.parcool_fast_run.desc"))
                .setSaveConsumer(v -> RunBrakeConfig.enableParCoolFastRun = v)
                .build());
        brakeSub.add(entry.startBooleanToggle(
                        Component.translatable("config.katuria_tacz_opt.brake.root_lean"),
                        RunBrakeConfig.enableRootLean)
                .setDefaultValue(true)
                .setTooltip(Component.translatable("config.katuria_tacz_opt.brake.root_lean.desc"))
                .setSaveConsumer(v -> RunBrakeConfig.enableRootLean = v)
                .build());
        brakeSub.add(entry.startBooleanToggle(
                        Component.translatable("config.katuria_tacz_opt.brake.first_person_body"),
                        RunBrakeConfig.enableInFirstPersonBody)
                .setDefaultValue(true)
                .setTooltip(Component.translatable("config.katuria_tacz_opt.brake.first_person_body.desc"))
                .setSaveConsumer(v -> RunBrakeConfig.enableInFirstPersonBody = v)
                .build());

        List<AbstractConfigListEntry<?>> brakeTuning = new ArrayList<>();
        brakeTuning.add(entry.startDoubleField(
                        Component.translatable("config.katuria_tacz_opt.brake.duration"),
                        RunBrakeConfig.brakeDurationSeconds)
                .setDefaultValue(0.62).setMin(0.35).setMax(1.10)
                .setTooltip(Component.translatable("config.katuria_tacz_opt.brake.duration.desc"))
                .setSaveConsumer(v -> RunBrakeConfig.brakeDurationSeconds = v)
                .build());
        brakeTuning.add(entry.startDoubleField(
                        Component.translatable("config.katuria_tacz_opt.brake.min_sprint"),
                        RunBrakeConfig.minSprintSecondsForBrake)
                .setDefaultValue(0.18).setMin(0.05).setMax(0.80)
                .setTooltip(Component.translatable("config.katuria_tacz_opt.brake.min_sprint.desc"))
                .setSaveConsumer(v -> RunBrakeConfig.minSprintSecondsForBrake = v)
                .build());
        brakeTuning.add(entry.startDoubleField(
                        Component.translatable("config.katuria_tacz_opt.brake.intensity"),
                        RunBrakeConfig.brakeIntensity)
                .setDefaultValue(1.00).setMin(0.40).setMax(1.40)
                .setTooltip(Component.translatable("config.katuria_tacz_opt.brake.intensity.desc"))
                .setSaveConsumer(v -> RunBrakeConfig.brakeIntensity = v)
                .build());
        brakeTuning.add(entry.startDoubleField(
                        Component.translatable("config.katuria_tacz_opt.brake.entry_blend"),
                        RunBrakeConfig.entryBlendSeconds)
                .setDefaultValue(0.08).setMin(0.03).setMax(0.25)
                .setTooltip(Component.translatable("config.katuria_tacz_opt.brake.entry_blend.desc"))
                .setSaveConsumer(v -> RunBrakeConfig.entryBlendSeconds = v)
                .build());
        brakeTuning.add(entry.startDoubleField(
                        Component.translatable("config.katuria_tacz_opt.brake.exit_blend"),
                        RunBrakeConfig.exitBlendSeconds)
                .setDefaultValue(0.14).setMin(0.05).setMax(0.35)
                .setTooltip(Component.translatable("config.katuria_tacz_opt.brake.exit_blend.desc"))
                .setSaveConsumer(v -> RunBrakeConfig.exitBlendSeconds = v)
                .build());
        brakeSub.add(entry.startSubCategory(
                        Component.translatable("config.katuria_tacz_opt.sub.run_brake_tuning"),
                        (List<AbstractConfigListEntry>) (List<?>) brakeTuning)
                .setExpanded(false)
                .build());
        tab.addEntry(brakeSub.build());

        // Sub 3: Door-Interaction Hand Animation (TaCZ Firearm Only)
        SubCategoryBuilder doorSub = entry.startSubCategory(
                Component.translatable("config.katuria_tacz_opt.sub.door_anim")
        ).setExpanded(true);
        doorSub.add(entry.startBooleanToggle(
                        Component.translatable("config.katuria_tacz_opt.door.enabled"),
                        DoorAnimationConfig.enabled)
                .setDefaultValue(true)
                .setTooltip(Component.translatable("config.katuria_tacz_opt.door.enabled.desc"))
                .setSaveConsumer(v -> DoorAnimationConfig.enabled = v)
                .build());
        doorSub.add(entry.startBooleanToggle(
                        Component.translatable("config.katuria_tacz_opt.door.fp_tacz_hand"),
                        DoorAnimationConfig.enableFirstPersonTaczHand)
                .setDefaultValue(true)
                .setTooltip(Component.translatable("config.katuria_tacz_opt.door.fp_tacz_hand.desc"))
                .setSaveConsumer(v -> DoorAnimationConfig.enableFirstPersonTaczHand = v)
                .build());
        doorSub.add(entry.startBooleanToggle(
                        Component.translatable("config.katuria_tacz_opt.door.fp_gun_tilt"),
                        DoorAnimationConfig.enableFirstPersonGunTilt)
                .setDefaultValue(true)
                .setTooltip(Component.translatable("config.katuria_tacz_opt.door.fp_gun_tilt.desc"))
                .setSaveConsumer(v -> DoorAnimationConfig.enableFirstPersonGunTilt = v)
                .build());
        doorSub.add(entry.startBooleanToggle(
                        Component.translatable("config.katuria_tacz_opt.door.tp_arm_reach"),
                        DoorAnimationConfig.enableThirdPersonArmReach)
                .setDefaultValue(true)
                .setTooltip(Component.translatable("config.katuria_tacz_opt.door.tp_arm_reach.desc"))
                .setSaveConsumer(v -> DoorAnimationConfig.enableThirdPersonArmReach = v)
                .build());

        List<AbstractConfigListEntry<?>> doorTuningAndFilters = new ArrayList<>();
        doorTuningAndFilters.add(entry.startIntSlider(
                        Component.translatable("config.katuria_tacz_opt.door.duration_ms"),
                        DoorAnimationConfig.durationMs, 140, 600)
                .setDefaultValue(280)
                .setTooltip(Component.translatable("config.katuria_tacz_opt.door.duration_ms.desc"))
                .setSaveConsumer(v -> DoorAnimationConfig.durationMs = v)
                .build());
        doorTuningAndFilters.add(entry.startIntSlider(
                        Component.translatable("config.katuria_tacz_opt.door.cooldown_ms"),
                        DoorAnimationConfig.cooldownMs, 50, 500)
                .setDefaultValue(140)
                .setTooltip(Component.translatable("config.katuria_tacz_opt.door.cooldown_ms.desc"))
                .setSaveConsumer(v -> DoorAnimationConfig.cooldownMs = v)
                .build());
        doorTuningAndFilters.add(entry.startDoubleField(
                        Component.translatable("config.katuria_tacz_opt.door.reach_intensity"),
                        DoorAnimationConfig.reachIntensity)
                .setDefaultValue(1.00).setMin(0.25).setMax(1.75)
                .setTooltip(Component.translatable("config.katuria_tacz_opt.door.reach_intensity.desc"))
                .setSaveConsumer(v -> DoorAnimationConfig.reachIntensity = v.floatValue())
                .build());
        doorTuningAndFilters.add(entry.startDoubleField(
                        Component.translatable("config.katuria_tacz_opt.door.gun_tilt_strength"),
                        DoorAnimationConfig.gunTiltStrength)
                .setDefaultValue(0.35).setMin(0.0).setMax(1.5)
                .setTooltip(Component.translatable("config.katuria_tacz_opt.door.gun_tilt_strength.desc"))
                .setSaveConsumer(v -> DoorAnimationConfig.gunTiltStrength = v.floatValue())
                .build());
        doorTuningAndFilters.add(entry.startBooleanToggle(
                        Component.translatable("config.katuria_tacz_opt.door.animate_doors"),
                        DoorAnimationConfig.animateDoors)
                .setDefaultValue(true)
                .setSaveConsumer(v -> DoorAnimationConfig.animateDoors = v)
                .build());
        doorTuningAndFilters.add(entry.startBooleanToggle(
                        Component.translatable("config.katuria_tacz_opt.door.animate_trapdoors"),
                        DoorAnimationConfig.animateTrapdoors)
                .setDefaultValue(true)
                .setSaveConsumer(v -> DoorAnimationConfig.animateTrapdoors = v)
                .build());
        doorTuningAndFilters.add(entry.startBooleanToggle(
                        Component.translatable("config.katuria_tacz_opt.door.animate_fence_gates"),
                        DoorAnimationConfig.animateFenceGates)
                .setDefaultValue(true)
                .setSaveConsumer(v -> DoorAnimationConfig.animateFenceGates = v)
                .build());
        doorTuningAndFilters.add(entry.startBooleanToggle(
                        Component.translatable("config.katuria_tacz_opt.door.animate_containers"),
                        DoorAnimationConfig.animateContainers)
                .setDefaultValue(true)
                .setTooltip(Component.translatable("config.katuria_tacz_opt.door.animate_containers.desc"))
                .setSaveConsumer(v -> DoorAnimationConfig.animateContainers = v)
                .build());
        doorTuningAndFilters.add(entry.startBooleanToggle(
                        Component.translatable("config.katuria_tacz_opt.door.animate_switches"),
                        DoorAnimationConfig.animateSwitches)
                .setDefaultValue(true)
                .setTooltip(Component.translatable("config.katuria_tacz_opt.door.animate_switches.desc"))
                .setSaveConsumer(v -> DoorAnimationConfig.animateSwitches = v)
                .build());
        doorTuningAndFilters.add(entry.startBooleanToggle(
                        Component.translatable("config.katuria_tacz_opt.door.allow_doomsday_doors"),
                        DoorAnimationConfig.allowDoomsdayDecorationDoors)
                .setDefaultValue(true)
                .setTooltip(Component.translatable("config.katuria_tacz_opt.door.allow_doomsday_doors.desc"))
                .setSaveConsumer(v -> DoorAnimationConfig.allowDoomsdayDecorationDoors = v)
                .build());
        doorSub.add(entry.startSubCategory(
                        Component.translatable("config.katuria_tacz_opt.sub.door_tuning_filters"),
                        (List<AbstractConfigListEntry>) (List<?>) doorTuningAndFilters)
                .setExpanded(false)
                .build());

        List<AbstractConfigListEntry<?>> doorSuppression = new ArrayList<>();
        doorSuppression.add(entry.startBooleanToggle(
                        Component.translatable("config.katuria_tacz_opt.door.suppress_ads"),
                        DoorAnimationConfig.suppressDuringAds)
                .setDefaultValue(true)
                .setTooltip(Component.translatable("config.katuria_tacz_opt.door.suppress_ads.desc"))
                .setSaveConsumer(v -> DoorAnimationConfig.suppressDuringAds = v)
                .build());
        doorSuppression.add(entry.startDoubleField(
                        Component.translatable("config.katuria_tacz_opt.door.ads_threshold"),
                        DoorAnimationConfig.adsSuppressionThreshold)
                .setDefaultValue(0.15).setMin(0.01).setMax(0.95)
                .setTooltip(Component.translatable("config.katuria_tacz_opt.door.ads_threshold.desc"))
                .setSaveConsumer(v -> DoorAnimationConfig.adsSuppressionThreshold = v.floatValue())
                .build());
        doorSuppression.add(entry.startBooleanToggle(
                        Component.translatable("config.katuria_tacz_opt.door.suppress_reload"),
                        DoorAnimationConfig.suppressDuringReload)
                .setDefaultValue(true)
                .setSaveConsumer(v -> DoorAnimationConfig.suppressDuringReload = v)
                .build());
        doorSuppression.add(entry.startBooleanToggle(
                        Component.translatable("config.katuria_tacz_opt.door.suppress_melee"),
                        DoorAnimationConfig.suppressDuringMelee)
                .setDefaultValue(true)
                .setSaveConsumer(v -> DoorAnimationConfig.suppressDuringMelee = v)
                .build());
        doorSuppression.add(entry.startBooleanToggle(
                        Component.translatable("config.katuria_tacz_opt.door.suppress_draw"),
                        DoorAnimationConfig.suppressDuringDraw)
                .setDefaultValue(true)
                .setSaveConsumer(v -> DoorAnimationConfig.suppressDuringDraw = v)
                .build());
        doorSuppression.add(entry.startBooleanToggle(
                        Component.translatable("config.katuria_tacz_opt.door.yield_to_taa"),
                        DoorAnimationConfig.yieldToTaczAnimationAdditions)
                .setDefaultValue(true)
                .setTooltip(Component.translatable("config.katuria_tacz_opt.door.yield_to_taa.desc"))
                .setSaveConsumer(v -> DoorAnimationConfig.yieldToTaczAnimationAdditions = v)
                .build());
        doorSub.add(entry.startSubCategory(
                        Component.translatable("config.katuria_tacz_opt.sub.door_suppression"),
                        (List<AbstractConfigListEntry>) (List<?>) doorSuppression)
                .setExpanded(false)
                .build());

        tab.addEntry(doorSub.build());

        // Sub 4: [Experimental] Tactical Magazine Check (Hold R)
        String magCheckKey = "config.katuria_tacz_opt.magcheck";
        SubCategoryBuilder magCheckSub = entry.startSubCategory(
                Component.translatable("config.katuria_tacz_opt.sub.magcheck")
        ).setExpanded(true);
        magCheckSub.add(entry.startTextDescription(
                Component.translatable(magCheckKey + ".experimental_notice")
        ).build());
        magCheckSub.add(entry.startBooleanToggle(
                        Component.translatable(magCheckKey + ".enabled"),
                        MagCheckConfig.enabled)
                .setDefaultValue(true)
                .setTooltip(Component.translatable(magCheckKey + ".enabled.desc"))
                .setSaveConsumer(v -> MagCheckConfig.enabled = v)
                .build());
        magCheckSub.add(entry.startIntSlider(
                        Component.translatable(magCheckKey + ".hold_threshold_ms"),
                        MagCheckConfig.holdThresholdMs, 140, 600)
                .setDefaultValue(260)
                .setTooltip(Component.translatable(magCheckKey + ".hold_threshold_ms.desc"))
                .setSaveConsumer(v -> MagCheckConfig.holdThresholdMs = v)
                .build());
        magCheckSub.add(entry.startDoubleField(
                        Component.translatable(magCheckKey + ".animation_speed"),
                        MagCheckConfig.animationSpeed)
                .setDefaultValue(1.0).setMin(0.6).setMax(1.6)
                .setTooltip(Component.translatable(magCheckKey + ".animation_speed.desc"))
                .setSaveConsumer(v -> MagCheckConfig.animationSpeed = v)
                .build());
        magCheckSub.add(entry.startBooleanToggle(
                        Component.translatable(magCheckKey + ".enable_audio_cues"),
                        MagCheckConfig.enableAudioCues)
                .setDefaultValue(true)
                .setTooltip(Component.translatable(magCheckKey + ".enable_audio_cues.desc"))
                .setSaveConsumer(v -> MagCheckConfig.enableAudioCues = v)
                .build());
        magCheckSub.add(entry.startBooleanToggle(
                        Component.translatable(magCheckKey + ".enable_third_person_sync"),
                        MagCheckConfig.enableThirdPersonSync)
                .setDefaultValue(true)
                .setTooltip(Component.translatable(magCheckKey + ".enable_third_person_sync.desc"))
                .setSaveConsumer(v -> MagCheckConfig.enableThirdPersonSync = v)
                .build());
        magCheckSub.add(entry.startBooleanToggle(
                        Component.translatable(magCheckKey + ".interrupt_check_on_shoot"),
                        MagCheckConfig.interruptCheckOnShoot)
                .setDefaultValue(true)
                .setTooltip(Component.translatable(magCheckKey + ".interrupt_check_on_shoot.desc"))
                .setSaveConsumer(v -> MagCheckConfig.interruptCheckOnShoot = v)
                .build());
        magCheckSub.add(entry.startBooleanToggle(
                        Component.translatable(magCheckKey + ".interrupt_reload_on_shoot"),
                        MagCheckConfig.interruptReloadOnShoot)
                .setDefaultValue(false)
                .setTooltip(Component.translatable(magCheckKey + ".interrupt_reload_on_shoot.desc"))
                .setSaveConsumer(v -> MagCheckConfig.interruptReloadOnShoot = v)
                .build());
        magCheckSub.add(entry.startBooleanToggle(
                        Component.translatable(magCheckKey + ".show_hud"),
                        MagCheckConfig.showHud)
                .setDefaultValue(true)
                .setTooltip(Component.translatable(magCheckKey + ".show_hud.desc"))
                .setSaveConsumer(v -> MagCheckConfig.showHud = v)
                .build());
        magCheckSub.add(entry.startEnumSelector(
                        Component.translatable(magCheckKey + ".readout_mode"),
                        MagCheckConfig.ReadoutMode.class,
                        MagCheckConfig.readoutMode != null ? MagCheckConfig.readoutMode : MagCheckConfig.ReadoutMode.BOTH)
                .setDefaultValue(MagCheckConfig.ReadoutMode.BOTH)
                .setTooltip(Component.translatable(magCheckKey + ".readout_mode.desc"))
                .setEnumNameProvider(v -> Component.translatable(magCheckKey + ".readout_mode." + v.name().toLowerCase(Locale.ROOT)))
                .setSaveConsumer(v -> MagCheckConfig.readoutMode = v)
                .build());
        magCheckSub.add(entry.startBooleanToggle(
                        Component.translatable(magCheckKey + ".hud_follow_mag"),
                        MagCheckConfig.hudFollowMag)
                .setDefaultValue(true)
                .setTooltip(Component.translatable(magCheckKey + ".hud_follow_mag.desc"))
                .setSaveConsumer(v -> MagCheckConfig.hudFollowMag = v)
                .build());

        List<AbstractConfigListEntry<?>> magCheckHudTuning = new ArrayList<>();
        magCheckHudTuning.add(entry.startDoubleField(
                        Component.translatable(magCheckKey + ".hud_opacity"),
                        MagCheckConfig.hudOpacity)
                .setDefaultValue(0.92).setMin(0.20).setMax(1.0)
                .setTooltip(Component.translatable(magCheckKey + ".hud_opacity.desc"))
                .setSaveConsumer(v -> MagCheckConfig.hudOpacity = v)
                .build());
        magCheckHudTuning.add(entry.startDoubleField(
                        Component.translatable(magCheckKey + ".hud_scale"),
                        MagCheckConfig.hudScale)
                .setDefaultValue(1.0).setMin(0.6).setMax(1.6)
                .setTooltip(Component.translatable(magCheckKey + ".hud_scale.desc"))
                .setSaveConsumer(v -> MagCheckConfig.hudScale = v)
                .build());
        magCheckHudTuning.add(entry.startIntSlider(
                        Component.translatable(magCheckKey + ".hud_offset_x"),
                        MagCheckConfig.hudOffsetX, -300, 300)
                .setDefaultValue(0)
                .setTooltip(Component.translatable(magCheckKey + ".hud_offset_x.desc"))
                .setSaveConsumer(v -> MagCheckConfig.hudOffsetX = v)
                .build());
        magCheckHudTuning.add(entry.startIntSlider(
                        Component.translatable(magCheckKey + ".hud_offset_y"),
                        MagCheckConfig.hudOffsetY, -200, 200)
                .setDefaultValue(0)
                .setTooltip(Component.translatable(magCheckKey + ".hud_offset_y.desc"))
                .setSaveConsumer(v -> MagCheckConfig.hudOffsetY = v)
                .build());
        magCheckSub.add(entry.startSubCategory(
                        Component.translatable("config.katuria_tacz_opt.sub.magcheck_hud_tuning"),
                        (List<AbstractConfigListEntry>) (List<?>) magCheckHudTuning)
                .setExpanded(false)
                .build());
        tab.addEntry(magCheckSub.build());
    }

    // =========================================================================
    // Tab 4: Camera & Mod Synergy (All external mod integrations in ONE tab)
    // =========================================================================
    private static void buildCameraAndSynergyTab(ConfigBuilder builder, ConfigEntryBuilder entry) {
        ConfigCategory tab = builder.getOrCreateCategory(Component.translatable("config.katuria_tacz_opt.tab.synergy"));

        // Sub: ShoulderSurfing Reloaded
        SubCategoryBuilder ssSub = entry.startSubCategory(
                Component.translatable("config.katuria_tacz_opt.sub.shouldersurfing")
        ).setExpanded(true);
        ssSub.add(entry.startBooleanToggle(Component.translatable("gd656peek.config.shoulderSurfingSyncEnabled"), Config.shoulderSurfingSyncEnabled)
                .setDefaultValue(true)
                .setTooltip(Component.translatable("gd656peek.config.shoulderSurfingSyncEnabled.tooltip"))
                .setSaveConsumer(v -> Config.shoulderSurfingSyncEnabled = v)
                .build());
        ssSub.add(entry.startBooleanToggle(Component.translatable("gd656peek.config.shoulderSurfingAimPointSync"), Config.shoulderSurfingAimPointSync)
                .setDefaultValue(true)
                .setTooltip(Component.translatable("gd656peek.config.shoulderSurfingAimPointSync.tooltip"))
                .setSaveConsumer(v -> Config.shoulderSurfingAimPointSync = v)
                .build());
        ssSub.add(entry.startDoubleField(Component.translatable("gd656peek.config.shoulderSurfingExtraOffset"), Config.shoulderSurfingExtraOffset)
                .setDefaultValue(0.45).setMin(0.0).setMax(1.5)
                .setTooltip(Component.translatable("gd656peek.config.shoulderSurfingExtraOffset.tooltip"))
                .setSaveConsumer(v -> Config.shoulderSurfingExtraOffset = v)
                .build());
        ssSub.add(entry.startEnumSelector(
                        Component.translatable("gd656peek.config.shoulderSurfingReturnMode"),
                        Config.ShoulderSurfingReturnMode.class,
                        Config.shoulderSurfingReturnMode)
                .setDefaultValue(Config.ShoulderSurfingReturnMode.KEEP_SWAPPED_SHOULDER)
                .setEnumNameProvider(v -> Component.translatable("gd656peek.enum.shoulder_return." + ((Config.ShoulderSurfingReturnMode) v).id))
                .setTooltip(Component.translatable("gd656peek.config.shoulderSurfingReturnMode.tooltip"))
                .setSaveConsumer(v -> Config.shoulderSurfingReturnMode = v)
                .build());
        ssSub.add(entry.startBooleanToggle(Component.translatable("gd656peek.config.thirdPersonCameraRollEnabled"), Config.thirdPersonCameraRollEnabled)
                .setDefaultValue(false)
                .setTooltip(Component.translatable("gd656peek.config.thirdPersonCameraRollEnabled.tooltip"))
                .setSaveConsumer(v -> Config.thirdPersonCameraRollEnabled = v)
                .build());
        ssSub.add(entry.startDoubleField(Component.translatable("gd656peek.config.thirdPersonLeanAngle"), Config.thirdPersonLeanAngle)
                .setDefaultValue(15.0).setMin(0.0).setMax(30.0)
                .setTooltip(Component.translatable("gd656peek.config.thirdPersonLeanAngle.tooltip"))
                .setSaveConsumer(v -> Config.thirdPersonLeanAngle = v)
                .build());
        tab.addEntry(ssSub.build());

        // Sub: CrosshairBobbingMod
        SubCategoryBuilder xbobSub = entry.startSubCategory(
                Component.translatable("config.taczlabs.compat.xbob_group")
        ).setExpanded(true);
        xbobSub.add(entry.startEnumSelector(
                        Component.translatable("config.taczlabs.compat.bobbing_mode"),
                        CompatConfig.BobbingFollowMode.class,
                        CompatConfig.bobbingFollowMode.get())
                .setDefaultValue(CompatConfig.BobbingFollowMode.TRANSLATE_ONLY)
                .setTooltip(Component.translatable("config.taczlabs.compat.bobbing_mode.desc"))
                .setEnumNameProvider(v -> Component.translatable("config.taczlabs.compat.bobbing_mode." + v.name().toLowerCase(Locale.ROOT)))
                .setSaveConsumer(CompatConfig.bobbingFollowMode::set)
                .build());
        xbobSub.add(entry.startDoubleField(
                        Component.translatable("config.taczlabs.compat.bobbing_intensity"),
                        CompatConfig.bobbingFollowIntensity.get())
                .setDefaultValue(1.0).setMin(0.0).setMax(2.0)
                .setSaveConsumer(CompatConfig.bobbingFollowIntensity::set)
                .build());
        xbobSub.add(entry.startBooleanToggle(
                        Component.translatable("config.taczlabs.compat.indicator_follow_bobbing"),
                        CompatConfig.indicatorFollowBobbing.get())
                .setDefaultValue(true)
                .setTooltip(Component.translatable("config.taczlabs.compat.indicator_follow_bobbing.desc"))
                .setSaveConsumer(CompatConfig.indicatorFollowBobbing::set)
                .build());
        xbobSub.add(entry.startDoubleField(
                        Component.translatable("config.taczlabs.compat.indicator_bobbing_intensity"),
                        CompatConfig.indicatorBobbingIntensity.get())
                .setDefaultValue(1.0).setMin(0.0).setMax(2.0)
                .setSaveConsumer(CompatConfig.indicatorBobbingIntensity::set)
                .build());
        xbobSub.add(entry.startEnumSelector(
                        Component.translatable("config.taczlabs.compat.reload_behavior"),
                        CompatConfig.ReloadCrosshairBehavior.class,
                        CompatConfig.reloadCrosshairBehavior.get())
                .setDefaultValue(CompatConfig.ReloadCrosshairBehavior.HIDE)
                .setTooltip(Component.translatable("config.taczlabs.compat.reload_behavior.desc"))
                .setEnumNameProvider(v -> Component.translatable("config.taczlabs.compat.reload_behavior." + v.name().toLowerCase(Locale.ROOT)))
                .setSaveConsumer(CompatConfig.reloadCrosshairBehavior::set)
                .build());
        tab.addEntry(xbobSub.build());

        // Sub: TaCZ Tweaks
        SubCategoryBuilder tweaksSub = entry.startSubCategory(
                Component.translatable("config.taczlabs.compat.tweaks_group")
        ).setExpanded(true);
        tweaksSub.add(entry.startBooleanToggle(
                        Component.translatable("config.taczlabs.compat.respect_tacz_tweaks"),
                        CompatConfig.respectTaCZTweaksHideHitMarkers.get())
                .setDefaultValue(true)
                .setTooltip(Component.translatable("config.taczlabs.compat.respect_tacz_tweaks.desc"))
                .setSaveConsumer(CompatConfig.respectTaCZTweaksHideHitMarkers::set)
                .build());
        tweaksSub.add(entry.startDoubleField(
                        Component.translatable("gd656peek.config.taczTweaksTiltGunRollMultiplier"),
                        Config.taczTweaksTiltGunRollMultiplier)
                .setDefaultValue(0.75).setMin(0.0).setMax(1.5)
                .setTooltip(Component.translatable("gd656peek.config.taczTweaksTiltGunRollMultiplier.tooltip"))
                .setSaveConsumer(v -> Config.taczTweaksTiltGunRollMultiplier = v)
                .build());
        tab.addEntry(tweaksSub.build());

        // Sub: gd656killicon & UI Mods
        SubCategoryBuilder gdSub = entry.startSubCategory(
                Component.translatable("config.taczlabs.compat.gd656_group")
        ).setExpanded(true);
        gdSub.add(entry.startEnumSelector(
                        Component.translatable("config.taczlabs.compat.kill_amount_policy"),
                        CompatConfig.KillAmountPolicy.class,
                        CompatConfig.taczKillAmountPolicy.get())
                .setDefaultValue(CompatConfig.KillAmountPolicy.AUTO_HIDE_WITH_GD656)
                .setTooltip(Component.translatable("config.taczlabs.compat.kill_amount_policy.desc"))
                .setEnumNameProvider(v -> Component.translatable("config.taczlabs.compat.kill_amount_policy." + v.name().toLowerCase(Locale.ROOT)))
                .setSaveConsumer(CompatConfig.taczKillAmountPolicy::set)
                .build());
        gdSub.add(entry.startBooleanToggle(
                        Component.translatable("config.taczlabs.compat.gd656_cross_event"),
                        CompatConfig.gd656CrossEventKillIndicator.get())
                .setDefaultValue(true)
                .setTooltip(Component.translatable("config.taczlabs.compat.gd656_cross_event.desc"))
                .setSaveConsumer(CompatConfig.gd656CrossEventKillIndicator::set)
                .build());
        gdSub.add(entry.startBooleanToggle(
                        Component.translatable("config.taczlabs.compat.gd656_only_gun"),
                        CompatConfig.gd656CrossEventOnlyWhenHoldingGun.get())
                .setDefaultValue(false)
                .setTooltip(Component.translatable("config.taczlabs.compat.gd656_only_gun.desc"))
                .setSaveConsumer(CompatConfig.gd656CrossEventOnlyWhenHoldingGun::set)
                .build());
        gdSub.add(entry.startBooleanToggle(
                        Component.translatable("config.taczlabs.compat.gd656_sound_when_hidden"),
                        CompatConfig.gd656PlaySoundWhenIconHidden.get())
                .setDefaultValue(true)
                .setTooltip(Component.translatable("config.taczlabs.compat.gd656_sound_when_hidden.desc"))
                .setSaveConsumer(CompatConfig.gd656PlaySoundWhenIconHidden::set)
                .build());
        tab.addEntry(gdSub.build());

        // Sub: HandyCam Synergy (Sustained ADS Arm Fatigue)
        String fatigueKey = "config.katuria_tacz_opt.recoil.fatigue";
        SubCategoryBuilder handyCamSub = entry.startSubCategory(
                Component.translatable("config.katuria_tacz_opt.sub.handycam")
        ).setExpanded(true);
        handyCamSub.add(entry.startBooleanToggle(
                        Component.translatable(fatigueKey + ".enabled"),
                        RecoilCurveConfig.fatigueEnabled)
                .setDefaultValue(true)
                .setTooltip(Component.translatable(fatigueKey + ".desc"))
                .setSaveConsumer(v -> RecoilCurveConfig.fatigueEnabled = v)
                .build());
        handyCamSub.add(entry.startDoubleField(
                        Component.translatable(fatigueKey + ".strength"),
                        RecoilCurveConfig.fatigueStrength)
                .setDefaultValue(1.0).setMin(0.0).setMax(2.0)
                .setSaveConsumer(v -> RecoilCurveConfig.fatigueStrength = v)
                .build());
        handyCamSub.add(entry.startDoubleField(
                        Component.translatable(fatigueKey + ".frequency_scale"),
                        RecoilCurveConfig.fatigueFrequencyScale)
                .setDefaultValue(1.0).setMin(0.2).setMax(1.5)
                .setTooltip(Component.translatable(fatigueKey + ".frequency_scale.tooltip"))
                .setSaveConsumer(v -> RecoilCurveConfig.fatigueFrequencyScale = v)
                .build());
        handyCamSub.add(entry.startDoubleField(
                        Component.translatable(fatigueKey + ".weight"),
                        RecoilCurveConfig.fatigueWeightStrength)
                .setDefaultValue(1.0).setMin(0.0).setMax(2.0)
                .setTooltip(Component.translatable(fatigueKey + ".weight.tooltip"))
                .setSaveConsumer(v -> RecoilCurveConfig.fatigueWeightStrength = v)
                .build());
        handyCamSub.add(entry.startDoubleField(
                        Component.translatable(fatigueKey + ".build"),
                        RecoilCurveConfig.fatigueBuildSeconds)
                .setDefaultValue(3.0).setMin(0.5).setMax(12.0)
                .setSaveConsumer(v -> RecoilCurveConfig.fatigueBuildSeconds = v)
                .build());
        handyCamSub.add(entry.startDoubleField(
                        Component.translatable(fatigueKey + ".recovery"),
                        RecoilCurveConfig.fatigueRecoverySeconds)
                .setDefaultValue(4.0).setMin(0.5).setMax(20.0)
                .setSaveConsumer(v -> RecoilCurveConfig.fatigueRecoverySeconds = v)
                .build());
        handyCamSub.add(entry.startDoubleField(
                        Component.translatable(fatigueKey + ".crouch"),
                        RecoilCurveConfig.crouchEffort)
                .setDefaultValue(0.75).setMin(0.0).setMax(1.0)
                .setSaveConsumer(v -> RecoilCurveConfig.crouchEffort = v)
                .build());
        tab.addEntry(handyCamSub.build());

        // Sub: Tactical Hold Breath (HandyCam & ADS Stabilization)
        String breathKey = "config.katuria_tacz_opt.breath";
        SubCategoryBuilder breathSub = entry.startSubCategory(
                Component.translatable("config.katuria_tacz_opt.sub.hold_breath")
        ).setExpanded(true);
        breathSub.add(entry.startBooleanToggle(
                        Component.translatable(breathKey + ".enabled"),
                        HoldBreathConfig.enabled)
                .setDefaultValue(true)
                .setTooltip(Component.translatable(breathKey + ".enabled.desc"))
                .setSaveConsumer(v -> HoldBreathConfig.enabled = v)
                .build());
        breathSub.add(entry.startEnumSelector(
                        Component.translatable(breathKey + ".input_mode"),
                        HoldBreathConfig.InputMode.class,
                        HoldBreathConfig.inputMode)
                .setDefaultValue(HoldBreathConfig.InputMode.HOLD)
                .setTooltip(Component.translatable(breathKey + ".input_mode.desc"))
                .setEnumNameProvider(v -> Component.translatable(breathKey + ".input_mode." + v.name().toLowerCase(Locale.ROOT)))
                .setSaveConsumer(v -> HoldBreathConfig.inputMode = v)
                .build());
        breathSub.add(entry.startBooleanToggle(
                        Component.translatable(breathKey + ".require_ads"),
                        HoldBreathConfig.requireAds)
                .setDefaultValue(true)
                .setTooltip(Component.translatable(breathKey + ".require_ads.desc"))
                .setSaveConsumer(v -> HoldBreathConfig.requireAds = v)
                .build());
        breathSub.add(entry.startDoubleField(
                        Component.translatable(breathKey + ".base_duration"),
                        HoldBreathConfig.baseDurationSeconds)
                .setDefaultValue(5.0).setMin(1.0).setMax(20.0)
                .setTooltip(Component.translatable(breathKey + ".base_duration.desc"))
                .setSaveConsumer(v -> HoldBreathConfig.baseDurationSeconds = v)
                .build());
        breathSub.add(entry.startDoubleField(
                        Component.translatable(breathKey + ".crouch_multiplier"),
                        HoldBreathConfig.crouchDurationMultiplier)
                .setDefaultValue(1.35).setMin(1.0).setMax(2.5)
                .setTooltip(Component.translatable(breathKey + ".crouch_multiplier.desc"))
                .setSaveConsumer(v -> HoldBreathConfig.crouchDurationMultiplier = v)
                .build());
        breathSub.add(entry.startDoubleField(
                        Component.translatable(breathKey + ".prone_multiplier"),
                        HoldBreathConfig.proneDurationMultiplier)
                .setDefaultValue(1.75).setMin(1.0).setMax(3.0)
                .setTooltip(Component.translatable(breathKey + ".prone_multiplier.desc"))
                .setSaveConsumer(v -> HoldBreathConfig.proneDurationMultiplier = v)
                .build());
        breathSub.add(entry.startDoubleField(
                        Component.translatable(breathKey + ".weight_impact"),
                        HoldBreathConfig.weightImpact)
                .setDefaultValue(1.0).setMin(0.0).setMax(2.0)
                .setTooltip(Component.translatable(breathKey + ".weight_impact.desc"))
                .setSaveConsumer(v -> HoldBreathConfig.weightImpact = v)
                .build());
        breathSub.add(entry.startDoubleField(
                        Component.translatable(breathKey + ".rest_cooldown"),
                        HoldBreathConfig.restCooldownSeconds)
                .setDefaultValue(3.0).setMin(0.5).setMax(15.0)
                .setTooltip(Component.translatable(breathKey + ".rest_cooldown.desc"))
                .setSaveConsumer(v -> HoldBreathConfig.restCooldownSeconds = v)
                .build());
        breathSub.add(entry.startDoubleField(
                        Component.translatable(breathKey + ".min_rest_cooldown"),
                        HoldBreathConfig.minRestCooldownSeconds)
                .setDefaultValue(1.2).setMin(0.0).setMax(10.0)
                .setTooltip(Component.translatable(breathKey + ".min_rest_cooldown.desc"))
                .setSaveConsumer(v -> HoldBreathConfig.minRestCooldownSeconds = v)
                .build());
        breathSub.add(entry.startDoubleField(
                        Component.translatable(breathKey + ".recovery_seconds"),
                        HoldBreathConfig.recoverySeconds)
                .setDefaultValue(5.0).setMin(1.0).setMax(20.0)
                .setTooltip(Component.translatable(breathKey + ".recovery_seconds.desc"))
                .setSaveConsumer(v -> HoldBreathConfig.recoverySeconds = v)
                .build());
        breathSub.add(entry.startDoubleField(
                        Component.translatable(breathKey + ".min_resume_fraction"),
                        HoldBreathConfig.minResumeFraction)
                .setDefaultValue(0.25).setMin(0.05).setMax(1.0)
                .setTooltip(Component.translatable(breathKey + ".min_resume_fraction.desc"))
                .setSaveConsumer(v -> HoldBreathConfig.minResumeFraction = v)
                .build());
        breathSub.add(entry.startDoubleField(
                        Component.translatable(breathKey + ".engage_seconds"),
                        HoldBreathConfig.engageSeconds)
                .setDefaultValue(0.20).setMin(0.05).setMax(0.60)
                .setTooltip(Component.translatable(breathKey + ".engage_seconds.desc"))
                .setSaveConsumer(v -> HoldBreathConfig.engageSeconds = v)
                .build());
        breathSub.add(entry.startDoubleField(
                        Component.translatable(breathKey + ".release_seconds"),
                        HoldBreathConfig.releaseSeconds)
                .setDefaultValue(0.30).setMin(0.05).setMax(0.80)
                .setTooltip(Component.translatable(breathKey + ".release_seconds.desc"))
                .setSaveConsumer(v -> HoldBreathConfig.releaseSeconds = v)
                .build());
        breathSub.add(entry.startBooleanToggle(
                        Component.translatable(breathKey + ".cancel_on_damage"),
                        HoldBreathConfig.cancelOnDamage)
                .setDefaultValue(true)
                .setTooltip(Component.translatable(breathKey + ".cancel_on_damage.desc"))
                .setSaveConsumer(v -> HoldBreathConfig.cancelOnDamage = v)
                .build());
        breathSub.add(entry.startDoubleField(
                        Component.translatable(breathKey + ".exhale_gasp"),
                        HoldBreathConfig.exhaleGaspStrength)
                .setDefaultValue(0.55).setMin(0.0).setMax(2.0)
                .setTooltip(Component.translatable(breathKey + ".exhale_gasp.desc"))
                .setSaveConsumer(v -> HoldBreathConfig.exhaleGaspStrength = v)
                .build());
        breathSub.add(entry.startBooleanToggle(
                        Component.translatable(breathKey + ".suppress_crosshair_sway"),
                        HoldBreathConfig.suppressHandyCamCrosshairSway)
                .setDefaultValue(true)
                .setTooltip(Component.translatable(breathKey + ".suppress_crosshair_sway.desc"))
                .setSaveConsumer(v -> HoldBreathConfig.suppressHandyCamCrosshairSway = v)
                .build());
        breathSub.add(entry.startBooleanToggle(
                        Component.translatable(breathKey + ".show_hud"),
                        HoldBreathConfig.showHudBar)
                .setDefaultValue(true)
                .setTooltip(Component.translatable(breathKey + ".show_hud.desc"))
                .setSaveConsumer(v -> HoldBreathConfig.showHudBar = v)
                .build());
        breathSub.add(entry.startEnumSelector(
                        Component.translatable(breathKey + ".hud_position"),
                        HoldBreathConfig.HudPosition.class,
                        HoldBreathConfig.hudPosition)
                .setDefaultValue(HoldBreathConfig.HudPosition.RIGHT_EDGE)
                .setTooltip(Component.translatable(breathKey + ".hud_position.desc"))
                .setEnumNameProvider(v -> Component.translatable(breathKey + ".hud_position." + v.name().toLowerCase(Locale.ROOT)))
                .setSaveConsumer(v -> HoldBreathConfig.hudPosition = v)
                .build());
        breathSub.add(entry.startIntSlider(
                        Component.translatable(breathKey + ".hud_offset_x"),
                        HoldBreathConfig.hudBarOffsetX, -400, 400)
                .setDefaultValue(0)
                .setTooltip(Component.translatable(breathKey + ".hud_offset_x.desc"))
                .setSaveConsumer(v -> HoldBreathConfig.hudBarOffsetX = v)
                .build());
        breathSub.add(entry.startIntSlider(
                        Component.translatable(breathKey + ".hud_offset_y"),
                        HoldBreathConfig.hudBarOffsetY, -300, 300)
                .setDefaultValue(0)
                .setTooltip(Component.translatable(breathKey + ".hud_offset_y.desc"))
                .setSaveConsumer(v -> HoldBreathConfig.hudBarOffsetY = v)
                .build());
        breathSub.add(entry.startDoubleField(
                        Component.translatable(breathKey + ".hud_opacity"),
                        HoldBreathConfig.hudBarOpacity)
                .setDefaultValue(0.85).setMin(0.10).setMax(1.0)
                .setTooltip(Component.translatable(breathKey + ".hud_opacity.desc"))
                .setSaveConsumer(v -> HoldBreathConfig.hudBarOpacity = v)
                .build());
        tab.addEntry(breathSub.build());

        // Sub: Third-Person Gun Tuck (TaCZ Additions x First-to-Third)
        String tuckKey = "config.katuria_tacz_opt.tuck_3p";
        SubCategoryBuilder tuckSub = entry.startSubCategory(
                Component.translatable("config.katuria_tacz_opt.sub.tuck_3p")
        ).setExpanded(true);
        tuckSub.add(entry.startBooleanToggle(
                        Component.translatable(tuckKey + ".enabled"),
                        ThirdPersonGunTuckConfig.enabled)
                .setDefaultValue(true)
                .setTooltip(Component.translatable(tuckKey + ".enabled.desc"))
                .setSaveConsumer(v -> ThirdPersonGunTuckConfig.enabled = v)
                .build());
        tuckSub.add(entry.startBooleanToggle(
                        Component.translatable(tuckKey + ".remote_players"),
                        ThirdPersonGunTuckConfig.includeRemotePlayers)
                .setDefaultValue(true)
                .setTooltip(Component.translatable(tuckKey + ".remote_players.desc"))
                .setSaveConsumer(v -> ThirdPersonGunTuckConfig.includeRemotePlayers = v)
                .build());
        tuckSub.add(entry.startDoubleField(
                        Component.translatable(tuckKey + ".angle_scale"),
                        ThirdPersonGunTuckConfig.angleScale)
                .setDefaultValue(0.90).setMin(0.10).setMax(1.50)
                .setTooltip(Component.translatable(tuckKey + ".angle_scale.desc"))
                .setSaveConsumer(v -> ThirdPersonGunTuckConfig.angleScale = v)
                .build());
        tuckSub.add(entry.startDoubleField(
                        Component.translatable(tuckKey + ".translate_scale"),
                        ThirdPersonGunTuckConfig.translateScale)
                .setDefaultValue(0.26).setMin(0.00).setMax(1.00)
                .setTooltip(Component.translatable(tuckKey + ".translate_scale.desc"))
                .setSaveConsumer(v -> ThirdPersonGunTuckConfig.translateScale = v)
                .build());
        tuckSub.add(entry.startDoubleField(
                        Component.translatable(tuckKey + ".pivot_z"),
                        ThirdPersonGunTuckConfig.pivotZ)
                .setDefaultValue(0.38).setMin(0.00).setMax(0.80)
                .setTooltip(Component.translatable(tuckKey + ".pivot_z.desc"))
                .setSaveConsumer(v -> ThirdPersonGunTuckConfig.pivotZ = v)
                .build());
        tab.addEntry(tuckSub.build());
    }

    // =========================================================================
    // Tab 5: Multiplayer & Server Rules
    // =========================================================================
    private static void buildServerRulesTab(
            ConfigBuilder builder,
            ConfigEntryBuilder entry,
            boolean remoteMultiplayer,
            ServerConfig.Snapshot displayServer
    ) {
        ConfigCategory serverCat = builder.getOrCreateCategory(Component.translatable("config.katuria_tacz_opt.tab.server"));

        if (remoteMultiplayer) {
            serverCat.addEntry(entry.startTextDescription(Component.translatable("gd656peek.config.server.remote_notice")).build());
        }

        serverCat.addEntry(entry.startBooleanToggle(Component.translatable("gd656peek.config.keepFeetStationary"), displayServer.keepFeetStationary)
                .setDefaultValue(true)
                .setTooltip(Component.translatable("gd656peek.config.keepFeetStationary.tooltip"))
                .setSaveConsumer(v -> ServerConfig.keepFeetStationary = v)
                .build());
        serverCat.addEntry(entry.startDoubleField(Component.translatable("gd656peek.config.playerLateralOffset"), displayServer.playerLateralOffset)
                .setDefaultValue(0.35).setMin(0.0).setMax(3.0)
                .setTooltip(Component.translatable("gd656peek.config.playerLateralOffset.tooltip"))
                .setSaveConsumer(v -> ServerConfig.playerLateralOffset = v)
                .build());
        serverCat.addEntry(entry.startBooleanToggle(Component.translatable("gd656peek.config.cornerBraceRecoilEnabled"), displayServer.cornerBraceRecoilEnabled)
                .setDefaultValue(true)
                .setTooltip(Component.translatable("gd656peek.config.cornerBraceRecoilEnabled.tooltip"))
                .setSaveConsumer(v -> ServerConfig.cornerBraceRecoilEnabled = v)
                .build());
        serverCat.addEntry(entry.startBooleanToggle(Component.translatable("gd656peek.config.cornerBraceRequireCover"), displayServer.cornerBraceRequireCover)
                .setDefaultValue(true)
                .setTooltip(Component.translatable("gd656peek.config.cornerBraceRequireCover.tooltip"))
                .setSaveConsumer(v -> ServerConfig.cornerBraceRequireCover = v)
                .build());
        serverCat.addEntry(entry.startDoubleField(Component.translatable("gd656peek.config.cornerBracePitchRecoilMultiplier"), displayServer.cornerBracePitchRecoilMultiplier)
                .setDefaultValue(0.82).setMin(0.30).setMax(1.00)
                .setTooltip(Component.translatable("gd656peek.config.cornerBracePitchRecoilMultiplier.tooltip"))
                .setSaveConsumer(v -> ServerConfig.cornerBracePitchRecoilMultiplier = v)
                .build());
        serverCat.addEntry(entry.startDoubleField(Component.translatable("gd656peek.config.cornerBraceYawRecoilMultiplier"), displayServer.cornerBraceYawRecoilMultiplier)
                .setDefaultValue(0.80).setMin(0.30).setMax(1.00)
                .setTooltip(Component.translatable("gd656peek.config.cornerBraceYawRecoilMultiplier.tooltip"))
                .setSaveConsumer(v -> ServerConfig.cornerBraceYawRecoilMultiplier = v)
                .build());
        serverCat.addEntry(entry.startBooleanToggle(Component.translatable("gd656peek.config.allowPeekWhenProne"), displayServer.allowPeekWhenProne)
                .setDefaultValue(true)
                .setTooltip(Component.translatable("gd656peek.config.allowPeekWhenProne.tooltip"))
                .setSaveConsumer(v -> ServerConfig.allowPeekWhenProne = v)
                .build());
        serverCat.addEntry(entry.startBooleanToggle(Component.translatable("gd656peek.config.allowPeekWhenSwimming"), displayServer.allowPeekWhenSwimming)
                .setDefaultValue(false)
                .setTooltip(Component.translatable("gd656peek.config.allowPeekWhenSwimming.tooltip"))
                .setSaveConsumer(v -> ServerConfig.allowPeekWhenSwimming = v)
                .build());
        serverCat.addEntry(entry.startEnumSelector(
                        Component.translatable("gd656peek.config.sprintPeekBehavior"),
                        PeekRestrictions.SprintPeekBehavior.class,
                        displayServer.sprintPeekBehavior)
                .setDefaultValue(PeekRestrictions.SprintPeekBehavior.CANCEL_SPRINT)
                .setEnumNameProvider(v -> Component.translatable("gd656peek.enum.sprint." + ((PeekRestrictions.SprintPeekBehavior) v).id))
                .setTooltip(Component.translatable("gd656peek.config.sprintPeekBehavior.tooltip"))
                .setSaveConsumer(v -> ServerConfig.sprintPeekBehavior = v)
                .build());
        serverCat.addEntry(entry.startEnumSelector(
                        Component.translatable("gd656peek.config.parcoolActionBehavior"),
                        ParCoolCompat.ParCoolActionBehavior.class,
                        displayServer.parcoolActionBehavior)
                .setDefaultValue(ParCoolCompat.ParCoolActionBehavior.AUTO_PAUSE)
                .setEnumNameProvider(v -> Component.translatable("gd656peek.enum.parcool." + ((ParCoolCompat.ParCoolActionBehavior) v).id))
                .setTooltip(Component.translatable("gd656peek.config.parcoolActionBehavior.tooltip"))
                .setSaveConsumer(v -> ServerConfig.parcoolActionBehavior = v)
                .build());

        SubCategoryBuilder advancedServer = entry.startSubCategory(
                Component.translatable("gd656peek.config.sub.advanced_server")
        ).setExpanded(false);
        advancedServer.add(entry.startBooleanToggle(Component.translatable("gd656peek.config.allowPeekWhenAirborne"), displayServer.allowPeekWhenAirborne)
                .setDefaultValue(true)
                .setTooltip(Component.translatable("gd656peek.config.allowPeekWhenAirborne.tooltip"))
                .setSaveConsumer(v -> ServerConfig.allowPeekWhenAirborne = v)
                .build());
        advancedServer.add(entry.startBooleanToggle(Component.translatable("gd656peek.config.allowPeekWhenMounted"), displayServer.allowPeekWhenMounted)
                .setDefaultValue(false)
                .setTooltip(Component.translatable("gd656peek.config.allowPeekWhenMounted.tooltip"))
                .setSaveConsumer(v -> ServerConfig.allowPeekWhenMounted = v)
                .build());
        advancedServer.add(entry.startBooleanToggle(Component.translatable("gd656peek.config.allowPeekWhenFlying"), displayServer.allowPeekWhenFlying)
                .setDefaultValue(false)
                .setTooltip(Component.translatable("gd656peek.config.allowPeekWhenFlying.tooltip"))
                .setSaveConsumer(v -> ServerConfig.allowPeekWhenFlying = v)
                .build());
        advancedServer.add(entry.startBooleanToggle(Component.translatable("gd656peek.config.disablePeekInSpectatorMode"), displayServer.disablePeekInSpectatorMode)
                .setDefaultValue(true)
                .setTooltip(Component.translatable("gd656peek.config.disablePeekInSpectatorMode.tooltip"))
                .setSaveConsumer(v -> ServerConfig.disablePeekInSpectatorMode = v)
                .build());
        advancedServer.add(entry.startDoubleField(Component.translatable("gd656peek.config.crouchOffsetMultiplier"), displayServer.crouchOffsetMultiplier)
                .setDefaultValue(0.85).setMin(0.0).setMax(1.5)
                .setTooltip(Component.translatable("gd656peek.config.crouchOffsetMultiplier.tooltip"))
                .setSaveConsumer(v -> ServerConfig.crouchOffsetMultiplier = v)
                .build());
        advancedServer.add(entry.startDoubleField(Component.translatable("gd656peek.config.proneOffsetMultiplier"), displayServer.proneOffsetMultiplier)
                .setDefaultValue(0.40).setMin(0.0).setMax(1.5)
                .setTooltip(Component.translatable("gd656peek.config.proneOffsetMultiplier.tooltip"))
                .setSaveConsumer(v -> ServerConfig.proneOffsetMultiplier = v)
                .build());
        advancedServer.add(entry.startDoubleField(Component.translatable("gd656peek.config.peekDurationSeconds"), displayServer.peekDurationSeconds)
                .setDefaultValue(0.05).setMin(0.0).setMax(5.0)
                .setTooltip(Component.translatable("gd656peek.config.peekDurationSeconds.tooltip"))
                .setSaveConsumer(v -> ServerConfig.peekDurationSeconds = v)
                .build());
        advancedServer.add(entry.startDoubleField(Component.translatable("gd656peek.config.peekWeightStrength"), displayServer.peekWeightStrength)
                .setDefaultValue(1.0).setMin(0.0).setMax(2.0)
                .setTooltip(Component.translatable("gd656peek.config.peekWeightStrength.tooltip"))
                .setSaveConsumer(v -> ServerConfig.peekWeightStrength = v)
                .build());
        advancedServer.add(entry.startDoubleField(Component.translatable("gd656peek.config.peekIntervalSeconds"), displayServer.peekIntervalSeconds)
                .setDefaultValue(0.0).setMin(0.0).setMax(5.0)
                .setTooltip(Component.translatable("gd656peek.config.peekIntervalSeconds.tooltip"))
                .setSaveConsumer(v -> ServerConfig.peekIntervalSeconds = v)
                .build());
        advancedServer.add(entry.startBooleanToggle(Component.translatable("gd656peek.config.bypassCooldownOnDirectionSwitch"), displayServer.bypassCooldownOnDirectionSwitch)
                .setDefaultValue(true)
                .setTooltip(Component.translatable("gd656peek.config.bypassCooldownOnDirectionSwitch.tooltip"))
                .setSaveConsumer(v -> ServerConfig.bypassCooldownOnDirectionSwitch = v)
                .build());
        advancedServer.add(entry.startBooleanToggle(Component.translatable("gd656peek.config.keyPeekEnabled"), displayServer.keyPeekEnabled)
                .setDefaultValue(true)
                .setTooltip(Component.translatable("gd656peek.config.keyPeekEnabled.tooltip"))
                .setSaveConsumer(v -> ServerConfig.keyPeekEnabled = v)
                .build());
        advancedServer.add(entry.startBooleanToggle(Component.translatable("gd656peek.config.betterPeekModelEnabled"), displayServer.betterPeekModelEnabled)
                .setDefaultValue(true)
                .setTooltip(Component.translatable("gd656peek.config.betterPeekModelEnabled.tooltip"))
                .setSaveConsumer(v -> ServerConfig.betterPeekModelEnabled = v)
                .build());
        advancedServer.add(entry.startBooleanToggle(Component.translatable("gd656peek.config.preciseHeadHitboxEnabled"), displayServer.preciseHeadHitboxEnabled)
                .setDefaultValue(true)
                .setTooltip(Component.translatable("gd656peek.config.preciseHeadHitboxEnabled.tooltip"))
                .setSaveConsumer(v -> ServerConfig.preciseHeadHitboxEnabled = v)
                .build());
        serverCat.addEntry(advancedServer.build());

        SubCategoryBuilder doorServerSub = entry.startSubCategory(
                Component.translatable("config.katuria_tacz_opt.sub.door_anim_server")
        ).setExpanded(true);
        boolean displayServerDoorAllowed = remoteMultiplayer
                ? DoorInteractionGlobalState.isClientServerAllowed()
                : DoorAnimationConfig.serverAllowDoorAnimation;
        doorServerSub.add(entry.startBooleanToggle(
                        Component.translatable("config.katuria_tacz_opt.door.server_allow"),
                        displayServerDoorAllowed)
                .setDefaultValue(true)
                .setTooltip(Component.translatable("config.katuria_tacz_opt.door.server_allow.desc"))
                .setSaveConsumer(v -> {
                    if (!remoteMultiplayer) {
                        DoorAnimationConfig.serverAllowDoorAnimation = v;
                    }
                })
                .build());
        doorServerSub.add(entry.startBooleanToggle(
                        Component.translatable("config.katuria_tacz_opt.door.server_broadcast_tp"),
                        DoorAnimationConfig.broadcastThirdPersonReach)
                .setDefaultValue(true)
                .setTooltip(Component.translatable("config.katuria_tacz_opt.door.server_broadcast_tp.desc"))
                .setSaveConsumer(v -> {
                    if (!remoteMultiplayer) {
                        DoorAnimationConfig.broadcastThirdPersonReach = v;
                    }
                })
                .build());
        doorServerSub.add(entry.startIntSlider(
                        Component.translatable("config.katuria_tacz_opt.door.server_min_cooldown"),
                        DoorAnimationConfig.serverMinCooldownMs, 50, 1000)
                .setDefaultValue(120)
                .setTooltip(Component.translatable("config.katuria_tacz_opt.door.server_min_cooldown.desc"))
                .setSaveConsumer(v -> {
                    if (!remoteMultiplayer) {
                        DoorAnimationConfig.serverMinCooldownMs = v;
                    }
                })
                .build());
        serverCat.addEntry(doorServerSub.build());

        SubCategoryBuilder calibrationServerSub = entry.startSubCategory(
                Component.translatable("config.katuria_tacz_opt.sub.calibration_server")
        ).setExpanded(true);
        boolean displayCalServerAllowed = remoteMultiplayer
                ? CalibrationConfig.isClientServerAllowed()
                : CalibrationConfig.serverAllowCalibration;
        double displayCalStatScale = remoteMultiplayer
                ? CalibrationConfig.getEffectiveStatScale(true)
                : CalibrationConfig.serverStatScale;
        calibrationServerSub.add(entry.startBooleanToggle(
                        Component.translatable("config.katuria_tacz_opt.calibration.server_allow"),
                        displayCalServerAllowed)
                .setDefaultValue(true)
                .setTooltip(Component.translatable("config.katuria_tacz_opt.calibration.server_allow.desc"))
                .setSaveConsumer(v -> {
                    if (!remoteMultiplayer) {
                        CalibrationConfig.serverAllowCalibration = v;
                    }
                })
                .build());
        calibrationServerSub.add(entry.startDoubleField(
                        Component.translatable("config.katuria_tacz_opt.calibration.server_stat_scale"),
                        displayCalStatScale)
                .setDefaultValue(1.0).setMin(0.0).setMax(2.0)
                .setTooltip(Component.translatable("config.katuria_tacz_opt.calibration.server_stat_scale.desc"))
                .setSaveConsumer(v -> {
                    if (!remoteMultiplayer) {
                        CalibrationConfig.serverStatScale = v;
                    }
                })
                .build());
        serverCat.addEntry(calibrationServerSub.build());
    }

    private static AbstractConfigListEntry<CrosshairType> buildWeaponSelector(
            ConfigEntryBuilder entryBuilder,
            String key,
            ForgeConfigSpec.EnumValue<CrosshairType> configValue
    ) {
        return entryBuilder.startEnumSelector(
                        Component.translatable(key),
                        CrosshairType.class,
                        configValue.get())
                .setDefaultValue(configValue.getDefault())
                .setEnumNameProvider(v -> Component.translatable("config.taczlabs.hud.crosshair." + v.name().toLowerCase(Locale.ROOT)))
                .setSaveConsumer(configValue::set)
                .build();
    }

    private static final class MuzzleHeatDraft {
        static final class ClassDraft {
            int redStartShots;
            int peakShots;
            double coolDownSeconds;

            ClassDraft(int redStartShots, int peakShots, double coolDownSeconds) {
                this.redStartShots = redStartShots;
                this.peakShots = peakShots;
                this.coolDownSeconds = coolDownSeconds;
            }
        }

        boolean enabled;
        double brightness;
        double coolingGraceSeconds;
        final EnumMap<RecoilWeaponKind, ClassDraft> classProfiles = new EnumMap<>(RecoilWeaponKind.class);
        List<String> gunOverrides = new ArrayList<>();

        static MuzzleHeatDraft captureCurrent() {
            MuzzleHeatDraft draft = new MuzzleHeatDraft();
            MuzzleHeatSettings current = MuzzleHeatConfig.settings();
            draft.enabled = MuzzleHeatConfig.enabled;
            draft.brightness = MuzzleHeatConfig.brightness;
            draft.coolingGraceSeconds = MuzzleHeatConfig.coolingGraceSeconds;
            for (Map.Entry<RecoilWeaponKind, MuzzleHeatProfile> entry : MuzzleHeatSettings.defaultClassProfiles().entrySet()) {
                RecoilWeaponKind kind = entry.getKey();
                MuzzleHeatProfile active = current.classProfiles().getOrDefault(kind, entry.getValue());
                draft.classProfiles.put(kind, new ClassDraft(
                        active.redStartShots(),
                        active.peakShots(),
                        active.coolDownSeconds()
                ));
            }
            if (MuzzleHeatConfig.SPEC.isLoaded()) {
                for (String s : MuzzleHeatConfig.GUN_OVERRIDES_CONFIG.get()) {
                    if (s != null) {
                        draft.gunOverrides.add(s);
                    }
                }
            }
            return draft;
        }

        void saveToConfig() {
            EnumMap<RecoilWeaponKind, MuzzleHeatProfile> validated = new EnumMap<>(RecoilWeaponKind.class);
            for (Map.Entry<RecoilWeaponKind, ClassDraft> entry : classProfiles.entrySet()) {
                RecoilWeaponKind kind = entry.getKey();
                ClassDraft cd = entry.getValue();
                int red = Math.max(MuzzleHeatConfig.MIN_RED_START_SHOTS, Math.min(MuzzleHeatConfig.MAX_RED_START_SHOTS, cd.redStartShots));
                int peak = Math.max(Math.max(MuzzleHeatConfig.MIN_PEAK_SHOTS, red + 1), Math.min(MuzzleHeatConfig.MAX_PEAK_SHOTS, cd.peakShots));
                double cool = MuzzleHeatSettings.clampFinite(
                        cd.coolDownSeconds,
                        MuzzleHeatConfig.MIN_COOLDOWN_SECONDS,
                        MuzzleHeatConfig.MAX_COOLDOWN_SECONDS,
                        MuzzleHeatSettings.defaultProfileFor(kind).coolDownSeconds()
                );
                MuzzleHeatProfile profile = MuzzleHeatProfile.ofValidated(red, peak, cool);
                validated.put(kind, profile != null ? profile : MuzzleHeatSettings.defaultProfileFor(kind));
            }
            MuzzleHeatConfig.saveToSpec(enabled, brightness, coolingGraceSeconds, validated, gunOverrides);
        }
    }
}
