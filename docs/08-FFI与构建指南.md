# 08 · FFI 与构建指南

> 本文档覆盖 GlassDesign 跨端共享核心（`crates/glass-core`）、UniFFI 桥接层（`crates/glass-ffi`）、设计令牌与资源包生成/打包脚本（`scripts/`），以及 **Windows**、**macOS**、**Android** 三端真实构建命令、CI 门禁与当前验证边界（以当前工作区源码与 `.github/workflows/ci.yml` 为准）。

---

## 1. 跨端共享架构总览

Workspace 根目录 [`Cargo.toml`](../Cargo.toml) 管理 **7 个成员 crate**：`crates/glass-core`、`crates/glass-ffi`、`控件`、`host`、`应用/ui`、`应用/src-tauri`、`web`。`template/` 加入 `exclude`，且模板三份清单使用 `Cargo.toml.liquid` 后缀——因为 cargo 处理 git 依赖时仍会递归扫描所有字面量 `Cargo.toml`（不理会 `exclude`），`.liquid` 后缀可避免下游首次拉取时出现 `invalid character '{' in package name` 噪声错误。

```text
spec/design-tokens.json + scripts/glass/glass-schema.js + 控件/src/base/icon.rs + media_icons.rs
   │
   ├── node scripts/build-tokens.mjs
   │      ├──▶ crates/glass-core/src/generated_tokens.rs
   │      ├──▶ macos/Sources/GlassDesign/Tokens/GeneratedTokens.swift
   │      └──▶ android/glass-design/src/main/kotlin/com/glassdesign/tokens/GeneratedTokens.kt
   │
   ▼
crates/glass-core (v0.15.0 · 零第三方依赖纯 Rust · 17 个模块)
   ├──▶ 控件/ (glass-design v0.15.0 · WASM / Leptos 0.8) ──▶ 应用/ui · 应用/src-tauri · web/ (glass-web)
   └──▶ crates/glass-ffi (v0.15.0 · UniFFI 0.28.3 · lib + cdylib + staticlib)
           ├──▶ macos/Sources/GlassCore/Generated/GlassCore.swift + GlassCoreFFI/*
           └──▶ android/glass-core-ffi/src/main/kotlin/com/glassdesign/ffi/glass_ffi.kt
```

---

## 2. 共享 Rust 核心（`crates/glass-core`）

[`crates/glass-core/Cargo.toml`](../crates/glass-core/Cargo.toml) 声明 `edition = "2021"`、`rust-version = "1.88"`，且 **`[dependencies]` 为空**（零第三方依赖；SHA-256、SHA-512、HMAC-SHA256、Ed25519、JSON 严格解析、Base64/hex 等均自研或内联实现，保证 WASM 与 Android NDK 交叉编译干净），可编译到桌面、`wasm32-unknown-unknown`、macOS（Apple Silicon / Intel）与 Android（ARM64 / ARMv7 / x86_64）。

### 2.1 17 个模块清单（`crates/glass-core/src/lib.rs` 实测 17 个 `pub mod`）

