"""Generate the FitPath sofa contact shadow in metres, front +Z and normal +Y.

    python3 shadow.py                 # standard texture version
    python3 shadow.py --vertex        # optional texture-free fallback

The mesh origin is on the floor, directly below the centre of the sofa. Match
the sofa's X and Z scale factors and yaw, and raise the mesh 2 mm above the
floor. Neither floor texture nor direction of illumination is baked in.
"""
import json
from math import erf, exp, sqrt
from pathlib import Path
from struct import pack, unpack_from
import sys
import zlib

X, Z = 1.14, .64
W, H = 512, 256


def shadow(x,z,on_end):
    # On end, the armrest centre is 5.1 cm from the mid-height of the
    # original sofa. The runtime compresses the X span from 180 to 85 cm.
    x,z=abs(x-(.051*180/85 if on_end else 0)),abs(z)
    # Integral of a Gaussian over a rectangle. Layer a short, dense shadow
    # at the wood rail and a broader, lower-contrast penumbra from the body.
    def coverage(a,b,s):
        k = 1/(s*sqrt(2))
        return ((erf((a+x)*k)+erf((a-x)*k)) *
                (erf((b+z)*k)+erf((b-z)*k))) * .25
    def fade(x):
        t=min(1,max(0,x))
        return t*t*(3-2*t)
    if on_end:
        ao = .55*coverage(.48,.345,.046)+.31*coverage(.61,.34,.148)
        return ao*fade((X-x)/.113)*fade((Z-z)/.104)
    ao = .35*coverage(.82,.318,.090)+.29*coverage(.75,.266,.170)+.065*coverage(.69,.215,.085)
    # The original splayed feet touch the floor at (±0.80, ±0.32).
    rr=(x-.8)**2+(z-.32)**2
    dark=(1-ao)*(1-.376*exp(-rr/(2*.056**2)))*(1-.90*exp(-rr/(2*.020**2)))
    return (1-dark)*fade((X-x)/.113)*fade((Z-z)/.104)


def alpha(x,z,on_end):
    return round(255*shadow(x,z,on_end))


def png(on_end):
    def chunk(name,data):
        return pack('>I',len(data))+name+data+pack('>I',zlib.crc32(name+data))
    rows=bytearray()
    for j in range(H):
        z=Z*(2*(j+.5)/H-1)
        rows.append(0)
        for i in range(W):
            x=X*(2*(i+.5)/W-1)
            rows.extend((255,255,255,alpha(x,z,on_end)))
    return (b'\x89PNG\r\n\x1a\n'+chunk(b'IHDR',pack('>IIBBBBB',W,H,8,6,0,0,0))+
            chunk(b'IDAT',zlib.compress(rows,9))+chunk(b'IEND',b''))


def glb(vertex_only=False,on_end=False):
    blob=bytearray()
    material={'name':'Soft occlusion','alphaMode':'BLEND','doubleSided':True,
              'pbrMetallicRoughness':{'baseColorFactor':[.008,.006,.005,1.0],
                                     'metallicFactor':0,'roughnessFactor':1}}
    doc={'asset':{'version':'2.0','generator':'FitPath shadow.py'},
         'scene':0,'scenes':[{'nodes':[0]}],'nodes':[{'mesh':0,'name':'Footprint'}],
         'bufferViews':[],'accessors':[],'materials':[material]}

    def view(data,target=None):
        index=len(doc['bufferViews'])
        info={'buffer':0,'byteOffset':len(blob),'byteLength':len(data)}
        if target: info['target']=target
        blob.extend(data)
        blob.extend(bytes(-len(blob)%4))
        doc['bufferViews'].append(info)
        return index

    def attribute(rows,fmt,typ,component=5126,**options):
        index=len(doc['accessors'])
        data=b''.join(pack('<'+fmt,*r) for r in rows)
        info={'componentType':component,'count':len(rows),'type':typ,
              'bufferView':view(data,34963 if typ=='SCALAR' else 34962)}
        info.update(options)
        doc['accessors'].append(info)
        return index

    if vertex_only:
        def axis(half,contact):
            places={0.,half}
            for i in range(1,15):
                places.add(i*half/15)
            for v in (0.,.012,.023,.037,.052,.084):
                places.update((contact-v,contact+v))
            return sorted(places|{-p for p in places})
        xs,zs=axis(X,.8),axis(Z,.32)
    else:
        xs,zs=[-X,X],[-Z,Z]
        doc['images']=[{'bufferView':view(png(on_end)),'mimeType':'image/png'}]
        doc['samplers']=[{'magFilter':9729,'minFilter':9987,'wrapS':33071,'wrapT':33071}]
        doc['textures']=[{'source':0,'sampler':0}]
        material['pbrMetallicRoughness']['baseColorTexture']={'index':0}
    pts=[(x,0.,z) for z in zs for x in xs]
    step=len(xs)
    indices=[]
    for j in range(len(zs)-1):
        for i in range(step-1):
            a=j*step+i
            indices.extend([(v,) for v in (a,a+step,a+step+1,a,a+step+1,a+1)])
    box=[unpack_from('<f',pack('<f',v))[0] for v in (X,0.,Z)]
    attrs={'POSITION':attribute(pts,'3f','VEC3',min=[-box[0],0.,-box[2]],max=box),
           'NORMAL':attribute([(0,1,0)]*len(pts),'3f','VEC3'),
           'TEXCOORD_0':attribute([((x/X+1)/2,(z/Z+1)/2) for x,_,z in pts],'2f','VEC2')}
    if vertex_only:
        attrs['COLOR_0']=attribute([(255,255,255,alpha(x,z,on_end)) for x,_,z in pts],
                                   '4B','VEC4',5121,normalized=True)
    primitive={'mode':4,'material':0,'attributes':attrs,
               'indices':attribute(indices,'H','SCALAR',5123)}
    doc['meshes']=[{'primitives':[primitive]}]
    doc['buffers']=[{'byteLength':len(blob)}]
    data=json.dumps(doc,allow_nan=False,separators=(',',':')).encode()
    data+=b' '*(-len(data)%4)
    return (pack('<4sIII4s',b'glTF',2,28+len(data)+len(blob),len(data),b'JSON')+
            data+pack('<I4s',len(blob),b'BIN\0')+blob)


if __name__=='__main__':
    vertex='--vertex' in sys.argv
    for on_end,name in enumerate(('shadow','upright-shadow')):
        path=Path(__file__).resolve().parents[1] / 'src/main/assets' / (name+('-vertex.glb' if vertex else '.glb'))
        path.write_bytes(glb(vertex,on_end))
        print(path.name,path.stat().st_size,'bytes')
