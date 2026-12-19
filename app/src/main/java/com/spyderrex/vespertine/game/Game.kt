package com.spyderrex.vespertine.game

import com.spyderrex.vespertine.engine.ActorKind
import com.spyderrex.vespertine.engine.ActorSnap
import com.spyderrex.vespertine.engine.MapData
import com.spyderrex.vespertine.engine.Props
import com.spyderrex.vespertine.engine.SceneSnap
import com.spyderrex.vespertine.engine.Walls
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

enum class EKind { NPC, MONSTER, BOSS, CHEST, CAIRN, STAIRS_DOWN, STAIRS_UP, DOOR, SHRINE }

class Entity(val id: Int, val kind: EKind, var x: Int, var y: Int, val seed: Int) {
    var species = -1
    var level = 1
    var boss = -1
    var npc = ""
    var name = ""
    var loot = mutableListOf<String>()
    var silver = 0
    var opened = false
    var alive = true
    var lore = 0
    var elite = false
    var warden = false
    var target = 0            // level key for stairs/doors
    var tx = 0; var ty = 0    // arrival position for stairs/doors
    var facing = 2
}

class Choice(val label: String, val action: () -> Unit)
class Dialogue(val speaker: String, val text: String, val choices: List<Choice>)

enum class QType { KILL, FLAG, COLLECT }

class QuestDef(
    val id: String, val title: String, val giver: String, val desc: String, val type: QType,
    val species: Int = -1, val flag: String = "", val item: String = "", val count: Int = 1,
    val silver: Int, val xp: Int, val reward: String, val needTongues: Int = 0,
)

val QUESTS = listOf(
    QuestDef("ring", "The Drowned Ring", "pell", "Pell's father was buried at sea with his wedding ring. The tide gave the coffin back to the marsh. Find the salt-crusted coffin on the Saltgrave shore and bring Pell the ring.",
        QType.FLAG, flag = "has_ring", silver = 40, xp = 30, reward = "ring"),
    QuestDef("wick", "A Name in Wax", "wick", "Sister Wick has forgotten her own name; it was poured into a Tallow Thing. Unmake four of them so she can find it in the puddles.",
        QType.KILL, species = 2, count = 4, silver = 90, xp = 80, reward = "wickname"),
    QuestDef("hounds", "The Hounds of Ossory", "hask", "Bone-Reeve Hask wants five Grave Hounds put back in the ground.",
        QType.KILL, species = 4, count = 5, silver = 160, xp = 140, reward = "reeve"),
    QuestDef("book", "The Inkwife's Secret", "tallow", "Grandmother Tallow lost a book in the Charnel Deep, long ago, before the Bell. It's on the second floor. She won't say what's in it.",
        QType.FLAG, flag = "has_book", silver = 0, xp = 200, reward = "", needTongues = 2),
    QuestDef("debt", "The Chandler's Debt", "venn", "Chandler Venn owes his dead brother Odo one hundred silver. Odo's ghost haunts a cairn deep in the Candlewood. Venn gives you the purse to carry.",
        QType.FLAG, flag = "debt_done", silver = 0, xp = 90, reward = ""),
    QuestDef("hymn", "A Choir of One", "cantor", "The Last Cantor's hymn was torn into three fragments and hidden in the Choir Crypt, one on each floor. Bring them back so the hymn can be sung once more.",
        QType.COLLECT, item = "fragment", count = 3, silver = 0, xp = 400, reward = "vestment"),
    QuestDef("forge", "Ember's Forge", "ember", "Ember the Hermit can forge a weapon that wants to ring, if you bring three Ash Hearts from the Cinder Pilgrims of the Steppe.",
        QType.COLLECT, item = "heart", count = 3, silver = 0, xp = 300, reward = "bellbreaker"),
)

/** One explorable place: the overworld, a dungeon floor, or the Belfry. */
class Level(val key: Int, val map: MapData, val name: String, val region: Region) {
    val entities = mutableListOf<Entity>()
    var entryX = 0; var entryY = 0
    fun walkable(x: Int, y: Int): Boolean = when (val m = map) {
        is World -> m.walkable(x, y)
        is DungeonMap -> m.walkable(x, y)
        else -> false
    }
}

class Game(val seed: Int = 1337) {
    val world = World(seed)
    val player = Player()
    private val rng = Random(seed * 7 + 1)
    val levels = HashMap<Int, Level>()
    var levelKey = 0
    val level get() = levels[levelKey]!!
    val entities get() = level.entities
    var px = world.startX
    var py = world.startY
    var facing = 0                     // 0 N, 1 E, 2 S, 3 W
    var turn = 0
    var restKey = 0
    var restX = world.startX
    var restY = world.startY
    val messages = ArrayDeque<String>()
    val questProgress = HashMap<String, Int>()     // missing = not started, -1 = done
    val flags = HashSet<String>()
    var battle: Battle? = null
    var battleEntity: Entity? = null
    var dialogue: Dialogue? = null
    var shop: List<String>? = null
    var shopName = ""
    var tollPulse = 0f
    var ending: String? = null
    var stepsSinceBattle = 0
    var version = 0
    var mapVersion = 0
    /** World direction the explore camera looks along; turned by the camera buttons, not by walking. */
    var camDir = 0
    var nextId = 1
    val playerId = 0
    var pendingMourner = -1
    private lateinit var reach: BooleanArray

    init {
        val ow = Level(0, world, "Mourncairn", Region.SALTGRAVE)
        levels[0] = ow
        populateOverworld(ow)
        player.fullHeal()
        player.add("tallow", 3)
        player.add("wine", 1)
        say("You claw your way out of a salt grave. Somewhere far off, a bell is waiting for dusk.")
    }

    fun say(s: String) {
        messages.addLast(s); while (messages.size > 40) messages.removeFirst()
        version++
    }

    // ================================================================= population
    private fun ent(lv: Level, kind: EKind, x: Int, y: Int) = Entity(nextId++, kind, x, y, rng.nextInt(1000)).also { lv.entities.add(it) }

    private fun npc(lv: Level, id: String, name: String, x: Int, y: Int, facing: Int = 2) {
        val e = ent(lv, EKind.NPC, x, y); e.npc = id; e.name = name; e.facing = facing
    }

