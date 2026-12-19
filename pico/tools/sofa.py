"""Create the FitPath two-seater and loose pillows as independent glTF 2.0 GLBs.

All pattern dimensions below are in cm. The exported mesh is in metres, with
Y up and the front at +Z. The origin is the collision box centre.
"""
from collections import defaultdict
from math import cos, exp, pi, radians, sin, sqrt, tau
import json
from pathlib import Path
from struct import pack, unpack

# Diffuse swatches are sRGB. glTF stores linear factors.
SWATCHES = {
    'Lagoon': ('228781', .89, 0),
    'Teal': ('167570', .90, 0),
    'Deep teal': ('126760', .89, 0),
    'Welt': ('3d9a90', .86, 0),
    'Saffron': ('efa537', .93, 0),
    'Ivory': ('f6e9cc', .91, 0),
    'Walnut': ('945c39', .62, 0),
    'Brass': ('d2a16d', .38, .46),
    'Foot': ('3b2e29', .75, 0),
}


def add(a,b):
    return tuple(i+j for i,j in zip(a,b))


def sub(a,b):
    return tuple(i-j for i,j in zip(a,b))


def mul(a,k):
    return tuple(i*k for i in a)


def dot(a,b):
    return sum(i*j for i,j in zip(a,b))


def unit(a):
    return mul(a, 1/sqrt(dot(a,a)))


def cross(a,b):
    x,y,z = a
    X,Y,Z = b
    return (y*Z-z*Y, z*X-x*Z, x*Y-y*X)


class Frame:
    def __init__(self, centre, pitch=0, yaw=0, roll=0):
        self.centre = centre
        x,y,z = map(radians, (pitch,yaw,roll))

        def rotate(p,q,r):
            s,t = p*cos(z)-q*sin(z), p*sin(z)+q*cos(z)
            u,v = t*cos(x)-r*sin(x), t*sin(x)+r*cos(x)
            return (s*cos(y)+v*sin(y), u, v*cos(y)-s*sin(y))

        self.axes = rotate(1,0,0), rotate(0,1,0), rotate(0,0,1)

    def rotate(self,p):
        return add(add(mul(self.axes[0],p[0]), mul(self.axes[1],p[1])),mul(self.axes[2],p[2]))

    def local(self,p):
        r = sub(p,self.centre)
        return tuple(dot(r,axis) for axis in self.axes)


