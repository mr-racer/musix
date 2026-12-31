/** Rain and snow as bodies: the engine of the approved assistant mock
 *  (design/reference/android-assistant/weather.js; the phone's twin is WeatherEngine.kt), here
 *  with several surfaces instead of one bar. No DOM: the page says where things stand
 *  (`place`), `step` moves the weather, `ui/Weather.tsx` draws what it finds. Pixels, seconds.
 *
 *  One rule above all, the owner's: nothing appears or disappears in sight. A flake leaves by
 *  lying down or by leaving the screen.
 *  - Rain breaks on a surface: the crown flies along the normal, falls, bounces once more; the
 *    rest gathers in beads that run to the round ends and drip.
 *  - Snow falls in one shared wind and lies as a height field (1 px cells) no steeper than the
 *    angle of repose, so on round corners it thins out and slides off. The deeper it is, the
 *    faster it packs: it cannot outgrow the surface's `deep`.
 *  - Loose snow keeps the speed it had, is braked by the air and may land again.
 *  - The pointer pushes snow like a small plough, throws what will not stay ahead of it, and
 *    drags the air with the falling flakes. */

export type Falling = "none" | "rain" | "snow";
export type Ball = { x: number; y: number; r: number };
/** A thing the weather lands on: its box, the radius of its top corners, how deep snow may lie. */
export type Place = { id: string; x: number; y: number; w: number; r: number; deep: number };

export type Fall = { rain: boolean; x: number; y: number; z: number; v: number; l: number; r: number; vx: number; vy: number; ph: number; fl: number; a: number; sp: number; k: number };
export type Bit = { x: number; y: number; vx: number; vy: number; r: number; m: number; snow: boolean; n: number };
type Ring = { x: number; y: number; nx: number; ny: number; z: number; t: number };
type Bead = { u: number; m: number; v: number; on: boolean };
type Drip = { x: number; y: number; v: number; r: number };
type Puff = { x: number; y: number; vx: number; vy: number; t: number };
type Finger = { x: number; y: number; px: number; py: number; vx: number; vy: number; at: number };
type Top = { y: number; nx: number; ny: number };

const REPOSE = 0.73;
const BITS_MAX = 420;
export const RING_S = 0.19;
const clamp = (v: number, a = 0, b = 1) => (v < a ? a : v > b ? b : v);

function noise(x: number): number {
  const i = Math.floor(x), f = x - i;
  const h = (n: number) => { const s = Math.sin(n * 127.1 + 11.7) * 43758.5453; return (s - Math.floor(s)) * 2 - 1; };
  const a = h(i);
  return a + (h(i + 1) - a) * f * f * (3 - 2 * f);
}

/** One surface and what lies on it. */
export class Surface {
  x = 0; y = 0; w = 0; r = 0; deep = 9;
  /** a cell a pixel: the snow's depth, the bare top under it, its grain */
  depth = new Float32Array(0); ground = new Float32Array(0); grain = new Float32Array(0);
  beads: Bead[] = [];
  /** the surface's own vertical speed, px/s */
  v = 0;
  /** moved snow not yet thrown; snow slid off the two ends */
  bank = 0; offL = 0; offR = 0;
  private lastY: number | null = null; private since = 0;
  constructor(readonly id: string) {}

  get n() { return this.depth.length; }

  /** Takes the new place; on a new width the lying snow is carried over, not grown anew. */
  put(p: Place, snowing: boolean): void {
    const first = !this.n;
    this.x = p.x; this.y = p.y; this.w = p.w; this.r = p.r; this.deep = p.deep;
    const n = Math.max(12, Math.round(p.w));
    if (n === this.n) return;
    const old = this.depth, r = p.r;
    this.depth = new Float32Array(n); this.ground = new Float32Array(n); this.grain = new Float32Array(n);
    for (let i = 0; i < n; i++) {
      const x = i + 0.5, c = x < r ? r - x : x > n - r ? x - (n - r) : 0;
      const g = (this.ground[i] = r - Math.sqrt(Math.max(0, r * r - c * c)));
      this.grain[i] = noise(i * 0.09) * 0.6 + noise(i * 0.31 + 40) * 0.4;
      // the page opens with a little snow already lying
      if (first) { if (snowing && g < 5) this.depth[i] = Math.max(0, 2.6 + noise(i * 0.031 + 7) * 1.5) * (1 - g / 5); }
      else this.depth[i] = old[Math.min(old.length - 1, Math.floor((i / n) * old.length))]!;
    }
    for (const b of this.beads) b.u = clamp(b.u, 2, n - 2);
  }

