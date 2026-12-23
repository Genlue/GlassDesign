# glass-design

Tauri 2 + Leptos 0.8（CSR）的桌面控件库。**138 个公开组件**（`prelude` 统一出口；`src` 共 141 处 `#[component]`，其中 `ParentScope`、`Light`、`TimeWheelColumn` 3 个为非 `pub` 内部件不计入公开面）。除经典组件外，现提供对标 SwiftUI 27 的声明式框架组件族（`GlassFrameworkApp` / `GlassScreen` / `GlassSettingsGroup` / `GlassTabBar` / `GlassBottomBar` / `GlassNavigationStack` / `GlassCommandPalette` 等）与材质原语（`GlassSurface` / `GlassEffectContainer` / `GlassUnion` / `ConcentricShape` / `ScrollEdgeEffect`）。

默认 `embedded` feature 把合并后的样式（`css/glass.css`，约 428 KiB）与玻璃贴图（`assets/glass-defs.svg`，约 174 KiB、12 个 `<filter>`）用 `include_str!` 编进 wasm，由 `install()` 注入。不需要构建脚本，不需要额外拷贝资源目录。

## 1. 一行接入

当前新框架能力在 `feat/framework-evolution` 分支上，**尚未打包含这些组件的新 tag，也未发布到 crates.io**。开发接入先用分支（或 `rev` 锁 commit），新 tag 发布后改为新 tag：

```sh
cargo add glass-design --git https://github.com/Genlue/GlassDesign --branch feat/framework-evolution
cargo add leptos --features csr
cargo add wasm-bindgen
```

```rust
use leptos::prelude::*;               // view! 与 #[component]
use glass_design::prelude::*;         // 组件 + bootstrap

#[wasm_bindgen::prelude::wasm_bindgen(start)]
pub fn start() {
    bootstrap(|| view! {
        <GlassScreen heading="你好">
            <GlassSettingsGroup title="示例"><Row label="状态"><Badge label="就绪" /></Row></GlassSettingsGroup>
        </GlassScreen>
    });
}
```

也可以直接用经典极简写法：`bootstrap(|| view! { <Card><SectionTitle>"你好"</SectionTitle></Card> });`。

`bootstrap` 已经把 `install()`、`Theme::provide()`、`OverlayHost` 和挂载一起做完。页面里不用再写 `<link>`，不用改 `tauri.conf.json`。

三个依赖都得写。`#[component]` / `view!` 展开成 `::leptos::…`，`#[wasm_bindgen]` 展开成 `::wasm_bindgen::…`——都是绝对路径，指向**你这一层** crate 根的外部 crate。re-export 只多给一个 `glass_design::leptos` 路径，改不了宏里写死的 `::leptos`。

re-export 仍然有用：`Signal` / `Callback` 这类 props 类型需要版本锚点，`glass_design::leptos` 在泛型与文档里也能直接引用。它不替代声明。

应用里写 `leptos = "0.8"` 就行，别写 `=0.8.x` 精确锁：库用的是 caret，你锁死就会各拿一份 leptos，`Signal` 变成两个类型。

## 2. 四种用法

下面三段只演示 `glass-design` 这一行怎么写；`leptos` 与 `wasm-bindgen` 按 §1 一起加。完整自包含接入指南见仓库 [`docs/05-接入手册.md`](../docs/05-接入手册.md)。

### 2.1 crates.io（将来对外发布后的写法，当前未发布）

```toml
[dependencies]
glass-design = "0.15"
# + leptos = { version = "0.8", features = ["csr"] }
# + wasm-bindgen = "0.2"
```

### 2.2 git（推荐分支 / 新 tag 锁定）

```toml
[dependencies]
# 当前包含 GlassFrameworkApp 等新组件的分支（未打新 tag 前的推荐写法）：
glass-design = { git = "https://github.com/Genlue/GlassDesign", branch = "feat/framework-evolution" }
# 或追求不可变锁定（分支会动）：把 branch 换成 rev = "<commit sha>"
# 本阶段新 tag 发布后推荐改为：tag = "vX.Y.Z"
# + leptos / wasm-bindgen，见 §1
```

仓库已有 tag（如指向旧主干的 `v0.15.16` 及更早历史 tag）指向不含本次新框架组件的旧快照；只有不需要新框架能力时才用旧 tag。稳定发布一旦打新 tag，tag 比 branch 更适合长期依赖。

### 2.3 path（vendor 进仓库）

```toml
[dependencies]
glass-design = { path = "vendor/glass-design" }
# + leptos / wasm-bindgen，见 §1
```

