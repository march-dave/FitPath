package com.marchdave.fitpath

import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.OpacityControllerComponent
import fitpath.PivotSpec
import kotlin.math.cos
import kotlin.math.sin

/** Local X is the length of the sofa. The low end is at negative X.
 * Lift around the bottom of the collision box, as in SofaFrame.from(). */
internal class ShadowProjection(spec: PivotSpec, tilt: Double) {
    private val radians = Math.toRadians(tilt)
    private val c = cos(radians)
    private val s = sin(radians)
    private val halfLength = spec.length / 200
    private val halfHeight = spec.height / 200
    val reach = spec.length * c + spec.height * s
    val armCenter = -halfLength * c
    val armWeight = (s * s).toFloat()

    // Feet at ±80 cm on the original 180 cm frame. The lower pair also
    // leaves the ground because the feet are inset from the armrest.
    fun feet(end: Int): Contact {
        val localX = end * halfLength * 80 / 90
        val height = (halfLength + localX) * s
        val weight = (1 - height / .04).coerceIn(0.0, 1.0)
        return Contact(localX * c + halfHeight * s, (weight * weight).toFloat())
    }

    data class Contact(val offset: Double, val weight: Float)
}

internal class SofaShadows {
    private lateinit var group: Entity
    private lateinit var body: Layer
    private lateinit var arm: Layer
    private lateinit var lowFeet: Layer
    private lateinit var highFeet: Layer

    private class Layer(val mesh: Entity) {
        val opacity = OpacityControllerComponent().also { mesh.components.set(it) }
    }

    suspend fun load(root: Entity) {
        group = Entity()
        suspend fun layer(name: String): Layer {
            val mesh = Entity.loadSuspend("asset://$name.glb")
            group.addChild(mesh)
            return Layer(mesh)
        }
        body = layer("shadow")
        arm = layer("upright-shadow")
        lowFeet = layer("feet-shadow")
        highFeet = layer("feet-shadow")
        root.addChild(group)
    }

    fun hide() = group.show(false)

    fun display(sofa: SofaFrame, floor: Float = 0f) {
        group.show(true)
        group.place(sofa.center.x.toFloat(), floor + .002f, sofa.center.z.toFloat(), yaw = sofa.yaw.toFloat())
        val projection = ShadowProjection(sofa.spec, sofa.tilt)
        fun Layer.draw(offset: Double, length: Double, weight: Float, y: Float) {
            mesh.show(weight > 0f)
            if (weight <= 0f) return
            opacity.opacity = weight
            mesh.place(offset.toFloat(), y, 0f, floor = FloorBounds(length / 180, sofa.spec.depth / 80))
        }
        // Blend the soft body and armrest shadows, keeping all layers
        // below the guided floor path at 6 mm.
        body.draw(0.0, projection.reach, 1f - projection.armWeight, 0f)
        arm.draw(projection.armCenter, sofa.spec.height, projection.armWeight, .001f)
        fun Layer.feet(end: Int) {
            val contact = projection.feet(end)
            draw(contact.offset, sofa.spec.length, contact.weight, .002f)
        }
        lowFeet.feet(-1)
        highFeet.feet(1)
    }
}
