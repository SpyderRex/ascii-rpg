package com.spyderrex.vespertine.game

import com.spyderrex.vespertine.engine.Lighting
import com.spyderrex.vespertine.engine.RSprite
import com.spyderrex.vespertine.engine.Sprites
import com.spyderrex.vespertine.engine.Walls
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

enum class EKind { NPC, MONSTER, BOSS, CHEST, CAIRN }

class Entity(val id: Int, val kind: EKind, var x: Int, var y: Int, var sprite: Int, val seed: Int) {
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
    var flash = 0f
}

class Choice(val label: String, val action: () -> Unit)
class Dialogue(val speaker: String, val text: String, val choices: List<Choice>)

class QuestDef(
    val id: String, val title: String, val giver: String, val desc: String,
    val species: Int = -1, val item: String = "", val count: Int = 1,
    val silver: Int, val xp: Int, val reward: String,
)

val QUESTS = listOf(
    QuestDef("ring", "The Drowned Ring", "pell", "Pell's father was buried at sea with his wedding ring. The tide gave the coffin back to the marsh. Find the chest marked with a cairn on the Saltgrave shore and bring Pell the ring.",
        item = "quest_ring", silver = 40, xp = 30, reward = "ring"),
    QuestDef("wick", "A Name in Wax", "wick", "Sister Wick has forgotten her own name; it was poured into a Tallow Thing. Unmake four of them so she can find it in the puddles.",
        species = 2, count = 4, silver = 90, xp = 80, reward = "wickname"),
    QuestDef("hounds", "The Hounds of Ossory", "hask", "Bone-Reeve Hask wants five Grave Hounds put back in the ground.",
        species = 4, count = 5, silver = 160, xp = 140, reward = "reeve"),
)

class Game(val seed: Int = 1337) {
    val world = World(seed)
    val player = Player()
    val entities = mutableListOf<Entity>()
    private val rng = Random(seed * 7 + 1)
    var px = world.startX
    var py = world.startY
    var facing = 0                     // 0 N, 1 E, 2 S, 3 W
    var turn = 0
    var lastInnX = world.startX
    var lastInnY = world.startY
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
    var version = 0                     // bumps when something visible changes

    init {
        player.fullHeal()
        player.add("tallow", 3)
        player.add("wine", 1)
        populate()
        say("You claw your way out of a salt grave. Somewhere far off, a bell is waiting for dusk.")
        say("Lowmere's lamps are lit to the north. Swipe or use the arrows to move.")
    }

    fun say(s: String) {
        messages.addLast(s); while (messages.size > 40) messages.removeFirst()
        version++
    }

    // ================================================================= population
    private var nextId = 1
    private fun ent(kind: EKind, x: Int, y: Int, sprite: Int) = Entity(nextId++, kind, x, y, sprite, rng.nextInt(1000)).also { entities.add(it) }

    private fun npc(id: String, name: String, x: Int, y: Int, sprite: Int = Sprites.NPC) {
        val e = ent(EKind.NPC, x, y, sprite); e.npc = id; e.name = name
    }

    private lateinit var reach: BooleanArray

