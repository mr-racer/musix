// shelf.js — «Полка»: five albums for what is playing now; «История»: what has been playing, by sittings.
const NEW = DATA.next, CV = (k, big) => k ? `c/${k.slice(0, 10)}-${big ? 512 : 256}.webp` : '';
const tint = (k) => { const p = NEW.pal[k] || {}; return phone.dataset.theme === 'light' ? (p.l || '#6a5acd') : (p.d || '#8f8cff'); };
const hm = (t) => new Date((t + 10800) * 1000).toISOString().slice(11, 16);
const dayKey = (t) => new Date((t + 10800) * 1000).toISOString().slice(0, 10);
const LAST = dayKey(NEW.history[0].from);
const dayName = (k) => { const d = Math.round((new Date(LAST) - new Date(k)) / 864e5); return d === 0 ? 'Сегодня' : d === 1 ? 'Вчера' : new Date(k + 'T12:00').toLocaleDateString('ru-RU', { day: 'numeric', month: 'long' }); };
const mosaicOf = (tr) => { const u = [...new Set(tr.map((t) => t.img).filter(Boolean))]; const n = u.length >= 4 ? 4 : 1; return `<span class="mosaic${n === 1 ? ' one' : ''}">${u.slice(0, n).map((i) => `<img src="${CV(i)}" alt="" loading="lazy">`).join('')}</span>`; };

const SH = { k: 0, i: [0, 0, 0], el: null, state: 'fresh', read: new Set() };
const libTab = $('.tab[data-t=library]'); libTab.insertAdjacentHTML('beforeend', '<i class="fresh"></i>');
$('#tabbar').insertAdjacentHTML('beforebegin', '<div class="mono-bg lg deep"></div>');

/* CoverStack with one cover standing out at rest: `selected` is the only thing added to the showcase's component */
function coverStack(host, items, selected, { onSelect, onOpen }) {
  const n = items.length, SZ = NEWTOP ? 124 : 164;
  host.innerHTML = items.map((x) => `<div class="cs-card" role="button" aria-label="${esc(x.t)}, ${esc(x.ar)}"><img src="${CV(x.img, true)}" alt="" draggable="false"></div>`).join('');
  const cards = [...host.children], lift = cards.map((_, i) => new Spring(i === selected ? 1 : 0, { ...SPR(0.3, 0.86), eps: 0.001 }, draw));
  let sel = selected, held = -1, g = null;
  const step = () => Math.min(SZ * 0.72, (host.clientWidth - SZ) / (n - 1));
  const at = (x) => { const s = step(); if (x >= sel * s && x <= sel * s + SZ && held < 0) return sel; return clamp(Math.floor(x / s), 0, n - 1); };
  function draw() {
    const st = step(), hi = held >= 0 ? held : sel, top = Math.max(...lift.map((s) => s.v));
    cards.forEach((c, i) => {
      const v = lift[i].v, side = i < hi ? -1 : i > hi ? 1 : 0;
      const spread = side * Math.min(14, st * 0.4) * top, tilt = (i - (n - 1) / 2) * 1.1;
      // the ends must not leave the page: the stack makes way inwards only as far as the edges
      const x = clamp(i * st + spread, 0, (n - 1) * st);
      c.style.transform = `translate(${x.toFixed(2)}px,${((NEWTOP ? -9 : -16) * v).toFixed(2)}px) rotate(${(tilt * (1 - v)).toFixed(2)}deg) scale(${(1 + 0.08 * v).toFixed(4)})`;
      c.style.zIndex = i === hi ? 50 : 20 - Math.abs(i - hi);
      c.style.setProperty('--dim', (0.34 * (1 - v)).toFixed(3));
    });
  }
  const go = (i) => { lift.forEach((s, j) => s.set(j === i ? 1 : 0)); draw(); };
  const X = (e) => (e.clientX - host.getBoundingClientRect().left) / zoom;
  host.onpointerdown = (e) => { if (e.button > 0) return; g = { x: e.clientX, y: e.clientY, id: e.pointerId, was: sel, i: at(X(e)), mine: false }; };
  host.onpointermove = (e) => {
    if (!g || g.id !== e.pointerId) return;
    const dx = (e.clientX - g.x) / zoom, dy = (e.clientY - g.y) / zoom;
    if (!g.mine) { if (Math.abs(dy) > 9 && Math.abs(dy) > Math.abs(dx)) { g = null; return; } if (Math.abs(dx) < 8) return; g.mine = true; cap(host, e.pointerId); }
    const s = step(), i = clamp(Math.floor((X(e) - (SZ - s) / 2) / s), 0, n - 1);
    if (i !== held) { held = i; vib('Turn'); go(i); onSelect(i); sel = i; }
  };
  const up = (e) => {
    if (!g || g.id !== e.pointerId) return; const was = g; g = null; held = -1;
    if (was.mine || e.type !== 'pointerup') { draw(); return; }
    if (was.i === sel) { onOpen(sel, cards[sel]); return; }
    sel = was.i; vib('Turn'); go(sel); onSelect(sel);
  };
  host.onpointerup = up; host.onpointercancel = up;
  host.tabIndex = 0;
  host.onkeydown = (e) => { const d = e.key === 'ArrowRight' ? 1 : e.key === 'ArrowLeft' ? -1 : 0; if (d) { sel = clamp(sel + d, 0, n - 1); go(sel); onSelect(sel); } if (e.key === 'Enter') onOpen(sel, cards[sel]); };
  draw();
  host._ro?.disconnect(); (host._ro = new ResizeObserver(draw)).observe(host);   // the first width comes with the page
  if (!still()) cards.forEach((c, i) => c.animate([{ opacity: 0, translate: '0 26px' }, { opacity: 1, translate: '0 0' }], { duration: 520, delay: i * 45, easing: 'cubic-bezier(.22,.9,.3,1)', fill: 'backwards' }));
  return cards;
}
/* StreamText: words come out of the blur at reading pace; only the first time an album is looked at */
function streamIn(p, text, live) {
  if (!live || still()) { p.textContent = text; return; }
  p.setAttribute('aria-label', text);
  p.innerHTML = text.split(/(?<= )/).map((w) => `<span aria-hidden="true">${esc(w)}</span>`).join('');
  [...p.children].forEach((s, i) => s.animate([{ opacity: 0, filter: 'blur(5px)', transform: 'translateY(5px)' }, { opacity: 1, filter: 'blur(0)', transform: 'none' }], { duration: 420, delay: 120 + i * 48, easing: 'cubic-bezier(.22,.9,.3,1)', fill: 'backwards' }));
}
/* Swap: the old leaves up quickly, the new comes from below a beat later */
function swapIn(host, el) {
  const old = [...host.children]; host.append(el);
  if (still()) { old.forEach((o) => o.remove()); return; }
  old.forEach((o) => { o.style.pointerEvents = 'none'; o.animate([{ opacity: 1 }, { opacity: 0, transform: 'translateY(-8px)' }], { duration: 120, easing: 'ease-in', fill: 'forwards' }).onfinish = () => o.remove(); });
  if (old.length) el.animate([{ opacity: 0, transform: 'translateY(10px)' }, { opacity: 1, transform: 'none' }], { duration: 300, delay: 80, easing: 'cubic-bezier(.22,.9,.3,1)', fill: 'backwards' });
}
const node = (html) => { const d = document.createElement('div'); d.innerHTML = html.trim(); return d.firstElementChild; };

