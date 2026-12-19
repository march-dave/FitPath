package com.marchdave.fitpath

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import fitpath.PivotPose
import fitpath.PivotSpec
import fitpath.Point3
import fitpath.measureDistance
import kotlin.math.*

private const val G = 9.81

// Decorative cushions are independent props. Only the original sofa envelope
// participates in the fit calculation. All positions here are in room metres.
internal enum class Pillow(val asset: String, val seat: Point3, val width: Double, val height: Double,
                           val thickness: Double, val pitch: Double, val yaw: Double, val roll: Double) {
    GOLD("gold", Point3(-.55, .170277, .020), .33, .34, .15, -20.0, 21.0, 8.0),
    STRIPE("stripe", Point3(.56, .162246, .0215), .31, .30, .14, -15.0, -15.0, -13.0)
}

internal data class CushionPose(val point: Point3, val yaw: Double, val tilt: Double,
                               val pitch: Double, val twist: Double, val roll: Double)

internal data class SofaFrame(val center: Point3, val yaw: Double, val tilt: Double, val spec: PivotSpec) {
    private val radians = Math.toRadians(yaw)
    private val angle = Math.toRadians(tilt)
    private val c = cos(radians)
    private val s = sin(radians)

    // Keep the original model-space seat coordinates through a resize and lift.
    // The low armrest redirects the pillows over the open front of the seat.
    fun seat(p: Pillow, slide: Double = 0.0): CushionPose {
        val end = if (p == Pillow.GOLD) -.56 else -.04
        val x = (p.seat.x + (end - p.seat.x) * slide) * spec.length / 180
        val y = (p.seat.y - .043 * slide) * spec.height / 85
        val z = (p.seat.z + (.47 - p.seat.z) * slide * slide) * spec.depth / 80
        val along = x * cos(angle) - y * sin(angle)
        return CushionPose(Point3(center.x + c * along + s * z,
            center.y + x * sin(angle) + y * cos(angle), center.z - s * along + c * z),
            yaw, tilt, p.pitch - 29 * slide, p.yaw, p.roll * (1 - slide))
    }

    // Resolve a loose pillow outside the sofa footprint when it is put down.
    fun outside(point: Point3, radius: Double): Point3 {
        val dx = point.x - center.x
        val dz = point.z - center.z
        val length = (spec.length * cos(angle) + spec.height * sin(angle)) / 200
        val along = dx * c - dz * s
        val across = dx * s + dz * c
        val side = length + radius - abs(along)
        val front = spec.depth / 200 + radius - abs(across)
        if (min(side, front) <= 0) return point
        val a = if (side < front) side.withSign(along) else 0.0
        val b = if (side < front) 0.0 else front.withSign(across)
        return point.copy(x = point.x + a * c + b * s, z = point.z - a * s + b * c)
    }

    companion object {
        fun from(p: PivotPose, spec: PivotSpec): SofaFrame {
            val t = Math.toRadians(p.tilt)
            val y = (spec.length * sin(t) + spec.height * cos(t)) / 200
            return SofaFrame(Point3(p.x / 100, y, p.z / 100), 90 - p.turn, p.tilt, spec)
        }
    }
}

internal enum class CushionPhase { SEATED, SLIDING, FALLING, SETTLING, FLOOR, HELD, RETURNING }

internal class Cushion(val kind: Pillow) {
    var phase by mutableStateOf(CushionPhase.SEATED)
        private set
    private var travel by mutableDoubleStateOf(0.0)
    private var speed = 0.0
    private var elapsed = 0.0
    private var duration = 0.0
    private var vx = 0.0
    private var vz = 0.0
    private var start = CushionPose(kind.seat, 0.0, 0.0, kind.pitch, kind.yaw, kind.roll)
    private var current by mutableStateOf(start)
    private var goal = kind.seat
    private var facing = 0.0
    // The frame loop must observe that a pickup has finished, so a later
    // release can start a fresh fall even after a long stationary hold.
    private var raising by mutableStateOf(false)
    val pickable get() = phase == CushionPhase.FLOOR || phase == CushionPhase.HELD
    val detached get() = phase != CushionPhase.SEATED && phase != CushionPhase.SLIDING

    fun pose(sofa: SofaFrame) = if (detached) current else sofa.seat(kind, travel)
    fun moving(tilt: Double) = when (phase) {
        CushionPhase.SEATED -> tilt >= if (kind == Pillow.GOLD) 24.0 else 29.0
        CushionPhase.FLOOR -> false
        CushionPhase.HELD -> raising
        else -> true
    }

    fun reset() {
        phase = CushionPhase.SEATED
        raising = false
        travel = 0.0
        speed = 0.0
    }

    fun pick(view: WalkView, dragging: Boolean) {
        if (phase != CushionPhase.FLOOR) return
        phase = CushionPhase.HELD
        start = current
        goal = current.point.copy(y = if (dragging) .25 else .90)
        facing = Math.toDegrees(atan2(view.x - goal.x, view.z - goal.z))
        duration = if (dragging) .15 else .29
        raising = true
        elapsed = 0.0
    }

    fun move(plan: RoomPlan, dx: Double, dy: Double, dz: Double) {
        if (phase != CushionPhase.HELD) return
        goal = plan.limitCushion(goal, Point3(goal.x + dx, max(.22, goal.y + dy), goal.z + dz), .17)
        if (!raising) current = current.copy(point = goal)
    }

    fun release(sofa: SofaFrame, replace: Boolean = false) {
        if (phase != CushionPhase.HELD) return
        if (sofa.tilt <= 5 && (replace || measureDistance(sofa.seat(kind).point, current.point) < .48)) {
            phase = CushionPhase.RETURNING
            start = current
            duration = .45
            elapsed = 0.0
        } else fall(sofa, 0.0, 0.0, 0.0)
    }

