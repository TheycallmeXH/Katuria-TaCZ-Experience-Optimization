# Changelog

All notable changes to **Katuria's TacZ Experience Optimization (KTEO)** are documented in this file.

## [1.0.15] - 2026-12-29

### New Features
- **[Experimental] Attachment Rail & AR Buffer-Tube Calibration (`com.katuria.taczopt.calibration.*`, `kteo-calibration.mixins.json`)**:
  - Automatic 3D Bedrock model geometry analyzer (`RailGeometryAnalyzer`) supporting top Picatinny/dovetail rails (`SCOPE`), bottom handguard rails (`GRIP`, respecting front sight posts, barrel step-downs, and magwell obstructions), and bidirectional AR buffer-tube telescopic stocks (`STOCK`, both forward collapse to castle nut/receiver endplate and rearward extension on native AR tubes and `ar_stock_adapter` rifles).
  - Pure mesh-only sliding via `AttachmentRenderCalibrationMixin` (never alters scope camera/eye perspective), clean VBO fallback (`ExternalGunVboCalibrationMixin`), and gun-axis-aligned first-person left-hand foregrip follow with wrist-pivoted forearm reach compensation (`BedrockGunModelCalibrationMixin`, `GripLeftHandCalibrationMixin`).
  - COD / Delta Force style zero-sum stat tuning (`CalibrationStatModel` + `AttachmentCachePropertyMixin`) scaling ADS time, pitch/yaw recoil, aim/hipfire inaccuracy, aim/base move speed, hold-breath duration, and arm fatigue proportionally to usable rail travel (strict identity at `0` and server-configurable `calibrationStatScale`).
  - Embedded military-style `[Experimental]` slider panel inside Z-Tweaks refit drawer (`CalibrationSliderPanel`) with live 3D preview, live callout guide-line tracking (`AttachmentAnchors`), live Tarkov red/green stat comparison bars, Shift notch/6-stop snapping, and full backward-compatible `PresetStore` JSON & share-code sync.
  - Isolated storage under custom gun NBT tag `"KteoCalibration"` (auto-invalidating on attachment swap) and optional-safe channel (`katuria_tacz_opt:calibration`, `acceptMissingOr`) so disabling the feature or uninstalling KTEO safely falls back to stock TaCZ.
- **Tactical FPS Hold Breath System (`com.katuria.taczopt.breath.*`, `HandyCamShakeCompatMixin`)**:
  - Default key **`Left Alt`** (`key.katuria_tacz_opt.hold_breath`), configurable between **Hold** and **Toggle** modes.
  - Smoothly suppresses and re-centers **HandyCam** camera sway (pitch/yaw/roll/breathing Y & mouse-lead crosshair sway) and KTEO's sustained-ADS `ArmFatigue` sway via a C1-smooth steadiness envelope at full monitor refresh rate.
  - Dynamically scales maximum hold duration by **equipped firearm + attachment weight** (`GunWeight.equipped`), **player posture** (`Standing` / `Crouching` / `Prone`), and stock/scope calibration.
  - Enforces configurable **rest cooldown** and lung recovery, auto-interrupts on un-ADS, sprinting, reloading, airborne/ParCool actions, or damage, and displays an auto-fading minimal HUD breath gauge (`RenderGuiEvent.Post`, defaulting to vertical right-screen edge with configurable anchors & X/Y offsets).
- **`TaCZ Additions` Gun Tuck ↔ `tacz_first_to_third` 3rd-Person Compatibility (`com.katuria.taczopt.compat.tuck.*`, `FttGunTuckCompatMixin`)**:
  - Dual-gated soft-compat mixin (`tacz_first_to_third` + `taczadditions`) injecting wall-proximity gun tuck directly into `GunReplay.solve` so both the 3rd-person firearm and both IK arms tuck cleanly near walls, with optional remote player estimation.

### Bug Fixes & Polish
- **Pistol ADS Hitmarker Stability (`AdsSightTracker`)**:
  - Strips reciprocating `slide`/`bolt`/`charging` blowback offsets & rotations when tracking ADS sights (fixing Glock 17, P320, CZ75, and custom slide-optic pistols), softly compresses extreme short-frame pistol muzzle-flip angles, tightens NDC clamping, and adds a responsive anti-spike temporal damper.
- **Magnified Scope Muzzle Glow Masking (`MuzzleGlowRenderer`)**:
  - Suppresses first-person muzzle heat glow while fully ADS through magnified optical scopes (`isScope && activeZoom > 1.35 && aimProgress >= 0.72`) where TaCZ's stencil pass clips the barrel out of the scope lens; 1x red-dot/holo sights, LPVO 1x views, iron sights, and 3rd-person views remain glowing normally.
