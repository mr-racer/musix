"""Bake the data of the phone library review from frozen, read-only sources.

usage: python3 bake.py OUT_DIR
  - the v1 snapshot of 2026-10-01 (metadata.db, opened read-only and immutable): the listening
    account's albums, artists, playlists, songs and its listen history (2026-07-11 … 2026-09-30);
  - v1's image tree (/mnt/data/lyrics-search/frontend/covers): covers and artist photos;
  - web/node_modules/flag-icons: 4x3 SVG flags of the artists' countries (MIT).
Nothing from prod, the database server or the API is read. Writes OUT_DIR/data.json and OUT_DIR/img/*.
Colours are measured from the pictures here only because the snapshot has no server palette.
"""
import base64
import collections
import datetime as dt
import hashlib
import io
import json
import re
import sqlite3
import sys
from pathlib import Path

from PIL import Image, ImageFilter

OUT = Path(sys.argv[1])
IMG = OUT / 'img'
IMG.mkdir(parents=True, exist_ok=True)
HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[3]
V1 = Path('/mnt/data/lyrics-search/frontend')
FLAGS = ROOT / 'web/node_modules/flag-icons/flags/4x3'
C = 'acct_c2b5b12d55d341feb0940929e5a12c0d'
TZ = dt.timedelta(hours=3)
TODAY = dt.date(2026, 9, 30)  # the snapshot's last day
db = sqlite3.connect('file:/mnt/data/musix-snapshots/2026-10-01/metadata.db?mode=ro&immutable=1', uri=True)

GENRE = {'rock': 'Рок', 'pop': 'Поп', 'hip-hop': 'Хип-хоп', 'hip hop': 'Хип-хоп', 'rap': 'Хип-хоп', 'r&b': 'R&B и соул',
         'r&b/soul': 'R&B и соул', 'soul': 'R&B и соул', 'electronic': 'Электроника', 'dance': 'Электроника',
         'alternative': 'Альтернатива', 'indie': 'Альтернатива', 'soundtrack': 'Саундтреки', 'nu-metal': 'Ню-метал', 'metal': 'Ню-метал'}


def genre(g):
    return GENRE.get((g or '').strip().lower(), 'Другое')


def cc(c):
    c = (c or '').strip().upper()
    return 'GB' if c == 'UK' else c if len(c) == 2 and c.isalpha() and c != 'NY' else None


def key(*parts):
    return hashlib.sha1('|'.join(parts).encode()).hexdigest()[:10]


def square(im, top=0.5):
    w, h = im.size
    if w > h:
        x = (w - h) // 2
        return im.crop((x, 0, x + h, h))
    if h > w:
        y = int((h - w) * top)
        return im.crop((0, y, w, y + w))
    return im


def save(im, name, px, q):
    im = im.resize((px, px), Image.LANCZOS) if im.width != px else im
    im.save(IMG / f'{name}.webp', 'WEBP', quality=q, method=5)


def tint(im):
    """the most telling colour of the picture (stands in for the server palette's vibrant / muted)"""
    q = im.resize((48, 48)).quantize(10, method=Image.Quantize.MEDIANCUT).convert('RGB')
    best, score, mean = (120, 110, 130), -1.0, im.resize((1, 1), Image.BOX).getpixel((0, 0))
    for n, (r, g, b) in q.getcolors(4096) or []:
        mx, mn = max(r, g, b), min(r, g, b)
        sat = (mx - mn) / (mx or 1)
        lum = (0.2126 * r + 0.7152 * g + 0.0722 * b) / 255
        s = sat * (0.25 + min(lum, 0.7)) * (n ** 0.35)
        if 0.1 < lum < 0.88 and s > score:
            best, score = (r, g, b), s
    hx = lambda c: '#%02x%02x%02x' % c
    return hx(best), hx(mean)


def sketch(im):
    """the 20 px sketch that shows while the real picture develops (a few hundred bytes)"""
    b = io.BytesIO()
    im.resize((20, 20), Image.LANCZOS).save(b, 'JPEG', quality=55)
    return 'data:image/jpeg;base64,' + base64.b64encode(b.getvalue()).decode()


pics = {}


def picture(path, prefix, top=0.5, big=640):
    if not path:
        return None
    src = V1 / path.lstrip('/')
    if not src.is_file():
        return None
    k = prefix + key(path)
    if k not in pics:
        try:
            im = square(Image.open(src).convert('RGB'), top)
        except Exception:
            return None
        save(im, k, 320, 74)
        save(im, k + 'L', min(big, max(320, im.width)), 80)
        acc, mean = tint(im)
        pics[k] = {'img': k, 'lq': sketch(im), 'acc': acc, 'mean': mean}
    return pics[k]


