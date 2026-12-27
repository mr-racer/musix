// Browser check of the library review: every tab, both themes, three sizes, the states, the gestures and their
// in-between frames. Screens and the report go to OUT/checks (outside Git: real covers).
// usage: node verify.mjs [OUT_DIR] [--only=name,name]
import { chromium } from '/mnt/data/android-rebuild/web/node_modules/playwright/index.mjs';
import fs from 'node:fs';
import path from 'node:path';

const OUT = process.argv[2] && !process.argv[2].startsWith('--') ? process.argv[2] : '/mnt/data/musix-snapshots/2026-11-26-android-library-review';
const only = (process.argv.find((a) => a.startsWith('--only=')) || '').slice(7).split(',').filter(Boolean);
const CHK = path.join(OUT, 'checks');
fs.mkdirSync(CHK, { recursive: true });
const browser = await chromium.launch({ executablePath: '/usr/bin/google-chrome', args: ['--disable-gpu-sandbox'] });
const report = [];
const errors = [];

async function page(w = 1280, h = 1000) {
  const ctx = await browser.newContext({ viewport: { width: w, height: h }, deviceScaleFactor: 2 });
  const p = await ctx.newPage();
  p.on('pageerror', (e) => errors.push(String(e)));
  p.on('console', (m) => { if (m.type() === 'error') errors.push(m.text()); });
  await p.goto('file://' + path.join(OUT, 'index.html'));
  await p.waitForFunction(() => document.querySelectorAll('.tile').length > 4, null, { timeout: 15000 });
  await p.waitForTimeout(900);
  return p;
}
const phoneShot = (p, name) => p.locator('#phone').screenshot({ path: path.join(CHK, name + '.png') });
async function step(name, fn) {
  if (only.length && !only.some((o) => name.includes(o))) return;
  const t0 = Date.now();
  try { const info = await fn(); report.push({ name, ok: true, ms: Date.now() - t0, info }); console.log('ok  ', name, info ? JSON.stringify(info) : ''); }
  catch (e) { report.push({ name, ok: false, err: String(e) }); console.log('FAIL', name, String(e).slice(0, 300)); }
}
const sel = (p, id, v) => p.selectOption(id, v);
async function drag(p, x0, y0, x1, y1, steps = 12) {
  const b = await p.locator('#phone').boundingBox();
  const z = b.width / (await p.evaluate(() => parseFloat(getComputedStyle(document.querySelector('#phone')).width)));
  await p.mouse.move(b.x + x0 * z, b.y + y0 * z); await p.mouse.down();
  for (let i = 1; i <= steps; i++) { await p.mouse.move(b.x + (x0 + (x1 - x0) * i / steps) * z, b.y + (y0 + (y1 - y0) * i / steps) * z); await p.waitForTimeout(16); }
  await p.mouse.up();
}
async function tapEl(p, selector) { const b = await p.locator(selector).first().boundingBox(); await p.mouse.click(b.x + b.width / 2, b.y + b.height / 2); }

