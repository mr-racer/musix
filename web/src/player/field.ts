import { glyph } from "./glyphs";

/** The sound field (design/code/screens/player.md, «Звук»): left to right is what each ear hears,
 *  up is pitch. Every part has a lane: a still name on the left and a rank of fine strokes that
 *  rise where its sound is. Which parts, under what name and when a lane stands is the server's
 *  (contexts/sound/field.py); here they are only drawn. */
export type FieldPart = {
  k: string; key: string; label: string; sure: boolean; y: number; zones: number[]; since: number;
  lanes: [number, number][]; hits: [number, number][];
};
export type SoundField = { fps: number; n: number; parts: FieldPart[]; light: Uint8Array };

/** `one line of JSON, a line feed, uint8[parts][6][n]`: per part its light, then five zones. */
export function readField(raw: Uint8Array): SoundField {
  const cut = raw.indexOf(10);
  const head = JSON.parse(new TextDecoder().decode(raw.subarray(0, cut))) as Omit<SoundField, "light">;
  return { ...head, light: raw.subarray(cut + 1) };
}

type RGB = readonly [number, number, number];
const HUE: Record<string, RGB> = {
  vocals: [255, 223, 177], guitar: [254, 172, 136], piano: [140, 224, 198], other: [195, 180, 250], bass: [125, 184, 246],
  kick: [232, 138, 174], snare: [244, 160, 198], toms: [208, 144, 198], hh: [250, 198, 222], cym: [250, 214, 234], drums: [240, 150, 188],
};
const PLAIN: RGB = [190, 197, 214]; // heard, but not named
const DRUM = new Set(["kick", "snare", "toms", "hh", "cym", "drums"]);
const ZONES = [-0.84, -0.43, 0, 0.43, 0.84];
// ms: a zone swells at once to the eye and lets go softly; an accent cools; the place follows fast
const RISE = 40, FALL = 240, FALL_DRUM = 120, COOL = 170, COOL_DRUM = 130, PLACE = 65;

const each = (a: RGB, f: (v: number, i: number) => number): RGB => [f(a[0], 0), f(a[1], 1), f(a[2], 2)];
const clip = (v: number) => Math.min(1, Math.max(0, v));
const ease = (v: number) => { const x = clip(v); return x * x * (3 - 2 * x); };
const near = (v: number, to: number, dt: number, ms: number) => v + (to - v) * (1 - Math.exp(-dt / ms));
/** The same hue, fuller: what a loud stroke is drawn in. */
const deep = (c: RGB): RGB => { const m = (c[0] + c[1] + c[2]) / 3; return each(c, (v) => Math.max(0, Math.min(255, m + (v - m) * 1.7 - 14))); };
/** On light glass the pastels are taken down to where they read as strokes: the hue kept and made
 *  fuller, since a dark pastel is only grey. */
const inked = (c: RGB, k: number): RGB => { const m = (c[0] + c[1] + c[2]) / 3; return each(c, (v) => Math.max(0, Math.min(255, (m + (v - m) * 2.4) * k))); };

/** How loud it is at each place between the ears: every zone a soft bell, level when all are equal. */
const N = 72;
const BELL = Array.from({ length: N + 1 }, (_, i) => {
  const u = -1 + (2 * i) / N, w = ZONES.map((x) => Math.exp(-(((u - x) / 0.27) ** 2))), sum = w.reduce((a, b) => a + b, 0);
  const edge = 0.4 + 0.6 * ease((1 - Math.abs(u)) / 0.12);
  return w.map((v) => (v / sum) * edge);
});

/** Critically damped (no overshoot), exact for any step: it keeps its speed when the target moves. */
class Spring {
  v = 0;
  private w: number;
  constructor(public x: number, response: number) { this.w = (2 * Math.PI) / response; }
  set(x: number) { this.x = x; this.v = 0; }
  go(to: number, dt: number) {
    const d = this.x - to, t = dt / 1000, c = this.v + this.w * d, e = Math.exp(-this.w * t);
    this.x = to + (d + c * t) * e;
    this.v = (this.v - this.w * c * t) * e;
    return this.x;
  }
}

type Row = FieldPart & {
  i: number; drum: boolean; soft: RGB; full: RGB; heart: RGB; path: { p: Path2D; fill: boolean }[];
  come: Spring; at: Spring; vis: number; lit: number; past: number; hot: number; pick: number; said: number; words: string; told: number;
  d: Float32Array; z: Float32Array;
};
/** px: the names' column, the edges, and the range a full band … a few parts is drawn in. */
const BOX = { left: 4, names: 166, side: 6, top: 62, bottom: 34, font: [13.5, 17], half: [20, 32], step: [40, 88], gap: 5, pen: 2 } as const;
const between = ([a, b]: readonly [number, number], k: number) => a + (b - a) * clip(k);

