package com.example.picodemo.content

import dev.gesture.V
import dev.gesture.features
import kotlin.math.abs

/** Measured joints provide a moving constraint, never a new rigid-body pose. */
internal class Pickup {
    private val zero=V(0f,0f,0f)
    private val releases=ReleaseWindow()
    private var candidate=-1
    private var since=0.0
    private var last=-1.0
    private var age=0f
    private var previous=zero
    private val normals=arrayOfNulls<V>(2)
    var movingCatch=false
        private set
    var owner=-1
        private set
    val held get() = owner>=0
    val twoHanded get() = normals.all { it!=null }
    var target=zero
        private set
    var travel=zero
        private set
    var roll=zero
        private set
    var maxForce=0f
        private set

    fun advance() {
        age+=DT
        if (age<=.024f) target+=travel*DT
        else { travel=zero; roll=zero }
    }

    private fun drop(b: Dribble,lost: Boolean) {
        b.releasePickup(lost)
        releases.clear()
        normals.fill(null)
        owner=-1
        candidate=-1
    }

    fun slip(b: Dribble) = drop(b,false)
    fun expire(b: Dribble,now: Double) {
        if (held && now-last>130) drop(b,true)
    }

    private data class Contact(val center: V,val normal: V,val capacity: Float)

    // Approximate contact patches from tip positions. A closed fist has no span.
    private fun contact(j: List<V>,left: Boolean,b: Dribble,floor: Boolean): Contact? {
        val fingers=features(j)?.extension ?: return null
        val n=palmNormal(j,left)
        val delta=b.pos-j[0]
        if (delta.length() !in .075f.. .17f || delta.dot(n)<.78f*delta.length() ||
            (floor && delta.y>-.035f)) return null
        val center=j[0]+n*R
        if ((center-b.pos).length()>.072f) return null
        fun touches(i: Int) = abs((j[i]-b.pos).length()-R)<.038f &&
            abs((j[i]-center).length()-R)<.024f && (j[i]-j[0]).dot(n)>.012f
        val tips=listOf(10,15,20,25).filterIndexed { k,i ->
            touches(i) && fingers[k+1]<.988f && (j[i]-j[i-3]).dot(n)>.014f
        }
        if (tips.size<3) return null
        val spread=tips.maxOf { a -> tips.maxOf { c -> (j[a]-j[c]).length() } }
        if (spread<.042f) return null
        val thumb=j[5]-j[0]
        val across=(j[7]-j[22]).unit()
        val span=tips.maxOf { (j[it]-j[5]).length() }
        val opposed=touches(5) && thumb.dot(across)>.025f &&
            tips.any { (j[it]-j[0]).dot(across)<-.018f } && span>=.135f
        // Force is an estimate from wrap and support angle, not a pressure reading.
        val support=if (n.y>.55f) 18f else 0f
        val pinch=if (opposed) 8f+((span-.135f)*380f).coerceIn(0f,14f) else 0f
        return Contact(center,n,maxOf(support,pinch))
    }

    fun update(b: Dribble,hands: List<List<V>>,headDrop: Float,now: Double) {
        expire(b,now)
        if (b.shot?.flying==true) return
        val floor=b.paused
        if (!held && (if (floor) !headDrop.isFinite() || headDrop<.24f
            else b.settling || b.bounces==0 || b.velocity.y<=0f || b.pos.y<.28f)) {
            candidate=-1
            return
        }
        val frame=Array<Contact?>(2) { i -> contact(hands.getOrNull(i).orEmpty(),i==0,b,floor) }
        val a=frame[0]
        val c=frame[1]
        val pair=a!=null && c!=null && a.normal.dot(c.normal)<-.35f &&
            (a.center-c.center).length()<.085f
        fun valid(i: Int)=frame[i]?.let { pair || it.capacity>0f }==true
        val side=if (held && valid(owner)) owner else (0..1).firstOrNull(::valid)
        if (side==null) {
            candidate=-1
            if (held && !hands.getOrNull(owner).isNullOrEmpty()) {
                val j=hands[owner]
                if (features(j)?.extension?.drop(1)?.count { it>.91f }==4)
                    releases.release(b,j,now)
                slip(b)
            }
            return
        }
        val first=!held
        if (first) {
            if (candidate!=side || now-last>65) { candidate=side; since=now }
            last=now
            if (now-since < (if (floor) 90 else 25)) return
            movingCatch=!floor
            b.gather()
            candidate=-1
        }
        val dt=((now-last)*.001).toFloat()
        if (!first && dt<=0f) return
        val hand=frame[side]!!
        val next=if (pair) (a!!.center+c!!.center)*.5f else hand.center
        val old=normals[side]
        travel=if (first || dt>.065f) zero else ((next-previous)*(1f/dt)).limit(4f)
        roll=if (old==null || dt>.065f) zero else (old.cross(hand.normal)*(1f/dt)).limit(12f)
        if (owner!=side) releases.clear()
        releases.sample(now,next,hand.normal)
        owner=side
        normals[side]=hand.normal
        normals[1-side]=if (pair) frame[1-side]?.normal else null
        maxForce=if (pair) 42f else hand.capacity
        target=next
        previous=next
        age=0f
        last=now
    }
}
