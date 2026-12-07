// Cross-platform design token, optics, and icon generator.
// Reads canonical spec (`spec/design-tokens.json`), optics schema (`scripts/glass/glass-schema.js`),
// and icon source (`控件/src/base/icon.rs`) to emit synchronized constants for Rust Core, Swift (macOS),
// and Kotlin (Android).

import { readFileSync, writeFileSync, mkdirSync } from 'node:fs';
import { dirname, resolve } from 'node:path';
import { fileURLToPath, pathToFileURL } from 'node:url';

const ROOT = resolve(dirname(fileURLToPath(import.meta.url)), '..');
const spec = JSON.parse(readFileSync(resolve(ROOT, 'spec/design-tokens.json'), 'utf8'));
const schema = await import(pathToFileURL(resolve(ROOT, 'scripts/glass/glass-schema.js')).href);
const iconRs = readFileSync(resolve(ROOT, '控件/src/base/icon.rs'), 'utf8');
const mediaIconRs = readFileSync(resolve(ROOT, '控件/src/widgets/media_icons.rs'), 'utf8');

function parseColor(raw) {
  if (typeof raw === 'string' && raw.startsWith('#')) {
    const h = raw.slice(1);
    const full = h.length === 3 ? h.split('').map((c) => c + c).join('') : h;
    const r = parseInt(full.slice(0, 2), 16);
    const g = parseInt(full.slice(2, 4), 16);
    const b = parseInt(full.slice(4, 6), 16);
    const a = full.length === 8 ? parseInt(full.slice(6, 8), 16) / 255 : 1;
    return [r, g, b, Number(a.toFixed(4))];
  }
  const m = String(raw).match(/^rgba\(\s*(\d+)\s*,\s*(\d+)\s*,\s*(\d+)\s*,\s*([0-9.]+)\s*\)$/);
  if (m) {
    return [Number(m[1]), Number(m[2]), Number(m[3]), Number(m[4])];
  }
  throw new Error(`Unsupported color literal in spec/design-tokens.json: ${raw}`);
}

function parseIcons(src) {
  const consts = [];
  const constRe = /pub const ([A-Z0-9_]+): Self = Self\("([^"]+)"\);/g;
  let m;
  while ((m = constRe.exec(src))) {
    consts.push({ constName: m[1], key: m[2] });
  }
  const paths = new Map();
  const pathRe = /"([^"]+)"\s*=>\s*(?:\{\s*)?r#"(.*?)"#(?:\s*\})?,?/gs;
  while ((m = pathRe.exec(src))) {
    paths.set(m[1], m[2]);
  }
  return consts.map((c) => {
    const path = paths.get(c.key);
    if (path === undefined) {
      throw new Error(`Missing SVG path for icon ${c.key}`);
    }
    return { ...c, path };
  });
}

