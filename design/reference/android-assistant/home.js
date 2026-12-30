/* home.js — the page: one light behind everything, one orb, the weather that meets the field, the requests, the day's cards */
const CV = (id, s = 256) => id ? `c/${id}-${s}.webp` : '';
const ctx = { time: 'evening', wx: 'snow', day: 'wed', deal: 0, n: 0 };
const vib = (p) => { try { navigator.userActivation?.hasBeenActive && navigator.vibrate && navigator.vibrate(p); } catch (e) { /* no motor here */ } };
const css = (k) => getComputedStyle(phone).getPropertyValue(k).trim();

/* ---- the words of the day: every request has several names, the day picks one ---- */
const salt = (k) => [...k].reduce((a, c) => a + c.charCodeAt(0), 0);
const vary = (a, k) => a[(ctx.n + salt(k)) % a.length];
const nameOf = (k) => { const q = REQ[k], own = k === 'friday' ? ctx.day === 'fri' : k === 'morning' ? ctx.time === 'morning' : true; return vary(own || !q.off ? q.t : q.off, k); };
// the line turns at its own pace, so a name does not always come with the same line
const lineOf = (k) => { const s = REQ[k].s; return s[(ctx.n + Math.floor(ctx.n / REQ[k].t.length) + salt(k + 's')) % s.length]; };
const listsOf = (k) => { const q = R[REQ[k].l || k], o = (REQ[k].o || 0) + ctx.n; return { pool: q.pool, lists: q.lists.map((_, i) => q.lists[(i + o) % q.lists.length]) }; };

/* ---- the moment ---- */
const DAY = { wed: 'Среда', fri: 'Пятница' }, TIME = { morning: 'утро', day: 'день', evening: 'вечер', night: 'ночь' }, CLOCK = { morning: '8:15', day: '14:20', evening: '19:42', night: '0:47' };
function moment() {
  const { time: t, wx: w, day: d } = ctx;
  if (t === 'night') return 'night';
  if (d === 'fri' && t === 'evening') return 'friday';
  if (w === 'sun' && t !== 'evening') return 'sun';
  if (t === 'morning') return 'morning';
  if (t === 'day') return w === 'rain' ? 'rain' : 'work';
  return w === 'snow' ? 'snow' : w === 'rain' ? 'rain' : 'evening';
}
/* four at a time: the hour, your history, an artist, a sound. Nothing comes twice until everything has been shown */
function deals() {
  const night = ctx.time === 'night', loud = new Set(['guitar', 'sing', 'friday', 'morning']);
  const past = ['july', 'repeat', 'forgot', 'chance', 'zeros', 'never'], who = ['sade', 'nbt', 'between', 'rhcp', 'french', 'rare'], how = ['guitar', 'instr', 'eight', 'sing', 'remix', 'long', 'sun', 'calm', 'work', 'friday', 'morning'].filter((k) => !night || !loud.has(k)), used = new Set(), out = [];
  const take = (a, i) => { for (let j = 0; j < a.length; j++) { const k = a[(ctx.n + i + j) % a.length]; if (!used.has(k)) { used.add(k); return k; } } return null; };
  used.add(moment());
  const rows = Math.min(5, Math.floor((how.filter((k) => !used.has(k)).length + 1) / 2));
  for (let i = 0; i < rows; i++) out.push([i ? take(how, i + 5) : moment(), take(past, i), take(who, i), take(how, i)]);
  return out;
}
const orbTint = () => ctx.time === 'night' ? '#7F9BFF' : ctx.wx === 'sun' && ctx.time !== 'evening' ? '#FFB35C' : ctx.time === 'morning' ? '#E7A8FF' : '#A99BFF';

