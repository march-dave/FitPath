package fitpath.desktop

import fitpath.*
import java.awt.*
import java.awt.geom.*
import kotlin.math.*

internal const val TRANSPORT=90
internal fun panelWidth(width:Int) = (width*.305).toInt().coerceIn(342,400)
private const val RED = 0xB93C29
private const val BLUSH = 0xFFF0EB

internal class PivotPanel(private val app:PivotStudio,private val g:Graphics2D,
    private val w:Int,private val h:Int) {
    private val whole=app.width
    private val height=app.height
    private val left=w+23
    private val right=whole-23
    private val span=right-left
    private val center=left+span/2
    private val s=app.spec
    private val route=app.route
    private val corner=app.corner
    private val pose=app.frame.pose
    private val ended=app.progress>=1.0
    private val hits=mutableListOf<Hotspot>()

    private fun action(x:Int,y:Int,width:Int,height:Int,click:()->Unit): Boolean {
        val box=Rectangle(x,y,width,height)
        hits+=Hotspot(box,click=click)
        return box.contains(app.hover)
    }

    fun draw():List<Hotspot> {
        header()
        scene()
        playback()
        inspector()
        if (app.help) help()
        return hits
    }

    private fun header()=with(g) {
        round(0,0,whole,HEADER,0,WHITE)
        brand(23,16,36)
        label("FitPath",70,33,25)
        tabs(whole,if(corner) SceneTab.CORNER else SceneTab.ELEVATOR) { tab,box ->
            hits+=Hotspot(box) { app.navigate(tab) }
        }
        fun top(x:Int,title:String,icon:Icon,run:()->Unit) {
            if(action(x,15,99,38,run)) round(x,15,99,38,10,PAPER)
            icon(icon,x+18,34,18,MUTED)
            label(title,x+34,34,14)
        }
        top(whole-213,"Controls",Icon.HELP) { app.pause(); app.help=true }
        top(whole-112,"Reset",Icon.UNDO) { app.reset() }
        line(0,HEADER-1,whole,HEADER-1,LINE)
    }

    private fun scene()=with(g) {
        val p=app.room.projection(w,h,s,pose,app.plan)
        val stage=create(0,HEADER,w,h) as Graphics2D
        stage.smooth()
        if (app.measuring) {
            app.ruler.draw(stage,p,s,pose)
            hits+=Hotspot(Rectangle(0,HEADER,w,h),Cursor.CROSSHAIR_CURSOR) { app.mark(app.hover) }
        } else {
            val target=stage.pivotOverlay(app,p)
            if (app.ghost) stage.drawCoach(app,w,h)
            hits+=Hotspot(target,Cursor.MOVE_CURSOR,move=true)
        }
        stage.dispose()
        val y=HEADER+19
        floatBox(20,y,178,42,12)
        fun choice(x:Int,name:String,icon:Icon,on:Boolean) {
            val over=action(x,y+4,85,34) { app.view(on) }
            val active=on==app.plan
            if (active || over) round(x,y+4,85,34,9,if(active) INK else PAPER)
            val tint=if(active) WHITE else MUTED
            icon(icon,x+18,y+21,18,tint)
            label(name,x+33,y+21,13,tint)
        }
        choice(24,"3D",Icon.CUBE,false)
        choice(109,"Plan",Icon.PLAN,true)
        val measureHover=action(208,y,122,42) { app.measure(!app.measuring) }
        val tint=if (app.measuring) WHITE else INK
        floatBox(208,y,122,42,12,if(app.measuring) BLUE else if(measureHover) ICE else WHITE)
        icon(Icon.RULER,230,y+21,19,tint)
        label("Measure",249,y+21,14,tint)
        if (app.measuring) return@with
        val over=action(w-152,y,132,42) { app.ghost=!app.ghost }
        floatBox(w-152,y,132,42,12,if(over) ICE else WHITE)
        icon(Icon.ROUTE,w-130,y+21,19,if(app.ghost) BLUE else MUTED)
        label("Guide",w-112,y+21,14,if(app.ghost) NAVY else MUTED)
        round(w-62,y+12,30,18,9,if(app.ghost) BLUE else MUTED)
        disk(if(app.ghost) w-41 else w-53,y+21,6,WHITE)
    }

    private fun playback()=with(g) {
        val y=HEADER+h
        round(0,y,w,TRANSPORT,0,WHITE)
        line(0,y,w,y,LINE)
        val cy=y+44
        if (app.measuring) {
            val last=app.ruler.lastApplied
            disk(42,cy,22,if (last==null) ICE else MINT)
            icon(if (last==null) Icon.RULER else Icon.CHECK,42,cy,22,if (last==null) BLUE else GREEN)
            label(if (last==null) "Measure a virtual space" else "${last.title} set to ${last.read(s)} cm",
                78,cy-11,16)
            val hint=when {
                last==null -> "Choose a plan and select two points."
                route.fits -> "The updated route clears."
                app.canSwitch -> if (s.upright) "Your sofa fits flat." else "Your sofa fits upright."
                else -> "The updated route is blocked."
            }
            label(hint,78,cy+12,14,MUTED,false)
            val over=action(w-194,cy-22,174,44) { app.view(false) }
            round(w-194,cy-22,174,44,12,if(over) GREEN else INK)
            icon(Icon.CUBE,w-166,cy,19,WHITE)
            label("View in 3D",w-97,cy,15,WHITE,true,.5)
            return@with
        }
        val over=action(19,cy-25,50,50) { app.toggle() }
        disk(44,cy,23,if(over) NAVY else BLUE)
        icon(if(app.playing) Icon.PAUSE else Icon.PLAY,44,cy,22,WHITE)
        if (action(77,cy-20,40,40) { app.pause(); app.seek(0.0) }) disk(97,cy,18,PAPER)
        icon(Icon.UNDO,97,cy,19,MUTED)
        val phase=app.frame.phase
        val x=134
        val end=w-33
        val text=when {
            ended && route.fits -> "Route complete"
            ended -> "Stopped at contact"
            phase==Phase.RETURN -> "Return to the start"
            phase==Phase.LIFT -> "Stand the sofa on end"
            phase==Phase.ENTER -> "Pass through the doorway"
            phase==Phase.ALIGN -> "Line up for the turn"
            phase==Phase.TURN -> "Pivot around the corner"
            phase==Phase.EXIT -> "Move down the hall"
            else -> "Move into the cabin"
        }
        val status=when {
            phase==Phase.RETURN -> "Backtrack"
            phase==Phase.LIFT -> "Tilt  ${pose.tilt.roundToInt()}°"
            phase==Phase.TURN || phase==Phase.EXIT -> "Turn  ${pose.turn.roundToInt()}°"
            else -> if (s.upright) "On end" else "Flat"
        }
        label(text,x,cy-13,15)
        label("$status    ·    ${(app.progress*100).roundToInt()}%",end,cy-13,14,MUTED,true,1.0)
        val track=cy+13
        val stop=x+((end-x)*app.progress).roundToInt()
        line(x,track,end,track,LINE,6f)
        line(x,track,stop,track,BLUE,6f)
        for (t in route.breaks) {
            val px=x+((end-x)*t).roundToInt()
            disk(px,track,4,if(px<=stop) NAVY else 0x97B5BC)
        }
        val rect=Rectangle(x,track-16,end-x,32)
        hits+=Hotspot(rect,Cursor.E_RESIZE_CURSOR,scrub=true)
        if (rect.contains(app.hover)) disk(stop,track,16,BLUE,26)
        disk(stop,track,10,BLUE);disk(stop,track,6,WHITE)
    }

    private fun inspector()=with(g) {
        round(w,HEADER,whole-w,height-HEADER,0,WHITE)
        line(w,HEADER,w,height,LINE)
        val total=height-HEADER
        val outcomeH=(154+(total-600)*.26).roundToInt().coerceIn(154,200)
        val outcomeY=height-16-outcomeH
        val spacing=(total-600).coerceIn(0,180)/180.0
        val headerGap=(38+6*spacing).roundToInt()
        val sectionGap=(45+19*spacing).roundToInt()
        val first=HEADER+25+(5*spacing).roundToInt()
        val top=first+headerGap
        val y=outcomeY-36
        val finalRow=y-51-(9*spacing).roundToInt()
        val dy=(finalRow-top-headerGap-sectionGap)*.25
        fun section(y:Int,kind:Icon,name:String) {
            icon(kind,left+11,y,22,GREEN)
            label(name,left+32,y,18)
            label("cm",right-2,y,13,MUTED,true,1.0)
        }
        section(first,Icon.SOFA,"Sofa")
        fun row(m:Measure,y:Int) {
            val num=m.read(s)
            val x=right-150
            val size=36
            val applied=app.measuring && m==app.ruler.lastApplied
            label(m.title,left,y,15,if (applied) GREEN else INK,applied)
            if (app.editingMeasure == m && span>=320) label("${m.range.first}–${m.range.last}",x-9,y,11,MUTED,false,1.0)
            round(x,y-size/2,150,size,10,if (applied) MINT else PAPER)
            fun step(dir:Int) {
                val px=if(dir>0) right-18 else x+18
                val enabled=num+dir in m.range
                if(enabled && action(px-18,y-18,36,36) { app.change(m,num+dir) })
                    round(px-16,y-16,32,32,9,MINT)
                icon(if (dir==1) Icon.PLUS else Icon.MINUS,px,y,17,if(enabled) GREEN else 0xACB9B9)
            }
            step(-1);step(1)
            val box=Rectangle(x+36,y-18,78,36)
            hits+=Hotspot(box,Cursor.TEXT_CURSOR,measure=m)
            if (box.contains(app.hover)) round(x+36,y-17,78,34,7,ICE)
            label(num.toString(),x+75,y,16,INK,true,.5)
        }
        row(Measure.LENGTH,top)
        row(Measure.DEPTH,top+dy.roundToInt())
        row(Measure.HEIGHT,top+(2*dy).roundToInt())
        val next=top+(2*dy).roundToInt()+sectionGap
        line(left,next-sectionGap/2,right,next-sectionGap/2,LINE)
        section(next,if(corner) Icon.ROUTE else Icon.DOOR,if(corner) "L-shaped hall" else "Elevator")
        row(Measure.DOOR,next+headerGap)
        row(if(corner) Measure.HALL else Measure.WIDTH,finalRow-dy.roundToInt())
        row(if(corner) Measure.EXIT_HALL else Measure.CABIN,finalRow)
        round(left,y-21,span,42,12,PAPER)
        fun mode(x:Int,onEnd:Boolean,label:String) {
            val bar=span/2-5
            val over=action(x,y-17,bar,34) { app.carry(onEnd) }
            val active=onEnd==s.upright
            if(active || over) round(x,y-17,bar,34,9,if(active) INK else LINE)
            val fg=if(active) WHITE else MUTED
            val cx=x+bar/2
            val offset=if(onEnd) 42 else 28
            val ico=create() as Graphics2D
            if(onEnd) ico.rotate(-Math.PI/2,(cx-offset).toDouble(),y.toDouble())
            ico.icon(Icon.SOFA,cx-offset,y,19,fg)
            ico.dispose()
            label(label,cx+12,y,14,fg,true,.5)
        }
        mode(left+4,false,"Flat")
        mode(center+1,true,"On end")
        result(outcomeY,outcomeH)
    }

    private fun result(y:Int,boxH:Int)=with(g) {
        val fail=route.obstacle
        val alt=app.canSwitch
        val good=route.fits || alt
        val hue=if(good) GREEN else RED
        val limit=route.maxLength
        val flatLimit=limit?.let { "Flat length limit   ${quantity(round(it*10)/10)} cm" }
        val heading=when {
            alt -> if (s.upright) "Your sofa fits flat" else "Your sofa fits upright"
            fail==Obstacle.DOOR -> if (s.upright && s.length>=210) "Too tall for the door" else "Door too narrow"
            fail==Obstacle.HALL -> if (s.hall<=s.depth) "Entry hall too narrow" else "Exit hall too narrow"
            fail==Obstacle.CEILING -> "Ceiling contact"
            fail==Obstacle.CORNER -> "Blocked at the turn"
            fail==Obstacle.CABIN -> "Cabin too short"
            else -> if(corner) "Turn clears" else "Fits in the cabin"
        }
        val detail=when {
            fail==Obstacle.CEILING -> "Tilt exceeds 260 cm headroom"
            fail==Obstacle.HALL -> "Hall must exceed ${quantity(s.depth)} cm"
            fail==Obstacle.DOOR && s.upright && s.length>=210 -> "Door height limit   210 cm"
            fail==Obstacle.DOOR -> "Door must exceed ${quantity(s.depth)} cm"
            s.upright -> "Upright height   ${quantity(s.length)} / 210 cm"
            flatLimit!=null -> flatLimit
            else -> "Touching a wall counts as blocked"
        }
        val next=route.recommended
        val original=app.original
        val secondary=when {
            original!=null -> "Restore ${quantity(original.length)} cm sofa"
            alt && next!=null -> "Try a ${quantity(next)} cm sofa"
            else -> null
        }
        val actionText=when {
            alt -> if (s.upright) "Move My Sofa Flat" else "Move My Sofa Upright"
            !route.fits && next!=null -> "Try a ${quantity(next)} cm sofa"
            app.playing -> "Pause"
            route.fits -> "Play full route"
            else -> "Show contact"
        }
        round(left,y,span,boxH,16,if(good) MINT else BLUSH)
        val head=y+boxH/7+4
        disk(left+28,head,13,hue)
        icon(if(good) Icon.CHECK else Icon.STOP,left+28,head,16,WHITE)
        label(heading,left+50,head,18,hue)
        label(detail,left+16,head+boxH/7+4,14,INK,false)
        val cy=y+boxH-if (secondary!=null) 61 else 37
        if (secondary==null) {
            val text=when {
                route.fits && s.upright -> "The sofa stays upright inside."
                route.fits -> "The sofa clears the full route."
                alt -> "Keep your original sofa."
                fail==Obstacle.DOOR || fail==Obstacle.HALL -> "Check the opening and sofa depth."
                else -> "Try a smaller sofa or more space."
            }
            label(text,left+16,head+boxH/7+26,13,MUTED,false)
        }
        val over=action(left+12,cy-23,span-24,46) {
            when {
                alt -> app.moveSameSofa()
                !route.fits && next!=null -> app.alternative()
                else -> app.showRoute()
            }
        }
        round(left+12,cy-23,span-24,46,12,if(over) NAVY else BLUE)
        label(actionText,center-12,cy,16,WHITE,true,.5)
        icon(if(actionText=="Pause") Icon.PAUSE else Icon.ARROW,
            center+8+getFontMetrics(uiFont(16)).stringWidth(actionText)/2,cy,18,WHITE)
        if (secondary!=null) {
            val overLink=action(left+12,cy+25,span-24,34) { app.alternative() }
            if (overLink) round(left+12,cy+25,span-24,32,10,WHITE)
            label(secondary,center,cy+41,14,if(overLink) NAVY else GREEN,true,.5)
        }
    }

    private fun help()=with(g) {
        hits.clear()
        action(0,0,whole,height) { app.help=false }
        round(0,0,whole,height,0,0x142F30,137)
        val x=whole/2-272
        val y=height/2-215
        floatBox(x,y,544,430,20)
        label("Explore a move",x+28,y+39,22)
        icon(Icon.CLOSE,x+504,y+39,21)
        val tips=listOf(
            "Edit sizes" to "Click a number, type centimeters, then press Enter.",
            "Move" to "Drag the sofa up or right. Reverse to go back.",
            "Preview" to "Space to play or pause. Drag the timeline to seek.",
            "Compare" to "Try your sofa upright or compare a shorter one.",
            "View" to "M to measure and apply, V for plan, R to reset."
        )
        tips.forEachIndexed { i,(a,b) ->
            label(a,x+28,y+85+i*31,14,GREEN)
            label(b,x+126,y+85+i*31,14,INK,false)
        }
        line(x+28,y+235,x+516,y+235,LINE)
        val details=listOf(
            "Each sofa uses a rigid rectangular envelope. Wall contact blocks it.",
            "Hall widths are independent. Elevator entry is straight.",
            "Door height is 210 cm. The lifting area has a 260 cm ceiling.",
            "Use the model for comparison. Real spaces may have obstacles."
        )
        for((i,t) in details.withIndex()) label(t,x+28,y+259+i*24,14,MUTED,false)
        round(x+28,y+364,488,42,10,GREEN)
        label("Got it",x+272,y+385,16,WHITE,true,.5)
    }
}