| 模块 | 核心类型 / 函数 | 消费端与用途 |
|---|---|---|
| `generated_tokens` | `DESIGN_SYSTEM_VERSION` (`"0.15.0"`), `DEFAULT_ACCENT_HEX`, `LIGHT_COLORS`/`DARK_COLORS` (41 项), `SPACING`, `RADII_SMOOTH`/`RADII_ROUND`, `TYPOGRAPHY`, `METRICS` (`icon_stroke_width` 等), `MOTION`, `GlassOptics::DEFAULTS` + 8 面常量, `TIER_SPECS`, `ICON_COUNT` (97), `BUILTIN_ICONS`, `MEDIA_ICONS` (11) | 由 `scripts/build-tokens.mjs` 自动生成，严禁手改 |
| `tokens` | `ColorTokens` (41 字段), `SpacingTokens`, `RadiusScale`, `CornerTrack`, `SurfaceKind`, `GlassTierSpec` (`blur_for_intensity`, `alpha_for_intensity`), `GlassOptics` (`DEFAULTS` 20 参数、`normalized`), `GlassEffects`, `GlassShapeSpec`, `superellipse_rect_field`, `glass_displacement_field` | 液态玻璃光学契约与 RGBA8 位移场物理算法 |
| `theme` | `ThemeMode` (`Light`/`Dark`/`System`, `next()`), `Rgb`, `Rgba`, `ACCENT_PRESETS` (8 组), `relative_luminance`, `contrast_text_on_accent`, `derive_accent_palette`, `ColorState` | 动态主题色派生、WCAG `--text-on-accent`、取色器 |
| `i18n` | `Locale` (`ZhCn`/`En`), `Strings` (79 个词条字段：`ZH_CN`/`EN`), `fill` | 双语文案表与 `{key}` 占位符插值 |
| `icons` | `ICON_COUNT`, `icon_path(key)`, `all_builtin_keys()`, `all_media_keys()` | 检索 `97 + 11` 个 24×24 SVG 图元路径（支持内置 key 查表） |
| `types` | `Size`, `ButtonVariant`, `IconButtonVariant`, `BadgeVariant`, `Tone`, `ColumnTone`, `DockOrientation`, `DrawerSide`, `SheetSize`, `PopoverPlacement`, `TooltipPlacement`, `ExpandTrigger`/`Origin`/`Surface`, `CollectionLayout`, `StepperOrientation`, `SplitOrientation`, `AvatarSize`, `AvatarStatus`, `CoverArtSize`, `SpectrumSize`, `PlayMode` | 三端统一组件语义枚举 |
| `anchor` | `Rect`, `Viewport`, `Side`, `Placement`, `AnchorSpec`, `place_rect`, `place_popover`, `place_tooltip`, `InPlaceLayout`, `compute_in_place_layout` | 浮层锚定翻转/夹取与 `ExpandCard` 五向原位几何 |
| `overlay` | `Z_BASE (1000)`, `Z_STEP (100)`, `Z_TOAST (4000)`, `EXIT_MS (140.0)`, `OverlayKind`, `OverlayId`, `OverlayStack`, `chain`, `vacate_target_ids` | 跨平台浮层栈、祖先链保护、退场跳过 |
| `selection` | `SelectionMode`, `SelectionState` (`click`/`toggle`/`range_to`/`select_all`/`ordered`) | 列表/表格/集合选择状态机 |
| `virtual_window` | `OVERSCAN (6)`, `Window`, `window`, `clamp`, `Heights` (前缀和 + 二分), `VarWindow` | 固定行高与变高行虚拟窗口裁剪 |
| `datetime` | `is_leap`, `days_in_month`, `days_from_civil`, `civil_from_days`, `add_days`, `add_months`, `weekday_monday`, `date_key`, `parse_date`, `calendar_grid_42`, `order_pair`, `parse_time`, `format_time`, `snap_seconds`, `crosses_midnight` | 零依赖 Hinnant 公历与 42 格周一始日历 |
| `collections` | `ColAlign`, `SortDir`, `SortSpec`, `DataTableRowData`, `cmp_cell`, `cycle_sort`, `sorted_row_indices`, `reorder_columns`, `TreeNodeData`, `TreeState`, `FlatTreeRow`, `flatten_tree`, `window_pages` | 表格排序/列重排、树扁平化、分页窗口 |
| `inputs` | `quantize`, `normalize_range_pair`, `slider_edge_refraction_factor`, `split_tokens`, `merge_unique_tokens`, `initials`, `format_size`, `matches_accept` | 步进量化、分词、首字母、MIME/大小校验 |
| `media` | `SPRING_STIFFNESS (105.0)`, `SPRING_DAMPING (20.8)`, `MIN_BAR_LEVEL (0.06)`, `LyricLineState`, `lyric_line_state`, `lyric_distance_bucket`, `format_lyric_timestamp`, `format_duration_ms`, `normalize_bar_level`, `spring_step` | 歌词状态/景深、临界阻尼弹簧、频谱归一化 |
| `navigation` | `compute_wave_weights`, `sticky_is_stuck_at`, `DocumentTabData`, `normalize_tabs`, `next_active_after_close`, `removal_order`, `ToolbarFieldData`, `merge_toolbar_fields`, `WheelAction`, `decide_wheel_routing`, `can_scroll_vertical` | 波浪条权重、吸顶判定、文档页签与工具栏收纳、滚轮路由 |
| **`ed25519`**（新增） | `sha512_bytes`, `ed25519_verify(public_key: &[u8; 32], message: &[u8], signature: &[u8; 64]) -> bool`, `decode_hex_exact` | 零依赖 RFC 8032 Ed25519 验签（规范 `y < p` 解压、`S < L` 拒绝可塑性、小阶点 A/R 拒绝、`[8]` 余因子校验）+ FIPS 180-4 SHA-512，内置 RFC 8032 测试向量 |
| **`runtime_resources`**（新增） | `SemVer` (`parse`/`format`), `is_sdk_compatible`, `sha256_hex`/`sha256_bytes`/`hmac_sha256_hex`, `constant_time_eq_ignore_ascii_case`, `RolloutChannel`, `ResourceConsent` (`Disabled`/`NotifyOnly`/`AutoApplyCompatible`), `RuntimeResourceBundle`, `TierOverride`（Rust 核心名；FFI 导出为 `FfiTierOverride`，Swift 原生侧为 `GlassTierOverride`）, `Ed25519KeyRing`（直接实现 `SignatureVerifier` trait）, `SignatureVerifier` trait, `HmacVerifier`, `format_canonical_fixed`, `rollout_bucket`, `is_eligible_for_rollout`, `ResourceManager` (`validate_bundle*`, `activate_bundle*`, `activate_json_bundle*`, `rollback`, `disable_and_clear`, `reset_to_embedded`, `report_render_failure`, `resolve_*`, `to_css_override_stylesheet`, `export_state_json`, `import_state_json*`), `RuntimeResourceManifest` (13 行 canonical、`verify_bundle_file_bytes`), `is_safe_svg_fragment` | 跨端一致的 Runtime Resource 安全策略权威核心（详细契约见 [`06-跨平台设计规范.md`](06-跨平台设计规范.md) §7） |

---

## 3. UniFFI 桥接层（`crates/glass-ffi`）

### 3.1 包配置与当前导出规模（实测源码计数）

- **Crate 配置**（[`crates/glass-ffi/Cargo.toml`](../crates/glass-ffi/Cargo.toml)）：`name = "glass_ffi"`，crate-type 含 `lib`、`cdylib`（`libglass_ffi.so` / `glass_ffi.dll` / `libglass_ffi.dylib`）与 `staticlib`（`libglass_ffi.a`）。依赖 `uniffi = { version = "0.28.3", default-features = false }`；feature `cli = ["uniffi/cli"]` 编译 `src/bin/uniffi-bindgen.rs`（`uniffi::uniffi_bindgen_main()`），锁定生成器版本为 **0.28.3**。
- **配置**（`uniffi.toml`）：Kotlin `package_name = "com.glassdesign.ffi"`、`cdylib_name = "glass_ffi"`；Swift `module_name = "GlassCore"`、`ffi_module_name = "GlassCoreFFI"`、`generate_module_map = true`。
- **导出规模**（`crates/glass-ffi/src/lib.rs` 当前实际统计）：
  - **16 个 `uniffi::Enum`**：`FfiThemeMode`, `FfiGlassEffects`, `FfiSurfaceKind`, `FfiLocale`, `FfiSelectionMode`, `FfiOverlayKind`, `FfiSide`, `FfiPopoverPlacement`, `FfiTooltipPlacement`, `FfiExpandOrigin`, `FfiSortDir`, `FfiPlayMode`, `FfiLyricLineState`, `FfiTreeRowKind`（以上 14 个原有）+ **`FfiRolloutChannel`, `FfiResourceConsent`**（新增 2 个）。
  - **41 个 `uniffi::Record`**：原 35 个 + 新增 6 个 **`FfiKeyValue`, `FfiKeyFloat`, `FfiTierOverride`, `FfiRuntimeResourceBundle`, `FfiActivationOutcome`, `FfiRollbackResult`**。
  - **3 个 `uniffi::Object`**（内部均用 `Mutex` 保护）：`FfiVarHeights`、`FfiOverlayStack`（原 2 个）+ **`FfiResourceManager`**（新增，包 `Mutex<(ResourceManager, Ed25519KeyRing)>`）。
  - **88 个自由导出函数**（原 81 个 + 新增 7 个：`is_sdk_version_compatible`, `is_rollout_eligible`, `compute_sha256_hex`, `verify_ed25519_raw`, `runtime_manifest_canonical_payload`, `verify_runtime_manifest_ed25519`, `verify_manifest_bundle_file_sha256`），另有 **49 个导出对象方法**（`FfiVarHeights` 9 + `FfiOverlayStack` 12 + `FfiResourceManager` 28）。

