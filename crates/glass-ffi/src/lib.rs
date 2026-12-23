//! UniFFI bindings bridging `glass-core` to macOS (SwiftUI) and Android (Jetpack Compose).

use std::collections::{HashMap, HashSet};
use std::sync::Mutex;

use glass_core::anchor::{
    compute_in_place_layout, place_popover, place_rect, place_tooltip, AnchorSpec, Placement, Rect,
    Side, Viewport,
};
use glass_core::collections::{
    cmp_cell, cycle_sort, flatten_tree, reorder_columns, sorted_row_indices, window_pages,
    DataTableRowData, RowKind, SortDir, SortSpec, TreeNodeData, TreeState,
};
use glass_core::datetime::{
    add_days, add_months, calendar_grid_42, crosses_midnight, date_key, days_in_month, format_time,
    is_leap, order_pair, parse_date, parse_time, snap_seconds, weekday_monday,
};
use glass_core::generated_tokens::DESIGN_SYSTEM_VERSION;
use glass_core::i18n::{fill, Locale, Strings};
use glass_core::icons::{all_builtin_keys, all_media_keys, icon_path, ICON_COUNT};
use glass_core::inputs::{
    format_size, initials, matches_accept, merge_unique_tokens, normalize_range_pair, quantize,
    slider_edge_refraction_factor, split_tokens,
};
use glass_core::media::{
    format_duration_ms, format_lyric_timestamp, lyric_distance_bucket, lyric_line_state,
    normalize_bar_level, spring_step, LyricLineState,
};
use glass_core::navigation::{
    compute_wave_weights, merge_toolbar_fields, next_active_after_close, normalize_tabs,
    removal_order, sticky_is_stuck_at, DocumentTabData, ToolbarFieldData,
};
use glass_core::overlay::{OverlayId, OverlayKind, OverlayStack};
use glass_core::runtime_resources::{
    is_eligible_for_rollout, is_sdk_compatible, sha256_hex, Ed25519KeyRing, HmacVerifier,
    ResourceConsent, ResourceManager, RolloutChannel, RuntimeResourceBundle, RuntimeResourceManifest,
    TierOverride,
};
use glass_core::selection::{SelectionMode, SelectionState};
use glass_core::theme::{
    derive_accent_palette, normalize_hex, parse_hex, ColorState, ThemeMode, ACCENT_PRESETS,
};
use glass_core::tokens::{
    glass_displacement_field, ColorTokens, GlassEffects, GlassOptics, GlassShapeSpec,
    GlassTierSpec, SurfaceKind, SPEC,
};
use glass_core::types::{ExpandOrigin, PlayMode, PopoverPlacement, TooltipPlacement};
use glass_core::virtual_window::{clamp as clamp_window, window as fixed_window, Heights, OVERSCAN};

uniffi::setup_scaffolding!();

/* ==========================================================================
   Enums
   ========================================================================== */

#[derive(Clone, Copy, Debug, PartialEq, Eq, uniffi::Enum)]
pub enum FfiThemeMode {
    Light,
    Dark,
    System,
}

impl From<ThemeMode> for FfiThemeMode {
    fn from(m: ThemeMode) -> Self {
        match m {
            ThemeMode::Light => Self::Light,
            ThemeMode::Dark => Self::Dark,
            ThemeMode::System => Self::System,
        }
    }
}

impl From<FfiThemeMode> for ThemeMode {
    fn from(m: FfiThemeMode) -> Self {
        match m {
            FfiThemeMode::Light => Self::Light,
            FfiThemeMode::Dark => Self::Dark,
            FfiThemeMode::System => Self::System,
        }
    }
}

#[derive(Clone, Copy, Debug, PartialEq, Eq, uniffi::Enum)]
pub enum FfiGlassEffects {
    Auto,
    Blur,
    Solid,
}

impl From<GlassEffects> for FfiGlassEffects {
    fn from(e: GlassEffects) -> Self {
        match e {
            GlassEffects::Auto => Self::Auto,
            GlassEffects::Blur => Self::Blur,
            GlassEffects::Solid => Self::Solid,
        }
    }
}

impl From<FfiGlassEffects> for GlassEffects {
    fn from(e: FfiGlassEffects) -> Self {
        match e {
            FfiGlassEffects::Auto => Self::Auto,
            FfiGlassEffects::Blur => Self::Blur,
            FfiGlassEffects::Solid => Self::Solid,
        }
    }
}

#[derive(Clone, Copy, Debug, PartialEq, Eq, uniffi::Enum)]
pub enum FfiSurfaceKind {
    Chrome,
    Panel,
    Capsule,
    Dock,
    Menu,
    Toast,
    Sheet,
    Thumb,
}

impl From<FfiSurfaceKind> for SurfaceKind {
    fn from(s: FfiSurfaceKind) -> Self {
        match s {
            FfiSurfaceKind::Chrome => Self::Chrome,
            FfiSurfaceKind::Panel => Self::Panel,
            FfiSurfaceKind::Capsule => Self::Capsule,
            FfiSurfaceKind::Dock => Self::Dock,
            FfiSurfaceKind::Menu => Self::Menu,
            FfiSurfaceKind::Toast => Self::Toast,
            FfiSurfaceKind::Sheet => Self::Sheet,
            FfiSurfaceKind::Thumb => Self::Thumb,
        }
    }
}

#[derive(Clone, Copy, Debug, PartialEq, Eq, uniffi::Enum)]
pub enum FfiLocale {
    ZhCn,
    En,
}

impl From<FfiLocale> for Locale {
    fn from(l: FfiLocale) -> Self {
        match l {
            FfiLocale::ZhCn => Self::ZhCn,
            FfiLocale::En => Self::En,
        }
    }
}

#[derive(Clone, Copy, Debug, PartialEq, Eq, uniffi::Enum)]
pub enum FfiSelectionMode {
    None,
    Single,
    Multiple,
}

impl From<FfiSelectionMode> for SelectionMode {
    fn from(m: FfiSelectionMode) -> Self {
        match m {
            FfiSelectionMode::None => Self::None,
            FfiSelectionMode::Single => Self::Single,
            FfiSelectionMode::Multiple => Self::Multiple,
        }
    }
}

#[derive(Clone, Copy, Debug, PartialEq, Eq, uniffi::Enum)]
pub enum FfiOverlayKind {
    Menu,
    Popover,
    Tooltip,
    Dialog,
    Sheet,
    Drawer,
}

impl From<FfiOverlayKind> for OverlayKind {
    fn from(k: FfiOverlayKind) -> Self {
        match k {
            FfiOverlayKind::Menu => Self::Menu,
            FfiOverlayKind::Popover => Self::Popover,
            FfiOverlayKind::Tooltip => Self::Tooltip,
            FfiOverlayKind::Dialog => Self::Dialog,
            FfiOverlayKind::Sheet => Self::Sheet,
            FfiOverlayKind::Drawer => Self::Drawer,
        }
    }
}

#[derive(Clone, Copy, Debug, PartialEq, Eq, uniffi::Enum)]
pub enum FfiSide {
    Below,
    Above,
}

impl From<Side> for FfiSide {
    fn from(s: Side) -> Self {
        match s {
            Side::Below => Self::Below,
            Side::Above => Self::Above,
        }
    }
}

#[derive(Clone, Copy, Debug, PartialEq, Eq, uniffi::Enum)]
pub enum FfiPopoverPlacement {
    BottomStart,
    BottomEnd,
    TopStart,
    TopEnd,
    RightStart,
    LeftStart,
}

impl From<FfiPopoverPlacement> for PopoverPlacement {
    fn from(p: FfiPopoverPlacement) -> Self {
        match p {
            FfiPopoverPlacement::BottomStart => Self::BottomStart,
            FfiPopoverPlacement::BottomEnd => Self::BottomEnd,
            FfiPopoverPlacement::TopStart => Self::TopStart,
            FfiPopoverPlacement::TopEnd => Self::TopEnd,
            FfiPopoverPlacement::RightStart => Self::RightStart,
            FfiPopoverPlacement::LeftStart => Self::LeftStart,
        }
    }
}

#[derive(Clone, Copy, Debug, PartialEq, Eq, uniffi::Enum)]
pub enum FfiTooltipPlacement {
    Top,
    Bottom,
    Left,
    Right,
}

impl From<FfiTooltipPlacement> for TooltipPlacement {
    fn from(p: FfiTooltipPlacement) -> Self {
        match p {
            FfiTooltipPlacement::Top => Self::Top,
            FfiTooltipPlacement::Bottom => Self::Bottom,
            FfiTooltipPlacement::Left => Self::Left,
            FfiTooltipPlacement::Right => Self::Right,
        }
    }
}

#[derive(Clone, Copy, Debug, PartialEq, Eq, uniffi::Enum)]
pub enum FfiExpandOrigin {
    TopStart,
    TopEnd,
    BottomStart,
    BottomEnd,
    Center,
}

impl From<FfiExpandOrigin> for ExpandOrigin {
    fn from(o: FfiExpandOrigin) -> Self {
        match o {
            FfiExpandOrigin::TopStart => Self::TopStart,
            FfiExpandOrigin::TopEnd => Self::TopEnd,
            FfiExpandOrigin::BottomStart => Self::BottomStart,
            FfiExpandOrigin::BottomEnd => Self::BottomEnd,
            FfiExpandOrigin::Center => Self::Center,
        }
    }
}

#[derive(Clone, Copy, Debug, PartialEq, Eq, uniffi::Enum)]
pub enum FfiSortDir {
    Asc,
    Desc,
}

impl From<SortDir> for FfiSortDir {
    fn from(d: SortDir) -> Self {
        match d {
            SortDir::Asc => Self::Asc,
            SortDir::Desc => Self::Desc,
        }
    }
}

impl From<FfiSortDir> for SortDir {
    fn from(d: FfiSortDir) -> Self {
        match d {
            FfiSortDir::Asc => Self::Asc,
            FfiSortDir::Desc => Self::Desc,
        }
    }
}

#[derive(Clone, Copy, Debug, PartialEq, Eq, uniffi::Enum)]
pub enum FfiPlayMode {
    Sequential,
    LoopList,
    LoopOne,
    Shuffle,
}

