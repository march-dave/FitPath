package com.marchdave.fitpath

import android.app.Application
import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import com.pico.spatial.core.ecs.CollisionComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.InteractableComponent
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.resource.PhysicsMaterialResource
import com.pico.spatial.core.ecs.resource.ShapeResource
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.foundation.content.SpatialView
import com.pico.spatial.ui.foundation.dsl.DefaultStage
import com.pico.spatial.ui.foundation.dsl.SpatialAppScope
import com.pico.spatial.ui.foundation.dsl.launch
import com.pico.spatial.ui.foundation.gesture.TargetEntity
import com.pico.spatial.ui.foundation.gesture.detectSpatialDragGesture
import com.pico.spatial.ui.foundation.gesture.detectSpatialRotateGesture
import com.pico.spatial.ui.foundation.gesture.detectSpatialTapGesture
import com.pico.spatial.ui.foundation.geometry.RotationAxis3D
import com.pico.spatial.ui.platform.stub.SpatialLaunchActivity
import com.pico.spatial.ui.platform.toMeters
import fitpath.PivotSpec
import fitpath.Point3
import kotlin.math.cos
import kotlin.math.sin

class LaunchActivity : SpatialLaunchActivity()

class FitPathApp : Application() {
    override fun onCreate() {
        super.onCreate()
        launch(::mainApp)
    }
}

private fun mainApp(scope: SpatialAppScope) = with(scope) {
    DefaultStage { PicoTheme { FitPathStage() } }
}

internal fun Entity.place(
    x: Float, y: Float, z: Float, scale: Float = 1f, yaw: Float = 0f,
    pitch: Float = 0f, roll: Float = 0f, sofaSize: PivotSpec? = null, floor: FloorBounds? = null
) {
    requireNotNull(components[TransformComponent::class.java]).apply {
        setScaleVector(when {
            floor != null -> Vector3(floor.width.toFloat(), 1f, floor.depth.toFloat())
            sofaSize != null -> Vector3(sofaSize.length.toFloat() / 180f,
                sofaSize.height.toFloat() / 85f, sofaSize.depth.toFloat() / 80f)
            else -> Vector3(scale, scale, scale)
        })
        setEulerAngles(EulerAngles(pitch = pitch, yaw = yaw, roll = roll))
        setPosition(Vector3(x, y, z))
    }
}

internal const val PREVIEW_X = .78f
internal const val PREVIEW_Z = -3.55f

internal fun Entity.show(visible: Boolean) {
    if (selfEnabled != visible) enabled = visible
}

private class Models {
    val pillows = CushionModels()
    private val homeModels = HomeModels()
    private val guides = GuideModels()
    fun close() = guides.close()
    var elapsed by mutableFloatStateOf(0f)
    lateinit var cue: Entity
    lateinit var pinchLabel: Entity
    var pinchScale = 1f
    var cueScale = 1f
    lateinit var stage: Entity
    private lateinit var studio: Entity
    private lateinit var root: Entity
    private val shadows = SofaShadows()
    private lateinit var sofa: Entity
    private lateinit var floorArea: Entity
    private lateinit var sofaOutline: Entity
    private lateinit var grip: Entity
    private lateinit var corner: Entity
    private lateinit var loft: Entity
    private lateinit var elevator: Entity
    private lateinit var inside: Entity
    private lateinit var loftInside: Entity
    private lateinit var outline: Entity
    private lateinit var contact: Entity
    lateinit var panel: Entity
    lateinit var pinA: Entity
    lateinit var pinB: Entity
    lateinit var plaque: Entity
    var panelScale = 1f
    var pinScale = 1f
    var plaqueScale = 1f
    private var shown: Scene? = null
    fun isDraggable(entity: Entity, marking: Boolean) =
        if (marking) ::floorArea.isInitialized && entity == floorArea
        else ::sofa.isInitialized && entity == sofa

