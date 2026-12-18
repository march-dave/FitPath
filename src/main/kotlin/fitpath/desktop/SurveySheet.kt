package fitpath.desktop

import fitpath.PivotSpec
import fitpath.Place
import fitpath.Point3
import java.awt.BasicStroke
import java.awt.Color
import java.awt.Graphics2D
import kotlin.math.min
import kotlin.math.roundToInt

internal data class SurveySpan(val field: Measure?, val a: Point3, val b: Point3) {
    fun matches(first: Point3, second: Point3) =
        (a == first && b == second) || (a == second && b == first)
}

internal enum class SurveySource(val title: String, val sample: PivotSpec? = null) {
    CURRENT("My plan"),
    STUDIO("Studio", PivotSpec(length=150.0, depth=72.0, height=78.0, hall=109.0, exitHall=96.0,
        door=85.0, cabinWidth=125.0, cabinDepth=160.0)),
    LOFT("Loft", PivotSpec(length=195.0, depth=84.0, height=92.0, hall=140.0, exitHall=128.0,
        door=105.0, cabinWidth=180.0, cabinDepth=215.0))
}

/**
 * Two example drawings, independent of the editable model. Both views of the
 * sofa use the same centimeter scale as the building, even after a resize.
 */
internal class SurveySheet(val source: SurveySource, place: Place, viewport: Projection) {
    private val sample = checkNotNull(source.sample)
    private val corner = place == Place.CORNER
    private val scale = min((viewport.w - 34.0) / 760, (viewport.h - 176.0) / 390).coerceAtLeast(.01)
    private val left = viewport.w / 2.0 - scale * 380
    private val top = viewport.h / 2.0 - scale * 195 - 5.0
    val projection = Projection(viewport.w, viewport.h, Camera(0.0, 90.0),
        Projection.Framing(V(380.0, 0.0, 195.0 + 5 / scale), viewport.w / scale,
            viewport.h / scale, Double.POSITIVE_INFINITY))

    private val doorCenter = if (corner) 42 + sample.hall/2 else 200.0
    private val sofaLeft = 532 - sample.length/2
    private val sofaRight = sofaLeft + sample.length
    private val front = 343.0 - sample.height
    private val back = 346.0 - sample.cabinDepth
    private val cabinLeft = 200 - sample.cabinWidth/2
    private val cabinRight = cabinLeft + sample.cabinWidth

    val spans = buildList {
        fun span(field: Measure, x: Double, y: Double, dx: Double, dy: Double) {
            add(SurveySpan(field, Point3(x, 0.0, y), Point3(x+dx, 0.0, y+dy)))
        }
        span(Measure.DOOR, doorCenter-sample.door/2, 346.0, sample.door, 0.0)
        if (corner) {
            span(Measure.HALL, 42.0, 266.0, sample.hall, 0.0)
            span(Measure.EXIT_HALL, 273.0, 74.0, 0.0, sample.exitHall)
        } else {
            span(Measure.WIDTH, cabinLeft, back+66, sample.cabinWidth, 0.0)
            span(Measure.CABIN, cabinRight, back, 0.0, sample.cabinDepth)
        }
        span(Measure.LENGTH, sofaLeft, 180.0, sample.length, 0.0)
        span(Measure.DEPTH, sofaRight, 76.0, 0.0, sample.depth)
        span(Measure.HEIGHT, sofaRight, front, 0.0, sample.height)
    }

