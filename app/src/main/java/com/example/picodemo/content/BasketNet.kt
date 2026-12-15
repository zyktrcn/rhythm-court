package com.example.picodemo.content

import dev.gesture.V
import kotlin.math.*

/** Four staggered rows suspended from twelve fixed hooks. Coordinates in metres. */
internal class BasketNet {
    private val rest=Array(60) { i ->
        val row=i/12
        val a=PI.toFloat()*(i%12+.5f*(row%2))/6
        val r=if (row==0) RIM_RADIUS else .225f-.03f*row
        V(r*cos(a),RIM_HEIGHT-.11f*row,RIM_Z+r*sin(a))
    }
    private val zero=V(0f,0f,0f)
    private val nodes=rest.copyOf()
    private val speeds=Array(60){zero}
    data class Cord(val top: Int,val bottom: Int,val length: Float)
    val cords=List(96) { k ->
        val i=k/2
        val row=i/12
        val shift=if (row%2==0) -1 else 1
        val j=(row+1)*12+(i+12+k%2*shift)%12
        Cord(i,j,(rest[i]-rest[j]).length())
    }
    operator fun get(i: Int)=nodes[i]
    var version=0
        private set
    private var awake=0
    private val clearance=R+.005f+.001f // mesh radius and 1 mm numerical margin
    private val knotMass=.009f

    // Resolve a sphere against the nearest point on each moving cord. Barycentric
    // weights split the constraint between the endpoints. Hooks have zero mobility.
    private fun constrain(center: V,v: V): V? {
        var total=zero
        var contact=false
        for (pass in 0 until 8) {
            var changed=false
            for ((a,b) in cords) {
                val edge=nodes[b]-nodes[a]
                val offset=nodes[a]-center
                val t=(-offset.dot(edge)/edge.dot(edge).coerceAtLeast(1e-9f)).coerceIn(0f,1f)
                val delta=offset+edge*t
                val sq=delta.dot(delta)
                if (sq>=clearance*clearance) continue
                val u=if (a<12) 0f else 1f-t
                val weight=u*u+t*t
                if (weight<1e-5f) continue
                val distance=sqrt(sq)
                val n=if (distance>1e-6f) delta*(1f/distance) else v.unit()
                val correction=n*((clearance-distance)/weight)
                if (a>=12) nodes[a]+=correction*u
                nodes[b]+=correction*t
                changed=true
                contact=true
                // Only approaching contact generates momentum. Position iterations
                // must not repeatedly charge the ball for the same impact.
                // Bullet handles the rigid rim. Fade the net impulse at a fixed hook.
                val relative=v+total*(1f/MASS)-speeds[a]*u-speeds[b]*t
                val closing=relative.dot(n)
                if (closing<=0f) continue
                val tangent=relative-n*closing
                val impulse=(n*closing+(tangent*.32f).limit(.45f*closing))*
                    (1f/(max(.45f,weight)/knotMass+1f/MASS))
                if (a>=12) speeds[a]+=impulse*(u/knotMass)
                speeds[b]+=impulse*(t/knotMass)
                total-=impulse
            }
            if (!changed) break
        }
        return if (contact) total else null
    }

    // Limit extension under oblique impact. Remove the separating component
    // of velocity when a strand becomes taut, retaining its swinging motion.
    private fun tension() {
        for ((a,b,len) in cords) {
            val d=nodes[b]-nodes[a]
            val length=d.length()
            if (length<=len*1.16f) continue
            val axis=d*(1f/length)
            val share=if (a<12) 1f else .5f
            val shift=axis*((length-len*1.16f)*share)
            val dv=axis*(max(0f,(speeds[b]-speeds[a]).dot(axis))*share)
            nodes[b]-=shift
            speeds[b]-=dv
            if (a>=12) {
                nodes[a]+=shift
                speeds[a]+=dv
            }
        }
    }

    // Return reaction force on the ball. The rest shape includes static sag.
    fun step(center: V,v: V): V? {
        val near=abs(center.z-RIM_Z)<.65f && abs(center.x)<.65f &&
            center.y in RIM_HEIGHT-1f..RIM_HEIGHT+.15f
        if (!near && awake==0) return null
        var force=zero
        var touching=false
        for (i in 12..59) {
            val d=nodes[i]-rest[i]
            speeds[i]=speeds[i]*.972f-d*(115f*DT)
        }
        // Transfer load around each row, including the open bottom hem.
        for (i in 12..59) {
            val j=if (i%12==11) i-11 else i+1
            val impulse=((nodes[j]-rest[j])-(nodes[i]-rest[i]))*(390f*DT)
            speeds[i]+=impulse
            speeds[j]-=impulse
        }
        for ((a,b,len) in cords) {
            val d=nodes[b]-nodes[a]
            val stretch=d.length()-len
            if (stretch<=0f) continue
            val impulse=d.unit()*(stretch*1300f*DT)
            speeds[b]-=impulse
            if (a>=12) speeds[a]+=impulse
        }
        // Subdivide fast crossings so a knot cannot jump across the ball in a tick.
        val steps=if (near) ceil(v.length()*DT/.006f).toInt().coerceIn(1,12) else 1
        val h=DT/steps
        for (k in 1..steps) {
            for (i in 12..59) nodes[i]+=speeds[i]*h
            tension()
            if (near) {
                val impulse=constrain(center-v*((steps-k)*h),v+force*(DT/MASS)) ?: continue
                force+=impulse*(1f/DT)
                touching=true
            }
        }
        if (touching) awake=480
        if (awake>0) {
            version++
            if (--awake==0) {
                rest.copyInto(nodes)
                speeds.fill(zero)
            }
        }
        return if (touching) force else null
    }
}