  /** The change of speed since the last step; a jump of the layout is not a movement. The page
   *  may look at a standing surface only now and then: a move is spread over that time. */
  moved(dt: number): { from: number; dv: number } {
    const dy = this.lastY === null ? 0 : this.y - this.lastY, from = this.v;
    this.lastY = this.y;
    this.since = Math.min(0.07, this.since + dt);
    this.v = Math.abs(dy) > 60 ? 0 : dy / this.since;
    if (dy) this.since = 0;
    return { from, dv: Math.abs(dy) > 60 ? 0 : this.v - from };
  }

  /** The bare top at x with its normal; null beside the surface. */
  top(x: number): Top | null {
    if (x <= this.x || x >= this.x + this.w) return null;
    const r = this.r, c = x < this.x + r ? this.x + r : x > this.x + this.w - r ? this.x + this.w - r : null;
    if (c === null) return { y: this.y, nx: 0, ny: -1 };
    const k = (x - c) / r, q = Math.sqrt(1 - k * k);
    return { y: this.y + r - q * r, nx: k, ny: -q };
  }
  cell(x: number): number { return clamp(Math.floor(x - this.x), 0, this.n - 1); }
  snowAt(x: number): number { return this.depth[this.cell(x)] ?? 0; }

  lay(u: number, m: number, r: number): void {
    const w = Math.ceil(r * 2 + 2), q = (j: number) => Math.exp(-(j * j) / (w * w * 0.34));
    let s = 0;
    for (let j = -w; j <= w; j++) s += q(j);
    for (let j = -w; j <= w; j++) { const i = clamp(Math.round(u) + j, 0, this.n - 1); this.depth[i] = this.depth[i]! + (m * q(j)) / s; }
  }

  bead(x: number, m: number): void {
    const u = x - this.x;
    for (const q of this.beads) if (Math.abs(q.u - u) < 5 + Math.sqrt(q.m) * 2.6) { q.m += m; return; }
    if (this.beads.length <= Math.max(6, this.w / 18)) this.beads.push({ u, m, v: 0, on: false });
  }

  get bare(): boolean { return !this.beads.length && this.depth.every((v) => v < 0.05); }
}

export class WeatherEngine {
  kind: Falling = "none";
  W = 0; H = 0;
  /** 1 the full number of flakes; less on a slow computer */
  plenty = 1;
  ball: Ball | null = null;
  surfaces: Surface[] = [];
  fall: Fall[] = []; bits: Bit[] = []; rings: Ring[] = []; drips: Drip[] = [];
  private puffs: Puff[] = [];
  private finger: Finger | null = null;
  private t = 0; private owed = 0; private begun = false;

  constructor(private rnd: () => number = Math.random) {}

  /** Where the surfaces stand now, once a frame before `step`. */
  place(places: Place[], ball: Ball | null): void {
    this.ball = ball;
    this.surfaces = places.map((p) => {
      const s = this.surfaces.find((q) => q.id === p.id) ?? new Surface(p.id);
      s.put(p, this.kind === "snow");
      return s;
    });
  }

  /** Nothing moves and nothing lies: the loop may sleep. */
  get still(): boolean {
    return this.kind === "none" && !this.fall.length && !this.bits.length && !this.drips.length && !this.rings.length && this.surfaces.every((s) => s.bare);
  }

  /** Snow is being moved: what lies must be drawn every frame. */
  get busy(): boolean { return this.puffs.length > 0 || this.surfaces.some((s) => Math.abs(s.v) > 1); }

  /** Everything gone, to start the picture anew (reduced motion). */
  calm(): void { this.fall = []; this.bits = []; this.rings = []; this.drips = []; this.puffs = []; this.finger = null; this.surfaces = []; this.begun = false; }

  /** How many fall at once: by the area, so a big screen is not a blizzard and a small one not empty. */
  private need(): number {
    const a = this.W * this.H;
    return Math.round(this.plenty * (this.kind === "snow" ? clamp(a * 0.00023, 60, 460) : this.kind === "rain" ? clamp(a * 0.00017, 50, 340) : 0));
  }

