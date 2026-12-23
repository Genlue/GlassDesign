# GlassDesign

**统一设计语言，各平台原生实现，保持体验一致的跨平台设计系统**，对标 **SwiftUI 27 / macOS 27 Golden Gate** 的视觉、交互与「少量参数、直接声明、默认即美」开发体验，现已覆盖 **Windows**、**macOS** 与 **Android** 三端：

- **统一真源**：由 [`spec/design-tokens.json`](spec/design-tokens.json) + `crates/glass-core`（零第三方依赖纯 Rust 核心）统一输出色板、动态强调色对比度、20 项液态玻璃光学参数、连续圆角、日期/选区/虚拟化/表格/浮层栈/媒体引擎，以及 RFC 8032 Ed25519 验签与 Runtime Resources 安全更新策略；通过 `crates/glass-ffi`（UniFFI 0.28.3）向 Swift 与 Kotlin 提供一致核心逻辑。
- **Windows**：Tauri 2 + Rust + Leptos（CSR）+ WASM + 构建期预烘 SVG 滤镜控件库（`控件/`、`host/`、`web/`、`应用/`、`template/`）。新增 `GlassFrameworkApp` / `GlassScreen` / `GlassTabBar` 等声明式骨架与材质原语，保持既有 `prelude` 导出、CSS 变量与 `data-*` 契约。
- **macOS**：原生 **SwiftUI**（`macos/`）。macOS 26+ 使用原生 `.glassEffect` / `GlassEffectContainer` / `.glassEffectID` / `.glassEffectUnion` / `ToolbarSpacer` / `.inspector`；在 **macOS 27 系统上原生材质自动响应系统级「超通透↔完全着色」滑块与边缘/扩散精修**；macOS 14–15 优雅降级到系统 Material + 涂层。编译需 **Xcode 26+（macOS 26 SDK）**，部署目标 **macOS 14.0+**。
- **Android**：原生 **Kotlin + Jetpack Compose**（`android/`），结合 **`Kyant0/AndroidLiquidGlass` (`io.github.kyant0:backdrop:1.0.6`)**、**`io.github.kyant0:capsule:2.1.2`** 与 **`GlassCrystalEffects` 晶莹光学引擎**（AGSL 7 带色散透镜、重力倾角描边），`Modifier.glassEffectPrimitive` 真委托 Backdrop `glassSurface` 管线，支持 API 31–32 RenderEffect 模糊及 API ≤ 30 / 高对比度实体回退、48dp 触控热区、Edge-to-Edge 与平板自适应分栏。
- **Runtime Resources 安全热更**：SDK 与视觉资源包分离，支持 Ed25519 签名 bundle + 签名 manifest、宿主预注册公钥环（bundle 不携带公钥，不能自签）、灰度确定性分桶、HTTP manifest 拉取、本地持久化与验签恢复、回滚与熔断 API。能热更的内容有明确边界（语义色、accent、实际被 CSS 消费的材质变量、自定义 SVG 图标等），**不夸大**为“20 项折射物理参数与预烘贴图全热更”（详见下文与 [`docs/00`](docs/00-愿景与架构原则.md)）。

---

## AI 使用与界面生成必读（强制约束）

> **致所有基于本仓库生成或改造界面的 AI 代理**：写代码前**必须**先完整阅读 [`docs/09-AI审美与布局规范.md`](docs/09-AI审美与布局规范.md) 及目标平台的 Gallery 示例源码（Windows 见 `应用/ui/`（含 `#framework` 分区）与 `template/ui/src/lib.rs`、macOS 见 `macos/Sources/GlassDesignGallery/`、Android 见 `android/glass-gallery/` 含 `FrameworkDogfoodScreen.kt`），**严禁**跳过规范凭经验拼凑 Material / Tailwind / 传统后台布局。

生成任何页面或组件时，必须严格遵守以下红线：

