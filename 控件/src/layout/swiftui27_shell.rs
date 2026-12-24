use std::collections::BTreeMap;
use std::rc::Rc;

use leptos::ev;
use leptos::portal::Portal;
use leptos::prelude::*;
use wasm_bindgen::JsCast;

use crate::base::i18n::{t, Locale};
use crate::base::icon::{Icon, IconName};
use crate::base::id::next_id;
use crate::base::overlay::{
    listen_window, GlobalListener, OverlayHost, OverlayId, OverlayKind,
};
use crate::layout::framework::FrameworkBarMinimization;
use crate::layout::glass_primitives::{GlassSurface, GlassSurfaceKind};
use crate::widgets::button::{IconButton, IconButtonVariant};
use crate::widgets::form_field::FormField;

fn is_en_locale() -> bool {
    use_context::<RwSignal<Locale, LocalStorage>>()
        .map(|locale| locale.get() == Locale::En)
        .unwrap_or(false)
}

// ============================================================================
// 1. GlassNavigationSplitView (SwiftUI 27 adaptive 2- or 3-column split shell)
// ============================================================================

fn split_mode_for_width(w: f64) -> &'static str {
    if w < 720.0 {
        "narrow"
    } else if w < 1100.0 {
        "medium"
    } else {
        "wide"
    }
}

/// Adaptive 2- or 3-column split view (SwiftUI `NavigationSplitView` semantics).
///
/// - `sidebar` optional; `content` optional (omitted → classic 2-column `sidebar + detail`,
///   provided → up to 3 columns); `detail` required.
/// - Uses CSS container queries (`container-name: gsplit`) so responsiveness depends on
///   the component's **own rendered width**, not just window width:
///   * wide (≥1100px): inline `sidebar` (when `sidebar_open` / internal toggle allows)
///     + inline `content` (when present and toggled open) + `detail`.
///   * medium (720–1100px): `sidebar` becomes an overlay drawer (floating above detail)
///     while `content + detail` remain 2 inline columns; toggle button opens drawer.
///   * narrow (<720px): single `detail` column; both `sidebar` and `content` open from
///     the built-in capsule controls as floating drawers with scrim and `Escape` close.
/// - Omitting `sidebar_open` uses an internal state signal so drawers/columns stay interactive.
/// - Columns are separated by surface tone / hairline rather than heavy hard borders.
#[component]
pub fn GlassNavigationSplitView(
    #[prop(optional)] sidebar_open: Option<Signal<bool>>,
    #[prop(optional)] on_sidebar_open_change: Option<Callback<bool>>,
    #[prop(optional, default = 240.0)] sidebar_width: f64,
    #[prop(optional, default = 300.0)] content_width: f64,
    #[prop(optional)] sidebar: Option<ChildrenFn>,
    #[prop(optional)] content: Option<ChildrenFn>,
    detail: ChildrenFn,
    #[prop(into, optional)] class: String,
) -> impl IntoView {
    let cls = if class.is_empty() {
        "g-nav-split".to_string()
    } else {
        format!("g-nav-split {class}")
    };
    let style = format!(
        "--gd-split-sidebar-w: {:.0}px; --gd-split-content-w: {:.0}px;",
        sidebar_width.clamp(160.0, 420.0),
        content_width.clamp(200.0, 520.0)
    );

    let has_sidebar = sidebar.is_some();
    let has_content = content.is_some();

    let internal_sidebar_open = RwSignal::new(true);
    let internal_content_open = RwSignal::new(true);
    let drawer_sidebar = RwSignal::new(false);
    let drawer_content = RwSignal::new(false);
    let mode = RwSignal::new("wide");

    let effective_sidebar_open = Signal::derive(move || {
        sidebar_open
            .map(|s| s.get())
            .unwrap_or_else(|| internal_sidebar_open.get())
    });

    let wrapper_ref = NodeRef::<leptos::html::Div>::new();
    let measure_mode = Rc::new(move || {
        if let Some(el) = wrapper_ref.get() {
            let m = split_mode_for_width(el.client_width() as f64);
            if mode.get_untracked() != m {
                mode.set(m);
            }
        }
    });

    Effect::new({
        let measure_mode = measure_mode.clone();
        move |_| {
            measure_mode();
        }
    });
    let resize_listener = window_event_listener(leptos::ev::resize, move |_| measure_mode());
    on_cleanup(move || resize_listener.remove());

    let toggle_sidebar = move || {
        let w = wrapper_ref
            .get()
            .map(|el| el.client_width() as f64)
            .unwrap_or(1280.0);
        if w >= 1100.0 {
            let next = !effective_sidebar_open.get_untracked();
            internal_sidebar_open.set(next);
            if let Some(cb) = on_sidebar_open_change {
                cb.run(next);
            }
        } else {
            let next = !drawer_sidebar.get_untracked();
            drawer_sidebar.set(next);
            if next {
                drawer_content.set(false);
            }
        }
    };

    let toggle_content = move || {
        let w = wrapper_ref
            .get()
            .map(|el| el.client_width() as f64)
            .unwrap_or(1280.0);
        if w >= 720.0 {
            let next = !internal_content_open.get_untracked();
            internal_content_open.set(next);
        } else {
            let next = !drawer_content.get_untracked();
            drawer_content.set(next);
            if next {
                drawer_sidebar.set(false);
            }
        }
    };

    // Escape closes open split drawers (only when one is open).
    let esc_listener = window_event_listener(leptos::ev::keydown, move |ev: ev::KeyboardEvent| {
        if ev.key() == "Escape"
            && (drawer_sidebar.get_untracked() || drawer_content.get_untracked())
        {
            ev.prevent_default();
            drawer_sidebar.set(false);
            drawer_content.set(false);
        }
    });
    on_cleanup(move || esc_listener.remove());

    let close_drawers = move || {
        drawer_sidebar.set(false);
        drawer_content.set(false);
    };

    let sidebar_drawer_close_label = move || if is_en_locale() { "Close sidebar" } else { "关闭侧栏" };
    let content_drawer_close_label = move || if is_en_locale() { "Close list" } else { "关闭列表" };

    view! {
        <div
            class="g-nav-split-wrap"
            style=style
            node_ref=wrapper_ref
            data-split-mode=move || mode.get()
            on:transitionend=move |_| {}
        >
            <div
                class=cls
                data-sidebar-open=move || if effective_sidebar_open.get() { "true" } else { "false" }
                data-content-open=move || if internal_content_open.get() { "true" } else { "false" }
                data-drawer-sidebar=move || if drawer_sidebar.get() { "true" } else { "false" }
                data-drawer-content=move || if drawer_content.get() { "true" } else { "false" }
            >
                {sidebar.map(|render_sidebar| view! {
                    <aside class="g-nav-split__sidebar" data-glass-tone="pane">
                        <div class="g-nav-split__drawer-bar">
                            <button
                                type="button"
                                class="g-nav-split__drawer-close"
                                aria-label=sidebar_drawer_close_label
                                on:click=move |_| drawer_sidebar.set(false)
                            >
                                <Icon name=IconName::X size=14 />
                            </button>
                        </div>
                        <div class="g-nav-split__col-body">{render_sidebar()}</div>
                    </aside>
                })}
                {content.map(|render_content| view! {
                    <section class="g-nav-split__content" data-glass-tone="pane">
                        <div class="g-nav-split__drawer-bar">
                            <button
                                type="button"
                                class="g-nav-split__drawer-close"
                                aria-label=content_drawer_close_label
                                on:click=move |_| drawer_content.set(false)
                            >
                                <Icon name=IconName::X size=14 />
                            </button>
                        </div>
                        <div class="g-nav-split__col-body">{render_content()}</div>
                    </section>
                })}
                <main class="g-nav-split__detail">
                    <div class="g-nav-split__controls" data-tauri-drag-region="false">
                        {has_sidebar.then(|| view! {
                            <GlassSurface kind=GlassSurfaceKind::Capsule class="g-nav-split__ctrl-glass">
                                <IconButton
                                    icon=IconName::PANEL_LEFT
                                    label=if is_en_locale() { "Toggle sidebar" } else { "切换侧栏" }
                                    variant=IconButtonVariant::Plain
                                    on_click=Callback::new(move |_| toggle_sidebar())
                                />
                            </GlassSurface>
                        })}
                        {has_content.then(|| view! {
                            <GlassSurface kind=GlassSurfaceKind::Capsule class="g-nav-split__ctrl-glass">
                                <IconButton
                                    icon=IconName::COLUMNS_2
                                    label=if is_en_locale() { "Toggle list column" } else { "切换列表栏" }
                                    variant=IconButtonVariant::Plain
                                    on_click=Callback::new(move |_| toggle_content())
                                />
                            </GlassSurface>
                        })}
                    </div>
                    <div class="g-nav-split__detail-body">{detail()}</div>
                </main>
                {move || {
                    (drawer_sidebar.get() || drawer_content.get()).then(|| view! {
                        <div
                            class="g-nav-split__scrim"
                            aria-hidden="true"
                            on:click=move |_| close_drawers()
                        ></div>
                    })
                }}
            </div>
        </div>
    }
}

