import sys,os,json,subprocess,numpy as np
sys.path.insert(0,os.path.dirname(os.path.abspath(__file__))); import dense as d
O="/mnt/data/musix-snapshots/2026-12-26-sound-field"; d.init(); r={}
L=d.M["labels"]; show={}
for f in os.listdir(O+"/raw"):
    s=json.load(open(f"{O}/raw/{f}")); k=f[:-5]; p=f"{d.W}/{k}"
    if not os.path.isdir(p): p=next(os.path.join("/mnt/data/musix-v2-prod/sound-export",q) for q in os.listdir("/mnt/data/musix-v2-prod/sound-export") if s["title"].split(" (")[0].lower() in q.lower())
    for st in ("other","guitar","piano"):
        x=np.frombuffer(subprocess.run(["ffmpeg","-v","error","-i",f"{p}/{st}.flac","-f","f32le","-ac","1","-ar","32000","-"],capture_output=True).stdout,np.float32)
        c=d.dense(x)
        if c is None: continue
        P=np.sort(d.tag(c),0)[::-1][:2].mean(0)
        if st=="other": r[k]=float(P[L.index("Synthesizer")])
        i0=L.index("Music"); top=[j for j in np.argsort(-P) if L[j] not in("Music","Musical instrument")][:5]
        print(s["title"][:20],st,[(L[j],round(float(P[j]),2)) for j in top])
json.dump(r,open(O+"/synth.json","w")); print(r)