### 3.2 核心绑定接口分类索引（含新增资源接口）

| 能力域 | 导出类型 | 导出自由函数 / 对象方法 |
|---|---|---|
| 令牌与主题 | `FfiThemeMode`, `FfiRgb`, `FfiRgba`, `FfiColorTokens`, `FfiAccentPalette`, `FfiSwatchPreset`, `FfiSpacingTokens`, `FfiRadiusScale`, `FfiTypographyTokens`, `FfiMetricsTokens`, `FfiMotionTokens` | `design_system_version`, `color_tokens_for_appearance`, `accent_presets`, `derive_accent_palette_for_hex`, `spacing_tokens`, `radius_scale`, `typography_tokens`, `metrics_tokens`, `motion_tokens`, `next_theme_mode`, `parse_hex_rgba`, `normalize_hex_color` |
| 液态玻璃光学 | `FfiGlassEffects`, `FfiSurfaceKind`, `FfiGlassOptics`, `FfiGlassTierSpec` | `glass_effects_from_str`, `glass_effects_as_str`, `surface_optics`, `normalize_glass_optics`, `displacement_scale`, `surface_tier`, `tier_blur`, `tier_alpha`, `compute_displacement_map` |
| 取色器数学 | `FfiColorResult` | `color_from_hex`, `color_from_hsv`, `color_from_rgba` |
| i18n 与图标 | `FfiLocale`, `FfiStrings` (实测 79 字段) | `localized_strings`, `fill_template`, `builtin_icon_count`, `icon_svg_path`, `builtin_icon_keys`, `media_icon_keys` |
| 选择与虚拟滚动 | `FfiSelectionMode`, `FfiSelectionResult`, `FfiWindow`, `FfiVarWindow`, `FfiVarHeights` | `default_overscan`, `selection_click`, `selection_select_all`, `compute_fixed_window`, `clamp_fixed_window`；`FfiVarHeights` 9 方法 |
| 浮层栈与几何 | `FfiOverlayKind`, `FfiOverlayPushResult`, `FfiSide`, `FfiPopoverPlacement`, `FfiTooltipPlacement`, `FfiExpandOrigin`, `FfiRect`, `FfiViewport`, `FfiAnchorSpec`, `FfiPlacement`, `FfiInPlaceLayout`, `FfiOverlayStack` | `default_dropdown_spec`, `place_anchored_rect`, `place_popover_rect`, `place_tooltip_rect`, `compute_expand_layout`；`FfiOverlayStack` 12 方法 |
| 日期与时间 | `FfiDate`, `FfiDatePair`, `FfiCalendarCell` | `is_leap_year`, `month_days_count`, `add_calendar_days`, `add_calendar_months`, `calendar_weekday_monday`, `parse_date_ymd`, `format_date_ymd`, `build_calendar_grid_42`, `order_date_pair`, `parse_time_seconds`, `format_time_seconds`, `snap_time_seconds`, `time_crosses_midnight` |
| 表格/树/分页 | `FfiSortDir`, `FfiSortSpec`, `FfiDataRow`, `FfiTreeInputNode`, `FfiFlatTreeRow`, `FfiTreeRowKind` | `compare_table_cells`, `cycle_table_sort`, `sorted_table_row_indices`, `reorder_table_columns`, `flatten_tree_nodes`, `pagination_window_pages` |
| 输入、媒体与导航 | `FfiRangePair`, `FfiPlayMode`, `FfiLyricLineState`, `FfiSpringStepResult`, `FfiDocumentTab`, `FfiToolbarField`, `FfiWaveBarMetrics` | `quantize_value`, `normalize_range_values`, `slider_refraction_factor`, `split_input_tokens`, `merge_input_tokens`, `compute_initials`, `format_byte_size`, `file_matches_accept`, `next_play_mode`, `play_mode_icon_key`, `format_media_duration_ms`, `format_media_lyric_timestamp`, `compute_lyric_line_state`, `compute_lyric_distance_bucket`, `normalize_spectrum_bar`, `step_lyric_spring`, `normalize_document_tabs`, `next_tab_after_close`, `toolbar_overflow_removal_order`, `merge_toolbar_customization`, `compute_section_wave_weights`, `sticky_bar_is_stuck` |
| **Runtime Resources 自由函数（7 个新增）** | 参数/返回值均为基础类型或 `String`/`Option<String>` | `is_sdk_version_compatible(sdk: String, min_sdk: String, max_sdk: Option<String>) -> bool`；`is_rollout_eligible(bundle_id: String, install_id: String, rollout_percent: u8) -> bool`；`compute_sha256_hex(input: String) -> String`；`verify_ed25519_raw(public_key_hex: String, message: String, signature_hex: String) -> bool`（消息按 UTF-8 字节验签）；`runtime_manifest_canonical_payload(manifest_json: String) -> Option<String>`；`verify_runtime_manifest_ed25519(manifest_json: String, public_key_hex: String) -> bool`；`verify_manifest_bundle_file_sha256(manifest_json: String, file_text: String) -> bool`（接收文本算 UTF-8 SHA-256；三端 HTTP 下载器在原生层直接对**原始字节**算 SHA-256 比对） |
| **`FfiResourceManager` 对象（28 方法）** | `FfiResourceManager`（构造 `new(sdk_version: String, consent: FfiResourceConsent, channel: FfiRolloutChannel, install_id: String)`——**不接收也不暴露 unsigned 测试开关**）、`FfiRolloutChannel`、`FfiResourceConsent`、`FfiKeyValue`、`FfiKeyFloat`、`FfiTierOverride`、`FfiRuntimeResourceBundle`、`FfiActivationOutcome`、`FfiRollbackResult` | `consent`, `set_consent`（设 Disabled 时内部调 `disable_and_clear()`）, `disable_and_clear`, `channel`, `set_channel`, `add_trusted_ed25519_key`, `remove_trusted_ed25519_key`, `clear_trusted_keys`, `is_using_embedded_fallback`, `is_circuit_breaker_tripped`, `active_version`, `quarantined_versions`, `clear_quarantine`, `activate_bundle`, `activate_json_bundle`, `rollback`, `reset_to_embedded`, `reset_circuit_breaker`, `report_render_failure`, `resolve_custom_icon`, `resolve_icon`, `resolve_optics`, `resolve_tier`, `to_css_override_stylesheet`, `export_state_json`, `import_state_json`, `import_state_json_verified` |

