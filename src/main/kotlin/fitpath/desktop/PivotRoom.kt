package fitpath.desktop

import fitpath.Place
import fitpath.PivotPose
import fitpath.PivotSpec
import java.awt.image.BufferedImage
import kotlin.math.*
import kotlin.random.Random

/** A cutaway of the actual clearances. All wall thickness lies outside the passage. */
class PivotRoom(private val freeSpace:Boolean=false) {
    private val renderer = Renderer()
    private val couch = mesh { buildSofa() }
    private val plant = mesh { plant() }
    private val art = mesh { wallArt() }
    private val cabinet = mesh { consoleTable() }
    private val bounds = Bounds(couch)
    private var key: Pair<PivotSpec,Boolean>? = null
    private var room = emptyList<Instance>()

    fun projection(width:Int,height:Int,spec:PivotSpec,pose:PivotPose,plan:Boolean): Projection {
        val corner = spec.place == Place.CORNER
        if (freeSpace) {
            // Stable orthographic projection, so neither the couch nor the
            // user's pointer can drag the camera along with them.
            val cam=if(plan) Camera(0.0,90.0) else Camera(27.0,48.0)
            val center=if (corner) V(12.0,38.0,219.0) else V(0.0,45.0,(330.0-spec.cabinDepth)/2)
            val span=when {
                plan && corner -> 950.0
                plan -> 735.0
                corner -> 820.0
                else -> max(620.0,465.0+spec.cabinDepth)
            }
            return Projection(width,height,cam,Projection.Framing(center,if(corner) 970.0 else 740.0,span,Double.POSITIVE_INFINITY))
        }
        if (plan) {
            val far = if (corner) spec.exitHall else spec.cabinDepth
            // Keep the door, sofa and ends of both halls between the toolbar and ruler controls.
            val near = if (corner) 610.0 else 310.0
            val focus = V(if (corner) 58.0 else 0.0,0.0,(near-far)/2)
            return Projection(width,height,Camera(0.0,90.0),
                Projection.Framing(focus,if (corner) 875.0 else 670.0,(near+far)*1.50,Double.POSITIVE_INFINITY))
        }
        fun smooth(t: Double): Double {
            val v = t.coerceIn(0.0,1.0)
            return v*v*(3-2*v)
        }
        // Lead the motion, then ease across the bend. Never derive camera scale
        // from a per-frame bounding box: rotating the sofa must not change zoom.
        val bend = smooth((326-pose.z)/326)
        val exit = smooth(pose.x/205)
        val upright = smooth(pose.tilt / 90.0)
        val aim = if (corner) {
            val lead = (110-20*upright)*bend-(24-12*upright)*exit
            V(pose.x + 59*bend-103*exit,34.0+32*upright,pose.z-76+lead)
        } else {
            val retreat = 40*smooth((pose.z-85)/80)
            V(0.0,32.0+36*upright,pose.z*.48-spec.cabinDepth*.15+retreat)
        }
        val cam = if (corner) Camera(27.0-8*bend,44.0+9*bend) else Camera(26.0,45.0)
        val span = if (corner) 575-126*bend else max(466.0,spec.cabinDepth*.65+334.0)
        return Projection(width,height,cam,Projection.Framing(aim,span*1.15,span,1310.0))
    }

    fun draw(width:Int,height:Int,spec:PivotSpec,pose:PivotPose,ghost:PivotPose?,
             plan:Boolean,blocked:Boolean): BufferedImage {
        val next = spec to plan
        if (next!=key) {
            room = architecture(spec,plan)
            key = next
        }
        val placement = Placement(spec,pose,bounds)
        val scene = buildList {
            add(Instance(couch,placement,Surface.FABRIC))
            if (blocked) add(Instance(mesh { warning(spec,pose,plan) },surface=Surface.GUIDE))
            addAll(room)
        }
        val hologram = ghost?.let { Instance(couch,Placement(spec,it,bounds)) }
        return renderer.draw(projection(width,height,spec,pose,plan),scene,placement,hologram,placement.foot)
    }

