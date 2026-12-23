//! “框架 / SwiftUI 27” dogfood 演示页 —— 整个页面本身由一个 `GlassFrameworkApp` 驱动，
//! 内部真实使用 `GlassScreen`、`GlassNavigationStack`、`GlassNavigationSplitView`、
//! `GlassTabBar`（含 `auto_minimize` 与 `prominent_icon`）、`GlassBottomBar`（`accessory` 迷你条）、
//! `GlassCommandPalette`（内建 Ctrl+K / ⌘K）、`GlassLoadable`（含 `Rc` 数据与 `Rc` 闭包）、
//! `GlassToolbarActions`、`ConcentricShape`、`ScrollEdgeEffect`、`GlassSurface` / `GlassUnion`、
//! `GlassFormValidator` + `GlassValidatedField` 与 `GlassSettingsGroup`。

use std::rc::Rc;
use std::sync::Arc;

use glass_design::leptos::reactive::owner::LocalStorage;
use glass_design::prelude::*;
use leptos::prelude::*;

const MINIMAL_CODE_DEMO: &str = r#"let tabs = Signal::derive(|| vec![
    GlassTabBarItem::new("home", "首页").icon(IconName::HOUSE),
    GlassTabBarItem::new("music", "音乐").icon(IconName::ALBUM),
]);
let selected = RwSignal::new("home".to_string()); // 省略 on_select，点击/方向键仍更新 selected
let path = RwSignal::new(Vec::<GlassNavEntry>::new());

view! {
    // 根壳：0 个必填参数，自带顶栏/侧栏抽屉开关/主题/OverlayHost/壁纸兜底
    <GlassFrameworkApp title="我的应用" sidebar=sidebar bottom_bar=bottom>
        <GlassScreen heading="首页" description="声明结构，材质与布局交给框架">
            // 四态数据视图：仅 state + children 必填；支持 Rc 数据与非 Send 闭包
            <GlassLoadable state=state_signal on_retry=retry>
                |items: Rc<Vec<String>>| {
                    let rows = items.as_ref().clone(); // Rc 解包为 Vec，避免外层槽位 Send 约束
                    view! { <ul>{rows.into_iter().map(|s| view! { <li>{s}</li> }).collect_view()}</ul> }
                }
            </GlassLoadable>
            // 真路由栈：仅 path 必填；render(entry) 渲染栈顶页面，返回胶囊自动弹栈
            <GlassNavigationStack path=path root_title="首页" render=render_page />
            // 底部胶囊：仅 2 个必填参数 items + selected（on_select 已省略）
            <GlassTabBar items=tabs selected=selected auto_minimize=true />
        </GlassScreen>
    </GlassFrameworkApp>
}"#;

fn all_surface_kinds() -> [GlassSurfaceKind; 8] {
    [
        GlassSurfaceKind::Chrome,
        GlassSurfaceKind::Panel,
        GlassSurfaceKind::Capsule,
        GlassSurfaceKind::Dock,
        GlassSurfaceKind::Menu,
        GlassSurfaceKind::Sheet,
        GlassSurfaceKind::Toast,
        GlassSurfaceKind::Thumb,
    ]
}

