#!/usr/bin/env node
/**
 * GlassDesign Web 视觉 / 交互 / 无障碍（对比度）一体门禁。
 *
 * 零第三方 npm 依赖：仅使用 Node 内置模块 + scripts/visual-regression.mjs 的 PNG 解码/像素 diff。
 * 流程：
 *   1. cargo build -p glass-design-gallery --target wasm32-unknown-unknown --release（可用 --skip-build 跳过）
 *   2. wasm-bindgen 到 os.tmpdir() 下的临时静态目录（绝不写 应用/ui/dist）
 *   3. 本地 127.0.0.1 随机端口静态服务器 + 真实 Chrome headless（CDP 驱动）
 *   4. Part A：经典 Gallery + #framework 真渲染、玻璃圆角/模糊/嵌套降级、WCAG 对比度、
 *      水滴统一四弧轮廓/1:1 纯圆几何、上下贯穿无夹心、全局通透度分场景曲线与滑块联动、
 *      通透度两端 WCAG 对比度、布局对齐/横向溢出/标题字重、TabBar/路由栈/命令面板(含 Portal 与重复 id)/滚动边缘与自动收起断言
 *   5. Part B：注入测试专用 freeze-style 关闭 CSS transition/animation 后截取固定区域，
 *      与 tests/visual-baselines/<platform>/<name>.png 做像素对比
 *
 * 基线环境锚定说明：tests/visual-baselines/windows/ 的入库基线生成自 GitHub `windows-latest`
 *（Windows Server）规范环境（已验证跨独立 CI run 像素级 0 抖动），并使用 --disable-gpu /
 * --disable-lcd-text / --force-color-profile=srgb 固定光栅化路径。实测本机（Windows 11 桌面）与 CI runner
 * 的像素差异集中在文字与图标字形（背景与玻璃材质区像素一致，热力图仅字形区域有差），同一 CI 环境下两次
 * 独立 run 的 mismatch 像素整数完全相同；跨机器字形渲染/度量存在差异，因此 Windows 像素基线以 CI 产物 actual/
 * 为准刷新（下载 CI 上传的 windows-web-visual-<run_id> 中 actual/*.png 人工核对后提交），本机像素 diff 仅在
 * 与基线相同的字形环境下与 CI 等价；44 项功能/布局/曲线/对比度断言跨机器照常全部生效。
 * （注：不使用 document.fonts.check 判断系统字体是否安装——按规范无匹配 @font-face 时恒为 true；日志打印 canvas
 * 实测字宽等数值供跨机诊断对比。）
 *
 * 用法：
 *   node scripts/verify-visual-web.mjs
 *   node scripts/verify-visual-web.mjs --update-baseline
 *   node scripts/verify-visual-web.mjs --platform=windows --baselines-dir=tests/visual-baselines \
 *     --channel-tolerance=16 --threshold=0.01 --skip-build --keep-artifacts --artifacts-dir=<dir>
 */

import fs from 'node:fs';
import path from 'node:path';
import http from 'node:http';
import os from 'node:os';
import { spawn, spawnSync } from 'node:child_process';
import { fileURLToPath } from 'node:url';
import { decodePng, diffImages, buildDiffHeatmapPng } from './visual-regression.mjs';

const REPO_ROOT = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const VIEWPORT = { width: 1280, height: 900 };

const sleep = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

/* ==========================================================================
   CLI 参数解析（未知参数 / 非法值一律非零退出）
   ========================================================================== */
function parseArgs(argv) {
  const args = {
    updateBaseline: false,
    skipBuild: false,
    keepArtifacts: false,
    help: false,
    platform: process.platform === 'win32' ? 'windows' : process.platform,
    baselinesDir: path.join(REPO_ROOT, 'tests/visual-baselines'),
    channelTolerance: 16,
    threshold: 0.01,
    artifactsDir: path.join(os.tmpdir(), 'glassdesign-visual-web-artifacts'),
  };
  const fail = (msg) => {
    throw new Error(`${msg}\n用法：node scripts/verify-visual-web.mjs [--update-baseline] [--skip-build] [--platform=windows] [--baselines-dir=<dir>] [--channel-tolerance=<0..255>] [--threshold=<0..1>] [--keep-artifacts] [--artifacts-dir=<dir>]`);
  };
  for (const arg of argv) {
    if (arg === '--update-baseline') args.updateBaseline = true;
    else if (arg === '--skip-build') args.skipBuild = true;
    else if (arg === '--keep-artifacts') args.keepArtifacts = true;
    else if (arg === '--help' || arg === '-h') args.help = true;
    else if (arg.startsWith('--platform=')) {
      args.platform = arg.slice('--platform='.length).trim();
      if (!/^[a-zA-Z0-9_-]+$/.test(args.platform)) fail(`非法 --platform=${args.platform}`);
    } else if (arg.startsWith('--baselines-dir=')) {
      const v = arg.slice('--baselines-dir='.length).trim();
      if (!v) fail('--baselines-dir 不能为空');
      args.baselinesDir = path.resolve(REPO_ROOT, v);
    } else if (arg.startsWith('--artifacts-dir=')) {
      const v = arg.slice('--artifacts-dir='.length).trim();
      if (!v) fail('--artifacts-dir 不能为空');
      args.artifactsDir = path.resolve(REPO_ROOT, v);
    } else if (arg.startsWith('--channel-tolerance=')) {
      const raw = arg.slice('--channel-tolerance='.length).trim();
      const n = Number(raw);
      if (raw === '' || !Number.isInteger(n) || n < 0 || n > 255) fail(`非法 --channel-tolerance=${raw}（需 0..255 整数）`);
      args.channelTolerance = n;
    } else if (arg.startsWith('--threshold=')) {
      const raw = arg.slice('--threshold='.length).trim();
      const n = Number(raw);
      if (raw === '' || !Number.isFinite(n) || n < 0 || n > 1) fail(`非法 --threshold=${raw}（需 [0,1] 浮点数）`);
      args.threshold = n;
    } else {
      fail(`未知参数：${arg}`);
    }
  }
  return args;
}

/* ==========================================================================
   Chrome 查找与 CDP 客户端
   ========================================================================== */
function findOnPath(names, exts) {
  const pathEnv = process.env.PATH || '';
  for (const dir of pathEnv.split(path.delimiter)) {
    if (!dir) continue;
    for (const name of names) {
      for (const ext of exts) {
        const full = path.join(dir, name + ext);
        try {
          if (fs.statSync(full).isFile()) return full;
        } catch { /* ignore */ }
      }
    }
  }
  return null;
}

function findChrome() {
  for (const envKey of ['CHROME_PATH', 'PUPPETEER_EXECUTABLE_PATH']) {
    const p = process.env[envKey];
    if (p && fs.existsSync(p) && fs.statSync(p).isFile()) return p;
  }
  const candidates = [];
  if (process.platform === 'win32') {
    const pf = process.env.PROGRAMFILES || 'C:\\Program Files';
    const pf86 = process.env['PROGRAMFILES(X86)'] || 'C:\\Program Files (x86)';
    const lad = process.env.LOCALAPPDATA || '';
    candidates.push(
      path.join(pf, 'Google/Chrome/Application/chrome.exe'),
      path.join(pf86, 'Google/Chrome/Application/chrome.exe'),
      lad ? path.join(lad, 'Google/Chrome/Application/chrome.exe') : '',
      path.join(pf86, 'Microsoft/Edge/Application/msedge.exe'),
      path.join(pf, 'Microsoft/Edge/Application/msedge.exe'),
    );
    const found = candidates.find((p) => p && fs.existsSync(p));
    if (found) return found;
    return findOnPath(['chrome', 'msedge', 'chromium'], ['.exe']);
  }
  candidates.push('/usr/bin/google-chrome', '/usr/bin/google-chrome-stable', '/usr/bin/chromium', '/usr/bin/chromium-browser', '/Applications/Google Chrome.app/Contents/MacOS/Google Chrome');
  const fixed = candidates.find((p) => fs.existsSync(p));
  if (fixed) return fixed;
  return findOnPath(['google-chrome', 'google-chrome-stable', 'chromium', 'chromium-browser'], ['']);
}

function fetchJson(url, options = {}, timeoutMs = 10000) {
  return new Promise((resolve, reject) => {
    const req = http.request(url, { ...options, timeout: timeoutMs }, (res) => {
      const chunks = [];
      res.on('data', (c) => chunks.push(c));
      res.on('end', () => {
        const text = Buffer.concat(chunks).toString('utf8');
        try {
          resolve({ status: res.statusCode, body: JSON.parse(text) });
        } catch {
          resolve({ status: res.statusCode, body: text });
        }
      });
    });
    req.on('timeout', () => req.destroy(new Error(`请求超时：${url}`)));
    req.on('error', reject);
    req.end();
  });
}

class CdpClient {
  constructor(wsUrl) {
    this.ws = new WebSocket(wsUrl);
    this.nextId = 0;
    this.pending = new Map();
    this.exceptions = [];
    this.consoleErrors = [];
    this.ready = new Promise((resolve, reject) => {
      this.ws.addEventListener('open', resolve, { once: true });
      this.ws.addEventListener('error', (e) => reject(new Error(`CDP WebSocket 错误：${e.message || 'connect failed'}`)), { once: true });
      this.ws.addEventListener('message', (ev) => this._onMessage(ev));
    });
  }

  _onMessage(ev) {
    let msg;
    try {
      msg = JSON.parse(typeof ev.data === 'string' ? ev.data : String(ev.data));
    } catch {
      return;
    }
    if (msg.id && this.pending.has(msg.id)) {
      const p = this.pending.get(msg.id);
      this.pending.delete(msg.id);
      clearTimeout(p.timer);
      if (msg.error) p.reject(new Error(`${p.method} CDP 错误：${JSON.stringify(msg.error)}`));
      else p.resolve(msg.result);
      return;
    }
    if (msg.method === 'Runtime.exceptionThrown') {
      const d = msg.params?.exceptionDetails;
      const text = d?.exception?.description || d?.text || 'unknown exception';
      // 页面导航/重载导致的上下文销毁不算应用异常
      if (!/Execution context was destroyed/i.test(text)) this.exceptions.push(text);
    } else if (msg.method === 'Runtime.consoleAPICalled' && msg.params?.type === 'error') {
      const text = (msg.params.args || []).map((a) => a.value ?? a.description ?? '').join(' ');
      this.consoleErrors.push(text);
    } else if (msg.method === 'Log.entryAdded' && msg.params?.entry?.level === 'error') {
      const e = msg.params.entry;
      this.consoleErrors.push(`${e.source || ''}: ${e.text || ''} ${e.url || ''}`.trim());
    }
  }

  async send(method, params = {}, timeoutMs = 45000) {
    await this.ready;
    return new Promise((resolve, reject) => {
      const id = ++this.nextId;
      const timer = setTimeout(() => {
        if (this.pending.has(id)) {
          this.pending.delete(id);
          reject(new Error(`CDP 调用超时：${method}`));
        }
      }, timeoutMs);
      this.pending.set(id, { resolve, reject, timer, method });
      this.ws.send(JSON.stringify({ id, method, params }));
    });
  }

  async evaluate(expression, awaitPromise = false) {
    const r = await this.send('Runtime.evaluate', { expression, returnByValue: true, awaitPromise });
    if (r.exceptionDetails) {
      const desc = r.exceptionDetails.exception?.description || r.exceptionDetails.text || JSON.stringify(r.exceptionDetails);
      throw new Error(`Runtime.evaluate 执行异常：${desc}`);
    }
    return r.result?.value;
  }

  close() {
    try {
      this.ws.close();
    } catch { /* ignore */ }
  }
}

/* ==========================================================================
   静态服务器与进程管理
   ========================================================================== */
const MIME = {
  '.html': 'text/html; charset=utf-8',
  '.js': 'text/javascript; charset=utf-8',
  '.mjs': 'text/javascript; charset=utf-8',
  '.wasm': 'application/wasm',
  '.css': 'text/css; charset=utf-8',
  '.png': 'image/png',
  '.svg': 'image/svg+xml',
  '.json': 'application/json; charset=utf-8',
  '.woff2': 'font/woff2',
  '.ico': 'image/x-icon',
};

function startStaticServer(rootDir) {
  const server = http.createServer((req, res) => {
    let rawPath;
    try {
      rawPath = decodeURIComponent((req.url || '/').split('?')[0]);
    } catch {
      res.writeHead(400).end('bad request');
      return;
    }
    const rel = rawPath === '/' ? 'index.html' : rawPath.replace(/^\/+/, '');
    const target = path.resolve(rootDir, rel);
    if (target !== rootDir && !target.startsWith(rootDir + path.sep)) {
      res.writeHead(403).end('forbidden');
      return;
    }
    fs.stat(target, (err, st) => {
      if (err || !st.isFile()) {
        res.writeHead(404).end('not found');
        return;
      }
      res.writeHead(200, {
        'content-type': MIME[path.extname(target).toLowerCase()] || 'application/octet-stream',
        'cache-control': 'no-store',
        'content-length': st.size,
      });
      fs.createReadStream(target).pipe(res);
    });
  });
  return new Promise((resolve, reject) => {
    server.once('error', reject);
    server.listen(0, '127.0.0.1', () => resolve({ server, port: server.address().port }));
  });
}

function stopStaticServer(server) {
  if (!server) return Promise.resolve();
  return new Promise((resolve) => {
    const done = () => resolve();
    const timer = setTimeout(done, 2000);
    server.close(() => {
      clearTimeout(timer);
      done();
    });
    if (typeof server.closeAllConnections === 'function') server.closeAllConnections();
  });
}

function runCommand(cmd, cmdArgs, options = {}) {
  const r = spawnSync(cmd, cmdArgs, { encoding: 'utf8', maxBuffer: 64 * 1024 * 1024, ...options });
  if (r.error) throw new Error(`执行 ${cmd} 失败：${r.error.message}`);
  if (r.status !== 0) {
    const tail = `${r.stdout || ''}\n${r.stderr || ''}`.slice(-6000);
    throw new Error(`命令退出码 ${r.status}：${cmd} ${cmdArgs.join(' ')}\n${tail}`);
  }
  return r;
}

/* ==========================================================================
   CSS 颜色解析与 WCAG 对比度
   ========================================================================== */
function parseCssColor(str) {
  if (!str || typeof str !== 'string') return null;
  const s = str.trim();
  if (s.startsWith('#')) {
    let h = s.slice(1);
    if (h.length === 3 || h.length === 4) h = h.split('').map((c) => c + c).join('');
    if (h.length === 6 || h.length === 8) {
      const r = parseInt(h.slice(0, 2), 16);
      const g = parseInt(h.slice(2, 4), 16);
      const b = parseInt(h.slice(4, 6), 16);
      const a = h.length === 8 ? parseInt(h.slice(6, 8), 16) / 255 : 1;
      return { r, g, b, a };
    }
    return null;
  }
  const m = s.match(/^rgba?\(\s*([\d.]+%?)[\s,]+([\d.]+%?)[\s,]+([\d.]+%?)(?:\s*[,/]\s*([\d.]+%?))?\s*\)$/i);
  if (m) {
    const ch = (v) => (v.endsWith('%') ? (parseFloat(v) / 100) * 255 : parseFloat(v));
    const al = m[4] === undefined ? 1 : m[4].endsWith('%') ? parseFloat(m[4]) / 100 : parseFloat(m[4]);
    return { r: ch(m[1]), g: ch(m[2]), b: ch(m[3]), a: Math.max(0, Math.min(1, al)) };
  }
  // Chrome 新格式：color(srgb r g b / a) 或 color(display-p3 ...)（数值 0..1）
  const cs = s.match(/^color\(\s*([a-z0-9-]+)\s+([\d.]+)\s+([\d.]+)\s+([\d.]+)(?:\s*\/\s*([\d.]+))?\s*\)$/i);
  if (cs) {
    const a = cs[5] === undefined ? 1 : parseFloat(cs[5]);
    // srgb / display-p3 按近似 sRGB 处理（display-p3 的线性差对亮度影响有限，Chrome 默认计算返回 rgb）
    return { r: parseFloat(cs[2]) * 255, g: parseFloat(cs[3]) * 255, b: parseFloat(cs[4]) * 255, a: Math.max(0, Math.min(1, a)) };
  }
  return null;
}

