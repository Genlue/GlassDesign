mod pages;

use glass_design::prelude::*;
use leptos::prelude::*;
use pages::*;
use wasm_bindgen::prelude::Closure;
use wasm_bindgen::JsCast;

#[wasm_bindgen::prelude::wasm_bindgen(start)]
pub fn start() {
    glass_design::install();
    leptos::mount::mount_to_body(App);
}

#[derive(Clone, Copy, PartialEq, Eq, Debug)]
enum GallerySection {
    Basics,
    Forms,
    Appearance,
    Data,
    Navigation,
    Panels,
    Toolbars,
    Overlays,
    Tuner,
    Framework,
}

impl GallerySection {
    fn title(self, is_en: bool) -> &'static str {
        match (self, is_en) {
            (Self::Basics, false) => "基础控件",
            (Self::Basics, true) => "Basics",
            (Self::Forms, false) => "表单与选择器",
            (Self::Forms, true) => "Forms & Pickers",
            (Self::Appearance, false) => "外观与令牌",
            (Self::Appearance, true) => "Appearance",
            (Self::Data, false) => "数据与媒体",
            (Self::Data, true) => "Data & Media",
            (Self::Navigation, false) => "导航",
            (Self::Navigation, true) => "Navigation",
            (Self::Panels, false) => "面板与分栏",
            (Self::Panels, true) => "Panels & Split",
            (Self::Toolbars, false) => "工具栏与状态",
            (Self::Toolbars, true) => "Toolbars",
            (Self::Overlays, false) => "浮层与反馈",
            (Self::Overlays, true) => "Overlays & Feedback",
            (Self::Tuner, false) => "光学调节",
            (Self::Tuner, true) => "Optics Tuner",
            (Self::Framework, false) => "框架 / SwiftUI 27",
            (Self::Framework, true) => "Framework / SwiftUI 27",
        }
    }

    fn icon(self) -> IconName {
        match self {
            Self::Basics => IconName::LAYOUT_GRID,
            Self::Forms => IconName::SQUARE_PEN,
            Self::Appearance => IconName::PALETTE,
            Self::Data => IconName::FOLDER_TREE,
            Self::Navigation => IconName::COMPASS,
            Self::Panels => IconName::COLUMNS_2,
            Self::Toolbars => IconName::APP_WINDOW,
            Self::Overlays => IconName::LAYERS,
            Self::Tuner => IconName::SPARKLES,
            Self::Framework => IconName::APP_WINDOW,
        }
    }
}

fn install_context_menu(ctx: RwSignal<Option<(f64, f64)>>) {
    let Some(doc) = web_sys::window().and_then(|w| w.document()) else {
        return;
    };
    let doc_for_cb = doc.clone();
    let cb = Closure::<dyn FnMut(web_sys::MouseEvent)>::new(move |ev: web_sys::MouseEvent| {
        if let Some(target) = ev
            .target()
            .and_then(|t| t.dyn_into::<web_sys::Element>().ok())
        {
            let editable = target
                .closest("input, textarea, [contenteditable='true']")
                .ok()
                .flatten()
                .is_some();
            if editable {
                return;
            }
        }
        ev.prevent_default();
        if let Some(active) = doc_for_cb.active_element() {
            if let Some(html) = active.dyn_ref::<web_sys::HtmlElement>() {
                let _ = html.blur();
            }
        }
        ctx.set(Some((ev.client_x() as f64, ev.client_y() as f64)));
    });
    let _ = doc.add_event_listener_with_callback("contextmenu", cb.as_ref().unchecked_ref());
    std::mem::forget(cb);
}

fn section_from_hash() -> Option<GallerySection> {
    let win = web_sys::window()?;
    let hash = js_sys::Reflect::get(win.as_ref(), &wasm_bindgen::JsValue::from_str("location"))
        .ok()
        .and_then(|loc| {
            js_sys::Reflect::get(&loc, &wasm_bindgen::JsValue::from_str("hash")).ok()
        })?
        .as_string()?;
    match hash.trim_start_matches('#').to_ascii_lowercase().as_str() {
        "framework" | "swiftui27" | "framework27" => Some(GallerySection::Framework),
        _ => None,
    }
}

