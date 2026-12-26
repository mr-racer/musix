import { useQuery } from "@tanstack/react-query";
import { useEffect, useRef } from "react";
import { useTheme } from "../lib/theme";
import { usePlayer } from "./engine";
import { glyph } from "./glyphs";
import { stageQuery, type Stage, type TrackSound } from "./sound";
import css from "./SoundWindow.module.css";

/** The song's stage, live (design/code/screens/player.md, «Сцена»): a floor seen from where
 *  the listener sits, the band on it in rows, each part a glass plate with its glyph and name
 *  standing over its spot on the floor.
 *  - Front to back is a stage plot (voice in front, then guitars, keys, the rest, the bass,
 *    the drums at the back): the profile cannot tell near from far reliably, and most of a mix
 *    sits in the middle, so a literal map piled every part in one spot (the first try).
 *  - Left and right are measured: a part's spot is where it sits right now (the server's live
 *    frames, 10 a second; the owner checked pan by ear, it holds).
 *  - The room is the measured echo: dry, the back wall stands right behind the drums; «как в
 *    зале», the floor runs far back into haze.
 *  - A part that plays lights up in its own colour: its plate fills with light, its spot glows
 *    on the floor and tints the haze behind it, and all three breathe with its level; a part
 *    coming in after a pause sends a ring across the floor, like water.
 *    The owner (2026-10-25): the first strips of light, as long as the part's stereo width, said
 *    nothing he could hear; the glow under the names looked cheap and unclear; quiet parts were
 *    not seen at all. So the light is measured against the part's own loud level, not against
 *    the loudest stem, and a part that only comes in now and then lights as clearly as the voice.
 *  - A part stands on the stage only around the time it plays (his rule): it comes up the
 *    moment it comes in (2026-10-25: three seconds ahead read as a mark set early — Mad Visions'
 *    keys showed at 0:33 for an entry at 0:38); it stays HOLD seconds after it stops; a pause
 *    shorter than MERGE keeps it standing instead of blinking. The timeline is known ahead, so
 *    all of it is a function of the playhead.
 *  - Which parts and under what name is the server's `stage` (his review of every stem, same
 *    day): the drums stand as their parts — the hi-hat that plays from the first bar was lost
 *    inside one «барабаны» plate — and a part the evidence cannot name stays off («лучше
 *    неуверенное скипнуть, чем ложное дать»). A new part coming in inside a stem that already
 *    plays (Le Départ's synth line at 0:26) sends the same ring as an entry after a pause.
 *  - The pointer turns the camera a little. Paused, the band holds the moment under the
 *    playhead and the loop stops: nothing moves at rest. */
const ORDER = ["vocals", "guitar", "piano", "other", "bass", "drums", "kick", "snare", "hats", "toms"];
const BASE: Record<string, { key: string; label: string }> = {
  vocals: { key: "voice", label: "голос" }, drums: { key: "drums", label: "барабаны" }, bass: { key: "bass", label: "бас" },
  guitar: { key: "guitar", label: "гитара" }, piano: { key: "piano", label: "клавишные" }, other: { key: "synth_other", label: "синты" },
};
const DRUM_PARTS = ["kick", "snare", "hats", "toms"];
/** Each part's light: one lightness and chroma (OKLCH .76–.92 / .07–.14), so none shouts over
 *  the rest, with hues away from the three scales' (78, 222, 322); the voice gets the warm white
 *  of a follow spot. A colour per part tells them apart at a glance, wherever they stand. */
type RGB = readonly [number, number, number];
const HUE: Record<string, RGB> = {
  vocals: [255, 223, 177], guitar: [254, 164, 124], piano: [135, 227, 196],
  other: [195, 176, 253], bass: [115, 182, 250], drums: [245, 137, 182],
  // the drum parts: the drums' rose, from the deep kick to the bright cymbals
  kick: [236, 124, 168], snare: [249, 152, 196], hats: [255, 194, 222], toms: [214, 132, 196],
};
const ROOM: Record<string, number> = { dry: 1.15, little: 1.7, noticeable: 2.5, hall: 3.8 };
export const ROOM_WORD: Record<string, string> = { dry: "близко к уху", little: "небольшая комната", noticeable: "просторная комната", hall: "зал" };

