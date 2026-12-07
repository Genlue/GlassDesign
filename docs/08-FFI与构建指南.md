# 08 · FFI 与构建指南

> 本文档覆盖 GlassDesign 跨端共享核心（`crates/glass-core`）、UniFFI 桥接层（`crates/glass-ffi`）、设计令牌与光学贴图生成器（`scripts/build-tokens.mjs` 及配套脚本），以及 **Windows**、**macOS**、**Android** 三端构建与验证流程。

---

## 1. 跨端共享架构总览

Workspace 根目录 [`Cargo.toml`](../Cargo.toml) 管理 7 个成员 crate（`template/` 为 `cargo-generate` 模板，已加入 `exclude`）：

```text
spec/design-tokens.json + scripts/glass/glass-schema.js + 控件/src/base/icon.rs + media_icons.rs
   │
   ├── node scripts/build-tokens.mjs
   │      ├──▶ crates/glass-core/src/generated_tokens.rs
   │      ├──▶ macos/Sources/GlassDesign/Tokens/GeneratedTokens.swift
   │      └──▶ android/glass-design/src/main/kotlin/com/glassdesign/tokens/GeneratedTokens.kt
   │
   ▼
crates/glass-core (v0.13.0 · 零外部依赖纯 Rust · 15 个核心模块)
   ├──▶ 控件/ (glass-design · WASM / Leptos 0.8) ──▶ 应用/ui · 应用/src-tauri · web/ (glass-web)
   └──▶ crates/glass-ffi (v0.13.0 · UniFFI 0.28.3 · lib + cdylib + staticlib)
           ├──▶ macos/Sources/GlassCore/Generated/GlassCore.swift + GlassCoreFFI/*
           └──▶ android/glass-core-ffi/src/main/kotlin/com/glassdesign/ffi/glass_ffi.kt
```

---

## 2. 共享 Rust 核心（`crates/glass-core`）

[`crates/glass-core/Cargo.toml`](../crates/glass-core/Cargo.toml) 声明 `edition = "2021"`、`rust-version = "1.88"`，且 **`[dependencies]` 为空**（零第三方依赖），可安全编译到桌面、WASM、macOS（Apple Silicon / Intel）与 Android（ARM64 / ARMv7 / x86_64）。

### 2.1 15 个模块清单（`crates/glass-core/src/lib.rs`）