> 注意：**`FfiResourceManager`（UniFFI 路径）负责本地 bundle 激活/回滚/持久化快照与 CSS/图标/参数解析，HTTP manifest 下载编排在各端原生适配层**（Windows `RuntimeResources.check_for_updates`、Android Kotlin `GlassResourceManager`、macOS Swift `GlassResourceManager`）完成——Swift/Kotlin 高层 `GlassResourceManager` 类与 UniFFI `FfiResourceManager` 同名但属于不同层（Swift 侧 `GlassResourceManager` 是 Swift 原生 `@Observable` 类，macOS CryptoKit 验签；不要混为一谈）。

### 3.3 生命周期与线程安全要点

- `FfiVarHeights`、`FfiOverlayStack`、`FfiResourceManager` 内部均为 `std::sync::Mutex` 状态，通过 UniFFI `Arc` 句柄在 Swift 并发任务或 Kotlin 协程/主线程间安全共享。
- **Android / Kotlin 内存释放**：生成绑定中 `FfiVarHeights`、`FfiOverlayStack` 与 `FfiResourceManager`（源码 `glass_ffi.kt` 实测 `open class FfiResourceManager : Disposable, AutoCloseable, ...`）均实现 `Disposable` 与 `AutoCloseable`。Compose `remember` 长期持有时应在 `DisposableEffect.onDispose` 调 `.close()`，短生命周期用 `.use { ... }`（Kotlin 标准库 `use` 兼容 `AutoCloseable`）。
- **i18n 本地化**：`FfiStrings` 有 79 个字段；新增 Runtime Resources 设置卡与框架组件的中英默认文案在各自平台适配层（`is_en_locale()` / `isZh` / `GlassLocale`）局部定义，不改既有 79 字段 `Strings` 布局（保护 `main` 绑定兼容）。
- **Swift `Sendable` 扩展**：[`FFIConformances.swift`](../macos/Sources/GlassCore/FFIConformances.swift) 在 `GlassCore` 定义模块内为 `FfiSurfaceKind`、`FfiGlassOptics`、`FfiGlassTierSpec` 追加 `Sendable` 遵循，避免 Swift 6 调用方跨隔离域传参时出现 retroactive-conformance 警告（`Package.swift` 仍为 `swift-tools-version: 5.10` Swift 5 语言模式，且为这三个值类型加遵循不影响既有 ABI）。

---

## 4. 生成器与打包流水线（`scripts/`）

### 4.1 跨平台令牌同步（`scripts/build-tokens.mjs`）

需 Node.js **22+**（CI 安装 Node 24）。执行：

```sh
node scripts/build-tokens.mjs
```

读取 `spec/design-tokens.json`、`scripts/glass/glass-schema.js`、`控件/src/base/icon.rs`（97 个内置图标）与 `控件/src/widgets/media_icons.rs`（11 个媒体图标），一次写出三份同步产物：`crates/glass-core/src/generated_tokens.rs`、`macos/Sources/GlassDesign/Tokens/GeneratedTokens.swift`、`android/glass-design/src/main/kotlin/com/glassdesign/tokens/GeneratedTokens.kt`。修改源资产后必须重跑，CI 对这三份产物做 `git diff --exit-code`（main/tag 分支另有自动回提交逻辑，见 `.github/workflows/ci.yml` 第 40–74 行——生成产物必须先在本地生成好再提交，避免 CI bot 自动 commit 改写分支）。

### 4.2 Web 样式、静态玻璃滤镜与图标生成脚本

| 脚本 | 输入 | 输出 | 说明 |
|---|---|---|---|
| `node scripts/gen-icons.mjs` | 外部图标源 | `控件/src/base/icon.rs` | 更新 97 个基础图标表时运行；CI 会运行它并跑 `rustfmt`（本机提交前务必同样格式化使 diff 为空） |
| `node scripts/build-optics.mjs` | `glass-schema.js` | `控件/css/src/optics.css` | 为 8 个面写默认 CSS 光学变量（含 `bloom`） |
| `node scripts/build-glass.mjs` | `scripts/glass/*.js` | `控件/assets/glass-defs.svg`（12 个 `<filter>`）、`63-glass-svg.css` | 预烘 12 个固定尺寸形状的位移贴图（256px）与高光贴图（512px） |
| `node scripts/build-css.mjs` | `tokens/base/layout/components/optics/effects` | `控件/css/glass.css`（当前约 428 KiB） | 严格顺序 `tokens → base → layout → components → optics → effects` |
| `node scripts/build-all.mjs` | 上述源 | 令牌/光学/贴图/CSS 等组合流水线 | CI `glass-design` job 第一步运行并做零 diff 校验 |
| `node scripts/sync-host-assets.mjs` | `host/assets/wallpaper.js` | `应用/ui/dist/wallpaper.js`、`template/ui/wallpaper.js` | 同步无边框壳层兼容接线脚本 |

> `include_str!` 重编提示：`控件/src/base/install.rs` 内嵌 `glass.css` 与 `glass-defs.svg`。改动 CSS/SVG 后重编 WASM 前执行 `touch 控件/src/lib.rs`（或任意修改 `lib.rs` 触发 cargo 重算），避免本机 Cargo 缓存跳过资源变更。

