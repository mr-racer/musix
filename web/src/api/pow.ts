/** Fast browser Proof-of-Work challenge solver for open public registration.
 *  Pre-encodes `<token>:` once and solves inside an inline Web Worker with
 *  zero-allocation multi-block SHA-256 (`worker-src 'self' blob:` allowed by CSP). */

const WORKER_SRC = `
var K=new Int32Array([
  0x428a2f98,0x71374491,0xb5c0fbcf,0xe9b5dba5,0x3956c25b,0x59f111f1,0x923f82a4,0xab1c5ed5,
  0xd807aa98,0x12835b01,0x243185be,0x550c7dc3,0x72be5d74,0x80deb1fe,0x9bdc06a7,0xc19bf174,
  0xe49b69c1,0xefbe4786,0x0fc19dc6,0x240ca1cc,0x2de92c6f,0x4a7484aa,0x5cb0a9dc,0x76f988da,
  0x983e5152,0xa831c66d,0xb00327c8,0xbf597fc7,0xc6e00bf3,0xd5a79147,0x06ca6351,0x14292967,
  0x27b70a85,0x2e1b2138,0x4d2c6dfc,0x53380d13,0x650a7354,0x766a0abb,0x81c2c92e,0x92722c85,
  0xa2bfe8a1,0xa81a664b,0xc24b8b70,0xc76c51a3,0xd192e819,0xd6990624,0xf40e3585,0x106aa070,
  0x19a4c116,0x1e376c08,0x2748774c,0x34b0bcb5,0x391c0cb3,0x4ed8aa4a,0x5b9cca4f,0x682e6ff3,
  0x748f82ee,0x78a5636f,0x84c87814,0x8cc70208,0x90befffa,0xa4506ceb,0xbef9a3f7,0xc67178f2
]);
var W=new Int32Array(64);
var BUF=new Uint8Array(256);

function solveSync(token, difficulty) {
  var prefix = token + ":";
  var enc = new TextEncoder().encode(prefix);
  var pLen = enc.length;
  BUF.set(enc, 0);
  var shift = 32 - difficulty;
  for (var n = 0; ; n++) {
    var ns = n.toString(36);
    var nLen = ns.length;
    for (var i = 0; i < nLen; i++) BUF[pLen + i] = ns.charCodeAt(i);
    var total = pLen + nLen;
    var padded = ((total + 9 + 63) >> 6) << 6;
    BUF.fill(0, total, padded);
    BUF[total] = 0x80;
    var bits = total * 8;
    BUF[padded - 4] = (bits >>> 24) & 0xff;
    BUF[padded - 3] = (bits >>> 16) & 0xff;
    BUF[padded - 2] = (bits >>> 8) & 0xff;
    BUF[padded - 1] = bits & 0xff;

    var h0 = 0x6a09e667|0, h1 = 0xbb67ae85|0, h2 = 0x3c6ef372|0, h3 = 0xa54ff53a|0;
    var h4 = 0x510e527f|0, h5 = 0x9b05688c|0, h6 = 0x1f83d9ab|0, h7 = 0x5be0cd19|0;

    for (var off = 0; off < padded; off += 64) {
      for (var i = 0; i < 16; i++) {
        var j = off + (i << 2);
        W[i] = (BUF[j] << 24) | (BUF[j+1] << 16) | (BUF[j+2] << 8) | BUF[j+3];
      }
      for (var i = 16; i < 64; i++) {
        var x = W[i - 15], y = W[i - 2];
        var s0 = ((x >>> 7) | (x << 25)) ^ ((x >>> 18) | (x << 14)) ^ (x >>> 3);
        var s1 = ((y >>> 17) | (y << 15)) ^ ((y >>> 19) | (y << 13)) ^ (y >>> 10);
        W[i] = (W[i - 16] + s0 + W[i - 7] + s1) | 0;
      }
      var a = h0, b = h1, c = h2, d = h3, e = h4, f = h5, g = h6, h = h7;
      for (var i = 0; i < 64; i++) {
        var S1 = ((e >>> 6) | (e << 26)) ^ ((e >>> 11) | (e << 21)) ^ ((e >>> 25) | (e << 7));
        var ch = (e & f) ^ ((~e) & g);
        var t1 = (h + S1 + ch + K[i] + W[i]) | 0;
        var S0 = ((a >>> 2) | (a << 30)) ^ ((a >>> 13) | (a << 19)) ^ ((a >>> 22) | (a << 10));
        var maj = (a & b) ^ (a & c) ^ (b & c);
        var t2 = (S0 + maj) | 0;
        h = g; g = f; f = e; e = (d + t1) | 0;
        d = c; c = b; b = a; a = (t1 + t2) | 0;
      }
      h0 = (h0 + a) | 0; h1 = (h1 + b) | 0; h2 = (h2 + c) | 0; h3 = (h3 + d) | 0;
      h4 = (h4 + e) | 0; h5 = (h5 + f) | 0; h6 = (h6 + g) | 0; h7 = (h7 + h) | 0;
    }

    if (difficulty <= 0 || (shift > 0 ? (h0 >>> shift) === 0 : (h0 | 0) === 0)) {
      return ns;
    }
  }
}

self.onmessage = function(ev) {
  var d = ev.data;
  self.postMessage(solveSync(d.token, d.difficulty));
};
`;

