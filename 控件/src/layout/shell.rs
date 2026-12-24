use leptos::prelude::*;

use crate::base::icon::{Icon, IconName};
use crate::base::scrollbar;
use crate::base::overlay::OverlayHost;
use crate::widgets::toast::ToastHost;

/// 应用外壳。`.l-app` 负责圆角、外影与两栏布局。
///
/// `nav_hidden` 是**外壳状态**而不是导航栏自己的状态：收起时变的不只是
/// `.l-nav` 的 transform，还有内容列的 margin-left 与顶栏按钮的落点，
/// 三处都得在 `.l-app` 上读同一个类（`.l-app--nav-hidden`）。
#[component]
pub fn AppShell(
    #[prop(into, optional)] nav_hidden: MaybeProp<bool>,
    #[prop(into, optional)] class: String,
    children: Children,
) -> impl IntoView {
    // 浮层栈在根上 provide 一次：所有页面的 Dialog/Select 共用一条栈，
    // 否则各自 use_or_provide 会拿到互不相见的两个 host。不产生 DOM。
    let _host = OverlayHost::use_or_provide();
    let cls = move || {
        let mut c = String::from("l-app");
        if !class.is_empty() {
            c.push(' ');
            c.push_str(&class);
        }
        if nav_hidden.get().unwrap_or(false) {
            c.push_str(" l-app--nav-hidden");
        }
        c
    };
    view! { <div class=cls>{children()}<ToastHost /></div> }
}

/// 主内容列（顶栏之下）。
#[component]
pub fn Main(children: Children) -> impl IntoView {
    view! { <div class="l-main">{children()}</div> }
}

/// 滚动舞台。内容超出一屏时在这里滚。
///
/// 挂载时自动换成覆盖式滚动条（原生滚动条会占 16px 布局宽度，
/// 而且它的「悬停浮现」在 Chromium 里根本不成立，见 `base::scrollbar`）。
#[component]
pub fn ScrollArea(children: Children) -> impl IntoView {
    let stage = NodeRef::<leptos::html::Div>::new();
    Effect::new(move |_| {
        let Some(el) = stage.get() else { return };
        scrollbar::enhance(el.into());
    });
    view! { <div class="l-stage" node_ref=stage>{children()}</div> }
}

/// 侧边导航栏（窗格材质，不是玻璃）。
#[component]
pub fn NavColumn(children: Children) -> impl IntoView {
    let body = NodeRef::<leptos::html::Div>::new();
    Effect::new(move |_| {
        let Some(el) = body.get() else { return };
        // 覆盖层挂在 `.l-nav` 上，再由 scrollbar 补上 head 那一行的纵向偏移
        scrollbar::enhance(el.into());
    });
    view! {
        <aside class="l-nav c-pane" aria-label="导航栏">
            <div class="l-nav__head"></div>
            <div class="l-nav__body" node_ref=body>{children()}</div>
            <div class="c-topveil c-topveil--nav" aria-hidden="true"></div>
        </aside>
    }
}

#[component]
pub fn NavGroup(children: Children) -> impl IntoView {
    view! { <div class="c-nav" role="listbox">{children()}</div> }
}

#[component]
pub fn NavSection(#[prop(into, optional)] label: String) -> impl IntoView {
    view! { <div class="c-nav__section" role="presentation">{label}</div> }
}

#[component]
pub fn NavItem(
    #[prop(optional)] icon: Option<IconName>,
    #[prop(into, optional)] label: String,
    #[prop(into, optional)] selected: MaybeProp<bool>,
    #[prop(optional)] count: Option<u32>,
    #[prop(into, optional)] badge: String,
    #[prop(optional)] disabled: bool,
    #[prop(optional)] on_click: Option<Callback<()>>,
) -> impl IntoView {
    let aria_selected = move || {
        if selected.get().unwrap_or(false) {
            "true"
        } else {
            "false"
        }
    };
    let title = label.clone();

    view! {
        <div
            class="c-nav__item"
            role="option"
            aria-selected=aria_selected
            aria-disabled=disabled.then_some("true")
            tabindex=if disabled { "-1" } else { "0" }
            title=title
            on:click=move |_| {
                if disabled {
                    return;
                }
                if let Some(cb) = on_click {
                    cb.run(());
                }
            }
            on:keydown=move |ev: web_sys::KeyboardEvent| {
                if disabled {
                    return;
                }
                if ev.key() == "Enter" || ev.key() == " " {
                    ev.prevent_default();
                    if let Some(cb) = on_click {
                        cb.run(());
                    }
                }
            }
        >
            {icon.map(|name| view! {
                <span class="c-nav__icon"><Icon name=name size=16 /></span>
            })}
            <span class="c-nav__label">{label}</span>
            {count.map(|n| view! { <span class="c-nav__count">{n}</span> })}
            {(!badge.is_empty()).then(|| view! { <span class="c-nav__badge">{badge}</span> })}
        </div>
    }
}
