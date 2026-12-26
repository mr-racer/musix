"""Dense tagging: only the stretches where a stem sounds, joined into full 10 s clips, level-matched."""
import os,sys,json,subprocess,time,numpy as np
from concurrent.futures import ProcessPoolExecutor
os.environ["OMP_NUM_THREADS"]="1"
sys.path.insert(0,"/mnt/data/android-rebuild/sound/src")
W="/mnt/data/tmp/sound-stage/v3/work"; O="/mnt/data/tmp/sound-field"
SR=32000
def dense(x,sr=SR,clips=6):
    n=sr//10; m=len(x)//n
    if m<30: return None
    e=10*np.log10((x[:m*n].reshape(m,n)**2).mean(1)+1e-12); top=np.percentile(e,98)
    if top<-60: return None
    on=e>top-22
    on=np.convolve(on,np.ones(5),"same")>0     # keep 0.2 s around: attacks and tails
    idx=np.where(on)[0]
    if len(idx)<20: return None
    y=x[:m*n].reshape(m,n)[idx].reshape(-1)
    L=10*sr; k=max(1,min(clips,int(np.ceil(len(y)/L))))
    st=np.linspace(0,max(0,len(y)-L),k).astype(int); out=[]
    for a in st:
        c=y[a:a+L]
        if len(c)<L: c=np.tile(c,int(np.ceil(L/len(c))))[:L]
        c=c/(np.sqrt((c**2).mean())+1e-9)*0.08
        out.append(np.clip(c,-1,1))
    return np.stack(out)
M=None
def init():
    global M
    import torch; torch.set_num_threads(1)
    from musix_sound.stages import _load_efficientat
    M=_load_efficientat("/mnt/data/envs/v3-src/EfficientAT","cpu")
def tag(x):
    import torch
    with torch.no_grad(): return torch.sigmoid(M["model"](M["mel"](torch.from_numpy(x.astype(np.float32))).unsqueeze(1))[0].float()).numpy()
def one(a):
    i,st=a; p=f"{W}/{i}/{st}.flac"
    x=np.frombuffer(subprocess.run(["ffmpeg","-v","error","-threads","1","-i",p,"-f","f32le","-ac","1","-ar",str(SR),"-"],capture_output=True).stdout,np.float32)
    d=dense(x); return i,st,None if d is None else tag(d).astype(np.float16),M["labels"]
if __name__=="__main__":
    t=time.time(); res={}; lab=None
    with ProcessPoolExecutor(6,initializer=init) as ex:
        for i,st,P,l in ex.map(one,[(i,s) for i in sorted(os.listdir(W)) for s in ("guitar","piano","other")]):
            lab=l
            if P is not None: res[f"{i}/{st}"]=P
    np.savez_compressed(f"{O}/dense.npz",labels=np.array(lab),**res); print("wall",round(time.time()-t,1),len(res))
    sys.path.insert(0,"/mnt/data/tmp/sound-stage/demo4"); os.chdir("/mnt/data/tmp/sound-stage/demo4")
    GT=json.load(open("gt.json")); EV=json.load(open("calib_ev.json"))
    from musix_sound.measure import FAM
    stem=dict(guitar="guitar",piano="piano",organ=None,strings="other",brass="other",woodwind="other",synth="other")
    def auc(p,n): return np.mean([(a>b)+.5*(a==b) for a in p for b in n]) if p and n else float("nan")
    for f,s in stem.items():
        ix=[lab.index(c) for c in FAM[f][0] if c in lab]; new,old={},{}
        for k,g in GT.items():
            if k.startswith("_") or f not in g or k not in EV: continue
            S=[s] if s else ["other","piano"]
            v=[res[f"{k}/{q}"][:,ix].max(1).astype(float) for q in S if f"{k}/{q}" in res]
            if not any(os.path.isdir(f"{W}/{k}") for _ in [0]): continue
            new[k]=(max((np.sort(z)[::-1][:2].mean() for z in v),default=0.),g[f]); old[k]=(EV[k][f][1],g[f])
        P=lambda d,y:[v for v,b in d.values() if bool(b)==y]
        def rec(d):
            neg=max(P(d,False),default=0); return sum(v>neg for v in P(d,True))
        print(f"{f:9s} true {len(P(new,True)):2d} false {len(P(new,False)):2d} | AUC window {auc(P(old,True),P(old,False)):.2f} dense {auc(P(new,True),P(new,False)):.2f} | found with no false claim: window {rec(old)} dense {rec(new)}")
        print("    ",sorted([(round(float(v),2),GT[k]["t"][:18],b) for k,(v,b) in new.items()],reverse=True)[:9])
