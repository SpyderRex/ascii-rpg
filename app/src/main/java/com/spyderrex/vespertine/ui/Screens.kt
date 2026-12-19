package com.spyderrex.vespertine.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.spyderrex.vespertine.engine.Floors
import com.spyderrex.vespertine.engine.Walls
import com.spyderrex.vespertine.game.BOSSES
import com.spyderrex.vespertine.game.Battle
import com.spyderrex.vespertine.game.EKind
import com.spyderrex.vespertine.game.Game
import com.spyderrex.vespertine.game.ITEMS
import com.spyderrex.vespertine.game.ItemType
import com.spyderrex.vespertine.game.QUESTS
import com.spyderrex.vespertine.game.Region
import com.spyderrex.vespertine.game.TONGUE_PERKS
import kotlinx.coroutines.delay
import kotlin.math.abs

val Bg = Color(0xFF0A0809)
val Panel = Color(0xFF161214)
val Panel2 = Color(0xFF221C1D)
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

@Composable
fun App(vm: GameVM) {
    @Suppress("UNUSED_VARIABLE") val tick = vm.tick
    val g = vm.game
    Box(Modifier.fillMaxSize().background(Bg)) {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                AndroidView(
                    factory = { ctx -> AsciiSurface(ctx, vm.render) },
                    modifier = Modifier.fillMaxSize().swipes(vm),
                )
                when {
                    vm.mode == Mode.TITLE -> TitleOverlay(vm)
                    g != null && g.battle != null && vm.mode == Mode.EXPLORE -> BattleTop(g.battle!!)
                    g != null && vm.mode == Mode.EXPLORE -> ExploreHud(vm, g)
                }
                if (g != null && vm.mode == Mode.EXPLORE && g.dialogue != null) DialogueCard(vm, g)
                if (g != null && g.ending == "choice" && vm.mode == Mode.ENDING) EndingChoice(vm)
                vm.battleResult?.let { ResultCard(vm, it) }
            }
            if (g != null && vm.mode == Mode.EXPLORE) {
                if (g.battle != null) BattlePanel(vm, g.battle!!) else if (g.dialogue == null && vm.battleResult == null) Controls(vm, g)
            }
        }
        when (vm.mode) {
            Mode.MENU -> if (g != null) MenuScreen(vm, g)
            Mode.SHOP -> if (g != null) ShopScreen(vm, g)
            Mode.HELP -> HelpScreen(vm)
            Mode.ENDING -> if (g != null && g.ending != null && g.ending != "choice") EndingScreen(vm, g.ending!!)
            else -> {}
        }
        vm.toast?.let { msg ->
            LaunchedEffect(msg) { delay(2200); vm.toast = null }
            Box(Modifier.fillMaxSize().padding(bottom = 120.dp), contentAlignment = Alignment.BottomCenter) {
                Text(msg, color = Bone, modifier = Modifier.background(Panel2, RoundedCornerShape(8.dp)).padding(12.dp))
            }
        }
    }
}

private fun Modifier.swipes(vm: GameVM): Modifier = this.pointerInput(Unit) {
    var dx = 0f; var dy = 0f
    detectDragGestures(
        onDragStart = { dx = 0f; dy = 0f },
        onDrag = { change, amount -> change.consume(); dx += amount.x; dy += amount.y },
        onDragEnd = {
            val g = vm.game
            if (vm.mode == Mode.EXPLORE && g != null && !g.busy()) {
                if (abs(dx) > abs(dy) && abs(dx) > 60) { if (dx > 0) vm.turnLeft() else vm.turnRight() }
                else if (abs(dy) > 60) { if (dy < 0) vm.move(0) else vm.move(2) }
            }
        },
    )
}

// ===================================================================== title
@Composable
private fun TitleOverlay(vm: GameVM) {
    Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.height(36.dp))
        Text("VESPERTINE", color = Gold, fontSize = 44.sp, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, letterSpacing = 6.sp)
        Text("the bell that eats the world", color = Dim, fontFamily = FontFamily.Serif, fontStyle = FontStyle.Italic, fontSize = 16.sp)
        Spacer(Modifier.weight(1f))
        val m = Modifier.fillMaxWidth(0.8f).height(50.dp)
        if (vm.hasSave) {
            Button(onClick = { vm.continueGame() }, modifier = m) { Text("Continue", fontSize = 17.sp) }
            Spacer(Modifier.height(10.dp))
        }
        Button(onClick = { vm.newGame() }, modifier = m,
            colors = ButtonDefaults.buttonColors(containerColor = Panel2.copy(alpha = 0.9f), contentColor = Bone)) { Text(if (vm.hasSave) "Begin anew" else "Begin", fontSize = 17.sp) }
        Spacer(Modifier.height(10.dp))
        OutlinedButton(onClick = { vm.mode = Mode.HELP }, modifier = m) { Text("How to play", color = Bone) }
        Spacer(Modifier.height(24.dp))
    }
}

