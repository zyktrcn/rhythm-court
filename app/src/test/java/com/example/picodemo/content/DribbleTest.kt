package com.example.picodemo.content
import dev.gesture.V
import org.junit.Test
import org.junit.Assert.*
import kotlin.math.*
class DribbleTest {
    @Test fun exchangeNeedsOppositeHandOneBounceAndValidCrossing() {
        fun play(left: Boolean, bounces: Int, height: Float, offset: Float): Exchange {
            val e = Exchange()
            e.hit(false,target(10),1)
            e.travel(V(.1f,height,offset),V(-.1f,height,offset))
            e.hit(left,target(11),bounces)
            return e
        }
        assertEquals(1,play(true,2,.15f,0f).between)
        assertEquals(0,play(false,2,.15f,0f).between)
        assertEquals(0,play(true,3,.15f,0f).between)
        assertEquals(0,play(true,2,.65f,0f).between)
        assertEquals(0,play(true,2,.15f,.38f).between)
    }
    @Test fun passes() {
        val b = drill(true)
        repeat(240*60) {
            val n = b.taps
            b.step()
            if (n!=b.taps) {
                assertEquals(n%2==1,b.palm!!.left)
                assertTrue((b.pos-target(n)).length()<.09f)
            }
        }
        assertTrue("hits=${b.taps} front=${b.crosses} gate=${b.between}",b.crosses>32 && b.between>32)
    }
    @Test fun continuous() {
        val b = Dribble(true)
        var minH = 10f
        var maxH = 0f
        var maxX = 0f
        var left = false
        var right = false
        var slowFrames = 0
        repeat(240*60) {
            val count = b.bounces
            b.step()
            if (b.slow) slowFrames++
            maxX = max(maxX,abs(b.pos.x))
            if (count!=b.bounces) {
                assertTrue("energy gain ${b.rebound} vs ${b.impact}",b.rebound < b.impact)
                assertTrue(abs(b.bounces-b.taps)==1)
                if (b.angle < -4) left = true
                if (b.angle > 4) right = true
                println("t=%.2f n=%d hit=%d x=%.2f y=%.2f in=%.2f out=%.2f angle=%.1f squash=%.2f".format(b.time,b.bounces,b.taps,b.pos.x,b.contactHeight,b.impact,b.rebound,b.angle,b.compression))
                if(b.taps>0) minH = min(minH,b.contactHeight)
                maxH = max(maxH,b.contactHeight)
            }
        }
        assertTrue("hits=${b.taps}",b.taps>=85)
        assertTrue(left && right)
        assertTrue(slowFrames>0)
        assertTrue(minH<.65f && maxH>1.02f)
        assertTrue("maxX=$maxX",maxX in 0.13f..0.75f)
    }

    private fun bounce(y: Float): Dribble {
        val b = Dribble(false,V(0f,y,0f))
        repeat(500) {
            b.step()
            if (b.bounces>0) return b
        }
        error("missed floor")
    }

    @Test fun higherDropReboundsFasterAndCompressesMore() {
        val a = bounce(.55f)
        val b = bounce(1.4f)
        assertTrue(b.rebound>a.rebound && b.compression>a.compression)
        assertTrue(b.compression<=.18f)
        repeat(26) { b.step() }
        assertEquals(0f,b.compression,.0001f)
    }

    @Test fun palmMustMoveDownAboveBallAndWithinReach() {
        val down = V(0f,-1f,0f)
        val b = Dribble(false)
        for (p in listOf(Palm(V(.3f,1.08f,0f),down,down),Palm(V(0f,.88f,0f),down,down),
            Palm(V(0f,1.08f,0f),down,down*(-1f)),Palm(V(0f,1.08f,0f),down*(-1f),down))) b.step(listOf(p))
        assertEquals(0,b.taps)
        val h = Palm(V(0f,1.08f,0f),down*2f,V(.28f,-.96f,0f))
        repeat(5){b.step(listOf(h))}
        assertEquals(1,b.taps)
        assertTrue(b.velocity.y < -2f && b.velocity.x > .4f)
    }
}