# ---- songs, plays, last listens ----
rows = db.execute("""select track_id, title, artist, artist_slugs, primary_artist_slug, album, year, genre, duration,
    cover_art_path, track_number, disc_number, created_at from track_metadata where collection_name=?""", (C,)).fetchall()
ev = db.execute("""select track_id, played_at, played_sec, skipped_early from playback_events
    where collection_name=? order by played_at""", (C,)).fetchall()
plays, last = collections.Counter(), {}
for tid, at, sec, sk in ev:
    if not sk:
        plays[tid] += 1
        last[tid] = at
names = {s: n for s, n in db.execute('select slug, name from artists')}
art_rows = {r[0]: r for r in db.execute('select slug, name, country_code, thumb_path from artists where collection_name=?', (C,))}

# ---- albums ----
by_album = collections.defaultdict(list)
for r in rows:
    if (r[5] or '').strip():
        by_album[r[5].strip()].append(r)
albums, album_of = [], {}
for title, rs in by_album.items():
    slug = collections.Counter(r[4] for r in rs if r[4]).most_common(1)
    slug = slug[0][0] if slug else None
    cov = next((p for p in (picture(r[9], 'a') for r in rs if r[9]) if p), None)
    rs.sort(key=lambda r: (r[11] or 1, r[10] or 999, r[1]))
    aid = 'al' + key(title, slug or '')
    years = [r[6] for r in rs if r[6]]
    p = sum(plays[r[0]] for r in rs)
    lasts = [last[r[0]] for r in rs if r[0] in last]
    g = collections.Counter(genre(r[7]) for r in rs)
    gg = sorted(g.items(), key=lambda x: (-x[1], x[0] == 'Другое'))[0][0]
    albums.append({
        'id': aid, 't': title, 'ar': names.get(slug) or rs[0][2], 'arId': slug, 'y': min(years) if years else None,
        'g': gg, 'n': len(rs), 'ms': int(sum((r[8] or 0) for r in rs) * 1000), 'add': min(r[12] for r in rs if r[12])[:10],
        'p': p, 'last': max(lasts)[:10] if lasts else None, 'heard': sum(plays[r[0]] > 0 for r in rs),
        'img': cov and cov['img'], 'lq': cov and cov['lq'], 'acc': cov['acc'] if cov else None, 'mean': cov['mean'] if cov else None,
        'tr': [[r[0], r[1], round(r[8] or 0), plays[r[0]]] for r in rs],
    })
    for r in rs:
        album_of[r[0]] = aid

# ---- artists: three songs or an album of their own, as the web wall ----
n_tr, own = collections.Counter(), collections.Counter()
for r in rows:
    for s in set(json.loads(r[3] or '[]') or ([r[4]] if r[4] else [])):
        n_tr[s] += 1
for a in albums:
    if a['arId']:
        own[a['arId']] += 1
artists = []
for slug, (_, name, c, th) in art_rows.items():
    if n_tr[slug] < 3 and not own[slug]:
        continue
    ph = picture(th, 'r', top=0.22, big=720)
    ap = sum(plays[r[0]] for r in rows if r[4] == slug)
    lasts = [last[r[0]] for r in rows if r[4] == slug and r[0] in last]
    artists.append({'id': slug, 'name': name, 'n': n_tr[slug], 'al': own[slug], 'p': ap, 'last': max(lasts)[:10] if lasts else None,
                    'cc': cc(c), 'img': ph and ph['img'], 'lq': ph and ph['lq'], 'acc': ph['acc'] if ph else None, 'mean': ph['mean'] if ph else None})

# ---- playlists ----
lists = []
cover_of = {r[0]: r[9] for r in rows}
for pid, name, upd in db.execute('select id, name, updated_at from playlists where collection_name=? order by updated_at desc', (C,)):
    ts = [t for (t,) in db.execute('select track_id from playlist_tracks where playlist_id=? order by position', (pid,))]
    cs = []
    for t in ts:
        p = picture(cover_of.get(t), 'a')
        if p and p['img'] not in [c['img'] for c in cs]:
            cs.append(p)
        if len(cs) == 4:
            break
    lists.append({'id': str(pid), 'name': name, 'n': len(ts), 'upd': (upd or '')[:10], 'c': [c['img'] for c in cs],
                  'tint': cs[0]['mean'] if cs else '#2a2a32', 'tr': [t for t in ts if t in album_of][:40]})

# ---- the statistics (the web's StatsOut, from the same history) ----
T = {r[0]: r for r in rows}
evs = [(tid, dt.datetime.fromisoformat(at) + TZ, sec or 0, sk) for tid, at, sec, sk in ev if tid in T]
good = [e for e in evs if not e[3]]
per_day = collections.Counter(e[1].date() for e in evs)
since = min(per_day)
cal, d, run, best = [], since, 0, 0
while d <= TODAY:
    cal.append([d.isoformat(), per_day.get(d, 0)])
    run = run + 1 if d in per_day else 0
    best = max(best, run)
    d += dt.timedelta(days=1)
