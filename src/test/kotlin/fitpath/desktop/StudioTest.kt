package fitpath.desktop

import fitpath.FitStatus
import fitpath.Simulation
import fitpath.Stage
import java.awt.event.KeyEvent
import java.awt.event.MouseEvent
import java.awt.image.BufferedImage
import javax.swing.SwingUtilities
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs
import kotlin.math.roundToInt

class StudioTest {
    @Test fun visualModelMatchesThePhysicalEnvelope() {
        val vertices = mesh { buildSofa() }.flatMap { listOf(it.a,it.b,it.c) }
        assertEquals(90.0, vertices.maxOf { abs(it.x) }, 1e-6)
        assertEquals(40.0, vertices.maxOf { abs(it.z) }, 1e-6)
        assertEquals(0.0,vertices.minOf { it.y },1e-6)
        assertTrue(vertices.maxOf { it.y } < 100.0)
    }

    @Test fun projectedJambClicksAndControlsDriveTheSameSimulation() {
        SwingUtilities.invokeAndWait {
            val studio = Studio().apply { setSize(974,668) }
            val screen = BufferedImage(studio.width,studio.height,BufferedImage.TYPE_INT_RGB)
            val sim = studio.sim
            fun paint() {
                val g = screen.createGraphics()
                try { studio.paint(g) } finally { g.dispose() }
            }
            fun event(type:Int,x:Int,y:Int) {
                studio.dispatchEvent(MouseEvent(studio,type,System.currentTimeMillis(),0,x,y,1,false,1))
            }
            fun click(x:Int,y:Int) {
                event(MouseEvent.MOUSE_PRESSED,x,y)
                event(MouseEvent.MOUSE_RELEASED,x,y)
            }
            paint()
            val p = Projection(646,600,studio.cam)
            for (left in listOf(true,false)) {
                val pt = sim.marker(p,left)
                click(pt.x.roundToInt(),pt.y.roundToInt()+HEADER)
                paint()
                assertEquals(!left,sim.measured)
            }
            click(810,615)
            studio.tick(4.0)
            assertEquals(Stage.BLOCKED,sim.stage)
            click(810,615)
            studio.tick(4.0)
            assertEquals(Stage.READY,sim.stage)
            click(810,250)
            studio.tick(1.0)
            assertEquals(FitStatus.TIGHT,sim.fit.status)
            click(910,250)
            studio.tick(1.0)
            assertEquals(FitStatus.CLEARS,sim.fit.status)
            click(810,615)
            studio.tick(1.0)
            assertEquals(Camera(),studio.cam)
            assertTrue(studio.viewCamera.tilt < 57.0)
            assertEquals(Stage.MOVING,sim.stage)
            paint()
            studio.tick(4.0)
            assertEquals(Stage.PASSED,sim.stage)
            click(810,615)
            studio.tick(4.0)
            assertEquals(Camera(),studio.cam)
            paint()
            val center = p.project(V(0.0,40.0,150.0))
            val x = center.x.roundToInt()
            val y = center.y.roundToInt()+HEADER
            event(MouseEvent.MOUSE_PRESSED,x,y)
            event(MouseEvent.MOUSE_DRAGGED,x+18,y)
            event(MouseEvent.MOUSE_RELEASED,x+18,y)
            assertTrue(sim.offset > 5.0)
            assertEquals(FitStatus.BLOCKED,sim.fit.status)
            click(810,358)
            assertEquals(0.0,sim.offset,0.0)
            click(925,34)
            assertFalse(sim.measured)
            assertEquals(0.0,sim.yaw,0.0)
            click(810,615)
            assertTrue(sim.measured)
        }
    }

    /** Start on the sofa as rendered, even after the 3D camera has turned to follow it. */
    private fun Studio.dragSofa(dy: Int, dx: Int = 0) {
        val screen = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
        val g = screen.createGraphics()
        try { paint(g) } finally { g.dispose() }
        val p = Projection(width - sidebar(width), height - HEADER, viewCamera)
        val center = p.project(V(sim.offset, 35.0, sim.z))
        val x = center.x.roundToInt()
        val y = center.y.roundToInt() + HEADER
        fun mouse(id: Int, x: Int, y: Int) {
            val button = if (id == MouseEvent.MOUSE_DRAGGED) MouseEvent.NOBUTTON else MouseEvent.BUTTON1
            val mask = if (id == MouseEvent.MOUSE_RELEASED) 0 else MouseEvent.BUTTON1_DOWN_MASK
            dispatchEvent(MouseEvent(this, id, System.currentTimeMillis(), mask, x, y, 1, false, button))
        }
        mouse(MouseEvent.MOUSE_PRESSED, x, y)
        mouse(MouseEvent.MOUSE_DRAGGED, x + dx, y + dy)
        mouse(MouseEvent.MOUSE_RELEASED, x + dx, y + dy)
    }

