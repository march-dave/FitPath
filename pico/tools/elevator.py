"""Build FitPath's full-scale elevator.glb using only Python 3's standard library.

All units are metres, +Y up, cabin toward -Z. The lift's front face is z=.10
and its cabin starts at z=0. The clear passage is .90 by 2.10. Recessed
lighting, buttons, panels and the handrail leave the full 1.55 by 1.50 cabin
clear. The floor is at y=0. No sofa, route, or camera is embedded.
"""
import json
import random
import struct
import zlib
from math import sqrt, sin, cos, pi, exp
from pathlib import Path

OUT = Path(__file__).resolve().parents[1] / "src/main/assets"
rng = random.Random(102)
mesh = {}
up, front, right = (0, 1, 0), (0, 0, 1), (1, 0, 0)
# Metallic, roughness, emissive factor
paints = {
    'Travertine': (0, .68, None),
    'Walnut': (0, .66, None),
    'Enamel': (.07, .54, None),
    'Bronze': (.38, .39, None),
    'Lacquer': (.08, .75, None),
    'Soffit': (0, .86, (.41, .395, .35)),
    'Alabaster': (0, .6, (1, .84, .60)),
    'Opal': (0, .55, (.76, .66, .49)),
    'Jade': (0, .56, (.12, .96, .66)),
}
ink, teal, green = '272d2c', '184741', '29665d'
bronze, gold, glint, dark = 'a36d3d', 'dfa760', 'ffe0a0', '6f482f'
wood, oak, shadow = 'a66943', 'be8454', '573625'

def sub(a,b):return tuple(x-y for x,y in zip(a,b))
def add(a,b):return tuple(x+y for x,y in zip(a,b))
def mul(a,m):return tuple(x*m for x in a)
def cross(a,b):
    x,y,z=a
    u,v,w=b
    return y*w-z*v,z*u-x*w,x*v-y*u
def dot(a,b):return sum(x*y for x,y in zip(a,b))
def unit(a):return mul(a,1/sqrt(dot(a,a)))
def rgb(h):return tuple(((v+14.025)/269.025)**2.4 for v in bytes.fromhex(h))
def clamp(v):return min(1,max(0,v))
def occluded(d,w):return exp(-max(d,0)/w)
def pool(x,y):return exp(-x*x-y*y)

def face(m,points,normal,hue,fade=1,normals=None):
    vertices,ix,dedup=mesh.setdefault(m,([],[],{}))
    tint=rgb(hue)
    tri=cross(sub(points[1],points[0]),sub(points[2],points[0]))
    rev=dot(tri,normal)<0
    n=unit(mul(tri,-1 if rev else 1))
    inds=[]
    for i,p in enumerate(points):
        light=fade(p) if callable(fade) else fade
        col=tuple(round(clamp(v*light)*255)/255 for v in tint)
        x,y,z=p
        if m=='Walnut':
            u,v=y*.43,(x+z)*1.37
        elif m=='Bronze':
            u,v=(x+z)*.92,(y if abs(n[1])<.1 else z)*2.2
        else:
            u,v=((x if abs(n[0])<.1 else z)*.52, (y if abs(n[1])<.1 else z)*.74)
        vertex=(*p,*(normals[i] if normals else n),*col,1,u,v)
        if vertex not in dedup:
            dedup[vertex]=len(vertices)
            vertices.append(vertex)
        inds.append(dedup[vertex])
    if rev:inds.reverse()
    for i in range(2,len(inds)):
        ix.extend([inds[0],inds[i-1],inds[i]])

def seq(a,b,n):
    return [a+(b-a)*i/n for i in range(n+1)]

def fade_at(d, width=.1, opacity=.40):
    return 1-opacity*occluded(d,width)