    private fun populate() {
        reach = world.reachable()
        val v = world.villages
        // Lowmere
        npc("tallow", "Grandmother Tallow", v[0].x - 1, v[0].y - 1)
        npc("maudlin", "Maudlin the Innkeeper", v[0].x + 2, v[0].y - 1)
        npc("osk", "Brother Osk", v[0].x - 2, v[0].y + 2)
        npc("pell", "Pell, Who Counts Bells", v[0].x + 1, v[0].y + 2)
        // Candlewick
        npc("venn", "Chandler Venn", v[1].x - 1, v[1].y - 1)
        npc("hollin", "Hollin the Innkeeper", v[1].x + 2, v[1].y)
        npc("wick", "Sister Wick", v[1].x, v[1].y + 2)
        // Ossory
        npc("marrow", "Marrow the Trader", v[2].x - 1, v[2].y - 1)
        npc("ossinn", "The Ossory Inn", v[2].x + 2, v[2].y)
        npc("hask", "Bone-Reeve Hask", v[2].x, v[2].y + 2)
        // a hermit merchant in the Ashen Steppe, a ghost on the Cathedral Shelf
        val (ax, ay) = freeNear(world.pointIn(Region.ASHEN, 24f, 0.25f))
        npc("ember", "Ember the Hermit", ax, ay)
        val (gx, gy) = freeNear(world.pointIn(Region.CATHEDRAL, 22f, -0.2f))
        npc("cantor", "The Last Cantor", gx, gy, Sprites.GHOST_NPC)
        // Pell's ring chest
        val (rx, ry) = freeNear(world.pointIn(Region.SALTGRAVE, 37f, -0.35f))
        val rc = ent(EKind.CHEST, rx, ry, Sprites.CHEST); rc.loot.add("quest_ring"); rc.name = "a salt-crusted coffin"
        val (cx2, cy2) = freeNear(rx + 1 to ry)
        ent(EKind.CAIRN, cx2, cy2, Sprites.CAIRN).lore = 0

        // bosses
        for (l in world.lairs) {
            val e = ent(EKind.BOSS, l.x, l.y, Sprites.BOSS + l.boss)
            e.boss = l.boss; e.name = BOSSES[l.boss].name
        }
        val fin = ent(EKind.BOSS, world.cx, world.cy, Sprites.BOSS + 5)
        fin.boss = 5; fin.name = BOSSES[5].name

        // lore cairns
        for (i in 1 until LORE_STONES.size) {
            val r = Region.entries[(i - 1) % 5]
            val (lx, ly) = freeNear(world.pointIn(r, 15f + rng.nextFloat() * 18f, rng.nextFloat() - 0.5f))
            ent(EKind.CAIRN, lx, ly, Sprites.CAIRN).lore = i
        }

        // chests
        var placed = 0
        var tries = 0
        while (placed < 30 && tries++ < 4000) {
            val x = 3 + rng.nextInt(world.width - 6); val y = 3 + rng.nextInt(world.height - 6)
            if (!reach[y * world.width + x] || occupied(x, y) || nearVillage(x, y, 8)) continue
            val r = world.regionAt(x, y)
            if (r == Region.BELFRY) continue
            val c = ent(EKind.CHEST, x, y, Sprites.CHEST)
            c.name = "a chest"
            fillChest(c, r.tier)
            placed++
        }
        // monsters: a fair share in every region
        for (r in Region.entries) {
            if (r == Region.BELFRY) continue
            tries = 0
            while (entities.count { it.kind == EKind.MONSTER && world.regionAt(it.x, it.y) == r } < 11 && tries++ < 8000) spawnMonster(reach, region = r)
        }
        // the Lamp lights of the villages
        for (vv in v) {
            world.props[(vv.y - 2) * world.width + vv.x + 3] = 0
        }
    }

    private fun freeNear(p: Pair<Int, Int>): Pair<Int, Int> {
        val (x0, y0) = p
        for (r in 0..20) for (dy in -r..r) for (dx in -r..r) {
            val x = x0 + dx; val y = y0 + dy
            if (world.walkable(x, y) && !occupied(x, y) && reach[y * world.width + x]) return x to y
        }
        return x0 to y0
    }

    private fun nearVillage(x: Int, y: Int, r: Int) = world.villages.any { abs(it.x - x) <= r && abs(it.y - y) <= r }

    fun occupied(x: Int, y: Int) = entities.any { it.alive && it.x == x && it.y == y && !(it.kind == EKind.CHEST && it.opened && false) }

    private fun fillChest(c: Entity, tier: Int) {
        c.silver = 10 + rng.nextInt(15) * tier
        val consumables = listOf("tallow", "tallow", "wine", "salt", "oil", if (tier >= 2) "shard" else "tallow", if (tier >= 3) "tallow2" else "wine")
        c.loot.add(consumables[rng.nextInt(consumables.size)])
        if (rng.nextFloat() < 0.35f) {
            val gear = ITEMS.values.filter { it.tier == tier && it.price > 0 && it.type != ItemType.CONSUMABLE }
            if (gear.isNotEmpty()) c.loot.add(gear[rng.nextInt(gear.size)].id)
        }
    }

