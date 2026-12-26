"""The sound field of a song from its stems: per part, 20 times a second, how loud it is to the ear
and how its sound is spread between the ears (5 zones); where it sits by pitch; when it can be heard
at all under the other parts; the hits of the cymbals and drums."""
import os,sys,json,base64,shutil,subprocess,time,uuid,numpy as np
from concurrent.futures import ProcessPoolExecutor
sys.path.insert(0,"/mnt/data/android-rebuild/sound/src")
from scipy.signal import stft,find_peaks,freqz
from scipy.ndimage import uniform_filter1d
SR=44100; HOP=735; FPS=20; NB=30
W="/mnt/data/tmp/sound-stage/v3/work"; X="/mnt/data/musix-v2-prod/sound-export"; O="/mnt/data/musix-snapshots/2026-12-26-sound-field"
SONGS=[("Power","Kanye West"),("All of the Lights","Kanye West"),("Stronger","Kanye West"),("Million and One","Royal Blood"),
 ("How Many More Times","Royal Blood"),("Jay Z Blue","Jay-Z"),("Sultans of Swing","Dire Straits"),("Everything I Am","Kanye West"),("Flashing Lights","Kanye West")]
PARTS=dict(vocals=["vocals"],kick=["dr_kick"],snare=["dr_snare"],toms=["dr_toms"],hh=["dr_hh"],cym=["dr_crash","dr_ride"],bass=["bass"],guitar=["guitar"],piano=["piano"],other=["other"])
HITS={"kick","snare","toms","hh","cym"}
def load(p):
    r=subprocess.run(["ffmpeg","-v","error","-threads","1","-i",p,"-f","f32le","-ac","2","-ar",str(SR),"-"],capture_output=True,check=True).stdout
    return np.frombuffer(r,np.float32).reshape(-1,2).T
F=np.fft.rfftfreq(2048,1/SR)
def kcurve():
    w=2*np.pi*F/SR
    a=freqz([1.53512485958697,-2.69169618940638,1.19839281085285],[1,-1.69065929318241,.73248077421585],w)[1]
    b=freqz([1,-2,1],[1,-1.99004745483398,.99007225036621],w)[1]
    return np.abs(a*b)**2
K=kcurve()[:,None].astype(np.float32)
EDGE=np.geomspace(35,16000,NB+1); BAND=np.stack([(F>=a)&(F<b) for a,b in zip(EDGE[:-1],EDGE[1:])]).astype(np.float32)
for i in range(NB):                                   # the lowest bands are narrower than a bin
    if not BAND[i].any(): BAND[i,np.argmin(abs(F-np.sqrt(EDGE[i]*EDGE[i+1])))]=1
CEN=np.array([-.8,-.4,0,.4,.8],np.float32)
def spec(x,n):
    """→ bands[NB,n], zones[5,n] of ear-weighted power, and a fine envelope (60 fps)"""
    B=np.zeros((NB,n*3),np.float32); Z5=np.zeros((5,n*3),np.float32); step=60*60
    for a in range(0,n*3,step):
        s=a*HOP; seg=x[:,s:s+step*HOP+2048]
        if seg.shape[1]<2048: break
        Z=stft(seg,fs=SR,nperseg=2048,noverlap=2048-HOP,boundary=None,padded=False)[2]
        L,R=np.abs(Z[0]).astype(np.float32),np.abs(Z[1]).astype(np.float32); m=min(L.shape[1],n*3-a,step); L,R=L[:,:m],R[:,:m]
        E=(L*L+R*R)*K; p=(R-L)/(R+L+1e-9)
        B[:,a:a+m]=BAND@E
        c=np.clip(p,-.8,.8)
        for j in range(5): Z5[j,a:a+m]=(E*np.maximum(0,1-np.abs(c-CEN[j])/.4)).sum(0)
    return B.reshape(NB,n,3).mean(2),Z5.reshape(5,n,3).mean(2),B
def segs(on,gap,mn):
    out=[]
    for f in np.where(on)[0]:
        if out and f-out[-1][1]<=gap: out[-1][1]=int(f)+1
        else: out.append([int(f),int(f)+1])
    return [s for s in out if s[1]-s[0]>=mn]
