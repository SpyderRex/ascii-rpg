package com.spyderrex.vespertine.engine

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

object Walls {
    const val STONE = 1; const val WOOD = 2; const val RUIN = 3; const val CATHEDRAL = 4
    const val CLIFF = 5; const val BONE = 6; const val TOWER = 7; const val THORN = 8
    const val GATE = 9; const val WAX = 10; const val SALT = 11; const val CRYPT = 12; const val ROOT = 13
}

object Floors {
    const val GRASS = 0; const val ASH = 1; const val MARSH = 2; const val PATH = 3; const val WATER = 4
    const val BONE = 5; const val SALT = 6; const val STONE = 7; const val WAX = 8; const val SEA = 9
    const val CRYPT = 10; const val PIT = 11; const val BLOOD = 12
}

class Building(val kind: Int, val x: Int, val y: Int, val w: Int, val h: Int, val door: Int = 2) {
    companion object { const val HOUSE = 1; const val TOWER = 2 }
}

/** Anything the 3D mesher can turn into a scene. */
interface MapData {
    val width: Int
    val height: Int
    val outdoor: Boolean
    fun wall(x: Int, y: Int): Int
    fun floor(x: Int, y: Int): Int
    fun prop(x: Int, y: Int): Int
    val buildings: List<Building>
    /** Terrain height at a world point (tile units). */
    fun ground(x: Float, z: Float): Float
    val seed: Int
}

class Chunk(val cx: Int, val cz: Int) {
    var terrain = FloatArray(0)
    var terrainVerts = 0
    val statics = InstanceSink(256)
    var grass = FloatArray(0)
    var grassCount = 0
    var version = 0
}

/** Builds GPU-ready geometry for a map, in 16x16-tile chunks. */
class WorldMesh(val map: MapData) {
    companion object { const val CS = 16; const val TERRAIN_FLOATS = 10; const val GRASS_FLOATS = 8 }

    val chunksX = (map.width + CS - 1) / CS
    val chunksZ = (map.height + CS - 1) / CS
    val chunks = Array(chunksX * chunksZ) { Chunk(it % chunksX, it / chunksX) }
    /** static lights: x,y,z,radius,r,g,b */
    val lights = ArrayList<FloatArray>()
    private val tmp = Parts(400)

    init {
        for (b in map.buildings) buildingLights(b)
        for (c in chunks) buildChunk(c)
    }

    fun chunkAt(tx: Int, tz: Int): Chunk? {
        if (tx < 0 || tz < 0 || tx >= map.width || tz >= map.height) return null
        return chunks[(tz / CS) * chunksX + tx / CS]
    }

    /** Rebuild the chunk holding a tile (after a wall opens, etc.). */
    fun rebuildAt(tx: Int, tz: Int) { chunkAt(tx, tz)?.let { buildChunk(it); it.version++ } }

    private fun floorColor(f: Int, out: FloatArray) {
        val c = when (f) {
            Floors.GRASS -> floatArrayOf(0.1f, 0.15f, 0.07f)
            Floors.MARSH -> floatArrayOf(0.1f, 0.12f, 0.08f)
            Floors.PATH -> floatArrayOf(0.27f, 0.23f, 0.17f)
            Floors.ASH -> floatArrayOf(0.2f, 0.19f, 0.18f)
            Floors.BONE -> floatArrayOf(0.4f, 0.36f, 0.28f)
            Floors.SALT -> floatArrayOf(0.5f, 0.51f, 0.53f)
            Floors.STONE -> floatArrayOf(0.23f, 0.22f, 0.24f)
            Floors.WAX -> floatArrayOf(0.45f, 0.35f, 0.22f)
            Floors.CRYPT -> floatArrayOf(0.17f, 0.16f, 0.17f)
            Floors.WATER -> floatArrayOf(0.05f, 0.08f, 0.1f)
            Floors.SEA -> floatArrayOf(0.02f, 0.035f, 0.06f)
            Floors.PIT -> floatArrayOf(0.01f, 0.01f, 0.01f)
            Floors.BLOOD -> floatArrayOf(0.25f, 0.04f, 0.03f)
            else -> floatArrayOf(0.2f, 0.2f, 0.2f)
        }
        out[0] = c[0]; out[1] = c[1]; out[2] = c[2]
    }

    private fun isWet(f: Int) = f == Floors.WATER || f == Floors.SEA || f == Floors.PIT

