//! High-level declarative Framework entry components (`GlassFrameworkApp`, `GlassScreen`,
//! `GlassSettingsGroup`, `GlassLoadable`, `GlassToolbarActions`).
//!
//! Designed so application developers declare structure & business state and receive
//! Edge-to-Edge unbounded Liquid Glass layout, floating toolbar capsules, theme/overlay/toast
//! hosts, and runtime resource support by default—without writing styling boilerplate.

use std::rc::Rc;

use leptos::portal::Portal;
use leptos::prelude::*;
use leptos::reactive::owner::LocalStorage;
use wasm_bindgen::JsCast;

use crate::base::icon::{Icon, IconName};
use crate::base::install::{install, restore_effects_preference};
use crate::base::i18n::{provide_locale, t, Locale};
use crate::base::overlay::{schedule, schedule_after, listen_window, GlobalListener};
use crate::base::overlay::OverlayHost;
use crate::base::resources::RuntimeResources;
use crate::base::theme::Theme;
use crate::layout::shell::{AppShell, Main, NavColumn, ScrollArea};
use crate::layout::toolbar::{Capsule, Toolbar, ToolbarChrome, ToolbarLead, ToolbarPills, ToolbarTitle};
use crate::widgets::button::{IconButton, IconButtonVariant};
use crate::widgets::menu::{Menu, MenuItem};

fn is_en_locale() -> bool {
    use_context::<RwSignal<Locale, LocalStorage>>()
        .map(|l| l.get() == Locale::En)
        .unwrap_or(false)
}

const COMPACT_BREAKPOINT_PX: f64 = 768.0;

fn is_compact_viewport() -> bool {
    web_sys::window()
        .and_then(|w| w.inner_width().ok())
        .and_then(|v| v.as_f64())
        .map(|w| w < COMPACT_BREAKPOINT_PX)
        .unwrap_or(false)
}

/// ResizeObserver via JS `Reflect` so we do not widen crate-wide `web-sys` features
/// (same approach as `widgets/toolbar_overflow.rs`). Disconnects on Drop.
pub(crate) struct ElementSizeObserver {
    observer: wasm_bindgen::JsValue,
    _cb: wasm_bindgen::closure::Closure<dyn FnMut(js_sys::Array, wasm_bindgen::JsValue)>,
}

impl ElementSizeObserver {
    pub(crate) fn new(mut on_resize: impl FnMut() + 'static) -> Option<Self> {
        let window = web_sys::window()?;
        let ctor = js_sys::Reflect::get(&window, &wasm_bindgen::JsValue::from_str("ResizeObserver")).ok()?;
        let ctor: js_sys::Function = ctor.dyn_into().ok()?;
        let cb = wasm_bindgen::closure::Closure::wrap(
            Box::new(move |_entries: js_sys::Array, _observer: wasm_bindgen::JsValue| on_resize())
                as Box<dyn FnMut(js_sys::Array, wasm_bindgen::JsValue)>,
        );
        let args = js_sys::Array::of1(cb.as_ref().unchecked_ref());
        let observer = js_sys::Reflect::construct(&ctor, &args).ok()?;
        Some(Self { observer, _cb: cb })
    }

    pub(crate) fn observe(&self, el: &web_sys::Element) {
        if let Ok(Some(f)) = js_sys::Reflect::get(&self.observer, &wasm_bindgen::JsValue::from_str("observe"))
            .map(|v| v.dyn_into::<js_sys::Function>().ok())
        {
            let _ = f.call1(&self.observer, el);
        }
    }
}

impl Drop for ElementSizeObserver {
    fn drop(&mut self) {
        if let Ok(Some(f)) = js_sys::Reflect::get(&self.observer, &wasm_bindgen::JsValue::from_str("disconnect"))
            .map(|v| v.dyn_into::<js_sys::Function>().ok())
        {
            let _ = f.call0(&self.observer);
        }
    }
}

/// 壳内建底部栏最小化状态 context：由 `GlassFrameworkApp` 创建并监听主滚动舞台 `.l-stage`，
/// 内部 `GlassTabBar` 与 `.g-app-bottom-slot` 共享同一个信号，避免多套 window listener 串扰。
#[derive(Clone, Copy, Debug)]
pub struct FrameworkBarMinimization(pub RwSignal<bool>);

