package dev.gesture

/** Ordered 3D path in metres. A failed or overlong recording is never truncated into a template. */
class TrajectoryRecorder(private val capacity: Int = 256) {
    init { require(capacity in 3..4096) }
    private val points = mutableListOf<V>()
    private var invalid = false
    fun add(point: V) {
        if (invalid) return
        if (!point.length().isFinite() || points.size >= capacity) invalid = true
        else if (points.isEmpty() || (points.last()-point).length() > .001f) points.add(point)
    }
    fun reset() { points.clear(); invalid = false }
    fun finish(minMetres: Float = .04f): Trajectory? {
        require(minMetres > 0)
        if (invalid || points.size < 3) return null
        val distance = FloatArray(points.size)
        for (i in 1..points.lastIndex)
            distance[i] = distance[i-1]+(points[i]-points[i-1]).length()
        val length = distance.last()
        if (!length.isFinite() || length < minMetres) return null
        // Equal arc length spacing removes sampling speed, translation and uniform scale.
        var k = 1
        return Trajectory(List(32) { i ->
            val s = length*(i/31f)
            while (k < distance.lastIndex && distance[k] < s) k++
            val t = (s-distance[k-1])/(distance[k]-distance[k-1])
            (points[k-1]+(points[k]-points[k-1])*t-points.first())*(1f/length)
        })
    }
}

class Trajectory internal constructor(private val path: List<V>) {
    /** Export normalized samples only, without room coordinates or hand skeletons. */
    fun samples(): List<V> = path.toList()

    companion object {
        fun restore(points: List<V>): Trajectory {
            require(points.size == 32 && points.first().length() < .0001f)
            require(points.all { it.length() <= 1.001f })
            require(points.any { it.length() > .001f })
            return Trajectory(points.toList())
        }
    }

    /** Lower is closer. Direction and orientation are intentionally preserved. */
    fun error(other: Trajectory): Float =
        path.indices.sumOf { (path[it]-other.path[it]).length().toDouble() }.toFloat()/path.size
}
