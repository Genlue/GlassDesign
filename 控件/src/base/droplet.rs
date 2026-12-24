//! SwiftUI 27 胶囊唯一几何源 `droplet_spec`、精确解析 SDF 与 2× HiDPI 实时镜片贴图生成。
//!
//! - 长宽相等（`Δ = 0`）：精确数学纯圆 `circle(50% at 50% 50%)`；
//!   光学环与高光采用 **360° 均衡过渡**，彻底避免左右黑线挤扁产生的“视觉竖椭圆”错觉。
//! - 长宽不等（`Δ > 0`）：**上下长边笔直 + 两端饱满半圆弧（`r = min(w, h) / 2`）**，
//!   端头饱满圆润、零翻折、零鼓包、零方化，且与 CSS `border-radius: 999px` / `path()` 严格同源。

use leptos::prelude::*;

/* ==========================================================================
   1. 纯 Rust 几何与精确解析 SDF（无 DOM 依赖，可在 host target 单测）
   ========================================================================== */

#[derive(Clone, Debug)]
pub struct DropletSpec {
    pub w: f64,
    pub h: f64,
    pub horizontal: bool,
    pub circle: bool,
    /// 半长轴 `max(w,h)/2`
    pub a: f64,
    /// 半短轴 `min(w,h)/2`（端头半圆半径）
    pub b: f64,
    /// 平直段半长 `a - b`（`Δ = 0` 为纯圆）
    pub delta: f64,
    /// 兼容字段：`n = 2.0`（饱满纯圆弧端头）
    pub exponent: f64,
    /// 四分之一圆对应的三次贝塞尔控制点比例 `4/3*(√2-1)`
    pub bezier_k: f64,
}

/// 唯一饱满圆弧胶囊参数源。
pub fn droplet_spec(w: f64, h: f64) -> DropletSpec {
    let w = w.max(1.0);
    let h = h.max(1.0);
    let horizontal = w >= h;
    let (l, s) = if horizontal { (w, h) } else { (h, w) };
    let a = l / 2.0;
    let b = s / 2.0;
    let delta = (a - b).max(0.0);
    DropletSpec {
        w,
        h,
        horizontal,
        circle: delta <= 1e-6,
        a,
        b,
        delta: if delta <= 1e-6 { 0.0 } else { delta },
        exponent: 2.0,
        bezier_k: 4.0 * (2.0_f64.sqrt() - 1.0) / 3.0,
    }
}

/// 精确解析胶囊 / 纯圆有向距离（外正内负，单位 CSS px）与单位外法线。
/// （与 SwiftUI `Capsule(style: .circular)` 完全一致，零近似误差、零迭代开销。）
pub fn droplet_sdf(spec: &DropletSpec, px: f64, py: f64) -> (f64, f64, f64) {
    let lx = px - spec.w / 2.0;
    let ly = py - spec.h / 2.0;
    if spec.circle {
        let dist = lx.hypot(ly);
        if dist <= 1e-12 {
            return (-spec.b, 0.0, -1.0);
        }
        return (dist - spec.b, lx / dist, ly / dist);
    }

    // 转到长轴水平的局部主坐标 `(ux, uy)`
    let (ux, uy) = if spec.horizontal { (lx, ly) } else { (ly, -lx) };
    let cx = ux.clamp(-spec.delta, spec.delta);
    let dx = ux - cx;
    let dy = uy;
    let dist = dx.hypot(dy);
    let (sd, nx_u, ny_u) = if dist <= 1e-12 {
        (-spec.b, 0.0, if uy < 0.0 { -1.0 } else { 1.0 })
    } else {
        (dist - spec.b, dx / dist, dy / dist)
    };
    let (nx, ny) = if spec.horizontal { (nx_u, ny_u) } else { (-ny_u, nx_u) };
    (sd, nx, ny)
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
    let rounded = (v * 1_000_000.0).round() / 1_000_000.0;
    if rounded == 0.0 {
        return "0".to_string();
    }
    format!("{rounded}")
}

