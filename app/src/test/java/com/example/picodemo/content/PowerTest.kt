package com.example.picodemo.content

import dev.gesture.V
import org.junit.Assert.*
import org.junit.Test

class PowerTest {
    @Test fun matchedContacts() {
        var speed=0f
        var rotation=0f
        var rebound=0f
        var height=0f
        for (level in 0..2) {
            val r=PowerReplay(level)
            val b=r.game
            var peak=0f
            while (!r.finished) {
                r.step()
                if (b.bounces==2) peak=maxOf(peak,b.pos.y)
            }
            println("level=$level taps=${b.taps} amplitude=${b.lastStroke} speed=${b.downSpeed} rpm=${b.hitRpm} rebound=$peak height=${b.contactHeight}")
            assertEquals(1,b.taps)
            assertEquals(.08f+.16f*level,b.lastStroke!!,.012f)
            if (level>0) assertEquals(height,b.contactHeight,.001f)
            assertTrue(b.downSpeed>speed && b.hitRpm>rotation && peak>rebound)
            height=b.contactHeight
            speed=b.downSpeed
            rotation=b.hitRpm
            rebound=peak
        }
    }

    @Test fun centeredHitNeedsTangentialMotionForSpin() {
        val r=PowerReplay(2,0f)
        while (!r.finished) r.step()
        assertEquals(1,r.game.taps)
        assertTrue(r.game.hitRpm<.1f)
    }

    @Test fun gapsAndNewPeaksResetReach() {
        val tracker=PalmTracker()
        fun sample(y: Float,t: Double) {
            val h=Palm(V(0f,y,0f),V(0f,0f,0f),V(0f,-1f,0f))
            tracker.sample(skeleton(h,0f),false,t)
        }
        sample(1f,0.0); sample(1f,20.0); sample(.9f,40.0)
        assertEquals(.1f,tracker.at(40.0)!!.stroke!!,.001f)
        tracker.sample(emptyList(),false,45.0)
        sample(.8f,60.0); sample(.76f,80.0)
        assertNull(tracker.at(80.0)!!.stroke)
        sample(.81f,100.0); sample(.77f,120.0)
        assertEquals(.04f,tracker.at(120.0)!!.stroke!!,.001f)
        tracker.reset()
        sample(1f,140.0); sample(.96f,160.0)
        assertNull(tracker.at(160.0)!!.stroke)
    }
}
