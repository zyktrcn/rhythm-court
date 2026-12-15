package dev.gesture

enum class Source { LEFT, RIGHT, BOTH }
data class Hand(val joints: List<V>, val features: Features)
data class Frame(val timeMs: Long, val left: Hand?, val right: Hand?) {
    val source = when {
        left != null && right != null -> Source.BOTH
        left != null -> Source.LEFT
        right != null -> Source.RIGHT
        else -> null
    }
    val single get() = if (source == Source.BOTH) null else left ?: right
}
data class Event(val id: String, val frame: Frame)

/** One stream per engine. Register and feed on one thread. Equal priorities use registration order. */
class GestureEngine(private val timing: Timing = Timing(), builtIns: Boolean = true) {
    private interface Rule {
        fun match(frame: Frame): String?
        fun reset()
    }
    private class Entry(val ids: Set<String>, val priority: Int, val rule: Rule)
    private val entries = mutableListOf<Entry>()
    private val bindings = mutableMapOf<String,(Event)->Unit>()
    private val sequences = linkedMapOf<String,SequenceRule>()
    private val history = ArrayDeque<Pair<String,Long>>()
    private var source: Source? = null
    private var last = -1L

    init {
        if (builtIns) add(Gesture.entries.map { it.name }.toSet(),0,object : Rule {
            var detector = Detector(timing)
            override fun match(frame: Frame) = frame.single?.let { detector.feed(it.joints,frame.timeMs)?.name }
            override fun reset() { detector = Detector(timing) }
        })
    }

    private fun known(id: String) = entries.any { id in it.ids } || id in sequences
    private fun add(ids: Set<String>, priority: Int, rule: Rule) {
        require(ids.all { it.isNotBlank() && !known(it) }) { "Duplicate or empty gesture ID" }
        entries.add(Entry(ids,priority,rule))
    }

    /** A held condition triggers once, including when suppressed by a higher-priority candidate. */
    fun register(id: String, priority: Int = 0, holdMs: Long = 0, cooldownMs: Long = 0,
                 condition: (Frame)->Boolean) {
        require(holdMs >= 0 && cooldownMs >= 0)
        add(setOf(id),priority,object : Rule {
            var since = -1L
            var fired = false
            var next = 0L
            override fun reset() { since = -1; fired = false; next = 0 }
            override fun match(frame: Frame): String? {
                if (!condition(frame)) { since = -1; fired = false; return null }
                if (since < 0) since = frame.timeMs
                if (fired || frame.timeMs-since < holdMs || frame.timeMs < next) return null
                fired = true
                next = frame.timeMs+cooldownMs
                return id
            }
        })
    }

    /** Record while point returns a value. Match on release, never on tracking loss. */
    fun registerTrace(id: String, template: Trajectory, maxError: Float = .08f, priority: Int = 10,
                      point: (Frame)->V?) {
        require(maxError.isFinite() && maxError >= 0)
        registerPath(id,priority,point) { it.error(template) <= maxError }
    }

    /** Sample once per stroke, then classify it against an application-owned library. */
    fun registerPath(id: String, priority: Int = 10, point: (Frame)->V?, accepts: (Trajectory)->Boolean) {
        add(setOf(id),priority,object : Rule {
            val recording = TrajectoryRecorder()
            override fun reset() = recording.reset()
            override fun match(frame: Frame): String? {
                val p = point(frame)
                if (p != null) { recording.add(p); return null }
                val sample = recording.finish()
                reset()
                return if (sample != null && accepts(sample)) id else null
            }
        })
    }

    private data class SequenceRule(val steps: List<String>, val within: Long, val priority: Int)
    /** Earlier events dispatch normally. The winning sequence replaces the final event. */
    fun sequence(id: String, steps: List<String>, withinMs: Long, priority: Int = 20) {
        require(id.isNotBlank() && !known(id) && withinMs > 0 && steps.size in 2..32)
        require(steps.all { step -> entries.any { step in it.ids } })
        sequences[id] = SequenceRule(steps.toList(),withinMs,priority)
    }

    fun bind(id: String, action: (Event)->Unit) {
        require(known(id)) { "Unknown gesture: $id" }
        bindings[id] = action
    }
    fun unbind(id: String) { bindings.remove(id) }
    fun unregister(id: String) {
        require(id !in Gesture.entries.map { it.name } || entries.none { it.ids.size > 1 })
        entries.removeAll { id in it.ids }
        sequences.filterValues { id in it.steps }.keys.forEach { sequences.remove(it); bindings.remove(it) }
        sequences.remove(id)
        bindings.remove(id)
        reset()
    }

    fun reset() {
        entries.forEach { it.rule.reset() }
        history.clear()
        source = null
        last = -1
    }

    fun feed(left: List<V>, right: List<V>, timeMs: Long): Event? {
        require(timeMs >= 0)
        fun hand(points: List<V>) = features(points)?.let { Hand(points.toList(),it) }
        val frame = Frame(timeMs,hand(left),hand(right))
        if (frame.source == null || (left.isNotEmpty() && frame.left == null) ||
            (right.isNotEmpty() && frame.right == null)) {
            if (source != null) reset()
            return null
        }
        if (source != frame.source || timeMs-last !in 0..timing.gapMs) reset()
        source = frame.source
        last = timeMs
        var winner: String? = null
        var priority = Int.MIN_VALUE
        for (entry in entries) {
            val id = entry.rule.match(frame) ?: continue
            if (winner == null || entry.priority > priority) {
                winner = id
                priority = entry.priority
            }
        }
        val base = winner ?: return null
        history.addLast(base to timeMs)
        if (history.size > 32) history.removeFirst()
        for ((id,seq) in sequences) {
            val i = history.size-seq.steps.size
            if (i < 0 || seq.priority <= priority || timeMs-history[i].second > seq.within) continue
            if (seq.steps.indices.all { history[i+it].first == seq.steps[it] }) {
                winner = id
                priority = seq.priority
            }
        }
        if (winner != base) history.clear()
        val event = Event(winner ?: base,frame)
        bindings[event.id]?.invoke(event)
        return event
    }
}
