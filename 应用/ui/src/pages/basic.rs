use glass_design::prelude::*;
use leptos::prelude::*;

#[component]
pub fn BasicPage() -> impl IntoView {
    let toggle_on = RwSignal::new(true);
    let checkbox_on = RwSignal::new(true);
    let active_chip = RwSignal::new("macOS 27".to_string());
    let disclosure = RwSignal::new(true);
    let chips = ["macOS 27", "Windows 11", "Android 15", "UniFFI"];

    view! {
        <div class="gd-page" style="max-width:1020px">
            <div class="l-stack l-stack--7">
                <div class="l-stack l-stack--2">
                    <div class="l-row l-row--3" style="align-items:baseline">
                        <h1 class="c-headline">"基础控件"</h1>
                        <Badge label=format!("glass-core v{VERSION}") variant=BadgeVariant::Accent />
                    </div>
                    <p class="c-subtitle" style="white-space:normal">
                        "按钮、开关、标签、头像与折叠面板，保持与 macOS 画廊一致的克制排版。"
                    </p>
                </div>

                <div class="l-stack l-stack--3">
                    <SectionTitle>"按钮与尺寸"</SectionTitle>
                    <Card>
                        <div class="l-pad l-stack l-stack--5">
                            <div class="l-row l-row--3" style="flex-wrap:wrap">
                                <Button
                                    label="主要"
                                    icon=IconName::SPARKLES
                                    variant=ButtonVariant::Primary
                                    on_click=Callback::new(move |_| { toast("触发主要动作"); })
                                />
                                <Button label="色调" variant=ButtonVariant::Tonal />
                                <Button label="默认" />
                                <Button label="纯文本" variant=ButtonVariant::Plain />
                                <Button
                                    label="危险"
                                    icon=IconName::TRASH
                                    variant=ButtonVariant::Danger
                                    on_click=Callback::new(move |_| { toast_with("已记录危险确认", Tone::Warning, None); })
                                />
                            </div>
                            <div class="l-row l-row--3" style="align-items:center;justify-content:space-between;flex-wrap:wrap">
                                <div class="l-row l-row--3" style="align-items:center">
                                    <Button label="SM (24px)" size=Size::Sm />
                                    <Button label="MD (28px)" size=Size::Md />
                                    <Button label="LG (32px)" size=Size::Lg />
                                    <Button label="禁用" disabled=true />
                                </div>
                                <div class="l-row l-row--2" style="align-items:center">
                                    <IconButton icon=IconName::SEARCH label="搜索" />
                                    <IconButton icon=IconName::SLIDERS label="筛选" variant=IconButtonVariant::Tonal />
                                    <IconButton icon=IconName::STAR label="收藏" variant=IconButtonVariant::On />
                                    <IconButton icon=IconName::MORE_VERTICAL label="更多" variant=IconButtonVariant::Plain />
                                </div>
                            </div>
                        </div>
                    </Card>
                </div>

                <div class="l-stack l-stack--3">
                    <SectionTitle>"开关、徽章、芯片与头像"</SectionTitle>
                    <Card>
                        <div class="l-pad l-stack l-stack--5">
                            <div class="l-row l-row--6" style="align-items:center;flex-wrap:wrap">
                                <div class="l-row l-row--3" style="align-items:center">
                                    <Switch
                                        checked=Signal::derive(move || toggle_on.get())
                                        on_change=Callback::new(move |v| toggle_on.set(v))
                                    />
                                    <span>"实时光学合成"</span>
                                </div>
                                <Checkbox
                                    checked=Signal::derive(move || checkbox_on.get())
                                    label="启用无障碍对比度跟随"
                                    on_change=Callback::new(move |v| checkbox_on.set(v))
                                />
                            </div>

                            <div class="l-row l-row--3" style="flex-wrap:wrap">
                                <Badge label="Default" />
                                <Badge label="Accent" variant=BadgeVariant::Accent />
                                <Badge label="Danger" variant=BadgeVariant::Danger />
                            </div>

                            <div class="l-row l-row--3" style="flex-wrap:wrap">
                                {chips
                                    .into_iter()
                                    .map(|label| {
                                        let key = label.to_string();
                                        let key_for_click = key.clone();
                                        view! {
                                            <Chip
                                                label=label
                                                icon=IconName::CHECK
                                                selected=Signal::derive(move || active_chip.get() == key)
                                                on_click=Callback::new(move |_| active_chip.set(key_for_click.clone()))
                                            />
                                        }
                                    })
                                    .collect_view()}
                            </div>

                            <div class="l-row l-row--5" style="align-items:center">
                                <Avatar name="Ada Lovelace" size=AvatarSize::Sm status=AvatarStatus::Online />
                                <Avatar name="Alan Kay" size=AvatarSize::Md status=AvatarStatus::Busy />
                                <Avatar name="Linus Torvalds" size=AvatarSize::Lg status=AvatarStatus::Away square=true />
                            </div>
                        </div>
                    </Card>
                </div>

                <div class="l-stack l-stack--3">
                    <SectionTitle>"折叠面板"</SectionTitle>
                    <Card>
                        <div class="l-pad">
                            <Disclosure
                                title="单一真理源 SVG 图标引擎"
                                hint="Rust glass-core"
                                open=Signal::derive(move || disclosure.get())
                                on_toggle=Callback::new(move |v| disclosure.set(v))
                            >
                                <div class="l-stack l-stack--3" style="padding-top:8px">
                                    <Row label="高光与色散缓存"><Switch checked=true /></Row>
                                    <Row label="低功耗自动降级"><Switch checked=false /></Row>
                                </div>
                            </Disclosure>
                        </div>
                    </Card>
                </div>
            </div>
        </div>
    }
}
