use leptos::ev;
use leptos::prelude::*;

use crate::base::resources::is_safe_css_value;

/// Semantic Liquid Glass surface kind — unified with Android `SurfaceKind` and macOS `FfiSurfaceKind`.
#[derive(Clone, Copy, Debug, PartialEq, Eq, Default)]
pub enum GlassSurfaceKind {
    Chrome,
    #[default]
    Panel,
    Capsule,
    Dock,
    Menu,
    Sheet,
    Toast,
    Thumb,
}

impl GlassSurfaceKind {
    pub const fn as_attr(self) -> &'static str {
        match self {
            Self::Chrome => "chrome",
            Self::Panel => "panel",
            Self::Capsule => "capsule",
            Self::Dock => "dock",
            Self::Menu => "menu",
            Self::Sheet => "sheet",
            Self::Toast => "toast",
            Self::Thumb => "thumb",
        }
    }
}

/// Structural context guard preventing glass-on-glass stacking (Apple Liquid Glass rule).
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub struct InsideGlassSurface(pub bool);

/// Grouping container for adjacent Liquid Glass controls (mirrors SwiftUI 26/27 `GlassEffectContainer`).
///
/// Lightweight flex grouping row with no `isolation: isolate`, so children keep sampling the
/// window backdrop. Only initializes `InsideGlassSurface(false)` when absent so placing a
/// container inside an existing `GlassSurface` never bypasses the No Glass-on-Glass guard.
#[component]
pub fn GlassEffectContainer(
    #[prop(optional, default = 8.0)] spacing: f64,
    #[prop(into, optional)] class: String,
    children: Children,
) -> impl IntoView {
    if use_context::<InsideGlassSurface>().is_none() {
        provide_context(InsideGlassSurface(false));
    }
    let cls = if class.is_empty() {
        "g-glass-container".to_string()
    } else {
        format!("g-glass-container {class}")
    };
    let style = format!("--gd-glass-spacing: {:.1}px;", spacing.max(0.0));
    view! {
        <div class=cls style=style data-glass-container="true">
            {children()}
        </div>
    }
}

fn prefers_reduced_motion() -> bool {
    web_sys::window()
        .and_then(|w| w.match_media("(prefers-reduced-motion: reduce)").ok().flatten())
        .map(|mq| mq.matches())
        .unwrap_or(false)
}

