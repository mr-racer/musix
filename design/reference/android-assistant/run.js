/* run.js — the days in a row as the meter of an equaliser: a column is a day, a lit bar is a right answer, so ten bars are a clean
   game. The line under the days joins the ones played in a row; where it breaks, the run broke. */
const WEEK = [['Чт', 6], ['Пт', null], ['Сб', 8], ['Вс', 9], ['Пн', 7], ['Вт', 9], ['Ср', null]];
const BEST = 9, runDays = () => { let n = 0; for (let i = WEEK.length - 2; i >= 0 && WEEK[i][1] != null; i--) n++; return n + (gm.done ? 1 : 0); };
function meter(big = false, today = okN()) {
  const last = WEEK.length - 1; let from = last; while (from > 0 && WEEK[from - 1][1] != null) from--;
  const say = WEEK.map(([d, v], i) => `${d}: ${i === last ? gm.done ? `${okN()} из 10` : 'ещё не сыграно' : v == null ? 'пропущен' : `${v} из 10`}`).join(', ');
  return `<div class="eq ${big ? 'big' : ''}" role="img" aria-label="${say}">${WEEK.map(([d, v], i) => { const now = i === last, n = now ? today : v || 0, miss = !now && v == null; return `<span class="${now ? 'now' : i >= from ? 'in' : 'was'} ${miss ? 'miss' : ''}"><em>${now ? gm.done && today ? today : '' : v ?? ''}</em><i>${Array.from({ length: 10 }, (_, j) => `<b class="${j < n ? 'f' : ''}"></b>`).reverse().join('')}</i><small>${d}</small></span>`; }).join('')}<u style="--a:${from};--b:${last - from}"><s style="transform:scaleX(${gm.done ? 1 : (last - from) / (last - from + 1)})"></s></u></div>`;
}
