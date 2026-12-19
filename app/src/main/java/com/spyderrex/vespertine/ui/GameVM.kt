package com.spyderrex.vespertine.ui

import android.app.Application
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.spyderrex.vespertine.engine.Director
import com.spyderrex.vespertine.game.BEvent
import com.spyderrex.vespertine.game.Battle
import com.spyderrex.vespertine.game.Game
import com.spyderrex.vespertine.game.Perk
import com.spyderrex.vespertine.game.SkillId
import com.spyderrex.vespertine.gl.RenderSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.random.Random

enum class Mode { TITLE, INTRO, EXPLORE, MENU, SHOP, ENDING, HELP }

class GameVM(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("vespertine", Context.MODE_PRIVATE)
    private val saveFile = File(app.filesDir, "save2.json")
    val director = Director()
    val settings = RenderSettings()

    var game: Game? = null
        private set
    private var backdrop: Game? = null

    var mode by mutableStateOf(Mode.TITLE)
    var tick by mutableIntStateOf(0)
    var animating by mutableStateOf(false)
    var battleResult by mutableStateOf<List<String>?>(null)
    var toast by mutableStateOf<String?>(null)
    var cols by mutableIntStateOf(prefs.getInt("cols3", 300))
    var brightness by mutableFloatStateOf(prefs.getFloat("bright", 1f))
    var zoom by mutableFloatStateOf(prefs.getFloat("zoom", 1f))
    var quality by mutableIntStateOf(prefs.getInt("quality", 0))
    var backing by mutableFloatStateOf(prefs.getFloat("backing", 0.22f))
    var hasSave by mutableStateOf(saveFile.exists())
    var introPage by mutableIntStateOf(0)
    var loading by mutableStateOf(false)
    var crashReport by mutableStateOf(CrashLog.read())

    fun dismissCrash() { crashReport = null; CrashLog.clear() }

    /** Runs a game action; if something goes wrong it is recorded instead of crashing the app. */
    private inline fun guard(where: String, block: () -> Unit) {
        try { block() } catch (e: Throwable) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            CrashLog.nonFatal(where, e)
            crashReport = CrashLog.read()
            animating = false
        }
    }

    init {
        settings.cols = cols; settings.brightness = brightness; settings.zoom = zoom
        settings.quality = quality; settings.backing = backing
        viewModelScope.launch {
            val g = withContext(Dispatchers.Default) {
                Game(77).also { val v = it.world.villages[0]; it.px = v.x - 1; it.py = v.y + 3; it.facing = 0; it.camDir = 0; it.turn = 160 }
            }
            backdrop = g
            if (game == null) director.snap = g.snapshot()
        }
    }

    fun refresh() { tick++ }

    // ------------------------------------------------------------------ title
    fun newGame() {
        if (loading) return
        loading = true
        viewModelScope.launch {
            val g = withContext(Dispatchers.Default) { Game(Random.nextInt(1, 999_999)).also { it.camDir = it.facing } }
            game = g
            battleResult = null
            introPage = 0
            loading = false
            mode = Mode.INTRO
            sync()
            save()
        }
    }

    fun nextIntro(pages: Int) {
        if (introPage < pages - 1) introPage++ else { mode = Mode.EXPLORE; sync() }
    }

    fun continueGame() {
        if (loading) return
        loading = true
        viewModelScope.launch {
            val g = withContext(Dispatchers.Default) { Save.read(saveFile) }
            loading = false
            if (g == null) { toast = "The save could not be read."; return@launch }
            game = g
            battleResult = null
            mode = Mode.EXPLORE
            sync()
        }
    }

    fun toTitle() {
        game?.let { if (it.battle == null && it.ending == null) save() }
        game = null
        mode = Mode.TITLE
        backdrop?.let { director.snap = it.snapshot() }
        hasSave = saveFile.exists()
        refresh()
    }

    fun save() {
        val g = game ?: return
        try { Save.write(g, saveFile); hasSave = true } catch (e: Exception) { toast = "Saving failed." }
    }

    fun changeDetail(c: Int) { cols = c; settings.cols = c; prefs.edit().putInt("cols3", c).apply() }
    fun setBright(b: Float) { brightness = b; settings.brightness = b; prefs.edit().putFloat("bright", b).apply() }
    fun changeQuality(q: Int) { quality = q; settings.quality = q; prefs.edit().putInt("quality", q).apply() }
    fun changeBacking(b: Float) { backing = b; settings.backing = b; prefs.edit().putFloat("backing", b).apply() }
    fun changeZoom(z: Float) { zoom = z; settings.zoom = z; prefs.edit().putFloat("zoom", z).apply() }

    // ------------------------------------------------------------------ exploring
    /** Push the game state to the renderer and the UI. */
    fun sync() {
        val g = game ?: return
        director.snap = g.snapshot()
        if ("save_request" in g.flags) { g.flags.remove("save_request"); save(); toast = "Saved at the shrine." }
        if (g.ending != null && g.ending != "choice") mode = Mode.ENDING
        if (g.shop != null && mode == Mode.EXPLORE) mode = Mode.SHOP
        refresh()
    }

    private fun canAct() = game != null && mode == Mode.EXPLORE && !animating && battleResult == null

    fun move(rel: Int) = guard("move") { if (canAct()) { game!!.step(rel); afterAction() } }
    fun turnLeft() { if (!canAct()) return; game!!.turnLeft(); sync() }
    fun turnRight() { if (!canAct()) return; game!!.turnRight(); sync() }

    /** Stick direction relative to the camera: 0 up (away), 1 right, 2 down (toward), 3 left. */
    fun stick(rel: Int) = guard("walk") {
        if (rel in 0..3 && canAct()) {
            val g = game!!
            g.walk((g.camDir + rel) % 4)
            afterAction()
        }
    }

    /** Spin the camera a quarter turn; works while exploring. */
    fun rotateCamera(delta: Int) {
        val g = game ?: return
        if (g.battle != null) return
        g.rotateCam(delta); sync()
    }
    fun interact() = guard("interact") { if (canAct()) { game!!.interact(); afterAction() } }

    private fun afterAction() {
        sync()
        val g = game ?: return
        if (g.battle != null) onBattleStart()
    }

    fun choose(i: Int) = guard("dialogue") {
        val d = game?.dialogue
        if (d != null) { d.choices.getOrNull(i)?.action?.invoke(); afterAction() }
    }

    fun closeShop() = guard("shop") { game?.closeShop(); mode = Mode.EXPLORE; sync() }

    fun choosePerk(p: Perk) = guard("perk") { game?.choosePerk(p); sync() }

    // ------------------------------------------------------------------ battle
    private fun onBattleStart() {
        val g = game ?: return
        val e = g.battleEntity ?: return
        director.trigger(e.id, "text:!")
        refresh()
    }

    private fun play(events: List<BEvent>) {
        val g = game ?: return
        val pid = g.playerId
        val eid = g.battleEntity?.id ?: return
        for (e in events) {
            when (e.kind) {
                BEvent.Kind.ENEMY_HIT -> {
                    director.trigger(pid, "attack")
                    director.trigger(eid, "hurt")
                    director.trigger(eid, if (e.crit) "crit:${e.amount}!" else "dmg:${e.amount}")
                }
                BEvent.Kind.PLAYER_HIT -> { director.trigger(pid, "hurt"); director.trigger(pid, "hit:-${e.amount}") }
                BEvent.Kind.ENEMY_HEAL -> director.trigger(eid, "heal:+${e.amount}")
                BEvent.Kind.PLAYER_HEAL -> director.trigger(pid, "heal:+${e.amount}")
                BEvent.Kind.MISS -> director.trigger(pid, "text:miss")
                BEvent.Kind.ENEMY_ACTS -> director.trigger(eid, "attack")
                BEvent.Kind.CAST -> { director.trigger(pid, "cast"); if (e.text.isNotEmpty()) director.trigger(pid, "text:${e.text}") }
                BEvent.Kind.TEXT -> {}
            }
        }
    }

    /** Runs a player action, then the enemy's reply, with animation timing. */
    fun act(action: (Battle) -> List<BEvent>) {
        val g = game ?: return
        val b = g.battle ?: return
        if (animating || b.phase != Battle.Phase.PLAYER) return
        animating = true
        viewModelScope.launch { guard("battle") {
            val ev = action(b)
            if (ev.isEmpty() && b.phase == Battle.Phase.PLAYER) { animating = false; refresh(); return@launch }
            play(ev); refresh()
            delay(if (ev.any { it.kind == BEvent.Kind.CAST }) 750 else 560)
            var guard = 0
            while (b.phase == Battle.Phase.ENEMY && guard++ < 4) {
                delay(220)
                val ev2 = b.enemyTurn()
                val acts = ev2.indexOfFirst { it.kind == BEvent.Kind.ENEMY_ACTS }
                if (acts >= 0) {
                    play(ev2.subList(0, acts + 1)); refresh()
                    delay(360)
                    play(ev2.subList(acts + 1, ev2.size))
                } else play(ev2)
                refresh()
                delay(560)
            }
            when (b.phase) {
                Battle.Phase.WON -> {
                    g.battleEntity?.let { director.trigger(it.id, "death") }
                    delay(1500)
                    battleResult = g.finishBattle()
                    sync()
                }
                Battle.Phase.LOST -> {
                    director.trigger(g.playerId, "death")
                    delay(1400)
                    battleResult = g.finishBattle()
                    sync()
                }
                Battle.Phase.FLED -> { g.finishBattle(); sync(); save() }
                else -> {}
            }
            animating = false
            refresh()
        } }
    }

    fun attack() = act { it.attack() }
    fun skill(s: SkillId) = act { it.skill(s) }
    fun item(id: String) = act { it.item(id) }
    fun defend() = act { it.defend() }
    fun flee() = act { it.flee() }

    fun dismissResult() = guard("result") { dismissResultInner() }

    private fun dismissResultInner() {
        battleResult = null
        val g = game ?: return
        if (g.ending == "choice") { mode = Mode.ENDING; refresh(); return }
        if (g.pendingMourner >= 0 && g.dialogue == null) g.dialogue = g.mournerChoice()
        sync()
        save()
    }

    fun chooseEnding(which: String) {
        game?.chooseEnding(which)
        try { saveFile.delete() } catch (_: Exception) {}
        hasSave = false
        mode = Mode.ENDING
        refresh()
    }
}