    private fun populateOverworld(lv: Level) {
        reach = world.reachable()
        val v = world.villages
        npc(lv, "tallow", "Grandmother Tallow", v[0].x - 1, v[0].y - 1)
        npc(lv, "maudlin", "Maudlin, Innkeeper", v[0].x + 2, v[0].y - 1)
        npc(lv, "osk", "Brother Osk", v[0].x - 2, v[0].y + 2, 0)
        npc(lv, "pell", "Pell", v[0].x + 1, v[0].y + 2, 0)
        npc(lv, "venn", "Chandler Venn", v[1].x - 1, v[1].y - 1)
        npc(lv, "hollin", "Hollin, Innkeeper", v[1].x + 2, v[1].y)
        npc(lv, "wick", "Sister Wick", v[1].x, v[1].y + 2, 0)
        npc(lv, "marrow", "Marrow", v[2].x - 1, v[2].y - 1)
        npc(lv, "ossinn", "The Ossory Inn", v[2].x + 2, v[2].y)
        npc(lv, "hask", "Bone-Reeve Hask", v[2].x, v[2].y + 2, 0)
        val (ax, ay) = freeNear(lv, world.pointIn(Region.ASHEN, 24f, 0.25f))
        npc(lv, "ember", "Ember the Hermit", ax, ay)
        val (gx, gy) = freeNear(lv, world.pointIn(Region.CATHEDRAL, 22f, -0.2f))
        npc(lv, "cantor", "The Last Cantor", gx, gy)
        val (ox, oy) = freeNear(lv, world.pointIn(Region.CANDLEWOOD, 33f, 0.3f))
        npc(lv, "odo", "Odo's Ghost", ox, oy)
        val (rx, ry) = freeNear(lv, world.pointIn(Region.SALTGRAVE, 37f, -0.35f))
        val rc = ent(lv, EKind.CHEST, rx, ry); rc.loot.add("flag:has_ring"); rc.name = "a salt-crusted coffin"
        val (cx2, cy2) = freeNear(lv, rx + 1 to ry)
        ent(lv, EKind.CAIRN, cx2, cy2).lore = 0
        for (l in world.lairs) {
            val e = ent(lv, EKind.STAIRS_DOWN, l.x, l.y)
            e.target = dungeonKey(l.region, 1)
            e.name = dungeonName(l.region, false)
        }
        val d = ent(lv, EKind.DOOR, world.doorX, world.doorY)
        d.target = belfryKey(1); d.name = "The Belfry"; d.opened = false
        for (i in 1 until LORE_STONES.size) {
            val r = Region.entries[(i - 1) % 5]
            val (lx, ly) = freeNear(lv, world.pointIn(r, 15f + rng.nextFloat() * 18f, rng.nextFloat() - 0.5f))
            ent(lv, EKind.CAIRN, lx, ly).lore = i
        }
        var placed = 0; var tries = 0
        while (placed < 28 && tries++ < 4000) {
            val x = 3 + rng.nextInt(world.width - 6); val y = 3 + rng.nextInt(world.height - 6)
            if (!reach[y * world.width + x] || occupied(lv, x, y) || nearVillageAny(x, y, 8)) continue
            val r = world.regionAt(x, y)
            if (r == Region.BELFRY) continue
            val c = ent(lv, EKind.CHEST, x, y); c.name = "a chest"; fillChest(c, r.tier)
            placed++
        }
        for (r in Region.entries) {
            if (r == Region.BELFRY) continue
            tries = 0
            while (lv.entities.count { it.kind == EKind.MONSTER && world.regionAt(it.x, it.y) == r } < 11 && tries++ < 8000) spawnOverworld(lv, region = r)
        }
        lv.entryX = world.startX; lv.entryY = world.startY
    }

    fun dungeonKey(r: Region, floor: Int) = 100 + r.ordinal * 10 + floor
    fun belfryKey(floor: Int) = 200 + floor

    /** Builds (deterministically) and returns a level. */
    fun levelFor(key: Int): Level {
        levels[key]?.let { return it }
        val lv: Level
        if (key >= 200) {
            val f = key - 200
            val m = DungeonMap(seed * 31 + key, Region.BELFRY, f, true)
            lv = Level(key, m, "The Belfry, " + listOf("", "first", "second", "highest")[f] + " floor", Region.BELFRY)
            populateDungeon(lv, m, Region.BELFRY, f, true)
        } else {
            val r = Region.entries[(key - 100) / 10]
            val f = key % 10
            val m = DungeonMap(seed * 31 + key, r, f, false)
            lv = Level(key, m, "${dungeonName(r, false)}, floor $f", r)
            populateDungeon(lv, m, r, f, false)
        }
        levels[key] = lv
        return lv
    }

    private fun populateDungeon(lv: Level, m: DungeonMap, r: Region, floor: Int, belfry: Boolean) {
        // a private generator so a level is identical every time it is rebuilt
        val lr = Random(seed * 13 + lv.key)
        var lid = 100000 + lv.key * 1000
        fun dent(kind: EKind, x: Int, y: Int) = Entity(lid++, kind, x, y, lr.nextInt(1000)).also { lv.entities.add(it) }
        lv.entryX = m.entryX; lv.entryY = m.entryY + (if (belfry) -1 else 1)
        if (!lv.walkable(lv.entryX, lv.entryY)) { lv.entryX = m.entryX + 1; lv.entryY = m.entryY }
        val up = dent(EKind.STAIRS_UP, m.entryX, m.entryY)
        if (floor == 1) {
            if (belfry) { up.target = 0; up.tx = world.doorX; up.ty = world.doorY + 1 }
            else { val lair = world.lairs.first { it.region == r }; up.target = 0; up.tx = lair.x; up.ty = lair.y + 1 }
        } else { up.target = lv.key - 1; up.tx = -1; up.ty = -1 }
        up.name = "Up"
        if (m.exitX >= 0) {
            val dn = dent(EKind.STAIRS_DOWN, m.exitX, m.exitY)
            dn.target = lv.key + 1; dn.name = "Down"
        }
        val tier = if (belfry) 6 else r.tier
        if (m.doorX >= 0) {
            val d = dent(EKind.DOOR, m.doorX, m.doorY)
            d.name = "Sealed door"; d.target = -1; d.opened = false
        }
        fun taken(x: Int, y: Int) = lv.entities.any { it.alive && it.x == x && it.y == y } || (x == m.doorX && y == m.doorY)
        fun freeSpot(): Pair<Int, Int>? = m.randomSpot(lr) { x, y -> taken(x, y) }
        if (m.shrineX >= 0 && lv.walkable(m.shrineX, m.shrineY)) dent(EKind.SHRINE, m.shrineX, m.shrineY).name = "Shrine"
        val count = if (belfry) 10 else 8 + floor * 2
        repeat(count) {
            val p = freeSpot() ?: return@repeat
            val e = dent(EKind.MONSTER, p.first, p.second)
            e.species = r.species[lr.nextInt(r.species.size)]
            e.level = (tier - 1) * 3 + floor + lr.nextInt(2)
            e.name = SPECIES[e.species].name
            if (lr.nextFloat() < 0.12f + floor * 0.04f) { e.elite = true; e.name = "Grieving " + e.name }
        }
        if (m.doorX >= 0) {
            freeSpot()?.let { p ->
                val w = dent(EKind.MONSTER, p.first, p.second)
                w.species = r.species[lr.nextInt(r.species.size)]
                w.level = (tier - 1) * 3 + floor + 2
                w.elite = true; w.warden = true
                w.name = "Warden " + SPECIES[w.species].name
            }
        }
        repeat(3 + floor) {
            val p = freeSpot() ?: return@repeat
            val c = dent(EKind.CHEST, p.first, p.second)
            c.name = "a burial chest"
            c.silver = 10 + lr.nextInt(15) * tier
            c.loot.add(listOf("tallow", "wine", "salt", "oil", "shard", if (tier >= 3) "tallow2" else "tallow", if (tier >= 4) "wine2" else "wine")[lr.nextInt(7)])
            if (lr.nextFloat() < 0.45f) {
                val gear = ITEMS.values.filter { it.tier == min(5, tier + (floor - 1) / 2) && it.price > 0 && it.type != ItemType.CONSUMABLE }.sortedBy { it.id }
                if (gear.isNotEmpty()) c.loot.add(gear[lr.nextInt(gear.size)].id)
            }
        }
        fun special(loot: String, name: String) {
            val p = freeSpot() ?: return
            val c = dent(EKind.CHEST, p.first, p.second); c.loot.add(loot); c.name = name
        }
        if (r == Region.OSSUARY && floor == 2) special("flag:has_book", "a ribbon-tied box")
        if (r == Region.CATHEDRAL && !belfry) special("item:fragment", "a choir-stall reliquary")
        if (m.bossX >= 0) {
            val b = dent(EKind.BOSS, m.bossX, m.bossY)
            b.boss = if (belfry) 5 else r.boss
            b.name = BOSSES[b.boss].name
            b.facing = 2
        }
        freeSpot()?.let { p -> dent(EKind.CAIRN, p.first, p.second).lore = (lv.key + floor) % LORE_STONES.size }
    }