fn write_section_hash(sec: GallerySection) {
    if let Some(win) = web_sys::window() {
        let Ok(hist) = js_sys::Reflect::get(win.as_ref(), &wasm_bindgen::JsValue::from_str("history")) else {
            return;
        };
        let Ok(replace_fn) = js_sys::Reflect::get(&hist, &wasm_bindgen::JsValue::from_str("replaceState")) else {
            return;
        };
        let Some(replace_fn) = replace_fn.dyn_ref::<js_sys::Function>() else { return };
        let target_url = match sec {
            GallerySection::Framework => "#framework".to_string(),
            _ => js_sys::Reflect::get(win.as_ref(), &wasm_bindgen::JsValue::from_str("location"))
                .ok()
                .and_then(|loc| {
                    let path = js_sys::Reflect::get(&loc, &wasm_bindgen::JsValue::from_str("pathname"))
                        .ok()?.as_string()?;
                    let search = js_sys::Reflect::get(&loc, &wasm_bindgen::JsValue::from_str("search"))
                        .ok()?.as_string()?;
                    Some(format!("{path}{search}"))
                })
                .unwrap_or_else(|| "/".to_string()),
        };
        let _ = replace_fn.call3(
            &hist,
            &wasm_bindgen::JsValue::NULL,
            &wasm_bindgen::JsValue::from_str(""),
            &wasm_bindgen::JsValue::from_str(&target_url),
        );
    }
}

#[component]
fn App() -> impl IntoView {
    let _theme = Theme::provide();
    let locale = RwSignal::new_local(Locale::ZhCn);
    provide_locale(locale);
    let section = RwSignal::new(section_from_hash().unwrap_or(GallerySection::Basics));
    let is_framework = Signal::derive(move || section.get() == GallerySection::Framework);
    window_event_listener(leptos::ev::hashchange, move |_| {
        section.set(section_from_hash().unwrap_or(GallerySection::Basics));
    });

    // 经典 Gallery 常驻挂载、进入框架页时 display:none 隐藏：避免整棵 AppShell 子树被
    // dispose 时把 thread_local 的 TOASTS / OverlayHost 等共享信号所属 Owner 一并释放，
    // 切回框架页访问已释放信号触发 panic。保留 ClassicGallery 常驻还能保住返回时的页签状态。
    view! {
        <div style=move || if is_framework.get() { "display: none;" } else { "display: contents;" }>
            <ClassicGallery locale=locale section=section />
        </div>
        <Show when=move || is_framework.get()>
            <FrameworkAppDemo
                locale=locale
                on_exit=Callback::new(move |_| {
                    write_section_hash(GallerySection::Tuner);
                    section.set(GallerySection::Tuner);
                })
            />
        </Show>
    }
}

