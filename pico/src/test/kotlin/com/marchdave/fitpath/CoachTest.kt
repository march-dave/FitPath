package com.marchdave.fitpath

import fitpath.Obstacle
import org.junit.Assert.*
import org.junit.Test

class CoachTest {
    private val coach = Coach().apply { select(Scene.CORNER) }

    private fun Coach.finishPlayback() {
        assertTrue(playing)
        for (tick in 1..64) {
            advance(.17)
            if (route.fits) assertTrue("Contact at $progress", gap > 0.0)
            if (!playing) break
        }
        assertFalse(playing)
        assertEquals(1.0, progress, 0.0)
    }

    @Test fun sameSofaClearsTheBendOnlyOnEnd() = with(coach) {
        play(false)
        finishPlayback()
        assertEquals(Obstacle.CORNER, route.obstacle)
        assertEquals(0.0, gap, 1e-6)
        assertFalse(delivered)
        play(true)
        finishPlayback()
        assertEquals(180.0, spec.length, 0.0)
        assertEquals(90.0, pose.tilt, 1e-6)
        assertEquals(90.0, pose.turn, 1e-6)
        assertTrue(delivered)
    }

    @Test fun pausePreservesPoseAndReplayStartsAtHome() = with(coach) {
        val home = pose
        play(true)
        advance(2.0)
        val paused = pose
        assertNotEquals(home, paused)
        play(true)
        advance(20.0)
        assertFalse(playing)
        assertEquals(paused, pose)
        play(true)
        assertEquals(paused, pose)
        finishPlayback()
        play(true)
        assertEquals(home, pose)
        assertFalse(delivered)
    }

    @Test fun resizingStopsPlaybackAndReplansWithinBounds() = with(coach) {
        play(false)
        advance(1.0)
        size(80.0)
        assertFalse(playing)
        assertEquals(0.0, progress, 0.0)
        assertEquals(120.0, spec.length, 0.0)
        assertTrue(route.fits)
        size(300.0)
        assertEquals(230.0, spec.length, 0.0)
        assertFalse(route.fits)
    }

    @Test fun mouseDragTakesOverAtCurrentPoseAndResetReturnsHome() = with(coach) {
        val home = pose
        play(false)
        advance(1.0)
        val guided = pose
        drag(0f, -.01f, 0f)
        assertTrue(manual)
        assertFalse(playing)
        assertEquals(2.5, guided.z - pose.z, 1e-5)
        assertEquals(guided.x, pose.x, 1e-5)
        reset()
        assertFalse(manual)
        assertEquals(home, pose)
        assertEquals(0.0, progress, 0.0)
    }

    @Test fun broadsideDragStopsAtDoorAndCoachCanTakeOver() = with(coach) {
        turn(90)
        drag(0f, 0f, -2f)
        assertEquals(355.0, pose.z, .04)
        assertTrue(gap > 0.0)
        assertFalse(delivered)
        play(true)
        assertFalse(manual)
        finishPlayback()
        assertTrue(delivered)
    }

    @Test fun previewDragMovesAlongFloorAndResetRestoresPose() = with(coach) {
        select(Scene.SOFA)
        turn(375)
        assertEquals(-30f, yaw, 0f)
        drag(2f, -2f, 0f)
        assertEquals(.42f, shiftX, 0f)
        assertTrue(shiftZ < 0f)
        assertEquals(.433f, sofaY, 1e-5f)
        drag(-2f, 2f, 0f)
        assertEquals(-.42f, shiftX, 0f)
        assertEquals(.30f, shiftZ, 0f)
        assertEquals(.433f, sofaY, 1e-5f)
        reset()
        assertEquals(-15f, yaw, 0f)
        assertEquals(0f, shiftX, 0f)
        assertEquals(0f, shiftZ, 0f)
    }