    private fun freeNear(lv: Level, p: Pair<Int, Int>): Pair<Int, Int> {
        val (x0, y0) = p
        for (r in 0..20) for (dy in -r..r) for (dx in -r..r) {
            val x = x0 + dx; val y = y0 + dy
            if (lv.walkable(x, y) && !occupied(lv, x, y) && (lv.key != 0 || reach[y * world.width + x])) return x to y
        }
        return x0 to y0
    }

    private fun nearVillage(x: Int, y: Int, r: Int) = levelKey == 0 && nearVillageAny(x, y, r)
    private fun nearVillageAny(x: Int, y: Int, r: Int) = world.villages.any { abs(it.x - x) <= r && abs(it.y - y) <= r }

    fun occupied(lv: Level, x: Int, y: Int) = lv.entities.any { it.alive && it.x == x && it.y == y }
    fun occupied(x: Int, y: Int) = occupied(level, x, y)

    private fun fillChest(c: Entity, tier: Int) {
        c.silver = 10 + rng.nextInt(15) * tier
        val consumables = mutableListOf("tallow", "tallow", "wine", "salt", "oil")
        if (tier >= 2) consumables.add("shard")
        if (tier >= 3) { consumables.add("tallow2"); consumables.add("wine") }
        if (tier >= 4) consumables.add("wine2")
        if (tier >= 5) consumables.add("tallow3")
        c.loot.add(consumables[rng.nextInt(consumables.size)])
        if (rng.nextFloat() < 0.4f) {
            val gear = ITEMS.values.filter { it.tier == tier && it.price > 0 && it.type != ItemType.CONSUMABLE }
            if (gear.isNotEmpty()) c.loot.add(gear[rng.nextInt(gear.size)].id)
        }
    }

    private fun spawnOverworld(lv: Level, nearPlayer: Boolean = false, region: Region? = null): Boolean {
        val x: Int; val y: Int
        if (nearPlayer) {
            x = px + rng.nextInt(25) - 12; y = py + rng.nextInt(25) - 12
            if (abs(x - px) + abs(y - py) < 7) return false
        } else { x = 3 + rng.nextInt(world.width - 6); y = 3 + rng.nextInt(world.height - 6) }
        if (!world.inside(x, y) || !reach[y * world.width + x] || occupied(lv, x, y) || nearVillageAny(x, y, 8)) return false
        if (abs(x - world.startX) + abs(y - world.startY) < 10) return false
        val r = world.regionAt(x, y)
        if (r == Region.BELFRY || (region != null && r != region)) return false
        val e = ent(lv, EKind.MONSTER, x, y)
        e.species = r.species[rng.nextInt(r.species.size)]
        e.level = (r.tier - 1) * 3 + 1 + rng.nextInt(3)
        e.name = SPECIES[e.species].name
        if (rng.nextFloat() < 0.06f) { e.elite = true; e.name = "Grieving " + e.name }
        return true
    }

    // ================================================================= time & light
    val dayLength = 240
    val timeOfDay get() = (turn + 40) % dayLength
    val isNight get() = level.map.outdoor && timeOfDay in 170 until 232

    fun timeName(): String = if (!level.map.outdoor) "Underground" else when (timeOfDay) {
        in 0 until 40 -> "Dawn"; in 40 until 140 -> "Day"; in 140 until 170 -> "Dusk"; in 170 until 232 -> "Night"; else -> "Before dawn"
    }

    fun regionHere(): Region = if (levelKey == 0) world.regionAt(px, py) else level.region
    fun placeName(): String = if (levelKey == 0) world.regionAt(px, py).title else level.name

    /** What the renderer draws. */
    fun snapshot(): SceneSnap {
        val actors = ArrayList<ActorSnap>(entities.size + 1)
        actors.add(ActorSnap(playerId, ActorKind.PLAYER, 0, px, py, yawFor(facing)))
        val inBattle = battleEntity
        for (e in entities) {
            if (!e.alive && e !== inBattle) continue
            val a = when (e.kind) {
                EKind.NPC -> ActorSnap(e.id, ActorKind.NPC, npcVariant(e), e.x, e.y, yawFor(e.facing), e.name, 0xE8C46A, questMarker(e.npc))
                EKind.MONSTER -> ActorSnap(e.id, ActorKind.MONSTER, SPECIES[e.species].model, e.x, e.y, yawFor(e.facing),
                    if (e.elite) e.name else "", 0xFF6A5A, elite = e.elite)
                EKind.BOSS -> ActorSnap(e.id, ActorKind.BOSS, BOSSES[e.boss].model, e.x, e.y, yawFor(e.facing), e.name, 0xC9A0FF)
                EKind.CHEST -> ActorSnap(e.id, ActorKind.CHEST, 0, e.x, e.y, (e.seed % 4) * (PI / 2).toFloat(), open = e.opened)
                EKind.STAIRS_DOWN -> ActorSnap(e.id, ActorKind.STAIRS_DOWN, 0, e.x, e.y, 0f, e.name, 0xB0A890)
                EKind.STAIRS_UP -> ActorSnap(e.id, ActorKind.STAIRS_UP, 0, e.x, e.y, 0f, e.name, 0xB0A890)
                EKind.DOOR -> ActorSnap(e.id, ActorKind.DOOR, 0, e.x, e.y, 0f, if (e.opened) "" else e.name, 0xB0A890, open = e.opened)
                EKind.SHRINE -> ActorSnap(e.id, ActorKind.SHRINE, 0, e.x, e.y, 0f, "Shrine", 0x9FC0FF)
                EKind.CAIRN -> ActorSnap(e.id, ActorKind.CAIRN, 0, e.x, e.y, 0f)
            }
            actors.add(a)
        }
        val t = timeOfDay
        val phase = ((t + 70) % dayLength) / dayLength.toFloat()
        val outdoor = level.map.outdoor
        val dusk = if (outdoor) when (t) { in 130 until 175 -> (1f - abs(t - 155) / 25f).coerceAtLeast(0f); in 0 until 30 -> (1f - t / 30f) * 0.5f; else -> 0f } else 0f
        val ash = if (!outdoor) 0f else when (regionHere()) { Region.ASHEN -> 0.9f; Region.CATHEDRAL, Region.BELFRY -> 0.3f; else -> 0.1f }
        return SceneSnap(levelKey * 1000 + mapVersion, level.map, actors, playerId, phase, dusk, ash, player.dread / 100f, tollPulse, inBattle?.id ?: -1, yawFor(camDir))
    }

    private fun npcVariant(e: Entity): Int = when (e.npc) {
        "cantor", "odo" -> 100
        else -> (e.npc.hashCode() and 0x7fffffff) % 12
    }

    fun yawFor(f: Int): Float = when (f) { 0 -> 0f; 1 -> (PI / 2).toFloat(); 2 -> PI.toFloat(); else -> (-PI / 2).toFloat() }

    // ================================================================= movement
    val dirX = intArrayOf(0, 1, 0, -1)
    val dirY = intArrayOf(-1, 0, 1, 0)

