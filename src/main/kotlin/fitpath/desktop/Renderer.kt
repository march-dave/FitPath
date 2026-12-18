package fitpath.desktop

import java.awt.image.BufferedImage
import java.awt.image.DataBufferInt
import kotlin.math.*

/** Perspective blends to a true (undistorted) plan view at 90 degrees. */
data class Camera(val bearing: Double = 16.0, val tilt: Double = 25.0, val zoom: Double = 1.0)

class Projection @JvmOverloads constructor(
    val w: Int, val h: Int, cam: Camera, private val frame: Framing? = null
) {
    data class Framing(val aim: V, val spanX: Double, val spanY: Double, val distance: Double)
    private val az = Math.toRadians(cam.bearing)
    private val el = Math.toRadians(cam.tilt)
    private val right = V(cos(az), 0.0, -sin(az))
    private val eye = V(sin(az)*cos(el), sin(el), cos(az)*cos(el))
    private val up = eye.cross(right)
    private val plan = ((cam.tilt-32)/58).coerceIn(0.0,1.0)
    private val target = frame?.aim ?: V(0.0, 72*(1-plan), 81*(1-plan))
    // Keep room below the footprint for annotations and the instruction strip.
    private val scale = if (frame==null) min(w / (500+plan*27), h / (393+plan*257)) * cam.zoom
                        else min(w/frame.spanX, h/frame.spanY) * cam.zoom
    private val perspective = if (frame==null) (1-plan)/780 else 1/frame.distance
    private val center = if (frame==null) h*(.478-.045*plan) else h*.5
    private val midX = if (frame==null) (.5-.023*(1-plan))*w else w*.5
    fun project(p: V): V {
        val delta = p-target
        val depth = delta.dot(eye)
        val k = scale / (1-depth*perspective)
        return V(midX+delta.dot(right)*k, center-delta.dot(up)*k, depth)
    }
    fun reciprocal(projected: V) = 1.0 / (1-projected.z*perspective)

    internal fun facing(normal: V) = abs(normal.dot(eye)).coerceAtMost(1.0)

}

private val light = V(-.78,1.0,.48).unit()

/**
 * A small software Z-buffer. The same triangle coverage code builds the sun's
 * depth map and the camera view. Interpolation uses reciprocal eye distance.
 * There is no dependency on an XR runtime, a GPU driver or an online asset.
 */
class Renderer {
    private val shadowSide = 1080
    private val shadow = FloatArray(shadowSide*shadowSide)
    private var buffer = BufferedImage(1,1,BufferedImage.TYPE_INT_RGB)
    private var depth = FloatArray(1)
    private var pixels = IntArray(1)
    private lateinit var projection: Projection
    private lateinit var sofa: Transform
    private var w = 1
    private var h = 1
    private var contact: Contact? = null
    private var shadowOffset = 520.0
    data class Contact(val halfLength: Double, val halfDepth: Double, val along: Double, val strength: Double)

    @JvmOverloads
    fun draw(view: Projection, objects: List<Instance>, couch: Transform, ghost: Instance? = null,
             floorContact: Contact? = null): BufferedImage {
        contact = floorContact
        shadowOffset = if (contact == null) 520.0 else 365.0
        projection = view
        sofa = couch
        w = view.w
        h = view.h
        if (buffer.width != w || buffer.height != h) {
            buffer = BufferedImage(w,h,BufferedImage.TYPE_INT_RGB)
            pixels = (buffer.raster.dataBuffer as DataBufferInt).data
            depth = FloatArray(w*h)
        }
        shadow.fill(-1000f)
        depth.fill(Float.NEGATIVE_INFINITY)
        pixels.fill(0xEEEDE8)
        for ((mesh,model,surface) in objects) {
            if (surface == Surface.GUIDE || surface == Surface.FLOOR) continue
            for (f in mesh) {
                val a = sun(model.world(f.a))
                val b = sun(model.world(f.b))
                val c = sun(model.world(f.c))
                cover(a,b,c,shadowSide,shadowSide) { i,u,v ->
                    val y = (a.z+(b.z-a.z)*u+(c.z-a.z)*v).toFloat()
                    if (y > shadow[i]) shadow[i] = y
                }
            }
        }
        for ((mesh,model,surface) in objects) {
            for (f in mesh) shade(f,model,surface)
        }
        if (ghost != null) drawGhost(ghost)
        return buffer
    }

