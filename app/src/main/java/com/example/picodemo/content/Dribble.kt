package com.example.picodemo.content

import com.bulletphysics.collision.broadphase.DbvtBroadphase
import com.bulletphysics.collision.dispatch.*
import com.bulletphysics.collision.shapes.*
import com.bulletphysics.dynamics.*
import com.bulletphysics.dynamics.constraintsolver.SequentialImpulseConstraintSolver
import com.bulletphysics.linearmath.*
import dev.gesture.V
import dev.gesture.features
import javax.vecmath.*
import kotlin.math.*

internal const val R = .12f
internal const val DT = 1f/240
internal const val MASS = .62f
internal const val G = 9.81f
internal fun strokeGain(distance: Float) = 1f+((distance-.24f)*1.5f).coerceIn(-.30f,.30f)
internal data class Palm(val p: V, val velocity: V, val down: V, val left: Boolean=false, val predicted: Boolean=false, val twist: Float=0f,
    val stroke: Float?=null)
private val still = V(0f,0f,0f)
private fun Vector3f.v() = V(x,y,z)
private fun V.vec() = Vector3f(x,y,z)
internal fun V.unit() = this*(1f/length().coerceAtLeast(.0001f))
internal fun V.cross(b: V) = V(y*b.z-z*b.y,z*b.x-x*b.z,x*b.y-y*b.x)

internal fun V.limit(max: Float) = this*(max/length().coerceAtLeast(max))

internal fun palmNormal(j: List<V>,left: Boolean) =
    (j[7]-j[22]).cross(j[12]-j[1]).unit() * if (left) -1f else 1f

// Each hand owns its last observed pose. Never feed predictions back into history.
internal class PalmTracker {
    private var last = -1.0
    private var observed: Palm? = null
    private var missing = false
    private var seen = Double.NEGATIVE_INFINITY
    fun absent(now: Double) = now-seen>65.0
    fun unseenFor(now: Double) = now-seen
    private var axis = still
    private var interval = 0.0
    private var peakY=0f
    private var peakAt=Double.NEGATIVE_INFINITY
    fun reset() {
        observed=null
        last=-1.0
        missing=false
        peakAt=Double.NEGATIVE_INFINITY
    }

    fun sample(j: List<V>, left: Boolean, now: Double) {
        if (j.isEmpty()) { missing=true; return }
        seen = now
        val f = features(j)
        if (f==null || f.extension.drop(1).count { it>.77f }<3) return reset()
        val n = palmNormal(j,left)
        if (n.y>=-.6f) return reset()
        val prior = observed
        val dt = now-last
        if (prior!=null && dt<=0) return
        val continuous = prior!=null && prior.left==left && dt<=65.0
        var v = if (continuous) (j[0]-prior!!.p)*(1000.0/dt).toFloat() else still
        if (v.length()>=8f || (continuous && (missing || dt>35) &&
            (j[0]-prior!!.p-prior.velocity*(dt*.001).toFloat()).length()>.065f)) v=still
        val across=(j[7]-j[22]).unit()
        val twist=if (continuous && !missing && dt>=4 && dt<=35)
            (axis.cross(across).dot(n)*(1000/dt).toFloat()).coerceIn(-12f,12f) else 0f
        axis=across
        // Only a measured lift or rest establishes a stroke. Do not accumulate
        // travel through a gap, hand switch, tracking jump or an old peak.
        if (!continuous || missing || dt>50 || (j[0]-prior!!.p).length()>=8f*dt*.001f) {
            peakAt=Double.NEGATIVE_INFINITY
        } else if (v.y>=-.10f) {
            peakY=max(j[0].y,prior.p.y)
            peakAt=now
        }
        val stroke=if (now-peakAt in 0.0..480.0) (peakY-j[0].y).coerceIn(0f,.5f) else null
        observed = Palm(j[0],v,n,left,twist=twist,stroke=stroke)
        interval = if (continuous) dt else 0.0
        last=now
        missing=false
    }

