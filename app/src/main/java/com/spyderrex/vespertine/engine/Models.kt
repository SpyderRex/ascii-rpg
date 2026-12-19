package com.spyderrex.vespertine.engine

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Prop kinds placed on map tiles. */
object Props {
    const val NONE = 0
    const val DEAD_TREE = 1; const val WAX_TREE = 2; const val GRAVE = 3; const val ROCK = 4; const val RIB = 5
    const val REED = 6; const val LAMP = 7; const val CAIRN = 8; const val CYPRESS = 9; const val BRAZIER = 10
    const val BONES = 11; const val PILLAR = 12; const val STATUE = 13; const val CANDLES = 14; const val COFFIN = 15
    const val MUSHROOM = 16; const val WELL = 17; const val BUSH = 18

    /** props you can walk past but not through */
    fun blocks(k: Int) = k != NONE && k != BONES && k != CANDLES && k != REED && k != MUSHROOM
}

private fun m(r: Float, g: Float, b: Float, e: Float = 0f, tex: Int = Tex.PLAIN) = Material(r, g, b, e, tex)

// ============================================================================ characters
/** The Unrung: a hooded, stitched revenant with a lantern and a bell-hook. */
object PlayerModel : CreatureModel {
    override val materials = arrayOf(
        m(0.36f, 0.32f, 0.38f, tex = Tex.CLOTH),     // 0 cloak
        m(0.55f, 0.5f, 0.44f, tex = Tex.FLESH),     // 1 skin (grey, stitched)
        m(0.03f, 0.03f, 0.04f),                     // 2 hood shadow
        m(1f, 0.72f, 0.35f, 3.5f),                  // 3 lantern flame
        m(0.35f, 0.33f, 0.3f, tex = Tex.METAL),     // 4 iron
        m(0.6f, 0.85f, 1f, 2.2f),                   // 5 eyes
        m(0.4f, 0.34f, 0.28f, tex = Tex.CLOTH),     // 6 bandage
    )
    override val height = 1.8f
    override fun build(parts: Parts, a: AnimState) {
        val t = a.t
        val w = a.walk; val mv = a.moving
        val bob = (if (mv > 0f) kotlin.math.abs(sin(w)) * 0.05f * mv else sin(t * 1.5f) * 0.012f)
        val lean = -a.attack * 0.25f
        val y0 = bob
        // legs
        val stride = sin(w) * 0.28f * mv
        parts.capsule(-0.11f, 0.78f + y0, 0f, -0.12f, 0.06f, stride, 0.08f, 0.06f, 6)
        parts.capsule(0.11f, 0.78f + y0, 0f, 0.12f, 0.06f, -stride, 0.08f, 0.06f, 6)
        // cloak body
        parts.capsule(0f, 0.55f + y0, 0.04f, 0f, 1.38f + y0, lean, 0.34f, 0.19f, 0)
        parts.ellipsoid(0f, 1.38f + y0, lean, 0.24f, 0.14f, 0.18f, 0)          // shoulders
        // hood + face
        parts.ellipsoid(0f, 1.62f + y0, lean - 0.01f, 0.17f, 0.2f, 0.19f, 0)
        parts.ellipsoid(0f, 1.59f + y0, lean - 0.13f, 0.1f, 0.12f, 0.06f, 2)
        parts.sphere(-0.04f, 1.6f + y0, lean - 0.17f, 0.018f, 5)
        parts.sphere(0.04f, 1.6f + y0, lean - 0.17f, 0.018f, 5)
        // left arm holds the lantern forward
        val sw = sin(w) * 0.12f * mv
        parts.capsule(-0.22f, 1.32f + y0, lean, -0.3f, 1.0f + y0, lean - 0.22f - sw, 0.055f, 0.045f, 0)
        parts.capsule(-0.3f, 1.0f + y0, lean - 0.22f - sw, -0.3f, 0.86f + y0, lean - 0.3f - sw, 0.008f, 0.008f, 4)
        parts.box(-0.3f, 0.78f + y0, lean - 0.3f - sw, 0.06f, 0.08f, 0.06f, 0f, 4)
        parts.sphere(-0.3f, 0.78f + y0, lean - 0.3f - sw, 0.045f + sin(t * 13f) * 0.004f, 3)
        // right arm: bell-hook, swings on attack
        val swing = a.attack * 2.2f
        val hx = 0.32f; val hy = 1.0f + y0 + a.attack * 0.4f
        val hz = lean - 0.1f + sw - a.attack * 0.5f
        parts.capsule(0.22f, 1.32f + y0, lean, hx, hy, hz, 0.055f, 0.045f, 0)
        val tipX = hx + 0.05f; val tipY = hy + 0.55f * cos(swing) ; val tipZ = hz - 0.55f * sin(swing)
        parts.capsule(hx, hy, hz, tipX, tipY, tipZ, 0.018f, 0.015f, 4)
        parts.capsule(tipX, tipY, tipZ, tipX - 0.02f, tipY - 0.12f, tipZ - 0.1f, 0.016f, 0.004f, 4)
        // cloak tatters trailing behind, flowing with motion
        for (i in 0 until 6) {
            val ang = (i / 5f - 0.5f) * 2.2f
            parts.strand(sin(ang) * 0.26f, 0.62f + y0, 0.1f + cos(ang) * 0.12f, sin(ang) * 0.1f, -1f, 0.25f + mv * 0.6f,
                0.55f, 3, 0.07f, 0.02f, t * (1f + mv), i * 1.3f, 0.05f + mv * 0.06f, 0)
        }
        // hanging bandage strips from the arms
        parts.strand(-0.3f, 1.05f + y0, lean - 0.2f, 0f, -1f, 0.3f, 0.3f, 2, 0.015f, 0.008f, t, 2f, 0.04f, 6)
    }
}

