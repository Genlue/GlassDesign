// 构建期生成静态玻璃资产：位移贴图 + 高光/外黑线贴图 + SVG filter sprite。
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

/* ---------------- 形状目录 ---------------- */

// 形状固定：每个面取一个代表尺寸。正圆与药丸胶囊保持纯圆角 cornerK: 1.0，矩形面板/菜单/模态使用连续圆角 cornerK: 1.15。
const SHAPES = [
  { id: 'capsule-34', surface: 'capsule', w: 34, h: 34, r: 17, cornerK: 1.0, css: '.c-capsule--round', blur: 'var(--m-popover-blur)' },
  { id: 'capsule-112', surface: 'capsule', w: 112, h: 34, r: 17, cornerK: 1.0, css: '.c-capsule[data-size="112"]', blur: 'var(--m-popover-blur)' },
  { id: 'capsule-180', surface: 'capsule', w: 180, h: 34, r: 17, cornerK: 1.0, css: '.c-capsule[data-size="180"]', blur: 'var(--m-popover-blur)' },
  { id: 'thumb', surface: 'thumb', w: 24, h: 16, r: 8, cornerK: 1.0, css: '.c-slider__thumb', blur: 'var(--thumb-blur-px)' },
  { id: 'rthumb', surface: 'thumb', w: 24, h: 16, r: 8, cornerK: 1.0, css: '.c-rangeslider__thumb', blur: 'var(--thumb-blur-px)' },

  // L2 面板：r 对齐 --r-xl (26px @ superellipse 1.15)
  { id: 'panel-320x220', surface: 'panel', w: 320, h: 220, r: 26, css: '.c-glass-panel[data-glass="panel-320x220"]', blur: 'var(--m-panel-blur)', tier: true },
  { id: 'panel-480x320', surface: 'panel', w: 480, h: 320, r: 26, css: '.c-glass-panel[data-glass="panel-480x320"]', blur: 'var(--m-panel-blur)', tier: true },
  { id: 'panel-640x420', surface: 'panel', w: 640, h: 420, r: 26, css: '.c-glass-panel[data-glass="panel-640x420"]', blur: 'var(--m-panel-blur)', tier: true },

  // 菜单：r 对齐 --r-md (17px @ superellipse 1.15)
  { id: 'menu-240x200', surface: 'menu', w: 240, h: 200, r: 17, css: '.c-menu[data-glass="menu-240x200"]', blur: 'var(--m-popover-blur)', tier: true },
  { id: 'menu-240x280', surface: 'menu', w: 240, h: 280, r: 17, css: '.c-menu[data-glass="menu-240x280"]', blur: 'var(--m-popover-blur)', tier: true },

  // 流程层：r 对齐 --r-window (22px @ superellipse 1.15)
  { id: 'sheet-520x360', surface: 'sheet', w: 520, h: 360, r: 22, css: '.c-sheet[data-glass="sheet-520x360"]', blur: 'var(--m-sheet-blur)', tier: true, unclamp: true },

  // 提示条：320×34 药丸保持纯圆角
  { id: 'toast-320x34', surface: 'toast', w: 320, h: 34, r: 17, cornerK: 1.0, css: '.c-toast[data-glass="toast-320x34"]', blur: 'var(--m-popover-blur)', blurK: 0.35, tier: true },
];

// 位移图是低频平滑梯度，256px 足够且体积小；高光/细黑线贴图需要高密度防糊，用 512px（最高 2×）
const MAX_DMAP = 256;
const MAX_HMAP = 512;