1. **上下无界（Edge-to-Edge）**：内容画布必须从视口最顶部垂直贯穿至最底部，顶栏、顶部模糊纱幕与底部悬浮导航必须作为上层浮层（Overlay）叠加在内容之上，仅靠首尾 `padding` 避让；**严禁**用实心顶栏/底栏或硬分割线把内容切在中间盒子里。优先直接用 `GlassFrameworkApp` 等框架壳组件，而不是手工绕过组件拼样式。
2. **胶囊化与悬浮化**：高频操作组、返回/菜单按钮与底部主导航使用悬浮胶囊（`.c-capsule` / `.c-dock` / `GlassFloatingCapsule` / `GlassLiquidBottomTabs` / `GlassTabBar`），**严禁**退化为贴边满宽实心条；遵循「**同级不叠**」，普通内容卡片用实心 `GlassCard`（Windows 为 `<GlassSettingsGroup>` / `<Card>`），不在玻璃上再叠玻璃。
3. **统一连续圆角、同心圆角与纯圆红线**：矩形圆角必须取自设计令牌（连续圆角 `xs/sm/md/lg/xl`），内外嵌套满足 $R_{\text{inner}} = \max(0, R_{\text{outer}} - \text{padding})$；**所有单个 1:1 圆形（圆形按钮、正圆悬浮胶囊、收起态可折叠胶囊、圆形头像、角标点）严禁使用超椭圆，必须使用几何纯圆形**。
4. **克制基底与通透光学**：背景基底保持极简低饱和中性画布，**严禁**大面积花哨渐变或过浓强调色晕染；液态玻璃保持低涂层、清晰高光暗边与可见光学分离，顶部模糊条栏使用独立于胶囊的微灰/微亮中性底色。
5. **只用组件库与令牌 + 纯净触控**：**严禁**在业务代码中手写字面色值与阴影；Android 端保持无默认矩形按压波纹印记、按压微光克制柔和。
6. **交付前自检**：生成代码后必须逐条核对 [`docs/09-AI审美与布局规范.md`](docs/09-AI审美与布局规范.md) 末尾的 6 项强制自检清单。

---

## 仓库分层架构

| 目录 | 平台 / 角色 | 职责与说明 |
|---|---|---|
| [`spec/design-tokens.json`](spec/design-tokens.json) | 跨平台规范真源 | 41 语义色令牌、8 强调色预设、排版/间距/圆角/动效与 8 个玻璃表面层级定义（当前 `version` 为 `0.15.0`） |
| `spec/runtime-*-golden.json`、`spec/svg-safety-vectors.json` | 跨端测试真源 | bundle/manifest canonical 载荷、SHA-256、Ed25519 签名 golden 向量与 SVG 安全消毒向量（24 valid / 78 invalid） |
| [`crates/glass-core`](crates/glass-core) | 纯 Rust 核心（17 模块） | 光学位移场、WCAG 色板派生、Hinnant 日历、选区、虚拟窗口、浮层栈、图标、自研 RFC 8032 Ed25519（`ed25519`）与 Runtime Resources 策略核心（`runtime_resources`） |
| [`crates/glass-ffi`](crates/glass-ffi) | UniFFI 0.28.3 桥接 | 导出 16 Enum / 41 Record / 3 Mutex Object（含 `FfiResourceManager`）/ 88 自由函数（另有 49 个对象方法）供 Swift 与 Kotlin 调用 |
| [`控件/`](控件) | **Windows / Web**（`glass-design`） | Leptos WASM 控件库本体，依赖 `glass-core`，自带预烘 SVG 滤镜与 CSS，`prelude` 导出 138 个公开组件 |
| [`host/`](host) & [`应用/`](应用) | **Windows** 桌面与画廊 | `glass-design-host` Tauri 壳层兼容胶水（已停用桌面截屏与 `WDA_EXCLUDEFROMCAPTURE`，壁纸统一走内置合成渐变 `#wallpaper`）与 Leptos 画廊（含 `#framework` 分区与实时光学调节） |
| [`web/`](web) & [`template/`](template) | JS 宿主与项目模板 | 独立浏览器挂载包 `glass-web` 与 `cargo-generate` 脚手架（`template/ui` 已采用 `GlassFrameworkApp` 声明式骨架） |
| [`macos/`](macos) | **macOS**（SwiftPM 工程） | `GlassCoreFFI`、`GlassCore`、`GlassDesign`（SwiftUI）、`GlassDesignGallery`、`GlassDesignTests` |
| [`android/`](android) | **Android**（Gradle 工程，含 wrapper） | `:glass-core-ffi`（UniFFI + 预览兜底）、`:glass-design`（Compose + Backdrop）、`:glass-gallery`（含 Framework Dogfood 页） |
| [`scripts/`](scripts) | 生成、打包与验证流水线 | `build-tokens.mjs`、`build-{optics,glass,css,all}.mjs`、`build-resource-bundle.mjs`（Ed25519 签名资源包）、`visual-regression.mjs`（PNG diff 引擎与自检）、`verify-visual-web.mjs`（Windows Web 视觉/交互/无障碍一体门禁）、`build-{macos,android}-ffi.*` |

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

