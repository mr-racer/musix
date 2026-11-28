// library.js — the screen: data and its order, the header that folds, the panes, the wall (tiles that pinch,
// rows), the film, the scrubber, pull to search, the search, the menu, playlists, and the stubs it opens.

/* ================= data ================= */
const IMGS = (k, big) => (k ? `img/${k}${big ? 'L' : ''}.webp` : null);
const S = {
  tab: 'albums', state: 'ready',
  sort: { albums: 'plays', artists: 'plays' }, view: { albums: 'grid', artists: 'grid' }, cols: { albums: 2, artists: 2 },
  played: new Set(), lists: DATA.playlists.slice(), playing: null, paused: false,
};
const albumById = new Map(DATA.albums.map((a) => [a.id, a]));
const artistById = new Map(DATA.artists.map((a) => [a.id, a]));
const loaded = new Set();                       // pictures the device already has: they appear at once
const hue = (s) => { let h = 0; for (const c of String(s)) h = (h * 31 + c.charCodeAt(0)) % 360; return h; };
const sealed = (a) => !a.p && !S.played.has(a.base || a.id);
const LONG = ' (Super Deluxe Edition) [Remastered 2016]';

/** the list a tab shows in the chosen review state */
function itemsOf(kind) {
  const src = kind === 'albums' ? DATA.albums : DATA.artists;
  const st = S.state;
  if (st === 'loading') return null;
  if (st === 'empty' || st === 'error') return [];
  let list = src;
  if (st === 'one') list = src.filter((a) => a.p > 0).slice(0, 1);
  if (st === 'thousand') { list = []; for (let i = 0; list.length < 1000; i++) for (const a of src) { if (list.length >= 1000) break; list.push(i ? { ...a, id: a.id + '~' + i, base: a.id } : a); } }
  if (st === 'long') list = list.map((a, i) => (i % 2 ? a : kind === 'albums' ? { ...a, t: a.t + LONG, base: a.base || a.id } : { ...a, name: a.name + ' & The Extraordinary Orchestra', base: a.base || a.id }));
  if (st === 'nocovers') list = list.map((a) => ({ ...a, img: null, lq: null, base: a.base || a.id }));
  return list;
}

/* ---- groups: every sort splits the list (web library/model.ts); on the phone they name the scrubber ---- */
const MONTH = ['Январь', 'Февраль', 'Март', 'Апрель', 'Май', 'Июнь', 'Июль', 'Август', 'Сентябрь', 'Октябрь', 'Ноябрь', 'Декабрь'];
const BANDS_AL = ['Заслушаны до дыр', 'Часто', 'Иногда', 'Изредка', 'Пару раз', 'Ни разу'];
const BANDS_AR = ['Слушаю постоянно', 'Часто', 'Иногда', 'Изредка', 'Пару раз', 'Ни разу'];
const COUNTRY = { US: 'США', GB: 'Великобритания', CA: 'Канада', AU: 'Австралия', DE: 'Германия', FR: 'Франция', SE: 'Швеция', RU: 'Россия', IE: 'Ирландия', NZ: 'Новая Зеландия', JM: 'Ямайка', NL: 'Нидерланды', BB: 'Барбадос', PR: 'Пуэрто-Рико', KR: 'Южная Корея', NO: 'Норвегия', IT: 'Италия', ES: 'Испания', BE: 'Бельгия', CO: 'Колумбия', NG: 'Нигерия' };
const countryName = (cc) => (cc ? COUNTRY[cc] || (() => { try { return new Intl.DisplayNames(['ru'], { type: 'region' }).of(cc); } catch (e) { return cc; } })() : null);
const letterOf = (s) => { const c = s.normalize('NFD').replace(/[\u0300-\u036f]/g, '').trim().charAt(0).toUpperCase().replace('Ё', 'Е'); return /[A-ZА-Я]/.test(c) ? c : /[0-9]/.test(c) ? '0–9' : '#'; };
const sortKey = (s) => s.toLowerCase().replace(/^(the|a)\s+/, '');
const times = (n) => plural(n, 'раз', 'раза', 'раз');

function grouped(kind, list) {
  const sort = S.sort[kind], name = (x) => x.t || x.name, out = [];
  const push = (key, label, items, extra = {}) => { if (items.length) out.push({ key, name: label, items, ...extra }); };
  if (sort === 'plays') {
    const played = list.map((x) => x.p).filter((v) => v > 0).sort((a, b) => a - b);
    const q = (f) => (played.length ? played[Math.min(played.length - 1, Math.floor(f * played.length))] : 1);
    const th = [q(0.8), q(0.6), q(0.4), q(0.2)];
    const band = (v) => (v <= 0 ? 5 : v >= th[0] ? 0 : v >= th[1] ? 1 : v >= th[2] ? 2 : v >= th[3] ? 3 : 4);
    const by = [[], [], [], [], [], []];
    for (const x of list) by[band(x.p)].push(x);
    const range = (b) => { if (b === 5) return ''; if (b === 0) return `${th[0]}+ ${times(th[0])}`; const lo = b === 4 ? 1 : th[b], hi = Math.max(lo, th[b - 1] - 1); return lo === hi ? `${lo} ${times(lo)}` : `${lo}–${hi} ${times(hi)}`; };
    by.forEach((items, b) => push('b' + b, (kind === 'albums' ? BANDS_AL : BANDS_AR)[b], items.sort((x, y) => y.p - x.p || (y.last || '').localeCompare(x.last || '')), { sub: range(b) }));
  } else if (sort === 'az') {
    const m = new Map();
    for (const x of list.slice().sort((a, b) => sortKey(name(a)).localeCompare(sortKey(name(b)), 'ru'))) { const k = letterOf(sortKey(name(x))); (m.get(k) || m.set(k, []).get(k)).push(x); }
    const rank = (k) => (/^[A-Z]$/.test(k) ? 0 : /^[А-Я]$/.test(k) ? 1 : k === '0–9' ? 2 : 3);
    [...m.entries()].sort((a, b) => rank(a[0]) - rank(b[0]) || a[0].localeCompare(b[0], 'ru')).forEach(([k, items]) => push('l' + k, k, items));
  } else if (sort === 'new') {
    const m = new Map();
    for (const x of list.slice().sort((a, b) => (b.add || '').localeCompare(a.add || ''))) { const k = (x.add || '0000-00').slice(0, 7); (m.get(k) || m.set(k, []).get(k)).push(x); }
    for (const [k, items] of m) push('m' + k, MONTH[+k.slice(5, 7) - 1] + (k.slice(0, 4) !== '2026' ? ' ' + k.slice(0, 4) : ''), items);
  } else if (sort === 'year') {
    const m = new Map();
    for (const x of list) { const k = x.y ? Math.floor(x.y / 10) * 10 : 0; (m.get(k) || m.set(k, []).get(k)).push(x); }
    [...m.entries()].sort((a, b) => (b[0] || -1) - (a[0] || -1)).forEach(([k, items]) => push('y' + k, k ? `${k}-е` : 'Без года', items.sort((a, b) => (b.y || 0) - (a.y || 0))));
  } else if (sort === 'genre') {
    const m = new Map();
    for (const x of list) (m.get(x.g) || m.set(x.g, []).get(x.g)).push(x);
    [...m.entries()].sort((a, b) => (a[0] === 'Другое') - (b[0] === 'Другое') || b[1].length - a[1].length).forEach(([k, items]) => push('g' + k, k, items.sort((a, b) => b.p - a.p)));
  } else if (sort === 'country') {
    const m = new Map();
    for (const x of list) { const k = x.cc || '—'; (m.get(k) || m.set(k, []).get(k)).push(x); }
    [...m.entries()].sort((a, b) => (a[0] === '—') - (b[0] === '—') || b[1].length - a[1].length).forEach(([k, items]) => push('c' + k, k === '—' ? 'Страна не указана' : countryName(k), items.sort((a, b) => b.p - a.p), { cc: k === '—' ? null : k }));
  } else if (sort === 'tracks') {
    const by = [[], [], [], []], names = ['50 песен и больше', '20–49 песен', '10–19 песен', 'До 10 песен'];
    for (const x of list) by[x.n >= 50 ? 0 : x.n >= 20 ? 1 : x.n >= 10 ? 2 : 3].push(x);
    by.forEach((items, i) => push('t' + i, names[i], items.sort((a, b) => b.n - a.n)));
  }
  let i = 0;
  for (const g of out) { g.from = i; i += g.items.length; }
  return { items: out.flatMap((g) => g.items), groups: out };
}
const SORTS = {
  albums: [['plays', 'Слушаю чаще', 'группами по прослушиваниям'], ['new', 'Новые', 'по месяцу добавления'], ['az', 'А–Я', 'по буквам'], ['year', 'Год', 'по десятилетиям'], ['genre', 'Жанр по тегам', 'из файлов'], ['sound', 'Жанр по звучанию', 'в снимке нет карты звучания']],
  artists: [['plays', 'Слушаю чаще', 'группами по прослушиваниям'], ['az', 'А–Я', 'по буквам'], ['country', 'По стране', 'откуда артист'], ['tracks', 'Больше песен', 'по числу песен']],
};

/* ================= the pictures: colour → 20 px sketch → develop; what the device has appears at once ================= */
function coverHTML(x, { big = false, film = false } = {}) {
  const src = IMGS(x.img, big);
  if (!src) return `<span class="mono" style="--h:${hue(x.base || x.id)}">${esc((x.t || x.name || '?').trim().charAt(0).toUpperCase())}</span>`;
  return (x.lq && !loaded.has(src) ? `<img class="lq" src="${x.lq}" alt="">` : '') + `<img class="hi" src="${src}" alt="" decoding="async">`
    + (film ? `<span class="film"><span class="sticker">не слушал</span></span>` : '');
}
function develop(root) {
  for (const img of $$('img.hi', root)) {
    const cv = img.parentElement;
    if (img.complete && img.naturalWidth) { cv.classList.add('dev', 'cached'); loaded.add(img.getAttribute('src')); continue; }
    img.addEventListener('load', () => { loaded.add(img.getAttribute('src')); cv.classList.add('dev'); setTimeout(() => cv.querySelector('img.lq')?.remove(), 600); }, { once: true });
    img.addEventListener('error', () => { cv.innerHTML = `<span class="mono" style="--h:${hue(cv.dataset.k || '')}">♪</span>`; }, { once: true });
  }
}