// ============================================================================
// 2. GlassNavigationStack (Declarative path-based navigation stack)
// ============================================================================

/// One pushed route entry on a [`GlassNavigationStack`].
///
/// Fields stay public for struct-literal compatibility; `GlassNavEntry::new(id, title)`
/// is the concise constructor for business code.
#[derive(Clone, Debug, PartialEq, Eq)]
pub struct GlassNavEntry {
    pub id: String,
    pub title: String,
}

impl GlassNavEntry {
    pub fn new(id: impl Into<String>, title: impl Into<String>) -> Self {
        Self {
            id: id.into(),
            title: title.into(),
        }
    }
}

fn pop_navigation_entry(path: &RwSignal<Vec<GlassNavEntry>>) {
    path.update(|entries| {
        entries.pop();
    });
}

/// Declarative path-based navigation stack with real route rendering.
///
/// - `path` is a `RwSignal<Vec<GlassNavEntry>>`. When empty, renders root `children()`.
///   When non-empty and `render` is supplied, renders `render(top_entry)` reactively as
///   `path` changes (keyed by entry `id` so pushed pages mount/unmount cleanly with a
///   directional slide+fade transition). When `render` is omitted, falls back to `children()`.
/// - Floating glass back capsule triggers `on_pop` if given, otherwise pops `path` directly.
/// - `Alt+Left` on window pops when `can_go_back` (listener cleaned up on unmount).
///
/// # Example
/// ```ignore
/// let path = RwSignal::new(Vec::<GlassNavEntry>::new());
/// view! {
///     <GlassNavigationStack
///         path=path
///         root_title="首页"
///         render=Callback::new(move |entry: GlassNavEntry| -> leptos::prelude::AnyView {
///             view! { <div class="detail-page">{entry.title}</div> }.into_any()
///         })
///     >
///         <button on:click=move |_| path.update(|p| p.push(GlassNavEntry::new("detail", "详情")))>
///             "打开详情"
///         </button>
///     </GlassNavigationStack>
/// }
/// ```
#[component]
pub fn GlassNavigationStack(
    path: RwSignal<Vec<GlassNavEntry>>,
    #[prop(into, optional)] root_title: MaybeProp<String>,
    #[prop(optional)] on_pop: Option<Callback<()>>,
    #[prop(optional)] render: Option<Callback<GlassNavEntry, leptos::prelude::AnyView>>,
    children: Children,
    #[prop(into, optional)] class: String,
) -> impl IntoView {
    let cls = if class.is_empty() {
        "g-nav-stack".to_string()
    } else {
        format!("g-nav-stack {class}")
    };

    let current_title = move || {
        path.with(|entries| {
            entries
                .last()
                .map(|e| e.title.clone())
                .or_else(|| root_title.get())
                .unwrap_or_default()
        })
    };

    let can_go_back = move || path.with(|entries| !entries.is_empty());

    let back_label = move || if is_en_locale() { "Back" } else { "返回" };

    let do_pop = move || match on_pop {
        Some(cb) => cb.run(()),
        None => pop_navigation_entry(&path),
    };

    let key_listener = window_event_listener(leptos::ev::keydown, move |ev: ev::KeyboardEvent| {
        if ev.alt_key() && ev.key() == "ArrowLeft" && can_go_back() {
            ev.prevent_default();
            do_pop();
        }
    });
    on_cleanup(move || key_listener.remove());

    // Track push vs pop direction for CSS enter animation.
    let prev_depth = RwSignal::new(path.get_untracked().len());
    let nav_dir = RwSignal::new("push");
    Effect::new(move |_| {
        let len = path.get().len();
        let prev = prev_depth.get_untracked();
        if len != prev {
            prev_depth.set(len);
            nav_dir.set(if len < prev { "pop" } else { "push" });
        }
    });

    view! {
        <div class=cls>
            <header class="g-nav-stack__bar">
                <Show when=can_go_back>
                    <GlassSurface kind=GlassSurfaceKind::Capsule class="g-nav-stack__back-glass">
                        <button
                            type="button"
                            class="g-nav-stack__back"
                            aria-label=back_label
                            on:click=move |_| do_pop()
                        >
                            <Icon name=IconName::CHEVRON_LEFT size=14 />
                            <span>{back_label}</span>
                        </button>
                    </GlassSurface>
                </Show>
                <span class="g-nav-stack__title">{current_title}</span>
            </header>
            <div class="g-nav-stack__body">
                // Root stays mounted (children is FnOnce); hidden while a rendered route is active.
                <div
                    class="g-nav-stack__root"
                    data-hidden=move || {
                        let root_active = path.get().is_empty() || render.is_none();
                        if root_active { "false" } else { "true" }
                    }
                >
                    {children()}
                </div>
                {move || render.map(|render_cb| view! {
                    <For
                        each=move || path.get().last().cloned()
                        key=|entry| entry.id.clone()
                        children=move |entry| {
                            view! {
                                <div class="g-nav-stack__page" data-dir=move || nav_dir.get()>
                                    {render_cb.run(entry)}
                                </div>
                            }
                        }
                    />
                })}
            </div>
        </div>
    }
}

