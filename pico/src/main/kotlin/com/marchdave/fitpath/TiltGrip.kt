package com.marchdave.fitpath

import kotlin.math.abs
import kotlin.math.hypot

/** Pointer displacements in metres. Each grip starts with a fresh direction. */
internal class TiltGrip {
    private enum class Direction { LIFT, TURN, BOTH }

    private var direction: Direction? = null
    private var x = 0f
    private var y = 0f
    private var recentX = 0f
    private var recentY = 0f

    val started get() = direction != null

    fun drag(dx: Float, dy: Float): Pair<Float, Float>? {
        x += dx
        y += dy
        val previous = direction
        if (previous == null) {
            if (hypot(x, y) < GRIP_THRESHOLD_METRES) return null
            direction = classify(x, y)
            return filter(x, y)
        }

        // Keep the original anchor through minor drift. A distinct new stroke
        // (e.g. sideways after a lift) can change the axis without a regrip.
        recentX += dx
        recentY += dy
        if (hypot(recentX, recentY) < .04f) return filter(dx, dy)
        val strokeX = recentX
        val strokeY = recentY
        recentX = 0f
        recentY = 0f
        val stroke = classify(strokeX, strokeY)
        val clearChange = stroke != previous && (stroke != Direction.BOTH ||
            classify(strokeX, strokeY, .35f) == Direction.BOTH)
        if (clearChange) {
            x = strokeX
            y = strokeY
        }
        direction = classify(x, y)
        // Only replay the newly active component. Never apply drift from earlier strokes.
        return filter(if (previous == Direction.LIFT) strokeX else dx,
            if (previous == Direction.TURN) strokeY else dy)
    }

    // Up to 4 mm of relative noise between two samples with ±2 mm jitter.
    private fun classify(dx: Float, dy: Float, ratio: Float = .15f) = when {
        abs(dx) <= ratio * abs(dy) + .004f -> Direction.LIFT
        abs(dy) <= ratio * abs(dx) + .004f -> Direction.TURN
        else -> Direction.BOTH
    }

    private fun filter(dx: Float, dy: Float): Pair<Float, Float>? = when (direction) {
        null -> null
        Direction.LIFT -> 0f to dy
        Direction.TURN -> dx to 0f
        Direction.BOTH -> dx to dy
    }
}
