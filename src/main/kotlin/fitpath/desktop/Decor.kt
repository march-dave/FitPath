package fitpath.desktop

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

// Revolve an ordered (height, radius) profile. Turning the lip back in gives the pot an open top.
private fun MeshBuilder.ceramic(base: V, color: Int, vararg profile: Pair<Double, Double>) {
    val radial = List(21) { V(cos(it * PI / 10), 0.0, sin(it * PI / 10)) }
    for (i in 1 until profile.size) {
        val (y0, r0) = profile[i - 1]
        val (y1, r1) = profile[i]
        fun normal(d: V) = (d * (y1 - y0) + V(0.0, r0 - r1, 0.0)).unit()
        for (j in 0 until 20) {
            val u = radial[j]
            val v = radial[j + 1]
            val a = base + u * r0 + V(0.0, y0, 0.0)
            val b = base + u * r1 + V(0.0, y1, 0.0)
            val c = base + v * r1 + V(0.0, y1, 0.0)
            val d = base + v * r0 + V(0.0, y0, 0.0)
            tri(a, b, c, color, normal(u), normal(u), normal(v))
            tri(a, c, d, color, normal(u), normal(v), normal(v))
        }
    }
}

fun MeshBuilder.plant() {
    val up = V(0.0, 1.0, 0.0)
    val wood = 0xA76E45
    for (foot in listOf(V(15.8, 0.0, 0.0), V(0.0, 0.0, 15.8))) {
        for (sign in listOf(-1.0, 1.0)) {
            val base = foot * sign
            cylinder(base, base + up * 21.0, 1.25, 1.25, wood, 8)
        }
    }
    box(up * 10.0, V(31.6, 2.0, 2.6), wood)
    box(up * 10.0, V(2.6, 2.0, 31.6), wood)
    ceramic(up * 11.0, 0xF0E5D2,
        0.0 to 11.8, 0.7 to 12.4, 26.0 to 15.2, 27.3 to 15.2,
        27.7 to 14.8, 27.7 to 13.7, 24.0 to 13.3)
    cylinder(up * 35.1, up * 36.5, 13.6, 13.6, 0x503C2E, 20)

    // Sweep each blade around a curved midrib. The narrow center strip is the vein.
    fun frond(
        angle: Int, height: Int, radius: Int, reach: Int, rise: Int,
        bend: Int, roll: Int, halfWidth: Double, color: Int
    ) {
        val a = Math.toRadians(angle.toDouble())
        val tilt = Math.toRadians(roll.toDouble())
        val out = V(cos(a), 0.0, sin(a))
        val side = V(-out.z, 0.0, out.x)
        val start = up * height.toDouble() + out * radius.toDouble()
        val elbow = up * ((height + 36.0) * 0.5) + out * (radius * 0.47)
        cylinder(up * 36.0 + out * 2.3, elbow, 0.78, 0.58, 0x517042, 6)
        cylinder(elbow, start, 0.58, 0.40, 0x66824A, 6)

        fun section(t: Double): List<Pair<V, V>> {
            val center = start + out * (reach * t) + up * (rise * t + bend * 4 * t * (1 - t))
            val tangent = out * reach.toDouble() + up * (rise + bend * 4 * (1 - 2 * t))
            val across = side * cos(tilt) + side.cross(tangent).unit() * sin(tilt)
            val n = across.cross(tangent).unit()
            val width = halfWidth * sin(PI * t).pow(0.74)
            return listOf(-1.0, -0.027, 0.027, 1.0).map { s ->
                val point = center + across * (width * s) - n * (width * s * s * 0.22)
                point to (n + across * (s * 0.4)).unit()
            }
        }

        var last = section(0.0)
        for (i in 1..10) {
            val next = section(i / 10.0)
            for (j in 0..2) {
                val (p, np) = last[j]
                val (q, nq) = last[j + 1]
                val (r, nr) = next[j + 1]
                val (s, ns) = next[j]
                val rgb = when (j) {
                    0 -> color
                    1 -> 0x96AA60
                    else -> color + 0x080905
                }
                if (i > 1) tri(p, q, r, rgb, np, nq, nr)
                if (i < 10) tri(p, r, s, rgb, np, nr, ns)
            }
            last = next
        }
    }

    frond(-115, 84,  6, 12, 46,  4,  10,  8.4, 0x528654)
    frond(  -8, 81,  9, 24, 35,  7, -23,  9.2, 0x347153)
    frond( 171, 78,  9, 24, 29,  9,  28,  9.8, 0x467C52)
    frond(  91, 76,  5,  9, 38,  5, -38,  7.4, 0x649453)
    frond( -51, 69, 13, 24, 17, 12,  14,  9.1, 0x387052)
    frond(-155, 62, 10, 30, 13, 12,  -7, 10.0, 0x548A4F)
    frond(  26, 61, 11, 29, 17, 10, -27,  9.7, 0x4E8750)
    frond( 135, 58, 10, 28, 15, 10,  26,  8.8, 0x306A4B)
    frond(  74, 54,  9, 24,  6,  9,  32,  8.2, 0x467953)
    frond( 196, 50, 10, 20,  4,  9,  19,  7.7, 0x37684A)
    frond( -11, 49,  9, 22,  3,  7, -35,  7.5, 0x568B55)
}

