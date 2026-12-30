/* answer.js — a request and its answer share one room, one orb and one title.
   Everything on the way is driven by a single value t (0 the page, 1 the answer), a spring without overshoot:
     0 – .42  the page fades where it stands
     0 – 1    the name of the request goes to the header (a little ahead, to be there before the answer), the orb goes straight to its seat
     .45 – 1  the answer comes in
   Back is the same value going down, so a back gesture can hold it at any point. Nothing stretches and nothing waits on a timer. */
const sn = { on: false, shut: false, t: 0, d: 1, src: null, word: null, keep: null, home: null };
const ansEl = $('#ans'), anIn = $('#anIn'), anSc = $('#anSc'), pg = $('#pgHome'), stageEl = $('#stage');
const an = { key: null, ids: [], i: 0, mode: 'quick', timers: [], rec: null };
const goS = new Spring(0, { ...SPR(.54, 1), eps: .0006 }, (v) => { sn.t = v; sceneDraw(); });
const sitS = new Spring(1, { ...SPR(.52, 1), eps: .0006 }, (v) => { sn.d = v; sceneDraw(); });
const anDrag = dragScroll(anSc, { onScroll: () => { if (sn.on) sceneDraw(); } });
const SEAT = 88;
/* while a typed question is being read the orb hangs in the middle; a ready request needs no such stop */
const workSpot = () => ({ x: M.W / 2, y: Math.min(M.H * .4, 350), z: S0 });
function seatSpot() { const s = $('.an-top .seat', anIn); return s ? { x: s.offsetLeft + SEAT / 2, y: s.offsetTop + SEAT / 2 - anSc.scrollTop + anDrag.over, z: SEAT } : workSpot(); }
const mixSpot = (a, b, k) => ({ x: lerp(a.x, b.x, k), y: lerp(a.y, b.y, k), z: lerp(a.z, b.z, k) });

function sceneDraw() {
  if (!sn.on) return; const t = clamp(sn.t), to = sn.keep || mixSpot(workSpot(), seatSpot(), sn.d), o = mixSpot(homeSpot(), to, t), seat = $('.an-top .seat', anIn);
  if (seat && !sn.keep && t > .9995 && sn.d > .9995) orbPut(seat, SEAT / 2, SEAT / 2, SEAT); else orbPut(olayer, o.x, o.y, o.z);
  sn.spot = o; stageEl.style.setProperty('--out', clamp(t / .42).toFixed(3)); stageEl.style.setProperty('--in', clamp((t - .45) / .55).toFixed(3)); pg.style.visibility = t > .43 ? 'hidden' : '';
  const h2 = $('.an-top h2', anIn), F = sn.word;
  if (h2) { if (F && t < 1) { const k = 1 - (1 - t) ** 1.5; h2.style.transform = `translate(${lerp(F.x - h2.offsetLeft, 0, k).toFixed(1)}px,${lerp(F.y - h2.offsetTop + anSc.scrollTop, 0, k).toFixed(1)}px) scale(${lerp(F.k, 1, k).toFixed(4)})`; h2.style.willChange = 'transform'; h2.style.opacity = F.same ? 1 : clamp((t - .12) / .4).toFixed(3); } else { h2.style.transform = h2.style.willChange = ''; h2.style.opacity = F ? '' : clamp((t - .3) / .5).toFixed(3); } }
  const top = $('.an-top', anIn), s = anSc.scrollTop, hy = top ? top.offsetTop + (seat ? seat.offsetTop + SEAT / 2 : 0) : 78, c = clamp((s - 34) / 40); $('#anBack').style.top = `${lerp(hy, 58, clamp(s / 26)) - 22}px`; $('#anBar').style.opacity = (c * clamp((t - .6) / .4)).toFixed(3);
  wxGo();
  if (sn.shut && !goS.alive && t < .002) leave();
}

