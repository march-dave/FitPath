package fitpath

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Euclidean gap at the current pose, in cm. The floor and cutaway artwork are
 * excluded. Contact or penetration returns zero, never a negative distance.
 */
fun clearanceCm(s: PivotSpec, p: PivotPose): Double = clearance(s, p, null)

/** A point on the sofa's collision box nearest to the room, in centimetres. */
fun nearestSofaPointCm(s: PivotSpec, p: PivotPose): Point3 = nearestPoint(s, p).point

/** The surface beside the contact marker, independent of the planned route. */
fun nearestObstacle(s: PivotSpec, p: PivotPose): Obstacle = nearestPoint(s, p).obstacle

private fun nearestPoint(s: PivotSpec, p: PivotPose) = NearestPoint().also { clearance(s, p, it) }

// Only the marker needs a witness. The swept collision checks skip this work.
private class NearestPoint {
    lateinit var point: Point3
    lateinit var obstacle: Obstacle
    private var minimum = Double.POSITIVE_INFINITY
    private var overlap = Double.POSITIVE_INFINITY

    fun consider(a: Point3, b: Point3, t: Double, squared: Double, surface: Obstacle, inset: Double = 0.0) {
        // Prefer the exposed lip of a jamb or lintel, then the uppermost
        // contact, when an entire edge is equally close to the obstruction.
        val epsilon = 1e-10
        if (squared > minimum + epsilon) return
        val y = a.y + t * (b.y - a.y)
        if (abs(squared - minimum) <= epsilon) {
            if (inset > overlap + epsilon || abs(inset - overlap) <= epsilon && y <= point.y) return
        }
        minimum = squared
        overlap = inset
        obstacle = surface
        point = Point3(a.x + t * (b.x - a.x), y, a.z + t * (b.z - a.z))
    }
}

private fun clearance(s: PivotSpec, p: PivotPose, nearest: NearestPoint?): Double {
    val tilt = Math.toRadians(p.tilt)
    val turn = Math.toRadians(p.turn)
    val ct = cos(tilt)
    val st = sin(tilt)
    val ca = cos(turn)
    val sa = sin(turn)
    val top = s.length * abs(st) + s.height * abs(ct)
    val vertices = Array(8) { i ->
        val length = if (i and 1 == 0) -s.length / 2 else s.length / 2
        val height = if (i and 2 == 0) -s.height / 2 else s.height / 2
        val depth = if (i and 4 == 0) -s.depth / 2 else s.depth / 2
        val along = length * ct - height * st
        Point3(p.x + along * sa + depth * ca, top / 2 + length * st + height * ct,
            p.z - along * ca + depth * sa)
    }
    val corner = s.place == Place.CORNER
    val back = if (corner) -s.exitHall else -s.cabinDepth
    val center = if (corner) -s.hall / 2 else 0.0
    val half = minOf(s.door, if (corner) s.hall else s.cabinWidth) / 2
    val front = if (corner) 315.0 else 10.0
    val far = Double.NEGATIVE_INFINITY
    val gap = minOf(s.ceilingHeight - top, vertices.minOf { it.z } - back)
    if (nearest != null) for (v in vertices) {
        val above = s.ceilingHeight - v.y
        val behind = v.z - back
        val d = maxOf(0.0, minOf(above, behind))
        val surface = when {
            above <= behind -> Obstacle.CEILING
            corner -> Obstacle.HALL
            else -> Obstacle.CABIN
        }
        nearest.consider(v, v, 0.0, d * d, surface)
    }
    if (gap <= 0.0) return 0.0
    var minimum = gap * gap

    // A wall extends vertically, a lintel horizontally. Project onto XZ or
    // YZ respectively. The projection's outline is formed by projected edges
    // of the box, including its sloping top during a lift.
    fun wall(surface: Obstacle, lo: Double, hi: Double, offset: (Point3) -> Double) {
        for (i in vertices.indices) {
            val a = vertices[i]
            for (axis in 0..2) {
                val bit = 1 shl axis
                if (i and bit != 0) continue
                val b = vertices[i or bit]
                minimum = minOf(minimum, gapSquared(offset(a), a, offset(b), b, lo, hi, nearest, surface))
            }
        }
    }
    wall(Obstacle.DOOR, front - 10.0, front) { it.x - (center - half) }
    wall(Obstacle.DOOR, front - 10.0, front) { (center + half) - it.x }
    wall(Obstacle.DOOR, front - 10.0, front) { s.doorHeight - it.y }
    if (corner) {
        wall(Obstacle.HALL, far, front) { it.x + s.hall }
        wall(Obstacle.HALL, 0.0, front) { -it.x }
    } else {
        wall(Obstacle.CABIN, far, 0.0) { it.x + s.cabinWidth / 2 }
        wall(Obstacle.CABIN, far, 0.0) { s.cabinWidth / 2 - it.x }
        wall(Obstacle.CEILING, far, 0.0) { CABIN_HEIGHT - it.y }
    }
    // The swept path stops within 1e-9 cm of contact. Allow for reprojecting
    // that final pose from degrees and resolving the nearest edge again.
    val distance = sqrt(minimum)
    return if (distance <= 2e-9) 0.0 else distance
}

/** Squared distance from a segment to the solid region u <= 0, lo <= z <= hi. */
private fun gapSquared(
    u0: Double, a: Point3, u1: Double, b: Point3, lo: Double, hi: Double,
    nearest: NearestPoint?, surface: Obstacle
): Double {
    val z0 = a.z
    val du = u1 - u0
    val dz = b.z - z0
    val norm = du * du + dz * dz
    fun at(t: Double): Double {
        val offset = u0 + t * du
        val u = maxOf(0.0, offset)
        val z = z0 + t * dz
        val d = z - z.coerceIn(lo, hi)
        val squared = u * u + d * d
        nearest?.consider(a, b, t, squared, surface, maxOf(0.0, -offset))
        return squared
    }
    if (norm == 0.0) return at(0.0)
    // Within each region the distance is minimized at an endpoint, a face
    // crossing or the perpendicular projection of a wall corner.
    var best = minOf(at(0.0), at(1.0))
    fun consider(t: Double) {
        if (t in 0.0..1.0) best = minOf(best, at(t))
    }
    fun corner(z: Double) {
        if (dz != 0.0) consider((z - z0) / dz)
        consider(((z - z0) * dz - u0 * du) / norm)
    }
    if (du != 0.0) consider(-u0 / du)
    if (lo.isFinite()) corner(lo)
    corner(hi)
    return best
}
