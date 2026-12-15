package com.example.picodemo.content
import dev.gesture.V
import org.junit.Assert.*
import org.junit.Test

class CadenceTest {
    @Test fun sustained() {
        for (enabled in listOf(false,true)) {
            val r=FlatReplay(blackout=true,rhythm=enabled)
            val b=r.game
            val samples=mutableListOf<Pair<Int,Int>>()
            var prior=0
            repeat(240*15) { i ->
                val hidden=r.hidden
                val n=b.taps
                r.step()
                if (n!=b.taps) {
                    println("rhythm=$enabled t=${b.time} taps=${b.taps} pred=${b.rhythmHits}")
                    assertEquals(hidden,b.assisted>0 && b.assisted!=prior)
                    prior=b.assisted
                }
                if (i in listOf(719,1091,1991,2519,3599)) samples.add(b.taps to b.rhythmHits)
            }
            if (enabled) {
                assertEquals(listOf(5 to 0,8 to 3,16 to 3,19 to 6,19 to 6),samples)
                assertEquals(6,b.assisted)
            } else assertTrue(samples.all { it==(5 to 0) })
        }
    }
    private val center=V(.3f,.7f,0f)
    private val up=V(0f,.8f,0f)
    private val palm=Palm(V(.3f,.82f,0f),V(0f,-2f,0f),V(0f,-1f,0f))
    private fun learned(step:Float=.5f) = Cadence().apply {
        repeat(4) { observe(it*step,it,center,palm,.8f) }
    }

    @Test fun rejectUnstableOrIncorrectBallPath() {
        val c=learned()
        assertNull(c.predict(1.8f,4,center,up))
        assertNull(c.predict(2f,4,center,up*(-1f)))
        assertNull(c.predict(2f,4,center.copy(z=.25f),up))
        assertNotNull(c.predict(2f,4,center,up))
        val uneven=learned()
        uneven.observe(2.18f,4,center,palm,.8f)
        assertNull(uneven.predict(2.68f,5,center,up))
        val mixed=learned()
        mixed.observe(2f,4,center,palm.copy(left=true),.8f)
        assertNull(mixed.predict(2.5f,5,center,up))
    }

    @Test fun predictionsNeverRefreshHistory() {
        val c=learned(.65f)
        for(i in 1..2) {
            assertNotNull(c.predict((3+i)*.65f,3+i,center,up))
            c.accepted()
        }
        assertNull(c.predict(3.9f,6,center,up))
        val short=learned()
        short.observe(2f,4,center,palm.copy(predicted=true),.8f)
        assertNull(short.predict(2.5f,5,center,up))
    }
}
