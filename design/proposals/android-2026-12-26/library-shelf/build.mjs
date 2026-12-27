// node build.mjs OUT — the phone library's mock of 2026-11-26 (its kit, wall, tabs, search, statistics as they are)
// with the shelf and the history added. Data and pictures stay outside Git.
import fs from 'node:fs';import path from 'node:path';
const [,,OUT,OLD='../src',DATA='../d',WEB='../src']=process.argv,H=import.meta.dirname,r=(...p)=>fs.readFileSync(path.resolve(H,...p),'utf8');
let lib=r(OLD,'library.js');const sub=(a,b)=>{if(lib.split(a).length!==2)throw Error('patch: '+a.slice(0,60));lib=lib.replace(a,()=>b)};
sub("['stats', 'Статистика']];\ntabsIn","...(HIST === 'tab' ? [['history', 'История']] : []), ['stats', 'Статистика']];\ntabsIn");
sub("  p.inner.append(w.el);\n  w.set(items, groups);","  if (kind === 'albums') p.inner.append(SH.el || buildShelf());\n  if (NEWTOP) p.inner.append(groupLine(kind));\n  p.inner.append(w.el);\n  w.set(items, groups);");
sub("old = p.inner.firstElementChild;\n  const swap","old = walls[kind] ? walls[kind].el : p.inner.firstElementChild;\n  const swap");
sub(".cal,.hours,.years,.bars,.fav,.scrub",".cal,.hours,.years,.bars,.fav,.scrub,.cstack");
sub("const IMGS = (k, big) => (k ?","const IMGS = (k, big) => (k && DATA.next.pal[k] ? `c/${k.slice(0, 10)}-${big ? 512 : 256}.webp` : k ?");
// the new top: the title follows the finger, the first heading is the sticky one, the strip of chips goes
sub("function placeUl(snap) {","function placeUl(snap) {\n  if (NEWTOP) return pivotPlace();");
sub("function writeC(v) { cNow = v;","function writeC(v) { cNow = v; if (NEWTOP) pivotDraw();");
sub("    ulS.x.snap(lerp(a.x, b.x, pp)); ulS.w.snap(lerp(a.w, b.w, pp));","    if (!NEWTOP) { ulS.x.snap(lerp(a.x, b.x, pp)); ulS.w.snap(lerp(a.w, b.w, pp)); }");
sub("function buildChips(k = S.tab) {","function buildChips(k = S.tab) {\n  if (NEWTOP) { markLine(k); return; }");
sub("function markChip(k = S.tab) {","function markChip(k = S.tab) {\n  if (NEWTOP) { markLine(k); return; }");
sub("if (t) openTab(t.dataset.k); });","if (t && TOP === 'menu') sectionMenu(t); else if (t) openTab(t.dataset.k); });");
sub("(groups.length > 1 ? 42 : 0)","(groups.length > 1 && !NEWTOP ? 42 : 0)");
sub("openMorph(e.currentTarget, html, {\n    glass: 'deep', width: 292,","openMorph(sortSrc || e.currentTarget, html, {\n    glass: 'deep', width: 292,");
sub("place: (b, w) => ({ x: clamp(b.x + b.w - w + 4, 10, M.W - w - 10), y: b.y - 2 }),","place: (b, w, h) => ({ x: clamp(b.x + b.w - w + 4, 10, M.W - w - 10), y: clamp(b.y - 2, 40, M.H - h - 14) }),");
sub("const swap = () => { p.el.scrollTop = 0; writeC(0); buildCollection(kind, { settle: true }); };","const swap = () => { const at = NEWTOP && walls[kind] ? Math.min(p.el.scrollTop, walls[kind].top - LINE - STICK + 4) : 0; p.el.scrollTop = 0; buildCollection(kind, { settle: true }); p.el.scrollTop = at; writeC(foldFor(at)); walls[kind]?.render(); markChip(kind); };");
if(lib.split('y += GH + (gi ? 10 : 6);').length!==3)throw Error('heads');lib=lib.replaceAll('y += GH + (gi ? 10 : 6);','y += NEWTOP ? (gi ? GH + 12 : 0) : GH + (gi ? 10 : 6);');
// the density, the view and the order are kept, as the app now keeps them
sub("S.cols[w.kind] = B.cols;","S.cols[w.kind] = B.cols; keepLook();");
sub("function regroup(kind) {","function regroup(kind) {\n  keepLook();");
sub("const albumById =","const keepLook = () => { try { localStorage.setItem('look', JSON.stringify([S.sort, S.view, S.cols])); } catch (e) { /* private mode */ } };\ntry { const l = JSON.parse(localStorage.getItem('look')); if (l) [S.sort, S.view, S.cols] = l; } catch (e) { /* nothing kept */ }\nconst albumById =");
// a quick «back» must not meet the end of the page change it interrupts
let kit=r(OLD,'kit.js');const kub=(a,c)=>{if(kit.split(a).length!==2)throw Error('kit: '+a);kit=kit.replace(a,()=>c)};
kub("  if (!from || from === to) return;","  if (!from || from === to) return;\n  for (const x of [from, to]) { (x._pf || []).forEach((a) => a.cancel()); x._pf = []; }\n  from.style.visibility = '';");
kub("  from.animate([{ opacity: 1, transform: 'none', filter: 'blur(0)' }","  const pa = from.animate([{ opacity: 1, transform: 'none', filter: 'blur(0)' }");
kub("  to.style.visibility = '';\n  to.animate(","  from._pf.push(pa);\n  to.style.visibility = '';\n  const pb = to.animate(");
kub("fill: 'forwards' })\n    .onfinish = (e) => { if (keep)","fill: 'forwards' });\n  pa.onfinish = (e) => { if (keep)");
kub("fill: 'backwards' })\n    .onfinish = () => { to.style.zIndex = ''; };","fill: 'backwards' });\n  to._pf.push(pb); pb.onfinish = () => { to.style.zIndex = ''; };");
const icons={};for(const l of r(WEB,'src/ui/icons.tsx').split('\n')){const m=/^\s+(\w+): \{ d: (\[.*\]), w: ([\d.]+), fill: (\[.*\]) \},?\r?$/.exec(l);if(m)icons[m[1]]={d:JSON.parse(m[2]),w:+m[3],fill:JSON.parse(m[4])}}
const LAT='U+0000-00FF,U+0131,U+0152-0153,U+02BB-02BC,U+02C6,U+02DA,U+02DC,U+2000-206F,U+20AC,U+2122,U+2191,U+2193,U+2212,U+2215',CYR='U+0400-052F,U+2DE0-2DFF,U+A640-A69F';let fonts='';
for(const[f,s,ws]of[['Geist','geist',[400,500,600,700]],['Noto Sans','noto-sans',[400,600]],['JetBrains Mono','jetbrains-mono',[400,500]]])for(const w of ws)for(const[sb,u]of[['latin',LAT],['cyrillic',CYR]]){const p=path.resolve(H,WEB,`node_modules/@fontsource/${s}/files/${s}-${sb}-${w}-normal.woff2`);if(fs.existsSync(p))fonts+=`@font-face{font-family:'${f}';font-weight:${w};font-display:block;src:url(data:font/woff2;base64,${fs.readFileSync(p,'base64')}) format('woff2');unicode-range:${u}}\n`}
const d=JSON.parse(r(DATA,'old.json'));d.next=JSON.parse(r(DATA,'new.json'));d.next.pal={};for(const l of r(DATA,'pal.txt').split('\n')){const[i,v,dk,lt]=l.trim().split('|');if(i)d.next.pal[i]={v,d:dk,l:lt}}
const js=`(()=>{\n"use strict";\nconst TOP=(t=>['menu','old'].includes(t)?t:'names')(new URLSearchParams(location.search).get('top'));\nconst HIST=TOP==='old'?'row':'';\nconst DATA=${JSON.stringify(d)};\nconst ICONS=${JSON.stringify(icons)};\n`+[kit,r(OLD,'haptics.js'),lib,r(OLD,'stats.js'),r('top.js'),r('shelf.js'),r('hist.js'),r('review.js')].join('\n')+'\n})();';
const page=r('review.html').replace('/* INLINE_CSS */',()=>fonts+r(OLD,'kit.css')+r(OLD,'library.css')+r('shelf.css')+r('top.css')+r('hist.css')).replace('<!-- PHONE -->',()=>r(OLD,'phone.html')).replace('/* INLINE_JS */',()=>js.replaceAll('</script','<\\/script'));
fs.writeFileSync(path.join(OUT,'index.html'),page);console.log('built',(page.length/1e6).toFixed(1),'MB, icons',Object.keys(icons).length);
