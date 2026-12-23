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

use crate::base::droplet::{compute_desk_maps, droplet_clip_value};

pub(crate) const LENS_SELECTOR: &str = ".g-glass-surface[data-glass-kind], .c-capsule, .c-menu, .c-combobox__panel, .c-popover, .c-glass-sheet, .c-glass-panel, .c-glass-chrome, .c-toast, .c-dock__pill";

const MAP_CACHE_CAP: usize = 120;

struct MapBundle {
    urls: [String; 5],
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
    static FILTER_SEQ: Cell<u32> = const { Cell::new(1) };
    static SYNC_PENDING: Cell<bool> = const { Cell::new(false) };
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

fn smoothstep01(e0: f64, e1: f64, x: f64) -> f64 {
    let t = ((x - e0) / (e1 - e0)).clamp(0.0, 1.0);
    t * t * (3.0 - 2.0 * t)
}

/// 原版 faceFill：Light [0.12,0.13,0.16]、Dark [0.09,0.09,0.11]。
/// 默认区间（Light veilA ≤0.22、Dark 全程除完全着色外）严格使用原版色；
/// 仅 Light「完全着色」高 veilA 端平滑过渡为亮面纱色，保证 Light 深色主文本在 t=0 高遮盖下 WCAG ≥4.5。
fn veil_color_rgb(dark: bool, veil_a: f64) -> (u8, u8, u8) {
    if dark {
        return (23, 23, 28); // [0.09,0.09,0.11]*255 ≈ (23,23,28)
    }
    let t = smoothstep01(0.24, 0.45, veil_a);
    let mixc = |a: f64, b: f64| ((a + (b - a) * t) * 255.0).round() as u8;
    (mixc(0.12, 0.95), mixc(0.13, 0.96), mixc(0.16, 0.98))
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

fn get_map_bundle(geom_key: &str, kind: &str, pw: usize, ph: usize, rad: f64, dark: bool) -> Option<MapBundle> {
    if let Some(hit) = MAP_CACHE.with(|c| c.borrow().0.get(geom_key).map(|b| MapBundle { urls: b.urls.clone(), scale_in: b.scale_in })) {
        return Some(hit);
    }
    let doc = web_sys::window()?.document()?;
    let canvas = doc.create_element("canvas").ok()?;
    let ctx: js_sys::Object = method_fn(canvas.as_ref(), "getContext")?
        .call1(&canvas, &JsValue::from_str("2d"))
        .ok()?
        .dyn_into()
        .ok()?;
    let maps = compute_desk_maps(kind, pw, ph, rad, dark);
    let urls = [
        rgba_to_png_data_url(&doc, &canvas, &ctx, pw, ph, &maps.dmap)?,
        rgba_to_png_data_url(&doc, &canvas, &ctx, pw, ph, &maps.key_map)?,
        rgba_to_png_data_url(&doc, &canvas, &ctx, pw, ph, &maps.hl_map)?,
        rgba_to_png_data_url(&doc, &canvas, &ctx, pw, ph, &maps.rim_map)?,
        rgba_to_png_data_url(&doc, &canvas, &ctx, pw, ph, &maps.cov_map)?,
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
    // FaceGrade 线性部分：sat=Light1.16/Dark1.25, bright=0.03/0.10, contrast=1.05/1.12；
    // LuminanceRollOff 非线性压缩以线性矩阵近似（避免中间节点非预乘误差）。
    let (sat, bright, contrast) = if dark { (1.25, 0.10, 1.12) } else { (1.16, 0.03, 1.05) };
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

fn build_filter_xml(id: &str, pw: usize, ph: usize, bundle: &MapBundle, dark: bool, veil_a: f64) -> String {
    let (w0, w2) = if dark { (0.9_f64, 0.5_f64) } else { (0.28_f64, 0.5_f64) };
    let (fr, fg, fb) = if dark { (23, 23, 28) } else { (31, 33, 41) };
    let veil_color = format!("rgb({fr},{fg},{fb})");
    let face = face_linear_matrix(dark);
    let vibrant = "1.1202 -0.1894 -0.019 0 0.1471  -0.0563 0.9871 -0.0191 0 0.1471  -0.0563 -0.1893 1.1574 0 0.1471  0 0 0 1 0";
    let u = &bundle.urls;
    format!(
        "<filter id=\"{id}\" filterUnits=\"objectBoundingBox\" primitiveUnits=\"userSpaceOnUse\" x=\"0%\" y=\"0%\" width=\"100%\" height=\"100%\" color-interpolation-filters=\"sRGB\">\
<feImage href=\"{u0}\" x=\"0\" y=\"0\" width=\"{pw}\" height=\"{ph}\" preserveAspectRatio=\"none\" result=\"dIn\"/>\
<feImage href=\"{u1}\" x=\"0\" y=\"0\" width=\"{pw}\" height=\"{ph}\" preserveAspectRatio=\"none\" result=\"keyMap\"/>\
<feImage href=\"{u2}\" x=\"0\" y=\"0\" width=\"{pw}\" height=\"{ph}\" preserveAspectRatio=\"none\" result=\"hlMap\"/>\
<feImage href=\"{u3}\" x=\"0\" y=\"0\" width=\"{pw}\" height=\"{ph}\" preserveAspectRatio=\"none\" result=\"rimMap\"/>\
<feImage href=\"{u4}\" x=\"0\" y=\"0\" width=\"{pw}\" height=\"{ph}\" preserveAspectRatio=\"none\" result=\"covMap\"/>\
<feGaussianBlur in=\"SourceGraphic\" stdDeviation=\"4.5\" result=\"fill\"/>\
<feDisplacementMap in=\"SourceGraphic\" in2=\"dIn\" scale=\"{scale:.3}\" xChannelSelector=\"R\" yChannelSelector=\"G\" result=\"innerLens\"/>\
<feBlend in=\"innerLens\" in2=\"fill\" mode=\"darken\" result=\"lensMin\"/>\
<feComposite in=\"lensMin\" in2=\"innerLens\" operator=\"arithmetic\" k1=\"0\" k2=\"{w0:.4}\" k3=\"{kw1:.4}\" k4=\"0\" result=\"fillV\"/>\
<feComposite in=\"fillV\" in2=\"fill\" operator=\"arithmetic\" k1=\"0\" k2=\"{kw2:.4}\" k3=\"{w2:.4}\" k4=\"0\" result=\"filled\"/>\
<feColorMatrix in=\"filled\" type=\"matrix\" values=\"{face}\" result=\"faceLinear\"/>\
<feFlood flood-color=\"{veil_color}\" flood-opacity=\"1\" data-veil-color=\"1\" result=\"veilColor\"/>\
<feComposite in=\"faceLinear\" in2=\"veilColor\" operator=\"arithmetic\" k1=\"0\" k2=\"{vk2:.4}\" k3=\"{vk3:.4}\" k4=\"0\" data-veil-mix=\"1\" result=\"veiled\"/>\
<feColorMatrix in=\"veiled\" type=\"matrix\" values=\"-0.6 0 0 0 0.9  0 -0.6 0 0 0.9  0 0 -0.6 0 0.9  0 0 0 1 0\" result=\"sB\"/>\
<feComposite in=\"veiled\" in2=\"sB\" operator=\"arithmetic\" k1=\"1\" k2=\"0\" k3=\"0\" k4=\"0\" result=\"sD\"/>\
<feComposite in=\"sD\" in2=\"keyMap\" operator=\"arithmetic\" k1=\"1\" k2=\"0\" k3=\"0\" k4=\"0\" result=\"sDk\"/>\
<feBlend in=\"veiled\" in2=\"sDk\" mode=\"difference\" result=\"sideDone\"/>\
<feColorMatrix in=\"sideDone\" type=\"matrix\" values=\"{vibrant}\" result=\"V\"/>\
<feComposite in=\"V\" in2=\"hlMap\" operator=\"in\" result=\"vIn\"/>\
<feComposite in=\"vIn\" in2=\"sideDone\" operator=\"over\" result=\"hlDone\"/>\
<feComposite in=\"hlDone\" in2=\"rimMap\" operator=\"arithmetic\" k1=\"0\" k2=\"1\" k3=\"1\" k4=\"0\" result=\"rimSum\"/>\
<feColorMatrix in=\"rimSum\" type=\"matrix\" values=\"1 0 0 0 0 0 1 0 0 0 0 0 1 0 0 0 0 0 0 1\" result=\"rimFixed\"/>\
<feComposite in=\"rimFixed\" in2=\"covMap\" operator=\"in\"/>\
</filter>",
        u0 = u[0], u1 = u[1], u2 = u[2], u3 = u[3], u4 = u[4],
        pw = pw, ph = ph, scale = bundle.scale_in,
        kw1 = 1.0 - w0, kw2 = 1.0 - w2, vk2 = 1.0 - veil_a, vk3 = veil_a,
    )
}

fn sync_veil_for(el: &web_sys::Element) {
    let Some(doc) = web_sys::window().and_then(|w| w.document()) else { return };
    let Some(fid) = el.get_attribute("data-gd-lens-id") else { return };
    let Some(filter) = doc.get_element_by_id(&fid) else { return };
    let v = (read_veil_alpha(el) * 10000.0).round() / 10000.0;
    let v_str = format!("{v:.4}");
    if filter.get_attribute("data-veil-a").as_deref() == Some(v_str.as_str()) {
        return;
    }
    let dark = is_dark_mode();
    let (r, g, b) = veil_color_rgb(dark, v);
    let k2 = format!("{:.4}", 1.0 - v);
    if let Ok(Some(node)) = filter.query_selector("[data-veil-mix]") {
        let _ = node.set_attribute("k2", &k2);
        let _ = node.set_attribute("k3", &v_str);
    }
    if let Ok(Some(flood)) = filter.query_selector("[data-veil-color]") {
        let _ = flood.set_attribute("flood-color", &format!("rgb({r},{g},{b})"));
    }
    let _ = filter.set_attribute("data-veil-a", &v_str);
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
    let veil_a = read_veil_alpha(el);
    let xml = build_filter_xml(&fid, pw as usize, ph as usize, &bundle, dark, veil_a);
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
                // 注意 addedNodes/removedNodes 是 NodeList 不是 Array，必须用 Array.from 转换
                for i in 0..records.length() {
                    let record = records.get(i);
                    if let Ok(added) = js_sys::Reflect::get(&record, &JsValue::from_str("addedNodes")) {
                        let arr = js_sys::Array::from(&added);
                        for j in 0..arr.length() {
                            if let Ok(node) = arr.get(j).dyn_into::<web_sys::Element>() {
                                attach_matching_in_node(&node);
                            }
                        }
                    }
                }
                prune_disconnected();
                // 兜底扫描未挂载的匹配元素（覆盖 Portal 包裹层内多层嵌套首次插入）
                if let Some(d) = web_sys::window().and_then(|w| w.document()) {
                    if let Ok(list) = d.query_selector_all(&format!("{LENS_SELECTOR}:not([data-gd-lens-mounted='true'])")) {
                        for i in 0..list.length() {
                            if let Some(n) = list.item(i) {
                                if let Ok(el) = n.dyn_into::<web_sys::Element>() {
                                    attach_or_update(&el);
                                }
                            }
                        }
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
    }

    scan_all();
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
