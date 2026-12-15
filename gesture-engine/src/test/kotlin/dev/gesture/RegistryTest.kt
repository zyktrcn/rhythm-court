package dev.gesture

import org.junit.Assert.*
import org.junit.Test

class RegistryTest {
    private val rotate = ActionSpec("ball.rotate","Rotate",listOf(
        IntOption("angle","Angle",listOf(-90,45,90),45,"°")))
    @Test fun unregisterAndRestore() {
        val counts = mutableListOf<Int>()
        val r = ActionRegistry { counts.add(it.size) }
        var angle = 0
        val old = r.register(rotate) { angle = it.getValue("angle") }
        val b = ActionBinding(rotate.id,mapOf("angle" to 90))
        assertEquals(ActionResult.EXECUTED,r.execute(b))
        assertEquals(90,angle)
        assertTrue(r.unregister(rotate.id))
        assertEquals(ActionResult.UNAVAILABLE,r.execute(b))
        val replacement = r.register(rotate) { angle += it.getValue("angle") }
        old.close()
        assertEquals(ActionResult.EXECUTED,r.execute(b))
        assertEquals(180,angle)
        replacement.close()
        assertEquals(listOf(1,0,1,0),counts)
    }
    @Test fun invalidBindingsNeverRun() {
        val r = ActionRegistry()
        r.register(rotate) { fail() }
        for (args in listOf(emptyMap(),mapOf("angle" to 15),mapOf("angle" to 45,"x" to 1))) {
            assertEquals(ActionResult.INVALID_ARGUMENTS,r.execute(ActionBinding(rotate.id,args)))
        }
    }
    @Test fun duplicatesAndErrorsAreIsolated() {
        val r = ActionRegistry()
        r.register(rotate) { error("test") }
        assertThrows(IllegalArgumentException::class.java) { r.register(rotate) {} }
        assertEquals(ActionResult.FAILED,r.execute(rotate.defaults()))
        r.register(ActionSpec("reset","Reset")) {}
        assertEquals(ActionResult.EXECUTED,r.execute(ActionBinding("reset")))
    }
    @Test fun schemaChangesInvalidatePreviousArguments() {
        val r = ActionRegistry()
        val old = rotate.defaults()
        r.register(rotate.copy(options=emptyList())) {}
        assertEquals(ActionResult.INVALID_ARGUMENTS,r.execute(old))
    }
}
