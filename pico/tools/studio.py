"""Generate FitPath's studio.glb. Python 3, standard library only.

All coordinates are in metres, right-handed Y up. The intended view is
from (0, 1.63, 0) facing -Z. Furniture and artwork are separate objects.
"""
import json, random, struct, zlib
from math import sqrt, sin, cos, pi, exp
from pathlib import Path

OUT=Path(__file__).resolve().parents[1] / "src/main/assets"
rng=random.Random(25011)
up=(0,1,0)
front=(0,0,1)
right=(1,0,0)
H=3.45
Z=-5.45
B=2.95
X=4
PX,PZ=2.65,-4.58
LAMP_X=(-1.94,0,1.94)
LAMP_Z=-3.68
mesh={}
paints={
    'Limewash': ('fffdf7',.92),
    'Oak': ('ffe8c8',.76),
    'Sage': ('bac1a4',.92),
    'Linen': ('ffefd9',.97),
    'Glazing': ('fcfcff',.85),
    'Ceiling': ('fffefa',.9),
    'Porcelain': ('fff3da',.8),
    'Foliage': ('a4bb79',.74),
    'Ceramic': ('f8e5c9',.7)
}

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
    tint=[u/v for u,v in zip(rgb(hue),rgb(paints[m][0]))]
    tri=cross(sub(points[1],points[0]),sub(points[2],points[0]))
    rev=dot(tri,normal)<0
    n=unit(mul(tri,-1 if rev else 1))
    inds=[]
    for i,p in enumerate(points):
        light=fade(p) if callable(fade) else fade
        col=tuple(round(clamp(v*light)*255)/255 for v in tint)
        x,y,z=p
        # Rotate the grain with the board on vertical battens.
        u,v=(y*.48,x+z) if m=='Oak' and abs(n[1])<.1 else (x*.67,y+z)
        vertex=(*p,*(normals[i] if normals else n),*col,1,u,v)
        if vertex not in dedup:
            dedup[vertex]=len(vertices)
            vertices.append(vertex)
        inds.append(dedup[vertex])
    if rev:inds.reverse()
    for i in range(2,len(inds)):
        ix.extend([inds[0],inds[i-1],inds[i]])

def grid(m,us,vs,pos,n,hue,fade=1):
    for u,v in zip(us,us[1:]):
        for a,b in zip(vs,vs[1:]):
            face(m,[pos(u,a),pos(v,a),pos(v,b),pos(u,b)],n,hue,fade)

def box(m,x,y,z,u,v,w,hue,fade=1):
    corners=[(x,z),(u,z),(u,w),(x,w)]
    for h,side in [(y,-1),(v,1)]:
        face(m,[(a,h,b) for a,b in corners],(0,side,0),hue,fade)
    for i,n in enumerate(((0,0,-1),right,front,(-1,0,0))):
        a,b=corners[i]
        c,d=corners[(i+1)%4]
        face(m,[(a,y,b),(c,y,d),(c,v,d),(a,v,b)],n,hue,fade)

def sequence(a,b,n):
    return [a+(b-a)*i/n for i in range(n+1)]

def sunlight(x,z):
    # Two broad, soft-edged shafts through the left glazing.
    u=x+3.73-.59*(z-Z)
    d=min(u,1.23-u,abs(u-.61)-.026,z-Z-.12,4.78-(z-Z))
    return clamp(.52+5*d)*(.44-.042*(z-Z))

def floor_light(p):
    x,y,z=p
    contact=.41*occluded(min(4-abs(x),z-Z,B-z),.21)
    shade=.24*pool((x-PX-.18)/.59,(z-PZ-.15)/.41)
    shade+=.62*pool((x-PX)/.29,(z-PZ)/.27)
    shade+=.08*pool((x-PX-.74)/.62,(z-PZ-.9)/1.3)
    return (.91-.026*x-.06*abs(z+2)/4+sunlight(x,z))*(1-contact)*(1-shade)