适合内网或不方便拉 crates.io 的项目。把发布包解开放进 `vendor/` 即可，`src/` + `css/glass.css` + `assets/glass-defs.svg` 就够。

### 2.4 纯 HTML + CSS（不用 Rust）

只想要外观时，引两份文件：

```html
<link rel="stylesheet" href="./glass.css">
<!-- 放进 body：静态 filter 必须和页面在同一个文档 -->
<div hidden aria-hidden="true"><!-- glass-defs.svg 的内容原样贴进来 --></div>
```

类名与 `data-size` 和 Rust 侧一致，不需要脚本。

**`glass-defs.svg` 必须内联**，不能 `<img src>`：`url(#id)` 解析不到外部 SVG 文档里的 filter。

## 3. 入口与根壳怎么选

| 你想要 | 用哪个 | 它做什么 |
|---|---|---|
| 一句话挂载，页面骨架自己拼 | `bootstrap(App)` | `install()` + `Theme::provide()` + `OverlayHost` + `mount_to_body` |
| 换主题 / 语言 / 不注入样式地挂载 | `bootstrap_with(App, BootstrapOptions { .. })` | 同上，参数可调 |
| 组件形式的挂载壳 | `GlassApp` | 注入样式 + 提供上下文 + 渲染 `children` |
| 最少样板直接得到完整框架壳（推荐新页面） | `<GlassFrameworkApp title="…">…</GlassFrameworkApp>` | 自包含幂等 `install()` + Theme/Overlay/RuntimeResources/语言上下文 + `#wallpaper` 兜底 + 全窗宽悬浮顶栏 + 侧栏窄屏抽屉 + 可选 `bottom_bar` 悬浮底栏（自动测量避让）；仍建议配合 `bootstrap` 或自行 `mount_to_body` 挂载根组件 |
| 完全自己接管 | `install()` + `Theme::provide()` + `mount_to_body` | 三步自己排 |

`bootstrap_with` 的 `BootstrapOptions`：

```rust
pub struct BootstrapOptions {
    pub install: bool,          // false：样式与贴图不注入，自己 <link>
    pub theme: ThemeMode,       // Light / Dark / System
    pub accent: &'static str,   // 强调色，写进 --accent
    pub locale: Locale,         // 文案语言
}
```

`GlassApp` 与 `bootstrap` 的差别只有一处：`GlassApp` 要的是 `Children`，`bootstrap` 要的是返回 `IntoView` 的闭包。`GlassFrameworkApp` 是页面骨架组件，不替你执行 `mount_to_body`——用 `bootstrap(|| view! { <GlassFrameworkApp …>…</GlassFrameworkApp> })` 或应用自己的挂载入口把根组件挂到 `body`（`GlassFrameworkApp` 内部会幂等 `install()` 并在上下文缺失时自行 `provide`）。

## 4. 样式怎么进页面

默认开 `embedded` feature：CSS 与 SVG 编进 wasm，`install()` 建一个 `<style id="gd-styles">` 塞进 `<head>`，再建 `<div id="gd-glass-defs">` 塞进 `<body>`。幂等，重复调用不会重复插入。

关掉它：

```toml
[dependencies]
glass-design = { version = "0.15", default-features = false } # 或 git + branch/rev
```

这时 `STYLES` / `GLASS_DEFS` 是空字符串，`install()` 什么都不注入。前端自己来：

```html
<link rel="stylesheet" href="/glass.css">
<script type="module">
  const defs = await (await fetch('/glass-defs.svg')).text();
  document.body.insertAdjacentHTML('beforeend', `<div hidden>${defs}</div>`);
</script>
```

两处文件从 crate 里取。构建期落盘，二选一：

```rust
// 开了 embedded：直接问库要
std::fs::write("dist/glass.css", glass_design::styles_css()).unwrap();
std::fs::write("dist/glass-defs.svg", glass_design::glass_defs_svg()).unwrap();
```

```sh
# 关掉 embedded：发布包里就有这两份，拷出来即可
cp vendor/glass-design/css/glass.css dist/
cp vendor/glass-design/assets/glass-defs.svg dist/
```

`styles_css()` / `glass_defs_svg()` 返回 `&'static str`。

收益：两份内嵌字符串合计约 602 KiB 原始文本不再编进 wasm，首帧不用等 wasm 下载与实例化就能上样式。代价：多两个静态文件，且 `glass-defs.svg` 必须内联进文档。注意改了 `控件/css/src/**` 后本机重编前建议重跑 `node scripts/build-css.mjs` 并 `touch src/lib.rs`，避免 Cargo 对 `include_str!` 变更缓存漏编。

## 5. 扩展点

### 5.1 自定义图标