function relLuminance(r, g, b) {
  const lin = (v) => {
    const c = Math.max(0, Math.min(255, v)) / 255;
    return c <= 0.04045 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
  };
  return 0.2126 * lin(r) + 0.7152 * lin(g) + 0.0722 * lin(b);
}

function contrastRatio(fg, bg) {
  // 前景若带 alpha，先合成到采样背景色上
  const a = fg.a === undefined ? 1 : fg.a;
  const fr = fg.r * a + bg.r * (1 - a);
  const fgG = fg.g * a + bg.g * (1 - a);
  const fb = fg.b * a + bg.b * (1 - a);
  const l1 = relLuminance(fr, fgG, fb);
  const l2 = relLuminance(bg.r, bg.g, bg.b);
  return (Math.max(l1, l2) + 0.05) / (Math.min(l1, l2) + 0.05);
}

/**
 * 从截图 RGBA 中采样文本局部背景色：
 * 在文本 range 包围盒（内缩到玻璃面内边距安全区）内，按像素 RGB 与前景色 RGB 的欧氏距离排序，
 * 取距离最远的前 35% 像素的中位 RGB —— 字形笔画像素接近前景色被排除，纯背景像素占据高位分位，
 * 即使中文笔画密集也不易被误判为背景；同时避开玻璃边缘 inset 高光描边。
 */
function sampleBackgroundFromPng(png, item) {
  const { rect, surfaceRect, color } = item;
  const fg = parseCssColor(color) || { r: 0, g: 0, b: 0 };
  const padX = Math.min(5, surfaceRect.w * 0.15);
  const padY = Math.min(3, surfaceRect.h * 0.12);
  const x0 = Math.max(0, Math.round(Math.max(rect.x, surfaceRect.x + padX)));
  const y0 = Math.max(0, Math.round(Math.max(rect.y, surfaceRect.y + padY)));
  const x1 = Math.min(png.width, Math.round(Math.min(rect.x + rect.w, surfaceRect.x + surfaceRect.w - padX)));
  const y1 = Math.min(png.height, Math.round(Math.min(rect.y + rect.h, surfaceRect.y + surfaceRect.h - padY)));
  if (x1 - x0 < 2 || y1 - y0 < 2) return null;
  const px = [];
  for (let y = y0; y < y1; y++) {
    for (let x = x0; x < x1; x++) {
      const i = (y * png.width + x) * 4;
      const r = png.rgba[i];
      const g = png.rgba[i + 1];
      const b = png.rgba[i + 2];
      const dist = Math.hypot(r - fg.r, g - fg.g, b - fg.b);
      px.push({ d: dist, r, g, b });
    }
  }
  if (px.length < 8) return null;
  px.sort((a, b) => b.d - a.d);
  const top = px.slice(0, Math.max(8, Math.floor(px.length * 0.35)));
  const med = (key) => {
    const vals = top.map((p) => p[key]).sort((a, b) => a - b);
    return vals[Math.floor(vals.length / 2)];
  };
  return { r: med('r'), g: med('g'), b: med('b'), samplePixels: top.length, windowWidth: x1 - x0, windowHeight: y1 - y0 };
}

/* ==========================================================================
   页面内辅助脚本片段（真实 DOM 类名/属性已核对源码）
   ========================================================================== */
const JS_HELPERS = `
  const isVis = (el) => {
    if (!el || !el.isConnected) return false;
    const cs = getComputedStyle(el);
    if (cs.display === 'none' || cs.visibility === 'hidden') return false;
    if (!el.getClientRects().length) return false;
    const r = el.getBoundingClientRect();
    return r.width > 0 && r.height > 0;
  };
  const firstVis = (sel) => Array.from(document.querySelectorAll(sel)).find(isVis) || null;
  const activeApp = () => {
    const fw = Array.from(document.querySelectorAll('.l-app.l-glass-app')).find(isVis);
    return fw || firstVis('.l-app');
  };
  const activeStage = () => {
    const app = activeApp();
    if (!app) return null;
    return Array.from(app.querySelectorAll('.l-stage')).find(isVis) || document.querySelector('.l-stage');
  };
`;

async function waitForJs(cdp, expr, timeoutMs = 15000, label = expr.slice(0, 80)) {
  const deadline = Date.now() + timeoutMs;
  let lastErr = null;
  while (Date.now() < deadline) {
    try {
      const v = await cdp.evaluate(`(() => { ${JS_HELPERS} return (${expr}); })()`);
      if (v) return v;
    } catch (e) {
      lastErr = e;
    }
    await sleep(120);
  }
  throw new Error(`等待超时：${label}${lastErr ? `（${lastErr.message}）` : ''}`);
}

async function clickJs(cdp, findExpr, label) {
  const pos = await cdp.evaluate(`(() => {
    ${JS_HELPERS}
    const el = (${findExpr});
    if (!el) return { error: '找不到元素' };
    el.scrollIntoView({ block: 'center', inline: 'center', behavior: 'instant' });
    const r = el.getBoundingClientRect();
    const x = Math.round(r.left + r.width / 2);
    const y = Math.round(r.top + r.height / 2);
    if (x < 0 || y < 0 || x >= window.innerWidth || y >= window.innerHeight) return { error: '元素中心不在视口内: ' + JSON.stringify({x, y}) };
    const hit = document.elementFromPoint(x, y);
    const hitOk = !!hit && (el === hit || el.contains(hit) || hit.contains(el));
    return { x, y, hitOk, hitTag: hit ? hit.tagName + '.' + (hit.className || '') : null };
  })()`);
  if (pos.error) throw new Error(`点击 ${label} 失败：${pos.error}`);
  if (!pos.hitOk) throw new Error(`点击 ${label} 被遮挡（elementFromPoint=${pos.hitTag}）`);
  await cdp.send('Input.dispatchMouseEvent', { type: 'mouseMoved', x: pos.x, y: pos.y });
  await sleep(20);
  await cdp.send('Input.dispatchMouseEvent', { type: 'mousePressed', x: pos.x, y: pos.y, button: 'left', clickCount: 1 });
  await cdp.send('Input.dispatchMouseEvent', { type: 'mouseReleased', x: pos.x, y: pos.y, button: 'left', clickCount: 1 });
  await sleep(30);
  return pos;
}

async function pressKey(cdp, { key, code, vk, modifiers = 0, text }) {
  const base = { key, code, modifiers, windowsVirtualKeyCode: vk, nativeVirtualKeyCode: vk };
  if (text && modifiers === 0) base.text = text;
  await cdp.send('Input.dispatchKeyEvent', { type: 'keyDown', ...base });
  await sleep(25);
  await cdp.send('Input.dispatchKeyEvent', { type: 'keyUp', ...base });
}

async function getThemeInfo(cdp) {
  return cdp.evaluate(`(() => {
    const root = document.documentElement;
    const cs = getComputedStyle(root);
    return {
      theme: root.getAttribute('data-theme'),
      mode: root.getAttribute('data-theme-mode'),
      effects: root.getAttribute('data-gd-effects') || 'auto',
      textPrimary: cs.getPropertyValue('--text-primary').trim(),
      surfaceContent: cs.getPropertyValue('--surface-content').trim(),
      colorScheme: cs.colorScheme,
    };
  })()`);
}

async function setTheme(cdp, desired) {
  for (let i = 0; i < 5; i++) {
    const info = await getThemeInfo(cdp);
    if (info.theme === desired && info.mode === desired) return info;
    await clickJs(cdp, `Array.from(document.querySelectorAll('.c-theme-toggle')).find(isVis)`, `主题切换按钮(目标 ${desired})`);
    await sleep(200);
  }
  const finalInfo = await getThemeInfo(cdp);
  throw new Error(`主题未能切换到 ${desired}：当前 ${JSON.stringify(finalInfo)}`);
}

/* ==========================================================================
   Part A 断言实现
   ========================================================================== */
async function collectGlassTextTargets(cdp) {
  return cdp.evaluate(`(() => {
    ${JS_HELPERS}
    const out = [];
    const surfaces = Array.from(document.querySelectorAll('.l-glass-app .g-glass-surface')).filter(isVis);
    const probe = document.createElement('canvas');
    const ctx = probe.getContext('2d');
    const toHexRgb = (cssColor) => {
      try { ctx.fillStyle = '#000000'; ctx.fillStyle = cssColor; return ctx.fillStyle; } catch { return cssColor; }
    };
    const span = document.createElement('span');
    span.style.color = 'var(--text-primary)';
    span.style.position = 'fixed';
    span.style.left = '-10000px';
    span.style.top = '0';
    span.style.pointerEvents = 'none';
    document.body.appendChild(span);
    const primaryNorm = toHexRgb(getComputedStyle(span).color);
    span.remove();
    for (const s of surfaces) {
      const kind = s.getAttribute('data-glass-kind') || '';
      const nested = !!s.parentElement?.closest('.g-glass-surface');
      const sr = s.getBoundingClientRect();
      const candidates = s.querySelectorAll('h1, h2, h3, h4, p, span, button, div, label, a');
      for (const el of candidates) {
        if (!isVis(el)) continue;
        const directText = Array.from(el.childNodes)
          .filter((n) => n.nodeType === Node.TEXT_NODE && n.textContent.trim().length > 0)
          .map((n) => n.textContent.trim()).join(' ');
        if (!directText) continue;
        if (el.closest('[aria-hidden="true"]')) continue;
        // 命令面板等弹层不算；底栏实心强调色选中项不在裸玻璃面纱上，跳过以免误把 --accent 当玻璃底
        if (el.closest('.g-cmd-scrim, .c-dialog-scrim')) continue;
        if (el.closest('.g-tabbar__item[aria-selected="true"]')) continue;
        const tn = Array.from(el.childNodes).find((n) => n.nodeType === Node.TEXT_NODE && n.textContent.trim().length > 0);
        const range = document.createRange();
        range.selectNodeContents(tn);
        const tr = range.getBoundingClientRect();
        if (tr.width < 3 || tr.height < 3) continue;
        if (tr.bottom < 2 || tr.top > window.innerHeight - 2 || tr.right < 2 || tr.left > window.innerWidth - 2) continue;
        const cs = getComputedStyle(el);
        const fw = parseFloat(cs.fontWeight) || 400;
        const colorNorm = toHexRgb(cs.color);
        const isPrimary = colorNorm === primaryNorm || fw >= 600 || /^H[1-4]$/.test(el.tagName);
        out.push({
          kind,
          nested,
          tag: el.tagName.toLowerCase(),
          cls: typeof el.className === 'string' ? el.className.slice(0, 60) : '',
          text: directText.slice(0, 40),
          color: cs.color,
          fontWeight: fw,
          fontSize: parseFloat(cs.fontSize) || 12,
          primary: isPrimary,
          rect: { x: tr.left, y: tr.top, w: tr.width, h: tr.height },
          surfaceRect: { x: sr.left, y: sr.top, w: sr.width, h: sr.height },
        });
      }
    }
    return { targets: out, rootPrimaryColor: primaryNorm };
  })()`);
}

async function measureContrastForCurrentView(cdp, themeLabel, positionLabel = '') {
  const shot = await cdp.send('Page.captureScreenshot', {
    format: 'png',
    clip: { x: 0, y: 0, width: VIEWPORT.width, height: VIEWPORT.height, scale: 1 },
    captureBeyondViewport: false,
  });
  const png = decodePng(Buffer.from(shot.data, 'base64'));
  const { targets, rootPrimaryColor } = await collectGlassTextTargets(cdp);
  const results = [];
  for (const t of targets) {
    const bg = sampleBackgroundFromPng(png, t);
    if (!bg) continue;
    const fg = parseCssColor(t.color);
    if (!fg) continue;
    const ratio = contrastRatio(fg, bg);
    results.push({ ...t, bg, ratio: Number(ratio.toFixed(3)) });
  }
  const primaryResults = results.filter((r) => r.primary);
  const allMin = results.reduce((m, r) => (r.ratio < m.ratio ? r : m), { ratio: Infinity });
  const primaryMin = primaryResults.reduce((m, r) => (r.ratio < m.ratio ? r : m), { ratio: Infinity });
  const byKindPrimary = {};
  for (const r of primaryResults) {
    if (!byKindPrimary[r.kind] || r.ratio < byKindPrimary[r.kind].ratio) {
      byKindPrimary[r.kind] = { ratio: r.ratio, text: r.text, color: r.color, bg: r.bg };
    }
  }
  return {
    theme: themeLabel,
    position: positionLabel,
    rootPrimaryColor,
    sampledTotal: results.length,
    sampledPrimary: primaryResults.length,
    byKindPrimary,
    minPrimaryContrast: primaryMin.ratio === Infinity ? null : primaryMin.ratio,
    minPrimaryDetail: primaryMin.ratio === Infinity ? null : {
      text: primaryMin.text, kind: primaryMin.kind, ratio: primaryMin.ratio, color: primaryMin.color, bg: primaryMin.bg,
    },
    minAllContrast: allMin.ratio === Infinity ? null : allMin.ratio,
    minAllDetail: allMin.ratio === Infinity ? null : {
      text: allMin.text, kind: allMin.kind, ratio: allMin.ratio, color: allMin.color, bg: allMin.bg,
    },
    bottomPrimary: [...primaryResults].sort((a, b) => a.ratio - b.ratio).slice(0, 6).map((r) => ({ text: r.text, kind: r.kind, cls: r.cls, ratio: r.ratio, color: r.color, bg: r.bg })),
    bottomAll: [...results].sort((a, b) => a.ratio - b.ratio).slice(0, 6).map((r) => ({ text: r.text, kind: r.kind, cls: r.cls, ratio: r.ratio, color: r.color })),
    failuresPrimary: results.filter((r) => r.primary && r.ratio < 4.5).map((r) => ({ text: r.text, kind: r.kind, ratio: r.ratio, color: r.color, bg: r.bg })),
  };
}

