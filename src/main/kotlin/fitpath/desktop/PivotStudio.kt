package fitpath.desktop

import fitpath.*
import java.awt.*
import java.awt.event.*
import java.awt.image.BufferedImage
import javax.swing.*
import javax.swing.border.EmptyBorder
import kotlin.math.*

internal enum class Measure(val title: String, val range: IntRange) {
    LENGTH("Length",120..240), DEPTH("Depth",60..105), HEIGHT("Height",65..105),
    HALL("Entry hall",90..160), EXIT_HALL("Exit hall",90..160), DOOR("Door width",70..120),
    WIDTH("Cabin width",110..200), CABIN("Cabin depth",110..240);

    fun read(s: PivotSpec) = when(this) {
        LENGTH -> s.length
        DEPTH -> s.depth
        HEIGHT -> s.height
        HALL -> s.hall
        EXIT_HALL -> s.exitHall
        DOOR -> s.door
        WIDTH -> s.cabinWidth
        CABIN -> s.cabinDepth
    }.roundToInt()

    fun update(s: PivotSpec, value: Int): PivotSpec {
        val cm = value.coerceIn(range).toDouble()
        return when(this) {
            LENGTH -> s.copy(length=cm)
            DEPTH -> s.copy(depth=cm)
            HEIGHT -> s.copy(height=cm)
            HALL -> s.copy(hall=cm)
            EXIT_HALL -> s.copy(exitHall=cm)
            DOOR -> s.copy(door=cm)
            WIDTH -> s.copy(cabinWidth=cm)
            CABIN -> s.copy(cabinDepth=cm)
        }
    }
}

internal data class Hotspot(val box: Shape, val cursor: Int = Cursor.HAND_CURSOR,
    val measure: Measure? = null, val scrub: Boolean = false, val move: Boolean = false,
    val click: ()->Unit = {})

internal fun solve(spec: PivotSpec) = when (spec.place) {
    Place.CORNER -> planCorner(spec)
    Place.ELEVATOR -> planElevator(spec)
}

private data class Snapshot(val spec: PivotSpec, val pose: PivotPose, val ghost: PivotPose?,
    val plan: Boolean, val blocked: Boolean, val w: Int, val h: Int)

internal class PivotStudio: JPanel(null) {
    var navigate: (SceneTab) -> Unit = {}
    val room = PivotRoom()
    var spec = PivotSpec()
        private set
    var route = solve(spec)
        private set
    var coach = MoveCoach(route)
        private set
    var canSwitch = !route.fits && solve(spec.copy(upright=!spec.upright)).fits
        private set
    private var returnTime = 0.0
    val corner get() = spec.place == Place.CORNER
    val frame get() = route.sample(progress)
    var progress = 1.0
        private set
    var playing = false
        private set
    var plan = false
    var ghost = true
    val ruler=PlanRuler()
    var measuring=false
        private set
    private var beforeRuler=false
    var help = false
    var original: PivotSpec? = null
        private set
    var hover = Point(-1,-1)
        private set
    private var editing: Measure? = null
    private val input = JTextField()
    private var hits: List<Hotspot> = emptyList()
    private var pressed: Hotspot? = null
    private var down = Point()
    private var previous = 0.0
    private var startValue = 0
    private var motion = false
    private var last = 0L
    private var cached: Snapshot? = null
    private var image: BufferedImage? = null
    private val refine = Timer(160) { motion=false; repaint() }.apply { isRepeats=false }
    private val clock = Timer(16) {
        val now=System.nanoTime()
        tick(((now-last)*1e-9).coerceIn(.0,.10))
        last=now
    }
    private fun durationFor(s: PivotSpec, path: PivotRoute): Double =
        (if (s.place==Place.CORNER) 7.2 else 4.2) + (if (s.upright) 2.1 else 0.0) -
            (if (path.obstacle==Obstacle.DOOR || path.obstacle==Obstacle.CEILING ||
                (path.obstacle==Obstacle.HALL && s.hall<=s.depth)) 2.5 else 0.0)
    val duration get() = returnTime + durationFor(spec,route)

