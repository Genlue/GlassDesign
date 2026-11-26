use std::cell::{Cell, RefCell};
use std::rc::Rc;

use leptos::html;
use leptos::portal::Portal;
use leptos::prelude::*;
use leptos::reactive::owner::LocalStorage;
use wasm_bindgen::closure::Closure;
use wasm_bindgen::JsCast;

use crate::base::anchor::ResizeObserverHandle;
use crate::base::i18n::t;
use crate::base::icon::{Icon, IconName};
use crate::base::id::next_id;
use crate::base::overlay::{
    active_element, first_focusable, focus_is_free, listen_document, listen_window, schedule,
    ExitGate, GlobalListener, OverlayHost, OverlayId, OverlayKind, ParentScope,
};
use crate::base::scrollbar::{attach as attach_scrollbar, ScrollbarHandle};

const EDGE: f64 = 8.0;
const DEFAULT_OPEN_DELAY_MS: u32 = 180;
const DEFAULT_CLOSE_DELAY_MS: u32 = 160;
const DEFAULT_MAX_HEIGHT: f64 = 420.0;

/// 触发原位扩展的交互方式。
#[derive(Clone, Copy, PartialEq, Eq, Default, Debug)]
pub enum ExpandTrigger {
    /// 悬停触发：移入延迟展开，移出触发点与面板后延迟收起；支持键盘触发兜底与 Esc。
    #[default]
    Hover,
    /// 点击触发：点击切换展开/收起；点外部、Esc 或关闭按钮收起。
    Click,
    /// 悬停预览 + 点击锁定：悬停展开；点击触发器或锁定按钮后固定常驻，点外部或 Esc 收起。
    Both,
}

/// 原位扩展的锚定原点：展开面板直接从触发器所在的原位边缘向空间侧伸展。
#[derive(Clone, Copy, PartialEq, Eq, Default, Debug)]
pub enum ExpandOrigin {
    /// 贴紧触发器左上角，向右下方原位展开（空间不足时自动翻转/夹取进视口）。
    #[default]
    TopStart,
    /// 贴紧触发器右上角，向左下方原位展开。
    TopEnd,
    /// 贴紧触发器左下角，向右上方原位展开。
    BottomStart,
    /// 贴紧触发器右下角，向左上方原位展开。
    BottomEnd,
    /// 以触发器中心为原点向四周对称展开。
    Center,
}

/// 扩展面板的材质风格。
#[derive(Clone, Copy, PartialEq, Eq, Default, Debug)]
pub enum ExpandSurface {
    /// 浮层重磨砂（`.c-glass-sheet`，默认）。
    #[default]
    Sheet,
    /// 面板中磨砂（`.c-glass-panel`）。
    Panel,
    /// 实心抬升面（适合极高密度文本或退化纯色背景）。
    Solid,
}

impl ExpandSurface {
    fn class(self) -> &'static str {
        match self {
            Self::Sheet => "c-expand-card__surface c-glass-sheet",
            Self::Panel => "c-expand-card__surface c-glass-panel",
            Self::Solid => "c-expand-card__surface c-expand-card__surface--solid",
        }
    }
}

#[derive(Clone, Copy, Debug, PartialEq)]
struct Rect {
    left: f64,
    top: f64,
    width: f64,
    height: f64,
}

impl Rect {
    fn right(self) -> f64 {
        self.left + self.width
    }

    fn bottom(self) -> f64 {
        self.top + self.height
    }
}

#[derive(Clone, Copy, Debug, PartialEq)]
struct InPlaceLayout {
    left: f64,
    top: f64,
    width: f64,
    max_height: f64,
    panel_h: f64,
    sx: f64,
    sy: f64,
    ox: f64,
    oy: f64,
}

