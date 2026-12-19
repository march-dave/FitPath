package com.marchdave.fitpath

import fitpath.Point3
import fitpath.measureDistance
import org.junit.Assert.*
import org.junit.Test

class CushionsTest {
    private val coach = Coach().apply {
        select(Scene.CORNER)
        dragMode = DragMode.TILT_AND_TURN
    }
    private val pair = coach.cushions
    private val gold = pair.items[0]
    private val stripe = pair.items[1]
    private val hits = mutableListOf<Pair<Point3, Double>>()
    private fun advance(seconds: Double) {
        pair.advance(coach.floorPlan, coach.sofaFrame, seconds) { p, speed -> hits += p to speed }
    }

    @Test fun smallTiltHoldsButALargerOneSlidesThenDropsEachPillowOnce() {
        coach.tiltBy(15)
        advance(2.0)
        assertTrue(hits.isEmpty())
        assertFalse(coach.movingCushions)
        coach.tiltBy(15)
        val start = gold.pose(coach.sofaFrame)
        advance(.35)
        assertEquals(CushionPhase.SLIDING, gold.phase)
        assertTrue(gold.pose(coach.sofaFrame).point.x > start.point.x)
        repeat(240) { advance(1.0 / 60) }
        assertEquals(2, hits.size)
        assertTrue(hits.all { it.second > 1 })
        assertEquals(.075, hits[0].first.y, 1e-6)
        assertEquals(.070, hits[1].first.y, 1e-6)
        assertTrue(measureDistance(hits[0].first, hits[1].first) > .33)
        assertFalse(coach.movingCushions)
        assertTrue(pair.items.all { it.phase == CushionPhase.FLOOR })
    }

    @Test fun aTapLiftsOnlyThatPillowAndAnotherTapAfterALongHoldDropsIt() {
        coach.lift()
        advance(1.5)
        val sofa = coach.pose
        val other = stripe.pose(coach.sofaFrame)
        coach.tapCushion(gold)
        assertTrue(coach.movingCushions)
        advance(.4)
        assertFalse(coach.movingCushions)
        assertEquals(.9, gold.pose(coach.sofaFrame).point.y, 1e-6)
        advance(1.0)
        coach.tapCushion(gold)
        assertTrue(coach.movingCushions)
        advance(1.0)
        assertEquals(3, hits.size)
        assertEquals(CushionPhase.FLOOR, gold.phase)
        assertEquals(sofa, coach.pose)
        assertEquals(other, stripe.pose(coach.sofaFrame))
    }

    @Test fun dragUsesTheRoomAxesAndReleaseSettlesIndependentlyOfTheSofa() {
        coach.lift()
        advance(1.5)
        val sofa = coach.pose
        val before = stripe.pose(coach.sofaFrame).point
        coach.beginDrag(stripe)
        coach.drag(.35f, -.5f, .12f)
        advance(.4)
        val held = stripe.pose(coach.sofaFrame).point
        val (dx,dz) = coach.view.toFloor(.35, .12)
        assertEquals(before.x + dx, held.x, 1e-6)
        assertEquals(before.z + dz, held.z, 1e-6)
        assertEquals(.75, held.y, 1e-6)
        coach.endDrag()
        advance(1.0)
        assertEquals(sofa, coach.pose)
        assertEquals(3, hits.size)
        val after = stripe.pose(coach.sofaFrame)
        coach.turn(15)
        coach.lift()
        advance(1.0)
        assertEquals(after, stripe.pose(coach.sofaFrame))
        coach.tapCushion(stripe)
        advance(.4)
        coach.tapCushion(null)
        advance(.5)
        assertEquals(CushionPhase.SEATED, stripe.phase)
        assertEquals(CushionPhase.FLOOR, gold.phase)
        assertEquals(3, hits.size)
    }

    @Test fun cancellingAGripAndResettingDuringFlightDoesNotResurrectIt() {
        coach.lift()
        advance(1.5)
        coach.beginDrag(stripe)
        advance(.3)
        coach.cancelDrag()
        assertNull(pair.held)
        assertTrue(coach.movingCushions)
        coach.reset()
        advance(2.0)
        assertTrue(pair.items.all { it.phase == CushionPhase.SEATED })
        assertEquals(2, hits.size)
        assertFalse(coach.movingCushions)
    }

    @Test fun previewAndPracticeResetThePillowsWithoutChangingTheFit() {
        coach.play(true)
        val gap = coach.route.minimumGap
        repeat(501) {
            coach.advance(.016)
            advance(.016)
        }
        assertEquals(2, hits.size)
        assertTrue(coach.delivered)
        assertEquals(gap, coach.guidedMinimum)
        assertTrue(pair.onFloor)
        coach.practice()
        assertFalse(pair.onFloor)
        assertFalse(coach.movingCushions)
        coach.watchAgain()
        repeat(180) {
            coach.advance(1.0 / 60)
            advance(1.0 / 60)
        }
        assertEquals(4, hits.size)
    }

    @Test fun resizedSofasAndLowCeilingsDoNotLeaveCushionsSuspended() {
        for (scene in listOf(Scene.ELEVATOR, Scene.CORNER, Scene.HOME)) {
            val c = Coach(HomeDimensions(doorHeight = 180, ceiling = 190))
            c.select(scene)
            c.size(if (scene == Scene.HOME) 185.0 else 230.0)
            c.dimension = Dimension.HEIGHT
            c.resize(4)
            c.lift()
            assertTrue(c.pose.tilt >= 29.0)
            val before = c.gap
            repeat(160) { c.cushions.advance(c.floorPlan, c.sofaFrame, 1.0 / 60) { _, _ -> } }
            assertTrue(c.cushions.items.all { it.phase == CushionPhase.FLOOR })
            assertEquals(before, c.gap, 0.0)
            assertFalse(c.movingCushions)
        }
    }

    @Test fun lowCeilingStopsATallSofaBeforeTheSecondCushionLetsGo() {
        val c = Coach(HomeDimensions(doorHeight = 180, ceiling = 190))
        c.select(Scene.HOME)
        c.size(230.0)
        c.dimension = Dimension.HEIGHT
        c.resize(4)
        c.lift()
        assertTrue(c.blocked)
        assertTrue(c.pose.tilt in 24.0..25.0)
        repeat(160) { c.cushions.advance(c.floorPlan, c.sofaFrame, 1.0 / 60) { _, _ -> } }
        assertEquals(CushionPhase.FLOOR, c.cushions.items.first().phase)
        assertEquals(CushionPhase.SEATED, c.cushions.items.last().phase)
        assertFalse(c.movingCushions)
    }
}