    private var tone = ByteArray(0)
    private var rim = ByteArray(0)

    // The real scene is finished, so its Z buffer can now hold just the guide.
    // Blend once per visible sample, even where many cushions overlap.
    private fun drawGhost(ghost: Instance) {
        if (ghost.mesh.isEmpty()) return
        if (tone.size < w*h) {
            tone = ByteArray(w*h)
            rim = ByteArray(w*h)
        } else rim.fill(0,0,w*h)
        depth.fill(Float.NEGATIVE_INFINITY)
        val model = ghost.model
        fun glow(normal: V): Double {
            val n = model.turn(normal)
            val edge = 1.0 - projection.facing(n)
            return 22 + 105*max(0.0,n.dot(light)) + 23*n.y + 213*edge*edge*edge
        }
        var left = w
        var top = h
        var right = -1
        var bottom = -1
        for (f in ghost.mesh) {
            val a = projection.project(model.world(f.a))
            val b = projection.project(model.world(f.b))
            val c = projection.project(model.world(f.c))
            left = min(left,minOf(a.x,b.x,c.x).toInt())
            right = max(right,maxOf(a.x,b.x,c.x).toInt())
            top = min(top,minOf(a.y,b.y,c.y).toInt())
            bottom = max(bottom,maxOf(a.y,b.y,c.y).toInt())
            val ka = projection.reciprocal(a)
            val kb = projection.reciprocal(b)
            val kc = projection.reciprocal(c)
            val la = glow(f.na)
            val lb = glow(f.nb)
            val lc = glow(f.nc)
            cover(a,b,c,w,h) { index,u,v ->
                val i = (1-u-v)*ka
                val j = u*kb
                val k = v*kc
                val inv = 1.0/(i+j+k)
                val d = ((a.z*i+b.z*j+c.z*k)*inv).toFloat()
                if (d > depth[index]) {
                    depth[index] = d
                    tone[index] = ((la*i+lb*j+lc*k)*inv).toInt().coerceIn(0,255).toByte()
                }
            }
        }

        // Widen the silhouette and the near side of actual depth breaks,
        // never the mesh's triangle edges. A dark outer stroke stays visible
        // on the pale floor, and an icy inner stroke reads over upholstery.
        val scale = min(w/900.0,h/730.0).coerceIn(.7,2.6)
        val radius = ceil(3.3*scale).toInt()
        val x0 = max(0,left-radius)
        val x1 = min(w-1,right+radius)
        val y0 = max(0,top-radius)
        val y1 = min(h-1,bottom+radius)
        for (y in y0..y1) for (x in x0..x1) {
            val i = y*w+x
            val z = depth[i]
            if (!z.isFinite()) continue
            var other = z
            if (x>0) other = min(other,depth[i-1])
            if (x<w-1) other = min(other,depth[i+1])
            if (y>0) other = min(other,depth[i-w])
            if (y<h-1) other = min(other,depth[i+w])
            val outer = !other.isFinite()
            if (!outer && z-other < 5.5/scale) continue
            val r = if (outer) radius else ceil(scale).toInt()
            for (v in max(y0,y-r)..min(y1,y+r)) for (u in max(x0,x-r)..min(x1,x+r)) {
                val pos = v*w+u
                val dist = sqrt(((u-x)*(u-x)+(v-y)*(v-y)).toDouble())
                val opacity = when {
                    !depth[pos].isFinite() -> if (outer) 208*(2.1*scale+.9-dist) else 0.0
                    outer -> 250*(1.6*scale+.15-dist)
                    else -> 148*(1.0*scale+.25-dist)
                }
                val a = opacity.toInt().coerceAtMost(if (outer) 244 else 145)
                if (a > (rim[pos].toInt() and 255)) rim[pos] = a.toByte()
            }
        }
        for (y in y0..y1) for (x in x0..x1) {
            val i = y*w+x
            val line = rim[i].toInt() and 255
            if (depth[i].isFinite()) {
                val t = tone[i].toInt() and 255
                val tint = if (t<160) mix(0x034AD5,0x14D8FF,t*8/5)
                           else mix(0x14D8FF,0xDAFFFF,(t-160)*8/3)
                val glass = mix(pixels[i],tint,122+t/7)
                pixels[i] = mix(glass,0xDCFFFF,line)
            } else if (line>0) pixels[i] = mix(pixels[i],0x075CBD,line)
        }
    }

