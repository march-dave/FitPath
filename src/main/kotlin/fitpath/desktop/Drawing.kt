package fitpath.desktop

import java.awt.*
import java.awt.geom.*
import java.awt.image.BufferedImage
import kotlin.math.*

internal const val INK = 0x182F30
internal const val MUTED = 0x586D6C
internal const val LINE = 0xDFE7E5
internal const val PAPER = 0xF4F7F6
internal const val GREEN = 0x006F63
internal const val MINT = 0xE1F3EE
internal const val WHITE = 0xFFFFFF

internal enum class Icon { CUBE, PLAN, UNDO, HELP, SOFA, ROTATE, OFFSET, DOOR, ARROW, RULER, CHECK, STOP, ALERT, MOUSE, PLUS, MINUS, CLOSE, ROUTE, PLAY, PAUSE }
internal enum class Control {
    AUTO, LEFT, RIGHT, ROTATE, OFFSET, ZERO, TIGHT, NINETY, CENTER, CLEAR, RESET,
    PERSPECTIVE, TOP, PLUS, MINUS, HELP, DISMISS, SCENE, SOFA, GUIDE, TIMELINE, CORNER, ELEVATOR, HANDS
}
internal data class Hit(val action: Control, val shape: Shape)

internal fun Graphics2D.smooth() {
    setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON)
    setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
    setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS,RenderingHints.VALUE_FRACTIONALMETRICS_ON)
    setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR)
}

internal fun Graphics2D.round(x:Int,y:Int,w:Int,h:Int,r:Int,color:Int,alpha:Int=255) {
    this.color = Color(color or (alpha shl 24), true)
    fillRoundRect(x,y,w,h,r*2,r*2)
}

internal fun Graphics2D.floatBox(x:Int,y:Int,w:Int,h:Int,r:Int,fill:Int=WHITE) {
    for (i in 1..7) round(x-i,y-i+3,w+i*2,h+i*2,r+i,INK,if(i<3)10 else 4)
    round(x,y,w,h,r,fill)
}

internal fun Graphics2D.line(x:Int,y:Int,endX:Int,endY:Int,tint:Int,weight:Float=1f) {
    color = Color(tint)
    stroke = BasicStroke(weight,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND)
    drawLine(x,y,endX,endY)
}

internal fun Graphics2D.disk(x:Int,y:Int,r:Int,tint:Int,alpha:Int=255) {
    color = Color(tint or (alpha shl 24),true)
    fillOval(x-r,y-r,2*r,2*r)
}

private val fonts = GraphicsEnvironment.getLocalGraphicsEnvironment().availableFontFamilyNames.toSet()
private val family = if ("Avenir Next" in fonts) "Avenir Next" else Font.SANS_SERIF
private val cache = mutableMapOf<Pair<Int,Boolean>,Font>()

internal fun uiFont(size:Int,bold:Boolean=true):Font =
    cache.getOrPut(size to bold) {
        Font(family, if (bold) Font.BOLD else Font.PLAIN, size)
    }

internal fun Graphics2D.label(s:String,x:Int,y:Int,size:Int,tint:Int=INK,bold:Boolean=true,align:Double=0.0) {
    color = Color(tint)
    font = uiFont(size,bold)
    val m = fontMetrics
    val base = y + (m.ascent-m.descent)*.5
    drawString(s,(x-align*m.getStringBounds(s,this).width).toFloat(),base.toFloat())
}