// ===================================================================== explore
@Composable
private fun Bar(value: Float, color: Color, modifier: Modifier = Modifier) {
    LinearProgressIndicator(progress = { value.coerceIn(0f, 1f) }, modifier = modifier.height(7.dp), color = color, trackColor = Color(0x33FFFFFF))
}

@Composable
private fun BoxScope.ExploreHud(vm: GameVM, g: Game) {
    val p = g.player
    var showMap by remember { mutableStateOf(true) }
    Column(Modifier.align(Alignment.TopStart).fillMaxWidth().background(Color(0x99000000)).padding(horizontal = 10.dp, vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("HP ${p.hp}/${p.maxHp}", color = Bone, fontSize = 11.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.width(92.dp))
                    Bar(p.hp / p.maxHp.toFloat(), Blood, Modifier.weight(1f))
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("WILL ${p.mp}/${p.maxMp}", color = Bone, fontSize = 11.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.width(92.dp))
                    Bar(p.mp / p.maxMp.toFloat(), Ink, Modifier.weight(1f))
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("DREAD ${p.dread}", color = if (p.dread >= 50) Dread else Bone, fontSize = 11.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.width(92.dp))
                    Bar(p.dread / 100f, Dread, Modifier.weight(1f))
                }
            }
            Spacer(Modifier.width(10.dp))
            Column(horizontalAlignment = Alignment.End) {
                val compass = "NESW"[g.facing]
                Text("${g.world.regionAt(g.px, g.py).title}", color = Gold, fontSize = 12.sp, fontFamily = FontFamily.Serif)
                Text("${g.timeName()}  ·  facing $compass", color = Dim, fontSize = 11.sp)
                Text("Lv ${p.level}  ·  ${p.silver} silver  ·  ${p.tongueCount}/5", color = Dim, fontSize = 11.sp)
            }
        }
    }
    if (showMap) {
        MiniMap(g, Modifier.align(Alignment.TopEnd).padding(top = 72.dp, end = 8.dp).size(96.dp).clickable { showMap = false })
    } else {
        Text("map", color = Dim, fontSize = 11.sp, modifier = Modifier.align(Alignment.TopEnd).padding(top = 76.dp, end = 12.dp).clickable { showMap = true })
    }
    // messages
    val msgs = g.messages.toList().takeLast(2)
    Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().background(Color(0xAA000000)).padding(horizontal = 10.dp, vertical = 6.dp)) {
        for ((i, m) in msgs.withIndex()) Text(m, color = if (i == msgs.size - 1) Bone else Dim, fontSize = 13.sp, fontFamily = FontFamily.Serif, lineHeight = 17.sp)
    }
}

private fun tileColor(g: Game, x: Int, y: Int): Color {
    val w = g.world
    if (!w.inside(x, y)) return Color(0xFF05080C)
    val wall = w.wall(x, y)
    if (wall == Walls.GATE) return Gold
    if (wall == Walls.TOWER) return Color(0xFF5A4E66)
    if (wall != 0) return Color(0xFF4A4440)
    if (w.props[y * w.width + x] != 0) return Color(0xFF2E2A25)
    return when (w.floor(x, y)) {
        Floors.SEA -> Color(0xFF070B12); Floors.WATER -> Color(0xFF12202E); Floors.PATH -> Color(0xFF5E5040)
        Floors.ASH -> Color(0xFF3A3532); Floors.BONE -> Color(0xFF55503F); Floors.SALT -> Color(0xFF6A6C70)
        Floors.WAX -> Color(0xFF5E4C30); Floors.MARSH -> Color(0xFF222C22); Floors.STONE -> Color(0xFF34323A)
        else -> Color(0xFF26301F)
    }
}

