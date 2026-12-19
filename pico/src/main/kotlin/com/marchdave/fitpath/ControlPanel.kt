package com.marchdave.fitpath

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

internal const val PANEL_WIDTH = 574
internal const val PIN_SIZE = 76
internal const val PLAQUE_WIDTH = 350
internal val Ink = Color(0xFF102231)
internal val Soft = Color(0xFF22394A)
internal val Mint = Color(0xFF63E7C5)
internal val Muted = Color(0xFFBCCFD8)
internal val Gold = Color(0xFFFFC269)
internal val ClearanceYellow = Color(0xFFFFDF62)
internal val Coral = Color(0xFFFF8B81)
internal val Ice = Color(0xFF7CE6FF)

@Composable
internal fun Label(text: String, size: Int = 23, color: Color = Color.White, bold: Boolean = false) {
    BasicText(text, style = TextStyle(color = color, fontSize = size.sp,
        lineHeight = (size + 6).sp, fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium))
}

@Composable
internal fun Key(text: String, modifier: Modifier, selected: Boolean = false, action: () -> Unit) {
    Box(modifier.height(58.dp).clip(RoundedCornerShape(16.dp))
        .background(if (selected) Mint else Soft).clickable(onClick = action),
        contentAlignment = Alignment.Center) {
        Label(text, 23, if (selected) Ink else Color.White, true)
    }
}

@Composable
internal fun DoorPlaque(plan: RoomPlan) {
    Box(Modifier.size(PLAQUE_WIDTH.dp, 80.dp).clip(RoundedCornerShape(20.dp))
        .background(Ink), contentAlignment = Alignment.Center) {
        Label("${plan.width.toInt()} × ${plan.height.toInt()} cm", 40, Mint, true)
    }
}

