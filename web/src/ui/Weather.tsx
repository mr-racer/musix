import { useEffect, useRef } from "react";
import { useTheme } from "../lib/theme";
import css from "./Sky.module.css";
import { Pace } from "./weatherPace";
import { RING_S, WeatherEngine, type Falling, type Place, type Surface } from "./weatherEngine";

/** The home's rain and snow. What falls is one canvas between the sky and the page, so it is
 *  never over the words; what lies on a surface is a small canvas inside that surface, so it
 *  cannot come off it. Surfaces are marked `data-sky-edge`, the warm orb `data-sky-warm`.
 *  The pointer sweeps the snow and stirs the air; it never takes the page's own events. */
const DEEP: Record<string, number> = { find: 9, plate: 11, island: 8 };
const UP = 34, SIDE = 6; // the cap canvas: room above the surface and at its sides

type Cap = { cv: HTMLCanvasElement; host: HTMLElement };

/** The snowflakes, drawn once in the theme's colour. */
function flakes(ink: string): HTMLCanvasElement[] {
  const arms = [[[-9, 6], [-15, 4.5]], [[-12, 7]], [[-7, 4], [-12, 5.5], [-17, 3.5]]] as const;
  return arms.map((set) => {
    const c = document.createElement("canvas");
    c.width = c.height = 60;
    const g = c.getContext("2d")!;
    g.translate(30, 30); g.strokeStyle = `rgb(${ink})`; g.lineCap = "round";
    for (let a = 0; a < 6; a++) {
      g.save(); g.rotate((a * Math.PI) / 3);
      g.lineWidth = 3; g.beginPath(); g.moveTo(0, 0); g.lineTo(0, -21); g.stroke();
      g.lineWidth = 2.2;
      for (const [y, l] of set) { g.beginPath(); g.moveTo(-l * 0.86, y - l * 0.5); g.lineTo(0, y); g.lineTo(l * 0.86, y - l * 0.5); g.stroke(); }
      g.restore();
    }
    return c;
  });
}

/** Snow on the dark is white. On the pale page white would need an outline to be seen, so there
 *  the falling flake is a cool blue-white body with no edge at all; what lies stays white. */
const SNOW = { dark: "255,255,255", light: "150,168,218" };
function dot(g: CanvasRenderingContext2D, x: number, y: number, r: number, a: number, ink: string) {
  g.fillStyle = `rgba(${ink},${a.toFixed(3)})`; g.beginPath(); g.arc(x, y, r, 0, 6.2832); g.fill();
}

function drawAir(g: CanvasRenderingContext2D, w: WeatherEngine, d: number, light: boolean, art: HTMLCanvasElement[], quiet: HTMLCanvasElement) {
  const ink = light ? "58,78,128" : "214,228,255", snow = light ? SNOW.light : SNOW.dark;
  g.setTransform(d, 0, 0, d, 0, 0); g.clearRect(0, 0, w.W, w.H); g.lineCap = "round";
  for (const p of w.fall) {
    if (p.rain) {
      const a = 0.13 + 0.44 * p.z * p.z, k = (62 * (0.5 + 0.6 * p.z)) / p.v;
      g.lineWidth = 0.7 + 0.65 * p.z;
      g.strokeStyle = `rgba(${ink},${(a * 0.45).toFixed(3)})`; g.beginPath(); g.moveTo(p.x - k * p.l, p.y - p.l); g.lineTo(p.x, p.y); g.stroke();
      g.strokeStyle = `rgba(${ink},${a.toFixed(3)})`; g.beginPath(); g.moveTo(p.x - k * p.l * 0.4, p.y - p.l * 0.4); g.lineTo(p.x, p.y); g.stroke();
      continue;
    }
    const a = 0.34 + 0.62 * p.z;
    if (p.z > 0.84) {
      const s = p.r * 4.1;
      g.save(); g.globalAlpha = a; g.translate(p.x, p.y); g.rotate(p.a); g.drawImage(art[p.k]!, -s / 2, -s / 2, s, s); g.restore();
    } else dot(g, p.x, p.y, p.r, a, snow);
  }
  for (const q of w.bits) {
    if (q.snow) dot(g, q.x, q.y, q.r, 0.96, light ? "168,184,228" : snow);
    else { g.fillStyle = `rgba(${ink},.85)`; g.beginPath(); g.arc(q.x, q.y, q.r, 0, 6.2832); g.fill(); }
  }
  g.strokeStyle = `rgba(${ink},.75)`;
  for (const q of w.drips) { g.lineWidth = q.r * 1.5; g.beginPath(); g.moveTo(q.x, q.y - Math.min(9, q.v * 0.012)); g.lineTo(q.x, q.y); g.stroke(); }
  g.lineWidth = 0.8;
  for (const q of w.rings) {
    const r = 1.5 + q.t * 62 * (0.5 + q.z * 0.6);
    g.strokeStyle = `rgba(${ink},${(0.6 * (1 - q.t / RING_S)).toFixed(3)})`;
    g.beginPath(); g.moveTo(q.x + q.ny * r, q.y - q.nx * r); g.lineTo(q.x - q.ny * r, q.y + q.nx * r); g.stroke();
  }
  // near the words the weather is far away: it thins out before them and comes back after
  if (quiet.width) { g.globalCompositeOperation = "destination-out"; g.drawImage(quiet, 0, 0, w.W, w.H); g.globalCompositeOperation = "source-over"; }
}

