use std::cell::Cell;
use std::rc::Rc;

use leptos::html;
use leptos::portal::Portal;
use leptos::prelude::*;
use wasm_bindgen::JsCast;

use crate::base::anchor;
use crate::base::i18n::t;
use crate::base::icon::{Icon, IconName};
use crate::base::overlay::{
    active_element, focus_is_free, listen_window, schedule, GlobalListener, OverlayHost,
    OverlayId, OverlayKind,
};
use crate::widgets::menu::{focus_edge, focus_first_item, move_focus, typeahead};

/// SwiftUI / macOS Pop-Up 滚动选择菜单定位：
/// 将当前选中项（`[aria-checked="true"]`，无则首项）的垂直中心严格对齐到触发按钮原位，
/// 菜单向上下两侧自然展开；超出视口时夹取边距并自动调整 `scroll_top` 保持选中项落在原位。
fn place_popup(anchor_el: &web_sys::Element, panel: &web_sys::HtmlElement) {
    let (vw, vh) = anchor::viewport_size();
    let a = anchor_el.get_bounding_client_rect();
    let margin = 8.0;

    let style = panel.style();
    let _ = style.set_property("max-height", "none");
    let content_h = panel.scroll_height() as f64;
    let width = a.width().max(panel.offset_width() as f64).min((vw - margin * 2.0).max(80.0));
    let max_h = (vh - margin * 2.0).min(420.0).max(80.0);
    let panel_h = content_h.min(max_h);

    let selected_el = panel
        .query_selector("[aria-checked='true']")
        .ok()
        .flatten()
        .or_else(|| panel.query_selector(".c-menu__item").ok().flatten())
        .and_then(|el| el.dyn_into::<web_sys::HtmlElement>().ok());
    let (item_top, item_h) = selected_el
        .map(|el| (el.offset_top() as f64, (el.offset_height() as f64).max(26.0)))
        .unwrap_or((4.0, 26.0));

    // 理想 top：让选中项垂直居中覆盖在触发器原位上
    let ideal_top = a.top() + (a.height() - item_h) * 0.5 - item_top;
    let min_top = margin;
    let max_top = (vh - panel_h - margin).max(margin);
    let top = ideal_top.clamp(min_top, max_top);
    let left = a.left().clamp(margin, (vw - width - margin).max(margin));

    let _ = style.set_property("position", "fixed");
    let _ = style.set_property("left", &format!("{left:.2}px"));
    let _ = style.set_property("top", &format!("{top:.2}px"));
    let _ = style.set_property("width", &format!("{width:.2}px"));
    let _ = style.set_property("max-height", &format!("{max_h:.2}px"));
    let _ = style.set_property("overflow-y", "auto");
    let origin_y = ((a.top() + a.height() * 0.5) - top).clamp(12.0, (panel_h - 12.0).max(12.0));
    let _ = style.set_property("--origin", &format!("50% {origin_y:.1}px"));
    let _ = style.set_property("visibility", "visible");
    let _ = panel.set_attribute("data-side", "popup");

    if content_h > panel_h + 1.0 {
        let scroll_needed = (top - ideal_top).clamp(0.0, (content_h - panel_h).max(0.0));
        panel.set_scroll_top(scroll_needed as i32);
    } else {
        panel.set_scroll_top(0);
    }
}

struct PopupFollow {
    _scroll: Option<GlobalListener>,
    _resize: Option<GlobalListener>,
}

