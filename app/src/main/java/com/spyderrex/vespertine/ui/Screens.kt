package com.spyderrex.vespertine.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.spyderrex.vespertine.engine.Floors
import com.spyderrex.vespertine.engine.MapData
import com.spyderrex.vespertine.engine.Props
import com.spyderrex.vespertine.engine.Walls
import com.spyderrex.vespertine.game.BOSSES
import com.spyderrex.vespertine.game.Battle
import com.spyderrex.vespertine.game.EKind
import com.spyderrex.vespertine.game.GRIEF_BOONS
import com.spyderrex.vespertine.game.Game
import com.spyderrex.vespertine.game.INTRO_PAGES
import com.spyderrex.vespertine.game.ITEMS
import com.spyderrex.vespertine.game.ItemType
import com.spyderrex.vespertine.game.QUESTS
import com.spyderrex.vespertine.game.SkillId
import com.spyderrex.vespertine.game.TONGUE_PERKS
import com.spyderrex.vespertine.gl.GameView
import kotlinx.coroutines.delay
import kotlin.math.abs

val Bg = Color(0xFF0A0809)
val Panel = Color(0xFF161214)
val Panel2 = Color(0xFF221C1D)
val Glass = Color(0xB3100C0D)
val Bone = Color(0xFFE6DCC6)
val Gold = Color(0xFFE8C46A)
val Blood = Color(0xFFD9473F)
val Ink = Color(0xFF7FA6E8)
val Dread = Color(0xFF9C5CC9)
val Dim = Color(0xFF8E857A)

@Composable
fun VespertineTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(primary = Gold, onPrimary = Color.Black, background = Bg, surface = Panel, onSurface = Bone, onBackground = Bone, secondary = Ink),
        content = content,
    )
}

/** Swallows every touch so nothing reaches the game view underneath. */
private fun Modifier.blockTouches(): Modifier = this.clickable(interactionSource = MutableInteractionSource(), indication = null) {}

@Composable
fun App(vm: GameVM) {
    val tick = vm.tick
    val g = vm.game
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var view by remember { mutableStateOf<GameView?>(null) }
    DisposableEffect(lifecycle, view) {
        val obs = LifecycleEventObserver { _, e ->
            when (e) { Lifecycle.Event.ON_PAUSE -> view?.onPause(); Lifecycle.Event.ON_RESUME -> view?.onResume(); else -> {} }
        }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs) }
    }
    Box(Modifier.fillMaxSize().background(Bg)) {
        // the 3D ASCII world always fills the whole screen, so opening panels never resizes it
        AndroidView(factory = { ctx -> GameView(ctx, vm.director, vm.settings).also { view = it } }, modifier = Modifier.fillMaxSize())

        val free = g != null && vm.mode == Mode.EXPLORE && g.battle == null && g.dialogue == null && vm.battleResult == null &&
            g.player.pendingPerks == 0 && !vm.animating
        if (free) Box(Modifier.fillMaxSize().swipes(vm))

        Box(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            when {
                vm.mode == Mode.TITLE -> TitleOverlay(vm)
                vm.mode == Mode.INTRO -> IntroOverlay(vm)
                g != null && (vm.mode == Mode.EXPLORE) -> {
                    if (g.battle != null) {
                        BattleTop(g.battle!!, tick)
                        BattlePanel(vm, g.battle!!, tick)
                    } else {
                        ExploreHud(vm, g, tick)
                        if (g.dialogue != null) DialogueCard(vm, g)
                        else if (g.player.pendingPerks > 0 && vm.battleResult == null) PerkCard(vm, g)
                        else if (vm.battleResult == null) Controls(vm, g, tick)
                    }
                    vm.battleResult?.let { ResultCard(vm, it) }
                }
                else -> {}
            }
        }
        when (vm.mode) {
            Mode.MENU -> if (g != null) MenuScreen(vm, g)
            Mode.SHOP -> if (g != null) ShopScreen(vm, g)
            Mode.HELP -> HelpScreen(vm)
            Mode.ENDING -> if (g != null) { if (g.ending == "choice") EndingChoice(vm, g) else if (g.ending != null) EndingScreen(vm, g.ending!!) }
            else -> {}
        }
        vm.toast?.let { msg ->
            LaunchedEffect(msg) { delay(2400); vm.toast = null }
            Box(Modifier.fillMaxSize().padding(bottom = 200.dp), contentAlignment = Alignment.BottomCenter) {
                Text(msg, color = Bone, modifier = Modifier.background(Panel2, RoundedCornerShape(8.dp)).padding(12.dp))
            }
        }
        vm.crashReport?.let { CrashCard(vm, it) }
        if (vm.loading) Box(Modifier.fillMaxSize().background(Color(0xCC000000)).blockTouches(), contentAlignment = Alignment.Center) {
            Text("The island remembers itself...", color = Dim, fontFamily = FontFamily.Serif, fontStyle = FontStyle.Italic)
        }
    }
}

private fun Modifier.swipes(vm: GameVM): Modifier = this.pointerInput(Unit) {
    var dx = 0f
    detectDragGestures(
        onDragStart = { dx = 0f },
        onDrag = { change, amount -> change.consume(); dx += amount.x },
        onDragEnd = { if (abs(dx) > 80) vm.rotateCamera(if (dx > 0) 1 else -1) },
    )
}

@Composable
private fun CrashCard(vm: GameVM, report: String) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    Box(Modifier.fillMaxSize().background(Color(0xCC000000)).blockTouches(), contentAlignment = Alignment.Center) {
        Column(Modifier.fillMaxWidth(0.8f).fillMaxHeight(0.85f).background(Panel, RoundedCornerShape(12.dp)).border(1.dp, Blood, RoundedCornerShape(12.dp)).padding(14.dp)) {
            Text("Something went wrong last time", color = Gold, fontWeight = FontWeight.Bold, fontSize = 17.sp)
            Text("Tap Copy and paste this to Claude so it can be fixed.", color = Dim, fontSize = 13.sp)
            Spacer(Modifier.height(8.dp))
            Column(Modifier.weight(1f).fillMaxWidth().background(Color.Black).padding(8.dp).verticalScroll(rememberScrollState())) {
                Text(report, color = Bone, fontSize = 10.sp, fontFamily = FontFamily.Monospace, lineHeight = 12.sp)
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = {
                    val cm = ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                    cm.setPrimaryClip(android.content.ClipData.newPlainText("Vespertine crash", report))
                    vm.toast = "Copied."
                }) { Text("Copy") }
                OutlinedButton(onClick = { vm.dismissCrash() }) { Text("Dismiss", color = Bone) }
            }
        }
    }
}