| 模块 | 核心类型 / 函数 | 消费端与用途 |
|---|---|---|
| `generated_tokens` | `DESIGN_SYSTEM_VERSION`, `DEFAULT_ACCENT_HEX`, `LIGHT_COLORS`, `DARK_COLORS`, `SPACING`, `RADII_SMOOTH`, `RADII_ROUND`, `TYPOGRAPHY`, `METRICS`, `MOTION`, `GlassOptics::DEFAULTS` + 8 面常量, `TIER_SPECS`, `ICON_COUNT (97)`, `BUILTIN_ICONS`, `MEDIA_ICONS (11)` | 由 `scripts/build-tokens.mjs` 自动生成，严禁手改 |
| `tokens` | `ColorTokens` (41 语义字段), `SpacingTokens`, `RadiusScale`, `CornerTrack`, `SurfaceKind`, `GlassTierSpec` (`blur_for_intensity`, `alpha_for_intensity`), `GlassOptics` (`normalized`, `displacement_scale`, `amount_k`), `GlassEffects`, `GlassShapeSpec`, `superellipse_rect_field`, `glass_displacement_field` | 液态玻璃光学契约与 RGBA8 位移场物理算法 |
| `theme` | `ThemeMode` (`Light` / `Dark` / `System`, `next()`), `Rgb`, `Rgba` (`to_argb_u32`, `to_hex`), `ACCENT_PRESETS` (8 组), `relative_luminance`, `contrast_text_on_accent`, `derive_accent_palette`, `ColorState` (`rgb_to_hsv`, `hsv_to_rgb`, `keep_hue`) | 动态主题色派生、WCAG `--text-on-accent`、取色器色相保持 |
| `i18n` | `Locale` (`ZhCn` / `En`), `Strings` (79 个词条字段：`ZH_CN` / `EN`), `fill(tpl, pairs)` | 双语文案表与 `{key}` 占位符插值 |
| `icons` | `ICON_COUNT`, `icon_path(key)`, `all_builtin_keys()`, `all_media_keys()` | 按键名检索 `97 + 11` 个 24×24 SVG 内部图元路径 |
| `types` | `Size`, `ButtonVariant`, `IconButtonVariant`, `BadgeVariant`, `Tone`, `ColumnTone`, `DockOrientation`, `DrawerSide`, `SheetSize`, `PopoverPlacement`, `TooltipPlacement`, `ExpandTrigger`, `ExpandOrigin`, `ExpandSurface`, `CollectionLayout`, `StepperOrientation`, `SplitOrientation`, `AvatarSize`, `AvatarStatus`, `CoverArtSize`, `SpectrumSize`, `PlayMode` | 三端统一的组件语义枚举 |
| `anchor` | `Rect`, `Viewport`, `Side`, `Placement`, `AnchorSpec` (`dropdown`, `bubble`), `place_rect`, `place_popover`, `place_tooltip`, `InPlaceLayout`, `compute_in_place_layout` | 浮层锚定、上下/侧向翻转、视口夹取、`ExpandCard` 五向原位缩放几何 |
| `overlay` | `Z_BASE (1000)`, `Z_STEP (100)`, `Z_TOAST (4000)`, `EXIT_MS (140.0)`, `OverlayKind`, `OverlayId`, `OverlayStack` (`push`, `mark_closing`, `remove`, `top_dismiss_target`, `z_index`, `is_descendant`, `has_active_descendant`), `chain`, `vacate_target_ids` | 跨平台统一浮层栈、祖先链保护、非模态仲裁与退场跳过 |
| `selection` | `SelectionMode` (`None` / `Single` / `Multiple`), `SelectionState` (`click`, `toggle`, `range_to`, `select_all`, `ordered`) | 列表 / 表格 / 集合共用单选、Ctrl 切换与 Shift 区间连选 |
| `virtual_window` | `OVERSCAN (6)`, `Window`, `window`, `clamp`, `Heights` (前缀和 + `partition_point` 二分), `VarWindow` | 固定行高与变高行双套虚拟滚动窗口裁剪 |
| `datetime` | `is_leap`, `days_in_month`, `days_from_civil`, `civil_from_days`, `add_days`, `add_months`, `weekday_monday`, `date_key`, `parse_date`, `calendar_grid_42`, `order_pair`, `parse_time`, `format_time`, `snap_seconds`, `crosses_midnight` | 零依赖 Howard Hinnant 公历与 42 格周一始日历算法、跨零点时间计算 |
| `collections` | `ColAlign`, `SortDir`, `SortSpec`, `DataTableRowData`, `cmp_cell`, `cycle_sort`, `sorted_row_indices`, `reorder_columns`, `TreeNodeData`, `TreeState`, `FlatTreeRow`, `flatten_tree`, `window_pages` | 表格数值/字典序排序（空值沉底）、列重排、树扁平化、分页省略号窗口 |
| `inputs` | `quantize`, `normalize_range_pair`, `slider_edge_refraction_factor`, `split_tokens`, `merge_unique_tokens`, `initials`, `format_size`, `matches_accept` | 步进量化、区间归一化、CJK/英文分词与首字母、MIME/扩展名校验 |
| `media` | `SPRING_STIFFNESS (105.0)`, `SPRING_DAMPING (20.8)`, `MIN_BAR_LEVEL (0.06)`, `LyricLineState`, `lyric_line_state`, `lyric_distance_bucket`, `format_lyric_timestamp`, `format_duration_ms`, `normalize_bar_level`, `spring_step` | 歌词状态与景深分桶、临界阻尼弹簧两子步半隐式欧拉求解器、频谱归一化 |
| `navigation` | `compute_wave_weights`, `sticky_is_stuck_at`, `DocumentTabData`, `normalize_tabs`, `next_active_after_close`, `removal_order`, `ToolbarFieldData`, `merge_toolbar_fields`, `WheelAction`, `decide_wheel_routing`, `can_scroll_vertical` | 波浪条高斯权重、吸顶哨兵判定、文档页签归一化、工具栏收纳排序与滚轮路由 |

