// 从旧库 icons.js 生成 控件/src/base/icon.rs。
// 用法：node scripts/gen-icons.mjs <旧库路径>
import { readFileSync, writeFileSync } from 'node:fs';

const src = process.argv[2] ?? '../../Golden Gate HTML Design/scripts/core/icons.js';
const text = readFileSync(src, 'utf8');
const table = text.match(/const PATHS = \{([\s\S]*?)\n\};/);
if (!table) throw new Error('找不到 PATHS 表');

const entries = [];
const re = /'([^']+)':\s*\n?\s*'((?:[^'\\]|\\.)*)'/g;
let m;
while ((m = re.exec(table[1]))) entries.push({ name: m[1], path: m[2] });

if (entries.length !== 97) console.warn(`图标数量 ${entries.length}，预期 97`);

const constName = (name) =>
  name.toUpperCase().replace(/[^A-Z0-9]+/g, '_').replace(/^(\d)/, '_$1');

const seen = new Set();
for (const e of entries) {
  let c = constName(e.name);
  if (seen.has(c)) c += '_2';
  seen.add(c);
  e.constName = c;
}

const consts = entries
  .map((e) => `    pub const ${e.constName}: Self = Self("${e.name}");`)
  .join('\n');

const lookups = entries
  .map((e) => `            "${e.name}" => Self::${e.constName},`)
  .join('\n');

const arms = entries
  .map((e) => `        "${e.name}" => r#"${e.path}"#,`)
  .join('\n');

const out = `// 由 scripts/gen-icons.mjs 生成，请勿手改。
// 来源：Golden Gate HTML Design/scripts/core/icons.js（97 个图标）

use leptos::prelude::*;

#[derive(Clone, Copy, PartialEq, Eq, Debug)]
pub struct IconName(pub(crate) &'static str);

impl IconName {
${consts}
}

impl IconName {
    /// 业务图标：直接给 24 视框的 path/circle/rect 片段（不含 <svg> 外壳）。
    pub const fn custom(markup: &'static str) -> Self {
        Self(markup)
    }

    /// Looks up a built-in icon by its kebab-case key; never accepts custom SVG markup.
    pub fn lookup(key: &str) -> Option<Self> {
        Some(match key {
${lookups}
            _ => return None,
        })
    }

    pub fn path(self) -> &'static str {
        // 自定义图标就是标记本身；内置图标是 key，走下面那张表。
        if self.0.starts_with('<') {
            return self.0;
        }
        match self.0 {
${arms}
            _ => "",
        }
    }
}

pub const ICON_COUNT: usize = ${entries.length};

/// 行内 SVG 图标。24 视框，线宽由 CSS 的 --ic-stroke 控制。
/// 若当前上下文激活了 RuntimeResources 且包含对应自定义图标覆盖，自动优先渲染动态图标。
#[component]
pub fn Icon(
    #[prop(into)] name: IconName,
    #[prop(default = 16)] size: u16,
) -> impl IntoView {
    let runtime = use_context::<crate::base::resources::RuntimeResources>();
    let inner = move || {
        if !name.0.starts_with('<') {
            if let Some(res) = runtime {
                if let Some(custom) = res.resolve_custom_icon(name.0) {
                    let trimmed = custom.trim();
                    if !trimmed.is_empty() {
                        return if trimmed.starts_with('<') {
                            trimmed.to_string()
                        } else {
                            format!(r#"<path d="{trimmed}"/>"#)
                        };
                    }
                }
            }
        }
        name.path().to_string()
    };
    view! {
        <svg
            class="ic"
            width=size
            height=size
            viewBox="0 0 24 24"
            fill="none"
            stroke="currentColor"
            stroke-width="1.8"
            stroke-linecap="round"
            stroke-linejoin="round"
            aria-hidden="true"
            focusable="false"
            inner_html=inner
        ></svg>
    }
}
`;

writeFileSync(new URL('../控件/src/base/icon.rs', import.meta.url), out, 'utf8');
console.log(`icon.rs · ${entries.length} 个图标`);
