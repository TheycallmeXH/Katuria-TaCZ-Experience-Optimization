<p align="center">
  <img src="src/main/resources/icon.png" alt="Katuria's TacZ Experience Optimization Logo" width="180" />
</p>

<h1 align="center">Katuria's TacZ Experience Optimization (KTEO)</h1>

<p align="center">
  <b>一站式 Minecraft 1.20.1 Forge《永恒枪械工坊：零 (TaCZ)》体验统合与深度优化模组</b><br/>
  <i>An all-in-one Minecraft 1.20.1 Forge experience suite unifying tactical leaning, R6S hit/kill indicators, Tarkov 3D weapon refitting, rewritten tactical animations, and high-refresh-rate FPS recoil curves for Timeless and Classics Zero (TaCZ).</i>
</p>

<p align="center">
  <a href="https://files.minecraftforge.net/"><img src="https://img.shields.io/badge/Minecraft-1.20.1%20Forge-4caf50.svg" alt="Minecraft 1.20.1 Forge" /></a>
  <a href="https://www.curseforge.com/minecraft/mc-mods/timeless-and-classics-zero"><img src="https://img.shields.io/badge/TaCZ-1.1.4%2B%20%2F%201.2.0-f57c00.svg" alt="TaCZ 1.1.4+ / 1.2.0" /></a>
  <a href="CHANGELOG.md"><img src="https://img.shields.io/badge/Release-v1.0.14-00acc1.svg" alt="Release v1.0.14" /></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-GPL--3.0%20(Code)%20%7C%20CC%20BY--NC--SA%204.0%20(Assets)-1976d2.svg" alt="License: GPL-3.0 (Code) | CC BY-NC-SA 4.0 (Assets)" /></a>
</p>

---

[1.0.14 配置、实测和复测清单](VALIDATION-1.0.14.md)

