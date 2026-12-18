package fitpath.desktop

import fitpath.*
import java.awt.*
import java.awt.event.*
import java.awt.image.BufferedImage
import javax.swing.*
import kotlin.math.*

private enum class DragAxis { SIDE, THROUGH }
private val planCamera = Camera(0.0,90.0)
private data class Frame(val state: ViewState,val width:Int,val height:Int)

/** Swing event-dispatch thread owns both the simulation clock and input. */
class Studio : JPanel() {
    val sim = Simulation()
    private val room = Room()
    internal var navigate: (SceneTab) -> Unit = {}
    internal fun leaveDoor() { clock.stop(); refine.stop(); interacting=false }
    internal fun enterDoor() {
        if (guide?.playing == true || yawTarget != null ||
            sim.stage == Stage.MOVING || sim.stage == Stage.RETURNING) animate()
    }
    internal var guide: GuidedRoute? = null
        private set
    internal val canGuide get() = guide != null || sim.stage == Stage.READY ||
        sim.stage == Stage.BLOCKED || sim.stage == Stage.PAUSED
    private var dragLeg: Leg? = null
    internal val awaitingRelease get() = pressed == Control.SOFA && dragLeg != null &&
        guide?.let { !it.done && dragLeg != it.current } == true
    private var dragStartTime = 0.0
    internal var help = false
    internal var cam = Camera()
    internal var hover: Control? = null
    private var pressed: Control? = null
    private var hits: List<Hit> = emptyList()
    private var startPoint = Point()
    private var startOffset = 0.0
    private var startCamera = Camera()
    private var dragAxis: DragAxis? = null
    private var startZ = Simulation.HOME
    private var followDoor = true

    /** Ease toward the doorway's sight line, keeping the selected 3D/Plan mode. */
    internal val viewCamera: Camera
        get() {
            if (!followDoor || cam.tilt>57 || sim.z>=Simulation.HOME || sim.fit.status==FitStatus.BLOCKED) return cam
            val anchor = guide?.takeIf { it.steps.size > 1 }?.steps?.last()?.start?.z ?: Simulation.HOME
            val t = ((anchor-sim.z)/(anchor+60.0)).coerceIn(0.0,1.0)
            val blend = t*t*(3-2*t)
            return cam.copy(bearing=cam.bearing*(1-blend), tilt=cam.tilt+(23-cam.tilt)*blend)
        }
    private var yawTarget: Double? = null
    private var lastFrame: Frame? = null
    private var image: BufferedImage? = null
    private var previousNanos = 0L
    private var interacting = false
    private val refine = Timer(160) { interacting=false; repaint() }.apply { isRepeats = false }
    private val clock = Timer(16) {
        val now = System.nanoTime()
        tick(((now-previousNanos)*1e-9).coerceIn(.0,.085))
        previousNanos = now
    }