def floor():
    face('Oak',[(-4,-.002,Z),(4,-.002,Z),(4,-.002,B),(-4,-.002,B)],up,'b18b67',floor_light)
    colors=['d6ac82','d5ad86','d9b689','d9b58f','d6b38a','dbb893','dfbc96','dfbc90']
    for j in range(40):
        z=Z+j*.21
        length=-4-rng.uniform(.1,1.55)
        while length<4:
            end=length+rng.uniform(1.62,2.34)
            l,r=max(-4,length+.002),min(4,end-.002)
            length=end
            if r<=l:continue
            xs=sequence(l,r, max(1,round((r-l)/.16)))
            if z<-.4:
                # Sample the leading edges of the sunlight at higher resolution.
                for v in (0,.61,1.23):
                    for d in (-.123,0,.123):
                        x=-3.73+.59*(z+.1-Z)+v+d
                        if l+.02<x<r-.02 and all(abs(x-p)>.014 for p in xs):xs.append(x)
            xs.sort()
            grain=rng.choice(colors)
            def light(p):
                return floor_light(p)*(1+.014*sin(14*p[0]+p[2]*58))
            grid('Oak',xs,[z+.002,z+.208],lambda x,t:(x,0,t),up,grain,light)

def lights():
    # Flush warm diffusers, with a narrow reveal and porcelain bezel.
    for x in LAMP_X:
        for y,r,m,hue in [
            (.004,.106,'Ceiling','9f937d'),(.008,.099,'Ceiling','f5f3e9'),
            (.012,.084,'Ceiling','685a45'),(.016,.076,'Porcelain','fff2d5')
        ]:
            pts=[(x+r*cos(a*pi/16),H-y,LAMP_Z+r*sin(a*pi/16)) for a in range(32)]
            face(m,pts,(0,-1,0),hue)

def shell():
    xs=[-4,-3.93,-3.77,-3.4,-2.9,-2.5,-2.3,-2,-1.5,-.8,0,.65,1.15,1.85,2.3,2.66,2.92,3.05,3.23,3.6,3.91,4]
    ys=[0,.07,.115,.19,.32,.59,.95,1.4,1.9,2.3,2.7,2.95,3.14,3.19,3.31,3.45]
    zs=[Z,Z+.1,Z+.3,*sequence(Z+.55,B-.5,16),B-.16,B-.05,B]
    def wall(p):
        x,y,z=p
        ao=.28*occluded(min(y,4-abs(x),H-y),.17)
        window=.18*pool((x+2.82)/1.8,(y-1.8)/1.7)
        shadow=.31*pool((x-2.97)/.46,(y-.99)/.98)
        # Light reflected onto the wall by the concealed linear fixture.
        spill=.31*occluded(3.16-y,.28)
        return (.96-.03*x+window+spill-shadow-.26*occluded(3.15-x,.15))*(1-ao)
    grid('Limewash',xs,ys,lambda x,y:(x,y,Z),front,'ede6d8',wall)
    grid('Limewash',xs,ys,lambda x,y:(x,y,B),(0,0,-1),'e8dfce',lambda p:.9-.23*occluded(min(4-abs(p[0]),p[1],H-p[1]),.18))
    for k in (-1,1):
        def side(p):
            x,y,z=p
            return (.89-.065*k)*(1-.31*occluded(min(y,z-Z,B-z,H-y),.24))
        grid('Sage' if k>0 else 'Limewash',zs,ys,lambda z,y:(k*X,y,z),(-k,0,0),'98a08b' if k>0 else 'ede7db',side)
        box('Limewash',k*X-.022 if k>0 else -4,0,Z,4 if k>0 else -3.978,.115,B,'dfd5c4',.92)
    def ceiling(p):
        x,_,z=p
        d=min(4-abs(x),z-Z,B-z)
        halo=.26*sum(pool((x-a)/.35,(z-LAMP_Z)/.35) for a in LAMP_X)
        return .88-.042*x-.53*occluded(d,.36)+.27*pool((x+3)/1.6,(z+4)/1.5)+halo
    cx=sorted(set(xs+[p+d for p in LAMP_X for d in [-.41,-.19,0,.19,.41]]))
    cz=sorted(set(zs+[LAMP_Z+d for d in [-.41,-.19,0,.19,.41]]))
    grid('Ceiling',cx,cz,lambda x,z:(x,H,z),(0,-1,0),'fcf9f3',ceiling)
    lights()
    for z in [Z,B-.024]:
        box('Limewash',-4,0,z,4,.115,z+.024,'efe6d9',.89)
        box('Oak',-4,.114,z,4,.121,z+.022,'ab8966')
    # Shadow line and a shallow, continuous plaster soffit.
    box('Limewash',-4,3.169,Z,4,3.194,Z+.13,'aa9883')
    box('Limewash',-4,3.19,Z,4,3.45,Z+.17,'e8dfd1',lambda p:1-.065*(p[0]+2)/4)
    box('Limewash',-4,3.191,Z+.166,4,3.209,Z+.177,'fff4dc')
    box('Porcelain',-4,3.163,Z+.104,4,3.181,Z+.124,'fff6dc')
    box('Oak',3.13,0,Z,4,3.17,Z+.035,'725643',.78)
    for i in range(13):
        x=3.14+i*.066
        tint=rng.choice(('bd916b','b88a64','c89770','ba8f6b'))
        box('Oak',x,.01,Z+.035,x+.044,3.165,Z+.066,'956847',.78)
        box('Oak',x,.01,Z+.066,x+.044,3.165,Z+.073,tint,lambda p:.91+.06*(p[1]/3))

