package com.spyderrex.vespertine.engine

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

// ============================================================================ matrices (column-major)
object M4 {
    fun mul(a: FloatArray, b: FloatArray): FloatArray {
        val r = FloatArray(16)
        for (c in 0 until 4) for (rr in 0 until 4) {
            var s = 0f
            for (k in 0 until 4) s += a[k * 4 + rr] * b[c * 4 + k]
            r[c * 4 + rr] = s
        }
        return r
    }

    fun perspective(fovy: Float, aspect: Float, near: Float, far: Float): FloatArray {
        val f = 1f / tan(fovy / 2)
        val r = FloatArray(16)
        r[0] = f / aspect; r[5] = f; r[10] = (far + near) / (near - far); r[11] = -1f; r[14] = 2 * far * near / (near - far)
        return r
    }

    fun ortho(l: Float, rr: Float, b: Float, t: Float, n: Float, f: Float): FloatArray {
        val r = FloatArray(16)
        r[0] = 2 / (rr - l); r[5] = 2 / (t - b); r[10] = -2 / (f - n)
        r[12] = -(rr + l) / (rr - l); r[13] = -(t + b) / (t - b); r[14] = -(f + n) / (f - n); r[15] = 1f
        return r
    }

    fun lookAt(ex: Float, ey: Float, ez: Float, cx: Float, cy: Float, cz: Float): FloatArray {
        var fx = cx - ex; var fy = cy - ey; var fz = cz - ez
        val fl = sqrt(fx * fx + fy * fy + fz * fz); fx /= fl; fy /= fl; fz /= fl
        // side = f x up(0,1,0)
        var sx = -fz; var sz = fx; val sy = 0f
        val sl = sqrt(sx * sx + sz * sz).coerceAtLeast(1e-6f); sx /= sl; sz /= sl
        // u = s x f
        val ux = sy * fz - sz * fy; val uy = sz * fx - sx * fz; val uz = sx * fy - sy * fx
        val r = FloatArray(16)
        r[0] = sx; r[4] = sy; r[8] = sz
        r[1] = ux; r[5] = uy; r[9] = uz
        r[2] = -fx; r[6] = -fy; r[10] = -fz
        r[12] = -(sx * ex + sy * ey + sz * ez)
        r[13] = -(ux * ex + uy * ey + uz * ez)
        r[14] = fx * ex + fy * ey + fz * ez
        r[15] = 1f
        return r
    }

    /** m * (x,y,z,1) -> clip coords */
    fun project(m: FloatArray, x: Float, y: Float, z: Float, out: FloatArray) {
        for (i in 0 until 4) out[i] = m[i] * x + m[4 + i] * y + m[8 + i] * z + m[12 + i]
    }
}

// ============================================================================ snapshot from the game
enum class ActorKind { PLAYER, NPC, MONSTER, BOSS, CHEST, STAIRS_DOWN, STAIRS_UP, DOOR, SHRINE, CAIRN }

class ActorSnap(
    val id: Int, val kind: ActorKind, val model: Int, val x: Int, val y: Int, val yaw: Float,
    val label: String = "", val labelColor: Int = 0xE6DCC6, val marker: Char = ' ',
    val open: Boolean = false, val elite: Boolean = false, val scale: Float = 1f,
)

class SceneSnap(
    val mapKey: Int,
    val map: MapData,
    val actors: List<ActorSnap>,
    val playerId: Int,
    val dayPhase: Float,          // 0 midnight .. 0.5 noon .. 1
    val dusk: Float,
    val ash: Float,
    val dread: Float,
    val toll: Float,
    val battleEnemy: Int = -1,    // actor id while fighting
    val camYaw: Float = Float.NaN, // explore camera heading; NaN = follow the player's facing
)

class Floating(var text: String, var actor: Int, var age: Float, val color: Int, val life: Float, var dy: Float = 0f)

