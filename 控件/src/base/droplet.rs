//! 四段内切圆弧水滴曲线唯一几何源 `droplet_spec`、精确 SDF 与实时逐像素镜片贴图生成。
//!
//! 同源契约：`droplet_clip_value`（CSS SVG path）与 `droplet_sdf`（镜片位移/高光/两侧压暗贴图）
//! 都读取同一个 `droplet_spec(w, h)`，从代码结构上保证 CSS 轮廓与 SDF 零等值线永不漂移。
//! 运行时贴图按元素真实整数像素盒 `(pw, ph)` 逐像素用精确 SDF 现算（绝不拉伸模板 PNG）。

use std::f64::consts::PI;

use leptos::prelude::*;

/* ==========================================================================
   1. 纯 Rust 几何与 SDF（无 DOM 依赖，可在 host target 单测）
   ========================================================================== */

const TAU: f64 = 2.0 * PI;

#[derive(Clone, Copy, Debug, PartialEq)]
pub struct DropletArc {
    pub cx: f64,
    pub cy: f64,
    pub rad: f64,
    pub a0: f64,
    pub a1: f64,
}

impl DropletArc {
    pub fn point_at(&self, ang: f64) -> (f64, f64) {
        (self.cx + self.rad * ang.cos(), self.cy + self.rad * ang.sin())
    }
    pub fn start(&self) -> (f64, f64) {
        self.point_at(self.a0)
    }
    pub fn end(&self) -> (f64, f64) {
        self.point_at(self.a1)
    }
    fn angle_in_span(&self, mut ang: f64) -> bool {
        while ang < self.a0 {
            ang += TAU;
        }
        while ang >= self.a0 + TAU {
            ang -= TAU;
        }
        ang <= self.a1
    }
}

#[derive(Clone, Debug)]
pub struct DropletSpec {
    pub w: f64,
    pub h: f64,
    pub horizontal: bool,
    pub circle: bool,
    pub a: f64,
    pub b: f64,
    pub delta: f64,
    pub p: f64,
    pub r: f64,
    pub d: f64,
    pub radius_side: f64,
    /// 元素左上角坐标系圆弧列表：非圆按 top/right/bottom/left 顺序 4 段；精确圆为 1 段全圆。
    pub arcs: Vec<DropletArc>,
}

/// 唯一四弧水滴参数与圆弧几何源（与 SVG `A` 路径严格同源）。
pub fn droplet_spec(w: f64, h: f64) -> DropletSpec {
    let w = w.max(1.0);
    let h = h.max(1.0);
    let horizontal = w >= h;
    let (l, s) = if horizontal { (w, h) } else { (h, w) };
    let a = l / 2.0;
    let b = s / 2.0;
    let delta = a - b;
    if delta <= 1e-6 {
        return DropletSpec {
            w,
            h,
            horizontal,
            circle: true,
            a,
            b,
            delta,
            p: 0.0,
            r: b,
            d: 0.0,
            radius_side: b,
            arcs: vec![DropletArc { cx: w / 2.0, cy: h / 2.0, rad: b, a0: -PI, a1: PI }],
        };
    }
    let p = 0.06 * b * (delta / (0.32 * b)).tanh();
    if p <= 1e-12 {
        return DropletSpec {
            w,
            h,
            horizontal,
            circle: true,
            a,
            b,
            delta,
            p,
            r: b,
            d: 0.0,
            radius_side: b,
            arcs: vec![DropletArc { cx: w / 2.0, cy: h / 2.0, rad: b, a0: -PI, a1: PI }],
        };
    }
    let r = b - p;
    let d = a - r;
    let radius_side = b + delta + (delta * delta) / (2.0 * p);
    let sin_a = (d / (radius_side - r)).clamp(-1.0, 1.0);
    let cos_a = (1.0 - sin_a * sin_a).max(0.0).sqrt();
    let tx = d + r * sin_a;
    let ty = -r * cos_a;

    // 主坐标系（长轴水平、中心原点）圆心与切点
    let o_top = (0.0, radius_side - b);
    let o_right = (d, 0.0);
    let o_bot = (0.0, b - radius_side);
    let o_left = (-d, 0.0);
    let t_tl = (-tx, ty);
    let t_tr = (tx, ty);
    let t_br = (tx, -ty);
    let t_bl = (-tx, -ty);

    let to_local = |pt: (f64, f64)| -> (f64, f64) {
        if horizontal {
            (pt.0 + w / 2.0, pt.1 + h / 2.0)
        } else {
            // 竖向胶囊：主坐标 (x,y) 旋转 90° 为 (-y,x) 再平移到元素左上角坐标，sweep 仍为正
            (-pt.1 + w / 2.0, pt.0 + h / 2.0)
        }
    };

    let make_arc = |oc: (f64, f64), rad: f64, q0: (f64, f64), q1: (f64, f64)| -> DropletArc {
        let c = to_local(oc);
        let s0 = to_local(q0);
        let s1 = to_local(q1);
        let a0 = (s0.1 - c.1).atan2(s0.0 - c.0);
        let mut a1 = (s1.1 - c.1).atan2(s1.0 - c.0);
        while a1 <= a0 {
            a1 += TAU;
        }
        DropletArc { cx: c.0, cy: c.1, rad, a0, a1 }
    };

    let arcs = vec![
        make_arc(o_top, radius_side, t_tl, t_tr),
        make_arc(o_right, r, t_tr, t_br),
        make_arc(o_bot, radius_side, t_br, t_bl),
        make_arc(o_left, r, t_bl, t_tl),
    ];

    DropletSpec { w, h, horizontal, circle: false, a, b, delta, p, r, d, radius_side, arcs }
}

