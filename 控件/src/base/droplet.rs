//! 四段内切圆弧水滴曲线唯一几何源 `droplet_spec`、精确 SDF 与实时逐像素镜片贴图生成。
//!
//! 同源契约：`droplet_clip_value`（CSS SVG path）与 `droplet_sdf`（镜片位移/高光/两侧压暗贴图）
//! 都读取同一个 `droplet_spec(w, h)`，从代码结构上保证 CSS 轮廓与 SDF 零等值线永不漂移。
//! 运行时贴图按元素真实整数像素盒 `(pw, ph)` 逐像素用精确 SDF 现算（绝不拉伸模板 PNG）。

use std::cell::RefCell;
use std::collections::{HashMap, VecDeque};
use std::f64::consts::PI;

use leptos::prelude::*;
use wasm_bindgen::{JsCast, JsValue};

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
   2. 纯 Rust DeskCanvas 镜片贴图像素计算（运行时按真实像素尺寸现算；与 JS 静态生成器同参数）
   ========================================================================== */

pub(crate) struct LensMaps {
    pub dmap: Vec<u8>,
    pub side: Vec<u8>,
    pub hl: Vec<u8>,
    pub rim: Vec<u8>,
    pub scale_in: f64,
}

#[inline]
fn clamp01(v: f64) -> f64 {
    v.clamp(0.0, 1.0)
}

#[inline]
fn smoothstep(e0: f64, e1: f64, x: f64) -> f64 {
    if e1 <= e0 {
        return if x >= e1 { 1.0 } else { 0.0 };
    }
    let t = clamp01((x - e0) / (e1 - e0));
    t * t * (3.0 - 2.0 * t)
}

/// 镜片几何与亮度参数：(内透镜折射系数, 内透镜高度系数, 是否水滴/圆轮廓)。
fn lens_params(kind: &str) -> (f64, f64, bool) {
    match kind {
        "capsule" => (0.95, 1.0, true),
        "circle" => (0.9, 1.0, true),
        "dock" => (0.95, 1.0, true),
        "toast" => (0.88, 1.0, true),
        "thumb" => (0.55, 0.55, true),
        "chrome" => (0.85, 0.95, false),
        "menu" => (0.85, 1.0, false),
        "sheet" => (0.95, 1.05, false),
        _ => (0.9, 1.0, false), // panel
    }
}

// 纤细镜面高光与柔和两侧暗弧共享常数（与 scripts/glass/glass-optics.js 完全一致）：
// AA=0.85px 固定像素抗锯齿（废掉 |nx|+|ny|）；直接亮带 H_direct=1.8px；漫射晕带 H_diffuse=4.0px；
// 漫射进 Vibrant 权重上限 0.14；rim 只用 direct（漫射绝不进 rim），rimScale=0.95；
// 侧压暗带 2.2px 二次渐隐、sideStrength=0.24。
pub(crate) const HL_AA: f64 = 0.85;
pub(crate) const HL_DIRECT_H: f64 = 1.8;
pub(crate) const HL_DIFFUSE_H: f64 = 4.0;
pub(crate) const HL_EDGE_OFFSET: f64 = 0.72;
const HL_SPREAD: f64 = 0.24192189559966773; // cos(76°)
const RIM_SCALE: f64 = 1.35;
const SIDE_BAND_PX: f64 = 2.2;
const SIDE_STRENGTH: f64 = 0.24;