// ============================================================================
// 3. GlassInspector (SwiftUI `.inspector(isPresented:)` trailing panel)
// ============================================================================

#[component]
pub fn GlassInspector(
    is_presented: Signal<bool>,
    #[prop(optional)] on_close: Option<Callback<()>>,
    #[prop(into, optional)] title: MaybeProp<String>,
    #[prop(optional, default = 280.0)] width: f64,
    inspector: ChildrenFn,
    children: Children,
    #[prop(into, optional)] class: String,
) -> impl IntoView {
    let cls = if class.is_empty() {
        "g-inspector-host".to_string()
    } else {
        format!("g-inspector-host {class}")
    };
    let style = format!("--gd-inspector-w: {:.0}px;", width.clamp(220.0, 480.0));
    let close_label = move || if is_en_locale() { "Close Inspector" } else { "关闭检查器" };

    view! {
        <div class=cls style=style>
            <div class="g-inspector-host__main">{children()}</div>
            <Show when=move || is_presented.get()>
                <aside class="g-inspector-host__pane" aria-label=move || title.get().unwrap_or_else(|| "Inspector".to_string())>
                    <div class="g-inspector-host__header">
                        <span class="g-nav-stack__title">
                            {move || title.get().unwrap_or_default()}
                        </span>
                        {on_close.map(|cb| {
                            view! {
                                <button
                                    type="button"
                                    class="g-nav-stack__back"
                                    aria-label=close_label
                                    on:click=move |_| cb.run(())
                                >
                                    <Icon name=IconName::X size=14 />
                                </button>
                            }
                        })}
                    </div>
                    {inspector()}
                </aside>
            </Show>
        </div>
    }
}

// ============================================================================
// 4. GlassTabBar (Floating Liquid Glass capsule + optional detached circle action)
// ============================================================================

#[derive(Clone, Debug, PartialEq, Eq)]
pub struct GlassTabBarItem {
    pub id: String,
    pub label: String,
    pub icon: Option<IconName>,
}

impl GlassTabBarItem {
    pub fn new(id: impl Into<String>, label: impl Into<String>) -> Self {
        Self {
            id: id.into(),
            label: label.into(),
            icon: None,
        }
    }

    pub fn icon(mut self, icon: IconName) -> Self {
        self.icon = Some(icon);
        self
    }
}

fn focus_tab_button(list_el: &web_sys::HtmlElement, target_id: &str) {
    if let Ok(list) = list_el.query_selector_all("[role='tab']") {
        for i in 0..list.length() {
            if let Some(node) = list.item(i) {
                if let Ok(el) = node.dyn_into::<web_sys::HtmlElement>() {
                    if el.get_attribute("data-tab-id").as_deref() == Some(target_id) {
                        let _ = el.focus();
                        return;
                    }
                }
            }
        }
    }
}

fn place_tabbar_indicator(list_ref: NodeRef<leptos::html::Div>) {
    let Some(list_el) = list_ref.get_untracked() else { return };
    let Ok(Some(active)) = list_el.query_selector("[role='tab'][aria-selected='true']") else {
        return;
    };
    let Ok(active_html) = active.dyn_into::<web_sys::HtmlElement>() else { return };
    let x = active_html.offset_left();
    let w = active_html.offset_width();
    let style = web_sys::HtmlElement::style(&list_el);
    let _ = style.set_property("--gd-ind-x", &format!("{x}px"));
    let _ = style.set_property("--gd-ind-w", &format!("{w}px"));
    let _ = list_el.set_attribute("data-ind-ready", "true");
}

/// 展开/收起过渡期间逐帧锁死滑块位置与宽度到当前选中按钮，防止滞后 CSS transition 导致左右乱飘。
fn track_tabbar_indicator(
    list_ref: NodeRef<leptos::html::Div>,
    gen: Rc<std::cell::Cell<u32>>,
    duration_ms: f64,
) {
    let my_gen = gen.get().wrapping_add(1);
    gen.set(my_gen);
    let Some(win) = web_sys::window() else {
        place_tabbar_indicator(list_ref);
        return;
    };
    if let Some(list_el) = list_ref.get_untracked() {
        let _ = list_el.set_attribute("data-ind-tracking", "true");
    }
    let start = js_sys::Date::now();
    let step: Rc<std::cell::RefCell<Option<wasm_bindgen::closure::Closure<dyn FnMut()>>>> =
        Rc::new(std::cell::RefCell::new(None));
    let step_clone = step.clone();
    let gen_clone = gen.clone();
    let cb = wasm_bindgen::closure::Closure::<dyn FnMut()>::new(move || {
        if gen_clone.get() != my_gen {
            step_clone.borrow_mut().take();
            return;
        }
        place_tabbar_indicator(list_ref);
        if js_sys::Date::now() - start >= duration_ms {
            if let Some(list_el) = list_ref.get_untracked() {
                let _ = list_el.remove_attribute("data-ind-tracking");
            }
            step_clone.borrow_mut().take();
            return;
        }
        if let Some(w) = web_sys::window() {
            if let Some(ref closure) = *step_clone.borrow() {
                let _ = w.request_animation_frame(closure.as_ref().unchecked_ref());
            }
        }
    });
    let func = cb.as_ref().unchecked_ref::<js_sys::Function>().clone();
    *step.borrow_mut() = Some(cb);
    let _ = win.request_animation_frame(&func);
}

