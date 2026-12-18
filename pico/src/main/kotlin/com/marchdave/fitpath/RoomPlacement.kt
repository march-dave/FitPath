package com.marchdave.fitpath

import fitpath.PivotSpec
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** Width and depth of a rectangle the user has checked, in stage metres. */
internal data class FloorBounds(val width: Double, val depth: Double)

internal enum class AreaSize(val label: String) {
    COMPACT("Compact"), STANDARD("Standard"), TURN("Full turn");

    fun bounds(spec: PivotSpec): FloorBounds {
        val length = spec.length / 100
        val depth = spec.depth / 100
        return when (this) {
            COMPACT -> FloorBounds(length + .10, depth + .10)
            STANDARD -> FloorBounds(length + .50, depth + .60)
            TURN -> {
                val side = ceil(hypot(length, depth) * 10) / 10 + .10
                FloorBounds(side, side)
            }
        }
    }
}

/** The floor marker has a stage pose. Once confirmed, the sofa moves in its
 * local coordinates. No unobserved physical obstacles are inferred here. */
internal data class RoomPlacement(
    val x: Float = .70f, val z: Float = -3.42f, val heading: Float = 0f,
    val size: AreaSize = AreaSize.STANDARD,
    val checked: FloorBounds? = null,
    val leftRight: Double = 0.0, val frontBack: Double = 0.0, val yaw: Double = 0.0
) {
    val editing get() = checked == null
    fun area(spec: PivotSpec) = checked ?: size.bounds(spec)

    fun edit(next: AreaSize = size) = RoomPlacement(x, z, heading, next)
    fun confirm(spec: PivotSpec) = copy(checked = size.bounds(spec)).center(spec)

    fun center(spec: PivotSpec): RoomPlacement {
        if (editing) return RoomPlacement(size = size)
        val centered = copy(leftRight = 0.0, frontBack = 0.0, yaw = 0.0)
        if (centered.gap(spec) < 0.0) return centered.edit()
        return if (size != AreaSize.COMPACT && centered.canTurn(spec, -12.0))
            centered.copy(yaw = -12.0) else centered
    }

    // Half extents of the entire rotated sofa, including armrests and back.
    private fun roomForCenter(spec: PivotSpec): Pair<Double, Double> {
        val angle = Math.toRadians(yaw)
        val c = abs(cos(angle))
        val s = abs(sin(angle))
        val space = area(spec)
        return (space.width / 2 - (spec.length * c + spec.depth * s) / 200) to
            (space.depth / 2 - (spec.length * s + spec.depth * c) / 200)
    }

    fun gap(spec: PivotSpec): Double {
        val (u, v) = roomForCenter(spec)
        return minOf(u - abs(leftRight), v - abs(frontBack))
    }

    fun move(spec: PivotSpec, dx: Float, dz: Float): RoomPlacement {
        if (editing) return copy(x = (x + dx).coerceIn(-3.5f, 3.5f),
            z = (z + dz).coerceIn(-6.5f, -1.35f))
        val angle = Math.toRadians(heading.toDouble())
        val localX = dx * cos(angle) - dz * sin(angle)
        val localZ = dx * sin(angle) + dz * cos(angle)
        val (u, v) = roomForCenter(spec)
        val side = maxOf(0.0, u)
        val depth = maxOf(0.0, v)
        return copy(leftRight = (leftRight + localX).coerceIn(-side, side),
            frontBack = (frontBack + localZ).coerceIn(-depth, depth))
    }

    // A 180° turn has identical end poses, but the long side sweeps through
    // the short side of the floor area. Check each intermediate extremum.
    private fun canTurn(spec: PivotSpec, degrees: Double): Boolean {
        val bounds = checkNotNull(checked)
        val start = Math.toRadians(yaw)
        val end = Math.toRadians(yaw + degrees)
        fun within(a: Double, b: Double, available: Double): Boolean {
            fun extent(t: Double) = a * abs(cos(t)) + b * abs(sin(t))
            // A drag clamped exactly to the edge can round up by an ULP
            // in centimetres. It must still be possible to rotate away.
            if (extent(start) > available + 1e-9 || extent(end) > available) return false
            if (hypot(a, b) <= available) return true
            val lo = minOf(start, end)
            val hi = maxOf(start, end)
            fun hits(peak: Double) = peak + PI * ceil((lo - peak) / PI) <= hi
            val peak = atan2(b, a)
            return !hits(peak) && !hits(-peak)
        }
        return within(spec.length, spec.depth, (bounds.width / 2 - abs(leftRight)) * 200) &&
            within(spec.depth, spec.length, (bounds.depth / 2 - abs(frontBack)) * 200)
    }

    fun turn(spec: PivotSpec, degrees: Float): RoomPlacement {
        if (editing) return copy(heading = (heading - degrees) % 360f)
        val change = -degrees.toDouble().coerceIn(-360.0, 360.0)
        var fraction = 1.0
        if (!canTurn(spec, change)) {
            fraction = 0.0
            var blocked = 1.0
            repeat(24) {
                val mid = (fraction + blocked) / 2
                if (canTurn(spec, change * mid)) fraction = mid else blocked = mid
            }
        }
        return copy(yaw = (yaw + change * fraction) % 360.0)
    }
}
