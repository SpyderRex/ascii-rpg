package com.spyderrex.vespertine.game

import com.spyderrex.vespertine.engine.Floors
import com.spyderrex.vespertine.engine.Noise
import com.spyderrex.vespertine.engine.RenderWorld
import com.spyderrex.vespertine.engine.Sprites
import com.spyderrex.vespertine.engine.Walls
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

class Village(val name: String, val x: Int, val y: Int, val region: Region)
class Lair(val boss: Int, val x: Int, val y: Int, val region: Region)

/** The island of Mourncairn. Deterministic from its seed. */
class World(val seed: Int) : RenderWorld {
    override val width = 96
    override val height = 96
    val cx = 48
    val cy = 48
    val walls = IntArray(width * height)
    val floors = IntArray(width * height)
    val regions = IntArray(width * height)
    /** static blocking props (sprite kind) — trees, graves, rocks... */
    val props = IntArray(width * height)
    val villages = mutableListOf<Village>()
    val lairs = mutableListOf<Lair>()
    var gateX = 0; var gateY = 0
    var startX = 0; var startY = 0
    private val rng = Random(seed)

    override fun wall(x: Int, y: Int) = walls[y * width + x]
    override fun floor(x: Int, y: Int) = floors[y * width + x]
    fun inside(x: Int, y: Int) = x in 0 until width && y in 0 until height
    fun regionAt(x: Int, y: Int): Region = Region.entries[regions[y * width + x]]

    fun walkable(x: Int, y: Int): Boolean {
        if (!inside(x, y)) return false
        val i = y * width + x
        if (walls[i] != 0 || props[i] != 0) return false
        val f = floors[i]
        return f != Floors.WATER && f != Floors.SEA
    }

    /** Sector angle -> region. Saltgrave sits south-west where you wake. */
    private fun sectorRegion(x: Int, y: Int): Region {
        val d = dist(x, y, cx, cy)
        if (d < 11f) return Region.BELFRY
        var a = atan2((y - cy).toFloat(), (x - cx).toFloat()) // -pi..pi, y grows south
        a += Noise.value(x * 0.12f, y * 0.12f, seed + 9) * 0.5f - 0.25f
        val order = arrayOf(Region.SALTGRAVE, Region.ASHEN, Region.OSSUARY, Region.CANDLEWOOD, Region.CATHEDRAL)
        // start at south-west (angle ~ 3pi/4) going counter-clockwise on screen
        var t = (a - (3 * PI / 4).toFloat()) / (2 * PI).toFloat()
        t -= kotlin.math.floor(t)
        return order[(t * 5).toInt().coerceIn(0, 4)]
    }

    private fun sectorCentreAngle(r: Region): Float {
        val idx = listOf(Region.SALTGRAVE, Region.ASHEN, Region.OSSUARY, Region.CANDLEWOOD, Region.CATHEDRAL).indexOf(r)
        return (3 * PI / 4).toFloat() + (idx + 0.5f) / 5f * (2 * PI).toFloat()
    }

    fun pointIn(r: Region, distance: Float, jitter: Float = 0f): Pair<Int, Int> {
        val a = sectorCentreAngle(r) + jitter
        return (cx + cos(a) * distance).roundToInt() to (cy + sin(a) * distance).roundToInt()
    }

    init { generate() }