/// Floating Liquid Glass tab bar with sliding capsule selection indicator,
/// WAI-ARIA keyboard navigation, optional `auto_minimize` (SwiftUI 27
/// `toolbarMinimizationBehavior(.onScrollDown)` mapping) and an optional detached
/// prominent accent circle action.
///
/// Minimal declaration needs only **2 required props**: `items` + `selected` (`RwSignal<String>`).
/// Omitting `on_select` updates `selected` directly; providing `on_select` also runs your callback.
///
/// - `auto_minimize = true` (default false): listens (capture phase, cleaned up on unmount)
///   to scroll events on window/scroll ancestors. Scrolling **down** past a threshold
///   minimizes the capsule to compact icon circles; scrolling **up** or reaching top/bottom
///   scroll edges restores full labels smoothly. Reduced-motion disables transition via CSS.
/// - Selection indicator position/size is measured from the selected tab's
///   `offsetLeft` / `offsetWidth` into `--gd-ind-x` / `--gd-ind-w` CSS vars.
/// - `ArrowLeft` / `ArrowRight` wrap and move both selection and DOM focus; `Home`/`End` jump.
/// - `minimized=true` smoothly collapses labels via width/opacity (not `display:none`),
///   and every tab button always carries `aria-label=label`.
#[component]
pub fn GlassTabBar(
    #[prop(into)] items: Signal<Vec<GlassTabBarItem>>,
    #[prop(into)] selected: RwSignal<String>,
    #[prop(optional)] on_select: Option<Callback<String>>,
    #[prop(into, optional, default = Signal::derive(|| false))] minimized: Signal<bool>,
    #[prop(optional)] auto_minimize: bool,
    #[prop(optional)] prominent_icon: Option<IconName>,
    #[prop(into, optional)] prominent_label: MaybeProp<String>,
    #[prop(optional)] on_prominent_click: Option<Callback<()>>,
    #[prop(into, optional)] class: String,
) -> impl IntoView {
    let cls = if class.is_empty() {
        "g-tabbar".to_string()
    } else {
        format!("g-tabbar {class}")
    };

    let list_ref = NodeRef::<leptos::html::Div>::new();
    let root_ref = NodeRef::<leptos::html::Div>::new();
    let auto_min = RwSignal::new(false);
    let fw_min = use_context::<FrameworkBarMinimization>();
    let is_minimized = Signal::derive(move || {
        minimized.get() || auto_min.get() || fw_min.map(|m| m.0.get()).unwrap_or(false)
    });

    let select_item = move |id: String| {
        selected.set(id.clone());
        if let Some(cb) = on_select {
            cb.run(id);
        }
    };

    let track_gen = Rc::new(std::cell::Cell::new(0u32));
    let effect_track_gen = track_gen.clone();
    let prev_min = StoredValue::new_local(Option::<bool>::None);

    // 切换选中项 / 列表变动：保留丝滑 CSS 滑动过渡（不进入 tracking 模式）；
    // 展开/收起状态变动：逐帧 rAF 锁定指示器与选中项 1:1 贴合，杜绝左右乱飘。
    Effect::new(move |_| {
        let _ = selected.get();
        let _ = items.get();
        let cur_min = is_minimized.get();
        let prev = prev_min.get_value();
        prev_min.set_value(Some(cur_min));
        match prev {
            Some(p) if p != cur_min => {
                track_tabbar_indicator(list_ref, effect_track_gen.clone(), 380.0);
            }
            _ => {
                // 若正在展开/收起，交由 rAF 追踪循环更新，避免打断
                place_tabbar_indicator(list_ref);
            }
        }
    });

    // 窗口尺寸变动时重新贴合（不触发多余滑动飘移）
    let resize_track_gen = track_gen.clone();
    let resize_listener = window_event_listener(leptos::ev::resize, move |_| {
        track_tabbar_indicator(list_ref, resize_track_gen.clone(), 60.0);
    });
    on_cleanup(move || resize_listener.remove());

    // Scroll-driven minimization (toolbarMinimizationBehavior(.onScrollDown)).
    // 处于 GlassFrameworkApp 内建接管 context 下时跳过本组件旧的 window listener，避免重复/串扰。
    let scroll_listener = StoredValue::new_local(None::<GlobalListener>);
    if auto_minimize && fw_min.is_none() {
        let last_top = Rc::new(std::cell::Cell::new(None::<f64>));

        let find_scroller = Rc::new(move || -> Option<web_sys::Element> {
            let mut cur = root_ref.get_untracked().and_then(|r| r.parent_element());
            while let Some(el) = cur {
                if let Some(win) = web_sys::window() {
                    if let Ok(Some(cs)) = win.get_computed_style(&el) {
                        let oy = cs.get_property_value("overflow-y").unwrap_or_default();
                        if (oy == "auto" || oy == "scroll") && el.scroll_height() > el.client_height() + 4 {
                            return Some(el);
                        }
                    }
                }
                cur = el.parent_element();
            }
            None
        });

        let down_acc = Rc::new(std::cell::Cell::new(0.0_f64));
        let l = listen_window("scroll", true, move |ev| {
            // 底部悬浮栏挂在 .l-main 下而非 .l-stage 内部，祖先链找不到内容滚动容器；
            // 优先取触发本次 scroll 事件的实际滚动元素（捕获阶段 target 即滚动容器）。
            let target_scroller = ev
                .target()
                .and_then(|t| t.dyn_into::<web_sys::Element>().ok())
                .filter(|el| {
                    web_sys::window()
                        .and_then(|w| w.get_computed_style(el).ok().flatten())
                        .map(|cs| {
                            let oy = cs.get_property_value("overflow-y").unwrap_or_default();
                            (oy == "auto" || oy == "scroll")
                                && el.scroll_height() > el.client_height() + 4
                        })
                        .unwrap_or(false)
                });
            let scroller = target_scroller.or_else(|| find_scroller());
            let (st, near_edge) = match &scroller {
                Some(el) => {
                    let top = el.scroll_top() as f64;
                    let bottom_edge =
                        top + el.client_height() as f64 >= el.scroll_height() as f64 - 4.0;
                    (top, top <= 4.0 || bottom_edge)
                }
                None => {
                    let win = web_sys::window();
                    let top = win.as_ref().map(|w| w.scroll_y().unwrap_or(0.0)).unwrap_or(0.0);
                    (top, top <= 4.0)
                }
            };
            let prev = last_top.get().unwrap_or(0.0);
            if (st - prev).abs() < 0.5 {
                return;
            }
            last_top.set(Some(st));
            let delta = st - prev;
            if near_edge || delta < -1.0 {
                down_acc.set(0.0);
                if auto_min.get_untracked() {
                    auto_min.set(false);
                }
            } else if delta > 0.0 {
                let acc = if delta >= 8.0 { delta } else { down_acc.get() + delta };
                down_acc.set(acc);
                if acc > 24.0 && !auto_min.get_untracked() {
                    auto_min.set(true);
                }
            }
        });
        scroll_listener.set_value(l);
    }
    on_cleanup(move || scroll_listener.set_value(None));

    let on_keydown = move |ev: ev::KeyboardEvent| {
        let all = items.get_untracked();
        if all.is_empty() {
            return;
        }
        let cur = selected.get_untracked();
        let cur_idx = all.iter().position(|i| i.id == cur).unwrap_or(0);
        let next_idx = match ev.key().as_str() {
            "ArrowRight" => (cur_idx + 1) % all.len(),
            "ArrowLeft" => {
                if cur_idx == 0 {
                    all.len() - 1
                } else {
                    cur_idx - 1
                }
            }
            "Home" => 0,
            "End" => all.len() - 1,
            _ => return,
        };
        ev.prevent_default();
        let next_id = all[next_idx].id.clone();
        select_item(next_id.clone());
        if let Some(list_el) = list_ref.get() {
            focus_tab_button(&list_el, &next_id);
        }
    };

    let default_prominent_label = move || {
        let custom = prominent_label.get().unwrap_or_default();
        if custom.is_empty() {
            if is_en_locale() { "New" } else { "新建" }.to_string()
        } else {
            custom
        }
    };

    view! {
        <div
            class=cls
            node_ref=root_ref
            data-minimized=move || if is_minimized.get() { "true" } else { "false" }
            data-auto-minimize=if auto_minimize || fw_min.is_some() { "true" } else { "false" }
        >
            <GlassSurface kind=GlassSurfaceKind::Capsule class="g-tabbar__pill">
                <div
                    class="g-tabbar__list"
                    role="tablist"
                    node_ref=list_ref
                    on:keydown=on_keydown
                >
                    <div class="g-tabbar__indicator" aria-hidden="true"></div>
                    <For
                        each=move || items.get()
                        key=|item| item.id.clone()
                        children=move |item| {
                            let id = item.id.clone();
                            let id_click = item.id.clone();
                            let label = item.label.clone();
                            let is_active = Signal::derive(move || selected.get() == id);
                            view! {
                                <button
                                    type="button"
                                    role="tab"
                                    class="g-tabbar__item"
                                    data-tab-id={item.id.clone()}
                                    aria-label={label.clone()}
                                    aria-selected=move || if is_active.get() { "true" } else { "false" }
                                    tabindex=move || if is_active.get() { "0" } else { "-1" }
                                    on:click=move |_| select_item(id_click.clone())
                                >
                                    {item.icon.map(|ic| view! { <span class="g-tabbar__icon"><Icon name=ic size=16 /></span> })}
                                    <span class="g-tabbar__label">{label.clone()}</span>
                                </button>
                            }
                        }
                    />
                </div>
            </GlassSurface>
            {prominent_icon.map(|ic| {
                view! {
                    <GlassSurface kind=GlassSurfaceKind::Capsule circle=true interactive=true class="g-tabbar__prominent-glass">
                        <button
                            type="button"
                            class="g-tabbar__prominent"
                            aria-label={default_prominent_label()}
                            title={default_prominent_label()}
                            on:click=move |_| {
                                if let Some(cb) = on_prominent_click {
                                    cb.run(());
                                }
                            }
                        >
                            <Icon name=ic size=18 />
                        </button>
                    </GlassSurface>
                }
            })}
        </div>
    }
}

