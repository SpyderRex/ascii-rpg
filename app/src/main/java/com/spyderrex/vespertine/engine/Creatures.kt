package com.spyderrex.vespertine.engine

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * 3D creature sculptures for battle, built from animated SDF primitives.
 * Coordinates: y up, ground at y=0, creature at origin, camera toward -z.
 */
object Creatures {
    private fun m(r: Float, g: Float, b: Float, e: Float = 0f) = Material(r, g, b, e)

    /** forward lunge (toward camera) and backward recoil */
    private fun dz(a: AnimState) = -a.attack * 0.9f + a.hurt * 0.35f

    // ------------------------------------------------------------- 0 Drowned Wretch
    val WRETCH = object : CreatureModel {
        override val materials = arrayOf(m(0.55f, 0.62f, 0.55f), m(0.12f, 0.2f, 0.14f), m(0.5f, 1f, 0.95f, 1.6f), m(0.3f, 0.32f, 0.3f))
        override val height = 1.7f
        override fun build(parts: Parts, a: AnimState) {
            val t = a.t; val z = dz(a)
            val br = sin(t * 1.6f) * 0.03f
            val hunch = 0.25f + a.attack * 0.2f
            parts.ellipsoid(0f, 0.95f + br, z + hunch * 0.3f, 0.34f, 0.42f, 0.3f, 0)          // bloated torso
            parts.sphere(0f, 1.42f + br, z - hunch * 0.5f, 0.2f, 0, 0.1f)                      // head thrust forward
            parts.capsule(-0.12f, 0.55f, z, -0.16f, 0f, z + 0.05f, 0.1f, 0.07f, 0)            // legs
            parts.capsule(0.12f, 0.55f, z, 0.17f, 0f, z - 0.03f, 0.1f, 0.07f, 0)
            val reach = a.attack * 0.6f
            parts.capsule(-0.3f, 1.15f + br, z, -0.42f, 0.55f, z - 0.25f - reach, 0.08f, 0.05f, 0)  // long arms
            parts.capsule(0.3f, 1.15f + br, z, 0.45f, 0.6f + sin(t * 2) * 0.05f, z - 0.2f - reach, 0.08f, 0.05f, 0)
            parts.sphere(-0.07f, 1.45f + br, z - hunch * 0.5f - 0.18f, 0.035f, 2, 0f)          // eyes
            parts.sphere(0.07f, 1.45f + br, z - hunch * 0.5f - 0.18f, 0.035f, 2, 0f)
            // dripping weed-hair
            for (i in 0 until 9) {
                val ang = (i / 9f - 0.5f) * 2.4f
                parts.strand(sin(ang) * 0.17f, 1.55f + br, z - hunch * 0.5f + cos(ang) * 0.12f, sin(ang) * 0.1f, -1f, 0.05f,
                    0.55f + (i % 3) * 0.12f, 3, 0.03f, 0.012f, t, i * 1.3f, 0.06f, 1)
            }
        }
    }

    // ------------------------------------------------------------- 1 Bell Moth
    val MOTH = object : CreatureModel {
        override val materials = arrayOf(m(0.75f, 0.72f, 0.62f), m(0.55f, 0.5f, 0.42f), m(1f, 0.75f, 0.3f, 1.8f), m(0.3f, 0.28f, 0.25f))
        override val height = 1.9f
        override fun build(parts: Parts, a: AnimState) {
            val t = a.t; val z = dz(a)
            val hover = 1.15f + sin(t * 2.2f) * 0.1f
            val flap = sin(t * 9f) * 0.7f
            parts.ellipsoid(0f, hover, z, 0.18f, 0.42f, 0.2f, 0)                    // furred thorax/abdomen
            parts.sphere(0f, hover + 0.42f, z - 0.03f, 0.15f, 0)
            parts.sphere(-0.08f, hover + 0.45f, z - 0.15f, 0.06f, 2, 0f)
            parts.sphere(0.08f, hover + 0.45f, z - 0.15f, 0.06f, 2, 0f)
            for (s in listOf(-1f, 1f)) {
                // big wings as thin ellipsoids rotated by flap (approximated by offsetting)
                val wx = s * 0.55f * cos(flap * 0.5f)
                val wy = hover + 0.15f + sin(flap * 0.5f) * 0.35f
                parts.ellipsoid(wx, wy, z + 0.05f, 0.5f, 0.32f + sin(flap) * 0.05f, 0.03f, 1, 0.06f)
                parts.ellipsoid(s * 0.35f, hover - 0.2f, z + 0.06f, 0.28f, 0.2f, 0.025f, 1, 0.06f)
                // feathered antennae
                parts.strand(s * 0.06f, hover + 0.55f, z - 0.08f, s * 0.6f, 1f, -0.3f, 0.45f, 3, 0.015f, 0.008f, t, s, 0.04f, 3, 0f)
                // dangling legs
                parts.strand(s * 0.1f, hover - 0.1f, z - 0.1f, s * 0.2f, -1f, -0.2f, 0.35f, 2, 0.02f, 0.01f, t, s * 2, 0.05f, 3, 0f)
            }
        }
    }

