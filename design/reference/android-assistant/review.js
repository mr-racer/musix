/* review.js — the panel beside the phone, not a part of the design */
paintIcons();
function fitStage() { const h = innerHeight - 76, w = $('#rvStage').clientWidth - 24, mob = innerWidth <= 760; zoom = mob ? innerWidth / M.W : Math.min(1, h / M.H, w / M.W); phone.style.transform = zoom < 1 || mob ? `scale(${zoom})` : ''; $('#rvStage').style.height = mob ? '' : `${M.H * zoom + 60}px`; }
function moments() { ctx.deal = 0; wxPic = ''; greet(true); paintTiles(true); place(); }
$('#rvKit').onchange = (e) => { phone.dataset.kit = e.target.value; glassAgain(); layout(); };
$('#rvTile').onchange = (e) => { phone.dataset.tile = e.target.value; glassAgain(); };
function glassAgain() { $$('.lg').forEach(glassOn); }
$('#rvNext').onclick = () => { ctx.n++; moments(); paintDeck(); };
$('#rvTime').onchange = (e) => { ctx.time = e.target.value; moments(); };
$('#rvWx').onchange = (e) => { ctx.wx = e.target.value; moments(); };
$('#rvDay').onchange = (e) => { ctx.day = e.target.value; moments(); };
$('#rvTheme').onchange = (e) => { phone.dataset.theme = e.target.value; for (const o of Orb.all) o.draw(); wxPic = ''; paintSky(); gcard(); W.light = e.target.value === 'light'; W.draw(); };
$('#rvSize').onchange = (e) => { const [w, h] = e.target.value.split(',').map(Number); M.W = w; M.H = h; phone.style.setProperty('--W', w + 'px'); phone.style.setProperty('--H', h + 'px'); phone.dataset.size = w; fitStage(); layout(); };
$('#rvFont').onchange = (e) => { phone.style.setProperty('--fs', e.target.value); layout(); };
$('#rvMotion').onchange = (e) => { phone.classList.toggle('still', !e.target.checked); for (const o of Orb.all) { o.stop(); if (e.target.checked) o.start(); } wxPic = ''; place(); };
$('#rvGame').onchange = (e) => { const v = e.target.value; gm.done = v === 'done'; gm.res = v === 'done' ? [true, true, true, false, true, true, true, false, true, true] : v === 'mid' ? [true, true, false, true] : []; if (!$('#game').hidden) closeGame(); gcard(); };
addEventListener('resize', fitStage);
paintDeck(); play([T[R.nightart.lists[1][0]], SONG], 0); gcard(); greet(false); paintTiles(false); fitStage(); document.fonts.ready.then(() => { layout(); });
layout();