/// Declarative full-window application shell uniting Edge-to-Edge layout,
/// optional sidebar navigation (auto-collapsing on narrow viewports into an
/// overlay drawer with scrim and Escape support), floating Liquid Glass toolbar,
/// optional floating bottom bar (`bottom_bar` slot with automatic content bottom inset),
/// overlay/toast hosts, theme and runtime resource context.
///
/// Self-contained: injects `install()` styles and glass SVG defs idempotently,
/// restores glass effects preference, provides `Theme` / `OverlayHost` /
/// `RuntimeResources` / locale only when not already provided upstream, and mounts
/// a `#wallpaper` fallback in a `<Portal>` if the page did not supply one.
///
/// DOM contract (`docs/05-接入手册.md`): `<Toolbar>` is a direct child of `AppShell`,
/// `<NavColumn>` is a direct child of `AppShell`, and `Main > ScrollArea` wraps `children`
/// (`.l-stage` already includes the top toolbar inset — never add it twice).
///
/// Zero required props; typical minimal declaration is `<GlassFrameworkApp title="App">…</GlassFrameworkApp>`.
#[component]
pub fn GlassFrameworkApp(
    /// Window or active screen title shown in the toolbar (reactive, optional).
    #[prop(into, optional)]
    title: MaybeProp<String>,
    /// Optional subtitle displayed alongside the title (reactive).
    #[prop(into, optional)]
    subtitle: MaybeProp<String>,
    /// Controls whether the sidebar navigation column is hidden.
    /// When omitted, managed internally: auto-collapsed on viewports narrower than
    /// 768px, and toggled by the built-in capsule button (or `on_nav_hidden_change`).
    #[prop(into, optional)]
    nav_hidden: MaybeProp<bool>,
    /// Optional callback notified whenever the built-in sidebar toggle changes state.
    #[prop(optional)]
    on_nav_hidden_change: Option<Callback<bool>>,
    /// Optional left-hand sidebar navigation content.
    #[prop(optional)]
    sidebar: Option<ChildrenFn>,
    /// Optional window chrome slot (e.g., `TrafficLights`), placed before the sidebar toggle.
    #[prop(optional)]
    chrome: Option<ChildrenFn>,
    /// Optional leading toolbar content rendered before `ToolbarTitle` inside `ToolbarLead`.
    #[prop(optional)]
    toolbar_lead: Option<ChildrenFn>,
    /// Optional trailing toolbar capsule actions rendered inside `ToolbarPills`.
    #[prop(optional)]
    toolbar_actions: Option<ChildrenFn>,
    /// Optional floating bottom bar (e.g. `GlassBottomBar` with `GlassTabBar` + `accessory`).
    /// Positioned as a floating capsule overlay above the bottom window edge (never a full-width
    /// solid strip); `.l-stage` bottom padding automatically tracks its measured height.
    #[prop(optional)]
    bottom_bar: Option<ChildrenFn>,
    /// 内建接管底部栏随主滚动舞台最小化（默认 `true`）。开启时提供
    /// [`FrameworkBarMinimization`] context，`GlassTabBar` 与底部槽同步 `data-minimized`。
    #[prop(optional, default = true)]
    bottom_auto_minimize: bool,
    /// Main Edge-to-Edge scrollable content.
    children: Children,
) -> impl IntoView {
    // Idempotent CSS + SVG defs injection so `<GlassFrameworkApp>` alone is enough.
    install();
    restore_effects_preference();
    let _theme = use_context::<Theme>().unwrap_or_else(Theme::provide);
    let _overlay_host = OverlayHost::use_or_provide();
    let _resources = RuntimeResources::use_or_provide();
    if use_context::<RwSignal<Locale, LocalStorage>>().is_none() {
        provide_locale(RwSignal::new_local(Locale::default()));
    }

    // 内建滚动最小化接管：window 捕获阶段监听（scroll 不冒泡，但捕获能收到 .l-stage 与其派发的合成 scroll），
    // 过滤当前可见 `.l-glass-app .l-stage`，下滚累积 >24px 且非近顶/近底 → true；上滚、回顶、触底 → false。
    let bar_minimized = RwSignal::new(false);
    let bar_min_listener = StoredValue::new_local(None::<GlobalListener>);
    if bottom_auto_minimize {
        provide_context(FrameworkBarMinimization(bar_minimized));
        let last_top = Rc::new(std::cell::Cell::new(None::<f64>));
        let down_acc = Rc::new(std::cell::Cell::new(0.0_f64));
        bar_min_listener.set_value(listen_window("scroll", true, move |ev| {
            let is_visible_stage = |el: &web_sys::Element| -> bool {
                if !el.class_list().contains("l-stage") {
                    return false;
                }
                let r = el.get_bounding_client_rect();
                if r.width() <= 0.0 || r.height() <= 0.0 {
                    return false;
                }
                el.closest(".l-glass-app")
                    .ok()
                    .flatten()
                    .map(|app| {
                        let ar = app.get_bounding_client_rect();
                        ar.width() > 0.0 && ar.height() > 0.0
                    })
                    .unwrap_or(false)
            };
            let scroller = ev
                .target()
                .and_then(|t| t.dyn_into::<web_sys::Element>().ok())
                .filter(&is_visible_stage)
                .or_else(|| {
                    let doc = web_sys::window()?.document()?;
                    let list = doc.query_selector_all(".l-glass-app .l-stage").ok()?;
                    for i in 0..list.length() {
                        if let Some(node) = list.item(i) {
                            if let Ok(el) = node.dyn_into::<web_sys::Element>() {
                                if is_visible_stage(&el) {
                                    return Some(el);
                                }
                            }
                        }
                    }
                    None
                });
            let Some(el) = scroller else { return };
            let st = el.scroll_top() as f64;
            let client_h = el.client_height() as f64;
            let scroll_h = el.scroll_height() as f64;
            let near_top = st <= 4.0;
            let near_bottom = st + client_h >= scroll_h - 4.0;
            let prev = last_top.get().unwrap_or(0.0);
            last_top.set(Some(st));
            let delta = st - prev;
            if near_top || near_bottom || delta < -1.0 {
                down_acc.set(0.0);
                if bar_minimized.get_untracked() {
                    bar_minimized.set(false);
                }
            } else if delta > 0.0 {
                let acc = if delta >= 8.0 { delta } else { down_acc.get() + delta };
                down_acc.set(acc);
                if acc > 24.0 && !bar_minimized.get_untracked() {
                    bar_minimized.set(true);
                }
            }
        }));
    }
    on_cleanup(move || bar_min_listener.set_value(None));

    let need_wallpaper = web_sys::window()
        .and_then(|w| w.document())
        .and_then(|d| d.get_element_by_id("wallpaper"))
        .is_none();

    let has_sidebar = sidebar.is_some();
    let has_bottom_bar = bottom_bar.is_some();

    let compact = RwSignal::new(is_compact_viewport());
    let resize_listener = window_event_listener(leptos::ev::resize, move |_| {
        let next = is_compact_viewport();
        if compact.get_untracked() != next {
            compact.set(next);
        }
    });
    on_cleanup(move || resize_listener.remove());

    // Internal fallback for when `nav_hidden` prop is omitted (uncontrolled default).
    let manual_hidden = RwSignal::new(None::<bool>);

    let effective_nav_hidden = Signal::derive(move || {
        if !has_sidebar {
            return true;
        }
        match nav_hidden.get() {
            Some(explicit) => explicit,
            None => manual_hidden.get().unwrap_or_else(|| compact.get()),
        }
    });

    let set_hidden = move |next: bool| {
        manual_hidden.set(Some(next));
        if let Some(cb) = on_nav_hidden_change {
            cb.run(next);
        }
    };

    let toggle_nav = move || set_hidden(!effective_nav_hidden.get_untracked());

    // Escape closes compact drawer.
    let esc_listener = window_event_listener(leptos::ev::keydown, move |ev: leptos::ev::KeyboardEvent| {
        if ev.key() == "Escape"
            && has_sidebar
            && compact.get_untracked()
            && !effective_nav_hidden.get_untracked()
        {
            ev.prevent_default();
            set_hidden(true);
        }
    });
    on_cleanup(move || esc_listener.remove());

    // Measure floating bottom bar height and publish `--gd-bottom-bar-space` on `.l-main`
    // so `.l-stage` content is never obscured at the bottom (no business math needed).
    let bottom_slot_ref = NodeRef::<leptos::html::Div>::new();
    let bottom_observer = StoredValue::new_local(None::<ElementSizeObserver>);
    if has_bottom_bar {
        let update_space = Rc::new(move || {
            let Some(slot) = bottom_slot_ref.get_untracked() else { return };
            let h = slot.offset_height() as f64;
            if let Some(parent) = slot.parent_element() {
                if let Ok(html) = parent.dyn_into::<web_sys::HtmlElement>() {
                    let _ = web_sys::HtmlElement::style(&html)
                        .set_property("--gd-bottom-bar-space", &format!("{:.0}px", h + 32.0));
                }
            }
        });
        Effect::new({
            let update_space = update_space.clone();
            move |_| {
                update_space();
                if let Some(slot) = bottom_slot_ref.get() {
                    schedule({
                        let update_space = update_space.clone();
                        move || update_space()
                    });
                    let obs = ElementSizeObserver::new({
                        let update_space = update_space.clone();
                        move || update_space()
                    });
                    if let Some(obs) = obs {
                        obs.observe(slot.unchecked_ref());
                        bottom_observer.set_value(Some(obs));
                    }
                }
            }
        });
        on_cleanup(move || bottom_observer.set_value(None));
    }

    view! {
        {need_wallpaper.then(|| view! {
            <Portal>
                <div id="wallpaper" data-source="framework" aria-hidden="true"></div>
            </Portal>
        })}
        <AppShell nav_hidden=effective_nav_hidden class="l-glass-app">
            <Toolbar>
                <ToolbarChrome>
                    {chrome.map(|ch| view! { {ch()} })}
                    {has_sidebar.then(|| view! {
                        <Capsule class="l-chrome__toggle g-framework-nav-toggle c-capsule--circle">
                            {move || {
                                let hidden = effective_nav_hidden.get();
                                let icon = if hidden { IconName::PANEL_LEFT } else { IconName::PANEL_RIGHT };
                                let label = if is_en_locale() {
                                    if hidden { "Show sidebar" } else { "Hide sidebar" }
                                } else if hidden {
                                    "展开侧边栏"
                                } else {
                                    "收起侧边栏"
                                };
                                view! {
                                    <IconButton
                                        icon=icon
                                        label=label
                                        variant=IconButtonVariant::Plain
                                        on_click=Callback::new(move |_| toggle_nav())
                                    />
                                }
                            }}
                        </Capsule>
                    })}
                </ToolbarChrome>
                <ToolbarLead>
                    {toolbar_lead.map(|ld| view! { {ld()} })}
                    <ToolbarTitle title=title subtitle=subtitle />
                </ToolbarLead>
                {toolbar_actions.map(|act| view! {
                    <ToolbarPills>{act()}</ToolbarPills>
                })}
            </Toolbar>

            {sidebar.map(|sb| view! { <NavColumn>{sb()}</NavColumn> })}

            {move || {
                (has_sidebar && compact.get() && !effective_nav_hidden.get()).then(|| view! {
                    <div
                        class="l-glass-nav-scrim"
                        aria-hidden="true"
                        on:click=move |_| set_hidden(true)
                    ></div>
                })
            }}

            <Main>
                <ScrollArea>
                    {children()}
                </ScrollArea>
                <div class="c-topveil" aria-hidden="true"></div>
                {bottom_bar.map(|bb| view! {
                    <div
                        class="g-app-bottom-slot"
                        node_ref=bottom_slot_ref
                        data-tauri-drag-region="false"
                        data-minimized=move || if bottom_auto_minimize && bar_minimized.get() { "true" } else { "false" }
                    >
                        {bb()}
                    </div>
                })}
            </Main>
        </AppShell>
    }
}

