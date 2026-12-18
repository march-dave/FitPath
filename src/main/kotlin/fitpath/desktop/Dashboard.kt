package fitpath.desktop

import fitpath.*
import java.awt.*
import java.awt.geom.*
import java.util.Locale
import kotlin.math.*

internal const val HEADER = 68
internal fun sidebar(width:Int) = (width*.28).roundToInt().coerceIn(328,380)
internal fun quantity(x:Double):String {
    if (abs(x)<1e-9) return "0"
    if (abs(x)<.01) return if (x<0) "−<0.01" else "<0.01"
    return String.format(Locale.ROOT,"%.2f",x).trimEnd('0').trimEnd('.').replace('-','−')
}

internal fun Simulation.marker(projection:Projection,isLeft:Boolean): V {
    val p = if (isLeft) left else right
    return projection.project(V(p.x,p.y + markerLift(z),p.z))
}

/** All coordinates are in logical window pixels, independent of Retina scale. */
internal class Dashboard(private val app: Studio, private val g: Graphics2D) {
    private val sim = app.sim
    private val fit = sim.fit
    private val route = app.guide
    private val accent = if (route?.target != null) BLUE else if (sim.measured) fit.status.accent() else GREEN
    private val w = app.width
    private val h = app.height
    private val view = w-sidebar(w)
    private val x = view+26
    private val end = w-26
    private val span = end-x
    private val hits = arrayListOf<Hit>()
    private fun hit(c:Control,x:Int,y:Int,width:Int,height:Int):Boolean {
        hits += Hit(c,Rectangle(x,y,width,height))
        return app.hover==c
    }
    private fun tag(c:Control,text:String,x:Int,y:Int,width:Int,on:Boolean=false) {
        val over = hit(c,x,y-17,width,34)
        g.round(x,y-17,width,34,9,if(on) MINT else if(over) LINE else PAPER)
        g.label(text,x+width/2,y,13,if(on) GREEN else MUTED,true,.5)
    }

    fun draw(): List<Hit> {
        header()
        scene()
        if (route == null) controls() else guidePanel(route)
        if (app.help) dialog()
        return hits
    }

    private fun header() = with(g) {
        round(0,0,w,HEADER,0,WHITE)
        brand(23,16,36)
        label("FitPath",70,33,25)
        tabs(w,SceneTab.DOOR) { tab, box ->
            if (tab != SceneTab.DOOR) hits += Hit(Control.valueOf(tab.name),box)
        }
        fun top(c:Control,ico:Icon,txt:String,x:Int) {
            if (hit(c,x,15,99,38)) round(x,15,99,38,10,PAPER)
            icon(ico,x+18,34,18,MUTED)
            label(txt,x+34,34,14,INK)
        }
        top(Control.HELP,Icon.HELP,"Controls",w-213)
        top(Control.RESET,Icon.UNDO,"Reset",w-112)
        line(0,HEADER-1,w,HEADER-1,LINE)
    }