    // ------------------------------------------------------------- 2 Tallow Thing
    val TALLOW = object : CreatureModel {
        override val materials = arrayOf(m(0.92f, 0.82f, 0.6f), m(1f, 0.6f, 0.2f, 2f), m(0.15f, 0.1f, 0.08f), m(0.8f, 0.68f, 0.5f))
        override val height = 1.8f
        override fun build(parts: Parts, a: AnimState) {
            val t = a.t; val z = dz(a)
            val melt = sin(t * 0.9f) * 0.04f
            parts.capsule(0f, 0.15f, z, 0f, 1.25f, z, 0.32f, 0.22f, 0, 0.25f)          // slumped wax body
            parts.ellipsoid(0f, 0.12f, z, 0.55f, 0.14f, 0.5f, 3, 0.3f)                // pooled wax
            parts.sphere(0.03f, 1.45f + melt, z - 0.04f, 0.2f, 0, 0.18f)               // head, sagging
            parts.capsule(-0.25f, 1.05f, z, -0.55f, 0.6f + melt, z - 0.2f - a.attack * 0.5f, 0.09f, 0.05f, 0, 0.15f)
            parts.capsule(0.25f, 1.05f, z, 0.5f, 0.75f - melt, z - 0.15f - a.attack * 0.5f, 0.09f, 0.05f, 0, 0.15f)
            // drips sliding down
            for (i in 0 until 6) {
                val ph = (t * 0.25f + i * 0.17f) % 1f
                val ang = i * 1.05f
                parts.sphere(sin(ang) * 0.27f, 1.2f - ph * 1f, z + cos(ang) * 0.2f, 0.06f * (1 - ph * 0.5f), 3, 0.12f)
            }
            parts.sphere(-0.07f, 1.47f + melt, z - 0.2f, 0.04f, 2, 0f)                  // hollow eyes
            parts.sphere(0.08f, 1.45f + melt, z - 0.2f, 0.04f, 2, 0f)
            parts.capsule(0.03f, 1.62f + melt, z - 0.04f, 0.03f, 1.72f, z - 0.04f, 0.012f, 0.01f, 2, 0f)   // wick
            val fl = 0.06f + sin(t * 14f) * 0.012f
            parts.ellipsoid(0.03f + sin(t * 5) * 0.01f, 1.82f, z - 0.04f, fl * 0.8f, fl * 2f, fl * 0.8f, 1, 0f)
        }
    }

    // ------------------------------------------------------------- 3 Lantern Rot
    val LANTERN = object : CreatureModel {
        override val materials = arrayOf(m(0.35f, 0.4f, 0.3f), m(0.8f, 1f, 0.5f, 2f), m(0.25f, 0.28f, 0.22f))
        override val height = 2f
        override fun build(parts: Parts, a: AnimState) {
            val t = a.t; val z = dz(a)
            val y = 1.5f + sin(t * 1.3f) * 0.12f
            parts.sphere(0f, y, z, 0.36f, 0, 0.1f)                       // rotten husk
            parts.sphere(0f, y - 0.02f, z - 0.2f, 0.2f + sin(t * 3f) * 0.02f + a.cast * 0.1f, 1, 0f)  // glowing heart through the opening
            parts.torus(0f, y + 0.25f, z, 0.18f, 0.05f, 2)
            // many hanging tendrils: the hair-like part
            for (i in 0 until 14) {
                val ang = i / 14f * 2f * PI.toFloat()
                parts.strand(cos(ang) * 0.26f, y - 0.25f, z + sin(ang) * 0.26f, cos(ang) * 0.15f, -1f, sin(ang) * 0.15f,
                    0.9f + (i % 4) * 0.18f, 4, 0.035f, 0.01f, t, i * 0.9f, 0.12f + a.attack * 0.2f, 2)
            }
        }
    }

