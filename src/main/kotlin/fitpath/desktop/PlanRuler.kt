package fitpath.desktop

import fitpath.PivotPose
import fitpath.PivotSpec
import fitpath.Place
import fitpath.Point3
import fitpath.measureDistance
import java.awt.Graphics2D
import java.awt.Point
import java.awt.Rectangle
import kotlin.math.*

/** Coordinates are stored in centimeters. Only a confirmed Apply mutates the model. */
internal class PlanRuler {
    var onApply: (Measure, Int) -> Unit = { _, _ -> }
    var lastApplied: Measure? = null
        private set
    var source = SurveySource.CURRENT
        private set
    var field: Measure? = null
        private set
    private var start: Point3? = null
    private var end: Point3? = null
    private var pointer: Point3? = null
    private var menu = false
    private val cursor = Point(-1,-1)
    private data class Control(val box: Rectangle, val click: () -> Unit)
    private val controls = mutableListOf<Control>()
    private val hovered get() = controls.lastOrNull { it.box.contains(cursor) }
    val overControl get() = hovered != null
    private val target get() = (end ?: pointer)?.takeUnless { it == start }
    val distance: Double?
        get() { return measureDistance(start ?: return null, target ?: return null) }

    fun reset() {
        clear()
        source = SurveySource.CURRENT
        cursor.setLocation(-1,-1)
        controls.clear()
    }

    private fun clear() {
        start = null
        end = null
        pointer = null
        lastApplied = null
        field = null
        menu = false
    }

    private fun modelSpans(s: PivotSpec, pose: PivotPose) = buildList {
        val corner = s.place == Place.CORNER
        val mid = if (corner) -s.hall / 2 else 0.0
        val half = min(s.door, if (corner) s.hall else s.cabinWidth) / 2
        val z = if (corner) 315.0 else 10.0
        fun floor(x: Double, y: Double) = Point3(x, 0.0, y)
        add(SurveySpan(Measure.DOOR, floor(mid-half,z), floor(mid+half,z)))
        if (corner) {
            add(SurveySpan(Measure.HALL, floor(-s.hall,142.0), floor(0.0,142.0)))
            add(SurveySpan(Measure.EXIT_HALL, floor(169.0,-s.exitHall), floor(169.0,0.0)))
        } else {
            val w = s.cabinWidth / 2
            for (wall in listOf(0.0,-s.cabinDepth))
                add(SurveySpan(Measure.WIDTH, floor(-w,wall), floor(w,wall)))
            for (wall in listOf(-w,w))
                add(SurveySpan(Measure.CABIN, floor(wall,0.0), floor(wall,-s.cabinDepth)))
        }
        val tilt = Math.toRadians(pose.tilt)
        val reach = (s.length * cos(tilt) + s.height * sin(tilt)) / 2
        val sofa = Transform(V(pose.x, 0.0, pose.z), 90.0 - pose.turn)
        fun leg(along: Double, across: Double): Point3 {
            val q = sofa.world(V(along * reach, 0.0, across * s.depth / 2))
            return floor(q.x, q.z)
        }
        // Mid-lift the projected span represents neither length nor height.
        val along = when (pose.tilt) {
            0.0 -> Measure.LENGTH
            90.0 -> Measure.HEIGHT
            else -> null
        }
        for (side in listOf(-1.0, 1.0)) {
            add(SurveySpan(along, leg(-1.0,side), leg(1.0,side)))
            add(SurveySpan(Measure.DEPTH, leg(side,-1.0), leg(side,1.0)))
        }
    }

    private fun sheet(p: Projection, s: PivotSpec) =
        if (source == SurveySource.CURRENT) null else SurveySheet(source,s.place,p)

    private fun Projection.screen(q: Point3) = project(V(q.x, 0.0, q.z))

    private fun pick(x: Int, y: Int, p: Projection, spans: List<SurveySpan>): Point3? {
        if (x !in 0 until p.w || y !in 0 until p.h) return null
        fun pixels(q: Point3) = p.screen(q).let { hypot(it.x - x, it.y - y) }
        val nearest = spans.flatMap { listOf(it.a,it.b) }.minBy(::pixels)
        if (pixels(nearest) <= 12.0) return nearest

        // Invert the two projected floor basis vectors. This works at any plan bearing.
        val origin = p.project(ZERO)
        val u = p.project(V(1.0, 0.0, 0.0)) - origin
        val v = p.project(V(0.0, 0.0, 1.0)) - origin
        val dx = x - origin.x
        val dy = y - origin.y
        val det = u.x * v.y - u.y * v.x
        return Point3((dx * v.y - dy * v.x) / det, 0.0, (dy * u.x - dx * u.y) / det)
    }

