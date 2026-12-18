package fitpath.desktop

import fitpath.*
import org.junit.Assert.*
import org.junit.Test
import java.awt.event.MouseEvent
import java.awt.image.BufferedImage
import javax.swing.SwingUtilities

class HandMoveTest {
    private fun plan(a:HandMove) = PivotRoom(true).projection(900,752,a.spec,a.pose,true)
    private fun pinch(x:Double,y:Double) = HandPoints(x,y,.2)

    @Test fun pinchMovesReleaseHoldsAndTwoPinchesTurnTheActualSofa() {
        val a=HandMove(PivotSpec())
        val view=plan(a)
        val original=a.pose
        a.observe(listOf(pinch(.35,.65)),0,view)
        assertEquals(original,a.pose)
        a.observe(listOf(pinch(.41,.65)),40,view)
        assertTrue(a.pose.x > original.x+40)
        val moved=a.pose
        a.observe(listOf(HandPoints(.50,.50,.9)),70,view)
        a.observe(emptyList(),90,view)
        assertEquals(moved,a.pose)
        a.observe(listOf(pinch(.3,.6),pinch(.7,.6)),130,view)
        a.observe(listOf(pinch(.7,.7),pinch(.3,.5)),180,view)
        assertEquals(26.565,a.pose.turn,.01)
        assertEquals(moved.x,a.pose.x,.01)
        val after=a.pose
        a.observe(listOf(pinch(.6,.1)),500,view)
        assertEquals(after,a.pose)
    }

    @Test fun cameraPinchDrivesGuidedTurnAndCanReverseAfterDelivery() {
        val a=HandMove(PivotSpec())
        val view=plan(a)
        a.reset(true)
        for(i in 0..12) a.observe(listOf(pinch(.4,.85-i*.04)),i*35L,view)
        assertTrue(a.free.delivered && !a.blocked)
        assertEquals(90.0,a.pose.turn,1e-5)
        assertEquals(90.0,a.pose.tilt,1e-5)
        a.observe(emptyList(),455,view)
        a.observe(listOf(pinch(.6,.10)),490,view)
        assertTrue(a.free.delivered)
        for(i in 1..12) a.observe(listOf(pinch(.6,.10+i*.04)),490+i*35L,view)
        assertEquals(a.path.sample(0.0).pose,a.pose)
    }

    @Test fun projectionDragStaysUnderCursor() {
        val a=HandMove(PivotSpec())
        val view=PivotRoom(true).projection(900,752,a.spec,a.pose,false)
        fun screen()=view.project(V(a.pose.x,40.0,a.pose.z))
        val original=screen()
        a.drag(-23.0,9.0,view)
        assertEquals(-23.0,screen().x-original.x,1e-6)
        assertEquals(9.0,screen().y-original.y,1e-6)
    }

    @Test fun demoUsesCurrentDimensionsAndNeverStartsTheCamera() {
        SwingUtilities.invokeAndWait {
            val ui=HandsStudio().apply { setSize(1280,820) }
            for (s in listOf(PivotSpec(),PivotSpec(place=Place.ELEVATOR),PivotSpec(hall=140.0,exitHall=128.0))) {
                ui.enter(s)
                ui.demo()
                repeat(340) { ui.tick(1.0/30) }
                assertFalse(ui.live || ui.action.demo || ui.action.blocked)
                assertTrue(ui.action.free.delivered)
                assertEquals(if(s.hall==140.0) 0.0 else 90.0,ui.action.pose.tilt,.0001)
                ui.reset()
                assertFalse(ui.action.free.delivered)
            }
        }
    }

    @Test fun cannotCarryThroughAShortOpeningAndCanReverseLift() {
        val a=HandMove(PivotSpec(length=238.0,height=105.0))
        a.tilt()
        a.tick(2.0)
        assertTrue(a.blocked && a.pose.tilt in 1.0..89.0)
        a.tilt()
        a.tick(2.0)
        assertEquals(0.0,a.pose.tilt,1e-7)
        a.simulate()
        a.tick(12.0)
        assertTrue(a.blocked && !a.free.delivered)
    }

    @Test fun workspaceTabsAndRealMouseFollowRoute() {
        SwingUtilities.invokeAndWait {
            val w=Workspace(true).apply { setSize(1280,820); doLayout() }
            val ui=w.components.filterIsInstance<HandsStudio>().single()
            val image=BufferedImage(1280,820,BufferedImage.TYPE_INT_RGB)
            fun draw() {
                w.doLayout()
                val g=image.createGraphics()
                w.paint(g)
                g.dispose()
            }
            fun event(t:Int,x:Int,y:Int) {
                val c=w.components.single { it.isVisible }
                c.dispatchEvent(MouseEvent(c,t,0L,0,x,y,1,false,MouseEvent.BUTTON1))
            }
            fun click(x:Int,y:Int) {
                draw()
                event(MouseEvent.MOUSE_PRESSED,x,y)
                event(MouseEvent.MOUSE_RELEASED,x,y)
            }
            assertTrue(ui.isVisible)
            click(1080,777)
            assertTrue(ui.action.demo)
            click(692,34)
            assertFalse(ui.isVisible || ui.action.demo)
            click(792,34)
            assertTrue(ui.isVisible && !ui.action.corner)
            click(1160,298)
            assertTrue(ui.action.guided)
            draw()
            event(MouseEvent.MOUSE_PRESSED,430,580)
            event(MouseEvent.MOUSE_DRAGGED,434,130)
            event(MouseEvent.MOUSE_RELEASED,434,130)
            assertTrue(ui.action.free.delivered)
            click(487,34)
            click(796,34)
            assertTrue(ui.isVisible && !ui.live)
        }
    }
}
