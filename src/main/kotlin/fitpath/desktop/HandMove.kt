package fitpath.desktop

import fitpath.*
import kotlin.math.*

/** A pinch can be released and re-grabbed at any point. No camera-space
 * position is interpreted as depth or an absolute distance in the room. */
internal class HandMove(val spec:PivotSpec) {
    val free=FreeMove(spec)
    val pose get()=free.pose
    val corner get()=spec.place==Place.CORNER
    private val flat=solve(spec.copy(upright=false))
    private val upright=solve(spec.copy(upright=true))
    val useEnd=!flat.fits && upright.fits
    val path=if (useEnd) upright else flat
    val coach=MoveCoach(path)
    private val tracker=GripTracker()
    var motion=GripMotion(emptyList(), emptyList())
        private set
    val grips get()=motion.held.count { it }
    var guided=false
        private set
    var progress=0.0
        private set
    var blocked=false
        private set
    var tipping=false
        private set
    private var tiltTarget=0.0
    val willLift get()=if(tipping || pose.tilt>0 && pose.tilt<90) tiltTarget==0.0 else pose.tilt==0.0
    var demo=false
        private set
    private var elapsed=0.0
    val runTime=if(corner) 11.0 else 7.5
    val demoPhase get()=path.sample(progress).phase

    fun release() {
        tracker.reset()
        motion=GripMotion(emptyList(),emptyList())
    }
    fun reset(assist:Boolean=guided) {
        free.reset()
        guided=assist
        blocked=false
        progress=0.0
        tipping=false
        demo=false
        elapsed=0.0
        release()
    }
    fun simulate() {
        reset(false)
        demo=true
    }
    fun cancel() {
        demo=false
        tipping=false
        release()
    }
    fun tilt() {
        if (demo || guided) return
        tiltTarget=if (willLift) 90.0 else 0.0
        tipping=true
        release()
    }
    fun tick(seconds:Double) {
        if (demo) {
            elapsed+=seconds
            // A visual tutorial driven by the collision-tested route. The
            // displayed pinch cursors are illustrations, never camera input.
            follow(((elapsed-.9)/(runTime-1.9)).coerceIn(.0,1.0))
            if (elapsed>=runTime || blocked) demo=false
        } else if (tipping) {
            val delta=tiltTarget-pose.tilt
            val change=sign(delta)*min(abs(delta),85.0*seconds)
            blocked=free.moveTo(pose.copy(tilt=pose.tilt+change))
            if (abs(tiltTarget-pose.tilt)<1e-7 || blocked) tipping=false
        }
    }
    private fun follow(to:Double) {
        val destination=when {
            to<1e-9 -> 0.0
            to>1-1e-9 -> 1.0
            else -> to
        }
        val step=destination-progress
        if (step==0.0) return
        val count=ceil(abs(step)*640).toInt()
        val start=progress
        for(i in 1..count) {
            val t=if (i==count) destination else start+step*i/count
            blocked=free.moveTo(path.sample(t).pose)
            progress=t
            if(blocked) break
        }
    }
    fun observe(points:List<HandPoints>,time:Long,view:Projection) {
        if (demo) return
        motion=tracker.update(points,time)
        if (tipping || grips==0) return
        // The grip is relative, like a trackpad. A comfortable range of
        // motion covers the usable floor without reaching the camera edges.
        drag(motion.dx*view.w*1.35,motion.dy*view.h*1.35,view,motion.turn)
    }
    fun drag(dx:Double,dy:Double,p:Projection,angle:Double=0.0) {
        if (demo || tipping || (dx==0.0 && dy==0.0 && angle==0.0)) return
        if (guided) {
            follow(progress-dy/(p.h*.54))
            return
        }
        // Invert the camera's two projected floor axes. This keeps the sofa
        // under the pointer in both the oblique view and the overhead plan.
        val origin=p.project(ZERO)
        val a=p.project(V(1.0,0.0,0.0))-origin
        val b=p.project(V(.0,.0,1.0))-origin
        val det=a.x*b.y-a.y*b.x
        val x=(dx*b.y-dy*b.x)/det
        val z=(dy*a.x-dx*a.y)/det
        move(x,z,angle)
    }
    fun move(dx:Double=0.0,dz:Double=0.0,angle:Double=0.0) {
        if (demo || tipping) return
        if (guided) { follow(progress-dz/500); return }
        blocked=free.moveTo(pose.copy(x=pose.x+dx,z=pose.z+dz,turn=pose.turn+angle))
    }
}
