package fitpath

import kotlin.math.atan2
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ClearanceTest {
    private val corner = PivotSpec()
    private val elevator = PivotSpec(place = Place.ELEVATOR)

    @Test fun jambDistanceIncludesApproachAndBothSides() {
        // A 5 cm side gap and 12 cm forward gap make a 13 cm diagonal.
        assertEquals(13.0, clearanceCm(corner, PivotPose(-57.5, 417.0)), 1e-7)
        assertEquals(5.0, clearanceCm(corner, PivotPose(-57.5, 310.0)), 1e-7)
        for (sign in listOf(-1, 1)) {
            assertEquals(2.0, clearanceCm(corner, PivotPose(-57.5 + sign * 3, 310.0)), 1e-7)
            assertEquals(0.0, clearanceCm(corner, PivotPose(-57.5 + sign * 7, 310.0)), 0.0)
        }
    }

    @Test fun unequalHallsUseTheirOwnWallLocations() {
        val s = PivotSpec(hall = 125.0, exitHall = 100.0)
        assertEquals(22.5, clearanceCm(s, PivotPose(-62.5, 150.0)), 1e-7)
        assertEquals(10.0, clearanceCm(s, PivotPose(200.0, -50.0, 90.0)), 1e-7)
        assertEquals(2.0, clearanceCm(s, PivotPose(200.0, -58.0, 90.0)), 1e-7)
    }

    @Test fun nearestPointCanBeMidwayAlongASlantedEdge() {
        val s = corner.copy(length = 120.0)
        for (gap in listOf(2.5, 0.0, -1.0)) {
            val center = -(s.depth / 2 + gap) / sqrt(2.0)
            val actual = clearanceCm(s, PivotPose(center, center, 45.0))
            assertEquals(maxOf(gap, 0.0), actual, 1e-7)
        }
    }

    @Test fun liftingChecksTheCeilingThenTheLintel() {
        val s = corner.copy(length = 240.0, height = 100.0, upright = true)
        val lift = Math.toDegrees(atan2(240.0, 100.0))
        assertEquals(0.0, clearanceCm(s, PivotPose(-57.5, 510.0, tilt = lift)), 0.0)
        // A 3 cm overhead gap and 4 cm forward gap to the lintel.
        val upright = corner.copy(length = 207.0, upright = true)
        assertEquals(5.0, clearanceCm(upright, PivotPose(-57.5, 361.5, tilt = 90.0)), 1e-7)
        assertEquals(3.0, clearanceCm(upright, PivotPose(-57.5, 310.0, tilt = 90.0)), 1e-7)
    }

    @Test fun elevatorGapChecksSidesRearWallAndLowerCeiling() {
        val center = PivotPose(0.0, -75.0, tilt = 90.0)
        assertEquals(32.5, clearanceCm(elevator, center), 1e-7)
        assertEquals(17.0, clearanceCm(elevator.copy(cabinWidth = 114.0), center), 1e-7)
        assertEquals(4.0, clearanceCm(elevator.copy(length = 226.0), center), 1e-7)
        assertEquals(0.0, clearanceCm(elevator, center.copy(z = -112.0)), 0.0)
    }

    @Test fun liveGapMatchesTheRouteStopInBothScenes() {
        for (s in listOf(corner, corner.copy(upright = true), corner.copy(length = 150.0),
            corner.copy(door = 75.0), corner.copy(exitHall = 98.0), corner.copy(hall = 142.0),
            elevator, elevator.copy(upright = true), elevator.copy(length = 210.0, upright = true),
            elevator.copy(length = 240.0, height = 105.0, upright = true))) {
            val route = if (s.place == Place.CORNER) planCorner(s) else planElevator(s)
            for (i in 0..200) {
                val pose = route.sample(i / 200.0).pose
                val gap = clearanceCm(s, pose)
                if (i == 200 && !route.fits) assertEquals(s.toString(), 0.0, gap, 0.0)
                else assertTrue("Unexpected contact for $s at $pose", gap > 0.0)
            }
        }
    }
}
