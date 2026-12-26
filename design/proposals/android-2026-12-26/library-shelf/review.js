// review.js — the panel beside the phone and the first paint
const rv = { theme: $('#rvTheme'), size: $('#rvSize'), font: $('#rvFont'), motion: $('#rvMotion'), top: $('#rvTop'), shelf: $('#rvShelf'), wx: $('#rvWx') };
const mobile = () => innerWidth <= 760;
function fit() {
  let W, H;
  if (mobile()) { W = innerWidth; H = innerHeight; zoom = 1; phone.style.transform = ''; phone.style.marginBottom = ''; }
  else { [W, H] = rv.size.value.split(',').map(Number); zoom = Math.min(1, (innerHeight - 64) / H); phone.style.transform = zoom < 1 ? `scale(${zoom})` : ''; phone.style.marginBottom = zoom < 1 ? `${H * zoom - H}px` : ''; }
  M.W = W; M.H = H; M.pad = W < 380 ? 16 : W > 430 ? 24 : 20;
  phone.style.setProperty('--W', W + 'px'); phone.style.setProperty('--H', H + 'px'); phone.dataset.size = W < 380 ? '360' : W > 430 ? '448' : '412'; TEX.clear();
}
function relayout() { for (const k of ['albums', 'artists']) { const w = walls[k]; if (!w) continue; if (w.clear) w.clear(); w.layout(); w.top = w.el.offsetTop; w.render(); } placeUl(true); if (SH.el) fillShelf(); if (statsBuilt) buildStats(); }
function setState() { buildCollection('albums'); }
rv.top.value = TOP;
rv.top.onchange = () => { const u = new URL(location); u.search = ''; u.searchParams.set('top', rv.top.value); location = u; };
rv.shelf.onchange = () => { panes.albums.ds.to(0); setShelf(rv.shelf.value); libTab.classList.toggle('has-fresh', rv.shelf.value === 'fresh'); };
rv.theme.onchange = () => { phone.dataset.theme = rv.theme.value; words(); histTint(true); };
rv.wx.onchange = () => { panes.albums.ds.to(0); setShelf('fresh'); rv.shelf.value = 'fresh'; setWeather(rv.wx.value); };
rv.size.onchange = () => { fit(); relayout(); };
rv.font.onchange = () => { S.fs = +rv.font.value; phone.style.setProperty('--fs', rv.font.value); relayout(); };
rv.motion.onchange = () => phone.classList.toggle('still', !rv.motion.checked);
libTab.addEventListener('click', () => { if (!stack.length) panes[S.tab].ds.to(0); });
$$('.tab:not([data-t=library])').forEach((t) => t.addEventListener('click', () => toast('Здесь только библиотека')));
paintIcons(phone); fit();
{ const h = NEW.history[0].tr[0]; setPlaying(h, CV(h.img)); }
addEventListener('resize', () => { const was = M.W; fit(); if (M.W !== was) relayout(); });
(document.fonts ? document.fonts.ready : Promise.resolve()).then(() => {
  buildCollection('albums'); buildCollection('artists'); buildPlaylists(); 
  placeUl(true); lib.style.setProperty('--toolsW', $('.lh-tools').offsetWidth + 12 + 'px');
  libTab.classList.add('has-fresh'); setTimeout(() => libTab.classList.remove('has-fresh'), 6000);
});
