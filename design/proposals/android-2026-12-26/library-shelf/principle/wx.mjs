import fs from 'node:fs';import {E,T,A,EL,clap,dot,unit,dim} from './lib.mjs';
const P=JSON.parse(fs.readFileSync('d/ptext.json')).data.map(v=>unit(Float32Array.from(v)));
const songs=[...T.values()].filter(t=>clap(t.id));
// each prompt's score as a z over the library: raw text-audio cosines have their own level
const Z=P.map(p=>{const s=songs.map(t=>dot(clap(t.id),p)),m=s.reduce((a,b)=>a+b)/s.length,d=Math.sqrt(s.reduce((a,b)=>a+(b-m)**2,0)/s.length);return new Map(songs.map((t,i)=>[t.id,(s[i]-m)/d]))});
const z=(i,t)=>Z[i].get(t);export const AX={rain:t=>(z(0,t)+z(1,t)+z(2,t))/3-(z(3,t)+z(4,t))/2,sun:t=>(z(5,t)+z(6,t))/2-(z(1,t)+z(9,t))/2,frost:t=>(z(7,t)+z(8,t))/2-(z(5,t)+z(3,t))/2};
export const alb=(a,k)=>{const x=a.tr.filter(t=>clap(t)).map(AX[k]);return x.reduce((p,q)=>p+q,0)/x.length};
if(process.argv[1].endsWith('wx.mjs')){
for(const k in AX){const r=EL.map(a=>[alb(a,k),a]).sort((x,y)=>y[0]-x[0]);console.log('\n'+k,'TOP:',r.slice(0,14).map(([s,a])=>`${a.artist} – ${a.title.slice(0,24)} ${s.toFixed(1)}`).join('; '));console.log('  BOTTOM:',r.slice(-6).map(([s,a])=>`${a.artist} – ${a.title.slice(0,24)} ${s.toFixed(1)}`).join('; '))}
const w=JSON.parse(fs.readFileSync('d/wx.json')).hourly,W=new Map(w.time.map((t,i)=>[Date.parse(t+':00Z')/3600000,{c:w.weather_code[i],t:w.temperature_2m[i],p:w.precipitation[i],cl:w.cloud_cover[i]}]));
const kind=c=>c==null?null:c<=1?'clear':[71,73,75,77,85,86].includes(c)?'snow':(c>=51&&c<=67)||(c>=80&&c<=82)||c>=95?'rain':'cloudy';
const L=E.filter(e=>!e.skip&&e.dur&&e.ms/e.dur>=.5&&clap(e.t)&&W.has(Math.floor(e.at/3600)));
// a sitting is one choice of music, so it is one observation
const ses=[];let last=0;for(const e of L){if(e.at-last>1800)ses.push([]);ses.at(-1).push(e);last=e.at+e.ms/1000}
const mean=x=>x.reduce((a,b)=>a+b,0)/x.length;
const S=ses.filter(s=>s.length>=3).map(s=>({k:kind(W.get(Math.floor(s[0].at/3600)).c),h:new Date((s[0].at+10800)*1000).getUTCHours(),rain:mean(s.map(e=>AX.rain(e.t))),sun:mean(s.map(e=>AX.sun(e.t))),temp:W.get(Math.floor(s[0].at/3600)).t}));
console.log('\nsittings',S.length);for(const k of['clear','cloudy','rain','snow']){const x=S.filter(s=>s.k===k);if(x.length)console.log(k,x.length,'calm',mean(x.map(s=>s.rain)).toFixed(3),'sunny',mean(x.map(s=>s.sun)).toFixed(3))}
const rnd=(()=>{let s=7;return()=>(s=s*16807%2147483647)/2147483647})();const test=(f,g,key)=>{const a=S.filter(f).map(s=>s[key]),b=S.filter(g).map(s=>s[key]),d=mean(a)-mean(b),all=[...a,...b];let n=0;for(let i=0;i<4000;i++){for(let j=all.length-1;j>0;j--){const k=rnd()*(j+1)|0;[all[j],all[k]]=[all[k],all[j]]}if(Math.abs(mean(all.slice(0,a.length))-mean(all.slice(a.length)))>=Math.abs(d))n++}return`diff ${d.toFixed(3)} p=${(n/4000).toFixed(3)}`};
console.log('rain vs dry: calm',test(s=>s.k==='rain',s=>s.k==='clear'||s.k==='cloudy','rain'),'| clear vs cloudy: sunny',test(s=>s.k==='clear',s=>s.k==='cloudy','sun'),'| snow vs rest: calm',test(s=>s.k==='snow',s=>s.k!=='snow','rain'));
console.log('evening vs day: calm',test(s=>s.h>=21||s.h<4,s=>s.h>=9&&s.h<18,'rain'));
const D=new Map();for(const[h,v]of W){const d=Math.floor((h+3)/24);if(!D.has(d))D.set(d,{});const o=D.get(d),k=kind(v.c);const lh=(h+3)%24;if(lh>=8&&lh<23&&k)o[k]=(o[k]||0)+1}
const c={rainAllDay:0,snowAllDay:0,clearAllDay:0};for(const o of D.values()){if((o.rain||0)>=8)c.rainAllDay++;if((o.snow||0)>=8)c.snowAllDay++;if((o.clear||0)>=10)c.clearAllDay++}console.log('days',D.size,c);
const n=JSON.parse(fs.readFileSync('d/wxnow.json'));console.log('now',n.current,'last 24h kinds',n.hourly.time.map((t,i)=>[t,n.hourly.weather_code[i],n.hourly.temperature_2m[i]]).filter(x=>Date.parse(x[0]+':00Z')<Date.parse(n.current.time+':00Z')&&Date.parse(x[0]+':00Z')>Date.parse(n.current.time+':00Z')-864e5).map(x=>x[1]).join(','))}
