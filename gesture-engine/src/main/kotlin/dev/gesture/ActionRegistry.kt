package dev.gesture

import java.util.concurrent.CancellationException

/** Stable IDs and values only. No executable code is read from storage. */
data class ActionBinding(val id: String, val arguments: Map<String,Int> = emptyMap())

data class IntOption(val key: String, val title: String, val values: List<Int>,
                     val default: Int, val unit: String = "") {
    init {
        require(key.isNotBlank() && title.isNotBlank())
        require(default in values && values.distinct().size == values.size)
    }
}

data class ActionSpec(val id: String, val title: String, val options: List<IntOption> = emptyList()) {
    init {
        require(id.isNotBlank() && title.isNotBlank())
        require(options.distinctBy { it.key }.size == options.size)
    }
    fun defaults() = ActionBinding(id,options.associate { it.key to it.default })
    fun accepts(binding: ActionBinding) = binding.id == id && binding.arguments.size == options.size &&
        options.all { binding.arguments[it.key] in it.values }
}

enum class ActionResult { EXECUTED, UNAVAILABLE, INVALID_ARGUMENTS, FAILED }

/** Single-threaded registry. Keep bindings separately so unloading a feature is reversible. */
class ActionRegistry(private val changed: (List<ActionSpec>)->Unit = {}) {
    private class Entry(val spec: ActionSpec, val handler: (Map<String,Int>)->Unit)
    private val entries = linkedMapOf<String,Entry>()
    val actions get() = entries.values.map { it.spec }
    operator fun get(id: String) = entries[id]?.spec

    /** Closing an old registration cannot remove a newer handler with the same ID. */
    fun register(spec: ActionSpec, handler: (Map<String,Int>)->Unit): AutoCloseable {
        require(spec.id !in entries) { "Duplicate action: ${spec.id}" }
        val snapshot = spec.copy(options=spec.options.map { it.copy(values=it.values.toList()) })
        val entry = Entry(snapshot,handler)
        entries[spec.id] = entry
        changed(actions)
        return AutoCloseable { if (entries[spec.id] === entry) unregister(spec.id) }
    }

    fun unregister(id: String): Boolean {
        if (entries.remove(id) == null) return false
        changed(actions)
        return true
    }

    fun execute(binding: ActionBinding): ActionResult {
        val entry = entries[binding.id] ?: return ActionResult.UNAVAILABLE
        if (!entry.spec.accepts(binding)) return ActionResult.INVALID_ARGUMENTS
        return try {
            entry.handler(binding.arguments.toMap())
            ActionResult.EXECUTED
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { ActionResult.FAILED }
    }
}
