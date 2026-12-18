package fitpath.desktop

import java.awt.image.BufferedImage
import fitpath.PivotPose
import fitpath.PivotSpec
import fitpath.Place
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlanRulerTest {
    private val ruler = PlanRuler()
    private val p = Projection(1000, 1000, Camera(0.0, 90.0),
        Projection.Framing(V(0.0, 0.0, 200.0), 1000.0, 1000.0, Double.POSITIVE_INFINITY))
    private val spec = PivotSpec()
    private val home = PivotPose(-57.5, 450.0)

    @Test fun snapPreviewConfirmationAndNewMeasurement() {
        ruler.click(400, 611, p, spec, home)
        assertNull(ruler.distance)
        ruler.move(489, 617, p, spec, home)
        assertEquals(90.0, checkNotNull(ruler.distance), 1e-9)
        ruler.move(-1, -1, p, spec, home)
        assertNull(ruler.distance)
        ruler.click(489, 617, p, spec, home)
        ruler.move(300, 300, p, spec, home)
        assertEquals(90.0, checkNotNull(ruler.distance), 1e-9)
        ruler.click(385, 442, p, spec, home)
        assertNull(ruler.distance)
        ruler.click(500, 442, p, spec, home)
        assertEquals(115.0, checkNotNull(ruler.distance), 1e-9)
        ruler.click(673, 186, p, spec, home)
        ruler.click(669, 304, p, spec, home)
        assertEquals(115.0, checkNotNull(ruler.distance), 1e-9)
        ruler.reset()
        assertNull(ruler.distance)
    }

    @Test fun freePointsUseTheFloorScaleAtAnyBearing() {
        val rotated = Projection(800, 800, Camera(27.0, 90.0),
            Projection.Framing(ZERO, 400.0, 400.0, Double.POSITIVE_INFINITY))
        ruler.click(670, 650, rotated, spec, home)
        ruler.click(730, 730, rotated, spec, home)
        assertEquals(50.0, checkNotNull(ruler.distance), 1e-8)
    }

    @Test fun cabinEdgesAndEffectiveOpening() {
        val cabin = PivotSpec(place = Place.ELEVATOR, cabinWidth = 113.0, cabinDepth = 175.0, door = 120.0)
        fun click(x: Int, y: Int) = ruler.click(x, y, p, cabin, home)
        click(441, 124)
        click(555, 126)
        assertEquals(113.0, checkNotNull(ruler.distance), 1e-9)
        click(444, 122)
        click(445, 300)
        assertEquals(175.0, checkNotNull(ruler.distance), 1e-9)
        click(443, 311)
        click(556, 309)
        assertEquals(113.0, checkNotNull(ruler.distance), 1e-9)
    }

    @Test fun rolledAndRotatedSofaUsesItsActualPlanFootprint() {
        val pose = PivotPose(120.0, 400.0, 30.0, 60.0)
        val a = Math.toRadians(pose.turn)
        val tilt = Math.toRadians(pose.tilt)
        val span = spec.length * cos(tilt) + spec.height * sin(tilt)
        fun pick(along: Double, across: Double) {
            val x = pose.x + along * sin(a) + across * cos(a)
            val z = pose.z - along * cos(a) + across * sin(a)
            ruler.click(500 + x.roundToInt(), 300 + z.roundToInt(), p, spec, pose)
        }
        pick(-span / 2, -40.0)
        pick(span / 2, -40.0)
        assertEquals(span, checkNotNull(ruler.distance), 1e-8)
        pick(span / 2, -40.0)
        pick(span / 2, 40.0)
        assertEquals(80.0, checkNotNull(ruler.distance), 1e-8)
    }

    private val canvas = BufferedImage(1000, 1000, BufferedImage.TYPE_INT_RGB)
    private fun click(x:Int, y:Int, viewport:Projection=p, model:PivotSpec=spec) {
        val g = canvas.createGraphics()
        try { ruler.draw(g, viewport, model, home) } finally { g.dispose() }
        ruler.click(x, y, viewport, model, home)
    }

    @Test fun loftEntryUpdatesOnlyAfterExplicitApplyAndKeepsTheSample() {
        val stage = Projection(890,662,Camera(0.0,90.0))
        var model = spec
        ruler.onApply = { field, cm -> model = field.update(model,cm) }
        click(825,40,stage)
        assertEquals(SurveySource.LOFT,ruler.source)
        click(64,406,stage)
        click(222,406,stage)
        assertEquals(Measure.HALL,ruler.field)
        assertEquals(140.0,ruler.distance!!,1e-9)
        assertEquals(spec,model)
        click(625,618,stage)
        assertEquals(spec.copy(hall=140.0),model)
        assertEquals(Measure.HALL,ruler.lastApplied)
        assertEquals(SurveySource.LOFT,ruler.source)
        // Select the next pair in reverse order and apply without reopening.
        click(325,334,stage,model)
        click(325,190,stage,model)
        assertEquals(Measure.EXIT_HALL,ruler.field)
        click(625,618,stage,model)
        assertEquals(spec.copy(hall=140.0,exitHall=128.0),model)
        click(740,40,stage,model)
        assertEquals(SurveySource.STUDIO,ruler.source)
        assertNull(ruler.distance)
        assertNull(ruler.field)
    }

    @Test fun allSpansInBothSamplePlansAreMeasurableAtSmallWindowSize() {
        val stage = Projection(632,510,Camera(0.0,90.0))
        for (source in listOf(SurveySource.STUDIO,SurveySource.LOFT)) {
            for (place in Place.entries) {
                val model = spec.copy(place=place)
                val sample = SurveySheet(source,place,stage)
                fun select(q: fitpath.Point3) {
                    val px = sample.projection.project(V(q.x,q.y,q.z))
                    click(px.x.roundToInt(),px.y.roundToInt(),stage,model)
                }
                ruler.reset()
                click(if (source == SurveySource.STUDIO) 482 else 567,40,stage,model)
                assertEquals(6,sample.spans.size)
                for (span in sample.spans) {
                    select(span.a)
                    select(span.b)
                    assertEquals(span.field,ruler.field)
                    val expected = checkNotNull(span.field).read(checkNotNull(source.sample))
                    assertEquals(expected.toDouble(),checkNotNull(ruler.distance),1e-8)
                }
            }
        }
    }

    @Test fun freeMeasurementRequiresAFieldAndCannotBeClampedSilently() {
        var model = spec
        ruler.onApply = { field, cm -> model = field.update(model,cm) }
        click(130,350)
        click(280,350)
        assertEquals(150.0,ruler.distance!!,1e-8)
        assertNull(ruler.field)
        click(681,956) // No field
        assertEquals(spec,model)
        click(424,956)
        click(424,720) // Door allows at most 120 cm
        assertEquals(Measure.DOOR,ruler.field)
        click(681,956)
        assertEquals(spec,model)
        click(424,956)
        click(424,828) // Sofa length
        assertEquals(Measure.LENGTH,ruler.field)
        click(681,956)
        assertEquals(spec.copy(length=150.0),model)
        assertEquals(Measure.LENGTH,ruler.lastApplied)
        assertNull(ruler.distance)
    }

    @Test fun myPlanUsesIndependentHallWidthsAndIgnoresTheThirdPointUntilClicked() {
        val unequal = spec.copy(hall=142.0,exitHall=99.0)
        click(358,442,p,unequal)
        click(500,442,p,unequal)
        assertEquals(Measure.HALL,ruler.field)
        assertEquals(142.0,checkNotNull(ruler.distance),1e-8)
        ruler.move(669,201,p,unequal,home)
        assertEquals(142.0,checkNotNull(ruler.distance),1e-8)
        click(669,201,p,unequal)
        click(669,300,p,unequal)
        assertEquals(Measure.EXIT_HALL,ruler.field)
        assertEquals(99.0,checkNotNull(ruler.distance),1e-8)
    }
}
