// haptics.js — the library's own vibration patterns (the owner, 2026-11-26: the stock cues are «скучноватые и
// не сильно различаются»). Each is a VibrationEffect.Composition of Android primitives (API 30+, LOW_TICK / THUD
// on 31+), with a waveform fallback for phones without primitives and a HapticCue below that. In Compose they go
// into core/designsystem/gesture as HapticPattern next to HapticCue: the same gate (45 / 120 ms), only from a finger.
// Here the browser can only buzz on and off (navigator.vibrate on Android Chrome): `web` approximates the rhythm,
// not the texture; the chip at the top names the pattern.
const VIBES = {
  Notch:   { name: 'Щелчок шага', where: 'щипок прошёл середину между 2 и 3 колонками', comp: [['TICK', 0.45, 0]], web: [5], fall: 'Tick' },
  Detent:  { name: 'Встал на место', where: 'сетка села на новый шаг после щипка', comp: [['LOW_TICK', 0.7, 0], ['CLICK', 0.85, 26]], web: [6, 26, 12], fall: 'Confirm' },
  Crinkle: { name: 'Шорох плёнки', where: 'снятие плёнки: неровные тики идут за клапаном, в конце — спад', comp: [['TICK', 0.25, 0], ['TICK', 0.42, 38], ['TICK', 0.3, 22], ['TICK', 0.55, 46], ['TICK', 0.34, 30], ['TICK', 0.5, 54], ['QUICK_FALL', 0.4, 40]], web: [4, 38, 6, 22, 5, 46, 8, 30, 5, 54, 7, 40, 14], fall: 'Drop' },
  Slap:    { name: 'Наклейка шлёп', where: 'вернулся, не включив: плёнка натягивается, наклейка шлёпается', comp: [['SLOW_RISE', 0.22, 0], ['THUD', 0.6, 300]], web: [3, 60, 3, 60, 3, 170, 18], fall: 'Drop' },
  Pull:    { name: 'Натяжение', where: 'потянуть вниз: порог поиска — нарастание и щелчок', comp: [['QUICK_RISE', 0.55, 0], ['CLICK', 1.0, 10]], web: [10, 16, 12], fall: 'Threshold' },
  Scrub:   { name: 'Деление', where: 'палец по календарю и часам — тик на каждую клетку', comp: [['TICK', 0.3, 0]], web: [3], fall: 'Tick' },
  Peak:    { name: 'Пик', where: 'палец дошёл до самого высокого столбика — удар и эхо', comp: [['CLICK', 0.75, 0], ['TICK', 0.3, 34]], web: [10, 34, 4], fall: 'Confirm' },
  Group:   { name: 'Граница группы', where: 'ползунок перешёл в соседнюю группу', comp: [['TICK', 0.55, 0]], web: [5], fall: 'Tick' },
  Edge:    { name: 'Край', where: 'ползунок упёрся в первую или последнюю группу', comp: [['THUD', 0.7, 0]], web: [16], fall: 'Reject' },
  Turn:    { name: 'Карта легла', where: 'стопка любимых перелистнулась', comp: [['QUICK_FALL', 0.5, 0], ['TICK', 0.4, 60]], web: [8, 60, 5], fall: 'Tick' },
  Create:  { name: 'Та-дам', where: 'плейлист создан', comp: [['CLICK', 0.6, 0], ['CLICK', 1.0, 70]], web: [8, 70, 14], fall: 'Confirm' },
  Press:   { name: 'Нажатие', where: '«Слушать» и другие действия, которые срабатывают сразу', comp: [['CLICK', 0.7, 0]], web: [8], fall: 'Press' },
  Page:    { name: 'Перелистнул', where: 'вкладка сменилась свайпом или касанием — мягкий спад и тик, когда страница легла', comp: [['QUICK_FALL', 0.35, 0], ['TICK', 0.3, 34]], web: [6, 34, 4], fall: 'Tick' },
};
const hapChip = $('#hchip');
let hapT = {}, hapTimer = 0;
/** only from a finger: the caller is a gesture handler, never a state change */
function vib(key) {
  const v = VIBES[key];
  if (!v) return;
  const now = performance.now(), gap = v.comp.length === 1 && v.comp[0][0] === 'TICK' ? 45 : 120;
  if (now - (hapT[key] || 0) < gap) return;
  hapT[key] = now;
  try { navigator.vibrate && navigator.vibrate(v.web); } catch (e) { /* not available */ }
  if (!$('#rvHaptic')?.checked) return;
  hapChip.lastElementChild.textContent = `${key} · ${v.name}`;
  hapChip.classList.add('show');
  clearTimeout(hapTimer);
  hapTimer = setTimeout(() => hapChip.classList.remove('show'), 800);
}
