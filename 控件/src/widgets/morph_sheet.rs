use std::cell::RefCell;
use std::rc::Rc;

use leptos::html;
use leptos::portal::Portal;
use leptos::prelude::*;
use wasm_bindgen::closure::Closure;
use wasm_bindgen::JsCast;

use crate::base::i18n::t;
use crate::base::overlay::{OverlayHost, OverlayId, OverlayKind};

/// 胶囊到全屏抽拉弹簧参数（默认 B+A 融合液态曲线：mass=1, k=315, ζ=0.85）。
#[derive(Clone, Copy, Debug, PartialEq)]
pub struct MorphSpringSpec {
    pub stiffness: f64,
    pub damping: f64,
}

impl Default for MorphSpringSpec {
    fn default() -> Self {
        Self {
            stiffness: 315.0,
            damping: 30.17,
        }
    }
}

const MORPH_FLICK_PX_MS: f64 = 0.45;

#[derive(Clone, Copy)]
struct MorphRect {
    top: f64,
    right: f64,
    bottom: f64,
    left: f64,
    radius: f64,
}

impl Default for MorphRect {
    fn default() -> Self {
        Self {
            top: 560.0,
            right: 120.0,
            bottom: 18.0,
            left: 120.0,
            radius: 28.0,
        }
    }
}

#[derive(Clone, Copy)]
struct DragTrack {
    pointer_id: i32,
    start_x: f64,
    start_y: f64,
    last_y: f64,
    last_t: f64,
    velocity_y: f64,
    engaged: bool,
    from_grabber: bool,
}

struct MorphSpringState {
    p: f64,
    v: f64,
    target: f64,
    dragging: bool,
    running: bool,
    last_ts: f64,
    raf_id: Option<i32>,
    rect: MorphRect,
    raf_cb: Option<Closure<dyn FnMut(f64)>>,
}

impl MorphSpringState {
    fn new() -> Self {
        Self {
            p: 0.0,
            v: 0.0,
            target: 0.0,
            dragging: false,
            running: false,
            last_ts: 0.0,
            raf_id: None,
            rect: MorphRect::default(),
            raf_cb: None,
        }
    }
}

fn smoothstep(edge0: f64, edge1: f64, x: f64) -> f64 {
    let t = ((x - edge0) / (edge1 - edge0)).clamp(0.0, 1.0);
    t * t * (3.0 - 2.0 * t)
}

fn rk4_step(p: f64, v: f64, target: f64, dt: f64, spec: MorphSpringSpec) -> (f64, f64) {
    let accel = |pos: f64, vel: f64| -> f64 {
        -spec.stiffness * (pos - target) - spec.damping * vel
    };
    let k1p = v;
    let k1v = accel(p, v);
    let k2p = v + 0.5 * dt * k1v;
    let k2v = accel(p + 0.5 * dt * k1p, v + 0.5 * dt * k1v);
    let k3p = v + 0.5 * dt * k2v;
    let k3v = accel(p + 0.5 * dt * k2p, v + 0.5 * dt * k2v);
    let k4p = v + dt * k3v;
    let k4v = accel(p + dt * k3p, v + dt * k3v);
    let next_p = p + (dt / 6.0) * (k1p + 2.0 * k2p + 2.0 * k3p + k4p);
    let next_v = v + (dt / 6.0) * (k1v + 2.0 * k2v + 2.0 * k3v + k4v);
    (next_p, next_v)
}

fn viewport_height() -> f64 {
    web_sys::window()
        .and_then(|w| w.inner_height().ok())
        .and_then(|v| v.as_f64())
        .unwrap_or(720.0)
        .max(320.0)
}

fn measure_anchor_rect(root_el: &web_sys::HtmlElement, anchor_selector: Option<&str>) -> MorphRect {
    let dr = root_el.get_bounding_client_rect();
    let dw = dr.width().max(320.0);
    let dh = dr.height().max(320.0);

    if let Some(sel) = anchor_selector.filter(|s| !s.trim().is_empty()) {
        if let Some(br) = web_sys::window()
            .and_then(|w| w.document())
            .and_then(|d| d.query_selector(sel).ok().flatten())
            .map(|el| el.get_bounding_client_rect())
        {
            if br.width() > 24.0 && br.height() > 24.0 {
                return MorphRect {
                    top: (br.top() - dr.top()).max(0.0),
                    right: (dr.right() - br.right()).max(0.0),
                    bottom: (dr.bottom() - br.bottom()).max(0.0),
                    left: (br.left() - dr.left()).max(0.0),
                    radius: (br.height() * 0.5).clamp(18.0, 34.0),
                };
            }
        }
    }

    MorphRect {
        top: (dh - 84.0).max(0.0),
        right: dw * 0.14,
        bottom: 18.0,
        left: dw * 0.14,
        radius: 28.0,
    }
}

