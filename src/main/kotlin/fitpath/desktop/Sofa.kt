package fitpath.desktop

import kotlin.math.*

/** Upholstered two-seater, in centimetres. The front edge faces +Z. */
fun MeshBuilder.buildSofa() {
    // Splayed walnut legs with a small brass ferrule above a rubber pad.
    for (sx in listOf(-1.0, 1.0)) for (sz in listOf(-1.0, 1.0)) {
        fun axis(y: Double) = V(sx * (80.0 - 0.30 * y), y, sz * (32.0 - 0.25 * y))
        cylinder(V(80.0 * sx, 0.0, 32.0 * sz), V(80.0 * sx, 1.25, 32.0 * sz), 1.9, 2.0, 0x382D27, 12)
        cylinder(axis(1.0), axis(3.3), 2.03, 2.24, 0xB9854C, 12)
        cylinder(axis(3.2), axis(13.0), 2.20, 3.35, 0x77412B, 12)
    }
    pad(Pose(V(0.0, 13.35, 0.0)), 168.0, 70.0, 4.5, 4.0, 0.6, 0.0, 0x945C39)
    pad(Pose(V(0.0, 15.55, 0.0)), 166.0, 68.0, 1.7, 3.0, 0.4, 0.0, 0x442B21)

    // The front rail and arms meet at a seam instead of a single flat slab.
    pad(Pose(V(0.0, 22.0, 3.6)), 151.0, 72.0, 14.0, 4.5, 2.3, 0.3, 0x115F5F)
    pad(Pose(V(0.0, 43.0, -33.4)), 179.4, 13.2, 56.0, 4.9, 3.3, 0.3, 0x146D6B)
    for (s in listOf(-1.0, 1.0)) {
        pad(Pose(V(82.0 * s, 37.0, 4.0)), 16.0, 72.0, 44.0, 5.4, 4.3, 0.55, 0x157672)
        pad(Pose(V(37.1 * s, 35.95, 6.3)), 73.8, 66.8, 17.1, 6.0, 3.3, 1.0, 0x21817C, true)
        pad(Pose(V(37.1 * s, 60.0, -17.9), pitch = -10.0), 73.8, 42.0, 18.0,
            7.4, 5.7, 2.1, 0x238782, true)
    }
    throwPillow(Pose(V(-54.9, 58.9, 1.1), -20.0, 21.0, 8.0), 33.0, 34.0, 15.0, 0xE6A13C)
    throwPillow(Pose(V(57.9, 56.25, 0.5), -12.0, -16.0, -13.0), 30.5, 28.5, 13.0, 0xF5E7CC, true)
}

// All upholstery is built in the local XY plane, with Z towards the fabric face.
private class Pose(val at: V, pitch: Double = -90.0, yaw: Double = 0.0, roll: Double = 0.0) {
    private val x = Math.toRadians(pitch)
    private val y = Math.toRadians(yaw)
    private val z = Math.toRadians(roll)
    private fun rotate(p: V): V {
        val a = p.x * cos(z) - p.y * sin(z)
        val b = p.x * sin(z) + p.y * cos(z)
        val c = b * sin(x) + p.z * cos(x)
        return V(a * cos(y) + c * sin(y), b * cos(x) - p.z * sin(x), c * cos(y) - a * sin(y))
    }
    private val right = rotate(V(1.0, 0.0, 0.0))
    private val up = rotate(V(0.0, 1.0, 0.0))
    val front = rotate(V(0.0, 0.0, 1.0))
    fun dir(v: V) = right * v.x + up * v.y + front * v.z
    fun point(v: V) = at + dir(v)
}

private data class Stitch(val p: V, val n: V)

private fun MeshBuilder.patch(a: Stitch, b: Stitch, c: Stitch, d: Stitch, color: Int) {
    tri(a.p, b.p, c.p, color, a.n, b.n, c.n)
    tri(c.p, d.p, a.p, color, c.n, d.n, a.n)
}