const K = new Int32Array([
  0x428a2f98, 0x71374491, 0xb5c0fbcf, 0xe9b5dba5, 0x3956c25b, 0x59f111f1, 0x923f82a4, 0xab1c5ed5,
  0xd807aa98, 0x12835b01, 0x243185be, 0x550c7dc3, 0x72be5d74, 0x80deb1fe, 0x9bdc06a7, 0xc19bf174,
  0xe49b69c1, 0xefbe4786, 0x0fc19dc6, 0x240ca1cc, 0x2de92c6f, 0x4a7484aa, 0x5cb0a9dc, 0x76f988da,
  0x983e5152, 0xa831c66d, 0xb00327c8, 0xbf597fc7, 0xc6e00bf3, 0xd5a79147, 0x06ca6351, 0x14292967,
  0x27b70a85, 0x2e1b2138, 0x4d2c6dfc, 0x53380d13, 0x650a7354, 0x766a0abb, 0x81c2c92e, 0x92722c85,
  0xa2bfe8a1, 0xa81a664b, 0xc24b8b70, 0xc76c51a3, 0xd192e819, 0xd6990624, 0xf40e3585, 0x106aa070,
  0x19a4c116, 0x1e376c08, 0x2748774c, 0x34b0bcb5, 0x391c0cb3, 0x4ed8aa4a, 0x5b9cca4f, 0x682e6ff3,
  0x748f82ee, 0x78a5636f, 0x84c87814, 0x8cc70208, 0x90befffa, 0xa4506ceb, 0xbef9a3f7, 0xc67178f2,
]);