    init {
        preferredSize = Dimension(1240,800)
        isFocusable = true
        val pointer = object : MouseAdapter() {
            override fun mouseMoved(e: MouseEvent) { track(e.point) }
            override fun mouseExited(e: MouseEvent) { track(Point(-10,-10)) }
            override fun mousePressed(e: MouseEvent) {
                requestFocusInWindow()
                startPoint = e.point
                startCamera = viewCamera
                startZ = sim.z
                dragAxis = null
                startOffset = sim.offset
                val hit = at(e.point)
                pressed = if (SwingUtilities.isRightMouseButton(e) && hit==Control.SOFA) Control.SCENE else hit
                dragLeg = null
                guide?.let { route ->
                    if (pressed == Control.SOFA || pressed == Control.TIMELINE) {
                        route.pause()
                        dragStartTime = route.time
                        if (!route.done) dragLeg = route.current
                        changed()
                    }
                }
                if (pressed==Control.ROTATE || pressed==Control.OFFSET || pressed==Control.TIMELINE) drag(e)
            }
            override fun mouseDragged(e: MouseEvent) { drag(e) }
            override fun mouseReleased(e: MouseEvent) {
                val c = pressed
                pressed = null
                if (guide != null && c == Control.SOFA) repaint()
                if (c!=null && c==at(e.point) && startPoint.distance(e.point)<9) activate(c)
                track(e.point)
            }
            override fun mouseWheelMoved(e: MouseWheelEvent) {
                if (!help && e.x<width-sidebar(width) && e.y>HEADER) zoom(.93.pow(e.preciseWheelRotation))
            }
        }
        addMouseListener(pointer)
        addMouseMotionListener(pointer)
        addMouseWheelListener(pointer)
        addKeyListener(object : KeyAdapter() {
            override fun keyPressed(e: KeyEvent) {
                if (e.isMetaDown || e.isControlDown || e.isAltDown) return
                if (help) { activate(Control.DISMISS); return }
                guide?.let { route ->
                    when (e.keyCode) {
                        KeyEvent.VK_ESCAPE,KeyEvent.VK_G -> activate(Control.GUIDE)
                        KeyEvent.VK_RIGHT,KeyEvent.VK_LEFT -> {
                            route.pause()
                            route.seek(sim,route.time + if (e.keyCode == KeyEvent.VK_RIGHT) .08 else -.08)
                            changed()
                        }
                        KeyEvent.VK_SPACE,KeyEvent.VK_ENTER -> activate(Control.AUTO)
                        KeyEvent.VK_R -> activate(Control.RESET)
                        KeyEvent.VK_V -> activate(if (cam.tilt>57) Control.PERSPECTIVE else Control.TOP)
                        KeyEvent.VK_H,KeyEvent.VK_SLASH -> activate(Control.HELP)
                    }
                    return
                }
                when (e.keyCode) {
                    KeyEvent.VK_ESCAPE -> if (sim.stage!=Stage.READY) {
                        sim.returnHome()
                        animate()
                    }
                    KeyEvent.VK_G -> activate(Control.GUIDE)
                    KeyEvent.VK_W -> push(sim.z-10)
                    KeyEvent.VK_S -> push(sim.z+10)
                    KeyEvent.VK_SPACE,KeyEvent.VK_ENTER -> activate(Control.AUTO)
                    KeyEvent.VK_1 -> activate(Control.ZERO)
                    KeyEvent.VK_2 -> activate(Control.TIGHT)
                    KeyEvent.VK_3 -> activate(Control.NINETY)
                    KeyEvent.VK_R -> activate(Control.RESET)
                    KeyEvent.VK_V -> activate(if (cam.tilt>57) Control.PERSPECTIVE else Control.TOP)
                    KeyEvent.VK_H, KeyEvent.VK_SLASH -> activate(Control.HELP)
                    KeyEvent.VK_LEFT -> pose(sim.yaw,sim.offset-1)
                    KeyEvent.VK_RIGHT -> pose(sim.yaw,sim.offset+1)
                    KeyEvent.VK_UP -> pose(round(sim.yaw)+1,sim.offset)
                    KeyEvent.VK_DOWN -> pose(round(sim.yaw)-1,sim.offset)
                }
            }
        })
    }

    override fun removeNotify() {
        clock.stop()
        refine.stop()
        super.removeNotify()
    }

    private fun at(p:Point) = hits.lastOrNull { it.shape.contains(p) }?.action
    private fun track(p:Point) {
        val c = at(p)
        if (c==hover) return
        hover=c
        cursor = Cursor.getPredefinedCursor(when (c) {
            Control.SCENE -> Cursor.MOVE_CURSOR
            Control.SOFA -> Cursor.MOVE_CURSOR
            Control.TIMELINE,Control.OFFSET,Control.ROTATE -> Cursor.E_RESIZE_CURSOR
            null -> Cursor.DEFAULT_CURSOR
            else -> Cursor.HAND_CURSOR
        })
        repaint()
    }

