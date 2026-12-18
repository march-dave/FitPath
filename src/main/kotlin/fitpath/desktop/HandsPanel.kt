package fitpath.desktop

import fitpath.*
import java.awt.*
import java.awt.geom.Path2D
import kotlin.math.*

/** Vector icons stay sharp on the desktop and on a Retina display. */
internal fun Graphics2D.drawHand(x:Int,y:Int,size:Int,tint:Int,pinch:Boolean) {
    val g=create() as Graphics2D
    g.translate(x.toDouble(),y.toDouble())
    g.scale(size/32.0,size/32.0)
    g.color=Color(tint)
    g.stroke=BasicStroke(2.15f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND)
    val shape=Path2D.Double()
    with(shape) {
        moveTo(-6.0,13.0)
        curveTo(-10.0,9.0,-11.0,6.0,-14.0,1.0)
        curveTo(-15.0,-2.5,-12.0,-3.5,-10.0,-1.0)
        lineTo(-7.0,2.0)
        if(pinch) {
            lineTo(-9.0,-3.0)
            curveTo(-11.0,-11.0,-4.0,-10.0,-3.0,-4.0)
        } else {
            lineTo(-7.0,-10.0)
            curveTo(-7.0,-13.0,-2.5,-13.0,-2.5,-10.0)
            lineTo(-2.5,-3.0)
        }
        lineTo(-2.5,-12.0)
        curveTo(-2.5,-15.5,2.2,-15.5,2.2,-12.0)
        lineTo(2.2,-3.0)
        lineTo(2.2,-10.0)
        curveTo(2.2,-13.0,6.8,-13.0,6.8,-10.0)
        lineTo(6.8,-2.0)
        lineTo(6.8,-6.0)
        curveTo(6.8,-9.0,11.0,-9.0,11.0,-6.0)
        lineTo(11.0,2.0)
        quadTo(11.0,9.0,6.5,13.0)
        closePath()
    }
    g.draw(shape)
    g.dispose()
}

internal class HandsPanel(private val ui:HandsStudio,private val g:Graphics2D,private val p:Projection) {
    private val w=p.w
    private val h=p.h
    private val a=ui.action
    private val pose=a.pose
    private val s=a.spec
    private val hits=mutableListOf<HandHit>()
    private val left=w+22
    private val right=ui.width-22
    private val area=right-left
    private val center=(left+right)/2
    private val cy=HEADER
    private val live=ui.live
    private val warning=0xAB3821
    private val done=a.free.delivered && !a.blocked && (!a.demo && !a.guided || a.progress>=.999)
    private val pressing=a.grips>0 || ui.dragging || a.demo && a.progress>0 && a.progress<1
    private val accent=if(a.blocked) 0xC34328 else if(done) GREEN else BLUE

