"""Generates the lychee vector drawables. Run from the project root: python art.py"""
import math
R='app/src/main/res/drawable/'
def bumpy(cx,cy,r,n=22,b=.045):
    p=[]
    for i in range(n):
        a=2*math.pi*i/n; m=a+math.pi/n; e=a+2*math.pi/n
        pt=lambda t,k:f'{cx+r*k*math.cos(t):.2f},{cy+r*k*math.sin(t):.2f}'
        if i==0:p.append('M'+pt(a,1))
        p.append('Q'+pt(m,1+2*b)+' '+pt(e,1))
    return ''.join(p)+'Z'
def circ(x,y,r):return f'M{x-r:.2f},{y:.2f}a{r:.2f},{r:.2f} 0 1,0 {2*r:.2f},0a{r:.2f},{r:.2f} 0 1,0 {-2*r:.2f},0Z'
def path(d,c,extra=''):return f'<path android:pathData="{d}" android:fillColor="{c}" {extra}/>'
def grad(d,cx,cy,r,stops):
    it=''.join(f'<item android:offset="{o}" android:color="{c}"/>' for o,c in stops)
    return f'<path android:pathData="{d}"><aapt:attr name="android:fillColor"><gradient android:type="radial" android:centerX="{cx:.2f}" android:centerY="{cy:.2f}" android:gradientRadius="{r:.2f}">{it}</gradient></aapt:attr></path>'
def scales(cx,cy,r,keep=lambda x,y:True):
    d1=d2='';s=r*.3
    for j in range(-4,5):
        for i in range(-4,5):
            x=(i+(j%2)/2)*s;y=j*s*.86;q=math.hypot(x,y)/r
            if q<.88 and keep(cx+x,cy+y):
                k=s*.34*(1-.45*q*q)
                d1+=circ(cx+x,cy+y,k);d2+=circ(cx+x-k*.3,cy+y-k*.3,k*.45)
    return path(d1,'#40801030')+path(d2,'#59FFC2CC')
def fruit(cx,cy,r):
    return grad(bumpy(cx,cy,r),cx-r*.35,cy-r*.4,r*1.6,[(0,'#FFFF7F93'),(.45,'#FFE23A5E'),(1,'#FF9C1738')])+scales(cx,cy,r)
def peeled(cx,cy,r):
    o=grad(circ(cx,cy,r*.95),cx-r*.3,cy-r*.4,r*1.5,[(0,'#FFFFFFFF'),(.6,'#FFFFEDE8'),(1,'#FFF0BDC0')])
    o+=path(circ(cx+r*.12,cy-r*.12,r*.36),'#268A4A38')
    o+=path(f'M{cx-r*.62:.2f},{cy-r*.2:.2f}Q{cx-r*.55:.2f},{cy-r*.68:.2f} {cx-r*.1:.2f},{cy-r*.74:.2f}Q{cx-r*.45:.2f},{cy-r*.55:.2f} {cx-r*.62:.2f},{cy-r*.2:.2f}Z','#CCFFFFFF')
    n=7;pts=[]
    for i in range(n+1):
        x=cx+r*(1-2*i/n);y=cy+r*(.12 if i%2 else .34)
        if i in(0,n):y=cy+r*.1;x=cx+math.copysign(r*.99,x-cx)
        pts.append(f'L{x:.2f},{y:.2f}')
    d=f'M{cx-r*.99:.2f},{cy+r*.1:.2f}A{r:.2f},{r:.2f} 0 0,0 {cx+r*.99:.2f},{cy+r*.1:.2f}'+''.join(pts[1:-1])+'Z'
    o+=grad(d,cx-r*.35,cy+r*.1,r*1.4,[(0,'#FFF2607B'),(.5,'#FFD93257'),(1,'#FF9C1738')])
    return o+scales(cx,cy,r,lambda x,y:y>cy+r*.42)
def leaf(x,y,l,ang,c='#FF6FAF5C'):
    a=math.radians(ang);f=lambda u,v:f'{x+l*(u*math.cos(a)-v*math.sin(a)):.2f},{y+l*(u*math.sin(a)+v*math.cos(a)):.2f}'
    return path(f'M{f(0,0)}Q{f(.45,-.42)} {f(1,0)}Q{f(.45,.42)} {f(0,0)}Z',c)+f'<path android:pathData="M{f(0,0)}L{f(.85,0)}" android:strokeColor="#803F7034" android:strokeWidth="{l*.05:.2f}"/>'
def stem(d,w):return f'<path android:pathData="{d}" android:strokeColor="#FF8A5A3C" android:strokeWidth="{w}" android:strokeLineCap="round"/>'
def save(n,vp,dp,body):
    open(R+n+'.xml','w').write(f'<?xml version="1.0" encoding="utf-8"?>\n<vector xmlns:android="http://schemas.android.com/apk/res/android" xmlns:aapt="http://schemas.android.com/aapt" android:width="{dp}dp" android:height="{dp}dp" android:viewportWidth="{vp}" android:viewportHeight="{vp}">\n'+body.replace('/><','/>\n<')+'\n</vector>\n')
save('lychee',48,24,stem('M24,12Q24,7 27,4',2)+leaf(25,8,17,-8)+fruit(24,28,17.5))
save('lychee_pair',108,108,stem('M42,40Q44,24 56,18M68,44Q66,28 56,18',2.5)+leaf(56,18,32,12)+leaf(54,19,28,165,'#FF8CC777')+peeled(71,65,26)+fruit(38,63,27))
save('ic_launcher_fg',108,108,stem('M44,46Q46,34 55,30M65,48Q63,36 55,30',2)+leaf(55,30,22,10)+leaf(54,31,18,168,'#FF8CC777')+peeled(66,61,16.5)+fruit(43,60,17.5))
mono=lambda c,r:path(bumpy(c,c*1.12,r),'#FFFFFFFF')
save('ic_mono',108,108,path(bumpy(54,60,19),'#FFFFFFFF')+leaf(54,40,22,-20,'#FFFFFFFF'))
save('ic_stat',24,24,path(bumpy(12,14,7.6,14),'#FFFFFFFF')+path('M12,6Q15,1 21,3Q18,7.5 12,6Z','#FFFFFFFF'))
save('seed',48,24,path('M24,6Q38,16 34,32Q31,42 24,42Q17,42 14,32Q10,16 24,6Z','#FF8A4A38')+path('M20,14Q15,22 18,32Q14,22 20,14Z','#99FFD9CC'))
