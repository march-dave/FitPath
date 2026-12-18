package com.marchdave.fitpath

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

class RoomPlacementTest {
    private val coach = Coach()

    @Test fun movingAndResettingInRoomPreservesStudioPose() = with(coach) {
        drag(.2f, -.05f, 0f)
        turn(30)
        val studioPose = Triple(shiftX, shiftZ, yaw)
        studio = false
        assertTrue(room.editing)
        drag(-.3f, .1f, 0f)
        turn(30)
        placeSofa()
        val placed = room
        drag(.15f, 0f, 0f)
        assertNotEquals(placed, room)
        reset()
        assertEquals(placed, room)
        studio = true
        assertEquals(studioPose, Triple(shiftX, shiftZ, yaw))
    }

    @Test fun aTurnedAreaStaysFixedAndContainsAllFourCornersDuringDrag() = with(coach) {
        studio = false
        turn(-90)
        placeSofa()
        val fixed = room
        val bounds = requireNotNull(room.checked)
        drag(.03f, 0f, 0f)
        assertEquals(0.0, room.leftRight, 1e-6)
        assertEquals(.03, room.frontBack, 1e-6)
        for (dx in listOf(-4f, 4f)) for (dz in listOf(-4f, 4f)) {
            drag(dx, 0f, dz)
            assertEquals(fixed, room.copy(leftRight = 0.0, frontBack = 0.0))
            val a = Math.toRadians(room.yaw)
            for (x in listOf(-.9, .9)) for (z in listOf(-.4, .4)) {
                val u = room.leftRight + x * cos(a) + z * sin(a)
                val v = room.frontBack - x * sin(a) + z * cos(a)
                assertTrue(abs(u) <= bounds.width / 2 + 1e-9)
                assertTrue(abs(v) <= bounds.depth / 2 + 1e-9)
            }
            assertEquals(0.0, room.gap(spec), 1e-8)
        }
    }

    @Test fun halfTurnStopsAtFirstContactEvenThoughTheEndPoseFits() = with(coach) {
        studio = false
        editArea(AreaSize.COMPACT)
        placeSofa()
        val start = room
        for (degrees in listOf(-180f, 180f)) {
            val stopped = start.turn(spec, degrees)
            assertTrue(stopped.yaw * degrees < 0)
            assertTrue(abs(stopped.yaw) < 5)
            assertEquals(0.0, stopped.gap(spec), 1e-6)
        }
    }

    @Test fun fullTurnAreaAllowsEveryAngleOfTheLargestSofa() = with(coach) {
        studio = false
        size(230.0)
        dimension = Dimension.DEPTH
        resize(4)
        editArea(AreaSize.TURN)
        placeSofa()
        val start = room.yaw
        repeat(24) { step ->
            turn(15)
            assertEquals((start - (step + 1) * 15) % 360.0, room.yaw, 1e-6)
            assertTrue(room.gap(spec) > 0.0)
        }
    }

    @Test fun resizeKeepsTheCheckedBoundsUntilTheSofaOutgrowsThem() = with(coach) {
        studio = false
        editArea(AreaSize.COMPACT)
        placeSofa()
        val bounds = requireNotNull(room.checked)
        size(190.0)
        assertEquals(bounds, room.checked)
        assertEquals(0.0, room.gap(spec), 1e-8)
        size(200.0)
        assertTrue(room.editing)
        assertNull(room.checked)
    }

    @Test fun returningFromStudioOrARouteRequiresCheckingTheFloorAgain() = with(coach) {
        studio = false
        placeSofa()
        studio = true
        studio = false
        assertTrue(room.editing)
        placeSofa()
        assertFalse(room.editing)
        select(Scene.CORNER)
        select(Scene.SOFA)
        assertTrue(inRoom)
        assertTrue(room.editing)
    }
}