/// Semantic Liquid Glass surface — adapter over GlassDesign's real optical token pipeline.
///
/// - `kind` selects coating weight, corner geometry, blur token and material class
///   (`--m-*-blur`, `--lg-vibrancy`, `--glass-rgb`, `--r-*`); rectangular kinds use continuous
///   corners (`corner-shape: superellipse(...)`) while `Capsule`/`Dock`/`Toast`/`Thumb` are pills.
/// - Enforces **No Glass-on-Glass**: nested surfaces automatically degrade to a thin translucent
///   fill (`--surface-control`) with `backdrop-filter: none` and keep `text-primary` legibility.
/// - `tint` is optional and validated with `is_safe_css_value` before injection as `--gd-glass-tint`
///   (used only as a restrained accent mix; never replaces contrast-critical surface tokens).
/// - `radius` (px) overrides corner radius only for rectangular kinds via `--gd-surface-r`.
/// - `interactive` adds a subtle pointer-tracked specular shimmer; completely disabled when
///   `prefers-reduced-motion: reduce` is active (no pointermove signal updates).
/// - `circle = true` enforces strict geometric circle (`border-radius: 50%; aspect-ratio: 1`).
#[component]
pub fn GlassSurface(
    #[prop(optional)] kind: GlassSurfaceKind,
    #[prop(optional)] interactive: bool,
    #[prop(into, optional)] tint: Option<String>,
    #[prop(optional)] radius: Option<f64>,
    #[prop(optional)] circle: bool,
    #[prop(into, optional)] class: String,
    children: Children,
) -> impl IntoView {
    // 嵌套降级走纯 CSS 后代选择器 `.g-glass-surface .g-glass-surface`：Leptos 0.8 默认组件
    // 不创建独立 Owner，若用 provide_context 会把 InsideGlassSurface(true) 泄漏给同层后续兄弟玻璃。
    // CSS 后代选择器精确匹配「真实处于另一块玻璃 DOM 内部」的玻璃，兄弟与外层永不误判。
    let (shimmer_x, set_shimmer_x) = signal(50.0_f64);
    let (shimmer_y, set_shimmer_y) = signal(50.0_f64);
    let (pointer_active, set_pointer_active) = signal(false);

    let reduced_motion_mq = web_sys::window()
        .and_then(|w| w.match_media("(prefers-reduced-motion: reduce)").ok().flatten());

    let on_pointer_move = move |ev: ev::PointerEvent| {
        if !interactive {
            return;
        }
        let reduced = reduced_motion_mq
            .as_ref()
            .map(|mq| mq.matches())
            .unwrap_or_else(prefers_reduced_motion);
        if reduced {
            return;
        }
        if let Some(target) = ev.current_target() {
            use wasm_bindgen::JsCast;
            if let Ok(el) = target.dyn_into::<web_sys::Element>() {
                let rect = el.get_bounding_client_rect();
                if rect.width() > 0.0 && rect.height() > 0.0 {
                    let x = ((ev.client_x() as f64 - rect.left()) / rect.width() * 100.0)
                        .clamp(0.0, 100.0);
                    let y = ((ev.client_y() as f64 - rect.top()) / rect.height() * 100.0)
                        .clamp(0.0, 100.0);
                    set_shimmer_x.set(x);
                    set_shimmer_y.set(y);
                    set_pointer_active.set(true);
                }
            }
        }
    };

    let on_pointer_leave = move |_: ev::PointerEvent| {
        if pointer_active.get_untracked() {
            set_pointer_active.set(false);
        }
    };

    let cls = {
        let mut parts = vec!["g-glass-surface".to_string()];
        if interactive {
            parts.push("g-glass-surface--interactive".to_string());
        }
        if circle {
            parts.push("g-glass-surface--circle".to_string());
        }
        if !class.is_empty() {
            parts.push(class);
        }
        parts.join(" ")
    };

    // Validate tint once outside reactive closure (only strings, safe to check each call too).
    let safe_tint = tint
        .as_deref()
        .map(str::trim)
        .filter(|t| is_safe_css_value(t))
        .map(str::to_string);
    let safe_radius = radius.map(|r| r.max(0.0));
    let surface_ref = NodeRef::<leptos::html::Div>::new();

    let inline_style = move || {
        let mut s = format!(
            "--gd-shimmer-x: {:.1}%; --gd-shimmer-y: {:.1}%;",
            shimmer_x.get(),
            shimmer_y.get()
        );
        if let Some(ref t) = safe_tint {
            s.push_str(&format!(" --gd-glass-tint: {t};"));
        }
        if let Some(r) = safe_radius {
            s.push_str(&format!(" --gd-surface-r: {:.1}px;", r));
        }
        s
    };

    // 胶囊类 kind 与 circle=true 统一走同一套水滴曲线（1:1 由曲线自然得精确圆），不再分圆/非圆两套公式。
    if circle || matches!(kind, GlassSurfaceKind::Capsule | GlassSurfaceKind::Dock | GlassSurfaceKind::Toast | GlassSurfaceKind::Thumb) {
        crate::base::droplet::use_droplet_clip(surface_ref);
    }

    view! {
        <div
            class=cls
            node_ref=surface_ref
            style=inline_style
            data-glass-kind=kind.as_attr()
            data-glass-circle=if circle { "true" } else { "false" }
            data-glass-shimmer=move || if pointer_active.get() { "active" } else { "idle" }
            on:pointermove=on_pointer_move
            on:pointerleave=on_pointer_leave
        >
            {children()}
        </div>
    }
}

/// A single continuous Liquid Glass capsule hosting multiple adjacent controls.
///
/// The outer capsule is a real `GlassSurface` (default `Capsule` kind). Nested glass
/// descendants inside it are degraded by the `.g-glass-surface .g-glass-surface` CSS
/// selector (no shared-context leakage), dropping their backdrop-filter to render as
/// on one shared glass surface (no glass-on-glass stacking). Does not morph shapes
/// across views like SwiftUI's cross-view `.glassEffectUnion` namespace animation.
#[component]
pub fn GlassUnion(
    #[prop(optional, default = GlassSurfaceKind::Capsule)] kind: GlassSurfaceKind,
    #[prop(into, optional)] class: String,
    children: Children,
) -> impl IntoView {
    let cls = if class.is_empty() {
        "g-glass-union".to_string()
    } else {
        format!("g-glass-union {class}")
    };
    view! {
        <GlassSurface kind=kind class=cls>
            <div class="g-glass-union__row">{children()}</div>
        </GlassSurface>
    }
}