class Plane:
    """u is screen right and v is screen up. Relief projects toward the viewer."""
    def __init__(self,origin,u=right,v=up):
        self.origin,self.u,self.v=origin,u,v
        self.n=cross(u,v)

    def point(self,u,v,d=0):
        return add(self.origin,add(mul(self.n,d),add(mul(self.u,u),mul(self.v,v))))

    def poly(self,m,hue,points,d=0,light=1):
        face(m, [self.point(u,v,d) for u,v in points], self.n, hue, light)

    def rect(self,m,hue,a,b,c,e,d=0,light=1,nu=1,nv=1):
        us,vs=seq(a,c,nu),seq(b,e,nv)
        for u,w in zip(us,us[1:]):
            for v,h in zip(vs,vs[1:]):
                self.poly(m,hue,[(u,v),(w,v),(w,h),(u,h)],d,light)

    def rail(self,m,hue,a,b,c,e,d=0,h=.012,light=1,nv=1):
        a,c=sorted((a,c))
        b,e=sorted((b,e))
        self.rect(m,hue,a,b,c,e,d+h,light,1,nv)
        for x,y,z,w,n in [(a,b,c,b,mul(self.v,-1)),(c,b,c,e,self.u),
                          (c,e,a,e,self.v),(a,e,a,b,mul(self.u,-1))]:
            face(m,[self.point(x,y,d),self.point(z,w,d),self.point(z,w,d+h),
                    self.point(x,y,d+h)],n,hue,.62)

    def frame(self,m,hue,a,b,c,e,w,d=0,h=None):
        def part(x,y,u,v):
            if h:self.rail(m,hue,x,y,u,v,d,h)
            else:self.rect(m,hue,x,y,u,v,d)
        part(a,b,a+w,e)
        part(c-w,b,c,e)
        part(a+w,b,c-w,b+w)
        part(a+w,e-w,c-w,e)

    def disk(self,m,hue,x,y,r,d,n=32):
        self.poly(m,hue,[(x+r*cos(t),y+r*sin(t)) for t in seq(0,2*pi,n)[:-1]],d)

    def stroke(self,m,hue,a,b,c,e,w,d):
        scale=.5*w/sqrt((c-a)**2+(e-b)**2)
        x,y=(b-e)*scale,(c-a)*scale
        self.poly(m,hue,[(a+x,b+y),(c+x,e+y),(c-x,e-y),(a-x,b-y)],d)

    def arrow(self,m,hue,x,y,w,h,t,d):
        for s in (-1,1):
            self.poly(m,hue,[(x,y),(x+s*w,y-h),(x+s*w,y-h-t),(x,y-t)],d)

# Surface origins are offset to allow recessed trim, fittings and wall wash.
floor = Plane((0,0,0),right,(0,0,-1))
facade = Plane((0,0,.035))
rear = Plane((0,0,6.364),(-1,0,0))
car = Plane((0,0,-1.535))
lobby_top = Plane((0,2.608,0),right,front)
car_top = Plane((0,2.302,0),right,front)

def floor_light(p):
    x,_,z=p
    dx=2.5-abs(x)
    near=min(dx,z-.10,6.30-z)
    pool_light=sum(.18*pool((abs(x)-1.33)/.64,(z-k)/.78) for k in (1.02,3.15,5.28))
    door=.23*pool(x/.66,(z-.10)/.80)
    lamps=.25*pool((abs(x)-1.94)/.39,(z-.10)/.48)
    return (.93+pool_light+door+lamps)*fade_at(near,.25,.33)*fade_at(near,.039,.21)