    @Test fun pushAcrossDoorAndPullBackInEitherView() {
        SwingUtilities.invokeAndWait {
            val studio = Studio().apply { setSize(974, 668) }
            val sim = studio.sim
            for (mode in listOf(Control.PERSPECTIVE, Control.TOP)) {
                studio.activate(Control.RESET)
                studio.activate(mode)
                studio.activate(Control.NINETY)
                studio.tick(1.0)
                assertFalse(sim.measured)
                studio.dragSofa(-300, dx = 12)
                assertTrue(sim.measured)
                assertEquals(Stage.PASSED, sim.stage)
                assertEquals(0.0, sim.offset, 0.0)
                assertEquals(5.0, sim.fit.leftGapCm, 1e-9)
                assertEquals(5.0, sim.fit.rightGapCm, 1e-9)
                assertTrue(sim.z + Simulation.SOFA_WIDTH / 2 < -sim.left.z)
                assertEquals(mode == Control.TOP, studio.viewCamera.tilt > 57)
                studio.dragSofa(320)
                assertEquals(Stage.READY, sim.stage)
                assertEquals(Simulation.HOME, sim.z, 0.0)
            }
        }
    }

    @Test fun releaseHoldsPositionUntilContinueAndAnOffsetPushStopsAtFrame() {
        SwingUtilities.invokeAndWait {
            val studio = Studio().apply { setSize(974, 668) }
            val sim = studio.sim
            sim.setPose(90.0, 0.0)
            studio.dragSofa(-65)
            assertEquals(Stage.PAUSED, sim.stage)
            val stopped = sim.z
            assertTrue(abs(stopped) < Simulation.SOFA_WIDTH / 2)
            studio.tick(5.0)
            assertEquals(stopped, sim.z, 0.0)
            studio.activate(Control.AUTO)
            studio.tick(4.0)
            assertEquals(Stage.PASSED, sim.stage)
            sim.setPose(90.0, 6.0)
            studio.dragSofa(-300)
            assertEquals(Stage.BLOCKED, sim.stage)
            assertEquals(97.5, sim.z, 1e-9)
            assertEquals(-1.0, sim.fit.rightGapCm, 1e-9)
        }
    }

    @Test fun centerDuringTurnKeepsTheSelectedAngleForKeyboardMovement() {
        SwingUtilities.invokeAndWait {
            val studio = Studio()
            val sim = studio.sim
            fun press(key: Int) {
                val event = KeyEvent(studio, KeyEvent.KEY_PRESSED, 0L, 0, key, KeyEvent.CHAR_UNDEFINED)
                studio.keyListeners.forEach { it.keyPressed(event) }
            }
            sim.setPose(0.0, 12.0)
            press(KeyEvent.VK_3)
            studio.tick(0.1)
            studio.activate(Control.CENTER)
            press(KeyEvent.VK_W)
            assertEquals(90.0, sim.yaw, 0.0)
            assertEquals(0.0, sim.offset, 0.0)
            assertEquals(Simulation.HOME - 10.0, sim.z, 0.0)
            repeat(28) { press(KeyEvent.VK_W) }
            assertEquals(Stage.PASSED, sim.stage)
            press(KeyEvent.VK_S)
            assertEquals(Simulation.BEYOND + 10.0, sim.z, 0.0)
            press(KeyEvent.VK_ESCAPE)
            studio.tick(4.0)
            assertEquals(Stage.READY, sim.stage)
        }
    }

    @Test fun planViewPreservesDistanceAndShiftsRightAtNinetyDegrees() {
        val p = Projection(800,640,Camera(0.0,90.0))
        val middle = p.project(ZERO)
        val x = p.project(V(90.0,0.0,0.0))
        val z = p.project(V(0.0,65.0,90.0))
        assertEquals(x.x-middle.x,z.y-middle.y,1e-6)
        assertTrue(x.x>middle.x)
        assertEquals(0.0,Transform(degrees=90.0).turn(V(1.0,0.0,0.0)).x,1e-6)
        assertEquals(-1.0,Transform(degrees=90.0).turn(V(1.0,0.0,0.0)).z,1e-6)
    }
}