async function runLayoutChecks(cdp) {
  return cdp.evaluate(`(() => {
    ${JS_HELPERS}
    const app = activeApp();
    if (!app) return { ok: false, reason: '没有可见的 .l-app' };
    const appRect = app.getBoundingClientRect();
    const topbars = Array.from(app.querySelectorAll('.c-topbar')).filter(isVis);
    const doc = document.documentElement;
    const headings = Array.from(app.querySelectorAll('h1, .l-glass-screen__title')).filter(isVis);
    const headingWeights = headings.map((h) => ({ text: (h.textContent || '').trim().slice(0, 30), weight: parseFloat(getComputedStyle(h).fontWeight) || 0, cls: h.className }));
    const topbarOffsets = topbars.map((tb) => {
      const tr = tb.getBoundingClientRect();
      return { left: tr.left, appLeft: appRect.left, absDiff: Math.abs(tr.left - appRect.left) };
    });
    const navs = Array.from(app.querySelectorAll('.l-nav')).filter((n) => {
      const nr = n.getBoundingClientRect();
      return nr.width > 20 && getComputedStyle(n).visibility !== 'hidden';
    });
    const togs = Array.from(app.querySelectorAll('.l-chrome__toggle')).filter(isVis);
    const navToggleGaps = [];
    for (const n of navs) {
      const nr = n.getBoundingClientRect();
      const tr = togs.map((t) => t.getBoundingClientRect()).sort((a, b) => Math.abs(a.top - nr.top) - Math.abs(b.top - nr.top))[0];
      if (tr) {
        navToggleGaps.push({
          navRight: nr.right, toggleRight: tr.right, gap: +(nr.right - tr.right).toFixed(2),
          headerTop: nr.top, toggleTop: tr.top, toggleBottom: tr.bottom,
        });
      }
    }
    const navToggleOk = navs.length === 0 || navToggleGaps.some((g) => Math.abs(g.gap - 16) <= 2 && g.toggleTop >= g.headerTop - 2 && g.toggleBottom <= g.headerTop + 54);
    const lightsEl = Array.from(app.querySelectorAll('.c-traffic')).find(isVis) || null;
    const lrect = lightsEl ? lightsEl.getBoundingClientRect() : null;
    const nrect = navs[0] ? navs[0].getBoundingClientRect() : null;
    const firstLight = Array.from(app.querySelectorAll('.c-traffic__light')).filter(isVis)[0] || null;
    const lightShadow = firstLight ? (getComputedStyle(firstLight, '::after').boxShadow || '') : '';
    const trafficLightCount = Array.from(app.querySelectorAll('.c-traffic__light')).filter(isVis).length;
    const trafficInHeader = (lrect && nrect) ? (lrect.left >= nrect.left - 1 && lrect.top >= nrect.top - 2 && lrect.bottom <= nrect.top + 54) : false;
    const lightBg = firstLight ? (getComputedStyle(firstLight, '::after').backgroundImage || '') : '';
    const lightInset = firstLight ? getComputedStyle(firstLight, '::after').inset : '';
    const lightsFilter = lightsEl ? getComputedStyle(lightsEl).filter : '';
    const trafficConcaveOk = lightInset === '0px' && lightBg.includes('radial-gradient') && lightShadow.trim() === 'none' && (lightsFilter === 'none' || lightsFilter === '');
    return {
      ok: true,
      appRect: { left: appRect.left, top: appRect.top, width: appRect.width, height: appRect.height },
      navToggleOk,
      navToggleGaps,
      trafficLightCount,
      trafficInHeader,
      trafficShadow: lightShadow,
      trafficFilter: lightsFilter,
      trafficConcaveOk,
      topbarOffsets,
      innerWidth: window.innerWidth,
      innerHeight: window.innerHeight,
      scrollWidth: doc.scrollWidth,
      bodyScrollWidth: document.body ? document.body.scrollWidth : 0,
      overflowOk: doc.scrollWidth <= window.innerWidth + 2,
      topbarOk: topbarOffsets.length > 0 && topbarOffsets.every((t) => t.absDiff <= 2),
      headingWeights,
      headingWeightOk: headingWeights.length > 0 && headingWeights.every((h) => h.weight >= 600),
    };
  })()`);
}

async function runGlassSurfaceChecks(cdp, theme) {
  return cdp.evaluate(`((theme) => {
    ${JS_HELPERS}
    const app = activeApp();
    const rootEffects = document.documentElement.getAttribute('data-gd-effects') || '';
    const solidMode = rootEffects === 'solid' || matchMedia('(prefers-reduced-transparency: reduce)').matches;
    const surfaces = Array.from(app.querySelectorAll('.g-glass-surface')).filter(isVis);
    const pillKinds = new Set(['capsule', 'dock', 'toast', 'thumb']);
    const pills = [];
    const rects = [];
    const topBlurMissing = [];
    const nestedBlurPresent = [];
    let topCount = 0;
    let nestedCount = 0;
    for (const el of surfaces) {
      const r = el.getBoundingClientRect();
      const cs = getComputedStyle(el);
      const kind = el.getAttribute('data-glass-kind') || '';
      const bf = cs.backdropFilter || cs.webkitBackdropFilter || 'none';
      const br = parseFloat(cs.borderTopLeftRadius) || 0;
      const isNested = !!el.parentElement?.closest('.g-glass-surface') || el.getAttribute('data-glass-nested') === 'true';
      if (isNested) {
        nestedCount++;
        if (bf !== 'none') nestedBlurPresent.push({ kind, bf });
      } else {
        topCount++;
        if (!solidMode && bf === 'none') topBlurMissing.push({ kind, cls: String(el.className).slice(0, 60) });
      }
      if (pillKinds.has(kind) && el.getAttribute('data-glass-circle') !== 'true' && !el.classList.contains('g-glass-surface--circle')) {
        pills.push({ kind, radius: br, height: r.height, width: r.width, ok: br >= Math.min(r.width, r.height) / 2 * 0.8 || br >= 50 });
      } else if (!isNested) {
        rects.push({ kind, radius: br, height: r.height, cls: String(el.className).slice(0, 50) });
      }
    }
    const minPillRadius = pills.length ? Math.min(...pills.map((p) => p.radius)) : 0;
    const maxRectRadius = rects.length ? Math.max(...rects.map((r) => r.radius)) : 0;
    return {
      theme,
      totalVisibleSurfaces: surfaces.length,
      topCount,
      nestedCount,
      solidMode,
      rootEffects,
      pillCount: pills.length,
      minPillRadius,
      pillChecksOk: pills.length > 0 && pills.every((p) => p.ok),
      pillFailures: pills.filter((p) => !p.ok),
      rectSampleRadii: rects.slice(0, 12),
      maxRectRadius,
      topBlurMissing,
      nestedBlurPresent,
      hasNestedSample: !!app.querySelector('.fw-nested-child'),
      nestedSampleBf: app.querySelector('.fw-nested-child') ? getComputedStyle(app.querySelector('.fw-nested-child')).backdropFilter : null,
    };
  })(${JSON.stringify(theme)})`);
}

/* ==========================================================================
   审美红线断言辅助：水滴曲线 / 纯圆几何 / 上下贯穿 / 通透度曲线与滑块 / 两端 WCAG
   ========================================================================== */
async function runDropletOutlineCheck(cdp) {
  return cdp.evaluate(`(() => {
    ${JS_HELPERS}
    const app = Array.from(document.querySelectorAll('.l-glass-app')).find(isVis);
    if (!app) return { ok: false, reason: '未找到可见 .l-glass-app' };
    const cornerShapeOf = (cs) => String(cs.cornerShape || cs.getPropertyValue('corner-shape') || '').trim();
    const isRoundCapsule = (el) => el.classList.contains('c-capsule--round') || el.classList.contains('c-capsule--circle') ||
      el.classList.contains('g-glass-surface--circle') || el.getAttribute('data-glass-circle') === 'true';
    const candidates = Array.from(app.querySelectorAll('.c-capsule'))
      .filter((el) => isVis(el) && !isRoundCapsule(el))
      .map((el) => ({ el, rect: el.getBoundingClientRect() }))
      .filter((x) => x.rect.width / Math.max(1, x.rect.height) > 1.15);

    const samples = candidates.map(({ el, rect }) => {
      const selfCs = getComputedStyle(el);
      const beforeCs = getComputedStyle(el, '::before');
      const afterCs = getComputedStyle(el, '::after');
      const selfClip = selfCs.clipPath || 'none';
      const beforeClip = beforeCs.clipPath || 'none';
      const afterClip = afterCs.clipPath || 'none';
      // .c-capsule 的镜片层在 ::before；挂载 SVG 镜片后轮廓由 filter 内 covMap 裁剪，
      // 此时 ::before clip-path 为 none，真实圆弧路径保存在 --droplet-clip 与 ::after 中。
      const lensMounted = el.getAttribute('data-gd-lens-mounted') === 'true';
      const lensClip = beforeClip !== 'none'
        ? beforeClip
        : selfClip !== 'none'
          ? selfClip
          : (lensMounted && afterClip !== 'none' ? afterClip : 'none');
      const dropletVar = (selfCs.getPropertyValue('--droplet-clip') || selfCs.getPropertyValue('--capsule-droplet-clip') || '').trim();
      const cornerShape = cornerShapeOf(selfCs);
      let curveOk = false;
      if (lensClip !== 'none' && !/^\\s*polygon\\(/i.test(lensClip)) {
        if (/^\\s*path\\(/i.test(lensClip)) {
          // 兼容 SwiftUI 27 Capsule(style: .circular) 双半圆弧（2 个 A）与四弧水滴（4 个 A）
          curveOk = (lensClip.match(/[aA]/g) || []).length >= 2;
        } else if (/^\\s*shape\\(/i.test(lensClip)) {
          curveOk = /(arc|curve)/i.test(lensClip);
        }
      }
      const afterOk = afterClip === 'none' || afterClip === lensClip;
      const csOk = !/superellipse\\s*\\(\\s*(?!1(?:\\.0+)?\\s*\\))/i.test(cornerShape);
      return {
        cls: String(el.className).slice(0, 80),
        width: Math.round(rect.width * 10) / 10,
        height: Math.round(rect.height * 10) / 10,
        lensClip,
        selfClip,
        beforeClip,
        afterClip,
        dropletVar: dropletVar.slice(0, 120),
        cornerShape,
        curveOk,
        afterOk,
        csOk,
        ok: curveOk && afterOk && csOk,
      };
    });

    const cornerViolations = [];
    for (const sel of ['.c-capsule', '.g-tabbar__pill', '.g-tabbar__indicator', '[data-glass-kind="capsule"]']) {
      for (const el of app.querySelectorAll(sel)) {
        if (!isVis(el)) continue;
        const csVal = cornerShapeOf(getComputedStyle(el));
        if (/superellipse\\s*\\(\\s*(?!1(?:\\.0+)?\\s*\\))/i.test(csVal)) {
          cornerViolations.push({ sel, cls: String(el.className).slice(0, 70), cornerShape: csVal });
        }
      }
    }

    return {
      ok: samples.length > 0 && samples.every((s) => s.ok) && cornerViolations.length === 0,
      sampleCount: samples.length,
      samples: samples.slice(0, 8),
      failedSamples: samples.filter((s) => !s.ok).slice(0, 8),
      cornerViolations,
    };
  })()`);
}

async function runPureCircleGeometryCheck(cdp) {
  return cdp.evaluate(`(() => {
    const results = [];
    const mounted = [];
    const makeFixed = (tag, cls, w, h, left, top, extraCss) => {
      const el = document.createElement(tag || 'div');
      if (cls) el.className = cls;
      el.style.cssText = 'position:fixed;left:' + left + 'px;top:' + top + 'px;width:' + w + 'px;height:' + h + 'px;box-sizing:border-box;' + (extraCss || '');
      document.body.appendChild(el);
      mounted.push(el);
      return el;
    };
    const brIsHalf = (br, side) => {
      const vals = br.split(/\\s+/).filter(Boolean);
      if (!vals.length) return false;
      return vals.every((v) => (v.endsWith('%') ? Math.abs(parseFloat(v) - 50) <= 0.5 : Math.abs(parseFloat(v) - side / 2) <= 0.5));
    };
    try {
      const cases = [
        { name: '.c-capsule.c-capsule--round 64x64', cls: 'c-capsule c-capsule--round', side: 64, left: 180, top: 220 },
        { name: '.g-glass-surface.g-glass-surface--circle 64x64', cls: 'g-glass-surface g-glass-surface--circle', side: 64, left: 420, top: 220 },
      ];
      for (const c of cases) {
        // 源探针放到屏幕外只取 computed 轮廓，避免与置顶命中探针互相遮挡
        const src = makeFixed('div', c.cls, c.side, c.side, -10000, -10000, c.cls.includes('g-glass-surface') ? 'aspect-ratio:1/1;' : '');
        const selfCs = getComputedStyle(src);
        const beforeCs = getComputedStyle(src, '::before');
        const selfClip = selfCs.clipPath || 'none';
        const beforeClip = beforeCs.clipPath || 'none';
        const useBefore = beforeClip !== 'none';
        const effClip = useBefore ? beforeClip : selfClip;
        const srcCornerShape = (useBefore ? (beforeCs.cornerShape || beforeCs.getPropertyValue('corner-shape')) : (selfCs.cornerShape || selfCs.getPropertyValue('corner-shape'))) || selfCs.cornerShape || 'round';
        const cornerShapeOk = !/superellipse\\s*\\(\\s*(?!1(?:\\.0+)?\\s*\\))/i.test(String(srcCornerShape));
        const selfBrOk = brIsHalf(selfCs.borderTopLeftRadius, c.side) || brIsHalf(beforeCs.borderTopLeftRadius, c.side);
        const clipCircleOk = effClip.startsWith('circle(') ||
          (/^\\s*path\\(/i.test(effClip) && (effClip.match(/[aA]/g) || []).length >= 4 && !/polygon/i.test(effClip));
        const shapeStyleOk = effClip !== 'none' ? clipCircleOk : selfBrOk;

        // 把实际承担轮廓的 computed clip-path / border-radius / corner-shape 原样应用到纯色不透明置顶探针，做真实命中测试
        const probeCss = 'background:rgb(255,0,0);background-image:none;box-shadow:none;pointer-events:auto;z-index:2147483647;' +
          'clip-path:' + (effClip === 'none' ? 'none' : effClip) + ';' +
          'border-radius:' + (useBefore && beforeCs.borderTopLeftRadius !== '0px' ? beforeCs.borderRadius : selfCs.borderRadius) + ';' +
          'corner-shape:' + srcCornerShape + ';';
        const probe = makeFixed('div', '', c.side, c.side, c.left, c.top, probeCss);
        void probe.offsetWidth;
        const R = c.side / 2;
        const hit = (x, y) => {
          const h = document.elementFromPoint(x, y);
          return h === probe || !!(h && probe.contains(h));
        };
        const cx = c.left + R;
        const cy = c.top + R;
        const d = c.side * 0.04; // 距角 0.04*minSide 的 45° 点必须在圆外
        const cornersOutside = [
          hit(c.left + d, c.top + d),
          hit(c.left + c.side - d, c.top + d),
          hit(c.left + c.side - d, c.top + c.side - d),
          hit(c.left + d, c.top + c.side - d),
        ].map((v) => !v);
        const edgesInside = [
          hit(cx, c.top + 2),
          hit(c.left + c.side - 2, cy),
          hit(cx, c.top + c.side - 2),
          hit(c.left + 2, cy),
        ];
        const rIn = R * 0.96 / Math.SQRT2;
        const rOut = R * 1.04 / Math.SQRT2;
        const diagIn = [hit(cx - rIn, cy - rIn), hit(cx + rIn, cy - rIn), hit(cx + rIn, cy + rIn), hit(cx - rIn, cy + rIn)];
        const diagOut = [hit(cx - rOut, cy - rOut), hit(cx + rOut, cy - rOut), hit(cx + rOut, cy + rOut), hit(cx - rOut, cy + rOut)].map((v) => !v);
        const geometryOk = cornersOutside.every(Boolean) && edgesInside.every(Boolean) && diagIn.every(Boolean) && diagOut.every(Boolean);
        const brFourEqual = Math.abs(parseFloat(selfCs.borderTopLeftRadius) - parseFloat(selfCs.borderTopRightRadius)) < 0.5 &&
          Math.abs(parseFloat(selfCs.borderTopLeftRadius) - parseFloat(selfCs.borderBottomLeftRadius)) < 0.5;
        results.push({
          name: c.name,
          selfClip,
          beforeClip,
          effClip,
          selfBorderRadius: selfCs.borderRadius,
          beforeBorderRadius: beforeCs.borderRadius,
          cornerShape: String(srcCornerShape),
          cornerShapeOk,
          selfBrOk,
          clipCircleOk,
          shapeStyleOk,
          brFourEqual,
          cornersOutside,
          edgesInside,
          diagIn,
          diagOut,
          geometryOk,
          ok: cornerShapeOk && shapeStyleOk && geometryOk,
        });
      }
    } finally {
      for (const n of mounted) n.remove();
    }
    const clean = mounted.every((n) => !n.isConnected);
    return { ok: results.length > 0 && results.every((r) => r.ok) && clean, clean, results };
  })()`);
}

