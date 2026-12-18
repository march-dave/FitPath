package com.marchdave.fitpath

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalContext
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ObjectAudioComponent
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.audio.AudioPlayerController
import com.pico.spatial.core.ecs.audio.DistanceAttenuationMode
import com.pico.spatial.core.ecs.resource.AudioResource
import com.pico.spatial.core.math.Vector3
import fitpath.PivotPose
import fitpath.PivotRoute
import fitpath.Point3
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

private const val TAG = "FitPathAudio"

internal enum class Cue(val clip: Int, val gain: Float, val cooldownMs: Long) {
    SLIDE(R.raw.fit_slide, .22f, 370),
    NEAR(R.raw.fit_near, .35f, 1250),
    BUMP(R.raw.fit_bump, .68f, 550),
    MEASURE(R.raw.fit_measure, .42f, 370),
    DELIVERED(R.raw.fit_delivered, .50f, 1000)
}

internal data class StereoGains(val left: Float, val right: Float)

// Keep important cues audible with the viewer parked at the entrance.
private fun Point3.atDistance(gain: Float) =
    (gain / (1 + .14 * maxOf(0.0, hypot(x, z) - 1.5))).toFloat()

// Equal-power stereo pan in the horizontal stage plane, sampled at cue onset.
// Keep some sound in both ears and soften direction changes close to the origin.
internal fun Point3.stereo(gain: Float): StereoGains {
    val metres = hypot(x, z)
    val pan = .8 * x / maxOf(metres, .5)
    val level = atDistance(gain)
    fun channel(weight: Double) = (level * sqrt(weight)).toFloat().coerceIn(0f, 1f)
    return StereoGains(channel(1 - pan), channel(1 + pan))
}

internal fun Coach.soundSource(cue: Cue): Point3 {
    survey?.span?.let { span ->
        return view.toStage((span.start.x + span.end.x) / 200, span.start.y / 100,
            (span.start.z + span.end.z) / 200)
    }
    val height = if (cue == Cue.SLIDE) .08 else sofaY.toDouble()
    if (inRoom) {
        val offset = WalkView(0.0, 0.0, room.heading.toDouble())
            .toStage(room.leftRight, 0.0, room.frontBack)
        return Point3(room.x + offset.x, height, room.z + offset.z)
    }
    if (scene == Scene.SOFA) {
        return Point3((PREVIEW_X + shiftX).toDouble(), height, (PREVIEW_Z + shiftZ).toDouble())
    }
    val p = pose
    if (cue == Cue.BUMP) {
        val hit = contactPoint(spec, p, cornerContact)
        return view.toStage(hit.x, hit.y, hit.z)
    }
    val angle = Math.toRadians(p.tilt)
    val middle = (spec.length * sin(angle) + spec.height * cos(angle)) / 200
    return view.toStage(p.x / 100, if (cue == Cue.SLIDE) .08 else middle, p.z / 100)
}

// SDK availability can differ between emulator and headset. Keep an already
// loaded SoundPool fallback so a failed cue can play in the same frame.
private inline fun trySpatial(block: () -> Unit): Boolean {
    try {
        block()
        return true
    } catch (e: Exception) {
        Log.w(TAG, "Spatial audio unavailable, using stereo", e)
    } catch (e: LinkageError) {
        Log.w(TAG, "Spatial audio unsupported, using stereo", e)
    }
    return false
}

// One independently positioned source per cue. A slide can fade out at the
// sofa's feet while a simultaneous knock comes from the point of contact.
private class ObjectVoice {
    private val speaker = Entity()
    private var clip: AudioResource? = null
    private var player: AudioPlayerController? = null

    fun prepare(context: Context, stage: Entity, cue: Cue) {
        val uri = "android.resource://${context.packageName}/${cue.clip}".toUri()
        val sample = AudioResource.load("fitpath_${cue.name}", uri, context)
        clip = sample
        check(sample.valid)
        speaker.components.set(ObjectAudioComponent(
            distanceAttenuationMode = DistanceAttenuationMode.FIXED, reverbVolume = .16f))
        check(stage.addChild(speaker))
        player = speaker.prepareAudio(sample)
        check(player?.valid == true)
    }

