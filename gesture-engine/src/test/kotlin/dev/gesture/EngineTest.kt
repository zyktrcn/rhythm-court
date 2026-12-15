package dev.gesture

import org.junit.Assert.*
import org.junit.Test

class EngineTest {
    private val none = emptyList<V>()
    private fun hand(x: Float = 0f): List<V> {
        val p = MutableList(26) { V(x,0f,0f) }
        for (i in listOf(2,7,12,17,22)) for (j in 0..3)
            p[i+j] = V(x+i*.005f,j*.025f,0f)
        return p
    }
    @Test fun priorityAndStableTie() {
        val e = GestureEngine(falseTiming(),false)
        e.register("low") { true }
        e.register("one",priority=3) { true }
        e.register("two",priority=3) { true }
        assertEquals("one",e.feed(none,hand(),0)?.id)
        assertNull(e.feed(none,hand(),40))
        e.unregister("one")
        assertEquals("two",e.feed(none,hand(),80)?.id)
    }
    private fun falseTiming() = Timing(holdMs = 0,openMs = 0)
    @Test fun customWinsOverBuiltInAtSameTime() {
        val e = GestureEngine(falseTiming())
        e.register("new",priority=1) { true }
        assertEquals("new",e.feed(none,hand(),0)?.id)
        assertNull(e.feed(none,hand(),100))
    }
    @Test fun holdCooldownAndRebind() {
        val e = GestureEngine(builtIns=false)
        e.register("x",holdMs=40,cooldownMs=160) { it.single!!.joints[0].x > 0 }
        var called = 0
        e.bind("x") { called++ }
        fun frame(t:Long,x:Float=1f) = e.feed(none,hand(x),t)
        assertNull(frame(0))
        frame(40)
        frame(80,0f)
        e.bind("x") { called+=10 }
        assertNull(frame(100))
        assertNull(frame(140))
        frame(200)
        assertEquals(11,called)
        e.unbind("x")
        e.reset()
        frame(0); frame(40)
        assertEquals(11,called)
    }
    @Test fun dualInputAndInvalidHands() {
        val e = GestureEngine()
        e.register("both",holdMs=60) { it.source == Source.BOTH }
        assertNull(e.feed(hand(),hand(),0))
        assertEquals("both",e.feed(hand(),hand(),60)?.id)
        assertNull(e.feed(hand(),hand(Float.NaN),100))
        assertNull(e.feed(hand(),hand(),160))
        assertNull(e.feed(none,none,220))
    }
    @Test fun combosCannotCrossHandsGapsOrClockResets() {
        val e = GestureEngine(builtIns=false)
        e.register("a") { it.single!!.joints[0].x < 0 }
        e.register("b") { it.single!!.joints[0].x > 0 }
        e.sequence("ab",listOf("a","b"),100)
        for (t in listOf(50L,150L,260L,400L)) {
            e.reset()
            e.feed(hand(-1f),none,100)
            assertEquals(if (t==150L) "ab" else "b",e.feed(hand(1f),none,t)?.id)
        }
        e.reset()
        e.feed(hand(-1f),none,0)
        assertEquals("b",e.feed(none,hand(1f),40)?.id)
    }
    @Test fun traceNormalizesSpeedScaleAndTranslation() {
        val r = TrajectoryRecorder()
        for (i in 0..20) r.add(V(.01f*i,0f,0f))
        val e = GestureEngine(builtIns=false)
        e.registerTrace("stroke",r.finish()!!) { it.single!!.joints[0].takeIf { p -> p.x > 0 } }
        fun stroke(points:List<Float>): String? {
            e.reset()
            points.forEachIndexed { i,x -> e.feed(hand(x),none,i*30L) }
            return e.feed(hand(),none,points.size*30L)?.id
        }
        assertEquals("stroke",stroke(listOf(.1f,.11f,.46f,.48f)))
        assertNull(stroke(listOf(.4f,.3f,.1f)))
        assertNull(stroke(listOf(.4f,.4f,.4f)))
    }
    @Test fun traceRejectsOverflowAndInvalidCoordinates() {
        val r = TrajectoryRecorder(3)
        repeat(4) { r.add(V(it.toFloat(),0f,0f)) }
        assertNull(r.finish())
        r.reset()
        repeat(3) { r.add(V(it.toFloat(),0f,0f)) }
        r.add(V(Float.NaN,0f,0f))
        assertNull(r.finish())
    }
    @Test(expected=IllegalArgumentException::class) fun duplicateIdsRejected() {
        GestureEngine().register("OPEN") { true }
    }
}