  private born(rain: boolean, first: boolean): Fall {
    const R = this.rnd, z = R(), y = first ? R() * this.H : -14 - R() * (rain ? 260 : 60);
    return {
      rain, z, y, x: rain ? -this.H * 0.09 + R() * (this.W + this.H * 0.09) : -30 + R() * (this.W + 60),
      v: 520 + 420 * z, l: 9 + 13 * z, r: 0.8 + 1.9 * z * z, vx: 0, vy: 30 + 30 * z,
      ph: R() * 9, fl: 1 + R() * 1.6, a: R() * 6, sp: (R() - 0.5) * 1.4, k: (R() * 3) | 0,
    };
  }

  private splash(s: Surface | null, x: number, at: Top, z: number): void {
    const R = this.rnd;
    this.rings.push({ x, y: at.y, nx: at.nx, ny: at.ny, t: 0, z });
    const n = 2 + ((R() * 2.4) | 0) + (z > 0.8 ? 1 : 0), dir = Math.atan2(at.ny, at.nx);
    for (let i = 0; i < n && this.bits.length < BITS_MAX; i++) {
      const a = dir + (R() < 0.5 ? -1 : 1) * (0.3 + R() * 0.85), v = (70 + R() * 120) * (0.6 + 0.6 * z);
      this.bits.push({ x, y: at.y - 0.8, vx: Math.cos(a) * v, vy: Math.sin(a) * v, r: 0.5 + R() * 0.75, m: 0, snow: false, n: 0 });
    }
    if (s && R() < 0.34) s.bead(x, 0.15 + R() * z * 1.5);
  }

  private loose(x: number, y: number, vx: number, vy: number, m: number): void {
    this.bits.push({ x, y, vx, vy, r: clamp(Math.sqrt(m / 3.1), 0.6, 2), m, snow: true, n: 0 });
  }

  /** Slopes run down to the angle of repose, the depth packs (or melts), the ends let go. */
  private settle(s: Surface, dt: number): void {
    const R = this.rnd, h = s.depth, b = s.ground, n = s.n, cold = this.kind === "snow";
    for (let p = 0; p < 4; p++) for (let q = 0; q < n - 1; q++) {
      const i = p & 1 ? n - 2 - q : q, d = h[i]! - b[i]! - (h[i + 1]! - b[i + 1]!);
      if (d > REPOSE) { const m = Math.min(h[i]!, (d - REPOSE) * 0.5); h[i] = h[i]! - m; h[i + 1] = h[i + 1]! + m; }
      else if (d < -REPOSE) { const m = Math.min(h[i + 1]!, (-d - REPOSE) * 0.5); h[i + 1] = h[i + 1]! - m; h[i] = h[i]! + m; }
    }
    // fresh bumps sink into their neighbours: a drift, not a torn edge
    const soft = Math.min(0.24, 5 * dt);
    let left = h[0]! - b[0]!;
    for (let i = 1; i < n - 1; i++) {
      const me = h[i]! - b[i]!, d = (left + h[i + 1]! - b[i + 1]! - 2 * me) * soft;
      left = me;
      if (h[i]! > 0.3 && b[i] === 0) h[i] = Math.max(0, h[i]! + d);
    }
    for (let i = 0; i < 3; i++) { s.offL += h[i]!; s.offR += h[n - 1 - i]!; h[i] = h[n - 1 - i] = 0; }
    for (let i = 0; i < n; i++) {
      const x = h[i]!;
      if (x <= 0) continue;
      const q = x / s.deep;
      h[i] = Math.max(0, x - ((cold ? 0.012 * x + 0.42 * q * q * q : 0.5 * x + 0.35) + Math.max(0, x - s.deep) * 1.6) * dt);
    }
    const slide = (off: number, x: number, dir: number) => {
      for (let c = 0; off > 3.4 && c < 4; c++) { off -= 3.4; this.loose(x + dir * R() * 1.5, s.y + s.r * (0.5 + R() * 0.3), dir * (6 + R() * 12), 14 + R() * 20, 3.4); }
      return off;
    };
    s.offL = slide(s.offL, s.x + 2, -1);
    s.offR = slide(s.offR, s.x + s.w - 2, 1);
  }

  /** The surface was pulled from under the snow: a part stays in the air with the speed it had. */
  private leap(s: Surface, from: number, dv: number): void {
    const R = this.rnd, part = clamp((dv - 60) / 700) * 0.5, h = s.depth;
    for (let i = 10; i < s.n - 10; i += 2) {
      const d = h[i]!;
      if (d < 0.9 || R() > part || this.bits.length >= BITS_MAX) continue;
      const m = d * (0.35 + R() * 0.4);
      h[i] = d - m; h[i + 1] = Math.max(0, h[i + 1]! - m * 0.5);
      this.loose(s.x + i, s.y - d, (R() - 0.5) * 40, clamp(from, -520, 420) * (0.25 + R() * 0.75) + (R() - 0.7) * 60, m * 1.5);
    }
  }

