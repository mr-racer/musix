import fs from 'node:fs';import {E,T,A} from './lib.mjs';
const F=JSON.parse(fs.readFileSync('d/final.json')),old=JSON.parse(fs.readFileSync('d/old.json'));
const pl=(n,a,b,c)=>{const x=n%100,y=n%10;return n+' '+(y==1&&x!=11?a:y>1&&y<5&&(x<12||x>14)?b:c)};
const why=i=>i.role==='never'?'Ни разу не включал':i.role==='part'?`Слышал ${i.heard} из ${pl(i.songs,'песни','песен','песен')}`:i.role==='turn'?'Если захочется свернуть':i.days>=30?`${pl(i.days,'день','дня','дней')} не ставил`:'Рядом с тем, что играет';
const names=['Поп-хип-хоп','Инди-рок и электроника','Фанк и диско'];   // the vibe's name: prod writes it already
const imgs=new Set();const use=x=>{if(x)imgs.add(x);return x};
const shelves=F.map((s,k)=>({name:names[k],at:s.at,after:[...new Set(s.rec.slice().reverse().map(r=>r.ar.split(/,| feat| ft/)[0]))].slice(0,2),items:s.items.map((i,n)=>({id:i.id,t:i.title.replace(/ \((Japan|Songs From.*)\)$/,''),ar:i.artist,y:i.year,img:use(i.img),text:s.notes[n].text.replace(/([^.?])$/,'$1.'),why:why(i),n:i.songs,p:i.plays||0,last:(i.last||0)*1000,tr:A.get(i.id).tr.map(t=>['',T.get(t).title,Math.round((T.get(t).dur||0)/1000),0])}))}));
// one phrase bent its fact (the duo's name, not the song's): the reviewer's line, from the note
const e=shelves[1].items.find(i=>i.ar==='Empire of the Sun');e.text='Ты бросил на полдороге. Вторая половина так и лежит нетронутая.';
// two more of Muse's lines had broken grammar; the facts are the same
const g=(ar,t)=>{const x=shelves[2].items.find(i=>i.ar===ar);if(!x)throw Error(ar);x.text=t};
g('Bruno Mars','Струнными в Cha Cha Cha дирижировал Larry Gold, ветеран филадельфийского саунда.');
g('Chris Rea','Действие On the Beach происходит на Formentera, там он и встретил будущую жену.');
// history: sittings split by 30 quiet minutes, the last six days
const src=e=>e.ct==='stream'?'Поток':e.ct==='album'?'Альбом':e.src==='manual'&&e.ct==='search'?'Поиск':e.ct==='queue'?'Очередь':e.ct==='playlist'?'Плейлист':e.ct==='artist'?'Артист':e.ct==='assistant'?'Ассистент':null;
const L=E.filter(e=>e.at>E.at(-1).at-12*86400&&T.has(e.t));const ses=[];for(const e of L){let s=ses.at(-1);if(!s||e.at-s.end>1800){s={from:e.at,end:e.at,ev:[]};ses.push(s)}s.end=e.at+e.ms/1000|0;s.ev.push(e)}
const history=ses.filter(s=>s.ev.some(e=>!e.skip)).reverse().slice(0,44).map(s=>{const c={};s.ev.forEach(e=>{const k=src(e);if(k)c[k]=(c[k]||0)+1});const top=Object.entries(c).sort((a,b)=>b[1]-a[1])[0]?.[0]||'';
 const kept=s.ev.filter(e=>!e.skip),byAl={};kept.forEach(e=>{const a=T.get(e.t).al;if(a)(byAl[a]??=new Set()).add(e.t)});const m=Object.entries(byAl).sort((a,b)=>b[1].size-a[1].size)[0];let album=null;if(m&&m[1].size>=4&&m[1].size>=kept.length*.5){const a=A.get(m[0]);album={id:a.id,t:a.title,ar:a.artist,img:use(a.img),heard:m[1].size,n:a.songs}}
 return{from:s.from,to:s.end,src:top,ms:s.ev.reduce((a,e)=>a+e.ms,0),skip:s.ev.length-kept.length,album,tr:kept.reverse().map(e=>{const t=T.get(e.t);return{id:t.id,t:t.title,ar:t.artist,img:use(t.img),at:e.at}})}});
// the album the weather picks out: its place on the shelf, its words
const WX=JSON.parse(fs.readFileSync('d/wxpick.json')),LB={rain:'Под дождь за окном',sun:'Под солнце за окном',frost:'Под снег за окном'},wx={};
for(const k in WX)wx[k]=WX[k].map((p,si)=>{const a=A.get(p.id),L0=E.filter(e=>!e.skip&&T.get(e.t)?.al===a.id&&e.at<F[si].at);return{at:p.how==='mark'?shelves[si].items.findIndex(i=>i.id===p.id):2,id:a.id,t:a.title.replace(/ \((Japan|Songs From.*)\)$/,''),ar:a.artist,y:a.year,img:use(a.img),text:p.text.replace(/([^.?])$/,'$1.'),why:LB[k]+(p.how==='swap'&&!p.text.startsWith('Начни')?', начни с '+p.song:''),n:a.songs,p:L0.length,last:(L0.at(-1)?.at||0)*1000,tr:a.tr.map(t=>['',T.get(t).title,Math.round((T.get(t).dur||0)/1000),0])}});
// two of Muse's lines lost who did what; the facts are the same
wx.rain[0].text='Для Gift From Virgo взяли сэмплы у Shuggie Otis. Он говорил, что это продлило ему жизнь.';wx.frost[0].text='Интро Team придумали дома, а в студии ускорили, чтобы рвануло неожиданно.';
fs.writeFileSync('d/new.json',JSON.stringify({shelves,history,wx}));fs.writeFileSync('d/imgs.txt',[...imgs].join('\n'));
console.log(shelves.map(s=>s.name+' после '+s.after.join(' и ')).join(' | '));console.log('covers',imgs.size);for(const h of history)console.log(new Date((h.from+10800)*1000).toISOString().slice(5,16),h.src,h.tr.length,'пролистнул',h.skip,h.album?`альбом ${h.album.t} ${h.album.heard}/${h.album.n}`:'');