/// Bottom bar group pairing a floating capsule bar with an optional attached accessory
/// directly above it — SwiftUI 27 `tabViewBottomAccessory` mapping.
///
/// Renders a centered vertical flex group (`accessory` above `children`) with a constant
/// token gap so the accessory moves smoothly with the capsule as it minimizes or expands.
/// Place inside `GlassFrameworkApp::bottom_bar` for automatic bottom-edge floating placement
/// and automatic scroll-content bottom safe inset, or inside any layout container.
#[component]
pub fn GlassBottomBar(
    /// Optional attached accessory (mini player / status strip) rendered right above the bar.
    #[prop(optional)]
    accessory: Option<ChildrenFn>,
    #[prop(into, optional)] class: String,
    /// The floating bar itself (typically `GlassTabBar` or `Capsule`).
    children: Children,
) -> impl IntoView {
    let cls = if class.is_empty() {
        "g-bottom-bar".to_string()
    } else {
        format!("g-bottom-bar {class}")
    };
    view! {
        <div class=cls>
            {accessory.map(|acc| view! {
                <div class="g-bottom-bar__accessory">{acc()}</div>
            })}
            <div class="g-bottom-bar__main">{children()}</div>
        </div>
    }
}

// ============================================================================
// 5. GlassCommandPalette (Spotlight Ctrl+K / ⌘K Liquid Glass palette)
// ============================================================================