function buildOne(s) {
  const baseP = schema.glassSurfaceDefaults(s.surface);
  const p = s.cornerK !== undefined ? { ...baseP, cornerK: s.cornerK } : baseP;
  const shape = shapeMod.resolveGlassShape({ w: s.w, h: s.h, radius: s.r, cornerK: p.cornerK });

  const [dw, dh] = optics.glassMapSize(shape, MAX_DMAP);
  const dmap = optics.glassDisplacementField(shape, p, dw, dh);
  const dUri = `data:image/png;base64,${encodePng(dw, dh, dmap).toString('base64')}`;
  const scale = optics.glassDisplacementScale(p.amount, p.band);

  // 真实光学色散：按不同折射率分别对 R/G/B 三通道执行 feDisplacementMap，再用 screen 重组。
  // 均匀纯色背景上三个通道采样值相同，不会凭空刷出“左黄右蓝”；只有真实高对比边缘才会随折射方向自然裂出彩边。
  const hasDispersion = p.dispersion > 0.01 && scale > 0.01;
  const buildRefractionPrimitives = (outName) => {
    if (!hasDispersion) {
      return `  <feDisplacementMap in="SourceGraphic" in2="dmap" xChannelSelector="R" yChannelSelector="G" scale="${scale.toFixed(3)}"${outName ? ` result="${outName}"` : ''}/>`;
    }
    const d = p.dispersion * 0.14;
    const scaleR = scale * (1 + d);
    const scaleG = scale;
    const scaleB = scale * (1 - d);
    return `  <feDisplacementMap in="SourceGraphic" in2="dmap" xChannelSelector="R" yChannelSelector="G" scale="${scaleR.toFixed(3)}" result="dispR"/>
  <feColorMatrix in="dispR" type="matrix" values="1 0 0 0 0  0 0 0 0 0  0 0 0 0 0  0 0 0 1 0" result="rCh"/>
  <feDisplacementMap in="SourceGraphic" in2="dmap" xChannelSelector="R" yChannelSelector="G" scale="${scaleG.toFixed(3)}" result="dispG"/>
  <feColorMatrix in="dispG" type="matrix" values="0 0 0 0 0  0 1 0 0 0  0 0 0 0 0  0 0 0 1 0" result="gCh"/>
  <feDisplacementMap in="SourceGraphic" in2="dmap" xChannelSelector="R" yChannelSelector="G" scale="${scaleB.toFixed(3)}" result="dispB"/>
  <feColorMatrix in="dispB" type="matrix" values="0 0 0 0 0  0 0 0 0 0  0 0 1 0 0  0 0 0 1 0" result="bCh"/>
  <feBlend in="rCh" in2="gCh" mode="screen" result="rg"/>
  <feBlend in="rg" in2="bCh" mode="screen"${outName ? ` result="${outName}"` : ''}/>`;
  };

  // 胶囊高光完全归 CSS 单一真相源管理，SVG 仅负责边缘液态折射（去除高光贴图冗余，杜绝双轨外观分裂）
  const refractionOnly = s.surface === 'capsule';
  let hw = 0;
  let hh = 0;
  let filter;
  if (refractionOnly) {
    filter = `<filter id="gd-glass-${s.id}" x="0" y="0" width="${s.w}" height="${s.h}" filterUnits="objectBoundingBox" primitiveUnits="userSpaceOnUse" color-interpolation-filters="sRGB">
  <feImage href="${dUri}" result="dmap" x="0" y="0" width="${s.w}" height="${s.h}" preserveAspectRatio="none"/>
${buildRefractionPrimitives(null)}
</filter>`;
  } else {
    [hw, hh] = optics.glassMapSize(shape, MAX_HMAP);
    const hmap = optics.glassHighlightField(shape, p, hw, hh);
    const hUri = `data:image/png;base64,${encodePng(hw, hh, hmap).toString('base64')}`;
    filter = `<filter id="gd-glass-${s.id}" x="0" y="0" width="${s.w}" height="${s.h}" filterUnits="objectBoundingBox" primitiveUnits="userSpaceOnUse" color-interpolation-filters="sRGB">
  <feImage href="${dUri}" result="dmap" x="0" y="0" width="${s.w}" height="${s.h}" preserveAspectRatio="none"/>
${buildRefractionPrimitives('lens')}
  <feImage href="${hUri}" result="hl" x="0" y="0" width="${s.w}" height="${s.h}" preserveAspectRatio="none"/>
  <feComposite in="hl" in2="lens" operator="over"/>
</filter>`;
  }

  return { ...s, cornerK: p.cornerK, mw: dw, mh: dh, hw, hh, filter, scale, refractionOnly };
}

