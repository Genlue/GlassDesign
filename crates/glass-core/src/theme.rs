//! Theme mode, sRGB/HSV color math, WCAG contrast, and dynamic accent palette derivation.

/// Theme appearance mode (`System` follows the OS light/dark preference).
#[derive(Clone, Copy, PartialEq, Eq, Default, Debug)]
pub enum ThemeMode {
    Light,
    Dark,
    #[default]
    System,
}

impl ThemeMode {
    pub const fn as_str(self) -> &'static str {
        match self {
            Self::Light => "light",
            Self::Dark => "dark",
            Self::System => "system",
        }
    }

    pub fn from_str(s: &str) -> Option<Self> {
        match s {
            "light" => Some(Self::Light),
            "dark" => Some(Self::Dark),
            "system" => Some(Self::System),
            _ => None,
        }
    }

    /// Single-button 3-state cycle: Light -> Dark -> System -> Light.
    pub const fn next(self) -> Self {
        match self {
            Self::Light => Self::Dark,
            Self::Dark => Self::System,
            Self::System => Self::Light,
        }
    }
}

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub struct Rgb {
    pub r: u8,
    pub g: u8,
    pub b: u8,
}

impl Rgb {
    pub const fn new(r: u8, g: u8, b: u8) -> Self {
        Self { r, g, b }
    }

    pub const fn with_alpha(self, a: f64) -> Rgba {
        Rgba::new(self.r, self.g, self.b, a)
    }

    pub fn to_hex(self) -> String {
        format!("#{:02x}{:02x}{:02x}", self.r, self.g, self.b)
    }
}

#[derive(Clone, Copy, Debug, PartialEq)]
pub struct Rgba {
    pub r: u8,
    pub g: u8,
    pub b: u8,
    pub a: f64,
}

impl Rgba {
    pub const fn new(r: u8, g: u8, b: u8, a: f64) -> Self {
        Self { r, g, b, a }
    }

    pub const fn rgb(self) -> Rgb {
        Rgb::new(self.r, self.g, self.b)
    }

    pub fn to_argb_u32(self) -> u32 {
        let a = (self.a.clamp(0.0, 1.0) * 255.0).round() as u32;
        (a << 24) | ((self.r as u32) << 16) | ((self.g as u32) << 8) | (self.b as u32)
    }

    pub fn to_css_rgb(self) -> String {
        format!("rgb({} {} {})", self.r, self.g, self.b)
    }

    pub fn to_css_rgba(self) -> String {
        format!("rgb({} {} {} / {})", self.r, self.g, self.b, self.a)
    }

    pub fn to_hex(self) -> String {
        let a8 = (self.a.clamp(0.0, 1.0) * 255.0).round() as u8;
        if a8 == 255 {
            format!("#{:02x}{:02x}{:02x}", self.r, self.g, self.b)
        } else {
            format!("#{:02x}{:02x}{:02x}{:02x}", self.r, self.g, self.b, a8)
        }
    }
}

#[derive(Clone, Copy, Debug, PartialEq)]
pub struct Hsv {
    pub h: f64,
    pub s: f64,
    pub v: f64,
}

#[derive(Clone, Copy, Debug, PartialEq)]
pub struct AccentPalette {
    pub base: Rgb,
    pub accent: Rgba,
    pub accent_hover: Rgba,
    pub accent_soft: Rgba,
    pub accent_ring: Rgba,
    pub text_on_accent: Rgb,
}

#[derive(Clone, PartialEq, Eq, Debug)]
pub struct SwatchPreset {
    pub id: &'static str,
    pub name: &'static str,
    pub name_zh: &'static str,
    pub hex: &'static str,
}

pub const ACCENT_PRESETS: &[SwatchPreset] = &[
    SwatchPreset { id: "blue", name: "Blue", name_zh: "蓝色", hex: "#0a84ff" },
    SwatchPreset { id: "purple", name: "Purple", name_zh: "紫色", hex: "#bf5af2" },
    SwatchPreset { id: "pink", name: "Pink", name_zh: "粉色", hex: "#ff375f" },
    SwatchPreset { id: "red", name: "Red", name_zh: "红色", hex: "#ff453a" },
    SwatchPreset { id: "orange", name: "Orange", name_zh: "橙色", hex: "#ff9f0a" },
    SwatchPreset { id: "yellow", name: "Yellow", name_zh: "黄色", hex: "#ffd60a" },
    SwatchPreset { id: "green", name: "Green", name_zh: "绿色", hex: "#30d158" },
    SwatchPreset { id: "graphite", name: "Graphite", name_zh: "石墨", hex: "#8e8e93" },
];

