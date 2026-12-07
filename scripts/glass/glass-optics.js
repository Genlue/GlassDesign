// ============================================================
// Lumina · Glass Optics
// 渲染层里**只跟形状和参数有关**的那部分：位移图、内部高光贴图。
//
// 坐标系：形状是**元素本地 CSS 像素**（左上角原点）；贴图按 mw × mh 生成，
// 内部把形状等比缩到贴图空间再求 SDF。
// ============================================================

import { resolveGlassShape, glassField, glassGradient, gSmoothstep } from './glass-shape.js';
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
      // 棱镜色散：当 dispersion > 0 时，沿对角象限给高光棱边叠加克制的暖/冷光谱微偏色，
      // 零额外滤镜开销即可呈现出玻璃折射色散感。
      let r = 255;
      let g = 255;
      let b = 255;
      if (p.dispersion > 0.01) {
        const quad = (px * py) / Math.max(1, s.hw * s.hh);
        const shift = p.dispersion * quad * 0.55;
        if (shift > 0) {
          g = Math.round(255 * (1 - shift * 0.14));
          b = Math.round(255 * (1 - shift * 0.34));
        } else {
          const cool = -shift;
          r = Math.round(255 * (1 - cool * 0.32));
          g = Math.round(255 * (1 - cool * 0.10));
        }
      }
      data[i] = r;
      data[i + 1] = g;
      data[i + 2] = b;
      data[i + 3] = Math.round(wVal * 255);
    }
  }
  return data;
}
