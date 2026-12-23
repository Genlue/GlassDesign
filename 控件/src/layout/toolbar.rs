use leptos::prelude::*;

use crate::base::icon::{Icon, IconName};

/// 窗口顶栏。空白处与标题可拖窗；内部胶囊与交互控件自动排除。
#[component]
pub fn Toolbar(children: Children) -> impl IntoView {
    view! {
        <div class="c-topbar" data-tauri-drag-region="deep">
            {children()}
        </div>
    }
}

/// 顶栏最左的窗口区（红绿灯 + 可选的导航开关）。
///
/// 它必须是 `.c-topbar` 的**第一个 flex 子项**，不是另一层绝对定位：
/// 后面标题组的位移账本（`--chrome-end`）就是按它的宽度算出来的。
/// 少了这一块，标题会平白右移「三个灯的宽度 + 一个 gap」。
#[component]
pub fn ToolbarChrome(children: Children) -> impl IntoView {
    view! {
        <div class="l-chrome" data-no-drag="true">{children()}</div>
    }
}

#[component]
pub fn ToolbarLead(children: Children) -> impl IntoView {
    view! {
        <div class="c-topbar__lead" data-no-drag="true">{children()}</div>
    }
}

#[component]
pub fn ToolbarPills(children: Children) -> impl IntoView {
    view! {
        <div class="c-topbar__pills" data-no-drag="true">{children()}</div>
    }
}

#[component]
pub fn ToolbarTitle(
    #[prop(into, optional)] title: MaybeProp<String>,
    #[prop(into, optional)] subtitle: MaybeProp<String>,
) -> impl IntoView {
    view! {
        <div class="l-row l-row--3 l-min-w-0">
            <span class="c-title">{move || title.get().unwrap_or_default()}</span>
            {move || {
                let sub = subtitle.get().unwrap_or_default();
                (!sub.is_empty()).then(|| view! { <span class="c-subtitle">{sub}</span> })
            }}
        </div>
    }
}

/// 胶囊尺寸档位。档位对应构建期生成的一套固定形状贴图；
/// `Auto` 不套 SVG filter，走纯 CSS 兜底（宽度不固定，贴图无法对齐）。
#[derive(Clone, Copy, PartialEq, Eq, Default, Debug)]
pub enum CapsuleSize {
    #[default]
    Auto,
    /// 112 × 34
    Sm,
    /// 180 × 34
    Md,
    /// 34 × 34 正圆
    Round,
}

/// 一组控件共用的玻璃胶囊。
#[component]
pub fn Capsule(
    children: Children,
    #[prop(optional)] size: CapsuleSize,
    /// 额外类名。布局需要按位置挑中某枚胶囊时用（例如 `.l-chrome__toggle`
    /// 要靠 `:has()` 被顶到导航栏右上角），不要用它改材质。
    #[prop(into, optional)]
    class: String,
) -> impl IntoView {
    let (cls, width, glass) = match size {
        CapsuleSize::Auto => ("c-capsule", None, None),
        CapsuleSize::Sm => ("c-capsule", Some("112"), Some("capsule-112")),
        CapsuleSize::Md => ("c-capsule", Some("180"), Some("capsule-180")),
        CapsuleSize::Round => (
            "c-capsule c-capsule--round c-capsule--circle",
            None,
            Some("capsule-34"),
        ),
    };
    let cls = if class.is_empty() {
        cls.to_string()
    } else {
        format!("{cls} {class}")
    };
    let droplet_ref = NodeRef::<leptos::html::Div>::new();
    crate::base::droplet::use_droplet_clip(droplet_ref);
    view! {
        <div class=cls node_ref=droplet_ref data-size=width data-glass=glass data-tauri-drag-region="false">{children()}</div>
    }
}

