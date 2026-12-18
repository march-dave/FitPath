package fitpath

import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin

/** Retreat to turnZ, center, rotate to yaw, then advance. Distances in cm, yaw in degrees. */
data class PassagePlan(val turnZ: Double, val yaw: Double, val offset: Double, val gap: Double)

private const val MARGIN = 2.0
private const val W = Simulation.SOFA_WIDTH / 2
private const val D = Simulation.SOFA_DEPTH / 2

/** Plan against the two straight jambs only. No changes are made to the simulation. */
fun planPassage(sim: Simulation, doorWidth: Double = sim.width): PassagePlan? {
    if (!doorWidth.isFinite() || doorWidth <= 0.0) return null
    fun centered(yaw: Double) = doorwayClearance(doorWidth, 2 * W, 2 * D, yaw)

    // Keep an already generous angle. Otherwise minimize projected width.
    val yaw = if (centered(sim.yaw).minimumGapCm >= MARGIN) sim.yaw else 90.0
    val fit = centered(yaw)
    if (fit.status == FitStatus.BLOCKED) return null
    if (yaw == sim.yaw && sim.offset == 0.0) {
        return PassagePlan(sim.z, yaw, 0.0, fit.minimumGapCm)
    }

    val from = Math.toRadians(sim.yaw)
    val to = Math.toRadians(yaw)
    // The exact front reach W sin(a) + D cos(a) peaks at atan2(W,D).
    // Clamping to the swept interval also covers a pure lateral adjustment.
    val peak = atan2(W, D).coerceIn(from, to)
    val safeZ = sim.left.z + MARGIN + W * sin(peak) + D * cos(peak)
    val retreat = ceil(maxOf(0.0, safeZ - sim.z))
    if (doorWidth < sim.width && retreat > 0 && !canBackOut(sim, from, doorWidth)) return null
    return PassagePlan(sim.z + retreat, yaw, 0.0, fit.minimumGapCm)
}

// A hypothetical narrower opening may already trap a sofa that moved through
// the actual doorway. Clip the footprint at the front wall face: everything
// behind it must fit horizontally to back out on the same straight path.
private fun canBackOut(sim: Simulation, angle: Double, width: Double): Boolean {
    val s = sin(angle)
    val c = cos(angle)
    val depth = sim.left.z + W * s + D * c - sim.z
    if (depth <= 1e-9) return true
    val frontX = sim.offset + W * c - D * s
    val leftX = frontX - minOf(2 * W, depth / s) * c
    val rightX = frontX + minOf(2 * D, depth / c) * s
    return leftX >= -width / 2 - 1e-9 && rightX <= width / 2 + 1e-9
}
