// 由 scripts/gen-icons.mjs 生成，请勿手改。
// 来源：Golden Gate HTML Design/scripts/core/icons.js（97 个图标）

use leptos::prelude::*;

#[derive(Clone, Copy, PartialEq, Eq, Debug)]
pub struct IconName(pub(crate) &'static str);

impl IconName {
    pub const HOUSE: Self = Self("house");
    pub const IMAGES: Self = Self("images");
    pub const ALBUM: Self = Self("album");
    pub const LAYOUT_GRID: Self = Self("layout-grid");
    pub const STAR: Self = Self("star");
    pub const COMPASS: Self = Self("compass");
    pub const SETTINGS: Self = Self("settings");
    pub const PERSON: Self = Self("person");
    pub const USERS: Self = Self("users");
    pub const CLOUD: Self = Self("cloud");
    pub const FOLDER_PLUS: Self = Self("folder-plus");
    pub const REFRESH_CW: Self = Self("refresh-cw");
    pub const TRASH: Self = Self("trash");
    pub const ARROW_LEFT: Self = Self("arrow-left");
    pub const SEARCH: Self = Self("search");
    pub const LIST_FILTER: Self = Self("list-filter");
    pub const GRID_2X2: Self = Self("grid-2x2");
    pub const LIST: Self = Self("list");
    pub const SQUARE_CHECK: Self = Self("square-check");
    pub const MINUS: Self = Self("minus");
    pub const MAXIMIZE: Self = Self("maximize");
    pub const X: Self = Self("x");
    pub const FOLDER_OPEN: Self = Self("folder-open");
    pub const COLUMNS_2: Self = Self("columns-2");
    pub const SHUFFLE: Self = Self("shuffle");
    pub const PLAY: Self = Self("play");
    pub const CHEVRON_LEFT: Self = Self("chevron-left");
    pub const CHEVRON_RIGHT: Self = Self("chevron-right");
    pub const ZOOM_OUT: Self = Self("zoom-out");
    pub const ZOOM_IN: Self = Self("zoom-in");
    pub const FULLSCREEN: Self = Self("fullscreen");
    pub const UNDO: Self = Self("undo");
    pub const EXTERNAL_LINK: Self = Self("external-link");
    pub const PAUSE: Self = Self("pause");
    pub const HARD_DRIVE: Self = Self("hard-drive");
    pub const IMAGE: Self = Self("image");
    pub const FILE_TEXT: Self = Self("file-text");
    pub const FOLDER: Self = Self("folder");
    pub const FOLDER_TREE: Self = Self("folder-tree");
    pub const PALETTE: Self = Self("palette");
    pub const CALENDAR_RANGE: Self = Self("calendar-range");
    pub const STAR_OFF: Self = Self("star-off");
    pub const PLUS: Self = Self("plus");
    pub const ARROW_UP: Self = Self("arrow-up");
    pub const SQUARE_PEN: Self = Self("square-pen");
    pub const ARROW_UP_FROM_LINE: Self = Self("arrow-up-from-line");
    pub const ROTATE_CW: Self = Self("rotate-cw");
    pub const ROTATE_CCW: Self = Self("rotate-ccw");
    pub const CHEVRON_DOWN: Self = Self("chevron-down");
    pub const CHEVRON_UP: Self = Self("chevron-up");
    pub const MORE: Self = Self("more");
    pub const MORE_VERTICAL: Self = Self("more-vertical");
    pub const INFO: Self = Self("info");
    pub const CHECK: Self = Self("check");
    pub const CIRCLE_CHECK: Self = Self("circle-check");
    pub const X_CIRCLE: Self = Self("x-circle");
    pub const SORT: Self = Self("sort");
    pub const HEART: Self = Self("heart");
    pub const SPARKLES: Self = Self("sparkles");
    pub const PANEL_LEFT: Self = Self("panel-left");
    pub const PANEL_RIGHT: Self = Self("panel-right");
    pub const MONITOR: Self = Self("monitor");
    pub const MOON: Self = Self("moon");
    pub const SUN: Self = Self("sun");
    pub const DOWNLOAD: Self = Self("download");
    pub const UPLOAD: Self = Self("upload");
    pub const CLOCK: Self = Self("clock");
    pub const LAYERS: Self = Self("layers");
    pub const ARROW_RIGHT: Self = Self("arrow-right");
    pub const ARROW_UP_RIGHT: Self = Self("arrow-up-right");
    pub const EYE: Self = Self("eye");
    pub const MOVE: Self = Self("move");
    pub const SLIDERS: Self = Self("sliders");
    pub const LOADER: Self = Self("loader");
    pub const SQUARE_DASHED: Self = Self("square-dashed");
    pub const GRIP: Self = Self("grip");
    pub const KEYBOARD: Self = Self("keyboard");
    pub const FOLDER_SEARCH: Self = Self("folder-search");
    pub const IMAGE_OFF: Self = Self("image-off");
    pub const PLUS_CIRCLE: Self = Self("plus-circle");
    pub const MINUS_CIRCLE: Self = Self("minus-circle");
    pub const ROTATE: Self = Self("rotate");
    pub const CORNER_DOWN_RIGHT: Self = Self("corner-down-right");
    pub const LOCK: Self = Self("lock");
    pub const SHIELD: Self = Self("shield");
    pub const VOLUME_2: Self = Self("volume-2");
    pub const VOLUME_X: Self = Self("volume-x");
    pub const PIN: Self = Self("pin");
    pub const PUZZLE: Self = Self("puzzle");
    pub const GLOBE: Self = Self("globe");
    pub const BOOKMARK: Self = Self("bookmark");
    pub const TRIANGLE_ALERT: Self = Self("triangle-alert");
    pub const COPY: Self = Self("copy");
    pub const MOUSE_POINTER: Self = Self("mouse-pointer");
    pub const PRINTER: Self = Self("printer");
    pub const APP_WINDOW: Self = Self("app-window");
    pub const BAN: Self = Self("ban");
}

impl IconName {
    /// 业务图标：直接给 24 视框的 path/circle/rect 片段（不含 <svg> 外壳）。
    pub const fn custom(markup: &'static str) -> Self {
        Self(markup)
    }

    /// Looks up a built-in icon by its kebab-case key; never accepts custom SVG markup.
    pub fn lookup(key: &str) -> Option<Self> {
        Some(match key {
            "house" => Self::HOUSE,
            "images" => Self::IMAGES,
            "album" => Self::ALBUM,
            "layout-grid" => Self::LAYOUT_GRID,
            "star" => Self::STAR,
            "compass" => Self::COMPASS,
            "settings" => Self::SETTINGS,
            "person" => Self::PERSON,
            "users" => Self::USERS,
            "cloud" => Self::CLOUD,
            "folder-plus" => Self::FOLDER_PLUS,
            "refresh-cw" => Self::REFRESH_CW,
            "trash" => Self::TRASH,
            "arrow-left" => Self::ARROW_LEFT,
            "search" => Self::SEARCH,
            "list-filter" => Self::LIST_FILTER,
            "grid-2x2" => Self::GRID_2X2,
            "list" => Self::LIST,
            "square-check" => Self::SQUARE_CHECK,
            "minus" => Self::MINUS,
            "maximize" => Self::MAXIMIZE,
            "x" => Self::X,
            "folder-open" => Self::FOLDER_OPEN,
            "columns-2" => Self::COLUMNS_2,
            "shuffle" => Self::SHUFFLE,
            "play" => Self::PLAY,
            "chevron-left" => Self::CHEVRON_LEFT,
            "chevron-right" => Self::CHEVRON_RIGHT,
            "zoom-out" => Self::ZOOM_OUT,
            "zoom-in" => Self::ZOOM_IN,
            "fullscreen" => Self::FULLSCREEN,
            "undo" => Self::UNDO,
            "external-link" => Self::EXTERNAL_LINK,
            "pause" => Self::PAUSE,
            "hard-drive" => Self::HARD_DRIVE,
            "image" => Self::IMAGE,
            "file-text" => Self::FILE_TEXT,
            "folder" => Self::FOLDER,
            "folder-tree" => Self::FOLDER_TREE,
            "palette" => Self::PALETTE,
            "calendar-range" => Self::CALENDAR_RANGE,
            "star-off" => Self::STAR_OFF,
            "plus" => Self::PLUS,
            "arrow-up" => Self::ARROW_UP,
            "square-pen" => Self::SQUARE_PEN,
            "arrow-up-from-line" => Self::ARROW_UP_FROM_LINE,
            "rotate-cw" => Self::ROTATE_CW,
            "rotate-ccw" => Self::ROTATE_CCW,
            "chevron-down" => Self::CHEVRON_DOWN,
            "chevron-up" => Self::CHEVRON_UP,
            "more" => Self::MORE,
            "more-vertical" => Self::MORE_VERTICAL,
            "info" => Self::INFO,
            "check" => Self::CHECK,
            "circle-check" => Self::CIRCLE_CHECK,
            "x-circle" => Self::X_CIRCLE,
            "sort" => Self::SORT,
            "heart" => Self::HEART,
            "sparkles" => Self::SPARKLES,
            "panel-left" => Self::PANEL_LEFT,
            "panel-right" => Self::PANEL_RIGHT,
            "monitor" => Self::MONITOR,
            "moon" => Self::MOON,
            "sun" => Self::SUN,
            "download" => Self::DOWNLOAD,
            "upload" => Self::UPLOAD,
            "clock" => Self::CLOCK,
            "layers" => Self::LAYERS,
            "arrow-right" => Self::ARROW_RIGHT,
            "arrow-up-right" => Self::ARROW_UP_RIGHT,
            "eye" => Self::EYE,
            "move" => Self::MOVE,
            "sliders" => Self::SLIDERS,
            "loader" => Self::LOADER,
            "square-dashed" => Self::SQUARE_DASHED,
            "grip" => Self::GRIP,
            "keyboard" => Self::KEYBOARD,
            "folder-search" => Self::FOLDER_SEARCH,
            "image-off" => Self::IMAGE_OFF,
            "plus-circle" => Self::PLUS_CIRCLE,
            "minus-circle" => Self::MINUS_CIRCLE,
            "rotate" => Self::ROTATE,
            "corner-down-right" => Self::CORNER_DOWN_RIGHT,
            "lock" => Self::LOCK,
            "shield" => Self::SHIELD,
            "volume-2" => Self::VOLUME_2,
            "volume-x" => Self::VOLUME_X,
            "pin" => Self::PIN,
            "puzzle" => Self::PUZZLE,
            "globe" => Self::GLOBE,
            "bookmark" => Self::BOOKMARK,
            "triangle-alert" => Self::TRIANGLE_ALERT,
            "copy" => Self::COPY,
            "mouse-pointer" => Self::MOUSE_POINTER,
            "printer" => Self::PRINTER,
            "app-window" => Self::APP_WINDOW,
            "ban" => Self::BAN,
            _ => return None,
        })
    }

    pub fn path(self) -> &'static str {
        // 自定义图标就是标记本身；内置图标是 key，走下面那张表。
        if self.0.starts_with('<') {
            return self.0;
        }
        match self.0 {
            "house" => {
                r#"<path d="M4 10.6a2.2 2.2 0 0 1 .76-1.66l6-5.15a1.9 1.9 0 0 1 2.48 0l6 5.15A2.2 2.2 0 0 1 20 10.6v7.9A2.5 2.5 0 0 1 17.5 21h-11A2.5 2.5 0 0 1 4 18.5Z"/><path d="M9.5 21v-6a2.5 2.5 0 0 1 5 0v6"/>"#
            }
            "images" => {
                r#"<rect width="14.5" height="14.5" x="6.5" y="3.5" rx="3.2"/><path d="M17.5 20.5H6a2.5 2.5 0 0 1-2.5-2.5V7"/><circle cx="11.6" cy="8.6" r="1.3" fill="currentColor" stroke="none"/><path d="m21 14-3.2-3.2a2 2 0 0 0-2.82 0L9.5 16.3"/>"#
            }
            "album" => {
                r#"<rect width="17" height="17" x="3.5" y="3.5" rx="3.5"/><circle cx="12" cy="12" r="4.2"/><circle cx="12" cy="12" r="1.3" fill="currentColor" stroke="none"/>"#
            }
            "layout-grid" => {
                r#"<rect x="3.5" y="3.5" width="7.2" height="7.2" rx="2.2"/><rect x="13.3" y="3.5" width="7.2" height="7.2" rx="2.2"/><rect x="3.5" y="13.3" width="7.2" height="7.2" rx="2.2"/><rect x="13.3" y="13.3" width="7.2" height="7.2" rx="2.2"/>"#
            }
            "star" => {
                r#"<path d="M11.35 3.25a.72.72 0 0 1 1.3 0l2.18 4.42a1.8 1.8 0 0 0 1.36.99l4.88.71a.72.72 0 0 1 .4 1.23l-3.53 3.44a1.8 1.8 0 0 0-.52 1.6l.83 4.86a.72.72 0 0 1-1.05.76l-4.36-2.3a1.8 1.8 0 0 0-1.68 0l-4.36 2.3a.72.72 0 0 1-1.05-.76l.83-4.86a1.8 1.8 0 0 0-.52-1.6L2.53 10.6a.72.72 0 0 1 .4-1.23l4.88-.71a1.8 1.8 0 0 0 1.36-.99Z"/>"#
            }
            "compass" => {
                r#"<circle cx="12" cy="12" r="9.2"/><path d="m15.9 8.1-1.65 4.95a1.8 1.8 0 0 1-1.2 1.2L8.1 15.9l1.65-4.95a1.8 1.8 0 0 1 1.2-1.2Z"/>"#
            }
            "settings" => {
                r#"<path d="M9.8 4.4a2.25 2.25 0 0 1 4.4 0 2.25 2.25 0 0 0 3.18 1.84 2.25 2.25 0 0 1 2.22 3.86 2.25 2.25 0 0 0 0 3.8 2.25 2.25 0 0 1-2.22 3.86 2.25 2.25 0 0 0-3.18 1.84 2.25 2.25 0 0 1-4.4 0 2.25 2.25 0 0 0-3.18-1.84 2.25 2.25 0 0 1-2.22-3.86 2.25 2.25 0 0 0 0-3.8A2.25 2.25 0 0 1 6.62 6.24 2.25 2.25 0 0 0 9.8 4.4"/><circle cx="12" cy="12" r="3.1"/>"#
            }
            "person" => {
                r#"<circle cx="12" cy="7.5" r="3.7"/><path d="M4.8 20.2c.6-3.2 3.4-5.2 7.2-5.2s6.6 2 7.2 5.2"/>"#
            }
            "users" => {
                r#"<circle cx="9.2" cy="7.8" r="3.4"/><path d="M3 20c.5-2.9 2.9-4.7 6.2-4.7s5.7 1.8 6.2 4.7"/><circle cx="16.5" cy="8.5" r="2.6"/><path d="M17.2 14.8c2 .4 3.4 1.8 3.8 4.2"/>"#
            }
            "cloud" => {
                r#"<path d="M17.2 18.8H8.6a5.8 5.8 0 1 1 5.65-7.45h2.95a3.7 3.7 0 1 1 0 7.45Z"/>"#
            }
            "folder-plus" => {
                r#"<path d="M12 10.5v5.5"/><path d="M9.25 13.25h5.5"/><path d="M18.8 19.8H5.2A2.7 2.7 0 0 1 2.5 17.1V6.8a2.5 2.5 0 0 1 2.5-2.5h3.6a2.2 2.2 0 0 1 1.72.83l.88 1.1a2.2 2.2 0 0 0 1.72.82H19a2.5 2.5 0 0 1 2.5 2.5v7.55a2.7 2.7 0 0 1-2.7 2.7Z"/>"#
            }
            "refresh-cw" => {
                r#"<path d="M3.6 12a8.4 8.4 0 0 1 8.4-8.4 8.6 8.6 0 0 1 6.1 2.55L20.4 8.4"/><path d="M20.4 4.2v4.2h-4.2"/><path d="M20.4 12a8.4 8.4 0 0 1-8.4 8.4 8.6 8.6 0 0 1-6.1-2.55L3.6 15.6"/><path d="M7.8 15.6H3.6v4.2"/>"#
            }
            "trash" => {
                r#"<path d="M4.2 6.5h15.6"/><path d="M9 6.5V4.8A1.8 1.8 0 0 1 10.8 3h2.4A1.8 1.8 0 0 1 15 4.8v1.7"/><path d="M6.2 6.5 7 18.5A2.4 2.4 0 0 0 9.4 20.8h5.2a2.4 2.4 0 0 0 2.4-2.3l.8-12"/><path d="M10.2 10.8v5.8"/><path d="M13.8 10.8v5.8"/>"#
            }
            "arrow-left" => r#"<path d="m11.5 18-6-6 6-6"/><path d="M18.5 12h-13"/>"#,
            "search" => r#"<circle cx="10.8" cy="10.8" r="7.2"/><path d="m20.4 20.4-4.3-4.3"/>"#,
            "list-filter" => {
                r#"<path d="M3.5 6.5h17"/><path d="M6.8 12h10.4"/><path d="M10 17.5h4"/>"#
            }
            "grid-2x2" => {
                r#"<rect x="3.5" y="3.5" width="17" height="17" rx="3.5"/><path d="M12 3.5v17"/><path d="M3.5 12h17"/>"#
            }
            "list" => {
                r#"<circle cx="4.8" cy="6.5" r="1.25" fill="currentColor" stroke="none"/><circle cx="4.8" cy="12" r="1.25" fill="currentColor" stroke="none"/><circle cx="4.8" cy="17.5" r="1.25" fill="currentColor" stroke="none"/><path d="M9 6.5h10.8"/><path d="M9 12h10.8"/><path d="M9 17.5h10.8"/>"#
            }
            "square-check" => {
                r#"<rect width="17" height="17" x="3.5" y="3.5" rx="4"/><path d="m8.8 12.2 2.2 2.2 4.4-4.6"/>"#
            }
            "minus" => r#"<path d="M6 12h12"/>"#,
            "maximize" => {
                r#"<path d="M8.5 4H6a2 2 0 0 0-2 2v2.5"/><path d="M20 8.5V6a2 2 0 0 0-2-2h-2.5"/><path d="M4 15.5V18a2 2 0 0 0 2 2h2.5"/><path d="M15.5 20H18a2 2 0 0 0 2-2v-2.5"/>"#
            }
            "x" => r#"<path d="M17.5 6.5 6.5 17.5"/><path d="m6.5 6.5 11 11"/>"#,
            "folder-open" => {
                r#"<path d="M4.8 19.5a2.3 2.3 0 0 1-2.3-2.3V6.8a2.3 2.3 0 0 1 2.3-2.3h3.7a2 2 0 0 1 1.6.8l.8 1.05a2 2 0 0 0 1.6.8h5.7a2.2 2.2 0 0 1 2.2 2.2v1.15"/><path d="m4.5 19.2 1.65-6.6a2.1 2.1 0 0 1 2.04-1.6h11.3a1.8 1.8 0 0 1 1.74 2.25l-1.35 4.7a2.3 2.3 0 0 1-2.2 1.65H4.8"/>"#
            }
            "columns-2" => {
                r#"<rect width="19" height="16" x="2.5" y="4" rx="3.5"/><path d="M12 4v16"/>"#
            }
            "shuffle" => {
                r#"<path d="m17.5 14.5 3.5 3.5-3.5 3.5"/><path d="m17.5 2.5 3.5 3.5-3.5 3.5"/><path d="M3 18h2.2a3.8 3.8 0 0 0 3.1-1.6l5.4-8.8A3.8 3.8 0 0 1 16.8 6H21"/><path d="M3 6h2.2a3.8 3.8 0 0 1 3.3 1.9"/><path d="M21 18h-4.2a3.8 3.8 0 0 1-3.1-1.6l-.5-.8"/>"#
            }
            "play" => {
                r#"<path fill="currentColor" stroke="none" d="M6.8 5.1a1.7 1.7 0 0 1 2.55-1.46l10.2 5.9a1.7 1.7 0 0 1 0 2.92l-10.2 5.9A1.7 1.7 0 0 1 6.8 16.9Z"/>"#
            }
            "chevron-left" => r#"<path d="M14.5 6.5 9 12l5.5 5.5"/>"#,
            "chevron-right" => r#"<path d="M9.5 6.5 15 12l-5.5 5.5"/>"#,
            "zoom-out" => {
                r#"<circle cx="10.8" cy="10.8" r="7.2"/><path d="m20.4 20.4-4.3-4.3"/><path d="M8 10.8h5.6"/>"#
            }
            "zoom-in" => {
                r#"<circle cx="10.8" cy="10.8" r="7.2"/><path d="m20.4 20.4-4.3-4.3"/><path d="M10.8 8v5.6"/><path d="M8 10.8h5.6"/>"#
            }
            "fullscreen" => {
                r#"<path d="M3.5 7.5V6a2.5 2.5 0 0 1 2.5-2.5h1.5"/><path d="M16.5 3.5H18A2.5 2.5 0 0 1 20.5 6v1.5"/><path d="M20.5 16.5V18a2.5 2.5 0 0 1-2.5 2.5h-1.5"/><path d="M7.5 20.5H6A2.5 2.5 0 0 1 3.5 18v-1.5"/><rect width="9" height="7" x="7.5" y="8.5" rx="2"/>"#
            }
            "undo" => {
                r#"<path d="M4.2 8.2v5h5"/><path d="M19.8 17.2a7.8 7.8 0 0 0-7.8-7.8 7.8 7.8 0 0 0-5.4 2.15L4.2 13.2"/>"#
            }
            "external-link" => {
                r#"<path d="M14.5 4h5.5v5.5"/><path d="M10.5 13.5 20 4"/><path d="M18.5 13v4.5a2.5 2.5 0 0 1-2.5 2.5H6.5A2.5 2.5 0 0 1 4 17.5V8a2.5 2.5 0 0 1 2.5-2.5H11"/>"#
            }
            "pause" => {
                r#"<rect x="6.2" y="4.5" width="4.2" height="15" rx="1.8" fill="currentColor" stroke="none"/><rect x="13.6" y="4.5" width="4.2" height="15" rx="1.8" fill="currentColor" stroke="none"/>"#
            }
            "hard-drive" => {
                r#"<rect x="2.8" y="12" width="18.4" height="7.5" rx="3"/><path d="M3.4 13.2 5.9 6.5A2.5 2.5 0 0 1 8.25 4.8h7.5a2.5 2.5 0 0 1 2.35 1.7l2.5 6.7"/><circle cx="7" cy="15.75" r="1.15" fill="currentColor" stroke="none"/><circle cx="10.8" cy="15.75" r="1.15" fill="currentColor" stroke="none"/>"#
            }
            "image" => {
                r#"<rect width="17" height="17" x="3.5" y="3.5" rx="3.5"/><circle cx="9.2" cy="9.2" r="1.5" fill="currentColor" stroke="none"/><path d="m20.5 15.2-3.4-3.4a2.2 2.2 0 0 0-3.1 0L6.8 19"/>"#
            }
            "file-text" => {
                r#"<path d="M14.2 3H7.5A2.5 2.5 0 0 0 5 5.5v13A2.5 2.5 0 0 0 7.5 21h9a2.5 2.5 0 0 0 2.5-2.5V8.2Z"/><path d="M14 3v3.8a1.7 1.7 0 0 0 1.7 1.7H19"/><path d="M9 12.5h6"/><path d="M9 16h4.5"/>"#
            }
            "folder" => {
                r#"<path d="M18.8 19.8H5.2A2.7 2.7 0 0 1 2.5 17.1V6.8a2.5 2.5 0 0 1 2.5-2.5h3.6a2.2 2.2 0 0 1 1.72.83l.88 1.1a2.2 2.2 0 0 0 1.72.82H19a2.5 2.5 0 0 1 2.5 2.5v7.55a2.7 2.7 0 0 1-2.7 2.7Z"/>"#
            }
            "folder-tree" => {
                r#"<path d="M5 4.5v10a2.5 2.5 0 0 0 2.5 2.5H10"/><path d="M5 9.2h5"/><rect x="10" y="6.2" width="10" height="5.2" rx="2.1"/><rect x="10" y="14.2" width="10" height="5.2" rx="2.1"/>"#
            }
            "palette" => {
                r#"<path d="M12 21.2a9.2 9.2 0 1 1 9.2-9.2c0 2.5-1.7 3.8-3.8 3.8h-1.6a1.8 1.8 0 0 0-1.6 2.6c.45.95.15 2.8-2.2 2.8Z"/><circle cx="8" cy="11.8" r="1.2" fill="currentColor" stroke="none"/><circle cx="10.5" cy="7.8" r="1.2" fill="currentColor" stroke="none"/><circle cx="15" cy="8.2" r="1.2" fill="currentColor" stroke="none"/><circle cx="17" cy="12" r="1.2" fill="currentColor" stroke="none"/>"#
            }
            "calendar-range" => {
                r#"<rect x="3.5" y="4.5" width="17" height="16" rx="3.5"/><path d="M8.5 2.8v3.2"/><path d="M15.5 2.8v3.2"/><path d="M3.5 9.8h17"/><path d="M8 14h8"/><path d="M8 17.2h4.8"/>"#
            }
            "star-off" => {
                r#"<path d="m10.5 5 1-2.1a.6.6 0 0 1 1 0l2.1 4.2a1.9 1.9 0 0 0 1.4 1l4.7.7a.6.6 0 0 1 .3 1l-3 2.9"/><path d="m17.8 17.8.4 2.4a.6.6 0 0 1-.8.6l-4.2-2.2a1.9 1.9 0 0 0-1.8 0l-4.2 2.2a.6.6 0 0 1-.8-.6l.8-4.7a1.9 1.9 0 0 0-.5-1.7L3.3 10.5a.6.6 0 0 1 .3-1l4.2-.6"/><path d="m3 3 18 18"/>"#
            }
            "plus" => r#"<path d="M6 12h12"/><path d="M12 6v12"/>"#,
            "arrow-up" => r#"<path d="m6 11.5 6-6 6 6"/><path d="M12 18.5v-13"/>"#,
            "square-pen" => {
                r#"<path d="M12.5 4H6.8A2.8 2.8 0 0 0 4 6.8v10.4A2.8 2.8 0 0 0 6.8 20h10.4a2.8 2.8 0 0 0 2.8-2.8v-5.7"/><path d="M17.8 3.6a1.85 1.85 0 0 1 2.6 2.6l-8.4 8.4-3.4.9.9-3.4Z"/>"#
            }
            "arrow-up-from-line" => {
                r#"<path d="m17 9.5-5-5-5 5"/><path d="M12 4.5v11.5"/><path d="M5.5 20h13"/>"#
            }
            "rotate-cw" => {
                r#"<path d="M20.2 12a8.2 8.2 0 1 1-8.2-8.2c2.3 0 4.5.9 6.1 2.5l2.1 2.1"/><path d="M20.2 4.2v4.2H16"/>"#
            }
            "rotate-ccw" => {
                r#"<path d="M3.8 12a8.2 8.2 0 1 0 8.2-8.2c-2.3 0-4.5.9-6.1 2.5L3.8 8.4"/><path d="M3.8 4.2v4.2H8"/>"#
            }
            "chevron-down" => r#"<path d="M6.5 9.5 12 15l5.5-5.5"/>"#,
            "chevron-up" => r#"<path d="M6.5 14.5 12 9l5.5 5.5"/>"#,
            "more" => {
                r#"<circle cx="5.5" cy="12" r="1.65" fill="currentColor" stroke="none"/><circle cx="12" cy="12" r="1.65" fill="currentColor" stroke="none"/><circle cx="18.5" cy="12" r="1.65" fill="currentColor" stroke="none"/>"#
            }
            "more-vertical" => {
                r#"<circle cx="12" cy="5.5" r="1.65" fill="currentColor" stroke="none"/><circle cx="12" cy="12" r="1.65" fill="currentColor" stroke="none"/><circle cx="12" cy="18.5" r="1.65" fill="currentColor" stroke="none"/>"#
            }
            "info" => {
                r#"<circle cx="12" cy="12" r="9.2"/><path d="M12 16v-4.2"/><circle cx="12" cy="8.2" r="1.1" fill="currentColor" stroke="none"/>"#
            }
            "check" => r#"<path d="m5.5 12.5 4.2 4.2 8.8-9"/>"#,
            "circle-check" => {
                r#"<circle cx="12" cy="12" r="9.2"/><path d="m8.8 12.2 2.2 2.2 4.4-4.6"/>"#
            }
            "x-circle" => {
                r#"<circle cx="12" cy="12" r="9.2"/><path d="m14.8 9.2-5.6 5.6"/><path d="m9.2 9.2 5.6 5.6"/>"#
            }
            "sort" => r#"<path d="m7.5 15 4.5 4.5 4.5-4.5"/><path d="m7.5 9 4.5-4.5L16.5 9"/>"#,
            "heart" => {
                r#"<path d="M12 20.2c-.35 0-.7-.13-.98-.38C6.6 15.9 3.5 13.1 3.5 9.2A5.1 5.1 0 0 1 8.6 4.1c1.58 0 2.74.74 3.4 1.82.66-1.08 1.82-1.82 3.4-1.82a5.1 5.1 0 0 1 5.1 5.1c0 3.9-3.1 6.7-7.52 10.62-.28.25-.63.38-.98.38Z"/>"#
            }
            "sparkles" => {
                r#"<path d="M10.2 3.5c.35 3.6 1.85 5.1 5.45 5.45-3.6.35-5.1 1.85-5.45 5.45-.35-3.6-1.85-5.1-5.45-5.45 3.6-.35 5.1-1.85 5.45-5.45Z"/><path d="M17.8 14.2c.2 1.8.95 2.55 2.75 2.75-1.8.2-2.55.95-2.75 2.75-.2-1.8-.95-2.55-2.75-2.75 1.8-.2 2.55-.95 2.75-2.75Z"/>"#
            }
            "panel-left" => {
                r#"<rect width="19" height="16" x="2.5" y="4" rx="3.5"/><path d="M9.2 4v16"/><path d="M5.4 8h1.5"/><path d="M5.4 11.2h1.5"/><path d="M5.4 14.4h1.5"/>"#
            }
            "panel-right" => {
                r#"<rect width="19" height="16" x="2.5" y="4" rx="3.5"/><path d="M14.8 4v16"/><path d="M17.1 8h1.5"/><path d="M17.1 11.2h1.5"/><path d="M17.1 14.4h1.5"/>"#
            }
            "monitor" => {
                r#"<rect width="19" height="13.5" x="2.5" y="3.5" rx="3"/><path d="M8.5 20.5h7"/><path d="M12 17v3.5"/>"#
            }
            "moon" => r#"<path d="M19.8 14.4A7.8 7.8 0 0 1 9.6 4.2a8.2 8.2 0 1 0 10.2 10.2Z"/>"#,
            "sun" => {
                r#"<circle cx="12" cy="12" r="4.2"/><path d="M12 2.8v2"/><path d="M12 19.2v2"/><path d="m5.5 5.5 1.4 1.4"/><path d="m17.1 17.1 1.4 1.4"/><path d="M2.8 12h2"/><path d="M19.2 12h2"/><path d="m6.9 17.1-1.4 1.4"/><path d="m18.5 5.5-1.4 1.4"/>"#
            }
            "download" => {
                r#"<path d="M20 15.2v2.3a2.5 2.5 0 0 1-2.5 2.5h-11A2.5 2.5 0 0 1 4 17.5v-2.3"/><path d="m7.5 10.8 4.5 4.5 4.5-4.5"/><path d="M12 15.3V4"/>"#
            }
            "upload" => {
                r#"<path d="M20 15.2v2.3a2.5 2.5 0 0 1-2.5 2.5h-11A2.5 2.5 0 0 1 4 17.5v-2.3"/><path d="m7.5 8.5 4.5-4.5 4.5 4.5"/><path d="M12 4v11.3"/>"#
            }
            "clock" => r#"<circle cx="12" cy="12" r="9.2"/><path d="M12 7.2V12l3.4 2"/>"#,
            "layers" => {
                r#"<path d="M11.2 3.1a1.9 1.9 0 0 1 1.6 0l7.6 3.5a.9.9 0 0 1 0 1.64l-7.6 3.5a1.9 1.9 0 0 1-1.6 0L3.6 8.24a.9.9 0 0 1 0-1.64Z"/><path d="m20.5 12.2-7.7 3.5a1.9 1.9 0 0 1-1.6 0l-7.7-3.5"/><path d="m20.5 16.7-7.7 3.5a1.9 1.9 0 0 1-1.6 0l-7.7-3.5"/>"#
            }
            "arrow-right" => r#"<path d="M5.5 12h13"/><path d="m12.5 6 6 6-6 6"/>"#,
            "arrow-up-right" => r#"<path d="M7.5 16.5 16.5 7.5"/><path d="M9 7.5h7.5V15"/>"#,
            "eye" => {
                r#"<path d="M2.8 12.4a1.2 1.2 0 0 1 0-.8C4.8 7.9 8.1 5.8 12 5.8s7.2 2.1 9.2 5.8a1.2 1.2 0 0 1 0 .8c-2 3.7-5.3 5.8-9.2 5.8s-7.2-2.1-9.2-5.8Z"/><circle cx="12" cy="12" r="2.9"/>"#
            }
            "move" => {
                r#"<path d="M12 3v18"/><path d="m14.8 18.2-2.8 2.8-2.8-2.8"/><path d="M3 12h18"/><path d="m18.2 9.2 2.8 2.8-2.8 2.8"/><path d="m9.2 5.8 2.8-2.8 2.8 2.8"/><path d="m5.8 9.2-2.8 2.8 2.8 2.8"/>"#
            }
            "sliders" => {
                r#"<path d="M3.5 6.2h8.2"/><path d="M16.3 6.2h4.2"/><circle cx="14" cy="6.2" r="2.2"/><path d="M3.5 12h3.7"/><path d="M11.8 12h8.7"/><circle cx="9.5" cy="12" r="2.2"/><path d="M3.5 17.8h9.7"/><path d="M17.8 17.8h2.7"/><circle cx="15.5" cy="17.8" r="2.2"/>"#
            }
            "loader" => r#"<path d="M20.5 12a8.5 8.5 0 1 1-5.8-8.05"/>"#,
            "square-dashed" => {
                r#"<path d="M6.5 3.5A3 3 0 0 0 3.5 6.5"/><path d="M17.5 3.5a3 3 0 0 1 3 3"/><path d="M20.5 17.5a3 3 0 0 1-3 3"/><path d="M6.5 20.5a3 3 0 0 1-3-3"/><path d="M10.2 3.5h3.6"/><path d="M10.2 20.5h3.6"/><path d="M3.5 10.2v3.6"/><path d="M20.5 10.2v3.6"/>"#
            }
            "grip" => {
                r#"<circle cx="9" cy="6.5" r="1.4" fill="currentColor" stroke="none"/><circle cx="15" cy="6.5" r="1.4" fill="currentColor" stroke="none"/><circle cx="9" cy="12" r="1.4" fill="currentColor" stroke="none"/><circle cx="15" cy="12" r="1.4" fill="currentColor" stroke="none"/><circle cx="9" cy="17.5" r="1.4" fill="currentColor" stroke="none"/><circle cx="15" cy="17.5" r="1.4" fill="currentColor" stroke="none"/>"#
            }
            "keyboard" => {
                r#"<rect width="19" height="13.5" x="2.5" y="5.25" rx="3.2"/><path d="M6.5 9.5h1.5"/><path d="M11.25 9.5h1.5"/><path d="M16 9.5h1.5"/><path d="M7.5 14.5h9"/>"#
            }
            "folder-search" => {
                r#"<path d="M18.8 19.8H5.2A2.7 2.7 0 0 1 2.5 17.1V6.8a2.5 2.5 0 0 1 2.5-2.5h3.6a2.2 2.2 0 0 1 1.72.83l.88 1.1a2.2 2.2 0 0 0 1.72.82H19a2.5 2.5 0 0 1 2.5 2.5v7.55a2.7 2.7 0 0 1-2.7 2.7Z"/><circle cx="11.2" cy="12.6" r="2.7"/><path d="m13.3 14.7 1.9 1.9"/>"#
            }
            "image-off" => {
                r#"<rect width="17" height="17" x="3.5" y="3.5" rx="3.5"/><path d="m4.2 4.2 15.6 15.6"/><circle cx="9.2" cy="9.2" r="1.3" fill="currentColor" stroke="none"/>"#
            }
            "plus-circle" => {
                r#"<circle cx="12" cy="12" r="9.2"/><path d="M12 8.2v7.6"/><path d="M8.2 12h7.6"/>"#
            }
            "minus-circle" => r#"<circle cx="12" cy="12" r="9.2"/><path d="M8.2 12h7.6"/>"#,
            "rotate" => {
                r#"<path d="M20.2 12a8.2 8.2 0 1 1-2.4-5.8"/><path d="M20.2 4.2v4.8h-4.8"/>"#
            }
            "corner-down-right" => {
                r#"<path d="m15 10.5 4.5 4.5-4.5 4.5"/><path d="M4.5 5v6.2A3.8 3.8 0 0 0 8.3 15h11.2"/>"#
            }
            "lock" => {
                r#"<rect width="15.6" height="10.4" x="4.2" y="10.6" rx="3.2"/><path d="M7.6 10.6V7.5a4.4 4.4 0 0 1 8.8 0v3.1"/>"#
            }
            "shield" => {
                r#"<path d="M19.5 12.6c0 4.6-3.2 7-7 8.4a1.4 1.4 0 0 1-1 0c-3.8-1.4-7-3.8-7-8.4V6.8a1.5 1.5 0 0 1 1.1-1.45c2.1-.55 4.4-1.35 5.9-2.45a.9.9 0 0 1 1 0c1.5 1.1 3.8 1.9 5.9 2.45a1.5 1.5 0 0 1 1.1 1.45Z"/>"#
            }
            "volume-2" => {
                r#"<path d="M11 5.4a.9.9 0 0 0-1.52-.65L6.5 7.8a1.8 1.8 0 0 1-1.26.5H3.8A1.3 1.3 0 0 0 2.5 9.6v4.8a1.3 1.3 0 0 0 1.3 1.3h1.44c.47 0 .92.18 1.26.5l2.98 3.05A.9.9 0 0 0 11 18.6Z"/><path d="M15.4 9.2a4.5 4.5 0 0 1 0 5.6"/><path d="M18.6 6.4a8.2 8.2 0 0 1 0 11.2"/>"#
            }
            "volume-x" => {
                r#"<path d="M11 5.4a.9.9 0 0 0-1.52-.65L6.5 7.8a1.8 1.8 0 0 1-1.26.5H3.8A1.3 1.3 0 0 0 2.5 9.6v4.8a1.3 1.3 0 0 0 1.3 1.3h1.44c.47 0 .92.18 1.26.5l2.98 3.05A.9.9 0 0 0 11 18.6Z"/><path d="m20.8 9.2-5.6 5.6"/><path d="m15.2 9.2 5.6 5.6"/>"#
            }
            "pin" => {
                r#"<path d="m14.2 4.8-3.6 3.6-4.2 1.4 6.8 6.8 1.4-4.2 3.6-3.6"/><path d="m9.8 14.2-4.8 4.8"/><path d="m13.8 4.2 6 6"/>"#
            }
            "puzzle" => {
                r#"<rect width="6.8" height="6.8" x="13.7" y="3.5" rx="2"/><path d="M10.2 20.5V8.6a1.4 1.4 0 0 0-1.4-1.4H4.9a1.4 1.4 0 0 0-1.4 1.4v10.5a1.4 1.4 0 0 0 1.4 1.4h10.5a1.4 1.4 0 0 0 1.4-1.4v-3.9a1.4 1.4 0 0 0-1.4-1.4H3.5"/>"#
            }
            "globe" => {
                r#"<circle cx="12" cy="12" r="9.2"/><path d="M12 2.8a13.2 13.2 0 0 0 0 18.4 13.2 13.2 0 0 0 0-18.4"/><path d="M2.8 12h18.4"/>"#
            }
            "bookmark" => {
                r#"<path d="M18.2 20.4 12 16.6l-6.2 3.8V6.2A2.7 2.7 0 0 1 8.5 3.5h7a2.7 2.7 0 0 1 2.7 2.7Z"/>"#
            }
            "triangle-alert" => {
                r#"<path d="M10.35 4.6a1.9 1.9 0 0 1 3.3 0l6.85 12.1a1.9 1.9 0 0 1-1.65 2.85H5.15a1.9 1.9 0 0 1-1.65-2.85Z"/><path d="M12 9.4v3.8"/><circle cx="12" cy="16.4" r="1.1" fill="currentColor" stroke="none"/>"#
            }
            "copy" => {
                r#"<rect width="12.5" height="12.5" x="8.2" y="8.2" rx="3"/><path d="M5.5 15.8A2.5 2.5 0 0 1 3.3 13.3V5.8a2.5 2.5 0 0 1 2.5-2.5h7.5a2.5 2.5 0 0 1 2.5 2.2"/>"#
            }
            "mouse-pointer" => {
                r#"<path d="M13 13 18.8 18.8"/><path d="M4.6 3.8a.65.65 0 0 0-.82.82l5.8 14.3a.65.65 0 0 0 1.22-.08l1.45-5.2a2.2 2.2 0 0 1 1.5-1.5l5.2-1.45a.65.65 0 0 0 .08-1.22Z"/>"#
            }
            "printer" => {
                r#"<path d="M6.5 17.5H5a2.5 2.5 0 0 1-2.5-2.5v-4a2.5 2.5 0 0 1 2.5-2.5h14a2.5 2.5 0 0 1 2.5 2.5v4a2.5 2.5 0 0 1-2.5 2.5h-1.5"/><path d="M6.5 8.5V5.2A1.7 1.7 0 0 1 8.2 3.5h7.6a1.7 1.7 0 0 1 1.7 1.7v3.3"/><rect x="6.5" y="13.8" width="11" height="6.7" rx="1.8"/>"#
            }
            "app-window" => {
                r#"<rect x="2.5" y="4" width="19" height="16" rx="3.5"/><path d="M2.5 9.2h19"/><circle cx="5.8" cy="6.6" r="0.85" fill="currentColor" stroke="none"/><circle cx="8.4" cy="6.6" r="0.85" fill="currentColor" stroke="none"/><circle cx="11" cy="6.6" r="0.85" fill="currentColor" stroke="none"/>"#
            }
            "ban" => r#"<circle cx="12" cy="12" r="9.2"/><path d="m5.6 5.6 12.8 12.8"/>"#,
            _ => "",
        }
    }
}