### 4.3 Runtime Resource 资源包打包器（`scripts/build-resource-bundle.mjs`）

- **自检与帮助（CI 会跑，均不写文件）**：
  ```sh
  node scripts/build-resource-bundle.mjs --help    # 打印 Usage 立即 exit 0
  node scripts/build-resource-bundle.mjs --check   # golden bundle/manifest/浮点/UTF-8 排序/签名自检 + 临时 Ed25519 往返自测，不写盘
  ```
- **签名正式打包（默认 fail-closed）**：必须提供 Ed25519 私钥（`--private-key=<pem路径>` 或环境变量 `GLASS_BUNDLE_ED25519_PRIVATE_KEY_PEM`）以及非空 `--key-id=<ID>`（或 `GLASS_BUNDLE_KEY_ID`）。缺私钥未加 `--allow-unsigned` 时**在写盘前抛错、非零退出、不写任何文件**；缺非空 `key-id` 在 `buildManifest` 断言阶段抛错（此时也尚未写盘，原子写在最后）。
- **常用参数**：`--channel=stable|beta|canary`（默认 `stable`）、`--version=x.y.z`（严格 SemVer；缺省用 overrides/tokens 版本并打 INFO 提示）、`--rollout=0..100`（默认 `100`）、`--min-sdk=`（默认 `0.15.0`）/`--max-sdk=`、`--bundle-id=`（默认 `glassdesign-core-tokens`）、`--expires-in-days=N`（默认 `30` 天）/`--no-expiry`/`--expires-at=`、`--published-at=`、`--overrides=<json>`、`--out-dir=<dir>`（默认 `dist/runtime-resources` 或 `GLASS_BUNDLE_OUT_DIR`）、`--allow-unsigned`（开发专用，`signature_alg="none"` 并打 WARNING；正常客户端拒收）。未知参数一律非零退出。
- **产物**：`runtime-bundle.<channel>.v<version>.json` 与 `manifest.<channel>.json`（`channel == stable` 另写 `manifest.json`），全部通过临时文件 + `renameSync` 原子替换。manifest 含 `bundle_file`（纯文件名白名单）、`bundle_file_sha256`（bundle 文件原始 UTF-8 字节 SHA-256）与 13 行 canonical Ed25519 签名。完整字段、转义与行序见 [`06-跨平台设计规范.md`](06-跨平台设计规范.md) §7.1–§7.2。

---

## 5. 多平台构建与验证指南

### 5.1 共享核心、FFI 与绑定同步（跨平台必过底线）

```sh
# 纯 Rust 核心与 FFI 测试（当前 glass-core 有 48 个 #[test]，本地实测全过；glass-ffi 本身 0 个 #[test]，负责编译通过）
cargo test -p glass-core -p glass-ffi --lib --locked
# 连同 Windows WASM 控件库一起跑（CI 原命令，glass-design 当前 76 个 #[test]）：
cargo test -p glass-core -p glass-ffi -p glass-design --lib
```

**重新生成 UniFFI 绑定（改了 `crates/glass-ffi/src/lib.rs` 或 `uniffi.toml` 时必须做）**：优先使用官方脚本保证参数（尤其是 **`--no-format`**）与路径正确：

- macOS：运行 `./scripts/build-macos-ffi.sh`（内部执行 `cargo run -p glass-ffi --features cli --bin uniffi-bindgen -- generate --library <host dylib> --language swift --config crates/glass-ffi/uniffi.toml --out-dir <临时目录> --no-format`，随后拷贝 `GlassCore.swift`、`GlassCoreFFI.h`、`GlassCoreFFI.modulemap`→`module.modulemap` 到源码目录）。
- Android：运行 `./scripts/build-android-ffi.sh`（Linux/macOS；内部同样用 `--no-format` 重新生成 `glass_ffi.kt` 到 `android/glass-core-ffi/src/main/kotlin`）。`--skip-bindgen` 只是脚本保留的本地手动可选 flag（默认 `SKIP_BINDGEN=0` 即默认生成绑定），Release/CI 正式流程**不要**使用 `--skip-bindgen` 跳过绑定同步；提交前必须让生成后的 `glass_ffi.kt` 与 Rust FFI 导出一致（CI `glass-design` job 会重生成到 `$RUNNER_TEMP` 后做 `diff -u` 校验；macOS job 对 `GlassCore.swift` 做 `git diff --exit-code` 校验）。

手动生成时参照 CI 的标准参数（务必带 **`--no-format`**，否则格式化器差异会导致绑定 diff 校验失败）：

```sh
cargo build -p glass-ffi --locked
# Swift（macOS 或 host 构建验证用）：
cargo run -p glass-ffi --features cli --bin uniffi-bindgen --locked -- generate \
  --library target/debug/<host 动态库> --crate glass_ffi --language swift \
  --config crates/glass-ffi/uniffi.toml --out-dir <输出目录> --no-format
# Kotlin：
cargo run -p glass-ffi --features cli --bin uniffi-bindgen --locked -- generate \
  --library target/debug/<host 动态库> --crate glass_ffi --language kotlin \
  --config crates/glass-ffi/uniffi.toml --out-dir android/glass-core-ffi/src/main/kotlin --no-format
```

（`build-macos-ffi.sh` 固定 `--no-format` 的原因：macOS GitHub runner 预装了 `swiftformat`，UniFFI 默认会调用它重排生成文件，导致与 `--no-format` 生成的提交文件产生 diff；固定该参数后跨机器生成结果稳定可 diff。）

---

### 5.2 Windows（Tauri 2 + Leptos WASM + `glass-web`）

#### 环境要求
- Rust 工具链（MSRV `1.88`，已装 `wasm32-unknown-unknown` target）
- `wasm-bindgen-cli` 版本必须与 `Cargo.lock` 中 `wasm-bindgen` 一致（当前 **`0.2.130`**）
- Node.js **22+**、Edge / WebView2 或 Chrome（视觉门禁需要 Chrome）

#### 构建与验证命令