    private fun scene() = with(g) {
        val old = clip
        clipRect(0,HEADER,view,h-HEADER)
        val camera = app.viewCamera
        val top = camera.tilt>57
        val p = Projection(view,h-HEADER,camera)
        hit(Control.SCENE,0,HEADER,view,h-HEADER)
        // The pick region is the projected footprint and the upholstered back.
        // Keep the sofa grabbable after a partial move or a completed pass.
        fun registerSofa(transform: Transform) {
            val outline = Path2D.Double()
            fun corner(i:Int,y:Double): V {
                val x = Simulation.SOFA_WIDTH / 2 * if (i==0 || i==3) -1 else 1
                val z = Simulation.SOFA_DEPTH / 2 * if (i<2) -1 else 1
                val point = p.project(transform.world(V(x,y,z)))
                return point+V(0.0,HEADER.toDouble(),0.0)
            }
            val hull = Area()
            for (i in 0..4) {
                val points = if (i==4) (0..3).map { corner(it,62.0) }
                    else listOf(corner(i,0.0),corner((i+1)%4,0.0),corner((i+1)%4,62.0),corner(i,62.0))
                outline.reset()
                outline.moveTo(points[0].x,points[0].y)
                points.drop(1).forEach { outline.lineTo(it.x,it.y) }
                outline.closePath()
                hull.add(Area(outline))
            }
            hits += Hit(Control.SOFA,hull)
        }
        registerSofa(Transform(V(sim.offset,0.0,sim.z),sim.yaw))
        route?.target?.let { registerSofa(Transform(V(it.x,0.0,it.z),it.yaw)) }
        val message = when {
            app.awaitingRelease -> "Release the mouse for the next move"
            route != null -> route.instruction()
            !sim.measured && sim.yaw>=87 -> "Drag the sofa up to try the doorway"
            !sim.measured && !sim.pickedLeft && !sim.pickedRight -> "Click both markers to measure the doorway"
            !sim.measured -> "Click the other marker"
            sim.stage==Stage.BLOCKED -> "Stopped at the frame. Try Find a path."
            sim.stage==Stage.PASSED -> "Sofa is inside. Drag down to bring it back."
            sim.stage==Stage.MOVING -> "Moving toward the other room"
            sim.stage==Stage.RETURNING -> "Returning to start"
            sim.stage==Stage.PAUSED -> "Drag up to push or down to pull back"
            fit.status==FitStatus.BLOCKED -> "Drag sideways to align, then up to test"
            else -> "Drag the sofa up to move it through the door"
        }
        val mw = getFontMetrics(uiFont(14)).stringWidth(message)+66
        val bx = (view-mw)/2
        val by = h-46
        val showDoor = !top || (sim.stage == Stage.READY && route == null)
        val reserved = mutableListOf(
            Rectangle(bx-6,by-28-HEADER,mw+12,56),
            Rectangle(15,15,190,54),
            Rectangle(view-194,15,180,54),
            Rectangle(view-69,p.h-117,54,100)
        )
        if (showDoor) {
            val left = sim.marker(p,true)
            val right = sim.marker(p,false)
            val door = Rectangle(left.x.roundToInt(),left.y.roundToInt(),1,1)
            door.add(right.x.roundToInt(),right.y.roundToInt())
            door.grow(26,26)
            reserved += door
        }
        val overlay = create(0,HEADER,view,p.h) as Graphics2D
        if (route == null) overlay.drawDimensions(sofaDimensions(sim,p,reserved))
        else if (!route.done) overlay.drawManeuver(route,p,sim)
        overlay.dispose()
        if (showDoor) markers(p)
        if (app.canGuide) {
            val over = hit(Control.GUIDE,view-180,HEADER+21,159,42)
            val fill = if (route != null) WHITE else if (over) NAVY else BLUE
            val tint = if (route != null) INK else WHITE
            floatBox(view-180,HEADER+21,159,42,12,fill)
            icon(if (route != null) Icon.CLOSE else Icon.ROUTE,view-155,HEADER+42,20,tint)
            label(if (route != null) "Exit guide" else "Find a path",view-88,HEADER+42,15,tint,true,.5)
        }
        floatBox(21,HEADER+21,178,42,12)
        fun mode(c:Control,x:Int,active:Boolean,ico:Icon,title:String) {
            val over = hit(c,x,HEADER+25,85,34)
            if (active || over) round(x,HEADER+25,85,34,9,if(active) INK else PAPER)
            val tint = if(active) WHITE else MUTED
            icon(ico,x+19,HEADER+42,17,tint)
            label(title,x+34,HEADER+42,13,tint)
        }
        mode(Control.PERSPECTIVE,25,!top,Icon.CUBE,"3D")
        mode(Control.TOP,110,top,Icon.PLAN,"Plan")
        floatBox(view-63,h-111,42,88,12)
        for ((c,y) in listOf(Control.PLUS to h-89,Control.MINUS to h-45)) {
            if (hit(c,view-63,y-21,42,42)) round(view-59,y-17,34,34,8,PAPER)
            icon(if(c==Control.PLUS)Icon.PLUS else Icon.MINUS,view-42,y,19)
        }
        line(view-54,h-67,view-30,h-67,LINE)
        round(bx,by-22,mw,44,22,0x142F31,229)
        val glyph = if (route != null) when {
            route.done -> Icon.CHECK
            route.playing -> Icon.ROUTE
            else -> Icon.MOUSE
        } else when (sim.stage) {
            Stage.BLOCKED -> Icon.STOP
            Stage.PASSED -> Icon.CHECK
            Stage.READY,Stage.PAUSED -> Icon.MOUSE
            else -> Icon.ARROW
        }
        icon(glyph,bx+25,by,18,if (route != null && !route.done) 0x8BE7FF else 0xA6F2CE)
        label(message,bx+44,by,14,WHITE)
        clip = old
    }