    private fun spawnMonster(reach: BooleanArray, nearPlayer: Boolean = false, region: Region? = null): Boolean {
        val x: Int; val y: Int
        if (nearPlayer) {
            x = px + rng.nextInt(25) - 12; y = py + rng.nextInt(25) - 12
            if (abs(x - px) + abs(y - py) < 7) return false
        } else { x = 3 + rng.nextInt(world.width - 6); y = 3 + rng.nextInt(world.height - 6) }
        if (!world.inside(x, y) || !reach[y * world.width + x] || occupied(x, y) || nearVillage(x, y, 8)) return false
        if (abs(x - world.startX) + abs(y - world.startY) < 10) return false
        val r = world.regionAt(x, y)
        if (r == Region.BELFRY || (region != null && r != region)) return false
        val s = r.species[rng.nextInt(r.species.size)]
        val e = ent(EKind.MONSTER, x, y, Sprites.MONSTER + s)
        e.species = s
        e.level = (r.tier - 1) * 3 + 1 + rng.nextInt(3)
        e.name = SPECIES[s].name
        return true
    }

    // ================================================================= time & light
    val dayLength = 240
    val timeOfDay get() = (turn + 40) % dayLength        // start in the morning
    val isNight get() = timeOfDay in 170 until 232

    fun timeName(): String = when (timeOfDay) {
        in 0 until 40 -> "Dawn"; in 40 until 140 -> "Day"; in 140 until 170 -> "Dusk"; in 170 until 232 -> "Night"; else -> "Before dawn"
    }

    fun lighting(l: Lighting) {
        val t = timeOfDay
        l.day = when (t) {
            in 0 until 40 -> t / 40f
            in 40 until 140 -> 1f
            in 140 until 175 -> 1f - (t - 140) / 35f
            in 175 until 232 -> 0f
            else -> 0f
        }
        l.dusk = when (t) { in 130 until 175 -> (1f - abs(t - 155) / 25f).coerceAtLeast(0f); in 0 until 30 -> (1f - t / 30f) * 0.5f; else -> 0f }
        val r = world.regionAt(px, py)
        l.ash = when (r) { Region.ASHEN -> 0.9f; Region.CATHEDRAL, Region.BELFRY -> 0.35f; else -> 0.15f }
        l.fogDensity = when (r) { Region.SALTGRAVE -> 0.12f; Region.CANDLEWOOD -> 0.1f; Region.ASHEN -> 0.13f; else -> 0.085f }
        l.dread = player.dread / 100f
        l.pulse = tollPulse
        l.lantern = 1f + (if (player.dread > 50) -0.2f else 0f)
    }

    /** Billboards near the player for the renderer. */
    fun sprites(out: MutableList<RSprite>, radius: Int = 18) {
        out.clear()
        for (e in entities) {
            if (!e.alive) continue
            if (abs(e.x - px) > radius || abs(e.y - py) > radius) continue
            val k = if (e.kind == EKind.CHEST && e.opened) Sprites.CHEST_OPEN else e.sprite
            out.add(RSprite(e.x + 0.5f, e.y + 0.5f, k, e.seed, flash = e.flash))
        }
        for (y in max(0, py - radius)..min(world.height - 1, py + radius)) for (x in max(0, px - radius)..min(world.width - 1, px + radius)) {
            val k = world.props[y * world.width + x]
            if (k != 0) out.add(RSprite(x + 0.5f, y + 0.5f, k, x * 31 + y * 17))
        }
        // village lamps
        for (v in world.villages) out.add(RSprite(v.x + 0.5f, v.y + 0.5f, Sprites.LAMP, v.x))
    }

    // ================================================================= movement
    val dirX = intArrayOf(0, 1, 0, -1)
    val dirY = intArrayOf(-1, 0, 1, 0)
    fun angleFor(f: Int): Float = when (f) { 0 -> (-PI / 2).toFloat(); 1 -> 0f; 2 -> (PI / 2).toFloat(); else -> PI.toFloat() }

