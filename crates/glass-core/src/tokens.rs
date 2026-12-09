//! Canonical color, typography, spacing, radius, motion, and liquid glass optical tokens + SDF physics.

use crate::generated_tokens::{
    DARK_COLORS, LIGHT_COLORS, METRICS, MOTION, RADII_ROUND, RADII_SMOOTH, SPACING, TIER_SPECS,
    TYPOGRAPHY,
};
use crate::theme::{Rgb, Rgba};

/// 41 semantic color tokens for a resolved theme (light or dark).
#[derive(Clone, Copy, Debug, PartialEq)]
pub struct ColorTokens {
    pub glass_rgb: Rgb,
    pub scrim: Rgba,
    pub surface_window: Rgba,
    pub surface_content: Rgba,
    pub surface_elevated: Rgba,
    pub surface_sunken: Rgba,
    pub surface_card: Rgba,
    pub surface_card_hover: Rgba,
    pub surface_well: Rgba,
    pub surface_control: Rgba,
    pub surface_control_hover: Rgba,
    pub surface_control_active: Rgba,
    pub surface_control_solid: Rgba,
    pub surface_selection: Rgba,
    pub surface_selection_strong: Rgba,
    pub surface_hover: Rgba,
    pub surface_nav_selected: Rgba,
    pub surface_nav_card: Rgba,
    pub surface_nav_card_hover: Rgba,
    pub nav_ring: Rgba,
    pub text_primary: Rgba,
    pub text_secondary: Rgba,
    pub text_tertiary: Rgba,
    pub text_quaternary: Rgba,
    pub text_on_accent: Rgba,
    pub text_glass_1: Rgba,
    pub text_glass_2: Rgba,
    pub text_glass_3: Rgba,
    pub text_glass_4: Rgba,
    pub line: Rgba,
    pub line_soft: Rgba,
    pub line_strong: Rgba,
    pub line_highlight: Rgba,
    pub accent: Rgba,
    pub accent_hover: Rgba,
    pub accent_soft: Rgba,
    pub accent_ring: Rgba,
    pub danger: Rgba,
    pub danger_soft: Rgba,
    pub warning: Rgba,
    pub success: Rgba,
}

impl ColorTokens {
    pub const fn for_appearance(is_dark: bool) -> &'static Self {
        if is_dark {
            &DARK_COLORS
        } else {
            &LIGHT_COLORS
        }
    }
}

#[derive(Clone, Copy, Debug, PartialEq)]
pub struct SpacingTokens {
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

#[derive(Clone, Copy, Debug, PartialEq)]
pub struct RadiusScale {
    pub xs: f64,
    pub sm: f64,
    pub md: f64,
    pub lg: f64,
    pub xl: f64,
    pub window: f64,
    pub pill: f64,
    pub corner_k: f64,
}

#[derive(Clone, Copy, Debug, PartialEq, Eq, Default)]
pub enum CornerTrack {
    #[default]
    Smooth,
    Round,
}

#[derive(Clone, Copy, Debug, PartialEq)]
pub struct TypographyTokens {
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

#[derive(Clone, Copy, Debug, PartialEq)]
pub struct MetricsTokens {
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

#[derive(Clone, Copy, Debug, PartialEq)]
pub struct MotionTokens {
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

/// The 8 standardized liquid glass surfaces in GlassDesign.
#[derive(Clone, Copy, Debug, PartialEq, Eq, Hash, Default)]
pub enum SurfaceKind {
    Chrome,
    #[default]
    Panel,
    Capsule,
    Dock,
    Menu,
    Toast,
    Sheet,
    Thumb,
}

impl SurfaceKind {
    pub const fn as_str(self) -> &'static str {
        match self {
            Self::Chrome => "chrome",
            Self::Panel => "panel",
            Self::Capsule => "capsule",
            Self::Dock => "dock",
            Self::Menu => "menu",
            Self::Toast => "toast",
            Self::Sheet => "sheet",
            Self::Thumb => "thumb",
        }
    }

