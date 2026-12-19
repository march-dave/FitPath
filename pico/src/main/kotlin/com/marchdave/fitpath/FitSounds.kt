package com.marchdave.fitpath

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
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
import com.pico.spatial.core.ecs.audio.AudioResourceConfig
import com.pico.spatial.core.ecs.audio.DistanceAttenuationMode
import com.pico.spatial.core.ecs.resource.AudioResource
import com.pico.spatial.core.math.Vector3
import fitpath.PivotPose
import fitpath.PivotRoute
import fitpath.Point3
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

private const val TAG = "FitPathAudio"

internal enum class Cue(val clip: Int, val gain: Float, val cooldownMs: Long) {
    SLIDE(R.raw.fit_slide, .56f, 0),
    RUG(R.raw.fit_rug, .38f, 0),
    NEAR(R.raw.fit_near, .19f, 1250),
    BUMP(R.raw.fit_bump, .96f, 400),
    MEASURE(R.raw.fit_measure, .42f, 370),
    DELIVERED(R.raw.fit_delivered, .50f, 1000),
    CUSHION_A(R.raw.fit_cushion_a, .84f, 0),
    CUSHION_B(R.raw.fit_cushion_b, .84f, 0);

    val sliding get() = this == SLIDE || this == RUG
}

internal data class StereoGains(val left: Float, val right: Float)

// Keep important cues audible with the viewer parked at the entrance.
private fun Point3.atDistance(gain: Float) =
    (gain / (1 + .14 * maxOf(0.0, hypot(x, z) - 1.5))).toFloat()

// Equal-power stereo pan in the horizontal stage plane.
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
    val height = if (cue.sliding) .08 else sofaY.toDouble()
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
    return view.toStage(p.x / 100, if (cue.sliding) .08 else middle, p.z / 100)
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

// Leave time for the spatial mixer to apply a level between movement updates.
// A new drag, a fade and a drag that interrupts a fade all need an immediate level.
internal class SlideVolume {
    private var nextMs = 0L

    fun shouldWrite(now: Long, start: Boolean = false, fading: Boolean = false): Boolean {
        if (!start && !fading && now < nextMs) return false
        nextMs = if (fading) 0L else now + 100
        return true
    }
}

// One independently positioned source per cue, so the clearance chime
// doesn't interrupt the friction at the feet.
private class ObjectVoice {
    private val speaker = Entity()
    private var clip: AudioResource? = null
    private var player: AudioPlayerController? = null
    private var lastRate = 1f
    private val volume = SlideVolume()

    fun prepare(context: Context, stage: Entity, cue: Cue) {
        val uri = "android.resource://${context.packageName}/${cue.clip}".toUri()
        // After stop(), the next play() drops setLoop() and follows the resource
        // config. Without it, friction ends with the clip from the second slide on.
        val sample = AudioResource.load("fitpath_${cue.name}", uri, context,
            AudioResourceConfig(mixerGroupID = "", loopEnable = cue.sliding))
        clip = sample
        check(sample.valid)
        speaker.components.set(ObjectAudioComponent(
            distanceAttenuationMode = DistanceAttenuationMode.FIXED, reverbVolume = .16f))
        check(stage.addChild(speaker))
        player = speaker.prepareAudio(sample)
        check(player?.valid == true)
    }

    fun play(point: Point3, gain: Float, rate: Float, loop: Boolean, start: Boolean, fading: Boolean) {
        checkNotNull(speaker.components[TransformComponent::class.java])
            .setPosition(Vector3(point.x.toFloat(), point.y.toFloat(), point.z.toFloat()))
        val track = checkNotNull(player)
        check(track.valid)
        if (loop && start) check(track.setLoop(true))
        // Ignore tiny rate fluctuations between consecutive pointer events.
        if (abs(rate - lastRate) > .025f) {
            check(track.setPlaybackSpeed(rate))
            lastRate = rate
        }
        if (!loop || volume.shouldWrite(SystemClock.elapsedRealtime(), start, fading)) {
            check(track.setVolume(point.atDistance(gain)))
        }
        if (start) check(track.play())
    }

    fun stop() = trySpatial { check(player?.stop() == true) }

    fun release() {
        trySpatial { player?.close() }
        trySpatial { speaker.destroy() }
        trySpatial { clip?.close() }
    }
}

// Track speed in cm/s. Smooth uneven pointer delivery so that a missed frame
// doesn't produce a sudden change of pitch.
internal class SlideMotion {
    private var previousMs: Long? = null
    private var speed = 0.0
    val intensity get() = sqrt((speed / 150).coerceIn(0.0, 1.0)).toFloat()
    val rate get() = .78f + .42f * intensity
    val gain get() = .36f + .64f * intensity

