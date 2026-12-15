package com.example.picodemo.content

import dev.gesture.V
import kotlin.math.*

/** Continuous sphere sweep against the front basket. Units are metres and seconds. */
internal object Hoop {
    enum class Surface(val bounce: Float,val friction: Float,val radius: Float=0f) {
        RIM(.64f,.31f,.017f), BOARD(.72f,.24f), BRACKET(.52f,.34f);

        fun offset(p: V): V = when (this) {
            RIM -> {
                val radial=V(p.x,0f,p.z-RIM_Z)
                val direction=if (radial.length()<.0001f) V(1f,0f,0f) else radial.unit()
                radial-direction*RIM_RADIUS+V(0f,p.y-RIM_HEIGHT,0f)
            }
            BOARD -> p-V(p.x.coerceIn(-.915f,.915f),p.y.coerceIn(2.88f,4f),p.z.coerceIn(-6.375f,-6.325f))
            BRACKET -> p-V(p.x.coerceIn(-.095f,.095f),p.y.coerceIn(3.015f,3.085f),p.z.coerceIn(-6.35f,-6.21f))
        }

        fun gap(p: V)=offset(p).length()-radius-R

        // A step travels at most a few cm. Search for an interior minimum on
        // grazing passes, then bisect the first crossing, including rounded edges.
        fun crossing(p: V,d: V,length: Float): Float {
            val start=gap(p)
            if (start>length) return Float.POSITIVE_INFINITY
            if (start<=0f) return 0f
            var hi=1f
            if (gap(p+d)>0f) {
                if (offset(p).dot(d)>=0f || offset(p+d).dot(d)<=0f) return Float.POSITIVE_INFINITY
                var lo=0f
                repeat(12) {
                    val mid=(lo+hi)*.5f
                    if (offset(p+d*mid).dot(d)<0f) lo=mid else hi=mid
                }
                if (gap(p+d*hi)>0f) return Float.POSITIVE_INFINITY
            }
            var lo=0f
            repeat(14) {
                val mid=(lo+hi)*.5f
                if (gap(p+d*mid)>0f) lo=mid else hi=mid
            }
            return hi
        }
    }

    data class Result(val position: V,val velocity: V,val spin: V,val rimHits: Int,val boardHits: Int)
    private val surfaces=Surface.values()
    fun sweep(start: V,end: V,velocity: V,spin: V): Result? {
        var p=start
        var d=end-start
        var v=velocity
        var w=spin
        var remaining=DT
        var rims=0
        var boards=0
        var changed=false
        for (iteration in 0 until 5) {
            val length=d.length()
            var fraction=Float.POSITIVE_INFINITY
            var hit: Surface?=null
            for (surface in surfaces) {
                val t=surface.crossing(p,d,length)
                if (t<fraction) {
                    hit=surface
                    fraction=t
                }
            }
            val surface=hit ?: break
            changed=true
            p+=d*fraction
            val n=surface.offset(p).unit()
            p+=n*(.00005f-surface.gap(p))
            val speed=-v.dot(n)
            if (speed>0f) {
                if (surface==Surface.RIM) rims++
                if (surface==Surface.BOARD) boards++
                // Low-speed contacts settle. For a solid sphere I=2mR²/5, so
                // removing contact slip takes 2/7 of the tangential velocity.
                val e=surface.bounce*((speed-.15f)/.85f).coerceIn(0f,1f)
                val normalChange=(1f+e)*speed
                val arm=n*(-R)
                val slip=v+n*speed+w.cross(arm)
                val tangent=(slip*(-2f/7f)).limit(surface.friction*normalChange)
                v+=n*normalChange+tangent
                w+=arm.cross(tangent)*(2.5f/(R*R))
            }
            remaining*=1f-fraction
            d=v*remaining
        }
        return if (changed) Result(p+d,v,w,rims,boards) else null
    }
}