// ===================================================================== title & intro
@Composable
private fun BoxScope.TitleOverlay(vm: GameVM) {
    Row(Modifier.fillMaxSize().padding(24.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).background(Color(0x88000000), RoundedCornerShape(12.dp)).padding(horizontal = 20.dp, vertical = 14.dp)) {
            Text("VESPERTINE", color = Gold, fontSize = 46.sp, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, letterSpacing = 6.sp)
            Text("the bell that eats the world", color = Bone, fontFamily = FontFamily.Serif, fontStyle = FontStyle.Italic, fontSize = 16.sp)
        }
        Spacer(Modifier.width(40.dp))
        Column(Modifier.width(260.dp)) {
            val m = Modifier.fillMaxWidth().height(50.dp)
            if (vm.hasSave) {
                Button(onClick = { vm.continueGame() }, modifier = m) { Text("Continue", fontSize = 17.sp) }
                Spacer(Modifier.height(10.dp))
            }
            Button(onClick = { vm.newGame() }, modifier = m,
                colors = ButtonDefaults.buttonColors(containerColor = Panel2.copy(alpha = 0.92f), contentColor = Bone)) { Text(if (vm.hasSave) "Begin anew" else "Begin", fontSize = 17.sp) }
            Spacer(Modifier.height(10.dp))
            OutlinedButton(onClick = { vm.mode = Mode.HELP }, modifier = m) { Text("How to play", color = Bone) }
        }
    }
}

@Composable
private fun BoxScope.IntroOverlay(vm: GameVM) {
    Column(Modifier.fillMaxSize().background(Color(0xE6000000)).blockTouches().padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.weight(1f))
        Text(INTRO_PAGES[vm.introPage.coerceIn(0, INTRO_PAGES.size - 1)], color = Bone, fontFamily = FontFamily.Serif, fontSize = 18.sp, lineHeight = 27.sp, textAlign = TextAlign.Center)
        Spacer(Modifier.weight(1f))
        Text("${vm.introPage + 1} / ${INTRO_PAGES.size}", color = Dim, fontSize = 12.sp)
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TextButton(onClick = { vm.introPage = INTRO_PAGES.size - 1; vm.nextIntro(INTRO_PAGES.size) }) { Text("Skip", color = Dim) }
            Button(onClick = { vm.nextIntro(INTRO_PAGES.size) }) { Text(if (vm.introPage < INTRO_PAGES.size - 1) "Next" else "Rise") }
        }
        Spacer(Modifier.height(20.dp))
    }
}

// ===================================================================== explore
@Composable
private fun Bar(value: Float, color: Color, modifier: Modifier = Modifier) {
    LinearProgressIndicator(progress = { value.coerceIn(0f, 1f) }, modifier = modifier.height(6.dp), color = color, trackColor = Color(0x33FFFFFF))
}

@Composable
private fun BoxScope.ExploreHud(vm: GameVM, g: Game, tick: Int) {
    val p = g.player
    var showMap by remember { mutableStateOf(true) }
    Column(Modifier.align(Alignment.TopStart).width(270.dp).background(Color(0x99000000), RoundedCornerShape(bottomEnd = 10.dp)).padding(horizontal = 10.dp, vertical = 6.dp)) {
        Text(g.placeName(), color = Gold, fontSize = 14.sp, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold)
        Text("${g.timeName()} · Lv ${p.level} · ${p.silver} silver · Tongues ${p.tongueCount}/5", color = Dim, fontSize = 10.sp)
        Spacer(Modifier.height(3.dp))
        StatRow("HP", "${p.hp}/${p.maxHp}", p.hp / p.maxHp.toFloat(), Blood)
        StatRow("WILL", "${p.mp}/${p.maxMp}", p.mp / p.maxMp.toFloat(), Ink)
        StatRow("DREAD", "${p.dread}", p.dread / 100f, Dread)
    }
    Box(Modifier.align(Alignment.TopEnd).padding(6.dp)) {
        if (showMap) MiniMap(g, g.px, g.py, g.facing, g.levelKey, tick, Modifier.size(118.dp).clickable { showMap = false })
        else Text("map", color = Dim, fontSize = 12.sp, modifier = Modifier.background(Color(0x99000000)).clickable { showMap = true }.padding(8.dp))
    }
}

private fun Brush() = Color(0x99000000)

@Composable
private fun StatRow(k: String, v: String, f: Float, c: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("$k $v", color = Bone, fontSize = 10.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.width(88.dp))
        Bar(f, c, Modifier.weight(1f))
    }
}

private fun tileColor(m: MapData, x: Int, y: Int): Color {
    if (x < 0 || y < 0 || x >= m.width || y >= m.height) return Color(0xFF05080C)
    val wall = m.wall(x, y)
    if (wall == Walls.GATE) return Gold
    if (wall == Walls.TOWER) return Color(0xFF5A4E66)
    if (wall != 0) return Color(0xFF4A4440)
    val pr = m.prop(x, y)
    if (pr != 0 && Props.blocks(pr)) return Color(0xFF2E2A25)
    return when (m.floor(x, y)) {
        Floors.SEA -> Color(0xFF070B12); Floors.WATER -> Color(0xFF12202E); Floors.PATH -> Color(0xFF5E5040)
        Floors.ASH -> Color(0xFF3A3532); Floors.BONE -> Color(0xFF55503F); Floors.SALT -> Color(0xFF6A6C70)
        Floors.WAX -> Color(0xFF5E4C30); Floors.MARSH -> Color(0xFF222C22); Floors.STONE -> Color(0xFF34323A)
        Floors.CRYPT -> Color(0xFF2C2826); Floors.PIT -> Color(0xFF050505); Floors.BLOOD -> Color(0xFF4A1A18)
        else -> Color(0xFF26301F)
    }
}

