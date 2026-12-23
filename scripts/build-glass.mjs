// 构建期生成静态玻璃资产：DeskCanvas 核心镜片 SVG filter sprite + 63 规则 CSS。
// 运行时不需要 JavaScript、canvas 或 WebGL，只有一份静态 SVG 与 CSS。
import { writeFileSync, mkdirSync, statSync } from 'node:fs';
import { deflateSync } from 'node:zlib';
import { dirname, resolve } from 'node:path';
import { fileURLToPath, pathToFileURL } from 'node:url';

const ROOT = resolve(dirname(fileURLToPath(import.meta.url)), '..');
const GLASS = resolve(ROOT, 'scripts/glass');
const schema = await import(pathToFileURL(resolve(GLASS, 'glass-schema.js')).href);
const shapeMod = await import(pathToFileURL(resolve(GLASS, 'glass-shape.js')).href);
const optics = await import(pathToFileURL(resolve(GLASS, 'glass-optics.js')).href);

/* ---------------- PNG 编码（RGBA8，无依赖） ---------------- */

const CRC_TABLE = (() => {
  const t = new Uint32Array(256);
  for (let n = 0; n < 256; n++) {
    let c = n;
    for (let k = 0; k < 8; k++) c = c & 1 ? 0xedb88320 ^ (c >>> 1) : c >>> 1;
    t[n] = c >>> 0;
  }
  return t;
})();

function crc32(buf) {
  let c = 0xffffffff;
  for (let i = 0; i < buf.length; i++) c = CRC_TABLE[(c ^ buf[i]) & 0xff] ^ (c >>> 8);
  return (c ^ 0xffffffff) >>> 0;
}

function chunk(type, data) {
  const len = Buffer.alloc(4);
  len.writeUInt32BE(data.length, 0);
  const t = Buffer.from(type, 'ascii');
  const crc = Buffer.alloc(4);
  crc.writeUInt32BE(crc32(Buffer.concat([t, data])), 0);
  return Buffer.concat([len, t, data, crc]);
}

function encodePng(w, h, rgba) {
  const stride = w * 4;
  const raw = Buffer.alloc((stride + 1) * h);
  for (let y = 0; y < h; y++) {
    raw[y * (stride + 1)] = 0;
    Buffer.from(rgba.buffer, rgba.byteOffset + y * stride, stride).copy(raw, y * (stride + 1) + 1);
  }
  const ihdr = Buffer.alloc(13);
  ihdr.writeUInt32BE(w, 0);
  ihdr.writeUInt32BE(h, 4);
  ihdr[8] = 8;
  ihdr[9] = 6;
  ihdr[10] = 0;
  ihdr[11] = 0;
  ihdr[12] = 0;
  return Buffer.concat([
    Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]),
    chunk('IHDR', ihdr),
    chunk('IDAT', deflateSync(raw, { level: 9 })),
    chunk('IEND', Buffer.alloc(0)),
  ]);
}

/* ---------------- 形状目录（固定尺寸档） ---------------- */

const SHAPES = [
  { id: 'capsule-34', surface: 'capsule', w: 34, h: 34, r: 17, cornerK: 1.0, css: '.c-capsule--round' },
  { id: 'capsule-112', surface: 'capsule', w: 112, h: 34, r: 17, cornerK: 1.0, css: '.c-capsule[data-size="112"]' },
  { id: 'capsule-180', surface: 'capsule', w: 180, h: 34, r: 17, cornerK: 1.0, css: '.c-capsule[data-size="180"]' },
  { id: 'thumb', surface: 'thumb', w: 24, h: 16, r: 8, cornerK: 1.0, css: '.c-slider__thumb' },
  { id: 'rthumb', surface: 'thumb', w: 24, h: 16, r: 8, cornerK: 1.0, css: '.c-rangeslider__thumb' },
  { id: 'panel-320x220', surface: 'panel', w: 320, h: 220, r: 26, css: '.c-glass-panel[data-glass="panel-320x220"]', tier: true },
  { id: 'panel-480x320', surface: 'panel', w: 480, h: 320, r: 26, css: '.c-glass-panel[data-glass="panel-480x320"]', tier: true },
  { id: 'panel-640x420', surface: 'panel', w: 640, h: 420, r: 26, css: '.c-glass-panel[data-glass="panel-640x420"]', tier: true },
  { id: 'menu-240x200', surface: 'menu', w: 240, h: 200, r: 17, css: '.c-menu[data-glass="menu-240x200"]', tier: true },
  { id: 'menu-240x280', surface: 'menu', w: 240, h: 280, r: 17, css: '.c-menu[data-glass="menu-240x280"]', tier: true },
  { id: 'sheet-520x360', surface: 'sheet', w: 520, h: 360, r: 22, css: '.c-sheet[data-glass="sheet-520x360"]', tier: true, unclamp: true },
  { id: 'toast-320x34', surface: 'toast', w: 320, h: 34, r: 17, cornerK: 1.0, css: '.c-toast[data-glass="toast-320x34"]', tier: true },
];

