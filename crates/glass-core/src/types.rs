//! Shared semantic enums and media types across Windows, macOS, and Android.

#[derive(Clone, Copy, PartialEq, Eq, Default, Debug)]
pub enum Size {
    Sm,
    #[default]
    Md,
    Lg,
}

impl Size {
    pub const fn class(self) -> Option<&'static str> {
        match self {
            Self::Sm => Some("sm"),
            Self::Md => None,
            Self::Lg => Some("lg"),
        }
    }

    pub const fn icon_px(self) -> u16 {
        match self {
            Self::Sm => 13,
            Self::Md => 14,
            Self::Lg => 16,
        }
    }

    pub const fn height_px(self) -> f64 {
        match self {
            Self::Sm => 24.0,
            Self::Md => 28.0,
            Self::Lg => 32.0,
        }
    }
}

#[derive(Clone, Copy, PartialEq, Eq, Default, Debug)]
pub enum ButtonVariant {
    #[default]
    Secondary,
    Primary,
    Tonal,
    Plain,
    Danger,
}

#[derive(Clone, Copy, PartialEq, Eq, Default, Debug)]
pub enum IconButtonVariant {
    #[default]
    Plain,
    Tonal,
    On,
}

#[derive(Clone, Copy, PartialEq, Eq, Default, Debug)]
pub enum BadgeVariant {
    #[default]
    Neutral,
    Accent,
    Danger,
}

#[derive(Clone, Copy, PartialEq, Eq, Default, Debug)]
pub enum Tone {
    #[default]
    Info,
    Success,
    Warning,
    Danger,
}

#[derive(Clone, Copy, PartialEq, Eq, Default, Debug)]
pub enum ColumnTone {
    #[default]
    Plain,
    Subtle,
    Elevated,
}

#[derive(Clone, Copy, PartialEq, Eq, Default, Debug)]
pub enum DockOrientation {
    #[default]
    Left,
    Right,
    Bottom,
}

#[derive(Clone, Copy, PartialEq, Eq, Default, Debug)]
pub enum DrawerSide {
    Left,
    #[default]
    Right,
    Bottom,
}

#[derive(Clone, Copy, PartialEq, Eq, Default, Debug)]
pub enum SheetSize {
    Sm,
    #[default]
    Md,
    Lg,
}

#[derive(Clone, Copy, PartialEq, Eq, Default, Debug)]
pub enum PopoverPlacement {
    #[default]
    BottomStart,
    BottomEnd,
    TopStart,
    TopEnd,
    RightStart,
    LeftStart,
}

#[derive(Clone, Copy, PartialEq, Eq, Default, Debug)]
pub enum TooltipPlacement {
    Top,
    #[default]
    Bottom,
    Left,
    Right,
}

#[derive(Clone, Copy, PartialEq, Eq, Default, Debug)]
pub enum ExpandTrigger {
    #[default]
    Hover,
    Click,
    Both,
}

#[derive(Clone, Copy, PartialEq, Eq, Default, Debug)]
pub enum ExpandOrigin {
    #[default]
    TopStart,
    TopEnd,
    BottomStart,
    BottomEnd,
    Center,
}

#[derive(Clone, Copy, PartialEq, Eq, Default, Debug)]
pub enum ExpandSurface {
    #[default]
    Sheet,
    Panel,
    Solid,
}

#[derive(Clone, Copy, PartialEq, Eq, Default, Debug)]
pub enum CollectionLayout {
    #[default]
    Grid,
    List,
}

#[derive(Clone, Copy, PartialEq, Eq, Default, Debug)]
pub enum StepperOrientation {
    #[default]
    Vertical,
    Horizontal,
}

#[derive(Clone, Copy, PartialEq, Eq, Default, Debug)]
pub enum SplitOrientation {
    #[default]
    Horizontal,
    Vertical,
}

#[derive(Clone, Copy, PartialEq, Eq, Default, Debug)]
pub enum AvatarSize {
    Sm,
    #[default]
    Md,
    Lg,
    Xl,
}

#[derive(Clone, Copy, PartialEq, Eq, Debug)]
pub enum AvatarStatus {
    Online,
    Away,
    Busy,
    Offline,
}

#[derive(Clone, Copy, PartialEq, Eq, Default, Debug)]
pub enum CoverArtSize {
    Xs,
    Sm,
    #[default]
    Md,
    Lg,
    Hero,
}

#[derive(Clone, Copy, PartialEq, Eq, Default, Debug)]
pub enum SpectrumSize {
    Compact,
    #[default]
    Normal,
    Large,
}

#[derive(Clone, Copy, PartialEq, Eq, Default, Debug)]
pub enum PlayMode {
    #[default]
    Sequential,
    LoopList,
    LoopOne,
    Shuffle,
}

impl PlayMode {
    pub const fn next(self) -> Self {
        match self {
            Self::Sequential => Self::LoopList,
            Self::LoopList => Self::LoopOne,
            Self::LoopOne => Self::Shuffle,
            Self::Shuffle => Self::Sequential,
        }
    }

    pub const fn label_zh(self) -> &'static str {
        match self {
            Self::Sequential => "顺序播放",
            Self::LoopList => "列表循环",
            Self::LoopOne => "单曲循环",
            Self::Shuffle => "随机播放",
        }
    }

    pub const fn label_en(self) -> &'static str {
        match self {
            Self::Sequential => "Sequential",
            Self::LoopList => "Loop List",
            Self::LoopOne => "Repeat One",
            Self::Shuffle => "Shuffle",
        }
    }

    pub const fn icon_key(self) -> &'static str {
        match self {
            Self::Sequential => "media-sequential",
            Self::LoopList => "media-repeat",
            Self::LoopOne => "media-repeat-1",
            Self::Shuffle => "shuffle",
        }
    }
}