fn watch_popup(
    anchor_el: web_sys::Element,
    panel: web_sys::HtmlElement,
    on_gone: Rc<dyn Fn()>,
) -> PopupFollow {
    let queued = Rc::new(Cell::new(false));
    let pump: Rc<dyn Fn()> = {
        let anchor_el = anchor_el.clone();
        let panel = panel.clone();
        let queued = Rc::clone(&queued);
        Rc::new(move || {
            if queued.replace(true) {
                return;
            }
            let anchor_el = anchor_el.clone();
            let panel = panel.clone();
            let queued = Rc::clone(&queued);
            let on_gone = Rc::clone(&on_gone);
            schedule(move || {
                queued.set(false);
                if !anchor_el.is_connected() || !panel.is_connected() {
                    return;
                }
                let (_, vh) = anchor::viewport_size();
                let a = anchor_el.get_bounding_client_rect();
                if a.bottom() <= 0.0 || a.top() >= vh {
                    on_gone();
                    return;
                }
                place_popup(&anchor_el, &panel);
            });
        })
    };
    let panel_for_scroll = panel.clone();
    PopupFollow {
        _scroll: listen_window("scroll", true, {
            let pump = Rc::clone(&pump);
            move |ev| {
                // 面板自身内部滚动选项时不要重算面板坐标，否则会把用户刚滚的位置重置回来。
                if let Some(target) = ev.target().and_then(|t| t.dyn_into::<web_sys::Node>().ok()) {
                    if panel_for_scroll.contains(Some(&target)) {
                        return;
                    }
                }
                pump();
            }
        }),
        _resize: listen_window("resize", false, move |_| pump()),
    }
}

#[derive(Clone, PartialEq, Eq, Debug)]
pub struct SelectOption {
    pub value: String,
    pub label: String,
    pub disabled: bool,
}

impl SelectOption {
    pub fn new(value: impl Into<String>, label: impl Into<String>) -> Self {
        Self {
            value: value.into(),
            label: label.into(),
            disabled: false,
        }
    }
}