    fun at(now: Double): Palm? {
        val h = observed ?: return null
        val age = now-last
        if (age < -interval || age>65.0 || h.velocity.y>-.32f) return null
        val shift = h.velocity*(age*.001).toFloat()
        if (age>0 && shift.length()>.16f) return null
        return h.copy(p=h.p+shift,predicted=age>0 && (missing || age>22.0))
    }
}

internal class Dribble(val demo: Boolean, initial: V = V(0f,.96f,0f), val dual: Boolean=false, grounded: Boolean=false) {
    private val config = DefaultCollisionConfiguration()
    private val world = DiscreteDynamicsWorld(CollisionDispatcher(config),DbvtBroadphase(),SequentialImpulseConstraintSolver(),config)
    private fun body(shape: CollisionShape, mass: Float, pos: V, bounce: Float): RigidBody {
        val start = Transform().apply { setIdentity(); origin.set(pos.vec()) }
        val inertia = Vector3f()
        if (mass>0f) shape.calculateLocalInertia(mass,inertia)
        return RigidBody(mass,DefaultMotionState(start),shape,inertia).also {
            it.restitution = bounce
            it.friction = .53f
            world.addRigidBody(it)
        }
    }
    private val ball = body(SphereShape(R),MASS,initial,.84f)
    private val transform = Transform()
    private val tmp = Vector3f()
    val rotation = Quat4f(0f,0f,0f,1f)
    var pos = initial
        private set
    var velocity = still
        private set
    var time = 0f
        private set
    var bounces = 0
        private set
    var taps = 0
        private set
    private val cadence = Cadence()
    var rhythmHits = 0
        private set
    var assisted = 0
        private set
    var impact = 0f
        private set
    var rebound = 0f
        private set
    var angle = 0f
        private set
    var contactHeight = 0f
        private set
    val floorImpulse get() = MASS*(impact+rebound)
    val peakCompression get() = min(.18f,impact*.029f)
    // Hold the visual contact patch against the floor during compression.
    val lift get() = ((time-floorAt-.012f)/.045f).coerceIn(0f,1f)
    var compression = 0f
        private set
    var palm: Palm? = null
        private set
    private var hitAt = -5f
    private var floorAt = -5f
    private var nextHit = 10f
    private var handY = 1.35f
    private var startY = handY
    private var targetY = 1.15f
    private var strikeSpeed = 2f
    private var smoothSlope = 0f
    private var slope = 0f
    private var lastForce = 0f
    private var hitPalmY = 0f
    private val rhythm = floatArrayOf(.50f,.47f,.52f,.48f,.51f,.50f,.78f,1.04f,1.22f,1.24f,1.18f,1.24f,.90f,.78f,.80f,.82f,.80f,.84f,.80f,.78f,1.04f,1.20f,1.22f,1.12f,.8f,.55f)
    val beat get() = taps%rhythm.size
    private var exchanges = Exchange()
    val crosses get() = exchanges.front
    val between get() = exchanges.between
    val through get() = taps%24 in 11..20
    val slow get() = if (dual) demo && taps%24 in 15..16 else demo && beat==22 && ((bounces==taps && pos.y<.58f) || (bounces==taps+1 && time-floorAt<.19f))

    init {
        // Resolve overlap separately so penetration correction never pumps energy into the bounce.
        world.solverInfo.splitImpulse = true
        world.solverInfo.splitImpulsePenetrationThreshold = -.00001f
        world.setGravity(Vector3f(0f,-G,0f))
        body(BoxShape(Vector3f(12f,.1f,16f)),0f,V(0f,-.1f,0f),1f)
        if (dual) for (side in listOf(-1f,1f)) {
            body(CapsuleShape(.079f,.58f),0f,V(.26f*side,.37f,.29f*side),.26f)
        }
        ball.setDamping(.015f,.08f)
    }

    // Plan the simulated input only. The ball is integrated exclusively by Bullet.
    fun plannedContact(): Pair<Float,Palm> {
        check(dual && !demo)
        prepareStroke()
        val t = nextHit-time
        val center = pos+velocity*t-V(0f,.5f*G*t*t,0f)
        return nextHit to Palm(center-strikeNormal*R,strikeNormal*strikeSpeed,strikeNormal,taps%2==1)
    }

