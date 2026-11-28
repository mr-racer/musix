// review.js — the panel beside the phone and the first paint: theme, size, state, font, motion, the patterns.
const rv = { theme: $('#rvTheme'), size: $('#rvSize'), state: $('#rvState'), font: $('#rvFont'), motion: $('#rvMotion') };
const mobile = () => innerWidth <= 760;

function fit() {
  let W, H;
  if (mobile()) { W = innerWidth; H = innerHeight; zoom = 1; phone.style.transform = ''; phone.style.marginBottom = ''; }
  else {
    [W, H] = rv.size.value.split(',').map(Number);
    zoom = Math.min(1, (innerHeight - 64) / H);
    phone.style.transform = zoom < 1 ? `scale(${zoom})` : '';
    phone.style.marginBottom = zoom < 1 ? `${H * zoom - H}px` : '';
  }
  M.W = W; M.H = H;
  M.pad = W < 380 ? 16 : W > 430 ? 24 : 20;
  phone.style.setProperty('--W', W + 'px'); phone.style.setProperty('--H', H + 'px');
  phone.dataset.size = W < 380 ? '360' : W > 430 ? '448' : '412';
  TEX.clear();
}
function relayout() {
  for (const k of ['albums', 'artists']) {
    const w = walls[k];
    if (!w) continue;
    if (w.clear) w.clear(); else { w.tiles.forEach((t) => t.remove()); w.tiles.clear(); }
    w.layout(); w.top = w.el.offsetTop; w.render();
  }
  placeUl(true);
  if (statsBuilt) buildStats();
}
function setState(st) {
  S.state = st; rv.state.value = st;
  $('#lhBanner').hidden = st !== 'offline';
  for (const k of ['albums', 'artists']) { panes[k].el.scrollTop = 0; buildCollection(k); }
  panes.playlists.el.scrollTop = 0; buildPlaylists();
  if (statsBuilt || S.tab === 'stats') buildStats();
  writeC(foldFor(panes[S.tab].el.scrollTop));
}
$('#lhBanner').innerHTML = '<i></i>Нет сети · показана сохранённая коллекция';

rv.theme.addEventListener('change', () => { phone.dataset.theme = rv.theme.value; document.querySelector('meta[name=theme-color]').content = rv.theme.value === 'light' ? '#f2f1f6' : '#0d0d10'; });
rv.size.addEventListener('change', () => { fit(); relayout(); });
rv.state.addEventListener('change', () => setState(rv.state.value));
rv.font.addEventListener('change', () => { S.fs = +rv.font.value; phone.style.setProperty('--fs', rv.font.value); relayout(); });
rv.motion.addEventListener('change', () => phone.classList.toggle('still', !rv.motion.checked));
$('#rvPinch').addEventListener('click', demoPinch);
$('#rvSearch').addEventListener('click', openSearch);
$('#rvTop').addEventListener('click', () => panes[S.tab].ds.to(0));
$('#rvPeel').addEventListener('click', () => {
  if (S.tab !== 'albums') openTab('albums');
  setTimeout(() => {
    const w = walls.albums;
    if (!w) return;
    let target = null;
    for (const [, t] of w.tiles) { const f = t.querySelector('.film'); if (f && onScreen(t)) { target = t; break; } }
    if (!target) {
      const i = w.items.findIndex((a) => sealed(a));
      if (i < 0) { toast('Все альбомы уже распечатаны'); return; }
      panes.albums.el.scrollTop = Math.max(0, w.top + w.yOf(i) - 160); w.render();
      setTimeout(() => $('#rvPeel').click(), 300);
      return;
    }
    const cv = target.querySelector('.cv');
    peel(cv, cv.querySelector('.film'), () => setTimeout(() => rewrap(cv), 1100));
  }, S.tab === 'albums' ? 0 : 450);
});
function onScreen(t) { const b = box(t), s = box($('#stage')); return b.y > s.y + 120 && b.y + b.h < s.y + s.h - 70; }
$('#rvVibes').innerHTML = Object.entries(VIBES).map(([k, v]) => `<button class="vib" data-v="${k}"><i>${v.comp.length}</i><b>${k} · ${v.name}</b><small>${v.where}. <code>${v.comp.map(([p, s, d]) => `${d ? `+${d} ` : ''}${p} ${s}`).join(', ')}</code></small></button>`).join('');
$('#rvVibes').addEventListener('click', (e) => { const b = e.target.closest('[data-v]'); if (b) { hapT = {}; vib(b.dataset.v); } });

/* ---- the first paint ---- */
paintIcons(phone);
fit();
const top = DATA.stats.tracks[0], topAl = top && albumById.get(top.al);
if (top) { S.playing = top; $('#miniTitle').textContent = top.t; $('#miniArtist').textContent = top.ar; $('#miniArt').innerHTML = topAl ? `<img src="${IMGS(topAl.img)}" alt="">` : ''; $('#miniPlay').innerHTML = PAUSE; }
addEventListener('resize', () => { const was = M.W; fit(); if (mobile() || M.W !== was) relayout(); });
(document.fonts ? document.fonts.ready : Promise.resolve()).then(() => {
  buildCollection('albums'); buildCollection('artists'); buildPlaylists();
  placeUl(true);
  $('#btnMenu').classList.toggle('gone', false);
  const tools = $('.lh-tools'); lib.style.setProperty('--toolsW', tools.offsetWidth + 12 + 'px');
});
