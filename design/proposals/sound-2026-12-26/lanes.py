"""When a part has a lane on the field: exactly while it plays. A lane opens just before its sound, closes when the sound
is over, never stands idle longer than GAP, and is not opened for a stray hit."""
import numpy as np
SEEN = .2            # a stroke lower than this does not read as sound
GAP = 3.0            # s: a pause shorter than this does not close the lane
LEAD, TAIL = .35, .8 # s: the lane is in place when the sound comes, and leaves after it has faded
DRUMS = {"kick", "snare", "toms", "hh", "cym"}

def runs(lit, fps):
    """The stretches of visible sound, joined over pauses shorter than GAP: [start, end, seconds of sound]."""
    out = []
    for f in np.flatnonzero((lit / 255) ** .85 > SEEN):
        t = f / fps
        if out and t - out[-1][1] < GAP: out[-1][1] = t + 1 / fps; out[-1][2] += 1 / fps
        else: out.append([t, t + 1 / fps, 1 / fps])
    return out

def worth(k, r):  # a drum has to keep playing; a voice or a melody may say one phrase
    return r[1] - r[0] >= 4 if k in DRUMS else r[1] - r[0] >= 1.5 and r[2] >= .8

def sparse(p, lit, fps):
    r = runs(lit, fps); return sum(x[2] for x in r if not worth(p["k"], x)) >= .2 * max(.01, sum(x[2] for x in r))

def join(parts, D, fps):
    """A drum heard only in stray hits shares a lane with its kin, under a name true for both."""
    for a, b, key, label in (("cym", "hh", "cymbals", "тарелки"), ("toms", "snare", "snare", "барабаны")):
        i, j = (next((n for n, p in enumerate(parts) if p["k"] == k), None) for k in (a, b))
        if i is None or j is None or not (sparse(parts[i], D[:, i, 0], fps) or sparse(parts[j], D[:, j, 0], fps)): continue
        p, q = parts[i], parts[j]; w = D[:, [i, j], 0].astype(float) * [10 ** (p["lvl"] / 40), 10 ** (q["lvl"] / 40)]; s = w.sum(1, keepdims=True) + 1e-9
        D[:, j, 1:] = np.round((D[:, i, 1:] * w[:, :1] + D[:, j, 1:] * w[:, 1:]) / s); D[:, j, 0] = np.maximum(D[:, i, 0], D[:, j, 0])
        sure = p["sure"] and q["sure"]
        q.update(label=label if sure else "ударные", key=key if sure else "perc", sure=sure, segs=sorted(p["segs"] + q["segs"]), hits=sorted(p["hits"] + q["hits"]))
        q["y"] = max(p["y"], q["y"]) if b == "hh" else q["y"]; parts.pop(i); D = np.delete(D, i, 1)
    return parts, D

def fold(parts, D):
    """The cast for a phone: the kit is one row, the cymbals are one, and two parts under one name are one."""
    parts = [dict(p) for p in parts]; D = D.copy(); groups = [[n for n, p in enumerate(parts) if p["k"] in ks] for ks in ({"kick", "snare", "toms"}, {"hh", "cym"})]
    names = {}; [names.setdefault(p["label"], []).append(n) for n, p in enumerate(parts) if p["k"] not in DRUMS]
    drop = set()
    for g, (key, label) in zip(groups + list(names.values()), [("snare", "барабаны"), ("cymbals", "тарелки")] + [(None, None)] * len(names)):
        if len(g) < 2: continue
        w = D[:, g, 0].astype(float) * [10 ** (parts[i]["lvl"] / 40) for i in g]; q = parts[g[0]]; z = (D[:, g, 1:] * w[..., None]).sum(1) / (w.sum(1, keepdims=True) + 1e-9)
        D[:, g[0], 1:] = np.round(z); D[:, g[0], 0] = D[:, g, 0].max(1); sure = all(parts[i]["sure"] for i in g)
        q.update(segs=sorted(x for i in g for x in parts[i]["segs"]), hits=sorted(x for i in g for x in parts[i]["hits"]), y=round(sum(parts[i]["y"] for i in g) / len(g), 3))
        if key: q.update(k="cym" if key == "cymbals" else "snare", key=key if sure else "perc", sure=sure, label=label if sure or key == "cymbals" else "ударные")
        drop |= set(g[1:])
    keep = [i for i in range(len(parts)) if i not in drop]; return [parts[i] for i in keep], D[:, keep]

def lanes(parts, D, fps, dur):
    L = [[[max(0, r[0] - LEAD), min(dur, r[1] + TAIL)] for r in runs(D[:, i, 0], fps) if worth(p["k"], r)] for i, p in enumerate(parts)]
    # changes close to each other happen together: a lane may open a little early or close a little late, never cut a sound
    ev = sorted({round(t, 2) for l in L for x in l for t in x}); at = lambda c: min(c, default=None)
    for l in L:
        for x in l:
            e = [t for t in ev if x[0] - 1.2 <= t <= x[0]]; x[0] = min(e, default=x[0])
            e = [t for t in ev if x[1] <= t <= x[1] + 1.2]; x[1] = max(e, default=x[1])
        for a, b in zip(l[:-1], l[1:]):
            if b[0] - a[1] < .8: b[0] = a[0]; a[1] = a[0]
    for p, l in zip(parts, L): p["lanes"] = [[round(a, 2), round(b, 2)] for a, b in l if b > a]
