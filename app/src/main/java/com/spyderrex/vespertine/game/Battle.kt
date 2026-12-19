package com.spyderrex.vespertine.game

import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.random.Random

class Player {
    var level = 1
    var xp = 0
    var silver = 25
    var might = 5; var grace = 4; var vigor = 5; var will = 4
    var hp = 0
    var mp = 0
    var weapon = "bellhook"
    var armor = "shroud"
    var charm: String? = null
    val inv = LinkedHashMap<String, Int>()
    val skills = mutableListOf(SkillId.REND, SkillId.HYMN)
    val tongues = BooleanArray(5)
    val grief = BooleanArray(5)
    var mercy = 0
    val perks = LinkedHashSet<Perk>()
    var pendingPerks = 0
    var dread = 0
    fun has(p: Perk) = p in perks

    private fun eq(id: String?) = id?.let { ITEMS[it] }
    private fun bonus(sel: (Item) -> Int) = listOfNotNull(eq(weapon), eq(armor), eq(charm)).sumOf(sel)

    val mightT get() = might + bonus { it.might } + (if (tongues[2]) 4 else 0) + (if (has(Perk.STRENGTH)) 3 else 0) + (if (grief[2]) 6 else 0)
    val graceT get() = grace + bonus { it.grace } + (if (has(Perk.HIDE)) 4 else 0)
    val vigorT get() = vigor + bonus { it.vigor }
    val willT get() = will + bonus { it.will }
    val maxHp get() = ((40 + vigorT * 9 + level * 5) * (1f + (if (has(Perk.BLOOD)) 0.15f else 0f) + (if (grief[0]) 0.25f else 0f))).roundToInt()
    val maxMp get() = 10 + willT * 3 + level + (if (has(Perk.INKWELL)) 8 else 0)
    fun skillCost(s: SkillId): Int {
        var c = if (s == SkillId.CINDER && tongues[1]) 3 else s.cost
        if (has(Perk.LITANY)) c -= 1
        if (grief[3]) c -= 2
        return c.coerceAtLeast(1)
    }
    val attack get() = mightT * 2 + (eq(weapon)?.power ?: 0)
    val defense get() = graceT + (eq(armor)?.power ?: 0)
    val crit get() = 0.05f + graceT * 0.008f
    val evade get() = graceT * 0.004f + (if (tongues[4]) 0.15f else 0f)
    val spell get() = willT * 3 + level * 2
    val xpToNext get() = (18 * level.toDouble().pow(1.45)).roundToInt()
    val tongueCount get() = tongues.count { it }

    fun fullHeal() { hp = maxHp; mp = maxMp }

    fun add(id: String, n: Int = 1) { inv[id] = (inv[id] ?: 0) + n }
    fun has(id: String) = (inv[id] ?: 0) > 0
    fun remove(id: String) {
        val c = (inv[id] ?: 0) - 1
        if (c <= 0) inv.remove(id) else inv[id] = c
    }

    /** Returns messages for each level gained. */
    fun gainXp(amount: Int): List<String> {
        val msgs = mutableListOf<String>()
        xp += amount
        while (xp >= xpToNext && level < 30) {
            xp -= xpToNext
            level++
            might++; vigor++
            if (level % 2 == 0) grace++ else will++
            if (level % 3 == 0) { might++; vigor++ }
            fullHeal()
            pendingPerks++
            msgs.add("You remember more of yourself. Level ${level}.")
            for (s in SkillId.entries) if (s.level == level && s !in skills) {
                skills.add(s)
                msgs.add("A new Ink darkens on your skin: ${s.title}.")
            }
        }
        return msgs
    }

    fun equip(id: String) {
        val it = ITEMS[id] ?: return
        when (it.type) {
            ItemType.WEAPON -> { add(weapon); weapon = id; remove(id) }
            ItemType.ARMOR -> { add(armor); armor = id; remove(id) }
            ItemType.CHARM -> { charm?.let { c -> add(c) }; charm = id; remove(id) }
            else -> return
        }
        hp = min(hp, maxHp); mp = min(mp, maxMp)
    }
}

