// node serve.mjs → http://localhost:4854 (this computer only; ranges, so the audio can seek)
import http from "node:http"; import fs from "node:fs"; import path from "node:path";
const root = import.meta.dirname, T = { ".html": "text/html; charset=utf-8", ".js": "text/javascript; charset=utf-8", ".webp": "image/webp", ".css": "text/css; charset=utf-8", ".mp3": "audio/mpeg" };
http.createServer((q, r) => {
  const f = path.join(root, path.normalize(decodeURIComponent(q.url.split("?")[0])).replace(/^[\\/]+$/, "index.html"));
  if (!f.startsWith(root) || !fs.existsSync(f) || !fs.statSync(f).isFile()) { r.writeHead(404).end(); return; }
  const n = fs.statSync(f).size, m = /bytes=(\d+)-(\d*)/.exec(q.headers.range ?? ""), h = { "Content-Type": T[path.extname(f)] ?? "application/octet-stream", "Accept-Ranges": "bytes", "Cache-Control": "no-store" };
  if (!m) { r.writeHead(200, { ...h, "Content-Length": n }); fs.createReadStream(f).pipe(r); return; }
  const a = +m[1], b = Math.min(n - 1, m[2] ? +m[2] : n - 1); r.writeHead(206, { ...h, "Content-Length": b - a + 1, "Content-Range": `bytes ${a}-${b}/${n}` }); fs.createReadStream(f, { start: a, end: b }).pipe(r);
}).listen(4854, "127.0.0.1", () => console.log("http://localhost:4854"));
