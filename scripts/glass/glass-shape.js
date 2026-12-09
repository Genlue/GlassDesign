// ============================================================
// Lumina · Glass Shape
// 液态玻璃的形状层：把 { w, h, radius | rx/ry/cornerK | polygon } 变成一个可求值的场。
//
// 这里是**唯一**一版 SDF。CSS 那条路（refraction.js 生成位移贴图）和渲染层
// （glass-optics.js 生成位移图与高光图）都从这里取数，不允许各写一份 ——
// 两份迟早会漂移，而对拍的时候你分不清是算法错了还是系数错了。
//
// 坐标系：形状本地像素、原点在左上角；求值时传的是**以中心为原点**的 cx, cy。
// 内部为负、外部为正，和 DeskCanvas 的 LiquidGlassShape 一致。
// ============================================================

const G_EPS = 1e-5;

/** 纯函数，无 DOM、无状态：可以在 node 里直接单测 */
export function gSmoothstep(edge0, edge1, x) {
  if (edge1 <= edge0) return x >= edge1 ? 1 : 0;
  const t = Math.min(1, Math.max(0, (x - edge0) / (edge1 - edge0)));
  return t * t * (3 - 2 * t);
}

/** 圆角矩形 SDF（iq 的式子，与 LiquidGlassPass.sdRoundedRect 同一个） */
export function sdRoundedRect(px, py, hw, hh, r) {
  const qx = Math.abs(px) - hw + r;
  const qy = Math.abs(py) - hh + r;
  const outside = Math.hypot(Math.max(qx, 0), Math.max(qy, 0));
  return Math.min(Math.max(qx, qy), 0) + outside - r;
}

/**
 * 方向场：用「膨胀后的圆角」重算一遍，四个分支逐字对应 gradSdRoundedRect。
 * 返回外法线（指向形状外侧）。直边上的方向必须由这个膨胀场给出，
 * 用真实圆角算会锁死在轴上，转角出现硬折。
 */
export function gradSdRoundedRect(px, py, hw, hh, r) {
  const cornerX = Math.abs(px) - (hw - r);
  const cornerY = Math.abs(py) - (hh - r);
  const sx = px >= 0 ? 1 : -1;
  const sy = py >= 0 ? 1 : -1;

  if (cornerX >= 0 && cornerY >= 0) {
    const mx = Math.max(cornerX, G_EPS);
    const my = Math.max(cornerY, G_EPS);
    const l = Math.hypot(mx, my);
    return [sx * mx / l, sy * my / l];
  }
  if (cornerX >= 0) return [sx, 0];
  if (cornerY >= 0) return [0, sy];

  const ex = Math.max(-cornerX, G_EPS);
  const ey = Math.max(-cornerY, G_EPS);
  const l = Math.hypot(ex, ey);
  return [sx * ey / l, sy * ex / l];
}

/**
 * 连续圆角矩形（超椭圆）场：与 CSS `corner-shape: superellipse(K)` + `border-radius: rx / ry` 对齐。
 * 指数 p = 2^K（K=1 为普通圆角 p=2；K=1.3 为柔和连续圆角 p≈2.46）。
 * 写进 out：[sd（内负外正）, 法线x, 法线y, 圆角进度 t ∈ [0, 1]]。
 * t=0 为上下直边进入圆角的切点，t=1 为过完圆角进入左右直边的切点。
 */
export function superellipseRectField(px, py, hw, hh, rx, ry, K = 1.3, out = [0, 0, 0, 0]) {
  const p = Math.pow(2, K);
  const cx = Math.min(Math.max(rx, 0), hw);
  const cy = Math.min(Math.max(ry, 0), hh);
  const qx = Math.abs(px) - (hw - cx);
  const qy = Math.abs(py) - (hh - cy);
  const sx = px >= 0 ? 1 : -1;
  const sy = py >= 0 ? 1 : -1;

  if (qx > 0 && qy > 0 && cx > G_EPS && cy > G_EPS) {
    const u = qx / cx;
    const v = qy / cy;
    const up = Math.pow(u, p);
    const vp = Math.pow(v, p);
    const sum = up + vp;
    if (sum <= 1e-12) {
      out[0] = -Math.min(cx, cy);
      out[1] = 0;
      out[2] = sy;
      out[3] = 0;
      return out;
    }
    const upm1 = Math.pow(u, p - 1);
    const vpm1 = Math.pow(v, p - 1);
    const gx = upm1 / cx;
    const gy = vpm1 / cy;
    const gLen = Math.hypot(gx, gy) || 1e-6;
    out[0] = (sum - Math.pow(sum, (p - 1) / p)) / gLen;
    out[1] = sx * (gx / gLen);
    out[2] = sy * (gy / gLen);
    out[3] = Math.atan2(gx, gy) / (Math.PI * 0.5);
    return out;
  }

  if (qx <= 0 && qy > 0) {
    out[0] = qy - cy;
    out[1] = 0;
    out[2] = sy;
    out[3] = 0;
    return out;
  }
  if (qy <= 0 && qx > 0) {
    out[0] = qx - cx;
    out[1] = sx;
    out[2] = 0;
    out[3] = 1;
    return out;
  }
  if (qx > qy) {
    out[0] = qx - cx;
    out[1] = sx;
    out[2] = 0;
    out[3] = 1;
  } else {
    out[0] = qy - cy;
    out[1] = 0;
    out[2] = sy;
    out[3] = 0;
  }
  return out;
}

