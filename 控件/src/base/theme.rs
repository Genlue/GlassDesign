pub use glass_core::theme::ThemeMode;
use leptos::prelude::*;
use wasm_bindgen::JsCast;

/// 全局主题。只写 CSS 变量与根属性，不产生任何样式规则。
#[derive(Clone, Copy, Debug)]
pub struct Theme {
    pub mode: RwSignal<ThemeMode>,
    pub accent: RwSignal<&'static str>,
    pub glass: RwSignal<f32>,
    pub shadow: RwSignal<f32>,
    pub stroke: RwSignal<f32>,
}

impl Theme {
    /// 在应用根节点调用一次；之后用 `use_context::<Theme>()` 取。
    pub fn provide() -> Self {
        let theme = Self {
            mode: RwSignal::new(ThemeMode::System),
            accent: RwSignal::new("#0a84ff"),
            glass: RwSignal::new(1.0),
            shadow: RwSignal::new(1.0),
            stroke: RwSignal::new(glass_core::generated_tokens::METRICS.icon_stroke_width as f32),
        };
        provide_context(theme);
        Effect::new(move |_| theme.apply());

        // 「跟随系统」必须真的跟：`prefers-color-scheme` 变了要重算一次。
        // 只监听是没用的 —— 还要在回调里判断当前 mode，否则用户手动选了
        // 浅色之后，系统一换深色就会被强行拽走。
        if let Some(mq) = web_sys::window()
            .and_then(|w| w.match_media("(prefers-color-scheme: dark)").ok().flatten())
        {
            let cb = wasm_bindgen::closure::Closure::<dyn FnMut()>::new(move || {
                if theme.mode.get_untracked() == ThemeMode::System {
                    theme.apply();
                }
            });
            let _ = mq.add_event_listener_with_callback(
                "change",
                wasm_bindgen::JsCast::unchecked_ref(cb.as_ref()),
            );
            // 根组件不卸载，监听器活到进程结束 —— 这里就是它的归属。
            std::mem::forget(cb);
        }
        theme
    }

    pub fn set_mode(&self, mode: ThemeMode) {
        self.mode.set(mode);
    }

    /// 按「浅色 → 深色 → 跟随系统」轮换主题模式，并返回切换后的模式。
    pub fn cycle_mode(&self) -> ThemeMode {
        let next = self.mode.get_untracked().next();
        self.set_mode(next);
        next
    }

    pub fn set_accent(&self, hex: &'static str) {
        self.accent.set(hex);
    }

    /// 覆盖任意设计令牌（写 <html> 的行内样式）。名字可写 `--r-md` 或 `r-md`。
    /// 注意：这是「模式无关」的覆盖，深浅两套主题共用同一个值。
    ///
    /// 字号、圆角、字体、密度这些没有旋钮的令牌走这里，比在页面里写死像素好：
    /// 值仍然落在令牌上，组件本身不用改。写的是元素行内属性，与 `data-theme` 无关，
    /// 所以切换主题不会把它冲掉。
    pub fn set_token(&self, name: &str, value: &str) {
        let Some(style) = root_style() else {
            return;
        };
        let _ = style.set_property(&token_name(name), value);
    }

    /// 撤掉一次覆盖，回落到 tokens.css 里的值。
    pub fn remove_token(&self, name: &str) {
        let Some(style) = root_style() else {
            return;
        };
        let _ = style.remove_property(&token_name(name));
    }

    fn apply(&self) {
        let Some(doc) = web_sys::window().and_then(|w| w.document()) else {
            return;
        };
        let Some(root) = doc.document_element() else {
            return;
        };
        let resolved = match self.mode.get() {
            ThemeMode::Light => "light",
            ThemeMode::Dark => "dark",
            ThemeMode::System => {
                if prefers_dark() {
                    "dark"
                } else {
                    "light"
                }
            }
        };

        let _ = root.set_attribute("data-theme", resolved);
        let _ = root.set_attribute("data-theme-mode", self.mode.get().as_str());
        let _ = root.set_attribute("data-gd-version", crate::base::install::VERSION);

        let Ok(html) = root.dyn_into::<web_sys::HtmlElement>() else {
            return;
        };
        let style = html.style();
        let _ = style.set_property("--lg", &self.glass.get().to_string());
        let _ = style.set_property("--shadow-k", &self.shadow.get().to_string());
        let _ = style.set_property("--ic-stroke", &self.stroke.get().to_string());
        apply_accent(&style, self.accent.get(), resolved);
    }
}

/// 根节点的行内样式表。读不到 DOM（SSR 或挂载前）就返回 None，调用方静默跳过。
fn root_style() -> Option<web_sys::CssStyleDeclaration> {
    web_sys::window()
        .and_then(|w| w.document())
        .and_then(|d| d.document_element())
        .and_then(|el| el.dyn_into::<web_sys::HtmlElement>().ok())
        .map(|html| html.style())
}

/// 令牌名统一补 `--`：调用方写 `r-md` 或 `--r-md` 都能命中同一个自定义属性。
fn token_name(name: &str) -> String {
    if name.starts_with("--") {
        name.to_string()
    } else {
        format!("--{name}")
    }
}

fn prefers_dark() -> bool {
    web_sys::window()
        .and_then(|w| w.match_media("(prefers-color-scheme: dark)").ok().flatten())
        .map(|mq| mq.matches())
        .unwrap_or(false)
}

fn apply_accent(style: &web_sys::CssStyleDeclaration, hex: &str, resolved: &str) {
    let palette = glass_core::theme::derive_accent_palette(hex, resolved == "dark");
    let _ = style.set_property("--accent", &palette.accent.to_css_rgb());
    let _ = style.set_property("--accent-hover", &palette.accent_hover.to_css_rgb());
    let _ = style.set_property("--accent-soft", &palette.accent_soft.to_css_rgba());
    let _ = style.set_property("--accent-ring", &palette.accent_ring.to_css_rgba());
    let _ = style.set_property(
        "--accent-rgb",
        &format!("{} {} {}", palette.base.r, palette.base.g, palette.base.b),
    );
    let _ = style.set_property("--text-on-accent", &palette.text_on_accent.to_hex());
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn theme_mode_cycles_light_dark_system() {
        assert_eq!(ThemeMode::Light.next(), ThemeMode::Dark);
        assert_eq!(ThemeMode::Dark.next(), ThemeMode::System);
        assert_eq!(ThemeMode::System.next(), ThemeMode::Light);
    }
}