    private fun drag(e:MouseEvent) {
        val dx = e.x-startPoint.x
        val dy = e.y-startPoint.y
        val sw = sidebar(width)
        val vw = width-sw
        val ratio = ((e.x-vw-34.0)/(sw-68.0)).coerceIn(0.0,1.0)
        when (pressed) {
            Control.TIMELINE -> guide?.let { route ->
                route.pause()
                route.seek(sim,ratio*route.duration)
                changed()
            }
            Control.ROTATE -> pose(round(90*ratio),sim.offset)
            Control.OFFSET -> pose(sim.yaw,round((2*ratio-1)*Simulation.MAX_OFFSET))
            Control.SOFA -> {
                guide?.let { route ->
                    val leg = dragLeg ?: return
                    // Capture the current leg at press. A single movement can never
                    // spill into the next instruction or turn through the jamb.
                    val along = when (leg.move) {
                        Move.BACK -> dy.toDouble()
                        Move.CENTER -> dx * sign(leg.end.x-leg.start.x)
                        Move.TURN -> dx.toDouble()
                        Move.PUSH -> -dy.toDouble()
                    }
                    val pixels = when (leg.move) {
                        Move.BACK -> max(32.0,leg.distance * .85)
                        Move.CENTER -> max(32.0,leg.distance * 1.5)
                        Move.TURN -> max(46.0,leg.distance * 1.45)
                        Move.PUSH -> min((height-HEADER)*.28, max(32.0,leg.distance*.70))
                    }
                    val t = (leg.fraction(dragStartTime)+along/pixels).coerceIn(0.0,1.0)
                    route.seek(sim, if (t >= .985) leg.finish else leg.begin+t*leg.duration)
                    changed()
                    return
                }
                // Lock to one axis per gesture. A slight sideways drift must not
                // consume the 5 cm clearance while pushing through the doorway.
                if (dragAxis == null) {
                    if (max(abs(dx),abs(dy)) < 4) return
                    dragAxis = if (startZ != Simulation.HOME || abs(dy)>=abs(dx)*.7)
                        DragAxis.THROUGH else DragAxis.SIDE
                }
                val projection = Projection(vw,height-HEADER,startCamera)
                if (dragAxis == DragAxis.THROUGH) {
                    // Freeze the mapping at mouse-down so camera alignment cannot
                    // accumulate drift across successive drag events.
                    fun screenY(z: Double) = projection.project(V(startOffset,35.0,z)).y
                    val travel = Simulation.HOME - Simulation.BEYOND
                    val pixels = (screenY(Simulation.HOME)-screenY(Simulation.BEYOND))
                        .coerceIn(projection.h*.23,projection.h*.49)
                    push(startZ + dy*travel/pixels)
                } else {
                    val a = projection.project(V(startOffset,35.0,startZ))
                    val b = projection.project(V(startOffset+1,35.0,startZ))
                    pose(sim.yaw,round(startOffset+dx/max(0.2,b.x-a.x)))
                }
            }
            Control.SCENE -> {
                followDoor = sim.z==Simulation.HOME
                val tilt = if (startCamera.tilt > 57.0) 90.0 else (startCamera.tilt+dy*.19).coerceIn(13.0,55.0)
                cam = startCamera.copy(bearing=(startCamera.bearing+dx*.2).coerceIn(-46.0,46.0), tilt=tilt)
                changed()
            }
            else -> Unit
        }
    }

    private fun zoom(factor:Double) {
        cam=cam.copy(zoom=(cam.zoom*factor).coerceIn(.8,1.48))
        changed()
    }

    private fun changed() {
        if (isShowing) {
            interacting=true
            refine.restart()
        }
        repaint()
    }

    private fun animate() {
        if (isShowing && !clock.isRunning) {
            previousNanos=System.nanoTime()
            clock.start()
        }
    }

    private fun push(z:Double) {
        yawTarget?.let { pose(it,sim.offset) }
        sim.moveTo(z)
        if (sim.stage==Stage.READY) followDoor=true
        changed()
    }

    private fun pose(yaw:Double,offset:Double) {
        yawTarget=null
        sim.setPose(yaw,offset)
        if (sim.stage==Stage.READY) followDoor=true
        changed()
    }