pub(crate) fn compute_lens_maps(kind: &str, pw: usize, ph: usize, radius_px: f64) -> LensMaps {
    let n = pw * ph;
    let mut dmap = vec![128u8; n * 4];
    let mut side = vec![255u8; n * 4];
    let mut hl = vec![255u8; n * 4];
    let mut rim = vec![255u8; n * 4];

    let (refraction, lens_h, is_droplet) = lens_params(kind);
    let inner_h = 12.5 * lens_h;
    let max_inner = 25.0 * refraction;
    let scale_in = 2.0 * max_inner;
    let spec = droplet_spec(pw as f64, ph as f64);

    for y in 0..ph {
        for x in 0..pw {
            let px = x as f64 + 0.5;
            let py = y as f64 + 0.5;
            let (sd, nx, ny) = if is_droplet {
                droplet_sdf(&spec, px, py)
            } else {
                rounded_rect_sdf(pw as f64, ph as f64, radius_px, px, py)
            };
            let depth = -sd; // 向内距离（盒内为正）

            // 1) 内透镜球面剖面位移图
            let u = clamp01(depth / inner_h);
            let inner_disp = -max_inner * (1.0 - (u * (2.0 - u)).max(0.0).sqrt());
            let i = (y * pw + x) * 4;
            dmap[i] = (127.5 * (1.0 + nx * inner_disp / max_inner)).round() as u8;
            dmap[i + 1] = (127.5 * (1.0 + ny * inner_disp / max_inner)).round() as u8;
            dmap[i + 2] = 255;
            dmap[i + 3] = 255;

            // 2) 两侧柔和本色暗弧（2.2px 二次向内渐隐，|nx| 角权重，最浅乘性系数 1-0.24=0.76）
            let t_side = clamp01(depth / SIDE_BAND_PX);
            let band = (1.0 - t_side) * (1.0 - t_side);
            // 侧弧暗带与顶/底镜面高光在角分布上自然分工，避免在 45° 端弧处叠加互相抵消
            let side_w = smoothstep(0.15, 0.75, nx.abs()) * (1.0 - smoothstep(0.35, 0.8, ny.abs()));
            let key = if depth > -0.2 { band * side_w } else { 0.0 };
            let factor = ((1.0 - SIDE_STRENGTH * key).clamp(0.0, 1.0) * 255.0).round() as u8;
            side[i] = factor;
            side[i + 1] = factor;
            side[i + 2] = factor;
            side[i + 3] = 255;

            // 3) 窄镜面亮带 + 克制漫射；固定 AA 像素宽度；rim 仅用 direct
            let d_hl = depth - HL_EDGE_OFFSET;
            let direct = if d_hl < -HL_AA || d_hl > HL_DIRECT_H + HL_AA {
                0.0
            } else {
                let ud = clamp01(d_hl / HL_DIRECT_H);
                let prof = 0.25 + 0.75 * (1.0 - ud) * (1.0 - ud);
                let win = clamp01(d_hl / HL_AA + 0.5) * clamp01((HL_DIRECT_H - d_hl) / HL_AA + 0.5);
                prof * win
            };
            let diffuse = if d_hl < -HL_AA || d_hl > HL_DIFFUSE_H + HL_AA {
                0.0
            } else {
                let uf = clamp01(d_hl / HL_DIFFUSE_H);
                let prof = (1.0 - uf) * (1.0 - uf);
                let win = clamp01(d_hl / HL_AA + 0.5) * clamp01((HL_DIFFUSE_H - d_hl) / HL_AA + 0.5);
                prof * win
            };

            let ang_top = smoothstep(HL_SPREAD, 1.0, -ny);
            let ang_bot = smoothstep(HL_SPREAD, 1.0, ny);
            let dir_sum = direct * (ang_top + ang_bot);
            let diff_sum = diffuse * (ang_top + ang_bot);

            // 直接亮带 Vibrant 权重峰值 ~0.5；漫射权重上限 0.14 且与直接带叠加总上限 0.55
            let vib_alpha = (0.78 * dir_sum + (0.28 * diff_sum).min(0.14)).clamp(0.0, 0.55);
            let rim_alpha = (RIM_SCALE * (dir_sum.min(1.0).powi(2) * 0.55 + dir_sum.min(1.0).powi(4) * 0.2)).clamp(0.0, 0.38);

            hl[i] = 255;
            hl[i + 1] = 255;
            hl[i + 2] = 255;
            hl[i + 3] = (vib_alpha * 255.0).round() as u8;

            rim[i] = 255;
            rim[i + 1] = 255;
            rim[i + 2] = 255;
            rim[i + 3] = (rim_alpha * 255.0).round() as u8;
        }
    }

    LensMaps { dmap, side, hl, rim, scale_in }
}