/// 精确有向距离（外正内负，单位 CSS px）与单位外法线。
/// 外法线统一取 `Q` 所属圆的圆心指向 Q 的方向 `(Q - O_arc)/rad`（四弧内切构成严格凸曲线，该方向即外法线）。
pub fn droplet_sdf(spec: &DropletSpec, px: f64, py: f64) -> (f64, f64, f64) {
    if spec.circle {
        let arc = &spec.arcs[0];
        let dx = px - arc.cx;
        let dy = py - arc.cy;
        let dist = (dx * dx + dy * dy).sqrt();
        if dist <= 1e-12 {
            return (-arc.rad, 0.0, -1.0);
        }
        return (dist - arc.rad, dx / dist, dy / dist);
    }

    let mut best_d2 = f64::INFINITY;
    let mut qx = 0.0;
    let mut qy = 0.0;
    let mut ocx = 0.0;
    let mut ocy = 0.0;
    let mut rad = 1.0;

    for arc in &spec.arcs {
        let dx = px - arc.cx;
        let dy = py - arc.cy;
        let (cxp, cyp) = if arc.angle_in_span(dy.atan2(dx)) {
            let ang = dy.atan2(dx);
            arc.point_at(ang)
        } else {
            let e0 = arc.start();
            let e1 = arc.end();
            let d0 = (px - e0.0).powi(2) + (py - e0.1).powi(2);
            let d1 = (px - e1.0).powi(2) + (py - e1.1).powi(2);
            if d0 <= d1 {
                e0
            } else {
                e1
            }
        };
        let d2 = (px - cxp).powi(2) + (py - cyp).powi(2);
        if d2 < best_d2 {
            best_d2 = d2;
            qx = cxp;
            qy = cyp;
            ocx = arc.cx;
            ocy = arc.cy;
            rad = arc.rad;
        }
    }

    let dist = best_d2.sqrt();
    let nx = (qx - ocx) / rad;
    let ny = (qy - ocy) / rad;
    let inside = (px - qx) * nx + (py - qy) * ny <= 0.0;
    (if inside { -dist } else { dist }, nx, ny)
}

/// 精确圆角矩形 SDF（外正内负）与单位外法线，中心在 `(w/2, h/2)`。
pub fn rounded_rect_sdf(w: f64, h: f64, rad: f64, px: f64, py: f64) -> (f64, f64, f64) {
    let hw = w / 2.0;
    let hh = h / 2.0;
    let r = rad.clamp(0.0, hw.min(hh));
    let lx = px - hw;
    let ly = py - hh;
    let qx = lx.abs() - (hw - r);
    let qy = ly.abs() - (hh - r);
    let ox = qx.max(0.0);
    let oy = qy.max(0.0);
    let sd = (ox * ox + oy * oy).sqrt() + qx.max(qy).min(0.0) - r;

    let (nx, ny) = if qx > 0.0 && qy > 0.0 {
        let len = (qx * qx + qy * qy).sqrt().max(1e-12);
        (lx.signum() * qx / len, ly.signum() * qy / len)
    } else if qx > qy {
        (lx.signum(), 0.0)
    } else {
        (0.0, ly.signum())
    };
    (sd, nx, ny)
}

