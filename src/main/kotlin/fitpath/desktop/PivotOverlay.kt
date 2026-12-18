package fitpath.desktop

import fitpath.*
import java.awt.*
import java.awt.geom.*
import kotlin.math.*

internal fun Graphics2D.pivotOverlay(app: PivotStudio,p: Projection): Shape {
    val s = app.spec
    val pose = app.frame.pose
    val route = app.route
    val corner = app.corner
    val scene = if (corner) -s.hall/2 else 0.0
    val doorZ = if(corner) 315.0 else 10.0
    val clear = if(corner) min(s.hall,s.door) else min(s.cabinWidth,s.door)
    val tilt = Math.toRadians(pose.tilt)
    val length = cos(tilt)*s.length+sin(tilt)*s.height
    val high = sin(tilt)*s.length+cos(tilt)*s.height
    val sofa = Transform(V(pose.x,0.0,pose.z),90.0-pose.turn)
    val hull = Area()
    val ends = listOf(-1,1).flatMap { a -> listOf(-1,1).map { b -> a to b } }
    val corners = ends.flatMap { (a,b) -> listOf(.0,high).map { y ->
        p.project(sofa.world(V(a*length/2,y,b*s.depth/2))) } }
    // Project a generous grab region so the armrests remain easy to grab in plan view.
    val footprint=corners.map { it.x }.minOrNull() ?: 0.0
    val top=corners.minOf { it.y }
    hull.add(Area(Rectangle2D.Double(footprint-8,top-8,corners.maxOf { it.x }-footprint+16,
        corners.maxOf { it.y }-top+16)))
    val banned=mutableListOf(
        Rectangle(10,9,330,65),Rectangle(p.w-162,9,154,65)
    )
    if (app.ghost) banned += coachBounds(p.w,p.h)
    fun visible(r:Rectangle) = r.x>=6 && r.y>=5 && r.maxX<p.w-5 && r.maxY<p.h-5 && banned.none { it.intersects(r) }
    fun world(x:Double,z:Double,y:Double=1.0)=p.project(V(x,y,z))
    if (app.ghost) {
        var prev:V?=null
        val returning=app.frame.phase==Phase.RETURN
        for (i in 0..300) {
            val t=i/300.0
            val sample=route.sample(t)
            // The retreat and re-entry share a centerline, so only show one path.
            if (returning!=(sample.phase==Phase.RETURN)) continue
            val q=sample.pose
            val xy=world(q.x,q.z)
            val prior=prev
            if (prior!=null && hypot(xy.x-prior.x,xy.y-prior.y)<16) continue
            prev=xy
            if (hull.contains(xy.x,xy.y)) continue
            val x=xy.x.roundToInt()
            val y=xy.y.roundToInt()
            if (x in 0..p.w && y in 0..p.h) {
                disk(x,y,4,WHITE,190)
                disk(x,y,3,if (t<app.progress) GREEN else BLUE,220)
            }
        }
    }
    fun marker(x:Int,y:Int,tint:Int) {
        disk(x,y,6,WHITE)
        disk(x,y,4,tint)
    }
    fun width(a:V,b:V,text:String) {
        val cx=((a.x+b.x)/2).roundToInt()
        val cy=((a.y+b.y)/2).roundToInt()
        val half=getFontMetrics(uiFont(14)).stringWidth(text)/2+12
        val label=Rectangle(cx-half,cy-15,half*2,30)
        if (!visible(label) || hull.intersects(label) || min(a.y,b.y)<3 || max(a.y,b.y)>p.h-4) return
        val x1=a.x.roundToInt(); val x2=b.x.roundToInt()
        val y1=a.y.roundToInt(); val y2=b.y.roundToInt()
        line(x1,y1,x2,y2,WHITE,4f)
        line(x1,y1,x2,y2,GREEN,2f)
        marker(x1,y1,GREEN); marker(x2,y2,GREEN)
        floatBox(label.x,label.y,label.width,label.height,9,GREEN)
        label(text,cx,cy,14,WHITE,true,.5)
        banned+=label
    }
    val y=if(app.plan) 14.0 else 77.0
    width(world(scene-clear/2,doorZ,y),world(scene+clear/2,doorZ,y),"${quantity(clear)} cm")
    if(corner) {
        val hall="${quantity(s.hall)} cm"
        width(world(-s.hall,142.0,24.0),world(0.0,142.0,24.0),hall)
        width(world(169.0,-s.exitHall,28.0),world(169.0,0.0,28.0),"${quantity(s.exitHall)} cm")
    } else {
        width(world(-s.cabinWidth/2,-s.cabinDepth,110.0),
            world(s.cabinWidth/2,-s.cabinDepth,110.0),"${quantity(s.cabinWidth)} cm")
    }
    val obstacle=route.obstacle
    if (app.progress>=1 && obstacle!=null) {
        val (pin,text)=when(obstacle) {
            Obstacle.CORNER -> world(4.0,4.0,if(app.plan) 12.0 else 29.0) to "Corner contact"
            Obstacle.HALL -> if (s.depth < clear) world(4.0,4.0,if(app.plan) 12.0 else 29.0) to "Exit too narrow"
                else world(scene+clear/2,doorZ,y) to "Entry too narrow"
            Obstacle.CABIN -> world(0.0,-s.cabinDepth,min(100.0,high)) to "Back wall"
            Obstacle.CEILING -> world(scene,pose.z-(s.length*cos(tilt)-s.height*sin(tilt))/2,260.0) to "Ceiling contact"
            else -> if(s.upright && s.length>=210 && s.depth<clear)
                world(scene,doorZ,210.0) to "Height limit"
                else world(scene+clear/2,doorZ,y) to "Width limit"
        }
        val x=pin.x.roundToInt()
        val y0=pin.y.roundToInt()
        val boxW=getFontMetrics(uiFont(14)).stringWidth(text)+30
        val candidates=listOf(83 to 76,65 to -76,-boxW-70 to 70,-boxW-70 to -75,56 to 40)
        val r=candidates.map { (dx,dy)->Rectangle(x+dx,y0+dy-16,boxW,32) }.firstOrNull { visible(it) }
        if (r!=null) {
            val tx=if(r.x>x) r.x+6 else r.x+boxW-6
            val ty=r.y+16
            line(x,y0,tx,ty,WHITE,5f)
            line(x,y0,tx,ty,0xC43C26,2f)
            floatBox(r.x,r.y,r.width,r.height,10,0xB73120)
            label(text,r.x+boxW/2,ty,14,WHITE,true,.5)
        }
        disk(x,y0,17,0xF43E29,72)
        disk(x,y0,10,WHITE)
        disk(x,y0,7,0xD33824)
        disk(x,y0,3,WHITE)
    }
    hull.transform(AffineTransform.getTranslateInstance(0.0,HEADER.toDouble()))
    return hull
}
