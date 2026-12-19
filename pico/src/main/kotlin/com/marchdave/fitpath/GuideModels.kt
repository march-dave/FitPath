package com.marchdave.fitpath

import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.OpacityControllerComponent
import com.pico.spatial.core.ecs.PointLightComponent
import com.pico.spatial.core.math.Color4
import fitpath.Point3
import fitpath.PivotRoute
import kotlin.math.cos
import kotlin.math.sin

/** Passive scenery. Only the solid sofa and loose cushions accept gestures. */
internal class GuideModels {
    private lateinit var group: Entity
    private lateinit var edge: Entity
    private lateinit var warning: Entity
    private lateinit var success: Entity
    private lateinit var wave: Entity
    private lateinit var target: Entity
    private lateinit var arrow: Entity
    private lateinit var tiltArrow: Entity
    private lateinit var rim: Entity
    private lateinit var ghost: Entity
    private lateinit var light: Entity
    private lateinit var bulb: PointLightComponent
    private lateinit var opacity: OpacityControllerComponent
    private lateinit var steps: List<Entity>
    private var surface: SweepSurface? = null
    private var lastRoute: PivotRoute? = null
    private var path = emptyList<Step>()
    private var ready = false

    suspend fun load(root: Entity, sofa: Entity) {
        group = Entity()
        suspend fun part(name: String) = Entity.loadSuspend("asset://guide_$name.glb")
            .also { group.addChild(it) }
        edge = part("cyan")
        warning = part("red")
        success = part("green")
        wave = part("wave")
        target = part("hit")
        arrow = part("turn")
        tiltArrow = part("tilt")
        rim = part("rim")
        ghost = part("sofa")
        opacity = OpacityControllerComponent()
        sofa.components.set(opacity)
        val step = part("step")
        steps = listOf(step) + List(STEP_COUNT - 1) {
            step.clone()?.also { group.addChild(it) } ?: part("step")
        }
        light = Entity()
        bulb = PointLightComponent(Color4(.04f, .80f, 1f, 1f), 45f, .90f)
        light.components.set(bulb)
        group.addChild(light)
        group.enabled = false
        root.addChild(group)
        ready = true
    }

    fun close() {
        surface?.close()
        surface = null
    }

    fun hide() {
        if (!ready) return
        group.show(false)
        opacity.opacity = 1f
    }

    /** Put the tilt cue beside the rightmost projected corner, at mid-height.
     * Bring it forward along that sightline so the wall beside a narrow door
     * cannot hide it. The group's parent already applies the view transform. */
    private fun showTilt(coach: Coach, middle: Float, reach: Double) {
        val view = coach.view
        val p = coach.pose
        val centre = view.toStage(p.x / 100, middle.toDouble(), p.z / 100)
        val distance = -centre.z
        if (distance <= .65) {
            tiltArrow.show(false)
            return
        }
        val angle = Math.toRadians(p.turn - view.yaw)
        val c = cos(angle)
        val s = sin(angle)
        var right = centre.x / distance
        for (i in -1..1 step 2) for (j in -1..1 step 2) {
            val across = i * coach.spec.depth / 200
            val along = j * reach / 200
            val x = centre.x + across * c + along * s
            val depth = distance - across * s + along * c
            right = maxOf(right, x / maxOf(.1, depth))
        }
        val depth = minOf(1.4, distance * .65)
        val (dx, dz) = view.toFloor((right + .055) * depth, -depth)
        val y = 1.60 + (centre.y - 1.60) * depth / distance
        tiltArrow.place((view.x + dx).toFloat(), y.toFloat(), (view.z + dz).toFloat(),
            (depth / 3.5).toFloat(), yaw = -view.yaw.toFloat())
        tiltArrow.show(true)
    }

