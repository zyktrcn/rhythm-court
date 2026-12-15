package com.example.picodemo.content

import dev.gesture.V
import kotlin.math.abs

/** The clock and hand pattern are learned only from observed contacts. */
internal class Cadence {
    private data class Hit(val time: Float,val bounce: Int,val center: V,val palm: Palm,val rise: Float)
    private val hits = ArrayDeque<Hit>()
    private var used = 0
    private var period = 0f

    fun clear() {
        hits.clear()
        used = 0
        period = 0f
    }

    fun observe(t: Float,bounce: Int,p: V,h: Palm,rise: Float) {
        if (h.predicted || used>0) clear()
        if (h.predicted) return
        if (hits.size==4) hits.removeFirst()
        hits.addLast(Hit(t,bounce,p,h,rise))
        period = 0f
        if (hits.size<4) return
        val gaps = hits.zipWithNext { a,b -> b.time-a.time }
        val median = gaps.sorted()[1]
        if (median !in .28f.. .70f || gaps.any { abs(it-median)>.12f*median }) return
        if (hits.zipWithNext().any { (a,b) -> b.bounce!=a.bounce+1 }) return
        for (i in 0..1) {
            val a=hits[i]
            val b=hits[i+2]
            if (a.palm.left!=b.palm.left || (a.center-b.center).length()>.10f ||
                a.palm.down.dot(b.palm.down)<.94f || abs(a.palm.velocity.length()-b.palm.velocity.length())>.75f) return
        }
        period = median
    }

    fun predict(t: Float,bounce: Int,p: V,v: V): Palm? {
        if (period==0f || used>=3) return null
        val anchor=hits.last()
        val elapsed=t-anchor.time
        val error=elapsed-(used+1)*period
        if (elapsed>1.8f || error>.07f || bounce>anchor.bounce+used+1) {
            clear()
            return null
        }
        if (error<-.06f || bounce!=anchor.bounce+used+1 || v.y<=0f) return null
        val ref=hits[2+used%2]
        if ((p-ref.center).length()>.115f || v.y>ref.rise+.025f || v.y<ref.rise-.45f) return null
        // Replay a learned stroke only when the ball returns to its contact zone.
        val h=ref.palm
        return h.copy(p=p-h.down*R,predicted=true)
    }

    val exhausted get() = used>=3
    fun accepted() { used++ }
}