/* ==========================================================================
   3. 运行时浏览器 canvas 编码 PNG + 尺寸精确 SVG filter 构造 + LRU 缓存
   ========================================================================== */

thread_local! {
    static SHARED_RO: RefCell<Option<js_sys::Object>> = const { RefCell::new(None) };
    static LENS_CACHE: RefCell<(HashMap<String, String>, VecDeque<String>)> =
        RefCell::new((HashMap::new(), VecDeque::new()));
    static SHARED_CANVAS: RefCell<Option<(web_sys::Element, js_sys::Object)>> = const { RefCell::new(None) };
}

const LENS_CACHE_CAP: usize = 120;
const LENS_KINDS: [&str; 9] = [
    "capsule", "circle", "dock", "toast", "thumb", "chrome", "panel", "menu", "sheet",
];

fn lens_kind_for(el: &web_sys::Element, w: f64, h: f64) -> &'static str {
    let square = (w - h).abs() <= 1.0;
    if let Some(k) = el.get_attribute("data-glass-kind") {
        if k == "capsule"
            && (square || el.get_attribute("data-glass-circle").as_deref() == Some("true"))
        {
            return "circle";
        }
        return LENS_KINDS.iter().copied().find(|known| *known == k).unwrap_or("panel");
    }
    if square {
        "circle"
    } else {
        "capsule"
    }
}

fn live_lens_defs(doc: &web_sys::Document) -> Option<web_sys::Element> {
    if let Some(existing) = doc.get_element_by_id("gd-live-lens-defs") {
        return existing.query_selector("defs").ok().flatten();
    }
    let svg_ns = "http://www.w3.org/2000/svg";
    let svg = doc.create_element_ns(Some(svg_ns), "svg").ok()?;
    let _ = svg.set_attribute("id", "gd-live-lens-defs");
    let _ = svg.set_attribute("width", "0");
    let _ = svg.set_attribute("height", "0");
    let _ = svg.set_attribute("aria-hidden", "true");
    let _ = svg.set_attribute(
        "style",
        "position:absolute;width:0;height:0;overflow:hidden;pointer-events:none",
    );
    let defs = doc.create_element_ns(Some(svg_ns), "defs").ok()?;
    let _ = svg.append_child(&defs);
    let parent = doc.body().map(Into::into).or_else(|| doc.document_element())?;
    let _ = parent.append_child(&svg);
    Some(defs)
}

fn method_fn(obj: &js_sys::Object, name: &str) -> Option<js_sys::Function> {
    js_sys::Reflect::get(obj, &JsValue::from_str(name))
        .ok()?
        .dyn_into::<js_sys::Function>()
        .ok()
}

/// 用浏览器原生 canvas 2D 编码 RGBA8 -> PNG data URL（无额外 crate 依赖）。
fn rgba_to_png_data_url(doc: &web_sys::Document, pw: usize, ph: usize, rgba: &[u8]) -> Option<String> {
    SHARED_CANVAS.with(|slot| {
        if slot.borrow().is_none() {
            let canvas = doc.create_element("canvas").ok()?;
            let ctx: js_sys::Object = method_fn(canvas.as_ref(), "getContext")?
                .call1(&canvas, &JsValue::from_str("2d"))
                .ok()?
                .dyn_into()
                .ok()?;
            *slot.borrow_mut() = Some((canvas, ctx));
        }
        let mut borrowed = slot.borrow_mut();
        let (canvas, ctx) = borrowed.as_mut()?;
        let _ = canvas.set_attribute("width", &pw.to_string());
        let _ = canvas.set_attribute("height", &ph.to_string());

        let img_data = method_fn(ctx, "createImageData")?
            .call2(ctx, &JsValue::from(pw as u32), &JsValue::from(ph as u32))
            .ok()?;
        let data_arr: js_sys::Uint8ClampedArray = js_sys::Reflect::get(&img_data, &JsValue::from_str("data"))
            .ok()?
            .dyn_into()
            .ok()?;
        data_arr.copy_from(rgba);
        method_fn(ctx, "putImageData")?
            .call3(ctx, &img_data, &JsValue::from(0), &JsValue::from(0))
            .ok()?;

        let url = method_fn(canvas.as_ref(), "toDataURL")?
            .call1(canvas.as_ref(), &JsValue::from_str("image/png"))
            .ok()?
            .as_string()?;
        Some(url)
    })
}

