package com.marchdave.fitpath

import fitpath.PivotSpec
import fitpath.Place
import fitpath.fitReport
import org.junit.Assert.assertEquals
import org.junit.Test

class ReportLabelsTest {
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
