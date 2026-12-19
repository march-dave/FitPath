package fitpath

import org.junit.Assert.*
import org.junit.Test

class FreeMoveTest {
    @Test fun dragRotateAndResetUseTheOriginalSofa() {
        val move = FreeMove(PivotSpec(upright = true))
        val home = move.pose
        assertEquals(0.0, home.tilt, 0.0)
        val target = home.copy(x = home.x - 20, z = 465.0, turn = -125.0)
        assertFalse(move.moveTo(target))
        assertEquals(target, move.pose)
        assertFalse(move.delivered)
        assertFalse(move.moveTo(target.copy(turn = 118.0)))
        move.reset()
        assertEquals(home, move.pose)
    }

    @Test fun doorwayCannotBeSkippedAndBackingOutIsImmediate() {
        val move = FreeMove(PivotSpec())
        val home = move.pose
        assertFalse(move.moveTo(home.copy(turn = 90.0)))
        assertTrue(move.moveTo(move.pose.copy(z = -50.0)))
        assertEquals(355.0, move.pose.z, .04)
        assertTrue(move.gap in 0.0..0.04)
        assertFalse(move.delivered)
        assertFalse(move.moveTo(move.pose.copy(z = home.z)))
        assertFalse(move.moveTo(home))
        assertFalse(move.moveTo(home.copy(z = 397.0)))
        assertEquals(5.0, move.gap, 1e-6)
        // Rotating by 180 degrees has the same final footprint, but the
        // intervening poses are too wide to fit between the jambs.
        assertTrue(move.moveTo(move.pose.copy(turn = -180.0)))
        assertTrue(move.pose.turn in -4.0..-2.0)
        assertFalse(move.moveTo(move.pose.copy(turn = 0.0)))
    }

    @Test fun releaseLeavesThePoseAndGapIntactIfStraighteningWouldClipTheJamb() {
        val move = FreeMove(PivotSpec())
        val angled = move.pose.copy(x = move.pose.x + 6, turn = 2.5, tilt = 90.0)
        assertFalse(move.moveTo(angled))
        val atDoor = angled.copy(z = 357.0)
        assertFalse(move.moveTo(atDoor))
        val gap = move.gap
        assertTrue(gap > .1)
        assertEquals(0.0, clearanceCm(move.spec, atDoor.copy(turn = 0.0)), 1e-9)
        move.alignOnRelease()
        assertEquals(atDoor, move.pose)
        assertEquals(gap, move.gap, 0.0)
    }

    @Test fun uprightQuarterTurnNeedsAnInwardShiftAtThe115cmBend() {
        val move = FreeMove(PivotSpec())
        val center = move.pose.copy(z = -57.5, tilt = 90.0)
        assertFalse(move.moveTo(move.pose.copy(tilt = 90.0)))
        assertFalse(move.moveTo(center))
        assertTrue(move.moveTo(center.copy(turn = 90.0)))
        assertEquals(33.4, move.pose.turn, .2)
        assertFalse(move.moveTo(center))
        val offset = 5.0 / kotlin.math.sqrt(2.0)
        val inward = center.copy(x = center.x + offset, z = center.z + offset)
        assertFalse(move.moveTo(inward))
        assertFalse(move.moveTo(inward.copy(turn = 90.0)))
        assertEquals(90.0, move.pose.turn, 0.0)
    }

    @Test fun obliqueDragSlidesAlongTheJambThenTheHallWall() {
        val move = FreeMove(PivotSpec())
        assertFalse(move.moveTo(move.pose.copy(z = 320.0)))
        assertTrue(move.moveTo(move.pose.copy(x = 20.0, z = 145.0)))
        assertEquals(145.0, move.pose.z, .04)
        assertEquals(-40.0, move.pose.x, .04)
        assertTrue(clearanceCm(move.spec, move.pose) > 0)
        assertFalse(move.moveTo(move.pose.copy(x = -57.5)))
    }