/** Everything the GPU needs for one frame. */
class FrameData {
    var viewProj = FloatArray(16)
    var shadowMat = FloatArray(16)
    val camPos = FloatArray(3)
    val camRight = FloatArray(3)
    val camUp = FloatArray(3)
    val moonDir = FloatArray(3)
    val moonCol = FloatArray(3)
    val skyAmb = FloatArray(3)
    val groundAmb = FloatArray(3)
    val fogCol = FloatArray(3)
    var fogDensity = 0.04f
    var exposure = 2f
    var time = 0f
    var dread = 0f
    var shadowOn = true
    val player = FloatArray(3)
    val focus2 = FloatArray(3)           // the enemy in battle: walls between it and the camera are cut away
    var focus2On = false
    val lightPos = FloatArray(16 * 4)
    val lightCol = FloatArray(16 * 4)
    var lightCount = 0
    val dynamic = InstanceSink(2048)
    var particles = FloatArray(4096 * 8)
    var particleCount = 0
    val visibleChunks = ArrayList<Chunk>()
    var cols = 1
    var rows = 1
    var overlay = IntArray(1)            // 0 = none, else (glyph << 24) | rgb
    var bg = floatArrayOf(0.02f, 0.017f, 0.02f)
}

/**
 * Turns game snapshots into frames: smooth movement, animation, camera,
 * lighting, particles and floating labels. Runs on the render thread.
 */
class Director {
    private class ActorState(var x: Float, var z: Float, var yaw: Float) {
        var walk = 0f; var moving = 0f
        var attackAt = -10f; var hurtAt = -10f; var castAt = -10f; var deathAt = -10f
        var lastSeen = 0f
    }

    private val states = HashMap<Int, ActorState>()
    private val parts = Parts(600)
    private val anim = AnimState()
    var snap: SceneSnap? = null
    var mesh: WorldMesh? = null
    private var meshKey = Int.MIN_VALUE
    private var camX = 0f; private var camZ = 0f; private var camYaw = 0f; private var camInit = false
    private var camDist = 7.5f
    private val floating = ArrayList<Floating>()
    private val pending = java.util.concurrent.ConcurrentLinkedQueue<Pair<Int, String>>()
    private val sparks = ArrayList<FloatArray>()     // x,y,z,vx,vy,vz,life,r,g,b
    var zoom = 1f
    var brightness = 1f
    private var time = 0f
    private val tmp4 = FloatArray(4)
    private val nearLights = ArrayList<FloatArray>()

    /** Called from the UI thread: animation triggers. kind: attack, hurt, cast, death, or "text:..."/"dmg:..." */
    fun trigger(actor: Int, kind: String) { pending.add(actor to kind) }

    private var battleSide = 1f
    private var battleSideFor = -1

    /** Puts the battle camera on whichever side of the fight has fewer walls in the way. */
    private fun pickBattleSide(m: MapData, cx: Float, cz: Float, ang: Float, reach: Float): Float {
        fun blocked(side: Float): Int {
            val yaw = ang + (PI / 2).toFloat() * 0.55f * side - (PI / 2).toFloat()
            // the camera sits behind the target along -forward, forward = (cos(yaw+pi/2), sin(yaw+pi/2)) after the -pi/2 shift
            val fx = cos(yaw + (PI / 2).toFloat()); val fz = sin(yaw + (PI / 2).toFloat())
            var n = 0
            var t = 0.6f
            while (t < reach) {
                val x = cx - fx * t; val z = cz - fz * t
                val tx = kotlin.math.floor(x + 0.5f).toInt(); val tz = kotlin.math.floor(z + 0.5f).toInt()
                if (tx < 0 || tz < 0 || tx >= m.width || tz >= m.height || m.wall(tx, tz) != 0) n++
                t += 0.5f
            }
            return n
        }
        return if (blocked(-1f) < blocked(1f)) -1f else 1f
    }

