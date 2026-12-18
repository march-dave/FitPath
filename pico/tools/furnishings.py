"""Build the studio props and the Room floor placement controls."""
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


def floor_area():
    # A one metre outline. Only the border stretches to fit the selected area.
    for s in (-1, 1):
        def edge(a, b, start, end, h, tint):
            tile('matte', start, s*a, end, s*b, h, tint)
            tile('matte', s*a, start, s*b, end, h, tint)
        edge(48.6, 50, -50, 50, .13, '103b45')
        edge(49, 49.7, -49.5, 49.5, .20, '96ffe0')
        for k in (-1, 1):
            edge(47.3, 50, k*39, k*50, .24, '123541')
            edge(47.8, 49.6, k*39.5, k*49.6, .27, '78ffdc')
        for i in range(-3, 4):
            edge(47.4, 49, i*10-.26, i*10+.26, .22, '99fadb')


def sofa_outline():
    # One metre square, scaled by the actual sofa length and depth at runtime.
    # White dashes indicate the outer envelope. Dots indicate the four feet.
    for s in (-1, 1):
        for i in range(-10, 10):
            a = i * 5
            tile('matte', a, s*48.1, a+3.2, s*50, .35, 'fff6df')
        for i in range(-5, 5):
            a = i * 10
            tile('matte', s*49, a, s*50, a+6.4, .35, 'fff6df')
        for t in (-1, 1):
            for r, h, tint in [(2.1, .35, '163844'), (1.4, .4, 'fff6df')]:
                poly('matte', [(s*80/1.8+r*cos(i*pi/12), h, t*40+2*r*sin(i*pi/12))
                      for i in range(24)], up, tint)


def floor_grip():
    # Four arrows and a centre dot, sized independently of the room outline.
    def disc(r, h, tint):
        poly('matte', [(r*cos(i*pi/32), h, r*sin(i*pi/32)) for i in range(64)], up, tint)
    disc(21, .12, '163844')
    disc(20, .16, '71efcd')
    disc(18.8, .21, '163844')
    disc(3.3, .25, '8affdc')
    for i in range(4):
        a = i*pi/2
        def symbol(points):
            poly('matte', [(u*cos(a)-v*sin(a), .26, v*cos(a)+u*sin(a))
                 for u,v in points], up, 'afffec')
        symbol([(6,-1.4), (11,-1.4), (11,1.4), (6,1.4)])
        symbol([(11,-4.6), (16.2,0), (11,4.6)])


if __name__ == '__main__':
    for build in (rug, print_frame, floor_area, floor_grip, sofa_outline):
        mesh.surfaces = {}
        build()
        mesh.export(build.__name__)