/* ================= the header ================= */
const lib = $('#pgLib'), lh = $('#lh'), tabsIn = $('#lhTabsIn'), tabsEl = $('#lhTabs'), panesEl = $('#panes');
const TABS = [['albums', 'Альбомы'], ['artists', 'Артисты'], ['playlists', 'Плейлисты'], ['stats', 'Статистика']];
tabsIn.innerHTML = TABS.map(([k, n]) => `<button class="lh-tab" role="tab" data-k="${k}" aria-selected="${k === S.tab}">${n}<small class="num" data-n="${k}"></small></button>`).join('') + '<i class="lh-ul" id="lhUl"></i>';
const ul = $('#lhUl');
const ulS = { x: new Spring(0, SPR(0.42, 0.72), drawUl), w: new Spring(60, SPR(0.42, 0.72), drawUl) };
function drawUl() { ul.style.transform = `translateX(${ulS.x.v.toFixed(2)}px) scaleX(${(ulS.w.v / 100).toFixed(4)})`; }
function placeUl(snap) {
  const t = $(`.lh-tab[data-k="${S.tab}"]`, tabsIn);
  if (!t) return;
  const x = t.offsetLeft, w = t.offsetWidth;
  if (snap) { ulS.x.snap(x); ulS.w.snap(w); } else { ulS.x.set(x); ulS.w.set(w); }
  const sl = tabsEl.scrollLeft, vw = tabsEl.clientWidth;          // the open tab stays in view
  if (x - 16 < sl || x + w + 30 > sl + vw) tabsEl.scrollTo({ left: Math.max(0, x - (vw - w) / 2), behavior: still() ? 'auto' : 'smooth' });
}
/** a counter rolls: the old number lifts away, the new one rises */
function setCount(k, n) {
  const el = $(`small[data-n="${k}"]`, tabsIn);
  if (!el) return;
  const txt = n == null ? '' : String(n);
  if (el.dataset.v === txt) return;
  const first = el.dataset.v == null;
  el.dataset.v = txt;
  if (first || still() || !txt) { el.innerHTML = txt ? `<span>${txt}</span>` : ''; requestAnimationFrame(() => placeUl(true)); return; }
  const old = el.firstElementChild, nu = document.createElement('span');
  nu.textContent = txt; el.append(nu);
  old?.animate([{ transform: 'none', opacity: 1 }, { transform: 'translateY(-100%)', opacity: 0 }], { duration: 160, easing: 'ease-in', fill: 'forwards' }).finished.then(() => old.remove());
  nu.animate([{ transform: 'translateY(100%)', opacity: 0 }, { transform: 'none', opacity: 1 }], { duration: 380, delay: 90, easing: 'cubic-bezier(.34,1.56,.64,1)', fill: 'backwards' });
  requestAnimationFrame(() => placeUl());
}
// the fold: --c (0 open … 1 folded) follows the open pane's scroll; written once a frame at most
let cNow = 0, cRaf = 0;
const cS = new Spring(0, SPR(0.32), (v) => writeC(v));
function writeC(v) { cNow = v; lib.style.setProperty('--c', v.toFixed(3)); }
function foldFor(top) { return clamp(top / 48); }
function onPaneScroll(p) {
  if (p.key !== S.tab) return;
  if (cS.alive) cS.alive = false;
  if (!cRaf) cRaf = requestAnimationFrame(() => { cRaf = 0; writeC(foldFor(p.el.scrollTop)); walls[p.key]?.render(); markChip(p.key); });
  scrubOnScroll(p);
}
tabsIn.addEventListener('click', (e) => { const t = e.target.closest('.lh-tab'); if (t) openTab(t.dataset.k); });

/* ================= panes ================= */
const panes = {};
function makePane(key) {
  const el = document.createElement('div');
  el.className = 'scroller pane'; el.dataset.k = key;
  el.innerHTML = '<div class="sc-in"></div>';
  el.style.visibility = key === S.tab ? '' : 'hidden';
  panesEl.append(el);
  const p = { key, el, inner: el.firstElementChild };
  p.ds = dragScroll(el, { onPull: pullFor(p), onScroll: () => onPaneScroll(p) });
  panes[key] = p;
  return p;
}
TABS.forEach(([k]) => makePane(k));

/* ================= changing tabs: a swipe or a tap — the page turns in depth ================= */
/* «Глубина»: the page under the finger moves with it and turns a little on its far edge (≤ 14°), going back into
   the dark; the next one comes from the other side out of the same turn. The header follows the same progress:
   the underline slides and stretches from tab to tab, the fold and the group chips follow; at the middle the
   selected tab's colour moves over. One spring for the finger, the fling and a tap (the owner, 2026-11-28:
   «и не вызывающая прям была, но и выглядело дорого-богато»). */
const TURN = 14;
const tabIdx = (k) => TABS.findIndex((t) => t[0] === k);
const tabBox = (k) => { const t = $(`.lh-tab[data-k="${k}"]`, tabsIn); return t ? { x: t.offsetLeft, w: t.offsetWidth } : { x: 0, w: 60 }; };
const sw = { on: false, from: null, to: null, dir: 0, p: 0, spring: null, half: false };
function drawTurn(p) {
  const W = M.W, d = sw.dir, f = sw.from.el, t = sw.to && sw.to.el;
  const q = Math.abs(p);
  f.style.transformOrigin = d > 0 ? '100% 50%' : '0% 50%';
  f.style.transform = `translateX(${(-d * p * W).toFixed(1)}px) rotateY(${(-d * TURN * p).toFixed(2)}deg) scale(${(1 - 0.04 * q).toFixed(4)})`;
  f.style.opacity = (1 - 0.45 * q).toFixed(3);
  if (t) {
    const r = 1 - p;
    t.style.transformOrigin = d > 0 ? '0% 50%' : '100% 50%';
    t.style.transform = `translateX(${(d * r * W).toFixed(1)}px) rotateY(${(d * TURN * r).toFixed(2)}deg) scale(${(1 - 0.04 * r).toFixed(4)})`;
    t.style.opacity = (1 - 0.45 * r).toFixed(3);
    const a = tabBox(sw.from.key), b = tabBox(sw.to.key), pp = clamp(p);
    ulS.x.snap(lerp(a.x, b.x, pp)); ulS.w.snap(lerp(a.w, b.w, pp));
    // the header keeps the more folded of the two pages while it turns (no half-folded title over a moving page);
    // after the page has landed it opens or folds to the one that stays
    writeC(Math.max(foldFor(sw.from.el.scrollTop), foldFor(sw.to.el.scrollTop)));
    const half = pp > 0.5;
    if (half !== sw.half) { sw.half = half; selectTab(half ? sw.to.key : sw.from.key); }
    chipsEl.style.opacity = sw.chipsSame ? '' : Math.abs(1 - 2 * pp).toFixed(3);
  }
}
function selectTab(k) {
  $$('.lh-tab', tabsIn).forEach((t) => t.setAttribute('aria-selected', t.dataset.k === k));
  $('#btnMenu').classList.toggle('gone', !(k === 'albums' || k === 'artists'));
  buildChips(k);
}
function beginTurn(dir) {
  const from = panes[S.tab], to = panes[TABS[tabIdx(S.tab) + dir]?.[0]] || null;
  closeMorph(true);
  sw.on = true; sw.from = from; sw.to = to; sw.dir = dir; sw.half = false;
  if (sw.spring) { sw.spring.alive = false; sw.spring = null; }
  from.ds.cancel();
  if (to) {
    if (to.key === 'stats') statsEnter(to);
    to.el.style.visibility = ''; to.el.style.pointerEvents = 'none';
    const ca = (walls[from.key]?.groups?.length || 0) > 1, cb = (walls[to.key]?.groups?.length || 0) > 1;
    sw.chipsSame = !ca && !cb;
  }
  scrub.el.classList.remove('on');
}
function endTurn(commit, vel = 0) {
  const target = commit && sw.to ? 1 : 0;
  if (target) vib('Page');
  sw.spring = new Spring(sw.p, SPR(0.42, 0.9), (v) => { sw.p = v; drawTurn(v); });
  sw.spring.done = () => {
    const keep = target ? sw.to : sw.from, gone = target ? sw.from : sw.to;
    for (const x of [sw.from, sw.to]) if (x) { x.el.style.transform = ''; x.el.style.opacity = ''; x.el.style.transformOrigin = ''; }
    if (gone) { gone.el.style.visibility = 'hidden'; gone.el.style.pointerEvents = 'none'; }
    keep.el.style.pointerEvents = '';
    S.tab = keep.key; selectTab(keep.key); placeUl(true); cS.v = cNow; cS.set(foldFor(keep.el.scrollTop));
    chipsEl.style.opacity = '';
    sw.on = false; sw.spring = null;
  };
  sw.spring.set(target, vel);
}
function openTab(k) {
  if (sw.on) return;
  if (k === S.tab) { panes[k].ds.to(0); return; }                // the tab tapped again: to the top
  const dir = tabIdx(k) > tabIdx(S.tab) ? 1 : -1;
  if (Math.abs(tabIdx(k) - tabIdx(S.tab)) > 1) {                  // a far tab: the turn goes straight to it
    beginTurn(dir); sw.to.el.style.visibility = 'hidden'; sw.to = panes[k];
    if (k === 'stats') statsEnter(sw.to);
    sw.to.el.style.visibility = ''; sw.to.el.style.pointerEvents = 'none';
  } else beginTurn(dir);
  if (still()) { sw.p = 1; drawTurn(1); endTurn(true); return; }
  sw.p = 0; endTurn(true);
}
// the finger: a horizontal drag anywhere on the panes that is not a chart, the favourites' stack or the scrubber
{
  let g = null;
  const downs = new Set();
  panesEl.addEventListener('pointerdown', (e) => {
    downs.add(e.pointerId);
    if (downs.size > 1) { if (g && !g.on) g = null; return; }      // a second finger: that is a pinch, not a turn
    if (e.button > 0 || sw.on || e.target.closest('.cal,.hours,.years,.bars,.fav,.scrub')) { g = null; return; }
    g = { id: e.pointerId, x0: e.clientX, y0: e.clientY, on: false, tk: tracker() };
  }, true);
  panesEl.addEventListener('pointermove', (e) => {
    if (!g || g.id !== e.pointerId) return;
    const dx = (e.clientX - g.x0) / zoom, dy = (e.clientY - g.y0) / zoom;
    g.tk.add(e.clientX / zoom, 0);
    if (!g.on) {
      if (Math.abs(dx) < 12 || Math.abs(dx) < Math.abs(dy) * 1.3) { if (Math.abs(dy) > 12) g = null; return; }
      if (panes[S.tab].pinching || downs.size > 1) { g = null; return; }
      g.on = true; cap(panesEl, e.pointerId);
      beginTurn(dx < 0 ? 1 : -1);
      g.slop = Math.sign(dx) * 12;
    }
    let p = -(dx - g.slop) * sw.dir / M.W;
    if (p < 0) p = -rubber(-p, 1, 0.3);                             // back past where it started
    else if (!sw.to) p = rubber(p, 1, 0.25);                        // no tab that way: the page only gives
    sw.p = p; drawTurn(p);
  });
  const up = (e) => {
    downs.delete(e.pointerId);
    if (!g || g.id !== e.pointerId) return;
    const was = g; g = null;
    if (!was.on) return;
    const v = -was.tk.vel().x * sw.dir / M.W;                       // progress per second
    endTurn(!!sw.to && (sw.p > 0.5 || (sw.p > 0.08 && v > 0.9)) && v > -0.9, v);
  };
  panesEl.addEventListener('pointerup', up, true); panesEl.addEventListener('pointercancel', up, true);
}