/* ---------------- DeskCanvas 参数化光学档位（8 kind + 1:1 纯圆） ---------------- */
// droplet=true 的面用四段内切圆弧水滴 SDF + 法线（1:1 退化为精确圆）；
// 矩形的 chrome/panel/menu/sheet 用与其 CSS 圆角/连续圆角匹配的圆角矩形 SDF。
// ChromaticDispersion 采用 DeskCanvas LiquidGlassSettings 默认值 0（主光线锐利单通道折射，
// 同时避免每个滤镜多跑 8 个 RGB 分离图元造成的软件光栅负担；需要棱镜色散时只改这里数值即可）。
const KIND_SPECS = {
  capsule: { w: 160, h: 34, droplet: true, r: 17, cornerK: 1, refraction: 0.95, lensHeight: 1.0, hlHeightScale: 1.0, dispersion: 0 },
  circle: { w: 34, h: 34, droplet: true, r: 17, cornerK: 1, refraction: 0.9, lensHeight: 1.0, hlHeightScale: 1.0, dispersion: 0 },
  dock: { w: 160, h: 34, droplet: true, r: 17, cornerK: 1, refraction: 0.95, lensHeight: 1.0, hlHeightScale: 1.0, dispersion: 0 },
  toast: { w: 160, h: 34, droplet: true, r: 17, cornerK: 1, refraction: 0.88, lensHeight: 1.0, hlHeightScale: 1.0, dispersion: 0 },
  thumb: { w: 72, h: 32, droplet: true, r: 16, cornerK: 1, refraction: 0.55, lensHeight: 0.55, hlHeightScale: 1.0, dispersion: 0 },
  chrome: { w: 160, h: 44, droplet: false, r: 17, cornerK: 1.0, refraction: 0.85, lensHeight: 0.95, hlHeightScale: 1.0, dispersion: 0 },
  panel: { w: 160, h: 88, droplet: false, r: 22, cornerK: 1.0, refraction: 0.9, lensHeight: 1.0, hlHeightScale: 1.0, dispersion: 0 },
  menu: { w: 160, h: 120, droplet: false, r: 17, cornerK: 1.0, refraction: 0.85, lensHeight: 1.0, hlHeightScale: 1.0, dispersion: 0 },
  sheet: { w: 180, h: 140, droplet: false, r: 26, cornerK: 1.0, refraction: 0.95, lensHeight: 1.05, hlHeightScale: 1.0, dispersion: 0 },
};

// DeskCanvas HyperGlassRecipe Light 分级 + fill 权重（主光线保持锐利：fillMix 0.28，minW 0.22）
const FILL_MIN_W = 0.22;
const FILL_MIX_W = 0.28;

const faceGradeValues = (() => {
  const sat = 1.16;
  const bright = 0.03;
  const contrast = 1.05;
  const k = contrast - bright - sat;
  const lr = 0.2126 * k;
  const lg = 0.7152 * k;
  const lb = 0.0722 * k;
  return [
    `${(sat + lr).toFixed(6)} ${lg.toFixed(6)} ${lb.toFixed(6)} 0 ${bright}`,
    `${lr.toFixed(6)} ${(sat + lg).toFixed(6)} ${lb.toFixed(6)} 0 ${bright}`,
    `${lr.toFixed(6)} ${lg.toFixed(6)} ${(sat + lb).toFixed(6)} 0 ${bright}`,
    '0 0 0 1 0',
  ].join('  ');
})();

// DeskCanvas vibrantMatrix 原样常数（color-interpolation-filters="sRGB" 下按 straight sRGB 矩阵+偏移计算）
const vibrantMatrixValues = [
  '1.1202 -0.1894 -0.019 0 0.1471',
  '-0.0563 0.9871 -0.0191 0 0.1471',
  '-0.0563 -0.1893 1.1574 0 0.1471',
  '0 0 0 1 0',
].join('  ');

