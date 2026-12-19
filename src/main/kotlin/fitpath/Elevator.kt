package fitpath

import kotlin.math.*

internal const val JAMB_FRONT = 10.0
private const val END_MARGIN = 2.0

/** Straight entry on the cabin centerline. The bottom of the rotated box stays on the floor. */
fun planElevator(spec: PivotSpec): PivotRoute {
    val diagonal = hypot(spec.length, spec.height)
    val startZ = JAMB_FRONT + diagonal / 2 + maxOf(25.0, spec.doorSideGap)
    val travelLength = if (spec.upright) spec.height else spec.length
    val travelHeight = if (spec.upright) spec.length else spec.height
    val half = travelLength / 2
    // First root of length*sin(a) + height*cos(a) = foyer height.
    // The maximum occurs partway through the lift, before the sofa is upright.
    val hitsFoyer = spec.height >= spec.ceilingHeight || spec.upright && diagonal >= spec.ceilingHeight
    val tilt = when {
        !spec.upright || spec.height >= spec.ceilingHeight -> 0.0
        hitsFoyer -> Math.toDegrees(asin(spec.ceilingHeight / diagonal) - atan2(spec.height, spec.length))
        else -> 90.0
    }
    val obstacle = when {
        hitsFoyer -> Obstacle.CEILING
        spec.depth >= spec.door || travelHeight >= spec.doorHeight -> Obstacle.DOOR
        spec.depth >= spec.cabinWidth || travelHeight >= CABIN_HEIGHT -> Obstacle.CABIN
        travelLength >= spec.cabinDepth -> Obstacle.CABIN
        else -> null
    }
    val stopZ = when (obstacle) {
        Obstacle.CEILING -> startZ
        Obstacle.DOOR -> JAMB_FRONT + half
        Obstacle.CABIN -> if (spec.depth >= spec.cabinWidth || travelHeight >= CABIN_HEIGHT)
            half else half - spec.cabinDepth
        null -> -spec.cabinDepth / 2
        else -> error("Unexpected elevator obstruction")
    }
    // This limit describes the flat alternative even during an upright preview.
    val limit = if (spec.depth < min(spec.door, spec.cabinWidth) &&
        spec.height < minOf(spec.doorHeight, spec.ceilingHeight, CABIN_HEIGHT))
        spec.cabinDepth else null
    val recommended = if (!spec.upright && obstacle == Obstacle.CABIN && limit != null)
        (floor((limit - 2 * END_MARGIN) / 10.0) * 10.0).takeIf { it >= 120.0 }
        else null

    // Allocate playback by corner arc length and translation. Stop on contact exactly.
    val arc = Math.toRadians(tilt) * diagonal / 2
    val liftEnd = if (hitsFoyer) 1.0 else arc / (arc + startZ - stopZ)
    // Straight entry is centred. The rear clearance is smallest when parked.
    val gap = if (obstacle != null) null else spec.entryClearance()
        .limitedBy((spec.cabinWidth - spec.depth) / 2, ClearanceLimit.CABIN_WIDTH)
        .limitedBy((spec.cabinDepth - travelLength) / 2, ClearanceLimit.CABIN_DEPTH)
        .limitedBy(CABIN_HEIGHT - travelHeight, ClearanceLimit.CABIN_HEIGHT)
    fun ease(t: Double) = t * t * (3 - 2 * t)
    return PivotRoute(obstacle, limit, recommended, gap?.cm, gap?.factor) { fraction ->
        require(fraction.isFinite())
        val t = fraction.coerceIn(0.0, 1.0)
        if (hitsFoyer || t < liftEnd) {
            PivotFrame(PivotPose(0.0, startZ, tilt = tilt * ease(t / liftEnd)), Phase.LIFT)
        } else {
            val z = if (t == 1.0) stopZ else startZ + (stopZ - startZ) * ease((t - liftEnd) / (1 - liftEnd))
            val phase = if (z - half <= -spec.cabinDepth / 2) Phase.PARK else Phase.ENTER
            PivotFrame(PivotPose(0.0, z, tilt = tilt), phase)
        }
    }
}
