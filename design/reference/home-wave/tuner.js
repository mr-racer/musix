/* tuner.js — «Моя волна», round 3: one ring around the orb; its names turn with it and the chosen one stands in the window at the
   top. Under it the mood: a word that is lit, with its own wave on a thin line, or under a piece of clear glass. */
{
const WHAT = ['Любимое', 'Микс', 'Давно не слушал', 'Незнакомое'], MOOD = ['Любое', 'Спокойное', 'Бодрое', 'Живой звук'], N = 4, PI = Math.PI, TAU = PI * 2;
const R0 = 95, R1 = 127;                                       // the band, on a 132 dp orb
const HUE = [[350, 318, 20, 335], [285, 262, 318, 300], [195, 165, 232, 210], [250, 225, 275, 205]], TONE_OF = [[.64, .17], [.6, .1], [.69, .215], [.67, .15]];
const NOTES = {
  wave: ['Волна', 'Под кольцом тонкая линия. Над выбранным настроением на ней поднимается своя волна: длинная у спокойного, частая у бодрого, неровная у живого звука. «Любое» оставляет линию ровной.', 'Волну можно вести пальцем вдоль слов или бросить, она докатится до ближайшего.'],
  glass: ['Стекло', 'По словам ездит прозрачное стекло, как в остальном приложении. Под чем оно стоит, то и выбрано.', 'Его тоже можно вести и бросать.'],
};
const P = $('.phone'), orb = $('#orb'), cv = $('#cv'), cx = cv.getContext('2d'), grab = $('#grab'), row = $('#moods'), puck = $('#puck'), cap = $('#capsule'), title = $('#title');
let mode = 'wave', open = false, still = false, what = 1, mood = 0, W = 412, H = 915, scale = 1, held = null, light = false;
const clamp = (x, a = 0, b = 1) => Math.min(b, Math.max(a, x)), mix = (a, b, t) => a + (b - a) * t, mod = (a, n) => ((a % n) + n) % n;
const magnet = (p) => p - .075 * Math.sin(TAU * p), away = (p, i) => mod(p - i + 2, N) - 2;      // how far place i is from the mark, −2…2

class Spring {
  unit = 1; free = false;
  constructor(x, unit = 1) { this.x = this.to = x; this.v = 0; this.unit = unit; this.set(.38, .8); }
  set(resp, damp) { this.k = (TAU / resp) ** 2; this.c = 2 * damp * Math.sqrt(this.k); return this; }
  go(to, v) { this.free = false; this.to = to; if (v !== undefined) this.v = v; if (still) { this.x = to; this.v = 0; } wake(); return this; }
  put(x) { this.free = false; this.x = this.to = x; this.v = 0; wake(); }
  // a ring let go: it runs on, its places pull at it as it passes, and once slow it falls into the nearest one
  spin(v, land) { this.free = true; this.v = v; this.land = land; wake(); }
  step(dt) {
    for (let i = 0; i < 4; i++) { const h = dt / 4;
      if (this.free) { this.v += (-1.55 * this.v - 9 * Math.sin(TAU * this.x)) * h; this.x += this.v * h; if (Math.abs(this.v) < 3.2) { const to = Math.round(this.x + this.v * .12); this.free = false; this.set(.4, .62); this.to = to; this.land(to); } }
      else { this.v += (this.k * (this.to - this.x) - this.c * this.v) * h; this.x += this.v * h; } }
    if (!this.free && Math.abs(this.v) < .002 * this.unit && Math.abs(this.to - this.x) < .001 * this.unit) { this.x = this.to; this.v = 0; return false; } return true;
  }
}
const A = new Spring(1), B = new Spring(0), oy = new Spring(300, 100), grow = new Spring(0), size = new Spring(1), sq = new Spring(0), hold = [new Spring(0), new Spring(0)], capY = new Spring(0, 100);
size.set(.42, .7); sq.set(.34, .32); let warp = 0;
const all = [A, B, oy, grow, size, sq, capY, ...hold];

const VIB = { Notch: 4, Detent: 15, Lift: 9, Confirm: [10, 40, 18], ToggleOn: [12, 30, 10], ToggleOff: 8 }; let vAt = 0, ac = null, chipT = 0;
function feel(name) {
  const t = performance.now(); if (name === 'Notch' && t - vAt < 45) return; vAt = t; try { if (navigator.userActivation?.hasBeenActive) navigator.vibrate?.(VIB[name]); } catch {}
  if (name !== 'Notch') { const c = $('.hchip'); $('span', c).textContent = name; c.classList.add('show'); clearTimeout(chipT); chipT = setTimeout(() => c.classList.remove('show'), 520); }
  if ($('#click').checked) { ac ||= new AudioContext(); const o = ac.createOscillator(), g = ac.createGain(), n = ac.currentTime, soft = name === 'Notch'; o.frequency.setValueAtTime(soft ? 2100 : 950, n); o.frequency.exponentialRampToValueAtTime(soft ? 900 : 240, n + .02); g.gain.setValueAtTime(soft ? .025 : .12, n); g.gain.exponentialRampToValueAtTime(.0001, n + (soft ? .012 : .035)); o.connect(g).connect(ac.destination); o.start(); o.stop(n + .05); }
}

/* the ring takes the hero's own place: between the phrase and the chips */
let G = {};
function measure() {
  const small = matchMedia('(max-width:760px)').matches, fit = $('.fit');
  if (small) { scale = 1; P.style.transform = ''; W = fit.clientWidth; H = fit.clientHeight; } else { W = 412; H = 915; scale = Math.min(1, (fit.clientHeight - 20) / H); P.style.transform = `translateY(10px) scale(${scale})`; }
  P.style.setProperty('--W', W + 'px'); P.style.setProperty('--H', H + 'px'); P.classList.toggle('short', H < 830); P.classList.toggle('narrow', W < 390);
  const v = $('.vibe'), c = $('.chips'), top = v.offsetTop + v.offsetHeight + 6, bot = c.offsetTop - 8, slot = bot - top, mid = (top + bot) / 2, bottom = H - 142;
  const need = 2 * R1 + 70, u = Math.min(1, slot / need, (W - 24) / 280), hs = Math.min(1, (slot - 92) / 132);
  G = { u, mid, bottom, hs, rest: mid - (hs * 132 + 92) / 2 + hs * 66, cy: mid - 35 * u, cx: W / 2 }; G.line = G.cy + (R1 + 27) * u; G.word = G.cy + (R1 + (mode === 'wave' ? 53 : 39)) * u;
  const d = Math.min(3, devicePixelRatio || 1); cv.width = W * d; cv.height = bottom * d; cx.setTransform(d, 0, 0, d, 0, 0); build(); place(false);
}
const orbAt = () => open ? [G.cy, G.u] : [G.rest, G.hs], capAt = () => open ? G.cy + R1 * G.u + 10 : G.rest + G.hs * 66 + 52;
function place(anim) { const [y, s] = orbAt(); if (anim) { oy.set(.46, .8).go(y); size.set(.42, .7).go(s); capY.set(.46, .82).go(capAt()); } else { oy.put(y); size.put(s); capY.put(capAt()); } }
let M = [];                                                            // the four words: middle and half-width of each
function build() {
  $$('.mw', row).forEach((e) => e.remove()); M = MOOD.map((t, i) => { const b = document.createElement('button'); b.className = 'mw'; b.textContent = t; b.setAttribute('role', 'radio'); b.onkeydown = (e) => { if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); setMood(i); } }; row.append(b); return { b, w: b.offsetWidth }; });
  const sum = M.reduce((a, m) => a + m.w, 0), gap = Math.min(30, (W - 48 - sum) / 3); let x = (W - sum - gap * 3) / 2; for (const m of M) { m.x = x + m.w / 2; x += m.w + gap; } row.style.top = G.cy + (R1 + 6) * G.u + 'px'; row.style.height = 74 * G.u + 'px';
}
const along = (p, k) => { const q = clamp(p, 0, 3), i = Math.min(2, Math.floor(q)), over = p - q; return mix(M[i][k], M[i + 1][k], q - i) + (k === 'x' ? over * 60 : 0); };
const whereOf = (x) => { let i = 0; while (i < 2 && x > M[i + 1].x) i++; return i + (x - M[i].x) / (M[i + 1].x - M[i].x); };     // a finger's x as a place among the words
const soft = (p) => { const f = (d) => .3 * (1 - 1 / (1 + d * 1.4)); return p < 0 ? -f(-p) : p > 3 ? 3 + f(p - 3) : p; };
function pick(s, i, cue = 'Detent') { feel(cue); s.set(.5, .72).go(Math.round(s.x - away(s.x, i))); landed(s, i); }
function landed(s, i) { what = mod(i, N); say(); }
function setMood(i, v) { if (i !== mood) feel('ToggleOn'); mood = i; B.set(v === undefined ? .44 : .42, .74).go(i, v); say(); }
function say() {
  const s = [WHAT[what], mood ? MOOD[mood] : ''].filter(Boolean).join(' · '); $('span', cap).textContent = s; cap.setAttribute('aria-label', 'Моя волна: ' + s + (open ? '. Свернуть' : '. Настроить'));
  M.forEach((m, i) => m.b.setAttribute('aria-checked', mood === i));
}
function toggle(on) { if (open === on) return; open = on; P.dataset.mode = on ? 'open' : 'closed'; feel(on ? 'Lift' : 'Confirm'); grow.set(on ? .55 : .3, on ? .72 : 1).go(on ? 1 : 0); place(true); say(); }

