package fitpath.desktop

import fitpath.*
import java.awt.image.BufferedImage
import kotlin.random.Random

data class ViewState(
    val cam: Camera, val yaw: Double, val offset: Double, val z: Double,
    val measured: Boolean, val status: FitStatus, val projectedWidth: Double,
    val target: SofaPose? = null
)

fun Simulation.view(cam: Camera) = fit.let { ViewState(cam, yaw, offset, z, measured, it.status, it.projectedWidthCm) }

// Raise the width annotation along the jambs as the sofa enters the opening.
// The two measured points and the physical width remain fixed.
internal fun markerLift(z: Double): Double {
    val enter = Simulation.SOFA_WIDTH / 2
    return 48.0 * ((enter - z) / (enter - Simulation.BEYOND)).coerceIn(0.0, 1.0)
}

fun FitStatus.accent() = when (this) {
    FitStatus.BLOCKED -> 0xD44C37
    FitStatus.TIGHT -> 0xB76B06
    FitStatus.CLEARS -> 0x00845F
}

private fun MeshBuilder.oakFloor() {
    val wood = listOf(0xE7C9A9,0xE2C2A3,0xEBD0B1,0xE9CCAC,0xE5C5A5,0xE9CAAA)
    val rng = Random(203)
    // A narrow reveal between staggered planks.
    fun plank(x: Double, z: Double, length: Double, width: Double, color: Int, h: Double) {
        quad(V(x,h,z),V(x,h,z+width),V(x+length,h,z+width),V(x+length,h,z),color)
    }
    plank(-620.0,-420.0,1240.0,1020.0,0xBD9B7E,-.07)
    for (row in -22..28) {
        val start = -620.0+rng.nextDouble(-145.0,0.0)
        for (i in 0..9) plank(start+i*151.0,row*21.0,150.78,20.73,wood.random(rng),0.0)
    }
}

private fun MeshBuilder.interior(half: Double, plan: Boolean) {
    val lintel = 212.0
    val height = if (plan) 16.0 else 275.0
    val thickness = 15.0
    val frame = 0xC69A6F
    val paint = 0xF4F1E9
    for (sign in listOf(-1,1)) {
        val edge = half+5
        box(V(sign*(edge+500)/2,height/2,0.0), V(500-edge,height,thickness),paint)
        box(V(sign*(half+2.5),minOf(lintel,height)/2,0.0), V(5.0,minOf(lintel,height),thickness),frame)
        box(V(sign*(half+4),minOf(lintel,height)/2,8.6),V(7.8,minOf(lintel,height),2.2),0xDEB98F)
        box(V(sign*(half+7.35),minOf(lintel,height)/2,9.9),V(1.1,minOf(lintel,height),.7),0xC89A70)
        box(V(sign*(half+255),4.8,8.44),V(494.0,9.6,1.8),0xFFF9EE)
        box(V(sign*(half+255),4.8,-8.44),V(494.0,9.6,1.8),0xFFF9EE)
    }
    if (!plan) {
        box(V(0.0,(height+lintel)/2,0.0),V(half*2+10,height-lintel,thickness),paint)
        box(V(0.0,lintel+2.5,0.0),V(half*2+10,5.0,thickness),frame)
        box(V(0.0,lintel+3.9,8.6),V(half*2+15.8,7.8,2.2),0xDEB98F)
        box(V(0.0,lintel+7.35,9.9),V(half*2+15.8,1.1,.7),0xC89A70)
        // A muted sage hallway, seen through the opening.
        box(V(0.0,140.0,-284.0),V(910.0,280.0,16.0),0xC9D5C8)
        box(V(0.0,5.0,-275.1),V(910.0,10.0,1.7),0xFCF6E8)
        box(V(-312.0,138.0,170.0),V(14.0,276.0,370.0),0xEAE8DF)
        box(V(312.0,138.0,170.0),V(14.0,276.0,370.0),0xEAE8DF)
    }
}

class Room {
    private val renderer = Renderer()
    private val doorway = Simulation()
    private val halfDoor = doorway.width / 2
    private val floor = Instance(mesh { oakFloor() },surface = Surface.FLOOR)
    private val walls = Instance(mesh { interior(halfDoor,false) },surface = Surface.WALL)
    private val cutaway = Instance(mesh { interior(halfDoor,true) },surface = Surface.WALL)
    private val plant = mesh { plant() }
    private val sofa = mesh { buildSofa() }
    private val decor = listOf(
        Instance(plant, Transform(V(-162.0,0.0,43.0),18.0)),
        Instance(mesh { consoleTable() },Transform(V(182.0,0.0,29.0))),
        Instance(plant,Transform(V(-117.0,0.0,-215.0),123.0))
    )
    private val art = Instance(mesh { wallArt() },Transform(V(175.0,155.0,7.7)))
    private fun guides(v: ViewState) = mesh {
        val color = if (v.target != null) 0x2564BF else v.status.accent()
        val reach = v.target?.let {
            doorwayClearance(doorway.width,Simulation.SOFA_WIDTH,Simulation.SOFA_DEPTH,it.yaw,it.x).projectedWidthCm/2
        } ?: (v.projectedWidth/2)
        for (s in listOf(-1,1)) {
            for (i in 0..11) {
                val x = (v.target?.x ?: v.offset)+s*reach
                val z = 13.0+i*13
                if (z > (v.target?.z ?: v.z)) break
                box(V(x,.35,z),V(1.55,.32,7.5),color)
            }
            box(V(s*halfDoor,.34,0.0),V(2.2,.4,20.0),color)
        }
        box(V(0.0,.25,8.6),V(halfDoor*2,.35,1.7),color)
        // Mark the two real jamb edges, not the decorative outside trim.
        val high = if(v.cam.tilt>57.0) 16.5 else doorway.left.y + markerLift(v.z)
        for(s in listOf(-1,1)) {
            box(V(s*halfDoor,high/2,8.0),V(1.15,high,1.2),color)
        }
    }

    /** Result reuses the renderer's backing store until the next render. */
    fun draw(width: Int,height: Int,state: ViewState): BufferedImage {
        val view = Projection(width,height,state.cam)
        val placement = Transform(V(state.offset,0.0,state.z),state.yaw)
        val scene = buildList {
            add(if (state.cam.tilt > 57) cutaway else walls)
            if (state.cam.tilt <= 57) add(art)
            addAll(decor)
            add(Instance(sofa,placement,Surface.FABRIC))
            if (state.measured) add(Instance(guides(state),surface = Surface.GUIDE))
            add(floor)
        }
        val ghost = state.target?.let { Instance(sofa,Transform(V(it.x,0.0,it.z),it.yaw)) }
        return renderer.draw(view,scene,placement,ghost)
    }
}
