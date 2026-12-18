package com.marchdave.fitpath

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

@Composable
internal fun SoundKey(coach: Coach) {
    val muted = coach.muted
    Box(Modifier.size(54.dp).clip(RoundedCornerShape(15.dp)).background(Soft)
        .semantics { contentDescription = if (muted) "Enable sounds" else "Mute sounds" }
        .clickable { coach.muted = !coach.muted }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(34.dp)) {
            val unit = size.width / 32
            val tint = if (muted) Muted else Mint
            drawPath(Path().apply {
                moveTo(2*unit, 11*unit)
                lineTo(8*unit, 11*unit)
                lineTo(16*unit, 4*unit)
                lineTo(16*unit, 28*unit)
                lineTo(8*unit, 21*unit)
                lineTo(2*unit, 21*unit)
                close()
            }, tint)
            if (muted) {
                for (dir in listOf(1, -1)) {
                    drawLine(tint, Offset(21*unit, (16+4*dir)*unit),
                        Offset(29*unit, (16-4*dir)*unit), 2.8f*unit, StrokeCap.Round)
                }
            } else {
                for (r in listOf(9f, 15f)) {
                    drawArc(tint, -48f, 96f, false, Offset((15-r)*unit, (16-r)*unit),
                        Size(2*r*unit, 2*r*unit), style = Stroke(2.6f*unit, cap = StrokeCap.Round))
                }
            }
        }
    }
}

@Composable
internal fun Tutorial(coach: Coach, lesson: Lesson) {
    val step = lesson.ordinal
    val heading = when (lesson) {
        Lesson.MOVE -> "Move the sofa"
        Lesson.ROTATE -> "Turn the sofa"
        Lesson.DOOR -> "Will it fit?"
    }
    val instruction = when (lesson) {
        Lesson.MOVE -> "Grab a cushion, drag the sofa a little, then let go."
        Lesson.ROTATE -> "Drag the sofa sideways to turn it, or tap a 15° button."
        Lesson.DOOR -> "Try the 90 cm door and the bend beyond it. Watch the gap as you move."
    }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Soft)
        .padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            repeat(3) {
                Box(Modifier.weight(1f).height(7.dp).clip(RoundedCornerShape(4.dp))
                    .background(if (it <= step) Mint else Muted.copy(alpha = .24f)))
            }
        }
        Label("STEP ${step + 1} OF 3", 21, Mint, true)
        Label(heading, 39, bold = true)
        Label(instruction, 26, Muted)
    }
    when (lesson) {
        Lesson.MOVE -> Label("Drag up to push, down to pull.", 23, Mint)
        Lesson.ROTATE -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Key("−15°", Modifier.weight(1f)) { coach.turn(-15) }
            Key("+15°", Modifier.weight(1f)) { coach.turn(15) }
        }
        Lesson.DOOR -> Key("Try moving flat", Modifier.fillMaxWidth(), true) {
            coach.finishTutorial(true)
        }
    }
    Key("Skip tutorial", Modifier.fillMaxWidth()) { coach.finishTutorial(false) }
}
