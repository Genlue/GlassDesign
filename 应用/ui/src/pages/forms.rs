use glass_design::prelude::*;
use leptos::prelude::*;

#[component]
pub fn FormPage() -> impl IntoView {
    let project_name = RwSignal::new("GlassDesign Cross-Platform".to_string());
    let search_text = RwSignal::new(String::new());
    let notes = RwSignal::new(
        "Shared tokens in spec/design-tokens.json drive Windows CSS, SwiftUI, and Compose."
            .to_string(),
    );
    let amount = RwSignal::new(42.0);
    let step_value = RwSignal::new(4.0);
    let slider_value = RwSignal::new(64.0);
    let range_value = RwSignal::new((24.0f64, 76.0f64));
    let tokens = RwSignal::new(vec![
        "Windows".to_string(),
        "macOS".to_string(),
        "Android".to_string(),
    ]);
    let segment_value = RwSignal::new("native".to_string());
    let radio_value = RwSignal::new("smooth".to_string());
    let select_surface = RwSignal::new("chrome".to_string());
    let combobox_value = RwSignal::new("capsule".to_string());
    let selected_date = RwSignal::new("2026-12-09".to_string());
    let date_range = RwSignal::new(("2026-12-01".to_string(), "2026-12-14".to_string()));
    let selected_time = RwSignal::new("10:24".to_string());
    let selected_time_sec = RwSignal::new("10:24:35".to_string());
    let time_range = RwSignal::new(("22:00".to_string(), "06:30".to_string()));
    let form_error = RwSignal::new(String::new());

    let name_error = Signal::derive(move || {
        if project_name.get().trim().is_empty() {
            "名称不能为空".to_string()
        } else {
            String::new()
        }
    });

    let segments = vec![
        SegmentedOption::new("native", "SwiftUI Native").icon(IconName::SPARKLES),
        SegmentedOption::new("ffi", "Rust FFI").icon(IconName::LAYERS),
        SegmentedOption::new("css", "Web WASM").icon(IconName::GLOBE),
    ];
    let radios = vec![
        RadioOption::new("smooth", "Smooth (K=1.15)"),
        RadioOption::new("round", "Circular (K=1.00)"),
    ];
    let surfaces = vec![
        SelectOption::new("chrome", "Chrome Surface"),
        SelectOption::new("panel", "Panel Surface"),
        SelectOption::new("dock", "Dock Surface"),
    ];
    let combobox_opts = vec![
        ComboboxOption::new("chrome", "Chrome").hint("Sidebar & Navigation"),
        ComboboxOption::new("capsule", "Capsule").hint("34px Compact Controls"),
        ComboboxOption::new("dock", "Dock").hint("Floating Utility Bar"),
        ComboboxOption::new("menu", "Menu").hint("Popover & Contextual"),
        ComboboxOption::new("sheet", "Sheet").hint("Modal & Inspector"),
        ComboboxOption::new("toast", "Toast").hint("Ephemeral Status"),
    ];

    view! {
        <div class="gd-page" style="max-width:1020px">
            <div class="l-stack l-stack--7">
                <div class="l-stack l-stack--2">
                    <div class="l-row l-row--3" style="align-items:baseline">
                        <h1 class="c-headline">"表单与选择器"</h1>
                        <Badge label=format!("glass-core v{VERSION}") variant=BadgeVariant::Accent />
                    </div>
                    <p class="c-subtitle" style="white-space:normal">
                        "文本输入、滑块、分词、日期与竖向循环拨号时间选择器，与 macOS 画廊完全对齐。"
                    </p>
                </div>

                <div class="l-stack l-stack--3">
                    <SectionTitle>"文本、数值与令牌输入"</SectionTitle>
                    <Card>
                        <div class="l-pad" style="max-width:540px">
                            <Form
                                error=Signal::derive(move || form_error.get())
                                on_submit=Callback::new(move |_| {
                                    if project_name.get().trim().is_empty() {
                                        form_error.set("请填写必填字段后重试。".to_string());
                                    } else {
                                        form_error.set(String::new());
                                        toast_with("表单校验通过并提交", Tone::Success, None);
                                    }
                                })
                                on_cancel=Callback::new(move |_| {
                                    form_error.set(String::new());
                                    project_name.set("GlassDesign Cross-Platform".to_string());
                                    slider_value.set(64.0);
                                    range_value.set((24.0, 76.0));
                                })
                            >
                                <FormField label="项目名称" required=true error=name_error>
                                    <Field
                                        value=Signal::derive(move || project_name.get())
                                        placeholder="输入名称"
                                        icon=IconName::FILE_TEXT
                                        on_input=Callback::new(move |v| project_name.set(v))
                                    />
                                </FormField>
                                <FormField label="搜索过滤器">
                                    <SearchField
                                        value=Signal::derive(move || search_text.get())
                                        on_input=Callback::new(move |v| search_text.set(v))
                                    />
                                </FormField>
                                <FormField label="跨端备注" hint="Cmd/Ctrl + Enter 提交">
                                    <TextArea
                                        value=Signal::derive(move || notes.get())
                                        placeholder="Command+Return to submit"
                                        on_input=Callback::new(move |v| notes.set(v))
                                        on_enter=Callback::new(move |_| { toast("已提交备注"); })
                                    />
                                </FormField>
                                <div class="l-row l-row--6" style="align-items:flex-start;flex-wrap:wrap">
                                    <FormField label="数值步进">
                                        <div style="width:140px">
                                            <NumberField
                                                value=Signal::derive(move || amount.get())
                                                min=0.0
                                                max=200.0
                                                step=5.0
                                                label="Opacity Base"
                                                on_change=Callback::new(move |v| amount.set(v))
                                            />
                                        </div>
                                    </FormField>
                                    <FormField label="分段步进器">
                                        <Stepper
                                            value=Signal::derive(move || step_value.get())
                                            min=1.0
                                            max=12.0
                                            step=1.0
                                            on_change=Callback::new(move |v| step_value.set(v))
                                        />
                                    </FormField>
                                </div>
                                <FormField label="连续滑块与双端范围">
                                    <div class="l-stack l-stack--4" style="max-width:420px">
                                        <Slider
                                            value=Signal::derive(move || slider_value.get())
                                            ticks=vec![0.0, 50.0, 100.0]
                                            on_input=Callback::new(move |v| slider_value.set(v))
                                            on_change=Callback::new(move |v| slider_value.set(v))
                                        />
                                        <RangeSlider
                                            value=Signal::derive(move || range_value.get())
                                            min=0.0
                                            max=100.0
                                            step=2.0
                                            ticks=vec![0.0, 25.0, 50.0, 75.0, 100.0]
                                            label="响应区间"
                                            on_input=Callback::new(move |v| range_value.set(v))
                                            on_change=Callback::new(move |v| range_value.set(v))
                                        />
                                    </div>
                                </FormField>
                                <FormField label="标签分词">
                                    <TokenField
                                        tokens=Signal::derive(move || tokens.get())
                                        label="Targets"
                                        placeholder="输入后回车或逗号添加…"
                                        max=6
                                        on_change=Callback::new(move |v| tokens.set(v))
                                    />
                                </FormField>
                                <FormActions submit_label="保存表单" cancel_label="重置" />
                            </Form>
                        </div>
                    </Card>
                </div>

                <div class="l-stack l-stack--3">
                    <SectionTitle>"选择器、分段控件与组合框"</SectionTitle>
                    <Card>
                        <div class="l-pad l-stack l-stack--5">
                            <div>
                                <Segmented
                                    options=segments
                                    value=Signal::derive(move || segment_value.get())
                                    on_change=Callback::new(move |v| segment_value.set(v))
                                />
                            </div>
                            <div>
                                <RadioGroup
                                    options=radios
                                    value=Signal::derive(move || radio_value.get())
                                    on_change=Callback::new(move |v| radio_value.set(v))
                                />
                            </div>
                            <div class="l-row l-row--6" style="align-items:flex-start;flex-wrap:wrap">
                                <div style="width:220px">
                                    <Select
                                        options=surfaces
                                        value=Signal::derive(move || select_surface.get())
                                        on_change=Callback::new(move |v| select_surface.set(v))
                                    />
                                </div>
                                <div style="width:280px">
                                    <Combobox
                                        options=combobox_opts
                                        value=Signal::derive(move || combobox_value.get())
                                        label="表面层级"
                                        placeholder="搜索或输入表面层级"
                                        allow_custom=true
                                        on_change=Callback::new(move |v| combobox_value.set(v))
                                    />
                                </div>
                            </div>
                        </div>
                    </Card>
                </div>

                <div class="l-stack l-stack--3">
                    <SectionTitle>"日期与时间选择器"</SectionTitle>
                    <Card>
                        <div class="l-pad l-stack l-stack--5">
                            <div class="l-row l-row--5" style="align-items:center;flex-wrap:wrap">
                                <DatePicker
                                    value=Signal::derive(move || selected_date.get())
                                    min="2026-11-01"
                                    max="2026-12-31"
                                    label="发布日期"
                                    on_change=Callback::new(move |v| selected_date.set(v))
                                />
                                <DateRange
                                    value=Signal::derive(move || date_range.get())
                                    min="2026-11-01"
                                    max="2026-12-31"
                                    label="Sprint 周期"
                                    on_change=Callback::new(move |v| date_range.set(v))
                                />
                            </div>
                            <div class="l-row l-row--5" style="align-items:center;flex-wrap:wrap">
                                <TimePicker
                                    value=Signal::derive(move || selected_time.get())
                                    label="同步时间"
                                    on_change=Callback::new(move |v| selected_time.set(v))
                                />
                                <TimePicker
                                    value=Signal::derive(move || selected_time_sec.get())
                                    label="精确时刻"
                                    show_seconds=true
                                    step_secs=1
                                    on_change=Callback::new(move |v| selected_time_sec.set(v))
                                />
                                <TimeRange
                                    start=Signal::derive(move || time_range.get().0)
                                    end=Signal::derive(move || time_range.get().1)
                                    label="值守时段"
                                    on_change=Callback::new(move |v| time_range.set(v))
                                />
                            </div>
                        </div>
                    </Card>
                </div>
            </div>
        </div>
    }
}