---

## 3. UniFFI 桥接层（`crates/glass-ffi`）

### 3.1 包配置与导出规模

- **Crate 配置（[`crates/glass-ffi/Cargo.toml`](../crates/glass-ffi/Cargo.toml)）**：
  - `name = "glass_ffi"`，编译产出同时包含 `lib`、`cdylib`（Android 动态库 `libglass_ffi.so`）与 `staticlib`（Apple 静态库 `libglass_ffi.a`）。
  - 依赖 `uniffi = { version = "0.28.3", default-features = false }`，通过可选 feature `cli = ["uniffi/cli"]` 编译 [`crates/glass-ffi/src/bin/uniffi-bindgen.rs`](../crates/glass-ffi/src/bin/uniffi-bindgen.rs)（`uniffi::uniffi_bindgen_main()`），保证绑定生成器版本与宏展开版本严格锁定在 `0.28.3`。
- **UniFFI 配置（[`crates/glass-ffi/uniffi.toml`](../crates/glass-ffi/uniffi.toml)）**：
  - `[bindings.kotlin]`：`package_name = "com.glassdesign.ffi"`，`cdylib_name = "glass_ffi"`
  - `[bindings.swift]`：`module_name = "GlassCore"`，`ffi_module_name = "GlassCoreFFI"`，`ffi_module_filename = "GlassCoreFFI"`，`generate_module_map = true`
- **接口导出全量清单（[`crates/glass-ffi/src/lib.rs`](../crates/glass-ffi/src/lib.rs)）**：共导出 **14 个 `uniffi::Enum`**、**35 个 `uniffi::Record`**、**2 个带 `Mutex` 并发保护的 `uniffi::Object`**，以及 **81 个自由导出函数**。

### 3.2 核心绑定接口分类索引