/* ---- the light behind the page: four soft spots by the hour and the weather; one for both pages, so a change of page never changes the room ---- */
const SKY = {
  evening: { snow: [['#7d8cff', .34], ['#ffa765', .2], ['#a07bff', .28], ['#5fc4ff', .13]], rain: [['#4f86c6', .36], ['#ff9d5c', .13], ['#5a6ad8', .3], ['#2fb5b0', .15]], sun: [['#ff7a59', .34], ['#ffb35c', .22], ['#c05cff', .28], ['#ff5c8a', .2]] },
  night: { snow: [['#5f6dff', .28], ['#8fa2ff', .12], ['#7b4dff', .24], ['#2a6bd8', .16]], rain: [['#3f6fb8', .28], ['#4b5bff', .14], ['#4a4fd0', .24], ['#1f8f98', .14]], sun: [['#4b5bff', .28], ['#7b4dff', .14], ['#6a3df0', .24], ['#2a6bd8', .16]] },
  morning: { snow: [['#a9c4ff', .3], ['#ffc7a8', .24], ['#c9b6ff', .24], ['#8fd8ff', .16]], rain: [['#7fa6cf', .32], ['#ffc7a8', .13], ['#8b93d8', .26], ['#6cc3bd', .14]], sun: [['#ffb87a', .36], ['#ffd9a0', .24], ['#ff9fb0', .28], ['#a9b8ff', .16]] },
  day: { snow: [['#b4cdff', .28], ['#e6e9ff', .16], ['#a9b8ff', .24], ['#8fd8ff', .16]], rain: [['#7f9fc4', .3], ['#b9c4d8', .14], ['#7c88c8', .24], ['#6cb3bd', .14]], sun: [['#63b3ff', .34], ['#ffd37a', .26], ['#8fa2ff', .24], ['#7fe0d8', .14]] },
};
function paintSky() { const L = phone.dataset.theme === 'light' ? 1.25 : 1; $$('#sky i').forEach((e, i) => { const [c, a] = SKY[ctx.time][ctx.wx][i]; e.style.setProperty('--c', c); e.style.opacity = Math.min(.62, a * L); }); }

function greet(swap) {
  const w = ctx.wx === 'sun' ? ctx.time === 'night' || ctx.time === 'evening' ? 'sunNight' : 'sunDay' : ctx.wx, h = vary(GREET.hab[ctx.time], 'hab' + ctx.time);
  $('#grT').textContent = `${DAY[ctx.day]}, ${TIME[ctx.time]}`;
  $('#grP').innerHTML = `${vary(GREET.wx[w], 'wx')} ${h[0]}` + (h[1] ? `<button data-req="${h[2]}">${h[1]}</button>${h[3] || '.'}` : '');
  $('#sbTime').textContent = CLOCK[ctx.time]; inp.placeholder = vary(ASKS, 'ask'); paintSky();
  if (swap && !still()) $('#gr').animate([{ opacity: 0, transform: 'translateY(8px)' }, { opacity: 1, transform: 'none' }], { duration: 420, easing: 'cubic-bezier(.22,.9,.3,1)' });
  orbSay('Breathing', orbTint());
}

