use std::cell::{Cell, RefCell};

use wasm_bindgen::prelude::*;
use wasm_bindgen::JsCast;
use web_sys::{AddEventListenerOptions, Document, Element, WheelEvent};

/// 外层滚动画布仍在惯性滑行时，经过内嵌滚动区让出控制权的保护窗口（ms）。
const OUTER_COAST_MS: f64 = 320.0;
/// 内嵌滚动区刚刚发生实质位移后，触顶/触底的短暂防误触缓冲（ms）。
const INNER_EDGE_LATCH_MS: f64 = 220.0;
/// 正在操作同一内嵌滚动区时的连续滚动会话窗口（ms）。
const INNER_SESSION_MS: f64 = 420.0;

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub(crate) enum WheelAction {
    /// 外层正在滑行中掠过内嵌区：转交外层滚动，避免中途截胡。
    ForwardToOuter,
    /// 内嵌区在当前方向仍有余量且可滚动：交给浏览器原生滚动内嵌区。
    NativeInner,
    /// 正在连续滚动内嵌区并刚刚撞墙：短暂兜住一次，避免余波把整页甩走。
    HoldEdge,
    /// 内嵌区已到边界且非刚撞墙：允许平滑交还外层继续滚。
    ChainToOuter,
}

pub(crate) fn decide_wheel_routing(
    outer_wheel_age_ms: f64,
    inner_moved_age_ms: f64,
    same_inner_engaged: bool,
    can_inner_scroll_dir: bool,
) -> WheelAction {
    if outer_wheel_age_ms < OUTER_COAST_MS && !same_inner_engaged {
        return WheelAction::ForwardToOuter;
    }
    if can_inner_scroll_dir {
        return WheelAction::NativeInner;
    }
    if inner_moved_age_ms < INNER_EDGE_LATCH_MS {
        return WheelAction::HoldEdge;
    }
    WheelAction::ChainToOuter
}

pub(crate) fn can_scroll_vertical(scroll_top: f64, client_h: f64, scroll_h: f64, dy: f64) -> bool {
    if scroll_h <= client_h + 1.0 {
        return false;
    }
    if dy < 0.0 {
        scroll_top > 0.5
    } else if dy > 0.0 {
        scroll_top + client_h < scroll_h - 1.5
    } else {
        false
    }
}

fn now_ms() -> f64 {
    js_sys::Date::now()
}

fn is_overlay_boundary(el: &Element) -> bool {
    el.matches(
        ".c-modal, .c-dialog, .c-sheet, .c-drawer, .c-menu, .c-pop, .c-expand-card, \
         .c-combobox__panel, .c-tokenfield__panel, .c-datepicker__panel, \
         .c-toolbarcustom, [role=\"dialog\"], [role=\"menu\"]",
    )
    .unwrap_or(false)
}

fn is_vertically_scrollable(el: &Element, win: &web_sys::Window) -> bool {
    let ch = el.client_height();
    let sh = el.scroll_height();
    if ch <= 0 || sh <= ch + 1 {
        return false;
    }
    let Ok(Some(style)) = win.get_computed_style(el) else {
        return false;
    };
    let Ok(oy) = style.get_property_value("overflow-y") else {
        return false;
    };
    matches!(oy.trim(), "auto" | "scroll" | "overlay")
}

/// 沿着事件目标向上查找「最近的内嵌滚动区」和「外层滚动区」。
/// 一旦遇到 Portal 浮层边界就立即停止，确保弹窗/菜单的 `overscroll-behavior: contain` 丝毫不受影响。
fn find_scroll_pair(target: &Element, win: &web_sys::Window) -> (Option<Element>, Option<Element>) {
    let mut first: Option<Element> = None;
    let mut second: Option<Element> = None;
    let mut cur = Some(target.clone());

    while let Some(el) = cur {
        if is_overlay_boundary(&el) {
            return (None, None);
        }
        if is_vertically_scrollable(&el, win) {
            if first.is_none() {
                first = Some(el.clone());
            } else {
                second = Some(el.clone());
                break;
            }
        }
        cur = el.parent_element();
    }

    (first, second)
}

