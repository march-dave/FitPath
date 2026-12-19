package fitpath

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * One witness to the planned minimum. Points are in world cm. Horizontal
 * dimensions lie on the floor, overhead dimensions retain their real heights.
 * A collision has coincident endpoints, so its orientation is explicit.
 */
data class RoutePinch(
    val progress: Double,
    val pose: PivotPose,
    val sofa: Point3,
    val wall: Point3,
    val gapCm: Double,
    val vertical: Boolean
)

/** Locate an event on the eased route without quantizing it to a playback frame. */
private inline fun PivotRoute.firstPose(reached: (PivotPose) -> Boolean): Double {
    var lo = 0.0
    var hi = 1.0
    repeat(40) {
        val mid = (lo + hi) / 2
        if (reached(sample(mid).pose)) hi = mid else lo = mid
    }
    return hi
}

/** Evaluate once per planned carry. A manual or unmeasured route has no verdict. */
fun PivotRoute.tightestPoint(spec: PivotSpec): RoutePinch? {
    val end = sample(1.0).pose
    val front = if (spec.place == Place.CORNER) DOOR_FRONT else JAMB_FRONT
    if (!fits) {
        val overhead = when (obstacle) {
            Obstacle.CEILING -> spec.ceilingHeight
            Obstacle.DOOR -> spec.doorHeight.takeIf { spec.depth < spec.door - 1e-9 }
            Obstacle.CABIN -> CABIN_HEIGHT.takeIf {
                spec.depth < spec.cabinWidth && (if (end.tilt == 90.0) spec.length else spec.height) >= it
            }
            else -> null
        }
        val contact = when {
            obstacle == Obstacle.DOOR && overhead == null -> Point3(end.x + spec.door / 2, 0.0, front)
            else -> nearestSofaPointCm(spec, end).copy(y = overhead ?: 0.0)
        }
        return RoutePinch(1.0, end, contact, contact, 0.0, overhead != null)
    }

    val gap = minimumGap ?: return null
    val factor = limitingFactor ?: return null
    // fitReport plans both orientations for a single input spec.
    val reach = if (end.tilt == 90.0) spec.height else spec.length
    val elbow = if (factor == ClearanceLimit.CORNER) spec.innerCornerAngle(gap) else null
    val t = when (factor) {
        ClearanceLimit.DOOR_WIDTH, ClearanceLimit.DOOR_HEIGHT -> firstPose { it.z - reach / 2 <= front }
        ClearanceLimit.CORNER -> firstPose { it.turn >= (elbow ?: 45.0) }
        ClearanceLimit.CEILING -> if (end.tilt == 0.0) 0.0 else {
            val peak = Math.toDegrees(atan2(spec.length, spec.height))
            firstPose { it.tilt >= peak }
        }
        else -> 1.0 // Parked in the cabin.
    }
    val p = sample(t).pose
    fun at(sofa: Point3, wall: Point3) = RoutePinch(t, p, sofa, wall, gap, sofa.y != wall.y)
    fun headroom(z: Double, y: Double) = at(Point3(p.x, y - gap, z), Point3(p.x, y, z))
    fun side(z: Double, width: Double) =
        at(Point3(p.x + spec.depth / 2, 0.0, z), Point3(p.x + width / 2, 0.0, z))
    return when (factor) {
        ClearanceLimit.CEILING -> headroom(p.z, spec.ceilingHeight)
        ClearanceLimit.DOOR_HEIGHT -> headroom(front, spec.doorHeight)
        ClearanceLimit.DOOR_WIDTH -> side(front, spec.door)
        ClearanceLimit.CABIN_HEIGHT -> headroom(p.z, CABIN_HEIGHT)
        ClearanceLimit.CABIN_WIDTH -> side(p.z, spec.cabinWidth)
        ClearanceLimit.CABIN_DEPTH -> at(Point3(p.x, 0.0, p.z - reach / 2), Point3(p.x, 0.0, -spec.cabinDepth))
        ClearanceLimit.CORNER -> {
            val angle = Math.toRadians(p.turn)
            val c = cos(angle)
            val s = sin(angle)
            if (elbow != null) {
                // At the critical angle the inside corner projects onto the long face.
                at(Point3(-gap * c, 0.0, -gap * s), Point3(0.0, 0.0, 0.0))
            } else {
                // When a narrow hall sets the margin, the outer wall attains
                // the minimum throughout TURN even if the elbow never does.
                val x = p.x + (reach * s - spec.depth * c) / 2
                at(Point3(x, 0.0, -spec.exitHall + gap), Point3(x, 0.0, -spec.exitHall))
            }
        }
    }
}
