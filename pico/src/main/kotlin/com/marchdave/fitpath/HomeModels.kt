package com.marchdave.fitpath

import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.math.Vector3
import fitpath.PivotSpec

/** Adjustable room under the same metre-space root as the sofa and camera.
 * The elbow stays at x = z = 0. See home_parts() in pico/tools/corridor.py
 * for each part's fixed reference point and normalized stretch directions.
 */
internal class HomeModels {
    private enum class Part(val file: String) {
        FOYER("home_foyer"), HALL("home_hall"), TURN("home_turn"), EXIT("home_exit"),
        DOTS("home_dots"), LEFT("home_left"), RIGHT("home_right"),
        BACK_LEFT("home_rear"), BACK_RIGHT("home_rear"), ABOVE("home_above"),
        POST_LEFT("home_post_left"), POST_RIGHT("home_post_right"),
        LINTEL("home_lintel"), SILL("home_sill"),
        INNER("corner_inside"), OUTLINE("cutaway")
    }

    private lateinit var group: Entity
    private val parts = mutableMapOf<Part, Entity>()
    private var shown: PivotSpec? = null
    private var opening = 0.0

    suspend fun load(root: Entity) {
        group = Entity()
        for (part in Part.entries) {
            val model = Entity.loadSuspend("asset://${part.file}.glb")
            parts[part] = model
            group.addChild(model)
        }
        group.enabled = false
        root.addChild(group)
    }

    fun display(spec: PivotSpec?, openCorner: Double) {
        if (parts.size != Part.entries.size) return
        if (spec == null) {
            if (shown != null) group.enabled = false
            shown = null
            return
        }
        if (spec != shown) {
            layout(spec)
            group.enabled = true
        }
        // Only the finish of the inside wall moves during playback.
        if (spec != shown || openCorner != opening) {
            val height = spec.ceilingHeight / 100
            Part.INNER.fit(y = -(height + .01) * openCorner, sy = height / 2.60)
            parts.getValue(Part.OUTLINE).enabled = openCorner > .025
            opening = openCorner
        }
        shown = spec
    }

    private fun layout(spec: PivotSpec) {
        val entry = spec.hall / 100
        val exit = spec.exitHall / 100
        val ceiling = spec.ceilingHeight / 100
        val width = spec.door / 100
        val height = spec.doorHeight / 100
        val center = -entry / 2
        val end = 4.21
        val backOfFrame = 3.05
        val foyerHalfWidth = 2.70
        val trim = .075

        Part.FOYER.fit(x = center, sy = ceiling)
        Part.HALL.fit(x = end, z = backOfFrame, sx = end + entry,
            sy = ceiling, sz = backOfFrame + exit)
        Part.TURN.fit(x = center, z = -exit)
        Part.EXIT.fit(z = -exit / 2)
        Part.DOTS.fit(sx = entry, sz = exit)
        Part.OUTLINE.fit(sy = ceiling / 2.60)

        val left = center - width / 2
        val right = center + width / 2
        Part.POST_LEFT.fit(x = left, sy = height)
        Part.POST_RIGHT.fit(x = right, sy = height)
        Part.LINTEL.fit(x = center, y = height, sx = width + 2 * trim)
        Part.SILL.fit(x = center, sx = width)

        val wing = foyerHalfWidth - width / 2 - trim
        Part.LEFT.fit(x = center - foyerHalfWidth, sx = wing, sy = ceiling)
        Part.RIGHT.fit(x = center + foyerHalfWidth, sx = wing, sy = ceiling)
        Part.ABOVE.fit(x = center, y = height + trim, sx = width + 2 * trim,
            sy = ceiling - height - trim)

        // A door can fill the entire entry. Its left jamb then meets the
        // outer wall directly, leaving no back-facing plaster between them.
        val remaining = left - trim + entry
        parts.getValue(Part.BACK_LEFT).enabled = remaining > 1e-6
        if (remaining > 1e-6) Part.BACK_LEFT.fit(x = -entry, sx = remaining, sy = ceiling)
        Part.BACK_RIGHT.fit(x = right + trim, sx = end - right - trim, sy = ceiling)
    }

    private fun Part.fit(
        x: Double = 0.0, y: Double = 0.0, z: Double = 0.0,
        sx: Double = 1.0, sy: Double = 1.0, sz: Double = 1.0
    ) {
        val transform = requireNotNull(parts.getValue(this).components[TransformComponent::class.java])
        transform.setScaleVector(Vector3(sx.toFloat(), sy.toFloat(), sz.toFloat()))
        transform.setPosition(Vector3(x.toFloat(), y.toFloat(), z.toFloat()))
    }
}
