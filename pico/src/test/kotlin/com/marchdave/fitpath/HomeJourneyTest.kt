package com.marchdave.fitpath

import fitpath.Obstacle
import org.junit.Assert.*
import org.junit.Test

class HomeJourneyTest {
    private val saved = HomeDimensions(door = 94, doorHeight = 193, entry = 134, exit = 116, ceiling = 216)

    @Test fun savedDimensionsRoundTripAndRejectCorruptOrImpossiblePlans() {
        assertEquals(saved, HomeDimensions.decode(saved.encode()))
        val invalid = listOf(null, "", "94,193,134,116", "94,193,134,116,216,1",
            "94,193,unknown,116,216", "94,193,90,116,216", "94,193,134,116,202",
            "59,193,134,116,216", "94,169,134,116,216", "94,193,201,116,216",
            "94,193,134,79,216", "94,193,134,116,351")
        for (text in invalid) assertEquals(text, HomeDimensions(), HomeDimensions.decode(text))
        val limits = HomeDimensions(door = 150, entry = 150, exit = 80, doorHeight = 180, ceiling = 190)
        assertEquals(limits, HomeDimensions.decode(limits.encode()))
    }

    @Test fun tutorialWaitsForDragReleaseThenTurnsBeforeTryingFlat() = with(Coach(offerTutorial = true)) {
        assertFalse(tutorialCompleted)
        turn(15)
        assertEquals(-15f, yaw, 0f)
        drag(.01f, 0f, 0f)
        endDrag()
        assertEquals(Lesson.MOVE, lesson)
        drag(.05f, 0f, 0f)
        assertEquals(Lesson.MOVE, lesson)
        endDrag()
        assertEquals(Lesson.ROTATE, lesson)
        assertTrue(turnByDrag)
        drag(.02f, 0f, 0f)
        assertEquals(Lesson.ROTATE, lesson)
        drag(.10f, 0f, 0f)
        assertEquals(Lesson.DOOR, lesson)
        finishTutorial(true)
        assertNull(lesson)
        assertTrue(tutorialCompleted)
        assertEquals(Scene.CORNER, scene)
        assertTrue(playing)
        assertFalse(spec.upright)
        assertFalse(turnByDrag)
        assertFalse(suggestUpright)
    }

    @Test fun tutorialCanBeSkippedAndReplayedWithSavedPreferences() {
        val first = Coach(offerTutorial = true)
        first.finishTutorial(false)
        assertTrue(first.tutorialCompleted)
        assertEquals(Scene.SOFA, first.scene)
        assertFalse(first.playing)
        with(Coach(saved, !first.tutorialCompleted, soundOff = true)) {
            assertNull(lesson)
            studio = false
            startTutorial()
            assertTrue(studio)
            assertEquals(Lesson.MOVE, lesson)
            finishTutorial(false)
            assertTrue(muted)
            assertEquals(saved, this.home)
        }
    }

    @Test fun lTurnOffersUprightOnlyAfterFlatStopsAndResetRestoresTheQuestion() = with(Coach()) {
        select(Scene.CORNER)
        assertTrue(firstTry)
        assertFalse(suggestUpright)
        play(false)
        advance(4.0)
        assertFalse(firstTry)
        assertFalse(suggestUpright)
        advance(4.0)
        assertTrue(suggestUpright)
        assertTrue(cornerContact)
        play(true)
        assertFalse(suggestUpright)
        advance(2.5)
        advance(8.0)
        assertTrue(delivered)
        reset()
        assertTrue(firstTry)
        assertFalse(spec.upright)
        assertFalse(suggestUpright)
    }

    @Test fun coachDoesNotSuggestAnImpossibleLiftOrDoorPassage() {
        for (dimensions in listOf(saved.copy(doorHeight = 180, entry = 115),
            saved.copy(doorHeight = 185, ceiling = 195, entry = 115))) {
            with(Coach(dimensions)) {
                select(Scene.HOME)
                play(false)
                advance(8.0)
                assertEquals(Obstacle.CORNER, route.obstacle)
                assertFalse(suggestUpright)
                play(true)
                assertTrue(returning)
                advance(2.5)
                assertEquals(if (dimensions.doorHeight == 180) Obstacle.DOOR else Obstacle.CEILING,
                    route.obstacle)
            }
        }
    }