impl From<PlayMode> for FfiPlayMode {
    fn from(m: PlayMode) -> Self {
        match m {
            PlayMode::Sequential => Self::Sequential,
            PlayMode::LoopList => Self::LoopList,
            PlayMode::LoopOne => Self::LoopOne,
            PlayMode::Shuffle => Self::Shuffle,
        }
    }
}

impl From<FfiPlayMode> for PlayMode {
    fn from(m: FfiPlayMode) -> Self {
        match m {
            FfiPlayMode::Sequential => Self::Sequential,
            FfiPlayMode::LoopList => Self::LoopList,
            FfiPlayMode::LoopOne => Self::LoopOne,
            FfiPlayMode::Shuffle => Self::Shuffle,
        }
    }
}

#[derive(Clone, Copy, Debug, PartialEq, Eq, uniffi::Enum)]
pub enum FfiLyricLineState {
    Past,
    Active,
    Future,
}

impl From<LyricLineState> for FfiLyricLineState {
    fn from(s: LyricLineState) -> Self {
        match s {
            LyricLineState::Past => Self::Past,
            LyricLineState::Active => Self::Active,
            LyricLineState::Future => Self::Future,
        }
    }
}

#[derive(Clone, Debug, PartialEq, Eq, uniffi::Enum)]
pub enum FfiTreeRowKind {
    Node,
    Loading,
    Error { message: String },
}

/* ==========================================================================
   Records
   ========================================================================== */

#[derive(Clone, Copy, Debug, uniffi::Record)]
pub struct FfiRgb {
    pub r: u8,
    pub g: u8,
    pub b: u8,
}

#[derive(Clone, Copy, Debug, uniffi::Record)]
pub struct FfiRgba {
    pub r: u8,
    pub g: u8,
    pub b: u8,
    pub a: f64,
    pub argb_u32: u32,
}

impl From<glass_core::theme::Rgba> for FfiRgba {
    fn from(c: glass_core::theme::Rgba) -> Self {
        Self {
            r: c.r,
            g: c.g,
            b: c.b,
            a: c.a,
            argb_u32: c.to_argb_u32(),
        }
    }
}

#[derive(Clone, Debug, uniffi::Record)]
pub struct FfiColorTokens {
    pub glass_rgb: FfiRgb,
    pub scrim: FfiRgba,
    pub surface_window: FfiRgba,
    pub surface_content: FfiRgba,
    pub surface_elevated: FfiRgba,
    pub surface_sunken: FfiRgba,
    pub surface_card: FfiRgba,
    pub surface_card_hover: FfiRgba,
    pub surface_well: FfiRgba,
    pub surface_control: FfiRgba,
    pub surface_control_hover: FfiRgba,
    pub surface_control_active: FfiRgba,
    pub surface_control_solid: FfiRgba,
    pub surface_selection: FfiRgba,
    pub surface_selection_strong: FfiRgba,
    pub surface_hover: FfiRgba,
    pub surface_nav_selected: FfiRgba,
    pub surface_nav_card: FfiRgba,
    pub surface_nav_card_hover: FfiRgba,
    pub nav_ring: FfiRgba,
    pub text_primary: FfiRgba,
    pub text_secondary: FfiRgba,
    pub text_tertiary: FfiRgba,
    pub text_quaternary: FfiRgba,
    pub text_on_accent: FfiRgba,
    pub text_glass_1: FfiRgba,
    pub text_glass_2: FfiRgba,
    pub text_glass_3: FfiRgba,
    pub text_glass_4: FfiRgba,
    pub line: FfiRgba,
    pub line_soft: FfiRgba,
    pub line_strong: FfiRgba,
    pub line_highlight: FfiRgba,
    pub accent: FfiRgba,
    pub accent_hover: FfiRgba,
    pub accent_soft: FfiRgba,
    pub accent_ring: FfiRgba,
    pub danger: FfiRgba,
    pub danger_soft: FfiRgba,
    pub warning: FfiRgba,
    pub success: FfiRgba,
}

#[derive(Clone, Debug, uniffi::Record)]
pub struct FfiAccentPalette {
    pub base: FfiRgb,
    pub accent: FfiRgba,
    pub accent_hover: FfiRgba,
    pub accent_soft: FfiRgba,
    pub accent_ring: FfiRgba,
    pub text_on_accent: FfiRgb,
}

#[derive(Clone, Debug, uniffi::Record)]
pub struct FfiSwatchPreset {
    pub id: String,
    pub name: String,
    pub name_zh: String,
    pub hex: String,
}

#[derive(Clone, Copy, Debug, uniffi::Record)]
pub struct FfiSpacingTokens {
    pub s1: f64,
    pub s2: f64,
    pub s3: f64,
    pub s4: f64,
    pub s5: f64,
    pub s6: f64,
    pub s7: f64,
    pub s8: f64,
    pub s9: f64,
    pub s10: f64,
    pub s11: f64,
}

#[derive(Clone, Copy, Debug, uniffi::Record)]
pub struct FfiRadiusScale {
    pub xs: f64,
    pub sm: f64,
    pub md: f64,
    pub lg: f64,
    pub xl: f64,
    pub window: f64,
    pub pill: f64,
    pub corner_k: f64,
}

#[derive(Clone, Copy, Debug, uniffi::Record)]
pub struct FfiTypographyTokens {
    pub fs_11: f64,
    pub fs_12: f64,
    pub fs_13: f64,
    pub fs_15: f64,
    pub fs_17: f64,
    pub fs_22: f64,
    pub fs_28: f64,
    pub fs_34: f64,
    pub lh_tight: f64,
    pub lh_snug: f64,
    pub lh_base: f64,
    pub tracking_display: f64,
    pub tracking_title: f64,
    pub tracking_body: f64,
    pub tracking_caption: f64,
    pub tracking_section: f64,
}

#[derive(Clone, Copy, Debug, uniffi::Record)]
pub struct FfiMetricsTokens {
    pub toolbar_height: f64,
    pub capsule_height: f64,
    pub control_height_sm: f64,
    pub control_height_md: f64,
    pub control_height_lg: f64,
    pub row_height: f64,
    pub grid_gap: f64,
    pub nav_width: f64,
    pub nav_width_min: f64,
    pub nav_width_max: f64,
    pub dock_button_size: f64,
    pub dock_gap: f64,
    pub dock_padding: f64,
    pub dock_inset: f64,
    pub icon_stroke_width: f64,
    pub icon_viewbox: u16,
    pub android_min_touch_target: f64,
}

#[derive(Clone, Copy, Debug, uniffi::Record)]
pub struct FfiMotionTokens {
    pub dur_1_ms: u32,
    pub dur_2_ms: u32,
    pub dur_3_ms: u32,
    pub nav_dur_ms: u32,
    pub exit_ms: u32,
    pub toast_stay_ms: u32,
    pub toast_exit_ms: u32,
    pub lyric_spring_stiffness: f64,
    pub lyric_spring_damping: f64,
}

#[derive(Clone, Copy, Debug, uniffi::Record)]
pub struct FfiGlassOptics {
    pub band: f64,
    pub amount: f64,
    pub depth: f64,
    pub dispersion: f64,
    pub vibrancy: f64,
    pub coating: f64,
    pub stroke_half: f64,
    pub stroke_feather: f64,
    pub stroke_alpha: f64,
    pub bloom: f64,
    pub falloff: f64,
    pub light: f64,
    pub blur_k: f64,
    pub sheen: f64,
    pub sheen_depth: f64,
    pub corner_gap: f64,
    pub dark_width: f64,
    pub dark_alpha: f64,
    pub hl_bottom: f64,
    pub corner_k: f64,
}

impl From<GlassOptics> for FfiGlassOptics {
    fn from(o: GlassOptics) -> Self {
        Self {
            band: o.band,
            amount: o.amount,
            depth: o.depth,
            dispersion: o.dispersion,
            vibrancy: o.vibrancy,
            coating: o.coating,
            stroke_half: o.stroke_half,
            stroke_feather: o.stroke_feather,
            stroke_alpha: o.stroke_alpha,
            bloom: o.bloom,
            falloff: o.falloff,
            light: o.light,
            blur_k: o.blur_k,
            sheen: o.sheen,
            sheen_depth: o.sheen_depth,
            corner_gap: o.corner_gap,
            dark_width: o.dark_width,
            dark_alpha: o.dark_alpha,
            hl_bottom: o.hl_bottom,
            corner_k: o.corner_k,
        }
    }
}

impl From<FfiGlassOptics> for GlassOptics {
    fn from(o: FfiGlassOptics) -> Self {
        Self {
            band: o.band,
            amount: o.amount,
            depth: o.depth,
            dispersion: o.dispersion,
            vibrancy: o.vibrancy,
            coating: o.coating,
            stroke_half: o.stroke_half,
            stroke_feather: o.stroke_feather,
            stroke_alpha: o.stroke_alpha,
            bloom: o.bloom,
            falloff: o.falloff,
            light: o.light,
            blur_k: o.blur_k,
            sheen: o.sheen,
            sheen_depth: o.sheen_depth,
            corner_gap: o.corner_gap,
            dark_width: o.dark_width,
            dark_alpha: o.dark_alpha,
            hl_bottom: o.hl_bottom,
            corner_k: o.corner_k,
        }
    }
}

#[derive(Clone, Copy, Debug, uniffi::Record)]
pub struct FfiGlassTierSpec {
    pub level: u8,
    pub light_alpha: f64,
    pub dark_alpha: f64,
    pub blur: f64,
    pub saturate: f64,
}

impl From<GlassTierSpec> for FfiGlassTierSpec {
    fn from(s: GlassTierSpec) -> Self {
        Self {
            level: s.level,
            light_alpha: s.light_alpha,
            dark_alpha: s.dark_alpha,
            blur: s.blur,
            saturate: s.saturate,
        }
    }
}

impl From<FfiGlassTierSpec> for GlassTierSpec {
    fn from(s: FfiGlassTierSpec) -> Self {
        Self {
            level: s.level,
            light_alpha: s.light_alpha,
            dark_alpha: s.dark_alpha,
            blur: s.blur,
            saturate: s.saturate,
        }
    }
}

