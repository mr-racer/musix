"""Builds the sound-field mock (README.md): measured fields + covers + audio → one folder.
Run on the dev host: /mnt/data/envs/musix-emb/bin/python build.py [--no-audio]"""
import base64, io, json, os, re, shutil, subprocess, sys
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
import numpy as np
from PIL import Image
HERE = Path(__file__).parent; REPO = HERE.parents[2]
OUT = Path("/mnt/data/musix-snapshots/2026-12-26-sound-field"); MEDIA = Path("/mnt/data/musix-v2-prod/media/i")
sys.dont_write_bytecode = True; sys.path[:0] = [str(HERE), str(REPO / "server/src"), str(REPO / "sound/src")]
from musix.contexts.sound import words as W  # noqa: E402
import lanes as LN  # noqa: E402
ORDER = ["Million and One", "Sultans of Swing", "All of the Lights", "Power", "Stronger", "How Many More Times", "Jay Z Blue", "Everything I Am", "Flashing Lights"]
HITS = {"kick", "snare", "toms", "hh", "cym"}
SYNTH_SURE = 0.10  # dense tags: under it the "other" stem is not called «синты», it is only described

def neutral(p):
    if p["k"] in HITS: return ("perc", "звонкая перкуссия" if p["y"] >= .6 else "перкуссия")
    return ("sound", "высокий звук" if p["y"] >= .6 else "средний звук" if p["y"] >= .33 else "низкий звук")

def name(p, stage, synth):
    k = p["k"]; s = stage.get("hats" if k in ("hh", "cym") else k)
    if k == "vocals": return ("voice", "голос")
    if k == "cym": return ("cymbals", "тарелки") if s else neutral(p)
    if k == "hh": return ("hihat", "хай-хэт") if s else neutral(p)
    if not s: return neutral(p)
    if k == "other" and s["names"] == ["synths"] and synth < SYNTH_SURE: return neutral(p)
    return (s["names"][0], " и ".join(W.NAMES[n] for n in s["names"]))

def thumb(f):
    im = Image.open(f).convert("RGB").resize((96, 96), Image.LANCZOS); b = io.BytesIO(); im.save(b, "WEBP", quality=80); return "data:image/webp;base64," + base64.b64encode(b.getvalue()).decode()

