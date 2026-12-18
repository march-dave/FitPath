"""Studio prop mesh helpers. Draw in centimetres and export in metres."""
from pathlib import Path
from math import sqrt
import json, struct
from artwork import ASPECT, bind_print

ROOT = Path(__file__).resolve().parents[1] / 'src/main/assets'

def sub(a,b):
    return tuple(x-y for x,y in zip(a,b))

def cross(a,b):
    return (a[1]*b[2]-a[2]*b[1], a[2]*b[0]-a[0]*b[2], a[0]*b[1]-a[1]*b[0])

def dot(a,b):
    return sum(x*y for x,y in zip(a,b))

def color(hexval):
    return tuple(((i/255+.055)/1.055)**2.4 if i>10 else (i/255)/12.92
                 for i in bytes.fromhex(hexval))

finishes = {'matte': ('ffffff', .88, 0), 'lake': ('ffffff', .88, 0)}
surfaces = {}
up = (0,1,0)
front = (0,0,1)

def poly(mat, pts, norm, tint=None, fade=None, uvs=None):
    """Convex coplanar face. Winding is chosen to match the exterior."""
    vs,ix = surfaces.setdefault(mat,([],[]))
    anchor = len(vs)
    n = cross(sub(pts[1],pts[0]),sub(pts[2],pts[0]))
    assert dot(n,n)>1e-11
    if dot(n,norm)<0:
        pts=pts[::-1]
        if uvs is not None: uvs=uvs[::-1]
        n=tuple(-x for x in n)
    n=tuple(x/sqrt(dot(n,n)) for x in n)
    base=color(finishes[mat][0])
    hues=color(tint) if tint else base
    for i,p in enumerate(pts):
        factor=fade(p) if fade else 1
        rgba=[min(1,hues[i]*factor/max(.0001,base[i])) for i in range(3)]
        uv=uvs[i] if uvs is not None else (p[0]*.01,(p[1]+p[2])*.01)
        vs.append((*[v*.01 for v in p],*n,*rgba,1.0,*uv))
    for i in range(1,len(pts)-1):
        ix.extend((anchor,anchor+i,anchor+i+1))

def tile(mat,x0,z0,x1,z1,y,tint=None):
    poly(mat,[(x0,y,z0),(x1,y,z0),(x1,y,z1),(x0,y,z1)],up,tint)

def box(mat,x0,z0,x1,z1,lo,hi,tint=None,gradient=.96):
    x0,x1=sorted((x0,x1))
    z0,z1=sorted((z0,z1))
    assert x0<x1 and z0<z1 and hi>lo
    foot=[(x0,z0),(x1,z0),(x1,z1),(x0,z1)]
    tile(mat,x0,z0,x1,z1,hi,tint)
    poly(mat,[(x,lo,z) for x,z in foot],(0,-1,0),tint)
    for i,n in enumerate(((0,0,-1),(1,0,0),(0,0,1),(-1,0,0))):
        x,z=foot[i]
        a,b=foot[(i+1)%4]
        poly(mat,[(x,lo,z),(a,lo,b),(a,hi,b),(x,hi,z)],n,tint,
             lambda p: gradient if p[1]==lo else 1)

def export(scene):
    doc={'asset':{'version':'2.0','generator':'FitPath floor models'},
         'scene':0,'scenes':[{'nodes':[0]}],'nodes':[{'mesh':0,'name':scene}],
         'meshes':[{'name':scene,'primitives':[]}],
         'materials':[],'bufferViews':[],'accessors':[]}
    data=bytearray()
    ntri=0
    def acc(rows, dim, indices=False, bounds=False):
        while len(data)%4:data.append(0)
        start=len(data)
        fmt=struct.Struct('<'+dim*('H' if indices else 'f'))
        for row in rows:data.extend(fmt.pack(*row))
        vi=len(doc['bufferViews'])
        doc['bufferViews'].append(dict(buffer=0,byteOffset=start,byteLength=len(data)-start,target=34963 if indices else 34962))
        info=dict(bufferView=vi,componentType=5123 if indices else 5126,count=len(rows),
                  type='SCALAR' if indices else 'VEC'+str(dim))
        if bounds:
            packed=list(fmt.iter_unpack(data[start:]))
            info['min']=list(map(min,zip(*packed)))
            info['max']=list(map(max,zip(*packed)))
        doc['accessors'].append(info)
        return len(doc['accessors'])-1
    for idx,(mat,(vs,ix)) in enumerate(surfaces.items()):
        rgb,rough,metal=finishes[mat]
        doc['materials'].append(dict(name=mat,pbrMetallicRoughness=dict(
            baseColorFactor=[*color(rgb),1],roughnessFactor=rough,metallicFactor=metal)))
        if mat in ASPECT:
            bind_print(doc,data,doc['materials'][-1],mat)
        attrs={}
        for key,pos,dim in (('POSITION',0,3),('NORMAL',3,3),('COLOR_0',6,4),('TEXCOORD_0',10,2)):
            attrs[key]=acc([v[pos:pos+dim] for v in vs],dim,bounds=pos==0)
        assert len(ix)%3==0 and max(ix)<len(vs)<=65535
        ntri+=len(ix)//3
        doc['meshes'][0]['primitives'].append(dict(attributes=attrs,material=idx,
             indices=acc([(i,) for i in ix],1,True),mode=4))
    while len(data)%4:data.append(0)
    doc['buffers']=[dict(byteLength=len(data))]
    js=json.dumps(doc,separators=(',',':')).encode()
    js+=b' '*(-len(js)%4)
    header=struct.pack('<4sIII4s',b'glTF',2,28+len(js)+len(data),len(js),b'JSON')
    binary=header+js+struct.pack('<I4s',len(data),b'BIN\x00')+data
    (ROOT/(scene+'.glb')).write_bytes(binary)
    print(scene,ntri,'triangles',len(binary),'bytes',len(surfaces),'primitives')