    private fun prepareStroke() {
        val rise = velocity.y/G
        val lead = min(.085f,rise*.32f)
        nextHit = time+rise-lead
        val t = nextHit-time
        targetY = pos.y+velocity.y*t-.5f*G*t*t+R
        startY = handY
        if (dual) return planPass(t)
        val desired = rhythm[beat]
        val out = sqrt(max(1.2f,2f*G*((desired-R+.045f)/(.84f*.84f)-(targetY-2*R))))
        strikeSpeed = ((out-.40f*G*lead)/1.40f).coerceIn(.62f,4.6f)
        val goal = if (beat in 12..19) (if (beat%2==0) .32f else -.32f) else 0f
        val error = goal-pos.x-velocity.x*t
        slope = ((error/.40f-velocity.x+.4f*R*ball.getAngularVelocity(tmp).z)/(out+G*lead)).coerceIn(-.38f,.38f)
    }

    // Solve the next palm impulse from flight times and the rolling impulse at the floor.
    private var strikeNormal = V(0f,-1f,0f)
    private fun planPass(t: Float) {
        val goal = target(taps+1)
        val outgoing = sqrt(max(.8f,2*G*((goal.y-R+.04f)/(.84f*.84f)-(targetY-2*R))))
        val impactSpeed = sqrt(outgoing*outgoing+2*G*(targetY-2*R))
        val fall = (impactSpeed-outgoing)/G
        val rise = impactSpeed*.84f/G-.085f
        val spin = ball.getAngularVelocity(tmp)
        val rolling = V(R*spin.z,0f,-R*spin.x)
        val delta = goal-pos-velocity*t+rolling*(rise*2/7)
        val v = delta*(1f/(fall+rise*5/7))
        val incoming = velocity-V(0f,G*t,0f)
        val impulse = V(v.x,-outgoing,v.z)-incoming
        strikeNormal = impulse.unit()
        strikeSpeed = impulse.length()/1.4f+incoming.dot(strikeNormal)
    }

    private fun autoPalm(): Palm {
        val until = nextHit-time
        val age = time-hitAt
        val old = handY
        handY = when {
            age<.085f -> hitPalmY-lastForce*age*(1f-age/.17f)
            velocity.y<=0f && time>nextHit -> handY+(.96f-handY)*DT*3f
            until>.09f -> {
                val k = ((time-floorAt)/(nextHit-floorAt-.09f)).coerceIn(0f,1f)
                startY+(targetY+.09f*strikeSpeed-startY)*(k*k*(3-2*k))
            }
            else -> targetY+until*strikeSpeed
        }
        smoothSlope += (slope-smoothSlope)*.105f
        if (dual) {
            val speed = -(handY-old)/DT
            val n = strikeNormal
            return Palm(V(pos.x-R*n.x,handY-R*(1+n.y),pos.z-R*n.z),n*speed,n,taps%2==1)
        }
        val n = V(smoothSlope,-1f,0f).unit()
        return Palm(V(pos.x-n.x*R,handY,pos.z),V(0f,(handY-old)/DT,0f),n)
    }

    private var release: Palm? = null
    fun shownHand(left: Boolean): Palm {
        val i = if (left==(taps%2==1)) taps else taps+1
        val goal = target(i)
        val rest = goal.copy(x=goal.x*.98f,y=goal.y+.162f,z=goal.z+if (goal.z>0f) -.035f else .055f)
        val down = V(0f,-1f,0f)
        val old = release
        val age = time-hitAt
        if (old!=null && old.left==left && age<.43f) {
            val t = ((age-.10f)/.33f).coerceIn(0f,1f)
            val k = t*t*(3-2*t)
            val p = old.p+old.velocity*(age.coerceAtMost(.1f)*(1-age.coerceAtMost(.1f)*5f))
            return Palm(p+(rest-p)*k,still,(old.down*(1-k)+down*k).unit(),left)
        }
        if (i!=taps || bounces<=taps) return Palm(rest,still,down,left)
        val dt = max(0f,nextHit-time)
        val k = (1-dt/.29f).coerceIn(0f,1f).let { it*it*(3-2*it) }
        val n = strikeNormal
        val center = pos+velocity*dt-V(0f,.5f*G*dt*dt,0f)
        val aim = center-n*(R+min(dt,if (goal.z>0f) .035f else .09f)*strikeSpeed)
        return Palm(rest+(aim-rest)*k,still,(down*(1-k)+n*k).unit(),left)
    }