#[derive(Clone, Debug, PartialEq, Eq)]
pub struct GlassCommandAction {
    pub id: String,
    pub title: String,
    pub subtitle: Option<String>,
    pub shortcut: Option<String>,
    pub icon: Option<IconName>,
}

impl GlassCommandAction {
    pub fn new(id: impl Into<String>, title: impl Into<String>) -> Self {
        Self {
            id: id.into(),
            title: title.into(),
            subtitle: None,
            shortcut: None,
            icon: None,
        }
    }

    pub fn subtitle(mut self, subtitle: impl Into<String>) -> Self {
        self.subtitle = Some(subtitle.into());
        self
    }

    pub fn shortcut(mut self, shortcut: impl Into<String>) -> Self {
        self.shortcut = Some(shortcut.into());
        self
    }

    pub fn icon(mut self, icon: IconName) -> Self {
        self.icon = Some(icon);
        self
    }
}

fn palette_default_open() -> Signal<bool> {
    Signal::derive(|| false)
}
fn palette_noop_close() -> Callback<()> {
    Callback::new(|()| {})
}
fn palette_noop_exec() -> Callback<String> {
    Callback::new(|_: String| {})
}

/// Spotlight-style Liquid Glass command palette (`Ctrl+K` / `⌘K` toggles globally).
///
/// - Rendered via `<Portal>` to `document.body` (escapes transform/backdrop containing blocks).
/// - Registered in `OverlayHost` (`OverlayKind::Dialog`): `Esc` dismiss and `Tab` focus trap
///   are arbitrated by the shared stack (not duplicated locally); z-index comes from `host.z(id)`
///   and scrim uses the `--scrim` token. Focus is returned to the pre-open element on close.
/// - Global `Ctrl+K` / `⌘K` listener on window toggles palette. With a `RwSignal<bool>` passed as
///   `open`, pass `on_open_change` too (e.g. `Callback::new(move |v| open_rw.set(v))`) so external
///   state stays in sync; internal effective open state also tracks so it works standalone.
/// - `ArrowUp`/`ArrowDown` wrap, `Enter` executes active action and closes. Unique DOM ids per
///   instance (`next_id`) prevent multi-instance conflicts. Localized text.
#[component]
pub fn GlassCommandPalette(
    #[prop(into, optional, default = palette_default_open())] open: Signal<bool>,
    #[prop(optional, default = palette_noop_close())] on_close: Callback<()>,
    #[prop(into)] actions: Signal<Vec<GlassCommandAction>>,
    #[prop(optional, default = palette_noop_exec())] on_execute: Callback<String>,
    #[prop(optional)] on_open_change: Option<Callback<bool>>,
    #[prop(into, optional)] placeholder: MaybeProp<String>,
    #[prop(optional, default = true)] global_hotkey: bool,
) -> impl IntoView {
    let host = OverlayHost::use_or_provide();
    let (query, set_query) = signal(String::new());
    let active_id = RwSignal::new(Option::<String>::None);
    let input_ref = NodeRef::<leptos::html::Input>::new();
    let panel_ref = NodeRef::<leptos::html::Div>::new();
    let layer: RwSignal<Option<OverlayId>> = RwSignal::new(None);

    let instance_id = next_id("gd-cmd");
    let instance_id_sv = StoredValue::new(instance_id.clone());
    let listbox_id = StoredValue::new(format!("{instance_id}-listbox"));
    let listbox_id_for_input = StoredValue::new(format!("{instance_id}-listbox"));

    // Internal effective open so Ctrl+K works even when `open` is a static/derived Signal.
    let internal_open = RwSignal::new(open.get_untracked());
    let prev_external_open = RwSignal::new(open.get_untracked());
    Effect::new(move |_| {
        let ext = open.get();
        if ext != prev_external_open.get_untracked() {
            prev_external_open.set(ext);
            internal_open.set(ext);
        }
    });
    let effective_open = Signal::derive(move || internal_open.get());

    let open_palette = move || {
        internal_open.set(true);
        if let Some(cb) = on_open_change {
            cb.run(true);
        }
    };
    let request_close = move || {
        if !effective_open.get_untracked() {
            return;
        }
        internal_open.set(false);
        on_close.run(());
        if let Some(cb) = on_open_change {
            cb.run(false);
        }
    };

    // Global Ctrl+K / ⌘K shortcut.
    let key_listener = window_event_listener(leptos::ev::keydown, move |ev: ev::KeyboardEvent| {
        if !global_hotkey { return; }
        if (ev.ctrl_key() || ev.meta_key()) && ev.key().eq_ignore_ascii_case("k") {
            ev.prevent_default();
            ev.stop_propagation();
            if effective_open.get_untracked() {
                request_close();
            } else {
                open_palette();
            }
        }
    });
    on_cleanup(move || key_listener.remove());

    // dismiss 必须在组件作用域创建，不能放进 Effect：Effect 重跑会 dispose 内部新建的
    // StoredValue（Callback 底层即 StoredValue<Arc<..>>），导致 OverlayHost 持有失效句柄后 Esc 无效。
    let dismiss_cb = Callback::new(move |_| request_close());

    // Push/remove overlay stack entry, bind focus trap + focus return, focus input.
    Effect::new(move |_| {
        let is_open = effective_open.get();
        if is_open {
            if layer.get_untracked().is_none() {
                let id = host.push(OverlayKind::Dialog, dismiss_cb);
                layer.set(Some(id));
            }
            if let (Some(id), Some(el)) = (layer.get_untracked(), panel_ref.get()) {
                host.bind(id, el.into());
            }
            set_query.set(String::new());
            if let Some(input) = input_ref.get() {
                let _ = input.focus();
            }
        } else {
            if let Some(id) = layer.get_untracked() {
                host.remove(id);
                layer.set(None);
            }
            set_query.set(String::new());
            active_id.set(None);
        }
    });
    on_cleanup({
        move || {
            if let Some(id) = layer.get_untracked() {
                host.remove(id);
                layer.set(None);
            }
        }
    });

    let filtered = Signal::derive(move || {
        let q = query.get().trim().to_lowercase();
        actions
            .get()
            .into_iter()
            .filter(|a| {
                if q.is_empty() {
                    return true;
                }
                a.title.to_lowercase().contains(&q)
                    || a.subtitle
                        .as_deref()
                        .map(|s| s.to_lowercase().contains(&q))
                        .unwrap_or(false)
            })
            .collect::<Vec<_>>()
    });

    Effect::new(move |_| {
        let items = filtered.get();
        let current = active_id.get_untracked();
        let still_present = current
            .as_deref()
            .map(|cid| items.iter().any(|a| a.id == cid))
            .unwrap_or(false);
        if !still_present {
            active_id.set(items.first().map(|a| a.id.clone()));
        }
    });

    let default_placeholder = move || {
        placeholder.get().unwrap_or_else(|| {
            if is_en_locale() {
                "Search commands or jump to…".to_string()
            } else {
                "搜索命令或跳转…".to_string()
            }
        })
    };

    let empty_text = move || {
        if is_en_locale() {
            t().no_results.to_string()
        } else {
            "未找到匹配的命令".to_string()
        }
    };

    let dialog_label = move || {
        if is_en_locale() {
            "Command palette"
        } else {
            "命令面板"
        }
    };

    let execute_active = move || {
        let items = filtered.get_untracked();
        if let Some(cid) = active_id.get_untracked() {
            if items.iter().any(|a| a.id == cid) {
                on_execute.run(cid);
                request_close();
            }
        }
    };

    let on_keydown = move |ev: ev::KeyboardEvent| {
        let items = filtered.get_untracked();
        match ev.key().as_str() {
            "ArrowDown" => {
                ev.prevent_default();
                if items.is_empty() {
                    return;
                }
                let cur_pos = active_id
                    .get_untracked()
                    .and_then(|cid| items.iter().position(|a| a.id == cid))
                    .unwrap_or(items.len() - 1);
                let next_pos = (cur_pos + 1) % items.len();
                active_id.set(Some(items[next_pos].id.clone()));
            }
            "ArrowUp" => {
                ev.prevent_default();
                if items.is_empty() {
                    return;
                }
                let cur_pos = active_id
                    .get_untracked()
                    .and_then(|cid| items.iter().position(|a| a.id == cid))
                    .unwrap_or(0);
                let next_pos = if cur_pos == 0 { items.len() - 1 } else { cur_pos - 1 };
                active_id.set(Some(items[next_pos].id.clone()));
            }
            "Enter" => {
                ev.prevent_default();
                execute_active();
            }
            // Escape and Tab are handled once by OverlayHost's document-level arbiter.
            _ => {}
        }
    };

    view! {
        <Portal>
            <Show when=move || effective_open.get()>
                <div
                    class="c-dialog-scrim g-cmd-scrim"
                    data-palette-id=instance_id_sv.get_value()
                    style=move || {
                        let z = layer
                            .get()
                            .map(|id| host.z(id))
                            .unwrap_or_else(|| OverlayKind::Dialog.base_z());
                        format!("z-index:{z};")
                    }
                    on:pointerdown=move |ev| {
                        if ev.target() == ev.current_target() {
                            request_close();
                        }
                    }
                >
                    <div
                        class="g-cmd-panel-wrap"
                        node_ref=panel_ref
                        role="dialog"
                        aria-modal="true"
                        aria-label=dialog_label
                        on:keydown=on_keydown
                    >
                        <GlassSurface kind=GlassSurfaceKind::Sheet class="g-cmd-panel">
                            <div class="g-cmd-input-row">
                                <span class="g-cmd-input-icon" aria-hidden="true">
                                    <Icon name=IconName::SEARCH size=16 />
                                </span>
                                <input
                                    node_ref=input_ref
                                    type="text"
                                    role="combobox"
                                    aria-expanded="true"
                                    aria-controls=listbox_id_for_input.get_value()
                                    aria-activedescendant={move || {
                                        active_id.get().and_then(|aid| {
                                            filtered.get().iter().position(|a| a.id == aid)
                                        }).map(|pos| listbox_id_for_input.with_value(|s| format!("{s}-opt-{pos}")))
                                    }}
                                    class="g-cmd-input"
                                    placeholder=default_placeholder
                                    prop:value=move || query.get()
                                    on:input=move |ev| {
                                        set_query.set(event_target_value(&ev));
                                    }
                                />
                            </div>
                            <div id=listbox_id.get_value() class="g-cmd-list" role="listbox">
                                <Show
                                    when=move || !filtered.get().is_empty()
                                    fallback=move || view! {
                                        <div class="g-cmd-empty">{empty_text}</div>
                                    }
                                >
                                    <For
                                        each={move || filtered.get().into_iter().enumerate().collect::<Vec<_>>()}
                                        key=|(_, item)| item.id.clone()
                                        children=move |(idx, item)| {
                                            let id_active = item.id.clone();
                                            let id_hover = item.id.clone();
                                            let id_click = item.id.clone();
                                            let dom_id = listbox_id.with_value(|s| format!("{s}-opt-{idx}"));
                                            let is_selected = Signal::derive(move || active_id.get().as_deref() == Some(id_active.as_str()));
                                            view! {
                                                <button
                                                    id=dom_id
                                                    type="button"
                                                    tabindex="-1"
                                                    role="option"
                                                    class="g-cmd-item"
                                                    aria-selected=move || if is_selected.get() { "true" } else { "false" }
                                                    data-active=move || if is_selected.get() { "true" } else { "false" }
                                                    on:mouseenter=move |_| active_id.set(Some(id_hover.clone()))
                                                    on:click=move |_| {
                                                        on_execute.run(id_click.clone());
                                                        request_close();
                                                    }
                                                >
                                                    <span class="g-cmd-item__main">
                                                        {item.icon.map(|ic| view! { <span class="g-cmd-item__icon"><Icon name=ic size=15 /></span> })}
                                                        <span class="g-cmd-item__text">
                                                            <span class="g-cmd-item__title">{item.title.clone()}</span>
                                                            {item.subtitle.clone().map(|sub| view! {
                                                                <span class="g-cmd-item__sub">{sub}</span>
                                                            })}
                                                        </span>
                                                    </span>
                                                    {item.shortcut.clone().map(|sc| view! {
                                                        <span class="g-cmd-item__shortcut">{sc}</span>
                                                    })}
                                                </button>
                                            }
                                        }
                                    />
                                </Show>
                            </div>
                        </GlassSurface>
                    </div>
                </div>
            </Show>
        </Portal>
    }
}

