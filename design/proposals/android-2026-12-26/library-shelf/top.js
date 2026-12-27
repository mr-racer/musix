// top.js — one line of navigation: the sections as the large title («Имена») or one title with a list («Меню»);
// the groups' strip becomes the wall's own heading, which stays while the wall moves.
const NEWTOP = TOP !== 'old', LINE = 52, STICK = 84;
let sortSrc = null;
if (NEWTOP) {
  lib.classList.add('new', TOP === 'menu' ? 'menu1' : 'pivot');
  $$('.lh-tab', tabsIn).forEach((t) => { const n = t.firstChild, s = document.createElement('span'); s.textContent = n.textContent; n.replaceWith(s); });
  tabsIn.insertAdjacentHTML('beforeend', `<i class="pv-chev">${icon('ChevronDown')}</i>`);
  $('.lh-tools').insertAdjacentHTML('afterbegin', `<button class="rb lg hbtn" aria-label="История прослушивания">${icon('Clock')}</button>`);
  $('.hbtn').onclick = () => openHist();
}
/* the title: every name has one size and its scale follows the finger, so the next section grows as it comes */
const pv = { w: null };
function pivotDraw() {
  const tabs = $$('.lh-tab', tabsIn);
  if (!pv.w) pv.w = tabs.map((t) => ({ l: t.firstElementChild.offsetWidth, n: t.querySelector('small').offsetWidth }));
  const a = sw.on ? sw.from.key : S.tab, b = sw.on && sw.to ? sw.to.key : a, p = a === b ? 0 : clamp(sw.p), big = lerp(1, 0.74, cNow), sm = 0.56;
  const dir = Math.sign(tabIdx(b) - tabIdx(a)); let x = M.pad;
  if (TOP === 'menu') {
    tabs.forEach((t, i) => {
      const k = t.dataset.k, on = k === a ? 1 - p : k === b ? p : 0, dx = k === a ? -dir * p * 70 : dir * (1 - p) * 70, w = pv.w[i];
      t.style.visibility = on > 0.01 ? '' : 'hidden'; t.style.opacity = clamp(on * 1.7 - 0.7).toFixed(3); t.style.width = w.l * big + 40 + 'px';
      t.style.transform = `translateX(${(M.pad + dx).toFixed(1)}px)`; t.firstElementChild.style.transform = `scale(${big.toFixed(4)})`;
      t.querySelector('small').style.transform = `translateX(${(w.l * big + 28).toFixed(1)}px)`;
    });
    const wa = pv.w[tabIdx(a)].l, wb = pv.w[tabIdx(b)].l;
    $('.pv-chev').style.transform = `translateX(${(M.pad + lerp(wa, wb, p) * big + 4).toFixed(1)}px)`;
    tabsIn.style.width = '100%';
    return;
  }
  tabs.forEach((t, i) => {
    const k = t.dataset.k, f = a === b ? +(k === a) : k === a ? 1 - p : k === b ? p : 0, s = lerp(sm, big, f), w = pv.w[i], l = w.l * s, c = w.n ? (w.n + 5) * f : 0;
    t.style.transform = `translateX(${x.toFixed(1)}px)`; t.style.width = l + c + 'px';
    t.firstElementChild.style.transform = `scale(${s.toFixed(4)})`; t.firstElementChild.style.opacity = lerp(0.46, 1, f).toFixed(3);
    const n = t.querySelector('small'); n.style.transform = `translateX(${(l + 5).toFixed(1)}px)`; n.style.opacity = clamp(f * 2 - 1).toFixed(3);
    x += l + c + 17;
  });
  tabsIn.style.width = x + 18 + 'px';
  const over = Math.max(0, x + 18 - tabsEl.clientWidth), pos = lerp(tabIdx(a), tabIdx(b), p) / (tabs.length - 1);
  tabsEl.scrollLeft = over * pos; tabsEl.style.setProperty('--fl', Math.min(24, over * pos) + 'px');
}
function pivotPlace() { pv.w = null; pivotDraw(); }
/** the one title tapped: the sections grow out of it */
function sectionMenu(src) {
  const rows = TABS.map(([k, n]) => `<button class="mm-opt" role="menuitemradio" data-sec="${k}" aria-checked="${k === S.tab}"><span class="t"><b>${n}</b></span><span class="n">${$(`small[data-n="${k}"]`, tabsIn)?.dataset.v || ''}</span></button>`).join('');
  openMorph(src, `<div class="sm gm">${rows}<div class="mm-hr"></div><button class="mm-opt" data-sec="hist"><span class="t"><b>История</b></span>${icon('Clock')}</button></div>`, {
    glass: 'deep', width: 262, place: (b) => ({ x: Math.max(8, b.x - 12), y: b.y }),
    onOpen: (root) => root.addEventListener('click', (e) => { const o = e.target.closest('[data-sec]'); if (!o) return; closeMorph(); const k = o.dataset.sec; setTimeout(() => (k === 'hist' ? openHist() : k !== S.tab && openTab(k)), 90); }),
  });
}

