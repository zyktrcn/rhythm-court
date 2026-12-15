package com.example.picodemo.content

import dev.gesture.V
import org.junit.Assert.*
import org.junit.Test

class HoldTest {
    private fun rebound(): Dribble {
        val b=drill(false)
        repeat(240) {
            b.step()
            if (b.bounces==1 && b.pos.y>.35f) return b
        }
        error("no rebound")
    }

    private fun grip(b: Dribble,left: Boolean,open: Boolean=false,away: Boolean=false,r: Float=R): List<V> {
        val side=if (left) -1f else 1f
        val normal=V(if(away) side else -side,0f,0f)
        return gripJoints(Palm(b.pos+V(r*side,0f,0f),V(0f,0f,0f),normal,left),!open)
    }

    @Test fun rejectFalseStops() {
        val b=rebound()
        repeat(12) { i ->
            val j=when(i) {
                in 0..2 -> grip(b,true,open=true)
                in 3..5 -> grip(b,true,away=true)
                in 6..8 -> grip(b,true,r=.25f)
                9 -> grip(b,true)
                else -> emptyList()
            }
            b.pickup.update(b,listOf(j,emptyList()),0f,i*16.0)
            repeat(4) { b.step() }
            assertFalse(b.pickup.held || b.paused)
        }
        assertEquals(0,b.gathers)
    }

    @Test fun simultaneousCatchAndLoss() {
        val b=rebound()
        repeat(3) { i ->
            b.pickup.update(b,listOf(grip(b,true),grip(b,false)),0f,i*16.0)
            repeat(4) { b.step() }
        }
        assertTrue(b.pickup.twoHanded)
        b.pickup.update(b,listOf(emptyList(),grip(b,false)),0f,48.0)
        assertEquals(1,b.pickup.owner)
        b.pickup.expire(b,174.0)
        assertTrue(b.pickup.held)
        b.pickup.expire(b,180.0)
        assertTrue(!b.pickup.held && b.settling)
        assertTrue(b.velocity.y.isFinite())
    }

    @Test fun gatherTransferAndRestart() {
        val r=FlatReplay(hold=true)
        val b=r.game
        val hands=mutableListOf<Int>()
        var high=false
        var extended=false
        var left=false
        var released=false
        repeat(240*16) { i ->
            r.step()
            val h=b.pickup
            if(i%60==0) println("t=${r.seconds} owner=${h.owner} both=${h.twoHanded} taps=${b.taps} pos=${b.pos}")
            if (h.held) {
                assertFalse(b.paused)
                assertEquals(4,b.taps)
                val side=if(h.twoHanded) 2 else h.owner
                if (hands.lastOrNull()!=side) hands.add(side)
                high=high || h.twoHanded && b.pos.y>1.28f
                extended=extended || h.twoHanded && b.pos.z<-.77f
                left=left || side==0 && b.pos.x<-.29f
            } else if (b.gathers>0) released=true
        }
        assertEquals(listOf(1,2,0,2,1),hands)
        assertEquals(1,b.gathers)
        assertTrue(high && extended && left && released)
        assertTrue(b.taps>14 && !b.paused)
    }
}
