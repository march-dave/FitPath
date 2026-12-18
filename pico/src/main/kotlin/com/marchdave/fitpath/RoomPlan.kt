package com.marchdave.fitpath

import fitpath.PivotSpec
import fitpath.Place
import fitpath.Point3
import fitpath.measureDistance

internal enum class Scene(val label: String) {
    SOFA("Sofa"), CORNER("L-turn"), HOME("My Home"), LOFT("Loft"), ELEVATOR("Elevator")
}

internal data class Span(val label: String, val start: Point3, val end: Point3) {
    val cm get() = measureDistance(start, end)
}

// Each marker pair belongs to the same height on two opposing surfaces.
internal class RoomPlan(val scene: Scene, dimensions: HomeDimensions = HomeDimensions()) {
    private val lift = scene == Scene.ELEVATOR
    private val home = when (scene) {
        Scene.HOME -> dimensions.also { require(it.problem == null) }
        Scene.LOFT -> HomeDimensions(entry = 140, exit = 128)
        else -> HomeDimensions()
    }
    val entry = home.entry.toDouble()
    val exit = home.exit.toDouble()
    val width = home.door.toDouble()
    val height = home.doorHeight.toDouble()
    val ceiling = home.ceiling.toDouble()
    val center = if (lift) 0.0 else -entry / 2
    val front = if (lift) 10.0 else 315.0
    private val door = Span("Door", Point3(center - width/2, 145.0, front),
        Point3(center + width/2, 145.0, front))
    private val across = if (lift) {
        Span("Width", Point3(-77.5, 204.0, -146.0), Point3(77.5, 204.0, -146.0))
    } else {
        val y = if (entry > 128) 58.0 else 145.0
        Span("Entry", Point3(-entry, y, 72.0), Point3(0.0, y, 72.0))
    }
    private val along = if (lift) {
        Span("Depth", Point3(74.0, 204.0, 0.0), Point3(74.0, 204.0, -150.0))
    } else {
        val y = if (exit > 128) 58.0 else 145.0
        Span("Exit", Point3(170.0, y, -exit), Point3(170.0, y, 0.0))
    }
    val spans = listOf(door, across, along)

    fun applyTo(spec: PivotSpec) = if (lift) {
        spec.copy(place = Place.ELEVATOR, door = door.cm, cabinWidth = across.cm,
            cabinDepth = along.cm, upright = false, doorHeight = height, ceilingHeight = ceiling)
    } else {
        spec.copy(place = Place.CORNER, door = door.cm, hall = across.cm,
            exitHall = along.cm, upright = false, doorHeight = height, ceilingHeight = ceiling)
    }
}

internal class Survey(val plan: RoomPlan, val spanIndex: Int = 0, val a: Boolean = false, val b: Boolean = false) {
    val span = plan.spans[spanIndex]
    val measured get() = a && b
    fun mark(first: Boolean) = Survey(plan, spanIndex, a || first, b || !first)

    // Place each button just inside its wall. The measurement still uses the
    // original anchors, even if the viewer is off-centre in a narrow hall.
    fun pinPosition(first: Boolean, viewer: WalkView): Point3 {
        val point = if (first) span.start else span.end
        fun labelAxis(anchor: Double, eye: Double, a: Double, b: Double): Double {
            val projected = .89 * (anchor / 100) + .11 * eye
            if (spanIndex == 0 || a == b) return projected
            val inset = PIN_WIDTH_METRES / 2 + .015
            return projected.coerceIn(minOf(a, b) / 100 + inset, maxOf(a, b) / 100 - inset)
        }
        val x = labelAxis(point.x, viewer.x, span.start.x, span.end.x)
        val z = labelAxis(point.z, viewer.z, span.start.z, span.end.z)
        return viewer.toStage(x, point.y / 100, z)
    }
}

internal const val PIN_WIDTH_METRES = .145f
