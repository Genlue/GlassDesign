use leptos::prelude::*;
use wasm_bindgen::JsCast;

use crate::base::i18n::t;
use crate::base::install::{effects, save_effects_preference, GlassEffects};
use crate::base::theme::Theme;
use crate::widgets::select::{Select, SelectOption};

/// 玻璃效果设置项：三档玻璃效果 Select + 唯一一个全局「通透度」滑块。
///
/// 玻璃效果档受控边界在 `localStorage`（键 `glass-design:effects`）；
/// 通透度与全局 [`Theme`] context 共享同一个 `RwSignal<f32>`（默认 0.55），写入
/// `<html>` 行内 `--gd-transparency` 并持久化到 `glass-design:transparency`。
#[component]
pub fn GlassEffectsSetting() -> impl IntoView {
    let current = RwSignal::new(effects());
    let on_change = Callback::new(move |value: String| {
        if let Some(mode) = GlassEffects::from_value(&value) {
            current.set(mode);
            save_effects_preference(mode);
        }
    });
    let theme = use_context::<Theme>().unwrap_or_else(Theme::provide);

    view! {
        <div class="c-glass-effects-setting">
            <div class="c-glass-effects-setting__row">
                <span class="c-glass-effects-setting__label">
                    {move || t().glass_effects_label}
                </span>
                <div class="c-glass-effects-setting__control">
                    {move || {
                        let s = t();
                        view! {
                            <Select
                                options=vec![
                                    SelectOption::new("auto", s.glass_effects_auto),
                                    SelectOption::new("blur", s.glass_effects_blur),
                                    SelectOption::new("solid", s.glass_effects_solid),
                                ]
                                value=Signal::derive(move || current.get().as_str().to_string())
                                label=s.glass_effects_label
                                on_change=on_change
                            />
                        }
                    }}
                </div>
            </div>

            {move || {
                let s = t();
                let label = s.glass_transparency_label;
                let tinted = s.glass_transparency_tinted;
                let clear = s.glass_transparency_clear;
                view! {
                    <div class="c-glass-effects-setting__transparency">
                        <div class="c-glass-effects-setting__transparency-head">
                            <span class="c-glass-effects-setting__label">{label}</span>
                            <span class="c-glass-effects-setting__transparency-value">
                                {move || format!("{:.0}%", theme.get_transparency() * 100.0)}
                            </span>
                        </div>
                        <input
                            type="range"
                            class="c-glass-effects-setting__range"
                            data-gd-transparency-slider="true"
                            aria-label=label
                            min="0"
                            max="1"
                            step="0.01"
                            prop:value=move || format!("{:.3}", theme.transparency.get())
                            on:input=move |ev| {
                                if let Some(input) = ev
                                    .target()
                                    .and_then(|t| t.dyn_into::<web_sys::HtmlInputElement>().ok())
                                {
                                    if let Ok(v) = input.value().parse::<f32>() {
                                        theme.set_transparency(v);
                                    }
                                }
                            }
                        />
                        <div class="c-glass-effects-setting__transparency-ends" aria-hidden="true">
                            <span>{tinted}</span>
                            <span>{clear}</span>
                        </div>
                    </div>
                }
            }}
        </div>
    }
}
