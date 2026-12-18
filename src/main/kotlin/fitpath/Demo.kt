package fitpath

import java.util.Locale

fun main() {
    val width = measureDistance(Point3(0.0, 0.0, 0.0), Point3(90.0, 0.0, 0.0))
    println("Measured doorway: %.0f cm".format(Locale.ROOT, width))
    println("Sofa: 180 x 80 cm. Modeled clearance only.")
    for ((yaw, offset) in listOf(0.0 to 0.0, 85.0 to 0.0, 87.0 to 0.0, 90.0 to 0.0, 90.0 to 6.0)) {
        val result = doorwayClearance(width, 180.0, 80.0, yaw, offset)
        println("%.0f deg, offset %.0f cm: %s (minimum gap %+.2f cm)"
            .format(Locale.ROOT, yaw, offset, result.status, result.minimumGapCm))
    }
}