/**
 * 任意闭合多边形：贪心求最近边 + 射线奇偶判内外，逐字对应 PolygonField。
 * verts 是「以形状中心为原点」的顶点环，首尾自动闭合（不要重复首点）。
 * 写进 out：[sd（内负外正）, 法线x, 法线y, cornerT]，不返回新数组 —— 这是个逐像素热路径。
 */
export function polygonField(px, py, verts, out) {
  let nearestX = 0;
  let nearestY = 0;
  let minD2 = Infinity;
  let sign = 1;

  for (let i = 0; i < verts.length; i++) {
    const a = verts[i];
    const b = verts[(i + 1) % verts.length];
    const ex = b[0] - a[0];
    const ey = b[1] - a[1];
    const wx = px - a[0];
    const wy = py - a[1];

    const ee = ex * ex + ey * ey;
    const t = ee > 0 ? Math.min(1, Math.max(0, (wx * ex + wy * ey) / ee)) : 0;

    const dx = wx - ex * t;
    const dy = wy - ey * t;
    const d2 = dx * dx + dy * dy;
    if (d2 < minD2) {
      minD2 = d2;
      nearestX = dx;
      nearestY = dy;
    }

    const c1 = py >= a[1];
    const c2 = py < b[1];
    const c3 = ex * wy > ey * wx;
    if ((c1 && c2 && c3) || (!c1 && !c2 && !c3)) sign = -sign;
  }

  const len = Math.sqrt(minD2);
  if (len <= G_EPS) {
    out[0] = 0;
    out[1] = 0;
    out[2] = 0;
    out[3] = 0;
    return out;
  }
  out[0] = sign * len;
  out[1] = (sign * nearestX) / len;
  out[2] = (sign * nearestY) / len;
  out[3] = Math.atan2(Math.abs(out[1]), Math.abs(out[2])) / (Math.PI * 0.5);
  return out;
}

/**
 * 四角半径不同的圆角矩形 → 多边形顶点环（元素本地像素，左上角为原点）。
 */
export function roundedRectPolygon(w, h, radii, arcStep = 2) {
  const [tl, tr, br, bl] = (radii || []).map((r) => Math.max(0, Number(r) || 0));
  const shrink = Math.min(
    1,
    w / Math.max(tl + tr, 1e-6),
    h / Math.max(tr + br, 1e-6),
    w / Math.max(bl + br, 1e-6),
    h / Math.max(tl + bl, 1e-6)
  );
  const [a, b, c, d] = [tl, tr, br, bl].map((r) => r * shrink);

  const pts = [];
  const arc = (cx, cy, r, from, to) => {
    if (r <= 0.01) {
      pts.push([cx, cy]);
      return;
    }
    const steps = Math.max(2, Math.ceil((Math.abs(to - from) * r) / arcStep));
    for (let i = 0; i <= steps; i++) {
      const ang = from + ((to - from) * i) / steps;
      pts.push([cx + Math.cos(ang) * r, cy + Math.sin(ang) * r]);
    }
  };

  // 顺时针：左上 → 右上 → 右下 → 左下（y 轴向下）
  arc(a, a, a, Math.PI, Math.PI * 1.5);
  arc(w - b, b, b, Math.PI * 1.5, Math.PI * 2);
  arc(w - c, h - c, c, 0, Math.PI * 0.5);
  arc(d, h - d, d, Math.PI * 0.5, Math.PI);
  return pts;
}

/** 方向场的膨胀圆角：1.5× 圆角，且不超过短边一半 */
export function glassGradientRadius(w, h, radius) {
  const short = Math.min(w, h);
  const r = Math.min(Math.max(radius, 0), short / 2);
  return Math.min(Math.max(r * 1.5, r), short / 2);
}