`IconName` 内置 97 个常量（`IconName::HOUSE` 等，值是 `"house"` 这类内置键；另有 11 个 `media-*` 媒体图标键），可用 `IconName::lookup("house")` 在运行期按内置键查找。编译期自定义图标用 `IconName::custom(markup)`，**参数必须以 `<` 开头**，给 24 视框里的 SVG 内部图元片段（不含 `<svg>` 外壳）：

```rust
const LOGO: IconName = IconName::custom(r#"<path d="M4 12h16"/>"#);

view! { <Icon name=LOGO size=20 /> }
```

参数必须 `'static` 且以 `<` 开头——若传裸 `d`（如 `"M4 12h16"`），`Icon` 会把它当内置 key 查表而得到空串。**不要**在片段里写死 `stroke-width`（`--ic-stroke` 默认 `1.8` 统一控制线宽）。片段须能通过库内严格 SVG 消毒器（自闭合、`path/circle/rect/line/polyline/polygon` 6 种标签、双引号属性白名单）。此外，Runtime Resource Bundle 的 `custom_icons` 字段支持以图标键名覆盖图标（值为上述安全 SVG 片段或裸 `d` 路径字符集），激活后 `<Icon>` 自动优先渲染并随 `revision` 热更新，失败回退内置图标。

### 5.2 主题令牌覆盖

`Theme::set_token` 直接写 `<html>` 上的 CSS 变量，覆盖任意 `--*` 令牌：

```rust
let theme = Theme::provide();
theme.set_accent("#6e56cf");              // 换强调色（派生整套 accent*）
theme.set_token("--r-md", "10px");        // 中圆角改小
theme.remove_token("--r-md");             // 撤掉，回到 tokens.css 的值
```

强调色走 `set_accent`：`Theme::apply()` 每次主题切换都会重写 `--accent` / `--accent-hover` / `--accent-soft` / `--accent-ring`，用 `set_token` 改单个变量会被冲掉，hover 与 ring 也还停在旧色。`set_token` 只用于 `apply()` 不管的令牌：圆角、字号、字体、间距。

令牌清单见 `css/src/tokens.css`。不要覆盖组件内部的计算变量（如 `--thumb-s`），那是组件自己写的。注意 `Theme` 与 Runtime Resources 协同：资源包注入的 `<style id="gd-runtime-resources">` 样式表变量若与行内 `set_token` 同名，行内样式优先级更高——相关色板会由 `Theme` 的 runtime accent 层协调释放。

### 5.3 布局原语与声明式屏幕

十个原语包住 `.l-*` 空间类，页面里少写 `display:flex` / `gap` / `padding`：

| 组件 | 类 | 用途 |
|---|---|---|
| `Stack` | `l-stack` | 纵向堆叠；`fill` 在父级 flex 里吃掉剩余空间 |
| `Cluster` | `l-row` | 横排、垂直居中；`between` 两端顶开，`end` 靠右 |
| `Grid` | `l-grid` | 网格，列与间隙走令牌 |
| `Page` | `l-page` | 整页容器，自带裁剪与滚动边界（独立页面用；不要套在 `ScrollArea` 里） |
| `PageInset` | `l-page-inset` | 给被顶栏压住的那一行让位（与 `Stage`/`ScrollArea` 二选一，不可叠加） |
| `Stage` | `l-stage` | 主内容舞台，绝对定位铺满顶底并处理过度滚动；`flush` 撤掉顶部留白 |
| `Center` | `l-center` | 横纵居中（空态、加载态） |
| `Push` | `l-push` | 撑开的空节点，把后面的东西推右 |
| `Fill` | `l-fill` | 吃掉剩余空间，且 `min-width: 0` |
| `Pad` | `l-pad` | 内容边距；`wide` 是更松的一档 |

新代码更推荐直接用 `GlassScreen`（`l-glass-screen`，自带阅读宽度与节奏边距、不裁切内容）+ `GlassSettingsGroup`（实色分组卡，防玻璃叠玻璃）放进 `GlassFrameworkApp`（其内部已是 `ScrollArea`）：

```rust
view! {
    <GlassFrameworkApp title="设置">
        <GlassScreen heading="通用" description="默认间距与圆角由框架统一给">
            <GlassSettingsGroup title="偏好">
                <Row label="显示标签"><Switch checked=checked on_change=on_change /></Row>
            </GlassSettingsGroup>
        </GlassScreen>
    </GlassFrameworkApp>
}
```

（示例中的 `checked`/`on_change` 为调用方定义的 `RwSignal<bool>` / `Callback<bool>`。）

## 6. 玻璃尺寸档与 `GlassSurface`