fn apply_morph_vars(
    root_el: &web_sys::HtmlElement,
    p: f64,
    rect: MorphRect,
    shell_selector: Option<&str>,
) {
    let pc = p.clamp(0.0, 1.0);
    let inv = 1.0 - pc;
    let top = rect.top * inv;
    let right = rect.right * inv;
    let bottom = rect.bottom * inv;
    let left = rect.left * inv;
    let radius = rect.radius * inv;
    let shell_alpha = smoothstep(0.0, 0.14, pc);
    let content_t = smoothstep(0.18, 0.74, pc);
    let content_y = 24.0 * (1.0 - content_t);
    let content_scale = 0.955 + 0.045 * content_t;
    let overshoot_scale = 1.0 + (p - 1.0).max(0.0) * 0.16;

    let style = root_el.style();
    let _ = style.set_property("--ms-p", &format!("{p:.4}"));
    let _ = style.set_property("--ms-p-clamped", &format!("{pc:.4}"));
    let _ = style.set_property("--ms-inset-top", &format!("{top:.2}px"));
    let _ = style.set_property("--ms-inset-right", &format!("{right:.2}px"));
    let _ = style.set_property("--ms-inset-bottom", &format!("{bottom:.2}px"));
    let _ = style.set_property("--ms-inset-left", &format!("{left:.2}px"));
    let _ = style.set_property("--ms-radius", &format!("{radius:.2}px"));
    let _ = style.set_property("--ms-shell-alpha", &format!("{shell_alpha:.4}"));
    let _ = style.set_property("--ms-content-alpha", &format!("{content_t:.4}"));
    let _ = style.set_property("--ms-content-y", &format!("{content_y:.2}px"));
    let _ = style.set_property("--ms-content-scale", &format!("{content_scale:.4}"));
    let _ = style.set_property("--ms-overshoot-scale", &format!("{overshoot_scale:.4}"));

    let sel = shell_selector
        .filter(|s| !s.trim().is_empty())
        .unwrap_or(".l-shell");
    if let Some(shell_el) = web_sys::window()
        .and_then(|w| w.document())
        .and_then(|d| d.query_selector(sel).ok().flatten())
        .and_then(|el| el.dyn_into::<web_sys::HtmlElement>().ok())
    {
        let anchor_fade = 1.0 - smoothstep(0.0, 0.22, pc);
        let anchor_bounce = (-p).clamp(0.0, 0.08);
        let s = shell_el.style();
        let _ = s.set_property("--gd-morph-p", &format!("{pc:.4}"));
        let _ = s.set_property("--gd-morph-anchor-fade", &format!("{anchor_fade:.4}"));
        let _ = s.set_property("--gd-morph-anchor-bounce", &format!("{anchor_bounce:.4}"));
        if pc > 0.001 {
            let _ = shell_el.set_attribute("data-morph-active", "1");
        } else {
            let _ = shell_el.remove_attribute("data-morph-active");
        }
    }
}

