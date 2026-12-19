package com.spyderrex.vespertine.game

import com.spyderrex.vespertine.engine.Building
import com.spyderrex.vespertine.engine.Floors
import com.spyderrex.vespertine.engine.MapData
import com.spyderrex.vespertine.engine.Noise
import com.spyderrex.vespertine.engine.Props
import com.spyderrex.vespertine.engine.Walls
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt
import kotlin.random.Random

class Room(val x: Int, val y: Int, val w: Int, val h: Int) {
    val cx get() = x + w / 2
    val cy get() = y + h / 2
    fun contains(px: Int, py: Int) = px >= x && px < x + w && py >= y && py < y + h
    fun overlaps(o: Room, pad: Int) = x - pad < o.x + o.w && x + w + pad > o.x && y - pad < o.y + o.h && y + h + pad > o.y
}

/**
 * One floor of an Undercroft or of the Belfry.
 * floor 1..3; the last floor holds the Mourner (or Saint Vesper).
 */
class DungeonMap(override val seed: Int, val region: Region, val floorNo: Int, val belfry: Boolean) : MapData {
    override val width = if (belfry) 34 else 44
    override val height = if (belfry) 34 else 44
    override val outdoor = false
    override val buildings = emptyList<Building>()
    val walls = IntArray(width * height)
    val floors = IntArray(width * height)
    val props = IntArray(width * height)
    val rooms = mutableListOf<Room>()
    var entryX = 0; var entryY = 0
    var exitX = 0; var exitY = 0
    var doorX = -1; var doorY = -1
    var bossX = -1; var bossY = -1
    var shrineX = -1; var shrineY = -1
    private val rng = Random(seed)

    override fun wall(x: Int, y: Int) = walls[y * width + x]
    override fun floor(x: Int, y: Int) = floors[y * width + x]
    override fun prop(x: Int, y: Int) = props[y * width + x]
    override fun ground(x: Float, z: Float) = 0f

    fun inside(x: Int, y: Int) = x in 0 until width && y in 0 until height
    fun walkable(x: Int, y: Int): Boolean {
        if (!inside(x, y)) return false
        val i = y * width + x
        return walls[i] == 0 && !Props.blocks(props[i]) && floors[i] != Floors.WATER && floors[i] != Floors.PIT
    }

    private val wallStyle = if (belfry) Walls.TOWER else when (region) {
        Region.SALTGRAVE -> Walls.CRYPT; Region.CANDLEWOOD -> Walls.WAX; Region.OSSUARY -> Walls.BONE
        Region.ASHEN -> Walls.RUIN; Region.CATHEDRAL -> Walls.CATHEDRAL; else -> Walls.CRYPT
    }
    private val floorStyle = if (belfry) Floors.STONE else when (region) {
        Region.SALTGRAVE -> Floors.CRYPT; Region.CANDLEWOOD -> Floors.WAX; Region.OSSUARY -> Floors.BONE
        Region.ASHEN -> Floors.ASH; Region.CATHEDRAL -> Floors.STONE; else -> Floors.CRYPT
    }

    init { if (belfry) genBelfry() else genCrypt() }

