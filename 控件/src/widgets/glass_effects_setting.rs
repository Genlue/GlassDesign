use leptos::prelude::*;

use crate::base::i18n::t;
use crate::base::install::{effects, save_effects_preference, GlassEffects};
use crate::widgets::select::{Select, SelectOption};

/// 玻璃效果三档设置项：完整效果 / 仅模糊 / 性能优先。
///
/// 受控边界在 `localStorage`（键 `glass-design:effects`）：控件自己读、自己写，
/// 宿主只要把它放进「外观」页，不必接信号。选择立即生效，刷新后由
/// [`restore_effects_preference`](crate::base::install::restore_effects_preference) 恢复。
///
/// 下拉用库里的 [`Select`]（自绘浮层、颜色走主题令牌）而不是原生 `<select>`：
/// WebView2 里原生下拉的展开列表由浏览器绘制，深色主题下会画成白色面板，
/// 文字却继承页面的浅色值，几乎白底白字；`<select>` 及祖先链上的
/// `color-scheme: dark` 只管得到触发器，管不到这个弹层。
/// `Select` 的浮层走 `OverlayHost::use_or_provide()`，没套 `AppShell` 的页面也能用。
#[component]
pub fn GlassEffectsSetting() -> impl IntoView {
    let current = RwSignal::new(effects());
    let on_change = Callback::new(move |value: String| {
        // 非法值（理论上不可能）保持原状，不悄悄回退到默认档。
        if let Some(mode) = GlassEffects::from_value(&value) {
            current.set(mode);
            save_effects_preference(mode);
        }
    });

    view! {
        <div class="c-glass-effects-setting">
            <span class="c-glass-effects-setting__label">
                {move || t().glass_effects_label}
            </span>
            <div class="c-glass-effects-setting__control">
                {move || {
                    // Select 的 options / label 是普通值，不是信号：整块放在响应式闭包里，
                    // 切语言时重建一次，三档文案才会跟着 t() 走。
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
    }
}