/* ---- the requests: a plate of the app's glass over its own light ---- */
const tilesEl = $('#tiles'); let tileOrbs = [];
const tintOf = (k) => { const q = REQ[k]; if (q.img) { const p = PAL[q.img[0]]; if (p) { const [h, s, l] = p[0]; return `hsl(${h} ${Math.max(s, 42)}% ${clamp(l, 48, 66)}%)`; } } if (q.cov) { const p = PAL[T[listsOf(k).lists[0][0]][3]]; if (p) { const [h, s, l] = p[0]; return `hsl(${h} ${Math.max(s, 40)}% ${clamp(l, 48, 66)}%)`; } } return ORB_TINT[q.orb || 'Breathing']; };
const covers = (k) => { const seen = new Set(); return listsOf(k).lists[0].map((i) => T[i][3]).filter((c) => c && !seen.has(c) && seen.add(c)).slice(0, 3); };
function icoOf(k) { const q = REQ[k]; if (q.img) return `<span class="ico who n${q.img.length}">${q.img.map((i) => `<img src="${CV(i)}" alt="">`).join('')}</span>`; if (q.cov) return `<span class="ico cov">${covers(k).map((c) => `<img src="${CV(c)}" alt="">`).join('')}</span>`; return '<span class="ico orb"></span>'; }
const underOf = (k) => { const q = REQ[k]; return q.img ? `<img src="${CV(q.img[q.img.length - 1], 512)}" alt="">` : q.cov ? `<img src="${CV(covers(k)[0], 512)}" alt="">` : '<canvas></canvas>'; };
const tileIn = (k) => `<i class="under"><i class="und">${underOf(k)}</i></i><i class="rim"></i><span class="tile-in"><span class="sock">${icoOf(k)}</span><b>${esc(nameOf(k))}</b><small>${esc(lineOf(k))}</small></span>`;
function dress(tile, k) {
  tile.style.setProperty('--t', tintOf(k)); tile.dataset.ico = REQ[k].img ? 'who' : REQ[k].cov ? 'cov' : 'orb'; matte($('.und', tile), tile, 26); const h = $('.ico.orb', tile); if (!h) return;
  tileOrbs.push(new Orb(h, { state: REQ[k].orb, size: 64 }));
  // the same orb, once and large, lies under the glass
  const c = $('.under canvas', tile), s = 190, d = 2, res = OrbEngine.resolve(REQ[k].orb, s, true), f = OrbEngine.frame(res, s, 3.2), g = c.getContext('2d'), [r0, g0, b0] = hexRgb(ORB_TINT[REQ[k].orb]); c.width = c.height = s * d; g.scale(d, d);
  for (const p of f.dots) { g.fillStyle = `rgba(${r0},${g0},${b0},${(p[5] * (1 - p[4] * .7)).toFixed(3)})`; g.beginPath(); g.arc(p[0], p[1], p[3] * 1.25, 0, 6.2832); g.fill(); }
}
function paintTiles(anim) {
  const D = deals(), set = D[ctx.deal % D.length], old = tileOrbs; tileOrbs = [];
  if (!anim || still() || !tilesEl.children.length) {
    old.forEach((o) => o.kill()); tilesEl.innerHTML = set.map((k) => `<button class="tile" data-req="${k}">${tileIn(k)}</button>`).join(''); [...tilesEl.children].forEach((t, i) => dress(t, set[i])); return;
  }
  [...tilesEl.children].forEach((t, i) => setTimeout(() => {
    t.classList.add('down'); $$('.under,.tile-in', t).forEach((x) => x.animate([{ opacity: 1 }, { opacity: 0 }], { duration: 130, easing: 'ease-in', fill: 'forwards' }));
    setTimeout(() => { old.filter((o) => t.contains(o.cv)).forEach((o) => o.kill()); t.dataset.req = set[i]; const tmp = document.createElement('div'); tmp.innerHTML = tileIn(set[i]); $('.under', t).replaceWith($('.under', tmp)); $('.tile-in', t).replaceWith($('.tile-in', tmp)); dress(t, set[i]); t.classList.remove('down'); $('.under', t).animate([{ opacity: 0 }, { opacity: 1 }], { duration: 420 }); $('.tile-in', t).animate([{ opacity: 0, transform: 'translateY(12px)' }, { opacity: 1, transform: 'none' }], { duration: 340, easing: 'cubic-bezier(.22,.9,.3,1)' }); }, 130);
  }, i * 45));
}
let turns = 0;
$('#deal').addEventListener('click', () => { ctx.deal++; turns++; $('#deal svg').style.transform = `rotate(${turns * 360}deg)`; vib(8); paintTiles(true); });

/* ---- the orb: there is one. It hangs over the page, sits in the field when the page is scrolled, works in the answer and sits
   by its title. Where it sits it is a child of that place, so it cannot lag behind it. ---- */