  /** The pointer, `at` in ms; null when it left the page or the finger went up. */
  touch(p: { x: number; y: number } | null, at: number): void {
    if (!p) { this.finger = null; return; }
    const f = this.finger;
    if (!f) { this.finger = { ...p, px: p.x, py: p.y, vx: 0, vy: 0, at }; return; }
    const dt = Math.max(4, at - f.at) / 1000;
    f.vx += ((p.x - f.x) / dt - f.vx) * 0.6; f.vy += ((p.y - f.y) / dt - f.vy) * 0.6;
    f.x = p.x; f.y = p.y; f.at = at;
  }

  /** A press on the snow: it jumps aside. */
  poke(x: number, y: number): void {
    const R = this.rnd, w = 19;
    for (const s of this.surfaces) {
      const c = x - s.x;
      if (Math.abs(y - s.y) > 34 || c < -w || c > s.w + w) continue;
      for (let i = Math.max(4, Math.ceil(c - w)); i < Math.min(s.n - 4, c + w); i++) {
        const k = (i - c) / w, q = 1 - k * k, m = s.depth[i]! * q * 0.85;
        if (m < 0.1) continue;
        s.depth[i] = s.depth[i]! - m; s.bank += m;
        if (s.bank > 2.4) { const b = s.bank; s.bank = 0; this.loose(s.x + i, s.y - s.depth[i]! - 1, k * (70 + R() * 60) + (R() - 0.5) * 24, -(70 + 110 * q) * (0.6 + R() * 0.6), b); }
      }
    }
  }

  private brush(now: number): void {
    const f = this.finger, R = this.rnd;
    if (!f) return;
    if (now - f.at > 60) { f.vx *= 0.6; f.vy *= 0.6; }
    if (Math.hypot(f.vx, f.vy) > 90) {
      const last = this.puffs.at(-1);
      if (!last || Math.hypot(last.x - f.x, last.y - f.y) > 16) {
        this.puffs.push({ x: f.x, y: f.y, vx: clamp(f.vx, -1100, 1100) * 0.34, vy: clamp(f.vy, -1100, 1100) * 0.24, t: 0 });
        if (this.puffs.length > 26) this.puffs.shift();
      }
    }
    const reachR = 23, steps = Math.min(80, Math.ceil(Math.hypot(f.x - f.px, f.y - f.py) / 6) || 1), dir = Math.sign(f.vx) || 1, fast = clamp(Math.abs(f.vx) / 900);
    if (Math.hypot(f.x - f.px, f.y - f.py) > 0.4) for (const s of this.surfaces) {
      const lo = Math.min(f.y, f.py), hi = Math.max(f.y, f.py);
      if (hi < s.y - 50 || lo > s.y + s.r + 40) continue;
      for (let k = 1; k <= steps; k++) {
        const x = f.px + ((f.x - f.px) * k) / steps, y = f.py + ((f.y - f.py) * k) / steps, c = x - s.x;
        for (let i = Math.max(3, Math.ceil(c - reachR)); i < Math.min(s.n - 3, c + reachR); i++) {
          const h = s.depth[i]!;
          if (h < 0.15) continue;
          const dx = i - c, reach = Math.sqrt(reachR * reachR - dx * dx), surf = s.y + s.ground[i]! - h;
          if (y + reach < surf || y - reach > surf + h + 10) continue;
          const cut = Math.min(h, y + reach - surf) * 0.5;
          if (cut <= 0.02) continue;
          s.depth[i] = h - cut;
          const keep = cut * (0.62 - 0.42 * fast), to = Math.round(i + dir * (reachR * 0.55 + R() * 7));
          if (to > 3 && to < s.n - 4 && s.depth[to]! < s.deep * 1.7) s.depth[to] = s.depth[to]! + keep; else s.bank += keep;
          s.bank += cut - keep;
          if (s.bank > 2.2 && this.bits.length < BITS_MAX) {
            const m = s.bank; s.bank = 0;
            this.loose(s.x + i + dir * 4, surf - 1, clamp(f.vx, -900, 900) * (0.35 + R() * 0.4) + (R() - 0.5) * 40, -(24 + Math.abs(f.vx) * 0.14) * (0.4 + R()) + clamp(f.vy, -500, 200) * 0.3, m);
          }
        }
        for (const q of s.beads) if (Math.abs(q.u - c) < reachR && Math.abs(y - s.y) < reachR + 8) { q.v += (clamp(f.vx, -700, 700) - q.v) * 0.4; q.on = true; }
      }
    }
    f.px = f.x; f.py = f.y;
  }