pub fn parse_hex(text: &str) -> Option<Rgba> {
    let body = text.trim().strip_prefix('#')?;
    if body.is_empty() || !body.chars().all(|c| c.is_ascii_hexdigit()) {
        return None;
    }
    let nib = |c: char| c.to_digit(16).unwrap_or(0) as u8;
    let byte = |i: usize| u8::from_str_radix(&body[i..i + 2], 16).unwrap_or(0);
    let mut it = body.chars();
    match body.len() {
        3 => Some(Rgba::new(
            nib(it.next()?) * 17,
            nib(it.next()?) * 17,
            nib(it.next()?) * 17,
            1.0,
        )),
        4 => Some(Rgba::new(
            nib(it.next()?) * 17,
            nib(it.next()?) * 17,
            nib(it.next()?) * 17,
            nib(it.next()?) as f64 / 15.0,
        )),
        6 => Some(Rgba::new(byte(0), byte(2), byte(4), 1.0)),
        8 => Some(Rgba::new(byte(0), byte(2), byte(4), byte(6) as f64 / 255.0)),
        _ => None,
    }
}

pub fn hex_to_rgb(text: &str) -> Option<(u8, u8, u8)> {
    parse_hex(text).map(|c| (c.r, c.g, c.b))
}

pub fn hex_rgb_or_default(hex: &str) -> Rgb {
    parse_hex(hex)
        .map(|c| c.rgb())
        .unwrap_or(Rgb::new(0x0a, 0x84, 0xff))
}

pub fn normalize_hex(text: &str) -> String {
    ColorState::from_text(text)
        .map(|c| c.hex())
        .unwrap_or_else(|| text.trim().to_string())
}

pub fn mix_rgb(c1: Rgb, c2: Rgb, t: f32) -> Rgb {
    let f = |a: u8, b: u8| (a as f32 + (b as f32 - a as f32) * t).round() as u8;
    Rgb::new(f(c1.r, c2.r), f(c1.g, c2.g), f(c1.b, c2.b))
}

/// WCAG 2.x relative luminance in `[0.0, 1.0]`.
pub fn relative_luminance(c: Rgb) -> f32 {
    let f = |v: u8| {
        let s = v as f32 / 255.0;
        if s <= 0.03928 {
            s / 12.92
        } else {
            ((s + 0.055) / 1.055).powf(2.4)
        }
    };
    0.2126 * f(c.r) + 0.7152 * f(c.g) + 0.0722 * f(c.b)
}

pub fn contrast_text_on_accent(base: Rgb) -> Rgb {
    if relative_luminance(base) > 0.62 {
        Rgb::new(0x1d, 0x1d, 0x1f)
    } else {
        Rgb::new(0xff, 0xff, 0xff)
    }
}

/// Derives the complete accent token set for Light or Dark mode identically to `控件/src/base/theme.rs`.
pub fn derive_accent_palette(hex: &str, is_dark: bool) -> AccentPalette {
    let base = hex_rgb_or_default(hex);
    let adjusted = if is_dark {
        mix_rgb(base, Rgb::new(255, 255, 255), 0.06)
    } else {
        mix_rgb(base, Rgb::new(0, 0, 0), 0.10)
    };
    let hover = if is_dark {
        mix_rgb(base, Rgb::new(255, 255, 255), 0.16)
    } else {
        mix_rgb(base, Rgb::new(0, 0, 0), 0.22)
    };
    AccentPalette {
        base,
        accent: adjusted.with_alpha(1.0),
        accent_hover: hover.with_alpha(1.0),
        accent_soft: base.with_alpha(if is_dark { 0.22 } else { 0.12 }),
        accent_ring: base.with_alpha(if is_dark { 0.48 } else { 0.36 }),
        text_on_accent: contrast_text_on_accent(base),
    }
}

pub fn rgb_to_hsv(r: u8, g: u8, b: u8) -> Hsv {
    let (r, g, b) = (r as f64 / 255.0, g as f64 / 255.0, b as f64 / 255.0);
    let max = r.max(g).max(b);
    let min = r.min(g).min(b);
    let d = max - min;
    let h = if d <= 0.0 {
        0.0
    } else if max == r {
        (((g - b) / d) % 6.0) * 60.0
    } else if max == g {
        ((b - r) / d + 2.0) * 60.0
    } else {
        ((r - g) / d + 4.0) * 60.0
    };
    let h = if h < 0.0 { h + 360.0 } else { h };
    let s = if max <= 0.0 { 0.0 } else { d / max };
    Hsv { h, s, v: max }
}