const sc = $('#sc'), scIn = $('#scIn'), horb = $('#horb'), olayer = $('#olayer'), fwrap = $('#fwrap'), field = $('#field'), inp = $('#inp'), seatF = $('#seatF');
const orbSize = () => phone.dataset.size === '360' ? 132 : phone.dataset.size === '448' ? 164 : 152;
const bigOrb = new Orb($('#orbBig'), { size: orbSize(), hero: true, tint: '#A99BFF' }), smOrb = new Orb($('#orbSm'), { size: 42, tint: '#A99BFF' });
function orbSay(state, tint) { for (const o of [bigOrb, smOrb]) { o.tint = tint || null; const c = hexRgb(tint || ORB_TINT[state]); if (state === o.state) { o.rgbTo = c; if (still()) { o.rgb = c; o.draw(); } } else o.set(state); } }
function orbPut(host, x, y, z) {
  if (horb.parentNode !== host) host.append(horb);
  const big = clamp((z - 44) / 26), B = $('#orbBig').style, S = $('#orbSm').style; horb.style.transform = `translate(${(x - z / 2).toFixed(2)}px,${(y - z / 2).toFixed(2)}px)`;
  B.transform = `scale(${(z / S0).toFixed(4)})`; B.opacity = big; S.transform = `scale(${(z / 42).toFixed(4)})`; S.opacity = 1 - big; bigOrb.hush = big <= 0; smOrb.hush = big >= 1;
}

let F0 = 300, FH = 56, S0 = 152, pad = 20, dockP = 0;
const sm3 = (x) => x * x * (3 - 2 * x);
/* where the orb belongs on the home page at this scroll */
function homeSpot() {
  const s = sc.scrollTop, over = Math.max(0, drag.over), e = Math.max(1, F0 - 38), a = clamp(s / (e * .5)), b = clamp((s - e * .44) / (e * .56)), be = sm3(clamp(b / .42)), by = sm3(clamp((b - .14) / .5)), ae = 1 - (1 - a) ** 1.35;
  const z = lerp(lerp(S0, 46, ae), 38, be), top = lerp(46, 40, ae);
  return { s, over, e, be, by, docked: be > .999 && by > .999, x: lerp(M.W / 2, pad + 8 + 19, be), y: lerp(top + z / 2, Math.max(38, F0 - s) + FH / 2, by) + over, z };
}
function place() {
  const H = homeSpot(), { s, e } = H; dockP = H.be; field.style.setProperty('--dock', H.be.toFixed(3));
  const f = clamp((s - 16) / (e * .4)), g = $('#gr').style; g.setProperty('--gv', 1 - f); g.filter = f > .01 && f < 1 ? `blur(${(f * 6).toFixed(1)}px)` : '';
  $('#veil').style.opacity = clamp((s - e * .7) / (e * .3)); $('#sky').style.transform = `translateY(${(-Math.min(s, 400) * .22 + H.over * .3).toFixed(1)}px)`; fwrap.style.transform = drag.over < 0 ? `translateY(${(-drag.over).toFixed(1)}px)` : '';
  if (sn.on) sceneDraw(); else if (H.docked) orbPut(seatF, 8 + 19, FH / 2, H.z); else orbPut(olayer, H.x, H.y, H.z);
  wxGo();
}
const drag = dragScroll(sc, { onScroll: () => place() });
function layout() {
  pad = parseFloat(css('--pad')); const n = orbSize(); if (n !== S0 || bigOrb.size !== n) { S0 = n; bigOrb.size = n; bigOrb.fit(); bigOrb.from = null; bigOrb.draw(); }
  fwrap.style.position = 'static'; F0 = fwrap.offsetTop; fwrap.style.position = ''; FH = field.offsetHeight || 56; W.size(M.W, Math.round(F0 + FH + 110), Math.min(2, devicePixelRatio || 1)); W.by = null; place(); deckPaint();
}