| 能力域 | 导出类型（Enum / Record / Object） | 导出函数 / 方法 |
|---|---|---|
| **令牌与主题** | `FfiThemeMode`, `FfiRgb`, `FfiRgba` (`argb_u32`), `FfiColorTokens` (41 字段), `FfiAccentPalette`, `FfiSwatchPreset`, `FfiSpacingTokens`, `FfiRadiusScale`, `FfiTypographyTokens`, `FfiMetricsTokens`, `FfiMotionTokens` | `design_system_version`, `color_tokens_for_appearance`, `accent_presets`, `derive_accent_palette_for_hex`, `spacing_tokens`, `radius_scale`, `typography_tokens`, `metrics_tokens`, `motion_tokens`, `next_theme_mode`, `parse_hex_rgba`, `normalize_hex_color` |
| **液态玻璃光学** | `FfiGlassEffects`, `FfiSurfaceKind`, `FfiGlassOptics` (20 字段), `FfiGlassTierSpec` | `glass_effects_from_str`, `glass_effects_as_str`, `surface_optics`, `normalize_glass_optics`, `displacement_scale`, `surface_tier`, `tier_blur`, `tier_alpha`, `compute_displacement_map` |
| **取色器数学** | `FfiColorResult` | `color_from_hex`, `color_from_hsv`, `color_from_rgba` |
| **i18n 与图标** | `FfiLocale`, `FfiStrings` (79 字段) | `localized_strings`, `fill_template`, `builtin_icon_count`, `icon_svg_path`, `builtin_icon_keys`, `media_icon_keys` |
| **选择与虚拟滚动** | `FfiSelectionMode`, `FfiSelectionResult`, `FfiWindow`, `FfiVarWindow`, **`FfiVarHeights` (`Mutex<Heights>`)** | `default_overscan`, `selection_click`, `selection_select_all`, `compute_fixed_window`, `clamp_fixed_window`；`FfiVarHeights::{uniform, from_heights, len, total, offset, set_height, truncate, index_at, window}` |
| **浮层栈与几何** | `FfiOverlayKind`, `FfiOverlayPushResult`, `FfiSide`, `FfiPopoverPlacement`, `FfiTooltipPlacement`, `FfiExpandOrigin`, `FfiRect`, `FfiViewport`, `FfiAnchorSpec`, `FfiPlacement`, `FfiInPlaceLayout`, **`FfiOverlayStack` (`Mutex<OverlayStack>`)** | `default_dropdown_spec`, `place_anchored_rect`, `place_popover_rect`, `place_tooltip_rect`, `compute_expand_layout`；`FfiOverlayStack::{new, push, mark_closing, remove, is_open, is_top, top_dismiss_target, z_index, modal_depth, has_modal, is_descendant, has_active_descendant}` |
| **日期与时间** | `FfiDate`, `FfiDatePair`, `FfiCalendarCell` | `is_leap_year`, `month_days_count`, `add_calendar_days`, `add_calendar_months`, `calendar_weekday_monday`, `parse_date_ymd`, `format_date_ymd`, `build_calendar_grid_42`, `order_date_pair`, `parse_time_seconds`, `format_time_seconds`, `snap_time_seconds`, `time_crosses_midnight` |
| **表格 / 树 / 分页** | `FfiSortDir`, `FfiSortSpec`, `FfiDataRow`, `FfiTreeInputNode`, `FfiFlatTreeRow`, `FfiTreeRowKind` | `compare_table_cells`, `cycle_table_sort`, `sorted_table_row_indices`, `reorder_table_columns`, `flatten_tree_nodes`, `pagination_window_pages` |
| **输入、媒体与导航** | `FfiRangePair`, `FfiPlayMode`, `FfiLyricLineState`, `FfiSpringStepResult`, `FfiDocumentTab`, `FfiToolbarField`, `FfiWaveBarMetrics` | `quantize_value`, `normalize_range_values`, `slider_refraction_factor`, `split_input_tokens`, `merge_input_tokens`, `compute_initials`, `format_byte_size`, `file_matches_accept`, `next_play_mode`, `play_mode_icon_key`, `format_media_duration_ms`, `format_media_lyric_timestamp`, `compute_lyric_line_state`, `compute_lyric_distance_bucket`, `normalize_spectrum_bar`, `step_lyric_spring`, `normalize_document_tabs`, `next_tab_after_close`, `toolbar_overflow_removal_order`, `merge_toolbar_customization`, `compute_section_wave_weights`, `sticky_bar_is_stuck` |

### 3.3 生命周期与线程安全要点

- **Rust 端并发安全**：`FfiVarHeights` 与 `FfiOverlayStack` 均使用 `std::sync::Mutex` 包装内部状态，可在 Swift 并发任务或 Kotlin 协程/主线程之间安全传递引用。
- **Android / Kotlin 内存释放**：`glass_ffi.kt` 中的 `FfiOverlayStack` 与 `FfiVarHeights` 均实现 `Disposable` 与 `AutoCloseable`，通过 JNA 持有底层 Rust `Arc` 指针。若在 Compose `remember` 中长期持有，应在 `DisposableEffect` 的 `onDispose` 中调用 `.close()`（或短生命周期使用 `.use { ... }`），防止原生句柄泄漏。
- **Swift / C 桥接锚点**：`macos/Sources/GlassCoreFFI/shim.c` 提供空翻译单元符号 `_glass_core_ffi_spm_anchor`，配合 `module.modulemap`（`header "GlassCoreFFI.h"`）确保 SwiftPM 识别静态库 C 目标。

---

## 4. 生成器流水线（`scripts/`）

### 4.1 跨平台令牌同步（`scripts/build-tokens.mjs`）

需 Node.js **22+**（脚本依赖 ESM、`node:fs`、`WebSocket`、`DecompressionStream`）。在仓库根目录执行：

```sh
node scripts/build-tokens.mjs
```

该脚本自动读取：
1. [`spec/design-tokens.json`](../spec/design-tokens.json)
2. [`scripts/glass/glass-schema.js`](../scripts/glass/glass-schema.js)
3. [`控件/src/base/icon.rs`](../控件/src/base/icon.rs)（解析 `97` 个内置图标键与 path）
4. [`控件/src/widgets/media_icons.rs`](../控件/src/widgets/media_icons.rs)（解析 `11` 个 `media-*` 图标键与 path）

