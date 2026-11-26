use leptos::prelude::*;

use crate::base::i18n::{fill, t, Strings};
use crate::base::icon::{Icon, IconName};
use crate::base::theme::{Theme, ThemeMode};

fn mode_name(mode: ThemeMode, s: Strings) -> &'static str {
    match mode {
        ThemeMode::Light => s.theme_light,
        ThemeMode::Dark => s.theme_dark,
        ThemeMode::System => s.theme_system,
    }
}

/// 单按钮三态主题切换器：点击按「浅色 → 深色 → 跟随系统」顺序轮换。
///
/// 推荐放在 `<Capsule class="c-capsule--circle">` 内作为顶栏主题胶囊；
/// 也可直接放在页面或工具栏中使用，按钮 DOM 节点在切换期间保持稳定不重建。
#[component]
pub fn ThemeToggle(
    /// 每次轮换后触发的可选回调（传入切换后的新 `ThemeMode`）。
    #[prop(optional)]
    on_change: Option<Callback<ThemeMode>>,
    /// 追加到按钮上的自定义类名。
    #[prop(into, optional)]
    class: String,
) -> impl IntoView {
    let theme = use_context::<Theme>().unwrap_or_else(Theme::provide);
    let cls = if class.is_empty() {
        "c-iconbtn c-theme-toggle".to_string()
    } else {
        format!("c-iconbtn c-theme-toggle {class}")
    };

    let label = move || {
        let s = t();
        let cur = theme.mode.get();
        let next = cur.next();
        fill(
            s.theme_cycle_fmt,
            &[("cur", mode_name(cur, s)), ("next", mode_name(next, s))],
        )
    };

    view! {
        <button
            type="button"
            class=cls
            data-theme-mode=move || theme.mode.get().as_str()
            aria-label=label
            title=label
            on:click=move |_| {
                let next = theme.cycle_mode();
                if let Some(cb) = on_change {
                    cb.run(next);
                }
            }
        >
            {move || match theme.mode.get() {
                ThemeMode::Light => view! { <Icon name=IconName::SUN size=16 /> }.into_any(),
                ThemeMode::Dark => view! { <Icon name=IconName::MOON size=16 /> }.into_any(),
                ThemeMode::System => view! { <Icon name=IconName::MONITOR size=16 /> }.into_any(),
            }}
        </button>
    }
}