def paving():
    # Rectified honed stone, narrow grout, flush brass and verde antique inlays.
    floor.rect('Travertine','a89479',-2.55,-6.38,2.55,-.025,-.002)
    xs,zs=seq(-2.54,2.54,6),seq(.1,6.365,8)
    def stone(x0,x1,z0,z1,hue):
        nu=max(1,round((x1-x0)/.119))
        nv=max(1,round((z1-z0)/.113))
        floor.rect('Travertine',hue,x0,-z1,x1,-z0,0,floor_light,nu,nv)
    # Recessed inlays are coplanar, with the stone cut around them.
    for a,c in zip(xs,xs[1:]):
        for z,t in zip(zs,zs[1:]):
            hue=rng.choice(('e0cfb4','e2d2b9','e6d7bd','e7d9bf'))
            l,r=a+.0015,c-.0015
            if max(abs(a),abs(c))>2.3:
                cuts=(l,-1.966,-1.857,r) if c<0 else (l,1.857,1.966,r)
                stone(cuts[0],cuts[1],z+.0015,t-.0015,hue)
                stone(cuts[2],cuts[3],z+.0015,t-.0015,hue)
            elif z==.1 and min(abs(a),abs(c))<.02:
                side=1 if c>.7 else -1
                w,h=.208,.115
                low,high=sorted((side*w,r if side>0 else l))
                stone(low,high,z+.0015,t-.0015,hue)
                za,zb=.447,.683
                for u,v,i,j in ((z+.0015,za,0,h),(za+.062,zb,h,h),(zb+.062,t-.0015,h,0)):
                    levels=seq(0,1,max(1,round((v-u)/.113)))
                    def edge(t):
                        z=u+(v-u)*t
                        return (0,-z),(side*w,-z-i-(j-i)*t)
                    for a0,a1 in zip(levels,levels[1:]):
                        floor.poly('Travertine',hue,[*edge(a0),*reversed(edge(a1))],0,floor_light)
            else:
                stone(l,r,z+.0015,t-.0015,hue)
    for side in (-1,1):
        for offset,width,hue in ((1.857,.014,gold),(1.871,.019,'e8debf'),(1.890,.065,teal),(1.955,.011,gold)):
            floor.rect('Enamel' if hue==teal else 'Bronze',hue,side*offset,-6.365,
                       side*(offset+width),-.10,0,floor_light,1,32)
    for z in (.447,.683):
        floor.arrow('Enamel','107669',0,-z,.208,.115,.062,0)
    edges=(0,.021,.027,.038,.044,.077,.083,.10)
    for i,(z,t) in enumerate(zip(edges,edges[1:])):
        floor.rect('Bronze' if not i%2 else 'Enamel','bf9d74' if not i%2 else '594d42',-.4508,-t,.4508,-z)
    def cabin(p):
        x,y,z=p
        return (1+.12*pool(x/.45,(z+.78)/.5))*fade_at(min(.775-abs(x),z+1.5,-z),.103)
    for a,c,b,t in ((-.815,-.704,0,1.535),(.704,.815,0,1.535),(-.704,.704,0,.073),
                     (-.704,.704,1.43,1.535),(-.691,.691,.086,1.417)):
        floor.rect('Travertine','e0d2b8',a,b,c,t,0,cabin,max(1,round((c-a)*10)),max(1,round((t-b)*10)))
    floor.frame('Bronze',gold,-.704,.073,.704,1.43,.013,0)

def zero(p,x,y,h,w,d,m='Bronze',hue=gold):
    # Hollow elliptical floor number.
    def xy(t,i):return (x+(w*.5-i)*cos(t),y+(h*.5-i)*sin(t))
    steps=seq(0,2*pi,44)
    for a,b in zip(steps,steps[1:]):
        p.poly(m,hue,[xy(a,0),xy(b,0),xy(b,h*.092),xy(a,h*.092)],d)

def one(p,x,y,h,d,m='Bronze',hue=gold):
    p.rect(m,hue,x-h*.056,y-h*.5,x+h*.056,y+h*.5,d)
    p.poly(m,hue,[(x-h*.056,y+h*.5),(x-h*.22,y+h*.38),
                  (x-h*.22,y+h*.265),(x-h*.056,y+h*.38)],d)

def floor_num(p,x,y,h,d,m='Bronze',hue=gold):
    zero(p,x-.19*h,y,h,.586*h,d,m,hue)
    one(p,x+.424*h,y,h,d,m,hue)

def plaque(p,x,y,d):
    p.rail('Bronze',gold,x-.111,y-.245,x+.111,y+.245,d,.010)
    p.rect('Enamel',ink,x-.103,y-.237,x+.103,y+.237,d+.0115)
    for s in (-1,1):
        v=y+s*.106
        p.disk('Bronze',glint,x,v,.069,d+.013)
        p.disk('Enamel',teal,x,v,.064,d+.014)
        p.disk('Jade' if s==1 else 'Bronze',gold,x,v,.054,d+.015)
        p.disk('Enamel',ink,x,v,.047,d+.016)
        p.arrow('Jade' if s==1 else 'Bronze',glint,x,v+s*.021,.029,s*.024,s*.014,d+.018)
        for i,j in ((-1,0),(0,1),(1,0)):
            p.disk('Bronze',gold,x+i*.013,v+s*(.083+j*.011),.0036,d+.014,10)