internal fun Graphics2D.icon(kind:Icon,x:Int,y:Int,size:Int,tint:Int=INK) {
    val g = create() as Graphics2D
    g.translate(x.toDouble()-size*.5, y.toDouble()-size*.5)
    g.scale(size/24.0,size/24.0)
    g.stroke = BasicStroke(1.8f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND)
    g.color = Color(tint)
    fun path(vararg points:Int) {
        val p = Path2D.Double()
        p.moveTo(points[0].toDouble(),points[1].toDouble())
        for (i in 2 until points.size step 2) p.lineTo(points[i].toDouble(),points[i+1].toDouble())
        g.draw(p)
    }
    when(kind) {
        Icon.CUBE -> {
            path(12,2,21,7,21,17,12,22,3,17,3,7,12,2)
            path(3,7,12,12,21,7); path(12,12,12,22)
        }
        Icon.PLAN -> {
            g.drawRoundRect(3,3,18,18,3,3)
            path(3,10,10,10,10,3); path(14,21,14,15,21,15)
        }
        Icon.UNDO -> { g.drawArc(4,4,16,16,-135,281); path(3,4,3,10,9,10) }
        Icon.HELP -> {
            g.drawOval(2,2,20,20)
            g.drawArc(9,6,6,6,-65,231); path(13,12,12,13,12,14)
            g.fillOval(11,16,2,2)
        }
        Icon.SOFA -> {
            path(5,10,5,7,7,5,17,5,19,7,19,10)
            g.drawRoundRect(2,10,4,8,3,3); g.drawRoundRect(18,10,4,8,3,3)
            path(6,14,18,14); path(4,18,20,18); path(5,18,5,20); path(19,18,19,20)
        }
        Icon.ROTATE -> { g.drawArc(2,6,20,12,78,289); path(12,3,16,6,12,10) }
        Icon.OFFSET -> { path(3,12,21,12); path(7,8,3,12,7,16); path(17,8,21,12,17,16) }
        Icon.DOOR -> { path(3,21,21,21); path(5,21,5,3,19,3,19,21); path(15,12,16,12) }
        Icon.ARROW -> { path(4,12,20,12); path(13,5,20,12,13,19) }
        Icon.RULER -> {
            g.rotate(-PI/4,12.0,12.0)
            g.drawRoundRect(1,7,22,10,2,2)
            for (i in 5..19 step 4) path(i,7,i,10)
        }
        Icon.CHECK -> path(4,12,10,18,20,6)
        Icon.STOP -> { g.drawOval(2,2,20,20); path(5,19,19,5) }
        Icon.ALERT -> { path(12,3,22,20,2,20,12,3); path(12,9,12,13); g.fillOval(11,15,2,2) }
        Icon.MOUSE -> { g.drawRoundRect(5,2,14,20,14,14); path(12,6,12,10) }
        Icon.PLUS -> { path(4,12,20,12); path(12,4,12,20) }
        Icon.MINUS -> path(4,12,20,12)
        Icon.ROUTE -> {
            g.drawOval(2,15,6,6)
            g.drawOval(16,3,6,6)
            val route = Path2D.Double()
            route.moveTo(8.0,18.0)
            route.lineTo(16.0,18.0)
            route.curveTo(21.0,18.0,21.0,12.0,16.0,12.0)
            route.lineTo(8.0,12.0)
            route.curveTo(3.0,12.0,3.0,6.0,8.0,6.0)
            route.lineTo(16.0,6.0)
            g.draw(route)
        }
        Icon.PLAY -> g.fillPolygon(intArrayOf(6,20,6),intArrayOf(3,12,21),3)
        Icon.PAUSE -> { g.fillRoundRect(5,4,5,16,2,2); g.fillRoundRect(14,4,5,16,2,2) }
        Icon.CLOSE -> { path(6,6,18,18); path(6,18,18,6) }
    }
    g.dispose()
}

internal fun Graphics2D.brand(x:Int,y:Int,size:Int) {
    val g = create() as Graphics2D
    g.translate(x,y)
    g.scale(size/40.0,size/40.0)
    g.round(0,0,40,40,11,GREEN)
    g.color = Color(WHITE)
    g.fillPolygon(intArrayOf(9,23,23,14,14,9),intArrayOf(11,7,12,15,31,33),6)
    g.color = Color(0xA6F2CE)
    g.fillPolygon(intArrayOf(18,31,31,26,26,18),intArrayOf(18,14,29,31,21,23),6)
    g.dispose()
}

fun appIcon(): BufferedImage = BufferedImage(512,512,BufferedImage.TYPE_INT_ARGB).also {
    with(it.createGraphics()) { smooth(); brand(26,26,460); dispose() }
}
