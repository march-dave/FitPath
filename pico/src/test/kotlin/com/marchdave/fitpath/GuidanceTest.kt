package com.marchdave.fitpath

import fitpath.Phase
import fitpath.PivotPose
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.hypot

class GuidanceTest {
    private fun preview(): Coach = Coach().apply {
        select(Scene.CORNER)
        play(false)
        advance(8.0)
        assertTrue(blocked)
        assertTrue(suggestUpright)
        play(true)
        assertFalse(blocked)
        assertTrue(demonstrating)
        assertTrue(returning)
    }

    private fun rehearsal(): Coach = preview().apply {
        advance(2.5)
        assertTrue(demonstrating)
        assertEquals(Phase.LIFT, phase)
        advance(8.0)
        assertTrue(delivered)
        assertFalse(demonstrating)
        practice()
    }

    @Test fun minimumFollowsTheChosenCarryAndTheVerdictWaitsForCompletion() {
        with(Coach(HomeDimensions(door = 100, entry = 130, exit = 130))) {
            select(Scene.HOME)
            assertNull(guidedMinimum)
            play(false)
            advance(4.0)
            assertEquals("5.7 cm", guidedMinimum?.cm())
            assertNull(spareText)
            advance(4.0)
            assertTrue(gap > guidedMinimum!!)
            assertEquals("Fits! 5.7 cm to spare", actionTitle)
            play(true)
            assertTrue(returning)
            assertNull(guidedMinimum)
            assertNull(spareText)
            assertEquals("Back up to the start", actionTitle)
            advance(2.5)
            assertEquals("10.0 cm", guidedMinimum?.cm())
            advance(8.0)
            assertEquals("Fits! 10.0 cm to spare", actionTitle)
            report(true)
            assertNull(guidedMinimum)
        }
    }

    @Test fun playbackShowsDistanceThroughTheDoorEvenIfTiltWasSelected() = with(Coach()) {
        select(Scene.CORNER)
        dragMode = DragMode.TILT_AND_TURN
        assertTrue(turnHint)
        play(false)
        advance(2.0)
        assertEquals(Phase.ENTER, phase)
        assertFalse(turnHint)
        advance(6.0)
        play(true)
        assertTrue(returning)
        assertFalse(turnHint)
    }

    @Test fun manualDeliveryCannotClaimThePlannedClearance() = with(Coach()) {
        select(Scene.ELEVATOR)
        play(true)
        advance(5.0)
        assertEquals("Fits! 5.0 cm to spare", actionTitle)
        drag(.01f, 0f, 0f)
        assertTrue(manual && delivered)
        assertNull(guidedMinimum)
        assertNull(spareText)
        assertEquals("Delivered", actionTitle)
    }

    @Test fun flatAttemptDoesNotRevealTheLiftOrOfferAnImpossibleReplay() {
        with(Coach(HomeDimensions(doorHeight = 180))) {
            select(Scene.HOME)
            assertTrue(firstTry)
            assertNull(leadPose)
            play(false)
            advance(8.0)
            assertFalse(suggestUpright)
            practice()
            assertFalse(practicing)
            play(true)
            assertFalse(demonstrating)
            advance(2.5)
            advance(8.0)
            assertTrue(blocked)
            assertFalse(delivered)
            assertNull(guidedMinimum)
            assertNull(spareText)
        }
    }

    @Test fun previewPausesRewindsAndStartsItsLiftAtTheOriginalPose() = with(preview()) {
        advance(.5)
        play(false)
        val paused = pose
        advance(8.0)
        assertTrue(demonstrating)
        assertEquals(paused, pose)
        play(false)
        advance(2.0)
        assertTrue(demonstrating)
        assertEquals(0.0, pose.tilt, 0.0)
        assertTrue(pose.z > 315 + spec.length/2)
        advance(1.0)
        assertTrue(pose.tilt in 1.0..89.0)
        beginDrag()
        drag(0f, .01f, 0f)
        endDrag()
        assertTrue(manual)
        assertFalse(demonstrating)
        assertFalse(playing)
    }

    @Test fun eachGripReachesOneStepWithTheCameraHeldAndAnExactEndPose() = with(rehearsal()) {
        assertTrue(practicing)
        assertEquals("5.0 cm", guidedMinimum?.cm())
        assertNull(spareText)
        assertTrue(leadPose!!.tilt > 0.0)
        assertFalse(firstTry)
        val expected = route.practiceStops() + 1.0
        assertTrue(expected.containsAll(route.breaks))
        for (next in expected) {
            val held = view
            beginDrag()
            drag(0f, -4f, 0f)
            assertTrue(gripping)
            assertEquals(next, progress, 1e-10)
            assertEquals(held, view)
            if (phase == Phase.EXIT) {
                val projected = held.toStage(pose.x / 100, 0.0, pose.z / 100)
                assertTrue("Out of view at $next", projected.x / -projected.z in -.03.. .54)
            }
            assertEquals(route.sample(next).pose, pose)
            assertEquals(next < 1.0, releaseToContinue)
            assertTrue(gap > 0.0)
            endDrag()
            advanceView(2.0)
            assertFalse(gripping)
            assertFalse(releaseToContinue)
            assertEquals(followView(floorPlan, pose), view)
        }
        assertTrue(delivered)
        assertEquals("Fits! 5.0 cm to spare", actionTitle)
        assertNull(leadPose)
        assertEquals(90.0, pose.turn, .001)
        assertEquals(90.0, pose.tilt, .001)
        reset()
        assertFalse(spec.upright)
        assertFalse(practicing)
        assertTrue(firstTry)
    }