    /** Normalize the upholstered mesh including cushions, feet and piping. */
    private class Bounds(m: Mesh) {
        private val points = m.flatMap { listOf(it.a,it.b,it.c) }
        private val low = V(points.minOf { it.x },points.minOf { it.y },points.minOf { it.z })
        private val high = V(points.maxOf { it.x },points.maxOf { it.y },points.maxOf { it.z })
        val center = (low+high)*.5
        val size = high-low
    }

    private class Placement(s: PivotSpec,p: PivotPose,b: Bounds):
        Transform(V(p.x,0.0,p.z),90-p.turn) {
        private val ca = cos(Math.toRadians(p.tilt))
        private val sa = sin(Math.toRadians(p.tilt))
        private val center = b.center
        private val kx = s.length/b.size.x
        private val ky = s.height/b.size.y
        private val kz = s.depth/b.size.z
        private val rise = (s.length*abs(sa)+s.height*abs(ca))*.5
        private val bottom = (s.height*sa-s.length*ca)*.5
        private val reach = (.42*min(s.length*ca,18/max(.001,sa))+.36*min(s.height*sa,18/max(.001,ca)))
        val foot = Renderer.Contact(max(7.0,reach),s.depth*.34,
            bottom+(reach*if(sa<ca) 1.0 else -1.0),.48)
        override fun world(p: V): V {
            val x = (p.x-center.x)*kx
            val y = (p.y-center.y)*ky
            val z = (p.z-center.z)*kz
            val u = x*ca-y*sa
            return V(origin.x+c*u+this.s*z,rise+x*sa+y*ca,origin.z-this.s*u+c*z)
        }
        // Inverse-transpose of the non-uniform scale, then lift and yaw.
        override fun turn(p: V): V {
            val x = p.x/kx
            val y = p.y/ky
            return super.turn(V(x*ca-y*sa,x*sa+y*ca,p.z/kz)).unit()
        }
    }

