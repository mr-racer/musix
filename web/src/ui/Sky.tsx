import { useEffect, useRef } from "react";
import { image } from "../lib/images";
import { usePlayer } from "../player/engine";
import css from "./Sky.module.css";
import { Weather as Falling } from "./Weather";

/** The home's living sky (design/code/screens/home.md): v1's top half «мягко амбиент
 *  делала», here drawn on a canvas a tenth of the screen's size and stretched, so the
 *  light is soft by nature and the frame costs almost nothing. Three spots of sky in real
 *  colours for the hour and the weather, the sun or the moon, and two quieter spots in the
 *  taste's colours, which take the playing cover's colours while music plays: the room is
 *  lit by what sounds. Rain and snow are `ui/Weather.tsx`. */

export type Weather = "clear" | "cloudy" | "rain" | "snow";
type Tod = "morning" | "day" | "evening" | "night";
type RGB = [number, number, number];
type Sky = { c: RGB[]; sun: { c: RGB; x: number; y: number; r: number; a: number } | null; bright: number; veil: number; speed: number };

const SKY: Record<Tod, Record<Weather, Sky>> = {
  morning: {
    clear: { c: [[255, 214, 150], [170, 205, 245], [255, 170, 160]], sun: { c: [255, 238, 200], x: 0.1, y: 0.22, r: 0.55, a: 0.6 }, bright: 1.18, veil: 0, speed: 1 },
    cloudy: { c: [[205, 212, 225], [175, 185, 205], [225, 215, 205]], sun: { c: [245, 245, 245], x: 0.3, y: 0.1, r: 0.6, a: 0.22 }, bright: 0.9, veil: 0.1, speed: 0.6 },
    rain: { c: [[150, 165, 190], [120, 135, 160], [170, 180, 195]], sun: null, bright: 0.75, veil: 0.14, speed: 0.8 },
    snow: { c: [[222, 226, 236], [198, 206, 222], [236, 232, 238]], sun: null, bright: 0.95, veil: 0.08, speed: 0.45 },
  },
  day: {
    clear: { c: [[140, 190, 250], [200, 225, 255], [255, 250, 235]], sun: { c: [255, 255, 240], x: 0.55, y: -0.15, r: 0.5, a: 0.5 }, bright: 1.1, veil: 0, speed: 1 },
    cloudy: { c: [[175, 185, 200], [150, 160, 180], [200, 205, 215]], sun: null, bright: 0.85, veil: 0.12, speed: 0.6 },
    rain: { c: [[110, 125, 150], [90, 105, 130], [140, 150, 170]], sun: null, bright: 0.7, veil: 0.16, speed: 0.8 },
    snow: { c: [[205, 212, 225], [185, 195, 212], [230, 232, 240]], sun: null, bright: 0.9, veil: 0.08, speed: 0.45 },
  },
  evening: {
    clear: { c: [[255, 140, 60], [255, 80, 110], [120, 70, 160]], sun: { c: [255, 205, 130], x: 0.14, y: 0.48, r: 0.5, a: 0.62 }, bright: 1, veil: 0, speed: 1 },
    cloudy: { c: [[200, 120, 100], [120, 90, 130], [90, 80, 120]], sun: { c: [255, 170, 110], x: 0.14, y: 0.5, r: 0.35, a: 0.25 }, bright: 0.8, veil: 0.1, speed: 0.6 },
    rain: { c: [[120, 90, 110], [80, 75, 110], [60, 60, 90]], sun: null, bright: 0.65, veil: 0.14, speed: 0.8 },
    snow: { c: [[190, 150, 170], [140, 120, 160], [100, 95, 135]], sun: null, bright: 0.8, veil: 0.08, speed: 0.45 },
  },
  night: {
    clear: { c: [[20, 35, 80], [40, 50, 110], [60, 45, 90]], sun: { c: [200, 215, 240], x: 0.82, y: 0.08, r: 0.16, a: 0.4 }, bright: 0.6, veil: 0, speed: 0.8 },
    cloudy: { c: [[25, 30, 45], [35, 40, 60], [40, 40, 55]], sun: null, bright: 0.5, veil: 0.08, speed: 0.5 },
    rain: { c: [[20, 28, 48], [30, 38, 60], [28, 30, 50]], sun: null, bright: 0.5, veil: 0.1, speed: 0.7 },
    snow: { c: [[40, 48, 70], [55, 62, 88], [60, 58, 80]], sun: null, bright: 0.55, veil: 0.06, speed: 0.4 },
  },
};
/** how much of the taste's own colour the sky lets through, by hour: at night they would be acid */
const TASTE: Record<Tod, { sat: number; lum: number }> = { morning: { sat: 0.5, lum: 0.95 }, day: { sat: 0.5, lum: 1 }, evening: { sat: 0.6, lum: 0.9 }, night: { sat: 0.28, lum: 0.5 } };
const SPOTS = [{ x: 0.15, y: 0.16, r: 0.5, fx: 0.13, fy: 0.07, ph: 0 }, { x: 0.5, y: 0.04, r: 0.55, fx: 0.09, fy: 0.11, ph: 1.7 }, { x: 0.86, y: 0.2, r: 0.5, fx: 0.11, fy: 0.06, ph: 3.1 }];
const TSPOTS = [{ x: 0.32, y: 0.46, r: 0.3, fx: 0.1, fy: 0.08, ph: 0.9 }, { x: 0.72, y: 0.4, r: 0.3, fx: 0.08, fy: 0.12, ph: 2.4 }];