// ColorState contains Strings (`hex`), so remove Copy
#[derive(Clone, Debug, uniffi::Record)]
pub struct FfiColorResult {
    pub h: f64,
    pub s: f64,
    pub v: f64,
    pub a: f64,
    pub rgba: FfiRgba,
    pub hex: String,
    pub hex_rgb: String,
    pub alpha_pct: i32,
}

impl From<ColorState> for FfiColorResult {
    fn from(c: ColorState) -> Self {
        Self {
            h: c.h,
            s: c.s,
            v: c.v,
            a: c.a,
            rgba: c.rgba().into(),
            hex: c.hex(),
            hex_rgb: c.hex_rgb(),
            alpha_pct: c.alpha_pct(),
        }
    }
}

#[derive(Clone, Debug, uniffi::Record)]
pub struct FfiStrings {
    pub empty_default: String,
    pub empty_collection: String,
    pub empty_tree: String,
    pub loading: String,
    pub select_placeholder: String,
    pub menu_label: String,
    pub dialog_label: String,
    pub popover_label: String,
    pub expand_card_label: String,
    pub sheet_label: String,
    pub drawer_label: String,
    pub table_label: String,
    pub collection_label: String,
    pub tree_label: String,
    pub pagination_label: String,
    pub file_picker_label: String,
    pub close: String,
    pub pin: String,
    pub unpin: String,
    pub cancel: String,
    pub confirm: String,
    pub today: String,
    pub clear: String,
    pub retry: String,
    pub drag_close: String,
    pub month_year_fmt: String,
    pub day_label_fmt: String,
    pub weekdays: Vec<String>,
    pub prev_month: String,
    pub next_month: String,
    pub date_label: String,
    pub date_range_label: String,
    pub pick_date: String,
    pub pick_date_range: String,
    pub pick_range_blank: String,
    pub time_label: String,
    pub time_range_label: String,
    pub start_time: String,
    pub end_time: String,
    pub crosses_midnight: String,
    pub hour: String,
    pub minute: String,
    pub second: String,
    pub meridiem: String,
    pub am: String,
    pub pm: String,
    pub prev_page: String,
    pub next_page: String,
    pub page_label_fmt: String,
    pub pages_label: String,
    pub page_status_fmt: String,
    pub rows_status_fmt: String,
    pub selected_fmt: String,
    pub rows_selected_fmt: String,
    pub edit_cell_fmt: String,
    pub resize_column: String,
    pub search_placeholder: String,
    pub suggestions_label: String,
    pub no_results: String,
    pub enter_to_use: String,
    pub drop_hint: String,
    pub drop_sub_hint: String,
    pub browse: String,
    pub selected_files_label: String,
    pub files_selected_fmt: String,
    pub remove_fmt: String,
    pub file_unsupported_fmt: String,
    pub file_too_large_fmt: String,
    pub file_limit_fmt: String,
    pub list_sep: String,
    pub required_fmt: String,
    pub glass_effects_label: String,
    pub glass_effects_auto: String,
    pub glass_effects_blur: String,
    pub glass_effects_solid: String,
    pub theme_light: String,
    pub theme_dark: String,
    pub theme_system: String,
    pub theme_cycle_fmt: String,
}

impl From<Strings> for FfiStrings {
    fn from(s: Strings) -> Self {
        Self {
            empty_default: s.empty_default.into(),
            empty_collection: s.empty_collection.into(),
            empty_tree: s.empty_tree.into(),
            loading: s.loading.into(),
            select_placeholder: s.select_placeholder.into(),
            menu_label: s.menu_label.into(),
            dialog_label: s.dialog_label.into(),
            popover_label: s.popover_label.into(),
            expand_card_label: s.expand_card_label.into(),
            sheet_label: s.sheet_label.into(),
            drawer_label: s.drawer_label.into(),
            table_label: s.table_label.into(),
            collection_label: s.collection_label.into(),
            tree_label: s.tree_label.into(),
            pagination_label: s.pagination_label.into(),
            file_picker_label: s.file_picker_label.into(),
            close: s.close.into(),
            pin: s.pin.into(),
            unpin: s.unpin.into(),
            cancel: s.cancel.into(),
            confirm: s.confirm.into(),
            today: s.today.into(),
            clear: s.clear.into(),
            retry: s.retry.into(),
            drag_close: s.drag_close.into(),
            month_year_fmt: s.month_year_fmt.into(),
            day_label_fmt: s.day_label_fmt.into(),
            weekdays: s.weekdays.iter().map(|w| (*w).into()).collect(),
            prev_month: s.prev_month.into(),
            next_month: s.next_month.into(),
            date_label: s.date_label.into(),
            date_range_label: s.date_range_label.into(),
            pick_date: s.pick_date.into(),
            pick_date_range: s.pick_date_range.into(),
            pick_range_blank: s.pick_range_blank.into(),
            time_label: s.time_label.into(),
            time_range_label: s.time_range_label.into(),
            start_time: s.start_time.into(),
            end_time: s.end_time.into(),
            crosses_midnight: s.crosses_midnight.into(),
            hour: s.hour.into(),
            minute: s.minute.into(),
            second: s.second.into(),
            meridiem: s.meridiem.into(),
            am: s.am.into(),
            pm: s.pm.into(),
            prev_page: s.prev_page.into(),
            next_page: s.next_page.into(),
            page_label_fmt: s.page_label_fmt.into(),
            pages_label: s.pages_label.into(),
            page_status_fmt: s.page_status_fmt.into(),
            rows_status_fmt: s.rows_status_fmt.into(),
            selected_fmt: s.selected_fmt.into(),
            rows_selected_fmt: s.rows_selected_fmt.into(),
            edit_cell_fmt: s.edit_cell_fmt.into(),
            resize_column: s.resize_column.into(),
            search_placeholder: s.search_placeholder.into(),
            suggestions_label: s.suggestions_label.into(),
            no_results: s.no_results.into(),
            enter_to_use: s.enter_to_use.into(),
            drop_hint: s.drop_hint.into(),
            drop_sub_hint: s.drop_sub_hint.into(),
            browse: s.browse.into(),
            selected_files_label: s.selected_files_label.into(),
            files_selected_fmt: s.files_selected_fmt.into(),
            remove_fmt: s.remove_fmt.into(),
            file_unsupported_fmt: s.file_unsupported_fmt.into(),
            file_too_large_fmt: s.file_too_large_fmt.into(),
            file_limit_fmt: s.file_limit_fmt.into(),
            list_sep: s.list_sep.into(),
            required_fmt: s.required_fmt.into(),
            glass_effects_label: s.glass_effects_label.into(),
            glass_effects_auto: s.glass_effects_auto.into(),
            glass_effects_blur: s.glass_effects_blur.into(),
            glass_effects_solid: s.glass_effects_solid.into(),
            theme_light: s.theme_light.into(),
            theme_dark: s.theme_dark.into(),
            theme_system: s.theme_system.into(),
            theme_cycle_fmt: s.theme_cycle_fmt.into(),
        }
    }
}

#[derive(Clone, Debug, uniffi::Record)]
pub struct FfiSelectionResult {
    pub selected: Vec<String>,
    pub anchor: Option<String>,
    pub changed: bool,
}

#[derive(Clone, Copy, Debug, uniffi::Record)]
pub struct FfiWindow {
    pub start: u32,
    pub end: u32,
    pub offset_px: f64,
    pub tail_px: f64,
}

#[derive(Clone, Copy, Debug, uniffi::Record)]
pub struct FfiVarWindow {
    pub start: u32,
    pub end: u32,
    pub pad_top: f64,
    pub pad_bottom: f64,
}

#[derive(Clone, Debug, uniffi::Record)]
pub struct FfiOverlayPushResult {
    pub id: u32,
    pub vacated_ids: Vec<u32>,
}

#[derive(Clone, Copy, Debug, uniffi::Record)]
pub struct FfiRect {
    pub left: f64,
    pub top: f64,
    pub width: f64,
    pub height: f64,
}

impl From<FfiRect> for Rect {
    fn from(r: FfiRect) -> Self {
        Self::new(r.left, r.top, r.width, r.height)
    }
}

#[derive(Clone, Copy, Debug, uniffi::Record)]
pub struct FfiViewport {
    pub width: f64,
    pub height: f64,
}

impl From<FfiViewport> for Viewport {
    fn from(v: FfiViewport) -> Self {
        Self { width: v.width, height: v.height }
    }
}

#[derive(Clone, Copy, Debug, uniffi::Record)]
pub struct FfiAnchorSpec {
    pub gap: f64,
    pub match_width: bool,
    pub margin: f64,
    pub max_height: f64,
    pub min_width: f64,
    pub scroll: bool,
    pub flip: bool,
}

impl From<FfiAnchorSpec> for AnchorSpec {
    fn from(s: FfiAnchorSpec) -> Self {
        Self {
            gap: s.gap,
            match_width: s.match_width,
            margin: s.margin,
            max_height: s.max_height,
            min_width: s.min_width,
            scroll: s.scroll,
            flip: s.flip,
        }
    }
}

#[derive(Clone, Copy, Debug, uniffi::Record)]
pub struct FfiPlacement {
    pub side: FfiSide,
    pub left: f64,
    pub top: f64,
    pub width: f64,
    pub max_height: f64,
}

impl From<Placement> for FfiPlacement {
    fn from(p: Placement) -> Self {
        Self {
            side: p.side.into(),
            left: p.left,
            top: p.top,
            width: p.width,
            max_height: p.max_height,
        }
    }
}

#[derive(Clone, Copy, Debug, uniffi::Record)]
pub struct FfiInPlaceLayout {
    pub left: f64,
    pub top: f64,
    pub width: f64,
    pub max_height: f64,
    pub panel_h: f64,
    pub sx: f64,
    pub sy: f64,
    pub ox: f64,
    pub oy: f64,
}

#[derive(Clone, Copy, Debug, uniffi::Record)]
pub struct FfiDate {
    pub year: i32,
    pub month: u32,
    pub day: u32,
}

