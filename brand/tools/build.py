# Helpers for kit.py: wordmark outlines (Google Sans Flex), M3 cookie shapes, pills.
import math
from fontTools.ttLib import TTFont
from fontTools.varLib.instancer import instantiateVariableFont
from fontTools.pens.svgPathPen import SVGPathPen
from fontTools.pens.transformPen import TransformPen

INK='#111318'
def wordmark(text, wght=600, rond=100, opsz=144, track=-0.02, size=100):
    f=TTFont('GoogleSansFlex-variable-latin.woff2'); f=instantiateVariableFont(f,{'wght':wght,'ROND':rond,'opsz':opsz,'wdth':100,'slnt':0})
    gs=f.getGlyphSet(); cmap=f.getBestCmap(); upm=f['head'].unitsPerEm; s=size/upm
    asc=f['hhea'].ascent; pen=SVGPathPen(gs); x=0
    for ch in text:
        g=cmap[ord(ch)]
        tp=TransformPen(pen,(s,0,0,-s,x,asc*s)); gs[g].draw(tp); x+=gs[g].width*s+track*size
    capH=f['OS/2'].sCapHeight*s
    return pen.getCommands(), x-track*size, asc*s, capH

def f2(v): return f'{v:.2f}'

# ---- A: Gota — camera dot above, island below, joined by a liquid neck (the Liquid drop style)
def gota():
    cx,cy,r=128,92,24; top,bot,L,R=136,190,16,240; pr=(bot-top)/2; f=34
    dy=top-f-cy; d=math.sqrt((r+f)**2-dy**2)
    out=[]
    for sgn in(-1,1):
        Fx=cx+sgn*d; Fy=top-f; vx,vy=(Fx-cx)/(r+f),(Fy-cy)/(r+f)
        out.append(((cx+vx*r,cy+vy*r),(Fx,top)))
    (pl,ll),(pr_,lr)=out
    p=(f"M{L+pr} {top} L{f2(ll[0])} {top} A{f} {f} 0 0 0 {f2(pl[0])} {f2(pl[1])} "
       f"A{r} {r} 0 1 1 {f2(pr_[0])} {f2(pr_[1])} A{f} {f} 0 0 0 {f2(lr[0])} {top} "
       f"L{R-pr} {top} A{pr} {pr} 0 0 1 {R-pr} {bot} L{L+pr} {bot} A{pr} {pr} 0 0 1 {L+pr} {top}Z")
    return p

# ---- polar cookie (M3 shape library) as smooth cubic Béziers via Catmull-Rom
def cookie(cx,cy,R,n,amp,samples_per=6,rot=0):
    N=n*samples_per; pts=[]
    for i in range(N):
        t=2*math.pi*i/N+rot; rr=R*(1-amp+amp*math.cos(n*(t-rot)))
        pts.append((cx+rr*math.cos(t),cy+rr*math.sin(t)))
    d=f"M{f2(pts[0][0])} {f2(pts[0][1])}"
    for i in range(N):
        p0,p1,p2,p3=pts[i-1],pts[i],pts[(i+1)%N],pts[(i+2)%N]
        c1=(p1[0]+(p2[0]-p0[0])/6,p1[1]+(p2[1]-p0[1])/6); c2=(p2[0]-(p3[0]-p1[0])/6,p2[1]-(p3[1]-p1[1])/6)
        d+=f"C{f2(c1[0])} {f2(c1[1])} {f2(c2[0])} {f2(c2[1])} {f2(p2[0])} {f2(p2[1])}"
    return d+"Z"

def pill(L,T,R,B):
    r=(B-T)/2
    return f"M{L+r} {T} L{R-r} {T} A{r} {r} 0 0 1 {R-r} {B} L{L+r} {B} A{r} {r} 0 0 1 {L+r} {T}Z"
def circle(cx,cy,r): return f"M{cx-r} {cy} A{r} {r} 0 1 0 {cx+r} {cy} A{r} {r} 0 1 0 {cx-r} {cy}Z"

# ---- B: Lente — an M3 12-sided cookie with the island cut out of it, camera dot inside
def lente():
    return cookie(128,128,116,12,0.045,rot=-math.pi/2) + " " + pill(60,92,196,140)

# ---- C: Split Expressive — the island pill and its second activity, now an M3 9-sided cookie
def split():
    return pill(16,88,156,168) + " " + cookie(200,128,40,9,0.08,rot=-math.pi/2)

def svg(d,fill=INK,rule='evenodd',vb='0 0 256 256'):
    return f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="{vb}"><path fill="{fill}" fill-rule="{rule}" d="{d}"/></svg>\n'

