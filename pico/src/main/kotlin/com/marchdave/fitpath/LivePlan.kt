package com.marchdave.fitpath

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import fitpath.Place
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.roundToInt

@Composable
internal fun LivePlan(coach: Coach, modifier: Modifier) {
    val spec = coach.spec
    val route = coach.route
    val sweep = coach.sweep
    val footprintMap = remember(sweep) { sweep?.image?.asImageBitmap() }
    val trail = remember(route) { List(65) { route.sample(it / 64.0).pose } }
    val corner = spec.place == Place.CORNER
    val mid = if (corner) -spec.hall / 2 else 0.0
    val halfWidth = (if (corner) spec.hall else spec.cabinWidth) / 2
    val jamb = minOf(spec.door / 2, halfWidth)
    val back = if (corner) -spec.exitHall else -spec.cabinDepth
    val entry = if (corner) 315.0 else 10.0
    val far = if (corner) 642.0 else 341.0
    val foyer = if (corner) 270.0 else 250.0
    val end = if (corner) 421.0 else halfWidth
    val right = maxOf(end, mid + foyer)
    val ink = Color(0xFF102231)
    val mint = Color(0xFF63E7C5)
    val wall = Color(0xFFB0C8D3)
    val floor = Color(0xFF244252)

    Canvas(modifier) {
        drawRect(ink)
        // Keep both axes at the same scale, with +X right and +Z toward the entrance.
        val px = minOf(size.width / (right - mid + foyer), size.height / (far - back)) * .94
        fun at(x: Double, z: Double) = center + Offset(
            ((x - (right + mid - foyer) / 2) * px).toFloat(), ((z - (back + far) / 2) * px).toFloat()
        )
        fun slab(x: Double, z: Double, x2: Double, z2: Double, color: Color) =
            drawRect(color, at(x, z), Size(((x2 - x) * px).toFloat(), ((z2 - z) * px).toFloat()))

        val left = mid - halfWidth
        val inner = mid + halfWidth
        slab(mid - foyer, entry, mid + foyer, far, Color(0xFF1C3445))
        slab(left, back, end, 0.0, floor)
        slab(left - 10, back - 10, end, back, wall)
        slab(left - 10, back, left, entry - 10, wall)
        if (corner) {
            slab(left, 0.0, inner, entry - 10, floor)
            slab(inner, 0.0, end, 10.0, wall)
        }
        slab(inner, if (corner) 0.0 else back - 10, inner + 10, entry - 10, wall)
        slab(mid - foyer, entry - 10, mid - jamb, entry, wall)
        slab(mid + jamb, entry - 10, mid + foyer, entry, wall)
        slab(mid - jamb, entry - 10, mid + jamb, entry, floor)
        for (side in listOf(-1, 1)) {
            val x = mid + side * jamb
            drawLine(mint, at(x, entry - 19), at(x, entry + 9), 2.dp.toPx())
        }

        if (sweep != null && footprintMap != null) {
            val start = at(sweep.left.toDouble(), sweep.back.toDouble())
            drawImage(footprintMap, dstOffset = IntOffset(start.x.roundToInt(), start.y.roundToInt()),
                dstSize = IntSize((sweep.width * px).roundToInt(), (sweep.depth * px).roundToInt()))
        }
        if (!coach.manual) {
            val path = Path()
            trail.forEachIndexed { i, p ->
                val point = at(p.x, p.z)
                if (i == 0) path.moveTo(point.x, point.y) else path.lineTo(point.x, point.y)
            }
            val dash = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 2.dp.toPx()))
            drawPath(path, mint.copy(alpha = .65f), style = Stroke(1.4.dp.toPx(), pathEffect = dash))
        }
        val target = at(if (corner) 200.0 else 0.0, back / 2)
        drawCircle(mint, 5.dp.toPx(), target, style = Stroke(1.5.dp.toPx()))
        drawCircle(mint, 1.6.dp.toPx(), target)

        val p = coach.pose
        val tilt = Math.toRadians(p.tilt)
        val reach = spec.length * abs(cos(tilt)) + spec.height * abs(sin(tilt))
        val footprint = Size((spec.depth * px).toFloat(), (reach * px).toFloat())
        val pivot = at(p.x, p.z)
        val topLeft = pivot - Offset(footprint.width / 2, footprint.height / 2)
        val accent = if (coach.blocked) Coral else mint
        rotate(p.turn.toFloat(), pivot) {
            val radius = CornerRadius(2.dp.toPx())
            drawRoundRect(ink, topLeft, footprint, radius, style = Stroke(2.dp.toPx()))
            drawRoundRect(accent, topLeft, footprint, radius)
            val pad = footprint.width * .23f
            val rail = topLeft + Offset(pad, pad)
            drawLine(ink, rail, rail + Offset(0f, footprint.height - 2 * pad), 1.3.dp.toPx())
        }
        // Keep the bottleneck visible even when the sofa passes over it.
        sweep?.pinch?.let {
            val point = at(it.wall.x, it.wall.z)
            drawCircle(ink, 4.8.dp.toPx(), point)
            drawCircle(if (route.fits) ClearanceYellow else Coral, 3.4.dp.toPx(), point)
        }
    }
}
