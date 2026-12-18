package fitpath

import kotlin.math.cos
import kotlin.math.sin

enum class Stage { READY, MOVING, PAUSED, BLOCKED, PASSED, RETURNING }

/** Coordinates are in cm. The sofa faces +Z and travels toward -Z at fixed yaw. */
class Simulation {
    val left = Point3(-45.0, 120.0, 7.5)
    val right = Point3(45.0, 120.0, 7.5)
    val width = measureDistance(left, right)
    var pickedLeft = false
        private set
    var pickedRight = false
        private set
    val measured get() = pickedLeft && pickedRight

    var yaw = 0.0
        private set
    var offset = 0.0
        private set
    var z = HOME
        private set
    var stage = Stage.READY
        private set
    val fit get() = doorwayClearance(width, SOFA_WIDTH, SOFA_DEPTH, yaw, offset)
    private var destination = travelLimit()

    fun pick(isLeft: Boolean) {
        if (isLeft) pickedLeft = true else pickedRight = true
    }

    fun clearMeasurement() {
        pickedLeft = false
        pickedRight = false
        rewind()
    }

    fun reset() {
        clearMeasurement()
        setPose(0.0, 0.0)
    }

    fun setPose(yaw: Double, offset: Double) {
        require(yaw.isFinite() && offset.isFinite())
        val angle = yaw.coerceIn(0.0, 90.0)
        val shift = offset.coerceIn(-MAX_OFFSET, MAX_OFFSET)
        if (angle == this.yaw && shift == this.offset) return
        rewind() // Only rotate and translate in open space.
        this.yaw = angle
        this.offset = shift
        destination = travelLimit()
    }

    private fun travelLimit() = if (fit.status == FitStatus.BLOCKED) firstContactZ() else BEYOND

    private fun rewind() {
        z = HOME
        stage = Stage.READY
    }

    fun start() {
        if (!measured || (stage != Stage.READY && stage != Stage.PAUSED)) return
        stage = Stage.MOVING
    }

    /** Manually position the sofa on its straight path. Smaller z moves forward. */
    fun moveTo(z: Double) {
        require(z.isFinite())
        if (z >= HOME) return rewind()
        if (!measured) {
            pick(true)
            pick(false)
        }
        place(z, Stage.PAUSED)
    }

    private fun place(target: Double, inTransit: Stage) {
        z = maxOf(destination, target)
        stage = when (z) {
            BEYOND -> Stage.PASSED
            destination -> Stage.BLOCKED
            else -> inTransit
        }
    }

    fun returnHome() {
        stage = if (z == HOME) Stage.READY else Stage.RETURNING
    }

    fun advance(dtSeconds: Double) {
        require(dtSeconds.isFinite() && dtSeconds >= 0.0)
        val step = SPEED * dtSeconds
        when (stage) {
            Stage.MOVING -> place(z - step, Stage.MOVING)
            Stage.RETURNING -> {
                z = minOf(HOME, z + step)
                if (z == HOME) rewind()
            }
            else -> Unit
        }
    }

    /**
     * Sweep the footprint along -Z. Only the parts outside the opening can hit
     * the near wall face. Their leading points are corners or intersections of
     * an edge with a jamb. Clipping before taking the minimum avoids stopping
     * early when the leading corner goes through the gap at an oblique angle.
     */
    private fun firstContactZ(): Double {
        val angle = Math.toRadians(yaw)
        val c = cos(angle)
        val s = sin(angle)
        fun corner(x: Double, z: Double) = Point3(offset + x * c + z * s, 0.0, z * c - x * s)
        val w = SOFA_WIDTH / 2
        val d = SOFA_DEPTH / 2
        val corners = listOf(corner(-w, -d), corner(w, -d), corner(w, d), corner(-w, d))
        var leading = Double.POSITIVE_INFINITY
        for (i in corners.indices) {
            val a = corners[i]
            val b = corners[(i + 1) % corners.size]
            // Match doorwayClearance's contact tolerance, including a parallel edge.
            if (a.x <= left.x + 1e-9 || a.x >= right.x - 1e-9) {
                leading = minOf(leading, a.z)
            }
            for (jamb in listOf(left, right)) {
                if ((a.x < jamb.x) == (b.x < jamb.x)) continue
                val t = (jamb.x - a.x) / (b.x - a.x)
                leading = minOf(leading, a.z + t * (b.z - a.z))
            }
        }
        check(leading.isFinite())
        return left.z - leading
    }

    companion object {
        const val SOFA_WIDTH = 180.0
        const val SOFA_DEPTH = 80.0
        const val MAX_OFFSET = 30.0
        const val HOME = 150.0
        const val BEYOND = -135.0
        private const val SPEED = 110.0
    }
}
