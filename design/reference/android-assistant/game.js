/* game.js — «Игра дня»: ten questions once a day. Facts and songs are from this library; r is the right option. */
const P = { jt: '547406c9b6', timb: '68f07cf510', phar: '2bc813e0dc', thug: '209fae9892', a3k: '9dcdb572bb', cudi: 'c2eb47340d', push: '6db270b923', ty: 'd7e31dc332', donna: '4b13943878', gg: 'e98affc7ec', mad: '98ec95cdcd', bee: '70b5116aa1', dm: 'ef2085e8d4', ds: 'ebee79122b', cp: '1cf5562337', kas: '35fe6e2262' };
const QS = [
  { k: 'sound', a: 'a/s1.mp3', c: 'a99cf4ec18', q: 'Что сейчас играет?', o: [['Undisclosed Desires', 'Muse'], ['Trouble’s Coming', 'Royal Blood'], ['Mardy Bum', 'Arctic Monkeys'], ['Built By Nations', 'Greta Van Fleet']], r: 1, f: 'Альбом «Typhoons», 2021 год.' },
  { k: 'faces', q: 'Кого назвали в честь марки ботинок?', o: [['Justin Timberlake', P.jt], ['Pharrell Williams', P.phar], ['Timbaland', P.timb], ['Young Thug', P.thug]], r: 2, f: 'Имя придумал продюсер DeVante Swing, а ботинки были Timberland.', c: P.timb, s: 'Имя от ботинок Timberland' },
  { k: 'duo', q: 'Какой альбом вышел раньше?', o: [['By the Way', 'Red Hot Chili Peppers', '9dd7ab3737', 2002], ['Light Years', 'Kylie Minogue', '97d4bdef17', 2000]], r: 1, f: 'Между ними два года.', c: '97d4bdef17' },
  { k: 'age', q: 'Сколько лет альбому «Justified»?', sub: 'Justin Timberlake. Промах на год засчитаю.', c: 'daf47a535d', v: 24, f: 'Он вышел в 2002 году.', t: 'Justified', s: 'Justin Timberlake' },
  { k: 'sound', a: 'a/s2.mp3', c: '37fa0ec9c4', q: 'А это что?', o: [['Waste', 'Foster the People'], ['Lights & Music', 'Cut Copy'], ['Hold On', 'Friendly Fires'], ['Ordinary', 'Two Door Cinema Club']], r: 3, f: 'Альбом «Gameshow», 2016 год.' },
  { k: 'samp', q: 'Чей рифф взяла Dua Lipa в «Break My Heart»?', c0: 'f21d342c2b', o: [['Personal Jesus', 'Depeche Mode', '725b1a7d27'], ['Need You Tonight', 'INXS', '0f7089ded4'], ['Girls on Film', 'Duran Duran', '249af8cb6b'], ['Take On Me', 'a-ha', 'c1c6f96235']], r: 1, f: 'Гитарный ход 1987 года. Авторов INXS вписали в соавторы.', c: '0f7089ded4', t: 'Need You Tonight', s: 'INXS, рифф для «Break My Heart»' },
  { k: 'faces', q: 'Кто в гостях у Kanye West в «30 Hours»?', o: [['André 3000', P.a3k], ['Kid Cudi', P.cudi], ['Pusha T', P.push], ['Ty Dolla $ign', P.ty]], r: 0, f: 'Песня с альбома «The Life Of Pablo», 2016 год.', c: 'bf19f8a3b3', t: '30 Hours', s: 'Kanye West' },
  { k: 'faces', q: 'Чьё имя придумал сосед барабанщика по квартире?', o: [['Depeche Mode', P.dm], ['Dire Straits', P.ds], ['Coldplay', P.cp], ['Kasabian', P.kas]], r: 1, f: 'Сосед Пика Уитерса предложил его, пока группа репетировала у друга на кухне.', c: P.ds, s: 'Имя придумал сосед' },
  { k: 'sound', a: 'a/s3.mp3', c: 'c2d91a7b33', q: 'Последняя на слух. Что это?', o: [['Comeback Kid', 'Kasabian'], ['Sorry', 'Nothing But Thieves'], ['Lights Out', 'Royal Blood'], ['My Delirium', 'Ladyhawke']], r: 0, f: 'Альбом «For Crying Out Loud», 2017 год.' },
  { k: 'faces', q: 'Чью песню напевает Beyoncé в «Naughty Girl»?', o: [['Gloria Gaynor', P.gg], ['Madonna', P.mad], ['Bee Gees', P.bee], ['Donna Summer', P.donna]], r: 3, f: 'Это «Love to Love You Baby».', c: '021f82a206', t: 'Naughty Girl', s: 'Beyoncé' },
];
const gm = { i: 0, res: [], done: false,  orb: null, au: new Audio() };
const gmIn = $('#gmIn');
const okN = () => gm.res.filter(Boolean).length;
/* ---- the card on the page: how many days in a row, how each of them went, and what is left for today ---- */
function gcard() {
  const n = gm.res.length, left = 10 - n, d = runDays();
  const say = gm.done ? `${okN()} из 10. Новая игра завтра.` : n ? `Осталось ${left} ${plural(left, 'вопрос', 'вопроса', 'вопросов')}.` : 'Десять вопросов о твоей музыке, три на слух.';
  $('#gcard').innerHTML = `<i class="rim"></i><span class="g-in"><span class="g-l"><h2>Игра дня</h2><p>${say}</p></span><span class="g-r"><span class="g-run"><b>${d}</b> ${plural(d, 'день', 'дня', 'дней')} подряд</span>${meter(false, gm.done ? okN() : n ? okN() : 0)}</span><span class="cta ${gm.done ? 'soft' : ''}">${gm.done ? 'Ответы' : n ? 'Продолжить' : 'Играть'}</span></span>`;
}
$('#gcard').addEventListener('click', () => openGame());

