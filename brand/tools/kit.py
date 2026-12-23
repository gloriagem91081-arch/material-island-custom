# Material Island identity v2 — "Gota en Cookie": an M3 9-sided Cookie with the island
# cut out of it, hanging from the camera on a liquid neck. Everything is built from arcs,
# tangent fillets and a smooth polar cookie; the wordmark is Google Sans Flex 600 ROND 100.
import math, os
exec(open('build.py').read().split("marks=")[0])   # wordmark(), cookie(), svg(), f2()

INK='#111318'; B40='#0B57D0'; B80='#A8C7FA'; B90='#D3E3FD'; ON_DARK='#E2E2E9'

def gota(cx,cy,r,top,bot,L,R,f):
    pr=(bot-top)/2; d=math.sqrt((r+f)**2-(top-f-cy)**2); pts=[]
    for sgn in(-1,1):
        Fx=cx+sgn*d; vx,vy=(Fx-cx)/(r+f),(top-f-cy)/(r+f); pts.append(((cx+vx*r,cy+vy*r),(Fx,top)))
    (pl,ll),(pr_,lr)=pts
    return (f"M{L+pr} {top}L{f2(ll[0])} {top}A{f} {f} 0 0 0 {f2(pl[0])} {f2(pl[1])}"
       f"A{r} {r} 0 1 1 {f2(pr_[0])} {f2(pr_[1])}A{f} {f} 0 0 0 {f2(lr[0])} {top}"
       f"L{R-pr} {top}A{pr} {pr} 0 0 1 {R-pr} {bot}L{L+pr} {bot}A{pr} {pr} 0 0 1 {L+pr} {top}Z")

COOKIE=cookie(128,128,116,9,0.06,rot=-math.pi/2)
SYMBOL=COOKIE+gota(128,94,18,126,170,50,206,22)
SMALL=cookie(128,128,120,9,0.055,rot=-math.pi/2)+gota(128,90,24,124,180,44,212,18)
os.makedirs('out',exist_ok=True)
def w(name,txt): open(f'out/{name}','w').write(txt)

for name,d in (('symbol',SYMBOL),('symbol-small',SMALL)):
    w(f'{name}.svg',svg(d,INK))
w('symbol-white.svg',svg(SYMBOL,'#FFFFFF')); w('symbol-blue.svg',svg(SYMBOL,B40)); w('symbol-blue-80.svg',svg(SYMBOL,B80))

wm,ww,asc,cap=wordmark('Material Island',wght=600,rond=100,opsz=144,track=-0.02)
w('wordmark.svg',f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {ww:.0f} 120"><path fill="{INK}" d="{wm}"/></svg>\n')

def lockup(sym_fill,word_fill,name):
    sc=0.40*256/cap; gap=56; W=256+gap+ww*sc; ty=128-asc*sc+cap*sc/2
    w(name,f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {W:.0f} 256"><path fill="{sym_fill}" fill-rule="evenodd" d="{SYMBOL}"/>'
          f'<path fill="{word_fill}" transform="translate({256+gap} {ty:.2f}) scale({sc:.4f})" d="{wm}"/></svg>\n')
lockup(INK,INK,'lockup-horizontal.svg'); lockup(B40,INK,'lockup-horizontal-color.svg')
lockup(B80,ON_DARK,'lockup-horizontal-color-dark.svg'); lockup('#FFFFFF','#FFFFFF','lockup-horizontal-white.svg')
# stacked
sc=0.30*256/cap; W=max(256,ww*sc)+32; sx=(W-256)/2; ty=256+48+cap*sc-asc*sc
w('lockup-stacked.svg',f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {W:.0f} {256+48+cap*sc+24:.0f}"><path fill="{INK}" fill-rule="evenodd" transform="translate({sx:.2f} 0)" d="{SYMBOL}"/>'
      f'<path fill="{INK}" transform="translate({(W-ww*sc)/2:.2f} {ty:.2f}) scale({sc:.4f})" d="{wm}"/></svg>\n')
# app icons (store / previews): symbol at 62% on a tile
def appicon(bg,fg,name,rx=56):
    s=0.62; t=128*(1-s)
    w(name,f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 256 256"><rect width="256" height="256" rx="{rx}" fill="{bg}"/>'
          f'<path fill="{fg}" fill-rule="evenodd" transform="translate({t:.2f} {t:.2f}) scale({s})" d="{SYMBOL}"/></svg>\n')
appicon(B90,INK,'app-icon.svg'); appicon(INK,B80,'app-icon-dark.svg')
appicon(B90,INK,'app-icon-square.svg',rx=0)

# Android vector drawables (adaptive icon 108dp, safe zone 66dp)
def avd(fill,d,scale,vp=108,size=108,comment=''):
    t=(vp-256*scale)/2
    return (f'<vector xmlns:android="http://schemas.android.com/apk/res/android"\n    android:width="{size}dp" android:height="{size}dp" android:viewportWidth="{vp}" android:viewportHeight="{vp}">\n'
            f'    <!-- {comment} -->\n    <group android:translateX="{t:.3f}" android:translateY="{t:.3f}" android:scaleX="{scale}" android:scaleY="{scale}">\n'
            f'        <path android:fillColor="{fill}" android:fillType="evenOdd" android:pathData="{d}" />\n    </group>\n</vector>\n')
C='Material Island · "Gota en Cookie": la isla cuelga de la cámara dentro de una Cookie de 9 lados'
w('ic_launcher_foreground.xml',avd(INK,SYMBOL,0.26,comment=C))
w('ic_launcher_monochrome.xml',avd('#FFFFFF',SYMBOL,0.26,comment=C))
w('ic_tile.xml',avd('#FFFFFF',SMALL,0.92*24/256*256/24,vp=256,size=24,comment='Versión pequeña para el mosaico de ajustes rápidos').replace('android:scaleX="0.92" android:scaleY="0.92"','android:scaleX="0.92" android:scaleY="0.92"'))
print('kit ok', round(ww), round(cap,1))
