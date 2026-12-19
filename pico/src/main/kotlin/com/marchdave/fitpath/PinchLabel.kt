package com.marchdave.fitpath

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import fitpath.ClearanceLimit
import fitpath.Obstacle
import fitpath.Point3

internal const val FLAG_WIDTH = 238
internal const val FLAG_METRES_PER_DEPTH = .155f
private const val FLAG_HEIGHT = 132
private const val PIN_INSET = 32

/** Lead the eye to the measured point even if the sofa hides the floor underneath.
 * Keep the pin on the same sightline, with the label offset to its right. */
internal fun Coach.pinchLabelPosition(): Point3? {
    val pinch = sweep?.pinch ?: return null
    if (blocked) return null // The existing red contact cue takes over.
    val view = view
    val corner = route.obstacle == Obstacle.CORNER || route.limitingFactor == ClearanceLimit.CORNER
    if (corner && view.openCorner < .45) return null
    val p = pinch.wall
    val anchor = view.toStage(p.x / 100, p.y / 100, p.z / 100)
    val depth = -anchor.z
    val eye = 1.60
    if (depth < .9 || anchor.x / depth !in -.42.. .52 ||
        (eye - anchor.y) / depth !in -.54.. .72) return null
    // Keep the callout near its real depth. A camera offset or head movement
    // introduces visible parallax if the pin floats close to the viewer.
    val k = .86
    val unit = depth * k * FLAG_METRES_PER_DEPTH / FLAG_WIDTH
    val offset = (FLAG_HEIGHT / 2 - 7) * unit
    return Point3(anchor.x * k + (FLAG_WIDTH / 2 - PIN_INSET) * unit,
        eye + (anchor.y - eye) * k + (if (pinch.vertical) -offset else offset), -depth * k)
}

@Composable
internal fun PinchLabel(coach: Coach) {
    val pinch = coach.sweep?.pinch
    val color = if (coach.route.fits) ClearanceYellow else Coral
    val text = coach.guidedMinimum?.let { it.cm() + " min" } ?: "Contact"
    val shape = RoundedCornerShape(30.dp)
    @Composable fun pin() {
        Box(Modifier.padding(start = (PIN_INSET - 7).dp).size(14.dp).background(color, shape))
    }
    @Composable fun stem() {
        Box(Modifier.padding(start = (PIN_INSET - 2).dp).width(4.dp).height(54.dp).background(color))
    }
    Column(Modifier.size(FLAG_WIDTH.dp, FLAG_HEIGHT.dp)) {
        if (pinch?.vertical == true) { pin(); stem() }
        Box(Modifier.size(FLAG_WIDTH.dp, 64.dp).background(Ink, shape).border(3.dp, color, shape),
            contentAlignment = Alignment.Center) {
            Label(text, if (text.length > 12) 25 else 30, color, true)
        }
        if (pinch?.vertical != true) { stem(); pin() }
    }
}