/* ================= quick jump: the groups of the open sort as a strip of chips under the tabs ================= */
const chipsEl = $('#lhChips'), chipsIn = $('#lhChipsIn');
let chipsFor = null;
function chipLabel(g, kind) {
  const flag = g.cc && DATA.flags[g.cc] ? `<img src="${DATA.flags[g.cc]}" alt="">` : '';
  const n = S.sort[kind] === 'plays' ? `<small>${g.items.length}</small>` : '';
  return `${flag}${esc(g.name)}${n}`;
}
function buildChips(k = S.tab) {
  const w = walls[k], has = !!(w && w.groups && w.groups.length > 1);
  lib.style.setProperty('--chipsH', has ? '42px' : '0px');
  chipsEl.classList.toggle('on', has);
  if (!has) { chipsFor = null; return; }
  if (chipsFor === w && chipsIn.childElementCount) return;
  chipsFor = w;
  chipsIn.innerHTML = w.groups.map((g, i) => `<button class="chip" data-g="${i}">${chipLabel(g, k)}</button>`).join('');
  chipsEl.scrollLeft = 0;
  markChip(k);
}
function markChip(k = S.tab) {
  const w = walls[k], p = panes[k];
  if (!w || chipsFor !== w) return;
  const y = p.el.scrollTop - w.top + 128;
  let gi = 0;
  const heads = w.L ? w.L.heads : w.heads;
  if (heads) heads.forEach((h, i) => { if (h.y <= y) gi = i; });
  const cur = chipsIn.children[gi];
  if (!cur || cur.classList.contains('on')) return;
  $$('.chip.on', chipsIn).forEach((c) => c.classList.remove('on'));
  cur.classList.add('on');
  revealChip(cur);
}
function revealChip(cur) {
  const sl = chipsEl.scrollLeft, vw = chipsEl.clientWidth, x = cur.offsetLeft, cw = cur.offsetWidth;
  if (x < sl + 16 || x + cw > sl + vw - 30) chipsEl.scrollTo({ left: Math.max(0, x - 40), behavior: still() ? 'auto' : 'smooth' });
}
chipsIn.addEventListener('click', (e) => {
  const c = e.target.closest('.chip'), k = S.tab, w = walls[k], p = panes[k];
  if (!c || !w) return;
  const heads = w.L ? w.L.heads : w.heads, h = heads[+c.dataset.g];
  if (!h) return;
  const target = clamp(w.top + h.y - 122, 0, p.el.scrollHeight - p.el.clientHeight), far = Math.abs(target - p.el.scrollTop) > p.el.clientHeight * 2.5;
  $$('.chip.on', chipsIn).forEach((x) => x.classList.remove('on')); c.classList.add('on'); revealChip(c);
  if (!far || still()) { p.ds.to(target); return; }
  // a far jump is a soft cut (the web's rule): the wall dips, the place changes, the group rises into view
  p.inner.animate([{ opacity: 1 }, { opacity: 0 }], { duration: 110, easing: 'ease-in', fill: 'forwards' }).onfinish = (a) => {
    p.el.scrollTop = target; w.render(); writeC(foldFor(target));
    a.target.cancel?.();
    p.inner.animate([{ opacity: 0, transform: 'translateY(14px)' }, { opacity: 1, transform: 'none' }], { duration: 300, easing: 'cubic-bezier(.22,.9,.3,1)' });
  };
});


/* ================= the wall: tiles laid out by hand, windowed; a pinch moves them ================= */
const measureCtx = document.createElement('canvas').getContext('2d');
function lines(text, font, w, max) {
  measureCtx.font = font;
  const words = String(text).split(/\s+/);
  let n = 1, cur = '';
  for (const wd of words) {
    const t = cur ? cur + ' ' + wd : wd;
    if (measureCtx.measureText(t).width > w && cur) { n++; cur = wd; if (n > max) return max; } else cur = t;
  }
  return n;
}
function metrics(cols) {
  const fs = S.fs || 1, W = M.W, pad = M.pad;
  if (cols === 4) {                                               // the mosaic: no titles, 2 dp seams, almost edge to edge
    const p4 = 2, g4 = 2, w4 = (W - 2 * p4 - 3 * g4) / 4;
    return { cols, gx: g4, gy: g4, w: w4, t1: 13 * fs, t2: 11.5 * fs, r: 2, tp: 0, l1: 0, l2: 0, pad: p4, bare: true };
  }
  const gx = cols === 2 ? 14 : 10, gy = cols === 2 ? 20 : 16;
  const w = (W - 2 * pad - (cols - 1) * gx) / cols;
  const t1 = (cols === 2 ? 15 : 13) * fs, t2 = (cols === 2 ? 13 : 11.5) * fs;
  return { cols, gx, gy, w, t1, t2, r: cols === 2 ? 8 : 6, tp: cols === 2 ? 8 : 7, l1: t1 * 1.25, l2: t2 * 1.3, pad };
}

/** a layout of the wall: tiles in rows, and, when the sort has groups that mean something to the eye (letters,
 *  years, genres, months, countries), a quiet heading before each group — the owner, 2026-11-26: «не хватает
 *  небольшого отделения групп друг от друга и указания какая это группа». Pure: the pinch computes the next one. */
const headed = () => true;   // every sort now shows its groups (round 3: «Слушаю чаще» too — the way to the rarely heard)
function layoutOf(items, groups, cols, kind) {
  const m = metrics(cols), artist = kind === 'artists', f1 = `600 ${m.t1}px Geist`, fs = S.fs || 1;
  const pos = new Array(items.length), heads = [];
  const GH = Math.round(30 * fs), SEP = 18;
  let y = 0;
  const gs = headed(kind) && groups.length > 1 ? groups : [{ from: 0, items, key: 'all' }];
  gs.forEach((g, gi) => {
    if (gs.length > 1) { if (gi) y += SEP; heads.push({ g, y, first: !gi }); y += GH + (gi ? 10 : 6); }
    const end = g.from + g.items.length;
    for (let i = g.from; i < end; i += cols) {
      let h = 0;
      for (let j = 0; j < cols && i + j < end; j++) {
        const x = items[i + j];
        const n = artist || m.bare ? 1 : lines(x.t, f1, (m.w - 4) * 1.03, 2);   // the CSS tracking is −0.012em: the canvas measures a hair wider
        h = Math.max(h, m.bare ? m.w : m.w + m.tp + n * m.l1 + 2 + m.l2);
      }
      for (let j = 0; j < cols && i + j < end; j++) pos[i + j] = { x: m.pad + j * (m.w + m.gx), y, w: m.w, h };
      y += h + m.gy;
    }
  });
  return { cols, m, pos, heads, height: Math.max(0, y - m.gy) };
}
function headHTML(g, kind) {
  const flag = g.cc && DATA.flags[g.cc] ? `<img src="${DATA.flags[g.cc]}" alt="">` : '';
  return `${flag}<b>${esc(g.name)}</b><small>${g.sub ? esc(g.sub) + ' · ' : ''}${g.items.length}</small>`;
}

class Wall {
  constructor(pane, kind) {
    this.p = pane; this.kind = kind; this.items = []; this.groups = []; this.pos = []; this.tiles = new Map(); this.hd = new Map();
    this.el = document.createElement('div'); this.el.className = 'wall';
    this.top = 0; this.s = 1; this.T = { x: 0, y: 0 }; this.mix = null;
  }
  set(items, groups) { this.items = items; this.groups = groups; this.clear(); this.layout(); }
  clear() { this.tiles.forEach((t) => t.remove()); this.tiles.clear(); this.hd.forEach((h) => h.remove()); this.hd.clear(); }
  get cols() { return S.cols[this.kind]; }
  layout(cols = this.cols) {
    const L = this.L = layoutOf(this.items, this.groups, cols, this.kind), m = this.m = L.m;
    this.el.classList.toggle('c3', cols === 3); this.el.classList.toggle('c2', cols === 2); this.el.classList.toggle('c4', cols === 4);
    this.el.style.setProperty('--tw', m.w + 'px'); this.el.style.setProperty('--r', m.r + 'px');
    this.el.style.setProperty('--t1', m.t1 + 'px'); this.el.style.setProperty('--t2', m.t2 + 'px');
    this.pos = L.pos;
    this.el.style.height = L.height + 'px';
    for (const [i, t] of this.tiles) this.place(t, i);
  }
  place(t, i) { const q = this.pos[i]; if (q) t.style.transform = `translate(${q.x.toFixed(2)}px,${q.y.toFixed(2)}px)`; }
  tile(i) {
    const x = this.items[i], artist = this.kind === 'artists', t = document.createElement('div');
    const seal = !artist && sealed(x);
    t.className = 'tile'; t.dataset.i = i;
    const sub = artist ? (S.sort.artists === 'country' && x.cc && DATA.flags[x.cc] ? `<img src="${DATA.flags[x.cc]}" alt="">${esc(countryName(x.cc))}` : `${x.n} ${plural(x.n, 'песня', 'песни', 'песен')}`) : esc(x.ar);
    t.innerHTML = `<div class="cv" style="--mean:${x.mean || '#2a2a32'}" data-k="${esc(x.id)}">${coverHTML(x, { film: seal })}</div><span class="tx"><b class="tt">${esc(x.t || x.name)}</b><small>${sub}</small></span>`;
    this.place(t, i);
    develop(t);
    return t;
  }
  head(h) {
    const el = document.createElement('div');
    el.className = 'ghead' + (h.first ? ' first' : '');
    el.innerHTML = headHTML(h.g, this.kind);
    el.style.transform = `translateY(${h.y.toFixed(2)}px)`;
    return el;
  }
  /** the window: tiles a screen and a half around what is seen; during a pinch the next layout's window too */
  render(extra = 0) {
    const st = this.p.el.scrollTop - this.top, vh = this.p.el.clientHeight;
    const keep = new Set(), keepH = new Set();
    const span = (L, shift) => {
      const y0 = st - 500 - extra - shift, y1 = st + vh + 500 + extra - shift;
      let lo = 0, hi = L.pos.length;
      while (lo < hi) { const mid = (lo + hi) >> 1; if (L.pos[mid].y + L.pos[mid].h < y0) lo = mid + 1; else hi = mid; }
      for (let i = lo; i < L.pos.length && L.pos[i].y < y1; i++) keep.add(i);
      L.heads.forEach((h, k) => { if (h.y > y0 - 60 && h.y < y1) keepH.add(k); });
    };
    span(this.L, 0);
    if (this.mix) span(this.mix.B, this.mix.shift);
    for (const i of keep) if (!this.tiles.has(i)) { const t = this.tile(i); this.tiles.set(i, t); this.el.append(t); if (this.mix) this.mixPlace(t, i); }
    for (const [i, t] of this.tiles) if (!keep.has(i)) { t.remove(); this.tiles.delete(i); }
    const H = this.mix ? new Set() : keepH;                         // headings stay out of a pinch: they come back on the new layout
    for (const k of H) if (!this.hd.has(k)) { const e = this.head(this.L.heads[k]); this.hd.set(k, e); this.el.append(e); }
    for (const [k, e] of this.hd) if (!H.has(k)) { e.remove(); this.hd.delete(k); }
  }
  /** between two layouts: every tile on its own straight line from its place in A to its place in B, scaled
   *  from A's width to B's; the column count never goes fractional, so the edges of the screen stay filled */
  mixPlace(t, i) {
    const a = this.pos[i], b = this.mix.B.pos[i], p0 = this.mix.p;
    if (!a || !b) return;
    // past either end the lines are not extended (that would push tiles off the edges): the tiles only give a little, in place
    const p = clamp(p0), e = 1 - Math.min(0.12, Math.abs(p0 - p) * 0.6);
    const k = lerp(1, b.w / a.w, p), w = a.w * k, off = (w * (1 - e)) / 2;
    const x = lerp(a.x, b.x, p) + off, y = lerp(a.y, b.y + this.mix.shift, p) + off;
    t.style.transform = `translate(${x.toFixed(2)}px,${y.toFixed(2)}px) scale(${(k * e).toFixed(4)})`;
  }
  rects() {                                                        // where every rendered tile is seen now, in the pane
    const st = this.p.el.scrollTop, out = new Map();
    for (const [i] of this.tiles) {
      const a = this.pos[i];
      if (!this.mix) { out.set(i, { x: a.x, y: this.top + a.y - st, w: a.w }); continue; }
      const b = this.mix.B.pos[i], p = clamp(this.mix.p);
      out.set(i, { x: lerp(a.x, b.x, p), y: this.top + lerp(a.y, b.y + this.mix.shift, p) - st, w: lerp(a.w, b.w, p) });
    }
    return out;
  }
  at(px, py) {
    let best = 0, d = 1e9;
    this.pos.forEach((q, i) => { const dd = Math.hypot(q.x + q.w / 2 - px, q.y + q.w / 2 - py); if (dd < d) { d = dd; best = i; } });
    return best;
  }
  groupAt(i) { let g = this.groups[0]; for (const x of this.groups) if (x.from <= i) g = x; return g; }
  yOf(i) { return this.pos[i]?.y || 0; }
}

