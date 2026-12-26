// node bundle.mjs → old.js: production's own scene and word functions, with the app's store and API stubbed
import { createRequire } from "node:module"; import { execSync } from "node:child_process"; import { mkdirSync, writeFileSync } from "node:fs"; import path from "node:path"; import { pathToFileURL } from "node:url";
const here = import.meta.dirname, repo = path.resolve(here, "../../.."), web = repo + "/web", out = "/mnt/data/musix-snapshots/2026-12-26-sound-field";
const viteReq = createRequire(createRequire(web + "/package.json").resolve("vite"));
const { rolldown } = await import(pathToFileURL(viteReq.resolve("rolldown")));
const REV = "6462db6", tmp = out + "/prod-src"; mkdirSync(tmp, { recursive: true });
for (const f of ["StageScene.tsx", "sound.ts", "glyphs.tsx"]) writeFileSync(`${tmp}/${f}`, execSync(`git -C ${repo} show ${REV}:web/src/player/${f}`));
const stub = { theme: "export const useTheme = () => 'dark';", client: "export const authed = async () => { throw new Error('mock'); };",
  engine: "import { create } from 'zustand'; export const usePlayer = create(() => ({ positionMs: 0, playing: false }));", css: "export default { scene: 'old-scene', canvas: 'old-canvas', sceneTop: 'old-top' };" };
const b = await rolldown({ input: here + "/old.tsx", platform: "browser", transform: { jsx: "react-jsx", define: { "process.env.NODE_ENV": '"production"' } },
  plugins: [{ name: "mx",
    async resolveId(id, from) {
      if (id.startsWith("@prod/")) return `${tmp}/${id.slice(6)}.${id.endsWith("sound") ? "ts" : "tsx"}`;
      const m = /(lib\/theme|api\/client|\/engine|\.module\.css)$/.exec(id);
      if (m && !id.includes("node_modules")) return "\0stub:" + (/theme/.test(id) ? "theme" : /client/.test(id) ? "client" : /css/.test(id) ? "css" : "engine");
      if (/^[a-z@]/.test(id) && from && !from.includes("node_modules")) return this.resolve(id, web + "/src/main.tsx", { skipSelf: true });
    },
    load(id) { if (id.startsWith("\0stub:")) return { code: stub[id.slice(6)], moduleType: "js" }; } }] });
await b.write({ file: out + "/old.js", format: "iife", minify: true });
console.log("old.js built from", REV);