function buildShelf() {
  const el = node(`<section class="shelf${NEWTOP ? ' low' : ''}" aria-label="Полка под настроение">
    <i class="sh-glow"></i><i class="sh-glow"></i>
    <header class="sh-head"><div class="sh-titles"></div><button class="rb" data-next aria-label="Другая полка">${icon('Retry')}</button></header>
    <div class="cstack"></div><div class="sh-words"></div>
    ${NEWTOP ? '' : `<div class="sh-act"><button class="gplay lg" data-play></button><button class="link" data-open><span>Весь альбом</span>${icon('ChevronRight')}</button></div>`}
    <button class="sh-row" data-unfold></button>
    ${HIST === 'row' ? '<button class="recent" data-hist></button>' : ''}</section>`);
  SH.el = el;
  $('[data-next]', el).onclick = (e) => { vib('Group'); e.currentTarget.firstElementChild.animate([{ transform: 'rotate(0)' }, { transform: 'rotate(180deg)' }], { duration: 480, easing: 'cubic-bezier(.34,1.3,.64,1)' }); SH.k = (SH.k + 1) % NEW.shelves.length; fillShelf(); };
  if (!NEWTOP) $('[data-play]', el).onclick = () => { const x = cur(); vib('Press'); if (S.playing?.id === x.id) { S.paused = !S.paused; $('#miniPlay').innerHTML = S.paused ? PLAY : PAUSE; } else setPlaying(asAlbum(x), CV(x.img)); playGlyph(); };
  (NEWTOP ? $('.sh-words', el) : $('[data-open]', el)).onclick = () => openFrom(cur(), $$('.cs-card', el)[SH.i[SH.k]]);
  $('[data-unfold]', el).onclick = () => setShelf('fresh');
  const h = NEW.history[0], r = $('[data-hist]', el);
  if (r) { r.innerHTML = `${mosaicOf(h.tr)}<span class="row-t"><b>Недавно играло</b><small>${dayName(dayKey(h.from))}, ${hm(h.from)} · ${esc([...new Set(h.tr.map((t) => t.ar.split(/,| feat/)[0]))].slice(0, 3).join(', '))}</small></span>${icon('ChevronRight')}`; r.onclick = openHist; }
  fillShelf();
  // the wall below keeps its window right when the shelf's height changes
  new ResizeObserver(() => { const w = walls.albums; if (w && w.el.isConnected) { w.top = w.el.offsetTop; w.render(); if (NEWTOP) markLine('albums'); } }).observe(el);
  return el;
}
/* the weather only underlines: one place of the five goes to the vibe's own album that suits the window, and the
   stack opens on it; an album that is on the shelf already keeps its words and changes its reason */