/// Declarative content screen with balanced spacing, max-width rhythm, and safe-area insets.
///
/// Use inside `.l-stage` (`GlassFrameworkApp`'s `ScrollArea`) — does not double the
/// toolbar top inset, never clips content with `overflow: hidden; height: 100%`.
/// Zero required props.
#[component]
pub fn GlassScreen(
    /// Optional screen heading rendered cleanly at the top of the canvas.
    #[prop(into, optional)]
    heading: MaybeProp<String>,
    /// Optional concise description beneath the heading.
    #[prop(into, optional)]
    description: MaybeProp<String>,
    /// Optional extra class for specialized layouts.
    #[prop(into, optional)]
    class: String,
    children: Children,
) -> impl IntoView {
    let cls = if class.is_empty() {
        "l-glass-screen".to_string()
    } else {
        format!("l-glass-screen {class}")
    };

    view! {
        <section class=cls>
            {move || {
                let h = heading.get().unwrap_or_default();
                let d = description.get().unwrap_or_default();
                if h.is_empty() && d.is_empty() {
                    None
                } else {
                    Some(view! {
                        <header class="l-glass-screen__head">
                            {(!h.is_empty()).then(|| view! {
                                <h1 class="l-glass-screen__title">{h}</h1>
                            })}
                            {(!d.is_empty()).then(|| view! {
                                <p class="l-glass-screen__desc">{d}</p>
                            })}
                        </header>
                    })
                }
            }}
            {children()}
        </section>
    }
}

