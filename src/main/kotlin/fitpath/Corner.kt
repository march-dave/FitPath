package fitpath

import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.sin

internal const val DOOR_FRONT = 315.0
private const val DOOR_BACK = 305.0
// Leave a small margin when demonstrating a blocked turn or suggesting a
// shorter size. A successful route uses the full available turning space.
private const val DEMO_MARGIN = 2.0
private const val CONTACT = 1e-9

private data class CornerLeg(val phase: Phase, val travel: Double, val pose: (Double) -> PivotPose)

private inline fun firstAngle(high: Double, reached: (Double) -> Boolean): Double {
    var lo = 0.0
    var hi = high
    repeat(52) {
        val mid = (lo + hi) / 2
        if (reached(mid)) hi = mid else lo = mid
    }
    return hi
}

/**
 * A and B are distances from the inside corner to the entry and exit outer
 * walls. With the rectangle as close as possible to both outer walls, the
 * gap on its depth axis is A cos(t) + B sin(t) - D - L sin(t) cos(t).
 * When both halls admit D this is the limiting separating axis. Every
 * continuous quarter-turn must traverse the angle with the smallest L limit.
 */
private class Bend(val a: Double, val b: Double, val d: Double) {
    // Sign of d/dt [(A cos(t) + B sin(t) - D) / (sin(t) cos(t))].
    // Its numerator increases only where 3(A cos(t) + B sin(t)) > 4D,
    // a single interval. For A,B >= D it crosses from - to + exactly once.
    private fun slope(t: Double): Double {
        val s = sin(t)
        val c = cos(t)
        return b*s*s*s - a*c*c*c + d*(c*c - s*s)
    }

    // If the requested margin consumes a whole side gap, a == d or b == d.
    // The endpoint may also have zero slope numerator. Bisect only interior
    // angles: just after 0 the sign is negative and just before pi/2 positive.
    fun neck() = firstAngle(PI / 2) { slope(it) >= 0 }

    fun limit(): Double {
        val t = neck()
        return (a * cos(t) + b * sin(t) - d) / (sin(t) * cos(t))
    }

    fun contactAngle(length: Double): Double? {
        fun contact(t: Double): Boolean {
            val s = sin(t)
            val c = cos(t)
            return length*s + d*c >= a - CONTACT && length*c + d*s >= b - CONTACT &&
                length*s*c + d >= a*c + b*s - CONTACT
        }
        if (b >= d) return firstAngle(neck(), ::contact)

        // A narrower exit may cause contact during rotation or on the final
        // slide. Before sin(t) = B/D, test the first local minimum, if any.
        // Afterwards the X span alone decides contact, peaking at atan(L/D).
        val split = asin(b / d)
        val peak = minOf(split, atan2(b, a) + acos((4 * d / (3 * hypot(a, b))).coerceAtMost(1.0)))
        if (slope(peak) > 0.0) {
            val early = firstAngle(peak) { slope(it) >= 0 }
            if (contact(early)) return firstAngle(early, ::contact)
        }
        val last = maxOf(split, atan2(length, d))
        return if (contact(last)) firstAngle(last, ::contact) else null
    }
}

/** Only a turn limited by the elbow itself reaches the chosen gap there. */
internal fun PivotSpec.innerCornerAngle(gap: Double): Double? {
    if (gap >= (minOf(hall, exitHall) - depth) / 2) return null
    return Math.toDegrees(Bend(hall - gap, exitHall - gap, depth + gap).neck())
}

