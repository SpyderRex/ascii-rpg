package com.spyderrex.vespertine.engine

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Procedural billboard art. u,v run 0..1 across the sprite (v=0 top).
 * pixel() writes r,g,b,emissive into c and returns false for transparent.
 */
object Sprites {
    const val TREE_DEAD = 1; const val TREE_WAX = 2; const val GRAVE = 3; const val ROCK = 4
    const val RIB = 5; const val NPC = 6; const val CHEST = 7; const val LAMP = 8; const val CAIRN = 9
    const val CHEST_OPEN = 10; const val REED = 11; const val GHOST_NPC = 12
    const val MONSTER = 20          // + species index (0..19)
    const val BOSS = 40             // + boss index

    fun size(k: Int): Float = when {
        k == TREE_DEAD -> 1.6f; k == TREE_WAX -> 1.3f; k == GRAVE -> 0.55f; k == ROCK -> 0.5f
        k == RIB -> 1.8f; k == NPC || k == GHOST_NPC -> 0.95f; k == CHEST || k == CHEST_OPEN -> 0.4f
        k == LAMP -> 1.2f; k == CAIRN -> 0.7f; k == REED -> 0.6f
        k >= BOSS -> 1.9f
        k >= MONSTER -> 0.9f
        else -> 1f
    }

    fun aspect(k: Int): Float = when {
        k == TREE_DEAD -> 0.9f; k == TREE_WAX -> 0.45f; k == GRAVE -> 0.8f; k == ROCK -> 1.4f
        k == RIB -> 1.4f; k == NPC || k == GHOST_NPC -> 0.55f; k == CHEST || k == CHEST_OPEN -> 1.4f
        k == LAMP -> 0.35f; k == CAIRN -> 0.8f; k == REED -> 1.2f
        k >= BOSS -> 1f
        k >= MONSTER -> 0.9f
        else -> 1f
    }

    private fun seg(px: Float, py: Float, ax: Float, ay: Float, bx: Float, by: Float): Float {
        val pax = px - ax; val pay = py - ay; val bax = bx - ax; val bay = by - ay
        val h = ((pax * bax + pay * bay) / (bax * bax + bay * bay)).coerceIn(0f, 1f)
        val dx = pax - bax * h; val dy = pay - bay * h
        return sqrt(dx * dx + dy * dy)
    }

    private fun circ(px: Float, py: Float, cx: Float, cy: Float, r: Float): Float {
        val dx = px - cx; val dy = py - cy
        return sqrt(dx * dx + dy * dy) - r
    }

    private fun set(c: FloatArray, r: Float, g: Float, b: Float, e: Float = 0f): Boolean {
        c[0] = r; c[1] = g; c[2] = b; c[3] = e; return true
    }