## SwiftUI 27 风格：最少参数声明上手（三端真实示例）

以下示例中的类型与参数均可在当前源码中直接核对（macOS 见 `macos/Sources/GlassDesign/Layout/`，Windows 见 `控件/src/layout/`，Android 见 `android/glass-design/src/main/kotlin/com/glassdesign/components/`）。

### macOS（SwiftUI，窗口根 View 放在 `WindowGroup` 里）

```swift
import SwiftUI
import GlassDesign

@main
struct DemoApp: App {
    var body: some Scene {
        WindowGroup {
            // 省略 columnVisibility 时内部自持 @State（侧栏开关有效）；省略 toolbar: 也可编译。
            GlassFrameworkApp(
                title: "我的应用",
                sidebar: { GlassNavSection("导航") { Text("首页") } },
                detail: {
                    GlassScreen(heading: "首页", description: "顶栏与滚动边缘由框架处理") {
                        GlassSettingsGroup(title: "偏好设置") {
                            Text("内容使用实心分组与 hairline，不叠玻璃")
                        }
                        Button("保存") { /* 保存业务 */ }
                            .glassButtonStyle(prominent: true) // 26+ 原生 .glassProminent，14–15 优雅降级
                    }
                }
            )
        }
    }
}
```

原生 `.inspector` 右侧检查器请用 `GlassInspectorShell(isPresented:title:width:content:inspector:)`（别名 `GlassNativeInspector`）；`main` 原有的 `GlassInspector<Content>` 内嵌面板类型也继续保留（命名原因见 [`docs/COMPONENT_PARITY.md`](docs/COMPONENT_PARITY.md)）。⌘K 命令面板推荐 `.glassCommandPalette(isPresented:actions:onExecute:)` modifier（默认带 `⌘K`，传 `shortcut: nil` 可关）。

### Windows（Leptos WASM + `bootstrap`）

```rust
use glass_design::prelude::*;
use leptos::prelude::*;

#[wasm_bindgen::prelude::wasm_bindgen(start)]
pub fn start() {
    bootstrap(App); // install() + Theme::provide() + OverlayHost + mount_to_body
}

#[component]
fn App() -> impl IntoView {
    let enabled = RwSignal::new(true);
    let tab = RwSignal::new("home".to_string());
    let tabs = Signal::derive(|| {
        vec![
            GlassTabBarItem::new("home", "首页").icon(IconName::HOUSE),
            GlassTabBarItem::new("settings", "设置").icon(IconName::SETTINGS),
        ]
    });
    let bottom_bar: ChildrenFn = std::sync::Arc::new(move || {
        view! {
            <GlassBottomBar>
                // 仅 2 个必填参数 items + selected；on_select 省略时内部直接更新 selected
                <GlassTabBar items=tabs selected=tab />
            </GlassBottomBar>
        }
        .into_any()
    });

    view! {
        // 自包含样式/主题/浮层栈/RuntimeResources 上下文；窄屏侧栏自动收为抽屉
        <GlassFrameworkApp title="我的应用" bottom_bar=bottom_bar>
            <GlassScreen heading="首页" description="少写样板代码，直接得到液态玻璃材质与布局。">
                <GlassSettingsGroup title="偏好设置" description="行内控件使用实色分组卡。">
                    <Row label="启用玻璃">
                        <Switch checked=enabled on_change=Callback::new(move |v| enabled.set(v)) />
                    </Row>
                </GlassSettingsGroup>
            </GlassScreen>
        </GlassFrameworkApp>
    }
}
```

命令面板最小声明为 `<GlassCommandPalette actions=... />`（1 个必填配置 `actions`，内建全局 `Ctrl+K`/`⌘K`）；路径导航栈为 `<GlassNavigationStack path=path>`（1 个必填 `path: RwSignal<Vec<GlassNavEntry>>`）。

### Android（Jetpack Compose + 尾 lambda `content`）