```sh
# 1. 单测与编译底线（glass-design 当前 76 个 #[test]）
cargo test -p glass-design --lib
cargo check -p glass-design --target wasm32-unknown-unknown
cargo check -p glass-design --no-default-features
cargo check -p glass-design-gallery --target wasm32-unknown-unknown
cargo check -p glass-design-host -p glass-design-app     # Tauri 壳与宿主胶水（仓库已补齐 icon.ico）

# 2. 发布包白名单（CI 断言 40 <= 文件数 < 120）
cargo package -p glass-design --list --allow-dirty

# 3. 浏览器视觉/交互/WCAG/像素基线一体门禁（真编 WASM 到系统临时目录 + 无头 Chrome CDP）
node scripts/verify-visual-web.mjs
# 参数：--update-baseline / --platform=windows / --baselines-dir=tests/visual-baselines /
#       --channel-tolerance=16（0..255）/ --threshold=0.01 / --skip-build / --keep-artifacts / --artifacts-dir=<dir>
# 底层 PNG diff 引擎自检：
node scripts/visual-regression.mjs --verify-self

# 4. 本地预览服务器 / 单文件打包 / 桌面宿主
node scripts/preview.mjs              # http://127.0.0.1:8777（加 #framework 直达框架页）
node scripts/build-standalone.mjs     # 生成根目录 index.html（gzip + base64 内联 wasm）
cargo build -p glass-design-gallery --target wasm32-unknown-unknown --release
wasm-bindgen --target web --no-typescript --remove-name-section --remove-producers-section \
  --out-dir 应用/ui/dist target/wasm32-unknown-unknown/release/glass_design_gallery.wasm
cargo build -p glass-design-app --locked
```

#### JS 宿主挂载包（`web/` → `glass-web`）

```powershell
cargo check -p glass-web --target wasm32-unknown-unknown --locked
.\scripts\build-web.ps1 -OutDir target\glass-web-smoke
node web/smoke.mjs target/glass-web-smoke
$env:GD_REDUCED_MOTION='1'; node web/smoke.mjs target/glass-web-smoke
```

#### Windows / macOS 验证归属说明
- 本机（Windows 开发环境）已实测：Rust 核心与控件单测（core 48 / design 76）、三条 `cargo check`（wasm、`--no-default-features`、gallery wasm）、`glass-design-host` 与 `glass-design-app` `cargo check`、`verify-visual-web.mjs` 真 Chrome 门禁与 5 张 Windows 基线通过（最终合并状态以主代理收尾复跑与 GitHub CI 为准）。
- **SwiftUI / macOS 代码在本机 Windows 未编译**：Windows 没有 macOS SwiftUI/AppKit SDK，macOS 端的最终编译、`swift test` 结果以 GitHub `macos-swift` job（`macos-26-intel`：macOS 26.7.3 宿主、默认 Xcode 26.6 / macOS 26.5 SDK）上的结果为准。macOS 原生 UI 截图像素基线与 Android Compose 原生截图像素基线目前**尚未纳入 CI**。

---

### 5.3 macOS（SwiftUI + `GlassCore` + `GlassCoreFFI`）

#### 工具链硬要求
- **编译必须用 Xcode 26+（macOS 26 SDK）**：因为 `GlassDesign` 直接引用了 `.glassEffect`、`GlassEffectContainer`、`glassEffectID`、`glassEffectUnion`、`ToolbarSpacer`、`sharedBackgroundVisibility`、`scrollEdgeEffectStyle`、`ConcentricRectangle`、`containerShape` 等 **macOS 26.0 SDK** 符号，；注意 `ToolbarContent.visibilityPriority` 经 CI 实测**不在 macOS 26.5 SDK 的 `ToolbarContent` 接口中**（DocC 的 `macOS 26.1+` 标签与 `iOS 27.0+` 不一致），`GlassToolbarGroup` 仅在 `Package.swift` 检测到 macOS 27+ SDK 时以 `GLASS_SDK_HAS_VISIBILITY_PRIORITY` 宏并在 `if #available(macOS 27.0, *)` 下调用，macOS 26.x SDK 下编译 `sharedBackgroundVisibility` + `ToolbarSpacer(.fixed)` 分支。`accessibilityShowBorders` 声明为 macOS 11.0（`@backDeployed`），Xcode 26 SDK 可直接读取。
- **部署目标 macOS 14.0+**：`Package.swift` `platforms: [.macOS(.v14)]`，`swift-tools-version: 5.10`（Swift 5 语言模式），可执行目标带 `-platform_version macos 14.0 <sdkVersion>` 链接参数。
- **不引用 Xcode 27 SDK-only 符号**：`EmptyView: ToolbarContent`（27 才新增遵循，用自定义 `GlassEmptyToolbarContent`）、`ToolbarContentBuilder` 零参 `buildBlock()`（不存在）、`toolbarMinimizationBehavior`/`ToolbarOverflowMenu`/`topBarPinnedTrailing` 等均未直接引用。SwiftUI 27 视觉/交互由自研组件 + 原生 26 API 组合实现；在 **macOS 27 系统上运行时**，原生 `.glassEffect` 自动响应 27 系统级材质滑块与边缘/扩散精修。GitHub runner-images 提供 `xcode-27`（arm64）标签，CI 目前在 `macos-26-intel`（macOS 26.7.3 / Xcode 26.6 / macOS 26.5 SDK）跑构建与测试。

#### 1. 使用官方脚本构建（推荐）

`macos/Package.swift` 的 `GlassCore` target 链接参数为 `-L<Vendor> -lglass_ffi`，即静态库放在 **`macos/Vendor/libglass_ffi.a`**（不是 `target/macos-universal`）。`scripts/build-macos-ffi.sh`（必须在 macOS 上跑，非 Darwin 直接报错退出）支持选项：