const row = (id) => { const t = T[id]; return `<div class="trow two" role="button" tabindex="0" data-t="${id}"><span class="art">${t[3] ? `<img src="${CV(t[3])}" alt="" decoding="async">` : ''}</span><span class="tt"><b>${esc(t[1])}</b><small>${esc(t[0])}</small></span><span class="d">${fmt(t[2])}</span></div>`; };
const GLYPH = '<span class="pg" aria-hidden="true"><i></i><i></i></span>';
const WORK = { sound: ['Разбираю запрос', 'Слушаю, что похоже по звуку', 'Убираю то, что было вчера'], list: ['Разбираю запрос', 'Подбираю песни', 'Убираю то, что было вчера'], ask: ['Разбираю вопрос', 'Смотрю твою историю', 'Собираю ответ'] };
const SAY = {
  repeat: 'Двадцать песен звучали у тебя хотя бы четыре раза за одну неделю, а потом пропали. Вот двенадцать из них.',
  rare: 'У The Weeknd таких семнадцать. Вот двенадцать, которые звучали реже всего.',
  never: 'Среди тех, кого ты слушаешь чаще всего, больше всего нетронутых песен у Linkin Park, Eminem и Nickelback. Вот двенадцать на пробу, все у разных артистов.',
  july: 'В июле у тебя не раз играли эти песни, и уже больше месяца они молчат.',
};
/* where the name stands now: on a tile, or under the greeting. The same words fly; other words only take the place over */
function wordOf(src) { const b = $('b', src), el = b || src, r = box(el), fs = parseFloat(getComputedStyle(el).fontSize), pt = b ? parseFloat(getComputedStyle(b).paddingTop) : 0; return { x: r.x, y: r.y + pt, k: fs / (24 * +css('--fs')), same: !!b, el }; }