@Composable
private fun MiniMap(g: Game, modifier: Modifier) {
    Canvas(modifier.border(1.dp, Color(0x55E8C46A)).background(Color(0xCC000000))) {
        val r = 10
        val cell = size.width / (r * 2 + 1)
        for (dy in -r..r) for (dx in -r..r) {
            val x = g.px + dx; val y = g.py + dy
            drawRect(tileColor(g, x, y), Offset((dx + r) * cell, (dy + r) * cell), Size(cell, cell))
        }
        for (e in g.entities) {
            if (!e.alive || abs(e.x - g.px) > r || abs(e.y - g.py) > r) continue
            val c = when (e.kind) { EKind.MONSTER -> Blood; EKind.NPC -> Gold; EKind.BOSS -> Dread; EKind.CHEST -> if (e.opened) Dim else Color(0xFFFFD27A); EKind.CAIRN -> Bone }
            drawCircle(c, cell * 0.4f, Offset((e.x - g.px + r + 0.5f) * cell, (e.y - g.py + r + 0.5f) * cell))
        }
        // player arrow
        val cx = (r + 0.5f) * cell; val cy = (r + 0.5f) * cell
        val path = Path()
        val s = cell * 0.8f
        when (g.facing) {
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
            delay(380)
            while (pressed) { act(); delay(230) }
        }
    }
    Box(
        modifier
            .background(if (pressed) Panel2.copy(alpha = 1f) else Panel2, RoundedCornerShape(10.dp))
            .border(1.dp, Color(0x33E8C46A), RoundedCornerShape(10.dp))
            .pointerInput(Unit) {
                detectTapGestures(onPress = {
                    pressed = true
                    tryAwaitRelease()
                    pressed = false
                })
            },
        contentAlignment = Alignment.Center,
    ) { Text(label, color = Bone, fontSize = 22.sp) }
}

@Composable
private fun Controls(vm: GameVM, g: Game) {
    Row(Modifier.fillMaxWidth().background(Panel).padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
        val b = Modifier.size(60.dp, 52.dp)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                RepeatButton("\u21B6", b) { vm.turnLeft() }
                RepeatButton("\u25B2", b) { vm.move(0) }
                RepeatButton("\u21B7", b) { vm.turnRight() }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                RepeatButton("\u25C0", b) { vm.move(3) }
                RepeatButton("\u25BC", b) { vm.move(2) }
                RepeatButton("\u25B6", b) { vm.move(1) }
            }
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val ahead = g.facingEntity()
            val label = when (ahead?.kind) {
                EKind.NPC -> "Talk"; EKind.CHEST -> if (ahead.opened) "Empty" else "Open"; EKind.MONSTER, EKind.BOSS -> "Fight"
                EKind.CAIRN -> "Read"; null -> "Act"
            }
            Button(onClick = { vm.interact() }, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text(label, fontSize = 16.sp) }
            OutlinedButton(onClick = { vm.mode = Mode.MENU }, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text("Menu", color = Bone) }
        }
    }
}

@Composable
private fun BoxScope.DialogueCard(vm: GameVM, g: Game) {
    val d = g.dialogue ?: return
    Column(
        Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(8.dp)
            .background(Color(0xF2141011), RoundedCornerShape(12.dp)).border(1.dp, Color(0x66E8C46A), RoundedCornerShape(12.dp)).padding(14.dp),
    ) {
        Text(d.speaker, color = Gold, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, fontSize = 17.sp)
        Spacer(Modifier.height(6.dp))
        Column(Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState())) {
            Text(d.text, color = Bone, fontFamily = FontFamily.Serif, fontSize = 15.sp, lineHeight = 21.sp)
        }
        Spacer(Modifier.height(10.dp))
        for ((i, c) in d.choices.withIndex()) {
            OutlinedButton(onClick = { vm.choose(i) }, modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) { Text(c.label, color = Bone) }
        }
    }
}