    init {
        ruler.onApply = ::applyMeasurement
        isFocusable=true
        preferredSize=Dimension(1280,820)
        input.isVisible=false
        input.horizontalAlignment=JTextField.CENTER
        input.font=uiFont(16)
        input.foreground=Color(INK)
        input.border=BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(Color(BLUE),2,true),EmptyBorder(1,1,1,1))
        input.addActionListener { finishEdit(true) }
        input.addFocusListener(object: FocusAdapter() {
            override fun focusLost(e: FocusEvent) { finishEdit(true,false) }
        })
        input.addKeyListener(object: KeyAdapter() {
            override fun keyPressed(e: KeyEvent) { if (e.keyCode==KeyEvent.VK_ESCAPE) finishEdit(false) }
        })
        add(input)
        val pointer=object: MouseAdapter() {
            override fun mouseMoved(e: MouseEvent) = track(e.point)
            override fun mouseExited(e: MouseEvent) = track(Point(-1,-1))
            override fun mousePressed(e: MouseEvent) {
                if (!SwingUtilities.isLeftMouseButton(e)) return
                finishEdit(true)
                requestFocusInWindow()
                hover=e.point
                val hit = at(e.point)
                pressed=hit
                down=e.point
                previous=progress
                if (hit==null) return
                if (hit.scrub || hit.move || hit.measure!=null) pause()
                hit.measure?.let { startValue=it.read(spec) }
                if (hit.scrub) mouseDragged(e)
            }
            override fun mouseDragged(e: MouseEvent) {
                val hit = pressed ?: return
                val dx = e.x-down.x
                val dy = e.y-down.y
                when {
                    hit.scrub -> {
                        val box=hit.box.bounds
                        seek((e.x-box.x)/box.width.toDouble())
                    }
                    hit.move -> {
                        // Up or right advances through the calculated path. Lock the
                        // dominant delta to the original press, even while the camera pans.
                        val distance=if (abs(dx)>abs(dy)) dx else -dy
                        seek(previous+distance/(height*.42))
                    }
                    hit.measure!=null && abs(dx)>=3 -> change(hit.measure,startValue+dx/2)
                }
            }
            override fun mouseReleased(e: MouseEvent) {
                val hit=pressed
                pressed=null
                if (hit!=null && down.distance(e.point)<4 && hit.box.contains(e.point)) {
                    if (hit.measure!=null) edit(hit.measure,hit.box.bounds) else hit.click()
                }
                track(e.point)
                repaint()
            }
            override fun mouseWheelMoved(e: MouseWheelEvent) {
                val m=at(e.point)?.measure ?: return
                if (e.wheelRotation!=0) change(m,m.read(spec)-e.wheelRotation)
            }
        }
        addMouseListener(pointer)
        addMouseMotionListener(pointer)
        addMouseWheelListener(pointer)
        addKeyListener(object: KeyAdapter() {
            override fun keyPressed(e: KeyEvent) {
                if (e.isMetaDown || e.isControlDown || e.isAltDown) return
                if (help) { help=false; repaint(); return }
                when(e.keyCode) {
                    KeyEvent.VK_SPACE,KeyEvent.VK_ENTER -> toggle()
                    KeyEvent.VK_LEFT,KeyEvent.VK_DOWN -> { pause(); seek(progress-.015) }
                    KeyEvent.VK_RIGHT,KeyEvent.VK_UP -> { pause(); seek(progress+.015) }
                    KeyEvent.VK_HOME -> { pause(); seek(0.0) }
                    KeyEvent.VK_ESCAPE -> if (measuring) measure(false) else { pause(); seek(0.0) }
                    KeyEvent.VK_M -> measure(!measuring)
                    KeyEvent.VK_END -> { pause(); seek(1.0) }
                    KeyEvent.VK_V -> view(!plan)
                    KeyEvent.VK_G -> ghost=!ghost
                    KeyEvent.VK_H,KeyEvent.VK_SLASH -> {pause(); help=true}
                    KeyEvent.VK_R -> reset()
                    KeyEvent.VK_1 -> navigate(SceneTab.DOOR)
                    KeyEvent.VK_2 -> navigate(SceneTab.CORNER)
                    KeyEvent.VK_3 -> navigate(SceneTab.ELEVATOR)
                    KeyEvent.VK_4 -> navigate(SceneTab.HANDS)
                    KeyEvent.VK_T -> carry(!spec.upright)
                }
                repaint()
            }
        })
    }

    private fun at(p:Point)=hits.lastOrNull { it.box.contains(p) }
    private fun track(p:Point) {
        if (measuring && !help) {
            ruler.move(p.x,p.y-HEADER,projection(),spec,frame.pose)
            repaint()
        }
        val old=at(hover)
        hover=p
        val hit=at(p)
        val pointer=if (measuring && !help && ruler.overControl && hit?.cursor==Cursor.CROSSHAIR_CURSOR)
            Cursor.HAND_CURSOR else hit?.cursor ?: Cursor.DEFAULT_CURSOR
        if (cursor.type!=pointer) cursor=Cursor.getPredefinedCursor(pointer)
        if (old !== hit) repaint()
    }

    private fun projection()=room.projection(width-panelWidth(width),height-HEADER-TRANSPORT,spec,frame.pose,true)

    fun mark(point:Point) {
        if (measuring) {
            ruler.click(point.x,point.y-HEADER,projection(),spec,frame.pose)
            repaint()
        }
    }

    fun measure(on: Boolean) {
        if (measuring==on) return
        pause()
        ruler.reset()
        if (on) beforeRuler=plan
        measuring=on
        plan=on || beforeRuler
        repaint()
    }

    fun view(top: Boolean) {
        measure(false)
        plan=top
        repaint()
    }

    private fun edit(m: Measure, rect: Rectangle) {
        editing=m
        input.bounds=rect
        input.text=m.read(spec).toString()
        input.isVisible=true
        input.requestFocusInWindow()
        input.selectAll()
        repaint()
    }

    private fun finishEdit(save: Boolean, focus: Boolean=true) {
        val m=editing ?: return
        editing=null
        input.isVisible=false
        if (save) input.text.trim().toIntOrNull()?.let { change(m,it) }
        if (focus) requestFocusInWindow()
        repaint()
    }
    val editingMeasure get()=editing

    private fun dirty() {
        if (isShowing) { motion=true; refine.restart() }
        repaint()
    }

    private fun applySpec(next: PivotSpec, autoplay: Boolean=false,
                          surveying: Boolean=false, retrace: Boolean=false) {
        if (!surveying) measure(false)
        pause()
        val old=route
        val from=progress
        spec=next
        val solved=solve(next)
        returnTime=0.0
        val forwardTime=durationFor(next,solved)
        route=if (retrace && solved.fits && from>0.001) {
            // Follow the old, already checked poses in reverse until the sofa
            // reaches the lifting area. Both routes have the same starting pose.
            returnTime=(if(corner) 2.8 else 1.8)*from
            val split=returnTime/(returnTime+forwardTime)
            PivotRoute(null,solved.maxLength,null) { t ->
                if (t<split) PivotFrame(old.sample(from*(1-t/split)).pose,Phase.RETURN)
                else solved.sample((t-split)/(1-split))
            }
        } else solved
        canSwitch=!route.fits && solve(next.copy(upright=!next.upright)).fits
        coach=MoveCoach(route)
        progress=if (autoplay) 0.0 else if (route.fits && corner) closestTurn() else 1.0
        if (autoplay) toggle()
        dirty()
    }

    private fun applyMeasurement(field: Measure, value: Int) {
        if (!measuring || value !in field.range) return
        original=null
        applySpec(field.update(spec,value),surveying=true)
    }

    /** The main recommendation always keeps the user's sofa when a route exists. */
    fun moveSameSofa() {
        if (!canSwitch) return
        view(false)
        applySpec(spec.copy(upright=!spec.upright),autoplay=true,retrace=true)
    }

    fun showRoute() {
        view(false)
        if (playing) pause() else { seek(0.0); toggle() }
    }

    fun closestTurn(): Double {
        if (!route.fits || !corner) return 1.0
        var a=0.0
        var b=1.0
        repeat(28) {
            val t=(a+b)*.5
            if (route.sample(t).pose.turn < 45) a=t else b=t
        }
        return (a+b)*.5
    }

    fun reset() {
        measure(false)
        help=false
        plan=false
        ghost=true
        original=null
        applySpec(PivotSpec(place=spec.place))
    }

    fun place(place: Place) {
        if (place==spec.place) return
        original=null
        applySpec(spec.copy(place=place))
    }

    fun change(field: Measure, value: Int) {
        val next=field.update(spec,value)
        if (next==spec) return
        original=null
        applySpec(next)
    }
    fun carry(upright: Boolean) {
        if (spec.upright==upright) return
        if (measuring) view(false)
        applySpec(spec.copy(upright=upright),true)
    }
    fun alternative() {
        if (measuring) view(false)
        val old=original
        if (old != null) {
            original=null
            applySpec(old,true)
        } else {
            val next=route.recommended ?: return
            original=spec
            applySpec(spec.copy(length=next,upright=false),true)
        }
    }
    fun seek(t:Double) {
        measure(false)
        progress=t.coerceIn(0.0,1.0)
        if (progress>=1.0) pause()
        dirty()
    }
    fun pause() {
        playing=false
        clock.stop()
        repaint()
    }
    fun toggle() {
        measure(false)
        if (playing) { pause(); return }
        if (progress>=1.0) seek(0.0)
        playing=true
        last=System.nanoTime()
        if (isShowing) clock.start()
        dirty()
    }
    fun tick(seconds:Double) {
        if (playing && !help) seek(progress+seconds/duration)
    }
    override fun removeNotify() {
        clock.stop()
        refine.stop()
        super.removeNotify()
    }

    override fun paintComponent(graphics: Graphics) {
        super.paintComponent(graphics)
        val g=graphics.create() as Graphics2D
        g.smooth()
        val vw=width-panelWidth(width)
        val vh=height-HEADER-TRANSPORT
        if (vw<=0 || vh<=0) { g.dispose(); return }
        val pose=frame.pose
        val ahead=if (ghost && !measuring && progress<.985) route.sample(min(1.0,progress+if (frame.phase==Phase.RETURN) .046 else .115)).pose else null
        val target=ahead?.takeIf { hypot(it.x-pose.x,it.z-pose.z)>18 || abs(it.turn-pose.turn)>13 || abs(it.tilt-pose.tilt)>15 }
        val hit=!measuring && !route.fits && progress>=1.0
        val budget=if (motion) 510000.0 else 3200000.0
        val k=min(if(motion) 1.0 else 2.0,sqrt(budget/(vw.toDouble()*vh)))
        val key=Snapshot(spec,pose,target,plan,hit,max(1,(vw*k).roundToInt()),max(1,(vh*k).roundToInt()))
        if (cached!=key) {
            image=room.draw(key.w,key.h,spec,pose,target,plan,hit)
            cached=key
        }
        g.drawImage(image,0,HEADER,vw,vh,null)
        hits=PivotPanel(this,g,vw,vh).draw()
        g.dispose()
    }
}
