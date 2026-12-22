//! High-level declarative Framework entry components (`GlassFrameworkApp`, `GlassScreen`).
//!
//! Designed so application developers declare structure & business state and receive
//! Edge-to-Edge unbounded Liquid Glass layout, floating toolbar capsules, theme/overlay/toast
//! hosts, and runtime resource support by default—without writing styling boilerplate.

use leptos::prelude::*;

use crate::base::resources::RuntimeResources;
use crate::layout::shell::{AppShell, Main, NavColumn, ScrollArea};
use crate::layout::toolbar::{Toolbar, ToolbarChrome, ToolbarLead, ToolbarPills, ToolbarTitle};

/// Declarative full-window application shell uniting Edge-to-Edge layout,
/// optional sidebar navigation, floating Liquid Glass toolbar, overlay/toast hosts,
/// and runtime resource context.
#[component]
pub fn GlassFrameworkApp(
    /// Centered/primary window or active screen title.
    #[prop(into)]
    title: String,
    /// Optional subtitle displayed alongside the title.
    #[prop(into, optional)]
    subtitle: String,
    /// Controls whether the sidebar navigation column is hidden.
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
    let _resources = RuntimeResources::use_or_provide();
    let has_sidebar = sidebar.is_some();

    view! {
        <AppShell nav_hidden=Signal::derive(move || !has_sidebar || nav_hidden.get().unwrap_or(false))>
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
                        <header class="l-stack" style="gap: var(--s-2); margin-bottom: var(--s-6);">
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
        <section class="l-stack" style="gap: var(--s-3); margin-bottom: var(--s-6);">
            <div class="l-stack" style="gap: var(--s-1);">
                <crate::layout::surfaces::SectionTitle>{title}</crate::layout::surfaces::SectionTitle>
                {(!description.is_empty()).then(|| view! { <p class="t-sub">{description}</p> })}
            </div>
            <crate::layout::surfaces::Card>
                {children()}
            </crate::layout::surfaces::Card>
        </section>
    }
}