fn fmt_num(v: f64) -> String {
    // 6 位小数保证 path 解析坐标与 spec 圆弧切点误差 ≤5e-7（<1e-6）
    let rounded = (v * 1_000_000.0).round() / 1_000_000.0;
    if rounded == 0.0 {
        return "0".to_string();
    }
    format!("{rounded}")
}

/// CSS `clip-path` 值：由 `droplet_spec` 的圆弧起止点直接生成；1:1 为精确 `circle`。
pub fn droplet_clip_value(w: f64, h: f64) -> String {
    if !(w > 0.0 && h > 0.0 && w.is_finite() && h.is_finite()) {
        return "inset(0 round var(--r-pill))".to_string();
    }
    let spec = droplet_spec(w, h);
    if spec.circle {
        return "circle(50% at 50% 50%)".to_string();
    }
    let a = &spec.arcs;
    let (x0, y0) = a[0].start();
    let (x1, y1) = a[0].end();
    let (x2, y2) = a[1].end();
    let (x3, y3) = a[2].end();
    let (x4, y4) = a[3].end();
    format!(
        "path('M {} {} A {} {} 0 0 1 {} {} A {} {} 0 0 1 {} {} A {} {} 0 0 1 {} {} A {} {} 0 0 1 {} {} Z')",
        fmt_num(x0),
        fmt_num(y0),
        fmt_num(a[0].rad),
        fmt_num(a[0].rad),
        fmt_num(x1),
        fmt_num(y1),
        fmt_num(a[1].rad),
        fmt_num(a[1].rad),
        fmt_num(x2),
        fmt_num(y2),
        fmt_num(a[2].rad),
        fmt_num(a[2].rad),
        fmt_num(x3),
        fmt_num(y3),
        fmt_num(a[3].rad),
        fmt_num(a[3].rad),
        fmt_num(x4),
        fmt_num(y4),
    )
}

/* ==========================================================================
   2. 纯 Rust DeskCanvas 原版镜片贴图（严格照抄 LiquidGlassPass.cs CPU 参考常数与公式）
   ========================================================================== */

pub(crate) struct DeskMaps {
    pub dmap: Vec<u8>,
    pub key_map: Vec<u8>,
    pub hl_map: Vec<u8>,
    pub rim_map: Vec<u8>,
    pub cov_map: Vec<u8>,
    pub scale_in: f64,
}

#[inline]
fn clamp01(v: f64) -> f64 {
    v.clamp(0.0, 1.0)
}

#[inline]
fn sstep(e0: f64, e1: f64, x: f64) -> f64 {
    if e1 <= e0 {
        return if x >= e1 { 1.0 } else { 0.0 };
    }
    let t = clamp01((x - e0) / (e1 - e0));
    t * t * (3.0 - 2.0 * t)
}

#[inline]
fn highlight_bias(coverage: f64, bias: f64) -> f64 {
    coverage / (1.0 + bias * (1.0 - coverage)).max(0.000001)
}

#[inline]
fn highlight_strip(depth: f64, height: f64, curvature: f64, aa: f64) -> f64 {
    let u = clamp01(depth / height.max(0.000001));
    let profile = (1.0 - curvature) + curvature * (1.0 - u) * (1.0 - u);
    profile * clamp01(depth / aa + 0.5) * clamp01((height - depth) / aa + 0.5)
}

/// 原版 StrokeKeyFill（LiquidGlassPass.cs:499-507）
fn stroke_key_fill_exact(flipped_x: f64, nx: f64, ny: f64, density: f64, threshold: f64, arc_spread: f64) -> f64 {
    let aa = (nx.abs() + ny.abs()).max(0.0001);
    let coverage = clamp01(0.5 - flipped_x / aa);
    let height = 0.5333333333333333 * density;
    let strip = (1.0 - coverage) * clamp01((height - flipped_x) / aa + 0.5);
    let key = strip * sstep(threshold, 1.0, nx);
    let fill = strip * sstep(threshold, 1.0, -nx);
    highlight_bias(key, arc_spread) + highlight_bias(fill, arc_spread)
}

