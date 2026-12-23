#!/usr/bin/env node
/**
 * GlassDesign 静态审美红线门禁（零第三方 npm 依赖，纯 Node 内置模块，跨平台秒跑）。
 *
 * 用法：
 *   node scripts/verify-aesthetic-rules.mjs             # 扫描仓库源码，任一红线命中 exit 1，全过 exit 0
 *   node scripts/verify-aesthetic-rules.mjs --self-test # 用内存合成好/坏样本自检每条规则，坏样本必须被拦截、好样本不误报
 *
 * 覆盖规则（对应 docs/09-AI审美与布局规范.md）：
 *   R1 红绿灯微凹底线（22-traffic-lights.css）：
 *      .c-traffic__light::after 最终生效 box-shadow: none 且背景为 radial-gradient；
 *      .c-traffic__rim 最终 stroke-opacity: 0；.c-traffic 外圈 filter: none。
 *   R2 胶囊轮廓去双轨 / 去离散折线（21-toolbar-capsule.css、69-framework.css）：
 *      禁止胶囊多边形 clip（>12 顶点 polygon 或胶囊 clip-path: polygon(...)）；
 *      胶囊选择器（.c-capsule*、.g-tabbar__pill、.g-tabbar__indicator、
 *      [data-glass-kind="capsule"]）规则内禁止 corner-shape: superellipse(...) 或
 *      corner-shape: var(--corner-shape...)。自动剔除 :not(...) 选择器段避免误伤排除式规则。
 *   R3 壳层结构与全局通透度源码契约：
 *      framework.rs 含 FrameworkBarMinimization、--gd-bottom-bar-space 及底槽 data-minimized；
 *      glass_effects_setting.rs 含 data-gd-transparency-slider 与 transparency；
 *      theme.rs 含 transparency 与 --gd-transparency（注释中的字样不算数）。
 *   R4 单圆纯圆底线（tokens.css、base.css）：
 *      --corner-round 不得指向超椭圆；明确圆形类规则（含 .c-avatar:not(.c-avatar--square)、
 *      [data-glass-circle="true"] 等）不得声明 corner-shape: superellipse。
 *
 * 所有核心检查均为纯函数并导出，模块被 import 时不会自动执行 CLI。
 */

import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath, pathToFileURL } from 'node:url';

const REPO_ROOT = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');

/* ==========================================================================
   基础解析工具（去注释、顶层逗号/分号切分、括号配对、CSS 规则解析）
   ========================================================================== */