    private fun floorAt(x: Int, z: Int): Int {
        if (x < 0 || z < 0 || x >= map.width || z >= map.height) return if (map.outdoor) Floors.SEA else Floors.PIT
        return map.floor(x, z)
    }

    /** Height of a terrain grid point; corners touching water dip into it. */
    private fun vertexHeight(px: Float, pz: Float): Float {
        val ix = kotlin.math.floor(px).toInt(); val iz = kotlin.math.floor(pz).toInt()
        val fx = px - ix; val fz = pz - iz
        // neighbouring tiles that touch this point
        val xs = if (fx < 0.01f) intArrayOf(ix - 1, ix) else intArrayOf(ix)
        val zs = if (fz < 0.01f) intArrayOf(iz - 1, iz) else intArrayOf(iz)
        var wet = false
        for (x in xs) for (z in zs) if (isWet(floorAt(x, z))) wet = true
        val g = map.ground(px, pz)
        return if (wet) min(g, -0.35f) else g
    }

    private fun buildChunk(c: Chunk) {
        val x0 = c.cx * CS; val z0 = c.cz * CS
        val x1 = min(map.width, x0 + CS); val z1 = min(map.height, z0 + CS)
        val terr = ArrayList<Float>(CS * CS * 24 * TERRAIN_FLOATS)
        val col = FloatArray(3)
        fun vert(x: Float, z: Float, mat: Int, base: FloatArray, flatY: Float? = null) {
            val y = flatY ?: vertexHeight(x, z)
            val e = 0.15f
            val nx: Float; val ny: Float; val nz: Float
            if (flatY != null) { nx = 0f; ny = 1f; nz = 0f } else {
                val hl = vertexHeight(x - e, z); val hr = vertexHeight(x + e, z)
                val hd = vertexHeight(x, z - e); val hu = vertexHeight(x, z + e)
                val ax = hl - hr; val az = hd - hu
                val l = sqrt(ax * ax + 4 * e * e + az * az)
                nx = ax / l; ny = 2 * e / l; nz = az / l
            }
            val n = (0.85f + Noise.value(x * 1.7f, z * 1.7f, mat) * 0.3f) * 0.7f
            terr.add(x); terr.add(y); terr.add(z); terr.add(nx); terr.add(ny); terr.add(nz)
            terr.add(base[0] * n); terr.add(base[1] * n); terr.add(base[2] * n); terr.add(mat.toFloat())
        }
        for (tz in z0 until z1) for (tx in x0 until x1) {
            val f = map.floor(tx, tz)
            floorColor(f, col)
            val ground = if (isWet(f)) Floors.MARSH else f
            val gcol = FloatArray(3); floorColor(if (isWet(f)) (if (map.outdoor) Floors.MARSH else Floors.CRYPT) else f, gcol)
            // 2x2 sub-quads for smooth terrain
            for (sz in 0 until 2) for (sx in 0 until 2) {
                val ax = tx + sx * 0.5f; val az = tz + sz * 0.5f
                val bx = ax + 0.5f; val bz = az + 0.5f
                vert(ax, az, ground, gcol); vert(ax, bz, ground, gcol); vert(bx, az, ground, gcol)
                vert(bx, az, ground, gcol); vert(ax, bz, ground, gcol); vert(bx, bz, ground, gcol)
            }
            if (isWet(f)) {
                // flat water surface
                val wy = if (f == Floors.PIT) -0.6f else -0.12f
                val ax = tx.toFloat(); val az = tz.toFloat()
                vert(ax, az, f, col, wy); vert(ax, az + 1, f, col, wy); vert(ax + 1, az, f, col, wy)
                vert(ax + 1, az, f, col, wy); vert(ax, az + 1, f, col, wy); vert(ax + 1, az + 1, f, col, wy)
            }
        }
        c.terrain = terr.toFloatArray()
        c.terrainVerts = terr.size / TERRAIN_FLOATS

        // ---- static instances
        c.statics.clear()
        for (tz in z0 until z1) for (tx in x0 until x1) {
            val w = map.wall(tx, tz)
            if (w != 0 && !inBuilding(tx, tz)) wallInstances(c.statics, w, tx, tz)
            val p = map.prop(tx, tz)
            if (p != 0) {
                tmp.clear()
                val seed = tx * 73 + tz * 151 + map.seed
                PropModels.build(tmp, p, seed)
                val gx = tx + 0.5f + (Noise.hash(tx, tz, 3) - 0.5f) * 0.3f
                val gz = tz + 0.5f + (Noise.hash(tx, tz, 4) - 0.5f) * 0.3f
                val wind = if (p == Props.CYPRESS || p == Props.REED || p == Props.DEAD_TREE || p == Props.BUSH) 1f else 0f
                c.statics.emit(tmp, PropModels.materials, gx, map.ground(gx, gz), gz, Noise.hash(tx, tz, 5) * 6.28f, 1f, wind = wind)
            }
        }
        for (b in map.buildings) if (b.x >= x0 && b.x < x1 && b.y >= z0 && b.y < z1) buildingInstances(c.statics, b)

        // ---- grass
        val gl = ArrayList<Float>()
        if (map.outdoor) {
            for (tz in z0 until z1) for (tx in x0 until x1) {
                if (map.wall(tx, tz) != 0 || Props.blocks(map.prop(tx, tz)) && map.prop(tx, tz) != Props.GRAVE) continue
                val f = map.floor(tx, tz)
                val (count, colorIdx) = when (f) {
                    Floors.GRASS -> 18 to 0f; Floors.MARSH -> 7 to 1f; Floors.BONE -> 4 to 2f; Floors.ASH -> 3 to 3f
                    Floors.STONE -> 3 to 0f; Floors.PATH -> 2 to 0f; Floors.WAX -> 2 to 4f; Floors.SALT -> 1 to 2f
                    else -> 0 to 0f
                }
                for (i in 0 until count) {
                    val s = tx * 977 + tz * 131 + i * 17
                    val gx = tx + Noise.hash1(s); val gz = tz + Noise.hash1(s + 1)
                    if (isWet(floorAt(kotlin.math.floor(gx).toInt(), kotlin.math.floor(gz).toInt()))) continue
                    val tall = if (f == Floors.GRASS) 0.3f + Noise.value(gx * 0.4f, gz * 0.4f, 2) * 0.55f else 0.18f + Noise.hash1(s + 4) * 0.25f
                    gl.add(gx); gl.add(map.ground(gx, gz)); gl.add(gz); gl.add(tall * (0.6f + Noise.hash1(s + 2) * 0.6f))
                    gl.add(Noise.hash1(s + 3) * 6.283f); gl.add(Noise.hash1(s + 5) * 6.283f); gl.add(0.55f + Noise.hash1(s + 6) * 0.6f); gl.add(colorIdx)
                }
            }
        }
        c.grass = gl.toFloatArray()
        c.grassCount = gl.size / GRASS_FLOATS

        if (c.version == 0) for (tz in z0 until z1) for (tx in x0 until x1) {
            val p = map.prop(tx, tz)
            PropModels.light(p)?.let { l ->
                val gx = tx + 0.5f; val gz = tz + 0.5f
                lights.add(floatArrayOf(gx + l[0], map.ground(gx, gz) + l[1], gz + l[2], l[3], l[4], l[5], l[6]))
            }
            val w = map.wall(tx, tz)
            if (w == Walls.WAX && (tx + tz) % 3 == 0) lights.add(floatArrayOf(tx + 0.5f, 1.5f, tz + 0.5f, 3f, 1f, 0.6f, 0.25f))
        }
    }