def window():
    box('Oak',-3.93,.11,Z+.001,-2.49,3.17,Z+.069,'b58f6a')
    def translucence(p):
        x,y,z=p
        return clamp(.33+.34*y-.08*pool((x+2.85)/.37,(y-.76)/.87))
    grid('Glazing',[-3.87,-3.28,-2.85,-2.55],[.17,.5,1.1,2.6,3.1],
        lambda x,y:(x,y,Z+.071),front,'edf8f8',translucence)
    for x in (-3.86,-3.25,-2.61):
        box('Oak',x,.165,Z+.071,x+.035,3.1,Z+.125,'c49d71')
    box('Oak',-3.95,.104,Z,-2.455,.18,Z+.206,'dfbb90')
    # Soft pleated drapes gathered to one side of the glazing.
    def pos(u,y):
        v=y/3.16
        return (-3.985+u*(.55-.12*v),y,Z+.242+.049*sin(24*u+.48*v)+.024*(1-v))
    def drape(p):
        x,y,z=p
        return (.68+.29*clamp((z-Z-.203)/.103))*(1-.26*occluded(min(y,3.18-y),.18))
    grid('Linen',sequence(0,1,52),[.018,.08,.24,1.1,2.2,3,3.155],pos,front,'eadcc7',drape)

def ceramic():
    # Wheel-thrown planter with a lifted foot and a rounded lip.
    profile=[(.173,.001),(.173,.031),(.206,.038),(.231,.07),(.248,.115),
             (.258,.18),(.262,.27),(.252,.38),(.234,.435),(.226,.46),
             (.226,.47),(.219,.48),(.199,.48),(.192,.474),(.193,.425)]
    segments=40
    rings=[]
    for i,(r,y) in enumerate(profile):
        ring=[]
        dr,dy=sub(profile[min(i+1,len(profile)-1)],profile[max(i-1,0)])
        for j in range(segments):
            a=2*pi*j/segments
            p=(PX+r*cos(a),y,PZ+r*sin(a))
            n=unit((dy*cos(a),-dr,dy*sin(a)))
            ring.append((p,n))
        rings.append(ring)
    def pot_light(p):
        x,y,z=p
        return (.86-.78*(x-PX))*(1-.44*occluded(y,.11))
    for k,(a,b) in enumerate(zip(rings,rings[1:])):
        for j in range(segments):
            pts,ns=zip(a[j-1],a[j],b[j],b[j-1])
            face('Ceramic',pts,ns[0],'ebd7bc' if k<12 else 'a49179',pot_light,ns)
    face('Oak',[p for p,n in rings[-1]],up,'634937',.68)
    for j in range(segments):
        a=j*2*pi/segments
        b=(j+1)*2*pi/segments
        def band(t,y):return PX+.2266*cos(t),y,PZ+.2266*sin(t)
        face('Ceramic',[band(a,.46),band(b,.46),band(b,.47),band(a,.47)],
             (cos(a),0,sin(a)),'bc9773',pot_light)

def stem(a,b,r,s):
    axis=unit(sub(b,a))
    i=unit(cross(axis,front))
    j=unit(cross(axis,i))
    def point(k):
        t=k*pi/3
        offset=add(mul(i,cos(t)),mul(j,sin(t)))
        return add(a,mul(offset,r)),add(b,mul(offset,s)),offset
    for k in range(6):
        v,w,n=point(k)
        u,p,m=point(k+1)
        face('Oak',[v,w,p,u],n,'75543d',.93,[n,n,m,m])