    pub fn from_str(s: &str) -> Option<Self> {
        match s {
            "chrome" => Some(Self::Chrome),
            "panel" => Some(Self::Panel),
            "capsule" => Some(Self::Capsule),
            "dock" => Some(Self::Dock),
            "menu" => Some(Self::Menu),
            "toast" => Some(Self::Toast),
            "sheet" => Some(Self::Sheet),
            "thumb" => Some(Self::Thumb),
            _ => None,
        }
    }

    pub const fn optics(self) -> GlassOptics {
        match self {
            Self::Chrome => GlassOptics::CHROME,
            Self::Panel => GlassOptics::PANEL,
            Self::Capsule => GlassOptics::CAPSULE,
            Self::Dock => GlassOptics::DOCK,
            Self::Menu => GlassOptics::MENU,
            Self::Toast => GlassOptics::TOAST,
            Self::Sheet => GlassOptics::SHEET,
            Self::Thumb => GlassOptics::THUMB,
        }
    }

    pub fn tier(self) -> GlassTierSpec {
        let key = self.as_str();
        for (k, spec) in TIER_SPECS {
            if *k == key {
                return *spec;
            }
        }
        TIER_SPECS[1].1
    }
}

#[derive(Clone, Copy, Debug, PartialEq)]
pub struct GlassTierSpec {
    pub level: u8,
    pub light_alpha: f64,
    pub dark_alpha: f64,
    pub blur: f64,
    pub saturate: f64,
}

impl GlassTierSpec {
    pub fn blur_for_intensity(self, lg: f64, blur_k: f64) -> f64 {
        let lg = lg.clamp(0.0, 1.0);
        let base = match self.level {
            1 => 12.0 - 4.0 * lg,
            2 => 16.0 - 6.0 * lg,
            4 => 20.0 - 6.0 * lg,
            _ => 16.0 - 6.0 * lg,
        };
        (base * blur_k.clamp(0.0, 3.0)).max(0.0)
    }

    pub fn alpha_for_intensity(self, is_dark: bool, lg: f64) -> f64 {
        let lg = lg.clamp(0.0, 1.0);
        match (self.level, is_dark) {
            (1, false) => 0.16 + 0.16 * lg,
            (1, true) => 0.16 + 0.16 * lg,
            (3, false) => 0.24 + 0.18 * lg,
            (3, true) => 0.26 + 0.18 * lg,
            (4, false) => 0.30 + 0.20 * lg,
            (4, true) => 0.32 + 0.20 * lg,
            (_, false) => self.light_alpha,
            (_, true) => self.dark_alpha,
        }
    }
}

/// Complete 20-parameter optical contract for a liquid glass surface (`scripts/glass/glass-schema.js`).
#[derive(Clone, Copy, Debug, PartialEq)]
pub struct GlassOptics {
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

impl Default for GlassOptics {
    fn default() -> Self {
        Self::DEFAULTS
    }
}

impl GlassOptics {
    /// Clamps every parameter to the canonical storage bounds from `glass-schema.js`.
    pub fn normalized(mut self) -> Self {
        let clamp = |v: f64, lo: f64, hi: f64| if v.is_finite() { v.clamp(lo, hi) } else { lo };
        self.band = clamp(self.band, 0.0, 240.0);
        self.amount = clamp(self.amount, 0.0, 120.0);
        self.depth = clamp(self.depth, 0.0, 1.0);
        self.dispersion = clamp(self.dispersion, 0.0, 1.0);
        self.vibrancy = clamp(self.vibrancy, 0.0, 4.0);
        self.coating = clamp(self.coating, 0.0, 1.0);
        self.stroke_half = clamp(self.stroke_half, 0.0, 20.0);
        self.stroke_feather = clamp(self.stroke_feather, 0.0, 20.0);
        self.stroke_alpha = clamp(self.stroke_alpha, 0.0, 1.0);
        self.bloom = clamp(self.bloom, 0.0, 1.0);
        self.falloff = clamp(self.falloff, 0.05, 20.0);
        self.light = if self.light.is_finite() {
            self.light.rem_euclid(360.0)
        } else {
            0.0
        };
        self.blur_k = clamp(self.blur_k, 0.0, 3.0);
        self.sheen = clamp(self.sheen, 0.0, 1.0);
        self.sheen_depth = clamp(self.sheen_depth, 0.0, 240.0);
        self.corner_gap = clamp(self.corner_gap, 0.0, 20.0);
        self.dark_width = clamp(self.dark_width, 0.0, 10.0);
        self.dark_alpha = clamp(self.dark_alpha, 0.0, 1.0);
        self.hl_bottom = clamp(self.hl_bottom, 0.0, 1.0);
        self.corner_k = clamp(self.corner_k, 0.5, 4.0);
        self
    }