private fun entityColor(e: com.spyderrex.vespertine.game.Entity): Color = when (e.kind) {
    EKind.MONSTER -> if (e.elite) Color(0xFFFF8A3A) else Blood; EKind.NPC -> Gold; EKind.BOSS -> Dread
    EKind.CHEST -> if (e.opened) Dim else Color(0xFFFFD27A); EKind.CAIRN -> Bone
    EKind.STAIRS_DOWN, EKind.STAIRS_UP -> Color(0xFF9FE0FF); EKind.DOOR -> if (e.opened) Dim else Color(0xFFB08040); EKind.SHRINE -> Ink
}

/** px/py/facing/tick are passed in so the map redraws whenever the player moves. */
@Composable
private fun MiniMap(g: Game, px: Int, py: Int, facing: Int, levelKey: Int, tick: Int, modifier: Modifier) {
    val map = g.level.map
    val ents = g.entities
    Canvas(modifier.border(1.dp, Color(0x55E8C46A)).background(Color(0xCC000000))) {
        @Suppress("UNUSED_VARIABLE") val k = levelKey + tick
        val r = 11
        val cell = size.width / (r * 2 + 1)
        for (dy in -r..r) for (dx in -r..r) drawRect(tileColor(map, px + dx, py + dy), Offset((dx + r) * cell, (dy + r) * cell), Size(cell + 0.5f, cell + 0.5f))
        for (e in ents) {
            if (!e.alive || abs(e.x - px) > r || abs(e.y - py) > r) continue
            drawCircle(entityColor(e), cell * 0.45f, Offset((e.x - px + r + 0.5f) * cell, (e.y - py + r + 0.5f) * cell))
        }
        val cx = (r + 0.5f) * cell; val cy = (r + 0.5f) * cell
        val path = Path()
        val s = cell * 0.95f
        when (facing) {
            0 -> { path.moveTo(cx, cy - s); path.lineTo(cx - s * 0.7f, cy + s * 0.6f); path.lineTo(cx + s * 0.7f, cy + s * 0.6f) }
            1 -> { path.moveTo(cx + s, cy); path.lineTo(cx - s * 0.6f, cy - s * 0.7f); path.lineTo(cx - s * 0.6f, cy + s * 0.7f) }
            2 -> { path.moveTo(cx, cy + s); path.lineTo(cx - s * 0.7f, cy - s * 0.6f); path.lineTo(cx + s * 0.7f, cy - s * 0.6f) }
            else -> { path.moveTo(cx - s, cy); path.lineTo(cx + s * 0.6f, cy - s * 0.7f); path.lineTo(cx + s * 0.6f, cy + s * 0.7f) }
        }
        path.close()
        drawPath(path, Color.White)
    }
}

@Composable
private fun RepeatButton(label: String, modifier: Modifier, onAct: () -> Unit) {
    val act by rememberUpdatedState(onAct)
    var pressed by remember { mutableStateOf(false) }
    LaunchedEffect(pressed) {
        if (pressed) {
            act()
            delay(330)
            while (pressed) { act(); delay(240) }
        }
    }
    Box(
        modifier
            .background(if (pressed) Color(0xCC3A3032) else Color(0x99221C1D), CircleShape)
            .border(1.dp, Color(0x44E8C46A), CircleShape)
            .pointerInput(Unit) { detectTapGestures(onPress = { pressed = true; tryAwaitRelease(); pressed = false }) },
        contentAlignment = Alignment.Center,
    ) { Text(label, color = Bone, fontSize = 20.sp) }
}

/** An on-screen thumb stick. Directions are relative to the camera; holding keeps you walking. */
@Composable
private fun Joystick(vm: GameVM, modifier: Modifier) {
    var knob by remember { mutableStateOf(Offset.Zero) }
    var dir by remember { mutableIntStateOf(-1) }
    val lastStep = remember { longArrayOf(0L) }
    LaunchedEffect(dir) {
        val d = dir          // capture now: the live value turns -1 the moment the thumb lifts
        if (d >= 0) {
            val wait = 230L - (System.currentTimeMillis() - lastStep[0])
            if (wait > 0) delay(wait)
            while (true) {
                vm.stick(d); lastStep[0] = System.currentTimeMillis()
                delay(230)
            }
        }
    }
    Box(
        modifier.pointerInput(Unit) {
            val r = size.width / 2f
            fun update(p: Offset) {
                var v = p - Offset(r, r)
                val len = v.getDistance()
                if (len > r) v = v * (r / len)
                knob = v
                val ax = abs(v.x); val ay = abs(v.y)
                dir = if (v.getDistance() < r * 0.32f) -1 else {
                    // keep the current axis unless the other is clearly stronger, so diagonals do not flicker
                    val horiz = when (dir) { 1, 3 -> ax * 1.25f >= ay; 0, 2 -> ax >= ay * 1.25f; else -> ax >= ay }
                    if (horiz) (if (v.x > 0) 1 else 3) else (if (v.y < 0) 0 else 2)
                }
            }
            awaitEachGesture {
                val down = awaitFirstDown()
                down.consume()
                update(down.position)
                while (true) {
                    val ev = awaitPointerEvent()
                    val c = ev.changes.firstOrNull { it.id == down.id } ?: break
                    if (!c.pressed) break
                    c.consume()
                    update(c.position)
                }
                knob = Offset.Zero; dir = -1
            }
        },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val r = size.width / 2f
            val c = Offset(r, r)
            drawCircle(Color(0x66000000), r, c)
            drawCircle(Color(0x55E8C46A), r, c, style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()))
            for (k in 0 until 4) {
                val ang = k * (Math.PI / 2).toFloat() - (Math.PI / 2).toFloat()
                val tip = c + Offset(kotlin.math.cos(ang), kotlin.math.sin(ang)) * (r * 0.82f)
                drawCircle(if (dir == k) Gold else Color(0x88E6DCC6), r * 0.06f, tip)
            }
            drawCircle(Color(0xCC3A3032), r * 0.38f, c + knob)
            drawCircle(Color(0x99E8C46A), r * 0.38f, c + knob, style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()))
        }
    }
}