    private fun genCrypt() {
        walls.fill(wallStyle)
        floors.fill(floorStyle)
        val last = floorNo == 3
        var tries = 0
        val want = if (last) 7 else 9
        while (rooms.size < want && tries++ < 600) {
            val big = last && rooms.size == want - 1
            val w = if (big) 13 else 5 + rng.nextInt(5)
            val h = if (big) 13 else 5 + rng.nextInt(5)
            val r = Room(2 + rng.nextInt(width - w - 4), 2 + rng.nextInt(height - h - 4), w, h)
            if (rooms.none { it.overlaps(r, 2) }) rooms.add(r)
        }
        // order rooms in a chain by nearest neighbour so the corridor makes a journey
        val ordered = mutableListOf(rooms.minByOrNull { it.cx + it.cy }!!)
        val rest = rooms.toMutableList(); rest.remove(ordered[0])
        // keep the big boss room (if any) last
        val bossRoom = if (last) rooms.maxByOrNull { it.w * it.h } else null
        bossRoom?.let { rest.remove(it) }
        while (rest.isNotEmpty()) {
            val cur = ordered.last()
            val nxt = rest.minByOrNull { abs(it.cx - cur.cx) + abs(it.cy - cur.cy) }!!
            ordered.add(nxt); rest.remove(nxt)
        }
        bossRoom?.let { ordered.add(it) }
        rooms.clear(); rooms.addAll(ordered)
        for (r in rooms) carveRoom(r)
        for (i in 0 until rooms.size - 2) corridor(rooms[i], rooms[i + 1])
        // a loop or two so it is not a straight line
        if (rooms.size > 5) corridor(rooms[1], rooms[rooms.size - 3])
        // the final corridor, with the sealed door where it enters the last room
        val a = rooms[rooms.size - 2]; val b = rooms.last()
        val path = corridor(a, b)
        val enter = path.firstOrNull { b.contains(it.first, it.second) }
        val idx = path.indexOf(enter)
        if (idx > 0) { doorX = path[idx - 1].first; doorY = path[idx - 1].second }

        val first = rooms.first()
        entryX = first.cx; entryY = first.cy
        if (last) {
            bossX = b.cx; bossY = b.cy - 2
            exitX = -1; exitY = -1
            // a ring of braziers in the Mourner's chamber
            for ((ox, oy) in listOf(-4 to -4, 4 to -4, -4 to 4, 4 to 4)) props[(b.cy + oy) * width + b.cx + ox] = Props.BRAZIER
            for ((ox, oy) in listOf(-5 to 0, 5 to 0)) props[(b.cy + oy) * width + b.cx + ox] = Props.PILLAR
        } else {
            exitX = b.cx; exitY = b.cy
        }
        // decorate rooms by theme
        for ((ri, r) in rooms.withIndex()) {
            if (ri == rooms.size - 1 && last) continue
            props[(r.y + 1) * width + r.x + 1] = Props.BRAZIER
            if (r.w > 6) props[(r.y + r.h - 2) * width + r.x + r.w - 2] = Props.BRAZIER
            repeat(2 + rng.nextInt(3)) {
                val x = r.x + 1 + rng.nextInt(r.w - 2); val y = r.y + 1 + rng.nextInt(r.h - 2)
                if (abs(x - r.cx) + abs(y - r.cy) < 2) return@repeat
                props[y * width + x] = themeProp()
            }
            if (region == Region.SALTGRAVE && ri % 3 == 1) {
                for (x in r.x + 1 until r.x + r.w - 1) floors[(r.cy) * width + x] = Floors.WATER
                floors[r.cy * width + r.cx] = floorStyle
            }
        }
        // shrine in a middle room
        val mid = rooms[rooms.size / 2]
        shrineX = mid.x + 1; shrineY = mid.cy
        props[shrineY * width + shrineX] = 0
        clearSpot(entryX, entryY); if (exitX >= 0) clearSpot(exitX, exitY)
        if (bossX >= 0) clearSpot(bossX, bossY)
    }

    private fun themeProp(): Int = when (region) {
        Region.SALTGRAVE -> listOf(Props.COFFIN, Props.BONES, Props.CANDLES, Props.COFFIN)[rng.nextInt(4)]
        Region.CANDLEWOOD -> listOf(Props.CANDLES, Props.CANDLES, Props.MUSHROOM, Props.WAX_TREE)[rng.nextInt(4)]
        Region.OSSUARY -> listOf(Props.BONES, Props.BONES, Props.COFFIN, Props.RIB)[rng.nextInt(4)]
        Region.ASHEN -> listOf(Props.BONES, Props.ROCK, Props.BRAZIER, Props.CANDLES)[rng.nextInt(4)]
        else -> listOf(Props.STATUE, Props.PILLAR, Props.CANDLES, Props.COFFIN)[rng.nextInt(4)]
    }

    private fun clearSpot(x: Int, y: Int) {
        for (dy in -1..1) for (dx in -1..1) if (inside(x + dx, y + dy)) {
            val i = (y + dy) * width + x + dx
            if (Props.blocks(props[i])) props[i] = 0
            if (floors[i] == Floors.WATER) floors[i] = floorStyle
        }
    }

    private fun carveRoom(r: Room) {
        for (y in r.y until r.y + r.h) for (x in r.x until r.x + r.w) walls[y * width + x] = 0
    }