    /** Walk one tile in a world direction, facing it. Used by the stick, which is relative to the camera. */
    fun walk(dir: Int): Boolean {
        if (busy()) return false
        val d = ((dir % 4) + 4) % 4
        val turned = facing != d
        facing = d
        val moved = step(0)
        if (!moved && turned) version++
        return moved
    }

    fun rotateCam(delta: Int) { camDir = (camDir + delta + 4) % 4; version++ }

    fun turnLeft() { if (busy()) return; facing = (facing + 3) % 4; version++ }
    fun turnRight() { if (busy()) return; facing = (facing + 1) % 4; version++ }

    fun busy() = battle != null || dialogue != null || shop != null || ending != null || player.pendingPerks > 0 || pendingMourner >= 0

    /** rel: 0 forward, 1 right, 2 back, 3 left. Sidesteps turn you to face where you walk. */
    fun step(rel: Int): Boolean {
        if (busy()) return false
        facing = ((facing % 4) + 4) % 4
        val d = (facing + rel + 4) % 4
        if (rel == 1 || rel == 3) facing = d
        val nx = px + dirX[d]; val ny = py + dirY[d]
        val e = entityAt(nx, ny)
        if (e != null) {
            if (rel != 2) facing = d
            if (e.kind == EKind.STAIRS_DOWN || e.kind == EKind.STAIRS_UP || (e.kind == EKind.DOOR && e.opened)) { use(e); return true }
            bump(e); return false
        }
        if (!level.walkable(nx, ny)) {
            if (levelKey == 0 && world.inside(nx, ny) && world.wall(nx, ny) == Walls.GATE) gateBump()
            if (levelKey == 0 && world.inside(nx, ny) && world.prop(nx, ny) == Props.WELL) useWell()
            return false
        }
        px = nx; py = ny
        if (player.has(Perk.STITCH)) player.hp = min(player.maxHp, player.hp + 1)
        endTurn()
        return true
    }

    fun entityAt(x: Int, y: Int) = entities.firstOrNull { it.alive && it.x == x && it.y == y }
    fun facingEntity(): Entity? = entityAt(px + dirX[facing], py + dirY[facing])
    fun facingWell(): Boolean = levelKey == 0 && world.inside(px + dirX[facing], py + dirY[facing]) && world.prop(px + dirX[facing], py + dirY[facing]) == Props.WELL

    fun interact() {
        if (busy()) return
        val e = facingEntity()
        if (e != null) { bump(e); return }
        val fx = px + dirX[facing]; val fy = py + dirY[facing]
        if (levelKey == 0 && world.inside(fx, fy) && world.wall(fx, fy) == Walls.GATE) { gateBump(); return }
        if (facingWell()) { useWell(); return }
        say("Nothing there but the dark.")
    }

    private fun useWell() {
        val day = (turn + 40) / dayLength
        if (flags.contains("well$day")) { say("The well is dry until tomorrow."); return }
        flags.add("well$day")
        val h = player.maxHp / 3
        player.hp = min(player.maxHp, player.hp + h)
        player.dread = max(dreadFloor(), player.dread - 10)
        say("You drink from the well. The water tastes of rain that fell before the Bell. +$h HP.")
    }

    private fun gateBump() {
        if (player.tongueCount >= 5) {
            openGate()
            flags.add("gate")
            mapVersion++
            say("The five Tongues shiver in your pack. The Belfry gate swings open by itself, and so does the tower door.")
        } else say("The Belfry gate is sealed. Five keyholes shaped like tongues. You hold ${player.tongueCount}.")
    }

    private fun bump(e: Entity) {
        when (e.kind) {
            EKind.MONSTER -> startBattle(e)
            EKind.BOSS -> {
                val b = BOSSES[e.boss]
                dialogue = Dialogue(b.name, b.intro, listOf(Choice("Fight") { dialogue = null; startBattle(e) }, Choice("Not yet") { dialogue = null; version++ }))
                version++
            }
            EKind.CHEST -> openChest(e)
            EKind.NPC -> talk(e)
            EKind.CAIRN -> { dialogue = Dialogue("A cairn", LORE_STONES[e.lore], listOf(Choice("Leave it") { dialogue = null; version++ })); version++ }
            EKind.STAIRS_DOWN, EKind.STAIRS_UP -> use(e)
            EKind.DOOR -> if (e.opened) use(e) else doorBump(e)
            EKind.SHRINE -> shrine(e)
        }
    }

    private fun doorBump(e: Entity) {
        if (e.target == belfryKey(1)) { say("The Belfry door will not open while the outer gate is sealed."); return }
        if (flags.contains("key$levelKey")) {
            e.alive = false; e.opened = true
            say("The Grave Key turns. The seal breaks with a sound like a held breath let go.")
        } else {
            dialogue = Dialogue("Sealed door", "Iron bands, and a keyhole shaped like a tooth. Somewhere on this floor a Warden carries the Grave Key.", listOf(Choice("Leave it") { dialogue = null; version++ }))
        }
        version++
    }

    private fun shrine(e: Entity) {
        dialogue = Dialogue("Shrine", "A small shrine to a saint whose name has been chiselled away. The candle on it is still lit.\n\nPraying restores you, clears your Dread and saves your progress. If you fall, you will wake here.",
            listOf(Choice("Pray") {
                player.fullHeal(); player.dread = dreadFloor()
                restKey = levelKey; restX = e.x; restY = e.y + 1
                if (!level.walkable(restX, restY) || occupied(restX, restY)) { restX = px; restY = py }
                flags.add("save_request")
                dialogue = Dialogue("Shrine", "The candle flares. You feel remembered. (Saved)", listOf(Choice("Rise") { dialogue = null; version++ }))
                version++
            }, Choice("Leave") { dialogue = null; version++ }))
        version++
    }

    fun dreadFloor(): Int = player.grief.count { it } * 8

    /** Take stairs or a door to another level. */
    private fun use(e: Entity) {
        val key = e.target
        if (key < 0) return
        val dest = levelFor(key)
        val (ax, ay) = when {
            e.tx > 0 -> e.tx to e.ty
            key > levelKey -> dest.entryX to dest.entryY
            else -> {
                val dn = dest.entities.firstOrNull { it.kind == EKind.STAIRS_DOWN }
                if (dn != null) (dn.x to dn.y + 1) else (dest.entryX to dest.entryY)
            }
        }
        levelKey = key
        px = ax; py = ay
        if (!level.walkable(px, py) || occupied(px, py)) { val p = freeNear(level, px to py); px = p.first; py = p.second }
        facing = if (key == 0) 2 else 0
        stepsSinceBattle = -2
        mapVersion++
        say(if (key == 0) "You climb back into the open air of Mourncairn." else "You enter ${level.name}.")
        if (key != 0 && !flags.contains("seen$key")) {
            flags.add("seen$key")
            dialogue = Dialogue(level.name, levelIntro(key), listOf(Choice("Go on") { dialogue = null; version++ }))
        }
        version++
    }