| 档位 | 尺寸 | 用在哪 |
|---|---|---|
| `CapsuleSize::Round` | 34 × 34 | 只装一枚图标按钮 |
| `CapsuleSize::Sm` | 112 × 34 | 定宽短胶囊 |
| `CapsuleSize::Md` | 180 × 34 | 定宽长胶囊 |
| `CapsuleSize::Auto` | 自适应 | 宽度跟内容走，纯 CSS 涂层（无位移折射） |
| 滑块拇指（含双值 `rthumb`） | 24 × 16 | `Slider` / `RangeSlider` |
| `GlassPanelSize` | 320×220 / 480×320 / 640×420 | `GlassPanel` |
| 菜单 | 240×200 / 240×280 | `MenuButton fixed_size` |
| `SheetSize::Md` | 520×360 | `Sheet` |
| Toast | 320×34 | `ToastHost` |

共 12 个预烘 `<filter>`（11 类尺寸档位 + 双值滑块拇指 `rthumb`）。原因：Chromium 的 `feImage` 不能可靠拉伸预计算贴图，贴图尺寸必须与元素尺寸一致。

`GlassSurface`（`GlassSurfaceKind` 8 种 kind，可选 `interactive`、`tint` 经 CSS 值安全检查、`radius` 仅矩形 kind、`circle` 强制 `50%` 纯圆）与 `GlassUnion` 是**纯 CSS 光学材质原语**：走 `backdrop-filter: blur(...) saturate(...)` + `--glass-rgb`/`--lg-coating` 低涂层 + `--lg-bloom`/`--hl-bottom` 高光 + 外圈暗色收边，不挂位移贴图；嵌套在 `.g-glass-surface` 内的子玻璃自动降级为无后景滤镜薄涂层（防玻璃叠玻璃）。宽度不固定的胶囊仍用 `CapsuleSize::Auto` 或 `GlassSurface(kind=GlassSurfaceKind::Capsule)`，塞进固定贴图档会露出比内容宽一截的外壳。

## 7. 版本与语义化

- `Cargo.toml` 的 `version` 与 `install()` 写出的 `data-gd-version` 同源（`env!("CARGO_PKG_VERSION")`，当前 `0.15.0`）。本分支包含大量未发布新增与 props 类型调整，发布时需按下面规则递增版本并打新 tag（详见根 `CHANGELOG.md` Unreleased 的 `Breaking / Compatibility notes`）。
- 新增 prop / 新增组件：minor。
- 改 props 形状、删组件、改 DOM / 键盘契约、改贴图尺寸：major。当前 `ToolbarTitle`/`NavPair`/`CollapsibleCapsule` 的 5 处文本 prop 已从 `String` 收紧为 `MaybeProp<String>`（`view!` 标签写法兼容，直接构造 `Props` struct 字面量代码需适配）。
- CSS 变量改名先加别名，下一个 major 再删。

## 8. 边界

138 个公开组件全部从 `prelude` 导出，按功能分为框架与布局骨架 / 材质原语 / 控件与主题 / 表单与文件 / 外观取色 / 数据与内容 / 导航 / 浮层与面板 / 媒体播放 / 状态与占位等类别（完整分类见仓库 `docs/02-组件契约.md` §12）。

用之前先看 `docs/02-组件契约.md` §13 的边界表。几个常被问到的：

- `TreeView` 只有单选，没有多选与 typeahead。
- `SplitView` 只支持两栏，比例制（`--split` 0..1），不持久化。
- `Form` 没有字段注册表：字段不会自动跟随表单禁用（简单字段校验可用 `GlassFormValidator` + `GlassValidatedField`）。
- `DataTable` 行高必须固定（虚拟滚动的前提），不支持列可见性。
- `Sheet` 只有 `Md` 命中贴图，`Sm` / `Lg` 走纯 CSS。
- `Dialog` 的 `dismissible=false` 时 Esc 与遮罩都关不掉，这是刻意的。
- `GlassUnion` 是共享同一外层玻璃面、内层玻璃降级合并的静态胶囊容器，**不做**跨视图 namespace 形状形变（macOS 26+ 原生 `.glassEffectUnion` 才有系统级融合形变）。
- `GlassCommandPalette` 在组件内建全局 `Ctrl+K`/`⌘K`（可关）；macOS `GlassCommandPalette` 的默认快捷键情况不同（modifier `.glassCommandPalette` 默认带 `⌘K`，裸 View init 默认 `shortcut: nil`）。

这个 crate 只承诺 Windows / WebView2 的完整视觉；macOS、Linux 浏览器（如 Safari/WebKit）承诺“能编译 + CSS 兜底”，因为 WebKit 不支持 `backdrop-filter: url()` SVG 位移滤镜。
