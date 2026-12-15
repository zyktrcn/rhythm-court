package com.example.picodemo.content

import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import com.example.picodemo.platform.LaunchActivity
import com.pico.spatial.core.ecs.*
import com.pico.spatial.core.math.*
import com.pico.spatial.tracking.hand.*
import com.pico.spatial.tracking.hmd.HMDTrackingProvider
import com.pico.spatial.ui.foundation.content.SpatialView
import com.pico.spatial.ui.foundation.gesture.TargetEntity
import com.pico.spatial.ui.foundation.gesture.detectSpatialTapGesture
import dev.gesture.V
import kotlinx.coroutines.*
import kotlin.math.*

private const val HAND = "com.picovr.permission.HAND_TRACKING"
private val Entity.t get() = checkNotNull(components[TransformComponent::class.java])
private fun Entity.place(x:Float,y:Float,z:Float,s:Float=1f) {
    t.setPosition(Vector3(x,y,z))
    t.setScaleVector(Vector3(s,s,s))
}
private fun Entity.touchable() {
    if (components.has(CollisionComponent::class.java)) components.set(InteractableComponent())
    getChildren().forEach { it.touchable() }
}

private class CourtScene(private val startFlat: Boolean,private val startBlind: Boolean,private val startPickup: Boolean,private val startHold: Boolean,private val startLoose: Boolean,private val startPower: Boolean,private val startAlternating: Boolean,private val startCrossPower: Boolean,private val startGatePower: Boolean,private val startShot: Boolean,private val startFull: Boolean) {
    private var power: PowerSequence?=null
    private lateinit var shotScore: Entity
    private lateinit var shotRange: Entity
    private lateinit var predicted: Entity
    private lateinit var actual: Entity
    private val dots=mutableListOf<Entity>()
    private var lastArc: Arc?=null
    private var lastLanding: V?=null
    private lateinit var powerScore: Entity
    private var replay: FlatReplay? = null
    private lateinit var replayScore: Entity
    private lateinit var blindMonitor: Entity
    private lateinit var monitor: Entity
    private lateinit var marker: Entity
    private lateinit var miniLeft: Entity
    private lateinit var miniRight: Entity
    private var flashUntil = 0f
    val root = Entity().apply { components.set(TransformComponent()) }
    private val rig = Entity().apply { components.set(TransformComponent()) }
    private lateinit var stance: Entity
    private lateinit var gateLegs: List<Entity>
    private lateinit var left: Entity
    private lateinit var looseLeft: Entity
    private lateinit var spinScore: Entity
    private lateinit var gripLeft: Entity
    private lateinit var grip: Entity
    private lateinit var right: Entity
    private lateinit var otherSleeve: Entity
    private val pad = Entity().apply { components.set(TransformComponent()) }
    private lateinit var ball: Entity
    private lateinit var hand: Entity
    private lateinit var sleeve: Entity
    private lateinit var shadow: Entity
    private lateinit var score: Entity
    private lateinit var board: Entity
    private val digits = mutableListOf<Entity>()
    private val pool = List(16) { mutableMapOf<Char,Entity>() }
    private var displayed = -1

