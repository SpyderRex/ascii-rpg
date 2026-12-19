package com.spyderrex.vespertine.engine

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** Animation inputs for a creature. All 0..1 except t (seconds). */
class AnimState {
    var t = 0f
    var attack = 0f     // lunge forward
    var hurt = 0f       // recoil + flash
    var death = 0f      // dissolve
    var cast = 0f       // spell glow
}

/**
 * A list of SDF primitives rebuilt every frame by a creature model.
 * Stored in flat arrays for speed.
 */
class Parts {
    companion object {
        const val SPHERE = 0; const val ELLIPSOID = 1; const val CAPSULE = 2; const val BOX = 3; const val TORUS = 4
        const val STRIDE = 10
        const val MAX = 220
    }

    var n = 0
    val type = IntArray(MAX)
    val mat = IntArray(MAX)
    val blend = FloatArray(MAX)
    val p = FloatArray(MAX * STRIDE)
    val bc = FloatArray(MAX * 3)       // bounding sphere centre
    val br = FloatArray(MAX)           // bounding sphere radius

    fun clear() { n = 0 }

    private fun add(t: Int, m: Int, k: Float): Int {
        if (n >= MAX) return -1
        type[n] = t; mat[n] = m; blend[n] = k
        return n++
    }

    private fun bound(i: Int, x: Float, y: Float, z: Float, r: Float) {
        bc[i * 3] = x; bc[i * 3 + 1] = y; bc[i * 3 + 2] = z; br[i] = r
    }

    fun sphere(x: Float, y: Float, z: Float, r: Float, m: Int, k: Float = 0.12f) {
        val i = add(SPHERE, m, k); if (i < 0) return
        val o = i * STRIDE
        p[o] = x; p[o + 1] = y; p[o + 2] = z; p[o + 3] = r
        bound(i, x, y, z, r)
    }

    fun ellipsoid(x: Float, y: Float, z: Float, rx: Float, ry: Float, rz: Float, m: Int, k: Float = 0.12f) {
        val i = add(ELLIPSOID, m, k); if (i < 0) return
        val o = i * STRIDE
        p[o] = x; p[o + 1] = y; p[o + 2] = z; p[o + 3] = rx; p[o + 4] = ry; p[o + 5] = rz
        bound(i, x, y, z, max(rx, max(ry, rz)))
    }

    /** Tapered capsule from a (radius ra) to b (radius rb). */
    fun capsule(ax: Float, ay: Float, az: Float, bx: Float, by: Float, bz: Float, ra: Float, rb: Float, m: Int, k: Float = 0.1f) {
        val i = add(CAPSULE, m, k); if (i < 0) return
        val o = i * STRIDE
        p[o] = ax; p[o + 1] = ay; p[o + 2] = az; p[o + 3] = bx; p[o + 4] = by; p[o + 5] = bz; p[o + 6] = ra; p[o + 7] = rb
        val dx = bx - ax; val dy = by - ay; val dz = bz - az
        bound(i, (ax + bx) / 2, (ay + by) / 2, (az + bz) / 2, sqrt(dx * dx + dy * dy + dz * dz) / 2 + max(ra, rb))
    }

    fun box(x: Float, y: Float, z: Float, hx: Float, hy: Float, hz: Float, round: Float, m: Int, k: Float = 0.08f) {
        val i = add(BOX, m, k); if (i < 0) return
        val o = i * STRIDE
        p[o] = x; p[o + 1] = y; p[o + 2] = z; p[o + 3] = hx; p[o + 4] = hy; p[o + 5] = hz; p[o + 6] = round
        bound(i, x, y, z, sqrt(hx * hx + hy * hy + hz * hz) + round)
    }

    /** Torus lying in the XZ plane (axis Y). */
    fun torus(x: Float, y: Float, z: Float, big: Float, small: Float, m: Int, k: Float = 0.05f) {
        val i = add(TORUS, m, k); if (i < 0) return
        val o = i * STRIDE
        p[o] = x; p[o + 1] = y; p[o + 2] = z; p[o + 3] = big; p[o + 4] = small
        bound(i, x, y, z, big + small)
    }

    /**
     * A swaying strand (hair, tendril, tail) of [segs] capsules hanging from
     * (x,y,z) roughly along (dx,dy,dz), with wave motion.
     */
    fun strand(
        x: Float, y: Float, z: Float, dx: Float, dy: Float, dz: Float, len: Float, segs: Int,
        r0: Float, r1: Float, t: Float, phase: Float, sway: Float, m: Int, k: Float = 0.03f,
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
            val ra = r0 + (r1 - r0) * (s.toFloat() / segs)
            val rb = r0 + (r1 - r0) * f
            capsule(px, py, pz, nx, ny, nz, ra, rb, m, k)
            px = nx; py = ny; pz = nz
        }
    }
}

