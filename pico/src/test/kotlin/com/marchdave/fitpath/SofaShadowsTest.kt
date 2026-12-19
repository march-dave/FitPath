package com.marchdave.fitpath

import fitpath.PivotSpec
import org.junit.Assert.*
import org.junit.Test

class SofaShadowsTest {
    @Test fun flatFeetMatchTheSplayedLegsAndRiseIndependently() {
        val spec = PivotSpec()
        val flat = ShadowProjection(spec, 0.0)
        assertEquals(0f, flat.armWeight, 0f)
        for (end in listOf(-1, 1)) {
            assertEquals(.80 * end, flat.feet(end).offset, 1e-9)
            assertEquals(1f, flat.feet(end).weight, 0f)
        }
        val lifted = ShadowProjection(spec, 15.0)
        assertEquals(0f, lifted.feet(1).weight, 0f)
        assertTrue(lifted.feet(-1).weight in .01f..0.5f)
        assertTrue(lifted.feet(-1).offset > flat.feet(-1).offset)
    }

    @Test fun halfwayAndUprightHaveNoFootMarksEvenOnTheShortestSofa() {
        for (length in listOf(120.0, 180.0, 230.0)) {
            val spec = PivotSpec(length = length)
            for (angle in listOf(44.9, 45.0, 45.1, 60.0, 90.0)) {
                val shadow = ShadowProjection(spec, angle)
                assertEquals(0f, shadow.feet(-1).weight, 0f)
                assertEquals(0f, shadow.feet(1).weight, 0f)
            }
            val upright = ShadowProjection(spec, 90.0)
            assertEquals(spec.height, upright.reach, 1e-9)
            assertEquals(0.0, upright.armCenter, 1e-9)
            assertEquals(1f, upright.armWeight, 0f)
        }
    }

    @Test fun bodyAndArmrestBlendContinuouslyThroughHalfALift() {
        val spec = PivotSpec()
        val weights = listOf(44.9, 45.0, 45.1).map { ShadowProjection(spec, it).armWeight }
        assertEquals(.5f, weights[1], 1e-6f)
        assertTrue(weights.first() < weights[1] && weights[1] < weights.last())
        assertTrue(weights.last() - weights.first() < .004f)
    }
}
