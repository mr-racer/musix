import fs from 'node:fs';import {T,A,EL,E} from './lib.mjs';import {shelfNotes,recOf} from './muse.mjs';
const R=JSON.parse(fs.readFileSync('d/shelves.json')).slice(-4);
// a hard set: albums of artists the library has one album of, the likeliest place to invent
const cnt={};for(const a of A.values())cnt[a.artist]=(cnt[a.artist]||0)+1;const inShelf=new Set(R.flatMap(s=>s.items.map(i=>i.id)));
const rare=EL.filter(a=>cnt[a.artist]===1&&!inShelf.has(a.id)).sort((a,b)=>a.id<b.id?-1:1).filter((_,i,l)=>i%Math.floor(l.length/10)===0).slice(0,10);
const sets=[...R.map(s=>({s,items:s.items,notes:shelfNotes(s,recOf(s.at))})),...[0,5].map(k=>({items:rare.slice(k,k+5),notes:Array(5).fill('повод: ближе всего к тому, что играет')}))];
const sys=`You write the short notes on a listener's album shelf in his music player: five of his own albums, chosen for this moment. Write in Russian, as a friend who knows records well: relaxed, on «ты», a little teasing, never salesy.
Each phrase tells him one concrete thing about how THIS album sounds or how it was made, from your own knowledge, so that he wants to put it on: an instrument, a rhythm, a producer, what is unusual next to the artist's other records. 8-18 words, spoken, five different openings. The artist and the title are printed above: do not repeat them. If you are not sure about an album, use only its note instead of guessing.
Do not write: chart places, sales, awards, dates, numbers, exclamation marks, long dashes, «идеально», «вайб», «атмосфера», «энергия», «шедевр», «культовый». Names of songs and people exactly in their own script.
For every phrase list in "claims" each checkable statement it makes, in Russian, one fact each, naming the song or the person; "sure" is how sure you are of the weakest of them, 0 to 100; "from" is "knowledge" or "note".
Return ONLY JSON: {"notes":[{"text":"...","claims":["..."],"sure":0,"from":"knowledge"}]}, five in order.`;
const out=[];for(const{items,notes}of sets){const t=Date.now();const user='Альбомы:\n'+items.map((i,n)=>`${n+1}. ${i.artist}, ${i.title} (${i.year})\n   note: ${notes[n]}`).join('\n');
 const r=await fetch('http://127.0.0.1:18082/v1/chat/completions',{method:'POST',headers:{'content-type':'application/json'},body:JSON.stringify({model:'muse',temperature:.6,max_tokens:3000,messages:[{role:'system',content:sys},{role:'user',content:user}]})});
 const c=(await r.json()).choices?.[0]?.message?.content||'';let o;try{o=JSON.parse(c.replace(/```json|```/g,'').replace(/^[^{]*/,''))}catch{console.log('RAW',c.slice(0,300));continue}
 console.log(`\n== ${((Date.now()-t)/1000).toFixed(0)}s`);items.forEach((i,n)=>{const x=o.notes[n]||{};out.push({id:i.id,artist:i.artist,title:i.title,year:i.year,...x});console.log(`${i.artist} — ${i.title.slice(0,40)} (${i.year}) [${x.from} ${x.sure}]\n   ${x.text}\n   · ${(x.claims||[]).join(' · ')}`)})}
fs.writeFileSync('d/know.json',JSON.stringify(out));