async function runEdgeToEdgeShellCheck(cdp) {
  return cdp.evaluate(`(() => {
    ${JS_HELPERS}
    const app = Array.from(document.querySelectorAll('.l-glass-app')).find(isVis);
    if (!app) return { ok: false, reason: '未找到可见 .l-glass-app' };
    const main = app.querySelector('.l-main');
    const stage = main ? main.querySelector(':scope > .l-stage') || main.querySelector('.l-stage') : null;
    const slot = app.querySelector('.g-app-bottom-slot');
    const topbar = app.querySelector('.c-topbar');
    if (!main || !stage || !slot || !topbar) {
      return { ok: false, reason: '缺少壳层必要节点', hasMain: !!main, hasStage: !!stage, hasSlot: !!slot, hasTopbar: !!topbar };
    }
    const slotPos = getComputedStyle(slot).position;
    const topbarPos = getComputedStyle(topbar).position;
    const mainR = main.getBoundingClientRect();
    const stageR = stage.getBoundingClientRect();
    const probe = document.createElement('div');
    probe.style.cssText = 'position:fixed;left:-10000px;top:0;width:0;height:var(--toolbar-h);visibility:hidden;pointer-events:none;';
    document.body.appendChild(probe);
    const toolbarH = probe.getBoundingClientRect().height;
    probe.remove();
    const stagePadTop = parseFloat(getComputedStyle(stage).paddingTop);
    const screens = Array.from(stage.querySelectorAll('.l-glass-screen')).filter(isVis).map((el) => {
      const cs = getComputedStyle(el);
      return {
        marginTop: cs.marginTop,
        inlinePaddingTop: el.style.getPropertyValue('padding-top'),
        inlineMarginTop: el.style.getPropertyValue('margin-top'),
        ok: Math.abs(parseFloat(cs.marginTop) || 0) <= 0.5 && !el.style.getPropertyValue('padding-top') && !el.style.getPropertyValue('margin-top'),
      };
    });
    const topDiff = Math.abs(stageR.top - mainR.top);
    const bottomDiff = Math.abs(stageR.bottom - mainR.bottom);
    const expectedToolbarH = toolbarH > 0 ? toolbarH : 52;
    const ok = slotPos === 'absolute' &&
      (topbarPos === 'absolute' || topbarPos === 'fixed') &&
      topDiff <= 2 && bottomDiff <= 2 &&
      Math.abs(stagePadTop - expectedToolbarH) <= 2 &&
      screens.length > 0 && screens.every((s) => s.ok) &&
      ['true', 'false'].includes(slot.getAttribute('data-minimized'));
    return {
      ok,
      slotPosition: slotPos,
      slotDataMinimized: slot.getAttribute('data-minimized'),
      topbarPosition: topbarPos,
      stageTopDiff: topDiff,
      stageBottomDiff: bottomDiff,
      stagePaddingTop: stagePadTop,
      expectedToolbarH,
      screens: screens.slice(0, 4),
    };
  })()`);
}

async function measureTransparencyCurve(cdp, theme) {
  return cdp.evaluate(`(() => {
    ${JS_HELPERS}
    const kinds = ['chrome', 'panel', 'capsule', 'dock', 'menu', 'sheet', 'toast', 'thumb'];
    const root = document.documentElement;
    const prevInline = root.style.getPropertyValue('--gd-transparency');
    const prevPrio = root.style.getPropertyPriority('--gd-transparency');
    const styleEl = document.createElement('style');
    styleEl.textContent = '.g-glass-surface, .g-glass-surface::before { transition: none !important; animation: none !important; }';
    document.head.appendChild(styleEl);

    const isTopLevel = (el) => !el.parentElement?.closest('.g-glass-surface') && el.getAttribute('data-glass-nested') !== 'true';
    const targets = {};
    const missingKinds = [];
    for (const kind of kinds) {
      const samples = Array.from(document.querySelectorAll('.l-glass-app .g-glass-surface[data-glass-kind="' + kind + '"]'))
        .filter((el) => isVis(el) && isTopLevel(el));
      const sample = samples.find((el) => el.classList.contains('fw-kind-sample')) || samples[0] || null;
      if (!sample) missingKinds.push(kind);
      else targets[kind] = sample;
    }

    const canvas = document.createElement('canvas');
    canvas.width = 1;
    canvas.height = 1;
    const ctx = canvas.getContext('2d');
    const colorAlpha = (cssColor) => {
      if (!cssColor || cssColor === 'transparent' || cssColor === 'rgba(0, 0, 0, 0)') return 0;
      try {
        ctx.clearRect(0, 0, 1, 1);
        ctx.fillStyle = 'rgba(0,0,0,0)';
        ctx.fillStyle = cssColor;
        ctx.fillRect(0, 0, 1, 1);
        return ctx.getImageData(0, 0, 1, 1).data[3] / 255;
      } catch {
        return null;
      }
    };

    const raw = {};
    for (const kind of Object.keys(targets)) raw[kind] = { self: [], before: [], vars: [] };
    try {
      for (const t of ['0', '0.5', '1']) {
        root.style.setProperty('--gd-transparency', t);
        void root.offsetHeight;
        for (const kind of Object.keys(targets)) {
          const el = targets[kind];
          const veilRaw = getComputedStyle(el).getPropertyValue('--gd-veil-a');
          const veilVal = parseFloat(veilRaw);
          raw[kind].self.push(Number.isFinite(veilVal) ? veilVal : null);
          raw[kind].before.push(null);
          raw[kind].vars.push(getComputedStyle(el).getPropertyValue('--gd-coating').trim());
        }
      }
    } finally {
      if (prevInline) root.style.setProperty('--gd-transparency', prevInline, prevPrio);
      else root.style.removeProperty('--gd-transparency');
      styleEl.remove();
      void root.offsetHeight;
    }

    const curves = {};
    for (const kind of Object.keys(raw)) {
      const entry = raw[kind];
      const layers = [
        { layer: 'self', vals: entry.self },
        { layer: '::before', vals: entry.before },
      ].filter((x) => x.vals.every((v) => typeof v === 'number' && Number.isFinite(v)));
      layers.sort((a, b) => {
        const da = (a.vals[0] - a.vals[2]);
        const db = (b.vals[0] - b.vals[2]);
        if (Math.abs(db - da) > 1e-4) return db - da;
        return (b.vals[0] - b.vals[2]) !== 0 || (a.vals[0] - a.vals[2]) !== 0 ? Math.abs(db) - Math.abs(da) : b.vals[0] - a.vals[0];
      });
      const chosen = layers[0] || { layer: 'none', vals: [0, 0, 0] };
      curves[kind] = {
        layer: chosen.layer,
        t0: Number(chosen.vals[0].toFixed(4)),
        t05: Number(chosen.vals[1].toFixed(4)),
        t1: Number(chosen.vals[2].toFixed(4)),
      };
    }

    const monotonicAll = Object.values(curves).every((c) => c.t05 <= c.t0 + 0.005 && c.t1 <= c.t05 + 0.005);
    const strictKinds = ['capsule', 'panel', 'menu'];
    const strictOk = strictKinds.every((k) => curves[k] && curves[k].t0 > curves[k].t1 + 0.05);
    const cap = curves.capsule;
    const menu = curves.menu;
    const sheet = curves.sheet;
    const panel = curves.panel;
    const capsuleDrop = cap ? cap.t0 - cap.t1 : 0;
    const menuDrop = menu ? menu.t0 - menu.t1 : 0;
    const menuFloorDelta = menu && cap ? menu.t1 - cap.t1 : -1;
    const panelFloorDelta = panel && cap ? panel.t1 - cap.t1 : -1;
    const sheetFloorDelta = sheet && cap ? sheet.t1 - cap.t1 : -1;
    const highFloorOk = menuFloorDelta >= 0.12 && Math.max(sheetFloorDelta, panelFloorDelta) >= 0.12;
    const curveShapeDiffOk = capsuleDrop > menuDrop + 0.005;

    return {
      theme: ${JSON.stringify(theme)},
      ok: missingKinds.length === 0 && monotonicAll && strictOk && highFloorOk && curveShapeDiffOk,
      missingKinds,
      monotonicAll,
      strictOk,
      highFloorOk,
      curveShapeDiffOk,
      capsuleDrop: Number(capsuleDrop.toFixed(4)),
      menuDrop: Number(menuDrop.toFixed(4)),
      menuFloorDelta: Number(menuFloorDelta.toFixed(4)),
      panelFloorDelta: Number(panelFloorDelta.toFixed(4)),
      sheetFloorDelta: Number(sheetFloorDelta.toFixed(4)),
      curves,
    };
  })()`);
}

async function pressArrowKey(cdp, key) {
  const map = {
    ArrowRight: { code: 'ArrowRight', vk: 39 },
    ArrowLeft: { code: 'ArrowLeft', vk: 37 },
    ArrowUp: { code: 'ArrowUp', vk: 38 },
    ArrowDown: { code: 'ArrowDown', vk: 40 },
  };
  const info = map[key] || map.ArrowRight;
  await pressKey(cdp, { key, code: info.code, vk: info.vk });
}

async function runTransparencySliderCheck(cdp, baseUrl) {
  const beforeInfo = await cdp.evaluate(`(() => {
    const root = document.documentElement;
    const cs = getComputedStyle(root).getPropertyValue('--gd-transparency').trim();
    return {
      computed: cs,
      num: parseFloat(cs),
      inline: root.style.getPropertyValue('--gd-transparency'),
      priority: root.style.getPropertyPriority('--gd-transparency'),
      theme: root.getAttribute('data-theme'),
      hash: location.hash,
    };
  })()`);

  const result = {
    before: beforeInfo,
    foundSlider: false,
    changed: false,
    syncedInline: false,
    restoredBySlider: false,
    afterForward: null,
    afterRestore: null,
    navigatedToAppearance: false,
  };
  let failedMsg = null;
  try {
    let hasVisible = await cdp.evaluate(`(() => { ${JS_HELPERS} return Array.from(document.querySelectorAll('[data-gd-transparency-slider="true"]')).some(isVis); })()`);
    if (!hasVisible) {
      result.navigatedToAppearance = true;
      await cdp.evaluate(`(() => { if (location.hash) location.hash = ''; else window.dispatchEvent(new HashChangeEvent('hashchange')); })()`);
      await waitForJs(cdp, `firstVis('.l-app:not(.l-glass-app)') && Array.from(document.querySelectorAll('.c-nav__item')).some((el) => isVis(el) && /外观|Appearance/.test(el.textContent || ''))`, 8000, '切回经典 Gallery 侧栏');
      await clickJs(cdp, `Array.from(document.querySelectorAll('.c-nav__item')).find((el) => isVis(el) && /外观|Appearance/.test(el.textContent || ''))`, '经典侧栏「外观与令牌 / Appearance」');
      await waitForJs(cdp, `Array.from(document.querySelectorAll('[data-gd-transparency-slider="true"]')).some(isVis)`, 8000, '外观页可见 [data-gd-transparency-slider="true"]');
      hasVisible = true;
    }

    const meta = await cdp.evaluate(`(() => {
      ${JS_HELPERS}
      const holders = Array.from(document.querySelectorAll('[data-gd-transparency-slider="true"]')).filter(isVis);
      for (const holder of holders) {
        const ctrl = holder.matches('input[type="range"], [role="slider"]') ? holder : (holder.querySelector('input[type="range"], [role="slider"]') || holder);
        ctrl.scrollIntoView({ block: 'center', inline: 'center', behavior: 'instant' });
        ctrl.focus();
        const minAttr = ctrl.getAttribute('aria-valuemin') ?? ctrl.min ?? holder.getAttribute('aria-valuemin');
        const maxAttr = ctrl.getAttribute('aria-valuemax') ?? ctrl.max ?? holder.getAttribute('aria-valuemax');
        const nowAttr = ctrl.getAttribute('aria-valuenow') ?? (typeof ctrl.value === 'string' ? ctrl.value : null);
        const min = minAttr !== null && minAttr !== '' ? Number(minAttr) : 0;
        const max = maxAttr !== null && maxAttr !== '' ? Number(maxAttr) : 1;
        const now = nowAttr !== null && nowAttr !== '' ? Number(nowAttr) : NaN;
        const forwardKey = Number.isFinite(now) && now >= max - 1e-6 ? 'ArrowLeft' : 'ArrowRight';
        const reverseKey = forwardKey === 'ArrowLeft' ? 'ArrowRight' : 'ArrowLeft';
        return {
          found: true,
          holderTag: holder.tagName,
          holderCls: String(holder.className).slice(0, 80),
          ctrlTag: ctrl.tagName,
          ctrlRole: ctrl.getAttribute('role'),
          isRangeInput: ctrl.tagName === 'INPUT' && ctrl.type === 'range',
          focused: document.activeElement === ctrl || holder.contains(document.activeElement),
          min,
          max,
          now: Number.isFinite(now) ? now : null,
          forwardKey,
          reverseKey,
          inlineBefore: document.documentElement.style.getPropertyValue('--gd-transparency').trim(),
          computedBefore: getComputedStyle(document.documentElement).getPropertyValue('--gd-transparency').trim(),
        };
      }
      return { found: false };
    })()`);

    result.meta = meta;
    result.foundSlider = !!meta.found;
    if (!meta.found) throw new Error('未找到可聚焦的通透度滑块（[data-gd-transparency-slider="true"] 内应含 input[type=range] 或 [role=slider]）');

    const tBefore = parseFloat(meta.computedBefore);
    if (!Number.isFinite(tBefore)) throw new Error('根节点计算 --gd-transparency 非数值：' + meta.computedBefore);
    result.defaultIs055 = Math.abs(tBefore - 0.55) <= 0.02;

    await pressArrowKey(cdp, meta.forwardKey);
    await waitForJs(cdp, `Math.abs(parseFloat(getComputedStyle(document.documentElement).getPropertyValue('--gd-transparency')) - ${tBefore}) > 0.0001`, 4000, '滑块真实交互改变 <html> --gd-transparency');
    const afterForward = await cdp.evaluate(`(() => ({
      inline: document.documentElement.style.getPropertyValue('--gd-transparency').trim(),
      computed: getComputedStyle(document.documentElement).getPropertyValue('--gd-transparency').trim(),
      ariaNow: document.activeElement?.getAttribute?.('aria-valuenow') || document.activeElement?.value || null,
    }))()`);
    result.afterForward = afterForward;
    result.changed = Number.isFinite(parseFloat(afterForward.computed)) && Math.abs(parseFloat(afterForward.computed) - tBefore) > 0.0001;
    result.syncedInline = Number.isFinite(parseFloat(afterForward.inline)) && Math.abs(parseFloat(afterForward.inline) - parseFloat(afterForward.computed)) < 0.002;

    await pressArrowKey(cdp, meta.reverseKey);
    await waitForJs(cdp, `Math.abs(parseFloat(getComputedStyle(document.documentElement).getPropertyValue('--gd-transparency')) - ${tBefore}) < 0.002`, 4000, '反向按键恢复 Theme.transparency 原值');
    const afterRestore = await cdp.evaluate(`getComputedStyle(document.documentElement).getPropertyValue('--gd-transparency').trim()`);
    result.afterRestore = afterRestore;
    result.restoredBySlider = Math.abs(parseFloat(afterRestore) - tBefore) < 0.002;
  } catch (e) {
    failedMsg = e.message;
  } finally {
    // 确保回到 #framework 且主题/通透度/滚动位置恢复，供后续断言与 Part B 截图使用
    try {
      await cdp.send('Page.navigate', { url: `${baseUrl}#framework` });
      await waitForJs(cdp, `(() => { const app = Array.from(document.querySelectorAll('.l-app.l-glass-app')).find(isVis); const sec = document.getElementById('fw-sec-surfaces'); return location.hash === '#framework' && app && sec && isVis(sec); })()`, 15000, '恢复 #framework 框架页');
      await setTheme(cdp, beforeInfo.theme === 'dark' ? 'dark' : 'light');
      await cdp.evaluate(`((inlineVal, prio) => {
        ${JS_HELPERS}
        const root = document.documentElement;
        if (inlineVal) root.style.setProperty('--gd-transparency', inlineVal, prio || '');
        else root.style.removeProperty('--gd-transparency');
        const st = activeStage();
        if (st) { st.scrollTop = 0; st.dispatchEvent(new Event('scroll')); }
      })(${JSON.stringify(beforeInfo.inline)}, ${JSON.stringify(beforeInfo.priority)})`);
      await sleep(350);
    } catch (restoreErr) {
      failedMsg = (failedMsg ? failedMsg + '；' : '') + '恢复 #framework 状态异常：' + restoreErr.message;
    }
  }

  result.error = failedMsg;
  result.ok = !failedMsg && result.foundSlider && result.defaultIs055 && result.changed && result.syncedInline && result.restoredBySlider;
  return result;
}

