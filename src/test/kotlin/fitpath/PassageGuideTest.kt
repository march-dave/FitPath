package fitpath

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PassageGuideTest {
    @Test fun contactNeedsRoomForTheDiagonalEvenThoughBothEndPosesAreShorter() {
        val sim = Simulation()
        sim.moveTo(Simulation.BEYOND)
        val plan = checkNotNull(planPassage(sim))
        assertEquals(Stage.BLOCKED, sim.stage)
        assertEquals(47.5, sim.z, 1e-9)
        assertEquals(61.0, plan.turnZ - sim.z, 1e-9)
        assertEquals(90.0, plan.yaw, 0.0)
        assertEquals(0.0, plan.offset, 0.0)
        assertEquals(5.0, plan.gap, 1e-9)
    }

    @Test fun shiftOnlyRetreatsTwoCentimetersFromContact() {
        for (offset in listOf(-6.0, 6.0)) {
            val sim = Simulation()
            sim.setPose(90.0, offset)
            sim.moveTo(Simulation.BEYOND)
            val plan = checkNotNull(planPassage(sim))
            assertEquals(99.5, plan.turnZ, 1e-9)
            assertEquals(0.0, plan.offset, 0.0)
            assertEquals(90.0, plan.yaw, 0.0)
        }
    }

    @Test fun noRetreatAtHomeOrWhenAlreadyAlignedInsideTheDoor() {
        val sim = Simulation()
        assertEquals(Simulation.HOME, checkNotNull(planPassage(sim)).turnZ, 0.0)
        assertFalse(sim.measured)
        for (yaw in listOf(89.0, 90.0)) {
            sim.setPose(yaw, 0.0)
            sim.moveTo(-5.0)
            val plan = checkNotNull(planPassage(sim))
            assertEquals(sim.z, plan.turnZ, 0.0)
            assertEquals(yaw, plan.yaw, 0.0)
            assertTrue(plan.gap >= 2.0)
        }
    }

    @Test fun shortTurnDoesNotUseTheFullDiagonal() {
        val sim = Simulation()
        sim.setPose(87.0, 0.0)
        sim.moveTo(90.25)
        val plan = checkNotNull(planPassage(sim))
        assertEquals(90.0, plan.yaw, 0.0)
        assertEquals(102.25, plan.turnZ, 1e-9)
    }

    @Test fun openingWidthSetsTheBestAvailableGapAndRejectsContact() {
        val sim = Simulation()
        assertNull(planPassage(sim, 79.0))
        assertNull(planPassage(sim, 80.0))
        assertEquals(0.5, checkNotNull(planPassage(sim, 81.0)).gap, 1e-9)
        assertEquals(2.0, checkNotNull(planPassage(sim, 84.0)).gap, 1e-9)
        assertEquals(0.0, checkNotNull(planPassage(sim, 185.0)).yaw, 0.0)
        sim.setPose(90.0, 3.0)
        sim.moveTo(0.0)
        assertNull(planPassage(sim, 82.0)) // Would start inside the narrower wall.
    }

    @Test fun entireManeuverAvoidsBothWallSectionsFromArbitraryStops() {
        for (angle in 0..90 step 3) for (shift in listOf(-30, -6, 0, 6, 30)) {
            val sim = Simulation()
            sim.setPose(angle.toDouble(), shift.toDouble())
            sim.moveTo(Simulation.BEYOND)
            val plan = checkNotNull(planPassage(sim))
            assertTrue(plan.turnZ in sim.z..Simulation.HOME)
            assertTrue(plan.gap >= 2.0)
            for (step in 1..180) {
                fun lerp(a: Double, b: Double) = a + (b - a) * step / 180.0
                checkClear(sim.offset, lerp(sim.z, plan.turnZ), sim.yaw)
                checkClear(lerp(sim.offset, plan.offset), plan.turnZ, sim.yaw)
                checkClear(plan.offset, plan.turnZ, lerp(sim.yaw, plan.yaw))
                checkClear(plan.offset, lerp(plan.turnZ, Simulation.BEYOND), plan.yaw)
            }
        }
    }

    // Independent separating-axis check for the sofa against each 130 × 15 cm wall.
    private fun checkClear(x: Double, z: Double, yaw: Double) {
        val c = cos(Math.toRadians(yaw))
        val s = sin(Math.toRadians(yaw))
        for (center in listOf(-110.0, 110.0)) {
            val dx = center - x
            val contact = abs(dx) <= 65 + 90 * c + 40 * s &&
                abs(z) <= 7.5 + 90 * s + 40 * c &&
                abs(dx * c + z * s) <= 90 + 65 * c + 7.5 * s &&
                abs(dx * s - z * c) <= 40 + 65 * s + 7.5 * c
            if (contact) throw AssertionError("Wall contact at x=$x z=$z yaw=$yaw")
        }
    }
}