    private fun corridor(a: Room, b: Room): List<Pair<Int, Int>> {
        val path = mutableListOf<Pair<Int, Int>>()
        var x = a.cx; var y = a.cy
        val horizFirst = rng.nextBoolean()
        fun step(nx: Int, ny: Int) { x = nx; y = ny; walls[y * width + x] = 0; if (floors[y * width + x] == Floors.WATER) floors[y * width + x] = floorStyle; path.add(x to y) }
        if (horizFirst) {
            while (x != b.cx) step(x + Integer.signum(b.cx - x), y)
            while (y != b.cy) step(x, y + Integer.signum(b.cy - y))
        } else {
            while (y != b.cy) step(x, y + Integer.signum(b.cy - y))
            while (x != b.cx) step(x + Integer.signum(b.cx - x), y)
        }
        return path
    }

    /** The Belfry: concentric rings of the tower with a stair at the far side. */
    private fun genBelfry() {
        walls.fill(wallStyle)
        floors.fill(floorStyle)
        val c = width / 2
        for (y in 0 until height) for (x in 0 until width) {
            val d = sqrt(((x - c) * (x - c) + (y - c) * (y - c)).toFloat())
            if (d < 15f) walls[y * width + x] = 0
            if (floorNo < 3 && d in 6.5f..7.5f) walls[y * width + x] = Walls.CATHEDRAL
            if (floorNo < 3 && d < 3f) walls[y * width + x] = Walls.TOWER     // the bell-shaft
        }
        if (floorNo < 3) {
            // gaps in the inner ring, offset per floor so you have to walk around
            val gaps = if (floorNo == 1) listOf(c - 7 to c, c + 7 to c) else listOf(c to c - 7, c to c + 7)
            for ((gx, gy) in gaps) for (dy in -1..1) for (dx in -1..1) walls[(gy + dy) * width + gx + dx] = 0
            entryX = c; entryY = c + 13
            exitX = c; exitY = c - 13
            rooms.add(Room(c - 14, c - 14, 28, 28))
            for (k in 0 until 12) {
                val a = k / 12f * 6.283f
                val px = (c + kotlin.math.cos(a) * 11f).toInt(); val py = (c + kotlin.math.sin(a) * 11f).toInt()
                props[py * width + px] = if (k % 3 == 0) Props.BRAZIER else if (k % 3 == 1) Props.STATUE else Props.CANDLES
            }
        } else {
            entryX = c; entryY = c + 12
            bossX = c; bossY = c - 2
            for (k in 0 until 8) {
                val a = k / 8f * 6.283f
                props[((c + kotlin.math.sin(a) * 9f).toInt()) * width + (c + kotlin.math.cos(a) * 9f).toInt()] = if (k % 2 == 0) Props.BRAZIER else Props.PILLAR
            }
            rooms.add(Room(c - 14, c - 14, 28, 28))
        }
        clearSpot(entryX, entryY); if (exitX >= 0) clearSpot(exitX, exitY)
    }

    /** Random walkable tile in a room other than the first. */
    fun randomSpot(r: Random, avoid: (Int, Int) -> Boolean): Pair<Int, Int>? {
        repeat(200) {
            val room = if (rooms.size > 2) rooms[1 + r.nextInt(rooms.size - 2)] else rooms[0]
            val x = room.x + r.nextInt(room.w); val y = room.y + r.nextInt(room.h)
            if (walkable(x, y) && !avoid(x, y) && abs(x - entryX) + abs(y - entryY) > 5) return x to y
        }
        return null
    }

    @Suppress("unused")
    private fun near(a: Int, b: Int) = min(a, b)
    @Suppress("unused")
    private fun noise(x: Int, y: Int) = Noise.hash(x, y, seed)
}

fun dungeonName(r: Region, belfry: Boolean): String = if (belfry) "The Belfry" else when (r) {
    Region.SALTGRAVE -> "The Drowned Crypt"
    Region.CANDLEWOOD -> "The Chandlery Below"
    Region.OSSUARY -> "The Charnel Deep"
    Region.ASHEN -> "The Cinder Vaults"
    Region.CATHEDRAL -> "The Choir Crypt"
    Region.BELFRY -> "The Belfry"
}
