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

  const f = (spec.dispersion || 0) * 0.14;
  let innerPrims;
  if ((spec.dispersion || 0) <= 0.001) {
    innerPrims = `  <feDisplacementMap in="SourceGraphic" in2="dIn" xChannelSelector="R" yChannelSelector="G" scale="${maps.scaleIn.toFixed(3)}" result="innerLens"/>`;
  } else {
    const sR = maps.scaleIn * (1 + f);
    const sG = maps.scaleIn;
    const sB = maps.scaleIn * (1 - f);
    innerPrims = `  <feDisplacementMap in="SourceGraphic" in2="dIn" xChannelSelector="R" yChannelSelector="G" scale="${sR.toFixed(3)}" result="dispR"/>
  <feColorMatrix in="dispR" type="matrix" values="1 0 0 0 0  0 0 0 0 0  0 0 0 0 0  0 0 0 1 0" result="rCh"/>
  <feDisplacementMap in="SourceGraphic" in2="dIn" xChannelSelector="R" yChannelSelector="G" scale="${sG.toFixed(3)}" result="dispG"/>
  <feColorMatrix in="dispG" type="matrix" values="0 0 0 0 0  0 1 0 0 0  0 0 0 0 0  0 0 0 1 0" result="gCh"/>
  <feDisplacementMap in="SourceGraphic" in2="dIn" xChannelSelector="R" yChannelSelector="G" scale="${sB.toFixed(3)}" result="dispB"/>
  <feColorMatrix in="dispB" type="matrix" values="0 0 0 0 0  0 0 0 0 0  0 0 1 0 0  0 0 0 1 0" result="bCh"/>
  <feBlend in="rCh" in2="gCh" mode="screen" result="rg"/>
  <feBlend in="rg" in2="bCh" mode="screen" result="innerLens"/>`;
  }

  // 完整 DeskCanvas 核心链路（内透镜球面剖面承担主折射；不外挂第二层外透镜位移以减小软件光栅负担并杜绝向外采样黑边）：
  // 1) innerLens 内透镜锐利折射 → 与并行 fill 模糊做 min/mix → faceGrade
  // 2) 两侧 strokeKeyFill 法线角分布灰度乘暗（保持本色色相，不打黑线）
  // 3) VibrantMatrix 提亮 + maskAlpha over 混合（shader: light + completed*(1-light.a)）
  // 4) rim=(min(spec,1)^2*0.55+min(spec,1)^4*0.20)*rimScale 按 DeskCanvas 原公式加性叠入白核
  const filter = `<filter id="${id}" filterUnits="objectBoundingBox" primitiveUnits="userSpaceOnUse" x="0%" y="0%" width="100%" height="100%" color-interpolation-filters="sRGB">
${feImg(pngUri(maps.dmapIn), 'dIn')}
${feImg(pngUri(maps.sideFactor), 'sideFactor')}
${feImg(pngUri(maps.hlMap), 'hlMap')}
${feImg(pngUri(maps.rimMap), 'rimMap')}
  <feGaussianBlur in="SourceGraphic" stdDeviation="6" result="fill"/>
${innerPrims}
  <feBlend in="innerLens" in2="fill" mode="darken" result="lensMin"/>
  <feComposite in="lensMin" in2="innerLens" operator="arithmetic" k1="0" k2="${FILL_MIN_W}" k3="${(1 - FILL_MIN_W).toFixed(2)}" k4="0" result="minMixed"/>
  <feComposite in="minMixed" in2="fill" operator="arithmetic" k1="0" k2="${(1 - FILL_MIX_W).toFixed(2)}" k3="${FILL_MIX_W}" k4="0" result="filled"/>
  <feColorMatrix in="filled" type="matrix" values="${faceGradeValues}" result="graded"/>
  <feBlend in="graded" in2="sideFactor" mode="multiply" result="sideDark"/>
  <feColorMatrix in="sideDark" type="matrix" values="${vibrantMatrixValues}" result="vibrant"/>
  <feComposite in="vibrant" in2="hlMap" operator="in" result="vibIn"/>
  <feComposite in="vibIn" in2="sideDark" operator="over" result="vibMix"/>
  <feComposite in="rimMap" in2="vibMix" operator="over" result="rimmed"/>
  <feComposite in="rimmed" in2="SourceGraphic" operator="in"/>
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

// 胶囊类：统一 --droplet-clip；高光已进 filter 时把 CSS 高光层透明度压为 0（单一高光来源）
const css = `/* 由 scripts/build-glass.mjs 生成，请勿手改。
   DeskCanvas 完整镜片光学：四弧水滴 SDF 内透镜折射 + 并行 fill 雾化 + 两侧法线角乘暗 +
   casdfHighlightCoverage 顶底高光 + VibrantMatrix + rim 镜面白核。
   覆盖全部 8 档 GlassSurface、Auto/固定尺寸 .c-capsule 与固定尺寸面板档位；blur/solid 模式走 CSS 线性高光兜底。 */
${sizingCss}