/* rows: the second view — fixed row height, a heading before each group, windowed the same way */
class Rows {
  constructor(pane, kind) { this.p = pane; this.kind = kind; this.items = []; this.groups = []; this.rows = new Map(); this.hd = new Map(); this.el = document.createElement('div'); this.el.className = 'wall rows'; this.top = 0; this.s = 1; this.T = { x: 0, y: 0 }; }
  get rh() { return Math.round(68 * Math.max(1, (S.fs || 1) * 0.94)); }
  set(items, groups) {
    this.items = items; this.groups = groups;
    this.rows.forEach((r) => r.remove()); this.rows.clear(); this.hd.forEach((h) => h.remove()); this.hd.clear();
    const rh = this.rh, GH = Math.round(30 * (S.fs || 1)), gs = headed(this.kind) && groups.length > 1 ? groups : null;
    this.ys = new Array(items.length); this.heads = [];
    let y = 0;
    (gs || [{ from: 0, items }]).forEach((g, gi) => {
      if (gs) { if (gi) y += 18; this.heads.push({ g, y, first: !gi }); y += GH + (gi ? 10 : 6); }
      for (let i = g.from; i < g.from + g.items.length; i++) { this.ys[i] = y; y += rh; }
    });
    this.el.style.setProperty('--rh', rh + 'px');
    this.el.style.height = y + 'px';
  }
  layout() { this.set(this.items, this.groups); }
  row(i) {
    const x = this.items[i], artist = this.kind === 'artists', r = document.createElement('div');
    const seal = !artist && sealed(x);
    r.className = 'row' + (artist ? ' round' : ''); r.dataset.i = i;
    r.style.transform = `translateY(${this.ys[i]}px)`;
    const sub = artist ? (x.cc && DATA.flags[x.cc] ? `<img src="${DATA.flags[x.cc]}" alt="">` : '') + `${x.n} ${plural(x.n, 'песня', 'песни', 'песен')}${x.al ? ` · ${x.al} ${plural(x.al, 'альбом', 'альбома', 'альбомов')}` : ''}`
      : esc([x.ar, x.y].filter(Boolean).join(' · '));
    const right = seal ? '<span class="seal">не слушал</span>' : x.p ? `<span class="rn">${x.p} ${times(x.p)}</span>` : '';
    r.innerHTML = `<span class="cv" style="--mean:${x.mean || '#2a2a32'}" data-k="${esc(x.id)}">${coverHTML(x, { film: seal })}</span><span class="tx"><b>${esc(x.t || x.name)}</b><small>${sub}</small></span>${right}`;
    develop(r);
    return r;
  }
  render() {
    const st = this.p.el.scrollTop - this.top, vh = this.p.el.clientHeight, y0 = st - 400, y1 = st + vh + 400;
    for (const [i, r] of this.rows) if (this.ys[i] < y0 || this.ys[i] > y1) { r.remove(); this.rows.delete(i); }
    let lo = 0, hi = this.ys.length;
    while (lo < hi) { const mid = (lo + hi) >> 1; if (this.ys[mid] + this.rh < y0) lo = mid + 1; else hi = mid; }
    for (let i = lo; i < this.ys.length && this.ys[i] < y1; i++) if (!this.rows.has(i)) { const r = this.row(i); this.rows.set(i, r); this.el.append(r); }
    this.heads.forEach((h, k) => {
      const on = h.y > y0 - 60 && h.y < y1;
      if (on && !this.hd.has(k)) { const e = document.createElement('div'); e.className = 'ghead' + (h.first ? ' first' : ''); e.innerHTML = headHTML(h.g, this.kind); e.style.transform = `translateY(${h.y}px)`; this.hd.set(k, e); this.el.append(e); }
      if (!on && this.hd.has(k)) { this.hd.get(k).remove(); this.hd.delete(k); }
    });
  }
  groupAt(i) { let g = this.groups[0]; for (const x of this.groups) if (x.from <= i) g = x; return g; }
  yOf(i) { return this.ys[i] || 0; }
  get tiles() { return this.rows; }
  get pos() { return this.ys.map((y) => ({ y, h: this.rh })); }
}

/* ---- building a collection pane (albums, artists) ---- */
const walls = {};
function buildCollection(kind, { settle = false } = {}) {
  const p = panes[kind], list = itemsOf(kind);
  p.inner.innerHTML = '';
  p.el.classList.toggle('banner', S.state === 'offline');
  p.inner.style.paddingTop = '';
  setCount(kind, list ? list.length : null);
  if (list == null) { p.inner.append(skeleton(kind)); walls[kind] = null; if (kind === S.tab) buildChips(kind); return; }
  if (!list.length) { p.inner.append(stateBox(kind)); walls[kind] = null; if (kind === S.tab) buildChips(kind); return; }
  const { items, groups } = grouped(kind, list);
  p.inner.style.paddingTop = `calc(var(--head) + ${(groups.length > 1 ? 42 : 0) + (S.state === 'offline' ? 40 : 0)}px)`;
  const w = S.view[kind] === 'rows' ? new Rows(p, kind) : new Wall(p, kind);
  walls[kind] = w;
  p.inner.append(w.el);
  w.set(items, groups);
  w.top = w.el.offsetTop;
  w.render();
  if (kind === S.tab) buildChips(kind);
  if (settle && !still()) w.el.classList.add('settle-in');
  else if (!still() && !p.entered) {
    // tiles stand on their own transform: the ladder moves them with the separate `translate`
    [...w.el.children].slice(0, 12).forEach((el, i) => el.animate([{ opacity: 0, translate: '0 14px' }, { opacity: 1, translate: '0 0' }], { duration: 420, delay: i * 18, easing: 'cubic-bezier(.22,.9,.3,1)', fill: 'backwards' }));
  }
  p.entered = true;
}
function skeleton(kind) {
  const d = document.createElement('div');
  if (kind === 'playlists' || S.view[kind] !== 'rows') {
    const m = metrics(2);
    d.style.cssText = `display:grid;grid-template-columns:1fr 1fr;gap:${m.gy}px ${m.gx}px;padding:0 ${m.pad}px`;
    d.innerHTML = Array.from({ length: 6 }, () => `<div><i class="sk" style="aspect-ratio:1;border-radius:${kind === 'playlists' ? 18 : 8}px"></i><i class="sk" style="height:13px;width:78%;margin-top:10px"></i><i class="sk" style="height:11px;width:46%;margin-top:7px"></i></div>`).join('');
  } else {
    d.style.padding = `0 ${M.pad}px`;
    d.innerHTML = Array.from({ length: 8 }, () => `<div style="display:flex;gap:14px;align-items:center;height:68px"><i class="sk" style="width:52px;height:52px;border-radius:${kind === 'artists' ? 26 : 7}px;flex:none"></i><div style="flex:1"><i class="sk" style="height:13px;width:62%"></i><i class="sk" style="height:11px;width:38%;margin-top:8px"></i></div></div>`).join('');
  }
  return d;
}
function stateBox(kind) {
  const d = document.createElement('div');
  d.className = 'state-box';
  if (S.state === 'error') {
    d.innerHTML = `<b>Не удалось обновить библиотеку</b><p>Сервер не ответил. То, что уже есть на телефоне, на месте, когда связь вернётся.</p><button class="pill" data-retry>${icon('Retry')}Повторить</button>`;
    $('[data-retry]', d).addEventListener('click', (e) => {
      const b = e.currentTarget;
      if (b.dataset.busy) return; b.dataset.busy = '1';
      b.innerHTML = '<i class="spin"></i>Обновляю…';
      setTimeout(() => setState('ready'), 900);
    });
    return d;
  }
  const t = { albums: ['Пока ни одного альбома', 'Альбомы появятся здесь, когда ты загрузишь файлы или подключишь Яндекс Музыку в настройках.'],
    artists: ['Пока ни одного артиста', 'Артист появляется, когда у него в библиотеке три песни или свой альбом.'] }[kind];
  d.innerHTML = `<b>${t[0]}</b><p>${t[1]}</p><button class="pill">${icon('Settings')}Открыть настройки</button>`;
  $('button', d).addEventListener('click', () => toast('Настройки — не в этом раунде'));
  return d;
}

/* ================= touch on a collection pane: tap, the film's light, the pinch ================= */
function bindCollection(kind) {
  const p = panes[kind], el = p.el, pts = new Map();
  let tap = null, pinch = null;
  el.addEventListener('pointerdown', (e) => {
    pts.set(e.pointerId, local(e));
    const w = walls[kind];
    if (pts.size === 2 && w instanceof Wall) { tap = clearPress(tap); pinch = beginPinch(w, [...pts.values()]); p.ds.cancel(); return; }
    if (pts.size > 1 || !w) return;
    const t = e.target.closest('.tile,.row');
    if (!t) return;
    tap = { t, x: e.clientX, y: e.clientY, at: performance.now(), timer: setTimeout(() => tap && tap.t.classList.add('press'), 70) };
    light(t, e);
  });
  el.addEventListener('pointermove', (e) => {
    if (!pts.has(e.pointerId)) return;
    pts.set(e.pointerId, local(e));
    if (pinch) { movePinch(pinch, [...pts.values()]); return; }
    if (tap) { if (Math.hypot(e.clientX - tap.x, e.clientY - tap.y) > 9 * zoom) tap = clearPress(tap); else light(tap.t, e); }
  });
  const up = (e) => {
    if (!pts.has(e.pointerId)) return;
    pts.delete(e.pointerId);
    if (pinch) { if (pts.size < 2) { endPinch(pinch); pinch = null; } return; }
    if (tap && e.type === 'pointerup') { const t = tap.t; tap = clearPress(tap); activate(kind, t); }
    tap = clearPress(tap);
  };
  el.addEventListener('pointerup', up); el.addEventListener('pointercancel', up);
  el.addEventListener('dragstart-mx', () => { tap = clearPress(tap); });
  // a trackpad's pinch reaches the page as ctrl + wheel
  let wp = null, wTimer = 0;
  el.addEventListener('wheel', (e) => {
    const w = walls[kind];
    if (!e.ctrlKey || !(w instanceof Wall)) return;
    e.preventDefault();
    const at = local(e);
    if (!wp) wp = beginPinch(w, [at, at], true);
    wp.sv = clamp((wp.sv || 1) * Math.exp(-e.deltaY * 0.012), 0.45, 2.2);
    movePinch(wp, null);
    clearTimeout(wTimer); wTimer = setTimeout(() => { endPinch(wp); wp = null; }, 170);
  }, { passive: false });
}
function clearPress(tap) { if (tap) { clearTimeout(tap.timer); tap.t.classList.remove('press'); } return null; }
function light(t, e) {
  const f = t.querySelector('.film');
  if (!f) return;
  const r = f.getBoundingClientRect();
  f.style.setProperty('--hx', clamp((e.clientX - r.left) / r.width).toFixed(3));
  f.style.setProperty('--hy', clamp((e.clientY - r.top) / r.height).toFixed(3));
}
function activate(kind, t) {
  const w = walls[kind], x = w.items[+t.dataset.i];
  if (!x) return;
  const cv = t.querySelector('.cv');
  if (kind === 'albums') {
    if (sealed(x) && t.querySelector('.film')) peel(cv, cv.querySelector('.film'), () => openAlbum(x, cv, true));
    else openAlbum(x, cv, false);
  } else openArtist(x, cv);
}

