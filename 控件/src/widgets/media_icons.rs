//! 媒体与音乐播放器专用图标常量。
//!
//! 通过 `IconName::custom(...)` 定义，避免修改由 `scripts/gen-icons.mjs`
//! 生成的 `base/icon.rs`。全部采用 24×24 视框，跟随 CSS `--ic-stroke`。

use crate::base::icon::IconName;

pub mod media_icons {
    use super::IconName;

    /// 音符（封面占位 / 曲目空状态）
    pub const MUSIC: IconName = IconName::custom(
        r#"<path d="M9.5 17.5V6.2a1.2 1.2 0 0 1 1-1.18l8.8-1.5a1.2 1.2 0 0 1 1.4 1.18v10.8"/><circle cx="6.8" cy="17.5" r="2.7"/><circle cx="18" cy="15.5" r="2.7"/>"#,
    );

    /// 黑胶唱片
    pub const DISC: IconName = IconName::custom(
        r#"<circle cx="12" cy="12" r="9.2"/><circle cx="12" cy="12" r="2.6"/><path d="M7.2 7.2a6.8 6.8 0 0 1 9.6 0"/>"#,
    );

    /// 上一曲
    pub const SKIP_BACK: IconName = IconName::custom(
        r#"<rect x="4.2" y="5.2" width="2.6" height="13.6" rx="1.3" fill="currentColor" stroke="none"/><path fill="currentColor" stroke="none" d="M18.8 5.8a1.3 1.3 0 0 0-2.08-1.04l-7.2 5.4a1.3 1.3 0 0 0 0 2.08l7.2 5.4a1.3 1.3 0 0 0 2.08-1.04Z"/>"#,
    );

    /// 下一曲
    pub const SKIP_FORWARD: IconName = IconName::custom(
        r#"<path fill="currentColor" stroke="none" d="M5.2 5.8a1.3 1.3 0 0 1 2.08-1.04l7.2 5.4a1.3 1.3 0 0 1 0 2.08l-7.2 5.4A1.3 1.3 0 0 1 5.2 16.6Z"/><rect x="17.2" y="5.2" width="2.6" height="13.6" rx="1.3" fill="currentColor" stroke="none"/>"#,
    );

    /// 顺序播放
    pub const SEQUENTIAL: IconName = IconName::custom(
        r#"<path d="M3.5 6.5h14.2"/><path d="m14.8 3.6 2.9 2.9-2.9 2.9"/><path d="M3.5 12h11.5"/><path d="M3.5 17.5h8.5"/>"#,
    );

    /// 列表循环
    pub const REPEAT: IconName = IconName::custom(
        r#"<path d="m17 3 3.5 3.5L17 10"/><path d="M3.5 11.2v-.7a4 4 0 0 1 4-4h13"/><path d="M7 21l-3.5-3.5L7 14"/><path d="M20.5 12.8v.7a4 4 0 0 1-4 4h-13"/>"#,
    );

    /// 单曲循环
    pub const REPEAT_1: IconName = IconName::custom(
        r#"<path d="m17 3 3.5 3.5L17 10"/><path d="M3.5 11.2v-.7a4 4 0 0 1 4-4h13"/><path d="M7 21l-3.5-3.5L7 14"/><path d="M20.5 12.8v.7a4 4 0 0 1-4 4h-13"/><path d="M11.2 10.2h1v3.8"/>"#,
    );

    /// 播放队列
    pub const LIST_MUSIC: IconName = IconName::custom(
        r#"<path d="M20.2 15.2V6.5"/><circle cx="17.8" cy="15.8" r="2.4"/><path d="M12 12H3.5"/><path d="M15.5 6.5H3.5"/><path d="M12 17.5H3.5"/>"#,
    );

    /// 歌词视图
    pub const LYRICS: IconName = IconName::custom(
        r#"<path d="M4 6.5h16"/><path d="M4 12h10.5"/><path d="M4 17.5h7.5"/><circle cx="18" cy="17.2" r="2.1"/><path d="M20.1 17.2v-6"/>"#,
    );

    /// 实心喜欢（红心）
    pub const HEART_FILLED: IconName = IconName::custom(
        r#"<path fill="currentColor" stroke="none" d="M12 20.5c-.4 0-.8-.15-1.12-.44C6.4 16.05 3.2 13.18 3.2 9.15A5.3 5.3 0 0 1 8.5 3.85c1.62 0 2.82.76 3.5 1.88.68-1.12 1.88-1.88 3.5-1.88a5.3 5.3 0 0 1 5.3 5.3c0 4.03-3.2 6.9-7.68 10.91-.32.29-.72.44-1.12.44Z"/>"#,
    );

    /// 低音量
    pub const VOLUME_1: IconName = IconName::custom(
        r#"<path d="M11 5.4a.9.9 0 0 0-1.52-.65L6.5 7.8a1.8 1.8 0 0 1-1.26.5H3.8A1.3 1.3 0 0 0 2.5 9.6v4.8a1.3 1.3 0 0 0 1.3 1.3h1.44c.47 0 .92.18 1.26.5l2.98 3.05A.9.9 0 0 0 11 18.6Z"/><path d="M15.4 9.2a4.5 4.5 0 0 1 0 5.6"/>"#,
    );
}