    private fun levelIntro(key: Int): String {
        if (key >= 200) return when (key - 200) {
            1 -> "Inside, the Belfry is far larger than it looked. The walls are made of the same pale bone as the Bell. Somewhere above you, something enormous breathes in long, slow, iron breaths."
            2 -> "The second floor is a ring of saints carved into the stone, every one of them with its fingers in its ears."
            else -> "The top of the tower is open to the sky. The Bell hangs over a well of darkness, and inside it, swaying, is a woman."
        }
        val r = Region.entries[(key - 100) / 10]
        return when (key % 10) {
            1 -> when (r) {
                Region.SALTGRAVE -> "The Drowned Crypt. Coffins of the drowned, salted and stacked like bread in a bakery that never closes. Water seeps through the walls in long black tears."
                Region.CANDLEWOOD -> "The Chandlery Below, where the Candlewood's roots become wicks. The walls are soft and warm. Your footsteps leave dents in the floor."
                Region.OSSUARY -> "The Charnel Deep. Ten thousand soldiers were buried standing up, and some of them are still standing."
                Region.ASHEN -> "The Cinder Vaults beneath the forgotten city. The air shimmers. The ash down here is still hot."
                else -> "The Choir Crypt. You can hear singing, very faintly, from every direction at once."
            }
            2 -> "Deeper. The Hollows here are older, and they remember being something else. A sealed door bars the way down; its Warden walks these halls with the key."
            else -> "The deepest floor. The air is thick with grief, so thick you can taste it. The Mourner is close. Another Warden guards the last door."
        }
    }

    private fun openChest(e: Entity) {
        if (e.opened) { say("It is empty."); return }
        e.opened = true
        val got = mutableListOf<String>()
        if (e.silver > 0) {
            val s = if (player.has(Perk.ROBBER)) e.silver * 3 / 2 else e.silver
            player.silver += s; got.add("$s silver")
        }
        for (id in e.loot) {
            when {
                id.startsWith("flag:") -> { flags.add(id.substring(5)); got.add(when (id) { "flag:has_ring" -> "a cold iron ring"; "flag:has_book" -> "a book bound in grey leather"; else -> "something important" }) }
                id.startsWith("item:") -> { val it2 = id.substring(5); player.add(it2); got.add(if (it2 == "fragment") "a Hymn Fragment" else ITEMS[it2]?.name ?: it2) }
                else -> { player.add(id); got.add(ITEMS[id]?.name ?: id) }
            }
        }
        say("You open ${e.name}: ${got.joinToString(", ")}.")
    }

    // ================================================================= turns
    fun endTurn() {
        turn++
        stepsSinceBattle++
        if (tollPulse > 0f) tollPulse = max(0f, tollPulse - 0.25f)
        val dreadEvery = if (player.has(Perk.LANTERN)) 8 else 4
        val dark = isNight || !level.map.outdoor
        if (dark && turn % dreadEvery == 0) player.dread = min(100, player.dread + 1)
        if (!dark && turn % 10 == 0 && player.dread > dreadFloor() && player.dread < 50) player.dread--
        if (levelKey == 0 && timeOfDay == 160) toll()
        val hunters = mutableListOf<Entity>()
        for (e in entities) {
            if (!e.alive || e.kind != EKind.MONSTER) continue
            val dx = px - e.x; val dy = py - e.y
            val dist = abs(dx) + abs(dy)
            if (dist > 24) continue
            val sight = if (dark) 8 else 6
            if (dist <= sight && stepsSinceBattle > 2) {
                val tx = if (abs(dx) >= abs(dy)) Integer.signum(dx) else 0
                val ty = if (tx == 0) Integer.signum(dy) else 0
                if (!tryMove(e, tx, ty)) tryMove(e, if (tx == 0) Integer.signum(dx) else 0, if (tx == 0) 0 else Integer.signum(dy))
            } else if (rng.nextFloat() < 0.3f) {
                val d = rng.nextInt(4); tryMove(e, dirX[d], dirY[d])
            }
            if (abs(px - e.x) + abs(py - e.y) == 1 && stepsSinceBattle > 2) hunters.add(e)
        }
        if (levelKey == 0 && isNight && turn % 12 == 0 && entities.count { it.alive && it.kind == EKind.MONSTER } < 65) spawnOverworld(level, true)
        version++
        if (dialogue == null) hunters.firstOrNull()?.let { startBattle(it) }
    }

    private fun tryMove(e: Entity, dx: Int, dy: Int): Boolean {
        if (dx == 0 && dy == 0) return false
        val nx = e.x + dx; val ny = e.y + dy
        if (!level.walkable(nx, ny) || occupied(nx, ny) || (nx == px && ny == py) || nearVillage(nx, ny, 6)) return false
        e.x = nx; e.y = ny
        e.facing = when { dx > 0 -> 1; dx < 0 -> 3; dy > 0 -> 2; else -> 0 }
        return true
    }

    private fun toll() {
        tollPulse = 1f
        if (nearVillage(px, py, 6)) {
            say("THE BELL TOLLS. Behind the village shutters, people hold each other and wait for it to pass.")
            return
        }
        val lost = FORGETTINGS[(turn / dayLength + seed) % FORGETTINGS.size]
        dialogue = Dialogue("The Bell tolls", "Out of the dark comes the sound, and it goes through you like cold water.\n\n$lost\n\nIt reaches for you, too.", listOf(
            Choice("Cover your ears (lose 15% HP)") {
                player.hp = max(1, player.hp - player.maxHp * 15 / 100)
                dialogue = null; say("You press your hands to your head until it passes."); version++
            },
            Choice("Let it take something") {
                val consumables = player.inv.keys.filter { ITEMS[it]?.type == ItemType.CONSUMABLE }
                val msg = if (consumables.isNotEmpty()) {
                    val id = consumables[rng.nextInt(consumables.size)]; player.remove(id)
                    "When it passes, your pack is lighter. You cannot remember what you had: ${ITEMS[id]!!.name}."
                } else {
                    val s = min(player.silver, 25); player.silver -= s
                    "When it passes, $s silver is gone, and you cannot remember spending it."
                }
                dialogue = null; say(msg); version++
            },
            Choice("Listen to it (Dread +20, gain Echoes)") {
                player.dread = min(100, player.dread + 20)
                val lv = player.gainXp(20 + player.level * 6)
                dialogue = null; say("You listen. For a moment you hear everything it took from you, all at once."); lv.forEach { say(it) }; version++
            },
        ))
        version++
    }

    // ================================================================= battle
    fun startBattle(e: Entity) {
        val dreadMul = when { player.dread >= 80 -> 1.4f; player.dread >= 50 -> 1.2f; else -> 1f }
        facing = when { e.x > px -> 1; e.x < px -> 3; e.y > py -> 2; else -> 0 }
        e.facing = (facing + 2) % 4
        battle = if (e.kind == EKind.BOSS) {
            val b = BOSSES[e.boss]
            Battle(player, b.name, b.title, true, b.model, e.boss, 0, b.hp, b.atk, b.def, b.moves, b.xp, b.silver, e.boss + 1, dreadMul)
        } else {
            val s = SPECIES[e.species]
            val tier = e.level / 3 + 1
            Battle(player, e.name, (if (e.warden) "Warden, " else "") + "level ${e.level}" + (if (e.elite) ", grieving" else ""), false, s.model, -1, e.level,
                s.hp, s.atk, s.def, s.moves, if (e.elite) s.xp * 2 else s.xp, if (e.elite) s.silver * 2 else s.silver, tier, dreadMul, e.elite)
        }
        battleEntity = e
        say("${e.name} rises to meet you.")
        version++
    }

