pub use glass_core::theme::ThemeMode;
use leptos::prelude::*;
use wasm_bindgen::JsCast;

/// 全局主题。只写 CSS 变量与根属性，不产生任何样式规则。
#[derive(Clone, Copy, Debug)]
pub struct Theme {
    pub mode: RwSignal<ThemeMode>,
    pub accent: RwSignal<&'static str>,
    pub glass: RwSignal<f32>,
    /// 全局通透度 t ∈ [0,1]（0 = 完全着色，1 = 超通透），默认 0.55。
    /// 写入 `<html>` 行内 `--gd-transparency` 并持久化到 `glass-design:transparency`。
    pub transparency: RwSignal<f32>,
    pub shadow: RwSignal<f32>,
    pub stroke: RwSignal<f32>,
    /// Runtime bundle accent base hex. When `Some` (and valid hex), derives inline accent
    /// variables; `None` falls back to the user base `accent` for non-CSS-owned variables.
    runtime_accent: RwSignal<Option<String>>,
    /// Accent CSS custom properties explicitly owned by the active runtime stylesheet
    /// (`<style id="gd-runtime-resources">` / overrides). These are REMOVED from `<html>` inline
    /// style so light/dark `:root` CSS rules apply cleanly instead of being masked inline.
    runtime_accent_css_vars: RwSignal<Vec<&'static str>>,
}

/// Accent custom properties that `Theme` may derive inline and that runtime bundles can own via CSS.
pub(crate) const ACCENT_CSS_VARS: [&str; 6] = [
    "--accent",
    "--accent-hover",
    "--accent-soft",
    "--accent-ring",
    "--accent-rgb",
    "--text-on-accent",
];

fn valid_hex_text(raw: Option<&str>) -> Option<String> {
    raw.map(str::trim)
        .filter(|s| !s.is_empty() && glass_core::theme::parse_hex(s).is_some())
        .map(str::to_string)
}

/// Pure inline-accent plan: for each accent custom property returns `Some(value)` to write inline
/// or `None` to remove from inline style (releasing it to runtime/stylesheet CSS rules).
///
/// - Variables listed in `css_owned_vars` are always removed (`None`) so light/dark CSS wins.
/// - Remaining variables derive from valid `runtime_hex`, else valid `user_base_hex` — never from
///   an invalid hex string (which would otherwise fall back to default blue `#0a84ff`).
pub(crate) fn accent_inline_assignments(
    runtime_hex: Option<&str>,
    user_base_hex: &str,
    css_owned_vars: &[&str],
    is_dark: bool,
) -> Vec<(&'static str, Option<String>)> {
    let derive_hex = valid_hex_text(runtime_hex)
        .or_else(|| valid_hex_text(Some(user_base_hex)))
        .unwrap_or_else(|| "#0a84ff".to_string());
    let palette = glass_core::theme::derive_accent_palette(&derive_hex, is_dark);
    ACCENT_CSS_VARS
        .iter()
        .map(|&var| {
            if css_owned_vars.contains(&var) {
                return (var, None);
            }
            let value = match var {
                "--accent" => palette.accent.to_css_rgb(),
                "--accent-hover" => palette.accent_hover.to_css_rgb(),
                "--accent-soft" => palette.accent_soft.to_css_rgba(),
                "--accent-ring" => palette.accent_ring.to_css_rgba(),
                "--accent-rgb" => {
                    format!("{} {} {}", palette.base.r, palette.base.g, palette.base.b)
                }
                "--text-on-accent" => palette.text_on_accent.to_hex(),
                _ => unreachable!(),
            };
            (var, Some(value))
        })
        .collect()
}

pub const DEFAULT_TRANSPARENCY: f32 = 0.55;
pub const TRANSPARENCY_STORAGE_KEY: &str = "glass-design:transparency";

fn read_stored_transparency() -> Option<f32> {
    web_sys::window()?
        .local_storage()
        .ok()??
        .get_item(TRANSPARENCY_STORAGE_KEY)
        .ok()??
        .trim()
        .parse::<f32>()
        .ok()
        .filter(|v| v.is_finite())
        .map(|v| v.clamp(0.0, 1.0))
}

fn persist_transparency(value: f32) {
    if let Some(storage) = web_sys::window().and_then(|w| w.local_storage().ok().flatten()) {
        let _ = storage.set_item(TRANSPARENCY_STORAGE_KEY, &format!("{value:.4}"));
    }
}

fn write_root_transparency(value: f32) {
    if let Some(style) = root_style() {
        let _ = style.set_property("--gd-transparency", &format!("{value:.4}"));
    }
}

/// 供 `restore_effects_preference()` 与启动链调用：恢复持久化的通透度（或默认 0.55）到 `<html>`。
pub(crate) fn restore_transparency_root() -> f32 {
    let value = read_stored_transparency().unwrap_or(DEFAULT_TRANSPARENCY);
    write_root_transparency(value);
    value
}

