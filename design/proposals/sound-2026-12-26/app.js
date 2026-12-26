(() => {
  const $ = (q) => document.querySelector(q), au = $("#au"), fmt = (t) => `${Math.floor(t / 60)}:${String(Math.floor(t % 60)).padStart(2, "0")}`;
  const cache = {}, wait = {}; let song = null, view = "web", mode = "new", last = 0, seen = -1, playAt = 0;
  const b64 = (s) => Uint8Array.from(atob(s), (c) => c.charCodeAt(0));
  window.MX.got = (o) => { o.bytes = b64(o.data); o.phone.bytes = b64(o.phone.data); cache[o.id] = o; wait[o.id]?.(o); };
  const load = (id) => cache[id] ? Promise.resolve(cache[id]) : new Promise((ok) => { wait[id] = ok; const s = document.createElement("script"); s.src = `songs/${id}.js`; document.head.append(s); });
  const gunzip = (u) => new Response(new Blob([u]).stream().pipeThrough(new DecompressionStream("gzip"))).arrayBuffer();
  const web = new Field($("#wf"), { left: 4, names: 166, side: 6, top: 62, bottom: 34, font: [13.5, 17], half: [20, 32], step: [40, 88], gap: 5, pen: 2 });
// dp of the app: a stage of 403, seven rows at most, nothing on it is pressed
  const phone = new Field($("#pf"), { left: 20, names: 154, side: 22, top: 64, bottom: 26, font: [15.5, 19], half: [20, 38], step: [44, 94], fill: .43, gap: 6.5, pen: 3 });
  const NAME = { tech: "Техничность", space: "Простор", odd: "Необычность" };
  const scales = (el, v, big) => { el.innerHTML = Object.keys(NAME).filter((k) => v[k] != null).map((k) => `<div class="sc ${k}"><span>${NAME[k]}</span><b>${v[k]}</b><i><u style="width:${v[k]}%"></u></i></div>`).join(""); };
  /** Three arcs clockwise from the top, as in the player: each scale in its hue on its own third. */
  const ring = (v, n) => { const r = 37, C = 2 * Math.PI * r, third = C / 3, gap = 9, L = third - gap;
    $("#score").innerHTML = `<svg viewBox="0 0 84 84">${["tech", "space", "odd"].map((k, i) => `<g class="${k}" transform="rotate(${-90 + 120 * i + 7} 42 42)"><circle cx="42" cy="42" r="${r}" stroke-dasharray="${L} ${C}" opacity=".2"/><circle cx="42" cy="42" r="${r}" stroke-dasharray="${Math.max(.01, L * (v[k] ?? 0) / 100)} ${C}"/></g>`).join("")}</svg><b>${n}</b>`; };
  const sections = (el, s) => { const S = s.track.sections.length ? s.track.sections : [{ start: 0, end: s.dur, kind: "" }];
    el.innerHTML = S.map((x) => `<span class="${x.kind}" style="flex:${Math.max(.5, x.end - x.start)}"><u></u></span>`).join(""); el._s = S; };
  const KIND = { intro: "вступление", verse: "куплет", prechorus: "предприпев", chorus: "припев", bridge: "бридж", break: "проигрыш", instrumental: "проигрыш", outro: "концовка" };
  async function pick(id) {
    const was = !au.paused; const s = await load(id); song = s; au.src = `audio/${id}.m4a`; if (was) au.play();
    const { shown, score, character, glyph } = MXP; web.set(s, glyph); phone.set({ ...s, ...s.phone }, glyph); seen = -1;
    document.documentElement.style.setProperty("--cover", `url(${s.cover})`);
    document.querySelectorAll("[data-t]").forEach((e) => { e.textContent = s[e.dataset.t] ?? ""; }); document.querySelectorAll(".cov").forEach((e) => { e.src = s.cover; });
    const v = shown(s.track.ratings); scales($("#ws"), v); scales($("#ps"), v); accent(s.cover); $("#psay").innerHTML = character(s.track).map((p) => p.map((x) => x.text).join("")).join(" "); next(id); ring(v, score(v));
    $("#say").innerHTML = character(s.track).map((p) => `<p>${p.map((x) => x.strong ? `<b>${x.text}</b>` : x.text).join("")}</p>`).join("") + (s.track.signature ? `<p class="sig">${s.track.signature}</p>` : "");
    document.querySelectorAll(".line").forEach((e) => sections(e, s)); $("#songs").querySelectorAll("button").forEach((b) => b.toggleAttribute("data-on", b.dataset.id === id));
    s.oldBuf ??= await gunzip(b64(s.old)); if (song === s) old();
    location.hash = [id, view, mode].join("/");
  }
  // production's scene measures its box: it is mounted only once it can be seen
  function old() { if (mode === "old" && view !== "phone" && song?.oldBuf) { MXP.mount($("#old"), song.id, song.track, song.oldBuf); setTimeout(() => MXP.player(au.currentTime * 1000, !au.paused), 60); } }
  const toggle = () => { au.paused ? au.play() : au.pause(); };
  const setView = (v) => { view = v; document.body.dataset.view = v; fit(); document.querySelectorAll("[data-v]").forEach((b) => b.toggleAttribute("data-on", b.dataset.v === v)); old(); if (song) location.hash = [song.id, view, mode].join("/"); };
  const setMode = (m) => { mode = m; document.body.dataset.mode = m; document.querySelectorAll("[data-m]").forEach((b) => b.toggleAttribute("data-on", b.dataset.m === m)); old(); if (song) location.hash = [song.id, view, mode].join("/"); };
  // a mouse only has to point; a finger taps, and the choice lets go by itself
  let shot; for (const f of [web]) {
    const at = (e) => f.hit(e.clientY - f.cv.getBoundingClientRect().top);
    f.cv.addEventListener("pointermove", (e) => { if (e.pointerType === "mouse") { f.over = at(e); f.cv.style.cursor = f.over >= 0 ? "pointer" : ""; } }); f.cv.addEventListener("pointerleave", () => { f.over = -1; });
    f.cv.addEventListener("pointerdown", (e) => { if (e.pointerType === "mouse") return; const i = at(e); f.picked = i === f.picked ? -1 : i; clearTimeout(shot); shot = setTimeout(() => { f.picked = -1; }, 4500); });
  }
  /** The accent the cover gives: its strongest hue, light enough for the dark player. */
  function accent(src) { const im = new Image(); im.onload = () => { const c = document.createElement("canvas"); c.width = c.height = 40; const g = c.getContext("2d"); g.drawImage(im, 0, 0, 40, 40); const d = g.getImageData(0, 0, 1600 / 40, 40).data, H = Array.from({ length: 24 }, () => [0, 0, 0]);
    for (let i = 0; i < d.length; i += 4) { const [R, G, B] = [d[i] / 255, d[i + 1] / 255, d[i + 2] / 255], M = Math.max(R, G, B), m = Math.min(R, G, B), C = M - m; if (C < .08) continue; const h = 60 * (M === R ? ((G - B) / C + 6) % 6 : M === G ? (B - R) / C + 2 : (R - G) / C + 4), b = H[Math.floor(h / 15) % 24]; b[0] += C * C; b[1] += C * C * h; b[2] += C * C * (C / M); }
    const b = H.reduce((x, y) => y[0] > x[0] ? y : x); acc = b[0] > .5 ? `hsl(${b[1] / b[0]} ${Math.round(100 * Math.min(.8, .35 + b[2] / b[0] * .5))}% 66%)` : "#aab4e8"; document.documentElement.style.setProperty("--acc", acc); }; im.src = src; }
  let acc = "#aab4e8";
  const next = (id) => { const i = MX.index.findIndex((x) => x.id === id), q = [1, 2, 3].map((k) => MX.index[(i + k) % MX.index.length]); $("#stack").innerHTML = q.map((x) => `<img src="${x.thumb}" alt="">`).join(""); $("#nx").textContent = `${q[0].title} · ${q[0].artist}`; $("#nn").textContent = MX.index.length - 1; };
  // the stage answers as the cover does: a tap pauses, a swipe turns the song; the parts are only watched
  const face = $(".face"), go = (k) => { const i = MX.index.findIndex((x) => x.id === song.id); pick(MX.index[(i + k + MX.index.length) % MX.index.length].id); };
  const flash = () => { const m = $("#mark"); m.dataset.k = au.paused ? "a" : "p"; m.getAnimations().forEach((x) => x.cancel()); m.animate([{ opacity: 0, transform: "scale(.72)" }, { opacity: 1, transform: "scale(1)", offset: .22 }, { opacity: 1, transform: "scale(1)", offset: .6 }, { opacity: 0, transform: "scale(.94)" }], { duration: 900, easing: "cubic-bezier(.32,.72,0,1)" }); };
  let g0 = null; const settle = (x) => { face.style.transition = "transform .45s cubic-bezier(.32,.72,0,1),opacity .3s"; face.style.transform = x ? `translateX(${x}px)` : ""; face.style.opacity = x ? 0 : ""; };
  face.addEventListener("pointerdown", (e) => { g0 = { x: e.clientX, t: performance.now(), on: false }; face.setPointerCapture(e.pointerId); });
  face.addEventListener("pointermove", (e) => { if (!g0) return; const dx = e.clientX - g0.x; if (!g0.on && Math.abs(dx) < 10) return; g0.on = true; face.style.transition = "none"; face.style.transform = `translateX(${dx}px)`; });
  const up = (e) => { if (!g0) return; const g = g0, dx = e.clientX - g.x, v = dx / Math.max(1, performance.now() - g.t); g0 = null; if (!g.on) { if (e.type === "pointerup") { flash(); toggle(); } return; }
    if (e.type === "pointerup" && Math.abs(dx + v * 160) > 130) { const k = dx < 0 ? 1 : -1; settle(-k * 420); setTimeout(() => { go(k); face.style.transition = "none"; face.style.transform = `translateX(${k * 60}px)`; face.getBoundingClientRect(); settle(0); }, 240); } else settle(0); };
  face.addEventListener("pointerup", up); face.addEventListener("pointercancel", up);
  /** The app's own division of the height (`geometry` in PlayerScreen.kt), in dp. */
  const fit = () => { const small = innerWidth < 760, W = small ? innerWidth : 427, box = $(".ph"), H = small ? box.clientHeight : 952, bars = small ? 0 : 76, full = W - 24, h = H - bars, lines = h - 50 - 441 >= full * .95 ? 3 : 2, cover = small ? Math.max(220, Math.min(full, h - 50 - 375 - lines * 22)) : full, k = small ? 1 : Math.min(1, (box.clientHeight - 28) / 952), d = $(".dev"), y = d.style;
    y.width = `${W}px`; y.height = `${H}px`; y.setProperty("--cov", `${cover}px`); y.transform = `scale(${k})`; $(".fit").style.cssText = `width:${W * k}px;height:${H * k}px`; d.toggleAttribute("data-small", small); phone.o.top = cover < 330 ? 50 : 64; phone.o.bottom = cover < 330 ? 16 : 26; };
  addEventListener("resize", fit);
  /** The song's line of the player: sections, the played part as a wave in the accent, the thumb. */
  const line = (t, now) => { const cv = $("#pl"), r = Math.min(3, devicePixelRatio || 1), w = cv.clientWidth, h = cv.clientHeight; if (!w) return; if (cv.width !== Math.round(w * r)) { cv.width = Math.round(w * r); cv.height = Math.round(h * r); }
    const g = cv.getContext("2d"), y = h / 2, S = song.track.sections.length ? song.track.sections : [{ start: 0, end: song.dur, kind: "" }], X = (s) => s / song.dur * w, x = X(t), amp = near.a += ((au.paused ? 0 : 3) - near.a) * .08; g.setTransform(r, 0, 0, r, 0, 0); g.clearRect(0, 0, w, h);
    for (const q of S) { const a = X(q.start) + 1.5, b = X(Math.min(song.dur, q.end)) - 1.5; if (b <= a) continue; g.fillStyle = q.kind === "chorus" ? "#ffffff52" : "#ffffff30"; g.beginPath(); g.roundRect(a, y - 2, b - a, 4, 2); g.fill(); }
    g.strokeStyle = g.fillStyle = acc; g.lineWidth = 3.5; g.lineCap = "round"; g.beginPath(); for (let u = 0; u <= x; u += 2) { const e = Math.min(1, u / 12, (x - u) / 12), v = y + Math.sin(u / 5.2 - now / 260) * amp * e; u ? g.lineTo(u, v) : g.moveTo(u + 1.5, v); } g.stroke(); g.beginPath(); g.arc(Math.max(5, x), y, 5.5, 0, 7); g.fill(); };
  const near = { a: 0 };
  $("#pl").onclick = (e) => { const q = $("#pl").getBoundingClientRect(); au.currentTime = Math.min(.999, Math.max(0, (e.clientX - q.left) / q.width)) * song.dur; };
  document.querySelectorAll(".pp").forEach((b) => { b.onclick = toggle; }); document.querySelectorAll("[data-v]").forEach((b) => { b.onclick = () => setView(b.dataset.v); }); document.querySelectorAll("[data-m]").forEach((b) => { b.onclick = () => setMode(b.dataset.m); });
  document.querySelectorAll(".line").forEach((l) => { l.onclick = (e) => { const r = l.getBoundingClientRect(); au.currentTime = Math.min(.999, Math.max(0, (e.clientX - r.left) / r.width)) * song.dur; }; });
  document.querySelectorAll("[data-n]").forEach((b) => { b.onclick = () => { const i = MX.index.findIndex((x) => x.id === song.id); pick(MX.index[(i + +b.dataset.n + MX.index.length) % MX.index.length].id); }; });
  addEventListener("keydown", (e) => { if (e.code === "Space") { e.preventDefault(); toggle(); } if (e.code === "ArrowRight") au.currentTime += 5; if (e.code === "ArrowLeft") au.currentTime -= 5; });
  for (const ev of ["play", "pause", "seeked", "timeupdate"]) au.addEventListener(ev, () => MXP.player(au.currentTime * 1000, !au.paused));
  au.addEventListener("play", () => document.body.toggleAttribute("data-playing", true)); au.addEventListener("pause", () => document.body.toggleAttribute("data-playing", false));
  // the audio clock ticks in steps: run between them on the frame clock
  let base = 0, at = 0; const clock = (now) => { const c = au.currentTime; if (c !== base || au.paused) { base = c; at = now; } return base + (au.paused ? 0 : Math.min(.3, (now - at) / 1000)); };
  const frame = (now) => {
    const dt = Math.min(64, now - last || 16); last = now;
    if (song) {
      const t = clock(now) - (au.paused ? 0 : (+$("#lag").value) / 1000);
      for (const f of view === "web" ? [web] : view === "phone" ? [phone] : [web, phone]) { if (f === web && mode === "old") continue; f.step(t, dt); f.draw(t); }
      if (view !== "web") line(Math.max(0, t), now);
      const sec = Math.floor(t * 5); if (sec !== seen) { seen = sec; document.querySelectorAll(".now").forEach((e) => { e.textContent = fmt(Math.max(0, t)); }); document.querySelectorAll(".left").forEach((e) => { e.textContent = fmt(song.dur); });
        document.querySelectorAll(".line").forEach((l) => l._s?.forEach((x, i) => { l.children[i].firstChild.style.width = `${100 * Math.min(1, Math.max(0, (t - x.start) / (x.end - x.start)))}%`; }));
        const cur = song.track.sections.find((x) => t >= x.start && t < x.end), ps = $("#psec"); ps.textContent = (KIND[cur?.kind] ?? "").replace(/^./, (c) => c.toUpperCase()); ps.style.left = `${Math.min(72, 100 * (cur?.start ?? 0) / song.dur)}%`; document.querySelectorAll(".sec").forEach((e) => { e.textContent = KIND[cur?.kind] ?? ""; }); }
    }
    requestAnimationFrame(frame);
  };
  $("#lag").oninput = () => { $("#lagv").textContent = `${$("#lag").value} мс`; };
  $("#songs").innerHTML = MX.index.map((x) => `<button data-id="${x.id}"><b>${x.title}</b><span>${x.artist}</span></button>`).join(""); $("#songs").onclick = (e) => { const b = e.target.closest("button"); if (b) pick(b.dataset.id); };
  const [h, v, m] = location.hash.slice(1).split("/"); setView(innerWidth < 760 ? "phone" : v || "both"); setMode(m || "new"); pick(MX.index.some((x) => x.id === h) ? h : MX.index[0].id); requestAnimationFrame(frame);
  window.__mx = { web, phone, au };
})();
