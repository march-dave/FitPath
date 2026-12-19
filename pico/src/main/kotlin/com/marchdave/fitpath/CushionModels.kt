package com.marchdave.fitpath

import com.pico.spatial.core.ecs.CollisionComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.InteractableComponent
import com.pico.spatial.core.ecs.resource.PhysicsMaterialResource
import com.pico.spatial.core.ecs.resource.ShapeResource
import com.pico.spatial.core.math.Vector3

/** The root carries the room transform. Each grip stays on the visible pillow
 * mesh, never on its shadow or the transparent guide. */
internal class CushionModels {
    private class Model(val mount: Entity, val mesh: Entity, val shadow: Entity)
    private val models = mutableListOf<Model>()

    suspend fun load(root: Entity) {
        for (p in Pillow.entries) {
            val mesh = Entity.loadSuspend("asset://pillow_${p.asset}.glb")
            val box = Vector3(p.width.toFloat(), p.height.toFloat(), p.thickness.toFloat())
            mesh.components.set(CollisionComponent(listOf(ShapeResource.createBox(box)), PhysicsMaterialResource()))
            mesh.components.set(InteractableComponent())
            val mount = Entity()
            mount.addChild(mesh)
            root.addChild(mount)
            val shadow = Entity.loadSuspend("asset://pillow_shadow.glb")
            root.addChild(shadow)
            models += Model(mount, mesh, shadow)
        }
    }

    fun index(entity: Entity?) = models.indexOfFirst { it.mesh == entity }

    fun display(cushions: Cushions, sofa: SofaFrame?) {
        models.forEachIndexed { i, model ->
            model.mount.show(sofa != null)
            if (sofa == null) {
                model.shadow.show(false)
                return@forEachIndexed
            }
            val item = cushions.items[i]
            val p = item.pose(sofa)
            val x = p.point.x.toFloat()
            val z = p.point.z.toFloat()
            model.mount.place(x, p.point.y.toFloat(), z, yaw = p.yaw.toFloat(),
                roll = p.tilt.toFloat(), sofaSize = sofa.spec)
            model.mesh.place(0f, 0f, 0f, yaw = p.twist.toFloat(), pitch = p.pitch.toFloat(), roll = p.roll.toFloat())
            val shadow = item.detached && p.point.y < .52
            model.shadow.show(shadow)
            if (shadow) model.shadow.place(x, .005f, z,
                scale = (1.10 - .55 * p.point.y).toFloat(), yaw = (p.yaw + p.twist).toFloat())
        }
    }
}