    fun pixel(k: Int, u: Float, v: Float, seed: Int, t: Float, c: FloatArray): Boolean {
        val n = Noise.hash1(seed)
        when {
            k == TREE_DEAD -> {
                val x = u - 0.5f
                // trunk + recursive-looking crooked branches
                val sway = sin(t * 0.8f + seed) * 0.015f * (1 - v)
                val xx = x - sway
                var d = seg(xx, v, 0f, 1f, 0.02f * (n - 0.5f), 0.45f) - (0.035f + (v - 0.45f).coerceAtLeast(0f) * 0.06f)
                val b1 = seg(xx, v, 0f, 0.55f, -0.3f + n * 0.1f, 0.18f) - 0.018f
                val b2 = seg(xx, v, 0f, 0.48f, 0.32f - n * 0.1f, 0.1f) - 0.016f
                val b3 = seg(xx, v, -0.16f, 0.36f, -0.36f, 0.3f) - 0.01f
                val b4 = seg(xx, v, 0.17f, 0.3f, 0.26f, 0.02f) - 0.01f
                val b5 = seg(xx, v, 0.01f, 0.45f, 0.06f, 0.0f) - 0.012f
                d = min(d, min(b1, min(b2, min(b3, min(b4, b5)))))
                if (d > 0f) return false
                val k2 = 0.22f + Noise.value(u * 20, v * 20, 3) * 0.15f
                return set(c, 0.35f * k2, 0.3f * k2, 0.27f * k2)
            }
            k == TREE_WAX -> {
                // a tree that is a huge guttering candle, wax dripping down its bark
                val x = u - 0.5f
                if (v > 0.12f) {
                    val drip = Noise.value(u * 10f + seed, 0f, 1) * 0.15f
                    val width = 0.3f + (if (v > 0.2f + drip) 0.04f else 0f)
                    if (abs(x) > width * (0.85f + 0.15f * v)) return false
                    val k2 = 0.55f + Noise.value(u * 8, v * 15, 2) * 0.2f
                    return set(c, 0.85f * k2, 0.72f * k2, 0.5f * k2, 0.05f)
                }
                val flame = abs(x) < 0.12f * (v / 0.12f) && v > 0.02f + abs(sin(t * 9 + seed)) * 0.02f
                if (abs(x) < 0.025f && v > 0.09f) return set(c, 0.1f, 0.08f, 0.06f)
                if (!flame) return false
                val f = 0.8f + 0.2f * sin(t * 13 + seed)
                return set(c, 1f * f, 0.62f * f, 0.2f * f, 1.4f)
            }
            k == GRAVE -> {
                val x = u - 0.5f
                val tilt = (n - 0.5f) * 0.25f
                val xx = x - tilt * (1 - v)
                val stone = abs(xx) < 0.32f && v > 0.18f || circ(xx, v, 0f, 0.3f, 0.32f) < 0f && v > 0.1f
                if (!stone) return false
                val cross = (abs(xx) < 0.04f && v > 0.32f && v < 0.75f) || (abs(v - 0.46f) < 0.04f && abs(xx) < 0.16f)
                val k2 = if (cross) 0.12f else 0.4f + Noise.value(u * 12, v * 12, 5) * 0.2f
                return set(c, 0.45f * k2, 0.45f * k2, 0.47f * k2)
            }
            k == ROCK -> {
                val d = circ(u - 0.5f, v - 0.75f, 0f, 0f, 0.42f + Noise.value(u * 5 + seed, v * 5, 6) * 0.1f)
                if (d > 0f || v < 0.3f) return false
                val k2 = 0.3f + (1 - v) * 0.2f + Noise.value(u * 9, v * 9, 7) * 0.15f
                return set(c, 0.4f * k2, 0.38f * k2, 0.35f * k2)
            }
            k == RIB -> {
                // a colossal rib arching out of the ground
                val x = u - 0.5f
                val ax = 0.5f * (1f - v * v) - 0.1f
                val d = abs(x - (ax - 0.25f)) - (0.035f + v * 0.02f)
                if (d > 0f || v < 0.08f) return false
                val k2 = 0.5f + Noise.value(u * 10, v * 30, 8) * 0.25f
                return set(c, 0.75f * k2, 0.7f * k2, 0.58f * k2)
            }
            k == NPC || k == GHOST_NPC -> {
                val x = u - 0.5f
                val bob = sin(t * 2f + seed) * 0.01f
                val vv = v - bob
                val hood = circ(x, vv, 0f, 0.18f, 0.13f) < 0f
                val robe = vv > 0.2f && abs(x) < 0.1f + (vv - 0.2f) * 0.32f
                val lanternArm = seg(x, vv, 0.12f, 0.45f, 0.28f, 0.55f) < 0.025f
                val lantern = circ(x, vv, 0.3f, 0.62f, 0.05f) < 0f
                if (lantern) {
                    val f = 0.85f + 0.15f * sin(t * 11 + seed)
                    return set(c, 1f * f, 0.7f * f, 0.3f * f, 1.3f)
                }
                if (!(hood || robe || lanternArm)) return false
                val face = circ(x, vv, 0f, 0.2f, 0.06f) < 0f
                if (face) return set(c, 0.02f, 0.02f, 0.02f)
                val hue = Noise.hash1(seed * 3)
                val k2 = 0.35f + Noise.value(u * 10, v * 18, 9) * 0.15f
                if (k == GHOST_NPC) return set(c, 0.5f, 0.65f, 0.8f, 0.5f)
                return set(c, (0.35f + hue * 0.3f) * k2, 0.3f * k2, (0.5f - hue * 0.3f) * k2)
            }
            k == CHEST || k == CHEST_OPEN -> {
                val x = u - 0.5f
                if (abs(x) > 0.45f || v < 0.25f) return false
                val lid = v < 0.5f
                if (k == CHEST_OPEN && lid) return false
                val band = abs(x) < 0.05f || abs(v - 0.5f) < 0.04f
                val k2 = if (band) 0.6f else 0.3f + Noise.value(u * 6, v * 6, 2) * 0.15f
                return if (band) set(c, 0.7f * k2, 0.6f * k2, 0.3f * k2, 0.1f) else set(c, 0.5f * k2, 0.32f * k2, 0.18f * k2)
            }
            k == LAMP -> {
                val x = u - 0.5f
                if (abs(x) < 0.06f && v > 0.25f) return set(c, 0.15f, 0.14f, 0.13f)
                if (circ(x, v, 0f, 0.17f, 0.17f) < 0f) {
                    val f = 0.85f + 0.15f * sin(t * 7 + seed)
                    return set(c, 1f * f, 0.75f * f, 0.35f * f, 1.5f)
                }
                return false
            }
            k == CAIRN -> {
                val x = u - 0.5f
                val stones = circ(x, v, 0f, 0.85f, 0.3f) < 0 || circ(x, v, 0.03f, 0.55f, 0.22f) < 0 || circ(x, v, -0.02f, 0.32f, 0.14f) < 0
                if (!stones) return false
                val k2 = 0.35f + Noise.value(u * 8, v * 8, 3) * 0.2f
                return set(c, 0.45f * k2, 0.44f * k2, 0.42f * k2)
            }
            k == REED -> {
                val col = floor10(u * 9f)
                val hgt = 0.2f + Noise.hash(col, seed, 4) * 0.6f
                val sway = sin(t * 2 + col) * 0.02f
                if (abs((u * 9f - col) - 0.5f + sway * 10f) > 0.15f || v < hgt) return false
                return set(c, 0.3f, 0.34f, 0.18f)
            }
            k >= BOSS -> return bossPixel(k - BOSS, u, v, t, c)
            k >= MONSTER -> return monsterPixel(k - MONSTER, u, v, seed, t, c)
        }
        return false
    }