def leaf(start,a,height,length):
    # Gently folded, tapering fiddle leaf. Each side has its own shading.
    d=(cos(a),0,sin(a))
    lateral=(-sin(a),0,cos(a))
    def at(t,w,h):
        x,y,z=add(start,add(mul(d,t*length),add(mul(lateral,w*length),(0,h*length,0))))
        return max(x,2.2+.14*(x-2.05)),y,z
    mid=at(.48,0,height*.48+.22)
    tip=at(1,0,height)
    color=rng.choice(('6d8948','809353','7d9650','4c713f','507337','92a458','718553'))
    for k in (-1,1):
        p=at(.28,.195*k,.28*height+.105)
        q=at(.58,.242*k,.58*height+.115)
        r=at(.82,.141*k,.82*height+.07)
        for v,w in [(start,p),(p,q),(q,r),(r,tip)]:
            n=unit(cross(sub(v,mid),sub(w,mid)))
            if n[1]<0:n=mul(n,-1)
            factor=.75+.18*(start[1]-1)-.13*(start[0]-PX)
            face('Foliage',[v,w,mid],n,color,factor*(1-.07*k))
            face('Foliage',[v,w,mid],mul(n,-1),color,factor*.69)

def tree():
    ceramic()
    for i,(direction,height,radius,count) in enumerate([
        (1.08,2.02,.082,8),(3.6,1.71,.27,6),(-.14,1.55,.33,5),
        (2.14,1.12,.21,4),(-1.62,1.88,.21,4)
    ]):
        prev=(PX,.4,PZ)
        for j in range(count+1):
            t=(j+1)/(count+1)
            a=direction+.31*sin(5*t)
            end=(PX+cos(a)*t*radius,.55+(height-.55)*t,PZ+sin(a)*t*radius)
            stem(prev,end,.015*(1-.7*t),.014*(1-.7*t))
            prev=end
            if t<.35:continue
            a=direction+j*2.39996
            length=rng.uniform(.115,.235)
            bud=add(end,(cos(a)*length,rng.uniform(.077,.16),sin(a)*length))
            stem(end,bud,.0048,.0027)
            for k in range(5):
                da=a-2.23+k*1.15
                base=add(end,mul(sub(bud,end),.58+.105*k))
                leaf(base,da,rng.uniform(-.42,.8)+.23*(1-t),rng.uniform(.155,.264))

def finish(name):
    """Small, tileable diffuse maps. Baked into the GLB with no external files."""
    rand=random.Random(8179)
    wood=name=='Oak'
    size=256 if wood else 128
    def channel(i,j):
        x,z=2*pi*i/size,2*pi*j/size
        noise=rand.uniform(-1,1)
        if wood:
            t=z+.071*sin(x+2*z)+.014*sin(3*x-3*z)+.009*cos(5*x+z)
            grain=sin(64*t)+.65*sin(94*t+x)+.7*sin(35*t+2*x)
            pores=max(0,sin(56*t-2*x))**3
            return 246+2.3*grain+3*noise-7*pores+2.3*sin(12*t+x)
        return 250+4*noise+sin(2*z+x)*.75+sin(z-x)*.6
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
    doc={'asset':{'version':'2.0','generator':'FitPath Studio'},'scene':0,
         'scenes':[{'nodes':[0]}],'nodes':[{'mesh':0,'name':'Studio'}],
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
        col,roughness=paints[name]
        info=dict(name=name,pbrMetallicRoughness=dict(
            baseColorFactor=[*rgb(col),1],metallicFactor=0,roughnessFactor=roughness))
        if name=='Ceiling':info['emissiveFactor']=[.56,.55,.53]
        if name=='Porcelain':info['emissiveFactor']=[1,.92,.78]
        if name=='Glazing':info['emissiveFactor']=[.78,.79,.79]
        if textures and name in ('Limewash','Oak'):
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
    (OUT/'studio.glb').write_bytes(content)
    print('studio.glb',triangles,'triangles',len(content),'bytes',len(mesh),'materials')

if __name__=='__main__':
    floor()
    shell()
    window()
    tree()
    write()
