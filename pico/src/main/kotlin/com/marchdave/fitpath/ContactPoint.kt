package com.marchdave.fitpath

import fitpath.PivotPose
import fitpath.PivotSpec
import fitpath.Place
import fitpath.Point3
import fitpath.nearestSofaPointCm
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** Marker position in room metres, before applying the viewer transform. */
internal fun contactPoint(spec: PivotSpec, pose: PivotPose, cornerContact: Boolean): Point3 {
    val hit = nearestSofaPointCm(spec, pose)
    if (!cornerContact || spec.place != Place.CORNER) {
        return Point3(hit.x / 100, hit.y / 100, hit.z / 100)
    }
    // Manual motion stops a fraction of a millimetre short. Pin the light to
    // the actual elbow even if another side of the sofa is just as close.
    // Project the elbow (0, 0) onto the sofa's local axes. In sofa.py the
    // front cushion lip is 42 cm high between the armrests at ±73.9 cm.
    val turn = Math.toRadians(pose.turn)
    val along = pose.z * cos(turn) - pose.x * sin(turn)
    val depth = -pose.x * cos(turn) - pose.z * sin(turn)
    val onSeat = pose.tilt == 0.0 && depth > 0 && abs(along) < spec.length * (73.9 / 180)
    val height = if (onSeat) spec.height * (42.0 / 85) else hit.y
    return Point3(0.0, height / 100, 0.0)
}