let WX = '';
const wxOf = (k) => (WX && NEW.wx[WX] ? NEW.wx[WX][k] : null);
const itemsNow = (k = SH.k) => { const w = wxOf(k), l = NEW.shelves[k].items; return w ? l.map((x, i) => (i !== w.at ? x : x.id === w.id ? { ...x, why: w.why } : w)) : l; };
function setWeather(w) { WX = w; SH.i = SH.i.map((_, k) => wxOf(k)?.at ?? 0); if (SH.el) fillShelf(); }
const cur = () => itemsNow()[SH.i[SH.k]];
const asAlbum = (x) => ({ id: x.id, t: x.t, ar: x.ar, y: x.y, p: x.p, last: x.last, img: x.img, tr: x.tr });
function openFrom(x, cv) { SH.seen = true; openAlbum(asAlbum(x), cv, false); }
function playGlyph() { if (!$('[data-play]', SH.el)) return; const on = S.playing?.id === cur().id && !S.paused; $('[data-play]', SH.el).setAttribute('aria-label', on ? 'Пауза' : 'Слушать альбом'); $('[data-play]', SH.el).innerHTML = `${on ? PAUSE : PLAY}<span>${on ? 'Пауза' : 'Слушать'}</span>`; }
function fillShelf() {
  const s = NEW.shelves[SH.k], el = SH.el;
  swapIn($('.sh-titles', el), node(`<div class="sh-title"><b>${esc(s.name)}</b><small>После ${esc(s.after.join(' и '))}</small></div>`));
  coverStack($('.cstack', el), itemsNow(), SH.i[SH.k], { onSelect: (i) => { SH.i[SH.k] = i; words(); }, onOpen: (i, c) => openFrom(itemsNow()[i], c) });
  $('.sh-row', el).innerHTML = `<span class="minis">${itemsNow().map((x) => `<img src="${CV(x.img)}" alt="">`).join('')}</span><span class="row-t"><b>${esc(s.name)}</b><small>Новая полка к вечеру</small></span>${icon('ChevronDown')}`;
  words(true);
}
let glowN = 0;
function words(first) {
  const x = cur(), el = SH.el, key = x.id;
  const w = node(`<div class="sw"><span class="why"><i></i>${esc(x.why)}</span><h3>${esc(x.t)} <span>${esc(x.ar)}, ${x.y}</span></h3><p></p></div>`);
  streamIn($('p', w), x.text, !SH.read.has(key)); SH.read.add(key);
  swapIn($('.sh-words', el), w);
  const c = tint(x.img); el.style.setProperty('--sa', c); libTab.style.setProperty('--sa', c);
  const [a, b] = $$('.sh-glow', el), on = glowN++ % 2 ? a : b, off = on === a ? b : a, px = 22 + SH.i[SH.k] * 14;
  on.style.background = `radial-gradient(90% 58% at ${px}% 56%,color-mix(in oklab,${c} 34%,transparent),transparent 72%)`;
  on.classList.add('on'); off.classList.remove('on');
  playGlyph();
}
/** fresh: open, a dot on the tab until it is seen; seen: one row until the next shelf */
function setShelf(st) {
  SH.state = st; if (!SH.el) return;
  const fold = st === 'seen';
  if (SH.el.classList.contains('folded') !== fold) {
    SH.el.classList.toggle('folded', fold);
    if (!still()) [...SH.el.children].filter((c) => c.offsetHeight && !c.classList.contains('sh-glow')).forEach((c, i) => c.animate([{ opacity: 0, transform: `translateY(${fold ? -10 : 14}px)` }, { opacity: 1, transform: 'none' }], { duration: 380, delay: i * 30, easing: 'cubic-bezier(.22,.9,.3,1)', fill: 'backwards' }));
  }
}