    private fun restHeight(sofa: SofaFrame) = kind.thickness * .5 * sofa.spec.height / 85

    private fun fall(sofa: SofaFrame, right: Double, forward: Double, down: Double) {
        phase = CushionPhase.FALLING
        start = current
        elapsed = 0.0
        val a = Math.toRadians(sofa.yaw)
        vx = right * cos(a) + forward * sin(a)
        vz = -right * sin(a) + forward * cos(a)
        speed = down
        val height = max(0.0, start.point.y - restHeight(sofa))
        duration = max(.01, (sqrt(down * down + 2 * G * height) - down) / G)
    }

    private fun slide(sofa: SofaFrame, dt: Double) {
        val a = Math.toRadians(sofa.tilt)
        // Static friction decides when motion starts. Once loose, integrate
        // gravity along the seat with kinetic friction and a fabric drag term.
        val acceleration = G * (sin(a) - .30 * cos(a)) - 1.7 * speed
        speed = max(0.0, speed + acceleration * dt)
        val distance = if (kind == Pillow.GOLD) .45 else .78
        travel = min(1.0, travel + dt * speed / distance)
        if (travel >= 1.0) {
            current = sofa.seat(kind, 1.0)
            val near = kind == Pillow.GOLD
            val downhill = if (near) .62 else .20
            fall(sofa, -downhill, min(speed * .50, if (near) .74 else 1.15),
                (if (near) .12 else .44) * speed * sin(a))
        } else if (speed == 0.0) {
            // Lowering the sofa before reaching the lip arrests the slide.
            phase = CushionPhase.SEATED
        }
    }

    private fun animateGrip(sofa: SofaFrame) {
        val fraction = min(1.0, elapsed / duration)
        val t = fraction * fraction * (3 - 2 * fraction)
        val returning = phase == CushionPhase.RETURNING
        val target = if (returning) sofa.seat(kind) else
            CushionPose(goal, facing, 0.0, -18.0, 0.0, kind.roll)
        fun mix(a: Double, b: Double) = a + (b - a) * t
        val a = start.point
        val b = target.point
        val point = Point3(mix(a.x,b.x), mix(a.y,b.y) + (if (returning) .2 * sin(PI * t) else 0.0),
            mix(a.z,b.z))
        current = CushionPose(point, start.yaw + Math.IEEEremainder(target.yaw - start.yaw, 360.0) * t,
            mix(start.tilt,target.tilt), mix(start.pitch,target.pitch), mix(start.twist,target.twist),
            mix(start.roll,target.roll))
        if (fraction == 1.0) {
            raising = false
            if (returning) reset()
        }
    }

    fun tick(plan: RoomPlan, sofa: SofaFrame, dt: Double, other: Cushion, land: (Point3, Double) -> Unit) {
        if (!moving(sofa.tilt)) return
        elapsed += dt
        when (phase) {
            CushionPhase.SEATED, CushionPhase.SLIDING -> {
                phase = CushionPhase.SLIDING
                slide(sofa, dt)
            }
            CushionPhase.HELD, CushionPhase.RETURNING -> animateGrip(sofa)
            CushionPhase.FALLING, CushionPhase.SETTLING -> {
                val h = restHeight(sofa)
                val radius = .17 * sofa.spec.depth / 80
                val p = current.point
                val vertical = speed + G * dt
                val y = p.y - (speed + vertical) * .5 * dt
                speed = vertical
                var next = Point3(p.x + vx * dt, max(h, y), p.z + vz * dt)
                if (y < h + .20) {
                    next = sofa.outside(next, radius)
                    if (other.phase == CushionPhase.FLOOR || other.phase == CushionPhase.SETTLING) {
                        val q = other.current.point
                        val d = hypot(next.x - q.x, next.z - q.z)
                        val gap = max(.33 * sofa.spec.length / 180, 2 * radius)
                        if (d < gap) {
                            val angle = atan2(next.z - q.z, next.x - q.x)
                            next = next.copy(x = q.x + gap * cos(angle), z = q.z + gap * sin(angle))
                        }
                    }
                }
                val point = plan.limitCushion(p, next, radius)
                val t = if (y <= h) 1.0 else min(1.0, elapsed / duration)
                current = start.copy(point = point, pitch = start.pitch + (-90 - start.pitch) * t,
                    tilt = start.tilt * (1 - t), roll = start.roll * (1 - t))
                if (y <= h) {
                    if (phase == CushionPhase.FALLING) {
                        land(point, speed)
                        phase = CushionPhase.SETTLING
                        // A single soft bounce, with most of the energy lost in the fabric.
                        speed = -min(.49, speed * .13)
                        vx *= .30
                        vz *= .30
                    } else phase = CushionPhase.FLOOR
                }
            }
            CushionPhase.FLOOR -> Unit
        }
    }
}

internal class Cushions {
    val items = Pillow.entries.map(::Cushion)
    val held get() = items.firstOrNull { it.phase == CushionPhase.HELD }
    val onFloor get() = items.any { it.phase == CushionPhase.FLOOR }

    fun reset() = items.forEach { it.reset() }

    fun advance(plan: RoomPlan, sofa: SofaFrame, seconds: Double, land: (Point3, Double) -> Unit) {
        if (seconds <= 0 || !seconds.isFinite()) return
        // Small substeps keep contacts consistent across emulator and headset frame rates.
        val steps = ceil(seconds * 120).toInt().coerceIn(1, 120)
        repeat(steps) {
            items[0].tick(plan, sofa, seconds / steps, items[1], land)
            items[1].tick(plan, sofa, seconds / steps, items[0], land)
        }
    }
}
