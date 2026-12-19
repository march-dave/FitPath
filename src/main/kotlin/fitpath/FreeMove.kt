package fitpath

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Floor-supported manipulation. The pointer supplies desired poses, never a
 * new position to teleport to. Turn is continuous in degrees (it may cross
 * zero in either direction). Tilt is between flat and standing on one end.
 */
class FreeMove(val spec: PivotSpec) {
    private val corner = spec.place == Place.CORNER
    private val home = (if (corner) planCorner(spec) else planElevator(spec)).sample(0.0).pose
    private val radius = hypot(hypot(spec.length, spec.height), spec.depth) / 2

    var pose = home
        private set
    var gap = clearance(pose)
        private set

    val delivered: Boolean
        get() {
            val (rx, rz) = footprint(pose)
            return pose.z + rz < 0 && (!corner || pose.x - rx > 0)
        }

    fun reset() {
        pose = home
        gap = clearance(home)
    }

    /** A release may align the box, but must never push it partway into
     * an obstacle. Check the direct angular sweep without wall sliding. */
    fun alignOnRelease() {
        fun nearAxis(angle: Double): Double {
            val axis = (angle / 90.0).roundToInt() * 90.0
            return if (abs(axis - angle) <= 3.0) axis else angle
        }
        val from = pose
        val before = gap
        val target = from.copy(turn = nearAxis(from.turn), tilt = nearAxis(from.tilt))
        if (target == from || before < .1) return
        if (!advance(target) || gap < .1) {
            pose = from
            gap = before
        }
    }

    /** Returns true if the requested movement was constrained. */
    fun moveTo(target: PivotPose): Boolean {
        if (!target.x.isFinite() || !target.z.isFinite() ||
            !target.turn.isFinite() || !target.tilt.isFinite()) return true

        // Bound work per input event even when a pointer goes off the canvas.
        val end = PivotPose(target.x.coerceIn(-500.0, 500.0), target.z.coerceIn(-300.0, 700.0),
            target.turn.coerceIn(pose.turn - 360, pose.turn + 360), target.tilt.coerceIn(0.0, 90.0))
        val dx = end.x - pose.x
        val dz = end.z - pose.z
        val turn = end.turn - pose.turn
        val tilt = end.tilt - pose.tilt
        val steps = ceil(maxOf(hypot(dx, dz) / 3.0, abs(turn), abs(tilt))).toInt()
        var blocked = false
        for (i in 1..steps) {
            val start = pose
            val next = if (i == steps && !blocked) end else
                PivotPose(start.x + dx / steps, start.z + dz / steps,
                    start.turn + turn / steps, start.tilt + tilt / steps)
            if (advance(next)) continue
            // Use only the unspent part of this increment. This lets a hand
            // slide along a wall without building up motion behind the wall.
            blocked = true
            if (dx != 0.0 && dz != 0.0 || turn != 0.0 || tilt != 0.0) {
                if (dx != 0.0) advance(pose.copy(x = next.x))
                if (dz != 0.0) advance(pose.copy(z = next.z))
                if (turn != 0.0) advance(pose.copy(turn = next.turn))
                if (tilt != 0.0) advance(pose.copy(tilt = next.tilt))
            }
            if (pose == start) break
        }
        return blocked || end != target
    }

    /**
     * A corner sweeps at most radius × angle. During a lift the center
     * also rises by at most that amount. The sum bounds the travel of
     * every point of the moving box. If the gaps at the two ends add up
     * to more than this travel, the segment cannot touch a wall in between.
     * Otherwise bisect chronologically until safe or stopped just short.
     */
    private fun advance(to: PivotPose): Boolean {
        val from = pose
        val travel = hypot(to.x - from.x, to.z - from.z) +
            radius * Math.toRadians(abs(to.turn - from.turn) + 2 * abs(to.tilt - from.tilt))
        val nextGap = clearance(to)
        if (nextGap > .025 && gap + nextGap > travel) {
            pose = to
            gap = nextGap
            return true
        }
        if (travel < .005) return false
        val middle = PivotPose((from.x + to.x) / 2, (from.z + to.z) / 2,
            (from.turn + to.turn) / 2, (from.tilt + to.tilt) / 2)
        return advance(middle) && advance(to)
    }

    private fun footprint(p: PivotPose): Pair<Double, Double> {
        val t = Math.toRadians(p.tilt)
        val a = Math.toRadians(p.turn)
        val along = (spec.length * cos(t) + spec.height * sin(t)) / 2
        val across = spec.depth / 2
        val s = abs(sin(a))
        val c = abs(cos(a))
        return (along * s + across * c) to (along * c + across * s)
    }

    private fun clearance(p: PivotPose): Double {
        val (rx, rz) = footprint(p)
        // Match the visible floor edges in PivotRoom. The open end of the
        // exit hall extends farther right than the front room.
        val floor = if (corner) {
            val center = -spec.hall / 2
            minOf(642 - p.z - rz, p.x - rx - (center - 270), 421 - p.x - rx,
                maxOf(center + 270 - p.x - rx, 315 - p.z - rz))
        } else {
            minOf(341 - p.z - rz, 250 - abs(p.x) - rx)
        }
        return minOf(floor, clearanceCm(spec, p))
    }
}
