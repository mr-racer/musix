/* icons of the app, then the shared layer of the earlier mocks */
const ICONS={"Grid":{"d":["M4 4h6v6H4z","M14 4h6v6h-6z","M4 14h6v6H4z","M14 14h6v6h-6z"],"w":1.8,"fill":[]},"Clock":{"d":["M3,12a9,9 0 1,0 18,0a9,9 0 1,0 -18,0","M12 7v5l3 2"],"w":1.8,"fill":[]},"List":{"d":["M8 6h13","M8 12h13","M8 18h13","M3.5 6h.01","M3.5 12h.01","M3.5 18h.01"],"w":1.9,"fill":[]},"Bars":{"d":["M6 20v-7","M12 20V5","M18 20v-10"],"w":2,"fill":[]},"Home":{"d":["M3 11.5 12 4l9 7.5","M5 10v10h14V10"],"w":1.8,"fill":[]},"Assistant":{"d":["M5,12a7,7 0 1,0 14,0a7,7 0 1,0 -14,0","M8.6 13.4c1.6 1.1 3.4-.7 4.8.4","M9.2 9.6c1.3.9 2.6-.4 3.9.2","M19.6 5.2 20 4l.4 1.2 1.2.4-1.2.4-.4 1.2-.4-1.2-1.2-.4z"],"w":1.8,"fill":[]},"Library":{"d":["M3,5a9,3 0 1,0 18,0a9,3 0 1,0 -18,0","M3 5v14c0 1.66 4.03 3 9 3s9-1.34 9-3V5","M3 12c0 1.66 4.03 3 9 3s9-1.34 9-3"],"w":1.8,"fill":[]},"Star":{"d":["M12 2 15 8l6 1-4.5 4.5L18 20l-6-3-6 3 1.5-6.5L3 9l6-1z"],"w":1.8,"fill":[]},"Quiz":{"d":["M21 12a8 8 0 1 1-3.1-6.3","M9.6 9.4a2.6 2.6 0 1 1 3.3 3.1c-.7.3-1.1.9-1.1 1.7","M10.8,17.4a1,1 0 1,0 2,0a1,1 0 1,0 -2,0"],"w":1.8,"fill":[2]},"Search":{"d":["M3,11a8,8 0 1,0 16,0a8,8 0 1,0 -16,0","m21 21-4.35-4.35"],"w":2,"fill":[]},"ChevronDown":{"d":["m6 9 6 6 6-6"],"w":2,"fill":[]},"ChevronLeft":{"d":["m15 18-6-6 6-6"],"w":2,"fill":[]},"ChevronRight":{"d":["m9 18 6-6-6-6"],"w":2,"fill":[]},"Plus":{"d":["M12 5v14","M5 12h14"],"w":2,"fill":[]},"Lyrics":{"d":["M4 7h16","M4 12h16","M4 17h10"],"w":2,"fill":[]},"Shuffle":{"d":["M16 3h5v5","M4 20 21 3","M21 16v5h-5","m15 15 6 6","m4 4 5 5"],"w":2,"fill":[]},"Fire":{"d":["M8.5 14.5A2.5 2.5 0 0 0 11 12c0-1.38-.5-2-1-3-1.072-2.143-.224-4.054 2-6 .5 2.5 2 4.9 4 6.5 2 1.6 3 3.5 3 5.5a7 7 0 1 1-14 0c0-1.153.433-2.294 1-3a2.5 2.5 0 0 0 2.5 2.5z"],"w":2,"fill":[]},"Water":{"d":["M12 22a7 7 0 0 0 7-7c0-2-1-3.9-3-5.5s-3.5-4-4-6.5c-.5 2.5-2 4.9-4 6.5C6 11.1 5 13 5 15a7 7 0 0 0 7 7z"],"w":2,"fill":[]},"Sparkles":{"d":["M12 2.5l1.6 4.4L18 8.5l-4.4 1.6L12 14.5l-1.6-4.4L6 8.5l4.4-1.6L12 2.5zM18.5 13l.95 2.6L22 16.5l-2.55.9L18.5 20l-.95-2.6L15 16.5l2.55-.9L18.5 13zM5.5 13l.95 2.6L9 16.5l-2.55.9L5.5 20l-.95-2.6L2 16.5l2.55-.9L5.5 13z"],"w":1.8,"fill":[0]},"QueueNext":{"d":["M3 6h12","M3 12h12","M3 18h8","M18 15v6","M15 18h6"],"w":2,"fill":[]},"Play":{"d":["M7 4.5v15l12.5-7.5z"],"w":1.8,"fill":[0]},"Pause":{"d":["M6 4h4v16H6z","M14 4h4v16h-4z"],"w":1.8,"fill":[0,1]},"Next":{"d":["M5 4.5v15l11-7.5z","M18 4.5v15"],"w":2.2,"fill":[0]},"Prev":{"d":["M19 4.5v15L8 12z","M6 4.5v15"],"w":2.2,"fill":[0]},"Close":{"d":["M18 6 6 18","M6 6l12 12"],"w":2,"fill":[]},"Drag":{"d":["M9 6h.01","M15 6h.01","M9 12h.01","M15 12h.01","M9 18h.01","M15 18h.01"],"w":3,"fill":[]},"Settings":{"d":["M9,12a3,3 0 1,0 6,0a3,3 0 1,0 -6,0","M19.4 15a1.65 1.65 0 0 0 .33 1.82l.06.06a2 2 0 0 1-2.83 2.83l-.06-.06a1.65 1.65 0 0 0-1.82-.33 1.65 1.65 0 0 0-1 1.51V21a2 2 0 0 1-4 0v-.09A1.65 1.65 0 0 0 9 19.4a1.65 1.65 0 0 0-1.82.33l-.06.06a2 2 0 0 1-2.83-2.83l.06-.06A1.65 1.65 0 0 0 4.68 15a1.65 1.65 0 0 0-1.51-1H3a2 2 0 0 1 0-4h.09A1.65 1.65 0 0 0 4.6 9a1.65 1.65 0 0 0-.33-1.82l-.06-.06a2 2 0 0 1 2.83-2.83l.06.06A1.65 1.65 0 0 0 9 4.68a1.65 1.65 0 0 0 1-1.51V3a2 2 0 0 1 4 0v.09a1.65 1.65 0 0 0 1 1.51 1.65 1.65 0 0 0 1.82-.33l.06-.06a2 2 0 0 1 2.83 2.83l-.06.06A1.65 1.65 0 0 0 19.4 9a1.65 1.65 0 0 0 1.51 1H21a2 2 0 0 1 0 4h-.09a1.65 1.65 0 0 0-1.51 1z"],"w":1.8,"fill":[]},"Player":{"d":["M3,12a9,9 0 1,0 18,0a9,9 0 1,0 -18,0","M10,12a2,2 0 1,0 4,0a2,2 0 1,0 -4,0"],"w":1.8,"fill":[]},"Shield":{"d":["M12 3 4.5 6v6c0 4.6 3.2 7.9 7.5 9 4.3-1.1 7.5-4.4 7.5-9V6z","m9 12 2 2 4-4"],"w":1.8,"fill":[]},"Upload":{"d":["M12 16V4","m7 9 5-5 5 5","M4 20h16"],"w":1.9,"fill":[]},"Volume":{"d":["M11 5 6 9H3v6h3l5 4z","M15.5 8.5a5 5 0 0 1 0 7","M18.5 5.5a9 9 0 0 1 0 13"],"w":1.8,"fill":[]},"Trash":{"d":["M3 6h18","M8 6V4h8v2","M6 6l1 14h10l1-14"],"w":1.8,"fill":[]},"Copy":{"d":["M9 9h11v11H9z","M5 15H4V4h11v1"],"w":1.8,"fill":[]},"Devices":{"d":["M3 5h10v14H3z","M6.5,14.5a1.5,1.5 0 1,0 3,0a1.5,1.5 0 1,0 -3,0","M7 8.5h2","M16 9h5v10h-5z","M18.5 16.5h.01"],"w":1.8,"fill":[]},"Phone":{"d":["M8 2.5h8a1.5 1.5 0 0 1 1.5 1.5v16a1.5 1.5 0 0 1-1.5 1.5H8A1.5 1.5 0 0 1 6.5 20V4A1.5 1.5 0 0 1 8 2.5z","M10.5 18.5h3"],"w":1.8,"fill":[]},"Browser":{"d":["M4 4.5h16a1.5 1.5 0 0 1 1.5 1.5v12a1.5 1.5 0 0 1-1.5 1.5H4A1.5 1.5 0 0 1 2.5 18V6A1.5 1.5 0 0 1 4 4.5z","M2.5 9h19","M5.5 6.8h.01","M8 6.8h.01"],"w":1.8,"fill":[]},"Monitor":{"d":["M4 3.5h16a1.5 1.5 0 0 1 1.5 1.5v10a1.5 1.5 0 0 1-1.5 1.5H4A1.5 1.5 0 0 1 2.5 15V5A1.5 1.5 0 0 1 4 3.5z","M12 16.5v4","M8 20.5h8"],"w":1.8,"fill":[]},"Refresh":{"d":["M20 11a8 8 0 0 0-14.6-4.5L4 8","M4 3.5V8h4.5","M4 13a8 8 0 0 0 14.6 4.5L20 16","M20 20.5V16h-4.5"],"w":1.9,"fill":[]},"Check":{"d":["M5 12.5 10 17.5 19 7"],"w":2.2,"fill":[]},"Key":{"d":["M4,15a4,4 0 1,0 8,0a4,4 0 1,0 -8,0","M11 12 20 3","M17 6l3 3","M14.5 8.5l2 2"],"w":1.8,"fill":[]},"Download":{"d":["M12 4v11","m7 10 5 5 5-5","M5 20h14"],"w":1.9,"fill":[]},"Retry":{"d":["M4 12a8 8 0 1 0 2.4-5.7L4 8.5","M4 4v4.5h4.5"],"w":2,"fill":[]}};
// kit.js — the shared layer of the mock, under the names it will have in core/designsystem.
// The base (frame loop, Spring, icons, toasts, MorphMenu, PageFocus) is the artist + album round's kit.js;
// dragScroll gained a hand-over for a second finger (the pinch) and the pull at the top (search).
const $ = (s, r = document) => r.querySelector(s);
const $$ = (s, r = document) => [...r.querySelectorAll(s)];
const phone = $('#phone');
const clamp = (v, a = 0, b = 1) => Math.min(b, Math.max(a, v));
const lerp = (a, b, t) => a + (b - a) * t;
const fmt = (s) => { s = Math.max(0, Math.round(s)); return Math.floor(s / 60) + ':' + String(s % 60).padStart(2, '0'); };
const esc = (s) => String(s ?? '').replace(/[&<>"]/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' }[c]));
const still = () => phone.classList.contains('still') || matchMedia('(prefers-reduced-motion: reduce)').matches;
const plural = (n, one, few, many) => { const a = Math.abs(n) % 100, b = a % 10; return a > 10 && a < 20 ? many : b > 1 && b < 5 ? few : b === 1 ? one : many; };
const nf = (n) => Math.round(n).toLocaleString('ru-RU');
const M = { W: 412, H: 915 };

/* ---- one frame loop; nothing runs while nothing moves (the «0 кадров в покое» rule) ---- */
const live = new Set();
let rafId = 0, lastT = 0;
const meterEl = $('#rvMeter');
let fpsN = 0, fpsT = 0, fpsLast = 0, fpsWorst = 0;
function frame(now) {
  const raw = now - lastT, dt = Math.min(0.034, raw / 1000) || 0.016;
  lastT = now;
  for (const f of live) if (f(dt, now) === false) live.delete(f);
  rafId = live.size ? requestAnimationFrame(frame) : 0;
  fpsN++; if (raw < 200) fpsWorst = Math.max(fpsWorst, raw);
  if (now - fpsT >= 500) { fpsLast = Math.round(fpsN * 1000 / (now - fpsT)); setMeter(fpsWorst); fpsN = 0; fpsT = now; fpsWorst = 0; }
  if (!rafId) setMeter();
}
function run(f) {
  live.add(f);
  if (!rafId) { lastT = fpsT = performance.now(); fpsN = 0; fpsWorst = 0; rafId = requestAnimationFrame(frame); setMeter(); }
  return () => live.delete(f);
}
function setMeter(worst) {
  if (!meterEl) return;
  meterEl.classList.toggle('on', !!rafId);
  meterEl.lastElementChild.textContent = rafId ? `Кадры: ${fpsLast || '…'} в секунду${worst ? ` · худший ${worst.toFixed(1)} мс` : ''}` : `Кадры: покой${fpsLast ? ` · было ${fpsLast} в секунду` : ''}`;
}

/* ---- a spring that is re-targeted from where it is, with the velocity it has ---- */
class Spring {
  constructor(v = 0, { k = 240, c = 25, m = 1.15, eps = 0.01 } = {}, on = null) {
    Object.assign(this, { v, to: v, vel: 0, k, c, m, eps, on, alive: false });
    this.step = this.step.bind(this);
  }
  set(to, vel) {
    this.to = to;
    if (vel != null) this.vel = vel;
    if (still()) return this.snap(to);
    if (!this.alive) { this.alive = true; run(this.step); }
    return this;
  }
  snap(v) { this.v = this.to = v; this.vel = 0; this.alive = false; this.on && this.on(v, this); const d = this.done; if (d) { this.done = null; d(); } return this; }
  step(dt) {
    if (!this.alive) return false;
    let t = dt;
    while (t > 0) {
      const h = Math.min(0.004, t); t -= h;
      const a = (-this.k * (this.v - this.to) - this.c * this.vel) / this.m;
      this.vel += a * h; this.v += this.vel * h;
    }
    if (Math.abs(this.v - this.to) < this.eps && Math.abs(this.vel) < this.eps * 20) {
      this.v = this.to; this.vel = 0; this.alive = false; this.on && this.on(this.v, this);
      const d = this.done; if (d) { this.done = null; d(); }
      return false;
    }
    this.on && this.on(this.v, this);
  }
}
// MusixSprings: a response (s) and a damping ratio; 1.0 = no bounce
const SPR = (resp, z = 1) => { const w = (2 * Math.PI) / resp; return { k: w * w, c: 2 * z * w, m: 1 }; };
const MENU = { k: 320, c: 32, m: 1 };
const SNAP = SPR(0.22, 0.85);
const FLIGHT = SPR(0.42);
const REFLOW = SPR(0.4, 0.84);       // the wall settling on its new column count: a hair of bounce
const project = (v, rate = 0.998) => (v / 1000) * rate / (1 - rate);
const rubber = (over, dim, c = 0.55) => (over * dim * c) / (dim + c * Math.abs(over));

function tracker() {
  let pts = [];
  return {
    add(x, y) { const t = performance.now(); pts.push({ x, y, t }); while (pts.length > 2 && t - pts[0].t > 90) pts.shift(); },
    vel() {
      if (pts.length < 2) return { x: 0, y: 0 };
      const a = pts[0], b = pts[pts.length - 1], dt = Math.max(1, b.t - a.t) / 1000;
      if (performance.now() - b.t > 80) return { x: 0, y: 0 };
      return { x: (b.x - a.x) / dt, y: (b.y - a.y) / dt };
    },
  };
}

/* ---- icons: the app's own set (web/src/ui/icons.tsx) ---- */
function icon(name, cls = 'ic') {
  const def = ICONS[name];
  if (!def) return '';
  return `<svg class="${cls}" viewBox="0 0 24 24" aria-hidden="true">` + def.d.map((d, i) =>
    def.fill.includes(i) ? `<path d="${d}" fill="currentColor" stroke="none"/>` : `<path d="${d}" stroke-width="${def.w}"/>`).join('') + '</svg>';
}
function paintIcons(root = document) { for (const el of $$('[data-icon]', root)) { el.insertAdjacentHTML('afterbegin', icon(el.dataset.icon)); el.removeAttribute('data-icon'); } }
const PLAY = '<svg class="pp" viewBox="0 0 24 24"><path d="M7 4.5v15l12.5-7.5z"/></svg>';
const PAUSE = '<svg class="pp" viewBox="0 0 24 24"><path d="M6 4h4v16H6zM14 4h4v16h-4z"/></svg>';
const NOTE = '<svg viewBox="0 0 24 24"><path d="M10 17.5a3 3 0 1 1-2-2.83V5l10-2v11.5a3 3 0 1 1-2-2.83V7.4l-6 1.2z"/></svg>';

/* ---- toasts: a stack of up to three over the mini player, 4 s, an action ---- */
const toastsEl = $('#toasts');
function toast(text, action, onAction) {
  const el = document.createElement('div');
  el.className = 'toast';
  el.innerHTML = `<span>${esc(text)}</span>` + (action ? `<button>${esc(action)}</button>` : '');
  toastsEl.append(el);
  const all = $$('.toast:not(.out)', toastsEl);
  all.forEach((t, i) => { const d = all.length - 1 - i; t.style.transform = d ? `translateY(${-d * 9}px) scale(${1 - d * 0.06})` : ''; t.style.opacity = d > 2 ? 0 : ''; });
  let timer = setTimeout(close, 3600);
  function close() { el.classList.add('out'); setTimeout(() => el.remove(), 240); }
  // held under the finger; let go anywhere (the pointer may leave the toast) and it goes on its way
  el.addEventListener('pointerdown', () => {
    clearTimeout(timer);
    addEventListener('pointerup', () => { timer = setTimeout(close, 1600); }, { once: true, capture: true });
  });
  if (action) el.lastElementChild.addEventListener('click', () => { onAction && onAction(); close(); });
  return close;
}

/* cascade: a short ladder of rises, the whole ladder ≤ 216 ms */
function cascade(nodes, { delay = 0, step = 24, by = 10, dur = 420 } = {}) {
  if (still()) return;
  const n = Math.min(nodes.length, 10), s = n > 1 ? Math.min(step, 216 / (n - 1)) : 0;
  nodes.slice(0, n).forEach((el, i) => el.animate([{ opacity: 0, transform: `translateY(${by}px)` }, { opacity: 1, transform: 'none' }], { duration: dur, delay: delay + i * s, easing: 'cubic-bezier(.22,.9,.3,1)', fill: 'backwards' }));
}
const cap = (node, id) => { try { node.setPointerCapture(id); } catch (e) { /* the pointer is already gone */ } };
// the phone is drawn scaled on a small desktop window: pointer deltas and rects are divided by this
let zoom = 1;
function box(el) {
  const p = phone.getBoundingClientRect(), r = el.getBoundingClientRect();
  return { x: (r.left - p.left) / zoom, y: (r.top - p.top) / zoom, w: r.width / zoom, h: r.height / zoom };
}
const local = (e) => { const p = phone.getBoundingClientRect(); return { x: (e.clientX - p.left) / zoom, y: (e.clientY - p.top) / zoom }; };

/* ---------------- dragScroll: a list under a finger ----------------
   The phone keeps touch-action:none, so a mouse on a desktop scrolls like a finger: the content follows,
   a flick glides on (Apple's 0.998), the edges stretch and spring back. A tap stays a click: the pointer
   is captured only after 10 px. With onPull a downward drag at the top is handed over (pull to search).
   A second finger ends the scroll at once: cancel() is the pinch's hand-over. */
function dragScroll(sc, { onPull = null, stretch = true, onScroll = null } = {}) {
  const inner = () => sc.firstElementChild || sc;
  let g = null, glide = null, over = 0;
  const overS = new Spring(0, SNAP, (v) => setOver(v));
  const max = () => sc.scrollHeight - sc.clientHeight;
  sc.addEventListener('pointerdown', (e) => {
    if (e.button > 0 || g) return;
    if (glide) { glide(); glide = null; }
    overS.alive = false;
    g = { id: e.pointerId, x0: e.clientX, y0: e.clientY, top0: sc.scrollTop, on: false, pull: false, tk: tracker(), over0: over };
    g.tk.add(e.clientX / zoom, e.clientY / zoom);
  });
  sc.addEventListener('pointermove', (e) => {
    if (!g || g.id !== e.pointerId) return;
    const dx = (e.clientX - g.x0) / zoom, dy = (e.clientY - g.y0) / zoom;
    g.tk.add(e.clientX / zoom, e.clientY / zoom);
    if (!g.on) {
      if (Math.hypot(dx, dy) < 10) return;
      if (Math.abs(dx) > Math.abs(dy) * 1.2) { g = null; return; }
      g.on = true; g.slop = Math.sign(dy) * 10; cap(sc, e.pointerId);
      sc.dispatchEvent(new CustomEvent('dragstart-mx', { bubbles: true }));
      g.pull = !!onPull && sc.scrollTop <= 0 && dy > 0 && Math.abs(over) < 1;
      if (g.pull) onPull.start();
    }
    const d = dy - g.slop;
    if (g.pull) { const p = Math.max(0, d); setOver(rubber(p, M.H, 0.5)); onPull.move(p); return; }
    const pos = g.top0 - d - g.over0, m = max();
    if (pos < 0) { sc.scrollTop = 0; setOver(stretch ? rubber(-pos, M.H) : 0); }
    else if (pos > m) { sc.scrollTop = m; setOver(stretch ? -rubber(pos - m, M.H) : 0); }
    else { sc.scrollTop = pos; setOver(0); }
  });
  const end = (e) => {
    if (!g || g.id !== e.pointerId) return;
    const was = g; g = null;
    if (!was.on) return;
    const v = was.tk.vel().y;
    if (was.pull) { onPull.end(Math.max(0, (e.clientY - was.y0) / zoom - was.slop), v); overS.v = over; overS.set(0, 0); return; }
    if (Math.abs(over) > 0.5) { overS.v = over; overS.set(0, v * 0.6); return; }
    let vel = -v;
    if (Math.abs(vel) < 60 || still()) return;
    glide = run((dt) => {
      vel *= Math.pow(0.998, dt * 1000);
      const m = max(), next = sc.scrollTop + vel * dt;
      if (next <= 0 || next >= m) {
        sc.scrollTop = clamp(next, 0, m);
        if (stretch) { overS.v = 0; overS.set(0, next <= 0 ? Math.abs(vel) * 0.5 : -Math.abs(vel) * 0.5); }
        glide = null; return false;
      }
      sc.scrollTop = next;
      if (Math.abs(vel) < 12) { glide = null; return false; }
    });
  };
  function setOver(v) { over = v; overS.v = v; inner().style.transform = Math.abs(v) > 0.05 ? `translateY(${v.toFixed(1)}px)` : ''; onScroll && onScroll(); }
  sc.addEventListener('pointerup', end); sc.addEventListener('pointercancel', end);
  if (onScroll) sc.addEventListener('scroll', onScroll, { passive: true });
  return {
    stop() { if (glide) { glide(); glide = null; } },
    cancel() { if (g && g.pull) onPull.end(0, 0); g = null; if (glide) { glide(); glide = null; } if (Math.abs(over) > 0.5) overS.set(0); },
    get busy() { return !!(g && g.on) || !!glide; },
    get over() { return over; },
    /** a glide to a place (the tab tapped again: to the top) */
    to(y) {
      if (glide) { glide(); glide = null; }
      if (still()) { sc.scrollTop = y; return; }
      const s = new Spring(sc.scrollTop, SPR(0.5), (v) => { sc.scrollTop = v; });
      s.set(y);
    },
  };
}

/* ---------------- MorphMenu: a panel that grows out of what was touched ----------------
   from a button: the panel opens out of the button's box (a clip that grows, radius from the button's);
   from a block (container transform): the block itself becomes the panel, its face fades in t 0–0.3. */
const menuEl = $('#menu'), menuIn = $('#menuIn'), mscrim = $('#mscrim');
const mn = { open: false, r: null, onClose: null, r0: 20, src: null };
const mm = new Spring(0, MENU, (v) => {
  if (!mn.r) return;
  const t = Math.max(0, v), q = 1 - t, R = mn.r, r = lerp(mn.r0, 24, clamp(t));
  menuEl.style.clipPath = `inset(${(R.t * q).toFixed(1)}px ${(R.r * q).toFixed(1)}px ${(R.b * q).toFixed(1)}px ${(R.l * q).toFixed(1)}px round ${r.toFixed(1)}px)`;
  menuIn.style.opacity = clamp((t - 0.3) / 0.4).toFixed(3);
  mscrim.style.opacity = (clamp(t) * mn.dim).toFixed(3);
  menuEl.style.opacity = clamp(t * 6).toFixed(3);
  if (mn.src) mn.src.style.opacity = t > 0.02 ? '0' : '';
});
/** openMorph(src, html, { glass, width, place(b, w, h) → {x, y}, dim, block, onOpen(root), onClose }) */
function openMorph(src, html, opt = {}) {
  if (mn.open) closeMorph(true);
  menuIn.innerHTML = html; paintIcons(menuIn);
  menuEl.className = 'menu live' + (opt.glass ? ' lg ' + opt.glass : '');
  menuEl.style.width = (opt.width || 280) + 'px';
  menuEl.style.clipPath = 'inset(50%)';
  const b = box(src), mw = menuEl.offsetWidth, mh = menuEl.offsetHeight;
  const p = opt.place ? opt.place(b, mw, mh) : { x: clamp(b.x + b.w - mw, 10, M.W - mw - 10), y: clamp(b.y, 40, M.H - mh - 10) };
  menuEl.style.left = p.x + 'px'; menuEl.style.top = p.y + 'px';
  const ins = (v) => Math.max(0, v);
  mn.r = { t: ins(b.y - p.y), l: ins(b.x - p.x), r: ins(p.x + mw - (b.x + b.w)), b: ins(p.y + mh - (b.y + b.h)) };
  mn.r0 = opt.block ? (opt.r0 ?? 20) : Math.min(b.h / 2, 24); mn.dim = opt.dim ?? 0.24; mn.onClose = opt.onClose || null;
  mn.src = opt.block ? src : null;
  mscrim.classList.add('on');
  mn.open = true; mm.done = null; mm.set(1);
  opt.onOpen && opt.onOpen(menuIn);
}
function closeMorph(now = false) {
  if (!mn.open) return; mn.open = false;
  mscrim.classList.remove('on');
  const f = mn.onClose; mn.onClose = null; f && f();
  const src = mn.src;
  mm.done = () => { menuEl.classList.remove('live'); menuIn.innerHTML = ''; if (src) src.style.opacity = ''; mn.src = null; };
  if (now) mm.snap(0); else mm.set(0);
}
mscrim.addEventListener('click', () => closeMorph());

/* ---------------- PageFocus: the shell's change of page, as on the web, with the blur ----------------
   axis 'z': forward the old page steps back into the blur, the new one comes out of it; back — the other way.
   axis 'x' (the library's tabs are a row, 30 px): the old one drifts against the direction and blurs. */
function pageFocus(from, to, { back = false, axis = 'z', dir = 1, dur = 380, keep = false } = {}) {
  to.hidden = false; to.style.visibility = '';
  if (!from || from === to) return;
  if (still()) { if (!keep) from.hidden = true; else from.style.visibility = 'hidden'; return; }
  const out = axis === 'x' ? `translateX(${-dir * 30}px)` : `scale(${back ? 1.035 : 0.965})`;
  const inn = axis === 'x' ? `translateX(${dir * 30}px)` : `scale(${back ? 0.965 : 1.035})`;
  from.style.zIndex = 1; to.style.zIndex = 2;
  from.animate([{ opacity: 1, transform: 'none', filter: 'blur(0)' }, { opacity: 0, transform: out, filter: 'blur(8px)' }], { duration: 200, easing: 'cubic-bezier(.4,0,1,1)', fill: 'forwards' })
    .onfinish = (e) => { if (keep) from.style.visibility = 'hidden'; else from.hidden = true; from.style.zIndex = ''; e.target.cancel(); };
  to.style.visibility = '';
  to.animate([{ opacity: 0, transform: inn, filter: 'blur(8px)' }, { opacity: 1, transform: 'none', filter: 'blur(0)' }], { duration: dur, delay: 70, easing: 'cubic-bezier(.22,.9,.3,1)', fill: 'backwards' })
    .onfinish = () => { to.style.zIndex = ''; };
}

/* ---------------- TrackRow (stub pages) ---------------- */
function trackRow(t, { no = '', sub = '', art = '' } = {}) {
  return `<div class="trow${art ? ' two' : ''}" role="button" tabindex="0">`
    + (art ? `<span class="art"><img src="${art}" alt="" loading="lazy"></span>` : `<span class="no">${no}</span>`)
    + `<span class="tt"><b>${esc(t.t)}</b>${sub ? `<small>${esc(sub)}</small>` : ''}</span><span class="d">${fmt(t.d)}</span></div>`;
}