@Composable
internal fun ControlPanel(coach: Coach) {
    val sofa = coach.scene == Scene.SOFA
    val survey = coach.survey
    val shape = RoundedCornerShape(40.dp)
    Column(Modifier.width(PANEL_WIDTH.dp).clip(shape).background(Ink)
        .border(2.dp, Color(0xFF466172), shape).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(if (!sofa || coach.draft != null) 11.dp else 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Image(painterResource(R.drawable.ic_fitpath), null, Modifier.size(50.dp))
            Spacer(Modifier.width(8.dp))
            if (coach.expanded && !coach.controlsLocked && !coach.manual && !coach.firstTry) {
                Key("Compact", Modifier.width(135.dp)) { coach.expanded = false }
            } else Label("FitPath", 37, bold = true)
            Spacer(Modifier.weight(1f))
            SoundKey(coach)
            Spacer(Modifier.width(10.dp))
            if (coach.compact) Key("Controls", Modifier.width(142.dp)) { coach.expanded = true }
            else if (coach.lesson != null) Label("QUICK START", 21, Mint, true)
            else if (coach.draft != null) Label("MY HOME", 21, Mint, true)
            else if (coach.reportOpen) Label("FIT REPORT", 21, Mint, true)
            else if (survey != null) Label("MEASURE", 20, Mint, true)
            else Row(Modifier.clip(RoundedCornerShape(16.dp)).background(Soft).padding(4.dp)) {
                val choices = if (sofa) listOf("Studio", "Room") else listOf("Follow", "Hold view")
                for ((index, name) in choices.withIndex()) {
                    val first = index == 0
                    val active = (if (sofa) coach.studio else coach.following) == first
                    Box(Modifier.width(103.dp).height(46.dp).clip(RoundedCornerShape(13.dp))
                        .background(if (active) Color(0xFF395968) else Soft)
                        .clickable { if (sofa) coach.studio = first else coach.follow(first) },
                        contentAlignment = Alignment.Center) {
                        Label(name, 20, if (active) Mint else Muted, true)
                    }
                }
            }
        }
        if (coach.compact) {
            CompactGuide(coach)
            return@Column
        }
        coach.lesson?.let {
            Tutorial(coach, it)
            return@Column
        }
        coach.draft?.let {
            HomeEditor(coach, it)
            return@Column
        }
        if (coach.reportOpen) {
            ReportPanel(coach)
            return@Column
        }
        Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            Scene.entries.forEach { scene ->
                val weight = when (scene) {
                    Scene.HOME -> 1.48f
                    Scene.ELEVATOR -> 1.36f
                    Scene.CORNER -> 1.07f
                    else -> .88f
                }
                Key(scene.label, Modifier.weight(weight), coach.visibleScene == scene) {
                    if (scene == Scene.HOME && survey == null) coach.openHome()
                    else coach.select(scene)
                }
            }
        }
        if (survey != null) {
            SurveyControls(coach, survey)
            return@Column
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Dimension.entries.forEach { dim ->
                val (name, value) = when (dim) {
                    Dimension.LENGTH -> "Length" to coach.spec.length
                    Dimension.DEPTH -> "Depth" to coach.spec.depth
                    Dimension.HEIGHT -> "Height" to coach.spec.height
                }
                val active = dim == coach.dimension
                Column(Modifier.weight(1f).clip(RoundedCornerShape(13.dp))
                    .background(if (active) Soft else Ink).clickable { coach.dimension = dim }
                    .padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Label(name, 19, if (active) Mint else Muted, true)
                    Label(value.toInt().toString() + " cm", 22, bold = true)
                }
            }
            Key("−", Modifier.width(58.dp)) { coach.resize(-1) }
            Key("+", Modifier.width(58.dp)) { coach.resize(1) }
        }
        if (coach.inRoom && coach.room.editing) {
            ChooseFloor(coach)
            return@Column
        }
        if (coach.inRoom) {
            val gap = coach.room.gap(coach.spec) * 100
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (gap < .5) {
                    Label("Area edge reached", 30, Gold, true)
                    Label("Move inward or choose a larger area.", 22, Muted)
                } else {
                    Label("Room preview", 32, Mint, true)
                    Label(String.format(Locale.US, "%.1f cm to the marked edge", gap), 23, Muted)
                }
            }
        } else if (sofa) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Label("Life-size preview", 32, Mint, true)
                Label("Select a dimension and tap + or − to resize.", 23, Muted)
            }
        } else {
            RouteStatus(coach)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Label("Drag to", 22, Muted)
            Key(if (coach.practicing) "Guide" else "Move", Modifier.weight(1f), !coach.turnByDrag) {
                coach.dragMode = DragMode.MOVE
            }
            Key("Rotate", Modifier.weight(1f), coach.dragMode == DragMode.ROTATE) {
                coach.dragMode = DragMode.ROTATE
            }
            if (!sofa) Key("Tilt + turn", Modifier.weight(1f), coach.tiltByDrag) {
                coach.dragMode = DragMode.TILT_AND_TURN
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            val tilt = !sofa && coach.tiltByDrag
            Key(if (tilt) "Turn −" else "−15°", Modifier.weight(1f)) { coach.turn(-15) }
            Key(if (tilt) "Turn +" else "+15°", Modifier.weight(1f)) { coach.turn(15) }
            if (tilt) {
                Key("Tilt −", Modifier.weight(1f)) { coach.tiltBy(-15) }
                Key("Tilt +", Modifier.weight(1f)) { coach.tiltBy(15) }
            } else if (!sofa) {
                Key(if (coach.pose.tilt > 45) "Lower" else "Lift", Modifier.weight(1f)) { coach.lift() }
            }
            Key("Reset", Modifier.weight(1f)) { coach.reset() }
        }
        if (sofa) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (coach.inRoom) Key("Edit area", Modifier.weight(.78f)) { coach.editArea() }
                else Key("Tutorial", Modifier.weight(.63f)) { coach.startTutorial() }
                Key("Test the L-turn  →", Modifier.weight(1f), true) {
                    coach.select(Scene.CORNER)
                    coach.play(false)
                }
            }
        } else {
            RouteButtons(coach)
        }
    }
}

@Composable
private fun ChooseFloor(coach: Coach) {
    val area = coach.room.area(coach.spec)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Label(String.format(Locale.US, "Floor area   %.0f × %.0f cm",
            area.width * 100, area.depth * 100), 29, Mint, true)
        Label("Drag the outline onto clear floor. Furniture is not detected.", 22, Muted)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        AreaSize.entries.forEach { preset ->
            Key(preset.label, Modifier.weight(1f), preset == coach.room.size) { coach.editArea(preset) }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Key("−15°", Modifier.weight(1f)) { coach.turn(-15) }
        Key("+15°", Modifier.weight(1f)) { coach.turn(15) }
        Key("Reset", Modifier.weight(1f)) { coach.reset() }
    }
    Key("Place sofa", Modifier.fillMaxWidth(), true) { coach.placeSofa() }
}