    private fun inBuilding(x: Int, z: Int) = map.buildings.any { x >= it.x && x < it.x + it.w && z >= it.y && z < it.y + it.h }

    private fun wallInstances(s: InstanceSink, style: Int, x: Int, z: Int) {
        val cx = x + 0.5f; val cz = z + 0.5f
        val g = map.ground(cx, cz)
        val h1 = Noise.hash(x, z, 11)
        fun box(hgt: Float, r: Float, gC: Float, b: Float, tex: Int, y0: Float = 0f, half: Float = 0.5f, yaw: Float = 0f, pitch: Float = 0f, e: Float = 0f) =
            s.put(2, cx, g + y0 + hgt / 2, cz, 0f, half, hgt / 2, half, yaw, r, gC, b, e, pitch, 0f, tex, g)
        when (style) {
            Walls.STONE -> { box(1.7f, 0.36f, 0.35f, 0.36f, Tex.BRICK); if ((x + z) % 2 == 0) box(0.3f, 0.36f, 0.35f, 0.36f, Tex.BRICK, 1.7f, 0.22f) }
            Walls.WOOD -> box(1.3f, 0.42f, 0.28f, 0.16f, Tex.WOOD)
            Walls.RUIN -> {
                val hgt = 0.4f + h1 * 1.5f
                box(hgt, 0.3f, 0.31f, 0.28f, Tex.BRICK)
                if (h1 > 0.5f) s.put(0, cx + 0.3f, g + 0.1f, cz - 0.3f, 0f, 0.25f, 0.15f, 0.2f, h1 * 5, 0.3f, 0.3f, 0.28f, 0f, 0f, 0f, Tex.ROCK, g)
            }
            Walls.CATHEDRAL -> {
                box(3.4f, 0.27f, 0.26f, 0.3f, Tex.BRICK)
                if ((x * 7 + z * 3) % 4 == 0) {
                    val hue = Noise.hash(x, z, 9)
                    s.put(2, cx, g + 2f, cz, 0f, 0.52f, 0.6f, 0.18f, 0f, 0.6f + hue * 0.4f, 0.15f, 0.8f - hue * 0.4f, 1.4f, 0f, 0f, Tex.GLASS, g)
                    s.put(2, cx, g + 2f, cz, 0f, 0.18f, 0.6f, 0.52f, 0f, 0.6f + hue * 0.4f, 0.15f, 0.8f - hue * 0.4f, 1.4f, 0f, 0f, Tex.GLASS, g)
                }
            }
            Walls.CLIFF -> {
                val hgt = 1.2f + h1 * 1.6f
                box(hgt, 0.33f, 0.3f, 0.27f, Tex.ROCK, yaw = (h1 - 0.5f) * 0.4f, half = 0.55f)
                s.put(0, cx, g + hgt, cz, 0f, 0.5f, 0.3f + h1 * 0.3f, 0.48f, h1 * 6f, 0.32f, 0.3f, 0.27f, 0f, 0f, 0f, Tex.ROCK, g)
            }
            Walls.BONE -> {
                box(1.5f, 0.72f, 0.66f, 0.54f, Tex.BONE)
                for (k in 0 until 3) s.put(0, cx + (k - 1) * 0.3f, g + 1.6f, cz, 0f, 0.13f, 0.12f, 0.13f, 0f, 0.8f, 0.75f, 0.62f, 0f, 0f, 0f, Tex.BONE, g)
            }
            Walls.THORN -> for (k in 0 until 6) {
                val a = Noise.hash(x, z, k) * 6.28f
                s.put(1, cx + cos(a) * 0.4f, g, cz + sin(a) * 0.4f, 0.08f, cx - cos(a) * 0.3f, g + 1.5f * Noise.hash(z, x, k), cz - sin(a) * 0.3f, 0.02f,
                    0.2f, 0.14f, 0.12f, 0f, 0f, 0.3f, Tex.BARK, g)
            }
            Walls.GATE -> {
                for (k in 0 until 6) s.put(1, x + 0.1f + k * 0.16f, g, cz, 0.035f, x + 0.1f + k * 0.16f, g + 2.6f, cz, 0.03f, 0.3f, 0.29f, 0.32f, 0f, 0f, 0f, Tex.METAL, g)
                s.put(2, cx, g + 2.7f, cz, 0f, 0.6f, 0.12f, 0.12f, 0f, 0.3f, 0.29f, 0.32f, 0f, 0f, 0f, Tex.METAL, g)
                s.put(0, cx, g + 1.6f, cz - 0.1f, 0f, 0.12f, 0.12f, 0.05f, 0f, 1f, 0.8f, 0.4f, 1.8f, 0f, 0f, Tex.PLAIN, g)
            }
            Walls.WAX -> {
                box(1.2f + h1 * 0.4f, 0.85f, 0.74f, 0.54f, Tex.WAX)
                if ((x + z) % 3 == 0) s.put(0, cx, g + 1.45f + h1 * 0.4f, cz, 0f, 0.05f, 0.12f, 0.05f, 0f, 1f, 0.65f, 0.3f, 3f, 0f, 0f, Tex.PLAIN, g)
            }
            Walls.SALT -> for (k in 0 until 4) {
                val a = h1 * 6f + k * 1.6f
                val hgt = 0.8f + Noise.hash(x, z, k + 20) * 1.6f
                s.put(2, cx + cos(a) * 0.2f, g + hgt / 2, cz + sin(a) * 0.2f, 0f, 0.13f, hgt / 2, 0.13f, a, 0.72f, 0.75f, 0.8f, 0.15f, (Noise.hash(x, z, k) - 0.5f) * 0.5f, 0f, Tex.SALT, g)
            }
            Walls.TOWER -> box(4f, 0.18f, 0.17f, 0.2f, Tex.TOWER)
            Walls.CRYPT -> {
                box(2.4f, 0.3f, 0.28f, 0.3f, Tex.BRICK)
                if (h1 > 0.93f) s.put(2, cx, g + 1.5f, cz, 0f, 0.53f, 0.08f, 0.53f, 0f, 0.4f, 0.37f, 0.33f, 0f, 0f, 0f, Tex.BONE, g)
            }
            Walls.ROOT -> {
                box(2.2f, 0.18f, 0.14f, 0.12f, Tex.BARK)
                for (k in 0 until 3) {
                    val a = Noise.hash(x, z, k + 5) * 6.28f
                    s.put(1, cx + cos(a) * 0.5f, g + 2.2f, cz + sin(a) * 0.5f, 0.08f, cx + cos(a) * 0.6f, g, cz + sin(a) * 0.6f, 0.05f, 0.22f, 0.16f, 0.12f, 0f, 0f, 0f, Tex.BARK, g)
                }
            }
            else -> box(1.2f, 0.3f, 0.3f, 0.3f, Tex.ROCK)
        }
    }