    suspend fun load() {
        stage = Entity()
        studio = Entity.loadSuspend("asset://studio.glb")
        val rug = Entity.loadSuspend("asset://rug.glb")
        rug.place(PREVIEW_X, 0f, PREVIEW_Z)
        val print = Entity.loadSuspend("asset://print_frame.glb")
        print.place(1.02f, 1.79f, -5.44f)
        studio.addChild(rug)
        studio.addChild(print)
        root = Entity()
        shadows.load(root)
        sofa = Entity.loadSuspend("asset://sofa.glb")
        sofa.components.set(CollisionComponent(
            listOf(ShapeResource.createBox(Vector3(1.8f, .85f, .8f))), PhysicsMaterialResource()))
        sofa.components.set(InteractableComponent())
        floorArea = Entity.loadSuspend("asset://floor_area.glb")
        floorArea.components.set(CollisionComponent(
            listOf(ShapeResource.createBox(Vector3(1f, .04f, 1f))), PhysicsMaterialResource()))
        floorArea.components.set(InteractableComponent())
        grip = Entity.loadSuspend("asset://floor_grip.glb")
        sofaOutline = Entity.loadSuspend("asset://sofa_outline.glb")
        corner = Entity.loadSuspend("asset://corner.glb")
        inside = Entity.loadSuspend("asset://corner_inside.glb")
        loft = Entity.loadSuspend("asset://loft.glb")
        loftInside = Entity.loadSuspend("asset://loft_inside.glb")
        outline = Entity.loadSuspend("asset://cutaway.glb")
        contact = Entity.loadSuspend("asset://contact.glb")
        elevator = Entity.loadSuspend("asset://elevator.glb")
        listOf(sofa, floorArea, grip, sofaOutline, corner, inside, loft, loftInside,
            elevator, outline, contact)
            .forEach { root.addChild(it) }
        stage.addChild(studio)
        stage.addChild(root)
        pillows.load(root)
    }

    suspend fun loadHome() {
        guides.load(root, sofa)
        homeModels.load(root)
    }

    private fun pin(entity: Entity, point: Point3) =
        entity.place(point.x.toFloat(), point.y.toFloat(), point.z.toFloat(), pinScale)