    private fun markers(p:Projection) = with(g) {
        val left = sim.marker(p,true)
        val right = sim.marker(p,false)
        val xx = ((left.x+right.x)/2).roundToInt()
        val yy = ((left.y+right.y)/2).roundToInt()+HEADER
        if (sim.measured) {
            line(left.x.roundToInt(),left.y.roundToInt()+HEADER,right.x.roundToInt(),right.y.roundToInt()+HEADER,WHITE,5f)
            line(left.x.roundToInt(),left.y.roundToInt()+HEADER,right.x.roundToInt(),right.y.roundToInt()+HEADER,accent,2.5f)
            floatBox(xx-36,yy-16,72,32,10,accent)
            label("${quantity(sim.width)} cm",xx,yy,15,WHITE,true,.5)
        } else {
            color = Color(255,255,255,209)
            stroke = BasicStroke(2.5f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND,10f,floatArrayOf(4f,7f),0f)
            drawLine(left.x.roundToInt(),left.y.roundToInt()+HEADER,right.x.roundToInt(),right.y.roundToInt()+HEADER)
        }
        for ((isLeft,pt) in listOf(true to left,false to right)) {
            val x = pt.x.roundToInt()
            val y = pt.y.roundToInt()+HEADER
            if(sim.measured) {
                disk(x,y,8,WHITE)
                disk(x,y,5,accent)
            } else {
                val active = if(isLeft) sim.pickedLeft else sim.pickedRight
                val over = hit(if(isLeft) Control.LEFT else Control.RIGHT,x-23,y-23,46,46)
                disk(x,y,if(over) 25 else 22,GREEN,68)
                disk(x,y,16,WHITE)
                disk(x,y,13,if(over) INK else GREEN)
                icon(if(active) Icon.CHECK else Icon.PLUS,x,y,16,WHITE)
            }
        }
    }

    private fun slider(c:Control,y:Int,t:Double) = with(g) {
        val left = x+8
        val right = end-8
        val center = (left+right)/2
        val point = (left+(right-left)*t).roundToInt()
        val over = hit(c,x-7,y-16,span+14,32)
        line(left,y,right,y,LINE,6f)
        line(if(c==Control.OFFSET) center else left,y,point,y,GREEN,6f)
        if(c==Control.OFFSET) line(center,y-5,center,y+5,GREEN,2f)
        if(over) disk(point,y,17,GREEN,21)
        disk(point,y+2,12,INK,25)
        disk(point,y,11,GREEN)
        disk(point,y,7,WHITE)
    }

