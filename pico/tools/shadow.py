"""Generate FitPath sofa and pillow contact shadows in metres, front +Z and normal +Y.

    python3 shadow.py                 # standard texture version
    python3 shadow.py --vertex        # optional texture-free fallback

The body shadow is centred below the sofa. Each pair of foot contacts is
positioned and faded independently during a lift. All planes face up.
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
    return ao*fade((X-x)/.113)*fade((Z-z)/.104)


def foot_pair(x,z):
    # One end of the sofa, with the two contacts 64 cm apart.
    rr=x*x+(abs(z)-.32)**2
    return 1-(1-.376*exp(-rr/(2*.056**2)))*(1-.90*exp(-rr/(2*.020**2)))


def pillow_shadow(x,z):
    # A filled centre and soft corners follow the bulge of the two fabric panels.
    radius=(x/.17)**4+(z/.16)**4
    return .56*max(0,1-radius)**2*exp(-1.5*sqrt(radius))


def png(alpha,half_x,half_z,width,height):
    def chunk(name,data):
        return pack('>I',len(data))+name+data+pack('>I',zlib.crc32(name+data))
    rows=bytearray()
    for j in range(height):
        z=half_z*(2*(j+.5)/height-1)
        rows.append(0)
        for i in range(width):
            x=half_x*(2*(i+.5)/width-1)
            rows.extend((255,255,255,alpha(x,z)))
    return (b'\x89PNG\r\n\x1a\n'+chunk(b'IHDR',pack('>IIBBBBB',width,height,8,6,0,0,0))+
            chunk(b'IDAT',zlib.compress(rows,9))+chunk(b'IEND',b''))


def glb(vertex_only=False,name='shadow'):
    if name=='feet-shadow':
        half_x,half_z,width,height=.22,.54,96,224
        density=foot_pair
    elif name=='pillow_shadow':
        half_x,half_z,width,height=.17,.16,128,128
        density=pillow_shadow
    else:
        half_x,half_z,width,height=X,Z,W,H
        density=lambda x,z: shadow(x,z,name=='upright-shadow')

    def alpha(x,z):
        return round(255*density(x,z))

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
            if name=='feet-shadow':
                for v in (0.,.012,.023,.037,.052,.084):
                    places.update((contact-v,contact+v))
            return sorted(places|{-p for p in places})
        xs,zs=axis(half_x,0.),axis(half_z,.32)
    else:
        xs,zs=[-half_x,half_x],[-half_z,half_z]
        doc['images']=[{'bufferView':view(png(alpha,half_x,half_z,width,height)),'mimeType':'image/png'}]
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
    box=[unpack_from('<f',pack('<f',v))[0] for v in (half_x,0.,half_z)]
    attrs={'POSITION':attribute(pts,'3f','VEC3',min=[-box[0],0.,-box[2]],max=box),
           'NORMAL':attribute([(0,1,0)]*len(pts),'3f','VEC3'),
           'TEXCOORD_0':attribute([((x/half_x+1)/2,(z/half_z+1)/2) for x,_,z in pts],'2f','VEC2')}
    if vertex_only:
        attrs['COLOR_0']=attribute([(255,255,255,alpha(x,z)) for x,_,z in pts],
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
    for name in ('shadow','upright-shadow','feet-shadow','pillow_shadow'):
        path=Path(__file__).resolve().parents[1] / 'src/main/assets' / (name+('-vertex.glb' if vertex else '.glb'))
        path.write_bytes(glb(vertex,name))
        print(path.name,path.stat().st_size,'bytes')