并一次性写出三端同步产物（修改任一源文件后**必须重跑**）：
- [`crates/glass-core/src/generated_tokens.rs`](../crates/glass-core/src/generated_tokens.rs)
- [`macos/Sources/GlassDesign/Tokens/GeneratedTokens.swift`](../macos/Sources/GlassDesign/Tokens/GeneratedTokens.swift)
- [`android/glass-design/src/main/kotlin/com/glassdesign/tokens/GeneratedTokens.kt`](../android/glass-design/src/main/kotlin/com/glassdesign/tokens/GeneratedTokens.kt)

> 注：`GeneratedTokens.swift` 与 `GeneratedTokens.kt` 默认输出 `smooth` 轨圆角常量（`cornerK = 1.15` / `1.15f`）与完整间距/字号/度量/动效/图标键枚举；若需 `round` 轨圆角，通过 FFI `radiusScale(smooth: false)` 获取。

### 4.2 Web 样式、静态玻璃滤镜与图标生成脚本

| 脚本 | 输入 | 输出 | 说明 |
|---|---|---|---|
| `node scripts/gen-icons.mjs` | 外部图标源（默认 `icons.js`） | `控件/src/base/icon.rs` | 仅在更新 97 个基础图标表时运行；运行后需补跑 `build-tokens.mjs` |
| `node scripts/build-optics.mjs` | `scripts/glass/glass-schema.js` | `控件/css/src/optics.css` | 为 8 个玻璃面写入默认 CSS 光学变量 |
| `node scripts/build-glass.mjs` | `scripts/glass/{schema,shape,optics}.js` | `控件/assets/glass-defs.svg`<br>`控件/css/src/components/63-glass-svg.css` | 预烘 **12** 个固定尺寸形状的 256px 位移贴图与 512px 高光贴图（`capsule-34/112/180`, `thumb`, `rthumb`, `panel-320x220/480x320/640x420`, `menu-240x200/240x280`, `sheet-520x360`, `toast-320x34`） |
| `node scripts/build-css.mjs` | `控件/css/src/{tokens,base,layout,components,optics,effects}.css` | `控件/css/glass.css` | 按严格级联契约展开 `@import`：`tokens → base → layout → components → optics → effects` |
| `node scripts/sync-host-assets.mjs` | `host/assets/wallpaper.js` | `应用/ui/dist/wallpaper.js`<br>`template/ui/wallpaper.js` | 同步 Tauri 无边框壳层接线脚本 |

> **关键提示**：`控件/src/base/install.rs` 通过 `include_str!("../../css/glass.css")` 与 `include_str!("../../assets/glass-defs.svg")` 将样式与贴图内联进 crate。修改 CSS 或 SVG 后重新编译 WASM 前，务必执行一次 `touch 控件/src/lib.rs`（或修改触发重编），避免 Cargo 缓存跳过 `include_str!` 变更。

---

## 5. 多平台构建与验证指南

### 5.1 共享核心与 FFI 单元验证（跨平台必过底线）

在任意平台执行原生打包前，先验证纯 Rust 核心与 FFI crate 编译与单测：

```sh
cargo test -p glass-core -p glass-ffi --locked
```

在当前工作区实测通过基线：
- `glass-core`: **23 passed**（涵盖 `anchor`、`collections`、`datetime`、`i18n`、`icons`、`inputs`、`media`、`navigation`、`overlay`、`selection`、`theme`、`tokens` 位移场与 `virtual_window`）。
- `glass-ffi`: **0 unit tests**，library（`rlib` / `cdylib` / `staticlib`）无错编译通过。

当改动涉及 `crates/glass-ffi/src/lib.rs` 或 `crates/glass-ffi/uniffi.toml` 时，使用工作区内置绑定生成器重新生成 Swift / Kotlin 接口：

