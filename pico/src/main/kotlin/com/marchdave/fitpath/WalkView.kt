package com.marchdave.fitpath

import fitpath.PivotPose
import fitpath.Point3
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/** Viewer position on the plan, in metres. The PICO floor and eye height stay fixed.
 * Only rotate the room about Y. The dimensions of every mesh remain unchanged. */
internal data class WalkView(
    val x: Double, val z: Double, val yaw: Double, val openCorner: Double = 0.0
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
}

private fun ease(t: Double): Double {
    val u = t.coerceIn(0.0, 1.0)
    return u * u * (3 - 2 * u)
}

/** Set the viewer back from the object, allowing space to its left for the controls.
 * Enter the narrow doorway on the centreline. At the elbow, expose the inner wall's
 * footprint so the far end of the sofa stays visible through the whole turn. */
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
    return WalkView(eyeX, eyeZ, angle, opening)
}

/** Stand opposite the selected pair of jambs/walls, with both pins in view. */
internal fun Survey.view(): WalkView {
    val mid = plan.center / 100
    if (spanIndex == 0) return WalkView(mid, plan.front / 100 + maxOf(2.3, plan.width / 50), -12.0)
    if (plan.scene == Scene.ELEVATOR) {
        return if (spanIndex == 1) WalkView(0.0, .22, 0.0)
        else WalkView(-.74, -.75, 90.0)
    }
    // Wider custom spans have low pins underneath the controls.
    return if (spanIndex == 1) WalkView(mid, 2.96, if (plan.entry > 128) 0.0 else -12.0)
    else WalkView(mid, -plan.exit / 200, if (plan.exit > 128) 90.0 else 78.0)
}
