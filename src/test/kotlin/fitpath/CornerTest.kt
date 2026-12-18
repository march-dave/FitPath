package fitpath

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CornerTest {
    @Test fun defaultStopsAtTheBendAndOffersTwoFeasibleAlternatives() {
        val spec = PivotSpec()
        val flat = planCorner(spec)
        assertEquals(Obstacle.CORNER, flat.obstacle)
        assertEquals(165.269119, checkNotNull(flat.maxLength), 1e-6)
        assertEquals(150.0, checkNotNull(flat.recommended), 0.0)
        val stop = flat.sample(1.0)
        assertEquals(Phase.TURN, stop.phase)
        assertTrue(stop.pose.turn > 0 && stop.pose.turn < 45)
        assertEquals(0.0, separation(spec, stop.pose), 1e-7)
        val shorter = spec.copy(length = checkNotNull(flat.recommended))
        val route = planCorner(shorter)
        assertTrue(route.fits)
        for (i in 0..800) assertTrue(separation(shorter, route.sample(i / 800.0).pose) >= 2 - 1e-7)
        val upright = planCorner(spec.copy(upright = true))
        assertTrue(upright.fits)
        assertEquals(flat.maxLength, upright.maxLength)
        assertEquals(Phase.LIFT, upright.sample(0.0).phase)
        val exit = upright.sample(1.0).pose
        assertEquals(200.0, exit.x, 1e-7)
        assertEquals(-57.5, exit.z, 1e-7)
        assertEquals(90.0, exit.turn, 1e-7)
        assertEquals(90.0, exit.tilt, 1e-7)
    }

    @Test fun exactLimitCountsAsContactAndJustBelowItCanTurn() {
        val limit = 2 * sqrt(2.0) * 115 - 160
        assertEquals(Obstacle.CORNER, planCorner(PivotSpec(length = limit)).obstacle)
        assertTrue(planCorner(PivotSpec(length = limit - 0.0001)).fits)
        val tight = planCorner(PivotSpec(length = 140.0, hall = 101.0))
        assertEquals(120.0, checkNotNull(tight.recommended), 0.0)
    }

    @Test fun doorwayAndHallContactPrecedeTheBend() {
        for ((spec, obstacle) in listOf(
            PivotSpec(door = 80.0) to Obstacle.DOOR,
            PivotSpec(door = 70.0) to Obstacle.DOOR,
            PivotSpec(depth = 90.0, hall = 90.0, door = 110.0) to Obstacle.HALL
        )) {
            val route = planCorner(spec)
            assertEquals(obstacle, route.obstacle)
            assertNull(route.recommended)
            assertNull(route.maxLength)
            assertEquals(Phase.ENTER, route.sample(1.0).phase)
            assertEquals(315.0 + spec.length / 2, route.sample(1.0).pose.z, 1e-7)
        }
    }

    @Test fun uprightCanHitTheCeilingDuringLiftOrTheLintelAtEntry() {
        val ceiling = PivotSpec(length = 240.0, height = 105.0, upright = true)
        val lift = planCorner(ceiling)
        assertEquals(Obstacle.CEILING, lift.obstacle)
        val frame = lift.sample(1.0)
        assertEquals(Phase.LIFT, frame.phase)
        assertTrue(frame.pose.tilt in 1.0..89.0)
        assertEquals(0.0, separation(ceiling, frame.pose), 1e-7)
        val lintel = planCorner(PivotSpec(length = 210.0, upright = true))
        assertEquals(Obstacle.DOOR, lintel.obstacle)
        assertEquals(315 + 85 / 2.0, lintel.sample(1.0).pose.z, 1e-7)
    }

    @Test fun variedRoutesAreContinuousAndStopAtFirstContact() {
        for (length in listOf(120.0, 160.0, 210.0, 240.0))
            for (depth in listOf(60.0, 80.0, 105.0))
                for (hall in listOf(90.0, 108.0, 115.0, 160.0))
                    for (height in listOf(65.0, 105.0))
                        for (upright in listOf(false, true)) {
                            checkPath(PivotSpec(length = length, depth = depth, height = height,
                                hall = hall, door = if (hall == 115.0) 90.0 else 120.0, upright = upright))
                        }
    }

    @Test fun swappingHallsPreservesTheLimitButMovesTheBottleneck() {
        // Looking only at 45 degrees gives 193.55 cm for either layout.
        // The 180 cm model actually fails near 61.38 or 28.62 degrees.
        for ((entry, exit) in listOf(160.0 to 90.0, 90.0 to 160.0)) {
            val spec = PivotSpec(hall = entry, exitHall = exit)
            val path = planCorner(spec)
            val limit = checkNotNull(path.maxLength)
            assertEquals(179.900445908, limit, 1e-7)
            assertEquals(Obstacle.CORNER, path.obstacle)
            assertEquals(Obstacle.CORNER, planCorner(spec.copy(length = limit)).obstacle)
            val almost = spec.copy(length = limit - .0001)
            assertTrue(planCorner(almost).fits)
            checkPath(almost)
            checkPath(spec)
            assertTrue(planCorner(spec.copy(upright = true)).fits)
        }
    }

    @Test fun changingOnlyTheExitCanClearTheSameSofa() {
        val narrow = PivotSpec(hall = 125.0, exitHall = 105.0)
        val blocked = planCorner(narrow)
        assertEquals(Obstacle.CORNER, blocked.obstacle)
        assertEquals(164.058336903, checkNotNull(blocked.maxLength), 1e-7)
        val short = narrow.copy(length = checkNotNull(blocked.recommended))
        val route = planCorner(short)
        for (i in 0..800) assertTrue(separation(short, route.sample(i / 800.0).pose) >= 2 - 1e-7)
        val wide = narrow.copy(exitHall = 130.0)
        val clears = planCorner(wide)
        assertTrue(clears.fits)
        assertEquals(-65.0, clears.sample(1.0).pose.z, 1e-7)
        checkPath(wide)
    }

    @Test fun exitTooNarrowBlocksTheTurnOrTheFinalSlideWithoutSuggestingAShorterSofa() {
        val spec = PivotSpec(hall = 160.0, exitHall = 90.0, door = 110.0, depth = 95.0)
        for (upright in listOf(true, false)) {
            val route = planCorner(spec.copy(upright = upright))
            assertEquals(Obstacle.HALL, route.obstacle)
            assertEquals(if (upright) Phase.EXIT else Phase.TURN, route.sample(1.0).phase)
            assertNull(route.maxLength)
            assertNull(route.recommended)
            checkPath(spec.copy(upright = upright))
        }
        assertEquals(Obstacle.HALL, planCorner(spec.copy(exitHall = spec.depth)).obstacle)
        assertEquals(Obstacle.DOOR, planCorner(spec.copy(door = 80.0)).obstacle)
    }

    @Test fun oneCentimeterSideGapLeavesAFiniteInteriorBottleneck() {
        // After reserving 1 cm on each side, a 92 cm hall exactly admits
        // a depth of 90 cm. The limiting angle must still be interior.
        for ((entry, exit) in listOf(92.0 to 160.0, 160.0 to 92.0, 92.0 to 92.0)) {
            val spec = PivotSpec(hall = entry, exitHall = exit, depth = 90.0, door = 100.0)
            val blocked = planCorner(spec)
            assertTrue(checkNotNull(blocked.maxLength).isFinite())
            checkPath(spec)
            val length = if (entry == exit) 75.0 else 150.0
            if (entry != exit) assertEquals(length, checkNotNull(blocked.recommended), 0.0)
            val shorter = spec.copy(length = length)
            val route = planCorner(shorter)
            assertTrue(route.fits)
            for (i in 0..800) assertTrue(separation(shorter, route.sample(i / 800.0).pose) >= 1 - 1e-7)
            checkPath(shorter)
        }
    }

    @Test fun unequalHallPathsStayClearUpToTheirFirstContact() {
        for (entry in listOf(90.0, 100.0, 115.0, 160.0))
            for (exit in listOf(90.0, 100.0, 115.0, 160.0))
                if (entry != exit) for (depth in listOf(60.0, 80.0, 94.0, 99.0, 105.0))
                    for (length in listOf(120.0, 175.0, 205.0, 240.0))
                        for (upright in listOf(false, true))
                            checkPath(PivotSpec(length = length, depth = depth, door = 110.0,
                                hall = entry, exitHall = exit, upright = upright))
    }

    private fun checkPath(spec: PivotSpec) {
        val route = planCorner(spec)
        var last = route.sample(0.0).pose
        for (i in 1..800) {
            val p = route.sample(i / 800.0).pose
            val gap = separation(spec, p)
            if (i == 800 && !route.fits) assertEquals(spec.toString(), 0.0, gap, 1e-7)
            else if (gap <= 0) throw AssertionError("Early contact $spec at $p")
            assertTrue(hypot(p.x - last.x, p.z - last.z) < 5.0)
            assertTrue(abs(p.turn - last.turn) < 5.0 && abs(p.tilt - last.tilt) < 5.0)
            last = p
        }
        if (route.fits) {
            assertEquals(200.0, last.x, 1e-7)
            assertEquals(-spec.exitHall / 2, last.z, 1e-7)
            assertEquals(90.0, last.turn, 1e-7)
        }
        route.recommended?.let {
            assertTrue(it < spec.length && it >= 120 && it % 10 == 0.0)
            assertTrue(planCorner(spec.copy(length = it, upright = false)).fits)
        }
    }

    // SAT against separate wall, jamb and lintel boxes. A nonpositive result
    // means contact or overlap. The inclined sofa stays entirely in the foyer.
    private fun separation(spec: PivotSpec, p: PivotPose): Double {
        val t = Math.toRadians(p.tilt)
        val a = Math.toRadians(p.turn)
        val s = sin(a)
        val c = cos(a)
        val l = (spec.length * cos(t) + spec.height * sin(t)) / 2
        val d = spec.depth / 2
        val height = spec.height * cos(t) + spec.length * sin(t)
        fun box(x1: Double, x2: Double, z1: Double, z2: Double): Double {
            val x = p.x - (x1 + x2) / 2
            val z = p.z - (z1 + z2) / 2
            val w = (x2 - x1) / 2
            val r = (z2 - z1) / 2
            return maxOf(
                abs(x) - w - l * s - d * c,
                abs(z) - r - l * c - d * s,
                abs(x * s - z * c) - l - w * s - r * c,
                abs(x * c + z * s) - d - w * c - r * s
            )
        }
        val h = spec.hall
        return minOf(
            260 - height,
            box(-800.0, -h, -800.0, 315.0),
            box(-800.0, 800.0, -800.0, -spec.exitHall),
            box(0.0, 800.0, 0.0, 315.0),
            box(-800.0, (-h - spec.door) / 2, 305.0, 315.0),
            box((-h + spec.door) / 2, 800.0, 305.0, 315.0),
            maxOf(210 - height, box(-800.0, 800.0, 305.0, 315.0))
        )
    }
}