    private fun updateStats() {
        val shot=game.shot
        val shooting=(power as? ShotReplay)?.dribbling==false || shot!=null
        val spinMode=replay?.hold==true
        val rpm=if (spinMode) (game.spin.length()*30f/PI).roundToInt() else 0
        val tick = if (shooting) when {
            shot==null -> -2
            shot.flying -> -3
            else -> -4
        } else if (spinMode) game.taps*10000+rpm else if (game.dual) game.taps else game.bounces
        if (displayed == tick) return
        displayed = tick
        if ((power as? ShotReplay)?.full==true) powerScore.enabled=!shooting
        shotRange.enabled=shot?.actual!=null
        shotScore.enabled=shooting && shot?.actual==null
        if (practice) score.enabled=!shooting
        fun number(x: Float)=String.format(java.util.Locale.US,if(x<10f) "%.2f" else "%.1f",x)
        val rows = if (shooting) {
            if (shot==null) listOf("-","-","","")
            else if (shot.flying) listOf(number(shot.launch.velocity.length()),shot.rpm.roundToInt().toString(),"","")
            else {
                fun range(p: V)=number((p-shot.launch.origin).copy(y=0f).length())
                listOf(range(shot.arc.landing),range(requireNotNull(shot.actual)),"","")
            }
        } else if (power!=null) listOf(
            if (game.taps==0) "-" else String.format(java.util.Locale.US,"%.2f",game.downSpeed),
            if (game.taps==0) "-" else game.hitRpm.roundToInt().toString(),"","")
        else if (spinMode) listOf(game.taps.toString(),rpm.toString(),"","")
        else if (replay!=null) listOf(game.taps.toString(),game.assisted.toString(),"","")
        else if (game.dual) listOf(game.crosses.toString(),game.between.toString(),"","")
        else if (displayed==0) List(4) { "-" } else listOf(
            if (game.taps==0) "-" else (game.contactHeight*100).roundToInt().toString(),
            String.format(java.util.Locale.US,"%.1f",game.floorImpulse),
            game.angle.roundToInt().toString(),
            (game.peakCompression*100).roundToInt().toString()
        )
        rows.forEachIndexed { row, value ->
            value.takeLast(4).padStart(4).forEachIndexed { col, c ->
                val slot = pool[row*4+col]
                slot.values.forEach { it.enabled = false }
                if (c!=' ') {
                    val glyph = slot.getOrPut(c) {
                        checkNotNull(digits["0123456789.-".indexOf(c)].clone()).also { check(root.addChild(it)) }
                    }
                    if (game.dual) glyph.place(.365f+.054f*col,height+1.24f-.111f*row,distance-1.775f,.053f)
                    else glyph.place(-.956f+.061f*col,height+.602f-.1415f*row,distance-1.775f,.061f)
                    glyph.enabled = true
                }
            }
        }
    }

    private val signs = mutableListOf<Entity>()
    private val controls = mutableListOf<Entity>()
    private var practice = false
    private var denied = false
    private var game = Dribble(true)
    private var head: HMDTrackingProvider? = null
    private var provider: HandTrackingProvider? = null
    private var sampling: Job? = null
    private val trackers = List(2) { PalmTracker() }
    private var previous = -1L
    private var remainder = 0f
    private var phase = -1
    private var eye = Vector3.ZERO
    private var forward = Vector3(0f,0f,-1f)
    private var heading = 0f
    private var distance = 1.12f
    private var height = .80f
    private var closed = false

    private suspend fun load(name: String,parent: Entity=root): Entity {
        val model = Entity.loadSuspend("asset://models/$name.glb")
        if (!model.components.has(TransformComponent::class.java)) model.components.set(TransformComponent())
        check(parent.addChild(model))
        return model
    }

    suspend fun setup() {
        root.enabled = false
        check(root.addChild(rig))
        load("court",rig)
        val thread=load("netCord",rig)
        threads=List(game.net.cords.size) { i ->
            if (i==0) thread else checkNotNull(thread.clone()).also { check(rig.addChild(it)) }
        }
        stance = load("stance",rig)
        gateLegs=listOf(load("gateLower",rig),load("gateUpper",rig))
        left = load("left",rig)
        right = load("right",rig)
        looseLeft = load("looseLeft",rig)
        powerScore = load("powerScore")
        shotScore=load("shotScore")
        shotRange=load("shotRange")
        predicted=load("predicted",rig).apply { enabled=false }
        actual=load("actual",rig).apply { enabled=false }
        val dot=load("arcDot",rig).apply { enabled=false }
        repeat(25) {
            dots+=checkNotNull(dot.clone()).also { check(rig.addChild(it)); it.enabled=false }
        }
        spinScore = load("spinScore")
        gripLeft = load("gripLeft",rig)
        grip = load("grip",rig)
        otherSleeve = load("sleeve",rig)
        replayScore = load("replayScore")
        blindMonitor = load("blindMonitor")
        monitor = load("monitor")
        score = load("score")
        board = load("stats")
        for (i in 0..11) digits += load("glyph$i").apply { enabled = false }
        check(rig.addChild(pad))
        ball = load("basketball",pad)
        fun mini(source: Entity) = checkNotNull(source.clone()).also { check(root.addChild(it)) }
        marker = mini(ball)
        miniLeft = mini(left)
        miniRight = mini(right)
        hand = load("hand")
        sleeve = load("sleeve",rig)
        shadow = load("shadow",rig)
        for (i in 0..62) signs += load("phase$i").apply { enabled = false }
        for (i in 0..15) controls += load("mode$i").apply {
            enabled = false
            createCollisionShapes(true)
            touchable()
        }
        val hmd = HMDTrackingProvider()
        try {
            hmd.start()
            delay(450)
            val pose = hmd.latestData.hmdPose
            eye = pose.position
            val f = pose.rotation.rotateVector(Vector3(0f,0f,-1f))
            heading = atan2(-f.x,-f.z)*180f/PI.toFloat()
            forward = EulerAngles(0f,heading,0f).toQuat().rotateVector(Vector3(0f,0f,-1f))
        } finally { hmd.stop() }
        restart(false,flat=startFlat || startBlind,blind=startBlind,pick=startPickup,hold=startHold,loose=startLoose,strength=startPower || startAlternating || startCrossPower || startGatePower,alternating=startAlternating,crossPower=startCrossPower,gatePower=startGatePower,shoot=startShot || startFull,full=startFull)
        root.enabled = true
        Log.i("Dribble","ready eye=$eye forward=$forward")
    }

