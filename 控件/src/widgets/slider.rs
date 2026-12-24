use leptos::html;
use leptos::prelude::*;
use wasm_bindgen::JsCast;

/// 将连续滑块位置 `pos`（0..=1）吸附到最近的 `ticks` 刻度点（若距离 <= `threshold`）。
pub(crate) fn snap_pos_to_ticks(pos: f64, lo: f64, hi: f64, ticks: &[f64], threshold: f64) -> f64 {
    let span = hi - lo;
    if !pos.is_finite() || !span.is_finite() || span <= 0.0 || ticks.is_empty() || threshold <= 0.0 {
        return pos.clamp(0.0, 1.0);
    }
    let mut best_p = pos.clamp(0.0, 1.0);
    let mut best_d = threshold;
    for &tk in ticks {
        if !tk.is_finite() || tk < lo - 1e-9 || tk > hi + 1e-9 {
            continue;
        }
        let tp = ((tk - lo) / span).clamp(0.0, 1.0);
        let d = (pos - tp).abs();
        if d <= best_d {
            best_d = d;
            best_p = tp;
        }
    }
    best_p
}

#[component]
pub fn Slider(
    #[prop(into, optional)] value: MaybeProp<f64>,
    #[prop(into, optional)] min: MaybeProp<f64>,
    #[prop(into, optional)] max: MaybeProp<f64>,
    #[prop(into, optional)] step: MaybeProp<f64>,
    /// 可选吸附刻度值列表：在轨道下方绘制竖向小刻线（对齐 SwiftUI 27 吸附提示）。
    #[prop(into, optional)] ticks: MaybeProp<Vec<f64>>,
    /// 传入 `ticks` 时是否启用磁吸吸附（默认 `true`）。
    #[prop(into, optional)] snap_to_ticks: MaybeProp<bool>,
    /// 磁吸半径（占 `(max - min)` 的比例，默认 `0.035`）。
    #[prop(into, optional)] snap_threshold: MaybeProp<f64>,
    #[prop(into, optional)] label: String,
    #[prop(into, optional)] disabled: MaybeProp<bool>,
    #[prop(optional)] on_input: Option<Callback<f64>>,
    #[prop(optional)] on_change: Option<Callback<f64>>,
    #[prop(optional)] on_cancel: Option<Callback<()>>,
) -> impl IntoView {
    let slider_ref = NodeRef::<html::Div>::new();
    let track_ref = NodeRef::<html::Div>::new();
    let dragging = RwSignal::new(false);
    // 无极拖拽视觉位置（0.0..=1.0）；松手后清空，拇指自动平滑归位到最近的量化 step 数值。
    let drag_pos = RwSignal::new(Option::<f64>::None);
    let last_emitted = StoredValue::new_local(Option::<f64>::None);
    let active_pointer = StoredValue::new_local(Option::<i32>::None);

    let min_val = move || {
        let v = min.get().unwrap_or(0.0);
        if v.is_finite() { v } else { 0.0 }
    };
    let max_val = move || {
        let lo = min_val();
        let hi = max.get().unwrap_or(100.0);
        if !hi.is_finite() || hi <= lo {
            lo + 100.0
        } else {
            hi
        }
    };
    let step_val = move || {
        let s = step.get().unwrap_or(1.0);
        if !s.is_finite() || s <= 0.0 {
            1.0
        } else {
            s
        }
    };
    let is_disabled = move || disabled.get().unwrap_or(false);

    // 拖拽途中若控件变为禁用，立即终止拖拽并通知取消，避免外部预览态残留
    Effect::new(move |_| {
        if is_disabled() && dragging.get_untracked() {
            if let (Some(el), Some(pid)) = (slider_ref.get_untracked(), active_pointer.get_value()) {
                let _ = el.release_pointer_capture(pid);
            }
            active_pointer.set_value(None);
            last_emitted.set_value(None);
            dragging.set(false);
            drag_pos.set(None);
            if let Some(cb) = on_cancel {
                cb.run(());
            }
        }
    });

    let quantize = move |next: f64| {
        let lo = min_val();
        let hi = max_val();
        let st = step_val();
        if !next.is_finite() {
            return lo;
        }
        let steps = ((next - lo) / st).round();
        let q = (lo + steps * st).clamp(lo, hi);
        (q * 1_000_000.0).round() / 1_000_000.0
    };
    let raw = move || {
        let lo = min_val();
        let hi = max_val();
        if let Some(p) = drag_pos.get() {
            return quantize(lo + p * (hi - lo));
        }
        let v = value.get().unwrap_or(lo);
        if v.is_finite() {
            v.clamp(lo, hi)
        } else {
            lo
        }
    };
    let pos = move || {
        if let Some(p) = drag_pos.get() {
            return p.clamp(0.0, 1.0);
        }
        let lo = min_val();
        let hi = max_val();
        ((raw() - lo) / (hi - lo)).clamp(0.0, 1.0)
    };
    let snap_enabled = move || snap_to_ticks.get().unwrap_or(true);
    let snap_radius = move || {
        let r = snap_threshold.get().unwrap_or(0.035);
        if r.is_finite() && r > 0.0 { r.min(0.25) } else { 0.035 }
    };
    let normalize_ticks = move || {
        let lo = min_val();
        let hi = max_val();
        let span = hi - lo;
        let Some(raw_ticks) = ticks.get() else {
            return Vec::<(f64, f64)>::new();
        };
        let mut out: Vec<(f64, f64)> = raw_ticks
            .into_iter()
            .filter(|v| v.is_finite() && *v >= lo - 1e-9 && *v <= hi + 1e-9)
            .map(|v| {
                let p = ((v - lo) / span).clamp(0.0, 1.0);
                (v.clamp(lo, hi), p)
            })
            .collect();
        out.sort_by(|a, b| a.1.partial_cmp(&b.1).unwrap_or(std::cmp::Ordering::Equal));
        out.dedup_by(|a, b| (a.1 - b.1).abs() < 1e-4);
        out
    };
    let calc_pos_from_x = move |x: f64| -> Option<f64> {
        let el = track_ref.get_untracked()?;
        let r = el.get_bounding_client_rect();
        if r.width() <= 0.0 {
            return None;
        }
        let raw_p = ((x - r.left()) / r.width()).clamp(0.0, 1.0);
        if snap_enabled() {
            if let Some(raw_ticks) = ticks.get_untracked() {
                if !raw_ticks.is_empty() {
                    return Some(snap_pos_to_ticks(raw_p, min_val(), max_val(), &raw_ticks, snap_radius()));
                }
            }
        }
        Some(raw_p)
    };
    let value_from_pos = move |p: f64| {
        let lo = min_val();
        let hi = max_val();
        let cp = p.clamp(0.0, 1.0);
        if snap_enabled() {
            if let Some(raw_ticks) = ticks.get_untracked() {
                let snapped_p = snap_pos_to_ticks(cp, lo, hi, &raw_ticks, snap_radius());
                if (snapped_p - cp).abs() <= 1e-6 {
                    // 精确吸附到刻度本身，不被 step 误差偏移
                    if let Some(&tk) = raw_ticks.iter().find(|&&v| v.is_finite() && (((v - lo) / (hi - lo)).clamp(0.0, 1.0) - snapped_p).abs() < 1e-5) {
                        return tk.clamp(lo, hi);
                    }
                }
            }
        }
        quantize(lo + cp * (hi - lo))
    };
    let commit = move |next: f64| {
        let q = quantize(next);
        if let Some(cb) = on_input {
            cb.run(q);
        }
        if let Some(cb) = on_change {
            cb.run(q);
        }
    };
    let cancel_drag = move || {
        if !dragging.get_untracked() {
            return;
        }
        if let (Some(el), Some(pid)) = (slider_ref.get_untracked(), active_pointer.get_value()) {
            let _ = el.release_pointer_capture(pid);
        }
        active_pointer.set_value(None);
        last_emitted.set_value(None);
        dragging.set(false);
        drag_pos.set(None);
        if let Some(cb) = on_cancel {
            cb.run(());
        }
    };

    view! {
        <div
            class="c-slider"
            node_ref=slider_ref
            role="slider"
            tabindex=move || if is_disabled() { "-1" } else { "0" }
            aria-label=label
            aria-valuemin=move || min_val().to_string()
            aria-valuemax=move || max_val().to_string()
            aria-valuenow=move || raw().to_string()
            aria-disabled=move || is_disabled().then_some("true")
            data-dragging=move || dragging.get().then_some("1")
            style=move || {
                let p = pos();
                let rf = (p * 12.0).min((1.0 - p) * 12.0).min(1.0);
                let s = if dragging.get() { 1.60 } else { 1.0 };
                format!("--p:{p};--rf:{rf};--thumb-s:{s}")
            }
            on:pointerdown=move |ev: web_sys::PointerEvent| {
                if ev.button() != 0 || is_disabled() {
                    return;
                }
                ev.prevent_default();
                ev.stop_propagation();
                let pid = ev.pointer_id();
                if let Some(el) = slider_ref.get_untracked() {
                    let _ = el.set_pointer_capture(pid);
                } else if let Some(target) = ev.current_target() {
                    if let Ok(el) = target.dyn_into::<web_sys::Element>() {
                        let _ = el.set_pointer_capture(pid);
                    }
                }
                active_pointer.set_value(Some(pid));
                dragging.set(true);
                if let Some(p) = calc_pos_from_x(ev.client_x() as f64) {
                    drag_pos.set(Some(p));
                    let q = value_from_pos(p);
                    last_emitted.set_value(Some(q));
                    if let Some(cb) = on_input {
                        cb.run(q);
                    }
                }
            }
            on:pointermove=move |ev: web_sys::PointerEvent| {
                if !dragging.get_untracked() || active_pointer.get_value() != Some(ev.pointer_id()) {
                    return;
                }
                if let Some(p) = calc_pos_from_x(ev.client_x() as f64) {
                    drag_pos.set(Some(p));
                    let q = value_from_pos(p);
                    let changed = last_emitted
                        .get_value()
                        .map_or(true, |prev| (q - prev).abs() > f64::EPSILON);
                    if changed {
                        last_emitted.set_value(Some(q));
                        if let Some(cb) = on_input {
                            cb.run(q);
                        }
                    }
                }
            }
            on:pointerup=move |ev: web_sys::PointerEvent| {
                if !dragging.get_untracked() || active_pointer.get_value() != Some(ev.pointer_id()) {
                    return;
                }
                let pid = ev.pointer_id();
                if let Some(el) = slider_ref.get_untracked() {
                    let _ = el.release_pointer_capture(pid);
                }
                let final_p = calc_pos_from_x(ev.client_x() as f64)
                    .or_else(|| drag_pos.get_untracked());
                let final_v = final_p
                    .map(&value_from_pos)
                    .unwrap_or_else(raw);
                let changed = last_emitted
                    .get_value()
                    .map_or(true, |prev| (final_v - prev).abs() > f64::EPSILON);
                active_pointer.set_value(None);
                last_emitted.set_value(None);
                dragging.set(false);
                drag_pos.set(None);
                if changed {
                    if let Some(cb) = on_input {
                        cb.run(final_v);
                    }
                }
                if let Some(cb) = on_change {
                    cb.run(final_v);
                }
            }
            on:pointercancel=move |ev: web_sys::PointerEvent| {
                if active_pointer.get_value() == Some(ev.pointer_id()) {
                    cancel_drag();
                }
            }
            on:lostpointercapture=move |ev: web_sys::PointerEvent| {
                if dragging.get_untracked() && active_pointer.get_value() == Some(ev.pointer_id()) {
                    cancel_drag();
                }
            }
            on:keydown=move |ev: web_sys::KeyboardEvent| {
                if is_disabled() {
                    return;
                }
                let lo = min_val();
                let hi = max_val();
                let st = step_val();
                let next = match ev.key().as_str() {
                    "ArrowLeft" | "ArrowDown" => raw() - st,
                    "ArrowRight" | "ArrowUp" => raw() + st,
                    "PageDown" => raw() - (hi - lo) / 10.0,
                    "PageUp" => raw() + (hi - lo) / 10.0,
                    "Home" => lo,
                    "End" => hi,
                    _ => return,
                };
                ev.prevent_default();
                commit(next);
            }
        >
            <div class="c-slider__track" node_ref=track_ref>
                <div class="c-slider__fill"></div>
            </div>
            {move || {
                let list = normalize_ticks();
                (!list.is_empty()).then(|| {
                    view! {
                        <div class="c-slider__ticks" aria-hidden="true">
                            {list
                                .into_iter()
                                .map(|(_val, tp)| {
                                    let active = move || (pos() - tp).abs() <= 0.008;
                                    view! {
                                        <span
                                            class="c-slider__tick"
                                            data-active=move || active().then_some("1")
                                            style=format!("--tick-p:{tp:.6}")
                                        ></span>
                                    }
                                })
                                .collect_view()}
                        </div>
                    }
                })
            }}
            <div class="c-slider__thumb">
                <div class="c-slider__mask"></div>
            </div>
        </div>
    }
}

#[cfg(test)]
mod tests {
    use super::snap_pos_to_ticks;

    #[test]
    fn snap_pulls_inside_threshold_and_leaves_outside_alone() {
        assert!((snap_pos_to_ticks(0.52, 0.0, 100.0, &[0.0, 50.0, 100.0], 0.035) - 0.5).abs() < 1e-9);
        assert!((snap_pos_to_ticks(0.60, 0.0, 100.0, &[0.0, 50.0, 100.0], 0.035) - 0.60).abs() < 1e-9);
        assert!((snap_pos_to_ticks(0.02, 0.0, 100.0, &[0.0, 50.0, 100.0], 0.035) - 0.0).abs() < 1e-9);
        assert!((snap_pos_to_ticks(0.98, 0.0, 100.0, &[0.0, 50.0, 100.0], 0.035) - 1.0).abs() < 1e-9);
    }
}
