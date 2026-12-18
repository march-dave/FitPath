package fitpath.desktop

import fitpath.*
import java.awt.*
import java.awt.geom.*
import kotlin.math.*

internal const val BLUE = 0x185BC9
internal const val NAVY = 0x103E8B
internal const val ICE = 0xEAF3FF
internal const val SKY = 0x89DAFF

internal val Leg.action: String get() = when(move) {
    Move.BACK -> "Pull back"
    Move.CENTER -> if (end.x < start.x) "Shift left" else "Shift right"
    Move.TURN -> "Turn sideways"
    Move.PUSH -> "Push through"
}
internal val Leg.amount: String get() = if (move == Move.TURN) "to ${quantity(end.yaw)}°"
    else "${quantity(distance)} cm"

internal fun GuidedRoute.instruction(): String {
    if (done) return "Passed through. Replay or exit the guide."
    val step = current
    if (playing) return "Step ${index+1} of ${steps.size}   ·   ${step.action} ${step.amount}"
    return when (step.move) {
        Move.BACK -> "Drag the sofa down to clear the frame"
        Move.CENTER -> if (step.end.x < step.start.x) "Drag the sofa left to center it"
            else "Drag the sofa right to center it"
        Move.TURN -> "Drag the sofa right to turn it to ${quantity(plan.yaw)}°"
        Move.PUSH -> "Drag the sofa up through the door"
    }
}

/** A live, orthographic inset makes the clearance legible beside the perspective view. */
internal fun Graphics2D.routeMap(sim: Simulation, route: GuidedRoute, w: Int, h: Int) {
    smooth()
    val bg = 0x112C43
    round(0,0,w,h,15,bg)
    clip(RoundRectangle2D.Double(0.0,0.0,w.toDouble(),h.toDouble(),30.0,30.0))
    val mid = (w*.47).toInt()
    val cx = mid/2+2
    val cz = h/2
    val scale = min((mid-10)/318.0,(h-12)/486.0)
    // A dotted plan and the real 15 cm wall, drawn to the same scale as the sofa.
    for (i in -8..8) for (j in -10..10)
        disk(cx+i*12,cz+j*12,1,0x99C9E7,43)
    val map = create(0,0,mid,h) as Graphics2D
    map.translate(cx,cz)
    map.scale(scale,scale)
    map.color = Color(0xA7C6D9)
    for (sign in listOf(-1,1)) {
        val x = if (sign < 0) -300.0 else sim.width/2
        map.fill(Rectangle2D.Double(x,-7.5,300-sim.width/2,15.0))
    }
    fun outline(x:Double,z:Double,degrees:Double,actual:Boolean) {
        val s = map.create() as Graphics2D
        s.translate(x,z)
        s.rotate(-Math.toRadians(degrees))
        val block = RoundRectangle2D.Double(-90.0,-40.0,180.0,80.0,14.0,14.0)
        if (actual) {
            s.color = Color(if (route.done) 0x6DE9BA else 0x38C7AF)
            s.fill(block)
            s.color = Color(0x116461)
            s.stroke=BasicStroke(3f)
            s.drawLine(-72,-20,72,-20)
            s.drawLine(-72,-20,-72,39)
            s.drawLine(72,-20,72,39)
            s.drawLine(0,-20,0,39)
        } else {
            s.color = Color(86,181,255,66)
            s.fill(block)
            s.stroke = BasicStroke(4.4f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND,1f,floatArrayOf(9f,9f),0f)
            s.color = Color(SKY)
            s.draw(block)
        }
        s.dispose()
    }
    map.color = Color(0x78CBFF)
    map.stroke=BasicStroke(4f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND,1f,floatArrayOf(5f,12f),0f)
    map.drawLine(0,110,0,-167)
    map.fillPolygon(intArrayOf(-14,0,14,0),intArrayOf(-153,-182,-153,-158),4)
    outline(sim.offset,sim.z,sim.yaw,true)
    route.target?.let { outline(it.x,it.z,it.yaw,false) }
    map.dispose()
    val px = mid+10
    round(mid,12,w-mid,h-24,0,bg)
    label("Current width",px,h*20/100,13,0xC4DBED,false)
    label("${quantity(sim.fit.projectedWidthCm)} cm",px,h*39/100,21,WHITE)
    line(px,h*54/100,w-18,h*54/100,0x31516A)
    label("Target width",px,h*68/100,13,0xC4DBED,false)
    val target = doorwayClearance(sim.width,Simulation.SOFA_WIDTH,Simulation.SOFA_DEPTH,route.plan.yaw,route.plan.offset)
    label("${quantity(target.projectedWidthCm)} cm",px,h*85/100,20,SKY)
}

/** A projected motion arrow anchored to the working side of the sofa. */
internal fun Graphics2D.drawManeuver(route: GuidedRoute,p: Projection,sim: Simulation) {
    val leg = route.current
    val side = if (sim.offset>0) -1 else 1
    val points = (0..28).map { i ->
        val t = i/28.0
        val v = when (leg.move) {
            Move.BACK -> V(sim.offset+side*127,27.0,leg.start.z-12+max(77.0,leg.distance+16)*t)
            Move.CENTER -> V(if(leg.end.x<leg.start.x) 46-92*t else -46+92*t,25.0,sim.z+117)
            Move.TURN -> {
                val a = Math.toRadians(4.0 + t*81.0)
                V(125*sin(a),24.0,sim.z+125*cos(a))
            }
            Move.PUSH -> V(sim.offset+77,16.0,128-93*t)
        }
        p.project(v)
    }
    val path = Path2D.Double()
    path.moveTo(points.first().x,points.first().y)
    for (v in points.drop(1)) path.lineTo(v.x,v.y)
    val tip = points.last()
    val tail = points[points.size-4]
    val a = atan2(tip.y-tail.y,tip.x-tail.x)
    for (d in listOf(-.68,.68)) {
        path.moveTo(tip.x,tip.y)
        path.lineTo(tip.x-16*cos(a+d),tip.y-16*sin(a+d))
    }
    for ((rgb,size) in listOf(WHITE to 10f,BLUE to 5.5f)) {
        color = Color(rgb)
        stroke = BasicStroke(size,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND)
        draw(path)
    }
    // The label follows the projected arrow and reports live progress.
    val value = when (leg.move) {
        Move.TURN -> "${sim.yaw.roundToInt()}°"
        Move.BACK -> "${ceil(abs(leg.end.z-sim.z)).toInt()} cm"
        Move.CENTER -> "${ceil(abs(leg.end.x-sim.offset)).toInt()} cm"
        Move.PUSH -> return
    }
    val width = getFontMetrics(uiFont(15)).stringWidth(value)+24
    val start = points.first()
    val at = when (leg.move) {
        Move.CENTER -> V(tip.x+sign(tip.x-start.x)*(width/2+18),tip.y,0.0)
        Move.BACK -> V((start.x+tip.x)/2+side*(width/2+24),(start.y+tip.y)/2,0.0)
        else -> V(tip.x+width/2+16,tip.y-5,0.0)
    }
    if (at.x-width/2 < 7 || at.x+width/2 > p.w-7 || at.y !in 84.0..(p.h-88.0)) return
    val x = at.x.roundToInt()
    val y = at.y.roundToInt()
    floatBox(x-width/2,y-15,width,30,10,BLUE)
    label(value,x,y,15,WHITE,true,.5)
}