    private fun buttons() {
        controls.forEachIndexed { i,e ->
            e.enabled = if (power is ShotReplay) i in listOf(0,5,15) else if (power is CrossoverPower) i in listOf(0,5,12,13,14) else when(i) {
                0 -> !practice && !denied
                1,2 -> practice
                3 -> denied
                4 -> !practice && game.dual && replay==null && power==null
                5 -> !practice && (!game.dual || replay!=null || power!=null)
                6 -> !practice && game.dual && replay==null
                10 -> !practice && replay?.hold==true
                7 -> !practice && game.dual && replay?.pickup!=true
                else -> !practice && game.dual
            }
            if (i==15) e.place(1.04f,height+if (power is ShotReplay) .99f else .19f,distance-1.78f,.56f)
            else if (i==14) e.place(1.04f,height+if (power is CrossoverPower) .79f else .39f,distance-1.78f,.56f)
            else if (i==13) e.place(-1.04f,height+if (power is CrossoverPower) .99f else .39f,distance-1.78f,.56f)
            else if (i==12 && power is CrossoverPower) e.place(1.04f,height+.99f,distance-1.78f,.56f)
            else if (i==12) e.place(-1.04f,height+.59f,distance-1.78f,.56f)
            else if (i==11) e.place(1.04f,height+if (replay==null || replay?.hold==true) .59f else .79f,distance-1.78f,.56f)
            else if (i==10) e.place(1.04f,height+.79f,distance-1.78f,.56f)
            else if (i==9) e.place(1.04f,height+if (replay==null) .79f else .99f,distance-1.78f,.56f)
            else if (i==8) e.place(-1.04f,height+if (replay?.pickup==true) .99f else .79f,distance-1.78f,.56f)
            else if (i==7) e.place(-1.04f,height+.99f,distance-1.78f,.56f)
            else if (i==6) e.place(1.04f,height+.99f,distance-1.78f,.56f)
            else if (game.dual) e.place(if (i==2 || i>=4) 1.04f else -1.04f,height+1.19f,distance-1.78f,.56f)
            else e.place(-1f,height+if (i==2 || i>=4) -.225f else -.025f,distance-1.78f,.62f)
        }
    }

