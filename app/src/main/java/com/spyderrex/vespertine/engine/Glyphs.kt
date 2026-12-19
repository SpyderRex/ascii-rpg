package com.spyderrex.vespertine.engine

import kotlin.math.max

/**
 * Shape vectors for the glyph-matching pass. coverage(c) returns the ink
 * coverage of c in 6 regions: L-top, R-top, L-mid, R-mid, L-bot, R-bot.
 * Atlas index of a character = code - 32.
 */
class GlyphTable(coverage: (Char) -> FloatArray) {
    companion object {
        /** characters with clean shapes for edges and silhouettes */
        const val SHAPES = " .,'`-_=:;~^\"/\\|()<>[]!+*LTVY7#@%&"
        /** brightness ramp for flat regions, dark to light */
        const val RAMP = " .`,:;+*x#%@"
        const val ATLAS_COLS = 16
        const val ATLAS_ROWS = 6
        fun index(c: Char) = (c.code - 32).coerceIn(0, 94)
    }

    val count: Int
    val ga = FloatArray(64 * 4)
    val gb = FloatArray(64 * 4)
    val ramp = FloatArray(16)
    val rampCount = RAMP.length

    init {
        val chars = SHAPES.toCharArray().distinct()
        val raw = chars.map { coverage(it) }
        val maxes = FloatArray(6)
        for (v in raw) for (i in 0 until 6) maxes[i] = max(maxes[i], v[i])
        count = chars.size
        for ((k, c) in chars.withIndex()) {
            val v = FloatArray(6) { i -> if (maxes[i] > 0) raw[k][i] / maxes[i] else 0f }
            ga[k * 4] = v[0]; ga[k * 4 + 1] = v[1]; ga[k * 4 + 2] = v[2]; ga[k * 4 + 3] = v[3]
            gb[k * 4] = v[4]; gb[k * 4 + 1] = v[5]; gb[k * 4 + 2] = index(c).toFloat(); gb[k * 4 + 3] = 0f
        }
        for ((i, c) in RAMP.withIndex()) ramp[i] = index(c).toFloat()
    }
}