    private fun mix(a: Int,b: Int,weight: Int): Int {
        val rb = (a and 0xFF00FF)*(256-weight) + (b and 0xFF00FF)*weight
        val g = (a and 0x00FF00)*(256-weight) + (b and 0x00FF00)*weight
        return ((rb ushr 8) and 0xFF00FF) or ((g ushr 8) and 0x00FF00)
    }

    private fun sun(p: V) = V((p.x+.78*p.y+415), (p.z-.48*p.y+shadowOffset), p.y)

    // Pixel-centre samples. Barycentric weights u and v belong to b and c.
    private inline fun cover(a: V,b: V,c: V,cols: Int,rows: Int,fill: (Int,Double,Double)->Unit) {
        val x0 = max(0,ceil(minOf(a.x,b.x,c.x)-.5).toInt())
        val x1 = min(cols-1,floor(maxOf(a.x,b.x,c.x)-.5).toInt())
        if (x1<x0) return
        val y0 = max(0,ceil(minOf(a.y,b.y,c.y)-.5).toInt())
        val y1 = min(rows-1,floor(maxOf(a.y,b.y,c.y)-.5).toInt())
        if (y1<y0) return
        val det = (b.x-a.x)*(c.y-a.y)-(c.x-a.x)*(b.y-a.y)
        if (abs(det)<1e-8) return
        val ux = (c.y-a.y)/det
        val uy = (a.x-c.x)/det
        val vx = (a.y-b.y)/det
        val vy = (b.x-a.x)/det
        // Clip long scanlines against the three barycentric half-planes.
        // This skips empty spans on the thin grid, trim and floor triangles.
        val wide = x1-x0 > 64
        val wx = -ux-vx
        for (y in y0..y1) {
            var u = (x0+.5-a.x)*ux + (y+.5-a.y)*uy
            var v = (x0+.5-a.x)*vx + (y+.5-a.y)*vy
            var begin=x0
            var end=x1
            if (wide) {
                val tolerance=1e-7
                var lo=0.0
                var hi=(x1-x0).toDouble()
                if (ux>0) lo=max(lo,(-tolerance-u)/ux) else if (ux<0) hi=min(hi,(-tolerance-u)/ux)
                if (vx>0) lo=max(lo,(-tolerance-v)/vx) else if (vx<0) hi=min(hi,(-tolerance-v)/vx)
                if (wx>0) lo=max(lo,(u+v-1-tolerance)/wx) else if (wx<0) hi=min(hi,(u+v-1-tolerance)/wx)
                if (lo>hi+1e-6) continue
                val skip=lo.toInt()
                u+=ux*skip
                v+=vx*skip
                begin+=skip
                end=min(x1,x0+hi.toInt()+1)
            }
            var entered = false
            for (x in begin..end) {
                if (u >= -1e-7 && v >= -1e-7 && u+v <= 1.0000001) {
                    fill(y*cols+x,u,v)
                    entered = true
                } else if (entered) break
                u+=ux
                v+=vx
            }
        }
    }

    private fun diffuse(n: V) = .75 + .105*n.y + .108*n.z + .235*max(0.0,n.dot(light))