/* open: src is what was touched; rec is a stored answer from the history */
function openAns({ key, title, src = null, mode = 'quick', rec = null }) {
  // a tap while the last answer is still leaving: the way back and the way there are one line, so it turns round where it is
  let t0 = 0; if (sn.on && sn.shut) { t0 = sn.t; leave(); } const again = sn.on, typed = mode !== 'quick' && !rec; an.timers.forEach(clearTimeout); an.timers = [];
  an.key = key; an.mode = rec ? rec.mode : mode; an.i = 0; an.ids = rec ? rec.ids : listsOf(key).lists[0]; an.rec = rec;
  if (!again) { Object.assign(sn, { on: true, shut: false, keep: null, src: src && !src.classList.contains('field') ? src : null }); sn.word = sn.src ? wordOf(sn.src) : null; if (sn.word && sn.word.same) sn.word.el.style.opacity = 0; }
  ansEl.hidden = false; anDrag.stop(); anSc.scrollTop = 0; anField.hidden = !(an.mode === 'list' || an.mode === 'ask'); anField.classList.add('wait'); $('#anBar b').textContent = title;
  anIn.innerHTML = `<header class="an-top"><h2>${esc(title)}</h2><span class="seat"></span></header><div class="an-body"></div>`; vib(10);
  if (typed) {
    orbSay('Searching', null); if (again) sitS.snap(1); else { sitS.alive = false; sitS.v = sitS.to = 0; sn.d = 0; } anIn.insertAdjacentHTML('beforeend', `<p class="an-stage" style="top:${again ? 150 : workSpot().y + S0 / 2 + 24}px"></p>`);
    const say = WORK[mode]; say.forEach((w, i) => an.timers.push(setTimeout(() => { const p = $('.an-stage', anIn); if (!p) return; p.textContent = w; if (i === 1) orbSay('Listening', null); if (!still()) p.animate([{ opacity: 0, transform: 'translateY(6px)' }, { opacity: 1, transform: 'none' }], { duration: 260, easing: 'ease-out' }); }, i * 850 + (again ? 0 : 240))));
    an.timers.push(setTimeout(() => { $('.an-stage', anIn)?.remove(); fill(title, true); orbSay('Breathing', null); sitS.set(1); vib([6, 40, 10]); }, say.length * 850 + 300));
  } else { sitS.alive = false; sitS.v = sitS.to = 1; sn.d = 1; fill(title, false); orbSay(rec ? 'Breathing' : REQ[key].orb || 'Weaving', null); if (!rec) an.timers.push(setTimeout(() => sn.on && !sn.shut && orbSay('Breathing', null), 1100)); }
  if (!again) { goS.v = sn.t = t0; goS.vel = 0; } goS.set(1); sceneDraw();
}
const request = (key, title, src) => openAns({ key, title, src });
function fill(title, typed) {
  const q = REQ[an.key], bd = $('.an-body', anIn), say = an.mode === 'ask' && SAY[an.key], u = say || (an.mode === 'sound' ? 'Понял так: ' + q.u[0].toLowerCase() + q.u.slice(1) : q.u);
  const cv = [...new Set(an.ids.map((i) => T[i][3]).filter((c) => PAL[c]))].slice(0, 3).map((c) => PAL[c][0]), g = cv.map(([h, s], i) => `--g${i}:hsl(${h} ${clamp(s, 34, 68)}% ${phone.dataset.theme === 'light' ? 38 : 31}%)`).join(';');
  bd.innerHTML = `<p class="an-u ${say ? 'say' : ''}">${esc(u)}</p><div class="acts" style="${g}"><button class="act main lg deep" data-a="play" aria-pressed="false">${GLYPH}<span>Слушать</span></button><button class="act lg" data-a="more">${icon('Refresh')}<span>Другие</span></button><button class="act sq lg" data-a="save" aria-label="Сохранить плейлист">${icon('Plus')}</button></div><div class="an-list">${an.ids.map(row).join('')}</div>`;
  cascade([$('.an-u', bd), ...$$('.act', bd), ...$$('.trow', bd)], { delay: typed ? 60 : 170, step: 26, by: 14 }); anField.classList.remove('wait'); if (!an.rec) an.rec = remember({ key: an.key, title, mode: an.mode, ids: an.ids });
}
function more() {
  const L = listsOf(an.key).lists; an.i++; an.ids = L[(L.findIndex((l) => l[0] === an.ids[0]) + 1) % L.length]; if (an.rec) an.rec.ids = an.ids; const rows = $$('.trow', anIn); orbSay('Solving', null); vib(10); setTimeout(() => sn.on && !sn.shut && orbSay('Breathing', null), 900);
  const ic = $('[data-a=more] svg', anIn); ic.style.transition = 'transform .6s var(--swift)'; ic.style.transform = `rotate(${an.i * 360}deg)`;
  rows.forEach((r, i) => { const put = () => { r.outerHTML = row(an.ids[i]); }; if (still() || i > 8) return put(); r.animate([{ opacity: 1, transform: 'none' }, { opacity: 0, transform: 'translateY(-10px)' }], { duration: 140, delay: i * 24, easing: 'ease-in', fill: 'forwards' }).onfinish = () => { const at0 = r.parentNode; if (!at0) return; const at = [...at0.children].indexOf(r); put(); at0.children[at].animate([{ opacity: 0, transform: 'translateY(14px)' }, { opacity: 1, transform: 'none' }], { duration: 320, easing: 'cubic-bezier(.22,.9,.3,1)' }); }; });
}
/* ---- back: t goes down; the orb leaves from where it is, the name returns to its tile ---- */
function closeAns() {
  if (!sn.on || sn.shut) return; an.timers.forEach(clearTimeout); $('#anInp').blur(); anField.classList.add('wait'); $('.an-stage', anIn)?.remove();
  sn.keep = sn.t > .999 ? { ...sn.spot, y: Math.max(-SEAT / 2, sn.spot.y) } : mixSpot(workSpot(), seatSpot(), sn.d); sn.shut = true; ansEl.style.pointerEvents = 'none'; if (sn.word) { const w = wordOf(sn.src); w.same = sn.word.same; sn.word = w; }
  orbSay('Breathing', orbTint()); goS.set(0); vib(8); if (still()) leave();
}
function leave() {
  if (!sn.on) return; if (sn.word) sn.word.el.style.opacity = ''; Object.assign(sn, { on: false, shut: false, keep: null, word: null, src: null, t: 0, d: 1 }); goS.alive = false; goS.v = goS.to = 0; ansEl.hidden = true; ansEl.style.pointerEvents = ''; anIn.innerHTML = '';
  stageEl.style.setProperty('--out', 0); stageEl.style.setProperty('--in', 0); pg.style.visibility = ''; W.by = null; place();
}
const anField = $('#anField');
$('#anBack').addEventListener('click', closeAns);
anIn.addEventListener('click', (e) => {
  const a = e.target.closest('[data-a]'), r = e.target.closest('.trow'), ids = $$('.trow', anIn).map((x) => T[+x.dataset.t]), main = $('[data-a=play]', anIn);
  const lab = (on) => { main.setAttribute('aria-pressed', on); $('span:last-child', main).textContent = on ? 'Пауза' : 'Слушать'; };
  if (r) { play(ids, $$('.trow', anIn).indexOf(r)); lab(true); } if (!a) return;
  if (a.dataset.a === 'play') { const on = a.getAttribute('aria-pressed') !== 'true'; if (on && !ids.includes(now.list[now.i])) play(ids, 0); else { now.on = on; miniBtn(); } lab(on); } if (a.dataset.a === 'more') more(); if (a.dataset.a === 'save') toast('Плейлист сохранён', 'Отменить');
});

