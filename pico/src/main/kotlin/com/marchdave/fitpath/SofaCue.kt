package com.marchdave.fitpath

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp
import fitpath.Phase

internal const val CUE_WIDTH = 398
internal const val CUE_HEIGHT = 126
internal const val CUE_WIDTH_PER_METRE = .269

@Composable
internal fun SofaCue(coach: Coach) {
    val blocked = coach.blocked
    val delivered = coach.delivered && !blocked
    val spare = coach.spareText
    val tint = when {
        blocked -> Coral
        delivered -> Mint
        else -> Ice
    }
    val name = when {
        blocked -> coach.contactCue
        spare != null -> "Fits!"
        delivered -> "Delivered"
        coach.releaseToContinue -> "Release"
        coach.returning -> "Back up"
        coach.manual && coach.tiltByDrag -> "Tilt"
        coach.manual -> if (coach.turnHint) "Rotate" else "Move"
        coach.practicing && coach.progress == 0.0 -> "Drag up"
        else -> when (coach.phase) {
            Phase.LIFT -> "Lift"
            Phase.TURN -> "Pivot"
            Phase.ENTER -> "Move"
            Phase.ALIGN -> "Align"
            Phase.EXIT -> "Exit"
            Phase.PARK -> "Park"
            Phase.RETURN -> "Lower"
        }
    }
    val detail = when {
        spare != null -> spare
        delivered -> if (coach.pose.tilt > 89.0) "On end" else if (coach.pose.tilt < 1.0) "Flat" else "Tilted"
        coach.releaseToContinue -> "& regrip"
        coach.practicing && coach.progress == 0.0 -> if (coach.spec.upright) "to lift" else "to move"
        !blocked && coach.manual && coach.tiltByDrag ->
            "${coach.pose.tilt.angleText()}  ·  Turn ${coach.pose.turn.angleText()}"
        !blocked && !coach.returning && coach.turnHint -> coach.pose.turn.angleText()
        !blocked && !coach.returning && coach.phase == Phase.LIFT && !coach.manual -> coach.pose.tilt.angleText()
        else -> coach.gap.cm() + " gap"
    }
    val shape = RoundedCornerShape(46.dp)
    val background = if (blocked) Color(0xFF461C28) else Ink
    Column(Modifier.width(CUE_WIDTH.dp).height(CUE_HEIGHT.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth().height(86.dp).clip(shape).background(background)
            .border(3.dp, tint, shape).padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
            Canvas(Modifier.size(40.dp)) {
                val u = size.width / 40f
                fun line(a: Int, b: Int, c: Int, d: Int) = drawLine(background,
                    Offset(a*u, b*u), Offset(c*u, d*u), 4.5f*u, StrokeCap.Round)
                drawCircle(tint)
                when {
                    blocked -> { line(20,10,20,21); line(20,29,20,29) }
                    delivered -> { line(10,20,17,27); line(17,27,30,13) }
                    else -> { line(20,30,20,10); line(11,19,20,10); line(29,19,20,10) }
                }
            }
            Spacer(Modifier.width(12.dp))
            Label(name, 31, tint, true)
            Spacer(Modifier.width(16.dp))
            Label(detail, if (detail.length > 11) 24 else 30, bold = true)
        }
        Box(Modifier.width(4.dp).height(28.dp).background(tint))
        Box(Modifier.size(12.dp).clip(RoundedCornerShape(50)).background(tint))
    }
}
