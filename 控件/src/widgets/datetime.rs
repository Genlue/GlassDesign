use std::rc::Rc;

use leptos::html;
use leptos::portal::Portal;
use leptos::prelude::*;
use wasm_bindgen::closure::Closure;
use wasm_bindgen::JsCast;

use crate::base::anchor::{self, AnchorSpec, AnchorWatch};
use crate::base::i18n::{fill, t};
use crate::base::icon::{Icon, IconName};
use crate::base::overlay::{
    listen_document, GlobalListener, OverlayHost, OverlayId, OverlayKind,
};

/* ==========================================================================
   日期 / 时间的整数运算

   本仓库不加依赖（`chrono` 会被 `控件/Cargo.toml` 的「零额外依赖」挡掉），
   所以日期一律用「epoch 天」整数算：`days_from_civil` / `civil_from_days`
   是 Howard Hinnant 的算法，不含时区、不含夏令时，只在两个方向上互逆。

   为什么不借 `js_sys::Date` 做加减：`new Date('2026-11-06')` 按 UTC 解析、
   再按本地时区读回，负偏移时区会整体前移一天 —— 这类「少一天」的 bug 在
   日期控件里最难查。只有「今天是几号」这一件事必须问系统时钟。
   ========================================================================== */

/// 周表头不在这里写死：顺序（周一…周日）是网格的列序，**文案**随语言走
/// （`Strings::weekdays`），所以渲染时才查表。

use glass_core::datetime::{
    add_days, add_months, crosses_midnight, date_key, days_from_civil, days_in_month, format_time,
    norm_step, order_pair, parse_date, parse_time, snap_seconds, weekday_monday,
};
#[cfg(test)]
use glass_core::datetime::civil_from_days;

fn today() -> (i32, u32, u32) {
    let now = js_sys::Date::new_0();
    (
        now.get_full_year() as i32,
        now.get_month() + 1,
        now.get_date(),
    )
}

/// 下一帧再执行。Leptos 的声明式重建在微任务里落定，焦点必须在它之后搬。
fn schedule(f: impl FnOnce() + 'static) {
    let Some(window) = web_sys::window() else {
        return;
    };
    let cb: js_sys::Function =
        Closure::once_into_js(Box::new(f) as Box<dyn FnOnce()>).unchecked_into();
    let _ = window.request_animation_frame(&cb);
}

/* ==========================================================================
   日期 DatePicker
   ========================================================================== */