fn corner_radius_px(el: &web_sys::Element, pw: f64, ph: f64) -> f64 {
    let raw = web_sys::window()
        .and_then(|w| w.get_computed_style(el).ok().flatten())
        .and_then(|cs| cs.get_property_value("border-top-left-radius").ok())
        .unwrap_or_default();
    let raw = raw.trim();
    if let Some(pct) = raw.strip_suffix('%') {
        if let Ok(v) = pct.trim().parse::<f64>() {
            return (pw.min(ph) * v / 100.0).clamp(0.0, pw.min(ph) / 2.0);
        }
    }
    raw.split_whitespace()
        .next()
        .and_then(|tok| tok.trim_end_matches("px").parse::<f64>().ok())
        .unwrap_or(0.0)
        .clamp(0.0, pw.min(ph) / 2.0)
}

fn filter_xml(id: &str, pw: usize, ph: usize, scale_in: f64, urls: [&str; 4]) -> String {
    let (d_uri, s_uri, hl_uri, r_uri) = (urls[0], urls[1], urls[2], urls[3]);
    let pw_s = pw.to_string();
    let ph_s = ph.to_string();
    // faceGrade Light 与 DeskCanvas 一致（sat=1.16, bright=0.03, contrast=1.05）
    let face = "1.130236 -0.100128 -0.010108 0 0.03  -0.029764 1.059872 -0.010108 0 0.03  -0.029764 -0.100128 1.149892 0 0.03  0 0 0 1 0";
    let vibrant = "1.1202 -0.1894 -0.019 0 0.1471  -0.0563 0.9871 -0.0191 0 0.1471  -0.0563 -0.1893 1.1574 0 0.1471  0 0 0 1 0";
    format!(
        "<filter id=\"{id}\" filterUnits=\"objectBoundingBox\" primitiveUnits=\"userSpaceOnUse\" x=\"0%\" y=\"0%\" width=\"100%\" height=\"100%\" color-interpolation-filters=\"sRGB\">\
<feImage href=\"{d_uri}\" x=\"0\" y=\"0\" width=\"{pw_s}\" height=\"{ph_s}\" preserveAspectRatio=\"none\" result=\"dIn\"/>\
<feImage href=\"{s_uri}\" x=\"0\" y=\"0\" width=\"{pw_s}\" height=\"{ph_s}\" preserveAspectRatio=\"none\" result=\"sideFactor\"/>\
<feImage href=\"{hl_uri}\" x=\"0\" y=\"0\" width=\"{pw_s}\" height=\"{ph_s}\" preserveAspectRatio=\"none\" result=\"hlMap\"/>\
<feImage href=\"{r_uri}\" x=\"0\" y=\"0\" width=\"{pw_s}\" height=\"{ph_s}\" preserveAspectRatio=\"none\" result=\"rimMap\"/>\
<feGaussianBlur in=\"SourceGraphic\" stdDeviation=\"6\" result=\"fill\"/>\
<feDisplacementMap in=\"SourceGraphic\" in2=\"dIn\" scale=\"{scale_in:.3}\" xChannelSelector=\"R\" yChannelSelector=\"G\" result=\"innerLens\"/>\
<feBlend in=\"innerLens\" in2=\"fill\" mode=\"darken\" result=\"lensMin\"/>\
<feComposite in=\"lensMin\" in2=\"innerLens\" operator=\"arithmetic\" k1=\"0\" k2=\"0.22\" k3=\"0.78\" k4=\"0\" result=\"minMixed\"/>\
<feComposite in=\"minMixed\" in2=\"fill\" operator=\"arithmetic\" k1=\"0\" k2=\"0.72\" k3=\"0.28\" k4=\"0\" result=\"filled\"/>\
<feColorMatrix in=\"filled\" type=\"matrix\" values=\"{face}\" result=\"graded\"/>\
<feBlend in=\"graded\" in2=\"sideFactor\" mode=\"multiply\" result=\"sideDark\"/>\
<feColorMatrix in=\"sideDark\" type=\"matrix\" values=\"{vibrant}\" result=\"vibrant\"/>\
<feComposite in=\"vibrant\" in2=\"hlMap\" operator=\"in\" result=\"vibIn\"/>\
<feComposite in=\"vibIn\" in2=\"sideDark\" operator=\"over\" result=\"vibMix\"/>\
<feComposite in=\"rimMap\" in2=\"vibMix\" operator=\"over\" result=\"rimmed\"/>\
<feComposite in=\"rimmed\" in2=\"SourceGraphic\" operator=\"in\"/>\
</filter>"
    )
}

