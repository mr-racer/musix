import { describe, expect, it, vi } from "vitest";
import { FieldView, placeOf, readField, type FieldPart, type SoundField } from "./field";

const FPS = 20, N = 20 * 60;
const part = (k: string, y: number, lanes: [number, number][], over: Partial<FieldPart> = {}): FieldPart =>
  ({ k, key: k, label: k, sure: true, y, zones: [0, 0, 1, 0, 0], since: 0, lanes, hits: [], ...over });
/** Every part lit while its lanes stand, all of it in `zone`. */
function song(parts: FieldPart[], zone = 2): SoundField {
  const light = new Uint8Array(parts.length * 6 * N);
  parts.forEach((p, i) => {
    for (const [a, b] of p.lanes) light.fill(200, i * 6 * N + a * FPS, i * 6 * N + b * FPS);
    light.fill(255, (i * 6 + 1 + zone) * N, (i * 6 + 2 + zone) * N);
  });
  return { fps: FPS, n: N, parts, light };
}
/** A canvas that writes down the strokes and the words. */
function canvas(width = 440, height = 420) {
  const strokes: { x: number; y: number; h: number; alpha: number }[] = [], words: { text: string; y: number }[] = [];
  const g = {
    globalAlpha: 1, font: "", fillStyle: "", strokeStyle: "",
    roundRect(x: number, y: number, _w: number, h: number) { strokes.push({ x, y: y + h / 2, h, alpha: g.globalAlpha }); },
    fillText(text: string, _x: number, y: number) { words.push({ text, y }); },
    measureText: (t: string) => ({ width: t.length * 8 }),
    createLinearGradient: () => ({ addColorStop() {} }),
    setTransform() {}, clearRect() { strokes.length = 0; words.length = 0; }, fillRect() {}, beginPath() {}, fill() {}, stroke() {},
    save() {}, restore() {}, translate() {}, scale() {},
  };
  return { el: { clientWidth: width, clientHeight: height, width: 0, height: 0, getContext: () => g } as unknown as HTMLCanvasElement, strokes, words };
}
vi.stubGlobal("window", { devicePixelRatio: 1 });
vi.stubGlobal("Path2D", class {});
function view(f: SoundField, c = canvas()) {
  const v = new FieldView(c.el, f, false, "sans-serif");
  v.size();
  return { v, ...c, at: (t: number, still = false) => { v.move(t, 16, still); v.draw(); } };
}

describe("the sound field", () => {
  it("reads the packed file, whatever the names hold", () => {
    const head = { fps: 20, n: 2, parts: [part("vocals", 0.5, [[0, 1]], { label: "голос" })] };
    const line = new TextEncoder().encode(JSON.stringify(head) + "\n");
    const raw = new Uint8Array([...line, 10, 9, 8, 7, 6, 5, 4, 3, 2, 1, 0, 10]);
    const f = readField(raw);
    expect(f.parts[0]!.label).toBe("голос");
    expect([...f.light]).toEqual([10, 9, 8, 7, 6, 5, 4, 3, 2, 1, 0, 10]);
  });

  it("shows a part exactly while its lane stands, high above low", () => {
    const { at, words } = view(song([part("bass", 0.1, [[0, 60]]), part("vocals", 0.6, [[10, 20]])]));
    at(5);
    expect(words.map((w) => w.text)).toEqual(["bass"]);
    at(15);
    const y = Object.fromEntries(words.map((w) => [w.text, w.y]));
    expect(y.vocals).toBeLessThan(y.bass!);
    at(30);
    expect(words.map((w) => w.text)).toEqual(["bass"]);
  });

  it("keeps two parts together in the middle and nine from overlapping", () => {
    const two = view(song([part("bass", 0.1, [[0, 60]]), part("vocals", 0.9, [[0, 60]])]));
    two.at(5);
    const [a, b] = two.words.map((w) => w.y);
    expect(Math.abs(a! - b!)).toBeLessThanOrEqual(89);
    expect(Math.abs((a! + b!) / 2 - (62 + 324 / 2))).toBeLessThan(2);
    const nine = view(song(Array.from({ length: 9 }, (_, i) => part(`p${i}`, i / 9, [[0, 60]]))));
    nine.at(5);
    const ys = nine.words.map((w) => w.y).sort((p, q) => p - q);
    expect(ys).toHaveLength(9);
    for (let i = 1; i < 9; i++) expect(ys[i]! - ys[i - 1]!).toBeGreaterThan(24);
    expect(ys[0]!).toBeGreaterThan(40);
    expect(ys[8]!).toBeLessThan(420 - 16);
  });

  it("draws the sound where it is heard", () => {
    for (const [zone, side] of [[0, -1], [2, 0], [4, 1]] as const) {
      const { at, strokes } = view(song([part("guitar", 0.5, [[0, 60]])], zone));
      at(5);
      const top = strokes.reduce((p, q) => (q.h > p.h ? q : p)), mid = (166 + 440 - 6) / 2;
      expect(Math.sign(Math.round((top.x - mid) / 40)) + 0).toBe(side);
      expect(top.h).toBeGreaterThan(20);
    }
  });

  it("lifts a drum on its hit and comes to rest when paused", () => {
    const f = song([part("snare", 0.5, [[0, 60]], { hits: [[5.01, 1]] })]);
    const { v, at, strokes } = view(f);
    at(4.9); at(5);
    const before = Math.max(...strokes.map((s) => s.h));
    at(5.016);
    expect(Math.max(...strokes.map((s) => s.h))).toBeGreaterThan(before * 1.2);
    let left = 600;
    while (left && v.move(5.016, 16)) left--;
    expect(left).toBeGreaterThan(400);
  });

  it("stands still for reduced motion", () => {
    const { at, strokes } = view(song([part("snare", 0.5, [[0, 60]], { hits: [[5.01, 1]] })]));
    at(5, true);
    const a = strokes.map((s) => s.h);
    at(5.016, true);
    expect(strokes.map((s) => s.h)).toEqual(a);
  });

  it("names the side it hears, and never calls a wide sound centred", () => {
    expect(placeOf([1, 0, 0, 0, 0])).toBe("слева");
    expect(placeOf([0, 0, 0.2, 0.4, 0.4])).toBe("справа");
    expect(placeOf([0.1, 0.1, 0.6, 0.1, 0.1])).toBe("по центру");
    expect(placeOf([0.3, 0.1, 0.2, 0.1, 0.3])).toBe("широко");
  });
});