/** Villagers and other folk. variant picks robe colour and pose. */
object NpcModel : CreatureModel {
    private val robes = arrayOf(
        floatArrayOf(0.35f, 0.18f, 0.16f), floatArrayOf(0.2f, 0.24f, 0.32f), floatArrayOf(0.3f, 0.27f, 0.18f),
        floatArrayOf(0.22f, 0.3f, 0.2f), floatArrayOf(0.4f, 0.38f, 0.34f), floatArrayOf(0.28f, 0.2f, 0.32f),
    )
    override val materials = Array(robes.size * 2 + 4) { i ->
        when {
            i < robes.size -> m(robes[i][0], robes[i][1], robes[i][2], tex = Tex.CLOTH)
            i < robes.size * 2 -> m(robes[i - robes.size][0] * 0.6f, robes[i - robes.size][1] * 0.6f, robes[i - robes.size][2] * 0.6f, tex = Tex.CLOTH)
            i == robes.size * 2 -> m(0.7f, 0.58f, 0.48f, tex = Tex.FLESH)
            i == robes.size * 2 + 1 -> m(1f, 0.7f, 0.3f, 3f)
            i == robes.size * 2 + 2 -> m(0.5f, 0.75f, 1f, 1.6f)
            else -> m(0.75f, 0.75f, 0.72f, tex = Tex.CLOTH)
        }
    }
    override val height = 1.75f
    override fun build(parts: Parts, a: AnimState) {
        val v = a.variant
        val ghost = v >= 100
        val robe = if (ghost) materials.size - 2 else v % robes.size
        val dark = if (ghost) materials.size - 2 else robe + robes.size
        val skin = if (ghost) materials.size - 2 else robes.size * 2
        val flame = robes.size * 2 + 1
        val t = a.t
        val br = sin(t * 1.4f + v) * 0.015f
        val old = v % 3 == 0
        val hunch = if (old) 0.12f else 0f
        val lift = if (ghost) 0.25f + sin(t) * 0.06f else 0f
        parts.capsule(0f, 0.05f + lift, 0f, 0f, 1.3f + br + lift, -hunch, 0.36f, 0.18f, robe)
        parts.ellipsoid(0f, 1.32f + br + lift, -hunch, 0.22f, 0.12f, 0.16f, robe)
        parts.sphere(0f, 1.52f + br + lift, -hunch - 0.04f, 0.13f, skin)
        if (v % 2 == 0 || ghost) parts.ellipsoid(0f, 1.56f + br + lift, -hunch + 0.01f, 0.16f, 0.17f, 0.16f, dark)   // hood
        else for (i in 0 until 5) parts.strand((i - 2) * 0.05f, 1.62f + lift, -hunch + 0.05f, (i - 2) * 0.05f, -1f, 0.3f, 0.4f, 2, 0.03f, 0.015f, t, i.toFloat(), 0.02f, dark)
        // arms
        parts.capsule(-0.2f, 1.25f + br + lift, -hunch, -0.25f, 0.85f + lift, -hunch - 0.15f, 0.05f, 0.04f, robe)
        parts.capsule(0.2f, 1.25f + br + lift, -hunch, 0.26f, 0.85f + lift, -hunch - 0.15f, 0.05f, 0.04f, robe)
        when (v % 4) {
            0 -> { parts.capsule(0.28f, 0f, -0.2f, 0.28f, 1.7f, -0.2f, 0.025f, 0.02f, dark); parts.sphere(0.28f, 1.72f, -0.2f, 0.04f, flame) }  // staff with light
            1 -> { parts.box(-0.25f, 0.8f + lift, -0.3f, 0.06f, 0.08f, 0.06f, 0f, dark); parts.sphere(-0.25f, 0.8f + lift, -0.3f, 0.04f, flame) } // lantern
            2 -> parts.box(0f, 0.95f + lift, -hunch - 0.25f, 0.14f, 0.1f, 0.05f, 0f, materials.size - 1)                                      // book
            else -> {}
        }
    }
}

