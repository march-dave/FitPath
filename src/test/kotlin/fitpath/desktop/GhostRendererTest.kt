package fitpath.desktop

import org.junit.Assert.*
import org.junit.Test

class GhostRendererTest {
    private val view = Projection(320,320,Camera(0.0,90.0))
    private val renderer = Renderer()
    private val pose = Transform()
    private val guide = Instance(mesh { box(V(0.0,20.0,0.0),V(80.0,40.0,180.0),0xFFFFFF) })

    private fun render(color: Int, ghost: Instance?): IntArray {
        // This opaque panel sits entirely in front of the guide in plan view.
        val panel = Instance(mesh { box(V(0.0,60.0,0.0),V(700.0,2.0,700.0),color) },surface=Surface.GUIDE)
        val image = renderer.draw(view,listOf(panel),pose,ghost)
        return image.getRGB(0,0,view.w,view.h,null,0,view.w)
    }

    @Test fun transparentGuideShowsOverBothSurfacesAndClearsWithoutResidue() {
        val fabric = 0x116666
        val wood = 0xEACDAE
        val p = view.project(V(0.0,40.0,0.0))
        val i = p.y.toInt()*view.w+p.x.toInt()
        val original = render(fabric,null)
        val overFabric = render(fabric,guide)
        val overWood = render(wood,guide)
        assertNotEquals(original[i],overFabric[i])
        assertNotEquals(wood,overWood[i] and 0xFFFFFF)
        assertNotEquals(overFabric[i],overWood[i])
        assertEquals(original[0],overFabric[0])
        assertArrayEquals(original,render(fabric,null))
    }

    @Test fun overlappingFacesAreCompositedOnlyOnce() {
        val twice = guide.copy(mesh=guide.mesh+guide.mesh)
        assertArrayEquals(render(0x116666,guide),render(0x116666,twice))
    }
}
