package fitpath.desktop

import fitpath.*
import java.awt.*
import java.awt.event.*
import java.awt.image.BufferedImage
import javax.swing.JPanel
import javax.swing.SwingUtilities
import javax.swing.Timer
import kotlin.math.*

internal data class HandHit(val box:Rectangle,val run:()->Unit)
internal fun handPanel(w:Int)=(w*.297).roundToInt().coerceIn(334,396)
private data class HandSnapshot(val spec:PivotSpec,val pose:PivotPose,val w:Int,val h:Int,val plan:Boolean)

internal class HandsStudio: JPanel() {
    var navigate:(SceneTab)->Unit={}
    private val room=PivotRoom(freeSpace=true)
    var action=HandMove(PivotSpec())
        private set
    var plan=false
        private set
    var help=false
        private set
    private var camera=HandCamera()
    var status="OFF"
        private set
    val live get()=status=="READY" || status=="STARTING"
    private var sequence=-1L
    var hover=Point(-10,-10)
        private set
    private var last=0L
    private val clock=Timer(30) {
        val now=System.nanoTime()
        tick(min(.1,(now-last)/1e9))
        last=now
    }
    private var hits=emptyList<HandHit>()
    private var down:HandHit?=null
    private var drag:Point?=null
    val dragging get()=drag!=null
    private var rotating=false
    private var cached:HandSnapshot?=null
    private var image:BufferedImage?=null
    private var busy=false
    private val refine=Timer(170) { busy=false; repaint() }.apply { isRepeats=false }
    val viewWidth get()=width-handPanel(width)
    val viewHeight get()=height-HEADER
    fun view()=room.projection(viewWidth,viewHeight,action.spec,action.pose,plan)

    init {
        isFocusable=true
        val mouse=object: MouseAdapter() {
            override fun mouseMoved(e:MouseEvent) {
                val before=at(hover)
                hover=e.point
                val next=at(hover)
                cursor=Cursor.getPredefinedCursor(when {
                    next!=null -> Cursor.HAND_CURSOR
                    inside(e.point) && !action.demo -> Cursor.MOVE_CURSOR
                    else -> Cursor.DEFAULT_CURSOR
                })
                if(before!=next) repaint()
            }
            override fun mouseExited(e:MouseEvent) { hover=Point(-10,-10); repaint() }
            override fun mousePressed(e:MouseEvent) {
                requestFocusInWindow()
                hover=e.point
                down=at(hover)
                if (down==null && inside(e.point) && !action.demo && !help) {
                    drag=e.point
                    rotating=e.isShiftDown || SwingUtilities.isRightMouseButton(e)
                    action.release()
                    repaint()
                }
            }
            override fun mouseDragged(e:MouseEvent) {
                val prev=drag ?: return
                val dx=(e.x-prev.x).toDouble()
                val dy=(e.y-prev.y).toDouble()
                if (rotating) action.move(angle=dx*.55) else action.drag(dx,dy,view())
                drag=e.point
                changed()
            }
            override fun mouseReleased(e:MouseEvent) {
                val target=down
                down=null
                drag=null
                if(target!=null && target.box.contains(e.point) && SwingUtilities.isLeftMouseButton(e)) target.run()
                repaint()
            }
            override fun mouseWheelMoved(e:MouseWheelEvent) {
                if(!inside(e.point) || help) return
                action.move(angle=e.preciseWheelRotation*3)
                changed()
            }
        }
        addMouseListener(mouse)
        addMouseMotionListener(mouse)
        addMouseWheelListener(mouse)
        addKeyListener(object:KeyAdapter() {
            override fun keyPressed(e:KeyEvent) {
                if(e.isMetaDown || e.isAltDown || e.isControlDown) return
                if (help) { help=false; repaint(); return }
                val step=if(e.isShiftDown) 1.0 else 6.0
                when (e.keyCode) {
                    KeyEvent.VK_ESCAPE -> { stopCamera(); action.cancel() }
                    KeyEvent.VK_1 -> navigate(SceneTab.DOOR)
                    KeyEvent.VK_2 -> navigate(SceneTab.CORNER)
                    KeyEvent.VK_3 -> navigate(SceneTab.ELEVATOR)
                    KeyEvent.VK_UP,KeyEvent.VK_W -> action.move(dz=-step)
                    KeyEvent.VK_DOWN,KeyEvent.VK_S -> action.move(dz=step)
                    KeyEvent.VK_LEFT,KeyEvent.VK_A -> action.move(dx=-step)
                    KeyEvent.VK_RIGHT,KeyEvent.VK_D -> action.move(dx=step)
                    KeyEvent.VK_Q -> action.move(angle=-step)
                    KeyEvent.VK_E -> action.move(angle=step)
                    KeyEvent.VK_T -> tilt()
                    KeyEvent.VK_V -> setView(!plan)
                    KeyEvent.VK_R -> reset()
                    KeyEvent.VK_H,KeyEvent.VK_SLASH -> instructions()
                    KeyEvent.VK_SPACE -> demo()
                    else -> return
                }
                changed()
            }
        })
    }
    private fun inside(p:Point)=p.y>=HEADER && p.x in 0 until viewWidth
    private fun at(p:Point)=hits.lastOrNull { it.box.contains(p) }