- **Smooth Sprint & ParCool `FastRun` Body/Head Alignment (`SprintBodyTurnController`, `FttBodyTurnCompatMixin`, `FttGunReplayCompatMixin`, `ParCoolFastRunLeanCompatMixin`, `LegMovementController`)**:
  - Smoothly blends `tacz_first_to_third`'s `BodyTurn` and `GunReplay.toHead` during BOTH normal sprinting and ParCool `FastRun`/`SuperSprint` (eliminating 1-frame snaps and stiff forward-locked torsos), corrects ParCool 3.x's inverted diagonal bank roll direction (`W+D` / `W+A`), and gently softens sideways neck twist so head, torso, and rifle stay naturally aligned.

## [1.0.14] - 2026-12-28

- Consume confirmed TaCZ shots for ADS fatigue and muzzle glow. Preserve burst rounds delivered in a single frame and allow fatigue recovery at zero crouch effort.
- Reuse heat keys across ammo updates, extend cooling grace for slow actions and avoid drawing nested muzzle geometry twice.
- Keep stationary turning consistent across frame rates and reset tracking after teleports and world changes.
- Bound refit blur buffers, preserve depth through resizing and restore third-person view on screen close.
- Check the physical side before initializing client screens. Keep peek protocol 9.

## [1.0.13] - 2026-12-28

Bugfix & stability release addressing equipped muzzle attachment glow, ParCool 3.3.1.1 high-fall actions, and post-landing gun/hand lockups.

### Bug Fixes
- **Equipped Muzzle Attachment Glow (`MuzzlePartLocator`, `MuzzleGlowRenderer`)**:
  - Fixed `FunctionalBedrockPart` false-positive rejection: TaCZ's `BedrockAnimatedModel` instantiates all gun and attachment bones as `FunctionalBedrockPart(null, name)`, which previously caused equipped muzzle attachments, Tier 2/3 built-in barrels, and child bones under `muzzle_default` to hit the negative cache. Now blocks only actual functional nodes (`functionalRenderer != null`), while preserving strict bayonet exclusion (`show_muzzle = true`, `meleeData != null`, and blade keywords).
  - Added support for `"adapter"`-based muzzle attachments mounted under `attachment_adapter` (1P, non-VBO 3P, and VBO 3P paths).
- **ParCool 3.3.1.1 High-Fall Compatibility (`ParCoolCompat`)**:
  - Added `"Tap"` (stationary breakfall action) to `BLOCKING_ACTION_NAMES`.
  - Added reflective detection of ParCool 3.x passive high-fall animation (`PassiveCustomAnimation.fallingAnimationTick >= 14`) so `tacz_first_to_third`'s `GunReplay.layArms` yields cleanly instead of overwriting arms during falls.
- **Post-Landing Stuck Hands / ADS & Shoot Recovery (`FirstPersonRenderGunEventMixin`, `GunUpdateGuard`, `GunStateRecovery`, `TaczCompat`)**:
  - Guarded TaCZ's `FirstPersonRenderGunEvent.applyJumpingSway` against `0.0f / 0.0f = NaN` when `partialTicks == 0.0f` on landing/jump frames, preventing permanent `JUMPING_DYNAMICS` poisoning of first-person gun/hand offsets.
  - Added immediate `NaN`/`Infinity` recovery for `TaCZ Additions` `tuckProgress` and TaCZ `clientAimingProgress`, recovery for uninitialized `clientAimingTimestamp <= 0`, crouched+standing stationary stuck-sprint clearing, and expanded `DEBUG` `[KTEO gun]` diagnostics.

### Verification
- Verified with **231/231 passing JUnit 5 unit tests** across 42 test suites (0 failures, 0 errors, 0 skipped), `0` client class references in dedicated-server entrypoints, and in-game user verification.

---

## [1.0.12] - 2026-12-28

Major gameplay feel, visual polish, shader compatibility, and stability update since `v1.0.0`.

### Highlights & New Features
- **Heated Glowing Muzzle on Sustained Fire (`muzzle_heat.toml`)**:
  - Pure client-side incandescent red-to-orange muzzle glow driven by per-player, per-gun-instance shot tracking (`12 ms` dedup, bounded 128-entry LRU cache, per-class profiles + optional `gunOverrides`, slow-ROF cooling grace calibration).
  - Prefers equipped `AttachmentType.MUZZLE` attachments (suppressors, muzzle brakes, compensators, flash hiders) via deferred post-`renderAccelerated` replay (compatible with Accelerated Rendering `-935` layer, scope stencils, and Oculus shaders); automatically skips bayonets (`show_muzzle = true`, `meleeData`, and blade keywords) while allowing the gun's visible built-in muzzle to glow normally.
  - Resolves built-in `muzzle_default` / muzzle / barrel parts cleanly across compound `gun_and_righthand` wrappers (M4A1, M16, AWP, MP7, P90, SCAR, etc.) and skips models without reliable renderable muzzle geometry.
