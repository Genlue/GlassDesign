//! Cross-platform localization tables (`ZhCn` & `En`) and template interpolation.

#[derive(Clone, Copy, PartialEq, Eq, Debug, Default)]
pub enum Locale {
    #[default]
    ZhCn,
    En,
}

impl Locale {
    pub const fn as_str(self) -> &'static str {
        match self {
            Self::ZhCn => "zh-CN",
            Self::En => "en",
        }
    }

    pub fn from_str(s: &str) -> Option<Self> {
        match s {
            "zh" | "zh-CN" | "zh_CN" => Some(Self::ZhCn),
            "en" | "en-US" | "en_US" => Some(Self::En),
            _ => None,
        }
    }
}

#[derive(Clone, Copy, Debug)]
pub struct Strings {
    pub empty_default: &'static str,
    pub empty_collection: &'static str,
    pub empty_tree: &'static str,
    pub loading: &'static str,

    pub select_placeholder: &'static str,
    pub menu_label: &'static str,
    pub dialog_label: &'static str,
    pub popover_label: &'static str,
    pub expand_card_label: &'static str,
    pub sheet_label: &'static str,
    pub drawer_label: &'static str,
    pub table_label: &'static str,
    pub collection_label: &'static str,
    pub tree_label: &'static str,
    pub pagination_label: &'static str,
    pub file_picker_label: &'static str,

    pub close: &'static str,
    pub pin: &'static str,
    pub unpin: &'static str,
    pub cancel: &'static str,
    pub confirm: &'static str,
    pub today: &'static str,
    pub clear: &'static str,
    pub retry: &'static str,
    pub drag_close: &'static str,

    pub month_year_fmt: &'static str,
    pub day_label_fmt: &'static str,
    pub weekdays: [&'static str; 7],
    pub prev_month: &'static str,
    pub next_month: &'static str,
    pub date_label: &'static str,
    pub date_range_label: &'static str,
    pub pick_date: &'static str,
    pub pick_date_range: &'static str,
    pub pick_range_blank: &'static str,
    pub time_label: &'static str,
    pub time_range_label: &'static str,
    pub start_time: &'static str,
    pub end_time: &'static str,
    pub crosses_midnight: &'static str,
    pub hour: &'static str,
    pub minute: &'static str,
    pub second: &'static str,
    pub meridiem: &'static str,
    pub am: &'static str,
    pub pm: &'static str,

    pub prev_page: &'static str,
    pub next_page: &'static str,
    pub page_label_fmt: &'static str,
    pub pages_label: &'static str,
    pub page_status_fmt: &'static str,

    pub rows_status_fmt: &'static str,
    pub selected_fmt: &'static str,
    pub rows_selected_fmt: &'static str,
    pub edit_cell_fmt: &'static str,
    pub resize_column: &'static str,

    pub search_placeholder: &'static str,
    pub suggestions_label: &'static str,
    pub no_results: &'static str,
    pub enter_to_use: &'static str,

    pub drop_hint: &'static str,
    pub drop_sub_hint: &'static str,
    pub browse: &'static str,
    pub selected_files_label: &'static str,
    pub files_selected_fmt: &'static str,
    pub remove_fmt: &'static str,
    pub file_unsupported_fmt: &'static str,
    pub file_too_large_fmt: &'static str,
    pub file_limit_fmt: &'static str,
    pub list_sep: &'static str,

    pub required_fmt: &'static str,

    pub glass_effects_label: &'static str,
    pub glass_effects_auto: &'static str,
    pub glass_effects_blur: &'static str,
    pub glass_effects_solid: &'static str,
    pub glass_transparency_label: &'static str,
    pub glass_transparency_tinted: &'static str,
    pub glass_transparency_clear: &'static str,

    pub theme_light: &'static str,
    pub theme_dark: &'static str,
    pub theme_system: &'static str,
    pub theme_cycle_fmt: &'static str,
}

impl Strings {
    pub const ZH_CN: Self = Self {
        empty_default: "没有数据",
        empty_collection: "没有内容",
        empty_tree: "暂无内容",
        loading: "正在加载…",

        select_placeholder: "请选择",
        menu_label: "菜单",
        dialog_label: "对话框",
        popover_label: "浮层",
        expand_card_label: "扩展信息",
        sheet_label: "流程面板",
        drawer_label: "抽屉",
        table_label: "数据表",
        collection_label: "集合",
        tree_label: "树",
        pagination_label: "分页",
        file_picker_label: "选择文件",

        close: "关闭",
        pin: "固定面板",
        unpin: "取消固定",
        cancel: "取消",
        confirm: "确定",
        today: "今天",
        clear: "清除",
        retry: "重试",
        drag_close: "向下拖动关闭",

        month_year_fmt: "{y} 年 {m} 月",
        day_label_fmt: "{y} 年 {m} 月 {d} 日",
        weekdays: ["一", "二", "三", "四", "五", "六", "日"],
        prev_month: "上个月",
        next_month: "下个月",
        date_label: "日期",
        date_range_label: "日期区间",
        pick_date: "选择日期",
        pick_date_range: "选择日期区间",
        pick_range_blank: "选择区间",
        time_label: "时间",
        time_range_label: "时间区间",
        start_time: "开始时间",
        end_time: "结束时间",
        crosses_midnight: "跨零点",
        hour: "小时",
        minute: "分钟",
        second: "秒",
        meridiem: "上午或下午",
        am: "上午",
        pm: "下午",

        prev_page: "上一页",
        next_page: "下一页",
        page_label_fmt: "第 {n} 页",
        pages_label: "页码",
        page_status_fmt: "第 {page} 页，共 {total} 页",

        rows_status_fmt: "{n} 行",
        selected_fmt: "已选 {n}",
        rows_selected_fmt: "{n} 行 · 已选 {m}",
        edit_cell_fmt: "编辑 {title}",
        resize_column: "调整列宽",

        search_placeholder: "搜索",
        suggestions_label: "候选",
        no_results: "没有匹配项",
        enter_to_use: "回车使用当前输入",

        drop_hint: "把文件拖到这里",
        drop_sub_hint: "或点击选择文件",
        browse: "浏览…",
        selected_files_label: "已选文件",
        files_selected_fmt: "已选 {n} 个文件",
        remove_fmt: "移除 {name}",
        file_unsupported_fmt: "{name}：类型不支持",
        file_too_large_fmt: "{name}：超过 {size}",
        file_limit_fmt: "{name}：最多 {limit} 个",
        list_sep: "；",

        required_fmt: "{name}不能为空",

        glass_effects_label: "玻璃效果",
        glass_effects_auto: "完整效果",
        glass_effects_blur: "仅模糊",
        glass_effects_solid: "性能优先",
        glass_transparency_label: "通透度",
        glass_transparency_tinted: "完全着色",
        glass_transparency_clear: "超通透",

        theme_light: "浅色",
        theme_dark: "深色",
        theme_system: "跟随系统",
        theme_cycle_fmt: "主题：{cur}（点击切换为{next}）",
    };