/// Declarative grouped settings section (semantic heading + description + solid `Card`).
///
/// Uses an opaque solid `surface-card` (`Card`) rather than glass-on-glass so controls
/// inside settings rows remain crisp and readable.
#[component]
pub fn GlassSettingsGroup(
    #[prop(into)] title: MaybeProp<String>,
    #[prop(into, optional)] description: MaybeProp<String>,
    children: Children,
) -> impl IntoView {
    view! {
        <section class="l-settings-group">
            <div class="l-settings-group__head">
                <h2 class="l-settings-group__title">{move || title.get().unwrap_or_default()}</h2>
                {move || {
                    let d = description.get().unwrap_or_default();
                    (!d.is_empty()).then(|| view! {
                        <p class="l-settings-group__desc">{d}</p>
                    })
                }}
            </div>
            <crate::layout::surfaces::Card class="l-settings-group__card">
                <div class="l-settings-group__body">
                    {children()}
                </div>
            </crate::layout::surfaces::Card>
        </section>
    }
}

/// Declarative error state with icon, message, and optional retry action.
#[component]
pub fn GlassErrorState(
    #[prop(into, optional)] title: MaybeProp<String>,
    #[prop(into, optional)] message: MaybeProp<String>,
    #[prop(into, optional)] retry_label: MaybeProp<String>,
    #[prop(optional)] on_retry: Option<Callback<()>>,
) -> impl IntoView {
    let resolved_title = move || {
        let custom = title.get().unwrap_or_default();
        if custom.is_empty() {
            if is_en_locale() {
                "Failed to load".to_string()
            } else {
                "加载失败".to_string()
            }
        } else {
            custom
        }
    };
    let resolved_retry = Signal::derive(move || {
        let custom = retry_label.get().unwrap_or_default();
        if custom.is_empty() {
            t().retry.to_string()
        } else {
            custom
        }
    });
    view! {
        <div class="c-empty" role="alert">
            <span class="c-empty__icon c-empty__icon--danger">
                <crate::base::icon::Icon name=crate::base::icon::IconName::TRIANGLE_ALERT size=32 />
            </span>
            <div class="c-empty__title">{resolved_title}</div>
            {move || {
                let msg = message.get().unwrap_or_default();
                (!msg.is_empty()).then(|| view! { <div class="c-empty__desc">{msg}</div> })
            }}
            {on_retry.map(|cb| view! {
                <div class="c-empty__action">
                    {move || view! {
                        <crate::widgets::button::Button
                            label=resolved_retry.get()
                            variant=crate::widgets::button::ButtonVariant::Primary
                            on_click=cb
                        />
                    }}
                </div>
            })}
        </div>
    }
}