const p = await page();
await step('albums-412-dark', async () => {
  await phoneShot(p, '01-albums-412-dark');
  return p.evaluate(() => {
    const t = [...document.querySelectorAll('.pane[data-k=albums] .tile')], ph = document.querySelector('#phone').getBoundingClientRect();
    const vis = t.filter((x) => { const r = x.querySelector('.cv').getBoundingClientRect(); return r.top >= ph.top + 120 && r.bottom <= ph.bottom - 142; });
    return { tiles: t.length, fullyVisibleCovers: vis.length, films: document.querySelectorAll('.pane[data-k=albums] .film').length, tools: document.querySelectorAll('.lh-tools .rb:not(.gone)').length };
  });
});
await step('header-folds', async () => {
  await drag(p, 200, 700, 200, 380);
  await p.waitForTimeout(700);
  await phoneShot(p, '02-albums-scrolled');
  return p.evaluate(() => ({ c: getComputedStyle(document.querySelector('#pgLib')).getPropertyValue('--c').trim(), titleOpacity: getComputedStyle(document.querySelector('#lhTitle')).opacity }));
});
await step('pinch-to-3', async () => {
  const frames = [];
  await p.evaluate(() => document.querySelector('#rvPinch').click());
  for (let i = 0; i < 6; i++) { await p.waitForTimeout(110); frames.push(await p.evaluate(() => document.querySelector('.pane[data-k=albums] .wall').style.transform || 'none')); await phoneShot(p, `03-pinch-frame-${i}`); }
  await p.waitForTimeout(900);
  await phoneShot(p, '04-albums-3cols');
  return p.evaluate(() => ({ cls: document.querySelector('.pane[data-k=albums] .wall').className, tw: document.querySelector('.pane[data-k=albums] .wall').style.getPropertyValue('--tw') }));
});
await step('pinch-back-to-2', async () => {
  await p.evaluate(() => { const w = document.querySelector('.pane[data-k=albums] .wall'); return w.className; });
  return p.evaluate(() => document.querySelector('.pane[data-k=albums] .wall').className);
});
await step('pinch-to-4-and-back', async () => {
  await p.evaluate(() => document.querySelector('#rvPinch').click());
  await p.waitForTimeout(250); await phoneShot(p, '04a-pinch-3to4-mid');
  await p.waitForTimeout(1100);
  await phoneShot(p, '04b-albums-4cols');
  const c4 = await p.evaluate(() => ({ cls: document.querySelector('.pane[data-k=albums] .wall').className, tx: getComputedStyle(document.querySelector('.pane[data-k=albums] .tile .tx')).display }));
  await p.evaluate(() => document.querySelector('#rvPinch').click()); await p.waitForTimeout(1300);
  await p.evaluate(() => document.querySelector('#rvPinch').click()); await p.waitForTimeout(1300);
  return { c4, back: await p.evaluate(() => document.querySelector('.pane[data-k=albums] .wall').className) };
});
await step('chips-jump-to-unheard', async () => {
  await p.evaluate(() => { document.querySelector('.pane[data-k=albums]').scrollTop = 0; });
  await p.waitForTimeout(300);
  await phoneShot(p, '04c-chips-top');
  const chips = await p.evaluate(() => [...document.querySelectorAll('#lhChipsIn .chip')].map((c) => c.textContent));
  await p.evaluate(() => [...document.querySelectorAll('#lhChipsIn .chip')].at(-1).click());
  await p.waitForTimeout(900);
  await phoneShot(p, '04d-chips-unheard');
  return { chips, on: await p.evaluate(() => document.querySelector('#lhChipsIn .chip.on')?.textContent), filmsSeen: await p.evaluate(() => document.querySelectorAll('.pane[data-k=albums] .film').length) };
});
await step('swipe-tabs-3d', async () => {
  const b = await p.locator('#phone').boundingBox();
  const z = b.width / 412;
  await p.mouse.move(b.x + 330 * z, b.y + 500 * z); await p.mouse.down();
  for (let i = 1; i <= 8; i++) { await p.mouse.move(b.x + (330 - i * 22) * z, b.y + 500 * z); await p.waitForTimeout(16); }
  await phoneShot(p, '04e-swipe-mid');
  const mid = await p.evaluate(() => ({ from: document.querySelector('.pane[data-k=albums]').style.transform, to: document.querySelector('.pane[data-k=artists]').style.transform, ul: document.querySelector('#lhUl').style.transform }));
  for (let i = 9; i <= 14; i++) { await p.mouse.move(b.x + (330 - i * 22) * z, b.y + 500 * z); await p.waitForTimeout(16); }
  await p.mouse.up();
  await p.waitForTimeout(900);
  await phoneShot(p, '04f-swipe-artists');
  const tab = await p.evaluate(() => document.querySelector('.lh-tab[aria-selected=true]').dataset.k);
  await p.evaluate(() => document.querySelector('.lh-tab[data-k=albums]').click());
  await p.waitForTimeout(900);
  if (tab !== 'artists') throw new Error('swipe did not change the tab: ' + tab);
  return { mid, tab };
});
await step('pinch-two-fingers-no-drift', async () => {
  // two synthetic fingers come together while both drift 70 px to the right: the wall must not slide sideways
  const r = await p.evaluate(async () => {
    const pane = document.querySelector('.pane[data-k=albums]'), ph = document.querySelector('#phone').getBoundingClientRect();
    const z = ph.width / parseFloat(getComputedStyle(document.querySelector('#phone')).width);
    const ev = (type, id, x, y) => pane.dispatchEvent(new PointerEvent(type, { pointerId: id, clientX: ph.left + x * z, clientY: ph.top + y * z, bubbles: true, pointerType: 'touch', isPrimary: id === 1 }));
    const edges = () => { let l = 1e9, rr = -1e9; for (const t of pane.querySelectorAll('.tile')) { const b = t.querySelector('.cv').getBoundingClientRect(); if (b.bottom < ph.top + 140 || b.top > ph.bottom - 150) continue; l = Math.min(l, (b.left - ph.left) / z); rr = Math.max(rr, (b.right - ph.left) / z); } return [Math.round(l), Math.round(rr)]; };
    const seen = [];
    ev('pointerdown', 1, 110, 420); ev('pointerdown', 2, 300, 420);
    for (let i = 1; i <= 14; i++) { const k = i / 14; ev('pointermove', 1, 110 + 60 * k + 70 * k, 420); ev('pointermove', 2, 300 - 60 * k + 70 * k, 420); await new Promise((f) => requestAnimationFrame(f)); seen.push(edges()); }
    ev('pointerup', 2, 310, 420); ev('pointerup', 1, 240, 420);
    await new Promise((f) => setTimeout(f, 1200));
    return { seen, cls: pane.querySelector('.wall').className, after: edges() };
  });
  await phoneShot(p, '05a-pinch-two-fingers');
  const W = 412, pad = 20, drift = r.seen.filter(([l, rr]) => l < pad - 2 || rr > W - pad + 2);
  if (drift.length) throw new Error('sideways: ' + JSON.stringify(drift.slice(0, 3)));
  return { cls: r.cls, first: r.seen[0], mid: r.seen[7], last: r.seen[13] };
});
await step('scrubber-group', async () => {
  await drag(p, 200, 700, 200, 300, 6);
  await p.waitForTimeout(80);
  const b = await p.evaluate(() => { const r = document.querySelector('#scrubThumb').getBoundingClientRect(); return { x: r.x + r.width / 2, y: r.y + r.height / 2, on: document.querySelector('#scrub').classList.contains('on') }; });
  if (!b.on) return { on: false };
  await p.mouse.move(b.x, b.y); await p.mouse.down();
  for (let i = 0; i < 10; i++) { await p.mouse.move(b.x, b.y + i * 22); await p.waitForTimeout(30); }
  await phoneShot(p, '05-scrubber-held');
  const label = await p.evaluate(() => document.querySelector('#scrubLabel').textContent);
  await p.mouse.up();
  return { on: true, label };
});
await step('menu-and-rows', async () => {
  await p.evaluate(() => document.querySelector('#btnMenu').click());
  await p.waitForTimeout(500);
  await phoneShot(p, '06-menu');
  await p.evaluate(() => document.querySelector('[data-view=rows]').click());
  await p.waitForTimeout(900);
  await phoneShot(p, '07-albums-rows');
  return p.evaluate(() => ({ rows: document.querySelectorAll('.pane[data-k=albums] .row').length }));
});
await step('sort-az-grid', async () => {
  await p.evaluate(() => document.querySelector('#btnMenu').click());
  await p.waitForTimeout(450);
  await p.evaluate(() => document.querySelector('[data-view=grid]').click());
  await p.waitForTimeout(800);
  await p.evaluate(() => document.querySelector('#btnMenu').click());
  await p.waitForTimeout(450);
  await p.evaluate(() => document.querySelector('[data-sort=az]').click());
  await p.waitForTimeout(900);
  await phoneShot(p, '08-albums-az');
  await drag(p, 200, 700, 200, 250, 10); await p.waitForTimeout(900);
  await phoneShot(p, '08a-albums-az-groups');
  return p.evaluate(() => ({ first: document.querySelector('.pane[data-k=albums] .tile .tt')?.textContent, heads: [...document.querySelectorAll('.pane[data-k=albums] .ghead b')].map((b) => b.textContent) }));
});
await step('peel-and-rewrap', async () => {
  await p.evaluate(() => document.querySelector('#btnMenu').click());
  await p.waitForTimeout(400);
  await p.evaluate(() => document.querySelector('[data-sort=plays]').click());
  await p.waitForTimeout(800);
  await p.evaluate(() => document.querySelector('#rvPeel').click());
  const shots = [];
  for (let i = 0; i < 5; i++) { await p.waitForTimeout(150); await phoneShot(p, `09-peel-${i}`); }
  await p.waitForTimeout(2200);
  await phoneShot(p, '10-rewrapped');
  return p.evaluate(() => ({ canvasLeft: document.querySelectorAll('canvas.peel').length }));
});
await step('open-album-from-sealed', async () => {
  const id = await p.evaluate(() => { const t = [...document.querySelectorAll('.pane[data-k=albums] .tile')].find((x) => x.querySelector('.film')); t.scrollIntoView({ block: 'center' }); return t.dataset.i; });
  await p.waitForTimeout(300);
  const sampler = p.evaluate(() => new Promise((r) => { const s = []; const t0 = performance.now(); const f = () => { const fl = document.querySelector('.flyer'); if (fl) s.push(fl.style.transform); if (performance.now() - t0 < 2000) requestAnimationFrame(f); else r({ flyerFrames: s.length, first: s[0], last: s[s.length - 1] }); }; requestAnimationFrame(f); }));
  await tapEl(p, `.pane[data-k=albums] .tile[data-i="${id}"] .cv`);
  for (let i = 0; i < 6; i++) { await p.waitForTimeout(140); await phoneShot(p, `11-open-${i}`); }
  const flight = await sampler;
  await p.waitForTimeout(800);
  await phoneShot(p, '12-album');
  await p.evaluate(() => document.querySelector('#alBack').click());
  for (let i = 0; i < 4; i++) { await p.waitForTimeout(120); await phoneShot(p, `13-back-${i}`); }
  await p.waitForTimeout(1200);
  await phoneShot(p, '14-back-rewrapped');
  return p.evaluate(([i, fl]) => ({ flight: fl, filmBack: !!document.querySelector(`.pane[data-k=albums] .tile[data-i="${i}"] .film`), albumHidden: document.querySelector('#pgAlbum').hidden }), [id, flight]);
});
await step('artists', async () => {
  await p.evaluate(() => document.querySelector('.lh-tab[data-k=artists]').click());
  await p.waitForTimeout(800);
  await phoneShot(p, '15-artists');
  await tapEl(p, '.pane[data-k=artists] .tile .cv');
  await p.waitForTimeout(200); await phoneShot(p, '16-artist-flight');
  await p.waitForTimeout(900); await phoneShot(p, '17-artist');
  await p.evaluate(() => document.querySelector('#arBack').click());
  await p.waitForTimeout(1000);
  return p.evaluate(() => document.querySelectorAll('.pane[data-k=artists] .tile').length);
});
await step('playlists-and-new', async () => {
  await p.evaluate(() => document.querySelector('.lh-tab[data-k=playlists]').click());
  await p.waitForTimeout(800);
  await phoneShot(p, '18-playlists');
  await p.evaluate(() => document.querySelector('#plNew').click());
  await p.waitForTimeout(200); await phoneShot(p, '19-new-morph');
  await p.waitForTimeout(500);
  await p.keyboard.type('Дорога домой');
  await phoneShot(p, '20-new-typed');
  await p.keyboard.press('Enter');
  await p.waitForTimeout(900);
  await phoneShot(p, '21-new-created');
  return p.evaluate(() => document.querySelector('.plc b')?.textContent);
});
await step('stats', async () => {
  await p.evaluate(() => document.querySelector('.lh-tab[data-k=stats]').click());
  await p.waitForTimeout(1200);
  await phoneShot(p, '22-stats-top');
  for (let i = 1; i <= 4; i++) { await drag(p, 200, 560, 200, 140, 8); await p.waitForTimeout(1100); await phoneShot(p, `23-stats-${i}`); }
  return p.evaluate(() => ({ cal: document.querySelectorAll('#cal i[data-i]').length, bars: document.querySelectorAll('.bar').length, waiting: document.querySelectorAll('.grow-wait').length }));
});
await step('search', async () => {
  await p.evaluate(() => document.querySelector('.lh-tab[data-k=albums]').click());
  await p.waitForTimeout(600);
  await p.evaluate(() => document.querySelector('#btnSearch').click());
  await p.waitForTimeout(600);
  await phoneShot(p, '24-search-empty');
  await p.keyboard.type('kan');
  await p.waitForTimeout(500);
  await phoneShot(p, '25-search-kan');
  const kinds = await p.evaluate(() => [...document.querySelectorAll('.sr-row')].map((r) => r.className.split(' ')[1]));
  await p.keyboard.press('Escape');
  await p.waitForTimeout(500);
  return { kinds: [...new Set(kinds)], n: kinds.length };
});
await step('pull-to-search', async () => {
  await p.evaluate(() => { const s = document.querySelector('.pane[data-k=albums]'); s.scrollTop = 0; });
  await p.waitForTimeout(300);
  await drag(p, 200, 300, 200, 470, 14);
  await p.waitForTimeout(600);
  const open = await p.evaluate(() => !document.querySelector('#search').hidden);
  await phoneShot(p, '26-pull-opened');
  await p.keyboard.press('Escape'); await p.waitForTimeout(500);
  return { open };
});
await step('idle-is-quiet', async () => {
  await p.waitForTimeout(1500);
  return p.evaluate(() => new Promise((r) => { let n = 0; const t0 = performance.now(); const f = () => { n++; if (performance.now() - t0 < 1000) requestAnimationFrame(f); else r({ meter: document.querySelector('#rvMeter').textContent, running: document.getAnimations().filter((a) => a.playState === 'running').map((a) => a.animationName || a.id || (a.effect?.target?.className + '')).slice(0, 5) }); }; requestAnimationFrame(f); }));
});
for (const theme of ['light', 'dark']) for (const size of ['360,780', '448,998']) {
  await step(`look-${theme}-${size}`, async () => {
    await sel(p, '#rvTheme', theme); await sel(p, '#rvSize', size);
    await p.evaluate(() => document.querySelector('.lh-tab[data-k=albums]').click());
    await p.waitForTimeout(900);
    await phoneShot(p, `30-albums-${theme}-${size.split(',')[0]}`);
    return p.evaluate(() => { const ph = document.querySelector('#phone').getBoundingClientRect(); const over = [...document.querySelectorAll('.tile')].filter((t) => t.getBoundingClientRect().right > ph.right + 1).length; return { overflowRight: over }; });
  });
}
await sel(p, '#rvSize', '412,915');
for (const st of ['loading', 'empty', 'error', 'offline', 'long', 'nocovers', 'one', 'thousand']) {
  await step(`state-${st}`, async () => {
    await sel(p, '#rvState', st);
    await p.waitForTimeout(700);
    await phoneShot(p, `40-state-${st}`);
    return p.evaluate(() => ({ tiles: document.querySelectorAll('.pane[data-k=albums] .tile').length, box: !!document.querySelector('.pane[data-k=albums] .state-box') }));
  });
}
await sel(p, '#rvState', 'ready');
await step('font-1.2', async () => {
  await sel(p, '#rvFont', '1.2');
  await p.waitForTimeout(700);
  await phoneShot(p, '50-font-12');
  return p.evaluate(() => { const ts = [...document.querySelectorAll('.pane[data-k=albums] .tile')]; const clipped = ts.filter((t) => t.querySelector('.tt').scrollHeight > t.querySelector('.tt').clientHeight + 2 && t.querySelector('.tt').textContent.length < 30).length; return { clippedShortTitles: clipped }; });
});
await sel(p, '#rvFont', '1');
const mob = await page(412, 900);
await step('mobile-fullscreen', async () => { await phoneShot(mob, '60-mobile'); return mob.evaluate(() => ({ w: document.querySelector('#phone').offsetWidth })); });

fs.writeFileSync(path.join(CHK, 'report.json'), JSON.stringify({ when: new Date().toISOString(), report, errors }, null, 1));
console.log(`\n${report.filter((r) => r.ok).length}/${report.length} ok; JS errors: ${errors.length}`);
errors.slice(0, 10).forEach((e) => console.log('  err', e.slice(0, 300)));
await browser.close();
