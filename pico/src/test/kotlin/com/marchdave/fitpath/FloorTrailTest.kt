package com.marchdave.fitpath

import fitpath.PivotSpec
import fitpath.planCorner
import kotlin.math.hypot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FloorTrailTest {
    @Test fun longHomeRoutesLightTheDestinationWithoutLeavingALargeFinalGap() {
        val home = PivotSpec(hall = 200.0, exitHall = 200.0, door = 150.0)
        for (spec in listOf(
            home.copy(length = 220.0, depth = 100.0, height = 70.0),
            home.copy(upright = true)
        )) {
            val route = planCorner(spec)
            val lights = route.steps()
            assertTrue(route.fits)
            assertTrue(lights.size in 19..21)
            assertEquals(1.0, lights.last().progress, 0.0)
            var previous = route.sample(0.0).pose
            for (light in lights) {
                val p = route.sample(light.progress).pose
                val gap = hypot(p.x - previous.x, p.z - previous.z)
                assertTrue("Unexpected light spacing of $gap cm", gap in 40.0..80.0)
                previous = p
            }
        }
    }

    @Test fun aBlockedRouteStopsAtContactAndAnInPlaceLiftHasNoTrail() {
        val corner = planCorner(PivotSpec())
        assertTrue(!corner.fits)
        assertEquals(1.0, corner.steps().last().progress, 0.0)
        val lowCeiling = planCorner(PivotSpec(upright = true, ceilingHeight = 195.0))
        assertTrue(lowCeiling.steps().isEmpty())
    }
}
