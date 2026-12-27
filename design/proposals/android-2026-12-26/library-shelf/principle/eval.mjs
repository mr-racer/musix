import {E,T,A,EL,vibes,nowVibe,dot,mean,clap} from './lib.mjs';
const by=new Map();for(const e of E){const al=T.get(e.t)?.al;if(!al||!(e.ct==='album'||e.src==='manual'))continue;const k=e.s+al;if(!by.has(k))by.set(k,{al,at:e.at,n:new Set()});by.get(k).n.add(e.t)}
const picks=[...by.values()].filter(x=>x.n.size>=3&&EL.some(a=>a.id===x.al)).sort((a,b)=>a.at-b.at);
console.log('events',E.length,'albums',A.size,'eligible',EL.length,'deliberate album starts',picks.length,'distinct',new Set(picks.map(p=>p.al)).size);
const R={};const add=(n,r,N)=>{(R[n]??=[]).push(r/N)};const H={};const hit=(n,r)=>{(H[n]??=[0,0,0]);H[n][0]+=r<5;H[n][1]+=r<20;H[n][2]++};
for(const p of picks){const now=p.at-1;const pl=new Map(),last=new Map();for(const e of E){if(e.at>=now)break;if(e.skip)continue;const al=T.get(e.t)?.al;if(al){pl.set(al,(pl.get(al)||0)+1);last.set(al,e.at)}}
 const vb=vibes(now),nv=nowVibe(now),nv24=nowVibe(now,24);if(!vb.length)continue;
 const S={'top plays (screen today)':a=>pl.get(a.id)||0,'recent':a=>last.get(a.id)||0,'vibe #1':a=>dot(a.v,vb[0].c),'best of 3 vibes':a=>Math.max(...vb.map(v=>dot(a.v,v.c)))};
 if(nv)S['last 6 h']=a=>dot(a.v,nv);
 S['vibes + liking']=a=>Math.max(...vb.map(v=>dot(a.v,v.c)))+.03*Math.log1p(pl.get(a.id)||0);
 S['random']=()=>Math.random();
 for(const[n,f]of Object.entries(S)){const me=EL.find(a=>a.id===p.al),s=f(me);let r=0;for(const a of EL)if(a!==me&&f(a)>s)r++;add(n,r,EL.length);hit(n,r)}}
for(const n in R){const a=R[n].sort((x,y)=>x-y);console.log(n.padEnd(26),'n',a.length,'median pct',(a[a.length>>1]*100).toFixed(1),'hit@5',(100*H[n][0]/H[n][2]).toFixed(0)+'%','hit@20',(100*H[n][1]/H[n][2]).toFixed(0)+'%')}
// what the picks were like
let fam={never:0,left30:0,recent:0};for(const p of picks){let l=0,c=0;for(const e of E){if(e.at>=p.at)break;if(!e.skip&&T.get(e.t)?.al===p.al){l=e.at;c++}}if(!c)fam.never++;else if(p.at-l>30*86400)fam.left30++;else fam.recent++}console.log('chosen albums were',fam);
// how often the vibe really changes
const since=E.at(-1).at-45*86400,ts=[...new Set(E.filter(e=>e.at>since).map(e=>Math.floor(e.at/1800)*1800))];
for(const mode of['vibes','now6h']){for(const th of[.9,.8,.7]){let c=null,at=0,n=0,days=new Set();const gaps=[];for(const t of ts){days.add(Math.floor((t+10800)/86400));const v=mode==='vibes'?vibes(t)[0]?.c:nowVibe(t);if(!v)continue;if(!c||dot(c,v)<th){if(c)gaps.push((t-at)/3600);c=v;at=t;n++}}gaps.sort((a,b)=>a-b);console.log(mode,'cos<',th,'changes',n,'active days',days.size,'per day',(n/days.size).toFixed(2),'median gap h',gaps[gaps.length>>1]?.toFixed(1))}}
const hrs=Array(24).fill(0);for(const e of E)if(e.at>since)hrs[new Date((e.at+10800)*1000).getUTCHours()]++;console.log('by hour MSK',hrs.join(' '));
const p2=[];for(let i=0;i<4000;i++){const a=EL[Math.random()*EL.length|0],b=EL[Math.random()*EL.length|0];p2.push(dot(a.v,b.v))}p2.sort((a,b)=>a-b);console.log('album-album cos p10/50/90/99',[.1,.5,.9,.99].map(q=>p2[q*p2.length|0].toFixed(2)).join(' '));