/** Loft concentric rounded rectangles, with a domed face and an optional raised welt. */
private fun MeshBuilder.pad(
    pose: Pose, width: Double, height: Double, thickness: Double,
    corner: Double, fillet: Double, dome: Double, color: Int, piping: Boolean = false,
) {
    val w = width / 2
    val h = height / 2
    val d = thickness / 2
    val profile = buildList {
        for (q in 0..3) {
            val cx = (w - corner) * if (q == 0 || q == 3) 1.0 else -1.0
            val cy = (h - corner) * if (q < 2) 1.0 else -1.0
            for (j in 0..4) {
                val angle = (4 * q + j) * PI / 8
                add(Stitch(V(cx, cy, 0.0), V(cos(angle), sin(angle), 0.0)))
            }
            // Split straight edges as well, to keep the crown smooth on wide cushions.
            val n = if (piping) 4 else 2
            for (j in 1 until n) {
                val f = 1.0 - 2.0 * j / n
                add(if (q % 2 == 0) Stitch(V(cx * f, cy, 0.0), V(0.0, sign(cy), 0.0))
                    else Stitch(V(cx, cy * f, 0.0), V(sign(cx), 0.0, 0.0)))
            }
        }
    }
    var previous = emptyList<Stitch>()
    fun cap(ring: List<Stitch>, side: Double) {
        val n = pose.front * side
        val center = pose.at + n * d
        for (i in ring.indices) {
            val a = ring[i]
            val b = ring[(i + 1) % ring.size]
            if (side > 0) tri(center, a.p, b.p, color, n, a.n, b.n)
            else tri(center, b.p, a.p, color, n, b.n, a.n)
        }
    }
    fun band(side: Double, degrees: Double, scale: Double = 1.0, ridge: Double = 0.0, rgb: Int = color) {
        val angle = Math.toRadians(degrees)
        val r = corner - fillet + (fillet + ridge) * cos(angle)
        val z = side * (d - fillet + (fillet + ridge) * sin(angle) - dome * scale * scale)
        val ring = profile.map { (origin, radial) ->
            val p = (origin + radial * r) * scale
            val face = V(2 * dome * p.x / (w - fillet).pow(2), 2 * dome * p.y / (h - fillet).pow(2), side)
            val n = (radial * cos(angle) + face * sin(angle)).unit()
            Stitch(pose.point(V(p.x, p.y, z)), pose.dir(n))
        }
        if (previous.isEmpty()) cap(ring, -1.0)
        else for (i in ring.indices) {
            val j = (i + 1) % ring.size
            patch(previous[i], previous[j], ring[j], ring[i], rgb)
        }
        previous = ring
    }
    if (dome > 0) band(-1.0, 90.0, 0.52)
    for (a in 3 downTo 0) band(-1.0, a * 30.0)
    band(1.0, 0.0)
    if (piping) {
        val halfAngle = Math.toDegrees(0.24 / fillet)
        band(1.0, 34.0 - 2 * halfAngle)
        band(1.0, 34.0 - halfAngle, rgb = 0x135F5F)
        band(1.0, 34.0, ridge = 0.22, rgb = 0x2B8E87)
        band(1.0, 34.0 + halfAngle, rgb = 0x46A49A)
    } else band(1.0, 30.0)
    band(1.0, 60.0)
    band(1.0, 90.0)
    if (dome > 0) band(1.0, 90.0, 0.52)
    cap(previous, 1.0)
}

/** Two fabric panels pinched together along the perimeter. */
private fun MeshBuilder.throwPillow(
    pose: Pose, width: Double, height: Double, depth: Double, color: Int, striped: Boolean = false,
) {
    val nx = 18
    val ny = 16
    fun surface(u: Double, v: Double, side: Double): V {
        val x = width / 2 * u * (1 - 0.080 * (1 - v * v).pow(2) - 0.035 * v.pow(12))
        val y = height / 2 * v * (1 - 0.064 * (1 - u * u).pow(2) - 0.045 * u.pow(12))
        val fullness = sqrt((1 - u * u) * (1 - v * v))
        val gathers = 1 + 0.055 * sin(13 * u + v) * v.pow(4) + 0.040 * sin(10 * v - u) * u.pow(4)
        return pose.point(V(x, y, side * depth / 2 * fullness * gathers))
    }
    for (side in listOf(1.0, -1.0)) {
        val points = Array(nx + 1) { i ->
            Array(ny + 1) { j -> surface(-cos(i * PI / nx), -cos(j * PI / ny), side) }
        }
        val grid = Array(nx + 1) { i -> Array(ny + 1) { j ->
            val du = points[min(i + 1, nx)][j] - points[max(i - 1, 0)][j]
            val dv = points[i][min(j + 1, ny)] - points[i][max(j - 1, 0)]
            Stitch(points[i][j], du.cross(dv).unit() * side)
        } }
        for (i in 0 until nx) for (j in 0 until ny) {
            val rgb = when {
                striped && i == 11 -> 0x277773
                striped && i == 13 -> 0xDEA048
                else -> color
            }
            val a = grid[i][j]
            val b = grid[i + 1][j]
            val c = grid[i + 1][j + 1]
            val d = grid[i][j + 1]
            if (side > 0) patch(a, b, c, d, rgb) else patch(a, d, c, b, rgb)
        }
        if (side < 0) continue
        val seam = buildList {
            for (i in 0 until nx) add(points[i][0])
            for (j in 0 until ny) add(points[nx][j])
            for (i in nx downTo 1) add(points[i][ny])
            for (j in ny downTo 1) add(points[0][j])
        }
        val cord = seam.mapIndexed { i, p ->
            val tangent = seam[(i + 1) % seam.size] - seam[(i + seam.lastIndex) % seam.size]
            val radial = tangent.cross(pose.front).unit()
            List(6) { j ->
                val n = radial * cos(j * PI / 3) + pose.front * sin(j * PI / 3)
                Stitch(p + n * 0.22, n)
            }
        }
        for (i in cord.indices) for (j in 0..5) {
            val k = (i + 1) % cord.size
            val l = (j + 1) % 6
            patch(cord[i][j], cord[k][j], cord[k][l], cord[i][l], if (striped) 0xD6BC95 else 0xCB7D27)
        }
    }
}
