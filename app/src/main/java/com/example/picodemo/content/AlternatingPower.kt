package com.example.picodemo.content

import dev.gesture.V
import kotlin.math.*

/** One uninterrupted flight sequence. The controller only moves the simulated hand. */
internal class AlternatingPower: PowerSequence {
    private val slow get()=game.taps%32>=16
    override val timeScale get()=if(slow) .5f else 1f
    override val phase get()=when {
        game.taps==0 -> 36
        else -> (if (slow) 39 else 37) + if (game.taps%2==0) 1 else 0
    }
    override fun wristDegrees(left: Boolean)=if(left) 0f else -roll*180f/PI.toFloat()
    override val game=Dribble(false,V(.21f,1.25f,-.58f),true)
    private val trackers=List(2){ PalmTracker() }
    private var tick=0
    private var start=0f
    private var contact=0f
    private var endY=0f
    private var speed=0f
    private var previousY=1.06f
    private var previousRoll=0f
    private val lane=V(.21f,0f,-.58f)
    private val down=V(0f,-1f,0f)
    private var previousXZ=lane
    private var previousNormal=down
    private var aim=lane
    private var normal=down
    private var returning=true
    private val heavy get()=game.taps%2==1
    private val top get()=if (heavy) 1.12f else 1.05f
    private val now get()=tick*DT
    private val twistRate get()=if (heavy) 9f else -3f

    private fun plan() {
        val b=game
        val rise=b.velocity.y
        val g=9.81f
        // Meet a high rebound earlier and reach further down for a low one.
        val height=min(if (heavy) .60f else .81f,b.pos.y+rise*rise/(2*g)-.035f)
        val incoming=sqrt(max(0f,rise*rise-2*g*(height-b.pos.y)))
        start=now
        contact=now+(rise-incoming)/g
        endY=height+R
        val goal=if (heavy) 1.00f else .72f
        val out=sqrt(max(1f,2*g*((goal-R+.02f)/(.84f*.84f)-(height-R))))
        val gain=strokeGain(top-endY)
        speed=((out-.4f*incoming)/(1.4f*gain)).coerceIn(.75f,3.8f)
        // Tilt the palm to return the next bounce to the same lane. Do not
        // chase the ball laterally at impact, which would reinforce its drift.
        val v=b.velocity.copy(y=0f)
        val hit=b.pos.copy(y=0f)+v*(contact-now)
        val correction=((lane-hit)*2.5f-v*1.25f).limit(.65f)
        normal=(down+correction*(1f/(incoming+out))).unit()
        aim=hit-normal.copy(y=0f)*R
        returning=false
    }

    private fun smooth(t: Float): Float {
        val k=t.coerceIn(0f,1f)
        return k*k*(3-2*k)
    }

    private fun handY(): Float {
        if (returning) return previousY+(top-previousY)*smooth((now-start)/.102f)
        // Cubic approach followed by a constant-speed contact window.
        val tail=.045f
        val elapsed=now-contact
        if (elapsed>=-tail) return endY-speed*elapsed.coerceAtMost(.04f)
        val duration=contact-start-tail
        val k=(now-start)/duration
        return top+(endY+speed*tail-top)*smooth(k)+speed*duration*k*k*(1-k)
    }

    private val roll get()=if (returning) previousRoll*(1-smooth((now-start)/.102f))
        else twistRate*(now-contact+.042f).coerceIn(0f,.075f)

    override fun visual(left: Boolean): Palm {
        val zero=V(0f,0f,0f)
        if (left) return Palm(V(-.32f,.91f,-.54f),zero,down,true)
        val k=smooth((now-start)/.10f)
        val xz=previousXZ+((if(returning) lane else aim)-previousXZ)*k
        val face=previousNormal+((if(returning) down else normal)-previousNormal)*k
        return Palm(xz.copy(y=handY()),zero,face.unit())
    }

    override fun step() {
        val ms=tick*1000.0/240
        if (tick%4==0) trackers[1].sample(skeleton(visual(false),0f,roll),false,ms)
        val taps=game.taps
        val bounces=game.bounces
        val pose=visual(false)
        val angle=roll
        game.trackedStep(trackers,ms,false,false)
        tick++
        if (game.taps!=taps) {
            previousXZ=pose.p.copy(y=0f)
            previousNormal=pose.down
            previousY=pose.p.y
            previousRoll=angle
            start=now
            returning=true
        }
        if (game.bounces!=bounces) {
            previousXZ=pose.p.copy(y=0f)
            previousNormal=pose.down
            plan()
        }
    }
}
