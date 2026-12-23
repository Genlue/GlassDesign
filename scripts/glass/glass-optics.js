// ============================================================
// Lumina · Glass Optics
// 渲染层里**只跟形状和参数有关**的那部分：位移图、内部高光贴图。
//
// 坐标系：形状是**元素本地 CSS 像素**（左上角原点）；贴图按 mw × mh 生成，
// 内部把形状等比缩到贴图空间再求 SDF。
// ============================================================

import { resolveGlassShape, glassField, glassGradient, gSmoothstep } from './glass-shape.js';
import { dropletField } from './droplet.js';
import { GLASS_OPTICS_DEFAULTS, normalizeGlassOptics } from './glass-schema.js';

export { GLASS_OPTICS_DEFAULTS, normalizeGlassOptics };

const optClamp01 = (v) => Math.min(1, Math.max(0, v));

/**
 * feDisplacementMap 的 scale 契约：通道 ≈ 127.5 × (1 + q)，
 * 所以 scale = 2 × 峰值 CSS px。amount=0 或 band=0 时显式归零，
 * 不让 8 位中性值 128 留下 amount/255 的残余位移。
 */
export function glassDisplacementScale(amount, band) {
  const a = Number(amount);
  const b = Number(band);
  return Number.isFinite(a) && Number.isFinite(b) && a > 0 && b > 0 ? 2 * a : 0;
}

/** 贴图尺寸：保持长宽比，最长边不超过 max */
export function glassMapSize(shape, max) {
  const k = Math.min(2, max / Math.max(shape.w, shape.h));
  return [Math.max(8, Math.round(shape.w * k)), Math.max(8, Math.round(shape.h * k))];
}

/** 把形状按贴图尺寸重解析一遍（多边形顶点与超椭圆半径跟着缩放） */
function shapeAt(shape, mw, mh, params) {
  const kx = mw / shape.w;
  const ky = mh / shape.h;
  const kMin = Math.min(kx, ky);
  return resolveGlassShape({
    w: mw,
    h: mh,
    radius: shape.radius * kMin,
    rx: shape.rx * kx,
    ry: shape.ry * ky,
    cornerK: Number.isFinite(Number(params?.cornerK)) ? Number(params.cornerK) : shape.cornerK,
    polygon: shape.verts
      ? shape.verts.map(([x, y]) => [x * kx + mw / 2, y * ky + mh / 2])
      : null,
  });
}

/**
 * 位移贴图：R/G 存单位方向 × 圆弧剖面，B 恒 1，A 恒 255。
 */
export function glassDisplacementField(shape, params, mw, mh) {
  const p = normalizeGlassOptics(params);
  const base = resolveGlassShape(shape);
  const s = shapeAt(base, mw, mh, p);
  const data = new Uint8ClampedArray(mw * mh * 4);

  const field = [0, 0, 0, 0];
  const grad = [0, 0];
  const bandPx = p.band * (mw / base.w);

  if (bandPx <= 0) {
    for (let i = 0; i < data.length; i += 4) {
      data[i] = 128;
      data[i + 1] = 128;
      data[i + 2] = 255;
      data[i + 3] = 255;
    }
    return data;
  }

  for (let y = 0; y < mh; y++) {
    for (let x = 0; x < mw; x++) {
      const cx = x + 0.5 - s.hw;
      const cy = y + 0.5 - s.hh;
      glassField(s, cx, cy, field);

      const d01 = optClamp01(-field[0] / bandPx);
      const lensX = 1 - d01;
      const profile = 1 - Math.sqrt(Math.max(0, 1 - lensX * lensX));

      glassGradient(s, cx, cy, grad);
      const rl = Math.hypot(cx, cy);
      let ux = grad[0] + p.depth * (rl > 1e-4 ? cx / rl : 0);
      let uy = grad[1] + p.depth * (rl > 1e-4 ? cy / rl : 0);
      const ul = Math.hypot(ux, uy);
      if (ul > 1e-5) {
        ux /= ul;
        uy /= ul;
      } else {
        ux = uy = 0;
      }

      const i = (y * mw + x) * 4;
      data[i] = Math.round(127.5 - ux * profile * 127.5);
      data[i + 1] = Math.round(127.5 - uy * profile * 127.5);
      data[i + 2] = 255;
      data[i + 3] = 255;
    }
  }
  return data;
}

