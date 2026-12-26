"""Phantoms: short appearances of a part that is not playing. Every phrase (runs of a part closer than 2 s) is asked how
loud it is under the mix and how much its signal repeats another stem (coherence: 1 = the same sound, a leak of the
separation). The verdicts go to phantoms.json, build.py takes those phrases out. CPU only, about a minute for nine songs."""
import sys,json,glob,os,shutil,time,numpy as np
sys.path.insert(0,os.path.dirname(os.path.abspath(__file__)))
import field as F
from scipy.signal import stft
from concurrent.futures import ProcessPoolExecutor
def phrases(sg,gap=2.0):
    out=[]
    for a,b in sg:
        if out and a-out[-1][-1][1]<gap: out[-1].append((a,b))
        else: out.append([(a,b)])
    return out
def phantom(r):
    on,m,c=r["on"],r["mix"],r["coh"]
    if on<2: return m<-20 or (m<-12 and (c>=.5 or on<.3)) or (on<.5 and m<-9 and c>=.5)   # a flash has to prove itself
    if on<6: return m<-24 or (m<-16 and c>=.5)
    return m<-20 and c>=.5                                                                    # quiet, but a sound of its own: stays
def one(f):
    s=json.load(open(f)); key=s["tid"].replace("-","")[:10]; d=f"{F.W}/{key}"
    if not os.path.isdir(d): d=next(os.path.join(F.X,q) for q in os.listdir(F.X) if s["title"].split(" (")[0].lower() in q.lower())
    tmp=f"/mnt/data/tmp/sound-field/i-{key}"; os.makedirs(tmp,exist_ok=True)
    for q in ("dr_kick","drums","bass"): shutil.copyfile(f"{d}/{q}.flac",f"{tmp}/{q}.flac")
    from musix_sound.measure import move_808
    move_808(tmp); src=lambda q: f"{tmp}/{q}.flac" if q in("dr_kick","bass") else f"{d}/{q}.flac"
    x={}
    for k,qs in F.PARTS.items():
        v=[F.load(src(q)) for q in qs]; m=min(a.shape[1] for a in v); x[k]=sum(a[:,:m] for a in v)
    shutil.rmtree(tmp); n=min(a.shape[1] for a in x.values()); S={}
    for k,a in x.items():
        Z=stft(a[:,:n].mean(0),fs=F.SR,nperseg=2048,noverlap=2048-1102,boundary=None,padded=False)[2].astype(np.complex64); S[k]=Z*np.sqrt(F.K)
    x=None; fr=F.SR/1102; P={k:np.abs(z)**2 for k,z in S.items()}; tot=sum(P.values())+1e-12
    own={k:np.percentile(10*np.log10(p.sum(0)+1e-12),95) for k,p in P.items()}; mixdb=10*np.log10(tot.sum(0)+1e-12); out=[]
    for p in s["parts"]:
        k=p["k"]
        for ph in phrases(p["segs"]):
            idx=np.unique(np.concatenate([np.arange(int(a*fr),max(int(a*fr)+1,int(b*fr))) for a,b in ph])); idx=idx[idx<tot.shape[1]]
            if len(idx)<2: continue
            if len(idx)>400: idx=idx[:: len(idx)//400+1]
            A=S[k][:,idx]; e=P[k][:,idx]; lv=10*np.log10(e.sum(0)+1e-12); sh=(F.BAND@e)/(F.BAND@tot[:,idx])
            w=e; c={}
            for j in S:
                if j==k: continue
                B=S[j][:,idx]; # coherence per bin over the phrase in blocks of 8 frames, weighted by the part's own energy
                num=den=0.
                for q in range(0,len(idx),8):
                    a,b=A[:,q:q+8],B[:,q:q+8]
                    if a.shape[1]<3: continue
                    G=F.BAND@(a*b.conj()); G=np.abs(G.sum(1))**2; H=(F.BAND@np.abs(a)**2).sum(1)*(F.BAND@np.abs(b)**2).sum(1)+1e-20; ww=(F.BAND@np.abs(a)**2).sum(1); num+=(ww*G/H).sum(); den+=ww.sum()
                c[j]=num/den if den else 0
            j=max(c,key=c.get)
            out.append(dict(song=key,title=s["title"][:18],k=k,a=ph[0][0],b=ph[-1][1],on=round(sum(b-a for a,b in ph),2),own=round(float(np.percentile(lv,90)-own[k]),1),mix=round(float(np.percentile(lv-mixdb[idx],90)),1),
              lead=round(float((sh>=.34).sum(0).mean()),1),coh=round(float(c[j]),2),of=j,total=p["sec"]))
    return out
if __name__=="__main__":
    t=time.time()
    with ProcessPoolExecutor(4) as ex: R=sum(ex.map(one,sorted(glob.glob(F.O+"/raw/*.json"))),[])
    for r in R: r["out"]=bool(phantom(r))
    json.dump(R,open(F.O+"/phantoms.json","w"),ensure_ascii=False); print(len(R),"phrases,",sum(r["out"] for r in R),"phantoms,",round(time.time()-t),"s")