    fun turnLeft() { if (busy()) return; facing = (facing + 3) % 4; version++ }
    fun turnRight() { if (busy()) return; facing = (facing + 1) % 4; version++ }

    fun busy() = battle != null || dialogue != null || shop != null || ending != null

    /** rel: 0 forward, 1 right, 2 back, 3 left. Returns true if moved. */
    fun step(rel: Int): Boolean {
        if (busy()) return false
        val d = (facing + rel) % 4
        val nx = px + dirX[d]; val ny = py + dirY[d]
        val e = entityAt(nx, ny)
        if (e != null) { bump(e); return false }
        if (!world.walkable(nx, ny)) {
            if (world.inside(nx, ny) && world.wall(nx, ny) == Walls.GATE) gateBump()
            return false
        }
        px = nx; py = ny
        endTurn()
        return true
    }

    fun entityAt(x: Int, y: Int) = entities.firstOrNull { it.alive && it.x == x && it.y == y }

    fun facingEntity(): Entity? = entityAt(px + dirX[facing], py + dirY[facing])

    fun interact() {
        if (busy()) return
        val e = facingEntity()
        if (e != null) { bump(e); return }
        val fx = px + dirX[facing]; val fy = py + dirY[facing]
        if (world.inside(fx, fy) && world.wall(fx, fy) == Walls.GATE) { gateBump(); return }
        say("Nothing there but the dark.")
    }

    private fun gateBump() {
        if (player.tongueCount >= 5) {
            world.walls[world.gateY * world.width + world.gateX] = 0
            flags.add("gate")
            say("The five Tongues shiver in your pack. The Belfry gate swings open by itself.")
        } else say("The Belfry gate is sealed. Five keyholes shaped like tongues. You hold ${player.tongueCount}.")
    }

    private fun bump(e: Entity) {
        when (e.kind) {
            EKind.MONSTER -> startBattle(e)
            EKind.BOSS -> {
                if (e.boss == 5 && player.tongueCount < 5) { say("The Bell hangs silent. It is waiting for you to carry all five Tongues."); return }
                val b = BOSSES[e.boss]
                dialogue = Dialogue(b.name, b.intro, listOf(Choice("Fight") { dialogue = null; startBattle(e) }, Choice("Not yet") { dialogue = null; version++ }))
                version++
            }
            EKind.CHEST -> openChest(e)
            EKind.NPC -> talk(e)
            EKind.CAIRN -> { say(LORE_STONES[e.lore]); dialogue = Dialogue("A cairn", LORE_STONES[e.lore], listOf(Choice("Leave it") { dialogue = null; version++ })); version++ }
        }
    }

    private fun openChest(e: Entity) {
        if (e.opened) { say("It is empty."); return }
        e.opened = true
        val got = mutableListOf<String>()
        if (e.silver > 0) { player.silver += e.silver; got.add("${e.silver} silver") }
        for (id in e.loot) {
            if (id == "quest_ring") { flags.add("has_ring"); got.add("a cold iron ring"); continue }
            player.add(id); got.add(ITEMS[id]?.name ?: id)
        }
        say("You open ${e.name}: ${got.joinToString(", ")}.")
    }