/// 纯几何计算：根据触发器矩形、目标尺寸与视口边界算出原位扩展坐标与背景缩放原点。
#[allow(clippy::too_many_arguments)]
fn compute_in_place_layout(
    trigger: Rect,
    panel_w: f64,
    content_h: f64,
    max_h_cap: f64,
    vw: f64,
    vh: f64,
    margin: f64,
    origin: ExpandOrigin,
) -> InPlaceLayout {
    let usable_vw = (vw - 2.0 * margin).max(120.0);
    let usable_vh = (vh - 2.0 * margin).max(120.0);

    let width = panel_w.max(trigger.width).min(usable_vw);
    let max_height = max_h_cap.min(usable_vh).max(1.0);
    let panel_h = content_h.max(trigger.height).min(max_height).max(1.0);

    let start_left = trigger.left;
    let end_left = trigger.right() - width;
    let center_left = trigger.left + (trigger.width - width) * 0.5;

    let raw_left = match origin {
        ExpandOrigin::TopStart | ExpandOrigin::BottomStart => {
            if start_left + width > vw - margin && end_left >= margin {
                end_left
            } else {
                start_left
            }
        }
        ExpandOrigin::TopEnd | ExpandOrigin::BottomEnd => {
            if end_left < margin && start_left + width <= vw - margin {
                start_left
            } else {
                end_left
            }
        }
        ExpandOrigin::Center => center_left,
    };
    let left = raw_left.clamp(margin, (vw - width - margin).max(margin));

    let start_top = trigger.top;
    let end_top = trigger.bottom() - panel_h;
    let center_top = trigger.top + (trigger.height - panel_h) * 0.5;

    let raw_top = match origin {
        ExpandOrigin::TopStart | ExpandOrigin::TopEnd => {
            if start_top + panel_h > vh - margin && end_top >= margin {
                end_top
            } else {
                start_top
            }
        }
        ExpandOrigin::BottomStart | ExpandOrigin::BottomEnd => {
            if end_top < margin && start_top + panel_h <= vh - margin {
                start_top
            } else {
                end_top
            }
        }
        ExpandOrigin::Center => center_top,
    };
    let top = raw_top.clamp(margin, (vh - panel_h - margin).max(margin));

    // 让背景层从 `scale(sx, sy)` 展开时，缩小的矩形恰好与触发器严丝合缝重合：
    //   origin_x * (1 - sx) = trigger.left - panel.left
    let sx = (trigger.width / width.max(1.0)).clamp(0.06, 1.0);
    let sy = (trigger.height / panel_h.max(1.0)).clamp(0.06, 1.0);
    let ox = if (1.0 - sx).abs() > 0.001 {
        ((trigger.left - left) / (1.0 - sx)).clamp(0.0, width)
    } else {
        width * 0.5
    };
    let oy = if (1.0 - sy).abs() > 0.001 {
        ((trigger.top - top) / (1.0 - sy)).clamp(0.0, panel_h)
    } else {
        panel_h * 0.5
    };

    InPlaceLayout {
        left,
        top,
        width,
        max_height,
        panel_h,
        sx,
        sy,
        ox,
        oy,
    }
}

fn viewport() -> (f64, f64) {
    let Some(win) = web_sys::window() else {
        return (1280.0, 800.0);
    };
    let doc = win.document().and_then(|d| d.document_element());
    let w = doc
        .as_ref()
        .map(|d| d.client_width() as f64)
        .filter(|w| *w > 0.0)
        .unwrap_or_else(|| {
            win.inner_width()
                .ok()
                .and_then(|v| v.as_f64())
                .unwrap_or(1280.0)
        });
    let h = doc
        .as_ref()
        .map(|d| d.client_height() as f64)
        .filter(|h| *h > 0.0)
        .unwrap_or_else(|| {
            win.inner_height()
                .ok()
                .and_then(|v| v.as_f64())
                .unwrap_or(800.0)
        });
    (w, h)
}

/// 测量面板自然内容高度：按头 / 可滚动主体 / 尾三段求和，避免临时改写 `max-height: none`
/// 导致已经滚动过的主体 `scrollTop` 被浏览器清零。
fn measure_panel_height(panel: &web_sys::HtmlElement) -> f64 {
    let head_h = panel
        .query_selector(".c-expand-card__head")
        .ok()
        .flatten()
        .and_then(|e| e.dyn_into::<web_sys::HtmlElement>().ok())
        .map(|e| e.offset_height() as f64)
        .unwrap_or(0.0);
    let body_h = panel
        .query_selector(".c-expand-card__body")
        .ok()
        .flatten()
        .map(|e| e.scroll_height() as f64)
        .unwrap_or(0.0);
    let foot_h = panel
        .query_selector(".c-expand-card__foot")
        .ok()
        .flatten()
        .and_then(|e| e.dyn_into::<web_sys::HtmlElement>().ok())
        .map(|e| e.offset_height() as f64)
        .unwrap_or(0.0);
    let summed = head_h + body_h + foot_h;
    if summed > 0.0 {
        summed
    } else {
        panel.scroll_height() as f64
    }
}

fn apply_in_place(
    trigger_el: &web_sys::Element,
    panel: &web_sys::HtmlElement,
    width_opt: u32,
    max_h_cap: f64,
    origin: ExpandOrigin,
) -> (Rect, InPlaceLayout) {
    let a = trigger_el.get_bounding_client_rect();
    let trigger_rect = Rect {
        left: a.left(),
        top: a.top(),
        width: a.width(),
        height: a.height(),
    };
    let (vw, vh) = viewport();
    let panel_w = if width_opt > 0 {
        width_opt as f64
    } else {
        (panel.offset_width() as f64).max(260.0)
    };
    let content_h = measure_panel_height(panel);
    let layout = compute_in_place_layout(
        trigger_rect,
        panel_w,
        content_h,
        max_h_cap,
        vw,
        vh,
        EDGE,
        origin,
    );

    let style = panel.style();
    let _ = style.set_property("position", "fixed");
    let _ = style.set_property("left", &format!("{:.2}px", layout.left));
    let _ = style.set_property("top", &format!("{:.2}px", layout.top));
    let _ = style.set_property("width", &format!("{:.2}px", layout.width));
    let _ = style.set_property("max-height", &format!("{:.2}px", layout.max_height));
    let _ = style.set_property("--ec-sx", &format!("{:.4}", layout.sx));
    let _ = style.set_property("--ec-sy", &format!("{:.4}", layout.sy));
    let _ = style.set_property("--ec-ox", &format!("{:.2}px", layout.ox));
    let _ = style.set_property("--ec-oy", &format!("{:.2}px", layout.oy));
    let _ = style.set_property("visibility", "visible");

    (trigger_rect, layout)
}

