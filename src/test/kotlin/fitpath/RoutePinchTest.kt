package fitpath

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import org.junit.Assert.*
import org.junit.Test

class RoutePinchTest {
    private val elevator = PivotSpec(place = Place.ELEVATOR)

    private fun witness(s: PivotSpec, route: PivotRoute): RoutePinch {
        val mark = checkNotNull(route.tightestPoint(s))
        assertEquals(route.sample(mark.progress).pose, mark.pose)
        assertEquals(route.minimumGap ?: 0.0, mark.gapCm, 0.0)
        assertEquals(mark.gapCm, measureDistance(mark.sofa, mark.wall), 1e-7)
        assertEquals(mark.gapCm, clearanceCm(s, mark.pose), 1e-7)
        if (!mark.vertical) {
            // The yellow ruler must actually start on the rotated footprint.
            val a = Math.toRadians(mark.pose.turn)
            val dx = mark.sofa.x - mark.pose.x
            val dz = mark.sofa.z - mark.pose.z
            val reach = if (mark.pose.tilt == 90.0) s.height else s.length
            val along = abs(dx * sin(a) - dz * cos(a)) - reach / 2
            val across = abs(dx * cos(a) + dz * sin(a)) - s.depth / 2
            assertEquals(0.0, maxOf(along, across), 1e-7)
        }
        return mark
    }

    @Test fun sameSofaHitsTheElbowFlatAndPassesTheRightJambOnEnd() {
        val s = PivotSpec()
        val report = fitReport(s)
        val flat = witness(s, report.flat)
        assertEquals(1.0, flat.progress, 0.0)
        assertEquals(0.0, hypot(flat.wall.x, flat.wall.z), 1e-7)
        val up = witness(s, report.upright)
        assertFalse(up.vertical)
        assertEquals(Point3(-12.5, 0.0, 315.0), up.wall)
        assertEquals(5.0, up.gapCm, 0.0)
        assertEquals(315.0, up.pose.z - s.height / 2, 1e-7)
    }

    @Test fun skewedTurnFindsTheInnerCornerWhileAHallLimitUsesAnOuterWall() {
        val s = PivotSpec(hall = 126.0, exitHall = 158.0, door = 111.0)
        val bend = witness(s, planCorner(s))
        assertTrue(bend.gapCm > 0.0)
        assertEquals(Point3(0.0, 0.0, 0.0), bend.wall)
        assertTrue(abs(bend.pose.turn - 45.0) > 1.0)
        val narrow = PivotSpec(hall = 180.0, exitHall = 84.0, upright = true)
        val outer = witness(narrow, planCorner(narrow))
        assertEquals(2.0, outer.gapCm, 1e-7)
        assertEquals(-84.0, outer.wall.z, 1e-7)
    }

    @Test fun ceilingAndLintelMarkersDoNotPretendThereIsAFloorGap() {
        val s = PivotSpec(upright = true, ceilingHeight = hypot(180.0, 85.0) + .073)
        val peak = witness(s, planCorner(s))
        assertTrue(peak.vertical)
        assertTrue(peak.pose.tilt in 1.0..89.0)
        assertEquals(.073, peak.gapCm, 1e-7)
        val low = s.copy(ceilingHeight = 190.0)
        assertTrue(witness(low, planCorner(low)).vertical)
        for (height in listOf(180.0, 182.0)) {
            val lintel = elevator.copy(upright = true, doorHeight = height)
            val marker = witness(lintel, planElevator(lintel))
            assertTrue(marker.vertical)
            assertEquals(height, marker.wall.y, 1e-7)
        }
    }

    @Test fun parkedDistancesAndBlockedCabinMatchTheElevatorGeometry() {
        val short = elevator.copy(length = 148.0)
        val narrow = short.copy(cabinWidth = 81.0)
        val tall = elevator.copy(upright = true, length = 228.0, doorHeight = 240.0)
        val blocked = tall.copy(length = 230.0)
        assertEquals(-150.0, witness(short, planElevator(short)).wall.z, 1e-7)
        assertEquals(40.5, witness(narrow, planElevator(narrow)).wall.x, 1e-7)
        assertTrue(witness(tall, planElevator(tall)).vertical)
        assertTrue(witness(blocked, planElevator(blocked)).vertical)
        assertFalse(witness(elevator, planElevator(elevator)).vertical)
    }
}