```sh
# 1. 先编出当前宿主的 glass_ffi 动态库（Windows 为 glass_ffi.dll，macOS 为 libglass_ffi.dylib，Linux 为 libglass_ffi.so）
cargo build -p glass-ffi --release --locked

# 2. 生成 Swift 绑定（GlassCore.swift + GlassCoreFFI.h + module.modulemap）
cargo run -p glass-ffi --features cli --bin uniffi-bindgen --locked -- generate \
  --library target/release/<glass_ffi_lib> \
  --language swift \
  --out-dir target/uniffi/swift \
  --config crates/glass-ffi/uniffi.toml

# 3. 生成 Kotlin 绑定（com/glassdesign/ffi/glass_ffi.kt）
cargo run -p glass-ffi --features cli --bin uniffi-bindgen --locked -- generate \
  --library target/release/<glass_ffi_lib> \
  --language kotlin \
  --out-dir android/glass-core-ffi/src/main/kotlin \
  --config crates/glass-ffi/uniffi.toml
```

> 注：生成 Swift 绑定后，将 `GlassCore.swift` 同步至 `macos/Sources/GlassCore/Generated/GlassCore.swift`，并将 `GlassCoreFFI.h` 与 `module.modulemap` 同步至 `macos/Sources/GlassCoreFFI/include/`（保留 `shim.c` 锚点文件）。

---

### 5.2 Windows（Tauri 2 + Leptos WASM + `glass-web`）

#### 环境要求
- Rust 工具链（MSRV `1.88`，已安装 `wasm32-unknown-unknown` target）
- `wasm-bindgen-cli` 精确版本 **`0.2.130`**（与 `Cargo.lock` 中的 `wasm-bindgen = 0.2.130` 严格一致）
- Node.js **22+**、Microsoft Edge / WebView2

#### 构建与验证命令

```sh
# 1. 控件库单测（当前实测 51 passed）与无默认 feature 检查
cargo test -p glass-design --lib --locked
cargo check -p glass-design --target wasm32-unknown-unknown --locked
cargo check -p glass-design --no-default-features --locked

# 2. 发布包白名单与体积门禁（< 120 文件，避免混入 控件/css/src/）
cargo package -p glass-design --list --allow-dirty

# 3. 构建画廊 WASM 并剥离 24MB 调试符号名段
cargo build -p glass-design-gallery --target wasm32-unknown-unknown --release --locked
wasm-bindgen --target web --no-typescript --remove-name-section --remove-producers-section \
  --out-dir 应用/ui/dist target/wasm32-unknown-unknown/release/glass_design_gallery.wasm
wasm-bindgen --target no-modules --no-typescript --remove-name-section --remove-producers-section \
  --out-name gd --out-dir 应用/ui/dist/nm target/wasm32-unknown-unknown/release/glass_design_gallery.wasm

# 4. 本地预览服务器 / 单文件交互打包 / Tauri 桌面宿主
node scripts/preview.mjs              # http://127.0.0.1:8777
node scripts/build-standalone.mjs     # 生成 index.html（gzip + base64 内联 wasm）
node scripts/build-static.mjs         # 需 preview 运行，生成只读快照 index-static.html
cargo build -p glass-design-app --locked
```

#### JS 宿主挂载包（`web/` → `glass-web`）

```powershell
cargo check -p glass-web --target wasm32-unknown-unknown --locked --offline
.\scripts\build-web.ps1 -OutDir target\glass-web-smoke
node web/smoke.mjs target/glass-web-smoke
$env:GD_REDUCED_MOTION='1'; node web/smoke.mjs target/glass-web-smoke
```

> CI 门禁参考 [`.github/workflows/ci.yml`](../.github/workflows/ci.yml)：Ubuntu runner 上执行 `glass-design` 单测、WASM 编译检查、`--no-default-features` 检查及 `cargo package -p glass-design --list` 文件数断言（`40 <= n < 120`）。

---

### 5.3 macOS（SwiftUI + `GlassCore` + `GlassCoreFFI`）