    // ------------------------------------------------------------- 4 Grave Hound
    val HOUND = object : CreatureModel {
        override val materials = arrayOf(m(0.82f, 0.78f, 0.66f), m(0.35f, 0.3f, 0.27f), m(1f, 0.25f, 0.15f, 2f))
        override val height = 1.3f
        override fun build(parts: Parts, a: AnimState) {
            val t = a.t; val z = dz(a)
            val gait = sin(t * 4f)
            val br = sin(t * 2f) * 0.02f
            // spine & ribs
            parts.capsule(0f, 0.85f + br, z + 0.55f, 0f, 0.95f + br, z - 0.35f, 0.07f, 0.08f, 0, 0.05f)
            for (i in 0 until 5) {
                val rz = z + 0.35f - i * 0.15f
                parts.torus(0f, 0.75f + br, rz, 0.17f, 0.022f, 0, 0.02f)
            }
            // skull head lowered toward camera with jaw
            val hy = 0.9f + br - a.attack * 0.1f
            parts.ellipsoid(0f, hy, z - 0.55f, 0.14f, 0.13f, 0.22f, 0, 0.06f)
            parts.capsule(0f, hy - 0.08f, z - 0.5f, 0f, hy - 0.12f - (0.05f + a.attack * 0.12f), z - 0.78f, 0.05f, 0.04f, 0, 0.03f)
            parts.sphere(-0.06f, hy + 0.04f, z - 0.7f, 0.03f, 2, 0f)
            parts.sphere(0.06f, hy + 0.04f, z - 0.7f, 0.03f, 2, 0f)
            // legs
            for ((lx, lz, ph) in listOf(Triple(-0.15f, -0.25f, 0f), Triple(0.15f, -0.25f, 3.1f), Triple(-0.15f, 0.45f, 3.1f), Triple(0.15f, 0.45f, 0f))) {
                val sw = sin(t * 4f + ph) * 0.1f
                parts.capsule(lx, 0.82f, z + lz, lx * 1.2f, 0.42f, z + lz + sw, 0.045f, 0.035f, 0, 0.03f)
                parts.capsule(lx * 1.2f, 0.42f, z + lz + sw, lx * 1.2f, 0f, z + lz + sw * 0.5f, 0.035f, 0.03f, 0, 0.03f)
            }
            parts.strand(0f, 0.9f, z + 0.6f, 0f, 0.2f, 1f, 0.5f, 3, 0.03f, 0.012f, t, 1f, 0.08f, 0, 0.02f)   // tail
            if (gait > 2f) parts.sphere(0f, 0f, 0f, 0f, 1)
        }
    }

    // ------------------------------------------------------------- 5 Ossuary Crawler
    val CRAWLER = object : CreatureModel {
        override val materials = arrayOf(m(0.85f, 0.8f, 0.68f), m(0.45f, 0.4f, 0.33f), m(1f, 0.7f, 0.25f, 2f))
        override val height = 1.2f
        override fun build(parts: Parts, a: AnimState) {
            val t = a.t; val z = dz(a)
            val y = 0.6f + sin(t * 3f) * 0.03f
            parts.ellipsoid(0f, y, z + 0.1f, 0.32f, 0.22f, 0.4f, 1, 0.1f)          // abdomen of fused bones
            parts.sphere(0f, y + 0.05f, z - 0.32f, 0.2f, 0, 0.08f)                  // a human skull as head
            parts.sphere(-0.07f, y + 0.08f, z - 0.5f, 0.045f, 2, 0f)
            parts.sphere(0.07f, y + 0.08f, z - 0.5f, 0.045f, 2, 0f)
            for (i in 0 until 4) for (s in listOf(-1f, 1f)) {
                val ph = i * 1.6f + (if (s > 0) PI.toFloat() else 0f)
                val lift = sin(t * 5f + ph).coerceAtLeast(0f) * 0.12f
                val kz = z - 0.2f + i * 0.17f
                val kneeX = s * (0.45f + i * 0.04f)
                parts.capsule(s * 0.2f, y, kz, kneeX, y + 0.35f + lift, kz - 0.05f, 0.035f, 0.03f, 0, 0.02f)
                parts.capsule(kneeX, y + 0.35f + lift, kz - 0.05f, s * (0.75f + i * 0.05f), lift * 0.3f, kz + 0.05f - a.attack * (if (i == 0) 0.5f else 0f), 0.03f, 0.012f, 0, 0.02f)
            }
        }
    }

