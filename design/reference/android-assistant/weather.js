/* weather.js — rain and snow as bodies, one engine for the phone and the web's home. The page only tells it where the bar, the orb
   and the finger are. Units: px and seconds. One rule above all: nothing appears or disappears in sight. A flake leaves by lying
   down on the bar, by leaving the screen, or by thinning out in the warm zone under the bar.
   Rain   breaks on the bar: the crown flies along the surface's normal, falls, bounces once more; the rest gathers in beads that
          run to the round ends and drip.
   Snow   falls in one shared wind. It lies on the bar as a height field (1 px cells) that cannot be steeper than the angle of
          repose, so on the round ends it thins out and slides off. The deeper it is, the faster it packs: it cannot outgrow `deep`.
   Loose  snow that left the bar keeps the speed it had, is braked by the air down to its falling speed, and may land again.
   Finger pushes snow along like a small plough, throws what will not stay ahead of it, and drags the air with the falling flakes. */
const G_BIT = 620, REPOSE = .73;
class Weather {
  constructor(cv, cap) { Object.assign(this, { cv, cap, kind: 'none', W: 412, H: 480, d: 2, light: false, t: 0, on: 1, deep: 9, fall: [], bits: [], rings: [], beads: [], drips: [], puffs: [], h: null, bar: null, orb: null, by: null, bv: 0, f: null, pushed: 0, bank: 0 }); this.art = this.flakes(); }
  size(W, H, d) { if (this.W === W && this.H === H && this.d === d && this.cv.width === W * d) return; this.W = W; this.H = H; this.d = d; this.cv.width = W * d; this.cv.height = H * d; this.cv.style.width = W + 'px'; this.cv.style.height = H + 'px'; }
  set(kind) { this.kind = kind; }
  noise(x) { const i = Math.floor(x), f = x - i, h = (n) => { const s = Math.sin(n * 127.1 + 11.7) * 43758.5453; return (s - Math.floor(s)) * 2 - 1; }; return h(i) + (h(i + 1) - h(i)) * f * f * (3 - 2 * f); }
  /* the bare top of the bar at x, with the normal; null beside it */
  top(x) { const b = this.bar; if (!b || x <= b.x || x >= b.x + b.w) return null; const r = b.h / 2, c = x < b.x + r ? b.x + r : x > b.x + b.w - r ? b.x + b.w - r : null; if (c == null) return { y: b.y, nx: 0, ny: -1 }; const k = (x - c) / r, q = Math.sqrt(1 - k * k); return { y: b.y + r - q * r, nx: k, ny: -q }; }
  snowAt(x) { return this.h && this.bar ? this.h[clamp(Math.floor(x - this.bar.x), 0, this.n - 1)] : 0; }
  flakes() { return [0, 1, 2].map((v) => { const c = document.createElement('canvas'); c.width = c.height = 48; const g = c.getContext('2d'); g.translate(24, 24); g.strokeStyle = '#fff'; g.lineCap = 'round'; for (let a = 0; a < 6; a++) { g.save(); g.rotate(a * Math.PI / 3); g.lineWidth = 3; g.beginPath(); g.moveTo(0, 0); g.lineTo(0, -21); g.stroke(); g.lineWidth = 2.2; for (const [y, l] of [[[-9, 6], [-15, 4.5]], [[-12, 7]], [[-7, 4], [-12, 5.5], [-17, 3.5]]][v]) { g.beginPath(); g.moveTo(-l * .86, y - l * .5); g.lineTo(0, y); g.lineTo(l * .86, y - l * .5); g.stroke(); } g.restore(); } return c; }); }
  born(rain, first) {
    const z = Math.random(), W = this.W, y = first ? Math.random() * (this.bar ? this.bar.y : 300) : -14 - Math.random() * (rain ? 260 : 60);
    return rain ? { rain, x: -40 + Math.random() * (W + 50), y, z, v: 520 + 420 * z, l: 9 + 13 * z } : { rain, x: -30 + Math.random() * (W + 60), y, z, vx: 0, vy: 30 + 30 * z, r: .75 + 1.75 * z * z, ph: Math.random() * 9, fl: 1 + Math.random() * 1.6, a: Math.random() * 6, sp: (Math.random() - .5) * 1.4, k: Math.random() * 3 | 0, in: first ? 0 : 1 };
  }
  splash(x, s, z) {
    this.rings.push({ x, y: s.y, nx: s.nx, ny: s.ny, t: 0, z }); const n = 2 + (Math.random() * 2.4 | 0) + (z > .8 ? 1 : 0), at = Math.atan2(s.ny, s.nx);
    for (let i = 0; i < n; i++) { const a = at + (Math.random() < .5 ? -1 : 1) * (.3 + Math.random() * .85), v = (70 + Math.random() * 120) * (.6 + .6 * z); this.bits.push({ x, y: s.y - .8, vx: Math.cos(a) * v, vy: Math.sin(a) * v, r: .5 + Math.random() * .75, n: 0 }); }
    if (Math.random() < .34) this.bead(x, .15 + Math.random() * z * 1.5);
  }
  bead(x, m) { const b = this.bar; if (!b) return; const u = x - b.x; for (const q of this.beads) if (Math.abs(q.u - u) < 5 + Math.sqrt(q.m) * 2.6) { q.m += m; return; } if (this.beads.length > 20) return; this.beads.push({ u, m, v: 0, on: false }); }
  /* ---- the lying snow ---- */
  field(n) {
    const r = this.bar.h / 2; this.n = n; this.h = new Float32Array(n); this.base = new Float32Array(n); this.gr = new Float32Array(n);
    for (let i = 0; i < n; i++) { const x = i + .5, c = x < r ? r - x : x > n - r ? x - (n - r) : 0; this.base[i] = r - Math.sqrt(Math.max(0, r * r - c * c)); this.gr[i] = this.noise(i * .37) * .5 + this.noise(i * 1.3 + 40) * .5; if (this.kind === 'snow' && this.base[i] < 5) this.h[i] = Math.max(0, 2.6 + this.noise(i * .031 + 7) * 1.5) * (1 - this.base[i] / 5); }
  }
  lay(u, m, r) { const w = Math.ceil(r * 2 + 2); let s = 0; const k = []; for (let j = -w; j <= w; j++) { const q = Math.exp(-(j * j) / (w * w * .34)); k.push(q); s += q; } for (let j = -w; j <= w; j++) { const i = clamp(Math.round(u) + j, 0, this.n - 1); this.h[i] += m * k[j + w] / s; } }
  loose(x, y, vx, vy, m) { const r = clamp(Math.sqrt(m / 3.1), .6, 2); this.bits.push({ x, y, vx, vy, r, m, snow: 1, a: Math.random() * 6, sp: (Math.random() - .5) * 8 }); }
  settle(dt) {
    const h = this.h, b = this.base, n = this.n, D = this.deep, cold = this.kind === 'snow'; let L = 0, R = 0;
    for (let p = 0; p < 4; p++) for (let q = 0; q < n - 1; q++) { const i = p & 1 ? n - 2 - q : q, d = (h[i] - b[i]) - (h[i + 1] - b[i + 1]); if (d > REPOSE) { const m = Math.min(h[i], (d - REPOSE) * .5); h[i] -= m; h[i + 1] += m; } else if (d < -REPOSE) { const m = Math.min(h[i + 1], (-d - REPOSE) * .5); h[i + 1] -= m; h[i] += m; } }
    for (let i = 0; i < 3; i++) { L += h[i]; R += h[n - 1 - i]; h[i] = h[n - 1 - i] = 0; }
    for (let i = 0; i < n; i++) { const x = h[i]; if (x <= 0) continue; const q = x / D; h[i] = Math.max(0, x - ((cold ? .012 * x + .42 * q * q * q : .5 * x + .35) + Math.max(0, x - D) * 1.6) * dt); }
    this.offL = (this.offL || 0) + L; this.offR = (this.offR || 0) + R; const B = this.bar, r = B.h / 2;
    for (const [k, x, s] of [['offL', B.x + 2, -1], ['offR', B.x + B.w - 2, 1]]) { let c = 0; while (this[k] > 3.4 && c++ < 4) { this[k] -= 3.4; this.loose(x + s * Math.random() * 1.5, B.y + r * (.5 + Math.random() * .3), s * (6 + Math.random() * 12) , 14 + Math.random() * 20, 3.4); } }
  }
  /* the bar was pulled from under the snow: a part of it stays in the air with the speed it had */
  leap(v0, dv) { const part = clamp((dv - 60) / 700) * .5; for (let i = 10; i < this.n - 10; i += 2) { const h = this.h[i]; if (h < .9 || Math.random() > part) continue; const m = h * (.35 + Math.random() * .4); this.h[i] -= m; this.h[i + 1] = Math.max(0, this.h[i + 1] - m * .5); if (this.bits.length < 420) this.loose(this.bar.x + i, this.bar.y - h, (Math.random() - .5) * 40, clamp(v0, -520, 420) * (.25 + Math.random() * .75) + (Math.random() - .7) * 60, m * 1.5); } }
  /* ---- the finger: position in px, kept between frames; down/move/up come from the page ---- */
  touch(x, y, down) { if (!down) { this.f = null; return; } const t = performance.now(); if (!this.f) this.f = { x, y, px: x, py: y, vx: 0, vy: 0, t, fresh: true }; else { const f = this.f, dt = Math.max(4, t - f.t) / 1000, k = .6; f.vx += ((x - f.x) / dt - f.vx) * k; f.vy += ((y - f.y) / dt - f.vy) * k; f.x = x; f.y = y; f.t = t; } }
  poke(x) { if (!this.h || !this.bar) return; const c = x - this.bar.x, R = 19; let n = 0; for (let i = Math.max(4, Math.ceil(c - R)); i < Math.min(this.n - 4, c + R); i++) { const k = (i - c) / R, q = 1 - k * k, m = this.h[i] * q * .85; if (m < .1) continue; this.h[i] -= m; this.bank += m; if (this.bank > 2.4) { const w = this.bank; this.bank = 0; n++; this.loose(this.bar.x + i, this.bar.y - this.h[i] - 1, k * (70 + Math.random() * 60) + (Math.random() - .5) * 24, -(70 + 110 * q) * (.6 + Math.random() * .6), w); } } this.pushed = n; }
  brush(dt) {
    const f = this.f, b = this.bar; if (!f) return; if (performance.now() - f.t > 60) { f.vx *= .6; f.vy *= .6; } const sp = Math.hypot(f.vx, f.vy);
    if (sp > 90) { const last = this.puffs[this.puffs.length - 1]; if (!last || Math.hypot(last.x - f.x, last.y - f.y) > 16) { this.puffs.push({ x: f.x, y: f.y, vx: clamp(f.vx, -1100, 1100) * .34, vy: clamp(f.vy, -1100, 1100) * .24, t: 0 }); if (this.puffs.length > 26) this.puffs.shift(); } }
    if (!b || !this.h) { f.px = f.x; f.py = f.y; return; }
    const R = 23, steps = Math.min(40, Math.ceil(Math.abs(f.x - f.px) / 6) || 1), dir = Math.sign(f.vx) || 1, fast = clamp(Math.abs(f.vx) / 900); let moved = 0;
    if (Math.abs(f.x - f.px) > .4) for (let s = 1; s <= steps; s++) {
      const x = lerp(f.px, f.x, s / steps), y = lerp(f.py, f.y, s / steps), c = x - b.x;
      for (let i = Math.max(3, Math.ceil(c - R)); i < Math.min(this.n - 3, c + R); i++) {
        const h = this.h[i]; if (h < .15) continue; const dx = i - c, reach = Math.sqrt(R * R - dx * dx), surf = b.y + this.base[i] - h; if (y + reach < surf || y - reach > surf + h + 10) continue;
        const cut = Math.min(h, y + reach - surf) * .5; if (cut <= .02) continue; this.h[i] -= cut; moved += cut;
        const keep = cut * (.62 - .42 * fast), to = Math.round(i + dir * (R * .55 + Math.random() * 7)); if (to > 3 && to < this.n - 4 && this.h[to] < this.deep * 1.7) this.h[to] += keep; else this.bank += keep; this.bank += cut - keep;
        if (this.bank > 2.2 && this.bits.length < 420) { const m = this.bank; this.bank = 0; this.loose(b.x + i + dir * 4, surf - 1, clamp(f.vx, -900, 900) * (.35 + Math.random() * .4) + (Math.random() - .5) * 40, -(24 + Math.abs(f.vx) * .14) * (.4 + Math.random()) + clamp(f.vy, -500, 200) * .3, m); }
      }
      for (const q of this.beads) if (Math.abs(q.u - c) < R && Math.abs(y - b.y) < R + 8) { q.v += (clamp(f.vx, -700, 700) - q.v) * .4; q.on = true; }
    }
    this.pushed = moved; f.px = f.x; f.py = f.y;
  }
  /* what the air does at a point: the shared wind and what the finger stirred up */
  air(x, y) { let vx = 15 * this.noise(y * .006 + this.t * .16) + 11 * this.noise(x * .009 - this.t * .23 + 50), vy = 0; for (const p of this.puffs) { const dx = x - p.x, dy = y - p.y, r = 34 + p.t * 60, q = (dx * dx + dy * dy) / (r * r); if (q < 4) { const k = Math.exp(-q * 1.3) * (1 - p.t / .9); vx += (p.vx - dy * p.vx * .004) * k; vy += (p.vy + dx * p.vx * .004) * k; } } return [vx, vy]; }
  step(dt) {
    this.t += dt; const { fall, bits, bar: b, orb: o, W } = this, T = this.t, snowing = this.kind === 'snow', raining = this.kind === 'rain';
    if (b && (!this.h || this.n !== Math.round(b.w))) this.field(Math.round(b.w));
    const need = this.on > .02 ? raining ? Math.round(W * .27) : snowing ? Math.round(W * .27) : 0 : 0, mine = fall.reduce((a, p) => a + (p.rain === raining && need ? 1 : 0), 0);
    // it starts or comes back from full transparency already falling everywhere, never as a front from the top
    if (!need) this.lit = false; else if (!this.lit) { this.lit = true; for (let i = mine; i < need; i++) fall.push(this.born(raining, true)); } else if (mine < need) { this.owe = (this.owe || 0) + need / 5 * dt; for (; this.owe >= 1; this.owe--) fall.push(this.born(raining)); }
    if (b) { if (this.by == null) this.bv = 0; else { const v = (b.y - this.by) / dt, dv = v - this.bv; if (dv > 90 && this.h) this.leap(this.bv, dv); this.bv = v; } this.by = b.y; }
    for (let i = this.puffs.length - 1; i >= 0; i--) if ((this.puffs[i].t += dt) > .9) this.puffs.splice(i, 1);
    this.brush(dt);
    const wind = 62 + 34 * this.noise(T * .22), low = b ? b.y + b.h : 330, floor = this.H + 30, keep = (p) => (p.rain ? raining : snowing) && need && fall.length <= need;
    for (let i = fall.length - 1; i >= 0; i--) {
      const p = fall[i]; let gone = false;
      if (p.rain) {
        const y0 = p.y; p.y += p.v * dt; p.x += wind * (.5 + .6 * p.z) * dt;
        if (o && p.z > .55 && y0 < o.y) { const dx = p.x - o.x; if (Math.abs(dx) < o.r) { const ys = o.y - Math.sqrt(o.r * o.r - dx * dx); if (y0 < ys && p.y >= ys) { if (Math.random() < .6) this.splash(p.x, { y: ys, nx: dx / o.r, ny: (ys - o.y) / o.r }, p.z * .6); gone = true; } } }
        if (!gone && b && p.z > .34) { const s = this.top(p.x); if (s && y0 <= s.y + 2 && p.y >= s.y) { if (this.snowAt(p.x) > .6) { this.h[clamp(Math.floor(p.x - b.x), 0, this.n - 1)] *= .4; } else this.splash(p.x, s, p.z); gone = true; } }
      } else {
        const [wx, wy] = this.air(p.x, p.y), k = 2.6 + (this.puffs.length ? 3 : 0); let ax = wx * (.5 + .7 * p.z) + Math.cos(p.ph + T * p.fl) * (12 - 5 * p.z), ay = wy + 23 + 41 * p.z + Math.sin(p.ph * 2 + T * p.fl * 1.7) * 6;
        if (o) { const dx = p.x - o.x, dy = p.y - o.y, q = Math.hypot(dx, dy) || 1, r = o.r * 1.32; if (q < r) { const j = (1 - q / r) * 95; ax += dx / q * j; ay += dy / q * j * .45; } }
        p.vx += (ax - p.vx) * Math.min(1, dt * k); p.vy += (ay - p.vy) * Math.min(1, dt * k); p.x += p.vx * dt; p.y += p.vy * dt; p.a += p.sp * dt;
        if (b && p.z > .3 && p.vy > 0) { const s = this.top(p.x); if (s) { const ys = s.y - this.snowAt(p.x); if (p.y >= ys && p.y < s.y + 9 && s.ny < -.5) { this.lay(p.x - b.x, 3 * p.r * p.r, p.r); gone = true; } } }
      }
      if (p.y > floor || p.x > W + 70 || p.x < -70 || p.y < -400) gone = true;
      if (gone) { if (keep(p)) fall[i] = this.born(p.rain); else fall.splice(i, 1); }
    }
    for (let i = bits.length - 1; i >= 0; i--) {
      const q = bits[i], y0 = q.y;
      if (q.snow) { // the air brakes it to its falling speed: 46–78 px/s
        const [wx, wy] = this.air(q.x, q.y), vt = 38 + 20 * q.r, k = 2.3 / (.55 + q.r * .5); q.vx += (wx * .8 - q.vx) * Math.min(1, k * dt); q.vy += (q.vy < vt ? G_BIT * .55 * (1 - q.vy / vt) * (q.vy < 0 ? .7 : 1) : (vt - q.vy) * k * 1.6) * dt + wy * dt * 1.4; q.a += q.sp * dt; q.x += q.vx * dt; q.y += q.vy * dt;
        if (b && q.vy > 0) { const s = this.top(q.x); if (s && s.ny < -.45) { const ys = s.y - this.snowAt(q.x); if (y0 <= ys + Math.max(3, -this.bv * dt + 3) && q.y >= ys) { this.lay(q.x - b.x, q.m, q.r); bits.splice(i, 1); continue; } } }
        if (q.y > low) { q.r -= dt * 1.1 * clamp((q.y - low) / 60); if (q.r <= .12) { bits.splice(i, 1); continue; } }
      } else {
        q.vy += 820 * dt; q.x += q.vx * dt; q.y += q.vy * dt;
        if (b && q.vy > 0) { const s = this.top(q.x); if (s && y0 <= s.y + 1.5 && q.y >= s.y) { const vn = q.vx * s.nx + q.vy * s.ny; if (q.n++ < 1 && -vn > 46) { q.vx = (q.vx - 1.34 * vn * s.nx) * .7; q.vy = q.vy - 1.34 * vn * s.ny; q.y = s.y - .5; } else { this.bead(q.x, q.r * .7); bits.splice(i, 1); continue; } } }
      }
      if (q.y > floor || q.x < -60 || q.x > W + 60) bits.splice(i, 1);
    }
    for (let i = this.rings.length - 1; i >= 0; i--) if ((this.rings[i].t += dt) > .19) this.rings.splice(i, 1);
    if (b) { const r = b.h / 2, n = b.w; for (let i = this.beads.length - 1; i >= 0; i--) { const q = this.beads[i]; q.m -= (raining ? .03 : .5) * dt; if (q.m <= .05) { this.beads.splice(i, 1); continue; } const k = q.u < r ? -(r - q.u) / r : q.u > n - r ? (q.u - n + r) / r : 0; let a = k * 760; if (!k) { if (q.m > 6.5) q.on = true; a = q.on ? (q.u > n / 2 ? 1 : -1) * 60 : 0; } else if (Math.abs(k) < .12 && q.m < 5) a = 0; q.v += (a - q.v * 7) * dt; q.u += q.v * dt; if (q.u < 1.4 || q.u > n - 1.4) { this.drips.push({ x: b.x + clamp(q.u, 0, n), y: b.y + r, v: 24, r: Math.min(2.3, .8 + Math.sqrt(q.m) * .36) }); this.beads.splice(i, 1); continue; } for (let j = 0; j < i; j++) { const w = this.beads[j]; if (Math.abs(w.u - q.u) < (Math.sqrt(w.m) + Math.sqrt(q.m)) * .9) { w.m += q.m; w.v = (w.v + q.v) / 2; w.on ||= q.on; this.beads.splice(i, 1); break; } } } this.settle(dt); }
    for (let i = this.drips.length - 1; i >= 0; i--) { const q = this.drips[i]; q.v += 1500 * dt; q.y += q.v * dt; if (q.y > floor) this.drips.splice(i, 1); }
  }
  get calm() { return !this.fall.length && !this.bits.length && !this.drips.length && !this.rings.length && !this.f && !this.puffs.length; }
  draw() {
    const g = this.cv.getContext('2d'), { bar: b, light, d, W } = this, ink = light ? '58,78,128' : '214,228,255'; g.setTransform(d, 0, 0, d, 0, 0); g.clearRect(0, 0, W, this.H); const low = b ? Math.max(b.y + b.h, 120) : 320, fade = (y) => y < low ? 1 : clamp(1 - (y - low) / 90); g.lineCap = 'round';
    for (const p of this.fall) {
      const f = this.on * fade(p.y); if (f <= 0) continue;
      if (p.rain) { const a = (.13 + .44 * p.z * p.z) * f, k = 62 * (.5 + .6 * p.z) / p.v, x1 = p.x - k * p.l, y1 = p.y - p.l; g.lineWidth = .7 + .65 * p.z; g.strokeStyle = `rgba(${ink},${(a * .45).toFixed(3)})`; g.beginPath(); g.moveTo(x1, y1); g.lineTo(p.x, p.y); g.stroke(); g.strokeStyle = `rgba(${ink},${a.toFixed(3)})`; g.beginPath(); g.moveTo(p.x - k * p.l * .4, p.y - p.l * .4); g.lineTo(p.x, p.y); g.stroke(); continue; }
      const a = (.34 + .62 * p.z) * f;
      if (p.z > .84) { const s = p.r * 3.3; g.globalAlpha = a; g.save(); g.translate(p.x, p.y); g.rotate(p.a); if (light) { g.shadowColor = 'rgba(70,88,140,.55)'; g.shadowBlur = 2 * d; } g.drawImage(this.art[p.k], -s / 2, -s / 2, s, s); g.restore(); g.globalAlpha = 1; } else this.dot(g, p.x, p.y, p.r, a);
    }
    for (const q of this.bits) { const f = fade(q.y); if (f <= 0) continue; if (q.snow) this.dot(g, q.x, q.y, q.r, .96 * f); else { g.fillStyle = `rgba(${ink},${(.85 * f).toFixed(3)})`; g.beginPath(); g.arc(q.x, q.y, q.r, 0, 6.2832); g.fill(); } }
    for (const q of this.drips) { g.strokeStyle = `rgba(${ink},${(.75 * fade(q.y)).toFixed(3)})`; g.lineWidth = q.r * 1.5; g.beginPath(); g.moveTo(q.x, q.y - Math.min(9, q.v * .012)); g.lineTo(q.x, q.y); g.stroke(); }
    for (const q of this.rings) { const w = 1.5 + q.t * 62 * (.5 + q.z * .6); g.strokeStyle = `rgba(${ink},${(.6 * (1 - q.t / .19)).toFixed(3)})`; g.lineWidth = .8; g.beginPath(); g.moveTo(q.x + q.ny * w, q.y - q.nx * w); g.lineTo(q.x - q.ny * w, q.y + q.nx * w); g.stroke(); }
    this.drawCap();
  }
  // snow is white in both themes; in the light one a soft shade around it keeps it visible
  dot(g, x, y, r, a) { if (this.light) { g.fillStyle = `rgba(74,92,146,${(a * .28).toFixed(3)})`; g.beginPath(); g.arc(x + .3, y + .6, r + .75, 0, 6.2832); g.fill(); } g.fillStyle = `rgba(255,255,255,${a.toFixed(3)})`; g.beginPath(); g.arc(x, y, r, 0, 6.2832); g.fill(); }
  /* what lies on the bar is drawn on the bar's own canvas: it cannot come off it while the page scrolls */
  drawCap() {
    const c = this.cap, b = this.bar; if (!b || !this.h) return; const d = this.d, U = 34, m = 6, w = this.n + m * 2, H = U + b.h / 2 + 6; if (c.width !== Math.round(w * d) || c.height !== Math.round(H * d)) { c.width = Math.round(w * d); c.height = Math.round(H * d); c.style.width = w + 'px'; c.style.height = H + 'px'; }
    const g = c.getContext('2d'), h = this.h, B = this.base, n = this.n, light = this.light; g.setTransform(d, 0, 0, d, 0, 0); g.clearRect(0, 0, w, H); g.translate(m, U);
    // the outline is smoothed over three cells and grained by the depth, so a thin layer has no torn edge
    const y = (i) => { const q = (h[Math.max(0, i - 1)] + h[i] * 2 + h[Math.min(n - 1, i + 1)]) / 4; return B[i] - q - this.gr[i] * Math.min(1, q / 5) * .9; }; let top = 0; for (let i = 0; i < n; i++) if (h[i] > top) top = h[i];
    if (top > .05) {
      g.beginPath(); g.moveTo(0, B[0]); for (let i = 0; i < n; i++) g.lineTo(i + .5, y(i)); for (let i = n - 1; i >= 0; i--) g.lineTo(i + .5, B[i] + Math.min(.7, h[i])); g.closePath();
      const G = g.createLinearGradient(0, -Math.max(4, top), 0, 5); G.addColorStop(0, '#fff'); G.addColorStop(1, light ? '#dfe6f6' : '#c3cfe8'); if (light) { g.save(); g.shadowColor = 'rgba(66,84,140,.5)'; g.shadowBlur = 3 * d; g.shadowOffsetY = .5 * d; g.fillStyle = G; g.fill(); g.restore(); } g.fillStyle = G; g.fill();
      g.fillStyle = '#fff'; for (let i = 2; i < n - 2; i += 3) if (h[i] > 1.4 && this.gr[i] > .12) { g.beginPath(); g.arc(i + .5, y(i) - .2, .5 + this.gr[i] * .5, 0, 6.2832); g.fill(); }
    }
    const r = b.h / 2, ink = light ? '70,92,146' : '222,234,255';
    for (const q of this.beads) { const k = q.u < r ? (q.u - r) / r : q.u > n - r ? (q.u - n + r) / r : 0, s = Math.min(4.6, Math.min(1, q.m * 3) + Math.sqrt(q.m) * .92), Y = r - Math.sqrt(Math.max(0, 1 - k * k)) * r; g.save(); g.translate(q.u, Y); g.rotate(Math.asin(clamp(k, -1, 1))); g.fillStyle = `rgba(${ink},.26)`; g.beginPath(); g.ellipse(0, .4, s * 1.15, s * .7, 0, Math.PI, 0); g.fill(); g.strokeStyle = `rgba(${ink},.6)`; g.lineWidth = .5; g.stroke(); g.fillStyle = 'rgba(255,255,255,.95)'; g.beginPath(); g.arc(-s * .3, -s * .42, Math.max(.4, s * .15), 0, 6.2832); g.fill(); g.restore(); }
  }
}