#[derive(Clone, Copy, Debug, uniffi::Record)]
pub struct FfiDatePair {
    pub start: FfiDate,
    pub end: FfiDate,
}

#[derive(Clone, Debug, uniffi::Record)]
pub struct FfiCalendarCell {
    pub year: i32,
    pub month: u32,
    pub day: u32,
    pub key: String,
    pub in_month: bool,
}

#[derive(Clone, Debug, uniffi::Record)]
pub struct FfiSortSpec {
    pub key: String,
    pub dir: FfiSortDir,
}

#[derive(Clone, Debug, uniffi::Record)]
pub struct FfiDataRow {
    pub id: String,
    pub cells: Vec<String>,
}

#[derive(Clone, Debug, uniffi::Record)]
pub struct FfiTreeInputNode {
    pub id: String,
    pub parent_id: Option<String>,
    pub label: String,
    pub icon: Option<String>,
    pub badge: Option<String>,
    pub disabled: bool,
    pub loading: bool,
    pub error_message: Option<String>,
}

#[derive(Clone, Debug, uniffi::Record)]
pub struct FfiFlatTreeRow {
    pub key: String,
    pub label: String,
    pub icon: Option<String>,
    pub badge: Option<String>,
    pub disabled: bool,
    pub branch: bool,
    pub expanded: bool,
    pub depth: u32,
    pub level: u32,
    pub parent: Option<String>,
    pub first_child: Option<String>,
    pub kind: FfiTreeRowKind,
}

#[derive(Clone, Copy, Debug, uniffi::Record)]
pub struct FfiRangePair {
    pub lo: f64,
    pub hi: f64,
}

#[derive(Clone, Copy, Debug, uniffi::Record)]
pub struct FfiSpringStepResult {
    pub pos: f64,
    pub vel: f64,
    pub settled: bool,
}

#[derive(Clone, Debug, uniffi::Record)]
pub struct FfiDocumentTab {
    pub id: String,
    pub label: String,
    pub dirty: bool,
    pub pinned: bool,
    pub closable: bool,
}

#[derive(Clone, Debug, uniffi::Record)]
pub struct FfiToolbarField {
    pub id: String,
    pub label: String,
    pub visible: bool,
    pub locked: bool,
}

#[derive(Clone, Copy, Debug, uniffi::Record)]
pub struct FfiWaveBarMetrics {
    pub height: f64,
    pub width: f64,
}

/* ==========================================================================
   Stateful Objects
   ========================================================================== */

#[derive(uniffi::Object)]
pub struct FfiVarHeights {
    inner: Mutex<Heights>,
}

#[uniffi::export]
impl FfiVarHeights {
    #[uniffi::constructor]
    pub fn uniform(n: u32, estimated_height: f64) -> Self {
        Self {
            inner: Mutex::new(Heights::uniform(n as usize, estimated_height)),
        }
    }

    #[uniffi::constructor]
    pub fn from_heights(heights: Vec<f64>) -> Self {
        Self {
            inner: Mutex::new(Heights::from_heights(heights)),
        }
    }

    pub fn len(&self) -> u32 {
        self.inner.lock().unwrap().len() as u32
    }

    pub fn total(&self) -> f64 {
        self.inner.lock().unwrap().total()
    }

    pub fn offset(&self, row: u32) -> f64 {
        self.inner.lock().unwrap().offset(row as usize)
    }

    pub fn set_height(&self, row: u32, height: f64) {
        self.inner.lock().unwrap().set(row as usize, height);
    }

    pub fn truncate(&self, n: u32) {
        self.inner.lock().unwrap().truncate(n as usize);
    }

    pub fn index_at(&self, y: f64) -> u32 {
        self.inner.lock().unwrap().index_at(y) as u32
    }

    pub fn window(&self, scroll_top: f64, view_h: f64, overscan_px: f64) -> FfiVarWindow {
        let w = self.inner.lock().unwrap().window(scroll_top, view_h, overscan_px);
        FfiVarWindow {
            start: w.start() as u32,
            end: w.end() as u32,
            pad_top: w.pad_top(),
            pad_bottom: w.pad_bottom(),
        }
    }
}

#[derive(uniffi::Object)]
pub struct FfiOverlayStack {
    inner: Mutex<OverlayStack>,
}

#[uniffi::export]
impl FfiOverlayStack {
    #[uniffi::constructor]
    pub fn new() -> Self {
        Self {
            inner: Mutex::new(OverlayStack::new()),
        }
    }

    pub fn push(&self, kind: FfiOverlayKind, parent_id: Option<u32>) -> FfiOverlayPushResult {
        let mut stack = self.inner.lock().unwrap();
        let (id, vacated) = stack.push(kind.into(), parent_id.map(OverlayId));
        FfiOverlayPushResult {
            id: id.0,
            vacated_ids: vacated.into_iter().map(|v| v.0).collect(),
        }
    }

    pub fn mark_closing(&self, id: u32) -> bool {
        self.inner.lock().unwrap().mark_closing(OverlayId(id))
    }

    pub fn remove(&self, id: u32) -> bool {
        self.inner.lock().unwrap().remove(OverlayId(id)).is_some()
    }

    pub fn is_open(&self, id: u32) -> bool {
        self.inner.lock().unwrap().is_open(OverlayId(id))
    }

    pub fn is_top(&self, id: u32) -> bool {
        self.inner.lock().unwrap().is_top(OverlayId(id))
    }

    pub fn top_dismiss_target(&self) -> Option<u32> {
        self.inner.lock().unwrap().top_dismiss_target().map(|id| id.0)
    }

    pub fn z_index(&self, id: u32) -> i32 {
        self.inner.lock().unwrap().z_index(OverlayId(id))
    }

    pub fn modal_depth(&self) -> u32 {
        self.inner.lock().unwrap().modal_depth() as u32
    }

    pub fn has_modal(&self) -> bool {
        self.inner.lock().unwrap().has_modal()
    }

    pub fn is_descendant(&self, ancestor: u32, candidate: u32) -> bool {
        self.inner
            .lock()
            .unwrap()
            .is_descendant(OverlayId(ancestor), OverlayId(candidate))
    }

    pub fn has_active_descendant(&self, ancestor: u32) -> bool {
        self.inner
            .lock()
            .unwrap()
            .has_active_descendant(OverlayId(ancestor))
    }
}

/* ==========================================================================
   Exported Free Functions
   ========================================================================== */

#[uniffi::export]
pub fn design_system_version() -> String {
    DESIGN_SYSTEM_VERSION.to_string()
}

#[uniffi::export]
pub fn default_overscan() -> u32 {
    OVERSCAN as u32
}

#[uniffi::export]
pub fn color_tokens_for_appearance(is_dark: bool) -> FfiColorTokens {
    let t = ColorTokens::for_appearance(is_dark);
    FfiColorTokens {
        glass_rgb: FfiRgb { r: t.glass_rgb.r, g: t.glass_rgb.g, b: t.glass_rgb.b },
        scrim: t.scrim.into(),
        surface_window: t.surface_window.into(),
        surface_content: t.surface_content.into(),
        surface_elevated: t.surface_elevated.into(),
        surface_sunken: t.surface_sunken.into(),
        surface_card: t.surface_card.into(),
        surface_card_hover: t.surface_card_hover.into(),
        surface_well: t.surface_well.into(),
        surface_control: t.surface_control.into(),
        surface_control_hover: t.surface_control_hover.into(),
        surface_control_active: t.surface_control_active.into(),
        surface_control_solid: t.surface_control_solid.into(),
        surface_selection: t.surface_selection.into(),
        surface_selection_strong: t.surface_selection_strong.into(),
        surface_hover: t.surface_hover.into(),
        surface_nav_selected: t.surface_nav_selected.into(),
        surface_nav_card: t.surface_nav_card.into(),
        surface_nav_card_hover: t.surface_nav_card_hover.into(),
        nav_ring: t.nav_ring.into(),
        text_primary: t.text_primary.into(),
        text_secondary: t.text_secondary.into(),
        text_tertiary: t.text_tertiary.into(),
        text_quaternary: t.text_quaternary.into(),
        text_on_accent: t.text_on_accent.into(),
        text_glass_1: t.text_glass_1.into(),
        text_glass_2: t.text_glass_2.into(),
        text_glass_3: t.text_glass_3.into(),
        text_glass_4: t.text_glass_4.into(),
        line: t.line.into(),
        line_soft: t.line_soft.into(),
        line_strong: t.line_strong.into(),
        line_highlight: t.line_highlight.into(),
        accent: t.accent.into(),
        accent_hover: t.accent_hover.into(),
        accent_soft: t.accent_soft.into(),
        accent_ring: t.accent_ring.into(),
        danger: t.danger.into(),
        danger_soft: t.danger_soft.into(),
        warning: t.warning.into(),
        success: t.success.into(),
    }
}

#[uniffi::export]
pub fn accent_presets() -> Vec<FfiSwatchPreset> {
    ACCENT_PRESETS
        .iter()
        .map(|p| FfiSwatchPreset {
            id: p.id.to_string(),
            name: p.name.to_string(),
            name_zh: p.name_zh.to_string(),
            hex: p.hex.to_string(),
        })
        .collect()
}

#[uniffi::export]
pub fn derive_accent_palette_for_hex(hex: String, is_dark: bool) -> FfiAccentPalette {
    let p = derive_accent_palette(&hex, is_dark);
    FfiAccentPalette {
        base: FfiRgb { r: p.base.r, g: p.base.g, b: p.base.b },
        accent: p.accent.into(),
        accent_hover: p.accent_hover.into(),
        accent_soft: p.accent_soft.into(),
        accent_ring: p.accent_ring.into(),
        text_on_accent: FfiRgb {
            r: p.text_on_accent.r,
            g: p.text_on_accent.g,
            b: p.text_on_accent.b,
        },
    }
}

#[uniffi::export]
pub fn spacing_tokens() -> FfiSpacingTokens {
    let s = SPEC.spacing;
    FfiSpacingTokens {
        s1: s.s1, s2: s.s2, s3: s.s3, s4: s.s4, s5: s.s5, s6: s.s6,
        s7: s.s7, s8: s.s8, s9: s.s9, s10: s.s10, s11: s.s11,
    }
}

