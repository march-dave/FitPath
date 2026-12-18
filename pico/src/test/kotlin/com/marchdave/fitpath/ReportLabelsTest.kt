package com.marchdave.fitpath

import fitpath.PivotSpec
import fitpath.Place
import fitpath.fitReport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class ReportLabelsTest {
    @Test fun enoughFlatClearanceWinsEvenWhenStandingLeavesMoreSpace() {
        val report = fitReport(PivotSpec(door = 100.0, hall = 130.0))
        assertEquals(5.73593, report.flat.minimumGap!!, .00001)
        assertEquals(10.0, report.upright.minimumGap!!, 1e-9)
        assertSame(report.flat, report.recommendedRoute)
        assertEquals("Carry flat through the door.", report.advice())
        assertEquals("Flat   ·   5.7 cm min   ·   Corner", report.homeHint())

        val exactlyTwo = fitReport(PivotSpec(place = Place.ELEVATOR, length = 146.0))
        assertEquals(2.0, exactlyTwo.flat.minimumGap!!, 1e-9)
        assertSame(exactlyTwo.flat, exactlyTwo.recommendedRoute)
    }

    @Test fun standingMustSolveABlockageOrImproveATightFlatCarry() {
        for (width in listOf(115.0, 121.0)) {
            val report = fitReport(PivotSpec(hall = width))
            assertSame(report.upright, report.recommendedRoute)
            assertEquals("Stand on end before the door.", report.advice())
            assertEquals("On end   ·   5.0 cm min   ·   Door width", report.homeHint())
        }
        val bothTight = fitReport(PivotSpec(hall = 121.0, doorHeight = 181.0))
        assertSame(bothTight.upright, bothTight.recommendedRoute)
        assertEquals(1.0, bothTight.recommendedRoute!!.minimumGap!!, 1e-9)
        val tied = fitReport(PivotSpec(hall = 130.0, door = 82.0))
        assertSame(tied.flat, tied.recommendedRoute)
        val uprightBlocked = fitReport(PivotSpec(hall = 121.0, doorHeight = 180.0))
        assertSame(uprightBlocked.flat, uprightBlocked.recommendedRoute)
        val blocked = fitReport(PivotSpec(doorHeight = 180.0))
        assertNull(blocked.recommendedRoute)
        assertEquals("Both routes blocked", blocked.homeHint())
    }

    @Test fun theReportNamesTheSmallestGapAlongTheChosenRoute() {
        val base = PivotSpec()
        assertEquals("5.0 cm each side", fitReport(base).doorGapText())
        assertEquals("Corner", fitReport(base.copy(hall = 121.0, exitHall = 121.0)).flat.bottleneck())
        for (width in listOf(130.0, 200.0)) {
            val route = fitReport(base.copy(hall = width, exitHall = width)).flat
            assertEquals("Door width", route.bottleneck())
            assertEquals("5.0 cm", route.minimumGap!!.cm())
            assertEquals(if (width == 130.0) "5.7 cm" else "46.7 cm", route.cornerGap!!.cm())
        }
        assertEquals("Door height", fitReport(base.copy(doorHeight = 181.0)).upright.bottleneck())
        assertEquals("Ceiling", fitReport(base.copy(doorHeight = 190.0, ceilingHeight = 200.0)).upright.bottleneck())
        assertEquals("Cabin depth",
            fitReport(base.copy(place = Place.ELEVATOR, length = 148.0)).flat.bottleneck())
    }

    @Test fun blockedDoorShowsTheTotalShortfall() {
        val blocked = fitReport(PivotSpec(door = 74.0))
        assertEquals("6.0 cm too narrow", blocked.doorGapText())
        assertEquals("Door", blocked.flat.bottleneck())
        assertEquals("No gap", fitReport(PivotSpec(door = 80.0)).doorGapText())
    }
}
