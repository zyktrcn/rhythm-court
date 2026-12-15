package com.example.picodemo.content

import org.junit.Assert.*
import org.junit.Test

class PossessionTest {
    @Test fun dribbleCrossGatherAndShoot() {
        val replay=ShotReplay(4,full=true)
        val b=replay.game
        var caught=false
        var cross=0
        repeat(3600) {
            val taps=b.taps
            replay.step()
            if (b.taps!=taps) {
                cross=b.crosses
                println("tap=${b.taps} left=${b.lastLeft} cross=$cross at=${b.pos}")
                assertEquals(taps>=5 && taps%2==1,b.lastLeft)
            }
            if (!caught && b.pickup.twoHanded) {
                caught=true
                println("held=${b.time} at=${b.pos}")
            }
        }
        println("score=${b.shot?.scored} taps=${b.taps} at=${b.pos} held=$caught")
        assertEquals(13,b.taps)
        assertEquals(8,cross)
        assertTrue(caught)
        assertTrue(b.shot?.scored==true)
        assertNotNull(b.shot?.actual)
    }
}
