mod pages;

use std::sync::Arc;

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
    Framework,
    Basics,
    Forms,
    Appearance,
    Data,
    Navigation,
    Panels,
    Toolbars,
    Overlays,
    Tuner,
}

impl GallerySection {
    fn id(self) -> &'static str {
        match self {
            Self::Framework => "framework",
            Self::Basics => "basics",
            Self::Forms => "forms",
            Self::Appearance => "appearance",
            Self::Data => "data",
            Self::Navigation => "navigation",
            Self::Panels => "panels",
            Self::Toolbars => "toolbars",
            Self::Overlays => "overlays",
            Self::Tuner => "tuner",
        }
    }

    fn from_hash(hash: &str) -> Option<Self> {
        match hash.trim_start_matches('#').to_ascii_lowercase().as_str() {
            "" | "framework" | "swiftui27" | "framework27" => Some(Self::Framework),
            "basics" | "basic" => Some(Self::Basics),
            "forms" | "form" => Some(Self::Forms),
            "appearance" => Some(Self::Appearance),
            "data" => Some(Self::Data),
            "navigation" | "nav" => Some(Self::Navigation),
            "panels" | "panel" => Some(Self::Panels),
            "toolbars" | "toolbar" => Some(Self::Toolbars),
            "overlays" | "overlay" => Some(Self::Overlays),
            "tuner" | "optics" => Some(Self::Tuner),
            _ => None,
        }
    }

    fn title(self, is_en: bool) -> &'static str {
        match (self, is_en) {
            (Self::Framework, false) => "SwiftUI 27 概览",
            (Self::Framework, true) => "SwiftUI 27 Overview",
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
        }
    }

    fn short_title(self, is_en: bool) -> &'static str {
        match (self, is_en) {
            (Self::Framework, false) => "概览",
            (Self::Framework, true) => "Overview",
            (Self::Basics, false) => "基础",
            (Self::Basics, true) => "Basics",
            (Self::Forms, false) => "表单",
            (Self::Forms, true) => "Forms",
            (Self::Appearance, false) => "外观",
            (Self::Appearance, true) => "Look",
            (Self::Tuner, false) => "光学",
            (Self::Tuner, true) => "Optics",
            _ => self.title(is_en),
        }
    }

    fn icon(self) -> IconName {
        match self {
            Self::Framework => IconName::SPARKLES,
            Self::Basics => IconName::LAYOUT_GRID,
            Self::Forms => IconName::SQUARE_PEN,
            Self::Appearance => IconName::PALETTE,
            Self::Data => IconName::FOLDER_TREE,
            Self::Navigation => IconName::COMPASS,
            Self::Panels => IconName::COLUMNS_2,
            Self::Toolbars => IconName::APP_WINDOW,
            Self::Overlays => IconName::LAYERS,
            Self::Tuner => IconName::SLIDERS,
        }
    }

    fn all() -> [Self; 10] {
        [
            Self::Framework,
            Self::Basics,
            Self::Forms,
            Self::Appearance,
            Self::Data,
            Self::Navigation,
            Self::Panels,
            Self::Toolbars,
            Self::Overlays,
            Self::Tuner,
        ]
    }
}

fn read_section_hash() -> GallerySection {
    web_sys::window()
        .and_then(|win| js_sys::Reflect::get(win.as_ref(), &wasm_bindgen::JsValue::from_str("location")).ok())
        .and_then(|loc| js_sys::Reflect::get(&loc, &wasm_bindgen::JsValue::from_str("hash")).ok())
        .and_then(|h| h.as_string())
        .and_then(|s| GallerySection::from_hash(&s))
        .unwrap_or(GallerySection::Framework)
}

fn write_section_hash(sec: GallerySection) {
    if let Some(win) = web_sys::window() {
        let Ok(hist) = js_sys::Reflect::get(win.as_ref(), &wasm_bindgen::JsValue::from_str("history")) else {
            return;
        };
        let Ok(replace_fn) = js_sys::Reflect::get(&hist, &wasm_bindgen::JsValue::from_str("replaceState")) else {
            return;
        };
        let Some(replace_fn) = replace_fn.dyn_ref::<js_sys::Function>() else {
            return;
        };
        let target_url = format!("#{}", sec.id());
        let _ = replace_fn.call3(
            &hist,
            &wasm_bindgen::JsValue::NULL,
            &wasm_bindgen::JsValue::from_str(""),
            &wasm_bindgen::JsValue::from_str(&target_url),
        );
    }
}

