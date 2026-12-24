use leptos::html;
use leptos::prelude::*;

use crate::base::overlay::{listen_window, GlobalListener};

use glass_core::navigation::{sticky_is_stuck_at as is_stuck_at, DEFAULT_STICK_OFFSET};

fn find_scroll_container(el: &web_sys::Element) -> Option<web_sys::Element> {
    el.closest(".l-stage, .l-scroll").ok().flatten()
}

/// 吸顶长胶囊栏：适用于表格筛选栏、工具栏、列表摘要条等需要随滚动吸顶的场景。
///
/// - **未吸顶时**：自然平铺在页面流中，不割裂页面版式。
/// - **吸顶时**：当滚动到顶部原胶囊行下方（默认 `56px`）时，以 Q 弹果冻动效收束并
///   化身为一行悬浮液态玻璃长胶囊，稳稳停在原胶囊行的下一行，下方内容继续贯穿滚过。
#[component]
pub fn StickyBar(
    /// 是否启用吸顶化身为长胶囊（默认 `true`）。
    #[prop(default = true)]
    sticky: bool,
    /// 相对滚动容器顶部的吸顶位置（px）；`0` 走默认 `56.0`（位于顶部胶囊行下一行）。
    #[prop(optional)]
    top_offset: f64,
    /// 可选右侧操作插槽。
    #[prop(optional)]
    actions: Option<Children>,
    /// 追加到内层长胶囊容器上的自定义类名。
    #[prop(into, optional)]
    class: String,
    /// 吸顶栏主内容（标题、分段筛选、搜索框、状态标签等）。
    children: Children,
) -> impl IntoView {
    let sentinel_ref = NodeRef::<html::Div>::new();
    let pill_ref = NodeRef::<html::Div>::new();
    let stuck = RwSignal::new(false);
    let was_stuck = RwSignal::new(false);
    let listeners = StoredValue::new_local(Vec::<GlobalListener>::new());
    let offset = if top_offset > 0.0 {
        top_offset
    } else {
        DEFAULT_STICK_OFFSET
    };

    Effect::new(move |_| {
        let is_stuck = sticky && stuck.get();
        if let Some(pill) = pill_ref.get() {
            let el: web_sys::Element = pill.into();
            if is_stuck {
                crate::base::svg_lens::refresh_lens_for(&el);
            } else {
                crate::base::svg_lens::detach_lens_for(&el);
            }
        }
    });

    Effect::new(move |_| {
        listeners.set_value(Vec::new());
        if !sticky {
            stuck.set(false);
            return;
        }
        let Some(sentinel) = sentinel_ref.get() else {
            return;
        };
        let sentinel_el: web_sys::Element = sentinel.into();
        let scroller = find_scroll_container(&sentinel_el);

        let update_stuck = move || {
            let s_top = sentinel_el.get_bounding_client_rect().top();
            let c_top = scroller
                .as_ref()
                .map(|c| c.get_bounding_client_rect().top())
                .unwrap_or(0.0);
            let next = is_stuck_at(s_top, c_top, offset);
            if next != stuck.get_untracked() {
                if !next {
                    was_stuck.set(true);
                }
                stuck.set(next);
            }
        };

        update_stuck();

        let mut list = Vec::new();
        let update_scroll = update_stuck.clone();
        if let Some(l) = listen_window("scroll", true, move |_| update_scroll()) {
            list.push(l);
        }
        if let Some(l) = listen_window("resize", false, move |_| update_stuck()) {
            list.push(l);
        }
        listeners.set_value(list);
    });

    on_cleanup(move || {
        listeners.set_value(Vec::new());
    });

    let pill_cls = if class.is_empty() {
        "c-sticky-bar__pill".to_string()
    } else {
        format!("c-sticky-bar__pill {class}")
    };

    let style_attr = (top_offset > 0.0).then(|| format!("--sticky-top:{top_offset:.1}px"));

    view! {
        <div class="c-sticky-bar__sentinel" node_ref=sentinel_ref aria-hidden="true"></div>
        <div
            class="c-sticky-bar"
            data-stuck=move || if sticky && stuck.get() { "1" } else { "0" }
            data-was-stuck=move || if was_stuck.get() { "1" } else { "0" }
            style=style_attr
        >
            <div class=pill_cls node_ref=pill_ref>
                <div class="c-sticky-bar__lead">{children()}</div>
                {actions.map(|a| view! { <div class="c-sticky-bar__actions">{a()}</div> })}
            </div>
        </div>
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn sticky_threshold_triggers_when_sentinel_reaches_second_row() {
        // 滚动容器在 y=10（浏览器预览 10px 内缩），吸顶线在 10 + 56 = 66
        assert!(!is_stuck_at(140.0, 10.0, 56.0));
        assert!(is_stuck_at(67.0, 10.0, 56.0));
        assert!(is_stuck_at(20.0, 10.0, 56.0));
        assert!(is_stuck_at(-120.0, 10.0, 56.0));
    }
}
