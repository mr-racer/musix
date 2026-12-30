/* cards.js — «Из твоей музыки»: only things worth knowing. Nothing here offers to play a list, the requests above do that.
   Every card is one fact of the base (or one number of your own history) with one picture made for it. */
const POOL = [
  { k: 'line' },
  { k: 'heart', c: 'fd631b9237', h: 'Гул в начале это сердце', p: 'Майклу Джексону записали пульс и пропустили через синтезатор Synclavier. С него начинается «Smooth Criminal».' },
  { k: 'link', a: '2eaaff1da5', b: '6ac5ca9c58', h: 'Одна песня внутри другой', p: '«Harder, Better, Faster, Stronger» Daft Punk звучит в «Stronger» Kanye West.' },
  { k: 'years', h: 'Ночью ты слушаешь старше', p: 'Это средний год альбомов, которые у тебя играют.', a2: [['днём', 2011], ['ночью', 2005]] },
  { k: 'num', c: '629a31a6ec', n: '14', u: 'минут', p: 'Столько, по словам Sia, она писала «Diamonds». Песня досталась Rihanna.' },
  { k: 'art', img: 'b61705c53b', h: 'Dua значит «любовь»', p: 'Так это имя переводится с албанского. Его предложила бабушка Dua Lipa.' },
  { k: 'cover', c: '5ea3d74ad1', h: 'Эхо из бутылки', p: 'Josh Homme из Queens of the Stone Age пел бэк-вокал для «One for the Road» Arctic Monkeys через пустую бутылку текилы.' },
  { k: 'cover', c: 'ffb09a89a0', h: 'The BlackBerry Song', p: 'Так Nelly Furtado и Timbaland звали «Promiscuous» между собой: весь текст можно отправить сообщениями.' },
  { k: 'cover', c: 'f4caf7ce2e', h: 'Где находится San Pedro', p: 'Madonna не знает, хотя поёт о нём в «La Isla Bonita». Говорит, могла увидеть название на дорожном знаке по пути в студию.' },
];
const PICK = [[0, 1, 2, 3, 4], [0, 6, 5, 7, 3], [0, 8, 4, 2, 6]];
const deckEl = $('#deck'), dk = { pos: 0, n: 5 }; let CARDS = [], SONG = null;
/* the pulse of the card about the heart: dots on a line, two beats */
const pulse = () => { const P = [[0, 0], [.3, 0], [.36, -.16], [.42, 0], [.46, .2], [.52, -1], [.58, .55], [.63, 0], [.76, -.26], [.86, 0], [1, 0]], at = (t) => { for (let i = 1; i < P.length; i++) if (t <= P[i][0]) { const a = P[i - 1], b = P[i]; return a[1] + (b[1] - a[1]) * (t - a[0]) / (b[0] - a[0]); } return 0; }; let s = ''; for (let i = 0; i <= 116; i++) { const t = i / 58 % 1, y = at(t); s += `<circle cx="${(4 + i * 2.7).toFixed(1)}" cy="${(40 + y * 32).toFixed(1)}" r="${(1.15 + Math.abs(y) * 1.1).toFixed(2)}" style="animation-delay:${(i * 14)}ms"/>`; } return `<svg class="pulse" viewBox="0 0 322 66" aria-hidden="true">${s}</svg>`; };
const years = (c) => `<div class="yrs">${c.a2.map(([n, y], i) => `<span class="${i ? 'on' : ''}"><b>${y}</b><em>${n}</em></span>`).join('')}</div>`;
const dots = () => Array.from({ length: 13 }, (_, j) => { const t = j / 12; return `<circle cx="${(8 + t * 104).toFixed(1)}" cy="${(46 - Math.sin(t * Math.PI) * 34).toFixed(1)}" r="${(1.6 + t * 1.6).toFixed(1)}"/>`; }).join('');
function face(c) {
  if (c.k === 'line') return `<div class="flip"><div class="face front"><h3>Строчка на сегодня</h3><div class="bars" aria-label="Здесь будет строчка из твоей песни"><i style="width:88%"></i><i style="width:72%"></i><i style="width:46%"></i></div><span class="go">Чья она? ${arrow()}</span></div><div class="face back"><div class="d-song"><img src="${CV(SONG[3], 512)}" alt=""><div><h3>${esc(SONG[1])}</h3><p>${esc(SONG[0])}</p></div></div></div></div>`;
  if (c.k === 'heart') return `<div class="face heart"><img src="${CV(c.c)}" alt="">${pulse()}<h3>${c.h}</h3><p>${c.p}</p></div>`;
  if (c.k === 'link') return `<div class="face"><h3>${c.h}</h3><div class="d-link"><img src="${CV(c.a)}" alt=""><svg viewBox="0 0 120 60" preserveAspectRatio="none">${dots()}</svg><img src="${CV(c.b)}" alt=""></div><p>${c.p}</p></div>`;
  if (c.k === 'years') return `<div class="face"><h3>${c.h}</h3>${years(c)}<p>${c.p}</p></div>`;
  if (c.k === 'num') return `<div class="face"><div class="d-num"><span><b>${c.n}</b><em>${c.u}</em></span><img src="${CV(c.c)}" alt=""></div><p>${c.p}</p></div>`;
  if (c.k === 'cover') return `<div class="face d-cov"><img src="${CV(c.c)}" alt=""><h3>${c.h}</h3><p>${c.p}</p></div>`;
  return `<img class="full" src="${CV(c.img, 512)}" alt=""><i class="scr"></i><div class="face"><div style="margin-top:auto"><h3>${c.h}</h3><p>${c.p}</p></div></div>`;
}
function paintDeck() {
  CARDS = PICK[ctx.n % PICK.length].map((i) => POOL[i]); const L = R.forgot.lists[(ctx.n + 1) % 2]; SONG = T[L[(5 + ctx.n) % 12]]; dk.n = CARDS.length; dk.pos = 0;
  const glow = (c) => { const p = PAL[c.c || c.b || c.a]; return p ? `--ch:${p[0][0]};--cs:${Math.min(60, p[0][1])}%` : '--ch:262;--cs:30%'; };
  deckEl.innerHTML = CARDS.map((c, i) => `<div class="dcard ${c.k === 'art' ? 'art' : ''} ${c.k === 'line' ? 'line' : ''}" style="${glow(c)}" role="button" tabindex="${i ? -1 : 0}" data-i="${i}">${face(c)}<i class="dim"></i></div>`).join('');
  $('#pips').innerHTML = CARDS.map(() => '<i></i>').join(''); dkS.snap(0);
}
const dkS = new Spring(0, { ...SPR(.38, .88), eps: .002 }, (v) => { dk.pos = v; deckPaint(); });
function deckPaint() {
  const w = deckEl.clientWidth - 26, p = dk.pos;
  $$('.dcard', deckEl).forEach((c, i) => { const d = i - p; let x, s = 1, r = 0, dim = 0; if (d < 0) { x = d * (w + 40); r = d * 4; } else { x = Math.min(d, 2.4) * 13; s = 1 - Math.min(d, 3) * .055; dim = clamp(d * .34, 0, .75); x += w * (1 - s); } c.style.transform = `translateX(${x.toFixed(1)}px) scale(${s.toFixed(4)}) rotate(${r.toFixed(2)}deg)`; c.style.zIndex = 20 - i; c.style.setProperty('--dim', dim.toFixed(3)); c.style.visibility = d < -1.2 || d > 3 ? 'hidden' : ''; c.classList.toggle('top', Math.abs(d) < .5); });
  $$('#pips i').forEach((x, i) => x.classList.toggle('on', i === Math.round(clamp(p, 0, dk.n - 1))));
}
{ let g = null;
  deckEl.addEventListener('pointerdown', (e) => { g = { id: e.pointerId, x: e.clientX, y: e.clientY, p: dk.pos, on: false, tk: tracker() }; });
  deckEl.addEventListener('pointermove', (e) => { if (!g || g.id !== e.pointerId) return; const dx = (e.clientX - g.x) / zoom, dy = (e.clientY - g.y) / zoom; g.tk.add(e.clientX / zoom, 0); if (!g.on) { if (Math.hypot(dx, dy) < 10) return; if (Math.abs(dx) < Math.abs(dy) * 1.2) { g = null; return; } g.on = true; dkS.alive = false; cap(deckEl, e.pointerId); } let q = g.p - dx / (deckEl.clientWidth * .82); if (q < 0) q *= .28; if (q > dk.n - 1) q = dk.n - 1 + (q - dk.n + 1) * .28; dkS.v = q; dk.pos = q; deckPaint(); });
  const end = (e) => { if (!g || g.id !== e.pointerId) return; const w = g; g = null; if (!w.on) return; dk.moved = performance.now(); const v = -w.tk.vel().x / (deckEl.clientWidth * .82), to = clamp(Math.round(dk.pos + project(v * 1000, .99) / 1000 * .9), Math.floor(w.p + .01) - 1, Math.ceil(w.p - .01) + 1); dkS.set(clamp(to, 0, dk.n - 1), v); vib(6); };
  deckEl.addEventListener('pointerup', end); deckEl.addEventListener('pointercancel', end);
  deckEl.addEventListener('click', (e) => { if (performance.now() - (dk.moved || 0) < 250) return; const c = e.target.closest('.dcard'); if (!c) return; const i = +c.dataset.i; if (i !== Math.round(dk.pos)) { dkS.set(i); return; } if (CARDS[i].k === 'line') { c.classList.toggle('turned'); vib(10); } else if (CARDS[i].k !== 'years') toast('В приложении откроется история песни'); }); }