// ===================================================================== battle
@Composable
private fun BoxScope.BattleTop(b: Battle) {
    Column(Modifier.align(Alignment.TopCenter).fillMaxWidth().background(Color(0x99000000)).padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(b.name, color = if (b.isBoss) Gold else Bone, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, fontSize = 18.sp)
        Text(b.title, color = Dim, fontSize = 12.sp, fontStyle = FontStyle.Italic)
        Spacer(Modifier.height(4.dp))
        Bar(b.hp / b.maxHp.toFloat(), Blood, Modifier.fillMaxWidth(0.8f))
        Text("${b.hp} / ${b.maxHp}", color = Dim, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
        val st = b.statusLine(b.enemyStatus)
        if (st.isNotEmpty()) Text(st, color = Color(0xFFFFB070), fontSize = 12.sp)
        if (b.phase == Battle.Phase.PLAYER || b.phase == Battle.Phase.ENEMY) {
            Text("Intends: ${b.intentText()}", color = Color(0xFFFF9B6B), fontSize = 13.sp, fontFamily = FontFamily.Serif)
        }
    }
}

@Composable
private fun BattlePanel(vm: GameVM, b: Battle) {
    val p = b.player
    var sheet by remember { mutableStateOf(0) }   // 0 actions, 1 inks, 2 items
    Column(Modifier.fillMaxWidth().background(Panel).padding(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("HP ${p.hp}/${p.maxHp}", color = Bone, fontSize = 12.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.width(100.dp))
            Bar(p.hp / p.maxHp.toFloat(), Blood, Modifier.weight(1f))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("WILL ${p.mp}/${p.maxMp}", color = Bone, fontSize = 12.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.width(100.dp))
            Bar(p.mp / p.maxMp.toFloat(), Ink, Modifier.weight(1f))
        }
        val ps = b.statusLine(b.playerStatus) + (if (b.ward > 0) "  Ward ${b.ward}" else "")
        if (ps.isNotBlank()) Text(ps.trim(), color = Color(0xFFFFB070), fontSize = 12.sp)
        Spacer(Modifier.height(4.dp))
        Column(Modifier.fillMaxWidth().height(58.dp)) {
            for (l in b.log.toList().takeLast(3)) Text(l, color = Dim, fontSize = 12.sp, fontFamily = FontFamily.Serif, maxLines = 1)
        }
        val enabled = !vm.animating && b.phase == Battle.Phase.PLAYER
        when (sheet) {
            0 -> {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(onClick = { vm.attack() }, enabled = enabled, modifier = Modifier.weight(1f).height(48.dp)) { Text("Attack") }
                    Button(onClick = { sheet = 1 }, enabled = enabled, modifier = Modifier.weight(1f).height(48.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2B3A5C), contentColor = Bone)) { Text("Inks") }
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(onClick = { sheet = 2 }, enabled = enabled, modifier = Modifier.weight(1f)) { Text("Items", color = Bone) }
                    OutlinedButton(onClick = { vm.defend() }, enabled = enabled, modifier = Modifier.weight(1f)) { Text("Defend", color = Bone) }
                    OutlinedButton(onClick = { vm.flee() }, enabled = enabled && !b.isBoss, modifier = Modifier.weight(1f)) { Text("Flee", color = Bone) }
                }
            }
            1 -> {
                Column(Modifier.heightIn(max = 220.dp).verticalScroll(rememberScrollState())) {
                    for (s in p.skills) {
                        val cost = if (s.name == "CINDER" && p.tongues[1]) 3 else s.cost
                        Row(Modifier.fillMaxWidth().clickable(enabled = enabled && p.mp >= cost) { sheet = 0; vm.skill(s) }.padding(vertical = 6.dp)) {
                            Column(Modifier.weight(1f)) {
                                Text(s.title, color = if (p.mp >= cost) Ink else Dim, fontWeight = FontWeight.Bold)
                                Text(s.desc, color = Dim, fontSize = 12.sp)
                            }
                            Text("$cost", color = Ink, fontFamily = FontFamily.Monospace)
                        }
                    }
                }
                TextButton(onClick = { sheet = 0 }) { Text("Back") }
            }
            else -> {
                val usable = p.inv.entries.filter { ITEMS[it.key]?.type == ItemType.CONSUMABLE }
                Column(Modifier.heightIn(max = 220.dp).verticalScroll(rememberScrollState())) {
                    if (usable.isEmpty()) Text("Your pack holds nothing useful.", color = Dim)
                    for ((id, n) in usable) {
                        val it = ITEMS[id]!!
                        Row(Modifier.fillMaxWidth().clickable(enabled = enabled) { sheet = 0; vm.item(id) }.padding(vertical = 6.dp)) {
                            Column(Modifier.weight(1f)) {
                                Text(it.name, color = Bone, fontWeight = FontWeight.Bold)
                                Text(it.desc, color = Dim, fontSize = 12.sp)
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
    Column(
        Modifier.align(Alignment.Center).fillMaxWidth(0.9f).background(Color(0xF2141011), RoundedCornerShape(12.dp))
            .border(1.dp, Color(0x66E8C46A), RoundedCornerShape(12.dp)).padding(18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState())) {
            for (l in lines) Text(l, color = Bone, fontFamily = FontFamily.Serif, fontSize = 15.sp, lineHeight = 21.sp, modifier = Modifier.padding(vertical = 3.dp))
        }
        Spacer(Modifier.height(12.dp))
        Button(onClick = { vm.dismissResult() }) { Text("Continue") }
    }
}

// ===================================================================== menu
@Composable
private fun FullPanel(title: String, onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().background(Bg).padding(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = Gold, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, fontSize = 22.sp, modifier = Modifier.weight(1f))
            TextButton(onClick = onClose) { Text("Close") }
        }
        content()
    }
}

@Composable
private fun MenuScreen(vm: GameVM, g: Game) {
    var tab by remember { mutableStateOf(0) }
    val tabs = listOf("Self", "Pack", "Inks", "Journal", "Map", "System")
    FullPanel("The Unrung", onClose = { vm.mode = Mode.EXPLORE; vm.refresh() }) {
        Row(Modifier.fillMaxWidth()) {
            for ((i, t) in tabs.withIndex()) {
                Text(t, color = if (i == tab) Gold else Dim, fontWeight = if (i == tab) FontWeight.Bold else FontWeight.Normal,
                    fontSize = 14.sp, textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f).clickable { tab = i }.padding(vertical = 10.dp))
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0x33E8C46A)))
        Spacer(Modifier.height(8.dp))
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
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
private fun SelfTab(g: Game) {
    val p = g.player
    Label("Level", "${p.level}")
    Text("Echoes ${p.xp} / ${p.xpToNext}", color = Dim, fontSize = 12.sp)
    Bar(p.xp / p.xpToNext.toFloat(), Gold, Modifier.fillMaxWidth().padding(bottom = 8.dp))
    Label("HP", "${p.hp} / ${p.maxHp}", Blood)
    Label("Will", "${p.mp} / ${p.maxMp}", Ink)
    Label("Dread", "${p.dread}", Dread)
    Label("Might", "${p.mightT}")
    Label("Grace", "${p.graceT}")
    Label("Vigor", "${p.vigorT}")
    Label("Will (attribute)", "${p.willT}")
    Label("Attack", "${p.attack}")
    Label("Defence", "${p.defense}")
    Label("Silver", "${p.silver}", Gold)
    Spacer(Modifier.height(8.dp))
    Text("Equipped", color = Gold, fontWeight = FontWeight.Bold)
    Label("Weapon", ITEMS[p.weapon]?.name ?: "-")
    Label("Armour", ITEMS[p.armor]?.name ?: "-")
    Label("Charm", p.charm?.let { ITEMS[it]?.name } ?: "-")
    Spacer(Modifier.height(8.dp))
    Text("Tongues of the Bell", color = Gold, fontWeight = FontWeight.Bold)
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
                Text("${it.name}  x$n", color = Bone, fontWeight = FontWeight.Bold)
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
    for (s in com.spyderrex.vespertine.game.SkillId.entries) {
        val known = s in g.player.skills
        Column(Modifier.padding(vertical = 6.dp)) {
            Text(if (known) "${s.title}  (${s.cost} Will)" else "??? (level ${s.level})", color = if (known) Ink else Dim, fontWeight = FontWeight.Bold)
            if (known) Text(s.desc, color = Dim, fontSize = 13.sp)
        }
    }
}

@Composable
private fun JournalTab(g: Game) {
    val p = g.player
    Text("The Bell", color = Gold, fontWeight = FontWeight.Bold)
    Text(
        if (p.tongueCount < 5) "Gather the five Tongues of the Bell and carry them to the Belfry gate at the heart of the island. You hold ${p.tongueCount}.\n\n" + g.bossDirections()
        else if (!g.flags.contains("gate")) "You hold all five Tongues. Go to the Belfry gate, ${g.dirTo(g.world.gateX, g.world.gateY)} of here."
        else "The gate is open. The Bell waits in the tower, ${g.dirTo(g.world.cx, g.world.cy)} of here.",
        color = Bone, fontFamily = FontFamily.Serif, fontSize = 14.sp, lineHeight = 20.sp,
    )
    Spacer(Modifier.height(12.dp))
    Text("Other errands", color = Gold, fontWeight = FontWeight.Bold)
    var any = false
    for (q in QUESTS) {
        val st = g.questProgress[q.id] ?: continue
        any = true
        val status = when {
            st == -1 -> "done"
            q.item.isNotEmpty() -> if (g.flags.contains("has_ring")) "return to ${g.npcName(q.giver)}" else "find it"
            st >= q.count -> "return to ${g.npcName(q.giver)}"
            else -> "$st / ${q.count}"
        }
        Text("${q.title}  —  $status", color = if (st == -1) Dim else Bone, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp))
        if (st != -1) Text(q.desc, color = Dim, fontSize = 13.sp)
    }
    if (!any) Text("Nothing yet. People in the villages may need help.", color = Dim)
    Spacer(Modifier.height(12.dp))
    Text("Places", color = Gold, fontWeight = FontWeight.Bold)
    for (v in g.world.villages) Text("${v.name} (${v.region.title}): ${g.dirTo(v.x, v.y)}", color = Bone, fontSize = 13.sp)
}

@Composable
private fun FullMap(g: Game) {
    val w = g.world
    Canvas(Modifier.fillMaxWidth().height(380.dp)) {
        val cell = minOf(size.width, size.height) / w.width
        val ox = (size.width - cell * w.width) / 2
        for (y in 0 until w.height) for (x in 0 until w.width) {
            drawRect(tileColor(g, x, y), Offset(ox + x * cell, y * cell), Size(cell + 0.5f, cell + 0.5f))
        }
        for (v in w.villages) drawCircle(Gold, cell * 2.2f, Offset(ox + (v.x + 0.5f) * cell, (v.y + 0.5f) * cell))
        for (e in g.entities) if (e.kind == EKind.BOSS) drawCircle(if (e.alive) Dread else Dim, cell * 1.8f, Offset(ox + (e.x + 0.5f) * cell, (e.y + 0.5f) * cell))
        drawCircle(Color.White, cell * 1.6f, Offset(ox + (g.px + 0.5f) * cell, (g.py + 0.5f) * cell))
    }
    Text("White: you.  Gold: villages.  Violet: Mourners who still grieve.", color = Dim, fontSize = 12.sp)
}

@Composable
private fun SystemTab(vm: GameVM) {
    Button(onClick = { vm.save(); vm.toast = "Saved." }, modifier = Modifier.fillMaxWidth()) { Text("Save now") }
    Spacer(Modifier.height(14.dp))
    Text("Detail (characters across the screen)", color = Bone)
    Text("More detail looks sharper but may run slower on older phones.", color = Dim, fontSize = 12.sp)
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(vertical = 6.dp)) {
        for (c in listOf(48, 56, 64, 72, 84)) {
            OutlinedButton(onClick = { vm.setQuality(c) }, modifier = Modifier.weight(1f)) {
                Text("$c", color = if (vm.cols == c) Gold else Bone, fontSize = 12.sp)
            }
        }
    }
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
                    val price = if (selling) g.sellPrice(id) else it.price
                    TextButton(onClick = { vm.toast = if (selling) g.sell(id) else g.buy(id); vm.refresh() }) { Text("$price") }
                }
            }
        }
    }
}

