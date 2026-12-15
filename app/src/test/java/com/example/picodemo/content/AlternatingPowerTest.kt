package com.example.picodemo.content

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs

class AlternatingPowerTest {
    @Test fun sustainedChanges() {
        val run=AlternatingPower()
        val b=run.game
        val speeds=List(2){mutableListOf<Float>()}
        val spins=List(2){mutableListOf<Float>()}
        val strokes=List(2){mutableListOf<Float>()}
        repeat(240*60) {
            val taps=b.taps
            run.step()
            assertSame(b,run.game)
            assertTrue(b.bounces-taps in 0..1)
            assertTrue(abs(b.pos.x-.21f)<.04f && abs(b.pos.z+.58f)<.04f)
            if (b.taps!=taps) {
                assertEquals(b.taps,b.bounces)
                val light=taps%2==0
                val i=taps%2
                assertTrue(if(light) b.downSpeed<2.4f else b.downSpeed>3.4f)
                assertTrue(if(light) b.hitRpm<30f else b.hitRpm>50f)
                assertTrue(if(light) b.lastStroke!!<.16f else b.lastStroke!!>.33f)
                assertTrue(if(light) b.contactHeight>.76f else b.contactHeight<.65f)
                speeds[i]+=b.downSpeed
                spins[i]+=b.hitRpm
                strokes[i]+=b.lastStroke!!
            }
        }
        assertTrue(b.taps>=155)
        assertEquals(0,b.assisted)
        assertEquals(0,b.rhythmHits)
        for (i in 0..1) println("level=$i count=${speeds[i].size} mean stroke=${strokes[i].average()} speed=${speeds[i].average()} rpm=${spins[i].average()}")
    }
}