    pub fn displacement_scale(self) -> f64 {
        if self.amount > 0.0 && self.band > 0.0 {
            2.0 * self.amount
        } else {
            0.0
        }
    }

    pub fn amount_k(self) -> f64 {
        (self.amount / 10.0).clamp(0.0, 1.0)
    }
}

/// Cross-platform liquid glass rendering tier (`Auto` = full refraction, `Blur` = frosted blur, `Solid` = opaque fallback).
#[derive(Clone, Copy, Debug, Default, Eq, PartialEq)]
pub enum GlassEffects {
    #[default]
    Auto,
    Blur,
    Solid,
}

impl GlassEffects {
    pub const fn as_str(self) -> &'static str {
        match self {
            Self::Auto => "auto",
            Self::Blur => "blur",
            Self::Solid => "solid",
        }
    }

    pub fn from_value(value: &str) -> Option<Self> {
        match value {
            "auto" => Some(Self::Auto),
            "blur" => Some(Self::Blur),
            "solid" => Some(Self::Solid),
            _ => None,
        }
    }
}

#[derive(Clone, Copy, Debug, PartialEq)]
pub struct DesignSystemSpec {
    pub spacing: SpacingTokens,
    pub radii_smooth: RadiusScale,
    pub radii_round: RadiusScale,
    pub typography: TypographyTokens,
    pub metrics: MetricsTokens,
    pub motion: MotionTokens,
}

pub const SPEC: DesignSystemSpec = DesignSystemSpec {
    spacing: SPACING,
    radii_smooth: RADII_SMOOTH,
    radii_round: RADII_ROUND,
    typography: TYPOGRAPHY,
    metrics: METRICS,
    motion: MOTION,
};

pub const fn radii_for_track(track: CornerTrack) -> RadiusScale {
    match track {
        CornerTrack::Smooth => RADII_SMOOTH,
        CornerTrack::Round => RADII_ROUND,
    }
}

/* ==========================================================================
   SDF & Liquid Glass Optical Physics (ported identically from glass-shape.js & glass-optics.js)
   ========================================================================== */

const G_EPS: f64 = 1e-5;

#[inline]
pub fn smoothstep(edge0: f64, edge1: f64, x: f64) -> f64 {
    if edge1 <= edge0 {
        return if x >= edge1 { 1.0 } else { 0.0 };
    }
    let t = ((x - edge0) / (edge1 - edge0)).clamp(0.0, 1.0);
    t * t * (3.0 - 2.0 * t)
}

#[inline]
pub fn sd_rounded_rect(px: f64, py: f64, hw: f64, hh: f64, r: f64) -> f64 {
    let qx = px.abs() - hw + r;
    let qy = py.abs() - hh + r;
    let outside = qx.max(0.0).hypot(qy.max(0.0));
    qx.max(qy).min(0.0) + outside - r
}

pub fn grad_sd_rounded_rect(px: f64, py: f64, hw: f64, hh: f64, r: f64) -> [f64; 2] {
    let corner_x = px.abs() - (hw - r);
    let corner_y = py.abs() - (hh - r);
    let sx = if px >= 0.0 { 1.0 } else { -1.0 };
    let sy = if py >= 0.0 { 1.0 } else { -1.0 };

    if corner_x >= 0.0 && corner_y >= 0.0 {
        let mx = corner_x.max(G_EPS);
        let my = corner_y.max(G_EPS);
        let l = mx.hypot(my);
        return [sx * mx / l, sy * my / l];
    }
    if corner_x >= 0.0 {
        return [sx, 0.0];
    }
    if corner_y >= 0.0 {
        return [0.0, sy];
    }
    let ex = (-corner_x).max(G_EPS);
    let ey = (-corner_y).max(G_EPS);
    let l = ex.hypot(ey);
    [sx * ey / l, sy * ex / l]
}

/// Evaluates `[signed_distance, normal_x, normal_y, corner_progress_t]` for a superellipse rounded rectangle.
pub fn superellipse_rect_field(
    px: f64,
    py: f64,
    hw: f64,
    hh: f64,
    rx: f64,
    ry: f64,
    k: f64,
) -> [f64; 4] {
    let p = 2.0_f64.powf(k);
    let cx = rx.max(0.0).min(hw);
    let cy = ry.max(0.0).min(hh);
    let qx = px.abs() - (hw - cx);
    let qy = py.abs() - (hh - cy);
    let sx = if px >= 0.0 { 1.0 } else { -1.0 };
    let sy = if py >= 0.0 { 1.0 } else { -1.0 };

    if qx > 0.0 && qy > 0.0 && cx > G_EPS && cy > G_EPS {
        let u = qx / cx;
        let v = qy / cy;
        let sum = u.powf(p) + v.powf(p);
        if sum <= 1e-12 {
            return [-cx.min(cy), 0.0, sy, 0.0];
        }
        let gx = u.powf(p - 1.0) / cx;
        let gy = v.powf(p - 1.0) / cy;
        let g_len = {
            let l = gx.hypot(gy);
            if l == 0.0 { 1e-6 } else { l }
        };
        let sd = (sum - sum.powf((p - 1.0) / p)) / g_len;
        let t = gx.atan2(gy) / (std::f64::consts::FRAC_PI_2);
        return [sd, sx * (gx / g_len), sy * (gy / g_len), t];
    }

    if qx <= 0.0 && qy > 0.0 {
        return [qy - cy, 0.0, sy, 0.0];
    }
    if qy <= 0.0 && qx > 0.0 {
        return [qx - cx, sx, 0.0, 1.0];
    }
    if qx > qy {
        [qx - cx, sx, 0.0, 1.0]
    } else {
        [qy - cy, 0.0, sy, 0.0]
    }
}

#[derive(Clone, Copy, Debug)]
pub struct GlassShapeSpec {
    pub w: f64,
    pub h: f64,
    pub hw: f64,
    pub hh: f64,
    pub radius: f64,
    pub rx: f64,
    pub ry: f64,
    pub corner_k: f64,
    pub grad_radius: f64,
    pub grad_rx: f64,
    pub grad_ry: f64,
}

impl GlassShapeSpec {
    pub fn rounded_rect(w: f64, h: f64, radius: f64, corner_k: f64) -> Self {
        let w = w.max(1.0);
        let h = h.max(1.0);
        let hw = w * 0.5;
        let hh = h * 0.5;
        let short = w.min(h);
        let r = radius.clamp(0.0, short * 0.5);
        let rx = r.min(hw);
        let ry = r.min(hh);
        let corner_k = if corner_k.is_finite() { corner_k.max(0.5) } else { 1.15 };
        Self {
            w,
            h,
            hw,
            hh,
            radius: r,
            rx,
            ry,
            corner_k,
            grad_radius: (r * 1.5).max(r).min(short * 0.5),
            grad_rx: (rx * 1.5).max(rx).min(hw),
            grad_ry: (ry * 1.5).max(ry).min(hh),
        }
    }