fn clear_timeout_slot(slot: StoredValue<Option<i32>, LocalStorage>) {
    if let Some(id) = slot.try_get_value().flatten() {
        if let Some(w) = web_sys::window() {
            w.clear_timeout_with_handle(id);
        }
        slot.set_value(None);
    }
}

fn schedule_timeout_slot(
    slot: StoredValue<Option<i32>, LocalStorage>,
    delay_ms: u32,
    f: impl FnOnce() + 'static,
) {
    clear_timeout_slot(slot);
    let cb = Closure::once_into_js(move || {
        slot.try_set_value(None);
        f();
    });
    if let Some(w) = web_sys::window() {
        if let Ok(id) = w.set_timeout_with_callback_and_timeout_and_arguments_0(
            cb.unchecked_ref::<js_sys::Function>(),
            delay_ms as i32,
        ) {
            slot.set_value(Some(id));
        }
    }
}

struct ExpandFollow {
    _scroll: Option<GlobalListener>,
    _resize: Option<GlobalListener>,
    _observer: Option<ResizeObserverHandle>,
}

impl ExpandFollow {
    fn new(
        trigger_el: web_sys::Element,
        panel: web_sys::HtmlElement,
        apply: Rc<dyn Fn(&web_sys::Element, &web_sys::HtmlElement) -> Rect>,
        on_gone: Rc<dyn Fn()>,
    ) -> Self {
        let queued = Rc::new(Cell::new(false));
        let pump: Rc<dyn Fn()> = {
            let trigger_el = trigger_el.clone();
            let panel = panel.clone();
            let queued = Rc::clone(&queued);
            let apply = Rc::clone(&apply);
            let on_gone = Rc::clone(&on_gone);
            Rc::new(move || {
                if queued.replace(true) {
                    return;
                }
                let trigger_el = trigger_el.clone();
                let panel = panel.clone();
                let queued = Rc::clone(&queued);
                let apply = Rc::clone(&apply);
                let on_gone = Rc::clone(&on_gone);
                schedule(move || {
                    queued.set(false);
                    if !trigger_el.is_connected() || !panel.is_connected() {
                        return;
                    }
                    let tr = apply(&trigger_el, &panel);
                    let (vw, vh) = viewport();
                    if tr.bottom() <= 0.0 || tr.top >= vh || tr.right() <= 0.0 || tr.left >= vw {
                        on_gone();
                    }
                });
            })
        };

        // 面板内部的滚动（如 .c-expand-card__body）不触发外部重定位
        let panel_scroll_check = panel.clone();
        let scroll = listen_window("scroll", true, {
            let pump = Rc::clone(&pump);
            move |ev| {
                let inside_panel = ev
                    .target()
                    .and_then(|t| t.dyn_into::<web_sys::Node>().ok())
                    .map(|n| panel_scroll_check.contains(Some(&n)))
                    .unwrap_or(false);
                if !inside_panel {
                    pump();
                }
            }
        });
        let resize = listen_window("resize", false, {
            let pump = Rc::clone(&pump);
            move |_| pump()
        });
        let observer = ResizeObserverHandle::new([panel], {
            let pump = Rc::clone(&pump);
            move || pump()
        });

        Self {
            _scroll: scroll,
            _resize: resize,
            _observer: observer,
        }
    }
}