// ===================================================================== help & endings
@Composable
private fun HelpScreen(vm: GameVM) {
    FullPanel("How to play", onClose = { vm.mode = if (vm.game != null && vm.render.scene != RenderState.Scene.TITLE) Mode.MENU else Mode.TITLE }) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Text(HELP, color = Bone, fontFamily = FontFamily.Serif, fontSize = 15.sp, lineHeight = 22.sp)
        }
    }
}

const val HELP = """Every dusk the Bell of Saint Vesper tolls once, and the world forgets something. Forgotten things become Hollows. Five mourners refused to forget, and grief made them monsters. Each holds a Tongue of the Bell.

You are the Unrung, a revenant who cannot speak. Gather the five Tongues and carry them to the Belfry at the heart of the island.

MOVING
Swipe on the view: up to walk forward, down to step back, left or right to turn. Or use the arrows: the curved arrows turn, the triangles walk and sidestep. Hold an arrow to keep walking. Every step is one turn; turning is free.

ACT
Face someone or something and tap Act to talk, open chests, read cairns, or start a fight. Walking into a Hollow also starts a fight, and Hollows stalk you when they see you, especially at night.

BATTLE
Turn-based. The enemy's next move is shown as its intent, so you can Defend against a heavy blow or heal before it lands. Inks are your skills; they cost Will. Defending also restores a little Will. Bleeding, Burning and Rot hurt every turn; Ash Salt cures them.

DREAD
Darkness and the Bell's tolling fill you with Dread. At 50 the Hollows hit harder but give more Echoes; at 80 the world itself starts to come apart. Lamp Oil and a night at an inn clear it.

INNS
Resting heals you, clears Dread and saves the game. If you fall, you wake at the last inn and lose half your silver.

GRANDMOTHER TALLOW
Visit her in Lowmere after each Tongue. She inks more of you back onto your skin."""