const GATE = -38; // dB under the loudest stem frame: below it, silence or another part's bleed
/** The level is plain energy, and the ear is keener up high: K-weighted, the cymbals of nine songs
 *  sit 3–6 dB closer to the loudest part (2026-12-26), so their gate is that much lower. */
const GATE_OF: Record<string, number> = { hats: -43 };
/** A part's place follows its sound: at 420 ms a sound that alternates between the ears showed half
 *  of its real swing (the median of 600 songs, 2026-12-26). */
const PAN_MS = 70;
const MIN_ON = 6; // s a part plays in the whole song to stand on the stage: 4–5 s blips were bleed
const HOLD = 2.5, MERGE = 4; // s
const FADE_IN = 0.35, FADE_OUT = 0.9; // s: up with the entry itself

/** A part's life over the song, in frames and in seconds (wins: [up from, down from]). */
type Life = { lit: Float32Array; wins: [number, number][]; entries: number[]; gate: number; pan: number };
type Src = { stem: string; key: string; label: string; rgb: RGB; z: number; pan: number; x: number; life: Life | null;
  vis: number; glow: number; tw: number; tf: string; path: { p: Path2D; fill: boolean }[] };

const rgba = (c: RGB, a: number) => `rgba(${c[0]},${c[1]},${c[2]},${Math.max(0, Math.min(1, a)).toFixed(3)})`;
const mix = (a: RGB, b: RGB, k: number): RGB =>
  [Math.round(a[0] + (b[0] - a[0]) * k), Math.round(a[1] + (b[1] - a[1]) * k), Math.round(a[2] + (b[2] - a[2]) * k)];
const WHITE: RGB = [255, 255, 255];
const ease = (v: number) => { const x = Math.min(1, Math.max(0, v)); return x * x * (3 - 2 * x); };

/** Where a part plays and how bright, from the live frames:
 *  - it plays over its gate: GATE, or 24 dB under its own loud level (p90) for a loud part,
 *    whose bleed into the other stems sits about there;
 *  - its light follows its level inside its own range while it plays (p15..p97 of its playing
 *    frames): quiet it only smoulders, loud it burns. The owner (2026-10-25): with the light
 *    held near full from the gate up, every part simply burned the whole song through;
 *  - gaps under a second are closed (beats, breaths), blips under 0.3 s dropped;
 *  - an entry is a start after two seconds or more of silence: only it sends a ring across the
 *    floor (rings on every hit ran all the time, his word). */