pub const ICON_COUNT: usize = 97;

/// Bare SVG path `d` allowlist (matches spec/svg-safety-vectors.json bare-path rules):
/// only path command letters, digits, and numeric separators — never quotes, angle brackets,
/// or entities — so wrapping in `<path d="..."/>` cannot break out of the attribute.
fn is_safe_bare_path_d(d: &str) -> bool {
    !d.is_empty()
        && d.bytes().all(|b| {
            matches!(
                b,
                b'M' | b'm'
                    | b'L'
                    | b'l'
                    | b'H'
                    | b'h'
                    | b'V'
                    | b'v'
                    | b'C'
                    | b'c'
                    | b'S'
                    | b's'
                    | b'Q'
                    | b'q'
                    | b'T'
                    | b't'
                    | b'A'
                    | b'a'
                    | b'Z'
                    | b'z'
                    | b'0'
                    ..=b'9'
                        | b' '
                        | b'\t'
                        | b'\n'
                        | b'\r'
                        | b'.'
                        | b','
                        | b'+'
                        | b'-'
                        | b'e'
                        | b'E'
            )
        })
}

/// 行内 SVG 图标。24 视框，线宽由 CSS 的 --ic-stroke 控制。
/// 若当前上下文激活了 RuntimeResources 且包含对应自定义图标覆盖，自动优先渲染动态图标。
#[component]
pub fn Icon(#[prop(into)] name: IconName, #[prop(default = 16)] size: u16) -> impl IntoView {
    let runtime = crate::base::resources::RuntimeResources::use_or_provide();
    let inner = move || {
        let raw_trimmed = name.0.trim_start();
        if !raw_trimmed.starts_with('<') {
            {
                let res = runtime;
                // Subscribe to revision changes so hot-swapped runtime bundles immediately update icons.
                let _ = res.revision().get();
                if res.has_active_bundle_untracked() {
                    if let Some(custom) = res.resolve_custom_icon(name.0) {
                        let trimmed = custom.trim();
                        if !trimmed.is_empty() {
                            if trimmed.starts_with('<') {
                                if glass_core::runtime_resources::is_safe_svg_fragment(trimmed) {
                                    return trimmed.to_string();
                                }
                            } else if is_safe_bare_path_d(trimmed) {
                                return format!(r#"<path d="{trimmed}"/>"#);
                            }
                        }
                    }
                }
            }
            // Built-in static icons are compiled trusted SVG fragments; no runtime re-sanitization needed.
            return name.path().to_string();
        }
        // Raw inline SVG passed by caller: sanitize before injecting into inner_html.
        if glass_core::runtime_resources::is_safe_svg_fragment(raw_trimmed) {
            raw_trimmed.to_string()
        } else {
            String::new()
        }
    };
    view! {
        <svg
            class="ic"
            width=size
            height=size
            viewBox="0 0 24 24"
            fill="none"
            stroke="currentColor"
            stroke-width="1.8"
            stroke-linecap="round"
            stroke-linejoin="round"
            aria-hidden="true"
            focusable="false"
            inner_html=inner
        ></svg>
    }
}

#[cfg(test)]
mod tests {
    use super::is_safe_bare_path_d;

    #[test]
    fn bare_path_d_never_allows_attribute_escape() {
        assert!(is_safe_bare_path_d("M0 0L24 24C10 2 20 2 12 12Z"));
        assert!(is_safe_bare_path_d("M1.5e-3,-2.5 A9,9 0 1 0 12,21"));
        assert!(!is_safe_bare_path_d(""));
        assert!(!is_safe_bare_path_d(
            r#"M0 0"/><script>alert(1)</script><path d=""#
        ));
        assert!(!is_safe_bare_path_d(r#"M0 0" onload="alert(1)"#));
        assert!(!is_safe_bare_path_d(r#"<path d="M0 0"/>"#));
        assert!(!is_safe_bare_path_d("M0 0 &quot; onload=alert(1)"));
    }
}
