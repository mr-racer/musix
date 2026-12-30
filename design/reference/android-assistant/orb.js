/* orb.js — the app's DotOrb (core/designsystem/motion/DotOrb.kt) in canvas: the same frames, presets, colours and the
   580 ms particle morph between states. Only the drawing is the browser's. */
const ORB_TINT = { Breathing: '#A99BFF', Working: '#A99BFF', Shaping: '#E7A8FF', Composing: '#6F95FF', Listening: '#C3A2FF', Weaving: '#FFB35C', Searching: '#3EC9D6', Connecting: '#5EE6C8', Solving: '#FF8FB8' };
const OrbEngine = (() => {
  const { PI, sin, cos, sqrt, floor, abs, max, min, acos, atan2, exp, hypot, round } = Math, TAU = 2 * PI, GOLD = PI * (3 - sqrt(5));
  const hashD = (a, b) => { const h = sin(a * 12.9898 + b * 78.233) * 43758.5453; return h - floor(h); };
  const vnoise = (x, y) => {
    const xi = floor(x), yi = floor(y); let fx = x - xi, fy = y - yi; fx = fx * fx * (3 - 2 * fx); fy = fy * fy * (3 - 2 * fy);
    const a = hashD(xi, yi), b = hashD(xi + 1, yi), c = hashD(xi, yi + 1), d = hashD(xi + 1, yi + 1);
    return a + (b - a) * fx + (c - a) * fy + (a - b - c + d) * fx * fy;
  };
  const fib = (i, n) => { const y = 1 - 2 * (i + .5) / n, r = sqrt(max(0, 1 - y * y)), a = i * GOLD; return [r * cos(a), y, r * sin(a)]; };
  const proj = (yaw, tilt, cx, cy, sc) => {
    const st = sin(tilt), ct = cos(tilt), sy = sin(yaw), cw = cos(yaw);
    return (x, y, z) => { const x1 = x * cw + z * sy, z1 = -x * sy + z * cw; return [cx + x1 * sc, cy - (y * ct - z1 * st) * sc, y * st + z1 * ct]; };
  };
  const DEF = { latRings: 17, lonDensity: 44, rings: 15, lanes: 5, segs: 88, orbitN: 12, ghostN: 40, nodeN: 30, strandN: 52, signals: 5, particles: 3, moveCount: 14, turns: 3, rBase: .6, rDepth: 1.7, rBoost: 1, rActive: .3, rDot: .021, ghostR: .9, ghostA: .5, partR: 1.2, partRDepth: 1.6, nodeR: 1.4, nodeRDepth: 1.8, thr: .72, lineW: .8, inkFar: .62, inkSpan: .54, rsPow: .6, rMin: .3, iconD: 1, scanMul: 1, dimBase: 1, spin: 1, faceOn: false, bandMul: 1, wobMul: 1, spread: 1 };
  const BASE = { Searching: {}, Working: {}, Solving: { latRings: 15, lonDensity: 40 }, Listening: { rings: 15, lonDensity: 40 }, Connecting: {}, Weaving: { ghostN: 150, rBase: 1.2, rDepth: 1.8 }, Composing: { ghostN: 150, rBase: 1.1 }, Breathing: { ghostN: 0, faceOn: true, rBase: 1.1 }, Shaping: { rMin: .25 } };
  const PRE = {
    Working: { 20: [3.9, .238, 2.4], 32: [2.907, .425, 1.685], 64: [1.885, 1, 1] }, Searching: { 20: [2.665, .105, 1.75], 32: [2.38, .184, 1.477], 64: [2.015, .42, 1.15] },
    Solving: { 20: [1.95, .088, 1.9], 32: [1.896, .154, 1.495], 64: [1.82, .35, 1.05] }, Listening: { 20: [3.998, .105, 1.6], 32: [4.151, .169, 1.323], 64: [4.388, .341, 1] },
    Connecting: { 20: [6.63, .25, 1.52], 32: [5.01, .494, 1.257], 64: [3.315, 1.35, .95] }, Weaving: { 20: [2.75, .1125, 1.36], 32: [2.223, .206, 1.201], 64: [1.625, .5, 1] },
    Composing: { 20: [3.12, .051, 1.073], 32: [2.778, .097, .977], 64: [2.34, .25, .85] }, Breathing: { 20: [3.78, .028, 1.622], 32: [3.552, .068, 1.31], 64: [3.24, .25, .956] },
    Shaping: { 20: [2.08, .53, 1.011], 32: [2.206, .594, .692], 64: [2.405, .702, .395] } };
  const counts = (o, s) => {
    const rt = sqrt(s), p = (v) => max(2, round(v * rt)), k = (v) => v === 0 ? 0 : max(1, round(v * s));
    return { ...o, latRings: p(o.latRings), lonDensity: p(o.lonDensity), rings: p(o.rings), lanes: p(o.lanes), segs: p(o.segs), orbitN: k(o.orbitN), ghostN: k(o.ghostN), nodeN: k(o.nodeN), strandN: k(o.strandN), signals: k(o.signals), iconD: max(.02, o.iconD * s) };
  };
  const radii = (o, s) => { const r = { ...o }; for (const k of ['rBase', 'rDepth', 'rActive', 'rDot', 'ghostR', 'partR', 'partRDepth', 'nodeR', 'nodeRDepth']) r[k] *= s; return r; };
  const extras = (st, o, b) => {
    const pick = (a) => a[b === 20 ? 0 : b === 32 ? 1 : 2];
    if (st === 'Searching') return { ...o, scanMul: pick([4.335, 4.23, 4.08]), dimBase: .45 };
    if (st === 'Composing') return { ...o, spin: 0, bandMul: pick([4.94, 4.49, 3.9]) };
    if (st === 'Breathing') return { ...o, spin: 0, bandMul: pick([3.968, 3.826, 3.627]), wobMul: pick([.565, .475, .368]) };
    if (st === 'Shaping') return { ...o, spread: 1.45 };
    return o;
  };
  function resolve(st, size, hero) {
    let o = { ...DEF, ...BASE[st] };
    if (hero && size >= 96) return { st, speed: PRE[st][64][0] * .52, o: extras(st, radii(counts(o, st === 'Connecting' ? 1 : .8), st === 'Shaping' ? .88 : 1.25), 64) };
    const b = size >= 44 ? 64 : size >= 26 ? 32 : 20, [sp, c, z] = PRE[st][b];
    if (c !== 1) o = counts(o, c); if (z !== 1) o = radii(o, z);
    return { st, speed: sp, o: extras(st, o, b) };
  }
  const rsOf = (s, o) => (s / 300) ** o.rsPow;
  // a dot: [x, y, z, r, white, a]
  const fin = (dots, lines, rMin) => { const d = dots.filter((p) => p[5] >= .02); for (const p of d) if (p[3] < rMin) p[3] = rMin; d.sort((a, b) => a[2] - b[2]); return { dots: d, lines: lines ? lines.filter((l) => l[5] >= .02) : [] }; };
  const F = {
    Working(s, t, o) {
      const c = s / 2, rad = c * .82, pt = proj(t * .12, .3, c, c, 1), rs = rsOf(s, o), D = [];
      for (let q = 0; q < o.orbitN; q++) {
        const h1 = hashD(q, 1.7), h2 = hashD(q, 5.2), h3 = hashD(q, 8.9), ro = rad * (.45 + .52 * h1), th = h1 * TAU, ph = acos(clamp(2 * h2 - 1, -1, 1));
        const nx = sin(ph) * cos(th), ny = cos(ph), nz = sin(ph) * sin(th); let ux = -ny, uy = nx; const ul = max(1e-6, hypot(ux, uy)); ux /= ul; uy /= ul;
        const vx = -nz * uy, vy = nz * ux, vz = nx * uy - ny * ux, sp = (.25 + .55 * h3) * (h3 > .5 ? 1 : -1);
        const at = (a) => { const ca = cos(a), sa = sin(a); return pt((ux * ca + vx * sa) * ro, (uy * ca + vy * sa) * ro, vz * sa * ro); };
        for (let k = 0; k < o.ghostN; k++) { const p = at(k / o.ghostN * TAU), d = (p[2] / ro + 1) / 2; D.push([p[0], p[1], p[2], o.ghostR * rs, .72, o.ghostA * (.4 + .6 * d)]); }
        for (let m = 0; m < o.particles; m++) { const p = at(t * sp + m / o.particles * TAU + h2 * 6), d = (p[2] / ro + 1) / 2; D.push([p[0], p[1], p[2], (o.partR + o.partRDepth * d) * rs, .3 - .22 * d, 1]); }
      }
      return fin(D, null, o.rMin);
    },
    Searching(s, t, o) {
      const c = s / 2, rad = c * .82, spin = .5, pt = proj(t * spin, .4 + .06 * sin(t * .35), c, c, rad), scan = t * (spin + (1.7 - spin) * o.scanMul), rs = rsOf(s, o), D = [];
      for (let i = 0; i <= o.latRings; i++) {
        const la = -PI / 2 + i / o.latRings * PI, cl = cos(la), sl = sin(la), n = max(1, round(abs(cl) * o.lonDensity));
        for (let j = 0; j < n; j++) { const lo = j / n * TAU, p = pt(cl * cos(lo), sl, cl * sin(lo)), z = p[2], d = (z + 1) / 2, x = lo + t * spin - scan, q = atan2(sin(x), cos(x)), b = exp(-(q * q) / .18) * max(0, z); D.push([p[0], p[1], z, (o.rBase + o.rDepth * d + o.rBoost * b) * rs, o.inkFar - o.inkSpan * d, o.dimBase + (1 - o.dimBase) * min(1, b)]); }
      }
      return fin(D, null, o.rMin);
    },
    Solving(s, t, o) {
      const c = s / 2, rad = c * .82, pt = proj(t * .55, .35 + .1 * sin(t * .9), c, c, rad), rs = rsOf(s, o), N = o.moveCount, D = [];
      const mv = Array.from({ length: N }, (_, i) => ({ ax: min(2, floor(hashD(i, 2.3) * 3)), lo: -1 + .5 * min(3, floor(hashD(i, 5.9) * 4)), an: (hashD(i, 7.7) < .5 ? 1 : -1) * PI / 2 }));
      const sd = .42, cyc = 2 * N * sd + 1.2, tc = ((t % cyc) + cyc) % cyc, am = new Array(N).fill(0); let act = -1;
      if (tc < 2 * N * sd) { const sl = floor(tc / sd), p = (tc - sl * sd) / sd, ep = 1 - (1 - min(1, p / .7)) ** 3; if (sl < N) { for (let i = 0; i < sl; i++) am[i] = 1; am[sl] = ep; act = sl; } else { const u = 2 * N - 1 - sl; for (let i = 0; i < u; i++) am[i] = 1; am[u] = 1 - ep; act = u; } }
      for (let i = 0; i <= o.latRings; i++) {
        const la = -PI / 2 + i / o.latRings * PI, cl = cos(la), sl = sin(la), n = max(1, round(abs(cl) * o.lonDensity));
        for (let j = 0; j < n; j++) {
          const lo = j / n * TAU, v = [cl * cos(lo), sl, cl * sin(lo)]; let ia = false;
          for (let m = 0; m < N; m++) { if (am[m] <= 0) continue; const q = mv[m], k = v[q.ax]; if (k < q.lo || k >= q.lo + .5) continue; if (m === act) ia = true; const a = q.an * am[m], ca = cos(a), sa = sin(a), [x, y, z] = v; if (q.ax === 0) { v[1] = y * ca - z * sa; v[2] = y * sa + z * ca; } else if (q.ax === 1) { v[0] = x * ca + z * sa; v[2] = -x * sa + z * ca; } else { v[0] = x * ca - y * sa; v[1] = x * sa + y * ca; } }
          const p = pt(...v), d = (p[2] + 1) / 2; D.push([p[0], p[1], p[2], (o.rBase + o.rDepth * d + (ia ? o.rActive : 0)) * rs, o.inkFar - o.inkSpan * d - (ia ? .14 : 0), 1]);
        }
      }
      return fin(D, null, o.rMin);
    },
    Listening(s, t, o) {
      const c = s / 2, rad = c * .874, pt = proj(t * .18, .38, c, c, 1), rs = rsOf(s, o), D = [];
      for (let i = 0; i <= o.rings; i++) {
        const la = -PI / 2 + i / o.rings * PI, cl = cos(la), sl = sin(la), w = .62 * sin(t * 2.1 - i * .52) + .38 * sin(t * 1.27 + i * .83), rr = rad * (.88 + .105 * w), n = max(1, round(abs(cl) * o.lonDensity)), cr = max(0, w);
        for (let j = 0; j < n; j++) { const lo = j / n * TAU, p = pt(cl * cos(lo) * rr, sl * rr, cl * sin(lo) * rr), d = (p[2] / rad + 1) / 2; D.push([p[0], p[1], p[2], (o.rBase + o.rDepth * d) * (1 + .4 * cr) * rs, .66 - .56 * d - .1 * cr, 1]); }
      }
      return fin(D, null, o.rMin);
    },
    Connecting(s, t, o) {
      const c = s / 2, rad = c * .8 * o.spread, pt = proj(t * .12, .32, c, c, rad), rs = rsOf(s, o), n = o.nodeN, D = [], L = [];
      const N = Array.from({ length: n }, (_, i) => { const d = fib(i, n), x = d[0] + .6 * (vnoise(i * .31 + 9, t * .24) - .5), y = d[1] + .6 * (vnoise(i * .53 + 27, t * .21) - .5), z = d[2] + .6 * (vnoise(i * .77 + 55, t * .27) - .5), l = max(1e-6, hypot(x, y, z)); return [x / l, y / l, z / l]; }), P = N.map((q) => pt(...q));
      for (let i = 0; i < n; i++) for (let j = i + 1; j < n; j++) { const di = hypot(N[i][0] - N[j][0], N[i][1] - N[j][1], N[i][2] - N[j][2]); if (di >= o.thr) continue; const d = ((P[i][2] + P[j][2]) / 2 + 1) / 2; L.push([P[i][0], P[i][1], P[j][0], P[j][1], .42, (1 - di / o.thr) * (.3 + .55 * d), max(.6, o.lineW * rs)]); }
      for (let i = 0; i < n; i++) { const d = (P[i][2] + 1) / 2; D.push([P[i][0], P[i][1], P[i][2], (o.nodeR + o.nodeRDepth * d) * (1 + .25 * sin(t * 1.4 + i * 2.7)) * rs, .55 - .45 * d, 1]); }
      for (let q = 0; q < o.signals; q++) { const u = t * .55 + q * 7.31, sg = floor(u), f = u - sg, a = min(n - 1, floor(hashD(sg, q * 3.1 + 1.7) * n)), b = min(n - 1, floor(hashD(sg, q * 5.7 + 4.2) * n)); if (a === b) continue; const x = lerp(N[a][0], N[b][0], f), y = lerp(N[a][1], N[b][1], f), z = lerp(N[a][2], N[b][2], f), l = max(1e-6, hypot(x, y, z)), p = pt(x / l, y / l, z / l), d = (p[2] + 1) / 2; D.push([p[0], p[1], p[2], (o.nodeR * 1.5 + o.nodeRDepth * d) * rs, .05, .5 + .5 * d]); }
      return fin(D, L, o.rMin);
    },
    Weaving(s, t, o) {
      const c = s / 2, rad = c * .76, pt = proj(t * .4, .3, c, c, 1), rs = rsOf(s, o), D = [];
      for (let i = 0; i < o.ghostN; i++) { const d = fib(i, o.ghostN), p = pt(d[0] * rad, d[1] * rad, d[2] * rad); D.push([p[0], p[1], p[2], .8 * rs, .78, .1 + .22 * (p[2] / rad + 1) / 2]); }
      for (let q = 0; q < 3; q++) { const ph = q / 3 * TAU; for (let i = 0; i < o.strandN; i++) { const f = i / o.strandN + t * .045, u = ((f - floor(f)) * 2 - 1) * .96, su = sqrt(max(0, 1 - u * u)), a = u * PI * o.turns + ph, we = 1 + .075 * sin(u * PI * o.turns * 2 + ph * 2 + t * .8), rr = su * rad * we, p = pt(cos(a) * rr, u * rad * we, sin(a) * rr), d = (p[2] / rad + 1) / 2; D.push([p[0], p[1], p[2], (o.rBase + o.rDepth * d) * rs, .55 - .45 * d, min(1, (1 - abs(u)) / .1) * (.45 + .55 * d)]); } }
      return fin(D, null, o.rMin);
    },
    Ribbon(s, t, o) {
      const c = s / 2, rad = c * .78, ct = .3, pt = proj(t * .1 * o.spin, ct, c, c, 1), rs = rsOf(s, o), lanes = max(1, round(o.lanes * o.bandMul)), D = [];
      for (let i = 0; i < o.ghostN; i++) { const d = fib(i, o.ghostN), p = pt(d[0] * rad, d[1] * rad, d[2] * rad); D.push([p[0], p[1], p[2], .8 * rs, .78, .1 + .22 * (p[2] / rad + 1) / 2]); }
      const ya = t * .24 * o.spin, ta = o.faceOn ? -ct : .55 + .3 * sin(t * .18) * o.spin, ux = cos(ya), uz = sin(ya), vx = -uz * sin(ta), vy = cos(ta), vz = ux * sin(ta), nx = -uz * vy, ny = uz * vx - ux * vz, nz = ux * vy, wa = .23 * o.wobMul, bR = o.faceOn ? rad / (1 + .85 * wa) : rad;
      for (let w = 0; w < lanes; w++) {
        const lo = (w - (lanes - 1) / 2) * .075, ed = abs(w - (lanes - 1) / 2) / max(1, (lanes - 1) / 2);
        for (let k = 0; k < o.segs; k++) { const a = k / o.segs * TAU, wb = (.16 * sin(a * 3 - t * 1.7 + w * .22) + .07 * sin(a * 5 + t * 1.1)) * o.wobMul, ra = o.faceOn ? 1 + wb : 1, of = o.faceOn ? lo : lo + wb, ca = cos(a), sa = sin(a), x = ux * ca + vx * sa + nx * of, y = vy * sa + ny * of, z = uz * ca + vz * sa + nz * of, l = sqrt(x * x + y * y + z * z), rr = bR * ra / l, p = pt(x * rr, y * rr, z * rr), d = (p[2] / rad + 1) / 2; D.push([p[0], p[1], p[2], (o.rBase + o.rDepth * d) * (1 - .25 * ed) * rs, .52 - .44 * d + .18 * ed, .4 + .6 * d]); }
      }
      return fin(D, null, o.rMin);
    },
    Shaping(s, t, o) {
      const poly = (V) => { const L = V.map((a, i) => { const b = V[(i + 1) % V.length]; return hypot(b[0] - a[0], b[1] - a[1]); }), tot = L.reduce((x, y) => x + y); return (f) => { let g = f * tot, i = 0; while (g > L[i] && i < V.length - 1) g -= L[i++]; const a = V[i], b = V[(i + 1) % V.length], q = min(1, g / L[i]); return [a[0] + (b[0] - a[0]) * q, a[1] + (b[1] - a[1]) * q]; }; };
      const S = F.shapes ||= [(f) => { const a = -PI / 2 + f * TAU; return [cos(a) * .24, sin(a) * .24]; }, poly([[0, -.26], [.24, .16], [-.24, .16]]), poly([[0, -.2], [.2, -.2], [.2, .2], [-.2, .2], [-.2, -.2]])];
      const seg = 2.3, cyc = seg * 3, tc = ((t % cyc) + cyc) % cyc, k = min(2, floor(tc / seg)), lc = tc - k * seg; let m = 0; if (lc > 1.4) { const x = (lc - 1.4) / .9; m = x * x * (3 - 2 * x); }
      const SM = 160, P = Array.from({ length: SM }, (_, i) => { const a = S[k](i / SM), b = S[(k + 1) % 3](i / SM); return [(a[0] + (b[0] - a[0]) * m) * o.spread, (a[1] + (b[1] - a[1]) * m) * o.spread]; });
      const L = P.map((a, i) => { const b = P[(i + 1) % SM]; return hypot(b[0] - a[0], b[1] - a[1]); }), tot = L.reduce((x, y) => x + y), n = max(6, round(34 * o.iconD)), re = o.rDot * 1.35 * o.spread, pu = 1 + .02 * sin(lc * 3.1), D = []; let sg = 0, acc = 0;
      for (let i = 0; i < n; i++) { const g = i / n * tot; while (acc + L[sg] < g && sg < SM - 1) acc += L[sg++]; const a = P[sg], b = P[(sg + 1) % SM], f = min(1, (g - acc) / L[sg]); D.push([s / 2 + (a[0] + (b[0] - a[0]) * f) * pu * s, s / 2 + (a[1] + (b[1] - a[1]) * f) * pu * s, 0, max(.35, re * s), .1, 1]); }
      return fin(D, null, o.rMin);
    },
  };
  F.Composing = F.Breathing = F.Ribbon;
  const frame = (r, s, sec) => F[r.st](s, sec * r.speed, r.o);
  const sort = (d, c) => d.map((p) => [min(15, floor((atan2(p[1] - c, p[0] - c) + PI) / TAU * 16)), (p[0] - c) ** 2 + (p[1] - c) ** 2, p]).sort((a, b) => a[0] - b[0] || a[1] - b[1]).map((x) => x[2]);
  function morph(A, la, to, p, c) {
    const B = sort(to.dots, c), nA = A.length, nB = B.length; if (!nA || !nB) return to;
    const n = max(nA, nB), sw = sin(p * PI) * .065, D = [], ai = (i) => nA === n ? i : round(i / max(1, n - 1) * (nA - 1)), bi = (i) => nB === n ? i : round(i / max(1, n - 1) * (nB - 1));
    for (let i = 0; i < n; i++) {
      const x = ai(i), y = bi(i), a = A[x], b = B[y], bud = nA < nB && i > 0 && x === ai(i - 1), ret = nB < nA && i > 0 && y === bi(i - 1), dx = b[0] - a[0], dy = b[1] - a[1], q = i & 1 ? -1 : 1; let r, al;
      if (bud) { const k = clamp((p - .12) / .88); r = b[3] * (.15 + .85 * k); al = b[5] * k * k; } else if (ret) { const k = clamp(1 - p / .88); r = a[3] * (.15 + .85 * k); al = a[5] * k * k; } else { r = lerp(a[3], b[3], p); al = lerp(a[5], b[5], p); }
      if (r > .05 && al > .008) D.push([a[0] + dx * p - dy * sw * q, a[1] + dy * p + dx * sw * q, lerp(a[2], b[2], p), r, lerp(a[4], b[4], p), al]);
    }
    D.sort((a, b) => a[2] - b[2]); const oa = (1 - p) ** 1.4, ia = p ** 1.4;
    return { dots: D, lines: [...la.map((l) => [...l.slice(0, 5), l[5] * oa, l[6]]), ...to.lines.map((l) => [...l.slice(0, 5), l[5] * ia, l[6]])] };
  }
  return { resolve, frame, sort, morph };
})();

