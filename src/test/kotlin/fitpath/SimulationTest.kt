package fitpath

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SimulationTest {
    private fun measured() = Simulation().apply { pick(true); pick(false) }

    @Test fun requiresTwoDifferentJambsInEitherOrder() {
        for (first in listOf(true, false)) {
            val sim = Simulation()
            sim.pick(first)
            sim.pick(first)
            sim.start()
            assertFalse(sim.measured)
            assertEquals(Stage.READY, sim.stage)
            sim.pick(!first)
            assertTrue(sim.measured)
            assertEquals(90.0, sim.width, 0.0)
            sim.start()
            assertEquals(Stage.MOVING, sim.stage)
        }
    }

    @Test fun onlyForwardMovementCompletesMeasurementAtHome() {
        val sim = Simulation()
        sim.moveTo(Simulation.HOME + 30.0)
        assertFalse(sim.pickedLeft || sim.pickedRight)
        sim.pick(true)
        sim.moveTo(Simulation.HOME)
        assertTrue(sim.pickedLeft)
        assertFalse(sim.pickedRight)
        assertEquals(Stage.READY, sim.stage)
        sim.moveTo(Simulation.HOME - 1.0)
        assertTrue(sim.measured)
        assertEquals(Stage.PAUSED, sim.stage)
    }

    @Test fun centeredManualMovePausesResumesAndBacksOutAfterPassing() {
        val sim = Simulation()
        sim.setPose(90.0, 0.0)
        sim.moveTo(0.0)
        assertTrue(sim.measured)
        sim.advance(20.0)
        assertEquals(Stage.PAUSED, sim.stage)
        assertEquals(0.0, sim.z, 0.0)
        sim.start()
        sim.advance(0.1)
        assertEquals(Stage.MOVING, sim.stage)
        assertTrue(sim.z < 0.0)
        sim.advance(20.0)
        assertEquals(Stage.PASSED, sim.stage)
        assertEquals(Simulation.BEYOND, sim.z, 0.0)
        sim.moveTo(-40.0)
        assertEquals(Stage.PAUSED, sim.stage)
        assertEquals(-40.0, sim.z, 0.0)
        sim.returnHome()
        sim.advance(20.0)
        assertEquals(Stage.READY, sim.stage)
        assertEquals(Simulation.HOME, sim.z, 0.0)
    }

    @Test fun fastDragStopsAtOffsetContactAndCanBeReversed() {
        val sim = Simulation()
        sim.setPose(90.0, 6.0)
        sim.moveTo(-1000.0)
        assertEquals(Stage.BLOCKED, sim.stage)
        assertEquals(97.5, sim.z, 1e-9)
        sim.moveTo(110.0)
        assertEquals(Stage.PAUSED, sim.stage)
        assertEquals(110.0, sim.z, 0.0)
        sim.start()
        sim.advance(10.0)
        assertEquals(Stage.BLOCKED, sim.stage)
        assertEquals(97.5, sim.z, 1e-9)
        sim.moveTo(1000.0)
        assertEquals(Stage.READY, sim.stage)
        assertEquals(Simulation.HOME, sim.z, 0.0)
        assertTrue(sim.measured)
    }

    @Test fun manualMovementCanInterruptAnimationAndPoseEditsResetItsLimit() {
        val sim = measured()
        sim.setPose(90.0, 0.0)
        sim.start()
        sim.advance(0.5)
        sim.moveTo(50.0)
        sim.advance(10.0)
        assertEquals(50.0, sim.z, 0.0)
        sim.setPose(0.0, 0.0)
        assertEquals(Stage.READY, sim.stage)
        sim.moveTo(-10.0)
        assertEquals(47.5, sim.z, 1e-9)
        sim.setPose(90.0, 0.0)
        sim.reset()
        sim.moveTo(-10.0)
        assertEquals(47.5, sim.z, 1e-9)
    }

    @Test fun broadsideStopsWhenTheFrontEdgeTouchesBothJambs() {
        val sim = measured()
        sim.start()
        sim.advance(0.1)
        assertTrue(sim.z in 47.5..149.99)
        sim.advance(10.0)
        assertEquals(Stage.BLOCKED, sim.stage)
        assertEquals(47.5, sim.z, 1e-9)
        sim.advance(10.0)
        assertEquals(47.5, sim.z, 1e-9)
    }

    @Test fun obliqueSofaEntersOpeningBeforeItHitsRightJamb() {
        val sim = measured()
        sim.setPose(45.0, 0.0)
        sim.start()
        sim.advance(10.0)
        assertEquals(Stage.BLOCKED, sim.stage)
        assertEquals(7.5 + 90.0 * kotlin.math.sqrt(2.0) - 45.0, sim.z, 1e-9)
    }

    @Test fun obliqueSofaCanHitOnlyTheLeftJamb() {
        val sim = measured()
        sim.setPose(Math.toDegrees(atan2(12.0, 5.0)), -30.0)
        assertTrue(sim.fit.rightGapCm > 0)
        sim.start()
        sim.advance(10.0)
        // Local (57, -40) becomes (-45, -68) before adding the sofa's z.
        assertEquals(Stage.BLOCKED, sim.stage)
        assertEquals(75.5, sim.z, 1e-9)
    }

    @Test fun parallelSofaStopsOnContactOrOverlapOnEitherSide() {
        for (offset in listOf(-6.0, -5.0, 5.0, 6.0)) {
            val sim = measured()
            sim.setPose(90.0, offset)
            sim.start()
            sim.advance(10.0)
            assertEquals(Stage.BLOCKED, sim.stage)
            assertEquals(97.5, sim.z, 1e-9)
        }
    }

    @Test fun tightAndClearPosesBothPassAndReturn() {
        for (angle in listOf(87.0, 90.0)) {
            val sim = measured()
            sim.setPose(angle, 0.0)
            assertEquals(if (angle == 87.0) FitStatus.TIGHT else FitStatus.CLEARS, sim.fit.status)
            sim.start()
            repeat(200) { sim.advance(1.0 / 60.0) }
            assertEquals(Stage.PASSED, sim.stage)
            assertEquals(-135.0, sim.z, 0.0)
            sim.returnHome()
            assertEquals(Stage.RETURNING, sim.stage)
            sim.advance(10.0)
            assertEquals(Stage.READY, sim.stage)
            assertEquals(150.0, sim.z, 0.0)
            assertTrue(sim.measured)
            assertEquals(angle, sim.yaw, 0.0)
        }
    }

    @Test fun editsRewindAndRemeasuringPreservesThePose() {
        val sim = measured()
        sim.start()
        sim.advance(0.5)
        sim.setPose(100.0, 35.0)
        assertEquals(Stage.READY, sim.stage)
        assertEquals(150.0, sim.z, 0.0)
        assertTrue(sim.measured)
        sim.start()
        sim.advance(0.2)
        sim.clearMeasurement()
        assertEquals(Stage.READY, sim.stage)
        assertFalse(sim.pickedLeft || sim.pickedRight)
        assertEquals(90.0, sim.yaw, 0.0)
        assertEquals(30.0, sim.offset, 0.0)
        sim.reset()
        assertEquals(0.0, sim.yaw, 0.0)
        assertEquals(0.0, sim.offset, 0.0)
    }

    @Test fun stopIsFirstContactAcrossPosesEvenWithSingleLargeTimeStep() {
        val sim = measured()
        for (angle in 0..90) for (shift in -30..30 step 3) {
            sim.setPose(angle.toDouble(), shift.toDouble())
            sim.start()
            sim.advance(20.0)
            val pose = "angle=$angle, offset=$shift"
            if (sim.fit.status == FitStatus.BLOCKED) {
                assertEquals(pose, Stage.BLOCKED, sim.stage)
                assertTrue(pose, intersectsWall(sim, sim.z))
                assertFalse(pose, intersectsWall(sim, sim.z + 0.001))
            } else {
                assertEquals(pose, Stage.PASSED, sim.stage)
            }
            val stop = sim.z
            val result = sim.stage
            sim.moveTo(Simulation.HOME)
            sim.moveTo(-1000.0)
            assertEquals(pose, result, sim.stage)
            assertEquals(pose, stop, sim.z, 0.0)
        }
    }

    // Independent separating-axis check against two 130 × 15 cm wall sections.
    private fun intersectsWall(sim: Simulation, z: Double): Boolean {
        val s = sin(Math.toRadians(sim.yaw))
        val c = cos(Math.toRadians(sim.yaw))
        val epsilon = 1e-8
        return listOf(-110.0, 110.0).any { center ->
            val dx = center - sim.offset
            abs(dx) <= 65 + 90 * c + 40 * s + epsilon &&
                abs(z) <= 7.5 + 90 * s + 40 * c + epsilon &&
                abs(dx * c + z * s) <= 90 + 65 * c + 7.5 * s + epsilon &&
                abs(dx * s - z * c) <= 40 + 65 * s + 7.5 * c + epsilon
        }
    }
}