#[uniffi::export]
pub fn radius_scale(smooth: bool) -> FfiRadiusScale {
    let r = if smooth { SPEC.radii_smooth } else { SPEC.radii_round };
    FfiRadiusScale {
        xs: r.xs, sm: r.sm, md: r.md, lg: r.lg, xl: r.xl,
        window: r.window, pill: r.pill, corner_k: r.corner_k,
    }
}

#[uniffi::export]
pub fn typography_tokens() -> FfiTypographyTokens {
    let t = SPEC.typography;
    FfiTypographyTokens {
        fs_11: t.fs_11, fs_12: t.fs_12, fs_13: t.fs_13, fs_15: t.fs_15,
        fs_17: t.fs_17, fs_22: t.fs_22, fs_28: t.fs_28, fs_34: t.fs_34,
        lh_tight: t.lh_tight, lh_snug: t.lh_snug, lh_base: t.lh_base,
        tracking_display: t.tracking_display, tracking_title: t.tracking_title,
        tracking_body: t.tracking_body, tracking_caption: t.tracking_caption,
        tracking_section: t.tracking_section,
    }
}

#[uniffi::export]
pub fn metrics_tokens() -> FfiMetricsTokens {
    let m = SPEC.metrics;
    FfiMetricsTokens {
        toolbar_height: m.toolbar_height,
        capsule_height: m.capsule_height,
        control_height_sm: m.control_height_sm,
        control_height_md: m.control_height_md,
        control_height_lg: m.control_height_lg,
        row_height: m.row_height,
        grid_gap: m.grid_gap,
        nav_width: m.nav_width,
        nav_width_min: m.nav_width_min,
        nav_width_max: m.nav_width_max,
        dock_button_size: m.dock_button_size,
        dock_gap: m.dock_gap,
        dock_padding: m.dock_padding,
        dock_inset: m.dock_inset,
        icon_stroke_width: m.icon_stroke_width,
        icon_viewbox: m.icon_viewbox,
        android_min_touch_target: m.android_min_touch_target,
    }
}

#[uniffi::export]
pub fn motion_tokens() -> FfiMotionTokens {
    let m = SPEC.motion;
    FfiMotionTokens {
        dur_1_ms: m.dur_1_ms,
        dur_2_ms: m.dur_2_ms,
        dur_3_ms: m.dur_3_ms,
        nav_dur_ms: m.nav_dur_ms,
        exit_ms: m.exit_ms,
        toast_stay_ms: m.toast_stay_ms,
        toast_exit_ms: m.toast_exit_ms,
        lyric_spring_stiffness: m.lyric_spring_stiffness,
        lyric_spring_damping: m.lyric_spring_damping,
    }
}

#[uniffi::export]
pub fn next_theme_mode(mode: FfiThemeMode) -> FfiThemeMode {
    ThemeMode::from(mode).next().into()
}

#[uniffi::export]
pub fn glass_effects_from_str(value: String) -> Option<FfiGlassEffects> {
    GlassEffects::from_value(&value).map(Into::into)
}

#[uniffi::export]
pub fn glass_effects_as_str(effects: FfiGlassEffects) -> String {
    GlassEffects::from(effects).as_str().to_string()
}

#[uniffi::export]
pub fn surface_optics(surface: FfiSurfaceKind) -> FfiGlassOptics {
    SurfaceKind::from(surface).optics().into()
}

#[uniffi::export]
pub fn normalize_glass_optics(optics: FfiGlassOptics) -> FfiGlassOptics {
    GlassOptics::from(optics).normalized().into()
}

#[uniffi::export]
pub fn displacement_scale(optics: FfiGlassOptics) -> f64 {
    GlassOptics::from(optics).displacement_scale()
}

#[uniffi::export]
pub fn surface_tier(surface: FfiSurfaceKind) -> FfiGlassTierSpec {
    SurfaceKind::from(surface).tier().into()
}

#[uniffi::export]
pub fn tier_blur(tier: FfiGlassTierSpec, lg: f64, blur_k: f64) -> f64 {
    GlassTierSpec::from(tier).blur_for_intensity(lg, blur_k)
}

#[uniffi::export]
pub fn tier_alpha(tier: FfiGlassTierSpec, is_dark: bool, lg: f64) -> f64 {
    GlassTierSpec::from(tier).alpha_for_intensity(is_dark, lg)
}

#[uniffi::export]
pub fn compute_displacement_map(
    width: f64,
    height: f64,
    radius: f64,
    optics: FfiGlassOptics,
    map_w: u32,
    map_h: u32,
) -> Vec<u8> {
    let o = GlassOptics::from(optics).normalized();
    let shape = GlassShapeSpec::rounded_rect(width, height, radius, o.corner_k);
    glass_displacement_field(shape, o, map_w.max(1) as usize, map_h.max(1) as usize)
}

#[uniffi::export]
pub fn parse_hex_rgba(text: String) -> Option<FfiRgba> {
    parse_hex(&text).map(Into::into)
}

#[uniffi::export]
pub fn normalize_hex_color(text: String) -> String {
    normalize_hex(&text)
}

#[uniffi::export]
pub fn color_from_hex(text: String) -> Option<FfiColorResult> {
    ColorState::from_text(&text).map(Into::into)
}

#[uniffi::export]
pub fn color_from_hsv(h: f64, s: f64, v: f64, a: f64) -> FfiColorResult {
    let state = ColorState {
        h: ((h % 360.0) + 360.0) % 360.0,
        s: s.clamp(0.0, 1.0),
        v: v.clamp(0.0, 1.0),
        a: a.clamp(0.0, 1.0),
    };
    state.into()
}

#[uniffi::export]
pub fn color_from_rgba(r: u8, g: u8, b: u8, a: f64, prev_hue: Option<f64>) -> FfiColorResult {
    let prev = prev_hue.map(|h| ColorState { h, s: 1.0, v: 1.0, a: 1.0 });
    ColorState::of(r, g, b, a, prev).into()
}

#[uniffi::export]
pub fn localized_strings(locale: FfiLocale) -> FfiStrings {
    Strings::of(locale.into()).into()
}

#[uniffi::export]
pub fn fill_template(tpl: String, keys: Vec<String>, values: Vec<String>) -> String {
    let pairs: Vec<(&str, &str)> = keys
        .iter()
        .zip(values.iter())
        .map(|(k, v)| (k.as_str(), v.as_str()))
        .collect();
    fill(&tpl, &pairs)
}

#[uniffi::export]
pub fn builtin_icon_count() -> u32 {
    ICON_COUNT as u32
}

#[uniffi::export]
pub fn icon_svg_path(key: String) -> Option<String> {
    icon_path(&key).map(str::to_string)
}

#[uniffi::export]
pub fn builtin_icon_keys() -> Vec<String> {
    all_builtin_keys().into_iter().map(str::to_string).collect()
}

#[uniffi::export]
pub fn media_icon_keys() -> Vec<String> {
    all_media_keys().into_iter().map(str::to_string).collect()
}

#[uniffi::export]
pub fn selection_click(
    mode: FfiSelectionMode,
    selected: Vec<String>,
    anchor: Option<String>,
    id: String,
    order: Vec<String>,
    toggle: bool,
    range: bool,
) -> FfiSelectionResult {
    let mut state = SelectionState::from_parts(selected, anchor);
    let changed = state.click(mode.into(), &id, &order, toggle, range);
    FfiSelectionResult {
        selected: state.ordered(&order),
        anchor: state.anchor().map(str::to_string),
        changed,
    }
}

#[uniffi::export]
pub fn selection_select_all(order: Vec<String>, anchor: Option<String>) -> FfiSelectionResult {
    let mut state = SelectionState::from_parts(Vec::new(), anchor);
    let changed = state.select_all(&order);
    FfiSelectionResult {
        selected: state.ordered(&order),
        anchor: state.anchor().map(str::to_string),
        changed,
    }
}

#[uniffi::export]
pub fn compute_fixed_window(
    scroll_top: f64,
    view_h: f64,
    row_h: f64,
    total: u32,
    overscan: u32,
) -> FfiWindow {
    let total_u = total as usize;
    let w = fixed_window(scroll_top, view_h, row_h, total_u, overscan as usize);
    FfiWindow {
        start: w.start() as u32,
        end: w.end() as u32,
        offset_px: w.offset(row_h),
        tail_px: w.tail(total_u, row_h),
    }
}

#[uniffi::export]
pub fn clamp_fixed_window(start: u32, end: u32, total: u32, row_h: f64) -> FfiWindow {
    let total_u = total as usize;
    let w = clamp_window(
        glass_core::virtual_window::Window::new(start as usize, end as usize),
        total_u,
    );
    FfiWindow {
        start: w.start() as u32,
        end: w.end() as u32,
        offset_px: w.offset(row_h),
        tail_px: w.tail(total_u, row_h),
    }
}

#[uniffi::export]
pub fn default_dropdown_spec() -> FfiAnchorSpec {
    let s = AnchorSpec::dropdown();
    FfiAnchorSpec {
        gap: s.gap,
        match_width: s.match_width,
        margin: s.margin,
        max_height: s.max_height,
        min_width: s.min_width,
        scroll: s.scroll,
        flip: s.flip,
    }
}

#[uniffi::export]
pub fn place_anchored_rect(
    anchor: FfiRect,
    panel_natural_w: f64,
    panel_content_h: f64,
    viewport: FfiViewport,
    spec: FfiAnchorSpec,
) -> FfiPlacement {
    place_rect(anchor.into(), panel_natural_w, panel_content_h, viewport.into(), spec.into()).into()
}

#[uniffi::export]
pub fn place_popover_rect(
    anchor: FfiRect,
    panel_natural_w: f64,
    panel_content_h: f64,
    viewport: FfiViewport,
    spec: FfiAnchorSpec,
    placement: FfiPopoverPlacement,
) -> FfiPlacement {
    place_popover(
        anchor.into(),
        panel_natural_w,
        panel_content_h,
        viewport.into(),
        spec.into(),
        placement.into(),
    )
    .into()
}