export function hourTod(h = new Date().getHours()): Tod {
  return h < 5 ? "night" : h < 11 ? "morning" : h < 17 ? "day" : h < 22 ? "evening" : "night";
}
/** The hour by the sun at the listener's place (the server's sunrise and sunset, UTC): dark
 *  40 min after sunset, the evening's colours from 1.5 h before it, the morning's until 3 h
 *  after sunrise. Fixed clock hours can disagree with the local daylight cycle.
 *  Without sunrise and sunset data, use the device's local clock. */
export type Sun = { sunrise?: string | null; sunset?: string | null } | null | undefined;
export function sunTod(sun: Sun, now = Date.now()): Tod {
  const rise = sun?.sunrise ? Date.parse(sun.sunrise) : NaN, set = sun?.sunset ? Date.parse(sun.sunset) : NaN;
  if (!Number.isFinite(rise) || !Number.isFinite(set)) return hourTod();
  const min = 60_000;
  if (now < rise - 40 * min || now >= set + 40 * min) return "night";
  if (now < rise + 180 * min) return "morning";
  return now >= set - 90 * min ? "evening" : "day";
}
/** `#rrggbb` or the palette's `hsl(h, s%, l%)` accent → rgb. */
function rgb(c: string | null | undefined, fallback: RGB): RGB {
  const m = /^#?([0-9a-f]{2})([0-9a-f]{2})([0-9a-f]{2})/i.exec(c ?? "");
  if (m) return [parseInt(m[1]!, 16), parseInt(m[2]!, 16), parseInt(m[3]!, 16)];
  const h = /hsl\((\d+(?:\.\d+)?),\s*(\d+(?:\.\d+)?)%,\s*(\d+(?:\.\d+)?)%\)/.exec(c ?? "");
  if (!h) return fallback;
  const hh = +h[1]! / 360, ss = +h[2]! / 100, ll = +h[3]! / 100;
  const f = (n: number) => { const k = (n + hh * 12) % 12, a = ss * Math.min(ll, 1 - ll); return Math.round(255 * (ll - a * Math.max(-1, Math.min(k - 3, 9 - k, 1)))); };
  return [f(0), f(8), f(4)];
}
const tone = (c: RGB, sat: number, lum: number): RGB => {
  const g = c[0] * 0.3 + c[1] * 0.59 + c[2] * 0.11;
  return c.map((v) => Math.round((g + (v - g) * sat) * lum)) as RGB;
};

