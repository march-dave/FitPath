"""Luminous wayfinding meshes for the PICO room. Metres, Y up. No textures."""
from math import cos, sin, pi, tau
import corridor as c
import sofa

effects = {}
for name, color, emission in [
    ('Ice', 'c1ffff', (.36, .94, 1)), ('Cyan', '1cdbff', (.008, .61, 1)),
    ('Green', '29fc97', (.01, .98, .34)), ('Red', 'ff3129', (1, .018, .012)),
    ('Hot', 'ffcbc2', (1, .44, .34)), ('Ink', '0d2638', (.004,.018,.026))
]:
    c.paints[name] = color, .65
    effects[name] = dict(emissiveFactor=emission, doubleSided=True)
    c.paints[name+'Glow'] = color, .65
    effects[name+'Glow'] = dict(effects[name], alphaMode='BLEND')


def save(name):
    c.write('guide_'+name, False, effects)
    c.mesh.clear()


def strip(mat, rows):
    # Indexed quads. The transparent skirts fade to zero at the outside edge.
    vs, ix, _ = c.mesh.setdefault(mat, ([], [], {}))
    for j, row in enumerate(rows):
        for i, (p, alpha) in enumerate(row):
            if i and j:
                k = len(vs)
                n = k-len(row)
                ix.extend([n-1, k-1, k, k, n, n-1])
            vs.append((*p, 0,1,0, 1,1,1,alpha, 0,0))


def ribbon(color, points, width, glow=0, core=False):
    # Each sample is a centre and a unit vector pointing across the ribbon.
    def bands(material, profile, lift):
        strip(material, [[(c.add(c.add(p, c.mul(n, w)), (0,lift,0)), a)
                          for w,a in profile] for p,n in points])
    if glow:
        bands(color+'Glow', [(-glow,0),(-width,.46),(width,.46),(glow,0)], 0)
    bands(color, [(-width,1),(width,1)], .001)
    if core:
        bands('Ice', [(-width*.4,1),(width*.4,1)], .002)


def arc(color, r, lo, hi, width, glow=0, core=False):
    def ray(a): return (sin(a),0,cos(a))
    ribbon(color, [(c.mul(ray(t),r),ray(t)) for t in c.sequence(lo,hi,40)],
           width, glow, core)


def outline(color):
    # Normalized to the flat sofa. The moving projection uses the tilted reach.
    # Floor details use opaque emissive lines. On PICO, transparent glow skirts
    # around them can cut holes in the translucent swept-path layer below.
    for s in (-1,1):
        for t in (-1,1):
            corner = []
            for a in c.sequence(0,pi/2,15):
                n = (s*sin(a),0,t*cos(a))
                corner.append((c.add((s*.799,0,t*.304),c.mul(n,.118)),n))
            corner.insert(0, ((s*.49,0,t*.422),(0,0,t)))
            corner.append(((s*.917,0,t*.106),(s,0,0)))
            ribbon(color,corner,.018,core=True)
        ribbon(color,[((x,0,s*.422),(0,0,s)) for x in (-.46,.46)],.008)
    save(color.lower())


def tube(points, radius, color):
    rings = []
    for i,p in enumerate(points):
        d = c.unit(c.sub(points[(i+1)%len(points)],points[i-1]))
        v = c.unit(c.cross(d, (0,1,0) if abs(d[1])<.94 else (0,0,1)))
        w = c.cross(v,d)
        rings.append([(c.add(p,c.mul(c.add(c.mul(v,cos(a)),c.mul(w,sin(a))),radius)),1)
                      for a in c.sequence(0,tau,6)])
    strip(color,rings+[rings[0]])


def trim():
    g = sofa.sofa()
    (c.OUT / 'guide_sofa.glb').write_bytes(sofa.encode(g, ghost=True))
    vertices = [v[1] for group in g.faces.values() for tri in group for v in tri]
    axes = [(min(col),max(col)) for col in zip(*vertices)]
    def model(p):
        return tuple((a-(lo+hi)/2)*dim/(hi-lo)
                     for a,(lo,hi),dim in zip(p,axes,(1.8,.85,.8)))
    for seam in g.seams:
        tube([model(p) for p in seam], .005, 'Ice')
    for y,w,d in [(14,84,35),(70,89,5.8)]:
        z = 0 if y==14 else -34
        tube([model((s*w,y,z+t*d)) for s,t in [(1,1),(1,-1),(-1,-1),(-1,1)]],
             .004,'Cyan')
    save('rim')


def arrow():
    # The arrow faces -Z, the initial direction of travel in every plan.
    for s in (-1,1):
        ribbon('Cyan',[((s*.104,0,.04), (0,0,1)), ((0,0,-.043),(0,0,1))],
               .024,core=True)
    ribbon('Cyan',[((0,0,z),(1,0,0)) for z in (.055,.195)],.012)
    save('step')
    arc('Cyan',.46,-1.22,1.0,.04,.099,True)
    # Arrowhead tangent to the end of the arc.
    a=1.0
    n=(sin(a),0,cos(a))
    p=c.mul(n,.46)
    tip=c.add(p,c.mul((cos(a),0,-sin(a)),.169))
    c.face('Cyan',[c.add(p,c.mul(n,-.094)),tip,c.add(p,c.mul(n,.094))],c.up,'1cdbff')
    for i in range(3):
        arc('Ice',.46,-1.38-.13*i,-1.31-.13*i,.012)
    save('turn')


def tilt():
    # Face the viewer along +Z. A dark keyline keeps the two tips legible
    # against light plaster, while the ice centre matches the rotation arc.
    def layer(mat, z, shaft, wing, base, tip):
        def face(points):
            c.face(mat, [(x,y,z) for x,y in points], c.front, c.paints[mat][0])
        face([(-shaft,-base), (shaft,-base), (shaft,base), (-shaft,base)])
        for s in (-1,1):
            face([(-wing,s*base), (wing,s*base), (0,s*tip)])
    layer('Ink',  0,    .033,.087,.102,.208)
    layer('Cyan', .003, .024,.068,.111,.193)
    layer('Ice',  .006, .010,.038,.122,.170)
    save('tilt')


def target():
    arc('Red',.092,0,tau,.016,.167)
    arc('Hot',.067,0,tau,.005)
    arc('Red',.025,0,tau,.024)
    for i in range(4):
        arc('Red',.133,pi*i/2-.36,pi*i/2+.36,.008)
    save('hit')
    for i in range(6):
        arc('Green',.65,tau*i/6+.035,tau*(i+1)/6-.035,.017,core=True)
    save('wave')


if __name__ == '__main__':
    for tint in ('Cyan','Red','Green'):
        outline(tint)
    arrow()
    tilt()
    target()
    trim()