def main():
    raw = [json.loads(f.read_text()) for f in (OUT / "raw").glob("*.json")]
    raw.sort(key=lambda s: next(i for i, o in enumerate(ORDER) if s["title"].startswith(o)))
    synth = json.loads((OUT / "synth.json").read_text())
    gone = [r for r in json.loads((OUT / "phantoms.json").read_text()) if r["out"]]
    (OUT / "songs").mkdir(exist_ok=True); (OUT / "audio").mkdir(exist_ok=True)
    lab = lambda k: dict(key=k, label=W.NAMES.get(k, k)) if k else None
    idx = []
    for s in raw:
        key = s["tid"].replace("-", "")[:10]; st = {x["stem"]: x for x in s["stage"]}
        D = np.frombuffer(base64.b64decode(s["data"]), np.uint8).reshape(s["n"], len(s["parts"]), 6).copy()
        for i, p in enumerate(s["parts"]):  # leaks of the separation (phantoms.py) are taken out of the light and of the presence
            for r in gone:
                if r["song"] == key and r["k"] == p["k"]:
                    D[max(0, int(r["a"] * s["fps"]) - 1): int(r["b"] * s["fps"]) + 2, i, 0] = 0
                    p["segs"] = [g for g in p["segs"] if g[1] <= r["a"] or g[0] >= r["b"]]; p["hits"] = [h for h in p["hits"] if not r["a"] - .1 <= h[0] <= r["b"] + .1]
            p["sec"] = round(sum(y - x for x, y in p["segs"]), 1)
        keep = [i for i, p in enumerate(s["parts"]) if p["sec"] >= 3.5 and p["lvl"] > (-28 if p["k"] == "toms" else -34)]
        parts = []
        for i in keep:
            p = s["parts"][i]; p["key"], p["label"] = name(p, st, synth.get(key, 0)); p["sure"] = p["key"] not in ("perc", "sound"); parts.append(p)
        parts, E = LN.join(parts, D[:, keep].copy(), s["fps"]); LN.lanes(parts, E, s["fps"], float(s["dur"]))
        stay = [i for i, p in enumerate(parts) if p["lanes"]]; parts, E = [parts[i] for i in stay], E[:, stay]
        few, F = LN.fold(parts, E); LN.lanes(few, F, s["fps"], float(s["dur"]))
        img = MEDIA / s["cover"][:2] / s["cover"]; f = next((img / f"{z}.webp" for z in ("640", "600", "512", "1024", "1000", "300") if (img / f"{z}.webp").exists()), None) or sorted(img.glob("*.webp"))[-1]
        track = dict(ratings=dict(tech=s["tech"], space=s["space"], odd=s["odd"], facets=s["facets"]), hasStage=True, signature=s["sig"], moments=[],
            stage=[dict(stem=x["stem"], name=dict(key=x["names"][0], label=" и ".join(W.NAMES[n] for n in x["names"])), entries=x["entries"]) for x in s["stage"]],
            stems=[], instruments=[lab(x) for x in s["instruments"]], echo=lab(s["echo"]), width=lab(s["width"]), pace=lab(s["pace"]), feel=lab(s["feel"]),
            drums=dict(key=s["drums"], label="") if s["drums"] else None, vocals=lab(s["vocals"]), sections=s["sections"])
        o = dict(id=key, title=s["title"], artist=s["artist"], album=s["album"], year=s["y_"] and int(s["y_"]), dur=float(s["dur"]), fps=s["fps"], n=s["n"], parts=parts,
            data=base64.b64encode(E.tobytes()).decode(), phone=dict(parts=few, data=base64.b64encode(F.tobytes()).decode()), old=s["old"].replace("\n", ""), track=track, cover="data:image/webp;base64," + base64.b64encode(f.read_bytes()).decode())
        (OUT / "songs" / f"{key}.js").write_text(f"MX.got({json.dumps(o, ensure_ascii=False)})")
        idx.append(dict(id=key, title=re.sub(r" \((ft|feat).*", "", s["title"], flags=re.I), artist=s["artist"], thumb=thumb(f)))
        print(s["title"], "|", ", ".join(("" if p["sure"] else "~") + p["label"] for p in sorted(parts, key=lambda p: -p["y"])))
    if "--no-audio" not in sys.argv:
        def enc(s):
            dst = OUT / "audio" / f"{s['tid'].replace('-', '')[:10]}.m4a"
            if not dst.exists(): subprocess.run(["ffmpeg", "-v", "error", "-y", "-i", s["path"], "-vn", "-map", "0:a:0", "-ac", "2", "-c:a", "aac", "-b:a", "192k", "-movflags", "+faststart", str(dst)], check=True)
        with ThreadPoolExecutor(3) as ex: list(ex.map(enc, raw))
    fd = REPO / "web/node_modules/@fontsource"; css = ""
    for fam, pkg, ws in (("Geist", "geist", (400, 500, 600)), ("JBM", "jetbrains-mono", (500,)), ("Noto", "noto-sans", (400,))):
        for w in ws:
            for sub, rng in (("latin", "U+0000-00FF,U+2000-206F"), ("cyrillic", "U+0301,U+0400-045F,U+0490-0491,U+04B0-04B1,U+2116")):
                f = base64.b64encode((fd / pkg / f"files/{pkg}-{sub}-{w}-normal.woff2").read_bytes()).decode()
                css += f"@font-face{{font-family:{fam};font-weight:{w};src:url(data:font/woff2;base64,{f}) format('woff2');unicode-range:{rng}}}"
    html = (HERE / "index.html").read_text().replace("/*FONTS*/", css).replace("/*INDEX*/[]", json.dumps(idx, ensure_ascii=False))
    (OUT / "index.html").write_text(html)
    for f in ("field.js", "app.js"): shutil.copyfile(HERE / f, OUT / f)
main()
