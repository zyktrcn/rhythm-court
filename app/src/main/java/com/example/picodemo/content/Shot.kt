package com.example.picodemo.content

import dev.gesture.V
import kotlin.math.*

internal const val RIM_HEIGHT=3.05f
internal const val RIM_Z=-5.99f
internal const val RIM_RADIUS=.235f

// SI units. Tunable still-air model with bounded spin lift.
internal object Air {
    private const val areaFactor=.5f*1.2f*3.141593f*R*R/MASS
    val decay=.92f.pow(DT)
    fun acceleration(v: V,w: V): V {
        val speed=v.length()
        if (speed==0f) return v
        val lift=(w.cross(v)*(.8f*R)).limit(.35f*speed*speed)
        return (lift-v*(.47f*speed))*areaFactor
    }
}

// Match Bullet's semi-implicit step and angular damping until the next contact.
internal class Arc(val origin: V,val velocity: V,spin: V=V(0f,0f,0f)) {
    private val points=ArrayList<V>(512)
    val duration: Float
    val landing: V
    init {
        var w=spin
        var v=velocity
        var p=origin
        points.add(p)
        do {
            v+=(Air.acceleration(v,w)-V(0f,G,0f))*DT
            p+=v*DT
            w*=Air.decay
            points.add(p)
        } while (p.y>R && points.size<1200)
        val last=points[points.lastIndex-1]
        val fraction=((last.y-R)/(last.y-p.y).coerceAtLeast(1e-6f)).coerceIn(0f,1f)
        duration=(points.lastIndex-1+fraction)*DT
        landing=(last+(p-last)*fraction).copy(y=R)
    }
    fun point(t: Float): V {
        if (t>=duration) return landing
        val step=t.coerceAtLeast(0f)/DT
        val i=step.toInt().coerceAtMost(points.lastIndex-1)
        return points[i]+(points[i+1]-points[i])*(step-i)
    }
}

internal class Shot(val launch: Arc,val angular: V) {
    val rpm=angular.length()*30f/PI.toFloat()
    val yaw=atan2(launch.velocity.x,-launch.velocity.z)*180f/PI.toFloat()
    var rimHits=0
    var boardHits=0
    var arc=launch
        private set
    var scored=false
        private set
    var actual: V?=null
        private set
    val flying get()=actual==null
    private var netTicks=0
    fun observe(old: V,position: V,incoming: V,outgoing: V,spin: V=angular,
                air: V=V(0f,0f,0f),inNet: Boolean=false) {
        if (!flying) return
        if (old.y>RIM_HEIGHT && position.y<=RIM_HEIGHT) {
            val at=old+(position-old)*((old.y-RIM_HEIGHT)/(old.y-position.y))
            if (hypot(at.x,at.z-RIM_Z)<RIM_RADIUS-R) scored=true
        }
        if (incoming.y<0f && position.y<=R+.035f && outgoing.y>0f) {
            actual=position.copy(y=R)
        } else if (inNet) {
            if (netTicks++%8==0) arc=Arc(position,outgoing,spin)
        } else if (netTicks>0 || (outgoing-incoming-(air-V(0f,G,0f))*DT).length()>.025f) {
            netTicks=0
            // A board or rim contact starts a new free-flight segment.
            arc=Arc(position,outgoing,spin)
        }
    }
}

/** The grip supplies observed ball-center samples, never extrapolated joints. */
internal class ReleaseWindow {
    private data class Sample(val ms: Double,val center: V,val normal: V)
    private val history=ArrayDeque<Sample>()
    fun clear()=history.clear()
    fun sample(ms: Double,center: V,normal: V) {
        val prev=history.lastOrNull()
        if (prev!=null && (ms-prev.ms !in 1.0..50.0 ||
            (center-prev.center).length()>(ms-prev.ms)*.0055)) clear()
        history.addLast(Sample(ms,center,normal))
        while (ms-history.first().ms>85) history.removeFirst()
    }

    fun release(b: Dribble,j: List<V>,now: Double) {
        if (history.size<3 || b.pos.y<1.05f) return
        val first=history.first()
        val last=history.last()
        val span=last.ms-first.ms
        if (span<30 || now-last.ms !in 0.0..50.0 || (j[0]-b.pos).length()>.24f) return
        val hand=(last.center-first.center)*(1000.0/span).toFloat()
        if (hand.y<.65f || hand.z>-.5f || b.velocity.y<.35f || b.velocity.z>-.25f) return
        // A bounded follow-through impulse extends the measured push. No aim correction.
        val launch=(hand*.8f+b.velocity*.2f)*3.45f
        val wrist=first.normal.cross(last.normal)*(1000.0/span).toFloat()
        val axis=V(-hand.z,0f,hand.x).unit()
        val spin=axis*(launch.length()*1.05f)+wrist*(-1.6f)+b.spin*.35f
        b.shoot(launch.limit(12f),spin.limit(30f))
    }
}
