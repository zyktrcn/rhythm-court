package com.example.picodemo.content

import dev.gesture.V
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class NetTest {
    // Distance to the entire rendered cylinder axis, including points between knots.
    private fun penetration(net: BasketNet,center: V): Float = net.cords.maxOf { cord ->
        val a=net[cord.top]
        val axis=net[cord.bottom]-a
        val s=((center-a).dot(axis)/axis.dot(axis)).coerceIn(0f,1f)
        R+.005f-(a+axis*s-center).length()
    }

    @Test fun replayClearance() {
        var worst=0f
        for (i in 0..8) {
            val replay=ShotReplay(i)
            val game=replay.game
            var peak=0f
            var count=0
            while (!replay.finished) {
                replay.step()
                if (abs(game.pos.z-RIM_Z)>.7f) continue
                val depth=penetration(game.net,game.pos)
                if (depth>0f) count++
                peak=max(peak,depth)
            }
            println("shot=$i penetration=$peak ticks=$count")
            worst=max(worst,peak)
        }
        assertEquals(0f,worst,.0001f)
    }

    @Test fun fastOffCenterCrossings() {
        var worst=0f
        var stretch=0f
        for (speed in listOf(3f,7f,11f)) for (side in -1..1) for (direction in -1..1) {
            val net=BasketNet()
            val hooks=List(12){net[it]}
            val v=V(speed*.36f*direction,-speed,speed*.15f)
            val rim=V(.07f*side,RIM_HEIGHT,RIM_Z)
            for (k in 0..ceil(.95f/(speed*DT)).toInt()) {
                val p=rim+v*(k*DT)
                net.step(p,v)
                worst=max(worst,penetration(net,p))
                for ((a,b,len) in net.cords) stretch=max(stretch,(net[a]-net[b]).length()/len)
                for (i in hooks.indices) assertEquals(hooks[i],net[i])
            }
        }
        println("sweep penetration=$worst stretch=$stretch")
        assertEquals(0f,worst,.0001f)
        assertTrue(stretch<1.3f)
    }
}