    fun enter(s:PivotSpec) {
        val flat=s.copy(upright=false)
        if (flat!=action.spec) action=HandMove(flat)
        help=false
        repaint()
    }
    fun leave() {
        stopCamera()
        action.cancel()
        drag=null
        down=null
        clock.stop()
        refine.stop()
        busy=false
    }
    override fun removeNotify() { leave(); super.removeNotify() }
    fun reset() {
        action.reset()
        drag=null
        help=false
        repaint()
    }
    fun instructions() {
        if (!help) { stopCamera(); action.cancel() }
        help=!help
        repaint()
    }
    fun setView(top:Boolean) { plan=top; action.release(); repaint() }
    fun mode(guided:Boolean) {
        if (action.guided!=guided || action.demo) action.reset(guided)
        repaint()
    }
    fun tilt() { action.tilt(); animate() }
    fun demo() {
        if (action.demo) action.cancel() else { stopCamera(); action.simulate() }
        animate()
    }
    private fun stopCamera() {
        camera.stop()
        action.release()
        status="OFF"
        sequence=-1L
        repaint()
    }
    fun toggleCamera() {
        if (live) { stopCamera(); return }
        action.cancel()
        status="STARTING"
        camera.start()
        sequence=-1L
        animate()
    }
    private fun animate() {
        if (isShowing && !clock.isRunning) { last=System.nanoTime(); clock.start() }
        repaint()
    }
    private fun changed() {
        if (isShowing) { busy=true; refine.restart() }
        repaint()
    }
    fun tick(seconds:Double) {
        val before=action.pose
        if (live) {
            val sample=camera.poll()
            status=sample.status
            if (!live) {
                camera.stop()
                action.release()
            } else if (sequence!=sample.sequence && !dragging) {
                sequence=sample.sequence
                action.observe(sample.hands,System.nanoTime()/1_000_000,view())
            }
        }
        action.tick(seconds)
        if (before!=action.pose) changed() else repaint()
        if (!action.demo && !action.tipping && !live) clock.stop()
    }
    override fun paintComponent(graphics:Graphics) {
        val g=graphics.create() as Graphics2D
        try {
            val w=viewWidth
            val h=viewHeight
            if (w<1 || h<1) return
            val k=if (busy) min(1.0,sqrt(510000.0/(w*h))) else min(2.0,sqrt(3100000.0/(w*h)))
            val key=HandSnapshot(action.spec,action.pose,max(1,(w*k).roundToInt()),max(1,(h*k).roundToInt()),plan)
            if (key!=cached) {
                image=room.draw(key.w,key.h,action.spec,action.pose,null,plan,false)
                cached=key
            }
            g.smooth()
            g.drawImage(image,0,HEADER,w,h,null)
            hits=HandsPanel(this,g,view()).draw()
        } finally { g.dispose() }
    }
}