/** A colour palette per material slot. emissive > 0 makes a slot glow. */
class Material(val r: Float, val g: Float, val b: Float, val emissive: Float = 0f, val rough: Float = 1f)

interface CreatureModel {
    val materials: Array<Material>
    /** Approximate height (world units) used to frame the camera. */
    val height: Float
    fun build(parts: Parts, a: AnimState)
}

class BattleBackdrop(
    var floorR: Float = 0.1f, var floorG: Float = 0.095f, var floorB: Float = 0.09f,
    var skyR: Float = 0.01f, var skyG: Float = 0.01f, var skyB: Float = 0.02f,
    var fogR: Float = 0.04f, var fogG: Float = 0.035f, var fogB: Float = 0.04f,
    var floorStyle: Int = Floors.ASH,
)

class SdfRenderer {
    private val parts = Parts()
    private var cand = IntArray(Parts.MAX)
    private var candN = 0
    private val tmp = FloatArray(2)
    var pixelAspect = 0.9f

    private fun smin(a: Float, b: Float, k: Float): Float {
        if (k <= 0f) return min(a, b)
        val h = max(k - abs(a - b), 0f) / k
        return min(a, b) - h * h * k * 0.25f
    }

    private fun prim(i: Int, x: Float, y: Float, z: Float): Float {
        val o = i * Parts.STRIDE
        val p = parts.p
        return when (parts.type[i]) {
            Parts.SPHERE -> {
                val dx = x - p[o]; val dy = y - p[o + 1]; val dz = z - p[o + 2]
                sqrt(dx * dx + dy * dy + dz * dz) - p[o + 3]
            }
            Parts.ELLIPSOID -> {
                val dx = (x - p[o]); val dy = (y - p[o + 1]); val dz = (z - p[o + 2])
                val rx = p[o + 3]; val ry = p[o + 4]; val rz = p[o + 5]
                val k0 = sqrt((dx / rx) * (dx / rx) + (dy / ry) * (dy / ry) + (dz / rz) * (dz / rz))
                val k1 = sqrt((dx / (rx * rx)) * (dx / (rx * rx)) + (dy / (ry * ry)) * (dy / (ry * ry)) + (dz / (rz * rz)) * (dz / (rz * rz)))
                if (k1 < 1e-6f) -min(rx, min(ry, rz)) else k0 * (k0 - 1f) / k1
            }
            Parts.CAPSULE -> {
                val pax = x - p[o]; val pay = y - p[o + 1]; val paz = z - p[o + 2]
                val bax = p[o + 3] - p[o]; val bay = p[o + 4] - p[o + 1]; val baz = p[o + 5] - p[o + 2]
                val dd = bax * bax + bay * bay + baz * baz
                val h = if (dd < 1e-8f) 0f else ((pax * bax + pay * bay + paz * baz) / dd).coerceIn(0f, 1f)
                val ex = pax - bax * h; val ey = pay - bay * h; val ez = paz - baz * h
                sqrt(ex * ex + ey * ey + ez * ez) - (p[o + 6] + (p[o + 7] - p[o + 6]) * h)
            }
            Parts.BOX -> {
                val qx = abs(x - p[o]) - p[o + 3]; val qy = abs(y - p[o + 1]) - p[o + 4]; val qz = abs(z - p[o + 2]) - p[o + 5]
                val mx = max(qx, 0f); val my = max(qy, 0f); val mz = max(qz, 0f)
                sqrt(mx * mx + my * my + mz * mz) + min(max(qx, max(qy, qz)), 0f) - p[o + 6]
            }
            Parts.TORUS -> {
                val dx = x - p[o]; val dy = y - p[o + 1]; val dz = z - p[o + 2]
                val q = sqrt(dx * dx + dz * dz) - p[o + 3]
                sqrt(q * q + dy * dy) - p[o + 4]
            }
            else -> 1e9f
        }
    }