    var lastLeft=false
        private set
    var lastStroke: Float?=null
        private set
    var downSpeed=0f
        private set
    var hitRpm=0f
        private set

    private fun strike(h: Palm, rhythmic: Boolean=false) {
        if (time-hitAt<.16f || h.velocity.y>-.32f || h.down.y>-.6f) return
        val separation = pos-h.p
        val depth = separation.dot(h.down)
        if (separation.y>=0f || depth !in .04f..(R+.009f) || (separation-h.down*depth).length()>.10f) return
        val closing = (h.velocity-velocity).dot(h.down)
        if (closing<=0f) return
        // Bounded follow-through scales the hand contribution, not the ball's
        // incoming momentum. Extra reach alone cannot create a strike or spin.
        val gain=h.stroke?.let(::strokeGain) ?: 1f
        val drive=max(0f,h.velocity.dot(h.down))
        val effective=closing+(gain-1f)*drive
        if (effective<=0f) return
        val normal = h.down*(1.40f*min(effective,6.5f))
        val tangent = h.velocity-h.down*h.velocity.dot(h.down)
        // Tangential drag and a contact away from the pole both create spin.
        val slip=tangent*(.28f*gain)
        val impulse = (normal+slip.limit(normal.length()*.45f))*MASS
        val offset=separation-h.down*depth
        val lateral=offset.unit()*(offset.length()-.012f).coerceIn(0f,.065f)
        val lever=(h.down*(-R)-lateral).unit()*R
        ball.activate(true)
        ball.applyImpulse(impulse.vec(),lever.vec())
        // Friction over a finite palm patch transfers twist around the palm normal.
        if (!h.predicted && abs(h.twist)>.35f) {
            val torque=(h.twist-spin.dot(h.down))*.65f*gain*inertia
            val budget=impulse.length()*.018f
            ball.applyTorqueImpulse((h.down*torque.coerceIn(-budget,budget)).vec())
        }
        lastLeft=h.left
        shot=null
        lastStroke=h.stroke
        downSpeed=max(0f,-ball.getLinearVelocity(tmp).y)
        hitRpm=spin.length()*30f/PI.toFloat()
        if (rhythmic) {
            cadence.accepted()
            rhythmHits++
        } else if (!demo) cadence.observe(time,bounces,pos,h,velocity.y)
        if (h.predicted) assisted++
        release = h
        hitAt = time
        hitPalmY = handY
        lastForce = -h.velocity.y*gain
        contactHeight = pos.y
        if (dual) exchanges.hit(h.left,pos,bounces)
        taps++
    }

    private var trackingStart = Double.NaN
    private var brakingAt = Float.POSITIVE_INFINITY
    val settling get() = brakingAt.isFinite() && !paused
    var paused = grounded
        private set

    val pickup = Pickup()

    var gathers = 0
        private set

    val spin get() = ball.getAngularVelocity(tmp).v()
    // Match the solid-sphere inertia used by Bullet's SphereShape.
    private val inertia=.4f*MASS*R*R

    val net=BasketNet()
    var shot: Shot?=null
        private set
    private var hoopReady=false
    private fun addHoop() {
        if (hoopReady) return
        hoopReady=true
        body(BoxShape(Vector3f(.355f,1.2f,.355f)),0f,V(0f,1.2f,-8.15f),.45f)
        for (side in listOf(-1f,1f)) {
            body(BoxShape(Vector3f(9f,4.5f,.05f)),0f,V(0f,4.5f,9.05f*side),.6f)
            body(BoxShape(Vector3f(.05f,4.5f,9f)),0f,V(9.05f*side,4.5f,0f),.6f)
        }
        body(BoxShape(Vector3f(9f,.05f,9f)),0f,V(0f,9.05f,0f),.6f)
    }

