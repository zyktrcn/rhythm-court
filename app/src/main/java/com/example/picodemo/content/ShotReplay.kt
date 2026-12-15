package com.example.picodemo.content

import dev.gesture.V
import kotlin.math.*

/** Each trial starts with the same rebound and two-hand catch. Only the
 * measured joint trajectory changes between trials. */
internal class ShotReplay(val index: Int,private val flick: Float=1f,val full: Boolean=false): PowerSequence {
    private val lead=if (full) CrossoverPower(leadIn=true) else null
    private var catchPoint: V?=null
    val dribbling get()=full && catchPoint==null
    override val game=lead?.game ?: Dribble(false,V(0f,1.94f,-.47f),true)
    private val trackers=List(2){PalmTracker()}
    private val base=V(0f,1.32f,-.47f)
    private var tick=-96
    private val elapsed get()=tick*DT
    private val t get()=elapsed-1f
    val closed get()=tick<240 && (!full || tick>=-48)
    override fun wristDegrees(left: Boolean)=if (dribbling) checkNotNull(lead).wristDegrees(left) else 0f
    val pitchDegrees: Float get() {
        fun smooth(t: Float): Float {
            val k=t.coerceIn(0f,1f)
            return k*k*(3-2*k)
        }
        if (dribbling) return 36f
        if (full && t<-.42f) return 36f-43f*smooth((t+1.16f)/.74f)
        return -7f-13f*smooth((t+.12f)/.48f)*(1-smooth((t-.74f)/.64f))
    }
    private var landedAt=Float.POSITIVE_INFINITY
    val finished get()=if (index in 5..7) t>=2.02f else elapsed-landedAt>=.84f || elapsed>=6f
    val closeUp get()=index>=5
    override val timeScale get()=if (closeUp && t in 1.1f..1.93f) .25f else 1f
    override val phase get()=when {
        dribbling -> if (game.taps<5) 0 else 5
        full && tick<100 -> 29
        full && tick<240 -> 25
        closeUp -> 59+(index-5)
        game.shot?.scored==true -> 56
        game.shot?.actual!=null -> 57
        else -> 51+index
    }
    private val yaw=floatArrayOf(0f,-14f,14f,0f,0f)[index.coerceAtMost(4)]*PI.toFloat()/180f
    private val speed=floatArrayOf(1.75f,2.53f,2.53f,2.67f,2.53f,2.53f,2.48f,2.67f,2.63f)[index]
    private val angle=60f*PI.toFloat()/180f
    private val dir=V(sin(yaw)*cos(angle),sin(angle),-cos(yaw)*cos(angle))

    init {
        if (!full) repeat(240) {
            if (game.bounces==0 || game.pos.y<1.27f) game.step()
        }
        while (!full && tick<0) step()
        if (closeUp) while (t<1.06f) step()
    }

    override fun visual(left: Boolean): Palm {
        if (dribbling) return checkNotNull(lead).visual(left)
        val side=if (left) -1f else 1f
        val u=(t+.36f).coerceIn(0f,.36f)
        val push=if (u<.22f) u*u/.44f else u-.11f
        val fall=(t/.52f).coerceIn(0f,1f)
        val k=fall*fall*(3-2*fall)
        val lift=((tick+48)/158f).coerceIn(0f,1f)
        val center=base+dir*(speed*push)+((catchPoint ?: base)-base)*(1-lift*lift*(3-2*lift))
        val tilt=(t+.115f).coerceIn(0f,.16f)*6f*flick
        val n=V(-.84f*side,.543f*cos(tilt),-.543f*sin(tilt)).unit()
        val rest=V(side*.35f,.94f,-.48f)
        val hand=center-n*R+dir*(t.coerceIn(0f,.11f)*.72f)
        if (full && tick< -48) {
            val start=checkNotNull(lead).visual(left)
            val q=(tick+96)/48f
            val reach=q*q*(3-2*q)
            return Palm(start.p+(hand-start.p)*reach,start.velocity,(start.down+(n-start.down)*reach).unit(),left)
        }
        return Palm(hand+(rest-hand)*k,V(0f,0f,0f),(n*(1-k)+V(0f,-k,0f)).unit(),left)
    }

    override fun step() {
        if (dribbling) {
            checkNotNull(lead).step()
            if (game.taps==13 && game.bounces>=14) {
                val dt=.215f
                catchPoint=game.pos+game.velocity*dt-V(0f,G*dt*dt*.5f,0f)
            }
            return
        }
        val ms=if (full) game.time*1000.0 else (tick+96)*1000.0/240
        if (tick%4==0) {
            val joints=List(2){gripJoints(visual(it==0),closed)}
            game.pickup.update(game,joints,0f,ms)
            trackers.forEachIndexed { i,h -> h.sample(joints[i],i==0,ms) }
        }
        game.trackedStep(trackers,ms,false,false)
        if (game.shot?.actual!=null && !landedAt.isFinite()) landedAt=elapsed
        tick++
    }
}