def sconce(p,x,base):
    # Ribbed glass and cast cap details.
    y=1.51
    p.rail('Bronze',dark,x-.076,y-.407,x+.076,y+.407,base,.010)
    p.rail('Bronze',gold,x-.048,y-.395,x+.048,y+.395,base+.010,.007)
    p.rail('Alabaster','fff1d8',x-.052,y-.32,x+.052,y+.32,base+.017,.022)
    for i in range(-3,4):
        u=x+i*.0135
        p.rect('Opal','ffe8c8',u-.002,y-.32,u+.002,y+.32,base+.040)
    for b,t in ((y-.362,y-.32),(y+.32,y+.362)):
        p.rail('Bronze',gold,x-.058,b,x+.058,t,base+.017,.026)
        p.rect('Bronze',glint,x-.044,b,x-.031,t,base+.044)

def battens(p,a,c,count,base,fade):
    a,c=sorted((a,c))
    pitch=(c-a)/count
    p.rect('Walnut',shadow,a,.08,c,2.56,base,fade,4,15)
    for i in range(count):
        x=a+pitch*i
        hue=rng.choice(('995c37','a3673b','a26943','9b623f','aa704a'))
        p.rail('Walnut',hue,x+.002,.082,x+pitch*.713,2.56,base,.018,fade,16)
        p.rect('Walnut','c68a5f',x+.002,.082,x+.0055,2.56,base+.019,fade,1,13)

def entrance():
    p=facade
    def wash(pos):
        x,y,z=pos
        x=abs(x)
        ambient=fade_at(min(y-.08,2.60-y),.11,.32)
        sconces=.88*pool((x-1.986)/.34,(y-1.51)/.70)
        ceiling=.26*pool((x-1.28)/.50,(y-2.46)/.65)
        return ambient*(.80+sconces+ceiling)*fade_at(abs(x-.829),.055,.30)

    # Walnut wings and bookmatched limestone.
    for s in (-1,1):
        p.rect('Enamel',shadow,s*.45,0,s*2.546,2.608,-.003)
        battens(p,s*1.667,s*2.54,15,0,wash)
        sconce(p,s*1.986,.020)
        p.rail('Bronze','b6864f',s*1.637,.08,s*1.667,2.56,0,.024)
        for a,b in ((.08,.68),(.684,2.139),(2.143,2.60)):
            p.rect('Travertine','f5e5c9',s*.805,a,s*1.637,b,.006,wash,12,16)
        p.rail('Bronze',dark,s*.666,0,s*2.54,.079,0,.029)
        p.rect('Bronze',gold,s*.666,.072,s*2.54,.081,.030)
        p.rail('Enamel',teal,s*.566,0,s*.817,2.60,0,.027,wash,14)
        p.rail('Bronze',gold,s*.817,0,s*.837,2.60,.007,.025)
        p.rect('Bronze',glint,s*.819,0,s*.824,2.60,.033)
        # Telescoping reveal from polished brass to the satin steel tracks.
        for a,b,d,hue in ((.45,.479,.065,'ccb89a'),(.479,.494,.060,ink),
                            (.494,.56,.056,'b78953'),(.56,.572,.057,glint),(.572,.585,.047,dark)):
            p.rail('Bronze',hue,s*a,0,s*b,2.10,0,d,wash,14)
        p.rect('Opal','fff3da',s*.602,.079,s*.611,2.161,.029)
        # Flush jamb. Its surface is the edge of the .90 m opening.
        jamb=Plane((s*.4508,0,0),(0,0,s))
        jamb.rect('Bronze','c8ae91',0,0,s*.0351,2.10,0,wash,2,12)
        for k in (.010,.023):
            jamb.rect('Enamel',ink,k*s,0,s*(k+.006),2.10,.0008)
    # Full lintel with stepped architrave and a recessed arrival indicator.
    p.rect('Enamel',teal,-.566,2.10,.566,2.608,.027,wash,9,12)
    for b,t,r,d,hue in ((2.10,2.129,.479,.065,'ccb89a'),(2.129,2.144,.494,.06,ink),
                        (2.144,2.21,.56,.056,'b78953'),(2.21,2.222,.572,.057,glint),
                        (2.222,2.235,.585,.047,dark)):
        p.rail('Bronze',hue,-r,b,r,t,.028,d-.028)
    Plane((0,2.10,0),right,front).rect('Bronze','cfb594',-.4508,0,.4508,.063)
    p.rail('Bronze',gold,-.241,2.291,.241,2.503,.027,.008)
    p.rect('Enamel','162827',-.232,2.30,.232,2.494,.037)
    p.arrow('Jade','91ffe6',-.122,2.447,.064,.062,.028,.040)
    floor_num(p,.072,2.397,.124,.040,'Alabaster','fff3da')
    floor_num(p,-1.224,1.47,.427,.009,'Enamel',teal)
    p.rect('Bronze',gold,-1.423,1.167,-1.024,1.181,.010)
    plaque(p,1.217,1.245,.006)
    # Car pictogram on the landing.
    x=1.217
    p.frame('Enamel',teal,x-.116,1.63,x+.116,1.862,.012,.009)
    for u in (x-.060,x,x+.060):
        p.disk('Enamel',teal,u,1.790,.021,.010,16)
        p.rect('Enamel',teal,u-.020,1.707,u+.020,1.759,.010)
        for i in (-1,1):
            p.rect('Enamel',teal,u+i*.004,1.674,u+i*.020,1.707,.010)
    for i in (-1,1):
        p.arrow('Enamel',teal,x+i*.057,1.937-i*.027,.046,-i*.040,-i*.017,.010)