const at = (e) => { const r = P.getBoundingClientRect(); return [(e.clientX - r.left) / scale, (e.clientY - r.top) / scale]; };
function start(e, onOrb) {
  const [x, y] = at(e); if (held) return;
  if (onOrb) { held = { tap: true, x, y, id: e.pointerId }; size.set(.2, .8).go(orbAt()[1] * .95); return; }
  if (!open) return;
  const r = Math.hypot(x - G.cx, y - G.cy) / G.u, q = { id: e.pointerId, x, y, x0: x, y0: y, h: [], ang: Math.atan2(y - G.cy, x - G.cx) };
  if (y > G.cy + (R1 + 6) * G.u && y < G.cy + (R1 + 80) * G.u && x > M[0].x - M[0].w && x < M[3].x + M[3].w) { q.m = true; q.off = whereOf(x) - B.x; q.near = Math.abs(q.off) < .6; q.s = B; }
  else if (r > R1 + 16 || r < 62) q.out = true;                                                       // empty space
  else { q.s = A; q.raw = A.x; q.spinning = Math.abs(A.v) > .6; A.put(A.x); hold[0].set(.22, .7).go(1); if (q.spinning) feel('Detent'); }
  held = q;
}
function move(e) {
  const q = held; if (!q || e.pointerId !== q.id) return; const [x, y] = at(e), t = performance.now();
  if (q.tap) { if (Math.hypot(x - q.x, y - q.y) > 10) q.off = true; return; }
  if (Math.hypot(x - (q.x0 ?? q.x), y - (q.y0 ?? q.y)) > 6) q.moved = true;
  if (q.m) { if (!q.moved) return; if (!q.near) { q.off = 0; q.near = true; } const p = soft(whereOf(x) - q.off); q.off *= .9; B.set(.12, 1).go(p); q.h.push([t, p]); while (q.h.length > 2 && t - q.h[0][0] > 90) q.h.shift(); return; }
  if (q.out) return;
  const a = Math.atan2(y - G.cy, x - G.cx); let d = a - q.ang; d = Math.atan2(Math.sin(d), Math.cos(d)); q.ang = a; q.raw -= d / (PI / 2); q.s.x = q.s.to = magnet(q.raw); q.h.push([t, q.s.x]); while (q.h.length > 2 && t - q.h[0][0] > 90) q.h.shift(); wake();
}
function end(e) {
  const q = held; if (!q || e.pointerId !== q.id) return; held = null; const n = performance.now(), h = q.h?.filter((p) => n - p[0] < 110) || [], a = h[0], b = h[h.length - 1], dt = a && b[0] > a[0] ? (b[0] - a[0]) / 1000 : 0, up = e.type === 'pointerup';
  if (q.tap) { size.set(.4, .5).go(orbAt()[1]); if (!q.off && up) { orb.classList.toggle('on'); const on = orb.classList.contains('on'); feel(on ? 'Confirm' : 'ToggleOff'); title.textContent = on ? 'Поток играет' : 'Включить Поток'; } return; }
  if (q.m) { if (!q.moved) { if (up) setMood(clamp(Math.round(whereOf(q.x0)), 0, 3)); return; } const v = dt ? clamp((b[1] - a[1]) / dt, -14, 14) : 0, to = clamp(Math.round(B.x + v * .14), 0, 3); setMood(to, (to === 0 && v < 0) || (to === 3 && v > 0) ? v * .3 : v); return; }
  if (q.out) { if (!q.moved && up) toggle(false); return; }
  hold[0].set(.4, .7).go(0);
  if (!q.moved) { if (q.spinning) { const to = Math.round(q.s.x); q.s.set(.4, .7).go(to); landed(q.s, to); return; }     // a finger stopped it
    pick(A, mod(Math.round(A.x + (q.ang + PI / 2) / (PI / 2)), N)); return; }
  const v = dt ? clamp((b[1] - a[1]) / dt, -26, 26) : 0;
  if (Math.abs(v) > 3.4 && !still) q.s.spin(v, (to) => landed(q.s, to)); else { const to = Math.round(q.s.x + v * .14); q.s.set(.4, .62).go(to, v); landed(q.s, to); }
}
grab.addEventListener('pointerdown', (e) => { grab.setPointerCapture(e.pointerId); start(e, false); }); orb.addEventListener('pointerdown', (e) => { orb.setPointerCapture(e.pointerId); start(e, true); });
for (const el of [grab, orb]) { el.addEventListener('pointermove', move); el.addEventListener('pointerup', end); el.addEventListener('pointercancel', end); }