@Composable
private fun BoxScope.Controls(vm: GameVM, g: Game, tick: Int) {
    @Suppress("UNUSED_VARIABLE") val t = tick
    Joystick(vm, Modifier.align(Alignment.BottomStart).padding(start = 22.dp, bottom = 16.dp).size(156.dp))
    // recent messages, bottom centre
    val msgs = g.messages.toList().takeLast(3)
    Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth(0.46f).padding(bottom = 8.dp).background(Color(0x77000000), RoundedCornerShape(8.dp)).padding(horizontal = 10.dp, vertical = 4.dp)) {
        for ((i, m) in msgs.withIndex()) Text(m, color = if (i == msgs.size - 1) Bone else Dim, fontSize = 12.sp, fontFamily = FontFamily.Serif, lineHeight = 15.sp, maxLines = 2)
    }
    Column(Modifier.align(Alignment.BottomEnd).padding(end = 18.dp, bottom = 14.dp), horizontalAlignment = Alignment.End) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = { vm.mode = Mode.MENU }) { Text("Menu", color = Bone) }
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                RepeatButton("\u21B6", Modifier.size(48.dp)) { vm.rotateCamera(-1) }
                RepeatButton("\u21B7", Modifier.size(48.dp)) { vm.rotateCamera(1) }
            }
            val ahead = g.facingEntity()
            val label = when (ahead?.kind) {
                EKind.NPC -> "Talk"; EKind.CHEST -> if (ahead.opened) "Empty" else "Open"; EKind.MONSTER, EKind.BOSS -> "Fight"
                EKind.CAIRN -> "Read"; EKind.STAIRS_DOWN -> "Descend"; EKind.STAIRS_UP -> "Climb"
                EKind.DOOR -> if (ahead.opened) "Enter" else "Door"; EKind.SHRINE -> "Pray"
                null -> if (g.facingWell()) "Well" else "Act"
            }
            Box(
                Modifier.size(104.dp).background(Gold, CircleShape).border(2.dp, Color(0x99FFFFFF), CircleShape).clickable { vm.interact() },
                contentAlignment = Alignment.Center,
            ) { Text(label, color = Color.Black, fontSize = 17.sp, fontWeight = FontWeight.Bold) }
        }
    }
}

@Composable
private fun BoxScope.DialogueCard(vm: GameVM, g: Game) {
    val d = g.dialogue ?: return
    Row(
        Modifier.align(Alignment.BottomCenter).fillMaxWidth(0.86f).fillMaxHeight(0.62f).padding(8.dp).blockTouches()
            .background(Color(0xF2141011), RoundedCornerShape(12.dp)).border(1.dp, Color(0x66E8C46A), RoundedCornerShape(12.dp)).padding(14.dp),
    ) {
        Column(Modifier.weight(1.4f).fillMaxHeight().verticalScroll(rememberScrollState())) {
            Text(d.speaker, color = Gold, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, fontSize = 17.sp)
            Spacer(Modifier.height(6.dp))
            Text(d.text, color = Bone, fontFamily = FontFamily.Serif, fontSize = 15.sp, lineHeight = 21.sp)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.Center) {
            for ((i, c) in d.choices.withIndex()) {
                OutlinedButton(onClick = { vm.choose(i) }, modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) { Text(c.label, color = Bone, textAlign = TextAlign.Center) }
            }
        }
    }
}

@Composable
private fun BoxScope.PerkCard(vm: GameVM, g: Game) {
    val opts = g.perkOptions()
    Column(
        Modifier.align(Alignment.BottomCenter).fillMaxWidth(0.9f).padding(8.dp).blockTouches()
            .background(Color(0xF2141011), RoundedCornerShape(12.dp)).border(1.dp, Color(0x66E8C46A), RoundedCornerShape(12.dp)).padding(14.dp),
    ) {
        Text("A new mark", color = Gold, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, fontSize = 18.sp)
        Text("Grandmother Tallow's ink stirs under your skin. Choose what it becomes." + if (g.player.pendingPerks > 1) "  (${g.player.pendingPerks} to choose)" else "",
            color = Dim, fontSize = 13.sp, fontFamily = FontFamily.Serif)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (p in opts) {
                Column(Modifier.weight(1f).heightIn(min = 90.dp).background(Panel2, RoundedCornerShape(8.dp)).clickable { vm.choosePerk(p) }.padding(10.dp)) {
                    Text(p.title, color = Bone, fontWeight = FontWeight.Bold)
                    Text(p.desc, color = Dim, fontSize = 13.sp)
                }
            }
        }
    }
}