    private fun restart(live: Boolean,dual: Boolean=true,flat: Boolean=false,blind: Boolean=false,pick: Boolean=false,hold: Boolean=false,loose: Boolean=false,strength: Boolean=false,alternating: Boolean=false,crossPower: Boolean=false,gatePower: Boolean=false,shoot: Boolean=false,full: Boolean=false) {
        looseLeft.enabled=false
        gripLeft.enabled=false
        power=if (full) ShotReplay(4,full=true) else if (shoot) ShotReplay(0) else if (crossPower || gatePower) CrossoverPower(betweenLegs=gatePower) else if (alternating) AlternatingPower() else if (strength) PowerReplay(0) else null
        replay = if (strength || shoot) null else if (hold || loose) FlatReplay(hold=true,loose=loose) else if (pick) FlatReplay(pickup=true) else if (flat) FlatReplay(blackout=blind) else null
        grip.enabled=false
        flashUntil = 0f
        practice = live
        denied = false
        phase = -1
        previous = -1L
        remainder = 0f
        distance = if (gatePower) .25f else if (live || flat) .07f else if (dual) .435f else 1.12f
        height = if (live || flat) 1.52f else if (dual) 1.67f else .8f
        root.t.setPosition(root.convertPositionFromWorld(eye,forward,distance,height))
        root.t.setQuaternion(EulerAngles(0f,heading,0f).toQuat())
        val pitch = EulerAngles(if (shoot) -8f else if (gatePower) 76f else if (strength) 36f else if (dual && !live && !flat) 57f else 0f,0f,0f).toQuat()
        val offset = pitch.rotateVector(Vector3(0f,height,distance))
        rig.t.setQuaternion(pitch)
        rig.t.setPosition(Vector3(0f,height-offset.y,distance-offset.z))
        stance.enabled = dual && !gatePower
        gateLegs.forEach { it.enabled=gatePower }
        left.enabled = dual && !live
        right.enabled = dual && !live
        otherSleeve.enabled = dual && !live
        hand.enabled = !live && !dual
        sleeve.enabled = !live
        game = power?.game ?: replay?.game ?: if (dual) drill(!live) else Dribble(true)
        displayed = -1
        board.enabled = !dual
        blindMonitor.enabled = blind
        blindMonitor.place(0f,height-.69f,distance-1.78f,1.15f)
        monitor.enabled = flat && !blind
        marker.enabled = flat
        miniLeft.enabled = flat
        miniRight.enabled = flat
        monitor.place(0f,height-.69f,distance-1.78f,1.15f)
        replayScore.enabled = flat
        replayScore.place(.355f,height+1.19f,distance-1.78f,.69f)
        spinScore.enabled=replay?.hold==true
        spinScore.place(.355f,height+1.19f,distance-1.78f,.69f)
        shotScore.place(.355f,height+1.19f,distance-1.78f,.69f)
        shotRange.place(.355f,height+1.19f,distance-1.78f,.69f)
        powerScore.enabled=strength && !shoot
        powerScore.place(.355f,height+1.19f,distance-1.78f,.69f)
        score.enabled = dual && !flat && replay?.hold!=true && !strength && !shoot
        score.place(.355f,height+1.19f,distance-1.78f,.69f)
        board.place(-1f,height+.39f,distance-1.78f,.69f)
        signs.forEach { if (dual) it.place(-.355f,height+1.19f,distance-1.78f,.69f) else it.place(-1f,height+.81f,distance-1.78f,.69f) }
        buttons()
        render()
    }

    private fun Entity.convertPositionFromWorld(p: Vector3,d: Vector3,z: Float,h: Float) =
        getParent()?.convertPositionFrom(Vector3(p.x+d.x*z,p.y-h,p.z+d.z*z),null)
            ?: Vector3(p.x+d.x*z,p.y-h,p.z+d.z*z)

    fun action(target: Entity?): Int {
        var e = target
        while (e != null) {
            val node = e
            val i = controls.indexOfFirst { it.id==node.id }
            if (i>=0) return i
            e = node.getParent()
        }
        return -1
    }

    private fun stopHands() {
        sampling?.cancel()
        sampling = null
        provider?.stop()
        provider = null
        head?.stop()
        head=null
        trackers.forEach { it.reset() }
    }