    fun finishBattle(): List<String> {
        val b = battle ?: return emptyList()
        val e = battleEntity
        val out = mutableListOf<String>()
        when (b.phase) {
            Battle.Phase.WON -> {
                val dreadBonus = when { player.dread >= 80 -> 1.5f; player.dread >= 50 -> 1.25f; else -> 1f }
                val hunter = if (player.has(Perk.HUNTER)) 1.2f else 1f
                val xp = (b.xp * (1f + (b.level - 1) * 0.05f) * dreadBonus * hunter).toInt()
                val silver = b.silver + (if (b.isBoss) 0 else rng.nextInt(b.silver + 1))
                player.silver += silver
                out.add("+$xp Echoes   +$silver silver")
                out.addAll(player.gainXp(xp))
                if (e != null) {
                    e.alive = false
                    if (e.kind == EKind.MONSTER) {
                        if (rng.nextFloat() < (if (e.elite) 0.8f else 0.3f)) {
                            val pool = listOf("tallow", "wine", "salt", "tallow", "oil") + (if (e.level > 8) listOf("tallow2", "shard") else emptyList())
                            val drop = pool[rng.nextInt(pool.size)]
                            player.add(drop); out.add("It leaves behind: ${ITEMS[drop]!!.name}")
                        }
                        if (e.species == 7 && (questProgress["forge"] ?: -2) >= 0 && rng.nextFloat() < 0.5f) { player.add("heart"); out.add("An Ash Heart smoulders in the cinders.") }
                        if (e.warden) { flags.add("key$levelKey"); out.add("The Warden leaves a Grave Key behind. The sealed door on this floor will open.") }
                        for (q in QUESTS) if (q.type == QType.KILL && q.species == e.species && (questProgress[q.id] ?: -2) >= 0) {
                            val p = questProgress[q.id]!! + 1
                            questProgress[q.id] = min(p, q.count)
                            if (p == q.count) out.add("Quest: ${q.title} — return to ${npcName(q.giver)}.")
                        }
                    }
                    if (e.kind == EKind.BOSS) {
                        val bd = BOSSES[e.boss]
                        out.add(bd.death)
                        if (e.boss < 5) {
                            player.tongues[e.boss] = true
                            out.add("You take the ${bd.tongue}. ${TONGUE_PERKS[e.boss]}")
                            out.add("Tongues: ${player.tongueCount} of 5.")
                            player.fullHeal()
                            pendingMourner = e.boss
                        } else {
                            ending = "choice"
                        }
                    }
                }
                stepsSinceBattle = 0
            }
            Battle.Phase.FLED -> { stepsSinceBattle = -2; player.dread = min(100, player.dread + 5) }
            Battle.Phase.LOST -> {
                val lost = player.silver / 2
                player.silver -= lost
                levelFor(restKey)
                levelKey = restKey; px = restX; py = restY
                mapVersion++
                player.fullHeal(); player.dread = dreadFloor()
                stepsSinceBattle = -3
                out.add("You are unremembered... and then, stubbornly, remembered again. You wake where you last rested.")
                if (lost > 0) out.add("$lost silver is gone, forgotten with you.")
            }
            else -> {}
        }
        battle = null; battleEntity = null
        out.forEach { say(it) }
        version++
        return out
    }

    /** After a Mourner falls: grant rest, or carry their grief. */
    fun mournerChoice(): Dialogue? {
        val i = pendingMourner
        if (i < 0) return null
        val b = BOSSES[i]
        return Dialogue(b.name, "${b.name} is still there, a little, at the edge of your sight. Not a monster now. Just someone who loved too hard to let go.\n\nYou can grant them rest. Or you can take their grief into yourself and carry it, so that what they loved is never forgotten.",
            listOf(
                Choice("Grant them rest (+1 perk, lighter heart)") {
                    player.mercy++; player.pendingPerks++
                    player.dread = max(dreadFloor(), player.dread - 30)
                    pendingMourner = -1; dialogue = null
                    say("${b.name} closes their eyes and is gone. The air is lighter.")
                    version++
                },
                Choice("Carry their grief (${GRIEF_BOONS[i].substringBefore(':')})") {
                    player.grief[i] = true
                    player.dread = max(player.dread, dreadFloor())
                    pendingMourner = -1; dialogue = null
                    say("You breathe in. ${b.name}'s grief settles in your chest like a stone in a well. ${GRIEF_BOONS[i]}")
                    version++
                },
            ))
    }

    // ================================================================= perks
    fun perkOptions(): List<Perk> {
        val r = Random(seed + player.level * 97 + player.perks.size * 13)
        return Perk.entries.filter { it !in player.perks }.shuffled(r).take(3)
    }

    fun choosePerk(p: Perk) {
        if (player.pendingPerks <= 0) return
        player.perks.add(p)
        player.pendingPerks--
        if (p == Perk.BLOOD) player.hp = player.maxHp
        say("A new mark on your skin: ${p.title}.")
        version++
    }

    // ================================================================= quests
    fun npcName(id: String) = levels[0]!!.entities.firstOrNull { it.npc == id }?.name ?: id

    fun questMarker(npc: String): Char {
        for (q in QUESTS.filter { it.giver == npc }) {
            val p = questProgress[q.id]
            if (p == null && player.tongueCount >= q.needTongues) return '!'
            if (p != null && p >= 0 && questReady(q) && q.id != "debt") return '?'
        }
        if (npc == "tallow" && player.tongueCount in 1..4 && !flags.contains("ink${player.tongueCount}")) return '?'
        if (npc == "venn" && questProgress["debt"] == 0 && (flags.contains("debt_paid") || flags.contains("debt_kept"))) return '?'
        if (npc == "odo" && flags.contains("venn_purse")) return '?'
        return ' '
    }

    private fun questReady(q: QuestDef): Boolean = when (q.type) {
        QType.KILL -> (questProgress[q.id] ?: 0) >= q.count
        QType.FLAG -> flags.contains(q.flag)
        QType.COLLECT -> (player.inv[q.item] ?: 0) >= q.count
    }

    fun questStatus(q: QuestDef): String {
        val p = questProgress[q.id] ?: return ""
        if (p == -1) return "done"
        return when (q.type) {
            QType.KILL -> if (p >= q.count) "return to ${npcName(q.giver)}" else "$p / ${q.count}"
            QType.FLAG -> if (q.id == "debt") (if (flags.contains("venn_purse")) "find Odo's ghost" else "return to Venn") else if (flags.contains(q.flag)) "return to ${npcName(q.giver)}" else "find it"
            QType.COLLECT -> "${player.inv[q.item] ?: 0} / ${q.count}"
        }
    }

    private fun questChoices(giver: String): List<Choice> {
        val list = mutableListOf<Choice>()
        for (q in QUESTS.filter { it.giver == giver }) {
            val p = questProgress[q.id]
            if (p == null && player.tongueCount >= q.needTongues) list.add(Choice("Ask about work") {
                questProgress[q.id] = 0
                if (q.id == "debt") flags.add("venn_purse")
                dialogue = Dialogue(npcName(giver), q.desc, listOf(Choice("Nod") { dialogue = null; say("New quest: ${q.title}"); version++ }))
                version++
            })
            else if (p != null && p >= 0 && questReady(q) && q.id != "debt") list.add(Choice("Hand it over") { completeQuest(q) })
        }
        return list
    }

