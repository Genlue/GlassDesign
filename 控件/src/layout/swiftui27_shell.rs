use std::collections::BTreeMap;

use leptos::ev;
use leptos::prelude::*;

use crate::base::i18n::Locale;
use crate::base::icon::{Icon, IconName};
use crate::layout::glass_primitives::{
    GlassEffectContainer, GlassSurface, GlassSurfaceKind,
};

fn is_en_locale() -> bool {
    use_context::<RwSignal<Locale, LocalStorage>>()
        .map(|locale| locale.get() == Locale::En)
        .unwrap_or(false)
}

// ============================================================================
// 1. GlassNavigationSplitView (SwiftUI 27 adaptive 2- or 3-column split shell)
// ============================================================================

#[component]
pub fn GlassNavigationSplitView(
    #[prop(optional, default = Signal::derive(|| true))] sidebar_open: Signal<bool>,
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

    view! {
        <div
            class=cls
            style=style
            data-sidebar-open=move || if sidebar_open.get() { "true" } else { "false" }
        >
            {sidebar.map(|render_sidebar| {
                view! {
                    <aside class="g-nav-split__sidebar">
                        {render_sidebar()}
                    </aside>
                }
            })}
            {content.map(|render_content| {
                view! {
                    <section class="g-nav-split__content">
                        {render_content()}
                    </section>
                }
            })}
            <main class="g-nav-split__detail">
                {detail()}
            </main>
        </div>
    }
}

// ============================================================================
// 2. GlassNavigationStack (Declarative path-based navigation stack)
// ============================================================================

#[derive(Clone, Debug, PartialEq, Eq)]
pub struct GlassNavEntry {
    pub id: String,
    pub title: String,
}