    // ================================================================= turns
    fun endTurn() {
        turn++
        stepsSinceBattle++
        if (tollPulse > 0f) tollPulse = max(0f, tollPulse - 0.25f)
        // Dread rises in the dark
        if (isNight && turn % 4 == 0) player.dread = min(100, player.dread + 1)
        if (!isNight && turn % 10 == 0 && player.dread > 0 && player.dread < 50) player.dread--
        // the Bell tolls at dusk
        if (timeOfDay == 160) toll()
        // monsters move
        val dangerous = mutableListOf<Entity>()
        for (e in entities) {
            if (!e.alive || e.kind != EKind.MONSTER) continue
            val dx = px - e.x; val dy = py - e.y
            val dist = abs(dx) + abs(dy)
            if (dist > 24) continue
            val sight = if (isNight) 8 else 6
            if (dist <= sight && stepsSinceBattle > 2) {
                // stalk the player
                val tryX = if (abs(dx) >= abs(dy)) Integer.signum(dx) else 0
                val tryY = if (tryX == 0) Integer.signum(dy) else 0
                if (!tryMove(e, tryX, tryY)) tryMove(e, if (tryX == 0) Integer.signum(dx) else 0, if (tryX == 0) 0 else Integer.signum(dy))
            } else if (rng.nextFloat() < 0.3f) {
                val d = rng.nextInt(4); tryMove(e, dirX[d], dirY[d])
            }
            if (abs(px - e.x) + abs(py - e.y) == 1 && stepsSinceBattle > 2) dangerous.add(e)
        }
        // night respawns
        if (isNight && turn % 12 == 0 && entities.count { it.alive && it.kind == EKind.MONSTER } < 65) spawnMonster(reach, true)
        version++
        dangerous.firstOrNull()?.let { startBattle(it) }
    }

    private fun tryMove(e: Entity, dx: Int, dy: Int): Boolean {
        if (dx == 0 && dy == 0) return false
        val nx = e.x + dx; val ny = e.y + dy
        if (!world.walkable(nx, ny) || occupied(nx, ny) || (nx == px && ny == py) || nearVillage(nx, ny, 6)) return false
        e.x = nx; e.y = ny
        return true
    }

    private fun toll() {
        tollPulse = 1f
        val outside = !nearVillage(px, py, 6)
        if (outside) player.dread = min(100, player.dread + 15)
        say("THE BELL TOLLS. " + FORGETTINGS[(turn / dayLength + seed) % FORGETTINGS.size])
    }

    // ================================================================= battle
    fun startBattle(e: Entity) {
        val dreadMul = when { player.dread >= 80 -> 1.4f; player.dread >= 50 -> 1.2f; else -> 1f }
        battle = if (e.kind == EKind.BOSS) {
            val b = BOSSES[e.boss]
            Battle(player, b.name, b.title, true, b.model, e.boss, 0, b.hp, b.atk, b.def, b.moves, b.xp, b.silver, e.boss + 1, dreadMul)
        } else {
            val s = SPECIES[e.species]
            val tier = e.level / 3 + 1
            Battle(player, s.name, "Level ${e.level} Hollow", false, s.model, -1, e.level, s.hp, s.atk, s.def, s.moves, s.xp, s.silver, tier, dreadMul)
        }
        battleEntity = e
        say("${e.name} rises to meet you.")
        version++
    }