    // ------------------------------------------------------------- 6 Ash Serpent
    val SERPENT = object : CreatureModel {
        override val materials = arrayOf(m(0.35f, 0.3f, 0.28f), m(1f, 0.45f, 0.15f, 1.8f), m(0.6f, 0.25f, 0.12f, 0.6f))
        override val height = 2.2f
        override fun build(parts: Parts, a: AnimState) {
            val t = a.t; val z = dz(a)
            val segs = 16
            var hx = 0f; var hy = 0f; var hz = 0f
            for (i in 0 until segs) {
                val f = i / (segs - 1f)
                val coil = (1 - f)
                val x = sin(f * 7f + t * 1.6f) * 0.45f * coil
                val y = 0.15f + f * 1.75f + sin(t * 1.2f + f * 3f) * 0.05f
                val zz = z + cos(f * 7f + t * 1.6f) * 0.35f * coil - f * a.attack * 0.6f
                val r = 0.2f - f * 0.08f
                parts.sphere(x, y, zz, r, if (i % 3 == 0) 2 else 0, 0.12f)
                hx = x; hy = y; hz = zz
            }
            // head with gaping jaw
            parts.ellipsoid(hx, hy + 0.12f, hz - 0.15f, 0.17f, 0.12f, 0.24f, 0, 0.08f)
            val open = 0.06f + a.attack * 0.12f + sin(t * 2f) * 0.02f
            parts.ellipsoid(hx, hy - open, hz - 0.18f, 0.13f, 0.05f, 0.2f, 0, 0.04f)
            parts.sphere(hx - 0.08f, hy + 0.2f, hz - 0.3f, 0.035f, 1, 0f)
            parts.sphere(hx + 0.08f, hy + 0.2f, hz - 0.3f, 0.035f, 1, 0f)
        }
    }

    // ------------------------------------------------------------- 7 Cinder Pilgrim
    val PILGRIM = object : CreatureModel {
        override val materials = arrayOf(m(0.28f, 0.24f, 0.22f), m(1f, 0.5f, 0.15f, 2.2f), m(0.45f, 0.4f, 0.35f), m(0.08f, 0.06f, 0.05f))
        override val height = 2f
        override fun build(parts: Parts, a: AnimState) {
            val t = a.t; val z = dz(a)
            val sway = sin(t * 1.1f) * 0.04f
            parts.capsule(0f, 0.05f, z, sway, 1.45f, z, 0.42f, 0.18f, 0, 0.2f)           // robe
            parts.sphere(sway, 1.62f, z, 0.2f, 0, 0.12f)                                   // hood
            parts.ellipsoid(sway, 1.6f, z - 0.15f, 0.12f, 0.14f, 0.06f, 3, 0.05f)          // dark face void
            parts.sphere(sway - 0.05f, 1.63f, z - 0.2f, 0.03f, 1, 0f)
            parts.sphere(sway + 0.05f, 1.63f, z - 0.2f, 0.03f, 1, 0f)
            // staff and swinging censer
            parts.capsule(0.42f, 0f, z - 0.1f, 0.4f, 2.0f, z - 0.1f, 0.03f, 0.025f, 2, 0f)
            parts.capsule(0.22f, 1.2f, z, 0.4f, 1.35f, z - 0.1f, 0.06f, 0.05f, 0, 0.1f)
            val sw = sin(t * 2f) * 0.6f + a.attack * 1.2f
            val cx = 0.4f + sin(sw) * 0.45f
            val cy = 2.0f - cos(sw) * 0.45f
            parts.capsule(0.4f, 2.0f, z - 0.1f, cx, cy, z - 0.15f, 0.008f, 0.008f, 2, 0f)
            parts.sphere(cx, cy, z - 0.15f, 0.09f, 1, 0f)
        }
    }

    // ------------------------------------------------------------- 8 Weeping Saint
    val SAINT = object : CreatureModel {
        override val materials = arrayOf(m(0.62f, 0.62f, 0.6f), m(0.08f, 0.08f, 0.1f), m(0.9f, 0.85f, 0.6f, 1.2f), m(0.45f, 0.45f, 0.44f))
        override val height = 2.2f
        override fun build(parts: Parts, a: AnimState) {
            val t = a.t; val z = dz(a) * 0.4f
            parts.box(0f, 0.15f, z, 0.45f, 0.15f, 0.4f, 0.02f, 3)                       // plinth
            parts.capsule(0f, 0.3f, z, 0f, 1.5f, z, 0.36f, 0.24f, 0, 0.15f)             // draped body
            parts.sphere(0f, 1.72f, z, 0.19f, 0, 0.1f)
            parts.ellipsoid(-0.07f, 1.74f, z - 0.16f, 0.04f, 0.05f, 0.03f, 1, 0f)        // hollow eyes
            parts.ellipsoid(0.07f, 1.74f, z - 0.16f, 0.04f, 0.05f, 0.03f, 1, 0f)
            // tears: dark streaks as thin capsules
            parts.capsule(-0.07f, 1.7f, z - 0.17f, -0.08f, 1.5f, z - 0.17f, 0.012f, 0.008f, 1, 0f)
            parts.capsule(0.07f, 1.7f, z - 0.17f, 0.08f, 1.5f, z - 0.17f, 0.012f, 0.008f, 1, 0f)
            // praying hands that part to strike
            val open = a.attack * 0.4f
            parts.capsule(-0.2f, 1.3f, z - 0.1f, -0.03f - open, 1.25f, z - 0.32f - a.attack * 0.4f, 0.06f, 0.05f, 0, 0.08f)
            parts.capsule(0.2f, 1.3f, z - 0.1f, 0.03f + open, 1.25f, z - 0.32f - a.attack * 0.4f, 0.06f, 0.05f, 0, 0.08f)
            parts.torus(0f, 2.0f + sin(t) * 0.02f, z + 0.1f, 0.24f, 0.018f, 2, 0f)         // halo
        }
    }