    private fun hit(x:Int,y:Int,width:Int,height:Int,run:()->Unit):Boolean {
        val box=Rectangle(x,y,width,height)
        hits+=HandHit(box,run)
        return box.contains(ui.hover)
    }
    fun draw():List<HandHit> {
        val stage=g.create(0,cy,w,h) as Graphics2D
        stage.smooth()
        stage.handOverlay(ui,p,pressing,done,accent)
        stage.dispose()
        header()
        scene()
        inspector()
        if (ui.help) help()
        return hits
    }
    private fun header()=with(g) {
        round(0,0,ui.width,HEADER,0,WHITE)
        brand(23,16,36)
        label("FitPath",70,33,25)
        tabs(ui.width,SceneTab.HANDS) { tab,box -> hits+=HandHit(box){ ui.navigate(tab) } }
        for (i in 0..1) {
            val x=ui.width-213+i*101
            if(hit(x,15,99,38){ if(i==0) ui.instructions() else ui.reset() }) round(x,15,99,38,10,PAPER)
            icon(if(i==0) Icon.HELP else Icon.UNDO,x+18,34,18,MUTED)
            label(if(i==0) "Controls" else "Reset",x+34,34,14)
        }
        line(0,HEADER-1,ui.width,HEADER-1,LINE)
    }
    private fun scene()=with(g) {
        val y=cy+19
        floatBox(20,y,178,42,12)
        for (i in 0..1) {
            val x=24+i*85
            val over=hit(x,y+4,85,34){ ui.setView(i==1) }
            val active=ui.plan==(i==1)
            if(active || over) round(x,y+4,85,34,9,if(active) INK else PAPER)
            val tint=if(active) WHITE else MUTED
            icon(if(i==0) Icon.CUBE else Icon.PLAN,x+18,y+21,18,tint)
            label(if(i==0) "3D" else "Plan",x+33,y+21,13,tint)
        }
        val scene=if(a.corner) "L-turn" else "Elevator"
        val preview=a.demo || !live && a.motion.hands.isNotEmpty()
        val name=if(preview) "Simulated hands" else if(live) when {
            ui.status=="STARTING" -> "Starting camera"
            a.grips>=2 -> "Two-hand grip"
            a.grips==1 -> "Sofa held"
            a.motion.hands.isEmpty() -> "Show your hand"
            else -> "Hand detected"
        } else "$scene  ·  ${quantity(s.length)} cm sofa"
        val wide=getFontMetrics(uiFont(14)).stringWidth(name)+57
        floatBox(w-wide-20,y,wide,42,12,if(live || preview) INK else WHITE)
        val tint=if(live || preview) WHITE else INK
        if (live || preview) disk(w-wide+1,y+21,5,if(live) 0x70F1C5 else 0xFFD483)
        else icon(Icon.SOFA,w-wide+1,y+21,21,GREEN)
        label(name,w-wide+18,y+21,14,tint)
    }
    private fun inspector()=with(g) {
        round(w,cy,ui.width-w,h,0,WHITE)
        line(w,cy,w,cy+h,LINE)
        val pad=((h-600)/152.0).coerceIn(.0,1.5)
        val top=cy+31
        drawHand(left+11,top,23,GREEN,false)
        label("Hand tracking",left+32,top,19)
        val state=if(live) if(ui.status=="READY") "Live" else "Wait" else "Off"
        round(right-60,top-13,60,26,13,if(live) MINT else PAPER)
        disk(right-46,top,4,if(live) GREEN else 0x819695)
        label(state,right-24,top,13,if(live) GREEN else MUTED,true,.5)
        val button=top+25+(pad*7).toInt()
        val over=hit(left,button,area,46){ ui.toggleCamera() }
        round(left,button,area,46,12,if(live) INK else if(over) NAVY else BLUE)
        val title=if(live) "Turn off camera" else if(ui.status=="OFF") "Enable camera" else "Retry camera"
        val xx=center-12-getFontMetrics(uiFont(16)).stringWidth(title)/2
        color=Color(WHITE)
        stroke=BasicStroke(1.8f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND)
        drawRoundRect(xx-8,button+16,16,14,4,4)
        drawOval(xx-4,button+19,8,8)
        line(xx-4,button+14,xx+3,button+14,WHITE,2f)
        label(title,center+14,button+23,16,WHITE,true,.5)
        val note=when(ui.status) {
            "STARTING" -> "Allow camera access in macOS."
            "DENIED" -> "Check Privacy & Security › Camera."
            "MISSING" -> "No camera found. Connect a camera."
            "ERROR" -> "Camera unavailable. Close other apps."
            "UNAVAILABLE" -> "Open the packaged FitPath Hands app."
            else -> "Processed on this Mac. No video saved."
        }
        label(note,center,button+65,13,if (live || ui.status=="OFF") MUTED else warning,false,.5)
        val modeY=button+92+(18*pad).toInt()
        line(left,modeY-9,right,modeY-9,LINE)
        label("Movement",left,modeY+16,17)
        val bar=modeY+37
        round(left,bar,area,42,12,PAPER)
        for (i in 0..1) {
            val bx=left+4+i*(area-8)/2
            val bw=(area-8)/2
            val hot=hit(bx,bar+4,bw,34){ ui.mode(i==1) }
            val on=a.guided==(i==1)
            if (on || hot) round(bx,bar+4,bw,34,9,if(on) INK else LINE)
            label(if(i==0) "Free move" else "Follow route",bx+bw/2,bar+21,14,if(on) WHITE else MUTED,true,.5)
        }
        val bottom=ui.height-21
        val demoY=bottom-46
        val controls=demoY-61-(pad*10).toInt()
        val info=controls-58-(pad*10).toInt()
        val base=bar+75+(pad*12).toInt()
        val dy=(info-35-base)/2
        val instructions=if (!a.guided) listOf(
            "Pinch to grab" to "Move one hand to slide the sofa.",
            "Turn with both hands" to "Pinch with both hands and twist.",
            "Open to release" to "Let go, then pinch to grab again."
        ) else listOf(
            "Pinch to start" to "Hold one pinch to control the route.",
            "Slide up or down" to "Lift and turn along the blue path.",
            "Open to pause" to "Pinch again to keep moving."
        )
        instructions.forEachIndexed { i,(t,d) ->
            val y=base+i*dy
            val active=when(i) {
                0 -> a.grips==1 || a.demo && a.demoPhase!=Phase.TURN && !done
                1 -> a.grips==2 || a.demo && a.demoPhase==Phase.TURN
                else -> done
            }
            val tint=if(active) BLUE else GREEN
            disk(left+21,y,20,if(active) ICE else MINT)
            if (i==1) icon(if(a.guided) Icon.ROUTE else Icon.ROTATE,left+21,y,23,tint)
            else drawHand(left+21,y,22,tint,i==0)
            label(t,left+53,y-10,15,if(active) BLUE else INK)
            label(d,left+53,y+10,13,MUTED,false)
        }
        line(left,info-6,right,info-6,LINE)
        val deg=((pose.turn.roundToInt()%360)+360)%360
        label("Turn  $deg°",left,info+20,14)
        label("Tilt  ${pose.tilt.roundToInt()}°",right,info+20,14,MUTED,true,1.0)
        if (a.guided || a.demo) {
            val stop=left+((area-2)*a.progress).toInt()
            label(if(a.demo) "Gesture preview" else "Route progress",left,controls+5,14,MUTED)
            label("${(100*a.progress).roundToInt()}%",right,controls+5,14,BLUE,true,1.0)
            line(left+2,controls+28,right-2,controls+28,LINE,6f)
            line(left+2,controls+28,max(left+2,stop),controls+28,BLUE,6f)
        } else {
            val bw=area-112
            val pressed=hit(left,controls,bw,42){ui.tilt()}
            round(left,controls,bw,42,11,if(pressed) ICE else PAPER)
            val caption=if (a.tipping) "Reverse tilt" else if (a.willLift) "Stand upright" else "Lay flat"
            label(caption,left+bw/2,controls+21,15,NAVY,true,.5)
            for (i in 0..1) {
                val x=right-102+i*55
                val hi=hit(x,controls,47,42){ a.move(angle=if(i==0) -5.0 else 5.0) }
                round(x,controls,47,42,11,if(hi) ICE else PAPER)
                val glyph=create() as Graphics2D
                glyph.translate(x+23,controls+21)
                if (i==1) glyph.scale(-1.0,1.0)
                glyph.icon(Icon.UNDO,0,0,21,NAVY)
                glyph.dispose()
            }
        }
        val hot=hit(left,demoY,area,46){ui.demo()}
        round(left,demoY,area,46,12,if(hot) INK else GREEN)
        val caption=if(a.demo) "Stop demo" else "Watch hand demo"
        icon(if(a.demo) Icon.PAUSE else Icon.PLAY,center-getFontMetrics(uiFont(16)).stringWidth(caption)/2-13,demoY+23,18,WHITE)
        label(caption,center+12,demoY+23,16,WHITE,true,.5)
    }
    private fun help()=with(g) {
        hits.clear()
        hit(0,0,ui.width,ui.height) { ui.instructions() }
        round(0,0,ui.width,ui.height,0,0x142F30,148)
        val x=ui.width/2-285
        val y=ui.height/2-245
        floatBox(x,y,570,490,20)
        label("Move the sofa",x+28,y+37,23)
        icon(Icon.CLOSE,x+533,y+37,21)
        val rows=listOf(
            "Camera" to "Face the camera with your fingers in view.",
            "Grab" to "Touch your thumb and index finger, then move.",
            "Turn" to "Pinch with both hands and turn them together.",
            "Release" to "Open your fingers. Regrip anywhere to continue.",
            "Mouse" to "Drag to move. Shift-drag or scroll to rotate.",
            "Keyboard" to "W A S D to move, Q / E to turn, T to stand up.",
            "Precision" to "Hold Shift with a key for 1 cm or 1° steps.",
            "Route" to "Choose Follow route to start over. Drag up to go.",
            "Scene" to "Edit L-turn or Elevator, then return to Hands.",
            "Exit" to "Esc stops the camera or demo. R resets the sofa."
        )
        for ((i,row) in rows.withIndex()) {
            label(row.first,x+28,y+83+i*30,14,GREEN)
            label(row.second,x+124,y+83+i*30,14,INK,false)
        }
        line(x+28,y+379,x+542,y+379,LINE)
        label("The camera tracks gestures only. The room is a virtual model.",x+28,y+401,14,MUTED,false)
        round(x+28,y+426,514,43,12,GREEN)
        label("Got it",x+285,y+447,16,WHITE,true,.5)
    }
}