#[component]
fn ClassicGallery(
    locale: RwSignal<Locale, leptos::reactive::owner::LocalStorage>,
    section: RwSignal<GallerySection>,
) -> impl IntoView {
    let nav_hidden = RwSignal::new(false);

    let is_en = move || matches!(locale.get(), Locale::En);

    let lang_options = vec![
        SegmentedOption::new("zh", "中").title("中文"),
        SegmentedOption::new("en", "EN").title("English"),
    ];
    let lang_value = Signal::derive(move || match locale.get() {
        Locale::ZhCn => "zh".to_string(),
        Locale::En => "en".to_string(),
    });
    let set_lang = Callback::new(move |v: String| {
        locale.set(if v == "en" { Locale::En } else { Locale::ZhCn });
    });

    let wave_items = RwSignal::new(Vec::<WaveItem>::new());
    Effect::new(move |_| {
        let _ = section.get();
        scan_sections(wave_items);
    });

    let page = move || match section.get() {
        GallerySection::Basics => view! { <BasicPage /> }.into_any(),
        GallerySection::Forms => view! { <FormPage /> }.into_any(),
        GallerySection::Appearance => view! { <AppearancePage /> }.into_any(),
        GallerySection::Data => view! { <DataPage /> }.into_any(),
        GallerySection::Navigation => view! { <NavPage /> }.into_any(),
        GallerySection::Panels => view! { <PanelsPage /> }.into_any(),
        GallerySection::Toolbars => view! { <ToolbarPage /> }.into_any(),
        GallerySection::Overlays => view! { <OverlayPage /> }.into_any(),
        GallerySection::Tuner => view! { <TunerPage /> }.into_any(),
        GallerySection::Framework => view! { <TunerPage /> }.into_any(),
    };

    let ctx = RwSignal::new(None::<(f64, f64)>);
    install_context_menu(ctx);
    let ctx_items = vec![
        MenuItem::new("sync", "同步令牌").icon(IconName::REFRESH_CW).shortcut("⌘R"),
        MenuItem::new("copy", "复制配置").icon(IconName::COPY).shortcut("⌘C"),
        MenuItem::new("reset", "重置选项")
            .icon(IconName::ROTATE_CCW)
            .separator_before()
            .danger(),
    ];

    let foundations = [
        GallerySection::Basics,
        GallerySection::Forms,
        GallerySection::Appearance,
        GallerySection::Data,
    ];
    let workspace = [
        GallerySection::Navigation,
        GallerySection::Panels,
        GallerySection::Toolbars,
        GallerySection::Overlays,
        GallerySection::Tuner,
        GallerySection::Framework,
    ];

    view! {
        <AppShell nav_hidden=Signal::derive(move || nav_hidden.get())>
            <Toolbar>
            <ToolbarChrome>
                <TrafficLights />
                <Capsule class="l-chrome__toggle c-capsule--circle">
                        {move || {
                            let hidden = nav_hidden.get();
                            let icon = if hidden { IconName::PANEL_RIGHT } else { IconName::PANEL_LEFT };
                            let label = if hidden { "展开侧边栏" } else { "收起侧边栏" };
                            view! {
                                <IconButton
                                    icon=icon
                                    label=label
                                    variant=IconButtonVariant::Plain
                                    on_click=Callback::new(move |_| nav_hidden.update(|h| *h = !*h))
                                />
                            }
                        }}
                    </Capsule>
                </ToolbarChrome>
                <ToolbarLead>
                    {move || {
                        let title = section.get().title(is_en()).to_string();
                        view! {
                            <ToolbarTitle
                                title=title
                                subtitle=format!("GlassDesign · v{VERSION}")
                            />
                        }
                    }}
                </ToolbarLead>
                <ToolbarPills>
                    <Capsule class="c-capsule--circle">
                        <ThemeToggle />
                    </Capsule>
                    <Capsule>
                        <Segmented
                            options=lang_options
                            value=lang_value
                            on_change=set_lang
                        />
                    </Capsule>
                </ToolbarPills>
            </Toolbar>

            <NavColumn>
                {move || {
                    let en = is_en();
                    view! {
                        <NavGroup>
                            <NavSection label=if en { "Foundations" } else { "基础与表单" } />
                            {foundations
                                .into_iter()
                                .map(|item| {
                                    view! {
                                        <NavItem
                                            icon=item.icon()
                                            label=item.title(en)
                                            selected=Signal::derive(move || section.get() == item)
                                            on_click=Callback::new(move |_| {
                                                write_section_hash(item);
                                                section.set(item);
                                            })
                                        />
                                    }
                                })
                                .collect_view()}
                            <NavSection label=if en { "Workspace & Optics" } else { "布局、反馈与光学" } />
                            {workspace
                                .into_iter()
                                .map(|item| {
                                    let badge = match item {
                                        GallerySection::Tuner => "FFI",
                                        GallerySection::Framework => "27",
                                        _ => "",
                                    };
                                    view! {
                                        <NavItem
                                            icon=item.icon()
                                            label=item.title(en)
                                            badge=badge
                                            selected=Signal::derive(move || section.get() == item)
                                            on_click=Callback::new(move |_| {
                                                write_section_hash(item);
                                                section.set(item);
                                            })
                                        />
                                    }
                                })
                                .collect_view()}
                        </NavGroup>
                        <div style="margin-top:auto;padding:12px 14px 8px;display:flex;justify-content:space-between;font-size:11px;color:var(--text-tertiary);border-top:0.5px solid var(--line-soft)">
                            <span>{format!("GlassDesign v{VERSION}")}</span>
                            <span>"Web / Win"</span>
                        </div>
                    }
                }}
            </NavColumn>

            <Main>
                <ScrollArea>{page}</ScrollArea>
                <div class="c-topveil"></div>
                <SectionWave items=Signal::derive(move || wave_items.get()) />
            </Main>

            <Menu
                open=Signal::derive(move || ctx.get().is_some())
                anchor=Signal::derive(move || {
                    let (x, y) = ctx.get().unwrap_or((0.0, 0.0));
                    (x, y, 180.0)
                })
                items=ctx_items
                label="上下文菜单"
                focus_first=false
                on_select=Callback::new(move |id: String| {
                    toast(format!("已触发：{id}"));
                    ctx.set(None);
                })
                on_close=Callback::new(move |_| ctx.set(None))
            />
        </AppShell>
    }
}

fn scan_sections(out: RwSignal<Vec<WaveItem>>) {
    let Some(window) = web_sys::window() else {
        return;
    };
    let cb = Closure::once_into_js(move || {
        let Some(doc) = web_sys::window().and_then(|w| w.document()) else {
            return;
        };
        let Ok(nodes) = doc.query_selector_all(".gd-page .c-section") else {
            return;
        };
        let mut items = Vec::new();
        for i in 0..nodes.length() {
            let Some(node) = nodes.get(i) else { continue };
            let Ok(el) = node.dyn_into::<web_sys::Element>() else {
                continue;
            };
            let label = el.text_content().unwrap_or_default().trim().to_string();
            if label.is_empty() {
                continue;
            }
            let _ = el.set_id(&format!("sec-{i}"));
            items.push(WaveItem { id: i.to_string(), label });
        }
        out.set(items);
    });
    let _ = window.request_animation_frame(cb.unchecked_ref::<js_sys::Function>());
}