    fun draw(g: Graphics2D) {
        val p = projection
        g.round(0, 0, p.w, p.h, 0, 0xE9F1EF)
        val grid = (20 * scale).roundToInt().coerceAtLeast(8)
        for (x in 0..p.w step grid) g.line(x, 0, x, p.h, 0xDFEAE7)
        for (y in 0..p.h step grid) g.line(0, y, p.w, y, 0xDFEAE7)
        val art = g.create() as Graphics2D
        art.translate(left, top)
        art.scale(scale, scale)
        with(art) {
            line(390, 6, 390, 380, 0xBED5D0, 1.4f)
            icon(if (corner) Icon.ROUTE else Icon.DOOR, 35, 24, 23, GREEN)
            label(if (corner) "L-shaped hall" else "Elevator", 56, 24, 18)
            icon(Icon.SOFA, 436, 24, 24, GREEN)
            label("Sofa", 458, 24, 18)
            label("Sample plan", 733, 24, 15, MUTED, true, 1.0)
            building()
            sofa()
            for ((m, a, b) in spans) {
                val x = a.x.roundToInt()
                val y = a.z.roundToInt()
                val mx = ((a.x+b.x)/2).roundToInt()
                val my = ((a.z+b.z)/2).roundToInt()
                color = Color(BLUE)
                stroke = BasicStroke(1.9f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND,
                    10f, floatArrayOf(4f,5f), 0f)
                drawLine(x,y,b.x.roundToInt(),b.z.roundToInt())
                when (m) {
                    Measure.HALL -> label("Entry hall", mx, my-21, 15, NAVY, true, .5)
                    Measure.EXIT_HALL -> label("Exit hall", x-17, my, 15, NAVY, true, 1.0)
                    Measure.WIDTH -> label("Width", mx, my-22, 15, NAVY, true, .5)
                    Measure.CABIN, Measure.DEPTH -> label("Depth", x+18, my, 15, NAVY)
                    Measure.LENGTH -> label("Length", mx, my+22, 15, NAVY, true, .5)
                    Measure.HEIGHT -> label("Height", x+18, my, 15, NAVY)
                    Measure.DOOR -> label("Door", mx, my+23, 15, NAVY, true, .5)
                    else -> Unit
                }
            }
        }
        art.dispose()
    }

    private fun Graphics2D.building() {
        val wall = 0x344E50
        val d = (doorCenter - sample.door/2).roundToInt()
        val e = (doorCenter + sample.door/2).roundToInt()
        if (corner) {
            val x = 42 + sample.hall.toInt()
            val y = 74 + sample.exitHall.toInt()
            round(42, 74, x-42, 272, 0, 0xFFFAF1)
            round(42, 74, 323, y-74, 0, 0xFFFAF1)
            round(32,64,333,10,0,wall)
            round(32,74,10,272,0,wall)
            round(x,y,365-x,10,0,wall)
            round(x,y,10,346-y,0,wall)
            icon(Icon.ARROW,336,(74+y)/2,25,0x77908A)
        } else {
            val x = cabinLeft.toInt()
            val y = back.toInt()
            val cw = sample.cabinWidth.toInt()
            round(x,y,cw,346-y,0,WHITE)
            round(x-10,y-10,cw+20,10,0,wall)
            round(x-10,y,10,346-y,0,wall)
            round(x+cw,y,10,346-y,0,wall)
            round(x+12,y+11,cw-24,5,2,0xC1CECE)
            for (i in 1..3) line(d,343+3*i,e,343+3*i,0xB6C5C8,1.5f)
        }
        round(22,346,d-22,10,0,wall)
        round(e,346,364-e,10,0,wall)
        round(d-7,346,7,10,0,0xC78242)
        round(e,346,7,10,0,0xC78242)
    }

    private fun Graphics2D.sofa() {
        val x = sofaLeft.roundToInt()
        val w = sample.length.toInt()
        val d = sample.depth.toInt()
        val y = front.toInt()
        val n = if (w > 165) 3 else 2
        val side = 0x135E5A
        val seat = 0x4C9A8E
        val backrest = 0x29847A
        // Plan and front elevations share armrest widths and seat divisions.
        round(x,76,w,d,9,side)
        round(x+8,y+12,w-16,316-y,8,side)
        round(x+4,302,w-8,23,5,side)
        for (i in 0 until n) {
            val edge = x+16+i*(w-32)/n
            val width = (i+1)*(w-32)/n-i*(w-32)/n-2
            round(edge,81,width,17,5,backrest)
            round(edge,100,width,d-27,5,seat)
            round(edge,y,width,304-y,7,backrest)
            round(edge,302,width,18,4,seat)
        }
        for (arm in listOf(x+3,x+w-14)) {
            round(arm,90,11,d-18,5,backrest)
            round(arm,284,11,41,5,backrest)
            round(arm,331,10,12,1,0x92582D)
        }
        round(x,320,w,13,4,side)
        label("Front", x, y-16, 13, MUTED)
        label("Top", x, 59, 13, MUTED)
    }
}