// ============================================================================
// 6. GlassFormValidator (Cross-platform declarative form validation helper)
// ============================================================================

#[derive(Clone, Default, Debug, PartialEq, Eq)]
pub struct GlassFormValidator {
    errors: BTreeMap<String, String>,
}

impl GlassFormValidator {
    pub fn new() -> Self {
        Self::default()
    }

    pub fn validate_required(&mut self, field: &str, value: &str, message: impl Into<String>) {
        if value.trim().is_empty() {
            self.errors.insert(field.to_string(), message.into());
        } else {
            self.errors.remove(field);
        }
    }

    pub fn validate_rule(
        &mut self,
        field: &str,
        condition: bool,
        message: impl Into<String>,
    ) {
        if !condition {
            self.errors.insert(field.to_string(), message.into());
        } else {
            self.errors.remove(field);
        }
    }

    pub fn error_for(&self, field: &str) -> Option<&str> {
        self.errors.get(field).map(|s| s.as_str())
    }

    pub fn is_valid(&self) -> bool {
        self.errors.is_empty()
    }

    pub fn clear(&mut self) {
        self.errors.clear();
    }
}

/// Reactive extensions on `RwSignal<GlassFormValidator>` for declarative validation UIs.
pub trait GlassFormValidatorExt {
    /// Derived `Signal<Option<String>>` for a single field's error message.
    fn field_error(&self, field: &str) -> Signal<Option<String>>;
    /// Derived `Signal<String>` (empty string when valid) convenient for `FormField::error`.
    fn field_error_text(&self, field: &str) -> Signal<String>;
    /// Derived `Signal<bool>` true while the whole form has no errors.
    fn form_valid(&self) -> Signal<bool>;
    /// Reactive `validate_required` that notifies derived signals when results change.
    fn set_required(&self, field: &str, value: &str, message: &str);
    /// Reactive `validate_rule` that notifies derived signals when results change.
    fn set_rule(&self, field: &str, condition: bool, message: &str);
    /// Reactive `clear` of all validation errors.
    fn clear_errors(&self);
}