@Composable
private fun RouteMinimum(coach: Coach) {
    val gap = coach.guidedMinimum ?: return
    val limit = coach.route.bottleneck()
    val text = if (coach.delivered) {
        val carry = if (coach.spec.upright) "On end" else "Flat"
        "$carry   ·   Limited by ${limit.lowercase()}"
    } else "${gap.cm()} min   ·   $limit"
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        Box(Modifier.size(11.dp).background(ClearanceYellow, RoundedCornerShape(50)))
        Label(text, 19, ClearanceYellow, true)
    }
}

@Composable
private fun RouteStatus(coach: Coach) {
    val heading = coach.actionTitle
    val spec = coach.spec
    val info = if (coach.scene == Scene.ELEVATOR) "Cabin 155 × 150 cm"
        else "Halls ${spec.hall.toInt()} / ${spec.exitHall.toInt()} cm"
    val color = if (coach.blocked) Coral else Mint
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Label("Door ${spec.door.toInt()} × ${spec.doorHeight.toInt()} cm", 21, Muted)
                Label(info, 21, Muted)
            }
            if (coach.scene == Scene.HOME) {
                Key("Edit", Modifier.width(82.dp)) { coach.openHome() }
                Spacer(Modifier.width(8.dp))
            }
            Key("Measure", Modifier.width(134.dp)) { coach.measure() }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Label(heading, 27, color, true)
                val tilting = coach.tiltByDrag && !coach.playing && !coach.returning
                val pillowTip = when {
                    coach.playing || coach.blocked -> null
                    coach.cushions.held != null -> if (coach.pose.tilt <= 5)
                        "Tap the sofa to put the cushion back." else "Drag to move. Tap again to drop."
                    coach.cushions.onFloor -> "Tap or drag a fallen cushion to lift it."
                    else -> null
                }
                if (tilting) {
                    Label("Turn ${coach.pose.turn.angleText()}  ·  Tilt ${coach.pose.tilt.angleText()}  ·  ${coach.gap.cm()} gap",
                        19, Muted)
                    Label(pillowTip ?: "Drag sideways to turn, up/down to tilt.", 19, Mint)
                } else if (coach.firstTry) {
                    Label("Start with the sofa flat.", 21, Muted)
                } else if (!coach.delivered || coach.manual) {
                    val state = when {
                        coach.pose.tilt > 89 -> "On end"
                        coach.pose.tilt > 1 -> if (coach.manual) "Tilted" else "Lifting"
                        else -> "Flat"
                    }
                    val angle = if (coach.manual) "  ${coach.pose.turn.angleText()}" else ""
                    Label("$state$angle   ·   ${coach.gap.cm()} gap", 21, Muted)
                }
                RouteMinimum(coach)
                if (!tilting && pillowTip != null) {
                    Label(pillowTip, 19, Mint)
                } else if (coach.delivered && !tilting) {
                    Label("Try another layout or view the report", 18, Mint)
                } else if (!tilting && coach.view.openCorner > .025) {
                    Label(if (coach.cornerContact) "Corner contact" else "Wall cutaway",
                        19, if (coach.cornerContact) Coral else Muted)
                }
            }
            LivePlan(coach, Modifier.size(126.dp, 120.dp))
        }
        if (!coach.manual) {
            Box(Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(4.dp)).background(Soft)) {
                Box(Modifier.fillMaxWidth(coach.progress.toFloat()).fillMaxHeight().background(color))
            }
        }
    }
}

