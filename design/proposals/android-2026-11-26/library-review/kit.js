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
  function setOver(v) { over = v; overS.v = v; inner().style.transform = Math.abs(v) > 0.05 ? `translateY(${v.toFixed(1)}px)` : ''; }
  sc.addEventListener('pointerup', end); sc.addEventListener('pointercancel', end);
  if (onScroll) sc.addEventListener('scroll', onScroll, { passive: true });
  return {
    stop() { if (glide) { glide(); glide = null; } },
    cancel() { if (g && g.pull) onPull.end(0, 0); g = null; if (glide) { glide(); glide = null; } if (Math.abs(over) > 0.5) overS.set(0); },
    get busy() { return !!(g && g.on) || !!glide; },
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