// ===================================================================== battle
@Composable
private fun BoxScope.BattleTop(b: Battle, tick: Int) {
    @Suppress("UNUSED_VARIABLE") val t = tick
    val hp = b.hp; val max = b.maxHp
    Column(Modifier.align(Alignment.TopCenter).fillMaxWidth(0.5f).background(Color(0x99000000), RoundedCornerShape(bottomStart = 10.dp, bottomEnd = 10.dp)).padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(b.name, color = if (b.isBoss) Gold else if (b.elite) Color(0xFFFF9B5A) else Bone, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, fontSize = 17.sp)
        Text(b.title, color = Dim, fontSize = 11.sp, fontStyle = FontStyle.Italic)
        Spacer(Modifier.height(3.dp))
        Bar(hp / max.toFloat(), Blood, Modifier.fillMaxWidth(0.9f))
        Text("$hp / $max", color = Dim, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
        val st = b.statusLine(b.enemyStatus)
        if (st.isNotEmpty()) Text(st, color = Color(0xFFFFB070), fontSize = 12.sp)
        if (b.phase == Battle.Phase.PLAYER || b.phase == Battle.Phase.ENEMY) {
            Text("Intends: ${b.intentText()}", color = Color(0xFFFF9B6B), fontSize = 12.sp, fontFamily = FontFamily.Serif)
        }
    }
}

@Composable
private fun BoxScope.BattlePanel(vm: GameVM, b: Battle, tick: Int) {
    @Suppress("UNUSED_VARIABLE") val t = tick
    val p = b.player
    var sheet by remember { mutableIntStateOf(0) }
    // left: you
    Column(Modifier.align(Alignment.BottomStart).width(280.dp).padding(10.dp).background(Glass, RoundedCornerShape(10.dp)).padding(10.dp)) {
        Text("The Unrung", color = Bone, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold)
        StatRow("HP", "${p.hp}/${p.maxHp}", p.hp / p.maxHp.toFloat(), Blood)
        StatRow("WILL", "${p.mp}/${p.maxMp}", p.mp / p.maxMp.toFloat(), Ink)
        val ps = b.statusLine(b.playerStatus) + (if (b.ward > 0) "  Ward ${b.ward}" else "")
        if (ps.isNotBlank()) Text(ps.trim(), color = Color(0xFFFFB070), fontSize = 12.sp)
        Spacer(Modifier.height(4.dp))
        for (l in b.log.toList().takeLast(3)) Text(l, color = Dim, fontSize = 11.sp, fontFamily = FontFamily.Serif, maxLines = 2, lineHeight = 14.sp)
    }
    // right: actions
    val enabled = !vm.animating && b.phase == Battle.Phase.PLAYER && vm.battleResult == null
    Column(Modifier.align(Alignment.BottomEnd).width(300.dp).padding(10.dp).blockTouches().background(Glass, RoundedCornerShape(10.dp)).padding(10.dp)) {
        when (sheet) {
            0 -> {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(onClick = { vm.attack() }, enabled = enabled, modifier = Modifier.weight(1f).height(52.dp)) { Text("Attack") }
                    Button(onClick = { sheet = 1 }, enabled = enabled, modifier = Modifier.weight(1f).height(52.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2B3A5C), contentColor = Bone)) { Text("Inks") }
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(onClick = { sheet = 2 }, enabled = enabled, modifier = Modifier.weight(1f)) { Text("Items", color = Bone, fontSize = 13.sp) }
                    OutlinedButton(onClick = { vm.defend() }, enabled = enabled, modifier = Modifier.weight(1f)) { Text("Defend", color = Bone, fontSize = 13.sp) }
                    OutlinedButton(onClick = { vm.flee() }, enabled = enabled && !b.isBoss, modifier = Modifier.weight(1f)) { Text("Flee", color = Bone, fontSize = 13.sp) }
                }
            }
            1 -> {
                Column(Modifier.heightIn(max = 200.dp).verticalScroll(rememberScrollState())) {
                    for (s in p.skills) {
                        val cost = p.skillCost(s)
                        Row(Modifier.fillMaxWidth().clickable(enabled = enabled && p.mp >= cost) { sheet = 0; vm.skill(s) }.padding(vertical = 5.dp)) {
                            Column(Modifier.weight(1f)) {
                                Text(s.title, color = if (p.mp >= cost) Ink else Dim, fontWeight = FontWeight.Bold)
                                Text(s.desc, color = Dim, fontSize = 11.sp)
                            }
                            Text("$cost", color = Ink, fontFamily = FontFamily.Monospace)
                        }
                    }
                }
                TextButton(onClick = { sheet = 0 }) { Text("Back") }
            }
            else -> {
                val usable = p.inv.entries.filter { ITEMS[it.key]?.type == ItemType.CONSUMABLE }
                Column(Modifier.heightIn(max = 200.dp).verticalScroll(rememberScrollState())) {
                    if (usable.isEmpty()) Text("Your pack holds nothing useful.", color = Dim)
                    for ((id, n) in usable) {
                        val it = ITEMS[id]!!
                        Row(Modifier.fillMaxWidth().clickable(enabled = enabled) { sheet = 0; vm.item(id) }.padding(vertical = 5.dp)) {
                            Column(Modifier.weight(1f)) {
                                Text(it.name, color = Bone, fontWeight = FontWeight.Bold)
                                Text(it.desc, color = Dim, fontSize = 11.sp)
                            }
                            Text("x$n", color = Gold, fontFamily = FontFamily.Monospace)
                        }
                    }
                }
                TextButton(onClick = { sheet = 0 }) { Text("Back") }
            }
        }
    }
}

@Composable
private fun BoxScope.ResultCard(vm: GameVM, lines: List<String>) {
    Box(Modifier.fillMaxSize().blockTouches())
    Column(
        Modifier.align(Alignment.Center).fillMaxWidth(0.6f).fillMaxHeight(0.85f).background(Color(0xF2141011), RoundedCornerShape(12.dp))
            .border(1.dp, Color(0x66E8C46A), RoundedCornerShape(12.dp)).padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            for (l in lines) Text(l, color = Bone, fontFamily = FontFamily.Serif, fontSize = 15.sp, lineHeight = 21.sp, modifier = Modifier.padding(vertical = 3.dp))
        }
        Spacer(Modifier.height(8.dp))
        Button(onClick = { vm.dismissResult() }) { Text("Continue") }
    }
}

// ===================================================================== menu
@Composable
private fun FullPanel(title: String, onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().background(Bg).blockTouches().statusBarsPadding().navigationBarsPadding().padding(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = Gold, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, fontSize = 22.sp, modifier = Modifier.weight(1f))
            TextButton(onClick = onClose) { Text("Close") }
        }
        content()
    }
}

@Composable
private fun MenuScreen(vm: GameVM, g: Game) {
    var tab by remember { mutableIntStateOf(0) }
    val tabs = listOf("Self", "Pack", "Inks", "Journal", "Map", "System")
    FullPanel("The Unrung", onClose = { vm.mode = Mode.EXPLORE; vm.sync() }) {
        Row(Modifier.fillMaxWidth()) {
            for ((i, t) in tabs.withIndex()) {
                Text(t, color = if (i == tab) Gold else Dim, fontWeight = if (i == tab) FontWeight.Bold else FontWeight.Normal,
                    fontSize = 13.sp, textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f).clickable { tab = i }.padding(vertical = 10.dp))
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0x33E8C46A)))
        Spacer(Modifier.height(8.dp))
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            @Suppress("UNUSED_VARIABLE") val t = vm.tick
            when (tab) {
                0 -> SelfTab(g)
                1 -> PackTab(vm, g)
                2 -> InksTab(g)
                3 -> JournalTab(g)
                4 -> FullMap(g)
                else -> SystemTab(vm)
            }
        }
    }
}