/// CSS `clip-path` 值：1:1 为精确 `circle`；长宽不等时为平直长边 + 饱满半圆弧（`A` 命令）。
pub fn droplet_clip_value(w: f64, h: f64) -> String {
    if !(w > 0.0 && h > 0.0 && w.is_finite() && h.is_finite()) {
        return "inset(0 round var(--r-pill))".to_string();
    }
    let spec = droplet_spec(w, h);
    if spec.circle {
        return "circle(50% at 50% 50%)".to_string();
    }
    let b = spec.b;
    let d = spec.delta;
    let to_xy = |ux: f64, uy: f64| -> (f64, f64) {
        if spec.horizontal {
            (ux + spec.w / 2.0, uy + spec.h / 2.0)
        } else {
            (-uy + spec.w / 2.0, ux + spec.h / 2.0)
        }
    };
    let p = |ux: f64, uy: f64| {
        let (x, y) = to_xy(ux, uy);
        format!("{} {}", fmt_num(x), fmt_num(y))
    };
    let r = fmt_num(b);
    // 顺时针：顶平边 → 右饱满半圆弧 → 底平边 → 左饱满半圆弧
    format!(
        "path('M {} L {} A {} {} 0 0 1 {} L {} A {} {} 0 0 1 {} Z')",
        p(-d, -b),
        p(d, -b),
        r, r, p(d, b),
        p(-d, b),
        r, r, p(-d, -b),
    )
}

/* ==========================================================================
   2. 纯 Rust DeskCanvas 原版镜片贴图（严格照抄 LiquidGlassPass.cs CPU 参考常数与公式）
   ========================================================================== */

