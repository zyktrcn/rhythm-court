package com.example.picodemo.content

import dev.gesture.V

internal interface PowerSequence {
    val game: Dribble
    val phase: Int
    val timeScale: Float
    fun wristDegrees(left: Boolean): Float=0f
    fun visual(left: Boolean): Palm
    fun step()
}

/** Independent trials, identical inbound flight and final hand velocity.
 * Only the distance travelled before the last 33 ms changes. */
internal class PowerReplay(val level: Int,private val brush: Float=-.85f): PowerSequence {
    override val phase get()=33+level
    override val timeScale get()=2f/3f
    override val game=Dribble(false,V(.27f,1.03f,-.58f),true)
    private val trackers=List(2){ PalmTracker() }
    private var tick=0
    val finished get()=tick>=552
    private val amplitude=floatArrayOf(.08f,.24f,.40f)[level]

    override fun visual(left: Boolean): Palm {
        val down=V(0f,-1f,0f)
        val zero=V(0f,0f,0f)
        if (left) return Palm(V(-.35f,.92f,-.55f),zero,down,true)
        val t=(tick-172)*DT
        fun smooth(a: Float,b: Float): Float {
            val u=((t-a)/(b-a)).coerceIn(0f,1f)
            return u*u*(3-2*u)
        }
        val remaining=(-t).coerceAtLeast(0f)
        val speed=2.1f
        val tail=8*DT
        val duration=2*(amplitude/speed-tail)
        val u=((remaining-tail)/duration).coerceIn(0f,1f)
        val lift=if (remaining<=tail) remaining*speed else
            tail*speed+(amplitude-tail*speed)*u*(2-u)
        val withdraw=smooth(.025f,.225f)
        val x=.27f+brush*t.coerceIn(-.06f,.025f)+.13f*(1-smooth(-.52f,-.36f)+withdraw)
        val y=.86f+lift-speed*t.coerceIn(0f,.025f)+.17f*withdraw
        return Palm(V(x,y,-.58f),zero,down)
    }

    override fun step() {
        val now=tick*1000.0/240
        if (tick%4==0) trackers[1].sample(skeleton(visual(false),0f),false,now)
        game.trackedStep(trackers,now,false,false)
        tick++
    }
}