@Composable
private fun RouteButtons(coach: Coach) {
    val upright = coach.suggestUpright
    val next = when {
        coach.playing -> "Pause"
        coach.returning -> "Resume"
        upright -> "Stand on end"
        coach.manual -> "Play route"
        coach.progress == 1.0 -> "Replay"
        coach.progress > 0.0 -> "Resume"
        else -> "Try moving flat"
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (coach.practicing && !coach.delivered) {
            Key("Watch again", Modifier.weight(1f)) { coach.watchAgain() }
            Key("Restart practice", Modifier.weight(1.2f)) { coach.practice() }
        } else if (coach.delivered) {
            if (!coach.manual && coach.route.fits) {
                Key(if (coach.practicing) "Try again" else "Your turn", Modifier.weight(1f), true) {
                    coach.practice()
                }
            }
            Key("Fit Report", Modifier.weight(1f), coach.manual) { coach.report(true) }
            Key("My Home", Modifier.weight(.94f)) { coach.openHome() }
        } else {
            Key(next, Modifier.weight(1.4f), true) { coach.play(upright || coach.spec.upright) }
            if (coach.returning || coach.playing) {
                Key("Start over", Modifier.weight(1f)) { coach.reset() }
            } else Key("Fit Report", Modifier.weight(1f)) { coach.report(true) }
        }
    }
}

@Composable
private fun CompactGuide(coach: Coach) {
    val tint = when {
        coach.blocked -> Coral
        coach.delivered -> Mint
        else -> Ice
    }
    val spec = coach.spec
    val mode = when {
        coach.delivered -> if (coach.practicing) "YOUR MOVE" else "ROUTE COMPLETE"
        coach.practicing -> "GUIDED PRACTICE"
        coach.demonstrating -> if (coach.returning || spec.upright) "PREVIEW  /  ON END" else "PREVIEW  /  FLAT"
        else -> if (spec.upright) "ON END" else "FLAT"
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Label(mode, 18, tint, true)
            Label(coach.actionTitle, 30, bold = true)
            val tip = when {
                coach.releaseToContinue -> "Release and grab the sofa again."
                coach.practicing && !coach.delivered && coach.phase == fitpath.Phase.EXIT -> "Drag right. Regrip at each stop."
                coach.practicing && !coach.delivered -> "Drag up or right, one step at a time."
                coach.delivered -> if (coach.practicing) "You made it." else "Try the same route by hand."
                coach.blocked && coach.suggestUpright -> "Preview the upright move."
                coach.blocked -> "Check the fit report for options."
                else -> "${spec.length.toInt()} cm sofa   ·   ${spec.door.toInt()} cm door"
            }
            Label(tip, 20, Muted)
            RouteMinimum(coach)
        }
        LivePlan(coach, Modifier.size(116.dp, 119.dp))
    }
    Box(Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(4.dp)).background(Soft)) {
        Box(Modifier.fillMaxWidth(coach.progress.toFloat()).fillMaxHeight().background(tint))
    }
    RouteButtons(coach)
}

@Composable
internal fun MeasurePin(coach: Coach, first: Boolean) {
    val survey = coach.survey
    val active = if (first) survey?.a == true else survey?.b == true
    val radius = RoundedCornerShape(50)
    Box(Modifier.size(PIN_SIZE.dp).clip(radius).background(if (active) Mint else Gold)
        .border(5.dp, Ink, radius).clickable { coach.mark(first) }, contentAlignment = Alignment.Center) {
        Label(if (first) "A" else "B", 40, Ink, true)
    }
}

@Composable
private fun SurveyControls(coach: Coach, survey: Survey) {
    Label("Measure the opening", 32, Mint, true)
    Label("Choose a span and tap the two markers to measure it.", 22, Muted)
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        survey.plan.spans.forEachIndexed { index, span ->
            Key(span.label, Modifier.weight(1f), survey.spanIndex == index) { coach.measureSpan(index) }
        }
    }
    val distance = when {
        survey.measured -> survey.span.label + "   " + survey.span.cm.toInt() + " cm"
        survey.a -> "Tap point B"
        survey.b -> "Tap point A"
        else -> "Tap A and B"
    }
    Label(distance, 34, if (survey.measured) Mint else Gold, true)
    Label("Apply the room dimensions to plan the route from the start.", 21, Muted)
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Key("Cancel", Modifier.weight(1f)) { coach.finishSurvey(false) }
        if (survey.measured) {
            Key("Apply plan", Modifier.weight(1.5f), true) { coach.finishSurvey(true) }
        } else {
            Key("Auto-measure", Modifier.weight(1.5f), true) {
                coach.mark(true)
                coach.mark(false)
            }
        }
    }
}