/// 日期选择。触发器 + 浮层面板，值是 `YYYY-MM-DD` 字符串。
///
/// 面板非模态：不入焦点陷阱、不绑 inert，只借 `OverlayHost` 拿 z 与 Esc。
/// 网格里的焦点是「roving tabindex」—— 整张网格只有一个 `tabindex="0"`，
/// 移动靠手动 `.focus()`。给 42 个格子都设 `tabindex=0` 会让 Tab 变成酷刑。
#[component]
pub fn DatePicker(
    #[prop(into, optional)] value: MaybeProp<String>,
    #[prop(into, optional)] min: String,
    #[prop(into, optional)] max: String,
    #[prop(into, optional)] label: String,
    #[prop(into, optional)] placeholder: String,
    /// 面板底部是否给「清除」
    #[prop(default = true)] clearable: bool,
    #[prop(optional)] disabled: bool,
    /// 打开时永远先落在今天，而不是已选值
    #[prop(optional)] open_to_today: bool,
    #[prop(optional)] on_change: Option<Callback<String>>,
) -> impl IntoView {
    let host = OverlayHost::use_or_provide();
    let trigger_ref = NodeRef::<html::Button>::new();
    let panel_ref = NodeRef::<html::Div>::new();

    let open = RwSignal::new(false);
    let layer = RwSignal::new(None::<OverlayId>);
    // 跟随句柄与点外监听：关闭时一起置 None，Drop 自动解绑。
    let watch = StoredValue::new_local(None::<AnchorWatch>);
    let outside = StoredValue::new_local(None::<GlobalListener>);
    let view = RwSignal::new({
        let t = today();
        (t.0, t.1)
    });
    let focus_day = RwSignal::new(today());

    // 边界存成 Copy 句柄：下面的闭包要能被复制进 42 个格子
    let lo = StoredValue::new(min.trim().to_string());
    let hi = StoredValue::new(max.trim().to_string());
    let today_key = StoredValue::new({
        let t = today();
        date_key(t.0, t.1, t.2)
    });

    let enabled = move |key: &str| {
        let lo = lo.get_value();
        let hi = hi.get_value();
        (lo.is_empty() || key >= lo.as_str()) && (hi.is_empty() || key <= hi.as_str())
    };

    // 越界时夹到边界，而不是把焦点丢在一格灰线上：键盘用户按 → 应该一直有落点
    let clamp_day = move |y: i32, m: u32, d: u32| -> (i32, u32, u32) {
        let key = date_key(y, m, d);
        let lo = lo.get_value();
        if !lo.is_empty() && key.as_str() < lo.as_str() {
            if let Some(v) = parse_date(&lo) {
                return v;
            }
        }
        let hi = hi.get_value();
        if !hi.is_empty() && key.as_str() > hi.as_str() {
            if let Some(v) = parse_date(&hi) {
                return v;
            }
        }
        (y, m, d)
    };

    let current_key = move || {
        let raw = value.get().unwrap_or_default();
        parse_date(&raw).map(|(y, m, d)| date_key(y, m, d)).unwrap_or_default()
    };

    let restore = move |key: String| {
        schedule(move || {
            let Some(panel) = panel_ref.get() else { return };
            let sel = format!(".c-datepicker__day[data-day=\"{key}\"]");
            if let Ok(Some(el)) = panel.query_selector(&sel) {
                if let Ok(el) = el.dyn_into::<web_sys::HtmlElement>() {
                    let _ = el.focus();
                }
            }
        });
    };

    // 焦点是不是还在网格里：翻月的按钮被鼠标点过之后，不该把焦点抢回格子
    let in_grid = move || {
        web_sys::window()
            .and_then(|w| w.document())
            .and_then(|d| d.active_element())
            .map(|el| el.class_list().contains("c-datepicker__day"))
            .unwrap_or(false)
    };

    let close = move || {
        // 先收起、再解绑：面板的 style 闭包依赖 open，先关掉能保证随后的
        // 样式/栈变化不会擦掉已经写好的坐标。
        open.set(false);
        watch.set_value(None);
        outside.set_value(None);
        if let Some(id) = layer.get_untracked() {
            host.remove(id);
            layer.set(None);
        }
        // 关掉之后焦点回到触发器：键盘用户继续往下走
        if let Some(el) = trigger_ref.get() {
            let _ = el.focus();
        }
    };

    let pick = move |y: i32, m: u32, d: u32| {
        let key = date_key(y, m, d);
        if !enabled(&key) {
            return;
        }
        close();
        if let Some(cb) = on_change {
            cb.run(key);
        }
    };

    let clear = move || {
        close();
        if let Some(cb) = on_change {
            cb.run(String::new());
        }
    };

    let open_panel = move || {
        if disabled || layer.get_untracked().is_some() {
            return;
        }
        let now = today();
        let seed = if open_to_today {
            now
        } else {
            parse_date(&current_key()).unwrap_or(now)
        };
        let seed = clamp_day(seed.0, seed.1, seed.2);
        view.set((seed.0, seed.1));
        focus_day.set(seed);
        // `push_adopted`：在气泡 / 流程面板里时挂到容器那层下面，否则等价 `push`。
        let id = host.push_adopted(OverlayKind::Popover, Callback::new(move |_| close()));
        layer.set(Some(id));
        open.set(true);
    };

    let toggle = move || {
        if open.get_untracked() {
            close();
        } else {
            open_panel();
        }
    };

    // 翻月：跟着「焦点日」走，而不是跟着视图走 —— 连点两次下一页才会翻两个月
    let shift = move |dir: i32| {
        let (fy, fm, fd) = focus_day.get_untracked();
        let (ty, tm, td) = add_months(fy, fm, fd, dir);
        let (ty, tm, td) = clamp_day(ty, tm, td);
        focus_day.set((ty, tm, td));
        view.set((ty, tm));
        if in_grid() {
            restore(date_key(ty, tm, td));
        }
    };

    // 目标月里一天可选都没有 → 导航禁用。整片灰的月份不值得让用户翻过去。
    let can_shift = move |dir: i32| {
        let (vy, vm) = view.get_untracked();
        let (ty, tm, _) = add_months(vy, vm, 1, dir);
        let first = date_key(ty, tm, 1);
        let last = date_key(ty, tm, days_in_month(ty, tm));
        let lo = lo.get_value();
        let hi = hi.get_value();
        (lo.is_empty() || last.as_str() >= lo.as_str())
            && (hi.is_empty() || first.as_str() <= hi.as_str())
    };

    let on_day_key = move |ev: web_sys::KeyboardEvent, y: i32, m: u32, d: u32| {
        if disabled {
            return;
        }
        let target = match ev.key().as_str() {
            "ArrowLeft" => Some(add_days(y, m, d, -1)),
            "ArrowRight" => Some(add_days(y, m, d, 1)),
            "ArrowUp" => Some(add_days(y, m, d, -7)),
            "ArrowDown" => Some(add_days(y, m, d, 7)),
            "PageUp" => Some(add_months(y, m, d, -1)),
            "PageDown" => Some(add_months(y, m, d, 1)),
            "Home" => Some(add_days(y, m, d, -(weekday_monday(y, m, d) as i64))),
            "End" => Some(add_days(y, m, d, 6 - weekday_monday(y, m, d) as i64)),
            _ => None,
        };
        if let Some((ty, tm, td)) = target {
            ev.prevent_default();
            let (ty, tm, td) = clamp_day(ty, tm, td);
            view.set((ty, tm));
            focus_day.set((ty, tm, td));
            restore(date_key(ty, tm, td));
            return;
        }
        if ev.key() == "Enter" || ev.key() == " " {
            ev.prevent_default();
            pick(y, m, d);
        }
    };

    let layer_z = move || {
        layer
            .get()
            .map(|id| host.z(id))
            .unwrap_or(OverlayKind::Popover.base_z())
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
            outside.set_value(None);
            return;
        }
        let (Some(anchor_el), Some(panel)) = (anchor_el, panel) else {
            // Portal 还没挂好：NodeRef 是响应式的，挂上后会再跑一遍。
            return;
        };

        // 点外关闭必须同时认**触发器和面板**两个子树：面板已经 Portal 到 body，
        // 不在组件 DOM 里了，只查 root 会把「点面板内部」判成点外（日期格点不动）。
        if outside.with_value(|v| v.is_none()) {
            let trigger_key = trigger_ref;
            let panel_key = panel_ref;
            if let Some(listener) = listen_document("pointerdown", move |ev| {
                let Some(target) = ev
                    .target()
                    .and_then(|t| t.dyn_into::<web_sys::Element>().ok())
                else {
                    return;
                };
                let node: &web_sys::Node = target.unchecked_ref();
                let inside_trigger = trigger_key
                    .get()
                    .map(|t| t.contains(Some(node)))
                    .unwrap_or(false);
                let inside_panel = panel_key
                    .get()
                    .map(|p| p.contains(Some(node)))
                    .unwrap_or(false);
                if !inside_trigger && !inside_panel {
                    close();
                }
            }) {
                outside.set_value(Some(listener));
            }
        }

        schedule(move || {
            // 这一帧里可能已经关了（快速开→关）：别再建一个新的跟随句柄。
            if !open.get_untracked() {
                return;
            }
            if !anchor_el.is_connected() || !panel.is_connected() {
                return;
            }
            // 把面板交给栈：外层气泡的「点外关闭」要认出「这一下点的是我的子面板」。
            if let Some(id) = layer.get_untracked() {
                host.bind(id, panel.clone().into());
            }
            // 面板固定 236 宽、不出滚动条；宽度不跟 148 宽的触发器走。
            let spec = AnchorSpec {
                match_width: false,
                min_width: 236.0,
                scroll: false,
                ..AnchorSpec::bubble()
            };
            anchor::place_and_apply(&anchor_el, &panel, spec);
            // 定位完成、面板已显形之后再搬焦点：第一帧它是 visibility:hidden，
            // 直接 focus 会被浏览器忽略。焦点落到已选日的同时也把它滚进视口。
            let (y, m, d) = focus_day.get_untracked();
            restore(date_key(y, m, d));
            // 锚点被滚出视口就收起：留一个挂在屏幕外的面板没有意义。
            let on_gone: Rc<dyn Fn()> = Rc::new(move || close());
            watch.set_value(Some(anchor::watch(anchor_el, panel.into(), spec, Some(on_gone))));
        });
    });

    // 兜底值一律查文案表，且留在属性/文本闭包里 —— 切语言时这两处要跟着变。
    let label_store = StoredValue::new_local(label);
    let blank_store = StoredValue::new_local(placeholder);
    let aria_label = move || {
        let own = label_store.get_value();
        if own.is_empty() {
            t().date_label.to_string()
        } else {
            own
        }
    };

    on_cleanup(move || {
        watch.set_value(None);
        outside.set_value(None);
        if let Some(id) = layer.get_untracked() {
            host.remove(id);
        }
    });

    view! {
        <div class="c-datepicker" data-empty=move || current_key().is_empty().then_some("true")>
            <button
                class="c-datepicker__trigger c-btn"
                type="button"
                aria-haspopup="dialog"
                aria-expanded=move || open.get().to_string()
                aria-label=aria_label
                disabled=disabled
                node_ref=trigger_ref
                on:click=move |_| toggle()
                on:keydown=move |ev: web_sys::KeyboardEvent| {
                    if ev.key() == "ArrowDown" {
                        ev.prevent_default();
                        open_panel();
                    }
                }
            >
                <span class="c-datepicker__value">
                    {move || {
                        if !current_key().is_empty() {
                            return current_key();
                        }
                        let own = blank_store.get_value();
                        if own.is_empty() {
                            t().pick_date.to_string()
                        } else {
                            own
                        }
                    }}
                </span>
                <span class="c-datepicker__icon">
                    <Icon name=IconName::CALENDAR_RANGE size=14 />
                </span>
            </button>

            // 点外关闭不再用全屏遮罩：遮罩留在带 transform 的祖先里会被缩成
            // 祖先那么大，点外面关不掉。改由下面的文档级 pointerdown 判定。
            <Portal>
                {move || view! {
                    <div
                        class="c-datepicker__panel"
                        role="dialog"
                        aria-modal="false"
                        aria-label=move || t().pick_date.to_string()
                        tabindex="-1"
                        node_ref=panel_ref
                        style=move || if open.get() {
                            format!(
                                "z-index:{};position:fixed;left:-10000px;top:0px;visibility:hidden",
                                layer_z()
                            )
                        } else {
                            "display:none".to_string()
                        }
                    >
                <div class="c-datepicker__head">
                    <button
                        class="c-datepicker__nav"
                        type="button"
                        aria-label=move || t().prev_month.to_string()
                        disabled=move || !can_shift(-1)
                        on:click=move |_| shift(-1)
                    >
                        <Icon name=IconName::CHEVRON_LEFT size=14 />
                    </button>
                    <div class="c-datepicker__title">{move || {
                        let (y, m) = view.get();
                        fill(t().month_year_fmt, &[("y", &y.to_string()), ("m", &m.to_string())])
                    }}</div>
                    <button
                        class="c-datepicker__nav"
                        type="button"
                        aria-label=move || t().next_month.to_string()
                        disabled=move || !can_shift(1)
                        on:click=move |_| shift(1)
                    >
                        <Icon name=IconName::CHEVRON_RIGHT size=14 />
                    </button>
                </div>

                <table class="c-datepicker__grid" role="grid" aria-label=move || {
                    let (y, m) = view.get();
                    fill(t().month_year_fmt, &[("y", &y.to_string()), ("m", &m.to_string())])
                }>
                    <thead>
                        <tr>
                            {move || {
                                t().weekdays
                                    .iter()
                                    .map(|w| view! {
                                        <th class="c-datepicker__weekday" scope="col">{*w}</th>
                                    })
                                    .collect_view()
                            }}
                        </tr>
                    </thead>
                    <tbody>
                        {move || {
                            let (vy, vm) = view.get();
                            // 周一起始：先退到本月 1 号所在那一周的周一
                            let back = weekday_monday(vy, vm, 1) as i64;
                            let (sy, sm, sd) = add_days(vy, vm, 1, -back);
                            let sel_key = current_key();
                            let tkey = today_key.get_value();
                            // 固定 6 行：翻月时面板高度不跳，指针不用重新找落点
                            (0..6)
                                .map(|row| {
                                    view! {
                                        <tr>
                                            {(0..7)
                                                .map(|col| {
                                                    let (y, m, d) = add_days(sy, sm, sd, row * 7 + col);
                                                    let key = date_key(y, m, d);
                                                    let tab = if focus_day.get() == (y, m, d) { "0" } else { "-1" };
                                                    let ok = enabled(&key);
                                                    let selected = sel_key == key;
                                                    let is_today = tkey == key;
                                                    let outside = m != vm;
                                                    // 读屏念「2026 年 11 月 20 日」比念裸 key 有用
                                                    let label = fill(
                                                        t().day_label_fmt,
                                                        &[
                                                            ("y", &y.to_string()),
                                                            ("m", &m.to_string()),
                                                            ("d", &d.to_string()),
                                                        ],
                                                    );
                                                    view! {
                                                        <td>
                                                            <button
                                                                class="c-datepicker__day"
                                                                type="button"
                                                                tabindex=tab
                                                                data-day=key
                                                                data-outside=outside.then_some("true")
                                                                aria-label=label
                                                                aria-selected=selected.to_string()
                                                                aria-current=is_today.then_some("date")
                                                                aria-disabled=(!ok).then_some("true")
                                                                on:click=move |_| {
                                                                    if ok {
                                                                        pick(y, m, d);
                                                                    }
                                                                }
                                                                on:keydown=move |ev| on_day_key(ev, y, m, d)
                                                            >
                                                                {d}
                                                            </button>
                                                        </td>
                                                    }
                                                })
                                                .collect_view()}
                                        </tr>
                                    }
                                })
                                .collect_view()
                        }}
                    </tbody>
                </table>

                {clearable.then(|| view! {
                    <div class="c-datepicker__foot">
                        <button
                            class="c-datepicker__clear"
                            type="button"
                            disabled=move || current_key().is_empty()
                            on:click=move |_| clear()
                        >
                            {move || t().clear}
                        </button>
                    </div>
                })}
                    </div>
                }}
            </Portal>
        </div>
    }
}

/* ==========================================================================
   日期区间 DateRange
   ========================================================================== */

