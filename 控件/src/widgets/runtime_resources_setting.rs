//! Built-in Runtime Resources Consent, Rollout Channel & Rollback Settings Control.
//!
//! Drop `<RuntimeResourcesSetting />` into any app's Settings page to let users
//! manage runtime visual resource updates (tokens, themes, optics, icons) with
//! explicit consent, channel selection, manifest URL, update check, status, and rollback.

use leptos::prelude::*;

use crate::base::i18n::Locale;
use crate::base::install::VERSION;
use crate::base::resources::{ResourceConsent, RolloutChannel, RuntimeResources};
use crate::layout::surfaces::{Card, Row};
use crate::widgets::badge::{Badge, BadgeVariant};
use crate::widgets::button::{Button, ButtonVariant};
use crate::widgets::field::Field;
use crate::widgets::select::{Select, SelectOption};

fn consent_from_str(s: &str) -> Option<ResourceConsent> {
    ResourceConsent::from_str(s)
}

/// Ready-to-use Settings card for managing GlassDesign Runtime Resources.
///
/// All labels follow the app's `Locale` context (Chinese / English), and consent/channel/value
/// controls read directly from `RuntimeResources` signals so external changes stay in sync.
#[component]
pub fn RuntimeResourcesSetting(
    /// Optional heading shown above the controls (default is localized).
    #[prop(into, optional)]
    title: String,
) -> impl IntoView {
    let resources = RuntimeResources::use_or_provide();
    let is_en = move || {
        use_context::<RwSignal<Locale, LocalStorage>>()
            .map(|l| l.get() == Locale::En)
            .unwrap_or(false)
    };

    // Local draft for the manifest URL text input; committed via Save button or Enter.
    let draft_url = RwSignal::new(resources.manifest_url().unwrap_or_default());

    // Session trusted-key enrollment form: calls RuntimeResources::add_trusted_ed25519_key so users
    // can verify/apply signed bundles in Gallery without touching Rust code. Keys stay in memory only.
    let draft_key_id = RwSignal::new(String::new());
    let draft_pubkey = RwSignal::new(String::new());
    let local_keys = RwSignal::new(Vec::<String>::new());
    let key_feedback = RwSignal::new(String::new());

    let on_consent_change = Callback::new(move |val: String| {
        if let Some(next) = consent_from_str(&val) {
            resources.set_consent(next);
        }
    });

    let on_channel_change = Callback::new(move |val: String| {
        if let Some(next) = RolloutChannel::from_str(&val) {
            resources.set_channel(next);
        }
    });

    // On invalid URL, `set_manifest_url` keeps the previous URL and sets a status message while
    // leaving the user's draft untouched so they can edit and retry.
    let save_url = Callback::new(move |_: ()| {
        let raw = draft_url.get_untracked();
        resources.set_manifest_url(Some(raw));
    });
    let on_url_enter = Callback::new(move |val: String| {
        resources.set_manifest_url(Some(val));
    });

    let on_check = Callback::new(move |_: ()| resources.check_for_updates());
    let on_apply_pending = Callback::new(move |_: ()| resources.apply_pending_update());
    let on_rollback = Callback::new(move |_: ()| {
        let _ = resources.rollback();
    });
    let on_reset_embedded = Callback::new(move |_: ()| resources.reset_to_embedded());
    let on_add_key = Callback::new(move |_: ()| {
        let raw_id = draft_key_id.get_untracked();
        let kid = raw_id.trim().to_string();
        let pk = draft_pubkey.get_untracked();
        let ok = resources.add_trusted_ed25519_key(kid.clone(), pk.trim());
        let en = use_context::<RwSignal<Locale, LocalStorage>>()
            .map(|l| l.get_untracked() == Locale::En)
            .unwrap_or(false);
        if ok {
            if !local_keys.get_untracked().contains(&kid) {
                local_keys.update(|keys| keys.push(kid));
            }
            draft_pubkey.set(String::new());
            key_feedback.set(if en {
                "Trusted key added. Any persisted bundles were re-verified and restored if valid.".to_string()
            } else {
                "已添加可信公钥；若本地存有已签资源快照，已自动验签恢复。".to_string()
            });
        } else {
            key_feedback.set(if en {
                "Invalid key ID or public key (expected 64 hex chars / 32 bytes Ed25519 key).".to_string()
            } else {
                "公钥格式无效：key_id 不能为空，公钥须为 64 位十六进制（32 字节 Ed25519 公钥）。".to_string()
            });
        }
    });

    view! {
        {move || {
            let en = is_en();
            let heading = if title.is_empty() {
                if en { "Runtime Resources" } else { "视觉资源热更新（Runtime Resources）" }.to_string()
            } else {
                title.clone()
            };
            let builtin_label = if en {
                format!("SDK built-in v{VERSION}")
            } else {
                format!("SDK 内置 v{VERSION}")
            };
            let consent_label = if en { "Update policy" } else { "更新授权策略" }.to_string();
            let channel_label = if en { "Release channel" } else { "发布通道" }.to_string();

            view! {
                <Card>
                    <Row label=heading>
                        {move || {
                            let active = resources.active_version();
                            let prev = resources.previous_version();
                            view! {
                                <div class="l-row l-row--2">
                                    {match active {
                                        Some(ver) => view! {
                                            <Badge label=format!("Runtime v{ver}") variant=BadgeVariant::Accent />
                                        }
                                            .into_any(),
                                        None => view! {
                                            <Badge label=builtin_label.clone() variant=BadgeVariant::Neutral />
                                        }
                                            .into_any(),
                                    }}
                                    {prev.map(|p| view! {
                                        <span class="c-row__hint">
                                            {if en { format!("Previous v{p}") } else { format!("上一版本 v{p}") }}
                                        </span>
                                    })}
                                </div>
                            }
                        }}
                    </Row>
                    <Row label=consent_label.clone()>
                        <Select
                            options=if en {
                                vec![
                                    SelectOption::new("disabled", "Embedded offline only"),
                                    SelectOption::new("notify_only", "Notify me of compatible updates"),
                                    SelectOption::new("auto_apply_compatible", "Auto-apply verified compatible resources"),
                                ]
                            } else {
                                vec![
                                    SelectOption::new("disabled", "仅使用内置离线资源"),
                                    SelectOption::new("notify_only", "发现兼容更新时通知我"),
                                    SelectOption::new("auto_apply_compatible", "自动应用已验签的兼容视觉资源"),
                                ]
                            }
                            value=Signal::derive(move || resources.consent().as_str().to_string())
                            label=consent_label.clone()
                            on_change=on_consent_change
                        />
                    </Row>
                    <Row label=channel_label.clone()>
                        <Select
                            options=vec![
                                SelectOption::new("stable", "Stable（稳定）"),
                                SelectOption::new("beta", "Beta（测试）"),
                                SelectOption::new("canary", "Canary（前沿）"),
                            ]
                            value=Signal::derive(move || resources.channel().as_str().to_string())
                            label=channel_label
                            on_change=on_channel_change
                        />
                    </Row>
                    <Row
                        label=if en { "Manifest URL".to_string() } else { "更新清单地址".to_string() }
                        wide=true
                    >
                        <div class="l-row l-row--2">
                            <Field
                                value=Signal::derive(move || draft_url.get())
                                placeholder=if en { "https://example.com/manifest.json".to_string() } else { "https://example.com/manifest.json".to_string() }
                                label="Manifest URL"
                                on_input=Callback::new(move |v: String| draft_url.set(v))
                                on_enter=on_url_enter
                            />
                            <Button
                                label=if en { "Save" } else { "保存" }.to_string()
                                variant=ButtonVariant::Secondary
                                on_click=save_url
                            />
                        </div>
                    </Row>
                    <Row
                        label=if en { "Update actions".to_string() } else { "更新与回滚".to_string() }
                        wide=true
                    >
                        <div class="l-row l-row--2">
                            <Button
                                label=if en { "Check for updates" } else { "检查更新" }.to_string()
                                variant=ButtonVariant::Primary
                                on_click=on_check
                            />
                            {move || {
                                match resources.pending_version() {
                                    Some(ver) => view! {
                                        <Button
                                            label=if en { format!("Apply v{ver}") } else { format!("下载并应用 v{ver}") }
                                            variant=ButtonVariant::Primary
                                            on_click=on_apply_pending
                                        />
                                    }
                                        .into_any(),
                                    None => ().into_any(),
                                }
                            }}
                            <Button
                                label=if en { "Rollback to previous" } else { "回滚至上一版本" }.to_string()
                                variant=ButtonVariant::Secondary
                                on_click=on_rollback
                            />
                            <Button
                                label=if en { "Use embedded defaults" } else { "恢复内置默认" }.to_string()
                                variant=ButtonVariant::Secondary
                                on_click=on_reset_embedded
                            />
                        </div>
                    </Row>
                    <Row
                        label=if en { "Trusted Ed25519 public keys" } else { "可信签名公钥 (Ed25519)" }
                        wide=true
                    >
                        <div class="l-stack" data-gd-trusted-keys="1">
                            <div class="l-row l-row--2">
                                <Field
                                    value=Signal::derive(move || draft_key_id.get())
                                    placeholder=if en { "key_id (e.g. prod-2026)".to_string() } else { "key_id（例如 prod-2026）".to_string() }
                                    label="Key ID"
                                    on_input=Callback::new(move |v: String| draft_key_id.set(v))
                                />
                                <Button
                                    label=if en { "Add trusted key" } else { "添加可信公钥" }.to_string()
                                    variant=ButtonVariant::Secondary
                                    on_click=on_add_key
                                />
                            </div>
                            <Field
                                value=Signal::derive(move || draft_pubkey.get())
                                placeholder=if en { "64-char hex Ed25519 public key (32 bytes)".to_string() } else { "64 位十六进制 Ed25519 公钥（32 字节）".to_string() }
                                label="Ed25519 public key hex"
                                on_input=Callback::new(move |v: String| draft_pubkey.set(v))
                                on_enter=Callback::new(move |_| on_add_key.run(()))
                            />
                            <Show when=move || !local_keys.get().is_empty()>
                                <div class="l-row l-row--2">
                                    {move || {
                                        local_keys.get().into_iter().map(|k| {
                                            view! { <Badge label=k variant=BadgeVariant::Accent /> }
                                        }).collect_view()
                                    }}
                                </div>
                            </Show>
                            <Show when=move || !key_feedback.get().is_empty()>
                                <span class="c-row__hint">{move || key_feedback.get()}</span>
                            </Show>
                        </div>
                    </Row>
                    <Row
                        label=if en { "Status".to_string() } else { "状态提示".to_string() }
                        wide=true
                    >
                        <span>{move || resources.status_message()}</span>
                    </Row>
                </Card>
            }
        }}
    }
}