// ============================================================================ static props
object PropModels {
    val materials = arrayOf(
        m(0.32f, 0.26f, 0.22f, tex = Tex.BARK),        // 0 bark
        m(0.12f, 0.2f, 0.1f, tex = Tex.LEAVES),        // 1 cypress foliage
        m(0.42f, 0.42f, 0.44f, tex = Tex.ROCK),        // 2 grave stone
        m(0.4f, 0.38f, 0.35f, tex = Tex.ROCK),         // 3 rock
        m(0.78f, 0.72f, 0.6f, tex = Tex.BONE),         // 4 bone
        m(0.3f, 0.36f, 0.18f),                         // 5 reed
        m(0.2f, 0.19f, 0.18f, tex = Tex.METAL),        // 6 iron
        m(1f, 0.68f, 0.3f, 3.2f),                      // 7 flame
        m(0.88f, 0.76f, 0.55f, tex = Tex.WAX),         // 8 wax
        m(0.45f, 0.3f, 0.18f, tex = Tex.WOOD),         // 9 wood
        m(0.7f, 0.6f, 0.3f, tex = Tex.METAL),          // 10 brass
        m(0.6f, 0.6f, 0.62f, tex = Tex.ROCK),          // 11 statue stone
        m(0.4f, 0.65f, 0.9f, 1.4f),                    // 12 ghost light
        m(0.3f, 0.32f, 0.2f, tex = Tex.LEAVES),        // 13 bush
        m(0.55f, 0.75f, 0.5f, 1.2f),                   // 14 glowing mushroom
        m(0.1f, 0.12f, 0.16f),                         // 15 dark water
    )