#[component]
pub fn FrameworkAppDemo(
    locale: RwSignal<Locale, LocalStorage>,
    on_exit: Callback<()>,
) -> impl IntoView {
    let is_en = move || locale.get() == Locale::En;

    let jump_to = move |id: &'static str| {
        if let Some(doc) = web_sys::window().and_then(|w| w.document()) {
            if let Some(el) = doc.get_element_by_id(id) {
                el.scroll_into_view();
            }
        }
    };

    let primary_actions = vec![
        GlassToolbarAction::new("search", "搜索命令 (Ctrl+K)", IconName::SEARCH),
        GlassToolbarAction::new("compose", "新建笔记", IconName::SQUARE_PEN),
    ];
    let overflow_actions = vec![
        GlassToolbarAction::new("export", "导出配置", IconName::DOWNLOAD),
        GlassToolbarAction::new("sync", "同步资源", IconName::REFRESH_CW),
        GlassToolbarAction::new("bookmark", "收藏当前页", IconName::BOOKMARK),
        GlassToolbarAction::new("share", "分享快照", IconName::UPLOAD),
    ];
    let last_toolbar_action = RwSignal::new(String::new());

    let palette_open = RwSignal::new(false);
    let palette_open_second = RwSignal::new(false);
    let last_executed = RwSignal::new(String::new());

    let palette_actions = vec![
        GlassCommandAction::new("new-doc", "新建文档")
            .subtitle("创建一个新的 Liquid Glass 页面")
            .shortcut("⌘N")
            .icon(IconName::SQUARE_PEN),
        GlassCommandAction::new("toggle-theme", "切换深色 / 浅色主题")
            .subtitle("在明暗玻璃材质之间切换")
            .shortcut("⌘T")
            .icon(IconName::MOON),
        GlassCommandAction::new("open-stack", "跳转到路由栈演示")
            .shortcut("G N")
            .icon(IconName::COMPASS),
        GlassCommandAction::new("export-config", "导出当前令牌配置")
            .shortcut("⌘E")
            .icon(IconName::DOWNLOAD),
        GlassCommandAction::new("rollback", "回滚运行时资源版本")
            .icon(IconName::ROTATE_CCW),
    ];

    let tab_items = Signal::derive(|| {
        vec![
            GlassTabBarItem::new("home", "首页").icon(IconName::HOUSE),
            GlassTabBarItem::new("music", "音乐").icon(IconName::ALBUM),
            GlassTabBarItem::new("discover", "发现").icon(IconName::COMPASS),
        ]
    });
    let main_tab_sel = RwSignal::new("home".to_string());
    let bottom_tab_sel = RwSignal::new("home".to_string());
    let min_sel = RwSignal::new("music".to_string());
    let force_min = RwSignal::new(false);
    let prominent_clicks = RwSignal::new(0u32);

    let stack_path = RwSignal::new(Vec::<GlassNavEntry>::new());
    let render_stack_page = Callback::new(move |entry: GlassNavEntry| -> leptos::prelude::AnyView {
        let id_for_push = format!("{}-deeper", entry.id);
        view! {
            <div class="l-stack l-stack--3" data-stack-page={entry.id.clone()} style="padding: var(--s-5);">
                <div class="l-row l-row--between">
                    <div>
                        <div style="font-weight:600; color:var(--text-primary);">{entry.title.clone()}</div>
                        <div class="c-subtitle">{format!("entry.id = {} · 由 render(entry) 真实渲染", entry.id)}</div>
                    </div>
                    <Badge label="Pushed" variant=BadgeVariant::Accent />
                </div>
                <Card>
                    <div class="l-pad l-stack l-stack--3">
                        <p style="color:var(--text-secondary); font-size:var(--fs-13);">
                            "路由栈 path 非空时渲染 render(top_entry)；点击返回胶囊、Alt+Left 或弹栈即可回到上一层。"
                        </p>
                        <div class="l-row l-row--3">
                            <Button
                                label="继续深入一层"
                                variant=ButtonVariant::Secondary
                                on_click=Callback::new(move |_| {
                                    let next_num = stack_path.with_untracked(|p| p.len()) + 1;
                                    stack_path.update(|p| {
                                        p.push(GlassNavEntry::new(id_for_push.clone(), format!("深层页 {next_num}")));
                                    });
                                })
                            />
                        </div>
                    </div>
                </Card>
            </div>
        }
        .into_any()
    });

    let split_w = RwSignal::new(1100.0_f64);
    let tb_w = RwSignal::new(720.0_f64);

    let scroll_rows: &'static [&'static str] = &[
        "第一行 · 内容滚入顶栏下方时 Automatic 面纱淡入",
        "第二行 · 低涂层 + 渐进模糊保持文字可读",
        "第三行 · 向上回滚到顶部 Automatic 面纱自动隐藏",
        "第四行 · 明暗主题均使用 --surface-content 令牌",
        "第五行 · 底部边缘也有对称的渐进模糊过渡",
        "第六行 · 滚动越过底部触发底部 Automatic veil",
        "第七行 · 支持 Soft / Hard / Automatic 三档",
        "第八行 · 所有 veil 均 pointer-events: none 不挡点击",
    ];

    let load_state: RwSignal<GlassLoadableState<Rc<Vec<String>>>, LocalStorage> =
        RwSignal::new_local(GlassLoadableState::Loading);
    let rc_suffix = Rc::new(" · Rc 闭包渲染".to_string());
    let rc_load_state_signal = Signal::derive_local(move || load_state.get());

    let validator = RwSignal::new(GlassFormValidator::new());
    let input_name = RwSignal::new(String::new());
    let input_email = RwSignal::new(String::new());
    let form_valid_sig = validator.form_valid();
    let code_text = MINIMAL_CODE_DEMO;

    let seg_options = vec![SegmentedOption::new("zh", "中"), SegmentedOption::new("en", "EN")];
    let seg_value = Signal::derive(move || if is_en() { "en".to_string() } else { "zh".to_string() });
    let set_locale_cb = Callback::new(move |v: String| locale.set(if v == "en" { Locale::En } else { Locale::ZhCn }));

    let primary_for_slot = primary_actions.clone();
    let overflow_for_slot = overflow_actions.clone();
    let fw_toolbar_actions: ChildrenFn = Arc::new(move || {
        let p_items = primary_for_slot.clone();
        let o_items = overflow_for_slot.clone();
        let opts = seg_options.clone();
        view! {
            <GlassToolbarActions
                primary=p_items
                overflow=o_items
                on_action=Callback::new(move |id: String| {
                    last_toolbar_action.set(id.clone());
                    toast(format!("工具栏动作：{id}"));
                })
                label="框架快捷动作"
            />
            <Capsule class="c-capsule--circle"><ThemeToggle /></Capsule>
            <Capsule>
                <Segmented
                    options=opts
                    value=seg_value
                    on_change=set_locale_cb
                />
            </Capsule>
        }
        .into_any()
    });

    let fw_chrome: ChildrenFn = Arc::new(move || view! { <TrafficLights /> }.into_any());
    let fw_sidebar: ChildrenFn = Arc::new(move || {
        view! {
            <NavGroup>
                <NavSection label="框架演示分区" />
                <NavItem icon=IconName::LAYOUT_GRID label="材质与光学原语" on_click=Callback::new(move |_| jump_to("fw-sec-surfaces")) />
                <NavItem icon=IconName::COMPASS label="真路由栈与自适应分栏" on_click=Callback::new(move |_| jump_to("fw-sec-nav")) />
                <NavItem icon=IconName::STAR label="标签栏与四态视图" on_click=Callback::new(move |_| jump_to("fw-sec-tabs")) />
                <NavItem icon=IconName::SQUARE_CHECK label="响应式表单校验" on_click=Callback::new(move |_| jump_to("fw-sec-form")) />
                <NavItem icon=IconName::FILE_TEXT label="最少声明代码对照" on_click=Callback::new(move |_| jump_to("fw-sec-code")) />
            </NavGroup>
            <NavGroup>
                <NavSection label="Classic Gallery" />
                <div style="padding: 0 var(--s-4);">
                    <Button label="返回经典组件 Gallery" variant=ButtonVariant::Plain on_click=Callback::new(move |_| on_exit.run(())) />
                </div>
            </NavGroup>
        }
        .into_any()
    });

    let fw_accessory: ChildrenFn = Arc::new(move || view! {
        <GlassSurface kind=GlassSurfaceKind::Capsule class="fw-mini-accessory">
            <div class="l-row l-row--3" style="padding: var(--s-2) var(--s-4); max-width: calc(100vw - 72px); white-space: nowrap;">
                <Icon name=IconName::ALBUM size=16 />
                <span style="font-size:var(--fs-12); font-weight:500;">"正在播放 · Golden Gate Skies"</span>
                <span class="l-push c-subtitle fw-sub-secondary">"tabViewBottomAccessory"</span>
            </div>
        </GlassSurface>
    }.into_any());

    let fw_bottom_bar: ChildrenFn = Arc::new(move || {
        let acc_slot = fw_accessory.clone();
        view! {
            <GlassBottomBar accessory=acc_slot>
                <GlassTabBar
                    items=tab_items
                    selected=bottom_tab_sel
                    auto_minimize=true
                    prominent_icon=IconName::PLUS
                    prominent_label="快速新建"
                    on_prominent_click=Callback::new(move |_| {
                        prominent_clicks.update(|n| *n += 1);
                        toast("底部 prominent 新建");
                    })
                />
            </GlassBottomBar>
        }
        .into_any()
    });

    let split_sb: ChildrenFn = Arc::new(move || view! {
        <NavGroup>
            <NavSection label="Split 侧栏" />
            <NavItem label="收件箱" selected=true />
            <NavItem label="星标" />
        </NavGroup>
    }.into_any());
    let split_ct: ChildrenFn = Arc::new(move || view! {
        <div class="l-stack l-stack--2">
            <div style="font-weight:600; padding: var(--s-2);">"中栏列表"</div>
            <button type="button" class="c-btn" style="width:100%; justify-content:flex-start;">"会话 #1 · Liquid Glass"</button>
            <button type="button" class="c-btn" style="width:100%; justify-content:flex-start;">"会话 #2 · Golden Gate"</button>
            <button type="button" class="c-btn" style="width:100%; justify-content:flex-start;">"会话 #3 · SwiftUI 27"</button>
        </div>
    }.into_any());
    let split_dt: ChildrenFn = Arc::new(move || view! {
        <div class="l-stack l-stack--3">
            <div style="font-size:var(--fs-17); font-weight:600;">"详情面板 Detail"</div>
            <p class="c-subtitle">"窄容器不再被固定 240+300px 挤没：左上角胶囊按钮打开悬浮抽屉，Esc 或遮罩关闭。"</p>
            <GlassSurface kind=GlassSurfaceKind::Capsule>
                <span style="padding: var(--s-2) var(--s-4); font-size:var(--fs-12);">"详情内真玻璃胶囊"</span>
            </GlassSurface>
        </div>
    }.into_any());

    let loadable_retry = Callback::new(move |_| load_state.set(GlassLoadableState::Ready(Rc::new(vec!["重试成功条目".to_string()]))));
    let suffix_text: String = (*rc_suffix).clone();
    let render_loadable_items = move |items: Rc<Vec<String>>| {
        // T 为 Rc<Vec<String>>（无 Send 限制）；外层 Send 槽先把 Rc 解包成 Vec<String>。
        let rows: Vec<String> = items.as_ref().clone();
        let suffix: String = suffix_text.clone();
        view! {
            <Card>
                <div class="l-pad l-stack l-stack--2" data-load-ready="true">
                    {rows.into_iter().map(|it| {
                        let chip_text = format!("就绪{suffix}");
                        view! {
                            <Row label=it>
                                <Chip label=chip_text />
                            </Row>
                        }
                    }).collect_view()}
                </div>
            </Card>
        }
    };
    let second_palette_actions = Signal::derive(|| vec![
        GlassCommandAction::new("secondary-1", "第二实例命令一"),
        GlassCommandAction::new("secondary-2", "第二实例命令二"),
    ]);

    view! {
        <GlassFrameworkApp
            title=Signal::derive(move || if is_en() { "SwiftUI 27 Framework".to_string() } else { "框架 / SwiftUI 27".to_string() })
            subtitle=Signal::derive(move || if is_en() { "Declarative GlassDesign Shell".to_string() } else { "声明式骨架 · 真液态玻璃".to_string() })
            toolbar_actions=fw_toolbar_actions
            chrome=fw_chrome
            sidebar=fw_sidebar
            bottom_bar=fw_bottom_bar
        >
            <div style="--l-glass-screen-max: 1120px; display: contents;">
            <GlassScreen
                heading=Signal::derive(move || if is_en() { "SwiftUI 27 Framework on Windows".to_string() } else { "对标 SwiftUI 27 的声明式 Framework".to_string() })
                description=Signal::derive(move || if is_en() {
                "Everything on this screen — shell, sidebar drawer, top bar, bottom accessory, tabs and navigation stack — is driven by declarative components.".to_string()
            } else {
                "当前整页外壳本身就是 GlassFrameworkApp：顶栏跨整窗悬浮、窄屏侧栏自动变抽屉、底部带附属条的胶囊栏向下滚动自动收起、Ctrl+K 唤起命令面板。".to_string()
            })
            >
                // ================= 材质与光学原语 =================
                <GlassSettingsGroup
                    title="全局通透度（按场景分曲线）"
                    description="一个全局通透度滑块驱动 8 种 GlassSurface 材质各自的分段涂层曲线；默认 0.55，两端仍可满足主文本 WCAG ≥ 4.5:1。"
                >
                    <GlassEffectsSetting/>
                </GlassSettingsGroup>
                <section id="fw-sec-surfaces" class="l-stack l-stack--4">
                    <GlassSettingsGroup title="SwiftUI 27 双层边缘光学 · GlassSurface 8 种材质" description="全部走 tokens/optics 真实变量（--lg-coating、--glass-blur-k、--lg-vibrancy、--glass-rgb）与超椭圆/纯圆红线；嵌套玻璃自动降级无 backdrop-filter。">
                        <div class="fw-optics-stage" style="min-height: 230px; padding: var(--s-6);">
                            <div style="position:relative; display:flex; flex-wrap:wrap; gap:var(--s-4); align-items:center; width:100%;">
                                {all_surface_kinds().into_iter().map(|kind| {
                                    view! {
                                        <GlassSurface kind=kind class="fw-kind-sample">
                                            <div style="padding: var(--s-3) var(--s-4); min-width: 120px;">
                                                <div style="font-weight:600; font-size:var(--fs-13); color:var(--text-primary);">{kind.as_attr()}</div>
                                                <div style="font-size:var(--fs-11); color:var(--text-primary);">"text-primary 可读"</div>
                                            </div>
                                        </GlassSurface>
                                    }
                                }).collect_view()}
                                <GlassSurface kind=GlassSurfaceKind::Panel interactive=true tint="rgb(10, 132, 255)".to_string() class="fw-tinted-surface">
                                    <div style="padding: var(--s-3) var(--s-4);">
                                        <div style="font-weight:600; color:var(--text-primary);">"tint 强调玻璃"</div>
                                        <GlassSurface kind=GlassSurfaceKind::Capsule class="fw-nested-child">
                                            <span style="padding: 4px 12px; font-size:var(--fs-12);">"嵌套子玻璃（无 backdrop-filter）"</span>
                                        </GlassSurface>
                                    </div>
                                </GlassSurface>
                            </div>
                        </div>
                        <div class="l-row l-row--3" style="flex-wrap:wrap;">
                            <GlassUnion>
                                <Button label="合并一" variant=ButtonVariant::Plain />
                                <Button label="合并二" variant=ButtonVariant::Plain />
                                <Button label="合并三" variant=ButtonVariant::Plain />
                            </GlassUnion>
                            <GlassEffectContainer spacing=12.0>
                                <GlassSurface kind=GlassSurfaceKind::Capsule circle=true class="fw-mini-circle">
                                    <span style="width:36px;height:36px;display:grid;place-items:center;"><Icon name=IconName::PLUS size=16 /></span>
                                </GlassSurface>
                                <span class="c-subtitle">"GlassEffectContainer（无 isolation）"</span>
                            </GlassEffectContainer>
                        </div>
                    </GlassSettingsGroup>

                    <div class="l-grid" style="grid-template-columns: repeat(auto-fit, minmax(230px, 1fr));">
                        <Card>
                            <div class="l-pad l-stack l-stack--3" style="padding: var(--s-4);">
                                <div style="font-weight:600;">"ConcentricShape · outer 28 / inset 6"</div>
                                <ConcentricShape outer_radius=28.0 inset=6.0 class="fw-concentric-demo">
                                    <div class="fw-concentric-inner" style="height:64px; background:var(--surface-card); display:grid; place-items:center;">
                                        "内层普通 div 圆角应为 22px"
                                    </div>
                                </ConcentricShape>
                                <div class="l-row l-row--3">
                                    <ConcentricShape outer_radius=40.0 inset=8.0 is_circle=true class="fw-concentric-circle">
                                        <div class="fw-circle-inner" style="width:64px;height:64px;background:var(--surface-card);"></div>
                                    </ConcentricShape>
                                    <span class="c-subtitle">"纯圆 50% 同心"</span>
                                </div>
                            </div>
                        </Card>
                        {[
                            ScrollEdgeStyle::Soft,
                            ScrollEdgeStyle::Hard,
                            ScrollEdgeStyle::Automatic,
                        ]
                        .into_iter()
                        .map(|st| view! {
                            <Card>
                                <div class="l-pad l-stack l-stack--3" style="padding: var(--s-4);">
                                    <div class="l-row l-row--between">
                                        <span style="font-weight:600;">{format!("ScrollEdge {:?}", st)}</span>
                                        <Badge label=st.as_attr() variant=BadgeVariant::Neutral />
                                    </div>
                                    <ScrollEdgeEffect
                                        style=st
                                        edge=ScrollEdgePosition::Both
                                        veil_height=36.0
                                        height=170.0
                                    >
                                        <div class="l-stack l-stack--3" style="padding: var(--s-2);">
                                            {scroll_rows.iter().map(|r| view! {
                                                <div style="padding: var(--s-2) var(--s-3); background:var(--surface-card); border-radius:var(--r-xs); font-size:var(--fs-12);">{*r}</div>
                                            }).collect_view()}
                                        </div>
                                    </ScrollEdgeEffect>
                                </div>
                            </Card>
                        })
                        .collect_view()}
                    </div>
                </section>

                // ================= 真路由栈与自适应分栏 =================
                <section id="fw-sec-nav" class="l-stack l-stack--4">
                    <GlassSettingsGroup title="GlassNavigationStack · 真路由栈" description="path 为 RwSignal<Vec<GlassNavEntry>>；render(entry) 随栈顶真实切换子页，返回按钮 / Alt+Left 弹栈，带方向性滑入动画。">
                        <div class="l-row l-row--3" style="flex-wrap:wrap;">
                            <Button
                                label="Push 第一页 (alpha)"
                                variant=ButtonVariant::Primary
                                on_click=Callback::new(move |_| stack_path.update(|p| p.push(GlassNavEntry::new("alpha", "Alpha 页面"))))
                            />
                            <Button
                                label="Push 第二页 (beta)"
                                on_click=Callback::new(move |_| stack_path.update(|p| p.push(GlassNavEntry::new("beta", "Beta 页面"))))
                            />
                            <Button
                                label="Push 第三页 (gamma)"
                                on_click=Callback::new(move |_| stack_path.update(|p| p.push(GlassNavEntry::new("gamma", "Gamma 页面"))))
                            />
                        </div>
                        <div class="fw-stack-frame" style="height: 320px; box-shadow: inset 0 0 0 0.5px var(--line-soft); border-radius: var(--r-lg); overflow:hidden;">
                            <GlassNavigationStack
                                path=stack_path
                                root_title="导航栈根页"
                                render=render_stack_page
                            >
                                <div class="l-pad l-stack l-stack--3" data-stack-root="true">
                                    <div style="font-size:var(--fs-17); font-weight:600;">"根页面 Root"</div>
                                    <p class="c-subtitle">"当前 path 为空。点击上方 Push 按钮进入 render 渲染的独立子页面。"</p>
                                </div>
                            </GlassNavigationStack>
                        </div>
                    </GlassSettingsGroup>

                    <GlassSettingsGroup title="GlassNavigationSplitView · 容器自适应 3→2→1" description="侧栏 / 中栏 / 详情通过 CSS Container Query 随自身容器宽度响应：≥1100px 三栏，720–1100px 侧栏转抽屉，<720px 单栏详情 + 双抽屉。">
                        <div class="l-row l-row--3" style="flex-wrap:wrap;">
                            <Button label="宽度 420px（1 栏 + 抽屉）" on_click=Callback::new(move |_| split_w.set(420.0)) />
                            <Button label="宽度 900px（2 栏 + 侧栏抽屉）" on_click=Callback::new(move |_| split_w.set(900.0)) />
                            <Button label="宽度 1300px（3 栏候选）" on_click=Callback::new(move |_| split_w.set(1300.0)) />
                        </div>
                        <div
                            class="fw-split-frame"
                            style=move || format!("width: {}px; max-width: 100%;", split_w.get())
                        >
                            <GlassNavigationSplitView
                                sidebar=split_sb
                                content=split_ct
                                detail=split_dt
                            />
                        </div>
                    </GlassSettingsGroup>
                </section>

                <section id="fw-sec-toolbar" class="l-stack l-stack--4">
                    <GlassSettingsGroup title="GlassToolbarActions · 主次优先级收纳（visibilityPriority）" description="primary 常驻不消失；overflow 按真实按钮宽度贪心排布，空间不足时自动收进尾部玻璃 More 菜单（真实 Menu + Portal）。">
                        <div class="l-row l-row--3" style="flex-wrap:wrap;">
                            <Button label="容器宽 760px（全部内联）" on_click=Callback::new(move |_| tb_w.set(760.0)) />
                            <Button label="容器宽 150px（次要收纳）" variant=ButtonVariant::Primary on_click=Callback::new(move |_| tb_w.set(150.0)) />
                        </div>
                        <div id="fw-toolbar-demo" style=move || format!("width: {}px; max-width: 100%; transition: width 200ms ease;", tb_w.get())>
                            <GlassToolbarActions
                                primary=primary_actions.clone()
                                overflow=overflow_actions.clone()
                                on_action=Callback::new(move |id: String| {
                                    last_toolbar_action.set(id.clone());
                                })
                                label="可测优先级工具栏"
                            />
                        </div>
                        <span class="c-subtitle">{move || if last_toolbar_action.get().is_empty() { "尚未触发工具栏动作".to_string() } else { format!("最近动作：{}", last_toolbar_action.get()) }}</span>
                    </GlassSettingsGroup>
                </section>

                // ================= 标签栏与四态视图 =================
                <section id="fw-sec-tabs" class="l-stack l-stack--4">
                    <GlassSettingsGroup title="GlassTabBar · 仅 2 个必填参数（省略 on_select）" description="只传 items + selected；键盘 ArrowLeft/ArrowRight/Home/End 循环切焦点与选中，滑动胶囊指示器随动，右侧 prominent 为 44×44 主强调纯圆玻璃。">
                        <div class="l-row l-row--between" style="flex-wrap:wrap;">
                            <div id="fw-main-tabbar">
                                <GlassTabBar
                                    items=tab_items
                                    selected=main_tab_sel
                                    prominent_icon=IconName::PLUS
                                    prominent_label="主强调新建"
                                    on_prominent_click=Callback::new(move |_| {
                                        prominent_clicks.update(|n| *n += 1);
                                        toast("主 TabBar prominent 点击");
                                    })
                                />
                            </div>
                            <div class="l-row l-row--3">
                                <Button label="切换 minimized 预览" on_click=Callback::new(move |_| force_min.update(|v| *v = !*v)) />
                                <span class="c-subtitle">{move || format!("当前选中：{} · prominent 点击 {} 次", main_tab_sel.get(), prominent_clicks.get())}</span>
                            </div>
                        </div>
                        <div id="fw-min-tabbar" class="l-row l-row--3">
                            <GlassTabBar
                                items=tab_items
                                selected=min_sel
                                minimized=Signal::derive(move || force_min.get())
                            />
                            <span class="c-subtitle">"上为 minimized 预览绑定实例"</span>
                        </div>
                    </GlassSettingsGroup>

                    <GlassSettingsGroup title="GlassLoadable · 四态数据视图（Rc 数据 + Rc 闭包）" description="T 与 F 均无 Send/Sync 限制；本例数据为 Rc<Vec<String>>，渲染闭包捕获 Rc<String>，并在四态间平滑过渡。">
                        <div class="l-row l-row--3" style="flex-wrap:wrap;">
                            <Button label="Loading" on_click=Callback::new(move |_| load_state.set(GlassLoadableState::Loading)) />
                            <Button label="Empty" on_click=Callback::new(move |_| load_state.set(GlassLoadableState::Empty)) />
                            <Button label="Error" variant=ButtonVariant::Danger on_click=Callback::new(move |_| load_state.set(GlassLoadableState::Error("网络请求超时（演示错误态）".to_string()))) />
                            <Button label="Ready" variant=ButtonVariant::Primary on_click=Callback::new(move |_| load_state.set(GlassLoadableState::Ready(Rc::new(vec!["原生材质".to_string(), "声明式骨架".to_string(), "实时热更".to_string()])))) />
                        </div>
                        <div id="fw-loadable">
                            <GlassLoadable
                                state=rc_load_state_signal
                                empty_title="暂无列表数据"
                                empty_desc="点击 Ready 加载使用 Rc<Vec<String>> 的数据"
                                on_retry=loadable_retry
                                children=render_loadable_items
                            />
                        </div>
                    </GlassSettingsGroup>

                    <GlassSettingsGroup title="GlassCommandPalette · Portal + OverlayHost + Ctrl+K" description="内建全局 Ctrl+K / ⌘K 开关、Esc 由 OverlayHost 栈顶关闭并归还焦点、Tab 焦点不逃出、ArrowUp/Down 循环、Enter 执行并关闭。">
                        <div class="l-row l-row--3" style="flex-wrap:wrap;">
                            <Button label="打开命令面板 (Ctrl+K)" variant=ButtonVariant::Primary on_click=Callback::new(move |_| palette_open.set(true)) />
                            <Button label="打开第二个实例（独立热键关闭）" on_click=Callback::new(move |_| palette_open_second.set(true)) />
                            <span class="c-subtitle" id="fw-cmd-result">{move || if last_executed.get().is_empty() { "尚未执行命令".to_string() } else { format!("已执行：{}", last_executed.get()) }}</span>
                        </div>
                        <GlassCommandPalette
                            open=palette_open
                            on_close=Callback::new(move |_| palette_open.set(false))
                            on_open_change=Callback::new(move |v: bool| palette_open.set(v))
                            actions=Signal::derive(move || palette_actions.clone())
                            on_execute=Callback::new(move |id: String| last_executed.set(id))
                            placeholder="搜索命令、页面或设置…"
                        />
                        <GlassCommandPalette
                            open=palette_open_second
                            on_close=Callback::new(move |_| palette_open_second.set(false))
                            on_open_change=Callback::new(move |v: bool| palette_open_second.set(v))
                            actions=second_palette_actions
                            global_hotkey=false
                        />
                    </GlassSettingsGroup>
                </section>

                // ================= 响应式表单校验 =================
                <section id="fw-sec-form" class="l-stack l-stack--4">
                    <GlassSettingsGroup title="GlassFormValidator + GlassValidatedField" description="validator 为 RwSignal<GlassFormValidator>，字段错误通过 field_error_text 信号自动注入 FormField::error，form_valid 同步反映整表状态。">
                        <GlassValidatedField
                            validator=validator
                            field="name"
                            label="姓名"
                            hint="必填，至少 2 个字符"
                            required=true
                        >
                            <Field
                                value=input_name
                                placeholder="输入姓名，失焦/输入触发校验"
                                on_input=Callback::new(move |v: String| {
                                    input_name.set(v.clone());
                                    validator.set_required("name", &v, "姓名不能为空");
                                    validator.set_rule("name", v.trim().is_empty() || v.trim().chars().count() >= 2, "姓名至少 2 个字符");
                                })
                            />
                        </GlassValidatedField>
                        <GlassValidatedField
                            validator=validator
                            field="email"
                            label="邮箱"
                            hint="包含 @ 符号"
                            required=true
                        >
                            <Field
                                value=input_email
                                placeholder="you@example.com"
                                on_input=Callback::new(move |v: String| {
                                    input_email.set(v.clone());
                                    validator.set_required("email", &v, "邮箱不能为空");
                                    validator.set_rule("email", v.trim().is_empty() || v.contains('@'), "邮箱格式不正确（需包含 @）");
                                })
                            />
                        </GlassValidatedField>
                        <div class="l-row l-row--3">
                            <Button
                                label="提交校验"
                                variant=ButtonVariant::Primary
                                on_click=Callback::new(move |_| {
                                    let nv = input_name.get_untracked();
                                    let ev = input_email.get_untracked();
                                    validator.set_required("name", &nv, "姓名不能为空");
                                    validator.set_rule("name", nv.trim().is_empty() || nv.trim().chars().count() >= 2, "姓名至少 2 个字符");
                                    validator.set_required("email", &ev, "邮箱不能为空");
                                    validator.set_rule("email", ev.trim().is_empty() || ev.contains('@'), "邮箱格式不正确（需包含 @）");
                                })
                            />
                            <Button label="清空错误" on_click=Callback::new(move |_| validator.clear_errors()) />
                            {move || view! { <Badge label=if form_valid_sig.get() { "表单有效" } else { "存在校验错误" } variant=BadgeVariant::Accent /> }}
                        </div>
                    </GlassSettingsGroup>
                </section>

                // ================= 最少声明代码对照 =================
                <section id="fw-sec-code" class="l-stack l-stack--4">
                    <GlassSettingsGroup title="最少声明代码对照（与本页真实调用一致）" description="开发者只声明路由 path、items + selected、四态 state，材质、圆角、层级、动效与上下文全部交给框架默认。">
                        <pre class="gd-tuner-out" style="user-select:text; font-size:var(--fs-12);">{code_text}</pre>
                    </GlassSettingsGroup>
                </section>
            </GlassScreen>
            </div>
        </GlassFrameworkApp>
    }
}
