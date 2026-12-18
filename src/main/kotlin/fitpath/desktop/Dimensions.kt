package fitpath.desktop

import fitpath.Simulation
import java.awt.BasicStroke
import java.awt.Color
import java.awt.Graphics2D
import java.awt.Rectangle
import java.awt.geom.Line2D
import kotlin.math.*

/** A dimension line in viewport pixels, with the true size in sofa coordinates. */
internal data class DimensionLine(
    val a: V, val b: V, val normal: V, val sizeCm: Double, val caption: Rectangle
) {
    val offset = normal * (22 + 25 * abs(normal.x))
    val start = a + offset
    val end = b + offset
}

/** Prefer the near edge. Use the far edge if zoom, the door or a control obscures it. */
internal fun sofaDimensions(sim: Simulation, p: Projection, exclusions: List<Rectangle>): List<DimensionLine> {
    val pose = Transform(V(sim.offset,0.0,sim.z),sim.yaw)
    val viewport = Rectangle(6,6,p.w-12,p.h-12)
    val center = p.project(pose.world(V(0.0,40.0,0.0)))
    val halfWidth = Simulation.SOFA_WIDTH / 2
    val halfDepth = Simulation.SOFA_DEPTH / 2

    fun candidates(width: Boolean): List<DimensionLine> {
        val cm = if (width) Simulation.SOFA_WIDTH else Simulation.SOFA_DEPTH
        fun edge(side: Int, height: Double): Pair<V,V> {
            fun corner(sign: Int): V {
                val x = halfWidth * if (width) sign else side
                val z = halfDepth * if (width) side else sign
                return p.project(pose.world(V(x,height,z)))
            }
            return corner(-1) to corner(1)
        }
        return listOf(1,-1).flatMap { side ->
            // The outer silhouette is at the base on the near side and at the
            // top on the far side. Offset perpendicular to the projected edge.
            val (a,b) = listOf(edge(side,10.0),edge(side,80.0)).maxBy { (a,b) ->
                val d = b-a
                abs(d.x*(center.y-a.y)-d.y*(center.x-a.x)) / hypot(d.x,d.y).coerceAtLeast(.001)
            }
            val n = V(a.y-b.y,b.x-a.x,0.0).unit()
            val outward = if ((a-center).dot(n)>0) n else n * -1.0
            val line = DimensionLine(a,b,outward,cm,Rectangle())
            listOf(.5,.33,.67).map { t ->
                val mid = line.start*(1-t)+line.end*t
                val w = if (cm >= 100) 78 else 64
                line.copy(caption = Rectangle(mid.x.roundToInt()-w/2,mid.y.roundToInt()-15,w,30))
            }
        }
    }

    fun cost(line: DimensionLine): Double {
        val box = line.caption
        val segment = Line2D.Double(line.start.x,line.start.y,line.end.x,line.end.y)
        var score = -line.normal.y - .25*line.normal.x
        score += abs((line.start.x+line.end.x)*.5-box.centerX)*.05
        score += abs((line.start.y+line.end.y)*.5-box.centerY)*.05
        if(!viewport.contains(box)) score += 1000
        if (!viewport.contains(segment.p1) || !viewport.contains(segment.p2)) score += 5
        for (area in exclusions) {
            if (area.intersects(box)) score += 500
            if (segment.intersects(area)) score += 4
        }
        return score
    }

    val widths = candidates(true)
    val depths = candidates(false)
    val costs = (widths+depths).associateWith(::cost)
    return widths.flatMap { w -> depths.map { d -> listOf(w,d) } }.minBy { (w,d) ->
        costs.getValue(w) + costs.getValue(d) + if(w.caption.intersects(d.caption)) 2000 else 0
    }
}

internal fun Graphics2D.drawDimensions(lines: List<DimensionLine>) {
    fun segment(a:V,b:V,weight:Float,tint:Int) {
        color = Color(tint)
        stroke = BasicStroke(weight,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND)
        draw(Line2D.Double(a.x,a.y,b.x,b.y))
    }
    // Light keyline keeps the ends readable over the upholstery and the floor.
    for (tint in listOf(WHITE, INK)) {
        val extra = if(tint==WHITE) 2f else 0f
        for (r in lines) {
            segment(r.start,r.end,1.7f+extra,tint)
            for (pt in listOf(r.a,r.b)) {
                val tip = pt + r.offset
                segment(pt+r.normal*4.0,tip+r.normal*6.0,1.2f+extra,tint)
            }
        }
    }
    for (r in lines) {
        val box = r.caption
        floatBox(box.x,box.y,box.width,box.height,9)
        label("${quantity(r.sizeCm)} cm",box.centerX.toInt(),box.centerY.toInt(),15,INK,true,.5)
    }
}