#[uniffi::export]
pub fn place_tooltip_rect(
    anchor: FfiRect,
    panel_w: f64,
    panel_h: f64,
    viewport: FfiViewport,
    spec: FfiAnchorSpec,
    placement: FfiTooltipPlacement,
) -> FfiPlacement {
    place_tooltip(
        anchor.into(),
        panel_w,
        panel_h,
        viewport.into(),
        spec.into(),
        placement.into(),
    )
    .into()
}

#[uniffi::export]
#[allow(clippy::too_many_arguments)]
pub fn compute_expand_layout(
    trigger: FfiRect,
    panel_w: f64,
    content_h: f64,
    max_h_cap: f64,
    viewport: FfiViewport,
    margin: f64,
    origin: FfiExpandOrigin,
) -> FfiInPlaceLayout {
    let l = compute_in_place_layout(
        trigger.into(),
        panel_w,
        content_h,
        max_h_cap,
        viewport.width,
        viewport.height,
        margin,
        origin.into(),
    );
    FfiInPlaceLayout {
        left: l.left,
        top: l.top,
        width: l.width,
        max_height: l.max_height,
        panel_h: l.panel_h,
        sx: l.sx,
        sy: l.sy,
        ox: l.ox,
        oy: l.oy,
    }
}

#[uniffi::export]
pub fn is_leap_year(year: i32) -> bool {
    is_leap(year)
}

#[uniffi::export]
pub fn month_days_count(year: i32, month: u32) -> u32 {
    days_in_month(year, month)
}

#[uniffi::export]
pub fn add_calendar_days(date: FfiDate, delta: i64) -> FfiDate {
    let (year, month, day) = add_days(date.year, date.month, date.day, delta);
    FfiDate { year, month, day }
}

#[uniffi::export]
pub fn add_calendar_months(date: FfiDate, delta: i32) -> FfiDate {
    let (year, month, day) = add_months(date.year, date.month, date.day, delta);
    FfiDate { year, month, day }
}

#[uniffi::export]
pub fn calendar_weekday_monday(date: FfiDate) -> u32 {
    weekday_monday(date.year, date.month, date.day)
}

#[uniffi::export]
pub fn parse_date_ymd(raw: String) -> Option<FfiDate> {
    parse_date(&raw).map(|(year, month, day)| FfiDate { year, month, day })
}

#[uniffi::export]
pub fn format_date_ymd(date: FfiDate) -> String {
    date_key(date.year, date.month, date.day)
}

#[uniffi::export]
pub fn build_calendar_grid_42(year: i32, month: u32) -> Vec<FfiCalendarCell> {
    calendar_grid_42(year, month)
        .into_iter()
        .map(|c| FfiCalendarCell {
            year: c.year,
            month: c.month,
            day: c.day,
            key: c.key,
            in_month: c.in_month,
        })
        .collect()
}

#[uniffi::export]
pub fn order_date_pair(a: FfiDate, b: FfiDate) -> FfiDatePair {
    let (s, e) = order_pair((a.year, a.month, a.day), (b.year, b.month, b.day));
    FfiDatePair {
        start: FfiDate { year: s.0, month: s.1, day: s.2 },
        end: FfiDate { year: e.0, month: e.1, day: e.2 },
    }
}

#[uniffi::export]
pub fn parse_time_seconds(raw: String) -> Option<u32> {
    parse_time(&raw)
}

#[uniffi::export]
pub fn format_time_seconds(seconds: u32, show_seconds: bool) -> String {
    format_time(seconds, show_seconds)
}

#[uniffi::export]
pub fn snap_time_seconds(seconds: u32, step_secs: u32) -> u32 {
    snap_seconds(seconds, step_secs)
}

#[uniffi::export]
pub fn time_crosses_midnight(start: String, end: String) -> bool {
    crosses_midnight(&start, &end)
}

#[uniffi::export]
pub fn compare_table_cells(a: String, b: String) -> i8 {
    match cmp_cell(&a, &b) {
        std::cmp::Ordering::Less => -1,
        std::cmp::Ordering::Equal => 0,
        std::cmp::Ordering::Greater => 1,
    }
}

#[uniffi::export]
pub fn cycle_table_sort(
    current: Option<FfiSortSpec>,
    key: String,
    server: bool,
) -> Option<FfiSortSpec> {
    let cur = current.map(|s| SortSpec::new(s.key, s.dir.into()));
    cycle_sort(cur.as_ref(), &key, server).map(|s| FfiSortSpec {
        key: s.key,
        dir: s.dir.into(),
    })
}

#[uniffi::export]
pub fn sorted_table_row_indices(
    rows: Vec<FfiDataRow>,
    col_keys: Vec<String>,
    spec: Option<FfiSortSpec>,
) -> Vec<u32> {
    let data: Vec<DataTableRowData> = rows
        .into_iter()
        .map(|r| DataTableRowData { id: r.id, cells: r.cells })
        .collect();
    let s = spec.map(|sp| SortSpec::new(sp.key, sp.dir.into()));
    sorted_row_indices(&data, &col_keys, s.as_ref())
        .into_iter()
        .map(|i| i as u32)
        .collect()
}

#[uniffi::export]
pub fn reorder_table_columns(mut order: Vec<String>, from: u32, insert: u32) -> Vec<String> {
    reorder_columns(&mut order, from as usize, insert as usize);
    order
}

#[uniffi::export]
pub fn flatten_tree_nodes(
    nodes: Vec<FfiTreeInputNode>,
    expanded_ids: Vec<String>,
    loading_label: String,
) -> Vec<FfiFlatTreeRow> {
    let mut children_map: HashMap<Option<String>, Vec<FfiTreeInputNode>> = HashMap::new();
    for n in nodes {
        children_map.entry(n.parent_id.clone()).or_default().push(n);
    }
    fn build_branch(
        parent: Option<String>,
        map: &HashMap<Option<String>, Vec<FfiTreeInputNode>>,
        depth: usize,
    ) -> Vec<TreeNodeData> {
        if depth > 64 {
            return Vec::new();
        }
        let Some(list) = map.get(&parent) else {
            return Vec::new();
        };
        list.iter()
            .map(|n| TreeNodeData {
                id: n.id.clone(),
                label: n.label.clone(),
                icon: n.icon.clone(),
                badge: n.badge.clone(),
                children: build_branch(Some(n.id.clone()), map, depth + 1),
                disabled: n.disabled,
                state: if n.loading {
                    Some(TreeState::Loading)
                } else {
                    n.error_message.clone().map(TreeState::Error)
                },
            })
            .collect()
    }
    let roots = build_branch(None, &children_map, 0);
    let expanded: HashSet<String> = expanded_ids.into_iter().collect();
    flatten_tree(&roots, &expanded, &loading_label)
        .into_iter()
        .map(|r| FfiFlatTreeRow {
            key: r.key,
            label: r.label,
            icon: r.icon,
            badge: r.badge,
            disabled: r.disabled,
            branch: r.branch,
            expanded: r.expanded,
            depth: r.depth as u32,
            level: r.level as u32,
            parent: r.parent,
            first_child: r.first_child,
            kind: match r.kind {
                RowKind::Node => FfiTreeRowKind::Node,
                RowKind::Loading => FfiTreeRowKind::Loading,
                RowKind::Error(message) => FfiTreeRowKind::Error { message },
            },
        })
        .collect()
}

#[uniffi::export]
pub fn pagination_window_pages(current: u32, total: u32) -> Vec<Option<u32>> {
    window_pages(current, total)
}

#[uniffi::export]
pub fn quantize_value(value: f64, min: f64, max: f64, step: f64) -> f64 {
    quantize(value, min, max, step)
}

#[uniffi::export]
pub fn normalize_range_values(a: f64, b: f64, min: f64, max: f64, step: f64) -> FfiRangePair {
    let (lo, hi) = normalize_range_pair(a, b, min, max, step);
    FfiRangePair { lo, hi }
}

#[uniffi::export]
pub fn slider_refraction_factor(progress: f64) -> f64 {
    slider_edge_refraction_factor(progress)
}

#[uniffi::export]
pub fn split_input_tokens(raw: String) -> Vec<String> {
    split_tokens(&raw)
}

#[uniffi::export]
pub fn merge_input_tokens(existing: Vec<String>, raw: String, max: u32) -> Vec<String> {
    merge_unique_tokens(&existing, &raw, max as usize)
}

#[uniffi::export]
pub fn compute_initials(name: String) -> String {
    initials(&name)
}

#[uniffi::export]
pub fn format_byte_size(bytes: f64) -> String {
    format_size(bytes)
}

#[uniffi::export]
pub fn file_matches_accept(name: String, mime: String, tokens: Vec<String>) -> bool {
    matches_accept(&name, &mime, &tokens)
}

#[uniffi::export]
pub fn next_play_mode(mode: FfiPlayMode) -> FfiPlayMode {
    PlayMode::from(mode).next().into()
}

#[uniffi::export]
pub fn play_mode_icon_key(mode: FfiPlayMode) -> String {
    PlayMode::from(mode).icon_key().to_string()
}

#[uniffi::export]
pub fn format_media_duration_ms(ms: u64) -> String {
    format_duration_ms(ms)
}

#[uniffi::export]
pub fn format_media_lyric_timestamp(ms: u64) -> String {
    format_lyric_timestamp(ms)
}

#[uniffi::export]
pub fn compute_lyric_line_state(idx: u32, active: Option<u32>) -> FfiLyricLineState {
    lyric_line_state(idx as usize, active.map(|a| a as usize)).into()
}

#[uniffi::export]
pub fn compute_lyric_distance_bucket(idx: u32, active: Option<u32>) -> String {
    lyric_distance_bucket(idx as usize, active.map(|a| a as usize)).to_string()
}

#[uniffi::export]
pub fn normalize_spectrum_bar(value: f32, active: bool) -> f32 {
    normalize_bar_level(value, active)
}