class Geometry:
    def __init__(self):
        self.faces = defaultdict(list)
        self.occluders = []
        self.seams = []

    def vertex(self, frame, point, normal, uv, value=1):
        return (frame, add(frame.centre,frame.rotate(point)), frame.rotate(unit(normal)), uv, value)

    def quad(self, name, a,b,c,d):
        self.faces[name].extend(((a,b,c), (a,c,d)))

    def loft(self, name, old, new):
        for j in range(len(new)):
            self.quad(name,old[j-1],old[j],new[j],new[j-1])

    def cap(self,name,centre,ring,sign):
        for j in range(len(ring)):
            self.faces[name].append((centre,ring[j-1],ring[j]) if sign>0 else (centre,ring[j],ring[j-1]))

    def pad(self, frame, mat, dims, corner, fillet, crown=0, piping=False, back_crown=None):
        """Concentric upholstery panels with curved edge rolls and an inset join."""
        w,h,d = [a/2 for a in dims]
        assert min(w,h) > corner >= fillet and d>fillet
        self.occluders.append((frame, (w,h,d), fillet))
        perimeter = []
        for q in range(4):
            cx = (w-corner)*(1 if q in (0,3) else -1)
            cy = (h-corner)*(1 if q in (0,1) else -1)
            for i in range(6):
                a = (q+i/5)*pi/2
                perimeter.append((cx,cy,cos(a),sin(a)))
            count = max(2, 2*round((abs(cx) if q%2==0 else abs(cy))/8))
            for i in range(1,count):
                u = 1-2*i/count
                perimeter.append((cx*u,cy,0,cy/abs(cy)) if q%2==0 else (cx,cy*u,cx/abs(cx),0))
        last = []
        back_crown = crown if back_crown is None else back_crown

        def band(sign, angle, k=1, offset=0, tilt=0, value=1, fabric=None):
            a, n = radians(angle), radians(angle+tilt)
            r = corner-fillet+(fillet+offset)*cos(a)
            dome = crown if sign>0 else back_crown
            ring=[]
            for cx,cy,s,t in perimeter:
                x,y = (cx+s*r)*k, (cy+t*r)*k
                # The rolled edge continues the gradient at the face border.
                qx,qy = min(1,abs(x)/(w-fillet)),min(1,abs(y)/(h-fillet))
                z = sign*(d-fillet+(fillet+offset)*sin(a)-dome*(qx*qx+qy*qy-.54*qx*qx*qy*qy))
                normal = (s*cos(n) + 2*dome*x/(w-fillet)**2*(1-.54*qy*qy)*sin(n),
                          t*cos(n) + 2*dome*y/(h-fillet)**2*(1-.54*qx*qx)*sin(n), sign*sin(n))
                ring.append(self.vertex(frame, (x,y,z), normal, ((1+x/w)/2,(1-y/h)/2), value))
            if last:
                self.loft(fabric or mat, last, ring)
            else:
                self.cap(mat,self.vertex(frame,(0,0,-d),(0,0,-1),(.5,.5)), ring, -1)
            last[:] = ring

        for k in ((.32,.66) if back_crown else ()):
            band(-1,90,k)
        for angle in (90,68,45,23,0):
            band(-1,angle)
        band(1,0)
        if piping:
            delta = .27*180/(pi*fillet)
            band(1,18)
            band(1,36-2*delta, value=.82)
            band(1,36-delta, offset=-.048, tilt=-22, value=.52)
            band(1,36,offset=.19,value=.94,fabric='Welt')
            self.seams.append([v[1] for v in last])
            band(1,36+delta,offset=-.025,tilt=22,value=.70,fabric='Welt')
            band(1,36+2*delta)
        else:
            band(1,23)
        for angle in (54,72,90):
            band(1,angle)
        for k in ((.84,.64,.43,.22) if crown else ()):
            band(1,90,k)
        self.cap(mat,self.vertex(frame,(0,0,d),(0,0,1),(.5,.5)),last,1)

    def pillow(self,frame,dims,striped):
        w,h,d = [a/2 for a in dims]
        mat = 'Ivory' if striped else 'Saffron'
        nx,ny=22,18
        def fabric(i):
            if striped:
                if i in [12,13]: return 'Teal'
                if i==15: return 'Saffron'
                if i==10: return 'Deep teal'
            return mat

        def surface(i,j,side):
            u,v=-cos(i*pi/nx),-cos(j*pi/ny)
            x=w*u*(1-.072*(1-v*v)**2-.022*v**10)
            y=h*v*(1-.062*(1-u*u)**2-.021*u**10)
            pinch = sqrt(max(0,(1-u*u)*(1-v*v)))
            folds=1+.075*sin(14*u+1.2*v)*v**4+.075*sin(13*v-u)*u**4
            z=side*(.16+(d-.16)*pinch*folds)
            return (x,y,z)

        for side in (1,-1):
            points={(i,j):surface(i,j,side) for i in range(nx+1) for j in range(ny+1)}
            mesh={}
            for (i,j),p in points.items():
                du=sub(points[min(nx,i+1),j],points[max(0,i-1),j])
                dv=sub(points[i,min(ny,j+1)],points[i,max(0,j-1)])
                mesh[i,j]=self.vertex(frame,p,mul(cross(du,dv),side),
                                      (i/nx,1-j/ny),.86 if i in (0,nx) or j in (0,ny) else 1)
            for i in range(nx):
                for j in range(ny):
                    corner=(mesh[i,j],mesh[i+1,j],mesh[i+1,j+1],mesh[i,j+1])
                    self.quad(fabric(i),*(corner if side>0 else corner[::-1]))
            path = ([(i,0) for i in range(nx)]+[(nx,j) for j in range(ny)]+
                    [(i,ny) for i in range(nx,0,-1)]+[(0,j) for j in range(ny,0,-1)])
            if side>0:
                front=[mesh[idx] for idx in path]
            else:
                self.loft(mat,[mesh[idx] for idx in path], front)
        # Rounded cord joins the two gathered fabric panels.
        # Omit the closest ring to each corner; the tight sampling along
        # the panel edges would otherwise pinch the inside of the cord.
        edge=[surface(i,j,0) for i,j in path
              if i not in (1,nx-1) and j not in (1,ny-1)]
        rings=[]
        for k,p in enumerate(edge):
            tangent=unit(sub(edge[(k+1)%len(edge)],edge[k-1]))
            radial=cross(tangent,(0,0,1))
            ring=[]
            for j in range(6):
                a=tau*j/6
                n=add(mul(radial,cos(a)),(0,0,sin(a)))
                ring.append(self.vertex(frame,add(p,mul(n,.255)),n,(k/len(edge),j/6),.68))
            rings.append(ring)
        for k,ring in enumerate(rings):
            self.loft(mat,ring,rings[k-1])

    def leg(self,s,t):
        base=Frame((80*s,0,32*t))
        direction=(-.30*s,1,-.25*t)
        # Ring caps remain level as the shaft leans in towards the base.
        def ring(y,r,falloff,slope=0,up=None):
            result=[]
            for i in range(16):
                a=tau*i/16
                x,z=cos(a),-sin(a)
                p=add(mul(direction,y),(r*x,0,r*z))
                n=(0,up,0) if up else (x,-x*direction[0]-z*direction[2]-slope,z)
                result.append(self.vertex(base,p,n,(i/16,y/14),falloff))
            return result

        for mat,y0,y1,r0,r1,value in [('Foot',0,1.18,1.82,1.95,.92),
                                       ('Brass',1.18,3.32,1.95,2.16,1),
                                       ('Walnut',3.32,13.5,2.16,3.3,.80)]:
            slope=(r1-r0)/(y1-y0)
            self.loft(mat,ring(y0,r0,value,slope),ring(y1,r1,value,slope))
        for y,r,sign,mat in [(0,1.82,-1,'Foot'),(13.5,3.3,1,'Walnut')]:
            self.cap(mat,self.vertex(base,mul(direction,y),(0,sign,0),(.5,.5)),ring(y,r,1,up=sign),sign)

    def occlusion(self, vertex):
        # A soft contact gradient in vertex colours. Does not depend on the
        # direction of gravity, so lighting still works with an upright sofa.
        frame,p,n,uv,base=vertex
        v=1
        for other,half,rad in self.occluders:
            if frame is other: continue
            q=other.local(p)
            a,b,c=(abs(i)-h for i,h in zip(q,half))
            if max(a,b,c)>15:continue
            dist=sqrt(sum(max(0,t+rad)**2 for t in (a,b,c)))-rad
            toward=unit(sub(other.centre,p))
            weight=max(0,min(1,.72+dot(toward,n)))
            v=min(v,1-weight*.58*exp(-max(0,dist)/4.1))
        return min(1,base*v)


