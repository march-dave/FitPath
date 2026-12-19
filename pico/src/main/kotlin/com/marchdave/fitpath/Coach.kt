package com.marchdave.fitpath

import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import fitpath.FreeMove
import fitpath.PivotPose
import fitpath.PivotSpec
import fitpath.Place
import fitpath.clearanceCm
import fitpath.planCorner
import fitpath.planElevator
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

internal enum class Dimension { LENGTH, DEPTH, HEIGHT }
internal enum class Lesson { MOVE, ROTATE, DOOR }

internal fun plan(spec: PivotSpec) =
    if (spec.place == Place.CORNER) planCorner(spec) else planElevator(spec)

internal const val RUG_HEIGHT = .008f
internal const val GRIP_THRESHOLD_METRES = .015f

internal enum class DragMode { MOVE, ROTATE, TILT_AND_TURN }

internal class Coach(
    savedHome: HomeDimensions = HomeDimensions(),
    offerTutorial: Boolean = false,
    soundOff: Boolean = false
) {
    var muted by mutableStateOf(soundOff)
    val cushions = Cushions()
    var lesson by mutableStateOf(if (offerTutorial) Lesson.MOVE else null)
        private set
    var tutorialCompleted by mutableStateOf(!offerTutorial)
        private set
    var home by mutableStateOf(savedHome)
        private set
    var draft by mutableStateOf<HomeDimensions?>(null)
        private set
    private var previewPlan by mutableStateOf<RoomPlan?>(null)
    var reportOpen by mutableStateOf(false)
        private set
    var scene by mutableStateOf(Scene.SOFA)
        private set
    var survey by mutableStateOf<Survey?>(null)
        private set
    val visiblePlan get() = previewPlan ?: survey?.plan ?: floorPlan
    val visibleScene get() = visiblePlan.scene
    var floorPlan by mutableStateOf(RoomPlan(scene))
        private set
    private var heldView by mutableStateOf<WalkView?>(null)
    private var dragView by mutableStateOf<DragView?>(null)
    val following get() = heldView == null
    val recentering get() = dragView?.progress != null
    private val viewTarget get() = dragView?.target(pose) ?: pose
    val view get() = previewPlan?.let { WalkView(it.center / 100, it.front / 100 + 3.25, -13.0) }
        ?: survey?.view() ?: heldView ?: followView(floorPlan, viewTarget)

    fun openHome() {
        playing = false
        reportOpen = false
        changeHome(home)
    }

    fun changeHome(next: HomeDimensions) {
        draft = next
        if (next.problem == null) previewPlan = RoomPlan(Scene.HOME, next)
    }

    fun finishHome(apply: Boolean) {
        val next = draft ?: return
        if (apply && next.problem != null) return
        draft = null
        previewPlan = null
        if (apply) {
            home = next
            select(Scene.HOME)
        }
    }

    fun report(show: Boolean) {
        if (show) playing = false
        reportOpen = show
    }

    fun playReport(upright: Boolean) {
        if (returning || spec.upright == upright) reset()
        play(upright)
    }

    fun startTutorial() {
        studio = true
        select(Scene.SOFA)
        lesson = Lesson.MOVE
    }

    private var cushionDrag: Cushion? = null
    val sofaFrame get() = SofaFrame.from(pose, spec)
    val movingCushions get() = scene != Scene.SOFA && !controlsLocked &&
        cushions.items.any { it.moving(pose.tilt) }

    fun tapCushion(item: Cushion?, dragging: Boolean = false) {
        if (controlsLocked || scene == Scene.SOFA) return
        val held = cushions.held
        if (item == null) {
            if (pose.tilt <= 5) held?.release(sofaFrame, replace = true)
        } else if (item.pickable) {
            playing = false
            held?.release(sofaFrame)
            if (held != item) item.pick(view, dragging)
        }
    }

    fun beginDrag(item: Cushion? = null) {
        if (controlsLocked) return
        if (item != null && item.detached) {
            playing = false
            cushionDrag = item
            if (item.pickable && item != cushions.held) tapCushion(item, dragging = true)
            return
        }
        gripping = true
        if (scene == Scene.SOFA) return
        tiltGrip = if (tiltByDrag) TiltGrip() else null
        practiceGrip = null
        pendingX = 0f
        pendingY = 0f
        pendingZ = 0f
        playing = false
        if (following) dragView = DragView(viewTarget)
    }

    fun endDrag() {
        if (cushionDrag != null) {
            releaseCushion()
            return
        }
        if (tiltGrip?.started == true && manual && tiltByDrag && !controlsLocked) {
            move.alignOnRelease()
            manualPose = move.pose
        }
        releaseView()
        if (lesson == Lesson.MOVE && hypot(shiftX, shiftZ) >= .03f) {
            lesson = Lesson.ROTATE
            dragMode = DragMode.ROTATE
        }
    }

    private fun releaseCushion() {
        cushionDrag?.release(sofaFrame)
        cushionDrag = null
    }

    fun cancelDrag() {
        releaseCushion()
        releaseView()
    }

    private fun releaseView() {
        tiltGrip = null
        gripping = false
        val drag = dragView ?: return
        if (drag.progress != null) return
        dragView = if (drag.start.x == pose.x && drag.start.z == pose.z) null
            else drag.copy(progress = 0.0)
    }

    fun advanceView(seconds: Double) {
        val drag = dragView ?: return
        val progress = drag.progress ?: return
        if (!seconds.isFinite() || seconds <= 0.0) return
        val distance = hypot(pose.x - drag.start.x, pose.z - drag.start.z)
        val duration = (distance / 250.0).coerceIn(.35, 1.8)
        val next = progress + seconds / duration
        dragView = if (next >= 1.0) null else drag.copy(progress = next)
    }

    fun finishTutorial(tryDoor: Boolean) {
        lesson = null
        tutorialCompleted = true
        resetRoute()
        if (tryDoor) {
            select(Scene.CORNER)
            play(false)
        }
    }

    fun follow(enabled: Boolean) {
        if (enabled == following) return
        heldView = if (enabled) null else view
        dragView = null
    }
    var dimension by mutableStateOf(Dimension.LENGTH)
    var dragMode by mutableStateOf(DragMode.MOVE)
    val turnByDrag get() = dragMode != DragMode.MOVE
    val tiltByDrag get() = dragMode == DragMode.TILT_AND_TURN
    var spec by mutableStateOf(PivotSpec())
        private set
    var route by mutableStateOf(plan(spec))
        private set
    private val plannedSweep by derivedStateOf { FloorSweep(spec, route) }
    // Free drags can depart from the plan. Never paint a predicted path as their history.
    val showingPlan get() = scene != Scene.SOFA && !controlsLocked && !manual && !returning && !firstTry
    val sweep: FloorSweep? get() = if (showingPlan) plannedSweep else null
    var progress by mutableStateOf(0.0)
        private set
    var playing by mutableStateOf(false)
        private set
    var returning by mutableStateOf(false)
        private set
    var gripping by mutableStateOf(false)
        private set
    var demonstrating by mutableStateOf(false)
        private set
    var practicing by mutableStateOf(false)
        private set
    private var stops = emptyList<Double>()
    private var tiltGrip: TiltGrip? = null
    private var practiceGrip by mutableStateOf<ClosedFloatingPointRange<Double>?>(null)
    private var pendingX = 0f
    private var pendingY = 0f
    private var pendingZ = 0f
    val releaseToContinue get() = practicing && gripping && !delivered &&
        (progress == practiceGrip?.endInclusive || progress == practiceGrip?.start && progress > 0.0)
    val leadPose: PivotPose? get() {
        if (!practicing || delivered || turnByDrag || releaseToContinue) return null
        val limit = practiceGrip?.takeIf { gripping }?.endInclusive ?: stops.firstOrNull { it > progress }
        return route.sample(minOf(progress + .105, limit ?: 1.0)).pose
    }
    var expanded by mutableStateOf(false)
    private var nextOrientation = false
    private var move = FreeMove(spec)
    private var manualPose by mutableStateOf<PivotPose?>(null)
    val manual get() = manualPose != null
    val pose get() = manualPose ?: route.sample(progress).pose
    val gap get() = clearanceCm(spec, pose)
    // Test the inside corner itself, so a touch at the outer wall or jamb
    // does not light up a different obstacle.
    val cornerGap: Double get() {
        val p = pose
        val angle = Math.toRadians(p.turn)
        val tilt = Math.toRadians(p.tilt)
        val reach = spec.length * cos(tilt) + spec.height * sin(tilt)
        val along = abs(p.x * sin(angle) - p.z * cos(angle)) - reach / 2
        val across = abs(p.x * cos(angle) + p.z * sin(angle)) - spec.depth / 2
        return hypot(maxOf(0.0, along), maxOf(0.0, across))
    }
    // Manual moves stop just short of a wall. A guided route with even a
    // fraction of a centimetre to spare must not trigger the contact marker.
    val cornerContact get() = spec.place == Place.CORNER && !returning &&
        if (manual) cornerGap < .1 else progress == 1.0 && route.obstacle == fitpath.Obstacle.CORNER
    val delivered get() = if (manual) move.delivered && !blocked else !returning && progress == 1.0 && route.fits
    val firstTry get() = progress == 0.0 && !playing && !manual && !returning && !practicing && !demonstrating
    val blocked get() = if (manual) gap < .1 else progress == 1.0 && !route.fits && !returning
    val compact get() = scene != Scene.SOFA && !controlsLocked && !expanded &&
        (playing || demonstrating || practicing || (!manual && progress > 0.0))
    val suggestUpright get() = !spec.upright && !playing && !returning && blocked &&
        !route.fits && plan(spec.copy(upright = true)).fits
    val controlsLocked get() = survey != null || draft != null || reportOpen

    var room by mutableStateOf(RoomPlacement())
        private set
    private var useStudio by mutableStateOf(true)
    var studio: Boolean
        get() = useStudio
        set(value) {
            if (value == useStudio) return
            useStudio = value
            if (!value) editArea()
        }
    val inRoom get() = scene == Scene.SOFA && !studio

    fun editArea(size: AreaSize = room.size) {
        room = room.edit(size)
        dragMode = DragMode.MOVE
    }

    fun placeSofa() {
        if (inRoom && room.editing) {
            room = room.confirm(spec)
            dragMode = DragMode.MOVE
        }
    }
    var yaw by mutableStateOf(-15f)
        private set
    var shiftX by mutableStateOf(0f)
        private set
    var shiftZ by mutableStateOf(0f)
        private set
    val floorY get() = if (studio) RUG_HEIGHT else 0f
    val sofaY get() = floorY + spec.height.toFloat() / 200f

    // The four feet in sofa.py are at (±80, ±32) cm before scaling.
    // Reserve 3 cm at the rug edge for the scaled foot radius and trim.
    private fun placeOnFloor(requestedZ: Float) {
        val angle = Math.toRadians(yaw.toDouble())
        val reach = .80 * spec.length / 180 * abs(sin(angle)) +
            .32 * spec.depth / 80 * abs(cos(angle))
        val limit = (1.10 - reach).coerceAtLeast(0.0).toFloat()
        shiftZ = requestedZ.coerceIn(-minOf(.45f, limit), minOf(.30f, limit))
    }

    fun reset() {
        if (inRoom) {
            room = room.center(spec)
            dragMode = DragMode.MOVE
            return
        }
        if (spec.upright) configure(spec.copy(upright = false)) else resetRoute()
    }

    private fun resetRoute() {
        cushionDrag = null
        cushions.reset()
        playing = false
        reportOpen = false
        returning = false
        gripping = false
        tiltGrip = null
        practiceGrip = null
        demonstrating = false
        practicing = false
        expanded = false
        heldView = null
        dragView = null
        dragMode = DragMode.MOVE
        survey = null
        progress = 0.0
        manualPose = null
        move.reset()
        yaw = -15f
        shiftX = 0f
        shiftZ = 0f
    }

    private fun configure(next: PivotSpec, keepView: Boolean = false) {
        val previous = heldView
        spec = next
        route = plan(spec)
        move = FreeMove(spec)
        resetRoute()
        if (inRoom && !room.editing && room.gap(next) < 0.0) editArea()
        if (keepView) heldView = previous
    }

    fun select(next: Scene) {
        if (survey != null && next != Scene.SOFA) {
            survey = Survey(RoomPlan(next, home))
            return
        }
        if (scene != next) editArea()
        scene = next
        floorPlan = RoomPlan(next, home)
        configure(floorPlan.applyTo(spec))
    }

    fun measure() {
        playing = false
        survey = Survey(floorPlan)
    }

    fun measureSpan(index: Int) {
        survey?.let { survey = Survey(it.plan, index) }
    }

    fun mark(first: Boolean) {
        survey = survey?.mark(first)
    }

    fun finishSurvey(apply: Boolean) {
        val result = survey ?: return
        survey = null
        if (apply && result.measured) {
            scene = result.plan.scene
            floorPlan = result.plan
            configure(floorPlan.applyTo(spec))
        }
    }

    fun size(length: Double) = configure(spec.copy(length = length.coerceIn(120.0, 230.0)))

    fun resize(step: Int) {
        when (dimension) {
            Dimension.LENGTH -> size(spec.length + step * 10)
            Dimension.DEPTH -> configure(spec.copy(depth = (spec.depth + step * 5).coerceIn(60.0, 100.0)))
            Dimension.HEIGHT -> configure(spec.copy(height = (spec.height + step * 5).coerceIn(60.0, 110.0)))
        }
    }

    fun play(upright: Boolean) {
        reportOpen = false
        practicing = false
        expanded = false
        if (manual && upright && suggestUpright) {
            // A free drag has no verified way back. Preview the solved carry
            // from the entrance instead of interpolating through walls.
            configure(spec.copy(upright = true))
            demonstrating = true
            playing = true
            return
        }
        if (!manual && !returning && spec.upright != upright && progress > 0.0) {
            demonstrating = upright && plan(spec.copy(upright = true)).fits
            returning = true
            nextOrientation = upright
            playing = true
            return
        }
        if (returning) {
            playing = !playing
            return
        }
        if (manual || spec.upright != upright) configure(spec.copy(upright = upright), keepView = true)
        if (progress >= 1.0) {
            cushions.reset()
            progress = 0.0
        }
        playing = !playing
    }

    /** Rehearse the solved move with drag input alone. The same continuous
     * route drives the preview and the held sofa, including the lift sweep. */
    fun practice() {
        if (scene == Scene.SOFA || controlsLocked || !route.fits || manual || (!delivered && !practicing)) return
        resetRoute()
        stops = route.practiceStops()
        practicing = true
    }

    fun watchAgain() {
        if (!practicing || controlsLocked) return
        resetRoute()
        demonstrating = true
        playing = true
    }

    fun advance(seconds: Double) {
        if (!playing) return
        if (returning) {
            progress = (progress - seconds / 2.5).coerceAtLeast(0.0)
            if (progress == 0.0) {
                val preview = demonstrating
                configure(spec.copy(upright = nextOrientation), keepView = true)
                demonstrating = preview
                playing = true
            }
            return
        }
        val duration = if (spec.place == Place.CORNER) 8.0 else 5.0
        progress = (progress + seconds / duration).coerceIn(0.0, 1.0)
        if (progress >= 1.0) {
            demonstrating = false
            playing = false
        }
    }

    // Continue an assisted pose only if the entire path there is clear.
    private fun takeOver() {
        if (manual) return
        demonstrating = false
        practicing = false
        playing = false
        returning = false
        move.reset()
        if (progress > 0.0) {
            val steps = (progress * 180).toInt() + 1
            for (i in 1..steps) {
                if (move.moveTo(route.sample(progress * i / steps).pose)) break
            }
        }
        manualPose = move.pose
    }

    private fun adjust(change: (PivotPose) -> PivotPose) {
        takeOver()
        move.moveTo(change(move.pose))
        manualPose = move.pose
    }

    fun turn(degrees: Int) = rotate(degrees.toFloat())

    fun rotate(degrees: Float) {
        if (controlsLocked || !degrees.isFinite() || lesson == Lesson.MOVE) return
        if (inRoom) {
            room = room.turn(spec, degrees)
            return
        }
        if (scene == Scene.SOFA) {
            yaw = (yaw - degrees) % 360f
            placeOnFloor(shiftZ)
            if (lesson == Lesson.ROTATE && abs(yaw + 15f) >= 8f) lesson = Lesson.DOOR
        } else adjust { it.copy(turn = it.turn + degrees) }
    }

    fun lift() = adjust { it.copy(tilt = if (it.tilt > 45) 0.0 else 90.0) }

    fun tiltBy(degrees: Int) {
        if (controlsLocked || scene == Scene.SOFA || !tiltByDrag) return
        adjust { it.copy(tilt = (it.tilt + degrees).coerceIn(0.0, 90.0)) }
    }

    // Use the displacement from the grab point until the direction is clear.
    // Slow movements add up, while back-and-forth tremor cancels out.
    private fun practiceStroke(dx: Float, dy: Float, dz: Float): Float {
        fun dominant(x: Float, y: Float, z: Float): Float {
            val push = if (abs(z) > abs(y)) -z else -y
            return if (abs(x) > abs(push)) x else push
        }
        if (!gripping || practiceGrip != null) return dominant(dx, dy, dz)
        pendingX += dx
        pendingY += dy
        pendingZ += dz
        if (hypot(hypot(pendingX, pendingY), pendingZ) < GRIP_THRESHOLD_METRES) return 0f
        return dominant(pendingX, pendingY, pendingZ)
    }

    fun drag(dx: Float, dy: Float, dz: Float) {
        if (controlsLocked || !dx.isFinite() || !dy.isFinite() || !dz.isFinite()) return
        cushionDrag?.let {
            val (x, z) = view.toFloor(dx.toDouble(), dz.toDouble())
            it.move(floorPlan, x, -dy.toDouble(), z)
            return
        }
        if (practicing && !turnByDrag) {
            // Up or forward advances the move. Sideways strokes work around
            // the bend. The dominant axis prevents diagonal double counting.
            val stroke = practiceStroke(dx, dy, dz)
            if (stroke == 0f) return
            // Choose the leg when the first stroke establishes a direction.
            // Reversing mid-grip can undo that move without undoing the
            // previous lift. Release to start the next leg in either direction.
            if (gripping && practiceGrip == null) {
                val low = stops.lastOrNull { it < progress || it == progress && stroke > 0 } ?: 0.0
                val high = stops.firstOrNull { it > progress || it == progress && stroke < 0 } ?: 1.0
                practiceGrip = low..high
            }
            val next = progress + stroke / 1.6
            progress = if (gripping) next.coerceIn(requireNotNull(practiceGrip)) else next.coerceIn(0.0, 1.0)
            return
        }
        if (turnByDrag) {
            if (tiltByDrag && scene != Scene.SOFA) {
                val grip = tiltGrip ?: TiltGrip().also { tiltGrip = it }
                val (right, down) = grip.drag(dx, dy) ?: return
                val turn = right * 120f
                val tilt = -down * 120f
                if (turn != 0f || tilt != 0f) adjust {
                    it.copy(turn = it.turn + turn, tilt = (it.tilt + tilt).coerceIn(0.0, 90.0))
                }
            } else rotate(dx * 120f)
            return
        }
        if (scene == Scene.SOFA) {
            // An emulator mouse has no independent depth axis. Project its
            // vertical movement onto the floor, keeping the legs grounded.
            val depth = if (dz == 0f) 2.5f * dy else dz
            if (inRoom) {
                room = room.move(spec, dx, depth)
                return
            }
            shiftX = (shiftX + dx).coerceIn(-.42f, .42f)
            placeOnFloor(shiftZ + depth)
        } else {
            // In the emulator a vertical mouse pull advances along the corridor.
            // Damp sideways jitter while the sofa is lined up with the door.
            val depth = if (dz == 0f) 2.5 * dy else dz.toDouble()
            val straight = abs(dx) <= .20 * abs(depth) &&
                abs(pose.x - floorPlan.center) < 3 && pose.z > 0
            val (across, along) = when {
                straight -> 0.0 to depth
                dz == 0f && abs(dy) < .2f * abs(dx) -> dx.toDouble() to 0.0
                else -> view.toFloor(dx.toDouble(), depth)
            }
            adjust { it.copy(x = it.x + across * 100, z = it.z + along * 100) }
        }
    }
}