    fun move(x: Int, y: Int, p: Projection, s: PivotSpec, pose: PivotPose) {
        cursor.setLocation(x,y)
        val sample = sheet(p,s)
        pointer = if (overControl || end != null) null
            else pick(x,y,sample?.projection ?: p,sample?.spans ?: modelSpans(s,pose))
    }

    fun click(x: Int, y: Int, p: Projection, s: PivotSpec, pose: PivotPose) {
        cursor.setLocation(x,y)
        val button = hovered
        if (button != null) {
            button.click()
            return
        }
        if (menu) { menu = false; return }
        val sample = sheet(p,s)
        val spans = sample?.spans ?: modelSpans(s,pose)
        val q = pick(x,y,sample?.projection ?: p,spans) ?: return
        val a = start
        if (a == null || end != null) {
            clear()
            start = q
        } else if (a != q) {
            end = q
            field = spans.firstOrNull { it.matches(a,q) }?.field
        }
        pointer = q
    }

    fun draw(g: Graphics2D, p: Projection, s: PivotSpec, pose: PivotPose) {
        controls.clear()
        val sample = sheet(p,s)
        sample?.draw(g)
        val projection = sample?.projection ?: p
        val spans = sample?.spans ?: modelSpans(s,pose)
        drawPoints(g,projection,spans)
        g.floatBox(p.w-280,19,260,42,12)
        SurveySource.entries.forEachIndexed { i, option ->
            val x = p.w-276 + i*84
            val active = source == option
            val over = button(x,23,84,34) {
                if (!active) {
                    clear()
                    source = option
                }
            }
            if (active || over) g.round(x,23,84,34,9,if (active) INK else ICE)
            g.label(option.title,x+42,40,13,if (active) WHITE else MUTED,true,.5)
        }
        if (end != null) drawAssignment(g,p,s)
        else {
            val msg = if (start == null) "Click two dots or any two points to measure"
                      else "Select the second point"
            val width = g.getFontMetrics(uiFont(13)).stringWidth(msg) + 55
            val x = (p.w-width)/2
            g.floatBox(x,p.h-52,width,35,12,INK)
            g.icon(Icon.RULER,x+20,p.h-35,17,WHITE)
            g.label(msg,x+36,p.h-35,13,WHITE)
        }
    }

    private fun button(x:Int, y:Int, w:Int, h:Int, click:()->Unit = {}): Boolean {
        val rect = Rectangle(x,y,w,h)
        controls.add(Control(rect,click))
        return rect.contains(cursor)
    }

    private fun drawPoints(g: Graphics2D, p: Projection, spans: List<SurveySpan>) = with(g) {
        val a = start
        val b = target
        fun dot(q: Point3, selected: Boolean) {
            val pt = p.screen(q)
            val x = pt.x.roundToInt()
            val y = pt.y.roundToInt()
            val color = if (selected && lastApplied != null) GREEN else BLUE
            if (q == pointer) disk(x, y, 14, color, 60)
            val r = if (selected || q == pointer) 8 else 7
            disk(x,y,r+1,WHITE)
            disk(x,y,r-1,color)
            disk(x,y,if (selected) 2 else 3,WHITE)
        }
        for (q in spans.flatMap { listOf(it.a,it.b) }.distinct()) dot(q,false)
        if (a != null && b != null) {
            val from = p.screen(a)
            val to = p.screen(b)
            val ax = from.x.roundToInt()
            val ay = from.y.roundToInt()
            val bx = to.x.roundToInt()
            val by = to.y.roundToInt()
            val color = if (lastApplied == null) BLUE else GREEN
            line(ax,ay,bx,by,WHITE,5f)
            line(ax,ay,bx,by,color,2.5f)
            dot(b,true)
            val text = "${quantity(round(checkNotNull(distance) * 10) / 10)} cm"
            val half = getFontMetrics(uiFont(15)).stringWidth(text) / 2 + 14
            val vertical = abs(by - ay) > abs(bx - ax)
            val mx = (ax + bx) / 2
            val my = (ay + by) / 2
            val matched = spans.firstOrNull { it.matches(a,b) }?.field
            val dx = when {
                !vertical -> 0
                matched == Measure.DEPTH || matched == Measure.HEIGHT || matched == Measure.CABIN -> -half-15
                mx + 2 * half + 20 < p.w -> half + 15
                else -> -half - 15
            }
            val dy = when {
                vertical -> 0
                matched == Measure.DOOR || matched == Measure.LENGTH -> -30
                my < 102 || matched == Measure.HALL || matched == Measure.WIDTH -> 30
                else -> -30
            }
            val x = (mx+dx).coerceIn(half+6, max(half+6,p.w-half-6))
            val y = (my+dy).coerceIn(82, max(82,p.h-100))
            floatBox(x-half,y-16,half*2,32,10,color)
            label(text,x,y,15,WHITE,true,.5)
        }
        if (a != null) dot(a,true)
    }