/** Something the UI should animate. */
class BEvent(val kind: Kind, val amount: Int = 0, val crit: Boolean = false, val text: String = "") {
    enum class Kind { ENEMY_HIT, PLAYER_HIT, ENEMY_HEAL, PLAYER_HEAL, MISS, ENEMY_ACTS, CAST, TEXT }
}

class Battle(
    val player: Player,
    val name: String,
    val title: String,
    val isBoss: Boolean,
    val model: Int,           // species model or boss model
    val bossIndex: Int,
    val level: Int,
    baseHp: Int, baseAtk: Int, baseDef: Int,
    val moves: List<Move>,
    val xp: Int,
    val silver: Int,
    val tier: Int,
    val dreadMul: Float,
    val elite: Boolean = false,
) {
    enum class Phase { PLAYER, ENEMY, WON, LOST, FLED }

    val rng = Random(System.nanoTime())
    val maxHp: Int
    var hp: Int
    val atk: Int
    var def: Int
    val enemyStatus = HashMap<Status, Int>()
    val playerStatus = HashMap<Status, Int>()
    var ward = 0
    var defending = false
    var intent: Move
    var phase = Phase.PLAYER
    val log = ArrayDeque<String>()
    var turn = 0
    private var secondUsed = false

    init {
        val lv = (level - 1).coerceAtLeast(0)
        maxHp = (baseHp * 1.3f * (1f + lv * 0.06f) * (if (elite) 1.7f else 1f)).roundToInt()
        hp = maxHp
        atk = (baseAtk * (if (isBoss) 1.75f else 1.6f) * (1f + lv * 0.05f) * dreadMul * (if (elite) 1.3f else 1f)).roundToInt()
        def = baseDef + lv / 2
        intent = pickIntent()
    }

    private fun say(s: String) {
        log.addLast(s); while (log.size > 6) log.removeFirst()
    }

    private fun pickIntent(): Move {
        val healMove = moves.firstOrNull { it.kind == MoveKind.HEAL || it.kind == MoveKind.GUARD }
        if (healMove != null && hp < maxHp * 0.35f && rng.nextFloat() < 0.5f) return healMove
        val pool = moves.filter { it.kind != MoveKind.HEAL || hp < maxHp * 0.7f }
        return pool[rng.nextInt(pool.size)]
    }

    fun intentText(): String {
        val m = intent
        val est = (atk * m.power).roundToInt()
        return when (m.kind) {
            MoveKind.HIT -> "${m.name}: attack (~$est)"
            MoveKind.HEAVY -> "${m.name}: heavy attack (~$est)"
            MoveKind.BLEED -> "${m.name}: attack + Bleeding"
            MoveKind.BURN -> "${m.name}: attack + Burning"
            MoveKind.ROT -> "${m.name}: attack + Rot"
            MoveKind.STUN -> "${m.name}: stun"
            MoveKind.DRAIN -> "${m.name}: drain life (~$est)"
            MoveKind.GUARD -> "${m.name}: guard"
            MoveKind.HEAL -> "${m.name}: heal"
            MoveKind.WEAKEN -> "${m.name}: weaken you"
        }
    }

    private fun roll() = 0.85f + rng.nextFloat() * 0.3f

    private fun hitEnemy(raw: Float, ignoreDef: Boolean = false, ev: MutableList<BEvent>, canCrit: Boolean = true): Int {
        var dmg = raw * roll()
        if (playerStatus.containsKey(Status.WEAK)) dmg *= 0.7f
        val crit = canCrit && rng.nextFloat() < player.crit
        if (crit) dmg *= 1.75f
        if (player.has(Perk.EXECUTE) && hp < maxHp * 0.3f) dmg *= 1.4f
        if (!ignoreDef) dmg -= def * 0.6f
        val d = max(1, dmg.roundToInt())
        hp = max(0, hp - d)
        ev.add(BEvent(BEvent.Kind.ENEMY_HIT, d, crit))
        if (player.has(Perk.VAMPIRE)) {
            val h = max(1, d / 10); player.hp = min(player.maxHp, player.hp + h)
        }
        return d
    }

    // ---------------------------------------------------------------- player actions
    fun attack(): List<BEvent> {
        val ev = mutableListOf<BEvent>()
        if (phase != Phase.PLAYER) return ev
        val d = hitEnemy(player.attack.toFloat(), ev = ev)
        say("You strike the $name for $d.")
        val burnChance = (if (player.weapon in listOf("sabre", "flail", "bellbreaker")) 0.25f else 0f) + (if (player.has(Perk.EMBER)) 0.2f else 0f) + (if (player.grief[1]) 0.25f else 0f)
        if (rng.nextFloat() < burnChance) { inflict(Status.BURN, 3); say("It catches fire.") }
        if (player.has(Perk.SWIFT) && hp > 0 && rng.nextFloat() < 0.15f) { say("Grief moves you again!"); return ev }
        return finishPlayer(ev)
    }

    fun skill(s: SkillId): List<BEvent> {
        val ev = mutableListOf<BEvent>()
        if (phase != Phase.PLAYER) return ev
        val cost = player.skillCost(s)
        if (player.mp < cost) { say("Not enough Will."); return ev }
        player.mp -= cost
        ev.add(BEvent(BEvent.Kind.CAST, text = s.title))
        when (s) {
            SkillId.REND -> { val d = hitEnemy(player.attack * 0.9f, ev = ev); inflict(Status.BLEED, 3); say("Rend tears the $name for $d. It bleeds.") }
            SkillId.HYMN -> {
                var h = (player.maxHp * 0.3f).roundToInt()
                if (playerStatus.containsKey(Status.ROT)) h /= 2
                player.hp = min(player.maxHp, player.hp + h)
                ev.add(BEvent(BEvent.Kind.PLAYER_HEAL, h)); say("The Grave Hymn knits you closed. +$h HP.")
            }
            SkillId.CINDER -> { val d = hitEnemy(player.spell * 1.3f, ev = ev); inflict(Status.BURN, 3); say("Cinder Psalm scorches the $name for $d.") }
            SkillId.WARD -> { ward = (player.maxHp * 0.25f * (if (player.has(Perk.WARDWEAVER)) 2f else 1f)).roundToInt(); playerStatus[Status.WARD] = 2; say("A ward of black ink wraps you ($ward).") }
            SkillId.REMEMBER -> {
                val h = player.maxHp / 2
                player.hp = min(player.maxHp, player.hp + h)
                listOf(Status.BLEED, Status.BURN, Status.ROT, Status.WEAK, Status.STUN).forEach { playerStatus.remove(it) }
                ev.add(BEvent(BEvent.Kind.PLAYER_HEAL, h)); say("You remember who you were. +$h HP, afflictions gone.")
            }
            SkillId.HUSH -> {
                val ok = if (isBoss) rng.nextFloat() < 0.45f else rng.nextFloat() < 0.9f
                if (ok) { enemyStatus[Status.STUN] = 1; say("You press a finger to its lips. The $name is stunned.") } else say("The $name will not be hushed.")
            }
            SkillId.UNNAME -> { val d = hitEnemy(player.attack * 3f, ev = ev); say("You speak what it forgot it was. $d damage.") }
            SkillId.REQUIEM -> {
                val missing = (maxHp - hp).toFloat()
                val d = hitEnemy(player.spell * 1.5f + missing * 0.35f, ignoreDef = true, ev = ev)
                say("Requiem: $d.")
            }
        }
        return finishPlayer(ev)
    }

    fun item(id: String): List<BEvent> {
        val ev = mutableListOf<BEvent>()
        if (phase != Phase.PLAYER || !player.has(id)) return ev
        val it = ITEMS[id] ?: return ev
        player.remove(id)
        when (id) {
            "tallow", "tallow2", "tallow3" -> {
                var h = it.power; if (playerStatus.containsKey(Status.ROT)) h /= 2
                player.hp = min(player.maxHp, player.hp + h); ev.add(BEvent(BEvent.Kind.PLAYER_HEAL, h)); say("You drink the ${it.name}. +$h HP.")
            }
            "wine", "wine2" -> { player.mp = min(player.maxMp, player.mp + it.power); say("${it.name}. +${it.power} Will.") }
            "salt" -> { listOf(Status.BLEED, Status.BURN, Status.ROT, Status.WEAK).forEach { s -> playerStatus.remove(s) }; say("Ash Salt burns the affliction out.") }
            "shard" -> { val d = hitEnemy(it.power.toFloat(), ignoreDef = true, ev = ev, canCrit = false); say("The Bell Shard screams through the $name for $d.") }
            "oil" -> { player.dread = max(0, player.dread - it.power); say("Your lantern flares. Dread eases.") }
            else -> { player.add(id); return ev }
        }
        return finishPlayer(ev)
    }

    fun defend(): List<BEvent> {
        if (phase != Phase.PLAYER) return emptyList()
        defending = true
        player.mp = min(player.maxMp, player.mp + 3)
        say("You brace yourself. (+3 Will)")
        return finishPlayer(mutableListOf())
    }

    fun flee(): List<BEvent> {
        if (phase != Phase.PLAYER) return emptyList()
        if (isBoss) { say("There is no fleeing this."); return emptyList() }
        val chance = if (player.has(Perk.PILGRIM)) 1f else 0.55f + player.graceT * 0.015f
        if (rng.nextFloat() < chance) {
            phase = Phase.FLED; say("You slip away into the dark.")
            return listOf(BEvent(BEvent.Kind.TEXT, text = "fled"))
        }
        say("You fail to escape!")
        return finishPlayer(mutableListOf())
    }

    private fun inflict(s: Status, turns: Int) { enemyStatus[s] = max(enemyStatus[s] ?: 0, turns) }

    private fun finishPlayer(ev: MutableList<BEvent>): List<BEvent> {
        if (hp <= 0) { phase = Phase.WON; say("The $name is unmade."); return ev }
        phase = Phase.ENEMY
        return ev
    }

    // ---------------------------------------------------------------- enemy turn
    fun enemyTurn(): List<BEvent> {
        val ev = mutableListOf<BEvent>()
        if (phase != Phase.ENEMY) return ev
        turn++
        // damage over time on the enemy
        val burnMul = if (player.tongues[1]) 1.5f else 1f
        enemyStatus[Status.BLEED]?.let { val d = max(1, (player.attack * 0.25f * (if (player.has(Perk.BLOODLET)) 2f else 1f)).roundToInt()); hp = max(0, hp - d); ev.add(BEvent(BEvent.Kind.ENEMY_HIT, d)); say("It bleeds for $d.") }
        enemyStatus[Status.BURN]?.let { val d = max(1, (player.spell * 0.35f * burnMul).roundToInt()); hp = max(0, hp - d); ev.add(BEvent(BEvent.Kind.ENEMY_HIT, d)); say("It burns for $d.") }
        tick(enemyStatus)
        if (hp <= 0) { phase = Phase.WON; say("The $name is unmade."); return ev }

        if (enemyStatus.remove(Status.STUN) != null) {
            say("The $name is stunned and does nothing.")
        } else {
            act(intent, ev)
        }
        if (hp <= 0) { phase = Phase.WON; say("The $name is unmade."); return ev }
        defending = false
        if (player.hp <= 0 && player.has(Perk.SECOND) && !secondUsed) { secondUsed = true; player.hp = 1; say("Second Wind: you refuse to fall.") }
        if (player.hp <= 0) { phase = Phase.LOST; return ev }

        // start of the player's turn: their afflictions
        playerStatus[Status.BLEED]?.let { val d = max(1, (atk * 0.3f).roundToInt()); damagePlayer(d, ev, "You bleed") }
        playerStatus[Status.BURN]?.let { val d = max(1, (atk * 0.35f).roundToInt()); damagePlayer(d, ev, "You burn") }
        playerStatus[Status.ROT]?.let { if (!player.tongues[0]) { val d = max(1, (atk * 0.3f).roundToInt()); damagePlayer(d, ev, "You rot") } }
        if (player.tongues[3]) player.mp = min(player.maxMp, player.mp + 2)
        if (player.grief[4] && player.hp > 0) player.hp = min(player.maxHp, player.hp + player.maxHp / 20)
        tick(playerStatus)
        if (playerStatus[Status.WARD] == null) ward = 0
        if (player.hp <= 0) { phase = Phase.LOST; return ev }

        intent = pickIntent()
        phase = if (playerStatus.remove(Status.STUN) != null) {
            say("You are stunned and lose your turn.")
            Phase.ENEMY
        } else Phase.PLAYER
        return ev
    }

    private fun tick(m: HashMap<Status, Int>) {
        val it = m.entries.iterator()
        while (it.hasNext()) {
            val e = it.next()
            if (e.key == Status.STUN) continue
            e.setValue(e.value - 1)
            if (e.value <= 0) it.remove()
        }
    }

    private fun damagePlayer(d0: Int, ev: MutableList<BEvent>, what: String) {
        var d = d0
        if (ward > 0) { val a = min(ward, d); ward -= a; d -= a }
        player.hp = max(0, player.hp - d)
        ev.add(BEvent(BEvent.Kind.PLAYER_HIT, d))
        say("$what for $d.")
    }

    private fun act(m: Move, ev: MutableList<BEvent>) {
        ev.add(BEvent(BEvent.Kind.ENEMY_ACTS, text = m.name))
        fun strike(mult: Float): Int {
            if (rng.nextFloat() < player.evade) { ev.add(BEvent(BEvent.Kind.MISS)); say("The $name ${m.verb}, but you twist away."); return 0 }
            var dmg = atk * mult * roll() - player.defense * 0.6f
            if (defending) dmg *= 0.5f
            var d = max(1, dmg.roundToInt())
            if (ward > 0) { val a = min(ward, d); ward -= a; d -= a }
            player.hp = max(0, player.hp - d)
            ev.add(BEvent(BEvent.Kind.PLAYER_HIT, d))
            say("The $name ${m.verb}. $d damage.")
            if (player.has(Perk.THORNS) && d > 0) { val back = max(1, d / 5); hp = max(0, hp - back); say("Your thorns bite back for $back.") }
            return d
        }
        fun afflict(s: Status, turns: Int) {
            if (s == Status.ROT && player.tongues[0]) return
            playerStatus[s] = max(playerStatus[s] ?: 0, turns)
        }
        when (m.kind) {
            MoveKind.HIT, MoveKind.HEAVY -> strike(m.power)
            MoveKind.BLEED -> if (strike(m.power) > 0) afflict(Status.BLEED, 3)
            MoveKind.BURN -> if (strike(m.power) > 0) afflict(Status.BURN, 3)
            MoveKind.ROT -> if (strike(m.power) > 0) afflict(Status.ROT, 4)
            MoveKind.STUN -> {
                if (rng.nextFloat() < 0.55f && !defending && !player.has(Perk.DEAF)) { afflict(Status.STUN, 1); say("The $name ${m.verb}. You are stunned.") }
                else say("The $name ${m.verb}, but you hold on to yourself.")
            }
            MoveKind.DRAIN -> { val d = strike(m.power); if (d > 0) { hp = min(maxHp, hp + d / 2); ev.add(BEvent(BEvent.Kind.ENEMY_HEAL, d / 2)) } }
            MoveKind.GUARD -> { def += 3 + tier; say("The $name ${m.verb}. (defence up)") }
            MoveKind.HEAL -> { val h = (maxHp * m.power).roundToInt(); hp = min(maxHp, hp + h); ev.add(BEvent(BEvent.Kind.ENEMY_HEAL, h)); say("The $name ${m.verb}. +$h.") }
            MoveKind.WEAKEN -> { afflict(Status.WEAK, 3); say("The $name ${m.verb}. You feel weak.") }
        }
    }

    fun statusLine(map: Map<Status, Int>): String =
        map.entries.filter { it.key != Status.STUN || it.value > 0 }.joinToString("  ") { "${it.key.label} ${it.value}" }
}
