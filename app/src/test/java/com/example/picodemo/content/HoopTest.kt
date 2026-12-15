package com.example.picodemo.content

import dev.gesture.V
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class HoopTest {
    private val zero=V(0f,0f,0f)
    @Test fun rimReboundIsUniformAroundTheRing() {
        var peak=0f
        var drift=0f
        val rebounds=List(9) { i ->
            val a=PI.toFloat()*(.5f+i/192f)
            val b=Dribble(false,V(RIM_RADIUS*cos(a),3.31f,RIM_Z+RIM_RADIUS*sin(a)))
            b.shoot(V(0f,-8f,0f),zero)
            repeat(8) {
                b.step()
                peak=max(peak,RIM_HEIGHT+R+.017f-b.pos.y)
                drift=max(drift,hypot(b.velocity.x,b.velocity.z))
            }
            b.velocity.y
        }
        println("direct=$rebounds penetration=$peak drift=$drift")
        assertTrue(peak<.0001f && drift<.001f)
        assertTrue(rebounds.all { it in 4f..6f })
        assertTrue(rebounds.max()-rebounds.min()<.001f)
    }

    @Test fun boardStopsFastShotsAndSpinChangesRebound() {
        fun bank(w: Float): V {
            val b=Dribble(false,V(.44f,3.56f,-6.07f))
            b.shoot(V(0f,0f,-12f),V(w,0f,0f))
            repeat(5) {
                b.step()
                assertTrue(b.pos.z>=-6.2051f)
            }
            assertTrue(b.velocity.z in 6f..10f)
            return b.velocity
        }
        val back=bank(20f)
        val top=bank(-20f)
        assertTrue(top.y>back.y+1f)
    }

    @Test fun edgesAndCornersDeflectWithoutAddingEnergy() {
        val v=V(0f,0f,-10f)
        for (side in listOf(-1,1)) for (y in listOf(3.54f,4.048f)) {
            val p=V(side*.975f,y,-6.21f)
            val result=requireNotNull(Hoop.sweep(p,p+v*DT,v,zero))
            assertEquals(1,result.boardHits)
            assertTrue(side*result.velocity.x>0f)
            assertTrue(Hoop.Surface.BOARD.gap(result.position)>=0f)
            if (y>4f) assertTrue(result.velocity.y>0f)
            val speed=result.velocity.length()
            val angular=result.spin.length()
            assertTrue(speed*speed+.4f*R*R*angular*angular<=v.dot(v))
        }
    }

    @Test fun exactCenterRemainsOpen() {
        val v=V(0f,-7f,0f)
        val p=V(0f,RIM_HEIGHT+.01f,RIM_Z)
        assertNull(Hoop.sweep(p,p+v*DT,v,zero))
    }

    @Test fun grazingContactBetweenTicks() {
        val p=V(0f,RIM_HEIGHT+.136f,RIM_Z+RIM_RADIUS+.025f)
        val v=V(0f,0f,-12f)
        val rim=Hoop.Surface.RIM
        assertTrue(rim.gap(p)>0f && rim.gap(p+v*DT)>0f)
        val hit=requireNotNull(Hoop.sweep(p,p+v*DT,v,zero))
        assertEquals(1,hit.rimHits)
        assertTrue(hit.velocity.y>0f && rim.gap(hit.position)>0f)
    }

    @Test fun closeUpReplays() {
        for(i in 5..8) {
            val r=ShotReplay(i)
            val b=r.game
            var depth=0f
            while (!r.finished) {
                r.step()
                for (surface in Hoop.Surface.values()) depth=max(depth,-surface.gap(b.pos))
            }
            val s=requireNotNull(b.shot)
            println("case=$i rim=${s.rimHits} board=${s.boardHits} scored=${s.scored} penetration=$depth")
            assertEquals(0f,depth,.0001f)
            assertEquals(i==5 || i==8,s.scored)
            assertEquals(i==6 || i==7,s.rimHits>0)
            assertEquals(i>=7,s.boardHits>0)
        }
    }
}