/// 液态弹簧抽拉全屏容器（MorphSheet）。
///
/// 从指定锚点胶囊（`anchor_selector`）的精确位置与圆角出发，经 RK4 物理弹簧形变展开为全屏面板；
/// 支持下拉跟手拖拽（含 `0.14×` 橡皮筋越界阻尼与松手速度守恒）、Esc 收起及底层壳体景深微缩。
#[component]
pub fn MorphSheet(
    #[prop(into, optional)] open: MaybeProp<bool>,
    #[prop(optional)] on_close: Option<Callback<()>>,
    /// 源胶囊 / 悬浮栏的 CSS 选择器（如 `".c-playerbar"`）；留空时默认从底部居中胶囊位置展开。
    #[prop(into, optional)] anchor_selector: Option<String>,
    /// 底层应用壳体的 CSS 选择器（默认 `".l-shell"`），用于同步写入景深微缩变量。
    #[prop(into, optional)] shell_selector: Option<String>,
    /// 外部跟手拖拽进度（可选，用于从底部锚点上拉时驱动连续预览）。
    #[prop(into, optional)] drag_progress: MaybeProp<Option<f64>>,
    /// 是否显示顶部下拉抓握条（默认 `true`）。
    #[prop(default = true)] show_grabber: bool,
    /// 是否允许下滑拖拽收起（默认 `true`）。
    #[prop(default = true)] drag_to_dismiss: bool,
    /// 自定义弹簧参数（默认 `stiffness=315, damping=30.17`）。
    #[prop(optional)] spring: Option<MorphSpringSpec>,
    #[prop(into, optional)] class: Option<String>,
    #[prop(optional)] children: Option<Children>,
) -> impl IntoView {
    let spec = spring.unwrap_or_default();
    let root_ref = NodeRef::<html::Div>::new();
    let surface_ref = NodeRef::<html::Div>::new();
    let grabber_ref = NodeRef::<html::Button>::new();

    let host = OverlayHost::use_or_provide();
    let layer = RwSignal::new(None::<OverlayId>);
    let closing = RwSignal::new(false);
    let local_drag_p = RwSignal::new(Option::<f64>::None);
    let release_vel = RwSignal::new(0.0f64);
    let drag_track = StoredValue::new_local(None::<DragTrack>);
    let spring_store = StoredValue::new_local(Rc::new(RefCell::new(MorphSpringState::new())));

    let anchor_sel = StoredValue::new_local(anchor_selector);
    let shell_sel = StoredValue::new_local(shell_selector);

    let is_open = Signal::derive(move || open.get().unwrap_or(false));
    let active_drag_p = Signal::derive(move || {
        local_drag_p
            .get()
            .or_else(|| drag_progress.get().flatten())
    });
    let is_dragging = Signal::derive(move || active_drag_p.get().is_some());

    let close = move || {
        if !is_open.get_untracked() {
            return;
        }
        if let Some(cb) = on_close {
            cb.run(());
        }
    };

    // 浮层栈注册（Esc 收起 + z-index 协调）
    Effect::new(move |_| {
        if is_open.get() || is_dragging.get() {
            if layer.get_untracked().is_none() {
                let id = host.push(OverlayKind::Sheet, Callback::new(move |_| close()));
                layer.set(Some(id));
            }
            if let Some(el) = surface_ref.get() {
                if let Some(id) = layer.get_untracked() {
                    host.bind(id, el.into());
                }
            }
        } else if let Some(id) = layer.get_untracked() {
            if !closing.get() {
                host.remove(id);
                layer.set(None);
            } else {
                host.mark_closing(id);
            }
        }
    });

    // RK4 弹簧驱动器
    Effect::new(move |_| {
        let open_now = is_open.get();
        let dp = active_drag_p.get();
        let Some(root_el) = root_ref.get() else {
            return;
        };
        let sp_rc = spring_store.with_value(Rc::clone);

        if let Some(p_val) = dp {
            let mut sp = sp_rc.borrow_mut();
            if let Some(id) = sp.raf_id.take() {
                if let Some(win) = web_sys::window() {
                    let _ = win.cancel_animation_frame(id);
                }
            }
            sp.running = false;
            if !sp.dragging {
                sp.rect = anchor_sel.with_value(|a| measure_anchor_rect(&root_el, a.as_deref()));
                sp.dragging = true;
            }
            sp.p = p_val;
            sp.v = 0.0;
            let rect = sp.rect;
            drop(sp);
            closing.set(false);
            shell_sel.with_value(|s| apply_morph_vars(&root_el, p_val, rect, s.as_deref()));
            return;
        }

        let target = if open_now { 1.0 } else { 0.0 };
        let rel_v = release_vel.get_untracked();
        if rel_v.abs() > 1e-6 {
            release_vel.set(0.0);
        }

        let needs_anim = {
            let mut sp = sp_rc.borrow_mut();
            let was_dragging = sp.dragging;
            sp.dragging = false;
            sp.target = target;
            if rel_v.abs() > 1e-6 {
                sp.v = rel_v;
            }
            if !was_dragging {
                sp.rect = anchor_sel.with_value(|a| measure_anchor_rect(&root_el, a.as_deref()));
            }
            let moving = (sp.p - target).abs() >= 0.0008 || sp.v.abs() >= 0.004;
            if !moving {
                if let Some(id) = sp.raf_id.take() {
                    if let Some(win) = web_sys::window() {
                        let _ = win.cancel_animation_frame(id);
                    }
                }
                sp.p = target;
                sp.v = 0.0;
                sp.running = false;
                let rect = sp.rect;
                drop(sp);
                closing.set(false);
                shell_sel.with_value(|s| apply_morph_vars(&root_el, target, rect, s.as_deref()));
                false
            } else {
                true
            }
        };

        if !needs_anim {
            return;
        }

        if open_now {
            closing.set(false);
        } else {
            drag_track.set_value(None);
            closing.set(true);
        }

        if sp_rc.borrow().running {
            return;
        }

        let sp_raf = Rc::clone(&sp_rc);
        let cb = Closure::<dyn FnMut(f64)>::new(move |ts: f64| {
            let Some(el) = root_ref.get_untracked() else {
                let mut sp = sp_raf.borrow_mut();
                sp.running = false;
                sp.raf_id = None;
                return;
            };

            let (p_now, rect, settled, target_now) = {
                let mut sp = sp_raf.borrow_mut();
                if sp.dragging || !sp.running {
                    return;
                }
                let dt = if sp.last_ts > 0.0 {
                    ((ts - sp.last_ts) / 1000.0).clamp(0.001, 0.032)
                } else {
                    1.0 / 60.0
                };
                sp.last_ts = ts;

                let h = dt * 0.5;
                let (p1, v1) = rk4_step(sp.p, sp.v, sp.target, h, spec);
                let (p2, v2) = rk4_step(p1, v1, sp.target, h, spec);
                sp.p = p2;
                sp.v = v2;

                let settled = (sp.p - sp.target).abs() < 0.0008 && sp.v.abs() < 0.004;
                if settled {
                    sp.p = sp.target;
                    sp.v = 0.0;
                    sp.running = false;
                    sp.raf_id = None;
                }
                (sp.p, sp.rect, settled, sp.target)
            };

            shell_sel.with_value(|s| apply_morph_vars(&el, p_now, rect, s.as_deref()));

            if settled {
                if target_now == 0.0 {
                    let _ = closing.try_set(false);
                }
                return;
            }

            if let Some(win) = web_sys::window() {
                let mut sp = sp_raf.borrow_mut();
                if let Some(ref f) = sp.raf_cb {
                    if let Ok(id) = win.request_animation_frame(f.as_ref().unchecked_ref()) {
                        sp.raf_id = Some(id);
                    }
                }
            }
        });

        if let Some(win) = web_sys::window() {
            let mut sp = sp_rc.borrow_mut();
            sp.running = true;
            sp.last_ts = 0.0;
            if let Ok(id) = win.request_animation_frame(cb.as_ref().unchecked_ref()) {
                sp.raf_id = Some(id);
                sp.raf_cb = Some(cb);
            } else {
                sp.running = false;
            }
        }
    });

    on_cleanup({
        let host = host;
        move || {
            spring_store.with_value(|rc| {
                let mut sp = rc.borrow_mut();
                if let Some(id) = sp.raf_id.take() {
                    if let Some(win) = web_sys::window() {
                        let _ = win.cancel_animation_frame(id);
                    }
                }
                sp.running = false;
                sp.raf_cb = None;
            });
            if let Some(id) = layer.get_untracked() {
                host.remove(id);
            }
        }
    });

    // 下拉跟手拖拽手势
    let update_drag = move |ev: &web_sys::PointerEvent| {
        if !drag_to_dismiss {
            return;
        }
        let Some(mut tr) = drag_track.get_value() else {
            return;
        };
        if ev.pointer_id() != tr.pointer_id {
            return;
        }
        let x = ev.client_x() as f64;
        let y = ev.client_y() as f64;
        let now = js_sys::Date::now();
        let dx = x - tr.start_x;
        let dy = y - tr.start_y;

        if !tr.engaged {
            if tr.from_grabber {
                if dy.abs() < 4.0 {
                    return;
                }
                tr.engaged = true;
            } else if dy > 10.0 && dy > dx.abs() * 1.35 {
                tr.engaged = true;
            } else if dx.abs() > 10.0 || dy < -10.0 {
                drag_track.set_value(None);
                return;
            } else {
                return;
            }
        }

        let dt = now - tr.last_t;
        if dt >= 4.0 {
            let inst_v = (y - tr.last_y) / dt;
            tr.velocity_y = tr.velocity_y * 0.4 + inst_v * 0.6;
            tr.last_t = now;
        }
        tr.last_y = y;
        drag_track.set_value(Some(tr));

        let travel = (viewport_height() * 0.72).max(320.0);
        let raw = 1.0 - dy / travel;
        let next_p = if raw > 1.0 {
            1.0 + ((raw - 1.0) * 0.14).min(0.08)
        } else if raw < 0.0 {
            (raw * 0.14).max(-0.08)
        } else {
            raw
        };
        local_drag_p.set(Some(next_p));
    };

    let finish_drag = move |cancelled: bool, pointer_id: i32| {
        let Some(tr) = drag_track.get_value() else {
            return;
        };
        if tr.pointer_id != pointer_id {
            return;
        }
        drag_track.set_value(None);
        local_drag_p.set(None);

        if cancelled {
            return;
        }
        if !tr.engaged {
            if tr.from_grabber {
                close();
            }
            return;
        }

        let vh = viewport_height();
        let travel = (vh * 0.72).max(320.0);
        let dy = (tr.last_y - tr.start_y).max(0.0);
        let threshold = (vh * 0.16).min(115.0);
        let recent = (js_sys::Date::now() - tr.last_t) < 110.0;
        let vel_p = if recent {
            (-tr.velocity_y * 1000.0 / travel).clamp(-6.0, 6.0)
        } else {
            0.0
        };
        release_vel.set(vel_p);
        let flick = recent && tr.velocity_y > MORPH_FLICK_PX_MS && dy > 16.0;

        if dy >= threshold || flick {
            close();
        }
    };

    let on_grabber_down = move |ev: web_sys::PointerEvent| {
        if !drag_to_dismiss || ev.button() != 0 || !is_open.get_untracked() {
            return;
        }
        ev.stop_propagation();
        ev.prevent_default();
        if let Some(el) = grabber_ref.get() {
            let _ = el.set_pointer_capture(ev.pointer_id());
        }
        let x = ev.client_x() as f64;
        let y = ev.client_y() as f64;
        drag_track.set_value(Some(DragTrack {
            pointer_id: ev.pointer_id(),
            start_x: x,
            start_y: y,
            last_y: y,
            last_t: js_sys::Date::now(),
            velocity_y: 0.0,
            engaged: false,
            from_grabber: true,
        }));
    };

    let children_store = StoredValue::new_local(children);
    let root_class = match class {
        Some(extra) if !extra.trim().is_empty() => format!("c-morph-sheet {extra}"),
        _ => "c-morph-sheet".to_string(),
    };

    view! {
        <Portal>
            <div
                class=root_class.clone()
                node_ref=root_ref
                data-open=move || if is_open.get() { "1" } else { "0" }
                data-dragging=move || is_dragging.get().then_some("1")
                data-state=move || {
                    if is_dragging.get() {
                        "dragging"
                    } else if is_open.get() {
                        "open"
                    } else if closing.get() {
                        "closing"
                    } else {
                        "closed"
                    }
                }
                aria-hidden=move || (!is_open.get() && !is_dragging.get()).then_some("true")
                inert=move || !is_open.get() && !is_dragging.get()
            >
                <div
                    class="c-morph-sheet__scrim"
                    aria-hidden="true"
                    on:pointerdown=move |_| close()
                ></div>
                <div
                    class="c-morph-sheet__surface"
                    node_ref=surface_ref
                    role="dialog"
                    aria-modal="true"
                    aria-label=move || t().sheet_label.to_string()
                    tabindex="-1"
                >
                    {show_grabber.then(|| view! {
                        <button
                            type="button"
                            class="c-morph-sheet__grabber"
                            node_ref=grabber_ref
                            aria-label=move || t().drag_close.to_string()
                            on:pointerdown=on_grabber_down
                            on:pointermove=move |ev| update_drag(&ev)
                            on:pointerup=move |ev| {
                                if let Some(el) = grabber_ref.get() {
                                    let _ = el.release_pointer_capture(ev.pointer_id());
                                }
                                finish_drag(false, ev.pointer_id());
                            }
                            on:pointercancel=move |ev| {
                                if let Some(el) = grabber_ref.get() {
                                    let _ = el.release_pointer_capture(ev.pointer_id());
                                }
                                finish_drag(true, ev.pointer_id());
                            }
                        >
                            <span></span>
                        </button>
                    })}
                    <div class="c-morph-sheet__body">
                        {children_store.try_update_value(|c| c.take()).flatten().map(|c| c())}
                    </div>
                </div>
            </div>
        </Portal>
    }
}
