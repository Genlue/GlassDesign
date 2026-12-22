# GlassDesign

**统一设计语言，各平台原生实现，保持体验一致的跨平台设计系统**，现已覆盖 **Windows**、**macOS** 与 **Android** 三端：

- **统一真源**：由 [`spec/design-tokens.json`](spec/design-tokens.json) + `crates/glass-core`（零依赖纯 Rust 核心）统一输出色板、动态强调色对比度、20 项液态玻璃光学参数、超椭圆连续圆角、日期/选区/虚拟化/表格/浮层栈/媒体引擎，并通过 `crates/glass-ffi`（UniFFI 0.28.3）向 Swift 与 Kotlin 提供一致逻辑。
- **Windows**：保留现有 **Tauri 2 + Rust + Leptos（CSR）+ WASM + 构建期预计算静态 SVG 滤镜** 控件库（`控件/`、`host/`、`web/`、`应用/`、`template/`），完全向后兼容既有 props、CSS 变量与 `data-*` 契约。
- **macOS**：原生 **SwiftUI**（`macos/`），遵循 macOS 27 Golden Gate 交互语法与克制 Liquid Glass（`NavigationSplitView`、`.inspector`、原生 `.glassEffect` + macOS 14–15 Material 优雅降级）。
- **Android**：原生 **Kotlin + Jetpack Compose**（`android/`），结合 **`Kyant0/AndroidLiquidGlass` (`io.github.kyant0:backdrop:1.0.6`)**、**`io.github.kyant0:capsule:2.1.2`** 与 **`GlassCrystalEffects` 晶莹光学引擎（Aria 悬浮胶囊底栏 + 悬浮胶囊顶栏 & 渐进模糊顶纱 + 7 带色散透镜 + 重力倾角描边）**，支持 API 31–32 RenderEffect 模糊及 API ≤ 30 / 高对比度实体回退，全面适配 `48dp` 触控热区、Edge-to-Edge 与平板分栏。

---

## AI 使用与界面生成必读（强制约束）

> **致所有基于本仓库生成或改造界面的 AI 代理**：写代码前**必须**先完整阅读 [`docs/09-AI审美与布局规范.md`](docs/09-AI审美与布局规范.md) 及目标平台的 Gallery 示例源码（Windows 见 `应用/ui/`、macOS 见 `macos/Sources/GlassDesignGallery/`、Android 见 `android/glass-gallery/`），**严禁**跳过规范凭经验拼凑 Material / Tailwind / 传统后台布局。

生成任何页面或组件时，必须严格遵守以下红线：

1. **上下无界（Edge-to-Edge）**：内容画布必须从视口最顶部垂直贯穿至最底部，顶栏、顶部模糊纱幕与底部悬浮导航必须作为上层浮层（Overlay）叠加在内容之上，仅靠首尾 `padding` 避让；**严禁**用实心顶栏/底栏或硬分割线把内容切在中间盒子里。
2. **胶囊化与悬浮化**：高频操作组、返回/菜单按钮与底部主导航必须使用悬浮胶囊（`.c-capsule` / `.c-dock` / `GlassFloatingCapsule` / `GlassLiquidBottomTabs`），**严禁**退化为贴边满宽实心条；遵循「**同级不叠**」，普通内容卡片用实心 `GlassCard`，不在玻璃上再叠玻璃。
3. **统一连续圆角、同心圆角与纯圆红线**：矩形圆角必须取自设计令牌（超椭圆连续圆角 `xs/sm/md/lg/xl`），内外嵌套严格满足 $R_{\text{inner}} = \max(0, R_{\text{outer}} - \text{padding})$；**所有单个 1:1 圆形（圆形按钮、正圆悬浮胶囊、收起态可折叠胶囊、圆形头像、角标点）严禁使用超椭圆，必须使用几何纯圆形**。
4. **克制基底与通透光学**：背景基底保持极简低饱和中性画布，**严禁**大面积花哨渐变或过浓强调色晕染；液态玻璃保持低涂层、低模糊与可见折射，顶部模糊条栏使用独立于胶囊的微灰/微亮中性底色。
5. **只用组件库与令牌 + 纯净触控**：**严禁**在业务代码中手写字面色值与阴影；Android 端保持无默认矩形按压波纹印记、按压微光克制柔和。
6. **交付前自检**：生成代码后必须逐条核对 [`docs/09-AI审美与布局规范.md`](docs/09-AI审美与布局规范.md) 末尾的 6 项强制自检清单。