export function Sky({ weather, taste, precip = true, sun }: { weather: Weather; taste: string[]; precip?: boolean; sun?: Sun }) {
  const sky = useRef<HTMLCanvasElement>(null);
  const state = useRef({ weather, taste, sun });
  state.current = { weather, taste, sun };

  useEffect(() => {
    const cv = sky.current, ax = cv?.getContext("2d");
    if (!cv || !ax) return;
    const reduce = window.matchMedia?.("(prefers-reduced-motion: reduce)").matches ?? false;
    let raf = 0, last = 0, t0 = 0, tint = 0;
    const FALL: RGB[] = [[224, 112, 58], [201, 194, 135], [86, 100, 179], [184, 90, 138]];

    const spot = (s: { x: number; y: number; fx: number; fy: number; ph: number }, at: number) => [
      s.x + 0.1 * Math.sin(at * s.fx * 9 + s.ph) + 0.04 * Math.sin(at * s.fy * 17 + s.ph * 2),
      s.y + 0.08 * Math.cos(at * s.fy * 8 + s.ph) + 0.03 * Math.sin(at * s.fx * 13),
    ] as const;

    const skyFrame = (dt: number) => {
      const tod = sunTod(state.current.sun), s = SKY[tod][state.current.weather], ts = TASTE[tod];
      t0 += dt * 0.00004 * s.speed;
      const W = Math.max(2, Math.round(window.innerWidth / 10)), H = Math.max(2, Math.round(window.innerHeight / 10));
      if (cv.width !== W || cv.height !== H) { cv.width = W; cv.height = H; }
      const ps = usePlayer.getState();
      const playing = ps.playing && ps.index >= 0;
      tint += ((playing ? 1 : 0) - tint) * (1 - Math.exp(-dt / 1400));
      const pal = image(ps.queue[ps.index]?.coverImageId)?.palette;
      const taste = state.current.taste;
      const tc: RGB[] = [rgb(pal?.accent?.light ?? pal?.vibrant, FALL[0]!), rgb(pal?.vibrant ?? pal?.dominant, FALL[2]!)];
      ax.clearRect(0, 0, W, H);
      ax.globalCompositeOperation = "lighter";
      const draw = (x: number, y: number, r: number, c: RGB, a: number) => {
        const g = ax.createRadialGradient(x * W, y * H, 0, x * W, y * H, r * W);
        g.addColorStop(0, `rgba(${c[0]},${c[1]},${c[2]},${Math.min(1, a)})`);
        g.addColorStop(1, `rgba(${c[0]},${c[1]},${c[2]},0)`);
        ax.fillStyle = g;
        ax.fillRect(0, 0, W, H);
      };
      SPOTS.forEach((sp, i) => { const [x, y] = spot(sp, t0); draw(x, y, sp.r, s.c[i]!, 0.36 * s.bright); });
      if (s.sun) draw(s.sun.x, s.sun.y, s.sun.r, s.sun.c, 0.8 * s.sun.a * s.bright);
      TSPOTS.forEach((sp, i) => {
        const [x, y] = spot(sp, t0);
        const base = rgb(taste[i * 2], FALL[i * 2]!);
        const c = base.map((v, k) => v + (tc[i]![k]! - v) * tint) as RGB;
        draw(x, y, sp.r, tone(c, ts.sat + 0.25 * tint, ts.lum), (0.2 + 0.14 * tint) * s.bright);
      });
      if (s.veil) { ax.globalCompositeOperation = "source-over"; ax.fillStyle = `rgba(165,170,180,${s.veil})`; ax.fillRect(0, 0, W, H); }
      // the sky lives in the top half: fade it out towards the floor
      ax.globalCompositeOperation = "destination-in";
      const m = ax.createLinearGradient(0, 0, 0, H);
      m.addColorStop(0, "rgba(0,0,0,1)"); m.addColorStop(0.3, "rgba(0,0,0,.85)"); m.addColorStop(0.52, "rgba(0,0,0,.35)"); m.addColorStop(0.74, "rgba(0,0,0,0)");
      ax.fillStyle = m;
      ax.fillRect(0, 0, W, H);
      ax.globalCompositeOperation = "source-over";
    };

    const frame = (now: number) => {
      raf = 0;
      const dt = last ? Math.min(50, now - last) : 16;
      last = now;
      skyFrame(dt);
      raf = requestAnimationFrame(frame);
    };
    if (reduce) { skyFrame(16); return; } // one still frame
    raf = requestAnimationFrame(frame);
    return () => { if (raf) cancelAnimationFrame(raf); };
  }, []);

  return (
    <>
      <div className={css.ground} aria-hidden>
        <canvas ref={sky} className={css.sky} />
        <div className={css.grain} />
        <div className={css.shade} />
      </div>
      {/* «Снег и дождь» off (the settings): the sky keeps the weather's colour, nothing falls */}
      <Falling kind={precip && (weather === "rain" || weather === "snow") ? weather : "none"} />
    </>
  );
}