    @Test fun changingHeightOrEnvironmentKeepsFeetOnTheSurface() = with(coach) {
        select(Scene.SOFA)
        dimension = Dimension.HEIGHT
        for (n in -5..5) {
            resize(if (n == -5) -5 else 1)
            drag(0f, 0f, -.08f)
            val depth = shiftZ
            for (useStudio in listOf(false, true)) {
                studio = useStudio
                val footY = sofaY - spec.height.toFloat() / 200f
                assertEquals(if (useStudio) .008f else 0f, footY, 1e-6f)
                assertEquals(depth, shiftZ, 0f)
            }
        }
    }

    @Test fun largestSofaStaysOnTheRugWhileTurning() = with(coach) {
        select(Scene.SOFA)
        size(230.0)
        dimension = Dimension.DEPTH
        resize(4)
        repeat(72) {
            drag(.5f, 0f, if (it % 2 == 0) 1f else -1f)
            turn(5)
            val radians = Math.toRadians(yaw.toDouble())
            for (x in listOf(-.80, .80)) for (z in listOf(-.32, .32)) {
                val foot = shiftZ - x * (230.0/180) * kotlin.math.sin(radians) +
                    z * (100.0/80) * kotlin.math.cos(radians)
                assertTrue(kotlin.math.abs(foot) + .025 < 1.13)
            }
        }
    }

    @Test fun switchingTheBackgroundPreservesTheRoute() = with(coach) {
        play(true)
        advance(4.0)
        val halfway = pose
        studio = false
        assertTrue(playing)
        assertEquals(halfway, pose)
        finishPlayback()
        assertTrue(delivered)
    }

    @Test fun elevatorRequiresUprightEntry() = with(coach) {
        select(Scene.ELEVATOR)
        play(false)
        finishPlayback()
        assertEquals(Obstacle.CABIN, route.obstacle)
        assertFalse(delivered)
        play(true)
        finishPlayback()
        assertTrue(delivered)
        assertEquals(-75.0, pose.z, 1e-6)
    }

    @Test fun surveyLoadsBothHallWidthsOnlyAfterConfirmation() = with(coach) {
        val original = spec
        measure()
        select(Scene.LOFT)
        measureSpan(1)
        mark(false)
        assertFalse(survey!!.measured)
        mark(true)
        assertEquals(140.0, survey!!.span.cm, 0.0)
        assertEquals(original, spec)
        assertFalse(route.fits)
        finishSurvey(true)
        assertEquals(Scene.LOFT, scene)
        assertEquals(original.copy(hall = 140.0, exitHall = 128.0), spec)
        play(false)
        finishPlayback()
        assertTrue(delivered)
    }

    @Test fun cancellingSurveyLeavesPausedMoveIntact() = with(coach) {
        play(false)
        advance(2.0)
        val last = pose
        measure()
        select(Scene.ELEVATOR)
        assertFalse(playing)
        assertEquals(Scene.ELEVATOR, visibleScene)
        assertEquals(listOf(90.0, 155.0, 150.0), survey!!.plan.spans.map { it.cm })
        finishSurvey(false)
        assertEquals(Scene.CORNER, visibleScene)
        assertEquals(last, pose)
        assertNull(survey)
    }

    @Test fun exactDoorWidthIsBlockedInEitherOrientation() = with(coach) {
        dimension = Dimension.DEPTH
        repeat(2) { resize(1) }
        assertEquals(90.0, spec.depth, 0.0)
        assertEquals(Obstacle.DOOR, route.obstacle)
        play(true)
        finishPlayback()
        assertEquals(Obstacle.DOOR, route.obstacle)
        assertFalse(delivered)
    }

    @Test fun switchingCarryReversesAlongTheSamePathBeforeLifting() = with(coach) {
        play(false)
        finishPlayback()
        val halfway = route.sample(.5).pose
        play(true)
        advance(1.25)
        assertTrue(returning)
        assertEquals(halfway, pose)
        advance(1.25)
        assertFalse(returning)
        assertEquals(0.0, pose.tilt, 0.0)
        assertTrue(spec.upright)
        finishPlayback()
        assertTrue(delivered)
    }
}