---

## 仓库分层架构

| 目录 | 平台 / 角色 | 职责与说明 |
|---|---|---|
| [`spec/design-tokens.json`](spec/design-tokens.json) | 跨平台规范真源 | 41 语义色令牌、8 强调色预设、排版/间距/圆角/动效与 8 个玻璃表面定义 |
| [`crates/glass-core`](crates/glass-core) | 纯 Rust 核心（15 模块） | 光学位移场、WCAG 色板派生、Hinnant 日历、选区、虚拟窗口、浮层栈与图标 |
| [`crates/glass-ffi`](crates/glass-ffi) | UniFFI 0.28.3 桥接 | 导出 14 Enum / 35 Record / 2 Mutex Object / 81 函数供 Swift 与 Kotlin 调用 |
| [`控件/`](控件) | **Windows / Web**（`glass-design`） | Leptos WASM 控件库本体，依赖 `glass-core`，自带静态 SVG 滤镜与 CSS |
| [`host/`](host) & [`应用/`](应用) | **Windows** 桌面与画廊 | `glass-design-host` Tauri 壳层与 Leptos 九分区画廊（含实时光学调节） |
| [`web/`](web) & [`template/`](template) | JS 宿主与项目模板 | 独立浏览器挂载包 `glass-web` 与 `cargo-generate` 脚手架 |
| [`macos/`](macos) | **macOS**（SwiftPM 工程） | `GlassCoreFFI`、`GlassCore`、`GlassDesign`（SwiftUI）、`GlassDesignGallery`、`GlassDesignTests` |
| [`android/`](android) | **Android**（Gradle 工程） | `:glass-core-ffi`（UniFFI + 预览兜底）、`:glass-design`（Compose + Backdrop）、`:glass-gallery` |
| [`scripts/`](scripts) | 生成与构建流水线 | `build-tokens.mjs`（三端同步）、`build-{optics,glass,css}.mjs`、`build-{macos,android}-ffi.*` |

```text
spec/design-tokens.json + scripts/glass/glass-schema.js + 控件/src/base/icon.rs
   │
   ├── node scripts/build-tokens.mjs
   │      ├──▶ crates/glass-core/src/generated_tokens.rs
   │      ├──▶ macos/Sources/GlassDesign/Tokens/GeneratedTokens.swift
   │      └──▶ android/glass-design/src/main/kotlin/com/glassdesign/tokens/GeneratedTokens.kt
   │
   ▼
crates/glass-core（纯 Rust 核心）
   ├──▶ 控件/（glass-design）──▶ 应用/ui · 应用/src-tauri · web/
   └──▶ crates/glass-ffi（UniFFI 0.28.3）
           ├──▶ macos/Sources/{GlassCore,GlassDesign,GlassDesignGallery} + Tests
           └──▶ android/{glass-core-ffi,glass-design,glass-gallery}
```

---

## 快速构建指引

> 各端详尽工具链安装与验收清单见 [`docs/08-FFI与构建指南.md`](docs/08-FFI与构建指南.md)。

### 1. 跨平台令牌同步与 Rust 核心验证

```sh
node scripts/build-tokens.mjs
cargo test -p glass-core -p glass-ffi -p glass-design --lib
```

### 2. Windows（Tauri 2 + Leptos WASM）