@Composable
private fun BoxScope.EndingChoice(vm: GameVM) {
    Column(
        Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(10.dp).background(Color(0xF2141011), RoundedCornerShape(12.dp))
            .border(1.dp, Color(0x66E8C46A), RoundedCornerShape(12.dp)).padding(16.dp),
    ) {
        Text("The Bell", color = Gold, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, fontSize = 18.sp)
        Text("The Bell hangs cracked above you, the five Tongues singing in your pack. One last stroke, or none, is yours to give.\n\nIf you silence it, everything it took comes back: every name, every face, every grief, every war.\n\nIf you ring it once more, the world will forget the Bell, and the saint, and you, and it will never have to remember any of it again.",
            color = Bone, fontFamily = FontFamily.Serif, fontSize = 15.sp, lineHeight = 21.sp, modifier = Modifier.padding(vertical = 8.dp))
        Button(onClick = { vm.chooseEnding(true) }, modifier = Modifier.fillMaxWidth()) { Text("Silence the Bell") }
        Spacer(Modifier.height(6.dp))
        OutlinedButton(onClick = { vm.chooseEnding(false) }, modifier = Modifier.fillMaxWidth()) { Text("Ring it once more", color = Bone) }
    }
}

@Composable
private fun EndingScreen(vm: GameVM, which: String) {
    Column(Modifier.fillMaxSize().background(Color(0xEE000000)).padding(24.dp).verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.height(30.dp))
        Text(if (which == "silence") "THE SILENCE" else "THE LAST TOLL", color = Gold, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, fontSize = 28.sp, letterSpacing = 4.sp)
        Spacer(Modifier.height(20.dp))
        Text(
            if (which == "silence") "You lay your hand on the Bell's lip and it does not ring.\n\nAt first nothing happens. Then everything does. Three hundred years of forgetting comes home at once: names land on tongues, faces return to statues, a city's streets remember where they went. In Lowmere, Pell remembers his father's face and sits down in the road and weeps. In the Candlewood the trees stop burning.\n\nThe war comes back too. And the plague. And every grief the Bell was hung to spare them. The world is heavier now. It is also whole.\n\nThe Hollows do not die. They simply turn back into what they were: people, mostly. A few of them come looking for you, to say thank you, or to curse you. You still cannot speak. But for the first time, someone remembers your name."
            else "You take the rope in both hands and pull.\n\nThe Bell tolls one last time, and the sound goes out over Mourncairn like snow. It takes the Bell. It takes the saint. It takes the five Mourners, and the Tongues, and the Belfry, and the memory of why there was ever a Belfry at all.\n\nIt takes you.\n\nIn the morning the island wakes up light. Children play in a field of grass that used to be bones. Nobody knows why the old woman in Lowmere keeps a bottle of ink on her windowsill, or why she sometimes sets out a second cup of tea, and waits.",
            color = Bone, fontFamily = FontFamily.Serif, fontSize = 16.sp, lineHeight = 24.sp,
        )
        Spacer(Modifier.height(30.dp))
        Text("THE END", color = Dim, letterSpacing = 6.sp)
        Spacer(Modifier.height(20.dp))
        Button(onClick = { vm.toTitle() }) { Text("Return to title") }
        Spacer(Modifier.height(30.dp))
    }
}

@Suppress("unused")
private fun regionColor(r: Region) = when (r) { Region.SALTGRAVE -> Color(0xFF8FA3A8); Region.CANDLEWOOD -> Color(0xFFD9A85B); Region.OSSUARY -> Color(0xFFD8CFB0); Region.ASHEN -> Color(0xFF9C8A80); Region.CATHEDRAL -> Color(0xFF9B87B8); Region.BELFRY -> Gold }

@Suppress("unused")
private fun fillH() = Modifier.fillMaxHeight()