    fun shoot(speed: V,rotationRate: V) {
        addHoop()
        ball.activate(true)
        ball.setDamping(0f,.08f)
        ball.applyCentralImpulse(((speed-velocity)*MASS).vec())
        ball.applyTorqueImpulse(((rotationRate-spin)*inertia).vec())
        velocity=ball.getLinearVelocity(tmp).v()
        shot=Shot(Arc(pos,velocity,spin),spin)
    }

    fun gather() {
        shot=null
        if (!paused) gathers++
        paused=false
        brakingAt=Float.POSITIVE_INFINITY
        bridging=false
        cadence.clear()
        ball.activate(true)
        ball.restitution=.84f
        lastForce=0f
        release=null
    }

    // A compliant grip. Bullet keeps integrating gravity, collisions and rotation.
    private fun support() {
        val grip=pickup
        val error=grip.target-pos
        if (error.length()>.078f) {
            grip.slip(this)
            return
        }
        val accel=error*1250f+(grip.travel-velocity)*58f+V(0f,G,0f)
        ball.applyCentralForce(accel.limit(grip.maxForce/MASS).vec().apply { scale(MASS) })
        val torque=(grip.roll-spin)*(inertia*18f)
        ball.applyTorque(torque.limit(.55f).vec())
        grip.advance()
    }

    fun releasePickup(lost: Boolean) {
        brakingAt=if (lost) time else Float.POSITIVE_INFINITY
        trackingStart=Double.NaN
        bridging=false
        cadence.clear()
        exchanges=Exchange()
        ball.restitution=.84f
        ball.activate(true)
        hitAt=time
        floorAt=-5f
        lastForce=0f
        release=null
    }

    // Keep gravity and contact resolution active until the sphere rests on the floor.
    private fun brake() {
        val ramp = ((time-brakingAt)/.32f).coerceIn(0f,1f)
        val drag = exp(-9f*ramp*DT)
        ball.setLinearVelocity(Vector3f(velocity.x*drag,velocity.y*exp(-1.6f*ramp*DT),velocity.z*drag))
        val spin = ball.getAngularVelocity(tmp)
        spin.scale(drag)
        ball.setAngularVelocity(spin)
        ball.restitution = .84f*(1f-.55f*ramp)*exp(-3f*max(0f,time-brakingAt-.4f))
    }

    private var bridging = false
    val exhausted get() = cadence.exhausted
    private var lastTracked = Double.NEGATIVE_INFINITY

    fun trackedStep(trackers: List<PalmTracker>, now: Double, allowRhythm: Boolean=true, assist: Boolean=true) {
        pickup.expire(this,now)
        if (paused) return
        if (pickup.held || shot?.flying==true) return step()
        if (!trackingStart.isFinite() || now<lastTracked) trackingStart=now
        if (!settling && trackers.size==2 && now-trackingStart>=1800.0 &&
            trackers.all { it.unseenFor(now)>=1800.0 }) {
            brakingAt=time
            bridging=false
            cadence.clear()
        }
        if (settling) {
            step()
            return
        }
        // Render pauses must not stretch the assistance window on a real headset.
        if (now-lastTracked>125.0 || now<lastTracked) cadence.clear()
        lastTracked = now
        val lost = allowRhythm && trackers.size==2 && trackers.all { it.absent(now) }
        if (bridging && !lost) cadence.clear()
        bridging = lost
        step(trackers.mapNotNull { it.at(now)?.takeIf { hand -> assist || !hand.predicted } })
    }

