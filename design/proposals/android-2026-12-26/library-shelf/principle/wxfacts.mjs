import fs from 'node:fs';import {T,A,clap} from './lib.mjs';import {AX} from './wx.mjs';
const V=new Map();for(const l of fs.readFileSync('d/facts.txt','utf8').split('\n'))if(l[0]==='V'){const r=JSON.parse(l.slice(1));V.set(r[0],r[1])}
const NO=/чарт|топ-|hot 100|сингл|продаж|преми|грэмми|наград|номинац|лучш|хит|недел|радио|суицид|травм|болезн|развод|расстава|смерт|умер|погиб|наркот|жен[аеуы]\b|дочер|издани|магазин|тираж/i;
const W=JSON.parse(fs.readFileSync('d/wxpick.json')),L=[];for(const k in W)for(const p of W[k]){const a=A.get(p.id);p.song=T.get(a.tr.filter(t=>clap(t)&&T.get(t).dur>90000).sort((x,y)=>AX[k](y)-AX[k](x))[0]).title;if(p.how==='swap')L.push([p,a])}
const src=fs.readFileSync('facts.mjs','utf8'),sys=eval('(k,TONE)=>'+src.slice(src.indexOf('`You write the short notes'),src.indexOf('`;\n const user')+1));const TONE=eval(src.slice(src.indexOf('const TONE=')+11,src.indexOf('];',src.indexOf('const TONE='))+1));
const fx=a=>a.tr.filter(t=>V.has(t)&&!NO.test(V.get(t))).slice(0,8).map(t=>T.get(t).title+': '+V.get(t));
const ask=L.filter(([,a])=>fx(a).length),left=new Set(L);
for(let g=0;g<ask.length;g+=4){const G=ask.slice(g,g+4);const user='Недавно играло: нет данных\n\nАльбомы:\n'+G.map(([p,a],n)=>(n+1)+'. '+a.artist+', '+a.title+'\n'+fx(a).map(f=>'   fact: '+f).join('\n')).join('\n');
const r=await fetch('http://127.0.0.1:18082/v1/chat/completions',{method:'POST',headers:{'content-type':'application/json'},body:JSON.stringify({model:'muse',temperature:.7,max_tokens:3500,messages:[{role:'system',content:sys(g/4,TONE).replace('{"text":"..."','{"n": album number, "text":"..."')},{role:'user',content:user}]})});
const o=JSON.parse((await r.json()).choices[0].message.content.replace(/```json|```/g,'').replace(/^[^{]*/,''));
for(const x of o.notes){const e=G[x.n-1];if(!e)continue;const f=(x.fact||'').replace(/^fact: /,'');const ok=fx(e[1]).some(y=>y.slice(0,40)===f.slice(0,40));console.log(ok?'OK ':'ЧУЖОЙ',e[1].artist,'—',e[1].title,'| начни с',e[0].song,'\n  ',x.text,'\n   ←',f);if(ok){e[0].text=x.text;left.delete(e)}}}
for(const e of left){e[0].text='Начни с '+e[0].song+', а дальше само пойдёт.';console.log('код:',e[1].artist,e[0].text)}
for(const k in W)for(const p of W[k])if(p.how==='mark')console.log('mark',k,A.get(p.id).title,p.song);
fs.writeFileSync('d/wxpick.json',JSON.stringify(W));