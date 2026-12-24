//! 全局 DeskCanvas 镜片挂载控制器：
//! - 统一接管 `.g-glass-surface`、`.c-capsule`、`.c-menu`（含 Select/MenuButton/右键弹出层）、
//!   `.c-combobox__panel`、`.c-popover`、`.c-glass-sheet`、`.c-glass-panel`、`.c-glass-chrome`、
//!   `.c-toast`、`.c-dock__pill`。
//! - 共享单个 `ResizeObserver` 观察尺寸；全局 `MutationObserver`（childList+subtree）自动挂载
//!   Portal 动态插入的菜单/下拉/气泡/Toast；`<html>` 根属性监听负责主题明暗切换与通透度实时 veil 同步。
//! - 所有镜片贴图在 Rust 按元素真实像素尺寸与精确 SDF 现算（绝不拉伸模板贴图）；通透度变化只更新
//!   filter 内 veil 混合节点的系数与面纱色，不重新生成 SDF PNG。

use std::cell::{Cell, RefCell};
use std::collections::{HashMap, VecDeque};

use leptos::prelude::*;
use wasm_bindgen::{JsCast, JsValue};

use crate::base::droplet::{compute_desk_maps_scaled, droplet_clip_value};

pub(crate) const LENS_SELECTOR: &str = ".g-glass-surface[data-glass-kind], .g-glass-surface, .c-capsule, .c-menu, .c-combobox__panel, .c-popover, .c-glass-sheet, .c-glass-panel, .c-glass-chrome, .c-toast, .c-dock__pill, .c-slider__thumb, .c-rangeslider__thumb, .c-sticky-bar[data-stuck='1'] .c-sticky-bar__pill";

const MAP_CACHE_CAP: usize = 120;

struct MapBundle {
    urls: [String; 4],
    scale_in: f64,
}

thread_local! {
    static INSTALLED: Cell<bool> = const { Cell::new(false) };
    static SHARED_RO: RefCell<Option<js_sys::Object>> = const { RefCell::new(None) };
    static CHILD_MO: RefCell<Option<js_sys::Object>> = const { RefCell::new(None) };
    static ROOT_MO: RefCell<Option<js_sys::Object>> = const { RefCell::new(None) };
    static MOUNTED: RefCell<Vec<web_sys::Element>> = const { RefCell::new(Vec::new()) };
    static MAP_CACHE: RefCell<(HashMap<String, MapBundle>, VecDeque<String>)> =
        RefCell::new((HashMap::new(), VecDeque::new()));
    static SCRATCH_CANVAS: RefCell<Option<(web_sys::Element, js_sys::Object)>> =
        const { RefCell::new(None) };
    static FILTER_SEQ: Cell<u32> = const { Cell::new(1) };
    static SYNC_PENDING: Cell<bool> = const { Cell::new(false) };
    static MUT_PENDING: RefCell<Vec<web_sys::Element>> = const { RefCell::new(Vec::new()) };
    static MUT_RAF_SCHEDULED: Cell<bool> = const { Cell::new(false) };
    static CONTRAST_RAF_SCHEDULED: Cell<bool> = const { Cell::new(false) };
}

fn method_fn(obj: &js_sys::Object, name: &str) -> Option<js_sys::Function> {
    js_sys::Reflect::get(obj, &JsValue::from_str(name))
        .ok()?
        .dyn_into::<js_sys::Function>()
        .ok()
}

fn obj_from_val(v: &JsValue) -> Option<js_sys::Object> {
    v.clone().dyn_into::<js_sys::Object>().ok()
}

fn is_dark_mode() -> bool {
    web_sys::window()
        .and_then(|w| w.document())
        .and_then(|d| d.document_element())
        .and_then(|e| e.get_attribute("data-theme"))
        .as_deref()
        == Some("dark")
}

fn lens_kind_for(el: &web_sys::Element, pw: i32, ph: i32) -> &'static str {
    if let Some(k) = el.get_attribute("data-glass-kind") {
        if k == "capsule" && (pw == ph || (el.get_attribute("data-glass-circle").as_deref() == Some("true") && pw.abs_diff(ph) <= 1)) {
            return "circle";
        }
        return match k.as_str() {
            "chrome" => "chrome",
            "panel" => "panel",
            "capsule" => "capsule",
            "dock" => "dock",
            "menu" => "menu",
            "sheet" => "sheet",
            "toast" => "toast",
            "thumb" => "thumb",
            _ => "panel",
        };
    }
    if el.class_list().contains("c-capsule") {
        return if pw == ph { "circle" } else { "capsule" };
    }
    if el.class_list().contains("c-menu") || el.class_list().contains("c-combobox__panel") {
        return "menu";
    }
    if el.class_list().contains("c-popover") || el.class_list().contains("c-glass-sheet") {
        return "sheet";
    }
    if el.class_list().contains("c-glass-panel") {
        return "panel";
    }
    if el.class_list().contains("c-glass-chrome") {
        return "chrome";
    }
    if el.class_list().contains("c-toast") {
        return "toast";
    }
    if el.class_list().contains("c-dock__pill") {
        return "dock";
    }
    if el.class_list().contains("c-slider__thumb") || el.class_list().contains("c-rangeslider__thumb") {
        return "thumb";
    }
    if el.class_list().contains("c-sticky-bar__pill") {
        return "capsule";
    }
    "panel"
}

fn is_droplet_kind(kind: &str) -> bool {
    matches!(kind, "circle" | "capsule" | "dock" | "toast" | "thumb")
}

