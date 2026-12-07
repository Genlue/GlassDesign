# 变更记录

本文件格式参照 [Keep a Changelog](https://keepachangelog.com/zh-CN/1.1.0/)，版本号遵循 [语义化版本](https://semver.org/lang/zh-CN/)。

规则：新增 prop / 组件 = minor；改 props 形状、删组件、改 DOM 或键盘契约、改贴图尺寸 = major；CSS 变量改名先加别名再删。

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