/// 原版 CasdfHighlightCoverage（LiquidGlassPass.cs:510-527，原参数 H=2/12、bias=11.333 原封不动）
fn casdf_highlight_coverage(sd_raw: f64, nx: f64, ny: f64) -> f64 {
    let height = 1.0_f64;
    let depth = -sd_raw;
    if depth < -5.0 * height {
        return 0.0;
    }
    let aa = (nx.abs() + ny.abs()).max(0.0001);
    let alignment = -ny; // angle = 0 -> nx*sin0 - ny*cos0 = -ny
    let direct = highlight_strip(depth, height * 2.0, 0.75, aa);
    let diffuse = highlight_strip(depth, height * 12.0, 1.0, aa);
    let spread = 0.17364817766693033_f64;
    let diffuse_spread = 0.6156614753256583_f64;
    let key = direct * sstep(spread, 1.0, alignment);
    let fill = direct * sstep(spread, 1.0, -alignment);
    let diffuse_key = diffuse * sstep(diffuse_spread, 1.0, alignment);
    let diffuse_fill = diffuse * sstep(diffuse_spread, 1.0, -alignment);
    (key + fill + highlight_bias(diffuse_key, 11.333333333333334) + highlight_bias(diffuse_fill, 11.333333333333334))
        .clamp(0.0, 1.7 * 0.3)
}

pub(crate) fn compute_desk_maps(kind: &str, pw: usize, ph: usize, radius_px: f64, dark: bool) -> DeskMaps {
    let n = pw * ph;
    let mut dmap = vec![128u8; n * 4];
    let mut key_map = vec![0u8; n * 4];
    let mut hl_map = vec![0u8; n * 4];
    let mut rim_map = vec![0u8; n * 4];
    let mut cov_map = vec![0u8; n * 4];

    // 折射强度：默认 1.0，thumb 0.9（原版默认 RefractionStrength=1，LensHeight=1）
    let refraction = if kind == "thumb" { 0.9 } else { 1.0 };
    let inner_h = 12.5;
    let max_inner = 25.0 * refraction;
    let scale_in = 2.0 * max_inner;
    let key_threshold = if dark {
        1.3089969389957472_f64.cos() // DarkLightAngle 75°
    } else {
        1.8500490071139892_f64.cos() // RegularLightAngle 106°
    };
    let spec = if kind == "circle" {
        droplet_spec(pw.min(ph) as f64, pw.min(ph) as f64)
    } else {
        droplet_spec(pw as f64, ph as f64)
    };

    for y in 0..ph {
        for x in 0..pw {
            let px = x as f64 + 0.5;
            let py = y as f64 + 0.5;
            let (sd_raw, nx, ny) = match kind {
                "circle" => {
                    let cx = pw as f64 / 2.0;
                    let cy = ph as f64 / 2.0;
                    let r = (pw.min(ph) as f64) / 2.0;
                    let dx = px - cx;
                    let dy = py - cy;
                    let d = (dx * dx + dy * dy).sqrt().max(1e-12);
                    (d - r, dx / d, dy / d)
                }
                "capsule" | "dock" | "toast" | "thumb" => droplet_sdf(&spec, px, py),
                _ => rounded_rect_sdf(pw as f64, ph as f64, radius_px, px, py),
            };
            let depth = -sd_raw;
            let i = (y * pw + x) * 4;

            // 1) 内透镜位移：与 feDisplacementMap scale=2*max_inner 编码对应已验证向内方向
            let u = clamp01(depth / inner_h);
            let inner_disp = -max_inner * (1.0 - (u * (2.0 - u)).max(0.0).sqrt());
            dmap[i] = (127.5 * (1.0 + nx * inner_disp / max_inner)).round() as u8;
            dmap[i + 1] = (127.5 * (1.0 + ny * inner_disp / max_inner)).round() as u8;
            dmap[i + 2] = 255;
            dmap[i + 3] = 255;

            // 2) 两侧暗弧 StrokeKeyFill（sdRaw >= -1.85 门限）
            let key = if sd_raw >= -1.85 {
                (stroke_key_fill_exact(depth, nx, ny, 1.6, key_threshold, 0.5)).clamp(0.0, 1.0)
            } else {
                0.0
            };
            let kb = (key * 255.0).round() as u8;
            key_map[i] = kb;
            key_map[i + 1] = kb;
            key_map[i + 2] = kb;
            key_map[i + 3] = 255;

            // 3) 顶/底高光 CasdfHighlightCoverage（-sdRaw < 9 门限）
            let spec_mask = if depth < 9.0 { casdf_highlight_coverage(sd_raw, nx, ny) * 1.0 } else { 0.0 };
            let spec_c = spec_mask.clamp(0.0, 1.5);
            let mask_alpha = spec_c.min(1.0);
            let capped = spec_c.min(1.0);
            let rim = (capped * capped * 0.55 + capped.powi(4) * 0.20) * 1.2; // RimScale = 1.2

            hl_map[i] = 255;
            hl_map[i + 1] = 255;
            hl_map[i + 2] = 255;
            hl_map[i + 3] = (mask_alpha * 255.0).round() as u8;

            let rb = (rim.clamp(0.0, 1.0) * 255.0).round() as u8;
            rim_map[i] = rb;
            rim_map[i + 1] = rb;
            rim_map[i + 2] = rb;
            rim_map[i + 3] = 255;

            // 4) coverage（原版 ShapeCoverage）
            let aa = (nx.abs() + ny.abs()).max(0.0001);
            let coverage = clamp01(0.5 - sd_raw / aa);
            cov_map[i] = 255;
            cov_map[i + 1] = 255;
            cov_map[i + 2] = 255;
            cov_map[i + 3] = (coverage * 255.0).round() as u8;
        }
    }

    DeskMaps { dmap, key_map, hl_map, rim_map, cov_map, scale_in }
}