async function measureTransparencyEndpointWcag(cdp, tValue) {
  const rootPrev = await cdp.evaluate(`({
    inline: document.documentElement.style.getPropertyValue('--gd-transparency'),
    priority: document.documentElement.style.getPropertyPriority('--gd-transparency'),
  })`);
  const perTheme = [];
  try {
    for (const theme of ['light', 'dark']) {
      await setTheme(cdp, theme);
      await cdp.evaluate(`(() => {
        document.documentElement.style.setProperty('--gd-transparency', ${JSON.stringify(String(tValue))});
      })()`);
      await sleep(320);

      const samples = [];
      for (const p of [{ label: 'surfaces', targetId: 'fw-sec-surfaces' }, { label: 'tabs', targetId: 'fw-sec-tabs' }]) {
        await cdp.evaluate(`(() => {
          ${JS_HELPERS}
          const sec = document.getElementById(${JSON.stringify(p.targetId)});
          const st = activeStage();
          if (sec && st) {
            const sr = sec.getBoundingClientRect();
            st.scrollTop = Math.max(0, st.scrollTop + (sr.top - 76));
          }
        })()`);
        await sleep(350);
        samples.push(await measureContrastForCurrentView(cdp, theme, p.label));
      }
      const failures = samples.flatMap((s) => s.failuresPrimary.map((f) => ({ ...f, pos: s.position })));
      const sampledPrimary = samples.reduce((sum, s) => sum + s.sampledPrimary, 0);
      const readabilityKinds = ['menu', 'sheet', 'panel', 'toast'];
      const readabilityMin = {};
      for (const kind of readabilityKinds) {
        const ratios = samples.map((s) => s.byKindPrimary?.[kind]?.ratio).filter((v) => typeof v === 'number');
        readabilityMin[kind] = ratios.length ? Math.min(...ratios) : null;
      }
      const readabilityOk = readabilityKinds.every((k) => readabilityMin[k] !== null && readabilityMin[k] >= 4.5);
      perTheme.push({
        theme,
        ok: failures.length === 0 && sampledPrimary >= 12 && readabilityOk,
        sampledPrimary,
        minPrimaryContrast: samples.map((s) => s.minPrimaryContrast).filter((v) => v !== null).reduce((m, v) => Math.min(m, v), Infinity),
        readabilityMin,
        failures: failures.slice(0, 8),
      });
    }
  } finally {
    await cdp.evaluate(`((prevInline, prio) => {
      ${JS_HELPERS}
      const root = document.documentElement;
      if (prevInline) root.style.setProperty('--gd-transparency', prevInline, prio || '');
      else root.style.removeProperty('--gd-transparency');
      const st = activeStage();
      if (st) { st.scrollTop = 0; st.dispatchEvent(new Event('scroll')); }
    })(${JSON.stringify(rootPrev.inline)}, ${JSON.stringify(rootPrev.priority)})`);
  }
  return { t: tValue, ok: perTheme.length === 2 && perTheme.every((x) => x.ok), perTheme };
}

/* ==========================================================================
   截图与基线对比
   ========================================================================== */
async function captureElementShot(cdp, outPath, { selector, fixedRect, scrollIntoCenter = true, topOffset = 76, pad = 8 }) {
  const box = await cdp.evaluate(`(() => {
    ${JS_HELPERS}
    const fixed = ${fixedRect ? JSON.stringify(fixedRect) : 'null'};
    if (fixed) {
      const st = activeStage();
      if (st) st.scrollTop = fixed.stageScrollTop ?? 0;
      return { x: fixed.x, y: fixed.y, width: fixed.width, height: fixed.height };
    }
    const sel = ${JSON.stringify(selector)};
    const target = document.querySelector(sel);
    if (!target) return { error: '找不到截图目标: ' + sel };
    const padPx = ${pad};
    if (${scrollIntoCenter ? 'true' : 'false'}) {
      target.scrollIntoView({ block: 'center', inline: 'center', behavior: 'instant' });
    }
    const r = target.getBoundingClientRect();
    if (r.top - padPx < 62 || r.bottom + padPx > window.innerHeight - 6) {
      const st = activeStage();
      if (st) {
        st.scrollTop = Math.max(0, st.scrollTop + (r.top - padPx - ${topOffset}));
      }
    }
    const r2 = target.getBoundingClientRect();
    const x = Math.round(r2.left - padPx);
    const y = Math.round(r2.top - padPx);
    const width = Math.round(r2.width + padPx * 2);
    const height = Math.round(r2.height + padPx * 2);
    return { x, y, width, height };
  })()`);
  if (box.error) throw new Error(box.error);
  const x = Math.max(0, Math.min(VIEWPORT.width - 1, box.x));
  const y = Math.max(0, Math.min(VIEWPORT.height - 1, box.y));
  const width = Math.max(1, Math.min(VIEWPORT.width - x, box.width));
  const height = Math.max(1, Math.min(VIEWPORT.height - y, box.height));
  const clamped = width !== box.width || height !== box.height || x !== box.x || y !== box.y;
  // 确保视口干净：无焦点环、鼠标不在目标上
  await cdp.send('Input.dispatchMouseEvent', { type: 'mouseMoved', x: 2, y: 2 });
  await cdp.evaluate(`new Promise((resolve) => {
    if (document.activeElement && document.activeElement.blur) document.activeElement.blur();
    requestAnimationFrame(() => requestAnimationFrame(() => setTimeout(resolve, 120)));
  })`, true);
  const shot = await cdp.send('Page.captureScreenshot', {
    format: 'png',
    captureBeyondViewport: false,
    clip: { x, y, width, height, scale: 1 },
  });
  const buf = Buffer.from(shot.data, 'base64');
  fs.mkdirSync(path.dirname(outPath), { recursive: true });
  fs.writeFileSync(outPath, buf);
  return { file: path.basename(outPath), bytes: buf.length, width, height, x, y, rawX: box.x, rawY: box.y, rawWidth: box.width, rawHeight: box.height, clamped };
}

async function injectFreezeStyle(cdp) {
  await cdp.evaluate(`(() => {
    if (document.getElementById('gd-visual-test-freeze')) return true;
    const s = document.createElement('style');
    s.id = 'gd-visual-test-freeze';
    s.textContent = [
      '*, *::before, *::after { animation: none !important; transition: none !important; caret-color: transparent !important; }',
      'html, body, * { scroll-behavior: auto !important; }',
      '.l-stage .c-card { content-visibility: visible !important; }'
    ].join('\\n');
    document.head.appendChild(s);
    return true;
  })()`);
  await cdp.evaluate(`new Promise((resolve) => {
    const done = () => requestAnimationFrame(() => requestAnimationFrame(() => setTimeout(resolve, 250)));
    if (document.fonts && document.fonts.ready) document.fonts.ready.then(done, done);
    else done();
  })`, true);
}

function listPngs(dir) {
  if (!fs.existsSync(dir)) return [];
  return fs.readdirSync(dir).filter((f) => f.toLowerCase().endsWith('.png')).sort();
}

function compareBaselines({ platformDir, actualDir, channelTolerance, threshold, diffDir, expectedFiles }) {
  const baselineFiles = listPngs(platformDir);
  const actualFiles = listPngs(actualDir);
  const allNames = [...new Set([...baselineFiles, ...actualFiles])].sort();
  const results = [];
  let failed = 0;
  if (baselineFiles.length === 0 || allNames.length === 0) {
    return { total: 0, failed: 1, fatal: `基线目录为空或不存在（0 张基线 PNG）：${platformDir}`, results: [{ status: 'empty_baseline_dir', dir: platformDir }] };
  }
  for (const name of allNames) {
    const bPath = path.join(platformDir, name);
    const aPath = path.join(actualDir, name);
    const expected = !expectedFiles || expectedFiles.includes(name);
    if (!expected) {
      failed++;
      results.push({ file: name, status: 'unexpected_baseline', mismatchRatio: 1 });
      continue;
    }
    if (!fs.existsSync(bPath)) {
      failed++;
      results.push({ file: name, status: 'missing_baseline', mismatchRatio: 1 });
      continue;
    }
    if (!fs.existsSync(aPath)) {
      failed++;
      results.push({ file: name, status: 'missing_actual', mismatchRatio: 1 });
      continue;
    }
    try {
      const bBuf = fs.readFileSync(bPath);
      const aBuf = fs.readFileSync(aPath);
      if (bBuf.length === 0 || aBuf.length === 0) {
        failed++;
        results.push({ file: name, status: 'empty_png', mismatchRatio: 1 });
        continue;
      }
      const baseImg = decodePng(bBuf);
      const actualImg = decodePng(aBuf);
      const stat = diffImages(baseImg, actualImg, channelTolerance);
      const pass = !stat.dimensionMismatch && stat.mismatchRatio <= threshold;
      let heatmapFile = null;
      if (!pass) {
        failed++;
        if (!stat.dimensionMismatch) {
          const hm = buildDiffHeatmapPng(baseImg, actualImg, channelTolerance);
          heatmapFile = path.join(diffDir, name.replace(/\.png$/i, '.diff.png'));
          fs.mkdirSync(path.dirname(heatmapFile), { recursive: true });
          fs.writeFileSync(heatmapFile, hm);
        }
      }
      results.push({
        file: name,
        status: pass ? 'pass' : 'fail',
        width: actualImg.width,
        height: actualImg.height,
        baselineBytes: bBuf.length,
        actualBytes: aBuf.length,
        heatmapFile,
        ...stat,
      });
    } catch (e) {
      failed++;
      results.push({ file: name, status: 'decode_or_diff_error', error: e.message, mismatchRatio: 1 });
    }
  }
  if (results.length === 0) {
    failed++;
  }
  return { total: results.length, failed, results };
}

/* ==========================================================================
   主流程
   ========================================================================== */