/* colours: the orb's four, mixed as the ring turns; the mood changes how deep they are */
let C = [], ink = '238,238,243';
const tint = (p, m) => { const q = mod(p, N), i = Math.floor(q) % N, j = (i + 1) % N, t = q - Math.floor(q), b = clamp(m, 0, 3), a = Math.floor(b), n = Math.min(3, a + 1), l = mix(TONE_OF[a][0], TONE_OF[n][0], b - a), c = mix(TONE_OF[a][1], TONE_OF[n][1], b - a); return [0, 1, 2, 3].map((k) => { const h0 = HUE[i][k], d = mod(HUE[j][k] - h0 + 180, 360) - 180; return `oklch(${(l + [0, .08, -.06, .12][k]).toFixed(3)} ${c.toFixed(3)} ${mod(h0 + d * t, 360).toFixed(1)})`; }); };
function colours() { C = tint(A.x, B.x); C.forEach((v, k) => P.style.setProperty('--c' + (k + 1), v)); }

/* the ring: the calm band of round 1 — a sheer strip, two hairlines, notches — with the names standing among the notches */
const X = () => G.cx, Y = () => oy.x;
const adv = new Map();
function engrave(txt, r, mid, px, g, k, dy = 0) {
  const font = `600 ${px}px Geist,system-ui,sans-serif`; cx.font = font; const key = font + txt; let a = adv.get(key); if (!a) { a = [...txt].map((_, i) => cx.measureText(txt.slice(0, i)).width); a.push(cx.measureText(txt).width); adv.set(key, a); }
  const w = a[a.length - 1]; cx.textAlign = 'center'; cx.textBaseline = 'alphabetic'; cx.fillStyle = k > .5 || !light ? `rgba(255,255,255,${(.5 + .5 * k) * g})` : `rgba(34,28,60,${.68 * g})`;
  [...txt].forEach((ch, i) => { const t = mid + ((a[i] + a[i + 1]) / 2 - w / 2) / r; cx.save(); cx.translate(X() + Math.cos(t) * r, Y() + Math.sin(t) * r); cx.rotate(t + PI / 2); cx.fillText(ch, 0, px * .35 + dy); cx.restore(); });
}
const wide = (txt, px) => { cx.font = `600 ${px}px Geist,system-ui,sans-serif`; return cx.measureText(txt).width; };
function ringDraw(g, al) {
  const u = G.u, k = mix(.5, 1, g), p = hold[0].x, r0 = R0 * u * k, r1 = (R1 + 1.6 * p) * u * k, m = (r0 + r1) / 2, w = r1 - r0, turn = -A.x * PI / 2 - PI / 2 + (1 - g) * -1.1, px = 15 * u; if (r0 < 2) return;
  const circle = (r, lw, st) => { cx.lineWidth = lw; cx.strokeStyle = st; cx.beginPath(); cx.arc(X(), Y(), r, 0, TAU); cx.stroke(); };
  circle(m, w, `rgba(${ink},${(.07 + .025 * p) * al})`); circle(r1, 1, `rgba(${ink},${(.17 + .1 * p) * al})`); circle(r0, 1, `rgba(${ink},.13)`.replace('.13', .13 * al));
  const half = WHAT.map((t) => (wide(t, px) / 2 + 8 * u) / m), q = mod(A.x, N), i = Math.floor(q) % N, win = mix(half[i], half[(i + 1) % N], q - Math.floor(q));
  cx.lineCap = 'round'; cx.lineWidth = 1.6;
  for (let j = 0; j < 72; j++) { const at = j / 18, n = Math.round(at) % N, off = (at - Math.round(at)) * PI / 2; if (Math.abs(off) < half[n] + .035) continue; const a = turn + at * PI / 2, up = Math.abs(Math.atan2(Math.sin(a + PI / 2), Math.cos(a + PI / 2))); if (up < win + .1) continue;
    const l = 4.5 * u; cx.strokeStyle = `rgba(${ink},${(.13 + .24 * clamp(1 - up / 1.5)) * al})`; cx.beginPath(); cx.moveTo(X() + Math.cos(a) * (m - l), Y() + Math.sin(a) * (m - l)); cx.lineTo(X() + Math.cos(a) * (m + l), Y() + Math.sin(a) * (m + l)); cx.stroke(); }
  // the window: it is as wide as the word that stands in it
  cx.globalAlpha = al; cx.lineCap = 'round'; cx.lineWidth = w - 8 * u; cx.strokeStyle = C[0]; const e = Math.max(.02, win - (w - 8 * u) / 2 / m + 4 * u / m); cx.beginPath(); cx.arc(X(), Y(), m, -PI / 2 - e, -PI / 2 + e); cx.stroke(); cx.globalAlpha = 1;
  WHAT.forEach((t, j) => engrave(t, m, turn + j * PI / 2, px, al, clamp(1 - Math.abs(away(A.x, j)) * 2.2)));
}
// the four moods as one thin line: it ripples over the chosen word and nowhere else
const SHAPE = [() => 0, (x) => Math.cos(x * .105) * 9, (x) => Math.cos(x * .36) * 10, (x) => Math.cos(x * .47) * (5.2 + 6.4 * Math.cos(x * .17 + .7))];
function moodDraw(g, al) {
  const u = G.u, c = along(B.x, 'x'), hw = along(B.x, 'w') / 2, b = clamp(B.x, 0, 3), i = Math.min(2, Math.floor(b)), t = b - i, dy = (1 - g) * -22, y0 = G.line + dy, moved = Math.min(1, Math.abs(B.v) / 9);
  M.forEach((m, j) => { const n = clamp(1 - Math.abs(B.x - j)); m.b.style.transform = `translate(${m.x - m.w / 2}px,${G.word - G.cy - (R1 + 6) * u + dy - 20}px)`; m.b.style.opacity = al * (.56 + .44 * n); });
  const show = mode === 'glass'; puck.style.opacity = show ? al : 0;
  if (show) { const pw = hw * 2 + 30 + moved * 10; puck.style.width = Math.round(pw) + 'px'; puck.style.transform = `translate(${c - pw / 2}px,${G.word + dy - 19}px) scaleY(${1 - moved * .08})`; return; }
  const x0 = 12, x1 = W - 12, wd = 26 + hw * .55, gr = cx.createLinearGradient(x0, 0, x1, 0);
  for (let k = 0; k <= 32; k++) { const x = mix(x0, x1, k / 32), near = Math.exp(-(((x - c) / (wd * 1.25)) ** 2)), end = clamp(Math.min(x - x0, x1 - x) / 34); gr.addColorStop(k / 32, `rgba(${ink},${(mix(.16, .95, near) * end * al).toFixed(3)})`); }
  cx.strokeStyle = gr; cx.lineWidth = 1.8; cx.lineJoin = cx.lineCap = 'round'; cx.beginPath(); for (let x = x0; x <= x1; x += 1) { const d = x - c, f = Math.exp(-((d / wd) ** 2) * 1.5), h = mix(SHAPE[i](d), SHAPE[i + 1](d), t) * (1 + moved * .5); cx.lineTo(x, y0 - h * f * u * clamp(g)); } cx.stroke();
}
let raf = 0, last = 0, seen = [1, 0, 0, 0];
function wake() { if (!raf) { last = 0; raf = requestAnimationFrame(tick); } }
function tick(t) {
  const dt = last ? Math.min(.032, (t - last) / 1000) : 1 / 60; last = t; let busy = false; for (const s of all) if (s.step(dt)) busy = true;
  if (open) { const now = [Math.round(A.x), Math.round(B.x), Math.floor(A.x * 10)], by = held?.s === A || Math.abs(A.v) > .5; if (by) { if (now[0] !== seen[0]) feel('Detent'); else if (now[2] !== seen[2]) feel('Notch'); } if (held?.m && now[1] !== seen[1]) feel('Detent'); seen = now; }
  colours(); const s = size.x, k = clamp(sq.x, -.16, .16); orb.style.transform = `translate(${W / 2}px,${oy.x}px) rotate(${warp}rad) scale(${s * (1 - k)},${s * (1 + k)}) rotate(${-warp}rad)`; $('.blobs').style.transform = `rotate(${(A.x - 1) * -90}deg)`;
  const g = grow.x, al = clamp(g * 1.25); cx.clearRect(0, 0, W, H); if (g > .002) { ringDraw(g, al); moodDraw(g, al); } else { M.forEach((m) => m.b.style.opacity = 0); puck.style.opacity = 0; }
  title.style.transform = `translateY(${oy.x + s * 66 + 14 + 30 * clamp(g)}px)`; title.style.opacity = clamp(1 - g * 3);
  const show = clamp(1 - g * 2.6); cap.style.transform = `translate(-50%,${capY.x}px)`; cap.style.opacity = show; cap.style.pointerEvents = show > .5 ? '' : 'none';
  raf = busy ? requestAnimationFrame(tick) : 0;
}

