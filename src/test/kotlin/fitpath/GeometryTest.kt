package fitpath

import org.junit.Assert.assertEquals
import org.junit.Test

class GeometryTest {
    @Test fun measuresDoorFromTwoJambPoints() {
        assertEquals(90.0, measureDistance(Point3(10.0, 5.0, 7.0), Point3(100.0, 5.0, 7.0)), 1e-9)
    }

    @Test fun measuresAllThreeAxes() {
        assertEquals(13.0, measureDistance(Point3(0.0, 0.0, 0.0), Point3(3.0, 4.0, 12.0)), 1e-9)
    }

    @Test fun sofaBlocksBroadside() {
        assertEquals(FitStatus.BLOCKED, doorwayClearance(90.0, 180.0, 80.0, 0.0).status)
    }

    @Test fun almostLengthwiseCanStillBlock() {
        assertEquals(FitStatus.BLOCKED, doorwayClearance(90.0, 180.0, 80.0, 85.0).status)
    }

    @Test fun tinyPositiveGapIsNotGreen() {
        val fit = doorwayClearance(90.0, 180.0, 80.0, 87.0)
        assertEquals(FitStatus.TIGHT, fit.status)
        assertEquals(0.34458, fit.minimumGapCm, 1e-5)
    }

    @Test fun centeredAndLengthwiseHasFiveCentimetersPerSide() {
        val fit = doorwayClearance(90.0, 180.0, 80.0, 90.0)
        assertEquals(FitStatus.CLEARS, fit.status)
        assertEquals(5.0, fit.leftGapCm, 1e-9)
        assertEquals(5.0, fit.rightGapCm, 1e-9)
    }

    @Test fun offCenterSofaCanBlockEitherSide() {
        val right = doorwayClearance(90.0, 180.0, 80.0, 90.0, offsetCm = 6.0)
        val left = doorwayClearance(90.0, 180.0, 80.0, 90.0, offsetCm = -6.0)
        assertEquals(FitStatus.BLOCKED, right.status)
        assertEquals(FitStatus.BLOCKED, left.status)
        assertEquals(-1.0, right.rightGapCm, 1e-9)
        assertEquals(-1.0, left.leftGapCm, 1e-9)
    }

    @Test fun contactIsBlocked() {
        assertEquals(FitStatus.BLOCKED, doorwayClearance(80.0, 180.0, 80.0, 90.0).status)
    }

    @Test fun yawRepeatsEveryHalfTurn() {
        val fit = doorwayClearance(90.0, 180.0, 80.0, -270.0)
        assertEquals(80.0, fit.projectedWidthCm, 1e-9)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsInvalidDimensions() {
        doorwayClearance(0.0, 180.0, 80.0, 90.0)
    }
}