@Composable
private fun Label(k: String, v: String, color: Color = Bone) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(k, color = Dim, modifier = Modifier.weight(1f))
        Text(v, color = color, fontFamily = FontFamily.Monospace)
    }
}

@Composable
private fun Header(t: String) { Spacer(Modifier.height(10.dp)); Text(t, color = Gold, fontWeight = FontWeight.Bold) }

@Composable
private fun SelfTab(g: Game) {
    val p = g.player
    Label("Level", "${p.level}")
    Text("Echoes ${p.xp} / ${p.xpToNext}", color = Dim, fontSize = 12.sp)
    Bar(p.xp / p.xpToNext.toFloat(), Gold, Modifier.fillMaxWidth().padding(bottom = 8.dp))
    Label("HP", "${p.hp} / ${p.maxHp}", Blood)
    Label("Will", "${p.mp} / ${p.maxMp}", Ink)
    Label("Dread", "${p.dread}", Dread)
    Label("Might", "${p.mightT}"); Label("Grace", "${p.graceT}"); Label("Vigor", "${p.vigorT}"); Label("Will (attribute)", "${p.willT}")
    Label("Attack", "${p.attack}"); Label("Defence", "${p.defense}")
    Label("Silver", "${p.silver}", Gold)
    Label("Mercy shown", "${p.mercy}")
    Header("Equipped")
    Label("Weapon", ITEMS[p.weapon]?.name ?: "-")
    Label("Armour", ITEMS[p.armor]?.name ?: "-")
    Label("Charm", p.charm?.let { ITEMS[it]?.name } ?: "-")
    Header("Marks")
    if (p.perks.isEmpty()) Text("None yet. Rest given to a Mourner, and every few levels, earns a mark.", color = Dim, fontSize = 13.sp)
    for (pk in p.perks) Text("\u25C6 ${pk.title}: ${pk.desc}", color = Bone, fontSize = 13.sp, modifier = Modifier.padding(vertical = 2.dp))
    Header("Griefs carried")
    if (p.grief.none { it }) Text("None.", color = Dim, fontSize = 13.sp)
    for (i in 0 until 5) if (p.grief[i]) Text("\u25C6 ${BOSSES[i].name}: ${GRIEF_BOONS[i]}", color = Dread, fontSize = 13.sp, modifier = Modifier.padding(vertical = 2.dp))
    Header("Tongues of the Bell")
    for (i in 0 until 5) Text((if (p.tongues[i]) "\u25C6 " else "\u25C7 ") + (if (p.tongues[i]) TONGUE_PERKS[i] else BOSSES[i].name + " still holds this one."),
        color = if (p.tongues[i]) Bone else Dim, fontSize = 13.sp, modifier = Modifier.padding(vertical = 2.dp))
}

@Composable
private fun PackTab(vm: GameVM, g: Game) {
    val p = g.player
    if (p.inv.isEmpty()) Text("Your pack is empty.", color = Dim)
    for ((id, n) in p.inv.entries.toList()) {
        val it = ITEMS[id] ?: continue
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                val eq = id == p.weapon || id == p.armor || id == p.charm
                Text("${it.name}  x$n" + if (eq) "  (equipped)" else "", color = Bone, fontWeight = FontWeight.Bold)
                val extra = when (it.type) { ItemType.WEAPON -> " (+${it.power} attack)"; ItemType.ARMOR -> " (+${it.power} defence)"; else -> "" }
                Text(it.desc + extra, color = Dim, fontSize = 12.sp)
            }
            val label = when (it.type) { ItemType.CONSUMABLE -> "Use"; ItemType.KEY -> ""; else -> "Equip" }
            if (label.isNotEmpty()) TextButton(onClick = { vm.toast = g.useItemOutside(id); vm.refresh() }) { Text(label) }
        }
    }
}

@Composable
private fun InksTab(g: Game) {
    Text("Memories written on your skin. They cost Will in battle.", color = Dim, fontSize = 13.sp)
    Spacer(Modifier.height(6.dp))
    for (s in SkillId.entries) {
        val known = s in g.player.skills
        Column(Modifier.padding(vertical = 6.dp)) {
            Text(if (known) "${s.title}  (${g.player.skillCost(s)} Will)" else if (s.level >= 99) "??? (a deed, not a level)" else "??? (level ${s.level})",
                color = if (known) Ink else Dim, fontWeight = FontWeight.Bold)
            if (known) Text(s.desc, color = Dim, fontSize = 13.sp)
        }
    }
}

@Composable
private fun JournalTab(g: Game) {
    val p = g.player
    Text("The Bell", color = Gold, fontWeight = FontWeight.Bold)
    Text(
        if (p.tongueCount < 5) "Gather the five Tongues of the Bell. Each Mourner waits at the bottom of a three-floor descent beneath their lair. Wardens hold the Grave Keys to the sealed doors. You hold ${p.tongueCount}.\n\n" + g.bossDirections()
        else if (!g.flags.contains("gate")) "You hold all five Tongues. Go to the Belfry gate, ${g.dirTo(g.world.gateX, g.world.gateY)} of here."
        else "The gate is open. Climb the Belfry. The Bell waits at the top.",
        color = Bone, fontFamily = FontFamily.Serif, fontSize = 14.sp, lineHeight = 20.sp,
    )
    Header("Errands")
    var any = false
    for (q in QUESTS) {
        val st = g.questStatus(q)
        if (st.isEmpty()) continue
        any = true
        Text("${q.title}  —  $st", color = if (st == "done") Dim else Bone, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp))
        if (st != "done") Text(q.desc, color = Dim, fontSize = 13.sp)
    }
    if (!any) Text("Nothing yet. People in the villages may need help. Look for the ! above their heads.", color = Dim)
    Header("Places")
    for (v in g.world.villages) Text("${v.name} (${v.region.title}): ${g.dirTo(v.x, v.y)}", color = Bone, fontSize = 13.sp)
}