/// Unified async content state for declarative data-driven screens.
#[derive(Clone, Debug, PartialEq)]
pub enum GlassLoadableState<T> {
    Loading,
    Empty,
    Error(String),
    Ready(T),
}

/// Declarative state switcher rendering loading, empty, error (with retry), or ready content
/// automatically with GlassDesign's default visual hierarchy.
///
/// Runs on Leptos CSR's single-threaded reactive graph using `LocalStorage` signals:
/// `T` only needs `Clone + 'static` and `F` only `Fn(T) -> IV + 'static` — **no `Send + Sync`
/// bounds** (`Rc`-backed data/closures compile cleanly).
/// Pass `state` as a `RwSignal<..., LocalStorage>` / `Signal::derive_local(move || rw.get())`
/// or a static value (`GlassLoadableState::Ready(data).into()`).
/// State branches cross-fade with a subtle rise transition (disabled under reduced-motion).
#[component]
pub fn GlassLoadable<T, F, IV>(
    #[prop(into)] state: Signal<GlassLoadableState<T>, LocalStorage>,
    #[prop(into, optional)] empty_title: MaybeProp<String>,
    #[prop(into, optional)] empty_desc: MaybeProp<String>,
    #[prop(optional)] on_retry: Option<Callback<()>>,
    children: F,
) -> impl IntoView
where
    T: Clone + 'static,
    F: Fn(T) -> IV + 'static,
    IV: IntoView + 'static,
{
    // Leptos tachys `view!` closures require `Send`; `SendWrapper` wraps single-threaded CSR
    // closures safely so `F: Fn(T) -> IV + 'static` (no Send/Sync bounds on F or T) can be used.
    let render_item = leptos::__reexports::send_wrapper::SendWrapper::new(children);
    view! {
        <div class="l-loadable">
            {move || match state.get() {
                GlassLoadableState::Loading => {
                    let loading_lbl = t().loading;
                    view! {
                        <div class="l-loadable__state" data-state="loading">
                            <div class="c-empty" role="status" aria-busy="true" aria-label=loading_lbl>
                                <crate::widgets::progress::Spinner />
                                <div class="c-empty__desc">{loading_lbl}</div>
                            </div>
                        </div>
                    }
                    .into_any()
                }
                GlassLoadableState::Empty => {
                    let custom_title = empty_title.get().unwrap_or_default();
                    let resolved_title = if custom_title.is_empty() {
                        t().empty_default.to_string()
                    } else {
                        custom_title
                    };
                    let resolved_desc = empty_desc.get().unwrap_or_default();
                    view! {
                        <div class="l-loadable__state" data-state="empty">
                            <crate::widgets::progress::Empty
                                title=resolved_title
                                desc=resolved_desc
                            />
                        </div>
                    }
                    .into_any()
                }
                GlassLoadableState::Error(msg) => match on_retry {
                    Some(cb) => view! {
                        <div class="l-loadable__state" data-state="error">
                            <GlassErrorState message=msg on_retry=cb />
                        </div>
                    }.into_any(),
                    None => view! {
                        <div class="l-loadable__state" data-state="error">
                            <GlassErrorState message=msg />
                        </div>
                    }.into_any(),
                },
                GlassLoadableState::Ready(data) => view! {
                    <div class="l-loadable__state" data-state="ready">
                        {(*render_item)(data)}
                    </div>
                }.into_any(),
            }}
        </div>
    }
}

