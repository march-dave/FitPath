package com.marchdave.fitpath

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withSave
import androidx.core.graphics.withTranslation
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelComponent
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.MaterialCullingMode
import com.pico.spatial.core.ecs.resource.MeshModel
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Vector2
import com.pico.spatial.core.math.Vector3
import fitpath.RoutePinch
import kotlin.math.atan2

/** One passive, depth-tested quad, between the wood and the existing arrow lights. */
internal class SweepSurface(parent: Entity) : AutoCloseable {
    private val mesh = MeshResource.createWithMeshModel(MeshModel(
        listOf(Vector3(-.5f, 0f, -.5f), Vector3(-.5f, 0f, .5f),
            Vector3(.5f, 0f, .5f), Vector3(.5f, 0f, -.5f)),
        listOf(0, 1, 2, 0, 2, 3),
        // Bitmap row zero is at the back of the room. PICO's V axis starts at the bottom.
        uv0 = listOf(Vector2(0f, 1f), Vector2(0f, 0f), Vector2(1f, 0f), Vector2(1f, 1f))
    ), null, "fitpath-sweep")
    private val material = UnlitMaterial.create(BlendingMode.TRANSPARENT).apply {
        setCullingMode(MaterialCullingMode.NONE)
        setDepthTest(true)
        setDepthWrite(false)
        setBaseColor(Color4(1f, 1f, 1f, 1f))
    }
    private val plane = Entity().also {
        it.enabled = false
        it.components.set(ModelComponent(mesh, material))
        parent.addChild(it)
    }
    private var texture: TextureResource? = null
    private var current: FloorSweep? = null

    fun display(sweep: FloorSweep?) {
        if (sweep != null && current !== sweep) {
            val next = TextureResource.create(sweep.image.straightAlpha())
            material.setBaseColorTexture(next)
            texture?.close()
            texture = next
            current = sweep
            // Above the contact shadow (.004 m), below the moving arrows (.009 m).
            plane.place((sweep.left + sweep.width / 2f) / 100, .006f,
                (sweep.back + sweep.depth / 2f) / 100,
                floor = FloorBounds(sweep.width / 100.0, sweep.depth / 100.0))
        }
        plane.show(sweep != null)
    }

    override fun close() {
        plane.enabled = false
        plane.removeFromParent()
        material.close()
        texture?.close()
        mesh.close()
    }
}

// PICO multiplies the colour by opacity on the GPU. Android Canvas stores
// premultiplied pixels, which otherwise make the translucent fill look black.
private fun Bitmap.straightAlpha(): Bitmap {
    val pixels = IntArray(width * height)
    getPixels(pixels, 0, width, 0, 0, width, height)
    return createBitmap(width, height).apply {
        setPremultiplied(false)
        setPixels(pixels, 0, width, 0, 0, width, height)
    }
}

internal fun drawFloorSweep(sweep: FloorSweep): Bitmap {
    val bitmap = createBitmap(sweep.width * 2, sweep.depth * 2)
    val canvas = Canvas(bitmap)
    canvas.scale(2f, 2f)
    canvas.translate(-sweep.left.toFloat(), -sweep.back.toFloat())
    // Replace instead of blending samples on top of one another. The same area
    // stays just as faint during a slow turn or an in-place lift.
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC)
    }
    fun layer(color: Int, outset: Float) {
        paint.color = color
        for (print in sweep.prints) {
            val p = print.pose
            val w = print.halfDepth.toFloat() + outset
            val d = print.halfReach.toFloat() + outset
            canvas.withTranslation(p.x.toFloat(), p.z.toFloat()) {
                rotate(p.turn.toFloat())
                drawRect(-w, -d, w, d, paint)
            }
        }
    }
    layer(0xC08CFAFF.toInt(), 1.2f)
    layer(0x4820CACE, 0f)
    sweep.pinch?.let { canvas.markPinch(it, sweep.prints.last()) }
    return bitmap
}

private fun Canvas.markPinch(pinch: RoutePinch, last: FloorPrint) {
    val x = pinch.sofa.x.toFloat()
    val z = pinch.sofa.z.toFloat()
    val contact = pinch.gapCm == 0.0
    val ink = if (contact) 0xFFFF4842.toInt() else 0xFFFFDE44.toInt()
    val radius = if (contact) 55f else 23f
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    // The warning wash is clipped to the swept area, even at an inside elbow.
    paint.shader = RadialGradient(x, z, radius, ink, ink and 0xFFFFFF, Shader.TileMode.CLAMP)
    withSave {
        if (contact) {
            // The last legal pose touches the obstacle. Highlight that area only.
            val p = last.pose
            val w = last.halfDepth.toFloat()
            val d = last.halfReach.toFloat()
            translate(p.x.toFloat(), p.z.toFloat())
            rotate(p.turn.toFloat())
            clipRect(-w, -d, w, d)
            rotate(-p.turn.toFloat())
            translate(-p.x.toFloat(), -p.z.toFloat())
        } else paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
        drawCircle(x, z, radius, paint)
    }
    paint.shader = null
    paint.xfermode = null
    paint.color = ink
    paint.style = Paint.Style.STROKE
    paint.strokeWidth = 1.9f
    drawCircle(x, z, 10f, paint)
    if (contact) {
        drawLine(x - 4f, z - 4f, x + 4f, z + 4f, paint)
        drawLine(x + 4f, z - 4f, x - 4f, z + 4f, paint)
    } else if (!pinch.vertical) {
        val end = pinch.gapCm.toFloat()
        withTranslation(x, z) {
            rotate(Math.toDegrees(atan2(pinch.wall.z - pinch.sofa.z, pinch.wall.x - pinch.sofa.x)).toFloat())
            paint.strokeWidth = 1.3f
            drawLine(0f, 0f, end, 0f, paint)
            for (tick in listOf(0f, end)) drawLine(tick, -4f, tick, 4f, paint)
        }
    }
}
