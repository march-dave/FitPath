package com.marchdave.fitpath

import fitpath.PivotPose
import fitpath.PivotSpec
import fitpath.measureDistance
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

class DragViewTest {
    @Test fun aHalfMetrePushMovesOnlyTheSofaUntilRelease() {
        for (scene in listOf(Scene.CORNER, Scene.HOME, Scene.LOFT, Scene.ELEVATOR)) {
            val coach = Coach().apply { select(scene) }
            with(coach) {
                val initial = view
                val sofa = initial.toStage(pose.x / 100, 0.0, pose.z / 100)
                beginDrag()
                repeat(5) {
                    drag(0f, 0f, -.1f)
                    advanceView(.1)
                    assertEquals(initial, view)
                }
                assertTrue(following)
                val moved = view.toStage(pose.x / 100, 0.0, pose.z / 100)
                assertEquals(.5, measureDistance(sofa, moved), 1e-6)
                endDrag()
                assertTrue(recentering)
                assertEquals(initial, view)
                val final = followView(floorPlan, pose)
                advanceView(.1)
                assertTrue(view.z > final.z && view.z < initial.z)
                advanceView(2.0)
                assertFalse(recentering)
                assertEquals(final, view)
            }
        }
    }

    @Test fun regrabbingDuringAnEaseFreezesTheDisplayedViewAndCancelResumesFollow() = with(Coach()) {
        select(Scene.CORNER)
        play(false)
        advance(.5)
        beginDrag()
        assertFalse(playing)
        drag(0f, 0f, -.4f)
        endDrag()
        advanceView(.15)
        val midway = view
        beginDrag()
        assertFalse(recentering)
        drag(0f, 0f, -.15f)
        advanceView(1.0)
        assertEquals(midway, view)
        cancelDrag()
        assertTrue(recentering)
        advanceView(2.0)
        assertEquals(followView(floorPlan, pose), view)
    }

    @Test fun holdViewWinsDuringDragAndDuringRecentering() = with(Coach()) {
        select(Scene.HOME)
        beginDrag()
        drag(0f, 0f, -.5f)
        endDrag()
        advanceView(.1)
        val held = view
        follow(false)
        assertFalse(recentering)
        beginDrag()
        drag(0f, 0f, -.5f)
        endDrag()
        advanceView(2.0)
        assertEquals(held, view)
        assertFalse(following)
        follow(true)
        assertEquals(followView(floorPlan, pose), view)
    }

    @Test fun aLongPushKeepsTheViewerInsideTheDoorDuringCatchUp() = with(Coach()) {
        select(Scene.CORNER)
        val initial = view
        beginDrag()
        drag(0f, 0f, -4.25f)
        assertEquals(initial, view)
        endDrag()
        var crossed = false
        repeat(400) {
            advanceView(.005)
            if (view.z in 3.05..3.15) {
                crossed = true
                assertTrue(abs(view.x - floorPlan.center / 100) < floorPlan.width / 200)
            }
        }
        assertTrue(crossed)
        assertEquals(followView(floorPlan, pose), view)
        assertFalse(recentering)
    }

    @Test fun switchingRoomsClearsAnUnfinishedDragOrEase() = with(Coach()) {
        select(Scene.CORNER)
        beginDrag()
        drag(0f, 0f, -.5f)
        select(Scene.ELEVATOR)
        endDrag()
        assertFalse(recentering)
        assertEquals(followView(floorPlan, pose), view)
        beginDrag()
        drag(0f, 0f, -.4f)
        endDrag()
        assertTrue(recentering)
        reset()
        assertFalse(recentering)
        assertEquals(followView(floorPlan, pose), view)
    }

    @Test fun cancellingATutorialGripDoesNotCountAsReleasingTheSofa() = with(Coach(offerTutorial = true)) {
        beginDrag()
        drag(.10f, 0f, 0f)
        cancelDrag()
        assertEquals(Lesson.MOVE, lesson)
        assertFalse(recentering)
        beginDrag()
        drag(.10f, 0f, 0f)
        endDrag()
        assertEquals(Lesson.ROTATE, lesson)
    }

