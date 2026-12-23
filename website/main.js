// Material Island site. Expressive springs (fast spatial 0.6/800, default spatial 0.8/380), no libraries.
(() => {
const reduce = matchMedia('(prefers-reduced-motion: reduce)').matches;
const $ = s => document.querySelector(s);

/* ---------- copy ---------- */
const ES = {
  'skip':'Saltar al contenido','nav.activities':'Actividades','nav.styles':'Aperturas','nav.privacy':'Privacidad','nav.install':'Instalar',
  'cta.download':'Descargar','cta.apk':'Descargar el APK','cta.obtainium':'Instalar con Obtainium','cta.guide':'Guía completa',
  'hero.lead':'Material Island convierte el agujero de la cámara de cualquier Android&nbsp;12+ en una isla dinámica viva, con el color de Material You y las formas y muelles de Material&nbsp;3 Expressive. Gratis, de código abierto y sin cuenta.',
  'hero.meta':'Android 12 o superior · unos 3 MB · se actualiza desde GitHub',
  'hero.caption':'Música: píldora, tarjeta y luego la carátula completa sobre un desenfoque progresivo.',
  'act.title':'Todo, alrededor de tu cámara','act.lead':'Cada actividad tiene una píldora pequeña y una tarjeta completa. Elige una para verla.',
  'rest.title':'Pequeña cuando toca',
  'rest.p1':'En reposo, la isla es la cámara. Cuando pasa algo crece lo justo: una cuenta atrás, la flecha del próximo giro, un anillo de progreso, un código que copias con un toque. Una segunda actividad espera como burbuja al lado.',
  'rest.p2':'Junto a la cámara, De un vistazo muestra el tiempo, tu próximo evento o un marcador en directo. Desliza para cambiar.',
  'styles.title':'Tres formas de salir de la cámara',
  'priv.title':'Nada sale de tu teléfono','priv.lead':'Sin cuenta, sin analíticas y sin anuncios en la isla. El código es abierto: puedes revisar cada línea.',
  'priv.n.t':'Acceso a notificaciones','priv.n.d':'Lee las notificaciones de las apps que reproducen, llaman, cronometran o navegan, para que la isla las muestre. No se guarda ni se envía nada.',
  'priv.a.t':'Servicio de accesibilidad','priv.a.d':'Solo dibuja la isla sobre la barra de estado y sabe qué app está delante. Nunca lee lo que hay en tu pantalla.',
  'priv.i.t':'Internet','priv.i.d':'Solo para De un vistazo, y solo si lo activas: el tiempo de Open-Meteo y los marcadores de ESPN. Tu calendario nunca sale del teléfono.',
  'inst.title':'Se instala en un minuto',
  'inst.1.t':'Descarga','inst.1.d':'Baja el APK de la última versión en GitHub y ábrelo. Android te pedirá permitir instalaciones desde el navegador.',
  'inst.2.t':'Sigue la guía de inicio','inst.2.d':'Te lleva paso a paso por el acceso a notificaciones y el servicio de accesibilidad.',
  'inst.3.t':'Si un interruptor sale en gris','inst.3.d':'Android 13+ lo bloquea en apps instaladas a mano: Ajustes → Aplicaciones → Material Island → ⋮ → Permitir ajustes restringidos.',
  'inst.xiaomi':'<b>Xiaomi, Redmi y POCO:</b> activa también el Inicio automático y pon el Ahorro de batería en Sin restricciones. La app te muestra un atajo para cada uno.',
  'shz.t':'¿Usas Shizuku? Inícialo de nuevo después de reiniciar',
  'shz.lead':'Shizuku se detiene cada vez que reinicias el teléfono. Vuelve a iniciarlo y abre Material Island una vez para que oculte otra vez los iconos de notificaciones de Android.',
  'shz.1':'Empareja una sola vez (Android 11+, Wi-Fi): <b>Ajustes → Sistema → Opciones para desarrolladores → Depuración inalámbrica</b>, actívala y toca <b>Vincular dispositivo con código de vinculación</b>.',
  'shz.2':'Sin cerrar esa pantalla, abre Shizuku y toca <b>Emparejar</b>. Escribe el código de 6 cifras en la notificación de Shizuku.',
  'shz.3':'Después de cada reinicio: abre Shizuku, toca <b>Iniciar</b> y luego abre Material Island.',
  'shz.err':'Si Shizuku dice <i>“Please go through the pairing step first”</i>, nunca se emparejó en este teléfono. Haz los pasos 1 y 2 una vez, o inícialo desde un ordenador con la depuración USB activada:',
  'shz.ok':'Debe terminar con <code>shizuku_starter exit with 0</code>.',
  'inst.adb':'¿Prefieres ADB? Una línea lo concede todo y se salta la pantalla de ajustes restringidos:',
  'foot.made':'Hecho por JotnarDev. Licencia MIT. Sin relación con Google.','foot.issues':'Reportar un problema','foot.privacy':'Política de privacidad','foot.photo':'Foto de la tarjeta del Espejo:'
};

// Hero activities: the sentence and the pill change together.
const HERO = [
  {id:'music', en:['Music','Your music','lives in your camera.'], es:['Música','Tu música','vive en tu cámara.'], text:'Demo song', tint:'#F99C7C', dot:'#C0583A', trail:'eq'},
  {id:'timer', en:['Timer','Your timer','counts down by the camera.'], es:['Temporizador','Tu temporizador','cuenta junto a la cámara.'], text:'4:58', tint:'#FFB59A', dot:'#7A4636'},
  {id:'nav',   en:['Navigation','Your next turn','waits by the camera.'], es:['Navegación','Tu próximo giro','espera junto a la cámara.'], text:'350 m', tint:'#A8C7FA', dot:'#0842A0'},
  {id:'ride',  en:['Ride','Your ride','arrives at the camera.'], es:['Viaje','Tu viaje','llega a la cámara.'], text:'3 min', tint:'#C2E7B5', dot:'#2E6B2A'},
  {id:'code',  en:['Code','Your code','copies from the camera.'], es:['Código','Tu código','se copia desde la cámara.'], text:'482 913', tint:'#F99C7C', dot:'#3A2A26'},
];

const ACTS = [
  {img:'music-expanded', shape:'cookie9', en:['Music','Album colour, wavy progress, controls'], es:['Música','Color de la carátula, progreso ondulado, controles']},
  {img:'media/call.webp', shape:'clover4', en:['Calls','Answer, hang up, mute, speaker'], es:['Llamadas','Contestar, colgar, silenciar, altavoz']},
  {img:'media/timer.webp', shape:'sunny', en:['Timers','Countdown with pause and add a minute'], es:['Temporizadores','Cuenta atrás con pausa y +1 minuto']},
  {img:'nav-expanded', shape:'gem', en:['Navigation','Next turn and distance from Maps'], es:['Navegación','Próximo giro y distancia desde Maps']},
  {img:'media/message.webp', shape:'cookie6', en:['Messages','Reply without leaving the app'], es:['Mensajes','Responde sin salir de la app']},
  {img:'media/ride.webp', shape:'cookie12', en:['Rides','Driver, car and arrival time'], es:['Viajes','Conductor, coche y hora de llegada']},
  {img:'delivery-expanded', shape:'flower', en:['Food orders','From the kitchen to your door'], es:['Pedidos','De la cocina a tu puerta']},
  {img:'package-expanded', shape:'pentagon', en:['Packages','Every stage of the shipment'], es:['Paquetes','Cada etapa del envío']},
  {img:'buds-expanded', shape:'cookie4', en:['Earbuds','Battery of each bud and the case'], es:['Auriculares','Batería de cada auricular y del estuche']},
  {img:'speaker-expanded', shape:'sunny', en:['Speakers & laptops','Connected devices and their battery'], es:['Altavoces y portátiles','Dispositivos conectados y su batería']},
  {img:'privacy-expanded', shape:'clover4', en:['Camera & mic','Which app is using them, right now'], es:['Cámara y micro','Qué app los está usando, ahora mismo']},
  {img:'media/activities.webp', shape:'cookie9', en:['Several at once','Swipe the open card through them, with page dots'], es:['Varias a la vez','Desliza la tarjeta abierta para recorrerlas, con puntos de página']},
  {img:'media/music-gestures.webp', shape:'flower', en:['Music gestures','Swipe the pill: next, back, pause'], es:['Gestos de música','Desliza la píldora: siguiente, anterior, pausa']},
  {img:'media/flashlight.webp', shape:'sunny', en:['Flashlight','Swipe to change the brightness, tap to turn it off'], es:['Linterna','Desliza para cambiar el brillo, toca para apagarla']},
  {img:'mirror-pov', shape:'cookie12', en:['Mirror','Front camera with a ring light, from the camera'], es:['Espejo','Cámara delantera con aro de luz, desde la cámara']},
  {img:'missed-expanded', shape:'gem', en:['Missed calls','Call back or text from the island'], es:['Llamadas perdidas','Devuelve la llamada o escribe desde la isla']},
];

const STYLES = {
  morph:{img:'media/morph.webp', en:'The camera ring stretches into the island and back with one expressive spring. The default, and the calmest.', es:'El aro de la cámara se estira hasta ser la isla y vuelve con un solo muelle expresivo. La opción por defecto y la más tranquila.'},
  drop:{img:'media/liquid-drop.webp', en:'A drop pulls away from the camera on a liquid neck, falls, bounces and opens into the island below it.', es:'Una gota se separa de la cámara con un cuello líquido, cae, rebota y se abre en la isla, justo debajo.'},
  bar:{img:'img/liquid-bar.png', en:'The camera melts sideways into a bar that stays joined to it, like a drop of ink spreading along the edge.', es:'La cámara se derrite hacia los lados en una barra que sigue unida a ella, como una gota de tinta que se extiende por el borde.'},
};

/* ---------- springs ---------- */
function spring(from, to, {damping=.8, stiffness=380}={}, onFrame, onEnd){
  if (reduce){ onFrame(to); onEnd&&onEnd(); return ()=>{}; }
  let x=from, v=0, last=performance.now(), raf, w=Math.sqrt(stiffness), c=2*damping*w;
  const tick = now => {
    let dt=Math.min(.064,(now-last)/1000); last=now;
    for (let i=0;i<8;i++){ const h=dt/8, a=-stiffness*(x-to)-c*v; v+=a*h; x+=v*h; }
    onFrame(x);
    if (Math.abs(x-to)<1e-3 && Math.abs(v)<1e-3){ onFrame(to); onEnd&&onEnd(); return; }
    raf=requestAnimationFrame(tick);
  };
  raf=requestAnimationFrame(tick);
  return ()=>cancelAnimationFrame(raf);
}

/* ---------- shapes: polar approximations of the M3 shape library ---------- */
const N=144;
const SHAPES = {
  circle:t=>1,
  cookie4:t=>.86+.1*Math.cos(4*t), cookie6:t=>.88+.08*Math.cos(6*t), cookie9:t=>.9+.07*Math.cos(9*t), cookie12:t=>.91+.06*Math.cos(12*t),
  clover4:t=>.62+.36*Math.pow(Math.abs(Math.cos(2*t)),.7),
  sunny:t=>.9+.07*Math.sign(Math.cos(8*t))*Math.pow(Math.abs(Math.cos(8*t)),.6),
  flower:t=>.78+.2*Math.pow(Math.abs(Math.cos(4*t)),1.4),
  gem:t=>poly(6,t,.12), pentagon:t=>poly(5,t-Math.PI/2,.1),
};
function poly(n,t,round){ const s=2*Math.PI/n, a=((t%s)+s)%s-s/2, r=Math.cos(Math.PI/n)/Math.cos(a); return Math.min(1,r*(1-round)+round); }
const radii = name => Array.from({length:N},(_,i)=>SHAPES[name](i/N*2*Math.PI));
function pathOf(r, rot=0, cx=50, cy=50, R=48){
  let d=''; for (let i=0;i<N;i++){ const t=i/N*2*Math.PI+rot; d+=(i?'L':'M')+(cx+R*r[i]*Math.cos(t)).toFixed(2)+' '+(cy+R*r[i]*Math.sin(t)).toFixed(2); }
  return d+'Z';
}
function shapeSvg(name, color){ return `<svg viewBox="0 0 100 100" aria-hidden="true"><path fill="${color}" d="${pathOf(radii(name))}"/></svg>`; }

class Morph {
  constructor(path, name){ this.path=path; this.cur=radii(name); this.rot=0; this.draw(); }
  to(name){
    const a=this.cur.slice(), b=radii(name), r0=this.rot; this.stop&&this.stop();
    this.stop=spring(0,1,{damping:.8,stiffness:200},p=>{ this.cur=a.map((v,i)=>v+(b[i]-v)*p); this.rot=r0+p*Math.PI/4; this.draw(); });
  }
  draw(){ this.path.setAttribute('d', pathOf(this.cur, this.rot)); }
}

/* ---------- language ---------- */
let lang = localStorage.getItem('lang') || ((navigator.language||'en').startsWith('es') ? 'es' : 'en');
const EN = {};
document.querySelectorAll('[data-i18n]').forEach(el => EN[el.dataset.i18n]=el.innerHTML);
function applyLang(){
  document.documentElement.lang=lang;
  document.querySelectorAll('[data-i18n]').forEach(el => { const k=el.dataset.i18n; el.innerHTML = lang==='es' ? (ES[k]??EN[k]) : EN[k]; });
  $('#lang').textContent = lang==='es' ? 'EN' : 'ES';
  buildHeroButtons(); buildActs(); setStyle(curStyle, true); setHero(cur, true);
}
$('#lang').addEventListener('click', ()=>{ lang = lang==='es'?'en':'es'; localStorage.setItem('lang',lang); applyLang(); });

/* ---------- hero: island in the sentence ---------- */
const island=$('#island'), sent=$('.sentence'), A=$('.sent-a'), B=$('.sent-b'), txt=$('.island-text');
const deco=new Morph($('.deco path'),'cookie12'); const decoCycle=['cookie12','clover4','sunny','cookie9','flower'];
let cur=0, auto=true, timer;
function setHero(i, instant){
  cur=i; const h=HERO[i], [,a,b]=h[lang];
  const w0=island.offsetWidth;
  island.style.width='auto';
  txt.textContent=h.text; island.dataset.trail=h.trail||'none';
  island.style.setProperty('--tint',h.tint); island.style.setProperty('--dot',h.dot);
  const w1=island.offsetWidth;
  if (!instant && !reduce){ island.style.width=w0+'px'; island.offsetWidth; island.style.width=w1+'px'; }
  else island.style.width='auto';
  if (instant || reduce){ A.textContent=a; B.textContent=b; }
  else { sent.classList.add('swap'); setTimeout(()=>{ A.textContent=a; B.textContent=b; sent.classList.remove('swap'); },200); deco.to(decoCycle[i%decoCycle.length]); }
  document.querySelectorAll('#acts button').forEach((btn,j)=>btn.setAttribute('aria-checked', j===i));
}
function buildHeroButtons(){
  const box=$('#acts'); box.innerHTML='';
  box.setAttribute('aria-label', lang==='es'?'Actividad':'Activity');
  HERO.forEach((h,i)=>{ const b=document.createElement('button'); b.type='button'; b.setAttribute('role','radio'); b.textContent=h[lang][0];
    b.addEventListener('click',()=>{ auto=false; clearInterval(timer); setHero(i); }); box.appendChild(b); });
}
function startAuto(){ if (reduce) return; timer=setInterval(()=>{ if (auto && !document.hidden) setHero((cur+1)%HERO.length); },3600); }

/* ---------- activities list ---------- */
let actSel=0;
function buildActs(){
  const ul=$('#actList'); ul.innerHTML='';
  ACTS.forEach((a,i)=>{
    const li=document.createElement('li'), b=document.createElement('button');
    b.type='button'; b.setAttribute('role','option'); b.setAttribute('aria-selected', i===actSel);
    b.innerHTML = shapeSvg(a.shape,'var(--primary)') + `<span><span class="t">${a[lang][0]}</span><span class="d">${a[lang][1]}</span></span>`;
    b.addEventListener('click',()=>selectAct(i)); li.appendChild(b); ul.appendChild(li);
  });
  showAct(actSel, true);
  watchActs();
}
/* Al desplazarse, la actividad que pasa por el centro de la pantalla se muestra sola (la imagen queda fija). */
let actObs=null;
function watchActs(){
  if (actObs) actObs.disconnect();
  if (!('IntersectionObserver' in window)) return;
  const mobile = matchMedia('(max-width:900px)').matches;
  actObs = new IntersectionObserver(es=>{
    for (const e of es) if (e.isIntersecting) {
      const i=[...document.querySelectorAll('#actList li')].indexOf(e.target);
      if (i>=0 && i!==actSel) selectAct(i);
    }
  }, {rootMargin: mobile ? '-62% 0px -30% 0px' : '-48% 0px -48% 0px'});
  document.querySelectorAll('#actList li').forEach(li=>actObs.observe(li));
}
addEventListener('resize', ()=>{ clearTimeout(watchActs.t); watchActs.t=setTimeout(watchActs,200); });
function selectAct(i){ actSel=i; document.querySelectorAll('#actList button').forEach((b,j)=>b.setAttribute('aria-selected', j===i)); showAct(i); }
function showAct(i, instant){
  const img=$('#actImg'), a=ACTS[i];
  const swap=()=>{ img.src = a.img.includes('/') ? a.img : `img/${a.img}.png`; img.alt=a[lang][0]+' — '+a[lang][1]; $('#actCap').textContent=a[lang][1]+'.'; img.classList.remove('out'); };
  if (instant||reduce) return swap();
  img.classList.add('out'); setTimeout(swap,180);
}

/* ---------- open styles ---------- */
let curStyle='morph';
function setStyle(k, instant){
  curStyle=k; const s=STYLES[k], img=$('#styleImg');
  document.querySelectorAll('.cbtn').forEach(b=>{ const on=b.dataset.style===k; b.classList.toggle('sel',on); b.setAttribute('aria-checked',on); });
  $('#styleName').textContent=document.querySelector(`.cbtn[data-style="${k}"]`).textContent;
  $('#styleText').textContent=s[lang];
  if (!img.src.endsWith(s.img)) img.src=s.img;
  img.alt=s[lang];
}
document.querySelectorAll('.cbtn').forEach(b=>b.addEventListener('click',()=>setStyle(b.dataset.style)));


/* ---------- logo: the island drops from the camera inside an M3 Cookie ---------- */
const FASTS={z:.6,k:800}, DEFS={z:.8,k:380}, SLOWS={z:.8,k:200};
function springAt(t,s,from,to){ if(t<=0) return from; const w=Math.sqrt(s.k), z=s.z, wd=w*Math.sqrt(1-z*z);
  return to+(from-to)*Math.exp(-z*w*t)*(Math.cos(wd*t)+(z*w/wd)*Math.sin(wd*t)); }
function cookie9(scale,amp,rot){ let d=''; for(let i=0;i<180;i++){const t=i/180*2*Math.PI, r=116*scale*(1-amp+amp*Math.cos(9*(t-rot)));
  d+=(i?'L':'M')+(128+r*Math.cos(t-Math.PI/2)).toFixed(2)+' '+(128+r*Math.sin(t-Math.PI/2)).toFixed(2);} return d+'Z'; }
function pillD(cx,cy,hw,hh){ hw=Math.max(hw,hh); return `M${cx-hw+hh} ${cy-hh}H${cx+hw-hh}A${hh} ${hh} 0 0 1 ${cx+hw-hh} ${cy+hh}H${cx-hw+hh}A${hh} ${hh} 0 0 1 ${cx-hw+hh} ${cy-hh}Z`; }
let logoId=0;
class Logo {
  constructor(svg){ const i=logoId++; this.svg=svg;
    svg.innerHTML=`<defs><filter id="lg${i}" x="-20%" y="-20%" width="140%" height="140%"><feGaussianBlur stdDeviation="6"/><feColorMatrix values="1 0 0 0 0 0 1 0 0 0 0 0 1 0 0 0 0 0 24 -11"/></filter>
      <mask id="lm${i}"><rect width="256" height="256" fill="#fff"/><g filter="url(#lg${i})" fill="#000"><circle cx="128" cy="94" r="0"/><rect x="128" y="94" width="0" height="0"/><path/></g></mask></defs>
      <path class="anim" mask="url(#lm${i})"/><path class="final" fill-rule="evenodd" d="${svg.dataset.final}"/>`;
    [this.cam,this.neck,this.drop]=svg.querySelectorAll('mask g > *'); this.a=svg.querySelector('.anim'); this.f=svg.querySelector('.final');
    this.show(true);
  }
  show(done){ this.f.style.display=done?'':'none'; this.a.style.display=done?'none':''; }
  play(){ if(reduce||this.running) return; this.running=true; this.show(false); const t0=performance.now();
    const step=now=>{ const t=(now-t0)/1000;
      this.a.setAttribute('d',cookie9(Math.max(0,springAt(t,DEFS,0,1)),springAt(t-.1,SLOWS,0,.06),springAt(t,SLOWS,-.7,0)));
      this.cam.setAttribute('r',Math.max(0,springAt(t-.35,FASTS,0,18)).toFixed(2));
      const on=t>.7, dy=springAt(t-.7,DEFS,94,146), hw=springAt(t-1,FASTS,13,78), hh=springAt(t-1,FASTS,13,22), nw=on?9+13*springAt(t-1,DEFS,0,1):0;
      this.drop.setAttribute('d',on?pillD(128,dy,hw,hh):'');
      this.neck.setAttribute('x',128-nw/2); this.neck.setAttribute('width',nw); this.neck.setAttribute('rx',nw/2); this.neck.setAttribute('height',on?Math.max(0,dy-94):0);
      if(t<2.2) requestAnimationFrame(step); else { this.show(true); this.running=false; } };
    requestAnimationFrame(step); }
}
const barLogo=new Logo(document.querySelector('.logo-bar')), footLogo=new Logo(document.querySelector('.logo-foot'));
barLogo.play(); document.querySelector('.brand').addEventListener('mouseenter',()=>barLogo.play());
new IntersectionObserver(es=>es.forEach(e=>{ if(e.isIntersecting) footLogo.play(); }),{threshold:.6}).observe(footLogo.svg);

applyLang(); startAuto();
})();