#[uniffi::export]
pub fn step_lyric_spring(pos: f64, vel: f64, target: f64, dt_sec: f64) -> FfiSpringStepResult {
    let r = spring_step(pos, vel, target, dt_sec);
    FfiSpringStepResult {
        pos: r.pos,
        vel: r.vel,
        settled: r.settled,
    }
}

#[uniffi::export]
pub fn normalize_document_tabs(tabs: Vec<FfiDocumentTab>) -> Vec<FfiDocumentTab> {
    let input: Vec<DocumentTabData> = tabs
        .into_iter()
        .map(|t| DocumentTabData {
            id: t.id,
            label: t.label,
            dirty: t.dirty,
            pinned: t.pinned,
            closable: t.closable,
        })
        .collect();
    normalize_tabs(input)
        .into_iter()
        .map(|t| FfiDocumentTab {
            id: t.id,
            label: t.label,
            dirty: t.dirty,
            pinned: t.pinned,
            closable: t.closable,
        })
        .collect()
}

#[uniffi::export]
pub fn next_tab_after_close(tabs: Vec<FfiDocumentTab>, closing_id: String) -> Option<String> {
    let input: Vec<DocumentTabData> = tabs
        .into_iter()
        .map(|t| DocumentTabData {
            id: t.id,
            label: t.label,
            dirty: t.dirty,
            pinned: t.pinned,
            closable: t.closable,
        })
        .collect();
    next_active_after_close(&input, &closing_id)
}

#[uniffi::export]
pub fn toolbar_overflow_removal_order(action_ids: Vec<String>, priority: Vec<String>) -> Vec<String> {
    removal_order(&action_ids, &priority)
}

#[uniffi::export]
pub fn merge_toolbar_customization(
    defaults: Vec<FfiToolbarField>,
    saved_ids: Vec<String>,
    saved_visible: Vec<bool>,
) -> Vec<FfiToolbarField> {
    let d: Vec<ToolbarFieldData> = defaults
        .into_iter()
        .map(|f| ToolbarFieldData {
            id: f.id,
            label: f.label,
            visible: f.visible,
            locked: f.locked,
        })
        .collect();
    let saved: Vec<(String, bool)> = saved_ids.into_iter().zip(saved_visible).collect();
    merge_toolbar_fields(d, &saved)
        .into_iter()
        .map(|f| FfiToolbarField {
            id: f.id,
            label: f.label,
            visible: f.visible,
            locked: f.locked,
        })
        .collect()
}

#[uniffi::export]
pub fn compute_section_wave_weights(
    count: u32,
    active_idx: u32,
    track_height: f64,
) -> Vec<FfiWaveBarMetrics> {
    compute_wave_weights(count as usize, active_idx as usize, track_height)
        .into_iter()
        .map(|m| FfiWaveBarMetrics {
            height: m.height,
            width: m.width,
        })
        .collect()
}

#[uniffi::export]
pub fn sticky_bar_is_stuck(sentinel_top: f64, container_top: f64, stick_offset: f64) -> bool {
    sticky_is_stuck_at(sentinel_top, container_top, stick_offset)
}

/* ==========================================================================
   Runtime Resources & Auto-Update Engine (SDK / Runtime Separation)
   ========================================================================== */

#[derive(Clone, Copy, Debug, PartialEq, Eq, uniffi::Enum)]
pub enum FfiRolloutChannel {
    Stable,
    Beta,
    Canary,
}

impl From<FfiRolloutChannel> for RolloutChannel {
    fn from(c: FfiRolloutChannel) -> Self {
        match c {
            FfiRolloutChannel::Stable => Self::Stable,
            FfiRolloutChannel::Beta => Self::Beta,
            FfiRolloutChannel::Canary => Self::Canary,
        }
    }
}

impl From<RolloutChannel> for FfiRolloutChannel {
    fn from(c: RolloutChannel) -> Self {
        match c {
            RolloutChannel::Stable => Self::Stable,
            RolloutChannel::Beta => Self::Beta,
            RolloutChannel::Canary => Self::Canary,
        }
    }
}

#[derive(Clone, Copy, Debug, PartialEq, Eq, uniffi::Enum)]
pub enum FfiResourceConsent {
    Disabled,
    NotifyOnly,
    AutoApplyCompatible,
}

impl From<FfiResourceConsent> for ResourceConsent {
    fn from(c: FfiResourceConsent) -> Self {
        match c {
            FfiResourceConsent::Disabled => Self::Disabled,
            FfiResourceConsent::NotifyOnly => Self::NotifyOnly,
            FfiResourceConsent::AutoApplyCompatible => Self::AutoApplyCompatible,
        }
    }
}

impl From<ResourceConsent> for FfiResourceConsent {
    fn from(c: ResourceConsent) -> Self {
        match c {
            ResourceConsent::Disabled => Self::Disabled,
            ResourceConsent::NotifyOnly => Self::NotifyOnly,
            ResourceConsent::AutoApplyCompatible => Self::AutoApplyCompatible,
        }
    }
}

#[derive(Clone, Debug, uniffi::Record)]
pub struct FfiKeyValue {
    pub key: String,
    pub value: String,
}

#[derive(Clone, Debug, uniffi::Record)]
pub struct FfiKeyFloat {
    pub key: String,
    pub value: f64,
}

#[derive(Clone, Debug, uniffi::Record)]
pub struct FfiTierOverride {
    pub surface: FfiSurfaceKind,
    pub light_alpha: Option<f64>,
    pub dark_alpha: Option<f64>,
    pub blur: Option<f64>,
    pub saturate: Option<f64>,
}

#[derive(Clone, Debug, uniffi::Record)]
pub struct FfiRuntimeResourceBundle {
    pub schema_version: u32,
    pub bundle_id: String,
    pub version: String,
    pub min_sdk_version: String,
    pub max_sdk_version: Option<String>,
    pub channel: FfiRolloutChannel,
    pub rollout_percent: u8,
    pub published_at_epoch_s: u64,
    pub expires_at_epoch_s: Option<u64>,
    pub key_id: Option<String>,
    pub sha256: String,
    pub signature_alg: String,
    pub signature: String,
    pub accent_default: Option<String>,
    pub light_color_overrides: Vec<FfiKeyValue>,
    pub dark_color_overrides: Vec<FfiKeyValue>,
    pub optics_overrides: Vec<FfiKeyFloat>,
    pub tier_overrides: Vec<FfiTierOverride>,
    pub custom_icons: Vec<FfiKeyValue>,
    pub css_var_overrides: Vec<FfiKeyValue>,
}

impl From<FfiRuntimeResourceBundle> for RuntimeResourceBundle {
    fn from(b: FfiRuntimeResourceBundle) -> Self {
        Self {
            schema_version: b.schema_version,
            bundle_id: b.bundle_id,
            version: b.version,
            min_sdk_version: b.min_sdk_version,
            max_sdk_version: b.max_sdk_version,
            channel: b.channel.into(),
            rollout_percent: b.rollout_percent,
            published_at_epoch_s: b.published_at_epoch_s,
            expires_at_epoch_s: b.expires_at_epoch_s,
            key_id: b.key_id,
            sha256: b.sha256,
            signature_alg: b.signature_alg,
            signature: b.signature,
            accent_default: b.accent_default,
            light_color_overrides: b
                .light_color_overrides
                .into_iter()
                .map(|kv| (kv.key, kv.value))
                .collect(),
            dark_color_overrides: b
                .dark_color_overrides
                .into_iter()
                .map(|kv| (kv.key, kv.value))
                .collect(),
            optics_overrides: b
                .optics_overrides
                .into_iter()
                .map(|kf| (kf.key, kf.value))
                .collect(),
            tier_overrides: b
                .tier_overrides
                .into_iter()
                .map(|t| TierOverride {
                    surface: t.surface.into(),
                    light_alpha: t.light_alpha,
                    dark_alpha: t.dark_alpha,
                    blur: t.blur,
                    saturate: t.saturate,
                })
                .collect(),
            custom_icons: b
                .custom_icons
                .into_iter()
                .map(|kv| (kv.key, kv.value))
                .collect(),
            css_var_overrides: b
                .css_var_overrides
                .into_iter()
                .map(|kv| (kv.key, kv.value))
                .collect(),
        }
    }
}

#[derive(Clone, Debug, uniffi::Record)]
pub struct FfiActivationOutcome {
    pub ok: bool,
    pub error_code: Option<String>,
    pub active_version: Option<String>,
    pub previous_version: Option<String>,
}

#[derive(Clone, Debug, uniffi::Record)]
pub struct FfiRollbackResult {
    pub rolled_back: bool,
    pub active_version: Option<String>,
    pub using_embedded_fallback: bool,
}

#[derive(uniffi::Object)]
pub struct FfiResourceManager {
    inner: Mutex<(ResourceManager, Ed25519KeyRing)>,
}

#[uniffi::export]
impl FfiResourceManager {
    #[uniffi::constructor]
    pub fn new(
        sdk_version: String,
        consent: FfiResourceConsent,
        channel: FfiRolloutChannel,
        install_id: String,
    ) -> Self {
        Self {
            inner: Mutex::new((
                ResourceManager::new(sdk_version, consent.into(), channel.into(), install_id),
                Ed25519KeyRing::new(),
            )),
        }
    }

    pub fn consent(&self) -> FfiResourceConsent {
        self.inner
            .lock()
            .map(|g| g.0.consent.into())
            .unwrap_or(FfiResourceConsent::Disabled)
    }

    pub fn set_consent(&self, consent: FfiResourceConsent) {
        if let Ok(mut guard) = self.inner.lock() {
            if consent == FfiResourceConsent::Disabled {
                guard.0.disable_and_clear();
            } else {
                guard.0.consent = consent.into();
            }
        }
    }

    /// Disables remote updates and immediately clears active/previous overrides while keeping
    /// high-water marks and quarantine lists.
    pub fn disable_and_clear(&self) {
        if let Ok(mut guard) = self.inner.lock() {
            guard.0.disable_and_clear();
        }
    }

    pub fn channel(&self) -> FfiRolloutChannel {
        self.inner
            .lock()
            .map(|g| g.0.channel.into())
            .unwrap_or(FfiRolloutChannel::Stable)
    }

