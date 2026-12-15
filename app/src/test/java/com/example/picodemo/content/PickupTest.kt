package com.example.picodemo.content
import dev.gesture.V
import org.junit.Assert.*
import org.junit.Test

class PickupTest {
    private val start=V(.34f,R,-.69f)
    private val hand=Palm(start+V(0f,R,0f),V(0f,0f,0f),V(0f,-1f,0f),true)
    private fun grounded()=Dribble(false,start,true,true)
    private fun reach(b:Dribble,h:Palm=hand,drop:Float=.4f,closed:Boolean=true) {
        repeat(8) { b.pickup.update(b,listOf(gripJoints(h,closed),emptyList()),drop,it*16.0) }
    }

    @Test fun needsBendGripAndContact() {
        val b=grounded()
        reach(b,drop=.05f)
        reach(b,hand.copy(p=V(0f,.24f,-.69f)))
        reach(b,closed=false)
        assertFalse(b.pickup.held)
        assertEquals(start,b.pos)
    }

    @Test fun leftHandOwnsBallUntilOpen() {
        val b=grounded()
        reach(b)
        assertEquals(0,b.pickup.owner)
        val open=gripJoints(hand.copy(left=false),false)
        b.pickup.update(b,listOf(emptyList(),open),0f,140.0)
        assertTrue(b.pickup.held)
        repeat(32) {
            val k=(it+1)/32f
            val h=hand.copy(p=hand.p+V(0f,.42f*k*k*(3-2*k),0f))
            b.pickup.update(b,listOf(gripJoints(h,true),open),0f,160.0+it*20)
            repeat(5) { b.step() }
        }
        assertEquals(.54f,b.pos.y,.01f)
        b.pickup.update(b,listOf(gripJoints(hand.copy(p=V(.34f,.63f,-.69f)),false),open),0f,800.0)
        assertFalse(b.paused || b.pickup.held)
        assertEquals(0,b.taps)
    }

    @Test fun missingStreamDropsWithoutThrow() {
        val b=grounded()
        reach(b)
        repeat(8) {
            val h=hand.copy(p=hand.p+V(0f,.002f*(it+1)*(it+1),0f))
            b.pickup.update(b,listOf(gripJoints(h,true),emptyList()),0f,132.0+it*20)
            repeat(5) { b.step() }
        }
        val trackers=List(2){PalmTracker()}
        repeat(25){ b.trackedStep(trackers,274.0+it*4) }
        assertTrue(b.pickup.held)
        b.trackedStep(trackers,410.0)
        assertFalse(b.pickup.held)
        assertTrue(b.settling)
        repeat(480){ b.trackedStep(trackers,415.0+it*1000.0/240) }
        assertTrue(b.paused)
    }

    @Test fun bendLiftAndDribble() {
        val r=FlatReplay(pickup=true)
        repeat(240*14) { i ->
            r.step()
            val b=r.game
            if(i%120==0) println("pickup t=${r.seconds} owner=${b.pickup.owner} paused=${b.paused} taps=${b.taps} pos=${b.pos}")
            if(i==600) assertEquals(1,b.pickup.owner)
            if(i==1000) assertTrue(b.pos.y>.98f && b.pickup.held)
            if(i==1100) assertFalse(b.pickup.held || b.paused)
        }
        assertTrue(r.game.taps>=15)
        assertTrue(r.game.crosses>5 && r.game.between>3)
    }
}
