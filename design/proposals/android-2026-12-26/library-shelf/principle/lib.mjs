import fs from 'node:fs';
export const E=[],T=new Map(),A=new Map(),SG=[];
for(const l of fs.readFileSync('d/dump.txt','utf8').split('\n')){const k=l[0];if(!k)continue;const r=JSON.parse(l.slice(1).trim());
 if(k==='E')E.push({t:r[0],s:r[1],at:r[2],ms:r[3],dur:r[4],skip:r[5],src:r[6],ct:r[7],cid:r[8]});
 else if(k==='T')T.set(r[0],{id:r[0],mf:r[1],al:r[2],title:r[3],artist:r[4],genre:r[5],dur:r[6],arId:r[7],year:r[8],img:r[9]});
 else if(k==='A')A.set(r[0],{id:r[0],title:r[1],artist:r[2],year:r[3],img:r[4],tr:[]}); else SG.push({t:r[0],kind:r[1],at:r[2]});}
for(const t of T.values())if(t.al&&A.has(t.al))A.get(t.al).tr.push(t.id);
const m=JSON.parse(fs.readFileSync('d/clap.json'));const f=new Float32Array(new Uint8Array(fs.readFileSync('d/clap.bin')).buffer);
export const dim=m.dim;const V=new Map();m.ids.forEach((id,i)=>V.set(id,unit(f.subarray(i*dim,(i+1)*dim))));
export function unit(v){let n=0;for(const x of v)n+=x*x;n=Math.sqrt(n);const o=new Float32Array(v.length);if(n>0)for(let i=0;i<v.length;i++)o[i]=v[i]/n;return o}
export const dot=(a,b)=>{let s=0;for(let i=0;i<a.length;i++)s+=a[i]*b[i];return s};
export const mean=(vs)=>{if(!vs.length)return null;const o=new Float32Array(dim);for(const v of vs)for(let i=0;i<dim;i++)o[i]+=v[i];return unit(o)};
export const clap=(t)=>V.get(T.get(t)?.mf);
// library mean removed: raw CLAP cosines of music all sit close together
for(const a of A.values()){a.v=mean(a.tr.map(clap).filter(Boolean));a.songs=a.tr.filter(t=>(T.get(t).dur||0)>60000).length}
export const EL=[...A.values()].filter(a=>a.v&&a.songs>=4);
const D=86400;
export function vibes(now){const w=new Map(),cut=new Map(),age=x=>(now-x)/D;const L=E.filter(e=>e.at<now&&age(e.at)<=10),G=SG.filter(g=>g.at<now&&age(g.at)<30);
 for(const g of G)cut.set(g.t,Math.max(cut.get(g.t)||0,g.at));const spoken=x=>cut.has(x.t)&&x.at<=cut.get(x.t)+30;
 for(const g of G)if(g.kind==='fire')w.set(g.t,(w.get(g.t)||0)+.7*Math.exp(-age(g.at)));
 for(const x of L){if(!x.dur||spoken(x))continue;const r=x.ms/x.dur,d=r>=.85?.4:r>=.65?.15:0;if(d)w.set(x.t,(w.get(x.t)||0)+d*Math.exp(-age(x.at)/2.5))}
 const an=[...w].filter(([t])=>clap(t)).sort((a,b)=>b[1]-a[1]).slice(0,30),K=[];
 for(const[t,v]of an){const u=clap(t);const k=K.find(k=>dot(u,k.u)>.8);if(k){k.w+=v;k.m.push(t)}else K.push({t,w:v,m:[t],u})}
 return K.filter(k=>k.m.length>=2).map(k=>({...k,c:mean(k.m.map(clap))})).sort((a,b)=>b.w-a.w).slice(0,3)}
// "now": what was really heard in the last hours, newest heaviest
export function nowVibe(now,h=6){const L=E.filter(e=>e.at<now&&now-e.at<h*3600&&e.dur&&e.ms/e.dur>=.5&&clap(e.t));if(L.length<3)return null;const o=new Float32Array(dim);for(const e of L){const k=Math.exp(-(now-e.at)/3600/2),v=clap(e.t);for(let i=0;i<dim;i++)o[i]+=v[i]*k}return unit(o)}