    private fun WalkView.panelEdge(side: Int): Pair<Double, Double> {
        val yaw = Math.toRadians(ROUTE_PANEL_YAW.toDouble())
        val edge = side * PANEL_WIDTH_METRES * ROUTE_PANEL_SCALE / 2.0
        val (dx, dz) = toFloor(ROUTE_PANEL_X + edge * cos(yaw), ROUTE_PANEL_Z - edge * sin(yaw))
        return x + dx to z + dz
    }

    @Test fun fixedPanelClearsTheJambAndLeftWallDuringTheGuidedTurn() {
        for (width in listOf(61, 80, 81, 82, 84, 86, 88, 90, 100, 110)) {
            val dims = HomeDimensions(door = width, entry = maxOf(width, 80), exit = 150)
            val room = RoomPlan(Scene.HOME, dims)
            val sofa = room.applyTo(PivotSpec(depth = if (width > 80) 80.0 else 60.0))
            val left = (room.center - width / 2.0) / 100
            val right = (room.center + width / 2.0) / 100
            for (upright in listOf(false, true)) {
                val route = plan(sofa.copy(upright = upright))
                var crossing = false
                for (frame in 0..800) {
                    val view = followView(room, route.sample(frame / 800.0).pose)
                    val (edgeX, edgeZ) = view.panelEdge(-1)
                    if (edgeZ > 3.15) continue
                    assertTrue(edgeX >= -room.entry / 100 + .019)
                    if (view.z < 3.05) continue
                    crossing = true
                    assertTrue("door=$width at $view", edgeX >= left + .019)
                    assertTrue(view.x < right)
                    assertTrue(view.panelEdge(1).first < right)
                }
                assertTrue("The panel must cross the frame at $width cm", crossing)
            }
        }
    }

    @Test fun evenTheSmallestDoorLeavesRoomForTheViewerAndPanel() {
        // An 80 cm deep sofa stops before a 60 cm door, so probe the camera
        // positions separately, including an off-centre follow target.
        val room = RoomPlan(Scene.HOME, HomeDimensions(door = 60, entry = 200))
        for (z in 0..130) {
            val view = followView(room, PivotPose(room.center - 30, z.toDouble()))
            if (view.z in 3.05..3.15) assertTrue(view.x < -.70)
            if (view.panelEdge(-1).second <= 3.15) assertTrue(view.panelEdge(-1).first >= -1.281)
        }
    }

    @Test fun narrowSurveysPreserveTheSpanAndKeepThePanelInsideTheHall() {
        for (width in 80..100) {
            for (index in 1..2) {
                val dims = if (index == 1) HomeDimensions(door = 80, entry = width)
                    else HomeDimensions(exit = width)
                val survey = Survey(RoomPlan(Scene.HOME, dims), index)
                val view = survey.view()
                for (side in listOf(-1, 1)) {
                    val (x, z) = view.panelEdge(side)
                    val coordinate = if (index == 1) x else z
                    assertTrue("width=$width index=$index", coordinate in (-width / 100.0)..0.0)
                    val pin = survey.pinPosition(side < 0, view)
                    val (right, depth) = view.toFloor(pin.x, pin.z)
                    val centre = if (index == 1) view.x + right else view.z + depth
                    val radius = PIN_WIDTH_METRES / 2
                    assertTrue(centre - radius >= -width / 100.0 && centre + radius <= 0.0)
                }
                val marks = listOf(survey.span.start, survey.span.end).map {
                    view.toStage(it.x / 100, it.y / 100, it.z / 100)
                }
                assertTrue(marks.all { it.z < -1 && abs(it.x / it.z) < .60 })
                assertEquals(width.toDouble(), measureDistance(marks.first(), marks.last()) * 100, 1e-8)
            }
        }
    }
}