    fun display(coach: Coach) {
        val scene = coach.visibleScene
        val preview = scene == Scene.SOFA
        val survey = coach.survey
        val plan = coach.visiblePlan
        val editing = coach.draft != null
        val showSofa = survey == null && !editing
        val flag = coach.pinchLabelPosition()
        pinchLabel.show(flag != null)
        if (flag != null) {
            pinchLabel.place(flag.x.toFloat(), flag.y.toFloat(), flag.z.toFloat(), (-flag.z * pinchScale).toFloat())
        }
        studio.show(preview && coach.studio)
        if (shown != scene) {
            shown = scene
            corner.enabled = scene == Scene.CORNER
            inside.enabled = scene == Scene.CORNER
            loft.enabled = scene == Scene.LOFT
            loftInside.enabled = scene == Scene.LOFT
            elevator.enabled = scene == Scene.ELEVATOR
            outline.enabled = false
            contact.enabled = false
            // Keep the controls on the viewer's side of the narrow door jambs.
            if (preview) {
                panel.place(-.79f, 1.38f, -2.22f, panelScale, yaw = 13f)
            } else {
                panel.place(ROUTE_PANEL_X, 1.59f, ROUTE_PANEL_Z, panelScale * ROUTE_PANEL_SCALE,
                    yaw = ROUTE_PANEL_YAW)
            }
        }
        pinA.show(survey != null)
        pinB.show(survey != null)
        val room = coach.room
        val inRoom = preview && !coach.studio
        val marking = inRoom && room.editing
        if (coach.controlsLocked || marking) guides.hide()
        if (coach.controlsLocked || preview || coach.firstTry) cue.show(false)
        floorArea.show(marking || (inRoom && room.gap(coach.spec) < .005))
        grip.show(marking)
        sofaOutline.show(marking)
        sofa.show(showSofa && !marking)
        if (!showSofa || marking) {
            pillows.display(coach.cushions, null)
            shadows.hide()
        }
        val custom = scene == Scene.HOME
        homeModels.display(if (custom) plan.applyTo(coach.spec) else null,
            if (custom) coach.view.openCorner else 0.0)
        if (preview) {
            plaque.show(false)
            if (!showSofa) return
            if (inRoom) {
                root.place(room.x, 0f, room.z, yaw = room.heading)
                floorArea.place(0f, 0f, 0f, floor = room.area(coach.spec))
                if (marking) {
                    val placement = room.confirm(coach.spec)
                    sofaOutline.place(0f, 0f, 0f, yaw = placement.yaw.toFloat(),
                        floor = FloorBounds(coach.spec.length / 100, coach.spec.depth / 100))
                    return
                }
            } else root.place(PREVIEW_X, 0f, PREVIEW_Z)
            val x = if (inRoom) room.leftRight.toFloat() else coach.shiftX
            val z = if (inRoom) room.frontBack.toFloat() else coach.shiftZ
            val yaw = if (inRoom) room.yaw.toFloat() else coach.yaw
            sofa.place(x, coach.sofaY, z, yaw = yaw, sofaSize = coach.spec)
            val frame = SofaFrame(Point3(x.toDouble(), coach.sofaY.toDouble(), z.toDouble()),
                yaw.toDouble(), 0.0, coach.spec)
            pillows.display(coach.cushions, frame)
            shadows.display(frame, coach.floorY)
            if (!coach.controlsLocked) guides.display(coach, x, coach.sofaY, z, yaw, 0f,
                coach.spec.length, null, 0f)
            return
        }

        // No world scaling or camera pitch. All distances under this root are metres.
        val view = coach.view
        val origin = view.toStage(0.0, 0.0, 0.0)
        root.place(origin.x.toFloat(), 0f, origin.z.toFloat(), yaw = view.yaw.toFloat())
        if (scene == Scene.CORNER || scene == Scene.LOFT) {
            val inner = if (scene == Scene.LOFT) loftInside else inside
            // Expose the outline by sliding the opaque finish under
            // the floor. The physical wall stays in the collision model.
            inner.components[TransformComponent::class.java]?.setPosition(
                Vector3(0f, (-2.61 * view.openCorner).toFloat(), 0f))
            outline.show(view.openCorner > .025)
        }
        val hit = if (!coach.controlsLocked && coach.blocked)
            contactPoint(coach.spec, coach.pose, coach.cornerContact) else null
        contact.show(hit != null && scene != Scene.ELEVATOR && coach.cornerContact)
        if (hit != null && coach.cornerContact) {
            contact.components[TransformComponent::class.java]?.setScaleVector(Vector3(1f, hit.y.toFloat(), 1f))
        }
        val jamb = view.toStage(plan.center / 100, plan.height / 100 + .21, plan.front / 100 + .09)
        plaque.show(scene != Scene.ELEVATOR && plan.ceiling - plan.height >= 34 &&
            (editing || coach.reportOpen || coach.pose.tilt < 12 && coach.leadPose == null) &&
            view.z > plan.front / 100 + 1.08 && survey == null)
        plaque.place(jamb.x.toFloat(), jamb.y.toFloat(), jamb.z.toFloat(),
            plaqueScale, yaw = view.yaw.toFloat())
        if (survey != null) {
            pin(pinA, survey.pinPosition(true, view))
            pin(pinB, survey.pinPosition(false, view))
            return
        }
        if (editing) return
        val p = coach.pose
        val tilt = Math.toRadians(p.tilt)
        val halfHeight = (coach.spec.length * sin(tilt) + coach.spec.height * cos(tilt)) / 200
        val x = p.x.toFloat() / 100
        val z = p.z.toFloat() / 100
        val yaw = 90f - p.turn.toFloat()
        sofa.place(x, halfHeight.toFloat(), z, yaw = yaw, roll = p.tilt.toFloat(), sofaSize = coach.spec)
        val frame = coach.sofaFrame
        pillows.display(coach.cushions, frame)
        shadows.display(frame)
        val reach = coach.spec.length * cos(tilt) + coach.spec.height * sin(tilt)
        if (coach.controlsLocked) return
        guides.display(coach, x, halfHeight.toFloat(), z, yaw, p.tilt.toFloat(), reach, hit, elapsed)
        val top = maxOf(halfHeight * 2, coach.leadPose?.top(coach.spec)?.toDouble() ?: 0.0)
        val anchor = hit ?: Point3(p.x / 100, top, p.z / 100)
        val tag = if (coach.firstTry) null else
            view.cuePosition(anchor, plan.ceiling / 100, coach.turnHint, hit != null)
        cue.show(tag != null)
        if (tag != null) {
            cue.place(tag.x.toFloat(), tag.y.toFloat(), tag.z.toFloat(), (-tag.z * cueScale).toFloat())
        }
    }
}