/* ---- the history keeps answers, not only words: what was found comes back as it was, nothing is computed again ---- */
const HIST = [
  { key: 'sade', mode: 'sound', title: 'Что-то спокойное как Sade', when: 'сегодня, 8:10', ids: R.sade.lists[1] },
  { key: 'repeat', mode: 'ask', title: 'Что было на повторе летом?', when: 'вчера, 21:40', ids: R.repeat.lists[1] },
  { key: 'guitar', mode: 'quick', title: 'Гитары, и погромче', when: 'вчера, 18:05', ids: R.guitar.lists[1] },
  { key: 'evening', mode: 'list', title: 'Плейлист на вечер, 12 песен', when: '28 декабря', ids: R.evening.lists[1] },
];
function remember(r) { r.when = 'только что'; const i = HIST.findIndex((x) => x.title === r.title); if (i >= 0) HIST.splice(i, 1); HIST.unshift(r); HIST.length = Math.min(HIST.length, 30); return r; }
function openHist(src) {
  const kind = { ask: 'вопрос', list: 'плейлист' }, line = (h, i) => { const c = [...new Set(h.ids.map((x) => T[x][3]).filter(Boolean))].slice(0, 3); return `<button class="hrow" data-h="${i}"><span class="hc">${c.map((x) => `<img src="${CV(x)}" alt="">`).join('')}</span><span class="x"><b>${esc(h.title)}</b><small>${h.when}${kind[h.mode] ? `, ${kind[h.mode]}` : ''}</small></span></button>`; };
  openMorph(src, `<div class="hhead"><h3>Недавнее</h3><p>Ответы сохранены, открываются сразу.</p></div>${HIST.slice(0, 5).map(line).join('')}`, { width: Math.min(340, M.W - 32), onOpen: (r) => r.onclick = (e) => { const b = e.target.closest('.hrow'); if (!b) return; const h = HIST[+b.dataset.h]; closeMorph(); if (sn.on) return; openAns({ key: h.key, title: h.title, rec: h }); } });
}

/* ---- a typed request: the mock knows a few words; the app will read the whole sentence ---- */
const KNOW = [[/sade|шаде/i, 'sade'], [/nothing but|thieves/i, 'nbt'], [/pepper/i, 'rhcp'], [/weeknd|уикенд/i, 'rare'], [/повтор/i, 'repeat'], [/июл/i, 'july'], [/ни разу|новое/i, 'never'], [/забыт|давно/i, 'forgot'], [/гитар|рок/i, 'guitar'], [/без слов|инструмент/i, 'instr'], [/франц/i, 'french'], [/восьмидес|80/i, 'eight'], [/нулев/i, 'zeros'], [/солн|лет[оун]/i, 'sun'], [/танц|пятниц|вечерин/i, 'friday'], [/ноч/i, 'night'], [/снег|зим/i, 'snow'], [/работ/i, 'work'], [/утр|бодр/i, 'morning'], [/вечер/i, 'evening'], [/спокой|тих|релакс/i, 'calm']];
function ask(text, src) {
  const hit = KNOW.find(([re]) => re.test(text)), m = /\?\s*$/.test(text) ? 'ask' : /плейлист|собери/i.test(text) ? 'list' : src === anField ? 'list' : mode === 'list' ? 'list' : 'sound'; inp.blur(); inp.value = ''; hasText(field);
  openAns({ key: hit ? hit[1] : 'calm', title: text[0].toUpperCase() + text.slice(1), src, mode: m }); if (!hit) toast('Макет знает не все слова, показываю спокойное'); setTimeout(() => typing(false), still() ? 0 : 420);
}
anField.addEventListener('submit', (e) => { e.preventDefault(); const i = $('#anInp'), v = i.value.trim(); if (!v) return; i.blur(); i.value = ''; hasText(anField); ask(v, anField); });
$('#anInp').addEventListener('input', () => hasText(anField));
scIn.addEventListener('click', (e) => { const b = e.target.closest('[data-req]'); if (b && (!sn.on || sn.shut)) request(b.dataset.req, nameOf(b.dataset.req), b); });
addEventListener('keydown', (e) => { if (e.key !== 'Escape') return; if (!$('#game').hidden) closeGame(); else if (sn.on) closeAns(); else { inp.blur(); typing(false); } });