    // Bridge brief pauses at turns, but never extend the sound for jitter.
    fun remainingMs(now: Long) = previousMs?.let { (it + 75 - now).coerceAtLeast(0) } ?: 0L

    fun move(cm: Double, now: Long) {
        val dt = previousMs?.let { (now - it).coerceIn(8, 100) } ?: 32L
        val target = (cm * 1000 / dt).coerceIn(0.0, 180.0)
        speed += (target - speed) * dt / (45 + dt)
        previousMs = now
    }
}

// Two independent voices let both pillows land on the same frame without
// interrupting one another or the sofa. Never replay a drop after unmuting.
internal class CushionSounds {
    var output: ((Cue, Point3, Float) -> Unit)? = null
    private var next = Cue.CUSHION_A

    fun land(point: Point3, speed: Double = 2.5) {
        val emit = output ?: return
        if (!speed.isFinite() || speed < .2) return
        val level = sqrt((speed / 3.5).coerceAtMost(1.0)).toFloat()
        emit(next, point, level)
        next = if (next == Cue.CUSHION_A) Cue.CUSHION_B else Cue.CUSHION_A
    }
}

private class CuePlayer(context: Context, stage: Entity) {
    private val pool = SoundPool.Builder().setMaxStreams(6).setAudioAttributes(
        AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
    ).build()
    private val ready = ConcurrentHashMap.newKeySet<Int>()
    private val cues = SoundCues()
    private val samples: Map<Cue, Int>
    private val voices = mutableMapOf<Cue, ObjectVoice>()
    private var slide: Cue? = null
    private var slideStream = 0
    private var motion = SlideMotion()

    init {
        pool.setOnLoadCompleteListener { _, id, status -> if (status == 0) ready.add(id) }
        samples = Cue.entries.associateWith { pool.load(context, it.clip, 1) }
        for (cue in Cue.entries) {
            val prepared = trySpatial {
                val voice = ObjectVoice()
                voices[cue] = voice
                voice.prepare(context, stage, cue)
            }
            if (!prepared) {
                // Keep existing voices if the mixer runs out of object slots.
                voices.remove(cue)?.release()
                break
            }
        }
        if (voices.size == Cue.entries.size) Log.i(TAG, "PICO object audio ready")
    }

    fun play(cue: Cue, coach: Coach, level: Float = 1f, rate: Float = 1f, fading: Boolean = false,
             point: Point3 = coach.soundSource(cue)) {
        val gain = cue.gain * level * (if (coach.demonstrating) .45f else 1f)
        val voice = voices[cue]
        if (voice == null || !trySpatial { voice.play(point, gain, rate, cue.sliding, slide != cue, fading) }) {
            voices.remove(cue)?.release()
            val sample = samples.getValue(cue)
            if (sample !in ready) return
            val levels = point.stereo(gain)
            if (!cue.sliding) {
                pool.play(sample, levels.left, levels.right, 2, 0, rate)
            } else if (slideStream == 0) {
                slideStream = pool.play(sample, levels.left, levels.right, 1, -1, rate)
                if (slideStream == 0) return
            } else {
                pool.setVolume(slideStream, levels.left, levels.right)
                pool.setRate(slideStream, rate)
            }
        }
        if (cue.sliding) slide = cue
    }

    private fun stopSlide() {
        slide?.let { cue ->
            if (voices[cue]?.stop() == false) voices.remove(cue)?.release()
        }
        if (slideStream != 0) pool.stop(slideStream)
        slideStream = 0
        slide = null
        motion = SlideMotion()
    }

    suspend fun update(coach: Coach, old: SoundFrame, current: SoundFrame) {
        val now = SystemClock.elapsedRealtime()
        val travel = current.travelFrom(old)
        val cue = cues.next(old, current, now, travel)
        val impact = motion.intensity
        // A proximity chime can sound over the ongoing friction.
        if (cue?.sliding == true || (cue == Cue.NEAR && travel > MIN_TRAVEL_CM)) {
            val surface = current.surface
            if (slide != null && slide != surface) stopSlide()
            motion.move(travel, now)
            play(surface, coach, motion.gain, motion.rate)
        } else if (cue != null || current.idle || current.pose == null ||
            old.route !== current.route || old.room != current.room || motion.remainingMs(now) == 0L) {
            stopSlide()
        }
        if (cue != null && !cue.sliding) {
            if (cue == Cue.BUMP) play(cue, coach, .78f + .22f * impact, .94f + .10f * impact)
            else play(cue, coach)
        }

        // collectLatest cancels this tail when the next movement arrives.
        // No further events are needed to silence a held or released sofa.
        val active = slide ?: return
        delay(motion.remainingMs(now))
        for (step in 3 downTo 1) {
            play(active, coach, motion.gain * step * .2f, motion.rate, fading = true)
            delay(16)
        }
        stopSlide()
    }