    private fun generate() {
        // ---- island & regions & floors
        for (y in 0 until height) for (x in 0 until width) {
            val i = y * width + x
            val d = dist(x, y, cx, cy)
            val a = atan2((y - cy).toFloat(), (x - cx).toFloat())
            val coast = 41f + Noise.fbm(cos(a) * 2f + 5f, sin(a) * 2f + 5f, 3, seed) * 8f - 4f
            val r = sectorRegion(x, y)
            regions[i] = r.ordinal
            if (d > coast) { floors[i] = Floors.SEA; continue }
            val n = Noise.fbm(x * 0.09f, y * 0.09f, 3, seed + r.ordinal)
            floors[i] = if (n > 0.55f) r.floorB else r.floorA
            when (r) {
                Region.SALTGRAVE -> if (Noise.value(x * 0.18f, y * 0.18f, seed + 3) > 0.74f) floors[i] = Floors.WATER
                Region.ASHEN -> if (n > 0.6f) floors[i] = Floors.STONE
                else -> {}
            }
            if (d > coast - 1.5f) floors[i] = if (r == Region.SALTGRAVE) Floors.SALT else Floors.STONE
        }

        // ---- scattered terrain per region
        for (y in 1 until height - 1) for (x in 1 until width - 1) {
            val i = y * width + x
            if (floors[i] == Floors.SEA || floors[i] == Floors.WATER) continue
            val r = regionAt(x, y)
            if (r == Region.BELFRY) continue
            val cliff = Noise.fbm(x * 0.13f, y * 0.13f, 3, seed + 50)
            if (cliff > 0.66f) { walls[i] = if (r == Region.ASHEN || cliff > 0.7f) Walls.CLIFF else r.wall; continue }
            val h = Noise.hash(x, y, seed)
            when (r) {
                Region.SALTGRAVE -> when {
                    h < 0.035f -> props[i] = Sprites.GRAVE
                    h < 0.06f -> props[i] = Sprites.REED
                    h < 0.07f -> props[i] = Sprites.TREE_DEAD
                    h < 0.075f -> walls[i] = Walls.SALT
                }
                Region.CANDLEWOOD -> when {
                    h < 0.09f -> props[i] = Sprites.TREE_WAX
                    h < 0.13f -> props[i] = Sprites.TREE_DEAD
                    h < 0.135f -> walls[i] = Walls.WAX
                }
                Region.OSSUARY -> when {
                    h < 0.025f -> props[i] = Sprites.RIB
                    h < 0.06f -> props[i] = Sprites.GRAVE
                    h < 0.07f -> walls[i] = Walls.BONE
                }
                Region.ASHEN -> when {
                    h < 0.03f -> props[i] = Sprites.ROCK
                    h < 0.045f -> props[i] = Sprites.TREE_DEAD
                    h < 0.05f -> walls[i] = Walls.RUIN
                }
                Region.CATHEDRAL -> when {
                    h < 0.03f -> props[i] = Sprites.GRAVE
                    h < 0.045f -> props[i] = Sprites.TREE_DEAD
                    h < 0.05f -> props[i] = Sprites.ROCK
                }
                else -> {}
            }
        }
        // ruined naves on the Cathedral Shelf, ruins in the Ashen Steppe
        repeat(6) {
            val (px, py) = pointIn(Region.CATHEDRAL, 20f + rng.nextFloat() * 14f, rng.nextFloat() * 0.9f - 0.45f)
            nave(px, py, Walls.CATHEDRAL)
        }
        repeat(8) {
            val (px, py) = pointIn(Region.ASHEN, 16f + rng.nextFloat() * 20f, rng.nextFloat() * 1f - 0.5f)
            ruinBlock(px, py)
        }

        // ---- the Belfry: tower ring + outer wall with a sealed gate to the south
        for (y in cy - 11..cy + 11) for (x in cx - 11..cx + 11) {
            val d = dist(x, y, cx, cy)
            val i = y * width + x
            props[i] = 0
            if (d < 10.5f) { walls[i] = 0; floors[i] = Floors.STONE }
            if (d in 2.6f..3.9f) walls[i] = Walls.TOWER
            if (d in 8.6f..9.6f) walls[i] = Walls.STONE
        }
        // door into the tower from the south, gate in the outer wall
        for (y in cy + 2..cy + 4) walls[y * width + cx] = 0
        gateX = cx; gateY = cy + 9
        for (y in cy + 8..cy + 10) walls[y * width + cx] = 0
        walls[gateY * width + gateX] = Walls.GATE

        // ---- villages
        val vdefs = listOf(Triple("Lowmere", Region.SALTGRAVE, 27f), Triple("Candlewick", Region.CANDLEWOOD, 26f), Triple("Ossory", Region.OSSUARY, 27f))
        for ((name, r, d) in vdefs) {
            val (vx, vy) = pointIn(r, d)
            villages.add(Village(name, vx, vy, r))
            village(vx, vy)
        }
        // ---- boss lairs in each outer region + roads
        val outer = listOf(Region.SALTGRAVE, Region.CANDLEWOOD, Region.OSSUARY, Region.ASHEN, Region.CATHEDRAL)
        for (r in outer) {
            val (lx, ly) = pointIn(r, 35f, if (r == Region.SALTGRAVE) 0.5f else -0.3f)
            lairs.add(Lair(r.boss, lx, ly, r))
            lair(lx, ly, r)
        }
        // roads: every village to the gate, every lair to the nearest village or gate
        for (v in villages) road(v.x, v.y, gateX, gateY + 1)
        road(villages[0].x, villages[0].y, villages[1].x, villages[1].y)
        road(villages[1].x, villages[1].y, villages[2].x, villages[2].y)
        for (l in lairs) {
            val near = villages.minByOrNull { dist(it.x, it.y, l.x, l.y) }!!
            if (dist(near.x, near.y, l.x, l.y) < 26f) road(l.x, l.y + 3, near.x, near.y) else road(l.x, l.y + 3, gateX, gateY + 1)
        }
        // waking place: a grave outside Lowmere
        val low = villages[0]
        startX = low.x + 4; startY = low.y + 6
        clear(startX, startY, 1)
        props[(startY - 1) * width + startX] = Sprites.GRAVE
        ensureConnected()
    }

    private fun nave(px: Int, py: Int, style: Int) {
        val w = 3 + rng.nextInt(3); val h = 6 + rng.nextInt(4)
        for (y in py - h / 2..py + h / 2) for (x in px - w..px + w) {
            if (!inside(x, y)) continue
            val edge = x == px - w || x == px + w
            if (edge && rng.nextFloat() > 0.25f && (y + x) % 3 != 0) walls[y * width + x] = style
            if (!edge) { walls[y * width + x] = 0; props[y * width + x] = 0; floors[y * width + x] = Floors.STONE }
        }
    }