    fun play(point: Point3, gain: Float) {
        checkNotNull(speaker.components[TransformComponent::class.java])
            .setPosition(Vector3(point.x.toFloat(), point.y.toFloat(), point.z.toFloat()))
        val track = checkNotNull(player)
        check(track.valid && track.setVolume(point.atDistance(gain)) && track.play())
    }

    fun release() {
        trySpatial { player?.close() }
        trySpatial { speaker.destroy() }
        trySpatial { clip?.close() }
    }
}

// Short, tapered slide samples fade naturally when motion stops. Nothing loops
// if the user releases a grip, pauses a route or switches to another room.
private class CuePlayer(context: Context, stage: Entity) {
    private val pool = SoundPool.Builder().setMaxStreams(4).setAudioAttributes(
        AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
    ).build()
    private val ready = ConcurrentHashMap.newKeySet<Int>()
    private val nextTime = LongArray(Cue.entries.size)
    private val samples: Map<Cue, Int>
    private val voices = mutableMapOf<Cue, ObjectVoice>()

    init {
        pool.setOnLoadCompleteListener { _, id, status -> if (status == 0) ready.add(id) }
        samples = Cue.entries.associateWith { pool.load(context, it.clip, 1) }
        val prepared = trySpatial {
            for (cue in Cue.entries) {
                val voice = ObjectVoice()
                voices[cue] = voice
                voice.prepare(context, stage, cue)
            }
        }
        if (prepared) Log.i(TAG, "PICO object audio ready") else releaseVoices()
    }

    fun play(cue: Cue, coach: Coach) {
        val now = SystemClock.elapsedRealtime()
        if (now < nextTime[cue.ordinal]) return
        val point = coach.soundSource(cue)
        val gain = if (coach.demonstrating) cue.gain * .45f else cue.gain
        val voice = voices[cue]
        if (voice == null || !trySpatial { voice.play(point, gain) }) {
            if (voice != null) releaseVoices()
            val sample = samples.getValue(cue)
            if (sample !in ready) return
            val priority = if (cue == Cue.SLIDE) 1 else 2
            val levels = point.stereo(gain)
            if (pool.play(sample, levels.left, levels.right, priority, 0, 1f) == 0) return
        }
        nextTime[cue.ordinal] = now + cue.cooldownMs
    }

    private fun releaseVoices() {
        voices.values.forEach { it.release() }
        voices.clear()
    }

    fun release() {
        releaseVoices()
        pool.setOnLoadCompleteListener(null)
        pool.release()
    }
}

internal data class SoundFrame(
    val route: PivotRoute,
    val pose: PivotPose? = null,
    val gapCm: Double = Double.POSITIVE_INFINITY,
    val contact: Boolean = false,
    val measured: Boolean = false,
    val delivered: Boolean = false,
    val returning: Boolean = false,
    val idle: Boolean = false,
    val room: Boolean = false,
    val demonstrating: Boolean = false
)

internal fun Coach.soundFrame(): SoundFrame {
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
        returning = returning, idle = !manual && !playing && progress == 0.0,
        demonstrating = demonstrating)
}

internal fun SoundFrame.changeFrom(old: SoundFrame): Cue? = when {
    measured && !old.measured -> Cue.MEASURE
    idle || route !== old.route || room != old.room || pose == null || old.pose == null -> null
    // The preview plays quiet slides until the solid sofa lands.
    demonstrating -> if (pose != old.pose) Cue.SLIDE else null
    delivered && !old.delivered -> Cue.DELIVERED
    old.demonstrating -> null
    !returning && contact && !old.contact -> Cue.BUMP
    !returning && !contact && old.gapCm > 6 && gapCm <= 6 -> Cue.NEAR
    pose != old.pose && !contact -> Cue.SLIDE
    else -> null
}

@Composable
internal fun FitSounds(coach: Coach, stage: Entity?) {
    if (coach.muted || stage == null) return
    val context = LocalContext.current.applicationContext
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(context, lifecycle, coach, stage) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            val player = CuePlayer(context, stage)
            try {
                var previous = coach.soundFrame()
                snapshotFlow { coach.soundFrame() }.collect { current ->
                    current.changeFrom(previous)?.let { player.play(it, coach) }
                    previous = current
                }
            } finally {
                player.release()
            }
        }
    }
}