pub(crate) struct DeskMaps {
    pub dmap: Vec<u8>,
    pub key_map: Vec<u8>,
    pub hl_map: Vec<u8>,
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

/// 按用户实测参考胶囊生成四张精确同源贴图（sRGB 直通，无 difference 畸变）：
/// - `dmap`: 内透镜向内折射位移（12.5px 球面弧）
/// - `key_map`: RGBA 纯黑 1px 外缘描边（Light 侧弧 0.25 / 顶底 0.08；Dark 侧弧 0.78 / 顶底 0.00）
/// - `hl_map`: RGBA 纯白极细顶底高光（Light 内侧 1px 微光；Dark 贴边 1px 锋利亮弧 + 短指数衰减）
/// - `cov_map`: 精确四弧水滴 / 圆角矩形抗锯齿轮廓
#[cfg(test)]
pub(crate) fn compute_desk_maps(kind: &str, pw: usize, ph: usize, radius_px: f64, dark: bool) -> DeskMaps {
    compute_desk_maps_scaled(kind, pw, ph, pw, ph, radius_px, dark)
}

/// 生成贴图：`(css_w, css_h)` 为元素逻辑 CSS 尺寸（SDF/折射/线宽均在 CSS 像素空间计算），
/// `(tex_w, tex_h)` 为输出 PNG 像素尺寸（HiDPI 胶囊传 2× 实现视网膜级 1px 锐利黑线与高光）。
pub(crate) fn compute_desk_maps_scaled(
    kind: &str,
    css_w: usize,
    css_h: usize,
    tex_w: usize,
    tex_h: usize,
    radius_px: f64,
    dark: bool,
) -> DeskMaps {
    let n = tex_w * tex_h;
    let mut dmap = vec![128u8; n * 4];
    let mut key_map = vec![0u8; n * 4];
    let mut hl_map = vec![0u8; n * 4];
    let mut cov_map = vec![0u8; n * 4];

    // 内透镜位移参数：
    // - 常规面板/胶囊：inner_h = 12.5, max_inner = 25.0
    // - 滑块拇指（thumb, 仅 24×16）：位移必须严格小于半高，防止过度翻折把蓝条和刻度拉断成多段
    let cw = css_w.max(1) as f64;
    let ch = css_h.max(1) as f64;
    let (inner_h, max_inner) = if kind == "thumb" {
        let half_h = (cw.min(ch) * 0.5).max(1.0);
        (half_h * 0.72, (half_h * 0.46).clamp(2.5, 4.2))
    } else {
        (12.5, 25.0)
    };
    let scale_in = 2.0 * max_inner;
    let sx = cw / tex_w.max(1) as f64;
    let sy = ch / tex_h.max(1) as f64;
    let spec = if kind == "circle" {
        droplet_spec(cw.min(ch), cw.min(ch))
    } else {
        droplet_spec(cw, ch)
    };

    for y in 0..tex_h {
        for x in 0..tex_w {
            let px = (x as f64 + 0.5) * sx;
            let py = (y as f64 + 0.5) * sy;
            let (sd_raw, nx, ny) = match kind {
                "circle" => {
                    let cx = cw / 2.0;
                    let cy = ch / 2.0;
                    let r = cw.min(ch) / 2.0;
                    let dx = px - cx;
                    let dy = py - cy;
                    let d = (dx * dx + dy * dy).sqrt().max(1e-12);
                    (d - r, dx / d, dy / d)
                }
                "capsule" | "dock" | "toast" | "thumb" => droplet_sdf(&spec, px, py),
                _ => rounded_rect_sdf(cw, ch, radius_px, px, py),
            };
            let depth = -sd_raw;
            let i = (y * tex_w + x) * 4;

            // 1) 内透镜折射位移（已验证向内方向）
            let u = clamp01(depth / inner_h);
            let inner_disp = -max_inner * (1.0 - (u * (2.0 - u)).max(0.0).sqrt());
            dmap[i] = (127.5 * (1.0 + nx * inner_disp / max_inner)).round() as u8;
            dmap[i + 1] = (127.5 * (1.0 + ny * inner_disp / max_inner)).round() as u8;
            dmap[i + 2] = 255;
            dmap[i + 3] = 255;

            // 2) 外缘丝滑抗锯齿描边（精确欧氏 SDF + C¹ smoothstep）
            //    关键：纯圆（circle）采用 360° 均衡柔和环，绝不只在左右压重黑线，消除“视觉竖椭圆”错觉！
            let px_step = sx.max(sy);
            let is_circle = kind == "circle";
            let is_thumb = kind == "thumb";
            let side_w = sstep(0.28, 0.95, nx.abs());
            let edge_in = sstep(-0.9 * px_step, 0.2 * px_step, depth);
            let edge_out = 1.0 - sstep(0.55, 1.65, depth);
            let rim_smooth = edge_in * edge_out;
            let edge_alpha = if is_circle {
                if dark {
                    // 纯圆 Dark：无左右黑线挤扁，改由下方 360° 柔滑微光勾勒饱满圆周
                    0.0
                } else {
                    // 纯圆 Light：360° 等粗淡灰发丝边，视觉上百分百正圆
                    rim_smooth * 0.14
                }
            } else if is_thumb {
                // 滑块拇指透镜（对齐 SwiftUI 27 按住实拍）：外缘一圈利落深色折射边，左右弧略强
                if dark {
                    rim_smooth * (0.28 + 0.44 * side_w)
                } else {
                    rim_smooth * (0.14 + 0.24 * side_w)
                }
            } else if dark {
                // 胶囊 Dark：侧弧柔和收边（0.42），饱满不显夹紧
                rim_smooth * side_w * 0.42
            } else {
                // 胶囊 Light：顶底极淡 0.09，侧弧清晰柔和 0.18
                rim_smooth * (0.09 + (0.18 - 0.09) * side_w)
            };
            key_map[i] = 0;
            key_map[i + 1] = 0;
            key_map[i + 2] = 0;
            key_map[i + 3] = (clamp01(edge_alpha) * 255.0).round() as u8;

            // 3) 丝滑贴边高光（精确连续法线衰减 + C¹ 指数收尾）
            let top_bot_w = if is_circle {
                // 纯圆：四周 360° 不断环，顶底略亮（0.48 -> 1.0）保持光感但不削左右
                0.48 + 0.52 * sstep(0.0, 0.90, ny.abs())
            } else if is_thumb {
                // 滑块拇指：顶底聚光月牙更饱满锐利，自然包住圆弧肩部
                sstep(0.0, 0.72, ny.abs())
            } else {
                sstep(0.0, 0.85, ny.abs())
            };
            let hl_alpha = if is_thumb {
                // 滑块拇指透镜高光：贴边亮弧清晰且内侧保留轻盈通透余辉
                let hl_in = sstep(-0.6 * px_step, 0.28 * px_step, depth);
                let hl_decay = (-(depth - 0.28).max(0.0) / 1.35).exp();
                let peak = if dark { 0.68 } else { 0.76 };
                hl_in * peak * hl_decay * top_bot_w
            } else if dark {
                let hl_in = sstep(-0.8 * px_step, 0.25 * px_step, depth);
                let hl_decay = (-(depth - 0.25).max(0.0) / 1.05).exp();
                let peak = if is_circle { 0.24 } else { 0.28 };
                hl_in * peak * hl_decay * top_bot_w
            } else {
                let hl_in = sstep(0.25, 1.15, depth);
                let hl_decay = (-(depth - 1.15).max(0.0) / 0.85).exp();
                hl_in * 0.48 * hl_decay * top_bot_w
            };
            hl_map[i] = 255;
            hl_map[i + 1] = 255;
            hl_map[i + 2] = 255;
            hl_map[i + 3] = (clamp01(hl_alpha) * 255.0).round() as u8;

            // 4) 精确欧氏 SDF 抗锯齿轮廓（不用曼哈顿 |nx|+|ny|，斜向与圆弧曲率丝滑一致）
            let coverage = sstep(-0.75 * px_step, 0.75 * px_step, depth);
            cov_map[i] = 255;
            cov_map[i + 1] = 255;
            cov_map[i + 2] = 255;
            cov_map[i + 3] = (coverage * 255.0).round() as u8;
        }
    }

    DeskMaps { dmap, key_map, hl_map, cov_map, scale_in }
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
        assert!(spec.circle && (spec.exponent - 2.0).abs() < 1e-12);
    }