    private fun guidePanel(route: GuidedRoute) = with(g) {
        val extra = (h-668).coerceIn(0,200)
        val mid = x+span/2
        round(view,HEADER,w-view,h-HEADER,0,WHITE)
        line(view,HEADER,view,h,LINE)
        val title = HEADER+42
        val ink = if (route.done) GREEN else BLUE
        round(x,title-21,42,42,12,if (route.done) MINT else ICE)
        icon(if (route.done) Icon.CHECK else Icon.ROUTE,x+21,title,24,ink)
        label(if (route.done) "Passed through" else "Path found",x+54,title-10,21)
        label("${quantity(Simulation.SOFA_WIDTH)} × ${quantity(Simulation.SOFA_DEPTH)} cm sofa   ·   ${quantity(sim.width)} cm door",x+54,title+14,13,MUTED,false)

        val mapY = HEADER+82
        val mapH = 125+extra*2/5
        val map = create(x,mapY,span,mapH) as Graphics2D
        map.routeMap(sim,route,span,mapH)
        map.dispose()
        val marginY = mapY+mapH+23
        val reach = doorwayClearance(sim.width,Simulation.SOFA_WIDTH,Simulation.SOFA_DEPTH,route.plan.yaw,route.plan.offset)
        val equal = abs(reach.leftGapCm-reach.rightGapCm)<1e-6
        val side = if (equal) "on each side" else "minimum"
        val gap = if (route.done) "Passed with" else "Allows"
        val marginColor = if (route.plan.gap<1) 0xA75A01 else GREEN
        icon(if (route.plan.gap<1) Icon.ALERT else Icon.CHECK,x+10,marginY,18,marginColor)
        label("$gap  ${quantity(route.plan.gap)} cm $side",x+26,marginY,14,marginColor)
        line(x,marginY+21,end,marginY+21,LINE)

        val moves = marginY+46
        label("Movement",x,moves,16)
        val status = when {
            route.done -> "Complete"
            else -> "Step ${route.index+1} of ${route.steps.size}"
        }
        label(status,end,moves,13,ink,true,1.0)
        val rowsTop = moves+15
        val trackY = h-119
        val spacing = ((trackY-46-rowsTop)/route.steps.size).coerceAtMost(64)
        route.steps.forEachIndexed { i,step ->
            val cy = rowsTop+i*spacing+spacing/2
            val active = !route.done && i==route.index
            val completed = route.done || i<route.index
            val main = if (active) BLUE else if (completed) GREEN else MUTED
            if (active) round(x,cy-spacing/2+1,span,spacing-2,10,ICE)
            disk(x+20,cy,12,if (completed) MINT else if (active) BLUE else PAPER)
            if (completed) icon(Icon.CHECK,x+20,cy,15,GREEN)
            else label("${i+1}",x+20,cy,13,if(active) WHITE else MUTED,true,.5)
            label(step.action,x+42,cy,15,if (active) NAVY else INK,active || completed)
            label(step.amount,end-12,cy,14,main,true,1.0)
        }
        val over = hit(Control.TIMELINE,x-4,trackY-16,span+8,32)
        val position = x+8+((span-16)*route.fraction).roundToInt()
        label("Drag to preview",x,trackY-27,13,MUTED,false)
        label("${(route.fraction*100).roundToInt()}%",end,trackY-27,13,ink,true,1.0)
        line(x+8,trackY,end-8,trackY,LINE,6f)
        line(x+8,trackY,position,trackY,ink,6f)
        if (over) disk(position,trackY,16,ink,32)
        disk(position,trackY,10,ink)
        disk(position,trackY,6,WHITE)
        val cy = h-53
        val playHover = hit(Control.AUTO,x,cy-26,span,52)
        round(x,cy-26,span,52,14,if (playHover) NAVY else BLUE)
        val action = when {
            route.done -> "Replay route"
            route.playing -> "Pause"
            route.time>0 -> "Resume route"
            else -> "Play route"
        }
        val symbol = if (route.done) Icon.UNDO else if (route.playing) Icon.PAUSE else Icon.PLAY
        val tx = mid+13
        icon(symbol,tx-getFontMetrics(uiFont(17)).stringWidth(action)/2-22,cy,20,WHITE)
        label(action,tx,cy,17,WHITE,true,.5)
    }

