package fitpath.desktop

import fitpath.*
import java.awt.event.MouseEvent
import java.awt.image.BufferedImage
import javax.swing.SwingUtilities
import kotlin.math.roundToInt
import org.junit.Assert.*
import org.junit.Test

class GuideInteractionTest {
    private class View {
        val studio = Studio().apply { setSize(974,668) }
        val sim = studio.sim
        val route get() = checkNotNull(studio.guide)
        private val screen = BufferedImage(974,668, BufferedImage.TYPE_INT_RGB)
        fun draw() {
            val g = screen.createGraphics()
            try { studio.paint(g) } finally { g.dispose() }
        }
        private fun event(id: Int, x: Int, y: Int) {
            val button = if (id == MouseEvent.MOUSE_DRAGGED) MouseEvent.NOBUTTON else MouseEvent.BUTTON1
            val mask = if (id == MouseEvent.MOUSE_RELEASED) 0 else MouseEvent.BUTTON1_DOWN_MASK
            studio.dispatchEvent(MouseEvent(studio,id,System.currentTimeMillis(),mask,x,y,1,false,button))
        }
        fun click(x: Int,y: Int) {
            draw()
            event(MouseEvent.MOUSE_PRESSED,x,y)
            event(MouseEvent.MOUSE_RELEASED,x,y)
        }
        fun drag(dx: Int,dy: Int) {
            draw()
            val p = Projection(646,600,studio.viewCamera).project(V(sim.offset,35.0,sim.z))
            val x = p.x.roundToInt()
            val y = p.y.roundToInt()+HEADER
            event(MouseEvent.MOUSE_PRESSED,x,y)
            for (i in 1..12) event(MouseEvent.MOUSE_DRAGGED,x+dx*i/12,y+dy*i/12)
            event(MouseEvent.MOUSE_RELEASED,x+dx,y+dy)
            assertFalse(studio.awaitingRelease)
        }
    }

    @Test fun userCanBackOutTurnAndPushByHandFromContact() {
        SwingUtilities.invokeAndWait {
            val v = View()
            v.drag(0,-175)
            assertEquals(Stage.BLOCKED,v.sim.stage)
            v.click(554,110)
            assertEquals(listOf(Move.BACK,Move.TURN,Move.PUSH),v.route.steps.map { it.move })
            v.drag(0,-50)
            assertEquals(0.0,v.route.time,0.0)
            v.drag(0,110)
            assertEquals(108.5,v.sim.z,1e-8)
            assertEquals(Move.TURN,v.route.current.move)
            v.drag(44,0)
            assertTrue(v.sim.yaw in 1.0..89.0)
            v.drag(150,0)
            assertEquals(90.0,v.sim.yaw,0.0)
            assertEquals(Move.PUSH,v.route.current.move)
            v.drag(0,-220)
            assertEquals(Stage.PASSED,v.sim.stage)
            assertTrue(v.route.done)
            assertEquals(5.0,v.sim.fit.minimumGapCm,1e-8)
            v.click(554,110)
            assertNull(v.studio.guide)
            assertEquals(Stage.PASSED,v.sim.stage)
        }
    }

    @Test fun guidedPracticeAlsoCorrectsASideShiftWithoutRotatingAgain() {
        SwingUtilities.invokeAndWait {
            val v = View()
            v.sim.setPose(90.0,6.0)
            v.drag(0,-175)
            v.click(554,110)
            assertEquals(listOf(Move.BACK,Move.CENTER,Move.PUSH),v.route.steps.map { it.move })
            v.drag(0,60)
            assertEquals(99.5,v.sim.z,1e-8)
            v.drag(-55,0)
            assertEquals(0.0,v.sim.offset,1e-8)
            v.drag(0,-215)
            assertEquals(Stage.PASSED,v.sim.stage)
        }
    }

    @Test fun timelinePauseResumeReplayAndReset() {
        SwingUtilities.invokeAndWait {
            val v = View()
            v.click(554,110)
            assertTrue(v.sim.measured)
            v.click(810,615)
            v.studio.tick(.38)
            v.click(810,615)
            val paused = v.route.time
            v.studio.tick(3.0)
            assertEquals(paused,v.route.time,0.0)
            v.click(810,549)
            assertEquals(.5,v.route.fraction,1e-6)
            v.click(810,615)
            v.studio.tick(10.0)
            assertTrue(v.route.done)
            assertEquals(Stage.PASSED,v.sim.stage)
            v.click(810,615)
            assertEquals(0.0,v.route.time,0.0)
            assertEquals(0.0,v.sim.yaw,0.0)
            assertTrue(v.route.playing)
            v.click(924,34)
            assertNull(v.studio.guide)
            assertFalse(v.sim.measured)
            v.studio.tick(5.0)
            assertEquals(Stage.READY,v.sim.stage)
        }
    }

    @Test fun partialClearPassContinuesWithoutBackingOut() {
        val sim = Simulation()
        sim.setPose(90.0,2.0)
        sim.moveTo(-30.0)
        val route = checkNotNull(GuidedRoute.create(sim))
        assertEquals(listOf(Move.PUSH),route.steps.map { it.move })
        route.toggle(sim)
        route.advance(sim,10.0)
        assertEquals(Stage.PASSED,sim.stage)
        assertEquals(2.0,sim.offset,0.0)
        assertNull(GuidedRoute.create(sim))
    }
}
