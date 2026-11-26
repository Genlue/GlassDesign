use wasm_bindgen::JsCast;

/// 与 `Cargo.toml` 同步；`install()` 会写到 `<html data-gd-version>`。
pub const VERSION: &str = env!("CARGO_PKG_VERSION");

/// 合并后的样式表，由 `scripts/build-css.mjs` 生成。
///
/// 关掉 `embedded` feature 后这里是**空串**：样式不再进 wasm，
/// 使用方必须自己 `<link rel="stylesheet" href="glass.css">`，否则页面是裸 HTML。
/// 打包脚本要落盘时用 [`styles_css`] 取同一份内容。
#[cfg(feature = "embedded")]
pub const STYLES: &str = include_str!("../../css/glass.css");
#[cfg(not(feature = "embedded"))]
pub const STYLES: &str = "";

/// 静态玻璃定义，由 `scripts/build-glass.mjs` 生成：预计算位移/高光贴图 + 静态 SVG filter。
///
/// 与 [`STYLES`] 一样按 feature 分流：关掉 `embedded` 后是空串，
/// 使用方得自己把 `glass-defs.svg` 插进 `<body>`，否则玻璃退化成纯色。
#[cfg(feature = "embedded")]
pub const GLASS_DEFS: &str = include_str!("../../assets/glass-defs.svg");
#[cfg(not(feature = "embedded"))]
pub const GLASS_DEFS: &str = "";

/// 打包期落盘用。运行期不需要它 —— 常量本身就够。
pub fn styles_css() -> &'static str {
    STYLES
}

/// 打包期落盘用。理由同上。
pub fn glass_defs_svg() -> &'static str {
    GLASS_DEFS
}

/// 注入内容的选择。两个开关独立：只关一个也有意义
/// （例如样式走 `<link>`、玻璃定义仍由 wasm 注入）。
#[derive(Clone, Copy, Debug)]
pub struct InstallConfig {
    pub styles: bool,
    pub glass_defs: bool,
}

/// 默认两个都注入 —— 与 `install()` 的老行为一致。
impl Default for InstallConfig {
    fn default() -> Self {
        Self {
            styles: true,
            glass_defs: true,
        }
    }
}

#[derive(Clone, Copy, Debug, Default)]
pub struct InstallReport {
    pub styles: bool,
    pub glass_defs: bool,
    pub version: &'static str,
}

/// 注入样式与静态玻璃定义。幂等；可重复调用。
///
/// 没有 JavaScript、canvas、WebGL：`<style>` 是 CSS，`<svg>` 是构建期生成的静态 filter。
/// 不创建窗口、不读文件、不发网络请求。
pub fn install() -> InstallReport {
    install_with(InstallConfig::default())
}

/// 按 [`InstallConfig`] 注入。关掉的项连判断都不做，也不动 DOM。
///
/// 幂等与判重逻辑与 `install()` 完全同一份：按 `id` 找，找到就不再插。
pub fn install_with(cfg: InstallConfig) -> InstallReport {
    let mut report = InstallReport {
        version: VERSION,
        ..Default::default()
    };

    let Some(doc) = web_sys::window().and_then(|w| w.document()) else {
        return report;
    };

    if let Some(root) = doc.document_element() {
        let _ = root.set_attribute("data-gd-version", VERSION);
    }

    crate::base::scroll_guard::install(&doc);

    if cfg.styles && doc.get_element_by_id("gd-styles").is_none() && !STYLES.is_empty() {
        if let Ok(style) = doc.create_element("style") {
            style.set_id("gd-styles");
            style.set_text_content(Some(STYLES));
            if let Some(head) = doc.head() {
                let _ = head.append_child(&style);
                report.styles = true;
            }
        }
    }

    if cfg.glass_defs && doc.get_element_by_id("gd-glass-defs").is_none() && !GLASS_DEFS.is_empty() {
        if let Ok(host) = doc.create_element("div") {
            host.set_id("gd-glass-defs");
            let _ = host.set_attribute(
                "style",
                "position:absolute;width:0;height:0;overflow:hidden;pointer-events:none",
            );
            let _ = host.set_attribute("aria-hidden", "true");
            host.set_inner_html(GLASS_DEFS);
            if let Some(body) = doc.body() {
                let _ = body.unchecked_into::<web_sys::Node>().append_child(&host);
                report.glass_defs = true;
            }
        }
    }

    report
}

/* ==========================================================================
   玻璃效果档位：低配设备的三档性能开关
   ========================================================================== */

