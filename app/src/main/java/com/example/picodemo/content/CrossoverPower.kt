package com.example.picodemo.content

import dev.gesture.V
import kotlin.math.*

/** Eight strokes swap the strong hand halfway through. Only the joint streams
 * are driven here. Both hands see the same uninterrupted Bullet simulation. */
internal class CrossoverPower(val betweenLegs: Boolean=false,private val leadIn: Boolean=false) : PowerSequence {
    // Staggered feet: the right hand receives in front and the left behind.
    private val width=if (betweenLegs) .31f else .265f
    private fun depth(side: Float)=if (betweenLegs) -.17f*side else -.64f
    private fun receive(hard: Boolean)=(if (hard) .65f else .72f)-if (betweenLegs) .08f else 0f
    override val game=Dribble(false,V(width,if (betweenLegs) 1.02f else 1.12f,depth(1f)),true)
    private val trackers=List(2){PalmTracker()}
    private val down=V(0f,-1f,0f)
    private val zero=V(0f,0f,0f)
    private var tick=0
    private val now get()=tick*DT
    private val slow get()=game.taps%32>=16
    override val timeScale get()=if (slow) .5f else 1f
    private fun heavy(i: Int)=((i%2==1) != (i%8>=4))
    override val phase get()=if(game.taps==0) (if(betweenLegs) 50 else 41) else
        (if(slow) 46 else 42)+(if(game.lastLeft) 2 else 0)+(if(heavy(game.taps-1)) 1 else 0)

    private fun smooth(f: Float): Float {
        val k=f.coerceIn(0f,1f)
        return k*k*(3-2*k)
    }

    private inner class Arm(val left: Boolean) {
        val sign=if(left) -1f else 1f
        var index=if(left) (if (leadIn) 5 else 1) else 0
        private val hard get()=heavy(index)
        private val rest get()=V(sign*(width+.078f),receive(hard)+(if(hard) .49f else .21f),depth(sign))
        private var origin=rest
        private var face=down
        private var start=0f
        private var aim=rest
        private var normal=down
        private var contact=0f
        private var speed=0f
        private var attacking=false
        private var oldRoll=0f
        val roll get()=if(attacking) sign*(if(hard) 10f else -2f)*(now-contact+.044f).coerceIn(0f,.065f)
            else oldRoll*(1-smooth((now-start)/.16f))

        fun reach() {
            val b=game
            val g=9.81f
            val rise=b.velocity.y
            val height=min(receive(hard),b.pos.y+rise*rise/(2*g)-.035f)
            val incoming=sqrt(max(0f,rise*rise-2*g*(height-b.pos.y)))
            val time=(rise-incoming)/g
            val hit=b.pos+b.velocity*time+down*(.5f*g*time*time)
            // Estimate the next flight including the floor's rolling impulse.
            val peak=(if(hard) 1.01f else .79f)-if(betweenLegs) .08f else 0f
            val impact=sqrt(2*g*(peak-R))/.84f
            val out=sqrt(max(1f,impact*impact-2*g*(height-R)))
            val fall=(impact-out)/g
            val nextHeight=receive(heavy(index+1))
            val flight=(impact*.84f-sqrt(2*g*(peak-nextHeight)))/g
            val w=b.spin
            val rolling=V(R*w.z,0f,-R*w.x)
            val target=when {
                leadIn && index<4 -> sign*width
                leadIn && index==12 -> 0f
                else -> -sign*width
            }
            val delta=V(target,0f,depth(-sign))-hit.copy(y=0f)+rolling*(flight*2/7)
            val v=delta*(1f/(fall+flight*5/7))
            val prior=b.velocity.copy(y=incoming)
            val impulse=v.copy(y=-out)-prior
            normal=impulse.unit()
            aim=hit-normal*R
            val gain=strokeGain(rest.y-aim.y)
            speed=((impulse.length()/1.4f+prior.dot(normal))/gain).coerceIn(.6f,4f)
            start=now
            contact=start+time
            attacking=true
        }

        fun pose(): Palm {
            if(!attacking) {
                val k=smooth((now-start)/.19f)
                return Palm(origin+(rest-origin)*k,zero,(face+(down-face)*k).unit(),left)
            }
            val tail=.052f
            val duration=(contact-start-tail).coerceAtLeast(.01f)
            val k=((now-start)/duration).coerceIn(0f,1f)
            val end=aim-normal*(speed*tail)
            val p=if(now>=contact-tail) aim+normal*(speed*(now-contact).coerceAtMost(.04f))
                else rest+(end-rest)*smooth(k)-normal*(speed*duration*k*k*(1-k))
            return Palm(p,zero,(down+(normal-down)*smooth(k)).unit(),left)
        }

        fun recover() {
            val palm=pose()
            origin=palm.p
            face=palm.down
            oldRoll=roll
            start=now
            attacking=false
            index+=if (leadIn && index<4) 1 else 2
        }
    }

    private val arms=listOf(Arm(true),Arm(false))
    override fun visual(left: Boolean)=arms[if(left) 0 else 1].pose()
    override fun wristDegrees(left: Boolean)=-arms[if(left) 0 else 1].roll*180f/PI.toFloat()

    override fun step() {
        val ms=tick*1000.0/240
        if(tick%4==0) arms.forEachIndexed { i,arm ->
            trackers[i].sample(skeleton(arm.pose(),0f,arm.roll),arm.left,ms)
        }
        val taps=game.taps
        val bounces=game.bounces
        game.trackedStep(trackers,ms,false,false)
        if(game.taps!=taps) arms[if(game.lastLeft) 0 else 1].recover()
        tick++
        if(game.bounces!=bounces && !(leadIn && game.taps>=13)) {
            val left=game.taps%2==1 && (!leadIn || game.taps>4)
            arms[if(left) 0 else 1].reach()
        }
    }
}