fn ensure_live_lens_filter(el: &web_sys::Element, kind: &str, pw: i32, ph: i32) -> Option<String> {
    let pw_u = pw.max(4) as usize;
    let ph_u = ph.max(4) as usize;
    let is_pill = matches!(kind, "capsule" | "circle" | "dock" | "toast" | "thumb");
    let rad = if is_pill {
        ph_u.min(pw_u) as f64 / 2.0
    } else {
        corner_radius_px(el, pw_u as f64, ph_u as f64)
    };
    let rad_q = (rad * 4.0).round() as i32;
    let key = format!("{kind}:{pw_u}x{ph_u}:r{rad_q}");
    let id = format!("gd-live-{kind}-{pw_u}x{ph_u}-r{rad_q}");

    // 命中 LRU：移到队尾
    let hit = LENS_CACHE.with(|c| {
        let mut b = c.borrow_mut();
        if b.0.contains_key(&key) {
            b.1.retain(|k| k != &key);
            b.1.push_back(key.clone());
            return true;
        }
        false
    });
    if hit {
        return Some(id);
    }

    let doc = web_sys::window()?.document()?;
    let maps = compute_lens_maps(kind, pw_u, ph_u, rad);
    let d_uri = rgba_to_png_data_url(&doc, pw_u, ph_u, &maps.dmap)?;
    let s_uri = rgba_to_png_data_url(&doc, pw_u, ph_u, &maps.side)?;
    let hl_uri = rgba_to_png_data_url(&doc, pw_u, ph_u, &maps.hl)?;
    let r_uri = rgba_to_png_data_url(&doc, pw_u, ph_u, &maps.rim)?;
    let xml = filter_xml(&id, pw_u, ph_u, maps.scale_in, [&d_uri, &s_uri, &hl_uri, &r_uri]);

    // 用 SVG 容器 fragment 解析，保证元素处于 SVG 命名空间
    let holder = doc.create_element_ns(Some("http://www.w3.org/2000/svg"), "svg").ok()?;
    holder.set_inner_html(&xml);
    let filter_el = holder.first_element_child()?;
    let defs = live_lens_defs(&doc)?;
    let _ = defs.append_child(&filter_el);

    LENS_CACHE.with(|c| {
        let mut b = c.borrow_mut();
        while b.1.len() >= LENS_CACHE_CAP {
            if let Some(old_key) = b.1.pop_front() {
                if let Some(old_id) = b.0.remove(&old_key) {
                    if let Some(node) = doc.get_element_by_id(&old_id) {
                        node.remove();
                    }
                }
            }
        }
        b.0.insert(key.clone(), id.clone());
        b.1.push_back(key);
    });
    Some(id)
}

