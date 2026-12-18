package com.marchdave.fitpath

import fitpath.PivotSpec
import fitpath.Place
import fitpath.Point3
import fitpath.measureDistance

internal enum class Scene(val label: String) {
    SOFA("Sofa"), CORNER("L-turn"), LOFT("Loft"), ELEVATOR("Elevator")
}

internal data class Span(val label: String, val start: Point3, val end: Point3) {
    val cm get() = measureDistance(start, end)
}

// Each marker pair belongs to the same height on two opposing surfaces.
internal class RoomPlan(val scene: Scene) {
    private val lift = scene == Scene.ELEVATOR
    private val entry = if (scene == Scene.LOFT) 140.0 else 115.0
    val exit = if (scene == Scene.LOFT) 128.0 else 115.0
    val center = if (lift) 0.0 else -entry / 2
    val front = if (lift) 10.0 else 315.0
    private val door = Span("Door", Point3(center - 45, 145.0, front), Point3(center + 45, 145.0, front))
    private val across = if (lift) {
        Span("Width", Point3(-77.5, 204.0, -146.0), Point3(77.5, 204.0, -146.0))
    } else {
        Span("Entry", Point3(-entry, 145.0, 72.0), Point3(0.0, 145.0, 72.0))
    }
    private val along = if (lift) {
        Span("Depth", Point3(74.0, 204.0, 0.0), Point3(74.0, 204.0, -150.0))
    } else {
        Span("Exit", Point3(170.0, 145.0, -exit), Point3(170.0, 145.0, 0.0))
    }
    val spans = listOf(door, across, along)

    fun applyTo(spec: PivotSpec) = if (lift) {
        spec.copy(place = Place.ELEVATOR, door = door.cm, cabinWidth = across.cm,
            cabinDepth = along.cm, upright = false)
    } else {
        spec.copy(place = Place.CORNER, door = door.cm, hall = across.cm,
            exitHall = along.cm, upright = false)
    }
}

internal class Survey(val plan: RoomPlan, val spanIndex: Int = 0, val a: Boolean = false, val b: Boolean = false) {
    val span = plan.spans[spanIndex]
    val measured get() = a && b
    fun mark(first: Boolean) = Survey(plan, spanIndex, a || first, b || !first)
}