仓库 `macos/` 目录包含完整可构建的 Swift Package（[`macos/Package.swift`](../macos/Package.swift)），定义 5 个 target：`GlassCoreFFI`、`GlassCore`、`GlassDesign`、`GlassDesignGallery`（macOS Showcase App）与 `GlassDesignTests`；并提供一键构建脚本 [`scripts/build-macos-ffi.sh`](../scripts/build-macos-ffi.sh)（需在 macOS / Xcode 环境下执行）。

#### 1. 使用脚本一键构建（推荐）

```sh
./scripts/build-macos-ffi.sh          # 编译 Universal staticlib + XCFramework 并同步绑定
./scripts/build-macos-ffi.sh --test   # 额外执行 swift test
```

手动分解步骤：

```sh
rustup target add aarch64-apple-darwin x86_64-apple-darwin

cargo build -p glass-ffi --target aarch64-apple-darwin --release --locked
cargo build -p glass-ffi --target x86_64-apple-darwin --release --locked

mkdir -p target/macos-universal
lipo -create \
  target/aarch64-apple-darwin/release/libglass_ffi.a \
  target/x86_64-apple-darwin/release/libglass_ffi.a \
  -output target/macos-universal/libglass_ffi.a
```

#### 2. 打包 `GlassCoreFFI.xcframework` 并运行 SwiftPM 画廊 / 单测

```sh
xcodebuild -create-xcframework \
  -library target/macos-universal/libglass_ffi.a \
  -headers macos/Sources/GlassCoreFFI/include \
  -output target/GlassCoreFFI.xcframework

cd macos && swift test && swift run GlassDesignGallery
```

SwiftPM 清单组织（[`macos/Package.swift`](../macos/Package.swift)）：
- `GlassCoreFFI`：C 模块目标，包含 `GlassCoreFFI.h`、`module.modulemap` 与 `shim.c`；
- `GlassCore`：Swift 目标，编译 [`GlassCore.swift`](../macos/Sources/GlassCore/Generated/GlassCore.swift) 与 [`GlassCoreBridge.swift`](../macos/Sources/GlassCore/GlassCoreBridge.swift)，链接 `macos/Vendor/libglass_ffi.a`；
- `GlassDesign`：SwiftUI 控件库（`Tokens` / `Glass` / `Icons` / `Layout` / `Components`）；
- `GlassDesignGallery`：macOS 27 Golden Gate 交互画廊（9 分区 + `Settings` 场景 + `Optics Tuner`）；
- `GlassDesignTests`：令牌、光学、图标解析与核心引擎测试（[`GlassDesignTests.swift`](../macos/Tests/GlassDesignTests/GlassDesignTests.swift)）。

#### 3. macOS 端验收清单
- 验证 `GlassCoreBridge.version == GlassGeneratedTokens.version`（`"0.13.0"`）。
- 验证浅色 / 深色切换及系统 `Reduce Transparency` / `Increase Contrast` / `Reduce Motion` 下 `FfiGlassEffects` 与 `FfiColorTokens` 回退行为。
- 验证 `controlActiveState == .inactive` 时窗口侧栏与导航图标按规范退回中性灰。

---

### 5.4 Android（Jetpack Compose + `Backdrop` + `glass_ffi`）

仓库 `android/` 目录包含多模块 Gradle 工程（`:glass-core-ffi`、`:glass-design`、`:glass-gallery`），配置 Android `compileSdk = 36`、AGP `8.11.0`、`composeBom = "2025.09.00"`，依赖 `io.github.kyant0:backdrop:1.0.6` 与 `io.github.kyant0:capsule:2.1.2` 并融合 Aria 晶莹 AGSL 光学管线（`GlassCrystalEffects.kt`）实现悬浮胶囊顶栏、7 带色散晶莹底栏与 G2 连续圆角；提供一键构建脚本 [`scripts/build-android-ffi.ps1`](../scripts/build-android-ffi.ps1) / [`scripts/build-android-ffi.sh`](../scripts/build-android-ffi.sh)。

#### 1. 交叉编译 Android 各 ABI 动态库（`libglass_ffi.so`）

前置需安装 Android NDK 与 `cargo-ndk`（或配置各 ABI 的 NDK clang 链接器）及 Rust Android target（或直接运行 `./scripts/build-android-ffi.ps1` / `.sh`）：

