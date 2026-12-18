package fitpath

import kotlin.math.hypot
import kotlin.math.sqrt
import org.junit.Assert.*
import org.junit.Test

class FitReportTest {
    @Test fun defaultReportChoosesTheUprightRouteAndItsMinimum() {
        val report = fitReport(PivotSpec())
        assertEquals(Obstacle.CORNER, report.flat.obstacle)
        assertNull(report.flat.minimumGap)
        assertTrue(report.upright.fits)
        assertEquals(2.0, report.minimumGap!!, 1e-9)
        assertEquals(165.269119, report.maxFlatLength!!, 1e-6)
        val tooLong = planCorner(PivotSpec(length = report.maxFlatLength!!))
        assertFalse(tooLong.fits)
    }

    @Test fun oneCentimetreChangesTheFlatRecommendationDespiteTheLastCarryMode() {
        val tight = fitReport(PivotSpec(hall = 120.0))
        assertEquals(Obstacle.CORNER, tight.flat.obstacle)
        val spec = PivotSpec(hall = 121.0, upright = true)
        val report = fitReport(spec)
        assertTrue(report.flat.fits && report.upright.fits)
        // Reserving m reduces each hall by m and increases the depth by m.
        val gap = (2 * sqrt(2.0) * 121 - 2 * 80 - 180) / (2 * sqrt(2.0) + 2)
        assertEquals(gap, report.minimumGap!!, 1e-8)
        assertEquals(2.0, report.upright.minimumGap!!, 1e-9)
        val observed = (0..500).minOf { clearanceCm(spec, report.flat.sample(it / 500.0).pose) }
        assertEquals(gap, observed, 1e-8)
    }

    @Test fun equalWidthDoorAndNarrowerExitUseTheCorrectBoundaries() {
        val spec = PivotSpec(hall = 130.0, door = 130.0)
        assertTrue(fitReport(spec).flat.fits)
        val blocked = fitReport(spec.copy(exitHall = 79.0))
        assertEquals(Obstacle.HALL, blocked.flat.obstacle)
        assertEquals(Obstacle.HALL, blocked.upright.obstacle)
        assertNull(blocked.minimumGap)
        assertNull(blocked.maxFlatLength)
        val narrowDoor = fitReport(spec.copy(door = 81.0))
        assertEquals(.5, narrowDoor.minimumGap!!, 1e-9)
    }

    @Test fun lowerLintelStopsTheCoachAndTheHandAtTheSameDoor() {
        for (place in Place.entries) {
            val spec = PivotSpec(place = place, doorHeight = 180.0, upright = true)
            val report = fitReport(spec)
            assertNull(report.minimumGap)
            assertEquals(Obstacle.DOOR, report.upright.obstacle)
            val stop = report.upright.sample(1.0).pose
            assertEquals(0.0, clearanceCm(spec, stop), 0.0)
            val hand = FreeMove(spec)
            assertFalse(hand.moveTo(hand.pose.copy(tilt = 90.0)))
            assertTrue(hand.moveTo(hand.pose.copy(z = -100.0)))
            assertEquals(stop.z, hand.pose.z, .04)
            assertEquals(1.0, fitReport(spec.copy(doorHeight = 181.0)).minimumGap!!, 1e-9)
        }
    }

    @Test fun headroomIsCheckedThroughoutTheLiftIncludingTheDiagonalPeak() {
        val peak = hypot(180.0, 85.0)
        for (place in Place.entries) {
            val spec = PivotSpec(place = place, doorHeight = 194.0, ceilingHeight = peak)
            val blocked = fitReport(spec)
            assertEquals(Obstacle.CEILING, blocked.upright.obstacle)
            assertNull(blocked.minimumGap)
            assertEquals(0.0, clearanceCm(spec, blocked.upright.sample(1.0).pose), 1e-7)
            val hand = FreeMove(spec)
            assertTrue(hand.moveTo(hand.pose.copy(tilt = 90.0)))
            assertTrue(hand.pose.tilt in 0.0..89.0)
            val barely = fitReport(spec.copy(ceilingHeight = peak + .073))
            assertEquals(.073, barely.minimumGap!!, 1e-9)
        }
    }

    @Test fun elevatorParkingAndFlatDoorHeightAreIncludedInTheReport() {
        val spec = PivotSpec(place = Place.ELEVATOR, length = 148.0)
        val report = fitReport(spec)
        assertEquals(1.0, report.minimumGap!!, 1e-9)
        assertEquals(150.0, report.maxFlatLength!!, 0.0)
        for (place in Place.entries) {
            val lowDoor = fitReport(spec.copy(place = place, doorHeight = spec.height))
            assertEquals(Obstacle.DOOR, lowDoor.flat.obstacle)
            assertNull(lowDoor.maxFlatLength)
            val noHeadroom = fitReport(spec.copy(place = place, ceilingHeight = spec.height))
            for (route in listOf(noHeadroom.flat, noHeadroom.upright)) {
                assertEquals(Obstacle.CEILING, route.obstacle)
                assertEquals(0.0, route.sample(1.0).pose.tilt, 0.0)
            }
        }
    }
}