#[component]
pub fn GlassNavigationStack(
    path: ReadSignal<Vec<GlassNavEntry>>,
    on_pop: Callback<()>,
    #[prop(into, optional)] root_title: MaybeProp<String>,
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

    view! {
        <div class=cls>
            <header class="g-nav-stack__bar">
                <Show when=can_go_back>
                    <button
                        type="button"
                        class="g-nav-stack__back"
                        aria-label=back_label
                        on:click=move |_| on_pop.run(())
                    >
                        <Icon name=IconName::CHEVRON_LEFT size=14 />
                        <span>{back_label}</span>
                    </button>
                </Show>
                <span class="g-nav-stack__title">{current_title}</span>
            </header>
            <div class="g-nav-stack__body">{children()}</div>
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

#[component]
pub fn GlassTabBar(
    items: Signal<Vec<GlassTabBarItem>>,
    selected: Signal<String>,
    on_select: Callback<String>,
    #[prop(optional, default = Signal::derive(|| false))] minimized: Signal<bool>,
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

    view! {
        <div
            class=cls
            role="tablist"
            data-minimized=move || if minimized.get() { "true" } else { "false" }
        >
            <GlassEffectContainer spacing=8.0>
                <GlassSurface kind=GlassSurfaceKind::Capsule class="g-tabbar__pill">
                    <For
                        each=move || items.get()
                        key=|item| item.id.clone()
                        children=move |item| {
                            let id = item.id.clone();
                            let id_click = item.id.clone();
                            let is_active = Signal::derive(move || selected.get() == id);
                            view! {
                                <button
                                    type="button"
                                    role="tab"
                                    class="g-tabbar__item"
                                    aria-selected=move || if is_active.get() { "true" } else { "false" }
                                    tabindex=move || if is_active.get() { "0" } else { "-1" }
                                    on:click=move |_| on_select.run(id_click.clone())
                                >
                                    {item.icon.map(|ic| view! { <Icon name=ic size=16 /> })}
                                    <span class="g-tabbar__label">{item.label.clone()}</span>
                                </button>
                            }
                        }
                    />
                </GlassSurface>
                {prominent_icon.map(|ic| {
                    view! {
                        <GlassSurface kind=GlassSurfaceKind::Capsule circle=true interactive=true>
                            <button
                                type="button"
                                class="g-tabbar__prominent"
                                aria-label=move || prominent_label.get().unwrap_or_else(|| "Action".to_string())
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
            </GlassEffectContainer>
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

#[component]
pub fn GlassCommandPalette(
    open: Signal<bool>,
    on_close: Callback<()>,
    actions: Signal<Vec<GlassCommandAction>>,
    on_execute: Callback<String>,
    #[prop(into, optional)] placeholder: MaybeProp<String>,
) -> impl IntoView {
    let (query, set_query) = signal(String::new());
    // Track active item by stable ID (never stale usize index inside keyed <For>).
    let active_id = RwSignal::new(Option::<String>::None);
    let input_ref = NodeRef::<leptos::html::Input>::new();
    let listbox_id = "gd-command-palette-listbox";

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

    // Keep active_id valid whenever filtered changes.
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

    // Reset query and focus input reliably when opening.
    Effect::new(move |_| {
        if open.get() {
            set_query.set(String::new());
            if let Some(el) = input_ref.get() {
                let _ = el.focus();
            }
        } else {
            set_query.set(String::new());
            active_id.set(None);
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
            "No matching commands"
        } else {
            "未找到匹配的命令"
        }
    };

    let on_keydown = move |ev: ev::KeyboardEvent| {
        let items = filtered.get_untracked();
        match ev.key().as_str() {
            "Escape" => {
                ev.prevent_default();
                on_close.run(());
            }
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
                if let Some(cid) = active_id.get_untracked() {
                    if items.iter().any(|a| a.id == cid) {
                        on_execute.run(cid);
                        on_close.run(());
                    }
                }
            }
            _ => {}
        }
    };

    view! {
        <Show when=move || open.get()>
            <div
                class="g-cmd-backdrop"
                role="dialog"
                aria-modal="true"
                on:click=move |_| on_close.run(())
                on:keydown=on_keydown
            >
                <div on:click=move |ev| ev.stop_propagation()>
                    <GlassSurface kind=GlassSurfaceKind::Sheet class="g-cmd-panel">
                        <input
                            node_ref=input_ref
                            type="text"
                            role="combobox"
                            aria-expanded="true"
                            aria-controls=listbox_id
                            aria-activedescendant=move || {
                                active_id.get().map(|id| format!("gd-cmd-opt-{id}")).unwrap_or_default()
                            }
                            class="g-cmd-input"
                            placeholder=default_placeholder
                            prop:value=move || query.get()
                            on:input=move |ev| {
                                set_query.set(event_target_value(&ev));
                            }
                        />
                        <div id=listbox_id class="g-cmd-list" role="listbox">
                            <Show
                                when=move || !filtered.get().is_empty()
                                fallback=move || view! {
                                    <div class="g-cmd-item" style="justify-content:center; opacity:0.65;">
                                        {empty_text}
                                    </div>
                                }
                            >
                                <For
                                    each=move || filtered.get()
                                    key=|item| item.id.clone()
                                    children=move |item| {
                                        let id_active = item.id.clone();
                                        let id_hover = item.id.clone();
                                        let id_click = item.id.clone();
                                        let dom_id = format!("gd-cmd-opt-{}", item.id);
                                        let is_selected = Signal::derive(move || active_id.get().as_deref() == Some(id_active.as_str()));
                                        view! {
                                            <button
                                                id=dom_id
                                                type="button"
                                                role="option"
                                                class="g-cmd-item"
                                                aria-selected=move || if is_selected.get() { "true" } else { "false" }
                                                data-active=move || if is_selected.get() { "true" } else { "false" }
                                                on:mouseenter=move |_| active_id.set(Some(id_hover.clone()))
                                                on:click=move |_| {
                                                    on_execute.run(id_click.clone());
                                                    on_close.run(());
                                                }
                                            >
                                                <span class="l-row l-row--2">
                                                    {item.icon.map(|ic| view! { <Icon name=ic size=15 /> })}
                                                    <span>{item.title.clone()}</span>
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
    }
}

// ============================================================================
// 6. GlassFormValidator (Cross-platform declarative form validation helper)
// ============================================================================

#[derive(Clone, Default, Debug)]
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