    private fun completeQuest(q: QuestDef) {
        questProgress[q.id] = -1
        if (q.type == QType.FLAG && q.flag.startsWith("has_")) flags.remove(q.flag)
        if (q.type == QType.COLLECT) repeat(q.count) { player.remove(q.item) }
        player.silver += q.silver
        if (q.reward.isNotEmpty()) player.add(q.reward)
        val lv = player.gainXp(q.xp)
        val extra = when (q.id) {
            "book" -> {
                player.skills.add(SkillId.REMEMBER)
                "She opens the book with shaking hands. The pages are full of names, hundreds of them, in her own writing.\n\n\"I was his wife. The last Bellwright. He made the Bell, and at the end he made you, out of what it couldn't take. I wrote down everyone I could before it took them. I kept them.\"\n\nShe inks one last mark on your wrist, a word you can't read.\n\nNew Ink: Remember."
            }
            "hymn" -> "The Cantor sings. For a moment the whole Cathedral Shelf remembers what it was for.\n\nYou receive the Cantor's Vestment."
            "forge" -> "Ember hammers the three Ash Hearts together until they stop glowing and start humming.\n\nYou receive Bellbreaker."
            else -> "Thank you. Truly. Take this."
        }
        val rewardLine = listOfNotNull(if (q.silver > 0) "+${q.silver} silver" else null, "+${q.xp} Echoes", ITEMS[q.reward]?.name).joinToString(", ")
        dialogue = Dialogue(npcName(q.giver), "$extra\n\n$rewardLine" + (if (lv.isNotEmpty()) "\n\n" + lv.joinToString("\n") else ""), listOf(Choice("Leave") { dialogue = null; version++ }))
        lv.forEach { say(it) }
        version++
    }

    // ================================================================= NPCs
    private fun close(): Choice = Choice("Leave") { dialogue = null; version++ }

    private fun talk(e: Entity) {
        val n = e.name
        val text: String
        val choices = mutableListOf<Choice>()
        e.facing = when { px > e.x -> 1; px < e.x -> 3; py > e.y -> 2; else -> 0 }
        when (e.npc) {
            "tallow" -> {
                text = when (player.tongueCount) {
                    0 -> if (!flags.contains("met_tallow")) "There you are. I wondered which of the graves would get up.\n\nYou can't speak, child; he stitched you without a tongue. Let me read you instead.\n\nThe Bell takes something every dusk. Five people refused to let it, and grief made them monsters. They went down into the old Undercrofts beneath their homes, and each keeps a Tongue of the Bell's clapper at the very bottom.\n\nBring all five to the Belfry gate at the heart of the island. The nearest is the Drowned Crypt, ${dirTo(world.lairs[0].x, world.lairs[0].y)} of here on the Saltgrave shore."
                         else "The Drowned Crypt is ${dirTo(world.lairs[0].x, world.lairs[0].y)} of here. Three floors down. Take Tallow Draughts, pray at the shrines, and don't fight in the dark if you can help it."
                    5 -> "All five. I can feel them from here, humming. Go to the Belfry, child. When you reach the Bell, you'll have to choose. I won't tell you what to choose. I've forgotten too much to have the right."
                    else -> "${player.tongueCount} Tongues. Sit, let me ink you.\n\n(She tattoos a line of script along your arm. Something comes back to you: a street, a dog, someone's laugh.)\n\nThe others wait where their grief put them:\n" + bossDirections()
                }
                flags.add("met_tallow")
                if (player.tongueCount in 1..4 && !flags.contains("ink${player.tongueCount}")) {
                    flags.add("ink${player.tongueCount}")
                    player.might++; player.will++; player.vigor++
                    player.fullHeal()
                    say("Grandmother Tallow's ink: +1 Might, Will and Vigor.")
                }
                choices.add(Choice("Ask about the Bell") {
                    dialogue = Dialogue(n, "Bone of the beloved, child. Every family in Mourncairn gave the Bellwrights someone's bones. My husband poured it. He said it would be a kindness.\n\nHe was wrong, but not completely wrong. That's what makes it hard.", listOf(close()))
                    version++
                })
                choices.add(Choice("Point at yourself") {
                    dialogue = Dialogue(n, "Who are you? You're what was left over. When the Bell rang the first time, it took so much that some of it spilled. He gathered up the grief it couldn't swallow and he sewed it into a body. Into you.\n\nYou're not a person who forgot, child. You're everything that refused to be forgotten.", listOf(close()))
                    version++
                })
                choices.addAll(questChoices("tallow"))
            }
            "maudlin", "hollin", "ossinn" -> {
                val cost = 8 + player.level * 2
                text = "A bed, a candle, and the door barred till morning. $cost silver.\n\n(Resting restores you, clears your Dread, saves your progress, and you will wake here if you fall.)"
                choices.add(Choice("Rest ($cost silver)") {
                    if (player.silver >= cost) {
                        player.silver -= cost
                        rest(e)
                        dialogue = Dialogue(n, "You sleep without dreams. When you wake, the world has forgotten a little more, but not you.", listOf(close()))
                    } else dialogue = Dialogue(n, "No silver, no bed. The Bell doesn't do charity, and neither do I.", listOf(close()))
                    version++
                })
                choices.add(Choice("Listen to the gossip") {
                    val gossip = listOf(
                        "They say the Wardens in the Undercrofts carry the keys to the deeper doors. Kill the Warden, open the door. Simple as grief.",
                        "My cousin went down into the Charnel Deep looking for her father's sword. Came back up with someone else's.",
                        "When the Bell tolls and you're caught out in it, you can cover your ears, but it'll cost you. Or you can listen. Some say listening makes you stronger. Some say it makes you something else.",
                        "There's a well in every village. Drink once a day. It's the only water on the island the Bell never touched.",
                        "If you meet a Grieving Hollow, the kind that glows, run or be ready. They're worth twice as much, and they hit twice as hard.",
                        "When you beat a Mourner, you'll have to decide whether to let them go. My grandmother said carrying grief makes you strong. She also said it's why she never slept.",
                    )
                    dialogue = Dialogue(n, gossip[(turn / 7 + e.id) % gossip.size], listOf(close()))
                    version++
                })
            }
            "osk" -> { text = "Brother Osk weighs your silver with a jeweller's frown. \"Everything here was somebody's. Now it can be yours.\""; choices.add(Choice("Trade") { openShop(n, listOf("tallow", "wine", "salt", "oil", "spade", "gambeson", "thimble")) }) }
            "venn" -> {
                text = when {
                    flags.contains("debt_kept") -> "Venn won't look at you. \"Odo came to me in a dream last night. He said you never paid him. I suppose the dead don't need silver.\""
                    flags.contains("debt_paid") -> "\"Odo came to me in a dream. He was smiling. I haven't seen him smile in three hundred years.\""
                    else -> "\"Candles, child? No. Something sharper.\" Venn smells of hot wax and grief."
                }
                if (flags.contains("debt_paid") && questProgress["debt"] == 0) {
                    questProgress["debt"] = -1; player.add("odoblessing")
                    val lv = player.gainXp(90); lv.forEach { say(it) }
                    say("Venn presses Odo's Candle into your hand.")
                }
                if (flags.contains("debt_kept") && questProgress["debt"] == 0) questProgress["debt"] = -1
                choices.add(Choice("Trade") { openShop(n, listOf("tallow", "wine", "salt", "oil", "shard", "sabre", "waxplate", "locket")) })
                choices.addAll(questChoices("venn"))
            }
            "odo" -> {
                if (flags.contains("venn_purse")) {
                    text = "A ghost made of candle smoke, sitting on a cairn. \"Is that my brother's purse? A hundred silver. He owed me that before the Bell. Before everything.\""
                    choices.add(Choice("Give Odo the purse") {
                        flags.add("debt_paid"); flags.remove("venn_purse")
                        dialogue = Dialogue(n, "The ghost holds the purse to his chest, though his hands pass through it. \"Tell him... no. Don't tell him anything. He'll know.\"\n\nOdo fades. The silver goes wherever the dead keep things.", listOf(close()))
                        version++
                    })
                    choices.add(Choice("Keep the silver (+100 silver, Dread +10)") {
                        flags.add("debt_kept"); flags.remove("venn_purse")
                        player.silver += 100; player.dread = min(100, player.dread + 10)
                        dialogue = Dialogue(n, "You close your hand around the purse. The ghost watches you go. He doesn't say anything. He doesn't have to.", listOf(close()))
                        version++
                    })
                } else text = if (flags.contains("debt_paid")) "The cairn is empty now. Someone has left a candle burning on it." else "A ghost made of candle smoke, sitting on a cairn, waiting for a debt to be paid."
            }
            "marrow" -> { text = "Marrow sells from a cart made of a ribcage. \"Bones are honest. Everything else lies.\""; choices.add(Choice("Trade") { openShop(n, listOf("tallow", "tallow2", "wine", "salt", "shard", "oil", "glaive", "bonemail", "tooth")) }) }
            "ember" -> {
                text = "The hermit has made a home in the shell of a burned bell-foundry. \"You'll want the good things. Fire keeps them clean.\""
                choices.add(Choice("Trade") { openShop(n, listOf("tallow2", "tallow3", "wine", "wine2", "salt", "shard", "oil", "flail", "edge", "cowl", "veil", "rosary", "lock")) })
                choices.addAll(questChoices("ember"))
            }
            "pell" -> {
                text = if (questProgress["ring"] == -1) "Pell turns the ring over and over. \"I can't remember his face. But I remember this. That's something, isn't it?\""
                       else "\"Three hundred and twelve thousand, four hundred and six. That's how many times it's rung. I count them so somebody does.\""
                choices.addAll(questChoices("pell"))
            }
            "wick" -> {
                text = if (questProgress["wick"] == -1) "\"Wick. My name is Wick. It was Wicklow, once, I think. Thank you for finding the first half.\""
                       else "A nun with wax for skin, mending a habit that keeps melting. \"Do you know my name? I had one. It's in one of them. The Tallow Things.\""
                choices.addAll(questChoices("wick"))
            }
            "hask" -> {
                text = if (questProgress["hounds"] == -1) "\"The ground's quieter now. Good. Let the dead keep their own counsel.\""
                       else "Hask leans on a shovel taller than he is. \"The army's hounds keep digging their masters up. Somebody has to put them back.\""
                choices.addAll(questChoices("hask"))
            }
            "cantor" -> {
                text = "A ghost in choir robes, translucent as breath on glass.\n\n\"We sang at the first tolling. We sang so beautifully that the Bell took us too.\n\nWhen you stand before it, remember: silencing it brings everything back. Every grief. Every war. Ringing it once more will make the world forget the Bell, and you, and itself. There is no answer that does not cost.\""
                if (!flags.contains("cantor")) {
                    flags.add("cantor"); player.add("oil", 2)
                    say("The Last Cantor presses two flasks of Lamp Oil into your hands. They are cold.")
                }
                choices.addAll(questChoices("cantor"))
            }
            else -> text = "..."
        }
        choices.add(close())
        dialogue = Dialogue(n, text, choices)
        version++
    }