    // ------------------------------------------------------------- 9 Choir Wraith (flowing hair)
    val WRAITH = object : CreatureModel {
        override val materials = arrayOf(m(0.72f, 0.76f, 0.85f, 0.15f), m(0.45f, 0.5f, 0.62f, 0.1f), m(0.7f, 0.9f, 1f, 2f), m(0.05f, 0.05f, 0.08f))
        override val height = 2.2f
        override fun build(parts: Parts, a: AnimState) {
            val t = a.t; val z = dz(a)
            val y = 1.15f + sin(t * 1.4f) * 0.1f
            parts.capsule(0f, y - 0.1f, z, 0f, y + 0.55f, z, 0.2f, 0.16f, 0, 0.15f)          // torso
            parts.sphere(0f, y + 0.78f, z, 0.17f, 0, 0.08f)                                   // head
            val mouth = 0.04f + sin(t * 3f) * 0.015f + a.attack * 0.05f
            parts.ellipsoid(0f, y + 0.7f, z - 0.15f, 0.04f, mouth, 0.03f, 3, 0f)              // singing mouth
            parts.sphere(-0.06f, y + 0.82f, z - 0.15f, 0.025f, 2, 0f)
            parts.sphere(0.06f, y + 0.82f, z - 0.15f, 0.025f, 2, 0f)
            // arms spread wide
            parts.strand(-0.18f, y + 0.45f, z, -1f, -0.3f, -0.3f - a.attack, 0.7f, 2, 0.05f, 0.03f, t, 0f, 0.05f, 0)
            parts.strand(0.18f, y + 0.45f, z, 1f, -0.3f, -0.3f - a.attack, 0.7f, 2, 0.05f, 0.03f, t, 2f, 0.05f, 0)
            // tattered robe trailing into nothing
            for (i in 0 until 7) {
                val ang = (i / 7f) * 2f * PI.toFloat()
                parts.strand(cos(ang) * 0.17f, y - 0.1f, z + sin(ang) * 0.15f, cos(ang) * 0.2f, -1f, sin(ang) * 0.2f + 0.2f,
                    0.8f, 3, 0.07f, 0.015f, t, i * 1.1f, 0.12f, 1, 0.05f)
            }
            // long flowing hair streaming back and up in a phantom wind
            for (i in 0 until 16) {
                val ang = (i / 16f - 0.5f) * 3f
                parts.strand(sin(ang) * 0.15f, y + 0.85f + cos(ang) * 0.05f, z + 0.05f, sin(ang) * 0.5f, 0.2f + (i % 3) * 0.15f, 1f,
                    1.0f + (i % 5) * 0.14f, 5, 0.028f, 0.006f, t * 1.4f, i * 0.7f, 0.18f, 1, 0.015f)
            }
        }
    }

    val SPECIES: Array<CreatureModel> = arrayOf(WRETCH, MOTH, TALLOW, LANTERN, HOUND, CRAWLER, SERPENT, PILGRIM, SAINT, WRAITH)

    // =================================================================== bosses
    // 0 The Salt Bishop
    val SALT_BISHOP = object : CreatureModel {
        override val materials = arrayOf(m(0.85f, 0.87f, 0.9f), m(0.55f, 0.6f, 0.68f), m(0.6f, 0.9f, 1f, 2f), m(0.25f, 0.27f, 0.3f), m(0.9f, 0.85f, 0.6f, 0.8f))
        override val height = 3f
        override fun build(parts: Parts, a: AnimState) {
            val t = a.t; val z = dz(a) * 0.6f
            parts.capsule(0f, 0.05f, z, 0f, 1.9f, z, 0.62f, 0.3f, 3, 0.25f)               // vestments
            parts.sphere(0f, 2.15f, z, 0.24f, 0, 0.1f)
            parts.capsule(0f, 2.3f, z, 0f, 2.95f, z, 0.22f, 0.05f, 4, 0.04f)              // mitre
            parts.sphere(-0.08f, 2.18f, z - 0.2f, 0.04f, 2, 0f)
            parts.sphere(0.08f, 2.18f, z - 0.2f, 0.04f, 2, 0f)
            // salt crystals bursting from shoulders and back
            for (i in 0 until 9) {
                val ang = i * 0.7f - 2.8f
                val len = 0.4f + (i % 3) * 0.2f + sin(t * 0.7f + i) * 0.03f
                parts.capsule(sin(ang) * 0.35f, 1.7f, z + 0.1f, sin(ang) * (0.35f + len), 1.7f + cos(ang * 0.5f) * len, z + 0.3f, 0.07f, 0.005f, 0, 0.03f)
            }
            // crozier
            val raise = a.attack * 0.6f + a.cast * 0.4f
            parts.capsule(0.75f, 0f + raise, z - 0.2f, 0.75f, 2.8f + raise, z - 0.2f, 0.04f, 0.04f, 4, 0f)
            parts.torus(0.6f, 2.85f + raise, z - 0.2f, 0.15f, 0.035f, 4, 0f)
            parts.capsule(0.35f, 1.6f, z, 0.72f, 1.7f + raise, z - 0.2f, 0.09f, 0.07f, 3, 0.1f)
            parts.sphere(0f, 1.2f, z - 0.35f, 0.08f + a.cast * 0.08f, 2, 0f)                   // brine heart
        }
    }