#[component]
pub fn Select(
    #[prop(into)] options: Vec<SelectOption>,
    #[prop(into, optional)] value: MaybeProp<String>,
    #[prop(optional)] on_change: Option<Callback<String>>,
    #[prop(optional)] width: u32,
    #[prop(into, optional)] label: String,
) -> impl IntoView {
    let open = RwSignal::new(false);
    let trigger_ref = NodeRef::<html::Button>::new();
    // 面板 Portal 到 body，已经不在组件 DOM 里：只能自己拿 NodeRef 去量。
    let panel_ref = NodeRef::<html::Div>::new();
    let width = if width == 0 { 180 } else { width };
    // 栈句柄与打开状态同步：z-index / Esc 由 host 决定，定位交给 base::anchor。
    let host = OverlayHost::use_or_provide();
    let layer = RwSignal::new(None::<OverlayId>);
    // 跟随句柄：关闭时 take 掉，Drop 自动解绑滚动 / resize 监听。
    let watch = StoredValue::new_local(None::<PopupFollow>);
    // 连打字母定位。与 Menu 共用实现：面板项带 data-label，按前缀找下一项。
    let typeahead_buf = StoredValue::new_local((String::new(), 0.0f64));
    // Portal 的 children 必须是 `Fn`：捕获的句柄必须 Copy，否则内层闭包每次
    // 构造都会把捕获值 move 出去，整个组件视图就退化成 FnOnce。
    let options_for_menu = StoredValue::new_local(options.clone());
    let options_for_label = options.clone();
    let current_label = move || {
        let v = value.get().unwrap_or_default();
        options_for_label
            .iter()
            .find(|o| o.value == v)
            .map(|o| o.label.clone())
            .unwrap_or_default()
    };
    let has_value = move || !value.get().unwrap_or_default().is_empty();

    // 关闭只有一条路：出栈 + 收起。点外、选中、Esc（host 回调）都走这里。
    let close = move || {
        // 焦点只在「还在自己面板里 / 已经落到 body」时还给触发器：点外跳到别的
        // 输入框时别抢焦点。原生 <select> 关闭后焦点也是留在触发器上的。
        let own = panel_ref
            .try_get_untracked()
            .flatten()
            .map(|p| p.unchecked_into::<web_sys::Node>());
        let restore = focus_is_free(own.as_ref());
        // 先收起、再出栈：面板的 style 闭包依赖 open，先关掉能保证随后的
        // 栈变化只会重写成 `display:none`，不会擦掉已经写好的坐标。
        open.set(false);
        watch.set_value(None);
        if let Some(id) = layer.get_untracked() {
            host.remove(id);
            layer.set(None);
        }
        if restore {
            if let Some(trigger) = trigger_ref.try_get_untracked().flatten() {
                let _ = trigger.focus();
            }
        }
    };
    let dismiss = Callback::new(move |_| close());

    // 打开只负责「开」：定位要等面板真的挂进 body、量得到高度之后。
    let open_menu = move || {
        if open.get_untracked() || layer.get_untracked().is_some() {
            return;
        }
        // `push_adopted`：在气泡 / 流程面板里时挂到容器那层下面，否则等价 `push`。
        let id = host.push_adopted(OverlayKind::Menu, dismiss);
        layer.set(Some(id));
        open.set(true);
    };

    on_cleanup(move || {
        watch.set_value(None);
        if let Some(id) = layer.get_untracked() {
            host.remove(id);
        }
    });

    let menu_z = move || {
        layer
            .get()
            .map(|id| host.z(id))
            .unwrap_or(OverlayKind::Menu.base_z())
    };

    // 打开后定位：DOM 落定 → 量 → 摆 → 跟随。
    // 这里再等一帧（rAF），是因为面板的 style 闭包（负责第一帧的
    // `visibility:hidden;left:-10000px`）在本 effect 之后才生效 —— 同一帧里
    // 先 apply 会被它整条 style 覆盖回视口外。等一帧后 style 已落定，apply 才留得住。
    Effect::new(move |_| {
        let anchor_el = trigger_ref
            .get()
            .map(|b| b.unchecked_into::<web_sys::Element>());
        let panel = panel_ref.get();
        if !open.get() {
            watch.set_value(None);
            return;
        }
        let (Some(anchor_el), Some(panel)) = (anchor_el, panel) else {
            // Portal 还没挂好：NodeRef 是响应式的，挂上后会再跑一遍。
            return;
        };
        // 把面板交给栈：外层气泡的「点外关闭」要认出「这一下点的是我的子面板」。
        if let Some(id) = layer.get_untracked() {
            host.bind(id, panel.clone().into());
        }
        schedule(move || {
            // 这一帧里可能已经关了（快速开→关）：别再建一个新的跟随句柄，
            // 否则关闭后监听器还活着，下一个滚动事件又会把它摆回来。
            if open.try_get_untracked() != Some(true) {
                return;
            }
            if !anchor_el.is_connected() || !panel.is_connected() {
                return;
            }
            // SwiftUI Pop-Up 定位：选中项直接对齐触发器原位，面板上下展开并可滚动。
            place_popup(&anchor_el, &panel);
            // 键盘流：打开后焦点落到已勾选项（没有就第一项）。
            focus_first_item(panel.unchecked_ref());
            let on_gone: Rc<dyn Fn()> = Rc::new(move || close());
            watch.set_value(Some(watch_popup(anchor_el, panel.into(), on_gone)));
        });
    });

    // 面板的「第一帧」样式：还没定位时藏到视口外，等 anchor::apply 显形。
    // 定位完成后 apply 只逐条写内联属性，不会经过这条闭包。
    let panel_style = move || {
        if open.get() {
            format!(
                "z-index:{};position:fixed;left:-10000px;top:0px;visibility:hidden",
                menu_z()
            )
        } else {
            "display:none".to_string()
        }
    };

    view! {
        <div class="c-select" data-open=move || open.get().then_some("1") style=format!("position:relative;width:{width}px")>
            <button
                class="c-btn"
                type="button"
                aria-haspopup="menu"
                aria-label=label
                aria-expanded=move || open.get().to_string()
                style="width:100%;justify-content:space-between"
                node_ref=trigger_ref
                on:click=move |_| {
                    if open.get_untracked() {
                        close();
                    } else {
                        open_menu();
                    }
                }
                on:keydown=move |ev: web_sys::KeyboardEvent| {
                    // Esc 交给 OverlayHost：输入法组合态、只关最上层都在那边处理。
                    if ev.key() == "ArrowDown" || ev.key() == "ArrowUp" {
                        ev.prevent_default();
                        open_menu();
                    }
                }
            >
                <span class="l-fill" style="text-align:left">
                    {move || if has_value() { current_label() } else { t().select_placeholder.to_string() }}
                </span>
                <span class="c-select__chevrons" aria-hidden="true">
                    <Icon name=IconName::CHEVRON_UP size=9 />
                    <Icon name=IconName::CHEVRON_DOWN size=9 />
                </span>
            </button>
        </div>

        // 遮罩也 Portal 到 body：`inset:0` 只有在视口坐标下才是全屏。
        // 留在组件里时，带 transform 的祖先会把它缩成祖先那么大，点外面关不掉。
        // z 序：遮罩 = z-1，面板 = z —— 点面板里的选项不会被当成点外。
        <Portal>
            {move || {
                open.get().then(|| {
                    let z = menu_z() - 1;
                    view! {
                        <div
                            style=format!("position:fixed;inset:0;z-index:{z}")
                            on:click=move |_| close()
                        ></div>
                    }
                })
            }}
        </Portal>

        // 面板必须到 body 下：`.c-field` / 卡片上的 backdrop-filter、transform
        // 会给 position:fixed 造包含块，面板会按祖先坐标摆、跟着容器滚。
        <Portal>
            {move || {
                // 每次调用取一份快照：句柄是 Copy，闭包因此仍是 `Fn`。
                let options = options_for_menu.get_value();
                let items = options
                    .iter()
                    .map(|opt| {
                        let opt_value = opt.value.clone();
                        let opt_label = opt.label.clone();
                        let disabled = opt.disabled;
                        let v1 = opt_value.clone();
                        let v2 = opt_value.clone();
                        view! {
                            <div
                                class="c-menu__item"
                                role="menuitemradio"
                                tabindex="-1"
                                data-label=opt_label.clone()
                                aria-checked=move || (value.get().as_deref() == Some(v1.as_str())).to_string()
                                aria-disabled=disabled.then_some("true")
                                on:click=move |_| {
                                    if disabled {
                                        return;
                                    }
                                    if let Some(cb) = on_change {
                                        cb.run(opt_value.clone());
                                    }
                                    close();
                                }
                            >
                                <span class="c-menu__check" data-role="menuitemradio">
                                    {move || (value.get().as_deref() == Some(v2.as_str())).then(|| view! { <Icon name=IconName::CHECK size=12 /> })}
                                </span>
                                <span class="c-menu__label">{opt_label.clone()}</span>
                            </div>
                        }
                    })
                    .collect::<Vec<_>>();

                view! {
                    <div
                        class="c-menu c-menu--popup"
                        role="menu"
                        tabindex="-1"
                        // 下拉面板不是 Menu 组件，得自己给这个钩子：
                        // 13-menu.css 的入场动画认 [data-state="open"]，
                        // 属性一出现就重新播一遍（关掉时属性消失，下次才从头播）。
                        data-state=move || open.get().then_some("open")
                        node_ref=panel_ref
                        style=panel_style
                        on:keydown=move |ev: web_sys::KeyboardEvent| {
                            // 与 Menu 同一套键盘流。自绘面板没有原生 <select> 的
                            // 系统语义，方向键 / Home/End / Enter / typeahead 得自己给。
                            if ev.is_composing() || ev.key_code() == 229 {
                                return;
                            }
                            let Some(panel) = panel_ref.get() else { return; };
                            let panel: &web_sys::HtmlElement = panel.unchecked_ref();
                            match ev.key().as_str() {
                                "ArrowDown" => { ev.prevent_default(); move_focus(panel, 1); }
                                "ArrowUp" => { ev.prevent_default(); move_focus(panel, -1); }
                                "Home" => { ev.prevent_default(); focus_edge(panel, false); }
                                "End" => { ev.prevent_default(); focus_edge(panel, true); }
                                "Enter" | " " | "Spacebar" => {
                                    let Some(active) = active_element() else { return; };
                                    let node: &web_sys::Node = active.unchecked_ref();
                                    if !panel.contains(Some(node)) { return; }
                                    ev.prevent_default();
                                    // 触发项自己的 on:click：选中 → on_change → close。
                                    let _ = active.click();
                                }
                                // 不 preventDefault：close 会把焦点还给触发器，Tab 再从触发器往后走。
                                "Tab" => close(),
                                key if key.chars().count() == 1
                                    && !ev.meta_key() && !ev.ctrl_key() && !ev.alt_key() =>
                                {
                                    typeahead(panel, &typeahead_buf, key);
                                }
                                _ => {}
                            }
                        }
                    >
                        {items}
                    </div>
                }
            }}
        </Portal>
    }
}
