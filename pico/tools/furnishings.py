"""Build the preview rug and framed print."""
from math import cos, sin, pi
from random import Random
import rooms as mesh
from rooms import box, poly, tile, up, front

def rug():
    # A low woven rug with a bound edge. Carpet surface is 8 mm above the floor.
    box('matte', -174, -113, 174, 113, .04, .72, '816956')
    box('matte', -173.6, -112.6, 173.6, 112.6, .60, .76, 'b39d80')
    tile('matte', -173, -112, 173, 112, .77, 'ded1b7')
    for offset, color in [(2,'b09e84'), (3.3,'f0e5ce'), (9,'b19e80'), (10,'e7d9c1')]:
        tile('matte', -173+offset, -112+offset, 173-offset, 112-offset, .772+offset*.002, color)
    rng = Random(27)
    for j in range(68):
        a = -102 + j*3
        tint = rng.choice(('e4d7bc', 'e3d6bb', 'e6d9bf', 'e8dbc1'))
        poly('matte', [(-163,.8,a), (163,.8,a), (163,.8,a+3), (-163,.8,a+3)],
             up, tint, lambda p: .84 if p[0] > 0 else 1)
    # Two rows of tassels at the short ends.
    for sign in [-1, 1]:
        for i in range(-53,54):
            tile('matte', sign*173.8, i*2, sign*(177+rng.random()), i*2+1.53, .31, 'cbb898')


def print_frame():
    # Original sun and mountain study. Horizontal print, local centre at origin.
    box('matte',-102,0,102,3,-55,55,'563d2d')
    box('matte',-100,3,100,3.1,-53,53,'f8efdc')
    for sign in [-1,1]:
        box('matte',sign*100,2.8,sign*102,4.5,-55,55,'a07047')
        box('matte',-100,2.8,100,4.5,sign*54-1,sign*54+1,'98683f')
    def print_poly(points,tint,z):
        poly('matte', [(x,y,z) for x,y in points],front,tint)
    print_poly([(-92,-45),(92,-45),(92,45),(-92,45)], 'e7d5b1',3.18)
    sun = [(-30+19*cos(a*pi/32),16+19*sin(a*pi/32)) for a in range(64)]
    print_poly(sun, 'ea973b', 3.25)
    def hills(points,tint,z):
        for ((x,a),(y,b)) in zip(points, points[1:]):
            print_poly([(x,-45),(y,-45),(y,b),(x,a)],tint,z)
    hills([(-92,5),(-68,18),(-44,2),(-34,5),(-3,-6),(28,19),(44,14),(57,25),(92,5)], 'c27a57',3.33)
    hills([(-92,9),(-76,6),(-62,-1),(-41,-6),(-22,-4),(1,-11),(19,-9),(49,6),(64,10),(92,7)], '75968c',3.41)
    hills([(-92,-23),(-72,-25),(-28,-14),(0,-16),(30,-20),(60,-3),(92,2)], '356768',3.48)
    hills([(-92,-7),(-77,-10),(-53,-17),(-20,-21),(12,-31),(38,-32),(92,-23)], '143f46',3.56)
    for x,y in [(-72,23),(-64,27),(-61,20)]:
        for s in [-1,1]:
            print_poly([(x,y),(x+3*s,y+1.6),(x+s,y+1.3)],'513d32',3.62)


if __name__ == '__main__':
    for build in (rug, print_frame):
        mesh.surfaces = {}
        build()
        mesh.export(build.__name__)