export class FieldView {
  over = -1;
  private rows: Row[];
  private casts = new Map<string, Map<Row, number>>();
  private step = new Spring(BOX.step[1], 0.75);
  private lastT = -9;
  private w = 0;
  private h = 0;
  private r = 1;
  private g: CanvasRenderingContext2D;

  constructor(private cv: HTMLCanvasElement, private f: SoundField, private light: boolean, private font: string) {
    this.g = cv.getContext("2d")!;
    this.rows = f.parts.map((p, i): Row => {
      const c = p.sure ? HUE[p.k] ?? PLAIN : PLAIN;
      return {
        ...p, i, drum: DRUM.has(p.k), soft: light ? inked(c, 0.62) : c, full: light ? inked(c, 0.5) : deep(c), heart: light ? inked(c, 0.26) : [255, 255, 255],
        path: glyph(p.key === "perc" ? "toms" : p.key).map((x) => ({ p: new Path2D(x.d), fill: !!x.fill })),
        come: new Spring(0, 0.6), at: new Spring(0, 0.75), vis: 0, lit: 0, past: 0, hot: 0, pick: 1, said: 0, words: "", told: -9,
        d: new Float32Array(5), z: new Float32Array(5),
      };
    }).sort((a, b) => a.y - b.y); // low to high: the order never changes
  }

  /** Who is on at t, and where: even steps, a little wider where the pitch gap is, from the middle. */
  private cast(t: number): Map<Row, number> {
    const on = this.rows.filter((p) => p.lanes.some(([a, b]) => t >= a && t < b)), key = on.map((p) => p.i).join();
    let at = this.casts.get(key);
    if (!at) {
      at = new Map();
      const span = Math.max(0.01, (on.at(-1)?.y ?? 1) - (on[0]?.y ?? 0));
      let q = 0;
      for (const [k, p] of on.entries()) {
        if (k) q += 0.8 + (0.2 * (on.length - 1) * (p.y - on[k - 1]!.y)) / span;
        at.set(p, q - (on.length - 1) / 2);
      }
      this.casts.set(key, at);
    }
    return at;
  }

  size() {
    const r = Math.min(window.devicePixelRatio || 1, 2), w = this.cv.clientWidth, h = this.cv.clientHeight;
    const W = Math.round(w * r), H = Math.round(h * r);
    if (this.cv.width !== W || this.cv.height !== H) { this.cv.width = W; this.cv.height = H; }
    this.r = r; this.w = w; this.h = h;
  }