/* ---- the weather: the page only tells it where the field and the orb are now ---- */
const W = new Weather($('#wx'), $('#cap')); let wxOn = false;
function wxBar() {
  const s = sc.scrollTop, e = F0 - 38, k = clamp((s - e * .72) / (e * .28)); W.bar = { x: pad, y: Math.max(38, F0 - s) + Math.max(0, drag.over), w: M.W - pad * 2, h: FH }; const c = sn.on ? null : homeSpot(); W.orb = c && c.z > 60 ? { x: c.x, y: c.y, r: c.z * .41 } : null;
  W.on = 1 - k; W.deep = lerp(9, 6, k); W.light = phone.dataset.theme === 'light'; W.set(ctx.wx === 'sun' ? 'none' : ctx.wx);
}
const away = () => sn.on && sn.t > .43 || !$('#game').hidden && gameG.v > .43;
const wxIdle = () => away() || (W.kind === 'none' || W.on <= .02) && W.calm && !(W.h && W.kind === 'none' && W.h.some((x) => x > .02)) && !W.beads.some((q) => W.kind === 'none' || q.on);
function wxGo() { wxBar(); if (wxOn) return; if (still()) { wxStill(); return; } if (away()) return; if (wxIdle()) { W.by = W.bar.y; W.draw(); return; } W.by = null; wxOn = true; run(wxStep); }
function wxStep(dt) { if (still()) { wxOn = false; return false; } wxBar(); W.step(dt); W.draw(); if (W.f && W.pushed > 1.5) { W.felt = (W.felt || 0) + W.pushed; if (W.felt > 60) { W.felt = 0; vib(3); } } if (wxIdle()) { wxOn = false; return false; } }
// motion off: one still picture of the same weather
let wxPic = ''; function wxStill() { const k = [ctx.wx, F0, M.W, phone.dataset.theme, sc.scrollTop > 4].join(); if (k === wxPic) return; wxPic = k; W.f = null; for (let i = 0; i < 260; i++) W.step(.033); W.draw(); }
/* the finger in the snow: a tap on the pile kicks it up, a sideways swipe over the bar brushes it off, and anywhere above the bar it
   stirs the falling flakes. A vertical move stays a scroll. */
{ let g = null; const stop = () => { if (g) { g = null; W.touch(0, 0, false); } };
  scIn.addEventListener('pointerdown', (e) => { if (e.button > 0 || sn.on || still()) return; const p = local(e); if (p.y > W.bar.y + FH) return; g = { id: e.pointerId, x: p.x, y: p.y, side: false, pile: Math.abs(p.y - W.bar.y) < 17 && W.h && W.snowAt(p.x) > .3 }; });
  addEventListener('pointermove', (e) => { if (!g || g.id !== e.pointerId) return; const p = local(e), dx = p.x - g.x, dy = p.y - g.y; if (!g.side) { if (Math.hypot(dx, dy) < 7) return; if (Math.abs(dy) > Math.abs(dx) * 1.1) return stop(); g.side = true; W.touch(g.x, g.y, true); inp.blur(); } W.touch(p.x, p.y, true); wxGo(); });
  addEventListener('pointerup', (e) => { if (!g || g.id !== e.pointerId) return; if (!g.side && g.pile) { W.poke(g.x); vib(8); wxGo(); } if (g.side) brushed = performance.now(); stop(); }); addEventListener('pointercancel', stop); }
let brushed = 0;

/* ---- the player strip ---- */
const now = { list: [], i: 0, on: true };
function play(list, i, on = true) { now.list = list; now.i = i; now.on = on; const t = list[i]; $('#miniArt').innerHTML = t[3] ? `<img src="${CV(t[3])}" alt="">` : ''; $('#miniArt').classList.remove('pop'); void $('#miniArt').offsetWidth; $('#miniArt').classList.add('pop'); $('#miniTitle').textContent = t[1]; $('#miniArtist').textContent = t[0]; miniBtn(); $$('.an-list .trow').forEach((r) => r.classList.toggle('now', T[+r.dataset.t] === t)); }
function miniBtn() { $('#miniPlay').innerHTML = now.on ? PAUSE : PLAY; }
$('#miniPlay').addEventListener('click', (e) => { e.stopPropagation(); now.on = !now.on; miniBtn(); });
$('#miniNext').addEventListener('click', (e) => { e.stopPropagation(); play(now.list, (now.i + 1) % now.list.length); });


