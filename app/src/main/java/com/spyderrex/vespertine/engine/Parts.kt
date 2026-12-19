package com.spyderrex.vespertine.engine

import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/** Animation inputs for a model. All 0..1 except t (seconds) and walk (phase). */
class AnimState {
    var t = 0f
    var attack = 0f
    var hurt = 0f
    var death = 0f
    var cast = 0f
    var walk = 0f        // walk cycle phase (radians)
    var moving = 0f      // 0 idle .. 1 walking
    var variant = 0      // colour/shape variant for NPCs
}

class Material(val r: Float, val g: Float, val b: Float, val emissive: Float = 0f, val tex: Int = 0)

/** Procedural surface patterns, interpreted by the fragment shader. */
object Tex {
    const val PLAIN = 0; const val BRICK = 1; const val WOOD = 2; const val BARK = 3; const val LEAVES = 4
    const val BONE = 5; const val WAX = 6; const val SALT = 7; const val TOWER = 8; const val CLOTH = 9
    const val METAL = 10; const val FLESH = 11; const val ROOF = 12; const val ROCK = 13; const val GLASS = 14
}

interface CreatureModel {
    val materials: Array<Material>
    val height: Float
    fun build(parts: Parts, a: AnimState)
}

/**
 * A list of primitives (built every frame for animated models, once for
 * static props). Each becomes one GPU instance.
 */
class Parts(val max: Int = 600) {
    companion object {
        const val SPHERE = 0; const val ELLIPSOID = 1; const val CAPSULE = 2; const val BOX = 3; const val TORUS = 4
        const val STRIDE = 12
    }

    var n = 0
    val type = IntArray(max)
    val mat = IntArray(max)
    val p = FloatArray(max * STRIDE)

    fun clear() { n = 0 }

    private fun add(t: Int, m: Int): Int {
        if (n >= max) return -1
        type[n] = t; mat[n] = m
        return n++
    }

    fun sphere(x: Float, y: Float, z: Float, r: Float, m: Int, @Suppress("UNUSED_PARAMETER") k: Float = 0f) =
        ellipsoid(x, y, z, r, r, r, m)

    fun ellipsoid(x: Float, y: Float, z: Float, rx: Float, ry: Float, rz: Float, m: Int, @Suppress("UNUSED_PARAMETER") k: Float = 0f, yaw: Float = 0f, pitch: Float = 0f) {
        val i = add(ELLIPSOID, m); if (i < 0) return
        val o = i * STRIDE
        p[o] = x; p[o + 1] = y; p[o + 2] = z; p[o + 3] = rx; p[o + 4] = ry; p[o + 5] = rz; p[o + 6] = yaw; p[o + 7] = pitch
    }

    fun capsule(ax: Float, ay: Float, az: Float, bx: Float, by: Float, bz: Float, ra: Float, rb: Float, m: Int, @Suppress("UNUSED_PARAMETER") k: Float = 0f) {
        val i = add(CAPSULE, m); if (i < 0) return
        val o = i * STRIDE
        p[o] = ax; p[o + 1] = ay; p[o + 2] = az; p[o + 3] = bx; p[o + 4] = by; p[o + 5] = bz; p[o + 6] = ra; p[o + 7] = rb
    }

    fun box(x: Float, y: Float, z: Float, hx: Float, hy: Float, hz: Float, @Suppress("UNUSED_PARAMETER") round: Float, m: Int, @Suppress("UNUSED_PARAMETER") k: Float = 0f, yaw: Float = 0f, pitch: Float = 0f) {
        val i = add(BOX, m); if (i < 0) return
        val o = i * STRIDE
        p[o] = x; p[o + 1] = y; p[o + 2] = z; p[o + 3] = hx; p[o + 4] = hy; p[o + 5] = hz; p[o + 6] = yaw; p[o + 7] = pitch
    }

    fun torus(x: Float, y: Float, z: Float, big: Float, small: Float, m: Int, @Suppress("UNUSED_PARAMETER") k: Float = 0f) {
        val i = add(TORUS, m); if (i < 0) return
        val o = i * STRIDE
        p[o] = x; p[o + 1] = y; p[o + 2] = z; p[o + 3] = big; p[o + 4] = small
    }

    fun strand(
        x: Float, y: Float, z: Float, dx: Float, dy: Float, dz: Float, len: Float, segs: Int,
        r0: Float, r1: Float, t: Float, phase: Float, sway: Float, m: Int, @Suppress("UNUSED_PARAMETER") k: Float = 0f,
    ) {
        var px = x; var py = y; var pz = z
        val sl = len / segs
        for (s in 0 until segs) {
            val f = (s + 1f) / segs
            val wave = sin(t * 1.7f + phase + f * 3.2f) * sway * f
            val wave2 = cos(t * 1.3f + phase * 1.7f + f * 2.5f) * sway * 0.6f * f
            val nx = px + dx * sl + wave
            val ny = py + dy * sl
            val nz = pz + dz * sl + wave2
            capsule(px, py, pz, nx, ny, nz, r0 + (r1 - r0) * (s.toFloat() / segs), r0 + (r1 - r0) * f, m)
            px = nx; py = ny; pz = nz
        }
    }
}

