package fitpath.desktop

import kotlin.math.*

/** Right-handed, Y-up world in centimetres. The eye starts on the +Z side. */
data class V(val x: Double, val y: Double, val z: Double) {
    operator fun plus(b: V) = V(x+b.x, y+b.y, z+b.z)
    operator fun minus(b: V) = V(x-b.x, y-b.y, z-b.z)
    operator fun times(s: Double) = V(x*s, y*s, z*s)
    fun dot(b: V) = x*b.x+y*b.y+z*b.z
    fun cross(b: V) = V(y*b.z-z*b.y, z*b.x-x*b.z, x*b.y-y*b.x)
    fun unit() = this * (1.0 / sqrt(dot(this)).coerceAtLeast(1e-12))
}

val UP = V(0.0,1.0,0.0)
val ZERO = V(0.0,0.0,0.0)

open class Transform(val origin: V = ZERO, degrees: Double = 0.0) {
    val c = cos(Math.toRadians(degrees))
    val s = sin(Math.toRadians(degrees))
    open fun turn(p: V) = V(c*p.x+s*p.z, p.y, -s*p.x+c*p.z)
    open fun world(p: V) = turn(p)+origin
}

enum class Surface { MATTE, FLOOR, FABRIC, GUIDE, WALL }
data class Face(val a: V, val b: V, val c: V, val color: Int, val na: V, val nb: V, val nc: V)
typealias Mesh = List<Face>
fun mesh(create: MeshBuilder.() -> Unit) = MeshBuilder().apply(create).faces.toList()

class MeshBuilder {
    val faces = ArrayList<Face>()
    fun tri(a: V,b: V,c: V,rgb: Int,na: V,nb: V,nc: V) {
        faces.add(Face(a,b,c,rgb,na,nb,nc))
    }
    fun tri(a: V,b: V,c: V,rgb: Int) {
        val n = (b-a).cross(c-a).unit()
        tri(a,b,c,rgb,n,n,n)
    }
    fun quad(a: V,b: V,c: V,d: V,rgb: Int) {
        tri(a,b,c,rgb)
        tri(c,d,a,rgb)
    }
    fun box(center: V, size: V, rgb: Int) {
        val half = size * .5
        val a = center-half
        val b = center+half
        val x = V(b.x,a.y,a.z)
        val y = V(a.x,b.y,a.z)
        val z = V(a.x,a.y,b.z)
        val xy = V(b.x,b.y,a.z)
        val xz = V(b.x,a.y,b.z)
        val yz = V(a.x,b.y,b.z)
        quad(z,xz,b,yz,rgb)
        quad(x,a,y,xy,rgb)
        quad(x,xz,z,a,rgb)
        quad(y,yz,b,xy,rgb)
        quad(xz,x,xy,b,rgb)
        quad(a,z,yz,y,rgb)
    }
    fun cylinder(bottom: V,top: V,rBottom: Double,rTop: Double,rgb:Int,sides: Int = 16) {
        val axis = (top-bottom).unit()
        val u = axis.cross(if (abs(axis.y) < .9) UP else V(1.0,0.0,0.0)).unit()
        val v = axis.cross(u)
        fun radial(i: Int) = u*cos(i*2*PI/sides) + v*sin(i*2*PI/sides)
        val slope = axis*((rBottom-rTop)/sqrt((top-bottom).dot(top-bottom)).coerceAtLeast(.0001))
        var p = u
        for(i in 1..sides) {
            val q = radial(i)
            val a = bottom + p*rBottom
            val b = bottom + q*rBottom
            val c = top + q*rTop
            val d = top + p*rTop
            val n = (p+slope).unit()
            val m = (q+slope).unit()
            tri(a,b,c,rgb,n,m,m)
            tri(a,c,d,rgb,n,m,n)
            tri(top,d,c,rgb)
            tri(bottom,b,a,rgb)
            p=q
        }
    }
}
