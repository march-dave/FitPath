package fitpath.desktop

import fitpath.*
import java.awt.*
import kotlin.math.*

/** A cue is computed from the same route and pose used by the renderer, even when scrubbing. */
internal data class MoveCue(val title: String, val detail: String, val icon: Icon,
                            val stopped: Boolean=false, val complete: Boolean=false)

internal class MoveCoach(private val route: PivotRoute) {
    // The samples in a leg use easing. Locate the actual end of the leg so the
    // countdown is geometric, independent of clock speed or timeline direction.
    private val ends = mutableMapOf<Phase,PivotPose>()
    private fun endpoint(phase: Phase, at: Double): PivotPose = ends.getOrPut(phase) {
        var lo=at
        var hi=1.0
        repeat(35) {
            val t=(lo+hi)/2
            if (route.sample(t).phase==phase) lo=t else hi=t
        }
        route.sample(lo).pose
    }

    fun cue(s: PivotSpec, progress: Double, canSwitch: Boolean): MoveCue {
        val (now,phase)=route.sample(progress)
        if (progress>=1.0) {
            val reason=when (route.obstacle) {
                Obstacle.CORNER -> "Stop at the corner"
                Obstacle.HALL -> if(s.hall<=s.depth) "Entry hall too narrow" else "Exit hall too narrow"
                Obstacle.DOOR -> "Stop at the doorway"
                Obstacle.CABIN -> "Stop at the back wall"
                Obstacle.CEILING -> "Stop at the ceiling"
                null -> return MoveCue("Sofa delivered",if(s.place==Place.CORNER)
                    "The sofa cleared the turn." else "The entire sofa is inside.",Icon.CHECK,complete=true)
            }
            val hint=when {
                canSwitch && !s.upright -> "Back out and stand it upright."
                canSwitch -> "Back out and lay it flat."
                route.recommended!=null -> "Try the shorter sofa."
                else -> "Check the dimensions."
            }
            return MoveCue(reason,hint,Icon.STOP,stopped=true)
        }
        val target=endpoint(phase,progress)
        fun remaining(value: Double) = if (abs(value)<.5) "<1" else abs(value).roundToInt().toString()
        val move="${remaining(target.z-now.z)} cm"
        val corner=s.place==Place.CORNER
        // Never tell someone to push farther toward a known collision.
        if (route.obstacle!=null && phase==route.sample(1.0).phase) {
            val title=when (route.obstacle) {
                Obstacle.CORNER -> "Turn blocked"
                Obstacle.CABIN -> "Cabin too short"
                Obstacle.HALL -> "Hall too narrow"
                Obstacle.DOOR -> "Doorway blocked"
                Obstacle.CEILING -> "Ceiling too low"
            }
            return MoveCue(title,"Previewing the contact point.",Icon.ALERT,stopped=true)
        }
        return when (phase) {
            Phase.RETURN -> MoveCue("Back out of the "+if(corner) "hall" else "cabin",
                if(s.upright) "Make room to lift the sofa." else "Make room to lower the sofa.",Icon.UNDO)
            Phase.LIFT -> MoveCue("Lift ${remaining(target.tilt-now.tilt)}° more",
                "Stand the sofa on one end.",Icon.SOFA)
            Phase.ENTER -> MoveCue("Move forward $move","Center it in the doorway.",Icon.DOOR)
            Phase.ALIGN -> MoveCue("Move forward $move",
                if (target.x < now.x-.5) "Shift left ${remaining(now.x-target.x)} cm as you go."
                else "Line up with the outer wall.",Icon.ROUTE)
            Phase.TURN -> MoveCue("Turn right ${remaining(target.turn-now.turn)}°",
                "Follow the curve around the wall.",Icon.ROTATE)
            Phase.EXIT -> MoveCue("Move right ${remaining(target.x-now.x)} cm","Center it in the exit hall.",Icon.ARROW)
            Phase.PARK -> MoveCue("Move forward $move","Center it inside the cabin.",Icon.ARROW)
        }
    }
}

internal fun coachBounds(w:Int,h:Int) = Rectangle(w-444,h-92,424,72)

internal fun Graphics2D.drawCoach(app: PivotStudio, w: Int, h: Int) {
    val r=coachBounds(w,h)
    val cue=app.coach.cue(app.spec,app.progress,app.canSwitch)
    val gap=clearanceCm(app.spec,app.frame.pose)
    val hue=when {
        cue.stopped -> 0xFFA48C
        cue.complete -> 0x86F2CC
        else -> 0x9DCCFF
    }
    val metric=when {
        gap<=0 -> "0"
        gap<.1 -> "<0.1"
        else -> quantity(round(gap*10)/10)
    }
    val x=r.x
    val y=r.y
    floatBox(x,y,r.width,r.height,16,0x132F35)
    disk(x+35,y+36,21,hue)
    icon(cue.icon,x+35,y+36,24,INK)
    label(cue.title,x+69,y+25,17,WHITE)
    label(cue.detail,x+69,y+48,14,0xD7EAE7,false)
    line(x+312,y+14,x+312,y+58,0x436064)
    label("$metric cm",x+368,y+25,17,if(gap==0.0) 0xFFA48C else if (gap<=2.01) 0xFFDA85 else WHITE,true,.5)
    label("Clearance",x+368,y+48,13,0xD7EAE7,false,.5)
}
