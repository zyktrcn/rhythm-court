package com.example.picodemo.content

import dev.gesture.V
import kotlin.math.*

// Reproducible 60 Hz joint input. No direct tap, ball position or velocity writes.
internal class FlatReplay(private val drop: Boolean = true, private val assist: Boolean = true,
    val blackout: Boolean = false, private val rhythm: Boolean = true, val pickup: Boolean = false,
    val hold: Boolean = false, val loose: Boolean = false) {
    val game = if (pickup) Dribble(false,target(0).copy(y=R),true,true) else drill(false)
    private val trackers = List(2){ PalmTracker() }
    private var tick = 0
    private var goal: Palm? = null
    private var contact = 0f
    private var mask = false
    var attempts = 0
        private set

    val seconds get() = tick*DT
    private fun ease(start: Float,end: Float): Float {
        val f=((seconds-start)/(end-start)).coerceIn(0f,1f)
        return f*f*(3-2*f)
    }
    val bend get() = ease(.65f,2.1f)-ease(2.75f,4.15f)
    private val closed get() = seconds in 2.22f..4.45f
    private fun reach(left: Boolean): Palm {
        val down = V(0f,-1f,0f)
        val p = if (left) V(-.35f,.94f-.39f*bend,-.50f)
        else {
            val k=ease(.98f,2.16f)
            val lift=ease(2.61f,4.13f)
            V(.39f-.05f*k,.95f-.71f*k+.91f*lift-.21f*ease(4.45f,4.85f),
                -.45f-.24f*k+.17f*k*(1-lift)-.17f*ease(1.9f,2.15f)*(1-lift))
        }
        return Palm(p,V(0f,0f,0f),down,left)
    }

    private var stopAt=Float.POSITIVE_INFINITY
    private var catchPoint=V(0f,0f,0f)
    private val elapsed get() = seconds-stopAt
    val slipping get()=loose && elapsed>4.22f
    val cushioning get()=elapsed<.65f
    fun wristDegrees(left: Boolean): Float {
        val h=goal ?: return 0f
        if (h.left!=left) return 0f
        val dt=game.time-contact
        val k=((dt+.24f)/.14f).coerceIn(0f,1f)*(1-(dt/.19f).coerceIn(0f,1f))
        return -57.296f*h.twist*dt.coerceIn(-.10f,.05f)*k
    }
    val lookingUp get() = if (!stopAt.isFinite()) 0f else ease(stopAt+.24f,stopAt+1.4f)-ease(stopAt+5.94f,stopAt+6.92f)
    fun curled(left: Boolean) = if (left) elapsed in 1.18f..5.54f
        else elapsed in -.042f..3.84f || elapsed in 5.18f..6.38f

    private fun holdPose(left: Boolean): Palm {
        fun ramp(s: Float,e: Float): Float {
            if (!slipping) return ease(stopAt+s,stopAt+e)
            val t=((4.22f-s)/(e-s)).coerceIn(0f,1f)
            return t*t*(3-2*t)
        }
        val chest=V(0f,1.10f,-.46f)
        val guard=V(-.33f,.86f,-.52f)
        val center=catchPoint+(chest-catchPoint)*ramp(.28f,1.14f)+
            V(0f,0f,-.36f)*(ramp(1.56f,2.16f)-ramp(2.42f,3.02f))+
            V(0f,.27f,0f)*(ramp(2.52f,3.08f)-ramp(3.42f,4.10f))+
            (guard-chest)*(ramp(3.45f,4.23f)-ramp(4.50f,5.12f))+
            (V(.34f,1.03f,-.69f)-chest)*ramp(5.56f,6.15f)
        val sign=if(left) -1f else 1f
        val rest=V(sign*.34f,.96f,-.69f)
        val k=if(left) ramp(.56f,1.16f)-ramp(5.55f,6.18f)
            else ramp(-.24f,-.05f)-ramp(3.87f,4.36f)+ramp(4.65f,5.17f)-ramp(6.39f,6.68f)
        // Yield upwards on contact and turn the palm under the ball.
        val cushion=ramp(-.05f,.21f)-ramp(.32f,.82f)
        val angle=if(left) -.17f else -.17f+1.02f*(ramp(-.04f,.42f)-ramp(.57f,1.11f))
        val face=V(-sign*cos(angle),sin(angle),0f)
        val normal=face*k+V(0f,k-1,0f)
        return Palm(rest+(center+V(.036f,.064f,0f)*cushion-face*R-rest)*k,V(0f,0f,0f),
            normal*(1f/normal.length()),left)
    }

    fun visual(left: Boolean): Palm {
        if (hold && (elapsed in -.24f..6.68f || slipping)) return holdPose(left)
        if (pickup && seconds<4.85f) return reach(left)
        val h = goal
        val i = if (left==(game.taps%2==1)) game.taps else game.taps+1
        val rest = target(i).let { V(it.x,.96f,it.z) }
        if (h==null || h.left!=left) return Palm(rest,V(0f,0f,0f),V(0f,-1f,0f),left)
        val dt = game.time-contact
        val k = ((dt+.24f)/.14f).coerceIn(0f,1f)*(1-(dt/.19f).coerceIn(0f,1f))
        val down = h.down*k+V(0f,k-1f,0f)
        return h.copy(p=rest+(h.p+h.velocity*dt.coerceIn(-.10f,.05f)-rest)*k,
            down=down*(1f/down.length()))
    }

    val hidden get() = blackout && (tick in 720 until 1092 || tick>=1992)

    fun step() {
        val now = tick*1000.0/240
        if (slipping && !game.pickup.held) {
            game.trackedStep(trackers,now,false,false)
            tick++
            return
        }
        if (hold && elapsed in -.24f..6.68f) {
            if (tick%4==0) {
                val joints=List(2){ gripJoints(holdPose(it==0),curled(it==0),slipping && it==0) }
                game.pickup.update(game,joints,0f,now)
                trackers.forEachIndexed { i,t -> t.sample(joints[i],i==0,now) }
            }
            game.trackedStep(trackers,now)
            tick++
            return
        }
        if (pickup && seconds<4.48f) {
            if (tick%4==0) {
                val joints=listOf(gripJoints(reach(true),false),gripJoints(reach(false),closed))
                game.pickup.update(game,joints,.67f*bend,now)
                trackers.forEachIndexed { i,t -> t.sample(joints[i],i==0,now) }
            }
            game.trackedStep(trackers,now)
            tick++
            return
        }
        val h = goal
        val dt = game.time-contact
        if (tick%4==0) for (side in 0..1) {
            val left = side==0
            val valid = !hidden && h!=null && h.left==left && dt in -.14f.. .03f && (!mask || dt<-.034f)
            val joints = when {
                valid -> skeleton(h!!,dt)
                blackout && !hidden && (h==null || h.left!=left) ->
                    skeleton(Palm(V(0f,1.3f,0f),V(0f,0f,0f),V(0f,-1f,0f),left),0f)
                else -> emptyList()
            }
            trackers[side].sample(joints,left,now)
        }
        val n = game.bounces
        game.trackedStep(trackers,now,blackout && rhythm,assist)
        if (game.bounces!=n && (hold || game.bounces==game.taps+1)) {
            val plan = game.plannedContact()
            contact = plan.first
            goal = if (hold && game.taps<4) plan.second.copy(
                twist=listOf(0f,4f,-8f,10f)[game.taps]) else plan.second
            if (hold && game.taps==4 && !stopAt.isFinite()) {
                stopAt=seconds+contact-game.time
                catchPoint=plan.second.p+plan.second.down*R
                goal=null
            }
            attempts++
            mask = !hold && !pickup && !blackout && drop && attempts%3==0
        }
        tick++
    }
}