/// 日期区间：单月面板，两次点击定「起 → 止」。值是 `(YYYY-MM-DD, YYYY-MM-DD)`，
/// 与 `DatePicker` 同一套字符串约定（定宽，字符串比较即日期比较）。
///
/// 三件容易被做错的事，这里定死：
/// 1. **顺序**：第二次点的日子早于第一次就交换，永远不产出逆序区间；
/// 2. **不死锁**：已经有完整区间时再点任意一天，就从那天重新开始（旧区间只停止
///    高亮，新值在第二次点击时才上报），不会出现「点哪都没反应」；
/// 3. **预览**：终点未定时，悬停到哪天就把起点到那天涂上 `data-preview`；
///    键盘移动焦点走同一条预览路径，键盘用户点之前也看得见会选中什么。
///
/// 面板是 `Portal` + `anchor` 定位（红线 4）；Esc 只交给 `OverlayHost`，
/// 组件自己不挂 `document` 监听。
#[component]
pub fn DateRange(
    #[prop(into, optional)] value: MaybeProp<(String, String)>,
    #[prop(into, optional)] min: String,
    #[prop(into, optional)] max: String,
    #[prop(into, optional)] label: String,
    #[prop(into, optional)] placeholder: String,
    /// 非空时作为触发器的内联宽度（如 `"280px"`）；空则跟 `DatePicker` 同宽
    #[prop(into, optional)] width: String,
    /// 面板底部是否给「清除」
    #[prop(default = true)] clearable: bool,
    #[prop(optional)] disabled: bool,
    #[prop(optional)] on_change: Option<Callback<(String, String)>>,
) -> impl IntoView {
    let host = OverlayHost::use_or_provide();
    let trigger_ref = NodeRef::<html::Button>::new();
    let panel_ref = NodeRef::<html::Div>::new();

    let open = RwSignal::new(false);
    let layer = RwSignal::new(None::<OverlayId>);
    let watch = StoredValue::new_local(None::<AnchorWatch>);
    let outside = StoredValue::new_local(None::<GlobalListener>);
    let view = RwSignal::new({
        let t = today();
        (t.0, t.1)
    });
    let focus_day = RwSignal::new(today());
    // 第一次点击定下的起点；`None` = 还在等第一次点击
    let pending = RwSignal::new(None::<(i32, u32, u32)>);
    // 指针停在哪天（键盘移动时清空，让预览跟着焦点走）
    let hover = RwSignal::new(None::<(i32, u32, u32)>);

    let lo = StoredValue::new(min.trim().to_string());
    let hi = StoredValue::new(max.trim().to_string());
    let today_key = StoredValue::new({
        let t = today();
        date_key(t.0, t.1, t.2)
    });

    let enabled = move |key: &str| {
        let lo = lo.get_value();
        let hi = hi.get_value();
        (lo.is_empty() || key >= lo.as_str()) && (hi.is_empty() || key <= hi.as_str())
    };

    let clamp_day = move |y: i32, m: u32, d: u32| -> (i32, u32, u32) {
        let key = date_key(y, m, d);
        let lo = lo.get_value();
        if !lo.is_empty() && key.as_str() < lo.as_str() {
            if let Some(v) = parse_date(&lo) {
                return v;
            }
        }
        let hi = hi.get_value();
        if !hi.is_empty() && key.as_str() > hi.as_str() {
            if let Some(v) = parse_date(&hi) {
                return v;
            }
        }
        (y, m, d)
    };

    // 外部值统一成定宽 key：`2026-1-5` 这种写法也认得，比较和显示都用归一化后的
    let pair = move || -> (String, String) {
        let (a, b) = value.get().unwrap_or_default();
        (
            parse_date(&a)
                .map(|(y, m, d)| date_key(y, m, d))
                .unwrap_or_default(),
            parse_date(&b)
                .map(|(y, m, d)| date_key(y, m, d))
                .unwrap_or_default(),
        )
    };
    let start_key = move || pair().0;
    let end_key = move || pair().1;

    // 已提交的区间（两端都合法才算）。排序交给 order_pair，调用方写反也不会画歪
    let committed = move || -> Option<((i32, u32, u32), (i32, u32, u32))> {
        match (parse_date(&start_key()), parse_date(&end_key())) {
            (Some(a), Some(b)) => Some(order_pair(a, b)),
            _ => None,
        }
    };

    // 三种格子外观各自独立求值：属性级响应式，不重建 DOM ——
    // 整块重建会把键盘焦点连同节点一起丢掉，鼠标一划过就把焦点赶走。
    let is_selected = move |y: i32, m: u32, d: u32| -> bool {
        match pending.get() {
            // 正在重选：旧区间的端点不再算「已选」，否则用户看不出自己开始了新选择
            Some(p) => p == (y, m, d),
            None => committed()
                .map(|(a, b)| (y, m, d) == a || (y, m, d) == b)
                .unwrap_or(false),
        }
    };
    let in_range = move |y: i32, m: u32, d: u32| -> bool {
        if pending.get().is_some() {
            return false;
        }
        match committed() {
            Some((a, b)) => {
                let di = days_from_civil(y, m, d);
                di > days_from_civil(a.0, a.1, a.2) && di < days_from_civil(b.0, b.1, b.2)
            }
            None => false,
        }
    };
    let previewing = move |y: i32, m: u32, d: u32| -> bool {
        let Some(p) = pending.get() else { return false };
        if p == (y, m, d) {
            return false;
        }
        // 指针在哪天算哪天；指针没进过网格（纯键盘）就跟着焦点走
        let Some(h) = hover.get().or_else(|| Some(focus_day.get())) else {
            return false;
        };
        let anchor = days_from_civil(p.0, p.1, p.2);
        let head = days_from_civil(h.0, h.1, h.2);
        let di = days_from_civil(y, m, d);
        di >= anchor.min(head) && di <= anchor.max(head)
    };

    let restore = move |key: String| {
        schedule(move || {
            let Some(panel) = panel_ref.get() else { return };
            let sel = format!(".c-datepicker__day[data-day=\"{key}\"]");
            if let Ok(Some(el)) = panel.query_selector(&sel) {
                if let Ok(el) = el.dyn_into::<web_sys::HtmlElement>() {
                    let _ = el.focus();
                }
            }
        });
    };

    // 焦点是否还在网格里：翻月按钮被鼠标点过之后不该把焦点抢回格子
    let in_grid = move || {
        web_sys::window()
            .and_then(|w| w.document())
            .and_then(|d| d.active_element())
            .map(|el| el.class_list().contains("c-datepicker__day"))
            .unwrap_or(false)
    };

    let close = move || {
        open.set(false);
        // 收起时把「等第二个点」的状态也清掉：下次打开是一次全新的选择，
        // 否则用户会看到上次留下的半个区间
        pending.set(None);
        hover.set(None);
        watch.set_value(None);
        outside.set_value(None);
        if let Some(id) = layer.get_untracked() {
            host.remove(id);
            layer.set(None);
        }
        if let Some(el) = trigger_ref.get() {
            let _ = el.focus();
        }
    };

    let emit = move |a: (i32, u32, u32), b: (i32, u32, u32)| {
        let (x, y) = order_pair(a, b);
        if let Some(cb) = on_change {
            cb.run((
                date_key(x.0, x.1, x.2),
                date_key(y.0, y.1, y.2),
            ));
        }
    };

    // 点击 = 键盘 Enter：两条入口必须完全同义，否则鼠标能选、键盘不能
    let press = move |y: i32, m: u32, d: u32| {
        let key = date_key(y, m, d);
        if !enabled(&key) {
            return;
        }
        match pending.get_untracked() {
            None => {
                pending.set(Some((y, m, d)));
                hover.set(None);
            }
            Some(first) => {
                pending.set(None);
                hover.set(None);
                close();
                emit(first, (y, m, d));
            }
        }
    };

    let clear = move || {
        close();
        if let Some(cb) = on_change {
            cb.run((String::new(), String::new()));
        }
    };

    let open_panel = move || {
        if disabled || layer.get_untracked().is_some() {
            return;
        }
        // 打开时落在已选起点（只有终点时落在终点），都没有就落今天
        let seed = committed()
            .map(|(a, _)| a)
            .or_else(|| parse_date(&start_key()))
            .or_else(|| parse_date(&end_key()))
            .unwrap_or_else(today);
        let seed = clamp_day(seed.0, seed.1, seed.2);
        view.set((seed.0, seed.1));
        focus_day.set(seed);
        pending.set(None);
        hover.set(None);
        // `push_adopted`：在气泡 / 流程面板里时挂到容器那层下面，否则等价 `push`。
        let id = host.push_adopted(OverlayKind::Popover, Callback::new(move |_| close()));
        layer.set(Some(id));
        open.set(true);
    };

    let toggle = move || {
        if open.get_untracked() {
            close();
        } else {
            open_panel();
        }
    };

    let shift = move |dir: i32| {
        let (fy, fm, fd) = focus_day.get_untracked();
        let (ty, tm, td) = add_months(fy, fm, fd, dir);
        let (ty, tm, td) = clamp_day(ty, tm, td);
        focus_day.set((ty, tm, td));
        view.set((ty, tm));
        hover.set(None);
        if in_grid() {
            restore(date_key(ty, tm, td));
        }
    };

    let can_shift = move |dir: i32| {
        let (vy, vm) = view.get_untracked();
        let (ty, tm, _) = add_months(vy, vm, 1, dir);
        let first = date_key(ty, tm, 1);
        let last = date_key(ty, tm, days_in_month(ty, tm));
        let lo = lo.get_value();
        let hi = hi.get_value();
        (lo.is_empty() || last.as_str() >= lo.as_str())
            && (hi.is_empty() || first.as_str() <= hi.as_str())
    };

    let on_day_key = move |ev: web_sys::KeyboardEvent, y: i32, m: u32, d: u32| {
        if disabled {
            return;
        }
        let target = match ev.key().as_str() {
            "ArrowLeft" => Some(add_days(y, m, d, -1)),
            "ArrowRight" => Some(add_days(y, m, d, 1)),
            "ArrowUp" => Some(add_days(y, m, d, -7)),
            "ArrowDown" => Some(add_days(y, m, d, 7)),
            "PageUp" => Some(add_months(y, m, d, -1)),
            "PageDown" => Some(add_months(y, m, d, 1)),
            "Home" => Some(add_days(y, m, d, -(weekday_monday(y, m, d) as i64))),
            "End" => Some(add_days(y, m, d, 6 - weekday_monday(y, m, d) as i64)),
            _ => None,
        };
        if let Some((ty, tm, td)) = target {
            ev.prevent_default();
            let (ty, tm, td) = clamp_day(ty, tm, td);
            view.set((ty, tm));
            focus_day.set((ty, tm, td));
            // 键盘移动就把指针的悬停作废，预览跟着焦点走
            hover.set(None);
            restore(date_key(ty, tm, td));
            return;
        }
        if ev.key() == "Enter" || ev.key() == " " {
            ev.prevent_default();
            press(y, m, d);
        }
    };

    let layer_z = move || {
        layer
            .get()
            .map(|id| host.z(id))
            .unwrap_or(OverlayKind::Popover.base_z())
    };

    Effect::new(move |_| {
        let anchor_el = trigger_ref
            .get()
            .map(|b| b.unchecked_into::<web_sys::Element>());
        let panel = panel_ref.get();
        if !open.get() {
            watch.set_value(None);
            outside.set_value(None);
            return;
        }
        let (Some(anchor_el), Some(panel)) = (anchor_el, panel) else {
            return;
        };

        if outside.with_value(|v| v.is_none()) {
            let trigger_key = trigger_ref;
            let panel_key = panel_ref;
            if let Some(listener) = listen_document("pointerdown", move |ev| {
                let Some(target) = ev
                    .target()
                    .and_then(|t| t.dyn_into::<web_sys::Element>().ok())
                else {
                    return;
                };
                let node: &web_sys::Node = target.unchecked_ref();
                let inside_trigger = trigger_key
                    .get()
                    .map(|t| t.contains(Some(node)))
                    .unwrap_or(false);
                let inside_panel = panel_key
                    .get()
                    .map(|p| p.contains(Some(node)))
                    .unwrap_or(false);
                if !inside_trigger && !inside_panel {
                    close();
                }
            }) {
                outside.set_value(Some(listener));
            }
        }

        schedule(move || {
            if !open.get_untracked() {
                return;
            }
            if !anchor_el.is_connected() || !panel.is_connected() {
                return;
            }
            // 把面板交给栈：外层气泡的「点外关闭」要认出「这一下点的是我的子面板」。
            if let Some(id) = layer.get_untracked() {
                host.bind(id, panel.clone().into());
            }
            let spec = AnchorSpec {
                match_width: false,
                min_width: 236.0,
                scroll: false,
                ..AnchorSpec::bubble()
            };
            anchor::place_and_apply(&anchor_el, &panel, spec);
            let (y, m, d) = focus_day.get_untracked();
            restore(date_key(y, m, d));
            let on_gone: Rc<dyn Fn()> = Rc::new(move || close());
            watch.set_value(Some(anchor::watch(anchor_el, panel.into(), spec, Some(on_gone))));
        });
    });

    // 与 DatePicker 同一套：兜底查表，留在闭包里。
    let label_store = StoredValue::new_local(label);
    let blank_store = StoredValue::new_local(placeholder);
    let aria_label = move || {
        let own = label_store.get_value();
        if own.is_empty() {
            t().date_range_label.to_string()
        } else {
            own
        }
    };
    let width_style = if width.trim().is_empty() {
        String::new()
    } else {
        format!("width:{}", width.trim())
    };

    on_cleanup(move || {
        watch.set_value(None);
        outside.set_value(None);
        if let Some(id) = layer.get_untracked() {
            host.remove(id);
        }
    });

    view! {
        <div
            class="c-datepicker c-daterange"
            data-empty=move || {
                let (a, b) = pair();
                (a.is_empty() && b.is_empty()).then_some("true")
            }
        >
            <button
                class="c-datepicker__trigger c-btn"
                type="button"
                style=width_style
                aria-haspopup="dialog"
                aria-expanded=move || open.get().to_string()
                aria-label=aria_label
                disabled=disabled
                node_ref=trigger_ref
                on:click=move |_| toggle()
                on:keydown=move |ev: web_sys::KeyboardEvent| {
                    if ev.key() == "ArrowDown" {
                        ev.prevent_default();
                        open_panel();
                    }
                }
            >
                <span class="c-datepicker__value">
                    {move || {
                        let (a, b) = pair();
                        match (a.is_empty(), b.is_empty()) {
                            (true, true) => {
                                let own = blank_store.get_value();
                                if own.is_empty() {
                                    t().pick_range_blank.to_string()
                                } else {
                                    own
                                }
                            }
                            (false, true) => format!("{a} → …"),
                            (true, false) => format!("… → {b}"),
                            _ => format!("{a} → {b}"),
                        }
                    }}
                </span>
                <span class="c-datepicker__icon">
                    <Icon name=IconName::CALENDAR_RANGE size=14 />
                </span>
            </button>

            <Portal>
                {move || view! {
                    <div
                        class="c-datepicker__panel c-daterange__panel"
                        role="dialog"
                        aria-modal="false"
                        aria-label=move || t().pick_date_range.to_string()
                        tabindex="-1"
                        node_ref=panel_ref
                        style=move || if open.get() {
                            format!(
                                "z-index:{};position:fixed;left:-10000px;top:0px;visibility:hidden",
                                layer_z()
                            )
                        } else {
                            "display:none".to_string()
                        }
                    >
                        <div class="c-datepicker__head">
                            <button
                                class="c-datepicker__nav"
                                type="button"
                                aria-label=move || t().prev_month.to_string()
                                disabled=move || !can_shift(-1)
                                on:click=move |_| shift(-1)
                            >
                                <Icon name=IconName::CHEVRON_LEFT size=14 />
                            </button>
                            <div class="c-datepicker__title">{move || {
                                let (y, m) = view.get();
                                fill(t().month_year_fmt, &[("y", &y.to_string()), ("m", &m.to_string())])
                            }}</div>
                            <button
                                class="c-datepicker__nav"
                                type="button"
                                aria-label=move || t().next_month.to_string()
                                disabled=move || !can_shift(1)
                                on:click=move |_| shift(1)
                            >
                                <Icon name=IconName::CHEVRON_RIGHT size=14 />
                            </button>
                        </div>

                        <table
                            class="c-datepicker__grid"
                            role="grid"
                            aria-label=move || {
                                let (y, m) = view.get();
                                fill(t().month_year_fmt, &[("y", &y.to_string()), ("m", &m.to_string())])
                            }
                            // 指针离开网格就撤掉预览：预览是「会选到哪」，鼠标已经不在了
                            // 还留着一条带子会让人以为那是已选区间
                            on:pointerleave=move |_| hover.set(None)
                        >
                            <thead>
                                <tr>
                                    {move || {
                                        t().weekdays
                                            .iter()
                                            .map(|w| view! {
                                                <th class="c-datepicker__weekday" scope="col">{*w}</th>
                                            })
                                            .collect_view()
                                    }}
                                </tr>
                            </thead>
                            <tbody>
                                {move || {
                                    // 这里只读 view：换月才重建 42 格（必须重建，日号变了）。
                                    // 选中 / 区间 / 预览都挂在每格的响应式属性上。
                                    let (vy, vm) = view.get();
                                    let back = weekday_monday(vy, vm, 1) as i64;
                                    let (sy, sm, sd) = add_days(vy, vm, 1, -back);
                                    let tkey = today_key.get_value();
                                    (0..6)
                                        .map(|row| {
                                            view! {
                                                <tr>
                                                    {(0..7)
                                                        .map(|col| {
                                                            let (y, m, d) = add_days(sy, sm, sd, row * 7 + col);
                                                            let key = date_key(y, m, d);
                                                            let ok = enabled(&key);
                                                            let is_today = tkey == key;
                                                            let outside = m != vm;
                                                            let label = fill(
                                                                t().day_label_fmt,
                                                                &[
                                                                    ("y", &y.to_string()),
                                                                    ("m", &m.to_string()),
                                                                    ("d", &d.to_string()),
                                                                ],
                                                            );
                                                            view! {
                                                                <td
                                                                    role="gridcell"
                                                                    aria-selected=move || is_selected(y, m, d).to_string()
                                                                >
                                                                    <button
                                                                        class="c-datepicker__day"
                                                                        type="button"
                                                                        tabindex=move || if focus_day.get() == (y, m, d) { "0" } else { "-1" }
                                                                        data-day=key
                                                                        data-outside=outside.then_some("true")
                                                                        data-in-range=move || in_range(y, m, d).then_some("true")
                                                                        data-preview=move || previewing(y, m, d).then_some("true")
                                                                        aria-label=label
                                                                        aria-current=is_today.then_some("date")
                                                                        aria-disabled=(!ok).then_some("true")
                                                                        on:pointerenter=move |_| hover.set(Some((y, m, d)))
                                                                        on:click=move |_| press(y, m, d)
                                                                        on:keydown=move |ev| on_day_key(ev, y, m, d)
                                                                    >
                                                                        {d}
                                                                    </button>
                                                                </td>
                                                            }
                                                        })
                                                        .collect_view()}
                                                </tr>
                                            }
                                        })
                                        .collect_view()
                                }}
                            </tbody>
                        </table>

                        {clearable.then(|| view! {
                            <div class="c-datepicker__foot">
                                <button
                                    class="c-datepicker__clear"
                                    type="button"
                                    disabled=move || {
                                        let (a, b) = pair();
                                        a.is_empty() && b.is_empty()
                                    }
                                    on:click=move |_| clear()
                                >
                                    {move || t().clear}
                                </button>
                            </div>
                        })}
                    </div>
                }}
            </Portal>
        </div>
    }
}

