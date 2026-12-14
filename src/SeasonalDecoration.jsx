import React, {useEffect,useLayoutEffect,useState,useRef} from 'react';
import {createPortal} from 'react-dom';
import {SEASONAL_CONFIG_URL,SEASONAL_CACHE_KEY,loadSeason,validateSeason,activeTheme,seasonalGreetings} from './seasonalConfig.js';

let lastFetch=0, inFlight=null;
function readLocal(){try{return loadSeason(window.localStorage)}catch{return loadSeason(null)}}
function refreshConfig(){
  if(inFlight)return inFlight;
  if(Date.now()-lastFetch<30000)return Promise.resolve(readLocal());
  lastFetch=Date.now();
  inFlight=(async()=>{
    const controller=new AbortController();
    const timer=setTimeout(()=>controller.abort(),3500);
    try {
      const r=await fetch(SEASONAL_CONFIG_URL,{cache:'no-store',credentials:'omit',redirect:'error',signal:controller.signal});
      if(!r.ok)return readLocal();
      const raw=await r.text();
      const config=raw.length<=2048?validateSeason(JSON.parse(raw)):null;
      if(!config)return readLocal();
      try{localStorage.setItem(SEASONAL_CACHE_KEY,JSON.stringify(config))}catch{}
      return config;
    } catch {return readLocal()}
    finally {clearTimeout(timer)}
  })().finally(()=>{inFlight=null});
  return inFlight;
}
function useSeason(){
  const [config,setConfig]=useState(readLocal);
  const [now,setNow]=useState(Date.now);
  useEffect(()=>{
    let live=true;
    const update=()=>{setNow(Date.now());refreshConfig().then(c=>{if(live)setConfig(c)})};
    update();
    const poll=setInterval(update,60000);
    const visible=()=>{if(!document.hidden)update()};
    document.addEventListener('visibilitychange',visible);
    window.addEventListener('online',update);
    return()=>{live=false;clearInterval(poll);document.removeEventListener('visibilitychange',visible);window.removeEventListener('online',update)};
  },[]);
  useEffect(()=>{
    const next=[Date.parse(config?.startsAt),Date.parse(config?.endsAt)].filter(t=>t>now).sort((a,b)=>a-b)[0];
    if(!next)return;
    const id=setTimeout(()=>setNow(Date.now()),Math.min(2147483647,next-now+10));
    return()=>clearTimeout(id);
  },[config,now]);
  return activeTheme(config,now);
}
function Needles({x,y,dir}){
  return Array.from({length:10},(_,i)=>{const xx=x+dir*22*i/9,yy=y-9*i/9;return <path key={i} d={`M${xx} ${yy} l${dir*8} -7 M${xx} ${yy} l${dir*9} 4`} stroke={i%2?'#3f8550':'#205b37'} strokeWidth="1.3" strokeLinecap="round"/>});
}
function FestiveLogo({theme,full}){
  return <svg viewBox={full?'0 0 90 51':'25 0 40 51'} width="100%" height="100%" aria-hidden="true">
    <defs>
      <linearGradient id="dspSeasonRed" x2=".8" y2="1"><stop stopColor="#ff514c"/><stop offset=".45" stopColor="#d11e2a"/><stop offset="1" stopColor="#8f1018"/></linearGradient>
      <radialGradient id="dspSeasonGold"><stop stopColor="#fff5aa"/><stop offset=".5" stopColor="#eac15e"/><stop offset="1" stopColor="#9f691e"/></radialGradient>
      <radialGradient id="dspSeasonRuby"><stop stopColor="#ffab91"/><stop offset=".4" stopColor="#e22f38"/><stop offset="1" stopColor="#820c1d"/></radialGradient>
    </defs>
    {theme==='christmas'&&full&&<><path d="M34 38 Q16 37 2 22 M56 38 Q74 37 88 22" fill="none" stroke="#67472d" strokeWidth="1.5"/><Needles x={34} y={38} dir={-1}/><Needles x={56} y={38} dir={1}/><circle cx="14" cy="36" r="4.7" fill="url(#dspSeasonRuby)"/><circle cx="77" cy="35" r="4.8" fill="url(#dspSeasonGold)"/><circle cx="7" cy="23" r="1.5" fill="#ffe4a0"/><circle cx="83" cy="23" r="1.5" fill="#ffe4a0"/></>}
    {theme==='easter'&&full&&<><ellipse cx="13" cy="35" rx="8" ry="11" fill="#b9a2ed" transform="rotate(-20 13 35)"/><path d="M5 34 l16 2 M6 39 l13 2" stroke="#fff4d5" strokeWidth="2"/><ellipse cx="77" cy="35" rx="8" ry="11" fill="#f3cf71" transform="rotate(20 77 35)"/><path d="M70 33 l14 4 M70 38 l11 4" stroke="#db7797" strokeWidth="2"/></>}
    <image href="/icon-192.png" x="28" y="12" width="34" height="34" preserveAspectRatio="xMidYMid meet"/>
    {theme==='christmas'?<g transform="rotate(-16 43 15)"><path d="M28 15 Q29 1 43 0 Q54 0 59 12 L59 16 Q54 13 52 10 L51 17 Z" fill="url(#dspSeasonRed)" stroke="#a51a25" strokeWidth=".6"/><path d="M29 13 Q40 10 52 13 L53 17 Q42 20 29 18 Q27 17 29 13Z" fill="#fff6ec" stroke="#d7dce0" strokeWidth=".6"/><circle cx="59" cy="13" r="3.6" fill="#fff6ec" stroke="#d7dce0" strokeWidth=".5"/></g>:<g><ellipse cx="37" cy="8" rx="4" ry="9" fill="#fff3e8" transform="rotate(-17 37 8)"/><ellipse cx="53" cy="8" rx="4" ry="9" fill="#fff3e8" transform="rotate(17 53 8)"/><ellipse cx="37" cy="8" rx="1.8" ry="6" fill="#efb2c2" transform="rotate(-17 37 8)"/><ellipse cx="53" cy="8" rx="1.8" ry="6" fill="#efb2c2" transform="rotate(17 53 8)"/><ellipse cx="45" cy="17" rx="10" ry="7" fill="#fff3e8"/><circle cx="42" cy="16" r="1" fill="#32252c"/><circle cx="48" cy="16" r="1" fill="#32252c"/><path d="M43 19 L47 19 L45 21Z" fill="#ef8baa"/></g>}
  </svg>
}
const base={position:'fixed',pointerEvents:'none',userSelect:'none',overflow:'hidden',zIndex:2,boxSizing:'border-box'};
function insideViewport(r){return r&&r.top>=0&&r.bottom<=window.innerHeight&&r.width>0&&r.height>0}
function same(a,b){return JSON.stringify(a)===JSON.stringify(b)}
function LobbyDecoration({theme,lang}){
  const [layout,setLayout]=useState(null);
  const greetRef=useRef(null);
  const greeting=seasonalGreetings[theme]?.[lang]||seasonalGreetings[theme]?.en;
  useLayoutEffect(()=>{
    let frame=0, stopped=false;
    const root=document.querySelector('#root');
    const measure=()=>{
      frame=0;if(stopped)return;
      const container=root?.querySelector('.container[data-screen="lobby"]');
      const header=container?.querySelector('.utilityHeader');
      const trigger=header?.querySelector('.languagePicker .themedSelectTrigger');
      const sound=header?.querySelector('.iconBtn');
      if(!container||!header||!trigger||!sound||container.querySelector('.themedSelectMenu')||document.querySelector('[aria-modal="true"]')){setLayout(x=>x===null?x:null);return}
      const h=header.getBoundingClientRect(), l=trigger.getBoundingClientRect(), r=sound.getBoundingClientRect();
      const gap=r.left-l.right;
      let logo=null,greet=null;
      if(insideViewport(h)&&gap>=34)logo={left:l.right+3,top:h.top+2,width:gap-6,height:h.height-4,full:gap>=72};
      const card=container.querySelector('[data-lobby-player-id]')?.closest('.lobbyCard');
      const add=card&&[...card.children].find(e=>e.tagName==='BUTTON'&&e.textContent.trim().startsWith('+'));
      if(add){
        const a=add.getBoundingClientRect(),c=card.getBoundingClientRect(),free=c.right-a.right-16;
        if(insideViewport(a)&&free>=54)greet={left:a.right+7,top:a.top,width:free,height:a.height};
      }
      const next={logo,greet};setLayout(old=>same(old,next)?old:next);
    };
    const schedule=()=>{if(!frame)frame=requestAnimationFrame(measure)};
    measure();
    const resize=new ResizeObserver(schedule);
    const watch=()=>{for(const e of root?.querySelectorAll('.utilityHeader,.languagePicker,.themedSelectTrigger,.lobbyCard')||[])resize.observe(e);schedule()};
    const mutations=new MutationObserver(watch);
    if(root)mutations.observe(root,{childList:true,subtree:true,characterData:true,attributes:true,attributeFilter:['class','style','data-screen','aria-expanded']});
    watch();
    window.addEventListener('resize',schedule);window.addEventListener('scroll',schedule,true);
    window.visualViewport?.addEventListener('resize',schedule);window.visualViewport?.addEventListener('scroll',schedule);
    return()=>{stopped=true;if(frame)cancelAnimationFrame(frame);resize.disconnect();mutations.disconnect();window.removeEventListener('resize',schedule);window.removeEventListener('scroll',schedule,true);window.visualViewport?.removeEventListener('resize',schedule);window.visualViewport?.removeEventListener('scroll',schedule)};
  },[theme,lang]);
  useLayoutEffect(()=>{
    const d=greetRef.current;if(!d)return;
    d.style.fontSize='13px';d.style.visibility='visible';
    while((d.scrollHeight>d.clientHeight||d.scrollWidth>d.clientWidth)&&parseFloat(d.style.fontSize)>10)d.style.fontSize=(parseFloat(d.style.fontSize)-1)+'px';
    if(d.scrollHeight>d.clientHeight||d.scrollWidth>d.clientWidth)d.style.visibility='hidden';
  },[layout,greeting]);
  if(!layout)return null;
  const {logo,greet}=layout;
  return createPortal(<>
    {logo&&<div data-seasonal-decoration="logo" aria-hidden="true" style={{...base,left:logo.left,top:logo.top,width:logo.width,height:logo.height}}><FestiveLogo theme={theme} full={logo.full}/></div>}
    {greet&&<div ref={greetRef} data-seasonal-decoration="greeting" style={{...base,...greet,fontFamily:'system-ui,sans-serif',fontWeight:700,fontSize:13,lineHeight:1.1,color:theme==='christmas'?'#f5d28a':'#d7c6f5',textAlign:'center',display:'flex',justifyContent:'center',alignItems:'center',textWrap:'balance'}}>{greeting}</div>}
  </>,document.body);
}
export default function SeasonalDecoration({screen,lang}){
  const theme=useSeason();
  return theme&&screen==='lobby'?<LobbyDecoration theme={theme} lang={lang}/>:null;
}
