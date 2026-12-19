package com.marchdave.fitpath

import fitpath.Obstacle
import org.junit.Assert.*
import org.junit.Test

class ContactLabelTest {
    @Test fun manualLiftUnderLowCeilingExplainsTheStop() =
        with(Coach(HomeDimensions(doorHeight = 180, ceiling = 190))) {
            select(Scene.HOME)
            assertEquals(Obstacle.CORNER, route.obstacle)
            lift()
            assertTrue(manual && blocked)
            assertTrue(pose.tilt in 47.0..48.0)
            assertEquals("Ceiling too low", actionTitle)
            assertEquals("Ceiling", contactCue)
            lift()
            assertFalse(blocked)
            assertNull(contactObstacle)
        }

    @Test fun uprightSofaCanHitTheDoorFrameBelowAHighCeiling() =
        with(Coach(HomeDimensions(doorHeight = 175))) {
            select(Scene.HOME)
            lift()
            assertEquals(90.0, pose.tilt, 0.0)
            drag(0f, 0f, -2f)
            assertTrue(manual && blocked)
            assertEquals("Blocked at the door", actionTitle)
            assertEquals("Door", contactCue)
        }

    @Test fun manualSideAndRearContactsDifferFromThePlannedCorner() = with(Coach()) {
        select(Scene.CORNER)
        turn(90)
        drag(0f, 0f, -2f)
        assertEquals("Door", contactCue)
        reset()
        drag(0f, 0f, -5f)
        assertEquals("At the wall", actionTitle)
        assertEquals("Wall", contactCue)
        reset()
        play(false)
        advance(8.0)
        assertEquals("Blocked at the turn", actionTitle)
        assertEquals("Corner", contactCue)
    }

    @Test fun anglesWrapForDisplayOnly() = with(Coach()) {
        select(Scene.CORNER)
        repeat(3) { turn(144) }
        assertEquals(432.0, pose.turn, 1e-7)
        assertEquals("72°", pose.turn.angleText())
        assertEquals("-72°", (-432.0).angleText())
        assertEquals("0°", (-0.4).angleText())
        assertEquals("0°", 359.9.angleText())
        assertEquals("180°", (-180.0).angleText())
    }
}