/* ==========================================================================
   时间 TimePicker（竖向循环拨号器 · 滚轮 / 拖拽 / 点击跳转）
   ========================================================================== */

/// 单列竖向循环拨号轮：始终显示 5 行（-2, -1, 0, +1, +2），首尾无限循环。
/// 支持滚轮（wheel）、竖向拖拽（pointer drag）、点击任意行直达与方向键步进。
#[component]
fn TimeWheelColumn(
    #[prop(into)] title: Signal<String>,
    len: usize,
    step: u32,
    offset_base: u32,
    selected_idx: Signal<usize>,
    disabled: bool,
    on_select: Callback<usize>,
) -> impl IntoView {
    use std::cell::RefCell;
    use std::rc::Rc;

    const ROW_H: f64 = 32.0;

    let count = len.max(1);
    let init_idx = selected_idx.get_untracked() as f64;
    let pos = RwSignal::new(init_idx);
    let dragging = RwSignal::new(false);
    let last_y = RwSignal::new(0.0f64);
    let last_ts = RwSignal::new(0.0f64);
    let last_emitted = RwSignal::new(selected_idx.get_untracked().rem_euclid(count));
    let velocity = RwSignal::new(0.0f64); // items/sec
    let snap_target = RwSignal::new(Option::<f64>::None);
    let animating = RwSignal::new(false);
    let anim_handle: StoredValue<Option<i32>, LocalStorage> = StoredValue::new_local(None);
    let anim_cb: StoredValue<Option<Rc<RefCell<Option<wasm_bindgen::closure::Closure<dyn FnMut(f64)>>>>>, LocalStorage> =
        StoredValue::new_local(None);

    let emit_if_changed = move |p: f64| {
        let idx = (p.round() as isize).rem_euclid(count as isize) as usize;
        if idx != last_emitted.get_untracked() {
            last_emitted.set(idx);
            on_select.run(idx);
        }
    };

    let stop_anim = move || {
        animating.set(false);
        if let Some(id) = anim_handle.get_value() {
            if let Some(w) = web_sys::window() {
                let _ = w.cancel_animation_frame(id);
            }
            anim_handle.set_value(None);
        }
    };

    let start_anim = move || {
        if animating.get_untracked() {
            return;
        }
        let Some(win) = web_sys::window() else { return };
        animating.set(true);
        let prev_ts = Rc::new(RefCell::new(None::<f64>));
        let closure_slot: Rc<RefCell<Option<wasm_bindgen::closure::Closure<dyn FnMut(f64)>>>> =
            Rc::new(RefCell::new(None));
        anim_cb.set_value(Some(closure_slot.clone()));
        let slot_clone = closure_slot.clone();

        let cb = wasm_bindgen::closure::Closure::<dyn FnMut(f64)>::new(move |ts: f64| {
            if !animating.get_untracked() {
                return;
            }
            let dt = {
                let mut prev = prev_ts.borrow_mut();
                let d = prev.map(|t| ((ts - t) / 1000.0).clamp(0.001, 0.05)).unwrap_or(1.0 / 60.0);
                *prev = Some(ts);
                d
            };

            let cur = pos.get_untracked();
            if let Some(target) = snap_target.get_untracked() {
                // Critically-damped smooth glide / snap ease toward target
                let diff = target - cur;
                if diff.abs() < 0.003 {
                    pos.set(target);
                    emit_if_changed(target);
                    snap_target.set(None);
                    velocity.set(0.0);
                    animating.set(false);
                    anim_handle.set_value(None);
                    return;
                }
                let alpha = 1.0 - (-16.0 * dt).exp();
                let next = cur + diff * alpha;
                pos.set(next);
                emit_if_changed(next);
            } else {
                // Free inertial coast with smooth friction, then snap cleanly to nearest integer
                let mut v = velocity.get_untracked();
                let next = cur + v * dt;
                v *= (-5.4 * dt).exp();
                pos.set(next);
                velocity.set(v);
                emit_if_changed(next);
                if v.abs() < 1.35 {
                    snap_target.set(Some(next.round()));
                }
            }

            if let Some(w) = web_sys::window() {
                if let Some(ref c) = *slot_clone.borrow() {
                    if let Ok(id) = w.request_animation_frame(c.as_ref().unchecked_ref()) {
                        anim_handle.set_value(Some(id));
                    }
                }
            }
        });

        let id = win.request_animation_frame(cb.as_ref().unchecked_ref()).ok();
        *closure_slot.borrow_mut() = Some(cb);
        anim_handle.set_value(id);
    };

    let glide_by = move |delta: isize| {
        if disabled {
            return;
        }
        let base_target = snap_target
            .get_untracked()
            .unwrap_or_else(|| pos.get_untracked().round());
        velocity.set(0.0);
        snap_target.set(Some(base_target + delta as f64));
        start_anim();
    };

    // Keep wheel synced smoothly when external buttons (e.g. 此刻 / Now) change selected_idx
    Effect::new(move |_| {
        let ext = selected_idx.get().rem_euclid(count);
        if dragging.get_untracked() || animating.get_untracked() {
            return;
        }
        let cur = pos.get_untracked();
        let cur_idx = (cur.round() as isize).rem_euclid(count as isize) as usize;
        if ext != cur_idx {
            let mut delta = ext as isize - cur_idx as isize;
            let half = (count as isize) / 2;
            if delta > half {
                delta -= count as isize;
            } else if delta < -half {
                delta += count as isize;
            }
            last_emitted.set(ext);
            snap_target.set(Some(cur.round() + delta as f64));
            start_anim();
        }
    });

    on_cleanup(move || {
        stop_anim();
        anim_cb.set_value(None);
    });

    view! {
        <div class="c-timepicker__wheel-col">
            <div class="c-timepicker__wheel-head">{move || title.get()}</div>
            <div
                class="c-timepicker__drum"
                role="listbox"
                tabindex=if disabled { "-1" } else { "0" }
                aria-label=move || title.get()
                on:wheel=move |ev: web_sys::WheelEvent| {
                    if disabled {
                        return;
                    }
                    ev.prevent_default();
                    let dy = ev.delta_y();
                    if dy.abs() < 0.5 {
                        return;
                    }
                    // Smoothly accumulate fractional wheel travel and glide-snap to nearest row
                    let cur = snap_target.get_untracked().unwrap_or_else(|| pos.get_untracked());
                    let step_delta = if ev.delta_mode() == 1 {
                        dy.signum()
                    } else {
                        (dy / 48.0).clamp(-3.0, 3.0)
                    };
                    let next_target = (cur + step_delta).round();
                    velocity.set(0.0);
                    snap_target.set(Some(if next_target == cur.round() {
                        cur.round() + dy.signum()
                    } else {
                        next_target
                    }));
                    start_anim();
                }
                on:pointerdown=move |ev: web_sys::PointerEvent| {
                    if disabled || ev.button() != 0 {
                        return;
                    }
                    stop_anim();
                    snap_target.set(None);
                    velocity.set(0.0);
                    dragging.set(true);
                    let y = ev.client_y() as f64;
                    last_y.set(y);
                    last_ts.set(js_sys::Date::now());
                    if let Some(el) = ev.current_target().and_then(|t| t.dyn_into::<web_sys::Element>().ok()) {
                        let _ = el.set_pointer_capture(ev.pointer_id());
                    }
                }
                on:pointermove=move |ev: web_sys::PointerEvent| {
                    if !dragging.get_untracked() {
                        return;
                    }
                    let y = ev.client_y() as f64;
                    let now = js_sys::Date::now();
                    let dy = y - last_y.get_untracked();
                    let dt = ((now - last_ts.get_untracked()) / 1000.0).clamp(0.004, 0.12);
                    last_y.set(y);
                    last_ts.set(now);

                    let d_items = -dy / ROW_H;
                    let next = pos.get_untracked() + d_items;
                    pos.set(next);
                    // Low-pass filter instantaneous drag velocity for natural fling feel
                    let inst_v = (d_items / dt).clamp(-28.0, 28.0);
                    let prev_v = velocity.get_untracked();
                    velocity.set(prev_v * 0.45 + inst_v * 0.55);
                    emit_if_changed(next);
                }
                on:pointerup=move |ev: web_sys::PointerEvent| {
                    if !dragging.get_untracked() {
                        return;
                    }
                    dragging.set(false);
                    if let Some(el) = ev.current_target().and_then(|t| t.dyn_into::<web_sys::Element>().ok()) {
                        let _ = el.release_pointer_capture(ev.pointer_id());
                    }
                    let v = velocity.get_untracked();
                    if v.abs() > 1.8 {
                        snap_target.set(None);
                    } else {
                        snap_target.set(Some(pos.get_untracked().round()));
                    }
                    start_anim();
                }
                on:pointercancel=move |_| {
                    if dragging.get_untracked() {
                        dragging.set(false);
                        snap_target.set(Some(pos.get_untracked().round()));
                        start_anim();
                    }
                }
                on:keydown=move |ev: web_sys::KeyboardEvent| {
                    match ev.key().as_str() {
                        "ArrowUp" => {
                            ev.prevent_default();
                            glide_by(-1);
                        }
                        "ArrowDown" => {
                            ev.prevent_default();
                            glide_by(1);
                        }
                        "PageUp" => {
                            ev.prevent_default();
                            glide_by(-5);
                        }
                        "PageDown" => {
                            ev.prevent_default();
                            glide_by(5);
                        }
                        _ => {}
                    }
                }
            >
                {[-3isize, -2, -1, 0, 1, 2, 3]
                    .into_iter()
                    .map(|off| {
                        let text_sig = move || {
                            let base = pos.get().floor() as isize;
                            let idx = (base + off).rem_euclid(count as isize) as usize;
                            let val = offset_base + idx as u32 * step;
                            format!("{val:02}")
                        };
                        let style_sig = move || {
                            let p = pos.get();
                            let frac = p - p.floor();
                            let d = off as f64 - frac;
                            let abs_d = d.abs();
                            let y_px = d * ROW_H;
                            let op = (1.0 - abs_d * 0.36).clamp(0.14, 1.0);
                            let sc = (1.0 - abs_d * 0.085).clamp(0.76, 1.0);
                            let fw = if abs_d < 0.45 { 600 } else { 400 };
                            format!(
                                "transform:translate3d(0,calc(-50% + {y_px:.2}px),0) scale({sc:.3});opacity:{op:.3};font-weight:{fw}"
                            )
                        };
                        let selected_sig = move || {
                            let p = pos.get();
                            let frac = p - p.floor();
                            ((off as f64 - frac).abs() < 0.45).to_string()
                        };
                        view! {
                            <button
                                class="c-timepicker__drum-row"
                                type="button"
                                tabindex="-1"
                                role="option"
                                aria-selected=selected_sig
                                style=style_sig
                                on:click=move |_| {
                                    if !disabled && !dragging.get_untracked() {
                                        let p = pos.get_untracked();
                                        let base = p.floor();
                                        let target = base + off as f64;
                                        if (target - p).abs() > 0.2 {
                                            velocity.set(0.0);
                                            snap_target.set(Some(target));
                                            start_anim();
                                        }
                                    }
                                }
                            >
                                {text_sig}
                            </button>
                        }
                    })
                    .collect_view()}
            </div>
        </div>
    }
}

