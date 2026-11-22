use leptos::prelude::*;

use crate::base::i18n::t;
use crate::base::install::{effects, save_effects_preference, GlassEffects};

/// 玻璃效果三档设置项：完整效果 / 仅模糊 / 性能优先。
///
/// 受控边界在 `localStorage`（键 `glass-design:effects`）：控件自己读、自己写，
/// 宿主只要把它放进「外观」页，不必接信号。选择立即生效，刷新后由
/// [`restore_effects_preference`](crate::base::install::restore_effects_preference) 恢复。
///
/// 用原生 `<select>` 而不是库里的 `Select`：这一项要能在**任何**位置渲染，
/// 不该依赖浮层栈；原生控件同时白送系统级的键盘与读屏语义。
#[component]
pub fn GlassEffectsSetting() -> impl IntoView {
    let current = RwSignal::new(effects());

    view! {
        <label class="c-glass-effects-setting">
            <span class="c-glass-effects-setting__label">
                {move || t().glass_effects_label}
            </span>
            <select
                class="c-glass-effects-setting__select"
                aria-label=move || t().glass_effects_label
                prop:value=move || current.get().as_str()
                on:change=move |ev| {
                    // 非法值（理论上不可能）保持原状，不悄悄回退到默认档。
                    if let Some(mode) = GlassEffects::from_value(&event_target_value(&ev)) {
                        current.set(mode);
                        save_effects_preference(mode);
                    }
                }
            >
                <option value="auto">{move || t().glass_effects_auto}</option>
                <option value="blur">{move || t().glass_effects_blur}</option>
                <option value="solid">{move || t().glass_effects_solid}</option>
            </select>
        </label>
    }
}
