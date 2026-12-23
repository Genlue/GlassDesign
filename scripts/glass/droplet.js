// 四段内切圆弧水滴曲线：1:1 精确纯圆，长宽比 > 1 为平滑饱和的侧弧拱度。
// 与 Rust `base/droplet.rs` 同一套公式；path 中所有点均在元素左上角坐标系（y 向下）。

export function dropletParams(w, h) {
  const W = Number(w);
  const H = Number(h);
  const L = Math.max(W, H);
  const S = Math.min(W, H);
  const a = L / 2;
  const b = S / 2;
  const delta = a - b;
  if (delta <= 1e-6) return { circle: true, W, H, a, b };
  const P = 0.06 * b * Math.tanh(delta / (0.32 * b));
  const r = b - P;
  const d = a - r;
  const R = b + delta + (delta * delta) / (2 * P);
  const sinA = d / (R - r);
  const cosA = Math.sqrt(Math.max(0, 1 - sinA * sinA));
  const Tx = d + r * sinA;
  const Ty = -r * cosA;
  return { circle: false, W, H, a, b, P, r, d, R, sinA, cosA, Tx, Ty, delta };
}

const fmt = (n) => Number(n.toFixed(3)).toString();

/** CSS clip-path 值：1:1 为精确圆，其余为四段劣弧 path('...')。 */
export function dropletClipValue(w, h) {
  const p = dropletParams(w, h);
  if (p.circle) return 'circle(50% at 50% 50%)';
  const cx = p.W / 2;
  const cy = p.H / 2;
  // 主坐标系（长轴水平）四个切点
  const pts = [
    [-p.Tx, p.Ty], // T_tl（左上切点，Ty < 0）
    [p.Tx, p.Ty],  // T_tr
    [p.Tx, -p.Ty], // T_br
    [-p.Tx, -p.Ty],// T_bl
  ];
  const mapPt = ([x, y]) => (p.W >= p.H ? [x + cx, y + cy] : [-y + cx, x + cy]);
  const [p0, p1, p2, p3] = pts.map(mapPt);
  return `path('M ${fmt(p0[0])} ${fmt(p0[1])} A ${fmt(p.R)} ${fmt(p.R)} 0 0 1 ${fmt(p1[0])} ${fmt(p1[1])} A ${fmt(p.r)} ${fmt(p.r)} 0 0 1 ${fmt(p2[0])} ${fmt(p2[1])} A ${fmt(p.R)} ${fmt(p.R)} 0 0 1 ${fmt(p3[0])} ${fmt(p3[1])} A ${fmt(p.r)} ${fmt(p.r)} 0 0 1 ${fmt(p0[0])} ${fmt(p0[1])} Z')`;
}

const geomCache = new Map();

function dropletGeometry(w, h) {
  const key = `${w}x${h}`;
  if (geomCache.has(key)) return geomCache.get(key);
  const p = dropletParams(w, h);
  let arcs;
  if (p.circle) {
    arcs = [{ ox: 0, oy: 0, rad: p.b, a0: -Math.PI, a1: Math.PI }];
  } else {
    const topCenter = p.R - p.b;
    const botCenter = p.b - p.R;
    // 四个圆心均在 y 轴/ x 轴上；T_tr 相对右端圆心为 (r*sinA, Ty)
    const aTr = Math.atan2(p.Ty, p.Tx - p.d);
    const aBr = Math.atan2(-p.Ty, p.Tx - p.d);
    const aTrTop = Math.atan2(p.Ty - topCenter, p.Tx);
    const aTlTop = Math.atan2(p.Ty - topCenter, -p.Tx);
    const aBrBot = Math.atan2(-p.Ty - botCenter, p.Tx);
    const aBlBot = Math.atan2(-p.Ty - botCenter, -p.Tx);
    const aBlLeft = Math.atan2(-p.Ty, -p.Tx + p.d);
    const aTlLeft = Math.atan2(p.Ty, -p.Tx + p.d);
    arcs = [
      { ox: 0, oy: topCenter, rad: p.R, a0: aTlTop, a1: aTrTop },
      { ox: p.d, oy: 0, rad: p.r, a0: aTr, a1: aBr },
      { ox: 0, oy: botCenter, rad: p.R, a0: aBrBot, a1: aBlBot },
      { ox: -p.d, oy: 0, rad: p.r, a0: aBlLeft, a1: aTlLeft + Math.PI * 2 },
    ];
  }
  // 预采样多边形只用于内外判号（每段 40 点，精度 <0.001px）
  const ring = [];
  for (const a of arcs) {
    for (let i = 0; i < 40; i++) {
      const ang = a.a0 + ((a.a1 - a.a0) * i) / 40;
      ring.push([a.ox + a.rad * Math.cos(ang), a.oy + a.rad * Math.sin(ang)]);
    }
  }
  const g = { p, arcs, ring };
  geomCache.set(key, g);
  return g;
}

