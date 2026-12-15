package com.example.picodemo.content

import dev.gesture.V
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs

class SettleTest {
    @Test fun longLossSettlesButShortLossRecovers() {
        val r=FlatReplay(blackout=true)
        val b=r.game
        var braking=0
        val rebounds=mutableListOf<Float>()
        repeat(240*14) { i ->
            val count=b.bounces
            r.step()
            if (i<240*10) assertFalse(b.settling || b.paused)
            if (b.settling) {
                braking++
                if (count!=b.bounces) rebounds+=b.rebound
            }
        }
        println("braking=$braking rebound=$rebounds paused=${b.paused} t=${b.time} pos=${b.pos}")
        assertTrue(braking in 108..480)
        assertTrue(rebounds.isNotEmpty() && rebounds.zipWithNext().all { (a,b) -> b<a })
        assertEquals(19,b.taps)
        assertEquals(6,b.rhythmHits)
        assertTrue(b.paused)
        assertEquals(R,b.pos.y,.004f)
        assertTrue(abs(b.pos.x)<.94f)
        assertEquals(0f,b.velocity.length(),0f)
        val rest=b.pos
        val palm=Palm(rest+V(0f,R,0f),V(0f,-2f,0f),V(0f,-1f,0f))
        repeat(480) { b.step(listOf(palm)) }
        assertEquals(rest,b.pos)
        assertEquals(19,b.taps)
        assertFalse(drill(false).paused)
    }

    @Test fun noCadenceStillStopsAndOneVisibleHandPreventsPause() {
        val pair=List(2){PalmTracker()}
        val b=drill(false)
        val palm=Palm(V(0f,1f,0f),V(0f,0f,0f),V(0f,-1f,0f))
        repeat(720) {
            val now=it*1000.0/240
            if (it%4==0) pair[1].sample(skeleton(palm,0f),false,now)
            b.trackedStep(pair,now)
        }
        assertFalse(b.paused || b.settling)
        repeat(1200) { b.trackedStep(pair,3000+it*1000.0/240) }
        assertTrue(b.paused)
        assertEquals(0,b.taps)
    }
}