/* ---- the pinch, as in Apple Photos: the wall never slides sideways under the fingers. Every tile travels on
   its own line from its place in the current layout to its place in the next one, growing or shrinking to the
   next width, so both edges of the screen stay filled all the way; the point under the fingers keeps its height.
   Three steps: 2 → 3 with titles, 4 — a dense mosaic without titles (the owner, 2026-11-28: «как в Фото, единый
   ряд плитки»). Fingers together — one step denser, apart — one step larger; past the last step the tiles only
   give a little in place. Let go past 40 % and it settles on the new count, else it goes back. ---- */
function beginPinch(w, [a, b], wheel = false) {
  const wb = box(w.el), mid = { x: (a.x + b.x) / 2, y: (a.y + b.y) / 2 };
  const f = { x: mid.x - wb.x, y: mid.y - wb.y }, an = w.at(f.x, f.y);
  const mk = (c) => {
    if (c < 2 || c > 4) return null;
    const B = layoutOf(w.items, w.groups, c, w.kind), A0 = w.pos[an], B0 = B.pos[an], k = B0.w / A0.w;
    return { B, shift: A0.y - B0.y + (f.y - A0.y) * (1 - k), ratio: k, p: 0 };
  };
  w.p.pinching = true;
  return { w, wheel, inM: mk(w.cols + 1), outM: mk(w.cols - 1), self: { B: w.L, shift: 0, ratio: 1, p: 0 },
    d0: Math.max(40, Math.hypot(a.x - b.x, a.y - b.y)), sv: 1, half: false, prog: 0, dir: 0 };
}
function setMix(w, p) {
  w.mix.p = p;
  for (const [i, t] of w.tiles) w.mixPlace(t, i);
  w.el.style.setProperty('--txo', w.mix.B.cols === 4 && w.cols !== 4 ? (1 - clamp(p * 1.6)).toFixed(3) : '1');
}
function movePinch(P, pts) {
  const s = pts ? Math.hypot(pts[0].x - pts[1].x, pts[0].y - pts[1].y) / P.d0 : P.sv;
  const dir = s < 1 ? 1 : -1, m = dir > 0 ? P.inM : P.outM, w = P.w;
  if (dir !== P.dir) { P.dir = dir; P.half = false; if (w.mix) setMix(w, 0); w.mix = m || P.self; w.render(300); }
  let prog;
  if (!m) prog = -Math.min(0.25, Math.abs(1 - s) * 0.8);            // no further step: the tiles give in place
  else {
    prog = (1 - s) / (1 - m.ratio);                                 // 0 — as it was, 1 — the next layout
    if (prog < 0) prog = -rubber(-prog, 1, 0.22);
    if (prog > 1) prog = 1 + rubber(prog - 1, 1, 0.22);
    const half = prog > 0.45;
    if (half !== P.half) { P.half = half; vib('Notch'); }
  }
  P.prog = m ? prog : 0;
  setMix(w, prog);
  w.render(300);
}
function endPinch(P) {
  const w = P.w;
  w.p.pinching = false;
  if (!w.mix) return;
  if (w.mix === P.self || P.prog <= 0.4) {                          // not far enough: back to where it was
    const sp = new Spring(w.mix.p, SPR(0.3, 0.9), (v) => setMix(w, v));
    sp.done = () => { w.mix = null; w.el.style.setProperty('--txo', '1'); for (const [i, t] of w.tiles) w.place(t, i); w.render(); };
    sp.set(0);
    return;
  }
  vib('Detent');
  reflow(w);
}
/** onto the next layout for real: the DOM takes the new column count, the scroll takes the shift, and every tile
 *  springs from where it is seen to its place (FLIP), so the move started by the fingers simply finishes */
function reflow(w) {
  const sc = w.p.el, old = w.rects(), { B, shift } = w.mix, from = w.cols;
  S.cols[w.kind] = B.cols;
  w.mix = null;
  w.el.style.setProperty('--txo', '1');
  w.clear();
  w.layout(B.cols);
  const st1 = clamp(sc.scrollTop - shift, 0, sc.scrollHeight - sc.clientHeight);
  sc.scrollTop = st1;
  w.render();
  writeC(foldFor(st1));
  if (still()) return;
  if (from === 4) { w.el.classList.add('txin'); setTimeout(() => w.el.classList.remove('txin'), 700); }
  const moves = [];
  for (const [i, t] of w.tiles) {
    const q = w.pos[i], o = old.get(i), ny = w.top + q.y - st1;
    if (o) moves.push({ t, q, dx: o.x - q.x, dy: o.y - ny, k: o.w / q.w });
    else moves.push({ t, q, fresh: true });
  }
  const heads = [...w.hd.values()];
  heads.forEach((h) => { h.style.opacity = '0'; });
  const sp = new Spring(0, REFLOW, (v) => {
    for (const m of moves) {
      if (m.fresh) { m.t.style.opacity = clamp(v * 1.6).toFixed(3); m.t.style.transform = `translate(${m.q.x.toFixed(2)}px,${m.q.y.toFixed(2)}px) scale(${lerp(0.94, 1, clamp(v)).toFixed(4)})`; continue; }
      const u = 1 - v;
      m.t.style.transform = `translate(${(m.q.x + m.dx * u).toFixed(2)}px,${(m.q.y + m.dy * u).toFixed(2)}px) scale(${lerp(m.k, 1, v).toFixed(4)})`;
    }
    const o = clamp((v - 0.55) / 0.45).toFixed(3);
    heads.forEach((h) => { h.style.opacity = o; });
  });
  sp.done = () => { for (const m of moves) { m.t.style.opacity = ''; w.place(m.t, +m.t.dataset.i); } heads.forEach((h) => { h.style.opacity = ''; }); };
  sp.set(1);
}
/** the review panel's «Щипок»: the same gesture around the middle of the screen, 2 → 3 → 4 → 3 → 2 */
function demoPinch() {
  const w = walls[S.tab];
  if (!(w instanceof Wall)) { toast('Щипок работает в плитках альбомов и артистов'); return; }
  if (w.cols === 4) S.pinchDir = -1; else if (w.cols === 2) S.pinchDir = 1; else S.pinchDir = S.pinchDir || 1;
  const c = { x: M.W / 2, y: M.H * 0.42 };
  const P = beginPinch(w, [c, c], true), m = S.pinchDir > 0 ? P.inM : P.outM, target = m.ratio * (S.pinchDir > 0 ? 0.98 : 1.02);
  const t0 = performance.now();
  run((dt, now) => {
    const t = clamp((now - t0) / 420), e = t * t * (3 - 2 * t);
    P.sv = lerp(1, target, e); movePinch(P, null);
    if (t >= 1) { endPinch(P); return false; }
  });
}

/* ================= the film: one canvas — the corner is pulled, the film peels back over itself, what is
   left evaporates (web library/film.ts, unchanged in its drawing; the crinkle is felt, not heard) ================= */
const TEX = new Map();
function filmTex(w, h, sticker) {
  const key = `${w}x${h}${sticker ? 's' : ''}`;
  if (TEX.has(key)) return TEX.get(key);
  const dpr = Math.min(3, devicePixelRatio || 1) * zoom, c = document.createElement('canvas');
  c.width = Math.round(w * dpr); c.height = Math.round(h * dpr);
  const x = c.getContext('2d'); x.scale(dpr, dpr);
  x.fillStyle = 'rgba(255,255,255,.06)'; x.fillRect(0, 0, w, h);
  const dx = 0.927, dy = 0.375, L = w * dx + h * dy, g = x.createLinearGradient(w / 2 - (dx * L) / 2, h / 2 - (dy * L) / 2, w / 2 + (dx * L) / 2, h / 2 + (dy * L) / 2);
  [[0, 0], [0.34, 0], [0.4, 0.12], [0.46, 0.03], [0.52, 0], [0.7, 0], [0.74, 0.07], [0.79, 0], [1, 0]].forEach(([o, a]) => g.addColorStop(o, `rgba(255,255,255,${a})`));
  x.fillStyle = g; x.fillRect(0, 0, w, h);
  x.strokeStyle = 'rgba(255,255,255,.32)'; x.lineWidth = 1; x.strokeRect(0.5, 0.5, w - 1, h - 1);
  x.fillStyle = 'rgba(255,255,255,.22)'; x.fillRect(1, 1, w - 2, 2);
  if (sticker) {
    const small = w < 150, fsz = small ? 9.5 : 11, pad = small ? 6 : 9;
    x.save(); x.translate(pad, pad + 1); x.rotate((-4 * Math.PI) / 180);
    x.font = `600 ${fsz}px Geist, system-ui, sans-serif`;
    const bw = x.measureText('не слушал').width + (small ? 17 : 22), bh = small ? 16 : 19;
    x.shadowColor = 'rgba(0,0,0,.3)'; x.shadowBlur = 4; x.shadowOffsetY = 2; x.fillStyle = '#f4efe4';
    x.beginPath(); x.roundRect ? x.roundRect(0, 0, bw, bh, small ? 5 : 6) : x.rect(0, 0, bw, bh); x.fill(); x.shadowColor = 'transparent';
    x.fillStyle = '#e2552f'; x.beginPath(); x.arc(small ? 7 : 9.5, bh / 2, small ? 2 : 2.5, 0, Math.PI * 2); x.fill();
    x.fillStyle = '#2a2620'; x.textBaseline = 'middle'; x.fillText('не слушал', small ? 12 : 16, bh / 2 + 0.5); x.restore();
  }
  TEX.set(key, c);
  return c;
}
function peel(host, film, done) {
  if (!film || still()) { film?.remove(); done(); return; }
  vib('Crinkle');
  const w = host.offsetWidth, h = host.offsetHeight, tex = filmTex(w, h, w > 100), dpr = tex.width / w;
  film.style.visibility = 'hidden';
  const cv = document.createElement('canvas');
  cv.className = 'peel'; cv.width = tex.width; cv.height = tex.height;
  host.append(cv);
  const x = cv.getContext('2d'); x.scale(dpr, dpr);
  const L = Math.hypot(w, h), ux = -w / L, uy = h / L;
  const v = (a, b, p) => (a - w) * ux + b * uy - p;
  const sq = [[0, 0], [w, 0], [w, h], [0, h]];
  const clip = (poly, p, keep) => {
    const out = [];
    for (let i = 0; i < poly.length; i++) {
      const A = poly[i], B = poly[(i + 1) % poly.length], va = v(A[0], A[1], p), vb = v(B[0], B[1], p);
      const ia = keep ? va >= 0 : va < 0, ib = keep ? vb >= 0 : vb < 0;
      if (ia) out.push(A);
      if (ia !== ib) { const t = va / (va - vb); out.push([A[0] + (B[0] - A[0]) * t, A[1] + (B[1] - A[1]) * t]); }
    }
    return out;
  };
  const path = (pts) => { x.beginPath(); pts.forEach(([a, b], i) => (i ? x.lineTo(a, b) : x.moveTo(a, b))); x.closePath(); };
  const ease = (t) => (t < 0.18 ? 0.08 * (1 - Math.pow(1 - t / 0.18, 3)) : ((k) => 0.08 + (1.02 - 0.08) * (k < 0.5 ? 4 * k * k * k : 1 - Math.pow(-2 * k + 2, 3) / 2))((t - 0.18) / 0.82));
  const T0 = performance.now(), dur = 760, sb = Math.max(4, w * 0.05);
  let gone = false;
  run((dt, now) => {
    const t = Math.min(1, (now - T0) / dur), p = ease(t) * L;
    x.clearRect(0, 0, w, h);
    const rest = clip(sq, p, true);
    if (rest.length > 2) { x.save(); path(rest); x.clip(); x.drawImage(tex, 0, 0, w, h); x.restore(); }
    const fl = clip(sq, p, false).map(([a, b]) => { const d = v(a, b, p); return [a - 2 * d * ux, b - 2 * d * uy]; });
    if (fl.length > 2 && p > 1) {
      const fx = w + ux * p, fy = uy * p, g = x.createLinearGradient(fx, fy, fx + ux * p, fy + uy * p);
      g.addColorStop(0, 'rgba(255,255,255,.75)'); g.addColorStop(0.1, 'rgba(238,240,247,.36)'); g.addColorStop(1, 'rgba(214,218,230,.16)');
      x.save(); x.shadowColor = 'rgba(0,0,0,.38)'; x.shadowBlur = sb; x.shadowOffsetX = -sb * 0.3; x.shadowOffsetY = sb * 0.5; path(fl); x.fillStyle = g; x.fill(); x.restore();
    }
    if (t > 0.8 && !gone) {
      gone = true;
      cv.animate([{ opacity: 1, transform: 'none' }, { opacity: 0, transform: 'translate(-6px,-10px) scale(1.04)' }], { duration: 380, easing: 'cubic-bezier(.2,.7,.3,1)', fill: 'forwards' })
        .finished.then(() => cv.remove(), () => cv.remove());
    }
    if (t >= 1) return false;
  });
  host.animate([{ transform: 'none' }, { transform: 'translateY(-2px) rotate(-.4deg)', offset: 0.15 }, { transform: 'none' }], { duration: 520, easing: 'cubic-bezier(.34,1.56,.64,1)' });
  setTimeout(() => { film.remove(); done(); }, 620);
}
/** opened and not played: the film is pulled on again and the sticker slapped back */
function rewrap(cv) {
  if (!cv || cv.querySelector('.film')) return;
  cv.insertAdjacentHTML('beforeend', '<span class="film rewrap"><span class="sticker">не слушал</span></span>');
  vib('Slap');
}