    fun change(index: Int,scope: CoroutineScope,granted: Boolean) {
        if (closed || index<0) return
        if (index==1) { stopHands(); restart(false); return }
        if (index==2) { trackers.forEach { it.reset() }; game = drill(false); displayed=-1; return }
        if (index>=4) { restart(false,index!=4,flat=index in 6..7,blind=index==7,pick=index==8,hold=index==9,loose=index==10,strength=index in 11..14,alternating=index==12,crossPower=index==13,gatePower=index==14,shoot=index==15); return }
        if (!granted) { denied=true; buttons(); return }
        val source = HandTrackingProvider()
        try {
            source.start()
            provider = source
            head=HMDTrackingProvider().also { it.start() }
            restart(true)
            sampling = scope.launch {
                source.dataFlow.collect { value ->
                    val now = SystemClock.elapsedRealtimeNanos()*1e-6
                    val samples=listOf(value.left,value.right).mapIndexed { side,pose ->
                        val joints = if (pose==null) emptyList() else HandJoint.Index.values().map {
                            val p = root.convertPositionFrom(pose[it].position,null)
                            V(p.x,p.y,p.z)
                        }
                        trackers[side].sample(joints,side==0,now)
                        joints
                    }
                    val y=head?.latestData?.hmdPose?.position?.y ?: eye.y
                    game.pickup.update(game,samples,eye.y-y,now)
                }
            }
        } catch (e: Exception) {
            stopHands()
            Log.e("Dribble","tracking",e)
            denied=true
            buttons()
        }
    }

    private fun arm(model: Entity,cloth: Entity,h: Palm) {
        val side = if (h.left) -1f else 1f
        val a = h.p
        val n = h.down
        val tilt = Quat(-n.z,0f,n.x,1f-n.y).normalize()
        val wristAngle = replay?.wristDegrees(h.left) ?: power?.wristDegrees(h.left) ?: 0f
        val pose = tilt*EulerAngles(0f,side*22f+wristAngle,0f).toQuat()
        model.place(a.x,a.y,a.z)
        model.t.setQuaternion(pose)
        val w = pose.rotateVector(Vector3(0f,.048f,.117f))
        val wrist = a+V(w.x,w.y,w.z)
        val lean = replay?.takeIf { it.pickup }?.bend ?: 0f
        val arm = V(side*.48f,1.13f-.62f*lean,.79f-.66f*lean)-wrist
        val axis = arm*(1f/arm.length())
        cloth.t.setPosition(Vector3(wrist.x,wrist.y,wrist.z))
        cloth.t.setScaleVector(Vector3(1f,arm.length(),1f))
        cloth.t.setQuaternion(Quat(axis.z,0f,-axis.x,1f+axis.y).normalize())
    }

    private fun trajectory(shot: Shot?) {
        val arc=shot?.arc
        if (lastArc!==arc) {
            lastArc=arc
            predicted.enabled=arc!=null
            if (arc!=null) {
                val p=arc.landing
                predicted.place(p.x,.025f,p.z)
                Log.i("Dribble","arc yaw=${shot.yaw} speed=${shot.launch.velocity.length()} rpm=${shot.rpm} landing=$p")
            }
            dots.forEachIndexed { i,dot ->
                dot.enabled=arc!=null
                if (arc!=null) {
                    val p=arc.point(arc.duration*(i+1)/(dots.size+1))
                    dot.place(p.x,p.y,p.z,(-p.z*.35f).coerceIn(.52f,2.1f))
                }
            }
        }
        val landing=shot?.actual
        if (lastLanding!=landing) {
            lastLanding=landing
            actual.enabled=landing!=null
            if (landing!=null) {
                actual.place(landing.x,.03f,landing.z)
                Log.i("Dribble","landed=$landing scored=${shot.scored} rim=${shot.rimHits} board=${shot.boardHits} error=${(landing-shot.arc.landing).length()}")
            }
        }
    }

    private lateinit var threads: List<Entity>
    private var shownNet: BasketNet?=null
    private var netVersion=-1
    private fun renderNet(net: BasketNet) {
        if (net===shownNet && net.version==netVersion) return
        shownNet=net
        netVersion=net.version
        net.cords.forEachIndexed { i,cord ->
            val a=net[cord.bottom]
            val d=net[cord.top]-a
            val axis=d.unit()
            val transform=threads[i].t
            transform.setPosition(Vector3(a.x,a.y,a.z))
            transform.setScaleVector(Vector3(1f,d.length(),1f))
            transform.setQuaternion(Quat(axis.z,0f,-axis.x,1f+axis.y).normalize())
        }
    }