    pub fn set_channel(&self, channel: FfiRolloutChannel) {
        if let Ok(mut guard) = self.inner.lock() {
            guard.0.channel = channel.into();
        }
    }

    pub fn add_trusted_ed25519_key(&self, key_id: String, public_key_hex: String) -> bool {
        self.inner
            .lock()
            .map(|mut g| g.1.add_key_hex(key_id, &public_key_hex))
            .unwrap_or(false)
    }

    pub fn remove_trusted_ed25519_key(&self, key_id: String) -> bool {
        self.inner
            .lock()
            .map(|mut g| g.1.remove_key(&key_id))
            .unwrap_or(false)
    }

    pub fn clear_trusted_keys(&self) {
        if let Ok(mut guard) = self.inner.lock() {
            guard.1.clear();
        }
    }

    pub fn is_using_embedded_fallback(&self) -> bool {
        self.inner
            .lock()
            .map(|g| g.0.is_using_embedded_fallback())
            .unwrap_or(true)
    }

    pub fn is_circuit_breaker_tripped(&self) -> bool {
        self.inner
            .lock()
            .map(|g| g.0.circuit_breaker_tripped)
            .unwrap_or(false)
    }

    pub fn active_version(&self) -> Option<String> {
        self.inner
            .lock()
            .ok()
            .and_then(|g| g.0.active_version().map(|s| s.to_string()))
    }

    pub fn quarantined_versions(&self) -> Vec<String> {
        self.inner
            .lock()
            .map(|g| {
                g.0.quarantined_versions
                    .iter()
                    .map(|(id, ver)| format!("{id}@{ver}"))
                    .collect()
            })
            .unwrap_or_default()
    }

    pub fn clear_quarantine(&self) {
        if let Ok(mut guard) = self.inner.lock() {
            guard.0.clear_quarantine();
        }
    }

    pub fn activate_bundle(
        &self,
        bundle: FfiRuntimeResourceBundle,
        hmac_secret: Option<String>,
        now_epoch_s: Option<u64>,
        explicit_user_approval: bool,
    ) -> FfiActivationOutcome {
        let Ok(mut guard) = self.inner.lock() else {
            return FfiActivationOutcome {
                ok: false,
                error_code: Some("lock_poisoned".to_string()),
                active_version: None,
                previous_version: None,
            };
        };
        let core_bundle: RuntimeResourceBundle = bundle.into();
        let (mgr, keyring) = &mut *guard;
        // Security-first: when trusted Ed25519 keys are registered, always verify with the keyring
        // and refuse HMAC downgrade.
        let res = if !keyring.is_empty() {
            mgr.activate_bundle_at(core_bundle, Some(keyring), now_epoch_s, explicit_user_approval)
        } else if let Some(secret) = hmac_secret.as_deref() {
            let verifier = HmacVerifier(secret.as_bytes());
            mgr.activate_bundle_at(core_bundle, Some(&verifier), now_epoch_s, explicit_user_approval)
        } else {
            mgr.activate_bundle_at(core_bundle, None, now_epoch_s, explicit_user_approval)
        };
        match res {
            Ok(r) => FfiActivationOutcome {
                ok: true,
                error_code: None,
                active_version: Some(r.version),
                previous_version: r.previous_version,
            },
            Err(e) => FfiActivationOutcome {
                ok: false,
                error_code: Some(e.as_str().to_string()),
                active_version: mgr.active_version().map(|s| s.to_string()),
                previous_version: None,
            },
        }
    }

    pub fn activate_json_bundle(
        &self,
        raw_json: String,
        hmac_secret: Option<String>,
        now_epoch_s: Option<u64>,
        explicit_user_approval: bool,
    ) -> FfiActivationOutcome {
        let Ok(mut guard) = self.inner.lock() else {
            return FfiActivationOutcome {
                ok: false,
                error_code: Some("lock_poisoned".to_string()),
                active_version: None,
                previous_version: None,
            };
        };
        let (mgr, keyring) = &mut *guard;
        let res = if !keyring.is_empty() {
            mgr.activate_json_bundle_at(&raw_json, Some(keyring), now_epoch_s, explicit_user_approval)
        } else if let Some(secret) = hmac_secret.as_deref() {
            let verifier = HmacVerifier(secret.as_bytes());
            mgr.activate_json_bundle_at(&raw_json, Some(&verifier), now_epoch_s, explicit_user_approval)
        } else {
            mgr.activate_json_bundle_at(&raw_json, None, now_epoch_s, explicit_user_approval)
        };
        match res {
            Ok(r) => FfiActivationOutcome {
                ok: true,
                error_code: None,
                active_version: Some(r.version),
                previous_version: r.previous_version,
            },
            Err(e) => FfiActivationOutcome {
                ok: false,
                error_code: Some(e.as_str().to_string()),
                active_version: mgr.active_version().map(|s| s.to_string()),
                previous_version: None,
            },
        }
    }

    pub fn rollback(&self) -> FfiRollbackResult {
        let Ok(mut guard) = self.inner.lock() else {
            return FfiRollbackResult {
                rolled_back: false,
                active_version: None,
                using_embedded_fallback: true,
            };
        };
        let r = guard.0.rollback();
        FfiRollbackResult {
            rolled_back: r.rolled_back,
            active_version: r.active_version,
            using_embedded_fallback: r.using_embedded_fallback,
        }
    }

    pub fn reset_to_embedded(&self) {
        if let Ok(mut guard) = self.inner.lock() {
            guard.0.reset_to_embedded();
        }
    }

    pub fn reset_circuit_breaker(&self) {
        if let Ok(mut guard) = self.inner.lock() {
            guard.0.reset_circuit_breaker();
        }
    }

    pub fn report_render_failure(&self) -> bool {
        self.inner
            .lock()
            .map(|mut g| g.0.report_render_failure())
            .unwrap_or(false)
    }

    pub fn resolve_custom_icon(&self, key: String) -> Option<String> {
        self.inner
            .lock()
            .ok()
            .and_then(|g| g.0.resolve_custom_icon(&key))
    }

    pub fn resolve_icon(&self, key: String) -> Option<String> {
        self.inner.lock().ok().and_then(|g| g.0.resolve_icon(&key))
    }

    pub fn resolve_optics(&self, surface: FfiSurfaceKind) -> FfiGlassOptics {
        let s: SurfaceKind = surface.into();
        let base = s.optics();
        self.inner
            .lock()
            .map(|g| g.0.resolve_optics(base).into())
            .unwrap_or_else(|_| base.into())
    }

    pub fn resolve_tier(&self, surface: FfiSurfaceKind) -> FfiGlassTierSpec {
        let s: SurfaceKind = surface.into();
        self.inner
            .lock()
            .map(|g| g.0.resolve_tier(s).into())
            .unwrap_or_else(|_| s.tier().into())
    }

    pub fn to_css_override_stylesheet(&self) -> String {
        self.inner
            .lock()
            .map(|g| g.0.to_css_override_stylesheet())
            .unwrap_or_default()
    }

    pub fn export_state_json(&self) -> String {
        self.inner
            .lock()
            .map(|g| g.0.export_state_json())
            .unwrap_or_else(|_| "{}".to_string())
    }

    pub fn import_state_json(&self, raw_json: String) -> bool {
        self.inner
            .lock()
            .map(|mut g| g.0.import_state_json(&raw_json).is_ok())
            .unwrap_or(false)
    }

    pub fn import_state_json_verified(&self, raw_json: String, now_epoch_s: Option<u64>) -> bool {
        self.inner
            .lock()
            .map(|mut g| {
                let (mgr, keyring) = &mut *g;
                let verifier: Option<&dyn glass_core::runtime_resources::SignatureVerifier> =
                    if keyring.is_empty() {
                        None
                    } else {
                        Some(keyring)
                    };
                mgr.import_state_json_verified(&raw_json, verifier, now_epoch_s)
                    .is_ok()
            })
            .unwrap_or(false)
    }
}

#[uniffi::export]
pub fn is_sdk_version_compatible(
    sdk: String,
    min_sdk: String,
    max_sdk: Option<String>,
) -> bool {
    is_sdk_compatible(&sdk, &min_sdk, max_sdk.as_deref())
}

#[uniffi::export]
pub fn is_rollout_eligible(bundle_id: String, install_id: String, rollout_percent: u8) -> bool {
    is_eligible_for_rollout(&bundle_id, &install_id, rollout_percent)
}

#[uniffi::export]
pub fn compute_sha256_hex(input: String) -> String {
    sha256_hex(input.as_bytes())
}

#[uniffi::export]
pub fn verify_ed25519_raw(public_key_hex: String, message: String, signature_hex: String) -> bool {
    let Some(pk) = glass_core::ed25519::decode_hex_exact::<32>(&public_key_hex) else {
        return false;
    };
    let Some(sig) = glass_core::ed25519::decode_hex_exact::<64>(&signature_hex) else {
        return false;
    };
    glass_core::ed25519::ed25519_verify(&pk, message.as_bytes(), &sig)
}

/// Computes the exact 13-line canonical manifest payload for native CryptoKit/JCA verification.
#[uniffi::export]
pub fn runtime_manifest_canonical_payload(manifest_json: String) -> Option<String> {
    RuntimeResourceManifest::from_json(&manifest_json)
        .ok()
        .map(|m| m.canonical_payload())
}

/// Parses and Ed25519-verifies a runtime manifest JSON against a 64-char hex public key.
#[uniffi::export]
pub fn verify_runtime_manifest_ed25519(manifest_json: String, public_key_hex: String) -> bool {
    RuntimeResourceManifest::from_json(&manifest_json)
        .map(|m| m.verify_ed25519(&public_key_hex))
        .unwrap_or(false)
}

/// Verifies downloaded bundle file text against `manifest.bundle_file_sha256`.
#[uniffi::export]
pub fn verify_manifest_bundle_file_sha256(manifest_json: String, file_text: String) -> bool {
    RuntimeResourceManifest::from_json(&manifest_json)
        .map(|m| m.verify_bundle_file_bytes(file_text.as_bytes()))
        .unwrap_or(false)
}
