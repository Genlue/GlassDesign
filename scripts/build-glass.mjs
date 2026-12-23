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

// DeskCanvas 位移/压暗系数图是低频平滑梯度，256px 足够且体积小
const MAX_DMAP = 256;

// 调好的固定 DeskCanvas 光学档位（不随通透度滑块跳变）
const DESK_OPTICS = {
  capsule: { refraction: 0.85, lensHeight: 1.0, dispersion: 0 },
  thumb: { refraction: 0.30, lensHeight: 0.42, dispersion: 0 },
  panel: { refraction: 0.90, lensHeight: 1.1, dispersion: 0.22 },
  menu: { refraction: 0.90, lensHeight: 1.0, dispersion: 0.22 },
  sheet: { refraction: 0.95, lensHeight: 1.15, dispersion: 0.22 },
  toast: { refraction: 0.80, lensHeight: 1.0, dispersion: 0.18 },
};

// DeskCanvas HyperGlassRecipe Light 分级（Clarity=72 之外独立固定涂层透明度曲线）：
// fill 层保留锐利主光线（w1=0，fillMix 0.34），face sat=1.16 / bright=0.03 / contrast=1.05。
const FILL_MIN_W = 0.24;
const FILL_MIX_W = 0.34;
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

function buildOne(s) {
  const baseP = schema.glassSurfaceDefaults(s.surface);
  const p = s.cornerK !== undefined ? { ...baseP, cornerK: s.cornerK } : baseP;
  const shape = shapeMod.resolveGlassShape({ w: s.w, h: s.h, radius: s.r, cornerK: p.cornerK });
  const cfg = DESK_OPTICS[s.surface] ?? DESK_OPTICS.panel;
  const dropletShape = s.surface === 'capsule' || s.surface === 'toast' || s.surface === 'thumb';

  const [dw, dh] = optics.glassMapSize(shape, MAX_DMAP);
  const maps = optics.deskCanvasLensMaps(shape, dw, dh, { droplet: dropletShape, ...cfg });
  const pngUri = (buf) => `data:image/png;base64,${encodePng(dw, dh, buf).toString('base64')}`;
  const dInUri = pngUri(maps.dmapIn);
  const dOutUri = pngUri(maps.dmapOut);
  const oMaskUri = pngUri(maps.outerMask);
  const sideUri = pngUri(maps.sideFactor);

  // 色散 f = dispersion*0.14，R/G/B 采样位移分别乘 (1+f)/1/(1-f)
  const f = cfg.dispersion * 0.14;
  const buildInnerPrimitives = () => {
    if (cfg.dispersion <= 0.001) {
      return `  <feDisplacementMap in="SourceGraphic" in2="dIn" xChannelSelector="R" yChannelSelector="G" scale="${maps.scaleIn.toFixed(3)}" result="innerLens"/>`;
    }
    const sR = maps.scaleIn * (1 + f);
    const sG = maps.scaleIn;
    const sB = maps.scaleIn * (1 - f);
    return `  <feDisplacementMap in="SourceGraphic" in2="dIn" xChannelSelector="R" yChannelSelector="G" scale="${sR.toFixed(3)}" result="dispR"/>
  <feColorMatrix in="dispR" type="matrix" values="1 0 0 0 0  0 0 0 0 0  0 0 0 0 0  0 0 0 1 0" result="rCh"/>
  <feDisplacementMap in="SourceGraphic" in2="dIn" xChannelSelector="R" yChannelSelector="G" scale="${sG.toFixed(3)}" result="dispG"/>
  <feColorMatrix in="dispG" type="matrix" values="0 0 0 0 0  0 1 0 0 0  0 0 0 0 0  0 0 0 1 0" result="gCh"/>
  <feDisplacementMap in="SourceGraphic" in2="dIn" xChannelSelector="R" yChannelSelector="G" scale="${sB.toFixed(3)}" result="dispB"/>
  <feColorMatrix in="dispB" type="matrix" values="0 0 0 0 0  0 0 0 0 0  0 0 1 0 0  0 0 0 1 0" result="bCh"/>
  <feBlend in="rCh" in2="gCh" mode="screen" result="rg"/>
  <feBlend in="rg" in2="bCh" mode="screen" result="innerLens"/>`;
  };

  // Chrome 159 实测：backdrop-filter 引用 SVG filter 时 filterUnits=userSpaceOnUse 的 x/y 会按页面根坐标解释，
  // 导致 filter region 偏离元素；改为 filterUnits=objectBoundingBox（0..100% 对齐元素框）+ primitiveUnits=userSpaceOnUse
  // （feImage 尺寸与 scale/stdDeviation 均为元素本地 CSS px，原点精确对齐左上角，贴图不偏移、外圈采样向内不产生黑边）。
  // 主光线在 SourceGraphic（锐利背景）上做位移；fill 模糊在 SVG 内部并行分支，不与 CSS blur 串联。
  const filter = `<filter id="gd-glass-${s.id}" x="0%" y="0%" width="100%" height="100%" filterUnits="objectBoundingBox" primitiveUnits="userSpaceOnUse" color-interpolation-filters="sRGB">
  <feImage href="${dInUri}" result="dIn" x="0" y="0" width="${s.w}" height="${s.h}" preserveAspectRatio="none"/>
  <feImage href="${dOutUri}" result="dOut" x="0" y="0" width="${s.w}" height="${s.h}" preserveAspectRatio="none"/>
  <feImage href="${oMaskUri}" result="oMask" x="0" y="0" width="${s.w}" height="${s.h}" preserveAspectRatio="none"/>
  <feImage href="${sideUri}" result="sideFactor" x="0" y="0" width="${s.w}" height="${s.h}" preserveAspectRatio="none"/>
  <feGaussianBlur in="SourceGraphic" stdDeviation="7" result="fill"/>
${buildInnerPrimitives()}
  <feDisplacementMap in="SourceGraphic" in2="dOut" xChannelSelector="R" yChannelSelector="G" scale="${maps.scaleOut.toFixed(3)}" result="outerRaw"/>
  <feComposite in="outerRaw" in2="oMask" operator="in" result="outerA"/>
  <feComposite in="outerA" in2="innerLens" operator="over" result="lens"/>
  <feBlend in="lens" in2="fill" mode="darken" result="lensMin"/>
  <feComposite in="lensMin" in2="lens" operator="arithmetic" k1="0" k2="${FILL_MIN_W}" k3="${(1 - FILL_MIN_W).toFixed(2)}" k4="0" result="minMixed"/>
  <feComposite in="minMixed" in2="fill" operator="arithmetic" k1="0" k2="${(1 - FILL_MIX_W).toFixed(2)}" k3="${FILL_MIX_W}" k4="0" result="filled"/>
  <feColorMatrix in="filled" type="matrix" values="${faceGradeValues}" result="graded"/>
  <feBlend in="graded" in2="sideFactor" mode="multiply"/>
</filter>`;

  return { ...s, cornerK: p.cornerK, mw: dw, mh: dh, hw: 0, hh: 0, filter, scale: maps.scaleIn, dropletShape };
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
   静态 SVG filter：DeskCanvas 双透镜折射 + 8DIP 并行 fill + 面部分级 + 两侧乘性压暗；
   胶囊轮廓与统一 CSS 高光共享 --droplet-clip，运行时无 JS 绘制。 */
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
  // 注意：url(#...) 必须在第一位采样未预模糊的锐利背景；fill 模糊已在 filter 内部并行完成。
  const filter = `url(#gd-glass-${b.id}) saturate(calc(var(--lg-vibrancy) * 100%))`;
  if (b.surface === 'capsule') {
    return `  ${optical(b)}::before {
    backdrop-filter: ${filter};
    -webkit-backdrop-filter: ${filter};
  }`;
  }
  return `  ${optical(b)} {
    backdrop-filter: ${filter};
    -webkit-backdrop-filter: ${filter};
  }`;
}).join('\n\n')}
}
`;

mkdirSync(resolve(ROOT, '控件/assets'), { recursive: true });
writeFileSync(resolve(ROOT, '控件/assets/glass-defs.svg'), sprite, 'utf8');
writeFileSync(resolve(ROOT, '控件/css/src/components/63-glass-svg.css'), css, 'utf8');
console.log(`glass-defs.svg · ${(statSync(resolve(ROOT, '控件/assets/glass-defs.svg')).size / 1024).toFixed(1)} KB`);
console.log(`63-glass-svg.css · ${built.length} 个 shape`);
for (const b of built) console.log(`  ${b.id}: ${b.w}x${b.h} r${b.r} K${b.cornerK} → dmap ${b.mw}x${b.mh}, scale ${b.scale.toFixed(2)}`);