fun planCorner(spec: PivotSpec): PivotRoute {
    val h = spec.hall
    val exit = spec.exitHall
    val d = spec.depth
    val l = if (spec.upright) spec.height else spec.length
    val height = if (spec.upright) spec.length else spec.height
    val mid = -h / 2
    val diagonal = hypot(spec.length, spec.height)
    // Keep the full lift sweep clear of the jamb even at a very wide door.
    val startZ = DOOR_FRONT + diagonal / 2 + maxOf(20.0, spec.doorSideGap)
    val tilt = if (spec.upright) 90.0 else 0.0
    val blockedWidth = d >= minOf(h, spec.door) - CONTACT
    val exitBlocked = d >= exit - CONTACT
    val turnLimit = if (blockedWidth || exitBlocked) null else Bend(h, exit, d).limit()
    val flatLimit = turnLimit?.takeIf {
        spec.height < minOf(spec.doorHeight, spec.ceilingHeight) - CONTACT
    }

    // Leave m on the outside of the turn and require m on the inside as well.
    fun limitWithGap(m: Double) = Bend(h - m, exit - m, d + m).limit()
    val legs = mutableListOf<CornerLeg>()

    fun finish(hit: Obstacle? = null, cornerGap: Double? = null): PivotRoute {
        val shorter = if (hit != null && flatLimit != null && spec.length >= flatLimit - CONTACT) {
            val gap = minOf(DEMO_MARGIN, (minOf(h, exit) - d) / 2)
            val safe = floor(limitWithGap(gap) / 10) * 10
            val candidate = if (safe >= 120) safe else floor((flatLimit - CONTACT) / 10) * 10
            candidate.takeIf { it >= 120 && it < spec.length }
        } else null
        val total = legs.sumOf { it.travel }
        val gap = cornerGap?.let { spec.entryClearance().limitedBy(it, ClearanceLimit.CORNER) }
        return PivotRoute(hit, flatLimit, shorter, gap?.cm, gap?.factor, cornerGap) { t ->
            var remaining = t.coerceIn(0.0, 1.0) * total
            var i = 0
            while (i < legs.lastIndex && remaining > legs[i].travel) {
                remaining -= legs[i++].travel
            }
            val leg = legs[i]
            val u = (remaining / leg.travel).coerceIn(0.0, 1.0)
            PivotFrame(leg.pose(u * u * (3 - 2 * u)), leg.phase)
        }
    }

    if (spec.height >= spec.ceilingHeight - CONTACT) {
        return PivotRoute(Obstacle.CEILING, null, null) {
            PivotFrame(PivotPose(mid, startZ), if (spec.upright) Phase.LIFT else Phase.ENTER)
        }
    }
    if (spec.upright) {
        // The bottom edge stays on the floor. Height during the lift is
        // length*sin(tilt) + height*cos(tilt), which peaks at the diagonal.
        val hitsCeiling = diagonal >= spec.ceilingHeight - CONTACT
        val end = if (hitsCeiling) {
            atan2(spec.length, spec.height) - acos((spec.ceilingHeight / diagonal).coerceAtMost(1.0))
        } else PI / 2
        legs += CornerLeg(Phase.LIFT, diagonal * end / 2) { u ->
            PivotPose(mid, startZ, tilt = Math.toDegrees(end) * u)
        }
        if (hitsCeiling) return finish(Obstacle.CEILING)
    }

    val entryHit = when {
        blockedWidth && h <= spec.door -> Obstacle.HALL
        blockedWidth || height >= spec.doorHeight - CONTACT -> Obstacle.DOOR
        else -> null
    }
    val blockedTurn = turnLimit == null || l >= turnLimit - CONTACT
    // The centred poses before and after rotation bound the possible margin.
    // Increase it until the inside corner would leave less room than the
    // outside walls. This optimizes the bend independently of a narrow door.
    val side = ((if (exitBlocked) h else minOf(h, exit)) - d) / 2
    val margin = if (entryHit != null || blockedTurn) minOf(DEMO_MARGIN, side)
    else if (l <= limitWithGap(side)) side
    else {
        var lo = 0.0
        var hi = side
        repeat(48) {
            val m = (lo + hi) / 2
            if (l < limitWithGap(m)) lo = m else hi = m
        }
        lo
    }
    // Do not start moving sideways until the rear of the sofa clears the
    // jamb by the chosen margin. The subsequent alignment only moves away.
    val entryZ = if (entryHit != null) DOOR_FRONT + l / 2 else DOOR_BACK - maxOf(15.0, margin) - l / 2
    legs += CornerLeg(Phase.ENTER, startZ - entryZ) { u ->
        PivotPose(mid, startZ + (entryZ - startZ) * u, tilt = tilt)
    }
    if (entryHit != null) return finish(entryHit)

    val edgeX = -h + margin
    val edgeZ = -exit + margin
    fun turning(a: Double): PivotPose {
        val c = cos(a)
        val s = sin(a)
        return PivotPose(edgeX + (l * s + d * c) / 2, edgeZ + (l * c + d * s) / 2,
            Math.toDegrees(a), tilt)
    }
    val start = turning(0.0)
    legs += CornerLeg(Phase.ALIGN, hypot(start.x - mid, start.z - entryZ)) { u ->
        PivotPose(mid + (start.x - mid) * u, entryZ + (start.z - entryZ) * u, tilt = tilt)
    }

    val contact = if (blockedTurn) Bend(-edgeX, -edgeZ, d).contactAngle(l) else null
    val endAngle = contact ?: (PI / 2)
    legs += CornerLeg(Phase.TURN, endAngle * hypot(l, d)) { u -> turning(endAngle * u) }
    if (contact != null) return finish(if (exitBlocked) Obstacle.HALL else Obstacle.CORNER)

    val end = turning(endAngle)
    val endX = if (exitBlocked) -l / 2 else 200.0
    val endZ = if (exitBlocked) end.z else -exit / 2
    legs += CornerLeg(Phase.EXIT, hypot(endX - end.x, endZ - end.z)) { u ->
        PivotPose(end.x + (endX - end.x) * u, end.z + (endZ - end.z) * u, 90.0, tilt)
    }
    // The route reaches the outer-wall margin throughout TURN. limitWithGap
    // guarantees the inside corner leaves at least the same margin.
    return if (exitBlocked) finish(Obstacle.HALL)
    else finish(cornerGap = margin)
}