```kotlin
@Composable
fun DemoScreen() {
    val listState = rememberLazyListState()
    GlassFrameworkApp(
        trustedEd25519Keys = mapOf("prod-2026" to "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"), // 换成真实公钥；空 map 则纯离线
        manifestUrl = "https://example.com/runtime/manifest.json", // 可省略（null 时不配置远程地址）
        bottomMinimization = rememberGlassBarMinimization(listState),
    ) { contentPadding ->
        // content 保持最后一个参数：@Composable BoxScope.(contentPadding: PaddingValues) -> Unit
        // 默认 consent = Disabled（未获用户授权绝不联网拉包）；授权后在 GlassRuntimeResourcesSetting 中开启
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            state = listState,
            contentPadding = contentPadding,
        ) {
            item {
                GlassSettingsGroup(title = "偏好设置", description = "普通内容使用实色分组") {
                    GlassButton(label = "保存", onClick = { /* 保存 */ })
                }
            }
        }
    }
}
```

注意：Android `GlassFrameworkApp` 本身不注册全局 `Ctrl+K`；组件 `GlassCommandPalette` 负责 `Dialog` 浮层内键盘导航，`Ctrl+K` 打开快捷键可由宿主（如 Gallery 的 `FrameworkDogfoodScreen`）在容器 `onPreviewKeyEvent` 中接线。

---

## 快速构建指引

> 各端详尽工具链安装与验收清单见 [`docs/08-FFI与构建指南.md`](docs/08-FFI与构建指南.md) 与 [`docs/03-构建与验证.md`](docs/03-构建与验证.md)。

### 1. 跨平台令牌同步与 Rust 核心验证

```sh
node scripts/build-tokens.mjs
cargo test -p glass-core -p glass-ffi -p glass-design --lib
cargo check -p glass-design --target wasm32-unknown-unknown
cargo check -p glass-design --no-default-features
node scripts/build-resource-bundle.mjs --check   # golden 向量 + Ed25519 自检（不写盘）
```

### 2. Windows（Tauri 2 + Leptos WASM）

```sh
# 样式与预计算玻璃贴图（修改 spec 或光学/CSS 后运行）
node scripts/build-optics.mjs
node scripts/build-glass.mjs
node scripts/build-css.mjs

# 画廊 WASM 与无头 Chrome 视觉/交互/对比度门禁（45 项断言；产物写系统临时目录，5 张基线在 tests/visual-baselines/windows/，锚定 CI windows-latest）
node scripts/verify-visual-web.mjs
# 需要有意更新 Windows Chrome 基线时：node scripts/verify-visual-web.mjs --update-baseline

# 预览服务器 / 桌面宿主壳编译
cargo build -p glass-design-gallery --target wasm32-unknown-unknown --release
wasm-bindgen --target web --no-typescript --remove-name-section --remove-producers-section \
  --out-dir 应用/ui/dist target/wasm32-unknown-unknown/release/glass_design_gallery.wasm
node scripts/preview.mjs                 # http://127.0.0.1:8777（#framework 看框架演示）
cargo build -p glass-design-app
```

### 3. macOS（SwiftUI · 需 macOS + Xcode 26+ / macOS 26 SDK）

```sh
# 默认即构建 Universal libglass_ffi.a + XCFramework、同步 Swift 绑定并执行 swift build 与 swift test
#（脚本没有 --test 选项，传未知选项会报错退出）
./scripts/build-macos-ffi.sh
# 与 CI 一致的快速主机路径（debug、只编当前架构、不打包 xcframework，仍跑 swift test）：
./scripts/build-macos-ffi.sh --debug --host-only --no-xcframework
cd macos && swift run GlassDesignGallery
```

> 部署目标仍是 macOS 14.0+；编译必须使用 **Xcode 26+**（包含 macOS 26 SDK 中的 `.glassEffect`、`ToolbarSpacer`、`ConcentricRectangle` 等 API）。代码刻意不直接引用仅 Xcode 27 SDK 才有的符号，保证在 Xcode 26 SDK 下编译通过。macOS 14–15 自动走系统 Material 降级。

### 4. Android（Jetpack Compose + Backdrop · 需 JDK 17 / Android SDK 36 / NDK）