    fun display(coach: Coach, x: Float, y: Float, z: Float, yaw: Float,
                roll: Float, reach: Double, hit: Point3?, elapsed: Float) {
        if (!ready) return
        val preview = coach.scene == Scene.SOFA
        val guided = !preview && !coach.manual
        val blocked = hit != null
        val done = !preview && coach.delivered && !blocked
        val demo = coach.demonstrating
        group.show(true)
        val sweep = coach.sweep
        if (sweep != null && surface == null) surface = SweepSurface(group)
        surface?.display(sweep)
        opacity.opacity = if (demo) 0f else 1f
        val floor = if (preview) coach.floorY else 0f
        val foot = coach.spec.copy(length = reach)
        val frame = when {
            blocked -> warning
            done -> success
            else -> edge
        }
        edge.show(frame == edge)
        success.show(frame == success)
        warning.show(frame == warning)
        frame.place(x, floor + .011f, z, yaw = yaw, sofaSize = foot)

        val lead = coach.leadPose
        ghost.show(lead != null || demo)
        val highlight = !blocked && !done && (coach.gripping || coach.turnHint || demo ||
            coach.lesson == Lesson.MOVE || lead != null)
        rim.show(highlight)
        if (lead != null) {
            val gx = lead.x.toFloat() / 100
            val gz = lead.z.toFloat() / 100
            val gy = lead.top(coach.spec) / 2
            for (part in listOf(ghost, rim)) part.place(gx, gy, gz,
                yaw = 90f - lead.turn.toFloat(), roll = lead.tilt.toFloat(), sofaSize = coach.spec)
        } else if (highlight) {
            rim.place(x, y, z, yaw = yaw, roll = roll, sofaSize = coach.spec)
            if (demo) ghost.place(x, y, z, yaw = yaw, roll = roll, sofaSize = coach.spec)
        }
        val turn = coach.turnHint && !done && !blocked
        arrow.show(turn)
        if (turn) {
            val heading = if (preview) yaw else 90f - coach.pose.turn.toFloat()
            val top = (y * 2 - floor + .25f).coerceAtMost(coach.spec.ceilingHeight.toFloat()/100 - .16f)
            arrow.place(x, top, z, .95f, yaw = heading - (if (preview) 0f else 45f), pitch = 32f)
        }
        if (turn && !preview && coach.tiltByDrag && (coach.firstTry || coach.manual)) {
            showTilt(coach, y, reach)
        } else tiltArrow.show(false)

        val pulse = sin(elapsed * 4.2f)
        wave.show(done && elapsed < 1.35f)
        if (done && elapsed < 1.35f) {
            wave.place(x, .013f, z, .64f + elapsed * .64f)
        }
        target.show(blocked)
        if (hit != null) {
            val view = coach.view
            val (ox, oz) = view.toFloor(0.0, .055)
            target.place((hit.x + ox).toFloat(), hit.y.toFloat(), (hit.z + oz).toFloat(),
                1f + .10f * pulse, yaw = -view.yaw.toFloat(), pitch = 90f)
        }

        // Keep a single local light under the active grip or at the impact.
        light.show(highlight || blocked || done)
        if (hit != null) {
            bulb.color = Color4(1f, .016f, .007f, 1f)
            bulb.intensity = 96f + 18f * pulse
            light.place(hit.x.toFloat(), hit.y.toFloat() + .07f, hit.z.toFloat())
        } else if (highlight || done) {
            bulb.color = if (done) Color4(.01f, 1f, .24f, 1f) else Color4(.02f, .60f, 1f, 1f)
            bulb.intensity = if (done) 115f else 65f
            light.place(x, floor + .16f, z)
        }
        if (lastRoute !== coach.route) {
            lastRoute = coach.route
            path = coach.route.steps()
        }
        steps.forEachIndexed { index, model ->
            val step = path.getOrNull(index)
            val visible = guided && !done && step != null &&
                (if (coach.returning) step.progress <= coach.progress else step.progress >= coach.progress - .2)
            model.show(visible)
            if (visible) {
                val offset = if (coach.returning) 180f else 0f
                val phase = if (coach.returning) -index else index
                val scale = .92f + .19f * sin(phase * 1.24f - elapsed * 5f)
                model.place(step.x, .009f, step.z, scale, step.yaw + offset)
            }
        }
    }
}