| 选项 | 作用（脚本源码默认值） |
|---|---|
| （无参数默认） | release 构建 `aarch64-apple-darwin` + `x86_64-apple-darwin` → `lipo` 合成 `macos/Vendor/libglass_ffi.a` → `uniffi-bindgen --no-format` 重生成并拷贝 3 份绑定文件 → `xcodebuild -create-xcframework` 到 `macos/Vendor/GlassCoreFFI.xcframework`（有 `xcodebuild` 时）→ `swift build --package-path macos` 与 `swift test --package-path macos` |
| `--debug` / `--release` | Rust FFI profile（默认 `--release`） |
| `--host-only` | 只编当前 `uname -m` 对应单架构并直接复制该 `libglass_ffi.a` 到 `macos/Vendor/`（跳过 lipo） |
| `--no-xcframework` | 跳过可选 `GlassCoreFFI.xcframework` 打包 |
| `--skip-swift` | 跳过 `swift build` 与 `swift test`（只准备库与绑定） |
| `--skip-tests` | 跑 `swift build` 但跳过 `swift test` |
| `-h` / `--help` | 打印帮助并退出 0（**注意：脚本不支持 `--test` 选项**——传 `--test` 会命中 `Unknown option` 非零退出；默认本来就会跑 `swift test`） |

常用命令：

```sh
./scripts/build-macos-ffi.sh                                # 完整 release universal + XCFramework + swift build + swift test
./scripts/build-macos-ffi.sh --debug --host-only --no-xcframework   # CI 使用的快速命令
cd macos && swift run GlassDesignGallery                    # 启动画廊（含 Framework / SwiftUI 27 分区）
```

#### 2. 手动分解（理解链路用）

```sh
rustup target add aarch64-apple-darwin x86_64-apple-darwin
cargo build -p glass-ffi --target aarch64-apple-darwin --release --locked
cargo build -p glass-ffi --target x86_64-apple-darwin --release --locked
lipo -create \
  target/aarch64-apple-darwin/release/libglass_ffi.a \
  target/x86_64-apple-darwin/release/libglass_ffi.a \
  -output macos/Vendor/libglass_ffi.a
# 再用 uniffi-bindgen（带 --no-format）从 host dylib 生成 GlassCore.swift / GlassCoreFFI.h / module.modulemap 到对应源码路径
cd macos && swift build && swift test
```

#### 3. SwiftPM 目标组织与测试（`macos/Package.swift`）

- `GlassCoreFFI`：C target（`Sources/GlassCoreFFI`，`include/GlassCoreFFI.h`、`module.modulemap`、`shim.c` 锚点符号 `_glass_core_ffi_spm_anchor`）。
- `GlassCore`：Swift target，含 `Generated/GlassCore.swift`、`GlassCoreBridge.swift`、`FFIConformances.swift`，链接 `macos/Vendor/libglass_ffi.a`（链接产品为 `.library(name: "GlassCore")` 与 `.library(name: "GlassDesign")`；可执行 `GlassDesignGallery` 与测试目标见 Package.swift）。
- `GlassDesign`：SwiftUI 控件库（`Tokens` / `Glass` / `Icons` / `Layout` / `Components`）。
- `GlassDesignGallery`：画廊可执行目标（含 `FrameworkShowcaseSection.swift` 框架演示分区）。
- `GlassDesignTests`：测试目标当前共 3 个文件、37 个 `func test…()`：
  - `GlassDesignTests.swift`（9 个）：令牌、光学、图标、主题/无障碍基础测试；
  - `GlassResourceGoldenTests.swift`（15 个）：读取 `spec/runtime-bundle-golden.json`、`runtime-manifest-golden.json`、`svg-safety-vectors.json` 做 canonical/SHA-256/Ed25519 签名与篡改测试、SVG 消毒判定一致性及 valid 解析图形非空断言、持久化/水位/回滚等测试；
  - `GlassViewSmokeTests.swift`（13 个）：把新增公开 View 挂到真实 `NSHostingView` 上的冒烟测试。

#### 4. macOS 端验收清单
- 确认 `GlassCoreBridge.version == GlassGeneratedTokens.version`（当前 `"0.15.0"`），并在 SwiftUI 调试环境确认原生 `.so`/`.a` FFI 正常链接。
- 在 Xcode 26+ 编译无错；在 macOS 14–15（或模拟）验证 Material 降级，在 macOS 26 验证原生 `.glassEffect` / `.inspector` / `ToolbarSpacer`；在 macOS 27 系统上验证系统材质滑块实时改变原生玻璃。
- 验证系统开启 Reduce Transparency / Increase Contrast / Reduce Motion / Show Borders 时 `glassSurface`、`GlassButton`、`GlassTabBar` 与 `glassButtonStyle` 的降级和描边表现；窗口失焦时非活跃态视觉合理。

---

### 5.4 Android（Jetpack Compose + `Backdrop` + `glass_ffi`）

当前工程配置（`android/gradle/libs.versions.toml` 与各模块 `build.gradle.kts` 核实）：
- **AGP `8.11.0`**、`composeBom = "2025.09.00"`、`compileSdk = 36`、**`minSdk = 26`**；JDK 17 运行 Gradle；Gradle 版本 **`8.14.3`**（`android/gradle/wrapper/gradle-wrapper.properties` + 已提交 `gradlew`/`gradlew.bat`/`gradle-wrapper.jar`）。
- 光学依赖 `io.github.kyant0:backdrop:1.0.6` 与 `io.github.kyant0:capsule:2.1.2` + 自研 `GlassCrystalEffects.kt` AGSL 管线；API 33+ 走 AGSL lens 折射，API 31–32 走模糊+涂层，API 26–30 或 `Solid`/省电/无障碍降级走实色回退。

#### 1. 交叉编译 Android ABI `.so` 与同步绑定

推荐用官方脚本（会自动处理 `cargo-ndk`、ABI 输出与 UniFFI 绑定生成）：

```sh
# Linux/macOS 下：默认 release、MIN_API_LEVEL=26，输出到 android/glass-core-ffi/src/main/jniLibs 并重新生成 glass_ffi.kt（--no-format）
./scripts/build-android-ffi.sh
# 可选参数：--debug、--platform <API>（默认 26）、--skip-jni-libs、--skip-bindgen（仅本地特殊场景手动跳过；正式构建勿用）
```

手动 `cargo ndk`（前置需 `cargo install cargo-ndk` 与对应 Android NDK，Rust targets `aarch64-linux-android`、`armv7-linux-androideabi`、`x86_64-linux-android`）：

