# 变更记录

本文件格式参照 [Keep a Changelog](https://keepachangelog.com/zh-CN/1.1.0/)，版本号遵循 [语义化版本](https://semver.org/lang/zh-CN/)。

规则：新增 prop / 组件 = minor；改 props 形状、删组件、改 DOM 或键盘契约、改贴图尺寸 = major；CSS 变量改名先加别名再删。

## [Unreleased]

> **版本状态**：当前分支 `feat/framework-evolution` 尚未打新 tag，`glass-core` / `glass-ffi` / `glass-design` 包版本仍为 `0.15.0`（`glass-design-host` 为 `0.9.0`）。按上方 semver 规则，本次包含大量新增组件与可选 prop（minor 级）以及部分 props 类型与键盘/DOM 契约调整，发布时必须相应递增 `Cargo.toml` 等清单版本号并打新 tag，不能继续以 `0.15.0` 或旧 tag `v0.8.2` 分发。

本阶段对标 **SwiftUI 27 / macOS 27 Golden Gate** 的视觉、交互与开发体验（少量参数、直接声明、默认即美），并把 **Runtime Resources 签名打包、Ed25519 验签、HTTP manifest 拉取、持久化与熔断回滚** 做成三端统一、可离线闭环的真实能力。

### Added

- **Windows 声明式框架壳与 SwiftUI 27 组件族**（均从 `glass_design::prelude` 导出）：
  - `GlassFrameworkApp`（0 必填配置，`title`/`subtitle` 响应式可选）：自包含幂等 `install()`、Theme/OverlayHost/RuntimeResources/语言上下文与 `#wallpaper` 兜底，顶栏全窗宽悬浮并遵守 `<AppShell>` 直属 `<Toolbar>`、`<ToolbarTitle>` 包在 `<ToolbarLead>` 内的 DOM 契约；`<768px` 窄屏侧栏自动收为遮罩抽屉（遮罩点击 / Esc 关闭）；`bottom_bar` 槽自动测量高度并下发 `--gd-bottom-bar-space` 避免遮挡内容。
  - `GlassScreen`（`l-glass-screen`）、`GlassSettingsGroup`（实色 `Card` 分组防玻璃叠玻璃，响应式 `title`）、`GlassErrorState`（0 必填）、`GlassLoadable`（`GlassLoadableState::{Loading, Empty, Error, Ready}`；`T: Clone + 'static`、闭包不要求 `Send + Sync`，支持 `Rc` 数据）。
  - `GlassNavigationStack`（1 必填 `path: RwSignal<Vec<GlassNavEntry>>`，按栈顶真实切换 `render(entry)` 目的页，省略时回落根 `children`；默认返回 pop `path` 或调 `on_pop`，支持 `Alt+Left`）、`GlassNavigationSplitView`（1 必填 `detail`，按组件自身宽度 `<720` / `720–1100` / `≥1100` 自适应窄/中/宽栏与抽屉，省略 `sidebar_open` 时内部自持开关）、`GlassInspector`（`is_presented` + `inspector` 槽的右侧检查器）。
  - `GlassTabBar`（2 必填 `items` + `selected: RwSignal<String>`，省略 `on_select` 时点击与 `ArrowLeft/Right`、`Home/End` 直接更新 `selected`；`auto_minimize` 下滚最小化、上滚或触顶/底恢复，reduced-motion 下去动画但保留功能；纯圆 prominent 按钮 44×44 `50%`）、`GlassBottomBar`（0 必填配置 + 可选 `accessory` 悬浮附属槽）、`GlassToolbarActions`（1 必填 `primary` 常驻，`overflow` 实测宽度贪心收进 `Menu`“更多”浮层）。
  - `GlassCommandPalette`（1 必填配置 `actions`；`<Portal>` 挂 `body` 并接入 `OverlayHost` 浮层栈；内建全局 `Ctrl+K`/`⌘K`（`global_hotkey` 可关）、`ArrowUp/Down` 环绕、`Enter` 执行、`Esc` 关闭、焦点归还与实例唯一 DOM id）、`GlassFormValidator` + `GlassFormValidatorExt`（`RwSignal<GlassFormValidator>` 响应式扩展）+ `GlassValidatedField`（对接 `FormField::error`）、`ConcentricShape`（`--gd-concentric-r` 被子元素 CSS 真实消费）、`ScrollEdgeEffect`（`Soft`/`Hard`/`Automatic` 区分，组件内部监听滚动显隐并带模糊 veil）、`GlassSurface` / `GlassEffectContainer` / `GlassUnion`（材质原语，见 Changed）。
  - `RuntimeResourcesSetting` 组件（更新策略三档、通道、manifest URL 输入与保存/检查/确认应用/回滚/恢复内置）。
- **Windows 画廊与模板 dogfood**：画廊新增「框架 / SwiftUI 27」分区，支持 `#framework` 直达并兼容 `#swiftui27` / `#framework27`，页内含真实“最少声明代码对照”；`template/ui/src/lib.rs` 已改用 `GlassFrameworkApp` + `GlassScreen` + `GlassSettingsGroup` + `GlassBottomBar`/`GlassTabBar` 声明式写法。
- **Android 声明式框架与 SwiftUI 27 组件**：
  - `GlassFrameworkApp` 在 `content` 之前新增全部带默认值的参数：`bottomAccessory`（悬浮在底部胶囊上方同步缩放）、`bottomMinimization`、`toolbarActions`、`scrollState`（驱动底部 `GlassScrollEdgeEffect` 显隐）、`trustedEd25519Keys: Map<String, String>`、`manifestUrl: String?`；`content` 保持最后一个参数（尾 lambda 签名 `BoxScope.(PaddingValues) -> Unit`）。
  - `rememberGlassBarMinimization`（`LazyListState` 与 `ScrollState` 两个重载，下滚收、上滚/近顶/到底恢复）、`GlassToolbarActions` + `GlassToolbarAction`（`pinned` 或 `priority == High` 常驻，其余按可用宽度收入 More 菜单；内部分区函数为 `internal`）、`GlassNavigationStack`（`path` + `onPop` + `(current: GlassNavEntry?) -> Unit` 内容闭包，内建 `BackHandler` 调 `onPop`）、`GlassNavigationSplitView`（按最大宽度 `<720dp` / `720–1080dp` / `≥1080dp` 自适应）、`GlassInspector(isPresented:...)` 右侧抽屉面板（与 `main` 的页签式 `GlassInspector(title:tabs:...)` 并存重载）、`GlassCommandPalette`（原生 `Dialog` 窗口级浮层、上下键/Enter/Esc 键盘处理与中英本地化默认文案；组件本身不内建全局 Ctrl+K）、`GlassLoadable(state)` / `GlassErrorState()`、`GlassSettingsGroup`、`GlassRuntimeResourcesSetting`（manifest URL 输入、检查/待安装确认、回滚与三档授权/通道切换）。
  - `Modifier.glassEffectPrimitive` 真委托 Backdrop `glassSurface` 管线（`computeGlassCoatingAlpha` 将涂层 alpha 夹在 `0.16–0.38`，随 `glassIntensity` 与 `coating` 联动）；Gallery 新增 `GalleryPage.Framework`（「框架演示 / Framework Dogfood」，`FrameworkDogfoodScreen.kt`，Ctrl+K 为该演示页 `onPreviewKeyEvent` 接线），Appearance 页新增「跟随资源默认」强调色恢复入口。
- **macOS 原生 SwiftUI 27 组件与材质**：
  - `GlassFrameworkApp`（窗口根 View，放在业务 `WindowGroup` 中使用；省略 `columnVisibility` 时用内部 `@State` 默认，或传外部 `Binding`；可省略 `toolbar:`，通过自定义 `GlassEmptyToolbarContent` 返回 0×0 `ToolbarItem` 规避 SwiftUI `ToolbarContentBuilder` 无零参 `buildBlock` 的限制）、`GlassScreen`（880pt 阅读宽度 + `.glassScrollEdgeStyle`）、`GlassSettingsGroup`（hairline 分组卡 + 26+ `containerShape`）。
  - `GlassNavigationStack`（真封装原生 `NavigationStack(path:)` + `navigationDestination(for:)`，提供带 `destination` 与仅根 `content` 两组便利 init）、`GlassNavigationSplitView`（2/3 栏原生 `NavigationSplitView`）、`GlassInspectorShell`（原生 `.inspector(isPresented:)` 封装）及别名 `GlassNativeInspector`。
  - `GlassTabBar`（`GlassEffectGroup` 内独立原生玻璃选中胶囊 `.glassEffect` + `.glassEffectID` + `.glassEffectTransition(.matchedGeometry)`，26+ 不再外层玻璃叠内层玻璃；←/→ 方向键选择）、`GlassCommandPalette`（原生 `.sheet` + `@FocusState` + 方向键/回车/Esc + `ScrollViewReader.scrollTo` + 中英默认文案）及推荐 modifier `.glassCommandPalette(isPresented:actions:...)`（`shortcut` 默认 `⌘K`、传 `nil` 可关）和 Scene 级 `GlassCommandPaletteCommands`。
  - `GlassCollapsibleCapsule` 统一 struct 同时提供 `main` 旧 `init(isExpanded:collapsedSize:...icon:expandedContent:)`（逐字保留标签/默认值）与新槽位 `init(isExpanded:height:expandedMinWidth:interactive:collapsed:expanded:)`（`reduceMotion` 降级、Esc 收起、焦点归还）。
  - `GlassFormValidator` 改为 `@MainActor @Observable` 类（错误字典变更触发 SwiftUI 刷新）；`GlassToolbarGroup` / `GlassToolbarSpacer` 原生封装 `ToolbarSpacer` / `sharedBackgroundVisibility`（不自绘覆盖工具栏背景；`highPriority` 参数保留，`ToolbarContent.visibilityPriority` 在 macOS 26.x SDK 接口中不存在，故仅在 `Package.swift` 检测为 macOS 27+ SDK 时以 `GLASS_SDK_HAS_VISIBILITY_PRIORITY` 宏并在 `if #available(macOS 27.0, *)` 下调用）。
  - 原生按钮样式桥接 `View.glassButtonStyle(prominent: Bool = false)`（26+ 未开 Reduce Transparency 时用 `.glassProminent`/`.glass`，其余回落库内胶囊样式）与 `GlassButton` 原生玻璃分支（`GlassButtonVariant.primary` 与既有 `.glass` case 在 26+ 且未开 Reduce Transparency 时走 `.glassProminent`/`.glass`）。
  - 同心圆角 API：`GlassConcentricShape`、`GlassConcentricBackground`（26+ `ConcentricRectangle`）与 `.glassUnion(id:namespace:)`（26+ 原生 `.glassEffectUnion`）。
- **无障碍四件套 + Show Borders**：Reduce Transparency（`accessibilityReduceTransparency` / `prefers-reduced-transparency` / 系统降透明）、Increase Contrast（macOS `colorSchemeContrast`、Android API 34+ `UiModeManager.contrast` 等、Windows `prefers-contrast`）、Reduce Motion（macOS `accessibilityReduceMotion`、Windows `prefers-reduced-motion` 与 `GlassSurface` 指针微光门控、Android 系统动画倍率 ContentObserver 实时监听并与降透明职责拆开），以及 macOS **Show Borders**（`accessibilityShowBorders` 在 `glassSurface` 各分支与 `glassButtonStyle`/`GlassButton` 开启时加清晰描边；该环境值声明为 macOS 11.0 起可用，Xcode 26 SDK 下可安全读取）。
- **Runtime Resource 签名打包器与跨端清单协议**（`scripts/build-resource-bundle.mjs`）：
  - Ed25519 签名 bundle（canonical payload SHA-256 + `signature_alg: "ed25519"`）与签名 manifest（固定 13 行 `key=value\n` canonical 载荷、严格转义 `\` `\n` `\r` `=`、非空 `key_id`）；支持 `--channel`、`--rollout`、`--min-sdk`/`--max-sdk`、`--bundle-id`、`--key-id`、`--version`、`--expires-in-days`（默认 30 天）/`--expires-at`/`--no-expiry`、`--published-at`、`--overrides`、`--out-dir`（默认 `dist/runtime-resources`）、`--private-key`（或环境变量 `GLASS_BUNDLE_ED25519_PRIVATE_KEY_PEM`）。
  - 默认 fail-closed 不签名即拒绝写盘（非零退出）；`--allow-unsigned` 仅供开发期生成 `alg="none"` 包并打醒目 WARNING；`--check` 纯内存自检（golden 向量 + 临时 Ed25519 密钥往返验签，不写任何文件）与 `--help`/`-h` 立即退出 0；未知参数非零退出；写盘使用临时文件 + 原子 rename，`stable` 额外写兼容 `manifest.json`。
- **跨端真实 HTTP manifest 拉取与离线闭环**：三端均实现从显式 `manifest_url` 下载签名 manifest → Ed25519 验签与策略检查 → 下载 `bundle_file` → 先核对**原始文件字节** SHA-256 == `bundle_file_sha256`（Windows 改用 `array_buffer()` 原始字节，不再 `text()` 重编码）→ 再验 bundle canonical SHA-256 与签名并激活；`NotifyOnly` 只停放 `pendingManifest` 待用户在设置卡确认（`explicit_user_approval`），`AutoApplyCompatible` 在全部校验通过后自动应用。网络仅放行 `https://` 或回环 `http://127.0.0.1`/`http://localhost`，且检查最终响应 URL（防 302 跳明文远程 HTTP）与字节上限（manifest 64 KiB、bundle 2 MiB）；Android 网络与解码切在 `Dispatchers.IO` 并手动处理有限次重定向，macOS `URLSession` 配置 15s/30s 超时。
- **测试真源与视觉门禁落地**：
  - `spec/runtime-bundle-golden.json`（canonical/SHA-256/修正后的浮点期望值/UTF-8 非 ASCII 字节序排序）、`spec/runtime-manifest-golden.json`（含测试专用密钥对、13 行 `expected_canonical_payload` 与 `expected_signature`）与 `spec/svg-safety-vectors.json`（24 valid / 78 invalid）已接入 Rust、Kotlin、Swift 与 Node 测试/自检；自定义 SVG 三端解析器语法收敛为 6 种标签（`path`/`circle`/`rect`/`line`/`polyline`/`polygon`）交集与裸 `d` 规则。
  - 新增 `scripts/verify-visual-web.mjs`：零第三方 npm 依赖，真编 WASM 到系统临时目录并用无头 Chrome CDP 跑 45 项断言（含全局通透度分场景曲线、通透度滑块交互与两端 WCAG、四弧水滴统一轮廓与 1:1 纯圆几何命中、上下贯穿无重复顶距结构、镜片外涂层透明与右键菜单镜片挂载等新增检查）（含侧栏开关在侧栏右上角几何检查、红绿灯三灯在位与满幅微凹渐变检查、底栏与附属条居中不越界检查；材质/纯圆/防叠玻璃/玻璃主文本 WCAG ≥4.5:1/顶栏对齐/横向溢出/TabBar 键盘与自更新/导航栈 push-pop/Ctrl+K 命令面板/滚动最小化/ScrollEdgeEffect/零重复 id/零未捕获异常 + 5 张像素基线对比）。Windows Chrome 基线入库在 `tests/visual-baselines/windows/`（5 张，生成自 CI `windows-latest` 规范环境，Chrome 固定 `--disable-gpu` / `--disable-lcd-text` / `--force-color-profile=srgb`）。
  - CI（`.github/workflows/ci.yml`）新增 `windows-web` job（`windows-latest` 上 `cargo check -p glass-design-host`、`-p glass-design-app`、按 `Cargo.lock` 安装匹配 `wasm-bindgen-cli` 并运行 `node scripts/verify-visual-web.mjs --platform=windows --keep-artifacts --artifacts-dir=tests/visual-artifacts`，`if: always()` 上传 `windows-web-visual-<run_id>` 产物供核对与刷新基线）；`glass-design` job 新增 `build-resource-bundle.mjs --check`、`visual-regression.mjs --verify-self` 与 UniFFI Kotlin 绑定重生成零 diff 校验；`macos-swift` job 在 `macos-26-intel` runner（Xcode 26.6 / macOS 26.5 SDK，避开 `macos-latest` arm64 池 15 分钟排队超时取消）上运行 `build-macos-ffi.sh --debug --host-only --no-xcframework`（含 SwiftPM 测试）、`GlassCore.swift` 零 diff 校验与 `swift build --product GlassDesign`；`android-kotlin` job 构建 host `libglass_ffi.so` 并通过 `GLASS_FFI_LIBRARY_DIR` 让 JVM 单测经 JNA 走真实 Rust FFI（`GlassCoreBridgeNativeTest` 断言 `isNativeAvailable == true`），执行 `:glass-core-ffi:testDebugUnitTest :glass-design:testDebugUnitTest :glass-gallery:assembleDebug :glass-design:assembleRelease`。
  - 补齐 Gradle wrapper（Gradle 8.14.3）与 `glass-gallery/proguard-rules.pro`；Swift 测试扩展到 37 个 `test*` 方法（含 `GlassResourceGoldenTests.swift` 与挂载公开 View 的 `GlassViewSmokeTests.swift` `NSHostingView` 冒烟测试）。

### Changed

- **视觉材质与 SwiftUI 27 Golden Gate 对齐**：三端主材质组件统一「加深外缘收边（darkened edge）+ 明亮镜面高光 + 背景漫射 + 低涂层通透」并统一防叠玻璃守卫（No Glass-on-Glass）：Windows `GlassSurface` 走真实 CSS 模糊/涂层/高光暗边令牌管线，嵌套通过 CSS 后代选择器 `.g-glass-surface .g-glass-surface` 精确降级为无 `backdrop-filter` 薄涂层（避免 Leptos context 在同 Owner 兄弟间泄漏），暗色对比度实测浅色 `9.23–13.63:1`、暗色 `6.77–13.14:1`（另修附属条 11px 辅助标签改用 `--text-secondary` 类 `.fw-sub-secondary`）；macOS `glassSurface` 在 macOS 26+ 走原生 `.glassEffect`（**在 macOS 27 系统上原生材质自动响应系统级「超通透↔完全着色」滑块与边缘/扩散精修**），macOS 14–15 Material 回退随 `glassIntensity` 联动涂层，防叠守卫统一读写 `\.isInsideGlassSurface`；Android `glassSurface` 涂层 alpha 随 `glassIntensity`/`coating` 联动。
- **选择器与形变过渡**：macOS `GlassSegmented`/`GlassTabs`/`GlassNavDock`/`GlassTabBar` 等选中胶囊移入 `GlassEffectGroup` 并接入 `glassEffectID`/`glassEffectTransition`；移除 `GlassExpandCard` 静态卡上误挂的形变 ID。同心圆角在 macOS 26+ 接入 `containerShape` + `ConcentricRectangle`。
- **Runtime Resources 客户端核心安全与状态机**（Rust `crates/glass-core/src/runtime_resources.rs` 新增 `ed25519` 模块支撑，Kotlin/Swift 原生镜像对齐）：
  - 默认 `consent = Disabled`（不联网、不用远程包）；bundle 只携带 `key_id` 不携带公钥，只认宿主预注册的可信 Ed25519 公钥（`Ed25519KeyRing`）；先严格 JSON 解析（拒重复键、限深度、限大小）与 SHA-256/签名验证再采信元数据；无 verifier/未注册 key 默认拒绝（`signature_required`）；HTTP manifest 强制 `signature_alg == "ed25519"`。
  - 自研零依赖 Ed25519（RFC 8032 测试向量、`S < L` 规范标量编码拒绝可塑性、公钥 `y < p` 规范编码、小阶点 A/R 拒绝、`[8]` 余因子校验）；macOS 用 CryptoKit；Android JCA `Ed25519` 优先、JCA 抛异常时回退 UniFFI Rust `verifyEd25519Raw` 直接静态调用（删除反射 hack）。
  - 严格 SemVer 2.0（数值段 `0..=2147483647`、无前导零、合法 prerelease/build 段）与 `min_sdk_version <= sdk <= max_sdk_version`；`high_water_version` 防降级；`version_replay` 防同版本不同内容重放（同 sha 幂等忽略 ASCII 大小写且不覆盖 `previous` 回滚槽）；`published_at <= now + 300s`（`published_in_future`）与 `published_at` 单调水位（`published_at_rollback`）；manifest `last_manifest_generated_at` 单调防冻结（同值仅当前 active 同 sha 幂等放行），且**只在 bundle 下载并验签激活成功后才推进与持久化**（防高 `generated_at` 包 404 永久锁死后续更新）。
  - 灰度分桶 manifest 阶段以 `bundle_file` 为 key，安装 ID 默认首启生成随机 UUID v4 并持久化（Windows `localStorage["gd.install_id.v1"]`、Android SharedPreferences `"installId"`、macOS `UserDefaults`），替代固定 `"local"` 全员同桶缺陷。状态导入时高水位/`published_at`/manifest 水位按 `max` 单调合并。
- **热更边界收敛为真实生效项**（纠正“20 项光学全热更”的旧夸大说法）：
  - 实际生效：亮暗分开的语义色 `light_color_overrides`/`dark_color_overrides`（Windows 输出到独立 `<style id="gd-runtime-resources">` 样式表而非写 `<html>` 行内样式，避免盖掉暗色 CSS 规则；`Theme` 同步清理冲突行内令牌）、合法 hex `accent_default`（Windows 派生整套 accent 变量，macOS 在用户未 `setAccentHex` 自定义时应用并支持恢复）、CSS 实际 `var()` 消费的参数变量（`--text-primary..4`/`--text-glass-*`、`--glass-blur-k`、`--lg-vibrancy`、`--lg-coating`、`--lg-stroke-alpha`、`--lg-bloom`、`--hl-bottom`、`--lg-dark-alpha`、`--m-chrome/panel/dock/popover/sheet-blur`、`--m-chrome-sat` 等）、白名单校验的 `css_var_overrides`（**仅 Windows/Web 消费**，Android/macOS 忽略该字段）以及自定义 SVG 图标覆盖（Windows `Icon`、Android `GlassIcon`、macOS `GlassIcon` 均实时消费 `custom_icons`，解析失败回退内置图标）。
  - 不承诺热更：Windows 预烘 SVG 位移/高光贴图几何本身（`glass-defs.svg` 构建期 `include_str!` 内嵌且 `feImage` 不能拉伸）；macOS 原生 `.glassEffect` 的折射/模糊物理参数（由系统与 27 用户滑块接管，`optics_overrides` 主要作用于自定义光学舞台 `GlassOpticsStageSurface` 与 14–15 Material 涂层叠加）；Android 复杂 Custom Tab/Dock 光学路径中未接入的参数。
- **持久化与熔断三端落地**：Windows 完整持久化到 `localStorage`，`set_consent(Disabled)` 调核心 `disable_and_clear()` 立即移除 `<style id="gd-runtime-resources">` 与 runtime accent 恢复内置，冷启动未注册 key 不盲目激活未验签包，注册 `add_trusted_ed25519_key` 后自动重新验签恢复；Android 用 SharedPreferences `.apply()` 持久化并在冷启动/延迟恢复时不擦除磁盘 active/previous、不被后续禁用反覆盖，`rollback()` 无 previous 时保留 active，恢复内置走 `resetToEmbedded()`，`GlassTheme` 随资源 revision 即时重组色板/材质参数，并内建激活后 staging 健康窗口（关键颜色对比检查失败立即 `failActiveBundleImmediate()` 回滚，8 秒存活后 `confirmActiveBundle()` 确认）；macOS 默认开启 `persistenceKey`（`UserDefaults`，传 `nil` 可关），`exportStateJSON` 含 `previous_bundle_json` 与水位，`addTrustedEd25519Key` 自动从持久化快照验签恢复 active 与 previous（坏 previous 单独丢弃不影响合法 active），`GlassThemeRoot` 统一注入 `glassResources` 并监听 `revision` 自动调用 `theme.applyRuntimeBundle`，用户手动 `setOptics` 覆盖独立分层不被 bundle 冲掉；`reportRenderFailure`/`report_render_failure` 熔断 API（默认连续 3 次触发回滚并隔离版本）在 Rust/FFI、Windows、Android、macOS 均可用。
- **UniFFI 导出与绑定同步**：`glass-ffi` 导出规模更新为 **16 个 Enum / 41 个 Record / 3 个 Mutex Object（`FfiVarHeights`、`FfiOverlayStack`、`FfiResourceManager`）/ 88 个自由函数**（另有 49 个对象方法）；Kotlin `glass_ffi.kt` 与 Swift `GlassCore.swift` 由 UniFFI 0.28.3 `--no-format` 重新生成（`build-macos-ffi.sh` 固定 `--no-format` 防 runner 预装 `swiftformat` 产生 diff），Android Release 构建不再依赖 `--skip-bindgen` 跳过绑定同步（该脚本选项仅保留为本地手动开关）。`glass-core` 扩展至 17 个模块（新增 `ed25519`、`runtime_resources`）。

### Fixed

- **持久化快照导入水位倒退与回滚污染**：修复幂等同 sha 包覆盖 `previous`、导入快照降低高水位/`published_at`/manifest `generated_at`、以及高 `generated_at` 候选 bundle 下载失败（如 404）却提前推进 manifest 水位导致后续正常更新被冻结的问题。
- **灰度固定分桶缺陷**：修复 `install_id` 固定为 `"local"` 导致同一百分比灰度要么全量命中要么全量不命中的问题（未显式传 ID 或传空/`"local"` 时解析为持久随机 UUID v4）。
- **Windows 远程包下载重编码损坏**：改用 `array_buffer()` 原始字节计算 `bundle_file_sha256`（原先 `text()` 重编码可能改变字节序列），并补最终响应 URL 协议检查防 302 降级到明文 HTTP。
- **macOS `GlassTheme` / Gallery 资源链路脱节**：统一 `GlassFrameworkApp` 与 Gallery 走 `GlassThemeRoot` 共享 `glassResources` 与自动 `applyRuntimeBundle` 同步；设置卡关闭授权立即撤销远程覆盖；`GlassFormValidator` 改为 `@Observable` 修复修改错误后界面不刷新。
- **macOS 编译兼容**：不再直接引用仅 Xcode 27 SDK 才有的符号（`EmptyView: ToolbarContent`、`toolbarMinimizationBehavior`、`ToolbarOverflowMenu`、`topBarPinnedTrailing` 等），改用 Xcode 26（macOS 26 SDK）可编译且部署目标仍为 macOS 14.0+ 的实现；空 toolbar 不再写编译不过的 `toolbar: {}`；恢复 `GlassCollapsibleCapsule` 旧 init 保护 `main` 兼容（同时保留 `main` 全部 152 个公开 nominal 类型名与公开函数名 0 缺失）。
- **Tauri 桌面壳干净克隆编译失败**：补齐 `应用/src-tauri/icons/icon.ico` 与 `template/src-tauri/icons/icon.ico` 多尺寸默认应用图标（`tauri.conf.json` 的 `bundle.icon` 为空时 `tauri-build` 默认查找该路径），干净检出可直接 `cargo check -p glass-design-host -p glass-design-app`。
- **`RuntimeResources` 深层 `use_or_provide()` 分裂脑**：业务未在根组件提供 `RuntimeResources` context 时（例如直接 `mount_to_body`），设置卡会在自身子 owner 上创建私有实例，导致同级侧栏 `<Icon>` 订阅不到热更。现改为未找到上下文时统一使用挂在独立长寿 root `Owner` 上的进程内共享兜底实例，`<Icon>` 同步改走 `use_or_provide()`（生成器 `gen-icons.mjs` 已同步，XSS 消毒与订阅幂等一致）。
- **侧栏开关几何与 Gallery 红绿灯**：`--chrome-end` 账本按 `:has()` 自动判断 `.l-chrome` 内是否存在红绿灯（无红绿灯时宽度与间距归零），展开时展开收起胶囊精确停在侧栏右上角（右距 16px）、标题组对齐侧栏右侧内容列起点；Gallery 经典壳与框架演示壳恢复渲染 `TrafficLights`，三灯打光改为从外缘 100% 连续过渡、与按钮本色融合的微内凹径向渐变（无内圈阴影环、无黑阴影、无外圈描边）。
- **打包器与 CSS 覆写一致性**：修复打包器把整套基础色板（含默认 `accent=#0a84ff` 及蓝色 hover/soft/ring）与显式 `accent_default` 混入导致 `--accent` 被基础蓝覆盖的问题；`accent_default` 现同步到亮暗 `accent` 覆写（显式分模式覆写优先）并校验 `#RRGGBB`；核心 `to_css_override_stylesheet` 对每个选择器内变量去重（后值覆盖、不重复出行）。
- **Manifest 同秒发布误拒**：`generated_at == last` 不再要求与 active 同 sha（同秒合法签发的新版本热修复会被误拒 `manifest_stale_generated_at`）；统一仅拒绝严格更旧的 `generated_at < last`（防旧清单重放），同版本不同 sha 仍由 `version_replay` / `high_water` 拦截。
- **视觉回归假绿与脚本健壮性**：`scripts/visual-regression.mjs` 支持 `--channel-tolerance`（0–255），0 张基线或实际图判失败 `exit 1`（更新基线时 0 图也拒绝写），`decodePng`/`diffImages`/`buildDiffHeatmapPng` 可安全 import 被 `verify-visual-web.mjs` 复用，CI 增加 `--verify-self` 自检。
- **host 桌面截屏残留风险**（`glass-design-host` 0.9.0 分支内收口）：`install()`/`install_with()` 不再设置 `WDA_EXCLUDEFROMCAPTURE`（现为安全空操作），`capture_backdrop` 命令保留签名但始终返回禁用错误提示，统一使用内置合成渐变 `#wallpaper`，避免驱动黑屏并保证系统截图/录屏/远程桌面/任务栏预览正常。

### Breaking / Compatibility notes

- **相对 `main` 的公开 API 保留情况**：
  - Windows 未删除任何 `main` 公开组件或 `prelude` 导出（当前 `prelude` 共导出 **138 个公开 `#[component]`**，`main` 的 119 个全部在列；`main` 公开类型与命令式 `toast`/`toast_with` 均保留）。
  - macOS `main` 的公开 nominal 类型名与公开函数名全部保留（0 缺失），`GlassCollapsibleCapsule` 旧签名 init 原样保留；`main` 已有的内嵌属性面板 `GlassInspector<Content>`（`GlassOverlays.swift`）继续保留。
  - Android `GlassFrameworkApp.content` 保持最后一个参数（尾 lambda 可用），`GlassOpticsRegistry` 新字段 `tiers` 追加在参数列表末尾（原 7 个构造参数顺序与默认值不变）。
- **Props 类型收紧（影响直接构造 Props struct 的代码，不影响 `view!` 标签写法）**：Windows `ToolbarTitle.title`/`subtitle`、`NavPair.back_label`/`forward_label`、`CollapsibleCapsule.toggle_label` 由 `String` 改为 `MaybeProp<String>`。`view!` 中传 `"文字"`/`String`/`RwSignal` 因 `#[prop(into)]` 正常编译；但手写字面量构造 `ToolbarTitleProps { title: ..., .. }` 的代码需改为 `title: Some("...".into()).into()`（或 `MaybeProp::from(...)`），读取该 props 字段处也需按 `MaybeProp` 处理。`CollapsibleCapsule` 另新增可选 `collapse_label: MaybeProp<String>`。
- **未发布分支早期中间提交的 props 变化（从未打 tag，但基于早期 commit 开发需适配）**：
  - Windows `GlassNavigationStack.path` 由 `ReadSignal<Vec<GlassNavEntry>>` 改为 `RwSignal<Vec<GlassNavEntry>>`，`on_pop` 变为可选并新增可选 `render` 闭包；`GlassTabBar.selected` 由 `Signal<String>` 改为 `RwSignal<String>`，`on_select` 变为可选；`GlassCommandPalette` 的 `open`/`on_close`/`on_execute` 变为带默认值的可选 props，并新增 `on_open_change` 与 `global_hotkey`；`GlassNavigationSplitView.sidebar_open` 由带默认 `Signal<bool>` 改为 `Option<Signal<bool>>` 并新增 `on_sidebar_open_change`；`GlassLoadable` 去掉 `Send + Sync` 约束，`state` 为 `Signal<GlassLoadableState<T>, LocalStorage>`。
- **跨端同名/异名如实约定**：
  - macOS 原生 `.inspector` 右侧检查器壳公开名为 **`GlassInspectorShell` / `GlassNativeInspector`**，不命名为 `GlassInspector`：Swift 不能可靠按泛型元数重载同名 nominal struct，且需保护 `main` 的 `GlassInspector<Content>` 编译兼容。Windows 对应组件叫 `GlassInspector`（`GlassTabBar` 选为 2 必填）；Android 有两个 `GlassInspector` 重载（新右侧抽屉 `GlassInspector(isPresented:...)` 与旧页签面板 `GlassInspector(title:tabs:...)`）。
  - macOS 合组原语公开类型是 `GlassEffectGroup`（内部在 26+ 封装 Apple 原生 `GlassEffectContainer`，macOS 上 `GlassEffectContainer` 本身指 SwiftUI 系统类型）；合组修饰器为 `View.glassUnion(id:...)`，没有 `GlassUnion` struct。macOS 也没有独立的 `GlassBottomBar` 类型或内建 `autoMinimize` 监听（`GlassTabBar` 接受 `minimized: Bool` 手动驱动）。
- **兼容性提示（不在代码库改动中处理）**：macOS `GlassAppShell` 省略 `columnVisibility` 的便利 init 默认使用 `.constant(.all)`（外部不驱动时侧栏开关不会改状态），需要内部自持开关请使用 `GlassFrameworkApp` 或显式传 `Binding`。
- **安全与部署边界**：
  - Rust 核心 `ResourceManager.allow_unsigned_for_testing`（公开字段，默认 `false`）与 Android `GlassResourceManager.allowUnsignedForTesting`（公开 `var`，默认 `false`）仅供隔离单测开启，**生产严禁开启**；UniFFI `FfiResourceManager` 不暴露该开关（固定 fail-closed）。`HmacVerifier` / `hmacSecret` 对称验签仍保留供本地/测试兼容，HTTP manifest 拉取强制 Ed25519；**不要在生产客户端分发 HMAC 对称密钥**，否则任何拿到应用二进制的人都可伪造更新包。
  - 本地持久化状态快照格式各端自持（例如 Android 用 `last_manifest_generated_at_epoch_s`、macOS 用 `last_manifest_generated_at`），不要求跨平台互导；跨平台字节级一致保证仅针对 bundle canonical payload/SHA-256 与 manifest 13 行 canonical payload/Ed25519 签名（由 golden 向量锁定）。
  - 自动熔断触发范围：Android `GlassTheme` 已内建资源 staging 颜色健康检查与自动确认/回滚；Windows 与 macOS 提供 `report_render_failure` / `reportRenderFailure` 状态机 API 供宿主健康探针/异常边界调用，**渲染管线本身尚未内建全自动异常探针**。
  - macOS 端 Swift 代码在 Windows 开发机上未编译，最终编译与测试以 GitHub `macos-26-intel` runner（macOS 26.7.3 宿主、默认 Xcode 26.6 / macOS 26.5 SDK；GitHub 另有 `xcode-27` arm64 标签）上的 CI 结果为准。

## [0.15.0] - 2026-12-07

全面重构 Windows 与 Android 端的液态玻璃晶莹光学质感、收敛背景基底、消除 Android 按压矩形印记，并补齐 AI 审美与布局强制规范：

### Added

- **AI 审美与布局规范**：新增 [`docs/09-AI审美与布局规范.md`](docs/09-AI审美与布局规范.md) 并在根 `README.md` 顶部置顶强制约束，明确上下无界（Edge-to-Edge）、胶囊化与悬浮化、同级不叠、统一连续圆角与同心圆角公式、克制基底与纯净触控及 6 项交付自检清单。
- **独立顶栏模糊条基色（`--topveil-rgb` / `--topveil-a`）**：Windows `.c-topveil` / `.c-toolbar` 与 Android `GlassTopVeil` 不再与胶囊共用高浓度玻璃灰，浅色模式仅比纯白背景微微偏灰（`#f8f9fb`），深色模式仅比纯黑背景微微偏浅（`#222226`）。

### Changed

- **跨端液态玻璃清透光学重调**：大幅降低 `spec/design-tokens.json`、`scripts/glass/glass-schema.js`、`crates/glass-core` 与三端令牌中的涂层不透明度（`coating` `0.14–0.38`）与前置模糊半径，增强边缘位移折射、棱镜微色散（`dispersion`）与立体高光描边，并重新烘焙 Windows 12 档 `glass-defs.svg` 与 `glass.css`。
- **Android 全面统一为 Aria 底栏同款晶莹 AGSL 材质**：`Modifier.glassSurface` 底层统一路由至 `GlassCrystalEffects` 的 `Modifier.liquidGlass`（超低模糊 `2–5dp` + 7 带色散透镜 + API 33+ `BLOOM_STROKE_DUAL_AGSL` 重力双峰高光描边），同步对齐 `GlassFloatingCapsule`、`GlassSegmented` 与 `TunerScreen` 调参舞台。
- **Android 纯净触控反馈**：在 `GlassTheme` 内层全局注入无波纹 `NoOpIndication`，彻底去除圆形/胶囊/列表等控件按压时的默认 Material 方形与矩形印记；大幅压低 `interactiveHighlight` 按压微光亮度并收束至真实视觉轮廓内。
- **背景基底去花哨**：收敛 Windows `--wallpaper`、侧栏 `.l-nav` 与 Android `GlassWallpaperBackground` 的强调色晕染强度，移除多色渐变光球，回归极简低饱和中性画布。

### Fixed

- **CI 跨平台令牌漂移校验修复**：修复 `scripts/build-tokens.mjs` 输出 `iconStrokeWidth`（`2.0`）时丢失小数点导致的 `git diff --exit-code` 失败问题。

## [0.14.0] - 2026-12-07

将 GlassDesign 演进为覆盖 **Windows · macOS · Android** 三端的统一跨平台设计系统，并完成 macOS SwiftUI SDK 27 适配、全端 SVG 图标重选加粗与 Windows 端顶栏均匀模糊统一：

### Added

- **权威设计规范真源与三端令牌流水线**：新增 [`spec/design-tokens.json`](spec/design-tokens.json) 与 [`scripts/build-tokens.mjs`](scripts/build-tokens.mjs)，自动同步输出至 Rust `crates/glass-core/src/generated_tokens.rs`、Swift `macos/Sources/GlassDesign/Tokens/GeneratedTokens.swift` 与 Kotlin `android/glass-design/src/main/kotlin/com/glassdesign/tokens/GeneratedTokens.kt`。
- **共享纯 Rust 核心（`crates/glass-core`）与 UniFFI 桥接（`crates/glass-ffi`）**：抽离 15 个零依赖模块（41 色表、WCAG 强调色派生、20 项玻璃光学参数与 RGBA8 位移场、Hinnant 日历、选区、虚拟窗口、浮层栈、表格/树/分页、媒体弹簧与频谱等），通过 UniFFI `0.28.3` 导出 14 Enum / 35 Record / 2 Mutex Object / 81 函数。
- **macOS 原生 SwiftUI 实现（`macos/`）**：完整 SwiftPM 工程（`GlassCoreFFI`、`GlassCore`、`GlassDesign`、`GlassDesignGallery`、`GlassDesignTests`）及 [`scripts/build-macos-ffi.sh`](scripts/build-macos-ffi.sh)，依循 macOS 27 Golden Gate 规范，在 macOS 26+ 使用原生 `.glassEffect` / `GlassEffectContainer` 并支持 macOS 14–15 Material 及无障碍对比度/透明降级。
- **Android 原生 Compose + Backdrop + Aria 晶莹光学实现（`android/`）**：多模块 Gradle 工程（`:glass-core-ffi`、`:glass-design`、`:glass-gallery`）及 [`scripts/build-android-ffi.ps1`](scripts/build-android-ffi.ps1) / `.sh`，基于 `io.github.kyant0:backdrop:1.0.6`、`io.github.kyant0:capsule:2.1.2` 与 [`GlassCrystalEffects.kt`](android/glass-design/src/main/kotlin/com/glassdesign/glass/GlassCrystalEffects.kt) 实现双层无环采样舞台 `GlassBackdropStage`、顶部悬浮液态玻璃胶囊顶栏 + 渐进模糊 `GlassTopVeil`、Aria 同款晶莹悬浮胶囊底栏 `GlassLiquidBottomTabs`（双层放大镜采样、7 带色散透镜、重力倾角双峰描边、触摸高光果冻弹性）、晶珠推拉开关/滑块、分段胶囊、48dp 触控热区、Edge-to-Edge 与自适应分栏，并在 Android 15 x86_64 模拟器实机截图验真。
- **跨平台设计文档**：新增 [`docs/06-跨平台设计规范.md`](docs/06-跨平台设计规范.md)、[`docs/07-平台适配矩阵.md`](docs/07-平台适配矩阵.md) 与 [`docs/08-FFI与构建指南.md`](docs/08-FFI与构建指南.md)。

### Changed

- **Windows 控件库迁入 `glass-core`（零破坏兼容）**：[`控件/`](控件) 将纯逻辑算法（选区、虚拟窗口、日历/时间、颜色派生、分页/表格/树、浮层锚定、媒体弹簧、滚轮路由等）委托至 `crates/glass-core`，完全保留既有公开 API、props、CSS 变量与 `data-*` 契约。
- **Windows / Web 顶栏改为单栏均匀模糊**：`.c-topveil` 由两层渐进蒙版模糊简化为与 SwiftUI 顶栏对齐的单栏均匀磨砂 + 底部发丝分隔，默认高度对齐 `--toolbar-h`（`52px`）。
- **全端 SVG 图标重选与线宽加粗**：`iconStrokeWidth` 由 `1.4` 提升至 `2.0`，macOS / Android 统一物理线宽光学补偿，修复 `images` / `media-heart-filled`、`album` / `play` / `pause` / `skip` / `list` / `folder-tree` / `puzzle` / `app-window` / `pin` 等 SVG 片段与画廊图标选用。
- **macOS 端体验对齐与 SDK 链接修复**：修复 `Package.swift` 链接期 `LC_BUILD_VERSION` SDK 版本回退问题（正确链接最新版 macOS SDK），修复侧栏选中图标反白对比度，并移除 macOS 端冗余的三档材质降级选项。

## [0.13.0] - 2026-12-04

对齐 macOS 27 / iOS 27（Golden Gate）的材质基线：玻璃基底改为中性偏灰、整体高光回收到克制量级，并补上侧栏图标着色与滚动边缘分隔。

### Changed

- **玻璃基底改为中性偏灰（`--glass-rgb`）**：浅色 `246 247 250` → `226 228 234`，深色 `20 20 24` → `58 58 63`。原值贴着纯白/纯黑，玻璃压在同色内容上会直接消失，只能靠加高光去救轮廓；现在形状由基底与背景的明度差读出，压在 `#ffffff` / `#000000` 上都读成一块略偏的灰。
- **高光整体回收（`--lg-stroke-alpha`）**：胶囊 / toast `0.28` → `0.26`、dock `0.30` → `0.28`、chrome `0.26` → `0.24`、menu `0.46` → `0.34`、panel / sheet `0.72` → `0.44` / `0.46`，全局默认 `0.72` → `0.46`。高光过重时，1px 亮带落在非整数物理像素上，每台设备栅格化结果都不同，在低像素密度屏幕上表现为一圈颗粒。
- **漫射略增（`--lg-vibrancy`）**：各面 `1.8` → `2`，对应 Golden Gate「对杂乱背景漫射更强」。
- **窗口圆角收窄（`--r-window`）**：`28px` → `22px`。macOS 27 把所有窗口统一到同一个更小的半径。
- **侧栏图标恢复强调色着色**：macOS 27 的侧边栏图标默认使用 App 强调色。未选中项取强调色与次要文字色的 62% 混合，选中项取满色，悬停提至满色；窗口失焦（`html[data-focused="0"]`）时整列退回中性灰 —— 颜色只在活跃窗口上显示。
- **滚动边缘改为「更不透明的视觉分隔」**：`.c-edgefade--top` / `--bottom` 由纯渐变改为前 `6px` 实底 + 之后淡出。纯渐变会让滚上来的文字在工具栏底下透出一半，标题与控件都读不清。
- **侧栏延伸到窗口边缘**：`.l-app > .l-nav` 去掉 `border-right`，层级改由底色明度差与内容区留白承担。

### 兼容性

- 按 minor 发：公开 props、组件、DOM 结构、键盘契约与 11 个材质尺寸档位都没变，没有 CSS 变量改名，也没有删改既有选择器（仅新增 `.c-nav__item:hover .c-nav__icon`）。宿主若通过 `glass_optics` / `localStorage` 覆盖过 `strokeAlpha` / `vibrancy`，自己的值仍然优先，不受本次默认值调整影响。
- 外观是**可见变化**：依赖旧基底色做对比度校验的宿主需要重跑一遍；玻璃由「贴白 + 高光描边」变为「偏灰 + 明度差」，明暗两套主题下整体都更深一档。

## [0.12.0] - 2026-11-26

新增四组布局/交互组件与嵌套滚动协调器，并升级液态玻璃连续圆角与外轮廓高光/细黑线光学管线。

### Added

- **`Columns` / `Column`（`ColumnTone`）**（`layout::columns`）：单页双栏/多竖直栏上下贯穿容器。在 `<Main>` 内替代 `<ScrollArea>`，各栏自带独立覆盖式滚动条，通过 `1px` 发丝线与 `Plain` / `Subtle` / `Elevated` 色阶区分。
- **`ExpandCard`**（`widgets::expand_card`、`ExpandTrigger` / `ExpandOrigin` / `ExpandSurface`）：支持自定义 `trigger` / `header` / `footer` 与可滚动主体的原位扩展玻璃信息卡，提供 `Hover` / `Click` / `Both`（悬停预览 + 点击锁定）三种触发模式与五向原位原点；`OverlayHost` 新增 `has_descendant` 以防交互子浮层时误收悬停父卡。
- **`StickyBar`**（`widgets::sticky_bar`）：吸顶长胶囊栏。平铺在页面流中，滚动至顶栏胶囊下方（默认 `56px`）时以 Q 弹动效收束为悬浮液态玻璃长胶囊，并接入 `effects.css` 降级规则。
- **`ThemeToggle`**（`widgets::theme_toggle`）与 `ThemeMode::next()` / `Theme::cycle_mode()`：单按钮按「浅色 → 深色 → 跟随系统」三态轮换主题。
- **`base::scroll_guard`**：由 `install()` 全局挂接嵌套滚轮协调器，避免外层滚动画布惯性掠过页内 `DataTable` / `CollectionView` / `TreeView` 等局部滚动区时中途截胡，触边后平滑交还外层页面；Portal 浮层仍严格保持独立滚动隔离。

### Changed

- **连续圆角双轨制与光学贴图升级**：`scripts/glass/*` 与 `build-glass.mjs` / `build-optics.mjs` 引入超椭圆连续圆角 `superellipse(1.15)`（`--lg-corner-k`，正圆/药丸/滑块拇指保留 `round`）、高光内敛（`--lg-corner-gap`）、外轮廓细黑线（`--lg-dark-width` / `--lg-dark-alpha`）与底部高光（`--hl-bottom`），高光贴图拆为 `512px` 分辨率，新增双值滑块拇指 `rthumb` 贴图；`feComposite` 改用 `operator="over"`。
- **壁纸、侧栏与表面分层**：默认 `#wallpaper` 改为随 `--accent` 联动的合成渐变；`.l-nav` 默认采用强调色氛围磨砂（支持 `html[data-nav-bg="neutral"]` 切换为中性半透）；`--surface-card` 调整为浅灰分层表面。
- **顶栏胶囊同心适配**：`.c-capsule` 内的控件统一锁定 `28px` 高度与 `--r-pill` 全圆角，剥离单件输入/下拉内层底框。

### Fixed

- **实心强调色切换按钮图标不可见**：`.c-iconbtn--on[aria-pressed="true"]` 显式保留 `--text-on-accent` 前景色，不再被普通按下态的 `var(--accent)` 覆盖。
- **双值滑块左端拇指折射色弧朝向**：`.c-rangeslider__thumb[data-side="lo"]` 将 `--thumb-arc-x` 设为 `96%`，与右侧选中轨道对称。

## [0.10.2] - 2026-11-22

### Fixed

- **深色主题下 `GlassEffectsSetting` 的下拉几乎白底白字。** 原生 `<select>` 的触发器会跟 `color-scheme: dark` 走，展开列表却由 WebView2 绘制 —— 白色面板配上从页面继承来的浅色文字，只有系统高亮的当前项看得清；`<select>` 本身和祖先链上的 computed `color-scheme` 都管不到这个弹层。组件改用库内 `Select`：浮层 `Portal` 到 `<body>`，面板和条目全部取 `--surface-*` / `--text-*` 主题令牌，不再把深色可读性交给浏览器自绘菜单。
- **`Select` 补齐键盘语义**。自绘面板没有原生 `<select>` 白送的系统级交互；现在打开后焦点落在当前选中项（没有则第一项），`↑/↓` 漫游、`Home/End` 跳转、`Enter/空格` 选中、单字符 typeahead、`Tab` 收起并把焦点还给触发器。复用 `Menu` 里已验证过的那套焦点工具（`enabled_items` / `focus_first_item` / `move_focus` / `typeahead`），改成 `pub(crate)` 共享，不在 `Select` 里复制一份。

### 兼容性

- 按补丁发：公开 props、组件与 `effects()` / `set_effects()` / `save_effects_preference()` / `restore_effects_preference()` 契约都没变；值仍由 `localStorage`（`glass-design:effects`）受控，三档文案仍随 `t()` 切语言，键盘能力是补齐而不是删减。
- 内部 DOM 变了：`.c-glass-effects-setting__select`（原生 `<select>`）随实现一起消失，外层 `<label>` 换成 `<div>`，控件是 `Select` 的 `.c-btn` 触发器 + Portal 面板。宿主若给外观页写过命中旧类的自定义样式，改挂 `.c-glass-effects-setting__control .c-select`。`Select` 的浮层走 `OverlayHost::use_or_provide()`，`bootstrap()` / `AppShell` 已提供，单独挂载会自己 provide。
- 接入手册 `docs/05-接入手册.md` §5 记录了 WebView2 这条限制：宿主自己写外观页时也别用原生 `<select>`。

## [0.10.1] - 2026-11-22

### Fixed

- **浅色主题里的局部暗色舞台，兜底玻璃面变成白块。** `effects.css` 的三条兜底（`data-gd-effects="solid"`、局部 `data-gd-solid`、系统“减少透明度”）都取 `--surface-elevated`，而这个令牌只按文档级 `data-theme` 定义。应用在浅色主题里自建暗色区域（沉浸播放、看图、演示模式：容器写 `color-scheme: dark` + 一套暗色词表）时，兜底会取到浅色值 —— 胶囊、滑块在暗底上变成白块，胶囊内的白色图标直接消失。
  `--surface-elevated` 改用 `light-dark(#ffffff, #26262a)`：自定义属性在使用处解析，跟随该元素自己的 `color-scheme`，局部暗色舞台不必再手动覆盖；前一行保留静态 `#ffffff` 作为旧引擎回退，`[data-theme="dark"]` 的覆盖不变。
  说明见 `docs/05-接入手册.md` 的“主题”一节。

## [0.10.0] - 2026-11-22

新增「玻璃效果」三档性能开关：同一套控件在低配机器上可以只留 CSS 模糊，或彻底关掉后景处理。

### Added

- **`GlassEffects` 与四个入口**。`effects()` 读当前档位、`set_effects()` 临时切档不记忆、
  `save_effects_preference()` 切档并写 localStorage、`restore_effects_preference()` 在挂载前恢复。
  档位只写 `<html data-gd-effects>`：不重建组件，也不动焦点、键盘与动画语义。
  `GlassEffects::from_value()` 本版起公开，宿主不必自己解析字符串。
- **`GlassEffectsSetting` 控件**。原生 `<select>`，不依赖浮层栈，放进「外观」页即可；
  选择即时生效，刷新后由 `bootstrap` 系列恢复。
- **`css/src/effects.css`**。把「性能优先」「局部 `data-gd-solid`」「系统减少透明度」
  「引擎不支持 `backdrop-filter`」四种情况统一压成不透明面，并隐藏顶部雾帘；
  封面的均衡器条在没有后景处理时换黑底，保住白色柱子的对比度。

### Changed

- `bootstrap()` / `bootstrap_with()` / `<GlassApp>` 在注入样式**之前**恢复上次档位：
  低配机器不会先画一帧 SVG 折射再跳档。
- 固定档的折射选择器加了 `:not([data-gd-effects="blur"], [data-gd-effects="solid"])`
  与 `:not([data-gd-solid], [data-gd-solid] *)` 门控，由 `scripts/build-glass.mjs` 生成。
- `scripts/build-css.mjs` 的合成顺序变为 `tokens → base → layout → components → optics → effects`，
  `effects.css` 必须在最后：它靠 `!important` 收口，排在 optics 之前会被逐面覆写。

### 消费方要做什么

- **不接设置项**：行为不变，默认仍是 `Auto`。
- **接设置项**：在外观页放 `<GlassEffectsSetting/>`；自定义 UI 调 `save_effects_preference()`。
- **自定义材质**：库只处理自己的 `.c-*` 面；项目自有的磨砂背景（例如侧栏）需要自己跟随
  `:root[data-gd-effects="solid"]` 降级，否则「性能优先」只生效一半。

## [0.8.3] - 2026-11-17

修一个 0.8.1 引入的回归：滑块拇指和进度条脱节。

### Fixed

- **拇指跑到填充前面，点击还会多跳一段**。0.8.1 为了修「拖拽一顿一顿」，
  把位移从 `transform` 拆到了独立的 `translate` 属性。问题在于库里本来就叠着两套定位：
  `04-slider.css` 用 `translate: calc(var(--travel) * var(--p))`（`--travel` 由 JS 量出来），
  `64-slider-leptos.css` 又用 `left: calc(... + (100% - thumb-w) * p)` 覆盖。
  后者当年能生效，纯粹是因为它的 `transform: scale()` 把前者的 `translateX` **整条盖掉**了；
  位移一旦搬到独立属性，覆盖就管不住它 —— `left` 和 `translate` 各推一次，
  拇指领先填充 `100px × p`，点一下再额外跳 `100px × Δp`。

  收口成一条公式：位移只写在 `left` 的百分比表达式里（与 `.c-slider__fill` 的
  `100% * var(--p)` 同一参照），`transform` 只留缩放；`--travel` 和
  `64-slider-leptos.css` 一并删除。

## [0.8.2] - 2026-11-17

只动打包形态，代码零变化。

### Fixed

- **模板清单污染下游的依赖解析**：`template/` 里三份 `Cargo.toml` 的
  `[package] name` 用 `{{project-name}}` 占位，不是合法包名。cargo 处理 **git 依赖**时
  会递归扫检出目录里所有名为 `Cargo.toml` 的文件（`PathSource::new_recursive`），
  不理会 `workspace.exclude` —— 于是任何人把这个仓库当 git 依赖引进来，首次拉取
  都会看到两行 `error: invalid character '{' in package name`。构建本身能过，但红字
  是真的。三份清单改名为 `Cargo.toml.liquid`：cargo 只认字面量 `Cargo.toml`，扫不到；
  cargo-generate 会把 `.liquid` 渲染掉并去掉后缀，生成出来的项目照旧。

## [0.8.1] - 2026-11-17

三处「文档写了、代码没做到」的收口，外加一个 API 缺口。全部向后兼容。

### Added

- **`base::scrollbar`**：覆盖式滚动条的驱动。`base.css` 里 `.c-scroller` / `.c-overlay-scroll` 的样式从 0.8.0 起就在，注释也写着「由 scrollbar.js 接管」—— 但那个脚本从来没被写出来，样式是死的。现在由 Rust 接管：原生宽度归零、拇指自绘、指针进入容器即浮现、可拖动、内容变高自动重算、组件卸载时摘监听与定时器。
- **`ScrollArea` / `NavColumn` 自动挂覆盖式滚动条**，使用方不用额外调用。
- **`Row` 新增 `wide` prop**：控件槽吃掉剩余宽度。滑块、输入框这类长控件放进默认槽（`flex: none`）会被压成一条。
- **`glass-design-host`：`HostOptions` / `install_with`**：可以关掉 `WDA_EXCLUDEFROMCAPTURE`。

### Fixed

- **滚动条拇指必须被精确压住才看得见**：`*:hover::-webkit-scrollbar-thumb` 在 Chromium 里只解析成「拇指自身被悬停」，指针在内容区或轨道空白处都不触发。
- **滚动条占 16px 布局宽度**：内容列被挤窄 16px，左右内边距对不上。改用覆盖式后 `offsetWidth == clientWidth`。
- **滑块拖拽一顿一顿**：`.c-slider__thumb` 的 `transform` 同时承载「按下缩放」和「拖拽位移」，那条 200ms 过渡把位移也一起缓动了 —— 拖拽时 `--p` 每帧都变，等于每帧重起一次过渡，拇指永远追不上指针。位移改走 `translate` 属性、缩放留在 `transform`，两者独立。
- **`install()` 让应用拍不到**：`WDA_EXCLUDEFROMCAPTURE` 的语义是「这个窗口不被任何截屏接口拍到」，系统截图 / 录屏 / 任务栏预览一并失效。默认行为不变，新增 `install_with` 供需要被截图的应用关掉。

### 已知限制

- 覆盖式滚动条依赖 `translate` 属性（Chromium 104+ / Safari 14.1+）。更老的引擎会退回原位、不动 —— 但那时原生滚动条也被 `scrollbar-width: none` 关掉了，等于没有滚动条。库只承诺 WebView2，这条在承诺范围内。

## [0.8.0] - 2026-11-17

从「拷一个文件夹」变成「加一行依赖」。这一版的重点不是新控件，是让库能被 `cargo add` 进来、被 CI 验证、被 `cargo-generate` 起项目。

### Added

- **`bootstrap` / `bootstrap_with` / `BootstrapOptions` / `GlassApp`**（`base/bootstrap.rs`）：把 `install()` + `Theme::provide()` + `OverlayHost` + `mount_to_body` 收成一次调用。手写根节点时用 `GlassApp` 或拆开三步。
- **`InstallConfig` / `install_with` / `styles_css()` / `glass_defs_svg()`**（`base/install.rs`）：注入可以关；样式与贴图内容可以从库外拿到，供构建期落盘。
- **`IconName::custom(markup: &'static str)`**：24 视框的 path 片段，编译期固定，内置 97 个之外不再需要改枚举。
- **`Theme::set_accent` / `Theme::set_token` / `Theme::remove_token`**：强调色有专口（`apply()` 会重写 `--accent*`）；`set_token` 覆盖任意 `--*` 令牌，撤掉即回到 `tokens.css`。
- **10 个布局原语**（`layout/primitives.rs`）：`Stack` / `Cluster` / `Grid` / `Page` / `PageInset` / `Stage` / `Center` / `Push` / `Fill` / `Pad`。页面里不再写裸 `display:flex` / `gap` / `padding`。
- **`glass-design-host` crate**（`host/`）：窗口装配、桌面截屏、壁纸接线从 `应用/src-tauri` 拆出，可被别的宿主复用。依赖 tauri + windows，不依赖 `控件/`。
- **`examples/hello.rs`**：最小可运行示例，演示 `bootstrap` 与 `AppShell` 页面。
- **CI**（`.github/workflows/ci.yml`）：单测、wasm 编译、无默认 feature 编译、发布包文件数断言。
- **`docs/04-作为库分发.md`**、**`template/`**（cargo-generate 模板）。

### Changed

- **依赖从精确锁改成 caret**：`leptos = "0.8"`、`wasm-bindgen = "0.2"`（原来是 `=0.8.23` / `=0.2.130`）。精确锁会让使用方出现两份 crate，`Signal` 变成两个不兼容类型。
- **重新导出 `leptos` 与 `wasm-bindgen`**：给 props 类型与文档一个版本锚点。宏展开是绝对路径，使用方仍需同时声明这两个依赖（见 `控件/README.md` §1）。
- **包体积裁剪**：发布包从全仓库 150 个文件 / 1.6 MiB 收到 84 个文件 / 1.3 MiB（压缩 405.5 KiB）。`include` 白名单只留 `src/**` + `css/glass.css` + `assets/glass-defs.svg` + `examples/**` + `README.md`，`css/src/` 的 64 个编辑分区不进包。
- **组件数口径 90 → 104**：按 `grep -rho "#\[component\]" 控件/src | wc -l` 实测 106 处，扣掉 2 个 `pub(crate)` / 私有内部件后为 104。旧数字 90 是估算值，没有按 `pub` 过滤过。
- **`控件/README.md` 重写**：从“拷文件夹”改成“声明依赖”，四种接入方式、两层入口、`embedded` 开关的收益与代价。
- 根 `README.md`、`docs/02`、`docs/03` 同步组件数、目录结构（新增 `host/`、`template/`）与 crate 体积。

### Fixed

- **首帧无样式**：默认 `embedded` 会把 331 KB CSS 与 134 KB SVG 编进 wasm，首帧必须等 wasm 下载与实例化。关掉 `embedded` 改用 `<link>` 可解决（wasm 同时少 465 KB），代价是多两个静态文件。

### 已知限制

- leptos 版本由使用方声明；应用侧若写 `=0.8.x` 精确锁，会与库的 caret 各拿一份，`Signal` 不兼容。
- `stylesheet` 与 `<div id="gd-glass-defs">` 的去重按 DOM id 判断。两份 `glass-design` 0.x 同时存在时，后挂载的那份会静默复用旧样式（见 `docs/04` §4）。
- 23 个组件文件里还有 87 处兜底中文没接 `t()`。
- 日期值格式仍是 `"YYYY-MM-DD"`，只有面板标题与周表头跟语言走。

## [0.7.0] - 2026-11-15

P4 收官：`DataTable` / `Table` / `CollectionView` 数据展示三件套、变高行、日期区间（`DateRange` / `TimeRange`，可跨零点）、i18n 文案切换。

[0.8.0]: #080---2026-11-17
[0.7.0]: #070---2026-11-15
