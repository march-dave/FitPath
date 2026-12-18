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
        assertNull(report.flat.limitingFactor)
        assertNull(report.flat.cornerGap)
        assertTrue(report.upright.fits)
        assertEquals(5.0, report.doorSideGap, 1e-9)
        assertEquals(5.0, report.minimumGap!!, 1e-9)
        assertEquals(ClearanceLimit.DOOR_WIDTH, report.upright.limitingFactor)
        assertEquals(16.624279, report.upright.cornerGap!!, 1e-6)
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
        assertEquals(ClearanceLimit.CORNER, report.flat.limitingFactor)
        assertEquals(5.0, report.upright.minimumGap!!, 1e-9)
        val observed = (0..500).minOf { clearanceCm(spec, report.flat.sample(it / 500.0).pose) }
        assertEquals(gap, observed, 1e-8)
    }

    @Test fun wideningTheHallsBeyondTheDoorStillImprovesTheTurn() {
        for (width in listOf(130.0, 200.0)) {
            val spec = PivotSpec(hall = width)
            val report = fitReport(spec)
            val corner = (width * sqrt(2.0) - spec.depth - spec.length / 2) / (sqrt(2.0) + 1)
            assertEquals(corner, report.flat.cornerGap!!, 1e-8)
            assertEquals(5.0, report.flat.minimumGap!!, 1e-8)
            assertEquals(ClearanceLimit.DOOR_WIDTH, report.flat.limitingFactor)
            val wider = fitReport(spec.copy(door = 110.0))
            assertEquals(15.0, wider.doorSideGap, 1e-8)
            assertEquals(corner, wider.flat.cornerGap!!, 1e-8)
            assertEquals(minOf(corner, 15.0), wider.flat.minimumGap!!, 1e-8)
        }
    }

    @Test fun guidedPosesAchieveBothReportedGapsEvenDuringAlignment() {
        for (spec in listOf(PivotSpec(hall = 130.0), PivotSpec(hall = 200.0, door = 150.0),
            PivotSpec(hall = 192.0, exitHall = 133.0, door = 141.0),
            PivotSpec(hall = 126.0, exitHall = 158.0, door = 111.0))) {
            val report = fitReport(spec)
            for (route in listOf(report.flat, report.upright)) {
                val frames = (0..600).map { route.sample(it / 600.0) }
                val turn = frames.filter { it.phase == Phase.TURN }
                assertTrue(turn.isNotEmpty())
                for (frame in turn) {
                    assertEquals(route.cornerGap!!, clearanceCm(spec, frame.pose), 1e-7)
                }
                assertEquals(route.minimumGap!!, frames.minOf { clearanceCm(spec, it.pose) }, 1e-7)
            }
        }
    }

    @Test fun signedSideGapIsAvailableEvenWhenThereIsNoRoute() {
        for (place in Place.entries) {
            val report = fitReport(PivotSpec(place = place, door = 74.0))
            assertEquals(-3.0, report.doorSideGap, 0.0)
            for (route in listOf(report.flat, report.upright)) {
                assertNull(route.limitingFactor)
                assertNull(route.minimumGap)
                assertNull(route.cornerGap)
            }
        }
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
            val taller = fitReport(spec.copy(doorHeight = 181.0))
            assertEquals(1.0, taller.minimumGap!!, 1e-9)
            assertEquals(ClearanceLimit.DOOR_HEIGHT, taller.upright.limitingFactor)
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
            assertEquals(ClearanceLimit.CEILING, barely.upright.limitingFactor)
        }
    }

    @Test fun elevatorParkingAndFlatDoorHeightAreIncludedInTheReport() {
        val spec = PivotSpec(place = Place.ELEVATOR, length = 148.0)
        val report = fitReport(spec)
        assertEquals(1.0, report.minimumGap!!, 1e-9)
        assertEquals(ClearanceLimit.CABIN_DEPTH, report.flat.limitingFactor)
        assertNull(report.flat.cornerGap)
        val narrow = fitReport(spec.copy(cabinWidth = 81.0))
        assertEquals(ClearanceLimit.CABIN_WIDTH, narrow.flat.limitingFactor)
        val tall = fitReport(spec.copy(length = 228.0, doorHeight = 240.0))
        assertEquals(ClearanceLimit.CABIN_HEIGHT, tall.upright.limitingFactor)
        assertEquals(2.0, tall.upright.minimumGap!!, 1e-9)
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