/* the wall's heading */
function groupLine(kind) {
  const el = node(`<div class="gl"><button class="gl-b" aria-haspopup="menu"><i class="lg deep"></i><b></b><small></small>${icon('ChevronDown')}</button><button class="rb" aria-label="Сортировка и вид" aria-haspopup="dialog"><i class="lg deep"></i>${icon('Bars')}</button></div>`);
  const [b, s] = $$('button', el);
  b.onclick = () => groupMenu(kind, b);
  s.onclick = () => { sortSrc = s; $('#btnMenu').click(); sortSrc = null; };
  return el;
}
const headsOf = (w) => (w.L ? w.L.heads : w.heads) || [];
function markLine(k) {
  const w = walls[k], p = panes[k], el = p && $('.gl', p.inner);
  if (!w || !el) return;
  const st = p.el.scrollTop, y = st - w.top + STICK + 50, hs = headsOf(w); let gi = 0;
  hs.forEach((h, i) => { if (h.y <= y - 14) gi = i; });
  el.classList.toggle('stuck', st > w.top - LINE - STICK + 2);
  // a heading that comes under the capsule hands its name over
  w.hd.forEach((h, i) => { const at = w.top + hs[i].y - st; h.style.opacity = i && at < STICK + 58 ? clamp((at - STICK - 34) / 24).toFixed(2) : ''; });
  const g = w.groups[gi], key = g.key + g.items.length; if (el.dataset.g === key) return;
  const up = +el.dataset.i < gi, first = el.dataset.g == null; el.dataset.g = key; el.dataset.i = gi;
  const n = $('b', el), c = $('small', el); $('.gl-b img', el)?.remove();
  if (g.cc && DATA.flags[g.cc]) n.insertAdjacentHTML('beforebegin', `<img src="${DATA.flags[g.cc]}" alt="">`);
  n.textContent = g.name || 'Все'; c.textContent = g.items.length;
  if (!first && !still()) [n, c].forEach((q) => q.animate([{ opacity: 0, transform: `translateY(${up ? 9 : -9}px)` }, { opacity: 1 }], { duration: 240, easing: 'cubic-bezier(.22,.9,.3,1)' }));
}
function groupMenu(kind, src) {
  const w = walls[kind], cur = +$('.gl', panes[kind].inner).dataset.i, abc = w.groups.every((g) => g.name.length <= 3);
  openMorph(src, `<div class="gm${abc ? ' abc' : ''}">` + w.groups.map((g, i) => `<button class="mm-opt" role="menuitemradio" data-g="${i}" aria-checked="${i === cur}">${g.cc && DATA.flags[g.cc] ? `<img src="${DATA.flags[g.cc]}" alt="">` : ''}<span class="t"><b>${esc(g.name)}</b>${g.sub ? `<small>${esc(g.sub)}</small>` : ''}</span><span class="n">${g.items.length}</span></button>`).join('') + '</div>', {
    glass: 'deep', width: abc ? 320 : 272, place: (b, mw, mh) => ({ x: Math.max(8, b.x - 14), y: clamp(b.y - 4, 40, M.H - mh - 14) }),
    onOpen: (root) => { $('[aria-checked=true]', root)?.scrollIntoView({ block: 'nearest' }); root.addEventListener('click', (e) => { const o = e.target.closest('[data-g]'); if (o) { closeMorph(); vib('Group'); jumpTo(kind, +o.dataset.g); } }); },
  });
}
function jumpTo(kind, i) {
  const w = walls[kind], p = panes[kind], max = p.el.scrollHeight - p.el.clientHeight;
  const to = clamp(i ? w.top + headsOf(w)[i].y - STICK - 12 : w.top - LINE - STICK + 4, 0, max);
  if (Math.abs(to - p.el.scrollTop) < p.el.clientHeight * 2.5 || still()) { p.ds.to(to); return; }
  // a far jump is a soft cut (the web's rule); the heading itself stays
  w.el.animate([{ opacity: 1 }, { opacity: 0 }], { duration: 110, easing: 'ease-in', fill: 'forwards' }).onfinish = (a) => {
    p.el.scrollTop = to; w.render(); writeC(foldFor(to)); markLine(kind); a.target.cancel?.();
    w.el.animate([{ opacity: 0, transform: 'translateY(14px)' }, { opacity: 1, transform: 'none' }], { duration: 300, easing: 'cubic-bezier(.22,.9,.3,1)' });
  };
}