    @Test fun reportPausesMovementAndCanRestartOrReverseTheCarry() = with(Coach()) {
        select(Scene.CORNER)
        play(false)
        advance(4.0)
        val halfway = pose
        report(true)
        assertTrue(controlsLocked)
        drag(0f, 0f, -.4f)
        turn(15)
        advance(4.0)
        assertFalse(playing)
        assertFalse(manual)
        assertEquals(halfway, pose)
        playReport(false)
        assertFalse(controlsLocked)
        assertTrue(playing)
        assertEquals(0.0, progress, 0.0)
        advance(8.0)
        report(true)
        playReport(true)
        assertFalse(reportOpen)
        assertTrue(returning)
        advance(2.5)
        advance(8.0)
        assertTrue(delivered)
    }

    @Test fun cancellingAnInvalidEditPreservesTheLastPreviewAndOriginalMove() = with(Coach(saved)) {
        select(Scene.LOFT)
        play(false)
        advance(1.0)
        val original = spec
        val last = pose
        openHome()
        assertTrue(controlsLocked)
        assertFalse(playing)
        assertEquals(Scene.HOME, visibleScene)
        changeHome(saved.with(HomeField.DOOR, 100))
        assertEquals(100.0, visiblePlan.width, 0.0)
        changeHome(saved.with(HomeField.DOOR, 140))
        finishHome(true)
        assertNotNull(draft?.problem)
        assertEquals(100.0, visiblePlan.width, 0.0)
        assertEquals(original, spec)
        finishHome(false)
        assertEquals(Scene.LOFT, visibleScene)
        assertEquals(last, pose)
        assertEquals(saved, home)
        assertFalse(controlsLocked)
    }

    @Test fun changingBothHallWidthsByOneCentimetreReplansTheSameSofa() = with(Coach()) {
        openHome()
        changeHome(HomeDimensions(entry = 120, exit = 120))
        finishHome(true)
        assertEquals(Scene.HOME, scene)
        assertEquals(Obstacle.CORNER, route.obstacle)
        val tight = spec
        openHome()
        changeHome(home.with(HomeField.ENTRY, 121).with(HomeField.EXIT, 121))
        assertEquals(121.0, visiblePlan.entry, 0.0)
        assertEquals(121.0, visiblePlan.exit, 0.0)
        assertEquals(tight, spec)
        finishHome(true)
        assertEquals(tight.copy(hall = 121.0, exitHall = 121.0), spec)
        assertTrue(route.fits)
        assertEquals(.46385, route.minimumGap!!, .0001)
        play(false)
        advance(8.0)
        assertTrue(delivered)
        assertFalse(suggestUpright)
    }

    @Test fun surveyRestoresAllCustomDimensionsAfterSwitchingToPresets() = with(Coach(saved)) {
        select(Scene.HOME)
        val custom = spec
        assertEquals(193.0, custom.doorHeight, 0.0)
        assertEquals(216.0, custom.ceilingHeight, 0.0)
        for (preset in listOf(Scene.CORNER, Scene.LOFT, Scene.ELEVATOR)) {
            select(preset)
            assertEquals(210.0, spec.doorHeight, 0.0)
            assertEquals(260.0, spec.ceilingHeight, 0.0)
            measure()
            select(Scene.HOME)
            for ((i, cm) in listOf(94.0, 134.0, 116.0).withIndex()) {
                measureSpan(i)
                assertFalse(survey!!.measured)
                mark(true)
                mark(false)
                assertTrue(survey!!.measured)
                assertEquals(cm, survey!!.span.cm, 0.0)
            }
            finishSurvey(true)
            assertEquals(Scene.HOME, scene)
            assertEquals(custom, spec)
        }
    }

    @Test fun aSubMillimetreGapIsNotShownAsContactOnTheGuidedRoute() {
        val coach = Coach(HomeDimensions(entry = 98, exit = 147))
        coach.select(Scene.HOME)
        assertTrue(coach.route.fits)
        val gap = coach.route.minimumGap!!
        assertTrue(gap > 0 && gap < .01)
        assertEquals("< 0.01 cm", gap.cm())
        assertEquals("0.0 cm", 0.0.cm())
        coach.play(false)
        repeat(256) {
            coach.advance(8.0 / 256)
            assertFalse(coach.cornerContact)
        }
        assertTrue(coach.delivered)
    }
}