    /** Called by the UI once a battle reaches WON, LOST or FLED. Returns summary lines. */
    fun finishBattle(): List<String> {
        val b = battle ?: return emptyList()
        val e = battleEntity
        val out = mutableListOf<String>()
        when (b.phase) {
            Battle.Phase.WON -> {
                val dreadBonus = when { player.dread >= 80 -> 1.5f; player.dread >= 50 -> 1.25f; else -> 1f }
                val xp = (b.xp * (1f + (b.level - 1) * 0.05f) * dreadBonus).toInt()
                val silver = b.silver + (if (b.isBoss) 0 else rng.nextInt(b.silver + 1))
                player.silver += silver
                out.add("+$xp Echoes   +$silver silver")
                out.addAll(player.gainXp(xp))
                if (!b.isBoss && rng.nextFloat() < 0.3f) {
                    val drop = listOf("tallow", "wine", "salt", "tallow", "oil")[rng.nextInt(5)]
                    player.add(drop); out.add("It leaves behind: ${ITEMS[drop]!!.name}")
                }
                if (e != null) {
                    e.alive = false
                    if (e.kind == EKind.MONSTER) {
                        for (q in QUESTS) if (q.species == e.species && (questProgress[q.id] ?: -2) >= 0) {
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
                px = lastInnX; py = lastInnY
                player.fullHeal(); player.dread = 0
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

    // ================================================================= quests
    fun npcName(id: String) = entities.firstOrNull { it.npc == id }?.name ?: id

    private fun questChoices(giver: String): List<Choice> {
        val list = mutableListOf<Choice>()
        for (q in QUESTS.filter { it.giver == giver }) {
            val p = questProgress[q.id]
            if (p == null) list.add(Choice("Ask about work") {
                questProgress[q.id] = 0
                dialogue = Dialogue(npcName(giver), q.desc, listOf(Choice("Nod") { dialogue = null; say("New quest: ${q.title}"); version++ }))
                version++
            })
            else if (p >= 0) {
                val ready = if (q.item.isNotEmpty()) flags.contains("has_ring") else p >= q.count
                if (ready) list.add(Choice("Hand it over") {
                    questProgress[q.id] = -1
                    if (q.item.isNotEmpty()) flags.remove("has_ring")
                    player.silver += q.silver
                    player.add(q.reward)
                    val lv = player.gainXp(q.xp)
                    dialogue = Dialogue(npcName(giver), "Thank you. Truly. Take this.\n\n+${q.silver} silver, +${q.xp} Echoes, ${ITEMS[q.reward]!!.name}" +
                        (if (lv.isNotEmpty()) "\n\n" + lv.joinToString("\n") else ""), listOf(Choice("Leave") { dialogue = null; version++ }))
                    lv.forEach { say(it) }
                    version++
                })
            }
        }
        return list
    }

    // ================================================================= NPCs
    private fun close(): Choice = Choice("Leave") { dialogue = null; version++ }

    private fun talk(e: Entity) {
        val n = e.name
        val text: String
        val choices = mutableListOf<Choice>()
        when (e.npc) {
            "tallow" -> {
                text = when (player.tongueCount) {
                    0 -> if (!flags.contains("met_tallow")) "There you are. I wondered which of the graves would get up.\n\nYou can't speak, child; he stitched you without a tongue. Let me read you instead.\n\nThe Bell takes something every dusk. Five people refused to let it, and grief made them monsters. Each keeps a Tongue of the Bell's clapper. Bring all five to the Belfry gate at the heart of the island.\n\nThe nearest is the Salt Bishop, ${dirTo(world.lairs[0].x, world.lairs[0].y)} of here on the Saltgrave shore. Every Tongue you bring me, I'll ink more of you back onto your skin."
                         else "The Salt Bishop waits ${dirTo(world.lairs[0].x, world.lairs[0].y)} of here. Take Tallow Draughts. And don't fight in the dark if you can help it, child; the Hollows are bolder at night."
                    5 -> "All five. I can feel them from here, humming. Go to the Belfry, child. When you reach the Bell, you'll have to choose. I won't tell you what to choose. I've forgotten too much to have the right."
                    else -> "${player.tongueCount} Tongues. Sit, let me ink you.\n\n(She tattoos a line of script along your arm. Something comes back to you: a street, a dog, someone's laugh.)\n\n" +
                        "The others wait where their grief put them:\n" + bossDirections()
                }
                flags.add("met_tallow")
                if (player.tongueCount in 1..4 && !flags.contains("ink${player.tongueCount}")) {
                    flags.add("ink${player.tongueCount}")
                    player.might++; player.will++; player.vigor++
                    player.fullHeal()
                    say("Grandmother Tallow's ink: +1 Might, Will and Vigor.")
                }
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
            }
            "osk" -> { text = "Brother Osk weighs your silver with a jeweller's frown. \"Everything here was somebody's. Now it can be yours.\""; choices.add(Choice("Trade") { openShop(n, listOf("tallow", "wine", "salt", "oil", "spade", "gambeson", "thimble")) }) }
            "venn" -> { text = "\"Candles, child? No. Something sharper.\" Venn smells of hot wax and grief."; choices.add(Choice("Trade") { openShop(n, listOf("tallow", "wine", "salt", "oil", "shard", "sabre", "waxplate", "locket")) }) }
            "marrow" -> { text = "Marrow sells from a cart made of a ribcage. \"Bones are honest. Everything else lies.\""; choices.add(Choice("Trade") { openShop(n, listOf("tallow", "tallow2", "wine", "salt", "shard", "oil", "glaive", "bonemail", "tooth")) }) }
            "ember" -> { text = "The hermit has made a home in the shell of a burned bell-foundry. \"You'll want the good things. Fire keeps them clean.\""; choices.add(Choice("Trade") { openShop(n, listOf("tallow2", "wine", "salt", "shard", "oil", "flail", "edge", "cowl", "veil", "rosary", "lock")) }) }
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
            }
            else -> text = "..."
        }
        choices.add(close())
        dialogue = Dialogue(n, text, choices)
        version++
    }

    /** Compass direction from the player to a point, e.g. "north-west". */
    fun dirTo(tx: Int, ty: Int): String {
        val dx = tx - px; val dy = ty - py
        val a = Math.toDegrees(kotlin.math.atan2(-dy.toDouble(), dx.toDouble()))
        val names = listOf("east", "north-east", "north", "north-west", "west", "south-west", "south", "south-east")
        val i = (((a + 360 + 22.5) % 360) / 45).toInt() % 8
        return names[i]
    }

    fun bossDirections(): String = world.lairs.filter { !player.tongues[it.boss] }.joinToString("\n") {
        "  ${BOSSES[it.boss].name}, ${it.region.title}: ${dirTo(it.x, it.y)}"
    }

    private fun rest(e: Entity) {
        player.fullHeal(); player.dread = 0
        lastInnX = e.x; lastInnY = e.y + 1
        if (!world.walkable(lastInnX, lastInnY)) { lastInnX = px; lastInnY = py }
        // sleep until morning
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

    fun buy(id: String): String {
        val it = ITEMS[id] ?: return ""
        if (player.silver < it.price) return "Not enough silver."
        player.silver -= it.price
        player.add(id)
        version++
        return "Bought ${it.name}."
    }

    fun sellPrice(id: String) = ((ITEMS[id]?.price ?: 0) * 0.4f).toInt().coerceAtLeast(1)

    fun sell(id: String): String {
        val it = ITEMS[id] ?: return ""
        if (!player.has(id)) return ""
        player.remove(id)
        player.silver += sellPrice(id)
        version++
        return "Sold ${it.name}."
    }

    fun useItemOutside(id: String): String {
        val it = ITEMS[id] ?: return ""
        if (!player.has(id)) return ""
        val msg = when (id) {
            "tallow", "tallow2" -> { player.hp = min(player.maxHp, player.hp + it.power); "You drink the ${it.name}." }
            "wine" -> { player.mp = min(player.maxMp, player.mp + it.power); "You drink the Grave Wine." }
            "oil" -> { player.dread = max(0, player.dread - it.power); "Your lantern flares. Dread eases." }
            "salt" -> "You lick the Ash Salt. Nothing ails you right now."
            else -> return if (it.type in listOf(ItemType.WEAPON, ItemType.ARMOR, ItemType.CHARM)) { player.equip(id); version++; "Equipped ${it.name}." } else ""
        }
        if (id != "salt") player.remove(id)
        version++
        return msg
    }

    // ================================================================= ending
    fun chooseEnding(silence: Boolean) {
        ending = if (silence) "silence" else "ring"
        version++
    }

    /** Used by the save system to bring an entity back exactly as it was. */
    fun restoreEntity(id: Int, kind: EKind, x: Int, y: Int, sprite: Int, seed: Int, species: Int, level: Int, boss: Int, alive: Boolean, opened: Boolean, name: String) {
        var e = entities.firstOrNull { it.id == id }
        if (e == null) {
            e = Entity(id, kind, x, y, sprite, seed).also { entities.add(it) }
            e.species = species; e.level = level; e.boss = boss; e.name = name
            nextId = max(nextId, id + 1)
        }
        e.x = x; e.y = y; e.alive = alive; e.opened = opened
    }

    fun openGate() { world.walls[world.gateY * world.width + world.gateX] = 0 }

    @Suppress("unused")
    private fun wobble(t: Float) = sin(t)
}
