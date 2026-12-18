package com.marchdave.fitpath

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import fitpath.FitReport
import fitpath.Obstacle
import fitpath.PivotRoute
import fitpath.Place
import fitpath.fitReport
import java.util.Locale

internal fun Double.cm() = when {
    this == 0.0 -> "0.0 cm"
    this < .01 -> "< 0.01 cm"
    this < 1 -> String.format(Locale.US, "%.2f cm", this)
    else -> String.format(Locale.US, "%.1f cm", this)
}

private val PivotRoute.result: String get() = when (obstacle) {
    Obstacle.DOOR -> "Blocked at door"
    Obstacle.HALL -> "Hall too narrow"
    Obstacle.CORNER -> "Blocked at turn"
    Obstacle.CABIN -> "Cabin too small"
    Obstacle.CEILING -> "Ceiling too low"
    null -> "Fits"
}

@Composable
internal fun HomeEditor(coach: Coach, data: HomeDimensions) {
    var typing by remember { mutableStateOf<HomeField?>(null) }
    val field = typing
    if (field != null) {
        NumberPad(field, data[field]) { value ->
            if (value != null) coach.changeHome(data.with(field, value))
            typing = null
        }
        return
    }
    Label("Doorway and halls", 33, bold = true)
    Label("Tap a value to enter centimetres.", 22, Muted)
    for (item in HomeField.entries) {
        val n = data[item]
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.weight(1f)) { Label(item.label, 23, Muted, true) }
            Key("−", Modifier.width(62.dp)) {
                if (n > item.range.first) coach.changeHome(data.with(item, n - 1))
            }
            Box(Modifier.width(138.dp).height(58.dp).clip(RoundedCornerShape(14.dp))
                .background(Color(0xFF193042)).clickable { typing = item }, contentAlignment = Alignment.Center) {
                Label("$n cm", 25, Mint, true)
            }
            Key("+", Modifier.width(62.dp)) {
                if (n < item.range.last) coach.changeHome(data.with(item, n + 1))
            }
        }
    }
    val error = data.problem
    val flat = remember(data, coach.spec) {
        if (error == null) plan(RoomPlan(Scene.HOME, data).applyTo(coach.spec)) else null
    }
    val gap = flat?.minimumGap
    val hint = when {
        error != null -> error
        gap != null -> "Flat carry   ·   " + gap.cm() + " min gap"
        else -> "Flat carry   ·   " + requireNotNull(flat).result
    }
    Label(hint, 23, if (gap != null && gap >= 2) Mint else Gold, true)
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Key("Cancel", Modifier.weight(1f)) { coach.finishHome(false) }
        Key("Defaults", Modifier.weight(1.1f)) { coach.changeHome(HomeDimensions()) }
        if (error == null) Key("Apply plan", Modifier.weight(1.45f), true) { coach.finishHome(true) }
    }
}

@Composable
private fun NumberPad(field: HomeField, previous: Int, finish: (Int?) -> Unit) {
    var digits by remember(field) { mutableStateOf("") }
    val value = digits.toIntOrNull()
    val valid = value != null && value in field.range
    Row(verticalAlignment = Alignment.CenterVertically) {
        Label(field.label, 31, bold = true)
        Spacer(Modifier.weight(1f))
        Label(if (digits.isEmpty()) "$previous cm" else "$digits cm", 35,
            if (digits.isEmpty()) Muted else if (valid) Mint else Gold, true)
    }
    Label("Enter ${field.range.first}–${field.range.last} cm.", 23, Muted)
    for (row in listOf("123", "456", "789", "C0X")) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            for (digit in row) {
                Key(when (digit) { 'C' -> "Clear"; 'X' -> "Delete"; else -> digit.toString() },
                    Modifier.weight(1f)) {
                    digits = when (digit) {
                        'C' -> ""
                        'X' -> digits.dropLast(1)
                        else -> if (digits.length < 3) (digits + digit).trimStart('0') else digits
                    }
                }
            }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Key("Cancel", Modifier.weight(1f)) { finish(null) }
        if (valid) Key("Set value", Modifier.weight(1.5f), true) { finish(value) }
        else Box(Modifier.weight(1.5f).height(58.dp), contentAlignment = Alignment.Center) {
            Label("Set value", 23, Muted)
        }
    }
}

@Composable
private fun Info(name: String, value: String, accent: Color = Color.White) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Label(name, 22, Muted)
        Spacer(Modifier.weight(1f))
        Label(value, 23, accent, true)
    }
}

@Composable
private fun Carry(name: String, route: PivotRoute) {
    val gap = route.minimumGap
    val text = if (gap == null) route.result else "Fits   ·   " + gap.cm() + " min gap"
    Info(name, text, if (gap != null && gap >= 2) Mint else Gold)
}

private val FitReport.moreRoomOnEnd get() = (upright.minimumGap ?: 0.0) > (flat.minimumGap ?: 0.0)

private fun FitReport.advice(): String = when {
    flat.fits && moreRoomOnEnd -> "On end leaves more room."
    flat.fits -> "Carry flat through the door."
    upright.fits -> "Stand on end before the door."
    flat.obstacle == Obstacle.DOOR -> "Check the clear door opening."
    flat.obstacle == Obstacle.HALL -> "Check the narrowest hall."
    else -> "Try a shorter sofa."
}

@Composable
internal fun ReportPanel(coach: Coach) {
    val spec = coach.spec
    val report = remember(spec) { fitReport(spec) }
    val gap = report.minimumGap
    val tight = gap != null && gap < 2.0
    Label(if (gap == null) "Both routes blocked" else if (tight) "Tight fit" else "Route found",
        35, if (gap == null || tight) Gold else Mint, true)
    Info("Sofa", "${spec.length.toInt()} × ${spec.depth.toInt()} × ${spec.height.toInt()} cm")
    Info("Door opening", "${spec.door.toInt()} × ${spec.doorHeight.toInt()} cm")
    if (spec.place == Place.CORNER) {
        Info("Entry / exit", "${spec.hall.toInt()} / ${spec.exitHall.toInt()} cm")
    } else {
        Info("Cabin", "${spec.cabinWidth.toInt()} × ${spec.cabinDepth.toInt()} cm")
    }
    Info("Ceiling at start", "${spec.ceilingHeight.toInt()} cm")
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Soft)
        .padding(16.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Carry("Flat", report.flat)
        Carry("On end", report.upright)
        report.maxFlatLength?.let { Info("Flat length limit", "≈ " + it.cm()) }
    }
    Label(report.advice(), 25, bold = true)
    Label(if (tight) "Under 2 cm to spare. Recheck measurements."
        else "Recheck the gaps. Touching counts as blocked.", 21, if (tight) Gold else Muted)
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Key("Back", Modifier.weight(1f)) { coach.report(false) }
        Key("My Home", Modifier.weight(1.3f)) { coach.openHome() }
        if (report.flat.fits) {
            Key("Play flat", Modifier.weight(1.25f), !report.moreRoomOnEnd) { coach.playReport(false) }
        }
        if (report.upright.fits) {
            Key(if (report.flat.fits) "On end" else "Stand on end",
                Modifier.weight(if (report.flat.fits) 1.15f else 1.75f), report.moreRoomOnEnd) {
                coach.playReport(true)
            }
        }
    }
}