/**
 * 内部高光贴图（纯白 RGBA8，配合 feComposite operator="over"）：
 *
 *   ① 内部主高光（strokeAlpha / strokeHalf / strokeFeather）—— 贴着外轮廓、在形状内部染白；
 *      上下直边紧贴外沿，进入圆角后平滑内敛 cornerGap（0.5px）并沿圆角渐隐。
 *   ② 微弱体积衬托（sheen / sheenDepth）—— 主高光带内侧的极浅过渡。
 *
 *   注：外轮廓黑线严格画在形状外侧（由 CSS ::before 以 inset:-0.6px 承载），
 *   绝不占用 sd < 0 的玻璃内部空间，避免圆形/胶囊被压成竖直椭圆。
 */
export function glassHighlightField(shape, params, mw, mh) {
  const p = normalizeGlassOptics(params);
  const base = resolveGlassShape(shape);
  const s = shapeAt(base, mw, mh, p);
  const data = new Uint8ClampedArray(mw * mh * 4);

  const kx = mw / base.w;
  const specWidthPx = Math.max(0, p.strokeHalf * 2) * kx;
  const specFeatherPx = Math.max(0.05, p.strokeFeather) * kx;
  const specAlpha = p.strokeAlpha;
  const specOn = specAlpha > 0 && specWidthPx > 0;

  const washDepthPx = p.sheenDepth * kx;
  const washAlpha = p.sheen;
  const washOn = washAlpha > 0 && washDepthPx > 0;
  if (!specOn && !washOn) return data;

  const cornerGapPx = p.cornerGap * kx;
  const washFadeEnd = 0.90;

  const useCustomLight = Math.abs(p.light % 180) > 1e-3;
  const rad = (p.light * Math.PI) / 180;
  const lx = -Math.sin(rad);
  const ly = Math.cos(rad);
  const cornerTFor = (f) => {
    if (!useCustomLight) return f[3];
    const dh = optClamp01(Math.abs(f[1] * lx + f[2] * ly));
    return Math.acos(dh) / (Math.PI * 0.5);
  };

  const SS = 4;
  const SAMPLES = SS * SS;
  const pixelRadius = Math.SQRT1_2;
  const maxSpecReach = cornerGapPx + specWidthPx + specFeatherPx + 1.0 * kx;
  const reach = Math.max(
    specOn ? maxSpecReach : 0,
    washOn ? washDepthPx + cornerGapPx : 0
  ) + pixelRadius;

  const fCenter = [0, 0, 0, 0];
  const fSub = [0, 0, 0, 0];

  for (let y = 0; y < mh; y++) {
    for (let x = 0; x < mw; x++) {
      const px = x + 0.5 - s.hw;
      const py = y + 0.5 - s.hh;
      glassField(s, px, py, fCenter);
      const sdCenter = fCenter[0];
      if (sdCenter > pixelRadius || -sdCenter > reach) continue;

      const tCenter = cornerTFor(fCenter);
      const yScale = useCustomLight
        ? ((fCenter[1] * lx + fCenter[2] * ly) <= 0 ? 1.0 : p.hlBottom)
        : (py < 0 ? 1.0 : p.hlBottom);

      // ① 内部主高光带（4×4 超采样，只在轮廓内部生成）
      let specVal = 0;
      if (specOn && sdCenter <= pixelRadius && -sdCenter <= maxSpecReach + pixelRadius && tCenter < washFadeEnd) {
        let sCov = 0;
        for (let sy = 0; sy < SS; sy++) {
          const cy = y + (sy + 0.5) / SS - s.hh;
          for (let sx = 0; sx < SS; sx++) {
            const cx = x + (sx + 0.5) / SS - s.hw;
            glassField(s, cx, cy, fSub);
            if (fSub[0] > 0) continue;
            const t = cornerTFor(fSub);
            if (t >= washFadeEnd) continue;
            const inward = -fSub[0];
            const gap = cornerGapPx * gSmoothstep(0.0, 0.72, t);
            const outerEdge = gSmoothstep(gap - specFeatherPx * 0.5, gap + specFeatherPx * 0.8, inward);
            const innerEdge = 1 - gSmoothstep(gap + specWidthPx - specFeatherPx, gap + specWidthPx + specFeatherPx, inward);
            if (outerEdge <= 0 || innerEdge <= 0) continue;
            const cornerFade = 1 - Math.pow(gSmoothstep(0.12, washFadeEnd, t), 1 / Math.max(0.2, p.falloff));
            sCov += outerEdge * innerEdge * cornerFade;
          }
        }
        specVal = (sCov / SAMPLES) * specAlpha * yScale;
      }

      // ② 内侧极淡体积衬托
      let washVal = 0;
      if (washOn && sdCenter <= 0 && tCenter < washFadeEnd) {
        const inward = -sdCenter;
        const gap = cornerGapPx * gSmoothstep(0.0, 0.72, tCenter);
        if (inward > gap) {
          const dRel = inward - gap;
          const fade = Math.pow(1 - gSmoothstep(0, washDepthPx, dRel), 2.0);
          const cornerFade = 1 - gSmoothstep(0.08, washFadeEnd, tCenter);
          washVal = fade * washAlpha * cornerFade * yScale;
        }
      }

      const wVal = optClamp01(Math.max(specVal, washVal + specVal * 0.5));
      if (wVal <= 0) continue;

      const i = (y * mw + x) * 4;
      // 高光通道保持纯白，色散完全交由 SVG 滤镜中的真实 RGB 三通道折射位移实现，
      // 避免静态左黄右蓝的假色偏。
      data[i] = 255;
      data[i + 1] = 255;
      data[i + 2] = 255;
      data[i + 3] = Math.round(wVal * 255);
    }
  }
  return data;
}