/// No Glass-on-Glass：嵌套在另一块玻璃内部的玻璃不挂 backdrop-filter 镜片，保留原有嵌套降级 CSS。
fn has_glass_ancestor(el: &web_sys::Element) -> bool {
    let mut cur = el.parent_element();
    while let Some(p) = cur {
        if p.class_list().contains("g-glass-surface")
            || p.class_list().contains("c-capsule")
            || p.class_list().contains("c-menu")
            || p.class_list().contains("c-glass-panel")
            || p.class_list().contains("c-glass-sheet")
            || p.class_list().contains("c-glass-chrome")
        {
            return true;
        }
        cur = p.parent_element();
    }
    false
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

fn read_veil_alpha(el: &web_sys::Element) -> f64 {
    let raw = web_sys::window()
        .and_then(|w| w.get_computed_style(el).ok().flatten())
        .and_then(|cs| cs.get_property_value("--gd-veil-a").ok())
        .unwrap_or_default();
    raw.trim()
        .parse::<f64>()
        .ok()
        .filter(|v| v.is_finite())
        .map(|v| v.clamp(0.0, 1.0))
        .unwrap_or(if is_dark_mode() { 0.12 } else { 0.06 })
}

/// 中性面纱色（严格对齐纯白/黑背景参考胶囊，零偏蓝，且深色玻璃保证 WCAG 主文本 ≥ 4.5:1）：
/// - Light 胶囊/纯圆/chrome/dock: `(184,186,192)` 在 0.28 面纱下叠纯白得约 `rgb(235,236,238)`，
///   呈现 SwiftUI 27 参考图的微微中性浅灰，同时在彩色壁纸上保留 72% 透色；
/// - Light 大面板/sheet/menu/toast: `(246,246,248)` 保持清透干净不发闷；
/// - Dark 胶囊/纯圆/dock: `(92,94,100)` 在 0.28 面纱下保持 SwiftUI 27 深灰层次感；
/// - Dark 大面板/sheet/menu/toast/chrome: `(34,36,42)` / `(44,46,52)` 深邃通透且白字对比度远高于 4.5:1。
fn veil_color_rgb(kind: &str, dark: bool, _veil_a: f64) -> (u8, u8, u8) {
    if dark {
        match kind {
            "circle" | "capsule" | "dock" => (92, 94, 100),
            "chrome" => (44, 46, 52),
            _ => (34, 36, 42),
        }
    } else if matches!(kind, "circle" | "capsule" | "dock" | "chrome") {
        (184, 186, 192)
    } else {
        (246, 246, 248)
    }
}

/// 按语义档位分配 (blur_sigma, w0, w2)：
/// 提高模糊半径与模糊底权重，确保高通透度下仍呈温润磨砂液态玻璃（而非锐利背景汽化/重影）；
/// 仅滑块拇指保留极低模糊（1.0）以便清晰折射轨道与刻度线。
fn lens_mix_for(kind: &str, dark: bool) -> (f64, f64, f64) {
    let _ = dark;
    match kind {
        "sheet" => (22.0, 0.96, 0.94),
        "menu" => (18.0, 0.94, 0.90),
        "panel" => (15.0, 0.90, 0.88),
        "toast" => (14.0, 0.88, 0.86),
        "thumb" => (1.0, 0.14, 0.22),
        _ => (12.0, 0.88, 0.86),
    }
}

fn rgba_to_png_data_url(_doc: &web_sys::Document, canvas: &web_sys::Element, ctx: &js_sys::Object, pw: usize, ph: usize, rgba: &[u8]) -> Option<String> {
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
    method_fn(ctx, "putImageData")?.call3(ctx, &img_data, &JsValue::from(0), &JsValue::from(0)).ok()?;
    method_fn(canvas.as_ref(), "toDataURL")?
        .call1(canvas.as_ref(), &JsValue::from_str("image/png"))
        .ok()?
        .as_string()
}

fn get_scratch_canvas(doc: &web_sys::Document) -> Option<(web_sys::Element, js_sys::Object)> {
    if let Some(hit) = SCRATCH_CANVAS.with(|c| c.borrow().clone()) {
        return Some(hit);
    }
    let canvas = doc.create_element("canvas").ok()?;
    let ctx: js_sys::Object = method_fn(canvas.as_ref(), "getContext")?
        .call1(&canvas, &JsValue::from_str("2d"))
        .ok()?
        .dyn_into()
        .ok()?;
    SCRATCH_CANVAS.with(|c| *c.borrow_mut() = Some((canvas.clone(), ctx.clone())));
    Some((canvas, ctx))
}

fn get_map_bundle(geom_key: &str, kind: &str, pw: usize, ph: usize, rad: f64, dark: bool) -> Option<MapBundle> {
    if let Some(hit) = MAP_CACHE.with(|c| c.borrow().0.get(geom_key).map(|b| MapBundle { urls: b.urls.clone(), scale_in: b.scale_in })) {
        return Some(hit);
    }
    let win = web_sys::window()?;
    let doc = win.document()?;
    let (canvas, ctx) = get_scratch_canvas(&doc)?;
    // 严格省 CPU：仅小尺寸锐边胶囊/圆形/拇指用 2x HiDPI 保证 1px 黑线与高光锐利；
    // 面板/弹层/菜单及较大表面一律用 1x（CPU 像素计算与 PNG 编码立减 4×）。
    let scale_px = if matches!(kind, "circle" | "capsule" | "dock" | "thumb")
        && pw.saturating_mul(ph) <= 24_000
    {
        2.0_f64
    } else {
        1.0_f64
    };
    let tex_w = ((pw as f64) * scale_px).round().max(1.0) as usize;
    let tex_h = ((ph as f64) * scale_px).round().max(1.0) as usize;
    let maps = compute_desk_maps_scaled(kind, pw, ph, tex_w, tex_h, rad, dark);
    let urls = [
        rgba_to_png_data_url(&doc, &canvas, &ctx, tex_w, tex_h, &maps.dmap)?,
        rgba_to_png_data_url(&doc, &canvas, &ctx, tex_w, tex_h, &maps.key_map)?,
        rgba_to_png_data_url(&doc, &canvas, &ctx, tex_w, tex_h, &maps.hl_map)?,
        rgba_to_png_data_url(&doc, &canvas, &ctx, tex_w, tex_h, &maps.cov_map)?,
    ];
    let scale_in = maps.scale_in;
    MAP_CACHE.with(|c| {
        let mut b = c.borrow_mut();
        while b.1.len() >= MAP_CACHE_CAP {
            if let Some(oldest) = b.1.pop_front() {
                b.0.remove(&oldest);
            }
        }
        b.1.push_back(geom_key.to_string());
        b.0.insert(geom_key.to_string(), MapBundle { urls: urls.clone(), scale_in });
    });
    Some(MapBundle { urls, scale_in })
}

fn face_linear_matrix(dark: bool) -> String {
    // 保持中性色相不偏蓝/不闷暗：Light 轻微提饱和，Dark 轻微提饱和无偏移。
    let (sat, bright, contrast) = if dark { (1.10, 0.0, 1.0) } else { (1.08, 0.0, 1.0) };
    let k = contrast - bright - sat;
    let lr = 0.2126 * k;
    let lg = 0.7152 * k;
    let lb = 0.0722 * k;
    format!(
        "{:.6} {:.6} {:.6} 0 {:.6}  {:.6} {:.6} {:.6} 0 {:.6}  {:.6} {:.6} {:.6} 0 {:.6}  0 0 0 1 0",
        sat + lr, lg, lb, bright,
        lr, sat + lg, lb, bright,
        lr, lg, sat + lb, bright
    )
}

fn live_defs(doc: &web_sys::Document) -> Option<web_sys::Element> {
    if let Some(existing) = doc.get_element_by_id("gd-live-lens-defs") {
        return existing.query_selector("defs").ok().flatten();
    }
    let ns = "http://www.w3.org/2000/svg";
    let svg = doc.create_element_ns(Some(ns), "svg").ok()?;
    let _ = svg.set_attribute("id", "gd-live-lens-defs");
    let _ = svg.set_attribute("width", "0");
    let _ = svg.set_attribute("height", "0");
    let _ = svg.set_attribute("aria-hidden", "true");
    let _ = svg.set_attribute("style", "position:absolute;width:0;height:0;overflow:hidden;pointer-events:none");
    let defs = doc.create_element_ns(Some(ns), "defs").ok()?;
    let _ = svg.append_child(&defs);
    let parent: web_sys::Element = doc.body().map(Into::into).or_else(|| doc.document_element())?;
    let _ = parent.append_child(&svg);
    Some(defs)
}

fn build_filter_xml(id: &str, kind: &str, pw: usize, ph: usize, bundle: &MapBundle, dark: bool, veil_rgb: (u8, u8, u8), veil_a: f64) -> String {
    let (blur_sigma, w0, w2) = lens_mix_for(kind, dark);
    let (fr, fg, fb) = veil_rgb;
    let veil_color = format!("rgb({fr},{fg},{fb})");
    let face = face_linear_matrix(dark);
    let u = &bundle.urls;
    // 非拇指表面统一对已模糊的 fill 做折射置换，消除高通透度时的锐利汽化/重影并省去二次模糊 pass。
    let disp_in = if kind == "thumb" { "SourceGraphic" } else { "fill" };
    format!(
        "<filter id=\"{id}\" filterUnits=\"objectBoundingBox\" primitiveUnits=\"userSpaceOnUse\" x=\"0%\" y=\"0%\" width=\"100%\" height=\"100%\" color-interpolation-filters=\"sRGB\">\
<feImage href=\"{u0}\" x=\"0\" y=\"0\" width=\"{pw}\" height=\"{ph}\" preserveAspectRatio=\"none\" result=\"dIn\"/>\
<feImage href=\"{u1}\" x=\"0\" y=\"0\" width=\"{pw}\" height=\"{ph}\" preserveAspectRatio=\"none\" result=\"keyMap\"/>\
<feImage href=\"{u2}\" x=\"0\" y=\"0\" width=\"{pw}\" height=\"{ph}\" preserveAspectRatio=\"none\" result=\"hlMap\"/>\
<feImage href=\"{u3}\" x=\"0\" y=\"0\" width=\"{pw}\" height=\"{ph}\" preserveAspectRatio=\"none\" result=\"covMap\"/>\
<feGaussianBlur in=\"SourceGraphic\" stdDeviation=\"{blur_sigma:.1}\" result=\"fill\"/>\
<feDisplacementMap in=\"{disp_in}\" in2=\"dIn\" scale=\"{scale:.3}\" xChannelSelector=\"R\" yChannelSelector=\"G\" result=\"innerLens\"/>\
<feBlend in=\"innerLens\" in2=\"fill\" mode=\"darken\" result=\"lensMin\"/>\
<feComposite in=\"lensMin\" in2=\"innerLens\" operator=\"arithmetic\" k1=\"0\" k2=\"{w0:.4}\" k3=\"{kw1:.4}\" k4=\"0\" result=\"fillV\"/>\
<feComposite in=\"fillV\" in2=\"fill\" operator=\"arithmetic\" k1=\"0\" k2=\"{kw2:.4}\" k3=\"{w2:.4}\" k4=\"0\" result=\"filled\"/>\
<feColorMatrix in=\"filled\" type=\"matrix\" values=\"{face}\" result=\"faceLinear\"/>\
<feFlood flood-color=\"{veil_color}\" flood-opacity=\"1\" data-veil-color=\"1\" result=\"veilColor\"/>\
<feComposite in=\"faceLinear\" in2=\"veilColor\" operator=\"arithmetic\" k1=\"0\" k2=\"{vk2:.4}\" k3=\"{vk3:.4}\" k4=\"0\" data-veil-mix=\"1\" result=\"veiled\"/>\
<feComposite in=\"hlMap\" in2=\"veiled\" operator=\"over\" result=\"hlDone\"/>\
<feComposite in=\"keyMap\" in2=\"hlDone\" operator=\"over\" result=\"edged\"/>\
<feComposite in=\"edged\" in2=\"covMap\" operator=\"in\"/>\
</filter>",
        u0 = u[0], u1 = u[1], u2 = u[2], u3 = u[3],
        pw = pw, ph = ph, scale = bundle.scale_in,
        kw1 = 1.0 - w0, kw2 = 1.0 - w2, vk2 = 1.0 - veil_a, vk3 = veil_a,
    )
}

/// 解析 `rgb(...)` / `rgba(...)` / `color(srgb r g b / a)` 为 `(r, g, b, a)`（0..=1）。
fn parse_rgba_01(raw: &str) -> Option<(f64, f64, f64, f64)> {
    let s = raw.trim();
    if s.is_empty() || s == "transparent" {
        return Some((0.0, 0.0, 0.0, 0.0));
    }
    if let Some(rest) = s.strip_prefix("color(srgb ") {
        let inner = rest.split(')').next()?;
        let mut parts = inner.split('/');
        let rgb_part = parts.next()?.trim();
        let a = parts
            .next()
            .and_then(|t| t.trim().parse::<f64>().ok())
            .unwrap_or(1.0)
            .clamp(0.0, 1.0);
        let nums: Vec<f64> = rgb_part
            .split_whitespace()
            .filter_map(|t| t.parse::<f64>().ok())
            .take(3)
            .collect();
        if nums.len() == 3 {
            return Some((nums[0].clamp(0.0, 1.0), nums[1].clamp(0.0, 1.0), nums[2].clamp(0.0, 1.0), a));
        }
        return None;
    }
    let inner = s
        .strip_prefix("rgba(")
        .or_else(|| s.strip_prefix("rgb("))
        .and_then(|t| t.split(')').next())?;
    let mut slash = inner.split('/');
    let main = slash.next()?;
    let slash_a = slash.next().and_then(|t| t.trim().parse::<f64>().ok());
    let nums: Vec<f64> = main
        .split(|c: char| c == ',' || c.is_whitespace())
        .filter(|tok| !tok.is_empty())
        .filter_map(|tok| tok.parse::<f64>().ok())
        .collect();
    if nums.len() < 3 {
        return None;
    }
    let a = slash_a
        .or_else(|| nums.get(3).copied())
        .unwrap_or(1.0)
        .clamp(0.0, 1.0);
    Some((
        (nums[0] / 255.0).clamp(0.0, 1.0),
        (nums[1] / 255.0).clamp(0.0, 1.0),
        (nums[2] / 255.0).clamp(0.0, 1.0),
        a,
    ))
}

fn srgb_to_linear(c: f64) -> f64 {
    if c <= 0.04045 {
        c / 12.92
    } else {
        ((c + 0.055) / 1.055).powf(2.4)
    }
}

fn rel_luminance(r: f64, g: f64, b: f64) -> f64 {
    0.2126 * srgb_to_linear(r) + 0.7152 * srgb_to_linear(g) + 0.0722 * srgb_to_linear(b)
}

fn sample_point_bg_luminance(doc: &web_sys::Document, win: &web_sys::Window, host: &web_sys::Element, x: f64, y: f64) -> Option<f64> {
    let stack = doc.elements_from_point(x as f32, y as f32);
    let mut acc_r = 0.0f64;
    let mut acc_g = 0.0f64;
    let mut acc_b = 0.0f64;
    let mut acc_a = 0.0f64;
    let len = stack.length();
    for i in 0..len {
        let Some(el) = stack.get(i).dyn_into::<web_sys::Element>().ok() else { continue };
        if el == *host || host.contains(Some(&el)) {
            continue;
        }
        // 跳过自身属于顶栏/浮层壳体的透明 wrapper，只采样真正位于胶囊下方的页面内容与背景
        if el.class_list().contains("c-topbar") || el.class_list().contains("c-topbar__pills") {
            continue;
        }
        let Ok(Some(cs)) = win.get_computed_style(&el) else { continue };
        let bg = cs.get_property_value("background-color").unwrap_or_default();
        if let Some((r, g, b, a)) = parse_rgba_01(&bg) {
            if a > 0.02 {
                let eff_a = a * (1.0 - acc_a);
                acc_r += r * eff_a;
                acc_g += g * eff_a;
                acc_b += b * eff_a;
                acc_a += eff_a;
                if acc_a >= 0.96 {
                    break;
                }
            }
        }
    }
    if acc_a < 0.96 {
        let fallback = if is_dark_mode() { (0.11, 0.11, 0.13) } else { (0.96, 0.96, 0.97) };
        let rem = 1.0 - acc_a;
        acc_r += fallback.0 * rem;
        acc_g += fallback.1 * rem;
        acc_b += fallback.2 * rem;
    }
    Some(rel_luminance(acc_r, acc_g, acc_b))
}

fn sync_contrast_for(el: &web_sys::Element) {
    let kind = el.get_attribute("data-lens-kind").unwrap_or_default();
    if !matches!(kind.as_str(), "circle" | "capsule" | "dock") {
        return;
    }
    if el.class_list().contains("g-tabbar__prominent-glass") {
        return;
    }
    let (Some(win), Some(doc)) = (web_sys::window(), web_sys::window().and_then(|w| w.document())) else { return };
    let rect = el.get_bounding_client_rect();
    if rect.width() < 8.0 || rect.height() < 8.0 {
        return;
    }
    let cy = rect.top() + rect.height() * 0.5;
    let pts = [
        rect.left() + rect.width() * 0.25,
        rect.left() + rect.width() * 0.5,
        rect.left() + rect.width() * 0.75,
    ];
    let mut sum = 0.0f64;
    let mut n = 0usize;
    for px in pts {
        if let Some(l) = sample_point_bg_luminance(&doc, &win, el, px, cy) {
            sum += l;
            n += 1;
        }
    }
    if n == 0 {
        return;
    }
    let lum = sum / n as f64;
    let cur = el.get_attribute("data-gd-contrast").unwrap_or_default();
    let next = if cur == "dark" {
        if lum > 0.56 { "light" } else { "dark" }
    } else if cur == "light" {
        if lum < 0.42 { "dark" } else { "light" }
    } else if lum < 0.50 {
        "dark"
    } else {
        "light"
    };
    if cur != next {
        let _ = el.set_attribute("data-gd-contrast", next);
    }
}

fn schedule_contrast_sync() {
    if CONTRAST_RAF_SCHEDULED.with(|f| f.replace(true)) {
        return;
    }
    if let Some(w) = web_sys::window() {
        let cb = wasm_bindgen::closure::Closure::once(move || {
            CONTRAST_RAF_SCHEDULED.with(|f| f.set(false));
            let els = MOUNTED.with(|m| m.borrow().clone());
            for el in els {
                if el.is_connected() {
                    sync_contrast_for(&el);
                }
            }
        });
        let _ = w.request_animation_frame(cb.as_ref().unchecked_ref());
        cb.forget();
    } else {
        CONTRAST_RAF_SCHEDULED.with(|f| f.set(false));
    }
}

/// 解析 CSS rgb()/空格分隔三元组/#hex 为 (r, g, b)。
fn parse_rgb_triplet(raw: &str) -> Option<(u8, u8, u8)> {
    let s = raw.trim();
    if s.is_empty() {
        return None;
    }
    if let Some(hex) = s.strip_prefix('#') {
        if hex.len() == 6 {
            let r = u8::from_str_radix(&hex[0..2], 16).ok()?;
            let g = u8::from_str_radix(&hex[2..4], 16).ok()?;
            let b = u8::from_str_radix(&hex[4..6], 16).ok()?;
            return Some((r, g, b));
        }
        return None;
    }
    let inner = s
        .strip_prefix("rgb(")
        .or_else(|| s.strip_prefix("rgba("))
        .and_then(|t| t.split(')').next())
        .unwrap_or(s);
    let inner = inner.split('/').next().unwrap_or(inner);
    let nums: Vec<u8> = inner
        .split(|c: char| c == ',' || c.is_whitespace())
        .filter(|tok| !tok.is_empty())
        .take(3)
        .filter_map(|tok| tok.parse::<f64>().ok().map(|v| v.round().clamp(0.0, 255.0) as u8))
        .collect();
    if nums.len() == 3 {
        Some((nums[0], nums[1], nums[2]))
    } else {
        None
    }
}

/// 读取元素的最终面纱颜色与 alpha：
/// - `.g-tabbar__prominent-glass` 保留主题强调色实心玻璃质感（高 alpha 保白字/白图标对比度）；
/// - 显式传入非默认 `tint` 的 `GlassSurface` 将色调直接混入 filter veil 节点；
/// - 其余元素按原版 DeskCanvas `faceFill` + 通透度曲线计算。
fn resolve_veil_params(el: &web_sys::Element, kind: &str, dark: bool) -> ((u8, u8, u8), f64) {
    if kind == "thumb" {
        // 按住滑块拇指透镜必须晶莹剔透，能清晰折射下方强调色进度条与刻度线
        let veil_rgb = if dark { (210, 214, 222) } else { (248, 248, 250) };
        let veil_a = if dark { 0.12 } else { 0.10 };
        return (veil_rgb, veil_a);
    }
    let base_a = read_veil_alpha(el);
    let min_floor = match kind {
        "sheet" => 0.72,
        "menu" => 0.66,
        "toast" => 0.52,
        "panel" => 0.44,
        "circle" | "capsule" | "dock" | "chrome" => 0.28,
        _ => 0.0,
    };
    let eff_base = base_a.max(min_floor);
    let Some(cs) = web_sys::window().and_then(|w| w.get_computed_style(el).ok().flatten()) else {
        return (veil_color_rgb(kind, dark, eff_base), eff_base);
    };
    if el.class_list().contains("g-tabbar__prominent-glass") {
        let accent = cs
            .get_property_value("--accent-rgb")
            .ok()
            .and_then(|s| parse_rgb_triplet(&s))
            .unwrap_or((10, 132, 255));
        return (accent, 0.84);
    }
    let default_glass = cs
        .get_property_value("--glass-rgb")
        .ok()
        .and_then(|s| parse_rgb_triplet(&s));
    let custom_tint = cs
        .get_property_value("--gd-glass-tint")
        .ok()
        .and_then(|s| parse_rgb_triplet(&s));
    if let Some((tr, tg, tb)) = custom_tint {
        if default_glass != Some((tr, tg, tb)) {
            let eff_a = eff_base.max(0.24);
            // 深色模式下高浓度着色玻璃适度压暗明度，保持强调色相且确保白字 WCAG ≥ 4.5:1
            let out_rgb = if dark {
                let scale = if eff_a > 0.55 { 0.56 } else { 0.78 };
                (
                    (tr as f64 * scale).round() as u8,
                    (tg as f64 * scale).round() as u8,
                    (tb as f64 * scale).round() as u8,
                )
            } else {
                (tr, tg, tb)
            };
            return (out_rgb, eff_a);
        }
    }
    (veil_color_rgb(kind, dark, eff_base), eff_base)
}

fn sync_veil_for(el: &web_sys::Element) {
    let Some(doc) = web_sys::window().and_then(|w| w.document()) else { return };
    let Some(fid) = el.get_attribute("data-gd-lens-id") else { return };
    let Some(filter) = doc.get_element_by_id(&fid) else { return };
    let dark = is_dark_mode();
    let kind = el.get_attribute("data-lens-kind").unwrap_or_else(|| "panel".to_string());
    let ((r, g, b), raw_v) = resolve_veil_params(el, &kind, dark);
    let v = (raw_v * 10000.0).round() / 10000.0;
    let key = format!("{v:.4}:{r},{g},{b}");
    if filter.get_attribute("data-veil-key").as_deref() == Some(key.as_str()) {
        return;
    }
    let v_str = format!("{v:.4}");
    let k2 = format!("{:.4}", 1.0 - v);
    if let Ok(Some(node)) = filter.query_selector("[data-veil-mix]") {
        let _ = node.set_attribute("k2", &k2);
        let _ = node.set_attribute("k3", &v_str);
    }
    if let Ok(Some(flood)) = filter.query_selector("[data-veil-color]") {
        let _ = flood.set_attribute("flood-color", &format!("rgb({r},{g},{b})"));
    }
    let _ = filter.set_attribute("data-veil-a", &v_str);
    let _ = filter.set_attribute("data-veil-key", &key);
    let _ = el.set_attribute("data-gd-lens-mounted", "true");
}

fn attach_or_update(el: &web_sys::Element) {
    if has_glass_ancestor(el) {
        return;
    }
    let pw = el.client_width();
    let ph = el.client_height();
    if pw <= 0 || ph <= 0 {
        return;
    }
    let kind = lens_kind_for(el, pw, ph);
    let dark = is_dark_mode();
    let is_pill = is_droplet_kind(kind);
    let rad_q = if is_pill { 0 } else {
        ((corner_radius_px(el, pw as f64, ph as f64) * 4.0).round() as i32).clamp(0, (pw.min(ph) as i32) * 2)
    };
    let geom_key = format!("{kind}:{pw}x{ph}:r{rad_q}:d{}", if dark { 1 } else { 0 });

    let already_tracked = MOUNTED.with(|m| m.borrow().iter().any(|e| e == el));
    if el.get_attribute("data-gd-lens-geom").as_deref() == Some(geom_key.as_str())
        && el.get_attribute("data-gd-lens-mounted").as_deref() == Some("true")
        && already_tracked
    {
        sync_veil_for(el);
        return;
    }

    let Some(doc) = web_sys::window().and_then(|w| w.document()) else { return };
    let Some(bundle) = get_map_bundle(&geom_key, kind, pw as usize, ph as usize, rad_q as f64 / 4.0, dark) else { return };
    let Some(defs) = live_defs(&doc) else { return };

    // 每个元素独立 filter 节点（共享缓存的 5 张 PNG data URL，veil 属性可独立实时更新）
    let fid = el.get_attribute("data-gd-lens-id").unwrap_or_else(|| {
        let seq = FILTER_SEQ.with(|s| { let v = s.get(); s.set(v + 1); v });
        let new_id = format!("gd-live-lens-{seq}");
        let _ = el.set_attribute("data-gd-lens-id", &new_id);
        new_id
    });
    let (veil_rgb, veil_a) = resolve_veil_params(el, kind, dark);
    let xml = build_filter_xml(&fid, kind, pw as usize, ph as usize, &bundle, dark, veil_rgb, veil_a);
    let Some(holder) = doc.create_element_ns(Some("http://www.w3.org/2000/svg"), "svg").ok() else { return };
    holder.set_inner_html(&xml);
    let Some(new_filter) = holder.first_element_child() else { return };

    if let Some(old_filter) = doc.get_element_by_id(&fid) {
        old_filter.remove();
    }
    let _ = defs.append_child(&new_filter);

    if let Some(html) = el.dyn_ref::<web_sys::HtmlElement>() {
        let style = html.style();
        let _ = style.set_property("--gd-lens-filter", &format!("url(#{fid})"));
        if is_pill {
            let _ = style.set_property("--droplet-clip", &droplet_clip_value(pw as f64, ph as f64));
        }
    }
    let _ = el.set_attribute("data-lens-kind", kind);
    let _ = el.set_attribute("data-gd-lens-geom", &geom_key);
    let _ = el.set_attribute("data-gd-lens-mounted", "true");

    if !already_tracked {
        MOUNTED.with(|m| m.borrow_mut().push(el.clone()));
        if let Some(ro) = SHARED_RO.with(|r| r.borrow().clone()) {
            if let Some(f) = method_fn(&ro, "observe") {
                let _ = f.call1(&ro, el);
            }
        }
    }
    sync_veil_for(el);
    sync_contrast_for(el);
}

fn prune_disconnected() {
    let Some(doc) = web_sys::window().and_then(|w| w.document()) else { return };
    MOUNTED.with(|m| {
        let mut list = m.borrow_mut();
        let mut i = 0;
        while i < list.len() {
            let el = &list[i];
            if !el.is_connected() {
                if let Some(ro) = SHARED_RO.with(|r| r.borrow().clone()) {
                    if let Some(f) = method_fn(&ro, "unobserve") {
                        let _ = f.call1(&ro, el);
                    }
                }
                if let Some(fid) = el.get_attribute("data-gd-lens-id") {
                    if let Some(fnode) = doc.get_element_by_id(&fid) {
                        fnode.remove();
                    }
                }
                list.remove(i);
            } else {
                i += 1;
            }
        }
    });
}

fn attach_matching_in_node(node: &web_sys::Element) {
    if node.matches(LENS_SELECTOR).unwrap_or(false) {
        attach_or_update(node);
    }
    if let Ok(list) = node.query_selector_all(LENS_SELECTOR) {
        for i in 0..list.length() {
            if let Some(n) = list.item(i) {
                if let Ok(el) = n.dyn_into::<web_sys::Element>() {
                    attach_or_update(&el);
                }
            }
        }
    }
}

fn scan_all() {
    if let Some(doc) = web_sys::window().and_then(|w| w.document()) {
        if let Ok(list) = doc.query_selector_all(LENS_SELECTOR) {
            for i in 0..list.length() {
                if let Some(n) = list.item(i) {
                    if let Ok(el) = n.dyn_into::<web_sys::Element>() {
                        attach_or_update(&el);
                    }
                }
            }
        }
    }
}

fn schedule_veil_sync() {
    if SYNC_PENDING.with(|s| s.get()) {
        return;
    }
    SYNC_PENDING.with(|s| s.set(true));
    crate::base::overlay::schedule(|| {
        SYNC_PENDING.with(|s| s.set(false));
        prune_disconnected();
        // 仅同步 veil（几何未变时 attach_or_update 内部只更新 k2/k3 与 flood-color，不重算 PNG）
        let current: Vec<web_sys::Element> = MOUNTED.with(|m| m.borrow().clone());
        for el in current {
            if el.is_connected() {
                attach_or_update(&el);
            }
        }
    });
}

pub fn install_global_lens() {
    let Some(window) = web_sys::window() else { return };
    let Some(doc) = window.document() else { return };
    if INSTALLED.with(|i| i.get()) {
        return;
    }
    INSTALLED.with(|i| i.set(true));

    // 共享 ResizeObserver：尺寸变化时重算几何（大小未变仅同步 veil）
    if let Some(ro_ctor) = js_sys::Reflect::get(&window, &JsValue::from_str("ResizeObserver")).ok().and_then(|v| v.dyn_into::<js_sys::Function>().ok()) {
        let cb = wasm_bindgen::closure::Closure::<dyn FnMut(js_sys::Array, JsValue)>::new(move |entries: js_sys::Array, _obs: JsValue| {
            for entry in entries.iter() {
                if let Ok(target) = js_sys::Reflect::get(&entry, &JsValue::from_str("target")) {
                    if let Ok(el) = target.dyn_into::<web_sys::Element>() {
                        attach_or_update(&el);
                    }
                }
            }
        });
        let args = js_sys::Array::of1(cb.as_ref().unchecked_ref());
        if let Ok(ro_val) = js_sys::Reflect::construct(&ro_ctor, &args) {
            if let Some(ro) = obj_from_val(&ro_val) {
                SHARED_RO.with(|r| *r.borrow_mut() = Some(ro));
            }
        }
        std::mem::forget(cb);
    }

    // 全局 childList MutationObserver：监听 Portal 动态菜单/下拉/Toast/气泡插入与节点移除清理
    if let Some(doc_root) = doc.document_element() {
        let config = js_sys::Object::new();
        let _ = js_sys::Reflect::set(&config, &JsValue::from_str("childList"), &JsValue::from_bool(true));
        let _ = js_sys::Reflect::set(&config, &JsValue::from_str("subtree"), &JsValue::from_bool(true));

        if let Ok(mo_ctor) = js_sys::Reflect::get(&window, &JsValue::from_str("MutationObserver")).and_then(|v| v.dyn_into::<js_sys::Function>().map_err(|e| e)) {
            let cb = wasm_bindgen::closure::Closure::<dyn FnMut(js_sys::Array, JsValue)>::new(move |records: js_sys::Array, _obs: JsValue| {
                // 仅收集新增 Element 节点并合并到下一帧 rAF 处理；
                // 彻底消除每次拖拽/打字/滚轮引发的全局 query_selector_all CPU 风暴。
                let mut had_removed = false;
                let mut added_count = 0usize;
                MUT_PENDING.with(|q| {
                    let mut buf = q.borrow_mut();
                    for i in 0..records.length() {
                        let record = records.get(i);
                        if let Ok(added) = js_sys::Reflect::get(&record, &JsValue::from_str("addedNodes")) {
                            let arr = js_sys::Array::from(&added);
                            for j in 0..arr.length() {
                                if let Ok(node) = arr.get(j).dyn_into::<web_sys::Element>() {
                                    buf.push(node);
                                    added_count += 1;
                                }
                            }
                        }
                        if !had_removed {
                            if let Ok(removed) = js_sys::Reflect::get(&record, &JsValue::from_str("removedNodes")) {
                                if js_sys::Array::from(&removed).length() > 0 {
                                    had_removed = true;
                                }
                            }
                        }
                    }
                });
                if added_count == 0 && !had_removed {
                    return;
                }
                if MUT_RAF_SCHEDULED.with(|f| !f.replace(true)) {
                    if let Some(w) = web_sys::window() {
                        let raf_cb = wasm_bindgen::closure::Closure::once(move || {
                            MUT_RAF_SCHEDULED.with(|f| f.set(false));
                            let nodes = MUT_PENDING.with(|q| std::mem::take(&mut *q.borrow_mut()));
                            for node in nodes {
                                if node.is_connected() {
                                    attach_matching_in_node(&node);
                                }
                            }
                            prune_disconnected();
                        });
                        let _ = w.request_animation_frame(raf_cb.as_ref().unchecked_ref());
                        raf_cb.forget();
                    } else {
                        MUT_RAF_SCHEDULED.with(|f| f.set(false));
                    }
                }
            });
            let args = js_sys::Array::of1(cb.as_ref().unchecked_ref());
            if let Ok(obs_val) = js_sys::Reflect::construct(&mo_ctor, &args) {
                if let Some(obs) = obj_from_val(&obs_val) {
                    if let Some(f) = method_fn(&obs, "observe") {
                        let _ = f.call2(&obs, &doc_root, &config);
                        CHILD_MO.with(|m| *m.borrow_mut() = Some(obs));
                    }
                }
            }
            std::mem::forget(cb);
        }

        // 仅监听 <html> 的 data-theme / style：主题切换重建明暗配方，--gd-transparency 变化只更新 veil
        let attr_config = js_sys::Object::new();
        let _ = js_sys::Reflect::set(&attr_config, &JsValue::from_str("attributes"), &JsValue::from_bool(true));
        let filter_arr = js_sys::Array::of2(&JsValue::from_str("data-theme"), &JsValue::from_str("style"));
        let _ = js_sys::Reflect::set(&attr_config, &JsValue::from_str("attributeFilter"), &filter_arr);
        if let Ok(mo_ctor) = js_sys::Reflect::get(&window, &JsValue::from_str("MutationObserver")).and_then(|v| v.dyn_into::<js_sys::Function>().map_err(|e| e)) {
            let cb = wasm_bindgen::closure::Closure::<dyn FnMut(js_sys::Array, JsValue)>::new(move |_r: js_sys::Array, _o: JsValue| {
                schedule_veil_sync();
                schedule_contrast_sync();
            });
            let args = js_sys::Array::of1(cb.as_ref().unchecked_ref());
            if let Ok(obs_val) = js_sys::Reflect::construct(&mo_ctor, &args) {
                if let Some(obs) = obj_from_val(&obs_val) {
                    if let Some(f) = method_fn(&obs, "observe") {
                        let _ = f.call2(&obs, &doc_root, &attr_config);
                        ROOT_MO.with(|m| *m.borrow_mut() = Some(obs));
                    }
                }
            }
            std::mem::forget(cb);
        }

        // 滚动与窗口缩放时按 rAF 节流重新评估胶囊下方亮度（自动智能反色，零高频 CPU 负担）
        let scroll_opts = web_sys::AddEventListenerOptions::new();
        scroll_opts.set_capture(true);
        scroll_opts.set_passive(true);
        let on_scroll = wasm_bindgen::closure::Closure::<dyn FnMut(web_sys::Event)>::new(move |_| {
            schedule_contrast_sync();
        });
        let _ = doc_root.add_event_listener_with_callback_and_add_event_listener_options(
            "scroll",
            on_scroll.as_ref().unchecked_ref(),
            &scroll_opts,
        );
        on_scroll.forget();

        let on_resize = wasm_bindgen::closure::Closure::<dyn FnMut(web_sys::Event)>::new(move |_| {
            schedule_contrast_sync();
        });
        let _ = window.add_event_listener_with_callback("resize", on_resize.as_ref().unchecked_ref());
        on_resize.forget();
    }

    scan_all();
}

pub(crate) fn refresh_lens_for(el: &web_sys::Element) {
    install_global_lens();
    attach_or_update(el);
}

pub(crate) fn detach_lens_for(el: &web_sys::Element) {
    let Some(doc) = web_sys::window().and_then(|w| w.document()) else { return };
    if let Some(fid) = el.get_attribute("data-gd-lens-id") {
        if let Some(fnode) = doc.get_element_by_id(&fid) {
            fnode.remove();
        }
        let _ = el.remove_attribute("data-gd-lens-id");
    }
    let _ = el.remove_attribute("data-gd-lens-geom");
    let _ = el.remove_attribute("data-gd-lens-mounted");
    let _ = el.remove_attribute("data-lens-kind");
    if let Some(html) = el.dyn_ref::<web_sys::HtmlElement>() {
        let _ = html.style().remove_property("--gd-lens-filter");
        let _ = html.style().remove_property("--droplet-clip");
    }
    MOUNTED.with(|m| m.borrow_mut().retain(|e| e != el));
    if let Some(ro) = SHARED_RO.with(|r| r.borrow().clone()) {
        if let Some(f) = method_fn(&ro, "unobserve") {
            let _ = f.call1(&ro, el);
        }
    }
}

pub(crate) fn use_lens_hook(node_ref: NodeRef<leptos::html::Div>) {
    Effect::new(move |_| {
        install_global_lens();
        if let Some(el) = node_ref.get() {
            let e: web_sys::Element = el.into();
            attach_or_update(&e);
        }
    });
}