// ============================================================================
// GlassToolbarActions — SwiftUI 27 visibilityPriority / overflow menu mapping
// ============================================================================

/// Declarative toolbar action descriptor for [`GlassToolbarActions`].
#[derive(Clone, Debug, PartialEq, Eq)]
pub struct GlassToolbarAction {
    pub id: String,
    pub label: String,
    pub icon: IconName,
}

impl GlassToolbarAction {
    pub fn new(id: impl Into<String>, label: impl Into<String>, icon: IconName) -> Self {
        Self {
            id: id.into(),
            label: label.into(),
            icon,
        }
    }
}

fn toolbar_menu_items(items: &[GlassToolbarAction], hidden: &[String]) -> Vec<MenuItem> {
    items
        .iter()
        .filter(|a| hidden.iter().any(|h| h == &a.id))
        .map(|a| MenuItem::new(a.id.clone(), a.label.clone()).icon(a.icon))
        .collect()
}

/// Two-tier adaptive toolbar action group (SwiftUI 27 `visibilityPriority` + overflow menu).
///
/// - `primary`: pinned high-priority actions — **always stay inline visible** on every width.
/// - `overflow`: secondary actions — rendered inline in order as space permits (measured via
///   real button widths + `ResizeObserver`), and greedily collapsed into the trailing glass
///   "More" menu when space runs out. That menu is a real `Menu` (`OverlayHost` + Portal).
/// - Host wrapper measures its available width; for narrow-screen demos wrap it in a
///   width-constrained container (its parent width drives the layout).
#[component]
pub fn GlassToolbarActions(
    #[prop(into)] primary: Vec<GlassToolbarAction>,
    #[prop(into, optional)] overflow: Vec<GlassToolbarAction>,
    #[prop(optional)] on_action: Option<Callback<String>>,
    #[prop(into, optional)] label: String,
) -> impl IntoView {
    let overflow_ids: Vec<String> = overflow.iter().map(|a| a.id.clone()).collect();

    let hidden_overflow = RwSignal::new(Vec::<String>::new());
    let menu_open = RwSignal::new(false);
    let anchor = RwSignal::new((0.0_f64, 0.0_f64, 0.0_f64));
    let host_ref = NodeRef::<leptos::html::Div>::new();
    let capsule_ref = NodeRef::<leptos::html::Div>::new();
    let row_ref = NodeRef::<leptos::html::Div>::new();
    let more_ref = NodeRef::<leptos::html::Button>::new();
    let observer = StoredValue::new_local(None::<ElementSizeObserver>);
    let win_listener = StoredValue::new_local(None::<GlobalListener>);

    let primary_for_layout = primary.clone();
    let overflow_for_layout = overflow.clone();
    let relayout = Rc::new(move || {
        let primary = &primary_for_layout;
        let overflow = &overflow_for_layout;
        let Some(row) = row_ref.get_untracked() else { return };
        let Some(host) = host_ref.get_untracked() else { return };
        // Available width comes from host (stable parent width), not shrinking Capsule.
        let mut avail = host.client_width() as f64 - 10.0;
        if avail < 24.0 {
            if let Some(cap) = capsule_ref.get_untracked() {
                avail = cap.client_width() as f64 - 10.0;
            }
        }
        if avail < 24.0 {
            return; // Not laid out yet — keep all inline.
        }

        // Enter measurement mode: all items visible for natural width reading (CSS hides visually).
        let _ = host.set_attribute("data-measuring", "true");
        let Ok(nodes) = row.query_selector_all("[data-ta-id]") else { return };
        let mut widths: Vec<(String, f64)> = Vec::new();
        for i in 0..nodes.length() {
            if let Some(node) = nodes.item(i) {
                if let Ok(el) = node.dyn_into::<web_sys::Element>() {
                let id = el.get_attribute("data-ta-id").unwrap_or_default();
                let w = el.dyn_ref::<web_sys::HtmlElement>().map(|h| h.offset_width() as f64).unwrap_or(34.0);
                widths.push((id, w));
                }
            }
        }
        let more_w = more_ref
            .get_untracked()
            .map(|m| m.offset_width() as f64)
            .filter(|w| *w > 0.0)
            .unwrap_or(32.0);
        let _ = host.remove_attribute("data-measuring");

        let w_of = |id: &str| widths.iter().find(|(k, _)| k == id).map(|(_, w)| *w).unwrap_or(34.0);
        let gap = 6.0_f64;
        let primary_total: f64 = primary.iter().map(|a| w_of(&a.id)).sum::<f64>()
            + gap * primary.len().saturating_sub(1) as f64;

        // If every overflow action fits alongside primary without a menu, show all.
        let overflow_total: f64 = overflow.iter().map(|a| w_of(&a.id)).sum::<f64>()
            + gap * overflow.len() as f64;
        let mut next_hidden: Vec<String> = Vec::new();
        if !overflow.is_empty() && primary_total + overflow_total > avail {
            // Must reserve space for the "More" button itself.
            let mut used = primary_total + more_w + gap * overflow.len().min(1) as f64;
            for action in overflow {
                let w = w_of(&action.id);
                if used + w + gap <= avail {
                    used += w + gap;
                } else {
                    next_hidden.push(action.id.clone());
                }
            }
            // If zero overflow fit, ensure primary still fits (primary never collapses).
        }

        if hidden_overflow.get_untracked() != next_hidden {
            if menu_open.get_untracked() {
                menu_open.set(false);
            }
            hidden_overflow.set(next_hidden);
        }
    });

    Effect::new({
        let relayout = relayout.clone();
        move |_| {
            schedule({
                let relayout = relayout.clone();
                move || {
                    relayout();
                    let r2 = relayout.clone();
                    schedule_after(30.0, move || r2());
                }
            });
            schedule_after(150.0, {
                let relayout = relayout.clone();
                move || relayout()
            });
            if let Some(host) = host_ref.get_untracked() {
                if let Some(obs) = ElementSizeObserver::new({
                    let relayout = relayout.clone();
                    move || relayout()
                }) {
                    obs.observe(host.unchecked_ref());
                    observer.set_value(Some(obs));
                }
            }
        }
    });
    on_cleanup({
        move || {
            observer.set_value(None);
            win_listener.set_value(None);
        }
    });
    {
        let relayout = relayout.clone();
        if let Some(l) = listen_window("resize", false, move |_| relayout()) {
            win_listener.set_value(Some(l));
        }
    }

    let aria = if label.is_empty() {
        "Toolbar actions".to_string()
    } else {
        label
    };
    let overflow_for_memo = overflow.clone();
    let menu_items_memo = Memo::new(move |_| {
        let hid = hidden_overflow.get();
        toolbar_menu_items(&overflow_for_memo, &hid)
    });
    let menu_label = move || if is_en_locale() { "More actions" } else { "更多操作" };
    let has_overflow = !overflow_ids.is_empty();

    view! {
        <div class="g-toolbar-actions-host" node_ref=host_ref>
            <Capsule class="g-toolbar-actions">
                <div
                    class="g-toolbar-actions__row"
                    role="toolbar"
                    aria-label=aria
                    node_ref=row_ref
                >
                    {primary.iter().map(|action| {
                        let id = action.id.clone();
                        let label = action.label.clone();
                        let icon = action.icon;
                        view! {
                            <button
                                type="button"
                                class="c-iconbtn g-toolbar-actions__btn"
                                data-ta-id=id.clone()
                                aria-label=label.clone()
                                title=label
                                on:click=move |_| {
                                    if let Some(cb) = on_action { cb.run(id.clone()); }
                                }
                            >
                                <Icon name=icon size=16 />
                            </button>
                        }
                    }).collect_view()}
                    {overflow.iter().map(|action| {
                        let id = action.id.clone();
                        let id_check = action.id.clone();
                        let label = action.label.clone();
                        let icon = action.icon;
                        view! {
                            <button
                                type="button"
                                class="c-iconbtn g-toolbar-actions__btn"
                                data-ta-id=id.clone()
                                data-overflow="true"
                                aria-label=label.clone()
                                title=label
                                hidden=move || hidden_overflow.get().contains(&id_check)
                                on:click=move |_| {
                                    if let Some(cb) = on_action { cb.run(id.clone()); }
                                }
                            >
                                <Icon name=icon size=16 />
                            </button>
                        }
                    }).collect_view()}
                    {has_overflow.then(|| view! {
                        <button
                            type="button"
                            class="c-iconbtn g-toolbar-actions__more"
                            node_ref=more_ref
                            aria-label=menu_label
                            title=menu_label
                            aria-haspopup="menu"
                            aria-expanded=move || menu_open.get().to_string()
                            hidden=move || hidden_overflow.get().is_empty()
                            on:click=move |_| {
                                if let Some(el) = more_ref.get_untracked() {
                                    let _ = el.focus();
                                    let r = el.get_bounding_client_rect();
                                    anchor.set((r.left(), r.bottom() + 6.0, r.width()));
                                }
                                menu_open.update(|o| *o = !*o);
                            }
                        >
                            <Icon name=IconName::MORE size=16 />
                        </button>
                    })}
                </div>
            </Capsule>
            {move || {
                let items = menu_items_memo.get();
                view! {
                    <Menu
                        open=Signal::derive(move || menu_open.get())
                        anchor=anchor
                        items=items
                        label=menu_label()
                        on_select=Callback::new(move |id: String| {
                            menu_open.set(false);
                            if let Some(cb) = on_action { cb.run(id); }
                        })
                        on_close=Callback::new(move |_| menu_open.set(false))
                    />
                }
            }}
        </div>
    }
}