/// 时间选择。值是 `HH:mm`；`show_seconds` 打开时是 `HH:mm:ss`。
///
/// - **默认模式（macOS 紧凑分段步进器）**：`[ 09 : 30  ▲▼ ]`，支持点击分段选中（蓝色高亮块）、
///   键盘直接输入两位数字自动跳格、↑/↓ 与鼠标滚轮步进、右侧微步进器调节当前段；
///   零弹窗即可完成录入，视觉与交互完全对齐 macOS / SwiftUI 27 原生 `DatePicker`。
/// - **`wheel = true`**：紧凑触发按钮 + Liquid Glass 弹层竖向循环拨号轮。
/// - **`grid = true`**：原地展开竖向循环拨号轮。
#[component]
pub fn TimePicker(
    #[prop(into, optional)] value: MaybeProp<String>,
    #[prop(optional)] hour12: bool,
    #[prop(into, optional)] label: String,
    #[prop(optional)] disabled: bool,
    /// 秒的步进（1..=60，常用 15 / 30 / 60）。60 = 只到分钟
    #[prop(default = 60)] step_secs: u32,
    /// 值写成 `HH:mm:ss`，并显示秒列
    #[prop(optional)] show_seconds: bool,
    /// 弹层竖向循环拨号轮模式（保留给需要滚轮弹层的场景）
    #[prop(optional)] wheel: bool,
    /// 内联直接展开竖向循环拨号器
    #[prop(optional)] grid: bool,
    #[prop(optional)] on_change: Option<Callback<String>>,
) -> impl IntoView {
    let step = norm_step(step_secs);
    let sec_step = if show_seconds { step.min(60).max(1) } else { 60 };
    let sec_cells = (60 / sec_step).max(1) as usize;

    let host = OverlayHost::use_or_provide();
    let trigger_ref = NodeRef::<html::Button>::new();
    let panel_ref = NodeRef::<html::Div>::new();
    let open = RwSignal::new(false);
    let layer = RwSignal::new(None::<OverlayId>);
    let watch = StoredValue::new_local(None::<AnchorWatch>);
    let outside = StoredValue::new_local(None::<GlobalListener>);

    let total = move || parse_time(&value.get().unwrap_or_default());
    let current_secs = move || total().unwrap_or(9 * 3600 + 30 * 60);
    let hour24 = move || current_secs() / 3600;
    let minute = move || (current_secs() / 60) % 60;
    let second = move || current_secs() % 60;
    let is_pm = move || hour24() >= 12;

    let emit_hms = move |h: u32, m: u32, s: u32| {
        let raw = (h % 24) * 3600 + (m % 60) * 60 + (s % 60);
        let snapped = snap_seconds(raw, if show_seconds { sec_step } else { 60 });
        if let Some(cb) = on_change {
            cb.run(format_time(snapped, show_seconds));
        }
    };

    let close = move || {
        open.set(false);
        watch.set_value(None);
        outside.set_value(None);
        if let Some(id) = layer.get_untracked() {
            host.remove(id);
            layer.set(None);
        }
        if let Some(el) = trigger_ref.get() {
            let _ = el.focus();
        }
    };

    let open_panel = move || {
        if disabled || layer.get_untracked().is_some() {
            return;
        }
        let id = host.push_adopted(OverlayKind::Popover, Callback::new(move |_| close()));
        layer.set(Some(id));
        open.set(true);
    };

    let toggle = move || {
        if open.get_untracked() {
            close();
        } else {
            open_panel();
        }
    };

    let layer_z = move || {
        layer
            .get()
            .map(|id| host.z(id))
            .unwrap_or(OverlayKind::Popover.base_z())
    };

    Effect::new(move |_| {
        let anchor_el = trigger_ref
            .get()
            .map(|b| b.unchecked_into::<web_sys::Element>());
        let panel = panel_ref.get();
        if !open.get() {
            watch.set_value(None);
            outside.set_value(None);
            return;
        }
        let (Some(anchor_el), Some(panel)) = (anchor_el, panel) else {
            return;
        };

        if outside.with_value(|v| v.is_none()) {
            let trigger_key = trigger_ref;
            let panel_key = panel_ref;
            if let Some(listener) = listen_document("pointerdown", move |ev| {
                let Some(target) = ev
                    .target()
                    .and_then(|t| t.dyn_into::<web_sys::Element>().ok())
                else {
                    return;
                };
                let node: &web_sys::Node = target.unchecked_ref();
                let inside_trigger = trigger_key
                    .get()
                    .map(|t| t.contains(Some(node)))
                    .unwrap_or(false);
                let inside_panel = panel_key
                    .get()
                    .map(|p| p.contains(Some(node)))
                    .unwrap_or(false);
                if !inside_trigger && !inside_panel {
                    close();
                }
            }) {
                outside.set_value(Some(listener));
            }
        }

        schedule(move || {
            if !open.get_untracked() || !anchor_el.is_connected() || !panel.is_connected() {
                return;
            }
            if let Some(id) = layer.get_untracked() {
                host.bind(id, panel.clone().into());
            }
            let min_w = if show_seconds { 244.0 } else { 184.0 };
            let spec = AnchorSpec {
                match_width: false,
                min_width: min_w,
                scroll: false,
                ..AnchorSpec::bubble()
            };
            anchor::place_and_apply(&anchor_el, &panel, spec);
            crate::base::svg_lens::refresh_lens_for(&panel);
            let on_gone: Rc<dyn Fn()> = Rc::new(move || close());
            watch.set_value(Some(anchor::watch(anchor_el, panel.into(), spec, Some(on_gone))));
        });
    });

    on_cleanup(move || {
        watch.set_value(None);
        outside.set_value(None);
        if let Some(id) = layer.get_untracked() {
            host.remove(id);
        }
    });

    let label_store = StoredValue::new_local(label);
    let aria_label = move || {
        let own = label_store.get_value();
        if own.is_empty() {
            t().time_label.to_string()
        } else {
            own
        }
    };

    let display_text = move || match total() {
        None => {
            if show_seconds {
                "--:--:--".to_string()
            } else {
                "--:--".to_string()
            }
        }
        Some(secs) => {
            let h24 = secs / 3600;
            let m = (secs / 60) % 60;
            let s = secs % 60;
            let dh = if hour12 {
                ((h24 + 11) % 12) + 1
            } else {
                h24
            };
            let base = if show_seconds {
                format!("{dh:02}:{m:02}:{s:02}")
            } else {
                format!("{dh:02}:{m:02}")
            };
            if hour12 {
                format!("{base} {}", if h24 >= 12 { t().pm } else { t().am })
            } else {
                base
            }
        }
    };

    let hour_idx = Signal::derive(move || {
        let h24 = hour24() as usize;
        if hour12 {
            let rem = h24 % 12;
            if rem == 0 { 11 } else { rem - 1 }
        } else {
            h24
        }
    });
    let min_idx = Signal::derive(move || minute() as usize);
    let sec_idx = Signal::derive(move || (second() / sec_step) as usize % sec_cells);

    let render_wheels = move || {
        view! {
            <div class="c-timepicker__wheel-stage">
                <div class="c-timepicker__wheel-band" aria-hidden="true"></div>
                <div class="c-timepicker__wheel-cols">
                    <TimeWheelColumn
                        title=Signal::derive(move || t().hour.to_string())
                        len=if hour12 { 12 } else { 24 }
                        step=1
                        offset_base=if hour12 { 1 } else { 0 }
                        selected_idx=hour_idx
                        disabled=disabled
                        on_select=Callback::new(move |idx: usize| {
                            let h24 = if hour12 {
                                let chosen = (idx as u32 + 1) % 12;
                                chosen + if is_pm() { 12 } else { 0 }
                            } else {
                                idx as u32
                            };
                            emit_hms(h24, minute(), second());
                        })
                    />
                    <span class="c-timepicker__wheel-colon" aria-hidden="true">":"</span>
                    <TimeWheelColumn
                        title=Signal::derive(move || t().minute.to_string())
                        len=60
                        step=1
                        offset_base=0
                        selected_idx=min_idx
                        disabled=disabled
                        on_select=Callback::new(move |idx: usize| {
                            emit_hms(hour24(), idx as u32, second());
                        })
                    />
                    {show_seconds.then(|| view! {
                        <span class="c-timepicker__wheel-colon" aria-hidden="true">":"</span>
                        <TimeWheelColumn
                            title=Signal::derive(move || t().second.to_string())
                            len=sec_cells
                            step=sec_step
                            offset_base=0
                            selected_idx=sec_idx
                            disabled=disabled
                            on_select=Callback::new(move |idx: usize| {
                                emit_hms(hour24(), minute(), idx as u32 * sec_step);
                            })
                        />
                    })}
                </div>
            </div>
            {hour12.then(|| view! {
                <div class="c-timepicker__wheel-mer">
                    <button
                        class="c-timepicker__mer-btn"
                        type="button"
                        aria-pressed=move || (!is_pm()).to_string()
                        on:click=move |_| {
                            if is_pm() {
                                emit_hms(hour24() - 12, minute(), second());
                            }
                        }
                    >
                        {move || t().am}
                    </button>
                    <button
                        class="c-timepicker__mer-btn"
                        type="button"
                        aria-pressed=move || is_pm().to_string()
                        on:click=move |_| {
                            if !is_pm() {
                                emit_hms(hour24() + 12, minute(), second());
                            }
                        }
                    >
                        {move || t().pm}
                    </button>
                </div>
            })}
        }
    };

    if grid {
        return view! {
            <div
                class="c-timepicker c-timepicker--wheel-inline g-glass-surface"
                data-glass-kind="panel"
                role="group"
                aria-label=aria_label
                aria-disabled=disabled.then_some("true")
                data-empty=move || total().is_none().then_some("true")
                data-seconds=show_seconds.then_some("1")
            >
                {render_wheels()}
            </div>
        }
        .into_any();
    }

    let render_wheel_portal = move || {
        view! {
            <Portal>
                {move || view! {
                    <div
                        class="c-timepicker__wheel-panel g-glass-surface"
                        role="dialog"
                        aria-modal="false"
                        aria-label=aria_label
                        tabindex="-1"
                        data-glass-kind="sheet"
                        node_ref=panel_ref
                        style=move || if open.get() {
                            format!(
                                "z-index:{};position:fixed;left:-10000px;top:0px;visibility:hidden",
                                layer_z()
                            )
                        } else {
                            "display:none".to_string()
                        }
                    >
                        {render_wheels()}
                        <div class="c-timepicker__wheel-foot">
                            <button
                                class="c-datepicker__clear"
                                type="button"
                                on:click=move |_| {
                                    let now = js_sys::Date::new_0();
                                    emit_hms(
                                        now.get_hours(),
                                        now.get_minutes(),
                                        if show_seconds { now.get_seconds() } else { 0 },
                                    );
                                }
                            >
                                {move || if t().hour.contains('时') { "此刻" } else { "Now" }}
                            </button>
                            <button
                                class="c-timepicker__done"
                                type="button"
                                on:click=move |_| close()
                            >
                                {move || t().close}
                            </button>
                        </div>
                    </div>
                }}
            </Portal>
        }
    };

    // 默认模式：macOS 原生紧凑分段步进器 [ 🕒  09 : 30  ▲▼ ]
    // 点击数字直接键入/滚轮/微步进；点击时钟图标弹出玻璃双滚轮选择器（触控/鼠标拖拽友好）。
    if !wheel {
        let seg_h_ref = NodeRef::<html::Span>::new();
        let seg_m_ref = NodeRef::<html::Span>::new();
        let seg_s_ref = NodeRef::<html::Span>::new();
        let seg_p_ref = NodeRef::<html::Span>::new();
        // 当前激活段：0=时, 1=分, 2=秒, 3=AM/PM；微步进器按最近聚焦段调节（默认小时或分钟）
        let active_seg = RwSignal::new(0u8);
        let digit_buf = RwSignal::new(Option::<u32>::None);

        let focus_seg = move |idx: u8| {
            active_seg.set(idx);
            digit_buf.set(None);
            let el = match idx {
                0 => seg_h_ref.get_untracked(),
                1 => seg_m_ref.get_untracked(),
                2 => seg_s_ref.get_untracked(),
                3 => seg_p_ref.get_untracked(),
                _ => None,
            };
            if let Some(node) = el {
                let _ = node.focus();
            }
        };

        let bump_seg = move |seg: u8, delta: i32| {
            if disabled {
                return;
            }
            digit_buf.set(None);
            let h = hour24() as i32;
            let m = minute() as i32;
            let s = second() as i32;
            match seg {
                0 => {
                    let nh = (h + delta).rem_euclid(24) as u32;
                    emit_hms(nh, m as u32, s as u32);
                }
                1 => {
                    let nm = (m + delta).rem_euclid(60) as u32;
                    emit_hms(h as u32, nm, s as u32);
                }
                2 if show_seconds => {
                    let st = sec_step as i32;
                    let ns = (s + delta * st).rem_euclid(60) as u32;
                    emit_hms(h as u32, m as u32, ns);
                }
                3 if hour12 => {
                    let nh = ((h + 12) % 24) as u32;
                    emit_hms(nh, m as u32, s as u32);
                }
                _ => {
                    let nh = (h + delta).rem_euclid(24) as u32;
                    emit_hms(nh, m as u32, s as u32);
                }
            }
        };

        let max_seg = move || if hour12 { 3u8 } else if show_seconds { 2u8 } else { 1u8 };
        let next_seg = move |cur: u8| -> u8 {
            if cur == 1 && !show_seconds && hour12 {
                3
            } else {
                (cur + 1).min(max_seg())
            }
        };
        let prev_seg = move |cur: u8| -> u8 {
            if cur == 3 && !show_seconds {
                1
            } else {
                cur.saturating_sub(1)
            }
        };

        let on_seg_keydown = move |ev: web_sys::KeyboardEvent, seg: u8| {
            if disabled {
                return;
            }
            let key = ev.key();
            match key.as_str() {
                "ArrowUp" => {
                    ev.prevent_default();
                    bump_seg(seg, 1);
                }
                "ArrowDown" => {
                    ev.prevent_default();
                    bump_seg(seg, -1);
                }
                "ArrowRight" => {
                    ev.prevent_default();
                    focus_seg(next_seg(seg));
                }
                "ArrowLeft" => {
                    ev.prevent_default();
                    focus_seg(prev_seg(seg));
                }
                "Backspace" | "Delete" => {
                    ev.prevent_default();
                    digit_buf.set(None);
                    match seg {
                        0 => emit_hms(0, minute(), second()),
                        1 => emit_hms(hour24(), 0, second()),
                        2 if show_seconds => emit_hms(hour24(), minute(), 0),
                        _ => {}
                    }
                }
                "a" | "A" if seg == 3 && hour12 => {
                    ev.prevent_default();
                    if is_pm() {
                        emit_hms(hour24() - 12, minute(), second());
                    }
                }
                "p" | "P" if seg == 3 && hour12 => {
                    ev.prevent_default();
                    if !is_pm() {
                        emit_hms(hour24() + 12, minute(), second());
                    }
                }
                k if k.len() == 1 && k.chars().next().is_some_and(|c| c.is_ascii_digit()) && seg <= 2 => {
                    ev.prevent_default();
                    let d = k.parse::<u32>().unwrap_or(0);
                    let prev = digit_buf.get_untracked();
                    let (val, max_v, advance_at) = match seg {
                        0 if hour12 => {
                            let base = prev.map(|p| p * 10 + d).unwrap_or(d);
                            let v = if base == 0 || base > 12 { d } else { base };
                            let h24 = if v == 12 {
                                if is_pm() { 12 } else { 0 }
                            } else {
                                (v % 12) + if is_pm() { 12 } else { 0 }
                            };
                            emit_hms(h24, minute(), second());
                            (v, 12u32, 2u32)
                        }
                        0 => {
                            let base = prev.map(|p| p * 10 + d).unwrap_or(d);
                            let v = if base > 23 { d } else { base };
                            emit_hms(v, minute(), second());
                            (v, 23u32, 3u32)
                        }
                        1 => {
                            let base = prev.map(|p| p * 10 + d).unwrap_or(d);
                            let v = if base > 59 { d } else { base };
                            emit_hms(hour24(), v, second());
                            (v, 59u32, 6u32)
                        }
                        _ => {
                            let base = prev.map(|p| p * 10 + d).unwrap_or(d);
                            let v = if base > 59 { d } else { base };
                            emit_hms(hour24(), minute(), v);
                            (v, 59u32, 6u32)
                        }
                    };
                    if prev.is_some() || val >= advance_at || (val == max_v && prev.is_none() && val >= 10) {
                        digit_buf.set(None);
                        if seg < max_seg() {
                            focus_seg(next_seg(seg));
                        }
                    } else {
                        digit_buf.set(Some(val));
                    }
                }
                _ => {}
            }
        };

        let is_empty = move || total().is_none();
        let h_text = move || {
            if is_empty() {
                "--".to_string()
            } else {
                let h = if hour12 { ((hour24() + 11) % 12) + 1 } else { hour24() };
                format!("{h:02}")
            }
        };
        let m_text = move || if is_empty() { "--".to_string() } else { format!("{:02}", minute()) };
        let s_text = move || if is_empty() { "--".to_string() } else { format!("{:02}", second()) };
        let mer_text = move || if is_pm() { t().pm.to_string() } else { t().am.to_string() };

        return view! {
            <div
                class="c-timepicker c-timepicker--compact"
                role="group"
                aria-label=aria_label
                aria-disabled=disabled.then_some("true")
                data-empty=move || is_empty().then_some("true")
                data-seconds=show_seconds.then_some("1")
            >
                <button
                    class="c-timepicker__wheel-btn"
                    type="button"
                    aria-haspopup="dialog"
                    aria-expanded=move || open.get().to_string()
                    aria-label=aria_label
                    title=move || if t().hour.contains('时') { "滚轮选择时间" } else { "Wheel time picker" }
                    disabled=disabled
                    node_ref=trigger_ref
                    on:click=move |_| toggle()
                >
                    <Icon name=IconName::CLOCK size=13 />
                </button>
                <span class="c-timepicker__field">
                    <span
                        class="c-timepicker__seg"
                        role="spinbutton"
                        tabindex=if disabled { "-1" } else { "0" }
                        aria-label=move || t().hour.to_string()
                        aria-valuemin=if hour12 { "1" } else { "0" }
                        aria-valuemax=if hour12 { "12" } else { "23" }
                        aria-valuenow=move || (if hour12 { ((hour24() + 11) % 12) + 1 } else { hour24() }).to_string()
                        node_ref=seg_h_ref
                        on:focus=move |_| { active_seg.set(0); digit_buf.set(None); }
                        on:pointerdown=move |ev: web_sys::PointerEvent| {
                            ev.prevent_default();
                            focus_seg(0);
                        }
                        on:wheel=move |ev: web_sys::WheelEvent| {
                            if disabled { return; }
                            ev.prevent_default();
                            active_seg.set(0);
                            bump_seg(0, if ev.delta_y() < 0.0 { 1 } else { -1 });
                        }
                        on:keydown=move |ev| on_seg_keydown(ev, 0)
                    >{h_text}</span>
                    <span class="c-timepicker__colon" aria-hidden="true">":"</span>
                    <span
                        class="c-timepicker__seg"
                        role="spinbutton"
                        tabindex=if disabled { "-1" } else { "0" }
                        aria-label=move || t().minute.to_string()
                        aria-valuemin="0"
                        aria-valuemax="59"
                        aria-valuenow=move || minute().to_string()
                        node_ref=seg_m_ref
                        on:focus=move |_| { active_seg.set(1); digit_buf.set(None); }
                        on:pointerdown=move |ev: web_sys::PointerEvent| {
                            ev.prevent_default();
                            focus_seg(1);
                        }
                        on:wheel=move |ev: web_sys::WheelEvent| {
                            if disabled { return; }
                            ev.prevent_default();
                            active_seg.set(1);
                            bump_seg(1, if ev.delta_y() < 0.0 { 1 } else { -1 });
                        }
                        on:keydown=move |ev| on_seg_keydown(ev, 1)
                    >{m_text}</span>
                    {show_seconds.then(|| view! {
                        <span class="c-timepicker__colon" aria-hidden="true">":"</span>
                        <span
                            class="c-timepicker__seg"
                            role="spinbutton"
                            tabindex=if disabled { "-1" } else { "0" }
                            aria-label=move || t().second.to_string()
                            aria-valuemin="0"
                            aria-valuemax="59"
                            aria-valuenow=move || second().to_string()
                            node_ref=seg_s_ref
                            on:focus=move |_| { active_seg.set(2); digit_buf.set(None); }
                            on:pointerdown=move |ev: web_sys::PointerEvent| {
                                ev.prevent_default();
                                focus_seg(2);
                            }
                            on:wheel=move |ev: web_sys::WheelEvent| {
                                if disabled { return; }
                                ev.prevent_default();
                                active_seg.set(2);
                                bump_seg(2, if ev.delta_y() < 0.0 { 1 } else { -1 });
                            }
                            on:keydown=move |ev| on_seg_keydown(ev, 2)
                        >{s_text}</span>
                    })}
                    {hour12.then(|| view! {
                        <span
                            class="c-timepicker__seg c-timepicker__meridiem"
                            role="spinbutton"
                            tabindex=if disabled { "-1" } else { "0" }
                            aria-label="AM/PM"
                            node_ref=seg_p_ref
                            on:focus=move |_| { active_seg.set(3); digit_buf.set(None); }
                            on:pointerdown=move |ev: web_sys::PointerEvent| {
                                ev.prevent_default();
                                focus_seg(3);
                                bump_seg(3, 1);
                            }
                            on:wheel=move |ev: web_sys::WheelEvent| {
                                if disabled { return; }
                                ev.prevent_default();
                                active_seg.set(3);
                                bump_seg(3, 1);
                            }
                            on:keydown=move |ev| on_seg_keydown(ev, 3)
                        >{mer_text}</span>
                    })}
                </span>
                <div class="c-timepicker__stepper" aria-hidden="true">
                    <button
                        class="c-timepicker__step"
                        type="button"
                        tabindex="-1"
                        disabled=disabled
                        on:pointerdown=move |ev: web_sys::PointerEvent| {
                            ev.prevent_default();
                            bump_seg(active_seg.get_untracked(), 1);
                        }
                    >
                        <Icon name=IconName::CHEVRON_UP size=10 />
                    </button>
                    <button
                        class="c-timepicker__step"
                        type="button"
                        tabindex="-1"
                        disabled=disabled
                        on:pointerdown=move |ev: web_sys::PointerEvent| {
                            ev.prevent_default();
                            bump_seg(active_seg.get_untracked(), -1);
                        }
                    >
                        <Icon name=IconName::CHEVRON_DOWN size=10 />
                    </button>
                </div>
                {render_wheel_portal()}
            </div>
        }
        .into_any();
    }

    view! {
        <div
            class="c-timepicker-wrap"
            data-empty=move || total().is_none().then_some("true")
            data-seconds=show_seconds.then_some("1")
        >
            <button
                class="c-timepicker__trigger c-btn"
                type="button"
                aria-haspopup="dialog"
                aria-expanded=move || open.get().to_string()
                aria-label=aria_label
                disabled=disabled
                node_ref=trigger_ref
                on:click=move |_| toggle()
                on:keydown=move |ev: web_sys::KeyboardEvent| {
                    if ev.key() == "ArrowDown" || ev.key() == "Enter" || ev.key() == " " {
                        ev.prevent_default();
                        open_panel();
                    }
                }
            >
                <span class="c-timepicker__icon">
                    <Icon name=IconName::CLOCK size=14 />
                </span>
                <span class="c-timepicker__value">{display_text}</span>
            </button>

            {render_wheel_portal()}
        </div>
    }
    .into_any()
}