    private fun floor10(x: Float) = kotlin.math.floor(x).toInt()

    /** Overworld monster silhouettes with glowing eyes. */
    private fun monsterPixel(s: Int, u: Float, v: Float, seed: Int, t: Float, c: FloatArray): Boolean {
        val x = u - 0.5f
        val br = sin(t * 3f + seed) * 0.015f
        val vv = v + br
        val pal = MONSTER_COLORS[s % MONSTER_COLORS.size]
        val inside: Boolean
        var eyes = false
        when (s % 5) {
            0 -> { // hunched humanoid
                inside = circ(x, vv, 0.06f, 0.3f, 0.1f) < 0 || (vv > 0.35f && abs(x) < 0.16f - (vv - 0.35f) * 0.05f) ||
                    seg(x, vv, -0.12f, 0.42f, -0.28f, 0.8f) < 0.04f || seg(x, vv, 0.12f, 0.42f, 0.25f, 0.85f) < 0.04f
                eyes = abs(vv - 0.3f) < 0.02f && (abs(x - 0.02f) < 0.02f || abs(x - 0.11f) < 0.02f)
            }
            1 -> { // winged / floating
                val flap = sin(t * 8f + seed) * 0.12f
                inside = circ(x, vv, 0f, 0.5f, 0.12f) < 0 ||
                    (abs(x) < 0.48f && abs(vv - 0.45f - abs(x) * flap * 2f) < 0.12f * (1 - abs(x) * 1.5f))
                eyes = abs(vv - 0.47f) < 0.02f && abs(abs(x) - 0.05f) < 0.02f
            }
            2 -> { // quadruped
                inside = (abs(vv - 0.6f) < 0.1f && abs(x) < 0.38f) || circ(x, vv, 0.36f, 0.5f, 0.1f) < 0 ||
                    (vv > 0.6f && (abs(x + 0.3f) < 0.035f || abs(x + 0.15f) < 0.035f || abs(x - 0.15f) < 0.035f || abs(x - 0.28f) < 0.035f))
                eyes = abs(vv - 0.48f) < 0.02f && abs(x - 0.4f) < 0.02f
            }
            3 -> { // many-legged crawler
                var legs = false
                for (i in 0 until 4) {
                    val lx = -0.12f - i * 0.08f
                    legs = legs || seg(abs(x), vv, 0.05f, 0.65f, -lx, 0.55f + i * 0.02f) < 0.02f ||
                        seg(abs(x), vv, -lx, 0.55f + i * 0.02f, -lx + 0.08f, 0.95f) < 0.018f
                }
                inside = circ(x, vv, 0f, 0.68f, 0.14f) < 0 || legs
                eyes = abs(vv - 0.64f) < 0.02f && abs(abs(x) - 0.05f) < 0.02f
            }
            else -> { // robed / serpentine wraith
                val w = sin(vv * 10f - t * 3f) * 0.05f
                inside = circ(x, vv, 0f, 0.2f, 0.11f) < 0 || (vv > 0.25f && abs(x - w * vv) < 0.1f + vv * 0.15f && vv < 0.95f)
                eyes = abs(vv - 0.2f) < 0.02f && abs(abs(x) - 0.04f) < 0.02f
            }
        }
        if (eyes) return set(c, pal[3], pal[4], pal[5], 1.6f)
        if (!inside) return false
        val k2 = 0.3f + Noise.value(u * 12, v * 12, s) * 0.2f
        return set(c, pal[0] * k2, pal[1] * k2, pal[2] * k2)
    }

