package fitpath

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
    val exitHall: Double = hall
)
data class PivotPose(val x: Double, val z: Double, val turn: Double = 0.0, val tilt: Double = 0.0)
enum class Phase { LIFT, ENTER, ALIGN, TURN, EXIT, PARK, RETURN }
enum class Obstacle { DOOR, CORNER, HALL, CEILING, CABIN }
data class PivotFrame(val pose: PivotPose, val phase: Phase)
class PivotRoute(
    val obstacle: Obstacle?,
    val maxLength: Double?,
    val recommended: Double?,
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
