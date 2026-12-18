package fitpath

import kotlin.math.*

data class SofaPose(val x: Double, val z: Double, val yaw: Double) {
    fun interpolate(other: SofaPose, t: Double): SofaPose {
        if (t <= 0) return this
        if (t >= 1) return other
        return SofaPose(x+(other.x-x)*t, z+(other.z-z)*t, yaw+(other.yaw-yaw)*t)
    }
}

enum class Move { BACK, CENTER, TURN, PUSH }

data class Leg(val move: Move, val start: SofaPose, val end: SofaPose, val begin: Double) {
    val distance = when (move) {
        Move.TURN -> abs(end.yaw-start.yaw)
        Move.CENTER -> abs(end.x-start.x)
        else -> abs(end.z-start.z)
    }
    val duration = when (move) {
        Move.TURN -> max(.9, distance/54)
        Move.PUSH -> max(.75, distance/106)
        else -> max(.85, distance/57)
    }
    val finish = begin + duration
    fun fraction(t: Double) = ((t-begin)/duration).coerceIn(0.0,1.0)
}

/** Playback, timeline scrubbing and one-gesture-per-leg practice use the same poses. */
class GuidedRoute private constructor(
    val plan: PassagePlan,
    val steps: List<Leg>
) {
    var time = 0.0
        private set
    var playing = false
        private set
    val duration = steps.last().finish
    val fraction get() = time / duration
    val done get() = time >= duration
    val index get() = steps.indexOfFirst { time < it.finish }.let { if (it < 0) steps.lastIndex else it }
    val current get() = steps[index]
    val target get() = if (current.move == Move.PUSH) null else steps.last().start

    fun pause() { playing = false }
    fun toggle(sim: Simulation) {
        if (done) seek(sim,0.0)
        playing = !playing
    }

    fun advance(sim: Simulation, dt: Double) {
        if (playing) seek(sim,time+dt)
    }

    fun seek(sim: Simulation, value: Double) {
        require(value.isFinite())
        time = value.coerceIn(0.0, duration)
        val leg = current
        val t = leg.fraction(time)
        // A little easing at each change of direction, with no overshoot.
        val pose = leg.start.interpolate(leg.end, t*t*(3-2*t))
        sim.setPose(pose.yaw,pose.x)
        sim.moveTo(pose.z)
        if (done) pause()
    }

    companion object {
        fun create(sim: Simulation): GuidedRoute? {
            if (sim.stage in setOf(Stage.MOVING,Stage.RETURNING,Stage.PASSED)) return null
            val initial = SofaPose(sim.offset,sim.z,sim.yaw)
            val plan = if (sim.fit.status != FitStatus.BLOCKED && sim.stage == Stage.PAUSED) {
                // An already clear, partially completed pass can simply continue.
                PassagePlan(initial.z,initial.yaw,initial.x,sim.fit.minimumGapCm)
            } else planPassage(sim) ?: return null
            val legs = mutableListOf<Leg>()
            var pose = initial
            fun add(move: Move, next: SofaPose) {
                if (next == pose) return
                legs += Leg(move,pose,next,legs.lastOrNull()?.finish ?: 0.0)
                pose = next
            }
            add(Move.BACK,pose.copy(z=plan.turnZ))
            add(Move.CENTER,pose.copy(x=plan.offset))
            add(Move.TURN,pose.copy(yaw=plan.yaw))
            add(Move.PUSH,pose.copy(z=Simulation.BEYOND))
            if (legs.isEmpty()) return null
            return GuidedRoute(plan,legs)
        }
    }
}
