package com.marchdave.fitpath

import fitpath.PivotPose
import fitpath.PivotSpec
import fitpath.Place
import fitpath.nearestSofaPointCm
import fitpath.planCorner
import fitpath.planElevator
import kotlin.math.abs
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ContactPointTest {
    @Test fun findsTheMiddleOfASlantedEdgeAndPinsTheManualStopToTheElbow() {
        val spec = PivotSpec(length = 120.0)
        val center = -(spec.depth / 2 + .04) / sqrt(2.0)
        val pose = PivotPose(center, center, 45.0)
        val edge = contactPoint(spec, pose, false)
        assertEquals(-.0004 / sqrt(2.0), edge.x, 1e-8)
        assertEquals(edge.x, edge.z, 1e-8)
        val pinned = contactPoint(spec, pose, true)
        assertEquals(0.0, pinned.x, 0.0)
        assertEquals(0.0, pinned.z, 0.0)
        assertEquals(.42, pinned.y, 1e-8)
    }

    @Test fun guidedCornerMarkerFollowsTheScaledSeatWithoutChangingTheCollisionBox() {
        for (height in listOf(85.0, 100.0)) {
            val spec = PivotSpec(height = height)
            val pose = planCorner(spec).sample(1.0).pose
            assertEquals(height, nearestSofaPointCm(spec, pose).y, 1e-8)
            assertEquals(.42 * height / 85, contactPoint(spec, pose, true).y, 1e-8)
        }
    }

    @Test fun theSeatHeightDoesNotApplyToTheArmrestBackOrUprightSofa() {
        val spec = PivotSpec()
        val armrest = PivotPose(-40.0, 80.0)
        val back = PivotPose(-40.0, 0.0, turn = 180.0)
        val upright = PivotPose(-40.0, 0.0, tilt = 90.0)
        assertEquals(.85, contactPoint(spec, armrest, true).y, 1e-8)
        assertEquals(.85, contactPoint(spec, back, true).y, 1e-8)
        assertEquals(1.80, contactPoint(spec.copy(upright = true), upright, true).y, 1e-8)
    }

    @Test fun eitherJambCanStopAManualDragAndTheDoorMayBeOffCenter() {
        val spec = PivotSpec(hall = 136.0, exitHall = 112.0)
        for (sign in listOf(-1, 1)) {
            val pose = PivotPose(-68.0 + sign * 4.97, 310.0)
            val hit = contactPoint(spec, pose, false)
            assertEquals(-.68 + sign * .4497, hit.x, 1e-8)
            assertTrue(hit.z in 3.05..3.15)
            assertEquals(.85, hit.y, 1e-8)
        }
        val exit = contactPoint(spec, PivotPose(200.0, -72.0, 90.0), false)
        assertEquals(-1.12, exit.z, 1e-8)
    }

    @Test fun frontalImpactsMarkTheExposedEdgeOfTheJambOrLintel() {
        val wide = PivotSpec(door = 70.0)
        val jamb = contactPoint(wide, planCorner(wide).sample(1.0).pose, false)
        assertEquals(.35, abs(jamb.x + .575), 1e-8)
        assertEquals(3.15, jamb.z, 1e-8)
        val tall = PivotSpec(length = 210.0, upright = true, doorHeight = 190.0)
        val lintel = contactPoint(tall, planCorner(tall).sample(1.0).pose, false)
        assertEquals(1.90, lintel.y, 1e-8)
        assertEquals(3.15, lintel.z, 1e-8)
    }

    @Test fun ceilingContactFollowsThePeakDuringTheLift() {
        val spec = PivotSpec(upright = true, ceilingHeight = 195.0)
        val pose = planCorner(spec).sample(1.0).pose
        val hit = contactPoint(spec, pose, false)
        assertEquals(1.95, hit.y, 1e-8)
        assertTrue(hit.z < pose.z / 100)
    }

    @Test fun theElevatorOriginIsNotAnElbow() {
        val spec = PivotSpec(place = Place.ELEVATOR)
        val hit = contactPoint(spec, planElevator(spec).sample(1.0).pose, true)
        assertEquals(-1.50, hit.z, 1e-8)
        assertEquals(.85, hit.y, 1e-8)
    }
}
