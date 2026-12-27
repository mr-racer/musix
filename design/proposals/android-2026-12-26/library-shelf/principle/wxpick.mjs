import fs from 'node:fs';import {E,T,A,EL,vibes,nowVibe,dot,mean,clap} from './lib.mjs';import {AX,alb} from './wx.mjs';import {P as SP} from './muse.mjs';
const D=86400,AL=JSON.parse(fs.readFileSync('d/shelves.json')),W={rain:'дождь идёт с самого утра',sun:'ясно, солнце весь день',frost:'снег идёт весь день'};
const mu={};for(const k in W){const s=EL.map(a=>alb(a,k)).sort((a,b)=>a-b);mu[k]=s[Math.floor(s.length*.85)]}
export function pick(s,k){const now=s.at,vb=vibes(now),nv=nowVibe(now),v=nv?[...vb].sort((x,y)=>dot(y.c,nv)-dot(x.c,nv))[0]:vb[0],key=nv?mean([v.c,nv]):v.c;
 const own=s.items.map(i=>[alb(A.get(i.id),k),i]).sort((a,b)=>b[0]-a[0])[0];if(own[0]>=mu[k])return{how:'mark',a:A.get(own[1].id),w:own[0]};
 const sim=EL.map(a=>[dot(a.v,key),a]).sort((x,y)=>y[0]-x[0]),top=sim.slice(0,Math.floor(sim.length*.4)),last=new Map();for(const e of E){if(e.at>=now)break;if(!e.skip)last.set(T.get(e.t)?.al,e.at)}
 const ar=new Set(s.items.map(i=>i.artist)),c=top.map(x=>x[1]).filter(a=>!ar.has(a.artist)&&!(now-(last.get(a.id)||0)<3*D)&&alb(a,k)>=mu[k]);if(!c.length)return null;const a=c[0];return{how:'swap',a,w:alb(a,k),rank:sim.findIndex(x=>x[1]===a)+1}}
const PACE=['медленно','неспешно','средний темп','бодро','быстро'],N={guitar:'гитара',piano:'пианино',electric_piano:'электропиано',strings:'струнные',brass:'медные',drums_live:'живые барабаны',drum_machine:'драм-машина'};
for(const k in W){const r=AL.map(s=>pick(s,k));console.log(k,'полок',r.length,'уже подходит',r.filter(x=>x?.how==='mark').length,'замена',r.filter(x=>x?.how==='swap').length,'никого',r.filter(x=>!x).length,'|',r.slice(-6).map(x=>x?x.a.artist+' – '+x.a.title.slice(0,20)+(x.rank?' #'+x.rank:'*'):'—').join('; '))}
const F=JSON.parse(fs.readFileSync('d/final.json')),out={};
const sys=`You write one short note per album for the shelf in a listener's music player. Outside there is the given weather, and the album was picked because its sound suits it. Write in Russian, as a relaxed friend, on «ты».
SOURCE: only the weather, the sound and the song given. Add nothing about people, dates, lyrics or fame.
HOW: 8-16 words, one or two short spoken sentences. Name the song to start with, say one thing from its sound plainly, and let the weather into the phrase lightly. No strained comparisons, no «будто» twice in the list, no machine words such as «темп», «держит ритм». Five different openings and constructions. The weather is said once per note, in different words each time.
NAMES of songs: exactly as given, no quotes, never declined. The artist and the album are printed above: do not repeat them.
NO: numbers, exclamation marks, long dashes, «идеально», «вайб», «атмосфера», «энергия», «настроение», «уют», «плед», «саундтрек».
Return ONLY JSON: {"notes":["..."]}, in order.`;
for(const k in W){const ps=F.map(s=>pick(s,k)),ls=ps.map((p,i)=>{if(!p)return null;const q=t=>{const x=SP.get(t);if(!x)return[];return[{slow:'медленная',unhurried:'неспешная',brisk:'бодрая',fast:'быстрая'}[x.pace],...Object.keys(N).filter(k=>x.tr.has(k)).map(k=>N[k]),['hall','noticeable'].includes(x.echo)?'много эха':x.echo==='dry'?'сухой звук, без эха':null].filter(Boolean)},song=p.a.tr.filter(t=>clap(t)&&T.get(t).dur>90000&&q(t).length>=2).sort((x,y)=>AX[k](y)-AX[k](x))[0],snd=q(song).slice(0,4);return{i,p,song,snd}}).filter(Boolean);
 const user=`Погода: ${W[k]}\n`+ls.map((l,n)=>`${n+1}. ${l.p.a.artist}, ${l.p.a.title}\n   sound: ${l.snd.join(', ')}\n   song: ${T.get(l.song).title}`).join('\n');
 const r=await fetch('http://127.0.0.1:18082/v1/chat/completions',{method:'POST',headers:{'content-type':'application/json'},body:JSON.stringify({model:'muse',temperature:.7,max_tokens:2500,messages:[{role:'system',content:sys},{role:'user',content:user}]})});
 const o=JSON.parse((await r.json()).choices[0].message.content.replace(/```json|```/g,'').replace(/^[^{]*/,''));out[k]=[];
 ls.forEach((l,n)=>{out[k][l.i]={id:l.p.a.id,how:l.p.how,text:o.notes[n]};console.log(k,l.p.how,l.p.a.artist,'—',l.p.a.title,`[${l.snd.join(', ')}; ${T.get(l.song).title}]\n   `,o.notes[n])})}
fs.writeFileSync('d/wxpick.json',JSON.stringify(out));
