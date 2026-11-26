"""Build the phone library review. Data, pictures and outputs stay outside Git.

usage: python3 build.py [--data DIR]
  DIR/data.json and DIR/img/* are what bake.py wrote (the frozen v1 snapshot of 2026-10-01).
  Writes DIR/index.html: fonts, icons, data and code inlined; the pictures stay files next to it
  (img/*.webp), loaded lazily as the app loads them. Serve DIR (python3 -m http.server) or open it from disk.
"""
from pathlib import Path
import argparse
import base64
import json
import re

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[3]
SNAP = Path('/mnt/data/musix-snapshots/2026-11-26-android-library-review')
parser = argparse.ArgumentParser()
parser.add_argument('--data', type=Path, default=SNAP)
args = parser.parse_args()

LATIN = 'U+0000-00FF,U+0131,U+0152-0153,U+02BB-02BC,U+02C6,U+02DA,U+02DC,U+2000-206F,U+20AC,U+2122,U+2191,U+2193,U+2212,U+2215,U+FEFF,U+FFFD'
CYR = 'U+0400-052F,U+2DE0-2DFF,U+A640-A69F'


def fonts():
    rules = []
    faces = [('Geist', 'geist', [(400, 'normal'), (500, 'normal'), (600, 'normal'), (700, 'normal')]),
             ('Noto Sans', 'noto-sans', [(400, 'normal'), (600, 'normal')]),
             ('JetBrains Mono', 'jetbrains-mono', [(400, 'normal'), (500, 'normal')])]
    for family, stem, variants in faces:
        for weight, style in variants:
            for subset, cps in (('latin', LATIN), ('cyrillic', CYR)):
                path = ROOT / f'web/node_modules/@fontsource/{stem}/files/{stem}-{subset}-{weight}-{style}.woff2'
                if not path.is_file():
                    continue
                data = base64.b64encode(path.read_bytes()).decode()
                rules.append(f"@font-face{{font-family:'{family}';font-style:{style};font-weight:{weight};font-display:block;"
                             f"src:url(data:font/woff2;base64,{data}) format('woff2');unicode-range:{cps}}}")
    return '\n'.join(rules)


def icons():
    defs = {}
    for line in (ROOT / 'web/src/ui/icons.tsx').read_text().splitlines():
        m = re.match(r'\s+(\w+): \{ d: (\[.*\]), w: ([\d.]+), fill: (\[.*\]) \},?$', line)
        if m:
            defs[m[1]] = dict(d=json.loads(m[2]), w=float(m[3]), fill=json.loads(m[4]))
    return defs


data = (args.data / 'data.json').read_text()
css = fonts() + '\n' + (HERE / 'kit.css').read_text() + '\n' + (HERE / 'library.css').read_text()
script = '(()=>{\n"use strict";\nconst DATA=' + data + ';\nconst ICONS=' + json.dumps(icons()) + ';\n'
for name in ('kit.js', 'haptics.js', 'library.js', 'stats.js', 'review.js'):
    script += f'\n/* ---- {name} ---- */\n' + (HERE / name).read_text()
script += '\n})();'
page = (HERE / 'review.html').read_text().replace('/* INLINE_CSS */', css)
page = page.replace('<!-- PHONE -->', (HERE / 'phone.html').read_text())
page = page.replace('/* INLINE_JS */', script.replace('</script', '<\\/script'))
out = args.data / 'index.html'
out.write_text(page)
print(f'Built {out} ({out.stat().st_size:,} bytes)')
