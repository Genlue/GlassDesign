// ============================================================
// Lumina · Glass Schema
// 无 DOM 的光学契约：raw 默认值、各面覆盖项、存储范围与 UI 推荐范围。
// band / amount / strokeHalf / strokeFeather / cornerGap / darkWidth 使用形状本地 px；
// light 使用角度；cornerK 为超椭圆连续圆角指数（1.0 = 普通圆角，1.3 = 连续平滑圆角）。
// effective coating 由 theme 另乘全局通透度，不写回这里的 raw 参数。
//
// —— 关于高光的量级（Golden Gate / macOS 27 · iOS 27）：
//    strokeAlpha 一律保持克制。玻璃的形状由**偏灰的基底**（tokens.css 的 --glass-rgb）
//    与背景之间的明度差读出来，不是靠高光描边。高光一旦加重，在低像素密度
//    屏幕上就是一圈可见的颗粒 —— 1px 宽的亮带落在非整数物理像素上，
//    每台设备栅格化出来的结果都不一样，看起来像噪点而不是玻璃。
//    要更「通透」就调 coating / vibrancy，不要抬 strokeAlpha。
// ============================================================

export const GLASS_OPTICS_DEFAULTS = Object.freeze({
  band: 26,
  amount: 18,
  depth: 0.68,
  dispersion: 0.26,
  vibrancy: 1.85,
  coating: 0.20,
  coatingColor: 'glass',
  strokeHalf: 0.85,
  strokeFeather: 0.30,
  strokeAlpha: 0.56,
  falloff: 1,
  light: 0,
  blurK: 0.5,
  // 边缘柔光：贴边锐利主高光之内的玻璃体积过渡
  sheen: 0.18,
  sheenDepth: 6.0,
  // 外轮廓细黑线（由 CSS ::before 在盒外绘制，不挤压内部）
  cornerGap: 0.45,
  darkWidth: 0.55,
  darkAlpha: 0.22,
  hlBottom: 0.88,
  cornerK: 1.15,
});

/** 各面只列覆盖项；glassSurfaceDefaults(id) 返回一套完整 raw 参数。 */
export const GLASS_SURFACE_DEFAULTS = Object.freeze({
  chrome: Object.freeze({
    band: 28, amount: 18, depth: 0.65, dispersion: 0.24, coating: 0.22, vibrancy: 1.85,
    strokeAlpha: 0.52, strokeHalf: 0.85, strokeFeather: 0.32,
    sheen: 0.16, sheenDepth: 6.0, darkWidth: 0.55, darkAlpha: 0.22,
    blurK: 0.55,
  }),
  panel: Object.freeze({
    band: 34, amount: 24, depth: 0.70, dispersion: 0.32, coating: 0.24, vibrancy: 1.85,
    strokeAlpha: 0.62, strokeHalf: 0.90, strokeFeather: 0.28,
    sheen: 0.20, sheenDepth: 7.0, darkWidth: 0.55, darkAlpha: 0.24,
    blurK: 0.60,
  }),
  capsule: Object.freeze({
    band: 22, amount: 20, depth: 0.76, dispersion: 0, coating: 0.14, vibrancy: 2.00,
    strokeAlpha: 0.24, strokeHalf: 0.45, strokeFeather: 0.20,
    sheen: 0.025, sheenDepth: 3.0, darkWidth: 0.45, darkAlpha: 0.16,
    hlBottom: 0.78, cornerK: 1.0, blurK: 0.42, bloom: 0.14,
  }),
  menu: Object.freeze({
    band: 28, amount: 20, depth: 0.68, dispersion: 0.26, coating: 0.32, vibrancy: 1.80,
    strokeAlpha: 0.56, strokeHalf: 0.85, strokeFeather: 0.30,
    sheen: 0.18, sheenDepth: 6.5, darkWidth: 0.55, darkAlpha: 0.24,
    blurK: 0.65,
  }),
  toast: Object.freeze({
    band: 18, amount: 16, depth: 0.70, dispersion: 0.28, coating: 0.16, vibrancy: 1.85,
    strokeAlpha: 0.56, strokeHalf: 0.85, strokeFeather: 0.30,
    sheen: 0.18, sheenDepth: 5.5, darkWidth: 0.55, darkAlpha: 0.22,
    cornerK: 1.0, blurK: 0.35, bloom: 0.12,
  }),
  sheet: Object.freeze({
    band: 36, amount: 24, depth: 0.68, dispersion: 0.28, coating: 0.38, vibrancy: 1.80,
    strokeAlpha: 0.62, strokeHalf: 0.90, strokeFeather: 0.28,
    sheen: 0.20, sheenDepth: 7.5, darkWidth: 0.55, darkAlpha: 0.24,
    blurK: 0.75,
  }),
  dock: Object.freeze({
    band: 24, amount: 20, depth: 0.72, dispersion: 0.32, coating: 0.18, vibrancy: 1.85,
    strokeAlpha: 0.58, strokeHalf: 0.85, strokeFeather: 0.30,
    sheen: 0.18, sheenDepth: 6.0, darkWidth: 0.55, darkAlpha: 0.22,
    cornerK: 1.0, blurK: 0.35, bloom: 0.12,
  }),
  // 拇指只有 24×16：保留自身 CSS 交互镜面环，贴图补微弱晶莹折射与内衬
  thumb: Object.freeze({
    band: 6, amount: 10.5, depth: 0.78, dispersion: 0.24, coating: 0.14, vibrancy: 1.35,
    strokeAlpha: 0, strokeHalf: 0.70, strokeFeather: 0.35,
    sheen: 0.16, sheenDepth: 4.5, darkWidth: 0.50, darkAlpha: 0.18,
    cornerK: 1.0, blurK: 0.30,
  }),
});