/** 水滴形状的有符号距离（内负外正）与外法线：四段精确圆弧距离 + 内外判号。 */
export function dropletField(px, py, w, h) {
  const g = dropletGeometry(w, h);
  const p = g.p;
  if (p.circle) {
    const sd = Math.hypot(px, py) - p.b;
    const len = Math.hypot(px, py) || 1;
    return [sd, px / len, py / len];
  }
  // 主坐标系求值（W >= H 直接映射；W < H 逆旋转 90°）
  const lx = p.W < p.H ? py : px;
  const ly = p.W < p.H ? -px : py;

  let inside = false;
  const ring = g.ring;
  for (let i = 0, j = ring.length - 1; i < ring.length; j = i++) {
    const [xi, yi] = ring[i];
    const [xj, yj] = ring[j];
    if ((yi > ly) !== (yj > ly) && lx < ((xj - xi) * (ly - yi)) / (yj - yi) + xi) inside = !inside;
  }

  let best2 = Infinity;
  let bx = 0;
  let by = 0;
  for (const a of g.arcs) {
    let dx = lx - a.ox;
    let dy = ly - a.oy;
    let qx;
    let qy;
    if (g.arcs.length === 1) {
      const len = Math.hypot(dx, dy) || 1;
      qx = a.ox + (a.rad * dx) / len;
      qy = a.oy + (a.rad * dy) / len;
    } else {
      let ang = Math.atan2(dy, dx);
      while (ang < a.a0) ang += Math.PI * 2;
      while (ang >= a.a0 + Math.PI * 2) ang -= Math.PI * 2;
      if (ang <= a.a1) {
        qx = a.ox + a.rad * Math.cos(ang);
        qy = a.oy + a.rad * Math.sin(ang);
      } else {
        const x0 = a.ox + a.rad * Math.cos(a.a0);
        const y0 = a.oy + a.rad * Math.sin(a.a0);
        const x1 = a.ox + a.rad * Math.cos(a.a1);
        const y1 = a.oy + a.rad * Math.sin(a.a1);
        const d0 = (lx - x0) * (lx - x0) + (ly - y0) * (ly - y0);
        const d1 = (lx - x1) * (lx - x1) + (ly - y1) * (ly - y1);
        if (d0 < d1) { qx = x0; qy = y0; } else { qx = x1; qy = y1; }
      }
    }
    dx = lx - qx;
    dy = ly - qy;
    const d2 = dx * dx + dy * dy;
    if (d2 < best2) { best2 = d2; bx = qx; by = qy; }
  }
  const dist = Math.sqrt(best2);
  const sgn = inside ? -1 : 1;
  let nx = dist > 1e-6 ? (sgn * (lx - bx)) / dist : 0;
  let ny = dist > 1e-6 ? (sgn * (ly - by)) / dist : -1;
  if (p.W < p.H) {
    const rx = -ny;
    ny = nx;
    nx = rx;
  }
  return [inside ? -dist : dist, nx, ny];
}
