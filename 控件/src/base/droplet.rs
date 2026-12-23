//! 四段内切圆弧水滴曲线与共享 `ResizeObserver` 单例 hook。
//!
//! 纯圆（1:1，`Δ <= 1e-6`）与长胶囊/圆头胶囊共用同一套曲线公式：1:1 时 `P=0` 的极限退化为
//! 四段同圆劣弧（等价精确圆），这里直接输出 `circle(50% at 50% 50%)`；其余输出四段精确 SVG 劣弧
//! `path('M ... A R R ... A r r ...')`。`--droplet-clip` 写在宿主行内样式，`.c-capsule::before/::after`
//! 与 `.g-glass-surface` 镜片统一消费同一个变量，彻底消除多边形折线与高光曲线错位。

use std::cell::RefCell;

use leptos::prelude::*;
use wasm_bindgen::{JsCast, JsValue};

thread_local! {
    static SHARED_RO: RefCell<Option<js_sys::Object>> = const { RefCell::new(None) };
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

fn method_fn(obj: &js_sys::Object, name: &str) -> Option<js_sys::Function> {
    js_sys::Reflect::get(obj, &JsValue::from_str(name))
        .ok()?
        .dyn_into::<js_sys::Function>()
        .ok()
}

fn fmt_num(v: f64) -> String {
    let rounded = (v * 1000.0).round() / 1000.0;
    if rounded == 0.0 {
        return "0".to_string();
    }
    format!("{rounded}")
}

/// 计算 CSS `clip-path` 值：1:1 为 `circle(50% at 50% 50%)`，非 1:1 为四段内切圆弧 `path('...')`。
pub fn droplet_clip_value(w: f64, h: f64) -> String {
    if !(w > 0.0 && h > 0.0 && w.is_finite() && h.is_finite()) {
        return "inset(0 round var(--r-pill))".to_string();
    }
    let (l, s, horizontal) = if w >= h { (w, h, true) } else { (h, w, false) };
    let a = l / 2.0;
    let b = s / 2.0;
    let delta = a - b;
    if delta <= 1e-6 {
        return "circle(50% at 50% 50%)".to_string();
    }
    let p = 0.06 * b * (delta / (0.32 * b)).tanh();
    if p <= 1e-9 {
        return "circle(50% at 50% 50%)".to_string();
    }
    let r = b - p;
    let d = a - r;
    let radius_side = b + delta + (delta * delta) / (2.0 * p);
    let sin_a = (d / (radius_side - r)).clamp(-1.0, 1.0);
    let cos_a = (1.0 - sin_a * sin_a).max(0.0).sqrt();
    let tx = d + r * sin_a;
    let ty = -r * cos_a;

    let to_local = |x: f64, y: f64| -> (f64, f64) {
        if horizontal {
            (x + w / 2.0, y + h / 2.0)
        } else {
            // 竖向胶囊：主坐标系所有点 (x, y) 旋转 90° 为 (-y, x)，sweep 仍为 1
            (-y + w / 2.0, x + h / 2.0)
        }
    };

    let t_tl = to_local(-tx, ty);
    let t_tr = to_local(tx, ty);
    let t_br = to_local(tx, -ty);
    let t_bl = to_local(-tx, -ty);
    let rs = fmt_num(radius_side);
    let rs_s = rs.clone();

    format!(
        "path('M {} {} A {} {} 0 0 1 {} {} A {} {} 0 0 1 {} {} A {} {} 0 0 1 {} {} A {} {} 0 0 1 {} {} Z')",
        fmt_num(t_tl.0),
        fmt_num(t_tl.1),
        rs,
        rs_s,
        fmt_num(t_tr.0),
        fmt_num(t_tr.1),
        fmt_num(r),
        fmt_num(r),
        fmt_num(t_br.0),
        fmt_num(t_br.1),
        fmt_num(radius_side),
        fmt_num(radius_side),
        fmt_num(t_bl.0),
        fmt_num(t_bl.1),
        fmt_num(r),
        fmt_num(r),
        fmt_num(t_tl.0),
        fmt_num(t_tl.1),
    )
}

fn element_size(el: &web_sys::Element) -> (f64, f64) {
    if let Some(html) = el.dyn_ref::<web_sys::HtmlElement>() {
        let w = html.offset_width();
        let h = html.offset_height();
        if w > 0 && h > 0 {
            return (w as f64, h as f64);
        }
    }
    let rect = el.get_bounding_client_rect();
    (rect.width(), rect.height())
}

fn apply_to_element(el: &web_sys::Element) {
    let (w, h) = element_size(el);
    if w <= 0.0 || h <= 0.0 {
        return;
    }
    if let Some(html) = el.dyn_ref::<web_sys::HtmlElement>() {
        let _ = html.style().set_property("--droplet-clip", &droplet_clip_value(w, h));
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
/// 首次 Effect 立即同步写一次 `--droplet-clip`，避免首帧后闪烁。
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
    }

    #[test]
    fn droplet_horizontal_has_four_tangent_arcs() {
        let s = droplet_clip_value(112.0, 34.0);
        assert!(s.starts_with("path('M "));
        assert_eq!(s.matches(" A ").count(), 4);
        assert!(!s.contains("Q"));
        // 端头半径 r < b=17，侧弧 R 远大于 17
        assert!(s.contains("A 15.98 15.98"));
    }

    #[test]
    fn droplet_vertical_rotates_points_not_curve() {
        let s = droplet_clip_value(34.0, 112.0);
        assert_eq!(s.matches(" A ").count(), 4);
        // 最高点 x 在左侧内缩处（切点在顶部 y=1.041），竖向起点应为 (32.959, 15.166)
        assert!(s.starts_with("path('M 32.959 15.166 "));
    }
}