impl Theme {
    /// 在应用根节点调用一次；之后用 `use_context::<Theme>()` 取。
    pub fn provide() -> Self {
        let initial_t = read_stored_transparency().unwrap_or_else(|| {
            root_style()
                .and_then(|s| s.get_property_value("--gd-transparency").ok())
                .and_then(|raw| raw.trim().parse::<f32>().ok())
                .filter(|v| v.is_finite())
                .map(|v| v.clamp(0.0, 1.0))
                .unwrap_or(DEFAULT_TRANSPARENCY)
        });
        let theme = Self {
            mode: RwSignal::new(ThemeMode::System),
            accent: RwSignal::new("#0a84ff"),
            glass: RwSignal::new(1.0),
            transparency: RwSignal::new(initial_t),
            shadow: RwSignal::new(1.0),
            stroke: RwSignal::new(glass_core::generated_tokens::METRICS.icon_stroke_width as f32),
            runtime_accent: RwSignal::new(None),
            runtime_accent_css_vars: RwSignal::new(Vec::new()),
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

    /// 设置全局通透度（自动夹取 0..1），立即同步 `<html> --gd-transparency` 并持久化。
    pub fn set_transparency(&self, value: f32) {
        if !value.is_finite() {
            return;
        }
        let v = value.clamp(0.0, 1.0);
        if self.transparency.get_untracked() != v {
            self.transparency.set(v);
        }
        write_root_transparency(v);
        persist_transparency(v);
    }

    /// 响应式读取当前全局通透度（在 view / Effect 闭包内调用会追踪依赖）。
    pub fn get_transparency(&self) -> f32 {
        self.transparency.get()
    }

    /// 按「浅色 → 深色 → 跟随系统」轮换主题模式，并返回切换后的模式。
    pub fn cycle_mode(&self) -> ThemeMode {
        let next = self.mode.get_untracked().next();
        self.set_mode(next);
        next
    }

    /// 设置用户偏好的基础强调色（`&'static str`，用户偏好信号）。
    ///
    /// 若当前存在激活的 runtime accent（由 Runtime Resources bundle 设定），
    /// 界面继续展示 runtime accent；当资源回滚、重置或禁用时，会自动回落到此处最新设定的用户偏好色。
    pub fn set_accent(&self, hex: &'static str) {
        self.accent.set(hex);
    }

    /// 设置或清除运行时强调色覆写（`Some(hex)` 生效，`None` 恢复用户基础 `accent`）。
    ///
    /// 仅合法 hex 会作为派生基底；非法字符串直接视为 `None`。等价于
    /// `apply_runtime_accent_layer(hex, &[])`。
    pub fn set_runtime_accent(&self, hex: Option<&str>) {
        self.apply_runtime_accent_layer(hex, &[]);
    }

    /// 运行时强调色分层接口：CSS 样式表已显式覆写的 accent 变量（`css_owned_vars`）一律从
    /// `<html>` 行内移除（`remove_property`），交回 `:root` / `:root[data-theme="dark"]` CSS 规则；
    /// 其余变量由合法 `base_hex`（或用户基础 accent）派生写入。切换深浅色主题也遵循同一规则。
    pub(crate) fn apply_runtime_accent_layer(&self, base_hex: Option<&str>, css_owned_vars: &[&str]) {
        let next = valid_hex_text(base_hex);
        let next_vars: Vec<&'static str> = ACCENT_CSS_VARS
            .iter()
            .copied()
            .filter(|v| css_owned_vars.contains(v))
            .collect();
        if self.runtime_accent.get_untracked() != next {
            self.runtime_accent.set(next);
        }
        if self.runtime_accent_css_vars.get_untracked() != next_vars {
            self.runtime_accent_css_vars.set(next_vars);
        }
        // Sync DOM immediately (idempotent, also reactive via `mode`/`accent`/`glass` etc.).
        self.apply_untracked();
    }

    /// Current runtime accent override, if any (non-reactive).
    pub fn runtime_accent_untracked(&self) -> Option<String> {
        self.runtime_accent.get_untracked()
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
        let t = self.transparency.get();
        let _ = style.set_property("--gd-transparency", &format!("{t:.4}"));
        persist_transparency(t);
        let _ = style.set_property("--lg", &self.glass.get().to_string());
        let _ = style.set_property("--shadow-k", &self.shadow.get().to_string());
        let _ = style.set_property("--ic-stroke", &self.stroke.get().to_string());
        let runtime = self.runtime_accent.get();
        let base = self.accent.get();
        let css_vars = self.runtime_accent_css_vars.get();
        apply_accent_assignments(
            &style,
            accent_inline_assignments(runtime.as_deref(), base, &css_vars, resolved == "dark"),
        );
    }

    fn apply_untracked(&self) {
        let Some(doc) = web_sys::window().and_then(|w| w.document()) else {
            return;
        };
        let Some(root) = doc.document_element() else {
            return;
        };
        let resolved = match self.mode.get_untracked() {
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
        if let Ok(html) = root.dyn_into::<web_sys::HtmlElement>() {
            let style = html.style();
            let _ = style.set_property("--gd-transparency", &format!("{:.4}", self.transparency.get_untracked()));
            let runtime = self.runtime_accent.get_untracked();
            let base = self.accent.get_untracked();
            let css_vars = self.runtime_accent_css_vars.get_untracked();
            apply_accent_assignments(
                &style,
                accent_inline_assignments(runtime.as_deref(), base, &css_vars, resolved == "dark"),
            );
        }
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

fn apply_accent_assignments(
    style: &web_sys::CssStyleDeclaration,
    assignments: Vec<(&'static str, Option<String>)>,
) {
    for (var, value) in assignments {
        match value {
            Some(v) => {
                let _ = style.set_property(var, &v);
            }
            None => {
                let _ = style.remove_property(var);
            }
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn find_var<'a>(
        list: &'a [(&'static str, Option<String>)],
        name: &str,
    ) -> &'a Option<String> {
        &list.iter().find(|(k, _)| *k == name).unwrap().1
    }

    #[test]
    fn theme_mode_cycles_light_dark_system() {
        assert_eq!(ThemeMode::Light.next(), ThemeMode::Dark);
        assert_eq!(ThemeMode::Dark.next(), ThemeMode::System);
        assert_eq!(ThemeMode::System.next(), ThemeMode::Light);
    }

    #[test]
    fn runtime_accent_overrides_and_restores_user_base() {
        let plan = accent_inline_assignments(Some("#ff9500"), "#0a84ff", &[], false);
        let orange = glass_core::theme::derive_accent_palette("#ff9500", false);
        assert_eq!(
            find_var(&plan, "--accent").as_deref(),
            Some(orange.accent.to_css_rgb().as_str())
        );
        // Derived palettes differ fully (hover/soft/ring/rgb/text-on-accent), not just --accent.
        let light = glass_core::theme::derive_accent_palette("#ff9500", false);
        let dark = glass_core::theme::derive_accent_palette("#ff9500", true);
        assert_ne!(
            light.accent_hover.to_css_rgb(),
            dark.accent_hover.to_css_rgb()
        );
        assert_ne!(
            light.accent_soft.to_css_rgba(),
            dark.accent_soft.to_css_rgba()
        );
        // None restores user base accent derivation.
        let restored = accent_inline_assignments(None, "#ff2d55", &[], false);
        let expected = glass_core::theme::derive_accent_palette("#ff2d55", false);
        assert_eq!(
            find_var(&restored, "--accent").as_deref(),
            Some(expected.accent.to_css_rgb().as_str())
        );
    }

    #[test]
    fn css_owned_accent_vars_released_inline_so_dark_css_wins() {
        // Golden scenario: accent_default=#0a84ff + dark override accent=#409cff.
        let css_owned = ["--accent", "--accent-rgb"];
        for is_dark in [false, true] {
            let plan = accent_inline_assignments(
                Some("#0a84ff"),
                "#0a84ff",
                &css_owned,
                is_dark,
            );
            assert_eq!(find_var(&plan, "--accent"), &None, "is_dark={is_dark}");
            assert_eq!(find_var(&plan, "--accent-rgb"), &None);
            // Non-overridden derived vars still written inline.
            assert!(find_var(&plan, "--accent-hover").is_some());
            assert!(find_var(&plan, "--accent-soft").is_some());
            assert!(find_var(&plan, "--accent-ring").is_some());
            assert!(find_var(&plan, "--text-on-accent").is_some());
        }
        // Only --accent CSS-owned: hover remains inline, --accent released.
        let only_accent = accent_inline_assignments(Some("#0a84ff"), "#0a84ff", &["--accent"], true);
        assert_eq!(find_var(&only_accent, "--accent"), &None);
        assert!(find_var(&only_accent, "--accent-hover").is_some());
    }

    #[test]
    fn invalid_runtime_hex_never_writes_default_blue() {
        let expected = glass_core::theme::derive_accent_palette("#ff2d55", false);
        let default_blue = glass_core::theme::derive_accent_palette("#0a84ff", false);
        for bad in [Some("foo"), Some("  "), Some("red"), None] {
            let plan = accent_inline_assignments(bad, "#ff2d55", &[], false);
            assert_eq!(
                find_var(&plan, "--accent-hover").as_deref(),
                Some(expected.accent_hover.to_css_rgb().as_str())
            );
            assert_ne!(
                find_var(&plan, "--accent-hover").as_deref(),
                Some(default_blue.accent_hover.to_css_rgb().as_str())
            );
        }
    }
}