```sh
# 1. 编译 ARM64 / ARMv7 / x86_64 JNI .so 并同步 UniFFI Kotlin 绑定
#    Windows PowerShell 用 ./scripts/build-android-ffi.ps1；Linux/macOS 用 ./scripts/build-android-ffi.sh

# 2. 使用仓库内 Gradle wrapper（Gradle 8.14.3）
cd android
./gradlew :glass-core-ffi:testDebugUnitTest :glass-design:testDebugUnitTest :glass-gallery:assembleDebug :glass-design:assembleRelease

# 3. 若要让 JVM 单测加载真实 Rust FFI（isNativeAvailable == true），先在仓库根编 host libglass_ffi.so：
#    cargo build -p glass-ffi
#    GLASS_FFI_LIBRARY_DIR="$PWD/target/debug" ./gradlew :glass-core-ffi:testDebugUnitTest
```

---

## Runtime Resources 打包与安全更新（简版）

```sh
# 自检（纯内存，不写文件、无需密钥）
node scripts/build-resource-bundle.mjs --check

# 正式签名打包（必须提供 Ed25519 私钥与非空 key-id；未给私钥默认报错退出且不写任何文件）
node scripts/build-resource-bundle.mjs \
  --private-key=secrets/bundle-ed25519.pem \
  --key-id=prod-2026 --channel=stable --version=1.2.0 --rollout=25

# 开发期临时未签名包（显式加 --allow-unsigned，输出 alg="none" 并打 WARNING；正常客户端默认拒收）
node scripts/build-resource-bundle.mjs --allow-unsigned --key-id=dev-local --version=0.0.0 --out-dir=/tmp/gd-res
```

产物写入 `dist/runtime-resources`（原子临时文件 rename）：`runtime-bundle.<channel>.v<version>.json` 与 `manifest.<channel>.json`（`stable` 另写 `manifest.json`）。bundle 默认有效期 **30 天**（`--expires-in-days` / `--expires-at` / `--no-expiry` 可调）。

**客户端接入铁律**：
1. 默认 `consent = Disabled`：不联网、不应用远程包。宿主必须预注册可信 Ed25519 公钥（`add_trusted_ed25519_key` / `addTrustedEd25519Key` / Android `trustedEd25519Keys`），公钥**只从代码或可信配置来，绝不从 bundle/localStorage 里信**。
2. 授权三档：`Disabled`（立即卸载远程覆盖回内置）/ `NotifyOnly`（下载 manifest 停放候选，用户在设置卡点击确认后才下载激活）/ `AutoApplyCompatible`（验签与兼容全过后自动应用）。
3. 能热更的：亮暗分开的语义色、合法 `accent_default`、CSS 实际 `var()` 消费的材质模糊/涂层/高光变量、白名单 `css_var_overrides`（**仅 Windows/Web 消费**）与严格白名单语法的自定义 SVG 图标（三端 `Icon`/`GlassIcon` 消费）。
4. 不能靠资源包热更的：Windows 预烘 SVG 位移/高光贴图本身（固定尺寸档位限制，`GlassSurface` 本身用 CSS 模糊+涂层不走位移贴图）；macOS 原生 `.glassEffect` 折射/模糊物理参数（系统与 27 用户滑块接管）；SDK 代码与原生组件结构。
5. 安全红线：测试开关 `allow_unsigned_for_testing`（Rust 核心公开字段）/ `allowUnsignedForTesting`（Android 公开 `var`）默认 `false`，**生产严禁开启**；保留的 HMAC-SHA256 验签仅作本地/测试兼容，HTTP manifest 强制 Ed25519，**严禁在生产客户端分发 HMAC 对称密钥**。完整协议与安全细节见 [`docs/06-跨平台设计规范.md`](docs/06-跨平台设计规范.md) 与 [`docs/COMPONENT_PARITY.md`](docs/COMPONENT_PARITY.md)。

---

## 液态玻璃怎么实现的

三端共享光学参数真源，但像素管线各按平台最优路径：

- **Windows 双轨**：构建期预烘 12 个固定尺寸 `<filter>` 贴图（`capsule-34/112/180`、`thumb`、`rthumb`、`panel` 三档、`menu` 两档、`sheet`、`toast`）供命中档位的既有组件做真实 SVG 位移折射；不定宽 `Auto` 面与 `GlassSurface` 原语走纯 CSS `backdrop-filter: blur(...) saturate(...)` + 涂层 + 镜面高光 + 暗色外收边（无位移贴图）。
- **macOS**：26+ 原生 SwiftUI `.glassEffect`（系统物理折射与 27 滑块自适应），14–15 `Material` + 涂层回退；自定义光学舞台可用 `GlassOpticsStageSurface`。
- **Android**：Kyant0 Backdrop 双层无环采样舞台 + `GlassCrystalEffects` AGSL 着色器（透镜、色散、重力描边），API 31–32 走模糊 + 涂层，低版本/省电/降透明走实色回退。