    private fun buildingInstances(s: InstanceSink, b: Building) {
        val cx = b.x + b.w / 2f; val cz = b.y + b.h / 2f
        val g = map.ground(cx, cz)
        when (b.kind) {
            Building.HOUSE -> {
                val hw = b.w / 2f - 0.05f; val hd = b.h / 2f - 0.05f
                s.put(2, cx, g + 0.12f, cz, 0f, hw + 0.08f, 0.12f, hd + 0.08f, 0f, 0.3f, 0.29f, 0.3f, 0f, 0f, 0f, Tex.BRICK, g)
                s.put(2, cx, g + 0.95f, cz, 0f, hw, 0.75f, hd, 0f, 0.4f, 0.27f, 0.15f, 0f, 0f, 0f, Tex.WOOD, g)
                // pitched roof: two slabs meeting at the ridge (ridge along x)
                val pitch = 0.62f
                val slabHalf = (hd + 0.3f) / cos(pitch) / 2f
                val rise = (hd + 0.3f) * kotlin.math.tan(pitch) / 2f
                s.put(2, cx, g + 1.7f + rise, cz - (hd + 0.3f) / 2f, 0f, hw + 0.3f, 0.07f, slabHalf, 0f, 0.22f, 0.12f, 0.1f, 0f, -pitch, 0f, Tex.ROOF, g)
                s.put(2, cx, g + 1.7f + rise, cz + (hd + 0.3f) / 2f, 0f, hw + 0.3f, 0.07f, slabHalf, 0f, 0.22f, 0.12f, 0.1f, 0f, pitch, 0f, Tex.ROOF, g)
                // gables: stacked shrinking boxes
                for (k in 0 until 4) {
                    val hh = (hd + 0.05f) * (1f - k / 4f)
                    s.put(2, cx, g + 1.7f + k * rise * 0.5f + 0.1f, cz, 0f, hw, rise * 0.25f, hh, 0f, 0.38f, 0.25f, 0.14f, 0f, 0f, 0f, Tex.WOOD, g)
                }
                s.put(2, cx + hw * 0.5f, g + 2.4f + rise, cz + 0.3f, 0f, 0.14f, 0.45f, 0.14f, 0f, 0.3f, 0.28f, 0.28f, 0f, 0f, 0f, Tex.BRICK, g)
                // door and lit windows on the side facing the square
                val (dx, dz, yaw) = when (b.door) { 0 -> Triple(0f, -hd - 0.02f, 0f); 1 -> Triple(hw + 0.02f, 0f, (PI / 2).toFloat()); 2 -> Triple(0f, hd + 0.02f, 0f); else -> Triple(-hw - 0.02f, 0f, (PI / 2).toFloat()) }
                s.put(2, cx + dx, g + 0.65f, cz + dz, 0f, 0.28f, 0.5f, 0.04f, yaw, 0.18f, 0.1f, 0.06f, 0f, 0f, 0f, Tex.WOOD, g)
                for (sgn in listOf(-1f, 1f)) {
                    val wx = if (yaw == 0f) sgn * hw * 0.6f else 0f
                    val wz = if (yaw == 0f) 0f else sgn * hd * 0.6f
                    s.put(2, cx + dx * 1.01f + wx, g + 1.1f, cz + dz * 1.01f + wz, 0f, 0.2f, 0.2f, 0.03f, yaw, 1f, 0.62f, 0.28f, 1.6f, 0f, 0f, Tex.GLASS, g)
                }
            }
            Building.TOWER -> {
                val r = b.w / 2f
                s.put(1, cx, g - 0.2f, cz, r, cx, g + 10f, cz, r * 0.86f, 0.17f, 0.16f, 0.19f, 0f, 0f, 0f, Tex.TOWER, g)
                s.put(3, cx, g + 4f, cz, 0f, r * 0.95f, 0.18f, 0f, 0f, 0.2f, 0.19f, 0.22f, 0f, 0f, 0f, Tex.BRICK, g)
                s.put(3, cx, g + 8f, cz, 0f, r * 0.84f, 0.16f, 0f, 0f, 0.2f, 0.19f, 0.22f, 0f, 0f, 0f, Tex.BRICK, g)
                // bell chamber openings, faintly lit from within
                for (k in 0 until 4) {
                    val a = k * (PI / 2).toFloat() + 0.785f
                    s.put(2, cx + cos(a) * r * 0.83f, g + 9f, cz + sin(a) * r * 0.83f, 0f, 0.5f, 0.75f, 0.12f, a + (PI / 2).toFloat(), 0.25f, 0.2f, 0.32f, 0.6f, 0f, 0f, Tex.PLAIN, g)
                }
                s.put(1, cx, g + 10f, cz, r * 0.95f, cx, g + 15f, cz, 0.05f, 0.1f, 0.09f, 0.11f, 0f, 0f, 0f, Tex.ROOF, g)
                // buttresses
                for (k in 0 until 6) {
                    val a = k * (PI / 3).toFloat()
                    s.put(2, cx + cos(a) * r, g + 2f, cz + sin(a) * r, 0f, 0.4f, 2f, 0.3f, a, 0.19f, 0.18f, 0.21f, 0f, -0.15f, 0f, Tex.BRICK, g)
                }
                // the door, south
                s.put(2, cx, g + 1.1f, cz + r * 0.97f, 0f, 0.55f, 1.1f, 0.12f, 0f, 0.15f, 0.1f, 0.07f, 0f, 0f, 0f, Tex.WOOD, g)
                s.put(0, cx, g + 2.5f, cz + r * 0.98f, 0f, 0.15f, 0.15f, 0.06f, 0f, 0.8f, 0.7f, 1f, 1.5f, 0f, 0f, Tex.PLAIN, g)
            }
        }
    }

