package com.example.picodemo.content

import dev.gesture.V
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class AirTest {
    private val p=V(0f,1.8f,0f)
    private val v=V(0f,7f,-4f)
    private val zero=V(0f,0f,0f)
    @Test fun dragAndSpin() {
        val drag=Arc(p,v)
        val vacuum=(v.y+sqrt(v.y*v.y+2*G*(p.y-R)))/G
        val back=Arc(p,v,V(15f,0f,0f))
        val top=Arc(p,v,V(-15f,0f,0f))
        println("vacuum=${4*vacuum} drag=${-drag.landing.z} heights=${top.point(.7f).y},${drag.point(.7f).y},${back.point(.7f).y}")
        assertTrue(-drag.landing.z<4*vacuum-.2f)
        assertTrue(back.point(.7f).y>drag.point(.7f).y)
        assertTrue(top.point(.7f).y<drag.point(.7f).y)
        assertEquals(zero,Air.acceleration(zero,v))
    }
    @Test fun mirroredSpinCurvesBothWays() {
        fun curve(w: Float): Float {
            val b=Dribble(false,p,true)
            b.shoot(v,V(0f,w,0f))
            repeat(240){ b.step() }
            val shot=requireNotNull(b.shot)
            assertSame(shot.launch,shot.arc)
            assertTrue((shot.launch.point(1f)-b.pos).length()<.001f)
            return b.pos.x
        }
        val x=curve(15f)
        println("side displacement=$x")
        assertTrue(x<-.05f)
        assertEquals(-x,curve(-15f),.001f)
    }
    @Test fun suspendedNetSlowsBallAndRecovers() {
        val net=BasketNet()
        val start=List(60){net[it]}
        var tug=0f
        var impulse=0f
        repeat(100) { k ->
            val reaction=net.step(V(0f,3.25f-5*k*DT,RIM_Z),V(0f,-5f,0f))
            impulse+=(reaction?.y?:0f)*DT
            for(i in 0..11) assertEquals(start[i],net[i])
            tug=max(tug,start[48].y-net[48].y)
        }
        println("tug=$tug impulse=$impulse")
        assertTrue(tug>.025f && impulse>.02f)
        repeat(360){assertNull(net.step(p,v))}
        for (i in 12..59) assertTrue((start[i]-net[i]).length()<.01f)
    }
    @Test fun onlyBasketContactMovesNet() {
        for(i in listOf(0,4,5)) {
            val replay=ShotReplay(i)
            val net=replay.game.net
            var peak=0f
            while(!replay.finished) {
                replay.step()
                for(j in 48..59) peak=max(peak,RIM_HEIGHT-.44f-net[j].y)
            }
            println("trial=$i peak=$peak")
            assertEquals(i!=0,net.version>0)
            if(i!=0) assertTrue(peak>.02f)
        }
    }
}