    fun step(hands: List<Palm> = emptyList()) {
        if (paused) return
        time += DT
        if (pickup.held) support()
        else if (settling) brake()
        else if (demo) {
            palm = autoPalm()
            if (bounces>taps) strike(checkNotNull(palm))
        } else if (bridging && hands.isEmpty()) {
            cadence.predict(time,bounces,pos,velocity)?.let { strike(it,true) }
        } else hands.forEach { strike(it) }
        val incoming=ball.getLinearVelocity(tmp).v()
        val before=incoming.y
        val air=if (shot?.flying==true) Air.acceleration(incoming,spin) else null
        if (air!=null) ball.applyCentralForce((air*MASS).vec())
        world.stepSimulation(DT,0)
        velocity = ball.getLinearVelocity(tmp).v()
        ball.getCenterOfMassTransform(transform)
        transform.getRotation(rotation)
        val lastPos = pos
        pos = transform.origin.v()
        if (hoopReady && abs(pos.z-RIM_Z)<.65f && abs(pos.x)<1.15f && pos.y in 2.64f..4.24f) {
            Hoop.sweep(lastPos,pos,velocity,spin)?.let { contact ->
                pos=contact.position
                velocity=contact.velocity
                transform.origin.set(pos.vec())
                ball.setCenterOfMassTransform(transform)
                ball.setLinearVelocity(velocity.vec())
                ball.setAngularVelocity(contact.spin.vec())
                shot?.takeIf { it.flying }?.let {
                    it.rimHits+=contact.rimHits
                    it.boardHits+=contact.boardHits
                }
            }
        }
        // Use the actual swept path, including any board/rim deflection this tick.
        val reaction=net.step(pos,(pos-lastPos)*(1f/DT))
        if (reaction!=null) {
            ball.applyCentralImpulse((reaction*DT).vec())
            velocity=ball.getLinearVelocity(tmp).v()
        }
        shot?.takeIf { it.flying }?.let {
            it.observe(lastPos,pos,incoming,velocity,spin,checkNotNull(air),reaction!=null)
            if (!it.flying) {
                ball.setDamping(.015f,.08f)
                trackingStart=Double.NaN
            }
        }
        if (dual && !pickup.held) exchanges.travel(lastPos,pos)
        if (before<-.5f && velocity.y>0f && pos.y<R+.045f) {
            bounces++
            impact = -before
            rebound = velocity.y
            angle = atan2(velocity.x,velocity.y)*180f/PI.toFloat()
            floorAt = time
            if (demo) prepareStroke()
        }
        val a = max(0f,time-floorAt-.018f)/.086f
        val floorPulse = if (a in 0f..1f) peakCompression*exp(-4f*a)*cos(2*PI.toFloat()*a) else 0f
        val handPulse = min(.065f,lastForce*.012f)*exp(-48f*(time-hitAt))
        compression = floorPulse+handPulse
        if (!demo && !pickup.held && (if (settling) time-brakingAt>.45f else time-hitAt>.45f) && abs(pos.y-R)<.004f &&
            velocity.length()<.07f && time-floorAt>.11f) {
            ball.setLinearVelocity(Vector3f())
            ball.setAngularVelocity(Vector3f())
            velocity=still
            compression=0f
            paused=true
        }
    }
}


// Staggered stance. The line joining the two lower legs is z = (29/26)x.
internal class Exchange {
    var front = 0
        private set
    var between = 0
        private set
    private var from: Boolean? = null
    private var start = still
    private var count = 0
    private var gate = false
    private var outside = false

    fun travel(a: V,b: V) {
        val d = a.z-.29f/.26f*a.x
        val e = b.z-.29f/.26f*b.x
        if (d*e<=0f && d!=e) {
            val crossing = a+(b-a)*(d/(d-e))
            if (crossing.y<.59f && crossing.lengthXZ()<.18f) gate = true
        }
        if (a.x*b.x<=0f && b.z<-.45f) outside = true
    }
    private fun V.lengthXZ() = sqrt(x*x+z*z)
    fun hit(left: Boolean,p: V,n: Int) {
        if (from!=null && from!=left && n-count==1 && start.x*p.x<0f &&
            abs(p.x)>.16f && abs(start.x)>.16f && left==(p.x<0f) && from==(start.x<0f)) {
            if (gate && start.z*p.z<0f) between++
            else if (outside && !gate) front++
        }
        gate=false
        outside=false
        start=p
        from=left
        count=n
    }
}

internal fun target(i: Int): V {
    val side = if (i%2==0) 1f else -1f
    return if (i%24 in 10..20) V(.37f*side,.74f,-.19f*side)
    else V(.34f*side,.76f,-.69f)
}
internal fun drill(demo: Boolean) = Dribble(demo,target(0).copy(y=1.03f),true)