struct DropletObservation {
    observer: js_sys::Object,
    el: web_sys::Element,
}

impl Drop for DropletObservation {
    fn drop(&mut self) {
        if let Some(f) = method_fn(&self.observer, "unobserve") {
            let _ = f.call1(&self.observer, &self.el);
        }
    }
}

fn apply_to_element(el: &web_sys::Element) {
    let pw = el.client_width();
    let ph = el.client_height();
    if pw <= 0 || ph <= 0 {
        return;
    }
    if let Some(html) = el.dyn_ref::<web_sys::HtmlElement>() {
        let style = html.style();
        // 裁切路径与贴图 filter 共享同一个整数像素盒 (0,0)-(pw,ph)，坐标原点严格重合
        let _ = style.set_property("--droplet-clip", &droplet_clip_value(pw as f64, ph as f64));
        let kind = lens_kind_for(el, pw as f64, ph as f64);
        if let Some(fid) = ensure_live_lens_filter(el, kind, pw, ph) {
            let _ = style.set_property("--gd-lens-filter", &format!("url(#{fid})"));
            // 通知 CSS 关闭首帧兜底高光（::after opacity 随 --gd-lens-on 归 0）
            let _ = style.set_property("--gd-lens-on", "1");
        }
    }
}

fn shared_observer() -> Option<js_sys::Object> {
    SHARED_RO.with(|slot| {
        if let Some(existing) = slot.borrow().as_ref() {
            return Some(existing.clone());
        }
        let window = web_sys::window()?;
        let ctor: js_sys::Function = js_sys::Reflect::get(&window, &JsValue::from_str("ResizeObserver"))
            .ok()?
            .dyn_into()
            .ok()?;
        let cb = wasm_bindgen::closure::Closure::<dyn FnMut(js_sys::Array, JsValue)>::new(
            move |entries: js_sys::Array, _obs: JsValue| {
                for entry in entries.iter() {
                    if let Ok(target) = js_sys::Reflect::get(&entry, &JsValue::from_str("target")) {
                        if let Ok(el) = target.dyn_into::<web_sys::Element>() {
                            apply_to_element(&el);
                        }
                    }
                }
            },
        );
        let args = js_sys::Array::of1(cb.as_ref().unchecked_ref());
        let observer: js_sys::Object = js_sys::Reflect::construct(&ctor, &args).ok()?.dyn_into().ok()?;
        std::mem::forget(cb);
        *slot.borrow_mut() = Some(observer.clone());
        Some(observer)
    })
}

