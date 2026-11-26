// stats.js — the statistics tab, the web's variant «А · Разворот» in one column, without the achievements
// (the owner, 2026-11-26: «Ачивки на телефоне наверное не надо»). Accent = the favourite song's cover colour.
// Charts grow in when first seen; a finger on a chart says the value in place — no tooltips — and ticks.
const ST = DATA.stats;
const MON_G = ['января', 'февраля', 'марта', 'апреля', 'мая', 'июня', 'июля', 'августа', 'сентября', 'октября', 'ноября', 'декабря'];
const ruDay = (iso) => { const d = new Date(iso + 'T12:00:00'); return `${d.getDate()} ${MON_G[d.getMonth()]}`; };
const dec1 = (x) => String(Math.round(x * 10) / 10).replace('.', ',');
const nx = (n, a, b, c) => `${nf(n)} ${plural(Math.round(n), a, b, c)}`;

/** comparisons for the time (web Stats.tsx `phrases`, the owner's favourites kept) */
function phrases(H, plays, top) {
  const tms = (x) => { const r = Math.round(x * 2) / 2; if (r < 1) return 'почти целиком'; return r % 1 ? `${Math.floor(r)},5 раза` : `${r} ${plural(r, 'раз', 'раза', 'раз')}`; };
  const km = H * 5, walk = [['до Твери', 180], ['до Петербурга', 710], ['до Минска', 720], ['до Варшавы', 1260], ['до Берлина', 1820], ['до Парижа', 2850]].filter((w) => km > w[1]).at(-1);
  const hours = `${nf(H)} ${plural(Math.round(H), 'час', 'часа', 'часов')}`;
  return [
    `<b>«Bohemian Rhapsody»</b> ${nx((H * 60) / 5.92, 'раз', 'раза', 'раз')} подряд. Is this the real life? Да, это твоя статистика`,
    `Это как <b>долететь до Луны</b> ${tms(H / 76)}`,
    `Можно было бы сварить <b>${nx((H * 60) / 8, 'кастрюлю', 'кастрюли', 'кастрюль')} пельменей</b>. По восемь минут, с лавровым листом`,
    `<b>«Never Gonna Give You Up»</b> ${nx((H * 60) / 3.55, 'раз', 'раза', 'раз')} подряд. Тебя бы зарикроллили на всю жизнь вперёд`,
    `«4′33″» Джона Кейджа <b>${nx((H * 60) / 4.55, 'раз', 'раза', 'раз')}</b> подряд — и ни одной ноты`,
    H < 264.4 ? `Ещё <b>${dec1(264.4 - H)} ч</b> — и ты перекроешь рекорд Рэнди Гарднера: 264 часа без сна. Он, правда, обходился без музыки` : 'Ты перекрыл рекорд Рэнди Гарднера: <b>264 часа</b> без сна. Только он не спал, а ты слушал',
    `Ленивец за это время прополз бы <b>${nf(H * 0.24)} км</b>. Медленно, но под хороший бит`,
    `«Сапсан» успел бы сгонять <b>из Москвы в Петербург</b> ${tms(H / 3.75)}`,
    `Хватило бы на <b>«Игру престолов»</b> целиком ${tms(H / 70)} — и на то, чтобы ещё раз разочароваться в финале`,
    H < 350 ? `Ещё <b>${nf(350 - H)} ч</b> — и это был бы испанский до B1. Но ${esc(top)}, видимо, важнее` : `За это время можно было выучить <b>испанский до B1</b>. Но ${esc(top)}, видимо, важнее`,
    `<b>«Stayin' Alive»</b> ${nx((H * 60) / 4.75, 'раз', 'раза', 'раз')} подряд. Под неё делают массаж сердца — так что ты, считай, спас целый город`,
    `«You only get one shot» — у тебя их было <b>${nf(plays)}</b>. Эминем бы не одобрил`,
    `У Jay-Z «99 Problems», но <b>${hours} музыки</b> — явно не одна из них`,
    `МКС облетела бы Землю <b>${nx((H * 60) / 92, 'раз', 'раза', 'раз')}</b>`,
    walk ? `Пешком ты прошёл бы <b>${nf(km)} км</b> — дальше, чем от Москвы ${walk[0]}` : `Пешком ты прошёл бы <b>${nf(km)} км</b>`,
  ];
}
const NOM = { 'Хип-хоп': 'хип-хоп', Поп: 'поп', Рок: 'рок', Электроника: 'электроника', Альтернатива: 'альтернатива', 'R&B и соул': 'R&B и соул', Саундтреки: 'саундтреки', 'Ню-метал': 'ню-метал' };
const DEC = { 1960: 'шестидесятых', 1970: 'семидесятых', 1980: 'восьмидесятых', 1990: 'девяностых', 2000: 'нулевых', 2010: 'десятых', 2020: 'двадцатых' };
const ORD = ['', '', 'второй', 'третий', 'четвёртый', 'пятый', 'шестой', 'седьмой', 'восьмой', 'девятый', 'десятый', 'одиннадцатый', 'двенадцатый', 'тринадцатый', 'четырнадцатый', 'пятнадцатый', 'шестнадцатый', 'семнадцатый', 'восемнадцатый', 'девятнадцатый', 'двадцатый'];
const HOURW = ['полуночи', 'часа ночи', 'двух', 'трёх', 'четырёх', 'пяти', 'шести', 'семи', 'восьми', 'девяти', 'десяти', 'одиннадцати', 'полудня', 'часа дня', 'двух', 'трёх', 'четырёх', 'пяти', 'шести', 'семи', 'восьми', 'девяти', 'десяти', 'одиннадцати'];
const ADJ = { US: 'американские', GB: 'британские', CA: 'канадские', DE: 'немецкие', FR: 'французские', AU: 'австралийские', SE: 'шведские', RU: 'русские', IE: 'ирландские', JM: 'ямайские', NZ: 'новозеландские', BB: 'барбадосские' };
/** the listener's portrait, built from the data in plain sentences (web Stats.tsx `portrait`) */
function portrait() {
  const s = [], g = ST.genres.map((k) => k[0]).filter((k) => NOM[k]);
  const d = ST.decades.slice(0, 2).map((k) => +k[0]).sort();
  if (g.length >= 2) s.push(`Твоя музыка — это прежде всего <b>${NOM[g[0]]}</b> и <b>${NOM[g[1]]}</b>${d.length === 2 && DEC[d[0]] && DEC[d[1]] ? ` ${DEC[d[0]]} и ${DEC[d[1]]}` : ''}.`);
  const fa = ST.artists[0];
  if (fa) { const n = Math.round(100 / Math.max(1, fa.share)); s.push(`Чаще всех звучит <b>${esc(fa.name)}</b> — ${fa.share >= 50 ? 'больше половины всей музыки' : n <= 20 && ORD[n] ? `примерно каждый ${ORD[n]} час твоей музыки` : `${dec1(fa.share)} % времени`}.`); }
  const h = ST.hours.indexOf(Math.max(...ST.hours));
  const part = h <= 4 ? 'глубокой ночью' : h <= 10 ? 'утром' : h <= 16 ? 'днём' : h <= 21 ? 'вечером' : 'поздно вечером';
  const r = ST.days / ST.cal.length;
  s.push(`Слушаешь чаще всего ${part}, около ${HOURW[h]}${r > 0.85 ? `, и почти без перерывов: музыка была в ${ST.days} днях из ${ST.cal.length}` : r > 0.5 ? ', через день или чаще' : ''}.`);
  const c = ST.countries.filter((k) => k[0] !== '—'), c1 = c[0], c2 = c[1];
  if (c1 && ADJ[c1[0]]) {
    const w = c1[1] >= 50 ? 'больше половины времени' : c1[1] >= 40 ? 'почти половина времени' : c1[1] >= 30 ? 'около трети времени' : `${dec1(c1[1])} % времени`;
    s.push(`Артисты у тебя в основном <b>${ADJ[c1[0]]}</b> — на них приходится ${w}${c2 && ADJ[c2[0]] ? `, на втором месте ${ADJ[c2[0]]}` : ''}.`);
  }
  return s.join(' ');
}