function parseMediaIcons(src) {
  const out = [];
  const re = /pub const ([A-Z0-9_]+): IconName = IconName::custom\(\s*r#"(.*?)"#,\s*\);/gs;
  let m;
  while ((m = re.exec(src))) {
    const key = 'media-' + m[1].toLowerCase().replace(/_/g, '-');
    out.push({ constName: m[1], key, path: m[2] });
  }
  return out;
}

const icons = parseIcons(iconRs);
const mediaIcons = parseMediaIcons(mediaIconRs);
const SURFACES = ['chrome', 'panel', 'capsule', 'dock', 'menu', 'toast', 'sheet', 'thumb'];
const surfaceDefaults = Object.fromEntries(SURFACES.map((id) => [id, schema.glassSurfaceDefaults(id)]));

function camelCase(snakeOrKebab) {
  const parts = snakeOrKebab.toLowerCase().split(/[-_]/);
  return parts
    .map((p, idx) => (idx === 0 ? p : p.charAt(0).toUpperCase() + p.slice(1)))
    .join('');
}

function swiftIdentifier(constName) {
  const raw = camelCase(constName);
  const reserved = new Set(['repeat', 'default', 'switch', 'case', 'in', 'class', 'struct', 'enum']);
  return reserved.has(raw) ? `\`${raw}\`` : raw;
}

function escapeString(s) {
  return s.replace(/\\/g, '\\\\').replace(/"/g, '\\"');
}

function rgbaRustTuple(raw) {
  const [r, g, b, a] = parseColor(raw);
  return `Rgba::new(${r}, ${g}, ${b}, ${a.toFixed(4)})`;
}

function colorPalletRust(name, p) {
  return `pub const ${name}: ColorTokens = ColorTokens {
    glass_rgb: Rgb::new(${p.glassRgb[0]}, ${p.glassRgb[1]}, ${p.glassRgb[2]}),
    scrim: ${rgbaRustTuple(p.scrim)},
    surface_window: ${rgbaRustTuple(p.surfaceWindow)},
    surface_content: ${rgbaRustTuple(p.surfaceContent)},
    surface_elevated: ${rgbaRustTuple(p.surfaceElevated)},
    surface_sunken: ${rgbaRustTuple(p.surfaceSunken)},
    surface_card: ${rgbaRustTuple(p.surfaceCard)},
    surface_card_hover: ${rgbaRustTuple(p.surfaceCardHover)},
    surface_well: ${rgbaRustTuple(p.surfaceWell)},
    surface_control: ${rgbaRustTuple(p.surfaceControl)},
    surface_control_hover: ${rgbaRustTuple(p.surfaceControlHover)},
    surface_control_active: ${rgbaRustTuple(p.surfaceControlActive)},
    surface_control_solid: ${rgbaRustTuple(p.surfaceControlSolid)},
    surface_selection: ${rgbaRustTuple(p.surfaceSelection)},
    surface_selection_strong: ${rgbaRustTuple(p.surfaceSelectionStrong)},
    surface_hover: ${rgbaRustTuple(p.surfaceHover)},
    surface_nav_selected: ${rgbaRustTuple(p.surfaceNavSelected)},
    surface_nav_card: ${rgbaRustTuple(p.surfaceNavCard)},
    surface_nav_card_hover: ${rgbaRustTuple(p.surfaceNavCardHover)},
    nav_ring: ${rgbaRustTuple(p.navRing)},
    text_primary: ${rgbaRustTuple(p.textPrimary)},
    text_secondary: ${rgbaRustTuple(p.textSecondary)},
    text_tertiary: ${rgbaRustTuple(p.textTertiary)},
    text_quaternary: ${rgbaRustTuple(p.textQuaternary)},
    text_on_accent: ${rgbaRustTuple(p.textOnAccent)},
    text_glass_1: ${rgbaRustTuple(p.textGlass1)},
    text_glass_2: ${rgbaRustTuple(p.textGlass2)},
    text_glass_3: ${rgbaRustTuple(p.textGlass3)},
    text_glass_4: ${rgbaRustTuple(p.textGlass4)},
    line: ${rgbaRustTuple(p.line)},
    line_soft: ${rgbaRustTuple(p.lineSoft)},
    line_strong: ${rgbaRustTuple(p.lineStrong)},
    line_highlight: ${rgbaRustTuple(p.lineHighlight)},
    accent: ${rgbaRustTuple(p.accent)},
    accent_hover: ${rgbaRustTuple(p.accentHover)},
    accent_soft: ${rgbaRustTuple(p.accentSoft)},
    accent_ring: ${rgbaRustTuple(p.accentRing)},
    danger: ${rgbaRustTuple(p.danger)},
    danger_soft: ${rgbaRustTuple(p.dangerSoft)},
    warning: ${rgbaRustTuple(p.warning)},
    success: ${rgbaRustTuple(p.success)},
};`;
}

function surfaceOpticsRust(id, o) {
  const fnName = id.toUpperCase();
  const bloom = o.bloom ?? o.strokeAlpha;
  return `    pub const ${fnName}: Self = Self {
        band: ${Number(o.band).toFixed(2)},
        amount: ${Number(o.amount).toFixed(2)},
        depth: ${Number(o.depth).toFixed(2)},
        dispersion: ${Number(o.dispersion).toFixed(2)},
        vibrancy: ${Number(o.vibrancy).toFixed(2)},
        coating: ${Number(o.coating).toFixed(2)},
        stroke_half: ${Number(o.strokeHalf).toFixed(2)},
        stroke_feather: ${Number(o.strokeFeather).toFixed(2)},
        stroke_alpha: ${Number(o.strokeAlpha).toFixed(2)},
        bloom: ${Number(bloom).toFixed(2)},
        falloff: ${Number(o.falloff).toFixed(2)},
        light: ${Number(o.light).toFixed(2)},
        blur_k: ${Number(o.blurK).toFixed(2)},
        sheen: ${Number(o.sheen).toFixed(2)},
        sheen_depth: ${Number(o.sheenDepth).toFixed(2)},
        corner_gap: ${Number(o.cornerGap).toFixed(2)},
        dark_width: ${Number(o.darkWidth).toFixed(2)},
        dark_alpha: ${Number(o.darkAlpha).toFixed(2)},
        hl_bottom: ${Number(o.hlBottom).toFixed(2)},
        corner_k: ${Number(o.cornerK).toFixed(2)},
    };`;
}

// 1. Emit crates/glass-core/src/generated_tokens.rs
const rustOut = `// Generated by scripts/build-tokens.mjs from spec/design-tokens.json + scripts/glass/glass-schema.js + icon.rs.
// Do not edit manually.

use crate::theme::{Rgb, Rgba};
use crate::tokens::{ColorTokens, GlassOptics, GlassTierSpec, MetricsTokens, MotionTokens, RadiusScale, SpacingTokens, TypographyTokens};

pub const DESIGN_SYSTEM_VERSION: &str = "${spec.version}";
pub const DEFAULT_ACCENT_HEX: &str = "${spec.colors.accentDefault}";

${colorPalletRust('LIGHT_COLORS', spec.colors.light)}

${colorPalletRust('DARK_COLORS', spec.colors.dark)}

pub const SPACING: SpacingTokens = SpacingTokens {
    s1: ${spec.spacing.s1}.0,
    s2: ${spec.spacing.s2}.0,
    s3: ${spec.spacing.s3}.0,
    s4: ${spec.spacing.s4}.0,
    s5: ${spec.spacing.s5}.0,
    s6: ${spec.spacing.s6}.0,
    s7: ${spec.spacing.s7}.0,
    s8: ${spec.spacing.s8}.0,
    s9: ${spec.spacing.s9}.0,
    s10: ${spec.spacing.s10}.0,
    s11: ${spec.spacing.s11}.0,
};

pub const RADII_SMOOTH: RadiusScale = RadiusScale {
    xs: ${spec.radii.smooth.xs}.0,
    sm: ${spec.radii.smooth.sm}.0,
    md: ${spec.radii.smooth.md}.0,
    lg: ${spec.radii.smooth.lg}.0,
    xl: ${spec.radii.smooth.xl}.0,
    window: ${spec.radii.smooth.window}.0,
    pill: ${spec.radii.smooth.pill}.0,
    corner_k: ${spec.radii.smooth.cornerK},
};

pub const RADII_ROUND: RadiusScale = RadiusScale {
    xs: ${spec.radii.round.xs}.0,
    sm: ${spec.radii.round.sm}.0,
    md: ${spec.radii.round.md}.0,
    lg: ${spec.radii.round.lg}.0,
    xl: ${spec.radii.round.xl}.0,
    window: ${spec.radii.round.window}.0,
    pill: ${spec.radii.round.pill}.0,
    corner_k: ${spec.radii.round.cornerK.toFixed(1)},
};

pub const TYPOGRAPHY: TypographyTokens = TypographyTokens {
    fs_11: ${spec.typography.sizes.fs11}.0,
    fs_12: ${spec.typography.sizes.fs12}.0,
    fs_13: ${spec.typography.sizes.fs13}.0,
    fs_15: ${spec.typography.sizes.fs15}.0,
    fs_17: ${spec.typography.sizes.fs17}.0,
    fs_22: ${spec.typography.sizes.fs22}.0,
    fs_28: ${spec.typography.sizes.fs28}.0,
    fs_34: ${spec.typography.sizes.fs34}.0,
    lh_tight: ${spec.typography.lineHeights.tight},
    lh_snug: ${spec.typography.lineHeights.snug},
    lh_base: ${spec.typography.lineHeights.base},
    tracking_display: ${spec.typography.trackingEm.display},
    tracking_title: ${spec.typography.trackingEm.title},
    tracking_body: ${spec.typography.trackingEm.body},
    tracking_caption: ${spec.typography.trackingEm.caption},
    tracking_section: ${spec.typography.trackingEm.section},
};

pub const METRICS: MetricsTokens = MetricsTokens {
    toolbar_height: ${spec.metrics.toolbarHeight}.0,
    capsule_height: ${spec.metrics.capsuleHeight}.0,
    control_height_sm: ${spec.metrics.controlHeightSm}.0,
    control_height_md: ${spec.metrics.controlHeightMd}.0,
    control_height_lg: ${spec.metrics.controlHeightLg}.0,
    row_height: ${spec.metrics.rowHeight}.0,
    grid_gap: ${spec.metrics.gridGap}.0,
    nav_width: ${spec.metrics.navWidth}.0,
    nav_width_min: ${spec.metrics.navWidthMin}.0,
    nav_width_max: ${spec.metrics.navWidthMax}.0,
    dock_button_size: ${spec.metrics.dockButtonSize}.0,
    dock_gap: ${spec.metrics.dockGap}.0,
    dock_padding: ${spec.metrics.dockPadding}.0,
    dock_inset: ${spec.metrics.dockInset}.0,
    icon_stroke_width: ${Number(spec.metrics.iconStrokeWidth).toFixed(1)},
    icon_viewbox: ${spec.metrics.iconViewBox},
    android_min_touch_target: ${spec.metrics.androidMinTouchTarget}.0,
};

pub const MOTION: MotionTokens = MotionTokens {
    dur_1_ms: ${spec.motion.dur1Ms},
    dur_2_ms: ${spec.motion.dur2Ms},
    dur_3_ms: ${spec.motion.dur3Ms},
    nav_dur_ms: ${spec.motion.navDurMs},
    exit_ms: ${spec.motion.exitMs},
    toast_stay_ms: ${spec.motion.toastStayMs},
    toast_exit_ms: ${spec.motion.toastExitMs},
    lyric_spring_stiffness: ${spec.motion.lyricSpringStiffness.toFixed(1)},
    lyric_spring_damping: ${spec.motion.lyricSpringDamping.toFixed(1)},
};

impl GlassOptics {
    pub const DEFAULTS: Self = Self {
        band: ${Number(schema.GLASS_OPTICS_DEFAULTS.band).toFixed(2)},
        amount: ${Number(schema.GLASS_OPTICS_DEFAULTS.amount).toFixed(2)},
        depth: ${Number(schema.GLASS_OPTICS_DEFAULTS.depth).toFixed(2)},
        dispersion: ${Number(schema.GLASS_OPTICS_DEFAULTS.dispersion).toFixed(2)},
        vibrancy: ${Number(schema.GLASS_OPTICS_DEFAULTS.vibrancy).toFixed(2)},
        coating: ${Number(schema.GLASS_OPTICS_DEFAULTS.coating).toFixed(2)},
        stroke_half: ${Number(schema.GLASS_OPTICS_DEFAULTS.strokeHalf).toFixed(2)},
        stroke_feather: ${Number(schema.GLASS_OPTICS_DEFAULTS.strokeFeather).toFixed(2)},
        stroke_alpha: ${Number(schema.GLASS_OPTICS_DEFAULTS.strokeAlpha).toFixed(2)},
        bloom: ${Number(schema.GLASS_OPTICS_DEFAULTS.strokeAlpha).toFixed(2)},
        falloff: ${Number(schema.GLASS_OPTICS_DEFAULTS.falloff).toFixed(2)},
        light: ${Number(schema.GLASS_OPTICS_DEFAULTS.light).toFixed(2)},
        blur_k: ${Number(schema.GLASS_OPTICS_DEFAULTS.blurK).toFixed(2)},
        sheen: ${Number(schema.GLASS_OPTICS_DEFAULTS.sheen).toFixed(2)},
        sheen_depth: ${Number(schema.GLASS_OPTICS_DEFAULTS.sheenDepth).toFixed(2)},
        corner_gap: ${Number(schema.GLASS_OPTICS_DEFAULTS.cornerGap).toFixed(2)},
        dark_width: ${Number(schema.GLASS_OPTICS_DEFAULTS.darkWidth).toFixed(2)},
        dark_alpha: ${Number(schema.GLASS_OPTICS_DEFAULTS.darkAlpha).toFixed(2)},
        hl_bottom: ${Number(schema.GLASS_OPTICS_DEFAULTS.hlBottom).toFixed(2)},
        corner_k: ${Number(schema.GLASS_OPTICS_DEFAULTS.cornerK).toFixed(2)},
    };

${SURFACES.map((id) => surfaceOpticsRust(id, surfaceDefaults[id])).join('\n\n')}
}

pub const TIER_SPECS: &[(&str, GlassTierSpec)] = &[
${SURFACES.map((id) => {
  const t = spec.glass.tiers[id];
  return `    ("${id}", GlassTierSpec { level: ${t.level}, light_alpha: ${t.lightAlpha.toFixed(2)}, dark_alpha: ${t.darkAlpha.toFixed(2)}, blur: ${t.blur.toFixed(1)}, saturate: ${t.saturate.toFixed(2)} }),`;
}).join('\n')}
];

pub const ICON_COUNT: usize = ${icons.length};

pub const BUILTIN_ICONS: &[(&str, &str)] = &[
${icons.map((i) => `    ("${i.key}", r#"${i.path}"#),`).join('\n')}
];

pub const MEDIA_ICONS: &[(&str, &str)] = &[
${mediaIcons.map((i) => `    ("${i.key}", r#"${i.path}"#),`).join('\n')}
];

pub mod icon_keys {
${icons.map((i) => `    pub const ${i.constName}: &str = "${i.key}";`).join('\n')}
}

pub mod media_icon_keys {
${mediaIcons.map((i) => `    pub const ${i.constName}: &str = "${i.key}";`).join('\n')}
}
`;

mkdirSync(resolve(ROOT, 'crates/glass-core/src'), { recursive: true });
writeFileSync(resolve(ROOT, 'crates/glass-core/src/generated_tokens.rs'), rustOut, 'utf8');

// 2. Emit macos/Sources/GlassDesign/Tokens/GeneratedTokens.swift
const swiftOut = `// Generated by scripts/build-tokens.mjs from spec/design-tokens.json + icon.rs.
// Do not edit manually.

import CoreGraphics
import Foundation

public enum GlassGeneratedTokens {
    public static let version = "${spec.version}"
    public static let defaultAccentHex = "${spec.colors.accentDefault}"

    public enum Spacing {
        public static let s1: CGFloat = ${spec.spacing.s1}
        public static let s2: CGFloat = ${spec.spacing.s2}
        public static let s3: CGFloat = ${spec.spacing.s3}
        public static let s4: CGFloat = ${spec.spacing.s4}
        public static let s5: CGFloat = ${spec.spacing.s5}
        public static let s6: CGFloat = ${spec.spacing.s6}
        public static let s7: CGFloat = ${spec.spacing.s7}
        public static let s8: CGFloat = ${spec.spacing.s8}
        public static let s9: CGFloat = ${spec.spacing.s9}
        public static let s10: CGFloat = ${spec.spacing.s10}
        public static let s11: CGFloat = ${spec.spacing.s11}
    }

    public enum Radii {
        public static let xs: CGFloat = ${spec.radii.smooth.xs}
        public static let sm: CGFloat = ${spec.radii.smooth.sm}
        public static let md: CGFloat = ${spec.radii.smooth.md}
        public static let lg: CGFloat = ${spec.radii.smooth.lg}
        public static let xl: CGFloat = ${spec.radii.smooth.xl}
        public static let window: CGFloat = ${spec.radii.smooth.window}
        public static let pill: CGFloat = ${spec.radii.smooth.pill}
        public static let cornerK: Double = ${spec.radii.smooth.cornerK}
    }

    public enum Metrics {
        public static let toolbarHeight: CGFloat = ${spec.metrics.toolbarHeight}
        public static let capsuleHeight: CGFloat = ${spec.metrics.capsuleHeight}
        public static let controlHeightSm: CGFloat = ${spec.metrics.controlHeightSm}
        public static let controlHeightMd: CGFloat = ${spec.metrics.controlHeightMd}
        public static let controlHeightLg: CGFloat = ${spec.metrics.controlHeightLg}
        public static let rowHeight: CGFloat = ${spec.metrics.rowHeight}
        public static let gridGap: CGFloat = ${spec.metrics.gridGap}
        public static let navWidth: CGFloat = ${spec.metrics.navWidth}
        public static let navWidthMin: CGFloat = ${spec.metrics.navWidthMin}
        public static let navWidthMax: CGFloat = ${spec.metrics.navWidthMax}
        public static let dockButtonSize: CGFloat = ${spec.metrics.dockButtonSize}
        public static let iconStrokeWidth: CGFloat = ${Number(spec.metrics.iconStrokeWidth).toFixed(1)}
    }

    public enum Motion {
        public static let dur1Seconds: Double = ${(spec.motion.dur1Ms / 1000).toFixed(3)}
        public static let dur2Seconds: Double = ${(spec.motion.dur2Ms / 1000).toFixed(3)}
        public static let dur3Seconds: Double = ${(spec.motion.dur3Ms / 1000).toFixed(3)}
        public static let navDurSeconds: Double = ${(spec.motion.navDurMs / 1000).toFixed(3)}
        public static let exitSeconds: Double = ${(spec.motion.exitMs / 1000).toFixed(3)}
        public static let toastStaySeconds: Double = ${(spec.motion.toastStayMs / 1000).toFixed(3)}
    }

    public enum IconKey {
${icons.map((i) => `        public static let ${swiftIdentifier(i.constName)} = "${i.key}"`).join('\n')}
    }

    public enum MediaIconKey {
${mediaIcons.map((i) => `        public static let ${swiftIdentifier(i.constName)} = "${i.key}"`).join('\n')}
    }
}
`;

mkdirSync(resolve(ROOT, 'macos/Sources/GlassDesign/Tokens'), { recursive: true });
writeFileSync(resolve(ROOT, 'macos/Sources/GlassDesign/Tokens/GeneratedTokens.swift'), swiftOut, 'utf8');

// 3. Emit android/glass-design/src/main/kotlin/com/glassdesign/tokens/GeneratedTokens.kt
const ktOut = `// Generated by scripts/build-tokens.mjs from spec/design-tokens.json + icon.rs.
// Do not edit manually.

package com.glassdesign.tokens

import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

object GlassGeneratedTokens {
    const val VERSION = "${spec.version}"
    const val DEFAULT_ACCENT_HEX = "${spec.colors.accentDefault}"

    object Spacing {
        val s1 = ${spec.spacing.s1}.dp
        val s2 = ${spec.spacing.s2}.dp
        val s3 = ${spec.spacing.s3}.dp
        val s4 = ${spec.spacing.s4}.dp
        val s5 = ${spec.spacing.s5}.dp
        val s6 = ${spec.spacing.s6}.dp
        val s7 = ${spec.spacing.s7}.dp
        val s8 = ${spec.spacing.s8}.dp
        val s9 = ${spec.spacing.s9}.dp
        val s10 = ${spec.spacing.s10}.dp
        val s11 = ${spec.spacing.s11}.dp
    }

    object Radii {
        val xs = ${spec.radii.smooth.xs}.dp
        val sm = ${spec.radii.smooth.sm}.dp
        val md = ${spec.radii.smooth.md}.dp
        val lg = ${spec.radii.smooth.lg}.dp
        val xl = ${spec.radii.smooth.xl}.dp
        val window = ${spec.radii.smooth.window}.dp
        val pill = ${spec.radii.smooth.pill}.dp
        const val CORNER_K = ${spec.radii.smooth.cornerK}f
    }

    object Typography {
        val fs11 = ${spec.typography.sizes.fs11}.sp
        val fs12 = ${spec.typography.sizes.fs12}.sp
        val fs13 = ${spec.typography.sizes.fs13}.sp
        val fs15 = ${spec.typography.sizes.fs15}.sp
        val fs17 = ${spec.typography.sizes.fs17}.sp
        val fs22 = ${spec.typography.sizes.fs22}.sp
        val fs28 = ${spec.typography.sizes.fs28}.sp
        val fs34 = ${spec.typography.sizes.fs34}.sp
    }

    object Metrics {
        val toolbarHeight = ${spec.metrics.toolbarHeight}.dp
        val capsuleHeight = ${spec.metrics.capsuleHeight}.dp
        val controlHeightSm = ${spec.metrics.controlHeightSm}.dp
        val controlHeightMd = ${spec.metrics.controlHeightMd}.dp
        val controlHeightLg = ${spec.metrics.controlHeightLg}.dp
        val rowHeight = ${spec.metrics.rowHeight}.dp
        val gridGap = ${spec.metrics.gridGap}.dp
        val navWidth = ${spec.metrics.navWidth}.dp
        val dockButtonSize = ${spec.metrics.dockButtonSize}.dp
        val minTouchTarget = ${spec.metrics.androidMinTouchTarget}.dp
        const val ICON_STROKE_WIDTH = ${Number(spec.metrics.iconStrokeWidth).toFixed(1)}f
    }

    object Motion {
        const val DUR_1_MS = ${spec.motion.dur1Ms}
        const val DUR_2_MS = ${spec.motion.dur2Ms}
        const val DUR_3_MS = ${spec.motion.dur3Ms}
        const val NAV_DUR_MS = ${spec.motion.navDurMs}
        const val EXIT_MS = ${spec.motion.exitMs}
        const val TOAST_STAY_MS = ${spec.motion.toastStayMs}L
        const val TOAST_EXIT_MS = ${spec.motion.toastExitMs}L
    }

    object IconKey {
${icons.map((i) => `        const val ${i.constName} = "${escapeString(i.key)}"`).join('\n')}
    }

    object MediaIconKey {
${mediaIcons.map((i) => `        const val ${i.constName} = "${escapeString(i.key)}"`).join('\n')}
    }
}
`;

mkdirSync(resolve(ROOT, 'android/glass-design/src/main/kotlin/com/glassdesign/tokens'), { recursive: true });
writeFileSync(resolve(ROOT, 'android/glass-design/src/main/kotlin/com/glassdesign/tokens/GeneratedTokens.kt'), ktOut, 'utf8');

console.log(`build-tokens: synced ${icons.length} icons, ${SURFACES.length} glass surfaces, and design tokens v${spec.version}`);