/// 在 `NodeRef<html::Div>` 挂载后接入共享 ResizeObserver，卸载时 unobserve。
/// 首次 Effect 立即同步生成精确尺寸贴图并写入 `--droplet-clip` 与 `--gd-lens-filter`。
pub fn use_droplet_clip(node_ref: NodeRef<leptos::html::Div>) {
    let handle = StoredValue::new_local(None::<DropletObservation>);
    Effect::new(move |_| {
        if let Some(el) = node_ref.get() {
            apply_to_element(&el);
            if handle.with_value(|h| h.is_none()) {
                if let Some(observer) = shared_observer() {
                    if let Some(f) = method_fn(&observer, "observe") {
                        if f.call1(&observer, &el).is_ok() {
                            handle.set_value(Some(DropletObservation {
                                observer: observer.clone(),
                                el: el.into(),
                            }));
                        }
                    }
                }
            }
        }
    });
    on_cleanup(move || {
        handle.set_value(None);
    });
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
    fn narrow_highlight_and_soft_side_factors_stay_within_band() {
        let maps = compute_lens_maps("capsule", 190, 44, 22.0);
        // 顶部法向沿 y 向内的 hl alpha 分布
        let alphas: Vec<u8> = (0..14).map(|y| maps.hl[(y * 190 + 95) * 4 + 3]).collect();
        let peak = *alphas.iter().max().unwrap();
        assert!(peak >= 100 && peak <= 140, "unexpected hl alpha peak {peak}");
        assert_eq!(alphas[6], 0, "highlight at 6px from edge must be zero");
        assert_eq!(alphas[8], 0, "highlight at 8px from edge must be zero");
        // 左右两侧压暗最深不超过 24%（factor >= 191/255），且 2.2px 外恢复 255
        let side_col: Vec<u8> = (0..10).map(|x| maps.side[(22 * 190 + x) * 4]).collect();
        let min_f = *side_col.iter().min().unwrap();
        assert!(min_f >= 190, "side darkening too black {min_f}");
        assert_eq!(side_col[5], 255, "side darkening beyond 2.2px should be 255");
    }





    #[test]
    fn map_highlight_peaks_align_with_curve_normals() {
        for (w, h) in [(120usize, 36usize), (34usize, 100usize), (190usize, 44usize)] {
            let maps = compute_lens_maps("capsule", w, h, 18.0);
            let spec = droplet_spec(w as f64, h as f64);
            let alpha_at = |px: f64, py: f64| -> f64 {
                let fx = (px - 0.5).clamp(0.0, w as f64 - 1.001);
                let fy = (py - 0.5).clamp(0.0, h as f64 - 1.001);
                let x0 = fx.floor() as usize;
                let y0 = fy.floor() as usize;
                let tx = fx - x0 as f64;
                let ty = fy - y0 as f64;
                let a = |x: usize, y: usize| maps.hl[(y * w + x) * 4 + 3] as f64;
                (a(x0, y0) * (1.0 - tx) + a(x0 + 1, y0) * tx) * (1.0 - ty)
                    + (a(x0, y0 + 1) * (1.0 - tx) + a(x0 + 1, y0 + 1) * tx) * ty
            };
            // 沿边界采样点及所属弧外法线构造射线，峰值位置用精确 SDF 深度坐标 t 读取
            let mut pts = Vec::new();
            for arc in &spec.arcs {
                for i in 0..=200 {
                    let (x, y) = arc.point_at(arc.a0 + (arc.a1 - arc.a0) * i as f64 / 200.0);
                    let nx = (x - arc.cx) / arc.rad;
                    let ny = (y - arc.cy) / arc.rad;
                    pts.push((x, y, nx, ny));
                }
            }
            let top = pts.iter().filter(|p| p.3 < -0.9).min_by(|a, b| (a.1 - b.1).partial_cmp(&(b.1 - a.1)).unwrap()).copied().unwrap();
            let top_pt = pts.iter().filter(|p| p.3 < -0.95).min_by(|a, b| (a.1 - b.1).partial_cmp(&b.1).unwrap()).copied().unwrap();
            let _ = top;
            let diag = pts.iter().filter(|p| p.2 > 0.55 && p.3.abs() > 0.55).min_by(|a, b| ((a.2 - a.3.abs()).abs()).partial_cmp(&((b.2 - b.3.abs()).abs())).unwrap()).copied().unwrap();
            let tan = pts.iter().filter(|p| p.3 < -0.85 && p.2 > 0.08 && p.2 < 0.32).max_by(|a, b| a.2.partial_cmp(&b.2).unwrap()).copied().unwrap();
            let peak_depth = |b: (f64, f64, f64, f64)| -> f64 {
                let (bx, by, nx, ny) = b;
                let mut best_t = 0.0;
                let mut best_v = -1.0;
                for k in 0..70 {
                    let t = 0.2 + k as f64 * 0.05;
                    let (px, py) = (bx - nx * t, by - ny * t);
                    let v = alpha_at(px, py);
                    if v > best_v { best_v = v; best_t = t; }
                }
                best_t
            };
            let p1 = peak_depth(top_pt);
            let p2 = peak_depth(diag);
            let p3 = peak_depth(tan);
            let spread = p1.max(p2).max(p3) - p1.min(p2).min(p3);
            assert!(spread < 1.0, "map peak spread too large {spread} on {w}x{h} ({p1},{p2},{p3})");
        }
    }
}