@Composable
private fun FullMap(g: Game) {
    val m = g.level.map
    Text(g.placeName(), color = Gold, fontFamily = FontFamily.Serif)
    Canvas(Modifier.fillMaxWidth().height(260.dp)) {
        val cell = minOf(size.width / m.width, size.height / m.height)
        val ox = (size.width - cell * m.width) / 2
        for (y in 0 until m.height) for (x in 0 until m.width) drawRect(tileColor(m, x, y), Offset(ox + x * cell, y * cell), Size(cell + 0.5f, cell + 0.5f))
        if (g.levelKey == 0) for (v in g.world.villages) drawCircle(Gold, cell * 2.2f, Offset(ox + (v.x + 0.5f) * cell, (v.y + 0.5f) * cell))
        for (e in g.entities) if (e.alive && e.kind != EKind.MONSTER && e.kind != EKind.CHEST)
            drawCircle(entityColor(e), cell * 1.1f, Offset(ox + (e.x + 0.5f) * cell, (e.y + 0.5f) * cell))
        drawCircle(Color.White, cell * 1.6f, Offset(ox + (g.px + 0.5f) * cell, (g.py + 0.5f) * cell))
    }
    Text("White: you.  Gold: villages and people.  Violet: Mourners.  Blue: stairs.", color = Dim, fontSize = 12.sp)
}

@Composable
private fun SystemTab(vm: GameVM) {
    Button(onClick = { vm.save(); vm.toast = "Saved." }, modifier = Modifier.fillMaxWidth()) { Text("Save now") }
    Header("Detail")
    Text("Characters across the screen. More is sharper; fewer is faster on older phones.", color = Dim, fontSize = 12.sp)
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(vertical = 6.dp)) {
        for (c in listOf(200, 250, 300, 350, 400)) {
            OutlinedButton(onClick = { vm.changeDetail(c) }, modifier = Modifier.weight(1f)) {
                Text("$c", color = if (vm.cols == c) Gold else Bone, fontSize = 11.sp)
            }
        }
    }
    Text("Speed", color = Bone)
    Text("Automatic starts fast and sharpens the picture if your phone has room to spare.", color = Dim, fontSize = 12.sp)
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(vertical = 6.dp)) {
        for ((q, name) in listOf(0 to "Automatic", 1 to "Fast", 2 to "Sharp")) {
            OutlinedButton(onClick = { vm.changeQuality(q) }, modifier = Modifier.weight(1f)) {
                Text(name, color = if (vm.quality == q) Gold else Bone, fontSize = 11.sp)
            }
        }
    }
    Text("Shadow behind characters (0 is pure ASCII on black)", color = Bone)
    Slider(value = vm.backing, onValueChange = { vm.changeBacking(it) }, valueRange = 0f..0.5f)
    Text("Brightness", color = Bone)
    Slider(value = vm.brightness, onValueChange = { vm.setBright(it) }, valueRange = 0.6f..1.8f)
    Text("Camera distance", color = Bone)
    Slider(value = vm.zoom, onValueChange = { vm.changeZoom(it) }, valueRange = 0.6f..1.6f)
    var fpsText by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { while (true) { fpsText = "%.0f frames per second  (%s)".format(vm.settings.fps, vm.settings.activeLevel); delay(500) } }
    Text(fpsText, color = Dim, fontSize = 12.sp)
    Spacer(Modifier.height(14.dp))
    OutlinedButton(onClick = { vm.mode = Mode.HELP }, modifier = Modifier.fillMaxWidth()) { Text("How to play", color = Bone) }
    Spacer(Modifier.height(8.dp))
    OutlinedButton(onClick = { vm.toTitle() }, modifier = Modifier.fillMaxWidth()) { Text("Save and return to title", color = Bone) }
}

// ===================================================================== shop
@Composable
private fun ShopScreen(vm: GameVM, g: Game) {
    val items = g.shop ?: return
    var selling by remember { mutableStateOf(false) }
    FullPanel(g.shopName, onClose = { vm.closeShop() }) {
        Row {
            Text("Buy", color = if (!selling) Gold else Dim, modifier = Modifier.weight(1f).clickable { selling = false }.padding(10.dp), textAlign = TextAlign.Center)
            Text("Sell", color = if (selling) Gold else Dim, modifier = Modifier.weight(1f).clickable { selling = true }.padding(10.dp), textAlign = TextAlign.Center)
        }
        @Suppress("UNUSED_VARIABLE") val t = vm.tick
        Text("Silver: ${g.player.silver}", color = Gold, fontFamily = FontFamily.Monospace)
        Spacer(Modifier.height(6.dp))
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            val list = if (selling) g.player.inv.keys.filter { (ITEMS[it]?.price ?: 0) > 0 }.toList() else items
            for (id in list) {
                val it = ITEMS[id] ?: continue
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        val owned = g.player.inv[id] ?: 0
                        Text(it.name + (if (owned > 0) "  (have $owned)" else ""), color = Bone, fontWeight = FontWeight.Bold)
                        val extra = when (it.type) { ItemType.WEAPON -> " +${it.power} attack."; ItemType.ARMOR -> " +${it.power} defence."; else -> "" }
                        Text(it.desc + extra, color = Dim, fontSize = 12.sp)
                    }
                    val price = if (selling) g.sellPrice(id) else g.price(id)
                    TextButton(onClick = { vm.toast = if (selling) g.sell(id) else g.buy(id); vm.refresh() }) { Text("$price") }
                }
            }
        }
    }
}

// ===================================================================== help & endings
@Composable
private fun HelpScreen(vm: GameVM) {
    FullPanel("How to play", onClose = { vm.mode = if (vm.game != null) Mode.MENU else Mode.TITLE }) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Text(HELP, color = Bone, fontFamily = FontFamily.Serif, fontSize = 15.sp, lineHeight = 22.sp)
        }
    }
}