    // 1 The Wax Widow
    val WAX_WIDOW = object : CreatureModel {
        override val materials = arrayOf(m(0.95f, 0.88f, 0.7f), m(0.15f, 0.12f, 0.12f), m(1f, 0.55f, 0.2f, 2.2f), m(0.85f, 0.75f, 0.55f))
        override val height = 3.1f
        override fun build(parts: Parts, a: AnimState) {
            val t = a.t; val z = dz(a) * 0.6f
            parts.capsule(0f, 0f, z, 0f, 2.3f, z, 0.5f, 0.28f, 0, 0.2f)                    // a body that is a candle
            parts.ellipsoid(0f, 0.08f, z, 0.9f, 0.15f, 0.85f, 3, 0.3f)
            parts.sphere(0f, 2.5f, z, 0.22f, 0, 0.12f)
            // black mourning veil hanging over the face, rippling
            for (i in 0 until 12) {
                val ang = (i / 12f - 0.5f) * 3.6f
                parts.strand(sin(ang) * 0.24f, 2.7f, z + cos(ang) * 0.24f - 0.05f, sin(ang) * 0.12f, -1f, -0.08f,
                    0.95f, 4, 0.04f, 0.03f, t * 0.6f, i * 0.8f, 0.05f, 1, 0.04f)
            }
            // many wax arms holding candles
            for (i in 0 until 6) {
                val s = if (i % 2 == 0) -1f else 1f
                val hy = 1.2f + (i / 2) * 0.4f
                val reach = a.attack * (if (i < 2) 0.6f else 0.2f)
                val ex = s * (0.75f + (i / 2) * 0.1f)
                val ey = hy + 0.3f + sin(t + i) * 0.06f
                parts.capsule(s * 0.35f, hy, z, ex, ey, z - 0.25f - reach, 0.07f, 0.05f, 0, 0.12f)
                parts.capsule(ex, ey, z - 0.25f - reach, ex, ey + 0.2f, z - 0.25f - reach, 0.04f, 0.04f, 3, 0.02f)
                val fl = 0.05f + sin(t * 13f + i) * 0.01f
                parts.ellipsoid(ex, ey + 0.3f, z - 0.25f - reach, fl, fl * 2.2f, fl, 2, 0f)
            }
            parts.ellipsoid(0f, 2.95f, z, 0.08f, 0.2f + sin(t * 9f) * 0.03f + a.cast * 0.15f, 0.08f, 2, 0f)
        }
    }

