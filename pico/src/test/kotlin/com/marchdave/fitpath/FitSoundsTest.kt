package com.marchdave.fitpath

import fitpath.PivotPose
import fitpath.Point3
import org.junit.Assert.*
import org.junit.Test

class FitSoundsTest {
    @Test fun cushionLandingsHaveIndependentVoicesAndRespectDropSpeedAndMute() {
        val cushions = CushionSounds()
        val left = Point3(-1.0, .07, -2.0)
        val right = Point3(1.0, .07, -2.0)
        val played = mutableListOf<Triple<Cue, Point3, Float>>()
        cushions.land(left, 2.0) // Not started or muted
        cushions.output = { cue, point, gain -> played.add(Triple(cue, point, gain)) }
        cushions.land(left, .01) // Almost stationary
        cushions.land(left, 1.0)
        cushions.land(right, 4.5)
        cushions.output = null
        cushions.land(right, 1.0)
        assertEquals(listOf(Cue.CUSHION_A, Cue.CUSHION_B), played.map { it.first })
        assertEquals(listOf(left, right), played.map { it.second })
        assertTrue(played.first().third in 0f..1f && played.first().third < played.last().third)
        assertEquals(1f, played.last().third, 0f)
    }

    @Test fun spatialVolumeUpdatesAtMostEvery100msExceptForStartsAndFades() {
        val volume = SlideVolume()
        val frames = (0..60).map { it * 1000L / 60 }
        assertEquals((0L..1000L step 100).toList(),
            frames.filter { volume.shouldWrite(it, start = it == 0L) })
        assertFalse(volume.shouldWrite(1016))
        assertTrue(volume.shouldWrite(1032, start = true))
        assertFalse(volume.shouldWrite(1048))
        for (t in listOf(1050L, 1066L, 1082L)) assertTrue(volume.shouldWrite(t, fading = true))
        assertTrue(volume.shouldWrite(1098)) // A drag interrupts the fade.
        assertFalse(volume.shouldWrite(1197))
        assertTrue(volume.shouldWrite(1198))
    }

    @Test fun jambSlideKeepsFrictionAndTremorOrMouseStepsDoNotRepeatTheThud() = with(Coach()) {
        select(Scene.CORNER)
        turn(90)
        beginDrag()
        val cues = SoundCues()
        var previous = soundFrame()
        fun moveAt(ms: Long, x: Float = 0f, z: Float = 0f): Cue? {
            drag(x, 0f, z)
            val current = soundFrame()
            val cue = cues.next(previous, current, ms)
            previous = current
            return cue
        }
        assertEquals(Cue.BUMP, moveAt(0, z = -2f))
        assertTrue(previous.contact)
        assertEquals(Cue.SLIDE, moveAt(50, x = .02f))
        assertTrue(previous.contact)
        assertNull(moveAt(100))
        // Hand tremor, then single mouse steps of about 1.5 cm in the emulator.
        listOf(.001f, .015f).forEachIndexed { round, step ->
            repeat(6) {
                val ms = 250L + 3000L * round + 500L * it
                assertEquals(Cue.SLIDE, moveAt(ms, z = step))
                assertFalse(previous.contact)
                assertEquals(Cue.SLIDE, moveAt(ms + 250, z = -step))
                assertTrue(previous.contact)
            }
        }
        assertEquals(Cue.SLIDE, moveAt(6500, z = .035f))
        assertTrue(previous.gapCm >= 3.0)
        assertEquals(Cue.BUMP, moveAt(7000, z = -.04f))
        endDrag()
    }

    @Test fun compactRoomDragRearmsImpactOnlyWhenClearOfBothWalls() = with(Coach()) {
        studio = false
        editArea(AreaSize.COMPACT)
        placeSofa()
        beginDrag()
        val cues = SoundCues()
        fun moveAt(ms: Long, x: Float = 0f, z: Float = 0f): Cue? {
            val before = soundFrame()
            drag(x, 0f, z)
            return cues.next(before, soundFrame(), ms)
        }

        // Compact starts with 5 cm on each side. Pull back the same 4 cm
        // from the side wall twice, changing only the gap to the other wall.
        assertEquals(Cue.BUMP, moveAt(0, x = .06f))
        assertEquals(Cue.SLIDE, moveAt(100, z = .03f))
        assertTrue(soundFrame().contact)
        assertEquals(Cue.SLIDE, moveAt(500, x = -.04f))
        assertEquals(2.0, soundFrame().gapCm, 1e-5)
        assertEquals(Cue.SLIDE, moveAt(1000, x = .04f))
        assertTrue(soundFrame().contact)

        assertEquals(Cue.SLIDE, moveAt(1100, z = -.02f))
        assertEquals(Cue.SLIDE, moveAt(1500, x = -.04f))
        assertEquals(4.0, soundFrame().gapCm, 1e-5)
        assertEquals(Cue.BUMP, moveAt(2000, x = .04f))
        assertNull(moveAt(2500))
        endDrag()
    }

    @Test fun impactRearmsAtThreeCentimetresAndRespectsCooldown() {
        val cues = SoundCues()
        val route = Coach().route
        fun frame(cm: Double) = SoundFrame(route, PivotPose(cm, 0.0), gapCm = cm,
            contact = cm == 0.0, room = true)
        val edge = frame(0.0)
        val near = frame(2.99)
        val clear = frame(3.0)
        assertEquals(Cue.BUMP, cues.next(clear, edge, 0))
        assertEquals(Cue.SLIDE, cues.next(edge, near, 500))
        assertEquals(Cue.SLIDE, cues.next(near, edge, 1000))
        assertEquals(Cue.SLIDE, cues.next(edge, clear, 1400))
        assertEquals(Cue.BUMP, cues.next(clear, edge, 1500))
        assertEquals(Cue.SLIDE, cues.next(edge, clear, 1550))
        assertEquals(Cue.SLIDE, cues.next(clear, edge, 1600)) // Within the 400 ms cooldown.
        assertNull(cues.next(edge, edge, 2100))
    }

    @Test fun aNewRouteResetsImpactHistoryAndSmallClearanceAloneIsNotAHit() = with(Coach()) {
        val cues = SoundCues()
        val initial = soundFrame()
        val hit = initial.copy(contact = true, gapCm = .03)
        assertEquals(Cue.BUMP, cues.next(initial, hit, 0))
        select(Scene.CORNER)
        play(false)
        val tight = soundFrame().copy(gapCm = .02)
        assertNull(cues.next(hit, tight, 50))
        val next = tight.copy(pose = tight.pose!!.copy(z = tight.pose.z - .5))
        assertEquals(Cue.SLIDE, cues.next(tight, next, 80))
        assertEquals(Cue.BUMP, cues.next(next, next.copy(contact = true), 110))
    }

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