/* ================= scrubber: appears while scrolling; held, it names the group and scrubs ================= */
const scrub = { el: $('#scrub'), th: $('#scrubThumb'), lab: $('#scrubLabel'), timer: 0, held: false, g: null };
function scrubTrack(p) { const h = scrub.el.clientHeight - 46; return Math.max(1, h); }
function scrubOnScroll(p) {
  const w = walls[p.key];
  if (!w || !w.groups || w.groups.length < 2) return;
  const max = p.el.scrollHeight - p.el.clientHeight;
  if (max < p.el.clientHeight * 1.5) return;
  scrub.el.classList.add('on');
  const y = (p.el.scrollTop / max) * scrubTrack(p);
  scrub.th.style.transform = `translateY(${y.toFixed(1)}px)`;
  scrub.lab.style.transform = scrub.held ? `translateY(${(y + 3).toFixed(1)}px)` : '';
  if (scrub.held) scrub.lab.style.top = '0';
  clearTimeout(scrub.timer);
  if (!scrub.held) scrub.timer = setTimeout(() => scrub.el.classList.remove('on'), 1000);
}
function scrubName(w, p) {
  const st = p.el.scrollTop - w.top + p.el.clientHeight * 0.25;
  let idx = 0;
  const pos = w.pos;
  for (let i = 0; i < pos.length; i++) { if (pos[i].y > st) break; idx = i; }
  return w.groupAt(idx);
}
scrub.el.addEventListener('pointerdown', (e) => {
  const p = panes[S.tab], w = walls[S.tab];
  if (!w || !scrub.el.classList.contains('on')) return;
  e.stopPropagation(); cap(scrub.el, e.pointerId);
  scrub.held = true; scrub.el.classList.add('held'); p.ds.stop();
  const r = box(scrub.el), max = p.el.scrollHeight - p.el.clientHeight, track = scrubTrack(p);
  const go = (ev) => {
    const y = clamp((local(ev).y - r.y - 23) / track);
    p.el.scrollTop = y * max;
    const g = scrubName(w, p);
    if (g !== scrub.g) {
      const edge = g === w.groups[0] || g === w.groups[w.groups.length - 1];
      if (scrub.g) vib(edge ? 'Edge' : 'Group');
      scrub.g = g;
      scrub.lab.innerHTML = (g.cc && DATA.flags[g.cc] ? `<img src="${DATA.flags[g.cc]}" alt="">` : '') + esc(g.name) + `<small>${g.items.length}</small>`;
    }
    scrubOnScroll(p);
  };
  go(e);
  const move = (ev) => go(ev);
  const up = () => {
    scrub.el.removeEventListener('pointermove', move); scrub.el.removeEventListener('pointerup', up); scrub.el.removeEventListener('pointercancel', up);
    scrub.held = false; scrub.g = null; scrub.el.classList.remove('held');
    clearTimeout(scrub.timer); scrub.timer = setTimeout(() => scrub.el.classList.remove('on'), 900);
  };
  scrub.el.addEventListener('pointermove', move); scrub.el.addEventListener('pointerup', up); scrub.el.addEventListener('pointercancel', up);
});

/* ================= pull to search ================= */
const pullCap = $('#pullCap');
pullCap.innerHTML = icon('Search') + '<span>Потяни — поиск</span>';
const PULL = 76;
function pullFor(p) {
  let over = false;
  return {
    start() { over = false; },
    move(d) {
      const t = clamp(d / PULL);
      pullCap.style.opacity = clamp((t - 0.15) / 0.5).toFixed(3);
      pullCap.style.transform = `translateY(${(lerp(-20, 10, t) + Math.max(0, d - PULL) * 0.25).toFixed(1)}px) scale(${lerp(0.6, 1, t).toFixed(3)})`;
      const o = d >= PULL;
      if (o !== over) { over = o; if (o) vib('Pull'); pullCap.lastElementChild.textContent = o ? 'Отпусти — поиск' : 'Потяни — поиск'; }
    },
    end(d) {
      const go = d >= PULL;
      pullCap.animate([{ opacity: getComputedStyle(pullCap).opacity, transform: pullCap.style.transform }, { opacity: 0, transform: 'translateY(-14px) scale(.7)' }], { duration: 180, easing: 'ease-in', fill: 'forwards' })
        .finished.then((a) => { pullCap.style.opacity = '0'; pullCap.style.transform = ''; a.cancel(); });
      if (go) openSearch();
    },
  };
}

/* ================= the menu: sorts, then the view ================= */
$('#btnMenu').addEventListener('click', (e) => {
  const kind = S.tab;
  if (kind !== 'albums' && kind !== 'artists') return;
  const view = S.view[kind];
  const html = `<div class="mm-cap cap">Сортировка</div>` + SORTS[kind].map(([k, n, d]) =>
    `<button class="mm-opt" role="menuitemradio" data-sort="${k}" aria-checked="${S.sort[kind] === k}"${k === 'sound' ? ' aria-disabled="true"' : ''}><span class="t"><b>${n}</b><small>${d}</small></span>${icon('Check')}</button>`).join('')
    + `<div class="mm-hr"></div><div class="mm-cap cap">Вид</div><div class="seg" role="radiogroup"><i class="seg-hl"></i><button data-view="grid" aria-pressed="${view === 'grid'}">${icon('Grid')}Плитки</button><button data-view="rows" aria-pressed="${view === 'rows'}">${icon('List')}Строки</button></div>`;
  openMorph(e.currentTarget, html, {
    glass: 'deep', width: 292,
    place: (b, w) => ({ x: clamp(b.x + b.w - w + 4, 10, M.W - w - 10), y: b.y - 2 }),
    onOpen: (root) => {
      const hl = $('.seg-hl', root), seg = $('.seg', root);
      const hs = new Spring(view === 'rows' ? 1 : 0, SPR(0.34, 0.78), (v) => { hl.style.transform = `translateX(${(v * (seg.clientWidth - 6) / 2).toFixed(1)}px)`; });
      hs.snap(hs.v);
      root.addEventListener('click', (ev) => {
        const o = ev.target.closest('[data-sort]'), vb = ev.target.closest('[data-view]');
        if (o) {
          if (o.dataset.sort === 'sound') { toast('В этом снимке нет карты звучания'); return; }
          $$('[data-sort]', root).forEach((b) => b.setAttribute('aria-checked', b === o));
          if (S.sort[kind] !== o.dataset.sort) { S.sort[kind] = o.dataset.sort; setTimeout(() => { closeMorph(); regroup(kind); }, 140); }
          else setTimeout(() => closeMorph(), 120);
        }
        if (vb && S.view[kind] !== vb.dataset.view) {
          S.view[kind] = vb.dataset.view; hs.set(vb.dataset.view === 'rows' ? 1 : 0);
          $$('[data-view]', root).forEach((b) => b.setAttribute('aria-pressed', b === vb));
          setTimeout(() => { closeMorph(); regroup(kind); }, 260);
        }
      });
    },
  });
});
/** a new order or view settles in place under the bar: the old wall gives, the new rises (web «regroup») */
function regroup(kind) {
  const p = panes[kind], old = p.inner.firstElementChild;
  const swap = () => { p.el.scrollTop = 0; writeC(0); buildCollection(kind, { settle: true }); };
  if (!old || still()) { swap(); return; }
  old.animate([{ opacity: 1, transform: 'none' }, { opacity: 0, transform: 'scale(.985)' }], { duration: 160, easing: 'ease-in', fill: 'forwards' }).onfinish = swap;
}

