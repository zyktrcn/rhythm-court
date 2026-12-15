package dev.gesture

import kotlin.math.*

/** Scale relative to engagement, angles relative to the previous frame, in degrees. */
data class PinchTransform(val ratio: Float, val yaw: Float, val roll: Float, val span: Float, val began: Boolean)

class TwoHandPinch {
    private var since = -1L
    private var last = -1L
    private var baseline = 0f
    private var previous = V(0f,0f,0f)
    val active get() = baseline > 0f

    fun reset() {
        since = -1L
        last = -1L
        baseline = 0f
    }

    private fun tip(j: List<V>): V? {
        val f = features(j) ?: return null
        if (f.pose == Gesture.FIST || f.pinch < (if (active) .52f else .72f)) return null
        return (j[5]+j[10])*.5f
    }

    /** Input in metres, in the same right-handed frame as the object. */
    fun step(left: List<V>, right: List<V>, now: Long): PinchTransform? {
        if (last >= 0 && now-last !in 0L..160L) reset()
        val a = tip(left)
        val b = tip(right)
        if (a == null || b == null) { reset(); return null }
        val d = b-a
        val span = d.length()
        // The twist angle becomes undefined when looking along the hand-to-hand axis.
        if (!span.isFinite() || span < .08f || hypot(d.x,d.y) < .045f) { reset(); return null }
        if (last >= 0 && (d-previous).length() > .18f) reset()
        val before = previous
        previous = d
        last = now
        if (since < 0) since = now
        if (now-since < 80L) return null
        if (!active) {
            baseline = span
            return PinchTransform(1f,0f,0f,span,true)
        }
        fun depth(v: V) = atan2(-v.z,hypot(v.x,v.y))
        val roll = atan2(before.x*d.y-before.y*d.x,before.x*d.x+before.y*d.y)
        val degrees = 180f/PI.toFloat()
        return PinchTransform(span/baseline,(depth(d)-depth(before))*degrees,roll*degrees,span,false)
    }
}