```sh
# 样式与预计算玻璃贴图（修改 spec 或光学/CSS 后运行）
node scripts/build-optics.mjs
node scripts/build-glass.mjs
node scripts/build-css.mjs

# 画廊 WASM 与宿主
cargo build -p glass-design-gallery --target wasm32-unknown-unknown --release
wasm-bindgen --target web --no-typescript --remove-name-section --remove-producers-section \
  --out-dir 应用/ui/dist target/wasm32-unknown-unknown/release/glass_design_gallery.wasm
node scripts/preview.mjs                 # http://127.0.0.1:8777
cargo build -p glass-design-app
```

### 3. macOS（SwiftUI · 需 macOS + Xcode）

```sh
./scripts/build-macos-ffi.sh --test     # 构建 Universal libglass_ffi.a / XCFramework 并运行 swift test
cd macos && swift run GlassDesignGallery
```

### 4. Android（Jetpack Compose + Backdrop · 需 Android NDK + JDK/SDK）

```powershell
# 1. 编译 ARM64 / ARMv7 / x86_64 JNI .so 并同步 UniFFI Kotlin 绑定
./scripts/build-android-ffi.ps1         # Linux/macOS 请使用 ./scripts/build-android-ffi.sh

# 2. 运行 Compose 单测与构建画廊 APK（需已配置 Android SDK 36 / JDK 17 / Gradle 8.14+，或先执行 gradle wrapper）
cd android && gradle :glass-core-ffi:test :glass-design:test :glass-gallery:assembleDebug --no-daemon
```

---

## 液态玻璃怎么实现的

材质不是运行时算的，是**构建期算完画成贴图**：

```text
scripts/glass/{schema,shape,optics}.js
        │  build-glass.mjs
        ├──▶ 位移图 + 高光图（PNG → base64）
        ├──▶ 控件/assets/glass-defs.svg   〈filter id="gd-glass-*"〉
        └──▶ components/63-glass-svg.css  选择器 + backdrop-filter: url(#…)
install() ──▶ <style id="gd-styles"> + <div id="gd-glass-defs">
组件只写 class / data-glass ──▶ 浏览器自己套 filter
```

两条硬约束：

1. **贴图尺寸必须等于元素尺寸。** Chromium 的 `feImage` 不能可靠拉伸预计算贴图，所以玻璃按 11 个固定档位生成（胶囊 34/112/180、拇指 24×16、面板三档、菜单两档、Sheet、Toast）；不在档位里的走 `Auto`：纯 CSS 涂层，没有位移折射。
2. **玻璃折的是 `#wallpaper`。** `backdrop-filter` 只能采窗口内的像素。页面最底层默认铺一层内置合成渐变壁纸（`tokens.css` 的 `--wallpaper`），不再进行桌面实时截屏或挂载 `WDA_EXCLUDEFROMCAPTURE`，从而避免显卡驱动黑屏问题，并保证远程桌面、系统截图、录屏与任务栏预览正常工作。内容面留 94% 不透明，背景只透上来一层气氛。

---

## 硬规矩

1. **`控件/` 是唯一复制单元**：不许 import `应用/`、`scripts/`、`docs/`，不许依赖运行期文件路径（样式与贴图一律 `include_str!`）。
2. **外观只走令牌与类名**：Rust 里不出现字面色值、字号、圆角、阴影；动态几何（`top/left/height`）除外。
3. **材质只由固定尺寸档触发**：组件只写 `class` / `data-glass`，运行时不计算滤镜。
4. **任何 `position: fixed` 的浮层必须走 `Portal`**：留在组件 DOM 里会踩 `transform` / `backdrop-filter` 的包含块。
5. **虚拟化行高必须固定**，且 CSS 与 Rust 用同一个数。
6. **只追加，不改既有分区规则**：需要补充就追加到对应 `components/*.css` 末尾并写清原因，不动 `components.css` 的 import 顺序。
7. **`prelude` 是唯一公开出口**：新增组件不在 `lib.rs` 导出就等于没做。

---

## 作为依赖使用

```sh
cargo add glass-design --git https://github.com/Genlue/GlassDesign --tag v0.8.2
cargo add leptos --features csr
cargo add wasm-bindgen
```