    // 2 The Antlered Grief
    val ANTLERED = object : CreatureModel {
        override val materials = arrayOf(m(0.85f, 0.82f, 0.72f), m(0.3f, 0.25f, 0.22f), m(0.9f, 0.3f, 0.2f, 2f), m(0.45f, 0.38f, 0.3f))
        override val height = 3.2f
        override fun build(parts: Parts, a: AnimState) {
            val t = a.t; val z = dz(a) * 0.6f
            val br = sin(t * 1.1f) * 0.04f
            parts.ellipsoid(0f, 1.45f + br, z + 0.1f, 0.65f, 0.7f, 0.5f, 1, 0.25f)           // massive shoulders under hide
            parts.capsule(-0.3f, 0.9f, z, -0.38f, 0f, z, 0.17f, 0.12f, 1, 0.1f)
            parts.capsule(0.3f, 0.9f, z, 0.38f, 0f, z, 0.17f, 0.12f, 1, 0.1f)
            val hy = 2.25f + br - a.attack * 0.3f
            val hz = z - 0.3f - a.attack * 0.4f
            parts.ellipsoid(0f, hy, hz, 0.2f, 0.22f, 0.3f, 0, 0.06f)                         // stag skull
            parts.capsule(0f, hy - 0.08f, hz - 0.15f, 0f, hy - 0.18f, hz - 0.45f, 0.09f, 0.05f, 0, 0.05f)
            parts.sphere(-0.09f, hy + 0.04f, hz - 0.2f, 0.04f, 2, 0f)
            parts.sphere(0.09f, hy + 0.04f, hz - 0.2f, 0.04f, 2, 0f)
            // branching antlers
            for (s in listOf(-1f, 1f)) {
                val bx = s * 0.15f; val by = hy + 0.15f
                val mx = s * 0.55f; val my = by + 0.5f
                parts.capsule(bx, by, hz, mx, my, hz + 0.1f, 0.05f, 0.035f, 0, 0.02f)
                val tx = s * 0.95f; val ty = my + 0.45f
                parts.capsule(mx, my, hz + 0.1f, tx, ty, hz + 0.15f, 0.035f, 0.015f, 0, 0.02f)
                for (k in 0 until 4) {
                    val f = 0.2f + k * 0.22f
                    val px = bx + (tx - bx) * f; val py = by + (ty - by) * f
                    parts.capsule(px, py, hz + 0.1f, px + s * 0.08f, py + 0.32f - k * 0.04f, hz + 0.05f, 0.025f, 0.008f, 0, 0.015f)
                }
            }
            // arms with long fingers
            for (s in listOf(-1f, 1f)) {
                val reach = a.attack * 0.7f
                parts.capsule(s * 0.6f, 1.75f, z, s * 0.85f, 1.0f, z - 0.3f - reach, 0.1f, 0.07f, 1, 0.08f)
                for (k in 0 until 3) parts.capsule(s * 0.85f, 1.0f, z - 0.3f - reach, s * (0.8f + k * 0.08f), 0.65f, z - 0.42f - reach, 0.025f, 0.01f, 0, 0.02f)
            }
            for (i in 0 until 8) parts.strand((i - 3.5f) * 0.12f, 1.2f, z - 0.35f, 0f, -1f, -0.1f, 0.6f, 3, 0.035f, 0.01f, t, i * 1.3f, 0.06f, 3, 0.03f)
        }
    }

    // 3 The Ash Choir
    val ASH_CHOIR = object : CreatureModel {
        override val materials = arrayOf(m(0.42f, 0.38f, 0.36f), m(1f, 0.5f, 0.15f, 2.4f), m(0.06f, 0.04f, 0.03f), m(0.6f, 0.25f, 0.1f, 0.7f))
        override val height = 3f
        override fun build(parts: Parts, a: AnimState) {
            val t = a.t; val z = dz(a) * 0.5f
            val cy = 1.6f
            parts.sphere(0f, cy, z, 0.32f + sin(t * 4f) * 0.03f + a.cast * 0.12f, 1, 0f)    // burning core
            for (i in 0 until 7) {
                val ang = t * 0.5f + i * (2 * PI.toFloat() / 7)
                val tilt = sin(t * 0.7f + i) * 0.3f
                val hx = cos(ang) * 0.95f
                val hz = z + sin(ang) * 0.6f - a.attack * 0.4f
                val hy = cy + tilt + sin(ang * 2f) * 0.25f
                parts.sphere(hx, hy, hz, 0.2f, 0, 0.06f)                                     // ashen heads
                val mo = 0.05f + (sin(t * 5f + i * 1.3f) * 0.5f + 0.5f) * 0.05f + a.attack * 0.04f
                parts.ellipsoid(hx - cos(ang) * 0.02f, hy - 0.05f, hz - 0.17f, 0.05f, mo, 0.04f, 2, 0f)
                parts.sphere(hx - 0.06f, hy + 0.05f, hz - 0.17f, 0.025f, 1, 0f)
                parts.sphere(hx + 0.06f, hy + 0.05f, hz - 0.17f, 0.025f, 1, 0f)
                // spinal cords linking each head to the core
                parts.capsule(hx * 0.95f, hy, hz, 0f, cy, z, 0.03f, 0.05f, 3, 0.05f)
            }
            for (i in 0 until 6) {
                val ph = (t * 0.3f + i / 6f) % 1f
                parts.sphere(sin(i * 2f + t) * 0.3f, cy - 0.4f - ph * 1.2f, z + cos(i * 2f) * 0.2f, 0.06f * (1 - ph), 3, 0.08f)
            }
        }
    }