Windows 构建链示意：

```text
scripts/glass/{schema,shape,optics}.js
        │  build-glass.mjs
        ├──▶ 位移图 + 高光图（PNG → base64）
        ├──▶ 控件/assets/glass-defs.svg   〈filter id="gd-glass-*"〉（12 个）
        └──▶ components/63-glass-svg.css  选择器 + backdrop-filter: url(#…)
install() ──▶ <style id="gd-styles"> + <div id="gd-glass-defs">
组件只写 class / data-glass ──▶ 浏览器自己套 filter
```

两条硬约束：

1. **贴图尺寸必须等于元素尺寸。** Chromium 的 `feImage` 不能可靠拉伸预计算贴图，命中档位的贴图玻璃必须尺寸匹配；不在档位里的走 `Auto` 或 `GlassSurface`：纯 CSS 模糊+涂层，没有位移贴图（位移场形状变化只能 SDK 发版重烘）。
2. **玻璃折的是窗口内 `#wallpaper`。** `backdrop-filter` 只能采窗口内的像素。页面最底层默认铺内置低饱和合成渐变壁纸（`tokens.css` 的 `--wallpaper`），不再进行桌面实时截屏或挂载 `WDA_EXCLUDEFROMCAPTURE`，避免显卡驱动黑屏，保证远程桌面、系统截图、录屏与任务栏预览正常工作。

---

## 硬规矩

1. **`控件/` 是唯一复制单元**：不许 import `应用/`、`scripts/`、`docs/`，不许依赖运行期文件路径（样式与贴图一律 `include_str!`）。
2. **外观只走令牌与类名**：Rust 里不出现字面色值、字号、圆角、阴影；动态几何（`top/left/height`）除外。
3. **折射贴图只由固定尺寸档触发**：贴图组件只写 `class` / `data-glass`，运行时不算位移场；`GlassSurface` 等 CSS 材质原语不伪装成有位移贴图。
4. **任何 `position: fixed` 的浮层必须走 `Portal`**：留在组件 DOM 里会踩 `transform` / `backdrop-filter` 的包含块。
5. **虚拟化行高必须固定**（变高虚拟列表例外，走 `Heights` 前缀和），且 CSS 与 Rust 用同一个数。
6. **只追加，不改既有分区规则**：需要补充就追加到对应 `components/*.css` 末尾并写清原因，不动 `components.css` 的 import 顺序；`effects.css` 保持最后组装。
7. **`prelude` 是唯一公开出口**：新增 Windows 组件不在 `lib.rs` 的 `prelude` 导出就等于没做。

---

## 作为依赖使用

当前分支 `feat/framework-evolution` **尚未打包含本次框架能力的新 tag，也未发布到 crates.io**（仓库现有最新 tag `v0.15.16` 指向 `main`，包版本号为 `0.15.0`，不含本次 `GlassFrameworkApp` 等新组件）。在新 tag 发布前，引用本分支新能力请按分支引用（或锁定该分支具体 commit `rev` 保证可复现）；新 tag 发布后把依赖改为 `tag = "vX.Y.Z"`。仅需要旧主干版本时才按已有历史 tag 引用。

```toml
[dependencies]
glass-design = { git = "https://github.com/Genlue/GlassDesign", branch = "feat/framework-evolution" }
# 打新 tag 后推荐改为：tag = "vX.Y.Z"
leptos = { version = "0.8", features = ["csr"] }
wasm-bindgen = "0.2"
```

最小入口（纯命令式挂载）：

```rust
use leptos::prelude::*;
use glass_design::prelude::*;

#[wasm_bindgen::prelude::wasm_bindgen(start)]
pub fn start() {
    bootstrap(|| view! { <GlassScreen heading="你好"><Card><SectionTitle>"已就绪"</SectionTitle></Card></GlassScreen> });
}
```

三个依赖都要在应用里声明：`#[component]` / `view!` 展开成 `::leptos::…` 绝对路径，re-export 替代不了声明。库 re-export 只用于统一 props 类型与版本。