/// 前进 / 后退双按钮玻璃胶囊（`.c-capsule--nav` + `.c-navpair__btn` + `.c-navpair__sep`）。
///
/// 常见于内容页左上角（`<ToolbarLead>` 内），中间以细线分隔；
/// 禁用态自动降透明度并关闭指针命中。
#[component]
pub fn NavPair(
    #[prop(into, optional)] can_back: MaybeProp<bool>,
    #[prop(into, optional)] can_forward: MaybeProp<bool>,
    #[prop(optional)] on_back: Option<Callback<()>>,
    #[prop(optional)] on_forward: Option<Callback<()>>,
    #[prop(into, optional)] back_label: MaybeProp<String>,
    #[prop(into, optional)] forward_label: MaybeProp<String>,
    #[prop(into, optional)] class: String,
) -> impl IntoView {
    let is_en = move || {
        use_context::<RwSignal<crate::base::i18n::Locale, LocalStorage>>()
            .map(|l| l.get() == crate::base::i18n::Locale::En)
            .unwrap_or(false)
    };
    let back_lbl = move || {
        let custom = back_label.get().unwrap_or_default();
        if !custom.is_empty() {
            custom
        } else if is_en() {
            "Back".to_string()
        } else {
            "后退".to_string()
        }
    };
    let fwd_lbl = move || {
        let custom = forward_label.get().unwrap_or_default();
        if !custom.is_empty() {
            custom
        } else if is_en() {
            "Forward".to_string()
        } else {
            "前进".to_string()
        }
    };
    let cls = if class.is_empty() {
        "c-capsule--nav".to_string()
    } else {
        format!("c-capsule--nav {class}")
    };
    let back_disabled = move || !can_back.get().unwrap_or(false);
    let fwd_disabled = move || !can_forward.get().unwrap_or(false);

    view! {
        <Capsule class=cls>
            <button
                type="button"
                class="c-navpair__btn"
                disabled=back_disabled
                aria-label=back_lbl
                title=back_lbl
                on:click=move |_| {
                    if let Some(cb) = on_back {
                        cb.run(());
                    }
                }
            >
                <Icon name=IconName::CHEVRON_LEFT size=15 />
            </button>
            <span class="c-navpair__sep" aria-hidden="true"></span>
            <button
                type="button"
                class="c-navpair__btn"
                disabled=fwd_disabled
                aria-label=fwd_lbl
                title=fwd_lbl
                on:click=move |_| {
                    if let Some(cb) = on_forward {
                        cb.run(());
                    }
                }
            >
                <Icon name=IconName::CHEVRON_RIGHT size=15 />
            </button>
        </Capsule>
    }
}

/// 通用可展开/收缩液态玻璃胶囊（不限于搜索，可承载快捷操作、筛选条、搜索栏、播控等任意内容）。
///
/// - **收起态**（`expanded == false`）：严格收缩为 1:1 **纯圆形**悬浮胶囊（严禁超椭圆），仅展示主图标；点击即请求展开。
/// - **展开态**（`expanded == true`）：平滑展开为圆角药丸胶囊，展示主图标与 `children` 内容。
#[component]
pub fn CollapsibleCapsule(
    /// 受控展开状态；`false` 为纯圆收起态，`true` 为胶囊展开态。
    #[prop(into)]
    expanded: Signal<bool>,
    /// 图标名称（收起与展开态均显示在最左侧/正中）。
    icon: IconName,
    /// 展开态展示的任意子内容（输入框、按钮组、标签、筛选器等）。
    children: Children,
    /// 点击收起态正圆（或触发切换）时的回调，传入目标展开态 `bool`。
    #[prop(optional)]
    on_toggle: Option<Callback<bool>>,
    /// 收起态按钮无障碍标签。
    #[prop(into, optional)]
    toggle_label: MaybeProp<String>,
    /// 展开态收起按钮无障碍标签。
    #[prop(into, optional)]
    collapse_label: MaybeProp<String>,
    /// 额外类名。
    #[prop(into, optional)]
    class: String,
) -> impl IntoView {
    let is_en = move || {
        use_context::<RwSignal<crate::base::i18n::Locale, LocalStorage>>()
            .map(|l| l.get() == crate::base::i18n::Locale::En)
            .unwrap_or(false)
    };
    let dynamic_label = move || {
        if expanded.get() {
            let custom = collapse_label.get().unwrap_or_default();
            if !custom.is_empty() {
                custom
            } else if is_en() {
                "Collapse".to_string()
            } else {
                "收起".to_string()
            }
        } else {
            let custom = toggle_label.get().unwrap_or_default();
            if !custom.is_empty() {
                custom
            } else if is_en() {
                "Expand".to_string()
            } else {
                "展开".to_string()
            }
        }
    };
    let cls = if class.is_empty() {
        "c-capsule c-collapsible-capsule".to_string()
    } else {
        format!("c-capsule c-collapsible-capsule {class}")
    };

    let droplet_ref = NodeRef::<leptos::html::Div>::new();
    crate::base::droplet::use_droplet_clip(droplet_ref);
    view! {
        <div
            class=cls
            node_ref=droplet_ref
            data-expanded=move || if expanded.get() { "1" } else { "0" }
            data-tauri-drag-region="false"
        >
            <button
                type="button"
                class="c-collapsible-capsule__trigger"
                aria-expanded=move || if expanded.get() { "true" } else { "false" }
                aria-label=dynamic_label
                title=dynamic_label
                on:click=move |_| {
                    if let Some(cb) = on_toggle {
                        cb.run(!expanded.get_untracked());
                    }
                }
            >
                <Icon name=icon size=17 />
            </button>
            <div class="c-collapsible-capsule__body">
                {children()}
            </div>
        </div>
    }
}