    pub fn field(&self, cx: f64, cy: f64) -> [f64; 4] {
        superellipse_rect_field(cx, cy, self.hw, self.hh, self.rx, self.ry, self.corner_k)
    }

    pub fn gradient(&self, cx: f64, cy: f64) -> [f64; 2] {
        if (self.corner_k - 1.0).abs() <= 1e-4 && (self.rx - self.ry).abs() <= 1e-4 {
            return grad_sd_rounded_rect(cx, cy, self.hw, self.hh, self.grad_radius);
        }
        let f = superellipse_rect_field(cx, cy, self.hw, self.hh, self.grad_rx, self.grad_ry, self.corner_k);
        [f[1], f[2]]
    }
}

/// Generates an RGBA8 displacement map (`mw * mh * 4` bytes) usable by CPU filters, SVG, or GPU shaders.
pub fn glass_displacement_field(
    shape: GlassShapeSpec,
    optics: GlassOptics,
    mw: usize,
    mh: usize,
) -> Vec<u8> {
    let p = optics.normalized();
    let mw_f = mw.max(1) as f64;
    let mh_f = mh.max(1) as f64;
    let kx = mw_f / shape.w;
    let ky = mh_f / shape.h;
    let s = GlassShapeSpec::rounded_rect(mw_f, mh_f, shape.radius * kx.min(ky), p.corner_k);
    let band_px = p.band * kx;

    let mut data = vec![0u8; mw * mh * 4];
    if band_px <= 0.0 {
        for px in data.chunks_exact_mut(4) {
            px[0] = 128;
            px[1] = 128;
            px[2] = 255;
            px[3] = 255;
        }
        return data;
    }

    for y in 0..mh {
        for x in 0..mw {
            let cx = x as f64 + 0.5 - s.hw;
            let cy = y as f64 + 0.5 - s.hh;
            let f = s.field(cx, cy);
            let d01 = (-f[0] / band_px).clamp(0.0, 1.0);
            let lens_x = 1.0 - d01;
            let profile = 1.0 - (1.0 - lens_x * lens_x).max(0.0).sqrt();

            let grad = s.gradient(cx, cy);
            let rl = cx.hypot(cy);
            let mut ux = grad[0] + p.depth * if rl > 1e-4 { cx / rl } else { 0.0 };
            let mut uy = grad[1] + p.depth * if rl > 1e-4 { cy / rl } else { 0.0 };
            let ul = ux.hypot(uy);
            if ul > 1e-5 {
                ux /= ul;
                uy /= ul;
            } else {
                ux = 0.0;
                uy = 0.0;
            }
            let i = (y * mw + x) * 4;
            data[i] = (127.5 - ux * profile * 127.5).round() as u8;
            data[i + 1] = (127.5 - uy * profile * 127.5).round() as u8;
            data[i + 2] = 255;
            data[i + 3] = 255;
        }
    }
    data
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn surface_optics_defaults_match_schema() {
        assert_eq!(SurfaceKind::Chrome.optics().coating, 0.22);
        assert_eq!(SurfaceKind::Panel.optics().amount, 24.0);
        assert_eq!(SurfaceKind::Capsule.optics().bloom, 0.14);
        assert_eq!(SurfaceKind::Capsule.optics().dispersion, 0.0);
        assert_eq!(SurfaceKind::Dock.optics().dispersion, 0.0);
        assert_eq!(SurfaceKind::Thumb.optics().stroke_alpha, 0.0);
        assert_eq!(SurfaceKind::Sheet.optics().displacement_scale(), 48.0);
    }

    #[test]
    fn displacement_field_edge_versus_interior() {
        let shape = GlassShapeSpec::rounded_rect(320.0, 220.0, 26.0, 1.15);
        let dmap = glass_displacement_field(shape, SurfaceKind::Panel.optics(), 160, 110);
        assert_eq!(dmap.len(), 160 * 110 * 4);
        // Center pixel is deeply inside (> band 30), so profile == 0 -> R == 128, G == 128
        let center = (55 * 160 + 80) * 4;
        assert!((dmap[center] as i32 - 128).abs() <= 1);
        assert!((dmap[center + 1] as i32 - 128).abs() <= 1);
        // Top-edge interior pixel has strong vertical displacement
        let top_edge = (1 * 160 + 80) * 4;
        assert!(dmap[top_edge + 1] > 140);
    }

    #[test]
    fn effects_roundtrip() {
        for mode in [GlassEffects::Auto, GlassEffects::Blur, GlassEffects::Solid] {
            assert_eq!(GlassEffects::from_value(mode.as_str()), Some(mode));
        }
        assert_eq!(GlassEffects::from_value("invalid"), None);
    }
}