pub fn hsv_to_rgb(h: f64, s: f64, v: f64) -> Rgb {
    let h = ((h % 360.0) + 360.0) % 360.0;
    let s = s.clamp(0.0, 1.0);
    let v = v.clamp(0.0, 1.0);
    let c = v * s;
    let x = c * (1.0 - (((h / 60.0) % 2.0) - 1.0).abs());
    let m = v - c;
    let (r1, g1, b1) = if h < 60.0 {
        (c, x, 0.0)
    } else if h < 120.0 {
        (x, c, 0.0)
    } else if h < 180.0 {
        (0.0, c, x)
    } else if h < 240.0 {
        (0.0, x, c)
    } else if h < 300.0 {
        (x, 0.0, c)
    } else {
        (c, 0.0, x)
    };
    Rgb::new(
        ((r1 + m) * 255.0).round() as u8,
        ((g1 + m) * 255.0).round() as u8,
        ((b1 + m) * 255.0).round() as u8,
    )
}

#[derive(Clone, Copy, PartialEq, Debug)]
pub struct ColorState {
    pub h: f64,
    pub s: f64,
    pub v: f64,
    pub a: f64,
}

impl ColorState {
    pub fn of(r: u8, g: u8, b: u8, a: f64, prev: Option<ColorState>) -> Self {
        let hsv = rgb_to_hsv(r, g, b);
        let h = if hsv.s <= 0.0 {
            prev.map(|p| p.h).unwrap_or(hsv.h)
        } else {
            hsv.h
        };
        Self {
            h,
            s: hsv.s,
            v: hsv.v,
            a: a.clamp(0.0, 1.0),
        }
    }

    pub fn from_text(text: &str) -> Option<Self> {
        let c = parse_hex(text)?;
        Some(Self::of(c.r, c.g, c.b, c.a, None))
    }

    pub fn rgb(self) -> Rgb {
        hsv_to_rgb(self.h, self.s, self.v)
    }

    pub fn rgba(self) -> Rgba {
        self.rgb().with_alpha(self.a)
    }

    pub fn hex(self) -> String {
        self.rgba().to_hex()
    }

    pub fn hex_rgb(self) -> String {
        self.rgb().to_hex()
    }

    pub fn css(self) -> String {
        let c = self.rgb();
        format!("rgb({} {} {} / {:.3})", c.r, c.g, c.b, self.a.clamp(0.0, 1.0))
    }

    pub fn alpha_pct(self) -> i32 {
        (self.a.clamp(0.0, 1.0) * 100.0).round() as i32
    }

    pub fn same(self, other: ColorState) -> bool {
        self.rgb() == other.rgb() && (self.a - other.a).abs() < 0.01
    }

    pub fn keep_hue(self, prev: ColorState) -> Self {
        if self.s <= 0.0 && prev.s > 0.0 {
            Self { h: prev.h, ..self }
        } else {
            self
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn theme_mode_cycles_light_dark_system() {
        assert_eq!(ThemeMode::Light.next(), ThemeMode::Dark);
        assert_eq!(ThemeMode::Dark.next(), ThemeMode::System);
        assert_eq!(ThemeMode::System.next(), ThemeMode::Light);
    }

    #[test]
    fn accent_derivation_and_wcag_contrast() {
        let yellow = derive_accent_palette("#ffd60a", false);
        assert_eq!(yellow.text_on_accent, Rgb::new(0x1d, 0x1d, 0x1f));
        let blue = derive_accent_palette("#0a84ff", true);
        assert_eq!(blue.text_on_accent, Rgb::new(0xff, 0xff, 0xff));
        assert_eq!(blue.accent_soft.a, 0.22);
    }

    #[test]
    fn color_state_preserves_hue_across_grayscale() {
        let start = ColorState::of(255, 0, 0, 1.0, None);
        let black = ColorState { v: 0.0, s: 0.0, ..start }.keep_hue(start);
        assert_eq!(black.h, start.h);
        assert_eq!(normalize_hex("#ABC"), "#aabbcc");
    }
}