    @Test fun anIntermediateCeilingContactStopsTheLift() {
        val move = FreeMove(PivotSpec(length = 240.0, height = 100.0))
        val home = move.pose
        assertTrue(move.moveTo(home.copy(tilt = 90.0)))
        assertTrue(move.pose.tilt in 66.0..68.0)
        assertTrue(move.gap in 0.0..0.04)
        assertFalse(move.moveTo(home))
        assertTrue(move.moveTo(home.copy(tilt = -35.0)))
        assertEquals(0.0, move.pose.tilt, 0.0)
    }

    @Test fun foyerEdgesAndCabinWallAreSolid() {
        for (scene in Place.entries) {
            val move = FreeMove(PivotSpec(place = scene))
            val home = move.pose
            val corner = scene == Place.CORNER
            assertTrue(move.moveTo(home.copy(x = -9999.0, z = 9999.0)))
            assertEquals(if (corner) 552.0 else 251.0, move.pose.z, .04)
            assertEquals(home.x - (if (corner) 230 else 210), move.pose.x, .04)
            assertFalse(move.delivered)
            assertTrue(move.moveTo(move.pose.copy(z = -999.0)))
            assertEquals(if (corner) 405.0 else 100.0, move.pose.z, .04)
            move.reset()
            assertTrue(move.moveTo(home.copy(z = -999.0)))
            assertEquals(if (corner) -25.0 else -60.0, move.pose.z, .04)
            assertFalse(move.delivered)
        }
    }

    @Test fun onlyACompleteArrivalCounts() {
        val upright = FreeMove(PivotSpec())
        assertFalse(upright.moveTo(upright.pose.copy(tilt = 90.0)))
        assertFalse(upright.moveTo(upright.pose.copy(z = -57.5)))
        assertFalse(upright.moveTo(upright.pose.copy(x = 39.0)))
        assertFalse(upright.delivered)
        assertFalse(upright.moveTo(upright.pose.copy(x = 41.0)))
        assertTrue(upright.delivered)
        assertTrue(upright.moveTo(upright.pose.copy(x = 550.0)))
        assertEquals(381.0, upright.pose.x, .04)
        assertFalse(upright.moveTo(upright.pose.copy(x = 0.0)))
        assertFalse(upright.delivered)

        val elevator = FreeMove(PivotSpec(place = Place.ELEVATOR))
        assertFalse(elevator.moveTo(elevator.pose.copy(tilt = 90.0)))
        assertFalse(elevator.moveTo(elevator.pose.copy(z = -42.0)))
        assertFalse(elevator.delivered)
        assertFalse(elevator.moveTo(elevator.pose.copy(z = -43.0)))
        assertTrue(elevator.delivered)
    }

    @Test fun guidedPathsCanBeReproducedOneFrameAtATime() {
        for (s in listOf(PivotSpec(upright = true), PivotSpec(length = 150.0),
            PivotSpec(hall = 140.0, exitHall = 128.0), PivotSpec(hall = 150.0, exitHall = 100.0),
            PivotSpec(place = Place.ELEVATOR, upright = true),
            PivotSpec(place = Place.ELEVATOR, length = 140.0))) {
            val move = FreeMove(s)
            val path = if (s.place == Place.CORNER) planCorner(s) else planElevator(s)
            assertTrue(path.fits)
            for (i in 0..500) {
                val p = path.sample(i / 500.0).pose
                assertFalse("Blocked in $s at $p", move.moveTo(p))
                assertEquals(p, move.pose)
                assertTrue(move.gap > 0.0)
            }
            assertTrue(move.delivered)
        }
    }

    @Test fun malformedTrackingDataCannotCorruptTheLastGoodPose() {
        val move = FreeMove(PivotSpec())
        val pose = move.pose
        assertTrue(move.moveTo(pose.copy(z = Double.NaN)))
        assertTrue(move.moveTo(pose.copy(turn = Double.POSITIVE_INFINITY)))
        assertEquals(pose, move.pose)
    }
}