fn scroll_stage_to_top() {
    if let Some(doc) = web_sys::window().and_then(|w| w.document()) {
        if let Ok(Some(stage)) = doc.query_selector(".l-glass-app .l-stage") {
            stage.set_scroll_top(0);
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

#[component]
fn App() -> impl IntoView {
    let theme = Theme::provide();
    let locale = RwSignal::new_local(Locale::ZhCn);
    provide_locale(locale);
    let is_en = move || matches!(locale.get(), Locale::En);

    let section = RwSignal::new(read_section_hash());
    let palette_open = RwSignal::new(false);
    let ctx = RwSignal::new(None::<(f64, f64)>);
    install_context_menu(ctx);

    window_event_listener(leptos::ev::hashchange, move |_| {
        section.set(read_section_hash());
        scroll_stage_to_top();
    });

    let navigate = Callback::new(move |sec: GallerySection| {
        write_section_hash(sec);
        section.set(sec);
        scroll_stage_to_top();
    });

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

    let primary_actions = vec![
        GlassToolbarAction::new("search", "搜索与命令 (Ctrl+K)", IconName::SEARCH),
        GlassToolbarAction::new("framework", "回到概览", IconName::SPARKLES),
    ];
    let overflow_actions = vec![
        GlassToolbarAction::new("theme", "切换明暗主题", IconName::MOON),
        GlassToolbarAction::new("appearance", "打开外观与通透度", IconName::PALETTE),
        GlassToolbarAction::new("tuner", "打开光学调节", IconName::SLIDERS),
    ];

    let toggle_theme = move || {
        let next = match theme.mode.get_untracked() {
            ThemeMode::Dark => ThemeMode::Light,
            _ => ThemeMode::Dark,
        };
        theme.set_mode(next);
    };

    let chrome: ChildrenFn = Arc::new(move || view! { <TrafficLights /> }.into_any());

    let p_actions = primary_actions.clone();
    let o_actions = overflow_actions.clone();
    let l_opts = lang_options.clone();
    let toolbar_actions: ChildrenFn = Arc::new(move || {
        let p = p_actions.clone();
        let o = o_actions.clone();
        let opts = l_opts.clone();
        view! {
            <GlassToolbarActions
                primary=p
                overflow=o
                label="快捷操作"
                on_action=Callback::new(move |id: String| match id.as_str() {
                    "search" => palette_open.set(true),
                    "framework" => navigate.run(GallerySection::Framework),
                    "theme" => toggle_theme(),
                    "appearance" => navigate.run(GallerySection::Appearance),
                    "tuner" => navigate.run(GallerySection::Tuner),
                    _ => { toast(format!("动作：{id}")); }
                })
            />
            <Capsule class="c-capsule--circle">
                <ThemeToggle />
            </Capsule>
            <Capsule>
                <Segmented options=opts value=lang_value on_change=set_lang />
            </Capsule>
        }
        .into_any()
    });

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
    ];

    let sidebar: ChildrenFn = Arc::new(move || {
        let en = is_en();
        view! {
            <NavGroup>
                <NavSection label=if en { "Declarative Shell" } else { "声明式框架" } />
                <NavItem
                    icon=GallerySection::Framework.icon()
                    label=GallerySection::Framework.title(en)
                    badge="27"
                    selected=Signal::derive(move || section.get() == GallerySection::Framework)
                    on_click=Callback::new(move |_| navigate.run(GallerySection::Framework))
                />
                <NavSection label=if en { "Foundations" } else { "基础与表单" } />
                {foundations
                    .into_iter()
                    .map(|item| {
                        view! {
                            <NavItem
                                icon=item.icon()
                                label=item.title(en)
                                selected=Signal::derive(move || section.get() == item)
                                on_click=Callback::new(move |_| navigate.run(item))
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
                            _ => "",
                        };
                        view! {
                            <NavItem
                                icon=item.icon()
                                label=item.title(en)
                                badge=badge
                                selected=Signal::derive(move || section.get() == item)
                                on_click=Callback::new(move |_| navigate.run(item))
                            />
                        }
                    })
                    .collect_view()}
            </NavGroup>
            <div class="gd-nav-foot">
                <span>{format!("GlassDesign v{VERSION}")}</span>
                <span>"Windows / Web"</span>
            </div>
        }
        .into_any()
    });

    let tab_sections = [
        GallerySection::Framework,
        GallerySection::Basics,
        GallerySection::Forms,
        GallerySection::Appearance,
        GallerySection::Tuner,
    ];
    let tab_items = Signal::derive(move || {
        let en = is_en();
        tab_sections
            .into_iter()
            .map(|s| GlassTabBarItem::new(s.id(), s.short_title(en)).icon(s.icon()))
            .collect::<Vec<_>>()
    });
    let tab_selected = RwSignal::new(section.get_untracked().id().to_string());
    Effect::new(move |_| {
        let cur = section.get().id().to_string();
        if tab_selected.get_untracked() != cur {
            tab_selected.set(cur);
        }
    });
    Effect::new(move |_| {
        let next = tab_selected.get();
        if let Some(target) = GallerySection::from_hash(&next) {
            if section.get_untracked() != target {
                write_section_hash(target);
                section.set(target);
                scroll_stage_to_top();
            }
        }
    });

    let bottom_bar: ChildrenFn = Arc::new(move || {
        view! {
            <GlassBottomBar>
                <GlassTabBar
                    items=tab_items
                    selected=tab_selected
                    auto_minimize=true
                    prominent_icon=IconName::SEARCH
                    prominent_label="打开命令面板 (Ctrl+K)"
                    on_prominent_click=Callback::new(move |_| palette_open.set(true))
                />
            </GlassBottomBar>
        }
        .into_any()
    });

    let palette_actions = Signal::derive(move || {
        let en = is_en();
        let mut list: Vec<GlassCommandAction> = GallerySection::all()
            .into_iter()
            .map(|sec| {
                GlassCommandAction::new(sec.id(), sec.title(en))
                    .subtitle(if en { "Jump to section" } else { "切换到该组件分区" })
                    .icon(sec.icon())
            })
            .collect();
        list.push(
            GlassCommandAction::new("toggle-theme", if en { "Toggle Light / Dark" } else { "切换深色 / 浅色主题" })
                .subtitle(if en { "Switch glass material polarity" } else { "切换明暗液态玻璃配方" })
                .shortcut("⌘T")
                .icon(IconName::MOON),
        );
        list.push(
            GlassCommandAction::new("toggle-locale", if en { "Switch Language (中 / EN)" } else { "切换界面语言 (中 / EN)" })
                .icon(IconName::GLOBE),
        );
        list
    });

    let ctx_items = vec![
        MenuItem::new("search", "命令面板…").icon(IconName::SEARCH).shortcut("Ctrl+K"),
        MenuItem::new("theme", "切换深色 / 浅色").icon(IconName::MOON),
        MenuItem::new("appearance", "外观与通透度").icon(IconName::PALETTE).separator_before(),
        MenuItem::new("tuner", "光学调节").icon(IconName::SLIDERS),
    ];

    let page = move || match section.get() {
        GallerySection::Framework => view! { <FrameworkPage palette_open=palette_open /> }.into_any(),
        GallerySection::Basics => view! { <BasicPage /> }.into_any(),
        GallerySection::Forms => view! { <FormPage /> }.into_any(),
        GallerySection::Appearance => view! { <AppearancePage /> }.into_any(),
        GallerySection::Data => view! { <DataPage /> }.into_any(),
        GallerySection::Navigation => view! { <NavPage /> }.into_any(),
        GallerySection::Panels => view! { <PanelsPage /> }.into_any(),
        GallerySection::Toolbars => view! { <ToolbarPage /> }.into_any(),
        GallerySection::Overlays => view! { <OverlayPage /> }.into_any(),
        GallerySection::Tuner => view! { <TunerPage /> }.into_any(),
    };

    view! {
        <GlassFrameworkApp
            title=Signal::derive(move || section.get().title(is_en()).to_string())
            subtitle=Signal::derive(move || format!("GlassDesign · v{VERSION}"))
            chrome=chrome
            toolbar_actions=toolbar_actions
            sidebar=sidebar
            bottom_bar=bottom_bar
        >
            {page}
            <GlassCommandPalette
                open=palette_open
                on_close=Callback::new(move |_| palette_open.set(false))
                on_open_change=Callback::new(move |v: bool| palette_open.set(v))
                actions=palette_actions
                placeholder="搜索分区、命令或主题…"
                on_execute=Callback::new(move |id: String| match id.as_str() {
                    "toggle-theme" => toggle_theme(),
                    "toggle-locale" => locale.update(|l| {
                        *l = if *l == Locale::En { Locale::ZhCn } else { Locale::En };
                    }),
                    other => {
                        if let Some(sec) = GallerySection::from_hash(other) {
                            navigate.run(sec);
                        }
                    }
                })
            />
            <Menu
                open=Signal::derive(move || ctx.get().is_some())
                anchor=Signal::derive(move || {
                    let (x, y) = ctx.get().unwrap_or((0.0, 0.0));
                    (x, y, 184.0)
                })
                items=ctx_items
                label="上下文菜单"
                focus_first=false
                on_select=Callback::new(move |id: String| {
                    match id.as_str() {
                        "search" => palette_open.set(true),
                        "theme" => toggle_theme(),
                        "appearance" => navigate.run(GallerySection::Appearance),
                        "tuner" => navigate.run(GallerySection::Tuner),
                        _ => {}
                    }
                    ctx.set(None);
                })
                on_close=Callback::new(move |_| ctx.set(None))
            />
        </GlassFrameworkApp>
    }
}
