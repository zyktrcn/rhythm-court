package com.example.picodemo.content

import kotlin.math.abs
import org.junit.Assert.*
import org.junit.Test

class CrossoverPowerTest {
    @Test fun minuteOfUnassistedCrossovers() {
        val r=CrossoverPower()
        val b=r.game
        val counts=IntArray(4)
        val speeds=DoubleArray(4)
        val strokes=DoubleArray(4)
        val spins=DoubleArray(4)
        repeat(240*60) {
            val n=b.taps
            r.step()
            assertSame(b,r.game)
            assertTrue(b.bounces-b.taps in 0..1)
            assertTrue(abs(b.pos.x)<.38f && b.pos.z in -.78f..-.5f)
            if (n!=b.taps) {
                val left=n%2==1
                val hard=n%8 in listOf(1,3,4,6)
                assertEquals(left,b.lastLeft)
                assertEquals(left,b.pos.x<0f)
                assertEquals(n,b.crosses)
                assertEquals(b.taps,b.bounces)
                assertTrue(abs(b.pos.x)>.20f)
                val distance=requireNotNull(b.lastStroke)
                assertTrue(if(hard) distance>.30f else distance<.19f)
                assertTrue(if(hard) b.downSpeed>3.4f else b.downSpeed<3.1f)
                val i=(if(left) 2 else 0)+(if(hard) 1 else 0)
                assertEquals((if(r.timeScale==1f) 42 else 46)+i,r.phase)
                counts[i]++
                speeds[i]=speeds[i]+b.downSpeed
                strokes[i]=strokes[i]+distance
                spins[i]=spins[i]+b.hitRpm
            }
        }
        assertEquals(0,b.assisted)
        assertEquals(0,b.rhythmHits)
        assertEquals(0,b.between)
        for (i in counts.indices) {
            assertTrue(counts[i]>=40)
            println("group=$i count=${counts[i]} meanStroke=${strokes[i]/counts[i]} meanSpeed=${speeds[i]/counts[i]} meanRpm=${spins[i]/counts[i]}")
        }
    }
}
