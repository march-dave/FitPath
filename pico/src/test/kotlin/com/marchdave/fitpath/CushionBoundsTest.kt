package com.marchdave.fitpath

import fitpath.Point3
import org.junit.Assert.assertEquals
import org.junit.Test

class CushionBoundsTest {
    @Test fun fastDragCannotCrossAWallOrLintelButFitsThroughTheOpening() {
        val plan = RoomPlan(Scene.CORNER)
        fun drag(x: Double, y: Double) =
            plan.limitCushion(Point3(x, y, 4.0), Point3(x, y, 1.0), .16)
        assertEquals(3.31, drag(-1.0, .8).z, 1e-8)
        assertEquals(3.31, drag(-.575, 2.1).z, 1e-8)
        assertEquals(1.0, drag(-.575, .8).z, 1e-8)
        val lifted = plan.limitCushion(Point3(-.575, .8, 3.1), Point3(-.575, 2.4, 3.1), .16)
        assertEquals(1.94, lifted.y, 1e-8)
    }

    @Test fun slidingAroundTheInsideCornerUsesBothCustomHallWidths() {
        val plan = RoomPlan(Scene.HOME, HomeDimensions(entry = 140, exit = 100))
        val blocked = plan.limitCushion(Point3(-.50, .5, 2.0), Point3(1.0, .5, .5), .16)
        assertEquals(-.16, blocked.x, 1e-8)
        assertEquals(.50, blocked.z, 1e-8)
        val corner = plan.limitCushion(blocked, Point3(-2.0, .5, -1.5), .16)
        assertEquals(-1.24, corner.x, 1e-8)
        assertEquals(-.84, corner.z, 1e-8)
        val exit = plan.limitCushion(corner, Point3(1.50, .5, -.5), .16)
        assertEquals(1.50, exit.x, 1e-8)
    }

    @Test fun cabinHasItsOwnHeightAndWalls() {
        val plan = RoomPlan(Scene.ELEVATOR)
        val inside = plan.limitCushion(Point3(0.0, .7, 1.0), Point3(0.0, .7, -2.0), .16)
        assertEquals(-1.34, inside.z, 1e-8)
        val right = plan.limitCushion(inside, Point3(2.0, 2.5, -1.34), .16)
        assertEquals(.615, right.x, 1e-8)
        assertEquals(2.14, right.y, 1e-8)
    }
}
