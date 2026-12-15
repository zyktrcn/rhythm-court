package com.example.picodemo.content

import dev.gesture.V
import org.junit.Assert.*
import org.junit.Test

class ContactPhysicsTest {
    private val down=V(0f,-1f,0f)

    private fun hit(swipe: Float=0f,offset: Float=0f,twist: Float=0f): V {
        val b=drill(false)
        repeat(240) {
            b.step()
            if (b.velocity.y in .5f..1f && b.bounces==1) {
                val palm=Palm(b.pos+V(offset,R,0f),V(swipe,-2f,0f),down,twist=twist)
                val tracker=PalmTracker()
                tracker.sample(skeleton(palm,-.016f),false,0.0)
                tracker.sample(skeleton(palm,0f),false,16.0)
                b.step(listOf(tracker.at(16.0)!!))
                assertEquals(1,b.taps)
                println("swipe=$swipe offset=$offset twist=$twist spin=${b.spin}")
                return b.spin
            }
        }
        error("no contact")
    }

    @Test fun directionAndSpeed() {
        assertTrue(hit().length()<.01f)
        val gentle=hit(.6f)
        val fast=hit(1.8f)
        assertTrue(fast.z<gentle.z && gentle.z<0 && hit(-1.8f).z>0)
        assertTrue(hit(offset=.045f).z<0 && hit(offset=-.045f).z>0)
        assertTrue(hit(twist=8f).y<0 && hit(twist=-8f).y>0)
    }

    @Test fun turnAbsorbsMomentumOverTime() {
        val r=FlatReplay(hold=true)
        val b=r.game
        while (!b.pickup.held && r.seconds<4f) r.step()
        assertTrue(b.pickup.held)
        val initial=b.velocity.length()
        val point=b.pos
        val w=b.spin.length()
        var peak=0f
        repeat(70) { r.step(); peak=maxOf(peak,b.spin.length()) }
        println("catch v=$initial spin=$w peak=$peak after=${b.velocity.length()} displacement=${(b.pos-point).length()}")
        assertTrue(initial>1f && w>.1f && (b.pos-point).length()>.04f)
        assertTrue(b.velocity.length()<initial*.5f && b.pickup.held)
        assertTrue(b.spin.length()>1f)
    }

    @Test fun unsupportedGripFallsUnderGravity() {
        val r=FlatReplay(hold=true,loose=true)
        val b=r.game
        while (r.seconds<6.78f) r.step()
        assertEquals(0,b.pickup.owner)
        while (b.pickup.held && r.seconds<7.3f) r.step()
        assertFalse(b.pickup.held || b.paused)
        val height=b.pos.y
        val v=b.velocity.y
        repeat(48){ r.step() }
        assertEquals(v-9.81f*.2f,b.velocity.y,.03f)
        assertTrue(b.pos.y<height-.15f)
        val n=b.bounces
        repeat(90) { r.step() }
        assertTrue(b.bounces>n && b.velocity.y>0f)
    }

    @Test fun wrappedFingersRequireThumbOrSupport() {
        val start=V(.34f,R,-.69f)
        val b=Dribble(false,start,true,true)
        val palm=Palm(start-down*R,V(0f,0f,0f),down)
        val loose=gripJoints(palm,true,true)
        val bad=gripJoints(palm,true).toMutableList().apply { this[10]=start; this[15]=start }
        for (j in listOf(loose,bad)) {
            repeat(8){ b.pickup.update(b,listOf(emptyList(),j),.5f,it*16.0) }
            assertFalse(b.pickup.held)
        }
    }
}