fun MeshBuilder.consoleTable() {
    val walnut = 0x925B38
    val oak = 0xBB8053
    for (x in listOf(-1.0, 1.0)) {
        for (z in listOf(-1.0, 1.0)) {
            cylinder(V(44.0 * x, 0.4, 13.0 * z), V(39.0 * x, 23.5, 10.0 * z),
                1.35, 2.4, walnut, 10)
        }
        box(V(x * 48.8, 45.5, -0.2), V(2.4, 41.0, 33.6), oak)
    }
    box(V(0.0, 23.9, 0.0), V(100.0, 2.8, 34.0), oak)
    box(V(0.0, 45.5, -1.5), V(95.2, 41.0, 31.0), 0x59361F)
    box(V(0.0, 67.5, 0.0), V(100.0, 3.0, 34.0), 0xCA9060)
    box(V(-19.4, 45.6, 15.2), V(55.4, 40.0, 2.4), 0xBC8258)
    box(V(28.1, 45.6, 14.8), V(37.9, 40.0, 1.6), walnut)
    for (i in 0..13) box(V(10.6 + 2.7 * i, 45.6, 16.2), V(1.9, 39.9, 1.2), oak)
    for (x in listOf(5.8, 11.6)) {
        box(V(x, 48.0, 17.2), V(1.1, 9.0, 2.0), 0xE7B965)
    }

    fun book(x: Double, y: Double, z: Double, w: Double, h: Double, d: Double, cover: Int) {
        for (dy in listOf(0.2, h - 0.2)) {
            box(V(x, y + dy, z), V(w, 0.4, d), cover)
        }
        box(V(x, y + h / 2, z), V(w - 0.8, h - 0.4, d - 0.6), 0xF5EAD1)
        box(V(x, y + h / 2, z + d / 2 - 0.25), V(w, h, 0.5), cover)
    }
    book(19.5, 69.0, 1.8, 30.0, 3.6, 21.0, 0x245560)
    book(18.3, 72.6, 2.3, 26.5, 3.0, 18.0, 0xD98754)

    val base = V(-26.0, 69.0, -1.5)
    ceramic(base, 0xE9D9BC,
        0.0 to 5.5, 1.0 to 6.6, 5.0 to 8.1, 10.0 to 8.5, 14.0 to 7.1,
        18.0 to 3.5, 19.5 to 3.0, 23.0 to 3.0, 23.0 to 2.3, 18.0 to 2.3)
    cylinder(base + V(0.0, 20.0, 0.0), base + V(0.0, 21.0, 0.0), 2.4, 2.4, 0x684A37)
    for (i in -1..1) {
        val start = base + V(i * 1.4, 20.0, -i * 0.7)
        val stem = V(11.0 * i + 2.0, 29.0 - i * i * 8.0, 6.0 * i - 2.0)
        cylinder(start, start + stem, 0.22, 0.11, 0x99603B, 5)
        for (j in 0..4) {
            val p = start + stem * (0.38 + j * 0.15)
            val tip = p + V(if (j % 2 == 0) 4.3 else -4.0, 4.8, i * 1.5)
            val mid = (p + tip) * 0.5
            val edge = V(1.45, if (j % 2 == 0) -1.25 else 1.25, -1.0)
            val color = if (j % 2 == 0) 0x78845A else 0x939962
            tri(p, mid + edge, tip, color)
            tri(p, tip, mid - edge, color)
        }
    }
}

fun MeshBuilder.wallArt() {
    val walnut = 0x895736
    box(V(0.0, 0.0, 0.9), V(65.0, 82.0, 1.8), walnut)
    for (s in listOf(-1.0, 1.0)) {
        box(V(31.6 * s, 0.0, 2.7), V(1.8, 82.0, 1.8), walnut)
        box(V(0.0, 40.1 * s, 2.7), V(61.4, 1.8, 1.8), walnut)
    }
    box(V(0.0, 0.0, 1.9), V(61.4, 78.4, 0.2), 0xFFFFF6)
    box(V(0.0, 0.0, 2.05), V(52.0, 69.0, 0.1), 0xF5E4CA)
    val sun = V(-8.0, 14.0, 2.2)
    fun rim(i: Int) = sun + V(cos(i * PI / 18), sin(i * PI / 18), 0.0) * 9.0
    for (i in 0 until 36) tri(sun, rim(i), rim(i + 1), 0xE9AC47)

    fun hill(z: Double, color: Int, height: (Double) -> Double) {
        for (i in 0 until 24) {
            val l = i / 24.0
            val r = (i + 1) / 24.0
            val left = V(l * 52 - 26, height(l), z)
            val right = V(r * 52 - 26, height(r), z)
            val bottomLeft = V(left.x, -34.5, z)
            val bottomRight = V(right.x, -34.5, z)
            tri(bottomLeft, bottomRight, right, color)
            tri(bottomLeft, right, left, color)
        }
    }
    hill(2.3, 0xC96340) { 1.0 - 10.0 * cos(PI * it) }
    hill(2.4, 0xE89869) { -7.0 + 7.0 * cos(PI * it) }
    hill(2.5, 0x50867D) { -16.0 - 9.0 * cos(PI * it) }
    hill(2.6, 0x174A50) { -22.5 + 6.5 * cos(PI * it) }
}