internal fun skeleton(h: Palm,dt: Float,angle: Float=dt*h.twist): List<V> {
    val center = h.p+h.velocity*dt
    val n = h.down
    val r = V(-n.y,n.x,0f)
    val axis=r.unit()
    val x=axis*cos(angle)+n.cross(axis)*sin(angle)
    val forward = V(x.y*n.z,-x.x*n.z,x.x*n.y-x.y*n.x)
    val joints = MutableList(26) { center }
    joints[1] = center-forward*.05f
    for ((i,base) in listOf(2,7,12,17,22).withIndex()) for (k in 0..3) {
        joints[base+k] = center+x*((i-2)*if(h.left) -.02f else .02f)+forward*(.03f+k*.02f)
    }
    return joints
}

// The replay uses the same measured head displacement and 26-joint grip path as practice.
internal fun gripJoints(h: Palm,closed: Boolean,looseThumb: Boolean=false): List<V> {
    val j=skeleton(h,0f).toMutableList()
    if (!closed) return j
    val x=(j[22]-j[7]).unit()
    val f=(j[12]-j[1]).unit()
    val n=h.down
    for ((i,base) in listOf(7,12,17,22).withIndex()) {
        val lateral=(i-1.5f)*.033f
        j[base+1]=h.p+x*(lateral*.82f)+f*.063f+n*.012f
        j[base+2]=h.p+x*(lateral*.95f)+f*.084f+n*.032f
        j[base+3]=h.p+x*lateral+f*.094f+n*.055f
    }
    if (!looseThumb) {
        j[2]=h.p-x*.026f-f*.008f
        j[3]=h.p-x*.049f-f*.014f+n*.011f
        j[4]=h.p-x*.073f-f*.019f+n*.023f
        j[5]=h.p-x*.089f-f*.020f+n*.043f
    }
    return j
}