def art(p,x,y,w,h,d,variant=0):
    """Original landscape inlays in a satin brass floating frame."""
    p.rail('Bronze',gold,x-w*.5-.019,y-h*.5-.019,x+w*.5+.019,y+h*.5+.019,d,.012)
    p.rect('Enamel','fff5e4',x-w*.5,y-h*.5,x+w*.5,y+h*.5,d+.013)
    a,b=w*.429,h*.435
    p.rect('Lacquer','f0dbb4',x-a,y-b,x+a,y+b,d+.014)
    orient=(-1 if variant%2 else 1)
    p.disk('Enamel','c96339',x-orient*a*.34,y+b*.45,min(a,b)*.337,d+.015,48)
    # Three layered horizons, each built from vertical trapezoids.
    for j,hue in enumerate(('b9a26f','52897c','174541')):
        def wave(t):
            return y+b*((.05,-.31,-.65)[j]+.22*sin(2.6*t+j*2.33+variant*.45)+.072*sin(4*t+j+.14))
        tx=seq(-1,1,23)
        for v,u in zip(tx,tx[1:]):
            l,r=x+v*a*orient,x+u*a*orient
            p.poly('Lacquer',hue,[(l,y-b),(r,y-b),(r,wave(u)),(l,wave(v))],d+.016+j*.001)
    for i in range(3):
        p.rect('Bronze',glint,x+a*(.46+.083*i)*orient,y+b*.243,
               x+a*(.48+.083*i)*orient,y+b*(.66+.095*i),d+.016)