/// Concentric geometry container (SwiftUI 27 concentric corner alignment).
///
/// Outer wrapper uses `--gd-outer-r` (`outer_radius` px) and `padding` (`inset` px);
/// direct children (excluding pure-circle/pill controls) automatically receive
/// `border-radius: max(0, outer_radius - inset)` and superellipse `corner-shape` via CSS.
/// When `is_circle = true`, wrapper and inner containers are strict geometric circles.
#[component]
pub fn ConcentricShape(
    #[prop(optional, default = 24.0)] outer_radius: f64,
    #[prop(optional, default = 6.0)] inset: f64,
    #[prop(optional)] is_circle: bool,
    #[prop(into, optional)] class: String,
    children: Children,
) -> impl IntoView {
    let safe_outer = outer_radius.max(0.0);
    let safe_inset = inset.max(0.0);
    let inner_radius = (safe_outer - safe_inset).max(0.0);
    let cls = if class.is_empty() {
        "g-concentric".to_string()
    } else {
        format!("g-concentric {class}")
    };
    let style = format!(
        "--gd-outer-r: {:.1}px; --gd-concentric-r: {:.1}px; --gd-concentric-inset: {:.1}px;",
        safe_outer, inner_radius, safe_inset
    );
    let concentric_ref = NodeRef::<leptos::html::Div>::new();
    if is_circle {
        crate::base::droplet::use_droplet_clip(concentric_ref);
    }
    view! {
        <div class=cls node_ref=concentric_ref style=style data-concentric-circle=if is_circle { "true" } else { "false" }>
            {children()}
        </div>
    }
}

/// Scroll-edge visual separation style (mirrors SwiftUI 26/27 `ScrollEdgeEffectStyle`).
#[derive(Clone, Copy, Debug, PartialEq, Eq, Default)]
pub enum ScrollEdgeStyle {
    #[default]
    Soft,
    Hard,
    Automatic,
}

impl ScrollEdgeStyle {
    pub const fn as_attr(self) -> &'static str {
        match self {
            Self::Soft => "soft",
            Self::Hard => "hard",
            Self::Automatic => "automatic",
        }
    }
}

/// Which edge(s) receive the scroll-edge veil.
#[derive(Clone, Copy, Debug, PartialEq, Eq, Default)]
pub enum ScrollEdgePosition {
    #[default]
    Top,
    Bottom,
    Both,
}

impl ScrollEdgePosition {
    pub const fn as_attr(self) -> &'static str {
        match self {
            Self::Top => "top",
            Self::Bottom => "bottom",
            Self::Both => "both",
        }
    }
}