    private fun shade(f: Face, model: Transform, surface: Surface) {
        val p = model.world(f.a)
        val q = model.world(f.b)
        val r = model.world(f.c)
        val a = projection.project(p)
        val b = projection.project(q)
        val c = projection.project(r)
        val ka = projection.reciprocal(a)
        val kb = projection.reciprocal(b)
        val kc = projection.reciprocal(c)
        val la = diffuse(model.turn(f.na))
        val lb = diffuse(model.turn(f.nb))
        val lc = diffuse(model.turn(f.nc))
        cover(a,b,c,w,h) { index, u,v ->
            val i = (1-u-v)*ka
            val j = u*kb
            val k = v*kc
            val inv = 1.0/(i+j+k)
            val dist = ((a.z*i+b.z*j+c.z*k)*inv).toFloat()
            if (depth[index]<dist) {
                depth[index] = dist
                val x = (p.x*i+q.x*j+r.x*k)*inv
                val y = (p.y*i+q.y*j+r.y*k)*inv
                val z = (p.z*i+q.z*j+r.z*k)*inv
                val l = (la*i+lb*j+lc*k)*inv
                pixels[index] = material(f.color,surface,x,y,z,l,index)
            }
        }
    }

    private fun shadowAt(x:Double,y:Double,z:Double): Double {
        val sx = (x+.78*y+415).toInt()
        val sy = (z-.48*y+shadowOffset).toInt()
        if (sx<2 || sy<2 || sx>=shadowSide-2 || sy>=shadowSide-2) return 0.0
        val mid = sy*shadowSide+sx
        val cutoff = y+3.8
        var count = 0
        for (j in -1..1) {
            val i = mid + j*shadowSide
            if (shadow[i-1] > cutoff) count++
            if (shadow[i] > cutoff) count++
            if (shadow[i+1] > cutoff) count++
        }
        return count / 9.0
    }

    private fun material(rgb:Int, surface:Surface, x:Double, y:Double, z:Double, lit:Double, index:Int): Int {
        if (surface==Surface.GUIDE) return rgb
        val occluded = shadowAt(x,y,z)
        var luminosity = lit * (1-.155*occluded)
        val noise = (((index*1103515245) ushr 24)-128)*.00011
        when (surface) {
            Surface.FLOOR -> {
                // Broad, soft contact shadow under the couch, including its overhang.
                val dx = x-sofa.origin.x
                val dz = z-sofa.origin.z
                val foot = contact
                val u = max(0.0,abs(sofa.c*dx-sofa.s*dz-(foot?.along ?: 0.0))-(foot?.halfLength ?: 73.0))
                val v = max(0.0,abs(sofa.s*dx+sofa.c*dz)-(foot?.halfDepth ?: 25.0))
                val shadow = 1 / (1 + (u*u+v*v)/303)
                if (foot==null) {
                    val seam = max(abs(z)-7.5,45-abs(x)).coerceAtLeast(0.0)
                    luminosity *= (1-.52*shadow) * (1-.2/(1+.14*seam))
                } else luminosity *= 1-foot.strength*shadow
                val grain = sin(.18*x+z*5.4+1.7*sin(z*.39+x*.12))
                luminosity += noise+.009*grain
                if (foot==null && z < -8) luminosity *= .958
            }
            Surface.FABRIC -> luminosity += 2.8*noise
            Surface.WALL -> {
                luminosity *= .91+.09*min(1.0,y/160)
                luminosity += .35*noise
            }
            else -> {}
        }
        val red = ((rgb shr 16 and 255)*luminosity*(1.012-.028*occluded)).toInt().coerceIn(0,255)
        val green = ((rgb shr 8 and 255)*luminosity).toInt().coerceIn(0,255)
        val blue = ((rgb and 255)*luminosity*(.987+.034*occluded)).toInt().coerceIn(0,255)
        return (red shl 16) or (green shl 8) or blue
    }
}

data class Instance(val mesh: Mesh,val model: Transform = Transform(),val surface: Surface = Surface.MATTE)