const hexRgb = (h) => [1, 3, 5].map((i) => parseInt(h.slice(i, i + 2), 16));
const bez = (t) => { let a = 0, b = 1; for (let i = 0; i < 14; i++) { const m = (a + b) / 2, x = 3 * (1 - m) * (1 - m) * m * .28 + 3 * (1 - m) * m * m * .18 + m ** 3; x < t ? a = m : b = m; } const m = (a + b) / 2; return 3 * (1 - m) * m * m + m ** 3; };
/** new Orb(host, { state, size, hero }) puts a canvas into the host; it draws only while it is on screen */
class Orb {
  static all = new Set();
  constructor(host, { state = 'Breathing', size = 40, hero = false, tint = null } = {}) {
    Object.assign(this, { host, state, size, hero, clock: 1.7 + Math.random() * 3, m: 1, from: null, fl: [], on: false, speed: 1, rgb: hexRgb(tint || ORB_TINT[state]), rgbTo: null, tint });
    this.cv = document.createElement('canvas'); this.cv.className = 'orb-cv'; host.append(this.cv); this.fit(); this.step = this.step.bind(this); Orb.all.add(this);
    this.io = new IntersectionObserver((e) => { e[e.length - 1].isIntersecting ? this.start() : this.stop(); }); this.io.observe(this.cv);
  }
  fit() { const d = Math.min(3, Math.max(2, devicePixelRatio || 1)); this.d = d; this.cv.width = this.cv.height = Math.round(this.size * d); this.cv.style.width = this.cv.style.height = this.size + 'px'; this.res = OrbEngine.resolve(this.state, this.size, this.hero); }
  start() { if (this.dead) return; this.draw(); if (!this.on && !still()) { this.on = true; run(this.step); } }
  stop() { this.on = false; }
  kill() { this.dead = true; this.stop(); this.io.disconnect(); this.cv.remove(); Orb.all.delete(this); }
  set(state) {
    if (state === this.state) return; this.state = state; this.res = OrbEngine.resolve(state, this.size, this.hero); this.rgbTo = hexRgb(this.tint || ORB_TINT[state]);
    if (still() || !this.last) { this.rgb = this.rgbTo; this.from = null; this.draw(); return; }
    this.from = OrbEngine.sort(this.last.dots, this.size / 2); this.fl = this.last.lines; this.m = 0;
  }
  step(dt) { if (!this.on || this.dead) return false; this.clock += dt * this.speed; if (this.m < 1) { this.m = Math.min(1, this.m + dt / .58); if (this.m >= 1) this.from = null; } if (this.rgbTo) this.rgb = this.rgb.map((v, i) => v + (this.rgbTo[i] - v) * Math.min(1, dt * 7)); if (!this.hush) this.draw(); }
  draw() {
    let f = OrbEngine.frame(this.res, this.size, this.clock); if (this.from) f = OrbEngine.morph(this.from, this.fl, f, bez(this.m), this.size / 2); this.last = f;
    const g = this.cv.getContext('2d'), dark = phone.dataset.theme !== 'light', [R0, G0, B0] = this.rgb, A = dark ? [R0, G0, B0].map((v) => v + (255 - v) * .38) : [R0, G0, B0].map((v) => v * .62);
    const deep = !dark && !this.hero ? .55 : 1, col = (w, a) => { w = clamp(w) * deep; if (deep < 1) a = Math.min(1, a * 1.35); const q = dark ? A.map((v) => v * (1 - w)) : A.map((v) => v + (255 - v) * w); return `rgba(${q[0] | 0},${q[1] | 0},${q[2] | 0},${clamp(a).toFixed(3)})`; };
    g.setTransform(this.d, 0, 0, this.d, 0, 0); g.clearRect(0, 0, this.size, this.size);
    for (const l of f.lines) { g.strokeStyle = col(l[4], l[5]); g.lineWidth = l[6]; g.beginPath(); g.moveTo(l[0], l[1]); g.lineTo(l[2], l[3]); g.stroke(); }
    for (const p of f.dots) { g.fillStyle = col(p[4], p[5]); g.beginPath(); g.arc(p[0], p[1], p[3], 0, 6.2832); g.fill(); }
  }
}