  /** The field at second t. `still` (reduced motion): no springs, no accents, the light of the
   *  whole second around t. True while something is still on its way with the song paused. */
  move(t: number, dt: number, still = false): boolean {
    const { fps, n, light } = this.f;
    const from = this.lastT, jump = still || Math.abs(t - from) > 0.5;
    this.lastT = t;
    const cast = this.cast(t);
    const step = Math.min(BOX.step[1], (this.h - BOX.top - BOX.bottom) / Math.max(1, cast.size - 1));
    if (jump) this.step.set(step); else this.step.go(step, dt);
    let moving = Math.abs(this.step.x - step) > 0.1;
    const f = Math.min(n - 1.001, Math.max(0, t * fps)), i0 = Math.floor(f), k = f - i0;
    for (const p of this.rows) {
      const here = cast.has(p), chosen = this.over === p.i;
      if (jump) p.come.set(+here); else p.come.go(+here, dt);
      p.vis = Math.max(0, p.come.x);
      if (here) { if (jump || p.vis < 0.03) p.at.set(cast.get(p)!); else p.at.go(cast.get(p)!, dt); }
      p.pick = near(p.pick, this.over < 0 || chosen ? 1 : 0.22, dt, 110);
      p.said = near(p.said, +chosen, dt, 110);
      const o = p.i * 6 * n;
      const read = (j: number) => {
        const a = o + j * n;
        if (!still) return (light[a + i0]! * (1 - k) + light[a + i0 + 1]! * k) / 255;
        const lo = Math.max(0, i0 - fps / 2), hi = Math.min(n, i0 + fps / 2);
        let sum = 0;
        for (let q = lo; q < hi; q++) sum += light[a + q]!;
        return sum / Math.max(1, hi - lo) / 255;
      };
      const lit = read(0) ** 0.85;
      const was = p.lit;
      p.lit = jump ? lit : near(p.lit, lit, dt, lit > p.lit ? RISE : p.drum ? FALL_DRUM : FALL);
      // an accent: a measured hit of a drum, or a clear jump of a voice over where it was
      let kick = 0;
      if (!jump && p.drum) {
        for (const [x, force] of p.hits) { if (x > t) break; if (x > from) kick = Math.max(kick, force ** 0.65); }
      } else if (!jump) kick = clip((lit - p.past - 0.16) * 2.6) * Math.min(1, lit * 1.3);
      p.past = jump ? lit : near(p.past, lit, dt, 150);
      p.hot = jump ? 0 : Math.max(kick, p.hot * Math.exp(-dt / (p.drum ? COOL_DRUM : COOL)));
      // the place moves only while the part is heard: a fading tail stays where it was
      const hold = PLACE / Math.max(0.04, Math.min(1, lit * 2.5));
      for (let j = 0; j < 5; j++) {
        p.d[j] = jump ? read(j + 1) : near(p.d[j]!, read(j + 1), dt, hold);
        p.z[j] = p.lit * Math.min(1, p.d[j]! * 1.45) ** 0.8;
      }
      if (chosen && (!p.words || Math.abs(t - p.told) > 1.2)) { p.words = this.say(p); p.told = t; }
      if (Math.abs(p.come.x - +here) > 0.003 || (here && Math.abs(p.at.x - cast.get(p)!) > 0.003) || Math.abs(p.lit - was) > 0.002
        || p.hot > 0.01 || Math.abs(p.said - +chosen) > 0.01 || Math.abs(p.pick - (this.over < 0 || chosen ? 1 : 0.22)) > 0.01) moving = true;
    }
    return moving;
  }

  private yOf(p: Row) { return BOX.top + (this.h - BOX.top - BOX.bottom) / 2 - p.at.x * this.step.x; }

  draw() {
    const { g, w, h, r, light } = this;
    if (!w || !h) return;
    g.setTransform(r, 0, 0, r, 0, 0);
    g.clearRect(0, 0, w, h);
    const live = this.rows.filter((p) => p.vis > 0.01);
    if (!live.length) return;
    // big: 0 a full band, 1 a few parts with room to be large
    const step = this.step.x, big = (step - BOX.step[0]) / (BOX.step[1] - BOX.step[0]);
    const x0 = BOX.names, mx = (x0 + w - BOX.side) / 2, hw = (w - BOX.side - x0) / 2;
    const fs = Math.min(step * 0.5, between(BOX.font, big)), gs = fs * 1.34, half = Math.min(step * 0.38, between(BOX.half, big));
    const ink = light ? "22,20,34" : "255,255,255", pale = light ? 0.34 : 0.24;

    // the middle: a hairline as tall as the group it measures
    const ys = live.map((p) => this.yOf(p)), ya = Math.min(...ys) - step * 0.5 - 8, yb = Math.max(...ys) + step * 0.5 + 8;
    const mid = g.createLinearGradient(0, ya, 0, yb);
    for (const [o, a] of [[0, 0], [0.2, 0.1], [0.8, 0.1], [1, 0]] as const) mid.addColorStop(o, `rgba(${ink},${a})`);
    g.fillStyle = mid;
    g.fillRect(mx - 0.5, ya, 1, yb - ya);

    g.textBaseline = "middle"; g.textAlign = "left"; g.lineCap = g.lineJoin = "round";
    const m = Math.floor(hw / BOX.gap), a = new Float32Array(N + 1);
    for (const p of live) {
      const y = this.yOf(p), open = Math.min(1, p.vis), v = open * p.pick;
      // fine strokes, each as tall as the sound is loud at that very place: a wide sound is an even
      // light rank of them, a narrow one a gathered accent, silence a line of points
      let peak = 0.001;
      for (let q = 0; q <= N; q++) { const b = BELL[q]!; let s = 0; for (let j = 0; j < 5; j++) s += b[j]! * p.z[j]!; a[q] = s; peak = Math.max(peak, s); }
      const lift = Math.min((step * 0.47) / half, 0.8 + 0.5 * p.hot);
      for (let i = -m; i <= m; i++) {
        const u = i / m, show = clip((open * 1.15 - Math.abs(u)) / 0.15);
        if (!show) continue;
        const q = ((u + 1) / 2) * N, q0 = Math.min(N - 1, Math.floor(q)), z = a[q0]! + (a[q0 + 1]! - a[q0]!) * (q - q0);
        const x = Math.round((mx + i * BOX.gap - BOX.pen / 2) * r) / r, tall = Math.max(BOX.pen, 2 * half * z ** 1.2 * lift);
        // quiet is pale, loud is the full colour, and an accent burns at its heart
        const full = Math.min(1, z * 1.5), at = z / peak, burn = p.hot * at * at * 0.85;
        const c = each(p.soft, (s, n) => Math.round((s + (p.full[n]! - s) * full) * (1 - burn) + p.heart[n]! * burn));
        g.fillStyle = `rgb(${c[0]},${c[1]},${c[2]})`;
        g.globalAlpha = v * show * Math.min(1, pale + 0.62 * Math.min(1, z * 1.6) + 0.3 * p.hot * at);
        g.beginPath(); g.roundRect(x, y - tall / 2, BOX.pen, tall, BOX.pen / 2); g.fill();
      }
      this.name(p, live, y, v, open, fs, gs, x0);
    }
    g.globalAlpha = 1;
  }

