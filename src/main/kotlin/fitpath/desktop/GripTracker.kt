package fitpath.desktop

import kotlin.math.atan2
import kotlin.math.hypot

/** Deltas use mirrored, normalized camera coordinates. Clockwise turns are positive degrees. */
data class GripMotion(
    val hands: List<HandPoints>,
    val held: List<Boolean>,
    val dx: Double = 0.0,
    val dy: Double = 0.0,
    val turn: Double = 0.0
)

/** Feed one update per fresh observation, including empty observations on tracking loss. */
class GripTracker {
    private data class Track(val raw: HandPoints, val cursor: HandPoints, val held: Boolean)
    private var previous = emptyList<Track>()
    private var lastMillis = 0L

    fun reset() {
        previous = emptyList()
        lastMillis = 0L
    }

    fun update(points: List<HandPoints>, millis: Long): GripMotion {
        val dt = millis - lastMillis
        if (dt !in 0L..200L) reset()
        lastMillis = millis
        val valid = points.filter {
            it.x in 0.0..1.0 && it.y in 0.0..1.0 && it.pinch.isFinite() && it.pinch >= 0
        }.take(2)
        val pairs = associateHands(valid)
        // A sudden large jump is usually a different hand. Never pull the object to it.
        val anchors = pairs.map { (old, point) -> old?.takeIf { distance(it.raw,point) < .32 } }
        val held = pairs.mapIndexed { i, (_, point) ->
            if (anchors[i]?.held == true) point.pinch < .53 else point.pinch <= .34
        }
        val active = held.indices.filter { held[it] }
        // Grabbing, releasing or changing the set of gripping hands establishes a new
        // origin. Motion of a spare open hand must not affect a one-handed drag.
        val dragging = active.isNotEmpty() && active.size == previous.count { it.held } &&
            active.all { anchors[it]?.held == true }
        previous = pairs.mapIndexed { i, (_, point) ->
            val prior = anchors[i]
            val cursor = if (prior == null || held[i] && !dragging) point
                else smooth(prior.cursor, point, dt)
            Track(point, cursor, held[i])
        }
        val hands = previous.map { it.cursor }
        if (!dragging) return GripMotion(hands, held)

        val dx = active.sumOf { hands[it].x - anchors[it]!!.cursor.x } / active.size
        val dy = active.sumOf { hands[it].y - anchors[it]!!.cursor.y } / active.size
        val turn = if (active.size == 2)
            rotation(anchors[0]!!.cursor, anchors[1]!!.cursor, hands[0], hands[1])
        else 0.0
        return GripMotion(hands, held, dx, dy, turn)
    }

    // Vision doesn't promise a stable hand order. With at most two detections
    // we can compare both assignments and retain the nearest previous identities.
    private fun associateHands(points: List<HandPoints>): List<Pair<Track?, HandPoints>> {
        if (previous.isEmpty() || points.isEmpty()) return points.map { null to it }
        if (points.size == 1) {
            val point = points.first()
            return listOf(previous.minBy { distance(it.raw,point) } to point)
        }
        val first = previous.first()
        val second = previous.getOrNull(1)
        val (a,b) = points
        // Squared costs prevent reversed IDs when both hands slide farther
        // than their spacing along the same line.
        fun squared(p: HandPoints, q: HandPoints) = distance(p,q).let { it * it }
        fun cost(x: HandPoints, y: HandPoints) =
            squared(first.raw, x) + if (second == null) 0.0 else squared(second.raw, y)
        return if (cost(a,b) <= cost(b,a)) listOf(first to a, second to b)
            else listOf(first to b, second to a)
    }

    private fun distance(a: HandPoints, b: HandPoints) = hypot(a.x - b.x, a.y - b.y)

    private fun smooth(old: HandPoints, point: HandPoints, dt: Long): HandPoints {
        val d = distance(old,point)
        // Hold still for small tracking noise, but follow deliberate movements without lag.
        val gain = if (d <= .002) 0.0 else maxOf(dt / 90.0, .2, d / .035).coerceAtMost(1.0)
        return point.copy(x = old.x + (point.x - old.x) * gain, y = old.y + (point.y - old.y) * gain)
    }

    private fun rotation(a: HandPoints, b: HandPoints, c: HandPoints, d: HandPoints): Double {
        // Overlapping hands cannot define a reliable axis. Resume from a fresh
        // baseline when both hands separate again.
        if (distance(a,b) < .08 || distance(c,d) < .08) return 0.0
        val x = b.x - a.x
        val y = b.y - a.y
        val u = d.x - c.x
        val v = d.y - c.y
        return Math.toDegrees(atan2(x*v - y*u, x*u + y*v))
    }
}