/* ================= playlists ================= */
function buildPlaylists() {
  const p = panes.playlists;
  p.inner.innerHTML = '';
  p.el.classList.toggle('banner', S.state === 'offline');
  if (S.state === 'loading') { p.inner.append(skeleton('playlists')); return; }
  if (S.state === 'error') { p.inner.append(stateBox('albums')); return; }
  let list = S.state === 'empty' ? [] : S.state === 'one' ? S.lists.slice(0, 1) : S.lists;
  if (S.state === 'thousand') list = Array.from({ length: 60 }, (_, i) => ({ ...S.lists[i % S.lists.length], id: 'pl' + i }));
  if (S.state === 'long') list = list.map((x, i) => (i % 2 ? x : { ...x, name: x.name + ' — на долгую дорогу домой под дождём' }));
  const g = document.createElement('div');
  g.className = 'pls';
  g.innerHTML = list.map((x) => plCard(x)).join('') + `<button class="plc new" id="plNew"><span class="plus">${icon('Plus')}</span><b>Новый плейлист</b></button>`;
  if (!list.length) p.inner.insertAdjacentHTML('beforeend', '<div class="state-box" style="padding:20px 32px 8px"><b>Плейлистов пока нет</b><p>Собери первый — или добавляй песни в плейлист прямо из плеера.</p></div>');
  p.inner.append(g);
  develop(g);
  if (!p.entered && !still()) cascade($$('.plc', g), { by: 12 });
  p.entered = true;
  g.addEventListener('click', (e) => {
    const c = e.target.closest('.plc');
    if (!c) return;
    if (c.id === 'plNew') newPlaylist(c); else openList(S.lists.find((x) => x.id === c.dataset.id) || list.find((x) => x.id === c.dataset.id), c);
  });
}
function mosaic(x) {
  const c = S.state === 'nocovers' ? [] : x.c;
  if (!c.length) return `<span class="mos empty">${icon('List')}</span>`;
  const four = c.length >= 4 ? c.slice(0, 4) : [c[0]];
  return `<span class="mos${four.length === 1 ? ' one' : ''}">${four.map((k) => `<img src="${IMGS(k)}" alt="" decoding="async">`).join('')}</span>`;
}
function plCard(x, cls = '') {
  return `<button class="plc ${cls}" data-id="${esc(x.id)}" style="--tint:${x.tint}">${mosaic(x)}<b>${esc(x.name)}</b><small>${x.n} ${plural(x.n, 'песня', 'песни', 'песен')}</small></button>`;
}
/** the «Новый плейлист» card itself becomes the window (container transform), not a new one over it */
function newPlaylist(card) {
  openMorph(card, `<div class="np"><h3>Новый плейлист</h3><label class="np-field"><input id="npName" placeholder="Название" maxlength="60" autocomplete="off"></label><div class="np-acts"><button class="pill" data-np="cancel">Отмена</button><button class="pill solid" data-np="ok">Создать</button></div></div>`, {
    glass: 'deep', block: true, r0: 20, width: Math.min(M.W - 32, 340), dim: 0.32,
    place: (b, w, h) => ({ x: clamp(b.x + b.w / 2 - w / 2, 16, M.W - w - 16), y: clamp(b.y + b.h / 2 - h / 2, 90, M.H - 76 - h - 290) }),
    onOpen: (root) => {
      const inp = $('#npName', root);
      setTimeout(() => inp.focus({ preventScroll: true }), 260);
      const ok = () => {
        const name = inp.value.trim() || 'Мой плейлист';
        const x = { id: 'new' + Date.now(), name, n: 0, c: [], tint: '#7a6cff', tr: [] };
        S.lists.unshift(x);
        vib('Create');
        closeMorph();
        setTimeout(() => {
          const g = $('.pls', panes.playlists.inner);
          g.insertAdjacentHTML('afterbegin', plCard(x, 'pop'));
          toast(`«${name}» создан`);
        }, 200);
      };
      root.addEventListener('click', (ev) => { const b = ev.target.closest('[data-np]'); if (!b) return; if (b.dataset.np === 'ok') ok(); else closeMorph(); });
      inp.addEventListener('keydown', (ev) => { if (ev.key === 'Enter') ok(); });
    },
  });
}

/* ================= what the library opens: the album, the artist, the playlist (stubs of the real screens) ================= */
const stack = [];                                                // [{ page, back() }]
function pushPage(page, back) { stack.push({ page, back }); }
function goBack() { const top = stack.pop(); if (top) top.back(); }
document.addEventListener('keydown', (e) => {
  if (e.key !== 'Escape') return;
  if (mn.open) closeMorph(); else if (!$('#search').hidden) closeSearch(); else goBack();
});
/** the picture itself travels: a clipped copy from where it was seen to its slot, the radius easing to the slot's */
function fly(fromEl, toEl, { r0 = 8, r1 = 0, src, back = false, done } = {}) {
  const a = box(fromEl), b = box(toEl);
  if (still() || !a.w || !b.w) { done && done(); return; }
  const f = document.createElement('div');
  f.className = 'flyer';
  f.innerHTML = `<img src="${src}" alt="">`;
  f.style.width = b.w + 'px'; f.style.height = b.h + 'px';
  phone.append(f);
  const sp = new Spring(0, back ? SPR(0.36) : FLIGHT, (t) => {
    const x = lerp(a.x, b.x, t), y = lerp(a.y, b.y, t), sx = lerp(a.w, b.w, t) / b.w, sy = lerp(a.h, b.h, t) / b.h;
    f.style.transform = `translate(${x.toFixed(2)}px,${y.toFixed(2)}px) scale(${sx.toFixed(4)},${sy.toFixed(4)})`;
    f.style.borderRadius = `${(lerp(r0, r1, t) / sx).toFixed(2)}px / ${(lerp(r0, r1, t) / sy).toFixed(2)}px`;
  });
  sp.on(0, sp);
  sp.done = () => { done && done(); requestAnimationFrame(() => f.remove()); };
  sp.set(1);
  return f;
}
function setPlaying(x, cover) {
  S.playing = x; S.paused = false;
  $('#miniTitle').textContent = x.t; $('#miniArtist').textContent = x.ar || '';
  const art = $('#miniArt');
  art.innerHTML = cover ? `<img src="${cover}" alt="">` : '';
  art.classList.remove('pop'); void art.offsetWidth; art.classList.add('pop');
  $('#miniPlay').innerHTML = PAUSE; $('#miniPlay').setAttribute('aria-label', 'Пауза');
}
$('#miniPlay').addEventListener('click', (e) => { e.stopPropagation(); S.paused = !S.paused; vib('Press'); e.currentTarget.innerHTML = S.paused ? PLAY : PAUSE; e.currentTarget.setAttribute('aria-label', S.paused ? 'Слушать' : 'Пауза'); });
$('#miniNext').addEventListener('click', (e) => { e.stopPropagation(); toast('Следующая песня — в плеере'); });
$('#mini').addEventListener('click', () => toast('Плеер — готовый экран «Кино», здесь его нет'));

function openAlbum(a, srcCv, wasSealed, fromPage = lib) {
  const page = $('#pgAlbum'), inner = $('#alIn'), base = albumById.get(a.base || a.id) || a;
  const tracks = base.tr || [];
  const heard = tracks.filter((t) => t[3] > 0).length;
  const note = !base.p && !S.played.has(base.id) ? 'Ещё не распечатан — самое время' : `${base.p} ${times(base.p)} вместе${base.last ? ' · последний — ' + new Date(base.last).toLocaleDateString('ru-RU', { day: 'numeric', month: 'long' }) : ''}`;
  inner.innerHTML = `<div class="al-cover" style="--mean:${a.mean || '#2a2a32'}">${a.img ? `<img src="${IMGS(a.img)}" alt=""><img class="big" src="${IMGS(a.img, true)}" alt="">` : coverHTML(a)}</div>`
    + `<div class="al-meta"><h2>${esc(a.t)}</h2><div class="by"><button class="link" data-artist="${esc(a.arId || '')}"><span>${esc(a.ar)}</span>${icon('ChevronRight')}</button>${a.y ? `<span>${a.y}</span>` : ''}</div>`
    + `<div class="al-acts"><button class="pill lg" id="alPlay">${PLAY}<span>Слушать</span></button><span class="note">${esc(note)}</span></div></div>`
    + `<div class="al-tracks">${tracks.map((t, i) => trackRow({ t: t[1], d: t[2] }, { no: i + 1 })).join('')}</div>`
    + `<p class="stub-note">Упрощённая страница: в приложении здесь готовый «Конверт» (2.5) — обложка садится в слот, лист раскрывается на петле. В этом раунде важен вход в неё и возврат.</p>`;
  $('#alScroll').scrollTop = 0;
  const cover = $('.al-cover', inner), big = $('img.big', inner);
  if (big) { big.style.opacity = '0'; big.onload = () => big.animate([{ opacity: 0 }, { opacity: 1 }], { duration: 400, fill: 'forwards' }); }
  page.hidden = false;
  const meta = [$('.al-meta', inner), $('.al-tracks', inner), $('.stub-note', inner)];
  const src = a.img ? IMGS(a.img) : null;
  if (src && srcCv && !still()) {
    cover.style.visibility = 'hidden'; srcCv.style.visibility = 'hidden';
    fly(srcCv, cover, { r0: parseFloat(getComputedStyle(srcCv).borderRadius) || 8, r1: 0, src, done: () => { cover.style.visibility = ''; srcCv.style.visibility = ''; } });
    pageFocus(fromPage, page, { keep: true });
    meta.forEach((m, i) => m.animate([{ opacity: 0, transform: 'translateY(26px)' }, { opacity: 1, transform: 'none' }], { duration: 460, delay: 140 + i * 50, easing: 'cubic-bezier(.22,.9,.3,1)', fill: 'backwards' }));
  } else pageFocus(fromPage, page, { keep: true });
  let playedNow = false;
  $('#alPlay').onclick = () => { playedNow = true; S.played.add(base.id); vib('Press'); setPlaying(a, src); $('#alPlay').innerHTML = `${PAUSE}<span>Играет</span>`; toast(wasSealed ? 'Плёнка снята — альбом больше не запечатан' : `Играет «${a.t}»`); };
  $('[data-artist]', inner).onclick = (e) => { const ar = artistById.get(e.currentTarget.dataset.artist); if (ar) openArtist(ar, null, page); };
  pushPage(page, () => {
    const scrolled = $('#alScroll').scrollTop > M.W * 0.7;
    const back = () => {
      if (wasSealed && !playedNow && !S.played.has(base.id)) { const cv2 = srcCv && srcCv.isConnected ? srcCv : null; if (cv2) setTimeout(() => rewrap(cv2), 60); }
      if (playedNow) refreshSealed();
    };
    fromPage.hidden = false; fromPage.style.visibility = '';
    if (src && srcCv && srcCv.isConnected && !scrolled && !still()) {
      srcCv.style.visibility = 'hidden';
      fly(cover, srcCv, { r0: 0, r1: parseFloat(getComputedStyle(srcCv).borderRadius) || 8, src, back: true, done: () => { srcCv.style.visibility = ''; back(); } });
      cover.style.visibility = 'hidden';
      pageFocus(page, fromPage, { back: true });
    } else { pageFocus(page, fromPage, { back: true }); back(); }
  });
}
/** a played album loses its film in every wall where it is seen */
function refreshSealed() {
  for (const k of ['albums']) {
    const w = walls[k];
    if (!w) continue;
    for (const [i, t] of w.tiles) if (!sealed(w.items[i])) t.querySelector('.film')?.remove();
    const rows = w instanceof Rows ? w.rows : null;
    if (rows) for (const [i, r] of rows) if (!sealed(w.items[i])) { r.querySelector('.film')?.remove(); r.querySelector('.seal')?.remove(); }
  }
}
$('#alBack').addEventListener('click', goBack);

