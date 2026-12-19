package com.spyderrex.vespertine.engine

import kotlin.math.floor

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