    private fun controls() = with(g) {
        val extra = (h-668).coerceIn(0,190)
        fun pos(y:Int) = HEADER+y+extra*y/555
        round(view,HEADER,w-view,h-HEADER,0,WHITE)
        line(view,HEADER,view,h,LINE)
        val name = pos(42)
        round(x,name-22,45,44,12,MINT)
        icon(Icon.SOFA,x+22,name,27,GREEN)
        label("Two-seat sofa",x+59,name-10,19)
        val wide = quantity(Simulation.SOFA_WIDTH)
        val deep = quantity(Simulation.SOFA_DEPTH)
        label("$wide cm wide × $deep cm deep",x+59,name+13,14,GREEN)
        line(x,pos(82),end,pos(82),LINE)
        icon(Icon.ROTATE,x+10,pos(112),21,GREEN)
        label("Rotation",x+29,pos(112),16)
        label("${quantity(sim.yaw)}°",end,pos(112),20,GREEN,true,1.0)
        slider(Control.ROTATE,pos(145),sim.yaw/90)
        val m = (span-14)/3
        val y = pos(182)
        tag(Control.ZERO,"Front 0°",x,y,m,sim.yaw==0.0)
        tag(Control.TIGHT,"87°",x+m+7,y,m,sim.yaw==87.0)
        tag(Control.NINETY,"Side 90°",x+2*m+14,y,span-2*m-14,sim.yaw==90.0)
        icon(Icon.OFFSET,x+10,pos(232),21,GREEN)
        label("Side shift",x+29,pos(232),16)
        label((if(sim.offset>0) "+" else "")+quantity(sim.offset)+" cm",end,pos(232),18,GREEN,true,1.0)
        slider(Control.OFFSET,pos(263),.5+sim.offset/(2*Simulation.MAX_OFFSET))
        label("−30 cm",x,pos(290),13,MUTED,false)
        label("+30 cm",end,pos(290),13,MUTED,false,1.0)
        val mid = x+span/2
        if(hit(Control.CENTER,mid-41,pos(290)-12,82,28)) round(mid-41,pos(290)-12,82,28,8,MINT)
        label("Center",mid,pos(290),13,GREEN,true,.5)
        line(x,pos(316),end,pos(316),LINE)
        icon(Icon.DOOR,x+10,pos(345),20,GREEN)
        label("Door width",x+29,pos(345),16)
        if(sim.measured) {
            label("${quantity(sim.width)} cm",end-33,pos(345),18,INK,true,1.0)
            if (hit(Control.CLEAR,end-27,pos(345)-16,34,32)) disk(end-10,pos(345),16,MINT)
            icon(Icon.UNDO,end-10,pos(345),18,GREEN)
        } else {
            label((if(sim.pickedLeft||sim.pickedRight)"1" else "0")+" / 2",end,pos(345),15,MUTED,true,1.0)
        }
        result(pos(375),(h-100-pos(375)).coerceIn(122,190))
        val ctaY = h-53
        val cta = when {
            !sim.measured -> "Auto-measure"
            sim.stage==Stage.RETURNING -> "Returning"
            sim.stage==Stage.MOVING -> "Stop and return"
            sim.stage==Stage.PAUSED -> "Continue"
            sim.stage!=Stage.READY -> "Return to start"
            fit.status!=FitStatus.BLOCKED -> "Move through"
            else -> "Test passage"
        }
        val over = hit(Control.AUTO,x,ctaY-26,span,52)
        round(x,ctaY-26,span,52,14,if(sim.stage==Stage.RETURNING) MUTED else if(over) 0x004E47 else GREEN)
        val symbol = if(!sim.measured) Icon.RULER else if(sim.stage==Stage.READY || sim.stage==Stage.PAUSED) Icon.ARROW else Icon.UNDO
        label(cta,mid-14,ctaY,17,WHITE,true,.5)
        icon(symbol,mid+5+getFontMetrics(uiFont(17)).stringWidth(cta)/2,ctaY,21,WHITE)
    }