function buildFilter(id, spec, dynamicMap) {
  void dynamicMap;
  const shape = shapeMod.resolveGlassShape({ w: spec.w, h: spec.h, radius: spec.r, cornerK: spec.cornerK });
  // 静态固定尺寸档贴图按 1:1 像素尺寸生成（与窄至 1.8px 的高光带逐像素对齐，无二次采样展宽）
  const mw = Math.max(8, Math.round(spec.w));
  const mh = Math.max(8, Math.round(spec.h));
  const maps = optics.deskCanvasLensMaps(shape, mw, mh, {
    droplet: spec.droplet,
    refraction: spec.refraction,
    lensHeight: spec.lensHeight,
  });

  const pngUri = (buf) => `data:image/png;base64,${encodePng(mw, mh, buf).toString('base64')}`;
  const imgSize = `x="0" y="0" width="${mw}" height="${mh}"`;
  const feImg = (uri, name) => `  <feImage href="${uri}" ${imgSize} preserveAspectRatio="none" result="${name}"/>`;
  const innerDisp = `  <feDisplacementMap in="SourceGraphic" in2="dIn" xChannelSelector="R" yChannelSelector="G" scale="${maps.scaleIn.toFixed(3)}" result="innerLens"/>`;
  const dark = false;
  const w0 = dark ? 0.9 : 0.28, w2 = 0.5;
  const veilA = 0.055;
  const face = dark
    ? '1.16 -0.043 -0.011 0 0.1  -0.053 1.09 -0.011 0 0.1  -0.053 -0.158 1.115 0 0.1  0 0 0 1 0'
    : faceGradeValues;
  const vibrant = vibrantMatrixValues;
  const filter = `<filter id="${id}" filterUnits="objectBoundingBox" primitiveUnits="userSpaceOnUse" x="0%" y="0%" width="100%" height="100%" color-interpolation-filters="sRGB">
${feImg(pngUri(maps.dmapIn), 'dIn')}
${feImg(pngUri(maps.keyMap), 'keyMap')}
${feImg(pngUri(maps.hlMap), 'hlMap')}
${feImg(pngUri(maps.rimMap), 'rimMap')}
${feImg(pngUri(maps.covMap), 'covMap')}
  <feGaussianBlur in="SourceGraphic" stdDeviation="4.5" result="fill"/>
${innerDisp}
  <feBlend in="innerLens" in2="fill" mode="darken" result="lensMin"/>
  <feComposite in="lensMin" in2="innerLens" operator="arithmetic" k1="0" k2="${w0}" k3="${1 - w0}" k4="0" result="fillV"/>
  <feComposite in="fillV" in2="fill" operator="arithmetic" k1="0" k2="${1 - w2}" k3="${w2}" k4="0" result="filled"/>
  <feColorMatrix in="filled" type="matrix" values="${face}" result="faceLinear"/>
  <feFlood flood-color="rgb(31,33,41)" flood-opacity="1" result="veilColor"/>
  <feComposite in="faceLinear" in2="veilColor" operator="arithmetic" k1="0" k2="${1 - veilA}" k3="${veilA}" k4="0" result="veiled"/>
  <feColorMatrix in="veiled" type="matrix" values="-0.6 0 0 0 0.9  0 -0.6 0 0 0.9  0 0 -0.6 0 0.9  0 0 0 1 0" result="sB"/>
  <feComposite in="veiled" in2="sB" operator="arithmetic" k1="1" k2="0" k3="0" k4="0" result="sD"/>
  <feComposite in="sD" in2="keyMap" operator="arithmetic" k1="1" k2="0" k3="0" k4="0" result="sDk"/>
  <feBlend in="veiled" in2="sDk" mode="difference" result="sideDone"/>
  <feColorMatrix in="sideDone" type="matrix" values="${vibrant}" result="V"/>
  <feComposite in="V" in2="hlMap" operator="in" result="vIn"/>
  <feComposite in="vIn" in2="sideDone" operator="over" result="hlDone"/>
  <feComposite in="hlDone" in2="rimMap" operator="arithmetic" k1="0" k2="1" k3="1" k4="0" result="rimSum"/>
  <feColorMatrix in="rimSum" type="matrix" values="1 0 0 0 0 0 1 0 0 0 0 0 1 0 0 0 0 0 0 1" result="rimFixed"/>
  <feComposite in="rimFixed" in2="covMap" operator="in"/>
</filter>`;

  return { id, filter, mw, mh, scale: maps.scaleIn };
}

