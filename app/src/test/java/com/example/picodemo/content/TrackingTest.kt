package com.example.picodemo.content

import dev.gesture.V
import org.junit.Test
import org.junit.Assert.*

class TrackingTest {
    private val down = V(0f,-1f,0f)
    private val hit = Palm(V(0f,1.08f,0f),down*2f,down)

    private fun approach(h: Palm=hit): PalmTracker = PalmTracker().apply {
        sample(skeleton(h,-.06f),h.left,0.0)
        sample(skeleton(h,-.04f),h.left,20.0)
        sample(emptyList(),h.left,40.0)
    }

    @Test fun missingHandCrossesContactOnlyWithPrediction() {
        for (left in listOf(false,true)) {
            val tracker=approach(hit.copy(left=left))
            val predicted=tracker.at(60.0)!!
            assertEquals(left,predicted.left)
            assertTrue(predicted.predicted)
            val b=Dribble(false)
            val control=Dribble(false)
            repeat(50) {
                b.step(listOfNotNull(tracker.at(60.0+it*1000.0/240)))
                control.step(emptyList())
            }
            assertEquals(1,b.taps)
            assertEquals(1,b.assisted)
            assertEquals(0,control.taps)
        }
    }

    @Test fun expiryDistanceAndRecovery() {
        val t=approach()
        assertNotNull(t.at(85.0))
        assertNull(t.at(86.0))
        assertNull(approach(hit.copy(velocity=down*4f)).at(65.0))
        t.sample(skeleton(hit,0f),false,120.0)
        assertNull(t.at(120.0))
        t.sample(skeleton(hit,.016f),false,136.0)
        assertFalse(t.at(136.0)!!.predicted)
    }

    @Test fun gapDoesNotCauseFalseHits() {
        val jump=approach()
        jump.sample(skeleton(hit.copy(p=V(0f,.98f,0f)),0f),false,60.0)
        assertNull(jump.at(60.0))
        val stopped=approach()
        stopped.sample(skeleton(hit,-.04f),false,44.0)
        assertNull(stopped.at(50.0))
        assertNull(approach(hit.copy(velocity=down*(-1f))).at(50.0))
        val invalid=approach()
        invalid.sample(List(26) { down },false,45.0)
        assertNull(invalid.at(46.0))
        val miss=approach(hit.copy(p=V(.20f,1.08f,0f)))
        val b=Dribble(false)
        b.step(listOf(miss.at(60.0)!!))
        assertEquals(0,b.taps)
    }
    @Test fun sameGapsWithoutAssistanceMissThirdContact() {
        val r=FlatReplay(drop=true,assist=false)
        repeat(240*3) { r.step() }
        assertEquals(2,r.game.taps)
        assertEquals(0,r.game.assisted)
    }

    @Test fun shortGapKeepsSpeedOnReturn() {
        val t=approach()
        t.sample(skeleton(hit,0f),false,60.0)
        val h=t.at(60.0)!!
        assertFalse(h.predicted)
        assertEquals(-2f,h.velocity.y,.01f)
    }

    @Test fun replay() {
        for (drop in listOf(false,true)) {
            val r = FlatReplay(drop)
            repeat(240*60) { r.step() }
            val b = r.game
            println("drop=$drop taps=${b.taps} attempted=${r.attempts} assisted=${b.assisted} front=${b.crosses} gate=${b.between}")
            assertTrue(b.taps>110)
            assertEquals(if(drop) b.taps/3 else 0,b.assisted)
            assertTrue(b.crosses>40 && b.between>40)
        }
    }
}
