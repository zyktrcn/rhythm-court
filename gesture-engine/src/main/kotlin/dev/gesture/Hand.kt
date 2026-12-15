package dev.gesture

import kotlin.math.*

data class V(val x: Float, val y: Float, val z: Float) {
    operator fun plus(v: V) = V(x+v.x,y+v.y,z+v.z)
    operator fun minus(v: V) = V(x-v.x,y-v.y,z-v.z)
    operator fun times(k: Float) = V(x*k,y*k,z*k)
    fun dot(v: V) = x*v.x+y*v.y+z*v.z
    fun length() = sqrt(dot(this))
}

enum class Gesture { FIST, OPEN, POINT, OK, V, WAVE }

// PICO joint order: palm, wrist, thumb (2..5), four five-joint fingers.
data class Features(val extension: List<Float>, val pinch: Float, val pose: Gesture?)

fun features(j: List<V>): Features? {
    if (j.size != 26 || j.any { !it.x.isFinite() || !it.y.isFinite() || !it.z.isFinite() }) return null
    val width = (j[7]-j[22]).length()
    if (width < .01f) return null
    val extension = listOf(2,7,12,17,22).map { base ->
        val path = (base until base+3).sumOf { (j[it+1]-j[it]).length().toDouble() }.toFloat()
        if (path < width*.2f) return null
        (j[base+3]-j[base]).length()/path
    }
    val up = extension.map { it > .90f }
    val down = extension.map { it < .76f }
    val gap = (j[5]-j[10]).length()/width
    val pose = when {
        gap < .32f && up.drop(2).all { it } -> Gesture.OK
        down.drop(1).all { it } -> Gesture.FIST
        up[1] && down.drop(2).all { it } -> Gesture.POINT
        up[1] && up[2] && down[3] && down[4] && (j[10]-j[15]).length() > width*.55f -> Gesture.V
        up.all { it } && gap > .55f -> Gesture.OPEN
        else -> null
    }
    return Features(extension, (1f-gap).coerceIn(0f,1f), pose)
}

data class Timing(
    val holdMs: Long = 240, val openMs: Long = 600,
    val cooldownMs: Long = 500, val waveMs: Long = 1050, val gapMs: Long = 180
) {
    init { require(holdMs >= 0 && openMs >= 0 && cooldownMs >= 0 && waveMs > 0 && gapMs > 0) }
}

class Detector(private val timing: Timing = Timing()) {
    private var candidate: Gesture? = null
    private var since = 0L
    private var last = -1L
    private var latched = false
    private var next = 0L
    private var openSent = false
    private var motionStart = 0L
    private var extreme = 0f
    private var direction = 0
    private var turns = 0
    private var filtered: List<V>? = null
    var current: Features? = null
        private set

    fun feed(points: List<V>, time: Long): Gesture? {
        val valid = features(points) != null
        if (time-last > timing.gapMs || time < last || !valid) {
            candidate = null
            next = 0L
            filtered = null
            current = null
            latched = false
            if (!valid) return null
        }
        last = time
        val old = filtered
        val joints = if (old == null) points.toList() else points.mapIndexed { i,v -> old[i]*.35f + v*.65f }
        filtered = joints
        current = features(joints)
        val pose = current?.pose
        val x = joints[0].x
        if (pose != candidate) {
            candidate = pose
            since = time
            latched = false
            openSent = false
            extreme = x
            direction = 0
            turns = 0
        }
        if (pose == null || latched) return null
        var event = pose
        if (pose == Gesture.OPEN) {
            // Require two direction changes, not a single sweep or a stationary palm.
            if (direction != 0 && time-motionStart > timing.waveMs) {
                turns = 0
                direction = 0
                extreme = x
            }
            val delta = x-extreme
            if (direction*delta > 0f) extreme = x
            else if (abs(delta) > (joints[7]-joints[22]).length()*.72f) {
                if (direction != 0) turns++ else motionStart = time
                direction = if (delta > 0) 1 else -1
                extreme = x
            }
            if (turns >= 2) event = Gesture.WAVE
            else if (openSent || direction != 0 || time-since < timing.openMs) return null
        }
        if (time-since < timing.holdMs || time < next) return null
        if (event == Gesture.OPEN) openSent = true else latched = true
        next = time+timing.cooldownMs
        return event
    }
}