def sofa():
    g=Geometry()
    for side in (-1,1):
        g.leg(side,-1)
        g.leg(side,1)
    g.pad(Frame((0,13.55,0),-90),'Walnut',(168,70,4.3),4,.64)
    g.pad(Frame((0,15.48,0),-90),'Foot',(166.5,69.4,1.65),4,.37)
    g.pad(Frame((0,22.25,3.5)),'Deep teal',(151,13.9,72),4.3,3.65,.3)
    g.pad(Frame((0,42.8,-34.15)),'Deep teal',(179.4,55,11.7),5.2,3.55,.45)
    for s in (-1,1):
        g.pad(Frame((s*81.95,37.4,3.45),-90),'Teal',(16.1,73.1,44.8),5.8,4.9,.37,True)
        g.pad(Frame((s*36.95,37,6.4),-90),'Lagoon',(73.45,66.8,16.8),5.65,3.6,1.35,True,.5)
        g.pad(Frame((s*36.95,62.5,-18.95),-11.5),'Lagoon',(73.5,44,19),7.5,5.0,1.75,True,1.35)
    return g


def linear(code):
    return [round((v/255/12.92 if v<11 else ((v/255+.055)/1.055)**2.4),6)
            for v in bytes.fromhex(code)] + [1]


def encode(g, ghost=False, size=(1.8,.85,.80), label='Sofa'):
    points=[v[1] for faces in g.faces.values() for tri in faces for v in tri]
    lo,hi=[tuple(op(a) for a in zip(*points)) for op in (min,max)]
    # Fix the exact outer dimensions after rounding the reclined back cushions.
    centre=mul(add(lo,hi),.5)
    scales=tuple(m/(b-a) for m,a,b in zip(size,lo,hi))
    mesh={'name':'FitPath '+label.lower(),'primitives':[]}
    doc={'asset':{'version':'2.0','generator':'FitPath sofa.py'},
         'scene':0,'scenes':[{'nodes':[0]}],'nodes':[{'name':label,'mesh':0}],
         'meshes':[mesh],'materials':[],'accessors':[],'bufferViews':[]}
    blob=bytearray()

    def accessor(data,fmt,ty,component=5126,normalized=False):
        offset=len(blob)
        for row in data: blob.extend(pack('<'+fmt,*row))
        size=len(blob)-offset
        blob.extend(bytes(-len(blob)%4))
        view={'buffer':0,'byteOffset':offset,'byteLength':size,'target':34963 if ty=='SCALAR' else 34962}
        ref={'bufferView':len(doc['bufferViews']),'componentType':component,'count':len(data),'type':ty}
        if normalized:ref['normalized']=True
        if ty=='VEC3':
            for key,fn in [('min',min),('max',max)]:
                ref[key]=[unpack('<f',pack('<f',fn(col)))[0] for col in zip(*data)]
        doc['bufferViews'].append(view)
        doc['accessors'].append(ref)
        return len(doc['accessors'])-1

    for name,(rgb,rough,metal) in SWATCHES.items():
        if not g.faces.get(name): continue
        lookup={}
        pos,normals,uvs,tones,idx=[],[],[],[],[]
        for triangle in g.faces[name]:
            for v in triangle:
                if v not in lookup:
                    lookup[v]=len(pos)
                    p,n,uv=v[1:4]
                    pos.append(tuple(s*(a-b) for a,b,s in zip(p,centre,scales)))
                    normals.append(unit(tuple(a/s for a,s in zip(n,scales))))
                    uvs.append(uv)
                    tones.append((round(g.occlusion(v)*255),)*3+(255,))
                idx.append((lookup[v],))
        doc['materials'].append({'name':name,'pbrMetallicRoughness':{
            'baseColorFactor':linear(rgb),'metallicFactor':metal,'roughnessFactor':rough}})
        if ghost:
            # A translucent second material for the preview. Retain the
            # upholstery shading and the same physical coordinates.
            shell = doc['materials'][-1]
            shell['alphaMode'] = 'BLEND'
            light = name == 'Welt'
            shell['emissiveFactor'] = [.22,.83,1] if light else [.002,.24,.58]
            shell['pbrMetallicRoughness']['baseColorFactor'] = [.02,.58,.98,.70]
        attrib={'POSITION':accessor(pos,'3f','VEC3'),'NORMAL':accessor(normals,'3f','VEC3'),
                'TEXCOORD_0':accessor(uvs,'2f','VEC2'),'COLOR_0':accessor(tones,'4B','VEC4',5121,True)}
        mesh['primitives'].append({'material':len(doc['materials'])-1,'mode':4,
                                  'attributes':attrib,'indices':accessor(idx,'H','SCALAR',5123)})
    doc['buffers']=[{'byteLength':len(blob)}]
    encoded=json.dumps(doc,separators=(',',':'),allow_nan=False).encode('utf8')
    encoded+=b' '*(-len(encoded)%4)
    return (pack('<4sIII4s',b'glTF',2,28+len(encoded)+len(blob),len(encoded),b'JSON')+encoded+
            pack('<I4s',len(blob),b'BIN\0')+blob)


if __name__=='__main__':
    out=Path(__file__).resolve().parents[1] / 'src/main/assets'

    def save(name, data):
        path=out / (name+'.glb')
        path.write_bytes(data)
        print(path.name,path.stat().st_size,'bytes')

    save('sofa',encode(sofa()))
    # Runtime poses move these independently. Keep the pivot at the centre
    # and avoid baking a permanent pillow shadow into the upholstery.
    for name,dims,striped in [('pillow_gold',(33,34,15),False),
                              ('pillow_stripe',(31,30,14),True)]:
        g=Geometry()
        g.pillow(Frame((0,0,0)),dims,striped)
        save(name,encode(g,size=mul(dims,.01),label='Pillow'))
