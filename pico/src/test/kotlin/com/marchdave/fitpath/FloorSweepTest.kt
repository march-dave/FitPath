package com.marchdave.fitpath

import fitpath.PivotPose
import fitpath.PivotSpec
import fitpath.clearanceCm
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.atan2
import kotlin.math.hypot

class FloorSweepTest {
    @Test fun projectedBoxIncludesRaisedEndAndRotatesWithTheSofa() {
        val s = PivotSpec()
        fun print(turn: Double, tilt: Double) = FloorPrint(s, PivotPose(0.0, 0.0, turn, tilt))
        val flat = print(0.0, 0.0)
        assertEquals(40.0, flat.radiusX, 1e-8)
        assertEquals(90.0, flat.radiusZ, 1e-8)
        val diagonal = print(0.0, Math.toDegrees(atan2(s.height, s.length)))
        assertEquals(hypot(s.length, s.height), 2 * diagonal.radiusZ, 1e-8)
        val up = print(90.0, 90.0)
        assertEquals(42.5, up.radiusX, 1e-8)
        assertEquals(40.0, up.radiusZ, 1e-8)
    }

    @Test fun stopsAtContactReusesThePlanAndClearsItOnTakeover() = with(Coach()) {
        assertNull(sweep)
        select(Scene.CORNER)
        assertNull(sweep)
        play(false)
        val flat = requireNotNull(sweep)
        assertEquals(0.0, flat.pinch!!.gapCm, 0.0)
        assertEquals(route.sample(1.0).pose, flat.prints.last().pose)
        assertTrue(flat.prints.none { it.pose.x > 0.0 })
        advance(8.0)
        assertSame(flat, sweep)
        assertNull(pinchLabelPosition()) // Hand the marker over to the collision cue.
        play(true)
        assertNull(sweep)
        advance(2.5)
        val up = requireNotNull(sweep)
        assertNotSame(flat, up)
        assertEquals(5.0, up.pinch!!.gapCm, 0.0)
        assertNotNull(pinchLabelPosition())
        assertEquals(200.0, up.prints.last().pose.x, 1e-8)
        advance(8.0)
        assertSame(up, sweep)
        report(true)
        assertNull(sweep)
        report(false)
        practice()
        assertSame(up, sweep)
        turn(15)
        assertTrue(manual)
        assertNull(sweep)
        assertNull(guidedMinimum)
        reset()
        assertNull(sweep)
    }

    @Test fun newDimensionsAndScenesRebuildTheSweep() = with(Coach(HomeDimensions(entry = 121, exit = 121))) {
        for (room in listOf(Scene.CORNER, Scene.LOFT, Scene.HOME, Scene.ELEVATOR)) {
            select(room)
            play(false)
            val region = requireNotNull(sweep)
            val pinch = requireNotNull(region.pinch)
            assertEquals(clearanceCm(spec, pinch.pose), pinch.gapCm, 1e-7)
            for (print in region.prints) {
                assertTrue(print.pose.x - print.radiusX >= region.left)
                assertTrue(print.pose.x + print.radiusX <= region.left + region.width)
                assertTrue(print.pose.z - print.radiusZ >= region.back)
                assertTrue(print.pose.z + print.radiusZ <= region.back + region.depth)
            }
            size(150.0)
            assertNull(sweep)
            play(false)
            assertNotSame(region, sweep)
            size(180.0)
        }
    }

    @Test fun diagonalGripTiltsAndTurnsWithoutChangingTheFloorPosition() = with(Coach()) {
        select(Scene.CORNER)
        val start = pose
        dragMode = DragMode.TILT_AND_TURN
        beginDrag()
        drag(.25f, -.125f, .01f)
        assertEquals(start.copy(turn = 30.0, tilt = 15.0), pose)
        drag(.001f, -1f, 0f)
        assertEquals(start.copy(turn = 30.0, tilt = 90.0), pose)
        drag(-.125f, .001f, 0f)
        assertEquals(start.copy(turn = 15.0, tilt = 90.0), pose)
        drag(0f, 1f, 0f)
        assertEquals(0.0, pose.tilt, 0.0)
        endDrag()
        reset()
        assertFalse(tiltByDrag)
        assertFalse(turnByDrag)
    }

    @Test fun combinedDragCannotSkipTheHighPointOfALift() =
        with(Coach(HomeDimensions(doorHeight = 180, ceiling = 190))) {
            select(Scene.HOME)
            dragMode = DragMode.TILT_AND_TURN
            beginDrag()
            drag(.5f, -.75f, 0f)
            endDrag()
            assertTrue(pose.turn > 0)
            assertTrue(pose.tilt in 1.0..65.0)
            assertTrue(gap > 0.0)
            assertTrue(blocked)
            assertNull(sweep)
            assertNull(spareText)
        }
}