## 目录 / Table of Contents
- [核心功能模块 / Core Modules](#核心功能模块--core-modules)
- [深度兼容性矩阵 / Compatibility Matrix](#深度兼容性矩阵--compatibility-matrix)
- [一体化 7 页签配置与无损迁移 / Unified 7-Tab Config & Migration](#一体化-7-页签配置与无损迁移--unified-7-tab-config--migration)
- [指令一览 / Commands](#指令一览--commands)
- [安装说明 / Installation](#安装说明--installation)
- [源码构建与测试 / Building & Testing](#源码构建与测试--building--testing)
- [原作者致谢 / Credits](#原作者致谢--credits)
- [开源协议与防商业倒卖声明 / License & Non-Commercial Notice](#开源协议与防商业倒卖声明--license--non-commercial-notice)

---

## 核心功能模块 / Core Modules

### 1. 准星与击中/击杀指示 · Crosshair & R6S Kill Indicator
> 源自 / Based on **TaCZ: Labs (Unofficial)**

- **《彩虹六号：围攻》风格击杀红叉 / R6S-Style Kill X**：支持由外向内迅速辐合或由内向外扩散、可调辐合耗时与起始距离、四角锐尖菱形刀翼与 GPU 羽化柔化边缘、爆头炽核高光强化与平滑淡出。
- **动态准星 & 仅指示器模式 / Dynamic Crosshairs & Indicator-Only Mode**：单次 DrawCall 私有 `BufferBuilder` 批处理渲染；支持按武器类别与单枪 ID 定制准星，或开启「仅击中击杀指示（隐藏所有准星）」。
- **开镜 3D 真实准星追踪 & 第三人称落点投影 / ADS 3D True-Sight & 3P Impact Tracking**：
  - 第一人称开镜实时投影瞄具/机瞄光轴（自动兼容 TaCZ 后坐力、`TaCZ Additions` 自由瞄准/摆动与本模组后坐力曲线）；
  - 第三人称实时投影 3D 实际着弹点，并直接联动本模组侧身探头（`PeekHandler` 侧身眼位）修正探头射击落点。
- **联动增强 / Synergy**：兼容 `CrosshairBobbingMod`、`TaCZ Tweaks (2.x/3.x)` 与 `gd656killicon`（支持「隐藏 656 击杀图标时仅保留击杀音效」）。

### 2. 塔科夫风格 3D 武器改装工作台 · Tarkov-Style 3D Weapon Refit UI
> 源自 / Based on **TaCZ: Z-Tweaks**

- **3D 环绕浮动槽位与实时引导线 / Floating 3D Callouts**：接管 TaCZ 原生改装界面，实时投影枪械骨骼挂点并绘制引导线，配合左下角可折叠条形属性对比面板与右侧按需配件抽屉。
- **平滑景深模糊淡入淡出 / Smooth Fade-In/Out 9-Tap GPU Blur**：通过 `ScreenBlur.FadeController` 实现开/关改装界面约 `200ms` 淡入 / `180ms` 淡出的世界景深与面板 9-tap 可分离高斯模糊（半径与混合透明度平滑缩放，零低半径伪影、关闭后零额外渲染开销）。
- **3D 轨道相机与悬停虚拟预览 / Orbit Camera & Hover Virtual Assembly**：左键旋转/滚转、右键平移、滚轮缩放、`R` 键重置；悬停候选配件实时在 3D 枪身上预览装配效果并高亮属性变化。
- **主题与扩展生态 / Themes & Presets**：内置 5 套视觉主题（塔科夫军工、TaCZ 青、MD3、Aero、Win95），支持第三方资源包扩展主题、TaCZ 1.2.0 增高架/变体/原厂虚拟配件、预设分享码（保留 `ztweaks/` 预设目录）与 `TaCZ Addon 1.x/2.x`。

### 3. 战术侧身探头与掩体交互 · Tactical Peek & Cover
> 源自 / Based on **GD656Peek (Enhanced)**

- **探头发射起点**：启用 `keepFeetStationary` 时，服务端对弓、弩、三叉戟和使用标准投射物的远程武器按探头量横移发射点，保留原始发射高度、方向与散布。眼位与弹丸高度分别检查遮挡。自定义偏轴枪口、非实体射线不强制平移；TaCZ 子弹保留专用处理。
- **帧率无关 C2 平滑探头动力学 / Frame-Rate-Independent C2 Leaning**：无缝 Q/E 切换、暗区突围风格贴墙防穿模距离限制与安全位移恢复。
- **掩体机制与精准受击箱 / Cover Mechanics & 3-Part Hitboxes**：智能掩体自动探头、卧倒/游泳权限分离、掩体架枪后坐力稳定、TaCZ 三段式精准探头碰撞箱与服务端状态同步。
- **多模组联动 / Multi-Mod Integration**：深度支持 `Shoulder Surfing Reloaded`（自动切肩、外移补偿、一/三人称瞄点对齐）、`ParCool 4.x/3.x`、`PlayerAnimator`、`FirstBody`、`TaCZ Additions` 与 `TaCZ Advanced`。

### 4. 优化版 FPS 后坐力曲线 · Optimized FPS Recoil Curves
> 整合优化自 / Integrated & Optimized from **TaCZ FPS Recoil Curves (`fpscurve` 1.1.0)**

- **枪械重量**：按 TaCZ 主手枪的含配件总重计算，以 3.5 为基准，未定义基础重量时按基准处理。`peek_server.toml` 的 `peekWeightStrength` 控制探出和换向耗时，不影响松键回正；`recoil_curves.toml` 的 `[arm_fatigue]` 下 `weightStrength` 控制开镜连射消耗。两项独立设置，范围 0～2，0 关闭、1 默认。旧服未同步枪重规则时探头保持原速。
- **手臂耐力与开镜抖动**：`视角与模组联动 → HandyCam 联动`（`recoil_curves.toml` 的 `[arm_fatigue]`）。基准重量站姿开镜连续射击 3 秒达到上限，蹲姿只将累积速度降至 75%。停火 0.4 秒后开始恢复，从力竭到回满需 4 秒。仅影响镜头；可独立关闭。安装 HandyCam 时跟随其总开关、视角开关、总强度与缩放补偿。
- **高刷新率亚帧级纳秒求值器 / High-Refresh-Rate Sub-Frame Evaluator**：使用纳秒级时钟替代 TaCZ 原生整数毫秒采样，消除 `120Hz–360Hz+` 高刷屏下的 `1ms` 阶梯抖动；在帧卡顿（Lag Spike）时完整结算末端节点增量，杜绝回正残差与 `NaN/Inf` 异常。
- **多维度曲线塑形 / Multi-Dimensional Spline Shaping**：完整保留并强化按 **8 大枪械类别**（`RIFLE`、`SMG`、`MG`、`PISTOL`、`SHOTGUN`、`DMR` 含 `sr25`/`sr25pc`/`svd`、`SNIPER`、`RPG`）、**3 种射击模式**（`SEMI`、`BURST`、`AUTO`）与 **连射节奏** 调整俯仰/偏航样条曲线的能力。
- **5 套曲线预设与精细滑块 / 5 Presets & Fine Controls**：内置 `CLASSIC_FPS`（100% 忠实还原 `fpscurve 1.1.0` 手感）、`TACTICAL_CRISP`、`COMPETITIVE_TIGHT`、`MILSIM_HEAVY`、`CUSTOM`，提供平滑步进开镜/腰射倍率、起跳锐度、回正顺滑度与连射重置系数调节。
- **独立版自动退让 / Standalone Auto-Yield**：检测到玩家仍安装了独立 `fpscurve` 模组时，Mixin 插件与运行时自动退让并在配置界面提示，杜绝双重叠加。

- **枪口发热**：成功射击使可识别的枪口或消音器逐渐发红，停火后冷却。可在后坐力曲线页或 `muzzle_heat.toml` 调整。

### 5. 战术动作与交互（重写优化版）· Rewritten Tactical Animations
> 灵感源自 / Inspired by **Locknar's Tacz-Animation-Additions**，针对 TaCZ 1.2.0 与现代动作生态彻底重写

- **原地转向**：站姿和蹲姿根据身体转角交替迈步，默认 30° 触发，蹲姿抬脚更低。
- **陆地趴姿**：持枪爬行使用贴地交替腿部动作，跟随躯干髋部，静止时收稳。TaCZ 趴下可用且与 ParCool 3 或 TaczAdvanced 同键时，持枪优先使用 TaCZ；分开绑定可保留单独控制。游泳与跑酷特技不套用爬行动作。
- **八向战术腿部移动 / 8-Way Tactical Legs**：支持前/后/左右侧移/四斜向循环步态与持枪戒备站姿；帧率无关指数阻尼 + 连续 45° 扇区平滑混合（急停与 A/D 变向零跳帧、零每帧堆分配），对齐 `tacz_first_to_third` 的 `yBodyRot`，并兼容 `FirstBody`、下蹲与疾跑步幅缩放。
- **战术跑步急停与刚体前倾 / Tactical Running Brake**：疾跑急停触发无缝下肢刹车步态（与八向步态共用管线，无双层打架），并在 `RenderPlayerEvent` 中以整机刚体变换施加细腻第三人称惯性前倾（绝不直接扭曲 `model.body`），确保与 `tacz_first_to_third` 联动时枪械与手臂严丝合缝、绝不飞枪。
- **TaCZ 专属一/三人称开门手部动作 / TaCZ-Only 1P & 3P Door Reach**：
  - 仅在手持 TaCZ 枪械推开可手动开启的门、活板门与栅栏门时触发（非 TaCZ 物品保持原版手感）；
  - 第一人称平滑驱动 TaCZ 1.2.0 左手离护木前伸推门并自然回位；第三人称于 `tacz_first_to_third` 之后安全混合伸手侧手臂并通过可选网络通道向周围玩家广播；
  - 自动在开镜（保护 `AdsSightTracker`）、换弹/拉栓、近战、切枪、改装界面、跑酷动作及加密/铁门/气闸门（如 `SecurityCraft`、`bunker_down`）时自动抑制，并可由 OP 使用 `/kteo_door_anim` 全局开关。

---

## 深度兼容性矩阵 / Compatibility Matrix

| 模组 / Mod | 兼容等级 / Status | 具体优化与保护机制 / Integration & Guards |
| :--- | :---: | :--- |
| **ParCool `4.0.2.0+` & `3.x`** | 深度双版本兼容 | 无硬依赖反射桥接，自动识别 4.x 与 3.x API；滑铲/翻滚/闪避/攀爬/飞檐走壁/趴姿等动作自动让步探头、腿部与急停，保留疾跑/蓄力跳手感 |
| **`tacz_first_to_third`** | 专项防飞枪兼容 | 内置 4 个专项兼容 Mixin（`GunReplay`、`BodyTurn`、`ProneCorrection`、`PlayerAnimatorCompat`），在 ParCool 全身动作期间彻底杜绝第三人称枪械脱离（飞枪）、幽灵俯仰偏移与躯干瞬转；八向腿部同步 `yBodyRot`；急停采用刚体根变换 |
| **Shoulder Surfing Reloaded** | 深度联动 | 探头自动切肩、外移补偿、一/三人称瞄准线对齐；完整保留亚帧后坐力曲线联动 |
| **TaCZ Additions (`1.3.x`)** | 深度联动 | 兼容自由瞄准/枪身摆动（ADS 真实准星追踪）、贴墙收枪与激光点探头偏移；后坐力求值器自动兼容其 No-Recovery 模式 |
| **TaCZ Tweaks (`2.x` / `3.x`)** | 原生兼容 | 动态准星扩散与状态无缝衔接 |
| **CrosshairBobbingMod** | 原生兼容 | 支持动态准星晃动联动与开关控制 |
| **gd656killicon** | 深度联动 | 支持隐藏 656 击杀图标的同时保留其击杀音效 |
| **TaCZ Addon (`1.x` / `2.x`)** | 原生兼容 | 3D 改装界面支持随意配件、解锁制与外部背包/容器配件读取 |
| **PlayerAnimator / FirstBody / TaCZ Advanced** | 原生兼容 | 探头第三人称骨骼动画、第一人称腿部与视角平滑协同 |
| **独立版 `fpscurve` / `Tacz-Animation-Additions` (`locknar_doorkick`)** | 自动避让 | 若误装旧版独立模组，对应模块自动退让防止双重生效（仍建议直接卸载旧版） |
| **独立服务端 / Dedicated Server** | 严格端侧隔离 | 公共入口 `KaturiaTaczOptMod` 零客户端类导入，所有 HUD、改装界面、动画与后坐力配置严格隔离于 `Dist.CLIENT` |

---

## 一体化 7 页签配置与无损迁移 / Unified 7-Tab Config & Migration

安装 **Cloth Config** 后，可通过模组列表「配置」按钮或自定义快捷键打开统一设置界面（未安装 Cloth Config 时自动回退至内置改装配置屏）：

| 页签 / Tab | 中文名称 | English Name | 主要内容 / Scope |
| :---: | :--- | :--- | :--- |
| **1** | 准星与指示 | Crosshair & Indicators | R6S 击杀红叉、击中反馈、开镜 3D / 第三人称落点追踪、动态准星与武器分配 |
| **2** | 武器改装界面 | Weapon Refit UI | 塔科夫 3D 工作台接管、5 套主题、景深模糊淡入淡出、轨道相机、悬停虚拟预览 |
| **3** | 战术探头手感 | Tactical Peek Feel | 侧身角度与平滑曲线、按键细节、智能掩体自动探头、贴墙防穿模参数 |
| **4** | 后坐力曲线 | Recoil Curves | 5 套曲线预设、高刷亚帧求值开关、开镜/腰射缩放、8 武器类别 & 3 射击模式增益 |
| **5** | 战术动作与交互 | Tactical Animations | 八向战术腿部、跑步急停与前倾参数、TaCZ 一/三人称开门手部动作 |
| **6** | 视角与模组联动 | Camera & Mod Synergy | HandyCam 与开镜疲劳、Shoulder Surfing Reloaded、CrosshairBobbingMod、TaCZ Tweaks、gd656killicon |
| **7** | 多人与服务端规则 | Multiplayer & Server | 探头权限与卧倒/游泳限制、架枪稳枪、ParCool 行为、三段碰撞箱、开门同步开关 |

### 统一配置目录与旧版自动无损迁移 / Unified Config Folder & Auto-Migration

所有配置文件统一存放于 `config/katuria_tacz_opt/`。首次启动时，`LegacyConfigMigrator` 会自动以**只读复制**方式无损迁移旧版独立配置（绝不删除或修改原文件，且不覆盖已有新配置）：

| 旧版独立配置文件 / Legacy File | 自动迁移至 / Migrated Target |
| :--- | :--- |
| `config/taczlabs-client.toml` | `config/katuria_tacz_opt/hud_indicator.toml` |
| `config/z_tweaks-client.toml` | `config/katuria_tacz_opt/refit_ui.toml` |
| `config/gd656peek-client.toml` | `config/katuria_tacz_opt/peek_client.toml` |
| `config/gd656peek-server.toml` | `config/katuria_tacz_opt/peek_server.toml` |
| `config/fpscurve-client.toml` | `config/katuria_tacz_opt/recoil_curves.toml` |

其余新增独立配置：`leg_movement.toml`、`run_brake.toml`、`door_anim_client.toml`、`door_anim_server.toml`。

在「战术动作与交互 → 战术跑步急停动作」中，可分别开启原版疾跑急停和 ParCool 疾跑急停（`run_brake.toml` 的 `enableVanillaSprint`、`enableParCoolFastRun`，默认均开启）。要让空手或手持其他物品也能急停，关闭该组的「仅手持 TaCZ 枪械时触发急停」即可。急停不依赖八向腿部开关，也不改变开门动作的持枪限制。

---

## 指令一览 / Commands

| 指令 / Command | 端侧 / Side | 权限 / Permission | 说明 / Description |
| :--- | :---: | :---: | :--- |
| `/kteo reload`（别名 `/gdp clientreload`） | Client | 玩家 | 重载客户端配置与改装界面主题 |
| `/kteo serverreload`（别名 `/gdp serverreload`） | Server | OP (Lv.2) | 重载服务端探头与开门动画规则并同步至在线玩家 |
| `/kteo_door_anim [on\|off\|toggle\|status]` | Server | OP (Lv.2) | 全局启用、关闭、切换或查询服务端开门手部动画状态 |

---

## 安装说明 / Installation

1. **前置需求 / Requirements**：
   - Minecraft `1.20.1` + Forge `47+`
   - **Timeless and Classics Zero (TaCZ)** `1.1.4+`（推荐 `1.2.0+`）
2. **推荐可选前置 / Recommended Optional Mods**：
   - `Cloth Config` (`11.1.136+`) — 解锁完整的 7 页签可视化配置界面
   - `PlayerAnimator` (`1.0+`) — 第三人称侧身探头骨骼动画
   - `Shoulder Surfing Reloaded` (`4.0+`) — 越肩视角深度联动
3. **移除已整合的独立旧模组 / Remove Superseded Standalone JARs**：
   > [!IMPORTANT]
   > 安装 KTEO 前，请从 `mods/` 目录中移除以下已被完整统合的独立模组，以避免重复注册或配置混淆：
   > - `gd656peek-*.jar`
   > - `taczlabs-*.jar`
   > - `z_tweaks-*.jar`
   > - `fpscurve-*.jar`
   > - `Tacz-Animation-Additions-*.jar`
4. **端侧部署 / Client & Server**：建议客户端与服务端同时安装，以完整启用探头状态同步、侧身弹道偏移、三段精准受击箱及第三人称急停/开门动作广播。

---

## 源码构建与测试 / Building & Testing

环境要求：**JDK 17**。仓库内的 `build.gradle` 支持自动从公开 Maven（Forge / CurseMaven / Modrinth / Shedaniel / KosmX）拉取编译依赖，无需任何私有 JAR；若在离线环境构建，也可选择将 `tacz`、`player-animation-lib`、`ShoulderSurfing` 的对应 JAR 放入本地 `libs/` 目录（已在 `.gitignore` 中排除）。

```bash
# Linux / macOS
./gradlew clean test build

# Windows (PowerShell)
.\gradlew.bat clean test build
```

- 单元测试：内置 JUnit 5 测试套件，覆盖探头动力学与碰撞箱、准星与追踪、景深模糊淡入淡出、蹲行八向、原版与 ParCool 急停、开门抑制规则、后坐力样条与高刷亚帧求值、配置迁移与双语键一致性等。
- 构建产物：`build/libs/katuria_tacz_opt-1.20.1-<version>.jar`。

---

## 原作者致谢 / Credits

我们向所有上游模组的原作者与维护者致以诚挚敬意：

| 上游项目 / Upstream Project | 原作者 / Original Author | 原协议 / License | 参考仓库与说明 / Repository & Notes |
| :--- | :--- | :---: | :--- |
| **GD656Peek** | **Minecraft_GD656** | MIT | 增强分支：[TheycallmeXH/GD656Peek-Unofficial](https://github.com/TheycallmeXH/GD656Peek-Unofficial) |
| **TaCZ: Labs** | **Txt_Text** | GPL-3.0 | 原项目：[Txt-Text/TaCZ-Labs](https://github.com/Txt-Text/TaCZ-Labs)；增强分支：[TheycallmeXH/TaCZ-Labs-Unofficial](https://github.com/TheycallmeXH/TaCZ-Labs-Unofficial) |
| **TaCZ: Z-Tweaks** | **MR1ZK** | GPL-3.0 | 原项目：[MR1ZK/tacz-z-tweaks](https://github.com/MR1ZK/tacz-z-tweaks)；分支：[TheycallmeXH/tacz-z-tweaks](https://github.com/TheycallmeXH/tacz-z-tweaks) |
| **Tacz-Animation-Additions** | **Locknar** | — | 八向战术腿部、跑步急停与开门交互手部动画创意来源；针对 TaCZ 1.2.0 与 `tacz_first_to_third` 进行了零冲突彻底重写与优化 |
| **TaCZ FPS Recoil Curves (`fpscurve` 1.1.0)** | TaCZ FPS Recoil Curves 贡献者 | MIT | 客户端后坐力曲线核心机制来源；整合重构为高刷亚帧级求值器、5 套曲线预设与独立版自动退让架构 |

---

## 开源协议与防商业倒卖声明 / License & Non-Commercial Notice

本项目（`mod_id = katuria_tacz_opt`）采用**双作用域许可模型（Dual-Scope Licensing）**，将开源代码与原创美术/品牌素材严格分离授权：

### 中文声明

- **代码部分 — [GNU General Public License v3.0 (GPL-3.0)](LICENSE)**：
  因整合了上游 GNU GPL-3.0 模组（`TaCZ: Labs`、`TaCZ: Z-Tweaks`）及 MIT 许可模块，本项目全部源代码整体遵循 **GNU GPL-3.0** 协议开源。任何形式的再分发（包括整合包、二次打包或修改分发）均**必须**完整保留版权声明、全部原作者署名、GPL-3.0 协议文本及对应版本的完整源码获取方式；任何闭源倒卖、隐匿修改代码或剥离署名的行为均直接构成对 GNU GPL-3.0 的违约与侵权。
- **原创美术/图标与品牌素材 — [CC BY-NC-SA 4.0](LICENSE-ASSETS)**：
  本模组的原创图标（`src/main/resources/icon.png`）、Katuria / KTEO 名称品牌标识与宣传视觉素材均采用 **Creative Commons Attribution-NonCommercial-ShareAlike 4.0 International (CC BY-NC-SA 4.0)** 非商用协议授权。**未经作者书面许可，严禁将上述原创图标、品牌标识与宣传视觉素材用于任何商业用途、付费整合包捆绑售卖、收费下载站倒卖或商业二次分发。**
- **合规与作用域分离声明（遵守 GPL-3.0 §7）**：
  上述 CC BY-NC-SA 4.0 非商用条款**仅适用于** `LICENSE-ASSETS` 中明确列举的原创非代码美术/图标/品牌素材，**不构成**对 GNU GPL-3.0 覆盖代码所授予任何权利的额外限制（严格遵守 GNU GPL-3.0 第 7 条）。若任何第三方在 CC BY-NC-SA 4.0 非商用范围之外依据 GNU GPL-3.0 行使代码相关权利，请移除或替换上述受 CC BY-NC-SA 4.0 保护的非代码图标、美术与品牌素材。

### English Notice

- **Source Code — [GNU General Public License v3.0 (GPL-3.0)](LICENSE)**:
  Because this project integrates upstream GPL-3.0 mods (`TaCZ: Labs` and `TaCZ: Z-Tweaks`) alongside MIT-licensed components, the entire source code is licensed under **GNU GPL-3.0**. Any redistribution (including modpacks or modified builds) **must** preserve all copyright notices, upstream author attributions, the GPL-3.0 license text, and corresponding source code availability. Closed-source resale, withholding modified source, or stripping attributions directly violates GNU GPL-3.0.
- **Original Art, Icon & Branding Assets — [CC BY-NC-SA 4.0](LICENSE-ASSETS)**:
  The original mod icon (`src/main/resources/icon.png`), Katuria / KTEO branding, and original promotional visual media are licensed under **Creative Commons Attribution-NonCommercial-ShareAlike 4.0 International (CC BY-NC-SA 4.0)**. **Commercial use, paid modpack bundling, paywalled resale, or commercial redistribution of these original assets is strictly prohibited without prior written permission from the author.**
- **GPL-3.0 §7 Compliance & Scope Separation**:
  The CC BY-NC-SA 4.0 non-commercial terms apply **exclusively** to the original non-code art, icon, and branding assets defined in [`LICENSE-ASSETS`](LICENSE-ASSETS) and do **not** impose any additional restrictions on rights granted under GNU GPL-3.0 for the GPL-covered source code (in full compliance with GNU GPL-3.0 Section 7). Parties exercising GPL-3.0 rights on the source code outside the non-commercial scope of CC BY-NC-SA 4.0 must remove or replace the covered non-code branding and icon assets.