    private fun result(y:Int,height:Int) = with(g) {
        val title = when {
            !sim.measured -> "Measure the doorway"
            sim.stage==Stage.BLOCKED -> "Stopped at frame"
            sim.stage==Stage.PASSED -> "Passed through"
            fit.status==FitStatus.CLEARS -> "Clear"
            fit.status==FitStatus.TIGHT -> "Tight fit"
            else -> "Blocked"
        }
        val symbol = when {
            !sim.measured -> Icon.RULER
            fit.status==FitStatus.CLEARS -> Icon.CHECK
            fit.status==FitStatus.TIGHT -> Icon.ALERT
            else -> Icon.STOP
        }
        round(x,y,span,height,16,accent,18)
        val first = y+height/5
        disk(x+30,first,14,accent)
        icon(symbol,x+30,first,17,WHITE)
        label(title,x+54,first,17,accent)
        val detail = "Projected width"
        label(detail,x+17,y+height*45/100,13,MUTED,false)
        label(quantity(fit.projectedWidthCm)+" cm",end-17,y+height*45/100,14,INK,true,1.0)
        line(x+17,y+height*59/100,end-17,y+height*59/100,LINE)
        val center = x+span/2
        line(center,y+height*67/100,center,y+height*91/100,LINE)
        for (s in listOf(-1,1)) {
            val gap = if(s<0) fit.leftGapCm else fit.rightGapCm
            val name = if(s<0) "Left gap" else "Right gap"
            val cx = center+s*span/4
            label(name,cx,y+height*71/100,12,MUTED,false,.5)
            label(if(sim.measured) quantity(gap)+" cm" else "—",cx,y+height*87/100,17,
                if(!sim.measured || gap>=1) INK else accent,true,.5)
        }
    }

    private fun dialog() = with(g) {
        hits.clear()
        hit(Control.DISMISS,0,0,w,h)
        round(0,0,w,h,0,0x122E31,133)
        val left = w/2-252
        val top = h/2-229
        floatBox(left,top,504,458,22)
        label("Using FitPath",left+30,top+43,23)
        icon(Icon.CLOSE,left+460,top+43,22)
        val rows = if (route == null) listOf(
            "Click both markers or use Auto-measure" to "Measure",
            "Drag up or down, or press W / S" to "Push / pull",
            "Drag sideways at start or use ← →" to "Align",
            "Slider, ↑ ↓ or 1 · 2 · 3" to "Rotate",
            "Drag to orbit, scroll to zoom, V to switch" to "View",
            "G for a path, Space to run, R to reset" to "Guide"
        ) else listOf(
            "Follow the drag hints, one move at a time" to "Practice",
            "Click the blue button or press Space" to "Play / pause",
            "Drag the progress bar or press ← →" to "Preview",
            "Press G or Esc to keep the current pose" to "Exit guide",
            "Drag to orbit, scroll to zoom, V to switch" to "View",
            "Press R to start over" to "Reset"
        )
        rows.forEachIndexed { i,(what,how) ->
            val y = top+86+i*32
            label(how,left+30,y,15,GREEN)
            label(what,left+132,y,15,INK,false)
        }
        line(left+30,top+270,left+474,top+270,LINE)
        val notes = listOf(
            "Negative gaps mean overlap. Touching the frame stops the sofa.",
            "The guide allows 2 cm from the wall when turning.",
            "The test excludes height, obstacles and turning space."
        )
        notes.forEachIndexed { i,s -> label(s,left+30,top+302+i*26,14,MUTED,false) }
        round(left+30,top+384,444,46,12,GREEN)
        label("Got it",w/2,top+407,16,WHITE,true,.5)
    }
}
