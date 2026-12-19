package com.spyderrex.vespertine.engine

import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

// ===================================================================== noise
object Noise {
    fun hash(x: Int, y: Int, s: Int = 0): Float {
        var h = x * 374761393 + y * 668265263 + s * 1442695041
        h = (h xor (h ushr 13)) * 1274126177
        h = h xor (h ushr 16)
        return (h and 0x7fffffff) / 2147483647f
    }

    fun hash1(n: Int): Float = hash(n, n * 31 + 7, 3)

    private fun fade(t: Float) = t * t * (3 - 2 * t)

    fun value(x: Float, y: Float, s: Int = 0): Float {
        val xi = floor(x).toInt()
        val yi = floor(y).toInt()
        val xf = fade(x - xi)
        val yf = fade(y - yi)
        val a = hash(xi, yi, s)
        val b = hash(xi + 1, yi, s)
        val c = hash(xi, yi + 1, s)
        val d = hash(xi + 1, yi + 1, s)
        return a + (b - a) * xf + (c - a) * yf + (a - b - c + d) * xf * yf
    }

    fun fbm(x: Float, y: Float, oct: Int = 4, s: Int = 0): Float {
        var sum = 0f
        var amp = 0.5f
        var f = 1f
        for (i in 0 until oct) {
            sum += amp * value(x * f, y * f, s + i * 17)
            f *= 2f; amp *= 0.5f
        }
        return sum
    }
}

// ===================================================================== buffers
/**
 * Sub-pixel colour buffer. Each character cell is 2 sub-pixels wide and
 * 3 tall, matching the 6 shape-vector regions used to choose glyphs.
 */
class SubBuffer(val cols: Int, val rows: Int) {
    val w = cols * 2
    val h = rows * 3
    val r = FloatArray(w * h)
    val g = FloatArray(w * h)
    val b = FloatArray(w * h)

    fun clear(cr: Float = 0f, cg: Float = 0f, cb: Float = 0f) {
        r.fill(cr); g.fill(cg); b.fill(cb)
    }

    inline fun set(x: Int, y: Int, cr: Float, cg: Float, cb: Float) {
        if (x < 0 || y < 0 || x >= w || y >= h) return
        val i = y * w + x
        r[i] = cr; g[i] = cg; b[i] = cb
    }

    fun add(x: Int, y: Int, cr: Float, cg: Float, cb: Float) {
        if (x < 0 || y < 0 || x >= w || y >= h) return
        val i = y * w + x
        r[i] += cr; g[i] += cg; b[i] += cb
    }
}

/** The final character grid with one colour per cell. */
class Frame(val cols: Int, val rows: Int) {
    val chars = CharArray(cols * rows) { ' ' }
    val colors = IntArray(cols * rows)

    fun put(x: Int, y: Int, s: String, color: Int) {
        if (y < 0 || y >= rows) return
        for (i in s.indices) {
            val xx = x + i
            if (xx < 0 || xx >= cols || s[i] == ' ') continue
            chars[y * cols + xx] = s[i]
            colors[y * cols + xx] = color
        }
    }

    fun copyFrom(o: Frame) {
        o.chars.copyInto(chars); o.colors.copyInto(colors)
    }
}

fun rgb(r: Float, g: Float, b: Float): Int {
    val ri = (r.coerceIn(0f, 1f) * 255).toInt()
    val gi = (g.coerceIn(0f, 1f) * 255).toInt()
    val bi = (b.coerceIn(0f, 1f) * 255).toInt()
    return (0xFF shl 24) or (ri shl 16) or (gi shl 8) or bi
}

fun rgbHex(hex: Int): Int = 0xFF000000.toInt() or hex

// ===================================================================== shaper
/**
 * Picks the character whose *shape* best matches each cell, using 6-region
 * shape vectors (after Alex Harri's "ASCII characters are not pixels"),
 * with directional and global contrast enhancement and a lookup cache.
 *
 * coverage(c) must return 6 values: ink coverage of glyph c in the regions
 * (left,top) (right,top) (left,mid) (right,mid) (left,bottom) (right,bottom).
 */
class Shaper(glyphs: String, coverage: (Char) -> FloatArray, private val ramp: String = RAMP) {
    private val chars: CharArray
    private val vecs: Array<FloatArray>
    private val cache = CharArray(1 shl 18)          // 6 components x 3 bits

    var globalExp = 1.7f
    var dirExp = 1.5f
    var exposure = 2.2f
    /** cells whose 6 samples vary less than this (relative) use the brightness ramp */
    var edgeThreshold = 0.45f
    /** minimum absolute contrast inside a cell before an edge glyph is used */
    var edgeMin = 0.16f
    var autoLevels = true
    var levelSpeed = 0.15f
    private var levelLo = 0f
    private var levelHi = 1f
    private var Lbuf = FloatArray(1)

    init {
        val list = glyphs.toCharArray().distinct()
        val raw = list.map { coverage(it) }
        val maxes = FloatArray(6)
        for (v in raw) for (i in 0 until 6) maxes[i] = max(maxes[i], v[i])
        chars = list.toCharArray()
        vecs = Array(raw.size) { k -> FloatArray(6) { i -> if (maxes[i] > 0) raw[k][i] / maxes[i] else 0f } }
    }

    private fun nearest(q: FloatArray): Char {
        var best = ' '
        var bd = Float.MAX_VALUE
        for (k in vecs.indices) {
            val v = vecs[k]
            var d = 0f
            for (i in 0 until 6) {
                val e = v[i] - q[i]; d += e * e
            }
            if (d < bd) {
                bd = d; best = chars[k]
            }
        }
        return best
    }