    private fun render() {
        updateStats()
        val b = game
        renderNet(b.net)
        trajectory(if ((power as? ShotReplay)?.closeUp==true) null else b.shot)
        (power as? ShotReplay)?.let {
            // Only the replay follows the apex. Practice always uses the HMD pose.
            val impactView=it.index>=6
            val pose=if (it.closeUp) EulerAngles(0f,if (impactView) -62f else -46f,0f).toQuat()
                else EulerAngles(it.pitchDegrees,0f,0f).toQuat()
            val pivot=if (it.closeUp) Vector3(0f,if (impactView) 3.24f else 2.84f,RIM_Z) else Vector3(0f,height,distance)
            val offset=pose.rotateVector(pivot)
            val depth=if (impactView) 1.32f else if (it.closeUp) .94f else 0f
            rig.t.setQuaternion(pose)
            rig.t.setPosition(Vector3(-offset.x,height-offset.y,distance-depth-offset.z))
            left.enabled=!it.closed
            right.enabled=!it.closed
            grip.enabled=it.closed
            gripLeft.enabled=it.closed
        }
        val p = b.pos
        val c = b.compression
        val ry = R*(1-c)
        val rx = R/sqrt(1-c)
        pad.t.setScaleVector(Vector3(rx,ry,rx))
        pad.t.setPosition(Vector3(p.x,ry+max(0f,p.y-R)*b.lift,p.z))
        val q = b.rotation
        ball.t.setQuaternion(Quat(q.x,q.y,q.z,q.w)*EulerAngles(-14f,21f,-22f).toQuat())
        val radius = .15f+.07f*p.y
        shadow.place(p.x,.002f,p.z,radius)
        replay?.takeIf { it.pickup }?.let { run ->
            // Simulate the viewer leaning down and forward only in the scripted test.
            val k=run.bend
            val pitch=EulerAngles(57f+6f*k,0f,0f).toQuat()
            val offset=pitch.rotateVector(Vector3(.20f*k,height-.67f*k,distance-.68f*k))
            rig.t.setQuaternion(pitch)
            rig.t.setPosition(Vector3(-offset.x,height-offset.y,distance-offset.z))
            right.enabled=!b.pickup.held
            grip.enabled=b.pickup.held
        }
        replay?.takeIf { it.hold }?.let { run ->
            val pitch=EulerAngles(57f-25f*run.lookingUp,0f,0f).toQuat()
            val offset=pitch.rotateVector(Vector3(0f,height,distance))
            rig.t.setQuaternion(pitch)
            rig.t.setPosition(Vector3(0f,height-offset.y,distance-offset.z))
            looseLeft.enabled=run.slipping
            left.enabled=!run.curled(true) && !run.slipping
            gripLeft.enabled=run.curled(true) && !run.slipping
            right.enabled=!run.curled(false)
            grip.enabled=run.curled(false)
        }
        replay?.takeUnless { it.pickup || it.hold }?.let { run ->
            if (run.blackout) {
                val visible = !run.hidden
                if (left.selfEnabled!=visible) {
                    left.enabled=visible
                    right.enabled=visible
                    sleeve.enabled=visible
                    otherSleeve.enabled=visible
                    miniLeft.enabled=visible
                    miniRight.enabled=visible
                }
                marker.enabled = kotlin.math.abs(p.x)<.94f
            }
            fun show(model: Entity, h: Palm) {
                val n = h.down
                model.place(h.p.x*.50f,height-.965f+.49f*h.p.y,distance-1.68f,.51f)
                model.t.setQuaternion(Quat(-n.z,0f,n.x,1f-n.y).normalize()*
                    EulerAngles(0f,if (h.left) -64f else 64f,0f).toQuat())
            }
            show(miniLeft,run.visual(true))
            show(miniRight,run.visual(false))
            marker.place(p.x*.50f,height-.965f+.49f*p.y,distance-1.68f,.06f)
            marker.t.setQuaternion(Quat(q.x,q.y,q.z,q.w))
            marker.t.setScaleVector(Vector3(rx*.5f,ry*.5f,rx*.5f))
        }
        val mode = when {
            power!=null -> power!!.phase
            b.shot?.scored==true -> 56
            b.shot?.flying==true -> 58
            b.shot!=null -> 57
            replay?.slipping==true && !b.pickup.held -> if (b.paused) 16 else 29
            replay?.hold==true && b.taps<4 -> listOf(32,30,31,30)[b.taps]
            replay?.hold==true && b.pickup.held && replay?.cushioning==true -> 28
            b.pickup.held && (b.pickup.movingCatch || b.pickup.twoHanded) -> when {
                b.pickup.twoHanded && p.y>1.24f -> 25
                b.pickup.twoHanded && p.z<-.70f -> 24
                b.pickup.twoHanded -> 23
                b.pickup.owner==0 -> 26
                else -> 22
            }
            replay?.hold==true && b.gathers==0 && b.taps==4 -> 27
            replay?.hold==true && b.gathers>0 && b.taps==4 -> 20
            replay?.hold==true && b.taps==5 -> 21
            b.pickup.held -> if (p.y<.32f) 18 else 19
            b.paused && (practice || replay?.pickup==true) -> 17
            replay?.pickup==true -> if (b.taps==0) 20 else 21
            b.paused -> 16
            b.settling -> 15
            replay?.blackout==true -> when {
                replay?.hidden!=true -> if (b.time<3f) 10 else 12
                b.time<flashUntil -> 14
                b.exhausted -> 13
                else -> 11
            }
            practice && b.time<flashUntil -> 14
            practice && b.exhausted -> 13
            replay!=null && replay?.hold!=true -> if (b.time<flashUntil) 9 else 8
            practice -> 4
            b.dual && b.slow -> 7
            b.dual -> if (b.through) 6 else 5
            b.slow -> 3
            b.beat in 12..19 -> 2
            b.beat in 6..24 -> 1
            else -> 0
        }
        if (mode!=phase) {
            signs.forEachIndexed { i,e -> e.enabled = i==mode }
            if (replay?.hold==true) Log.i("Dribble","phase=$mode t=${replay?.seconds} hand=${b.pickup.owner} both=${b.pickup.twoHanded} taps=${b.taps} pos=$p")
            phase = mode
        }
        if (b.dual) {
            if (!practice) {
                arm(if (looseLeft.selfEnabled) looseLeft else if (gripLeft.selfEnabled) gripLeft else left,otherSleeve,power?.visual(true) ?: replay?.visual(true) ?: b.shownHand(true))
                arm(if (grip.selfEnabled) grip else right,sleeve,power?.visual(false) ?: replay?.visual(false) ?: b.shownHand(false))
            }
            return
        }
        b.palm?.let { h ->
            val tilt = atan2(h.down.x,-h.down.y)
            val a = h.p
            hand.place(a.x,a.y,a.z,1.12f)
            hand.t.setQuaternion(EulerAngles(0f,0f,tilt*180f/PI.toFloat()).toQuat())
            val wrist = a+V(.12f*cos(tilt)-.05f*sin(tilt),.12f*sin(tilt)+.05f*cos(tilt),0f)
            val arm = V(1.6f,1.52f,.25f)-wrist
            val axis = arm*(1f/arm.length())
            sleeve.t.setPosition(Vector3(wrist.x,wrist.y,wrist.z))
            sleeve.t.setScaleVector(Vector3(1f,arm.length(),1f))
            sleeve.t.setQuaternion(Quat(axis.z,0f,-axis.x,1f+axis.y).normalize())
        }
    }