    private fun releaseVoices() {
        voices.values.forEach { it.release() }
        voices.clear()
    }

    fun release() {
        stopSlide()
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
    val demonstrating: Boolean = false,
    val surface: Cue = Cue.SLIDE
) {
    fun travelFrom(old: SoundFrame): Double {
        val a = old.pose ?: return 0.0
        val b = pose ?: return 0.0
        // Approximate the arc of a loaded foot 55 cm from the pivot. Tilting
        // alone doesn't drag the sofa, and crossing 360 degrees is continuous.
        val yaw = Math.IEEEremainder(b.turn - a.turn, 360.0)
        return hypot(b.x - a.x, b.z - a.z) + 55 * abs(Math.toRadians(yaw))
    }
}

internal fun Coach.soundFrame(): SoundFrame {
    survey?.let { return SoundFrame(route, measured = it.measured) }
    if (inRoom) {
        if (room.editing) return SoundFrame(route, room = true)
        val gapCm = room.gap(spec) * 100
        val position = PivotPose(room.leftRight * 100, room.frontBack * 100, room.yaw)
        return SoundFrame(route, position, gapCm, contact = gapCm < .5, room = true)
    }
    if (scene == Scene.SOFA) {
        return SoundFrame(route, PivotPose(shiftX * 100.0, shiftZ * 100.0, yaw.toDouble()), surface = Cue.RUG)
    }
    val gapCm = gap
    // A very tight but successful guided route must never play a collision.
    val stopped = if (manual) gapCm < .1 else progress == 1.0 && !route.fits
    return SoundFrame(route, pose, gapCm, contact = stopped, delivered = delivered,
        returning = returning, idle = !manual && !playing && progress == 0.0,
        demonstrating = demonstrating)
}

private const val MIN_TRAVEL_CM = .01
// One step of an emulator mouse can move the sofa about 1.5 cm in depth.
private const val IMPACT_RESET_CM = 3.0

// A contact can last for many frames while the sofa travels along a wall.
// Keep the latch across releases and slide fades, including short gaps from hand tremor.
internal class SoundCues {
    private val nextTime = LongArray(Cue.entries.size)
    private var impactArmed = true

    fun next(old: SoundFrame, current: SoundFrame, now: Long, travel: Double = current.travelFrom(old)): Cue? {
        if (current.idle || current.route !== old.route || current.room != old.room ||
            current.pose == null || old.pose == null) {
            impactArmed = !current.contact
            nextTime[Cue.BUMP.ordinal] = 0L
        } else if (!current.contact && current.gapCm >= IMPACT_RESET_CM) {
            impactArmed = true
        } else if (old.contact) {
            impactArmed = false
        }

        val cue = current.changeFrom(old, travel) ?: return null
        val allowed = now >= nextTime[cue.ordinal] && (cue != Cue.BUMP || impactArmed)
        if (cue == Cue.BUMP) impactArmed = false
        if (!allowed) {
            // A suppressed impact or proximity chime must not cut off an active slide.
            return if ((cue == Cue.BUMP || cue == Cue.NEAR) && travel > MIN_TRAVEL_CM) current.surface else null
        }
        nextTime[cue.ordinal] = now + cue.cooldownMs
        return cue
    }
}

internal fun SoundFrame.changeFrom(old: SoundFrame, travel: Double = travelFrom(old)): Cue? = when {
    measured && !old.measured -> Cue.MEASURE
    idle || route !== old.route || room != old.room || pose == null || old.pose == null -> null
    // The preview plays quiet slides until the solid sofa lands.
    demonstrating -> if (travel > MIN_TRAVEL_CM) surface else null
    delivered && !old.delivered -> Cue.DELIVERED
    old.demonstrating -> null
    !returning && contact && !old.contact -> Cue.BUMP
    !returning && !contact && old.gapCm > 6 && gapCm <= 6 -> Cue.NEAR
    travel > MIN_TRAVEL_CM -> surface
    else -> null
}

@Composable
internal fun rememberFitSounds(coach: Coach, stage: Entity?): CushionSounds {
    val cushions = remember { CushionSounds() }
    if (coach.muted || stage == null) return cushions
    val context = LocalContext.current.applicationContext
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(context, lifecycle, coach, stage) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            val player = CuePlayer(context, stage)
            try {
                cushions.output = { cue, point, level ->
                    if (!coach.muted) player.play(cue, coach, level, point = point)
                }
                var previous = coach.soundFrame()
                snapshotFlow { coach.soundFrame() }.collectLatest { current ->
                    val old = previous
                    previous = current
                    player.update(coach, old, current)
                }
            } finally {
                cushions.output = null
                player.release()
            }
        }
    }
    return cushions
}