    fun build(p: Parts, kind: Int, seed: Int) {
        val h = Noise.hash1(seed)
        val h2 = Noise.hash1(seed + 7)
        when (kind) {
            Props.CYPRESS -> {
                val ht = 2.6f + h * 1.6f
                p.capsule(0f, 0f, 0f, 0f, 0.6f, 0f, 0.07f, 0.06f, 0)
                p.capsule(0f, 0.35f, 0f, 0f, ht * 0.55f, 0f, 0.36f, 0.3f, 1)
                p.capsule(0f, ht * 0.45f, 0f, 0f, ht * 0.85f, 0f, 0.31f, 0.16f, 1)
                p.capsule(0f, ht * 0.78f, 0f, 0f, ht, 0f, 0.17f, 0.02f, 1)
            }
            Props.DEAD_TREE -> {
                val ht = 2f + h * 1.4f
                val lean = (h2 - 0.5f) * 0.3f
                p.capsule(0f, 0f, 0f, lean, ht, lean * 0.5f, 0.12f, 0.05f, 0)
                for (i in 0 until 5) {
                    val y = ht * (0.45f + i * 0.1f)
                    val a = i * 2.3f + h * 6f
                    val len = 0.6f + Noise.hash1(seed + i) * 0.5f
                    val bx = lean * y / ht
                    p.capsule(bx, y, 0f, bx + cos(a) * len, y + 0.35f + len * 0.3f, sin(a) * len, 0.045f, 0.012f, 0)
                }
            }
            Props.WAX_TREE -> {
                val ht = 1.6f + h * 1.2f
                p.capsule(0f, 0f, 0f, 0f, ht, 0f, 0.3f, 0.26f, 8)
                for (i in 0 until 5) {
                    val a = i * 1.3f + h * 5f
                    p.capsule(cos(a) * 0.27f, ht - 0.05f, sin(a) * 0.27f, cos(a) * 0.3f, ht * (0.2f + Noise.hash1(seed + i) * 0.5f), sin(a) * 0.3f, 0.06f, 0.04f, 8)
                }
                p.ellipsoid(0f, 0.05f, 0f, 0.55f, 0.08f, 0.5f, 8)
                p.capsule(0f, ht, 0f, 0f, ht + 0.12f, 0f, 0.015f, 0.012f, 6)
                p.ellipsoid(0f, ht + 0.22f, 0f, 0.06f, 0.13f, 0.06f, 7)
            }
            Props.GRAVE -> {
                val tilt = (h - 0.5f) * 0.35f
                val yaw = (h2 - 0.5f) * 0.5f
                if (h > 0.5f) {
                    p.box(0f, 0.32f, 0f, 0.22f, 0.32f, 0.06f, 0f, 2, yaw = yaw, pitch = tilt)
                    p.ellipsoid(0f, 0.62f, 0f, 0.22f, 0.1f, 0.06f, 2, yaw = yaw, pitch = tilt)
                } else {
                    p.box(0f, 0.45f, 0f, 0.045f, 0.45f, 0.045f, 0f, 2, yaw = yaw, pitch = tilt)
                    p.box(0f, 0.65f, 0f, 0.2f, 0.045f, 0.045f, 0f, 2, yaw = yaw, pitch = tilt)
                }
                p.box(0f, 0.02f, 0.25f, 0.24f, 0.03f, 0.35f, 0f, 3, yaw = yaw)
            }
            Props.ROCK -> {
                p.ellipsoid(0f, 0.15f, 0f, 0.42f + h * 0.2f, 0.28f + h2 * 0.15f, 0.36f, 3, yaw = h * 6f)
                if (h2 > 0.5f) p.ellipsoid(0.25f, 0.1f, 0.2f, 0.2f, 0.14f, 0.18f, 3, yaw = h2 * 6f)
            }
            Props.RIB -> {
                val yaw = h * PI.toFloat()
                var px = -0.7f; var py = 0f
                for (i in 0 until 8) {
                    val f = (i + 1) / 8f
                    val nx = -0.7f + f * 1.2f
                    val ny = sin(f * 2.6f) * 2.4f
                    val c = cos(yaw); val s = sin(yaw)
                    p.capsule(px * c, py, px * s, nx * c, ny, nx * s, 0.11f - f * 0.05f, 0.1f - f * 0.05f, 4)
                    px = nx; py = ny
                }
            }
            Props.REED -> for (i in 0 until 6) {
                val a = i * 1.1f + h * 3f; val r = 0.15f + Noise.hash1(seed + i) * 0.2f
                p.capsule(cos(a) * r, 0f, sin(a) * r, cos(a) * r * 1.3f, 0.6f + Noise.hash1(seed + i * 3) * 0.6f, sin(a) * r * 1.3f, 0.015f, 0.006f, 5)
            }
            Props.LAMP -> {
                p.capsule(0f, 0f, 0f, 0f, 2.1f, 0f, 0.05f, 0.04f, 6)
                p.capsule(0f, 2.05f, 0f, 0.35f, 2.15f, 0f, 0.03f, 0.03f, 6)
                p.box(0.35f, 1.88f, 0f, 0.1f, 0.13f, 0.1f, 0f, 6)
                p.sphere(0.35f, 1.88f, 0f, 0.08f, 7)
            }
            Props.CAIRN -> {
                p.ellipsoid(0f, 0.18f, 0f, 0.35f, 0.18f, 0.3f, 3)
                p.ellipsoid(0.03f, 0.48f, 0f, 0.26f, 0.14f, 0.22f, 3, yaw = 0.7f)
                p.ellipsoid(-0.02f, 0.72f, 0.02f, 0.17f, 0.11f, 0.15f, 3, yaw = 1.4f)
                p.ellipsoid(0f, 0.88f, 0f, 0.09f, 0.07f, 0.08f, 3)
            }
            Props.BRAZIER -> {
                p.capsule(0f, 0f, 0f, 0f, 0.8f, 0f, 0.06f, 0.05f, 6)
                p.torus(0f, 0.85f, 0f, 0.22f, 0.05f, 6)
                p.ellipsoid(0f, 0.85f, 0f, 0.22f, 0.07f, 0.22f, 6)
                p.ellipsoid(0f, 1.05f, 0f, 0.13f, 0.26f, 0.13f, 7)
                p.ellipsoid(0.08f, 0.98f, 0.05f, 0.07f, 0.15f, 0.07f, 7)
            }
            Props.BONES -> for (i in 0 until 7) {
                val a = Noise.hash1(seed + i) * 6.3f; val r = Noise.hash1(seed + i * 5) * 0.35f
                val x = cos(a) * r; val z = sin(a) * r
                if (i == 0) p.sphere(x, 0.08f, z, 0.1f, 4) else p.capsule(x, 0.04f, z, x + cos(a * 3) * 0.3f, 0.04f, z + sin(a * 3) * 0.3f, 0.025f, 0.02f, 4)
            }
            Props.PILLAR -> {
                p.box(0f, 0.12f, 0f, 0.32f, 0.12f, 0.32f, 0f, 11)
                p.capsule(0f, 0.2f, 0f, 0f, 2.7f, 0f, 0.22f, 0.2f, 11)
                p.box(0f, 2.8f, 0f, 0.3f, 0.1f, 0.3f, 0f, 11)
            }
            Props.STATUE -> {
                p.box(0f, 0.3f, 0f, 0.4f, 0.3f, 0.4f, 0f, 11)
                p.capsule(0f, 0.6f, 0f, 0f, 1.9f, 0f, 0.3f, 0.18f, 11)
                p.sphere(0f, 2.08f, 0f, 0.16f, 11)
                p.capsule(-0.18f, 1.7f, -0.05f, -0.03f, 1.6f, -0.3f, 0.05f, 0.045f, 11)
                p.capsule(0.18f, 1.7f, -0.05f, 0.03f, 1.6f, -0.3f, 0.05f, 0.045f, 11)
                p.torus(0f, 2.35f, 0.05f, 0.2f, 0.015f, 10)
            }
            Props.CANDLES -> for (i in 0 until 5) {
                val a = i * 1.25f + h; val r = 0.1f + Noise.hash1(seed + i) * 0.2f
                val ht = 0.1f + Noise.hash1(seed + i * 7) * 0.25f
                p.capsule(cos(a) * r, 0f, sin(a) * r, cos(a) * r, ht, sin(a) * r, 0.03f, 0.03f, 8)
                p.ellipsoid(cos(a) * r, ht + 0.04f, sin(a) * r, 0.015f, 0.035f, 0.015f, 7)
            }
            Props.COFFIN -> {
                p.box(0f, 0.15f, 0f, 0.28f, 0.15f, 0.6f, 0f, 9, yaw = h * 0.8f)
                p.box(0f, 0.32f, 0.03f, 0.26f, 0.03f, 0.55f, 0f, 9, yaw = h * 0.8f, pitch = 0.08f)
            }
            Props.MUSHROOM -> for (i in 0 until 4) {
                val a = i * 1.7f + h * 4; val r = Noise.hash1(seed + i) * 0.3f
                val ht = 0.08f + Noise.hash1(seed + i * 9) * 0.15f
                p.capsule(cos(a) * r, 0f, sin(a) * r, cos(a) * r, ht, sin(a) * r, 0.015f, 0.012f, 4)
                p.ellipsoid(cos(a) * r, ht, sin(a) * r, 0.05f + ht * 0.3f, 0.025f, 0.05f + ht * 0.3f, 14)
            }
            Props.WELL -> {
                p.torus(0f, 0.35f, 0f, 0.55f, 0.15f, 2)
                p.capsule(0f, 0f, 0f, 0f, 0.4f, 0f, 0.62f, 0.62f, 2)
                p.ellipsoid(0f, 0.42f, 0f, 0.45f, 0.02f, 0.45f, 15)
                p.capsule(-0.55f, 0.4f, 0f, -0.55f, 1.5f, 0f, 0.04f, 0.04f, 9)
                p.capsule(0.55f, 0.4f, 0f, 0.55f, 1.5f, 0f, 0.04f, 0.04f, 9)
                p.box(0f, 1.6f, 0f, 0.7f, 0.12f, 0.35f, 0f, 9, pitch = 0f)
            }
            Props.BUSH -> {
                p.ellipsoid(0f, 0.3f, 0f, 0.45f, 0.32f, 0.42f, 13)
                p.ellipsoid(0.2f, 0.45f, 0.1f, 0.3f, 0.25f, 0.3f, 13)
            }
        }
    }