let statsBuilt = false;
function statsEnter(p) { if (!statsBuilt) buildStats(p); }
function buildStats(p = panes.stats) {
  statsBuilt = true;
  p.inner.innerHTML = '';
  p.el.classList.toggle('banner', S.state === 'offline');
  if (S.state === 'loading') { p.inner.innerHTML = `<div class="st st-skel">${['60%', '40%', '90%', '100%', '70%'].map((w, i) => `<i class="sk" style="height:${[64, 18, 18, 140, 96][i]}px;width:${w}"></i>`).join('')}</div>`; return; }
  if (S.state === 'error') { p.inner.append(stateBox('albums')); return; }
  if (S.state === 'empty') { p.inner.innerHTML = '<div class="state-box"><b>Статистика появится после первых прослушиваний</b><p>Включи что-нибудь — здесь соберётся время, дни, любимые и твой портрет слушателя.</p></div>'; return; }
  const H = ST.ms / 3.6e6, list = phrases(H, ST.plays, ST.artists[0]?.name || 'любимый артист');
  const el = document.createElement('div');
  el.className = 'st';
  el.style.setProperty('--fav0', ST.tracks[0]?.acc || '#e0b070');
  const calMax = Math.max(...ST.cal.map((c) => c[1])), off = (new Date(ST.cal[0][0] + 'T12:00:00').getDay() + 6) % 7;
  const hMax = Math.max(...ST.hours), peakH = ST.hours.indexOf(hMax);
  const fin = Math.round(ST.avgDay / 60000);
  el.innerHTML = `
  <section class="st-sec" style="padding-top:6px"><div class="st-lbl">Ты слушал музыку с ${ruDay(ST.since)}</div>
    <div class="st-time"><b class="num">${nf(H)}</b><span>${plural(Math.round(H), 'час', 'часа', 'часов')}</span></div>
    <button class="st-cmp" id="stCmp" aria-label="Другое сравнение"><span class="rot">${icon('Refresh')}</span><span class="cmpw"><p>${list[0]}</p></span></button></section>
  <section class="st-sec"><div class="st-lbl">Портрет слушателя</div><p class="st-portrait">${portrait()}</p><div class="st-src">Собран из твоих прослушиваний. Когда вернётся модель, она перепишет его живее.</div></section>
  <section class="st-sec" data-grow><div class="st-say" id="calSay"><b></b><span></span></div>
    <div class="cal" id="cal">${'<i class="x"></i>'.repeat(off)}${ST.cal.map(([d, n], i) => `<i class="${n ? 'on' : ''}" data-i="${i}" style="--v:${n ? (0.28 + 0.72 * n / calMax).toFixed(3) : 0};--d:${Math.floor((i + off) / 7)}"></i>`).join('')}</div>
    <div class="streak"><div><b>${ST.streak}</b><small>${plural(ST.streak, 'день', 'дня', 'дней')} подряд — сейчас</small></div><div><b>${ST.best}</b><small>лучшая серия</small></div><div><b>${ST.days}</b><small>${plural(ST.days, 'день', 'дня', 'дней')} с музыкой из ${ST.cal.length}</small></div></div></section>
  <section class="st-sec" data-grow><div class="facts3"><div><b>${Math.floor(fin / 60)} ч ${fin % 60} мин</b><small>в среднем за день</small></div><div><b>${ST.finPct} %</b><small>песен дослушиваешь до конца</small></div></div>
    <div class="st-say" id="hSay" style="margin-top:18px"><b></b><span></span></div>
    <div class="hours" id="hours">${ST.hours.map((n, i) => `<i data-i="${i}" style="--v:${Math.max(0.03, n / hMax).toFixed(3)}"></i>`).join('')}</div>
    <div class="hours-x"><span>00</span><span>06</span><span>12</span><span>18</span><span>23</span></div></section>
  <section class="st-sec"><div class="st-lbl">Любимые артисты</div><div class="fav" id="favA"></div></section>
  <section class="st-sec"><div class="st-lbl">Любимые песни</div><div class="fav" id="favT"></div></section>
  <section class="st-sec" data-grow><div class="st-say" id="ySay"><b></b><span></span></div><div class="years" id="years"></div><div class="years-x" id="yx"></div></section>
  <section class="st-sec" data-grow><div class="st-lbl">Жанры — по времени</div><div class="bars" id="gBars"></div></section>
  <section class="st-sec" data-grow style="padding-bottom:12px"><div class="st-lbl">Страны артистов — по времени</div><div class="bars" id="cBars"></div></section>`;
  p.inner.append(el);
  // the comparison turns on a tap: the old one dissolves, the next develops in place; the icon turns once
  let ci = 0, turns = 0;
  $('#stCmp', el).addEventListener('click', (e) => {
    ci = (ci + 1) % list.length; turns++;
    $('.rot', e.currentTarget).style.transform = `rotate(${turns * 180}deg)`;
    const w = $('.cmpw', e.currentTarget), old = w.firstElementChild, nu = document.createElement('p');
    nu.innerHTML = list[ci]; w.append(nu);
    if (still()) { old.remove(); return; }
    old.animate([{ opacity: 1, filter: 'blur(0)' }, { opacity: 0, filter: 'blur(4px)' }], { duration: 160, easing: 'ease-in', fill: 'forwards' }).finished.then(() => old.remove());
    nu.animate([{ opacity: 0, filter: 'blur(5px)', transform: 'translateY(4px)' }, { opacity: 1, filter: 'blur(0)', transform: 'none' }], { duration: 380, delay: 110, easing: 'cubic-bezier(.22,.9,.3,1)', fill: 'backwards' });
  });
  // the days: a finger over the calendar names the day
  const calSay = $('#calSay', el), cells = $$('#cal i[data-i]', el), calOut = () => say(calSay, `${ST.days} ${plural(ST.days, 'день', 'дня', 'дней')} с музыкой`, `с ${ruDay(ST.since)}`);
  calOut();
  scrubber($('#cal', el), (x, y) => { const r = cells.map((c) => c.getBoundingClientRect()); let best = -1, d = 1e9; r.forEach((b, i) => { const dd = Math.hypot(b.left + b.width / 2 - x, b.top + b.height / 2 - y); if (dd < d) { d = dd; best = i; } }); return best; },
    (i) => { cells.forEach((c, j) => c.classList.toggle('hot', j === i)); const [dd, n] = ST.cal[i]; say(calSay, ruDay(dd), n ? `${n} ${plural(n, 'песня', 'песни', 'песен')}` : 'тишина'); vib(n === calMax ? 'Peak' : 'Scrub'); },
    () => { cells.forEach((c) => c.classList.remove('hot')); calOut(); });
  // the hours
  const hSay = $('#hSay', el), bars = $$('#hours i', el), hOut = () => say(hSay, `Пик — около ${String(peakH).padStart(2, '0')}:00`, 'песни по часам');
  hOut();
  scrubber($('#hours', el), (x) => { const r = $('#hours', el).getBoundingClientRect(); return clamp(Math.floor(((x - r.left) / r.width) * 24), 0, 23); },
    (i) => { bars.forEach((b, j) => b.classList.toggle('hot', j === i)); say(hSay, `${String(i).padStart(2, '0')}:00 – ${String((i + 1) % 24).padStart(2, '0')}:00`, `${nf(ST.hours[i])} ${plural(ST.hours[i], 'песня', 'песни', 'песен')}`); vib(i === peakH ? 'Peak' : 'Scrub'); },
    () => { bars.forEach((b) => b.classList.remove('hot')); hOut(); });
  favStack($('#favA', el), ST.artists.map((a) => ({ img: a.img, mean: a.acc, title: a.name, sub: `${dec1(a.h)} ч · ${dec1(a.share)} % всей музыки`, round: true })));
  favStack($('#favT', el), ST.tracks.map((t) => ({ img: t.img, mean: t.acc, title: t.t, sub: `${t.ar} · ${t.plays} ${times(t.plays)}` })));
  years($('#years', el), $('#ySay', el), $('#yx', el));
  barList($('#gBars', el), ST.genres.slice(0, 6).map(([k, v]) => ({ name: esc(k), v })));
  barList($('#cBars', el), ST.countries.filter((c) => c[0] !== '—').slice(0, 6).map(([k, v]) => ({ name: (DATA.flags[k] ? `<img src="${DATA.flags[k]}" alt="">` : '') + esc(countryName(k)), v })));
  // charts grow in when first seen; the ladder only for that first growth
  const grow = $$('[data-grow]', el);
  grow.forEach((s) => s.classList.add('grow-wait'));
  if (still()) { grow.forEach((s) => s.classList.remove('grow-wait')); return; }
  const io = new IntersectionObserver((es) => es.forEach((e) => {
    if (!e.isIntersecting) return;
    io.unobserve(e.target);
    const s = e.target;
    $$('.cal i,.hours i,.bar', s).forEach((c, i) => { c.style.transitionDelay = `${Math.min(i * (c.classList.contains('bar') ? 60 : 12), 520)}ms`; });
    s.classList.remove('grow-wait');
    setTimeout(() => $$('.cal i,.hours i,.bar', s).forEach((c) => { c.style.transitionDelay = ''; }), 1400);
    const path = $('path.l', s); if (path) path.animate([{ strokeDashoffset: path.getTotalLength() }, { strokeDashoffset: 0 }], { duration: 900, easing: 'cubic-bezier(.22,.9,.3,1)' });
  }), { root: p.el, threshold: 0.35 });
  grow.forEach((s) => io.observe(s));
}
function say(host, a, b) { host.firstElementChild.textContent = a; host.lastElementChild.textContent = b; }
/** a finger on a chart: index under it → onAt; lifted → onOut. A finger that rests (140 ms) or moves sideways
 *  takes the chart; one that moves up or down first is a scroll and is left to the page. */
