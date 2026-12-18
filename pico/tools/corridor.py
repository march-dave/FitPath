"""Generate the fixed L-turn and Loft rooms and the adjustable My Home parts.

Units are metres, Y up. The floor is at zero, and the inner elbow is (0,0,0).
The inside walls and the cutaway outlines share the same footprint.
"""
import json, random, struct, zlib
from math import sqrt, sin, cos, pi, exp
from pathlib import Path

OUT=Path(__file__).resolve().parents[1] / "src/main/assets"
rng=random.Random(25011)
up=(0,1,0)
front=(0,0,1)
right=(1,0,0)
H=2.60
END=4.21
FOYER=9.5
mesh={}
paints={
    'Limewash':('fffdf7',.9),
    'Oak':('ffe8c8',.7),
    'Glazing':('fcfcff',.85),
    'Ceiling':('fffefa',.9),
    'Porcelain':('fff3da',.8),
    'Enamel':('ffffff',.65),
    'Teal':('91f4d8',.55),
    'Glow':('80efcb',.58),
    'Brass':('ffdea4',.44),
    'Sage':('efeee6',.9),
    'Plaster':('fff8ec',.91),
    'Warning':('ffad38',.7),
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

def write(scene,textures=True):
    """Single mesh, one indexed draw per material."""
    doc={'asset':{'version':'2.0','generator':'FitPath Corridor'},'scene':0,
         'scenes':[{'nodes':[0]}],'nodes':[{'mesh':0,'name':scene}],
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
        if name=='Glow':info['emissiveFactor']=[.024,.50,.34]
        if name=='Warning':info['emissiveFactor']=[1,.22,.014]
        if name=='Teal':info['emissiveFactor']=[.001,.033,.028]
        if name=='Brass':info['pbrMetallicRoughness']['metallicFactor']=.28
        if name=='Sage':info['emissiveFactor']=[.064,.081,.074]
        if name=='Plaster':info['emissiveFactor']=[.081,.071,.058]
        if name=='Ceiling':info['emissiveFactor']=[.56,.55,.53]
        if name=='Porcelain':info['emissiveFactor']=[1,.92,.78]
        if name=='Glazing':info['emissiveFactor']=[.78,.79,.79]
        if textures and name in ('Limewash','Oak','Plaster'):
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
    (OUT/(scene+'.glb')).write_bytes(content)
    print((scene+'.glb'),triangles,'triangles',len(content),'bytes',len(mesh),'materials')

def span(a,b,step=.30):
    return sequence(a,b,max(1,round((b-a)/step)))

def floor(x0,z0,x1,z1,rows):
    """Edge-lit staggered boards. The grain and end joints run through the open view."""
    def light(p):
        x,_,z=p
        edge=min(x-x0,x1-x,z-z0,z1-z)
        if abs(x-mid)<.45:
            edge=min(x-x0,x1-x,max(edge,.45-abs(x-mid)))
        shade=.37*occluded(edge,.21)
        shade+=.18*pool((abs(x-mid)-.50)/.16,(z-3.10)/.21)
        beam=.23*pool((x-left-.65-(z-5)*.38)/1.07,(z-5.23)/1.32)
        return (.97+beam+.04*sin(3*z))*(1-shade)
    def plane(x,z):return x,0,z
    grid('Oak',span(x0,x1,.56),span(z0,z1,.48),lambda x,z:(x,-.0015,z),up,'ac8761',light)
    colors=['d7ae87','d9b38b','ddb98f','ddb993','d7b290','e0b98d','deb68e','d5b18c']
    for l,h in zip(sequence(z0,z1,rows),sequence(z0,z1,rows)[1:]):
        a=x0-rng.uniform(.1,1.52)
        while a<x1:
            b=a+rng.uniform(1.54,2.27)
            start,stop=max(a+.0018,x0),min(b-.0018,x1)
            if stop>start+.001:
                grid('Oak',span(start,stop,.22),[l+.0015,h-.0015],plane,up,rng.choice(colors),light)
            a=b

def fixture(x,z):
    for level,r,m,tone in [
        (.003,.084,'Ceiling','978777'),(.005,.079,'Ceiling','f4eedb'),
        (.008,.067,'Ceiling','625745'),(.01,.061,'Porcelain','fff6de')
    ]:
        pts=[(x+r*cos(i*pi/12),H-level,z+r*sin(i*pi/12)) for i in range(24)]
        face(m,pts,(0,-1,0),tone)

def ceiling(x0,z0,x1,z1):
    def shade(p):
        x,_,z=p
        return .96-.46*occluded(min(x-x0,x1-x,z-z0,z1-z),.3)
    grid('Ceiling',span(x0,x1,.43),span(z0,z1,.43),
         lambda x,z:(x,H,z),(0,-1,0),'f6f1e7',shade)

def wall(axis,offset,start,end,sign=1,hue='ece4d6',low=0,high=H,accent=False):
    """Single flush wall face including inset skirting. axis is the plane normal."""
    n=(sign,0,0) if axis=='x' else (0,0,sign)
    def point(u,y):return (offset,y,u) if axis=='x' else (u,y,offset)
    def light(p):
        x,y,z=p
        t=z if axis=='x' else x
        if axis=='z' and offset in (3.15,3.05):
            x0,x1=(left,right_edge) if offset==3.15 else (-hall,END)
            d=min(t-x0,x1-t)
        else:
            d=min(t-start,end-t)
        ao=.23*occluded(min(y,H-y),.15)+.12*occluded(d,.2)
        wash=.16*pool((y-2.27)/.39,0)
        if axis=='z' and offset==3.15:
            wash+=.16*pool((x-left-.45)/1.45,(y-1.42)/1.4)
            ao+=.22*occluded(max(abs(abs(x-mid)-.52),y-2.16),.09)
            ao+=.13*occluded(max(abs(x-mid)-.52,abs(y-2.16)),.05)
        if axis=='z' and offset==back:
            wash+=.2*pool((x-mid)/.5,(y-1.69)/.91)
        if axis=='x' and offset==-hall:
            wash+=sum(.26*pool((z-a)/.5,(y-1.93)/.78) for a in (back*.5,.91,2.35))
        if axis=='z' and offset==back:
            wash+=sum(.22*pool((x-a)/.56,(y-1.96)/.76) for a in (1.53,3.34))
        return (1.01-ao+wash)*(.96 if axis=='z' else 1.05)
    u=span(start,end,.27)
    mat='Sage' if accent else 'Plaster' if axis=='x' else 'Limewash'
    if low==0:
        grid('Oak',u,[0,.018],point,n,'9d7453',.76)
        grid('Limewash',u,[.018,.10],point,n,'ede3ce',.93)
        grid('Oak',u,[.10,.108],point,n,'ad845d')
        low=.108
    ys=[low,*[y for y in (.16,.32,.59,1.0,1.42,1.81,2.09,2.17,2.28,2.43,2.51,2.575) if low<y<high],high]
    grid(mat,u,ys,point,n,hue,light)

def inside():
    # Front faces coincide with the solver planes. Trim is recessed.
    for axis,stop,normal in [('x',3.05,(-1,0,0)),('z',END,(0,0,-1))]:
        def point(t,y):return (0,y,t) if axis=='x' else (t,y,0)
        wall(axis,0,.048,stop,-1,'a0bcaf',high=.65,accent=True)
        wall(axis,0,.048,stop,-1,'c1d6c8',low=.69,accent=True)
        grid('Teal',[0,.048],[0,H],point,normal,'147269')
        grid('Teal',[.048,stop],[.65,.673],point,normal,'368880')
        grid('Brass',[.048,stop],[.673,.69],point,normal,'dab77e')
    wall('x',.105,.105,3.05,1)
    wall('z',.105,.105,END,1)

def cutaway():
    # A transparent face can still occlude a spatial panel. Draw the
    # perimeter alone while retaining the full walls in the solver.
    for axis,stop in [('x',3.05), ('z',END)]:
        if axis=='x':
            box('Teal',0,.015,0,.034,.105,stop,'16494b')
            box('Glow',0,.105,0,.034,.115,stop,'80efcb')
            box('Teal',0,H-.036,0,.034,H,stop,'16494b')
        else:
            box('Teal',.034,.015,0,stop,.105,.034,'16494b')
            box('Glow',.034,.105,0,stop,.115,.034,'80efcb')
            box('Teal',.034,H-.036,0,stop,H,.034,'16494b')
    box('Teal',0,0,0,.023,H,.023,'195f5b')
    for i in range(22):
        box('Glow',-.001,i*.12,-.001,.024,i*.12+.067,.024,'80efcb')

def contact():
    box('Warning',-.004,0,-.004,.029,1.16,.029,'ffad38')
    for i in range(7):
        y=.12+i*.14
        box('Warning',.025,y,.002,.125,y+.015,.028,'ffad38')
        box('Warning',.002,y,.028,.028,y+.015,.125,'ffad38')

def doorway():
    a,b=mid-.45,mid+.45
    for z,x0,x1,k in [(3.15,left,right_edge,1),(3.05,-hall,END,-1)]:
        wall('z',z,x0,a-.075,k)
        wall('z',z,b+.075,x1,k)
        wall('z',z,a-.075,b+.075,k,low=2.175)
    # Natural oak reveal, brushed brass bead and a narrow luminous line.
    for sign in (-1,1):
        jamb(sign,mid+sign*.45)
    lintel(a,b)
    sill(a,b)

def jamb(sign,x):
    u,v=sorted((x,x+sign*.075))
    box('Oak',u,0,3.05,v,2.10,3.15,'b27d50')
    l,r=sorted((x+sign*.016,x+sign*.075))
    box('Oak',l,0,3.15,r,2.116,3.182,'b27d50')
    for off,width,m,tone in [(.016,.011,'Brass','f0c78a'),(.029,.016,'Glow','64d0b5')]:
        l,r=sorted((x+sign*off,x+sign*(off+width)))
        box(m,l,.002,3.182,r,2.129 if m=='Glow' else 2.116,3.185,tone)

def lintel(a,b):
    box('Oak',a-.075,2.10,3.05,b+.075,2.175,3.15,'bd8a5c')
    box('Oak',a-.075,2.116,3.15,b+.075,2.175,3.182,'bd8a5c')
    box('Brass',a-.027,2.116,3.182,b+.027,2.127,3.185,'f0c78a')
    box('Glow',a-.045,2.129,3.182,b+.045,2.145,3.185,'64d0b5')

def sill(a,b):
    box('Oak',a,-.018,3.05,b,0,3.15,'b88c60')
    for z in (3.05,3.14):
        face('Brass',[(a,.001,z),(b,.001,z),(b,.001,z+.01),(a,.001,z+.01)],up,'ddbb84')

def arrow(x,z,angle):
    def p(u,t):return x+u*cos(angle)-t*sin(angle),.002,z+t*cos(angle)+u*sin(angle)
    for k in (-1,1):
        pts=[(0,-.064),(k*.123,.013),(k*.123,.061),(0,-.016)]
        face('Teal',[p(u,t) for u,t in pts],up,'13796e')

def directions():
    # An inlaid itinerary with an elliptical bend for asymmetric halls.
    entry_path()
    exit_path()
    bend_markers()
    turn_badge()
    destination_badge()
    wall_inlay()

def entry_path():
    for z in (6.15,5.15,4.17,3.50,2.53,1.66,.82,.24):
        arrow(mid,z,0)

def exit_path():
    for x in (.38,1.09,1.80):
        arrow(x,back/2,pi/2)

def bend_markers():
    for j in range(6):
        a=(j+.4)*pi/12
        x,z=mid*cos(a),back*.5*sin(a)
        face('Teal',[(x+.027*cos(t*pi/6),.002,z+.027*sin(t*pi/6)) for t in range(12)],up,'237c72')

def turn_badge():
    # Direction badge is flush mounted to the rear wall.
    z=back+.001
    for y,r,m,tone,d in [(1.56,.30,'Brass','dbaf76',.0005),(1.56,.28,'Teal','195f5b',.0015)]:
        face(m,[(mid+r*cos(i*pi/24),y+r*sin(i*pi/24),z+d) for i in range(48)],front,tone)
    for dx in (-.14,.014):
        for k in (-1,1):
            pts=[(0,0),(-.105,k*.13),(-.041,k*.13),(.07,0)]
            face('Porcelain',[(mid+dx+x+.08,1.56+y,z+.003) for x,y in pts],front,'fff5e4')

def destination_badge():
    # Echo the mark on the end wall with a check for the destination.
    for r,m,tone,d in [(.296,'Brass','dbaf76',.0015),(.276,'Teal','175c55',.003)]:
        face(m,[(END-d,1.56+r*sin(i*pi/24),back/2+r*cos(i*pi/24)) for i in range(48)],(-1,0,0),tone)
    for part in [[(-.138,.013),(-.096,.055),(-.043,.002),(-.043,-.086)],
                 [(-.043,.002),(.107,.152),(.15,.108),(-.043,-.086)]]:
        face('Porcelain',[(END-.0045,1.53+v,back/2+u) for u,v in part],(-1,0,0),'fff5e4')

def wall_inlay():
    # In the open view this brass and teal inlay locates the actual wall edge.
    for t in (0,.78,1.56,2.34,3.12,3.9):
        for axis,limit in [('x',END),('z',3.04)]:
            if t>=limit:continue
            def p(a,b):return (a,.0025,b) if axis=='x' else (b,.0025,a)
            stop=min(t+.71,limit)
            for m,c,a,b in [('Brass','e9be7a',.005,.018),('Teal','23766e',.019,.035)]:
                face(m,[p(t+.04,a),p(stop,a),p(stop,b),p(t+.04,b)],up,c)

def build():
    rng.seed(482)
    floor(left,3.15,right_edge,FOYER,30)
    floor(-hall,back,END,3.05,20)
    ceiling(left,3.15,right_edge,FOYER)
    ceiling(-hall,back,END,3.05)
    for x in [mid-1.69,mid,mid+1.69]:
        for z in (4.06,6.16,8.40):fixture(x,z)
    for x in [mid,1.53,3.34]:
        for z in (back/2,.91,2.35):fixture(x,z)
    wall('x',left,3.15,FOYER,1)
    wall('x',right_edge,3.15,FOYER,-1,'bac9bf')
    wall('z',FOYER,left,right_edge,-1)
    hall_walls()
    doorway()
    directions()
    dress_foyer()
    dress_hall()

def hall_walls():
    wall('x',-hall,back,3.05,1)
    wall('x',END,back,3.05,-1,'91aea4',accent=True)
    # A recessed print keeps the 115/128 cm exit free of any frame thickness.
    wall('z',back,-hall,1.2)
    wall('z',back,1.2,2.6,high=1.08)
    wall('z',back,1.2,2.6,low=1.88)
    wall('z',back,2.6,END)

def dress_foyer():
    box('Oak',left,0,3.151,left+.91,H,3.167,'745336')
    for i in range(15):
        x=left+.012+i*.06
        box('Oak',x,0,3.167,x+.038,H,3.192,rng.choice(('cd9864','bd885a','c58e62')))
    # Tall luminous sidelight to the left of the foyer.
    box('Oak',left+.002,.126,4.01,left+.073,2.48,6.71,'b7895b')
    for i in range(3):
        z=4.05+.89*i
        box('Glazing',left+.073,.177,z,left+.079,2.43,z+.835,'d3e0e2')
    # Gallery print with a wood frame and a layered landscape.
    picture(mid+1.51,1.51,3.151,1.14,.91)

def dress_hall():
    picture(1.90,1.48,back-.032,1.4,.80)
    # Two groups of slender timber inlays on the long wall, outside the turn.
    for start in (back+.17,2.46):
        for i in range(7):
            z=start+i*.055
            grid('Oak',[z,z+.034],[.11,H],lambda t,y:(-hall+.0015,y,t),right,
                 rng.choice(('cc996b','c49671','d2aa82')))
    # Recessed cove seams, bright at the diffuser and softer underneath.
    for x in (-hall,):
        for y,dy,m,tone in [(2.50,.022,'Oak','b39f83'),(2.504,.011,'Porcelain','fff1d2')]:
            grid(m,[back,3.045],[y,y+dy],lambda t,h:(x+(.005 if m=='Porcelain' else .003),h,t),right,tone)

def picture(x,y,z,w,h):
    box('Oak',x-w/2,y-h/2,z,x+w/2,y+h/2,z+.026,'85563a')
    def graphic(coords,color,d):
        face('Enamel',[(x+u*w,y+v*h,z+d) for u,v in coords],front,color)
    graphic([(-.479,-.474),(.479,-.474),(.479,.474),(-.479,.474)],'fffbeb',.027)
    graphic([(-.431,-.41),(.431,-.41),(.431,.41),(-.431,.41)],'e5d5b5',.028)
    graphic([(-.16+.14*h/w*cos(i*pi/24),.138+.14*sin(i*pi/24)) for i in range(48)],'ce733f',.029)
    graphic([(-.431,-.41),(.431,-.41),(.431,.09),(.26,.18),(-.431,-.16)],'78978e',.030)
    graphic([(-.431,-.41),(.431,-.41),(.431,-.30),(-.16,.032),(-.431,-.11)],'b07658',.031)
    graphic([(-.431,-.41),(.431,-.41),(.431,-.048),(-.431,-.31)],'205453',.032)

def configure(entry,exit_hall):
    global hall,back,mid,left,right_edge
    hall,back=entry,-exit_hall
    mid=-hall/2
    left,right_edge=mid-2.7,mid+2.7


def home_parts():
    """Export independently stretchable pieces for HomeModels.kt.

    Author with the normal 115 cm hall and 90 x 210 cm door so the grain,
    corner shading and fixture density match the presets. For variable spans
    only, store a local 0..1 (or -1..0) interval about a fixed reference point.
    The runtime scales these spans in metres. The pivot stays at (0, 0, 0).
    """
    configure(1.15,1.15)
    rng.seed(482)
    mesh.clear()

    def part(name, origin=(0,0,0), size=(1,1,1), textured=False):
        # Faces in each stretch direction are axis aligned. Keep the original
        # normals, colours and texture coordinates for every panel.
        for vertices, _, _ in mesh.values():
            for i,row in enumerate(vertices):
                xyz=tuple((row[k]-origin[k])/size[k] for k in range(3))
                vertices[i]=(*xyz,*row[3:])
        write('home_'+name,textures=textured)
        mesh.clear()

    # The staging room slides sideways to remain centred on the door.
    floor(left,3.15,right_edge,FOYER,30)
    ceiling(left,3.15,right_edge,FOYER)
    for x in [mid-1.69,mid,mid+1.69]:
        for z in (4.06,6.16,8.40):fixture(x,z)
    wall('x',left,3.15,FOYER,1)
    wall('x',right_edge,3.15,FOYER,-1,'bac9bf')
    wall('z',FOYER,left,right_edge,-1)
    dress_foyer()
    entry_path()
    part('foyer',(mid,0,0),(1,H,1),True)

    # The outer walls, floor and ceiling span the entire hall. The inner
    # corner is a separate entity shared with the original L-turn.
    floor(-hall,back,END,3.05,20)
    ceiling(-hall,back,END,3.05)
    for x in [mid,1.53,3.34]:
        for z in (back/2,.91,2.35):fixture(x,z)
    hall_walls()
    dress_hall()
    part('hall',(END,0,3.05),(END+hall,H,3.05-back),True)

    # Re-centre the badges without stretching their circles or arrows.
    turn_badge()
    part('turn',(mid,0,back))
    exit_path()
    destination_badge()
    part('exit',(0,0,back/2))
    bend_markers()
    part('dots',size=(hall,1,-back))

    # Front wings extend from the foyer sides to the outside of each jamb.
    # Reuse a single back-facing panel on the two sides of the opening.
    a,b=mid-.45,mid+.45
    l,r=a-.075,b+.075
    wall('z',3.15,left,l)
    part('left',(left,0,0),(l-left,H,1),True)
    wall('z',3.15,r,right_edge)
    part('right',(right_edge,0,0),(right_edge-r,H,1),True)
    # Keep the same limewash texture on every adjacent piece. Without it
    # the lintel panel renders lighter than the full-height wings.
    wall('z',3.05,r,END,-1)
    part('rear',(r,0,0),(END-r,H,1),True)

    # On the left, the rear panel's far end meets the header. Bake the
    # same corner shading there and wrap U by a whole number of tiles.
    wall('z',3.05,-hall,r,-1,low=2.175)
    rear=mesh['Limewash'][0]
    tiles=(END+hall)*.67
    for i,row in enumerate(rear):
        t=(r-row[0])/(r+hall)
        u=row[-2]+t*(tiles-round(tiles))
        rear[i]=(r-t*(r-l),*row[1:-2],u,row[-1])
    wall('z',3.15,l,r,low=2.175)
    part('above',(mid,2.175,0),(r-l,H-2.175,1),True)

    # Trim is always 75 mm wide. The inside edges of the timber, including
    # the underside of the lintel, define the exact clear opening.
    jamb(-1,a)
    part('post_left',(a,0,0),(1,2.10,1))
    jamb(1,b)
    part('post_right',(b,0,0),(1,2.10,1))
    lintel(a,b)
    part('lintel',(mid,2.10,0),(r-l,1,1))
    sill(a,b)
    part('sill',(mid,0,0),(b-a,1,1))

if __name__=='__main__':
    for scene,entry,exit_hall in [('corner',1.15,1.15),('loft',1.40,1.28)]:
        configure(entry,exit_hall)
        mesh.clear()
        build()
        write(scene)
        mesh.clear()
        inside()
        write(scene+'_inside')
    for model in (cutaway,contact):
        mesh.clear()
        model()
        write(model.__name__)
    home_parts()
