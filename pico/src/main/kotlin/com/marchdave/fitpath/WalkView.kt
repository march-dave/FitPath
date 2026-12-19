package com.marchdave.fitpath

import fitpath.PivotPose
import fitpath.Point3
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

internal const val PANEL_WIDTH_METRES = .96f
internal const val ROUTE_PANEL_X = -.207f
internal const val ROUTE_PANEL_Z = -.713f
internal const val ROUTE_PANEL_SCALE = .258f
internal const val ROUTE_PANEL_YAW = 13f

private val panelYaw = Math.toRadians(ROUTE_PANEL_YAW.toDouble())
private val halfPanel = PANEL_WIDTH_METRES * ROUTE_PANEL_SCALE / 2.0
private val leftX = ROUTE_PANEL_X - halfPanel * cos(panelYaw)
private val leftZ = ROUTE_PANEL_Z + halfPanel * sin(panelYaw)

/** Viewer position on the plan, in metres. The PICO floor and eye height stay fixed.
 * Only rotate the room about Y. The dimensions of every mesh remain unchanged. */
internal data class WalkView(
    val x: Double, val z: Double, val yaw: Double, val openCorner: Double = 0.0,
    private val elevatorFront: Double? = null
) {
    private val radians = Math.toRadians(yaw)
    private val c = cos(radians)
    private val s = sin(radians)

    fun toStage(worldX: Double, y: Double, worldZ: Double) = Point3(
        (worldX - x) * c + (worldZ - z) * s, y, (worldZ - z) * c - (worldX - x) * s
    )

    // Invert the stage yaw before giving the requested translation to the solver.
    fun toFloor(right: Double, depth: Double) =
        (right * c - depth * s) to (right * s + depth * c)

    /** Keep the whole tag under the ceiling. Moving along the sightline and
     * scaling by depth keeps the same apparent size and leaves the sofa visible. */
    fun cuePosition(anchor: Point3, ceilingMetres: Double, turn: Boolean, contact: Boolean): Point3? {
        val point = toStage(anchor.x, anchor.y, anchor.z)
        val distance = -point.z
        if (distance <= .65) return null
        val eye = 1.60
        val rise = anchor.y + (if (turn && !contact) .61 else .41) - eye
        val centerX = maxOf(.092 * distance, point.x)
        val halfWidth = distance * CUE_WIDTH_PER_METRE / 2
        val halfHeight = halfWidth * CUE_HEIGHT / CUE_WIDTH
        val headroom = ceilingMetres - eye - .04
        var k = if (openCorner > .95 || contact) .78 else minOf(.82, 1.48 / distance)
        if (elevatorFront != null) {
            // A viewer-facing panel is angled relative to the jamb. Project its
            // farthest edge onto the room's Z axis and leave 8 cm in the lobby.
            val farDepth = distance * c - centerX * s + halfWidth * abs(s)
            if (farDepth > 0) k = minOf(k, (z - elevatorFront - .08) / farDepth)
        }
        if (openCorner > .025) {
            // The cutaway keeps a vertical post at the elbow. In wide halls
            // it can cross the exit label even when the wall is hidden.
            val postDepth = -toStage(0.0, 0.0, 0.0).z
            k = minOf(k, maxOf(1.0, postDepth - .08) / distance)
        }
        if ((rise + halfHeight) * k > headroom) {
            // At very close range lower the tag instead of bringing it closer.
            k = minOf(k, maxOf(1.0 / distance, headroom / (rise + halfHeight)))
        }
        val y = eye + minOf(rise * k, headroom - halfHeight * k)
        return Point3(centerX * k, y, -distance * k)
    }
}

private fun ease(t: Double): Double {
    val u = t.coerceIn(0.0, 1.0)
    return u * u * (3 - 2 * u)
}

/** Freeze the point followed during a grip. On release, interpolate that point
 * so the view still passes through the doorway and exposes the corner in order. */
internal data class DragView(val start: PivotPose, val progress: Double? = null) {
    fun target(end: PivotPose): PivotPose {
        val t = ease(progress ?: return start)
        return start.copy(x = start.x + (end.x - start.x) * t, z = start.z + (end.z - start.z) * t)
    }
}

/** Translate the viewer and the fixed panel together. Project its left edge
 * using the current yaw and leave 2 cm beside the jamb. Ease into the offset
 * before the panel (less than 80 cm from the eye) reaches the door. */
private fun WalkView.clearJamb(plan: RoomPlan): WalkView {
    val approach = ease((plan.front / 100 + 1.60 - z) / .80)
    if (approach == 0.0) return this
    val edge = x + toFloor(leftX, leftZ).first
    val required = (plan.center - plan.width / 2) / 100 + .02
    return if (edge >= required) this else copy(x = x + (required - edge) * approach)
}

/** At the elbow expose the inner wall's footprint so the far end of the
 * sofa stays visible through the whole turn. */
internal fun followView(plan: RoomPlan, pose: PivotPose): WalkView {
    val x = pose.x / 100
    val z = pose.z / 100
    val center = plan.center / 100
    val elevator = plan.scene == Scene.ELEVATOR
    val approach = ease((z - plan.front / 100 + .65) / 1.85)
    val opening = if (elevator) 0.0 else ease((1.35 - z) / 1.07)
    val atTurn = if (elevator) 0.0 else ease((.50 - z) / .91)
    val side = if (elevator) 1.15 else 1.50
    val eyeX = center + side * approach + atTurn * 1.87
    val eyeZ = if (elevator) z + 3.65 else {
        // Pass through the jamb before moving sideways into the cutaway.
        val behind = 3.70 - .99 * ease((1.10 - z) / .83)
        maxOf(2.94, z + behind)
    }
    val targetX = x.coerceIn(center - .30, if (elevator) .30 else 3.30)
    val angle = Math.toDegrees(atan2(targetX - eyeX, eyeZ - z)) - 12.0
    if (elevator) return WalkView(eyeX, eyeZ, angle, elevatorFront = plan.front / 100)
    return WalkView(eyeX, eyeZ, angle, opening).clearJamb(plan)
}

/** Stand opposite the selected pair of jambs/walls, with both pins in view. */
internal fun Survey.view(): WalkView {
    val mid = plan.center / 100
    if (spanIndex == 0) return WalkView(mid, plan.front / 100 + maxOf(2.3, plan.width / 50), -12.0)
    if (plan.scene == Scene.ELEVATOR) {
        return if (spanIndex == 1) WalkView(0.0, .22, 0.0)
        else WalkView(-.74, -.75, 90.0)
    }
    // The angled panel reaches 46.3 cm to the left of the sightline.
    // Leave 50 cm on that side without changing the measured points.
    val width = if (spanIndex == 1) plan.entry else plan.exit
    val offset = maxOf(0.0, .50 - width / 200)
    // Wider custom spans have low pins underneath the controls.
    return if (spanIndex == 1) WalkView(mid + offset, 2.96, if (width > 128) 0.0 else -12.0)
    else WalkView(mid, -plan.exit / 200 + offset, if (width > 128) 90.0 else 78.0)
}