```sh
rustup target add aarch64-linux-android armv7-linux-androideabi x86_64-linux-android

cargo ndk \
  -t arm64-v8a \
  -t armeabi-v7a \
  -t x86_64 \
  -P 26 \
  -o android/glass-core-ffi/src/main/jniLibs \
  build -p glass-ffi --release --locked
```

> 说明：输出目录 `jniLibs/<abi>/libglass_ffi.so` 的库文件名必须与 `crates/glass-ffi/uniffi.toml` 的 `cdylib_name = "glass_ffi"` 及 `glass_ffi.kt` 内的 `findLibraryName`（`"glass_ffi"`）严格匹配。

#### 2. Android 模块职责与预览兜底
- **`:glass-core-ffi` 模块**：包含 UniFFI 生成绑定 [`glass_ffi.kt`](../android/glass-core-ffi/src/main/kotlin/com/glassdesign/ffi/glass_ffi.kt)、惯用法门面 [`GlassCoreBridge.kt`](../android/glass-core-ffi/src/main/kotlin/com/glassdesign/ffi/GlassCoreBridge.kt) 与 JVM 单测 / Android Studio Compose Preview 专用纯 Kotlin 兜底 [`GlassFallbackCore.kt`](../android/glass-core-ffi/src/main/kotlin/com/glassdesign/ffi/GlassFallbackCore.kt)，引入 `net.java.dev.jna:jna@aar` 并配置 `consumer-rules.pro`。
- **`:glass-design` 模块**：依赖 `:glass-core-ffi`、`io.github.kyant0:backdrop:1.0.6` 与 `io.github.kyant0:capsule:2.1.2`，提供令牌 [`GeneratedTokens.kt`](../android/glass-design/src/main/kotlin/com/glassdesign/tokens/GeneratedTokens.kt)、双层无环舞台 [`GlassBackdrop.kt`](../android/glass-design/src/main/kotlin/com/glassdesign/glass/GlassBackdrop.kt)、Aria 晶莹光学与底部胶囊底栏 [`GlassCrystalEffects.kt`](../android/glass-design/src/main/kotlin/com/glassdesign/glass/GlassCrystalEffects.kt)、纯 JVM 策略模块 [`GlassThemePolicy.kt`](../android/glass-design/src/main/kotlin/com/glassdesign/theme/GlassThemePolicy.kt) 及自适应 Compose 组件族，并附带 JDK 17 JVM 单测 [`GlassDesignTokensTest.kt`](../android/glass-design/src/test/kotlin/com/glassdesign/GlassDesignTokensTest.kt)。
- **`:glass-gallery` 模块**：Edge-to-Edge 展示应用（`MainActivity.kt` + 9 个自适应交互页，包含悬浮胶囊顶栏、底部 `GlassLiquidBottomTabs` 晶莹底栏、平板侧栏与实时 `TunerScreen`），需在安装 Android SDK 36 / JDK 17 / Gradle 8.14.3+ 的环境中通过 `gradle :glass-core-ffi:test :glass-design:test :glass-gallery:assembleDebug`（或先 `gradle wrapper` 后执行 `./gradlew`）编译运行。

#### 3. Android 端验收清单
- 在真机/模拟器调用 `GlassCoreBridge.version()` 与 `GlassGeneratedTokens.VERSION` 核对版本一致性（`"0.13.0"`）并确认顶栏副标题显示 `UniFFI`（原生 `.so` 生效）。
- 在 API 33+ 设备验证 AGSL 折射 / 7 带色散透镜、顶栏悬浮正圆/胶囊按钮 + 渐进模糊 `GlassTopVeil`、Aria `GlassLiquidBottomTabs` 拖拽晶丸，以及 API 31–32 (`BlurOnly`) / 无障碍 (`SolidFallback`) 降级。
- 验证所有可点击控件触控热区、状态栏明暗图标动态跟随（`WindowCompat`）以及 `FfiOverlayStack` 与系统返回手势（`BackHandler`）逐层退栈语义。
