package fitpath.desktop

import fitpath.*
import java.awt.event.MouseEvent
import java.awt.image.BufferedImage
import javax.swing.JTextField
import javax.swing.SwingUtilities
import org.junit.Assert.*
import org.junit.Test

class PivotStudioTest {
    private class User {
        val workspace=Workspace().apply { setSize(1280,820); doLayout() }
        val pivot=workspace.components.filterIsInstance<PivotStudio>().single()
        private val image=BufferedImage(1280,820,BufferedImage.TYPE_INT_RGB)
        fun draw() {
            workspace.doLayout()
            val g=image.createGraphics()
            try { workspace.paint(g) } finally { g.dispose() }
        }
        fun event(type:Int,x:Int,y:Int) {
            val c=workspace.components.single { it.isVisible }
            val button=if(type==MouseEvent.MOUSE_DRAGGED) MouseEvent.NOBUTTON else MouseEvent.BUTTON1
            val mask=if(type==MouseEvent.MOUSE_RELEASED) 0 else MouseEvent.BUTTON1_DOWN_MASK
            c.dispatchEvent(MouseEvent(c,type,0L,mask,x,y,1,false,button))
        }
        fun click(x:Int,y:Int) {
            draw()
            event(MouseEvent.MOUSE_PRESSED,x,y)
            event(MouseEvent.MOUSE_RELEASED,x,y)
        }
    }

    @Test fun realMouseComparisonAndElevator() {
        SwingUtilities.invokeAndWait {
            val user=User()
            val p=user.pivot
            assertEquals(Obstacle.CORNER,p.route.obstacle)
            user.click(1085,783)
            assertEquals(150.0,p.spec.length,0.0)
            assertTrue(p.playing)
            p.tick(4.0)
            assertTrue(p.frame.pose.turn in 0.0..90.0)
            user.click(44,775)
            val t=p.progress
            p.tick(3.0)
            assertEquals(t,p.progress,0.0)
            user.click(44,775)
            p.tick(12.0)
            assertTrue(p.route.fits && p.progress==1.0)
            user.click(1085,783)
            assertEquals(180.0,p.spec.length,0.0)
            user.click(692,34)
            assertEquals(Place.ELEVATOR,p.spec.place)
            assertEquals(Obstacle.CABIN,p.route.obstacle)
            user.click(1160,581)
            p.tick(12.0)
            assertTrue(p.route.fits)
            assertEquals(90.0,p.frame.pose.tilt,0.0)
            user.click(484,34)
            assertFalse(p.isVisible)
            user.click(588,34)
            assertTrue(p.isVisible && p.corner)
        }
    }

    @Test fun typingAdjustsTheGeometryAndTheSofaCanBeDraggedBack() {
        SwingUtilities.invokeAndWait {
            val user=User()
            val p=user.pivot
            user.click(1183,447)
            val field=p.components.filterIsInstance<JTextField>().single()
            assertTrue(field.isVisible)
            field.text="140"
            field.postActionEvent()
            assertEquals(140.0,p.spec.hall,0.0)
            assertTrue(p.route.fits)
            assertEquals(45.0,p.frame.pose.turn,1e-4)
            user.click(1205,34)
            assertEquals(115.0,p.spec.hall,0.0)
            user.draw()
            user.event(MouseEvent.MOUSE_PRESSED,365,321)
            user.event(MouseEvent.MOUSE_DRAGGED,365,490)
            user.event(MouseEvent.MOUSE_RELEASED,365,490)
            assertTrue(p.progress in .4..0.6)
            user.click(723,788)
            assertTrue(p.progress in .80..0.83)
        }
    }

    @Test fun rulerReadsWorldUnitsAcrossTwoPlanPoints() {
        SwingUtilities.invokeAndWait {
            val user=User()
            val p=user.pivot
            user.click(255,110)
            assertTrue(p.measuring && p.plan)
            user.click(554,356)
            user.click(654,356)
            val cm=checkNotNull(p.ruler.distance)
            assertEquals(100.0*(610+115)*1.50/662,cm,.1)
            user.click(254,110)
            assertFalse(p.plan || p.measuring)
            assertNull(p.ruler.distance)
        }
    }

    @Test fun primaryActionRetracesTheSameSofaBeforeTheLift() {
        SwingUtilities.invokeAndWait {
            val user=User()
            val p=user.pivot
            for (scene in Place.entries) {
                p.place(scene)
                p.reset()
                val start=p.frame.pose
                assertTrue(p.canSwitch)
                val prior=p.spec
                user.click(1085,741)
                assertEquals(prior.copy(upright=true),p.spec)
                assertEquals(start,p.frame.pose)
                assertEquals(Phase.RETURN,p.frame.phase)
                assertTrue(p.playing && p.route.fits)
                val phases=mutableSetOf<Phase>()
                var prev=start
                for (i in 1..500) {
                    p.tick(p.duration/500.0)
                    val pose=p.frame.pose
                    phases+=p.frame.phase
                    assertTrue(kotlin.math.hypot(pose.x-prev.x,pose.z-prev.z)<13)
                    assertTrue(kotlin.math.abs(pose.tilt-prev.tilt)<4)
                    if (p.frame.phase!=Phase.RETURN) assertTrue(clearanceCm(p.spec,pose)>0)
                    prev=pose
                }
                p.tick(.01)
                assertTrue(phases.containsAll(listOf(Phase.LIFT,Phase.ENTER)))
                assertEquals(90.0,p.frame.pose.tilt,0.0)
                assertTrue(p.coach.cue(p.spec,p.progress,p.canSwitch).complete)
                assertFalse(p.playing)
            }
        }
    }

    @Test fun unavailableUprightRouteDoesNotOverrideTheSizeOption() {
        SwingUtilities.invokeAndWait {
            val user=User()
            val p=user.pivot
            p.change(Measure.LENGTH,211)
            assertFalse(p.canSwitch)
            user.click(1085,768)
            assertTrue(p.route.fits)
            assertEquals(150.0,p.spec.length,0.0)
            assertFalse(p.spec.upright)
            assertEquals(211.0,p.original!!.length,0.0)
        }
    }

    @Test fun measureFromAnotherPlanThenRecalculateInPlace() {
        SwingUtilities.invokeAndWait {
            val user=User()
            val p=user.pivot
            user.click(255,108)
            user.click(825,108)
            user.click(64,474)
            user.click(222,474)
            assertEquals(140.0,p.ruler.distance!!,1e-6)
            assertEquals(Obstacle.CORNER,p.route.obstacle)
            user.click(625,686)
            assertTrue(p.measuring)
            assertEquals(140.0,p.spec.hall,0.0)
            assertEquals(115.0,p.spec.exitHall,0.0)
            assertTrue(p.route.fits)
            user.click(325,258)
            user.click(325,402)
            user.click(625,686)
            assertEquals(128.0,p.spec.exitHall,0.0)
            user.click(84,564)
            user.click(202,564)
            user.click(625,686)
            assertEquals(105.0,p.spec.door,0.0)
            assertEquals(180.0,p.spec.length,0.0)
            user.click(1085,768)
            assertTrue(!p.measuring && !p.plan && p.playing && p.route.fits)
            p.tick(9.0)
            assertEquals(-64.0,p.frame.pose.z,1e-6)
        }
    }
}