    /** Scene distance; tmp[0]=distance tmp[1]=material. Uses the candidate list. */
    private fun map(x: Float, y: Float, z: Float) {
        var d = 1e9f
        var m = 0
        var bestRaw = 1e9f
        for (ci in 0 until candN) {
            val i = cand[ci]
            // bounding sphere culling
            val bx = x - parts.bc[i * 3]; val by = y - parts.bc[i * 3 + 1]; val bz = z - parts.bc[i * 3 + 2]
            val bd = sqrt(bx * bx + by * by + bz * bz) - parts.br[i]
            if (bd > d + parts.blend[i]) continue
            val di = prim(i, x, y, z)
            if (di < bestRaw) { bestRaw = di; m = parts.mat[i] }
            d = smin(d, di, parts.blend[i])
        }
        tmp[0] = d; tmp[1] = m.toFloat()
    }

    fun render(model: CreatureModel, a: AnimState, bg: BattleBackdrop, out: SubBuffer, shakeX: Float = 0f) {
        parts.clear()
        model.build(parts, a)
        val w = out.w
        val h = out.h
        val t = a.t

        // overall bound
        var cx = 0f; var cy = 0f; var cz = 0f
        for (i in 0 until parts.n) { cx += parts.bc[i * 3]; cy += parts.bc[i * 3 + 1]; cz += parts.bc[i * 3 + 2] }
        if (parts.n > 0) { cx /= parts.n; cy /= parts.n; cz /= parts.n }
        var rad = 0f
        for (i in 0 until parts.n) {
            val dx = parts.bc[i * 3] - cx; val dy = parts.bc[i * 3 + 1] - cy; val dz = parts.bc[i * 3 + 2] - cz
            rad = max(rad, sqrt(dx * dx + dy * dy + dz * dz) + parts.br[i])
        }
        rad += 0.05f

        // camera framing: look slightly up at the creature
        val ht = model.height
        val camZ = -(ht * 1.25f + 1.4f)
        val camY = ht * 0.42f
        val tgtY = ht * 0.52f
        val camX = shakeX
        var fx = 0f - camX; var fy = tgtY - camY; var fz = 0f - camZ
        val fl = sqrt(fx * fx + fy * fy + fz * fz); fx /= fl; fy /= fl; fz /= fl
        // right = up x forward with up=(0,1,0)
        var rx = fz; var rz = -fx
        val rl = sqrt(rx * rx + rz * rz); rx /= rl; rz /= rl
        // up = forward x right
        val ux = fy * rz
        val uy = fz * rx - fx * rz
        val uz = -fy * rx
        val aspect = w.toFloat() / h * pixelAspect
        val zoom = 2.3f

        // light
        val lx = -0.55f; val ly = 0.75f; val lz = -0.36f

        for (py in 0 until h) {
            val sv = 1f - 2f * py / h
            for (px in 0 until w) {
                val su = (2f * px / w - 1f) * aspect
                var dx = fx * zoom + rx * su + ux * sv
                var dy = fy * zoom + uy * sv
                var dz = fz * zoom + rz * su + uz * sv
                val dl = sqrt(dx * dx + dy * dy + dz * dz); dx /= dl; dy /= dl; dz /= dl

                // background: ground plane or sky
                var r: Float; var g: Float; var b: Float
                val tGround = if (dy < -0.0005f) -camY / dy else -1f
                if (tGround > 0f) {
                    val gx = camX + dx * tGround; val gz = camZ + dz * tGround
                    val n = Noise.value(gx * 3f, gz * 3f, bg.floorStyle)
                    val k = 0.55f + n * 0.5f
                    r = bg.floorR * k; g = bg.floorG * k; b = bg.floorB * k
                    // blob shadow under the creature
                    val sd = sqrt((gx - cx) * (gx - cx) + (gz - cz) * (gz - cz))
                    val sh = (sd / (rad * 0.8f)).coerceIn(0f, 1f)
                    val shade = 0.35f + 0.65f * sh
                    r *= shade; g *= shade; b *= shade
                    // lantern pool of light near the camera
                    val ll = exp(-((gx - cx) * (gx - cx) + (gz - cz) * (gz - cz)) * 0.3f) * 0.18f
                    r += ll * 0.9f; g += ll * 0.55f; b += ll * 0.25f
                    val f = exp(-tGround * 0.06f)
                    r = r * f + bg.fogR * (1 - f); g = g * f + bg.fogG * (1 - f); b = b * f + bg.fogB * (1 - f)
                } else {
                    val up = dy.coerceIn(0f, 1f)
                    r = bg.skyR + bg.fogR * (1 - up); g = bg.skyG + bg.fogG * (1 - up); b = bg.skyB + bg.fogB * (1 - up)
                    val cl = (Noise.fbm(dx * 4f + t * 0.03f, dy * 6f, 3, 2) - 0.5f).coerceAtLeast(0f)
                    r += cl * 0.05f; g += cl * 0.045f; b += cl * 0.05f
                }

                // creature: ray-sphere bound then march
                val ox = camX - cx; val oy = camY - cy; val oz = camZ - cz
                val bq = ox * dx + oy * dy + oz * dz
                val cq = ox * ox + oy * oy + oz * oz - rad * rad
                val disc = bq * bq - cq
                if (disc > 0f) {
                    val sq = sqrt(disc)
                    var tt = max(0f, -bq - sq)
                    val tEnd = -bq + sq
                    // candidate parts whose bounds the ray passes near
                    candN = 0
                    for (i in 0 until parts.n) {
                        val qx = camX - parts.bc[i * 3]; val qy = camY - parts.bc[i * 3 + 1]; val qz = camZ - parts.bc[i * 3 + 2]
                        val bb = qx * dx + qy * dy + qz * dz
                        val rr = parts.br[i] + parts.blend[i] + 0.02f
                        val cc = qx * qx + qy * qy + qz * qz - rr * rr
                        if (bb * bb - cc > 0f) cand[candN++] = i
                    }
                    if (candN > 0) {
                        var hit = false
                        var steps = 0
                        while (steps++ < 64 && tt < tEnd) {
                            val x = camX + dx * tt; val y = camY + dy * tt; val z = camZ + dz * tt
                            map(x, y, z)
                            val d = tmp[0]
                            if (d < 0.0025f * tt) {
                                // dissolve on death
                                if (a.death > 0f && Noise.value(x * 9f, y * 9f + z * 5f, 4) < a.death * 1.1f) { tt += 0.05f; continue }
                                hit = true; break
                            }
                            tt += max(d * 0.9f, 0.002f)
                        }
                        if (hit) {
                            val x = camX + dx * tt; val y = camY + dy * tt; val z = camZ + dz * tt
                            val mat = model.materials[tmp[1].toInt().coerceIn(0, model.materials.size - 1)]
                            // tetrahedral normal
                            val e = 0.003f
                            map(x + e, y - e, z - e); val d1 = tmp[0]
                            map(x - e, y - e, z + e); val d2 = tmp[0]
                            map(x - e, y + e, z - e); val d3 = tmp[0]
                            map(x + e, y + e, z + e); val d4 = tmp[0]
                            var nx = d1 - d2 - d3 + d4
                            var ny = -d1 - d2 + d3 + d4
                            var nz = -d1 + d2 - d3 + d4
                            val nl = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-6f); nx /= nl; ny /= nl; nz /= nl
                            val diff = ((nx * lx + ny * ly + nz * lz) * 0.8f + 0.2f).coerceAtLeast(0f)
                            val fill = ((-nx * dx - ny * dy - nz * dz)).coerceAtLeast(0f)
                            val rim = (1f - fill).let { it * it * it }
                            // ambient occlusion: one probe along the normal
                            map(x + nx * 0.08f, y + ny * 0.08f, z + nz * 0.08f)
                            val ao = (tmp[0] / 0.08f).coerceIn(0.25f, 1f)
                            val lit = (0.16f + diff * 0.85f + fill * 0.25f) * ao
                            val hurtFlash = a.hurt * 1.2f
                            val castGlow = a.cast * 0.5f
                            r = mat.r * lit + rim * 0.35f + mat.emissive * mat.r + hurtFlash + castGlow * 0.6f
                            g = mat.g * lit + rim * 0.33f + mat.emissive * mat.g + hurtFlash + castGlow * 0.3f
                            b = mat.b * lit + rim * 0.45f + mat.emissive * mat.b + hurtFlash + castGlow
                            val f = exp(-tt * 0.04f)
                            r = r * f + bg.fogR * (1 - f); g = g * f + bg.fogG * (1 - f); b = b * f + bg.fogB * (1 - f)
                        }
                    }
                }
                out.set(px, py, r, g, b)
            }
        }
        // drifting ash in battle
        for (i in 0 until w * h / 160) {
            val sx = (Noise.hash1(i * 13) * w + sin(t * 0.6f + i) * 4f).toInt()
            val sy = ((Noise.hash1(i * 17) + t * (0.04f + Noise.hash1(i) * 0.05f)) % 1f * h).toInt()
            out.add(((sx % w) + w) % w, sy, 0.22f, 0.21f, 0.2f)
        }
    }
}