    private fun preset(target:Double) {
        if (sim.stage!=Stage.READY && target==sim.yaw) {
            sim.returnHome()
        } else {
            yawTarget=target
        }
        animate()
    }

    internal fun activate(c: Control) {
        when (c) {
            Control.HANDS -> navigate(SceneTab.HANDS)
            Control.CORNER -> navigate(SceneTab.CORNER)
            Control.ELEVATOR -> navigate(SceneTab.ELEVATOR)
            Control.GUIDE -> {
                if (guide != null) {
                    guide = null
                } else if (canGuide) {
                    yawTarget?.let { pose(it,sim.offset) }
                    sim.pick(true)
                    sim.pick(false)
                    guide = GuidedRoute.create(sim)
                }
                dragLeg = null
            }
            Control.AUTO -> when {
                guide != null -> {
                    guide?.toggle(sim)
                    animate()
                }
                !sim.measured -> { sim.pick(true); sim.pick(false) }
                sim.stage==Stage.READY || sim.stage==Stage.PAUSED -> {
                    yawTarget?.let { pose(it,sim.offset) }
                    sim.start()
                    animate()
                }
                sim.stage!=Stage.RETURNING -> {
                    sim.returnHome()
                    if (sim.stage==Stage.READY) followDoor=true
                    animate()
                }
                else -> Unit
            }
            Control.LEFT -> sim.pick(true)
            Control.RIGHT -> sim.pick(false)
            Control.HELP -> help=true
            Control.DISMISS -> { help=false; animate() }
            Control.CLEAR -> { sim.clearMeasurement(); followDoor=true }
            Control.RESET -> {
                guide=null
                dragLeg=null
                yawTarget=null
                sim.reset()
                cam=Camera()
                followDoor=true
            }
            Control.PERSPECTIVE -> { cam=Camera(); followDoor=true }
            Control.TOP -> { cam=planCamera; followDoor=true }
            Control.PLUS -> zoom(1.12)
            Control.MINUS -> zoom(1/1.12)
            Control.CENTER -> pose(yawTarget ?: sim.yaw,0.0)
            Control.ZERO -> preset(0.0)
            Control.NINETY -> preset(90.0)
            Control.TIGHT -> preset(87.0)
            else -> Unit
        }
        changed()
    }

    internal fun tick(dt:Double) {
        if (help) { clock.stop(); return }
        guide?.let { route ->
            route.advance(sim,dt)
            if (!route.playing) clock.stop()
            changed()
            return
        }
        yawTarget?.let { target ->
            val delta = target-sim.yaw
            val angle = if(abs(delta)<=dt*175) target else sim.yaw+sign(delta)*dt*175
            sim.setPose(angle,sim.offset)
            if (angle==target) yawTarget=null
        }
        sim.advance(dt)
        if (sim.stage==Stage.READY) followDoor=true
        if (yawTarget==null && sim.stage!=Stage.MOVING && sim.stage!=Stage.RETURNING) clock.stop()
        changed()
    }

    override fun paintComponent(graphics: Graphics) {
        super.paintComponent(graphics)
        val g = graphics.create() as Graphics2D
        val vw = width-sidebar(width)
        val vh = height-HEADER
        if (vw<=0 || vh<=0) { g.dispose(); return }
        g.smooth()
        // Bound work during live gestures. Supersample the settled frame for
        // thin geometry on both standard and Retina displays.
        val budget = if (interacting) 490000.0 else 3500000.0
        val factor = min(if (interacting) 1.0 else 2.0,sqrt(budget/(vw.toDouble()*vh)))
        val frame = Frame(sim.view(viewCamera).copy(target=guide?.target),max(1,(vw*factor).roundToInt()),max(1,(vh*factor).roundToInt()))
        if (frame!=lastFrame) {
            image=room.draw(frame.width,frame.height,frame.state)
            lastFrame=frame
        }
        g.drawImage(image,0,HEADER,vw,vh,null)
        hits=Dashboard(this,g).draw()
        g.dispose()
    }
}