def walls():
    def wash(p):
        x,y,z=p
        ambient=.78*fade_at(min(z-.08,6.32-z),.21,.48)*fade_at(y-.077,.13,.36)
        ceiling=.34*occluded(2.6-y,.43)
        spots=sum(.24*pool((z-a)/.67,(y-2.32)/.97) for a in (1.02,3.15,5.28))
        return ambient+ceiling+spots+.15*pool((z-.1)/.72,(y-1.53)/.82)
    for s in (-1,1):
        p=Plane((2.54*s,0,3.20),(0,0,s))
        p.rect('Enamel','907356',-3.18,0,3.18,2.608,-.004)
        panels=seq(-3.175,3.175,7)
        for a,c in zip(panels,panels[1:]):
            for b,t in ((.077,.68),(.684,2.139),(2.143,2.565)):
                p.rect('Travertine','f2e2ca',a+.002,b,c-.002,t,0,wash,6,12)
        p.rail('Bronze',dark,-3.175,0,3.175,.072,0,.040)
        p.rect('Bronze',gold,-3.175,.072,3.175,.081,.040)
        p.rail('Walnut',wood,-.742,.077,.742,2.56,0,.013,wash,18)
        for i in (-1,1):
            p.rail('Bronze',gold,.725*i,.077,.745*i,2.56,.013,.006)
            p.rail('Enamel',teal,.763*i,.08,.814*i,2.56,0,.008)
        art(p,0,1.39,.925,1.238,.013,1 if s>0 else 0)
        p.rect('Opal','ffebce',-3.175,2.561,3.175,2.588,.016)
        p.rect('Enamel',dark,-3.175,2.588,3.175,2.6,.016)
    # Return wall behind the viewer.
    def rear_wash(pos):
        x,y,z=pos
        a=abs(x)
        return (.78+.82*pool((a-1.74)/.42,(y-1.51)/.63))*fade_at(2.53-a,.15)*fade_at(y,.18)
    p=rear
    p.rect('Walnut',shadow,-2.55,0,2.55,2.608,-.003)
    p.rect('Enamel',green,-1.13,.077,1.13,2.57,0,rear_wash,15,14)
    for s in (-1,1):
        battens(p,s*1.13,s*2.54,21,0,rear_wash)
        p.rail('Bronze',gold,1.12*s,.077,1.14*s,2.56,0,.024)
        sconce(p,1.74*s,.020)
    p.rail('Bronze',dark,-2.54,0,2.54,.077,0,.064)
    art(p,0,1.43,1.37,.917,0,2)

def ceiling():
    p=lobby_top
    p.rect('Soffit','f9f8f3',-2.55,.025,2.55,6.38)
    p.frame('Bronze',dark,-2.33,.234,2.33,6.154,.059,.001)
    p.frame('Alabaster','ffefd1',-2.321,.243,2.321,6.145,.034,.0025)
    for s in (-1,1):
        for z in (1.02,3.15,5.28):
            for r,d,m,hue in ((.109,.002,'Bronze',bronze),(.098,.004,'Enamel',ink),
                              (.084,.006,'Bronze',gold),(.074,.008,'Alabaster','fff1d3')):
                p.disk(m,hue,s*1.33,z,r,d)
    p=car_top
    p.rect('Bronze','a98458',-.83,-1.545,.83,.035)
    p.rect('Soffit','e8d5b3',-.69,-1.436,.69,-.070,.001)
    p.frame('Alabaster','fff6df',-.687,-1.43,.687,-.071,.047,.002)
    for s in (-1,1):
        p.rect('Bronze','bc935c',-.004+s*.318,-1.38,.004+s*.318,-.118,.002)