/// 文档级的玻璃渲染档位。
///
/// 三档对应三条渲染路径，切换只写 `<html data-gd-effects>`，**不重建任何组件**
/// 也**不改变**焦点、键盘与动画语义：
///
/// - [`Auto`](Self::Auto)：默认。引擎支持时，固定档走静态 SVG 折射（位移 + 色散）。
/// - [`Blur`](Self::Blur)：不再引用静态 SVG，只保留 CSS 背景模糊与涂层。
/// - [`Solid`](Self::Solid)：关掉库内所有后景滤镜与顶部雾帘，改用不透明面。
///
/// 选中的档位之上还有三层兜底：系统「减少透明度」、引擎不支持 `backdrop-filter`、
/// 局部的 `data-gd-solid`。它们只会让效果更弱，不会更强。
#[derive(Clone, Copy, Debug, Default, Eq, PartialEq)]
pub enum GlassEffects {
    #[default]
    Auto,
    Blur,
    Solid,
}

impl GlassEffects {
    /// 设置项与 localStorage 用的稳定值。**改名等于让所有人已保存的偏好失效**。
    pub const fn as_str(self) -> &'static str {
        match self {
            Self::Auto => "auto",
            Self::Blur => "blur",
            Self::Solid => "solid",
        }
    }

    /// 解析稳定值。非法值返回 `None` —— 调用方应保持原状，而不是悄悄回退到默认。
    pub fn from_value(value: &str) -> Option<Self> {
        match value {
            "auto" => Some(Self::Auto),
            "blur" => Some(Self::Blur),
            "solid" => Some(Self::Solid),
            _ => None,
        }
    }
}

/// 档位写在文档根上，CSS 只认这个属性（`effects.css` 与 63-glass-svg 的门控都读它）。
const EFFECTS_ATTRIBUTE: &str = "data-gd-effects";

/// 用户选择的存储键。按来源隔离：同机不同端口 / 不同包各自记各自的档位。
const EFFECTS_STORAGE_KEY: &str = "glass-design:effects";

/// 读当前档位。**只反映属性**，不把系统或浏览器的兜底算进来 ——
/// 设置项要显示用户选的那一档，而不是引擎实际走的那一档。
pub fn effects() -> GlassEffects {
    document_root()
        .and_then(|root| root.get_attribute(EFFECTS_ATTRIBUTE))
        .as_deref()
        .and_then(GlassEffects::from_value)
        .unwrap_or_default()
}

/// 切档但**不记忆**：临时降级（进入重动画页面、截图、演示）用它。
///
/// 选 `Auto` 等于删掉属性，交回默认路径。
pub fn set_effects(effects: GlassEffects) {
    if let Some(root) = document_root() {
        if effects == GlassEffects::Auto {
            let _ = root.remove_attribute(EFFECTS_ATTRIBUTE);
        } else {
            let _ = root.set_attribute(EFFECTS_ATTRIBUTE, effects.as_str());
        }
    }
}

/// 切档并写 localStorage。设置项走这条：立即生效，刷新后保留。
///
/// 存储被禁用（隐私模式、配额满）时只影响「记住」，本次切换照样生效。
pub fn save_effects_preference(effects: GlassEffects) {
    set_effects(effects);
    if let Some(storage) = effects_storage() {
        let _ = storage.set_item(EFFECTS_STORAGE_KEY, effects.as_str());
    }
}

/// 在挂载前恢复上次选择。缺省或非法值**不动当前属性**。
///
/// [`bootstrap`](crate::bootstrap)、[`bootstrap_with`](crate::bootstrap_with) 与
/// [`GlassApp`](crate::GlassApp) 已经调用；手写挂载链的项目要自己调一次，
/// 否则刷新后回到 `Auto`。
pub fn restore_effects_preference() {
    let saved =
        effects_storage().and_then(|storage| storage.get_item(EFFECTS_STORAGE_KEY).ok().flatten());
    if let Some(mode) = saved.as_deref().and_then(GlassEffects::from_value) {
        set_effects(mode);
    }
}

fn document_root() -> Option<web_sys::Element> {
    web_sys::window()?.document()?.document_element()
}

fn effects_storage() -> Option<web_sys::Storage> {
    web_sys::window()?.local_storage().ok().flatten()
}

#[cfg(test)]
mod tests {
    use super::GlassEffects;

    #[test]
    fn effects_values_are_stable() {
        // 这三个值是设置项与 localStorage 的契约，改名等于让所有已保存的偏好失效。
        for mode in [GlassEffects::Auto, GlassEffects::Blur, GlassEffects::Solid] {
            assert_eq!(GlassEffects::from_value(mode.as_str()), Some(mode));
        }
        // 非法值不猜：调用方保持原状，而不是悄悄回退到默认档。
        assert_eq!(GlassEffects::from_value("solid2"), None);
        assert_eq!(GlassEffects::from_value(""), None);
    }
}