/* ---- the game ---- */
function openGame() {
  gmIn.innerHTML = `<div class="g-top"><button class="rb" data-g="close" aria-label="Закрыть">${icon('Close')}</button><div class="segs">${QS.map(() => '<i></i>').join('')}</div><span class="g-no"></span></div><div id="gQ"></div>`;
  gm.i = gm.res.length; if (gm.done) result(false); else ask1(false); gameG.open(); vib(12);
}
function closeGame() { stopSnd(); gcard(); gameG.close(() => { if (gm.orb) { gm.orb.kill(); gm.orb = null; } gmIn.innerHTML = ''; }); }
function segs() { $$('.segs i', gmIn).forEach((s, i) => { s.className = i < gm.res.length ? gm.res[i] ? 'ok' : 'no' : i === gm.i ? 'cur' : ''; }); $('.g-no', gmIn).textContent = `${Math.min(gm.i + 1, 10)}/10`; }
const mark = `<span class="mark">${icon('Check')}</span>`;
function view(q) {
  const h = `<h2>${q.q}</h2>`, sub = `<p class="q-sub">${q.sub || (q.k === 'sound' ? 'Коснись шара, чтобы послушать ещё раз.' : '')}</p>`, nx = '<button class="next" data-g="next">Дальше</button>';
  if (q.k === 'faces') return `<div class="q top">${h}${sub}<div class="faces">${q.o.map((o, i) => `<button class="face4 key" data-o="${i}"><span class="ph"><img src="${CV(o[1], 512)}" alt=""></span><b>${o[0]}</b>${mark}</button>`).join('')}</div>${nx}</div>`;
  if (q.k === 'duo') return `<div class="q"><div class="q-vis"><div class="duo">${q.o.map((o, i) => `<button class="key" data-o="${i}" style="text-align:left"><img src="${CV(o[2], 512)}" alt=""><b>${o[0]}</b><small>${o[1]}</small><span class="y"><em>${o[3]}</em></span></button>`).join('')}</div></div>${h}${sub}${nx}</div>`;
  if (q.k === 'age') return `<div class="q"><div class="q-vis"><div class="cover"><img src="${CV(q.c, 512)}" alt=""></div></div>${h}${sub}<div class="age"><span class="big">10</span><span class="u">лет</span></div><div class="ruler" id="ruler"><div class="rl" id="rl"></div></div><button class="next on" data-g="age">Ответить</button></div>`;
  const S5 = q.k === 'samp' ? `<div class="samp"><img src="${CV(q.c0, 512)}" alt=""><svg viewBox="0 0 120 60" preserveAspectRatio="none">${dots()}</svg><span class="un"><span class="o"></span><img src="${CV(q.c, 512)}" alt=""></span></div>` : '';
  const vis = S5 || (q.k === 'sound' ? `<button class="snd" data-g="replay" aria-label="Послушать ещё раз"><canvas class="ring"></canvas><span class="o"></span><span class="cover"><img src="${CV(q.c, 512)}" alt=""></span></button>` : `<div class="snd"><span class="o"></span><span class="cover"><img src="${CV(q.c, 512)}" alt=""></span></div>`);
  return `<div class="q"><div class="q-vis">${vis}</div>${h}${sub}<div class="opts">${q.o.map((o, i) => `<button class="opt key" data-o="${i}">${o[2] ? `<img class="cv" src="${CV(o[2])}" alt="">` : ''}<span class="x"><b>${o[0]}</b><small>${o[1]}</small></span>${mark}</button>`).join('')}</div>${nx}</div>`;
}
function ask1(anim = true) {
  const q = QS[gm.i], hostEl = $('#gQ'), old = hostEl.lastElementChild; stopSnd(); const orbWas = gm.orb; gm.orb = null; gm.lock = false; segs();
  hostEl.insertAdjacentHTML('beforeend', view(q)); const el = hostEl.lastElementChild;
  if (old && anim && !still()) { old.style.pointerEvents = 'none'; old.animate([{ opacity: 1, transform: 'none', filter: 'blur(0)' }, { opacity: 0, transform: 'translateX(-30px)', filter: 'blur(8px)' }], { duration: 190, easing: 'cubic-bezier(.4,0,1,1)', fill: 'forwards' }).onfinish = () => { old.remove(); orbWas && orbWas.kill(); }; el.animate([{ opacity: 0, transform: 'translateX(34px)', filter: 'blur(8px)' }, { opacity: 1, transform: 'none', filter: 'blur(0)' }], { duration: 380, delay: 90, easing: 'cubic-bezier(.22,.9,.3,1)', fill: 'backwards' }); } else if (old) { old.remove(); orbWas && orbWas.kill(); }
  if (q.k === 'sound') { gm.orb = new Orb($('.o', el), { state: 'Listening', size: phone.dataset.size === '360' ? 132 : 164, hero: true }); gm.left = 1; ring(); setTimeout(() => { if (QS[gm.i] === q && !gm.lock && !$('#game').hidden) sound(q); }, anim ? 420 : 520); }
  if (q.k === 'samp') gm.orb = new Orb($('.o', el), { state: 'Connecting', size: 104, hero: true });
  if (q.k === 'age') ruler(el);
}
/* the sound: ten seconds; the ring of dots goes out one by one */
function sound(q) { gm.au.pause(); gm.au.src = q.a; gm.au.currentTime = 0; gm.au.play().catch(() => { gm.left = 1; ring(); }); gm.t0 = performance.now(); if (!gm.run) { gm.run = true; run(() => { if (!gm.run) return false; const d = gm.au.duration || 10; gm.left = clamp(1 - gm.au.currentTime / d); ring(); if (gm.au.ended) { gm.run = false; gm.left = 0; ring(); return false; } }); } }
function stopSnd() { gm.run = false; gm.au.pause(); }
function ring() { const c = $('.ring', gmIn.querySelector('.q:last-child') || gmIn); if (!c) return; const s = c.clientWidth || 232, d = 2; if (c.width !== s * d) c.width = c.height = s * d; const g = c.getContext('2d'); g.setTransform(d, 0, 0, d, 0, 0); g.clearRect(0, 0, s, s); const ink = getComputedStyle(phone).getPropertyValue('--ink'); for (let i = 0; i < 60; i++) { const a = -Math.PI / 2 + i / 60 * Math.PI * 2, f = clamp(gm.left * 60 - i); g.fillStyle = `rgba(${ink},${(.14 + .76 * f).toFixed(3)})`; g.beginPath(); g.arc(s / 2 + Math.cos(a) * (s / 2 - 6), s / 2 + Math.sin(a) * (s / 2 - 6), 1.4 + 1 * f, 0, 6.2832); g.fill(); } }
/* the ruler of years: drag, let go, it settles on a year */
function ruler(el) {
  const rl = $('#rl', el), rr = $('#ruler', el), big = $('.age .big', el), GAP = 15, MAX = 50; rl.innerHTML = Array.from({ length: MAX + 1 }, (_, i) => `<i class="${i % 5 ? '' : 't'}" style="left:${i * GAP}px"></i>${i % 10 ? '' : `<em style="left:${i * GAP}px">${i}</em>`}`).join('');
  let last = 10; const s = new Spring(10, { ...SPR(.34, .9), eps: .004 }, (v) => { rl.style.transform = `translateX(${(-v * GAP).toFixed(2)}px)`; const n = clamp(Math.round(v), 0, MAX); if (n !== last) { last = n; big.textContent = n; $('.age .u', el).textContent = plural(n, 'год', 'года', 'лет'); vib(3); } gm.age = n; }); s.snap(10); gm.age = 10;
  let g = null; rr.addEventListener('pointerdown', (e) => { s.alive = false; g = { x: e.clientX, v: s.v, tk: tracker() }; cap(rr, e.pointerId); }); rr.addEventListener('pointermove', (e) => { if (!g) return; g.tk.add(e.clientX / zoom, 0); let v = g.v - (e.clientX - g.x) / zoom / GAP; if (v < 0) v *= .3; if (v > MAX) v = MAX + (v - MAX) * .3; s.v = v; s.on(v); });
  const end = () => { if (!g) return; const v = -g.tk.vel().x; g = null; s.set(clamp(Math.round(s.v + project(v, .994) / GAP), 0, MAX), v / GAP); }; rr.addEventListener('pointerup', end); rr.addEventListener('pointercancel', end); gm.rl = s;
}
function answer(i) {
  if (gm.lock) return; gm.lock = true; const q = QS[gm.i], el = $('#gQ').lastElementChild, ok = q.k === 'age' ? Math.abs(gm.age - q.v) <= 1 : i === q.r; stopSnd(); gm.res.push(ok); el.classList.add('done'); segs(); vib(ok ? [10, 50, 16] : 30);
  $$('[data-o]', el).forEach((b, j) => { b.classList.add(j === q.r ? 'right' : 'miss'); if (j === i && !ok) b.classList.add('bad'); });
  if (q.k === 'age') { gm.rl.set(q.v); const b = $('[data-g=age]', el); b.dataset.g = 'next'; b.textContent = gm.i === 9 ? 'Итог' : 'Дальше'; } else $('.next', el).textContent = gm.i === 9 ? 'Итог' : 'Дальше';
  const ans = q.k === 'age' ? `${q.v} года` : q.o[q.r][0], sb = $('.q-sub', el); sb.innerHTML = `<b>${ok ? 'Точно.' : q.k === 'age' ? `На самом деле ${ans}.` : `Это ${ans}.`}</b> ${q.f}`; if (!still()) sb.animate([{ opacity: 0, transform: 'translateY(8px)' }, { opacity: 1, transform: 'none' }], { duration: 300, easing: 'cubic-bezier(.22,.9,.3,1)' });
}
/* the result: every right answer leaves the row at the top and lights a bar in today's column, then the line reaches today */
function result(fresh = true) {
  const from = $$('.segs i', gmIn).map((s) => box(s)); stopSnd(); gm.i = 10; $('.g-no', gmIn).textContent = ''; const n = okN(), host = $('#gQ'), move = fresh && !still(), d = runDays(), best = Math.max(BEST, d);
  const head = n >= 9 ? 'Почти без промахов' : n >= 7 ? 'Хороший слух и память' : n >= 4 ? 'Крепкая середина' : 'Завтра будет легче';
  host.innerHTML = `<div class="res"><div class="scroller" id="resSc"><div class="sc-in"><div class="sum"><div class="n"><b id="rsN">${move ? 0 : n}</b><span>из 10 сегодня</span></div><div class="n r"><b id="rsD">${move ? d - 1 : d}</b><span id="rsW">${plural(move ? d - 1 : d, 'день', 'дня', 'дней')} подряд</span></div></div>${meter(true, move ? 0 : n)}<p class="how">Один столбик на день, одно деление на верный ответ. Лучшая серия: ${best} ${plural(best, 'день', 'дня', 'дней')}.</p><div class="lst">${QS.map((q, i) => { const o = q.o && q.o[q.r], t = q.t || o[0], s = q.s || (q.k === 'faces' ? q.f : o[1]); return `<button class="rr"><img src="${CV(q.c)}" alt=""><span class="x"><b>${t}</b><small>${s}</small></span><span class="mark ${gm.res[i] ? '' : 'no'}">${icon(gm.res[i] ? 'Check' : 'Close')}</span></button>`; }).join('')}</div></div></div><div class="res-bar"><button class="act main" data-g="all">${GLYPH}<span>Песни из игры</span></button><button class="next" data-g="close">Готово</button></div></div>`;
  dragScroll($('#resSc')); const sgs = $('.segs', gmIn); sgs.classList.add('gone'); sgs.insertAdjacentHTML('afterend', `<h2 class="g-t">${head}</h2>`); if (!move) return;
  const line = $('.eq s', host), days = WEEK.length - 1; line.style.transition = 'none'; line.style.transform = `scaleX(${(d - 1) / d})`; cascade([...$$('.sum .n,.eq', host)], { by: 14 }); cascade([$('.g-t', gmIn), ...$$('.how,.rr', host)], { by: 14, step: 34, delay: 420 });
  const bars = $$('.eq .now i b', host).reverse(), fly = document.createElement('div'); fly.className = 'fly-l'; gmIn.append(fly); let k = 0; const em = $('.eq .now em', host);
  gm.res.forEach((ok, i) => { const a = from[i], s = document.createElement('i'); s.className = ok ? '' : 'no'; s.style.cssText = `left:${a.x}px;top:${a.y}px;width:${a.w}px;height:${a.h}px`; fly.append(s);
    if (!ok) { s.animate([{ opacity: 1 }, { opacity: 0 }], { duration: 300, fill: 'forwards' }); return; } const at = k++, b = bars[at], z = box(b), dx = z.x - a.x, dy = z.y - a.y;
    s.animate([{ transform: 'none' }, { transform: `translate(${dx * .5}px,${dy * .42}px) scale(${(1 + z.w / a.w) / 2},1)`, offset: .5 }, { transform: `translate(${dx}px,${dy}px) scale(${z.w / a.w},${z.h / a.h})` }], { duration: 520, delay: 260 + at * 70, easing: 'cubic-bezier(.3,.1,.2,1)', fill: 'both' }).onfinish = () => { if (!b.isConnected) return; b.classList.add('f'); s.remove(); $('#rsN').textContent = em.textContent = at + 1; vib(5); if (at + 1 === n) { line.style.transition = ''; line.style.transform = 'none'; setTimeout(() => { const D = $('#rsD'); if (D) { D.textContent = d; $('#rsW').textContent = `${plural(d, 'день', 'дня', 'дней')} подряд`; D.animate([{ transform: 'scale(1.14)' }, { transform: 'none' }], { duration: 420, easing: 'cubic-bezier(.2,.9,.3,1)' }); vib([8, 50, 14]); } fly.remove(); }, 380); } }; });
  if (!n) { line.style.transition = ''; line.style.transform = 'none'; $('#rsD').textContent = d; $('#rsW').textContent = `${plural(d, 'день', 'дня', 'дней')} подряд`; fly.remove(); }
}
gmIn.addEventListener('click', (e) => {
  const o = e.target.closest('[data-o]'), g = e.target.closest('[data-g]'); if (o) return answer(+o.dataset.o); if (!g) return; const k = g.dataset.g;
  if (k === 'close') closeGame(); if (k === 'replay' && !gm.lock) sound(QS[gm.i]); if (k === 'age') answer(); if (k === 'next') { if (gm.res.length === 10) { gm.done = true; result(true); } else { gm.i = gm.res.length; ask1(true); } } if (k === 'all') toast('В приложении включатся десять песен из вопросов');
});
