package com.marchdave.fitpath

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import fitpath.PivotPose
import fitpath.PivotRoute
import java.util.concurrent.ConcurrentHashMap

private enum class Cue(val clip: Int, val gain: Float, val cooldownMs: Long) {
    SLIDE(R.raw.fit_slide, .22f, 270),
    NEAR(R.raw.fit_near, .35f, 1250),
    BUMP(R.raw.fit_bump, .68f, 550),
    MEASURE(R.raw.fit_measure, .42f, 300),
    DELIVERED(R.raw.fit_delivered, .50f, 1000)
}

// Short, tapered slide samples fade naturally when motion stops. Nothing loops
// if the user releases a grip, pauses a route or switches to another room.
private class CuePlayer(context: Context) {
    private val pool = SoundPool.Builder().setMaxStreams(4).setAudioAttributes(
        AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
    ).build()
    private val ready = ConcurrentHashMap.newKeySet<Int>()
    private val nextTime = LongArray(Cue.entries.size)
    private val samples: Map<Cue, Int>

    init {
        pool.setOnLoadCompleteListener { _, id, status -> if (status == 0) ready.add(id) }
        samples = Cue.entries.associateWith { pool.load(context, it.clip, 1) }
    }

    fun play(cue: Cue) {
        val now = SystemClock.elapsedRealtime()
        val sample = samples.getValue(cue)
        if (sample !in ready || now < nextTime[cue.ordinal]) return
        val priority = if (cue == Cue.SLIDE) 1 else 2
        if (pool.play(sample, cue.gain, cue.gain, priority, 0, 1f) != 0) {
            nextTime[cue.ordinal] = now + cue.cooldownMs
        }
    }

    fun release() {
        pool.setOnLoadCompleteListener(null)
        pool.release()
    }
}

private data class SoundFrame(
    val route: PivotRoute,
    val pose: PivotPose? = null,
    val gapCm: Double = Double.POSITIVE_INFINITY,
    val contact: Boolean = false,
    val measured: Boolean = false,
    val delivered: Boolean = false,
    val returning: Boolean = false,
    val idle: Boolean = false,
    val room: Boolean = false
)

private fun Coach.soundFrame(): SoundFrame {
    survey?.let { return SoundFrame(route, measured = it.measured) }
    if (inRoom) {
        if (room.editing) return SoundFrame(route, room = true)
        val gapCm = room.gap(spec) * 100
        val position = PivotPose(room.leftRight * 100, room.frontBack * 100, room.yaw)
        return SoundFrame(route, position, gapCm, contact = gapCm < .5, room = true)
    }
    if (scene == Scene.SOFA) {
        return SoundFrame(route, PivotPose(shiftX * 100.0, shiftZ * 100.0, yaw.toDouble()))
    }
    val gapCm = gap
    // A very tight but successful guided route must never play a collision.
    val stopped = if (manual) gapCm < .1 else progress == 1.0 && !route.fits
    return SoundFrame(route, pose, gapCm, contact = stopped, delivered = delivered,
        returning = returning, idle = !manual && !playing && progress == 0.0)
}

private fun SoundFrame.changeFrom(old: SoundFrame): Cue? = when {
    measured && !old.measured -> Cue.MEASURE
    idle || route !== old.route || room != old.room || pose == null || old.pose == null -> null
    delivered && !old.delivered -> Cue.DELIVERED
    !returning && contact && !old.contact -> Cue.BUMP
    !returning && !contact && old.gapCm > 6 && gapCm <= 6 -> Cue.NEAR
    pose != old.pose && !contact -> Cue.SLIDE
    else -> null
}

@Composable
internal fun FitSounds(coach: Coach) {
    if (coach.muted) return
    val context = LocalContext.current.applicationContext
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(context, lifecycle, coach) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            val player = CuePlayer(context)
            try {
                var previous = coach.soundFrame()
                snapshotFlow { coach.soundFrame() }.collect { current ->
                    current.changeFrom(previous)?.let(player::play)
                    previous = current
                }
            } finally {
                player.release()
            }
        }
    }
}