const val HELP = """Every dusk the Bell of Saint Vesper tolls once, and the world forgets something. Forgotten things become Hollows. Five mourners refused to forget, and grief made them monsters. Each guards a Tongue of the Bell at the bottom of a three-floor descent.

You are the Unrung, a revenant who cannot speak. Gather the five Tongues, open the Belfry gate, and climb the tower to the Bell.

MOVING
Push the stick on the left the way you want to go: up walks away from the camera, down walks toward it, left and right walk sideways. Hold it to keep walking. Every step is one turn. The curved arrows beside the Act button spin the camera a quarter turn, or swipe left or right across the world.

ACT
Face something and tap the big button: talk, open chests, read cairns, pray at shrines, take stairs, open doors, or start a fight. Hollows hunt you when they see you, more at night.

THE DEPTHS
Each lair leads down three floors. Wardens (marked by name) carry Grave Keys that open the sealed door on their floor. Shrines save your game and become the place you wake if you fall.

BATTLE
Turn-based, fought where you stand. The enemy's next move is shown as its intent, so you can Defend against a heavy blow or heal before it lands. Inks are your skills; they cost Will. Grieving Hollows (orange names) are tougher and drop more.

CHOICES
When a Mourner falls, you choose: grant them rest (you earn a mark and lighten your Dread) or carry their grief (a powerful, permanent boon, and a heavier heart). What you carry shapes how the story can end. At dusk the Bell tolls: cover your ears, listen, or sing back.

DREAD
Darkness and the Bell fill you with Dread. At 50 Hollows hit harder but give more Echoes; at 80 the world comes apart. Lamp Oil, shrines and inns clear it.

GRANDMOTHER TALLOW
Visit her in Lowmere after each Tongue. She inks more of you back onto your skin."""

private fun endingTitle(e: String) = when (e) { "silence" -> "Silence the Bell"; "ring" -> "Ring it once more"; else -> "Become the Bell" }

@Composable
private fun EndingChoice(vm: GameVM, g: Game) {
    val opts = g.endingsAvailable()
    Column(Modifier.fillMaxSize().background(Color(0xAA000000)).blockTouches().statusBarsPadding().navigationBarsPadding(), verticalArrangement = Arrangement.Bottom) {
        Column(
            Modifier.fillMaxWidth().padding(10.dp).background(Color(0xF2141011), RoundedCornerShape(12.dp))
                .border(1.dp, Color(0x66E8C46A), RoundedCornerShape(12.dp)).padding(16.dp).verticalScroll(rememberScrollState()),
        ) {
            Text("The Bell", color = Gold, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            val mercy = g.player.mercy
            Text("Saint Vesper falls, and the Bell hangs cracked above you, the five Tongues singing in your pack. One last stroke, or none, is yours to give.\n\n" +
                "If you silence it, everything it took comes back: every name, every face, every grief, every war.\n\n" +
                "If you ring it once more, the world will forget the Bell, and the saint, and you, and it will never have to remember any of it again." +
                (if ("become" in opts) "\n\nAnd you carry all five griefs. They are heavy enough to hold the Bell's voice inside you, if you let them." else "") +
                (if (mercy >= 4) "\n\nYou gave rest to $mercy Mourners. Their quiet goes with you." else ""),
                color = Bone, fontFamily = FontFamily.Serif, fontSize = 15.sp, lineHeight = 21.sp, modifier = Modifier.padding(vertical = 8.dp))
            for (o in opts) {
                OutlinedButton(onClick = { vm.chooseEnding(o) }, modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)) { Text(endingTitle(o), color = Bone) }
            }
        }
    }
}

@Composable
private fun EndingScreen(vm: GameVM, which: String) {
    val mercy = vm.game?.player?.mercy ?: 0
    Column(Modifier.fillMaxSize().background(Color(0xEE000000)).blockTouches().padding(24.dp).verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.height(30.dp))
        Text(when (which) { "silence" -> "THE SILENCE"; "ring" -> "THE LAST TOLL"; else -> "THE NEW BELL" },
            color = Gold, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, fontSize = 28.sp, letterSpacing = 4.sp)
        Spacer(Modifier.height(20.dp))
        val text = when (which) {
            "silence" -> "You lay your hand on the Bell's lip and it does not ring.\n\nAt first nothing happens. Then everything does. Three hundred years of forgetting comes home at once: names land on tongues, faces return to statues, a city's streets remember where they went. In Lowmere, Pell remembers his father's face and sits down in the road and weeps. In the Candlewood the trees stop burning.\n\nThe war comes back too. And the plague. And every grief the Bell was hung to spare them. The world is heavier now. It is also whole.\n\nThe Hollows do not die. They simply turn back into what they were: people, mostly. A few of them come looking for you, to say thank you, or to curse you. You still cannot speak. But for the first time, someone remembers your name." +
                (if (mercy >= 4) "\n\nThe Mourners you set to rest are among the remembered. Their names are cut into the Belfry door, and every spring someone leaves flowers there." else "")
            "ring" -> "You take the rope in both hands and pull.\n\nThe Bell tolls one last time, and the sound goes out over Mourncairn like snow. It takes the Bell. It takes the saint. It takes the five Mourners, and the Tongues, and the Belfry, and the memory of why there was ever a Belfry at all.\n\nIt takes you.\n\nIn the morning the island wakes up light. Children play in a field of grass that used to be bones. Nobody knows why the old woman in Lowmere keeps a bottle of ink on her windowsill, or why she sometimes sets out a second cup of tea, and waits."
            else -> "You open your mouth for the first time since the grave, and the Bell's voice goes into it.\n\nThe five griefs you carried fold around the sound like hands around a flame. The bronze above you goes quiet, then cold, then simply old.\n\nNothing comes back. Nothing more is taken. The island keeps exactly what it has, and you keep the rest: every name the Bell ever ate, humming under your ribs.\n\nYou walk down the tower stairs. In Lowmere, Grandmother Tallow looks up from her ink, and for the first time in three hundred years, someone hears you say hello."
        }
        Text(text, color = Bone, fontFamily = FontFamily.Serif, fontSize = 16.sp, lineHeight = 24.sp)
        Spacer(Modifier.height(30.dp))
        Text("THE END", color = Dim, letterSpacing = 6.sp)
        Spacer(Modifier.height(20.dp))
        Button(onClick = { vm.toTitle() }) { Text("Return to title") }
        Spacer(Modifier.height(30.dp))
    }
}
