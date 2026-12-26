/* The sound field: left–right is what each ear hears (5 measured zones), up is pitch.
   Every part has a lane of its own: a still name on the left, and a rank of fine strokes that rise
   where the sound is. A lane is there exactly while its part plays (lanes.py). */
(() => {
  const HUE = { vocals: [255, 223, 177], guitar: [254, 172, 136], piano: [140, 224, 198], other: [195, 180, 250], bass: [125, 184, 246],
    kick: [232, 138, 174], snare: [244, 160, 198], toms: [208, 144, 198], hh: [250, 198, 222], cym: [250, 214, 234] };
  const DRUM = new Set(["kick", "snare", "toms", "hh", "cym"]);
  const deep = (c) => { const m = (c[0] + c[1] + c[2]) / 3; return c.map((v) => Math.max(0, Math.min(255, m + (v - m) * 1.7 - 14))); }; // the same hue, fuller
  const PLAIN = [190, 197, 214]; // a part heard but not named
  const X = [-0.84, -0.43, 0, 0.43, 0.84];
  const RISE = 40, FALL = 240, FALL_DRUM = 120, COOL = 170, COOL_DRUM = 130; // ms: a zone swells at once to the eye, and lets go softly
  const PLACE = 65; // ms: where the sound is follows fast, while how loud it is lets go softly
  // how loud it is at each place between the ears: every zone a soft bell, together flat when all are equal
  const ease = (v) => { v = Math.min(1, Math.max(0, v)); return v * v * (3 - 2 * v); };
  const N = 72, U = Array.from({ length: N + 1 }, (_, i) => -1 + 2 * i / N);
  const BELL = U.map((u) => { const w = X.map((x) => Math.exp(-(((u - x) / .27) ** 2))), s = w.reduce((a, b) => a + b, 0), e = .4 + .6 * ease((1 - Math.abs(u)) / .12); return w.map((v) => v / s * e); });
  const near = (v, to, dt, ms) => v + (to - v) * (1 - Math.exp(-dt / ms));
  /** A critically damped spring (no overshoot), exact for any step: it keeps its speed when the target moves. */
  class Spring {
    constructor(x, response) { this.x = this.to = x; this.v = 0; this.w = 2 * Math.PI / response; }
    set(x) { this.x = this.to = x; this.v = 0; }
    go(to, dt) { const d = this.x - (this.to = to), t = dt / 1000, c = this.v + this.w * d, e = Math.exp(-this.w * t); this.x = to + (d + c * t) * e; this.v = (this.v - this.w * c * t) * e; return this.x; }
  }
  const calm = window.matchMedia?.("(prefers-reduced-motion: reduce)");
  const mixN = (a, b, k) => a + (b - a) * Math.min(1, Math.max(0, k));
  class Field {
    constructor(canvas, opt) { this.cv = canvas; this.g = canvas.getContext("2d"); this.o = opt; this.picked = this.over = -1; this.step_ = new Spring(opt.step[1], .75); this.rows = new Spring(1, .75); }
    set(song, glyph) {
      this.s = song; this.picked = this.over = -1; this.lastT = -9;
      this.p = song.parts.map((p, i) => {
        return { ...p, i, rgb: p.sure ? HUE[p.k] : PLAIN, deep: deep(p.sure ? HUE[p.k] : PLAIN), drum: DRUM.has(p.k), hot: 0, past: 0, vis: 0, in: new Spring(0, .6), at: new Spring(0, .75), name: 0, z: new Float32Array(5), d: new Float32Array(5), lit: 0, pick: 1, sub: 0, said: "",
          path: glyph(p.key === "perc" ? "toms" : p.key).map((g) => ({ p: new Path2D(g.d), fill: g.fill })) };
      }).sort((a, b) => a.y - b.y); // low to high: the order never changes
      this.casts = new Map();
    }
    /** Who is on the field at t, and where: even steps, a little wider where the pitch gap is, counted from the middle. */
    cast(t) {
      const on = this.p.filter((p) => p.lanes.some(([a, b]) => t >= a && t < b)), key = on.map((p) => p.i).join(), n = on.length;
      if (!this.casts.has(key)) {
        const span = Math.max(.01, (on.at(-1)?.y ?? 1) - (on[0]?.y ?? 0)), at = new Map(); let q = 0;
        on.forEach((p, k) => { q += k ? .8 + .2 * (n - 1) * (p.y - on[k - 1].y) / span : 0; at.set(p, q - (n - 1) / 2); });
        this.casts.set(key, { at, n });
      }
      return this.casts.get(key);
    }
    /** The room between two lanes: as much as fits, but never more than reads as one group. */
    stepFor(n) { const { top, bottom, step } = this.o; return Math.min(step[1], (this.h - top - bottom) / Math.max(1, n - 1)); }
    step(t, dt) {
      const s = this.s; if (!s) return; this.size(); if (!this.h) return;
      const jump = Math.abs(t - this.lastT) > .5, still = calm?.matches; const from = this.lastT; this.lastT = t;
      const b = this.cast(t), f = Math.min(s.n - 1.001, Math.max(0, t * s.fps)), i0 = f | 0, k = f - i0, P = s.parts.length;
      jump || still ? this.step_.set(this.stepFor(b.n)) : this.step_.go(this.stepFor(b.n), dt);
      const who = this.over >= 0 ? this.over : this.picked;
      for (const p of this.p) {
        const mine = b.at.has(p), here = mine;
        p.vis = Math.max(0, jump ? (p.in.set(+here), +here) : p.in.go(+here, dt));
        p.name = 1;
        if (mine) p.vis < .03 || jump || still ? p.at.set(b.at.get(p)) : p.at.go(b.at.get(p), dt);
        const chosen = who === p.i; p.pick = near(p.pick, who < 0 || chosen ? 1 : .22, dt, 110); p.sub = near(p.sub, +chosen, dt, 110);
        const o = (i0 * P + p.i) * 6, q = o + P * 6, d = s.bytes, at = (j) => (d[o + j] * (1 - k) + d[q + j] * k) / 255, lit = at(0) ** .85;
        p.lit = near(p.lit, lit, dt, lit > p.lit ? RISE : p.drum ? FALL_DRUM : FALL);
        // an accent: a measured hit of a drum, or a clear jump of a voice over where it was a moment ago
        let kick = 0;
        if (p.drum) { if (!jump) for (const [x, force] of p.hits) { if (x > t) break; if (x > from) kick = Math.max(kick, force ** .65); } }
        else kick = Math.min(1, Math.max(0, (lit - p.past - .16) * 2.6)) * Math.min(1, lit * 1.3);
        p.past = jump ? lit : near(p.past, lit, dt, 150);
        p.hot = jump ? 0 : Math.max(kick, p.hot * Math.exp(-dt / (p.drum ? COOL_DRUM : COOL)));
        // the place moves only while the part is heard: a fading tail stays where it was
        const hold = PLACE / Math.max(.04, Math.min(1, lit * 2.5));
        for (let j = 0; j < 5; j++) { p.d[j] = jump ? at(j + 1) : near(p.d[j], at(j + 1), dt, hold); p.z[j] = p.lit * Math.min(1, p.d[j] * 1.45) ** .8; }
        if (chosen && (!p.said || p.told == null || t - p.told > 1.2 || t < p.told)) { p.said = this.say(p.i); p.told = t; }
      }
    }
    size() {
      const r = Math.min(window.devicePixelRatio || 1, 3), w = this.cv.clientWidth, h = this.cv.clientHeight;
      if (this.cv.width !== Math.round(w * r) || this.cv.height !== Math.round(h * r)) { this.cv.width = Math.round(w * r); this.cv.height = Math.round(h * r); }
      this.r = r; this.w = w; this.h = h;
    }
    yOf(p) { const { top, bottom } = this.o; return top + (this.h - top - bottom) / 2 - p.at.x * this.step_.x; }
    draw() {
      this.size(); const { g, w, h, r, o } = this; if (!this.s || !w) return;
      g.setTransform(r, 0, 0, r, 0, 0); g.clearRect(0, 0, w, h);
      const step = this.step_.x, big = (step - o.step[0]) / (o.step[1] - o.step[0]); // 0: a full band, 1: a few parts with room to be large
      const x0 = o.names, x1 = w - o.side,  mx = (x0 + x1) / 2, hw = (x1 - x0) / 2, fs = Math.min(step * .5, mixN(o.font[0], o.font[1], big)), gs = fs * 1.34, half = Math.min(step * (o.fill ?? .38), mixN(o.half[0], o.half[1], big));
      const live = this.p.filter((p) => p.vis > .01); if (!live.length) return;
      // the middle: a hairline as tall as the group it measures
      const ys = live.map((p) => this.yOf(p)), ya = Math.min(...ys) - step * .5 - 8, yb = Math.max(...ys) + step * .5 + 8, lg = g.createLinearGradient(0, ya, 0, yb);
      lg.addColorStop(0, "rgba(255,255,255,0)"); lg.addColorStop(.2, "rgba(255,255,255,.1)"); lg.addColorStop(.8, "rgba(255,255,255,.1)"); lg.addColorStop(1, "rgba(255,255,255,0)"); g.fillStyle = lg; g.fillRect(mx - .5, ya, 1, yb - ya);
      g.textBaseline = "middle"; g.textAlign = "left"; g.lineCap = g.lineJoin = "round";
      for (const p of live) {
        const y = this.yOf(p), v = Math.min(1, p.vis) * p.pick, [R, G, B] = p.rgb, c = (a) => `rgba(${R},${G},${B},${a.toFixed(3)})`, open = Math.min(1, p.vis);
        // the lane is a row of fine strokes, each as tall as the sound is loud at that very place: a wide sound is an
        // even light rank of them, a narrow one a gathered accent, silence a line of points
        const a = BELL.map((b) => b[0] * p.z[0] + b[1] * p.z[1] + b[2] * p.z[2] + b[3] * p.z[3] + b[4] * p.z[4]), m = Math.floor(hw / o.gap), pw = o.pen;
        const peak = Math.max(.001, ...a), hot = p.hot, lift_ = Math.min(step * .47 / half, .8 + .5 * hot);
        for (let i = -m; i <= m; i++) {
          const u = i / m, q = (u + 1) / 2 * N, n0 = Math.min(N - 1, q | 0), z = a[n0] + (a[n0 + 1] - a[n0]) * (q - n0), show = Math.min(1, Math.max(0, (open * 1.15 - Math.abs(u)) / .15)); if (!show) continue;
          const x = Math.round((mx + i * o.gap - pw / 2) * r) / r, tall = Math.max(pw, 2 * half * Math.pow(z, 1.2) * lift_);
          // quiet is pale, loud is the full colour, and an accent goes white at its heart
          const full = Math.min(1, z * 1.5), at = z / peak, white = hot * at * at * .85, col = (n) => Math.round((p.rgb[n] + (p.deep[n] - p.rgb[n]) * full) * (1 - white) + 255 * white);
          g.fillStyle = `rgb(${col(0)},${col(1)},${col(2)})`;
          g.globalAlpha = v * show * Math.min(1, .17 + .07 * p.name + .62 * Math.min(1, z * 1.6) + .3 * hot * at); g.beginPath(); g.roundRect(x, y - tall / 2, pw, tall, pw / 2); g.fill();
        }
        // the name comes in from the left and leaves the same way
        const nx = o.left - (1 - open) * 12, tx = nx + gs + 9, room = x0 - tx - 10, lift = p.sub * fs * .62;
        // a caption takes the place of the name right under it while it is said
        const under = live.reduce((m, q) => { const e = y - this.yOf(q); return e > 0 && e < fs * 2 ? Math.max(m, q.sub) : m; }, 0);
        g.globalAlpha = v * p.name * (1 - under); g.strokeStyle = g.fillStyle = c(1);
        g.save(); g.translate(nx, y - gs / 2); g.scale(gs / 24, gs / 24); g.lineWidth = 1.6; for (const q of p.path) q.fill ? g.fill(q.p) : g.stroke(q.p); g.restore();
        g.fillStyle = p.sure ? "#fff" : "#d3d8e6"; g.font = `500 ${fs}px Geist, system-ui, sans-serif`; g.letterSpacing = `${(fs > 14.5 ? -.01 : .004) * fs}px`;
        const words = p.label.split(" "); let lines = [p.label];
        const wd = g.measureText(p.label).width; if (wd > room && wd * .8 <= room) g.font = `500 ${fs * room / wd}px Geist, system-ui, sans-serif`;
        else if (wd > room && words.length > 1) { const m = Math.ceil(words.length / 2); lines = [words.slice(0, m).join(" "), words.slice(m).join(" ")]; g.font = `500 ${fs * .9}px Geist, system-ui, sans-serif`; }
        lines.forEach((l, i) => g.fillText(l, tx, y + .5 - lift + (i - (lines.length - 1) / 2) * fs * 1.02));
        if (p.sub > .02) { g.globalAlpha = p.sub * .66 * open; g.font = `400 ${Math.max(10.5, fs * .78)}px Geist, system-ui, sans-serif`; g.fillText(p.said, tx, y + lift + (lines.length - 1) * fs * .55 + 2); }
      }
      g.globalAlpha = 1; g.letterSpacing = "0px";
    }
    hit(y) { let b = -1, d = Math.max(16, this.step_.x * .55); for (const p of this.p) if (p.vis > .5) { const e = Math.abs(this.yOf(p) - y); if (e < d) { d = e; b = p.i; } } return b; }
    /** «слева, с 0:26»: said under the name of the part pointed at. */
    say(i) {
      const p = this.s.parts[i], live = this.p.find((x) => x.i === i).z, z = live.reduce((a, b) => a + b, 0) > .05 ? live : p.zones, sum = z.reduce((a, b) => a + b, 0) || 1;
      const c = z.reduce((a, v, j) => a + v * X[j], 0) / sum, L = (z[0] + z[1]) / sum, R = (z[3] + z[4]) / sum, side = c < -.2 ? "слева" : c > .2 ? "справа" : "";
      // a sound that fills both sides is never called centred
      const wide = L > .22 && R > .22, where = wide ? "широко" : side || "по центру", first = p.segs[0][0];
      return first > 2 ? `${where}, с ${Math.floor(first / 60)}:${String(Math.floor(first % 60)).padStart(2, "0")}` : where;
    }
  }
  window.Field = Field;
})();
