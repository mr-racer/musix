import fs from 'node:fs';import {T,A} from './lib.mjs';import {shelfNotes,recOf} from './muse.mjs';
const V=new Map(),SM=new Map();for(const l of fs.readFileSync('d/facts.txt','utf8').split('\n')){if(!l)continue;const r=JSON.parse(l.slice(1));if(l[0]==='V')V.set(r[0],r[1]);else if(!SM.has(r[0]))SM.set(r[0],r[2])}
// charts, sales, awards, private life never reach the model
const NO=/чарт|топ-|hot 100|сингл|продаж|преми|грэмми|наград|номинац|лучш|хит|недел|радио|суицид|травм|болезн|развод|расстава|смерт|умер|погиб|наркот|жен[аеуы]\b|дочер|издани|магазин|тираж/i;
const R=JSON.parse(fs.readFileSync('d/shelves.json'));const pick=[R.at(-1),R.at(-2),R.at(-4)];
const TONE=[['fact: Paper Boats: барабаны записали в пустом бассейне','Барабаны в Paper Boats писали в пустом бассейне. Прислушайся.'],['why: до половины альбома так и не добрался','Ты застрял где-то на первой стороне. Вторая лежит нетронутая.'],['fact: Glass Hour: припев придумали по телефону | why: давно не ставил','Припев Glass Hour сочинили по телефону, а ты к нему давненько не заходил.'],['sound: вместо драм-машины живые барабаны','За установкой живой человек, после сегодняшнего это слышно сразу.'],['fact: Low Tide: взят сэмпл из Veld, Salt Road','Узнаешь в Low Tide кусочек Veld? Он там не случайно.'],['why: другое настроение, если захочется свернуть','Для момента, когда надоест скакать.']];
const out=[];const NUM=/\d|(^|[^а-яё])(два|две|три|четыре|пять|шесть|семь|восемь|девять|десять|двадцать|тридцать|сорок|недел[юяи]|месяц\w*)(?![а-яё])/i;
await Promise.resolve();for(const[si,k]of[[0,0],[1,1],[2,0]]){const s=pick[si],rec=recOf(s.at),ns=shelfNotes(s,rec);
 const fs_=s.items.map(i=>{const h=new Map();const tr=A.get(i.id).tr;const f=tr.filter(t=>V.has(t)&&!NO.test(V.get(t))).map(t=>`${T.get(t).title}: ${V.get(t)}`);const sm=tr.filter(t=>SM.has(t)).slice(0,2).map(t=>`${T.get(t).title}: взят сэмпл из ${SM.get(t)}`);return[...f.slice(0,6),...sm]});
 const system=`You write the short notes on a listener's album shelf in his music player: five of his own albums, chosen for this moment. Write in Russian, as a friend who digs through his records with him: relaxed, on «ты», a little teasing, never salesy.
SOURCE: every album has checked facts about its songs and a note on why it is here. Write ONLY what stands there. Add nothing of your own about sound, people, dates or fame, however sure you are.
PICK: for each album the ONE fact that makes a person want to press play: how a sound was made, a strange source, who dropped in, a hidden reference. Prefer it over the note. If no fact is worth it, use the note.
HOW: 7-16 words, one or two short sentences a person would say aloud, not the fact's own wording. The artist and the album are printed above, never repeat them. Name the song the fact belongs to. Five different constructions and openings.
NAMES of songs and people: exactly as given, in their own script, no quotes, never declined.
NO: numbers, dates, periods of time, exclamation marks, long dashes, «идеально», «вайб», «атмосфера», «энергия», «ждёт своего часа».
NAME: 2-3 plain Russian words about the genre of what was playing, no artists.
INTRO: one spoken sentence, up to 80 characters: how the listening went before this shelf. Name exactly two artists from the played list. Say nothing about the shelf.
TONE (invented songs, do not copy the wording):
${[0,1,2].map(j=>TONE[(k*3+j)%6]).map(([a,b])=>a+'\nphrase: '+b).join('\n')}
Return ONLY JSON: {"name":"...","intro":"...","notes":[{"text":"...","fact":"the fact or note used, copied exactly"}]}`;
 const user=`Недавно играло: ${rec.map(t=>`${T.get(t).artist} — ${T.get(t).title}`).join('; ')}\n\nАльбомы:\n${s.items.map((i,n)=>`${n+1}. ${i.artist}, ${i.title}\n${fs_[n].map(f=>'   fact: '+f).join('\n')}\n   why: ${ns[n]}`).join('\n')}`;
 const t=Date.now();const r=await fetch('http://127.0.0.1:18082/v1/chat/completions',{method:'POST',headers:{'content-type':'application/json'},body:JSON.stringify({model:'muse',temperature:.7,max_tokens:3000,messages:[{role:'system',content:system},{role:'user',content:user}]})});
 const c=(await r.json()).choices?.[0]?.message?.content||'';let o;try{o=JSON.parse(c.replace(/```json|```/g,'').replace(/^[^{]*/,''))}catch{console.log('RAW',c.slice(0,400));continue}
 console.log(`\n== ${si} ${((Date.now()-t)/1000).toFixed(0)}s | ${o.name} | ${o.intro}`);s.items.forEach((i,n)=>{const x=o.notes[n],src=user.includes((x.fact||'').replace(/^(fact|why): /,''));console.log(`${i.artist} — ${i.title.slice(0,34)}\n   ${x.text}${NUM.test(x.text)?' [ЧИСЛО]':''}\n   ← ${x.fact}${src?'':' [НЕТ В ИСТОЧНИКЕ]'}`)});
 out.push({...s,...o,facts:fs_,why:ns,rec:rec.map(t=>{const x=T.get(t);return{id:x.id,t:x.title,ar:x.artist}})})}
fs.writeFileSync('d/final.json',JSON.stringify(out));