${supportOpen}
  /* 1) Auto 与通用 .c-capsule：实时逐像素现算贴图 filter（首帧未就绪时走 CSS 模糊+3px 细高光兜底） */
  ${NOSVG}:has(#gd-kind-capsule) .c-capsule${SOLID} {
    --gd-css-hl-op: calc(1 - var(--gd-lens-on, 0));
  }
  ${NOSVG}:has(#gd-kind-capsule) .c-capsule${SOLID}::before {
    backdrop-filter: var(--gd-lens-filter, blur(calc(var(--m-popover-blur) * var(--glass-blur-k, 1))) saturate(calc(var(--lg-vibrancy, 1.85) * 100%)));
    -webkit-backdrop-filter: var(--gd-lens-filter, blur(calc(var(--m-popover-blur) * var(--glass-blur-k, 1))) saturate(calc(var(--lg-vibrancy, 1.85) * 100%)));
    background-image: none;
    box-shadow: none;
  }

  /* 2) 固定尺寸胶囊同样优先实时 --gd-lens-filter，未就绪时可回落精确静态档滤镜（尺寸 1:1 无拉伸） */
${fixedBuilt.filter((b) => b.surface === 'capsule').map((b) => `  ${NOSVG}:has(#gd-glass-${b.id}) ${b.css}${SOLID} {
    --gd-css-hl-op: calc(1 - var(--gd-lens-on, 0));
  }
  ${NOSVG}:has(#gd-glass-${b.id}) ${b.css}${SOLID}::before {
    backdrop-filter: var(--gd-lens-filter, url(#gd-glass-${b.id}));
    -webkit-backdrop-filter: var(--gd-lens-filter, url(#gd-glass-${b.id}));
    background-image: none;
    box-shadow: none;
  }`).join('\n\n')}

  /* 3) 1:1 纯圆胶囊实时 circle filter（精确圆 SDF，非椭圆拉伸） */
  ${NOSVG}:has(#gd-kind-circle) :is(.c-capsule--round, .c-capsule--circle, .c-collapsible-capsule[data-expanded="0"])${SOLID} {
    --gd-css-hl-op: calc(1 - var(--gd-lens-on, 0));
  }
  ${NOSVG}:has(#gd-kind-circle) :is(.c-capsule--round, .c-capsule--circle, .c-collapsible-capsule[data-expanded="0"])${SOLID}::before {
    backdrop-filter: var(--gd-lens-filter, url(#gd-kind-circle));
    -webkit-backdrop-filter: var(--gd-lens-filter, url(#gd-kind-circle));
  }

  /* 4) 其余固定尺寸材质档：1:1 精确静态像素 filter（滤镜内窄高光 + 柔侧弧） */
${fixedBuilt.filter((b) => b.surface !== 'capsule').map((b) => `  ${NOSVG}:has(#gd-glass-${b.id}) ${b.css}${SOLID} {
    backdrop-filter: url(#gd-glass-${b.id});
    -webkit-backdrop-filter: url(#gd-glass-${b.id});
    background-image: none;
    box-shadow: 0 6px 20px -10px rgb(0 0 0 / calc(0.18 * var(--shadow-k, 1)));
  }`).join('\n\n')}

  /* 5) 全部 8 档动态 GlassSurface：优先实时 --gd-lens-filter（非嵌套、非 solid） */
${kindBuilt.filter((b) => b.kind !== 'circle').map((b) => `  ${NOSVG}:has(#gd-kind-${b.kind}) .g-glass-surface[data-glass-kind="${b.kind}"]${SOLID}${NO_NESTED} {
    backdrop-filter: var(--gd-lens-filter, blur(calc(var(--gd-blur) * var(--glass-blur-k, 1))) saturate(calc(var(--lg-vibrancy, 1.85) * 100%)));
    -webkit-backdrop-filter: var(--gd-lens-filter, blur(calc(var(--gd-blur) * var(--glass-blur-k, 1))) saturate(calc(var(--lg-vibrancy, 1.85) * 100%)));
    background-image: none;
    box-shadow: 0 8px 22px -12px rgb(0 0 0 / calc(0.22 * var(--shadow-k, 1)));
  }`).join('\n\n')}

  /* 6) circle=true 的 GlassSurface 用实时精确圆 filter（放在 kind 规则之后覆盖） */
  ${NOSVG}:has(#gd-kind-circle) :is(.g-glass-surface[data-glass-circle="true"], .g-glass-surface.g-glass-surface--circle)${SOLID}${NO_NESTED} {
    backdrop-filter: var(--gd-lens-filter, blur(calc(var(--gd-blur) * var(--glass-blur-k, 1))));
    -webkit-backdrop-filter: var(--gd-lens-filter, blur(calc(var(--gd-blur) * var(--glass-blur-k, 1))));
    background-image: none;
  }
}
`;

mkdirSync(resolve(ROOT, '控件/assets'), { recursive: true });
writeFileSync(resolve(ROOT, '控件/assets/glass-defs.svg'), sprite, 'utf8');
writeFileSync(resolve(ROOT, '控件/css/src/components/63-glass-svg.css'), css, 'utf8');
console.log(`glass-defs.svg · ${(statSync(resolve(ROOT, '控件/assets/glass-defs.svg')).size / 1024).toFixed(1)} KB`);
console.log(`63-glass-svg.css · 固定 ${fixedBuilt.length} 档 + kind ${kindBuilt.length} 套`);
for (const b of [...fixedBuilt, ...kindBuilt]) console.log(`  ${b.id}: ${b.mw}x${b.mh}, scale ${b.scale.toFixed(2)}`);