export function stripCssComments(css) {
  return String(css ?? '').replace(/\/\*[\s\S]*?\*\//g, '');
}

export function splitTopLevel(input, sep = ',') {
  const s = String(input ?? '');
  const out = [];
  let start = 0;
  let depth = 0;
  let quote = null;
  for (let i = 0; i < s.length; i++) {
    const ch = s[i];
    if (quote) {
      if (ch === '\\') i++;
      else if (ch === quote) quote = null;
      continue;
    }
    if (ch === '"' || ch === "'") {
      quote = ch;
      continue;
    }
    if (ch === '(' || ch === '[') depth++;
    else if (ch === ')' || ch === ']') depth = Math.max(0, depth - 1);
    else if (ch === sep && depth === 0) {
      const piece = s.slice(start, i).trim();
      if (piece) out.push(piece);
      start = i + 1;
    }
  }
  const tail = s.slice(start).trim();
  if (tail) out.push(tail);
  return out;
}

function findMatchingBrace(src, openIdx) {
  let depth = 0;
  let quote = null;
  for (let i = openIdx; i < src.length; i++) {
    const ch = src[i];
    if (quote) {
      if (ch === '\\') i++;
      else if (ch === quote) quote = null;
      continue;
    }
    if (ch === '"' || ch === "'") {
      quote = ch;
      continue;
    }
    if (ch === '{') depth++;
    else if (ch === '}') {
      depth--;
      if (depth === 0) return i;
    }
  }
  return -1;
}

export function parseDeclarations(body) {
  const decls = [];
  for (const item of splitTopLevel(stripCssComments(body), ';')) {
    const colon = item.indexOf(':');
    if (colon <= 0) continue;
    const propRaw = item.slice(0, colon).trim();
    const value = item.slice(colon + 1).trim();
    if (!propRaw || !value) continue;
    decls.push({ prop: propRaw, propLower: propRaw.toLowerCase(), value });
  }
  return decls;
}

/** 解析普通 CSS 样式规则（自动递归 @media/@supports/@layer/@container，跳过 @keyframes 与声明型 @ 规则）。 */
export function parseCssRules(css) {
  const src = stripCssComments(css);
  const rules = [];
  const walk = (chunk) => {
    let i = 0;
    while (i < chunk.length) {
      while (i < chunk.length && /[\s;]/.test(chunk[i])) i++;
      if (i >= chunk.length) break;
      let j = i;
      let quote = null;
      let paren = 0;
      for (; j < chunk.length; j++) {
        const ch = chunk[j];
        if (quote) {
          if (ch === '\\') j++;
          else if (ch === quote) quote = null;
          continue;
        }
        if (ch === '"' || ch === "'") {
          quote = ch;
          continue;
        }
        if (ch === '(') paren++;
        else if (ch === ')') paren = Math.max(0, paren - 1);
        else if (paren === 0 && (ch === '{' || ch === '}' || ch === ';')) break;
      }
      if (j >= chunk.length) break;
      const token = chunk[j];
      if (token === ';') {
        i = j + 1;
        continue;
      }
      if (token === '}') {
        i = j + 1;
        continue;
      }
      const header = chunk.slice(i, j).trim().replace(/\s+/g, ' ');
      const end = findMatchingBrace(chunk, j);
      if (end < 0) break;
      const body = chunk.slice(j + 1, end);
      if (header.startsWith('@')) {
        if (/^@(media|supports|layer|container|scope)\b/i.test(header)) walk(body);
      } else if (header) {
        rules.push({
          selector: header,
          selectors: splitTopLevel(header, ',').map((s) => s.replace(/\s+/g, ' ')),
          declarations: parseDeclarations(body),
        });
      }
      i = end + 1;
    }
  };
  walk(src);
  return rules;
}

/** 合并完全相同目标选择器的声明（按源码顺序后者覆盖前者，剥离 !important）。 */
function effectiveDeclarations(rules, exactSelector) {
  const map = new Map();
  for (const rule of rules) {
    if (!rule.selectors.some((s) => s.trim() === exactSelector)) continue;
    for (const d of rule.declarations) {
      const clean = d.value.replace(/\s*!important\s*$/i, '').trim();
      map.set(d.propLower, clean);
    }
  }
  return map;
}

/** 去掉 :not(...) 整段，防止把“排除胶囊”的后代规则误判为胶囊规则。 */
function stripNotSelectors(selector) {
  let out = '';
  for (let i = 0; i < selector.length; i++) {
    if (selector.slice(i, i + 5).toLowerCase() === ':not(') {
      let depth = 0;
      let j = i + 4;
      for (; j < selector.length; j++) {
        if (selector[j] === '(') depth++;
        else if (selector[j] === ')') {
          depth--;
          if (depth === 0) break;
        }
      }
      i = j;
      continue;
    }
    out += selector[i];
  }
  return out;
}

function extractFunctionCalls(value, fnName) {
  const calls = [];
  const re = new RegExp(`${fnName}\\s*\\(`, 'ig');
  let m;
  while ((m = re.exec(value)) !== null) {
    const open = m.index + m[0].length - 1;
    let depth = 0;
    for (let j = open; j < value.length; j++) {
      if (value[j] === '(') depth++;
      else if (value[j] === ')') {
        depth--;
        if (depth === 0) {
          calls.push(value.slice(open + 1, j));
          re.lastIndex = j + 1;
          break;
        }
      }
    }
  }
  return calls;
}

function makeResult(id, title, failures) {
  return { id, title, ok: failures.length === 0, failures };
}

/** 轻量 Rust 注释剥离：仅移除代码态 // 与 /* 注释，保留字符串字面量（注释里伪造标识符不算通过）。 */
export function stripRustComments(src) {
  const s = String(src ?? '');
  let out = '';
  let quote = null;
  for (let i = 0; i < s.length; i++) {
    const ch = s[i];
    if (quote === '"') {
      out += ch;
      if (ch === '\\') {
        if (i + 1 < s.length) out += s[++i];
      } else if (ch === '"') {
        quote = null;
      }
      continue;
    }
    if (ch === '"') {
      quote = '"';
      out += ch;
      continue;
    }
    if (ch === '/' && s[i + 1] === '/') {
      while (i < s.length && s[i] !== '\n') i++;
      out += '\n';
      continue;
    }
    if (ch === '/' && s[i + 1] === '*') {
      let depth = 1;
      i += 2;
      for (; i < s.length && depth > 0; i++) {
        if (s[i] === '/' && s[i + 1] === '*') {
          depth++;
          i++;
        } else if (s[i] === '*' && s[i + 1] === '/') {
          depth--;
          i++;
        }
      }
      i--;
      out += ' ';
      continue;
    }
    out += ch;
  }
  return out;
}

/* ==========================================================================
   4 类审美红线纯函数检查
   ========================================================================== */
export function checkTrafficLightRule(trafficCss) {
  const rules = parseCssRules(trafficCss);
  const failures = [];
  const after = effectiveDeclarations(rules, '.c-traffic__light::after');
  const rim = effectiveDeclarations(rules, '.c-traffic__rim');
  const group = effectiveDeclarations(rules, '.c-traffic');

  if ((after.get('box-shadow') || '').toLowerCase() !== 'none') {
    failures.push(`.c-traffic__light::after 最终 box-shadow 应为 none，实为 ${after.get('box-shadow') ?? '(未声明)'}`);
  }
  const bgText = `${after.get('background') || ''} ${after.get('background-image') || ''}`;
  if (!/radial-gradient\s*\(/i.test(bgText)) {
    failures.push('.c-traffic__light::after 最终背景缺少 radial-gradient 微凹打光');
  }
  const strokeOpacity = rim.get('stroke-opacity');
  if (strokeOpacity === undefined || !Number.isFinite(Number(strokeOpacity)) || Number(strokeOpacity) !== 0) {
    failures.push(`.c-traffic__rim 最终 stroke-opacity 应为 0，实为 ${strokeOpacity ?? '(未声明)'}`);
  }
  if ((group.get('filter') || '').toLowerCase() !== 'none') {
    failures.push(`.c-traffic 最终 filter 应为 none（禁止外圈阴影环回潮），实为 ${group.get('filter') ?? '(未声明)'}`);
  }
  return makeResult('R1-traffic-lights-concave', '交通灯微凹打光与外圈无黑环/无投影底线', failures);
}

export function checkCapsulePolygonRule(capsuleCss21, frameworkCss69) {
  const failures = [];
  const sources = [
    ['21-toolbar-capsule.css', capsuleCss21],
    ['69-framework.css', frameworkCss69],
  ];
  const isCapsuleSel = (sel) => CAPSULE_SELECTOR_RE.test(stripNotSelectors(sel));

  for (const [file, css] of sources) {
    const rules = parseCssRules(css);
    for (const rule of rules) {
      const capsuleRule = rule.selectors.some(isCapsuleSel);
      for (const d of rule.declarations) {
        if (!/polygon\s*\(/i.test(d.value)) continue;
        const calls = extractFunctionCalls(d.value, 'polygon');
        const pointCounts = calls.map((inner) => splitTopLevel(inner, ',').length);
        const maxPoints = pointCounts.length ? Math.max(...pointCounts) : 0;
        const isClipProp = d.propLower === 'clip-path' || /droplet|capsule.*clip|clip.*capsule/i.test(d.propLower);
        if (isClipProp && maxPoints > 12) {
          failures.push(`${file} 规则 "${rule.selector}" 的 ${d.prop} 使用 ${maxPoints} 顶点 polygon 折线（>12，必须改为精确四弧水滴曲线）`);
        } else if (capsuleRule && d.propLower === 'clip-path') {
          failures.push(`${file} 胶囊规则 "${rule.selector}" 的 clip-path 不得回退为 polygon(...)（使用 --droplet-clip 或圆角胶囊 fallback）`);
        }
      }
    }
  }
  return makeResult('R2a-capsule-no-polygon-clip', '胶囊禁止离散多边形 clip / 32 点折线假曲线', failures);
}

const CAPSULE_SELECTOR_RE = /(?:\.c-capsule(?:--[a-z0-9_-]+)?(?![\w-])|\.g-tabbar__pill(?![\w-])|\.g-tabbar__indicator(?![\w-])|\[data-glass-kind\s*=\s*["']capsule["']\s*\])/i;

export function checkCapsuleCornerShapeRule(capsuleCss21, frameworkCss69) {
  const failures = [];
  const sources = [
    ['21-toolbar-capsule.css', capsuleCss21],
    ['69-framework.css', frameworkCss69],
  ];
  for (const [file, css] of sources) {
    for (const rule of parseCssRules(css)) {
      for (const part of rule.selectors) {
        const cleaned = stripNotSelectors(part).trim();
        if (!CAPSULE_SELECTOR_RE.test(cleaned)) continue;
        for (const d of rule.declarations) {
          if (d.propLower !== 'corner-shape') continue;
          const v = d.value.toLowerCase();
          if (v.includes('superellipse') || /var\(\s*--corner-shape\b/.test(v)) {
            failures.push(`${file} 胶囊选择器 "${part}" 出现双轨 corner-shape: ${d.value}（胶囊必须统一 round / --corner-round，轮廓由水滴 clip-path 决定）`);
          }
        }
      }
    }
  }
  return makeResult('R2b-capsule-no-corner-dual-track', '胶囊禁止 superellipse vs round 双轨 corner-shape 分流', failures);
}

export function checkFrameworkShellRule(frameworkRs) {
  const src = stripRustComments(frameworkRs);
  const failures = [];
  if (!src.includes('FrameworkBarMinimization')) {
    failures.push('framework.rs 缺少壳内建滚动最小化标识 FrameworkBarMinimization');
  }
  if (!src.includes('--gd-bottom-bar-space')) {
    failures.push('framework.rs 缺少底栏高度自动让位变量 --gd-bottom-bar-space');
  }
  const slotIdx = src.indexOf('g-app-bottom-slot');
  let hasSlotMinimized = false;
  let searchFrom = 0;
  while ((searchFrom = src.indexOf('g-app-bottom-slot', searchFrom)) !== -1) {
    const windowText = src.slice(Math.max(0, searchFrom - 300), searchFrom + 700);
    if (/data-minimized\s*[=,]/.test(windowText) || /data-minimized/.test(windowText)) {
      hasSlotMinimized = true;
      break;
    }
    searchFrom += 'g-app-bottom-slot'.length;
  }
  if (slotIdx === -1 || !hasSlotMinimized) {
    failures.push('framework.rs 的 .g-app-bottom-slot 底槽缺少 data-minimized 属性同步');
  }
  return makeResult('R3a-framework-shell-structure', '壳层内建底栏最小化与底距让位源码契约', failures);
}

export function checkTransparencySettingRule(glassEffectsSettingRs) {
  const src = stripRustComments(glassEffectsSettingRs);
  const failures = [];
  if (!src.includes('data-gd-transparency-slider')) {
    failures.push('glass_effects_setting.rs 缺少 data-gd-transparency-slider 滑块属性');
  }
  if (!/\btransparency\b/.test(src)) {
    failures.push('glass_effects_setting.rs 缺少 transparency 状态绑定');
  }
  return makeResult('R3b-transparency-setting-slider', 'GlassEffectsSetting 全局通透度滑块源码契约', failures);
}

export function checkThemeTransparencyRule(themeRs) {
  const src = stripRustComments(themeRs);
  const failures = [];
  if (!/\btransparency\b/.test(src)) {
    failures.push('theme.rs 缺少 Theme.transparency 字段/信号');
  }
  if (!src.includes('--gd-transparency')) {
    failures.push('theme.rs 缺少向 <html> 写入 --gd-transparency 的逻辑');
  }
  return makeResult('R3c-theme-transparency-token', 'Theme 写入全局 --gd-transparency 源码契约', failures);
}

export function checkPureCircleGuardRule(tokensCss, baseCss) {
  const failures = [];
  const rulesTokens = parseCssRules(tokensCss);
  const rulesBase = parseCssRules(baseCss);

  for (const [file, rules] of [['tokens.css', rulesTokens], ['base.css', rulesBase]]) {
    for (const rule of rules) {
      for (const d of rule.declarations) {
        // 自定义属性大小写敏感，使用原始 prop 比较
        if (d.prop === '--corner-round' && /superellipse/i.test(d.value)) {
          failures.push(`${file} 规则 "${rule.selector}" 将 --corner-round 设为超椭圆：${d.value}`);
        }
      }
    }
  }

  const explicitCircleRe = /(?:\.c-avatar(?![\w-])|\.g-glass-surface--circle(?![\w-])|\[data-glass-circle\s*=\s*["']true["']\s*\]|\.c-iconbtn--circle(?![\w-])|\.g-concentric\[data-concentric-circle\s*=\s*["']true["']\s*\])/;
  for (const rule of rulesBase) {
    for (const part of rule.selectors) {
      const cleaned = stripNotSelectors(part).trim();
      if (part.trim() === '.c-avatar--square') continue;
      if (!explicitCircleRe.test(cleaned)) continue;
      for (const d of rule.declarations) {
        if (d.propLower === 'corner-shape' && /superellipse/i.test(d.value)) {
          failures.push(`base.css 圆形保护选择器 "${part}" 使用 superellipse：${d.value}`);
        }
      }
    }
  }

  return makeResult('R4-pure-circle-guard', '单圆纯圆保护底线（--corner-round 与明确圆形类不取超椭圆）', failures);
}

/** 输入仓库文件内容映射，运行全部静态红线（纯函数，返回逐项结果）。 */
export function runAestheticRules(files) {
  return [
    checkTrafficLightRule(files['控件/css/src/components/22-traffic-lights.css']),
    checkCapsulePolygonRule(
      files['控件/css/src/components/21-toolbar-capsule.css'],
      files['控件/css/src/components/69-framework.css'],
    ),
    checkCapsuleCornerShapeRule(
      files['控件/css/src/components/21-toolbar-capsule.css'],
      files['控件/css/src/components/69-framework.css'],
    ),
    checkFrameworkShellRule(files['控件/src/layout/framework.rs']),
    checkTransparencySettingRule(files['控件/src/widgets/glass_effects_setting.rs']),
    checkThemeTransparencyRule(files['控件/src/base/theme.rs']),
    checkPureCircleGuardRule(files['控件/css/src/tokens.css'], files['控件/css/src/base.css']),
  ];
}

const REPO_FILE_PATHS = [
  '控件/css/src/components/22-traffic-lights.css',
  '控件/css/src/components/21-toolbar-capsule.css',
  '控件/css/src/components/69-framework.css',
  '控件/css/src/tokens.css',
  '控件/css/src/base.css',
  '控件/src/layout/framework.rs',
  '控件/src/widgets/glass_effects_setting.rs',
  '控件/src/base/theme.rs',
];

export function readRepoRuleFiles(root = REPO_ROOT) {
  const out = {};
  for (const rel of REPO_FILE_PATHS) {
    out[rel] = fs.readFileSync(path.join(root, rel), 'utf8');
  }
  return out;
}

/* ==========================================================================
   自检：合成好样本必须全过，针对每条规则的坏样本必须全被抓出（不依赖并行改动中的仓库文件）
   ========================================================================== */
function buildSelfTestFixtures() {
  const pts32 = Array.from({ length: 32 }, (_, i) => `${(i * 3.125).toFixed(3)}% ${i % 2 ? '0px' : '100%'}`).join(', ');
  const good = {
    trafficCss: `
      .c-traffic { filter: drop-shadow(0 1px 2px #000); }
      .c-traffic { filter: none; }
      .c-traffic__rim { stroke: red; stroke-opacity: 0; }
      .c-traffic__light::after { inset: 0.75px; box-shadow: inset 0 1px 1px #fff; background: #eee; }
      .c-traffic__light::after {
        inset: 0;
        box-shadow: none;
        background: radial-gradient(circle at 50% 64%, rgba(255,255,255,0.22) 0%, transparent 100%);
      }
    `,
    css21: `
      .c-capsule { border-radius: var(--r-pill); corner-shape: var(--corner-round, round); }
      .c-capsule::before { clip-path: var(--droplet-clip, inset(0 round 17px)); }
      .c-capsule::after { clip-path: var(--droplet-clip, inset(0 round 17px)); }
      .c-capsule--round { corner-shape: round; border-radius: 50%; }
    `,
    css69: `
      .g-glass-surface[data-glass-kind="capsule"] { border-radius: var(--r-pill); corner-shape: round; }
      .g-glass-surface[data-glass-kind="menu"] { corner-shape: var(--corner-shape, superellipse(1.15)); }
      .g-glass-surface.g-tabbar__pill { corner-shape: round; }
      .g-tabbar__indicator { corner-shape: var(--corner-round, round); }
      .g-concentric > *:not(:where(.c-capsule, [data-glass-kind="capsule"])) { corner-shape: var(--corner-shape, superellipse(1.15)); }
    `,
    frameworkRs: `
      pub struct FrameworkBarMinimization;
      fn setup() {
        let style = format!("--gd-bottom-bar-space: {}px", h);
        view! { <div class="g-app-bottom-slot" data-minimized=move || minimized.get()></div> }
      }
    `,
    effectsRs: `
      pub fn GlassEffectsSetting() {
        view! { <div data-gd-transparency-slider="true"><Slider on_input=move |v| theme.set_transparency(v) /></div> }
      }
    `,
    themeRs: `
      pub struct Theme { pub transparency: RwSignal<f32> }
      fn apply(theme: &Theme) { let _ = style.set_property("--gd-transparency", &theme.transparency.get().to_string()); }
    `,
    tokensCss: `:root { --corner-round: round; --corner-shape: superellipse(1.15); --r-pill: 9999px; }`,
    baseCss: `
      @supports (corner-shape: superellipse(1.15)) {
        .c-avatar:not(.c-avatar--square), .g-glass-surface--circle, [data-glass-circle="true"] { corner-shape: var(--corner-round, round); }
        .c-avatar--square { corner-shape: var(--corner-shape, superellipse(1.15)); }
      }
    `,
  };

  const cases = [];
  const addCase = (name, ok) => cases.push({ name, ok: !!ok });

  // R1 好样本 + 坏样本
  addCase('R1 好样本通过', checkTrafficLightRule(good.trafficCss).ok);
  addCase(
    'R1 检出 ::after box-shadow 黑环回潮',
    !checkTrafficLightRule(good.trafficCss.replace('box-shadow: none;', 'box-shadow: inset 0 0 0 2px #000;')).ok,
  );
  addCase(
    'R1 检出 background 非 radial-gradient',
    !checkTrafficLightRule(good.trafficCss.replace(
      'background: radial-gradient(circle at 50% 64%, rgba(255,255,255,0.22) 0%, transparent 100%);',
      'background: linear-gradient(#fff, #eee);',
    )).ok,
  );
  addCase(
    'R1 检出 rim stroke-opacity 回潮与 filter 阴影',
    !checkTrafficLightRule(good.trafficCss.replace('stroke-opacity: 0;', 'stroke-opacity: 0.6;')).ok &&
      !checkTrafficLightRule(good.trafficCss.replace('.c-traffic { filter: none; }', '.c-traffic { filter: drop-shadow(0 0 2px #000); }')).ok,
  );

  // R2 polygon 坏样本
  addCase('R2 多边形/双轨 好样本（含 :not 排除胶囊与矩形 menu superellipse）通过',
    checkCapsulePolygonRule(good.css21, good.css69).ok && checkCapsuleCornerShapeRule(good.css21, good.css69).ok);
  addCase(
    'R2 检出 32 顶点 polygon 水滴变量回潮',
    !checkCapsulePolygonRule(good.css21.replace('inset(0 round 17px)', `polygon(${pts32})`), good.css69).ok,
  );
  addCase(
    'R2 检出胶囊 ::before polygon fallback clip-path',
    !checkCapsulePolygonRule(good.css21.replace('inset(0 round 17px)', 'polygon(0% 0%, 100% 0%, 100% 100%, 0% 100%)'), good.css69).ok,
  );

  // R2 corner-shape 双轨坏样本（不能把非 :not 排除式矩形规则误判）
  addCase(
    'R2 检出胶囊 superellipse 双轨',
    !checkCapsuleCornerShapeRule(good.css21, good.css69.replace(
      '.g-glass-surface[data-glass-kind="capsule"] { border-radius: var(--r-pill); corner-shape: round; }',
      '.g-glass-surface[data-glass-kind="capsule"] { border-radius: var(--r-pill); corner-shape: superellipse(1.15); }',
    )).ok,
  );
  addCase(
    'R2 检出 .g-tabbar__pill corner-shape var(--corner-shape)',
    !checkCapsuleCornerShapeRule(good.css21, good.css69.replace(
      '.g-glass-surface.g-tabbar__pill { corner-shape: round; }',
      '.g-glass-surface.g-tabbar__pill { corner-shape: var(--corner-shape, superellipse(1.15)); }',
    )).ok,
  );

  // R3 Rust 契约坏样本（含“只写在注释里”必须失败）
  addCase('R3 Rust 契约 好样本通过',
    checkFrameworkShellRule(good.frameworkRs).ok &&
      checkTransparencySettingRule(good.effectsRs).ok &&
      checkThemeTransparencyRule(good.themeRs).ok);
  addCase('R3 检出缺 FrameworkBarMinimization（即使注释里有也不放行）',
    !checkFrameworkShellRule(good.frameworkRs.replace('pub struct FrameworkBarMinimization;', '// FrameworkBarMinimization')).ok);
  addCase('R3 检出缺 --gd-bottom-bar-space',
    !checkFrameworkShellRule(good.frameworkRs.replace('--gd-bottom-bar-space', '--bottom-space')).ok);
  addCase('R3 检出 .g-app-bottom-slot 缺 data-minimized',
    !checkFrameworkShellRule(good.frameworkRs.replace(' data-minimized=move || minimized.get()', '')).ok);
  addCase('R3 检出缺 data-gd-transparency-slider',
    !checkTransparencySettingRule(good.effectsRs.replace('data-gd-transparency-slider="true"', 'data-slider="true"')).ok);
  addCase('R3 检出 theme.rs 缺 --gd-transparency（即使注释提到也不放行）',
    !checkThemeTransparencyRule(good.themeRs.replace('--gd-transparency', '--gd-alpha').replace('let _ = style', '// --gd-transparency\n let _ = style')).ok);

  // R4 纯圆保护坏样本
  addCase('R4 纯圆保护 好样本（含 .c-avatar--square 方形豁免）通过', checkPureCircleGuardRule(good.tokensCss, good.baseCss).ok);
  addCase('R4 检出 .c-avatar 非方变体被设为超椭圆',
    !checkPureCircleGuardRule(good.tokensCss, good.baseCss.replace(
      'corner-shape: var(--corner-round, round);',
      'corner-shape: superellipse(1.15);',
    )).ok);
  addCase('R4 检出 --corner-round 令牌被改成超椭圆',
    !checkPureCircleGuardRule(good.tokensCss.replace('--corner-round: round', '--corner-round: superellipse(1.15)'), good.baseCss).ok);

  return cases;
}

function runSelfTest() {
  const cases = buildSelfTestFixtures();
  let failed = 0;
  for (const c of cases) {
    console.log(`${c.ok ? '[PASS]' : '[FAIL]'} [self-test] ${c.name}`);
    if (!c.ok) failed++;
  }
  if (failed > 0) {
    console.error(`[FAIL] verify-aesthetic-rules 自检失败：${failed}/${cases.length} 项未达预期`);
    process.exitCode = 1;
    return;
  }
  console.log(`[OK] verify-aesthetic-rules 自检通过：${cases.length}/${cases.length} 项坏样本拦截与好样本不误报验证全部符合预期`);
}

function main(argv) {
  if (argv.includes('--help') || argv.includes('-h')) {
    console.log('用法：node scripts/verify-aesthetic-rules.mjs [--self-test]');
    return;
  }
  const unknown = argv.filter((a) => a !== '--self-test');
  if (unknown.length > 0) {
    console.error(`[FAIL] 未知参数：${unknown.join(', ')}`);
    process.exitCode = 1;
    return;
  }
  if (argv.includes('--self-test')) {
    runSelfTest();
    return;
  }

  const results = runAestheticRules(readRepoRuleFiles());
  for (const r of results) {
    if (r.ok) {
      console.log(`[PASS] ${r.id} ${r.title}`);
    } else {
      console.log(`[FAIL] ${r.id} ${r.title}（${r.failures.length} 处违规）`);
      for (const f of r.failures.slice(0, 30)) console.log(`       - ${f}`);
      if (r.failures.length > 30) console.log(`       ... 其余 ${r.failures.length - 30} 处省略`);
    }
  }
  const failed = results.filter((r) => !r.ok).length;
  if (failed > 0) {
    console.error(`[FAIL] 静态审美红线门禁未通过：${results.length - failed}/${results.length} 项通过，失败 ${failed} 项`);
    process.exitCode = 1;
  } else {
    console.log(`[OK] 静态审美红线门禁通过：${results.length}/${results.length} 项全部通过`);
  }
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  main(process.argv.slice(2));
}