@Composable
private fun FitPathStage() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("fitpath", Context.MODE_PRIVATE) }
    val coach = remember {
        Coach(HomeDimensions.decode(prefs.getString("home", null)),
            !prefs.getBoolean("tutorialDone", false), prefs.getBoolean("muted", false))
    }
    LaunchedEffect(coach.home, coach.muted, coach.tutorialCompleted) {
        prefs.edit {
            putString("home", coach.home.encode())
            putBoolean("muted", coach.muted)
            putBoolean("tutorialDone", coach.tutorialCompleted)
        }
    }
    val soundStage = remember { mutableStateOf<Entity?>(null) }
    val cushionSounds = rememberFitSounds(coach, soundStage.value)
    val models = remember { Models() }
    DisposableEffect(models) { onDispose { models.close() } }
    val metersPerPixel = 1.dp.toMeters / LocalDensity.current.density
    val panelScale = PANEL_WIDTH_METRES / PANEL_WIDTH.dp.toMeters
    val pinScale = PIN_WIDTH_METRES / PIN_SIZE.dp.toMeters
    val plaqueScale = .90f / PLAQUE_WIDTH.dp.toMeters
    val cueScale = CUE_WIDTH_PER_METRE.toFloat() / CUE_WIDTH.dp.toMeters
    val pinchScale = FLAG_METRES_PER_DEPTH / FLAG_WIDTH.dp.toMeters
    val sofaTarget = remember { TargetEntity.any { models.isDraggable(it, coach.inRoom && coach.room.editing) } }
    val target = remember { TargetEntity.any {
        models.isDraggable(it, coach.inRoom && coach.room.editing) || models.pillows.index(it) >= 0
    } }
    fun cushion(entity: Entity?) = coach.cushions.items.getOrNull(models.pillows.index(entity))
    val animating = coach.playing || coach.recentering || coach.movingCushions
    val pulse = when {
        coach.scene == Scene.SOFA || coach.controlsLocked -> 0
        coach.blocked -> 1
        coach.delivered -> 2
        coach.playing || coach.gripping -> 3
        else -> 0
    }
    LaunchedEffect(pulse) {
        models.elapsed = 0f
        if (pulse == 0) return@LaunchedEffect
        val start = withFrameNanos { it }
        val duration = when (pulse) { 1 -> 3f; 2 -> 1.4f; else -> Float.POSITIVE_INFINITY }
        while (models.elapsed < duration) {
            models.elapsed = (withFrameNanos { it } - start) / 1e9f
        }
    }
    LaunchedEffect(animating) {
        if (!animating) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            val seconds = ((now - last) / 1e9).coerceIn(0.0, .08)
            if (coach.playing) coach.advance(seconds)
            if (coach.recentering) coach.advanceView(seconds)
            if (coach.movingCushions) {
                coach.cushions.advance(coach.floorPlan, coach.sofaFrame, seconds) { point, speed ->
                    cushionSounds.land(coach.view.toStage(point.x, point.y, point.z), speed)
                }
            }
            last = now
        }
    }

    SpatialView(
        modifier = Modifier.pointerInput(models) {
            detectSpatialDragGesture(context, targetedToEntity = target,
                onDragStart = { _, value -> coach.beginDrag(cushion(value.targetEntity)) },
                onDragEnd = { coach.endDrag() },
                onDragCancel = { coach.cancelDrag() }) {
                val d = it.dragAmount
                coach.drag(d.x * metersPerPixel, d.y * metersPerPixel, d.z * metersPerPixel)
            }
        }.pointerInput(models) {
            detectSpatialTapGesture(context, target) { coach.tapCushion(cushion(it.targetEntity)) }
        }.pointerInput(models) {
            detectSpatialRotateGesture(context, sofaTarget, RotationAxis3D.Y) {
                coach.rotate(-it.rotation.degree * it.rotation.axis.y)
            }
        },
        attachments = {
            AttachmentPanel(id = "coach") { ControlPanel(coach) }
            AttachmentPanel(id = "a") { MeasurePin(coach, true) }
            AttachmentPanel(id = "b") { MeasurePin(coach, false) }
            AttachmentPanel(id = "door") { DoorPlaque(coach.visiblePlan) }
            AttachmentPanel(id = "cue") { SofaCue(coach) }
            AttachmentPanel(id = "pinch") { PinchLabel(coach) }
        },
        initial = { content, attachments ->
            models.load()
            models.pinA = requireNotNull(attachments.entity(id = "a"))
            models.pinB = requireNotNull(attachments.entity(id = "b"))
            models.panel = requireNotNull(attachments.entity(id = "coach"))
            models.plaque = requireNotNull(attachments.entity(id = "door"))
            models.cue = requireNotNull(attachments.entity(id = "cue"))
            models.pinchLabel = requireNotNull(attachments.entity(id = "pinch"))
            models.pinchScale = pinchScale
            models.cueScale = cueScale
            models.panelScale = panelScale
            models.plaqueScale = plaqueScale
            models.pinScale = pinScale
            models.display(coach)
            content.addEntity(models.stage)
            content.addEntity(models.pinA)
            content.addEntity(models.pinB)
            content.addEntity(models.panel)
            content.addEntity(models.plaque)
            content.addEntity(models.cue)
            content.addEntity(models.pinchLabel)
            // Publish the stage and its attachments before adding the adjustable
            // room. Loading both sets first left the stage blank on PICO 6.3.1.
            models.loadHome()
            models.display(coach)
            soundStage.value = models.stage
        },
        update = { _, _ -> models.display(coach) }
    )
}
