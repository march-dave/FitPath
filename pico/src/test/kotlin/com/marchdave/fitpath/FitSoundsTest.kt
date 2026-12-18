package com.marchdave.fitpath

import fitpath.PivotPose
import fitpath.Point3
import org.junit.Assert.*
import org.junit.Test

class FitSoundsTest {
    @Test fun rugAndHardFloorUseDifferentFrictionWithNoSoundOnSceneChange() = with(Coach()) {
        val studioStart = soundFrame()
        drag(.2f, 0f, 0f)
        val moved = soundFrame()
        assertEquals(Cue.RUG, moved.changeFrom(studioStart))
        assertEquals(.08, soundSource(Cue.RUG).y, 1e-6)
        select(Scene.CORNER)
        val entry = soundFrame()
        assertNull(entry.changeFrom(moved))
        play(false)
        advance(.5)
        assertEquals(Cue.SLIDE, soundFrame().changeFrom(entry))
    }

    @Test fun frictionTracksFloorTravelAcrossAngleWrapButIgnoresLiftAndJitter() {
        val pose = PivotPose(2.0, 3.0, 359.0)
        val start = SoundFrame(Coach().route, pose)
        val turn = start.copy(pose = pose.copy(turn = 1.0))
        assertEquals(55 * Math.toRadians(2.0), turn.travelFrom(start), 1e-6)
        assertEquals(Cue.SLIDE, turn.changeFrom(start))
        assertNull(start.copy(pose = pose.copy(tilt = 90.0)).changeFrom(start))
        assertNull(start.copy(pose = pose.copy(z = 3.001)).changeFrom(start))
        assertEquals(5.0, start.copy(pose = pose.copy(x = 5.0, z = 7.0)).travelFrom(start), 1e-6)
    }

    @Test fun aPauseAtTheTurnKeepsFrictionBrieflyWithoutLeavingALoopRunning() {
        val motion = SlideMotion()
        assertEquals(0L, motion.remainingMs(100L))
        motion.move(1.0, 150L)
        assertTrue(motion.remainingMs(190L) > 0L)
        assertEquals(0L, motion.remainingMs(230L))
    }

    @Test fun fastDragsAreLouderAndHigherButRateAndGainStayBounded() {
        val gentle = SlideMotion()
        val fast = SlideMotion()
        repeat(30) {
            gentle.move(.2, it * 20L)
            fast.move(2.5, it * 20L)
        }
        assertTrue(fast.gain > gentle.gain)
        assertTrue(fast.rate > gentle.rate)
        val before = gentle.rate
        gentle.move(50.0, 580L)
        assertTrue(gentle.rate - before < .15f)
        repeat(30) { fast.move(1e6, 600L) }
        assertTrue(fast.gain in 0f..1f)
        assertTrue(fast.rate in .5f..1.21f)
    }

    @Test fun fallbackPanMirrorsTheSourceAndAttenuatesWithDistance() {
        val left = Point3(-3.0, .5, -4.0).stereo(.5f)
        val right = Point3(3.0, .5, -4.0).stereo(.5f)
        val front = Point3(0.0, .5, -5.0).stereo(.5f)
        assertTrue(left.left > left.right)
        assertEquals(left.left, right.right, 1e-6f)
        assertEquals(left.right, right.left, 1e-6f)
        assertEquals(front.left, front.right, 1e-6f)
        assertEquals(2 * front.left * front.left, left.left * left.left + left.right * left.right, 1e-6f)
        assertTrue(front.left < Point3(0.0, .5, -2.0).stereo(.5f).left)
        assertEquals(StereoGains(.5f, .5f), Point3(0.0, 0.0, 0.0).stereo(.5f))
    }

    @Test fun sourcesRespectTheStudioOffsetAndRotatedRoomAnchor() = with(Coach()) {
        drag(.2f, 0f, -.1f)
        val studioPoint = soundSource(Cue.SLIDE)
        assertEquals(PREVIEW_X + .2, studioPoint.x, 1e-6)
        assertEquals(PREVIEW_Z - .1, studioPoint.z, 1e-6)
        studio = false
        drag(-1.5f, 0f, 0f)
        turn(90)
        placeSofa()
        drag(.05f, 0f, -.05f)
        val point = soundSource(Cue.SLIDE)
        assertEquals(room.x + .05, point.x, 1e-6)
        assertEquals(room.z - .05, point.z, 1e-6)
        assertTrue(point.stereo(.5f).left > point.stereo(.5f).right)
    }

    @Test fun bumpComesFromTheElbowOnlyOnceEvenWhenViewIsHeld() = with(Coach()) {
        select(Scene.CORNER)
        follow(false)
        play(false)
        val start = soundFrame()
        advance(8.0)
        val jam = soundFrame()
        assertEquals(Cue.BUMP, jam.changeFrom(start))
        assertNull(soundFrame().changeFrom(jam))
        val point = soundSource(Cue.BUMP)
        assertEquals(view.toStage(0.0, point.y, 0.0), point)
        assertNotEquals(soundSource(Cue.SLIDE), point)
    }

    @Test fun ghostSlidesQuietlyAndLandingPlaysOncePerCarry() = with(Coach()) {
        select(Scene.CORNER)
        play(false)
        advance(8.0)
        play(true)
        val jam = soundFrame()
        assertTrue(jam.demonstrating)
        advance(1.0)
        assertEquals(Cue.SLIDE, soundFrame().changeFrom(jam))
        advance(1.5)
        val lifted = soundFrame()
        advance(8.0)
        assertTrue(delivered)
        assertEquals(Cue.DELIVERED, soundFrame().changeFrom(lifted))
        practice()
        val actual = soundFrame()
        drag(0f, 0f, -2f)
        val finish = soundFrame()
        assertEquals(Cue.DELIVERED, finish.changeFrom(actual))
        assertEquals(.9, soundSource(Cue.DELIVERED).y, 1e-6)
        assertNull(soundFrame().changeFrom(finish))
    }

    @Test fun measurementChimeIsCenteredOnTheCompletedSpan() = with(Coach()) {
        select(Scene.CORNER)
        measure()
        val empty = soundFrame()
        mark(false)
        val first = soundFrame()
        assertNull(first.changeFrom(empty))
        mark(true)
        val done = soundFrame()
        assertEquals(Cue.MEASURE, done.changeFrom(first))
        assertNull(soundFrame().changeFrom(done))
        assertEquals(view.toStage(floorPlan.center / 100, 1.45, floorPlan.front / 100),
            soundSource(Cue.MEASURE))
    }
}