function life(st: Stage, i: number): Life | null {
  const floor = GATE_OF[st.stems[i]!] ?? GATE;
  const n = st.stems.length, F = st.frames, fps = st.fps;
  const db = new Float32Array(F), over: number[] = [];
  let ps = 0, pn = 0;
  for (let f = 0; f < F; f++) {
    const o = (f * n + i) * 2, d = st.data[o]! / 2;
    db[f] = d;
    if (d > floor) { over.push(d); ps += st.data[o + 1]! / 100; pn++; }
  }
  if (over.length < fps * MIN_ON) return null;
  over.sort((a, b) => a - b);
  const loud = over[Math.floor(over.length * 0.9)]!, gate = Math.max(floor, loud - 24);
  const segs: [number, number][] = [];
  for (let f = 0; f < F; f++) {
    if (db[f]! <= gate) continue;
    const s = segs.at(-1);
    if (s && f - s[1] < fps) s[1] = f + 1; else segs.push([f, f + 1]);
  }
  const kept = segs.filter(([a, b]) => b - a >= fps * 0.3);
  if (kept.reduce((t, [a, b]) => t + b - a, 0) < fps * MIN_ON) return null;
  const levels: number[] = [];
  for (const [a, b] of kept) for (let f = a; f < b; f++) if (db[f]! > gate) levels.push(db[f]!);
  levels.sort((a, b) => a - b);
  const lo = levels[Math.floor(levels.length * 0.15)]!, hi = Math.max(lo + 6, levels[Math.floor(levels.length * 0.97)]!);
  const lit = new Float32Array(F), wins: [number, number][] = [], entries: number[] = [];
  let end = -Infinity;
  for (const [a, b] of kept) {
    for (let f = a; f < b; f++) {
      // 0.2 s held, so a beat's gaps do not black it out between hits
      const d = Math.max(db[f]!, db[Math.max(0, f - 1)]!), x = Math.min(1, Math.max(0, (d - lo) / (hi - lo)));
      lit[f] = 0.1 + 0.9 * x ** 1.3;
    }
    if (a - end >= 2 * fps) entries.push(a / fps);
    end = b;
    // only a second of playing calls a part onto the stage: a 0.3 s blip of keys in Power brought
    // them up for four seconds, unlit, and took them away again. A blip lights a part already there
    if (b - a < fps) continue;
    const w = wins.at(-1), w0 = a / fps, w1 = b / fps + HOLD;
    if (w && w0 - w[1] < MERGE) w[1] = w1; else wins.push([w0, w1]);
  }
  if (!wins.length) return null;
  return { lit, wins, entries, gate, pan: pn ? ps / pn : 0 };
}
/** 0..1: on the stage at second t (a soft rise from its window's start, a soft fall after it). */
const shownAt = (wins: [number, number][], t: number) => {
  for (const [a, b] of wins) if (t >= a && t < b + FADE_OUT) return ease((t - a) / FADE_IN) * (1 - ease((t - b) / FADE_OUT));
  return 0;
};

function sources(s: TrackSound, st: Stage | null): Src[] {
  const out: Src[] = [];
  const stems = st?.stems ?? ORDER;
  for (const stem of ORDER) {
    const i = stems.indexOf(stem);
    if (i < 0) continue;
    const part = s.stage.find((x) => x.stem === stem);
    // a profile from before the stage names: the parts as the profile describes them
    const prof = stem === "drums" ? s.stems.filter((x) => ["kick", "snare", "hh", "cym", "toms"].includes(x.stem)) : s.stems.filter((x) => x.stem === stem);
    if (s.stage.length ? !part : DRUM_PARTS.includes(stem)) continue;
    const lf = st ? life(st, i) : null;
    if (st ? !lf : !(part || prof.length)) continue;
    if (lf && part?.entries.length) lf.entries = [...lf.entries, ...part.entries].sort((a, b) => a - b);
    const b = BASE[stem]!;
    const named = part ? { key: part.name.key, label: part.name.label }
      : stem === "drums" ? (s.drums ? { key: s.drums.key === "live" ? "drums_live" : "drum_machine", label: s.drums.label } : b)
      : prof[0] && !["synth_other", "voice", "vocal"].includes(prof[0].name.key) ? { key: prof[0].name.key, label: prof[0].name.label } : b;
    const pan = lf ? lf.pan : prof[0]?.pan ?? 0;
    out.push({ stem, key: named.key, label: named.label, rgb: HUE[stem]!, z: 0, pan, x: pan, life: lf, vis: 1, glow: 0.45,
      tw: 0, tf: "", path: glyph(named.key).map((g) => ({ p: new Path2D(g.d), fill: !!g.fill })) });
  }
  // rows from the front edge to just behind the middle, evenly; drawn from the back. A part
  // keeps its row while it is off the stage: places never shuffle
  out.forEach((x, i) => { x.z = out.length < 2 ? 0.4 : 0.05 + (i * 0.9) / (out.length - 1); });
  return out.reverse();
}