def cabin():
    def wash(p):
        x,y,z=p
        corner=min(.775-abs(x) if z<-1.49 else .775,
                   z+1.5 if abs(x)>.76 else 1.5,-z)
        return (.88+.41*occluded(2.30-y,.5))*fade_at(y-.08,.12)*fade_at(corner,.11,.30)
    # Recessed handrail on the rear panel with cylindrical highlights.
    p=car
    p.rect('Bronze',dark,-.825,0,.825,2.302)
    p.rail('Bronze',dark,-.81,0,.81,.08,0,.035)
    p.rect('Walnut',wood,-.82,.082,.82,.787,.005,wash,18,10)
    p.rect('Walnut',oak,-.82,1.024,.82,2.3,.005,wash,18,13)
    p.rect('Enamel',teal,-.598,1.024,.598,2.3,.007,wash,12,13)
    art(p,0,1.657,.881,.69,.008)
    p.rect('Enamel','352e26',-.82,.787,.82,1.024,.002)
    for y in (.79,1.01):
        p.rail('Bronze',gold,-.81,y,.81,y+.013,.005,.023)
    for s in (-1,1):
        p.rail('Bronze',gold,s*.583,1.024,s*.599,2.3,.006,.011)
        p.rail('Bronze',bronze,s*.465,.866,s*.501,.946,.002,.012)
        p.rail('Bronze',gold,s*.717,.082,s*.759,2.3,.005,.026)
        p.rect('Opal','fff4d8',s*.728,.091,s*.741,2.29,.032)
    steps=seq(-pi/2,pi/2,12)
    for a,b in zip(steps,steps[1:]):
        vertices=[p.point(x,.906+.021*sin(t),.014+.021*cos(t))
                  for x,t in ((-.61,a),(.61,a),(.61,b),(-.61,b))]
        face('Bronze',vertices,front,gold,.72+.72*pool(((a+b)*.5-.40)/.45,0))
    for s in (-1,1):
        face('Bronze',[p.point(s*.61,.906+.021*sin(t),.014+.021*cos(t))
                for t in steps],(s,0,0),bronze)
    for s in (-1,1):
        # Closed door pockets, controls and satin metal corner guards.
        p=Plane((s*.805,0,-.75),(0,0,s))
        p.rect('Bronze',dark,-.791,0,.791,2.302,-.004)
        for a,b in ((-.775,-.287),(-.279,.279),(.287,.775)):
            p.rect('Walnut','c08658',a,.08,b,2.30,0,wash,5,19)
        for i in (-1,1):
            p.rail('Bronze',gold,.676*i,.08,.712*i,2.30,0,.017)
            p.rect('Alabaster','fff2d6',.686*i,.08,.702*i,2.30,.018)
        p.rail('Bronze','ae8356',-.76,0,.76,.08,0,.030)
        p.rail('Bronze',gold,-.76,.88,.76,.928,0,.013)
        p.rect('Bronze',glint,-.76,.909,.76,.917,.014)
        if s>0:
            x=.438
            p.rail('Bronze',gold,x-.146,.862,x+.146,1.84,.014,.006)
            p.rect('Enamel',ink,x-.134,.874,x+.134,1.829,.022)
            for i in range(4):
                for j in (-1,1):
                    u,v=x+j*.06,1.05+.124*i
                    p.disk('Bronze',gold,u,v,.047,.023)
                    p.disk('Enamel',teal,u,v,.040,.024)
                    number=2*i+(1 if j==-1 else 2)
                    segments=('','bc','abged','abgcd','fgbc','afgcd','afgecd','abc','abcdefg')
                    for key,(a,b,c,e) in zip('abcdefg',((0,2,1,2),(1,1,1,2),(1,0,1,1),(0,0,1,0),
                                                         (0,0,0,1),(0,1,0,2),(0,1,1,1))):
                        if key in segments[number]:
                            p.stroke('Jade' if number==1 else 'Opal','ffead6',u+(a-.5)*.022,v+(b-1)*.020,
                                     u+(c-.5)*.022,v+(e-1)*.020,.0046,.026)
            floor_num(p,x,1.666,.12,.024,'Alabaster','ffefd7')
            p.arrow('Jade','83fed5',x,1.79,.049,.04,.018,.024)
            for i in range(9):
                p.disk('Bronze',glint,x+(i-4)*.021,1.55,.004,.024,10)
    p=Plane((0,0,.001),(-1,0,0))
    for s in (-1,1):
        p.rect('Bronze','b79267',s*.4508,0,s*.82,2.302)
        p.rect('Enamel',ink,s*.478,0,s*.489,2.302,.001)
    p.rect('Bronze','b79267',-.4508,2.10,.4508,2.302)
    p.rect('Opal','fff1d6',-.357,2.19,.357,2.206,.001)

def finish(name):
    """Periodic grain, fine stone and brushed metal maps embedded as RGB PNGs."""
    rand=random.Random(8179)
    size=256
    def channel(i,j):
        x,z=2*pi*i/size,2*pi*j/size
        noise=rand.uniform(-1,1)
        if name=='Walnut':
            t=z+.071*sin(x+2*z)+.014*sin(3*x-3*z)+.009*cos(5*x+z)
            grain=sin(64*t)+.65*sin(94*t+x)+.7*sin(35*t+2*x)
            pores=max(0,sin(56*t-2*x))**3
            return 246+2.3*grain+3*noise-7*pores+2.3*sin(12*t+x)
        if name=='Bronze':
            return 247+2.6*sin(103*z)+3*cos(51*z+x)+1.8*sin(17*z-2*x)+noise*1.8
        wave=z+.079*sin(3*x+2*z)+.045*sin(7*x-z)+.009*sin(14*x+7*z)
        return 247+noise*4+1.3*sin(4*wave)+1.2*cos(9*wave+2*x)-5*max(0,sin(13*wave))**8
    raster=bytearray()
    for j in range(size):
        raster.append(0)
        for i in range(size):
            val=min(255,round(channel(i,j)))
            raster.extend((val,val,val))
    def chunk(kind,data):
        return struct.pack('>I',len(data))+kind+data+struct.pack('>I',zlib.crc32(kind+data))
    return (b'\x89PNG\r\n\x1a\n'+chunk(b'IHDR',struct.pack('>2I5B',size,size,8,2,0,0,0))
            +chunk(b'IDAT',zlib.compress(raster,9))+chunk(b'IEND',b''))

