use leptos::html;
use leptos::prelude::*;

use crate::base::scrollbar;

/// 垂直分栏的表面层级：通过细腻底色阶差与发丝分割线区隔，取代整块大矩形外框。
#[derive(Clone, Copy, PartialEq, Eq, Default, Debug)]
pub enum ColumnTone {
    /// 与主内容面融为一体（详情栏、编辑区默认）。
    #[default]
    Plain,
    /// 微弱下沉底色 + 紧凑侧栏内边距（左侧分类导航 / 二级索引栏）。
    Subtle,
    /// 轻度抬升微透底色（三栏工作区的检查器 / 次级详情栏）。
    Elevated,
}

impl ColumnTone {
    pub(crate) fn as_attr(self) -> &'static str {
        match self {
            ColumnTone::Plain => "plain",
            ColumnTone::Subtle => "subtle",
            ColumnTone::Elevated => "elevated",
        }
    }
}

pub(crate) fn column_inline_style(width: u32, min_width: u32) -> Option<String> {
    let mut style = String::new();
    if width > 0 {
        style.push_str(&format!("--col-w: {width}px;"));
    }
    if min_width > 0 {
        style.push_str(&format!("--col-min: {min_width}px;"));
    }
    if style.is_empty() {
        None
    } else {
        Some(style)
    }
}

/// 单页多竖直栏容器。直接放在 `<Main>` 下取代 `<ScrollArea>`，让同一页面内的
/// 双栏 / 三栏从窗口最顶边上下贯穿到底边，配合独立覆盖式滚动条与顶栏渐进遮罩。
#[component]
pub fn Columns(
    /// 为 `true` 时去掉顶部 `--toolbar-h` 预留（适用于自带顶部偏移或全出血局部容器）。
    #[prop(optional)]
    flush: bool,
    #[prop(into, optional)] class: String,
    children: Children,
) -> impl IntoView {
    let cls = if class.is_empty() {
        "l-columns".to_string()
    } else {
        format!("l-columns {class}")
    };
    view! {
        <div class=cls data-flush=flush.then_some("1")>
            {children()}
        </div>
    }
}

/// `<Columns>` 内的单个独立上下贯穿垂直栏，自带覆盖式滚动条与 `.l-scroll` 约定。
#[component]
pub fn Column(
    /// 固定宽度（px）；为 `0` 时按剩余空间均分。
    #[prop(optional)]
    width: u32,
    /// 最小宽度（px）；为 `0` 时允许收缩至 `0`。
    #[prop(optional)]
    min_width: u32,
    /// 表面层级：`Subtle`（适合左侧分类栏）/ `Plain`（详情栏）/ `Elevated`。
    #[prop(optional)]
    tone: ColumnTone,
    /// 去掉栏内上下左右默认内边距，仅保留顶部顶栏避让。
    #[prop(optional)]
    flush: bool,
    #[prop(into, optional)] aria_label: String,
    #[prop(into, optional)] class: String,
    children: Children,
) -> impl IntoView {
    let scroller = NodeRef::<html::Div>::new();
    Effect::new(move |_| {
        let Some(el) = scroller.get() else { return };
        scrollbar::enhance(el.into());
    });

    let cls = if class.is_empty() {
        "l-column".to_string()
    } else {
        format!("l-column {class}")
    };
    let style = column_inline_style(width, min_width);
    let label = (!aria_label.is_empty()).then_some(aria_label);

    view! {
        <section
            class=cls
            style=style
            aria-label=label
            data-tone=tone.as_attr()
            data-fixed=(width > 0).then_some("1")
            data-min=(min_width > 0).then_some("1")
            data-flush=flush.then_some("1")
        >
            <div class="l-column__scroll l-scroll" node_ref=scroller>
                {children()}
            </div>
        </section>
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn column_tone_attrs_are_stable() {
        assert_eq!(ColumnTone::Plain.as_attr(), "plain");
        assert_eq!(ColumnTone::Subtle.as_attr(), "subtle");
        assert_eq!(ColumnTone::Elevated.as_attr(), "elevated");
    }

    #[test]
    fn column_inline_style_formats_tokens() {
        assert_eq!(column_inline_style(0, 0), None);
        assert_eq!(
            column_inline_style(220, 180).as_deref(),
            Some("--col-w: 220px;--col-min: 180px;")
        );
    }
}
