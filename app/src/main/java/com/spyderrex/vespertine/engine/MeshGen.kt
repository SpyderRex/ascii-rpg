package com.spyderrex.vespertine.engine

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Unit meshes for instancing. Vertex: pos(3) normal(3) aux(2). Triangles, no indices. */
object MeshGen {
    const val FLOATS = 8

    private class B { val l = ArrayList<Float>(); fun v(px: Float, py: Float, pz: Float, nx: Float, ny: Float, nz: Float, a: Float = 0f, b: Float = 0f) { l.add(px); l.add(py); l.add(pz); l.add(nx); l.add(ny); l.add(nz); l.add(a); l.add(b) } }

    fun sphere(seg: Int = 14, rings: Int = 10): FloatArray {
        val b = B()
        fun p(i: Int, j: Int): FloatArray {
            val th = j.toFloat() / rings * PI.toFloat()
            val ph = i.toFloat() / seg * 2f * PI.toFloat()
            return floatArrayOf(sin(th) * cos(ph), cos(th), sin(th) * sin(ph))
        }
        for (j in 0 until rings) for (i in 0 until seg) {
            val a = p(i, j); val c = p(i + 1, j); val d = p(i, j + 1); val e = p(i + 1, j + 1)
            for (q in listOf(a, d, c, c, d, e)) b.v(q[0], q[1], q[2], q[0], q[1], q[2])
        }
        return b.l.toFloatArray()
    }

    /** Tapered capsule: side rings + hemispherical caps. aux.x = t along axis. */
    fun capsule(seg: Int = 10, sideRings: Int = 3, capRings: Int = 3): FloatArray {
        val b = B()
        fun ang(i: Int) = i.toFloat() / seg * 2f * PI.toFloat()
        for (r in 0 until sideRings) {
            val t0 = r.toFloat() / sideRings; val t1 = (r + 1f) / sideRings
            for (i in 0 until seg) {
                val a0 = ang(i); val a1 = ang(i + 1)
                val q = listOf(
                    floatArrayOf(cos(a0), sin(a0), t0), floatArrayOf(cos(a0), sin(a0), t1), floatArrayOf(cos(a1), sin(a1), t0),
                    floatArrayOf(cos(a1), sin(a1), t0), floatArrayOf(cos(a0), sin(a0), t1), floatArrayOf(cos(a1), sin(a1), t1),
                )
                for (v in q) b.v(v[0], v[1], 0f, v[0], v[1], 0f, v[2], 0f)
            }
        }
        // caps: bottom (t=0, z<=0) and top (t=1, z>=0)
        for ((t, sign) in listOf(0f to -1f, 1f to 1f)) {
            for (r in 0 until capRings) {
                val p0 = r.toFloat() / capRings * (PI / 2).toFloat()
                val p1 = (r + 1f) / capRings * (PI / 2).toFloat()
                for (i in 0 until seg) {
                    val a0 = ang(i); val a1 = ang(i + 1)
                    fun pt(a: Float, p: Float) = floatArrayOf(cos(a) * cos(p), sin(a) * cos(p), sign * sin(p))
                    val q = listOf(pt(a0, p0), pt(a1, p0), pt(a0, p1), pt(a1, p0), pt(a1, p1), pt(a0, p1))
                    for (v in q) b.v(v[0], v[1], v[2], v[0], v[1], v[2], t, sign)
                }
            }
        }
        return b.l.toFloatArray()
    }

    fun box(): FloatArray {
        val b = B()
        val faces = listOf(
            floatArrayOf(1f, 0f, 0f), floatArrayOf(-1f, 0f, 0f), floatArrayOf(0f, 1f, 0f),
            floatArrayOf(0f, -1f, 0f), floatArrayOf(0f, 0f, 1f), floatArrayOf(0f, 0f, -1f),
        )
        for (n in faces) {
            // two tangent axes
            val u = if (n[0] != 0f) floatArrayOf(0f, 1f, 0f) else floatArrayOf(1f, 0f, 0f)
            val v = floatArrayOf(n[1] * u[2] - n[2] * u[1], n[2] * u[0] - n[0] * u[2], n[0] * u[1] - n[1] * u[0])
            fun c(a: Float, bb: Float) = floatArrayOf(n[0] + u[0] * a + v[0] * bb, n[1] + u[1] * a + v[1] * bb, n[2] + u[2] * a + v[2] * bb)
            val q = listOf(c(-1f, -1f), c(1f, -1f), c(-1f, 1f), c(1f, -1f), c(1f, 1f), c(-1f, 1f))
            for (p in q) b.v(p[0], p[1], p[2], n[0], n[1], n[2])
        }
        return b.l.toFloatArray()
    }

    fun torus(seg: Int = 20, sides: Int = 8): FloatArray {
        val b = B()
        for (i in 0 until seg) for (j in 0 until sides) {
            fun a(ii: Int) = ii.toFloat() / seg * 2f * PI.toFloat()
            fun p(jj: Int) = jj.toFloat() / sides * 2f * PI.toFloat()
            val q = listOf(a(i) to p(j), a(i + 1) to p(j), a(i) to p(j + 1), a(i + 1) to p(j), a(i + 1) to p(j + 1), a(i) to p(j + 1))
            for ((th, ph) in q) b.v(0f, 0f, 0f, 0f, 1f, 0f, th, ph)
        }
        return b.l.toFloatArray()
    }

    /** Grass blade: vec2 (across, along), 3 segments tapering to a point. */
    fun blade(): FloatArray {
        val l = ArrayList<Float>()
        val ys = floatArrayOf(0f, 0.35f, 0.7f, 1f)
        for (s in 0 until 3) {
            val y0 = ys[s]; val y1 = ys[s + 1]
            if (s < 2) {
                l.addAll(listOf(-0.5f, y0, 0.5f, y0, -0.5f, y1, 0.5f, y0, 0.5f, y1, -0.5f, y1))
            } else {
                l.addAll(listOf(-0.5f, y0, 0.5f, y0, 0f, y1))
            }
        }
        return l.toFloatArray()
    }

    fun quad(): FloatArray = floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, -1f, 1f, 1f, -1f, 1f)
}
