# Changelog

All notable changes to **Katuria's TacZ Experience Optimization (KTEO)** are documented in this file.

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