fn wheel_delta_px(ev: &WheelEvent, outer: &Element) -> f64 {
    match ev.delta_mode() {
        1 => ev.delta_y() * 16.0,
        2 => ev.delta_y() * (outer.client_height() as f64 * 0.85),
        _ => ev.delta_y(),
    }
}

#[derive(Default)]
struct GuardState {
    last_outer_ms: f64,
    last_inner_wheel_ms: f64,
    last_inner_moved_ms: f64,
    active_inner: Option<Element>,
    clicked_inner: Option<Element>,
    outer_frac_y: f64,
}

impl GuardState {
    fn new() -> Self {
        Self {
            last_outer_ms: -10_000.0,
            last_inner_wheel_ms: -10_000.0,
            last_inner_moved_ms: -10_000.0,
            active_inner: None,
            clicked_inner: None,
            outer_frac_y: 0.0,
        }
    }
}

thread_local! {
    static INSTALLED: Cell<bool> = const { Cell::new(false) };
    static STATE: RefCell<GuardState> = RefCell::new(GuardState::new());
}

/// 全局注册一次嵌套滚轮协调器，避免页面内嵌的局部滚动区（表格 / 树 / 列表 / 分栏预览）
/// 在外层滚动画布惯性经过时中途截胡或触顶/触底锁死外层页面滚动。
pub fn install(doc: &Document) {
    let already = INSTALLED.with(|flag| {
        if flag.get() {
            true
        } else {
            flag.set(true);
            false
        }
    });
    if already {
        return;
    }

    let doc_el: web_sys::EventTarget = doc.clone().into();

    // pointerdown：点击内嵌滚动区立即解锁其主动滚动权；点击外层区域时清空之。
    {
        let cb = Closure::<dyn FnMut(web_sys::Event)>::new(move |ev: web_sys::Event| {
            let Some(win) = web_sys::window() else { return };
            let Some(target) = ev.target().and_then(|t| t.dyn_into::<Element>().ok()) else {
                return;
            };
            let (first, second) = find_scroll_pair(&target, &win);
            STATE.with(|cell| {
                let mut st = cell.borrow_mut();
                if second.is_some() {
                    st.clicked_inner = first;
                    st.last_outer_ms = -10_000.0;
                } else {
                    st.clicked_inner = None;
                }
            });
        });
        let opts = AddEventListenerOptions::new();
        opts.set_capture(true);
        opts.set_passive(true);
        let _ = doc_el.add_event_listener_with_callback_and_add_event_listener_options(
            "pointerdown",
            cb.as_ref().unchecked_ref(),
            &opts,
        );
        cb.forget();
    }

    // wheel：协调嵌套垂直滚动链（非 passive 才能在惯性掠过时 preventDefault 并稳步转交外层）。
    {
        let cb = Closure::<dyn FnMut(WheelEvent)>::new(move |ev: WheelEvent| {
            if ev.ctrl_key() || ev.meta_key() || ev.shift_key() || ev.default_prevented() {
                return;
            }
            let dy = ev.delta_y();
            let dx = ev.delta_x();
            if dy.abs() < 0.01 || dx.abs() > dy.abs() * 1.2 {
                return;
            }
            let Some(win) = web_sys::window() else { return };
            let Some(target) = ev.target().and_then(|t| t.dyn_into::<Element>().ok()) else {
                return;
            };

            let (first, second) = find_scroll_pair(&target, &win);
            let now = now_ms();

            let Some(inner) = first else {
                return;
            };
            let Some(outer) = second else {
                // 仅有一层滚动容器（外层页面自身）：刷新外层滑行计时并解除旧的点击锁定。
                STATE.with(|cell| {
                    let mut st = cell.borrow_mut();
                    st.last_outer_ms = now;
                    st.clicked_inner = None;
                });
                return;
            };

            let dy_px = wheel_delta_px(&ev, &outer);
            let can_inner = can_scroll_vertical(
                inner.scroll_top() as f64,
                inner.client_height() as f64,
                inner.scroll_height() as f64,
                dy_px,
            );

            let action = STATE.with(|cell| {
                let st = cell.borrow();
                let same_active = st.active_inner.as_ref().is_some_and(|a| a == &inner)
                    && (now - st.last_inner_wheel_ms) < INNER_SESSION_MS;
                let same_clicked = st.clicked_inner.as_ref().is_some_and(|c| c == &inner);
                decide_wheel_routing(
                    now - st.last_outer_ms,
                    now - st.last_inner_moved_ms,
                    same_active || same_clicked,
                    can_inner,
                )
            });

            match action {
                WheelAction::ForwardToOuter => {
                    ev.prevent_default();
                    let step = STATE.with(|cell| {
                        let mut st = cell.borrow_mut();
                        st.last_outer_ms = now;
                        st.active_inner = None;
                        let total = st.outer_frac_y + dy_px;
                        let whole = total.trunc();
                        st.outer_frac_y = total - whole;
                        whole as i32
                    });
                    if step != 0 {
                        outer.set_scroll_top(outer.scroll_top() + step);
                    }
                }
                WheelAction::HoldEdge => {
                    ev.prevent_default();
                    STATE.with(|cell| {
                        let mut st = cell.borrow_mut();
                        st.last_inner_wheel_ms = now;
                    });
                }
                WheelAction::NativeInner => {
                    STATE.with(|cell| {
                        let mut st = cell.borrow_mut();
                        st.active_inner = Some(inner);
                        st.last_inner_wheel_ms = now;
                        st.last_inner_moved_ms = now;
                        st.outer_frac_y = 0.0;
                    });
                }
                WheelAction::ChainToOuter => {
                    STATE.with(|cell| {
                        let mut st = cell.borrow_mut();
                        st.last_outer_ms = now;
                        st.active_inner = None;
                    });
                }
            }
        });
        let opts = AddEventListenerOptions::new();
        opts.set_capture(true);
        opts.set_passive(false);
        let _ = doc_el.add_event_listener_with_callback_and_add_event_listener_options(
            "wheel",
            cb.as_ref().unchecked_ref(),
            &opts,
        );
        cb.forget();
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn outer_coast_yields_nested_scroller_to_page() {
        assert_eq!(
            decide_wheel_routing(80.0, 900.0, false, true),
            WheelAction::ForwardToOuter
        );
    }

    #[test]
    fn clicked_or_engaged_inner_scrolls_even_during_coast() {
        assert_eq!(
            decide_wheel_routing(50.0, 100.0, true, true),
            WheelAction::NativeInner
        );
    }

    #[test]
    fn idle_hover_engages_inner_scroller() {
        assert_eq!(
            decide_wheel_routing(400.0, 900.0, false, true),
            WheelAction::NativeInner
        );
    }

    #[test]
    fn edge_latch_prevents_flick_spillover_then_chains() {
        assert_eq!(
            decide_wheel_routing(500.0, 100.0, true, false),
            WheelAction::HoldEdge
        );
        assert_eq!(
            decide_wheel_routing(500.0, 300.0, false, false),
            WheelAction::ChainToOuter
        );
    }

    #[test]
    fn can_scroll_vertical_respects_bounds() {
        assert!(!can_scroll_vertical(0.0, 300.0, 300.0, 40.0));
        assert!(!can_scroll_vertical(0.0, 300.0, 600.0, -40.0));
        assert!(can_scroll_vertical(0.0, 300.0, 600.0, 40.0));
        assert!(!can_scroll_vertical(300.0, 300.0, 600.0, 40.0));
        assert!(can_scroll_vertical(300.0, 300.0, 600.0, -40.0));
    }
}
