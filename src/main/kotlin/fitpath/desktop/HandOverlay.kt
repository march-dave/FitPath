package fitpath.desktop

import fitpath.*
import java.awt.*
import java.awt.geom.Path2D
import kotlin.math.*

/** Hands uses a stable view and a floor target instead of a moving camera. */
internal fun Graphics2D.handOverlay(ui:HandsStudio,p:Projection,pressing:Boolean,done:Boolean,accent:Int) {
    val a=ui.action
    val pose=a.pose
    val s=a.spec
    val corner=a.corner
    val opening=min(s.door,if(corner)s.hall else s.cabinWidth)
    val center=if(corner) -s.hall/2 else .0
    val door=if(corner) 315.0 else 10.0
    val middle=p.project(V(pose.x,40.0,pose.z))
    val tilt=Math.toRadians(pose.tilt)
    val length=s.length*cos(tilt)+s.height*sin(tilt)
    val height=s.height*cos(tilt)+s.length*sin(tilt)
    val body=Transform(V(pose.x,0.0,pose.z),90.0-pose.turn)
    fun project(x:Double,z:Double,y:Double=0.0)=p.project(V(x,y,z))
    fun area(pose:PivotPose,long:Double,depth:Double,color:Int,alpha:Int,dashed:Boolean) {
        val t=Transform(V(pose.x,1.0,pose.z),90.0-pose.turn)
        val shape=Path2D.Double()
        for ((i,d) in listOf(-1 to -1,1 to -1,1 to 1,-1 to 1).withIndex()) {
            val v=p.project(t.world(V(long*d.first/2,0.0,depth*d.second/2)))
            if (i==0) shape.moveTo(v.x,v.y) else shape.lineTo(v.x,v.y)
        }
        shape.closePath()
        this.color=Color(color or (alpha shl 24),true)
        fill(shape)
        this.color=Color(color)
        stroke=if (dashed) BasicStroke(2.2f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND,10f,floatArrayOf(7f,6f),0f)
               else BasicStroke(2.5f)
        draw(shape)
    }
    fun tag(v:V,text:String,tint:Int,dy:Int=0) {
        val half=getFontMetrics(uiFont(14)).stringWidth(text)/2+13
        val x=v.x.roundToInt().coerceIn(half+8,p.w-half-8)
        val y=(v.y.roundToInt()+dy).coerceIn(84,p.h-35)
        floatBox(x-half,y-15,half*2,30,10,tint)
        label(text,x,y,14,WHITE,true,.5)
    }
    if (!done) {
        val end=a.path.sample(1.0).pose
        if (a.path.fits && hypot(end.x-pose.x,end.z-pose.z)>110.0) {
            val at=project(end.x,end.z)
            area(end,if(a.useEnd) s.height else s.length,s.depth,GREEN,45,true)
            tag(at,"Destination",GREEN,if (corner || ui.plan) 0 else -90)
        }
        if (a.guided || a.demo) {
            var last:V?=null
            for(i in 0..200) {
                val q=a.path.sample(a.progress+(1-a.progress)*i/200).pose
                val v=project(q.x,q.z)
                if(last!=null && hypot(v.x-last.x,v.y-last.y)<15 || hypot(v.x-middle.x,v.y-middle.y)<75 ||
                    hypot(q.x-end.x,q.z-end.z)<65) continue
                last=v
                disk(v.x.roundToInt(),v.y.roundToInt(),4,WHITE)
                disk(v.x.roundToInt(),v.y.roundToInt(),3,BLUE)
            }
        }
    }
    if ((corner || !done) && (abs(door-pose.z)>length/2+24 || abs(pose.x-center)>opening)) {
        val z=if (ui.plan) 1.0 else 78.0
        val l=project(center-opening/2,door,z)
        val r=project(center+opening/2,door,z)
        line(l.x.toInt(),l.y.toInt(),r.x.toInt(),r.y.toInt(),WHITE,4f)
        line(l.x.toInt(),l.y.toInt(),r.x.toInt(),r.y.toInt(),GREEN,2f)
        for(v in listOf(l,r)) { disk(v.x.toInt(),v.y.toInt(),5,WHITE); disk(v.x.toInt(),v.y.toInt(),3,GREEN) }
        tag(project(center,door,z),"${quantity(opening)} cm",GREEN,-20)
    }
    if(pressing || a.blocked || done) area(pose,length+6,s.depth+6,accent,18,false)
    val pointers=if(a.demo) {
        val two=a.demoPhase==Phase.TURN
        val finger=if(two) listOf(-1,1) else listOf(1)
        finger.map { sign ->
            val pt=p.project(body.world(V(sign*(length/2+18),height*.68,if(two) .0 else s.depth/2+6)))
            Point(pt.x.roundToInt(),pt.y.roundToInt()) to pressing
        }
    } else a.motion.hands.mapIndexed { i,v ->
        Point((v.x*p.w).roundToInt(),(v.y*p.h).roundToInt()) to a.motion.held[i]
    }
    for ((point,gripped) in pointers) {
        val x=point.x; val y=point.y
        val color=if(gripped) accent else INK
        if (gripped) {
            line(x,y,middle.x.toInt(),middle.y.toInt(),WHITE,3.5f)
            line(x,y,middle.x.toInt(),middle.y.toInt(),color,1.6f)
        }
        disk(x,y,30,color,45);disk(x,y,23,WHITE);disk(x,y,20,color)
        drawHand(x,y,25,WHITE,gripped)
    }
    if (pointers.isEmpty() && !ui.dragging && !done && !a.tipping && !a.blocked && !a.guided && !ui.live) {
        val q=p.project(body.world(V(.0,height*.8,.0)))
        disk(q.x.toInt(),q.y.toInt(),28,BLUE,62)
        disk(q.x.toInt(),q.y.toInt(),20,WHITE)
        drawHand(q.x.toInt(),q.y.toInt(),24,BLUE,false)
    }
    val cue=when {
        a.blocked -> "Movement blocked" to "Move away from the edge."
        done -> "Sofa delivered" to if (corner) "The sofa cleared the turn." else "The sofa is inside."
        a.demo && a.progress==0.0 -> "Pinch to grab" to "Simulated hand movement"
        a.demo || a.guided && a.progress>0 -> a.coach.cue(s,a.progress,false).let { it.title to it.detail }
        a.guided -> "Follow the route" to "Pinch or drag up to begin."
        a.tipping -> "Tilting the sofa" to "Checking overhead clearance."
        a.grips==2 -> "Turn with both hands" to "Twist to rotate the sofa."
        a.grips==1 -> "Move your hand" to "Open your fingers to release."
        ui.dragging -> "Slide the sofa" to "Release to leave it in place."
        ui.live -> "Pinch to grab" to "Touch thumb and index finger."
        a.useEnd && pose.tilt<1.0 -> "Move the sofa" to "Stand it upright before entry."
        else -> "Move the sofa" to "Drag or enable hand tracking."
    }
    val gap=a.free.gap
    val measure=if (gap<.1) "<0.1" else quantity(round(gap*10)/10)
    val x=p.w-438; val y=p.h-94
    val fg=if (a.blocked) 0xFFAA90 else if(done) 0x86F2CC else 0x9DCCFF
    floatBox(x,y,418,74,16,0x132F35)
    disk(x+35,y+37,21,fg)
    if (a.blocked || done) icon(if (done) Icon.CHECK else Icon.STOP,x+35,y+37,23,INK)
    else drawHand(x+35,y+37,24,INK,pressing)
    label(cue.first,x+68,y+26,17,WHITE)
    label(cue.second,x+68,y+49,14,0xD7EAE7,false)
    line(x+305,y+15,x+305,y+59,0x436064)
    label("$measure cm",x+361,y+26,17,if (gap<.1 || a.blocked) 0xFFA48C else if(gap<=2.01) 0xFFDA85 else WHITE,true,.5)
    label("Clearance",x+361,y+49,13,0xD7EAE7,false,.5)
}
