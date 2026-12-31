import { describe, expect, it } from "vitest";
import { Pace } from "./weatherPace";
import { WeatherEngine, type Falling, type Place } from "./weatherEngine";

const FIELD: Place = { id: "find", x: 940, y: 340, w: 460, r: 24, deep: 9 };
const PLATE: Place = { id: "plate", x: 120, y: 742, w: 820, r: 20, deep: 11 };
const PLACES = [FIELD, PLATE];

function seeded(seed = 7) { let s = seed; return () => { s = (s * 1664525 + 1013904223) >>> 0; return s / 2 ** 32; }; }
function engine(kind: Falling) {
  const w = new WeatherEngine(seeded());
  w.kind = kind; w.W = 1440; w.H = 900;
  return w;
}
let clock = 0;
function run(w: WeatherEngine, seconds: number, each?: (i: number) => void, places = PLACES) {
  for (let i = 0; i < seconds * 60; i++) { w.place(places, { x: 176, y: 412, r: 56 }); each?.(i); w.step(1 / 60, (clock += 16)); }
}
const lying = (w: WeatherEngine, id: string) => w.surfaces.find((s) => s.id === id)!;
const sum = (a: Float32Array) => a.reduce((x, y) => x + y, 0);

describe("the home's weather", () => {
  it("keeps the snow within its depth, however long it falls", () => {
    const w = engine("snow");
    run(w, 240);
    for (const p of PLACES) {
      const h = lying(w, p.id).depth, max = Math.max(...h);
      expect(sum(h) / h.length).toBeGreaterThan(1.5);
      expect(max).toBeLessThan(p.deep * 1.35);
    }
  });

  it("never lets a flake vanish in sight", () => {
    const w = engine("snow");
    run(w, 5);
    for (let i = 0; i < 60 * 20; i++) {
      if (i === 600) w.kind = "none"; // the weather ends: what is in the air still comes down
      const before = w.fall.map((p) => ({ p, x: p.x, y: p.y }));
      run(w, 1 / 60);
      const now = new Set(w.fall);
      for (const { p, x, y } of before) {
        if (now.has(p) || y > w.H + 20 || x < -60 || x > w.W + 60) continue;
        expect(w.surfaces.some((s) => x > s.x - 3 && x < s.x + s.w + 3 && y > s.y - 24 && y < s.y + 24)).toBe(true);
      }
    }
  });

  it("is swept by the pointer, and the snow flies its way", () => {
    const w = engine("snow");
    run(w, 60);
    const s = lying(w, "find"), part = () => sum(s.depth.slice(120, 260)), was = part();
    run(w, 0.4, (i) => w.touch({ x: FIELD.x + 80 + i * 10, y: FIELD.y - 2 }, clock));
    expect(part()).toBeLessThan(was * 0.45);
    const flying = w.bits.filter((b) => b.snow);
    expect(flying.length).toBeGreaterThan(5);
    expect(flying.reduce((a, b) => a + b.vx, 0) / flying.length).toBeGreaterThan(20);
  });

  it("carries the snow over to a new width and ignores a jump of the layout", () => {
    const w = engine("snow");
    run(w, 60);
    const mean = () => { const h = lying(w, "find").depth; return sum(h) / h.length; }, was = mean(), bits = w.bits.length;
    run(w, 1 / 60, undefined, [{ ...FIELD, y: FIELD.y + 200, w: 380 }, PLATE]);
    expect(mean()).toBeCloseTo(was, 0);
    expect(w.bits.length).toBeLessThan(bits + 6);
  });

  it("breaks the rain into drops and beads that drip off the ends", () => {
    const w = engine("rain");
    let dripped = 0, beads = 0;
    run(w, 40, () => { dripped += w.drips.length; beads = Math.max(beads, lying(w, "plate")?.beads.length ?? 0); });
    expect(beads).toBeGreaterThan(5);
    expect(dripped).toBeGreaterThan(0);
  });

  it("melts and comes to rest, so the loop can sleep", () => {
    const w = engine("snow");
    run(w, 30);
    w.kind = "none";
    run(w, 75);
    expect(w.still).toBe(true);
  });
});

describe("the pace on a slow computer", () => {
  const feed = (p: Pace, gap: number, n = 40) => { for (let i = 0; i < n; i++) p.frame(gap); };
  it("keeps everything on a fast one", () => { const p = new Pace(); feed(p, 16.7, 900); expect(p.level).toBe(0); });
  it("does not take a page still loading for a slow computer", () => { const p = new Pace(); feed(p, 60, 110); feed(p, 16.7, 400); expect(p.level).toBe(0); });
  it("steps down while it helps", () => {
    const p = new Pace();
    feed(p, 40, 160); expect(p.level).toBe(1);
    feed(p, 28, 80); expect(p.level).toBe(2);
    feed(p, 17, 200); expect(p.level).toBe(2);
  });
  it("takes the step back when the screen itself is slow", () => { const p = new Pace(); feed(p, 33.3, 900); expect(p.level).toBe(0); });
});