export function StageScene({ trackId, s, active }: { trackId: string; s: TrackSound; active: boolean }) {
  const theme = useTheme();
  const { data: st } = useQuery({ ...stageQuery(trackId), enabled: active && s.hasStage });
  const cv = useRef<HTMLCanvasElement>(null);
  const cam = useRef({ yaw: 0, pitch: 0, ty: 0, tp: 0, intro: 0, t0: 0, opened: "" });
  // a closed window forgets its opening: the next one unfolds the floor again
  useEffect(() => { if (!active) cam.current.opened = ""; }, [active]);

  useEffect(() => {
    const canvas = cv.current, g = canvas?.getContext("2d");
    if (!canvas || !g || !active) return;
    const reduce = window.matchMedia?.("(prefers-reduced-motion: reduce)").matches ?? false;
    const light = theme === "light";
    const ink: RGB = light ? [30, 27, 39] : WHITE;
    // while the live frames load, the floor alone: the profile's parts swapped for the live
    // ones a moment later read as a jump
    const srcs = s.hasStage && !st ? [] : sources(s, st ?? null);
    if (light) for (const src of srcs) src.rgb = mix(src.rgb, ink, 0.38);
    const room = ROOM[s.echo.key] ?? 1.7;
    const head = glyph("listener").map((x) => new Path2D(x.d));
    const ripples: { x: number; z: number; t0: number; k: number; rgb: RGB }[] = [];
    let lastT = -1, W = 0, H = 0, dpr = 1, u = 1, raf = 0, last = 0, seen = 99, font = "system-ui, sans-serif";
    let acc: RGB = [255, 240, 225], lit: RGB = acc;
    // Computed CSS colours can be oklch()/color(), not only rgb(). Let the canvas convert
    // into sRGB once per changed colour; never read pixels from the animated scene.
    const swatch = document.createElement("canvas");
    swatch.width = swatch.height = 1;
    const swatchContext = swatch.getContext("2d", { willReadFrequently: true });
    let sampledColor = "";
    let base = usePlayer.getState().positionMs, at = performance.now();
    const c = cam.current;
    // the floor unfolds once per opening, not again when the live frames arrive
    if (c.opened !== trackId) { c.intro = reduce ? 1 : 0; c.t0 = performance.now(); c.opened = trackId; }
    const t0 = c.t0;
    const songAt = (now: number, playing: boolean) => (base + (playing ? now - at : 0)) / 1000;

    // the parts rise to what stands at the playhead (the first steps bring them in); without live
    // frames or with reduced motion, all of them, softly lit, for good
    if (st && !reduce) {
      const f = Math.min(st.frames - 1, Math.max(0, Math.round(songAt(performance.now(), false) * st.fps)));
      for (const src of srcs) if (src.life) { src.vis = 0; src.glow = src.life.lit[f]!; }
    }

    // the layout size, not the box on screen: the window grows out of the ring with a transform,
    // and a canvas measured mid-growth was a sixth of its size and drew blurred
    const size = () => {
      const w = canvas.clientWidth, h = canvas.clientHeight;
      dpr = Math.min(window.devicePixelRatio || 1, 2);
      W = Math.round(w * dpr); H = Math.round(h * dpr);
      u = (w / 500) * dpr; // one design pixel at the scene's 500 px
      if (canvas.width !== W || canvas.height !== H) { canvas.width = W; canvas.height = H; }
    };
    /** A floor point: x from -1 (left ear) to 1, z from 0 (the front edge) back; the band
     *  stands in z 0..1, the room runs on to `room`. A stage view, not a camera's: the band's
     *  rows keep an even step on screen (true perspective squeezed the back rows into one
     *  line), the floor still narrows towards the back, and behind the band it runs off to the
     *  horizon as a real floor does. As the window opens, the floor unfolds from the front edge. */
    const proj = (x: number, z: number) => {
      const e = 1 - (1 - c.intro) ** 3, tilt = c.pitch * 0.04;
      const fy = H * (0.9 + tilt * 0.3), yb = fy - H * (0.6 + tilt) * e, hy = fy - H * (0.82 + tilt) * e;
      const y = z <= 1 ? fy - (fy - yb) * Math.max(0, z) ** 0.9 + (z < 0 ? -z * H * 0.3 : 0) : yb - (yb - hy) * (1 - 1 / (1 + 0.9 * (z - 1)));
      const k = 1 / (1 + 0.75 * Math.max(0, z));
      return { x: W / 2 + x * W * 0.43 * k - c.yaw * W * 0.045 * k, y, k };
    };
    const glyphAt = (paths: { p: Path2D; fill: boolean }[] | Path2D[], x: number, y: number, size: number, a: number) => {
      g.save();
      g.globalAlpha *= a;
      g.translate(x - size / 2, y - size / 2); g.scale(size / 24, size / 24);
      g.strokeStyle = rgba(ink, 1); g.fillStyle = rgba(ink, 1); g.lineWidth = 1.7; g.lineCap = "round"; g.lineJoin = "round";
      for (const part of paths) {
        if (part instanceof Path2D) g.stroke(part);
        else if (part.fill) g.fill(part.p); else g.stroke(part.p);
      }
      g.restore();
    };
    const pill = (x: number, y: number, w: number, h: number) => { g.beginPath(); g.roundRect(x, y, w, h, h / 2); };
    /** A soft light lying on the floor: a flattened round glow. */
    const pool = (x: number, y: number, rx: number, flat: number, stops: [number, string][]) => {
      g.save(); g.translate(x, y); g.scale(1, flat);
      const gr = g.createRadialGradient(0, 0, 0, 0, 0, rx);
      for (const [o, col] of stops) gr.addColorStop(o, col);
      g.fillStyle = gr; g.beginPath(); g.arc(0, 0, rx, 0, Math.PI * 2); g.fill();
      g.restore();
    };

    const draw = (now: number) => {
      if (++seen > 30) {
        const cs = getComputedStyle(canvas);
        if (cs.color !== sampledColor && swatchContext) {
          swatchContext.clearRect(0, 0, 1, 1);
          swatchContext.fillStyle = cs.color;
          swatchContext.fillRect(0, 0, 1, 1);
          const pixel = swatchContext.getImageData(0, 0, 1, 1).data;
          acc = [pixel[0]!, pixel[1]!, pixel[2]!];
          sampledColor = cs.color;
        }
        lit = mix(acc, ink, 0.5); font = cs.fontFamily || font; seen = 0;
      }
      g.clearRect(0, 0, W, H);
      // the floor, tinted by the cover's light, a grid that fades into the room's depth
      const fl = proj(-1, 0), fr = proj(1, 0), br = proj(1, room), bl = proj(-1, room);
      const floor = g.createLinearGradient(0, bl.y, 0, fl.y);
      floor.addColorStop(0, rgba(lit, 0)); floor.addColorStop(0.55, rgba(lit, 0.035)); floor.addColorStop(1, rgba(lit, 0.075));
      g.fillStyle = floor;
      g.beginPath(); g.moveTo(fl.x, fl.y); g.lineTo(fr.x, fr.y); g.lineTo(br.x, br.y); g.lineTo(bl.x, bl.y); g.closePath(); g.fill();
      g.lineWidth = dpr;
      const floorInk = mix(lit, ink, 0.55);
      for (let i = 0; i <= 8; i++) {
        const x = -1 + i * 0.25, a = proj(x, 0), b = proj(x, room);
        const lg = g.createLinearGradient(0, b.y, 0, a.y);
        lg.addColorStop(0, rgba(floorInk, 0)); lg.addColorStop(1, rgba(floorInk, i === 4 ? 0.13 : 0.065));
        g.strokeStyle = lg; g.beginPath(); g.moveTo(a.x, a.y); g.lineTo(b.x, b.y); g.stroke();
      }
      for (let z = 0; z <= room + 1e-6; z += room / Math.round(room * 4)) {
        const a = proj(-1, z), b = proj(1, z);
        g.strokeStyle = rgba(floorInk, 0.075 * a.k);
        g.beginPath(); g.moveTo(a.x, a.y); g.lineTo(b.x, b.y); g.stroke();
      }
      // the haze at the back: deeper rooms keep more of it
      const hr = (br.x - bl.x) * 0.75;
      pool((bl.x + br.x) / 2, bl.y, hr, (H * 0.22) / hr, [[0, rgba(acc, 0.06 + 0.04 * room)], [1, rgba(acc, 0)]]);

      // light, added to what is under it: the playing parts tint the haze over their place,
      // rings run out from hits, each part's light lies on the floor where it stands
      g.globalCompositeOperation = light ? "source-over" : "lighter";
      for (const src of srcs) {
        const a = src.glow * src.vis;
        if (a < 0.01) continue;
        // small and faint: added over a light cover, a wide one washed the back into a white blot
        const p = proj(src.x * 0.8, room);
        pool(p.x, p.y, W * 0.17, 0.4, [[0, rgba(src.rgb, 0.075 * a)], [0.6, rgba(src.rgb, 0.03 * a)], [1, rgba(src.rgb, 0)]]);
      }
      for (let i = ripples.length - 1; i >= 0; i--) {
        const r = ripples[i]!, t = (now - r.t0) / (600 + 260 * room);
        if (t >= 1) { ripples.splice(i, 1); continue; }
        const p = proj(r.x, r.z), rx = (16 + 70 * t) * u * p.k;
        g.strokeStyle = rgba(r.rgb, (1 - t) ** 2 * 0.6 * r.k); g.lineWidth = 1.2 * dpr;
        g.beginPath(); g.ellipse(p.x, p.y, rx, rx * 0.3, 0, 0, Math.PI * 2); g.stroke();
      }
      for (const src of srcs) {
        if (src.vis < 0.005) continue;
        const p = proj(src.x, src.z), a = src.glow * src.vis;
        pool(p.x, p.y, (16 + 24 * src.glow) * u * p.k, 0.3, [[0, rgba(src.rgb, 0.55 * a)], [0.4, rgba(src.rgb, 0.2 * a)], [1, rgba(src.rgb, 0)]]);
      }
      g.globalCompositeOperation = "source-over";

      // the band, from the back row to the front: a spot on the floor, a thread of light up to
      // the plate, the plate with its glyph and name
      const gap = Math.abs(proj(0, 0).y - proj(0, 1).y) / Math.max(1, srcs.length - 1);
      srcs.forEach((src, i) => {
        const show = Math.min(1, Math.max(0, c.intro * 1.6 - (srcs.length - 1 - i) * 0.1)) * src.vis;
        if (show <= 0.005) return;
        const p = proj(src.x, src.z), L = src.glow;
        const col = mix(ink, src.rgb, Math.min(1, L * 1.4));
        const sc = 0.84 + 0.16 * p.k, h = 25 * u * sc, gs = 14 * u * sc, pad = 8 * u * sc;
        const f = `500 ${(11.5 * u * sc).toFixed(1)}px ${font}`;
        if (src.tf !== f) { g.font = f; src.tw = g.measureText(src.label).width; src.tf = f; }
        const pw = pad + gs + 6 * u * sc + src.tw + 12 * u * sc;
        // the plate rises into its place as it comes and sinks as it goes
        const lift = Math.max(h * 0.75, Math.min(gap * 0.55, (20 + 14 * p.k) * u)) + h / 2;
        const cy = p.y - lift + (1 - show) * 8 * u, cx = Math.min(W - pw / 2 - 6 * u, Math.max(pw / 2 + 6 * u, p.x));
        g.globalAlpha = show * (0.85 + 0.15 * p.k);
        // the spot: where the part stands, a point even while it waits
        pool(p.x, p.y, 4.5 * u * p.k, 0.45, [[0, rgba(mix(col, WHITE, 0.5), 0.5 + 0.5 * L)], [1, rgba(col, 0)]]);
        // the thread from the spot to the plate
        const top = cy + h / 2, tx = Math.min(cx + pw / 2 - h / 2, Math.max(cx - pw / 2 + h / 2, p.x));
        const th = g.createLinearGradient(0, p.y, 0, top);
        th.addColorStop(0, rgba(col, 0.05)); th.addColorStop(1, rgba(col, 0.22 + 0.5 * L));
        g.strokeStyle = th; g.lineWidth = Math.max(1, u);
        g.beginPath(); g.moveTo(p.x, p.y - 2 * u); g.lineTo(tx, top); g.stroke();

        g.save();
        g.translate(cx, cy); const zs = (0.94 + 0.06 * show) * (0.97 + 0.06 * L); g.scale(zs, zs);
        const x0 = -pw / 2, y0 = -h / 2, gx = x0 + pad + gs / 2;
        // glass: a dark frosted body over a soft shadow, the part's light inside it
        g.shadowColor = light ? "rgba(35,28,48,.14)" : "rgba(0,0,0,.32)"; g.shadowBlur = 12 * u; g.shadowOffsetY = 3 * u;
        g.fillStyle = light ? "rgba(255,255,255,.86)" : "rgba(16,14,24,.5)"; pill(x0, y0, pw, h); g.fill();
        g.shadowOffsetY = 0;
        if (L > 0.02) {
          g.shadowColor = rgba(src.rgb, (light ? 0.18 : 0.7) * L); g.shadowBlur = (10 + 14 * L) * u;
          const inner = g.createRadialGradient(gx, 0, 0, gx, 0, pw);
          const glow = light ? 0.3 : 1;
          inner.addColorStop(0, rgba(src.rgb, 0.62 * L * glow)); inner.addColorStop(0.55, rgba(src.rgb, 0.3 * L * glow)); inner.addColorStop(1, rgba(src.rgb, 0.16 * L * glow));
          g.fillStyle = inner; pill(x0, y0, pw, h); g.fill();
        }
        g.shadowColor = "transparent"; g.shadowBlur = 0;
        // the rim: light catching the top edge, in the part's colour as it plays or nears
        const rim = g.createLinearGradient(0, y0, 0, y0 + h);
        rim.addColorStop(0, rgba(mix(ink, src.rgb, Math.min(1, L)), light ? 0.14 + 0.2 * L : 0.3 + 0.45 * L));
        rim.addColorStop(1, rgba(mix(ink, src.rgb, L), 0.06 + 0.2 * L));
        g.strokeStyle = rim; g.lineWidth = Math.max(1, 0.9 * u);
        pill(x0 + 0.5, y0 + 0.5, pw - 1, h - 1); g.stroke();
        // glyph and name: dimmer while the part waits, full white as it plays
        glyphAt(src.path, gx, 0, gs, 0.62 + 0.38 * L);
        g.globalAlpha *= 0.64 + 0.36 * L;
        g.fillStyle = rgba(ink, 1); g.font = f; g.textAlign = "left"; g.textBaseline = "middle";
        g.shadowColor = light ? "transparent" : "rgba(0,0,0,.35)"; g.shadowBlur = 3 * u;
        g.fillText(src.label, x0 + pad + gs + 6 * u * sc, 0.5 * u);
        g.restore();
        g.globalAlpha = 1;
      });
      // the listener at the front, and which ear is which
      const me = proj(0, -0.12);
      g.globalAlpha = 1;
      glyphAt(head, me.x, Math.min(me.y, H - 12 * u), 19 * u, 0.5 * c.intro);
      g.globalAlpha = (light ? 0.72 : 0.4) * c.intro; g.fillStyle = rgba(ink, 1); g.font = `600 ${Math.round(10.5 * u)}px ${font}`; g.textBaseline = "alphabetic";
      g.textAlign = "left"; g.fillText("Л", fl.x + 8 * u, fl.y - 6 * u);
      g.textAlign = "right"; g.fillText("П", fr.x - 8 * u, fr.y - 6 * u);
      g.globalAlpha = 1;
    };

    /** One step: each part's place on the stage and its light towards the playhead (held when
     *  paused), the camera towards the pointer; true while anything still moves. */
    const step = (now: number, dt: number): boolean => {
      const playing = usePlayer.getState().playing && !!st;
      let moving = false;
      const t = songAt(now, playing);
      const n = st?.stems.length ?? 6;
      const f = st ? Math.min(st.frames - 1.001, Math.max(0, t * st.fps)) : 0;
      const i0 = Math.floor(f), k = f - i0;
      for (const src of srcs) {
        const lf = src.life;
        if (!lf || !st || reduce) continue;
        const want = shownAt(lf.wins, t);
        const target = lf.lit[i0]! * (1 - k) + lf.lit[i0 + 1]! * k;
        // a seek blends in a fifth of a second; the rise and fall over the playhead are in `want`
        src.vis += (want - src.vis) * (1 - Math.exp(-dt / 140));
        // the light answers at once and lets go a little slower, so it breathes with the part
        src.glow += (target - src.glow) * (1 - Math.exp(-dt / (target > src.glow ? 50 : 220)));
        const si = st.stems.indexOf(src.stem), o0 = (i0 * n + si) * 2, o1 = ((i0 + 1) * n + si) * 2;
        if (playing && (st.data[o0]! * (1 - k) + st.data[o1]! * k) / 2 > lf.gate) src.pan = (st.data[o0 + 1]! * (1 - k) + st.data[o1 + 1]! * k) / 100;
        src.x += (src.pan - src.x) * (1 - Math.exp(-dt / PAN_MS));
        // an entry after a pause passed under the playhead (not a seek over it): a ring
        if (playing && t > lastT && t - lastT < 0.5 && lf.entries.some((e) => e > lastT && e <= t)) ripples.push({ x: src.x, z: src.z, t0: now, k: 1, rgb: src.rgb });
        if (Math.abs(want - src.vis) > 0.002 || Math.abs(target - src.glow) > 0.004 || Math.abs(src.pan - src.x) > 0.004) moving = true;
      }
      c.yaw += (c.ty - c.yaw) * (1 - Math.exp(-dt / 240));
      c.pitch += (c.tp - c.pitch) * (1 - Math.exp(-dt / 240));
      if (Math.abs(c.ty - c.yaw) > 0.002 || Math.abs(c.tp - c.pitch) > 0.002) moving = true;
      lastT = t;
      if (c.intro < 1) { c.intro = Math.min(1, (now - t0) / 1000); moving = true; }
      return moving || playing || ripples.length > 0;
    };
    const frame = (now: number) => {
      raf = 0;
      if (document.hidden) return;
      const dt = last ? Math.min(64, now - last) : 16;
      last = now;
      const go = step(now, dt);
      draw(now);
      if (go) raf = requestAnimationFrame(frame); else last = 0;
    };
    const kick = () => { if (!raf && !reduce && !document.hidden) raf = requestAnimationFrame(frame); };
    const move = (e: PointerEvent) => {
      const r = canvas.getBoundingClientRect();
      c.ty = ((e.clientX - r.left) / r.width - 0.5) * 2;
      c.tp = ((e.clientY - r.top) / r.height - 0.5) * 2;
      kick();
    };
    const leave = () => { c.ty = 0; c.tp = 0; kick(); };

    size();
    if (reduce) draw(performance.now());
    else {
      canvas.addEventListener("pointermove", move);
      canvas.addEventListener("pointerleave", leave);
      kick();
    }
    // a seek while paused moves the band to the new moment too
    const off = usePlayer.subscribe((x, p) => {
      if (x.positionMs !== p.positionMs) { base = x.positionMs; at = performance.now(); if (!reduce) kick(); }
      if (x.playing !== p.playing) { at = performance.now(); if (!reduce) kick(); }
    });
    const ro = new ResizeObserver(() => { size(); draw(performance.now()); });
    ro.observe(canvas);
    document.addEventListener("visibilitychange", kick);
    return () => {
      off(); ro.disconnect(); cancelAnimationFrame(raf);
      document.removeEventListener("visibilitychange", kick);
      canvas.removeEventListener("pointermove", move);
      canvas.removeEventListener("pointerleave", leave);
    };
  }, [st, s, active, theme]);

  return (
    <div className={css.scene}>
      <canvas ref={cv} className={css.canvas} aria-label="Сцена: где звучит каждая партия" role="img" />
      <span className={css.sceneTop}><span>Сцена</span><span>{ROOM_WORD[s.echo.key] ?? ""}</span></span>
    </div>
  );
}