/**
 * GPU instance buffers, one per primitive mesh. Layout per instance (16 floats):
 *   p0 (4) p1 (4) colour rgb + emissive (4) ext: pitch, wind, tex, baseY (4)
 * ELLIPSOID p0=centre,0  p1=radii,yaw
 * CAPSULE   p0=a,ra      p1=b,rb
 * BOX       p0=centre,0  p1=half extents,yaw
 * TORUS     p0=centre,0  p1=R,r,0,0
 */
class InstanceSink(initial: Int = 1024) {
    companion object {
        const val FLOATS = 16
        const val TYPES = 4      // 0 ellipsoid, 1 capsule, 2 box, 3 torus
    }

    val data = Array(TYPES) { FloatArray(initial * FLOATS) }
    val count = IntArray(TYPES)

    fun clear() { count.fill(0) }

    private fun slot(t: Int): Int {
        val need = (count[t] + 1) * FLOATS
        if (need > data[t].size) data[t] = data[t].copyOf(max(need, data[t].size * 2))
        return count[t]++ * FLOATS
    }

    fun put(t: Int, a0: Float, a1: Float, a2: Float, a3: Float, b0: Float, b1: Float, b2: Float, b3: Float,
            r: Float, g: Float, b: Float, e: Float, pitch: Float, wind: Float, tex: Int, baseY: Float) {
        val o = slot(t)
        val d = data[t]
        d[o] = a0; d[o + 1] = a1; d[o + 2] = a2; d[o + 3] = a3
        d[o + 4] = b0; d[o + 5] = b1; d[o + 6] = b2; d[o + 7] = b3
        d[o + 8] = r; d[o + 9] = g; d[o + 10] = b; d[o + 11] = e
        d[o + 12] = pitch; d[o + 13] = wind; d[o + 14] = tex.toFloat(); d[o + 15] = baseY
    }

    /**
     * Places [parts] in the world: rotate by [yaw] about Y, scale, translate.
     * [flash] brightens everything (hit flash); [fade] < 1 darkens (death).
     */
    fun emit(parts: Parts, mats: Array<Material>, wx: Float, wy: Float, wz: Float, yaw: Float, scale: Float,
             flash: Float = 0f, fade: Float = 1f, wind: Float = 0f) {
        val c = cos(yaw); val s = sin(yaw)
        fun rx(x: Float, z: Float) = wx + (x * c - z * s) * scale
        fun rz(x: Float, z: Float) = wz + (x * s + z * c) * scale
        for (i in 0 until parts.n) {
            val o = i * Parts.STRIDE
            val p = parts.p
            val m = mats[parts.mat[i].coerceIn(0, mats.size - 1)]
            val r = (m.r * fade + flash).coerceAtMost(4f)
            val g = (m.g * fade + flash).coerceAtMost(4f)
            val b = (m.b * fade + flash).coerceAtMost(4f)
            val e = m.emissive * fade
            when (parts.type[i]) {
                Parts.SPHERE, Parts.ELLIPSOID -> put(0, rx(p[o], p[o + 2]), wy + p[o + 1] * scale, rz(p[o], p[o + 2]), 0f,
                    p[o + 3] * scale, p[o + 4] * scale, p[o + 5] * scale, p[o + 6] + yaw, r, g, b, e, p[o + 7], wind, m.tex, wy)
                Parts.CAPSULE -> put(1, rx(p[o], p[o + 2]), wy + p[o + 1] * scale, rz(p[o], p[o + 2]), p[o + 6] * scale,
                    rx(p[o + 3], p[o + 5]), wy + p[o + 4] * scale, rz(p[o + 3], p[o + 5]), p[o + 7] * scale, r, g, b, e, 0f, wind, m.tex, wy)
                Parts.BOX -> put(2, rx(p[o], p[o + 2]), wy + p[o + 1] * scale, rz(p[o], p[o + 2]), 0f,
                    p[o + 3] * scale, p[o + 4] * scale, p[o + 5] * scale, p[o + 6] + yaw, r, g, b, e, p[o + 7], wind, m.tex, wy)
                Parts.TORUS -> put(3, rx(p[o], p[o + 2]), wy + p[o + 1] * scale, rz(p[o], p[o + 2]), 0f,
                    p[o + 3] * scale, p[o + 4] * scale, 0f, 0f, r, g, b, e, 0f, wind, m.tex, wy)
            }
        }
    }
}

fun len3(x: Float, y: Float, z: Float) = sqrt(x * x + y * y + z * z)