    /** Point lights a prop gives off: x,y,z offsets, radius, r,g,b. */
    fun light(kind: Int): FloatArray? = when (kind) {
        Props.LAMP -> floatArrayOf(0.35f, 1.88f, 0f, 5f, 1f, 0.62f, 0.3f)
        Props.WAX_TREE -> floatArrayOf(0f, 2.2f, 0f, 4f, 1f, 0.6f, 0.25f)
        Props.BRAZIER -> floatArrayOf(0f, 1.1f, 0f, 6f, 1f, 0.5f, 0.2f)
        Props.CANDLES -> floatArrayOf(0f, 0.4f, 0f, 2.5f, 1f, 0.65f, 0.3f)
        Props.MUSHROOM -> floatArrayOf(0f, 0.3f, 0f, 2f, 0.3f, 0.8f, 0.5f)
        else -> null
    }
}

// ============================================================================ chests & stairs
object FixtureModels {
    val materials = arrayOf(
        m(0.42f, 0.27f, 0.15f, tex = Tex.WOOD), m(0.62f, 0.52f, 0.25f, tex = Tex.METAL),
        m(0.08f, 0.07f, 0.07f), m(0.38f, 0.37f, 0.38f, tex = Tex.BRICK), m(0.9f, 0.75f, 0.35f, 2.5f),
        m(0.25f, 0.24f, 0.26f, tex = Tex.METAL), m(0.55f, 0.75f, 1f, 2f),
    )