function drawCap(cv: HTMLCanvasElement, s: Surface, d: number, light: boolean) {
  const n = s.n, w = n + SIDE * 2, H = UP + s.r + 6, pw = Math.round(w * d), ph = Math.round(H * d);
  if (cv.width !== pw || cv.height !== ph) { cv.width = pw; cv.height = ph; cv.style.width = `${w}px`; cv.style.height = `${H}px`; }
  const g = cv.getContext("2d")!, h = s.depth, B = s.ground;
  g.setTransform(d, 0, 0, d, 0, 0); g.clearRect(0, 0, w, H); g.translate(SIDE, UP);
  // the outline is smoothed over three cells and grained by the depth, so a thin layer has no torn edge
  const y = (i: number) => { const q = (h[Math.max(0, i - 1)]! + h[i]! * 2 + h[Math.min(n - 1, i + 1)]!) / 4; return B[i]! - q - s.grain[i]! * Math.min(1, q / 5) * 0.5; };
  let top = 0;
  for (let i = 0; i < n; i++) if (h[i]! > top) top = h[i]!;
  if (top > 0.05) {
    g.beginPath(); g.moveTo(0, B[0]!);
    for (let i = 0; i < n; i++) g.lineTo(i + 0.5, y(i));
    for (let i = n - 1; i >= 0; i--) g.lineTo(i + 0.5, B[i]! + Math.min(0.7, h[i]!));
    g.closePath();
    const G = g.createLinearGradient(0, -Math.max(4, top), 0, 5);
    G.addColorStop(0, "#fff"); G.addColorStop(1, light ? "#dfe6f6" : "#c3cfe8");
    g.fillStyle = G;
    if (light) { g.save(); g.shadowColor = "rgba(66,84,140,.5)"; g.shadowBlur = 3 * d; g.shadowOffsetY = 0.5 * d; g.fill(); g.restore(); }
    g.fill();
    g.fillStyle = "#fff";
    for (let i = 2; i < n - 2; i += 3) if (h[i]! > 1.4 && s.grain[i]! > 0.12) { g.beginPath(); g.arc(i + 0.5, y(i) - 0.2, 0.5 + s.grain[i]! * 0.5, 0, 6.2832); g.fill(); }
  }
  const r = s.r, ink = light ? "70,92,146" : "222,234,255";
  for (const q of s.beads) {
    const k = q.u < r ? (q.u - r) / r : q.u > n - r ? (q.u - n + r) / r : 0, b = Math.min(4.6, Math.min(1, q.m * 3) + Math.sqrt(q.m) * 0.92);
    g.save(); g.translate(q.u, r - Math.sqrt(Math.max(0, 1 - k * k)) * r); g.rotate(Math.asin(Math.max(-1, Math.min(1, k))));
    g.fillStyle = `rgba(${ink},.26)`; g.beginPath(); g.ellipse(0, 0.4, b * 1.15, b * 0.7, 0, Math.PI, 0); g.fill();
    g.strokeStyle = `rgba(${ink},${light ? 0.32 : 0.6})`; g.lineWidth = 0.5; g.stroke();
    g.fillStyle = "rgba(255,255,255,.95)"; g.beginPath(); g.arc(-b * 0.3, -b * 0.42, Math.max(0.4, b * 0.15), 0, 6.2832); g.fill();
    g.restore();
  }
}

