package com.marchdave.fitpath

import fitpath.Point3
import kotlin.math.abs
import kotlin.math.ceil

/** Room coordinates in metres. Inset each opening by the cushion's soft radius.
 * Keep the same staging limits as FreeMove, even when a wall is cut away. */
internal fun RoomPlan.limitCushion(previous: Point3, requested: Point3, radius: Double): Point3 {
    if (scene == Scene.SOFA) return requested
    val lift = scene == Scene.ELEVATOR
    val mid = center / 100
    val frontEdge = front / 100 + radius
    val backEdge = front / 100 - .10 - radius
    val top = ceiling / 100 - radius
    val foyer = (if (lift) 2.50 else 2.70) - radius
    val opening = width / 200 - radius

    // Project onto the closest walkable volume. Adjacent volumes meet at
    // the faces of the inset doorway. A blocked normal still allows sliding.
    fun constrain(x: Double, y: Double, z: Double): Point3 {
        var nearest = Double.POSITIVE_INFINITY
        var px = x
        var py = y
        var pz = z
        fun room(left: Double, right: Double, back: Double, front: Double, high: Double) {
            if (nearest == 0.0 || left > right) return
            val cx = x.coerceIn(left, right)
            val cy = minOf(y, high)
            val cz = z.coerceIn(back, front)
            val d = (x - cx) * (x - cx) + (y - cy) * (y - cy) + (z - cz) * (z - cz)
            if (d < nearest) {
                nearest = d
                px = cx
                py = cy
                pz = cz
            }
        }
        room(mid - foyer, mid + foyer, frontEdge, if (lift) 3.41 - radius else 6.42 - radius, top)
        room(mid - opening, mid + opening, backEdge, frontEdge, height / 100 - radius)
        if (lift) {
            room(-.775 + radius, .775 - radius, -1.50 + radius, backEdge, 2.30 - radius)
        } else {
            val left = -entry / 100 + radius
            val back = -exit / 100 + radius
            room(left, -radius, back, backEdge, top)
            room(left, 4.21 - radius, back, -radius, top)
        }
        return Point3(px, py, pz)
    }

    // Never jump over the 10 cm door frame in a single pointer event.
    var p = constrain(previous.x, previous.y, previous.z)
    val dx = requested.x.coerceIn(-5.0, 5.0) - p.x
    val dz = requested.z.coerceIn(-3.0, 7.0) - p.z
    val dy = requested.y.coerceIn(0.0, top) - p.y
    val steps = ceil(maxOf(abs(dx), abs(dy), abs(dz)) / .025).toInt().coerceAtLeast(1)
    repeat(steps) { p = constrain(p.x + dx / steps, p.y + dy / steps, p.z + dz / steps) }
    return p
}