    // 4 The Veiled Mother (enormous flowing hair-veil)
    val VEILED_MOTHER = object : CreatureModel {
        override val materials = arrayOf(m(0.82f, 0.8f, 0.86f, 0.1f), m(0.25f, 0.24f, 0.32f), m(0.9f, 0.95f, 1f, 2.4f), m(0.6f, 0.58f, 0.7f))
        override val height = 3.3f
        override fun build(parts: Parts, a: AnimState) {
            val t = a.t; val z = dz(a) * 0.5f
            val y = 0.25f + sin(t * 0.8f) * 0.06f
            parts.capsule(0f, y + 0.2f, z, 0f, y + 2.1f, z, 0.55f, 0.24f, 3, 0.25f)           // gown
            parts.sphere(0f, y + 2.4f, z, 0.21f, 0, 0.1f)
            // cradled light
            parts.sphere(0f, y + 1.55f, z - 0.42f, 0.13f + sin(t * 2f) * 0.02f + a.cast * 0.1f, 2, 0f)
            parts.capsule(-0.38f, y + 1.9f, z - 0.05f, -0.1f, y + 1.45f, z - 0.48f, 0.07f, 0.06f, 0, 0.1f)
            parts.capsule(0.38f, y + 1.9f, z - 0.05f, 0.1f, y + 1.45f, z - 0.48f, 0.07f, 0.06f, 0, 0.1f)
            // the veil: dozens of long hair-like strands pouring down and lifting in a wind
            for (i in 0 until 26) {
                val ang = (i / 26f) * 2f * PI.toFloat()
                val front = cos(ang)
                val lift = 0.25f + a.attack * 0.6f
                parts.strand(sin(ang) * 0.2f, y + 2.55f, z + front * 0.2f, sin(ang) * 0.35f, -1f + lift * (1 - front) * 0.4f, front * 0.15f + 0.15f,
                    2.0f + (i % 4) * 0.25f, 5, 0.03f, 0.008f, t, i * 0.61f, 0.22f, 1, 0.01f)
            }
        }
    }

    // 5 Saint Vesper, the Last Bellringer: the Bell itself
    val VESPER = object : CreatureModel {
        override val materials = arrayOf(m(0.55f, 0.45f, 0.3f, 0.05f), m(0.2f, 0.17f, 0.15f), m(1f, 0.85f, 0.5f, 2.5f), m(0.7f, 0.7f, 0.75f), m(0.85f, 0.82f, 0.8f))
        override val height = 3.6f
        override fun build(parts: Parts, a: AnimState) {
            val t = a.t; val z = dz(a) * 0.4f
            val swing = sin(t * 0.9f) * 0.18f + a.attack * 0.4f
            val pivotY = 3.4f
            // chains up into darkness
            parts.capsule(-0.3f, pivotY, z, -0.5f, pivotY + 1.5f, z, 0.03f, 0.03f, 3, 0f)
            parts.capsule(0.3f, pivotY, z, 0.5f, pivotY + 1.5f, z, 0.03f, 0.03f, 3, 0f)
            val bx = sin(swing) * 1.4f
            val by = pivotY - cos(swing) * 1.4f
            // bell: crown, waist, flared lip
            parts.sphere(bx * 0.4f, pivotY - 0.2f, z, 0.25f, 0, 0.15f)
            parts.ellipsoid(bx * 0.75f, by + 0.6f, z, 0.62f, 0.75f, 0.62f, 0, 0.2f)
            parts.capsule(bx, by + 0.3f, z, bx, by - 0.2f, z, 0.75f, 0.95f, 0, 0.15f)
            parts.torus(bx, by - 0.25f, z, 0.92f, 0.1f, 0, 0.1f)
            // the hanged ringer as the clapper, glowing heart
            val cx = bx * 1.1f
            parts.capsule(bx * 0.8f, by + 0.5f, z - 0.2f, cx, by - 0.55f, z - 0.6f, 0.02f, 0.02f, 3, 0f)
            parts.sphere(cx, by - 0.65f, z - 0.62f, 0.12f, 4, 0.05f)
            parts.capsule(cx, by - 0.75f, z - 0.62f, cx, by - 1.35f, z - 0.62f, 0.12f, 0.08f, 1, 0.08f)
            parts.sphere(cx, by - 0.95f, z - 0.72f, 0.06f + a.cast * 0.08f, 2, 0f)
            for (i in 0 until 8) parts.strand(cx + (i - 3.5f) * 0.03f, by - 0.6f, z - 0.6f, (i - 3.5f) * 0.1f, -1f, 0f, 0.7f, 3, 0.015f, 0.005f, t, i * 1.0f, 0.1f, 4, 0f)
        }
    }

    val BOSSES: Array<CreatureModel> = arrayOf(SALT_BISHOP, WAX_WIDOW, ANTLERED, ASH_CHOIR, VEILED_MOTHER, VESPER)
}