impl GlassFormValidatorExt for RwSignal<GlassFormValidator> {
    fn field_error(&self, field: &str) -> Signal<Option<String>> {
        let f = field.to_string();
        let sig = *self;
        Signal::derive(move || sig.get().error_for(&f).map(str::to_string))
    }

    fn field_error_text(&self, field: &str) -> Signal<String> {
        let f = field.to_string();
        let sig = *self;
        Signal::derive(move || sig.get().error_for(&f).unwrap_or("").to_string())
    }

    fn form_valid(&self) -> Signal<bool> {
        let sig = *self;
        Signal::derive(move || sig.get().is_valid())
    }

    fn set_required(&self, field: &str, value: &str, message: &str) {
        self.update(|v| v.validate_required(field, value, message));
    }

    fn set_rule(&self, field: &str, condition: bool, message: &str) {
        self.update(|v| v.validate_rule(field, condition, message));
    }

    fn clear_errors(&self) {
        self.update(|v| v.clear());
    }
}

/// Declarative validated field wrapping [`crate::widgets::form_field::FormField`].
///
/// Automatically binds `validator`'s `field` error signal into `FormField::error`
/// so the default error visual (`data-invalid` + alert text) appears without manual wiring.
#[component]
pub fn GlassValidatedField(
    validator: RwSignal<GlassFormValidator>,
    #[prop(into)] field: String,
    #[prop(into, optional)] label: String,
    #[prop(into, optional)] hint: String,
    #[prop(optional)] required: bool,
    #[prop(optional)] inline: bool,
    children: Children,
) -> impl IntoView {
    let err_signal = validator.field_error_text(&field);
    view! {
        <FormField
            label=label
            hint=hint
            required=required
            inline=inline
            error=err_signal
        >
            {children()}
        </FormField>
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use leptos::reactive::owner::Owner;

    #[test]
    fn validator_tracks_required_and_rules() {
        let mut v = GlassFormValidator::new();
        assert!(v.is_valid());
        v.validate_required("name", "  ", "名称不能为空");
        assert_eq!(v.error_for("name"), Some("名称不能为空"));
        assert!(!v.is_valid());
        v.validate_required("name", "Lumina", "名称不能为空");
        assert_eq!(v.error_for("name"), None);
        v.validate_rule("port", 7000 < 1024, "端口需 >= 1024");
        assert!(!v.is_valid());
        v.validate_rule("port", true, "端口需 >= 1024");
        assert!(v.is_valid());
        v.validate_rule("port", false, "端口需 >= 1024");
        v.clear();
        assert!(v.is_valid());
    }

    #[test]
    fn validator_signal_ext_is_reactive_on_host() {
        let owner = Owner::new();
        owner.set();
        let sig = RwSignal::new(GlassFormValidator::new());
        let err = sig.field_error("email");
        let text = sig.field_error_text("email");
        let valid = sig.form_valid();
        assert!(valid.get());
        assert_eq!(err.get(), None);

        sig.set_required("email", "", "请输入邮箱");
        assert_eq!(err.get().as_deref(), Some("请输入邮箱"));
        assert_eq!(text.get(), "请输入邮箱");
        assert!(!valid.get());

        sig.set_required("email", "a@b.co", "请输入邮箱");
        assert_eq!(err.get(), None);
        assert!(valid.get());
    }

    #[test]
    fn nav_entry_and_pop_logic() {
        let a = GlassNavEntry::new("detail", "详情");
        let b = GlassNavEntry::new("settings", "设置");
        assert_eq!(a.id, "detail");
        assert_eq!(a.title, "详情");
        let owner = Owner::new();
        owner.set();
        let path = RwSignal::new(vec![a.clone(), b.clone()]);
        pop_navigation_entry(&path);
        assert_eq!(path.get(), vec![a]);
        pop_navigation_entry(&path);
        assert!(path.get_untracked().is_empty());
    }

    #[test]
    fn split_mode_breakpoints() {
        assert_eq!(split_mode_for_width(419.0), "narrow");
        assert_eq!(split_mode_for_width(720.0), "medium");
        assert_eq!(split_mode_for_width(1099.0), "medium");
        assert_eq!(split_mode_for_width(1100.0), "wide");
    }
}
