/* glass.js — the app's liquid glass (surface/Glass.kt over Kyant's backdrop) in the browser: the same tones, blur, and the lens
   that bends what is behind it at the rim. Every .lg is Chip, .lg.deep is Deep. */
const TONE = { Chip: { b: 4, h: 16, a: 32 }, Deep: { b: 10, h: 24, a: 48 } }, lensMade = new Map();
const lensSvg = document.body.appendChild(document.createElementNS('http://www.w3.org/2000/svg', 'svg')); lensSvg.setAttribute('width', 0); lensSvg.setAttribute('height', 0); lensSvg.style.position = 'absolute';
function lens(w, h, r, T, m = 0) {
  r = Math.min(r, w / 2, h / 2); const hw = w / 2 - m, hh = h / 2 - m; const key = [w, h, r, T.h, m].join('x'); if (lensMade.has(key)) return lensMade.get(key);
  const c = document.createElement('canvas'); c.width = w; c.height = h; const g = c.getContext('2d'), I = g.createImageData(w, h), D = I.data;
  for (let y = 0; y < h; y++) for (let x = 0; x < w; x++) {
    const px = x + .5 - w / 2, py = y + .5 - h / 2, qx = Math.abs(px) - (hw - r), qy = Math.abs(py) - (hh - r), ox = Math.max(qx, 0), oy = Math.max(qy, 0), l = Math.hypot(ox, oy), sd = l + Math.min(Math.max(qx, qy), 0) - r;
    let nx = 0, ny = 0; if (l > 0) { nx = ox / l * Math.sign(px); ny = oy / l * Math.sign(py); } else if (qx > qy) nx = Math.sign(px); else ny = Math.sign(py);
    const q = Math.min(1, Math.max(0, 1 + sd / T.h)), k = 1 - Math.sqrt(1 - q * q), i = (y * w + x) * 4; D[i] = 127.5 - nx * k * 127.5; D[i + 1] = 127.5 - ny * k * 127.5; D[i + 2] = 0; D[i + 3] = 255;
  }
  g.putImageData(I, 0, 0); const id = 'lens' + lensMade.size;
  lensSvg.insertAdjacentHTML('beforeend', `<filter id="${id}" x="0" y="0" width="${w}" height="${h}" filterUnits="userSpaceOnUse" primitiveUnits="userSpaceOnUse" color-interpolation-filters="sRGB"><feImage href="${c.toDataURL()}" x="0" y="0" width="${w}" height="${h}" preserveAspectRatio="none" result="m"/><feDisplacementMap in="SourceGraphic" in2="m" scale="${T.a * 2}" xChannelSelector="R" yChannelSelector="G"/></filter>`);
  lensMade.set(key, id); return id;
}
const lensOk = /Chrome\//.test(navigator.userAgent), lensWait = new WeakMap();
function glassOn(el) {
  const T = TONE[el.classList.contains('deep') ? 'Deep' : 'Chip'], flat = `blur(${T.b}px) saturate(1.5)`; el.style.backdropFilter = flat; clearTimeout(lensWait.get(el)); if (!lensOk) return;
  lensWait.set(el, setTimeout(() => { const w = Math.round(el.offsetWidth), h = Math.round(el.offsetHeight); if (w < 8 || h < 8 || !el.isConnected) return; el.style.backdropFilter = `${flat} url(#${lens(w, h, parseFloat(getComputedStyle(el).borderTopLeftRadius) || 0, T)})`; }, el.closest('.ans') ? 760 : 130)); // in an answer the lens is ground after the flight, not during it
}
const lensSee = new ResizeObserver((es) => es.forEach((e) => glassOn(e.target)));
const glassAll = (root = document) => $$('.lg', root).forEach((el) => { if (!el._g) { el._g = 1; lensSee.observe(el); } });
new MutationObserver((ms) => { for (const m of ms) for (const n of m.addedNodes) if (n.nodeType === 1) { if (n.classList.contains('lg') && !n._g) { n._g = 1; lensSee.observe(n); } glassAll(n); } }).observe(document.body, { childList: true, subtree: true });
glassAll();
/* the same matte lens over a thing's own picture (a tile): the picture itself is blurred and bent, once. There is no backdrop in
   it, so fading or moving the tile never switches the glass off, and nothing sharp can show at the corners. M = spare edge. */
const MATTE = 28;
function matte(el, host, r) { const w = Math.round(host.offsetWidth) + MATTE * 2, h = Math.round(host.offsetHeight) + MATTE * 2; el.style.filter = 'blur(9px) saturate(1.35)'; if (!lensOk || w < 90) return; el.style.filter = `blur(9px) saturate(1.35) url(#${lens(w, h, r, TONE.Deep, MATTE)})`; }