/* ==========================================================================
   DeskCanvas LiquidGlass 核心光学移植（位移剖面 / 双透镜 / 两侧压暗系数图）
   坐标直接以 CSS 像素求值，feDisplacementMap 在 primitiveUnits=userSpaceOnUse
   下 scale 单位也是 CSS px，因此贴图分辨率变化不改变位移量。
   ========================================================================== */
const sstep = (e0, e1, x) => {
  if (e1 <= e0) return x >= e1 ? 1 : 0;
  const t = optClamp01((x - e0) / (e1 - e0));
  return t * t * (3 - 2 * t);
};

function dcHighlightBias(coverage, bias) {
  return coverage / Math.max(1 + bias * (1 - coverage), 0.000001);
}

// 与控件/src/base/droplet.rs `compute_desk_maps` 一致的 DeskCanvas 原版静态贴图（用于固定尺寸静态 filter）
export function deskCanvasLensMaps(shape, mw, mh, cfg = {}) {
  const base = resolveGlassShape(shape);
  const droplet = cfg.droplet === true;
  const refraction = Number.isFinite(cfg.refraction) ? cfg.refraction : 1;
  const innerH = 12.5;
  const innerA = -25 * refraction;
  const maxInner = Math.max(0.01, -innerA);
  const scaleIn = 2 * maxInner;
  const dark = cfg.dark === true;
  const keyThreshold = dark ? Math.cos(1.3089969389957472) : Math.cos(1.8500490071139892);

  const dmapIn = new Uint8ClampedArray(mw * mh * 4);
  const keyMap = new Uint8ClampedArray(mw * mh * 4);
  const hlMap = new Uint8ClampedArray(mw * mh * 4);
  const rimMap = new Uint8ClampedArray(mw * mh * 4);
  const covMap = new Uint8ClampedArray(mw * mh * 4);

  const stripP = (depth, h, curv, aa) => {
    const u = optClamp01(depth / h);
    const prof = (1 - curv) + curv * (1 - u) * (1 - u);
    return prof * optClamp01(depth / aa + 0.5) * optClamp01((h - depth) / aa + 0.5);
  };
  const biasF = (cov, b) => cov / Math.max(1 + b * (1 - cov), 1e-6);

  for (let y = 0; y < mh; y++) {
    for (let x = 0; x < mw; x++) {
      const px = ((x + 0.5) / mw) * base.w - base.w / 2;
      const py = ((y + 0.5) / mh) * base.h - base.h / 2;
      let sd;
      let nx;
      let ny;
      if (droplet) {
        [sd, nx, ny] = dropletField(px, py, base.w, base.h);
      } else {
        const r = Math.min(base.radius, base.hw, base.hh);
        const qx = Math.abs(px) - (base.hw - r);
        const qy = Math.abs(py) - (base.hh - r);
        sd = Math.hypot(Math.max(qx, 0), Math.max(qy, 0)) + Math.min(Math.max(qx, qy), 0) - r;
        if (qx > 0 && qy > 0) { const l = Math.hypot(qx, qy) || 1; nx = Math.sign(px) * qx / l; ny = Math.sign(py) * qy / l; }
        else if (qx > qy) { nx = Math.sign(px); ny = 0; } else { nx = 0; ny = Math.sign(py); }
      }
      const depth = -sd;
      const i = (y * mw + x) * 4;

      const u = optClamp01(depth / innerH);
      const innerDisp = innerA * (1 - Math.sqrt(Math.max(0, u * (2 - u))));
      dmapIn[i] = Math.round(127.5 * (1 + nx * innerDisp / maxInner));
      dmapIn[i + 1] = Math.round(127.5 * (1 + ny * innerDisp / maxInner));
      dmapIn[i + 2] = 255; dmapIn[i + 3] = 255;

      let key = 0;
      if (sd >= -1.85) {
        const aa = Math.max(Math.abs(nx) + Math.abs(ny), 0.0001);
        const cov = optClamp01(0.5 - depth / aa);
        const strip = (1 - cov) * optClamp01((0.8533333333 - depth) / aa + 0.5);
        key = optClamp01(biasF(strip * sstep(keyThreshold, 1, nx), 0.5) + biasF(strip * sstep(keyThreshold, 1, -nx), 0.5));
      }
      keyMap[i] = keyMap[i + 1] = keyMap[i + 2] = Math.round(key * 255); keyMap[i + 3] = 255;

      let specM = 0;
      if (depth < 9) {
        const aa = Math.max(Math.abs(nx) + Math.abs(ny), 0.0001);
        const align = -ny;
        const direct = stripP(depth, 2, 0.75, aa);
        const diff = stripP(depth, 12, 1.0, aa);
        const sp = 0.17364817766693033, dsp = 0.6156614753256583;
        specM = Math.min(0.51, direct * sstep(sp, 1, align) + direct * sstep(sp, 1, -align)
          + biasF(diff * sstep(dsp, 1, align), 11.333333333333334) + biasF(diff * sstep(dsp, 1, -align), 11.333333333333334));
      }
      const ma = Math.min(specM, 1);
      const rim = (ma * ma * 0.55 + Math.pow(ma, 4) * 0.2) * 1.2;
      hlMap[i] = hlMap[i + 1] = hlMap[i + 2] = 255; hlMap[i + 3] = Math.round(ma * 255);
      rimMap[i] = rimMap[i + 1] = rimMap[i + 2] = Math.round(Math.min(1, rim) * 255); rimMap[i + 3] = 255;

      const aad = Math.max(Math.abs(nx) + Math.abs(ny), 0.0001);
      covMap[i] = covMap[i + 1] = covMap[i + 2] = 255;
      covMap[i + 3] = Math.round(optClamp01(0.5 - sd / aad) * 255);
    }
  }
  return { dmapIn, keyMap, hlMap, rimMap, covMap, scaleIn };
}