const built = SHAPES.map(buildOne);

const sprite = `<svg xmlns="http://www.w3.org/2000/svg" width="0" height="0" aria-hidden="true" style="position:absolute;overflow:hidden;pointer-events:none">
<defs>
${built.map((b) => b.filter).join('\n')}
</defs>
</svg>
`;

const NOSVG = ':root:not([data-gd-effects="blur"], [data-gd-effects="solid"])';
const SOLID = ':not([data-gd-solid], [data-gd-solid] *)';
const optical = (b) => `${NOSVG}:has(#gd-glass-${b.id}) ${b.css}${SOLID}`;
const css = `/* 由 scripts/build-glass.mjs 生成，请勿手改。
   静态 SVG filter：位移 + 高光/细黑线贴图在构建期算好，运行时没有 JavaScript。 */
${built.map((b) => {
  const cornerCss = b.cornerK === 1 ? 'round' : `superellipse(${b.cornerK})`;
  const sizing = b.tier
    ? `  box-sizing: border-box;
  border-radius: ${b.r}px;
  corner-shape: ${cornerCss};
  flex: none;
${b.unclamp ? '  max-width: none;\n  max-height: none;\n' : ''}`
    : `  justify-content: center;
  corner-shape: ${cornerCss};\n`;
  return `${b.css} {
  width: ${b.w}px;
  height: ${b.h}px;
${sizing}}`;
}).join('\n\n')}

@supports (backdrop-filter: url(#gd-glass-capsule-34)) {
${built.map((b) => {
  const filter = `blur(calc(${b.blur} * var(--glass-blur-k, ${b.blurK ?? 1}))) saturate(calc(var(--lg-vibrancy) * 100%)) url(#gd-glass-${b.id})`;
  // 胶囊玻璃镜片层在 ::before 上（避免 clip-path 裁掉外投影），SVG 仅叠折射，高光完全保留给 CSS ::after
  if (b.surface === 'capsule') {
    return `  ${optical(b)}::before {
    backdrop-filter: ${filter};
    -webkit-backdrop-filter: ${filter};
  }`;
  }
  const keepCssLayers = b.surface === 'thumb';
  return `  ${optical(b)} {
    backdrop-filter: ${filter};
${keepCssLayers ? '' : `    /* SVG 接管内部高光，仅清掉 CSS 渐变保留 background-color 涂层；::before 承载外部细黑线，保留不隐藏 */
    background-image: none !important;
    --lg-css-stroke-alpha: 0;
    --lg-css-dispersion: 0;
`}  }${keepCssLayers ? '' : `
  ${optical(b)}::after {
    opacity: 0 !important;
  }`}`;
}).join('\n\n')}
}
`;

mkdirSync(resolve(ROOT, '控件/assets'), { recursive: true });
writeFileSync(resolve(ROOT, '控件/assets/glass-defs.svg'), sprite, 'utf8');
writeFileSync(resolve(ROOT, '控件/css/src/components/63-glass-svg.css'), css, 'utf8');
console.log(`glass-defs.svg · ${(statSync(resolve(ROOT, '控件/assets/glass-defs.svg')).size / 1024).toFixed(1)} KB`);
console.log(`63-glass-svg.css · ${built.length} 个 shape`);
for (const b of built) console.log(`  ${b.id}: ${b.w}x${b.h} r${b.r} K${b.cornerK} → dmap ${b.mw}x${b.mh}, hmap ${b.hw}x${b.hh}, scale ${b.scale.toFixed(2)}`);