export function glassSurfaceDefaults(id) {
  return { ...GLASS_OPTICS_DEFAULTS, ...(GLASS_SURFACE_DEFAULTS[id] ?? {}) };
}

/**
 * UI 直接消费的数值参数。min/max 是控件推荐范围；
 * storageMin/storageMax 是 raw 存储合法范围，二者可以不同。
 */
export const GLASS_PARAM_DEFS = Object.freeze([
  Object.freeze({ k: 'band', label: '折射带深度', hint: '从边缘往里多深开始弯折（本地 px）', min: 0, max: 60, step: 0.5, unit: 'px', digits: 1, storageMin: 0, storageMax: 240 }),
  Object.freeze({ k: 'amount', label: '峰值位移', hint: '贴边处最多把背景推多远（本地 px）', min: 0, max: 24, step: 0.1, unit: 'px', digits: 1, storageMin: 0, storageMax: 120 }),
  Object.freeze({ k: 'depth', label: '深度效应', hint: '叠多少径向分量；0 = 只有边缘法线，读成一层壳', min: 0, max: 1, step: 0.01, unit: '', digits: 2, storageMin: 0, storageMax: 1 }),
  Object.freeze({ k: 'dispersion', label: '色散', hint: '沿位移方向的红/蓝分离，对角象限反向', min: 0, max: 1, step: 0.01, unit: '', digits: 2, storageMin: 0, storageMax: 1 }),
  Object.freeze({ k: 'vibrancy', label: '饱和度', hint: '透过玻璃后色彩的浓度，1 = 原样', min: 0, max: 2.5, step: 0.01, unit: '×', digits: 2, storageMin: 0, storageMax: 4 }),
  Object.freeze({ k: 'coating', label: '涂层', hint: '表面色压上去的强度；0 = 纯折射，1 = 完全不透明', min: 0, max: 1, step: 0.01, unit: '', digits: 2, storageMin: 0, storageMax: 1 }),
  Object.freeze({ k: 'strokeAlpha', label: '内部高光', hint: '贴着外轮廓内侧染白亮带的强度', min: 0, max: 1, step: 0.01, unit: '', digits: 2, storageMin: 0, storageMax: 1 }),
  Object.freeze({ k: 'strokeHalf', label: '高光半宽', hint: '内部主高光亮带的半宽（本地 px）', min: 0, max: 4, step: 0.05, unit: 'px', digits: 2, storageMin: 0, storageMax: 20 }),
  Object.freeze({ k: 'strokeFeather', label: '高光羽化', hint: '高光边缘的过渡宽度（本地 px）', min: 0, max: 2, step: 0.05, unit: 'px', digits: 2, storageMin: 0, storageMax: 20 }),
  Object.freeze({ k: 'falloff', label: '高光衰减', hint: '越大越收在法线上；1 = 宽泛光', min: 0.2, max: 4, step: 0.05, unit: '', digits: 2, storageMin: 0.05, storageMax: 20 }),
  Object.freeze({ k: 'light', label: '光照角度', hint: '0° = 光从上方来，90° = 从右侧来', min: 0, max: 360, step: 5, unit: '°', digits: 0, storageMin: 0, storageMax: 360 }),
  Object.freeze({ k: 'blurK', label: '背景模糊', hint: '背景模糊倍数；CSS 兜底与原生 lens 都读取', min: 0, max: 2, step: 0.05, unit: '×', digits: 2, storageMin: 0, storageMax: 3 }),
  Object.freeze({ k: 'sheen', label: '边缘柔光', hint: '主高光之内极淡的体积衬托强度；0 = 纯锐利亮带', min: 0, max: 1, step: 0.01, unit: '', digits: 2, storageMin: 0, storageMax: 1 }),
  Object.freeze({ k: 'sheenDepth', label: '柔光深度', hint: '柔光从边缘往内衰减的距离（本地 px）', min: 0, max: 80, step: 0.5, unit: 'px', digits: 1, storageMin: 0, storageMax: 240 }),
  Object.freeze({ k: 'cornerGap', label: '高光内敛', hint: '圆角处高光相对外黑线向内收缩的空隙（本地 px）', min: 0, max: 8, step: 0.1, unit: 'px', digits: 2, storageMin: 0, storageMax: 20 }),
  Object.freeze({ k: 'darkWidth', label: '黑线宽度', hint: '外轮廓细黑线宽度（本地 px）', min: 0, max: 3, step: 0.02, unit: 'px', digits: 2, storageMin: 0, storageMax: 10 }),
  Object.freeze({ k: 'darkAlpha', label: '黑线浓度', hint: '过完圆角后两侧外轮廓细黑线的不透明度', min: 0, max: 1, step: 0.01, unit: '', digits: 2, storageMin: 0, storageMax: 1 }),
  Object.freeze({ k: 'hlBottom', label: '底部高光', hint: '底部高光相对顶部的比例', min: 0, max: 1, step: 0.01, unit: '', digits: 2, storageMin: 0, storageMax: 1 }),
  Object.freeze({ k: 'cornerK', label: '圆角连续度', hint: '超椭圆指数 K；1.0 = 普通圆角，1.3 = 苹果连续圆角', min: 1, max: 2.5, step: 0.05, unit: '', digits: 2, storageMin: 0.5, storageMax: 4 }),
]);