    private fun ruinBlock(px: Int, py: Int) {
        val s = 2 + rng.nextInt(3)
        for (y in py - s..py + s) for (x in px - s..px + s) {
            if (!inside(x, y)) continue
            val edge = x == px - s || x == px + s || y == py - s || y == py + s
            if (edge && rng.nextFloat() > 0.35f) walls[y * width + x] = Walls.RUIN
            else if (!edge) { walls[y * width + x] = 0; props[y * width + x] = 0; floors[y * width + x] = Floors.STONE }
        }
    }

    private fun clear(px: Int, py: Int, r: Int) {
        for (y in py - r..py + r) for (x in px - r..px + r) {
            if (!inside(x, y)) continue
            val i = y * width + x
            walls[i] = 0; props[i] = 0
            if (floors[i] == Floors.WATER || floors[i] == Floors.SEA) floors[i] = Floors.PATH
        }
    }

    private fun village(vx: Int, vy: Int) {
        clear(vx, vy, 7)
        for (y in vy - 6..vy + 6) for (x in vx - 6..vx + 6) {
            if (dist(x, y, vx, vy) < 6.5f) floors[y * width + x] = if (dist(x, y, vx, vy) < 2.5f) Floors.STONE else Floors.PATH
        }
        // houses around a little square, doors facing in
        val spots = listOf(-5 to -5, 3 to -5, -5 to 3, 3 to 3)
        for ((hx, hy) in spots) {
            for (y in 0..2) for (x in 0..2) walls[(vy + hy + y) * width + vx + hx + x] = Walls.WOOD
        }
    }

    private fun lair(lx: Int, ly: Int, r: Region) {
        clear(lx, ly, 4)
        for (y in ly - 4..ly + 4) for (x in lx - 4..lx + 4) {
            if (!inside(x, y)) continue
            val d = dist(x, y, lx, ly)
            val i = y * width + x
            floors[i] = r.floorB
            if (d in 3.4f..4.4f && !(abs(x - lx) <= 0 && y > ly)) walls[i] = if (r == Region.ASHEN) Walls.RUIN else r.wall
        }
        props[(ly - 2) * width + lx - 2] = Sprites.LAMP
        props[(ly - 2) * width + lx + 2] = Sprites.LAMP
    }

    private fun road(ax: Int, ay: Int, bx: Int, by: Int) {
        var x = ax.toFloat(); var y = ay.toFloat()
        val len = dist(ax, ay, bx, by)
        val steps = (len * 2).toInt().coerceAtLeast(1)
        for (s in 0..steps) {
            val f = s / steps.toFloat()
            val wob = sin(f * 9f + ax) * 2.2f * (1 - abs(f - 0.5f) * 2)
            x = ax + (bx - ax) * f + wob * ((by - ay) / max(len, 1f))
            y = ay + (by - ay) * f - wob * ((bx - ax) / max(len, 1f))
            val ix = x.roundToInt(); val iy = y.roundToInt()
            if (!inside(ix, iy)) continue
            val i = iy * width + ix
            if (walls[i] == Walls.TOWER || walls[i] == Walls.GATE) continue
            if (walls[i] == Walls.STONE && dist(ix, iy, cx, cy) < 10.5f) continue
            if (walls[i] == Walls.WOOD) continue
            walls[i] = 0; props[i] = 0
            if (floors[i] == Floors.WATER || floors[i] == Floors.SEA || floors[i] == Floors.MARSH || floors[i] == Floors.GRASS || floors[i] == Floors.ASH) floors[i] = Floors.PATH
        }
    }

    /** Flood fill from the start; carve a passage to anything important that is cut off. */
    fun reachable(): BooleanArray {
        val seen = BooleanArray(width * height)
        val q = ArrayDeque<Int>()
        q.add(startY * width + startX); seen[startY * width + startX] = true
        while (q.isNotEmpty()) {
            val i = q.removeFirst()
            val x = i % width; val y = i / width
            for ((dx, dy) in DIRS) {
                val nx = x + dx; val ny = y + dy
                if (!inside(nx, ny)) continue
                val j = ny * width + nx
                if (!seen[j] && (walkable(nx, ny) || walls[j] == Walls.GATE)) { seen[j] = true; q.add(j) }
            }
        }
        return seen
    }

    private fun ensureConnected() {
        val targets = villages.map { it.x to it.y } + lairs.map { it.x to it.y + 2 } + listOf(gateX to gateY + 1)
        repeat(3) {
            val seen = reachable()
            for ((tx, ty) in targets) if (!seen[ty * width + tx]) road(tx, ty, startX, startY)
        }
    }

    companion object {
        val DIRS = listOf(1 to 0, 0 to 1, -1 to 0, 0 to -1)
        fun dist(ax: Int, ay: Int, bx: Int, by: Int): Float {
            val dx = (ax - bx).toFloat(); val dy = (ay - by).toFloat()
            return sqrt(dx * dx + dy * dy)
        }
    }
}