def one(s):
    t0=time.time(); key=s["tid"].replace("-","")[:10]
    d=f"{W}/{key}"
    if not os.path.isdir(d):
        d=next(os.path.join(X,q) for q in os.listdir(X) if s["title"].split(" (")[0].lower() in q.lower())
    tmp=f"/mnt/data/tmp/sound-field/w-{key}"; os.makedirs(tmp,exist_ok=True)
    for q in ("dr_kick","drums","bass"): shutil.copyfile(f"{d}/{q}.flac",f"{tmp}/{q}.flac")
    from musix_sound.measure import move_808
    move_808(tmp)
    src=lambda q: f"{tmp}/{q}.flac" if q in ("dr_kick","bass") else f"{d}/{q}.flac"
    n=int(s["dur"]*FPS); B,Z={}, {}; hits={}
    for k,qs in PARTS.items():
        x=sum(load(src(q)) for q in qs) if len(qs)==1 else None
        if x is None:
            xs=[load(src(q)) for q in qs]; m=min(v.shape[1] for v in xs); x=sum(v[:,:m] for v in xs)
        b,z,fine=spec(x,n); B[k],Z[k]=b,z
        if k in HITS:
            e=10*np.log10(fine[(8 if k in("hh","cym") else 0):].sum(0)+1e-12); hits[k]=e
    shutil.rmtree(tmp)
    tot=sum(B.values())+1e-12
    ref=max(10*np.log10(b.sum(0).max()+1e-12) for b in B.values())
    top=10*np.log10(tot.max()+1e-12); parts=[]
    named={p["stem"]:p for p in s["stage"]}
    for k in PARTS:
        lv=10*np.log10(B[k].sum(0)+1e-12)-ref
        hi=np.percentile(lv[lv>-60],96) if (lv>-60).sum()>20 else -99
        if hi<-45: continue
        # heard: somewhere on the ear's scale it is a third of all the sound there, and that place is not silent
        share=np.where(10*np.log10(tot)>top-48,B[k]/tot,0); sh=uniform_filter1d(share,3,axis=1); aud=sh.max(0)
        on=(aud>=.34)&(lv>hi-26)
        h=[]
        if k in HITS:
            e=hits[k]; pk,_=find_peaks(e,height=np.percentile(e,99)-20,distance=4,prominence=5)
            for q in pk:
                f=min(n-1,q//3)
                if aud[max(0,f-1):f+2].max()>=.34: h.append((q,f,float(e[q])))
        sg=segs(on,int(FPS*(1.2 if k in HITS else .8)),3)
        dur=sum(b-a for a,b in sg)/FPS
        if dur<(1.5 if k in HITS else 3) and len(h)<4: continue
        if k in HITS and len(h)<4: continue
        m=np.zeros(n,bool)
        for a,b in sg: m[a:b]=True
        if m.sum()<10: continue
        prof=(B[k]*m).sum(1); prof=prof/prof.sum(); pos=np.arange(NB)/(NB-1); y=float((prof*pos).sum()); cum=np.cumsum(prof)
        act=lv[m]; lo,h2=np.percentile(act,8),np.percentile(act,97); lo=max(lo,h2-20); lo=min(lo,h2-5)
        lit=np.clip((lv-lo)/(h2-lo),0,1)**1.25; lit=np.where(m,.06+.94*lit,0)*np.clip(aud/.34,0,1)
        z=Z[k]/(Z[k].sum(0)+1e-12)
        ew=(Z[k]*m).sum(1); ew/=ew.sum()
        parts.append(dict(k=k,y=round(y,3),y0=round(float(pos[np.searchsorted(cum,.1)]),3),y1=round(float(pos[min(NB-1,np.searchsorted(cum,.9))]),3),sec=round(dur,1),lvl=round(float(hi),1),
          att=round(float(np.mean(np.diff(lv)[m[1:]]>4)),3), zones=[round(float(v),2) for v in ew],
          segs=[[round(a/FPS,2),round(b/FPS,2)] for a,b in sg],
          hits=[[round(q/60,3),round(float(np.clip((v-np.percentile(hits[k],99)+20)/20,.15,1)),2),round(float((Z[k][:,f]*CEN).sum()/(Z[k][:,f].sum()+1e-12)/.8),2)] for q,f,v in h],
          _d=np.round(np.vstack([lit,z])*255).astype(np.uint8)))
    D=np.stack([p.pop("_d") for p in parts],0)     # parts × 6 × n
    s=dict(s,fps=FPS,n=n,parts=parts,data=base64.b64encode(D.transpose(2,0,1).tobytes()).decode())
    json.dump(s,open(f"{O}/raw/{key}.json","w"),ensure_ascii=False)
    r=[f"## {s['title']} ({time.time()-t0:.0f}s)  db stage: "+", ".join(f"{a}={'+'.join(v['names'])}" for a,v in named.items())]
    r+=[f"   {p['k']:7s} y {p['y']:.2f} ({p['y0']:.2f}-{p['y1']:.2f}) {p['sec']:6.1f}s lvl {p['lvl']:6.1f} att {p['att']:.2f} hits {len(p['hits']):4d} zones {p['zones']}" for p in parts]
    return "\n".join(r)
def db():
    q=[]
    for t,a in SONGS:
        q.append(f"""(select t.id::text tid,t.title,t.artist_display artist,t.cover_image_id::text cover,coalesce(al.original_year,al.year) y_,al.title album,m.path,m.duration_ms/1000.0 dur,p.stage,p.stems,p.sections,p.space,p.tech,p.odd,p.echo,p.width,p.pace,p.feel,p.drums,p.vocals,p.instruments,p.facets,
          (select text from sound_texts x where x.subject_id=t.media_file_id and x.kind='signature' and x.state='ok' limit 1) sig, encode(s.stage_frames,'base64') old
          from tracks t join media_files m on m.id=t.media_file_id join sound_profiles p on p.media_file_id=m.id join sound_analysis s on s.media_file_id=m.id left join albums al on al.id=t.album_id
          where t.title ilike $q${t}%$q$ and t.artist_display ilike $q${a}%$q$ and t.deleted_at is null order by (t.id::text = any(array[{','.join("'"+i+"'" for i in IDS)}])) desc, length(t.title) limit 1)""")
    sql="select json_agg(x) from ("+" union all ".join(q)+") x"
    r=subprocess.run(["docker","exec","-i","musix-v2-postgres-1","sh","-c",'PGOPTIONS="-c default_transaction_read_only=on" psql -At -U $POSTGRES_USER -d $POSTGRES_DB -f -'],input=sql,capture_output=True,text=True)
    if not r.stdout.strip(): print(r.stderr); sys.exit(1)
    return json.loads(r.stdout)
IDS=[t["track_id"] for t in json.load(open("/mnt/data/tmp/sound-stage/night/tracks.json"))]
if __name__=="__main__":
    os.makedirs(O+"/raw",exist_ok=True); S=db()
    print([(s["title"],s["artist"],round(s["dur"])) for s in S])
    with ProcessPoolExecutor(4) as ex:
        for l in ex.map(one,S): print(l,flush=True)