  /** What the air does at a point: the shared wind and what the pointer stirred up. */
  private air(x: number, y: number): [number, number] {
    let vx = 15 * noise(y * 0.006 + this.t * 0.16) + 11 * noise(x * 0.009 - this.t * 0.23 + 50), vy = 0;
    for (const p of this.puffs) {
      const dx = x - p.x, dy = y - p.y, r = 34 + p.t * 60, q = (dx * dx + dy * dy) / (r * r);
      if (q < 4) { const k = Math.exp(-q * 1.3) * (1 - p.t / 0.9); vx += (p.vx - dy * p.vx * 0.004) * k; vy += (p.vy + dx * p.vx * 0.004) * k; }
    }
    return [vx, vy];
  }

  step(dt: number, now: number): void {
    this.t += dt;
    const { fall, bits, W } = this, T = this.t, raining = this.kind === "rain", need = this.need(), floor = this.H + 30;
    const mine = fall.reduce((a, p) => a + (need && p.rain === raining ? 1 : 0), 0);
    // the page opens with the weather already on; weather that starts later comes from the top
    if (!this.begun) { this.begun = true; for (let i = 0; i < need; i++) fall.push(this.born(raining, true)); }
    else if (mine < need) for (this.owed += (need / (raining ? 1.2 : 12)) * dt; this.owed >= 1; this.owed--) fall.push(this.born(raining, false));
    for (const s of this.surfaces) { const { from, dv } = s.moved(dt); if (dv > 90) this.leap(s, from, dv); }
    this.puffs = this.puffs.filter((p) => (p.t += dt) <= 0.9);
    this.brush(now);

    const wind = 62 + 34 * noise(T * 0.22);
    let over = fall.length - need;
    for (let i = fall.length - 1; i >= 0; i--) {
      const p = fall[i]!;
      if (p.rain ? this.dropGone(p, wind, dt) : this.flakeGone(p, dt)) {
        if (p.rain === raining && need && over <= 0) fall[i] = this.born(p.rain, false);
        else { fall.splice(i, 1); over--; }
      }
    }

    for (let i = bits.length - 1; i >= 0; i--) if (this.bitGone(bits[i]!, dt) || bits[i]!.y > floor || bits[i]!.x < -60 || bits[i]!.x > W + 60) bits.splice(i, 1);
    this.rings = this.rings.filter((q) => (q.t += dt) <= RING_S);
    for (const s of this.surfaces) { this.run(s, dt, raining); this.settle(s, dt); }
    this.drips = this.drips.filter((q) => { q.v += 1500 * dt; q.y += q.v * dt; return q.y <= floor; });

  }

  private dropGone(p: Fall, wind: number, dt: number): boolean {
    const y0 = p.y, o = this.ball;
    p.y += p.v * dt; p.x += wind * (0.5 + 0.6 * p.z) * dt;
    if (o && p.z > 0.55 && y0 < o.y) {
      const dx = p.x - o.x;
      if (Math.abs(dx) < o.r) {
        const y = o.y - Math.sqrt(o.r * o.r - dx * dx);
        if (y0 < y && p.y >= y) { if (this.rnd() < 0.6) this.splash(null, p.x, { y, nx: dx / o.r, ny: (y - o.y) / o.r }, p.z * 0.6); return true; }
      }
    }
    if (p.z > 0.34) for (const s of this.surfaces) {
      const t = s.top(p.x);
      if (!t || y0 > t.y + 2 || p.y < t.y) continue;
      if (s.snowAt(p.x) > 0.6) s.depth[s.cell(p.x)] = s.snowAt(p.x) * 0.4; else this.splash(s, p.x, t, p.z);
      return true;
    }
    return p.y > this.H + 30 || p.x > this.W + 70;
  }