cur, d = 0, TODAY if TODAY in per_day else TODAY - dt.timedelta(days=1)
while d in per_day:
    cur += 1
    d -= dt.timedelta(days=1)
total_ms = int(sum(e[2] for e in evs) * 1000)
by_artist, ms_artist, by_track = collections.Counter(), collections.Counter(), collections.Counter()
for e in good:
    by_artist[T[e[0]][4]] += 1
    by_track[e[0]] += 1
for e in evs:
    ms_artist[T[e[0]][4]] += e[2] * 1000
hours = [0] * 24
for e in good:
    hours[e[1].hour] += 1
ms_genre, ms_dec, ms_cc = collections.Counter(), collections.Counter(), collections.Counter()
for e in evs:
    t = T[e[0]]
    ms_genre[genre(t[7])] += e[2]
    if t[6]:
        ms_dec[t[6] // 10 * 10] += e[2]
    ms_cc[cc((art_rows.get(t[4]) or (0, 0, None))[2]) or '—'] += e[2]


def share(counter, n=8):
    tot = sum(counter.values()) or 1
    return [[k, round(v / tot * 100, 1)] for k, v in counter.most_common(n) if k]


def art_card(slug):
    a = next((x for x in artists if x['id'] == slug), None)
    return a and {'img': a['img'], 'acc': a['acc']}


top_a = [{'id': s, 'name': names.get(s, s), 'plays': n, 'h': round(ms_artist[s] / 3.6e6, 1), 'share': round(ms_artist[s] / total_ms * 100, 1),
          **(art_card(s) or {'img': None, 'acc': None})} for s, n in by_artist.most_common(3)]
top_t = []
for tid, n in by_track.most_common(3):
    al = next(a for a in albums if a['id'] == album_of.get(tid)) if tid in album_of else None
    top_t.append({'id': tid, 't': T[tid][1], 'ar': names.get(T[tid][4]) or T[tid][2], 'plays': n,
                  'img': al and al['img'], 'acc': al and al['acc'], 'al': al and al['id']})
years = collections.Counter(r[6] for r in rows if r[6] and 1950 <= r[6] <= 2026)
stats = {'since': since.isoformat(), 'today': TODAY.isoformat(), 'ms': total_ms, 'plays': len(evs), 'finished': len(good),
         'days': len(per_day), 'cal': cal, 'streak': cur, 'best': best, 'hours': hours, 'artists': top_a, 'tracks': top_t,
         'years': sorted(years.items()), 'avgDay': round(total_ms / max(1, len(per_day))), 'finPct': round(len(good) / max(1, len(evs)) * 100),
         'genres': share(ms_genre), 'decades': share(ms_dec), 'countries': share(ms_cc)}

flags = {}
for c in sorted({a['cc'] for a in artists if a['cc']} | {k for k, _ in stats['countries'] if k != '—'}):
    f = FLAGS / f'{c.lower()}.svg'
    if f.is_file():
        flags[c] = 'data:image/svg+xml;base64,' + base64.b64encode(f.read_bytes()).decode()

out = {'albums': albums, 'artists': artists, 'playlists': lists, 'stats': stats, 'flags': flags,
       'songs': [[r[0], r[1], names.get(r[4]) or r[2], album_of.get(r[0]), plays[r[0]]] for r in rows if r[0] in album_of]}
(OUT / 'data.json').write_text(json.dumps(out, ensure_ascii=False, separators=(',', ':')))
size = sum(p.stat().st_size for p in IMG.iterdir()) // 1024
sealed = sum(1 for a in albums if not a['p'])
print(f'albums {len(albums)} (sealed {sealed}, no cover {sum(1 for a in albums if not a["img"])}), artists {len(artists)} '
      f'(no photo {sum(1 for a in artists if not a["img"])}), playlists {len(lists)}, songs {len(out["songs"])}, flags {len(flags)}')
print(f'stats: {round(total_ms / 3.6e6, 1)} h, {len(per_day)} days of {len(cal)}, streak {cur}, best {best}, '
      f'top artist {top_a[0]["name"] if top_a else "-"}, top song {top_t[0]["t"] if top_t else "-"}')
print(f'data.json {(OUT / "data.json").stat().st_size // 1024} KB; img {len(list(IMG.iterdir()))} files, {size} KB')
long_titles = sorted(albums, key=lambda a: -len(a['t']))[:3]
print('longest titles:', [a['t'] for a in long_titles])
print('title length > 36:', sum(len(a['t']) > 36 for a in albums), 'of', len(albums))