    private fun architecture(s: PivotSpec,plan:Boolean): List<Instance> = buildList {
        val hall = s.hall
        val exit = s.exitHall
        val corner = s.place==Place.CORNER
        val mid = if(corner) -hall/2 else 0.0
        val doorZ = if(corner) 310.0 else 5.0
        val edge = if(corner) 315.0 else 10.0
        val far = if(corner) 642.0 else 341.0
        val half = min(s.door,if(corner) hall else s.cabinWidth)/2
        val wide = if (corner) 270.0 else 250.0
        val jamb = if(plan) 13.0 else 74.0
        val back = if(plan) 12.0 else 116.0
        val low = if(plan) 12.0 else 29.0
        val paint = 0xF6F4ED
        val metal = 0xA4B3BB
        val cap = 0xFCF9EF

        if (!plan) {
            if (!freeSpace) {
                add(Instance(plant,Transform(V(mid-171,0.0,edge+74),-15.0)))
                add(Instance(cabinet,Transform(V(mid+164,0.0,edge+19))))
            }
            add(Instance(art,Transform(V(mid+164,109.0,edge))))
            if (corner) add(Instance(art,Transform(V(150.0,65.0,-exit))))
        }
        add(Instance(mesh {
            // Split the cross wall around the measured opening. Make the return
            // on the camera side shallow enough to preserve the sight line.
            for (dir in listOf(-1.0,1.0)) {
                val x = mid+dir*half
                val end = mid+dir*wide
                val soffit = if (plan) 12.0 else 158.0
                val border = if(corner) 0xC78B58 else 0x57707C
                val thickness = min(6.0,wide-half)
                val inner = x+dir*thickness
                val fill = if(corner) paint else 0xD7DEDC
                val panel = mid+dir*96
                wall(inner,doorZ-5,panel,edge,jamb,fill,cap)
                wall(panel,doorZ-5,end,edge,soffit,fill,cap)
                wall(x,doorZ-5,inner,edge,jamb+2,border,if(corner) 0xF5C382 else 0xB9D5DE)
                slab(x,edge,inner+dir*3,edge+1.7,0.0,jamb+1,border)
                slab(x,edge+1.7,x+dir*1.45,edge+1.95,0.0,jamb,if(corner) 0xF4D490 else 0xE4FFFF)
                if(!corner) {
                    // Folded steel door panels and inset call button.
                    for(i in 0..2) {
                        val cursor = inner+dir*(i*10.0+1)
                        slab(cursor,edge,cursor+dir*9.7,edge+1,0.0,jamb,if(i%2==0) metal else 0xC3CED2)
                    }
                    if(dir>0 && !plan) {
                        slab(mid+103,edge,mid+113,edge+1.1,78.0,105.0,0x294752)
                        cylinder(V(mid+108,91.0,edge+1),V(mid+108,91.0,edge+1.6),2.8,2.8,0x6FF7E5)
                    }
                }
            }
            if(corner) {
                // A white capped outer wall and a low continuous cut at the inner elbow.
                wall(-hall-11,-exit-11,421.0,-exit,back,0xCEDDD4,cap)
                wall(-hall-11,-exit,-hall,305.0,back,paint,cap)
                wall(0.0,0.0,421.0,11.0,low,paint,cap)
                wall(0.0,11.0,11.0,305.0,low,paint,cap)
                slab(-hall,-exit,420.0,-exit+1.1,0.0,8.0,0xFFFDF4)
                slab(-hall,-exit,-hall+1.1,305.0,0.0,8.0,0xFFFDF4)
                slab(0.0,0.0,11.0,11.0,.0,low+1.0,0xCD9359)
                for (i in 0..10) {
                    val x = 250.0+i*5
                    slab(x,-exit,x+3.3,-exit+1,8.0,back-4,0xBB8A60)
                }
            } else {
                val a = s.cabinWidth/2
                val z = -s.cabinDepth
                wall(-a-10,z-10,a+10,z,back,metal,0xF3F8F9)
                val n = ceil(s.cabinWidth/42).toInt()
                for (i in 0 until n) {
                    val x = -a+i*s.cabinWidth/n
                    slab(x+.6,z,x+s.cabinWidth/n-.6,z+.55,4.0,back-5,if(i%2==0) 0xD7E4E2 else 0xC8DADC)
                }
                wall(-a-10,z,-a,0.0,back,0xAFBFC8,0xF5F8F8)
                wall(a,z,a+10,0.0,low,metal,0xF5F8F8)
                if(!plan) {
                    slab(-a,z,-a+1.2,0.0,95.0,99.0,0xF1FFF9)
                    slab(-a,z+.6,a,z+2,95.0,99.0,0xF1FFF9)
                    cylinder(V(-a+5,70.0,z+4),V(a-5,70.0,z+4),1.8,1.8,0x617982)
                    cylinder(V(-a+4,70.0,z+5),V(-a+4,70.0,-6.0),1.8,1.8,0x617982)
                }
                for (i in 0..2) slab(-half,1+i*3.0,half,2.4+i*3.0,.1,.45,0x7C929C)
                // Pale terrazzo cabin with a darker perimeter band.
                slab(-a,z,a,0.0,-10.0,0.0,0x607482)
                slab(-a+4,z+4,a-4,-4.0,.0,.15,0xDAE2DE)
            }
        },surface=Surface.WALL))
        add(Instance(mesh {
            oak(mid-wide,edge,mid+wide,far)
            if(corner) {
                oak(-hall,-exit,421.0,0.0)
                oak(-hall,0.0,0.0,305.0)
            }
            oak(mid-half,edge-10,mid+half,edge)
        },surface=Surface.FLOOR))
        add(Instance(mesh {
            // A slate plinth reads as unoccupied drawing space around the model.
            slab(-840.0,-840.0,880.0,1000.0,-18.0,-15.0,0xC3D4D4)
            for(i in -14..16) {
                val v = i*60.0
                slab(v,-840.0,v+.4,1000.0,-15.0,-14.92,0xB8CACA)
                slab(-840.0,v,880.0,v+.4,-15.0,-14.91,0xB8CACA)
            }
        }))
    }

