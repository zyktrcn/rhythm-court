package com.example.picodemo.content

import dev.gesture.V
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class ShotTest {
    private fun trial(i: Int,flick: Float=1f): Shot {
        val r=ShotReplay(i,flick)
        val b=r.game
        assertTrue(b.pickup.twoHanded)
        while(!r.finished) r.step()
        val s=requireNotNull(b.shot)
        val actual=requireNotNull(s.actual)
        val error=(actual-s.arc.landing).length()
        println("trial=$i speed=${s.launch.velocity.length()} yaw=${s.yaw} rpm=${s.rpm} make=${s.scored} prediction=${s.launch.landing} updated=${s.arc.landing} actual=$actual error=$error")
        assertTrue(error<.05f)
        assertEquals(0,b.taps)
        assertTrue(!b.pickup.held && s.angular.x>0f)
        return s
    }

    @Test fun shortLongAndHoop() {
        val short=trial(0)
        val center=trial(4)
        val strong=trial(3)
        assertFalse(short.scored)
        assertTrue(center.scored)
        assertTrue(strong.launch.velocity.length()>center.launch.velocity.length())
        assertTrue(short.launch.landing.z>center.launch.landing.z)
        assertTrue(strong.launch.landing.z<center.launch.landing.z)
        assertNotSame(strong.launch,strong.arc)
        assertTrue((strong.launch.landing-strong.arc.landing).length()>1f)
    }

    @Test fun directionalRelease() {
        val l=trial(1)
        val r=trial(2)
        assertEquals(-14f,l.yaw,.05f)
        assertEquals(14f,r.yaw,.05f)
        assertTrue(l.actual!!.x < -1.6f && r.actual!!.x>1.6f)
        assertSame(l.launch,l.arc)
        assertSame(r.launch,r.arc)
        assertTrue(l.angular.y<0f && r.angular.y<0f)
        assertTrue(l.actual!!.x+r.actual!!.x>.05f)
        assertFalse(l.scored || r.scored)
    }

    @Test fun wristAddsSpin() {
        val still=trial(0,0f)
        val flick=trial(0,1f)
        assertTrue(flick.rpm>still.rpm+10)
        assertTrue((flick.launch.velocity-still.launch.velocity).length()<.01f)
    }

    @Test fun stationaryOpenAndBrokenGripAreNotShots() {
        val r=ShotReplay(0)
        val b=r.game
        repeat(12) { r.step() }
        b.pickup.update(b,List(2){gripJoints(r.visual(it==0),false)},0f,450.0)
        assertFalse(b.pickup.held)
        assertNull(b.shot)

        val moving=ShotReplay(2)
        repeat(240) { moving.step() }
        assertTrue(moving.game.pickup.held)
        val bad=List(2){gripJoints(moving.visual(it==0),true).mapIndexed { i,p ->
            if(i in listOf(10,15,20,25)) p+V(.4f,0f,0f) else p
        }}
        moving.game.pickup.update(moving.game,bad,0f,1400.0)
        assertNull(moving.game.shot)
    }

    @Test fun risingFromBelowNeverScores() {
        val s=Shot(Arc(V(0f,2f,RIM_Z),V(0f,5f,0f)),V(0f,0f,0f))
        s.observe(s.launch.origin,V(0f,3.1f,RIM_Z),s.launch.velocity,s.launch.velocity)
        assertFalse(s.scored)
    }

    @Test fun measuredFlightMatchesAirPredictionAndTrackingLossCannotShoot() {
        val r=ShotReplay(0)
        repeat(240){r.step()}
        val b=r.game
        assertTrue(b.pickup.held)
        b.pickup.expire(b,1600.0)
        assertNull(b.shot)
        assertFalse(b.pickup.held)
        val flight=ShotReplay(0)
        repeat(240){flight.step()}
        repeat(180) { i ->
            flight.step()
            val ball=flight.game
            val arc=requireNotNull(ball.shot).launch
            assertTrue((arc.point((i+1)*DT)-ball.pos).length()<.001f)
        }
    }
}