```sh
cargo ndk -t arm64-v8a -t armeabi-v7a -t x86_64 -P 26 \
  -o android/glass-core-ffi/src/main/jniLibs build -p glass-ffi --release --locked
```

> `jniLibs/<abi>/libglass_ffi.so` 的库名必须与 `uniffi.toml` 的 `cdylib_name = "glass_ffi"` 一致。Windows PowerShell 环境可用 `./scripts/build-android-ffi.ps1`。

#### 2. 模块职责与真 FFI 测试机制
- **`:glass-core-ffi`**：包含 `glass_ffi.kt`（UniFFI 0.28.3 生成）、`GlassCoreBridge.kt`（惯用法门面）与 `GlassFallbackCore.kt`（仅用于 Compose Preview 或无 native 库环境的兜底）。
  - `GlassCoreBridge.isNativeAvailable` 通过实际调用 `designSystemVersion()` 是否成功判断 native 库能否经 JNA 加载；Android 真机有 `jniLibs` 时为 `true`。
  - **JVM 单测真 FFI 接线**（`glass-core-ffi/build.gradle.kts` 第 37–43 行）：读取环境变量 `GLASS_FFI_LIBRARY_DIR`，若设置则为所有 `Test` task 设置 `systemProperty("jna.library.path", ...)` 与 `uniffi.component.glass_ffi.libraryOverride`（指向 `<dir>/libglass_ffi.so` / `libglass_ffi.dylib` / `glass_ffi.dll`）。CI `android-kotlin` job 先 `cargo build -p glass-ffi` 并设 `GLASS_FFI_LIBRARY_DIR=$GITHUB_WORKSPACE/target/debug`，因此 JVM 单测走的是**真实 Rust `.so`（`isNativeAvailable == true`）**，`GlassCoreBridgeNativeTest` 显式断言这一点。
  - 包安全规则：`glass-core-ffi/consumer-rules.pro` 保留 `com.glassdesign.ffi.**`；`:glass-gallery` 已新增 `proguard-rules.pro` 支撑 `:glass-design:assembleRelease`（CI 验证 release 构建）。
- **`:glass-design`**：包含 `GlassFrameworkApp.kt`（根壳 + `GlassSettingsGroup` + `GlassRuntimeResourcesSetting` + `GlassErrorState` + `GlassLoadable`）、`GlassAppSkeleton.kt`（分栏/导航栈/检查器/TabBar/命令面板/校验器/工具栏优先级/最小化状态）、`GlassPrimitives.kt`（`glassEffectPrimitive`、`GlassEffectContainer`、`GlassUnion` 等）与 `theme/GlassRuntimeResources.kt`（Kotlin 安全策略、JCA+Rust 验签、SharedPreferences 持久化、`HttpURLConnection` IO 协程下载器）。
- **`:glass-gallery`**：`MainActivity.kt` + `GlassGalleryApp.kt` 展示 **10 个页面**（`GalleryPage` 枚举共 10 项：`Basics`、`Forms`、`Appearance`、`Data`、`Navigation`、`Panels`、`Toolbars`、`Overlays`、`Tuner`、以及新增带 `"NEW"` 角标的 **`Framework`**「框架演示 / Framework Dogfood」，对应文件 `sections/FrameworkDogfoodScreen.kt`）。注意分组（`GalleryPageGroup`）为 `Foundations` 与 `Workspace` 两组，并非旧文档说的“9 个自适应页/9 分区”。

#### 3. 本地与 CI 构建/测试命令

```sh
# 本地只跑 JVM 单测（不编 native .so 时部分纯逻辑测试走 Kotlin fallback；native 测试若检测到 GLASS_FFI_LIBRARY_DIR 则强制要求 native 可用）
cd android
./gradlew :glass-core-ffi:testDebugUnitTest :glass-design:testDebugUnitTest --no-daemon

# CI 完整命令（CI 先设了 GLASS_FFI_LIBRARY_DIR 指向 host libglass_ffi.so 所在目录）：
./gradlew :glass-core-ffi:testDebugUnitTest :glass-design:testDebugUnitTest :glass-gallery:assembleDebug :glass-design:assembleRelease --stacktrace

# 手动在本机模拟 CI 的真 native FFI JVM 测试（在仓库根目录执行）：
cargo build -p glass-ffi
cd android
GLASS_FFI_LIBRARY_DIR="$(cd ../target/debug && pwd)" ./gradlew :glass-core-ffi:testDebugUnitTest --no-daemon
```

Android JVM 测试文件（当前 `@Test` 计数）：`GlassDesignTokensTest.kt`（5）、`GlassRuntimeResourcesTest.kt`（6）、`GlassFrameworkEvolutionTest.kt`（7，含 golden bundle/manifest/SVG 向量比对与灰度/水位/验签测试）位于 `:glass-design`；`GlassCoreBridgeNativeTest.kt`（1）位于 `:glass-core-ffi`（合计 19 个 `@Test`；最终通过结果以 CI 运行日志为准，文档不把某次未跑完的数量当成 CI 已验证事实）。

#### 4. Android 端验收清单
- 在真机/模拟器确认 `GlassCoreBridge.version()` 与 `GlassGeneratedTokens.VERSION` 均为 `"0.15.0"` 且 native 库加载正常（非 Preview fallback）。
- 在 API 33+ 设备验证 Backdrop AGSL 折射与晶莹底栏、正圆按钮；在 API 31–32 验证模糊+涂层，在 API 26–30 验证实色回退。
- 在 Gallery「框架演示」页验证：`GlassFrameworkApp` 尾 lambda 内容与底栏/底部附属 `bottomAccessory` 不互相遮挡、`rememberGlassBarMinimization` 滚动收放、`GlassCommandPalette`（页面内 Ctrl+K 与按钮打开、方向键/Enter/Esc）、`GlassNavigationStack` `BackHandler` 返回、宽屏/窄屏自适应分栏；Appearance 页验证“恢复跟随资源默认”强调色。
- 验证设置资源包授权（`GlassRuntimeResourcesSetting`）在 `Disabled` 时立即撤销远程样式，网络更新仅允许 https/回环 http 且手动重定向受控；开启系统动画倍率 0 / 高对比时降级生效。