export function Weather({ kind }: { kind: Falling }) {
  const light = useTheme() === "light";
  const ref = useRef<HTMLCanvasElement>(null);
  const state = useRef({ kind, light });
  state.current = { kind, light };
  const wake = useRef<() => void>(() => undefined);
  useEffect(() => { wake.current(); }, [kind, light]);

  useEffect(() => {
    const cv = ref.current, g = cv?.getContext("2d");
    if (!cv || !g) return;
    const w = new WeatherEngine();
    const motion = window.matchMedia("(prefers-reduced-motion: reduce)");
    const caps = new Map<string, Cap>();
    const art = { dark: flakes(SNOW.dark), light: flakes(SNOW.light) };
    let raf = 0, last = 0, tick = 0, ox = 0, oy = 0, stood = "", calm = 0;
    const pace = new Pace(), quiet = document.createElement("canvas");
    let words = "", wordsAt = -1e9;
    const dpr = () => Math.min(pace.level ? 1 : 2, window.devicePixelRatio || 1);

    /** Where the words are: a small blurred mask, painted anew only when they move. */
    const listen = (now: number) => {
      const home = cv.parentElement;
      if (!home || now - wordsAt < 300) return;
      wordsAt = now;
      const out: DOMRect[] = [], walk = document.createTreeWalker(home, NodeFilter.SHOW_TEXT), range = document.createRange();
      for (let t = walk.nextNode(); t; t = walk.nextNode()) {
        if (!t.nodeValue?.trim() || t.parentElement?.closest("[data-sky-edge]")) continue;
        range.selectNodeContents(t);
        for (const r of range.getClientRects()) if (r.width > 2) out.push(r);
      }
      for (const [, c] of caps) if (home.contains(c.host)) out.push(c.host.getBoundingClientRect());
      const key = `${w.W},${w.H};` + out.map((r) => [r.x - ox, r.y - oy, r.width, r.height].map(Math.round).join()).join(";");
      if (key === words) return;
      words = key;
      const k = 0.25;
      quiet.width = Math.max(1, Math.round(w.W * k)); quiet.height = Math.max(1, Math.round(w.H * k));
      const q = quiet.getContext("2d")!;
      q.scale(k, k); q.filter = "blur(3px)"; q.fillStyle = "rgba(0,0,0,.86)"; q.beginPath();
      const edge = new Set([...caps.values()].map((c) => c.host.getBoundingClientRect().top));
      for (const r of out) { const on = edge.has(r.top); q.rect(r.x - ox - (on ? -6 : 8), r.y - oy + (on ? 14 : -3), r.width + (on ? -12 : 16), r.height + (on ? -20 : 6)); }
      q.fill();
    };

    const look = () => {
      const box = cv.getBoundingClientRect();
      ox = box.left; oy = box.top; w.W = cv.clientWidth; w.H = cv.clientHeight;
      const d = dpr(), W = Math.round(w.W * d), H = Math.round(w.H * d);
      if (cv.width !== W || cv.height !== H) { cv.width = W; cv.height = H; }
      const places: Place[] = [];
      for (const el of document.querySelectorAll<HTMLElement>("[data-sky-edge]")) {
        const id = el.dataset.skyEdge!, r = el.getBoundingClientRect();
        if (r.width < 40 || !(id in DEEP)) continue;
        const cur = caps.get(id);
        if (cur?.host !== el || !cur.cv.isConnected) {
          cur?.cv.remove();
          const c = document.createElement("canvas");
          c.className = css.cap!; c.setAttribute("aria-hidden", "true");
          c.style.left = `${-SIDE - el.clientLeft}px`; c.style.top = `${-UP - el.clientTop}px`; // from the border's edge
          el.append(c); caps.set(id, { cv: c, host: el });
        }
        const radius = Math.min(parseFloat(getComputedStyle(el).borderTopLeftRadius) || 0, r.height / 2, r.width / 2);
        places.push({ id, x: r.left - ox, y: r.top - oy, w: r.width, r: Math.max(4, radius), deep: DEEP[id]! });
      }
      for (const [id, c] of caps) if (!places.some((p) => p.id === id)) { c.cv.remove(); caps.delete(id); }
      const o = document.querySelector("[data-sky-warm]")?.getBoundingClientRect();
      const now = places.map((p) => `${p.x},${p.y},${p.w}`).join(";");
      calm = now === stood ? calm + 1 : 0; stood = now;
      w.place(places, o?.width ? { x: o.left - ox + o.width / 2, y: o.top - oy + o.height / 2, r: o.width / 2 } : null);
    };
    const draw = (all: boolean) => {
      const { light } = state.current, d = dpr();
      drawAir(g, w, d, light, light ? art.light : art.dark, quiet);
      // lying snow changes slowly: its canvas is drawn every fourth frame unless something moves on it
      for (const s of w.surfaces) if (all || s.beads.length || w.busy) drawCap(caps.get(s.id)!.cv, s, d, light);
    };
    const frame = (now: number) => {
      raf = 0;
      const gap = last ? now - last : 16;
      last = now;
      w.kind = state.current.kind;
      // asking where things stand costs a layout: every frame while they move, else every fifth
      if (calm < 10 || tick % 5 === 0) look();
      listen(now);
      w.step(Math.min(0.05, gap / 1000), now);
      draw(tick++ % 4 === 0);
      if (pace.frame(gap)) w.plenty = pace.level === 2 ? 0.5 : 1;
      if (!w.still && !document.hidden) raf = requestAnimationFrame(frame);
      else draw(true);
    };
    const start = () => {
      if (motion.matches) { // one still picture of the same weather
        cancelAnimationFrame(raf); raf = 0;
        w.kind = state.current.kind; w.calm(); look(); wordsAt = -1e9; listen(0);
        if (w.kind !== "none") for (let i = 0; i < 90; i++) w.step(0.033, 0);
        draw(true);
      } else if (!raf && !document.hidden) { last = 0; raf = requestAnimationFrame(frame); }
    };
    wake.current = start;
    const move = (e: PointerEvent) => w.touch({ x: e.clientX - ox, y: e.clientY - oy }, performance.now());
    const down = (e: PointerEvent) => { if (motion.matches) return; if (e.pointerType !== "mouse") w.touch({ x: e.clientX - ox, y: e.clientY - oy }, performance.now()); w.poke(e.clientX - ox, e.clientY - oy); };
    const up = (e: PointerEvent) => { if (e.pointerType !== "mouse") w.touch(null, 0); };
    const leave = () => w.touch(null, 0);
    const still = () => { if (motion.matches) start(); };
    const off = new AbortController(), o = { signal: off.signal, passive: true };
    window.addEventListener("pointermove", move, o);
    window.addEventListener("pointerdown", down, o);
    window.addEventListener("pointerup", up, o);
    window.addEventListener("pointercancel", up, o);
    document.documentElement.addEventListener("pointerleave", leave, o);
    document.addEventListener("visibilitychange", start, o);
    window.addEventListener("resize", still, o);
    motion.addEventListener("change", start, o);
    start();
    return () => { off.abort(); cancelAnimationFrame(raf); wake.current = () => undefined; for (const c of caps.values()) c.cv.remove(); };
  }, []);

  return <canvas ref={ref} className={css.weather} aria-hidden />;
}
