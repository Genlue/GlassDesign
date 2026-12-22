//! Built-in Runtime Resources Consent, Rollout Channel & Rollback Settings Control.
//!
//! Drop `<RuntimeResourcesSetting />` into any app's Settings page to let users
//! manage runtime visual resource updates (tokens, themes, optics, icons) with
//! explicit consent, channel selection, status badge, and one-click rollback.

use leptos::prelude::*;

use crate::base::install::VERSION;
use crate::base::resources::{ResourceConsent, RolloutChannel, RuntimeResources};
use crate::layout::surfaces::{Card, Row};
use crate::widgets::badge::{Badge, BadgeVariant};
use crate::widgets::button::{Button, ButtonVariant};
use crate::widgets::select::{Select, SelectOption};

fn consent_to_str(c: ResourceConsent) -> &'static str {
    match c {
        ResourceConsent::Disabled => "disabled",
        ResourceConsent::NotifyOnly => "notify_only",
        ResourceConsent::AutoApplyCompatible => "auto_apply",
    }
}

fn consent_from_str(s: &str) -> Option<ResourceConsent> {
    match s {
        "disabled" => Some(ResourceConsent::Disabled),
        "notify_only" => Some(ResourceConsent::NotifyOnly),
        "auto_apply" => Some(ResourceConsent::AutoApplyCompatible),
        _ => None,
    }
}

/// Ready-to-use Settings card for managing GlassDesign Runtime Resources.
#[component]
pub fn RuntimeResourcesSetting(
    /// Optional heading shown above the controls.
    #[prop(into, optional)]
    title: String,
) -> impl IntoView {
    let resources = RuntimeResources::use_or_provide();
    let consent = RwSignal::new(ResourceConsent::Disabled);
    let channel = RwSignal::new(RolloutChannel::Stable);

    let on_consent_change = Callback::new(move |val: String| {
        if let Some(next) = consent_from_str(&val) {
            consent.set(next);
            resources.set_consent(next);
        }
    });

    let on_channel_change = Callback::new(move |val: String| {
        if let Some(next) = RolloutChannel::from_str(&val) {
            channel.set(next);
            resources.set_channel(next);
        }
    });

    let on_rollback = Callback::new(move |_: ()| {
        let _ = resources.rollback();
    });

    let heading = if title.is_empty() {
        "视觉资源热更新（Runtime Resources）".to_string()
    } else {
        title
    };

    view! {
        <Card>
            <Row label=heading>
                {move || {
                    let active = resources.active_version();
                    if let Some(ver) = active {
                        view! {
                            <div class="l-cluster" style="gap: var(--s-2); align-items: center;">
                                <Badge label=format!("Runtime v{ver}") variant=BadgeVariant::Accent />
                                <Button
                                    label="回滚至内置默认"
                                    variant=ButtonVariant::Secondary
                                    on_click=on_rollback
                                />
                            </div>
                        }
                            .into_any()
                    } else {
                        view! {
                            <Badge label=format!("SDK 内置 v{VERSION}") variant=BadgeVariant::Neutral />
                        }
                            .into_any()
                    }
                }}
            </Row>
            <Row label="更新授权策略">
                <Select
                    options=vec![
                        SelectOption::new("disabled", "仅使用内置离线资源"),
                        SelectOption::new("notify_only", "发现兼容更新时通知我"),
                        SelectOption::new("auto_apply", "自动应用已验签的兼容视觉资源"),
                    ]
                    value=Signal::derive(move || consent_to_str(consent.get()).to_string())
                    label="更新授权策略"
                    on_change=on_consent_change
                />
            </Row>
            <Row label="发布通道">
                <Select
                    options=vec![
                        SelectOption::new("stable", "Stable（稳定）"),
                        SelectOption::new("beta", "Beta（测试）"),
                        SelectOption::new("canary", "Canary（前沿）"),
                    ]
                    value=Signal::derive(move || channel.get().as_str().to_string())
                    label="发布通道"
                    on_change=on_channel_change
                />
            </Row>
        </Card>
    }
}