  private flakeGone(p: Fall, dt: number): boolean {
    const T = this.t, o = this.ball, [wx, wy] = this.air(p.x, p.y), k = Math.min(1, dt * (2.6 + (this.puffs.length ? 3 : 0)));
    let ax = wx * (0.5 + 0.7 * p.z) + Math.cos(p.ph + T * p.fl) * (12 - 5 * p.z), ay = wy + 23 + 41 * p.z + Math.sin(p.ph * 2 + T * p.fl * 1.7) * 6;
    if (o) { // the orb is warm: flakes go round it
      const dx = p.x - o.x, dy = p.y - o.y, q = Math.hypot(dx, dy) || 1, r = o.r * 1.32;
      if (q < r) { const j = (1 - q / r) * 95; ax += (dx / q) * j; ay += (dy / q) * j * 0.45; }
    }
    p.vx += (ax - p.vx) * k; p.vy += (ay - p.vy) * k;
    p.x += p.vx * dt; p.y += p.vy * dt; p.a += p.sp * dt;
    if (p.z > 0.3 && p.vy > 0) for (const s of this.surfaces) {
      const t = s.top(p.x);
      if (t && p.y >= t.y - s.snowAt(p.x) && p.y < t.y + 9 && t.ny < -0.5) { s.lay(p.x - s.x, 3 * p.r * p.r, p.r); return true; }
    }
    return p.y > this.H + 30 || p.x > this.W + 70 || p.x < -70 || p.y < -400;
  }

  private bitGone(q: Bit, dt: number): boolean {
    const y0 = q.y;
    if (q.snow) { // the air brakes it to its falling speed: 46–78 px/s
      const [wx, wy] = this.air(q.x, q.y), vt = 38 + 20 * q.r, k = 2.3 / (0.55 + q.r * 0.5);
      q.vx += (wx * 0.8 - q.vx) * Math.min(1, k * dt);
      q.vy += (q.vy < vt ? 341 * (1 - q.vy / vt) * (q.vy < 0 ? 0.7 : 1) : (vt - q.vy) * k * 1.6) * dt + wy * dt * 1.4;
      q.x += q.vx * dt; q.y += q.vy * dt;
      if (q.vy > 0) for (const s of this.surfaces) {
        const t = s.top(q.x);
        if (!t || t.ny >= -0.45) continue;
        const y = t.y - s.snowAt(q.x);
        if (y0 <= y + Math.max(3, -s.v * dt + 3) && q.y >= y) { s.lay(q.x - s.x, q.m, q.r); return true; }
      }
      return false;
    }
    q.vy += 820 * dt; q.x += q.vx * dt; q.y += q.vy * dt;
    if (q.vy > 0) for (const s of this.surfaces) {
      const t = s.top(q.x);
      if (!t || y0 > t.y + 1.5 || q.y < t.y) continue;
      const vn = q.vx * t.nx + q.vy * t.ny;
      if (q.n++ < 1 && -vn > 46) { q.vx = (q.vx - 1.34 * vn * t.nx) * 0.7; q.vy -= 1.34 * vn * t.ny; q.y = t.y - 0.5; }
      else { s.bead(q.x, q.r * 0.7); return true; }
    }
    return false;
  }

  /** Beads of water: they merge, run to the ends when heavy, and drip. */
  private run(s: Surface, dt: number, raining: boolean): void {
    const r = s.r, n = s.w, beads = s.beads;
    for (let i = beads.length - 1; i >= 0; i--) {
      const q = beads[i]!;
      q.m -= (raining ? 0.03 : 0.5) * dt;
      if (q.m <= 0.05) { beads.splice(i, 1); continue; }
      const k = q.u < r ? -(r - q.u) / r : q.u > n - r ? (q.u - n + r) / r : 0;
      let a = k * 760;
      if (!k) { if (q.m > 6.5) q.on = true; a = q.on ? (q.u > n / 2 ? 1 : -1) * 420 : 0; }
      else if (Math.abs(k) < 0.12 && q.m < 5) a = 0;
      q.v += (a - q.v * 7) * dt; q.u += q.v * dt;
      if (q.u < 1.4 || q.u > n - 1.4) {
        this.drips.push({ x: s.x + clamp(q.u, 0, n), y: s.y + r, v: 24, r: Math.min(2.3, 0.8 + Math.sqrt(q.m) * 0.36) });
        beads.splice(i, 1); continue;
      }
      for (let j = 0; j < i; j++) {
        const w = beads[j]!;
        if (Math.abs(w.u - q.u) < (Math.sqrt(w.m) + Math.sqrt(q.m)) * 0.9) { w.m += q.m; w.v = (w.v + q.v) / 2; w.on ||= q.on; beads.splice(i, 1); break; }
      }
    }
  }
}