/* ==========================================================================
   时间区间 TimeRange
   ========================================================================== */

/// 时间区间：两段时间并排，`on_change` 回 `(起, 止)`。
///
/// **跨零点是合法的**：23:30 → 01:00 表示两小时，不夹取、不交换、不报错，
/// 只在旁边标一句「跨零点」。要不要「必须 end > start」是业务判断，控件不该替
/// 调用方否决它。
///
/// 两个端点复用 `TimePicker`：段式的键盘、数字直输、草稿规则只维护一处；
/// 区间做的事就是「把单端变更拼成整对再上报」，另一端保持调用方给的值。
#[component]
pub fn TimeRange(
    #[prop(into, optional)] start: MaybeProp<String>,
    #[prop(into, optional)] end: MaybeProp<String>,
    #[prop(into, optional)] label: String,
    /// 秒的步进，透传给两个端点（1..=60，常用 15 / 30 / 60）
    #[prop(default = 60)] step_secs: u32,
    #[prop(optional)] show_seconds: bool,
    #[prop(optional)] disabled: bool,
    #[prop(optional)] on_change: Option<Callback<(String, String)>>,
) -> impl IntoView {
    let start_now = move || start.get().unwrap_or_default();
    let end_now = move || end.get().unwrap_or_default();
    let crosses = move || crosses_midnight(&start_now(), &end_now());

    let on_start = move |v: String| {
        if let Some(cb) = on_change {
            cb.run((v, end_now()));
        }
    };
    let on_end = move |v: String| {
        if let Some(cb) = on_change {
            cb.run((start_now(), v));
        }
    };

    // 兜底查文案表，留在属性闭包里。
    let label_store = StoredValue::new_local(label);
    let aria_label = move || {
        let own = label_store.get_value();
        if own.is_empty() {
            t().time_range_label.to_string()
        } else {
            own
        }
    };

    view! {
        <div
            class="c-timerange"
            role="group"
            aria-label=aria_label
            data-crosses=move || crosses().then_some("true")
        >
            <TimePicker
                value=start
                label=t().start_time
                step_secs=step_secs
                show_seconds=show_seconds
                disabled=disabled
                on_change=Callback::new(on_start)
            />
            <span class="c-timerange__sep" aria-hidden="true">"–"</span>
            <TimePicker
                value=end
                label=t().end_time
                step_secs=step_secs
                show_seconds=show_seconds
                disabled=disabled
                on_change=Callback::new(on_end)
            />
            {move || crosses().then(|| view! {
                <span class="c-timerange__note">{move || t().crosses_midnight}</span>
            })}
        </div>
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn date_roundtrip_and_leap_day() {
        // 闰年 2/29 必须既算得出、也认得回来
        assert_eq!(days_in_month(2024, 2), 29);
        assert_eq!(days_in_month(2026, 2), 28);
        assert!(parse_date("2024-02-29").is_some());
        assert!(parse_date("2026-02-29").is_none());
        // 定宽约定：非定宽写法一律不认，否则「字符串比较即日期比较」就不成立
        assert!(parse_date("2026-1-5").is_none());
        assert!(parse_date("2026-13-01").is_none());
        let (y, m, d) = civil_from_days(days_from_civil(2024, 2, 29));
        assert_eq!((y, m, d), (2024, 2, 29));
    }

    #[test]
    fn date_walks_across_month_and_year() {
        assert_eq!(add_days(2026, 12, 31, 1), (2027, 1, 1));
        assert_eq!(add_days(2024, 3, 1, -1), (2024, 2, 29));
        // 跨月时「日」要被夹到目标月长度，不能溢出成 3/3
        assert_eq!(add_months(2026, 1, 31, 1), (2026, 2, 28));
        assert_eq!(add_months(2024, 1, 31, 1), (2024, 2, 29));
        assert_eq!(add_months(2026, 3, 31, -1), (2026, 2, 28));
        assert_eq!(add_months(2026, 12, 15, 1), (2027, 1, 15));
    }

    #[test]
    fn range_pair_is_always_ordered() {
        // 反着点：先 11/27 再 11/20，必须交换
        assert_eq!(
            order_pair((2026, 11, 27), (2026, 11, 20)),
            ((2026, 11, 20), (2026, 11, 27))
        );
        // 起 = 止是合法区间，不能被判成非法
        assert_eq!(
            order_pair((2026, 11, 20), (2026, 11, 20)),
            ((2026, 11, 20), (2026, 11, 20))
        );
        // 跨年比较
        assert_eq!(
            order_pair((2027, 1, 1), (2026, 12, 31)),
            ((2026, 12, 31), (2027, 1, 1))
        );
    }

    #[test]
    fn time_parses_and_crosses_midnight() {
        assert_eq!(parse_time("09:30"), Some(9 * 3600 + 30 * 60));
        assert_eq!(parse_time("09:30:15"), Some(9 * 3600 + 30 * 60 + 15));
        assert_eq!(parse_time("24:00"), None);
        assert_eq!(parse_time("09:60"), None);
        assert_eq!(parse_time("09:30:60"), None);
        // 跨零点：不交换、不报错，但能被识别出来提示
        assert!(crosses_midnight("23:30", "01:00"));
        assert!(!crosses_midnight("01:00", "23:30"));
        // 缺一端时不该说「跨零点」
        assert!(!crosses_midnight("23:30", ""));
        // 23:30 → 01:00 的时长是 90 分钟，不是 -1350
        let a = parse_time("23:30").unwrap();
        let b = parse_time("01:00").unwrap();
        assert_eq!((b + 86_400 - a) / 60, 90);
    }

    #[test]
    fn seconds_snap_to_step() {
        assert_eq!(snap_seconds(9 * 3600 + 47, 15), 9 * 3600 + 45);
        assert_eq!(snap_seconds(9 * 3600 + 47, 60), 9 * 3600);
        assert_eq!(norm_step(0), 60);
        assert_eq!(norm_step(15), 15);
        assert_eq!(norm_step(120), 60);
        assert_eq!(format_time(9 * 3600 + 30 * 60 + 5, true), "09:30:05");
        assert_eq!(format_time(9 * 3600 + 30 * 60 + 5, false), "09:30");
    }
}