/// 保留公开 hook 入口名：内部统一走全局 lens 控制器（同一 ResizeObserver + MutationObserver）。
pub fn use_droplet_clip(node_ref: NodeRef<leptos::html::Div>) {
    crate::base::svg_lens::use_lens_hook(node_ref);
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn droplet_one_to_one_is_exact_circle() {
        assert_eq!(droplet_clip_value(34.0, 34.0), "circle(50% at 50% 50%)");
        assert_eq!(droplet_clip_value(34.0000004, 34.0), "circle(50% at 50% 50%)");
        let spec = droplet_spec(34.0, 34.0);
        assert!(spec.circle);
    }

    #[test]
    fn droplet_clip_value_and_spec_share_same_tangent_points() {
        for (w, h) in [(90.0, 34.0), (112.0, 34.0), (34.0, 120.0), (56.0, 120.0), (190.0, 34.0)] {
            let spec = droplet_spec(w, h);
            assert!(!spec.circle && spec.arcs.len() == 4);
            let s = droplet_clip_value(w, h);
            assert!(s.starts_with("path('M "));
            assert_eq!(s.matches(" A ").count(), 4);
            assert!(!s.contains('Q'));
            let mut pts = Vec::new();
            let raw: Vec<&str> = s.trim_start_matches("path('M ").trim_end_matches("Z')").split(" A ").collect();
            for (i, seg) in raw.iter().enumerate() {
                let vals: Vec<f64> = seg.split_whitespace().filter_map(|v| v.parse().ok()).collect();
                if i == 0 {
                    assert!(vals.len() >= 2);
                    pts.push((vals[0], vals[1]));
                } else {
                    let n = vals.len();
                    pts.push((vals[n - 2], vals[n - 1]));
                }
            }
            assert_eq!(pts.len(), 5);
            let expected = [
                spec.arcs[0].start(),
                spec.arcs[0].end(),
                spec.arcs[1].end(),
                spec.arcs[2].end(),
                spec.arcs[3].end(),
            ];
            for (p, e) in pts.iter().zip(expected.iter()) {
                assert!((p.0 - e.0).abs() < 1e-6 && (p.1 - e.1).abs() < 1e-6, "mismatch {p:?} vs {e:?}");
            }
        }
    }

    #[test]
    fn circle_sdf_matches_analytic_circle() {
        let spec = droplet_spec(34.0, 34.0);
        for y in -20..=54 {
            for x in -20..=54 {
                let (sd, nx, ny) = droplet_sdf(&spec, x as f64 + 0.5, y as f64 + 0.5);
                let exact = ((x as f64 + 0.5 - 17.0).powi(2) + (y as f64 + 0.5 - 17.0).powi(2)).sqrt() - 17.0;
                assert!((sd - exact).abs() < 1e-6, "circle sd mismatch {sd} vs {exact}");
                assert!((nx.hypot(ny) - 1.0).abs() < 1e-9);
            }
        }
    }

    #[test]
    fn droplet_sdf_sign_symmetry_and_unit_normals() {
        for (w, h) in [(90.0_f64, 34.0_f64), (190.0, 34.0), (56.0, 120.0)] {
            let spec = droplet_spec(w, h);
            for &pt in &[(w * 0.5, h * 0.5), (1.0, h * 0.5), (w - 1.0, h * 0.5), (w * 0.5, -3.0), (w * 0.5, h + 3.0)] {
                let (_sd, nx, ny) = droplet_sdf(&spec, pt.0, pt.1);
                assert!((nx.hypot(ny) - 1.0).abs() < 1e-9, "non unit normal {nx},{ny}");
                // 中心点内部为负、外部远离轮廓点外部为正
            }
            assert!(droplet_sdf(&spec, w * 0.5, h * 0.5).0 < 0.0);
            assert!(droplet_sdf(&spec, w * 0.5, -3.0).0 > 0.0);
            assert!(droplet_sdf(&spec, -3.0, h * 0.5).0 > 0.0);
            for &pt in &[(7.0, 9.0), (23.0, h * 0.4), (w - 11.0, h - 8.0), (-4.0, 5.0)] {
                let mirror_x = droplet_sdf(&spec, w - pt.0, pt.1).0;
                assert!((droplet_sdf(&spec, pt.0, pt.1).0 - mirror_x).abs() < 1e-6, "x symmetry broken");
                let mirror_y = droplet_sdf(&spec, pt.0, h - pt.1).0;
                assert!((droplet_sdf(&spec, pt.0, pt.1).0 - mirror_y).abs() < 1e-6, "y symmetry broken");
            }
        }
    }

    #[test]
    fn two_hundred_arc_points_lie_on_zero_level_of_sdf() {
        for (w, h) in [(120.0_f64, 36.0_f64), (34.0, 100.0), (190.0, 34.0)] {
            let spec = droplet_spec(w, h);
            let mut count = 0;
            for arc in &spec.arcs {
                for i in 0..50 {
                    let t = (i as f64 + 0.5) / 50.0;
                    let (x, y) = arc.point_at(arc.a0 + (arc.a1 - arc.a0) * t);
                    let (sd, _, _) = droplet_sdf(&spec, x, y);
                    assert!(sd.abs() < 1e-6, "point on clip arc has nonzero SDF {sd} at ({x},{y})");
                    count += 1;
                }
            }
            assert_eq!(count, 200);
        }
    }

    #[test]
    fn desk_maps_follow_original_recipe_constants() {
        let m_light = compute_desk_maps("capsule", 110, 34, 17.0, false);
        let m_dark = compute_desk_maps("capsule", 110, 34, 17.0, true);
        // coverage：中心 alpha 255，远外角 alpha 0
        assert_eq!(m_light.cov_map[(17 * 110 + 55) * 4 + 3], 255);
        assert_eq!(m_light.cov_map[3], 0);
        // 两侧贴边 key 非零且 Light/Dark keyThreshold 不同导致 keyMap 不同
        let l_key_edge = m_light.key_map[(17 * 110 + 0) * 4];
        assert!(l_key_edge > 0, "side key should be nonzero at edge, got {l_key_edge}");
        assert_ne!(m_light.key_map, m_dark.key_map, "light/dark keyThreshold must differ");
        // 顶/底高光 mask 在原版上限 0.51 以内
        let max_hl = m_light.hl_map.chunks(4).map(|c| c[3]).max().unwrap();
        assert!(max_hl > 60 && max_hl <= 131, "unexpected original highlight peak {max_hl}");
    }
}
