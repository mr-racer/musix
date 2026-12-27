import fs from 'node:fs';
import {E,T,A,EL,vibes,nowVibe,dot,mean,clap} from './lib.mjs';
const D=86400;
export function shelf(now,shown=new Set()){
 const st=new Map(EL.map(a=>[a.id,{a,plays:0,last:0,heard:new Map()}])),arP=new Map();
 for(const e of E){if(e.at>=now)break;if(e.skip)continue;const t=T.get(e.t);if(!t)continue;arP.set(t.artist.split(',')[0],(arP.get(t.artist.split(',')[0])||0)+1);const s=st.get(t.al);if(!s)continue;s.plays++;s.last=e.at;s.heard.set(e.t,(s.heard.get(e.t)||0)+1)}
 const vb=vibes(now),nv=nowVibe(now);if(!vb.length)return null;
 // the vibe of the shelf: the one the last hours sound like, else the strongest
 const v=nv?[...vb].sort((x,y)=>dot(y.c,nv)-dot(x.c,nv))[0]:vb[0];const key=nv?mean([v.c,nv]):v.c;
 const all=[...st.values()].map(s=>({...s,sim:dot(s.a.v,key)})).sort((x,y)=>y.sim-x.sim);all.forEach((s,i)=>s.pct=1-i/all.length);
 const used=new Set(),ar=new Set(),ok=s=>!used.has(s.a.id)&&!ar.has(s.a.artist)&&!shown.has(s.a.id)&&now-s.last>3*D;
 const top=s=>[...s.heard].sort((x,y)=>y[1]-x[1])[0];
 const roles={left:s=>s.plays>=8&&now-s.last>30*D&&s.pct>.6,part:s=>s.plays>=1&&s.heard.size<=s.a.songs*.5&&s.pct>.8,never:s=>!s.plays&&s.pct>.6,hit:s=>s.plays>=8&&now-s.last<=30*D&&s.pct>.75};
 const out=[];const take=(role,s)=>{if(!s)return;used.add(s.a.id);ar.add(s.a.artist);const t=top(s);out.push({role,id:s.a.id,title:s.a.title,artist:s.a.artist,year:s.a.year,img:s.a.img,songs:s.a.songs,plays:s.plays,days:s.last?Math.round((now-s.last)/D):null,last:s.last,heard:s.heard.size,song:t?T.get(t[0]).title:null,songN:t?t[1]:0,artistPlays:arP.get(s.a.artist)||0,sim:+s.sim.toFixed(2),pct:+s.pct.toFixed(2)})};
 for(const r of['hit','left','never','part'])take(r,all.find(s=>ok(s)&&roles[r](s)));
 const v2=vb.find(x=>x!==v&&dot(x.c,key)<.8);if(v2)take('turn',[...all].sort((x,y)=>dot(y.a.v,v2.c)-dot(x.a.v,v2.c)).find(s=>ok(s)&&s.plays>=3));
 for(const s of all){if(out.length>=5)break;if(ok(s))take(s.plays?(now-s.last>30*D?'left':'hit'):'never',s)}
 const rec=[...new Set(E.filter(e=>e.at<now&&now-e.at<6*3600&&e.ms/(e.dur||1)>.5).map(e=>e.t))].slice(-8).map(t=>T.get(t)).filter(Boolean);
 return{at:now,vibe:v.m.slice(0,5).map(t=>T.get(t)).map(t=>({title:t.title,artist:t.artist,genre:t.genre})),recent:rec.map(t=>({title:t.title,artist:t.artist})),items:out}}
const ends=[E.at(-1).at+60];let last=ends[0];for(let i=E.length-1;i>0&&ends.length<14;i--)if(E[i].at-E[i-1].at>5*3600&&last-E[i-1].at>20*3600){last=E[i-1].at+60;ends.push(last)}
const shown=new Set(),res=[];for(const n of ends.reverse()){const s=shelf(n,shown);if(!s)continue;s.items.forEach(i=>shown.add(i.id));res.push(s);if(res.length>7)res.at(-8).items.forEach(i=>shown.delete(i.id))}
fs.writeFileSync('d/shelves.json',JSON.stringify(res));
for(const s of res.slice(-6)){console.log('\n###',new Date((s.at+10800)*1000).toISOString().slice(0,16),'| vibe:',s.vibe.map(x=>x.artist.split(',')[0]+' – '+x.title).join('; ').slice(0,190));for(const i of s.items)console.log('  ',i.role.padEnd(5),i.artist,'—',i.title,i.year,'| plays',i.plays,'days',i.days,'heard',i.heard+'/'+i.songs,'| top',i.song,i.songN,'| pct',i.pct)}
const c={};res.forEach(s=>s.items.forEach(i=>c[i.role]=(c[i.role]||0)+1));console.log('roles over',res.length,'shelves',c);