    private fun bossPixel(b: Int, u: Float, v: Float, t: Float, c: FloatArray): Boolean {
        val x = u - 0.5f
        val pulse = 0.5f + 0.5f * sin(t * 2f)
        val inside = circ(x, v, 0f, 0.22f, 0.14f) < 0 || (v > 0.3f && abs(x) < 0.14f + (v - 0.3f) * 0.4f) ||
            seg(x, v, -0.1f, 0.12f, -0.3f, -0.05f) < 0.03f || seg(x, v, 0.1f, 0.12f, 0.3f, -0.05f) < 0.03f
        if (!inside) return false
        val eyes = abs(v - 0.22f) < 0.025f && abs(abs(x) - 0.05f) < 0.025f
        val pal = BOSS_COLORS[b % BOSS_COLORS.size]
        if (eyes) return set(c, 1f, 0.9f, 0.6f, 2f)
        val k2 = 0.35f + Noise.value(u * 10, v * 10, b) * 0.2f + pulse * 0.1f
        return set(c, pal[0] * k2, pal[1] * k2, pal[2] * k2, 0.1f * pulse)
    }

    // body rgb, eye rgb
    val MONSTER_COLORS = arrayOf(
        floatArrayOf(0.55f, 0.6f, 0.55f, 0.6f, 1f, 0.8f),
        floatArrayOf(0.8f, 0.78f, 0.7f, 1f, 0.9f, 0.5f),
        floatArrayOf(0.8f, 0.65f, 0.45f, 1f, 0.5f, 0.2f),
        floatArrayOf(0.7f, 0.5f, 0.4f, 1f, 0.8f, 0.3f),
        floatArrayOf(0.62f, 0.62f, 0.58f, 1f, 0.3f, 0.2f),
        floatArrayOf(0.75f, 0.72f, 0.6f, 0.9f, 0.2f, 0.2f),
        floatArrayOf(0.4f, 0.35f, 0.35f, 1f, 0.4f, 0.1f),
        floatArrayOf(0.5f, 0.45f, 0.42f, 1f, 0.6f, 0.2f),
        floatArrayOf(0.7f, 0.7f, 0.75f, 0.7f, 0.8f, 1f),
        floatArrayOf(0.5f, 0.55f, 0.7f, 0.8f, 0.9f, 1f),
    )
    val BOSS_COLORS = arrayOf(
        floatArrayOf(0.85f, 0.88f, 0.9f), floatArrayOf(0.95f, 0.8f, 0.55f), floatArrayOf(0.8f, 0.75f, 0.6f),
        floatArrayOf(0.7f, 0.45f, 0.35f), floatArrayOf(0.6f, 0.6f, 0.75f), floatArrayOf(0.7f, 0.6f, 0.8f),
    )
}
