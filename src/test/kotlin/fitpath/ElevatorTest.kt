package fitpath

import kotlin.math.*
import org.junit.Assert.*
import org.junit.Test

class ElevatorTest {
    private val sofa = PivotSpec(place = Place.ELEVATOR)

    @Test fun flatStopsAtBackButUprightParksAtCenter() {
        val flat = planElevator(sofa)
        assertEquals(Obstacle.CABIN, flat.obstacle)
        assertEquals(-60.0, flat.sample(1.0).pose.z, 1e-9)
        assertEquals(150.0, flat.maxLength!!, 0.0)
        assertEquals(140.0, flat.recommended!!, 0.0)
        val up = planElevator(sofa.copy(upright = true))
        assertTrue(up.fits)
        assertNull(up.recommended)
        assertEquals(PivotPose(0.0, -75.0, tilt = 90.0), up.sample(1.0).pose)
        assertEquals(listOf(Phase.LIFT, Phase.ENTER, Phase.PARK),
            (0..100).map { up.sample(it / 100.0).phase }.distinct())
    }

    @Test fun thresholdIncludesContactAndRecommendationLeavesBothMargins() {
        val exact = planElevator(sofa.copy(length = 153.0, cabinDepth = 153.0))
        assertEquals(Obstacle.CABIN, exact.obstacle)
        assertEquals(140.0, exact.recommended!!, 0.0)
        assertEquals(150.0, planElevator(sofa.copy(cabinDepth = 154.0)).recommended!!, 0.0)
        val clear = planElevator(sofa.copy(length = 149.99))
        assertTrue(clear.fits)
        assertNull(clear.recommended)
        assertEquals(-75.0, clear.sample(1.0).pose.z, 0.0)
    }

    @Test fun widthOrHeightStopsAtOuterFaceOfDoor() {
        for (upright in listOf(false, true)) {
            val route = planElevator(sofa.copy(door = 80.0, upright = upright))
            assertEquals(Obstacle.DOOR, route.obstacle)
            assertNull(route.recommended)
            assertNull(route.maxLength)
            assertEquals(if (upright) 52.5 else 100.0, route.sample(1.0).pose.z, 1e-9)
        }
        val tall = planElevator(sofa.copy(length = 210.0, upright = true))
        assertEquals(Obstacle.DOOR, tall.obstacle)
        assertEquals(52.5, tall.sample(1.0).pose.z, 0.0)
        assertTrue(planElevator(sofa.copy(length = 209.99, upright = true)).fits)
    }

    @Test fun ceilingIsHitOnTheAscendingArcBeforeReachingTheDoor() {
        for (h in listOf(100.0, 105.0)) {
            val route = planElevator(sofa.copy(length = 240.0, height = h, upright = true))
            assertEquals(Obstacle.CEILING, route.obstacle)
            val end = route.sample(1.0)
            assertEquals(Phase.LIFT, end.phase)
            assertEquals(35.0 + hypot(240.0,h) / 2, end.pose.z, 1e-9)
            val angle = Math.toRadians(end.pose.tilt)
            assertTrue(angle <= atan2(240.0, h) + 1e-9)
            assertEquals(260.0, 240.0*sin(angle) + h*cos(angle), 1e-9)
        }
    }

    @Test fun sweptEnvelopeStaysClearUntilTheFinalFrame() {
        for (length in listOf(120.0, 150.0, 180.0, 210.0, 240.0))
            for (width in listOf(70.0, 80.0, 100.0))
                for (upright in listOf(false, true)) {
                    val spec = sofa.copy(length = length, door = width, upright = upright, height = 105.0)
                    val route = planElevator(spec)
                    var previous = route.sample(0.0).pose
                    for (i in 0 until 200) {
                        val p = route.sample(i / 200.0).pose
                        assertTrue(p.z <= previous.z && p.tilt >= previous.tilt)
                        assertEquals(0.0, p.x, 0.0)
                        assertEquals(0.0, p.turn, 0.0)
                        val a = Math.toRadians(p.tilt)
                        val front = p.z - (length*cos(a) + spec.height*sin(a)) / 2
                        val top = length*sin(a) + spec.height*cos(a)
                        assertTrue(top < 260.0 && front > -spec.cabinDepth)
                        if (front <= 10.0) assertTrue(spec.depth < width && top < 210.0)
                        previous = p
                    }
                }
    }
}