function setMode(v) {
  mode = v; $('.pick i').style.transform = `translateX(${v === 'wave' ? 0 : 100}%)`; $$('.pick button').forEach((b) => b.setAttribute('aria-selected', b.dataset.v === v)); P.dataset.v = v; const [h, ...t] = NOTES[v]; $('#note').innerHTML = `<b>${h}</b>` + t.map((x) => `<p>${x}</p>`).join('');
  held = null; A.put(what); B.put(mood); measure(); say(); wake();
}
$$('.pick button').forEach((b) => b.onclick = () => setMode(b.dataset.v)); cap.onclick = () => toggle(!open);
$('#light').onchange = (e) => { light = e.target.checked; P.dataset.theme = light ? 'light' : 'dark'; ink = light ? '22,22,32' : '238,238,243'; wake(); };
$('#still').onchange = (e) => { still = e.target.checked; P.classList.toggle('still', still); };
$('#full').onclick = () => document.fullscreenElement ? document.exitFullscreen() : document.documentElement.requestFullscreen?.().catch(() => {});
if (matchMedia('(prefers-reduced-motion:reduce)').matches) { $('#still').checked = still = true; P.classList.add('still'); }
addEventListener('keydown', (e) => { if (!open) return; const d = { ArrowLeft: [A, what, -1], ArrowRight: [A, what, 1], ArrowUp: [B, mood, -1], ArrowDown: [B, mood, 1] }[e.key]; if (e.key === 'Escape') toggle(false); if (d) { e.preventDefault(); const to = mod(d[1] + d[2], N); if (d[0] === B) setMood(clamp(d[1] + d[2], 0, 3)); else pick(A, to); } });
const seenSize = new ResizeObserver(measure); setMode('wave'); seenSize.observe($('.fit')); document.fonts.ready.then(() => { adv.clear(); measure(); });
}