const fixedBuilt = SHAPES.map((s) => {
  const cornerK = s.cornerK ?? 1.15;
  const droplet = s.surface === 'capsule' || s.surface === 'toast' || s.surface === 'thumb';
  const baseOpt = KIND_SPECS[s.surface] || KIND_SPECS.panel;
  const built = buildFilter(
    `gd-glass-${s.id}`,
    {
      ...baseOpt, droplet,
      ...(s.surface === 'thumb' ? { refraction: 0.3, lensHeight: 0.42 } : {}),
      w: s.w, h: s.h, r: s.r, cornerK,
    },
    false
  );
  return { ...s, cornerK, ...built };
});

// 注意：Chrome 159 在 userSpaceOnUse 下把 feImage 的百分比 width/height 解析到 SVG viewport
// （本 sprite 为 0×0，导致贴图高度为 0 / 位移塌缩），故模板默认写 refW/refH 的 px 尺寸；
// 运行时由共享 ResizeObserver 克隆模板为精确元素像素尺寸的 filter（所有 feImage width/height 设为元素 px），
// 再通过宿主行内 CSS 变量 --gd-lens-filter 引用，从而任意动态尺寸都严格逐像素对齐。
const kindBuilt = Object.entries(KIND_SPECS).map(([kind, spec]) => ({
  kind,
  ...buildFilter(`gd-kind-${kind}`, spec, false),
}));

const sprite = `<svg xmlns="http://www.w3.org/2000/svg" width="0" height="0" aria-hidden="true" style="position:absolute;overflow:hidden;pointer-events:none">
<defs>
${fixedBuilt.map((b) => b.filter).join('\n')}
${kindBuilt.map((b) => b.filter).join('\n')}
</defs>
</svg>
`;

const NOSVG = ':root:not([data-gd-effects="blur"], [data-gd-effects="solid"])';
const SOLID = ':not([data-gd-solid], [data-gd-solid] *)';
const NO_NESTED = ':not(.g-glass-surface .g-glass-surface)';
const supportOpen = `@supports (backdrop-filter: url(#gd-kind-capsule)) {`;

const sizingCss = SHAPES.map((s) => {
  // 所有面板/菜单/sheet/胶囊统一 corner-shape: round，保证 CSS 圆角与解析圆角矩形/水滴 SDF 严格重合
  const cornerCss = 'round';
  const sizing = s.tier
    ? `  box-sizing: border-box;
  border-radius: ${s.r}px;
  corner-shape: ${cornerCss};
  flex: none;
${s.unclamp ? '  max-width: none;\n  max-height: none;\n' : ''}`
    : `  justify-content: center;
  corner-shape: ${cornerCss};\n`;
  return `${s.css} {
  width: ${s.w}px;
  height: ${s.h}px;
${sizing}}`;
}).join('\n\n');

// 63 只写固定尺寸档的布局尺寸/圆角；backdrop-filter 统一由 69 的 [data-gd-lens-mounted] 或基础 CSS 模糊负责，
// 避免旧的固定 data-glass/:has(#gd-kind) URL 规则与动态精确尺寸滤镜抢优先级或把模板拉伸到任意尺寸。
const css = `/* 由 scripts/build-glass.mjs 生成，请勿手改。
   固定尺寸档布局尺寸（光学镜片 backdrop-filter 统一在 69-framework.css 按 [data-gd-lens-mounted] 规则接入）。 */
${sizingCss}
`;

mkdirSync(resolve(ROOT, '控件/assets'), { recursive: true });
writeFileSync(resolve(ROOT, '控件/assets/glass-defs.svg'), sprite, 'utf8');
writeFileSync(resolve(ROOT, '控件/css/src/components/63-glass-svg.css'), css, 'utf8');
console.log(`glass-defs.svg · ${(statSync(resolve(ROOT, '控件/assets/glass-defs.svg')).size / 1024).toFixed(1)} KB`);
console.log(`63-glass-svg.css · 固定 ${fixedBuilt.length} 档 + kind ${kindBuilt.length} 套`);
for (const b of [...fixedBuilt, ...kindBuilt]) console.log(`  ${b.id}: ${b.mw}x${b.mh}, scale ${b.scale.toFixed(2)}`);