/// Scroll-edge optical veil floating above a scrolling content slot.
///
/// - `Soft`: feathered progressive blur + light neutral gradient veil, always on.
/// - `Hard`: stronger progressive blur + higher-opacity neutral coat + subtle hairline.
/// - `Automatic`: veils stay transparent until content actually scrolls beneath the edge,
///   tracked with passive scroll/resize listeners (capture phase, `on_cleanup` removal).
/// - The outer wrapper is `position: relative` and the inner `.g-scroll-edge__body` is the
///   scroll slot; veils are absolutely positioned with `pointer-events: none`.
/// - Under `prefers-reduced-transparency: reduce`, veils degrade to solid high-contrast fill.
#[component]
pub fn ScrollEdgeEffect(
    #[prop(optional)] style: ScrollEdgeStyle,
    #[prop(optional)] edge: ScrollEdgePosition,
    #[prop(optional, default = 44.0)] veil_height: f64,
    #[prop(optional)] height: Option<f64>,
    #[prop(into, optional)] class: String,
    children: Children,
) -> impl IntoView {
    let cls = if class.is_empty() {
        "g-scroll-edge".to_string()
    } else {
        format!("g-scroll-edge {class}")
    };
    let mut inline = format!("--gd-scroll-edge-h: {:.1}px;", veil_height.max(8.0));
    if let Some(h) = height {
        inline.push_str(&format!(" height: {:.1}px;", h.max(24.0)));
    }

    let show_top = matches!(edge, ScrollEdgePosition::Top | ScrollEdgePosition::Both);
    let show_bottom = matches!(edge, ScrollEdgePosition::Bottom | ScrollEdgePosition::Both);

    let (scrolled_top, set_scrolled_top) = signal(false);
    let (scrolled_bottom, set_scrolled_bottom) = signal(false);

    let host_ref = NodeRef::<leptos::html::Div>::new();
    let body_ref = NodeRef::<leptos::html::Div>::new();
    let top_sentinel = NodeRef::<leptos::html::Div>::new();
    let bot_sentinel = NodeRef::<leptos::html::Div>::new();

    let scroll_listener = StoredValue::new_local(None::<crate::base::overlay::GlobalListener>);
    {
        use std::rc::Rc;
        let measure = Rc::new(move || {
            let Some(body_el) = body_ref.get_untracked() else { return };
            let body_rect = body_el.get_bounding_client_rect();
            let mut clip_top = body_rect.top();
            let mut clip_bottom = body_rect.bottom();
            if let Some(win) = web_sys::window() {
                let vh = win.inner_height().ok().and_then(|v| v.as_f64()).unwrap_or(900.0);
                clip_top = clip_top.max(0.0);
                clip_bottom = clip_bottom.min(vh);
                let mut cur = body_el.parent_element();
                while let Some(el) = cur {
                    if let Ok(Some(cs)) = win.get_computed_style(&el) {
                        let oy = cs.get_property_value("overflow-y").unwrap_or_default();
                        if (oy == "auto" || oy == "scroll") && el.scroll_height() > el.client_height() + 1 {
                            let r = el.get_bounding_client_rect();
                            clip_top = clip_top.max(r.top());
                            clip_bottom = clip_bottom.min(r.bottom());
                            break;
                        }
                    }
                    cur = el.parent_element();
                }
            }
            let top_over = top_sentinel.get_untracked()
                .map(|el| el.get_bounding_client_rect().top() < clip_top - 1.0)
                .unwrap_or(false);
            let bot_over = bot_sentinel.get_untracked()
                .map(|el| el.get_bounding_client_rect().bottom() > clip_bottom + 1.0)
                .unwrap_or(false);
            if scrolled_top.get_untracked() != top_over {
                set_scrolled_top.set(top_over);
            }
            if scrolled_bottom.get_untracked() != bot_over {
                set_scrolled_bottom.set(bot_over);
            }
        });
        Effect::new({
            let measure = measure.clone();
            move |_| {
                let _ = body_ref.get();
                measure();
                if scroll_listener.with_value(|l| l.is_none()) {
                    if let Some(l) = crate::base::overlay::listen_window("scroll", true, {
                        let measure = measure.clone();
                        move |_| measure()
                    }) {
                        scroll_listener.set_value(Some(l));
                    }
                }
            }
        });
        let resize_listener = window_event_listener(leptos::ev::resize, move |_| measure());
        on_cleanup(move || {
            resize_listener.remove();
            scroll_listener.set_value(None);
        });
    }

    view! {
        <div
            class=cls
            style=inline
            node_ref=host_ref
            data-scroll-edge-style=style.as_attr()
            data-scroll-edge-pos=edge.as_attr()
            data-scrolled-top=move || if scrolled_top.get() { "true" } else { "false" }
            data-scrolled-bottom=move || if scrolled_bottom.get() { "true" } else { "false" }
        >
            {show_top.then(|| view! {
                <div class="g-scroll-edge__veil g-scroll-edge__veil--top" aria-hidden="true"></div>
            })}
            <div class="g-scroll-edge__body" node_ref=body_ref>
                <div class="g-scroll-edge__sentinel" node_ref=top_sentinel aria-hidden="true"></div>
                {children()}
                <div class="g-scroll-edge__sentinel" node_ref=bot_sentinel aria-hidden="true"></div>
            </div>
            {show_bottom.then(|| view! {
                <div class="g-scroll-edge__veil g-scroll-edge__veil--bottom" aria-hidden="true"></div>
            })}
        </div>
    }
}
