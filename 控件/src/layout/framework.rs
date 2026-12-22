//! High-level declarative Framework entry components (`GlassFrameworkApp`, `GlassScreen`).
//!
//! Designed so application developers declare structure & business state and receive
//! Edge-to-Edge unbounded Liquid Glass layout, floating toolbar capsules, theme/overlay/toast
//! hosts, and runtime resource support by default—without writing styling boilerplate.

use leptos::prelude::*;

use crate::base::i18n::{t, Locale};
use crate::base::overlay::OverlayHost;
use crate::base::resources::RuntimeResources;
use crate::base::theme::Theme;
use crate::layout::shell::{AppShell, Main, NavColumn, ScrollArea};
use crate::layout::toolbar::{Toolbar, ToolbarChrome, ToolbarLead, ToolbarPills, ToolbarTitle};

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

/// Declarative full-window application shell uniting Edge-to-Edge layout,
/// optional sidebar navigation (auto-collapsing on narrow viewports),
/// floating Liquid Glass toolbar, overlay/toast hosts, and runtime resource context.
#[component]
pub fn GlassFrameworkApp(
    /// Centered/primary window or active screen title (reactive).
    #[prop(into)]
    title: MaybeProp<String>,
    /// Optional subtitle displayed alongside the title (reactive).
    #[prop(into, optional)]
    subtitle: MaybeProp<String>,
    /// Controls whether the sidebar navigation column is hidden.
    /// When omitted, automatically collapses on viewports narrower than 768px.
    #[prop(into, optional)]
    nav_hidden: MaybeProp<bool>,
    /// Optional left-hand sidebar navigation content.
    #[prop(optional)]
    sidebar: Option<ChildrenFn>,
    /// Optional window chrome slot (e.g., `TrafficLights`).
    #[prop(optional)]
    chrome: Option<ChildrenFn>,
    /// Optional leading toolbar capsule actions (e.g., sidebar toggle / back-forward).
    #[prop(optional)]
    toolbar_lead: Option<ChildrenFn>,
    /// Optional trailing toolbar capsule actions (e.g., search / theme toggle / settings).
    #[prop(optional)]
    toolbar_actions: Option<ChildrenFn>,
    /// Main Edge-to-Edge scrollable content.
    children: Children,
) -> impl IntoView {
    let _theme = use_context::<Theme>().unwrap_or_else(Theme::provide);
    let _overlay_host = OverlayHost::use_or_provide();
    let _resources = RuntimeResources::use_or_provide();
    let has_sidebar = sidebar.is_some();

    let compact = RwSignal::new(is_compact_viewport());
    let resize_listener = window_event_listener(leptos::ev::resize, move |_| {
        let next = is_compact_viewport();
        if compact.get_untracked() != next {
            compact.set(next);
        }
    });
    on_cleanup(move || resize_listener.remove());

    let effective_nav_hidden = Signal::derive(move || {
        if !has_sidebar {
            return true;
        }
        match nav_hidden.get() {
            Some(explicit) => explicit,
            None => compact.get(),
        }
    });

    view! {
        <AppShell nav_hidden=effective_nav_hidden>
            {sidebar.map(|sb| view! { <NavColumn>{sb()}</NavColumn> })}
            <Main>
                <Toolbar>
                    {chrome.map(|ch| view! { <ToolbarChrome>{ch()}</ToolbarChrome> })}
                    {toolbar_lead.map(|ld| view! { <ToolbarLead>{ld()}</ToolbarLead> })}
                    <ToolbarTitle title=title subtitle=subtitle />
                    {toolbar_actions.map(|act| view! { <ToolbarPills>{act()}</ToolbarPills> })}
                </Toolbar>
                <ScrollArea>
                    {children()}
                </ScrollArea>
            </Main>
        </AppShell>
    }
}

/// Declarative content screen with balanced spacing, max-width rhythm, and safe-area insets.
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
        "l-page".to_string()
    } else {
        format!("l-page {class}")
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
                        <header class="l-stack l-screen-head">
                            {(!h.is_empty()).then(|| view! { <h1 class="t-title">{h}</h1> })}
                            {(!d.is_empty()).then(|| view! { <p class="t-sub">{d}</p> })}
                        </header>
                    })
                }
            }}
            {children()}
        </section>
    }
}

/// Declarative grouped settings section (`SectionTitle` + `Card`) eliminating layout boilerplate.
#[component]
pub fn GlassSettingsGroup(
    #[prop(into)] title: String,
    #[prop(into, optional)] description: String,
    children: Children,
) -> impl IntoView {
    view! {
        <section class="l-stack l-settings-group">
            <div class="l-stack l-settings-group__head">
                <crate::layout::surfaces::SectionTitle>{title}</crate::layout::surfaces::SectionTitle>
                {(!description.is_empty()).then(|| view! { <p class="t-sub">{description}</p> })}
            </div>
            <crate::layout::surfaces::Card>
                {children()}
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
#[component]
pub fn GlassLoadable<T, F, IV>(
    #[prop(into)] state: Signal<GlassLoadableState<T>>,
    #[prop(into, optional)] empty_title: MaybeProp<String>,
    #[prop(into, optional)] empty_desc: MaybeProp<String>,
    #[prop(optional)] on_retry: Option<Callback<()>>,
    children: F,
) -> impl IntoView
where
    T: Clone + Send + Sync + 'static,
    F: Fn(T) -> IV + Send + Sync + 'static,
    IV: IntoView + 'static,
{
    move || match state.get() {
        GlassLoadableState::Loading => {
            let loading_lbl = t().loading;
            view! {
                <div class="c-empty" role="status" aria-busy="true" aria-label=loading_lbl>
                    <crate::widgets::progress::Spinner />
                    <div class="c-empty__desc">{loading_lbl}</div>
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
                <crate::widgets::progress::Empty
                    title=resolved_title
                    desc=resolved_desc
                />
            }
            .into_any()
        }
        GlassLoadableState::Error(msg) => match on_retry {
            Some(cb) => view! { <GlassErrorState message=msg on_retry=cb /> }.into_any(),
            None => view! { <GlassErrorState message=msg /> }.into_any(),
        },
        GlassLoadableState::Ready(data) => children(data).into_any(),
    }
}
