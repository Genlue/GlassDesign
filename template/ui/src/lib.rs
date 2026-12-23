// 页面入口。
//
// - `leptos::prelude::*`          → `view!` / `#[component]` / `RwSignal` / `IntoView`
// - `glass_design::prelude::*`    → 组件、`bootstrap`、`Theme`、`IconName`
// - `wasm_bindgen`                → wasm 入口宏（直接来自 crate 根）
//
// `#[component]` / `view!` 展开成 `::leptos::…`，`#[wasm_bindgen]` 展开成
// `::wasm_bindgen::…` 绝对路径，所以这两个 crate 必须在 Cargo.toml 里直接声明。
// `glass-design` 是组件来源，也要声明 —— 三个依赖缺一不可。

use glass_design::prelude::*;
use leptos::prelude::*;

#[wasm_bindgen::prelude::wasm_bindgen(start)]
pub fn start() {
    // 一行做完：注入样式与贴图、建主题与浮层栈、挂载根组件。
    bootstrap(App);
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
                // 仅 2 个必填参数 items + selected；on_select 省略时点击仍切换选中。
                <GlassTabBar items=tabs selected=tab />
            </GlassBottomBar>
        }
        .into_any()
    });

    view! {
        // 声明式根壳：自带全窗宽顶栏、侧栏开关、主题、浮层栈与壁纸兜底。
        <GlassFrameworkApp title="我的应用" bottom_bar=bottom_bar>
            <GlassScreen heading="首页" description="少写样板代码，直接得到液态玻璃材质与布局。">
                <GlassSettingsGroup title="偏好设置" description="行内控件使用实色分组卡，保证可读性。">
                    <Row label="启用玻璃">
                        <Switch
                            checked=enabled
                            on_change=Callback::new(move |v| enabled.set(v))
                        />
                    </Row>
                    <Row label="状态">
                        <Chip label="运行中" />
                    </Row>
                </GlassSettingsGroup>
            </GlassScreen>
        </GlassFrameworkApp>
    }
}