**完整接入步骤、页面骨架、材质档位、宿主接线与排障，看 [`docs/05-接入手册.md`](docs/05-接入手册.md)**。其他写法（path / 纯 HTML）、`embedded` 开关、主题令牌与图标扩展，见 [`控件/README.md`](控件/README.md)。

---

## 文档

| 文档 | 回答什么 |
|---|---|
| [`docs/00-愿景与架构原则.md`](docs/00-愿景与架构原则.md) | **框架愿景与演进总纲**：核心理念、六层 Framework 架构、SDK 与 Runtime Resources 分离与自动更新规范 |
| [`docs/01-架构.md`](docs/01-架构.md) | 跨平台共享核心 + Windows 渲染链与模块结构 |
| [`docs/02-组件契约.md`](docs/02-组件契约.md) | Windows 对外承诺：props、受控、插槽、浮层、主题、材质档、SwiftUI 27 新增组件与各自边界 |
| [`docs/03-构建与验证.md`](docs/03-构建与验证.md) | Windows 侧怎么构建、产物是什么、视觉门禁与验收怎么跑 |
| [`docs/04-作为库分发.md`](docs/04-作为库分发.md) | 维护者向：对外发布 crates.io 的流程与 semver |
| [`docs/05-接入手册.md`](docs/05-接入手册.md) | Windows 接入从零指南：依赖声明、框架骨架、材质档位、宿主接线与排障 |
| [`docs/06-跨平台设计规范.md`](docs/06-跨平台设计规范.md) | 统一设计令牌、20 项玻璃光学模型、无障碍对比度、Runtime Resources 协议与跨端交互原则 |
| [`docs/07-平台适配矩阵.md`](docs/07-平台适配矩阵.md) | Windows / macOS Golden Gate / Android Compose 渲染映射与组件适配契约 |
| [`docs/COMPONENT_PARITY.md`](docs/COMPONENT_PARITY.md) | **逐项核对源码的跨端 Parity 矩阵**：真实组件名、材质/防叠/最小化差异、资源热更与测试文件路径 |
| [`docs/08-FFI与构建指南.md`](docs/08-FFI与构建指南.md) | `glass-core`、`glass-ffi` (UniFFI)、生成脚本与三端构建/CI 验收流程 |
| [`docs/09-AI审美与布局规范.md`](docs/09-AI审美与布局规范.md) | **AI 强制约束**：上下无界、胶囊化悬浮化、统一同心圆角、克制基底与纯净触控规范 |
| [`控件/README.md`](控件/README.md) | Windows 控件库的四种引用方式与 API 概览 |

---

## 当前概览

| 项 | 值 |
|---|---|
| 包版本 | `glass-core` / `glass-ffi` / `glass-design` `0.15.0`（待发布递增）/ `glass-design-host` `0.9.0`；`spec/design-tokens.json` `0.15.0` |
| 覆盖平台 | Windows（Tauri 2 + Leptos WASM） · macOS（SwiftUI，macOS 14–15 Material / 26–27 原生 Liquid Glass，Xcode 26+ 编译） · Android（Compose + Kyant0 Backdrop） |
| Windows 控件 | `prelude` 导出 **138 个公开组件**（`控件/src` 共 141 处 `#[component]`，扣掉 `ParentScope`、`Light`、`TimeWheelColumn` 3 个非 `pub` 内部件） |
| 玻璃体系 | 8 个统一光学表面 / 4 个材质层级；Windows 端 **12 个**预烘 SVG `<filter>` 固定尺寸贴图 + `Auto`/`GlassSurface` CSS 光学涂层 |
| 矢量图标 | 97 个基础图标 + 11 个媒体图标（24×24 视框，由 `glass-core` 单源分发至三端），支持资源包自定义 SVG 图标覆盖 |
| UniFFI 导出 | 16 Enum / 41 Record / 3 Mutex Object（`FfiVarHeights`、`FfiOverlayStack`、`FfiResourceManager`）/ 88 自由函数 + 49 对象方法（`uniffi 0.28.3`） |
| CI 门禁 | Rust 单测与 WASM/`no-default-features` check、生成物与 UniFFI 绑定零 diff、资源包 `--check`、macOS Swift 测试与 `GlassDesign` 编译、Android JVM 真 FFI 单测与 Debug/Release 构建、Windows `verify-visual-web.mjs` 45 项断言 + 5 张像素基线 |
