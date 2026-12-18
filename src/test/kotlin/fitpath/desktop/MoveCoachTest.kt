package fitpath.desktop

import fitpath.*
import org.junit.Assert.*
import org.junit.Test

class MoveCoachTest {
    @Test fun liveCuesFollowSeekingAndDragging() {
        val spec=PivotSpec(upright=true)
        val path=planCorner(spec)
        val coach=MoveCoach(path)
        val turn=(0..10000).minBy { kotlin.math.abs(path.sample(it/10000.0).pose.turn-45.0) }/10000.0
        val mid=coach.cue(spec,turn,false)
        assertEquals("Turn right 45°",mid.title)
        assertEquals("Sofa delivered",coach.cue(spec,1.0,false).title)
        assertEquals("Lift 90° more",coach.cue(spec,0.0,false).title)
        assertEquals(mid,coach.cue(spec,turn,false))
        val x=coach.cue(spec,turn+.02,false)
        assertTrue(x.title.startsWith("Turn right") && x!=mid)
    }

    @Test fun blockedRouteDoesNotSuggestAnImpossibleCarry() {
        val spec=PivotSpec(door=75.0)
        val coach=MoveCoach(planCorner(spec))
        assertTrue(coach.cue(spec,.55,false).stopped)
        assertFalse(coach.cue(spec,1.0,false).detail.contains("upright"))
    }
}