    private fun buildingLights(b: Building) {
        val cx = b.x + b.w / 2f; val cz = b.y + b.h / 2f
        when (b.kind) {
            Building.HOUSE -> {
                val hd = b.h / 2f; val hw = b.w / 2f
                val (dx, dz) = when (b.door) { 0 -> 0f to -hd - 0.6f; 1 -> hw + 0.6f to 0f; 2 -> 0f to hd + 0.6f; else -> -hw - 0.6f to 0f }
                lights.add(floatArrayOf(cx + dx, 1.2f, cz + dz, 3.5f, 1f, 0.6f, 0.28f))
            }
            Building.TOWER -> lights.add(floatArrayOf(cx, 2.5f, cz + b.h / 2f + 0.6f, 4f, 0.6f, 0.55f, 0.9f))
        }
    }

    /** Nearest static lights to a point (for the per-frame light list). */
    fun nearestLights(x: Float, z: Float, maxN: Int, out: MutableList<FloatArray>) {
        out.clear()
        val sorted = lights.sortedBy { (it[0] - x) * (it[0] - x) + (it[2] - z) * (it[2] - z) }
        for (l in sorted) { if (out.size >= maxN) break; out.add(l) }
    }

    @Suppress("unused")
    private fun clamp01(v: Float) = max(0f, min(1f, v))
}