/**
 * 把用户给的形状描述补齐成求值用的结构（幂等：已经是解析过的直接返回）。
 * @param {{w?:number,h?:number,radius?:number,rx?:number,ry?:number,cornerK?:number,polygon?:number[][]}} [shape]
 */
export function resolveGlassShape(shape = {}) {
  if (shape && shape.__resolved) return shape;

  const w = Math.max(1, Number(shape?.w) || 24);
  const h = Math.max(1, Number(shape?.h) || 16);
  const hw = w / 2;
  const hh = h / 2;
  const short = Math.min(w, h);
  const rawPolygon = Array.isArray(shape?.polygon) && shape.polygon.length >= 3 ? shape.polygon : null;
  const radius = Math.min(Math.max(Number(shape?.radius ?? h / 2) || 0, 0), short / 2);
  const rx = Math.min(Math.max(Number(shape?.rx ?? radius) || 0, 0), hw);
  const ry = Math.min(Math.max(Number(shape?.ry ?? radius) || 0, 0), hh);
  const cornerK = Number.isFinite(Number(shape?.cornerK)) ? Math.max(0.5, Number(shape.cornerK)) : 1.15;

  // 顶点换算到「以中心为原点」的坐标系，一次算完，逐像素循环里不再减
  const verts = rawPolygon
    ? rawPolygon.map(([x, y]) => [Number(x) - hw, Number(y) - hh])
    : null;

  return {
    __resolved: true,
    w,
    h,
    hw,
    hh,
    radius,
    rx,
    ry,
    cornerK,
    gradRadius: glassGradientRadius(w, h, radius),
    gradRx: Math.min(Math.max(rx * 1.5, rx), hw),
    gradRy: Math.min(Math.max(ry * 1.5, ry), hh),
    isPolygon: !!verts,
    verts,
    edgeCount: verts ? verts.length : 0,
  };
}

/**
 * 求一点的场。cx/cy 是以中心为原点的本地像素。
 * 写进 out：[sd, 法线x, 法线y, cornerT]
 */
export function glassField(shape, cx, cy, out = [0, 0, 0, 0]) {
  if (shape.isPolygon) return polygonField(cx, cy, shape.verts, out);
  return superellipseRectField(cx, cy, shape.hw, shape.hh, shape.rx, shape.ry, shape.cornerK, out);
}

/** 位移用的方向场：多边形走最近边法线，圆角矩形走膨胀超椭圆/圆角；
 *  长条胶囊（w > h * 1.25 且 cornerK ≈ 1.0）在上下长边引入极轻微水滴表面张力法线偏转，
 *  让静态贴图折射同样具备 SwiftUI 式的微凸液滴充盈感，同时 1:1 单圆严格保持纯圆。 */
export function glassGradient(shape, cx, cy, out = [0, 0]) {
  if (shape.isPolygon) {
    const f = polygonField(cx, cy, shape.verts, [0, 0, 0, 0]);
    out[0] = f[1];
    out[1] = f[2];
    return out;
  }
  if (Math.abs(shape.cornerK - 1) <= 1e-4 && Math.abs(shape.rx - shape.ry) <= 1e-4) {
    const g = gradSdRoundedRect(cx, cy, shape.hw, shape.hh, shape.gradRadius);
    let gx = g[0];
    let gy = g[1];
    if (shape.w > shape.h * 1.25 && shape.hw > G_EPS) {
      // 沿长边方向叠加极轻的径向张力分量（峰值 0.045），使折射光线呈现微弧液滴感
      const nx = cx / shape.hw;
      gx += nx * 0.045 * Math.abs(gy);
      const len = Math.hypot(gx, gy) || 1;
      gx /= len;
      gy /= len;
    }
    out[0] = gx;
    out[1] = gy;
    return out;
  }
  const f = superellipseRectField(cx, cy, shape.hw, shape.hh, shape.gradRx, shape.gradRy, shape.cornerK, [0, 0, 0, 0]);
  out[0] = f[1];
  out[1] = f[2];
  return out;
}

/** 形状掩膜：内部 1、外部 0。 */
export function glassMask(sd, edge = 0.75) {
  return 1 - gSmoothstep(-edge, edge, sd);
}

/** 判断一点是否在形状内，给测试和命中检测用 */
export function glassContains(shape, cx, cy) {
  return glassField(shape, cx, cy, [0, 0, 0, 0])[0] < 0;
}
