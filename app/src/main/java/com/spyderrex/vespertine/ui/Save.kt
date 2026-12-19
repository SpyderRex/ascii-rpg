package com.spyderrex.vespertine.ui

import com.spyderrex.vespertine.game.EKind
import com.spyderrex.vespertine.game.Game
import com.spyderrex.vespertine.game.Perk
import com.spyderrex.vespertine.game.SkillId
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Saves the seed plus everything that changed; maps regenerate from the seed. */
object Save {
    const val VERSION = 2

    fun write(g: Game, file: File) {
        val p = g.player
        val o = JSONObject()
        o.put("v", VERSION).put("seed", g.seed)
        o.put("px", g.px).put("py", g.py).put("facing", g.facing).put("cam", g.camDir).put("turn", g.turn).put("level", g.levelKey)
        o.put("restKey", g.restKey).put("restX", g.restX).put("restY", g.restY)
        o.put("nextId", g.nextId).put("mourner", g.pendingMourner)
        val pl = JSONObject()
        pl.put("level", p.level).put("xp", p.xp).put("silver", p.silver)
        pl.put("might", p.might).put("grace", p.grace).put("vigor", p.vigor).put("will", p.will)
        pl.put("hp", p.hp).put("mp", p.mp).put("dread", p.dread)
        pl.put("weapon", p.weapon).put("armor", p.armor).put("charm", p.charm ?: "")
        pl.put("inv", JSONObject().apply { p.inv.forEach { (k, v) -> put(k, v) } })
        pl.put("skills", JSONArray(p.skills.map { it.name }))
        pl.put("tongues", JSONArray(p.tongues.toList()))
        pl.put("grief", JSONArray(p.grief.toList()))
        pl.put("mercy", p.mercy).put("pendingPerks", p.pendingPerks)
        pl.put("perks", JSONArray(p.perks.map { it.name }))
        o.put("player", pl)
        o.put("quests", JSONObject().apply { g.questProgress.forEach { (k, v) -> put(k, v) } })
        o.put("flags", JSONArray(g.flags.filter { it != "save_request" }))
        val lvls = JSONObject()
        for ((key, lv) in g.levels) {
            val ents = JSONArray()
            for (e in lv.entities) {
                ents.put(JSONObject().put("id", e.id).put("k", e.kind.name).put("x", e.x).put("y", e.y)
                    .put("seed", e.seed).put("sp", e.species).put("lv", e.level).put("b", e.boss).put("a", e.alive)
                    .put("o", e.opened).put("n", e.name).put("el", e.elite).put("w", e.warden)
                    .put("t", e.target).put("tx", e.tx).put("ty", e.ty).put("f", e.facing))
            }
            lvls.put(key.toString(), ents)
        }
        o.put("levels", lvls)
        val tmp = File(file.path + ".tmp")
        tmp.writeText(o.toString())
        if (!tmp.renameTo(file)) { file.writeText(tmp.readText()); tmp.delete() }
    }

    fun read(file: File): Game? = try {
        val o = JSONObject(file.readText())
        if (o.optInt("v") != VERSION) null else {
            val g = Game(o.getInt("seed"))
            g.messages.clear()
            val pl = o.getJSONObject("player")
            val p = g.player
            p.level = pl.getInt("level"); p.xp = pl.getInt("xp"); p.silver = pl.getInt("silver")
            p.might = pl.getInt("might"); p.grace = pl.getInt("grace"); p.vigor = pl.getInt("vigor"); p.will = pl.getInt("will")
            p.weapon = pl.getString("weapon"); p.armor = pl.getString("armor")
            p.charm = pl.optString("charm").ifEmpty { null }
            p.inv.clear()
            val inv = pl.getJSONObject("inv")
            for (k in inv.keys()) p.inv[k] = inv.getInt(k)
            p.skills.clear()
            val sk = pl.getJSONArray("skills")
            for (i in 0 until sk.length()) runCatching { p.skills.add(SkillId.valueOf(sk.getString(i))) }
            val tg = pl.getJSONArray("tongues")
            for (i in 0 until minOf(5, tg.length())) p.tongues[i] = tg.getBoolean(i)
            val gr = pl.optJSONArray("grief")
            if (gr != null) for (i in 0 until minOf(5, gr.length())) p.grief[i] = gr.getBoolean(i)
            p.mercy = pl.optInt("mercy"); p.pendingPerks = pl.optInt("pendingPerks")
            val pk = pl.optJSONArray("perks")
            if (pk != null) for (i in 0 until pk.length()) runCatching { p.perks.add(Perk.valueOf(pk.getString(i))) }
            p.hp = pl.getInt("hp"); p.mp = pl.getInt("mp"); p.dread = pl.getInt("dread")
            val q = o.getJSONObject("quests")
            for (k in q.keys()) g.questProgress[k] = q.getInt(k)
            val fl = o.getJSONArray("flags")
            for (i in 0 until fl.length()) g.flags.add(fl.getString(i))
            if ("gate" in g.flags) g.openGate()
            val lvls = o.getJSONObject("levels")
            for (k in lvls.keys()) {
                val key = k.toInt()
                val lv = g.levelFor(key)
                val ents = lvls.getJSONArray(k)
                for (i in 0 until ents.length()) {
                    val e = ents.getJSONObject(i)
                    g.restoreEntity(lv, e.getInt("id"), EKind.valueOf(e.getString("k")), e.getInt("x"), e.getInt("y"),
                        e.getInt("seed"), e.getInt("sp"), e.getInt("lv"), e.getInt("b"), e.getBoolean("a"), e.getBoolean("o"),
                        e.optString("n"), e.optBoolean("el"), e.optBoolean("w"), e.optInt("t"), e.optInt("tx"), e.optInt("ty"), e.optInt("f", 2))
                }
            }
            if ("gate" in g.flags) g.openGate()
            g.levelFor(o.getInt("level"))
            g.levelKey = o.getInt("level")
            g.px = o.getInt("px"); g.py = o.getInt("py"); g.facing = o.getInt("facing"); g.camDir = o.optInt("cam", g.facing); g.turn = o.getInt("turn")
            g.restKey = o.getInt("restKey"); g.restX = o.getInt("restX"); g.restY = o.getInt("restY")
            g.levelFor(g.restKey)
            g.nextId = maxOf(g.nextId, o.optInt("nextId", g.nextId))
            g.pendingMourner = o.optInt("mourner", -1)
            if (g.pendingMourner >= 0) g.dialogue = g.mournerChoice()
            g.mapVersion++
            g.say("You remember where you were.")
            g
        }
    } catch (e: Exception) {
        null
    }
}