function openArtist(ar, srcCv, fromPage = lib) {
  const page = $('#pgArtist'), inner = $('#arIn'), base = artistById.get(ar.base || ar.id) || ar;
  const albums = DATA.albums.filter((a) => a.arId === base.id).sort((a, b) => (a.y || 0) - (b.y || 0));
  const src = ar.img ? IMGS(ar.img) : null;
  inner.innerHTML = `<div class="ar-frame" style="--mean:${ar.mean || '#2a2a32'}">${src ? `<img src="${src}" alt=""><img class="big" src="${IMGS(ar.img, true)}" alt="">` : coverHTML(ar)}</div>`
    + `<div class="ar-meta"><h2>${esc(ar.name)}</h2><div class="facts">${base.cc && DATA.flags[base.cc] ? `<img src="${DATA.flags[base.cc]}" alt="">${esc(countryName(base.cc))} · ` : ''}${base.n} ${plural(base.n, 'песня', 'песни', 'песен')}${base.p ? ` · ${base.p} ${times(base.p)}` : ''}</div>`
    + `<div class="al-acts"><button class="pill lg" id="arPlay">${PLAY}<span>Слушать</span></button><button class="pill">Поток артиста</button></div></div>`
    + (albums.length ? `<h3 class="sec-h">Альбомы</h3><div class="ar-albums">${albums.map((a) => `<button data-al="${esc(a.id)}"><span class="cv" style="--mean:${a.mean}">${coverHTML(a)}</span><small>${esc(a.t)}</small></button>`).join('')}</div>` : '')
    + `<p class="stub-note">Упрощённая страница: в приложении здесь готовый «Кадр» (2.5) — «Ты и …», ось лет, поток артиста. В этом раунде важен вход из стены: фото растёт в кадр.</p>`;
  develop(inner);
  $('#arScroll').scrollTop = 0;
  const frame = $('.ar-frame', inner), big = $('img.big', inner);
  if (big) { big.style.opacity = '0'; big.onload = () => big.animate([{ opacity: 0 }, { opacity: 1 }], { duration: 400, fill: 'forwards' }); }
  page.hidden = false;
  const meta = [$('.ar-meta', inner), ...$$('.sec-h,.ar-albums,.stub-note', inner)];
  if (src && srcCv && !still()) {
    frame.style.visibility = 'hidden'; srcCv.style.visibility = 'hidden';
    fly(srcCv, frame, { r0: parseFloat(getComputedStyle(srcCv).borderRadius) || 8, r1: 0, src, done: () => { frame.style.visibility = ''; srcCv.style.visibility = ''; } });
    pageFocus(fromPage, page, { keep: true });
    meta.forEach((m, i) => m.animate([{ opacity: 0, transform: 'translateY(22px)' }, { opacity: 1, transform: 'none' }], { duration: 460, delay: 160 + i * 50, easing: 'cubic-bezier(.22,.9,.3,1)', fill: 'backwards' }));
  } else pageFocus(fromPage, page, { keep: true });
  $('#arPlay').onclick = () => { vib('Press'); const t = DATA.songs.find((s) => s[2] === base.name); if (t) { const al = albumById.get(t[3]); setPlaying({ t: t[1], ar: base.name }, al && IMGS(al.img)); } };
  inner.onclick = (e) => { const b = e.target.closest('[data-al]'); if (b) { const a = albumById.get(b.dataset.al); openAlbum(a, $('.cv', b), sealed(a), page); } };
  pushPage(page, () => {
    fromPage.hidden = false; fromPage.style.visibility = '';
    const scrolled = $('#arScroll').scrollTop > M.W * 0.6;
    if (src && srcCv && srcCv.isConnected && !scrolled && !still()) {
      srcCv.style.visibility = 'hidden';
      fly(frame, srcCv, { r0: 0, r1: parseFloat(getComputedStyle(srcCv).borderRadius) || 8, src, back: true, done: () => { srcCv.style.visibility = ''; } });
      frame.style.visibility = 'hidden';
      pageFocus(page, fromPage, { back: true });
    } else pageFocus(page, fromPage, { back: true });
  });
}
$('#arBack').addEventListener('click', goBack);

function openList(x) {
  if (!x) return;
  const page = $('#pgList'), inner = $('#plIn');
  const rows = x.tr.map((id) => DATA.songs.find((s) => s[0] === id)).filter(Boolean);
  inner.innerHTML = `<div class="pl-head" style="--tint:${x.tint}">${mosaic(x)}<div><h2>${esc(x.name)}</h2><small>${x.n} ${plural(x.n, 'песня', 'песни', 'песен')}</small></div></div>`
    + `<div class="al-tracks">${rows.map((s) => { const al = albumById.get(s[3]); return trackRow({ t: s[1], d: (al?.tr.find((t) => t[0] === s[0]) || [0, 0, 0])[2] }, { sub: s[2], art: al && IMGS(al.img) }); }).join('') || '<p class="state-box" style="padding:30px"><b>Пока пусто</b></p>'}</div>`
    + `<p class="stub-note">Нынешняя страница плейлиста: её новый дизайн — отдельный раунд.</p>`;
  $('#plScroll').scrollTop = 0;
  pageFocus(lib, page, { keep: true });
  pushPage(page, () => { lib.hidden = false; lib.style.visibility = ''; pageFocus(page, lib, { back: true }); });
}
$('#plBack').addEventListener('click', goBack);

/* ================= search: the field above the keyboard, the kind of each answer told apart ================= */
const searchEl = $('#search'), sIn = $('#searchIn'), sInput = $('#searchInput');
const KBD = ['йцукенгшщзх', 'фывапролджэ', '⇧ячсмитьбю⌫', ['123', ',', 'пробел', '.', '⏎']];
$('#kbd').innerHTML = KBD.map((r) => `<div>${(Array.isArray(r) ? r : [...r]).map((k) => `<span${k.length > 1 ? ' class="w"' : ''}>${k}</span>`).join('')}</div>`).join('');
const norm = (s) => String(s || '').toLowerCase().replace(/ё/g, 'е');
function openSearch() {
  if (!searchEl.hidden) return;
  closeMorph(true);
  searchEl.classList.toggle('touch', matchMedia('(pointer: coarse)').matches);
  searchEl.hidden = false;
  sInput.value = ''; $('#searchClear').hidden = true;
  renderResults('');
  if (!still()) {
    searchEl.animate([{ opacity: 0 }, { opacity: 1 }], { duration: 220, easing: 'ease-out' });
    $('.search-bar', searchEl).animate([{ transform: 'translateY(90px) scale(.92)', opacity: 0 }, { transform: 'none', opacity: 1 }], { duration: 520, easing: 'cubic-bezier(.34,1.4,.64,1)' });
    $('#kbd').animate([{ transform: 'translateY(100%)' }, { transform: 'none' }], { duration: 340, easing: 'cubic-bezier(.16,1,.3,1)' });
  }
  setTimeout(() => sInput.focus({ preventScroll: true }), 60);
}
function closeSearch() {
  if (searchEl.hidden) return;
  sInput.blur();
  if (still()) { searchEl.hidden = true; return; }
  $('.search-bar', searchEl).animate([{ transform: 'none', opacity: 1 }, { transform: 'translateY(70px) scale(.94)', opacity: 0 }], { duration: 200, easing: 'ease-in', fill: 'forwards' });
  $('#kbd').animate([{ transform: 'none' }, { transform: 'translateY(100%)' }], { duration: 220, easing: 'ease-in', fill: 'forwards' });
  searchEl.animate([{ opacity: 1 }, { opacity: 0 }], { duration: 240, delay: 40, easing: 'ease-in', fill: 'forwards' }).onfinish = () => { searchEl.hidden = true; searchEl.getAnimations({ subtree: true }).forEach((a) => a.cancel()); };
}
$('#btnSearch').addEventListener('click', openSearch);
$('#searchClose').addEventListener('click', closeSearch);
$('#searchClear').addEventListener('click', () => { sInput.value = ''; $('#searchClear').hidden = true; renderResults(''); sInput.focus(); });
let sTimer = 0;
sInput.addEventListener('input', () => { $('#searchClear').hidden = !sInput.value; clearTimeout(sTimer); sTimer = setTimeout(() => renderResults(sInput.value), 90); });
const mark = (s, q) => { if (!q) return esc(s); const i = norm(s).indexOf(q); return i < 0 ? esc(s) : esc(s.slice(0, i)) + '<mark>' + esc(s.slice(i, i + q.length)) + '</mark>' + esc(s.slice(i + q.length)); };
function renderResults(raw) {
  const q = norm(raw.trim());
  const rank = (name) => { const n = norm(name); return !q ? 0 : n.startsWith(q) ? 0 : n.includes(' ' + q) ? 1 : n.includes(q) ? 2 : -1; };
  const pick = (list, name, n, by) => list.map((x) => [x, rank(name(x))]).filter(([, r]) => r >= 0).sort((a, b) => a[1] - b[1] || by(b[0]) - by(a[0])).slice(0, n).map(([x]) => x);
  const ar = q ? pick(DATA.artists, (x) => x.name, 3, (x) => x.p) : DATA.artists.slice().sort((a, b) => b.p - a.p).slice(0, 3);
  const al = q ? pick(DATA.albums, (x) => x.t + ' ' + x.ar, 4, (x) => x.p) : DATA.albums.slice().sort((a, b) => b.p - a.p).slice(0, 3);
  const so = q ? pick(DATA.songs, (x) => x[1], 6, (x) => x[4]) : [];
  let h = '';
  if (!q) h += '<div class="sr-cap cap">Чаще всего слушаешь</div>';
  if (ar.length) h += (q ? '<div class="sr-cap cap">Артисты</div>' : '') + ar.map((x) => `<button class="sr-row artist" data-ar="${esc(x.id)}"><span class="sr-pic" style="--mean:${x.mean}">${x.img ? `<img src="${IMGS(x.img)}" alt="">` : '<span class="ph"></span>'}</span><span class="sr-tx"><b>${mark(x.name, q)}</b><small><i></i>Артист · ${x.n} ${plural(x.n, 'песня', 'песни', 'песен')}</small></span></button>`).join('');
  if (al.length) h += (q ? '<div class="sr-cap cap">Альбомы</div>' : '') + al.map((x) => `<button class="sr-row album" data-al="${esc(x.id)}"><span class="sr-pic" style="--mean:${x.mean}">${x.img ? `<img src="${IMGS(x.img)}" alt="">` : '<span class="ph"></span>'}</span><span class="sr-tx"><b>${mark(x.t, q)}</b><small><i></i>Альбом · ${esc(x.ar)}${x.y ? ' · ' + x.y : ''}</small></span></button>`).join('');
  if (so.length) h += '<div class="sr-cap cap">Песни</div>' + so.map((s) => { const a = albumById.get(s[3]); return `<button class="sr-row song" data-so="${esc(s[0])}"><span class="sr-pic" style="--mean:${a?.mean}">${a?.img ? `<img src="${IMGS(a.img)}" alt="">` : '<span class="ph"></span>'}<i>${NOTE}</i></span><span class="sr-tx"><b>${mark(s[1], q)}</b><small><i></i>Песня · ${esc(s[2])}</small></span></button>`; }).join('');
  if (q && !ar.length && !al.length && !so.length) h = `<p class="sr-none">Ничего по запросу «${esc(raw.trim())}». Поиск идёт по названиям в твоей библиотеке — без ИИ.</p>`;
  sIn.innerHTML = h;
  if (!still()) $$('.sr-row,.sr-cap', sIn).slice(-14).forEach((el, i) => { el.classList.add('sr-in'); el.style.animationDelay = i * 14 + 'ms'; });
  const res = $('#searchRes'); res.scrollTop = res.scrollHeight;
}
sIn.addEventListener('click', (e) => {
  const r = e.target.closest('.sr-row');
  if (!r) return;
  if (r.dataset.ar) { const x = artistById.get(r.dataset.ar); const pic = $('img', r); closeSearch(); setTimeout(() => openArtist(x, null), 120); }
  if (r.dataset.al) { const x = albumById.get(r.dataset.al); closeSearch(); setTimeout(() => openAlbum(x, null, sealed(x)), 120); }
  if (r.dataset.so) { const s = DATA.songs.find((t) => t[0] === r.dataset.so), a = albumById.get(s[3]); vib('Press'); setPlaying({ t: s[1], ar: s[2] }, a && IMGS(a.img)); toast(`Играет «${s[1]}»`); }
});
sInput.addEventListener('keydown', (e) => { if (e.key === 'Enter') { const first = $('.sr-row', sIn); first && first.click(); } });
dragScroll($('#searchRes'));

/* ================= the shell around: the bottom bar ================= */
$('#tabbar').addEventListener('click', (e) => {
  const t = e.target.closest('.tab');
  if (!t) return;
  if (t.dataset.t === 'library') { if (stack.length) { while (stack.length) goBack(); } else panes[S.tab].ds.to(0); return; }
  toast(`«${t.textContent.trim()}» — не в этом раунде`);
});
['albums', 'artists'].forEach(bindCollection);
