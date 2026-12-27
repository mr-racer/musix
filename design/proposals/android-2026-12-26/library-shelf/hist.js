// hist.js — «История»: days, sittings (30 quiet minutes part them), the last five songs of each and the rest under a tap.
const HS = { day: null, n: 0 };
const len = (ms) => { const m = Math.max(1, Math.round(ms / 6e4)), h = Math.floor(m / 60); return h ? `${h} ч${m % 60 ? ` ${m % 60} мин` : ''}` : `${m} мин`; };
const songsN = (n) => `${n} ${plural(n, 'песня', 'песни', 'песен')}`;
/* a song played again in the same sitting is one row with its count */
const uniq = (tr) => { const m = new Map(); tr.forEach((t) => { const x = m.get(t.id); if (x) x.x++; else m.set(t.id, { ...t, x: 1 }); }); return [...m.values()]; };
NEW.history.forEach((h) => { h.u = uniq(h.tr); });
const DAYS = (() => { const m = new Map(); NEW.history.forEach((h, i) => { const k = dayKey(h.from); if (!m.has(k)) m.set(k, { k, name: dayName(k), ms: 0, n: 0, list: [] }); const d = m.get(k); d.ms += h.ms; d.n += h.tr.length; d.list.push(i); }); return [...m.values()]; })();
DAYS.forEach((d) => { d.wd = new Date(d.k + 'T12:00').toLocaleDateString('ru-RU', { weekday: 'long' }); d.img = NEW.history[d.list[0]].u.find((t) => t.img)?.img; });
const TOP5 = 5;
const histRow = (t) => `<button class="hr" data-t="${t.id}"><span class="a">${t.img ? `<img src="${CV(t.img)}" alt="" loading="lazy">` : ''}</span><span><b>${esc(t.t)}</b><small>${esc(t.ar)}</small></span>${t.x > 1 ? `<i>×${t.x}</i>` : ''}</button>`;
function histHTML() {
  return DAYS.map((d) => `<section class="day" data-day="${d.k}"><header><h2>${d.name}</h2><p>${d.wd}, ${songsN(d.n)}</p></header>` + d.list.map((i) => {
    const h = NEW.history[i], u = h.u, cut = u.length > TOP5 + 1 ? TOP5 : u.length, rest = u.slice(cut), im = rest.filter((t) => t.img).slice(0, 3);
    return `<div class="sit" data-i="${i}"><div class="sit-h"><div><b>${hm(h.from)} – ${hm(h.to)}</b><small>${h.src ? h.src + ', ' : ''}${songsN(h.tr.length)}</small></div><button class="rb" data-again aria-label="Включить этот заход снова">${PLAY}</button></div>`
      + u.slice(0, cut).map(histRow).join('')
      + (rest.length ? `<div class="sit-rest"><div></div></div><button class="more" data-more aria-expanded="false"><span class="f">${im.map((t) => `<img src="${CV(t.img)}" alt="" loading="lazy">`).join('')}</span><span>Ещё ${songsN(rest.length)}</span>${icon('ChevronDown')}</button>` : '') + '</div>';
  }).join('') + '</section>').join('');
}
$('#stage').insertBefore(node(`<section class="page sub" id="pgHist" aria-label="История" hidden><i class="hs-glow"></i><i class="hs-glow"></i><div class="scroller" id="hsScroll"><div class="sc-in" id="hsIn"></div></div><i class="hs-veil"></i><button class="rb lg hs-back" aria-label="Назад">${icon('ChevronLeft')}</button><h1 class="hs-name">История</h1><button class="hs-cap lg deep" aria-haspopup="menu"><b></b><small></small>${icon('ChevronDown')}</button></section>`), $('#toasts'));
const hsEl = $('#hsScroll'), hsPg = $('#pgHist'), hsDs = dragScroll(hsEl);
$('.hs-back').onclick = goBack;
/* the day under the capsule: its name rolls in the direction of the scroll, its light comes from its last cover */
function histMark(snap) {
  const st = hsEl.scrollTop, secs = $$('.day', hsEl); let gi = 0;
  secs.forEach((s, i) => { if (s.offsetTop <= st + 64) gi = i; });
  hsPg.classList.toggle('far', st > 40);
  secs.forEach((s) => { const y = s.offsetTop - st; if (y > -80 && y < 140) s.firstElementChild.firstElementChild.style.opacity = clamp((y - 70) / 30).toFixed(2); });   // the big name hands over to the capsule
  if (HS.day === gi && !snap) return;
  const up = HS.day == null || gi > HS.day, d = DAYS[gi], b = $('.hs-cap b'), s = $('.hs-cap small'); HS.day = gi;
  b.textContent = d.name; s.textContent = len(d.ms);
  if (!snap && !still()) [b, s].forEach((q) => q.animate([{ opacity: 0, transform: `translateY(${up ? 12 : -12}px)` }, { opacity: 1, transform: 'none' }], { duration: 300, easing: 'cubic-bezier(.22,.9,.3,1)' }));
  histTint();
}
function histTint(force) {
  const d = DAYS[HS.day || 0], c = tint(d.img); if (HS.c === c && !force) return; HS.c = c;
  const [a, b] = $$('.hs-glow'), on = HS.n++ % 2 ? a : b, off = on === a ? b : a;
  on.style.background = `radial-gradient(110% 62% at 24% 12%,color-mix(in oklab,${c} 30%,transparent),transparent 74%)`; on.classList.add('on'); off.classList.remove('on');
}
hsEl.addEventListener('scroll', () => histMark(), { passive: true });
$('.hs-cap').onclick = (e) => openMorph(e.currentTarget, '<div class="gm">' + DAYS.map((d, i) => `<button class="mm-opt" role="menuitemradio" data-d="${i}" aria-checked="${i === HS.day}"><span class="t"><b>${d.name}</b><small>${d.wd}</small></span><span class="n">${len(d.ms)}</span></button>`).join('') + '</div>', {
  glass: 'deep', width: 268, place: (b) => ({ x: b.x, y: b.y }),
  onOpen: (root) => { $('[aria-checked=true]', root)?.scrollIntoView({ block: 'nearest' }); root.addEventListener('click', (ev) => { const o = ev.target.closest('[data-d]'); if (!o) return; closeMorph(); vib('Group'); histGo(+o.dataset.d); }); },
});
function histGo(i) {
  const to = clamp(i ? $$('.day', hsEl)[i].offsetTop - 100 : 0, 0, hsEl.scrollHeight - hsEl.clientHeight), land = i ? to + 46 : 0;
  if (Math.abs(land - hsEl.scrollTop) < hsEl.clientHeight * 2 || still()) { hsDs.to(land); return; }
  const inn = $('#hsIn');
  inn.animate([{ opacity: 1 }, { opacity: 0 }], { duration: 110, easing: 'ease-in', fill: 'forwards' }).onfinish = (a) => { hsEl.scrollTop = land; histMark(); a.target.cancel(); inn.animate([{ opacity: 0, transform: 'translateY(16px)' }, { opacity: 1, transform: 'none' }], { duration: 320, easing: 'cubic-bezier(.22,.9,.3,1)' }); };
}
$('#hsIn').addEventListener('click', (e) => {
  const sit = e.target.closest('.sit'); if (!sit) return;
  const h = NEW.history[+sit.dataset.i], more = e.target.closest('[data-more]'), again = e.target.closest('[data-again]'), t = e.target.closest('[data-t]');
  if (more) {
    const r = $('.sit-rest', sit), box1 = r.firstElementChild, on = more.getAttribute('aria-expanded') !== 'true', rest = h.u.slice(TOP5);
    if (on && !box1.childElementCount) { box1.innerHTML = rest.map(histRow).join(''); r.offsetHeight; }
    r.classList.toggle('open', on); more.setAttribute('aria-expanded', on); more.children[1].textContent = on ? 'Свернуть' : `Ещё ${songsN(rest.length)}`;
    if (on && !still()) [...box1.children].slice(0, 9).forEach((c, i) => c.animate([{ opacity: 0, transform: 'translateY(12px)' }, { opacity: 1, transform: 'none' }], { duration: 360, delay: 60 + i * 24, easing: 'cubic-bezier(.22,.9,.3,1)', fill: 'backwards' }));
    if (!on) { const y = sit.offsetTop + sit.parentElement.offsetTop * (sit.offsetParent === sit.parentElement); if (hsEl.scrollTop > y - 100) hsDs.to(Math.max(0, y - 100)); }
    return;
  }
  const x = again ? h.u[h.u.length - 1] : t && h.u.find((y) => y.id === t.dataset.t); if (!x) return;
  vib('Press'); setPlaying(x, CV(x.img)); playGlyph(); $$('.hr.now').forEach((q) => q.classList.remove('now')); (t || $(`[data-t="${x.id}"]`, sit))?.classList.add('now');
  if (again) toast('Играет тот же заход, с первой песни');
});
function openHist() {
  if (!hsPg.dataset.ready) { hsPg.dataset.ready = 1; $('#hsIn').innerHTML = histHTML(); }
  hsPg.hidden = false; hsEl.scrollTop = 0; HS.day = null; histMark(true);
  pageFocus(lib, hsPg, { keep: true }); cascade($$('.sit', hsPg).slice(0, 4), { delay: 90, by: 28 });
  pushPage(hsPg, () => pageFocus(hsPg, lib, { back: true }));
}
