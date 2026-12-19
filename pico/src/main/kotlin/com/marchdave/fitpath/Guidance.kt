package com.marchdave.fitpath

import fitpath.Obstacle
import fitpath.Phase
import fitpath.PivotPose
import fitpath.PivotRoute
import fitpath.PivotSpec
import fitpath.nearestObstacle
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

internal const val STEP_COUNT = 21
private const val STEP_GAP_CM = 40.0
private const val ROUTE_SAMPLES = 320

/** The exit slides sideways across a stationary view. Split it by metres,
 * including on unequal plans. The easing makes equal time slices uneven. */
internal fun PivotRoute.practiceStops(): List<Double> {
    val start = breaks.lastOrNull() ?: return breaks
    if (sample(1.0).phase != Phase.EXIT) return breaks
    val x = sample(start).pose.x
    val distance = sample(1.0).pose.x - x
    val grips = ceil(distance / 90.0).toInt()
    return breaks + (1 until grips).map { i ->
        val target = x + distance * i / grips
        var lo = start
        var hi = 1.0
        repeat(20) {
            val mid = (lo + hi) * .5
            if (sample(mid).pose.x < target) lo = mid else hi = mid
        }
        hi
    }
}

internal data class Step(val x: Float, val z: Float, val yaw: Float, val progress: Double)

private fun PivotPose.floorDistance(other: PivotPose) = hypot(x - other.x, z - other.z)

/** Distribute the available lights over the full floor path. An in-place
 * lift adds no distance and a blocked route ends at the last valid pose. */
internal fun PivotRoute.steps(): List<Step> = buildList {
    val poses = Array(ROUTE_SAMPLES + 1) { sample(it.toDouble() / ROUTE_SAMPLES).pose }
    val distance = DoubleArray(poses.size)
    for (i in 1..poses.lastIndex) {
        distance[i] = distance[i - 1] + poses[i].floorDistance(poses[i - 1])
    }
    val count = minOf(STEP_COUNT, (distance.last() / STEP_GAP_CM).toInt())
    if (count == 0) return@buildList
    val spacing = distance.last() / count
    var previous = poses.first()
    for (i in 1..poses.lastIndex) {
        val p = poses[i]
        // Reserve the final light for the destination. At a bend the straight
        // gap between lights can be shorter than the distance along the path.
        if (i < poses.lastIndex && (size >= count - 1 || distance[i] < (size + 1) * spacing ||
                p.floorDistance(poses.last()) < STEP_GAP_CM)) continue
        if (p.floorDistance(previous) < STEP_GAP_CM) continue
        val dx = p.x - previous.x
        val dz = p.z - previous.z
        add(Step(p.x.toFloat() / 100, p.z.toFloat() / 100,
            Math.toDegrees(atan2(-dx, -dz)).toFloat(), i.toDouble() / ROUTE_SAMPLES))
        previous = p
    }
}

internal fun PivotPose.top(spec: PivotSpec): Float {
    val radians = Math.toRadians(tilt)
    return ((spec.length * sin(radians) + spec.height * cos(radians)) / 100).toFloat()
}

internal val Coach.phase get() = route.sample(progress).phase

internal val Coach.turnHint get() = when {
    scene == Scene.SOFA -> turnByDrag || lesson == Lesson.ROTATE
    manual || firstTry -> turnByDrag
    else -> !returning && !blocked && !delivered && phase == Phase.TURN
}

/** A planned minimum only describes the guided carry, including guided practice. */
internal val Coach.guidedMinimum: Double? get() = if (showingPlan) route.minimumGap else null

internal val Coach.spareText: String? get() =
    if (delivered) guidedMinimum?.let { "${it.cm()} to spare" } else null

// The solver keeps continuous angles across revolutions. Round only the displayed value.
internal fun Double.angleText(): String {
    val degrees = (this % 360.0).roundToInt()
    val signed = when {
        degrees > 180 -> degrees - 360
        degrees <= -180 -> degrees + 360
        else -> degrees
    }
    return "$signed°"
}

/** The planned obstacle can be unrelated to where a free drag actually stopped. */
internal val Coach.contactObstacle: Obstacle? get() = when {
    !blocked -> null
    !manual -> route.obstacle
    cornerContact -> Obstacle.CORNER
    else -> nearestObstacle(spec, pose)
}

internal val Coach.contactCue: String get() = when (contactObstacle) {
    Obstacle.CORNER -> "Corner"
    Obstacle.CEILING -> "Ceiling"
    Obstacle.DOOR -> "Door"
    Obstacle.HALL -> "Wall"
    Obstacle.CABIN -> "Cabin"
    null -> "Blocked"
}

internal val Coach.actionTitle: String get() = when {
    blocked -> when (contactObstacle) {
        Obstacle.CORNER -> "Blocked at the turn"
        Obstacle.CABIN -> if (manual) "At the cabin wall" else "Cabin too small"
        Obstacle.CEILING -> "Ceiling too low"
        Obstacle.DOOR -> "Blocked at the door"
        Obstacle.HALL -> if (manual) "At the wall" else "Hall too narrow"
        null -> "Blocked"
    }
    returning -> "Back up to the start"
    delivered -> spareText?.let { "Fits! $it" } ?: "Delivered"
    practicing && progress == 0.0 -> "Your turn"
    firstTry -> "Will it fit?"
    manual && tiltByDrag -> "Tilting and turning"
    manual -> if (turnByDrag) "Turning by hand" else "Moving by hand"
    else -> when (phase) {
        Phase.LIFT -> "Stand the sofa on end"
        Phase.ENTER -> "Move through the door"
        Phase.ALIGN -> "Line up with the wall"
        Phase.TURN -> "Pivot around the corner"
        Phase.EXIT -> "Slide into the exit hall"
        Phase.PARK -> "Center in the cabin"
        Phase.RETURN -> "Lower the sofa"
    }
}