    private fun MeshBuilder.slab(x0:Double,z0:Double,x1:Double,z1:Double,
                                 lo:Double,hi:Double,color:Int) {
        box(V((x0+x1)/2,(lo+hi)/2,(z0+z1)/2),V(abs(x1-x0),hi-lo,abs(z1-z0)),color)
    }

    private fun MeshBuilder.wall(x0:Double,z0:Double,x1:Double,z1:Double,
                                 high:Double,color:Int,cap:Int) {
        slab(x0,z0,x1,z1,-15.0,high-3,color)
        slab(x0,z0,x1,z1,high-3,high-2.3,0xAD967E)
        slab(x0-.35,z0-.35,x1+.35,z1+.35,high-2.3,high,cap)
    }

    private fun MeshBuilder.oak(x0:Double,z0:Double,x1:Double,z1:Double) {
        val tones = intArrayOf(0xEBC9A6,0xE8C69F,0xEFCEAE,0xE8C7AB,0xE2BD9E,0xEBCBAA)
        val rand = Random(45)
        slab(x0,z0,x1,z1,-15.0,-.3,0xAC8163)
        var z = z0
        while(z < z1) {
            var x = x0-rand.nextDouble(0.0,123.0)
            val last = min(z1,z+19)
            while (x < x1) {
                val a = max(x0,x)
                val b = min(x1,x+132-.29)
                if (b>a && last-z>.2) quad(V(a,.0,z),V(a,.0,last-.2),V(b,.0,last-.2),V(b,.0,z),tones.random(rand))
                x += 132
            }
            z = last
        }
    }

    private fun MeshBuilder.warning(s: PivotSpec,p: PivotPose,plan: Boolean) {
        val red = 0xFB473D
        val corner = s.place==Place.CORNER
        val tilt = Math.toRadians(p.tilt)
        val height = s.height*cos(tilt)+s.length*sin(tilt)
        val halfLength = (s.length*cos(tilt)+s.height*sin(tilt))/2
        val mid = if(corner) -s.hall/2 else .0
        val half = min(s.door,if(corner) s.hall else s.cabinWidth)/2
        val z = if(corner) 310.0 else 5.0
        if (height >= 259.999) {
            // Only the contact slice of the otherwise removed ceiling.
            val tip = p.z-(s.length*cos(tilt)-s.height*sin(tilt))/2
            slab(mid-s.depth/2-9,tip-2,mid+s.depth/2+9,tip+2,258.0,261.0,red)
        } else if (height >= 209.999) {
            slab(mid-half-4,z+3,mid+half+4,z+6,208.0,212.0,red)
        } else if(corner && p.z<174.0) {
            slab(-.9,-.9,12.0,12.0,.0,32.0,red)
            slab(-1.2,.0,1.8,34.0,.0,2.0,red)
            slab(.0,-1.2,34.0,1.8,.0,2.0,red)
        } else if (!corner && p.z-halfLength <= -s.cabinDepth+.01) {
            val a = min(s.cabinWidth/2,s.depth/2+8)
            val line = if(plan) 14.0 else min(104.0,height+5)
            slab(-a,-s.cabinDepth,a,3.5-s.cabinDepth,line-4,line,red)
            for (x in listOf(-a,a))
                slab(x-1.6,-s.cabinDepth,x+1.6,3.5-s.cabinDepth,0.0,line,red)
        } else {
            for (d in listOf(-1.0,1.0)) {
                val x = mid+d*half
                slab(x-d*.7,z-5.1,x+d*3,z+7,.0,77.0,red)
            }
        }
    }
}
