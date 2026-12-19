package com.spyderrex.vespertine.ui

import android.app.Application
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.spyderrex.vespertine.engine.Creatures
import com.spyderrex.vespertine.engine.Floors
import com.spyderrex.vespertine.engine.RSprite
import com.spyderrex.vespertine.game.BEvent
import com.spyderrex.vespertine.game.Battle
import com.spyderrex.vespertine.game.Game
import com.spyderrex.vespertine.game.Region
import com.spyderrex.vespertine.game.SkillId
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import kotlin.random.Random

enum class Mode { TITLE, EXPLORE, MENU, SHOP, ENDING, HELP }

class GameVM(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("vespertine", Context.MODE_PRIVATE)
    private val saveFile = File(app.filesDir, "save.json")
    val render = RenderState()
    var game: Game? = null
        private set

    var mode by mutableStateOf(Mode.TITLE)
    var tick by mutableIntStateOf(0)                 // bump to recompose
    var animating by mutableStateOf(false)
    var battleResult by mutableStateOf<List<String>?>(null)
    var toast by mutableStateOf<String?>(null)
    var cols by mutableIntStateOf(prefs.getInt("cols", 60))
    var hasSave by mutableStateOf(saveFile.exists())

    init {
        render.cols = cols
        render.scene = RenderState.Scene.TITLE
        render.model = Creatures.VEILED_MOTHER
    }

    fun refresh() { tick++ }

    // ------------------------------------------------------------------ title
    fun newGame() {
        val g = Game(Random.nextInt(1, 999_999))
        game = g
        battleResult = null
        enterExplore(snap = true)
        save()
    }

    fun continueGame() {
        val g = Save.read(saveFile)
        if (g == null) { toast = "The save could not be read."; return }
        game = g
        battleResult = null
        enterExplore(snap = true)
    }

    fun toTitle() {
        game?.let { if (it.battle == null && it.ending == null) save() }
        mode = Mode.TITLE
        render.scene = RenderState.Scene.TITLE
        render.model = Creatures.VEILED_MOTHER
        hasSave = saveFile.exists()
        refresh()
    }

    fun save() {
        val g = game ?: return
        try { Save.write(g, saveFile); hasSave = true } catch (e: Exception) { toast = "Saving failed." }
    }

    fun setQuality(c: Int) {
        cols = c; render.cols = c
        prefs.edit().putInt("cols", c).apply()
    }

    // ------------------------------------------------------------------ exploring
    private fun enterExplore(snap: Boolean = false) {
        val g = game ?: return
        mode = Mode.EXPLORE
        render.world = g.world
        render.scene = RenderState.Scene.EXPLORE
        sync(snap)
    }

    private val spriteBuf = ArrayList<RSprite>()

    /** Push the game state to the renderer and the UI. */
    fun sync(snap: Boolean = false) {
        val g = game ?: return
        render.targetX = g.px + 0.5f
        render.targetY = g.py + 0.5f
        render.targetAngle = g.angleFor(g.facing)
        if (snap) render.snapCamera = true
        g.sprites(spriteBuf)
        render.sprites = ArrayList(spriteBuf)
        g.lighting(render.lighting)
        if ("save_request" in g.flags) { g.flags.remove("save_request"); save() }
        if (g.battle != null && render.scene != RenderState.Scene.BATTLE) enterBattle()
        if (g.ending != null && g.ending != "choice") mode = Mode.ENDING
        refresh()
    }

    fun move(rel: Int) { val g = game ?: return; if (animating) return; g.step(rel); sync() }
    fun turnLeft() { game?.turnLeft(); sync() }
    fun turnRight() { game?.turnRight(); sync() }
    fun interact() { game?.interact(); sync() }

    fun choose(i: Int) {
        val d = game?.dialogue ?: return
        d.choices.getOrNull(i)?.action?.invoke()
        if (game?.shop != null) mode = Mode.SHOP
        sync()
    }

    fun closeShop() { game?.closeShop(); mode = Mode.EXPLORE; sync() }

    // ------------------------------------------------------------------ battle
    private fun enterBattle() {
        val g = game ?: return
        val b = g.battle ?: return
        render.model = if (b.isBoss) Creatures.BOSSES[b.model] else Creatures.SPECIES[b.model]
        val r = g.world.regionAt(g.px, g.py)
        val bd = render.backdrop
        when (r) {
            Region.SALTGRAVE -> { bd.floorR = 0.12f; bd.floorG = 0.13f; bd.floorB = 0.12f; bd.fogR = 0.03f; bd.fogG = 0.045f; bd.fogB = 0.05f; bd.floorStyle = Floors.MARSH }
            Region.CANDLEWOOD -> { bd.floorR = 0.16f; bd.floorG = 0.12f; bd.floorB = 0.07f; bd.fogR = 0.06f; bd.fogG = 0.035f; bd.fogB = 0.02f; bd.floorStyle = Floors.WAX }
            Region.OSSUARY -> { bd.floorR = 0.16f; bd.floorG = 0.15f; bd.floorB = 0.12f; bd.fogR = 0.04f; bd.fogG = 0.04f; bd.fogB = 0.035f; bd.floorStyle = Floors.BONE }
            Region.ASHEN -> { bd.floorR = 0.12f; bd.floorG = 0.1f; bd.floorB = 0.09f; bd.fogR = 0.07f; bd.fogG = 0.04f; bd.fogB = 0.03f; bd.floorStyle = Floors.ASH }
            else -> { bd.floorR = 0.1f; bd.floorG = 0.1f; bd.floorB = 0.12f; bd.fogR = 0.035f; bd.fogG = 0.035f; bd.fogB = 0.05f; bd.floorStyle = Floors.STONE }
        }
        render.deathAt = -10f
        render.scene = RenderState.Scene.BATTLE
        refresh()
    }

    private fun play(events: List<BEvent>) {
        val now = render.now
        for (e in events) {
            when (e.kind) {
                BEvent.Kind.ENEMY_HIT -> {
                    render.hurtAt = now
                    render.floaters.add(Floater((if (e.crit) "*${e.amount}*" else "${e.amount}"), 0.5f + (Random.nextFloat() - 0.5f) * 0.2f, 0.35f,
                        if (e.crit) 0xFFFFE070.toInt() else 0xFFFFFFFF.toInt(), 1.1f, -3f))
                    for (k in 0 until 6) render.floaters.add(Floater(listOf("*", "+", "'", "`", ".")[k % 5], 0.5f + (Random.nextFloat() - 0.5f) * 0.3f,
                        0.45f + (Random.nextFloat() - 0.5f) * 0.3f, 0xFFFFF0B0.toInt(), 0.4f, -2f))
                }
                BEvent.Kind.PLAYER_HIT -> {
                    render.shakeAt = now; render.redAt = now
                    render.floaters.add(Floater("-${e.amount}", 0.5f, 0.85f, 0xFFFF5555.toInt(), 1.1f, -2f))
                }
                BEvent.Kind.ENEMY_HEAL -> render.floaters.add(Floater("+${e.amount}", 0.5f, 0.3f, 0xFF77DD88.toInt(), 1f))
                BEvent.Kind.PLAYER_HEAL -> render.floaters.add(Floater("+${e.amount}", 0.5f, 0.8f, 0xFF77DD88.toInt(), 1f))
                BEvent.Kind.MISS -> render.floaters.add(Floater("miss", 0.5f, 0.8f, 0xFFAAAAAA.toInt(), 0.9f))
                BEvent.Kind.ENEMY_ACTS -> render.attackAt = now
                BEvent.Kind.CAST -> { render.castAt = now; render.floaters.add(Floater(e.text, 0.5f, 0.9f, 0xFF9FC0FF.toInt(), 1.2f, -3f)) }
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
        viewModelScope.launch {
            val ev = action(b)
            if (ev.isEmpty() && b.phase == Battle.Phase.PLAYER) { animating = false; refresh(); return@launch }
            play(ev); refresh()
            delay(if (ev.any { it.kind == BEvent.Kind.CAST }) 700 else 480)
            // enemy turns (more than one if the player is stunned)
            var guard = 0
            while (b.phase == Battle.Phase.ENEMY && guard++ < 4) {
                delay(250)
                val ev2 = b.enemyTurn()
                val acts = ev2.indexOfFirst { it.kind == BEvent.Kind.ENEMY_ACTS }
                if (acts >= 0) {
                    play(ev2.subList(0, acts + 1)); refresh()
                    delay(330)
                    play(ev2.subList(acts + 1, ev2.size))
                } else play(ev2)
                refresh()
                delay(520)
            }
            when (b.phase) {
                Battle.Phase.WON -> {
                    render.deathAt = render.now
                    delay(1500)
                    battleResult = g.finishBattle()
                }
                Battle.Phase.LOST -> {
                    delay(600)
                    render.scene = RenderState.Scene.BLACK
                    delay(700)
                    battleResult = g.finishBattle()
                }
                Battle.Phase.FLED -> {
                    g.finishBattle()
                    leaveBattle()
                }
                else -> {}
            }
            animating = false
            refresh()
        }
    }

    fun attack() = act { it.attack() }
    fun skill(s: SkillId) = act { it.skill(s) }
    fun item(id: String) = act { it.item(id) }
    fun defend() = act { it.defend() }
    fun flee() = act { it.flee() }

    fun dismissResult() {
        battleResult = null
        leaveBattle()
    }

    private fun leaveBattle() {
        val g = game ?: return
        if (g.ending == "choice") {
            render.scene = RenderState.Scene.BATTLE
            render.model = Creatures.VESPER
            render.deathAt = render.now
            mode = Mode.ENDING
            refresh(); return
        }
        enterExplore(snap = true)
        save()
    }

    fun chooseEnding(silence: Boolean) {
        game?.chooseEnding(silence)
        try { saveFile.delete() } catch (_: Exception) {}
        hasSave = false
        refresh()
    }
}