async function solveOnMainThread(token: string, difficulty: number): Promise<string> {
  const buf = new Uint8Array(256);
  const w = new Int32Array(64);
  const enc = new TextEncoder().encode(`${token}:`);
  const pLen = enc.length;
  buf.set(enc, 0);
  const shift = 32 - difficulty;
  const yieldSlice = () => new Promise<void>((res) => setTimeout(res, 0));

  for (let n = 0; ; n++) {
    const ns = n.toString(36);
    const nLen = ns.length;
    for (let i = 0; i < nLen; i++) buf[pLen + i] = ns.charCodeAt(i);
    const total = pLen + nLen;
    const padded = ((total + 9 + 63) >> 6) << 6;
    buf.fill(0, total, padded);
    buf[total] = 0x80;
    const bits = total * 8;
    buf[padded - 4] = (bits >>> 24) & 0xff;
    buf[padded - 3] = (bits >>> 16) & 0xff;
    buf[padded - 2] = (bits >>> 8) & 0xff;
    buf[padded - 1] = bits & 0xff;

    let h0 = 0x6a09e667 | 0, h1 = 0xbb67ae85 | 0, h2 = 0x3c6ef372 | 0, h3 = 0xa54ff53a | 0;
    let h4 = 0x510e527f | 0, h5 = 0x9b05688c | 0, h6 = 0x1f83d9ab | 0, h7 = 0x5be0cd19 | 0;

    for (let off = 0; off < padded; off += 64) {
      for (let i = 0; i < 16; i++) {
        const j = off + (i << 2);
        w[i] = (buf[j]! << 24) | (buf[j + 1]! << 16) | (buf[j + 2]! << 8) | buf[j + 3]!;
      }
      for (let i = 16; i < 64; i++) {
        const x = w[i - 15]!, y = w[i - 2]!;
        const s0 = ((x >>> 7) | (x << 25)) ^ ((x >>> 18) | (x << 14)) ^ (x >>> 3);
        const s1 = ((y >>> 17) | (y << 15)) ^ ((y >>> 19) | (y << 13)) ^ (y >>> 10);
        w[i] = (w[i - 16]! + s0 + w[i - 7]! + s1) | 0;
      }
      let a = h0, b = h1, c = h2, d = h3, e = h4, f = h5, g = h6, h = h7;
      for (let i = 0; i < 64; i++) {
        const S1 = ((e >>> 6) | (e << 26)) ^ ((e >>> 11) | (e << 21)) ^ ((e >>> 25) | (e << 7));
        const ch = (e & f) ^ (~e & g);
        const t1 = (h + S1 + ch + K[i]! + w[i]!) | 0;
        const S0 = ((a >>> 2) | (a << 30)) ^ ((a >>> 13) | (a << 19)) ^ ((a >>> 22) | (a << 10));
        const maj = (a & b) ^ (a & c) ^ (b & c);
        const t2 = (S0 + maj) | 0;
        h = g; g = f; f = e; e = (d + t1) | 0;
        d = c; c = b; b = a; a = (t1 + t2) | 0;
      }
      h0 = (h0 + a) | 0; h1 = (h1 + b) | 0; h2 = (h2 + c) | 0; h3 = (h3 + d) | 0;
      h4 = (h4 + e) | 0; h5 = (h5 + f) | 0; h6 = (h6 + g) | 0; h7 = (h7 + h) | 0;
    }

    if (difficulty <= 0 || (shift > 0 ? (h0 >>> shift) === 0 : (h0 | 0) === 0)) {
      return ns;
    }
    if ((n & 4095) === 4095) await yieldSlice();
  }
}

function solveInWorker(token: string, difficulty: number): Promise<string> {
  if (typeof Worker === "undefined" || typeof Blob === "undefined" || typeof URL.createObjectURL !== "function") {
    return solveOnMainThread(token, difficulty);
  }
  return new Promise((resolve, reject) => {
    let url = "";
    let worker: Worker | null = null;
    try {
      url = URL.createObjectURL(new Blob([WORKER_SRC], { type: "text/javascript" }));
      worker = new Worker(url);
      worker.onmessage = (ev: MessageEvent<string>) => {
        worker?.terminate();
        URL.revokeObjectURL(url);
        resolve(ev.data);
      };
      worker.onerror = () => {
        worker?.terminate();
        URL.revokeObjectURL(url);
        void solveOnMainThread(token, difficulty).then(resolve, reject);
      };
      worker.postMessage({ token, difficulty });
    } catch {
      worker?.terminate();
      if (url) URL.revokeObjectURL(url);
      void solveOnMainThread(token, difficulty).then(resolve, reject);
    }
  });
}

export async function solveChallenge() {
  const started = Date.now();
  const r = await fetch("/api/v2/auth/challenge", { method: "POST", credentials: "same-origin" });
  if (!r.ok) throw new Error(`challenge HTTP ${r.status}`);
  const { token, difficulty, expiresIn } = (await r.json()) as { token: string; difficulty: number; expiresIn: number };
  const powNonce = await solveInWorker(token, difficulty);
  return { solution: { powToken: token, powNonce }, expiresAt: started + expiresIn * 1000 };
}
