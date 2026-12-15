package com.example.picodemo.content

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class GatePowerTest {
    @Test fun minuteOfChangingPowerBetweenLegs() {
        val r=CrossoverPower(betweenLegs=true)
        val b=r.game
        var gap=1f
        val counts=IntArray(4)
        val speeds=DoubleArray(4)
        val distances=DoubleArray(4)
        val spins=DoubleArray(4)
        repeat(240*60) {
            val n=b.taps
            r.step()
            assertSame(b,r.game)
            assertTrue(b.bounces-b.taps in 0..1)
            val p=b.pos
            // Shortest surface distance from sphere to either vertical capsule.
            for (side in -1..1 step 2) {
                val dx=p.x-side*.26f
                val dz=p.z-side*.29f
                val dy=p.y-p.y.coerceIn(.08f,.66f)
                gap=min(gap,sqrt(dx*dx+dy*dy+dz*dz)-R-.079f)
            }
            if (n!=b.taps) {
                val left=n%2==1
                val heavy=n%8 in listOf(1,3,4,6)
                assertEquals(left,b.lastLeft)
                assertEquals(left,p.x<0)
                assertEquals(left,p.z>0)
                assertEquals(n,b.between)
                assertEquals(b.taps,b.bounces)
                val distance=requireNotNull(b.lastStroke)
                assertTrue(if(heavy) distance>.30f else distance<.19f)
                assertTrue(if(heavy) b.downSpeed>3.3f else b.downSpeed<3f)
                val i=(if(left) 2 else 0)+(if(heavy) 1 else 0)
                assertEquals((if(r.timeScale==1f) 42 else 46)+i,r.phase)
                counts[i]++
                speeds[i]=speeds[i]+b.downSpeed
                distances[i]=distances[i]+distance
                spins[i]=spins[i]+b.hitRpm
            }
        }
        println("minGap=$gap hits=${b.taps} gate=${b.between} bounces=${b.bounces}")
        assertTrue(gap>.05f)
        assertEquals(0,b.assisted)
        assertEquals(0,b.rhythmHits)
        assertEquals(0,b.crosses)
        for (i in counts.indices) {
            assertTrue(counts[i]>=40)
            println("group=$i count=${counts[i]} meanStroke=${distances[i]/counts[i]} meanSpeed=${speeds[i]/counts[i]} meanRpm=${spins[i]/counts[i]}")
        }
    }
}