function scrubber(el, at, onAt, onOut) {
  let cur = -1, id = null, on = false, x0 = 0, y0 = 0, timer = 0;
  const take = (e) => { on = true; clearTimeout(timer); cap(el, id); panes.stats.ds.cancel(); cur = at(e.clientX, e.clientY); if (cur >= 0) onAt(cur); };
  el.addEventListener('pointerdown', (e) => {
    id = e.pointerId; on = false; x0 = e.clientX; y0 = e.clientY;
    const ev = { clientX: e.clientX, clientY: e.clientY };
    timer = setTimeout(() => { if (id != null && !on) take(ev); }, 140);
  });
  el.addEventListener('pointermove', (e) => {
    if (e.pointerId !== id) return;
    if (!on) {
      const dx = Math.abs(e.clientX - x0), dy = Math.abs(e.clientY - y0);
      if (dy > 8 * zoom && dy > dx) { clearTimeout(timer); id = null; return; }
      if (dx > 8 * zoom) take(e);
      return;
    }
    e.stopPropagation();
    const i = at(e.clientX, e.clientY); if (i !== cur && i >= 0) { cur = i; onAt(i); }
  });
  const up = (e) => {
    if (e.pointerId !== id) return;
    clearTimeout(timer);
    if (!on && e.type === 'pointerup') { const i = at(e.clientX, e.clientY); if (i >= 0) { onAt(i); setTimeout(onOut, 1200); } }
    else if (on) onOut();
    id = null; cur = -1; on = false;
  };
  el.addEventListener('pointerup', up); el.addEventListener('pointercancel', up);
}
/** the top three as a stack: the front one, the next peeking; a swipe or a tap turns it */
function favStack(host, items) {
  let k = 0;
  host.innerHTML = items.map((it, i) => `<div class="fav-card${it.round ? ' round' : ''}" data-i="${i}"><div class="cv" style="--mean:${it.mean || '#333'}">${it.img ? `<img src="${IMGS(it.img)}" alt="">` : ''}</div></div>`).join('')
    + `<div class="fav-tx"><div>${txt(0)}</div></div><div class="fav-dots">${items.map((_, i) => `<i class="${i ? '' : 'on'}"></i>`).join('')}</div>`;
  const cards = $$('.fav-card', host), tx = $('.fav-tx', host), dots = $$('.fav-dots i', host);
  function txt(i) { const it = items[i]; return `<span class="rank">№${i + 1}</span><b>${esc(it.title)}</b><small>${esc(it.sub)}</small>`; }
  function lay(leaving = -1) {
    cards.forEach((c, i) => {
      const pos = (i - k + items.length) % items.length;
      if (i === leaving && !still()) {
        c.style.zIndex = 9; c.style.transform = 'translateX(-70%) rotate(-10deg) scale(.9)'; c.style.opacity = '0';
        setTimeout(() => { c.style.transition = 'none'; c.style.zIndex = 1; c.style.transform = `translate(${pos * 16}px,${-pos * 10}px) scale(${1 - pos * 0.08})`; c.style.opacity = String(1 - pos * 0.3); void c.offsetWidth; c.style.transition = ''; }, 280);
        return;
      }
      c.style.zIndex = 5 - pos; c.style.transform = `translate(${pos * 16}px,${-pos * 10}px) scale(${1 - pos * 0.08})`; c.style.opacity = String(1 - pos * 0.3);
      c.style.filter = pos ? 'saturate(.7)' : '';
    });
    dots.forEach((d, i) => d.classList.toggle('on', i === k));
  }
  function turn(dir = 1) {
    const leaving = dir > 0 ? k : -1;
    k = (k + dir + items.length) % items.length;
    vib('Turn');
    lay(leaving);
    const old = tx.firstElementChild, nu = document.createElement('div');
    nu.innerHTML = txt(k); nu.className = 'wait'; tx.append(nu);
    old.classList.add('out'); setTimeout(() => old.remove(), 160);
    setTimeout(() => nu.classList.remove('wait'), still() ? 0 : 130);
  }
  lay();
  let x0 = null, id = null;
  host.addEventListener('pointerdown', (e) => { x0 = e.clientX; id = e.pointerId; });
  host.addEventListener('pointermove', (e) => {
    if (e.pointerId !== id || x0 == null) return;
    if (Math.abs(e.clientX - x0) > 12 * zoom) { e.stopPropagation(); cap(host, id); }
  });
  host.addEventListener('pointerup', (e) => {
    if (e.pointerId !== id || x0 == null) return;
    const dx = (e.clientX - x0) / zoom; x0 = null;
    if (Math.abs(dx) > 40) turn(dx < 0 ? 1 : -1); else if (Math.abs(dx) < 8) turn(1);
  });
}
/** the library by year: a smooth landscape, the peak labelled; a finger runs a line and a dot along it */
function years(host, sayEl, xEl) {
  const ys = ST.years.filter(([y]) => y >= 1970), y0 = ys[0][0], y1 = ys[ys.length - 1][0];
  const by = new Map(ys), max = Math.max(...ys.map((v) => v[1]));
  const all = []; for (let y = y0; y <= y1; y++) all.push([y, by.get(y) || 0]);
  // a landscape, not a seismogram: the line runs over a three-year average; the finger still reads the year itself
  const sm = all.map((_, i) => (all[Math.max(0, i - 1)][1] + 2 * all[i][1] + all[Math.min(all.length - 1, i + 1)][1]) / 4);
  const smax = Math.max(...sm);
  const W = host.clientWidth || (M.W - 2 * M.pad), Hh = 150, top = 22, bot = 16;
  const X = (i) => (i / (all.length - 1)) * W, Y = (v) => top + (1 - v / smax) * (Hh - top - bot), YI = (i) => Y(sm[i]);
  const pts = sm.map((v, i) => [X(i), Y(v)]);
  let d = `M${pts[0][0]},${pts[0][1]}`;
  for (let i = 1; i < pts.length; i++) { const [a, b] = [pts[i - 1], pts[i]], mx = (a[0] + b[0]) / 2; d += ` C${mx},${a[1]} ${mx},${b[1]} ${b[0]},${b[1]}`; }
  const peak = all.reduce((a, b) => (b[1] > a[1] ? b : a));
  host.innerHTML = `<svg viewBox="0 0 ${W} ${Hh}" preserveAspectRatio="none"><defs><linearGradient id="yg" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="var(--fav)" stop-opacity=".42"/><stop offset="1" stop-color="var(--fav)" stop-opacity="0"/></linearGradient></defs>`
    + `<path d="${d} L${W},${Hh - bot} L0,${Hh - bot} Z" fill="url(#yg)"/><path class="l" d="${d}" fill="none" stroke="var(--fav)" stroke-width="2.2" stroke-linecap="round" stroke-dasharray="2000"/></svg>`
    + `<span class="ln" hidden></span><span class="dot" hidden></span><span class="say">${peak[0]}</span>`;
  const ln = $('.ln', host), dot = $('.dot', host), lab = $('.say', host);
  const pi = all.indexOf(peak);
  const put = (i) => { lab.style.left = X(i) + 'px'; lab.style.top = Math.max(0, YI(i) - 22) + 'px'; };
  put(pi);
  const out = () => { ln.hidden = dot.hidden = true; put(pi); lab.textContent = peak[0]; say(sayEl, `Больше всего песен — ${peak[0]}`, `${nf(peak[1])} в библиотеке`); };
  out();
  xEl.innerHTML = [y0, Math.round((y0 + y1) / 2), y1].map((y) => `<span>${y}</span>`).join('');
  scrubber(host, (x) => { const r = host.getBoundingClientRect(); return clamp(Math.round(((x - r.left) / r.width) * (all.length - 1)), 0, all.length - 1); },
    (i) => { ln.hidden = dot.hidden = false; ln.style.left = X(i) + 'px'; dot.style.left = X(i) + 'px'; dot.style.top = YI(i) + 'px'; lab.textContent = all[i][0]; put(i); say(sayEl, `${all[i][0]}`, `${nf(all[i][1])} ${plural(all[i][1], 'песня', 'песни', 'песен')} в библиотеке`); vib(i === pi ? 'Peak' : 'Scrub'); },
    out);
}
function barList(host, rows) {
  const max = Math.max(...rows.map((r) => r.v));
  host.innerHTML = rows.map((r) => `<div class="bar" style="--v:${(r.v / max).toFixed(3)}"><span>${r.name}</span><em>${dec1(r.v)} %</em><i></i></div>`).join('');
  const bars = $$('.bar', host);
  scrubber(host, (x, y) => bars.findIndex((b) => { const r = b.getBoundingClientRect(); return y >= r.top - 5 && y <= r.bottom + 5; }),
    (i) => { bars.forEach((b, j) => b.classList.toggle('hot', j === i)); $('em', bars[i]).textContent = `${dec1(rows[i].v)} % времени`; vib(i === 0 ? 'Peak' : 'Scrub'); },
    () => bars.forEach((b, j) => { b.classList.remove('hot'); $('em', b).textContent = `${dec1(rows[j].v)} %`; }));
}
