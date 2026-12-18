package com.marchdave.fitpath

import fitpath.measureDistance
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs

class WalkViewTest {
    private val coach = Coach().apply { select(Scene.CORNER) }

    @Test fun followingKeepsTheFloorLevelAndCentimetresAtFullScale() {
        for (room in listOf(Scene.CORNER, Scene.LOFT, Scene.ELEVATOR)) {
            for (upright in listOf(false, true)) {
                coach.select(room)
                coach.play(upright)
                repeat(401) {
                    val view = coach.view
                    val floor = view.toStage(0.0, 0.0, 0.0)
                    val side = view.toStage(.90, 0.0, 0.0)
                    val lintel = view.toStage(.90, 2.10, 0.0)
                    assertEquals(0.0, floor.y, 0.0)
                    assertEquals(.90, measureDistance(floor, side), 1e-9)
                    assertEquals(2.10, measureDistance(side, lintel), 1e-9)
                    val (x, z) = view.toFloor(side.x - floor.x, side.z - floor.z)
                    assertEquals(.90, x, 1e-9)
                    assertEquals(0.0, z, 1e-9)
                    val center = view.toStage(coach.pose.x/100, 0.0, coach.pose.z/100)
                    assertTrue(center.z < -2.0)
                    assertTrue(abs(center.x / center.z) < .35)
                    assertTrue(view.openCorner in 0.0..1.0)
                    if (room == Scene.ELEVATOR) assertEquals(0.0, view.openCorner, 0.0)
                    if (room != Scene.ELEVATOR && view.z in 3.05..3.15) {
                        val offset = abs(view.x - coach.floorPlan.center / 100)
                        assertTrue("Eye intersects jamb at $view", offset < .45)
                    }
                    if (room != Scene.ELEVATOR && view.x >= 0 && view.z <= 3.05) {
                        assertEquals(1.0, view.openCorner, 1e-9)
                    }
                    coach.advance(.02)
                }
            }
        }
    }

    @Test fun cutawayRetainsContactAndOnlyHighlightsTheInnerCorner() = with(coach) {
        assertEquals(0.0, view.openCorner, 0.0)
        play(false)
        advance(8.0)
        assertTrue(view.openCorner > .9)
        assertEquals(0.0, cornerGap, 1e-6)
        assertFalse(delivered)
        reset()
        turn(90)
        drag(0f, 0f, -2f)
        assertTrue(gap < .1)
        assertTrue(cornerGap > 100.0)
    }

    @Test fun holdViewStaysFixedWhileChangingCarryThenFollowRejoinsTheSofa() = with(coach) {
        play(false)
        advance(8.0)
        follow(false)
        val locked = view
        play(true)
        advance(2.5)
        advance(1.0)
        assertTrue(spec.upright)
        assertEquals(locked, view)
        follow(true)
        assertNotEquals(locked, view)
        assertEquals(followView(floorPlan, pose), view)
        follow(false)
        select(Scene.ELEVATOR)
        assertTrue(following)
    }

    @Test fun singleGripTurnDoesNotTranslateAndStillHitsTheDoor() = with(coach) {
        val initial = pose
        turnByDrag = true
        drag(.25f, -.1f, -.02f)
        assertEquals(initial.copy(turn = 30.0), pose)
        drag(.5f, 0f, 0f)
        turnByDrag = false
        drag(0f, -1f, 0f)
        assertEquals(355.0, pose.z, .04)
        assertTrue(gap > 0.0)
        assertFalse(delivered)
    }

    @Test fun eachSurveyFramesBothMarkersAndPreservesTheMeasuredSpan() {
        for (room in listOf(Scene.CORNER, Scene.LOFT, Scene.ELEVATOR)) {
            val plan = RoomPlan(room)
            for ((index, span) in plan.spans.withIndex()) {
                val view = Survey(plan, index).view()
                val pair = listOf(span.start, span.end).map {
                    view.toStage(it.x / 100, it.y / 100, it.z / 100)
                }
                assertTrue(pair.all { it.z < -1.0 && abs(it.x / it.z) < .60 })
                assertEquals(span.cm, 100 * measureDistance(pair.first(), pair.last()), 1e-6)
            }
        }
    }
}
