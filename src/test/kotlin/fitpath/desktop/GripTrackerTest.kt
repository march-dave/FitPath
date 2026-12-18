package fitpath.desktop

import kotlin.math.cos
import kotlin.math.sin
import org.junit.Assert.*
import org.junit.Test

class GripTrackerTest {
    private val grip = GripTracker()
    private fun hand(x: Double, y: Double = .5, pinch: Double = .15) = HandPoints(x,y,pinch)
    private fun at(time: Long, vararg hands: HandPoints) = grip.update(hands.toList(),time)
    private fun GripMotion.expect(dx: Double = 0.0, dy: Double = 0.0, turn: Double = 0.0) {
        assertEquals(dx, this.dx, 1e-8)
        assertEquals(dy, this.dy, 1e-8)
        assertEquals(turn, this.turn, 1e-8)
    }

    @Test fun pinchHasHysteresisAndReleasesBeforeDraggingAgain() {
        assertEquals(listOf(false),at(0,hand(.2,pinch=.4)).held)
        at(32,hand(.25,pinch=.28)).expect()
        val move = at(64,hand(.35,.42,.42))
        assertTrue(move.held.single())
        move.expect(.10,-.08)
        val released = at(96,hand(.4,pinch=.6))
        assertFalse(released.held.single())
        released.expect()
        at(128,hand(.53,pinch=.42)).expect()
        at(160,hand(.57)).expect()
        at(192,hand(.63)).expect(.06)
    }

    @Test fun reversedDetectionsRetainIdentityAndClockwiseAngle() {
        val a = hand(.3)
        val b = hand(.7)
        at(0,a,b)
        val c = hand(.55-.2*cos(Math.PI/6),.45-.2*sin(Math.PI/6))
        val d = hand(.55+.2*cos(Math.PI/6),.45+.2*sin(Math.PI/6))
        val current = at(32,d,c)
        current.expect(.05,-.05,30.0)
        assertEquals(c.x,current.hands.first().x,1e-8)
        at(64,c,d).expect()
        at(96,b,a).expect(-.05,.05,-30.0)
    }

    @Test fun aLongTwoHandSlideDoesNotReverseTheGripAxis() {
        at(0,hand(.25),hand(.375))
        at(50,hand(.5),hand(.375)).expect(.125)
    }

    @Test fun changingGripCountDoesNotMoveTheObject() {
        at(0,hand(.2)).expect()
        at(32,hand(.3),hand(.75)).expect()
        at(64,hand(.8),hand(.35)).expect(.05)
        at(96,hand(.88)).expect()
        at(128,hand(.82)).expect(-.06)
        at(160,hand(.78),hand(.36,pinch=.8)).expect(-.04)
        // A different hand takes the object within one observation.
        at(192,hand(.37),hand(.77,pinch=.9)).expect()
        at(224,hand(.42)).expect(.05)
    }

    @Test fun lossStaleTimeAndDiscontinuitiesAreNotDrags() {
        at(0,hand(.22))
        assertTrue(at(30).hands.isEmpty())
        at(60,hand(.41)).expect()
        at(280,hand(.58)).expect()
        at(310,hand(.10)).expect()
        at(300,hand(.22)).expect()
        grip.reset()
        at(330,hand(.34)).expect()
        val invalid = at(360,hand(Double.NaN),hand(1.2),hand(.3,pinch=Double.POSITIVE_INFINITY))
        assertTrue(invalid.held.isEmpty())
        at(390,hand(.4)).expect()
        at(420,hand(.5)).expect(.10)
    }

    @Test fun overlappingHandsDoNotSpinTheSofa() {
        at(0,hand(.4),hand(.6))
        at(32,hand(.48),hand(.52)).expect()
        at(64,hand(.5,.6),hand(.5,.4)).expect()
        at(96,hand(.5,.35),hand(.5,.65)).expect()
    }

    @Test fun repeatedJitterStaysStillAndSmallDeliberateMotionIsSmoothed() {
        at(0,hand(.4))
        at(33,hand(.401)).expect()
        at(66,hand(.399)).expect()
        val first = at(99,hand(.41))
        assertTrue(first.dx > 0 && first.dx < .01)
        at(132,hand(.52)).expect(.52-first.hands.single().x)
    }
}