async function main() {
  let args;
  try {
    args = parseArgs(process.argv.slice(2));
  } catch (e) {
    console.error(`ERROR: ${e.message}`);
    process.exit(1);
  }
  if (args.help) {
    console.log('GlassDesign Web 视觉门禁：node scripts/verify-visual-web.mjs [--update-baseline] [--skip-build] [--platform=windows] [--baselines-dir=<dir>] [--channel-tolerance=16] [--threshold=0.01] [--keep-artifacts] [--artifacts-dir=<dir>]');
    return;
  }

  const platformDir = path.join(args.baselinesDir, args.platform);
  const workDir = fs.mkdtempSync(path.join(os.tmpdir(), 'gd-visual-web-'));
  const distDir = path.join(workDir, 'dist');
  const actualDir = path.join(workDir, 'actual');
  const diffDir = path.join(workDir, 'diffs');
  const chromeProfileDir = path.join(workDir, 'chrome-profile');
  fs.mkdirSync(distDir, { recursive: true });
  fs.mkdirSync(actualDir, { recursive: true });
  fs.mkdirSync(diffDir, { recursive: true });
  fs.mkdirSync(chromeProfileDir, { recursive: true });

  let chromeProc = null;
  let chromeExe = null;
  let server = null;
  let cdp = null;
  const report = {
    startedAt: new Date().toISOString(),
    platform: args.platform,
    args: {
      updateBaseline: args.updateBaseline,
      skipBuild: args.skipBuild,
      baselinesDir: args.baselinesDir,
      platformDir,
      channelTolerance: args.channelTolerance,
      threshold: args.threshold,
    },
    checks: [],
    contrast: {},
    screenshots: [],
    visualDiff: null,
    pageErrors: [],
    consoleErrors: [],
  };
  const addCheck = (name, ok, detail) => {
    report.checks.push({ name, ok: !!ok, detail });
    console.log(`${ok ? '[PASS]' : '[FAIL]'} ${name}${!ok ? ' -> ' + JSON.stringify(detail) : ''}`);
  };

  try {
    // ---------- 1. 构建 WASM 到临时目录 ----------
    const cargoTargetDir = process.env.CARGO_TARGET_DIR
      ? path.resolve(REPO_ROOT, process.env.CARGO_TARGET_DIR)
      : path.join(REPO_ROOT, 'target/agent-visual');
    const wasmPath = path.join(cargoTargetDir, 'wasm32-unknown-unknown/release/glass_design_gallery.wasm');
    if (!args.skipBuild) {
      console.log('[BUILD] cargo build -p glass-design-gallery --target wasm32-unknown-unknown --release');
      runCommand('cargo', ['build', '-p', 'glass-design-gallery', '--target', 'wasm32-unknown-unknown', '--release'], {
        cwd: REPO_ROOT,
        stdio: 'inherit',
        env: {
          ...process.env,
          CARGO_TARGET_DIR: cargoTargetDir,
          CARGO_BUILD_JOBS: process.env.CARGO_BUILD_JOBS || '4',
        },
      });
    }
    if (!fs.existsSync(wasmPath) || fs.statSync(wasmPath).size === 0) {
      throw new Error(`找不到编译产出的 WASM：${wasmPath}（去掉 --skip-build 先完整构建）`);
    }
    console.log('[BUILD] wasm-bindgen -> 临时目录');
    runCommand('wasm-bindgen', [
      '--target', 'web',
      '--no-typescript',
      '--remove-name-section',
      '--remove-producers-section',
      '--out-name', 'glass_design_gallery',
      '--out-dir', distDir,
      wasmPath,
    ], { cwd: REPO_ROOT, stdio: 'inherit' });

    // 复用仓库的 Gallery HTML（引用 ./glass_design_gallery.js）与 wallpaper.js，不触碰 应用/ui/dist
    const tplHtml = path.join(REPO_ROOT, '应用/ui/dist/index.html');
    fs.copyFileSync(tplHtml, path.join(distDir, 'index.html'));
    const wpJs = path.join(REPO_ROOT, 'host/assets/wallpaper.js');
    if (fs.existsSync(wpJs)) fs.copyFileSync(wpJs, path.join(distDir, 'wallpaper.js'));

    const served = await startStaticServer(distDir);
    server = served.server;
    const baseUrl = `http://127.0.0.1:${served.port}/index.html`;

    // ---------- 2. 启动 Chrome ----------
    chromeExe = findChrome();
    if (!chromeExe) throw new Error('未找到 Chrome/Chromium/Edge。请设置 CHROME_PATH 环境变量。');
    report.chrome = chromeExe;
    console.log(`[CHROME] ${chromeExe}`);

    chromeProc = spawn(chromeExe, [
      '--headless=new',
      '--disable-dev-shm-usage',
      '--no-first-run',
      '--no-default-browser-check',
      '--no-sandbox',
      '--window-size=1280,900',
      '--force-device-scale-factor=1',
      '--disable-gpu',
      '--disable-lcd-text',
      '--force-color-profile=srgb',
      '--hide-scrollbars',
      '--disable-background-timer-throttling',
      '--disable-renderer-backgrounding',
      '--disable-backgrounding-occluded-windows',
      '--remote-debugging-port=0',
      `--user-data-dir=${chromeProfileDir}`,
      'about:blank',
    ], { stdio: ['ignore', 'pipe', 'pipe'] });

    let chromeStderr = '';
    chromeProc.stderr.on('data', (d) => { chromeStderr = (chromeStderr + d.toString()).slice(-8000); });
    chromeProc.stdout.resume();

    // 等待 DevToolsActivePort
    const portFile = path.join(chromeProfileDir, 'DevToolsActivePort');
    let debugPort = null;
    for (let i = 0; i < 150; i++) {
      if (chromeProc.exitCode !== null) throw new Error(`Chrome 提前退出 code=${chromeProc.exitCode}\n${chromeStderr}`);
      if (fs.existsSync(portFile)) {
        const content = fs.readFileSync(portFile, 'utf8').trim().split(/\r?\n/);
        const p = Number(content[0]);
        if (Number.isInteger(p) && p > 0) { debugPort = p; break; }
      }
      await sleep(100);
    }
    if (!debugPort) throw new Error(`Chrome DevTools 端口未就绪\n${chromeStderr}`);

    let pageTarget = null;
    for (let i = 0; i < 80; i++) {
      try {
        const r = await fetchJson(`http://127.0.0.1:${debugPort}/json/list`);
        const pages = Array.isArray(r.body) ? r.body.filter((t) => t.type === 'page') : [];
        if (pages.length > 0) { pageTarget = pages[0]; break; }
      } catch { /* retry */ }
      await sleep(100);
    }
    if (!pageTarget) throw new Error('未找到 Chrome page target');

    cdp = new CdpClient(pageTarget.webSocketDebuggerUrl);
    await cdp.send('Page.enable');
    await cdp.send('Runtime.enable');
    await cdp.send('Log.enable');
    await cdp.send('Emulation.setDeviceMetricsOverride', {
      width: VIEWPORT.width,
      height: VIEWPORT.height,
      deviceScaleFactor: 1,
      mobile: false,
    });
    await cdp.send('Emulation.setEmulatedMedia', {
      features: [{ name: 'prefers-color-scheme', value: 'light' }],
    });

    // ---------- 3. 经典 Gallery 断言 ----------
    await cdp.send('Page.navigate', { url: `${baseUrl}?view=classic` });
    await waitForJs(cdp, `(() => {
      const app = firstVis('.l-app');
      return app && app.innerText.trim().length > 20 && !!firstVis('.c-capsule') && document.documentElement.hasAttribute('data-gd-version');
    })()`, 30000, '经典 Gallery 挂载完成');
    await sleep(800);

    {
      const classicTheme = await setTheme(cdp, 'light');
      addCheck('经典 Gallery light 主题生效', classicTheme.theme === 'light', classicTheme);
      const info = await cdp.evaluate(`(() => {
        ${JS_HELPERS}
        const app = activeApp();
        const capsules = Array.from(app.querySelectorAll('.c-capsule')).filter(isVis);
        // 经典 .c-capsule 的玻璃模糊位于 ::before 伪元素（21-toolbar-capsule.css），外壳自身 backdrop-filter 为 none 属设计如此
        const bfSelf = capsules.slice(0, 5).map((c) => getComputedStyle(c).backdropFilter);
        const bfBefore = capsules.slice(0, 5).map((c) => getComputedStyle(c, '::before').backdropFilter);
        const gdEffects = document.documentElement.getAttribute('data-gd-effects') || '';
        return { capsuleCount: capsules.length, sampleBackdropFilter: bfSelf, samplePseudoBeforeBackdropFilter: bfBefore, gdEffects, title: document.title };
      })()`);
      addCheck('经典首页渲染：可见 .l-app 与 .c-capsule 存在且非空', info.capsuleCount > 0, info);
      addCheck('经典非嵌套胶囊玻璃层（::before）backdrop-filter 非 none（符合当前 data-gd-effects 模式）', info.gdEffects !== 'solid' ? info.samplePseudoBeforeBackdropFilter.some((v) => v && v !== 'none') : true, info);
      const lay = await runLayoutChecks(cdp);
      addCheck('经典布局：.c-topbar 与 .l-app 左缘对齐 ≤2px', lay.ok && lay.topbarOk, lay);
      addCheck('经典侧栏展开时展开收起胶囊位于侧栏右上角（右距 16px ±2）', lay.ok && lay.navToggleOk, lay.navToggleGaps);
      addCheck('经典壳红绿灯三灯在位且位于侧栏头部左上、打光为边缘连续微凹渐变', lay.ok && lay.trafficLightCount === 3 && lay.trafficInHeader && lay.trafficConcaveOk, { count: lay.trafficLightCount, inHeader: lay.trafficInHeader, shadow: lay.trafficShadow });
      addCheck('经典布局：无页面级横向溢出 scrollWidth ≤ innerWidth+2', lay.ok && lay.overflowOk, lay);
      // 经典库内 .c-headline 令牌字重固定为 500（10-toolbar-base.css:51），框架页 h1.l-glass-screen__title 为 600
      const classicH1Ok = lay.ok && lay.headingWeights.length > 0 && lay.headingWeights.every((h) => h.weight >= 500);
      addCheck('经典主标题 h1.c-headline 字重符合经典令牌（≥500；框架页严格 ≥600）', classicH1Ok, lay.headingWeights);
      report.classicLightTheme = classicTheme;
    }

    // ---------- 4. #framework dogfood 页挂载与 light/dark 玻璃、对比度、布局断言 ----------
    await cdp.send('Page.navigate', { url: `${baseUrl}#framework` });
    await waitForJs(cdp, `(() => {
      const app = Array.from(document.querySelectorAll('.l-app.l-glass-app')).find(isVis);
      const sec = document.getElementById('fw-sec-surfaces');
      return app && sec && isVis(sec) && document.querySelectorAll('.fw-kind-sample').length === 8;
    })()`, 30000, '#framework 页 GlassFrameworkApp 挂载完成');
    await sleep(900);

    report.themes = {};
    for (const theme of ['light', 'dark']) {
      await setTheme(cdp, theme);
      // 回到顶部做布局断言（顶栏不透明度/对齐不受滚动影响，但统一干净状态）
      await cdp.evaluate(`(() => { ${JS_HELPERS} const st = activeStage(); if (st) st.scrollTop = 0; })()`);
      await sleep(350);
      const surf = await runGlassSurfaceChecks(cdp, theme);
      report.themes[theme] = report.themes[theme] || {};
      report.themes[theme].glass = surf;
      addCheck(`[${theme}] GlassSurface 顶层数量 > 0 且胶囊类圆角为 pill（≥半高*0.8 或 ≥50px）`, surf.topCount > 0 && surf.pillChecksOk, {
        pillCount: surf.pillCount, minPillRadius: surf.minPillRadius, rectSampleRadii: surf.rectSampleRadii.slice(0, 4), pillFailures: surf.pillFailures,
      });
      addCheck(`[${theme}] 胶囊圆角与普通矩形圆角有区分（pill 明显大于 panel 圆角）`, surf.minPillRadius > 40 && surf.rectSampleRadii.some((r) => r.radius < surf.minPillRadius * 0.6), {
        minPillRadius: surf.minPillRadius, sampleRectRadii: [...new Set(surf.rectSampleRadii.map((r) => r.radius))],
      });
      addCheck(`[${theme}] 顶层非嵌套玻璃面 backdropFilter 非 none（默认模糊档）`, surf.solidMode || surf.topBlurMissing.length === 0, surf.topBlurMissing);
      addCheck(`[${theme}] 嵌套玻璃面 backdropFilter 为 none（防叠玻璃生效，含 .fw-nested-child）`, surf.nestedCount > 0 && surf.nestedBlurPresent.length === 0 && surf.nestedSampleBf === 'none', {
        nestedCount: surf.nestedCount, nestedBlurPresent: surf.nestedBlurPresent, nestedSampleBf: surf.nestedSampleBf,
      });

      const lay = await runLayoutChecks(cdp);
      report.themes[theme].layout = lay;
      addCheck(`[${theme}] 布局：.c-topbar 与可见 .l-app 左缘差 ≤2px`, lay.ok && lay.topbarOk, lay.topbarOffsets);
      addCheck(`[${theme}] 侧栏展开时展开收起胶囊位于侧栏右上角（右距 16px ±2）`, lay.ok && lay.navToggleOk, lay.navToggleGaps);
      addCheck(`[${theme}] 红绿灯三灯在位且位于侧栏头部、打光为边缘连续微凹渐变`, lay.ok && lay.trafficLightCount === 3 && lay.trafficInHeader && lay.trafficConcaveOk, lay.trafficShadow);
      addCheck(`[${theme}] 布局：无页面级横向溢出 scrollWidth ≤ innerWidth+2`, lay.ok && lay.overflowOk, { innerWidth: lay.innerWidth, scrollWidth: lay.scrollWidth });
      addCheck(`[${theme}] 布局：主标题 h1 字重 ≥ 600`, lay.ok && lay.headingWeightOk, lay.headingWeights);

      // 分两个滚动位置采样玻璃面文字对比度：材质区（含 tint/嵌套）+ 标签栏/工具栏胶囊区
      const positions = [
        { label: 'surfaces', targetId: 'fw-sec-surfaces' },
        { label: 'tabs', targetId: 'fw-sec-tabs' },
      ];
      const conSamples = [];
      for (const p of positions) {
        await cdp.evaluate(`(() => {
          ${JS_HELPERS}
          const sec = document.getElementById('${p.targetId}');
          const st = activeStage();
          if (sec && st) {
            const sr = sec.getBoundingClientRect();
            st.scrollTop = Math.max(0, st.scrollTop + (sr.top - 76));
          }
        })()`);
        await sleep(450);
        conSamples.push(await measureContrastForCurrentView(cdp, theme, p.label));
      }
      // 回顶部让主标题区域文本（h1/desc 非玻璃面不计入玻璃内文本）状态归位
      await cdp.evaluate(`(() => { ${JS_HELPERS} const st = activeStage(); if (st) st.scrollTop = 0; })()`);
      await sleep(250);
      const allPrimaries = conSamples.flatMap((c) => {
        const list = [];
        if (c.minPrimaryContrast !== null) list.push({ ratio: c.minPrimaryContrast, detail: c.minPrimaryDetail, pos: c.position });
        return list;
      });
      const worstPrimary = allPrimaries.reduce((m, x) => (x.ratio < m.ratio ? x : m), { ratio: Infinity });
      const totalPrimarySamples = conSamples.reduce((s, c) => s + c.sampledPrimary, 0);
      const allFailures = conSamples.flatMap((c) => c.failuresPrimary.map((f) => ({ ...f, pos: c.position })));
      const minAll = conSamples.reduce((m, c) => (c.minAllContrast !== null && c.minAllContrast < m.ratio ? { ratio: c.minAllContrast, detail: c.minAllDetail, pos: c.position } : m), { ratio: Infinity });
      const conSummary = {
        positions: conSamples.map((c) => ({ position: c.position, sampledPrimary: c.sampledPrimary, sampledTotal: c.sampledTotal, minPrimaryContrast: c.minPrimaryContrast, minAllContrast: c.minAllContrast, bottomPrimary: c.bottomPrimary.slice(0, 3) })),
        minPrimaryContrast: worstPrimary.ratio === Infinity ? null : worstPrimary.ratio,
        minPrimaryDetail: worstPrimary.ratio === Infinity ? null : worstPrimary,
        minAllContrast: minAll.ratio === Infinity ? null : minAll.ratio,
        minAllDetail: minAll.ratio === Infinity ? null : minAll,
        failuresPrimary: allFailures,
      };
      report.themes[theme].contrast = conSummary;
      report.contrast[theme === 'light' ? 'minContrastLight' : 'minContrastDark'] = conSummary.minPrimaryContrast;
      addCheck(`[${theme}] 玻璃面内主文本 WCAG 对比度全部 ≥ 4.5:1（两位置共采样 ${totalPrimarySamples} 处主文本）`, totalPrimarySamples >= 12 && allFailures.length === 0, {
        minPrimaryContrast: conSummary.minPrimaryContrast, minPrimaryDetail: conSummary.minPrimaryDetail, failures: allFailures,
      });
    }

    // ---------- 4B. 审美结构红线与全局通透度分场景曲线断言（共 8 项新增 addCheck，使总数 36 -> 44） ----------
    // 4B.1 全局通透度分场景曲线：light / dark 各 1 项（每项内部测 8 档在 t=0/0.5/1 的 veil alpha）
    report.aesthetic = {};
    for (const theme of ['light', 'dark']) {
      const curveName = `[${theme}] 全局通透度分场景曲线：8 档单调不增、capsule/menu 严格净降且曲线斜率不同、menu/sheet/panel 高地板`;
      try {
        await setTheme(cdp, theme);
        const curve = await measureTransparencyCurve(cdp, theme);
        report.aesthetic[`transparencyCurve_${theme}`] = curve;
        addCheck(curveName, curve.ok, curve);
      } catch (e) {
        addCheck(curveName, false, e.message);
      }
    }

    // 4B.2-4B.4 水滴统一轮廓、1:1 纯圆几何命中、上下贯穿无夹心（统一 light 下测一次，临时探针当场清理）
    await setTheme(cdp, 'light');
    const dropletName = '水滴统一轮廓：非 1:1 胶囊为精确四弧 path（无 polygon）、无双轨 superellipse 且 ::before/::after 同曲线';
    try {
      const d = await runDropletOutlineCheck(cdp);
      report.aesthetic.dropletOutline = d;
      addCheck(dropletName, d.ok, d);
    } catch (e) {
      addCheck(dropletName, false, e.message);
    }

    const circleName = '1:1 胶囊/圆钮为几何纯圆轮廓（50% 半径/圆形裁剪且探针四角外命中、边中点内命中）';
    try {
      const c = await runPureCircleGeometryCheck(cdp);
      report.aesthetic.pureCircleGeometry = c;
      addCheck(circleName, c.ok, c);
    } catch (e) {
      addCheck(circleName, false, e.message);
    }

    // 新增第 45 项（仅新增本项，不改动其余 44 项任何逻辑）
    const lensCoatName = '镜片外涂层不遮挡高光/暗线：正常 SVG 镜片模式下 .g-glass-surface 本体、.c-capsule::before 与可见 .c-menu（若存在）的 background-color alpha 为 0，且可见 .c-menu backdrop-filter 含 url(';
    try {
      const lc = await cdp.evaluate(`(() => {
        ${JS_HELPERS}
        const canvas = document.createElement('canvas'); canvas.width = 1; canvas.height = 1;
        const ctx = canvas.getContext('2d');
        const alphaOf = (cssColor) => {
          ctx.clearRect(0, 0, 1, 1);
          ctx.fillStyle = 'rgba(0,0,0,0)'; ctx.fillStyle = cssColor; ctx.fillRect(0, 0, 1, 1);
          return ctx.getImageData(0, 0, 1, 1).data[3] / 255;
        };
        const gs = Array.from(document.querySelectorAll('.g-glass-surface[data-gd-lens-mounted="true"]')).filter(isVis);
        const caps = Array.from(document.querySelectorAll('.c-capsule[data-gd-lens-mounted="true"]')).filter(isVis);
        const menus = Array.from(document.querySelectorAll('.c-menu')).filter(isVis);
        const gsBad = gs.filter((el) => alphaOf(getComputedStyle(el).backgroundColor) > 0.001).map((el) => el.getAttribute('data-glass-kind'));
        const capBad = caps.filter((el) => alphaOf(getComputedStyle(el, '::before').backgroundColor) > 0.001).length;
        const menuBad = menus.filter((m) => alphaOf(getComputedStyle(m).backgroundColor) > 0.001 || !String(getComputedStyle(m).backdropFilter || '').includes('url(')).length;
        return { ok: gs.length > 0 && caps.length > 0 && gsBad.length === 0 && capBad === 0 && menuBad === 0, gsCount: gs.length, gsBad, capCount: caps.length, capBad, menuCount: menus.length, menuBad };
      })()`);
      addCheck(lensCoatName, lc.ok, lc);
    } catch (e) {
      addCheck(lensCoatName, false, e.message);
    }

    const edgeName = '上下贯穿与无夹心：底槽与顶栏绝对悬浮、.l-stage 顶底贯穿 .l-main 且无手工重复顶距';
    try {
      const e2e = await runEdgeToEdgeShellCheck(cdp);
      report.aesthetic.edgeToEdgeShell = e2e;
      addCheck(edgeName, e2e.ok, e2e);
    } catch (e) {
      addCheck(edgeName, false, e.message);
    }

    // 4B.5 通透度滑块真实键盘交互联动 Theme.transparency 与 <html> --gd-transparency（测完回 #framework 并恢复原值）
    const sliderName = '通透度滑块真实交互联动：data-gd-transparency-slider 键盘调节改变并同步 --gd-transparency（默认 0.55）';
    try {
      const s = await runTransparencySliderCheck(cdp, baseUrl);
      report.aesthetic.transparencySlider = s;
      addCheck(sliderName, s.ok, s);
    } catch (e) {
      addCheck(sliderName, false, e.message);
    }

    // 4B.6-4B.7 通透度两端 WCAG：t=1（超通透最透端）与 t=0（完全着色最实端）light/dark 主文本 ≥4.5:1
    for (const tValue of ['1', '0']) {
      const endName = `[通透度 t=${tValue}] light/dark 玻璃主文本 WCAG ≥4.5:1（重点覆盖 menu/sheet/panel/toast 高地板曲线）`;
      try {
        const wcag = await measureTransparencyEndpointWcag(cdp, tValue);
        report.aesthetic[`transparencyWcag_t${tValue}`] = wcag;
        addCheck(endName, wcag.ok, wcag);
      } catch (e) {
        addCheck(endName, false, e.message);
      }
    }

    // ---------- 5. #framework 交互断言（在冻结动画前完成） ----------
    await setTheme(cdp, 'light');
    // 先回到顶部
    await cdp.evaluate(`(() => { ${JS_HELPERS} const st = activeStage(); if (st) { st.scrollTop = 0; st.dispatchEvent(new Event('scroll')); } })()`);
    await sleep(350);

    // 5.1 GlassTabBar：点击切换 + 键盘 ArrowRight 自更新（省略 on_select）
    try {
      const beforeTab = await cdp.evaluate(`(() => {
        const sel = document.querySelector('#fw-main-tabbar [role="tab"][aria-selected="true"]');
        return sel ? sel.getAttribute('data-tab-id') : null;
      })()`);
      // 等最小化/主题/布局过渡完全静止后再做真实鼠标点击，避免 CI 负载下按压与抬起落在不同帧位置
      await cdp.evaluate(`(() => { ${JS_HELPERS} const st = activeStage(); if (st) { st.scrollTop = 0; st.dispatchEvent(new Event('scroll')); } })()`);
      await sleep(600);
      let clickOk = false;
      let lastClickErr = null;
      for (let attempt = 0; attempt < 3 && !clickOk; attempt++) {
        try {
          await cdp.evaluate(`new Promise((resolve) => requestAnimationFrame(() => requestAnimationFrame(() => setTimeout(resolve, 120))))`, true);
          await clickJs(cdp, `document.querySelector('#fw-main-tabbar [role="tab"][data-tab-id="music"]')`, 'TabBar 音乐 tab');
          await waitForJs(cdp, `document.querySelector('#fw-main-tabbar [role="tab"][data-tab-id="music"]')?.getAttribute('aria-selected') === 'true'`, 2500, '点击后 music aria-selected=true');
          clickOk = true;
        } catch (err) {
          lastClickErr = String(err && err.message ? err.message : err);
        }
      }
      if (!clickOk) throw new Error(lastClickErr || '点击未切换选中态');
      // 聚焦后再发 ArrowRight
      await cdp.evaluate(`document.querySelector('#fw-main-tabbar [role="tab"][data-tab-id="music"]')?.focus()`);
      await pressKey(cdp, { key: 'ArrowRight', code: 'ArrowRight', vk: 39 });
      await waitForJs(cdp, `document.querySelector('#fw-main-tabbar [role="tab"][data-tab-id="discover"]')?.getAttribute('aria-selected') === 'true'`, 3000, 'ArrowRight 后 discover aria-selected=true');
      const selCount = await cdp.evaluate(`document.querySelectorAll('#fw-main-tabbar [role="tab"][aria-selected="true"]').length`);
      addCheck('GlassTabBar 省略 on_select 时点击/ArrowRight 内部自更新且仅一项 aria-selected', beforeTab === 'home' && selCount === 1, { beforeTab, selCount });
    } catch (e) {
      addCheck('GlassTabBar 省略 on_select 时点击/ArrowRight 内部自更新且仅一项 aria-selected', false, e.message);
    }

    // 5.2 GlassNavigationStack：Push alpha -> 子页出现 -> 返回胶囊弹栈恢复根页
    try {
      await waitForJs(cdp, `(() => { const r = document.querySelector('.fw-stack-frame [data-stack-root="true"]'); return r && isVis(r); })()`, 3000, '路由栈初始根页可见');
      await clickJs(cdp, `Array.from(document.querySelectorAll('#fw-sec-nav button')).find((b) => b.textContent.trim().startsWith('Push 第一页'))`, 'Push 第一页 (alpha) 按钮');
      await waitForJs(cdp, `(() => { const p = document.querySelector('.fw-stack-frame [data-stack-page="alpha"]'); return p && isVis(p); })()`, 4000, '路由栈 alpha 子页渲染');
      const stackText = await cdp.evaluate(`document.querySelector('.fw-stack-frame [data-stack-page="alpha"]')?.innerText || ''`);
      await sleep(350);
      await clickJs(cdp, `document.querySelector('.fw-stack-frame .g-nav-stack__back')`, '路由栈返回胶囊按钮');
      await waitForJs(cdp, `(() => {
        const root = document.querySelector('.fw-stack-frame [data-stack-root="true"]');
        const page = document.querySelector('.fw-stack-frame [data-stack-page="alpha"]');
        return root && isVis(root) && !isVis(page);
      })()`, 4000, '返回后根页恢复');
      addCheck('GlassNavigationStack Push 渲染子页 [data-stack-page=alpha] 并可返回弹栈', stackText.includes('Alpha 页面'), { stackText: stackText.slice(0, 60) });
    } catch (e) {
      addCheck('GlassNavigationStack Push 渲染子页 [data-stack-page=alpha] 并可返回弹栈', false, e.message);
    }

    // 5.3 GlassCommandPalette：Ctrl+K 打开、Portal 不在 .l-main/.l-app 内、Escape 关闭
    try {
      await cdp.evaluate(`(() => { if (document.activeElement && document.activeElement.blur) document.activeElement.blur(); window.scrollTo(0, 0); })()`);
      const openBefore = await cdp.evaluate(`!!document.querySelector('.g-cmd-scrim')`);
      await pressKey(cdp, { key: 'k', code: 'KeyK', vk: 75, modifiers: 2 });
      await waitForJs(cdp, `isVis(document.querySelector('.g-cmd-scrim .g-cmd-panel')) && isVis(document.querySelector('.g-cmd-input'))`, 4000, 'Ctrl+K 打开命令面板');
      const portalCheck = await cdp.evaluate(`(() => {
        const scrims = Array.from(document.querySelectorAll('.g-cmd-scrim'));
        let insideMainOrApp = false;
        for (const s of scrims) {
          let p = s;
          while (p) {
            if (p !== s && p.nodeType === 1 && p.matches && p.matches('.l-main, .l-app, .l-glass-app')) insideMainOrApp = true;
            p = p.parentElement;
          }
        }
        const panel = document.querySelector('.g-cmd-panel');
        const cs = panel ? getComputedStyle(panel) : null;
        return { count: scrims.length, insideMainOrApp, panelKind: panel?.getAttribute('data-glass-kind'), panelBf: cs ? cs.backdropFilter : null };
      })()`);
      await pressKey(cdp, { key: 'Escape', code: 'Escape', vk: 27 });
      await waitForJs(cdp, `document.querySelectorAll('.g-cmd-scrim').length === 0`, 4000, 'Escape 关闭命令面板');
      addCheck('GlassCommandPalette Ctrl+K 打开浮层、Portal 不在 .l-main/.l-app 内、Escape 关闭', !openBefore && portalCheck.count === 1 && !portalCheck.insideMainOrApp, portalCheck);
    } catch (e) {
      addCheck('GlassCommandPalette Ctrl+K 打开浮层、Portal 不在 .l-main/.l-app 内、Escape 关闭', false, e.message);
      // 尽力清理遮罩以免阻塞后续测试
      try {
        await pressKey(cdp, { key: 'Escape', code: 'Escape', vk: 27 });
        await sleep(300);
      } catch { /* ignore */ }
    }

    // 5.4 壳内建最小化（bottom_auto_minimize 默认开）+ 兼容 [data-auto-minimize="true"] 选择器；同步校验底槽 data-minimized
    const minimizeName = '底部 GlassTabBar 内建接管 auto_minimize 随下滚槽位/TabBar data-minimized=true、回顶恢复且兼容属性在位';
    try {
      const minSel = `.l-glass-app .g-app-bottom-slot .g-tabbar`;
      const slotSel = `.l-glass-app .g-app-bottom-slot`;
      const readMinStateExpr = `(() => {
        ${JS_HELPERS}
        const tb = Array.from(document.querySelectorAll('${minSel}')).find(isVis) || document.querySelector('${minSel}');
        const slot = document.querySelector('${slotSel}');
        return {
          tabMin: tb ? tb.getAttribute('data-minimized') : null,
          slotMin: slot ? slot.getAttribute('data-minimized') : null,
          autoMin: tb ? tb.getAttribute('data-auto-minimize') : null,
        };
      })()`;
      await cdp.evaluate(`(() => {
        ${JS_HELPERS}
        const app = Array.from(document.querySelectorAll('.l-glass-app')).find(isVis) || document;
        const st = Array.from(app.querySelectorAll('.l-main > .l-stage')).find(isVis) || activeStage();
        st.scrollTop = 0;
        st.dispatchEvent(new Event('scroll'));
      })()`);
      await waitForJs(cdp, `document.querySelector('${minSel}')?.getAttribute('data-minimized') === 'false'`, 3000, '初始回顶 TabBar minimized=false');
      await sleep(150);
      const beforeState = await cdp.evaluate(readMinStateExpr);
      await cdp.evaluate(`(() => {
        ${JS_HELPERS}
        const app = Array.from(document.querySelectorAll('.l-glass-app')).find(isVis) || document;
        const st = Array.from(app.querySelectorAll('.l-main > .l-stage')).find(isVis) || activeStage();
        const maxTop = st.scrollHeight - st.clientHeight;
        const target = Math.max(80, Math.min(maxTop - 20, 180));
        st.scrollTop = target;
        st.dispatchEvent(new Event('scroll'));
      })()`);
      await waitForJs(cdp, `(() => {
        ${JS_HELPERS}
        const tb = Array.from(document.querySelectorAll('${minSel}')).find(isVis) || document.querySelector('${minSel}');
        const slot = document.querySelector('${slotSel}');
        return tb?.getAttribute('data-minimized') === 'true' && slot?.getAttribute('data-minimized') === 'true';
      })()`, 3000, '底部槽位与 TabBar 向下滚动后 data-minimized=true');
      const downState = await cdp.evaluate(readMinStateExpr);
      // 先小幅上滚（>24px）验证向上滚动恢复，再回顶保持 false
      await cdp.evaluate(`(() => {
        ${JS_HELPERS}
        const app = Array.from(document.querySelectorAll('.l-glass-app')).find(isVis) || document;
        const st = Array.from(app.querySelectorAll('.l-main > .l-stage')).find(isVis) || activeStage();
        st.scrollTop = Math.max(0, st.scrollTop - 80);
        st.dispatchEvent(new Event('scroll'));
      })()`);
      await waitForJs(cdp, `document.querySelector('${minSel}')?.getAttribute('data-minimized') === 'false'`, 3000, '上滚 80px 后 TabBar minimized=false');
      const upState = await cdp.evaluate(readMinStateExpr);
      await cdp.evaluate(`(() => { ${JS_HELPERS} const st = activeStage(); st.scrollTop = 0; st.dispatchEvent(new Event('scroll')); })()`);
      await waitForJs(cdp, `document.querySelector('${minSel}')?.getAttribute('data-minimized') === 'false' && document.querySelector('${slotSel}')?.getAttribute('data-minimized') === 'false'`, 3000, '回顶后 TabBar 与底槽 minimized=false');
      addCheck(minimizeName,
        beforeState.tabMin === 'false' && beforeState.slotMin === 'false' &&
        downState.tabMin === 'true' && downState.slotMin === 'true' &&
        upState.tabMin === 'false' && beforeState.autoMin === 'true',
        { beforeState, downState, upState });
    } catch (e) {
      addCheck(minimizeName, false, e.message);
    }

    try {
      const edgeSel = `.g-scroll-edge[data-scroll-edge-style="automatic"]`;
      await cdp.evaluate(`(() => {
        ${JS_HELPERS}
        const e = document.querySelector('${edgeSel}');
        if (e) e.scrollIntoView({ block: 'center', behavior: 'instant' });
      })()`);
      await sleep(200);
      await cdp.evaluate(`(() => {
        const e = document.querySelector('${edgeSel}');
        const b = e.querySelector('.g-scroll-edge__body');
        b.scrollTop = 0;
        b.dispatchEvent(new Event('scroll'));
      })()`);
      await sleep(200);
      const topBefore = await cdp.evaluate(`document.querySelector('${edgeSel}')?.getAttribute('data-scrolled-top')`);
      await cdp.evaluate(`(() => {
        const e = document.querySelector('${edgeSel}');
        const b = e.querySelector('.g-scroll-edge__body');
        b.scrollTop = 80;
        b.dispatchEvent(new Event('scroll'));
      })()`);
      await waitForJs(cdp, `document.querySelector('${edgeSel}')?.getAttribute('data-scrolled-top') === 'true'`, 3000, 'ScrollEdgeEffect 滚动后 data-scrolled-top=true');
      await sleep(300);
      const veilOpacity = await cdp.evaluate(`getComputedStyle(document.querySelector('${edgeSel} .g-scroll-edge__veil--top')).opacity`);
      await cdp.evaluate(`(() => {
        const e = document.querySelector('${edgeSel}');
        const b = e.querySelector('.g-scroll-edge__body');
        b.scrollTop = 0;
        b.dispatchEvent(new Event('scroll'));
      })()`);
      await waitForJs(cdp, `document.querySelector('${edgeSel}')?.getAttribute('data-scrolled-top') === 'false'`, 3000, 'ScrollEdgeEffect 回顶 data-scrolled-top=false');
      addCheck('ScrollEdgeEffect Automatic 滚入触发 veil（data-scrolled-top=true 且 veil 可见）并回滚隐藏', topBefore === 'false' && Number(veilOpacity) > 0.5, { topBefore, veilOpacity });
    } catch (e) {
      addCheck('ScrollEdgeEffect Automatic 滚入触发 veil（data-scrolled-top=true 且 veil 可见）并回滚隐藏', false, e.message);
    }

    // 5.5 全页重复 DOM id 检查
    try {
      const dupIds = await cdp.evaluate(`(() => {
        const m = new Map();
        for (const el of document.querySelectorAll('[id]')) {
          const id = el.getAttribute('id');
          if (!id) continue;
          m.set(id, (m.get(id) || 0) + 1);
        }
        return Array.from(m.entries()).filter(([, c]) => c > 1).map(([id, count]) => ({ id, count }));
      })()`);
      addCheck('全页 DOM 无重复 id（含常驻隐藏经典页与框架页并存）', dupIds.length === 0, dupIds);
    } catch (e) {
      addCheck('全页 DOM 无重复 id（含常驻隐藏经典页与框架页并存）', false, e.message);
    }

    // 底栏与附属条横向对齐：不得超出 .l-main 可视边界，且中心与 .l-main 中心一致
    try {
      const m = await cdp.evaluate(`(() => {
        ${JS_HELPERS}
        const app = document.querySelector('.l-glass-app:not([style*="display: none"])') || document.querySelector('.l-glass-app');
        const main = app && app.querySelector('.l-main');
        const slot = app && app.querySelector('.g-app-bottom-slot');
        if (!main || !slot) return { error: 'missing .l-main or .g-app-bottom-slot' };
        const mr = main.getBoundingClientRect();
        const sr = slot.getBoundingClientRect();
        const cs = getComputedStyle(slot);
        return {
          mainLeft: mr.left, mainRight: mr.right, mainCenter: mr.left + mr.width / 2,
          slotLeft: sr.left, slotRight: sr.right, slotWidth: sr.width,
          slotCenter: sr.left + sr.width / 2, slotTop: sr.top, slotBottom: sr.bottom,
          position: cs.position, left: cs.left, transform: cs.transform, bottom: cs.bottom,
          parentClass: slot.parentElement && slot.parentElement.className,
          parentPosition: slot.parentElement ? getComputedStyle(slot.parentElement).position : null,
        };
      })()`);
      console.log(`[METRIC] bottom-slot ${JSON.stringify(m)}`);
      const delta = m.slotCenter - m.mainCenter;
      addCheck('底部 GlassTabBar/附属条槽位在 .l-main 内水平居中且不超出边界',
        !m.error && Math.abs(delta) <= 2 && m.slotLeft >= m.mainLeft - 1 && m.slotRight <= m.mainRight + 1,
        { ...m, centerDelta: delta });
    } catch (e) {
      addCheck('底部 GlassTabBar/附属条槽位在 .l-main 内水平居中且不超出边界', false, e.message);
    }

    // ---------- 6. Part B：基线截图 ----------
    // 6.1 先恢复确定性初始状态并注入 freeze-style 关闭 CSS 动画/过渡
    await setTheme(cdp, 'light');
    await cdp.evaluate(`(() => {
      ${JS_HELPERS}
      const st = activeStage();
      if (st) { st.scrollTop = 0; st.dispatchEvent(new Event('scroll')); }
      document.querySelector('#fw-main-tabbar [role="tab"][data-tab-id="home"]')?.click();
    })()`);
    await injectFreezeStyle(cdp);
    await cdp.evaluate(`(() => {
      ${JS_HELPERS}
      const st = activeStage();
      if (st) st.scrollTop = 0;
    })()`);
    await sleep(300);

    const fontEnv = await cdp.evaluate(`(() => {
      const c = document.createElement('canvas');
      const ctx = c.getContext('2d');
      const probe = 'mmmmmmmmmmlliWW@#0123456789';
      const w = (fam) => { ctx.font = '32px ' + fam; return Math.round(ctx.measureText(probe).width * 100) / 100; };
      return {
        segoeVarTextW: w('"Segoe UI Variable Text"'),
        segoeTextW: w('"Segoe UI"'),
        monoW: w('monospace'),
        serifW: w('serif'),
        userAgent: navigator.userAgent,
      };
    })()`);
    report.fontEnv = fontEnv;
    console.log(`[ENV] 字宽采样(32px) SegoeUIVariable=${fontEnv.segoeVarTextW} SegoeUI=${fontEnv.segoeTextW} mono=${fontEnv.monoW} serif=${fontEnv.serifW}（供跨机字宽数值对比） UA=${fontEnv.userAgent}`);

    // 6.2 抓取 framework light 基线（顶部固定区域、材质区、底部胶囊栏）
    const shotSpecsLight = [
      { name: 'framework-top-light.png', fixedRect: { x: 10, y: 10, width: 1260, height: 210, stageScrollTop: 0 } },
      { name: 'framework-optics-light.png', selector: '.fw-optics-stage', scrollIntoCenter: false, topOffset: 76, pad: 6 },
      { name: 'framework-bottombar-light.png', fixedRect: { x: 512, y: 792, width: 480, height: 96, stageScrollTop: 0 } },
    ];
    for (const spec of shotSpecsLight) {
      const s = await captureElementShot(cdp, path.join(actualDir, spec.name), spec);
      report.screenshots.push({ ...s, group: 'framework-light' });
    }

    // 6.3 framework dark 材质区同位置截图
    await setTheme(cdp, 'dark');
    const darkOptics = await captureElementShot(cdp, path.join(actualDir, 'framework-optics-dark.png'), {
      selector: '.fw-optics-stage', scrollIntoCenter: false, topOffset: 76, pad: 6,
    });
    report.screenshots.push({ ...darkOptics, group: 'framework-dark' });

    // 6.4 经典首页顶部区域截图
    await setTheme(cdp, 'light');
    await cdp.send('Page.navigate', { url: `${baseUrl}?view=classic-shots` });
    await waitForJs(cdp, `(() => {
      const app = firstVis('.l-app');
      return app && app.innerText.trim().length > 20 && !!firstVis('.c-capsule');
    })()`, 30000, '经典页再次加载完成');
    await sleep(800);
    await setTheme(cdp, 'light');
    await cdp.evaluate(`(() => { ${JS_HELPERS} const st = activeStage(); if (st) st.scrollTop = 0; })()`);
    await injectFreezeStyle(cdp);
    await sleep(250);
    const classicShot = await captureElementShot(cdp, path.join(actualDir, 'classic-top-light.png'), {
      fixedRect: { x: 10, y: 10, width: 1260, height: 300, stageScrollTop: 0 },
    });
    report.screenshots.push({ ...classicShot, group: 'classic' });

    // 页面异常汇总（排除纯资源 404 噪声，但记录并判失败）
    report.pageErrors = cdp.exceptions.slice();
    report.consoleErrors = cdp.consoleErrors.slice();
    addCheck('页面无未捕获 JS/WASM 异常', report.pageErrors.length === 0, report.pageErrors);

    // ---------- 7. 基线写入 / 对比 ----------
    const expectedNames = [
      'framework-top-light.png',
      'framework-optics-light.png',
      'framework-optics-dark.png',
      'framework-bottombar-light.png',
      'classic-top-light.png',
    ];
    const actualPngs = listPngs(actualDir);
    let visualFailed = 0;
    if (args.updateBaseline) {
      const partAFailures = report.checks.filter((c) => !c.ok);
      const validActual = actualPngs.filter((f) => fs.statSync(path.join(actualDir, f)).size > 500);
      if (validActual.length < 4) {
        throw new Error(`拒绝更新基线：有效非空实际截图仅 ${validActual.length} 张（需 ≥4）`);
      }
      fs.mkdirSync(platformDir, { recursive: true });
      // 清理该平台目录下已不属于当前集合的旧基线 PNG，避免脏基线残留
      for (const old of listPngs(platformDir)) {
        if (!expectedNames.includes(old)) {
          fs.unlinkSync(path.join(platformDir, old));
          console.log(`[BASELINE] 移除过期基线 ${old}`);
        }
      }
      for (const f of validActual) {
        fs.copyFileSync(path.join(actualDir, f), path.join(platformDir, f));
      }
      console.log(`[BASELINE] 已写入 ${validActual.length} 张基线到 ${platformDir}，开始基线自检`);
      const verify = compareBaselines({
        platformDir,
        actualDir,
        channelTolerance: args.channelTolerance,
        threshold: args.threshold,
        diffDir,
        expectedFiles: expectedNames,
      });
      report.visualDiff = verify;
      visualFailed = verify.failed;
      console.log(`[BASELINE] 自检对比 ${verify.total} 张，失败 ${verify.failed} 张`);
      if (partAFailures.length > 0) {
        console.error(`[FAIL] --update-baseline 期间 Part A 有 ${partAFailures.length} 项断言未通过，门禁仍返回非零退出码`);
      }
      if (visualFailed !== 0 || verify.total < 4) {
        console.error('[FAIL] 基线自检未通过');
      }
      report.exitCode = partAFailures.length === 0 && visualFailed === 0 && verify.total >= 4 ? 0 : 1;
    } else {
      const cmp = compareBaselines({
        platformDir,
        actualDir,
        channelTolerance: args.channelTolerance,
        threshold: args.threshold,
        diffDir,
        expectedFiles: expectedNames,
      });
      report.visualDiff = cmp;
      visualFailed = cmp.failed;
      for (const r of cmp.results) {
        const shotMeta = report.screenshots.find((s) => s.file === r.file);
        const clampNote = shotMeta ? ` shot=${shotMeta.width}x${shotMeta.height}@(${shotMeta.rawX},${shotMeta.rawY},raw ${shotMeta.rawWidth}x${shotMeta.rawHeight}${shotMeta.clamped ? ',CLAMPED' : ''})` : '';
        console.log(`[VISUAL] ${r.file}: status=${r.status} dimensionMismatch=${r.dimensionMismatch ?? '-'} mismatchRatio=${r.mismatchRatio !== undefined ? Number(r.mismatchRatio).toFixed(6) : 'n/a'} mismatchedPixels=${r.mismatchedPixels ?? '-'} actual=${r.width ?? '?'}x${r.height ?? '?'}${clampNote}${r.heatmapFile ? ' heatmap=' + r.heatmapFile : ''}`);
      }
      if (cmp.fatal) console.error(`[FAIL] ${cmp.fatal}`);
      const partAFailures = report.checks.filter((c) => !c.ok);
      report.exitCode = cmp.failed === 0 && !cmp.fatal && cmp.total > 0 && partAFailures.length === 0 ? 0 : 1;
    }

    report.summary = {
      checksTotal: report.checks.length,
      checksPassed: report.checks.filter((c) => c.ok).length,
      checksFailed: report.checks.filter((c) => !c.ok).length,
      maxMismatchRatio: report.visualDiff ? report.visualDiff.results.reduce((m, r) => Math.max(m, r.mismatchRatio || 0), 0) : null,
      minContrastLight: report.contrast.minContrastLight ?? null,
      minContrastDark: report.contrast.minContrastDark ?? null,
      exitCode: report.exitCode,
    };
    report.finishedAt = new Date().toISOString();

    const reportPath = path.join(workDir, 'report.json');
    fs.writeFileSync(reportPath, JSON.stringify(report, null, 2) + '\n', 'utf8');

    if (args.keepArtifacts) {
      fs.mkdirSync(args.artifactsDir, { recursive: true });
      fs.copyFileSync(reportPath, path.join(args.artifactsDir, 'visual-web-report.json'));
      fs.cpSync(actualDir, path.join(args.artifactsDir, 'actual'), { recursive: true });
      if (fs.existsSync(diffDir) && listFilesRecursive(diffDir).length > 0) {
        fs.cpSync(diffDir, path.join(args.artifactsDir, 'diffs'), { recursive: true });
      }
      console.log(`[ARTIFACTS] 已复制报告与截图到 ${args.artifactsDir}`);
    }

    if (report.exitCode === 0) {
      console.log(`[OK] Web 视觉与无障碍门禁通过：断言 ${report.summary.checksPassed}/${report.summary.checksTotal} 通过，minContrastLight=${report.summary.minContrastLight}，minContrastDark=${report.summary.minContrastDark}，maxMismatchRatio=${report.summary.maxMismatchRatio}`);
    } else {
      console.error(`[FAIL] Web 视觉与无障碍门禁未通过：断言失败 ${report.summary.checksFailed} 项，像素对比失败 ${visualFailed} 张`);
    }
    process.exitCode = report.exitCode;
  } catch (e) {
    report.fatalError = e.stack || e.message;
    report.exitCode = 1;
    if (cdp) {
      report.pageErrors = cdp.exceptions.slice();
      report.consoleErrors = cdp.consoleErrors.slice();
    }
    try {
      fs.writeFileSync(path.join(workDir, 'report.json'), JSON.stringify(report, null, 2) + '\n', 'utf8');
      if (args.keepArtifacts) {
        fs.mkdirSync(args.artifactsDir, { recursive: true });
        fs.copyFileSync(path.join(workDir, 'report.json'), path.join(args.artifactsDir, 'visual-web-report.json'));
        if (fs.existsSync(actualDir)) fs.cpSync(actualDir, path.join(args.artifactsDir, 'actual'), { recursive: true });
      }
    } catch { /* ignore */ }
    console.error(`[FAIL] 门禁执行异常：${e.stack || e.message}`);
    process.exitCode = 1;
  } finally {
    if (cdp) cdp.close();
    if (chromeProc && chromeProc.exitCode === null) {
      try { chromeProc.kill(); } catch { /* ignore */ }
      if (process.platform === 'win32') {
        try { spawnSync('taskkill', ['/pid', String(chromeProc.pid), '/T', '/F'], { stdio: 'ignore' }); } catch { /* ignore */ }
      } else {
        try { chromeProc.kill('SIGKILL'); } catch { /* ignore */ }
      }
    }
    await stopStaticServer(server);
    // 清理临时目录（含 Chrome profile、wasm 产物、截图）。多次重试以覆盖 Windows 文件句柄延迟释放。
    for (let attempt = 0; attempt < 5; attempt++) {
      try {
        fs.rmSync(workDir, { recursive: true, force: true });
        break;
      } catch (err) {
        if (attempt === 4) console.warn(`[WARN] 临时目录清理未完成（系统临时目录不影响仓库）：${workDir} -> ${err.message}`);
        else await sleep(300);
      }
    }
  }
}

function listFilesRecursive(dir) {
  if (!fs.existsSync(dir)) return [];
  const out = [];
  for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
    const full = path.join(dir, entry.name);
    if (entry.isDirectory()) out.push(...listFilesRecursive(full));
    else if (entry.isFile()) out.push(full);
  }
  return out;
}

main().catch((e) => {
  console.error(`[FAIL] 未捕获异常：${e.stack || e.message}`);
  process.exitCode = 1;
});