    private fun drawAssignment(g: Graphics2D, p: Projection, s: PivotSpec) = with(g) {
        val x = p.w/2 - 286
        val y = p.h-44
        val raw = checkNotNull(distance)
        val cm = raw.roundToInt()
        val m = field
        val valid = m != null && raw >= m.range.first-1e-8 && raw <= m.range.last+1e-8
        val current = m?.read(s)
        val same = current == cm
        val applied = lastApplied != null
        val enabled = valid && !same
        val color = if (applied) GREEN else BLUE
        floatBox(x,y-32,572,64,15)
        button(x,y-32,572,64)
        icon(Icon.RULER,x+22,y,20,color)
        label("${quantity(round(raw*10)/10)} cm",x+39,y,16,color)
        val over = button(x+134,y-20,151,40) { menu = !menu }
        round(x+134,y-20,151,40,10,if (over || menu) ICE else PAPER)
        label(m?.friendly() ?: "Choose field",x+146,y,14)
        line(x+260,y-2,x+265,y+3,MUTED,2f)
        line(x+265,y+3,x+270,y-2,MUTED,2f)
        val detail = when {
            m == null -> "Select a target"
            !valid -> "Use ${m.range.first}–${m.range.last} cm"
            applied -> "Route updated"
            same -> "Same size"
            else -> "$current → $cm cm"
        }
        val warning = m != null && !valid
        label(detail,x+350,y,13,if (warning) 0xA23C1B else if (applied) GREEN else MUTED,true,.5)
        val hover = enabled && button(x+414,y-20,107,40) {
            val chosen = checkNotNull(m)
            onApply(chosen,cm)
            lastApplied = chosen
            menu = false
            pointer = null
            // Current-plan coordinates may shift when the app replans.
            if (source == SurveySource.CURRENT) { start = null; end = null; field = null }
        }
        val tint = when { hover -> NAVY; enabled -> BLUE; applied -> MINT; else -> PAPER }
        round(x+414,y-20,107,40,10,tint)
        label(if (applied) "Applied" else if (same && valid) "In use" else "Apply",
            x+467,y,15,if (enabled) WHITE else if (applied) GREEN else MUTED,true,.5)
        if (button(x+527,y-20,40,40) { clear() }) disk(x+547,y,17,PAPER)
        icon(Icon.CLOSE,x+547,y,20,MUTED)
        if (!menu) return@with
        val choices = mutableListOf(Measure.DOOR)
        if (s.place == Place.CORNER) choices.addAll(listOf(Measure.HALL,Measure.EXIT_HALL))
        else choices.addAll(listOf(Measure.WIDTH, Measure.CABIN))
        choices.addAll(listOf(Measure.LENGTH,Measure.DEPTH,Measure.HEIGHT))
        val top = y-38-choices.size*36
        floatBox(x+134,top-5,229,choices.size*36+10,12)
        for ((i,mOption) in choices.withIndex()) {
            val cy = top+i*36+18
            val highlight = button(x+138,cy-18,221,36) {
                field = mOption
                lastApplied = null
                menu = false
            }
            if (highlight || m == mOption) round(x+138,cy-17,221,34,8,ICE)
            label(mOption.friendly(),x+147,cy,14,if (m == mOption) BLUE else INK)
            label("${mOption.range.first}–${mOption.range.last} cm",x+348,cy,12,MUTED,true,1.0)
        }
    }

    private fun Measure.friendly() = when (this) {
        Measure.LENGTH, Measure.DEPTH, Measure.HEIGHT -> "Sofa ${title.lowercase()}"
        else -> title
    }
}
