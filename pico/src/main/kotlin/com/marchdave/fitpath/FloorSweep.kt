package com.marchdave.fitpath

import fitpath.PivotPose
import fitpath.PivotRoute
import fitpath.PivotSpec
import fitpath.tightestPoint
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/** Orthogonal projection of the whole moving box, including its raised end. All units are cm. */
internal class FloorPrint(spec: PivotSpec, val pose: PivotPose) {
    private val tilt = Math.toRadians(pose.tilt)
    private val turn = Math.toRadians(pose.turn)
    val halfDepth = spec.depth / 2
    val halfReach = (spec.length * abs(cos(tilt)) + spec.height * abs(sin(tilt))) / 2
    val radiusX = halfDepth * abs(cos(turn)) + halfReach * abs(sin(turn))
    val radiusZ = halfDepth * abs(sin(turn)) + halfReach * abs(cos(turn))
}

/** A visual approximation only. Both the marker and verdict come from the continuous planner. */
internal class FloorSweep(spec: PivotSpec, route: PivotRoute) {
    val pinch = route.tightestPoint(spec)
    val prints = List(513) { FloorPrint(spec, route.sample(it / 512.0).pose) }
    // Space outside the projection is transparent except for the dimension ticks.
    private val pad = maxOf(16.0, (pinch?.gapCm ?: 0.0) + 6)
    val left = floor(prints.minOf { it.pose.x - it.radiusX } - pad).toInt()
    val back = floor(prints.minOf { it.pose.z - it.radiusZ } - pad).toInt()
    val width = ceil(prints.maxOf { it.pose.x + it.radiusX } + pad).toInt() - left
    val depth = ceil(prints.maxOf { it.pose.z + it.radiusZ } + pad).toInt() - back

    // The 3D floor and the plan inset share one image. Never rasterize during playback.
    val image by lazy { drawFloorSweep(this) }
}