/* ---- the game: the page fades where it stands and the bars below step away, then the game rises into the same room ---- */
class Grow {
  constructor(el) { this.el = el; this.v = 0; this.s = new Spring(0, { ...SPR(.46, 1), eps: .0008 }, (v) => { this.v = v; const t = clamp(v), i = clamp((t - .34) / .66); stageEl.style.setProperty('--out', clamp(t / .42).toFixed(3)); phone.style.setProperty('--shell', clamp(t / .5).toFixed(3)); el.style.opacity = i.toFixed(3); el.firstElementChild.style.transform = `translateY(${((1 - i) * 26).toFixed(1)}px)`; $('#olayer').style.opacity = (1 - clamp(t / .42)).toFixed(3); seatF.style.opacity = (1 - clamp(t / .42)).toFixed(3); if (t < .43) wxGo(); }); }
  open() { this.el.hidden = false; this.s.done = null; this.s.set(1); }
  close(done) { this.s.done = () => { this.el.hidden = true; W.by = null; place(); done && done(); }; this.s.set(0); }
}
const gameG = new Grow($('#game'));

/* ---- typing: the field goes up, the page gives way to modes and examples ---- */
const arrow = () => icon('ChevronRight');
let mode = 'sound';
function hints() { $('#hints').innerHTML = `<div class="modes">${[['sound', 'По звуку'], ['list', 'Плейлист'], ['ask', 'Вопрос']].map(([k, n]) => `<button class="mode" data-m="${k}" aria-pressed="${k === mode}">${n}</button>`).join('')}</div>` + EX[mode].map((x) => `<button class="ex">${esc(x)}${arrow()}</button>`).join(''); }
const tyS = new Spring(0, { ...SPR(.32, 1), eps: .004 }, (v) => $('#below').style.setProperty('--out', clamp(v).toFixed(3)));
function typing(on) {
  if (on === !$('#hints').hidden) return; const h = $('#hints'); tyS.set(on ? 1 : 0); $('#below').style.pointerEvents = on ? 'none' : '';
  if (on) { hints(); h.hidden = false; drag.to(F0 - 38); cascade($$('.mode,.ex', h), { delay: 90, by: 14 }); } else { h.hidden = true; drag.to(0); }
}
const hasText = (f) => f.classList.toggle('has', !!$('input', f).value.trim());
// the keyboard opens on a finished tap, not on a touch: the same place is where the snow is brushed off
inp.addEventListener('mousedown', (e) => { if (document.activeElement !== inp) e.preventDefault(); });
inp.addEventListener('click', () => { if (performance.now() - brushed > 350) { inp.focus(); typing(true); } });
inp.addEventListener('focus', () => { if (performance.now() - brushed > 350) typing(true); });
inp.addEventListener('input', () => hasText(field));
$('#hints').addEventListener('pointerdown', (e) => { if (e.target.closest('button')) e.preventDefault(); else { inp.blur(); typing(false); } });
$('#hints').addEventListener('click', (e) => { const m = e.target.closest('.mode'), x = e.target.closest('.ex'); if (m) { mode = m.dataset.m; hints(); cascade($$('.ex', $('#hints')), { by: 10 }); inp.focus(); } if (x) ask(x.textContent, field); });
field.addEventListener('submit', (e) => { e.preventDefault(); if (inp.value.trim()) ask(inp.value.trim(), field); });
sc.addEventListener('dragstart-mx', () => { if (!$('#hints').hidden) { inp.blur(); typing(false); } });
$('#fb').addEventListener('click', () => field.classList.contains('has') ? field.requestSubmit() : openHist($('#fb')));
// the strip where the snow lies takes the taps meant for the snow, so they do not open the keyboard
$('#plow').addEventListener('click', (e) => { e.preventDefault(); if (ctx.wx !== 'snow') inp.focus(); });