const GLASS_PARAM_BY_KEY = Object.fromEntries(GLASS_PARAM_DEFS.map((d) => [d.k, d]));
const glassSchemaClamp = (v, lo, hi) => Math.min(hi, Math.max(lo, v));

function glassSchemaNumber(patch, key, base) {
  const fallback = Number.isFinite(Number(base?.[key]))
    ? Number(base[key])
    : GLASS_OPTICS_DEFAULTS[key];
  const value = Number(patch?.[key]);
  return Number.isFinite(value) ? value : fallback;
}

/** 归一化一套 raw 参数；缺项取 base，不产生 NaN，不应用全局 glass 倍率。 */
export function normalizeGlassOptics(patch = {}, base = GLASS_OPTICS_DEFAULTS) {
  const source = patch && typeof patch === 'object' ? patch : {};
  const result = {};
  for (const key of Object.keys(GLASS_OPTICS_DEFAULTS)) {
    if (key === 'coatingColor') {
      const value = typeof source.coatingColor === 'string' ? source.coatingColor.trim() : '';
      const fallback = typeof base?.coatingColor === 'string' ? base.coatingColor.trim() : '';
      result.coatingColor = value || fallback || GLASS_OPTICS_DEFAULTS.coatingColor;
      continue;
    }
    const def = GLASS_PARAM_BY_KEY[key];
    const value = glassSchemaNumber(source, key, base);
    result[key] = key === 'light'
      ? ((value % 360) + 360) % 360
      : glassSchemaClamp(value, def.storageMin, def.storageMax);
  }
  return result;
}