    private val v = FloatArray(6)
    private val tmp = FloatArray(6)
    private val lum = FloatArray(1)

    private fun tone(x: Float) = 1f - exp(-x * exposure)

    /** Converts [sub] into characters and colours in [out]. */
    fun shape(sub: SubBuffer, out: Frame) {
        val w = sub.w
        val h = sub.h
        if (Lbuf.size != w * h) Lbuf = FloatArray(w * h)
        val L = Lbuf
        for (i in L.indices) L[i] = tone(0.2126f * sub.r[i] + 0.7152f * sub.g[i] + 0.0722f * sub.b[i])
        if (autoLevels) {
            // stretch the frame's brightness range (smoothed over time to avoid flicker)
            val hist = IntArray(64)
            for (x in L) hist[min(63, (x * 64f).toInt())]++
            val n = L.size
            var acc = 0; var lo = 0f; var hi = 1f
            for (i in 0 until 64) { acc += hist[i]; if (acc >= n * 0.04f) { lo = i / 64f; break } }
            acc = 0
            for (i in 63 downTo 0) { acc += hist[i]; if (acc >= n * 0.012f) { hi = (i + 1) / 64f; break } }
            hi = max(hi, lo + 0.25f)
            levelLo += (lo - levelLo) * levelSpeed
            levelHi += (hi - levelHi) * levelSpeed
            val span = levelHi - levelLo
            for (i in L.indices) L[i] = ((L[i] - levelLo * 0.7f) / span).coerceIn(0f, 1f)
        }

        fun at(x: Int, y: Int): Float =
            if (x < 0 || y < 0 || x >= w || y >= h) 0f else L[y * w + x]

        for (cy in 0 until out.rows) for (cx in 0 until out.cols) {
            val sx = cx * 2
            val sy = cy * 3
            var rawMax = 0f
            var rawMin = 1f
            var mean = 0f
            for (i in 0 until 6) {
                val x = sx + (i and 1)
                val y = sy + (i shr 1)
                val s0 = at(x, y)
                v[i] = s0
                rawMax = max(rawMax, s0); rawMin = min(rawMin, s0); mean += s0
            }
            mean /= 6f
            val idx = cy * out.cols + cx
            if (rawMax < 0.05f) {
                out.chars[idx] = ' '; out.colors[idx] = 0; continue
            }
            if ((rawMax - rawMin) < edgeThreshold * rawMax || (rawMax - rawMin) < edgeMin) {
                // flat region: brightness ramp (gradients stay smooth, no fake edges)
                val ri = ((mean * 1.1f) * (ramp.length - 1) + 0.5f).toInt().coerceIn(0, ramp.length - 1)
                out.chars[idx] = ramp[ri]
                out.colors[idx] = if (ri == 0) 0 else cellColor(sub, L, sx, sy, w, rawMax)
                continue
            }
            // edge: directional contrast sharpens the boundary against neighbours
            var maxV = 0f
            for (i in 0 until 6) {
                val lx = i and 1
                val ly = i shr 1
                val x = sx + lx
                val y = sy + ly
                var m = v[i]
                m = max(m, if (lx == 0) at(x - 1, y) else at(x + 1, y))
                if (ly == 0) m = max(m, at(x, y - 1))
                if (ly == 2) m = max(m, at(x, y + 1))
                tmp[i] = if (m > 1e-4f) (v[i] / m).pow(dirExp) * m else 0f
                maxV = max(maxV, tmp[i])
            }
            if (maxV < 0.02f) { out.chars[idx] = ' '; out.colors[idx] = 0; continue }
            // global contrast
            var key = 0
            for (i in 0 until 6) {
                val c = (tmp[i] / maxV).pow(globalExp) * maxV
                tmp[i] = c
                key = (key shl 3) or min(7, (c * 8f).toInt())
            }
            var ch = cache[key]
            if (ch == '\u0000') {
                for (i in 0 until 6) v[i] = ((key shr (3 * (5 - i))) and 7) / 7f
                ch = nearest(v)
                cache[key] = ch
            }
            out.chars[idx] = ch
            out.colors[idx] = cellColor(sub, L, sx, sy, w, maxV)
        }
    }

    private fun cellColor(sub: SubBuffer, L: FloatArray, sx: Int, sy: Int, w: Int, maxV: Float): Int {
            var cr = 0f; var cg = 0f; var cb = 0f; var wsum = 0f
            for (i in 0 until 6) {
                val x = sx + (i and 1)
                val y = sy + (i shr 1)
                val j = y * w + x
                val wt = L[j] + 0.02f
                cr += sub.r[j] * wt; cg += sub.g[j] * wt; cb += sub.b[j] * wt; wsum += wt
            }
            cr /= wsum; cg /= wsum; cb /= wsum
            val m = max(cr, max(cg, cb))
            val bright = (0.28f + 0.85f * sqrt(maxV)).coerceAtMost(1f)
            if (m > 1e-4f) {
                cr = cr / m * bright; cg = cg / m * bright; cb = cb / m * bright
            }
            return rgb(cr, cg, cb)
    }

    companion object {
        /** Printable ASCII. */
        val ASCII: String = (32..126).map { it.toChar() }.joinToString("")
        /** Characters with clean, readable shapes for edges and silhouettes. */
        const val SHAPES = " .,'`-_=:;~^\"/\\|()<>[]!+*LTVY7#@%&"
        /** Brightness ramp for flat regions, dark to light. */
        const val RAMP = " .,:-=+*#%@"
    }
}
