use leptos::ev;
use leptos::prelude::*;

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
/// Only initializes `InsideGlassSurface(false)` when absent so placing a container inside an
/// existing `GlassSurface` never bypasses the No Glass-on-Glass guard.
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
    let style = format!("--gd-glass-spacing: {}px;", spacing.max(0.0));
    view! {
        <div class=cls style=style data-glass-container="true">
            {children()}
        </div>
    }
}

/// Adaptive Liquid Glass surface primitive.
///
/// - Enforces **No Glass-on-Glass**: automatically degrades when nested inside another `GlassSurface`.
/// - Supports `interactive` pointer-tracking specular shimmer (`--gd-shimmer-x` / `--gd-shimmer-y`),
///   automatically suppressed when `prefers-reduced-motion: reduce` is active.
/// - Enforces strict pure circle (`border-radius: 50%; aspect-ratio: 1 / 1`) when `circle = true`.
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
    let is_nested = use_context::<InsideGlassSurface>()
        .map(|guard| guard.0)
        .unwrap_or(false);

    provide_context(InsideGlassSurface(true));

    let (shimmer_x, set_shimmer_x) = signal(50.0_f64);
    let (shimmer_y, set_shimmer_y) = signal(50.0_f64);
    let (pointer_active, set_pointer_active) = signal(false);

    let on_pointer_move = move |ev: ev::PointerEvent| {
        if !interactive || is_nested {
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
        set_pointer_active.set(false);
    };

    let cls = {
        let mut parts = vec!["g-glass-surface".to_string()];
        if interactive && !is_nested {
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

    let inline_style = move || {
        let mut s = format!(
            "--gd-shimmer-x: {:.1}%; --gd-shimmer-y: {:.1}%;",
            shimmer_x.get(),
            shimmer_y.get()
        );
        if let Some(ref t) = tint {
            if !t.trim().is_empty() {
                s.push_str(&format!(" --gd-glass-tint: {};", t.trim()));
            }
        }
        if circle {
            s.push_str(" border-radius: 50%; aspect-ratio: 1 / 1;");
        } else if let Some(r) = radius {
            s.push_str(&format!(" border-radius: {:.1}px;", r.max(0.0)));
        }
        s
    };

    view! {
        <div
            class=cls
            style=inline_style
            data-glass-kind=kind.as_attr()
            data-glass-nested=move || if is_nested { "true" } else { "false" }
            data-glass-circle=if circle { "true" } else { "false" }
            data-glass-shimmer=move || if pointer_active.get() { "active" } else { "idle" }
            on:pointermove=on_pointer_move
            on:pointerleave=on_pointer_leave
        >
            {children()}
        </div>
    }
}

/// Merges adjacent glass controls into a single continuous Liquid Glass capsule (mirrors `.glassEffectUnion`).
#[component]
pub fn GlassUnion(
    #[prop(optional)] kind: GlassSurfaceKind,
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
            {children()}
        </GlassSurface>
    }
}

/// Concentric geometry container (SwiftUI 27 concentric corner alignment).
///
/// Applies `outer_radius` to the outer wrapper, `padding: inset`, and exposes
/// `--gd-concentric-radius: max(0, outer_radius - inset)` for nested children.
/// When `is_circle = true`, strictly enforces a pure circle (`border-radius: 50%`).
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
    let style = if is_circle {
        format!(
            "border-radius: 50%; aspect-ratio: 1 / 1; --gd-concentric-radius: 50%; padding: {:.1}px;",
            safe_inset
        )
    } else {
        format!(
            "border-radius: {:.1}px; --gd-concentric-radius: {:.1}px; padding: {:.1}px;",
            safe_outer, inner_radius, safe_inset
        )
    };
    view! {
        <div class=cls style=style data-concentric-circle=if is_circle { "true" } else { "false" }>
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

/// Scroll-edge separation wrapper that renders a soft or hard optical veil beneath floating
/// toolbars and tab bars so scrolling content never muddies floating Liquid Glass chrome.
#[component]
pub fn ScrollEdgeEffect(
    #[prop(optional)] style: ScrollEdgeStyle,
    #[prop(optional)] edge: ScrollEdgePosition,
    #[prop(optional, default = 44.0)] veil_height: f64,
    #[prop(into, optional)] class: String,
    children: Children,
) -> impl IntoView {
    let cls = if class.is_empty() {
        "g-scroll-edge".to_string()
    } else {
        format!("g-scroll-edge {class}")
    };
    let inline = format!("--gd-scroll-edge-h: {:.1}px;", veil_height.max(8.0));
    view! {
        <div
            class=cls
            style=inline
            data-scroll-edge-style=style.as_attr()
            data-scroll-edge-pos=edge.as_attr()
        >
            {children()}
        </div>
    }
}