- **Standing & Crouched In-Place Turn Footsteps (`leg_movement.toml`)**:
  - Compact alternating pivot footsteps driven strictly by horizontal `yBodyRot` with `±180°` wrap-around, `8°/s` angular-velocity deadzone, configurable threshold (`30°` default), and crouch lower-lift grounding (ignores independent camera look and Q/E peeking; exits immediately on prone/swim/riding/parkour/airborne/walk/brake).
- **ADS Arm Fatigue & HandyCam Synergy (`recoil_curves.toml`)**:
  - Re-tuned sustained ADS fire fatigue to larger, slower, controllable low-frequency camera sway (`~1.7x` amplitude, `~0.5x` frequency), added independent `frequencyScale` (`0.2–1.5`), fixed crouched double-attenuation, added C1 soft-knee gain clamp (`< 3.0`), gun weight effort scaling, and moved all fatigue settings into **Camera & Mod Synergy > HandyCam Synergy**.
- **Gun Weight, Peek & Movement Refinements**:
  - Gun weight integration for peek speed and arm fatigue, projectile launch offset refinement, prone 8-way leg movement & crawl detection polish, and tactical crouch idle/walk stance with torso-locked hip sockets.

### Bug Fixes & Compatibility
- **Oculus / Iris Shaders Refit Background Blur**: Fixed missing world background blur and inverted bottom-left 1/4-screen artifact behind the stats panel under shader packs (`IrisApi` detection + `AFTER_LEVEL` hardware depth-mask snapshot + post-final 2-pass Gaussian blur keeping the 3D gun sharp with smooth fade-in/out).
- **Third-Person Refit Screen Gun Visibility**: Opening the Z-Tweaks refit workbench from third-person or Shoulder Surfing now smoothly switches to first-person so the 3D gun preview renders cleanly, and restores exact original perspective, camera orientation, and 3P blur fade-out on close.
- **TaCZ: Labs Real-Time Dynamic Crosshair Spread**: Fixed dead TaCZ 1.2.0 `RecoilModifier` (`ParameterizedCachePair`) cache check, switched bloom tracking to `GunFireEvent`, eliminated double low-pass `1/e` single-shot bloom collapse, unified degree-to-pixel real-time stance/movement/sprint/airborne/ADS scaling, and lowered `ArcCrosshair` minimum radius.
- **Concise Mod Description**: Unified `META-INF/mods.toml` and `gradle.properties` `mod_description` into a clean core-feature summary.
- **Performance & Thread-Safety Hardening**: Made cross-thread recoil splines (`TrackedSplines`), `TaczCompat` lazy init, and `CrosshairShootManager` penalty thread-safe (`volatile`/double-checked locking); eliminated duplicate `ModConfigEvent` baking; added per-frame `RunBrakeController` PoseStack depth reset; preserved `GL_DEPTH_WRITEMASK` in `ScreenBlur`; downgraded `[KTEO gun]` tick logs to `DEBUG`; removed redundant `ParCoolCompat` reflection and hot-path mixin overhead.

### Verification
- Verified with **225/225 passing JUnit 5 unit tests** across 42 test suites (0 failures, 0 errors, 0 skipped), `236/236` EN/ZH localization parity, all 7 `MixinConfigs` + `refmap`, and strict dedicated-server safety.

---

## [1.0.0] - Initial Public Release

First public release unifying five TaCZ 1.20.1 Forge experience enhancement modules under one dedicated-server-safe mod (`katuria_tacz_opt`) with a unified 7-tab Cloth Config UI and lossless legacy config migration.

### Integrated & Enhanced Modules
- **Tactical Peek & Cover** *(based on GD656Peek by Minecraft_GD656, MIT)*:
  - Frame-rate-independent C2 lean dynamics, seamless Q/E transitions, wall-clearance anti-clip limiting, and safe offset recovery.
  - Smart auto-peek, crawl/swim permission controls, corner-brace recoil stabilization, 3-part TaCZ hitboxes, and authoritative server sync.
  - Deep integration with `Shoulder Surfing Reloaded`, `PlayerAnimator`, `FirstBody`, `TaCZ Additions`, `TaCZ Advanced`, and dual-version `ParCool` (`4.0.2.0+` & `3.x`).
- **Crosshair & R6S Kill Indicator** *(based on TaCZ: Labs by Txt_Text, GPL-3.0)*:
  - Batched single-DrawCall dynamic crosshairs with per-class/per-weapon overrides and indicator-only mode.
  - R6S-style converging/expanding kill X with smooth fade-out, feathered edges, and headshot core highlight.
  - ADS 3D true-sight tracking and third-person impact projection synced with KTEO lean eye offsets, plus synergy with `CrosshairBobbingMod`, `TaCZ Tweaks (2.x/3.x)`, and `gd656killicon`.