def write(textures=True):
    """Single mesh, one indexed draw per material."""
    doc={'asset':{'version':'2.0','generator':'FitPath Elevator'},'scene':0,
         'scenes':[{'nodes':[0]}],'nodes':[{'mesh':0,'name':'Elevator'}],
         'meshes':[{'primitives':[]}],'accessors':[],'materials':[],'bufferViews':[]}
    data=bytearray()
    def accessor(rows,dim,index=False,bounds=False):
        start=len(data)
        fmt=struct.Struct('<'+str(dim)+('H' if index else 'f'))
        for row in rows:data.extend(fmt.pack(*row))
        view=len(doc['bufferViews'])
        doc['bufferViews'].append(dict(buffer=0,byteOffset=start,byteLength=len(data)-start,
                                       target=34963 if index else 34962))
        info=dict(bufferView=view,componentType=5123 if index else 5126,count=len(rows),
                  type='SCALAR' if index else 'VEC'+str(dim))
        if bounds:
            packed=list(fmt.iter_unpack(data[start:]))
            info['min']=list(map(min,zip(*packed)))
            info['max']=list(map(max,zip(*packed)))
        doc['accessors'].append(info)
        data.extend(b'\0'*(-len(data)%4))
        return len(doc['accessors'])-1
    triangles=0
    for i,(name,(vertices,idx,_)) in enumerate(mesh.items()):
        metallic,roughness,emit=paints[name]
        info=dict(name=name,pbrMetallicRoughness=dict(
            baseColorFactor=[1,1,1,1],metallicFactor=metallic,roughnessFactor=roughness))
        if emit:info['emissiveFactor']=list(emit)
        if textures and name in ('Travertine','Walnut','Bronze'):
            image=finish(name)
            vi=len(doc['bufferViews'])
            doc['bufferViews'].append(dict(buffer=0,byteOffset=len(data),byteLength=len(image)))
            data.extend(image)
            data.extend(b'\0'*(-len(data)%4))
            images=doc.setdefault('images',[])
            maps=doc.setdefault('textures',[])
            images.append(dict(name=name,bufferView=vi,mimeType='image/png'))
            maps.append(dict(source=len(images)-1))
            info['pbrMetallicRoughness']['baseColorTexture']=dict(index=len(maps)-1)
        doc['materials'].append(info)
        attrs={}
        for kind,start,size in (('POSITION',0,3),('NORMAL',3,3),('COLOR_0',6,4),('TEXCOORD_0',10,2)):
            attrs[kind]=accessor([v[start:start+size] for v in vertices],size,bounds=start==0)
        assert len(idx)%3==0 and max(idx)<len(vertices)<65536
        triangles+=len(idx)//3
        doc['meshes'][0]['primitives'].append(dict(attributes=attrs,material=i,mode=4,
                                    indices=accessor([(j,) for j in idx],1,True)))
    doc['buffers']=[dict(byteLength=len(data))]
    raw=json.dumps(doc,separators=(',',':')).encode()
    raw+=b' '*(-len(raw)%4)
    header=struct.pack('<4sIII4s',b'glTF',2,28+len(raw)+len(data),len(raw),b'JSON')
    content=header+raw+struct.pack('<I4s',len(data),b'BIN\0')+data
    (OUT/'elevator.glb').write_bytes(content)
    print('elevator.glb',triangles,'triangles',len(content),'bytes',len(mesh),'materials')

def build():
    mesh.clear()
    rng.seed(102)
    paving()
    entrance()
    walls()
    cabin()
    ceiling()

if __name__=='__main__':
    build()
    write()