    pub const EN: Self = Self {
        empty_default: "No data",
        empty_collection: "Nothing here",
        empty_tree: "No items",
        loading: "Loading…",

        select_placeholder: "Select…",
        menu_label: "Menu",
        dialog_label: "Dialog",
        popover_label: "Popover",
        expand_card_label: "Expanded card",
        sheet_label: "Sheet",
        drawer_label: "Drawer",
        table_label: "Data table",
        collection_label: "Collection",
        tree_label: "Tree",
        pagination_label: "Pagination",
        file_picker_label: "Choose files",

        close: "Close",
        pin: "Pin panel",
        unpin: "Unpin panel",
        cancel: "Cancel",
        confirm: "OK",
        today: "Today",
        clear: "Clear",
        retry: "Retry",
        drag_close: "Drag down to close",

        month_year_fmt: "{m} / {y}",
        day_label_fmt: "{m}/{d}/{y}",
        weekdays: ["Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"],
        prev_month: "Previous month",
        next_month: "Next month",
        date_label: "Date",
        date_range_label: "Date range",
        pick_date: "Pick a date",
        pick_date_range: "Pick a date range",
        pick_range_blank: "Select a range",
        time_label: "Time",
        time_range_label: "Time range",
        start_time: "Start time",
        end_time: "End time",
        crosses_midnight: "Crosses midnight",
        hour: "Hour",
        minute: "Minute",
        second: "Second",
        meridiem: "AM or PM",
        am: "AM",
        pm: "PM",

        prev_page: "Previous page",
        next_page: "Next page",
        page_label_fmt: "Page {n}",
        pages_label: "Pages",
        page_status_fmt: "Page {page} of {total}",

        rows_status_fmt: "{n} rows",
        selected_fmt: "{n} selected",
        rows_selected_fmt: "{n} rows · {m} selected",
        edit_cell_fmt: "Edit {title}",
        resize_column: "Resize column",

        search_placeholder: "Search",
        suggestions_label: "Suggestions",
        no_results: "No matches",
        enter_to_use: "Press Enter to use this text",

        drop_hint: "Drop files here",
        drop_sub_hint: "or click to choose",
        browse: "Browse…",
        selected_files_label: "Selected files",
        files_selected_fmt: "{n} files selected",
        remove_fmt: "Remove {name}",
        file_unsupported_fmt: "{name}: unsupported type",
        file_too_large_fmt: "{name}: exceeds {size}",
        file_limit_fmt: "{name}: at most {limit} files",
        list_sep: "; ",

        required_fmt: "{name} is required",

        glass_effects_label: "Glass effects",
        glass_effects_auto: "Full effects",
        glass_effects_blur: "Blur only",
        glass_effects_solid: "Prioritize performance",
        glass_transparency_label: "Transparency",
        glass_transparency_tinted: "Fully tinted",
        glass_transparency_clear: "Ultra clear",

        theme_light: "Light",
        theme_dark: "Dark",
        theme_system: "System",
        theme_cycle_fmt: "Theme: {cur} (switch to {next})",
    };

    pub const fn of(locale: Locale) -> Self {
        match locale {
            Locale::ZhCn => Self::ZH_CN,
            Locale::En => Self::EN,
        }
    }
}

pub fn fill(tpl: &str, pairs: &[(&str, &str)]) -> String {
    let mut out = tpl.to_string();
    for (key, value) in pairs {
        out = out.replace(&format!("{{{key}}}"), value);
    }
    out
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
    fn fill_replaces_every_placeholder() {
        let s = Strings::of(Locale::ZhCn);
        assert_eq!(
            fill(s.month_year_fmt, &[("y", "2026"), ("m", "11")]),
            "2026 年 11 月"
        );
        assert_eq!(
            fill(Strings::EN.page_status_fmt, &[("page", "2"), ("total", "9")]),
            "Page 2 of 9"
        );
    }
}
