//! 界面语言与文案表。
//!
//! 核心文案与插值实现托管在 [`glass_core::i18n`]，此处提供 Leptos context 绑定。

pub use glass_core::i18n::{fill, Locale, Strings};

use leptos::prelude::*;

/// 应用根调用一次（画廊就是 `<App/>` 那一层）。**不调用 = 中文**，行为与改动前一致。
pub fn provide_locale(locale: RwSignal<Locale, LocalStorage>) {
    provide_context(locale);
}

/// 取当前文案表。必须在响应式闭包里调（`move || t().empty_default`）才会跟语言切换重渲染。
pub fn t() -> Strings {
    match use_context::<RwSignal<Locale, LocalStorage>>() {
        Some(locale) => Strings::of(locale.get()),
        None => Strings::ZH_CN,
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn default_locale_is_chinese() {
        assert_eq!(Locale::default(), Locale::ZhCn);
        assert_eq!(Strings::of(Locale::default()).empty_default, "没有数据");
    }

    #[test]
    fn zh_strings_match_the_previous_literals() {
        let s = Strings::ZH_CN;
        assert_eq!(s.select_placeholder, "请选择");
        assert_eq!(s.close, "关闭");
        assert_eq!(s.empty_collection, "没有内容");
        assert_eq!(s.empty_tree, "暂无内容");
        assert_eq!(s.month_year_fmt, "{y} 年 {m} 月");
        assert_eq!(s.page_status_fmt, "第 {page} 页，共 {total} 页");
        assert_eq!(s.rows_selected_fmt, "{n} 行 · 已选 {m}");
        assert_eq!(s.file_limit_fmt, "{name}：最多 {limit} 个");
        assert_eq!(s.weekdays, ["一", "二", "三", "四", "五", "六", "日"]);
    }

    #[test]
    fn fill_replaces_every_placeholder() {
        let s = Strings::of(Locale::ZhCn);
        assert_eq!(
            fill(s.month_year_fmt, &[("y", "2026"), ("m", "11")]),
            "2026 年 11 月"
        );
        assert_eq!(fill(s.selected_fmt, &[("n", "3")]), "已选 3");
        assert_eq!(
            fill(s.page_status_fmt, &[("page", "2"), ("total", "9")]),
            "第 2 页，共 9 页"
        );
        assert_eq!(
            fill(s.rows_selected_fmt, &[("m", "1"), ("n", "12")]),
            "12 行 · 已选 1"
        );
        assert_eq!(fill("{a}/{b}", &[("a", "x")]), "x/{b}");
    }

    #[test]
    fn english_table_is_complete() {
        let s = Strings::of(Locale::En);
        assert_eq!(s.empty_default, "No data");
        assert_eq!(s.weekdays[0], "Mon");
        assert_eq!(fill(s.month_year_fmt, &[("y", "2026"), ("m", "11")]), "11 / 2026");
        assert!(!s.menu_label.is_empty());
        assert!(!s.close.is_empty());
        assert!(!s.loading.is_empty());
    }
}
