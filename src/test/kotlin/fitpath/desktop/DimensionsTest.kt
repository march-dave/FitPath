package fitpath.desktop

import fitpath.Simulation
import java.awt.Rectangle
import kotlin.math.*
import org.junit.Assert.*
import org.junit.Test

class DimensionsTest {
    @Test fun planDimensionsFollowSofaAxesAndKeepPhysicalSizes() {
        val p = Projection(860,740, Camera(0.0,90.0))
        val sim = Simulation()
        val origin = p.project(ZERO)
        val pixelsPerCm = p.project(V(1.0,0.0,0.0)).x - origin.x
        for (angle in listOf(0.0,45.0,87.0,90.0)) {
            sim.setPose(angle,12.0)
            val (width,depth) = sofaDimensions(sim,p,emptyList())
            assertEquals(180.0,width.sizeCm,0.0)
            assertEquals(80.0,depth.sizeCm,0.0)
            val radians = Math.toRadians(angle)
            val w = width.b-width.a
            val d = depth.b-depth.a
            assertEquals(cos(radians)*180*pixelsPerCm,w.x,1e-6)
            assertEquals(-sin(radians)*180*pixelsPerCm,w.y,1e-6)
            assertEquals(sin(radians)*80*pixelsPerCm,d.x,1e-6)
            assertEquals(cos(radians)*80*pixelsPerCm,d.y,1e-6)
        }
    }

    @Test fun labelsAreVisibleAndSeparateAtSmallAndStandardWindowSizes() {
        val sim = Simulation()
        sim.pick(true)
        sim.pick(false)
        for ((w,h) in listOf(646 to 600,893 to 732)) {
            val view = Rectangle(0,0,w,h)
            for (cam in listOf(Camera(),Camera(0.0,90.0))) {
                val p = Projection(w,h,cam)
                val left = sim.marker(p,true)
                val right = sim.marker(p,false)
                val door = Rectangle(left.x.roundToInt(),left.y.roundToInt(),1,1)
                door.add(right.x.roundToInt(),right.y.roundToInt())
                door.grow(26,26)
                val reserved = listOf(door,Rectangle(w/2-206,h-74,412,56),
                    Rectangle(15,15,190,54),Rectangle(w-69,h-117,54,100))
                for (yaw in 0..90) for (shift in listOf(-30.0,0.0,30.0)) {
                    sim.setPose(yaw.toDouble(),shift)
                    val dims = sofaDimensions(sim,p,reserved)
                    val context = "camera=$cam window=$w angle=$yaw shift=$shift"
                    assertFalse(context,dims[0].caption.intersects(dims[1].caption))
                    for (line in dims) {
                        assertTrue(context,view.contains(line.caption))
                        assertFalse(context,reserved.any { it.intersects(line.caption) })
                    }
                }
            }
        }
    }
}