    private fun rest(e: Entity) {
        player.fullHeal(); player.dread = dreadFloor()
        restKey = levelKey; restX = e.x; restY = e.y + 1
        if (!level.walkable(restX, restY) || occupied(restX, restY)) { restX = px; restY = py }
        val t = timeOfDay
        turn += ((dayLength - t) + 40) % dayLength
        flags.add("save_request")
        say("You rest until morning. (Saved)")
    }

    private fun openShop(name: String, items: List<String>) {
        dialogue = null
        shop = items; shopName = name
        version++
    }

    fun closeShop() { shop = null; version++ }

    fun price(id: String): Int { val p = ITEMS[id]?.price ?: 0; return if (player.has(Perk.MERCHANT)) p * 4 / 5 else p }

    fun buy(id: String): String {
        val it = ITEMS[id] ?: return ""
        if (player.silver < price(id)) return "Not enough silver."
        player.silver -= price(id)
        player.add(id)
        version++
        return "Bought ${it.name}."
    }

    fun sellPrice(id: String) = ((ITEMS[id]?.price ?: 0) * 0.4f).toInt().coerceAtLeast(1)

    fun sell(id: String): String {
        val it = ITEMS[id] ?: return ""
        if (!player.has(id) || it.type == ItemType.KEY) return ""
        player.remove(id)
        player.silver += sellPrice(id)
        version++
        return "Sold ${it.name}."
    }

    fun useItemOutside(id: String): String {
        val it = ITEMS[id] ?: return ""
        if (!player.has(id)) return ""
        val msg = when (id) {
            "tallow", "tallow2", "tallow3" -> { player.hp = min(player.maxHp, player.hp + it.power); "You drink the ${it.name}." }
            "wine", "wine2" -> { player.mp = min(player.maxMp, player.mp + it.power); "You drink the ${it.name}." }
            "oil" -> { player.dread = max(dreadFloor(), player.dread - it.power); "Your lantern flares. Dread eases." }
            "salt" -> return "You lick the Ash Salt. Nothing ails you right now."
            else -> return if (it.type in listOf(ItemType.WEAPON, ItemType.ARMOR, ItemType.CHARM)) { player.equip(id); version++; "Equipped ${it.name}." } else "It isn't something you can use."
        }
        player.remove(id)
        version++
        return msg
    }

    // ================================================================= directions & ending
    fun dirTo(tx: Int, ty: Int): String {
        val dx = tx - px; val dy = ty - py
        val a = Math.toDegrees(kotlin.math.atan2(-dy.toDouble(), dx.toDouble()))
        val names = listOf("east", "north-east", "north", "north-west", "west", "south-west", "south", "south-east")
        val i = (((a + 360 + 22.5) % 360) / 45).toInt() % 8
        return names[i]
    }

    fun bossDirections(): String = world.lairs.filter { !player.tongues[it.boss] }.joinToString("\n") {
        "  ${BOSSES[it.boss].name}, beneath ${it.region.title}: " + (if (levelKey == 0) dirTo(it.x, it.y) else "above ground")
    }

    fun endingsAvailable(): List<String> = listOf("silence", "ring") + (if (player.grief.all { it }) listOf("become") else emptyList())

    fun chooseEnding(which: String) { ending = which; version++ }

    /** Used by the save system. */
    fun restoreEntity(lv: Level, id: Int, kind: EKind, x: Int, y: Int, seed: Int, species: Int, lvl: Int, boss: Int, alive: Boolean, opened: Boolean,
                      name: String, elite: Boolean, warden: Boolean, target: Int, tx: Int, ty: Int, facing: Int) {
        var e = lv.entities.firstOrNull { it.id == id }
        if (e == null) {
            e = Entity(id, kind, x, y, seed).also { lv.entities.add(it) }
            e.species = species; e.level = lvl; e.boss = boss; e.name = name; e.elite = elite; e.warden = warden
            e.target = target; e.tx = tx; e.ty = ty
        }
        e.x = x; e.y = y; e.alive = alive; e.opened = opened; e.facing = facing
        if (id < 100000) nextId = max(nextId, id + 1)
    }

    fun openGate() {
        world.walls[world.gateY * world.width + world.gateX] = 0
        levels[0]!!.entities.firstOrNull { it.kind == EKind.DOOR && it.target == belfryKey(1) }?.opened = true
    }
}
