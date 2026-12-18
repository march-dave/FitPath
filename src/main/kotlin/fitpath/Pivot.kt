package fitpath

import kotlin.math.hypot

internal const val CABIN_HEIGHT = 230.0

enum class Place { CORNER, ELEVATOR }
data class PivotSpec(
    val place: Place = Place.CORNER,
    val length: Double = 180.0,
    val depth: Double = 80.0,
    val height: Double = 85.0,
    val hall: Double = 115.0,
    val door: Double = 90.0,
    val cabinWidth: Double = 155.0,
    val cabinDepth: Double = 150.0,
    val upright: Boolean = false,
    val exitHall: Double = hall,
    val doorHeight: Double = 210.0,
    val ceilingHeight: Double = 260.0
)

enum class ClearanceLimit {
    DOOR_WIDTH, DOOR_HEIGHT, CEILING, CORNER, CABIN_WIDTH, CABIN_DEPTH, CABIN_HEIGHT
}

internal data class RouteClearance(val cm: Double, val factor: ClearanceLimit) {
    // Prefer the doorway when it ties another constraint.
    fun limitedBy(gap: Double, at: ClearanceLimit) = if (gap < cm) RouteClearance(gap, at) else this
}

internal val PivotSpec.doorSideGap get() = (door - depth) / 2

/** The lift reaches its highest point before the body is vertical. */
internal fun PivotSpec.entryClearance(): RouteClearance {
    val carriedHeight = if (upright) length else height
    val peak = if (upright) hypot(length, height) else height
    return RouteClearance(doorSideGap, ClearanceLimit.DOOR_WIDTH)
        .limitedBy(doorHeight - carriedHeight, ClearanceLimit.DOOR_HEIGHT)
        .limitedBy(ceilingHeight - peak, ClearanceLimit.CEILING)
}

data class PivotPose(val x: Double, val z: Double, val turn: Double = 0.0, val tilt: Double = 0.0)
enum class Phase { LIFT, ENTER, ALIGN, TURN, EXIT, PARK, RETURN }
enum class Obstacle { DOOR, CORNER, HALL, CEILING, CABIN }
data class PivotFrame(val pose: PivotPose, val phase: Phase)
class PivotRoute(
    val obstacle: Obstacle?,
    val maxLength: Double?,
    val recommended: Double?,
    /** Smallest gap in cm along a completed guided route, including the lift. */
    val minimumGap: Double? = null,
    val limitingFactor: ClearanceLimit? = null,
    /** Minimum horizontal wall clearance during the guided turn alone. */
    val cornerGap: Double? = null,
    val sample: (Double) -> PivotFrame
) {
    val fits get() = obstacle == null
    val breaks: List<Double> by lazy {
        val marks = mutableListOf<Double>()
        var phase = sample(0.0).phase
        for (i in 1..200) {
            val t = i / 200.0
            val next = sample(t).phase
            if (phase != next) {
                marks.add(t)
                phase = next
            }
        }
        marks
    }
}