/// 原位扩展信息卡：触发点保持紧凑占位（图标、徽章或任意自定义内容），
/// 通过悬停（Hover）或点击（Click / Both）从触发点所在位置平滑原位扩展出大片可滚动玻璃信息面板。
///
/// - **原位扩展**：基于触发器真实视口矩形计算扩展目标与形态缩放原点（`--ec-sx/sy/ox/oy`），
///   只对纯背景层做缩放过渡，文字与图标仅淡入，避免亚像素抖动。
/// - **触发可选**：支持 `Hover`（默认）、`Click`、`Both`（悬停预览 + 点击锁定）。
/// - **高可定制**：`trigger`、`header`、`children`（可滚动主体）、`footer` 全插槽开放，
///   支持材质档位（`Sheet` / `Panel` / `Solid`）、自定义宽高上限与扩展原点。
#[component]
pub fn ExpandCard(
    /// 受控展开态。不传时由组件内部管理。
    #[prop(into, optional)]
    open: MaybeProp<bool>,
    /// 非受控模式的初始展开态。
    #[prop(optional)]
    default_open: bool,
    /// 展开状态变化回调（受控与非受控模式均会触发）。
    #[prop(optional)]
    on_open_change: Option<Callback<bool>>,
    /// 触发方式：`Hover`（悬停）/ `Click`（点击）/ `Both`（悬停预览 + 点击锁定）。
    #[prop(optional)]
    trigger_mode: ExpandTrigger,
    /// 原位扩展的锚定原点，默认 `TopStart`。
    #[prop(optional)]
    origin: ExpandOrigin,
    /// 玻璃材质档位，默认 `Sheet`。
    #[prop(optional)]
    surface: ExpandSurface,
    /// 悬停打开延迟（毫秒）；0 走默认 180ms。
    #[prop(optional)]
    open_delay: u32,
    /// 悬停关闭延迟（毫秒）；0 走默认 160ms。
    #[prop(optional)]
    close_delay: u32,
    /// 扩展面板目标宽度（px）；0 走 CSS 自适应宽度（min 260 / max 420）。
    #[prop(optional)]
    width: u32,
    /// 扩展面板最大高度（px）；0 走默认 420px，内容超出时内部滚动。
    #[prop(optional)]
    max_height: u32,
    /// 禁用交互。
    #[prop(into, optional)]
    disabled: MaybeProp<bool>,
    /// 是否在面板右上角显示关闭按钮。
    #[prop(optional)]
    closable: bool,
    /// 无障碍名称（`aria-label`），空时回退到 `t().expand_card_label`。
    #[prop(into, optional)]
    label: String,
    /// 追加到扩展面板上的自定义类名。
    #[prop(into, optional)]
    class: String,
    /// 追加到触发器容器上的自定义类名。
    #[prop(into, optional)]
    trigger_class: String,
    /// 自定义触发点视图（图标、按钮、徽章、卡片片段等任意内容）。
    trigger: Children,
    /// 可选自定义头部插槽（不随主体滚动）。
    #[prop(optional)]
    header: Option<Children>,
    /// 可选自定义底部操作区插槽（不随主体滚动）。
    #[prop(optional)]
    footer: Option<Children>,
    /// 扩展后的大容量主体内容插槽（自动支持滚动）。
    #[prop(optional)]
    children: Option<Children>,
) -> impl IntoView {
    let host = OverlayHost::use_or_provide();
    let wrap_ref = NodeRef::<html::Span>::new();
    let panel_ref = NodeRef::<html::Div>::new();
    let body_wrap_ref = NodeRef::<html::Div>::new();
    let body_ref = NodeRef::<html::Div>::new();

    let panel_id = next_id("gd-expand");
    let panel_id_effect = panel_id.clone();
    let panel_id_attr = panel_id.clone();
    let panel_id_portal = StoredValue::new(panel_id);

    let internal_open = RwSignal::new(default_open);
    let pinned = RwSignal::new(false);
    let layer = RwSignal::new(None::<OverlayId>);
    let placed = RwSignal::new(false);
    let closing = RwSignal::new(false);
    let in_trigger = RwSignal::new(false);
    let in_panel = RwSignal::new(false);
    // 只有点击或键盘激活展开时才抢占/归还焦点；纯鼠标悬停不打扰当前键盘焦点。
    let focus_on_open = StoredValue::new_local(false);
    let restore = StoredValue::new_local(true);
    let return_to = StoredValue::new_local(None::<web_sys::HtmlElement>);
    let native_trigger = RwSignal::new(false);

    let open_timer = StoredValue::new_local(None::<i32>);
    let close_timer = StoredValue::new_local(None::<i32>);
    let outside = StoredValue::new_local(None::<GlobalListener>);
    let follow = StoredValue::new_local(None::<ExpandFollow>);
    let scrollbar = StoredValue::new_local(None::<ScrollbarHandle>);
    let gate = ExitGate::new();

    let header_store = StoredValue::new_local(header);
    let footer_store = StoredValue::new_local(footer);
    let children_store = StoredValue::new_local(children);
    let label_store = StoredValue::new_local(label);

    let open_delay_ms = if open_delay == 0 {
        DEFAULT_OPEN_DELAY_MS
    } else {
        open_delay
    };
    let close_delay_ms = if close_delay == 0 {
        DEFAULT_CLOSE_DELAY_MS
    } else {
        close_delay
    };
    let max_h_cap = if max_height == 0 {
        DEFAULT_MAX_HEIGHT
    } else {
        max_height as f64
    };

    let is_disabled = move || disabled.get().unwrap_or(false);
    let is_open = move || open.get().unwrap_or_else(|| internal_open.get());

    let set_open = move |next: bool, move_focus: bool| {
        if next && disabled.get_untracked().unwrap_or(false) {
            return;
        }
        let cur = open
            .get_untracked()
            .unwrap_or_else(|| internal_open.get_untracked());
        if next {
            focus_on_open.set_value(move_focus);
        } else {
            pinned.set(false);
        }
        if cur == next {
            return;
        }
        internal_open.set(next);
        if let Some(cb) = on_open_change {
            cb.run(next);
        }
    };

    let trigger_focus = move || {
        wrap_ref
            .get()
            .and_then(|w| first_focusable(&w))
            .or_else(|| {
                wrap_ref
                    .get()
                    .map(|w| w.unchecked_into::<web_sys::HtmlElement>())
            })
            .or_else(active_element)
    };

    // 判断触发器内部是否自带原生可聚焦控件（如 Button / IconButton）；
    // 若没有（例如只放了一个 Icon 或自定义 Badge），则为外层包装器补上 button 语义与键盘可达性。
    Effect::new(move |_| {
        let Some(wrap) = wrap_ref.get() else {
            return;
        };
        let has_focusable = first_focusable(&wrap).is_some();
        native_trigger.set(has_focusable);
        if let Some(target) = first_focusable(&wrap) {
            let _ = target.set_attribute("aria-controls", &panel_id_effect);
            let _ = target.set_attribute("aria-haspopup", "dialog");
        }
    });

    // 为内置按钮同步 aria-expanded
    Effect::new(move |_| {
        let expanded = is_open();
        if let Some(wrap) = wrap_ref.get() {
            if let Some(target) = first_focusable(&wrap) {
                let _ = target.set_attribute("aria-expanded", if expanded { "true" } else { "false" });
            }
        }
    });

    // 为滚动主体挂载库内覆盖式滚动条
    Effect::new(move |_| {
        if scrollbar.with_value(|v| v.is_some()) {
            return;
        }
        let (Some(body), Some(wrap)) = (body_ref.get(), body_wrap_ref.get()) else {
            return;
        };
        let body_el: web_sys::Element = body.into();
        let wrap_el: web_sys::Element = wrap.into();
        scrollbar.set_value(Some(attach_scrollbar(&body_el, &wrap_el)));
    });

    // 悬停关闭检查：同时核对 DOM `:hover` 与子浮层状态，防止 Portal 刚展开到指针下方时误关。
    let arm_close_timer: Rc<RefCell<Option<Rc<dyn Fn()>>>> = Rc::new(RefCell::new(None));
    let check_and_close: Rc<dyn Fn()> = {
        let arm_slot = Rc::clone(&arm_close_timer);
        Rc::new(move || {
            let cur_open = open
                .get_untracked()
                .unwrap_or_else(|| internal_open.get_untracked());
            if !cur_open || pinned.get_untracked() {
                return;
            }
            if in_trigger.get_untracked() || in_panel.get_untracked() {
                return;
            }
            let hover_trigger = wrap_ref
                .get()
                .and_then(|w| w.matches(":hover").ok())
                .unwrap_or(false);
            let hover_panel = panel_ref
                .get()
                .and_then(|p| p.matches(":hover").ok())
                .unwrap_or(false);
            if hover_trigger || hover_panel {
                return;
            }
            let has_child = layer
                .get_untracked()
                .map(|id| host.has_descendant(id))
                .unwrap_or(false);
            if has_child {
                if let Some(rearm) = arm_slot.borrow().as_ref().cloned() {
                    schedule_timeout_slot(close_timer, close_delay_ms, move || rearm());
                }
                return;
            }
            restore.set_value(false);
            set_open(false, false);
        })
    };
    *arm_close_timer.borrow_mut() = Some(Rc::clone(&check_and_close));
    let close_check_store = StoredValue::new_local(check_and_close);

    // 核心生命周期：入栈、原位定位、点外监听、滚动跟随与退场归还焦点。
    Effect::new(move |_| {
        if is_open() {
            gate.cancel();
            closing.set(false);
            clear_timeout_slot(open_timer);
            clear_timeout_slot(close_timer);

            let Some(trigger_el) = wrap_ref.get().map(|w| w.unchecked_into::<web_sys::Element>())
            else {
                return;
            };

            if layer.get_untracked().is_none() {
                return_to.set_value(trigger_focus());
                let id = host.push_adopted(
                    OverlayKind::Popover,
                    Callback::new(move |_| {
                        restore.set_value(true);
                        set_open(false, false);
                    }),
                );
                layer.set(Some(id));
            }
            restore.set_value(focus_on_open.get_value());

            if outside.with_value(|v| v.is_none()) {
                let panel_key = panel_ref;
                let wrap_key = wrap_ref;
                if let Some(listener) = listen_document("pointerdown", move |ev| {
                    let Some(el) = ev.target().and_then(|t| t.dyn_into::<web_sys::Element>().ok())
                    else {
                        return;
                    };
                    let node: &web_sys::Node = el.unchecked_ref();
                    let inside_panel = panel_key
                        .get()
                        .map(|p| p.contains(Some(node)))
                        .unwrap_or(false);
                    let inside_trigger = wrap_key
                        .get()
                        .map(|w| w.contains(Some(node)))
                        .unwrap_or(false);
                    let inside_descendant = layer
                        .get_untracked()
                        .map(|id| host.owns_descendant(id, node))
                        .unwrap_or(false);
                    if !inside_panel && !inside_trigger && !inside_descendant {
                        restore.set_value(false);
                        set_open(false, false);
                    }
                }) {
                    outside.set_value(Some(listener));
                }
            }

            placed.set(false);
            schedule(move || {
                if !is_open() {
                    return;
                }
                let Some(panel) = panel_ref.get() else {
                    return;
                };
                if !trigger_el.is_connected() || !panel.is_connected() {
                    return;
                }
                if let Some(id) = layer.get_untracked() {
                    let panel_el: web_sys::HtmlElement = panel.clone().into();
                    host.bind(id, panel_el);
                }

                let _ = apply_in_place(&trigger_el, &panel, width, max_h_cap, origin);
                placed.set(true);

                if focus_on_open.get_value() {
                    schedule(move || {
                        if !is_open() {
                            return;
                        }
                        if let Some(panel) = panel_ref.get() {
                            match first_focusable(&panel) {
                                Some(el) => {
                                    let _ = el.focus();
                                }
                                None => {
                                    let _ = panel.focus();
                                }
                            }
                        }
                    });
                }

                let on_gone: Rc<dyn Fn()> = Rc::new(move || {
                    if is_open() {
                        restore.set_value(false);
                        set_open(false, false);
                    }
                });
                let apply = Rc::new(move |a: &web_sys::Element, p: &web_sys::HtmlElement| {
                    if !is_open() {
                        return Rect {
                            left: 0.0,
                            top: 0.0,
                            width: 0.0,
                            height: 0.0,
                        };
                    }
                    apply_in_place(a, p, width, max_h_cap, origin).0
                });
                let panel_el: web_sys::HtmlElement = panel.into();
                follow.set_value(Some(ExpandFollow::new(trigger_el, panel_el, apply, on_gone)));
            });
        } else {
            outside.set_value(None);
            follow.set_value(None);
            in_panel.set(false);
            clear_timeout_slot(open_timer);
            clear_timeout_slot(close_timer);

            let Some(id) = layer.get_untracked() else {
                placed.set(false);
                restore.set_value(true);
                return_to.set_value(None);
                return;
            };
            if closing.get_untracked() {
                return;
            }
            closing.set(true);
            host.mark_closing(id);
            let should_restore = restore.get_value();
            let back_to = return_to.get_value();
            gate.arm().then(move || {
                closing.try_set(false);
                placed.try_set(false);
                host.remove(id);
                if layer.try_get_untracked() == Some(Some(id)) {
                    layer.try_set(None);
                }
                restore.set_value(true);
                return_to.set_value(None);
                if should_restore {
                    if let Some(el) = back_to {
                        schedule(move || {
                            let own = panel_ref.get().map(|p| p.unchecked_into::<web_sys::Node>());
                            if el.is_connected() && focus_is_free(own.as_ref()) {
                                let _ = el.focus();
                            }
                        });
                    }
                }
            });
        }
    });

    on_cleanup(move || {
        clear_timeout_slot(open_timer);
        clear_timeout_slot(close_timer);
        outside.set_value(None);
        follow.set_value(None);
        scrollbar.set_value(None);
        if let Some(id) = layer.get_untracked() {
            host.remove(id);
        }
    });

    let trigger_cls = if trigger_class.is_empty() {
        "c-expand-card__trigger".to_string()
    } else {
        format!("c-expand-card__trigger {trigger_class}")
    };

    let panel_cls = if class.is_empty() {
        "c-expand-card__panel".to_string()
    } else {
        format!("c-expand-card__panel {class}")
    };
    let panel_cls_portal = StoredValue::new(panel_cls);

    let has_header = header_store.with_value(|h| h.is_some());
    let show_pin = matches!(trigger_mode, ExpandTrigger::Both);
    let show_head = has_header || closable || show_pin;
    let has_footer = footer_store.with_value(|f| f.is_some());

    view! {
        <span
            class=trigger_cls
            node_ref=wrap_ref
            role=move || (!native_trigger.get()).then_some("button")
            tabindex=move || (!native_trigger.get() && !is_disabled()).then_some("0")
            aria-expanded=move || (!native_trigger.get()).then(|| is_open().to_string())
            aria-controls=move || (!native_trigger.get()).then(|| panel_id_attr.clone())
            aria-haspopup=move || (!native_trigger.get()).then_some("dialog")
            data-open=move || if is_open() { "1" } else { "0" }
            data-disabled=move || is_disabled().then_some("1")
            on:pointerenter=move |_| {
                in_trigger.set(true);
                clear_timeout_slot(close_timer);
                if matches!(trigger_mode, ExpandTrigger::Hover | ExpandTrigger::Both)
                    && !is_open()
                    && !is_disabled()
                    && open_timer.with_value(|t| t.is_none())
                {
                    schedule_timeout_slot(open_timer, open_delay_ms, move || {
                        if in_trigger.get_untracked() && !is_disabled() {
                            set_open(true, false);
                        }
                    });
                }
            }
            on:pointerleave=move |_| {
                in_trigger.set(false);
                clear_timeout_slot(open_timer);
                if matches!(trigger_mode, ExpandTrigger::Hover | ExpandTrigger::Both)
                    && is_open()
                    && !pinned.get_untracked()
                {
                    close_check_store.with_value(|check| {
                        let check = Rc::clone(check);
                        schedule_timeout_slot(close_timer, close_delay_ms, move || check());
                    });
                }
            }
            on:click=move |_| {
                if is_disabled() {
                    return;
                }
                clear_timeout_slot(open_timer);
                clear_timeout_slot(close_timer);
                match trigger_mode {
                    ExpandTrigger::Click => {
                        let next = !is_open();
                        set_open(next, next);
                    }
                    ExpandTrigger::Both => {
                        if !is_open() {
                            pinned.set(true);
                            set_open(true, true);
                        } else if !pinned.get_untracked() {
                            pinned.set(true);
                        } else {
                            pinned.set(false);
                            set_open(false, false);
                        }
                    }
                    ExpandTrigger::Hover => {
                        // 触屏或主动点击触发器时，允许按点击展开兜底
                        if !is_open() {
                            set_open(true, true);
                        }
                    }
                }
            }
            on:keydown=move |ev: web_sys::KeyboardEvent| {
                if native_trigger.get() || is_disabled() {
                    return;
                }
                if ev.key() == "Enter" || ev.key() == " " {
                    ev.prevent_default();
                    clear_timeout_slot(open_timer);
                    clear_timeout_slot(close_timer);
                    match trigger_mode {
                        ExpandTrigger::Both => {
                            if !is_open() {
                                pinned.set(true);
                                set_open(true, true);
                            } else {
                                pinned.set(false);
                                set_open(false, false);
                            }
                        }
                        _ => {
                            let next = !is_open();
                            set_open(next, next);
                        }
                    }
                }
            }
        >
            {trigger()}
        </span>

        <Portal>
            <div
                id=panel_id_portal.get_value()
                class=panel_cls_portal.get_value()
                role="dialog"
                aria-modal="false"
                aria-label=move || {
                    let own = label_store.get_value();
                    if own.is_empty() {
                        t().expand_card_label.to_string()
                    } else {
                        own
                    }
                }
                tabindex="-1"
                node_ref=panel_ref
                data-state=move || {
                    if closing.get() {
                        Some("closing")
                    } else if placed.get() && layer.get().is_some() {
                        Some("open")
                    } else {
                        None
                    }
                }
                style=move || {
                    if layer.get().is_none() {
                        return "display:none".to_string();
                    }
                    let z = layer
                        .get()
                        .map(|id| host.z(id))
                        .unwrap_or(OverlayKind::Popover.base_z());
                    let w = if width > 0 {
                        format!(";width:{width}px")
                    } else {
                        String::new()
                    };
                    let mh = if max_height > 0 {
                        format!(";max-height:{max_height}px")
                    } else {
                        String::new()
                    };
                    format!("z-index:{z};position:fixed;left:-10000px;top:0px;visibility:hidden{w}{mh}")
                }
                on:pointerenter=move |_| {
                    in_panel.set(true);
                    clear_timeout_slot(close_timer);
                }
                on:pointerleave=move |_| {
                    in_panel.set(false);
                    if matches!(trigger_mode, ExpandTrigger::Hover | ExpandTrigger::Both)
                        && is_open()
                        && !pinned.get_untracked()
                    {
                        close_check_store.with_value(|check| {
                            let check = Rc::clone(check);
                            schedule_timeout_slot(close_timer, close_delay_ms, move || check());
                        });
                    }
                }
            >
                <div class=surface.class() aria-hidden="true"></div>
                <div class="c-expand-card__chrome">
                    <ParentScope id=layer>
                        {show_head.then(|| {
                            view! {
                                <div class="c-expand-card__head">
                                    {header_store
                                        .try_update_value(|h| h.take())
                                        .flatten()
                                        .map(|h| view! { <div class="c-expand-card__head-content">{h()}</div> })}
                                    {(show_pin || closable).then(|| {
                                        view! {
                                            <div class="c-expand-card__head-actions">
                                                {show_pin.then(|| {
                                                    view! {
                                                        <button
                                                            type="button"
                                                            class=move || {
                                                                if pinned.get() {
                                                                    "c-iconbtn c-iconbtn--sm c-iconbtn--on"
                                                                } else {
                                                                    "c-iconbtn c-iconbtn--sm"
                                                                }
                                                            }
                                                            aria-label=move || {
                                                                if pinned.get() {
                                                                    t().unpin
                                                                } else {
                                                                    t().pin
                                                                }
                                                            }
                                                            aria-pressed=move || pinned.get().to_string()
                                                            on:click=move |_| {
                                                                pinned.update(|p| *p = !*p);
                                                            }
                                                        >
                                                            <Icon name=IconName::PIN size=13 />
                                                        </button>
                                                    }
                                                })}
                                                {closable.then(|| {
                                                    view! {
                                                        <button
                                                            type="button"
                                                            class="c-iconbtn c-iconbtn--sm"
                                                            aria-label=move || t().close
                                                            on:click=move |_| {
                                                                restore.set_value(true);
                                                                set_open(false, false);
                                                            }
                                                        >
                                                            <Icon name=IconName::X size=13 />
                                                        </button>
                                                    }
                                                })}
                                            </div>
                                        }
                                    })}
                                </div>
                            }
                        })}

                        <div class="c-expand-card__body-wrap" node_ref=body_wrap_ref>
                            <div class="c-expand-card__body" node_ref=body_ref>
                                {children_store
                                    .try_update_value(|c| c.take())
                                    .flatten()
                                    .map(|c| c())}
                            </div>
                        </div>

                        {has_footer.then(|| {
                            view! {
                                <div class="c-expand-card__foot">
                                    {footer_store
                                        .try_update_value(|f| f.take())
                                        .flatten()
                                        .map(|f| f())}
                                </div>
                            }
                        })}
                    </ParentScope>
                </div>
            </div>
        </Portal>
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn top_start_morph_origin_hits_trigger_corner() {
        let trigger = Rect {
            left: 120.0,
            top: 80.0,
            width: 34.0,
            height: 34.0,
        };
        let layout = compute_in_place_layout(
            trigger,
            340.0,
            272.0,
            420.0,
            1280.0,
            800.0,
            8.0,
            ExpandOrigin::TopStart,
        );
        assert!((layout.left - 120.0).abs() < 1e-6);
        assert!((layout.top - 80.0).abs() < 1e-6);
        assert!((layout.ox - 0.0).abs() < 1e-6);
        assert!((layout.oy - 0.0).abs() < 1e-6);
        assert!((layout.sx - 0.1).abs() < 1e-6);
        assert!((layout.sy - 0.125).abs() < 1e-6);
    }

    #[test]
    fn top_end_flips_left_when_near_left_edge() {
        let trigger = Rect {
            left: 20.0,
            top: 60.0,
            width: 34.0,
            height: 34.0,
        };
        let layout = compute_in_place_layout(
            trigger,
            300.0,
            200.0,
            420.0,
            1280.0,
            800.0,
            8.0,
            ExpandOrigin::TopEnd,
        );
        assert!((layout.left - 20.0).abs() < 1e-6);
        assert!((layout.ox - 0.0).abs() < 1e-6);
    }

    #[test]
    fn bottom_end_aligns_right_bottom_and_origin_matches() {
        let trigger = Rect {
            left: 900.0,
            top: 700.0,
            width: 40.0,
            height: 40.0,
        };
        let layout = compute_in_place_layout(
            trigger,
            360.0,
            240.0,
            420.0,
            1280.0,
            800.0,
            8.0,
            ExpandOrigin::BottomEnd,
        );
        assert!((layout.left - (940.0 - 360.0)).abs() < 1e-6);
        assert!((layout.top - (740.0 - 240.0)).abs() < 1e-6);
        assert!((layout.ox - 360.0).abs() < 1e-6);
        assert!((layout.oy - 240.0).abs() < 1e-6);
    }

    #[test]
    fn center_origin_keeps_center_fixed() {
        let trigger = Rect {
            left: 500.0,
            top: 300.0,
            width: 40.0,
            height: 40.0,
        };
        let layout = compute_in_place_layout(
            trigger,
            320.0,
            200.0,
            420.0,
            1280.0,
            800.0,
            8.0,
            ExpandOrigin::Center,
        );
        assert!((layout.left - 360.0).abs() < 1e-6);
        assert!((layout.top - 220.0).abs() < 1e-6);
        assert!((layout.ox - 160.0).abs() < 1e-6);
        assert!((layout.oy - 100.0).abs() < 1e-6);
    }
}