    fun chest(p: Parts, open: Boolean) {
        p.box(0f, 0.2f, 0f, 0.38f, 0.2f, 0.26f, 0f, 0)
        p.box(0f, 0.2f, -0.265f, 0.05f, 0.18f, 0.01f, 0f, 1)
        if (open) {
            p.box(0f, 0.55f, 0.3f, 0.38f, 0.04f, 0.26f, 0f, 0, pitch = 1.2f)
            p.box(0f, 0.36f, 0f, 0.3f, 0.02f, 0.2f, 0f, 2)
        } else {
            p.box(0f, 0.45f, 0f, 0.4f, 0.06f, 0.28f, 0f, 0)
            p.box(-0.3f, 0.3f, 0f, 0.03f, 0.21f, 0.27f, 0f, 1)
            p.box(0.3f, 0.3f, 0f, 0.03f, 0.21f, 0.27f, 0f, 1)
        }
    }

    fun stairsDown(p: Parts) {
        p.box(0f, -0.02f, 0f, 0.5f, 0.03f, 0.5f, 0f, 2)
        for (i in 0 until 4) p.box(0f, -0.1f - i * 0.15f, -0.3f + i * 0.2f, 0.42f, 0.04f, 0.1f, 0f, 3)
        p.box(-0.5f, 0.3f, 0f, 0.05f, 0.35f, 0.5f, 0f, 3)
        p.box(0.5f, 0.3f, 0f, 0.05f, 0.35f, 0.5f, 0f, 3)
        p.box(0f, 0.62f, 0.45f, 0.55f, 0.06f, 0.06f, 0f, 3)
    }

    fun stairsUp(p: Parts) {
        for (i in 0 until 5) p.box(0f, 0.08f + i * 0.16f, 0.3f - i * 0.16f, 0.42f, 0.08f + i * 0.08f, 0.08f, 0f, 3)
        p.sphere(0f, 1.3f, -0.4f, 0.06f, 4)
    }

    fun door(p: Parts, locked: Boolean) {
        p.box(0f, 0.9f, 0f, 0.5f, 0.9f, 0.1f, 0f, 0)
        p.box(0f, 0.5f, -0.11f, 0.5f, 0.04f, 0.02f, 0f, 5)
        p.box(0f, 1.3f, -0.11f, 0.5f, 0.04f, 0.02f, 0f, 5)
        if (locked) p.sphere(0.3f, 0.9f, -0.13f, 0.06f, 4)
    }

    fun shrine(p: Parts) {
        p.box(0f, 0.25f, 0f, 0.35f, 0.25f, 0.35f, 0f, 3)
        p.sphere(0f, 0.75f, 0f, 0.18f, 6)
        p.torus(0f, 0.75f, 0f, 0.3f, 0.02f, 1)
    }
}