    fun frame(nanos: Long) {
        val delta = if (previous<0L) 0f else ((nanos-previous)*1e-9f).coerceIn(0f,.1f)
        previous = nanos
        remainder += delta
        val now = SystemClock.elapsedRealtimeNanos()*1e-6
        while (true) {
            val trial=power
            val dt = if (trial!=null) DT/trial.timeScale else if (game.slow) DT*5 else DT
            if (remainder<dt) break
            if (trial!=null) {
                if (trial is ShotReplay && !trial.full && trial.finished && trial.index<8) {
                    trial.game.shot?.let { s ->
                        Log.i("Dribble","trial=${trial.index} rim=${s.rimHits} board=${s.boardHits} score=${s.scored}")
                    }
                    val next=ShotReplay(trial.index+1)
                    power=next
                    game=next.game
                    displayed=-1
                    continue
                }
                if (trial is PowerReplay && trial.finished && trial.level<2) {
                    val next=PowerReplay(trial.level+1)
                    power=next
                    game=next.game
                    displayed=-1
                    continue
                }
                val hits=game.taps
                val gathers=game.gathers
                trial.step()
                if (game.gathers!=gathers) Log.i("Dribble","gather t=${game.time} both=${game.pickup.twoHanded} taps=${game.taps}")
                if (hits!=game.taps) Log.i("Dribble","tap=${game.taps} left=${game.lastLeft} cross=${game.crosses} gate=${game.between} bounces=${game.bounces} t=${game.time} stroke=${game.lastStroke} speed=${game.downSpeed} rpm=${game.hitRpm} y=${game.contactHeight}")
                remainder-=dt
                continue
            }
            val n = game.bounces
            val stopping = game.settling
            val before = if (practice) game.rhythmHits else game.assisted
            val run = replay
            val priorTaps=game.taps
            val held = game.pickup.held
            if (run!=null) run.step()
            else if (practice) game.trackedStep(trackers,now-(remainder-dt)*1000)
            else game.step()
            if ((if (practice) game.rhythmHits else game.assisted)!=before) flashUntil=game.time+.36f
            if (priorTaps!=game.taps && run?.hold==true) Log.i("Dribble","contact=${game.taps} spin=${game.spin} rpm=${game.spin.length()*30/PI}")
            if (held!=game.pickup.held) Log.i("Dribble","held=${game.pickup.held} t=${run?.seconds} pos=${game.pos} v=${game.velocity}")
            if (stopping!=game.settling) Log.i("Dribble","settling=${game.settling} paused=${game.paused} t=${game.time} tap=${game.taps} pos=${game.pos} v=${game.velocity}")
            remainder -= dt
            if (game.bounces!=n) Log.i("Dribble","t=${game.time} tap=${game.taps} assisted=${game.assisted} rhythm=${game.rhythmHits} hidden=${run?.hidden} flat=${replay!=null} front=${game.crosses} gate=${game.between} h=${game.contactHeight} in=${game.impact} out=${game.rebound} deg=${game.angle} squash=${game.compression} slow=${game.slow}")
        }
        render()
    }