```rust
use leptos::prelude::*;
use glass_design::prelude::*;

#[wasm_bindgen::prelude::wasm_bindgen(start)]
pub fn start() { bootstrap(App); }
```

三个依赖都要写在应用里：`#[component]` / `view!` 展开成 `::leptos::…` 绝对路径，re-export 替代不了声明。库 re-export 只用于统一 props 类型与版本。

**完整接入步骤、页面骨架、材质档位、宿主接线与排障，看 [`docs/05-接入手册.md`](docs/05-接入手册.md)**——那份文档是自包含的，可以直接发给新会话。其他写法（path / 纯 HTML）、`embedded` 开关、主题令牌与图标扩展，见 [`控件/README.md`](控件/README.md)。

---

## 文档

| 文档 | 回答什么 |
|---|---|
| [`docs/00-愿景与架构原则.md`](docs/00-愿景与架构原则.md) | **框架愿景与演进总纲**：核心理念、六层 Framework 架构、SDK 与 Runtime Resources 分离与自动更新规范 |
| [`docs/01-架构.md`](docs/01-架构.md) | 跨平台共享核心 + Windows 七条渲染链 |
| [`docs/02-组件契约.md`](docs/02-组件契约.md) | 对外承诺什么：props、受控、插槽、浮层、主题、材质档、组件与各自边界 |
| [`docs/03-构建与验证.md`](docs/03-构建与验证.md) | Windows 侧怎么构建、产物是什么、怎么验证没弄坏 |
| [`docs/04-作为库分发.md`](docs/04-作为库分发.md) | 维护者向：将来真要对外发布时的流程与 semver（当前未发布，不必看） |
| [`docs/05-接入手册.md`](docs/05-接入手册.md) | Windows 接入从零指南：页面骨架、材质档位、宿主接线与排障 |
| [`docs/06-跨平台设计规范.md`](docs/06-跨平台设计规范.md) | 统一设计令牌、20 项玻璃光学模型、无障碍对比度与跨端交互原则 |
| [`docs/07-平台适配矩阵.md`](docs/07-平台适配矩阵.md) | Windows / macOS 27 Golden Gate / Android Jetpack Compose 组件与交互对照表 |
| [`docs/08-FFI与构建指南.md`](docs/08-FFI与构建指南.md) | `glass-core`、`glass-ffi` (UniFFI)、`build-tokens.mjs` 与三端构建验收流程 |
| [`docs/09-AI审美与布局规范.md`](docs/09-AI审美与布局规范.md) | **AI 强制约束**：上下无界、胶囊化悬浮化、统一同心圆角、克制基底与纯净触控规范 |
| [`控件/README.md`](控件/README.md) | Windows 控件库的四种引用方式与 API 概览 |
| [GlassDesign Skill](https://github.com/Lesiure-cloud/GlassDesign-Skill)（第三方 Codex 工具） | 按项目使用的 GlassDesign 版本查找控件声明与示例，检查设置页的数值联动和配置保存 |

---

## 当前概览

| 项 | 值 |
|---|---|
| 版本 | `glass-core` 0.15.0 / `glass-ffi` 0.15.0 / `glass-design` 0.15.0 / `glass-design-host` 0.9.0 |
| 覆盖平台 | Windows（Tauri 2 + Leptos WASM） · macOS（SwiftUI Golden Gate） · Android（Compose + Kyant0 Backdrop） |
| Windows 控件 | 通过 `prelude` 统一导出公开组件（共 120 处 `#[component]` 定义，含内部子组件） |
| 玻璃体系 | 8 个统一光学表面；Windows 端 12 档预烘 SVG 贴图 + `Auto` 兜底 |
| 矢量图标 | 97 个基础图标 + 11 个媒体图标（24×24 视框，由 `glass-core` 单源分发至三端） |
| UniFFI 导出 | 14 Enum / 35 Record / 2 Mutex Object / 81 导出函数 (`uniffi 0.28.3`) |