    @Test fun reverseGripAndCancelRespectThePreviousStepAndTheReport() = with(rehearsal()) {
        beginDrag()
        drag(0f,0f,-1f)
        endDrag()
        val lift = progress
        beginDrag()
        drag(.12f,0f,0f)
        assertTrue(progress > lift)
        drag(-1f,0f,0f)
        assertEquals(lift, progress, .0001)
        cancelDrag()
        assertFalse(gripping)
        report(true)
        drag(0f,-2f,0f)
        assertEquals(lift, progress, .0001)
        report(false)
        beginDrag()
        drag(0f,2f,0f)
        endDrag()
        assertEquals(0.0, progress, 0.0)
        select(Scene.ELEVATOR)
        assertNull(leadPose)
        assertFalse(practicing)
        assertFalse(demonstrating)
    }

    @Test fun tinyWrongWayFirstStrokeCannotLockThePreviousStep() = with(rehearsal()) {
        beginDrag()
        drag(0f, -1f, 0f)
        endDrag()
        val stop = progress
        beginDrag()
        drag(-.001f, 0f, 0f)
        drag(0f, .001f, 0f)
        assertEquals(stop, progress, 0.0)
        assertFalse(releaseToContinue)
        drag(0f, -.50f, 0f)
        assertEquals(route.practiceStops()[1], progress, 1e-10)
        assertTrue(releaseToContinue)
    }

    @Test fun slowGripsCountNetTravelAndForgetCancelledMotion() = with(rehearsal()) {
        beginDrag()
        repeat(6) {
            drag(-.009f, 0f, 0f)
            drag(.009f, 0f, 0f)
        }
        drag(0f, .014f, 0f)
        assertEquals(0.0, progress, 0.0)
        cancelDrag()
        beginDrag()
        repeat(7) { drag(0f, 0f, -.002f) }
        assertEquals(0.0, progress, 0.0)
        drag(0f, 0f, -.002f)
        assertEquals(.016 / 1.6, progress, 1e-8)
        drag(0f, 0f, -.001f)
        assertEquals(.017 / 1.6, progress, 1e-8)
    }

    @Test fun restartingPracticeKeepsTheCarryAndNeedsNoReplay() = with(rehearsal()) {
        val original = route
        val start = pose
        beginDrag()
        drag(0f, -2f, 0f)
        assertTrue(releaseToContinue)
        practice()
        assertTrue(practicing && spec.upright)
        assertSame(original, route)
        assertEquals(start, pose)
        assertFalse(gripping || playing || demonstrating || returning || releaseToContinue)
        assertNotNull(leadPose)
        beginDrag()
        drag(0f, -.16f, 0f)
        assertEquals(.1, progress, 1e-7)
    }

    @Test fun allRouteLightsAreSpacedOnTheSolverPathEvenWhenItStopsEarly() {
        for (scene in listOf(Scene.ELEVATOR,Scene.HOME,Scene.LOFT,Scene.CORNER)) {
            val coach = Coach(HomeDimensions(entry = 165, exit = 109))
            coach.select(scene)
            for (end in listOf(false,true)) {
                val plan = plan(coach.spec.copy(upright = end))
                val trail = plan.steps()
                assertTrue(trail.size <= STEP_COUNT)
                var previous: PivotPose = plan.sample(0.0).pose
                for (step in trail) {
                    val p = plan.sample(step.progress).pose
                    assertEquals(p.x / 100, step.x.toDouble(), 1e-5)
                    assertEquals(p.z / 100, step.z.toDouble(), 1e-5)
                    assertTrue(hypot(p.x-previous.x, p.z-previous.z) >= 40.0)
                    assertTrue(step.yaw.isFinite())
                    previous = p
                }
            }
        }
    }

    @Test fun replayRestartsThePreviewWithoutChangingTheSelectedCarry() = with(rehearsal()) {
        val original = route
        beginDrag()
        drag(0f, -.15f, 0f)
        assertTrue(leadPose!!.tilt <= 90.0)
        assertEquals(pose.z, leadPose!!.z, .1)
        endDrag()
        watchAgain()
        assertTrue(playing)
        assertTrue(demonstrating)
        assertFalse(practicing)
        assertTrue(spec.upright)
        assertSame(original, route)
        assertEquals(0.0, progress, 0.0)
    }

    @Test fun rearWallImpactAfterEntryCannotAlsoCountAsSuccess() = with(Coach()) {
        select(Scene.ELEVATOR)
        lift()
        drag(0f, 0f, -3.5f)
        assertTrue(blocked)
        assertFalse(delivered)
        drag(0f, 0f, .12f)
        assertFalse(blocked)
        assertTrue(delivered)
    }

    @Test fun tinyPositiveGapRemainsClearAndPracticeWorksFlat() {
        with(Coach(HomeDimensions(entry = 98, exit = 147))) {
            select(Scene.HOME)
            play(false)
            repeat(512) {
                advance(8.0 / 512)
                assertFalse(blocked)
            }
            assertTrue(delivered)
            assertEquals("Fits! < 0.01 cm to spare", actionTitle)
            practice()
            assertTrue(practicing)
            assertFalse(spec.upright)
            assertEquals(0.0, leadPose!!.tilt, .0001)
        }
    }
}