    #[test]
    fn droplet_clip_value_and_spec_share_same_continuous_curve() {
        for (w, h) in [(90.0, 34.0), (112.0, 34.0), (34.0, 120.0), (56.0, 120.0), (190.0, 34.0)] {
            let spec = droplet_spec(w, h);
            assert!(!spec.circle && (spec.exponent - 2.0).abs() < 1e-12);
            let s = droplet_clip_value(w, h);
            assert!(s.starts_with("path('M "));
            assert_eq!(s.matches(" A ").count(), 2);
            assert!(!s.contains("polygon"));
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
    fn droplet_sdf_sign_symmetry_flat_edges_and_unit_normals() {
        for (w, h) in [(90.0_f64, 34.0_f64), (190.0, 34.0), (56.0, 120.0)] {
            let spec = droplet_spec(w, h);
            for &pt in &[(w * 0.5, h * 0.5), (1.0, h * 0.5), (w - 1.0, h * 0.5), (w * 0.5, -3.0), (w * 0.5, h + 3.0)] {
                let (_sd, nx, ny) = droplet_sdf(&spec, pt.0, pt.1);
                assert!((nx.hypot(ny) - 1.0).abs() < 1e-9, "non unit normal {nx},{ny}");
            }
            assert!(droplet_sdf(&spec, w * 0.5, h * 0.5).0 < 0.0);
            assert!(droplet_sdf(&spec, w * 0.5, -3.0).0 > 0.0);
            assert!(droplet_sdf(&spec, -3.0, h * 0.5).0 > 0.0);
            // 平直段中心顶边严格贴合 y=0（零中间鼓包）
            if spec.horizontal {
                assert!(droplet_sdf(&spec, w * 0.5, 0.0).0.abs() < 1e-9);
                assert!(droplet_sdf(&spec, w * 0.5 - spec.delta * 0.5, 0.0).0.abs() < 1e-9);
            } else {
                assert!(droplet_sdf(&spec, 0.0, h * 0.5).0.abs() < 1e-9);
            }
            for &pt in &[(7.0, 9.0), (23.0, h * 0.4), (w - 11.0, h - 8.0), (-4.0, 5.0)] {
                let mirror_x = droplet_sdf(&spec, w - pt.0, pt.1).0;
                assert!((droplet_sdf(&spec, pt.0, pt.1).0 - mirror_x).abs() < 1e-5, "x symmetry broken");
                let mirror_y = droplet_sdf(&spec, pt.0, h - pt.1).0;
                assert!((droplet_sdf(&spec, pt.0, pt.1).0 - mirror_y).abs() < 1e-5, "y symmetry broken");
            }
        }
    }

    #[test]
    fn two_hundred_contour_points_lie_on_zero_level_of_sdf() {
        use std::f64::consts::PI;
        for (w, h) in [(120.0_f64, 36.0_f64), (34.0, 100.0), (190.0, 34.0)] {
            let spec = droplet_spec(w, h);
            let mut count = 0;
            for quad in 0..4 {
                let (sx, sy) = match quad {
                    0 => (1.0, -1.0),
                    1 => (1.0, 1.0),
                    2 => (-1.0, 1.0),
                    _ => (-1.0, -1.0),
                };
                for i in 0..50 {
                    let t = (i as f64 + 0.5) / 50.0 * (PI * 0.5);
                    let ux = sx * (spec.delta + spec.b * t.cos());
                    let uy = sy * (spec.b * t.sin());
                    let (px, py) = if spec.horizontal {
                        (ux + w * 0.5, uy + h * 0.5)
                    } else {
                        (-uy + w * 0.5, ux + h * 0.5)
                    };
                    let (sd, _, _) = droplet_sdf(&spec, px, py);
                    assert!(sd.abs() < 1e-9, "point on circular capsule contour has nonzero SDF {sd} at ({px},{py})");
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
        let c_light = compute_desk_maps("circle", 34, 34, 17.0, false);
        let c_dark = compute_desk_maps("circle", 34, 34, 17.0, true);
        // coverage：中心 alpha 255，远外角 alpha 0
        assert_eq!(m_light.cov_map[(17 * 110 + 55) * 4 + 3], 255);
        assert_eq!(m_light.cov_map[3], 0);
        // 胶囊两侧柔和黑线：Dark 强于 Light
        let l_edge_a = m_light.key_map[(17 * 110 + 0) * 4 + 3];
        let d_edge_a = m_dark.key_map[(17 * 110 + 0) * 4 + 3];
        assert!(l_edge_a > 25 && l_edge_a < 70, "light side edge alpha unexpected: {l_edge_a}");
        assert!(d_edge_a > 70 && d_edge_a < 130, "dark side edge alpha unexpected: {d_edge_a}");
        // 纯圆 360° 均衡：左右与顶底边完全对称，不被黑线挤扁
        let cl_side = c_light.key_map[(17 * 34 + 0) * 4 + 3];
        let cl_top = c_light.key_map[(0 * 34 + 17) * 4 + 3];
        assert_eq!(cl_side, cl_top, "light circle rim must be 360° uniform");
        assert_eq!(c_dark.key_map[(17 * 34 + 0) * 4 + 3], 0, "dark circle must not pinch left/right");
        assert!(c_dark.hl_map[(17 * 34 + 0) * 4 + 3] > 15, "dark circle must stay visible 360°");
        // 中心区域无高光污染
        assert_eq!(m_dark.hl_map[(17 * 110 + 55) * 4 + 3], 0);
        assert_eq!(m_light.hl_map[(17 * 110 + 55) * 4 + 3], 0);
    }
}