    fun dispose() {
        closed = true
        stopHands()
        root.destroy(true)
    }
}

@Composable
internal fun Court() {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val scene = remember {
        val host = generateSequence(context) { (it as? ContextWrapper)?.baseContext }
            .filterIsInstance<LaunchActivity>().firstOrNull()
        CourtScene(host?.intent?.getBooleanExtra("flat_replay",false)==true,
            host?.intent?.getBooleanExtra("blind_replay",false)==true,
            host?.intent?.getBooleanExtra("pickup_replay",false)==true,
            host?.intent?.getBooleanExtra("hold_replay",false)==true,
            host?.intent?.getBooleanExtra("loose_replay",false)==true,
            host?.intent?.getBooleanExtra("power_replay",false)==true,
            host?.intent?.getBooleanExtra("alternating_power",false)==true,
            host?.intent?.getBooleanExtra("crossover_power",false)==true,
            host?.intent?.getBooleanExtra("gate_power",false)==true,
            host?.intent?.getBooleanExtra("shot_replay",false)==true,
            host?.intent?.getBooleanExtra("full_replay",false)==true)
    }
    var task by remember { mutableStateOf<Job?>(null) }
    DisposableEffect(scene) { onDispose { task?.cancel(); scene.dispose() } }
    SpatialView(modifier=Modifier.pointerInput(scene) {
        detectSpatialTapGesture(context,TargetEntity.any()) { hit ->
            val i = scene.action(hit.targetEntity)
            if (i==0 || i==3) {
                val activity = generateSequence(context) { (it as? ContextWrapper)?.baseContext }
                    .filterIsInstance<LaunchActivity>().firstOrNull()
                if (context.checkSelfPermission(HAND)==PackageManager.PERMISSION_GRANTED) scene.change(i,scope,true)
                else activity?.askForHands(arrayOf(HAND)) { scene.change(i,scope,it) } ?: scene.change(i,scope,false)
            } else scene.change(i,scope,true)
        }
    },initial={content,_ ->
        content.addEntity(scene.root)
        task = scope.launch {
            try {
                scene.setup()
                while (isActive) scene.frame(withFrameNanos { it })
            } catch(e: CancellationException) { throw e }
            catch(e: Exception) { Log.e("Dribble","court",e) }
        }
    },update={_,_->})
}