    private val meshLock = Any()
    private var building = Int.MIN_VALUE          // key being built, guarded by meshLock
    private val ready = HashMap<Int, WorldMesh>()   // finished meshes, guarded by meshLock
    private val worker = java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "mesh").apply { isDaemon = true; priority = Thread.NORM_PRIORITY - 1 } }
    /** True while a new area is being built and nothing of it can be shown yet. */
    @Volatile var loadingArea = false
    @Volatile var lastMeshError: Throwable? = null

    /** Meshes are built on a worker thread so the screen never freezes; the old one shows until the new one is ready. */
    fun ensureMesh(): WorldMesh? {
        val s = snap ?: return null
        val key = s.mapKey
        if (key != meshKey) {
            var got: WorldMesh? = null
            synchronized(meshLock) {
                got = ready.remove(key)
                if (got == null && building != key) {
                    building = key
                    val map = s.map
                    worker.execute {
                        val m = try { WorldMesh(map) } catch (e: Throwable) { lastMeshError = e; e.printStackTrace(); null }
                        synchronized(meshLock) {
                            if (m != null) { ready.clear(); ready[key] = m }
                            if (building == key) building = Int.MIN_VALUE
                        }
                    }
                }
            }
            got?.let { m ->
                val sameLevel = mesh != null && meshKey / 1000 == key / 1000
                mesh = m; meshKey = key
                if (!sameLevel) { states.clear(); camInit = false }
            }
        }
        val usable = mesh != null && meshKey / 1000 == key / 1000
        loadingArea = !usable
        return if (usable) mesh else null
    }

    fun build(f: FrameData, dt: Float, aspect: Float) {
        time += dt
        f.time = time
        val s = snap ?: return
        val mesh = ensureMesh() ?: return
        val outdoor = s.map.outdoor

        // ---- triggers
        while (true) {
            val (id, k) = pending.poll() ?: break
            val st = states[id]
            when {
                k == "attack" -> st?.attackAt = time
                k == "hurt" -> { st?.hurtAt = time; if (st != null) burst(st.x, 1f, st.z, 14, 1f, 0.9f, 0.6f) }
                k == "cast" -> { st?.castAt = time; if (st != null) burst(st.x, 1.2f, st.z, 20, 0.5f, 0.7f, 1f) }
                k == "death" -> st?.deathAt = time
                k.startsWith("dmg:") -> floating.add(Floating(k.substring(4), id, 0f, 0xFFFFFF, 1.3f))
                k.startsWith("crit:") -> floating.add(Floating(k.substring(5), id, 0f, 0xFFE070, 1.5f))
                k.startsWith("heal:") -> floating.add(Floating(k.substring(5), id, 0f, 0x77DD88, 1.3f))
                k.startsWith("hit:") -> floating.add(Floating(k.substring(4), id, 0f, 0xFF5555, 1.3f))
                k.startsWith("text:") -> floating.add(Floating(k.substring(5), id, 0f, 0x9FC0FF, 1.4f))
            }
        }

        // ---- actor smoothing
        var px = 0f; var pz = 0f; var pyaw = 0f
        for (a in s.actors) {
            val tx = a.x + 0.5f; val tz = a.y + 0.5f
            val st = states.getOrPut(a.id) { ActorState(tx, tz, a.yaw) }
            val dx = tx - st.x; val dz = tz - st.z
            val d = sqrt(dx * dx + dz * dz)
            if (d > 3f) { st.x = tx; st.z = tz } else if (d > 0.001f) {
                val step = min(d, dt * 4.2f)
                st.x += dx / d * step; st.z += dz / d * step
            }
            st.moving = if (d > 0.02f) min(1f, st.moving + dt * 8f) else max(0f, st.moving - dt * 5f)
            st.walk += dt * 11f * st.moving
            var dy = a.yaw - st.yaw
            while (dy > PI) dy -= (2 * PI).toFloat()
            while (dy < -PI) dy += (2 * PI).toFloat()
            st.yaw += dy * min(1f, dt * 12f)
            st.lastSeen = time
            if (a.id == s.playerId) { px = st.x; pz = st.z; pyaw = st.yaw }
        }
        val battle = s.battleEnemy >= 0
        val enemy = if (battle) states[s.battleEnemy] else null
        val enemySnap = if (battle) s.actors.firstOrNull { it.id == s.battleEnemy } else null

        // ---- camera
        val py = s.map.ground(px, pz)
        val tgtX: Float; val tgtZ: Float; val tgtY: Float
        val wantYaw: Float
        val dist: Float; val pitch: Float
        if (enemy != null) {
            tgtX = (px + enemy.x) / 2f; tgtZ = (pz + enemy.z) / 2f
            val big = if (enemySnap?.kind == ActorKind.BOSS) 1.7f else 1f
            tgtY = py + 1.1f * big
            val ang = atan2(enemy.z - pz, enemy.x - px)
            if (battleSideFor != s.battleEnemy) { battleSideFor = s.battleEnemy; battleSide = pickBattleSide(s.map, tgtX, tgtZ, ang, 4.8f * big * cos(0.34f)) }
            wantYaw = ang + (PI / 2).toFloat() * 0.55f * battleSide + sin(time * 0.15f) * 0.12f
            dist = 4.8f * big; pitch = 0.34f
        } else {
            tgtX = px; tgtZ = pz; tgtY = py + 0.9f
            wantYaw = (if (s.camYaw.isNaN()) pyaw else s.camYaw) - (PI / 2).toFloat()
            dist = camDist * zoom; pitch = 0.62f
            battleSideFor = -1
        }
        if (!camInit) { camX = tgtX; camZ = tgtZ; camYaw = wantYaw; camInit = true }
        val k = min(1f, dt * 6f)
        camX += (tgtX - camX) * k; camZ += (tgtZ - camZ) * k
        var dyaw = wantYaw - camYaw
        while (dyaw > PI) dyaw -= (2 * PI).toFloat()
        while (dyaw < -PI) dyaw += (2 * PI).toFloat()
        camYaw += dyaw * min(1f, dt * 4.5f)
        // camera sits behind the target: the facing direction is (cos(camYaw), sin(camYaw)) rotated so yaw 0 looks north
        val fwdX = cos(camYaw); val fwdZ = sin(camYaw)
        val ex = camX - fwdX * dist * cos(pitch)
        val ez = camZ - fwdZ * dist * cos(pitch)
        val ey = tgtY + dist * sin(pitch)
        val view = M4.lookAt(ex, ey, ez, camX, tgtY, camZ)
        val proj = M4.perspective(0.85f, aspect, 0.3f, 90f)
        f.viewProj = M4.mul(proj, view)
        f.camPos[0] = ex; f.camPos[1] = ey; f.camPos[2] = ez
        f.camRight[0] = view[0]; f.camRight[1] = view[4]; f.camRight[2] = view[8]
        f.camUp[0] = view[1]; f.camUp[1] = view[5]; f.camUp[2] = view[9]
        f.player[0] = px; f.player[1] = py; f.player[2] = pz
        f.focus2On = enemy != null
        if (enemy != null) { f.focus2[0] = enemy.x; f.focus2[1] = s.map.ground(enemy.x, enemy.z) + 1.0f; f.focus2[2] = enemy.z }

        // ---- light by time of day
        val ph = s.dayPhase
        val sunUp = sin((ph - 0.25f) * 2f * PI.toFloat())                 // 1 at noon, -1 at midnight
        val day = ((sunUp + 0.15f) / 0.6f).coerceIn(0f, 1f)
        val night = 1f - day
        val dusk = s.dusk
        if (outdoor) {
            val ang = ph * 2f * PI.toFloat()
            var mx = cos(ang) * 0.6f; var my = 0.75f; var mz = 0.35f
            val ml = sqrt(mx * mx + my * my + mz * mz); mx /= ml; my /= ml; mz /= ml
            f.moonDir[0] = mx; f.moonDir[1] = my; f.moonDir[2] = mz
            set3(f.moonCol, lerp3(floatArrayOf(0.13f, 0.17f, 0.3f), floatArrayOf(0.55f, 0.53f, 0.5f), day))
            add3(f.moonCol, 0.5f * dusk, 0.18f * dusk, 0.05f * dusk)
            set3(f.skyAmb, lerp3(floatArrayOf(0.03f, 0.04f, 0.08f), floatArrayOf(0.17f, 0.17f, 0.19f), day))
            add3(f.skyAmb, 0.08f * dusk, 0.025f * dusk, 0f)
            set3(f.groundAmb, lerp3(floatArrayOf(0.01f, 0.012f, 0.018f), floatArrayOf(0.06f, 0.055f, 0.05f), day))
            set3(f.fogCol, lerp3(floatArrayOf(0.02f, 0.028f, 0.05f), floatArrayOf(0.13f, 0.13f, 0.14f), day))
            add3(f.fogCol, 0.1f * dusk, 0.035f * dusk, 0.01f * dusk)
            f.fogDensity = 0.03f + 0.02f * night + s.ash * 0.02f
            f.shadowOn = true
            f.exposure = (2.2f + 2.0f * night) * brightness
        } else {
            f.moonDir[0] = 0.3f; f.moonDir[1] = 0.9f; f.moonDir[2] = 0.3f
            set3(f.moonCol, floatArrayOf(0f, 0f, 0f))
            set3(f.skyAmb, floatArrayOf(0.035f, 0.032f, 0.04f))
            set3(f.groundAmb, floatArrayOf(0.015f, 0.012f, 0.012f))
            set3(f.fogCol, floatArrayOf(0.005f, 0.004f, 0.006f))
            f.fogDensity = 0.07f
            f.shadowOn = false
            f.exposure = 4.8f * brightness
        }
        val pulse = 1f - 0.75f * s.toll
        for (i in 0 until 3) { f.skyAmb[i] *= pulse; f.moonCol[i] *= pulse }
        f.dread = s.dread
        f.bg[0] = f.fogCol[0] * 0.35f; f.bg[1] = f.fogCol[1] * 0.35f; f.bg[2] = f.fogCol[2] * 0.35f

        // shadow camera follows the target
        val lv = M4.lookAt(camX + f.moonDir[0] * 30f, tgtY + f.moonDir[1] * 30f, camZ + f.moonDir[2] * 30f, camX, tgtY, camZ)
        f.shadowMat = M4.mul(M4.ortho(-17f, 17f, -17f, 17f, 2f, 70f), lv)

        // ---- lights: player's lantern + nearest static + glowing actors
        f.lightCount = 0
        fun light(x: Float, y: Float, z: Float, r: Float, cr: Float, cg: Float, cb: Float, phase: Float) {
            if (f.lightCount >= 16) return
            val o = f.lightCount * 4
            f.lightPos[o] = x; f.lightPos[o + 1] = y; f.lightPos[o + 2] = z; f.lightPos[o + 3] = r
            f.lightCol[o] = cr; f.lightCol[o + 1] = cg; f.lightCol[o + 2] = cb; f.lightCol[o + 3] = phase
            f.lightCount++
        }
        val lc = cos(pyaw); val ls = sin(pyaw)
        val lanternX = px + (-0.3f * lc - (-0.35f) * ls) * 0.85f
        val lanternZ = pz + (-0.3f * ls + (-0.35f) * lc) * 0.85f
        light(lanternX, py + 1.1f, lanternZ, if (outdoor) 3.6f else 4.5f, 1.3f, 0.85f, 0.45f, 0.3f)
        for (a in s.actors) {
            if (a.kind == ActorKind.BOSS) states[a.id]?.let { light(it.x, s.map.ground(it.x, it.z) + 2.2f, it.z, 6f, 0.7f, 0.55f, 0.9f, 1.7f) }
        }
        mesh.nearestLights(camX, camZ, 16 - f.lightCount, nearLights)
        for ((i, l) in nearLights.withIndex()) light(l[0], l[1], l[2], l[3], l[4] * 1.5f, l[5] * 1.5f, l[6] * 1.5f, i * 0.37f)

        // ---- visible chunks
        f.visibleChunks.clear()
        for (c in mesh.chunks) {
            val ccx = (c.cx + 0.5f) * WorldMesh.CS; val ccz = (c.cz + 0.5f) * WorldMesh.CS
            if (abs(ccx - camX) < 34f && abs(ccz - camZ) < 34f) f.visibleChunks.add(c)
        }

        // ---- dynamic actors
        f.dynamic.clear()
        for (a in s.actors) {
            val st = states[a.id] ?: continue
            if (abs(st.x - camX) > 28f || abs(st.z - camZ) > 28f) continue
            val gy = s.map.ground(st.x, st.z)
            anim.t = time + a.id * 0.37f
            anim.walk = st.walk; anim.moving = st.moving
            anim.attack = pulse(time - st.attackAt, 0.5f)
            anim.hurt = pulse(time - st.hurtAt, 0.35f)
            anim.cast = pulse(time - st.castAt, 0.7f)
            anim.death = 0f
            anim.variant = a.model
            val deathT = time - st.deathAt
            val fade = if (deathT in 0f..3f) (1f - deathT / 1.4f).coerceIn(0f, 1f) else 1f
            if (fade <= 0.01f) continue
            val sink = -(1f - fade) * 0.8f
            val flash = anim.hurt * 1.5f
            parts.clear()
            // attackers lunge toward their target
            var lx = 0f; var lz = 0f
            if (anim.attack > 0f && battle) {
                val other = if (a.id == s.playerId) enemy else states[s.playerId]
                if (other != null) { val ddx = other.x - st.x; val ddz = other.z - st.z; val dd = sqrt(ddx * ddx + ddz * ddz).coerceAtLeast(0.01f); lx = ddx / dd * anim.attack * 0.6f; lz = ddz / dd * anim.attack * 0.6f }
            }
            val yaw = if (battle && (a.id == s.playerId || a.id == s.battleEnemy)) {
                val other = if (a.id == s.playerId) enemy else states[s.playerId]
                if (other != null) atan2(other.x - st.x, -(other.z - st.z)) else st.yaw
            } else st.yaw
            when (a.kind) {
                ActorKind.PLAYER -> { PlayerModel.build(parts, anim); f.dynamic.emit(parts, PlayerModel.materials, st.x + lx, gy + sink, st.z + lz, yaw, 0.85f, flash, fade) }
                ActorKind.NPC -> { NpcModel.build(parts, anim); f.dynamic.emit(parts, NpcModel.materials, st.x, gy, st.z, yaw, 0.85f) }
                ActorKind.MONSTER -> {
                    val m = Creatures.SPECIES[a.model.coerceIn(0, Creatures.SPECIES.size - 1)]
                    m.build(parts, anim)
                    val sc = (if (battle && a.id == s.battleEnemy) 0.95f else 0.72f) * a.scale * (if (a.elite) 1.25f else 1f)
                    f.dynamic.emit(parts, m.materials, st.x + lx, gy + sink, st.z + lz, yaw, sc, flash + (if (a.elite) 0.05f else 0f), fade)
                }
                ActorKind.BOSS -> {
                    val m = Creatures.BOSSES[a.model.coerceIn(0, Creatures.BOSSES.size - 1)]
                    m.build(parts, anim)
                    f.dynamic.emit(parts, m.materials, st.x + lx, gy + sink, st.z + lz, yaw, 1f * a.scale, flash, fade)
                }
                ActorKind.CHEST -> { FixtureModels.chest(parts, a.open); f.dynamic.emit(parts, FixtureModels.materials, st.x, gy, st.z, a.yaw, 1f) }
                ActorKind.STAIRS_DOWN -> { FixtureModels.stairsDown(parts); f.dynamic.emit(parts, FixtureModels.materials, st.x, gy, st.z, a.yaw, 1f) }
                ActorKind.STAIRS_UP -> { FixtureModels.stairsUp(parts); f.dynamic.emit(parts, FixtureModels.materials, st.x, gy, st.z, a.yaw, 1f) }
                ActorKind.DOOR -> { FixtureModels.door(parts, !a.open); if (!a.open) f.dynamic.emit(parts, FixtureModels.materials, st.x, gy, st.z, a.yaw, 1f) }
                ActorKind.SHRINE -> { FixtureModels.shrine(parts); f.dynamic.emit(parts, FixtureModels.materials, st.x, gy, st.z, a.yaw, 1f) }
                ActorKind.CAIRN -> { PropModels.build(parts, Props.CAIRN, a.id); f.dynamic.emit(parts, PropModels.materials, st.x, gy, st.z, a.yaw, 1f) }
            }
            if (deathT in 0f..1.4f && Noise.hash1((time * 30).toInt() + a.id) > 0.6f) burst(st.x, gy + 0.8f, st.z, 2, 0.6f, 0.55f, 0.5f)
        }
        // forget actors that left the snapshot
        val it = states.entries.iterator()
        while (it.hasNext()) if (time - it.next().value.lastSeen > 2f) it.remove()

        // ---- particles
        f.particleCount = 0
        fun particle(x: Float, y: Float, z: Float, size: Float, r: Float, g: Float, b: Float, a: Float) {
            if ((f.particleCount + 1) * 8 > f.particles.size) return
            val o = f.particleCount * 8
            f.particles[o] = x; f.particles[o + 1] = y; f.particles[o + 2] = z; f.particles[o + 3] = size
            f.particles[o + 4] = r; f.particles[o + 5] = g; f.particles[o + 6] = b; f.particles[o + 7] = a
            f.particleCount++
        }
        if (outdoor) {
            // fireflies drift over the grass at night
            val ff = (night * 90).toInt()
            for (i in 0 until ff) {
                val h1 = Noise.hash1(i * 31); val h2 = Noise.hash1(i * 57 + 3)
                val bx = kotlin.math.floor(camX / 24f) * 24f; val bz = kotlin.math.floor(camZ / 24f) * 24f
                var x = bx + (h1 * 48f - 12f) + sin(time * 0.3f + i) * 1.5f
                var z = bz + (h2 * 48f - 12f) + cos(time * 0.27f + i * 1.3f) * 1.5f
                if (x < camX - 24f) x += 48f; if (z < camZ - 24f) z += 48f
                val tx = x.toInt(); val tz = z.toInt()
                if (tx !in 0 until s.map.width || tz !in 0 until s.map.height) continue
                val fl = s.map.floor(tx, tz)
                if (fl != Floors.GRASS && fl != Floors.MARSH && fl != Floors.WATER) continue
                val blink = (sin(time * 2.2f + i * 1.7f) * 0.5f + 0.5f).let { it * it }
                particle(x, s.map.ground(x, z) + 0.4f + sin(time * 0.8f + i) * 0.3f, z, 0.07f, 0.35f, 0.85f, 1.1f, blink * 2.5f)
            }
            // ash
            val ashN = (s.ash * 220).toInt()
            for (i in 0 until ashN) {
                val h1 = Noise.hash1(i * 13 + 1); val h2 = Noise.hash1(i * 17 + 2); val h3 = Noise.hash1(i * 19 + 5)
                val x = camX + (h1 - 0.5f) * 30f + sin(time * 0.5f + i) * 0.6f
                val z = camZ + (h2 - 0.5f) * 30f
                val y = tgtY + 9f - ((time * (0.35f + h3 * 0.3f) + h3 * 10f) % 11f)
                particle(x, y, z, 0.04f, 0.5f, 0.48f, 0.45f, 0.9f)
            }
        }
        // embers rising from fires
        for ((i, l) in nearLights.withIndex()) {
            if (l[4] < 0.8f) continue
            for (j in 0 until 4) {
                val seed = i * 11 + j
                val life = ((time * 0.6f + Noise.hash1(seed)) % 1f)
                particle(l[0] + sin(time + seed) * 0.15f * life, l[1] + life * 1.6f, l[2] + cos(time * 1.3f + seed) * 0.15f * life, 0.035f, 1.6f, 0.6f, 0.2f, (1f - life) * 2f)
            }
        }
        // hit sparks
        val sit = sparks.iterator()
        while (sit.hasNext()) {
            val p = sit.next()
            p[6] -= dt
            if (p[6] <= 0f) { sit.remove(); continue }
            p[0] += p[3] * dt; p[1] += p[4] * dt; p[2] += p[5] * dt; p[4] -= 5f * dt
            particle(p[0], p[1], p[2], 0.05f, p[7] * 3f, p[8] * 3f, p[9] * 3f, p[6] * 2f)
        }

        // ---- overlay labels and floating numbers
        val cols = f.cols; val rows = f.rows
        if (f.overlay.size != cols * rows) f.overlay = IntArray(cols * rows)
        f.overlay.fill(0)
        fun write(text: String, wx: Float, wy: Float, wz: Float, color: Int, rowOff: Int = 0) {
            M4.project(f.viewProj, wx, wy, wz, tmp4)
            if (tmp4[3] <= 0.1f) return
            val nx = tmp4[0] / tmp4[3]; val ny = tmp4[1] / tmp4[3]
            if (nx < -1.1f || nx > 1.1f || ny < -1.1f || ny > 1.1f) return
            val c0 = ((nx * 0.5f + 0.5f) * cols - text.length / 2f).toInt()
            val r = ((1f - (ny * 0.5f + 0.5f)) * rows).toInt() + rowOff
            if (r !in 0 until rows) return
            for ((i, ch) in text.withIndex()) {
                val c = c0 + i
                if (c !in 0 until cols || ch == ' ') continue
                val g = (ch.code - 32).coerceIn(0, 94)
                f.overlay[r * cols + c] = (g shl 24) or (color and 0xFFFFFF)
            }
        }
        for (a in s.actors) {
            if (a.label.isEmpty() && a.marker == ' ') continue
            val st = states[a.id] ?: continue
            val dd = abs(st.x - px) + abs(st.z - pz)
            if (dd > 10f && a.kind != ActorKind.BOSS) continue
            val head = when (a.kind) { ActorKind.BOSS -> 3.9f; ActorKind.MONSTER -> 1.8f; else -> 1.95f }
            val gy = s.map.ground(st.x, st.z)
            if (a.label.isNotEmpty() && !battle) write(a.label, st.x, gy + head, st.z, a.labelColor)
            if (a.marker != ' ') write(a.marker.toString(), st.x, gy + head, st.z, 0xE8C46A, -1)
        }
        val fit = floating.iterator()
        while (fit.hasNext()) {
            val fl = fit.next()
            fl.age += dt
            if (fl.age > fl.life) { fit.remove(); continue }
            val st = states[fl.actor] ?: continue
            val head = if (fl.actor == s.battleEnemy && enemySnap?.kind == ActorKind.BOSS) 3.2f else 1.7f
            write(fl.text, st.x, s.map.ground(st.x, st.z) + head + fl.age * 0.9f, st.z, fl.color)
        }
    }

    private fun burst(x: Float, y: Float, z: Float, n: Int, r: Float, g: Float, b: Float) {
        for (i in 0 until n) {
            val a = Noise.hash1((time * 1000).toInt() + i * 7) * 6.283f
            val up = Noise.hash1((time * 1000).toInt() + i * 13)
            val sp = 1.5f + up * 2.5f
            sparks.add(floatArrayOf(x, y, z, cos(a) * sp, 1f + up * 3f, sin(a) * sp, 0.5f + up * 0.6f, r, g, b))
        }
        while (sparks.size > 400) sparks.removeAt(0)
    }

    private fun pulse(dt: Float, len: Float): Float = if (dt < 0f || dt > len) 0f else sin(dt / len * PI.toFloat())
    private fun lerp3(a: FloatArray, b: FloatArray, t: Float) = floatArrayOf(a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t, a[2] + (b[2] - a[2]) * t)
    private fun set3(d: FloatArray, s: FloatArray) { d[0] = s[0]; d[1] = s[1]; d[2] = s[2] }
    private fun add3(d: FloatArray, a: Float, b: Float, c: Float) { d[0] += a; d[1] += b; d[2] += c }

    @Suppress("unused") private fun e(x: Float) = exp(x)
}
