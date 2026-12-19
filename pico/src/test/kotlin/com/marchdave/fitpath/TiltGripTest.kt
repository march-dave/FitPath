package com.marchdave.fitpath

import kotlin.random.Random
import org.junit.Assert.*
import org.junit.Test

class TiltGripTest {
    @Test fun noisyLiftsStayAlignedThroughTheDoor() = with(Coach()) {
        select(Scene.CORNER)
        val random = Random(184)
        for (samples in listOf(24, 60, 90, 120, 180)) {
            for (drift in listOf(-.06f, .06f)) for (noise in listOf(.001f, .002f)) {
                reset()
                dragMode = DragMode.TILT_AND_TURN
                fun jitter() = (2 * random.nextFloat() - 1) * noise
                var x = jitter()
                var y = jitter()
                beginDrag()
                for (i in 1..samples) {
                    // Independent noise on absolute hand positions, not a random walk.
                    val nextX = drift * i / samples + jitter()
                    val nextY = -.8f * i / samples + jitter()
                    drag(nextX - x, nextY - y, 0f)
                    assertEquals(0.0, pose.turn, 0.0)
                    x = nextX
                    y = nextY
                }
                endDrag()
                assertEquals(90.0, pose.tilt, 0.0)
                dragMode = DragMode.MOVE
                beginDrag()
                drag(0f, 0f, -1.2f)
                assertEquals(5.0, gap, 1e-5)
                drag(0f, 0f, -.8f)
                endDrag()
                assertTrue(pose.z < 250 && !blocked)
            }
        }
    }

    @Test fun smallMotionsCancelAndChangingAxisDoesNotReplayEarlierDrift() = with(Coach()) {
        select(Scene.CORNER)
        dragMode = DragMode.TILT_AND_TURN
        beginDrag()
        repeat(20) {
            drag(.002f, -.001f, 0f)
            drag(-.002f, .001f, 0f)
        }
        assertFalse(manual)
        repeat(50) { drag(.0007f, -.01f, 0f) }
        assertEquals(0.0, pose.turn, 0.0)
        repeat(10) { drag(.01f, -.0006f, 0f) }
        endDrag()
        assertEquals(12.0, pose.turn, .01)
        assertEquals(60.0, pose.tilt, .4)
    }

    @Test fun slowDiagonalMotionRemainsAvailable() = with(Coach()) {
        select(Scene.CORNER)
        dragMode = DragMode.TILT_AND_TURN
        beginDrag()
        repeat(80) { drag(-.0025f, -.005f, 0f) }
        endDrag()
        assertEquals(-24.0, pose.turn, .001)
        assertEquals(48.0, pose.tilt, .001)
    }

    @Test fun releaseAlignsNearAxesOnlyAndCancelNeverSnaps() = with(Coach()) {
        select(Scene.CORNER)
        dragMode = DragMode.TILT_AND_TURN
        beginDrag()
        drag(0f, -.74f, 0f)
        cancelDrag()
        assertEquals(88.8, pose.tilt, .001)
        beginDrag()
        drag(-.02f, 0f, 0f)
        assertEquals(-2.4, pose.turn, .001)
        endDrag()
        assertEquals(0.0, pose.turn, 0.0)
        assertEquals(90.0, pose.tilt, 0.0)
        beginDrag()
        drag(.71f, 0f, 0f)
        endDrag()
        assertEquals(85.2, pose.turn, .001)
        beginDrag()
        drag(.025f, 0f, 0f)
        endDrag()
        assertEquals(90.0, pose.turn, 0.0)
    }

    @Test fun tiltButtonsUseTheSameCeilingCheckAndCanBackOut() =
        with(Coach(HomeDimensions(doorHeight = 180, ceiling = 190))) {
            select(Scene.HOME)
            dragMode = DragMode.TILT_AND_TURN
            repeat(3) { tiltBy(15) }
            assertEquals(45.0, pose.tilt, 0.0)
            assertFalse(blocked)
            tiltBy(15)
            assertTrue(pose.tilt in 47.0..48.0)
            assertEquals("Ceiling too low", actionTitle)
            repeat(4) { tiltBy(-15) }
            assertEquals(0.0, pose.tilt, 0.0)
            assertFalse(blocked)
        }
}
