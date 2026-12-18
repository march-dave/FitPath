package fitpath

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** Coordinates and dimensions are in centimeters. */
data class Point3(val x: Double, val y: Double, val z: Double) {
    init { require(x.isFinite() && y.isFinite() && z.isFinite()) }
}

fun measureDistance(first: Point3, second: Point3): Double =
    hypot(hypot(second.x - first.x, second.y - first.y), second.z - first.z)

enum class FitStatus { BLOCKED, TIGHT, CLEARS }

data class Clearance(
    val projectedWidthCm: Double,
    val leftGapCm: Double,
    val rightGapCm: Double,
    val status: FitStatus
) {
    val minimumGapCm: Double get() = minOf(leftGapCm, rightGapCm)
}

/**
 * Models fixed-yaw, straight movement through an unobstructed doorway.
 * Zero yaw is broadside. Positive offset shifts the object right of center.
 * Turn in open space before crossing; this does not model a turning path,
 * height, irregular furniture, or space before/after the opening.
 */
fun doorwayClearance(
    doorWidthCm: Double,
    objectWidthCm: Double,
    objectDepthCm: Double,
    yawDegrees: Double,
    offsetCm: Double = 0.0,
    tightGapCm: Double = 1.0
): Clearance {
    require(listOf(doorWidthCm, objectWidthCm, objectDepthCm).all { it.isFinite() && it > 0 })
    require(yawDegrees.isFinite() && offsetCm.isFinite())
    require(tightGapCm.isFinite() && tightGapCm >= 0)
    val yaw = Math.toRadians(yawDegrees % 180.0)
    val projectedWidth = objectWidthCm * abs(cos(yaw)) + objectDepthCm * abs(sin(yaw))
    val centeredGap = doorWidthCm / 2 - projectedWidth / 2
    val left = centeredGap + offsetCm
    val right = centeredGap - offsetCm
    val minimum = minOf(left, right)
    val status = when {
        minimum <= 1e-9 -> FitStatus.BLOCKED
        minimum < tightGapCm -> FitStatus.TIGHT
        else -> FitStatus.CLEARS
    }
    return Clearance(projectedWidth, left, right, status)
}