  /** The glyph and the name, coming in from the left and leaving the same way. */
  private name(p: Row, live: Row[], y: number, v: number, open: number, fs: number, gs: number, x0: number) {
    const { g, light } = this, nx = BOX.left - (1 - open) * 12, tx = nx + gs + 9, room = x0 - tx - 10, lift = p.said * fs * 0.62;
    // a caption takes the place of the name right under it while it is said
    let under = 0;
    for (const q of live) { const e = y - this.yOf(q); if (e > 0 && e < fs * 2) under = Math.max(under, q.said); }
    g.globalAlpha = v * (1 - under);
    g.strokeStyle = g.fillStyle = `rgb(${p.soft.map(Math.round).join()})`;
    g.save();
    g.translate(nx, y - gs / 2); g.scale(gs / 24, gs / 24); g.lineWidth = 1.6;
    for (const q of p.path) if (q.fill) g.fill(q.p); else g.stroke(q.p);
    g.restore();
    const face = (size: number, weight = 500) => { g.font = `${weight} ${size}px ${this.font}`; };
    g.fillStyle = light ? (p.sure ? "#161422" : "#4d5064") : p.sure ? "#fff" : "#d3d8e6";
    face(fs);
    const wide = g.measureText(p.label).width, words = p.label.split(" ");
    let lines = [p.label];
    if (wide > room && wide * 0.8 <= room) face((fs * room) / wide);
    else if (wide > room && words.length > 1) {
      const c = Math.ceil(words.length / 2);
      lines = [words.slice(0, c).join(" "), words.slice(c).join(" ")];
      face(fs * 0.9);
    }
    lines.forEach((l, i) => g.fillText(l, tx, y + 0.5 - lift + (i - (lines.length - 1) / 2) * fs * 1.02));
    if (p.said > 0.02) {
      g.globalAlpha = p.said * (light ? 0.8 : 0.66) * open;
      face(Math.max(11, fs * 0.78), 400);
      g.fillText(p.words, tx, y + lift + (lines.length - 1) * fs * 0.55 + 2);
    }
  }

  /** The part whose lane is under this y; -1 for none. */
  hit(y: number): number {
    let best = -1, d = Math.max(16, this.step.x * 0.55);
    for (const p of this.rows) if (p.vis > 0.5) { const e = Math.abs(this.yOf(p) - y); if (e < d) { d = e; best = p.i; } }
    return best;
  }

  /** «слева, с 0:26»: said under the name of the part pointed at. */
  private say(p: Row): string {
    const now = p.z.reduce((s, v) => s + v, 0) > 0.05, where = placeOf(now ? [...p.z] : p.zones);
    return p.since > 2 ? `${where}, с ${Math.floor(p.since / 60)}:${String(Math.floor(p.since % 60)).padStart(2, "0")}` : where;
  }
}

/** A sound that fills both sides is never called centred. */
export function placeOf(z: number[]): string {
  const sum = z.reduce((a, b) => a + b, 0) || 1, c = z.reduce((a, v, j) => a + v * ZONES[j]!, 0) / sum;
  if ((z[0]! + z[1]!) / sum > 0.22 && (z[3]! + z[4]!) / sum > 0.22) return "широко";
  return c < -0.2 ? "слева" : c > 0.2 ? "справа" : "по центру";
}