- **Tarkov-Style 3D Weapon Refit Workbench** *(based on TaCZ: Z-Tweaks by MR1ZK, GPL-3.0)*:
  - Floating 3D bone-anchored attachment callouts, collapsible Tarkov-style stat diff bars, on-demand right-hand drawer, 3D orbit camera, and hover virtual preview.
  - Smooth `200ms` fade-in / `180ms` fade-out 9-tap separable GPU Gaussian world depth-of-field & panel blur (`ScreenBlur.FadeController`) with zero idle overhead.
  - 5 built-in themes (Tarkov, Default TaCZ Cyan, MD3, Aero, Win95), resource-pack theme support, TaCZ 1.2.0 risers/variants/OEM virtual parts, preset codes, and `TaCZ Addon 1.x/2.x` support.
- **Rewritten Tactical Animations** *(inspired by Locknar's Tacz-Animation-Additions)*:
  - **8-Way Tactical Legs**: Frame-rate-independent exponential damping + 45-degree directional sector blending, `tacz_first_to_third` `yBodyRot` alignment, crouch/sprint scaling, and `FirstBody` support.
  - **Tactical Running Brake**: Unified lower-body deceleration gait with rigid-rig 3rd-person root lean (`RenderPlayerEvent`) preventing gun detachment.
  - **TaCZ-Only 1P/3P Door-Interaction Hand Reach**: Smooth support-hand reach for TaCZ 1.2.0 guns on doors/trapdoors/fence gates, optional server-validated 3P broadcast, automatic suppression during ADS/reload/melee/draw/refit/security doors, and OP toggle `/kteo_door_anim`.
- **Optimized FPS Recoil Curves** *(based on TaCZ FPS Recoil Curves / `fpscurve` 1.1.0, MIT)*:
  - Pure-Java recoil spline engine with high-refresh-rate nanosecond sub-frame evaluator (eliminating `1ms` quantization jitter at 120Hz–360Hz+ and lag-spike tail residuals).
  - 5 presets (`CLASSIC_FPS`, `TACTICAL_CRISP`, `COMPETITIVE_TIGHT`, `MILSIM_HEAVY`, `CUSTOM`), smoothstep ADS/hipfire scaling, onset sharpness, recovery smoothness, rhythm reset scale, 8 weapon classes (`RIFLE`, `SMG`, `MG`, `PISTOL`, `SHOTGUN`, `DMR`, `SNIPER`, `RPG`), and 3 fire modes (`SEMI`, `BURST`, `AUTO`).
  - Automatic standalone `fpscurve` yield guard (both MixinPlugin & runtime) and clean TaCZ Additions No-Recovery compatibility.

### Compatibility, Configuration & Quality
- **Third-Person Anti-Gun-Fly Guards**: 4 dedicated `tacz_first_to_third` compatibility mixins (`FttGunReplayCompatMixin`, `FttBodyTurnCompatMixin`, `FttProneCorrectionCompatMixin`, `FttPlayerAnimatorCompatMixin`) preventing firearm detachment and phantom body/prone rotations during `ParCool 4.x/3.x` actions.
- **Unified 7-Tab Cloth Config UI**: Consolidated settings across 7 tabs with full English (`en_us`) and Simplified Chinese (`zh_cn`) localization parity.
- **Lossless Legacy Config Migration**: Automatically copies existing `taczlabs-client.toml`, `z_tweaks-client.toml`, `gd656peek-client.toml`, `gd656peek-server.toml`, and `fpscurve-client.toml` into `config/katuria_tacz_opt/` without modifying originals.
- **Dedicated Server Safety**: Strictly isolates all client configs, GUI screens, animations, and recoil hooks under `Dist.CLIENT`.
- **Automated Verification**: Verified with 127 passing JUnit 5 unit tests.

### Licensing & Non-Commercial Asset Notice
- **Dual-Scope Licensing (`GPL-3.0 (Code) / CC BY-NC-SA 4.0 (Assets)`)**:
  - **Source Code (`LICENSE`)**: Licensed under **GNU GPL-3.0** in compliance with upstream GPL-3.0 modules (`TaCZ: Labs`, `TaCZ: Z-Tweaks`). Any redistribution must retain copyright notices, author attributions, and source availability.
  - **Original Art, Icon & Branding Assets (`LICENSE-ASSETS`)**: `src/main/resources/icon.png` and original Katuria / KTEO branding & visual media are licensed under **CC BY-NC-SA 4.0** (non-commercial; no commercial use, paid modpack bundling, or commercial resale without written permission).
  - **GPL-3.0 §7 Compliance**: Non-commercial asset terms apply strictly to original non-code assets and do not add restrictions to rights granted under GNU GPL-3.0 for the GPL-covered source code.
